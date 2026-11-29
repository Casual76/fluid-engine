package dev.antigravity.fluidengine.ai.tools

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10g - La regola della skill sulle descrizioni degli strumenti. Diceva «brevi: ogni parola dello schema costa token a
 * ogni giro», e spingeva a descrizioni corte; tutti i fornitori dicono il contrario (Anthropic: la descrizione e' «di gran
 * lunga il fattore piu' importante»), e con la cache dei prompt uno schema che non cambia costa poco. La prova legge la
 * scheda della skill e la sua copia in docs: la vecchia regola non deve tornare con un'unione distratta.
 */
class ToolDescriptionRuleTest {

  /** La radice del repo, risalendo dalla cartella in cui girano le prove (di solito quella del modulo). */
  private fun repoFile(path: String): File {
    var dir: File? = File(System.getProperty("user.dir")).absoluteFile
    while (dir != null) {
      val candidate = File(dir, path)
      if (candidate.isFile) return candidate
      dir = dir.parentFile
    }
    error("non trovo $path sopra ${System.getProperty("user.dir")}")
  }

  @Test
  fun `la regola dice di scrivere quando usare lo strumento, non di risparmiare parole`() {
    for (path in listOf("skill/fluid-engine/references/ai.md", "docs/riferimento/ai.md")) {
      // I fine riga del worktree possono essere CRLF: si confronta il testo.
      val text = repoFile(path).readText().replace("\r\n", "\n")
      assertFalse(path, text.contains("ogni parola dello\n  schema costa token a ogni giro"))
      assertFalse(path, text.contains("ogni parola dello schema costa token"))
      assertTrue(path, text.contains("La descrizione e' la parte piu' importante dello strumento"))
      assertTrue(path, text.contains("**quando** usarlo"))
    }
  }
}
