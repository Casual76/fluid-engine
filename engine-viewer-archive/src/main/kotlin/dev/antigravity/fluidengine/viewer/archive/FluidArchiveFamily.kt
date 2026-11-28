package dev.antigravity.fluidengine.viewer.archive

import androidx.compose.runtime.Composable
import androidx.core.content.FileProvider
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoAction
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoRow
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoSection
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.viewer.FluidViewerDetail
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSignature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import java.io.OutputStream
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** A regular file that the archive can safely offer to the app's extraction destination. [path] is relative. */
data class FluidArchiveEntry(val path: String, val sizeBytes: Long?)

/** Results written so far by [FluidArchiveExtraction.writeFiles]. Totals exclude links and unsafe entries. */
data class FluidArchiveProgress(val completedFiles: Int, val totalFiles: Int, val writtenBytes: Long)

/**
 * The app chooses a destination and owns its I/O policy, collision handling and rollback. Use [writeFiles] once,
 * after choosing the destination, inside the extraction callback. Each output is closed after its file. An error
 * or cancellation can leave partial output in the app's destination. Empty folders are omitted.
 */
class FluidArchiveExtraction internal constructor(
  val files: List<FluidArchiveEntry>,
  private val copy: suspend (suspend (FluidArchiveEntry) -> OutputStream) -> Unit,
) {
  private val used = AtomicBoolean()
  private val active = AtomicBoolean(true)

  suspend fun writeFiles(openOutput: suspend (FluidArchiveEntry) -> OutputStream) {
    check(active.get() && used.compareAndSet(false, true)) { "Richiesta di estrazione già conclusa o utilizzata" }
    copy(openOutput)
  }

  internal fun finish() { active.set(false) }
}

/**
 * Optional archive viewer discovered automatically by [FluidViewerRegistry]. Install a configured instance with
 * `FluidViewerRegistry.install(FluidArchiveFamily(onExtractAll = …))` when the app offers «Estrai tutto».
 * The callback runs on the UI dispatcher, and [FluidArchiveExtraction.writeFiles] copies on the I/O dispatcher.
 *
 * @property strings the words of the archive pages (R4): Italian by default.
 */
class FluidArchiveFamily private constructor(
  private val onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)?,
  val strings: FluidArchiveStrings,
) : FluidViewerFamily {
  @JvmOverloads
  constructor(onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)? = null) : this(onExtractAll, FluidArchiveStrings())

  /** An app in another language passes its own [strings] (R4); [onExtractAll] as above. */
  constructor(strings: FluidArchiveStrings, onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)? = null) :
    this(onExtractAll, strings)

  override val id = "archive"

  override val types = listOf(
    type(ArchiveFormat.Zip, strings.zip, setOf("zip"), setOf("application/zip", "application/x-zip-compressed"),
      FluidViewerSignature.anyOf(bytes(0x50, 0x4b, 3, 4), bytes(0x50, 0x4b, 5, 6))),
    type(ArchiveFormat.SevenZip, strings.sevenZip, setOf("7z"), setOf("application/x-7z-compressed"),
      bytes(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c)),
    type(ArchiveFormat.Rar, strings.rar, setOf("rar"), setOf("application/vnd.rar", "application/x-rar-compressed"),
      FluidViewerSignature.anyOf(bytes(0x52, 0x61, 0x72, 0x21, 0x1a, 7, 0), bytes(0x52, 0x61, 0x72, 0x21, 0x1a, 7, 1, 0))),
    type(ArchiveFormat.Tar, strings.tar, setOf("tar"), setOf("application/x-tar"),
      FluidViewerSignature.ascii("ustar", offset = 257)),
    type(ArchiveFormat.Compressed, strings.compressedArchive,
      setOf("gz", "tgz", "bz2", "tbz", "tbz2", "xz", "txz", "zst", "tzst"),
      setOf("application/gzip", "application/x-gzip", "application/x-bzip2", "application/x-xz", "application/zstd"),
      FluidViewerSignature.anyOf(bytes(0x1f, 0x8b, 8), bytes(0x42, 0x5a, 0x68), bytes(0xfd, 0x37, 0x7a, 0x58, 0x5a, 0),
        bytes(0x28, 0xb5, 0x2f, 0xfd))),
  )

  override suspend fun open(request: FluidViewerRequest): FluidViewerOpened? = withContext(Dispatchers.IO) {
    val format = ArchiveFormat.valueOf(request.type.id)
    if (format == ArchiveFormat.Zip && request.source.name.hasDedicatedViewerWithoutModule()) return@withContext null
    val reader = NativeArchive(request.source, format, strings)
    val index = reader.index(ArchiveEncoding.Cp437)
    val session = ArchiveSession(request, format, reader, index, onExtractAll = onExtractAll, strings = strings)
    val content = archivePageContent(session)
    ArchivePages[content] = session
    FluidViewerOpened(content, session.details) {
      ArchivePages.remove(content)
      session.close()
    }
  }

  /** F6C.17 · L'icona d'archivio nello stile della pagina D, con l'estensione ([archiveThumbnail]). */
  override suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int) =
    if (ArchiveFormat.valueOf(request.type.id) == ArchiveFormat.Zip && request.source.name.hasDedicatedViewerWithoutModule()) null
    else dev.antigravity.fluidengine.viewer.FluidViewerRaster.thumbnail(request.context, sizePx) { archiveThumbnail(request, it) }

  private fun type(format: ArchiveFormat, label: String, extensions: Set<String>, mimeTypes: Set<String>,
    signature: FluidViewerSignature) = FluidViewerFamilyType(format.name, label, extensions, mimeTypes, signature,
    kind = FluidFileKind.Archive)

  private fun bytes(vararg numbers: Int) = FluidViewerSignature.bytes(*numbers)
}

internal fun archivePageContent(session: ArchiveSession): FluidViewerContent.Custom {
  val find = ArchiveFind(session)
  val strings = session.strings
  return FluidViewerContent.Custom(find = find, actions = {
    action("fluid.archive.options", FluidIcons.MoreHoriz, strings.more, placement = FluidToolbarPlacement.BottomBar) {
      buildList {
        add(FluidContextAction(strings.sortTitle) { session.pageMenu = ArchiveMenu.Sort })
        add(FluidContextAction(strings.filterTitle) { session.pageMenu = ArchiveMenu.Filter })
        if (session.format == ArchiveFormat.Zip) add(FluidContextAction(strings.encodingTitle, enabled = !session.busy) {
          session.pageMenu = ArchiveMenu.Encoding
        })
        session.request.share?.let { add(FluidContextAction(strings.share, onClick = it)) }
      }
    }
    if (session.canExport) button("fluid.archive.extract", FluidIcons.Download, strings.extractAll, session::requestExport,
      placement = FluidToolbarPlacement.BottomBar, enabled = !session.busy)
  }) { ArchivePage(session, this, find) }
}

private val ArchivePages = Collections.synchronizedMap(WeakHashMap<FluidViewerContent, ArchiveSession>())

/** Use in `FluidViewerInfoProvider` to show the archive facts, sections, and available actions. */
@Composable
fun FluidViewerDocument.fluidArchiveViewerInfo(): FluidViewerInfo? {
  val session = ArchivePages[content] ?: return null
  val details = session.details
  val strings = session.strings
  return FluidViewerInfo(
    file = file.info.copy(kind = FluidFileKind.Archive),
    subtitle = listOfNotNull(session.index.format, session.index.compressedSize?.let(::fluidFormatFileSize)).joinToString(" · "),
    facts = details.filter { it.section == null }.map { if (it.label == strings.entries) strings.entriesFact(it.value) else it.value },
    sections = details.filter { it.section != null }.groupBy { it.section.orEmpty() }.map { (title, rows) ->
      FluidViewerInfoSection(title, rows.map { FluidViewerInfoRow(it.label, it.value) })
    },
    actions = buildList {
      add(FluidViewerInfoAction(strings.openWith, session::requestOpenOriginal))
      session.request.share?.let { add(FluidViewerInfoAction(strings.share, it)) }
      if (session.canExport) add(FluidViewerInfoAction(strings.extractAll, session::requestExport))
    },
  )
}

/** A dedicated, non-exported FileProvider grants read access only to previews explicitly sent out of the viewer. */
class ArchivePreviewProvider : FileProvider()

internal fun ArchiveSession.archiveDetails(): List<FluidViewerDetail> {
  val info = index
  val protection = when (info.protection) {
    ArchiveProtection.None -> strings.noEncryption
    ArchiveProtection.Entries -> if (unlocked) strings.passwordEntered else strings.encryptedEntries
    ArchiveProtection.SevenZipHeaders -> strings.encryptedHeaders
    ArchiveProtection.Rar -> strings.protectedRar
  }
  val integrity = info.problem?.let { strings.problem(it) } ?: when {
    info.protection == ArchiveProtection.Rar || info.protection == ArchiveProtection.SevenZipHeaders -> strings.toVerify
    else -> strings.readableIndex
  }
  return buildList {
    add(FluidViewerDetail(strings.entries, info.items.size.toString()))
    info.compression?.let { add(FluidViewerDetail(strings.compression, it)) }
    add(FluidViewerDetail(strings.integrity, integrity))
    val content = strings.contentSection
    add(FluidViewerDetail(strings.folders, info.tree.folderCount.toString(), content))
    add(FluidViewerDetail(strings.files, info.files.size.toString(), content))
    add(FluidViewerDetail(strings.expandedSize, info.expandedSize?.let(::fluidFormatFileSize) ?: strings.unknownSize, content))
    info.files.maxByOrNull { it.bytes ?: 0 }?.let { add(FluidViewerDetail(strings.largestFile, it.name, content)) }
    val security = strings.securitySection
    add(FluidViewerDetail(strings.encryption, protection, security))
    add(FluidViewerDetail(strings.ignoredPaths, info.hiddenPaths.toString(), security))
    add(FluidViewerDetail(strings.links, info.items.count { it.kind == ArchiveKind.Link }.toString(), security))
    val archive = strings.archiveSection
    add(FluidViewerDetail(strings.format, info.format, archive))
    add(FluidViewerDetail(strings.compressedSize, info.compressedSize?.let(::fluidFormatFileSize) ?: strings.unknownSize, archive))
    if (format == ArchiveFormat.Zip) add(FluidViewerDetail(strings.namesWithoutUnicode, encoding.label, archive))
    val reading = strings.readingSection
    add(FluidViewerDetail(strings.decoder, "libarchive-android 1.1.7 · ${Archive.versionString().toString(Charsets.UTF_8)}", reading))
    if (info.sevenZipFallback && SevenZipAes.available) {
      add(FluidViewerDetail(strings.encryptedSevenZip, "Apache Commons Compress · XZ", reading))
    }
  }
}

private fun String.hasDedicatedViewerWithoutModule(): Boolean {
  val family = when (substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "docx", "docm", "xlsx", "xlsm", "pptx", "pptm", "odt", "ods", "odp", "pages", "numbers", "key" -> "office"
    "epub" -> "data"
    else -> return false
  }
  return FluidViewerRegistry.families.none { it.id == family }
}
