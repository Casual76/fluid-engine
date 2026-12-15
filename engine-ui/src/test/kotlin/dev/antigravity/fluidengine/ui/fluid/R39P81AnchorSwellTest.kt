package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · P-81 · Il gonfiore dell'ancora del menu contestuale col tetto in dp, e il parametro pubblico dell'ancora.
 *
 * - [fluidContextAnchorScale] col lato lungo: fino a [FluidContextAnchorSwell] (2%) per un elemento piccolo, al piu'
 *   [FluidContextAnchorSwellCapDp] di crescita sul lato lungo per uno grande. La forma a un argomento resta il 2% di sempre
 *   (la usano le tracce del banco).
 * - [FluidContextAnchorPress]: tre valori nel companion (non un enum, le app lo possono usare in un `when` senza rami nuovi).
 * - `Modifier.fluidContextMenuAnchor(controller)` della R38 resta nel bytecode accanto a quella con `press`.
 */
class R39P81AnchorSwellTest {

  @Test fun `un elemento piccolo si gonfia del 2 per cento come prima`() {
    val density = 2f
    val cap = FluidContextAnchorSwellCapDp * density
    // 100 dp di lato lungo: il 2% sono 2 dp, sotto il tetto.
    assertEquals(1f + FluidContextAnchorSwell, fluidContextAnchorScale(1f, longSidePx = 100f * density, capPx = cap), 1e-6f)
    assertEquals(1f + FluidContextAnchorSwell / 2f, fluidContextAnchorScale(0.5f, 100f * density, cap), 1e-6f)
    assertEquals(1f, fluidContextAnchorScale(0f, 100f * density, cap), 0f)
    // La forma di prima, senza misura, non cambia.
    assertEquals(1f + FluidContextAnchorSwell, fluidContextAnchorScale(1f), 0f)
  }

  @Test fun `un elemento grande cresce al piu' del tetto in dp sul lato lungo`() {
    val density = 2.625f
    val cap = FluidContextAnchorSwellCapDp * density
    for (longDp in listOf(400f, 800f, 1600f)) {
      val long = longDp * density
      val s = fluidContextAnchorScale(1f, long, cap)
      val growthDp = (s - 1f) * longDp
      assertEquals("$longDp dp: la crescita e' il tetto", FluidContextAnchorSwellCapDp, growthDp, 1e-3f)
      assertTrue("e meno del 2%", s < 1f + FluidContextAnchorSwell)
    }
    // Fra il piccolo e il grande non c'e' un salto: a 300 dp il 2% e' proprio il tetto.
    val edge = FluidContextAnchorSwellCapDp / FluidContextAnchorSwell
    assertEquals(1f + FluidContextAnchorSwell, fluidContextAnchorScale(1f, edge * density, cap), 1e-5f)
  }

  @Test fun `il tetto vale anche a meta' pressione e fuori corsa la scala resta nei limiti`() {
    val cap = FluidContextAnchorSwellCapDp
    val s = fluidContextAnchorScale(0.5f, 800f, cap)
    assertEquals(1f + cap / 800f / 2f, s, 1e-6f)
    assertEquals(fluidContextAnchorScale(1f, 800f, cap), fluidContextAnchorScale(1.3f, 800f, cap), 0f)
    assertEquals(1f, fluidContextAnchorScale(-0.2f, 800f, cap), 0f)
    // Senza misura (0) il 2% di sempre.
    assertEquals(1f + FluidContextAnchorSwell, fluidContextAnchorScale(1f, 0f, cap), 0f)
  }

  @Test fun `i tre modi della pressione sono distinti e si leggono`() {
    val all = listOf(FluidContextAnchorPress.Delayed, FluidContextAnchorPress.Immediate, FluidContextAnchorPress.GlowOnly)
    assertEquals(3, all.toSet().size)
    assertEquals("FluidContextAnchorPress.Delayed", FluidContextAnchorPress.Delayed.toString())
    assertTrue(FluidContextAnchorPress.Delayed.delayed && FluidContextAnchorPress.Delayed.swells)
    assertTrue(!FluidContextAnchorPress.Immediate.delayed && FluidContextAnchorPress.Immediate.swells)
    assertTrue(FluidContextAnchorPress.GlowOnly.delayed && !FluidContextAnchorPress.GlowOnly.swells)
    assertNotEquals(FluidContextAnchorPress.Delayed, FluidContextAnchorPress.GlowOnly)
  }

  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidContextMenuKt")

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  @Test fun `la firma della R38 di fluidContextMenuAnchor resta, accanto a quella con press`() {
    val anchors = owner.declaredMethods.filter { it.name == "fluidContextMenuAnchor" }
    val old = anchors.filter { realParams(it) == listOf(Modifier::class.java, FluidContextMenuController::class.java) }
    assertEquals("la firma della R38: ${anchors.map { realParams(it) }}", 1, old.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(old.single().modifiers))
    val next = anchors.filter {
      realParams(it) == listOf(Modifier::class.java, FluidContextMenuController::class.java, FluidContextAnchorPress::class.java)
    }
    assertEquals("la firma nuova con press in coda", 1, next.size)
  }
}
