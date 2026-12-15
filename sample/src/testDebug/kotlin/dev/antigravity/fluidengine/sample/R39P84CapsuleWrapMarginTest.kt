package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frames
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSizing
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-84 (PampAI): al 200% su un telefono da 320–360 dp l'etichetta di un tasto a capsula va a capo e la capsula
 * diventa alta quanto il testo: le righe toccano il bordo di sopra e di sotto. Richiesta: a capo, la capsula tiene sopra e
 * sotto il margine verticale della sua taglia e il testo resta al centro; su una riga non cambia niente.
 *
 * Il margine della taglia è quello che la capsula alta `minHeight` lascia attorno a una riga **col testo di serie**:
 * `(minHeight − riga a scala 1) / 2`, 12,5 dp in un tasto da 48 col corpo da 23. Qui, per un [FluidGlassButton]
 * flessibile (che prende tutta la riga) e un [FluidButton] pieno in ogni taglia d'ambiente: a capo (al 200% largo
 * 200 dp, al 100% largo 140) il margine sopra e sotto
 * l'etichetta è almeno quello e i due sono uguali (al centro); su una riga (al 100% e al 200%) la capsula è alta
 * `max(minHeight, testo)` e il testo è al centro, come prima (la stessa prova passa sulla base).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R39P84CapsuleWrapMarginTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Test fun `a capo al 200 per cento la capsula tiene il margine della taglia`() =
    wrapped(fontScale = 2f, width = 200, sizes = listOf(FluidGlassSize.Regular))

  @Test fun `a capo al 100 per cento in ogni taglia la capsula tiene il margine della taglia`() =
    wrapped(fontScale = 1f, width = 140, sizes = FluidGlassSize.entries)

  @Test fun `su una riga al 100 per cento non cambia niente`() = singleLine(fontScale = 1f)

  @Test fun `su una riga al 200 per cento non cambia niente`() = singleLine(fontScale = 2f)

  private class Measured(
    val tag: String, val button: Rect, val text: Rect, val layout: TextLayoutResult, val minHeight: Float, val box: Float,
  )

  private fun show(label: String, fontScale: Float, width: Int?, sizes: List<FluidGlassSize>): List<Measured> {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val wide = if (width != null) Modifier.width(width.dp) else Modifier
            for (size in sizes) {
              CompositionLocalProvider(LocalFluidGlassSize provides size) {
                FluidGlassButton(label, onClick = {}, modifier = wide.testTag("$Glass-$size"), sizing = FluidButtonSizing.Flexible)
                FluidButton(label, onClick = {}, modifier = wide.testTag("$Filled-$size"))
              }
            }
          }
        }
      }
    }
    compose.frames(40)
    val dp = compose.activity.resources.displayMetrics.density
    val texts = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
    return sizes.flatMap { size -> listOf("$Glass-$size" to size, "$Filled-$size" to size) }.map { (tag, size) ->
      val button = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      val text = texts.single { button.contains(it.boundsInRoot.center) }
      val results = ArrayList<TextLayoutResult>()
      text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
      val minHeight = if (tag.startsWith(Glass)) size.buttonHeight else FluidButtonDefaults.height(FluidButtonDefaults.sizeFor(size))
      // Il tasto di vetro sotto i 48 dp occupa comunque 48 dp d'altezza (`fluidTouchTarget`), con la capsula al centro.
      val box = if (tag.startsWith(Glass)) max(minHeight.value, 48f) else minHeight.value
      Measured(tag, button, text.boundsInRoot, results.single(), minHeight.value * dp, box * dp)
    }
  }

  private fun wrapped(fontScale: Float, width: Int, sizes: List<FluidGlassSize>) {
    val dp = compose.activity.resources.displayMetrics.density
    val problems = ArrayList<String>()
    val notes = ArrayList<String>()
    for (m in show(WrapLabel, fontScale, width, sizes)) {
      val name = "${m.tag} ${(fontScale * 100).toInt()}%"
      val layout = m.layout
      if (layout.lineCount < 2) problems += "$name: l'etichetta non va a capo (${layout.lineCount} riga): la prova non prova niente"
      // La riga col testo di serie: l'altezza di riga dello stile a scala 1 (in sp, che a scala 1 sono dp).
      val line = layout.layoutInput.style.lineHeight.value * dp
      val expected = floor((m.minHeight - line) / 2f)
      val top = m.text.top - m.button.top
      val bottom = m.button.bottom - m.text.bottom
      notes += "$name: ${layout.lineCount} righe, capsula ${f(m.button.height / dp)} dp, sopra ${f(top / dp)} dp, sotto ${f(bottom / dp)} dp, margine della taglia ${f(expected / dp)} dp"
      if (top < expected - 0.5f * dp) problems += "$name: sopra ${f(top / dp)} dp, la taglia ne chiede ${f(expected / dp)}"
      if (bottom < expected - 0.5f * dp) problems += "$name: sotto ${f(bottom / dp)} dp, la taglia ne chiede ${f(expected / dp)}"
      if (abs(top - bottom) > 1.5f) problems += "$name: il testo non è al centro (sopra ${f(top / dp)} dp, sotto ${f(bottom / dp)} dp)"
    }
    println("R39 P-84 a capo: " + notes.joinToString("; "))
    assertTrue("margini della capsula a capo:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  private fun singleLine(fontScale: Float) {
    val dp = compose.activity.resources.displayMetrics.density
    val problems = ArrayList<String>()
    val notes = ArrayList<String>()
    for (m in show(ShortLabel, fontScale, width = null, sizes = FluidGlassSize.entries)) {
      val name = "${m.tag} ${(fontScale * 100).toInt()}%"
      if (m.layout.lineCount != 1) problems += "$name: l'etichetta corta va a capo (${m.layout.lineCount} righe)"
      val top = m.text.top - m.button.top
      val bottom = m.button.bottom - m.text.bottom
      val left = m.text.left - m.button.left
      val right = m.button.right - m.text.right
      val height = max(m.box, m.text.height)
      notes += "$name: capsula ${f(m.button.width / dp)}×${f(m.button.height / dp)} dp, testo alto ${f(m.text.height / dp)} dp, " +
        "sopra ${f(top / dp)} sotto ${f(bottom / dp)} sinistra ${f(left / dp)} destra ${f(right / dp)} dp"
      // Come prima: alta quanto la taglia o quanto il testo, senza margine in più sopra e sotto.
      if (abs(m.button.height - height) > 1f) problems += "$name: capsula alta ${f(m.button.height / dp)} dp, era ${f(height / dp)}"
      if (abs(top - bottom) > 1.5f) problems += "$name: il testo non è al centro in verticale (sopra ${f(top / dp)}, sotto ${f(bottom / dp)})"
      if (abs(left - right) > 1.5f) problems += "$name: il testo non è al centro in orizzontale (sinistra ${f(left / dp)}, destra ${f(right / dp)})"
      if (fontScale == 1f && m.tag.startsWith(Filled)) {
        // Al 100% c'è posto: il margine laterale del pieno è quello di serie (14/18/22), come prima. Il vetro flessibile
        // prende tutta la riga, e lì basta che il testo stia al centro.
        val size = FluidGlassSize.valueOf(m.tag.substringAfterLast('-'))
        val comfortable = FluidButtonDefaults.horizontalPadding(FluidButtonDefaults.sizeFor(size)).value
        if (abs(left - comfortable * dp) > 1f) problems += "$name: margine laterale ${f(left / dp)} dp, di serie è $comfortable"
      }
    }
    println("R39 P-84 una riga: " + notes.joinToString("; "))
    assertTrue("capsule su una riga cambiate:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  private fun f(value: Float) = "%.1f".format(value)

  private companion object {
    /** Tre parole: vanno a capo agli spazi, come le etichette vere di PampAI («Rigenera la risposta»). */
    const val WrapLabel = "Rigenera la risposta"
    const val ShortLabel = "Invia"
    const val Glass = "p84:vetro"
    const val Filled = "p84:pieno"
  }
}
