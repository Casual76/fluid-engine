package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
 */
internal class ArchiveDirectoryTarget(directory: File, private val conflict: FluidArchiveConflict) : FluidArchiveTarget {
  private val root: File = directory.canonicalFile
  private val parts = HashMap<String, File>()

  override suspend fun open(entry: FluidArchiveEntry): OutputStream? = withContext(Dispatchers.IO) {
    val destination = place(entry)
    val parent = destination.parentFile ?: throw ArchiveProblem.Unsafe.error()
    makeFolders(parent)
    if (destination.exists()) {
      if (conflict == FluidArchiveConflict.Skip) return@withContext null
      if (destination.isDirectory && conflict != FluidArchiveConflict.Rename) throw ArchiveProblem.Conflict.error()
    }
    // Un file a metà della stessa voce, lasciato da un processo ucciso: alla ripresa si toglie.
    parent.listFiles { file -> file.isFile && file.name.startsWith(".${destination.name}.") && file.name.endsWith(PartSuffix) }
      ?.forEach { it.delete() }
    val part = File(parent, ".${destination.name}.${token()}$PartSuffix")
    val stream = try {
      FileOutputStream(part)
    } catch (e: IOException) {
      throw ArchiveProblem.Unreadable.error(e)
    }
    synchronized(parts) { parts[entry.path] = part }
    stream
  }

  override suspend fun completed(entry: FluidArchiveEntry) = withContext(Dispatchers.IO) {
    val part = synchronized(parts) { parts.remove(entry.path) } ?: return@withContext
    try {
      val destination = place(entry)
      var placed: File? = null
      var attempt = 1
      while (placed == null) {
        if (attempt > MaxRenames) throw ArchiveProblem.Conflict.error()
        val candidate = if (attempt == 1) destination else numbered(destination, attempt)
        when {
          !candidate.exists() -> if (move(part, candidate, replace = false)) placed = candidate
          conflict == FluidArchiveConflict.Skip -> return@withContext
          candidate.isDirectory -> if (conflict != FluidArchiveConflict.Rename) throw ArchiveProblem.Conflict.error()
          conflict == FluidArchiveConflict.Replace -> if (move(part, candidate, replace = true)) placed = candidate
        }
        attempt++
      }
      entry.modifiedAtMillis?.let { placed.setLastModified(it) }
    } finally {
      part.delete()
    }
  }

  override suspend fun abandoned(entry: FluidArchiveEntry) {
    withContext(NonCancellable + Dispatchers.IO) { synchronized(parts) { parts.remove(entry.path) }?.delete() }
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
  }
}
