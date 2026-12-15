package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.accessibilityInfo
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frame
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frames
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.isTransparent
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.luminanceRange
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.windowShot
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingCapsule
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * R39 · M-152 (Pampa Mail, F5 giro 1, critico C2): un [FluidChip] dentro `Row` + `horizontalScroll` ha l'etichetta vuota
 * al primo fotogramma, `visibleToUser:false`, e il chip manca dall'albero di accessibilità finché la riga non si muove
 * (il tocco funziona). Visto nella barra della selezione multipla («Sposta in…»), sull'emulatore, due volte su due.
 *
 * Qui la riga di chip che scorre (sei chip, più larghi dello schermo), **senza mai muoverla**: sulla pagina piatta (la
 * pastiglia opaca), sul canvas di vetro di una pagina ambientale (la lastra di vetro vera), e dentro una
 * [FluidFloatingCapsule] (il piano flottante, dove il vetro del chip lo disegna il contenitore), col vetro vero e col
 * ripiego. A ogni fotogramma dal primo: il chip «Sposta in…» e la sua etichetta sono nell'albero di accessibilità (il
 * nodo che legge TalkBack) e visibili, nessuno strato a opacità zero sul loro cammino, e l'etichetta è disegnata (la
 * luminanza nel suo riquadro varia: lettere sul fondo). La capsula entra con la sua dissolvenza: lì si guarda da quando
 * è entrata (48 fotogrammi), il resto si stampa. I numeri di ogni fotogramma vanno nel rapporto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39M152ChipScrollRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable
  private fun Page(glass: Boolean, content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      if (!glass) {
        Box(Modifier.fillMaxSize()) { content() }
        return@FluidTheme
      }
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
          repeat(14) { i -> Box(Modifier.fillMaxWidth().height(70.dp).background(if (i % 2 == 0) Color(0xFF3366CC) else Color(0xFFEEDD88))) }
        }
        CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrop) { content() }
      }
    }
  }

  @Composable
  private fun ScrollRow() {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      for (label in Labels) FluidChip(label = label, selected = false, onClick = {})
    }
  }

  private class Reading(val frame: Int, val inTree: Boolean, val chipVisible: Boolean?, val textVisible: Boolean?,
    val transparent: Boolean, val ink: Float, val bounds: String) {
    val ok get() = inTree && chipVisible == true && textVisible == true && !transparent && ink > 0.2f
    override fun toString() =
      "f$frame albero=$inTree chip=${chipVisible} testo=${textVisible} trasparente=$transparent luminanza=${"%.2f".format(ink)} $bounds"
  }

  private fun read(frame: Int): Reading {
    val text = compose.onAllNodesWithText(Labels[0], useUnmergedTree = true).fetchSemanticsNodes().single()
    val chip: SemanticsNode? = generateSequence(text) { it.parent }.firstOrNull { SemanticsActions.OnClick in it.config }
    val (chipInfo, textInfo) = compose.runOnUiThread {
      (chip?.let { accessibilityInfo(compose.activity, it) }) to accessibilityInfo(compose.activity, text)
    }
    val shot = compose.runOnUiThread { windowShot(compose.activity) }
    return Reading(
      frame = frame,
      inTree = chipInfo != null,
      chipVisible = chipInfo?.isVisibleToUser,
      textVisible = textInfo?.isVisibleToUser,
      transparent = isTransparent(text),
      ink = luminanceRange(compose.activity, shot, text.boundsInRoot),
      bounds = "testo=${text.boundsInRoot} chip=${chip?.boundsInRoot}",
    )
  }

  /** Mostra [content], legge i fotogrammi 1–8 e il 48, e controlla dal fotogramma [from] in poi. */
  private fun check(case: String, glass: Boolean, accept: Boolean, from: Int, content: @Composable () -> Unit) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = accept)
    compose.setContent { Page(glass) { content() } }
    val readings = ArrayList<Reading>()
    for (f in 1..8) { compose.frame(); readings += read(f) }
    compose.frames(40)
    readings += read(48)
    println("R39 M-152 $case: " + readings.joinToString(" | "))
    val wrong = readings.filter { it.frame >= from && !it.ok }
    assertTrue("$case: il chip «${Labels[0]}» non c'è, o non si vede, dal fotogramma $from:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `sulla pagina piatta`() = check("pagina piatta", glass = false, accept = false, from = 1) {
    Box(Modifier.padding(top = 300.dp)) { ScrollRow() }
  }

  @Test fun `sul canvas di vetro`() = check("canvas di vetro", glass = true, accept = true, from = 1) {
    Box(Modifier.padding(top = 300.dp)) { ScrollRow() }
  }

  @Test fun `sul canvas col ripiego`() = check("canvas ripiego", glass = true, accept = false, from = 1) {
    Box(Modifier.padding(top = 300.dp)) { ScrollRow() }
  }

  @Test fun `nella capsula flottante col vetro vero`() = check("capsula vetro", glass = true, accept = true, from = 48) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
      FluidFloatingCapsule(fillWidth = true, label = "3 selezionate") { ScrollRow() }
    }
  }

  @Test fun `nella capsula flottante col ripiego`() = check("capsula ripiego", glass = true, accept = false, from = 48) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
      FluidFloatingCapsule(fillWidth = true, label = "3 selezionate") { ScrollRow() }
    }
  }

  private companion object {
    /** Le azioni della barra della selezione multipla di Mail: la fila è più larga dello schermo, e scorre. */
    val Labels = listOf("Sposta in…", "Archivia", "Etichetta", "Segna come letto", "Posticipa", "Elimina", "Inoltra", "Stampa")
  }
}
