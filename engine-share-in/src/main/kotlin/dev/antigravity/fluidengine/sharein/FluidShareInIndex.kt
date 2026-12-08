package dev.antigravity.fluidengine.sharein

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/*
 * F8.100 (E-74) · L'indice delle copie complete di una cartella d'arrivo.
 *
 * Il problema. La cartella dell'arrivo si salva con lo stato dell'attività: dopo una morte del processo l'attività
 * rifatta copiava di nuovo **nella stessa cartella**, sugli stessi nomi. Un flusso che ora si interrompe, un'apertura
 * rifiutata (il permesso scaduto) o «Chiudi» durante la ricopia troncavano o cancellavano una copia che prima era
 * completa, e che l'app magari aspettava.
 *
 * Come è fatto adesso.
 * - Una copia nasce in un **pezzo** nascosto (`.fluid-share-in-part-…`), mai sul nome finale. F8.108 (E-80): prima di
 *   scriverlo, l'indice registra la sua identità (la voce «si scrive»: il posto nella lista, l'Uri, il pezzo, il peso
 *   atteso e i metadati disponibili). Dopo la verifica (il flusso finito senza errori, il peso dichiarato raggiunto,
 *   lo spazio ancora sopra il margine, i byte sul disco con `fsync`) si **pubblica**: (1) l'indice scrive la voce
 *   «verificata» col peso e l'impronta (SHA-256) del pezzo; (2) il pezzo prende il nome finale con una rinomina atomica;
 *   (3) l'indice scrive la voce «completa». Se il tentativo fallisce, si toglie il pezzo e poi la sua voce.
 * - L'indice (`.fluid-share-in-index`) è un file di testo nella cartella, riscritto ogni volta per intero in un
 *   temporaneo, con `fsync`, e messo al suo posto con una rinomina atomica: dopo una morte c'è quello di prima o quello
 *   nuovo, mai uno a metà.
 * - All'inizio di ogni tentativo nella cartella ([fluidOpenSession]) si guarda ogni pezzo lasciato da una morte:
 *   - **verificato** (la voce «verificata», col peso e l'impronta che il pezzo ha ancora): prende il nome, e si riprende
 *     senza riaprire l'altra app; se la rinomina era già fatta, la voce diventa completa;
 *   - **a metà** (più corto del peso atteso o verificato): non è mai stato una copia, si toglie;
 *   - **dall'esito incerto** (scritto, ma la verifica non è nell'indice; o un pezzo che l'indice non nomina, di una versione
 *     di prima): **resta**, nascosto, perché può essere l'unica copia del file. Non diventa mai una copia; quando una copia
 *     verificata dello stesso file arriva, il pezzo incerto che l'indice nomina se ne va. F8.118 (E-87): la chiusura e la
 *     scadenza lo lasciano nella cartella per la verifica o lo scarto da parte della persona.
 * - Un file già completo nella cartella (lo stesso Uri allo stesso posto della lista) non si copia più: si riprende
 *   com'è ([fluidCompleteCopy]) e l'altra app non viene interrogata di nuovo.
 * - Una copia nuova non prende mai il nome di un file che c'è già nella cartella: un file che l'engine non riconosce come
 *   suo resta com'è, e la copia nuova prende «nome (2)».
 * - F8.108 (E-79) · L'app che prende una copia (per spostarla nella sua cartella) lo dice prima ([fluidRelease]): la voce si
 *   toglie, il file no. Da lì la copia è dell'app, e una ricopia ne fa una sua.
 *
 * I nomi dell'engine cominciano col punto: quelli delle copie mai (la ripulitura toglie i punti in testa).
 */

/** F8.100 (E-74) · L'indice delle copie complete, nella cartella dell'arrivo. */
internal const val FluidShareInIndexName: String = ".fluid-share-in-index"

/** F8.100 (E-74) · Il temporaneo dell'indice, prima della rinomina atomica. */
internal const val FluidShareInIndexTemp: String = ".fluid-share-in-index.tmp"

/** F8.100 (E-74) · Un indice che non si legge, messo da parte (mai cancellato dall'engine). */
internal const val FluidShareInIndexBad: String = ".fluid-share-in-index.bad"

/** F8.100 (E-74) · L'inizio del nome dei pezzi: le copie in corso, prima della pubblicazione. */
internal const val FluidShareInPartPrefix: String = ".fluid-share-in-part-"

/** F8.108 (E-80) · La prima riga dell'indice, con la versione del formato: la 2 ha lo stato della voce e l'impronta. */
internal const val FluidShareInIndexHeader: String = "fluid-share-in-index 2"

/** F8.154 (E-99) · La versione 3 consente due colonne opzionali per i metadati dei pezzi. */
private const val FluidShareInIndexHeaderV3: String = "fluid-share-in-index 3"

/** F8.100 (E-74) · La prima riga dell'indice della versione 1 (R28), che si legge ancora: voci complete o «in pubblicazione». */
internal const val FluidShareInIndexHeaderV1: String = "fluid-share-in-index 1"

/** F8.108 (E-80) · A che punto è il file di una voce dell'indice. */
internal enum class FluidIndexState(val code: String) {
  /** La copia ha il suo nome ed è verificata. */
  Complete("c"),

  /** Il pezzo è verificato (il peso e l'impronta sono nella voce) e prende il nome: la voce «in pubblicazione». */
  Verified("v"),

  /** Il pezzo si sta scrivendo: l'identità è registrata, l'esito no. Il peso della voce è quello atteso (-1 se ignoto). */
  Writing("w"),
}

/**
 * F8.100 (E-74) · Una voce dell'indice: il file al posto [position] della lista, con l'Uri [uri], è la copia [name] di
 * [bytes] byte. Con [part] la voce è «in pubblicazione»: il pezzo [part] è verificato e sta per prendere il nome [name].
 *
 * F8.108 (E-80) · [state] dice a che punto è; [sha256] è l'impronta del pezzo verificato (vuota nelle voci della versione
 * 1). Una voce [FluidIndexState.Writing] non ha un nome finale: è il pezzo [part] che si scrive, di [bytes] byte attesi
 * (-1 se il peso non si sa). [displayName] e [mimeType] restano disponibili finché il pezzo non è pubblicato.
 */
internal class FluidIndexEntry(
  val position: Int,
  val uri: String,
  val name: String,
  val bytes: Long,
  val part: String? = null,
  val state: FluidIndexState = if (part == null) FluidIndexState.Complete else FluidIndexState.Verified,
  val sha256: String = "",
  displayName: String? = null,
  mimeType: String? = null,
) {
  val displayName: String? = fluidReviewDisplayName(displayName)
  val mimeType: String? = fluidReviewMimeType(mimeType)

  fun same(position: Int, uri: String): Boolean = this.position == position && this.uri == uri

  /** F8.108 (E-80) · Vero se la voce nomina una copia (completa, o verificata e in pubblicazione), non un pezzo che si scrive. */
  val copy: Boolean get() = state != FluidIndexState.Writing

  fun complete(): FluidIndexEntry = FluidIndexEntry(position, uri, name, bytes, null, FluidIndexState.Complete, sha256)

  val hasReviewMetadata: Boolean get() = displayName != null || mimeType != null

  fun line(): String {
    val base = listOf(position.toString(), enc(uri), enc(name), bytes.toString(), part?.let(::enc).orEmpty(), state.code, sha256)
    if (!hasReviewMetadata) return base.joinToString("\t")
    return (base + listOf(enc(displayName.orEmpty()), enc(mimeType.orEmpty()))).joinToString("\t")
  }

  companion object {
    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")
    private fun dec(text: String): String = URLDecoder.decode(text, "UTF-8")

    /**
     * Una riga dell'indice della versione [version]; null se la riga non è valida.
     */
    fun parse(line: String, version: Int = 3): FluidIndexEntry? {
      val parts = line.split('\t')
      val baseColumns = if (version == 1) 5 else 7
      if (parts.size != baseColumns && !(version == 3 && parts.size == 9)) return null
      val position = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
      val bytes = parts[3].toLongOrNull() ?: return null
      val name = dec(parts[2])
      val part = parts[4].takeIf { it.isNotEmpty() }?.let(::dec)
      if (part != null && !fluidIsPartName(part)) return null
      val state = when {
        version == 1 -> if (part == null) FluidIndexState.Complete else FluidIndexState.Verified
        else -> FluidIndexState.entries.firstOrNull { it.code == parts[5] } ?: return null
      }
      val sha = if (version == 1) "" else parts[6]
      if (sha.isNotEmpty() && !(sha.length == 64 && sha.all { it in '0'..'9' || it in 'a'..'f' })) return null
      // Un nome con una barra o che comincia col punto non è una copia: l'indice non è il nostro.
      val valid = when (state) {
        FluidIndexState.Complete -> part == null && bytes >= 0 && fluidIsCopyName(name)
        FluidIndexState.Verified -> part != null && bytes >= 0 && fluidIsCopyName(name)
        FluidIndexState.Writing -> part != null && bytes >= -1 && name.isEmpty() && sha.isEmpty()
      }
      if (!valid) return null
      val displayName = parts.getOrNull(7)?.let(::dec)
      val mimeType = parts.getOrNull(8)?.let(::dec)
      return FluidIndexEntry(position, dec(parts[1]), name, bytes, part, state, sha, displayName, mimeType)
    }
  }
}

private val fluidRepeatedDots = Regex("\\.{2,}")
private const val fluidMimeTokenPattern = "[A-Za-z0-9][A-Za-z0-9!#\$&^_.+-]{0,126}"
private val fluidMimePattern = Regex("$fluidMimeTokenPattern/$fluidMimeTokenPattern")

/** Un nome d'origine facoltativo e utilizzabile come singolo nome di file. */
private fun fluidReviewDisplayName(name: String?): String? =
  name?.substringAfterLast('/')?.substringAfterLast('\\')
    ?.trim { it.isWhitespace() || fluidIsHiddenNameChar(it) }?.let(::fluidCleanStem)
    ?.replace(fluidRepeatedDots, ".")?.takeIf { it.isNotEmpty() }?.let { fluidFitName(it) }

/** Il solo tipo MIME, senza parametri e con una sola barra fra i due token. */
private fun fluidReviewMimeType(mimeType: String?): String? =
  mimeType?.substringBefore(';')?.trim()?.takeIf { ".." !in it && fluidMimePattern.matches(it) }

/** F8.100 (E-74) · Vero per un nome che può essere quello di una copia: non vuoto, senza barre, non col punto in testa. */
internal fun fluidIsCopyName(name: String): Boolean =
  name.isNotEmpty() && !name.startsWith(".") && '/' !in name && '\\' !in name

/** F8.108 (E-80) · Vero per un nome di pezzo dell'engine: col prefisso dei pezzi, senza barre. */
internal fun fluidIsPartName(name: String): Boolean =
  name.startsWith(FluidShareInPartPrefix) && '/' !in name && '\\' !in name

/** F8.100 (E-74) · L'indice letto: le voci, e se si è potuto leggere (un indice che non c'è si legge: è vuoto). */
internal class FluidIndexRead(val entries: List<FluidIndexEntry>, val readable: Boolean)

/**
 * F8.100 (E-74) · Legge l'indice di [folder]. Un indice rovinato o di un formato sconosciuto è «non si legge». F8.108: si
 * leggono anche le versioni 1 e 2, senza metadati dei pezzi.
 */
internal fun fluidReadIndex(folder: File): FluidIndexRead {
  val file = File(folder, FluidShareInIndexName)
  if (!file.exists()) return FluidIndexRead(emptyList(), readable = true)
  return try {
    val lines = file.readText(Charsets.UTF_8).split('\n').map { it.trimEnd('\r') }
    val version = when (lines.firstOrNull()) {
      FluidShareInIndexHeaderV3 -> 3
      FluidShareInIndexHeader -> 2
      FluidShareInIndexHeaderV1 -> 1
      else -> return FluidIndexRead(emptyList(), readable = false)
    }
    val entries = lines.drop(1).filter { it.isNotEmpty() }.map { FluidIndexEntry.parse(it, version) ?: return FluidIndexRead(emptyList(), readable = false) }
    FluidIndexRead(entries, readable = true)
  } catch (_: IOException) {
    FluidIndexRead(emptyList(), readable = false)
  } catch (_: IllegalArgumentException) {
    // Un `%` rovinato nel testo.
    FluidIndexRead(emptyList(), readable = false)
  }
}

/**
 * F8.100 (E-74) · Scrive l'indice di [folder] con [entries]: per intero in un temporaneo, `fsync`, poi la rinomina atomica
 * sopra quello di prima e il `fsync` della cartella. [create] apre il temporaneo (il disco, o un finto nelle prove).
 *
 * F8.108 · Senza voci l'indice si toglie invece di restare vuoto (per l'engine un indice che manca è un indice vuoto): una
 * cartella dove non è arrivato niente resta vuota come prima, anche se ora la voce «si scrive» nasce prima del pezzo. Una
 * scrittura che non riesce toglie il suo temporaneo; dopo una morte lo toglie il prossimo tentativo.
 */
internal fun fluidWriteIndex(folder: File, entries: List<FluidIndexEntry>, create: (File) -> OutputStream) {
  val temp = File(folder, FluidShareInIndexTemp)
  val index = File(folder, FluidShareInIndexName)
  if (entries.isEmpty()) {
    val leftover = temp.exists() && temp.delete()
    val had = index.exists()
    if (had && !index.delete()) throw IOException("Indice non tolto: ${index.path}")
    if (had || leftover) fluidSyncFolder(folder)
    return
  }
  val text = buildString {
    append(if (entries.any { it.hasReviewMetadata }) FluidShareInIndexHeaderV3 else FluidShareInIndexHeader).append('\n')
    entries.forEach { append(it.line()).append('\n') }
  }
  try {
    create(temp).use { out ->
      out.write(text.toByteArray(Charsets.UTF_8))
      out.flush()
      (out as? FileOutputStream)?.fd?.sync()
    }
    Files.move(temp.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  } catch (e: Throwable) {
    runCatching { temp.delete() }
    throw e
  }
  fluidSyncFolder(folder)
}

/**
 * F8.100 (E-74) · Le voci da cui riscrivere l'indice di [folder]: quelle lette, o nessuna se l'indice non si legge. Un
 * indice che non si legge non si cancella: va da parte (`.fluid-share-in-index.bad`), e quello nuovo comincia da qui.
 */
private fun fluidWritableEntries(folder: File, read: FluidIndexRead): List<FluidIndexEntry> {
  if (read.readable) return read.entries
  val bad = File(folder, FluidShareInIndexBad)
  if (!bad.exists()) File(folder, FluidShareInIndexName).renameTo(bad)
  return emptyList()
}

/**
 * F8.100 (E-74) · Rende durevoli le rinomine dentro [folder] (`fsync` della cartella). Dove la cartella non si apre (Windows,
 * dove girano le prove) non fa niente.
 */
internal fun fluidSyncFolder(folder: File) {
  try {
    FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) }
  } catch (_: IOException) {
  } catch (_: UnsupportedOperationException) {
  } catch (_: SecurityException) {
  }
}

/** F8.108 (E-80) · L'impronta SHA-256 di [file], in esadecimale minuscolo. */
internal fun fluidSha256(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  file.inputStream().use { input ->
    val buffer = ByteArray(64 * 1024)
    while (true) {
      val n = input.read(buffer)
      if (n < 0) break
      digest.update(buffer, 0, n)
    }
  }
  return fluidHex(digest.digest())
}

/** F8.108 (E-80) · [bytes] in esadecimale minuscolo. */
internal fun fluidHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
  bytes.forEach { b ->
    val v = b.toInt() and 0xFF
    append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
  }
}

/**
 * F8.108 (E-80) · Vero se [file] è il pezzo (o la copia) che [entry] ha verificato: il peso e, se la voce ce l'ha,
 * l'impronta. Rilegge il file: solo al recupero dopo una morte.
 */
private fun fluidMatches(file: File, entry: FluidIndexEntry): Boolean = try {
  file.isFile && file.length() == entry.bytes && (entry.sha256.isEmpty() || fluidSha256(file) == entry.sha256)
} catch (_: IOException) {
  false
}

/** Un lucchetto per cartella nel processo. Il conteggio sotto lo stesso lucchetto include le pause fra due pezzi. */
private class FluidSessionAccess {
  val lock = Mutex()
  var activeCopies = 0
}

private val fluidSessions = ConcurrentHashMap<File, FluidSessionAccess>()

private fun fluidSessionAccess(folder: File): FluidSessionAccess =
  fluidSessions.getOrPut(folder.absoluteFile.normalize()) { FluidSessionAccess() }

internal fun fluidSessionLock(folder: File): Mutex = fluidSessionAccess(folder).lock

internal suspend fun <T> fluidWhileCopying(folder: File, copy: suspend () -> T): T {
  val session = fluidSessionAccess(folder)
  session.lock.withLock { session.activeCopies++ }
  try {
    return copy()
  } finally {
    withContext(NonCancellable) { session.lock.withLock { session.activeCopies-- } }
  }
}

/** F8.100 (E-74) · I pezzi che una copia di questo processo sta scrivendo adesso: la pulizia dei pezzi a metà non li tocca. */
private val fluidActiveParts: MutableSet<File> = ConcurrentHashMap.newKeySet()

/** F8.100 (E-74) · Un pezzo nuovo in [folder], segnato come in uso finché la copia non lo rilascia ([fluidReleasePart]). */
internal fun fluidNewPart(folder: File): File =
  File(folder, FluidShareInPartPrefix + UUID.randomUUID().toString().replace("-", "").take(16))
    .also { fluidActiveParts += it.absoluteFile.normalize() }

internal fun fluidReleasePart(part: File) {
  fluidActiveParts -= part.absoluteFile.normalize()
}

private fun fluidActive(folder: File, part: String): Boolean = File(folder, part).absoluteFile.normalize() in fluidActiveParts

/**
 * Vero se il file di [entry] c'è, col peso scritto. Vale anche per una voce «in pubblicazione»: il suo nome era libero
 * quando la voce è nata, quindi il file c'è solo dopo la rinomina del pezzo verificato (l'ultima scrittura dell'indice
 * non riuscita, o non ancora fatta). F8.108: mai per un pezzo che si scrive.
 */
private fun fluidValid(folder: File, entry: FluidIndexEntry): Boolean =
  entry.copy && File(folder, entry.name).let { it.isFile && it.length() == entry.bytes }

/**
 * F8.108 (E-80) · Registra nell'indice di [folder] il pezzo [part] **prima di scriverlo**: è la copia del file al posto
 * [position] per [file], di [expected] byte attesi (null se il peso non si sa). Dopo una morte il pezzo ha così
 * un'identità: si distingue da uno a metà e non si cancella per sbaglio. Sotto il lucchetto di [folder]; da chiamare senza
 * cancellazione.
 */
internal fun fluidRegisterPart(folder: File, part: File, position: Int, file: FluidIncomingFile, expected: Long?, create: (File) -> OutputStream) {
  val entries = fluidWritableEntries(folder, fluidReadIndex(folder))
  val entry = FluidIndexEntry(
    position, file.uri.toString(), "", expected ?: -1L, part.name, FluidIndexState.Writing,
    displayName = file.name, mimeType = file.mimeType,
  )
  fluidWriteIndex(folder, entries + entry, create)
}

/**
 * F8.108 (E-80) · Il tentativo sul pezzo [part] è finito senza pubblicarlo (o l'ha pubblicato: allora non c'è più): si toglie
 * il pezzo, **poi** la sua voce «si scrive». Se il pezzo non si toglie, la voce resta (e il prossimo tentativo decide). Sotto
 * il lucchetto di [folder]; da chiamare senza cancellazione.
 */
internal fun fluidDropPart(folder: File, part: File, create: (File) -> OutputStream) {
  if (part.exists() && !part.delete()) return
  val read = fluidReadIndex(folder)
  if (!read.readable) return
  val mine = read.entries.filter { it.state == FluidIndexState.Writing && it.part == part.name }
  if (mine.isNotEmpty()) fluidWriteIndex(folder, read.entries - mine.toSet(), create)
}

/**
 * F8.100 (E-74), F8.108 (E-80) · L'inizio di un tentativo in [folder]: guarda i pezzi lasciati da una morte e toglie il
 * temporaneo dell'indice. Con un indice che non si legge non tocca niente. Sotto il lucchetto di [folder]; fuori dal
 * thread principale.
 *
 * - Una voce «verificata»: se il file finale c'è e combacia (il peso e l'impronta), la rinomina era fatta e la voce diventa
 *   completa; se combacia il pezzo, prende il nome (libero) e la voce diventa completa. Un pezzo più corto del peso
 *   verificato si toglie; uno che non combacia per altro resta, come pezzo dall'esito incerto.
 * - Una voce «si scrive»: senza il pezzo si toglie; se una copia verificata dello stesso file c'è già, il pezzo non serve e
 *   si toglie; un pezzo più corto del peso atteso è a metà e si toglie; altrimenti (l'esito incerto) **resta**, con la voce.
 * - Un pezzo che l'indice non nomina resta com'è: può essere una copia verificata di una versione di prima.
 */
internal fun fluidOpenSession(folder: File, create: (File) -> OutputStream) {
  val read = fluidReadIndex(folder)
  if (!read.readable) return
  var changed = false
  val out = ArrayList<FluidIndexEntry>(read.entries.size)
  val writing = ArrayList<FluidIndexEntry>()
  for (entry in read.entries) {
    when (entry.state) {
      FluidIndexState.Complete -> out += entry
      FluidIndexState.Writing -> writing += entry
      FluidIndexState.Verified -> {
        val partName = entry.part!!
        if (fluidActive(folder, partName)) {
          out += entry
          continue
        }
        changed = true
        val final = File(folder, entry.name)
        val piece = File(folder, partName)
        when {
          fluidMatches(final, entry) -> {
            // La morte fra la rinomina e la voce completa.
            out += entry.complete()
            if (piece.exists()) piece.delete()
          }
          fluidMatches(piece, entry) -> {
            // La morte fra la voce verificata e la rinomina: il pezzo è quello verificato, prende un nome libero.
            val used = HashSet<String>()
            folder.list()?.forEach { used += it.lowercase(Locale.ROOT) }
            out.filter { it.copy }.forEach { used += it.name.lowercase(Locale.ROOT) }
            val name = fluidUniqueName(entry.name, used)
            Files.move(piece.toPath(), File(folder, name).toPath(), StandardCopyOption.ATOMIC_MOVE)
            fluidSyncFolder(folder)
            out += FluidIndexEntry(entry.position, entry.uri, name, entry.bytes, null, FluidIndexState.Complete, entry.sha256)
          }
          // Più corto di quanto verificato: non è la copia, né lo sarà mai.
          piece.isFile && piece.length() < entry.bytes -> piece.delete()
          // Cambiato dopo la verifica: l'esito non si sa, e il pezzo resta.
          piece.exists() -> out += FluidIndexEntry(
            entry.position, entry.uri, "", -1L, partName, FluidIndexState.Writing,
            displayName = entry.displayName, mimeType = entry.mimeType,
          )
          else -> Unit
        }
      }
    }
  }
  for (entry in writing) {
    val piece = File(folder, entry.part!!)
    when {
      fluidActive(folder, entry.part) -> out += entry
      !piece.exists() -> changed = true
      // Una copia verificata dello stesso file c'è: il pezzo non è più l'unica copia.
      out.any { it.same(entry.position, entry.uri) && fluidValid(folder, it) } -> {
        changed = true
        if (!piece.delete()) out += entry
      }
      // Più corto del peso atteso: si è fermato a metà, non è mai stato una copia.
      entry.bytes >= 0 && piece.length() < entry.bytes -> {
        changed = true
        if (!piece.delete()) out += entry
      }
      // Scritto, ma la verifica non è nell'indice: l'esito non si sa, e il pezzo resta.
      else -> out += entry
    }
  }
  if (changed) fluidWriteIndex(folder, out, create)
  File(folder, FluidShareInIndexTemp).let { if (it.exists()) it.delete() }
}

/**
 * F8.100 (E-74) · La copia completa in [folder] del file al posto [position] con l'Uri [uri], se c'è: la sua voce
 * nell'indice e il file col peso scritto. Null se non c'è (o l'indice non si legge). Sotto il lucchetto di [folder].
 */
internal fun fluidCompleteCopy(folder: File, position: Int, uri: String): File? {
  val read = fluidReadIndex(folder)
  return read.entries.firstOrNull { it.same(position, uri) && fluidValid(folder, it) }?.let { File(folder, it.name) }
}

/**
 * F8.100 (E-74) · Pubblica il pezzo verificato [part] ([bytes] byte, impronta [sha256]) come copia del file al posto
 * [position] con l'Uri [uri], col nome [wanted] o, se c'è già un file con quel nome, «nome (2)»…. Prima la voce
 * «verificata», poi la rinomina atomica, poi la voce completa. Se nel frattempo un altro tentativo ha già pubblicato una
 * copia completa dello stesso file, tiene quella e toglie il pezzo. Sotto il lucchetto di [folder]; da chiamare senza
 * cancellazione.
 *
 * Se la rinomina non riesce l'indice torna com'era e l'errore esce (il pezzo lo toglie chi copia). Se non riesce l'ultima
 * scrittura dell'indice la copia è già al suo posto, e la voce «verificata» vale già come completa. F8.108 (E-80): a copia
 * pubblicata, i pezzi dall'esito incerto dello stesso file (di un tentativo morto prima) si tolgono.
 */
internal fun fluidPublish(
  folder: File,
  part: File,
  position: Int,
  uri: String,
  wanted: String,
  bytes: Long,
  sha256: String,
  create: (File) -> OutputStream,
): File {
  val read = fluidReadIndex(folder)
  read.entries.firstOrNull { it.same(position, uri) && fluidValid(folder, it) }?.let { kept ->
    part.delete()
    return File(folder, kept.name)
  }
  val base = fluidWritableEntries(folder, read)
  // La voce di prima per lo stesso file (il suo file non c'è più: l'app l'ha spostato, o non è più quello) lascia il posto a
  // quella nuova, e non tiene il nome: lo tiene solo un file che c'è. Lascia il posto anche la voce «si scrive» del pezzo.
  val others = base.filterNot { it.same(position, uri) && (it.copy || it.part == part.name) }
  val used = HashSet<String>()
  folder.list()?.forEach { used += it.lowercase(Locale.ROOT) }
  others.filter { it.copy }.forEach { used += it.name.lowercase(Locale.ROOT) }
  val name = fluidUniqueName(wanted, used)
  val writing = base.firstOrNull { it.state == FluidIndexState.Writing && it.part == part.name }
  val entry = FluidIndexEntry(
    position, uri, name, bytes, part.name, FluidIndexState.Verified, sha256,
    displayName = writing?.displayName, mimeType = writing?.mimeType,
  )
  fluidWriteIndex(folder, others + entry, create)
  val target = File(folder, name)
  try {
    Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
  } catch (e: IOException) {
    // La rinomina non c'è stata: l'indice torna com'era (con la voce «si scrive»), e chi copia toglie il pezzo e la voce. Se
    // l'indice non torna, la voce «verificata» col pezzo resta, e il prossimo tentativo la finisce.
    try {
      fluidWriteIndex(folder, base, create)
    } catch (_: IOException) {
    }
    throw e
  }
  fluidSyncFolder(folder)
  // F8.108 (E-80) · Ora c'è una copia verificata: i pezzi dall'esito incerto dello stesso file non sono più l'unica copia.
  // Prima si tolgono i pezzi, poi le voci (una voce senza pezzo il prossimo tentativo la toglie).
  val stale = others.filter {
    it.state == FluidIndexState.Writing && it.same(position, uri) && !fluidActive(folder, it.part!!) && File(folder, it.part).let { p -> !p.exists() || p.delete() }
  }
  try {
    fluidWriteIndex(folder, (others - stale.toSet()) + entry.complete(), create)
  } catch (_: IOException) {
    // La copia è al suo posto; la voce «verificata» la ritrova il prossimo tentativo.
  }
  return target
}

/**
 * F8.100 (E-74) · Le copie complete di [folder] secondo l'indice: i file che ci sono, col peso scritto. Una voce «in
 * pubblicazione» la cui rinomina è fatta conta (il file è verificato). Non scrive niente. F8.108: mai un pezzo.
 */
internal fun fluidIndexedCopies(folder: File): List<File> =
  fluidReadIndex(folder).entries.filter { it.copy }.sortedBy { it.position }.mapNotNull { entry ->
    File(folder, entry.name).takeIf { it.isFile && it.length() == entry.bytes }
  }

/**
 * F8.108 (E-79) · Le copie [names] di [folder] passano all'app: le loro voci si tolgono dall'indice, i file non si toccano.
 * Da qui l'engine non le riprende più come sue: una ricopia ne fa una sua (con «nome (2)» se il file dell'app è ancora lì),
 * o dice «non arrivato». Una voce «verificata» il cui pezzo non ha ancora preso il nome non si tocca (l'app non può avere
 * quel file). Con un indice che non si legge non c'è niente da togliere: l'engine non riprende niente. Sotto il lucchetto
 * di [folder].
 */
internal fun fluidRelease(folder: File, names: Set<String>, create: (File) -> OutputStream) {
  val read = fluidReadIndex(folder)
  if (!read.readable) return
  val drop = read.entries.filter {
    it.copy && it.name in names && (it.state == FluidIndexState.Complete || File(folder, it.name).isFile)
  }
  if (drop.isNotEmpty()) fluidWriteIndex(folder, read.entries - drop.toSet(), create)
}

/**
 * Riconosce un pezzo che può essere intero. A sessione inattiva (o in pulizia) include anche i pezzi verificati con
 * rinomina pendente senza file finale (E-102). Da chiamare sotto il lucchetto, senza seguire link.
 */
private fun fluidReviewCopy(
  folder: File,
  piece: File,
  entry: FluidIndexEntry?,
  includePendingVerified: Boolean = false,
): FluidShareInReviewCopy? {
  if (!fluidIsPartName(piece.name) || fluidActive(folder, piece.name) || !Files.isRegularFile(piece.toPath(), NOFOLLOW_LINKS)) return null
  val bytes = piece.length()
  val expected = entry?.bytes?.takeIf { it >= 0 }
  if (expected != null && bytes < expected) return null
  if (entry?.state == FluidIndexState.Verified) {
    val final = File(folder, entry.name)
    if ((!includePendingVerified && fluidMatches(piece, entry)) ||
      (Files.isRegularFile(final.toPath(), NOFOLLOW_LINKS) && fluidMatches(final, entry))) return null
  }
  val displayName = entry?.displayName ?: entry?.name?.takeIf { it.isNotEmpty() }
  return FluidShareInReviewCopy(piece, bytes, expected, entry?.position, displayName, entry?.mimeType)
}

private fun fluidReviewCopies(
  folder: File,
  children: Array<File>,
  entries: List<FluidIndexEntry>,
  includePendingVerified: Boolean = false,
): List<FluidShareInReviewCopy> {
  val byPiece = entries.filter { it.part != null }.associateBy { it.part }
  return children.mapNotNull { fluidReviewCopy(folder, it, byPiece[it.name], includePendingVerified) }.sortedWith(
    compareBy<FluidShareInReviewCopy> { it.position ?: Int.MAX_VALUE }.thenBy { it.file.name },
  )
}

internal fun fluidReviewCopies(folder: File): List<FluidShareInReviewCopy> {
  if (!Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)) return emptyList()
  val children = folder.listFiles() ?: return emptyList()
  val includePendingVerified = fluidSessionAccess(folder).activeCopies == 0
  return fluidReviewCopies(folder, children, fluidReadIndex(folder).entries, includePendingVerified)
}

/** F8.118 (E-87) · Toglie solo i figli che la chiusura e la scadenza potevano già togliere, senza seguire link. */
private fun fluidDeleteTree(file: File): Boolean {
  if (Files.isDirectory(file.toPath(), NOFOLLOW_LINKS)) {
    val children = file.listFiles() ?: return false
    val removed = children.map(::fluidDeleteTree)
    if (!removed.all { it }) return false
  }
  return file.delete() || !Files.exists(file.toPath(), NOFOLLOW_LINKS)
}

internal fun fluidDropSession(folder: File, due: () -> Boolean = { true }): Boolean {
  val session = fluidSessionAccess(folder)
  if (!session.lock.tryLock()) return false
  try {
    return !due() || fluidDropSessionLocked(folder, session)
  } finally {
    session.lock.unlock()
  }
}

internal suspend fun fluidDropClosedSession(folder: File) {
  val session = fluidSessionAccess(folder)
  session.lock.withLock { fluidDropSessionLocked(folder, session) }
}

private fun fluidDropSessionLocked(folder: File, session: FluidSessionAccess): Boolean {
  if (session.activeCopies != 0) return false
  try {
    if (!Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)) return fluidDeleteTree(folder)
    val children = folder.listFiles() ?: return false
    val read = fluidReadIndex(folder)
    val retained = fluidReviewCopies(folder, children, read.entries, includePendingVerified = true).map { it.file.name }.toSet()
    if (retained.isEmpty()) return fluidDeleteTree(folder)
    // L'indice resta finché rimangono i pezzi: conserva la loro identità anche se la pulizia si interrompe.
    val removed = children.filterNot { it.name in retained || it.name == FluidShareInIndexName || it.name == FluidShareInIndexBad }
      .map(::fluidDeleteTree)
    if (!removed.all { it }) return false
    val entries = read.entries.filter { it.part in retained }
    if (read.readable && entries.size != read.entries.size) fluidWriteIndex(folder, entries, ::FileOutputStream)
    return true
  } catch (_: IOException) {
    return false
  } catch (_: SecurityException) {
    return false
  }
}

/** F8.118 (E-87) · Lo scarto riguarda un singolo pezzo e ricontrolla il suo stato sotto il lucchetto. */
internal fun fluidDiscardReviewCopy(folder: File, file: File): Boolean {
  val piece = file.absoluteFile.normalize()
  if (piece.parentFile != folder.absoluteFile.normalize() || !fluidIsPartName(piece.name)) return false
  if (!Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)) return !Files.exists(folder.toPath(), NOFOLLOW_LINKS)
  if (fluidActive(folder, piece.name)) return false
  if (!Files.exists(piece.toPath(), NOFOLLOW_LINKS)) return true
  val read = fluidReadIndex(folder)
  val entry = read.entries.firstOrNull { it.part == piece.name }
  val includePendingVerified = fluidSessionAccess(folder).activeCopies == 0
  if (fluidReviewCopy(folder, piece, entry, includePendingVerified) == null || !piece.delete()) return false
  fluidSyncFolder(folder)
  if (entry != null) {
    // Anche se il disco rifiuta l'aggiornamento, una voce senza il pezzo non è più visibile e verrà ripulita.
    try {
      fluidWriteIndex(folder, read.entries.filterNot { it.part == piece.name }, ::FileOutputStream)
    } catch (_: IOException) {
    } catch (_: SecurityException) {
    }
  }
  return true
}
