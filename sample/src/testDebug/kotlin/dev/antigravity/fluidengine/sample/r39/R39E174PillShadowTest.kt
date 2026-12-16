package dev.antigravity.fluidengine.sample.r39

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityKind
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class], qualifiers = "it-rIT-w753dp-h1205dp-340dpi")
class R39E174PillShadowTest : R39TransferScene() {
  @Test fun ombraContinuaDoveCeraLaPillola() = checkShadow(transfers = false)

  @Test fun ombraNellaPaginaTrasferimenti() = checkShadow(transfers = true)

  private fun checkShadow(transfers: Boolean) {
    // Col titolo corto la pillola è larga circa 58 dp. Fondo uniforme, nessun altro tasto nella barra.
    activities.publish(FluidActivity("foto", FluidActivityKind.Transfer, title = "I", detail = "Da controllare",
      attention = true, onOpen = {}))
    show(glass = true) {
      if (transfers) FluidTransfersPage(emptyList(), controls)
      else FluidScreen(title = "Archivio", toolbar = { title(FluidToolbarTitleMode.Inline) }) {}
    }
    repeat(3) { shot().recycle(); advance(80) }
    val pill = compose.onNode(hasContentDescription("I") and hasClickAction())
    val old = pill.fetchSemanticsNode().boundsInWindow
    val closed = shot()
    pill.performSemanticsAction(SemanticsActions.OnClick)
    repeat(8) { advance(140); shot().recycle() }
    assertTrue(activities.expanded)
    val d = compose.density.density
    val heading = compose.onAllNodesWithContentDescription("I").fetchSemanticsNodes().maxBy { it.boundsInWindow.top }
    val top = (heading.boundsInWindow.top - 16 * d).roundToInt()
    val image = shot(if (transfers) "scheda-trasferimenti" else "scheda")
    fun light(x: Int, y: Int) = R39GlassLegibilityBench.luma(image.getPixel(x, y)) * 255
    val x = old.center.x.roundToInt()
    val side = (old.width / 2 + 8 * d).roundToInt()
    val ys = (top - (7 * d).roundToInt()) until (top - (2 * d).roundToInt())
    val middle = ys.map { light(x, it) }.average()
    // Sulla destra, sopra «Trasferimenti», l'altro bordo cade già sulla curva della scheda.
    val sides = ys.map { if (transfers) light(x - side, it) else (light(x - side, it) + light(x + side, it)) / 2 }.average()
    val ground = light(x, 2)
    println("pillola=$old scheda=$top fondo=$ground ombra ai lati=$sides in mezzo=$middle")
    assertTrue("ombra presente", ground - sides > 1)
    assertTrue("gradino nell'ombra: $middle contro $sides", abs(middle - sides) < 2)
    // La discontinuità era netta anche 24 dp sopra la scheda, ai lati della vecchia capsula.
    for (edge in listOf(old.left - 5 * d, old.right + 5 * d)) {
      val y = (top - 24 * d).roundToInt()
      val jump = (-8..8).maxOf { abs(light(edge.roundToInt() + it, y) - light(edge.roundToInt() + it + 1, y)) }
      assertTrue("gradino al bordo $edge: $jump", jump < 2)
    }
    compose.runOnIdle { activities.collapse() }
    repeat(8) { advance(140); shot().recycle() }
    assertTrue(old == pill.fetchSemanticsNode().boundsInWindow)
    val back = shot()
    val rim = old.center.x.roundToInt()
    val bottom = old.bottom.roundToInt()
    assertTrue("il vetro torna", (-6..6).all { dy ->
      abs(R39GlassLegibilityBench.luma(closed.getPixel(rim, bottom + dy)) -
        R39GlassLegibilityBench.luma(back.getPixel(rim, bottom + dy))) < 0.02f
    })
  }
}
