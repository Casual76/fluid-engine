package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.ForeignPaneStage
import dev.antigravity.fluidengine.sample.GlassOnGlassStage
import dev.antigravity.fluidengine.sample.TouchLabState
import dev.antigravity.fluidengine.sample.buttons.ButtonStylesPage
import dev.antigravity.fluidengine.sample.touchLabItems
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A · I ritocchi del turno A sul Tab S9 (29/11), nel formato telefono (411 × 891 dp): le taglie dei tasti pieni in
 * «Stili e taglie», «Evidenza» intera in «Stili dei tasti» a taglia Large, niente tasti vuoti nel «Pannello di vetro», al
 * più quattro voci in un segmentato di «Accesso alle foto» e l'etichetta di un chip che segue il lato del suo vetro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R10aRitocchiTest : F8p28SegmentBase() {
  override val reportDir: String = "build/reports/r10-a"

  private fun layoutOf(node: SemanticsNode): TextLayoutResult {
    val results = ArrayList<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  private fun buttonHeight(label: String): Float =
    compose.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().first().size.height / px

  /**
   * «Controlli › Stili e taglie»: il selettore Compact / Regular / Large cambiava solo i tasti di vetro («Vetro»,
   * «Limpido», «Prominente»); «Principale», «Tinta» ed «Elimina» restavano di una misura (anche con la R9).
   */
  @Test fun stiliETaglieIlSelettoreCambiaAncheITastiPieni() {
    mountPage(dark = false) {
      val state = remember { TouchLabState() }
      // Tutta la pagina composta in una volta: la sezione sta in basso.
      LazyColumn(Modifier.fillMaxWidth().requiredHeight(6_000.dp)) { touchLabItems(state) }
    }
    val heights = LinkedHashMap<String, List<Float>>()
    for (size in listOf("Compact", "Regular", "Large")) {
      choose(size)
      heights[size] = listOf("Principale", "Tinta", "Elimina").map(::buttonHeight)
    }
    println("R10-A stili e taglie (dp): $heights")
    for (i in 0 until 3) {
      val (compact, regular, large) = listOf("Compact", "Regular", "Large").map { heights.getValue(it)[i] }
      assertTrue("tasto $i: Compact $compact < Regular $regular < Large $large", compact < regular && regular < large)
    }
  }

  /** «Stili dei tasti», la riga Large: il terzo tasto diceva «Eviden…» (anche con la R9). */
  @Test fun stiliDeiTastiEvidenzaStaInteraAncheInLarge() {
    mountPage(dark = false) { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) }
    val labels = compose.onAllNodesWithText("Evidenza", useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("Compact, Regular e Large", 3, labels.size)
    val fits = labels.map { fitOf(it, "Evidenza") }
    assertEquals("Evidenza nelle tre taglie: $fits", listOf("intera", "intera", "intera"), fits)
  }

  /** Il «Pannello di vetro» di Materiale e il pannello dell'app: due tasti capsula vuoti, senza scritta. */
  @Test fun ilPannelloDiVetroNonHaTastiVuoti() {
    mountPage(dark = false) {
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        GlassOnGlassStage()
        ForeignPaneStage()
      }
    }
    for (tag in listOf("stage-blank-pill", "foreign-blank-pill")) {
      val node = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().single()
      val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
      assertTrue("il tasto $tag ha una scritta: «$text»", !text.isNullOrBlank())
    }
  }

  /** La regola di C6: un segmentato tiene al più quattro voci. «Accesso alle foto» ne aveva cinque. */
  @Test fun accessoAlleFotoNessunSegmentatoHaPiuDiQuattroVoci() {
    mountScene("accesso-foto", dark = false)
    val groups = segmentNodes().groupBy { it.parent?.id ?: -1 }.values
    assertTrue("almeno un segmentato", groups.isNotEmpty())
    for (segments in groups) {
      val labels = segments.sortedBy { it.boundsInWindow.left }.map { labelOf(it) }
      assertTrue("voci $labels", segments.size <= 4)
    }
  }

  /**
   * «Tutto in vetro» al buio: la chip «Recenti» sul palco arancio aveva la scritta bianca su un vetro pesca (luce
   * 187–242, quasi illeggibile). Il vetro della chip gira sul lato chiaro sopra un fondo acceso, come i tasti, ma la
   * scritta restava quella del tema. Il fondo letto dalla sonda è quello del palco sotto «Recenti».
   */
  @Test fun alBuioSulPalcoAccesoLaChipHaLaScrittaScura() = chipInk(dark = true, under = Color(0xFFF2B35A))

  /** Lo stesso al rovescio: in chiaro sopra un fondo quasi nero il vetro gira sul lato scuro e la scritta va chiara. */
  @Test fun inChiaroSulFondoScuroLaChipHaLaScrittaChiara() = chipInk(dark = false, under = Color(0xFF16161A))

  private fun chipInk(dark: Boolean, under: Color) {
    val warmUp = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassProbeDiagnostics.readerForTesting = { under }
    try {
      mountPage(dark) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxWidth().height(130.dp)) {
          Box(Modifier.matchParentSize().glassBackdropSource(backdrop).background(under))
          CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrop) {
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FluidChip(label = "Tutti", selected = true, onClick = {})
              FluidChip(label = "Recenti", selected = false, onClick = {})
            }
          }
        }
      }
      // La prima lettura decide subito; il giro e l'inchiostro in meno di un secondo.
      advance(2_000)
      val node = compose.onAllNodesWithText("Recenti", useUnmergedTree = true).fetchSemanticsNodes().first()
      val color = layoutOf(node).layoutInput.style.color
      val shot = capture()
      save(shot, "chip-${theme(dark)}")
      val reading = measure(shot, node.boundsInWindow, "chip", theme(dark), 0, "Tutti|Recenti", "Recenti", false)
      println("R10-A chip ${theme(dark)}: colore $color, $reading")
      if (dark) {
        assertTrue("al buio sul vetro chiaro la scritta è scura: $color", color.luminance() < 0.2f)
      } else {
        assertTrue("in chiaro sul vetro scuro la scritta è chiara: $color", color.luminance() > 0.6f)
      }
      assertTrue("contrasto della scritta col suo vetro: ${reading.ratio}:1", reading.ratio >= TextMin)
    } finally {
      FluidGlassProbeDiagnostics.readerForTesting = null
      FluidGlassDiagnostics.warmUpEnabled = warmUp
    }
  }
}
