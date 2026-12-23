package dev.antigravity.fluidglass.so3

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Le frasi della fine e di Aspetto, lette dai file: stesse chiavi nelle due lingue, stessi segnaposto, nessun numero scritto a mano. */
class TestiTest {
  private data class Line(val text: String, val translatable: Boolean)

  private fun read(folder: String): Map<String, Line> {
    val file = File("src/main/res/$folder/strings_fine.xml")
    val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
    return (0 until nodes.length).map { nodes.item(it) as Element }.associate { it.getAttribute("name") to Line(it.textContent, it.getAttribute("translatable") != "false") }
  }

  private val english = read("values")
  private val italian = read("values-it")

  @Test fun `le due lingue hanno le stesse chiavi`() {
    assertEquals(english.filterValues { it.translatable }.keys.sorted(), italian.keys.sorted())
  }

  @Test fun `gli stessi segnaposto in italiano e in inglese`() {
    val slot = Regex("""%\d\$[sd]""")
    for ((key, line) in italian) {
      if (key.startsWith("licence_role_")) continue
      assertEquals(key, slot.findAll(english.getValue(key).text).map { it.value }.sorted().toList(), slot.findAll(line.text).map { it.value }.sorted().toList())
    }
  }

  @Test fun `le frasi non ripetono l'inglese in italiano`() {
    val same = italian.filter { (key, line) -> line.text.isNotBlank() && line.text == english[key]?.text }.keys
    assertEquals(setOf("fine_fact_android"), same)
  }

  @Test fun `nessun conteggio, versione o licenza scritti nelle frasi`() {
    for ((folder, lines) in listOf("values" to english, "values-it" to italian)) for ((key, line) in lines) {
      // Le righe di credito ripetono in inglese quelle dell'engine, pesi dei caratteri compresi.
      if (key.startsWith("licence_role_")) continue
      // I soli numeri ammessi: i due passi dell'installazione, Android 13 per il vetro completo, «95 su 100» e la licenza dell'app.
      val rest = line.text.replace(Regex("""%\d\$[sd]"""), "").replace("Android 13", "").replace("95", "").replace("100", "")
        .replace("GPL-3.0", "").replace(Regex("""^[12]\. """), "")
      assertTrue("$folder/$key: «${line.text}»", rest.none { it.isDigit() })
    }
    for (key in listOf("fine_count", "fine_fact_licence_value", "fine_fact_android_value")) assertTrue(key, english.getValue(key).text.contains("%1$"))
  }

  @Test fun `apostrofi tipografici`() {
    for ((key, line) in italian) assertTrue("$key: «${line.text}»", '\'' !in line.text)
    for ((key, line) in english) assertTrue("$key: «${line.text}»", '\'' !in line.text)
  }
}
