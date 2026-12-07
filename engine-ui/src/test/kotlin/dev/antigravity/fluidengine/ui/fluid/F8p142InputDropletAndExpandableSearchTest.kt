package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildPlanePlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedBody
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.theme.contrastRatio
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prove JVM pure per Ondata B · P6 (F8.142b — vero vetro liquido AGSL `GlassBody8`):
 * - Parità del campo SDF reale (`GlassFieldGeometry.field` + `physicsFieldPlan`) per `FluidTextField`:
 *   lastra singola a campo vuoto, ponte liquido smooth-minimum reale durante stacco e rifusione,
 *   varco aperto a goccia separata, specchiatura RTL e tetto diametro `48 dp` al 200%;
 * - Scossa errore secca `200 ms` (`[0, -2, 2, -2, 2, 0] dp`, `easeIn` per passo);
 * - Contrasto WCAG ≥ 4,5:1 su [FluidInputErrorPill] in vero vetro liquido tinto AGSL (`GlassTintMode.Colored`)
 *   su chiaro, scuro, AMOLED e alto contrasto, verificato anche su `glassPaintedBody`;
 * - Singolo corpo di vetro `PhysicsPlaneShape` (`ContinuousCornerShape(28.dp)`) e molle criticamente smorzate
 *   in tempo `quick` di [FluidExpandableSearch] (~250 ms apertura, ~200 ms chiusura);
 * - Retrocompatibilità sorgente e binaria al 100% delle firme pubbliche di [FluidTextField] e [FluidSearchField].
 */
class F8p142InputDropletAndExpandableSearchTest {

  private fun evaluateField(
    totalWidthPx: Float,
    heightPx: Float,
    maxDropletPx: Float,
    density: Float,
    detach: Float,
    merging: Boolean,
    x: Float,
    y: Float,
    rtl: Boolean = false,
  ): Float {
    val bleed = 72f
    val geo = fluidTextFieldDropletGeometry(
      totalWidthPx = totalWidthPx,
      heightPx = heightPx,
      maxDropletPx = maxDropletPx,
      detach = detach,
      merging = merging,
      rtl = rtl,
    )
    val plane = geo.toPlaneShape(
      offsetX = bleed,
      offsetY = bleed,
      nominalBlendPx = fluidTextFieldNominalBlendPx(geo.dropletDiameterPx, density),
    )
    val renderPlan = PhysicsRenderPlan()
    buildPlanePlan(renderPlan, plane)
    val fieldPlan = GlassFieldPlan()
    physicsFieldPlan(renderPlan, scale = 1f, out = fieldPlan, neckPinch = PhysicsPlaneNeckPinch)
    val sample = GlassFieldSample()
    GlassFieldGeometry.field(
      count = fieldPlan.count,
      rects = fieldPlan.rects,
      radii = fieldPlan.radii,
      blend = fieldPlan.blend,
      smooth = fieldPlan.smooth,
      x = x + bleed,
      y = y + bleed,
      out = sample,
    )
    return sample.distance
  }

  @Test
  fun `a campo vuoto il campo SDF ha una sola lastra continua e a goccia separata due lastre pulite`() {
    val density = 3f
    val w = 360f * density
    val h = 40f * density
    val maxDrop = 48f * density

    // 1. Campo vuoto: 1 sola lastra di vetro liquido, a riposo.
    val empty = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 0f, merging = false)
    assertTrue("a campo vuoto è una sola lastra", empty.singleMergedSlab)
    assertTrue("a campo vuoto è a riposo", empty.isResting)
    assertEquals(w, empty.bodyWidthPx, 0.01f)
    assertEquals(h, empty.dropletDiameterPx, 0.01f)
    assertEquals(10f * density, empty.gapPx, 0.01f)
    assertEquals(50f * density, empty.apartPx, 0.01f)
    val emptyPlane = empty.toPlaneShape(0f, 0f, fluidTextFieldNominalBlendPx(empty.dropletDiameterPx, density))
    assertEquals(1, emptyPlane.slabs.size)

    // 2. Goccia separata a riposo: 2 lastre, collo spento (-1), punto medio del varco esterno al vetro (d > 0).
    val apart = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 1f, merging = false)
    assertFalse("a goccia separata ha 2 lastre", apart.singleMergedSlab)
    assertTrue("a goccia separata è a riposo", apart.isResting)
    assertEquals(-1f, apart.neck, 0f)
    assertEquals(310f * density, apart.bodyWidthPx, 0.01f)
    assertEquals(10f * density, apart.dropletRect.left - apart.bodyRect.right, 0.01f)
    val apartPlane = apart.toPlaneShape(0f, 0f, fluidTextFieldNominalBlendPx(apart.dropletDiameterPx, density))
    assertEquals(2, apartPlane.slabs.size)

    val midGapX = (apart.bodyRect.right + apart.dropletRect.left) * 0.5f
    val apartMidD = evaluateField(w, h, maxDrop, density, detach = 1f, merging = false, x = midGapX, y = h * 0.5f)
    assertTrue("a riposo separato il varco nel campo SDF è aperto (d=$apartMidD)", apartMidD > 0f)
  }

  @Test
  fun `durante stacco e rifusione il campo SDF reale GlassBody8 forma il ponte liquido smooth-minimum senza rigonfiare`() {
    val density = 3f
    val w = 360f * density
    val h = 40f * density
    val maxDrop = 48f * density

    // A detach = 0.65 i due rettangoli hanno già un varco geometrico reale, ma il kernel smooth-minimum li fonde (d < 0)!
    val midDetach = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 0.65f, merging = false)
    assertFalse(midDetach.singleMergedSlab)
    assertFalse(midDetach.isResting)
    assertTrue("collo pieno a detach=0.65 (${midDetach.neck})", midDetach.neck > 0.9f)
    assertTrue("varco geometrico aperto fra i rettangoli", midDetach.dropletRect.left > midDetach.bodyRect.right)

    val midX = (midDetach.bodyRect.right + midDetach.dropletRect.left) * 0.5f
    val bridgeD = evaluateField(w, h, maxDrop, density, detach = 0.65f, merging = false, x = midX, y = h * 0.5f)
    assertTrue("ponte liquido AGSL continuo nel centro del varco (d=$bridgeD)", bridgeD < 0f)

    // Il ponte non rigonfia mai oltre il filo superiore delle lastre.
    val aboveTopD = evaluateField(w, h, maxDrop, density, detach = 0.65f, merging = false, x = midX, y = -2f)
    assertTrue("il ponte non rigonfia oltre il bordo superiore (d=$aboveTopD)", aboveTopD > 0f)

    // A detach = 0.85 il collo si è spezzato e i lobi si stanno ritirando (d > 0 al centro del varco).
    val afterSnap = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 0.85f, merging = false)
    assertTrue("dopo la rottura il collo è negativo (${afterSnap.neck})", afterSnap.neck < 0f)
    val snapMidX = (afterSnap.bodyRect.right + afterSnap.dropletRect.left) * 0.5f
    val snapD = evaluateField(w, h, maxDrop, density, detach = 0.85f, merging = false, x = snapMidX, y = h * 0.5f)
    assertTrue("dopo la strozzatura il varco è riaperto (d=$snapD)", snapD > 0f)

    // Durante la rifusione (`merging = true`) il ponte liquido si riaccende a detach = 0.72!
    val midMerge = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 0.72f, merging = true)
    assertTrue("collo pieno in rifusione (${midMerge.neck})", midMerge.neck > 0.9f)
    val mergeMidX = (midMerge.bodyRect.right + midMerge.dropletRect.left) * 0.5f
    val mergeBridgeD = evaluateField(w, h, maxDrop, density, detach = 0.72f, merging = true, x = mergeMidX, y = h * 0.5f)
    assertTrue("ponte liquido attivo durante la rifusione (d=$mergeBridgeD)", mergeBridgeD < 0f)
  }

  @Test
  fun `la goccia rispetta il tetto di 48 dp al 200 percento e si specchia esattamente in RTL`() {
    val density = 2f
    val w = 360f * density
    val h200 = 72f * density
    val maxDrop = 48f * density

    val accessible = fluidTextFieldDropletGeometry(w, h200, maxDrop, detach = 1f, merging = false)
    assertEquals(48f * density, accessible.dropletDiameterPx, 0.01f)
    assertEquals(60f * density, accessible.apartPx, 0.01f)
    assertEquals("goccia centrata verticalmente al 200%", h200 * 0.5f, accessible.dropletRect.center.y, 0.01f)

    // Anche al 200% con goccia cappata a 48 dp il ponte SDF reale si chiude pulito durante lo stacco!
    val mid200 = fluidTextFieldDropletGeometry(w, h200, maxDrop, detach = 0.65f, merging = false)
    val midX200 = (mid200.bodyRect.right + mid200.dropletRect.left) * 0.5f
    val bridge200 = evaluateField(w, h200, maxDrop, density, detach = 0.65f, merging = false, x = midX200, y = h200 * 0.5f)
    assertTrue("ponte liquido attivo anche al 200% (d=$bridge200)", bridge200 < 0f)

    // Specchiatura RTL esatta.
    val ltr = fluidTextFieldDropletGeometry(w, 40f * density, maxDrop, detach = 1f, rtl = false)
    val rtl = fluidTextFieldDropletGeometry(w, 40f * density, maxDrop, detach = 1f, rtl = true)
    assertTrue("in LTR la goccia è a destra del corpo", ltr.dropletRect.left > ltr.bodyRect.right)
    assertTrue("in RTL la goccia è a sinistra del corpo", rtl.dropletRect.right < rtl.bodyRect.left)
    assertEquals(ltr.dropletRect.left - ltr.bodyRect.right, rtl.bodyRect.left - rtl.dropletRect.right, 0.01f)
    assertEquals(w - ltr.dropletRect.center.x, rtl.dropletRect.center.x, 0.01f)

    // Su un campo molto stretto il corpo non collassa sotto il 45% della larghezza totale.
    val narrow = fluidTextFieldDropletGeometry(90f, 40f, 48f, detach = 1f)
    assertTrue("corpo troppo stretto: ${narrow.bodyWidthPx}", narrow.bodyWidthPx >= 40f)
  }

  @Test
  fun `la scossa di errore segue i sei vertici 0 -2 2 -2 2 0 dp in 200 ms con easeIn per passo`() {
    assertEquals(200, FluidInputMotion.ShakeDurationMillis)
    assertEquals(0f, FluidInputMotion.shakeOffsetDp(-10f), 0f)
    assertEquals(0f, FluidInputMotion.shakeOffsetDp(0f), 0f)
    assertEquals(0f, FluidInputMotion.shakeOffsetDp(200f), 0f)
    assertEquals(0f, FluidInputMotion.shakeOffsetDp(260f), 0f)

    assertEquals(-2f, FluidInputMotion.shakeOffsetDp(40f), 0.001f)
    assertEquals(2f, FluidInputMotion.shakeOffsetDp(80f), 0.001f)
    assertEquals(-2f, FluidInputMotion.shakeOffsetDp(120f), 0.001f)
    assertEquals(2f, FluidInputMotion.shakeOffsetDp(160f), 0.001f)

    val midFirst = FluidInputMotion.shakeOffsetDp(20f)
    assertTrue("easeIn al 50% del primo passo atteso in (-1, 0), trovato $midFirst", midFirst < 0f && midFirst > -1f)

    for (ms in 0..200) {
      assertTrue("ampiezza oltre 2 dp a $ms ms", abs(FluidInputMotion.shakeOffsetDp(ms.toFloat())) <= 2.001f)
    }
  }

  @Test
  fun `collo e croce della goccia sono coordinati con la rottura del ponte`() {
    assertEquals(0f, FluidInputMotion.dropletNeckStrength(0f), 0f)
    assertTrue("collo attivo durante lo stacco", FluidInputMotion.dropletNeckStrength(0.55f) > 0.8f)
    assertEquals(0f, FluidInputMotion.dropletNeckStrength(0.92f), 0f)
    assertEquals(0f, FluidInputMotion.dropletNeckStrength(1f), 0f)

    assertEquals(0f, FluidInputMotion.dropletCrossAlpha(0f), 0f)
    assertEquals(0f, FluidInputMotion.dropletCrossAlpha(0.50f), 0f)
    assertTrue("croce in ingresso durante la fine dello stacco", FluidInputMotion.dropletCrossAlpha(0.75f) in 0.4f..0.7f)
    assertEquals(1f, FluidInputMotion.dropletCrossAlpha(1f), 0f)
    assertEquals(0.40f, FluidInputMotion.dropletCrossScale(0f), 0.001f)
    assertEquals(1f, FluidInputMotion.dropletCrossScale(1f), 0.001f)
    assertEquals(0f, FluidInputMotion.dropletCrossBlurDp(1f), 0.001f)
  }

  @Test
  fun `la pillola di errore in vero vetro liquido tinto garantisce contrasto WCAG almeno 4,5 su chiaro scuro e AGSL`() {
    val lightSurfaces = listOf(Color(0xFFFFFFFF), Color(0xFFF2F2F7), Color(0xFFEBEBF0))
    val darkSurfaces = listOf(Color(0xFF000000), Color(0xFF141519), Color(0xFF1C1C1E))
    val errors = listOf(Color(0xFFD93025), Color(0xFFFF3B30), Color(0xFFFF453A), Color(0xFFE5484D), Color(0xFFFF6B81))

    for (surface in lightSurfaces) {
      for (error in errors) {
        for (hc in listOf(0f, 0.5f, 1f)) {
          val colors = fluidInputErrorPillColors(error, surface, darkSide = false, highContrast = hc)
          assertEquals(GlassTintMode.Colored, colors.glassTint.mode)
          val directRatio = contrastRatio(colors.content, colors.fill.compositeOver(surface))
          assertTrue("contrasto diretto chiaro ($directRatio) per $error su $surface", directRatio >= 4.5f)
          val recipe = glassRecipe(
            role = GlassRole.Interactive,
            widthDp = 160f,
            heightDp = 32f,
            darkSide = false,
            optics = GlassDefaults.buttonOptics(),
            tint = colors.glassTint.overlay,
            profile = GlassLiquidProfile.Default,
          )
          val agslRatio = contrastRatio(colors.content, glassPaintedBody(recipe, surface))
          assertTrue("contrasto corpo AGSL chiaro ($agslRatio) per $error su $surface", agslRatio >= 4.5f)
        }
      }
    }
    for (surface in darkSurfaces) {
      for (error in errors) {
        for (hc in listOf(0f, 0.5f, 1f)) {
          val colors = fluidInputErrorPillColors(error, surface, darkSide = true, highContrast = hc)
          assertEquals(GlassTintMode.Colored, colors.glassTint.mode)
          val directRatio = contrastRatio(colors.content, colors.fill.compositeOver(surface))
          assertTrue("contrasto diretto scuro ($directRatio) per $error su $surface", directRatio >= 4.5f)
          val recipe = glassRecipe(
            role = GlassRole.Interactive,
            widthDp = 160f,
            heightDp = 32f,
            darkSide = true,
            optics = GlassDefaults.buttonOptics(),
            tint = colors.glassTint.overlay,
            profile = GlassLiquidProfile.Default,
          )
          val agslRatio = contrastRatio(colors.content, glassPaintedBody(recipe, surface))
          assertTrue("contrasto corpo AGSL scuro ($agslRatio) per $error su $surface", agslRatio >= 4.5f)
        }
      }
    }
  }

  @Test
  fun `ricerca espandibile usa un solo corpo AGSL continuo da 28 dp con molle quick criticamente smorzate`() {
    assertEquals(28.dp, FluidExpandableSearchDefaults.CornerRadius)
    assertEquals(545f, FluidExpandableSearchMotion.OpenStiffness, 0f)
    assertEquals(1f, FluidExpandableSearchMotion.OpenDampingRatio, 0f)
    assertEquals(841f, FluidExpandableSearchMotion.CloseStiffness, 0f)
    assertEquals(1f, FluidExpandableSearchMotion.CloseDampingRatio, 0f)

    // Forma AGSL a lastra unica: capsula piena a 52 dp (raggio = 26 dp), raggio continuo 28 dp da espansa.
    val closedShape = fluidExpandableSearchPlaneShape(
      widthPx = 360f,
      totalHeightPx = 52f,
      cornerRadiusPx = 28f,
      bleedPx = 24f,
      resting = true,
    )
    assertEquals(1, closedShape.slabs.size)
    assertTrue(closedShape.resting)
    assertEquals(26f, closedShape.slabs[0].cornerRadii.topLeft, 0.01f)
    assertEquals(ContinuousCornerShape.IosSmoothing, closedShape.slabs[0].smoothing, 0.001f)

    val openShape = fluidExpandableSearchPlaneShape(
      widthPx = 360f,
      totalHeightPx = 280f,
      cornerRadiusPx = 28f,
      bleedPx = 24f,
      resting = true,
    )
    assertEquals(1, openShape.slabs.size)
    assertEquals(28f, openShape.slabs[0].cornerRadii.topLeft, 0.01f)

    // Dissolvenza contenuto anti-ritaglio lettere: arriva dopo l'avvio e sparisce prima della chiusura.
    assertEquals(0f, FluidExpandableSearchMotion.bodyContentAlpha(0.10f, opening = true), 0.001f)
    assertEquals(1f, FluidExpandableSearchMotion.bodyContentAlpha(0.90f, opening = true), 0.001f)
    assertEquals(0f, FluidExpandableSearchMotion.bodyContentAlpha(0.25f, opening = false), 0.001f)

    // Verifica analitica: 98% a 250 ms in apertura e a 200 ms in chiusura.
    val openAt250 = FluidExpandableSearchMotion.criticallyDampedProgress(545f, 0.250f)
    val closeAt200 = FluidExpandableSearchMotion.criticallyDampedProgress(841f, 0.200f)
    assertTrue("apertura a 250 ms attesa ~0.98, trovato $openAt250", openAt250 in 0.975f..0.99f)
    assertTrue("chiusura a 200 ms attesa ~0.98, trovato $closeAt200", closeAt200 in 0.975f..0.99f)

    // Verifica traiettoria Compose: monotona, zero rimbalzo, chiusura più rapida dell'apertura.
    val targetPx = 240f
    val openVec = FluidExpandableSearchMotion.openHeightSpec().vectorize(Float.VectorConverter)
    val closeVec = FluidExpandableSearchMotion.closeHeightSpec().vectorize(Float.VectorConverter)

    var prevOpen = 0f
    for (ms in 0..400 step 5) {
      val v = openVec.getValueFromNanos(
        ms * 1_000_000L,
        AnimationVector1D(0f),
        AnimationVector1D(targetPx),
        AnimationVector1D(0f),
      ).value
      assertTrue("apertura non monotona a $ms ms: $v < $prevOpen", v >= prevOpen - 0.01f)
      assertTrue("rimbalzo indesiderato in apertura a $ms ms: $v > $targetPx", v <= targetPx + 0.01f)
      prevOpen = v
    }
    val openValAt250 = openVec.getValueFromNanos(
      250_000_000L,
      AnimationVector1D(0f),
      AnimationVector1D(targetPx),
      AnimationVector1D(0f),
    ).value
    assertTrue("a 250 ms l'apertura deve superare il 97% ($openValAt250/$targetPx)", openValAt250 / targetPx >= 0.97f)

    var prevClose = targetPx
    for (ms in 0..400 step 5) {
      val v = closeVec.getValueFromNanos(
        ms * 1_000_000L,
        AnimationVector1D(targetPx),
        AnimationVector1D(0f),
        AnimationVector1D(0f),
      ).value
      assertTrue("chiusura non monotona a $ms ms: $v > $prevClose", v <= prevClose + 0.01f)
      assertTrue("sottozero in chiusura a $ms ms: $v", v >= -0.01f)
      prevClose = v
    }
    val closeValAt200 = closeVec.getValueFromNanos(
      200_000_000L,
      AnimationVector1D(targetPx),
      AnimationVector1D(0f),
      AnimationVector1D(0f),
    ).value
    assertTrue("a 200 ms la chiusura deve lasciare meno del 3% ($closeValAt200/$targetPx)", closeValAt200 / targetPx <= 0.03f)

    val openDuration = openVec.getDurationNanos(AnimationVector1D(0f), AnimationVector1D(targetPx), AnimationVector1D(0f))
    val closeDuration = closeVec.getDurationNanos(AnimationVector1D(targetPx), AnimationVector1D(0f), AnimationVector1D(0f))
    assertTrue("la chiusura ($closeDuration ns) deve essere più rapida dell'apertura ($openDuration ns)", closeDuration < openDuration)
  }

  @Test
  fun `gli overload ponte per compatibilita binaria di FluidTextField e FluidSearchField esistono`() {
    val textFieldMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidTextFieldKt")
      .declaredMethods
      .filter { it.name == "FluidTextField" || it.name.startsWith("FluidTextField-") }
    assertTrue(
      "attesi almeno 4 metodi FluidTextField (primari + ponti binari), trovati ${textFieldMethods.size}",
      textFieldMethods.size >= 4,
    )

    val searchFieldMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldKt")
      .declaredMethods
      .filter { it.name == "FluidSearchField" || it.name.startsWith("FluidSearchField-") }
    assertTrue(
      "attesi almeno 2 metodi FluidSearchField (primario + ponte binario), trovati ${searchFieldMethods.size}",
      searchFieldMethods.size >= 2,
    )
  }

  @Test
  fun `stacco elastico della goccia ha singolo rimbalzo calibrato, respiro 1,05x e rifusione pulita`() {
    assertTrue(
      "dampingRatio atteso in 0.58..0.62, trovato ${FluidInputMotion.DropletDetachDamping}",
      FluidInputMotion.DropletDetachDamping in 0.58f..0.62f,
    )

    // 1. Traiettoria di DropletSeparateSpring (0 -> 1): un solo leggero rimbalzo elastico pulito.
    val detachVec = FluidInputMotion.DropletSeparateSpring.vectorize(Float.VectorConverter)
    var maxDetach = 0f
    var crossedOne = false
    var minAfterCross = Float.MAX_VALUE
    for (ms in 0..700 step 2) {
      val v = detachVec.getValueFromNanos(
        ms * 1_000_000L,
        AnimationVector1D(0f),
        AnimationVector1D(1f),
        AnimationVector1D(0f),
      ).value
      if (v > maxDetach) maxDetach = v
      if (v >= 1f) crossedOne = true
      if (crossedOne && v < minAfterCross) minAfterCross = v
    }
    assertTrue("atteso overshoot elastico in 1.07..1.12, trovato $maxDetach", maxDetach in 1.07f..1.12f)
    assertTrue(
      "dopo il primo passaggio da 1 il minimo ($minAfterCross) deve restare >= RestApartThreshold così il collo non riappare",
      minAfterCross >= FluidInputMotion.RestApartThreshold,
    )
    val detachDurationMs = detachVec.getDurationNanos(
      AnimationVector1D(0f),
      AnimationVector1D(1f),
      AnimationVector1D(0f),
    ) / 1_000_000L
    assertTrue("lo stacco deve assestarsi entro 650 ms (trovato $detachDurationMs ms)", detachDurationMs <= 650L)

    // 2. Respiro elastico ~1.055x e calcio esterno al picco, azzerati a riposo e in reducedMotion (= snap a 1f).
    val peakScale = FluidInputMotion.dropletLandingScale(maxDetach, merging = false)
    assertTrue("respiro elastico atteso ~1.05x (1.04..1.07), trovato $peakScale", peakScale in 1.04f..1.07f)
    assertEquals("a riposo (o reducedMotion snap a 1) nessun respiro", 1f, FluidInputMotion.dropletLandingScale(1f), 0f)
    assertEquals("in rifusione nessun respiro", 1f, FluidInputMotion.dropletLandingScale(maxDetach, merging = true), 0f)

    val peakCrossScale = FluidInputMotion.dropletCrossScale(maxDetach, merging = false)
    assertTrue("la croce × respira all'unisono col vetro ($peakCrossScale)", peakCrossScale in 1.04f..1.07f)
    assertEquals(1f, FluidInputMotion.dropletCrossScale(1f, merging = false), 0f)

    val density = 3f
    val w = 360f * density
    val h = 40f * density
    val maxDrop = 48f * density
    val atPeak = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = maxDetach, merging = false)
    val atRest = fluidTextFieldDropletGeometry(w, h, maxDrop, detach = 1f, merging = false)
    assertFalse("al picco del rimbalzo non è ancora a riposo", atPeak.isResting)
    assertTrue("al picco il corpo rincula leggermente (${atPeak.bodyWidthPx} < ${atRest.bodyWidthPx})", atPeak.bodyWidthPx < atRest.bodyWidthPx - 1f)
    assertTrue("al picco la goccia slancia verso l'esterno (${atPeak.dropletKickPx} > 0)", atPeak.dropletKickPx > 1f)
    assertTrue("al picco la goccia respira ~1.05x (${atPeak.dropletRect.width} > ${atRest.dropletRect.width})", atPeak.dropletRect.width > atRest.dropletRect.width * 1.04f)
    assertEquals("al picco il collo è già spento", -1f, atPeak.neck, 0f)
    assertTrue("a riposo torna esattamente ferma", atRest.isResting)
    assertEquals(1f, atRest.dropletScale, 0f)
    assertEquals(0f, atRest.dropletKickPx, 0f)

    // 3. Rifusione (`1 -> 0`): chiusura pulita senza rimbalzo negativo né scatti.
    val mergeVec = FluidInputMotion.dropletMergeSpec().vectorize(Float.VectorConverter)
    for (ms in 0..450 step 5) {
      val v = mergeVec.getValueFromNanos(
        ms * 1_000_000L,
        AnimationVector1D(1f),
        AnimationVector1D(0f),
        AnimationVector1D(0f),
      ).value
      assertTrue("rifusione pulita senza rimbalzo negativo marcato a $ms ms: $v", v >= -0.005f)
    }
  }

  @Test
  fun `ricerca espandibile stacca la goccia X nel campo SDF GlassBody8 con ponte liquido, rimbalzo elastico e RTL`() {
    val density = 3f
    val w = 360f * density
    val headerH = 52f * density
    val openH = 260f * density
    val maxDrop = 52f * density
    val cornerR = 28f * density
    val bleed = 72f

    fun evalSearchField(detach: Float, merging: Boolean, x: Float, y: Float, rtl: Boolean = false): Float {
      val geo = fluidExpandableSearchDropletGeometry(
        totalWidthPx = w,
        totalHeightPx = openH,
        headerHeightPx = headerH,
        maxDropletPx = maxDrop,
        detach = detach,
        merging = merging,
        rtl = rtl,
      )
      val plane = geo.toPlaneShape(
        cornerRadiusPx = cornerR,
        bleedPx = bleed,
        nominalBlendPx = fluidTextFieldNominalBlendPx(geo.dropletDiameterPx, density),
        heightMoving = false,
      )
      val renderPlan = PhysicsRenderPlan()
      buildPlanePlan(renderPlan, plane)
      val fieldPlan = GlassFieldPlan()
      physicsFieldPlan(renderPlan, scale = 1f, out = fieldPlan, neckPinch = PhysicsPlaneNeckPinch)
      val sample = GlassFieldSample()
      GlassFieldGeometry.field(
        count = fieldPlan.count,
        rects = fieldPlan.rects,
        radii = fieldPlan.radii,
        blend = fieldPlan.blend,
        smooth = fieldPlan.smooth,
        x = x + bleed,
        y = y + bleed,
        out = sample,
      )
      return sample.distance
    }

    // 1. Senza query: 1 sola lastra continua a riposo.
    val merged = fluidExpandableSearchDropletGeometry(w, openH, headerH, maxDrop, detach = 0f)
    assertTrue(merged.singleMergedSlab)
    assertTrue(merged.isResting)
    assertEquals(1, merged.toPlaneShape(cornerR, bleed, 60f).slabs.size)

    // 2. Durante lo stacco (`detach = 0.65`): 2 lastre con ponte liquido reale nella fascia della testata.
    val mid = fluidExpandableSearchDropletGeometry(w, openH, headerH, maxDrop, detach = 0.65f, merging = false)
    assertFalse(mid.singleMergedSlab)
    assertTrue("collo attivo in stacco (${mid.neck})", mid.neck > 0.9f)
    val midX = (mid.bodyRect.right + mid.dropletRect.left) * 0.5f
    val bridgeD = evalSearchField(detach = 0.65f, merging = false, x = midX, y = headerH * 0.5f)
    assertTrue("ponte liquido AGSL continuo sulla testata della ricerca (d=$bridgeD)", bridgeD < 0f)
    val belowDropD = evalSearchField(detach = 0.65f, merging = false, x = mid.dropletRect.center.x, y = headerH + 60f * density)
    assertTrue("sotto la goccia l'area a destra del pannello resta esterna (d=$belowDropD)", belowDropD > 0f)

    // 3. Al picco del rimbalzo elastico: leggero rinculo corpo + respiro ~1.055x e calcio esterno sulla goccia `×`.
    val peak = fluidExpandableSearchDropletGeometry(w, openH, headerH, maxDrop, detach = 1.0948f, merging = false)
    val apart = fluidExpandableSearchDropletGeometry(w, openH, headerH, maxDrop, detach = 1f, merging = false)
    assertFalse(peak.isResting)
    assertTrue(peak.dropletScale in 1.045f..1.065f)
    assertTrue(peak.dropletKickPx > 0f)
    assertTrue(peak.bodyWidthPx < apart.bodyWidthPx - 1f)
    assertTrue(apart.isResting)
    assertEquals(2, apart.toPlaneShape(cornerR, bleed, 60f).slabs.size)
    val apartMidX = (apart.bodyRect.right + apart.dropletRect.left) * 0.5f
    assertTrue("varco aperto a riposo", evalSearchField(detach = 1f, merging = false, x = apartMidX, y = headerH * 0.5f) > 0f)

    // 4. Specchiatura RTL esatta.
    val apartRtl = fluidExpandableSearchDropletGeometry(w, openH, headerH, maxDrop, detach = 1f, rtl = true)
    assertTrue("in RTL la goccia × sta a sinistra della barra", apartRtl.dropletRect.right < apartRtl.bodyRect.left)
    assertEquals(w - apart.dropletRect.center.x, apartRtl.dropletRect.center.x, 0.01f)
  }

  @Test
  fun `chip filtro della ricerca espandibile ha rimbalzo elastico calibrato da 0,94 a 1,06 e quiete`() {
    assertEquals(0.94f, FluidExpandableSearchMotion.ChipSelectDipScale, 0.001f)
    val bounceVec = FluidExpandableSearchMotion.chipSelectBounceSpec().vectorize(Float.VectorConverter)
    val start = AnimationVector1D(FluidExpandableSearchMotion.ChipSelectDipScale)
    val target = AnimationVector1D(1f)
    val initialVelocity = AnimationVector1D(FluidExpandableSearchMotion.ChipSelectBounceVelocity)

    var maxScale = 0f
    var peakMs = 0
    var reachedPeak = false
    var minAfterPeak = Float.MAX_VALUE
    for (ms in 0..500 step 2) {
      val s = bounceVec.getValueFromNanos(ms * 1_000_000L, start, target, initialVelocity).value
      if (s > maxScale) {
        maxScale = s
        peakMs = ms
      }
      if (ms > 100 && s < maxScale - 0.005f) reachedPeak = true
      if (reachedPeak && s < minAfterPeak) minAfterPeak = s
    }
    assertTrue("picco elastico del chip atteso ~1.06x (1.045..1.075), trovato $maxScale a $peakMs ms", maxScale in 1.045f..1.075f)
    assertTrue("picco rapido e vivo entro 140 ms (trovato $peakMs ms)", peakMs in 40..140)
    assertTrue("singolo rimbalzo pulito senza oscillazione marcata (min dopo picco $minAfterPeak)", minAfterPeak >= 0.985f)

    val durationMs = bounceVec.getDurationNanos(start, target, initialVelocity) / 1_000_000L
    assertTrue("il rimbalzo del chip deve assestarsi entro 450 ms (trovato $durationMs ms)", durationMs <= 450L)
  }
}

/** Verifica a tempo di compilazione che le chiamate storiche senza i nuovi parametri continuino a compilare identiche. */
@Composable
internal fun F8p142CompatCalls(backdrop: GlassBackdropState) {
  FluidTextField(value = "", onValueChange = {})
  FluidTextField(
    value = "ciao",
    onValueChange = {},
    modifier = Modifier,
    placeholder = "Email",
    label = "Email",
    enabled = true,
    readOnly = false,
    singleLine = true,
    minLines = 1,
    maxLines = 1,
    isError = false,
    supportingText = null,
    minHeight = 40.dp,
    keyboardOptions = KeyboardOptions.Default,
    keyboardActions = KeyboardActions.Default,
    visualTransformation = VisualTransformation.None,
    showClearButton = true,
    secret = false,
    leading = null,
    trailing = null,
  )
  FluidTextField(value = TextFieldValue(""), onValueChange = {})
  FluidSearchField(query = "", onQueryChange = {}, backdrop = backdrop)
  FluidSearchField(
    query = "note",
    onQueryChange = {},
    modifier = Modifier,
    backdrop = backdrop,
    placeholder = "Cerca",
    labels = FluidSearchLabels(),
    onSearch = null,
    expanded = true,
    onExpandedChange = null,
    navigation = null,
    autoFocus = false,
    onPhoto = false,
    keyboardOptions = KeyboardOptions.Default,
    tokens = emptyList(),
    onTokensChange = null,
    filters = null,
  )
}
