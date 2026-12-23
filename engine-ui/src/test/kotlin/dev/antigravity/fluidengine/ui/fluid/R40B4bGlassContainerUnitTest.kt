package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** R40-B4b · La parte pura: quanto il contenitore si sposta crescendo (CV-20) e che luce ha ogni lastra (FW-27). */
class R40B4bGlassContainerUnitTest {

  private fun shift(x: Float, y: Float, from: IntSize, to: IntSize) = fluidGlassPageShift(Offset(x, y), from, to)

  @Test fun `la pagina si sposta nel contenitore solo quanto lui e' cresciuto o si e' stretto`() {
    val small = IntSize(200, 100)
    val large = IntSize(373, 100)
    assertEquals("alla fine, cresce", Offset(173f, 0f), shift(173f, 0f, small, large))
    assertEquals("alla fine, si stringe", Offset(-173f, 0f), shift(-173f, 0f, large, small))
    assertEquals("al centro", Offset(87f, 0f), shift(86.6f, 0f, small, large))
    assertEquals("all'inizio", Offset.Zero, shift(0f, 0f, small, large))
    assertEquals("in basso", Offset(0f, 60f), shift(0f, 60f, small, IntSize(200, 160)))
  }

  @Test fun `cio' che il contenitore non deve alla sua misura non conta`() {
    val small = IntSize(200, 100)
    val large = IntSize(373, 100)
    assertEquals("spostato e basta", Offset.Zero, shift(400f, -30f, small, small))
    assertEquals("spostato dall'altra parte", Offset.Zero, shift(-40f, 0f, small, large))
    assertEquals("cresciuto e spostato di piu'", Offset(173f, 0f), shift(400f, 0f, small, large))
    assertEquals("un numero che non c'e'", Offset.Zero, shift(Float.NaN, Float.POSITIVE_INFINITY, small, IntSize(373, 200)))
  }

  @Test fun `ogni lastra ha la sua luce, un'unione ne ha una sola`() {
    val off = FluidDim(false, 0.38f)
    val lit = FluidDim(true, 0.38f)
    val pair = Any()
    assertTrue("nessuno si spegne", fluidGlassSlabLights(listOf(null, pair)) { null }.isEmpty())

    val free = fluidGlassSlabLights(listOf(null, null)) { i -> if (i == 0) off else lit }
    assertEquals(listOf(listOf(off), listOf(lit)), free)

    val union = fluidGlassSlabLights(listOf(pair, pair, null)) { i -> if (i == 1) lit else off }
    assertEquals("l'unione guarda tutti e due", listOf(off, lit), union[0])
    assertEquals(union[0], union[1])
    assertEquals(listOf(off), union[2])

    val withPlain = fluidGlassSlabLights(listOf(pair, pair)) { i -> if (i == 0) off else null }
    assertTrue("con un vetro che non si spegne l'unione resta accesa", withPlain.all { it.isEmpty() })
  }

  @Test fun `la luce di una lastra e' la piu' accesa delle sue`() {
    val dims = FluidGlassSlabDims()
    fluidGlassSlabLight(listOf(FluidDim(false, 0.38f), FluidDim(true, 0.4f)), dims)
    fluidGlassSlabLight(emptyList(), dims)
    assertFalse("tutte accese", dims.any)
    fluidGlassSlabLight(listOf(FluidDim(false, 0.38f), FluidDim(false, 0.4f)), dims)
    assertTrue(dims.any)
    assertEquals(0f, dims.on[2], 0f)
    assertEquals(0.4f, dims.alpha[2], 0f)
    assertEquals(1f, dims.topOn, 0f)
    dims.clear()
    assertEquals(0, dims.count)
    repeat(12) { dims.add(1f, 1f) }
    assertEquals("mai oltre le lastre di un campo", 8, dims.count)
  }

  @Test fun `una luce nasce ferma e ai due capi ha i numeri di sempre`() {
    val off = FluidDim(false, 0.38f)
    assertEquals(0.38f, off.alpha, 0f)
    off.target = true
    off.land()
    assertEquals(1f, off.alpha, 0f)
    assertFalse(off.moving)
  }

  @Test fun `il vetro legge dalla catena se e' spento, solo nella sagoma`() {
    assertNull(fluidDimmedOf(Modifier.padding(2.dp)))
    assertNull("la sfumatura nel riquadro non e' del vetro", fluidDimmedOf(Modifier.fluidDimmed(false, 0.5f)))
    val found = fluidDimmedOf(Modifier.fluidDimmedInShape(true, 0.4f, CircleShape).padding(2.dp).fluidDimmedInShape(false, 0.38f, CircleShape))
    assertEquals("vale l'ultima", 0.38f, found!!.disabledAlpha, 0f)
    assertFalse(found.enabled)
    assertSame(CircleShape, found.shape)
  }
}
