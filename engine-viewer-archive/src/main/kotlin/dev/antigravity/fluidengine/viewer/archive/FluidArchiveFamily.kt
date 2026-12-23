package dev.antigravity.fluidengine.viewer.archive

import androidx.compose.runtime.Composable
import androidx.core.content.FileProvider
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.icons.Close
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
import dev.antigravity.fluidengine.viewer.FluidViewerFile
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

/**
 * A regular file that the archive can safely offer to the app's extraction destination. [path] is relative.
 * F8.33: [modifiedAtMillis] the entry's date, if the archive has one; [encrypted] the entry needs the password.
 */
data class FluidArchiveEntry(
  val path: String,
  val sizeBytes: Long?,
  val modifiedAtMillis: Long? = null,
  val encrypted: Boolean = false,
)

/**
 * Results written so far by [FluidArchiveExtraction.writeFiles]. Totals exclude links and unsafe entries.
 * F8.33: [current] the entry just finished (written or skipped), where an app records what is left for a resume.
 */
data class FluidArchiveProgress(
  val completedFiles: Int,
  val totalFiles: Int,
  val writtenBytes: Long,
  val current: FluidArchiveEntry? = null,
)

/**
 * The app chooses a destination and owns its I/O policy, collision handling and rollback. Use [writeFiles] (or, F8.33,
 * [writeTo]) once, after choosing the destination, inside the extraction callback. Each output is closed after its file.
 * Every check that can run first runs before the first output (a protected RAR, the password, the limits, unsafe paths);
 * an entry that stops halfway is reported to the target ([FluidArchiveTarget.abandoned]), and with [writeFiles] the app
 * removes it. Empty folders are omitted.
 *
 * F8.33: [whole] is true for «Estrai tutto» and false for the entries chosen in the page; [fingerprint] identifies the
 * file, so the app can save it with the work and reopen the same archive after a resume ([FluidArchive.open] with
 * `expected`). The request itself is valid only inside the callback.
 *
 * R38 · E-129: the viewer's [FluidArchiveLimits] (size, ratio, count) no longer stop the request before the callback: an
 * app that extracts with its own engine decides them. Unsafe paths, links, special files, duplicate names and a missing
 * password still stop it. [writeTo] is the engine's own writer and still applies the family's limits.
 *
 * R38 · E-130: [password] gives the password typed in the page; E-131: [file] says which file the request is about;
 * E-133: [accepted] tells the page that the app took the request over without [writeTo].
 */
class FluidArchiveExtraction internal constructor(
  val files: List<FluidArchiveEntry>,
  val whole: Boolean,
  val fingerprint: FluidArchiveFingerprint?,
  /**
   * R38 · E-131 · The file of the viewer page that made the request, as the app opened it (`FluidViewerFile.open`, or the
   * one the registry made from a source). With two windows in the foreground, it tells the app which one the request is
   * for. Null only if the page was opened without a document (never from the registry).
   */
  val file: FluidViewerFile? = null,
  /** E-130 · The engine's copy of the page's password for this request, zeroed in [finish]. */
  private val secret: CharArray? = null,
  /**
   * R38 · revisione (minore 6) · True if the request fits the family's `limits` (declared sizes, ratio, count), so
   * [writeTo] will not stop before its first output. An app that writes with [writeTo] checks it before asking for a
   * destination; an app with its own engine ignores it. An entry without a declared size (or one that lies) can still stop
   * [writeTo] halfway.
   */
  val fitsWriteTo: Boolean = true,
  private val copy: suspend (FluidArchiveTarget) -> FluidArchiveResult,
) {
  private val used = AtomicBoolean()
  private val taken = AtomicBoolean()
  private val active = AtomicBoolean(true)
  private val lock = Any()

  /**
   * R38 · E-130 · The password typed in the page for this archive (the page asks for it before calling the app), or
   * null if the archive needs none. Each call returns a **new copy**: the app owns it and zeroes it (`fill('\u0000')`)
   * when done, and should copy it into its own job if it extracts later. The engine zeroes its own copy when the
   * callback returns; after that this returns null. Never logged and never in [toString].
   */
  fun password(): CharArray? = synchronized(lock) { if (active.get()) secret?.copyOf() else null }

  /**
   * R38 · E-133 · The app took the request over (its own extraction, its own sheet) without [writeTo]: when the callback
   * returns, the page ends the selection as after [writeTo]. Idempotent; [writeTo] still runs at most once, before or
   * after. True if the request is taken over (by this call, an earlier one or [writeTo]); false, with no effect, once the
   * request has ended (the callback returned or was cancelled).
   */
  fun accepted(): Boolean = synchronized(lock) {
    if (active.get()) taken.set(true)
    active.get()
  }

  suspend fun writeFiles(openOutput: suspend (FluidArchiveEntry) -> OutputStream) {
    writeTo(FluidArchiveTarget.streams(openOutput))
  }

  /** F8.33 · Writes [files] to [target] (for instance [FluidArchiveTarget.directory]) and says how it went. */
  suspend fun writeTo(target: FluidArchiveTarget): FluidArchiveResult {
    // R38 · secondo ricontrollo: «viva e non usata» sotto lo stesso lucchetto di accepted() e di finish().
    synchronized(lock) {
      check(active.get() && used.compareAndSet(false, true)) { "Richiesta di estrazione già conclusa o utilizzata" }
    }
    return copy(target)
  }

  /** L'app ha davvero scritto (non ha annullato la scelta della destinazione), o ha preso la richiesta (E-133). */
  internal val started: Boolean get() = used.get() || taken.get()

  /**
   * La richiesta è finita: niente più scritture né password, e la copia della password è azzerata (E-130). Dice, sotto lo
   * stesso lucchetto di [accepted], se l'app ha preso la richiesta ([started]): un `accepted()` che ha risposto vero
   * conta sempre, uno arrivato dopo non conta.
   */
  internal fun finish(): Boolean = synchronized(lock) {
    active.set(false)
    secret?.fill('\u0000')
    started
  }

  /** Mai la password (E-130): solo se c'è. */
  override fun toString(): String = "FluidArchiveExtraction(files=${files.size}, whole=$whole, file=${file?.name}, " +
    "password=${if (secret != null) "<nascosta>" else "nessuna"}, fitsWriteTo=$fitsWriteTo)"
}

/**
 * Optional archive viewer discovered automatically by [FluidViewerRegistry]. Install a configured instance with
 * `FluidViewerRegistry.install(FluidArchiveFamily(onExtractAll = …))` when the app offers «Estrai tutto».
 * The callback runs on the UI dispatcher, and [FluidArchiveExtraction.writeFiles] copies on the I/O dispatcher.
 *
 * F8.33: with `onExtract` the page also lets the person choose entries («Seleziona», then «Estrai 3 voci»): the same
 * callback receives the chosen entries ([FluidArchiveExtraction.whole] false) and, without `onExtractAll`, «Estrai tutto»
 * too. The selection and the open folder survive a recreated page; if the file changed meanwhile (its
 * [FluidArchiveFingerprint]), the page drops them and says so. `limits` are the safety limits ([FluidArchiveLimits]).
 *
 * R38 · E-129: with `onExtract` or `onExtractAll` the page lists the whole archive without the size, ratio and count
 * limits (up to 200,000 entries and 16 million characters of names, the memory ceiling of the list) and hands it to the
 * app; `limits` then apply to the preview of an entry and to [FluidArchiveExtraction.writeTo]. A list read only in part
 * (over the ceiling, or stopped by the decoder) is never extracted, neither whole nor by chosen entries: duplicate names
 * after the cut could not be seen. Without the callbacks, nothing changes.
 *
 * @property strings the words of the archive pages (R4). Without strings from the app they follow the phone's language
 *   (F8.53): Italian on an Italian phone, English on every other one, read again when a file opens.
 */
class FluidArchiveFamily private constructor(
  private val onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)?,
  /** The app's words, or null: then the words of the language ([FluidArchiveStrings.of]). */
  private val given: FluidArchiveStrings?,
  private val onExtract: (suspend (FluidArchiveExtraction) -> Unit)?,
  private val limits: FluidArchiveLimits,
  @Suppress("UNUSED_PARAMETER") marker: Unit,
) : FluidViewerFamily {
  @JvmOverloads
  constructor(onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)? = null) :
    this(onExtractAll, null, null, FluidArchiveLimits(), Unit)

  /** The words in use: the app's, or those of the process language ([FluidLanguage.current]). */
  val strings: FluidArchiveStrings get() = given ?: FluidArchiveStrings.of(FluidLanguage.current)

  /** The words for a file being opened: the app's, or those of the language of [context]. */
  private fun stringsFor(context: android.content.Context): FluidArchiveStrings =
    given ?: FluidArchiveStrings.of(FluidLanguage.of(context))

  /**
   * An app in another language passes its own [strings] (R4); [onExtractAll] as above. F8.33: [onExtract] for the chosen
   * entries (and «Estrai tutto» when [onExtractAll] is null), [limits] for the safety limits.
   */
  constructor(
    strings: FluidArchiveStrings,
    onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)? = null,
    onExtract: (suspend (FluidArchiveExtraction) -> Unit)? = null,
    limits: FluidArchiveLimits = FluidArchiveLimits(),
  ) : this(onExtractAll, strings, onExtract, limits, Unit)

  override val id = "archive"

  /** F8.53 · The type names follow the words in use each time the registry asks (a language change needs no restart). */
  override val types: List<FluidViewerFamilyType>
    get() {
      val words = strings
      typesCache?.let { (cached, list) -> if (cached === words) return list }
      return archiveTypes(words).also { typesCache = words to it }
    }

  @Volatile
  private var typesCache: Pair<FluidArchiveStrings, List<FluidViewerFamilyType>>? = null

  private fun archiveTypes(strings: FluidArchiveStrings): List<FluidViewerFamilyType> = listOf(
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

  override suspend fun open(request: FluidViewerRequest): FluidViewerOpened? {
    val format = ArchiveFormat.valueOf(request.type.id)
    if (format == ArchiveFormat.Zip && request.source.name.hasDedicatedViewerWithoutModule()) return null
    val strings = stringsFor(request.context)
    return openSession(request, format) { listing -> NativeArchive(request.source, format, strings, limits, listing) }
  }

  /**
   * L'apertura della pagina con un decodificatore dato ([decoder] riceve i limiti dell'elenco): quello nativo nell'app,
   * uno sul JVM nelle prove. [readRowFile] solo per le prove (le miniature delle righe senza libarchive).
   */
  internal suspend fun openSession(
    request: FluidViewerRequest,
    format: ArchiveFormat,
    readRowFile: (suspend (ArchiveItem, java.io.File) -> Unit)? = null,
    decoder: (listing: FluidArchiveLimits) -> ArchiveDecoder,
  ): FluidViewerOpened = withContext(Dispatchers.IO) {
    val strings = stringsFor(request.context)
    val listing = ArchiveGuard.listing(limits, appManaged = onExtractAll != null || onExtract != null)
    val reader = decoder(listing)
    val index = SevenZipAes.inspect(request.source, ArchiveGuard.sanitize(reader.index(ArchiveEncoding.Cp437), listing))
    val fingerprint = archiveFingerprint(request.source, index, revision = null)
    val session = ArchiveSession(request, format, reader, index, readRowFile = readRowFile, onExtractAll = onExtractAll,
      strings = strings, onExtract = onExtract, fingerprint = fingerprint, limits = limits, listing = listing)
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
        if (session.canSelect && !session.selecting) add(FluidContextAction(strings.select, enabled = !session.busy) {
          session.startSelection()
        })
        if (session.selecting) {
          val all = session.allSelected
          add(FluidContextAction(if (all) strings.deselectAll else strings.selectAll) {
            if (all) session.clearSelection() else session.selectAll()
          })
        }
        add(FluidContextAction(strings.sortTitle) { session.pageMenu = ArchiveMenu.Sort })
        add(FluidContextAction(strings.filterTitle) { session.pageMenu = ArchiveMenu.Filter })
        if (session.format == ArchiveFormat.Zip) add(FluidContextAction(strings.encodingTitle, enabled = !session.busy) {
          session.pageMenu = ArchiveMenu.Encoding
        })
        session.request.share?.let { add(FluidContextAction(strings.share, onClick = it)) }
      }
    }
    if (session.selecting) {
      button("fluid.archive.done", FluidIcons.Close, strings.done, session::endSelection,
        placement = FluidToolbarPlacement.BottomBar)
      val count = session.selectedCount
      button("fluid.archive.extract-selected", FluidIcons.Download, strings.extractSelected(count),
        session::requestExtractSelected, placement = FluidToolbarPlacement.BottomBar, enabled = !session.busy && count > 0)
    } else if (session.canExport) button("fluid.archive.extract", FluidIcons.Download, strings.extractAll, session::requestExport,
      placement = FluidToolbarPlacement.BottomBar, enabled = !session.busy)
  }) { ArchivePage(session, this, find) }
}

private val ArchivePages = Collections.synchronizedMap(WeakHashMap<FluidViewerContent, ArchiveSession>())

/** La sessione della pagina di [content], se è una pagina d'archivio aperta (per le prove). */
internal fun archiveSessionOf(content: FluidViewerContent): ArchiveSession? = ArchivePages[content]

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
      if (session.canOpenOriginal) add(FluidViewerInfoAction(strings.openWith, session::requestOpenOriginal))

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
    add(FluidViewerDetail(strings.decoder, archiveDecoderVersion(), reading))
    if (info.sevenZipFallback && SevenZipAes.available) {
      add(FluidViewerDetail(strings.encryptedSevenZip, "Apache Commons Compress · XZ", reading))
    }
  }
}

/**
 * La riga «Decodificatore» del pannello: la versione di libarchive. R38: senza la libreria nativa (le prove sul JVM, che
 * aprono la pagina vera con un decodificatore loro) resta il nome del pacchetto.
 */
private fun archiveDecoderVersion(): String = try {
  "libarchive-android 1.1.7 · ${Archive.versionString().toString(Charsets.UTF_8)}"
} catch (_: LinkageError) {
  "libarchive-android 1.1.7"
}

private fun String.hasDedicatedViewerWithoutModule(): Boolean {
  val family = when (substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "docx", "docm", "xlsx", "xlsm", "pptx", "pptm", "odt", "ods", "odp", "pages", "numbers", "key" -> "office"
    "epub" -> "data"
    else -> return false
  }
  return FluidViewerRegistry.families.none { it.id == family }
}
