package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R40 · E-282 · [fluidRestFusedAvailable] risponde come il motore: vero solo dove tre gocce hanno i loro ponti. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R40E2RestFusedAvailableTest {
  @Before
  fun clean() = FluidGlassDiagnostics.resetForTesting()

  @After
  fun reset() = FluidGlassDiagnostics.resetForTesting()

  /** Se il motore unisce davvero tre gocce ferme: il programma a coppie, e vetro a metà del varco. */
  private fun bridged(): Boolean {
    val drops = List(3) { FluidForm.circle(Offset(60f + it * 70f, 80f), 30f) }
    val plan = PhysicsRenderPlan().also { buildRestPlan(it, FluidForm.Group(drops, 22f, restFused = true)) }
    val field = physicsFieldPlan(plan, 1f, GlassFieldPlan())
    return field.paired && GlassFieldGeometry.distance(field, 95f, 80f) < -1f
  }

  @Test
  fun everyProgramAcceptedTheBridgesAreThere() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    assertTrue(fluidRestFusedAvailable())
    assertTrue(bridged())
  }

  @Test
  fun refusingOnlyTheProgramWithPairsIsEnough() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true, refusing = setOf("GlassBodyPairs8ShaderString"))
    assertFalse(fluidRestFusedAvailable())
    assertFalse(bridged())
    // Il vetro nuovo c'è lo stesso: mancano solo i ponti, ed è il caso che l'app non vede da sola.
    assertTrue(physicsLiquidShadersHealthy())
  }

  @Test
  fun withoutTheNewMaterialThereAreNoBridges() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true, refusing = setOf("GlassBody8ShaderString"))
    assertFalse(fluidRestFusedAvailable())
  }

  @Test
  @Config(sdk = [32])
  fun belowAndroid13NothingIsCompiled() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    assertFalse(fluidRestFusedAvailable())
    assertEquals(emptySet<String>(), FluidGlassDiagnostics.shaderVerdicts.keys)
  }
}
