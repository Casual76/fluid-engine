package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassMaterialAccessibility
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.liquidVariant
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidClearDim
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidVariant
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedBody
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/**
 * R40 · E1 · Il limpido con scurimento e lente scelti dall'app (`FluidGlass.clear`), tutto ciò che è puro: i valori di
 * serie non si muovono, la goccia senza scurimento ha i numeri del prototipo, è la stessa in viaggio e da ferma, e cede
 * alle impostazioni di accessibilità come il limpido di serie.
 */
class R40E1ClearGlassTest {

  private val optics = GlassDefaults.optics(GlassRole.Floating).sanitized()
  private val neutral =
    GlassTint(overlay = Color.Transparent, fallback = Color.Transparent, hairline = Color.Transparent, mode = GlassTintMode.Neutral)

  /** La goccia della pagina «Sabbia» fuori dall'apertura, e quella dell'apertura. */
  private val drop = FluidGlass.clear(dimming = 0f, magnification = 0.22f).liquidVariant
  private val opening = FluidGlass.clear(dimming = 0f, magnification = 0.19f, refraction = 0.62f).liquidVariant

  private fun numbers(r: GlassRecipe): List<Any> = listOf(
    r.saturation, r.blurDp, r.mix, r.paddingDp, r.captureScale, r.thicknessDp, r.refractionDp, r.dome, r.dispersion,
    r.magnify, r.materialize, r.veilColor, r.veilAdapt, r.tintColor, r.tintMode, r.tintFollow, r.bodyShade,
    r.bodyShadeDepthDp, r.bodyShadeLeanX, r.bodyShadeLeanY, r.dim, r.grain, r.aa, r.rimWidthDp, r.rimDark, r.rimFeather,
    r.rimLift, r.reflexDirX, r.reflexDirY, r.reflexHalfWidth, r.reflexOppositeHalfWidth, r.reflexStrength,
    r.reflexDepthDp, r.reflexFloor, r.reflexHalo, r.lightColor, r.glowPeak, r.glowFill, r.shadowContactRadiusDp,
    r.shadowAmbientRadiusDp, r.shadowOffsetXDp, r.shadowOffsetYDp, r.shadowContactAlpha, r.shadowAmbientAlpha,
    r.shadowColor, r.deniedSolid,
  )

  private fun still(
    variant: GlassLiquidVariant,
    dark: Boolean = false,
    shortDp: Float = 120f,
    access: GlassMaterialAccessibility = GlassMaterialAccessibility.Default,
  ) = glassRecipe(GlassRole.Floating, shortDp, shortDp, dark, variant = variant, optics = optics, accessibility = access)

  private fun moving(variant: GlassLiquidVariant, motion: Float, dark: Boolean = false, shortDp: Float = 120f) =
    physicsLiquidRecipe(
      role = GlassRole.Floating, material = PhysicsMaterialSource(null, optics).at(1f), shortDp = shortDp, darkSide = dark,
      amount = 1f, quality = 1f, press = 0f, tint = neutral, tintFrom = null, tintBlend = 1f, nested = false,
      motion = motion, variant = variant,
    )

  // ---- Di serie -----------------------------------------------------------------------------------------------

  @Test fun `senza scelte e il limpido di prima, la stessa istanza`() {
    assertSame(FluidGlass.Clear, FluidGlass.clear())
    assertSame(FluidGlass.Clear, FluidGlass.clear(dimming = 0.35f, magnification = 0f, refraction = 1f))
    assertSame(FluidGlass.Clear, FluidGlass.clear(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN))
    assertEquals(GlassLiquidVariant.Clear, FluidGlass.Clear.liquidVariant)
    assertEquals("FluidGlass.Clear", FluidGlass.Clear.toString())
    assertEquals(listOf(GlassLiquidVariant.Regular, GlassLiquidVariant.Clear), GlassLiquidVariant.entries)
  }

  /** I numeri del limpido di prima della R40, scritti qui a mano: la luce, il filo e lo scurimento non si muovono. */
  @Test fun `il limpido di serie tiene i numeri di prima, da fermo e in viaggio`() {
    for (dark in listOf(false, true)) {
      val clear = still(GlassLiquidVariant.Clear, dark)
      assertEquals(0.35f, clear.dim, 0f)
      assertEquals(0f, clear.magnify, 0f)
      assertEquals(0f, clear.veilColor.alpha, 0f)
      assertEquals(0.6f, clear.rimWidthDp, 0f)
      assertEquals(if (dark) 0.20f else 0.12f, clear.reflexStrength, 1e-6f)
      assertEquals(0f, clear.reflexDirX, 0f)
      assertEquals(-1f, clear.reflexDirY, 0f)
      // Tutto ciò che non è mescola, velo e scurimento è della lastra di serie, bit per bit.
      val regular = still(GlassLiquidVariant.Regular, dark)
      regular.mix = clear.mix
      regular.veilColor = clear.veilColor
      regular.veilAdapt = clear.veilAdapt
      regular.dim = clear.dim
      assertEquals(numbers(regular), numbers(clear))
      // In viaggio prende la lente del viaggio, come nella 4.0 prima di E1.
      val travel = GlassLiquidProfile.Default.travel
      val fast = moving(GlassLiquidVariant.Clear, 1f, dark)
      assertEquals(travel.magnify, fast.magnify, 0f)
      assertEquals(clear.refractionDp * (1f + travel.bend), fast.refractionDp, 1e-5f)
      assertEquals(numbers(clear), numbers(moving(GlassLiquidVariant.Clear, 0f, dark)))
    }
  }

  // ---- La goccia senza scurimento ----------------------------------------------------------------------------

  @Test fun `su un fondo bianco la goccia non scurisce, il limpido di serie si`() {
    assertEquals(Color.White, glassPaintedBody(still(drop), Color.White))
    val stock = glassPaintedBody(still(GlassLiquidVariant.Clear), Color.White)
    assertEquals(0.65f, stock.red, 1f / 255f)
  }

  @Test fun `la goccia ha i numeri del prototipo su tutti e due i lati`() {
    for (dark in listOf(false, true)) {
      val r = still(drop, dark)
      assertEquals(0f, r.dim, 0f)
      assertEquals(1f, r.mix, 0f)
      assertEquals(0.22f, r.magnify, 0f)
      assertEquals(0.95f, r.rimWidthDp, 0f)
      assertEquals(if (dark) 0.72f else 0.62f, r.reflexStrength, 1e-6f)
      assertEquals(0.95f, r.reflexHalfWidth, 0f)
      assertEquals(0.55f, r.reflexOppositeHalfWidth, 0f)
      assertEquals(5f, r.reflexDepthDp, 0f)
      assertEquals(0.30f, r.reflexHalo, 0f)
      assertEquals(if (dark) 0.78f else 0.46f, r.rimDark.alpha, 1f / 255f)
      // Il riflesso guarda in alto a sinistra: il verso della pagina, (−0,67; −0,74), reso unitario.
      assertEquals(1f, hypot(r.reflexDirX, r.reflexDirY), 1e-4f)
      assertEquals(0.67f / 0.74f, r.reflexDirX / r.reflexDirY, 1e-3f)
      assertTrue(r.reflexDirX < 0f && r.reflexDirY < 0f)
      // Il velo bianco c'è solo sullo scuro.
      assertEquals(if (dark) 0.085f else 0f, r.veilColor.alpha, 0.5f / 255f + 1e-4f)
      if (dark) assertEquals(Color.White, r.veilColor.copy(alpha = 1f))
      // Lente e ombra sono quelle della lastra: cambiano solo ingrandimento e luce.
      val stock = still(GlassLiquidVariant.Clear, dark)
      assertEquals(stock.refractionDp, r.refractionDp, 0f)
      assertEquals(stock.shadowAmbientAlpha, r.shadowAmbientAlpha, 0f)
      assertEquals(stock.paddingDp, r.paddingDp, 0f)
      assertEquals(stock.captureScale, r.captureScale, 0f)
    }
    val open = still(opening)
    assertEquals(0.19f, open.magnify, 0f)
    assertEquals(still(GlassLiquidVariant.Clear).refractionDp * 0.62f, open.refractionDp, 1e-5f)
  }

  /** Togliere lo scurimento a poco a poco non ha uno scalino: a ogni centesimo ogni numero si muove poco. */
  @Test fun `fra lo scurimento di serie e nessuno scurimento la luce entra in proporzione`() {
    for (dark in listOf(false, true)) {
      var before = still(FluidGlass.clear(dimming = 0.35f).liquidVariant, dark)
      for (step in 34 downTo 0) {
        val now = still(FluidGlass.clear(dimming = step / 100f).liquidVariant, dark)
        assertTrue("dim $step", now.dim < before.dim)
        assertTrue("riflesso $step", now.reflexStrength > before.reflexStrength && now.reflexStrength - before.reflexStrength < 0.02f)
        assertTrue("filo $step", now.rimWidthDp > before.rimWidthDp && now.rimWidthDp - before.rimWidthDp < 0.02f)
        assertTrue("verso $step", abs(now.reflexDirX - before.reflexDirX) < 0.03f)
        assertTrue("velo $step", abs(now.veilColor.alpha - before.veilColor.alpha) < 0.01f)
        before = now
      }
    }
    // Chi scurisce di più tiene la luce di serie.
    val deep = still(FluidGlass.clear(dimming = 0.6f).liquidVariant)
    assertEquals(0.6f, deep.dim, 0f)
    assertEquals(0.12f, deep.reflexStrength, 1e-6f)
  }

  // ---- In viaggio come da ferma ------------------------------------------------------------------------------

  @Test fun `la goccia scelta dall'app ha la stessa ricetta da ferma e a ogni velocita`() {
    for (variant in listOf(drop, opening, FluidGlass.clear(magnification = 0.04f).liquidVariant)) {
      for (dark in listOf(false, true)) for (short in listOf(24f, 56f, 120f, 200f)) {
        val rest = numbers(still(variant, dark, short))
        for (motion in listOf(0f, 0.001f, 0.3f, 1f)) {
          assertEquals("$variant scuro=$dark $short dp, moto $motion", rest, numbers(moving(variant, motion, dark, short)))
        }
      }
    }
  }

  @Test fun `il corpo che viaggia riceve ingrandimento, riflesso e filo della goccia`() {
    val state = FluidPhysicsState(FluidFormPresets.capsule(Rect(100f, 100f, 460f, 460f)))
    val recipe = moving(drop, 0f)
    val inputs = physicsLiquidInputs(state.ensurePlan(), recipe, scale = 1f, screenDensity = 3f, paddingPx = 0f)
    assertEquals(0.22f, inputs.magnify, 0f)
    assertEquals(0f, inputs.dim, 0f)
    assertEquals(0.95f * 3f, inputs.bodyRimWidth, 1e-4f)
    assertEquals(5f * 3f, inputs.bodyReflexDepth, 1e-4f)
  }

  // ---- I ripieghi --------------------------------------------------------------------------------------------

  @Test fun `con le impostazioni di accessibilita la goccia e il limpido di serie, che si copre`() {
    val asked = listOf(
      GlassMaterialAccessibility(reduceTransparency = true),
      GlassMaterialAccessibility(contrast = 0.5f),
      GlassMaterialAccessibility(contrast = 1f),
      GlassMaterialAccessibility(reduceTransparency = true, contrast = 1f, receded = true),
    )
    for (access in asked) for (dark in listOf(false, true)) for (variant in listOf(drop, opening)) {
      assertEquals(
        "$access scuro=$dark",
        numbers(still(GlassLiquidVariant.Clear, dark, access = access)),
        numbers(still(variant, dark, access = access)),
      )
    }
    val solid = still(drop, access = GlassMaterialAccessibility(reduceTransparency = true))
    assertTrue("il velo copre: ${solid.veilColor.alpha}", solid.veilColor.alpha > 0.95f)
    // Con un contrasto appena alzato cede in parte, senza uno scalino.
    val some = still(drop, access = GlassMaterialAccessibility(contrast = 0.1f))
    assertTrue("${some.dim}", some.dim > 0f && some.dim < GlassLiquidClearDim)
    assertTrue("${some.magnify}", some.magnify > 0f && some.magnify < 0.22f)
  }

  // ---- Il tipo pubblico --------------------------------------------------------------------------------------

  @Test fun `la scelta resta con tinta e dito, e conta nell'uguaglianza`() {
    val drop = FluidGlass.clear(dimming = 0f, magnification = 0.22f)
    assertTrue(drop.isClear)
    assertEquals(drop, FluidGlass.clear(dimming = 0f, magnification = 0.22f))
    assertEquals(drop.hashCode(), FluidGlass.clear(dimming = 0f, magnification = 0.22f).hashCode())
    assertNotEquals(drop, FluidGlass.Clear)
    val dressed = drop.tint(Color.Red).interactive()
    assertEquals(drop.liquidVariant, dressed.liquidVariant)
    assertEquals(drop, dressed.tint(null).interactive(false))
    assertEquals("FluidGlass.clear(dimming=0.0, magnification=0.22, refraction=1.0)", drop.toString())
  }

  @Test fun `i valori fuori misura si fermano al limite`() {
    val far = FluidGlass.clear(dimming = 4f, magnification = 3f, refraction = -1f).liquidVariant
    assertEquals(GlassLiquidVariant(isClear = true, dimming = 1f, magnification = 0.5f, refraction = 0f), far)
  }
}
