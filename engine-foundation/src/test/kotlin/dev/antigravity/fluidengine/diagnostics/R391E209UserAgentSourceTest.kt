package dev.antigravity.fluidengine.diagnostics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.1 · E-209 (Pampa Archive) · La guardia sui sorgenti: ogni connessione che l'engine apre dice uno `User-Agent` suo.
 *
 * Chi non lo scrive manda quello di Android, che contiene versione del sistema, modello e build del telefono: i tre client del
 * server dell'account lo facevano. Qui si leggono tutti i moduli, anche quelli che verranno: dopo ogni `openConnection(`
 * l'intestazione deve stare nelle righe subito sotto, e `openStream()` su un indirizzo non si usa (non la lascia scrivere).
 */
class R391E209UserAgentSourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private class Opening(val where: String, val text: String, val named: Boolean)

  /** Il passaggio sostituibile di `AiHttp`: la connessione la usa solo `open`, qualche riga più sotto, che l'intestazione la scrive. */
  private fun factory(o: Opening) = "engine-ai/AiHttp.kt" in o.where && o.text == "{ it.openConnection() as HttpURLConnection })"

  private val opens = Regex("""\bopenConnection\(|\bURL\(.*\)\.openStream\(""")

  private fun scan(text: String, name: String): List<Opening> {
    val lines = text.lines()
    return lines.mapIndexedNotNull { i, line ->
      val code = line.trim()
      if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*") || !opens.containsMatchIn(line)) return@mapIndexedNotNull null
      val named = "openStream(" !in line && lines.subList(i, minOf(i + LinesBelow, lines.size)).any { "setRequestProperty(\"User-Agent\"" in it }
      Opening("$name:${i + 1}", code, named)
    }
  }

  @Test fun `la guardia riconosce chi se lo dimentica`() {
    assertTrue(scan("val c = URL(u).openConnection()\nc.setRequestProperty(\"User-Agent\", \"x\")", "a").single().named)
    assertTrue(!scan("val c = URL(u).openConnection()\nc.connect()", "a").single().named)
    assertTrue(!scan("URL(u).openStream().use { }\nc.setRequestProperty(\"User-Agent\", \"x\")", "a").single().named)
    assertEquals(0, scan("// URL(u).openConnection()\n * openConnection()\nresolver.openInputStream(uri)", "a").size)
  }

  @Test fun `nessuna connessione dell'engine manda lo User-Agent di Android`() {
    val modules = root.listFiles { f -> f.isDirectory && f.name.startsWith("engine-") }.orEmpty()
    val all = modules.flatMap { module ->
      File(module, "src/main").walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
        .flatMap { scan(it.readText(), "${module.name}/${it.name}") }.toList()
    }
    assertTrue("${all.size} connessioni, ne attendo almeno 12: la guardia non vede più i sorgenti", all.size >= 12)
    val silent = all.filter { !it.named && !factory(it) }.map { "${it.where}: ${it.text}" }
    assertEquals("queste connessioni direbbero al server il modello del telefono", emptyList<String>(), silent)
  }

  private companion object {
    const val LinesBelow = 16
  }
}
