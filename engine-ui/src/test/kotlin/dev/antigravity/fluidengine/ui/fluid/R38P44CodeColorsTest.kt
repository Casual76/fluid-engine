package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.*
import org.junit.Test

class R38P44CodeColorsTest {
  private fun tokens(language: String, sample: String): List<Pair<CodeToken, String>> = buildList {
    CodeLanguage.of(language)!!.scan(sample) { kind, a, b -> add(kind to sample.substring(a, b)) }
  }

  @Test fun languages() {
    val cases = mapOf(
      "kt" to "fun", "java" to "class", "py" to "def", "js" to "const", "ts" to "interface",
      "json" to "true", "sh" to "echo", "sql" to "SELECT", "c" to "struct", "cpp" to "namespace",
      "go" to "func", "rs" to "let", "swift" to "guard", "md" to "# Head",
    )
    for ((language, keyword) in cases) assertEquals(listOf(CodeToken.Keyword to keyword), tokens(language, keyword))
    for (language in listOf("html", "xml")) assertEquals(
      listOf(CodeToken.Keyword to "a", CodeToken.Annotation to "id", CodeToken.StringLiteral to "\"x\""), tokens(language, "<a id=\"x\">"),
    )
    assertEquals(CodeToken.Type to "color", tokens("css", "color: #fff").first())
    assertEquals(CodeToken.Type to "version", tokens("yaml", "version: 2").first())
    assertEquals(listOf(CodeToken.Number to "-a", CodeToken.StringLiteral to "+b"), tokens("diff", "-a\n+b"))
    assertNull(CodeLanguage.of("senza-lingua"))
    assertEquals(listOf(CodeToken.Annotation, CodeToken.Keyword, CodeToken.Type, CodeToken.Number, CodeToken.Comment),
      tokens("kotlin", "@Test val x: Int = 42 /* fine").map { it.first })
    assertEquals(CodeToken.StringLiteral to "\"aperta", tokens("py", "s = \"aperta").single())
  }

  @Test fun contrast() {
    for (dark in listOf(false, true)) {
      val scheme = dev.antigravity.fluidengine.ui.theme.fluidColorScheme(dev.antigravity.fluidengine.foundation.EngineSettings(), dark)
      val bg = scheme.surfaceVariant.copy(alpha = 0.6f).compositeOver(scheme.surface)
      val colors = markdownSyntax(scheme, bg)
      for (ink in with(colors) { listOf(keyword, string, comment, number, type, annotation) }) {
        assertTrue("$ink su $bg", fluidContrastRatio(ink, bg) >= 4.5f)
      }
    }
  }

  @Test fun palette() {
    assertTrue(FluidMarkdownStyle::class.java.declaredFields.any { it.name == "syntax" })
  }
}
