package dev.antigravity.fluidengine.ui.fluidphysics

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/** R40 · E-280 · La superficie dice allo stato con che vetro lo disegna, e il programma a coppie si compila solo per quello nuovo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class R40E2PairSurfaceTest {
  @Before
  fun acceptEveryProgram() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After
  fun reset() {
    FluidGlassDiagnostics.warmUpEnabled = true
    FluidGlassDiagnostics.resetForTesting()
  }

  /** Compone una superficie con tre gocce separate, poi la guida verso le stesse gocce fuse. */
  private fun compose(model: FluidGlassModel, tier: FluidPhysicsTier?): FluidPhysicsState {
    ShadowChoreographer.setPaused(true)
    val drops = listOf(80f, 160f, 240f).map { FluidForm.circle(Offset(it, 100f), 28f) }
    val apart = FluidForm.Group(drops, 22f)
    val state = FluidPhysicsState(apart)
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      CompositionLocalProvider(LocalFluidGlassModel provides model) {
        Box(Modifier.size(320.dp, 200.dp).fluidPhysicsSurface(state, rememberGlassBackdrop(), GlassTint(Color.White, Color.White, Color.White), tier = tier))
      }
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
    state.driveExternally(apart, FluidForm.Group(drops, 22f, restFused = true)) { 0.5f }
    return state
  }

  private fun asked() = "GlassBodyPairs8ShaderString" in FluidGlassDiagnostics.shaderVerdicts

  @Test
  fun classicGlassNeverCompilesTheProgramWithPairs() {
    assertEquals(false, compose(FluidGlassModel.Classic, null).drawnLiquid)
    assertEquals(false, asked())
  }

  @Test
  fun aLowerTierNeverCompilesTheProgramWithPairs() {
    for (tier in listOf(FluidPhysicsTier.Balanced, FluidPhysicsTier.Lite)) {
      assertEquals("$tier", false, compose(FluidGlassModel.Liquid, tier).drawnLiquid)
      assertEquals("$tier", false, asked())
    }
  }

  @Test
  fun theNewMaterialDoes() {
    assertEquals(true, compose(FluidGlassModel.Liquid, null).drawnLiquid)
    assertEquals(true, asked())
  }
}
