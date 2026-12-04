package dev.antigravity.fluidengine.viewer.office

import androidx.compose.ui.graphics.ImageBitmap
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.*
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.*

/**
 * Optional offline Office readers. ServiceLoader discovers this class when the application includes
 * the module.
 */
class FluidOfficeFamily : FluidViewerFamily {
  companion object {
    /**
     * F8.90 (E-63 di Pampa Archive) · **Il documento Office più grande che il visore apre**: 128.000.000 byte (128 MB).
     *
     * Lo stesso tetto vale due volte:
     * - **per il file**: il visore ne fa una copia privata, e un file più grande non si apre
     *   (`FluidViewerFailure.TooLarge`), nemmeno per la miniatura. `FluidViewerOptions.sourceMaxCopyBytes` può solo
     *   abbassarlo: vale il minore dei due;
     * - **per il contenuto scompattato**: le parti lette dallo zip (docx, xlsx, pptx, odt…), sommate.
     *
     * Un file entro il tetto può comunque dire `TooLarge` per gli altri limiti del modulo (una parte oltre 32 MB, un RTF
     * oltre 8 MB, troppe celle o pagine). Un'app che deve decidere **prima** di aprire (o di scaricare dal NAS) usa questa
     * costante invece di una copia del numero. Non è un'opzione: è il limite di memoria dei lettori.
     *
     * ```
     * val apribile = (file.sizeBytes ?: 0) <= FluidOfficeFamily.MaxDocumentBytes
     * ```
     */
    const val MaxDocumentBytes: Long = 128_000_000L
  }

  override val id = "office"
  // F8.52: letti ogni volta, così i nomi seguono le parole in uso ([FluidOfficeStrings.current]).
  override val types
    get() = FluidOfficeStrings.current.let { words ->
      listOf(
        type(
          "docx",
          words.word,
          "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
          "word/document.xml",
        ),
        type("odt", words.openDocumentText, "application/vnd.oasis.opendocument.text"),
        type("rtf", words.rtf, "application/rtf"),
        type(
          "xlsx",
          words.excel,
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
          "xl/workbook.xml",
        ),
        type("ods", words.openDocumentSheet, "application/vnd.oasis.opendocument.spreadsheet"),
        type(
          "pptx",
          words.powerPoint,
          "application/vnd.openxmlformats-officedocument.presentationml.presentation",
          "ppt/presentation.xml",
        ),
        type("odp", words.openDocumentPresentation, "application/vnd.oasis.opendocument.presentation"),
      )
    }

  private fun type(ext: String, title: String, mime: String, part: String? = null) =
    FluidViewerFamilyType(
      ext,
      title,
      setOf(ext),
      if (ext == "rtf") setOf(mime, "text/rtf") else setOf(mime),
      signature =
        when {
          part != null -> FluidViewerSignature.zipEntry(part)
          ext == "rtf" -> FluidViewerSignature.ascii("{\\rtf")
          else -> FluidViewerSignature.ascii(mime, 38)
        },
      priority = 5,
      preset =
        if (ext == "ods" || ext == "xlsx") FluidViewerPreset.Grid else FluidViewerPreset.Pages,
    )

  override suspend fun open(request: FluidViewerRequest): FluidViewerOpened =
    withContext(Dispatchers.IO) {
      val file = File.createTempFile("fluid-office-", ".tmp", request.context.cacheDir)
      val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default)
      try {
        copyOfficeInput(request, file)
        val info = OfficeInfo()
        val words = info.strings
        val fonts = OfficeFonts(request.context)
        var sections: List<Section>? = null
        var slides: List<OfficePage>? = null
        var grid: OfficeGrid? = null
        val ext = request.type.id
        if (ext == "rtf") {
          if (file.length() > 8_000_000) tooLarge(words.errors.rtfTooLarge)
          sections = readRtf(file.readBytes(), info)
        } else {
          val magic = file.inputStream().use { input -> ByteArray(8).also { input.read(it) } }
          if (
            magic.contentEquals(
              byteArrayOf(
                0xd0.toByte(),
                0xcf.toByte(),
                0x11,
                0xe0.toByte(),
                0xa1.toByte(),
                0xb1.toByte(),
                0x1a,
                0xe1.toByte(),
              )
            )
          ) {
            val marker = "EncryptedPackage".toByteArray(Charsets.UTF_16LE)
            val encrypted =
              file.inputStream().buffered().use { input ->
                var matched = 0
                while (matched < marker.size) {
                  val next = input.read()
                  if (next < 0) break
                  matched =
                    if (next == marker[matched].toInt()) matched + 1
                    else if (next == marker[0].toInt()) 1 else 0
                }
                matched == marker.size
              }
            if (encrypted) protectedFile() else damaged(words.errors.unexpectedBinary)
          }
          ZipFile(file).use { zip ->
            if (zip.size() > 8192) tooLarge(words.errors.tooManyParts)
            val pkg = OfficePackage(zip)
            if (
              ext.startsWith("od") &&
                pkg.xml("META-INF/manifest.xml")?.first("encryption-data") != null
            )
              protectedFile()
            readMetadata(pkg, info)
            when (ext) {
              "docx" -> sections = WordReader(pkg, info).read()
              "xlsx" ->
                grid =
                  ExcelReader(pkg, info, request.context.resources.configuration.locales[0], fonts).read()
              "pptx" -> slides = PowerPointReader(pkg, info, fonts).read()
              "odt" -> sections = OdfReader(pkg, info).document()
              "ods" -> grid = OdfReader(pkg, info).grid()
              "odp" -> slides = OdfReader(pkg, info).slides(fonts)
              else -> damaged(words.errors.unknownType)
            }
          }
        }
        grid?.let {
          worker.cancel()
          return@withContext FluidViewerOpened(FluidViewerContent.Grid(it), info.finish())
        }
        val pages = OfficePages(worker)
        val laidOut = sections
        val fixed = slides
        if (fixed != null) info.add(words.slidesLabel, fixed.size, words.sectionContent)
        // F6C.19: le note del relatore lette con le slide («Slide 3» nella sezione delle note) vanno anche alla sorgente.
        if (fixed != null) pages.speakerNotes = info.speakerNotes.toMap()
        val paper =
          laidOut?.firstOrNull()?.paper ?: fixed?.firstOrNull()?.paper ?: damaged(words.errors.noPages)
        info.add(
          words.paperSize,
          "%.1f × %.1f pt".format(java.util.Locale.ROOT, paper.width, paper.height),
          words.sectionLayout,
        )
        // Le righe che arrivano dall'impaginazione, in sottofondo: ogni aggiunta è una lista intera al posto dell'altra
        // (F7.20), così il pannello che la legge non la trova mai a metà.
        val details = FluidViewerLiveDetails(info.finish())
        pages.start(
          onPartial = { error ->
            details.add(
              FluidViewerDetail(
                words.paginationStopped,
                error.message ?: words.readError,
                words.sectionReading,
              )
            )
          }
        ) {
          if (laidOut != null) paginate(laidOut, it, fonts)
          else fixed.orEmpty().forEach { page -> it.append(page) }
          details.add(FluidViewerDetail(words.pagesLabel, it.count.toString(), words.sectionContent))
        }
        FluidViewerOpened(FluidViewerContent.Pages(pages), details, pages::close)
      } catch (t: Throwable) {
        worker.cancel()
        throw t
      } finally {
        file.delete()
      }
    }

  /**
   * The saved thumbnail when it says something, otherwise the first page, slide or sheet drawn by the module
   * ([officeThumbnail]): never a white tile. `null` (the app's icon) only when neither is possible in time.
   */
  override suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): ImageBitmap? =
    dev.antigravity.fluidengine.viewer.FluidViewerRaster.thumbnail(request.context, sizePx) { officeThumbnail(request, it) }
}

private fun readMetadata(pkg: OfficePackage, info: OfficeInfo) {
  val core = pkg.xml("docProps/core.xml") ?: pkg.xml("meta.xml")
  val app = pkg.xml("docProps/app.xml")
  val strings = info.strings
  for ((key, label) in
    listOf(
      "title" to strings.title,
      "creator" to strings.author,
      "initial-creator" to strings.firstAuthor,
      "created" to strings.created,
      "creation-date" to strings.created,
      "modified" to strings.modified,
      "date" to strings.modified,
      "revision" to strings.revision,
      "generator" to strings.application,
    )) {
    info.add(label, core?.first(key)?.text(), strings.sectionDocument)
  }
  info.add(strings.application, app?.child("Application")?.text(), strings.sectionDocument)
  val words =
    app?.child("Words")?.text()?.toIntOrNull()
      ?: core?.first("document-statistic")?.get("word-count")?.toIntOrNull()
  if (words != null && words > 0) info.add(strings.wordsLabel, words, strings.sectionContent)
}
