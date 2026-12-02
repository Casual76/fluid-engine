package dev.antigravity.fluidengine.viewer.data

import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.ui.fluid.FluidWebResponse
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidTextDecoder
import dev.antigravity.fluidengine.viewer.FluidTextDocument
import dev.antigravity.fluidengine.viewer.FluidViewerDetail
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import dev.antigravity.fluidengine.viewer.FluidViewerLiveDetails
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.time.ZoneId
import java.util.Locale

/** Il formato di un albero di dati. */
internal enum class DataTreeFormat { Json, Ndjson, Xml, Plist }

/** I dati del pannello info, nell'ordine: i fatti in capsule (sezione `null`), poi le sezioni, nelle [words]. */
internal class DataDetails(private val pageWords: DataWords) {
  val list = ArrayList<FluidViewerDetail>()

  fun fact(label: String, value: String?) {
    if (!value.isNullOrBlank()) list += FluidViewerDetail(label, value, null)
  }

  fun row(section: String, label: String, value: String?) {
    if (!value.isNullOrBlank()) list += FluidViewerDetail(label, value.trim(), section)
  }

  /** La sezione «Lettura» di ogni tipo: il charset riconosciuto, gli a capo, i byte letti e se il file è stato tagliato. */
  fun reading(decoded: DataDecoded?, size: Long?, truncated: Boolean, extra: List<Pair<String, String>> = emptyList()) {
    val info = pageWords.strings.info
    val section = info.sectionReading
    if (decoded != null) {
      row(section, info.encoding, DataText.charsetLabel(decoded.charset, info))
      row(section, info.lineEndings, pageWords.newline(decoded.newline))
    }
    size?.let { row(section, info.size, pageWords.size(it)) }
    extra.forEach { (l, v) -> row(section, l, v) }
    row(section, info.readFully, if (truncated) info.overLimit else info.yes)
    row(section, info.reader, info.readerValue)
  }
}

/**
 * F6C.13 · L'apertura di ogni tipo della famiglia: legge la sorgente (sempre sul thread di I/O), prepara il modello
 * della pagina e i dati del pannello info, e consegna una pagina `Custom` (o la griglia per CSV e TSV). Ciò che resta
 * aperto (un descrittore, uno ZIP, un file in cache) si chiude con il documento.
 */
internal class DataOpen(private val request: FluidViewerRequest, private val settings: FluidDataSettings) {
  private val source = request.source
  private val name = source.name
  private val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
  private val strings = settings.strings
  private val words = DataWords.of(settings, request.context.resources.configuration.locales[0])
  private val info = strings.info
  private val errors = strings.errors

  private fun newDetails() = DataDetails(words)

  private suspend fun readAll(limit: Int = DataProfile.MaxTextBytes): DataBytes = source.open().use {
    DataText.read(it, limit, source.sizeBytes)
  }

  private fun sourceDocument(bytes: DataBytes): FluidTextDocument? = FluidTextDecoder.decode(
    bytes.bytes, minOf(bytes.length, DataProfile.MaxSourceBytes), truncated = bytes.truncated || bytes.length > DataProfile.MaxSourceBytes,
    fileName = name, mimeType = source.mimeType, totalBytes = source.sizeBytes,
  )

  // --- Markdown ---------------------------------------------------------------------------------------------------

  suspend fun markdown(): FluidViewerOpened {
    val bytes = readAll()
    val decoded = DataText.decode(bytes)
    val text = decoded.text
    val model = DataMarkdownModel(name, text, DataMarkdown.chunks(text), sourceDocument(bytes))
    val stats = DataMarkdown.stats(text)
    val details = newDetails().apply {
      val document = info.sectionDocument
      fact(info.format, "Markdown")
      fact(info.lines, words.counted(decoded.lineCount, info.lineCount))
      if (stats.headings > 0) fact(info.headings, info.headingCount(stats.headings, stats.headings.toString()))
      fact(info.words, words.counted(stats.words, info.wordCount))
      row(document, info.title, stats.title)
      row(document, info.headings, stats.headings.toString())
      row(document, info.words, words.count(stats.words))
      row(document, info.links, stats.links.toString())
      row(document, info.images, if (stats.images == 0) "0" else info.imagesAsText(stats.images))
      row(document, info.tables, stats.tables.toString())
      row(document, info.codeBlocks, stats.codeBlocks.toString())
      row(document, info.tasks, if (stats.tasks == 0) null else info.tasksDone(stats.tasksDone, stats.tasks))
      reading(decoded, source.sizeBytes, bytes.truncated)
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataMarkdownPage(this, model, settings) }), details.list)
  }

  // --- HTML -------------------------------------------------------------------------------------------------------

  suspend fun html(): FluidViewerOpened {
    val bytes = readAll()
    val declared = DataText.htmlCharset(bytes.bytes, bytes.length)
    val decoded = DataText.decode(bytes, declared)
    val html = decoded.text
    val resources = settings.resources
    val local: (String) -> FluidWebResponse? = { path ->
      if (resources == null) null else DataWeb.serve(path) { resources(source, path) }
    }
    val policy = DataWeb.Policy(local, remote = null)
    val remote = DataWeb.remoteReferences(html)
    val model = DataHtmlModel(name, html, policy, remote, settings.remoteImages, sourceDocument(bytes))
    val details = newDetails().apply {
      val document = info.sectionDocument
      val section = info.sectionResources
      fact(info.format, "HTML")
      DataWeb.title(html)?.let { fact(info.title, it.take(40)) }
      fact(info.network, info.noNetwork)
      row(document, info.title, DataWeb.title(html))
      row(document, info.language, Regex("""<html[^>]*\blang\s*=\s*["']?([A-Za-z-]+)""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1))
      row(document, info.images, Regex("<img\\b", RegexOption.IGNORE_CASE).findAll(html).count().toString())
      row(document, info.links, Regex("<a\\b[^>]*href", RegexOption.IGNORE_CASE).findAll(html).count().toString())
      row(document, info.scripts, Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(html).count().let {
        if (it == 0) info.noScripts else info.scriptsOff(it)
      })
      row(document, info.colors, colorsLabel(DataWeb.colors(html), info))
      row(section, info.relativeResources, if (resources == null) info.resourcesBlocked else info.resourcesFromFolder)
      row(section, info.remoteResources, if (remote == 0) info.noRemoteResources
        else info.remoteResourcesBlocked(remote, if (settings.remoteImages != null) strings.loadImages else null))
      row(section, info.network, info.noRequests)
      reading(decoded, source.sizeBytes, bytes.truncated, listOfNotNull(declared?.let { info.declaredCharset to it }))
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataHtmlPage(this, model, settings) }), details.list)
  }

  // --- CSV e TSV --------------------------------------------------------------------------------------------------

  suspend fun csv(): FluidViewerOpened {
    val sample = source.open().use { DataText.read(it, 64 * 1024, source.sizeBytes) }
    val charset = FluidTextDecoder.detect(sample.bytes, sample.length, declared = source.mimeType, complete = !sample.truncated)
    val singleByteLines = charset.charset == Charsets.UTF_8 || charset.charset.newEncoder().maxBytesPerChar() <= 1f
    var temp: File? = null
    var pfd: ParcelFileDescriptor? = null
    val details = FluidViewerLiveDetails()
    val sampleText = DataText.decodeWith(sample.bytes, charset.bomLength, sample.length - charset.bomLength, charset.charset)
    val usable = if (sample.truncated) sampleText.substringBeforeLast('\n', sampleText) else sampleText
    val dialect = DataCsv.sniff(usable, extension)
    val rows = DataCsv.records(usable, dialect, maxRecords = 200, dropLastPartial = sample.truncated)
    val header = DataCsv.hasHeader(rows)
    val widths = DataCsv.columnWidths(rows)
    val columns = rows.maxOfOrNull { it.size } ?: 1
    // Il conto finisce in sottofondo, anche prima che la pagina abbia i suoi dati: chi arriva per secondo non li raddoppia.
    // Ogni cambio è una lista intera al posto dell'altra (F7.20): chi legge il pannello non la trova mai a metà.
    val finish: (DataCsvGrid) -> Unit = { g -> details.replace(csvDetails(g, charset).list) }
    val grid = try {
      if (singleByteLines) {
        val descriptor = source.seekable()
        pfd = descriptor
        val channel = FileInputStream(descriptor.fileDescriptor).channel
        DataCsvGrid(name, channel, { source.open() }, charset.bomLength.toLong(), dialect, charset.charset, header, widths, columns,
          closeResources = { descriptor.close() }, onFinished = finish)
      } else {
        // UTF-16 e UTF-32: gli a capo sono due o quattro byte. Si trascrive una volta in UTF-8, in cache.
        // R2: a pezzi, col tetto delle copie in cache (FluidViewerOptions.sourceMaxCopyBytes), e si ferma se l'apertura
        // è annullata; la copia a metà si cancella qui sotto.
        val dir = File(request.context.cacheDir, "fluid-viewer-data").apply { mkdirs() }
        val file = File.createTempFile("csv-", ".txt", dir)
        temp = file
        val limit = request.options.sourceMaxCopyBytes
        source.open().use { input ->
          val reader = InputStreamReader(BufferedInputStream(input).also { it.skip(charset.bomLength.toLong()) }, charset.charset)
          val sink = CountingOutput(FileOutputStream(file))
          OutputStreamWriter(sink, Charsets.UTF_8).use { writer ->
            val chars = CharArray(8 * 1024)
            while (true) {
              currentCoroutineContext().ensureActive()
              val n = reader.read(chars)
              if (n < 0) break
              writer.write(chars, 0, n)
              if (sink.written > limit) throw FluidViewerException(FluidViewerFailure.TooLarge, errors.csvTooLarge(limit))
            }
          }
        }
        val channel = RandomAccessFile(file, "r").channel
        DataCsvGrid(name, channel, null, 0L, dialect, Charsets.UTF_8, header, widths, columns,
          closeResources = { file.delete() }, onFinished = finish)
      }
    } catch (e: Exception) {
      pfd?.close()
      temp?.delete()
      throw e
    }
    details.update { if (it.isEmpty()) csvDetails(grid, charset).list else it }
    return FluidViewerOpened(FluidViewerContent.Grid(grid), details, onClose = { grid.close() })
  }

  private fun csvDetails(grid: DataCsvGrid, charset: dev.antigravity.fluidengine.viewer.FluidTextCharset): DataDetails =
    newDetails().apply {
      val table = info.sectionTable
      val done = grid.finished
      val rows = grid.rowCount
      val dataRows = if (grid.header) (rows - 1).coerceAtLeast(0) else rows
      val separator = words.separator(grid.dialect.delimiter)
      fact(info.format, if (grid.dialect.delimiter == '\t') "TSV" else "CSV")
      fact(info.lines, if (done) words.counted(dataRows, info.lineCount) else info.countingRows)
      fact(info.columns, words.counted(grid.columnCount, info.columnCount))
      fact(info.separator, separator)
      row(table, info.dataRows, if (done) words.count(dataRows) else info.countingData)
      row(table, info.columns, grid.columnCount.toString())
      row(table, info.header, if (grid.header) info.headerPinned else info.no)
      row(table, info.separator, separator)
      row(table, info.quotes, info.quotesValue)
      if (grid.truncated) row(table, info.cap, info.firstRows(words.count(DataProfile.MaxCsvRows)))
      grid.failure?.let { row(table, info.readingStopped, it) }
      row(info.sectionReading, info.encoding, DataText.charsetLabel(charset, info))
      source.sizeBytes?.let { row(info.sectionReading, info.size, words.size(it)) }
      row(info.sectionReading, info.readingLabel, info.streamed)
      row(info.sectionReading, info.reader, info.readerValue)
    }

  // --- Alberi: JSON, NDJSON, XML, plist ---------------------------------------------------------------------------

  suspend fun tree(format: DataTreeFormat): FluidViewerOpened {
    var binary: DataBytes? = null
    var textCharset: String? = null
    val tree = when (format) {
      DataTreeFormat.Json, DataTreeFormat.Ndjson -> source.open().use { raw ->
        val input = BufferedInputStream(raw, 64 * 1024)
        input.mark(8192)
        val head = ByteArray(8192)
        val n = input.read(head).coerceAtLeast(0)
        input.reset()
        val charset = FluidTextDecoder.detect(head, n, declared = source.mimeType, complete = false)
        textCharset = DataText.charsetLabel(charset, info)
        input.skip(charset.bomLength.toLong())
        val reader = InputStreamReader(input, charset.charset)
        if (format == DataTreeFormat.Json) DataJsonParser.parse(reader, words = words) else DataJsonParser.parseLines(reader, words = words)
      }
      DataTreeFormat.Xml -> source.open().use { DataXml.parse(BufferedInputStream(it), words = words) }
      DataTreeFormat.Plist -> {
        val bytes = readAll()
        if (DataPlist.isBinary(bytes.bytes, bytes.length)) {
          binary = bytes
          DataPlist.parseBinary(bytes.bytes, bytes.length, words = words)
        } else {
          DataXml.parse(ByteArrayInputStream(bytes.bytes, 0, bytes.length), words = words)
        }
      }
    }
    // Un file senza niente di leggibile e con un errore in testa non è di questa famiglia: lo sconosciuto lo dice.
    if (tree.root == null && tree.error != null && binary == null && tree.error.line <= 1 && tree.error.column <= 1 &&
      format != DataTreeFormat.Json && format != DataTreeFormat.Ndjson
    ) {
      throw FluidViewerException(FluidViewerFailure.Corrupt, errors.notThatFormat(tree.format, tree.error.message))
    }
    val textLoader: suspend () -> FluidTextDocument? = if (binary != null) {
      { DataTreeText.document(tree, name, words) }
    } else {
      {
        source.open().use { FluidTextDecoder.read(it, fileName = name, mimeType = source.mimeType, totalBytes = source.sizeBytes, limitBytes = DataProfile.MaxSourceBytes) }
      }
    }
    val model = DataTreeModel(name, tree, format, textLoader)
    val stats = tree.stats
    val details = newDetails().apply {
      val structure = info.sectionStructure
      val declaration = info.sectionDeclaration
      val validity = info.sectionValidity
      fact(info.format, tree.format)
      fact(info.nodes, words.counted(stats.nodes, info.nodeCount))
      fact(info.depth, info.depthValue(stats.maxDepth))
      fact(info.validity, if (tree.error == null) info.valid else info.invalid)
      val root = tree.root
      row(structure, info.root, when {
        root == null -> info.noRoot
        format == DataTreeFormat.Ndjson -> words.counted(root.childCount, info.lineCount)
        root.kind == DataKind.Element -> "<${root.name}> · ${root.summary(words)}"
        root.kind == DataKind.Object -> info.rootObject(root.summary(words))
        root.kind.container -> info.rootArray(root.summary(words))
        else -> root.value
      })
      row(structure, info.nodes, words.count(stats.nodes))
      row(structure, info.maxDepth, stats.maxDepth.toString())
      fun count(kind: DataKind) = words.count(stats.count(kind))
      fun countIfAny(kind: DataKind) = stats.count(kind).takeIf { it > 0 }?.let { words.count(it) }
      when (format) {
        DataTreeFormat.Xml -> {
          row(structure, info.elements, count(DataKind.Element))
          row(structure, info.attributes, count(DataKind.Attribute))
          row(structure, info.texts, count(DataKind.Text))
          row(structure, info.comments, stats.comments.takeIf { it > 0 }?.toString())
          tree.prolog["version"]?.let { row(declaration, info.xmlVersion, it) }
          tree.prolog["encoding"]?.let { row(declaration, info.encoding, it) }
          tree.prolog["doctype"]?.let { row(declaration, "DOCTYPE", it.take(120)) }
          tree.prolog["namespaces"]?.let { row(declaration, info.namespaces, it) }
        }
        else -> {
          row(structure, info.objects, count(DataKind.Object))
          row(structure, info.arrays, count(DataKind.Array))
          row(structure, info.stringValues, count(DataKind.String))
          row(structure, info.numbers, count(DataKind.Number))
          row(structure, info.booleans, count(DataKind.Bool))
          row(structure, info.nulls, countIfAny(DataKind.Null))
          row(structure, info.dates, countIfAny(DataKind.Date))
          row(structure, info.binaryData, countIfAny(DataKind.Data))
          if (stats.comments > 0 || stats.trailingCommas > 0) {
            row(structure, "JSONC", words.counted(stats.comments, info.commentCount) + ", " +
              words.counted(stats.trailingCommas, info.trailingCommaCount))
          }
          tree.prolog["invalidLines"]?.takeIf { it != "0" }?.let { row(validity, info.invalidLines, it) }
        }
      }
      row(validity, info.outcome, tree.error?.let { info.errorAt(info.errorPosition(it.line, it.column, it.message)) } ?: info.valid)
      if (tree.truncated) row(validity, info.cap, words.truncated(DataProfile.MaxTreeNodes))
      reading(null, source.sizeBytes, tree.truncated, listOfNotNull((textCharset ?: tree.prolog["encoding"])?.let { info.encoding to it }))
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataTreePage(this, model, settings) }), details.list)
  }

  // --- EPUB -------------------------------------------------------------------------------------------------------

  /** Lo ZIP della sorgente, su un descrittore ricercabile (un `Uri` che non lo è si copia in cache: F6C.8). */
  suspend fun zip(): DataZip {
    val pfd = source.seekable()
    return try {
      DataZip(FileInputStream(pfd.fileDescriptor).channel, errors) { pfd.close() }
    } catch (e: Exception) {
      pfd.close()
      throw FluidViewerException(FluidViewerFailure.Corrupt, errors.epubNotZip, e)
    }
  }

  suspend fun epub(): FluidViewerOpened {
    val zip = zip()
    val book = try {
      val protection = DataEpub.protection(zip, errors)
      val drm = protection.drm
      if (drm != null) return protectedEpub(zip, drm)
      DataEpub.metadata(zip, protection.obfuscatedFonts, errors)
    } catch (e: Exception) {
      zip.close()
      throw e
    }
    val model = DataEpubModel(name, zip, book)
    val details = newDetails().apply {
      val library = info.sectionBook
      val content = info.sectionContent
      val protection = info.sectionProtection
      val pack = info.sectionPackage
      fact(info.format, "EPUB ${book.version.substringBefore('.')}")
      fact(info.chapters, words.counted(book.chapters.size, info.chapterCount))
      book.language?.let { fact(info.language, it) }
      if (book.images > 0) fact(info.images, words.counted(book.images, info.imageCount))
      row(library, info.title, book.title)
      row(library, if (book.creators.size > 1) info.authors else info.author, book.creators.joinToString(", "))
      row(library, info.publisher, book.publisher)
      row(library, info.date, book.date)
      row(library, info.language, book.language)
      row(library, info.identifier, book.identifier)
      row(library, info.subjects, book.subjects.joinToString(", "))
      row(library, info.rights, book.rights)
      row(library, info.description, book.description?.take(400))
      row(content, info.chapters, book.chapters.size.toString())
      row(content, info.tocEntries, "${book.toc.size} (${if (book.tocSource == DataEpub.NoToc) info.noToc else book.tocSource})")
      row(content, info.images, book.images.toString())
      row(content, info.stylesheets, book.stylesheets.toString())
      row(content, info.embeddedFonts, book.fonts.toString())
      row(content, info.layout, if (book.fixedLayout) info.fixedLayout else info.scrollingLayout)
      row(protection, "DRM", info.noDrm)
      row(protection, info.obfuscatedFonts, if (book.obfuscatedFonts > 0) info.obfuscatedValue(book.obfuscatedFonts) else null)
      row(protection, info.network, info.remoteBlockedBook)
      row(pack, "OPF", book.opfPath)
      row(pack, info.epubVersion, book.version)
      reading(null, source.sizeBytes, false)
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataEpubPage(this, model, settings) }), details.list, onClose = { zip.close() })
  }

  /**
   * Un EPUB con DRM: non lo sconosciuto generico, ma la pagina «Protetto da DRM» con il libro (titolo, autore,
   * copertina se non è cifrata), il sistema e il motivo, e «Apri con…» e «Condividi» dell'app. Come un archivio
   * cifrato, il file c'è e si riconosce; solo il testo non si legge qui.
   */
  private suspend fun protectedEpub(zip: DataZip, drm: DataEpubDrm): FluidViewerOpened {
    val book = try {
      DataEpub.metadata(zip, errors = errors)
    } catch (_: Exception) {
      null
    }
    val cover = book?.coverPath?.let { path ->
      try {
        zip.read(path)?.let { FluidDataFamily.decodePicture(it, DataProfile.MaxPictureSide) }
      } catch (_: Exception) {
        null
      }
    }
    zip.close()
    val model = DataProtectedModel(
      title = book?.title ?: name.substringBeforeLast('.'),
      subtitle = listOfNotNull(book?.creators?.joinToString(", ")?.takeIf { it.isNotEmpty() }, strings.typeNames.epub,
        source.sizeBytes?.let { words.size(it) }).joinToString(" · "),
      reason = drm.reason,
      cover = cover,
      openWith = request.openWith,
      share = request.share,
    )
    val details = newDetails().apply {
      val protection = info.sectionProtection
      val library = info.sectionBook
      fact(info.format, "EPUB")
      fact(info.protection, strings.protectedTitle)
      fact(info.system, drm.system)
      row(protection, "DRM", drm.system)
      row(protection, info.encryptedResources, drm.encrypted.takeIf { it > 0 }?.toString())
      row(protection, info.reason, drm.reason)
      row(protection, info.whatToDo, info.openWithOwner(strings.openWith))
      book?.let { b ->
        row(library, info.title, b.title)
        row(library, if (b.creators.size > 1) info.authors else info.author, b.creators.joinToString(", "))
        row(library, info.publisher, b.publisher)
        row(library, info.language, b.language)
        row(library, info.identifier, b.identifier)
        row(library, info.chapters, b.chapters.size.toString())
      }
      reading(null, source.sizeBytes, false)
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataProtectedPage(this, model, settings) }), details.list)
  }

  // --- EML --------------------------------------------------------------------------------------------------------

  suspend fun mail(): FluidViewerOpened {
    val bytes = readAll(DataProfile.MaxEntryBytes.toInt())
    val mail = DataMime.parse(bytes.bytes, bytes.length)
    if (mail.headers.list.isEmpty() && mail.html == null) throw FluidViewerException(FluidViewerFailure.Corrupt, errors.notMail)
    val model = DataMailModel(name, mail, request, settings)
    val zone = ZoneId.systemDefault()
    val details = newDetails().apply {
      val message = info.sectionMessage
      val structure = info.sectionStructure
      fact(info.format, "E-mail")
      fact(info.body, if (mail.html != null) "HTML" else if (mail.text != null) info.plainText else info.noBody)
      fact(strings.attachments, info.attachmentCount(mail.attachments.size))
      mail.charsets.firstOrNull()?.let { fact("Charset", it.uppercase(Locale.ROOT)) }
      row(message, info.subject, mail.subject ?: strings.noSubject)
      row(message, strings.from, mail.from.joinToString(", "))
      row(message, strings.to, mail.to.joinToString(", "))
      row(message, strings.cc, mail.cc.joinToString(", "))
      row(message, info.replyTo, mail.replyTo.joinToString(", "))
      row(message, strings.date, mail.date?.withZoneSameInstant(zone)?.let { words.fullDateTime(it) } ?: mail.dateRaw)
      row(message, "Message-ID", mail.headers["Message-ID"])
      row(message, info.program, mail.headers["X-Mailer"] ?: mail.headers["User-Agent"])
      mail.attachments.forEachIndexed { i, a ->
        row(strings.attachments, a.filename ?: info.unnamedAttachment(i + 1), "${words.size(a.body.size.toLong())} · ${a.type}")
      }
      row(structure, info.mimeParts, mail.parts.toString())
      row(structure, info.inlineImages, mail.inline.size.toString())
      mail.html?.let { row(structure, info.bodyColors, colorsLabel(DataWeb.colors(it), info)) }
      row(structure, "Charset", mail.charsets.joinToString(", ").ifEmpty { null })
      row(structure, info.encodings, mail.encodings.joinToString(", ").ifEmpty { null })
      row(structure, info.network, info.remoteBlockedMail)
      reading(null, source.sizeBytes, bytes.truncated)
    }
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataMailPage(this, model, settings) }), details.list, onClose = { model.close() })
  }

  // --- ICS --------------------------------------------------------------------------------------------------------

  suspend fun calendar(): FluidViewerOpened {
    val bytes = readAll()
    val decoded = DataText.decode(bytes)
    val calendar = DataIcs.parse(decoded.text, words)
    if (calendar.events.isEmpty() && calendar.version == null && calendar.product == null) {
      throw FluidViewerException(FluidViewerFailure.Corrupt, errors.notCalendar)
    }
    val events = calendar.events.count { !it.todo }
    val todos = calendar.events.count { it.todo }
    val details = newDetails().apply {
      val section = info.sectionCalendar
      val zones = info.sectionTimeZones
      fact(info.format, "iCalendar")
      fact(info.events, info.eventCount(events))
      if (todos > 0) fact(info.todos, info.todoCount(todos))
      calendar.events.firstNotNullOfOrNull { it.start?.zoneName }?.let { fact(info.timeZone, it) }
      row(section, info.name, calendar.name)
      row(section, info.product, calendar.product)
      row(section, info.version, calendar.version)
      row(section, info.method, calendar.method)
      row(section, info.events, events.toString())
      row(section, info.todos, todos.toString())
      row(section, info.journals, calendar.journals.takeIf { it > 0 }?.toString())
      row(section, info.repeating, calendar.events.count { it.repeat != null }.toString())
      row(section, info.allDayEvents, calendar.events.count { it.start?.allDay == true }.toString())
      row(zones, info.declaredZones, calendar.zones.joinToString(", ").ifEmpty { info.noZones })
      row(zones, info.deviceZone, ZoneId.systemDefault().id)
      if (calendar.unknownZones.isNotEmpty()) {
        row(zones, info.unknownZones, info.unknownZonesValue(calendar.unknownZones.joinToString(", ")))
      }
      reading(decoded, source.sizeBytes, bytes.truncated)
    }
    val model = DataCalendarModel(name, calendar, request.openWith)
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataCalendarPage(this, model, settings) }), details.list)
  }

  // --- VCF --------------------------------------------------------------------------------------------------------

  suspend fun contacts(): FluidViewerOpened {
    val bytes = readAll()
    val decoded = DataText.decode(bytes)
    val contacts = DataVcard.parse(decoded.text, words)
    if (contacts.isEmpty()) throw FluidViewerException(FluidViewerFailure.Corrupt, errors.noContacts)
    val versions = contacts.mapNotNull { it.version }.distinct()
    val details = newDetails().apply {
      val section = info.sectionContacts
      val format = info.sectionFormat
      fact(info.format, "vCard ${versions.joinToString(", ").ifEmpty { "" }}".trim())
      fact(info.contacts, info.contactCount(contacts.size))
      val photos = contacts.count { it.photo != null }
      if (photos > 0) fact(info.photos, info.photoCount(photos))
      contacts.take(50).forEach { c -> row(section, c.name, listOfNotNull(c.organization, c.phones.firstOrNull()?.value, c.emails.firstOrNull()?.value).joinToString(" · ").ifEmpty { "—" }) }
      if (contacts.size > 50) row(section, "…", info.moreContacts(contacts.size - 50))
      row(format, info.vcardVersions, versions.joinToString(", ").ifEmpty { info.notDeclared })
      row(format, info.withPhoto, photos.toString())
      row(format, info.remotePhotosSkipped, contacts.count { it.photoRemote }.takeIf { it > 0 }?.toString())
      reading(decoded, source.sizeBytes, bytes.truncated)
    }
    val model = DataContactsModel(name, contacts, request.openWith)
    return FluidViewerOpened(FluidViewerContent.Custom(draw = { DataContactsPage(this, model, settings) }), details.list)
  }
}

/**
 * Una copia ferma dei dati del pannello. Quelli di un CSV cambiano quando il conto delle righe finisce in sottofondo
 * ([FluidViewerLiveDetails]): si leggono una volta sola, e sono sempre una lista intera. In composizione la lettura si
 * iscrive ai cambi. F7.20: prima era una copia in un'istantanea di Compose, che non bastava (vedi la classe).
 */
internal fun List<FluidViewerDetail>.consistentCopy(): List<FluidViewerDetail> =
  (this as? FluidViewerLiveDetails)?.current ?: toList()

/** Come si vede una pagina web nel tema scuro, per il pannello info. */
internal fun colorsLabel(colors: DataWebColors, info: FluidDataInfoStrings): String = when (colors) {
  DataWebColors.None -> info.noOwnColors
  DataWebColors.Scheme -> info.ownColorScheme
  DataWebColors.Own -> info.ownColors
}

/** Un flusso che conta i byte scritti: il tetto della trascrizione di un CSV in UTF-16 (R2). */
private class CountingOutput(out: OutputStream) : FilterOutputStream(out) {
  var written = 0L
    private set

  override fun write(b: Int) {
    out.write(b)
    written++
  }

  override fun write(b: ByteArray, off: Int, len: Int) {
    out.write(b, off, len)
    written += len
  }
}
