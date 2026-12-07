package dev.antigravity.fluidengine.ui.glass.field

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassMaterialAccessibility
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.134 · Trasparenza minima cristallina (`GlassLiquidPreference`, solo estremo «Trasparente»):
 * - parità **al bit** a `preference = 0,5f` («Di serie») e per ogni valore `>= 0,5f` o `NaN` su tutte le strade;
 * - estremo «Trasparente» (`0f`) realmente cristallino sui controlli piccoli, con bordo/riflesso/lente puliti e
 *   guardia sui pallini piccoli (< 44 dp);
 * - contrasto WCAG verificato su chiaro, scuro, foto, testo, tablet `#1C1C20`, pre-giro e fogli dipinti;
 * - precedenza assoluta di `FluidSystemContrast` (medio/alto) e `GlassMaterialAccessibility`;
 * - monotonicità continua senza salti tra `0f` e `0,5f` per taglia e lato.
 */
class F8p134MinimalTransparencyTest {

  private companion object {
    val LightOnSurface = Color(0xFF121214)
    val LightOnSurfaceVariant = Color(0xFF68686E)
    val DarkOnSurface = Color(0xFFF2F2F5)
    val DarkOnSurfaceVariant = Color(0xFFAAAAB2)
    val LightPage = Color(0xFFF2F2F7)
    val DarkPage = Color(0xFF0D0D0F)
    val TabletDarkPage = Color(0xFF1C1C20)
  }

  /** Tutti i campi di [GlassRecipe] in rappresentazione bit-esatta per la parità al bit. */
  private fun rawBits(r: GlassRecipe): List<Any> = listOf(
    r.saturation.toRawBits(),
    r.blurDp.toRawBits(),
    r.mix.toRawBits(),
    r.paddingDp.toRawBits(),
    r.captureScale.toRawBits(),
    r.thicknessDp.toRawBits(),
    r.refractionDp.toRawBits(),
    r.dome.toRawBits(),
    r.dispersion.toRawBits(),
    r.magnify.toRawBits(),
    r.materialize.toRawBits(),
    r.veilColor.value,
    r.veilAdapt.toRawBits(),
    r.tintColor.value,
    r.tintMode.toRawBits(),
    r.tintFollow.toRawBits(),
    r.deniedSolid.value,
    r.bodyShade.value,
    r.bodyShadeDepthDp.toRawBits(),
    r.bodyShadeLeanX.toRawBits(),
    r.bodyShadeLeanY.toRawBits(),
    r.dim.toRawBits(),
    r.grain.toRawBits(),
    r.aa.toRawBits(),
    r.rimWidthDp.toRawBits(),
    r.rimDark.value,
    r.rimFeather.toRawBits(),
    r.rimLift.toRawBits(),
    r.reflexDirX.toRawBits(),
    r.reflexDirY.toRawBits(),
    r.reflexHalfWidth.toRawBits(),
    r.reflexOppositeHalfWidth.toRawBits(),
    r.reflexStrength.toRawBits(),
    r.reflexDepthDp.toRawBits(),
    r.reflexFloor.toRawBits(),
    r.reflexHalo.toRawBits(),
    r.lightColor.value,
    r.glowPeak.toRawBits(),
    r.glowFill.toRawBits(),
    r.shadowContactRadiusDp.toRawBits(),
    r.shadowAmbientRadiusDp.toRawBits(),
    r.shadowOffsetXDp.toRawBits(),
    r.shadowOffsetYDp.toRawBits(),
    r.shadowContactAlpha.toRawBits(),
    r.shadowAmbientAlpha.toRawBits(),
    r.shadowColor.value,
  )

  private fun linearChannel(c: Float): Double =
    if (c <= 0.04045f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

  private fun relativeLuminance(color: Color): Double =
    0.2126 * linearChannel(color.red) + 0.7152 * linearChannel(color.green) + 0.0722 * linearChannel(color.blue)

  private fun wcagContrast(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
  }

  private fun probed(luma: Float, dev: Float = 0f, texture: Float = 0f, color: Color = Color(luma, luma, luma)): GlassAdaptiveMaterial =
    GlassAdaptiveMaterial().measure(
      luminance = luma,
      deviation = dev,
      texture = texture,
      color = color,
      spread = GlassLiquidAdaptives.Shipped.darkLevelSpread,
    )

  // ---- 1. Parità al bit a «Di serie» (>= 0,5f e NaN) ---------------------------------------------------------

  @Test
  fun defaultAndAboveAreBitForBitIdenticalToLegacyAcrossEveryPath() {
    val shipped = GlassLiquidProfile.Shipped
    val legacy = shipped.copy(preference = GlassLiquidPreferences.Legacy)
    val sizes = listOf(26f to 26f, 44f to 44f, 156f to 56f, 220f to 62f, 170f to 192f, 330f to 380f)
    val probes = listOf(
      null,
      probed(0.95f, 0f, 0f, LightPage),
      probed(0.05f, 0f, 0f, DarkPage),
      probed(0.55f, 0.2f, 0.8f, Color(0.7f, 0.4f, 0.3f)),
    )
    for (pref in listOf(FluidGlassPreference.Default, 0.5f, 0.65f, 1f, Float.NaN)) {
      for (role in GlassRole.entries) {
        for ((w, h) in sizes) {
          for (dark in listOf(false, true)) {
            for (variant in GlassLiquidVariant.entries) {
              for (nested in listOf(false, true)) {
                for (probe in probes) {
                  val a = glassRecipe(
                    role = role, widthDp = w, heightDp = h, darkSide = dark, variant = variant,
                    nested = nested, profile = shipped, adaptive = probe, preference = pref,
                  )
                  val b = glassRecipe(
                    role = role, widthDp = w, heightDp = h, darkSide = dark, variant = variant,
                    nested = nested, profile = legacy, adaptive = probe, preference = pref,
                  )
                  assertEquals("pref=$pref role=$role ${w}x$h dark=$dark $variant nested=$nested", rawBits(b), rawBits(a))
                }
              }
            }
          }
        }
      }
      // Strade derivate: dipinto, goccia, pillola.
      for (dark in listOf(false, true)) {
        val page = if (dark) DarkPage else LightPage
        assertEquals(
          rawBits(glassPaintedRecipe(360f, 300f, dark, largeVeil = 1f, profile = legacy, preference = pref)),
          rawBits(glassPaintedRecipe(360f, 300f, dark, largeVeil = 1f, profile = shipped, preference = pref)),
        )
        assertEquals(
          glassPaintedPanelBody(page, dark, profile = legacy, preference = pref).value,
          glassPaintedPanelBody(page, dark, profile = shipped, preference = pref).value,
        )
        assertEquals(
          rawBits(glassDropRecipe(24f, 24f, dark, pressure = 1f, profile = glassDropProfile(legacy), preference = pref)),
          rawBits(glassDropRecipe(24f, 24f, dark, pressure = 1f, profile = glassDropProfile(shipped), preference = pref)),
        )
        val puckShipped = glassRecipe(GlassRole.Floating, 80f, 52f, dark, profile = glassPuckProfile(62f, shipped), preference = pref)
        val puckLegacy = glassRecipe(GlassRole.Floating, 80f, 52f, dark, profile = glassPuckProfile(62f, legacy), preference = pref)
        assertEquals(rawBits(puckLegacy), rawBits(puckShipped))
      }
    }
  }

  // ---- 2. Estremo «Trasparente» (0f): cristallino sui piccoli, guardia sui pallini, grandi ariosi -------------

  @Test
  fun transparentEndIsCrystalClearOnSmallControlsWithCrispEdgeAndTinyGuard() {
    for (dark in listOf(false, true)) {
      val stock = glassRecipe(GlassRole.Interactive, 44f, 44f, dark, optics = GlassDefaults.buttonOptics(), preference = FluidGlassPreference.Default)
      val clear = glassRecipe(GlassRole.Interactive, 44f, 44f, dark, optics = GlassDefaults.buttonOptics(), preference = FluidGlassPreference.Transparent)

      // Sfocatura zero su sfondo piatto/senza trama (F10.8b) e velo base leggero (0,32×, -68%).
      assertEquals("dark=$dark: blur=0", 0f, clear.blurDp, 0f)
      assertTrue("dark=$dark: velo base cristallino (${clear.veilColor.alpha} vs ${stock.veilColor.alpha})",
        clear.veilColor.alpha <= stock.veilColor.alpha * 0.35f)
      assertTrue("dark=$dark: piccolo schiarimento/scurimento base presente",
        clear.veilColor.alpha >= stock.veilColor.alpha * 0.28f)
      if (!dark) {
        assertTrue("chiaro: veilAdapt ridotto (${clear.veilAdapt} vs ${stock.veilAdapt})", clear.veilAdapt < stock.veilAdapt * 0.5f)
      }

      // Rifrazione di bordo più nitida (+20%), filo più incisivo e riflesso più brillante sui 44 dp.
      assertTrue("dark=$dark: lente +20%", abs(clear.refractionDp) > abs(stock.refractionDp) * 1.15f)
      assertTrue("dark=$dark: filo rinforzato", clear.rimDark.alpha > stock.rimDark.alpha)
      assertTrue("dark=$dark: filo più inciso", clear.rimFeather < stock.rimFeather * 0.7f)
      assertTrue("dark=$dark: riflesso 44dp più vivo", clear.reflexStrength > stock.reflexStrength * 1.3f)
      assertTrue("dark=$dark: alone riflesso più pulito", clear.reflexHalo < stock.reflexHalo)

      // Pallino 26 dp: la guardia `tiny` impedisce l'anello bianco pesante.
      val dotStock = glassRecipe(GlassRole.Interactive, 26f, 26f, dark, optics = GlassDefaults.buttonOptics(), preference = FluidGlassPreference.Default)
      val dotClear = glassRecipe(GlassRole.Interactive, 26f, 26f, dark, optics = GlassDefaults.buttonOptics(), preference = FluidGlassPreference.Transparent)
      val dotRatio = dotClear.reflexStrength / dotStock.reflexStrength
      val buttonRatio = clear.reflexStrength / stock.reflexStrength
      assertTrue("dark=$dark: pallino 26dp amplifica meno del tasto ($dotRatio vs $buttonRatio)", dotRatio < 1.15f && dotRatio < buttonRatio)

      // Pannello grande 330x380: resta sfocato (senza mix che sdoppia il testo), lente invariata, velo più snello del 0,92 di prima.
      val panelStock = glassRecipe(GlassRole.Modal, 330f, 380f, dark, optics = GlassDefaults.panelOptics(), preference = FluidGlassPreference.Default)
      val panelClear = glassRecipe(GlassRole.Modal, 330f, 380f, dark, optics = GlassDefaults.panelOptics(), preference = FluidGlassPreference.Transparent)
      assertTrue("dark=$dark: pannello resta sfocato (${panelClear.blurDp})", panelClear.blurDp >= 5f)
      assertTrue("dark=$dark: pannello più arioso di serie", panelClear.blurDp < panelStock.blurDp)
      assertEquals("dark=$dark: niente mix che sdoppia il testo", 0f, panelClear.mix, 0f)
      assertEquals("dark=$dark: lente dei grandi ferma", panelStock.refractionDp, panelClear.refractionDp, 1e-5f)
      assertTrue("dark=$dark: velo grandi più snello (${panelClear.veilColor.alpha} vs ${panelStock.veilColor.alpha})",
        panelClear.veilColor.alpha < panelStock.veilColor.alpha * 0.85f)
    }
  }

  // ---- 3. Contrasto WCAG protetto su chiaro, scuro, foto, testo, tablet e fogli dipinti ----------------------

  @Test
  fun contrastStaysProtectedAtTransparentEndAcrossBackdropsAndSurfaces() {
    val transparent = FluidGlassPreference.Transparent

    // A) Chiaro, controllo piccolo 44dp su pagina chiara, bianco e nero con sonda (lightFloor = 0,55).
    val lightSmallPage = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = GlassDefaults.buttonOptics(),
      adaptive = probed(0.95f, 0f, 0f, LightPage), preference = transparent)
    assertTrue("chiaro piccolo su pagina >= 10:1", wcagContrast(LightOnSurface, glassPaintedBody(lightSmallPage, LightPage)) >= 10.0)

    val lightSmallOnBlack = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = GlassDefaults.buttonOptics(),
      adaptive = probed(0f, 0f, 0f, Color.Black), preference = transparent)
    val blackBody = glassPaintedBody(lightSmallOnBlack, Color.Black)
    assertTrue("chiaro piccolo su nero con sonda (lightFloor) >= 4.5:1 (got ${wcagContrast(LightOnSurface, blackBody)})",
      wcagContrast(LightOnSurface, blackBody) >= 4.5)

    // B) Chiaro, pannello grande 330dp su pagina chiara e foglio dipinto sopra scrim 12%.
    val lightPanel = glassRecipe(GlassRole.Modal, 330f, 380f, false, optics = GlassDefaults.panelOptics(), preference = transparent)
    val lightPanelBody = glassPaintedBody(lightPanel, LightPage)
    assertTrue("chiaro grande primario >= 12:1", wcagContrast(LightOnSurface, lightPanelBody) >= 12.0)
    assertTrue("chiaro grande secondario >= 4.5:1 (got ${wcagContrast(LightOnSurfaceVariant, lightPanelBody)})",
      wcagContrast(LightOnSurfaceVariant, lightPanelBody) >= 4.5)

    val lightPaintedSheet = glassPaintedPanelBody(LightPage, darkSide = false, preference = transparent)
    assertTrue("foglio dipinto chiaro secondario >= 4.5:1 (got ${wcagContrast(LightOnSurfaceVariant, lightPaintedSheet)})",
      wcagContrast(LightOnSurfaceVariant, lightPaintedSheet) >= 4.5)

    // C) Scuro, controllo piccolo 44dp su pagina scura, tablet e pre-giro (luma 0,62 -> deepen = 1).
    val darkSmallPage = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = probed(0.05f, 0f, 0f, DarkPage), preference = transparent)
    assertTrue("scuro piccolo su pagina >= 12:1", wcagContrast(DarkOnSurface, glassPaintedBody(darkSmallPage, DarkPage)) >= 12.0)

    val preFlipColor = Color(0.62f, 0.62f, 0.62f)
    val darkSmallPreFlip = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = probed(0.62f, 0f, 0f, preFlipColor), preference = transparent)
    val preFlipBody = glassPaintedBody(darkSmallPreFlip, preFlipColor)
    assertTrue("scuro piccolo pre-giro (0,62) >= 4.5:1 (got ${wcagContrast(DarkOnSurface, preFlipBody)})",
      wcagContrast(DarkOnSurface, preFlipBody) >= 4.5)

    // D) Scuro, pannello grande 330dp su #0D0D0F, tablet #1C1C20, foglio dipinto e bianco (darkCeiling = 0,40).
    val darkPanel = glassRecipe(GlassRole.Modal, 330f, 380f, true, optics = GlassDefaults.panelOptics(), preference = transparent)
    val darkBodyPage = glassPaintedBody(darkPanel, DarkPage)
    val darkBodyTablet = glassPaintedBody(darkPanel, TabletDarkPage)
    assertTrue("scuro grande #0D0D0F secondario >= 6:1 (got ${wcagContrast(DarkOnSurfaceVariant, darkBodyPage)})",
      wcagContrast(DarkOnSurfaceVariant, darkBodyPage) >= 6.0)
    assertTrue("scuro grande tablet #1C1C20 secondario >= 6:1 (got ${wcagContrast(DarkOnSurfaceVariant, darkBodyTablet)})",
      wcagContrast(DarkOnSurfaceVariant, darkBodyTablet) >= 6.0)

    val darkPaintedSheet = glassPaintedPanelBody(DarkPage, darkSide = true, preference = transparent)
    assertTrue("foglio dipinto scuro secondario >= 6:1 (got ${wcagContrast(DarkOnSurfaceVariant, darkPaintedSheet)})",
      wcagContrast(DarkOnSurfaceVariant, darkPaintedSheet) >= 6.0)

    val darkPanelOnWhite = glassRecipe(GlassRole.Modal, 330f, 380f, true, optics = GlassDefaults.panelOptics(),
      adaptive = probed(1f, 0f, 0f, Color.White), preference = transparent)
    val whiteCeilingBody = glassPaintedBody(darkPanelOnWhite, Color.White)
    assertTrue("scuro grande su bianco (darkCeiling) >= 4.5:1 (got ${wcagContrast(DarkOnSurface, whiteCeilingBody)})",
      wcagContrast(DarkOnSurface, whiteCeilingBody) >= 4.5)
  }

  // ---- 4. Contrasto di sistema e accessibilità vincono sempre ------------------------------------------------

  @Test
  fun systemContrastAndAccessibilityAlwaysWinOverTransparentPreference() {
    val transparent = FluidGlassPreference.Transparent
    for (dark in listOf(false, true)) {
      for ((w, h, role) in listOf(
        Triple(44f, 44f, GlassRole.Interactive),
        Triple(156f, 56f, GlassRole.Floating),
        Triple(330f, 380f, GlassRole.Modal),
      )) {
        val reduced = glassRecipe(
          role = role, widthDp = w, heightDp = h, darkSide = dark, preference = transparent,
          accessibility = GlassMaterialAccessibility(reduceTransparency = true),
        )
        assertTrue("reduceTransparency vince: ${reduced.veilColor.alpha}", reduced.veilColor.alpha >= 0.95f)
        assertEquals("reduceTransparency azzera veilAdapt", 0f, reduced.veilAdapt, 0f)

        val medium = glassRecipe(
          role = role, widthDp = w, heightDp = h, darkSide = dark, preference = transparent,
          accessibility = GlassMaterialAccessibility(contrast = FluidSystemContrast.Medium),
        )
        assertTrue("contrasto medio vince: ${medium.veilColor.alpha}", medium.veilColor.alpha >= 0.81f)
        assertEquals("contrasto medio azzera veilAdapt", 0f, medium.veilAdapt, 0f)

        val high = glassRecipe(
          role = role, widthDp = w, heightDp = h, darkSide = dark, preference = transparent,
          accessibility = GlassMaterialAccessibility(contrast = FluidSystemContrast.High),
        )
        assertTrue("contrasto alto vince: ${high.veilColor.alpha}", high.veilColor.alpha >= 0.91f)
        assertEquals("contrasto alto azzera veilAdapt", 0f, high.veilAdapt, 0f)
        assertTrue("contrasto alto tiene filo marcato", high.rimDark.alpha >= 0.28f)
        assertTrue("contrasto alto allarga il filo", high.rimWidthDp >= 0.85f)
        assertEquals("contrasto alto toglie la sfumatura del filo", 0f, high.rimFeather, 0f)

        val base = glassRecipe(role = role, widthDp = w, heightDp = h, darkSide = dark, preference = transparent)
        val receded = glassRecipe(
          role = role, widthDp = w, heightDp = h, darkSide = dark, preference = transparent,
          accessibility = GlassMaterialAccessibility(receded = true),
        )
        assertTrue("receded alza il velo", receded.veilColor.alpha > base.veilColor.alpha)
        assertTrue("receded abbassa la luce", receded.lightColor.alpha < base.lightColor.alpha)

        // Pellicola fissa (es. tinta ad alto contrasto o selezione): il cursore trasparente non la assottiglia.
        val fixedFilm = Color(0xCC2A7FFF)
        val withFilm = glassRecipe(role = role, widthDp = w, heightDp = h, darkSide = dark, film = fixedFilm, preference = transparent)
        assertEquals("pellicola fissa intatta", fixedFilm.alpha, withFilm.tintColor.alpha, 1f / 255f)
      }
    }
  }

  // ---- 5. Monotonicità continua senza salti tra 0f e 0,5f ----------------------------------------------------

  @Test
  fun preferenceCurveIsSmoothAndMonotonicAcrossSizesAndSides() {
    val sizes = listOf(26f, 44f, 56f, 62f, 72f, 80f, 96f, 170f, 240f, 320f)
    for (dark in listOf(false, true)) {
      for (side in sizes) {
        val role = if (side >= 96f) GlassRole.Modal else GlassRole.Floating
        var prev = glassRecipe(role, side * 1.4f, side, dark, preference = 0f)
        val stock = glassRecipe(role, side * 1.4f, side, dark, preference = FluidGlassPreference.Default)
        for (step in 1..50) {
          val p = step / 100f // 0.01 .. 0.50
          val cur = glassRecipe(role, side * 1.4f, side, dark, preference = p)
          val tag = "dark=$dark side=$side p=$p"
          // Salendo da 0 a 0,5: sfocatura, velo, veilAdapt, rimFeather, reflexHalo non scendono mai;
          // |refraction|, rimDark.alpha, reflexStrength non salgono mai.
          assertTrue("$tag blur", cur.blurDp >= prev.blurDp - 1e-6f)
          assertTrue("$tag veil", cur.veilColor.alpha >= prev.veilColor.alpha - 1f / 255f - 1e-6f)
          assertTrue("$tag adapt", cur.veilAdapt >= prev.veilAdapt - 1e-6f)
          assertTrue("$tag feather", cur.rimFeather >= prev.rimFeather - 1e-6f)
          assertTrue("$tag halo", cur.reflexHalo >= prev.reflexHalo - 1e-6f)
          assertTrue("$tag bend", abs(cur.refractionDp) <= abs(prev.refractionDp) + 1e-5f)
          assertTrue("$tag rim", cur.rimDark.alpha <= prev.rimDark.alpha + 1f / 255f + 1e-6f)
          assertTrue("$tag reflex", cur.reflexStrength <= prev.reflexStrength + 1e-6f)
          // Nessun salto brusco da un centesimo all'altro.
          assertTrue("$tag salto velo", abs(cur.veilColor.alpha - prev.veilColor.alpha) <= 0.03f)
          assertTrue("$tag salto blur", abs(cur.blurDp - prev.blurDp) <= 0.25f)
          prev = cur
        }
        assertEquals("dark=$dark side=$side arrivo a 0,5 al bit", rawBits(stock), rawBits(prev))
      }
    }
  }

  // ---- 6. Adattamento dinamico «alla Apple» su testo/trama (F8.134b) -----------------------------------------

  @Test
  fun transparentEndAdaptsDynamicallyToBackdropTextureOnSmallControlsOnly() {
    val transparent = FluidGlassPreference.Transparent
    val stockPref = FluidGlassPreference.Default

    // A) Lato chiaro, controllo piccolo 44dp: cristallino (0 dp, velo ~15%) su sfondo pulito, si schiarisce (~33%) e
    //    micro-sfoca (2,25 dp) su testo fitto (`texture = 1`), restando comunque molto più leggero di «Di serie».
    val lightCleanProbe = probed(0.95f, 0f, texture = 0f, color = LightPage)
    val lightTextProbe = probed(0.84f, 0.14f, texture = 1f, color = Color(0xFFD6D6DC))
    val lightStockText = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = GlassDefaults.buttonOptics(),
      adaptive = lightTextProbe, preference = stockPref)
    val lightClearClean = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = GlassDefaults.buttonOptics(),
      adaptive = lightCleanProbe, preference = transparent)
    val lightClearText = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = GlassDefaults.buttonOptics(),
      adaptive = lightTextProbe, preference = transparent)

    assertEquals("chiaro pulito: blur 0 dp", 0f, lightClearClean.blurDp, 0f)
    assertTrue("chiaro testo: micro-blur attivo (${lightClearText.blurDp})", lightClearText.blurDp in 1.8f..2.6f)
    assertTrue("chiaro testo: meno sfocato di Di serie", lightClearText.blurDp < lightStockText.blurDp * 0.6f)
    assertTrue("chiaro testo: velo si schiarisce sopra il base (${lightClearText.veilColor.alpha} vs ${lightClearClean.veilColor.alpha})",
      lightClearText.veilColor.alpha >= 0.30f && lightClearText.veilColor.alpha > lightClearClean.veilColor.alpha * 1.8f)
    assertTrue("chiaro testo: resta più leggero di Di serie", lightClearText.veilColor.alpha < lightStockText.veilColor.alpha)
    // Colore pulito del profilo (#F5F5F7), non sporcato.
    assertEquals(lightClearClean.veilColor.copy(alpha = 1f), lightClearText.veilColor.copy(alpha = 1f))

    // B) Lato scuro, controllo piccolo 44dp: cristallino (0 dp) su pagina scura, su testo chiaro fitto si scurisce
    //    davvero (RGB verso il carbone profondo del profilo, mai grigio lavato `#787880`) e micro-sfoca (2,25 dp).
    val darkCleanProbe = probed(0.05f, 0f, texture = 0f, color = DarkPage)
    val darkBrightTextProbe = probed(0.18f, 0.16f, texture = 1f, color = Color(0xFF2E2E32))
    val darkDimTextProbe = probed(0.09f, 0.04f, texture = 1f, color = Color(0xFF17171A)) // deepen basso, ma texture = 1
    val darkStockText = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = darkBrightTextProbe, preference = stockPref)
    val darkClearClean = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = darkCleanProbe, preference = transparent)
    val darkClearBrightText = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = darkBrightTextProbe, preference = transparent)
    val darkClearDimText = glassRecipe(GlassRole.Interactive, 44f, 44f, true, optics = GlassDefaults.buttonOptics(),
      adaptive = darkDimTextProbe, preference = transparent)

    assertEquals("scuro pulito: blur 0 dp", 0f, darkClearClean.blurDp, 0f)
    assertTrue("scuro testo: micro-blur attivo (${darkClearBrightText.blurDp})", darkClearBrightText.blurDp in 1.8f..2.6f)
    assertTrue("scuro testo: velo si rinforza sopra il base",
      darkClearBrightText.veilColor.alpha > darkClearClean.veilColor.alpha * 2.5f)
    assertTrue("scuro testo: resta sotto Di serie", darkClearBrightText.veilColor.alpha <= darkStockText.veilColor.alpha)
    // Scurimento cromatico reale: più scuro sia del grigio piccoli (`#787880`) sia di `DarkLarge` (`#36363C`),
    // anche quando `deepen` è quasi zero (testo tenue su scuro).
    assertTrue("scuro testo fitto: RGB più scuro di DarkLarge",
      relativeLuminance(darkClearBrightText.veilColor.copy(alpha = 1f)) <
        relativeLuminance(GlassLiquidVeils.DarkLarge.color.copy(alpha = 1f)))
    assertTrue("scuro testo tenue: scurisce davvero (mai grigio lavato)",
      relativeLuminance(darkClearDimText.veilColor.copy(alpha = 1f)) <
        relativeLuminance(GlassLiquidVeils.DarkLarge.color.copy(alpha = 1f)))
    // Contrasto dell'icona chiara sopra il corpo scuro sul testo: larghissimo.
    val darkTextBody = glassPaintedBody(darkClearBrightText, Color(0xFF2E2E32))
    assertTrue("scuro testo: contrasto primario >= 10:1 (got ${wcagContrast(DarkOnSurface, darkTextBody)})",
      wcagContrast(DarkOnSurface, darkTextBody) >= 10.0)

    // C) Superfici grandi (>= 96 dp): nessuna variazione dovuta a `texture` (restano sulla curva dei grandi).
    for (dark in listOf(false, true)) {
      val flatProbe = probed(if (dark) 0.05f else 0.95f, 0f, texture = 0f, color = if (dark) DarkPage else LightPage)
      val busyProbe = probed(if (dark) 0.05f else 0.95f, 0f, texture = 1f, color = if (dark) DarkPage else LightPage)
      val panelFlat = glassRecipe(GlassRole.Modal, 330f, 380f, dark, optics = GlassDefaults.panelOptics(),
        adaptive = flatProbe, preference = transparent)
      val panelBusy = glassRecipe(GlassRole.Modal, 330f, 380f, dark, optics = GlassDefaults.panelOptics(),
        adaptive = busyProbe, preference = transparent)
      assertEquals("grande dark=$dark: blur fermo", panelFlat.blurDp, panelBusy.blurDp, 0f)
      assertEquals("grande dark=$dark: velo fermo", panelFlat.veilColor, panelBusy.veilColor)
    }

    // D) Invariante 1: `paddingDp` resta fermo mentre `texture` scorre da 0 a 1 (anche senza lente `refractionHeight = 0`).
    val noLens = GlassDefaults.buttonOptics().copy(refractionHeight = 0.dp)
    val pad0 = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = noLens,
      adaptive = probed(0.9f, 0f, 0f), preference = transparent).paddingDp
    val pad1 = glassRecipe(GlassRole.Interactive, 44f, 44f, false, optics = noLens,
      adaptive = probed(0.9f, 0f, 1f), preference = transparent).paddingDp
    assertEquals("invariante 1: paddingDp fermo al variare di texture", pad0, pad1, 0f)
    // E su controllo standard con lente il margine resta 0 dp sia a texture 0 che 1.
    assertEquals(0f, lightClearClean.paddingDp, 0f)
    assertEquals(0f, lightClearText.paddingDp, 0f)

    // E) Continuità e monotonicità al variare di `texture` (0 -> 1 a pref 0) e di `preference` (0 -> 0,5 a texture 1).
    for (dark in listOf(false, true)) {
      val bg = if (dark) Color(0xFF202024) else LightPage
      val luma = if (dark) 0.14f else 0.85f
      var prevTex = glassRecipe(GlassRole.Floating, 156f, 56f, dark, adaptive = probed(luma, 0.1f, 0f, bg), preference = transparent)
      for (step in 1..20) {
        val tex = step / 20f
        val cur = glassRecipe(GlassRole.Floating, 156f, 56f, dark, adaptive = probed(luma, 0.1f, tex, bg), preference = transparent)
        assertTrue("tex=$tex dark=$dark blur monotono", cur.blurDp >= prevTex.blurDp - 1e-6f)
        assertTrue("tex=$tex dark=$dark veil monotono", cur.veilColor.alpha >= prevTex.veilColor.alpha - 1f / 255f - 1e-6f)
        prevTex = cur
      }
      val busyProbe = probed(luma, 0.1f, 1f, bg)
      val stock = glassRecipe(GlassRole.Floating, 156f, 56f, dark, adaptive = busyProbe, preference = stockPref)
      var prevPref = glassRecipe(GlassRole.Floating, 156f, 56f, dark, adaptive = busyProbe, preference = 0f)
      for (step in 1..50) {
        val p = step / 100f
        val cur = glassRecipe(GlassRole.Floating, 156f, 56f, dark, adaptive = busyProbe, preference = p)
        assertTrue("p=$p dark=$dark tex=1 blur monotono", cur.blurDp >= prevPref.blurDp - 1e-6f)
        assertTrue("p=$p dark=$dark tex=1 veil monotono", cur.veilColor.alpha >= prevPref.veilColor.alpha - 1f / 255f - 1e-6f)
        prevPref = cur
      }
      assertEquals("dark=$dark tex=1 arrivo a 0,5 al bit", rawBits(stock), rawBits(prevPref))
    }
  }
}
