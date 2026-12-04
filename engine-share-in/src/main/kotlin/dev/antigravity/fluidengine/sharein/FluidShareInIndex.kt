package dev.antigravity.fluidengine.sharein

import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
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
 * - Una copia nasce in un **pezzo** nascosto (`.fluid-share-in-part-…`), mai sul nome finale. Solo dopo la verifica
 *   (il flusso finito senza errori, il peso dichiarato raggiunto, lo spazio ancora sopra il margine, i byte sul disco con
 *   `fsync`) si **pubblica**: (1) l'indice scrive la voce «in pubblicazione» col nome del pezzo; (2) il pezzo prende il
 *   nome finale con una rinomina atomica; (3) l'indice scrive la voce «completa». Se il tentativo fallisce, si toglie
 *   solo il pezzo.
 * - L'indice (`.fluid-share-in-index`) è un file di testo nella cartella, riscritto ogni volta per intero in un
 *   temporaneo, con `fsync`, e messo al suo posto con una rinomina atomica: dopo una morte c'è quello di prima o quello
 *   nuovo, mai uno a metà.
 * - All'inizio di ogni tentativo nella cartella ([fluidOpenSession]) una pubblicazione interrotta da una morte si finisce
 *   (il pezzo verificato prende il nome, o la rinomina già fatta si registra), e i pezzi a metà si tolgono.
 * - Un file già completo nella cartella (lo stesso Uri allo stesso posto della lista) non si copia più: si riprende
 *   com'è ([fluidCompleteCopy]) e l'altra app non viene interrogata di nuovo.
 * - Una copia nuova non prende mai il nome di un file che c'è già nella cartella: un file che l'engine non riconosce come
 *   suo resta com'è, e la copia nuova prende «nome (2)».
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

/** F8.100 (E-74) · La prima riga dell'indice, con la versione del formato. */
internal const val FluidShareInIndexHeader: String = "fluid-share-in-index 1"

/**
 * F8.100 (E-74) · Una voce dell'indice: il file al posto [position] della lista, con l'Uri [uri], è la copia [name] di
 * [bytes] byte. Con [part] la voce è «in pubblicazione»: il pezzo [part] è verificato e sta per prendere il nome [name].
 */
internal class FluidIndexEntry(val position: Int, val uri: String, val name: String, val bytes: Long, val part: String? = null) {
  fun same(position: Int, uri: String): Boolean = this.position == position && this.uri == uri
  fun complete(): FluidIndexEntry = FluidIndexEntry(position, uri, name, bytes, null)
  fun line(): String = listOf(position.toString(), enc(uri), enc(name), bytes.toString(), part?.let(::enc).orEmpty()).joinToString("\t")

  companion object {
    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")
    private fun dec(text: String): String = URLDecoder.decode(text, "UTF-8")

    /** Una riga dell'indice; null se non è una riga valida. */
    fun parse(line: String): FluidIndexEntry? {
      val parts = line.split('\t')
      if (parts.size != 5) return null
      val position = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
      val bytes = parts[3].toLongOrNull()?.takeIf { it >= 0 } ?: return null
      val name = dec(parts[2])
      val part = parts[4].takeIf { it.isNotEmpty() }?.let(::dec)
      // Un nome con una barra o che comincia col punto non è una copia: l'indice non è il nostro.
      if (!fluidIsCopyName(name) || (part != null && !(part.startsWith(FluidShareInPartPrefix) && '/' !in part && '\\' !in part))) return null
      return FluidIndexEntry(position, dec(parts[1]), name, bytes, part)
    }
  }
}

/** F8.100 (E-74) · Vero per un nome che può essere quello di una copia: non vuoto, senza barre, non col punto in testa. */
internal fun fluidIsCopyName(name: String): Boolean =
  name.isNotEmpty() && !name.startsWith(".") && '/' !in name && '\\' !in name

/** F8.100 (E-74) · L'indice letto: le voci, e se si è potuto leggere (un indice che non c'è si legge: è vuoto). */
internal class FluidIndexRead(val entries: List<FluidIndexEntry>, val readable: Boolean)

/** F8.100 (E-74) · Legge l'indice di [folder]. Un indice rovinato o di un formato sconosciuto è «non si legge». */
internal fun fluidReadIndex(folder: File): FluidIndexRead {
  val file = File(folder, FluidShareInIndexName)
  if (!file.exists()) return FluidIndexRead(emptyList(), readable = true)
  return try {
    val lines = file.readText(Charsets.UTF_8).split('\n').map { it.trimEnd('\r') }
    if (lines.firstOrNull() != FluidShareInIndexHeader) return FluidIndexRead(emptyList(), readable = false)
    val entries = lines.drop(1).filter { it.isNotEmpty() }.map { FluidIndexEntry.parse(it) ?: return FluidIndexRead(emptyList(), readable = false) }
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
 */
internal fun fluidWriteIndex(folder: File, entries: List<FluidIndexEntry>, create: (File) -> OutputStream) {
  val temp = File(folder, FluidShareInIndexTemp)
  val text = buildString {
    append(FluidShareInIndexHeader).append('\n')
    entries.forEach { append(it.line()).append('\n') }
  }
  create(temp).use { out ->
    out.write(text.toByteArray(Charsets.UTF_8))
    out.flush()
    (out as? FileOutputStream)?.fd?.sync()
  }
  Files.move(temp.toPath(), File(folder, FluidShareInIndexName).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  fluidSyncFolder(folder)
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

/** F8.100 (E-74) · Un lucchetto per cartella d'arrivo, nel processo: gli indici e le pubblicazioni non si accavallano. */
private val fluidSessionLocks = ConcurrentHashMap<String, Mutex>()

internal fun fluidSessionLock(folder: File): Mutex = fluidSessionLocks.getOrPut(folder.absoluteFile.normalize().path) { Mutex() }

/** F8.100 (E-74) · I pezzi che una copia di questo processo sta scrivendo adesso: la pulizia dei pezzi a metà non li tocca. */
private val fluidActiveParts: MutableSet<String> = ConcurrentHashMap.newKeySet()

/** F8.100 (E-74) · Un pezzo nuovo in [folder], segnato come in uso finché la copia non lo rilascia ([fluidReleasePart]). */
internal fun fluidNewPart(folder: File): File =
  File(folder, FluidShareInPartPrefix + UUID.randomUUID().toString().replace("-", "").take(16)).also { fluidActiveParts += it.absolutePath }

internal fun fluidReleasePart(part: File) {
  fluidActiveParts -= part.absolutePath
}

/**
 * Vero se il file di [entry] c'è, col peso scritto. Vale anche per una voce «in pubblicazione»: il suo nome era libero
 * quando la voce è nata, quindi il file c'è solo dopo la rinomina del pezzo verificato (l'ultima scrittura dell'indice
 * non riuscita, o non ancora fatta).
 */
private fun fluidValid(folder: File, entry: FluidIndexEntry): Boolean =
  File(folder, entry.name).let { it.isFile && it.length() == entry.bytes }

/**
 * F8.100 (E-74) · L'inizio di un tentativo in [folder]: finisce le pubblicazioni interrotte da una morte e toglie i pezzi a
 * metà (quelli che nessuna copia di questo processo sta scrivendo) e il temporaneo dell'indice. Con un indice che non si
 * legge non toglie niente. Sotto il lucchetto di [folder]; fuori dal thread principale.
 *
 * Una voce «in pubblicazione»: se il file finale c'è col peso giusto la rinomina era fatta, e la voce diventa completa; se
 * c'è il pezzo col peso giusto (verificato prima della voce) prende il nome, e la voce diventa completa; se no la voce si
 * toglie (niente di completo da riprendere).
 */
internal fun fluidOpenSession(folder: File, create: (File) -> OutputStream) {
  val read = fluidReadIndex(folder)
  if (!read.readable) return
  var changed = false
  val out = ArrayList<FluidIndexEntry>(read.entries.size)
  for (entry in read.entries) {
    val part = entry.part
    if (part == null) {
      out += entry
      continue
    }
    changed = true
    val final = File(folder, entry.name)
    val piece = File(folder, part)
    when {
      final.isFile && final.length() == entry.bytes -> {
        out += entry.complete()
        if (piece.exists()) piece.delete()
      }
      piece.isFile && piece.length() == entry.bytes && piece.absolutePath !in fluidActiveParts -> {
        // La morte fra la voce e la rinomina: il pezzo è verificato, la rinomina si finisce su un nome libero.
        // Il nome è libero se non c'è un file né un'altra voce con quel nome.
        val used = HashSet<String>()
        folder.list()?.forEach { used += it.lowercase(Locale.ROOT) }
        out.forEach { used += it.name.lowercase(Locale.ROOT) }
        val name = fluidUniqueName(entry.name, used)
        Files.move(piece.toPath(), File(folder, name).toPath(), StandardCopyOption.ATOMIC_MOVE)
        fluidSyncFolder(folder)
        out += FluidIndexEntry(entry.position, entry.uri, name, entry.bytes)
      }
      else -> Unit
    }
  }
  if (changed) fluidWriteIndex(folder, out, create)
  // Accanto a un indice messo da parte perché non si leggeva, un pezzo può essere una copia che quell'indice nominava.
  val keepParts = File(folder, FluidShareInIndexBad).exists()
  folder.listFiles()?.forEach { file ->
    val part = file.name.startsWith(FluidShareInPartPrefix) && file.absolutePath !in fluidActiveParts && !keepParts
    if (part || file.name == FluidShareInIndexTemp) file.delete()
  }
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
 * F8.100 (E-74) · Pubblica il pezzo verificato [part] ([bytes] byte) come copia del file al posto [position] con l'Uri
 * [uri], col nome [wanted] o, se c'è già un file con quel nome, «nome (2)»…. Prima la voce «in pubblicazione», poi la
 * rinomina atomica, poi la voce completa. Se nel frattempo un altro tentativo ha già pubblicato una copia completa dello
 * stesso file, tiene quella e toglie il pezzo. Sotto il lucchetto di [folder]; da chiamare senza cancellazione.
 *
 * Se la rinomina non riesce l'indice torna com'era e l'errore esce (il pezzo lo toglie chi copia). Se non riesce l'ultima
 * scrittura dell'indice la copia è già al suo posto, e la voce «in pubblicazione» vale già come completa.
 */
internal fun fluidPublish(folder: File, part: File, position: Int, uri: String, wanted: String, bytes: Long, create: (File) -> OutputStream): File {
  val read = fluidReadIndex(folder)
  read.entries.firstOrNull { it.same(position, uri) && fluidValid(folder, it) }?.let { kept ->
    part.delete()
    return File(folder, kept.name)
  }
  if (!read.readable) {
    // Un indice che non si legge non si cancella: va da parte, e quello nuovo comincia da qui.
    val bad = File(folder, FluidShareInIndexBad)
    if (!bad.exists()) File(folder, FluidShareInIndexName).renameTo(bad)
  }
  // La voce di prima per lo stesso file (il suo file non c'è più: l'app l'ha spostato, o non è più quello) lascia il posto a
  // quella nuova, e non tiene il nome: lo tiene solo un file che c'è.
  val others = read.entries.filterNot { it.same(position, uri) }
  val used = HashSet<String>()
  folder.list()?.forEach { used += it.lowercase(Locale.ROOT) }
  others.forEach { used += it.name.lowercase(Locale.ROOT) }
  val name = fluidUniqueName(wanted, used)
  val entry = FluidIndexEntry(position, uri, name, bytes, part.name)
  fluidWriteIndex(folder, others + entry, create)
  val target = File(folder, name)
  try {
    Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
  } catch (e: IOException) {
    // La rinomina non c'è stata: l'indice torna com'era, e chi copia toglie il pezzo. Se l'indice non torna, la voce «in
    // pubblicazione» resta senza pezzo né file, e il prossimo tentativo la toglie.
    try {
      fluidWriteIndex(folder, read.entries, create)
    } catch (_: IOException) {
    }
    throw e
  }
  fluidSyncFolder(folder)
  try {
    fluidWriteIndex(folder, others + entry.complete(), create)
  } catch (_: IOException) {
    // La copia è al suo posto; la voce «in pubblicazione» la ritrova il prossimo tentativo.
  }
  return target
}

/**
 * F8.100 (E-74) · Le copie complete di [folder] secondo l'indice: i file che ci sono, col peso scritto. Una voce «in
 * pubblicazione» la cui rinomina è fatta conta (il file è verificato). Non scrive niente.
 */
internal fun fluidIndexedCopies(folder: File): List<File> =
  fluidReadIndex(folder).entries.sortedBy { it.position }.mapNotNull { entry ->
    File(folder, entry.name).takeIf { it.isFile && it.length() == entry.bytes }
  }
