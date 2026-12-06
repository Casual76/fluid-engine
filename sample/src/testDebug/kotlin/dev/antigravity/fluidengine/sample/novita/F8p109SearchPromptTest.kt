package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.page.FluidPageHost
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
 * F8.109 · M-113 di Pampa Mail: col testo al 200% il segnaposto del campo di ricerca della barra si troncava
 * («Cerca nella posta» diventava «Cerca nel…»). Ora si rimpicciolisce finché sta intero, mai sotto la misura che ha col
 * testo al 100% (`bodyLarge`, 17 sp nella tipografia Fluid): la prova legge l'impaginazione vera del segnaposto
 * (`GetTextLayoutResult`) nel campo in basso (la posta di Mail) e in quello in alto, su un telefono stretto (300 dp: nel
 * campo di Mail, coi tasti accanto, c'è circa lo stesso posto).
 *
 * - al 200%: nessuna riga coi puntini, e il corpo non sotto la misura del 100%. Sulla base: i puntini;
 * - al 100%: il segnaposto resta alla misura di `bodyLarge`, come prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w300dp-h900dp-mdpi")
class F8p109SearchPromptTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val prompt = "Cerca nella posta"

  /** Il corpo di `bodyLarge` del tema, letto nella composizione (17 sp nella tipografia Fluid). */
  private var body = 0f

  /**
   * La larghezza del segnaposto in una riga col testo al 100%, in px. `layoutInput.style` di un testo che si adatta resta
   * quello chiesto: la misura vera si legge dalla larghezza, che cresce col corpo.
   */
  private var width100 = 0

  private fun settle() {
    repeat(45) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Page(placement: FluidSearchPlacement, fontScale: Float) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val style = androidx.compose.material3.MaterialTheme.typography.bodyLarge
      body = style.fontSize.value
      val density = LocalDensity.current
      val measurer = androidx.compose.ui.text.rememberTextMeasurer()
      width100 = measurer.measure(prompt, style, density = Density(density.density, 1f)).size.width
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        FluidPageHost(stack = listOf("posta"), onBack = {}) {
          var query by remember { mutableStateOf("") }
          FluidScreen(title = "Posta", toolbar = {
            search(FluidSearchSpec(query, { query = it }, placement, FluidSearchBehavior.AlwaysVisible, prompt))
          }) {}
        }
      }
    }
  }

  /** Le impaginazioni dei segnaposto che si vedono (i nodi di testo «Cerca nella posta»). */
  private fun layouts(): List<TextLayoutResult> =
    compose.onAllNodes(hasText(prompt), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
      val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return@mapNotNull null
      val out = ArrayList<TextLayoutResult>()
      action(out)
      out.firstOrNull()
    }

  private fun show(placement: FluidSearchPlacement, fontScale: Float): List<TextLayoutResult> {
    compose.mainClock.autoAdvance = false
    compose.setContent { Page(placement, fontScale) }
    settle()
    val found = layouts()
    assertTrue("nessun segnaposto «$prompt» nel campo ${placement.name}", found.isNotEmpty())
    return found
  }

  private fun checkLarge(placement: FluidSearchPlacement) {
    val found = show(placement, fontScale = 2f)
    found.forEach {
      println(
        "F8p109SearchPrompt ${placement.name} 200%: chiesto ${it.layoutInput.style.fontSize}, corpo vero circa " +
          "${"%.1f".format(body * it.size.width / width100)} dp (largo ${it.size.width}, al 100% $width100), puntini " +
          "${it.isLineEllipsized(0)}, posto ${it.layoutInput.constraints.maxWidth}",
      )
    }
    val cut = found.filter { it.lineCount == 0 || it.isLineEllipsized(it.lineCount - 1) }
    assertTrue("al 200% il segnaposto del campo ${placement.name} è troncato coi puntini", cut.isEmpty())
    val small = found.filter { it.size.width < width100 - 1 }
    assertTrue("al 200% il segnaposto del campo ${placement.name} è più piccolo che al 100%", small.isEmpty())
  }

  @Test fun `campo in basso al 200 per cento il segnaposto sta intero`() = checkLarge(FluidSearchPlacement.BottomBar)

  @Test fun `campo in alto al 200 per cento il segnaposto sta intero`() = checkLarge(FluidSearchPlacement.TopBar)

  @Test fun `campo in basso al 100 per cento il segnaposto resta alla sua misura`() {
    show(FluidSearchPlacement.BottomBar, fontScale = 1f).forEach {
      assertEquals(body, it.layoutInput.style.fontSize.value, 0.01f)
      assertTrue(!it.isLineEllipsized(0))
    }
  }
}
