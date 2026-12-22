package dev.antigravity.fluidengine.viewer.archive

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import kotlin.coroutines.ContinuationInterceptor

// ================================================================================================================
// F8.33 · Archivi riapribili (E-06 di Pampa Archive)
//
// Il visore estrae solo mentre la sua pagina è aperta: la callback di «Estrai tutto» riceve una richiesta che vale per
// quella volta. Un'app di archivi deve poter riprendere un'estrazione dopo che il processo è stato ucciso (in un Worker,
// o alla pagina ricreata), estrarre solo alcune voci, e accorgersi se nel frattempo il file è cambiato. Qui stanno:
// l'archivio aperto fuori dalla pagina ([FluidArchive]), la sua impronta ([FluidArchiveFingerprint]), la destinazione
// ([FluidArchiveTarget]) e i motivi ([FluidArchiveProblem]). I controlli di sicurezza sono in [ArchiveGuard], uno solo
// per la pagina e per l'app.
// ================================================================================================================

/**
 * F8.33 · Perché un archivio non si apre o non si estrae. Non è un `enum` (regola 3.11). La frase per la persona è in
 * [FluidArchiveException.phrase], dalle [FluidArchiveStrings] dell'app.
 */
class FluidArchiveProblem private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is FluidArchiveProblem && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "FluidArchiveProblem($name)"

  companion object {
    /** L'archivio è danneggiato o incompleto, o una voce non ha il peso che dichiara. */
    val Broken: FluidArchiveProblem = FluidArchiveProblem("broken")

    /** Supera un limite di sicurezza ([FluidArchiveLimits]): troppe voci, una voce troppo grande, si gonfia troppo. */
    val Limit: FluidArchiveProblem = FluidArchiveProblem("limit")

    /** Serve la password, e non è stata data: si chiede (anche di nuovo, dopo una ripresa: non si salva mai). */
    val PasswordNeeded: FluidArchiveProblem = FluidArchiveProblem("password-needed")

    /** La password data non è giusta. */
    val WrongPassword: FluidArchiveProblem = FluidArchiveProblem("wrong-password")

    /** Il file non è più quello di prima ([FluidArchiveFingerprint]), o una voce chiesta non c'è più. */
    val Changed: FluidArchiveProblem = FluidArchiveProblem("changed")

    /** Una voce non si estrae in sicurezza: un percorso fuori dalla destinazione, un nome doppio, un collegamento. */
    val Unsafe: FluidArchiveProblem = FluidArchiveProblem("unsafe")

    /** Il file non si legge (un permesso perso, un file sparito) o la destinazione non si scrive. */
    val Unreadable: FluidArchiveProblem = FluidArchiveProblem("unreadable")

    /** Un RAR protetto da password: il decodificatore non è verificato per la sua cifratura, e non si estrae niente. */
    val RarProtected: FluidArchiveProblem = FluidArchiveProblem("rar-protected")

    /** Nella destinazione c'è già un elemento con quel nome e la regola ([FluidArchiveConflict]) non lo sostituisce. */
    val Conflict: FluidArchiveProblem = FluidArchiveProblem("conflict")

    /**
     * R39.2 · E-224 · Il lettore dei 7z protetti non sa aprire questo metodo di compressione.
     * Con l'elenco cifrato la password ha già aperto l'elenco. Con l'elenco in chiaro può non essere stata provata.
     */
    val Unsupported: FluidArchiveProblem = FluidArchiveProblem("unsupported")
  }
}

/**
 * F8.33 · Un'apertura o un'estrazione non riuscita. [phrase] è la frase per la persona, già nella lingua dell'app (le
 * sue [FluidArchiveStrings]); [transferFailure] la porta nella pagina «Trasferimenti».
 */
class FluidArchiveException internal constructor(
  internal val reason: ArchiveProblem,
  val phrase: String,
  cause: Throwable? = null,
) : IOException(phrase, cause) {
  val problem: FluidArchiveProblem get() = reason.public()

  /** Lo stesso motivo per una riga della pagina «Trasferimenti» (un'estrazione dell'app), con la frase per la persona. */
  fun transferFailure(): FluidTransferFailure = when (problem) {
    FluidArchiveProblem.PasswordNeeded, FluidArchiveProblem.WrongPassword -> FluidTransferFailure.password(phrase)
    FluidArchiveProblem.RarProtected, FluidArchiveProblem.Unsafe,
    FluidArchiveProblem.Unsupported -> FluidTransferFailure.unsupported(phrase)
    FluidArchiveProblem.Broken -> FluidTransferFailure.damaged(phrase)
    FluidArchiveProblem.Changed -> FluidTransferFailure.changed(phrase)
    FluidArchiveProblem.Limit -> FluidTransferFailure.limit(phrase)
    FluidArchiveProblem.Conflict -> FluidTransferFailure.conflict(phrase)
    else -> FluidTransferFailure.storage().withPhrase(phrase)
  }
}

internal fun ArchiveProblem.public(): FluidArchiveProblem = when (this) {
  ArchiveProblem.Broken -> FluidArchiveProblem.Broken
  ArchiveProblem.Limit -> FluidArchiveProblem.Limit
  ArchiveProblem.Locked -> FluidArchiveProblem.PasswordNeeded
  ArchiveProblem.WrongPassword -> FluidArchiveProblem.WrongPassword
  ArchiveProblem.Changed -> FluidArchiveProblem.Changed
  ArchiveProblem.Unsafe -> FluidArchiveProblem.Unsafe
  ArchiveProblem.Unreadable, ArchiveProblem.NoApp -> FluidArchiveProblem.Unreadable
  ArchiveProblem.RarProtected -> FluidArchiveProblem.RarProtected
  ArchiveProblem.Conflict -> FluidArchiveProblem.Conflict
  ArchiveProblem.Unsupported -> FluidArchiveProblem.Unsupported
}

/** Un errore interno nella forma pubblica, con la frase delle parole dell'app. */
internal fun Throwable.publicArchiveFailure(strings: FluidArchiveStrings): Throwable = when (this) {
  is CancellationException, is FluidArchiveException -> this
  is ArchiveReadFailure -> FluidArchiveException(problem, strings.problem(problem, uncertainOrdinal), this)
  is FluidViewerException, is IOException, is SecurityException ->
    FluidArchiveException(ArchiveProblem.Unreadable, strings.problem(ArchiveProblem.Unreadable), this)
  else -> this
}

/**
 * F8.33 · **L'impronta di un archivio**: basta per dire se, a una ripresa, il file è ancora lo stesso. La revisione
 * dell'app ([revision]: la versione di un documento nel cloud, un ETag), il peso ([sizeBytes]) e la data ([modifiedAtMillis])
 * quando si sanno, e sempre [contents]: un'impronta SHA-256 dell'elenco (percorsi, pesi, date e cifratura delle voci)
 * e dei primi e degli ultimi 64 KiB del file (dove gli ZIP e i 7z tengono i CRC delle voci: un contenuto cambiato a
 * parità di peso e di data cambia lì).
 *
 * Si salva come testo con [encode] (nel `Bundle` della pagina, nel registro dei lavori dell'app) e si rilegge con
 * [decode]. [FluidArchive.open] con `expected` la confronta da sé ([matches]) e rifiuta un altro file
 * ([FluidArchiveProblem.Changed]). La password non c'entra e non si salva mai: a una ripresa si chiede di nuovo.
 */
data class FluidArchiveFingerprint(
  val sizeBytes: Long?,
  val modifiedAtMillis: Long?,
  val revision: String?,
  val contents: String,
) {
  /**
   * Vero se [current] è lo stesso file: la stessa impronta del contenuto, e peso, data e revisione uguali quando si
   * sanno da tutte e due le parti (un provider che non dice più la data non basta a dire che il file è cambiato).
   */
  fun matches(current: FluidArchiveFingerprint): Boolean =
    contents == current.contents &&
      same(sizeBytes, current.sizeBytes) && same(modifiedAtMillis, current.modifiedAtMillis) && same(revision, current.revision)

  /** Una riga di testo, da salvare. */
  fun encode(): String = listOf(
    Version, sizeBytes?.toString().orEmpty(), modifiedAtMillis?.toString().orEmpty(),
    revision?.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8)) }.orEmpty(),
    contents,
  ).joinToString(Separator)

  private fun <T> same(a: T?, b: T?): Boolean = a == null || b == null || a == b

  companion object {
    private const val Version = "fa1"
    private const val Separator = ";"

    /** L'impronta salvata con [encode], o null se il testo non è un'impronta (un'altra versione, un testo rovinato). */
    fun decode(text: String): FluidArchiveFingerprint? {
      val parts = text.split(Separator)
      if (parts.size != 5 || parts[0] != Version || parts[4].length != 64 || parts[4].any { it !in "0123456789abcdef" }) return null
      return try {
        FluidArchiveFingerprint(
          sizeBytes = parts[1].takeIf { it.isNotEmpty() }?.toLong(),
          modifiedAtMillis = parts[2].takeIf { it.isNotEmpty() }?.toLong(),
          revision = parts[3].takeIf { it.isNotEmpty() }?.let { String(Base64.getUrlDecoder().decode(it), Charsets.UTF_8) },
          contents = parts[4],
        )
      } catch (_: IllegalArgumentException) {
        null
      }
    }
  }
}

/**
 * F8.33 · Cosa fare quando nella destinazione c'è già un elemento col nome di una voce. Non è un `enum` (regola 3.11).
 *
 * - [Rename], di serie: la voce prende un nome libero («foto (2).jpg»), come il Finder; niente si perde.
 * - [Replace]: il file che c'era è sostituito (mai una cartella: quella è un [FluidArchiveProblem.Conflict]).
 * - [Skip]: la voce non si estrae, e il risultato la elenca fra le saltate.
 */
class FluidArchiveConflict private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is FluidArchiveConflict && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "FluidArchiveConflict($name)"

  companion object {
    val Rename: FluidArchiveConflict = FluidArchiveConflict("rename")
    val Replace: FluidArchiveConflict = FluidArchiveConflict("replace")
    val Skip: FluidArchiveConflict = FluidArchiveConflict("skip")
  }
}

/**
 * F8.33 · **Dove vanno le voci estratte.** L'engine apre un'uscita per voce ([open]), la riempie e la chiude, poi dice
 * com'è andata: [completed] quando la voce è scritta per intero e il peso torna, [abandoned] quando si è fermata a metà
 * (un errore, un annullamento, il processo che si chiude): chi scrive toglie ciò che è stato scritto, e **mai un file
 * rotto resta col nome giusto**.
 *
 * Di serie: [directory] (una cartella del disco, con i file a metà nascosti e rinominati solo alla fine) e [streams] (i
 * flussi dell'app, per un albero di documenti o un'altra destinazione sua).
 */
interface FluidArchiveTarget {
  /** Dove scrivere [entry], o null per saltarla (c'è già e la regola dice di lasciarla). L'engine chiude il flusso. */
  suspend fun open(entry: FluidArchiveEntry): OutputStream?

  /** [entry] è scritta per intero e il peso torna (il decodificatore controlla il CRC dove il formato lo porta). */
  suspend fun completed(entry: FluidArchiveEntry) {}

  /** [entry] si è fermata a metà: togli ciò che è stato scritto. Si chiama anche dopo un annullamento. */
  suspend fun abandoned(entry: FluidArchiveEntry) {}

  companion object {
    /**
     * Le voci in [directory], ai loro percorsi relativi. Controlla di nuovo che ogni percorso resti dentro la cartella
     * (anche attraverso un collegamento che c'era già), scrive ogni voce in un file nascosto accanto (`.nome.…part`) e lo
     * rinomina solo alla fine, applica [conflict] a un nome già usato e rimette la data della voce. Un file a metà
     * lasciato da un processo ucciso si toglie alla ripresa, quando la stessa voce si riscrive.
     *
     * R6-C1 · Ogni destinazione è un lavoro, e i suoi file a metà sono suoi: due estrazioni nella stessa cartella (anche da
     * due processi) non si toccano, e con [FluidArchiveConflict.Rename] la seconda voce con lo stesso nome prende il primo
     * nome libero quando si pubblica («README (2).txt»). Si toglie solo il file a metà che nessun lavoro vivo tiene.
     */
    fun directory(directory: File, conflict: FluidArchiveConflict = FluidArchiveConflict.Rename): FluidArchiveTarget =
      ArchiveDirectoryTarget(directory, conflict)

    /** Un flusso dell'app per voce, come [FluidArchiveExtraction.writeFiles]: il resto (rinomini, pulizia) è suo. */
    fun streams(open: suspend (FluidArchiveEntry) -> OutputStream): FluidArchiveTarget = object : FluidArchiveTarget {
      override suspend fun open(entry: FluidArchiveEntry): OutputStream = open(entry)
    }
  }
}

/** F8.33 · Com'è andata un'estrazione: le voci scritte, quelle saltate ([FluidArchiveConflict.Skip]) e i byte. */
data class FluidArchiveResult(
  val completed: List<FluidArchiveEntry>,
  val skipped: List<FluidArchiveEntry>,
  val writtenBytes: Long,
)

/**
 * F8.33 · **Un archivio aperto fuori dalla pagina** del visore: per estrarre tutto o alcune voci, anche in un Worker e
 * dopo che il processo è stato ucciso.
 *
 * ```kotlin
 * // La prima volta: si apre, si sceglie, si salva l'impronta col lavoro.
 * FluidArchive.open(context, uri, nome).use { archivio ->
 *   lavoro.impronta = archivio.fingerprint.encode()
 *   archivio.extract(scelte, password, FluidArchiveTarget.directory(cartella)) { avanzamento -> salva(avanzamento.current) }
 * }
 * // Alla ripresa: lo stesso file o niente, e la password si chiede di nuovo.
 * val atteso = FluidArchiveFingerprint.decode(lavoro.impronta)
 * FluidArchive.open(context, uri, nome, expected = atteso).use { archivio ->   // FluidArchiveException(Changed) se è un altro
 *   val restanti = archivio.entries.filter { it.path in lavoro.daFare }
 *   if (archivio.needsPassword(restanti)) password = chiedi()
 *   archivio.extract(restanti, password, FluidArchiveTarget.directory(cartella))
 * }
 * ```
 *
 * - **Sicurezza.** [entries] sono solo i file regolari con un percorso relativo sicuro (niente `..`, niente percorsi
 *   assoluti: lo zip slip) e un nome unico anche senza guardare le maiuscole: le voci con lo stesso nome restano fuori
 *   ([skippedDuplicates]), i collegamenti e le voci speciali pure ([skippedLinks]), i percorsi non validi anche
 *   ([skippedUnsafe]). [limits] ferma le zip bomb: sui pesi dichiarati prima di aprire un'uscita, sui byte veri mentre
 *   si copia.
 * - **Niente a metà.** Tutto ciò che si può controllare prima si controlla prima della prima uscita: un RAR protetto
 *   ([FluidArchiveProblem.RarProtected], «Questo archivio RAR protetto non si apre qui»: il decodificatore non è verificato
 *   per la sua cifratura), la password che manca o non è giusta (si prova su una voce cifrata), i limiti,
 *   le voci che non ci sono più. Una voce che si rompe a metà è tolta dalla destinazione ([FluidArchiveTarget.abandoned]).
 * - **Le password** non si salvano: le passa chi chiama, e l'array resta suo.
 *
 * Le funzioni sospese leggono sul dispatcher di I/O; una volta per archivio, mai due insieme.
 */
class FluidArchive internal constructor(
  private val source: FluidViewerSource,
  private val ownsSource: Boolean,
  internal val format: ArchiveFormat,
  private val decoder: ArchiveDecoder,
  initial: ArchiveIndex,
  /** L'impronta del file com'era all'apertura: da salvare per la ripresa. */
  val fingerprint: FluidArchiveFingerprint,
  val limits: FluidArchiveLimits,
  val strings: FluidArchiveStrings,
) : Closeable {
  private val lock = Mutex()
  private val proofs = if (initial.sevenZipFallback) SevenZipProofCache() else null
  @Volatile internal var index: ArchiveIndex = initial
    private set
  @Volatile private var closed = false

  /** Il nome del file. */
  val name: String get() = source.name

  /** Le voci che si possono estrarre, nell'ordine dell'archivio. */
  val entries: List<FluidArchiveEntry> get() = index.tree.extractable.map { it.entry() }

  /** Le voci lasciate fuori perché il loro percorso non è valido o porterebbe fuori dalla destinazione. */
  val skippedUnsafe: Int get() = index.hiddenPaths

  /** Le voci lasciate fuori perché hanno lo stesso nome di un'altra (anche solo per le maiuscole) o di una cartella. */
  val skippedDuplicates: Int get() = index.tree.ambiguous.size

  /** I collegamenti e le voci speciali: si vedono ma non si estraggono. */
  val skippedLinks: Int get() = index.items.count { it.kind == ArchiveKind.Link || it.kind == ArchiveKind.Special }

  /** Un 7z con l'elenco cifrato: senza [unlock] non si vede niente. */
  val needsPasswordToList: Boolean get() = index.protection == ArchiveProtection.SevenZipHeaders && index.items.isEmpty()

  /**
   * Perché non si estrae niente, o null: un RAR protetto ([FluidArchiveProblem.RarProtected]), un archivio letto solo in
   * parte (danneggiato, oltre i limiti). Un elenco cifrato non è un problema: [needsPasswordToList].
   */
  val problem: FluidArchiveProblem?
    get() = try {
      ArchiveGuard.readable(index)
      null
    } catch (failure: ArchiveReadFailure) {
      failure.problem.public().takeUnless { it == FluidArchiveProblem.PasswordNeeded }
    }

  /** Serve una password per estrarre [entries]: chiedila prima, anche dopo una ripresa. */
  fun needsPassword(entries: Collection<FluidArchiveEntry> = this.entries): Boolean =
    when {
      needsPasswordToList -> true
      !index.sevenZipFallback -> entries.any { it.encrypted }
      index.blocks == null -> true
      else -> {
        val chosen = entries.mapTo(HashSet()) { it.path }
        index.tree.extractable.any { it.path in chosen && !index.unsupported(it) }
      }
    }

  /**
   * R39.2 · E-224 · Legge l'elenco cifrato di un 7z anche quando qualche voce non si può aprire.
   * [FluidArchiveProblem.WrongPassword] se [password] non è giusta. Se nessuna voce è leggibile lo indica [problem].
   */
  suspend fun unlock(password: CharArray) = guarded {
    if (!needsPasswordToList) return@guarded
    val key = password.copyOf()
    try {
      index = ArchiveGuard.sanitize(SevenZipAes.unlock(source, index, key, limits), limits)
      proofs?.forPassword(key)?.headers = true
    } finally {
      key.fill('\u0000')
    }
  }

  /**
   * R39.2 · E-225, E-226b · Prova [password] senza scrivere. Nei 7z basta aver aperto l'elenco cifrato o verificato
   * il blocco di una delle voci chieste. Altrimenti si preferisce una voce fra 16 byte e 8 MiB e, se cade, se ne prova
   * una seconda di almeno 16 byte, se possibile di un altro blocco. Sotto i 16 byte la prova non si ricorda.
   * Se entrambe sono guaste e manca una prova la risposta resta falsa. Se la password ha aperto solo altri blocchi,
   * [FluidArchiveProblem.Broken] può indicare una password diversa. La prova vale finché l'archivio è aperto e
   * la password rimane la stessa. Un'altra password riparte da zero, anche con [extract].
   */
  suspend fun checkPassword(password: CharArray, entries: Collection<FluidArchiveEntry> = this.entries): Boolean = try {
    guarded {
      ArchiveExtractor(source, decoder, limits).checkPassword(index, items(entries), ArchiveEncoding.Cp437, password,
        proof = proofs?.forPassword(password) ?: SevenZipPasswordProof())
    }
    true
  } catch (failure: FluidArchiveException) {
    if (failure.reason == ArchiveProblem.WrongPassword) false else throw failure
  }

  /**
   * Estrae [entries] (di serie tutte) in [target]. [onProgress] dopo ogni voce, sul dispatcher di chi chiama, con la
   * voce appena finita in [FluidArchiveProgress.current]: è lì che un'app salva cosa resta da fare per la ripresa.
   * Annullabile: la voce a metà si toglie. Gli errori sono [FluidArchiveException].
   *
   * R39.2 · E-224, E-225 · In un 7z misto si estraggono prima le voci leggibili, poi si segnala il metodo mancante
   * alla prima voce che la destinazione non salta. Se nessuna è leggibile non si apre alcuna uscita. Dopo una prova
   * valida su un altro blocco, [FluidArchiveProblem.Broken] può indicare una password diversa: la frase lo dice.
   * Si può riprovare quella voce con un'altra password. La prova precedente non vale per la nuova password.
   */
  suspend fun extract(
    entries: Collection<FluidArchiveEntry> = this.entries,
    password: CharArray? = null,
    target: FluidArchiveTarget,
    onProgress: (FluidArchiveProgress) -> Unit = {},
  ): FluidArchiveResult {
    val caller = currentCoroutineContext()[ContinuationInterceptor]
    return guarded {
      val chosen = items(entries)
      val proof = if (password == null) null else proofs?.forPassword(password)
      ArchiveExtractor(source, decoder, limits).run(index, chosen, ArchiveEncoding.Cp437, password, target,
        proof = proof ?: SevenZipPasswordProof()) { progress ->
        if (caller == null) onProgress(progress) else withContext(caller) { onProgress(progress) }
      }
    }
  }

  /** Le voci dell'elenco attuale per [entries]: una voce che non c'è più, o con un altro peso, è un archivio cambiato. */
  private fun items(entries: Collection<FluidArchiveEntry>): List<ArchiveItem> {
    val byPath = index.tree.extractable.associateBy { it.path }
    return entries.map { entry ->
      val item = byPath[entry.path] ?: throw ArchiveProblem.Changed.error()
      if (entry.sizeBytes != null && item.bytes != null && entry.sizeBytes != item.bytes) throw ArchiveProblem.Changed.error()
      item
    }.distinctBy { it.ordinal }
  }

  private suspend fun <T> guarded(block: suspend () -> T): T = lock.withLock {
    if (closed) throw FluidArchiveException(ArchiveProblem.Unreadable, strings.problem(ArchiveProblem.Unreadable))
    try {
      withContext(Dispatchers.IO) { block() }
    } catch (failure: Throwable) {
      throw failure.publicArchiveFailure(strings)
    }
  }

  /** Chiude l'archivio e, se l'ha aperta lui, la sua sorgente (la copia in cache di un flusso). */
  override fun close() {
    closed = true
    proofs?.close()
    if (ownsSource) source.close()
  }

  companion object {
    /**
     * Apre l'archivio a [uri] (`content://`, `file://`). Con [expected] (l'impronta salvata) rifiuta un altro file:
     * [FluidArchiveProblem.Changed]. [revision] è la versione che l'app conosce (di un documento nel cloud), se c'è.
     */
    suspend fun open(
      context: Context,
      uri: Uri,
      name: String,
      mimeType: String? = null,
      revision: String? = null,
      expected: FluidArchiveFingerprint? = null,
      limits: FluidArchiveLimits = FluidArchiveLimits(),
      strings: FluidArchiveStrings = FluidArchiveStrings.of(FluidLanguage.of(context)),
    ): FluidArchive {
      val size = withContext(Dispatchers.IO) { uriSize(context, uri) }
      val source = FluidViewerSource.of(context, uri, name, mimeType, size)
      return openOwned(source, revision, expected, limits, strings)
    }

    /** Apre un file dell'app. Come l'altra. */
    suspend fun open(
      file: File,
      revision: String? = null,
      expected: FluidArchiveFingerprint? = null,
      limits: FluidArchiveLimits = FluidArchiveLimits(),
      strings: FluidArchiveStrings = FluidArchiveStrings.of(FluidLanguage.current),
    ): FluidArchive = openOwned(FluidViewerSource.of(file), revision, expected, limits, strings)

    /** Apre una sorgente qualunque; la sorgente resta di chi chiama, che la chiude. Come le altre. */
    suspend fun open(
      source: FluidViewerSource,
      revision: String? = null,
      expected: FluidArchiveFingerprint? = null,
      limits: FluidArchiveLimits = FluidArchiveLimits(),
      strings: FluidArchiveStrings = FluidArchiveStrings.of(FluidLanguage.current),
    ): FluidArchive {
      val format = withContext(Dispatchers.IO) { detectArchiveFormat(source) }
        ?: throw FluidArchiveException(ArchiveProblem.Broken, strings.problem(ArchiveProblem.Broken))
      return openArchive(source, owns = false, format, NativeArchive(source, format, strings, limits), revision, expected,
        limits, strings)
    }

    private suspend fun openOwned(
      source: FluidViewerSource,
      revision: String?,
      expected: FluidArchiveFingerprint?,
      limits: FluidArchiveLimits,
      strings: FluidArchiveStrings,
    ): FluidArchive = try {
      val format = withContext(Dispatchers.IO) { detectArchiveFormat(source) }
        ?: throw FluidArchiveException(ArchiveProblem.Broken, strings.problem(ArchiveProblem.Broken))
      openArchive(source, owns = true, format, NativeArchive(source, format, strings, limits), revision, expected, limits, strings)
    } catch (failure: Throwable) {
      source.close()
      throw failure
    }
  }
}

/** Apre con un decodificatore dato (le prove sul JVM ne passano uno senza libarchive). */
internal suspend fun openArchive(
  source: FluidViewerSource,
  owns: Boolean,
  format: ArchiveFormat,
  decoder: ArchiveDecoder,
  revision: String?,
  expected: FluidArchiveFingerprint?,
  limits: FluidArchiveLimits,
  strings: FluidArchiveStrings,
): FluidArchive = withContext(Dispatchers.IO) {
  try {
    val index = SevenZipAes.inspect(source, ArchiveGuard.sanitize(decoder.index(ArchiveEncoding.Cp437), limits))
    val fingerprint = archiveFingerprint(source, index, revision)
    if (expected != null && !expected.matches(fingerprint)) throw ArchiveProblem.Changed.error()
    FluidArchive(source, owns, format, decoder, index, fingerprint, limits, strings)
  } catch (failure: Throwable) {
    throw failure.publicArchiveFailure(strings)
  }
}

/** L'impronta di [source] col suo elenco [index] (pesi e date dalla sorgente, la revisione dall'app). */
internal suspend fun archiveFingerprint(source: FluidViewerSource, index: ArchiveIndex, revision: String?): FluidArchiveFingerprint {
  val digest = MessageDigest.getInstance("SHA-256")
  fun text(value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
    digest.update(bytes)
  }
  text(index.format)
  text(index.protection.name)
  text(index.items.size.toString())
  for (item in index.items) {
    text("${item.ordinal}\u0000${item.path}\u0000${item.kind}\u0000${item.bytes}\u0000${item.modifiedSeconds}\u0000${item.encrypted}")
  }
  val size = sampleEnds(source, digest)
  return FluidArchiveFingerprint(source.sizeBytes ?: size, source.modifiedAtMillis(), revision,
    digest.digest().joinToString("") { "%02x".format(it) })
}

/** I primi e gli ultimi [FingerprintSample] byte nell'impronta; il peso letto, o null se il file non si sposta. */
private suspend fun sampleEnds(source: FluidViewerSource, digest: MessageDigest): Long? = try {
  ParcelFileDescriptor.AutoCloseInputStream(source.seekable()).use { input ->
    val channel = input.channel
    val size = channel.size()
    fun read(from: Long, count: Int) {
      val buffer = ByteBuffer.allocate(count)
      var at = from
      while (buffer.hasRemaining()) {
        val n = channel.read(buffer, at)
        if (n < 0) break
        at += n
      }
      digest.update(buffer.array(), 0, buffer.position())
    }
    read(0, minOf(size, FingerprintSample.toLong()).toInt())
    if (size > FingerprintSample) read(maxOf(FingerprintSample.toLong(), size - FingerprintSample), minOf(size - FingerprintSample, FingerprintSample.toLong()).toInt())
    digest.update(ByteBuffer.allocate(8).putLong(size).array())
    size
  }
} catch (failure: CancellationException) {
  throw failure
} catch (_: Exception) {
  // Una sorgente che non si sposta: bastano l'elenco, il peso e la data.
  null
}

private const val FingerprintSample = 64 * 1024

/** Il formato dai primi byte, poi dall'estensione; null se non è un archivio che si sa leggere. */
internal suspend fun detectArchiveFormat(source: FluidViewerSource): ArchiveFormat? {
  val head = try {
    source.open().use { input ->
      val buffer = ByteArray(512)
      var read = 0
      while (read < buffer.size) {
        val n = input.read(buffer, read, buffer.size - read)
        if (n < 0) break
        read += n
      }
      buffer.copyOf(read)
    }
  } catch (failure: CancellationException) {
    throw failure
  } catch (_: Exception) {
    ByteArray(0)
  }
  fun starts(vararg bytes: Int, at: Int = 0) = head.size >= at + bytes.size && bytes.indices.all { head[at + it] == bytes[it].toByte() }
  return when {
    starts(0x50, 0x4b, 3, 4) || starts(0x50, 0x4b, 5, 6) -> ArchiveFormat.Zip
    starts(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c) -> ArchiveFormat.SevenZip
    starts(0x52, 0x61, 0x72, 0x21, 0x1a, 7) -> ArchiveFormat.Rar
    starts(0x75, 0x73, 0x74, 0x61, 0x72, at = 257) -> ArchiveFormat.Tar
    starts(0x1f, 0x8b, 8) || starts(0x42, 0x5a, 0x68) || starts(0xfd, 0x37, 0x7a, 0x58, 0x5a, 0) || starts(0x28, 0xb5, 0x2f, 0xfd) ->
      ArchiveFormat.Compressed
    else -> when (source.name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
      "zip" -> ArchiveFormat.Zip
      "7z" -> ArchiveFormat.SevenZip
      "rar" -> ArchiveFormat.Rar
      "tar" -> ArchiveFormat.Tar
      else -> null
    }
  }
}

private fun uriSize(context: Context, uri: Uri): Long? = when (uri.scheme) {
  "file" -> uri.path?.let { File(it) }?.takeIf { it.isFile }?.length()
  "content" -> try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
      val column = cursor.getColumnIndex(OpenableColumns.SIZE)
      if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column).takeIf { it >= 0 } else null
    }
  } catch (_: Exception) {
    null
  }
  else -> null
}

/** La voce pubblica di una voce dell'elenco. */
internal fun ArchiveItem.entry(): FluidArchiveEntry =
  FluidArchiveEntry(path, bytes, modifiedSeconds?.let { it * 1000L }, encrypted)
