package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidConnectionCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidConnectionCapsuleDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidConnectionCapsuleTags
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · MG-12 (MyCloud Gallery) · Il bersaglio del tocco di [FluidConnectionCapsule] è almeno 48 dp (era 44 dp),
 * come MG-04 su `FluidFastScroller`, senza rompere la firma pubblica.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R38MG12CapsuleTargetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long = 600) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  @Test fun `TouchTarget di FluidConnectionCapsuleDefaults e' 48 dp`() {
    assertEquals(48.dp, FluidConnectionCapsuleDefaults.TouchTarget)
  }

  @Test fun `la capsula offline in composizione ha un bersaglio di almeno 48 dp`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidConnectionCapsule(
              online = false,
              status = SyncStatus(pending = 2),
              modifier = Modifier.align(Alignment.BottomCenter),
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance()

    val density = compose.activity.resources.displayMetrics.density
    val bounds = compose.onNodeWithTag(FluidConnectionCapsuleTags.Capsule, useUnmergedTree = false)
      .fetchSemanticsNode().boundsInRoot
    val heightDp = bounds.height / density
    val widthDp = bounds.width / density
    assertTrue("altezza bersaglio >= 48 dp (misurata $heightDp dp)", heightDp >= 48f - 0.5f)
    assertTrue("larghezza bersaglio >= 48 dp (misurata $widthDp dp)", widthDp >= 48f - 0.5f)
  }
}
