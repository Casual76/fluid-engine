package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.luminanceRange
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.windowShot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidToken
import dev.antigravity.fluidengine.ui.fluid.FluidTokenField
import dev.antigravity.fluidengine.ui.fluid.FluidTokenFieldValue
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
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
 * R39 · M-154 (Pampa Mail, F6.6): il gettone di un indirizzo non valido in [FluidTokenField] si distingueva solo per il
 * colore (il rosso del contenitore d'errore): chi non distingue i colori non lo vede. Richiesta: anche un segno.
 *
 * Qui un gettone valido e uno non valido: il non valido ha un solo segno d'errore (l'icona ⓘ prima dell'etichetta),
 * dentro il gettone e disegnato davvero (pixel diversi); il valido non ne ha. TalkBack legge come prima: il nome e «non
 * valido», senza parole in più per l'icona.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R39M154TokenErrorMarkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var value by mutableStateOf(
    FluidTokenFieldValue(listOf(FluidToken("ok", "Anna"), FluidToken("bad", "nessuno@", isError = true))),
  )

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Column(Modifier.fillMaxSize().padding(16.dp)) {
            FluidTokenField(value, { value = it }, { raw, _ -> FluidToken(raw, raw) }, label = "A")
          }
        }
      }
    }
    compose.waitForIdle()
  }

  @Test fun `il gettone non valido ha un segno, il valido no`() {
    show()
    val marks = compose.onAllNodesWithTag(ErrorMark, useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("un solo segno d'errore, nel gettone non valido", 1, marks.size)
    val mark = marks.single().boundsInRoot
    val bad = compose.onNodeWithContentDescription("nessuno@").fetchSemanticsNode().boundsInRoot
    val ok = compose.onNodeWithContentDescription("Anna").fetchSemanticsNode().boundsInRoot
    println("R39 M-154: segno $mark, gettone non valido $bad, gettone valido $ok")
    assertTrue("il segno sta nel gettone non valido ($mark in $bad)", bad.contains(mark.center) && mark.left >= bad.left && mark.right <= bad.right)
    assertTrue("il segno non sta nel gettone valido", !ok.contains(mark.center))
    val dp = compose.density.density
    assertEquals("il segno è largo 16 dp", 16f, mark.width / dp, 0.5f)
  }

  @Test fun `il segno si vede`() {
    show()
    val mark = compose.onNodeWithTag(ErrorMark, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val label = compose.onNodeWithContentDescription("nessuno@").fetchSemanticsNode().boundsInRoot
    val shot = compose.runOnUiThread { windowShot(compose.activity) }
    val range = luminanceRange(compose.activity, shot, mark)
    // Un riquadro di un colore solo (il fondo rosso del gettone) varia di zero; un'icona disegnata di molto di più.
    println("R39 M-154: luminanza nel segno ${"%.2f".format(range)} (gettone non valido $label)")
    assertTrue("il segno non è disegnato (luminanza ${"%.2f".format(range)})", range > 0.2f)
  }

  @Test fun `TalkBack legge il gettone non valido come prima`() {
    show()
    val config = compose.onNodeWithContentDescription("nessuno@").fetchSemanticsNode().config
    assertEquals(listOf("nessuno@"), config.getOrNull(SemanticsProperties.ContentDescription))
    assertEquals("non valido", config.getOrNull(SemanticsProperties.Error))
    assertEquals("non valido", config.getOrNull(SemanticsProperties.StateDescription))
  }

  private companion object {
    /** `FluidTokenFieldTags.ErrorMark` (interno all'engine). */
    const val ErrorMark = "fluid_token_error_mark"
  }
}
