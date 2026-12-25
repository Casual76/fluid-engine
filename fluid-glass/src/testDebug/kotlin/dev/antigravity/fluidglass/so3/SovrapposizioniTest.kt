@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so3

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Apart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La regola di tutte le finestre nella fine (piano, 4.3): nessuna scritta e nessun comando tocca un altro, un tasto del guscio o la scheda del
 * luogo. Due cose possono stare una sopra l'altra solo se una sta **tutta** dentro l'altra (la scritta di un tasto, il nome nella scheda). Si
 * guardano le cinque finestre del percorso, col testo normale e al 200%, nelle due lingue, scheda per scheda.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, qualifiers = "it-w360dp-h780dp-port-mdpi")
class SovrapposizioniTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val fine by lazy { Fine(compose) }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val windows = listOf(DpSize(360.dp, 780.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp))

  private fun flat(r: Rect) = FluidForm.Slab(r, FluidCornerRadii.all(0f), 0f)
  private fun Rect.holds(r: Rect) = left <= r.left && top <= r.top && right >= r.right && bottom >= r.bottom

  /** Le scritte e i comandi, coi loro riquadri un poco stretti: due lettere che si sfiorano non sono una sovrapposizione. */
  private fun pieces(): List<Pair<String, Rect>> = fine.nodes(unmerged = true).filter { node ->
    val c = node.config
    node.layoutInfo.isPlaced && node.boundsInRoot.width > 4f && node.boundsInRoot.height > 4f &&
      (SemanticsProperties.Text in c || Apart in c || SemanticsActions.OnClick in c || SemanticsProperties.ProgressBarRangeInfo in c)
  }.map { node ->
    val name = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "comando"
    name.take(40) to node.boundsInRoot.deflate(2f)
  }

  private fun look(where: String, wrong: MutableList<String>) {
    val all = pieces()
    for (i in all.indices) for (j in 0 until i) {
      val (a, ra) = all[i]; val (b, rb) = all[j]
      // Due scritte nello stesso identico posto sono una sopra l'altra, anche se l'una «sta dentro» l'altra.
      val twice = ra == rb && a == b
      if (ra.overlaps(rb) && (twice || !ra.holds(rb) && !rb.holds(ra))) wrong += "$where: «$a» $ra tocca «$b» $rb"
    }
    if (fine.journey.input.scroll != 0f) return
    val stage = fine.stage
    val shell = stage.taken(Step.Engine)
    val card = fine.journey.guide.pieces.first()
    for ((name, r) in all) {
      if (name != "Indietro" && name != "Back") shell.forEach { if (Stage.distance(flat(r), it) < 0f) wrong += "$where: «$name» $r tocca il guscio ${it.frame}" }
      if (Stage.distance(flat(r), card) < 0f && !(card.frame.contains(r.topLeft) && card.frame.contains(r.bottomRight))) wrong += "$where: «$name» $r tocca la scheda ${card.frame}"
    }
    shell.forEach { if (Stage.distance(card, it) < 0f) wrong += "$where: la scheda ${card.frame} tocca il guscio ${it.frame}" }
  }

  private fun walk(tabs: List<String>, family: String) {
    fine.size = windows.first()
    fine.show()
    val wrong = ArrayList<String>()
    for (window in windows) for (scale in listOf(1f, 2f)) {
      fine.ui { fine.size = window; fine.fontScale = scale }; fine.settle(Step.Engine)
      val where = "${window.width.value.toInt()}x${window.height.value.toInt()} al ${(scale * 100).toInt()}%"
      fine.scrollTo(0f)
      for (tab in tabs) {
        fine.click(tab, exact = true); fine.frames(8)
        if (tab == tabs[2]) { fine.click(family); fine.frames(4) }
        fine.scrollTo(0f)
        look("$where, $tab", wrong)
      }
      fine.click(tabs[0], exact = true); fine.frames(6); fine.scrollTo(0f)
      // La posa rispetta la stessa regola che il guscio usa per gli altri passi; sul mezzo telefono col testo grande la scheda si scorre.
      if (!(window.height.value < 400f && scale > 1f)) assertEquals("$where: la posa", fine.stage.fit(Step.Engine, fine.scene.pose(fine.stage)), fine.scene.pose(fine.stage))
    }
    assertEquals("", wrong.distinct().joinToString("\n"))
  }

  @Test fun `niente si sovrappone nella fine, in nessuna finestra`() = walk(listOf("Codice", "Installa", "Elenco", "Misura"), "Controlli,")

  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `nothing overlaps at the end, in any window`() = walk(listOf("Code", "Install", "List", "Measure"), "Controls,")
}
