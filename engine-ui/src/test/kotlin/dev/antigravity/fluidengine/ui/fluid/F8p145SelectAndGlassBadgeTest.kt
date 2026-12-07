package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildPlanePlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.theme.resolveFluidColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Prove JVM per **F8.145b / F8.145c / F8.145d (Ondata C · P8)** sul VERO campo SDF AGSL `GlassBody8`:
 * - fisica GOOEY a tre molle accoppiate (`open` + `bridge` + `recoil`) sul campo SDF reale
 *   (`buildPlanePlan` -> `physicsFieldPlan` -> `GlassFieldGeometry.field`):
 *   - zero protuberanza a inizio apertura (`p <= 0.08`) e fine chiusura (`p <= 0.15`) con `far` dentro il
 *     trigger ed `effectiveBlend` / `fieldPlan.blend[1]` a `0`;
 *   - cedimento elastico del trigger verso la tendina (`triggerSag > 0`) mentre il ponte liquido SDF tiene;
 *   - strappo netto del collo con contraccolpo elastico bilaterale (`recoil`) che spinge trigger e tendina in
 *     direzioni opposte prima della posa nitida a `12 dp`;
 *   - riaggancio breve per tensione superficiale in chiusura e rientro pulito senza protuberanza;
 *   - flip automatico verso l'alto, `reducedMotion` (`75 ms` invariato) e continuità/simmetria della freccina;
 * - posizionamento, margini, RTL, contrasto WCAG (≥ 4,5:1 testo, ≥ 3:1 stacco) e retrocompatibilità sorgente/binaria
 *   al 100% di [FluidBadge], [FluidGlassBadge] e [FluidSelect].
 */
class F8p145SelectAndGlassBadgeTest {

  private val lightFilm = Color(0xFFFAFAFA)
  private val darkFilm = Color(0xFF4A4A4E)

  private data class ThemeCase(val name: String, val dark: Boolean, val scheme: ColorScheme, val film: Color)

  private fun themeCases(): List<ThemeCase> =
    listOf("fluid", "ember", "ocean", "jade").flatMap { preset ->
      listOf(false, true).map { dark ->
        ThemeCase(
          name = "$preset/dark=$dark",
          dark = dark,
          scheme = resolveFluidColorScheme(
            settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = preset),
            isDark = dark,
          ),
          film = if (dark) darkFilm else lightFilm,
        )
      }
    }

  private fun sampleAt(spec: AnimationSpec<Float>, ms: Int, from: Float, to: Float): Float {
    val vec = spec.vectorize(Float.VectorConverter)
    return vec.getValueFromNanos(
      ms * 1_000_000L,
      AnimationVector1D(from),
      AnimationVector1D(to),
      AnimationVector1D(0f),
    ).value
  }

  private fun durationMs(spec: AnimationSpec<Float>, from: Float, to: Float): Long {
    val vec = spec.vectorize(Float.VectorConverter)
    return vec.getDurationNanos(
      AnimationVector1D(from),
      AnimationVector1D(to),
      AnimationVector1D(0f),
    ) / 1_000_000L
  }

  /** Costruisce il [GlassFieldPlan] reale destinato allo shader `GlassBody8` da una [FluidSelectFieldGeometry]. */
  private fun buildGlassFieldPlan(
    geo: FluidSelectFieldGeometry,
    reducedMotion: Boolean = false,
  ): GlassFieldPlan {
    val plane = geo.toPlaneShape(stageLeft = 0f, stageTop = 0f, reducedMotion = reducedMotion)
    val renderPlan = PhysicsRenderPlan()
    buildPlanePlan(renderPlan, plane)
    val fieldPlan = GlassFieldPlan()
    physicsFieldPlan(renderPlan, scale = 1f, out = fieldPlan, neckPinch = PhysicsPlaneNeckPinch)
    return fieldPlan
  }

  /** Valuta la distanza SDF reale del kernel `GlassBody8` nel punto `(x, y)` per la geometria [geo]. */
  private fun evaluateGeometryField(
    geo: FluidSelectFieldGeometry,
    x: Float,
    y: Float,
    reducedMotion: Boolean = false,
  ): Float {
    val fieldPlan = buildGlassFieldPlan(geo, reducedMotion)
    val sample = GlassFieldSample()
    GlassFieldGeometry.field(
      count = fieldPlan.count,
      rects = fieldPlan.rects,
      radii = fieldPlan.radii,
      blend = fieldPlan.blend,
      smooth = fieldPlan.smooth,
      x = x,
      y = y,
      out = sample,
    )
    return sample.distance
  }

  /** Valuta la distanza SDF reale del kernel `GlassBody8` nel punto `(x, y)` nello spazio host. */
  private fun evaluateSelectField(
    anchor: Rect,
    placement: FluidSelectPlacement,
    fullPanelHeightPx: Float,
    gapPx: Float,
    panelCornerPx: Float,
    density: Float,
    progress: Float,
    closing: Boolean,
    reducedMotion: Boolean = false,
    x: Float,
    y: Float,
  ): Float {
    val geo = fluidSelectFieldGeometry(
      anchor = anchor,
      placement = placement,
      fullPanelHeightPx = fullPanelHeightPx,
      gapPx = gapPx,
      panelCornerPx = panelCornerPx,
      density = density,
      progress = progress,
      closing = closing,
      reducedMotion = reducedMotion,
    )
    return evaluateGeometryField(geo, x = x, y = y, reducedMotion = reducedMotion)
  }

  // --- Campo SDF reale GlassBody8 (zero protuberanza, triggerSag, strappo con recoil bilaterale, riaggancio) -------

  @Test
  fun `closed select collapses into a single resting slab inside GlassBody8`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f) // 300x48 dp
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    val geo = fluidSelectFieldGeometry(anchor, placement, fullH, gapPx, cornerPx, density, progress = 0f, closing = false)
    assertTrue("da chiuso collassa in una sola lastra", geo.singleMergedSlab)
    assertTrue("da chiuso è a riposo", geo.isResting)
    assertEquals(-1f, geo.neck, 0f)
    assertEquals(0f, geo.protrusionPx, 0.001f)
    assertEquals(0f, geo.effectiveBlendPx, 0.001f)

    val plane = geo.toPlaneShape(stageLeft = 0f, stageTop = 0f)
    assertEquals("da chiuso lo shader riceve esattamente 1 lastra", 1, plane.slabs.size)
    assertTrue("la forma piano è a riposo", plane.resting)
  }

  @Test
  fun `open start and close end leave zero protruding bump and effectiveBlend decays to zero`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f) // 300x48 dp
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    // 1. Inizio apertura (p <= 0.08): `far` resta dentro il trigger (`<= anchor.bottom`), ZERO protuberanza, `k = 0`.
    for (p in listOf(0f, 0.02f, 0.05f, 0.08f)) {
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        open = p, bridge = 0.6f, recoil = 0f, closing = false,
      )
      assertTrue(
        "apertura p=$p: far (${geo.farEdgePx}) non deve sporgere oltre anchor.bottom (${anchor.bottom})",
        geo.farEdgePx <= anchor.bottom + 0.01f,
      )
      assertEquals("apertura p=$p: zero sporgenza", 0f, geo.protrusionPx, 0.001f)
      assertEquals("apertura p=$p: effectiveBlend deve tendere a 0", 0f, geo.effectiveBlendPx, 0.001f)
      assertTrue("apertura p=$p: collassa in 1 lastra pulita", geo.singleMergedSlab)
      val outsideBelowD = evaluateGeometryField(geo, x = anchor.center.x, y = anchor.bottom + 2f * density)
      assertTrue("apertura p=$p: a +2 dp sotto il trigger il campo SDF è completamente fuori (d=$outsideBelowD)", outsideBelowD > 0f)
    }

    // 2. Fine chiusura (p <= 0.15): `far` è già rientrato dentro il trigger, ZERO protuberanza, `k = 0`, `triggerSag = 0`.
    for (p in listOf(0.15f, 0.12f, 0.08f, 0.03f, 0f)) {
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        open = p, bridge = 0.85f, recoil = 0f, closing = true,
      )
      assertTrue(
        "chiusura p=$p: far (${geo.farEdgePx}) deve essere rientrato dentro anchor.bottom (${anchor.bottom})",
        geo.farEdgePx <= anchor.bottom + 0.01f,
      )
      assertEquals("chiusura p=$p: zero protuberanza residua", 0f, geo.protrusionPx, 0.001f)
      assertEquals("chiusura p=$p: effectiveBlend == 0", 0f, geo.effectiveBlendPx, 0.001f)
      assertEquals("chiusura p=$p: triggerSag == 0", 0f, geo.triggerSagPx, 0.001f)
      assertTrue("chiusura p=$p: 1 sola lastra pulita", geo.singleMergedSlab)
      val outsideBelowD = evaluateGeometryField(geo, x = anchor.center.x, y = anchor.bottom + 2f * density)
      assertTrue("chiusura p=$p: nessuna protuberanza sotto il bordo del trigger (d=$outsideBelowD)", outsideBelowD > 0f)
    }

    // 3. Appena oltre la soglia di chiusura (p = 0.17), `effectiveBlend` è già quasi nullo (modulato da smoothstep(0, 90 dp)).
    val justBeforeTuck = fluidSelectFieldGeometry(
      anchor, placement, fullH, gapPx, cornerPx, density,
      open = 0.17f, bridge = 0.85f, recoil = 0f, closing = true,
    )
    assertTrue(
      "a p=0.17 in chiusura effectiveBlend è già quasi zero (${justBeforeTuck.effectiveBlendPx} px)",
      justBeforeTuck.effectiveBlendPx < 2f * density,
    )

    // 4. Stessa garanzia di zero protuberanza anche col flip verso l'alto (bordo superiore del trigger).
    val bottomAnchor = Rect(80f, 1180f, 680f, 1276f)
    val upPlacement = fluidSelectPlacement(bottomAnchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)
    assertTrue(upPlacement.opensUpward)
    val upCloseEnd = fluidSelectFieldGeometry(
      bottomAnchor, upPlacement, fullH, gapPx, cornerPx, density,
      open = 0.15f, bridge = 0.85f, recoil = 0f, closing = true,
    )
    assertTrue("flip verso l'alto chiusura p=0.15: far resta dentro anchor.top", upCloseEnd.farEdgePx >= bottomAnchor.top - 0.01f)
    assertEquals(0f, upCloseEnd.protrusionPx, 0.001f)
    assertEquals(0f, upCloseEnd.effectiveBlendPx, 0.001f)
  }

  @Test
  fun `during liquid pull trigger shows triggerSag toward panel and real GlassBody8 concave bridge`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f) // 300x48 dp
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    // Simula l'apertura reale a 60 Hz tramite il motore a 3 molle accoppiate.
    val engine = FluidSelectPhysicsEngine()
    val dt = 1f / 60f
    var maxSagPx = 0f
    var maxTriggerDownPx = 0f
    var verifiedBridge = false
    var verifiedParity = false

    for (frame in 0 until 20) {
      engine.step(dt, expanded = true, anchor, placement, fullH, gapPx, cornerPx, density)
      val snap = engine.snapshot()
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        open = snap.open, bridge = snap.bridge, recoil = snap.recoil, closing = snap.closing,
      )
      if (geo.triggerSagPx > maxSagPx) maxSagPx = geo.triggerSagPx
      if (geo.triggerOffsetYPx > maxTriggerDownPx) maxTriggerDownPx = geo.triggerOffsetYPx

      // Verifica parità esatta fra actualBlendPx e fieldPlan.blend[1] consegnato a GlassBody8.
      if (!geo.singleMergedSlab && geo.actualBlendPx > 1f) {
        val fieldPlan = buildGlassFieldPlan(geo)
        assertEquals(
          "frame $frame: fieldPlan.blend[1] deve coincidere con actualBlendPx",
          geo.actualBlendPx,
          fieldPlan.blend[1],
          0.25f,
        )
        verifiedParity = true
      }

      // Quando c'è già varco positivo e il ponte è ancora agganciato, verifica la clessidra reale nel campo SDF.
      if (geo.joined && geo.currentGapPx > 2f * density && !verifiedBridge) {
        val midGapY = (geo.triggerRect.bottom + geo.panelRect.top) / 2f
        val centerD = evaluateGeometryField(geo, x = anchor.center.x, y = midGapY)
        val leftFlankD = evaluateGeometryField(geo, x = anchor.left + 12f * density, y = midGapY)
        val rightFlankD = evaluateGeometryField(geo, x = anchor.right - 12f * density, y = midGapY)
        assertTrue("frame $frame: ponte SDF chiuso al centro (d=$centerD)", centerD < 0f)
        assertTrue("frame $frame: fianco sinistro aperto a clessidra (d=$leftFlankD)", leftFlankD > 0f)
        assertTrue("frame $frame: fianco destro aperto a clessidra (d=$rightFlankD)", rightFlankD > 0f)
        // La larghezza iniziale parte intorno al 60%+ del trigger (mai una lingua strettissima).
        assertTrue("frame $frame: tendina ampia (>= 60% del trigger, era ${geo.widthFraction})", geo.widthFraction >= 0.60f)
        verifiedBridge = true
      }
    }

    assertTrue("parità blend su GlassBody8 verificata", verifiedParity)
    assertTrue("ponte liquido concavo verificato sul campo SDF reale", verifiedBridge)
    assertTrue("durante il tiro il trigger cede verso la tendina (maxSag=${maxSagPx / density} dp)", maxSagPx >= 2.0f * density)
    assertTrue("il centro del trigger si sposta verso il basso durante il tiro (${maxTriggerDownPx / density} dp)", maxTriggerDownPx >= 2.0f * density)
  }

  @Test
  fun `neck snap injects bilateral recoil moving trigger and panel in opposite directions before clean 12dp rest`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f) // 300x48 dp
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    val engine = FluidSelectPhysicsEngine()
    val dt = 1f / 60f
    var snapFrame = -1
    var sawOppositeRecoil = false
    var minTriggerOffsetAfterSnap = Float.POSITIVE_INFINITY
    var maxPanelRecoilAfterSnap = Float.NEGATIVE_INFINITY
    var maxGapAfterSnap = 0f

    for (frame in 0 until 40) {
      engine.step(dt, expanded = true, anchor, placement, fullH, gapPx, cornerPx, density)
      val snap = engine.snapshot()
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        open = snap.open, bridge = snap.bridge, recoil = snap.recoil, closing = snap.closing,
      )
      if (snap.snapped && snapFrame < 0) {
        snapFrame = frame
      }
      if (snap.snapped && snap.recoil > 0.25f) {
        if (geo.triggerOffsetYPx < -1f * density && geo.panelRecoilOffsetYPx > 1f * density) {
          sawOppositeRecoil = true
        }
        if (geo.triggerOffsetYPx < minTriggerOffsetAfterSnap) minTriggerOffsetAfterSnap = geo.triggerOffsetYPx
        if (geo.panelRecoilOffsetYPx > maxPanelRecoilAfterSnap) maxPanelRecoilAfterSnap = geo.panelRecoilOffsetYPx
        if (geo.currentGapPx > maxGapAfterSnap) maxGapAfterSnap = geo.currentGapPx
      }
    }

    assertTrue("il collo deve spezzarsi entro ~150..260 ms (frame $snapFrame = ${snapFrame * 16.7f} ms)", snapFrame in 8..16)
    assertTrue("allo strappo trigger e tendina devono muoversi in direzioni opposte", sawOppositeRecoil)
    assertTrue("il trigger scatta verso l'alto al contraccolpo (${minTriggerOffsetAfterSnap / density} dp)", minTriggerOffsetAfterSnap <= -1.8f * density)
    assertTrue("la tendina riceve spinta verso il basso al contraccolpo (${maxPanelRecoilAfterSnap / density} dp)", maxPanelRecoilAfterSnap >= 2.5f * density)
    assertTrue("il varco supera brevemente i 12 dp al contraccolpo (${maxGapAfterSnap / density} dp)", maxGapAfterSnap > gapPx + 2f * density)

    // Entro ~450 ms (frame 28) l'animazione è quasi posata; a riposo finale (1, 0, 0) torna nitida a 12 dp.
    val rest = fluidSelectFieldGeometry(
      anchor, placement, fullH, gapPx, cornerPx, density,
      open = 1f, bridge = 0f, recoil = 0f, closing = false,
    )
    assertTrue("a riposo aperto isResting = true", rest.isResting)
    assertEquals(anchor, rest.triggerRect)
    assertEquals(gapPx, rest.currentGapPx, 0.01f)
    assertEquals(placement.widthPx, rest.panelRect.width, 0.01f)
    assertEquals(fullH, rest.panelRect.height, 0.01f)
    assertEquals(cornerPx, rest.panelRadii.topLeft, 0.01f)
    val restGapD = evaluateGeometryField(rest, x = anchor.center.x, y = anchor.bottom + gapPx / 2f)
    assertTrue("a riposo aperto il varco di 12 dp è nitidamente separato nel campo SDF (d=$restGapD)", restGapD > 0f)
  }

  @Test
  fun `closing re-catches a brief SDF bridge then tucks cleanly inside trigger with zero residual bump`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f)
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    // Parte da aperto a riposo e simula la chiusura a 60 Hz.
    val engine = FluidSelectPhysicsEngine()
    engine.snap(expanded = true)
    val dt = 1f / 60f
    var sawSeparatedAtStart = false
    var sawRecatchBridge = false
    var sawCleanTuck = false

    for (frame in 0 until 26) {
      val stillMoving = engine.step(dt, expanded = false, anchor, placement, fullH, gapPx, cornerPx, density)
      val snap = engine.snapshot()
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        open = snap.open, bridge = snap.bridge, recoil = snap.recoil, closing = true,
      )
      if (frame <= 2 && !geo.joined) {
        val dGap = evaluateGeometryField(geo, x = anchor.center.x, y = anchor.bottom + gapPx / 2f)
        if (dGap > 0f) sawSeparatedAtStart = true
      }
      if (geo.joined && geo.currentGapPx > 0.5f * density) {
        val midGapY = (geo.triggerRect.bottom + geo.panelRect.top) / 2f
        val dBridge = evaluateGeometryField(geo, x = anchor.center.x, y = midGapY)
        if (dBridge < 0f) sawRecatchBridge = true
      }
      if (snap.open <= FluidSelectMotion.CloseRetractEnd) {
        assertEquals("frame $frame (p=${snap.open}): zero protuberanza sotto p=0.15", 0f, geo.protrusionPx, 0.001f)
        assertEquals("frame $frame (p=${snap.open}): blend == 0 sotto p=0.15", 0f, geo.effectiveBlendPx, 0.001f)
        assertTrue("frame $frame (p=${snap.open}): collassato in 1 lastra", geo.singleMergedSlab)
        sawCleanTuck = true
      }
      if (!stillMoving) break
    }

    assertTrue("a inizio chiusura le due lastre partono separate", sawSeparatedAtStart)
    assertTrue("in chiusura la tendina riaggancia un breve ponte liquido SDF", sawRecatchBridge)
    assertTrue("in fine chiusura rientra senza alcuna protuberanza residua", sawCleanTuck)
  }

  @Test
  fun `upward flip mirrors triggerSag, SDF liquid bridge and bilateral recoil above the trigger`() {
    val density = 2f
    val bottomAnchor = Rect(80f, 1180f, 680f, 1276f)
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(bottomAnchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)
    assertTrue("vicino al fondo apre verso l'alto", placement.opensUpward)

    val engine = FluidSelectPhysicsEngine()
    val dt = 1f / 60f
    var sawUpwardSag = false
    var sawUpwardBridge = false
    var sawUpwardOppositeRecoil = false

    for (frame in 0 until 32) {
      engine.step(dt, expanded = true, bottomAnchor, placement, fullH, gapPx, cornerPx, density)
      val snap = engine.snapshot()
      val geo = fluidSelectFieldGeometry(
        bottomAnchor, placement, fullH, gapPx, cornerPx, density,
        open = snap.open, bridge = snap.bridge, recoil = snap.recoil, closing = snap.closing,
      )
      if (!snap.snapped && geo.triggerOffsetYPx < -1.5f * density) {
        sawUpwardSag = true
      }
      if (geo.joined && geo.currentGapPx > 2f * density && !sawUpwardBridge) {
        assertTrue("la tendina emerge sopra al trigger", geo.panelRect.bottom < geo.triggerRect.top)
        assertTrue(
          "la cupola arrotondata sta sul bordo inferiore affacciato al trigger",
          geo.panelRadii.bottomLeft >= geo.panelRadii.topLeft,
        )
        val midGapY = (geo.panelRect.bottom + geo.triggerRect.top) / 2f
        val upBridgeD = evaluateGeometryField(geo, x = bottomAnchor.center.x, y = midGapY)
        assertTrue("col flip verso l'alto il ponte SDF si tende sopra al trigger (d=$upBridgeD)", upBridgeD < 0f)
        sawUpwardBridge = true
      }
      if (snap.snapped && snap.recoil > 0.25f) {
        // Col flip verso l'alto il trigger scatta GIÙ (+Y) e la tendina scatta SU (-Y).
        if (geo.triggerOffsetYPx > 1f * density && geo.panelRecoilOffsetYPx < -1f * density) {
          sawUpwardOppositeRecoil = true
        }
      }
    }

    assertTrue("col flip verso l'alto il trigger cede verso l'alto durante il tiro", sawUpwardSag)
    assertTrue("col flip verso l'alto forma un vero ponte SDF sopra al trigger", sawUpwardBridge)
    assertTrue("col flip verso l'alto il contraccolpo spinge trigger in giù e tendina in su", sawUpwardOppositeRecoil)

    val restUpD = evaluateSelectField(
      bottomAnchor, placement, fullH, gapPx, cornerPx, density,
      progress = 1f, closing = false, x = bottomAnchor.center.x, y = bottomAnchor.top - gapPx / 2f,
    )
    assertTrue("a riposo aperto verso l'alto il varco sopra al trigger è nitido (d=$restUpD)", restUpD > 0f)
  }

  @Test
  fun `reduced motion disables SDF neck and keeps undeformed panel slab across entire travel`() {
    val density = 2f
    val anchor = Rect(80f, 120f, 680f, 216f)
    val gapPx = 12f * density
    val cornerPx = 20f * density
    val fullH = 220f * density
    val placement = fluidSelectPlacement(anchor, IntSize(800, 1440), fullH, gapPx, 32f, 320f)

    for (step in 0..20) {
      val p = step / 20f
      assertEquals(-1f, fluidSelectNeck(p, closing = false, reducedMotion = true), 0f)
      assertEquals(-1f, fluidSelectNeck(p, closing = true, reducedMotion = true), 0f)
      val geo = fluidSelectFieldGeometry(
        anchor, placement, fullH, gapPx, cornerPx, density,
        progress = p, closing = false, reducedMotion = true,
      )
      assertEquals("p=$p: reducedMotion non deforma la larghezza", placement.widthPx, geo.panelRect.width, 0.01f)
      assertEquals("p=$p: reducedMotion non deforma l'altezza", fullH, geo.panelRect.height, 0.01f)
      assertEquals("p=$p: reducedMotion mantiene il distacco 12 dp", gapPx, geo.currentGapPx, 0.01f)
      assertTrue("p=$p: reducedMotion resta a riposo", geo.isResting)
      val plane = geo.toPlaneShape(0f, 0f, reducedMotion = true)
      assertEquals("p=$p: in reducedMotion l'overlay disegna solo la tendina", 1, plane.slabs.size)
    }
  }

  // --- Tempi e molle organiche (FluidMotion · fascia 400–450 ms apertura / 300–350 ms chiusura) ---------------------

  @Test
  fun `opening spring is readable around 420ms critically damped while recoil supplies the elastic snap`() {
    val spec = FluidSelectMotion.openSpring()
    val at120 = sampleAt(spec, 120, 0f, 1f)
    val at250 = sampleAt(spec, 250, 0f, 1f)
    val at420 = sampleAt(spec, 420, 0f, 1f)

    var prev = 0f
    for (ms in 4..600 step 4) {
      val v = sampleAt(spec, ms, 0f, 1f)
      assertTrue("molla open criticamente smorzata non oscilla sopra 1.0 (a $ms ms era $v)", v <= 1.0005f)
      assertTrue("molla open monotona crescente a $ms ms ($v >= $prev)", v >= prev - 0.0001f)
      prev = v
    }

    assertTrue("a 120 ms la tendina sta emergendo decisa (era $at120)", at120 in 0.42f..0.65f)
    assertTrue("a 250 ms ha superato l'80% della corsa (era $at250)", at250 >= 0.82f)
    assertTrue("entro 420 ms è posata entro il 2% (era $at420)", abs(at420 - 1f) <= 0.025f)
  }

  @Test
  fun `closing spring is critically damped around 320ms with zero bounce and content vanishes by 120ms`() {
    val closeSpec = FluidSelectMotion.closeSpring()
    val contentSpec = FluidSelectMotion.closeContentSpec()

    var prev = 1f
    for (ms in 4..500 step 4) {
      val v = sampleAt(closeSpec, ms, 1f, 0f)
      assertTrue("a $ms ms nessun rimbalzo sotto 0 (era $v)", v >= -0.0001f)
      assertTrue("chiusura monotona decrescente a $ms ms ($v <= $prev)", v <= prev + 0.0001f)
      prev = v
    }

    val at90 = sampleAt(closeSpec, 90, 1f, 0f)
    val at180 = sampleAt(closeSpec, 180, 1f, 0f)
    val at330 = sampleAt(closeSpec, 330, 1f, 0f)
    val closeDur = durationMs(closeSpec, 1f, 0f)

    assertTrue("a 90 ms in rientro deciso (era $at90)", at90 in 0.30f..0.60f)
    assertTrue("a 180 ms quasi rientrato (era $at180)", at180 <= 0.16f)
    assertTrue("a 330 ms praticamente fermo (era $at330)", at330 <= 0.015f)
    assertTrue("durata chiusura attesa in 260..420 ms (era $closeDur ms)", closeDur in 260L..420L)

    // Il contenuto sparisce pulito entro 120 ms, prima che il vetro rientri nel trigger.
    assertEquals(0f, sampleAt(contentSpec, 120, 1f, 0f), 0.001f)
    assertEquals(0f, sampleAt(contentSpec, 140, 1f, 0f), 0.001f)
    assertTrue("a 55 ms il contenuto sta sfumando", sampleAt(contentSpec, 55, 1f, 0f) in 0.20f..0.85f)

    // «Riduci movimento» resta invariato a 75 ms.
    assertEquals(75L, durationMs(FluidSelectMotion.reducedFadeSpec(), 0f, 1f))
  }

  @Test
  fun `chevron flips smoothly as one symmetric unbroken mark across every frame`() {
    val expectedSpan = 9.2f / 24f
    var prevApexY = Float.POSITIVE_INFINITY

    for (step in 0..100) {
      val p = step / 100f
      val g = fluidSelectChevronGeometry(p)
      assertTrue("p=$p: coordinate finite", g.leftX.isFinite() && g.leftY.isFinite() && g.apexX.isFinite() && g.apexY.isFinite() && g.rightX.isFinite() && g.rightY.isFinite())
      assertTrue("p=$p: dentro la scatola normalizzata [0.1, 0.9]", g.leftX in 0.1f..0.9f && g.rightX in 0.1f..0.9f && g.leftY in 0.1f..0.9f && g.apexY in 0.1f..0.9f)
      // Simmetria bilaterale esatta: impossibile formare una «L» o un «<» storti in nessun fotogramma.
      assertEquals("p=$p: apice centrato in X", 0.5f, g.apexX, 1e-5f)
      assertEquals("p=$p: estremi speculari in X", 1f, g.leftX + g.rightX, 1e-5f)
      assertEquals("p=$p: estremi allineati in Y", g.leftY, g.rightY, 1e-5f)
      assertEquals("p=$p: bracci di lunghezza identica", g.leftArmLength, g.rightArmLength, 1e-5f)
      // Tratto sempre visibile e intero, mai spessore nullo né larghezza collassata (nemmeno a p = 0.5).
      assertEquals("p=$p: apertura orizzontale costante", expectedSpan, g.horizontalSpan, 1e-5f)
      assertTrue("p=$p: tratto intero sempre visibile", g.strokeWidthFraction >= 0.08f)
      assertTrue("p=$p: ribaltamento monotono verso l'alto (${g.apexY} <= $prevApexY)", g.apexY <= prevApexY + 1e-5f)
      prevApexY = g.apexY
    }

    val closed = fluidSelectChevronGeometry(0f)
    val mid = fluidSelectChevronGeometry(0.5f)
    val open = fluidSelectChevronGeometry(1f)
    val overshoot = fluidSelectChevronGeometry(1.05f)

    assertTrue("da chiuso punta in giù (v)", closed.apexY > closed.leftY + 0.15f)
    assertEquals("a metà corsa passa per un trattino orizzontale pulito", mid.leftY, mid.apexY, 1e-5f)
    assertTrue("da aperto punta in su (^)", open.apexY < open.leftY - 0.15f)
    assertEquals("il micro-rimbalzo oltre 1.0 non deforma la freccina", open, overshoot)
  }

  @Test
  fun `row visibility hides uncovered rows while panel expands so letters are never sliced in half`() {
    val fullH = 400f
    val halfVisibleH = 190f
    val row0 = fluidSelectRowVisibility(0f, 90f, halfVisibleH, fullH, opensUpward = false, baseContentAlpha = 1f, reducedMotion = false)
    val row2 = fluidSelectRowVisibility(200f, 290f, halfVisibleH, fullH, opensUpward = false, baseContentAlpha = 1f, reducedMotion = false)
    assertEquals(1f, row0, 0.01f)
    assertEquals(0f, row2, 0.01f)

    val upNear = fluidSelectRowVisibility(310f, 400f, halfVisibleH, fullH, opensUpward = true, baseContentAlpha = 1f, reducedMotion = false)
    val upFar = fluidSelectRowVisibility(0f, 90f, halfVisibleH, fullH, opensUpward = true, baseContentAlpha = 1f, reducedMotion = false)
    assertEquals(1f, upNear, 0.01f)
    assertEquals(0f, upFar, 0.01f)
  }

  // --- Posizionamento, RTL e flip automatico verso l'alto -----------------------------------------------------------

  @Test
  fun `dropdown opens downward when room below and flips upward near bottom of screen`() {
    val host = IntSize(800, 1440)
    val gap = 24f
    val margin = 32f
    val minW = 320f
    val desiredH = 420f

    val topAnchor = Rect(left = 40f, top = 180f, right = 600f, bottom = 276f)
    val down = fluidSelectPlacement(topAnchor, host, desiredH, gap, margin, minW)
    assertFalse("con spazio sotto deve aprire verso il basso", down.opensUpward)
    assertEquals(topAnchor.bottom + gap, down.topPx, 0.5f)
    assertEquals(topAnchor.width, down.widthPx, 0.5f)
    assertEquals(desiredH, down.maxHeightPx, 0.5f)

    val bottomAnchor = Rect(left = 40f, top = 1220f, right = 600f, bottom = 1316f)
    val up = fluidSelectPlacement(bottomAnchor, host, desiredH, gap, margin, minW)
    assertTrue("vicino al fondo deve capovolgersi verso l'alto", up.opensUpward)
    assertTrue("il pannello sta sopra al trigger rispettando il distacco", up.topPx + up.maxHeightPx <= bottomAnchor.top - gap + 0.5f)
    assertTrue("resta dentro il margine superiore", up.topPx >= margin - 0.5f)
  }

  @Test
  fun `dropdown enforces comfortable min width, screen margins and RTL right-edge alignment`() {
    val host = IntSize(720, 1280)
    val narrowRightAnchor = Rect(left = 600f, top = 200f, right = 690f, bottom = 296f)
    val placed = fluidSelectPlacement(narrowRightAnchor, host, 300f, gapPx = 24f, marginPx = 32f, minWidthPx = 320f)

    assertEquals(320f, placed.widthPx, 0.5f)
    assertTrue("non deve uscire dal bordo destro", placed.leftPx + placed.widthPx <= host.width - 32f + 0.5f)
    assertTrue("non deve uscire dal bordo sinistro", placed.leftPx >= 32f - 0.5f)

    val narrowCenterAnchor = Rect(left = 400f, top = 200f, right = 520f, bottom = 296f)
    val placedRtl = fluidSelectPlacement(narrowCenterAnchor, host, 300f, gapPx = 24f, marginPx = 32f, minWidthPx = 320f, rtl = true)
    assertEquals("in RTL allinea il margine destro al trigger", narrowCenterAnchor.right, placedRtl.leftPx + placedRtl.widthPx, 0.5f)
  }

  // --- Contrasto WCAG per FluidSelect (chiaro e scuro) --------------------------------------------------------------

  @Test
  fun `select labels, placeholders, supporting text and selected checkmarks meet 4_5 to 1 contrast`() {
    for (case in themeCases()) {
      for (reduce in listOf(false, true)) {
        val c = fluidSelectColors(case.scheme, case.dark, reduceTransparency = reduce)
        val ground = case.scheme.surface.copy(alpha = 1f)
        val triggerBg = c.triggerFill.compositeOver(ground)
        val dropdownBg = c.dropdownFill.compositeOver(ground)
        val selectedBg = c.selectedPillFill.compositeOver(dropdownBg)

        val labelRatio = fluidContrastRatio(c.labelInk, triggerBg)
        val placeholderRatio = fluidContrastRatio(c.placeholderInk, triggerBg)
        val supportingRatio = fluidContrastRatio(c.supportingInk, dropdownBg)
        val accentRatio = fluidContrastRatio(c.selectedAccentInk, selectedBg)

        assertTrue("${case.name} reduce=$reduce label: $labelRatio", labelRatio >= 4.5f - 0.02f)
        assertTrue("${case.name} reduce=$reduce placeholder: $placeholderRatio", placeholderRatio >= 4.5f - 0.02f)
        assertTrue("${case.name} reduce=$reduce supporting: $supportingRatio", supportingRatio >= 4.5f - 0.02f)
        assertTrue("${case.name} reduce=$reduce selectedAccent: $accentRatio", accentRatio >= 4.5f - 0.02f)
      }
    }
  }

  // --- Contrasto WCAG per FluidBadge(glass = true) e FluidGlassBadge su tutta la palette ----------------------------

  private val stressColors = listOf(
    Color(0xFFFFF176), Color(0xFFBDBDBD), Color(0xFF8BC34A), Color(0xFF00BE64), Color(0xFF4CAF50),
    Color(0xFF42A5F5), Color(0xFF9575CD), Color(0xFFEF5350), Color(0xFF808080), Color(0xFF1F2A44),
    Color(0xFF101010), Color.White, Color.Black,
  )

  @Test
  fun `glass badge maintains 3 to 1 separation and 4_5 to 1 ink contrast across full palette light and dark`() {
    for (case in themeCases()) {
      val behinds = listOf(
        case.scheme.surface,
        case.scheme.surfaceContainerLow,
        case.scheme.surfaceContainerHigh,
        case.film,
      )
      val palette = stressColors + case.scheme.primary + FluidIdentityColors.palette.flatMap { listOf(it.light, it.dark) }

      for (reduce in listOf(false, true)) {
        for (color in palette) {
          val glass = fluidGlassBadgeColors(
            color = color,
            scheme = case.scheme,
            glassFilm = case.film,
            dark = case.dark,
            reduceTransparency = reduce,
          )
          if (reduce) {
            assertEquals("${case.name}: con reduceTransparency il fill deve essere opaco", 1f, glass.fill.alpha, 0.001f)
          }
          for (behind in behinds) {
            val composed = glass.fill.compositeOver(behind)
            val surfaceRatio = fluidContrastRatio(composed, behind)
            val inkRatio = fluidContrastRatio(glass.ink, composed)
            assertTrue(
              "${case.name} reduce=$reduce color=$color su $behind -> stacco $surfaceRatio:1",
              surfaceRatio >= FluidFillMinContrast - 0.02f,
            )
            assertTrue(
              "${case.name} reduce=$reduce color=$color su $behind -> testo $inkRatio:1",
              inkRatio >= FluidInkMinContrast - 0.02f,
            )
          }
        }
      }
    }
  }

  // --- Retrocompatibilità sorgente e binaria di FluidBadge e FluidSelect --------------------------------------------

  @Test
  fun `FluidBadge preserves both the binary 5-param JVM bridge and the new glass overload`() {
    val methods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidBadgeKt")
      .declaredMethods
      .filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }
      .filter { it.name == "FluidBadge" || it.name.startsWith("FluidBadge-") }
      .filter { it.parameterTypes.any { p -> p.name == "androidx.compose.runtime.Composer" } }

    val paramCounts = methods.map { it.parameterCount }.toSet()
    assertTrue("deve esistere il bridge binario storico a 8 parametri JVM (trovati: $paramCounts)", 8 in paramCounts)
    assertTrue("deve esistere il nuovo overload a 10 parametri JVM (trovati: $paramCounts)", 10 in paramCounts)

    val glassMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidBadgeKt")
      .declaredMethods
      .filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }
      .filter { it.name == "FluidGlassBadge" || it.name.startsWith("FluidGlassBadge-") }
      .filter { it.parameterTypes.any { p -> p.name == "androidx.compose.runtime.Composer" } }
    assertTrue("devono esistere gli overload FluidGlassBadge(text) e FluidGlassBadge(count) (trovati: ${glassMethods.size})", glassMethods.size >= 2)
  }

  @Test
  fun `classic FluidBadge helpers remain identical`() {
    assertEquals("3", fluidBadgeText(3))
    assertEquals("99+", fluidBadgeText(120))
    assertEquals("", fluidBadgeText(0))
    assertEquals(8f, FluidBadgeDefaults.DotSize.value, 0f)
    assertEquals(16f, FluidBadgeDefaults.MinHeight.value, 0f)
    assertEquals(99, FluidBadgeDefaults.Max)
  }
}

/**
 * Controllo di compilazione sorgente: tutte le chiamate storiche di [FluidBadge] (posizionali,
 * nominate e senza argomenti) e le nuove chiamate di [FluidBadge] (`glass = true`), [FluidGlassBadge],
 * [FluidSelect] e [FluidSelectHost] compilano senza alcuna ambiguità.
 */
@Composable
@Suppress("unused")
internal fun F8p145SourceCompatibilityChecks(backdrop: GlassBackdropState?) {
  // Chiamate storiche FluidBadge
  FluidBadge()
  FluidBadge(count = 3)
  FluidBadge(3)
  FluidBadge(12, Modifier, 99, Color.Red, "12 non lette")
  FluidBadge(count = null, color = Color.Blue, contentDescription = "Novità")

  // Nuove chiamate FluidBadge vetro + FluidGlassBadge
  FluidBadge(count = 12, glass = true)
  FluidBadge(count = null, glass = true, backdrop = backdrop)
  FluidGlassBadge(text = "Nuovo")
  FluidGlassBadge("Beta", color = Color(0xFF5856D6), backdrop = backdrop)
  FluidGlassBadge(count = 99)
  FluidGlassBadge(count = null, color = Color(0xFF34C759))

  // Nuove chiamate FluidSelect (generico + rapido String) e FluidSelectHost
  val hostState = rememberFluidSelectHostState()
  FluidSelectHost(state = hostState) {
    FluidSelect(
      options = listOf("Chiaro", "Scuro", "Sistema"),
      selected = "Sistema",
      onSelect = {},
      label = "Tema",
      placeholder = "Scegli",
      backdrop = backdrop,
    )
    FluidSelect(
      options = listOf(
        FluidSelectOption(1, "Bassa", supportingText = "Risparmio"),
        FluidSelectOption(2, "Alta", enabled = false),
      ),
      selected = 1,
      onSelect = { _: Int -> },
    )
  }
}
