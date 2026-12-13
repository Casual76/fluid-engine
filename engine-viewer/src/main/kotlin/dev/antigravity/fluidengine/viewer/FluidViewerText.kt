package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import java.util.Locale
import java.util.ServiceLoader

// F9.13 · Il testo per Aria, estratto dai visori (§ 5.2 della bozza di F9.13): la forma `text` di un file che il modello
// non legge cosi' com'e'. Sempre UTF-8 per chi lo manda; i segni di pagina di un PDF («[Pagina 41]»); si ferma a un tetto
// e lo dice; rifiuta la cartella sicura. Le famiglie (Office, EPUB) aggiungono il loro estrattore
// ([FluidViewerTextExtractor]); il testo vero dei PDF arriva da F8.31 ([FluidPdfTextSource], il fornitore di
// `engine-viewer-pdf` dalla R6-C2), e «Leggi testo» riempie le pagine che non ne hanno.

/**
 * Il testo di un file per Aria. [text] e' gia' tagliato a `maxChars`; [totalChars] e' quanto sarebbe stato intero (null
 * se l'estrazione si e' fermata prima di saperlo), [truncated] dice se e' stato tagliato. Per un PDF [pages] e' l'intervallo
 * delle pagine estratte, [pageCount] quante pagine ha il file.
 */
data class FluidViewerTextResult(
  val text: String,
  val totalChars: Int?,
  val truncated: Boolean,
  val pages: IntRange? = null,
  val pageCount: Int? = null,
) {
  override fun toString(): String = "FluidViewerTextResult(chars=${text.length}, totalChars=$totalChars, truncated=$truncated, pages=$pages)"
}

/** Perche' un file non da' testo per Aria. */
enum class FluidViewerTextFailure {
  /** Il file sta nella cartella sicura: non va mai ad Aria, in nessuna forma. */
  Sensitive,

  /** Il tipo non ha una forma testo (un archivio, un audio, una foto). */
  Unsupported,

  /** Il file e' rovinato o protetto: l'estrazione non e' riuscita (senza far cadere l'app). */
  Damaged,

  /** Non c'e' testo (un PDF scansito senza «Leggi testo», un documento vuoto). */
  NoText,
}

/** Un'estrazione rifiutata: [failure] dice perche'. */
class FluidViewerTextException(val failure: FluidViewerTextFailure, message: String? = null, cause: Throwable? = null) : Exception(message ?: failure.name, cause)

/**
 * Il testo di un PDF pagina per pagina (da 1), da chi lo sa: il testo vero del PDF (F8.31, `engine-viewer-pdf`) o le
 * pagine lette con «Leggi testo» (OCR, `engine-viewer-ocr`). Null per una pagina senza testo. [close] lascia il documento.
 */
interface FluidPdfTextSource : java.io.Closeable {
  val pageCount: Int
  suspend fun pageText(page: Int): String?
  override fun close() {}
}

/**
 * **L'aggancio del testo vero dei PDF** (F9.13 → F8.31): un modulo che sa leggere il testo di un PDF (`engine-viewer-pdf`,
 * con `FluidPdfDocument`) lo dichiara in `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`, e
 * [FluidViewerText.pdf] lo trova da solo. Dalla R6-C2 `engine-viewer-pdf` lo dichiara davvero (`FluidPdfAriaText`): il
 * § 13 del rapporto di F9.13 lo chiedeva all'unione R11, e non c'era. Senza il modulo, il testo di un PDF viene solo da
 * «Leggi testo».
 */
interface FluidPdfTextProvider {
  /** Il testo di [uri] pagina per pagina; null se il file non si apre (anche con una password che manca). */
  suspend fun open(context: Context, uri: Uri, password: String? = null): FluidPdfTextSource?

  /**
   * R38 · E-128 di Pampa Archive · Il testo del PDF di [descriptor], **la stessa apertura** su cui l'app ha già controllato
   * il file (il peso di un file di un'altra app), senza riaprirlo dall'indirizzo. Il descrittore resta di chi chiama: il
   * fornitore ne prende un duplicato e chiude solo quello. Di serie `null` («non lo so leggere così»): un fornitore di prima
   * della R38, anche compilato contro la R37, continua a funzionare così com'è, e [FluidViewerText.pdf] passa a «Leggi
   * testo».
   */
  suspend fun open(context: Context, descriptor: ParcelFileDescriptor, password: String? = null): FluidPdfTextSource? = null
}

/** Un estrattore di una famiglia: dice se prende un tipo ([accepts]) e ne estrae il testo dai byte. */
interface FluidViewerTextExtractor {
  fun accepts(mime: String, extension: String): Boolean

  /**
   * Il testo di [bytes] (il file intero, gia' letto entro il tetto della sorgente), al piu' [maxChars] caratteri utili.
   * Lancia [FluidViewerTextException] per un file rovinato o senza testo.
   */
  fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult
}

object FluidViewerText {

  /** Il tetto di serie dei byte letti dalla sorgente per estrarre il testo: 64 MB (un DOCX grande col testo piccolo passa). */
  const val DefaultSourceMaxBytes: Long = 64L * 1024 * 1024

  /** Il segno di una pagina di un PDF nel testo per Aria. */
  fun pageMark(page: Int, language: String = "it"): String = if (language.lowercase(Locale.ROOT).startsWith("en")) "[Page $page]" else "[Pagina $page]"

  /** Le famiglie di serie in questo modulo: la famiglia «testo» e la mail. Office ed EPUB stanno nei loro moduli. */
  val builtIn: List<FluidViewerTextExtractor> = listOf(TextFamily, Eml)

  /**
   * Il testo per Aria di un file, dai suoi byte ([input], letti al piu' fino a [sourceMaxBytes]). [mime] e [extension]
   * dicono il tipo; [extractors] sono le famiglie (di serie [builtIn]; `engine-viewer-all` le da' tutte). [sensitive]: il
   * file sta nella cartella sicura, e si rifiuta **prima** di leggere un byte.
   */
  fun extract(
    input: InputStream,
    mime: String,
    extension: String,
    maxChars: Int,
    sensitive: Boolean = false,
    extractors: List<FluidViewerTextExtractor> = builtIn,
    sourceMaxBytes: Long = DefaultSourceMaxBytes,
  ): FluidViewerTextResult {
    if (sensitive) {
      runCatching { input.close() }
      throw FluidViewerTextException(FluidViewerTextFailure.Sensitive)
    }
    require(maxChars > 0) { "maxChars deve essere positivo" }
    val base = mime.substringBefore(';').trim().lowercase(Locale.ROOT)
    val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT)
    val extractor = extractors.firstOrNull { it.accepts(base, ext) } ?: run {
      runCatching { input.close() }
      throw FluidViewerTextException(FluidViewerTextFailure.Unsupported)
    }
    val bytes = input.use { readCapped(it, sourceMaxBytes) }
    val result = try {
      extractor.extract(bytes, mime, ext, maxChars)
    } catch (e: FluidViewerTextException) {
      throw e
    } catch (e: Exception) {
      throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "estrazione non riuscita", e)
    } catch (e: OutOfMemoryError) {
      throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "file troppo pesante da estrarre", e)
    } catch (e: StackOverflowError) {
      throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "file troppo annidato", e)
    }
    if (result.text.isBlank()) throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    return result
  }

  /** I fornitori del testo vero dei PDF presenti nell'app ([FluidPdfTextProvider]); di solito nessuno o uno. */
  val pdfProviders: List<FluidPdfTextProvider> by lazy {
    val found = ArrayList<FluidPdfTextProvider>()
    // La forma che R8 riconosce (come le famiglie in FluidViewerRegistry): `ServiceLoader.load(X::class.java,
    // X::class.java.classLoader)` e il suo iteratore. Un fornitore che non si carica non ferma gli altri.
    val iterator = ServiceLoader.load(FluidPdfTextProvider::class.java, FluidPdfTextProvider::class.java.classLoader).iterator()
    var errors = 0
    while (errors < 4) {
      try {
        if (!iterator.hasNext()) break
        found += iterator.next()
      } catch (e: java.util.ServiceConfigurationError) {
        errors++
      }
    }
    found.toList()
  }

  /**
   * Il testo di un PDF per Aria (§ 5.2): prima il testo vero (un [FluidPdfTextProvider], F8.31), poi, se quello non c'e',
   * le pagine di «Leggi testo» ([ocr], se il visore le ha). Col testo vero, «Leggi testo» vale **solo per le pagine che
   * non ne hanno** (una scansione incollata in un PDF di testo, R6-C2): prima una pagina scansita restava vuota se il resto
   * del documento aveva testo. Le [pages] scelte coi loro segni, al piu' [maxChars]. [sensitive] rifiuta prima di aprire
   * il file.
   */
  suspend fun pdf(
    context: Context,
    uri: Uri,
    pages: IntRange? = null,
    maxChars: Int,
    sensitive: Boolean = false,
    password: String? = null,
    ocr: FluidPdfTextSource? = null,
    providers: List<FluidPdfTextProvider> = pdfProviders,
    language: String = "it",
  ): FluidViewerTextResult {
    if (sensitive) throw FluidViewerTextException(FluidViewerTextFailure.Sensitive)
    for (provider in providers) {
      val source = runCatching { provider.open(context, uri, password) }.getOrNull() ?: continue
      try {
        return pdf(if (ocr != null) FilledByOcr(source, ocr) else source, pages, maxChars, language = language)
      } catch (e: FluidViewerTextException) {
        if (e.failure != FluidViewerTextFailure.NoText) throw e
      } finally {
        runCatching { source.close() }
      }
    }
    ocr ?: throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    return pdf(ocr, pages, maxChars, language = language)
  }

  /**
   * R38 · E-128 di Pampa Archive · Come [pdf] con l'`Uri`, ma dal [descriptor] che l'app ha già aperto (e su cui ha
   * controllato il peso): l'engine legge da lì e non riapre il file. Il descrittore resta dell'app, che lo chiude. Con
   * [sensitive] si rifiuta prima di leggere un byte.
   */
  suspend fun pdf(
    context: Context,
    descriptor: ParcelFileDescriptor,
    pages: IntRange? = null,
    maxChars: Int,
    sensitive: Boolean = false,
    password: String? = null,
    ocr: FluidPdfTextSource? = null,
    providers: List<FluidPdfTextProvider> = pdfProviders,
    language: String = "it",
  ): FluidViewerTextResult = pdfFrom(pages, maxChars, sensitive, ocr, providers, language) { provider ->
    provider.open(context, descriptor, password)
  }

  /** Il giro comune sui fornitori: il primo che apre dà il testo vero, le pagine vuote da «Leggi testo», poi solo [ocr]. */
  private suspend fun pdfFrom(
    pages: IntRange?,
    maxChars: Int,
    sensitive: Boolean,
    ocr: FluidPdfTextSource?,
    providers: List<FluidPdfTextProvider>,
    language: String,
    open: suspend (FluidPdfTextProvider) -> FluidPdfTextSource?,
  ): FluidViewerTextResult {
    if (sensitive) throw FluidViewerTextException(FluidViewerTextFailure.Sensitive)
    for (provider in providers) {
      val source = try {
        open(provider)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      } ?: continue
      try {
        return pdf(if (ocr != null) FilledByOcr(source, ocr) else source, pages, maxChars, language = language)
      } catch (e: FluidViewerTextException) {
        if (e.failure != FluidViewerTextFailure.NoText) throw e
      } finally {
        runCatching { source.close() }
      }
    }
    ocr ?: throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    return pdf(ocr, pages, maxChars, language = language)
  }

  /**
   * Il testo di un PDF per Aria, dalle pagine di [source] (il testo vero di F8.31, o «Leggi testo»): solo le [pages]
   * scelte (di serie tutte), ognuna col suo segno («[Pagina 41]»), al piu' [maxChars]. [sensitive] rifiuta subito.
   * Senza testo in nessuna pagina: [FluidViewerTextFailure.NoText] (il tasto propone «Leggi testo»).
   */
  suspend fun pdf(source: FluidPdfTextSource, pages: IntRange? = null, maxChars: Int, sensitive: Boolean = false, language: String = "it"): FluidViewerTextResult {
    if (sensitive) throw FluidViewerTextException(FluidViewerTextFailure.Sensitive)
    require(maxChars > 0) { "maxChars deve essere positivo" }
    val count = source.pageCount
    if (count <= 0) throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    val range = (pages ?: 1..count).let { maxOf(1, it.first)..minOf(count, it.last) }
    if (range.isEmpty()) throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    val out = Capped(maxChars)
    var any = false
    var last = range.first
    for (page in range) {
      // Passato il tetto non si leggono altre pagine (un PDF di 500 pagine non si legge tutto per niente): [pages]
      // diventa l'intervallo letto davvero e [FluidViewerTextResult.totalChars] null.
      if (out.full) break
      val text = source.pageText(page)?.trim()?.takeIf { it.isNotEmpty() }
      if (text != null) any = true
      if (page != range.first) out.append("\n\n")
      out.append(pageMark(page, language))
      out.append("\n")
      if (text != null) out.append(normalize(text))
      last = page
    }
    if (!any) throw FluidViewerTextException(FluidViewerTextFailure.NoText)
    return out.result(pages = range.first..last, pageCount = count, stoppedEarly = last < range.last)
  }

  /**
   * R6-C2 · Il testo vero di [real] pagina per pagina, e per una pagina senza testo quello di «Leggi testo» ([ocr]). Si
   * chiude solo [real]: [ocr] e' del visore, che lo tiene.
   */
  private class FilledByOcr(private val real: FluidPdfTextSource, private val ocr: FluidPdfTextSource) : FluidPdfTextSource {
    override val pageCount: Int get() = real.pageCount

    override suspend fun pageText(page: Int): String? =
      real.pageText(page)?.takeIf { it.isNotBlank() } ?: if (page <= ocr.pageCount) ocr.pageText(page) else null

    override fun close() = real.close()
  }

  /** Legge [input] fino a [max] byte; oltre, il file e' troppo grande anche come sorgente. */
  internal fun readCapped(input: InputStream, max: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
      val n = input.read(buffer)
      if (n < 0) break
      total += n
      if (total > max) throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "la sorgente supera ${max / (1024 * 1024)} MB")
      out.write(buffer, 0, n)
    }
    return out.toByteArray()
  }

  /** A capo unici, niente caratteri di controllo (tranne a capo e tabulazione), spazi in fondo alle righe tolti. */
  fun normalize(text: String): String =
    text.replace("\r\n", "\n").replace('\r', '\n')
      .replace(Regex("[\\p{Cc}&&[^\\n\\t]]"), "")
      .lines().joinToString("\n") { it.trimEnd() }
      .replace(Regex("\\n{4,}"), "\n\n\n")
      .trim()

  /** Un testo che cresce fino a un tetto: dopo, conta soltanto. */
  class Capped(private val max: Int) {
    private val sb = StringBuilder()
    var total = 0
      private set

    fun append(text: String) {
      total += text.length
      val room = max - sb.length
      if (room > 0) sb.append(if (text.length <= room) text else text.substring(0, room))
    }

    /** Vero quando il testo ha gia' passato il tetto: quello che segue non entra piu'. */
    val full: Boolean get() = total > max

    fun result(pages: IntRange? = null, pageCount: Int? = null, stoppedEarly: Boolean = false): FluidViewerTextResult {
      val truncated = total > max
      val text = if (truncated) sb.toString().trimEnd() else sb.toString()
      return FluidViewerTextResult(text, if (stoppedEarly) null else total, truncated || stoppedEarly, pages, pageCount)
    }
  }

  // ── la famiglia «testo» ─────────────────────────────────────────────────────────────────────────────────────

  /**
   * Testo, codice, Markdown, JSON, CSV, XML…: decodificato col decodificatore dei visori ([FluidTextDecoder]: il BOM,
   * il charset dichiarato, la stima, UTF-16 e Latin-1 compresi) e mandato in UTF-8.
   */
  object TextFamily : FluidViewerTextExtractor {
    private val TextApplications = setOf(
      "application/json", "application/xml", "application/javascript", "application/x-javascript", "application/x-yaml",
      "application/yaml", "application/toml", "application/x-sh", "application/sql", "application/csv", "application/ld+json",
    )
    private val TextExtensions = setOf(
      "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml", "toml", "ini", "log", "kt", "kts", "java", "py", "js",
      "ts", "c", "h", "cpp", "cs", "go", "rs", "swift", "rb", "php", "sh", "sql", "html", "htm", "css", "gradle", "properties", "srt", "vtt",
    )

    override fun accepts(mime: String, extension: String): Boolean =
      (mime.startsWith("text/") && mime != "text/rtf") || mime in TextApplications || mime.endsWith("+json") || mime.endsWith("+xml") ||
        (mime.isEmpty() || mime == "application/octet-stream") && extension in TextExtensions

    override fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult {
      val doc = FluidTextDecoder.decode(bytes, bytes.size, truncated = false, fileName = "f.$extension", mimeType = mime, limitBytes = maxOf(bytes.size, 1), maxLineChars = Int.MAX_VALUE)
        ?: throw FluidViewerTextException(FluidViewerTextFailure.Unsupported, "non e' testo")
      val out = Capped(maxChars)
      out.append(normalize(doc.lines.joinToString("\n")))
      return out.result()
    }
  }

  // ── la mail (EML) ───────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Una mail `message/rfc822`: da, a, data, oggetto e il testo (la parte `text/plain`, o quella HTML senza i tag). Gli
   * allegati della mail no (§ 5.2).
   */
  object Eml : FluidViewerTextExtractor {
    override fun accepts(mime: String, extension: String): Boolean = mime == "message/rfc822" || extension == "eml"

    override fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult {
      val raw = String(bytes, Charsets.ISO_8859_1)
      val (headers, body) = split(raw)
      val out = Capped(maxChars)
      for ((key, label) in listOf("from" to "Da", "to" to "A", "date" to "Data", "subject" to "Oggetto")) {
        headers[key]?.let { out.append("$label: ${decodeWords(it)}\n") }
      }
      val text = bodyText(headers, body) ?: ""
      out.append("\n")
      out.append(normalize(text))
      return out.result()
    }

    private fun split(raw: String): Pair<Map<String, String>, String> {
      val normalized = raw.replace("\r\n", "\n")
      val end = normalized.indexOf("\n\n").let { if (it < 0) normalized.length else it }
      val head = normalized.substring(0, end)
      val body = if (end < normalized.length) normalized.substring(end + 2) else ""
      val headers = LinkedHashMap<String, String>()
      var lastKey: String? = null
      for (line in head.lines()) {
        if ((line.startsWith(" ") || line.startsWith("\t")) && lastKey != null) {
          headers[lastKey] = headers[lastKey] + " " + line.trim()
          continue
        }
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
        lastKey = key
        if (key !in headers) headers[key] = line.substring(colon + 1).trim()
      }
      return headers to body
    }

    private fun param(value: String, name: String): String? =
      Regex("(?i)$name\\s*=\\s*\"?([^\";]+)\"?").find(value)?.groupValues?.get(1)?.trim()

    /** Il testo di un corpo con le sue intestazioni: la prima parte `text/plain`, o quella HTML senza tag. */
    private fun bodyText(headers: Map<String, String>, body: String, depth: Int = 0): String? {
      if (depth > 5) return null
      val type = headers["content-type"]?.lowercase(Locale.ROOT) ?: "text/plain"
      if (type.startsWith("multipart/")) {
        val boundary = headers["content-type"]?.let { param(it, "boundary") } ?: return null
        val parts = body.split("--$boundary").drop(1).filter { !it.startsWith("--") }
        val decoded = parts.map { part -> split(part.trimStart('\n')) }
        decoded.firstOrNull { (h, _) -> (h["content-type"] ?: "text/plain").lowercase(Locale.ROOT).startsWith("text/plain") && !attachment(h) }
          ?.let { (h, b) -> return bodyText(h, b, depth + 1) }
        decoded.firstOrNull { (h, _) -> (h["content-type"] ?: "").lowercase(Locale.ROOT).startsWith("multipart/") }
          ?.let { (h, b) -> bodyText(h, b, depth + 1)?.let { return it } }
        decoded.firstOrNull { (h, _) -> (h["content-type"] ?: "").lowercase(Locale.ROOT).startsWith("text/html") && !attachment(h) }
          ?.let { (h, b) -> return bodyText(h, b, depth + 1) }
        return null
      }
      if (!type.startsWith("text/")) return null
      val charset = headers["content-type"]?.let { param(it, "charset") }?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
      val encoding = headers["content-transfer-encoding"]?.trim()?.lowercase(Locale.ROOT)
      val data: ByteArray = when (encoding) {
        "base64" -> runCatching { Base64.getMimeDecoder().decode(body.trim()) }.getOrElse { body.toByteArray(Charsets.ISO_8859_1) }
        "quoted-printable" -> quotedPrintable(body)
        else -> body.toByteArray(Charsets.ISO_8859_1)
      }
      val text = String(data, charset)
      return if (type.startsWith("text/html")) stripHtml(text) else text
    }

    private fun attachment(h: Map<String, String>): Boolean = h["content-disposition"]?.lowercase(Locale.ROOT)?.startsWith("attachment") == true

    private fun quotedPrintable(text: String): ByteArray {
      val out = ByteArrayOutputStream()
      var i = 0
      val s = text.replace("=\n", "")
      while (i < s.length) {
        val c = s[i]
        if (c == '=' && i + 2 < s.length) {
          val hex = s.substring(i + 1, minOf(i + 3, s.length))
          val v = hex.toIntOrNull(16)
          if (v != null && hex.length == 2) { out.write(v); i += 3; continue }
        }
        out.write(c.code and 0xFF)
        i++
      }
      return out.toByteArray()
    }

    /** Le parole codificate delle intestazioni (RFC 2047): `=?UTF-8?B?…?=` e `=?…?Q?…?=`. */
    internal fun decodeWords(value: String): String = Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=").replace(value.replace(Regex("\\?=\\s+=\\?"), "?==?")) { m ->
      val charset = runCatching { charset(m.groupValues[1]) }.getOrDefault(Charsets.UTF_8)
      val data = if (m.groupValues[2].equals("b", ignoreCase = true)) {
        runCatching { Base64.getDecoder().decode(m.groupValues[3]) }.getOrDefault(ByteArray(0))
      } else {
        quotedPrintable(m.groupValues[3].replace('_', ' '))
      }
      String(data, charset)
    }

    private fun stripHtml(html: String): String =
      html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), "")
        .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</h[1-6]>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .let { FluidViewerTextHtml.entities(it) }
  }
}

/** Le entita' HTML piu' comuni, per il testo di una pagina o di una mail HTML. */
object FluidViewerTextHtml {
  private val Named = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "egrave" to "è", "eacute" to "é", "agrave" to "à", "ograve" to "ò", "ugrave" to "ù", "igrave" to "ì", "laquo" to "«", "raquo" to "»", "hellip" to "…", "ndash" to "–", "mdash" to "—", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "euro" to "€")

  fun entities(text: String): String = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").replace(text) { m ->
    val code = m.groupValues[1]
    when {
      code.startsWith("#x") || code.startsWith("#X") -> code.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
      code.startsWith("#") -> code.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
      else -> Named[code.lowercase(Locale.ROOT)] ?: m.value
    }
  }

  /** Il testo di un XHTML (un capitolo di un EPUB): senza tag, coi paragrafi a capo. */
  fun text(html: String): String =
    entities(
      html.replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), "")
        .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</h[1-6]>|</tr>"), "\n")
        .replace(Regex("(?i)</t[dh]>"), "\t")
        .replace(Regex("<[^>]+>"), ""),
    )
}
