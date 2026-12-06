package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.104 (M-108 di Pampa Mail) · La luce del contenuto della barra laterale (`sidebarContentLight`, il 12% del colore
 * medio dello sfondo sopra il vetro) non porta il corpo scuro sopra il suo soffitto.
 *
 * Il vetro scuro dei grandi promette un corpo non più chiaro della luma 0,40 sopra un contenuto chiaro
 * (`GlassLiquidDarkCeiling`): lì il testo chiaro del tema (`#F2F2F5`) fa 5,1:1. La barra laterale del tablet e la colonna
 * `FluidSidebar` ci aggiungevano il 12% del colore medio dello sfondo: sopra una pagina bianca il 12% di bianco, e il
 * corpo da `#66666A` saliva a `#78787C`, dove lo stesso testo fa 3,9:1 (e la voce scelta di Pampa Mail in scuro ancora
 * meno). Dalla F8.104 la luce, sul lato scuro, si ferma alla luma del soffitto con la sua tinta.
 *
 * La regola è una funzione pura (`sidebarContentLightColor`), che sulla base non c'è: la prova la cerca per riflessione
 * e, se manca, usa la regola della base (il colore medio tal quale), così cade sull'asserzione e non sulla compilazione.
 */
class F8p104SidebarLightTest {

  private fun light(color: Color, darkness: Float): Color {
    val method = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSidebarKt").declaredMethods
      .firstOrNull { it.name.startsWith("sidebarContentLightColor") } ?: return color
    method.isAccessible = true
    val packed = method.invoke(null, color.value.toLong(), darkness) as Long
    return Color(packed.toULong())
  }

  private fun luma(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

  private fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

  private fun contrast(a: Color, b: Color): Float {
    fun l(c: Color) = 0.2126f * linear(c.red) + 0.7152f * linear(c.green) + 0.0722f * linear(c.blue)
    val hi = maxOf(l(a), l(b)); val lo = minOf(l(a), l(b))
    return (hi + 0.05f) / (lo + 0.05f)
  }

  /** Il corpo del vetro scuro dei grandi al soffitto sopra il bianco: il velo `#36363C` alla luma 0,40. */
  private val ceilingBody: Color = run {
    val veil = Color(0xFF36363C)
    val alpha = (1f - 0.40f) / (1f - luma(veil))
    veil.copy(alpha = alpha).compositeOver(Color.White)
  }

  @Test fun `sul lato scuro sopra il bianco la luce non porta il corpo sopra il soffitto`() {
    val lit = light(Color.White, darkness = 1f).copy(alpha = 0.12f).compositeOver(ceilingBody)
    val text = contrast(Color(0xFFF2F2F5), lit)
    println("F8p104SidebarLight corpo ${luma(ceilingBody)}, con la luce ${luma(lit)}, testo chiaro ${"%.2f".format(text)}:1")
    assertTrue("la luce porta il corpo a luma ${luma(lit)} sopra il soffitto 0,40", luma(lit) <= 0.40f + 0.002f)
    assertTrue("il testo chiaro del tema sotto 4,5:1 sul corpo con la luce: $text", text >= 4.5f)
  }

  @Test fun `la luce resta quella di prima sul lato chiaro e sopra uno sfondo scuro`() {
    // Il lato chiaro: il colore medio com'è, anche bianco.
    assertEquals(Color.White, light(Color.White, darkness = 0f))
    // Uno sfondo scuro (la pagina e la lista scura di Pampa Mail) sta già sotto il soffitto: non cambia.
    val page = Color(0xFF1C1C1E)
    assertEquals(page, light(page, darkness = 1f))
    // La tinta resta: un colore chiaro si scurisce, non diventa grigio.
    val sky = light(Color(0xFF9AD0FF), darkness = 1f)
    assertTrue("la luce perde la tinta: $sky", sky.blue > sky.red && sky.blue > sky.green)
  }
}
