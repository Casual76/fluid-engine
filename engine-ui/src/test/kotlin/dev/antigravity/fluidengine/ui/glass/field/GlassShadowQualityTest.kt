package dev.antigravity.fluidengine.ui.glass.field

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4 · B1 (diagnosi `sessioni/movimento/ombre-pop`, scelta del 28/11: «sempre piena, si assottiglia solo la lente»).
 *
 * Fino a R8 l'ombra del vetro `Liquid` seguiva la qualità ([FluidGlassQuality]): quando la pagina comincia a scorrere
 * veloce la qualità scende **in un fotogramma** a 0,25 e l'ombra perdeva i tre quarti di colpo; durante un cambio di
 * pagina il tetto delle transizioni (0,25 fisso) la teneva a un quarto e il ritorno, non osservato, la lasciava lì fino al
 * primo ridisegno. Apple non assottiglia l'ombra. Adesso la qualità scala la lente (spostamento, frangia, filo e
 * riflesso) e la sfocatura; l'ombra resta quella del vetro fermo, a qualunque qualità.
 */
class GlassShadowQualityTest {

  private class Case(val name: String, val role: GlassRole, val w: Float, val h: Float, val optics: GlassOptics)

  private val cases = listOf(
    Case("tasto", GlassRole.Interactive, 44f, 44f, GlassDefaults.buttonOptics()),
    Case("capsula", GlassRole.Floating, 156f, 56f, GlassDefaults.optics(GlassRole.Floating)),
    Case("menu", GlassRole.Modal, 170f, 192f, GlassDefaults.panelOptics(compact = true)),
  )

  private fun recipe(c: Case, dark: Boolean, texture: Float, quality: Float): GlassRecipe = glassRecipe(
    role = c.role, widthDp = c.w, heightDp = c.h, darkSide = dark, optics = c.optics, quality = quality,
    adaptive = if (texture.isNaN()) null else GlassAdaptiveMaterial().measure(0.85f, 0.1f, texture, Color(0.85f, 0.85f, 0.85f)),
  )

  @Test
  fun lOmbraNonSegueLaQualita() {
    var checked = 0
    for (c in cases) for (dark in listOf(false, true)) for (texture in listOf(Float.NaN, 0f, 1f)) {
      val full = recipe(c, dark, texture, 1f)
      assertTrue("${c.name}: il vetro fermo ha l'ombra", full.drawsShadow)
      for (q in listOf(FluidGlassQuality.ScrollingFloor, 0.5f, 0f)) {
        val low = recipe(c, dark, texture, q)
        val where = "${c.name} scuro=$dark trama=$texture qualità=$q"
        assertEquals("$where: contatto", full.shadowContactAlpha, low.shadowContactAlpha, 0f)
        assertEquals("$where: ambiente", full.shadowAmbientAlpha, low.shadowAmbientAlpha, 0f)
        assertEquals("$where: raggio del contatto", full.shadowContactRadiusDp, low.shadowContactRadiusDp, 0f)
        assertEquals("$where: raggio dell'ambiente", full.shadowAmbientRadiusDp, low.shadowAmbientRadiusDp, 0f)
        assertEquals("$where: scostamento", full.shadowOffsetYDp, low.shadowOffsetYDp, 0f)
        assertEquals("$where: colore", full.shadowColor, low.shadowColor)
        checked++
      }
    }
    assertEquals(3 * 2 * 3 * 3, checked)
  }

  @Test
  fun siAssottigliaSoloLaLente() {
    for (c in cases) for (dark in listOf(false, true)) {
      val full = recipe(c, dark, Float.NaN, 1f)
      val low = recipe(c, dark, Float.NaN, FluidGlassQuality.ScrollingFloor)
      // La lente scende a un quarto, il filo e il riflesso con lei, la sfocatura verso il suo pavimento.
      assertEquals("${c.name}: spostamento", full.refractionDp * FluidGlassQuality.ScrollingFloor, low.refractionDp, 1e-4f)
      assertEquals("${c.name}: filo", full.rimDark.alpha * FluidGlassQuality.ScrollingFloor, low.rimDark.alpha, 1f / 255f + 1e-4f)
      assertEquals("${c.name}: riflesso", full.reflexStrength * FluidGlassQuality.ScrollingFloor, low.reflexStrength, 1e-4f)
      assertTrue("${c.name}: sfocatura", low.blurDp < full.blurDp)
      // Il velo non cambia mai, come prima.
      assertEquals("${c.name}: velo", full.veilColor, low.veilColor)
    }
  }

  @Test
  fun quandoLaPaginaPartePerUnLancioLOmbraNonCambiaFraDueFotogrammi() {
    // Il livello vero di una pagina: giù subito al primo fotogramma del lancio, poi su con la rampa alla fine.
    val quality = FluidGlassQuality()
    val c = cases[1]
    fun total() = recipe(c, false, Float.NaN, quality.level).let { it.shadowContactAlpha + it.shadowAmbientAlpha }
    val rest = total()
    var worst = 0f
    var previous = rest
    val deltas = listOf(0f, 200f, 200f, 120f, 60f, 30f, 10f, 0f, 0f, 0f)
    for (delta in deltas) {
      quality.onScrollDelta(delta)
      val now = total()
      worst = maxOf(worst, kotlin.math.abs(now - previous))
      previous = now
    }
    println("M4B1 | ombra a riposo $rest, salto più grande fra due fotogrammi del lancio $worst")
    assertEquals("nessun salto d'ombra fra due fotogrammi", 0f, worst, 1e-6f)
  }
}
