package dev.antigravity.fluidengine.ui.fluid

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M-211 · La guardia sui sorgenti: in un ciclo, prima di `key(…) { }` non si esce dal giro (`continue`, `break`,
 * `return@forEach`).
 *
 * Con un'uscita davanti, Compose chiude ogni giro in un gruppo suo: le chiavi non sono più sorelle, e quando un elemento se
 * ne va quelli dopo di lui si confrontano per posizione e si rifanno da zero (stato perso, menu che si chiude). La cura è
 * filtrare la lista **prima** del ciclo, così ogni giro apre il suo `key`.
 *
 * La regola non guarda gli `if` **attorno** a un `key`: ce ne sono di voluti (un elemento in più solo davanti a uno della
 * lista), e li distingue chi legge, non una ricerca sul testo.
 */
class M211KeyInLoopSourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  /** Il codice senza commenti e senza il testo delle stringhe, con le stesse righe: le graffe contate sono quelle vere. */
  private val noise = Regex("(?s)//[^\n]*+|/\\*.*?\\*/|\"\"\".*?\"\"\"|\"(?:[^\"\\\\\n]++|\\\\.)*+\"|'(?:[^'\\\\\n]++|\\\\.)++'")

  private fun code(text: String) = noise.replace(text) { it.value.replace(Regex("[^\n]"), " ") }

  private fun closing(text: String, open: Int): Int {
    val (up, down) = if (text[open] == '(') '(' to ')' else '{' to '}'
    var depth = 0
    for (i in open until text.length) {
      if (text[i] == up) depth++ else if (text[i] == down && --depth == 0) return i
    }
    return text.length - 1
  }

  private class Loop(val start: Int, val open: Int, val close: Int)

  /** I cicli col corpo fra graffe: `for (…) {`, `while (…) {` e i `forEach { }`. */
  private fun loops(text: String): List<Loop> =
    Regex("""\b(?:for|while)\s*\(|\.(?:fast)?[fF]orEach(?:Indexed)?\b""").findAll(text).mapNotNull { m ->
      var after = m.range.last + 1
      if (m.value.endsWith("(")) after = closing(text, m.range.last) + 1
      while (after < text.length && text[after].isWhitespace()) after++
      if (after < text.length && text[after] == '{') Loop(m.range.first, after, closing(text, after)) else null
    }.toList()

  private val keyCall = Regex("""(?<![A-Za-z0-9_.])key\s*\(""")
  private val exit = Regex("""\bcontinue\b|\bbreak\b|\breturn@(?:fast)?[fF]orEach(?:Indexed)?\b""")

  /** Le righe dei `key(…) { }` che hanno un'uscita davanti, e quanti `key` in un ciclo sono stati guardati. */
  private fun inspect(source: String): Pair<List<Int>, Int> {
    val text = code(source)
    val all = loops(text)
    val offenders = ArrayList<Int>()
    var seen = 0
    for (loop in all) {
      // I cicli dentro questo hanno le loro uscite e i loro `key`: qui si tolgono.
      val body = StringBuilder(text.substring(loop.open, loop.close + 1))
      for (inner in all) if (inner.open > loop.open && inner.close < loop.close) {
        for (i in inner.open..inner.close) if (body[i - loop.open] != '\n') body.setCharAt(i - loop.open, ' ')
      }
      for (call in keyCall.findAll(body)) {
        var after = closing(body.toString(), call.range.last) + 1
        while (after < body.length && body[after].isWhitespace()) after++
        if (after >= body.length || body[after] != '{') continue
        seen++
        if (exit.containsMatchIn(body.substring(0, call.range.first))) {
          offenders += text.substring(0, loop.open + call.range.first).count { it == '\n' } + 1
        }
      }
    }
    return offenders to seen
  }

  @Test fun `la guardia vede un'uscita prima della chiave, e non quella di un altro ciclo`() {
    val bad = """
      for (a in list) {
        val b = map[a] ?: continue
        // continue
        key(a) { Piece(b) }
      }
      list.forEach {
        if (it == "}") return@forEach
        key(it) { Piece(it) }
      }
    """.trimIndent()
    assertEquals(listOf(4, 8), inspect(bad).first)
    val good = """
      for (a in list.filter { it in map }) key(a) { Piece(a) }
      for (a in list) {
        for (b in other) { if (b == null) continue }
        key(a) { Piece(a) }
        if (a == last) break
      }
    """.trimIndent()
    assertEquals(emptyList<Int>(), inspect(good).first)
  }

  @Test fun `nessun ciclo dell'engine esce dal giro prima della chiave`() {
    val offenders = ArrayList<String>()
    var seen = 0
    val modules = root.listFiles { file -> file.isDirectory && file.name.startsWith("engine-") }.orEmpty()
    for (module in modules) {
      File(module, "src/main").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
        val (lines, count) = inspect(file.readText())
        seen += count
        lines.forEach { offenders += "${module.name}/${file.name}:$it" }
      }
    }
    println("M-211 key in un ciclo: $seen guardati, con un'uscita davanti ${offenders.size}: $offenders")
    assertTrue("la guardia non ha trovato i cicli che deve guardare ($seen)", seen >= 20)
    assertEquals("filtrare la lista prima del ciclo:\n" + offenders.joinToString("\n"), emptyList<String>(), offenders)
  }
}
