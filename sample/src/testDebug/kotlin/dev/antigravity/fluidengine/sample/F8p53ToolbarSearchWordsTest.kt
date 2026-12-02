package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.53 · M-73 di Pampa Mail: il campo di ricerca della barra, aperto, diceva «Chiudi la ricerca» e «Cancella» anche con
 * l'app in inglese (le parole erano una `FluidSearchLabels()` fissa). Ora le prende da `LocalFluidLabels.current.search`,
 * che segue la lingua del telefono; quelle date dall'app vincono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p53ToolbarSearchWordsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun settle() {
    repeat(45) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  @Composable
  private fun Page() {
    FluidTheme(settings = remember { EngineSettings() }) {
      FluidPageHost(stack = listOf("posta"), onBack = {}) {
        var query by remember { mutableStateOf("") }
        FluidScreen(title = "Posta", toolbar = {
          search(FluidSearchSpec(query, { query = it }, FluidSearchPlacement.TopBar,
            FluidSearchBehavior.CollapseToButton, "Lente", expansion = FluidSearchExpansion.AboveKeyboard))
        }) {}
      }
    }
  }

  /** Apre il campo dalla lente, scrive una lettera e dice se ci sono i nomi [close] e [clear]. */
  private fun openAndRead(close: String, clear: String) {
    settle()
    compose.onNodeWithContentDescription("Lente").performClick()
    settle()
    compose.onNode(hasSetTextAction()).performTextInput("a")
    settle()
    val closeNodes = compose.onAllNodesWithContentDescription(close, useUnmergedTree = true).fetchSemanticsNodes()
    val clearNodes = compose.onAllNodesWithContentDescription(clear, useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("manca «$close»", closeNodes.isNotEmpty())
    assertTrue("manca «$clear»", clearNodes.isNotEmpty())
  }

  @Test
  @Config(sdk = [35], qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - il campo aperto dice Close search e Clear`() {
    compose.mainClock.autoAdvance = false
    compose.setContent { Page() }
    openAndRead(close = "Close search", clear = "Clear")
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `telefono in italiano - il campo aperto dice Chiudi la ricerca e Cancella`() {
    compose.mainClock.autoAdvance = false
    compose.setContent { Page() }
    openAndRead(close = "Chiudi la ricerca", clear = "Cancella")
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `telefono in italiano - le parole date dall'app vincono`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalFluidLabels provides FluidLabels.english()) { Page() }
    }
    openAndRead(close = "Close search", clear = "Clear")
  }
}
