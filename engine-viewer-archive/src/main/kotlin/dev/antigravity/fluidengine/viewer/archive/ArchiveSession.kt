package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerRaster
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.FluidThumbnailLook
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.UUID

internal sealed interface ArchiveAction {
  data object UnlockHeaders : ArchiveAction
  data object Export : ArchiveAction
  data class Open(val item: ArchiveItem) : ArchiveAction
}

internal class ArchiveSession(
  val request: FluidViewerRequest,
  val format: ArchiveFormat,
  private val reader: NativeArchive,
  initialIndex: ArchiveIndex,
  private val readRowFile: (suspend (ArchiveItem, File) -> Unit)? = null,
  private val onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)?,
  val strings: FluidArchiveStrings = FluidArchiveStrings(),
  /**
   * R5 · Solo per le prove (sul JVM libarchive non c'è): legge una voce non protetta nel file d'anteprima al posto del
   * lettore nativo, come [readRowFile] per le miniature. Null nell'app.
   */
  private val readEntryFile: (suspend (ArchiveItem, File) -> Unit)? = null,
) {
  var index by mutableStateOf(initialIndex)
    private set
  var pageMenu by mutableStateOf<ArchiveMenu?>(null)
  var encoding by mutableStateOf(ArchiveEncoding.Cp437)
    private set
  var preview by mutableStateOf<FluidViewerDocument?>(null)
    private set
  /** R5 · La voce di [preview]: la pagina la salva e la riapre quando Android rifà l'attività. */
  var previewItem by mutableStateOf<ArchiveItem?>(null)
    private set
  /** R5 · Il file di [preview] per il foglio di condivisione del visore, col nome della voce. */
  var previewShare by mutableStateOf<FluidShareItem?>(null)
    private set
  private var previewFolder: File? = null
  var progress by mutableStateOf<FluidArchiveProgress?>(null)
    private set
  var busy by mutableStateOf(false)
    private set
  var pending by mutableStateOf<ArchiveAction?>(null)
    private set
  var problem by mutableStateOf<ArchiveProblem?>(null)
    private set
  private val operations = Mutex()
  private val resources = FluidGlassResources.get(request.context)
  val uiVisible get() = resources.uiVisible
  private class Row(val value: ArchiveRowPreview, val credit: FluidPageRead)
  private val rowLock = Any()
  private val rowPreviews = object : android.util.LruCache<ArchiveRowKey, Row>(64) {
    override fun entryRemoved(evicted: Boolean, key: ArchiveRowKey, oldValue: Row, newValue: Row?) = oldValue.credit.close()
  }
  private val pressure = FluidViewerRaster.observeCachePressure(request.context) {
    synchronized(rowLock) { rowPreviews.evictAll() }
  }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var password: CharArray? = null
  private var sharedArchive: File? = null
  @Volatile private var closed = false

  val details get() = archiveDetails()
  var unlocked by mutableStateOf(false)
    private set
  val canExport: Boolean get() = onExtractAll != null && canRead && index.tree.extractable.isNotEmpty() && index.problem == null
  val canUnlockHeaders: Boolean get() = index.protection == ArchiveProtection.SevenZipHeaders && SevenZipAes.available
  private val canRead: Boolean get() = !index.streamedZip && index.protection != ArchiveProtection.Rar &&
    (!index.sevenZipFallback || SevenZipAes.available)

  fun canOpen(item: ArchiveItem): Boolean = canRead && item.kind == ArchiveKind.File && (item.bytes ?: 0) <= ArchiveEntryLimit

  suspend fun rowPreview(item: ArchiveItem, sizePx: Int, look: FluidThumbnailLook, readerCredit: FluidPageRead): ArchiveRowPreview? {
    val indexSnapshot = index
    val kind = FluidFileKind.from(null, item.name)
    if (!canRead || busy || closed || !canPreviewArchiveRow(indexSnapshot, item, kind)) return null
    val key = ArchiveRowKey(item.ordinal, sizePx, look)
    val generation = resources.trimGeneration
    synchronized(rowLock) {
      rowPreviews.get(key)?.let { it.credit.retainInto(readerCredit); return it.value }
    }
    val credit = FluidPageRead()
    var cached = false
    try {
      val result = withTimeoutOrNull(2_500) {
        withContext(Dispatchers.IO + credit) {
          var temporary: File? = null
          try {
            val staged = createPreviewFile("thumbnail-").also { temporary = it }
            operations.withLock {
              if (index !== indexSnapshot || busy || closed) return@withContext null
              if (readRowFile != null) readRowFile.invoke(item, staged)
              else reader.extract(listOf(item), encoding, null) { _, write ->
                staged.outputStream().use { write(ArchiveRowSink(it)) }
              }
            }
            readArchiveRowPreview(request.context, staged, item, kind, sizePx, look, request.options)
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Exception) {
            null
          } finally {
            temporary?.delete()
          }
        }
      }
      return synchronized(rowLock) {
        if (result == null || closed || index !== indexSnapshot || generation != resources.trimGeneration || !uiVisible.value) null
        else {
          credit.retainInto(readerCredit)
          rowPreviews.put(key, Row(result, credit))
          cached = true
          result
        }
      }
    } finally { if (!cached) credit.close() }
  }

  fun changeEncoding(value: ArchiveEncoding) {
    if (encoding == value) return
    run {
      val updated = withContext(Dispatchers.IO) { operations.withLock { reader.index(value) } }
      encoding = value
      index = updated
      rowPreviews.evictAll()
      replacePassword(null)
    }
  }

  fun requestOpen(item: ArchiveItem) {
    if (!canOpen(item)) return
    requestAction(ArchiveAction.Open(item), item.encrypted || index.sevenZipFallback)
  }

  fun requestExport() {
    if (!canExport) return
    requestAction(ArchiveAction.Export, index.tree.extractable.any { it.encrypted } || index.sevenZipFallback)
  }

  fun requestUnlock() { if (!busy && canUnlockHeaders) pending = ArchiveAction.UnlockHeaders }

  fun requestOpenOriginal() {
    request.openWith?.let { open -> open(); return }
    run {
      val file = sharedArchive ?: stageOriginal()
      sharedArchive = file
      openPreviewWith(file, request.source.name, request.source.mimeType ?: archiveMime())
    }
  }

  private fun requestAction(action: ArchiveAction, protected: Boolean) {
    if (busy || pending != null) return
    if (protected && !unlocked) pending = action
    else run {
      try {
        perform(action, password)
      } catch (failure: ArchiveReadFailure) {
        if (protected && failure.problem == ArchiveProblem.WrongPassword) {
          replacePassword(null)
          pending = action
        }
        throw failure
      }
    }
  }

  fun dismissPassword() { pending = null; problem = null }

  fun submitPassword(value: CharArray) {
    val action = pending
    if (action == null || busy || closed) {
      value.fill('\u0000')
      return
    }
    pending = null
    run {
      try {
        perform(action, value)
        replacePassword(value.copyOf())
      } catch (failure: ArchiveReadFailure) {
        if (failure.problem == ArchiveProblem.WrongPassword || failure.problem == ArchiveProblem.Locked) pending = action
        throw failure
      } finally {
        value.fill('\u0000')
      }
    }
  }

  private suspend fun perform(action: ArchiveAction, key: CharArray?) {
    when (action) {
      ArchiveAction.UnlockHeaders -> {
        val unlockedIndex = withContext(Dispatchers.IO) {
          operations.withLock { SevenZipAes.unlock(request.source, index, checkNotNull(key)) }
        }
        index = unlockedIndex
        rowPreviews.evictAll()
      }
      ArchiveAction.Export -> export(key)
      is ArchiveAction.Open -> open(action.item, key)
    }
  }

  private suspend fun open(item: ArchiveItem, key: CharArray?) {
    var staged: File? = null
    var opened: FluidViewerDocument? = null
    try {
      withContext(Dispatchers.IO) {
        // R5 (`review/R5/w2/sol.md` W2-S2): la copia d'anteprima porta il nome della voce, in una cartella sua. È lei che
        // parte con «Condividi» (il foglio di condivisione la copia nella sua cartella quando si apre): prima si chiamava
        // «entry-123.preview», e chi la riceveva non sapeva che file fosse.
        val output = createNamedPreviewFile(item.name)
        staged = output
        val readEntry = readEntryFile
        if (readEntry != null && key == null) readEntry(item, output)
        else copy(listOf(item), key) { _, write -> output.outputStream().use { write(it) } }
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        val source = FluidViewerSource.of(output, name = item.name, mimeType = mime, deleteOnClose = true)
        opened = FluidViewerRegistry.open(request.context, source, request.options,
          openWith = { openPreviewWith(output, item.name, mime) }, media = request.media)
      }
      if (!closed) {
        dismissPreview()
        val output = checkNotNull(staged)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        preview = opened
        previewItem = item
        previewShare = FluidShareItem.file(android.net.Uri.fromFile(output), item.name, mime ?: "application/octet-stream",
          sizeBytes = output.length().takeIf { it > 0 })
        previewFolder = output.parentFile
        opened = null
        staged = null
      }
    } finally {
      opened?.close()
      staged?.let { file -> file.delete(); file.parentFile?.delete() }
    }
  }

  private suspend fun stageOriginal(): File {
    val limit = request.options.sourceMaxCopyBytes.coerceIn(0, ArchiveTotalLimit)
    var temp: File? = null
    try {
      val file = withContext(Dispatchers.IO) {
        if ((request.source.sizeBytes ?: 0) > limit) throw ArchiveProblem.Limit.error()
        val staged = createPreviewFile("archive-").also { temp = it }
        request.source.open().use { input ->
          staged.outputStream().use { output ->
            val buffer = ByteArray(ArchiveBufferSize)
            var size = 0L
            while (true) {
              currentCoroutineContext().ensureActive()
              val count = input.read(buffer)
              if (count < 0) break
              size += count
              if (size > limit) throw ArchiveProblem.Limit.error()
              output.write(buffer, 0, count)
            }
          }
        }
        staged
      }
      temp = null
      return file
    } finally { temp?.delete() }
  }

  private fun createPreviewFile(prefix: String): File {
    val directory = File(request.context.cacheDir, "fluid-archive-preview")
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw ArchiveProblem.Unreadable.error()
    return File.createTempFile(prefix, ".preview", directory)
  }

  /** R5 · Il file d'anteprima di una voce, col suo nome, in una cartella sua sotto quella delle anteprime. */
  private fun createNamedPreviewFile(name: String): File {
    val directory = File(request.context.cacheDir, "fluid-archive-preview/voce-" + UUID.randomUUID().toString().take(12))
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw ArchiveProblem.Unreadable.error()
    return File(directory, archivePreviewFileName(name))
  }

  private fun archiveMime(): String = when (format) {
    ArchiveFormat.Zip -> "application/zip"
    ArchiveFormat.SevenZip -> "application/x-7z-compressed"
    ArchiveFormat.Rar -> "application/vnd.rar"
    ArchiveFormat.Tar -> "application/x-tar"
    ArchiveFormat.Compressed -> "application/octet-stream"
  }

  private fun openPreviewWith(file: File, name: String, mime: String?) {
    val context = request.context
    try {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fluidviewer.archive", file, name)
      val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime ?: "application/octet-stream")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      context.startActivity(Intent.createChooser(intent, strings.openWith).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
      problem = ArchiveProblem.NoApp
    } catch (_: SecurityException) {
      problem = ArchiveProblem.Unreadable
    }
  }

  private suspend fun export(key: CharArray?) {
    val callback = onExtractAll ?: return
    val items = index.tree.extractable
    val files = items.map { FluidArchiveEntry(it.path, it.bytes) }
    // Check a password on a bounded entry before calling the app. Wrong credentials never open an output.
    val sample = items.firstOrNull { it.encrypted && (it.bytes ?: 0L) > 0L }
    if (key != null && sample != null && !unlocked) {
      withContext(Dispatchers.IO) { copy(listOf(sample), key) { _, write -> write(DiscardOutput) } }
    }
    val transfer = FluidArchiveExtraction(files) { output ->
      var completed = 0
      var bytes = 0L
      progress = FluidArchiveProgress(0, files.size, 0)
      withContext(Dispatchers.IO) {
        copy(items, key) { item, write ->
          val sink = output(FluidArchiveEntry(item.path, item.bytes))
          sink.use { write(it) }
          bytes += item.bytes ?: 0
          completed++
          withContext(Dispatchers.Main.immediate) { progress = FluidArchiveProgress(completed, files.size, bytes) }
        }
      }
    }
    try {
      callback(transfer)
    } finally {
      transfer.finish()
      progress = null
    }
  }

  private suspend fun copy(
    items: List<ArchiveItem>,
    key: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) = operations.withLock {
    currentCoroutineContext().ensureActive()
    if (closed) throw ArchiveProblem.Unreadable.error()
    if (index.sevenZipFallback) {
      SevenZipAes.extract(request.source, items, key ?: throw ArchiveProblem.Locked.error(), write)
    } else reader.extract(items, encoding, key, write)
  }

  private fun run(block: suspend () -> Unit) {
    if (busy || closed) return
    busy = true
    problem = null
    scope.launch {
      try {
        block()
      } catch (failure: ArchiveReadFailure) {
        problem = failure.problem
        if (pending == null && failure.problem == ArchiveProblem.WrongPassword) replacePassword(null)
      } catch (_: IOException) {
        problem = ArchiveProblem.Unreadable
      } catch (_: SecurityException) {
        problem = ArchiveProblem.Unreadable
      } finally {
        busy = false
      }
    }
  }

  private fun replacePassword(value: CharArray?) {
    password?.fill('\u0000')
    password = value
    unlocked = value != null
  }

  fun dismissPreview() {
    preview?.close()
    preview = null
    previewItem = null
    previewShare = null
    previewFolder?.deleteRecursively()
    previewFolder = null
  }

  fun close() {
    closed = true
    pressure.close()
    scope.cancel()
    rowPreviews.evictAll()
    dismissPreview()
    sharedArchive?.delete()
    sharedArchive = null
    replacePassword(null)
  }
}

/**
 * R5 · Il nome del file d'anteprima di una voce: il suo, con «_» al posto dei soli caratteri che un file non ammette (come la
 * cartella delle uscite di `FluidShareFiles`). È il nome che vede chi riceve il file. Pura.
 */
internal fun archivePreviewFileName(name: String): String {
  val cleaned = name.trim().map { c -> if (c in ArchiveForbiddenNameChars || c.code < 32) '_' else c }.joinToString("")
    .trim('.', ' ')
  val bounded = if (cleaned.length <= 120) cleaned else {
    val dot = cleaned.lastIndexOf('.')
    if (dot > 0 && cleaned.length - dot <= 10) cleaned.take(120 - (cleaned.length - dot)) + cleaned.substring(dot) else cleaned.take(120)
  }
  return bounded.ifEmpty { "voce" }
}

private const val ArchiveForbiddenNameChars = "\\/:*?\"<>|"

private object DiscardOutput : OutputStream() {
  override fun write(b: Int) = Unit
  override fun write(b: ByteArray, off: Int, len: Int) = Unit
}
