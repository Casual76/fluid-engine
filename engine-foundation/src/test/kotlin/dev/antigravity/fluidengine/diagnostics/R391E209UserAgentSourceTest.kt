package dev.antigravity.fluidengine.diagnostics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.1 · E-209 (Pampa Archive) · La guardia sui sorgenti: ogni connessione che l'engine apre dice uno `User-Agent` suo.
 *
 * Chi non lo scrive manda quello di Android, che contiene versione del sistema, modello e build del telefono: i tre client del
 * server dell'account lo facevano. Qui si leggono tutti i moduli, anche quelli che verranno: dopo ogni `openConnection`
 * l'intestazione deve stare nelle righe subito sotto, nella stessa funzione e non in un commento. Le scorciatoie che non la
 * lasciano scrivere non si usano: `openStream()`, `URL(…).readText()`, `URL(…).readBytes()`.
 *
 * È una rete, non una dimostrazione: un `readText()` su una variabile che contiene un indirizzo è uguale a quello di un file, e
 * le librerie che aprono le loro connessioni (ExoPlayer, MapLibre) qui non si vedono.
 */
class R391E209UserAgentSourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private class Opening(val where: String, val text: String, val named: Boolean)

  /** Il passaggio sostituibile di `AiHttp`: la connessione la usa solo `open`, qualche riga più sotto, che l'intestazione la scrive. */
  private fun factory(o: Opening) = "engine-ai/AiHttp.kt" in o.where && o.text == "{ it.openConnection() as HttpURLConnection })"

  private val opens = Regex("""\bopenConnection\(|::openConnection\b""")
  private val shortcuts = Regex("""\bopenStream\(|::openStream\b|\bURL\(.*\)\s*\.\s*read(?:Text|Bytes)\(""")
  private val header = Regex("""setRequestProperty\(\s*"User-Agent"""")
  private val function = Regex("""^\s*(?:@\w+\s+)*(?:(?:public|private|internal|protected|override|open|suspend|inline|final)\s+)*fun\s""")

  /** I commenti diventano spazi: le righe restano le stesse, e un'intestazione scritta solo in un commento non conta. */
  private fun code(text: String): List<String> =
    Regex("""(?s)/\*.*?\*/|(?m)(?<!:)//[^\n]*$""").replace(text) { m -> m.value.filter { it == '\n' } }.lines()

  private fun scan(text: String, name: String): List<Opening> {
    val lines = code(text)
    // `openStream` è anche il nome di funzioni nostre (il visore): conta solo dove si parla di un indirizzo.
    val net = lines.any { Regex("""\bURL\b""").containsMatchIn(it) }
    return lines.mapIndexedNotNull { i, line ->
      val shortcut = net && shortcuts.containsMatchIn(line)
      if (!shortcut && !opens.containsMatchIn(line)) return@mapIndexedNotNull null
      val below = lines.subList(i, minOf(i + LinesBelow, lines.size))
      val same = below.take(1) + below.drop(1).takeWhile { !function.containsMatchIn(it) }
      Opening("$name:${i + 1}", line.trim(), !shortcut && same.any(header::containsMatchIn))
    }
  }

  @Test fun `la guardia riconosce chi se lo dimentica`() {
    assertTrue(scan("val c = URL(u).openConnection()\nc.setRequestProperty(\"User-Agent\", \"x\")", "a").single().named)
    assertTrue(!scan("val c = URL(u).openConnection()\nc.connect()", "a").single().named)
    assertTrue(!scan("URL(u).openStream().use { }\nc.setRequestProperty(\"User-Agent\", \"x\")", "a").single().named)
    assertEquals(0, scan("// URL(u).openConnection()\n/* a\n * openConnection()\n */\nresolver.openInputStream(uri)", "a").size)
  }

  /** Le sette forme con cui la revisione indipendente del 20/12/2026 passava sotto la prima versione di questa guardia. */
  @Test fun `la guardia non si aggira con una scorciatoia un commento o la funzione vicina`() {
    val sneaky = listOf(
      "URL(u).readText()",
      "URL(u).readBytes()",
      "val url = URL(u)\nurl.openStream().use { }",
      "URL(u)\n  .openStream()",
      "val open = URL::openConnection",
      "val c = URL(u).openConnection()\n// c.setRequestProperty(\"User-Agent\", \"x\")",
      "fun a() = URL(u).openConnection()\nfun b(c: HttpURLConnection) {\n  c.setRequestProperty(\"User-Agent\", \"x\")\n}",
    )
    for (text in sneaky) assertTrue("passa inosservata: $text", scan(text, "a").any { !it.named })
    assertEquals("una funzione nostra non è una connessione", 0, scan("private suspend fun openStream(): InputStream = source()", "a").size)
    assertTrue("un indirizzo non è un commento", scan("val c = URL(\"https://a.b\").openConnection()\nc.setRequestProperty(\"User-Agent\", \"x\")", "a").single().named)
  }

  @Test fun `nessuna connessione aperta dai moduli resta senza User-Agent`() {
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
