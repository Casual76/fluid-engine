package dev.antigravity.fluidengine.ui.fluidphysics

import android.graphics.Region
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il bersaglio con e senza unione sui due materiali. La maschera di controllo esiste solo nel test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FluidGlassTouchShapeTest {
  private val touch = FluidGlassTouchShape()
  private val plan = PhysicsRenderPlan()

  private fun pair(gap: Float, neck: Float, joined: Boolean = false) {
    val shapes = listOf(
      FluidForm.Slab(Rect(20f, 20f, 120f, 120f), FluidCornerRadii.all(50f)),
      FluidForm.Slab(Rect(120f + gap, 20f, 220f + gap, 120f), FluidCornerRadii.all(50f)),
    )
    buildPlanePlan(plan, PhysicsPlaneShape(shapes, nominalBlend = 32f, neck = neck,
      unions = if (joined) intArrayOf(0, 0) else null))
  }

  private fun pixels(shape: Shape): Region {
    val outline = shape.createOutline(Size(288f, 140f), LayoutDirection.Ltr, Density(1f)) as Outline.Generic
    return Region().apply { setPath(outline.path.asAndroidPath(), Region(0, 0, 288, 140)) }
  }

  @Test fun activeMaterialDeterminesTheBridge() {
    pair(12f, -1f)
    val separated = plan.clipShape
    assertSame(separated, touch.resolve(plan, liquid = true, maskInShader = true))
    val classic = touch.resolve(plan, liquid = false, maskInShader = true)
    assertTrue(pixels(classic).contains(126, 70))
    assertSame(separated, touch.resolve(plan, liquid = false, maskInShader = false))
    assertFalse(pixels(separated).contains(126, 70))
    pair(12f, -1f, joined = true)
    val joined = touch.resolve(plan, liquid = true, maskInShader = true)
    assertTrue(pixels(joined).contains(126, 70))
    assertFalse(pixels(joined).contains(126, 8))
    assertFalse(pixels(plan.clipShape).contains(126, 70))
  }

  /** R40 · E2: con tre gocce fuse il tocco segue la sagoma che lo shader disegna, ponti compresi, in ogni ordine. */
  @Test fun threeFusedDropsAreTouchedWhereTheGlassIs() {
    val drops = listOf(
      FluidForm.circle(androidx.compose.ui.geometry.Offset(60f, 60f), 34f),
      FluidForm.circle(androidx.compose.ui.geometry.Offset(150f, 56f), 28f),
      FluidForm.circle(androidx.compose.ui.geometry.Offset(222f, 90f), 24f),
    )
    // Il compilatore di Robolectric rifiuta i programmi a otto pezzi («program is too large») e la geometria tornerebbe
    // alla fusione di prima: qui si prova la legge, non il compilatore.
    GlassFieldHealth.installForTesting(agsl = false, compile = {}, onRefused = { _, _ -> })
    val field = GlassFieldPlan()
    val sample = GlassFieldSample()
    var bridged = 0
    for (order in listOf(drops, drops.reversed(), listOf(drops[1], drops[0], drops[2]))) {
      buildRestPlan(plan, FluidForm.Group(order, 26f, restFused = true))
      physicsFieldPlan(plan, 1f, field)
      assertTrue(field.paired)
      val region = pixels(touch.resolve(plan, liquid = true, maskInShader = true))
      val bare = pixels(plan.clipShape)
      for (x in 10..270) for (y in 5..135) {
        GlassFieldGeometry.field(field, x + .5f, y + .5f, sample)
        // La rasterizzazione della Region arrotonda il contorno alla griglia dei pixel.
        if (abs(sample.distance) > 1.5f) assertEquals("$x,$y a ${sample.distance}", sample.distance < 0f, region.contains(x, y))
        if (sample.distance < -1.5f && !bare.contains(x, y)) bridged++
      }
    }
    assertTrue("nessun pixel di ponte: la prova non guarda niente", bridged > 300)
    GlassFieldHealth.resetForTesting()
  }

  @Test fun restReusesTheOutlineAndAChangedFieldInvalidatesIt() {
    pair(12f, 1f)
    val first = touch.resolve(plan, liquid = true, maskInShader = true)
    repeat(200) { assertSame(first, touch.resolve(plan, liquid = true, maskInShader = true)) }
    pair(12f, -1f)
    val separate = touch.resolve(plan, liquid = true, maskInShader = true)
    assertNotSame(first, separate)
    assertSame(plan.clipShape, separate)
    assertFalse(pixels(separate).contains(126, 70))
  }

  @Test fun bothSidesFollowTheFieldDuringJoiningAndSeparation() {
    val field = GlassFieldPlan()
    val sample = GlassFieldSample()
    for (gap in listOf(4f, 12f, 24f, 36f)) {
      for (neck in listOf(-1f, -.4f, .25f, .6f, 1f, .3f, -.5f, -1f)) {
        pair(gap, neck)
        physicsFieldPlan(plan, 1f, field)
        val region = pixels(touch.resolve(plan, liquid = true, maskInShader = true))
        for (x in 110..(130 + gap.toInt())) for (y in 5..135) {
          GlassFieldGeometry.field(field.count, field.rects, field.radii, field.blend, field.smooth, x + .5f, y + .5f, sample)
          // La rasterizzazione della Region arrotonda il contorno alla griglia dei pixel.
          if (abs(sample.distance) > 1f && (sample.distance < 0f) != region.contains(x, y)) {
            fail("Varco $gap, fase $neck, punto ($x,$y), distanza ${sample.distance}")
          }
        }
      }
    }
  }
}
