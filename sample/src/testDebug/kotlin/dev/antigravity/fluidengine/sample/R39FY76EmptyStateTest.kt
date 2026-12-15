package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-76 (Fluidify). `FluidEmptyState` con `detail` facoltativo (la riga sotto il titolo non si disegna se manca) e con
 * `centered`, per centrare il contenuto quando non c'è un'illustrazione. Con l'illustrazione la colonna resta centrata come
 * prima, e la lambda finale resta l'illustrazione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R39FY76EmptyStateTest {
  @get:Rule val compose = createComposeRule()

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxWidth().testTag("root")) { content() }
        }
      }
    }
    compose.waitForIdle()
  }

  /** I testi disegnati, nell'ordine dell'albero: titolo, frase, etichetta del tasto. */
  private fun texts(): List<String> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .map { node -> node.config[SemanticsProperties.Text].joinToString("") { it.text } }

  private fun centerX(text: String): Float =
    compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x

  private fun leftOf(text: String): Float =
    compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left

  private fun rootCenterX(): Float = compose.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot.center.x

  @Test
  fun `senza detail la riga sotto il titolo non si disegna`() {
    show { FluidEmptyState(title = "Niente qui") }
    assertEquals(listOf("Niente qui"), texts())
  }

  @Test
  fun `detail nullo, esplicito, non disegna la riga`() {
    show { FluidEmptyState(title = "Niente qui", detail = null) }
    assertEquals(listOf("Niente qui"), texts())
  }

  @Test
  fun `un detail vuoto o di soli spazi non disegna la riga`() {
    show {
      Box {
        FluidEmptyState(title = "Uno", detail = "")
        FluidEmptyState(title = "Due", detail = "   ", modifier = Modifier.testTag("due"))
      }
    }
    assertEquals(listOf("Uno", "Due"), texts())
  }

  @Test
  fun `con detail la riga c'e, come prima`() {
    show { FluidEmptyState(title = "Niente qui", detail = "Aggiungi la prima cosa.") }
    assertEquals(listOf("Niente qui", "Aggiungi la prima cosa."), texts())
  }

  @Test
  fun `con l'azione e senza detail restano il titolo e il tasto`() {
    var taps = 0
    show { FluidEmptyState(title = "Errore", actionLabel = "Riprova", onAction = { taps++ }) }
    assertEquals(listOf("Errore", "Riprova"), texts())
    compose.onNodeWithText("Riprova", useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(1, taps)
  }

  @Test
  fun `senza illustrazione il testo parte a sinistra, come prima`() {
    show { FluidEmptyState(title = "Niente qui", detail = "Aggiungi la prima cosa.") }
    val root = compose.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
    assertTrue("il titolo parte a sinistra: ${leftOf("Niente qui")}", leftOf("Niente qui") - root.left < root.width / 8f)
    assertTrue("la frase parte a sinistra", leftOf("Aggiungi la prima cosa.") - root.left < root.width / 8f)
  }

  @Test
  fun `centered centra il titolo, la frase e il tasto anche senza illustrazione`() {
    show {
      FluidEmptyState(
        title = "Niente qui",
        detail = "Aggiungi la prima.",
        actionLabel = "Aggiungi",
        onAction = {},
        centered = true,
      )
    }
    val center = rootCenterX()
    for (text in listOf("Niente qui", "Aggiungi la prima.", "Aggiungi")) {
      assertEquals("«$text» al centro", center, centerX(text), 2f)
    }
  }

  @Test
  fun `centered senza detail centra il titolo`() {
    show { FluidEmptyState(title = "Niente qui", centered = true) }
    assertEquals(listOf("Niente qui"), texts())
    assertEquals(rootCenterX(), centerX("Niente qui"), 2f)
  }

  @Test
  fun `con l'illustrazione il contenuto e centrato anche senza centered`() {
    show {
      FluidEmptyState(title = "Niente qui", detail = "Aggiungi la prima.") {
        Box(Modifier.size(32.dp).testTag("illustration"))
      }
    }
    val center = rootCenterX()
    assertEquals(center, centerX("Niente qui"), 2f)
    assertEquals(center, centerX("Aggiungi la prima."), 2f)
    assertEquals(center, compose.onNodeWithTag("illustration", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x, 2f)
  }

  @Test
  fun `la lambda finale resta l'illustrazione, anche con centered e con detail nullo`() {
    show {
      FluidEmptyState(title = "Niente qui", detail = null, centered = true) {
        Box(Modifier.size(32.dp).testTag("illustration"))
      }
    }
    compose.onNodeWithTag("illustration", useUnmergedTree = true).assertExists()
    assertEquals(listOf("Niente qui"), texts())
  }
}
