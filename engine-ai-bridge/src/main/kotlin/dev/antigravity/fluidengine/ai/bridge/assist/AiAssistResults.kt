package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.file.Files
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// R38 · P-31a · Il provider dei risultati di PampAI (`<pampai>.ai.result`): un solo modo per dare **un file prodotto da
// PampAI** all'app che l'ha chiesto. Non e' «esporre» il registro degli allegati (AiAssistAttachmentRegistry: una pipe,
// una lettura, gettoni in memoria, `query` a null): qui c'e' un file vero che si riapre e in cui si salta, gettoni che
// sopravvivono a un riavvio (l'indice durevole), `getType` e `query`, e i due modi `once` e `ttl`.

/**
 * R38 · P-31a · Un risultato pubblicato da PampAI ([AiAssistResultRegistry.publish]): il gettone ([id], 128 bit a caso,
 * anche ultimo pezzo di [uri]), il tipo ([kind]), il MIME, i byte e lo SHA-256 del file, il modo di lettura ([mode]), la
 * scadenza (millisecondi dell'epoca), il lavoro a cui appartiene ([opId], se c'e') e il nome generico che il provider dice
 * in `query` («aria-1.jpg»). **Il gettone e l'indirizzo non vanno mai nei registri** ([toString]).
 */
class AiAssistResult internal constructor(
  val id: String,
  val uri: String,
  val kind: String,
  val mime: String,
  val bytes: Long,
  val sha256: String,
  val mode: String,
  val expiresAtMillis: Long,
  val opId: String?,
  val name: String,
) {
  /**
   * Il riferimento sul filo, per l'evento che consegna il risultato all'app (`done` di una modifica, `transcribe_status`,
   * l'evento `images`): `{"id", "uri", "kind", "mime", "bytes", "sha256", "expiresInMillis"}`. [nowMillis] e' l'ora
   * dell'epoca dell'ospite: la scadenza viaggia come durata, cosi' gli orologi dei due telefoni non contano. L'app lo legge
   * con [AiAssistResultRef.of].
   */
  fun json(nowMillis: Long): JsonObject = buildJsonObject {
    put("id", id)
    put("uri", uri)
    put("kind", kind)
    put("mime", mime)
    put("bytes", bytes)
    put("sha256", sha256)
    put("expiresInMillis", (expiresAtMillis - nowMillis).coerceAtLeast(0L))
  }

  override fun toString(): String = "AiAssistResult(kind=$kind, mime=$mime, bytes=$bytes, mode=$mode)"

  companion object {
    /** La copia di una foto modificata (P-32): pagata, durevole, 1 ora. */
    const val KindEdit = "edit"

    /** Un'immagine intera trovata (P-35): gratuita, si rifa', `once`. */
    const val KindImage = "image"

    /** Una miniatura (P-35): gratuita, si rifa'. */
    const val KindThumb = "thumb"

    /** Il JSON di una trascrizione (P-36): pagata, durevole, fino al rilascio o 7 giorni. */
    const val KindTranscript = "transcript"

    val Kinds: Set<String> = setOf(KindEdit, KindImage, KindThumb, KindTranscript)

    /** I tipi pagati: stanno nell'indice durevole, non si leggono mai «una volta sola», non si tolgono per fare posto. */
    val Durable: Set<String> = setOf(KindEdit, KindTranscript)

    /** Le immagini trovate: in memoria, cancellate alla morte dell'app e all'avvio di PampAI, tolte per prime oltre i tetti. */
    val Evictable: Set<String> = setOf(KindImage, KindThumb)

    /** Una lettura sola: dopo l'apertura il gettone non vale piu', e il file sparisce [AiAssistResultLimits.onceGraceMillis] dopo. */
    const val ModeOnce = "once"

    /** Aperture ripetute dello stesso pacchetto fino al rilascio o alla scadenza, anche dopo una lettura finita male. */
    const val ModeTtl = "ttl"

    /** Il modo di serie di [kind]: `once` solo per l'immagine intera trovata (V3-3). */
    fun defaultMode(kind: String): String = if (kind == KindImage) ModeOnce else ModeTtl

    /** Il percorso dei gettoni nell'autorita': `content://<pampai>.ai.result/r/<gettone>`. */
    internal const val PathPrefix = "/r/"
    internal val TokenShape = Regex("[A-Za-z0-9_-]{16,64}")
  }
}

/**
 * R38 · P-31a · I tetti del provider dei risultati (proposta, § P-31a «Limiti»).
 *
 * @param maxPerApp le voci vive per app (64). Oltre, si tolgono le immagini trovate piu' vecchie; una modifica o una
 *   trascrizione non si tolgono mai, e un lavoro nuovo si rifiuta ([AiAssistResultRegistry.admit]).
 * @param maxBytesPerApp lo spazio per app (200 MiB), con la stessa regola.
 * @param maxBytesTotal lo spazio in tutto (512 MiB): prima le immagini trovate piu' vecchie di qualunque app.
 * @param editTtlMillis la foto modificata (1 ora: e' pagata, come D3).
 * @param imageTtlMillis immagini trovate e miniature (al piu' 1 ora, D3).
 * @param transcriptTtlMillis il file della trascrizione (7 giorni, B § 3.7) …
 * @param transcriptGrantMillis … e il suo permesso (10 minuti): lo stato ne da' uno nuovo.
 * @param onceGraceMillis quanto resta il file di una lettura `once` dopo l'apertura (30 s). Il descrittore gia' aperto resta
 *   valido anche dopo la cancellazione.
 * @param reservationMillis la scadenza di sicurezza di una prenotazione dimenticata (36 ore).
 */
data class AiAssistResultLimits(
  val maxPerApp: Int = 64,
  val maxBytesPerApp: Long = 200L * 1024 * 1024,
  val maxBytesTotal: Long = 512L * 1024 * 1024,
  val editTtlMillis: Long = 3_600_000L,
  val imageTtlMillis: Long = 3_600_000L,
  val transcriptTtlMillis: Long = 7L * 86_400_000L,
  val transcriptGrantMillis: Long = 600_000L,
  val onceGraceMillis: Long = 30_000L,
  /**
   * La scadenza di sicurezza di una prenotazione dimenticata ([AiAssistResultReservation]): 36 ore, piu' di una trascrizione
   * di 24 ore con la sua attesa in coda. Un lavoro chiude sempre la sua prenotazione (`use {}`): questa e' la rete.
   */
  val reservationMillis: Long = 36L * 3_600_000L,
) {
  /** La scadenza di serie di [kind]. */
  fun ttlOf(kind: String): Long = when (kind) {
    AiAssistResult.KindEdit -> editTtlMillis
    AiAssistResult.KindTranscript -> transcriptTtlMillis
    else -> imageTtlMillis
  }

  /** La durata di serie del permesso di [kind] (null: fino alla scadenza del file). */
  fun grantOf(kind: String): Long? = if (kind == AiAssistResult.KindTranscript) transcriptGrantMillis else null
}

/**
 * R38 · P-31a · Una voce **durevole** dell'indice dei risultati (le modifiche e le trascrizioni): il gettone, il pacchetto
 * e l'uid di chi ha chiesto, il tipo, il MIME, il file (relativo alla cartella dei risultati), i byte, lo SHA-256, il modo,
 * le ore (dell'epoca), il lavoro ([opId]), il nome generico e il bisogno che l'ha prodotta ([need], P-31c: la sua revoca la
 * toglie). PampAI la tiene in una tabella di Room ([AiAssistResultIndex]). Niente gettone ne' file nei registri ([toString]).
 */
data class AiAssistResultRecord(
  val id: String,
  val packageName: String,
  val uid: Int,
  val kind: String,
  val mime: String,
  val file: String,
  val bytes: Long,
  val sha256: String,
  val mode: String,
  val createdAtMillis: Long,
  val expiresAtMillis: Long,
  /** Fino a quando vale il permesso (null: fino alla scadenza del file). Dopo un riavvio di PampAI lo ridà lo stato. */
  val grantUntilMillis: Long? = null,
  val opId: String? = null,
  val name: String = "aria",
  /** Il bisogno del sì che ha prodotto il risultato ([AiAssistConsentNeeds]); null: decide il tipo. */
  val need: String? = null,
) {
  override fun toString(): String =
    "AiAssistResultRecord(package=$packageName, kind=$kind, mime=$mime, bytes=$bytes, mode=$mode, need=$need, expiresAtMillis=$expiresAtMillis)"
}

/**
 * R38 · P-31a · **L'indice durevole** delle voci `edit` e `transcript` (verifica del giro 2, V2-2), come le ricevute della
 * dettatura ([AiAssistDictationReceipts]): PampAI lo fa con Room (una tabella, `AutoMigration` con i valori di serie). Le
 * voci `image` e `thumb` restano in memoria e non passano di qui. L'ospite lo legge all'avvio
 * ([AiAssistResultRegistry.sweep]) e lo scrive a ogni pubblicazione, rinnovo, rilascio, revoca e scadenza. Un errore (Room
 * occupato, il disco pieno) non fa perdere niente di pagato: vedi [AiAssistResultRegistry].
 */
interface AiAssistResultIndex {
  fun get(id: String): AiAssistResultRecord?
  fun put(record: AiAssistResultRecord)
  fun remove(id: String)
  fun all(): List<AiAssistResultRecord>
}

/** L'indice in memoria: per le prove e per un PampAI finto (un riavvio vero lo perderebbe). */
class InMemoryAiAssistResultIndex : AiAssistResultIndex {
  private val map = ConcurrentHashMap<String, AiAssistResultRecord>()
  override fun get(id: String): AiAssistResultRecord? = map[id]
  override fun put(record: AiAssistResultRecord) { map[record.id] = record }
  override fun remove(id: String) { map.remove(id) }
  override fun all(): List<AiAssistResultRecord> = map.values.toList()
}

/**
 * R38 · P-31a · L'esito di [AiAssistResultRegistry.admit], **prima di spendere**: il posto e' preso ([Admitted], con la
 * [AiAssistResultReservation] da consumare con `publish` o da annullare) o non c'e' ([Refused]: `no_space`, `queue_full`).
 */
sealed interface AiAssistResultAdmission {
  data class Admitted(val reservation: AiAssistResultReservation) : AiAssistResultAdmission
  data class Refused(val error: AiAssistError) : AiAssistResultAdmission
}

/**
 * R38 · P-31a · **Un posto prenotato** nei tetti del registro, per un lavoro ammesso: conta (una voce e [bytes] byte) finche'
 * `publish` non la consuma o finche' non si annulla ([cancel], o `close`): **usarla sempre in un `use {}`**, cosi' un lavoro
 * finito male la chiude. Due lavori ammessi insieme non passano cosi' tutti e due dall'ultimo posto. Se ne va anche col «no»
 * al suo bisogno ([need]) o all'app, con `AiAssistHost.cancelAll`, con la morte dell'app (solo per le immagini trovate) e,
 * come rete, alla sua scadenza ([expiresAtMillis], `AiAssistResultLimits.reservationMillis`). Vive in memoria: la morte di
 * PampAI la toglie.
 */
class AiAssistResultReservation internal constructor(
  private val registry: AiAssistResultRegistry,
  val packageName: String,
  val kind: String,
  val bytes: Long,
  /** Il bisogno del sì per cui lavora (null: nessuno, la toglie solo il «no» all'app). */
  val need: String?,
  /** La scadenza di sicurezza, sull'orologio monotono del registro (non l'ora dell'epoca: un cambio d'ora non la fa saltare). */
  val expiresAtMillis: Long,
) : AutoCloseable {
  /** La prenotazione conta ancora (non consumata ne' annullata). */
  val active: Boolean get() = registry.reserved(this)

  /** Annulla: il posto torna libero. Una prenotazione gia' consumata o annullata non fa niente. */
  fun cancel() = registry.cancel(this)

  override fun close() = cancel()

  override fun toString(): String = "AiAssistResultReservation(kind=$kind, bytes=$bytes, active=$active)"
}

/**
 * R38 · P-31a · **Il registro dei risultati**, Kotlin puro: il cuore di [AiAssistResultProvider], che PampAI tiene per tutta
 * la vita del processo (nel suo grafo) e passa all'ospite (`AiAssistHost(results = …)`) e al provider.
 *
 * - **Il permesso va solo al pacchetto che ha chiesto** ([grant]: `grantUriPermission(pkg, uri, READ)`), e [open]
 *   ricontrolla che l'uid di chi apre sia quello della voce (la seconda cintura). L'uid lo da' il sistema ([uidOf]); un'app
 *   reinstallata (uid nuovo) non riceve piu' un permesso per i risultati di prima ([regrant] li toglie).
 * - **Due modi**: `once` (solo l'immagine intera trovata) e `ttl` (miniature, foto modificata, trascrizione): il file resta
 *   leggibile fino al rilascio o alla scadenza, anche dopo una lettura finita male, con lo SHA-256 come controllo.
 * - **Quando sparisce**: col rilascio ([release]), la scadenza, la revoca del sì ([revokeNeed], [revokeAll]). La morte
 *   dell'app ([callerGone]) cancella **solo** le immagini trovate: una modifica o una trascrizione sono pagate.
 * - **I file** stanno in [directory]`/<tipo>/` con nomi a caso (che non dicono niente del gettone); le voci `edit` e
 *   `transcript` anche nell'[index] durevole, scritto **prima** che la voce si veda. Se l'indice non scrive (il disco
 *   pieno), un risultato pagato si consegna lo stesso, solo in memoria, e il registro lo dice ([log]): perdere una cosa
 *   pagata e' peggio che perderla a un riavvio. Si riprova a scriverlo a ogni [regrant].
 * - **All'avvio** ([sweep] con `startup`, **una volta sola** per registro): si rileggono le voci pagate; si tolgono quelle
 *   scadute, senza file o non piu' volute ([sweep] `keep`), i file senza voce e i temporanei di un processo morto. **Se
 *   l'indice non si legge**, i file pagati restano dove sono (si toglie solo il gratuito) e la lettura si riprova a ogni
 *   [sweep]. I temporanei nati in questo processo ([newFile]) non si toccano mai.
 * - **I tetti** ([AiAssistResultLimits]): oltre, si tolgono le immagini trovate piu' vecchie (fino in fondo a tutti e tre i
 *   tetti); un lavoro nuovo che non ci starebbe si rifiuta **prima** di spendere, e uno ammesso **prenota** il suo posto
 *   ([admit]: `no_space`, `queue_full`).
 * - **Niente indirizzi, gettoni o percorsi nei registri** ([log]: codici e conteggi, come SEC-35).
 *
 * @param authority `<pampai>.ai.result` ([AiAssistResults.authority]).
 * @param uidOf l'uid di un pacchetto, dal sistema (`PackageManager.getPackageUid`); null se non c'e'.
 * @param clock l'ora dell'epoca (le scadenze sopravvivono a un riavvio).
 * @param schedule fa partire un lavoro dopo tanti millisecondi; torna come annullarlo. Le scadenze si controllano anche a
 *   ogni chiamata e in [sweep]: un timer perso non lascia un file leggibile.
 * @param monotonic l'orologio monotono delle scadenze delle prenotazioni.
 *
 * **Fuori dai lucchetti**, sempre: ogni chiamata all'indice ([AiAssistResultIndex]), ogni [revoke] (`revokeUriPermission`)
 * e ogni cancellazione di file. Sotto il lucchetto del registro restano solo la tabella in memoria, i tempi e [grant] (un
 * permesso dato sotto il lucchetto non arriva mai dopo il `revoke` di un rilascio).
 */
class AiAssistResultRegistry(
  val authority: String,
  private val directory: File,
  private val index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
  private val uidOf: (packageName: String) -> Int?,
  private val grant: (packageName: String, uri: String) -> Unit = { _, _ -> },
  private val revoke: (packageName: String, uri: String) -> Unit = { _, _ -> },
  val limits: AiAssistResultLimits = AiAssistResultLimits(),
  private val clock: () -> Long = { System.currentTimeMillis() },
  private val schedule: (delayMillis: Long, task: () -> Unit) -> (() -> Unit) = { _, _ -> {} },
  private val log: ((String) -> Unit)? = null,
  private val random: SecureRandom = SecureRandom(),
  /**
   * L'orologio **monotono** delle prenotazioni (millisecondi che non saltano col fuso o con l'ora di rete): le prenotazioni
   * vivono in memoria, quindi basta un orologio del processo. Di serie `System.nanoTime`; in Android
   * [AiAssistResults.registry] passa `SystemClock.elapsedRealtime`, che conta anche il sonno profondo.
   */
  private val monotonic: () -> Long = { System.nanoTime() / 1_000_000L },
) {
  private val lock = Any()
  internal val transcriptionLedger = AiAssistTranscribeLedger(directory)
  internal val transcriptionSettlements = AiAssistSettlements(directory)
  private val entries = LinkedHashMap<String, Entry>()

  /** Le prenotazioni vive ([admit]), per identita'. */
  private val reservations = LinkedHashSet<AiAssistResultReservation>()

  /** I temporanei nati in questo processo ([newFile]): la pulizia d'avvio non li tocca. */
  private val born = HashSet<String>()

  /** La pulizia d'avvio e' gia' stata fatta (una volta per registro). */
  private var startupDone = false

  /** La lettura dell'indice all'avvio non e' riuscita: si riprova a ogni [sweep], senza toccare i file pagati intanto. */
  private var indexPending = false

  /** Il `keep` dell'avvio, per riprovare la lettura dell'indice con la stessa regola. */
  private var startupKeep: (AiAssistResultRecord) -> Boolean = { true }

  /** La rilettura dell'indice e' in corso (una alla volta). */
  private var restoring = false

  /**
   * Le voci tolte dalla tabella ma non ancora sistemate (permesso, file, riga: [drop] fuori dal lucchetto). La rilettura
   * dell'indice non le riprende.
   */
  private val removing = HashSet<String>()

  /**
   * R39.5 · IA-1 · Le voci pagate che la rilettura dell'indice ha saltato, perché il disco non sa dire se il loro file c'è. Non
   * si offrono, ma un rilascio o una revoca valgono anche per loro: prima, tornato il disco, tornavano leggibili.
   */
  private val skipped = HashMap<String, AiAssistResultRecord>()

  /** Gli id dei risultati in pubblicazione (fra [stage] e la fine di [reveal] o [abandon]): la rilettura non li tocca. */
  private val stagedIds = HashSet<String>()

  /**
   * Le revoche (il «no» all'app o a un bisogno, la morte dell'app) contate, e quelle arrivate mentre una pubblicazione
   * scriveva l'indice fuori dal lucchetto ([stage]): quando la voce diventa visibile ([reveal]) si controlla se una revoca
   * arrivata nel frattempo la toglierebbe.
   */
  private var revocationCount = 0L
  private val revocations = ArrayList<Revocation>()
  private val staging = ArrayList<Long>()

  private class Revocation(val count: Long, val error: AiAssistError, val matches: (AiAssistResultRecord) -> Boolean)

  // Le sole voci P-36 riprese dal disco attendono il confronto con la tabella dei lavori.
  // Vale anche se il grafo ha già avviato sweep o se l'indice torna disponibile in ritardo.
  private var transcriptOwners: MutableMap<String, Pair<String, String>>? = null
  private val AiAssistResultRecord.managedTranscript get() =
    kind == AiAssistResult.KindTranscript && need == AiAssistError.NeedsTranscribe && opId != null

  private fun readable(entry: Entry): Boolean = !entry.pending && !entry.retiring &&
    (!entry.record.managedTranscript || !transcriptionLedger.blocksReading(entry.record.packageName))

  internal fun reconcileTranscripts(owners: Map<String, Pair<String, String>>) {
    val gone = synchronized(lock) {
      transcriptOwners = owners.toMutableMap()
      entries.values.filter { it.record.managedTranscript }.mapNotNull { e ->
        val r = e.record
        if (owners[r.id] == (r.packageName to r.opId)) {
          e.pending = false
          null
        } else e
      }.onEach { removeLocked(it.record.id) }
    }
    gone.forEach { drop(it) }
  }

  /** I parziali sperimentali duravano sette giorni. Si rispetta il permesso residuo già concesso.
   * L'id proviene dalla riga del parziale, mai dal solo jobId, che può avere già un definitivo. */
  internal fun limitPartial(packageName: String, jobId: String, id: String, partialAt: Long) {
    synchronized(lock) {
      val e = entries[id] ?: return
      val r = e.record
      if (r.packageName != packageName || r.opId != jobId || r.kind != AiAssistResult.KindTranscript) return
      val end = r.grantUntilMillis ?: (partialAt + limits.transcriptGrantMillis)
      if (r.expiresAtMillis <= end) return
      e.record = r.copy(expiresAtMillis = end)
      armLocked(e)
    }
  }

  internal fun forgetTranscript(packageName: String, jobId: String) = forgetTranscript(packageName, jobId, null)

  /** Per un rilascio confermato in ritardo, limitare la pulizia agli ID della generazione del rilascio. */
  internal fun forgetTranscript(packageName: String, jobId: String, ids: Set<String>?) {
    val owner = packageName to jobId
    synchronized(lock) {
      transcriptOwners?.entries?.removeAll { it.value == owner && (ids == null || it.key in ids) }
    }
    removeWhere(null) {
      it.kind == AiAssistResult.KindTranscript && it.packageName == packageName && it.opId == jobId &&
        (ids == null || it.id in ids)
    }
  }

  internal class Entry(var record: AiAssistResultRecord, val file: File) {
    /** Presa da [skipped] e non dalla tabella: è già fra quelle da sistemare. */
    var fromSkipped = false
    var pending = false
    var retiring = false
    var granted = false
    var grantUntil: Long? = record.grantUntilMillis
    /** La voce sta nell'indice durevole (falso: un risultato pagato consegnato solo in memoria). */
    var durable = false
    var expiryTimer: (() -> Unit)? = null
    var grantTimer: (() -> Unit)? = null
  }

  /** Un risultato pronto (spostato, pesato, con l'impronta) ma non ancora visibile. Per l'ospite ([AiAssistHost.publishResult]). */
  internal class Prepared(val record: AiAssistResultRecord, val file: File, val reservation: AiAssistResultReservation?)

  /** Un risultato con la riga dell'indice gia' scritta (o no: [indexed]), fuori dai lucchetti; [count] il conto delle revoche di allora. */
  internal class Staged(val prepared: Prepared, val count: Long, val indexed: Boolean) {
    @Volatile var closed = false
  }

  /**
   * L'esito di [reveal]: visibile, o rifiutato (da abbandonare con [abandon]). In tutti e due i casi le voci da togliere
   * ([drops]: scadute, tolte per fare posto) si sistemano con [finish] **fuori dai lucchetti**, anche da quello dell'ospite.
   */
  internal sealed interface Revealed {
    val drops: List<Entry>
    class Ok(val result: AiAssistResult, override val drops: List<Entry>) : Revealed
    class Rejected(val error: AiAssistError, override val drops: List<Entry>) : Revealed
  }

  // ── per chi produce (l'ospite delle modifiche, della trascrizione, delle immagini) ────────────────────────────

  /** Un file nuovo, ancora senza voce, nella cartella di [kind]: chi produce ci scrive, poi [publish]. */
  fun newFile(kind: String): File {
    require(kind in AiAssistResult.Kinds) { "tipo sconosciuto: $kind" }
    val dir = File(directory, kind).apply { mkdirs() }
    val file = File(dir, ".${token()}.part")
    synchronized(lock) { born += keyOf(file) }
    return file
  }

  /**
   * Un lavoro nuovo di [kind] per [packageName], di [bytes] byte attesi, ci sta? Da chiamare **prima di spendere** (prima
   * del posto, prima della rete). Con le sole modifiche e trascrizioni (e le prenotazioni vive) oltre i tetti torna
   * [AiAssistResultAdmission.Refused] con `queue_full` (una trascrizione, se mancano le voci) o `no_space`; le immagini
   * trovate contano come posto libero, perche' [publish] le toglie. Altrimenti **prenota** il posto
   * ([AiAssistResultAdmission.Admitted]): la prenotazione conta finche' [publish] non la consuma o non si annulla (sempre
   * in un `use {}`). [need] e' il bisogno del sì per cui si lavora: il suo «no» toglie anche la prenotazione.
   */
  fun admit(packageName: String, kind: String, bytes: Long, need: String? = null): AiAssistResultAdmission {
    require(kind in AiAssistResult.Kinds) { "tipo sconosciuto: $kind" }
    require(bytes >= 0) { "peso negativo" }
    val dropped = ArrayList<Entry>()
    val out = synchronized(lock) {
      dropped += expiredLocked()
      pruneReservationsLocked()
      val mine = entries.values.filter { it.record.packageName == packageName }
      val mineEvictable = mine.filter { it.record.kind in AiAssistResult.Evictable }
      val myReserved = reservations.filter { it.packageName == packageName }
      val allEvictable = entries.values.filter { it.record.kind in AiAssistResult.Evictable }
      val count = mine.size - mineEvictable.size + myReserved.size + 1
      val myBytes = mine.sumOf { it.record.bytes } - mineEvictable.sumOf { it.record.bytes } + myReserved.sumOf { it.bytes } + bytes
      val allBytes = entries.values.sumOf { it.record.bytes } - allEvictable.sumOf { it.record.bytes } + reservations.sumOf { it.bytes } + bytes
      val error = when {
        count > limits.maxPerApp ->
          if (kind == AiAssistResult.KindTranscript) AiAssistError(AiAssistError.QueueFull) else AiAssistError(AiAssistError.NoSpace)
        myBytes > limits.maxBytesPerApp || allBytes > limits.maxBytesTotal -> AiAssistError(AiAssistError.NoSpace)
        else -> null
      }
      if (error != null) {
        AiAssistResultAdmission.Refused(error)
      } else {
        val reservation = AiAssistResultReservation(
          this, packageName, kind, bytes, need?.takeIf { AiAssistConsentNeeds.known(it) }, monotonic() + limits.reservationMillis,
        )
        AiAssistResultAdmission.Admitted(reservation.also { reservations += it })
      }
    }
    dropped.forEach { drop(it) }
    if (out is AiAssistResultAdmission.Refused) note("risultati: lavoro rifiutato (${out.error.code})")
    return out
  }

  /**
   * Pubblica [file] (gia' scritto, di solito da [newFile]) come risultato di [kind] per [packageName]: lo sposta nella sua
   * cartella con un nome a caso, ne calcola peso e SHA-256, scrive la voce nell'indice (se pagata) **prima** di renderla
   * visibile, toglie le immagini trovate piu' vecchie se serve posto e da' il permesso di sola lettura al solo
   * [packageName]. Consuma la [reservation] di [admit], se c'e'. Un risultato pagato non si rifiuta qui (l'ha gia' fatto
   * [admit] prima di spendere): solo le immagini trovate, se non c'e' posto (`no_space`). Per pubblicare **solo se il sì
   * c'e' ancora**, l'ospite ha [AiAssistHost.publishResult].
   *
   * @param mode `once` o `ttl` ([AiAssistResult.defaultMode]); una modifica o una trascrizione sono sempre `ttl`.
   * @param ttlMillis la vita del file; [grantMillis] quella del permesso (null: fino alla scadenza).
   * @param need il bisogno del sì che ha prodotto il risultato: la sua revoca lo toglie ([revokeNeed]).
   * @throws AiAssistException con `not_authorized` se il pacchetto non c'e', `no_space` per un'immagine senza posto.
   */
  fun publish(
    packageName: String,
    kind: String,
    mime: String,
    file: File,
    mode: String = AiAssistResult.defaultMode(kind),
    ttlMillis: Long = limits.ttlOf(kind),
    grantMillis: Long? = limits.grantOf(kind),
    opId: String? = null,
    need: String? = null,
    reservation: AiAssistResultReservation? = null,
  ): AiAssistResult = commit(prepare(packageName, kind, mime, file, mode, ttlMillis, grantMillis, opId, need, reservation))

  /** Il primo passo di [publish], senza lucchetto: i controlli, lo spostamento, il peso e l'impronta. */
  internal fun prepare(
    packageName: String,
    kind: String,
    mime: String,
    file: File,
    mode: String = AiAssistResult.defaultMode(kind),
    ttlMillis: Long = limits.ttlOf(kind),
    grantMillis: Long? = limits.grantOf(kind),
    opId: String? = null,
    need: String? = null,
    reservation: AiAssistResultReservation? = null,
  ): Prepared {
    // Un argomento sbagliato non lascia niente: ne' il temporaneo ne' la prenotazione.
    try {
      require(kind in AiAssistResult.Kinds) { "tipo sconosciuto: $kind" }
      require(mode == AiAssistResult.ModeOnce || mode == AiAssistResult.ModeTtl) { "modo sconosciuto: $mode" }
      require(mode == AiAssistResult.ModeTtl || kind !in AiAssistResult.Durable) { "una modifica o una trascrizione si leggono piu' volte (ttl)" }
      require(ttlMillis > 0) { "scadenza non positiva" }
      require(reservation == null || (reservation.packageName == packageName && reservation.kind == kind)) { "prenotazione d'altri" }
    } catch (e: IllegalArgumentException) {
      discard(file, reservation)
      throw e
    }
    val uid = uidOf(packageName) ?: run {
      discard(file, reservation)
      throw AiAssistException(AiAssistError(AiAssistError.NotAuthorized))
    }
    val dir = File(directory, kind).apply { mkdirs() }
    // Il nome del file non dice niente del gettone: due numeri a caso diversi. Fino a che la voce non si vede, il file e'
    // fra i «nati qui»: nessuna pulizia lo prende per un file senza voce.
    val target = File(dir, "r" + token())
    synchronized(lock) { born += keyOf(target) }
    try {
      if (!file.renameTo(target)) {
        try {
          file.copyTo(target, overwrite = false)
        } finally {
          file.delete()
        }
      }
    } catch (e: Exception) {
      discard(target, null)
      discard(file, reservation)
      throw e
    }
    synchronized(lock) { born -= keyOf(file) }
    val (bytes, sha) = try {
      digestOf(target)
    } catch (e: Exception) {
      discard(target, reservation)
      throw e
    }
    val now = clock()
    val record = AiAssistResultRecord(
      id = token(),
      packageName = packageName,
      uid = uid,
      kind = kind,
      mime = mime.take(120),
      file = "$kind/${target.name}",
      bytes = bytes,
      sha256 = sha,
      mode = mode,
      createdAtMillis = now,
      expiresAtMillis = now + ttlMillis,
      grantUntilMillis = grantMillis?.let { now + it },
      opId = opId?.take(AiAssistProtocol.MaxIdChars),
      name = "aria-${nameNumber(packageName)}${extensionOf(mime)}",
      need = need?.takeIf { AiAssistConsentNeeds.known(it) },
    )
    return Prepared(record, target, reservation)
  }

  /**
   * Il secondo passo di [publish]: la riga dell'indice **fuori da ogni lucchetto** ([stage]: una scrittura lenta di Room non
   * ferma `getType`, `query` e le chiamate dell'ospite), poi la voce visibile, solo in memoria, sotto il lucchetto ([reveal]).
   * Una revoca arrivata in mezzo la rifiuta: la riga e il file se ne vanno ([abandon]).
   */
  internal fun commit(p: Prepared): AiAssistResult {
    val staged = stage(p)
    val out = try {
      reveal(staged)
    } catch (t: Throwable) {
      abandon(staged)
      throw t
    }
    finish(out)
    return when (out) {
      is Revealed.Ok -> out.result
      is Revealed.Rejected -> {
        abandon(staged)
        throw AiAssistException(out.error)
      }
    }
  }

  /** Sistema le voci tolte da [reveal] (permesso, file, riga), fuori da ogni lucchetto. */
  internal fun finish(out: Revealed) {
    out.drops.forEach { drop(it) }
  }

  /** La riga dell'indice di un risultato pagato, scritta fuori dai lucchetti; il conto delle revoche di adesso. */
  internal fun stage(p: Prepared): Staged {
    val count = synchronized(lock) {
      staging += revocationCount
      stagedIds += p.record.id
      revocationCount
    }
    val indexed = p.record.kind in AiAssistResult.Durable && runCatching { index.put(p.record) }.isSuccess
    return Staged(p, count, indexed)
  }

  /**
   * La voce diventa visibile (sotto il lucchetto, solo in memoria: niente Room qui), se nessuna revoca arrivata dopo [stage]
   * la toglierebbe e se c'e' posto per un'immagine. Altrimenti [Revealed.Rejected]: chi chiama fa [abandon] fuori dai lucchetti.
   */
  internal fun reveal(s: Staged): Revealed {
    val p = s.prepared
    val record = p.record
    val evicted = ArrayList<Entry>()
    val dropped = ArrayList<Entry>()
    val entry = Entry(record, p.file)
    val refusal: AiAssistError? = synchronized(lock) {
      val revoked = revocations.firstOrNull { it.count > s.count && it.matches(record) }?.error
      finishStagingLocked(s)
      dropped += expiredLocked()
      pruneReservationsLocked()
      when {
        revoked != null -> revoked
        else -> {
          p.reservation?.let { reservations -= it }
          val room = roomFor(record, evicted)
          if (record.kind in AiAssistResult.Evictable && !room) {
            evicted.clear()
            AiAssistError(AiAssistError.NoSpace)
          } else {
            evicted.forEach { removeLocked(it.record.id) }
            entry.durable = s.indexed
            entries[record.id] = entry
            born -= keyOf(p.file)
            entry.granted = true
            runCatching { grant(record.packageName, uriOf(record.id)) }
            armLocked(entry)
            null
          }
        }
      }
    }
    // Niente drop qui: [reveal] gira anche sotto il lucchetto dell'ospite. Le voci tolte le sistema [finish].
    val drops = dropped + evicted
    if (refusal != null) {
      note("risultati: rifiutato prima di vedersi (${refusal.code})")
      return Revealed.Rejected(refusal, drops)
    }
    if (record.kind in AiAssistResult.Durable && !s.indexed) note("risultati: indice non scritto, un ${record.kind} solo in memoria")
    note("risultati: pubblicato un ${record.kind} (${record.mode}, ${record.bytes} byte)")
    return Revealed.Ok(entry.result(), drops)
  }

  /** Un risultato preparato che non si vedra' mai: la riga dell'indice, il file, la prenotazione. Fuori dai lucchetti. */
  internal fun abandon(s: Staged) {
    synchronized(lock) { finishStagingLocked(s) }
    if (s.indexed) runCatching { index.remove(s.prepared.record.id) }
    discard(s.prepared.file, s.prepared.reservation)
  }

  private fun finishStagingLocked(s: Staged) {
    if (s.closed) return
    s.closed = true
    staging.remove(s.count)
    stagedIds -= s.prepared.record.id
    val oldest = staging.minOrNull()
    if (oldest == null) revocations.clear() else revocations.removeAll { it.count <= oldest }
  }

  /** Un file non pubblicato e la sua prenotazione se ne vanno. */
  internal fun discard(file: File, reservation: AiAssistResultReservation?) {
    runCatching { file.delete() }
    synchronized(lock) {
      born -= keyOf(file)
      reservation?.let { reservations -= it }
    }
  }

  internal fun reserved(reservation: AiAssistResultReservation): Boolean = synchronized(lock) {
    pruneReservationsLocked()
    reservation in reservations
  }

  internal fun cancel(reservation: AiAssistResultReservation) { synchronized(lock) { reservations -= reservation } }

  /** PampAI chiude, o l'utente spegne l'assistenza (`AiAssistHost.cancelAll`): via tutte le prenotazioni. */
  fun cancelReservations() { synchronized(lock) { reservations.clear() } }

  /** Le prenotazioni scadute se ne vanno (la rete di sicurezza di una prenotazione dimenticata). */
  private fun pruneReservationsLocked() {
    val now = monotonic()
    reservations.removeAll { it.expiresAtMillis <= now }
  }

  // ── per l'app che chiede (attraverso l'ospite) ────────────────────────────────────────────────────────────────

  /** Il risultato [id] di [packageName], se c'e' ancora; null per uno scaduto, rilasciato, letto (`once`) o d'altri. */
  fun get(packageName: String, id: String): AiAssistResult? = locked {
    entries[id]?.takeIf { readable(it) && it.record.packageName == packageName }?.result()
  }

  /** I risultati vivi del lavoro [opId] di [packageName] (una modifica, una trascrizione), per lo stato dopo una caduta. */
  fun forOp(packageName: String, opId: String): List<AiAssistResult> = locked {
    entries.values.filter { readable(it) && it.record.packageName == packageName && it.record.opId == opId }.map { it.result() }
  }

  /** P-109. Solo una modifica viva e già indicizzata. L'ospite legge l'intestazione fuori dal lock per
   * completare anche una ricevuta R38 interrotta. Il permesso per l'app passa sempre da [regrant]. */
  internal fun savedEditFile(packageName: String, opId: String, id: String): File? = locked {
    entries[id]?.takeIf {
      it.durable && readable(it) && it.record.kind == AiAssistResult.KindEdit &&
        it.record.packageName == packageName && it.record.opId == opId
    }?.file
  }

  /**
   * **Un permesso nuovo** per il risultato [id] di [packageName] (lo stato di una modifica o di una trascrizione dopo una
   * caduta dell'app, di PampAI o un riavvio del telefono): lo stesso indirizzo, di nuovo leggibile; per una trascrizione
   * per altri [AiAssistResultLimits.transcriptGrantMillis] (il tempo di prima si annulla). Null se non c'e' piu', non e'
   * suo, o se l'app e' stata reinstallata (l'uid non e' piu' quello della voce: la voce se ne va).
   */
  fun regrant(packageName: String, id: String): AiAssistResult? {
    val uid = uidOf(packageName)
    val dropped = ArrayList<Entry>()
    var renewed: Entry? = null
    val out = synchronized(lock) {
      dropped += expiredLocked()
      val e = entries[id]?.takeIf { readable(it) && it.record.packageName == packageName && it.record.mode != AiAssistResult.ModeOnce }
      when {
        e == null -> null
        uid != e.record.uid -> {
          removeLocked(id)
          dropped += e
          null
        }
        else -> {
          e.granted = true
          e.grantUntil = limits.grantOf(e.record.kind)?.let { clock() + it }
          e.record = e.record.copy(grantUntilMillis = e.grantUntil)
          e.grantTimer?.let { runCatching { it() } }
          e.grantTimer = e.grantUntil?.let { until -> runCatching { schedule((until - clock()).coerceAtLeast(1L)) { sweep() } }.getOrNull() }
          runCatching { grant(packageName, uriOf(id)) }
          renewed = e
          e.result()
        }
      }
    }
    dropped.forEach { drop(it) }
    // La riga dell'indice, fuori dal lucchetto. Se intanto la voce e' stata rilasciata (o revocata), la riga si toglie di
    // nuovo: un rinnovo non rimette nell'indice una voce che non c'e' piu'.
    renewed?.takeIf { it.record.kind in AiAssistResult.Durable }?.let { e ->
      val written = runCatching { index.put(e.record) }.isSuccess
      val alive = synchronized(lock) {
        (entries[id] === e).also { if (it && written) e.durable = true }
      }
      if (!alive && written) runCatching { index.remove(id) }
      // La scrittura fuori lock può avere attraversato un no e un nuovo sì.
      if (!alive || !synchronized(lock) { entries[id] === e && readable(e) }) return null
    }
    if (out != null) note("risultati: permesso rinnovato") else if (dropped.isNotEmpty()) note("risultati: app reinstallata o voce scaduta")
    return out
  }

  /**
   * `result_release`: toglie il permesso e cancella i risultati [ids] di [packageName]. Si puo' ripetere; gli id d'altri o
   * che non ci sono si ignorano. Torna quanti ne ha tolti.
   */
  fun release(packageName: String, ids: Collection<String>): Int {
    val wanted = ids.toSet()
    val gone = removeWhere(null) { it.packageName == packageName && it.id in wanted }
    if (gone > 0) note("risultati: rilasciati $gone")
    return gone
  }

  /**
   * P-31c · La revoca del sì per [need]: via i risultati di [packageName] prodotti con quel bisogno, e con quelli che ci
   * stanno dentro ([AiAssistConsentNeeds.covered]: il «no» alle immagini toglie anche quelle della galleria), e le
   * prenotazioni per quei bisogni. Una voce senza bisogno segue il suo tipo ([AiAssistConsentNeeds.resultKinds]). Vale
   * anche per un risultato che si stava pubblicando: non si vedra'.
   */
  fun revokeNeed(packageName: String, need: String) {
    retire(beginRevocation(packageName, need))
  }

  /** In memoria, prima di scrivere il no. Le voci restano presenti fino a consentChanged
   * (P-31a), ma sono già illeggibili anche se nel frattempo arriva un nuovo sì. */
  internal fun beginRevocation(packageName: String, need: String): List<Entry> {
    val all = need == AiAssistError.NeedsApp
    val covered = AiAssistConsentNeeds.covered(need)
    val kinds = AiAssistConsentNeeds.resultKinds(need)
    val error = if (all) AiAssistError(AiAssistError.NotAuthorized)
      else AiAssistError(AiAssistError.ConsentRequired, needs = setOf(need))
    return synchronized(lock) {
      reservations.removeAll { it.packageName == packageName && (all || it.need != null && it.need in covered) }
      if (all || AiAssistError.NeedsTranscribe in covered) {
        transcriptOwners?.values?.removeAll { it.first == packageName }
      }
      val matches: (AiAssistResultRecord) -> Boolean = {
        it.packageName == packageName && (all || (it.need?.let { n -> n in covered } ?: (it.kind in kinds)))
      }
      recordRevocationLocked(error, matches)
      entries.values.filter { matches(it.record) }.onEach { it.retiring = true } + takeSkippedLocked(matches)
    }
  }

  /** Le parti possono aver già tolto la propria voce. Il ritiro tardivo non ripete mai
   * la selezione per app o bisogno, che ora potrebbe includere ammissioni successive. */
  internal fun retire(batch: List<Entry>) {
    if (batch.isEmpty()) return
    val gone = synchronized(lock) {
      batch.mapNotNull { e -> if (e.fromSkipped) e else if (entries[e.record.id] === e) removeLocked(e.record.id) else null }
    }
    gone.forEach { drop(it) }
    if (gone.isNotEmpty()) note("risultati: revocati ${gone.size}")
  }

  /** Via i risultati dei tipi [kinds] di [packageName] (qualunque bisogno). */
  fun revoke(packageName: String, kinds: Set<String>) {
    if (kinds.isEmpty()) return
    val gone = removeWhere(AiAssistError(AiAssistError.ConsentRequired)) { it.packageName == packageName && it.kind in kinds }
    if (gone > 0) note("risultati: revocati $gone")
  }

  /** Il «no» all'app, o «Dimentica»: via tutti i suoi risultati, anche quelli pagati, e le sue prenotazioni. */
  fun revokeAll(packageName: String) {
    retire(beginRevocation(packageName, AiAssistError.NeedsApp))
  }

  /**
   * L'app e' morta (il suo canale di ritorno): via **solo** le sue immagini trovate e le miniature (si rifanno) e le
   * prenotazioni per loro. Una modifica o una trascrizione restano: lo stato le riconsegna quando l'app torna (R-1, S-2).
   * Vale per **tutto il pacchetto**: se l'app ha piu' processi, la morte di uno toglie anche le immagini degli altri (si
   * rifanno; il pacchetto e' quello che il sistema da' per l'uid).
   */
  fun callerGone(packageName: String) {
    synchronized(lock) { reservations.removeAll { it.packageName == packageName && it.kind in AiAssistResult.Evictable } }
    val gone = removeWhere(AiAssistError(AiAssistError.Cancelled)) { it.packageName == packageName && it.kind in AiAssistResult.Evictable }
    if (gone > 0) note("risultati: app sparita, tolte $gone immagini")
  }

  /** Le voci vive (di [packageName], o di tutti). */
  fun live(packageName: String? = null): Int = locked {
    entries.values.count { packageName == null || it.record.packageName == packageName }
  }

  /**
   * La pulizia. Sempre: via le voci scadute (file, permesso, indice) e i permessi scaduti (la voce resta).
   *
   * All'avvio di PampAI ([startup], **una volta sola** per registro: le chiamate dopo fanno solo la pulizia di sempre): si
   * rileggono dall'indice le voci pagate che hanno ancora il file e per cui [keep] e' vero (le trascrizioni dei lavori
   * vivi: decide chi tiene i lavori, B § 4); si tolgono le altre, i file senza voce e i temporanei di un processo morto. Le
   * immagini trovate di un processo morto (stavano in memoria) se ne vanno. **Se l'indice non si legge**, i file pagati
   * restano dove sono e la lettura si riprova a ogni pulizia dopo. Il permesso dopo un riavvio del telefono lo ridà [regrant].
   */
  fun sweep(startup: Boolean = false, keep: (AiAssistResultRecord) -> Boolean = { true }) {
    val first = startup && synchronized(lock) {
      if (startupDone) false else { startupDone = true; indexPending = true; startupKeep = keep; true }
    }
    if (first || synchronized(lock) { indexPending }) restore(synchronized(lock) { startupKeep }, first)
    val dropped = ArrayList<Entry>()
    val ungranted = synchronized(lock) {
      dropped += expiredLocked()
      pruneReservationsLocked()
      val now = clock()
      entries.values.filter { e -> e.granted && e.grantUntil?.let { it <= now } == true }.onEach { it.granted = false }
    }
    dropped.forEach { drop(it) }
    for (e in ungranted) {
      val pkg = e.record.packageName
      val uri = uriOf(e.record.id)
      runCatching { revoke(pkg, uri) }
      // Un rinnovo arrivato mentre il permesso si toglieva: l'ultima parola sul sistema dev'essere il permesso dato.
      val regive = synchronized(lock) { entries[e.record.id] === e && e.granted }
      if (regive) runCatching { grant(pkg, uri) }
    }
    if (dropped.isNotEmpty()) note("risultati: scaduti ${dropped.size}")
  }

  /** L'avvio: rilegge l'indice e toglie i file senza voce. Senza indice leggibile tocca solo il gratuito e i temporanei. */
  private fun restore(keep: (AiAssistResultRecord) -> Boolean, first: Boolean) {
    // Una rilettura alla volta; le voci tolte mentre gira (un rilascio, una revoca) non si riprendono.
    val mine = synchronized(lock) {
      if (restoring) false else { restoring = true; true }
    }
    if (!mine) return
    try {
      restoreLocked(keep, first)
    } finally {
      synchronized(lock) { restoring = false }
    }
  }

  private fun restoreLocked(keep: (AiAssistResultRecord) -> Boolean, first: Boolean) {
    val records = try {
      index.all()
    } catch (e: Exception) {
      null
    }
    if (records == null) {
      note("risultati: indice non leggibile, i file pagati restano")
      if (first) removeOrphans(durableToo = false)
      return
    }
    val now = clock()
    var restored = 0
    var removed = 0
    var unsure = 0
    for (record in records) {
      val file = File(directory, record.file)
      // R39.5 · IA-1 · Il file di una voce pagata e ancora valida che non si vede, senza che il disco dica «non c'è»: la voce e
      // il file restano, e si riguardano alla pulizia dopo. Prima una foto o una trascrizione già pagate si buttavano.
      // Una riga rovinata che punta fuori dalla cartella no: nel dubbio non finirebbe mai.
      if (record.kind in AiAssistResult.Durable && record.expiresAtMillis > now && inside(file) && !file.isFile && !Files.notExists(file.toPath())) {
        synchronized(lock) { if (!busyLocked(record, file)) skipped[record.id] = record }
        unsure++
        continue
      }
      synchronized(lock) { skipped -= record.id }
      val valid = record.kind in AiAssistResult.Durable && record.expiresAtMillis > now && safe(file) && file.isFile && runCatching { keep(record) }.getOrDefault(true)
      if (!valid) {
        // Una voce viva, una in pubblicazione (la riga appena scritta, il file fra i «nati qui») o una tolta ma non ancora
        // sistemata non si tocca: ci pensa chi la sta trattando.
        val live = synchronized(lock) { busyLocked(record, file) }
        if (!live) {
          if (record.managedTranscript) runCatching { revoke(record.packageName, uriOf(record.id)) }
          runCatching { index.remove(record.id) }
          if (safe(file)) file.delete()
          removed++
        }
        continue
      }
      var orphan: Entry? = null
      synchronized(lock) {
        if (!busyLocked(record, file) && file.isFile) {
          val owners = transcriptOwners
          if (record.managedTranscript && owners != null && owners[record.id] != (record.packageName to record.opId)) {
            removing += record.id
            orphan = Entry(record, file)
            return@synchronized
          }
          // Il permesso di Android regge la morte di PampAI ma non il riavvio del telefono: la voce lo crede vivo fino alla
          // sua scadenza, e se non c'e' piu' lo ferma il sistema prima di arrivare qui. Lo stato ne da' uno nuovo.
          val entry = Entry(record, file).apply {
            pending = record.managedTranscript && owners == null
            granted = record.grantUntilMillis?.let { it > now } ?: true
            durable = true
          }
          entries[record.id] = entry
          armLocked(entry)
          restored++
        }
      }
      orphan?.let { drop(it); removed++ }
    }
    synchronized(lock) { indexPending = unsure > 0 }
    val orphans = removeOrphans(durableToo = unsure == 0)
    val waiting = if (unsure > 0) ", da riguardare $unsure" else ""
    note("risultati: avvio, ripresi $restored, tolti $removed, file senza voce $orphans$waiting")
  }

  /**
   * Toglie i file senza voce: i temporanei di un processo morto (mai quelli nati qui), le immagini trovate di un processo
   * morto e, con [durableToo] (solo con l'indice letto), i file pagati senza voce.
   */
  private fun removeOrphans(durableToo: Boolean): Int {
    val (known, mine) = synchronized(lock) { entries.values.map { keyOf(it.file) }.toSet() to born.toSet() }
    var orphans = 0
    directory.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
      val durableDir = dir.name in AiAssistResult.Durable
      dir.listFiles()?.forEach { f ->
        val key = keyOf(f)
        val temp = f.name.endsWith(".part")
        val eligible = f.isFile && key !in known && key !in mine && (temp || !durableDir || durableToo)
        if (eligible && f.delete()) orphans++
      }
    }
    return orphans
  }

  // ── per il provider ───────────────────────────────────────────────────────────────────────────────────────────

  /** Il gettone di `content://<autorita'>/r/<gettone>`; null per un indirizzo d'altra forma. */
  fun tokenOf(uri: String): String? {
    val prefix = "content://$authority${AiAssistResult.PathPrefix}"
    if (!uri.startsWith(prefix)) return null
    return uri.removePrefix(prefix).takeIf { it.matches(AiAssistResult.TokenShape) }
  }

  /**
   * Apre il risultato [token] per [callingUid]: il file vero, da aprire in sola lettura. Un gettone che non c'e' (scaduto,
   * rilasciato, gia' letto in modo `once`) da' [FileNotFoundException] con `result_gone`; un altro uid, o un permesso
   * scaduto, [SecurityException] con `not_authorized`. Una lettura `once` toglie subito il gettone e il permesso, e il file
   * sparisce [AiAssistResultLimits.onceGraceMillis] dopo (il descrittore aperto resta valido).
   */
  fun open(token: String, callingUid: Int): File {
    val dropped = ArrayList<Entry>()
    var timers: List<() -> Unit> = emptyList()
    val opened: Entry = try {
      synchronized(lock) {
        dropped += expiredLocked()
        val e = entries[token]?.takeIf(::readable) ?: throw FileNotFoundException(AiAssistError.ResultGone)
        if (e.record.uid != callingUid) throw SecurityException(AiAssistError.NotAuthorized)
        if (!e.granted || e.grantUntil?.let { it <= clock() } == true) throw SecurityException(AiAssistError.NotAuthorized)
        if (!e.file.isFile) {
          // R39.5 · IA-1 · Una cosa pagata si toglie solo se il file di sicuro non c'è; nel dubbio resta per la prossima apertura.
          if (e.record.kind !in AiAssistResult.Durable || Files.notExists(e.file.toPath())) {
            removeLocked(token)
            dropped += e
          }
          throw FileNotFoundException(AiAssistError.ResultGone)
        }
        if (e.record.mode == AiAssistResult.ModeOnce) {
          removeLocked(token)
          timers = listOfNotNull(e.expiryTimer, e.grantTimer)
          e.expiryTimer = null
          e.grantTimer = null
        }
        e
      }
    } finally {
      dropped.forEach { drop(it) }
    }
    val once = opened.record.mode == AiAssistResult.ModeOnce
    if (once) {
      // Una lettura `once` non passa da [drop]: non e' nell'indice, e il file sparisce col suo tempo.
      synchronized(lock) { removing -= opened.record.id }
      timers.forEach { runCatching { it() } }
      runCatching { revoke(opened.record.packageName, uriOf(opened.record.id)) }
      runCatching { schedule(limits.onceGraceMillis) { opened.file.delete() } }
      note("risultati: letto una volta")
    }
    return opened.file
  }

  /** Il risultato [token] visto da [callingUid] (il MIME per `getType`, il nome e il peso per `query`); null se non e' suo. */
  fun info(token: String, callingUid: Int): AiAssistResult? = locked {
    entries[token]?.takeIf { readable(it) && it.record.uid == callingUid }?.result()
  }

  // ── dentro ────────────────────────────────────────────────────────────────────────────────────────────────────

  /** [block] sotto il lucchetto, dopo aver tolto le voci scadute (il resto della pulizia fuori dal lucchetto). */
  private inline fun <T> locked(block: () -> T): T {
    val dropped = ArrayList<Entry>()
    val out = synchronized(lock) {
      dropped += expiredLocked()
      block()
    }
    dropped.forEach { drop(it) }
    return out
  }

  private fun Entry.result(): AiAssistResult = AiAssistResult(
    id = record.id, uri = uriOf(record.id), kind = record.kind, mime = record.mime, bytes = record.bytes, sha256 = record.sha256,
    mode = record.mode, expiresAtMillis = record.expiresAtMillis, opId = record.opId, name = record.name,
  )

  private fun uriOf(id: String) = "content://$authority${AiAssistResult.PathPrefix}$id"

  private fun token(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { random.nextBytes(it) })

  private fun keyOf(file: File): String = file.absoluteFile.normalize().path

  /** Il file sta davvero nella cartella dei risultati (un indice rovinato non fa cancellare altro). */
  private fun safe(file: File): Boolean = runCatching { file.canonicalPath.startsWith(directory.canonicalPath + File.separator) }.getOrDefault(false)

  /** Come [safe], ma solo dal percorso e senza chiedere niente al disco, che adesso può non rispondere. */
  private fun inside(file: File): Boolean = keyOf(file).startsWith(keyOf(directory) + File.separator)

  /**
   * Fa posto a [record] (sotto il lucchetto): toglie le immagini trovate piu' vecchie finche' **tutti e tre** i tetti tornano
   * (le voci per app, i byte per app, i byte in tutto), contando le prenotazioni vive; quelle tolte vanno in [evicted]. Vero
   * se alla fine ci sta; anche quando un tetto non si puo' rispettare (le sole voci pagate), gli altri si rispettano lo stesso.
   */
  private fun roomFor(record: AiAssistResultRecord, evicted: MutableList<Entry>): Boolean {
    fun live() = entries.values.filter { it !in evicted }
    fun oldest(filter: (Entry) -> Boolean) = live().filter { it.record.kind in AiAssistResult.Evictable && filter(it) }.minByOrNull { it.record.createdAtMillis }
    fun mine() = live().filter { it.record.packageName == record.packageName }
    val myReserved = reservations.filter { it.packageName == record.packageName }
    var ok = true
    while (mine().size + myReserved.size + 1 > limits.maxPerApp) {
      evicted += oldest { it.record.packageName == record.packageName } ?: run { ok = false; null } ?: break
    }
    while (mine().sumOf { it.record.bytes } + myReserved.sumOf { it.bytes } + record.bytes > limits.maxBytesPerApp) {
      evicted += oldest { it.record.packageName == record.packageName } ?: run { ok = false; null } ?: break
    }
    while (live().sumOf { it.record.bytes } + reservations.sumOf { it.bytes } + record.bytes > limits.maxBytesTotal) {
      evicted += oldest { true } ?: run { ok = false; null } ?: break
    }
    return ok
  }

  /**
   * Toglie le voci che [predicate] sceglie. Con [revocation] (una revoca, non un rilascio) la ricorda per le pubblicazioni
   * che stanno scrivendo l'indice fuori dal lucchetto: quella voce, quando arriva, non si vedra' ([reveal]).
   */
  private fun removeWhere(revocation: AiAssistError?, predicate: (AiAssistResultRecord) -> Boolean): Int {
    val dropped = ArrayList<Entry>()
    val gone = synchronized(lock) {
      dropped += expiredLocked()
      if (revocation != null) recordRevocationLocked(revocation, predicate)
      entries.values.filter { predicate(it.record) }.onEach { removeLocked(it.record.id) } + takeSkippedLocked(predicate)
    }
    (dropped + gone).forEach { drop(it) }
    return gone.size
  }

  /** Le voci saltate che [predicate] sceglie, tolte da lì e pronte per [drop] (sotto il lucchetto). */
  private fun takeSkippedLocked(predicate: (AiAssistResultRecord) -> Boolean): List<Entry> =
    skipped.values.filter(predicate).map { record ->
      skipped -= record.id
      removing += record.id
      Entry(record, File(directory, record.file)).apply { fromSkipped = true }
    }

  private fun recordRevocationLocked(error: AiAssistError, predicate: (AiAssistResultRecord) -> Boolean) {
    revocationCount++
    if (staging.isNotEmpty()) revocations += Revocation(revocationCount, error, predicate)
  }

  /** La riga [record] (col suo [file]) e' trattata da qualcuno: viva, in pubblicazione o tolta ma non ancora sistemata. */
  private fun busyLocked(record: AiAssistResultRecord, file: File): Boolean =
    record.id in entries || record.id in removing || record.id in stagedIds || keyOf(file) in born

  /**
   * Toglie la voce [id] dalla tabella (sotto il lucchetto). Fino alla fine di [drop] resta fra quelle «tolte ma non ancora
   * sistemate» ([removing]): la rilettura dell'indice non la riprende.
   */
  private fun removeLocked(id: String): Entry? {
    val entry = entries.remove(id)
    if (entry != null) removing += id
    return entry
  }

  /**
   * Via una voce gia' tolta dalla tabella: i tempi, il permesso, il file, l'indice. Ogni passo per conto suo, **fuori dal
   * lucchetto**; alla fine la voce esce da quelle da sistemare.
   */
  private fun drop(entry: Entry) {
    val timers = synchronized(lock) {
      listOfNotNull(entry.expiryTimer, entry.grantTimer).also { entry.expiryTimer = null; entry.grantTimer = null }
    }
    timers.forEach { runCatching { it() } }
    runCatching { revoke(entry.record.packageName, uriOf(entry.record.id)) }
    runCatching { if (safe(entry.file)) entry.file.delete() }
    if (entry.record.kind in AiAssistResult.Durable) runCatching { index.remove(entry.record.id) }
    synchronized(lock) { removing -= entry.record.id }
  }

  /** I tempi di una voce (sotto il lucchetto): la scadenza del file e, se c'e', quella del permesso. */
  private fun armLocked(entry: Entry) {
    val now = clock()
    entry.expiryTimer?.let { runCatching { it() } }
    entry.grantTimer?.let { runCatching { it() } }
    entry.expiryTimer = runCatching { schedule((entry.record.expiresAtMillis - now).coerceAtLeast(1L)) { sweep() } }.getOrNull()
    entry.grantTimer = entry.grantUntil?.let { until -> runCatching { schedule((until - now).coerceAtLeast(1L)) { sweep() } }.getOrNull() }
  }

  /** Le voci scadute, tolte dalla tabella (sotto il lucchetto; il resto lo fa [drop] fuori). */
  private fun expiredLocked(): List<Entry> {
    val now = clock()
    return entries.values.filter { it.record.expiresAtMillis <= now }.onEach { removeLocked(it.record.id) }
  }

  private val numbers = ConcurrentHashMap<String, Int>()

  private fun nameNumber(packageName: String): Int = numbers.merge(packageName, 1, Int::plus) ?: 1

  private fun note(message: String) { log?.let { runCatching { it(message) } } }

  private companion object {
    fun digestOf(file: File): Pair<Long, String> {
      val digest = MessageDigest.getInstance("SHA-256")
      var total = 0L
      FileInputStream(file).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          val n = input.read(buffer)
          if (n < 0) break
          digest.update(buffer, 0, n)
          total += n
        }
      }
      return total to digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun extensionOf(mime: String): String = when (mime.substringBefore(';').trim().lowercase()) {
      "image/jpeg" -> ".jpg"
      "image/png" -> ".png"
      "image/webp" -> ".webp"
      "image/heic" -> ".heic"
      "image/gif" -> ".gif"
      "application/json" -> ".json"
      "text/plain" -> ".txt"
      else -> ""
    }
  }
}

/**
 * R38 · P-31a · Il provider dei risultati, in PampAI: autorita' `<applicationId>.ai.result`, **non esportato**, con
 * `grantUriPermissions="true"`. Lo dichiara l'app ospite (il manifest di `engine-ai-bridge` non ha provider), con una
 * sottoclasse che da' il registro del processo:
 *
 * ```xml
 * <provider android:name=".assist.PampaiResultProvider"
 *     android:authorities="${applicationId}.ai.result" android:exported="false" android:grantUriPermissions="true" />
 * ```
 *
 * ```kotlin
 * class PampaiResultProvider : AiAssistResultProvider() {
 *   override fun registry() = (context!!.applicationContext as PampaiApp).graph.results
 * }
 * ```
 *
 * - `openFile` solo in lettura, **sul file vero** (si riapre e si salta): solo l'uid della voce, col permesso vivo;
 * - `getType` e `query` (`OpenableColumns`: un nome generico come `aria-1.jpg` e il peso) solo per lo stesso uid;
 * - niente scrittura, niente inserimenti.
 *
 * [AiAssistResults.requireDeclared] controlla la dichiarazione.
 */
abstract class AiAssistResultProvider : ContentProvider() {

  /** Il registro del processo (lo stesso oggetto che riceve l'ospite). */
  protected abstract fun registry(): AiAssistResultRegistry

  final override fun onCreate(): Boolean = true

  final override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw SecurityException("solo lettura")
    val registry = registry()
    val token = registry.tokenOf(uri.toString()) ?: throw FileNotFoundException(AiAssistError.ResultGone)
    val file = registry.open(token, Binder.getCallingUid())
    // Il file sparito (o non piu' leggibile) fra il controllo e l'apertura: per l'app e' «non c'e' piu'».
    return try {
      ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (e: FileNotFoundException) {
      throw FileNotFoundException(AiAssistError.ResultGone)
    }
  }

  final override fun getType(uri: Uri): String? {
    val registry = registry()
    val token = registry.tokenOf(uri.toString()) ?: return null
    return registry.info(token, Binder.getCallingUid())?.mime
  }

  final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
    val registry = registry()
    val token = registry.tokenOf(uri.toString()) ?: return null
    val result = registry.info(token, Binder.getCallingUid()) ?: return null
    val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }?.toTypedArray()
      ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    return MatrixCursor(columns, 1).apply {
      addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) result.name else result.bytes })
    }
  }

  // Niente scrittura.
  final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/** R38 · P-31a · Il provider dei risultati su Android: l'autorita', la cartella, il registro col sistema, il controllo. */
object AiAssistResults {
  /** Il suffisso dell'autorita' del provider dei risultati: `<pampai>.ai.result`. */
  const val AUTHORITY_SUFFIX = ".ai.result"

  private val timers: ScheduledExecutorService by lazy {
    Executors.newSingleThreadScheduledExecutor(ThreadFactory { r -> Thread(r, "fluid-ai-results-timer").apply { isDaemon = true } })
  }

  /** L'autorita' del provider dei risultati di [context]: `<applicationId>.ai.result`. */
  fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX

  /** La cartella dei risultati: `noBackupFilesDir/results` (dentro, una cartella per tipo). */
  fun directory(context: Context): File = File(context.noBackupFilesDir, "results")

  /**
   * Il registro di PampAI col sistema: il permesso con `grantUriPermission`/`revokeUriPermission` (sola lettura), l'uid
   * col `PackageManager`, i tempi su un filo a parte. Va creato **una volta** per processo (nel grafo di PampAI), con
   * l'indice durevole fatto con Room, e passato all'ospite (`AiAssistHost(results = …)`) e al provider. Subito dopo,
   * [AiAssistResultRegistry.sweep] con `startup = true`. Controlla prima la dichiarazione del provider ([requireDeclared]).
   */
  fun registry(
    context: Context,
    index: AiAssistResultIndex,
    limits: AiAssistResultLimits = AiAssistResultLimits(),
    log: ((String) -> Unit)? = null,
  ): AiAssistResultRegistry {
    val app = context.applicationContext ?: context
    // Il provider dichiarato come serve, prima di dare il primo risultato (un errore chiaro per lo sviluppatore).
    requireDeclared(app)
    return AiAssistResultRegistry(
      authority = authority(app),
      directory = directory(app),
      index = index,
      uidOf = { pkg -> runCatching { app.packageManager.getPackageUid(pkg, 0) }.getOrNull() },
      grant = { pkg, uri -> app.grantUriPermission(pkg, Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) },
      revoke = { pkg, uri -> app.revokeUriPermission(pkg, Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) },
      limits = limits,
      schedule = { delay, task ->
        val f = timers.schedule({ runCatching(task) }, delay, TimeUnit.MILLISECONDS)
        ({ f.cancel(false); Unit })
      },
      log = log,
      monotonic = { android.os.SystemClock.elapsedRealtime() },
    )
  }

  /**
   * Controlla che PampAI dichiari il provider dei risultati come serve: suo, **non esportato**, con `grantUriPermissions`.
   * Senza, un errore chiaro per lo sviluppatore.
   */
  @Suppress("DEPRECATION")
  fun requireDeclared(context: Context) {
    val authority = authority(context)
    val info = runCatching { context.packageManager.resolveContentProvider(authority, 0) }.getOrNull()
    check(info != null && info.packageName == context.packageName) {
      "R38 · P-31a: per dare i risultati alle app PampAI deve dichiarare nel manifest una sottoclasse di AiAssistResultProvider:\n" +
        "<provider android:name=\".PampaiResultProvider\" android:authorities=\"\${applicationId}.ai.result\"\n" +
        "    android:exported=\"false\" android:grantUriPermissions=\"true\" />"
    }
    check(!info.exported) { "R38 · P-31a: il provider $authority non deve essere esportato (android:exported=\"false\")" }
    check(info.grantUriPermissions) { "R38 · P-31a: il provider $authority vuole android:grantUriPermissions=\"true\"" }
  }
}

/** R38 · P-31a · Il formato di `result_release` sul filo. */
internal object AiAssistResultProtocol {
  /** Al piu' quanti gettoni per chiamata (64 voci per app). */
  const val MaxIds = 64

  fun releaseRequest(ids: Collection<String>): JsonObject = buildJsonObject {
    put("ids", buildJsonArray { ids.take(MaxIds).forEach { add(JsonPrimitive(it)) } })
  }

  /** I gettoni di una richiesta, solo quelli della forma giusta; una richiesta storta non ne ha. */
  fun idsOf(json: JsonObject?): List<String> =
    (json?.get("ids") as? JsonArray).orEmpty().take(MaxIds).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
      .filter { it.matches(AiAssistResult.TokenShape) }

  fun releaseResponse(released: Int): JsonObject = buildJsonObject { put("released", released) }
}
