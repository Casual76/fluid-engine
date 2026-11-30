package dev.antigravity.fluidengine.viewer.pdf

import androidx.compose.runtime.Immutable
import java.util.Calendar
import java.util.TimeZone

/**
 * F8.31 · Le proprietà di un PDF, come le mostra «Informazioni» di Anteprima: i metadati del documento (titolo, autore,
 * oggetto, parole chiave, l'app che l'ha creato e quella che l'ha prodotto, le date), le pagine, la versione del formato e
 * la cifratura. I metadati sono quelli che il file dichiara (`null` se mancano): niente si inventa. Le date sono millisecondi
 * dall'epoca, già con il fuso che il file scrive.
 *
 * [encrypted] è vero per un PDF cifrato, anche quando si apre senza password (solo le restrizioni del proprietario);
 * [passwordProtected] è vero quando serve una password per aprirlo.
 */
@Immutable
data class FluidPdfProperties(
  val pageCount: Int,
  val version: String? = null,
  val title: String? = null,
  val author: String? = null,
  val subject: String? = null,
  val keywords: String? = null,
  val creator: String? = null,
  val producer: String? = null,
  val createdAtMillis: Long? = null,
  val modifiedAtMillis: Long? = null,
  val encrypted: Boolean = false,
  val passwordProtected: Boolean = false,
)

/**
 * F8.31 · Il testo di un PDF per l'app (per Aria): le pagine in ordine, separate da una riga vuota, fino al tetto. [truncated]
 * dice se il documento continuava oltre il tetto ([pagesRead] pagine lette di [pageCount]). Una pagina scansita non ha
 * testo: per quella serve «Leggi testo» (`engine-viewer-ocr`).
 */
@Immutable
data class FluidPdfText(
  val text: String,
  val pagesRead: Int,
  val pageCount: Int,
  val truncated: Boolean,
)

/** Le date dei PDF: `D:AAAAMMGGhhmmss` con il fuso (`Z`, `+01'00'`, `-0500`), e i pezzi in coda facoltativi. */
internal object PdfDates {
  private val Pattern = Regex("""^(?:D:)?(\d{4})(\d{2})?(\d{2})?(\d{2})?(\d{2})?(\d{2})?\s*(?:([Zz+\-])\s*(\d{2})?'?\s*(\d{2})?'?)?""")

  /** I millisecondi della data [value], o `null` se non è una data dei PDF. Senza fuso vale l'ora universale. */
  fun parse(value: String?): Long? {
    val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val m = Pattern.find(text) ?: return null
    val g = m.groupValues
    val year = g[1].toInt()
    val month = g[2].ifEmpty { "01" }.toInt()
    val day = g[3].ifEmpty { "01" }.toInt()
    val hour = g[4].ifEmpty { "00" }.toInt()
    val minute = g[5].ifEmpty { "00" }.toInt()
    val second = g[6].ifEmpty { "00" }.toInt()
    if (month !in 1..12 || day !in 1..31 || hour > 23 || minute > 59 || second > 60) return null
    val sign = g[7]
    val offsetMinutes = when (sign) {
      "+", "-" -> (g[8].ifEmpty { "0" }.toInt() * 60 + g[9].ifEmpty { "0" }.toInt()) * (if (sign == "-") -1 else 1)
      else -> 0
    }
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      clear()
      isLenient = false
      set(year, month - 1, day, hour, minute, second.coerceAtMost(59))
    }
    return try {
      calendar.timeInMillis - offsetMinutes * 60_000L
    } catch (_: IllegalArgumentException) {
      null
    }
  }
}

/**
 * Quello che si legge dai byte del file senza il motore: la versione nella testata (`%PDF-1.7`, entro il primo KB) e se
 * l'ultimo trailer, o il dizionario dell'ultima tabella in flusso, ha la chiave `/Encrypt`. Puro e senza Android: lo usa il
 * processo isolato sui byte che riceve.
 */
internal object PdfFileFacts {
  private val Header = Regex("""%PDF-(\d\.\d)""")

  /** La versione dalla testata ([head], i primi byte del file), «1.7»; `null` se non c'è. */
  fun version(head: ByteArray): String? =
    Header.find(String(head, 0, minOf(head.size, 1024), Charsets.ISO_8859_1))?.groupValues?.get(1)

  /**
   * Vero se la coda del file ([tail], gli ultimi byte) dichiara una cifratura: la chiave `/Encrypt` nel dizionario del
   * trailer (`trailer << … >>`) o in quello della tabella dei riferimenti in flusso (`/Type /XRef`) che precede
   * `startxref`. Una parola `/Encrypt` fuori da quei dizionari non conta.
   */
  fun encrypted(tail: ByteArray): Boolean {
    val text = String(tail, Charsets.ISO_8859_1)
    val end = text.lastIndexOf("startxref").takeIf { it >= 0 } ?: text.length
    val before = text.substring(0, end)
    val trailer = before.lastIndexOf("trailer")
    if (trailer >= 0) {
      dictionaryAt(before, before.indexOf("<<", trailer))?.let { if (hasEncrypt(it)) return true }
    }
    // Una tabella in flusso: il dizionario dell'ultimo oggetto con /Type /XRef prima di startxref.
    var search = before.length
    while (search > 0) {
      val xref = before.lastIndexOf("/XRef", search - 1)
      if (xref < 0) break
      val open = before.lastIndexOf("<<", xref)
      if (open < 0) break
      val dictionary = dictionaryAt(before, open)
      if (dictionary != null && Regex("""/Type\s*/XRef\b""").containsMatchIn(dictionary)) return hasEncrypt(dictionary)
      search = xref
    }
    return false
  }

  private fun hasEncrypt(dictionary: String): Boolean = Regex("""/Encrypt\b""").containsMatchIn(dictionary)

  /** Il dizionario che si apre in [start] (`<<`), coi dizionari annidati, fino al suo `>>`; `null` se non si chiude. */
  private fun dictionaryAt(text: String, start: Int): String? {
    if (start < 0 || !text.startsWith("<<", start)) return null
    var depth = 0
    var i = start
    while (i < text.length - 1) {
      when {
        text.startsWith("<<", i) -> { depth++; i += 2 }
        text.startsWith(">>", i) -> {
          depth--
          i += 2
          if (depth == 0) return text.substring(start, i)
        }
        else -> i++
      }
    }
    return null
  }
}
