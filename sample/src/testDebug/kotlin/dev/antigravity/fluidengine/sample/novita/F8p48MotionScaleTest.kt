package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.48 · La richiesta M-55 di Pampa Mail: con «Durata animazione» a 0,5 `FluidTheme` dà al contenuto la scala 0,5, non
 * più 1. La scala del sistema arriva come `MotionDurationScale` nel contesto della composizione, come sul telefono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p48MotionScaleTest {

  private object HalfScale : MotionDurationScale {
    override val scaleFactor: Float = 0.5f
  }

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>(HalfScale)

  private fun policyUnder(theme: @androidx.compose.runtime.Composable (@androidx.compose.runtime.Composable () -> Unit) -> Unit): FluidMotionPolicy {
    var seen: FluidMotionPolicy? = null
    compose.setContent { theme { seen = LocalFluidMotionPolicy.current } }
    compose.waitForIdle()
    return checkNotNull(seen)
  }

  @Test
  fun `M-55 - FluidTheme segue la scala 0,5 del sistema`() {
    val policy = policyUnder { content -> FluidTheme(settings = remember { EngineSettings() }, content = content) }
    assertEquals("la scala intera", 0.5f, policy.durationScale, 0f)
    assertEquals("il movimento non è ridotto", false, policy.reducedMotion)
    // Le durate degli AnimationSpec dell'engine non la prendono due volte: Compose ci mette già la sua.
    assertEquals("la scala per le durate di Compose", 1f, policy.specScale, 0f)
  }

  @Test
  fun `M-55 - l'app può spegnerlo e la scala resta 1`() {
    val policy = policyUnder { content ->
      FluidTheme(settings = remember { EngineSettings() }, followSystemAnimationScale = false, content = content)
    }
    assertEquals(FluidMotionPolicy.Default, policy)
  }

  @Test
  fun `M-55 - una policy dell'app attorno al tema vince`() {
    val custom = FluidMotionPolicy(durationScale = 2f)
    val policy = policyUnder { content ->
      FluidMotionPolicyProvider(custom) { FluidTheme(settings = remember { EngineSettings() }, content = content) }
    }
    assertEquals(custom, policy)
  }

  @Test
  fun `M-55 - il provider dell'app non moltiplica piu' la scala due volte`() {
    val policy = policyUnder { content -> FluidMotionPolicyProvider(content = content) }
    assertEquals(0.5f, policy.durationScale, 0f)
    assertEquals(1f, policy.specScale, 0f)
  }

  @Test
  fun `M-55 - Riduci movimento dell'app vale anche a scala 0,5`() {
    val policy = policyUnder { content ->
      FluidTheme(settings = remember { EngineSettings(reducedMotion = true) }, content = content)
    }
    assertEquals(true, policy.reducedMotion)
    assertEquals(0f, policy.specScale, 0f)
  }
}
