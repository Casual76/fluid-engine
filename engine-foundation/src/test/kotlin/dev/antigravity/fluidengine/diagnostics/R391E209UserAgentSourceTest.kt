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
 * l'intestazione deve stare nelle righe subito sotto, nella stessa funzione, prima della connessione successiva e non in un
 * commento. Le scorciatoie che non la lasciano scrivere non si usano: `openStream()`, `URL(…).readText()`, `URL(…).readBytes()`,
 * anche da `URI(…).toURL()`.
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

  /** Le parentesi di `URL(…)` si contano (fino a tre livelli), così il resto può stare anche a capo. */
  private val shortcuts = Regex(
    """\bopenStream\(|::openStream\b|""" +
      """\b(?:URL\([^()]*+(?:\([^()]*+(?:\([^()]*+\)[^()]*+)*+\)[^()]*+)*+\)|toURL\(\))[\s)!?]*\.\s*read(?:Text|Bytes)\(""",
  )
  private val address = Regex("""\bURL\b|\btoURL\(""")
  private val header = Regex("""\b(?:set|add)RequestProperty\(\s*"User-Agent"""")
  private val function = Regex("""(?m)^[ \t]*(?:@\w+\s+)*(?:(?:public|private|internal|protected|override|open|suspend|inline|final)\s+)*fun\s""")

  /** Nell'ordine: stringhe triple, stringhe, caratteri, commenti. Chi comincia prima vince: in una stringa `//` non è un commento. */
  private val token = Regex(
    "\"{3}[\\s\\S]*?\"{3,}" + """|"[^"\\\n]*+(?:\\.[^"\\\n]*+)*+"|'[^'\\\n]*+(?:\\.[^'\\\n]*+)*+'|/\*[\s\S]*?\*/|//[^\n]*""",
  )

  /** I commenti diventano spazi: le righe restano le stesse, e un'intestazione scritta solo in un commento non conta. */
  private fun code(text: String): List<String> = token.replace(text) { m ->
    if (m.value.startsWith("/")) m.value.replace(Regex("[^\n]"), " ") else m.value
  }.lines()

  private fun scan(text: String, name: String): List<Opening> {
    val lines = code(text)
    val clean = lines.joinToString("\n")
    // `openStream` è anche il nome di funzioni nostre (il visore): conta solo dove si parla di un indirizzo.
    val quick = if (address.containsMatchIn(clean)) shortcuts.findAll(clean).toList() else emptyList()
    val found = (opens.findAll(clean).toList().map { it.range to false } + quick.map { it.range to true }).sortedBy { it.first.first }
    return found.mapIndexed { i, (at, shortcut) ->
      val line = clean.substring(0, at.first).count { it == '\n' }
      // Dove finisce la ricerca: alla connessione dopo, alla funzione dopo, o dopo [LinesBelow] righe.
      val next = found.getOrNull(i + 1)?.first?.first ?: clean.length
      val end = minOf(next, function.find(clean, at.last + 1)?.range?.first ?: clean.length)
      val below = clean.substring(at.last + 1, maxOf(end, at.last + 1)).lines().take(LinesBelow).joinToString("\n")
      Opening("$name:${line + 1}", lines[line].trim(), !shortcut && header.containsMatchIn(below))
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

  /** Le forme trovate dalla seconda revisione: le stringhe che sembrano commenti, gli indirizzi da `URI`, due connessioni vicine. */
  @Test fun `la guardia non si inganna con una stringa un a capo o la connessione vicina`() {
    val sneaky = listOf(
      "val mime = \"image/*\"\nval c = URL(u).openConnection()\nc.connect()\n/** nota */",
      "val accept = \"*/*\"\nval c = URL(u).openConnection()\nc.connect()\n/** nota */",
      "val c = URL(scheme + \"//\" + host).openConnection()\nc.connect()",
      "val raw = \"\"\"a \"b\" /* \"\"\"\nval c = URL(u).openConnection()\nc.connect()\n/** nota */",
      "val q = '\"'\nval c = URL(u).openConnection() // c.setRequestProperty(\"User-Agent\", \"x\")",
      "URI(u).toURL().readText()",
      "URI(u).toURL().openStream().use { it.readBytes() }",
      "URI(u)\n  .toURL()\n  .readBytes()",
      "URL(u)\n  .readText()",
      "URL(base(host) + path)\n  .readBytes()",
      "val a = URL(u).openConnection()\na.connect()\nval b = URL(u).openConnection()\nb.setRequestProperty(\"User-Agent\", \"x\")",
    )
    assertEquals("passano inosservate", emptyList<String>(), sneaky.filter { text -> scan(text, "a").none { !it.named } })
    val honest = listOf(
      "val c = URL(scheme + \"//\" + host).openConnection()\nc.setRequestProperty(\"User-Agent\", \"x\")",
      "val c = URL(u).openConnection()\nc.addRequestProperty(\"User-Agent\", \"x\")",
      "val c = URL(u).openConnection()\nc.setRequestProperty(\n  \"User-Agent\",\n  \"x\",\n)",
      "val c = URL(u).openConnection()\nc.setRequestProperty(\"Accept\", \"*/*\")\nc.setRequestProperty(\"User-Agent\", \"x\") /* nota */",
    )
    assertEquals("falsi allarmi", emptyList<String>(), honest.filter { text -> scan(text, "a").singleOrNull()?.named != true })
  }

  /** I tipi MIME con l'asterisco, come quelli del visore, facevano sparire il codice fino al commento dopo. */
  @Test fun `togliere i commenti lascia il codice dopo una stringa con una barra e un asterisco`() {
    val text = "val a = \"image/*\"\nval b = 1 /* via */\nval c = \"//\" + d // via"
    assertEquals(listOf("val a = \"image/*\"", "val b = 1", "val c = \"//\" + d"), code(text).map { it.trim() })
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
