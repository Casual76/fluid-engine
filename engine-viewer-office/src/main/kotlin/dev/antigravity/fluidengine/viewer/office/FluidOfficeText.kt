package dev.antigravity.fluidengine.viewer.office

import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextExtractor
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import dev.antigravity.fluidengine.viewer.FluidViewerTextHtml
import dev.antigravity.fluidengine.viewer.FluidViewerTextResult
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * F9.13 · Il testo per Aria di Word, fogli, presentazioni, OpenDocument e RTF (§ 5.2 della bozza di F9.13), letto
 * dall'XML del pacchetto senza disegnare niente (niente Android: si prova sul PC). Word e OpenDocument testo: i paragrafi
 * in ordine, le tabelle con le tabulazioni. Fogli: un foglio dopo l'altro, le righe con le tabulazioni. Presentazioni:
 * una diapositiva dopo l'altra, con le note. Si ferma al tetto e lo dice.
 */
object FluidOfficeText : FluidViewerTextExtractor {

  private val Mimes = mapOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
    "application/vnd.oasis.opendocument.text" to "odt",
    "application/vnd.oasis.opendocument.spreadsheet" to "ods",
    "application/vnd.oasis.opendocument.presentation" to "odp",
    "application/rtf" to "rtf",
    "text/rtf" to "rtf",
  )

  /** Il tetto delle parti lette di un pacchetto, come i visori (una bomba ZIP non passa). */
  private const val MaxPartBytes = 64L * 1024 * 1024
  private const val MaxParts = 8_192

  override fun accepts(mime: String, extension: String): Boolean = mime in Mimes || extension in Mimes.values

  private fun kind(mime: String, extension: String): String = Mimes[mime.substringBefore(';').trim().lowercase(Locale.ROOT)] ?: extension

  override fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult {
    val text = when (val kind = kind(mime, extension)) {
      "rtf" -> rtf(String(bytes, Charsets.ISO_8859_1))
      else -> {
        val parts = unzip(bytes)
        when (kind) {
          "docx" -> word(parts["word/document.xml"] ?: damaged())
          "xlsx" -> sheets(parts)
          "pptx" -> slides(parts)
          "odt" -> odfText(parts["content.xml"] ?: damaged())
          "ods" -> odfSheets(parts["content.xml"] ?: damaged())
          "odp" -> odfSlides(parts["content.xml"] ?: damaged())
          else -> throw FluidViewerTextException(FluidViewerTextFailure.Unsupported)
        }
      }
    }
    val out = FluidViewerText.Capped(maxChars)
    out.append(FluidViewerText.normalize(text))
    return out.result()
  }

  private fun damaged(): Nothing = throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "parte mancante")

  /** Le parti XML del pacchetto (solo quelle che servono al testo), coi tetti. Protetto con password: Damaged. */
  private fun unzip(bytes: ByteArray): Map<String, String> {
    val parts = HashMap<String, String>()
    var count = 0
    var total = 0L
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
      while (true) {
        val entry = zip.nextEntry ?: break
        if (++count > MaxParts) throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "troppe parti")
        val name = entry.name.replace('\\', '/').trimStart('/')
        if (!name.endsWith(".xml") && !name.endsWith(".rels")) continue
        val data = zip.readBytes()
        total += data.size
        if (total > MaxPartBytes) throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "parti troppo grandi")
        parts[name] = String(data, Charsets.UTF_8)
      }
    }
    if (parts.isEmpty()) throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "non e' un pacchetto Office")
    if ("META-INF/manifest.xml" in parts && parts["META-INF/manifest.xml"]!!.contains("encryption-data")) {
      throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "protetto con password")
    }
    return parts
  }

  /** L'XML senza gli a capo e le tabulazioni della sua impaginazione. */
  private fun flat(xml: String): String = xml.replace("\r", "").replace("\n", "").replace("\t", "")

  private fun text(xml: String): String = FluidViewerTextHtml.entities(xml.replace(Regex("<[^>]+>"), ""))

  /** Word: `<w:p>` a capo, `<w:t>` il testo, `<w:tab/>` e le celle con le tabulazioni, `<w:br/>` a capo. */
  internal fun word(xml: String): String {
    // Gli a capo e le tabulazioni dell'XML non sono testo: il testo sta nei w:t, i segni li mettono i tag.
    val body = flat(xml.substringAfter("<w:body", xml))
    val marked = body
      .replace(Regex("<w:tab\\b[^>]*/>"), "\t")
      .replace(Regex("<w:br\\b[^>]*/>|<w:cr\\b[^>]*/>"), "\n")
      .replace(Regex("</w:p></w:tc>"), "</w:tc>")
      .replace(Regex("</w:tc>"), "\t")
      .replace(Regex("</w:tr>"), "\n")
      .replace(Regex("</w:p>"), "\n")
      .replace(Regex("<w:delText\\b[^>]*>.*?</w:delText>", RegexOption.DOT_MATCHES_ALL), "")
      .replace(Regex("<w:instrText\\b[^>]*>.*?</w:instrText>", RegexOption.DOT_MATCHES_ALL), "")
    val kept = Regex("<w:t\\b[^>]*>(.*?)</w:t>|([\\t\\n])", RegexOption.DOT_MATCHES_ALL).findAll(marked).joinToString("") { m ->
      m.groupValues[1].ifEmpty { m.groupValues[2] }
    }
    return FluidViewerTextHtml.entities(kept).replace(Regex("\\t+\\n"), "\n")
  }

  private fun rels(xml: String?): Map<String, String> = xml?.let {
    Regex("<Relationship\\b[^>]*?Id=\"([^\"]+)\"[^>]*?Target=\"([^\"]+)\"").findAll(it).associate { m -> m.groupValues[1] to m.groupValues[2] } +
      Regex("<Relationship\\b[^>]*?Target=\"([^\"]+)\"[^>]*?Id=\"([^\"]+)\"").findAll(it).associate { m -> m.groupValues[2] to m.groupValues[1] }
  }.orEmpty()

  private fun resolve(base: String, target: String): String {
    if (target.startsWith("/")) return target.trimStart('/')
    val parts = base.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }.toMutableList()
    for (seg in target.split('/')) {
      when (seg) {
        "..", "" -> if (seg == ".." && parts.isNotEmpty()) parts.removeAt(parts.size - 1)
        "." -> Unit
        else -> parts += seg
      }
    }
    return parts.joinToString("/")
  }

  /** Fogli: i nomi in ordine da `workbook.xml`, le celle con le stringhe condivise, le righe con le tabulazioni. */
  private fun sheets(parts: Map<String, String>): String = buildString {
    val out = this
    val workbook = parts["xl/workbook.xml"] ?: damaged()
    val wbRels = rels(parts["xl/_rels/workbook.xml.rels"])
    val shared = parts["xl/sharedStrings.xml"]?.let { s ->
      Regex("<si\\b[^>]*>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(s).map { m ->
        Regex("<t\\b[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(m.groupValues[1]).joinToString("") { FluidViewerTextHtml.entities(it.groupValues[1]) }
      }.toList()
    }.orEmpty()
    val sheets = Regex("<sheet\\b([^>]*)/?>").findAll(workbook).mapNotNull { m ->
      val attrs = m.groupValues[1]
      val name = Regex("name=\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)?.let { FluidViewerTextHtml.entities(it) } ?: return@mapNotNull null
      val rid = Regex("r:id=\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)
      val target = rid?.let { wbRels[it] }?.let { resolve("xl/workbook.xml", it) }
      name to target
    }.toList()
    sheets.forEachIndexed { index, (name, path) ->
      if (index > 0) out.append("\n")
      out.append("# $name\n")
      val xml = path?.let { parts[it] } ?: return@forEachIndexed
      // Le righe e le celle vuote scritte chiuse (`<c r="B2"/>`) non hanno testo: via, prima di cercare le altre.
      val rows = xml.replace(Regex("<row\\b[^>]*/>"), "").replace(Regex("<c\\b[^>]*/>"), "")
      Regex("<row\\b[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(rows).forEach { row ->
        val cells = sortedMapOf<Int, String>()
        Regex("<c\\b([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).forEach { c ->
          val attrs = c.groupValues[1]
          val ref = Regex("r=\"([A-Z]+)\\d+\"").find(attrs)?.groupValues?.get(1)
          val col = ref?.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) }?.minus(1) ?: cells.size
          val type = Regex("t=\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)
          val inner = c.groupValues[2]
          val value = when (type) {
            "s" -> Regex("<v>(\\d+)</v>").find(inner)?.groupValues?.get(1)?.toIntOrNull()?.let { shared.getOrNull(it) }
            "inlineStr" -> Regex("<t\\b[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(inner).joinToString("") { it.groupValues[1] }
            else -> Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
          }?.let { FluidViewerTextHtml.entities(it) }
          if (!value.isNullOrEmpty()) cells[col] = value.replace('\t', ' ').replace('\n', ' ')
        }
        if (cells.isEmpty()) return@forEach
        val last = cells.lastKey()
        out.append((0..last).joinToString("\t") { cells[it].orEmpty() } + "\n")
      }
    }
  }

  /** Presentazioni: le diapositive nell'ordine di `presentation.xml`, i paragrafi, poi le note del relatore. */
  private fun slides(parts: Map<String, String>): String = buildString {
    val out = this
    val presentation = parts["ppt/presentation.xml"] ?: damaged()
    val pRels = rels(parts["ppt/_rels/presentation.xml.rels"])
    val order = Regex("<p:sldId\\b[^>]*r:id=\"([^\"]+)\"").findAll(presentation).mapNotNull { pRels[it.groupValues[1]]?.let { t -> resolve("ppt/presentation.xml", t) } }.toList()
    order.forEachIndexed { index, path ->
      if (index > 0) out.append("\n\n")
      out.append("# ${index + 1}\n")
      parts[path]?.let { out.append(FluidViewerText.normalize(drawing(it))) }
      val slideRels = rels(parts[path.substringBeforeLast('/') + "/_rels/" + path.substringAfterLast('/') + ".rels"])
      val notes = slideRels.values.firstOrNull { "notesSlide" in it }?.let { parts[resolve(path, it)] }
      notes?.let { n ->
        val text = FluidViewerText.normalize(drawing(n)).lines().filter { it.isNotBlank() && it.trim().toIntOrNull() == null }.joinToString("\n")
        if (text.isNotBlank()) out.append("\nNote: $text")
      }
    }
  }

  /** Il testo di una diapositiva: `<a:p>` a capo, `<a:t>` il testo. */
  private fun drawing(xml: String): String {
    val marked = flat(xml).replace(Regex("</a:p>"), "\n").replace(Regex("<a:br\\b[^>]*/>"), "\n")
    return FluidViewerTextHtml.entities(Regex("<a:t>(.*?)</a:t>|(\\n)", RegexOption.DOT_MATCHES_ALL).findAll(marked).joinToString("") { it.groupValues[1].ifEmpty { it.groupValues[2] } })
  }

  /** OpenDocument testo: i paragrafi e i titoli, le celle delle tabelle con le tabulazioni. */
  internal fun odfText(xml: String): String {
    val body = flat(xml.indexOf("<office:body").let { at -> if (at < 0) xml else xml.substring(xml.indexOf(">", at) + 1) })
    val marked = body
      .replace(Regex("<text:tab\\b[^>]*/>"), "\t")
      .replace(Regex("<text:line-break\\b[^>]*/>"), "\n")
      .replace(Regex("<text:s\\b[^>]*/>"), " ")
      .replace(Regex("</text:p></table:table-cell>"), "</table:table-cell>")
      .replace(Regex("</table:table-cell>"), "\t")
      .replace(Regex("</table:table-row>|</text:p>|</text:h>"), "\n")
    return text(marked).replace(Regex("\\t+\\n"), "\n")
  }

  private fun odfSheets(xml: String): String = buildString {
    val out = this
    Regex("<table:table\\b([^>]*)>(.*?)</table:table>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEachIndexed { index, t ->
      if (index > 0) out.append("\n\n")
      val name = Regex("table:name=\"([^\"]*)\"").find(t.groupValues[1])?.groupValues?.get(1) ?: "${index + 1}"
      out.append("# ${FluidViewerTextHtml.entities(name)}\n")
      out.append(FluidViewerText.normalize(odfText(t.groupValues[2]).lines().filter { it.isNotBlank() }.joinToString("\n")))
    }
  }

  private fun odfSlides(xml: String): String = buildString {
    val out = this
    Regex("<draw:page\\b[^>]*>(.*?)</draw:page>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEachIndexed { index, page ->
      if (index > 0) out.append("\n\n")
      out.append("# ${index + 1}\n")
      val inner = page.groupValues[1]
      val notes = Regex("<presentation:notes\\b[^>]*>(.*?)</presentation:notes>", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
      val slide = if (notes != null) inner.replace(notes, "") else inner
      out.append(FluidViewerText.normalize(odfText(slide)))
      notes?.let { n -> FluidViewerText.normalize(odfText(n)).takeIf { it.isNotBlank() }?.let { out.append("\nNote: $it") } }
    }
  }

  /** RTF: il testo dei gruppi, senza tabelle dei caratteri, colori, stili, immagini e campi nascosti. */
  internal fun rtf(source: String): String {
    if (!source.trimStart().startsWith("{\\rtf")) throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "non e' un RTF")
    val skip = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "listtable", "listoverridetable", "rsidtbl", "generator", "themedata", "colorschememapping", "datastore", "latentstyles", "xmlnstbl", "object")
    val sb = StringBuilder()
    val stack = ArrayDeque<Boolean>() // per gruppo: si salta?
    var skipping = false
    var ucSkip = 1
    var i = 0
    val s = source
    while (i < s.length) {
      val c = s[i]
      when (c) {
        '{' -> { stack.addLast(skipping); i++ }
        '}' -> { skipping = stack.removeLastOrNull() ?: false; i++ }
        '\\' -> {
          if (i + 1 >= s.length) break
          val n = s[i + 1]
          when {
            n == '\'' && i + 3 < s.length -> {
              if (!skipping) s.substring(i + 2, i + 4).toIntOrNull(16)?.let { sb.append(String(byteArrayOf(it.toByte()), charset("windows-1252"))) }
              i += 4
            }
            n == '*' -> { skipping = true; i += 2 }
            n == '\\' || n == '{' || n == '}' -> { if (!skipping) sb.append(n); i += 2 }
            n == '~' -> { if (!skipping) sb.append(' '); i += 2 }
            n == '\n' || n == '\r' -> { if (!skipping) sb.append('\n'); i += 2 }
            n.isLetter() -> {
              var j = i + 1
              while (j < s.length && s[j].isLetter()) j++
              val word = s.substring(i + 1, j)
              var k = j
              if (k < s.length && (s[k] == '-' || s[k].isDigit())) {
                k++
                while (k < s.length && s[k].isDigit()) k++
              }
              val param = s.substring(j, k).toIntOrNull()
              if (k < s.length && s[k] == ' ') k++
              i = k
              if (word in skip) { skipping = true; continue }
              if (skipping) continue
              when (word) {
                "par", "line", "sect", "page" -> sb.append('\n')
                "tab", "cell" -> sb.append('\t')
                "row" -> sb.append('\n')
                "uc" -> ucSkip = param ?: 1
                "u" -> {
                  val code = param?.let { if (it < 0) it + 65536 else it }
                  code?.let { sb.append(it.toChar()) }
                  // Si saltano i caratteri di ripiego dopo \u.
                  var left = ucSkip
                  while (left > 0 && i < s.length && s[i] != '\\' && s[i] != '{' && s[i] != '}') { i++; left-- }
                }
                "emdash" -> sb.append('—')
                "endash" -> sb.append('–')
                "bullet" -> sb.append('•')
                "lquote" -> sb.append('‘')
                "rquote" -> sb.append('’')
                "ldblquote" -> sb.append('“')
                "rdblquote" -> sb.append('”')
              }
            }
            else -> i += 2
          }
        }
        '\r', '\n' -> i++
        else -> { if (!skipping) sb.append(c); i++ }
      }
    }
    return sb.toString().replace(Regex("\\t+\\n"), "\n")
  }
}
