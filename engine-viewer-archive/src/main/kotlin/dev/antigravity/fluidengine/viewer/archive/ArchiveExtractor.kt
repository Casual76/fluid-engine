package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import java.util.Locale

// ================================================================================================================
// F8.33 · L'estrazione, una sola per la pagina del visore e per [FluidArchive]
//
// Il decodificatore (libarchive, Commons Compress per i 7z cifrati) controlla già percorsi, pesi e limiti. Qui si
// controlla di nuovo, senza fidarsi di lui: un decodificatore nuovo, un archivio che mente sul peso di una voce o un
// errore in un ramo raro non devono bastare per scrivere fuori dalla destinazione o riempire il disco.
// ================================================================================================================

/** I controlli che non si fidano del decodificatore. */
internal object ArchiveGuard {
  /**
   * L'elenco come lo vede chi estrae: senza i percorsi non sicuri (assoluti, con `..`, con caratteri che un disco non
   * accetta), che contano fra quelli ignorati, e con le voci oltre [FluidArchiveLimits.maxEntries] come un problema.
   */
  fun sanitize(index: ArchiveIndex, limits: FluidArchiveLimits): ArchiveIndex {
    val safe = index.items.filter { archiveSafePath(it.path) == it.path }
    val hidden = index.items.size - safe.size
    val tooMany = safe.size > limits.maxEntries
    return if (hidden == 0 && !tooMany) index else index.copy(
      items = if (tooMany) safe.take(limits.maxEntries) else safe,
      hiddenPaths = index.hiddenPaths + hidden,
      problem = if (tooMany) ArchiveProblem.Limit else index.problem,
    )
  }

  /** Si estrae da [index]? Se no, il perché: un RAR protetto, un elenco cifrato, un elenco letto solo in parte. */
  fun readable(index: ArchiveIndex) {
    when {
      // Un RAR protetto: libarchive non decifra i RAR, e nessun altro decodificatore qui è verificato per farlo. Si dice
      // subito, senza aprire un'uscita: mai un'estrazione a metà o file rotti.
      index.protection == ArchiveProtection.Rar -> throw ArchiveProblem.RarProtected.error()
      index.protection == ArchiveProtection.SevenZipHeaders && index.items.isEmpty() -> throw ArchiveProblem.Locked.error()
      index.sevenZipFallback && !SevenZipAes.available -> throw ArchiveProblem.Locked.error()
      index.streamedZip -> throw ArchiveProblem.Broken.error()
      index.problem != null -> throw index.problem.error()
    }
  }

  /**
   * Tutto ciò che si controlla prima della prima uscita. [items] devono essere voci offerte dall'elenco ([ArchiveTree.extractable]):
   * file regolari, percorsi relativi sicuri, nomi unici anche senza le maiuscole e mai il nome di una cartella di un'altra
   * voce scelta. I pesi dichiarati stanno nei limiti. Una voce cifrata vuole la password.
   */
  fun preflight(index: ArchiveIndex, items: List<ArchiveItem>, password: CharArray?, limits: FluidArchiveLimits) {
    readable(index)
    if (items.size > limits.maxEntries) throw ArchiveProblem.Limit.error()
    val offered = index.tree.extractable.associateBy { it.ordinal }
    val names = HashSet<String>()
    for (item in items) {
      if (offered[item.ordinal] != item || item.kind != ArchiveKind.File || archiveSafePath(item.path) != item.path) {
        throw ArchiveProblem.Unsafe.error()
      }
      if (!names.add(item.path.lowercase(Locale.ROOT))) throw ArchiveProblem.Unsafe.error()
    }
    for (item in items) {
      var parent = item.parent
      while (parent.isNotEmpty()) {
        if (parent.lowercase(Locale.ROOT) in names) throw ArchiveProblem.Unsafe.error()
        parent = parent.substringBeforeLast('/', "")
      }
    }
    val budget = ArchiveBudget(index.compressedSize, limits)
    for (item in items) item.bytes?.let(budget::addEntry)
    if (password == null && (index.sevenZipFallback || items.any { it.encrypted })) throw ArchiveProblem.Locked.error()
  }
}

/**
 * La copia di alcune voci in una destinazione: i controlli prima ([ArchiveGuard.preflight]), la password provata su una
 * voce sola, poi ogni voce in un'uscita sorvegliata ([GuardedOutput]) che si toglie se si ferma a metà.
 */
internal class ArchiveExtractor(
  private val source: FluidViewerSource,
  private val decoder: ArchiveDecoder,
  private val limits: FluidArchiveLimits,
) {
  suspend fun run(
    index: ArchiveIndex,
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    target: FluidArchiveTarget,
    passwordChecked: Boolean = false,
    onProgress: suspend (FluidArchiveProgress) -> Unit = {},
  ): FluidArchiveResult {
    ArchiveGuard.preflight(index, items, password, limits)
    if (password != null && !passwordChecked) checkPassword(index, items, encoding, password)
    val completed = mutableListOf<FluidArchiveEntry>()
    val skipped = mutableListOf<FluidArchiveEntry>()
    val budget = ArchiveBudget(index.compressedSize, limits)
    var bytes = 0L
    onProgress(FluidArchiveProgress(0, items.size, 0L))
    copy(index, items.sortedBy { it.ordinal }, encoding, password) { item, write ->
      val entry = item.entry()
      val output = target.open(entry)
      if (output == null) {
        skipped += entry
      } else {
        var written = false
        val guarded = GuardedOutput(output, item.bytes, budget)
        try {
          guarded.use { write(it) }
          guarded.finish()
          written = true
        } finally {
          if (!written) withContext(NonCancellable) { target.abandoned(entry) }
        }
        target.completed(entry)
        bytes += guarded.count
        completed += entry
      }
      onProgress(FluidArchiveProgress(completed.size + skipped.size, items.size, bytes, entry))
    }
    return FluidArchiveResult(completed.toList(), skipped.toList(), bytes)
  }

  /** La password su una voce cifrata sola, la più piccola, senza scrivere niente: sbagliata, nessuna uscita si apre. */
  suspend fun checkPassword(index: ArchiveIndex, items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray) {
    val sample = items.filter { it.encrypted && (it.bytes ?: 0L) > 0L }.minByOrNull { it.bytes ?: Long.MAX_VALUE }
      ?: items.filter { it.encrypted || index.sevenZipFallback }.minByOrNull { it.bytes ?: Long.MAX_VALUE }
      ?: return
    val budget = ArchiveBudget(index.compressedSize, limits)
    copy(index, listOf(sample), encoding, password) { item, write ->
      val discard = GuardedOutput(DiscardOutput, item.bytes, budget)
      discard.use { write(it) }
    }
  }

  /** Le voci dal decodificatore giusto: libarchive, o Commons Compress per i 7z cifrati. */
  suspend fun copy(
    index: ArchiveIndex,
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) {
    currentCoroutineContext().ensureActive()
    if (index.sevenZipFallback) {
      SevenZipAes.extract(source, items, password ?: throw ArchiveProblem.Locked.error(), limits, write)
    } else decoder.extract(items, encoding, password, write)
  }
}

/**
 * L'uscita di una voce, sorvegliata: mai più byte di quanti la voce ne dichiara (un archivio che mente è danneggiato),
 * mai oltre i limiti della voce e del totale (una bomba senza peso dichiarato si ferma qui).
 */
internal class GuardedOutput(
  private val out: OutputStream,
  private val declared: Long?,
  private val budget: ArchiveBudget,
) : OutputStream() {
  var count = 0L
    private set

  override fun write(b: Int) {
    add(1)
    out.write(b)
  }

  override fun write(b: ByteArray, off: Int, len: Int) {
    add(len.toLong())
    out.write(b, off, len)
  }

  private fun add(n: Long) {
    val next = count + n
    if (declared != null && next > declared) throw ArchiveProblem.Broken.error()
    budget.checkRead(next)
    count = next
  }

  /** La voce è finita: il peso deve tornare, e conta nel totale. */
  fun finish() {
    if (declared != null && count != declared) throw ArchiveProblem.Broken.error()
    budget.addEntry(count)
  }

  override fun flush() = out.flush()

  override fun close() = out.close()
}

internal object DiscardOutput : OutputStream() {
  override fun write(b: Int) = Unit
  override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

/**
 * Le voci in una cartella del disco ([FluidArchiveTarget.directory]). Ogni voce va in un file nascosto accanto al suo
 * posto e si rinomina solo alla fine: un file col nome giusto è sempre intero.
 *
 * R6-C1 (`review/R6/w1/sol.md` 2) · I file a metà sono **di un lavoro** (`.<nome>.<lavoro>-<n>.fluid-part`), e il lavoro li
 * tiene dall'apertura alla pubblicazione: nel registro di questo processo ([Live]) e col lucchetto del file, che vede
 * anche un altro processo. Prima una seconda estrazione nella stessa cartella cercava «il file a metà lasciato da un
 * processo ucciso» solo per nome e toglieva quello della prima, ancora viva: la prima si fermava con un errore e restava
 * solo il file della seconda, anche con «Rinomina». Adesso si toglie solo il file a metà che nessuno tiene più, cioè quello
 * di una ripresa abbandonata (il processo ucciso a metà di una voce). «Rinomina» si applica quando la voce si pubblica
 * ([completed]), sul primo nome libero in quel momento.
 */
internal class ArchiveDirectoryTarget(directory: File, private val conflict: FluidArchiveConflict) : FluidArchiveTarget {
  private val root: File = directory.canonicalFile
  private val parts = HashMap<String, Part>()
  /** Il lavoro: un nome a caso, nel nome dei suoi file a metà. */
  private val job = token()
  private var serial = 0

  /** Un file a metà e il canale che lo scrive: il canale tiene il lucchetto del file fino alla pubblicazione. */
  private class Part(val file: File, val channel: FileChannel) {
    /** Chiude il canale (e con lui il lucchetto), toglie il file se è ancora lì (non pubblicato) ed esce dal registro. */
    fun release() {
      try {
        channel.close()
      } catch (_: IOException) {
        // Il file si toglie lo stesso.
      }
      file.delete()
      synchronized(Live) { Live.remove(file.path) }
    }
  }

  override suspend fun open(entry: FluidArchiveEntry): OutputStream? = withContext(Dispatchers.IO) {
    val destination = place(entry)
    val parent = destination.parentFile ?: throw ArchiveProblem.Unsafe.error()
    makeFolders(parent)
    if (destination.exists()) {
      if (conflict == FluidArchiveConflict.Skip) return@withContext null
      if (destination.isDirectory && conflict != FluidArchiveConflict.Rename) throw ArchiveProblem.Conflict.error()
    }
    val part = synchronized(Live) {
      // Un file a metà della stessa voce che nessuno tiene più (il processo ucciso): alla ripresa si toglie. Quello di un
      // lavoro vivo, di questo processo o di un altro, resta.
      sweep(parent, destination.name)
      val file = File(parent, ".${destination.name}.$job-${serial++}$PartSuffix")
      val channel = try {
        FileChannel.open(file.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
      } catch (e: IOException) {
        throw ArchiveProblem.Unreadable.error(e)
      }
      // Il lucchetto dice agli altri processi che il file è vivo. Su un disco senza lucchetti resta il registro.
      try {
        channel.tryLock()
      } catch (_: IOException) {
        // Nessun lucchetto: vale il registro.
      } catch (_: OverlappingFileLockException) {
        // Nessun lucchetto: vale il registro.
      }
      Live += file.path
      Part(file, channel)
    }
    synchronized(parts) { parts.put(entry.path, part) }?.release()
    PartOutput(part.channel)
  }

  // La voce è intera: la pubblicazione (un cambio di nome) si finisce anche se intanto il lavoro è annullato, e il file a
  // metà esce sempre dal registro.
  override suspend fun completed(entry: FluidArchiveEntry) = withContext(NonCancellable + Dispatchers.IO) {
    val part = synchronized(parts) { parts.remove(entry.path) } ?: return@withContext
    var placed: File? = null
    try {
      val destination = place(entry)
      var attempt = 1
      while (placed == null) {
        if (attempt > MaxRenames) throw ArchiveProblem.Conflict.error()
        val candidate = if (attempt == 1) destination else numbered(destination, attempt)
        when {
          !candidate.exists() -> if (move(part.file, candidate, replace = false)) placed = candidate
          conflict == FluidArchiveConflict.Skip -> return@withContext
          candidate.isDirectory -> if (conflict != FluidArchiveConflict.Rename) throw ArchiveProblem.Conflict.error()
          conflict == FluidArchiveConflict.Replace -> if (move(part.file, candidate, replace = true)) placed = candidate
        }
        attempt++
      }
    } finally {
      part.release()
    }
    entry.modifiedAtMillis?.let { placed?.setLastModified(it) }
    Unit
  }

  override suspend fun abandoned(entry: FluidArchiveEntry) {
    withContext(NonCancellable + Dispatchers.IO) { synchronized(parts) { parts.remove(entry.path) }?.release() }
  }

  /**
   * Toglie i file a metà di [name] in [folder] che nessuno tiene: non sono di un lavoro vivo di questo processo ([Live])
   * e il loro lucchetto si prende (un altro processo vivo lo terrebbe; quello di un processo ucciso il sistema l'ha già
   * lasciato). Nel dubbio (un disco senza lucchetti, un file che non si apre) il file resta: meglio un file nascosto in più
   * che il lavoro di un altro perso. Si chiama col monitor di [Live].
   */
  private fun sweep(folder: File, name: String) {
    val found = folder.listFiles { file -> file.isFile && file.name.startsWith(".$name.") && file.name.endsWith(PartSuffix) }
      ?: return
    for (file in found) {
      if (file.path in Live) continue
      if (abandonedPart(file)) file.delete()
    }
  }

  private fun abandonedPart(file: File): Boolean {
    return try {
      FileChannel.open(file.toPath(), StandardOpenOption.WRITE).use { channel ->
        val lock = channel.tryLock() ?: return false
        lock.release()
        true
      }
    } catch (_: OverlappingFileLockException) {
      false
    } catch (_: IOException) {
      false
    }
  }

  /** Il posto di [entry]: dentro la cartella anche dopo aver seguito i collegamenti che ci sono già. */
  private fun place(entry: FluidArchiveEntry): File {
    val safe = archiveSafePath(entry.path) ?: throw ArchiveProblem.Unsafe.error()
    val file = try {
      File(root, safe).canonicalFile
    } catch (e: IOException) {
      throw ArchiveProblem.Unsafe.error(e)
    }
    if (!file.path.startsWith(root.path + File.separator)) throw ArchiveProblem.Unsafe.error()
    return file
  }

  private fun makeFolders(folder: File) {
    if (folder.isDirectory) return
    if (folder.exists()) throw ArchiveProblem.Conflict.error()
    if (!folder.mkdirs() && !folder.isDirectory) {
      // Un pezzo del percorso è un file: lo stesso nome non può essere anche una cartella.
      throw ArchiveProblem.Conflict.error()
    }
  }

  /**
   * Sposta [part] in [target]; falso se intanto [target] è nato (si prova il nome dopo). Senza [replace] niente mossa
   * atomica: su Linux e su Windows sostituirebbe in silenzio un file nato nel frattempo, mentre la mossa semplice (nella
   * stessa cartella è un cambio di nome) si ferma con `FileAlreadyExistsException`.
   */
  private fun move(part: File, target: File, replace: Boolean): Boolean {
    return try {
      if (replace) {
        try {
          Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
          Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
      } else {
        Files.move(part.toPath(), target.toPath())
      }
      true
    } catch (_: FileAlreadyExistsException) {
      false
    } catch (e: IOException) {
      if (!replace && target.exists()) false else throw ArchiveProblem.Unreadable.error(e)
    }
  }

  private fun numbered(file: File, n: Int): File {
    val name = file.name
    val dot = name.lastIndexOf('.')
    val renamed = if (dot > 0) "${name.substring(0, dot)} ($n)${name.substring(dot)}" else "$name ($n)"
    return File(file.parentFile, renamed)
  }

  private fun token(): String = ByteArray(8).also(Random::nextBytes).joinToString("") { "%02x".format(it) }

  private companion object {
    const val PartSuffix = ".fluid-part"
    const val MaxRenames = 9_999
    val Random = SecureRandom()

    /** R6-C1 · I file a metà dei lavori vivi di questo processo (il percorso): nessuno li toglie. */
    val Live = HashSet<String>()
  }
}

/**
 * R6-C1 · L'uscita di un file a metà: scrive nel canale del file e alla chiusura lo lascia aperto, perché il canale tiene il
 * lucchetto fino alla pubblicazione ([ArchiveDirectoryTarget.completed]) o all'abbandono.
 */
private class PartOutput(private val channel: FileChannel) : OutputStream() {
  private var closed = false

  override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

  override fun write(b: ByteArray, off: Int, len: Int) {
    if (closed) throw IOException("Stream closed")
    val buffer = ByteBuffer.wrap(b, off, len)
    while (buffer.hasRemaining()) channel.write(buffer)
  }

  override fun close() {
    closed = true
  }
}
