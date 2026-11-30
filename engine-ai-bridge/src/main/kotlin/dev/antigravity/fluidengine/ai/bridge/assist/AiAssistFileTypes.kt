package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.Locale

/**
 * La matrice dei tipi della versione 1 (§ 5.2 della bozza): quali file hanno una forma testo, quali sono foto, quali
 * sono della famiglia «testo» (che va **sempre** come testo in UTF-8), e il riconoscimento del tipo vero **dai primi
 * byte**, che PampAI usa per non credere al tipo dichiarato.
 */
object AiAssistFileTypes {
  const val Pdf = "application/pdf"
  const val Jpeg = "image/jpeg"
  const val Png = "image/png"
  const val Webp = "image/webp"
  const val Heic = "image/heic"
  const val Heif = "image/heif"
  const val Docx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
  const val Xlsx = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
  const val Pptx = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
  const val Odt = "application/vnd.oasis.opendocument.text"
  const val Ods = "application/vnd.oasis.opendocument.spreadsheet"
  const val Odp = "application/vnd.oasis.opendocument.presentation"
  const val Rtf = "application/rtf"
  const val RtfText = "text/rtf"
  const val Epub = "application/epub+zip"
  const val Eml = "message/rfc822"

  /** Le foto della versione 1 (le altre, AVIF, RAW, TIFF, PSD, SVG, sono per dopo: § 25). */
  val Photos: Set<String> = setOf(Jpeg, Png, Webp, Heic, Heif)

  /** I documenti che hanno una forma testo estratta dall'app (oltre alla famiglia «testo»). */
  val Documents: Set<String> = setOf(Pdf, Docx, Xlsx, Pptx, Odt, Ods, Odp, Rtf, RtfText, Epub, Eml)

  /** I MIME `application/…` della famiglia «testo» (con i `text/…` e i suffissi `+json` e `+xml`). */
  private val TextApplications: Set<String> = setOf(
    "application/json", "application/xml", "application/javascript", "application/x-javascript", "application/ecmascript",
    "application/x-yaml", "application/yaml", "application/toml", "application/x-sh", "application/x-python",
    "application/sql", "application/graphql", "application/x-httpd-php", "application/x-tex", "application/csv",
    "application/ld+json", "application/x-ndjson",
  )

  /** Il MIME senza parametri, minuscolo: `Text/Plain; charset=utf-8` → `text/plain`. */
  fun baseMime(mime: String): String = mime.substringBefore(';').trim().lowercase(Locale.ROOT)

  fun isPdf(mime: String): Boolean = baseMime(mime) == Pdf

  fun isPhoto(mime: String): Boolean = baseMime(mime) in Photos

  internal fun isHeif(base: String): Boolean = base == Heic || base == Heif

  /** La famiglia «testo» (testo, codice, Markdown, JSON, CSV, XML…): va sempre come testo in UTF-8. */
  fun isTextFamily(mime: String): Boolean {
    val m = baseMime(mime)
    if (m == RtfText) return false
    return m.startsWith("text/") || m in TextApplications || m.endsWith("+json") || m.endsWith("+xml")
  }

  /** Il tipo ha una forma testo (un documento della tabella, o la famiglia «testo»)? */
  fun hasTextForm(mime: String): Boolean = isTextFamily(mime) || baseMime(mime) in Documents

  /** Il tipo vero riconosciuto dai primi byte. */
  enum class Sniffed { Pdf, Jpeg, Png, Webp, Heif, Zip, Unknown }

  /**
   * Il tipo dai primi byte ([head], almeno i primi 32 se ci sono): PDF (`%PDF-` nei primi 1024 byte, come li cerca
   * Acrobat), JPEG, PNG, WebP, HEIC/HEIF (`ftyp` con una marca HEIF) e ZIP (i documenti Office, OpenDocument, EPUB).
   */
  fun sniff(head: ByteArray, length: Int = head.size): Sniffed {
    val n = minOf(length, head.size)
    fun at(i: Int) = if (i < n) head[i].toInt() and 0xFF else -1
    fun ascii(from: Int, text: String) = text.indices.all { at(from + it) == text[it].code }
    if (n >= 3 && at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF) return Sniffed.Jpeg
    if (n >= 8 && at(0) == 0x89 && ascii(1, "PNG") && at(4) == 0x0D && at(5) == 0x0A && at(6) == 0x1A && at(7) == 0x0A) return Sniffed.Png
    if (n >= 12 && ascii(0, "RIFF") && ascii(8, "WEBP")) return Sniffed.Webp
    if (n >= 12 && ascii(4, "ftyp")) {
      val brand = String(CharArray(4) { (at(8 + it).takeIf { c -> c >= 0 } ?: 0).toChar() })
      if (brand in HeifBrands) return Sniffed.Heif
    }
    if (n >= 4 && at(0) == 0x50 && at(1) == 0x4B && at(2) == 0x03 && at(3) == 0x04) return Sniffed.Zip
    val window = minOf(n, 1024)
    for (i in 0..(window - 5).coerceAtLeast(-1)) if (ascii(i, "%PDF-")) return Sniffed.Pdf
    return Sniffed.Unknown
  }

  private val HeifBrands = setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "heif")

  /** I primi byte vanno d'accordo col tipo dichiarato [mime] di un originale? */
  fun matches(mime: String, sniffed: Sniffed): Boolean = when (baseMime(mime)) {
    Pdf -> sniffed == Sniffed.Pdf
    Jpeg -> sniffed == Sniffed.Jpeg
    Png -> sniffed == Sniffed.Png
    Webp -> sniffed == Sniffed.Webp
    Heic, Heif -> sniffed == Sniffed.Heif
    Docx, Xlsx, Pptx, Odt, Ods, Odp, Epub -> sniffed == Sniffed.Zip
    else -> false
  }
}

/** La scelta della forma (§ 4.3, § 5.2, § 5.3, § 6): Kotlin puro, provato riga per riga. */
internal object AiAssistFilePlanner {

  fun plan(caps: AiAssistFileCapabilities, file: AiAssistFileInfo, viewedPage: Int): AiAssistFilePlan {
    val base = AiAssistFilePlan(form = null, size = file.size, cost = caps.cost, keepDays = caps.keepDays)
    // La cartella sicura non va mai ad Aria, ne' l'originale ne' il testo (22.4).
    if (file.sensitive) return base.copy(error = AiAssistError(AiAssistError.FileSensitive))
    val mime = AiAssistFileTypes.baseMime(file.type)
    val pdf = AiAssistFileTypes.isPdf(mime)

    // La famiglia «testo» va sempre come testo in UTF-8: la conversione la fa l'app.
    if (AiAssistFileTypes.isTextFamily(mime)) return text(caps, file, viewedPage, base, pdf = false)

    val original = caps.original.type(mime)
    if (original != null) {
      val tooBig = file.size != null && file.size > caps.original.maxBytes
      if (!tooBig) {
        if (pdf && original.pages != null && file.pageCount != null && file.pageCount > original.pages) {
          return base.copy(
            form = AiAssistFileForm.Original,
            pages = AiAssistPageRange.around(viewedPage, original.pages, file.pageCount),
            pageLimit = original.pages,
          )
        }
        return base.copy(
          form = AiAssistFileForm.Original,
          pages = if (pdf && file.pageCount != null) AiAssistPageRange(1, file.pageCount, file.pageCount) else null,
          pageLimit = if (pdf) original.pages else null,
        )
      }
      // Troppo grande come originale: il testo al posto dell'originale, se c'e' (§ 12).
      if (AiAssistFileTypes.hasTextForm(mime) && file.hasText != false) return text(caps, file, viewedPage, base, pdf)
      return base.copy(error = AiAssistError(AiAssistError.FileTooLarge, maxBytes = caps.original.maxBytes))
    }

    if (AiAssistFileTypes.hasTextForm(mime)) {
      // Un PDF scansito senza testo con un modello che legge solo testo: il tasto lo dice prima (§ 5.2).
      if (file.hasText == false) return base.copy(error = AiAssistError(AiAssistError.FileNoText))
      return text(caps, file, viewedPage, base, pdf)
    }
    if (AiAssistFileTypes.isPhoto(mime)) return base.copy(error = AiAssistError(AiAssistError.FileNoReader))
    return base.copy(error = AiAssistError(AiAssistError.FileUnsupported))
  }

  private fun text(caps: AiAssistFileCapabilities, file: AiAssistFileInfo, viewedPage: Int, base: AiAssistFilePlan, pdf: Boolean): AiAssistFilePlan {
    val limit = caps.text.pages
    val pages = if (pdf && file.pageCount != null) {
      if (file.pageCount > limit) AiAssistPageRange.around(viewedPage, limit, file.pageCount) else AiAssistPageRange(1, file.pageCount, file.pageCount)
    } else {
      null
    }
    return base.copy(form = AiAssistFileForm.Text, pages = pages, pageLimit = if (pdf) limit else null, textChars = caps.text.chars)
  }
}
