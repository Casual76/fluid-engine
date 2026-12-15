package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-77 (Fluidify). `FluidMetricTile`: `detail` facoltativo (la terza riga non si disegna) e l'etichetta in maiuscolo
 * scritta con la Locale della lingua delle parole, non con quella di serie della JVM: in turco la «i» punteggiata diventa
 * «İ» e quella senza punto «I», e nessuna delle due si scambia con l'altra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R39FY77MetricTileTest {
  @get:Rule val compose = createComposeRule()

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.width(240.dp)) { content() }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun texts(): List<String> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .map { node -> node.config[SemanticsProperties.Text].joinToString("") { it.text } }

  private fun height(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.height

  @Test
  fun `senza detail la piastrella ha l'etichetta e il valore, e basta`() {
    show { FluidMetricTile(label = "Spazio", value = "92%") }
    assertEquals(listOf("SPAZIO", "92%"), texts())
  }

  @Test
  fun `detail nullo, esplicito, non disegna la terza riga`() {
    show { FluidMetricTile(label = "Spazio", value = "92%", detail = null) }
    assertEquals(listOf("SPAZIO", "92%"), texts())
  }

  @Test
  fun `con detail la terza riga c'e, come prima`() {
    show { FluidMetricTile("Spazio", "92%", "quasi pieno") }
    assertEquals(listOf("SPAZIO", "92%", "quasi pieno"), texts())
  }

  @Test
  fun `senza detail la piastrella e piu bassa di una riga e di uno spazio`() {
    show {
      Column {
        FluidMetricTile("Spazio", "92%", "quasi pieno", Modifier.fillMaxWidth().testTag("con"))
        FluidMetricTile("Spazio", "92%", modifier = Modifier.fillMaxWidth().testTag("senza"))
      }
    }
    assertTrue("senza ${height("senza")} px, con ${height("con")} px", height("senza") < height("con"))
  }

  @Test
  fun `l'etichetta in maiuscolo segue la Locale passata, in turco la i punteggiata e la I senza punto`() {
    show {
      Column {
        FluidMetricTile("istatistik", "1", locale = Locale.forLanguageTag("tr"))
        FluidMetricTile("ışık", "2", locale = Locale.forLanguageTag("tr"))
      }
    }
    val shown = texts()
    assertTrue("«İSTATİSTİK» in $shown", "İSTATİSTİK" in shown)
    assertTrue("«IŞIK» in $shown", "IŞIK" in shown)
  }

  @Test
  fun `con la Locale di serie un'etichetta italiana o inglese resta come prima`() {
    show {
      Column {
        FluidMetricTile("attivita", "1")
        FluidMetricTile("items", "2")
      }
    }
    val shown = texts()
    assertTrue("«ATTIVITA» in $shown", "ATTIVITA" in shown)
    assertTrue("«ITEMS» in $shown", "ITEMS" in shown)
  }

  @Test
  @Config(qualifiers = "tr-w360dp-h640dp-xhdpi")
  fun `su un telefono turco le parole dell'engine sono inglesi e il maiuscolo di serie non scambia la i`() {
    // La lingua delle parole (`fluidFormatLocale`) su un telefono turco è l'inglese: «items» è «ITEMS», mai «İTEMS».
    show { FluidMetricTile("items", "1") }
    assertTrue("«ITEMS» in ${texts()}", "ITEMS" in texts())
  }
}
