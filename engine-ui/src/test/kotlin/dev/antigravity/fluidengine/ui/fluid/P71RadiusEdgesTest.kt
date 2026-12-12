package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsShadowCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * P-71, dopo il riesame (D1 e D2) · I raggi ai bordi: infinito, non specificato, NaN, negativo.
 * - `Dp.Infinity` e ogni raggio oltre il tetto (`FluidPopoverRadiusLimit`, 1024 dp) valgono il tetto finito, che a riposo e' sempre la capsula
 *   (metà del lato più corto): nessuna parte della catena riceve un infinito.
 * - `Dp.Unspecified` e ogni NaN valgono il raggio di serie, [FluidPopoverRadius]; un negativo (anche `-Infinity`) vale zero.
 * - L'ombra del ripiego (`PhysicsShadowCache`) con un raggio oltre metà lato, anche infinito, e' quella della capsula; con un
 *   NaN quella del rettangolo. Prima un infinito dava il rettangolo (alfa 146 all'angolo, contro 2 della capsula): prova
 *   del revisore `RiesameP71ShadowTest`, portata qui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class P71RadiusEdgesTest {

  /** Il tetto, scritto qui come numero: la prova compila anche sul codice di prima, e lì è rossa. */
  private val limit = 1024.dp

  private fun cornerAlpha(radius: Float): Int {
    val image = PhysicsShadowCache().obtain(600f, 200f, radius, 20f)!!
    val map = image.toPixelMap()
    // Il punto dell'angolo del pannello (pad = 2 * blur = 40, a mezza risoluzione = 20), un poco dentro il rettangolo.
    return (map[24, 24].alpha * 255).toInt()
  }

  @Test fun unRaggioInfinitoDalPortaleDiventaIlTettoFinito() {
    val resolved = fluidPopoverRadiusOrDefault(Dp.Infinity)
    assertTrue("finito: $resolved", resolved.value.isFinite())
    assertEquals(limit, resolved)
    assertEquals(limit, fluidPopoverRadiusOrDefault(Dp(Float.MAX_VALUE)))
    assertEquals(limit, fluidPopoverRadiusOrDefault(5_000.dp))
    assertEquals("sotto il tetto resta com'e'", 32.dp, fluidPopoverRadiusOrDefault(32.dp))
  }

  @Test fun nonSpecificatoENaNValgonoIlRaggioDiSerie() {
    assertEquals(FluidPopoverRadius, fluidPopoverRadiusOrDefault(null))
    assertEquals(FluidPopoverRadius, fluidPopoverRadiusOrDefault(Dp.Unspecified))
    assertEquals(FluidPopoverRadius, fluidPopoverRadiusOrDefault(Dp(Float.NaN)))
    assertEquals(FluidPopoverRadius, fluidPopoverRadiusOrDefault(Dp(-Float.NaN)))
  }

  @Test fun unNegativoValeZero() {
    assertEquals(0.dp, fluidPopoverRadiusOrDefault((-8).dp))
    assertEquals(0.dp, fluidPopoverRadiusOrDefault(-Dp.Infinity))
  }

  @Test fun ilTettoEPiuDellaMetaDiOgniPannello() {
    // Un pannello e' largo al piu' 620 dp: la metà del lato più corto non arriva mai al tetto, quindi il tetto e' la capsula.
    assertTrue(limit > 620.dp / 2)
    val pane = Rect(0f, 0f, 600f, 180f)
    assertEquals(90f, fluidPopoverRestRadiusPx(Float.POSITIVE_INFINITY, pane), 0f)
    assertEquals(0f, fluidPopoverRestRadiusPx(Float.NaN, pane), 0f)
  }

  @Test fun ombraDiUnRaggioInfinitoComeQuellaDellaCapsula() {
    val capsule = cornerAlpha(100f)
    val huge = cornerAlpha(10_000f)
    val infinite = cornerAlpha(Float.POSITIVE_INFINITY)
    val rectangle = cornerAlpha(0f)
    println("P71 alfa dell'ombra all'angolo: capsula=$capsule enorme=$huge infinito=$infinite rettangolo=$rectangle nan=${cornerAlpha(Float.NaN)}")
    assertEquals("enorme finito = capsula", capsule, huge)
    assertEquals("infinito = capsula", capsule, infinite)
    assertEquals("NaN = rettangolo, come zero", rectangle, cornerAlpha(Float.NaN))
    assertTrue("la capsula e il rettangolo si distinguono ($capsule, $rectangle)", rectangle - capsule > 50)
  }
}
