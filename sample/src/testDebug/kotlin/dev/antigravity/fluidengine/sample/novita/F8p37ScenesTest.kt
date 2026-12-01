package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.37 nella pagina «Elementi nuovi»: la scena «Archivio con la ricerca» sul telefono (il tondo della ricerca che si
 * allunga nel campo), sul tablet in orizzontale (la lente in fondo alla tab bar in alto, il campo in cima alla pagina e
 * le barre della pagina sotto) e in verticale (la riga del rail).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p37ScenesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun open() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) { NewElementsPageAt(onBack = {}, initial = "ricerca-adattiva") }
      }
    }
    advance(800)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
  private fun lens() = compose.onNode(hasContentDescription("Cerca") and isTab)
  private fun file(name: String) = compose.onNodeWithTag(F8p37Tags.file(name))
  private fun box(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
  private fun editor(): Rect = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
  private fun back() {
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(500)
  }

  @Test fun `la riga del pacchetto`() {
    val section = NewElementSections.single { it.pack == "F8.37" }
    assertEquals(listOf("ricerca-adattiva"), section.scenes.map { it.id })
  }

  @Test
  @Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
  fun `telefono - il tondo si allunga nel campo e Indietro torna ai recenti`() {
    open()
    file("Garanzia lavatrice.pdf").assertExists()
    lens().performClick()
    advance(500)
    compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("fattura")
    advance(300)
    file("Fattura luce novembre.pdf").assertExists()
    file("Bolletta gas ottobre.pdf").assertDoesNotExist()
    assertTrue("il campo sta in basso, nella tab bar", editor().top > 600f * 2)
    back()
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
    file("Garanzia lavatrice.pdf").assertExists()
  }

  @Test
  @Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi")
  fun `tablet in orizzontale - la lente in fondo alla capsula e il campo in cima alla pagina`() {
    open()
    val capsuleLens = lens().fetchSemanticsNode().boundsInRoot
    lens().performClick()
    advance(500)
    compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("contratto")
    advance(300)
    val field = editor()
    assertTrue("il campo sta sotto la capsula: $field / $capsuleLens", field.top >= capsuleLens.bottom)
    val row = box(F8p37Tags.file("Contratto d'affitto.pdf"))
    assertTrue("i risultati stanno sotto il campo: $row / $field", row.top >= field.bottom)
    // La barra della pagina (il tasto Indietro di FluidScreen) sta sotto il campo, non dietro.
    compose.onAllNodesWithContentDescription("Indietro").fetchSemanticsNodes().forEach {
      assertTrue("la barra della pagina sta sotto il campo: ${it.boundsInRoot} / $field", it.boundsInRoot.top >= field.bottom - 1f)
    }
    back()
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
    file("Garanzia lavatrice.pdf").assertExists()
  }

  @Test
  @Config(sdk = [35], qualifiers = "w800dp-h1280dp-mdpi")
  fun `tablet in verticale - la riga del rail apre il campo accanto al rail`() {
    open()
    val rail = box("top_level_cerca")
    compose.onNodeWithTag("top_level_cerca").performClick()
    advance(500)
    val field = editor()
    assertTrue("il campo sta a destra del rail: $field / $rail", field.left >= rail.right)
    assertTrue("il campo sta in cima: $field", field.top < 120f)
    compose.onNode(hasSetTextAction()).performTextInput("referto")
    advance(300)
    assertTrue(box(F8p37Tags.file("Referto analisi.pdf")).top >= field.bottom)
  }
}
