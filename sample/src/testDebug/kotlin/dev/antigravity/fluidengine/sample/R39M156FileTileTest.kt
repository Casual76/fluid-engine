package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-156 (Pampa Mail). `FluidFileTile(statusText = …)`: una scritta di stato decisa dall'app («Pronto: parte con la
 * mail») al posto della parola di stato dell'engine («Scaricato», «Da scaricare», «Errore», «In corso»), nella riga sotto
 * il nome, dopo il peso; e la stessa frase per TalkBack. Senza `statusText`, o con una frase vuota, la tessera è quella di
 * sempre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R39M156FileTileTest {
  @get:Rule val compose = createComposeRule()

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxWidth()) { content() }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun texts(): List<String> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .map { node -> node.config[SemanticsProperties.Text].joinToString("") { it.text } }

  /** La frase di TalkBack della riga che si preme: il nome, il tipo, il peso e lo stato. */
  private fun spoken(): String =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .flatMap { it.config[SemanticsProperties.ContentDescription] }
      .joinToString(" | ")

  private val size = fluidFormatFileSize(1_200L, Locale.ITALIAN)

  @Test
  fun `la scritta dell'app sta al posto della parola di stato, dopo il peso`() {
    show { FluidFileTile("relazione.pdf", {}, sizeBytes = 1_200L, statusText = "Pronto: parte con la mail") }
    val shown = texts()
    assertTrue("«$size · Pronto: parte con la mail» in $shown", "$size · Pronto: parte con la mail" in shown)
    assertFalse("la parola dell'engine non c'e': $shown", shown.any { it.contains("Scaricato") })
  }

  @Test
  fun `TalkBack legge la scritta dell'app e non la parola dell'engine`() {
    show { FluidFileTile("relazione.pdf", {}, sizeBytes = 1_200L, statusText = "Pronto: parte con la mail") }
    val said = spoken()
    assertTrue("«Pronto: parte con la mail» in «$said»", said.contains("Pronto: parte con la mail"))
    assertTrue("il nome e il peso restano: «$said»", said.contains("relazione.pdf") && said.contains(size))
    assertFalse("«Scaricato» non c'e': «$said»", said.contains("Scaricato"))
  }

  @Test
  fun `senza statusText la riga e quella di sempre`() {
    show { FluidFileTile("relazione.pdf", {}, sizeBytes = 1_200L) }
    assertTrue("«$size · Scaricato» in ${texts()}", "$size · Scaricato" in texts())
    assertTrue(spoken().contains("Scaricato"))
  }

  @Test
  fun `una scritta vuota o di soli spazi lascia la parola dell'engine`() {
    show {
      Column {
        FluidFileTile("uno.pdf", {}, sizeBytes = 1_200L, statusText = "")
        FluidFileTile("due.pdf", {}, sizeBytes = 1_200L, statusText = "   ")
      }
    }
    assertEquals(2, texts().count { it == "$size · Scaricato" })
  }

  @Test
  fun `senza peso la scritta dell'app sta da sola nella riga`() {
    show { FluidFileTile("relazione.pdf", {}, statusText = "Pronto: parte con la mail") }
    assertTrue("«Pronto: parte con la mail» in ${texts()}", "Pronto: parte con la mail" in texts())
  }

  @Test
  fun `durante un trasferimento la scritta dell'app sostituisce «In corso» e la barra resta`() {
    show {
      FluidFileTile(
        "relazione.pdf", {}, sizeBytes = 1_200L,
        status = FluidFileStatus.Transferring { 0.4f },
        statusText = "Parte con la mail",
        modifier = Modifier.testTag("tile"),
      )
    }
    val shown = texts()
    assertTrue("«$size · Parte con la mail» in $shown", "$size · Parte con la mail" in shown)
    assertFalse("«In corso» non c'e': $shown", shown.any { it.contains("In corso") })
    // La barra d'avanzamento resta quella dell'engine.
    val bar = compose.onAllNodes(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true,
    ).fetchSemanticsNodes()
    assertEquals(1, bar.size)
  }

  @Test
  fun `la tessera con la scritta dell'app si tocca come prima`() {
    var taps = 0
    show {
      FluidFileTile(
        "relazione.pdf", { taps++ }, sizeBytes = 1_200L, statusText = "Pronto: parte con la mail",
        modifier = Modifier.testTag("tile"),
      )
    }
    compose.onNodeWithTag("tile").performClick()
    compose.waitForIdle()
    assertEquals(1, taps)
  }
}
