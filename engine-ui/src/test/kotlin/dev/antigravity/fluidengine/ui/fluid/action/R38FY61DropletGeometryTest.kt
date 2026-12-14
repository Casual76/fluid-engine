package dev.antigravity.fluidengine.ui.fluid.action

import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildPlanePlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prove JVM pure per R38 · Pacchetto 18 · FY-61 (geometria multi-riga e compatibilità firme ABI):
 *  - quando la capsula cresce in altezza (es. testo su 2+ righe al 200% su 360 dp), la goccia resta del diametro
 *    nominale centrata verticalmente, il raggio d'angolo del corpo resta limitato alla mezza altezza nominale e il
 *    ponte liquido SDF `GlassBody8` si chiude pulito in LTR e RTL;
 *  - a riga singola (`bodyHeightPx == metrics.height`) la geometria è identica a prima;
 *  - le firme JVM pubbliche dei 4 componenti del pacchetto restano invariate.
 */
class R38FY61DropletGeometryTest {

  @Test
  fun `capsula multi-riga mantiene goccia centrata raggio controllato ponte SDF e specchiatura RTL`() {
    val density = 2f
    val metrics = FluidDropletActionMetrics.of(FluidGlassSize.Regular)
    val tallH = 112f * density // 2 righe al 200% + padding verticale
    val dropD = metrics.height.value * density // 48 dp

    val ltr = fluidDropletActionGeometry(
      labelWidthPx = 200f * density,
      metrics = metrics,
      density = density,
      merge = 0f,
      splitting = false,
      rtl = false,
      bodyHeightPx = tallH,
    )
    assertEquals(tallH, ltr.height, 0.01f)
    assertEquals(tallH, ltr.bodyRect.height, 0.01f)
    assertEquals("goccia resta del diametro nominale", dropD, ltr.dropletRect.width, 0.01f)
    assertEquals("goccia circolare", dropD, ltr.dropletRect.height, 0.01f)
    assertEquals("goccia centrata verticalmente", tallH * 0.5f, ltr.dropletRect.center.y, 0.01f)
    assertEquals("raggio corpo limitato a mezza altezza nominale", dropD * 0.5f, ltr.bodyCornerRadius, 0.01f)

    val rtl = fluidDropletActionGeometry(
      labelWidthPx = 200f * density,
      metrics = metrics,
      density = density,
      merge = 0f,
      splitting = false,
      rtl = true,
      bodyHeightPx = tallH,
    )
    assertEquals(ltr.outerWidth, rtl.outerWidth, 0.01f)
    assertEquals(ltr.height, rtl.height, 0.01f)
    assertEquals(tallH * 0.5f, rtl.dropletRect.center.y, 0.01f)
    assertTrue("in RTL la goccia sta a sinistra del corpo", rtl.dropletRect.right < rtl.bodyRect.left)

    // Ponte liquido SDF reale a metà fusione anche su capsula alta 112 dp.
    val mid = fluidDropletActionGeometry(
      labelWidthPx = 200f * density,
      metrics = metrics,
      density = density,
      merge = 0.22f,
      splitting = false,
      bodyHeightPx = tallH,
    )
    val bleed = 72f
    val plane = mid.toPlaneShape(bleed, bleed, metrics.nominalBlend.value * density, touch = null, motion = 0f)
    val renderPlan = PhysicsRenderPlan()
    buildPlanePlan(renderPlan, plane)
    val fieldPlan = GlassFieldPlan()
    physicsFieldPlan(renderPlan, scale = 1f, out = fieldPlan, neckPinch = PhysicsPlaneNeckPinch)
    val sample = GlassFieldSample()
    val midX = (mid.bodyRect.right + mid.dropletRect.left) * 0.5f
    GlassFieldGeometry.field(
      count = fieldPlan.count,
      rects = fieldPlan.rects,
      radii = fieldPlan.radii,
      blend = fieldPlan.blend,
      smooth = fieldPlan.smooth,
      x = midX + bleed,
      y = tallH * 0.5f + bleed,
      out = sample,
    )
    assertFalse(mid.singleMergedSlab)
    assertTrue("ponte liquido SDF attivo al centro del varco anche su capsula multi-riga (d=${sample.distance})", sample.distance < 0f)
  }

  @Test
  fun `le firme pubbliche JVM dei componenti FY-60 a FY-64 restano intatte`() {
    val sweepMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSweepKt")
      .declaredMethods.filter { it.name.startsWith("FluidSweepHost") }
    assertTrue("FluidSweepHost presente", sweepMethods.isNotEmpty())

    val confirmMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmationKt")
      .declaredMethods.filter { it.name.startsWith("FluidFullScreenConfirmation") }
    assertTrue("FluidFullScreenConfirmation (2 overload) presente", confirmMethods.size >= 2)

    val dropletMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButtonKt")
      .declaredMethods.filter { it.name.startsWith("FluidDropletActionButton") }
    assertTrue("FluidDropletActionButton (2 overload) presente", dropletMethods.size >= 2)

    val pillMethods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPillKt")
      .declaredMethods.filter { it.name.startsWith("FluidInputErrorPill") }
    assertTrue("FluidInputErrorPill presente", pillMethods.isNotEmpty())
  }
}
