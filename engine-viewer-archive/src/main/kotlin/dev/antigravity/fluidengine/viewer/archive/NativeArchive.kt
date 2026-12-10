package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.Locale

internal const val ArchiveBufferSize = 64 * 1024

internal enum class ArchiveFormat { Zip, SevenZip, Rar, Tar, Compressed }

/**
 * F8.33 · Chi legge l'elenco di un archivio e ne copia le voci. Il visore e [FluidArchive] passano da qui, e le prove sul
 * JVM (dove libarchive non si carica) ne mettono uno loro: i controlli di sicurezza dell'estrazione ([ArchiveExtractor])
 * non si fidano del decodificatore.
 */
internal interface ArchiveDecoder {
  suspend fun index(encoding: ArchiveEncoding): ArchiveIndex

  suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  )

  /**
   * R38 · E-129 · La copia con altri limiti di quelli del decodificatore: la prova della password per la richiesta
   * all'app non si ferma sui pesi delle voci prima di quella provata. Di serie la copia di sopra.
   */
  suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    limits: FluidArchiveLimits,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) = extract(items, encoding, password, write)
}

internal class NativeArchive(
  private val source: FluidViewerSource,
  private val hint: ArchiveFormat,
  private val strings: FluidArchiveStrings = FluidArchiveStrings.of(FluidLanguage.current),
  private val limits: FluidArchiveLimits = FluidArchiveLimits(),
  /** R38 · E-129: i limiti dell'elenco (con l'estrazione dell'app più larghi di [limits], che valgono per l'anteprima). */
  private val listing: FluidArchiveLimits = limits,
) : ArchiveDecoder {
  override suspend fun index(encoding: ArchiveEncoding): ArchiveIndex {
    val index = scan(encoding, streamedZip = false)
    // A missing ZIP central directory can still leave a readable prefix of local records. Those records
    // lack the Unix attributes in the central directory (including symlinks), so recovery is list-only.
    if (hint == ArchiveFormat.Zip && index.problem == ArchiveProblem.Broken) {
      val recovered = scan(encoding, streamedZip = true)
      if (recovered.items.size > index.items.size) return recovered.copy(problem = ArchiveProblem.Broken)
    }
    return index
  }

  private suspend fun scan(encoding: ArchiveEncoding, streamedZip: Boolean): ArchiveIndex {
    val items = mutableListOf<ArchiveItem>()
    val zipMethods = linkedSetOf<String>()
    var result = ArchiveIndex(strings.formatName(hint), null, source.sizeBytes, emptyList(), ArchiveProtection.None, null,
      streamedZip = streamedZip)
    var hidden = 0
    try {
      read(encoding, streamedZip) { reader ->
        result = result.copy(compressedSize = reader.compressedSize)
        // R38 · revisione di E-129: il numero, i caratteri dei nomi, i pesi e (con l'estrazione dell'app) la guardia larga
        // dei dati letti per elencare un flusso, in un posto solo ([ArchiveListingGuard]).
        val guard = ArchiveListingGuard(listing, reader.compressedSize)
        for (ordinal in 0..listing.maxEntries) {
          currentCoroutineContext().ensureActive()
          val entry = reader.next() ?: break
          guard.entry(ordinal, entry.path, entry.kind, entry.bytes)
          if (hint == ArchiveFormat.Zip && entry.kind == ArchiveKind.File) reader.zipMethod?.let(zipMethods::add)
          result = result.copy(format = reader.format, compression = reader.compression,
            protection = when {
              reader.rar && (entry.encrypted || reader.encrypted) -> ArchiveProtection.Rar
              entry.encrypted || reader.encrypted -> ArchiveProtection.Entries
              else -> result.protection
            })
          val visible = entry.path != null
          var extractedSize = entry.bytes
          if (visible) items += entry.item(ordinal) else if (!entry.directoryRoot) hidden++
          if (result.protection == ArchiveProtection.Rar) break
          var stop = false
          if (reader.checkWhileListing && !entry.encrypted && entry.kind == ArchiveKind.File) {
            try {
              extractedSize = reader.copyData(guard.budget, entry.bytes, null, guard::streamed)
            } catch (_: ArchiveStreamStop) {
              // R38 · revisione (minore 4): l'elenco in flusso dell'app ha letto oltre 1.000:1. Un `.gz` di un file solo
              // resta intero, col peso sconosciuto; un TAR si ferma qui, letto in parte (e non si estrae).
              extractedSize = null
              stop = true
              if (!reader.raw) result = result.copy(problem = ArchiveProblem.Limit)
            }
          } else {
            // Solid 7z and seekable ZIP can skip known data without writing any of it.
            reader.skip()
            guard.skipped(entry.kind, entry.bytes)
          }
          if (visible && entry.bytes == null) items[items.lastIndex] = entry.item(ordinal, extractedSize)
          if (stop) break
        }
        result = result.copy(format = reader.format, compression = reader.compression)
      }
    } catch (e: ArchiveException) {
      val problem = e.problem()
      result = when {
        hint == ArchiveFormat.Rar && problem == ArchiveProblem.Locked -> result.copy(protection = ArchiveProtection.Rar)
        hint == ArchiveFormat.SevenZip && problem == ArchiveProblem.Locked -> result.copy(
          protection = if (items.isEmpty()) ArchiveProtection.SevenZipHeaders else ArchiveProtection.Entries,
          sevenZipFallback = true,
          // R38 · secondo ricontrollo: fermato dopo qualche voce, l'elenco è letto in parte e non si estrae.
          problem = if (items.isEmpty()) result.problem else ArchiveProblem.Limit,
        )
        else -> result.copy(problem = problem)
      }
    } catch (e: ArchiveReadFailure) {
      result = result.copy(problem = e.problem)
    }
    if (hint == ArchiveFormat.SevenZip && result.protection == ArchiveProtection.Entries) {
      result = result.copy(sevenZipFallback = true)
    }
    return result.copy(items = items, hiddenPaths = hidden,
      compression = zipMethods.takeIf { it.isNotEmpty() }?.joinToString(" / ") ?: result.compression)
  }

  override suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) = extract(items, encoding, password, limits, write)

  override suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    limits: FluidArchiveLimits,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) {
    if (items.isEmpty()) return
    var currentEncrypted = false
    try {
      read(encoding, false, password) { reader ->
        val budget = ArchiveBudget(reader.compressedSize, limits)
        val wanted = items.sortedBy { it.ordinal }.iterator()
        var item = wanted.next()
        for (ordinal in 0..items.maxOf { it.ordinal }) {
          currentCoroutineContext().ensureActive()
          currentEncrypted = false
          val entry = reader.next() ?: throw ArchiveProblem.Changed.error()
          currentEncrypted = entry.encrypted
          if (entry.kind == ArchiveKind.File && entry.bytes != null) budget.checkRead(entry.bytes)
          if (ordinal == item.ordinal) {
            if (entry.kind != ArchiveKind.File || entry.path != item.path || entry.bytes?.let { it != item.bytes } == true) {
              throw ArchiveProblem.Changed.error()
            }
            if (entry.encrypted && password == null) throw ArchiveProblem.Locked.error()
            write(item) { sink -> reader.copyData(budget, entry.bytes, sink) }
            if (!wanted.hasNext()) break
            item = wanted.next()
          } else if (reader.checkWhileListing && !entry.encrypted && entry.kind == ArchiveKind.File) {
            reader.copyData(budget, entry.bytes, null)
          } else {
            reader.skip()
            if (entry.kind == ArchiveKind.File && entry.bytes != null) budget.addEntry(entry.bytes)
          }
        }
      }
    } catch (e: ArchiveException) {
      val problem = e.problem()
      throw if (currentEncrypted && password != null && problem == ArchiveProblem.Locked) {
        ArchiveProblem.WrongPassword.error(e)
      } else problem.error(e)
    }
  }

  private suspend fun <T> read(
    encoding: ArchiveEncoding,
    streamedZip: Boolean,
    password: CharArray? = null,
    block: suspend (Reader) -> T,
  ): T = source.seekable().use { descriptor ->
    val archive = Archive.readNew()
    var entry = 0L
    try {
      val size = descriptor.statSize.takeIf { it >= 0 } ?: source.sizeBytes
      // F8.61 (E-43): il binario Android di libarchive non ha iconv né `nl_langinfo`, e senza un charset dichiarato il
      // «charset corrente» è vuoto. Ogni nome UTF-8 (ZIP col bit 11, TAR PAX, RAR 5) o UTF-16 (7z, RAR 4) con un
      // carattere fuori dall'ASCII diventava allora «?» con un avviso, e l'avviso usciva come eccezione: l'archivio
      // intero «danneggiato». Col charset UTF-8 libarchive converte da sé (UTF-16 → UTF-8, e NFD → NFC) e non avvisa.
      Archive.setCharset(archive, ArchiveCharset)
      setup(archive, streamedZip, password)
      Archive.readOpenFd(archive, descriptor.fd, ArchiveBufferSize.toLong())
      entry = ArchiveEntry.new2(archive)
      block(Reader(archive, entry, size, encoding, streamedZip))
    } finally {
      if (entry != 0L) runCatching { ArchiveEntry.free(entry) }
      runCatching { Archive.readFree(archive) }
    }
  }

  private fun setup(archive: Long, streamedZip: Boolean, password: CharArray?) {
    when (hint) {
      ArchiveFormat.Zip -> {
        if (streamedZip) Archive.readSupportFormatZipStreamable(archive) else Archive.readSupportFormatZipSeekable(archive)
        // Ask libarchive to preserve non-Unicode names as bytes. The JVM selects their ZIP charset.
        Archive.readSetFormatOption(archive, "zip".encodeToByteArray(), "compat-2x".encodeToByteArray(), "1".encodeToByteArray())
      }
      ArchiveFormat.SevenZip -> Archive.readSupportFormat7zip(archive)
      ArchiveFormat.Rar -> {
        Archive.readSupportFormatRar(archive)
        Archive.readSupportFormatRar5(archive)
      }
      ArchiveFormat.Tar, ArchiveFormat.Compressed -> {
        Archive.readSupportFilterGzip(archive)
        Archive.readSupportFilterBzip2(archive)
        Archive.readSupportFilterXz(archive)
        Archive.readSupportFilterZstd(archive)
        Archive.readSupportFormatTar(archive)
        Archive.readSupportFormatEmpty(archive)
        if (hint == ArchiveFormat.Compressed && !source.name.isTarName()) Archive.readSupportFormatRaw(archive)
      }
    }
    if (password != null) {
      val encoded = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(password))
      val bytes = ByteArray(encoded.remaining()).also { encoded.get(it) }
      try {
        Archive.readAddPassphrase(archive, bytes)
      } finally {
        bytes.fill(0)
        if (encoded.hasArray()) encoded.array().fill(0)
      }
    }
  }

  private inner class Reader(
    private val archive: Long,
    /** La voce dove libarchive scrive l'intestazione: nostra, così un avviso sul nome non la porta via con sé. */
    private val header: Long,
    val compressedSize: Long?,
    private val encoding: ArchiveEncoding,
    private val streamedZip: Boolean,
  ) {
    private val buffer = ByteBuffer.allocate(ArchiveBufferSize)
    private val formatCode: Int get() = Archive.format(archive) and Archive.FORMAT_BASE_MASK
    val rar get() = formatCode == Archive.FORMAT_RAR || formatCode == Archive.FORMAT_RAR_V5
    val encrypted get() = Archive.readHasEncryptedEntries(archive) > 0
    val zipMethod: String? get() = Archive.formatName(archive)?.toString(Charsets.UTF_8)
      ?.substringAfter('(', "")?.substringBeforeLast(')')?.takeIf { it.isNotBlank() }
    val checkWhileListing get() = streamedZip || formatCode == Archive.FORMAT_RAW || formatCode == Archive.FORMAT_TAR
    /** Un compresso di un file solo (`.gz`, `.xz` senza TAR). */
    val raw get() = formatCode == Archive.FORMAT_RAW
    val format: String get() = when (formatCode) {
      Archive.FORMAT_ZIP -> "ZIP"
      Archive.FORMAT_7ZIP -> "7z"
      Archive.FORMAT_RAR -> "RAR 4"
      Archive.FORMAT_RAR_V5 -> "RAR 5"
      Archive.FORMAT_TAR -> "TAR"
      Archive.FORMAT_RAW -> compression ?: strings.formatName(hint)
      else -> strings.formatName(hint)
    }
    val compression: String? get() = when (Archive.filterCode(archive, 0)) {
      Archive.FILTER_GZIP -> "gzip"
      Archive.FILTER_BZIP2 -> "bzip2"
      Archive.FILTER_XZ -> "xz"
      Archive.FILTER_ZSTD -> "Zstandard"
      else -> when (formatCode) {
        Archive.FORMAT_ZIP -> strings.compressionPerEntry
        Archive.FORMAT_7ZIP, Archive.FORMAT_RAR, Archive.FORMAT_RAR_V5 -> strings.compressionInFormat
        Archive.FORMAT_TAR -> strings.compressionNone
        else -> null
      }
    }

    fun next(): NativeEntry? {
      // Il JNI lancia un'eccezione anche per un avviso (ARCHIVE_WARN), e con `readNextHeader` la voce andava persa con
      // tutto l'elenco. Con `readNextHeader2` la voce è nostra: un nome che non si converte resta una voce, col
      // carattere sostitutivo al posto dei byte che non si leggono. Ogni altro errore resta un errore.
      val entry = try {
        Archive.readNextHeader2(archive, header)
      } catch (e: ArchiveException) {
        if (!archiveNameWarning(e.message)) throw e
        header
      }
      if (entry == 0L) return null
      val raw = formatCode == Archive.FORMAT_RAW
      if (raw && Archive.filterCode(archive, 0) == Archive.FILTER_NONE) throw ArchiveProblem.Broken.error()
      val kind = when {
        ArchiveEntry.hardlink(entry) != null || ArchiveEntry.symlink(entry) != null -> ArchiveKind.Link
        else -> when (ArchiveEntry.filetype(entry)) {
          ArchiveEntry.AE_IFREG -> ArchiveKind.File
          ArchiveEntry.AE_IFDIR -> ArchiveKind.Folder
          ArchiveEntry.AE_IFLNK -> ArchiveKind.Link
          else -> ArchiveKind.Special
        }
      }
      val name = if (raw) source.name.substringAfterLast('/').substringBeforeLast('.').ifBlank { strings.unnamedContent }
      else {
        val original = ArchiveEntry.pathname(entry)
        val utf8 = original?.toString(Charsets.UTF_8) ?: ArchiveEntry.pathnameUtf8(entry).orEmpty()
        // The Android binary does not have iconv. Decode legacy ZIP names with the platform's charset tables.
        if (original != null && formatCode == Archive.FORMAT_ZIP && '\ufffd' in utf8) {
          original.toString(Charset.forName(encoding.charsetName))
        } else utf8
      }
      return NativeEntry(archiveSafePath(name), kind, ArchiveEntry.size(entry).takeIf { ArchiveEntry.sizeIsSet(entry) && it >= 0 },
        ArchiveEntry.mtime(entry).takeIf { ArchiveEntry.mtimeIsSet(entry) }, ArchiveEntry.isEncrypted(entry),
        kind == ArchiveKind.Folder && name.trimEnd('/') in setOf("", "."))
    }

    fun skip() = Archive.readDataSkip(archive)

    suspend fun copyData(budget: ArchiveBudget, expected: Long?, output: OutputStream?, onRead: ((Long) -> Unit)? = null): Long {
      var count = 0L
      while (true) {
        currentCoroutineContext().ensureActive()
        buffer.clear()
        Archive.readData(archive, buffer)
        val length = buffer.position()
        if (length == 0) break
        count += length
        onRead?.invoke(length.toLong())
        budget.checkRead(count)
        if (expected != null && count > expected) throw ArchiveProblem.Broken.error()
        output?.write(buffer.array(), 0, length)
      }
      if (expected != null && expected != count) throw ArchiveProblem.Broken.error()
      budget.addEntry(count)
      return count
    }
  }
}

private data class NativeEntry(
  val path: String?,
  val kind: ArchiveKind,
  val bytes: Long?,
  val modified: Long?,
  val encrypted: Boolean,
  val directoryRoot: Boolean,
) {
  fun item(ordinal: Int, size: Long? = bytes) = ArchiveItem(ordinal, checkNotNull(path), kind, size, modified, encrypted)
}

private fun String.isTarName(): Boolean = lowercase(Locale.ROOT).let {
  it.endsWith(".tgz") || it.endsWith(".tbz") || it.endsWith(".tbz2") || it.endsWith(".txz") ||
    it.endsWith(".tzst") || ".tar." in it
}

/** Il charset che si dichiara a libarchive per i nomi: UTF-8, quello che il JVM legge ([ArchiveEntry.pathname]). */
private val ArchiveCharset = "UTF-8".encodeToByteArray()

private fun ArchiveException.problem(): ArchiveProblem = archiveProblem(code, message)

/**
 * F8.61 · Il motivo di un errore di libarchive. [code] è l'`errno` di `archive_errno`: un errore di lettura del file
 * (un permesso perso, un file sparito, un disco che non risponde) **non è un archivio rotto** e dà
 * [ArchiveProblem.Unreadable], come gli altri file che non si leggono. Le parole della password danno
 * [ArchiveProblem.Locked]; il resto (un formato che non torna, un file troncato) [ArchiveProblem.Broken].
 */
internal fun archiveProblem(code: Int, message: String?): ArchiveProblem {
  val reason = message.orEmpty().lowercase(Locale.ROOT)
  return when {
    "passphrase" in reason || "password" in reason || "encrypt" in reason || "crypto codec" in reason -> ArchiveProblem.Locked
    code in ReadErrnos -> ArchiveProblem.Unreadable
    else -> ArchiveProblem.Broken
  }
}

/**
 * Gli `errno` di Linux (quelli di Android) che dicono «il file non si legge»: EPERM, ENOENT, EIO, ENXIO, EBADF, EACCES,
 * ENOTCONN, ETIMEDOUT, ESTALE. Un archivio rotto ha `ARCHIVE_ERRNO_FILE_FORMAT` (EILSEQ, 84), `ARCHIVE_ERRNO_MISC` (-1)
 * o EINVAL; la memoria (ENOMEM) resta all'archivio, perché un'intestazione rotta può chiedere misure assurde.
 */
private val ReadErrnos = setOf(1, 2, 5, 6, 9, 13, 107, 110, 116)

/**
 * F8.61 · Vero per l'avviso di libarchive su un nome (o un collegamento) che non si converte: «Pathname cannot be
 * converted from UTF-8 to current locale», «Linkname can't be converted…». È un avviso, non un errore: l'intestazione è
 * stata letta e l'archivio va avanti.
 */
internal fun archiveNameWarning(message: String?): Boolean {
  val reason = message.orEmpty().lowercase(Locale.ROOT)
  return "cannot be converted" in reason || "can't be converted" in reason || "could not be converted" in reason
}
