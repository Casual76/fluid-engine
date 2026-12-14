@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSweepController
import dev.antigravity.fluidengine.ui.fluid.FluidSweepDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSweepHost
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidSweepPhase
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSweepController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Prove UI Compose/Robolectric per R38 · Pacchetto 18 · FY-60 (Decisione D2):
 *  - [FluidSweepHost] ha `enablePageLean = false` di serie (nessuna traslazione né scala);
 *  - quando l'app attiva esplicitamente `enablePageLean = true`, la pagina si sposta soltanto
 *    (fino a [FluidSweepDefaults.MaxLeanShiftDp]) e non viene MAI scalata (`scaleX == 1f, scaleY == 1f`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h740dp-xhdpi")
class R38FY60SweepLeanUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advanceFrames(count: Int = 4) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  @Test
  fun `FluidSweepHost di serie tiene enablePageLean spento senza traslazione ne scala`() {
    compose.mainClock.autoAdvance = false
    lateinit var controller: FluidSweepController

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(1f)) {
          controller = rememberFluidSweepController()
          // Chiamata con i soli parametri di serie: enablePageLean deve essere false.
          FluidSweepHost(controller = controller) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Box(
                Modifier
                  .size(160.dp)
                  .background(Color(0xFF2563EB))
                  .testTag("sweep_page_child"),
              )
            }
          }
        }
      }
    }
    advanceFrames()
    val restBounds = compose.onNodeWithTag("sweep_page_child").fetchSemanticsNode().boundsInRoot

    compose.runOnIdle {
      controller.snapForTesting(
        phase = FluidSweepPhase.Holding,
        progress = 0f,
        origin = FluidSweepOrigin.Bottom,
        anticipation = 1f,
      )
    }
    advanceFrames()
    val activeBounds = compose.onNodeWithTag("sweep_page_child").fetchSemanticsNode().boundsInRoot

    assertEquals("di serie nessuna scala in larghezza", restBounds.width, activeBounds.width, 0.1f)
    assertEquals("di serie nessuna scala in altezza", restBounds.height, activeBounds.height, 0.1f)
    assertEquals("di serie nessuna traslazione X", restBounds.left, activeBounds.left, 0.1f)
    assertEquals("di serie nessuna traslazione Y", restBounds.top, activeBounds.top, 0.1f)
  }

  @Test
  fun `FluidSweepHost con enablePageLean acceso applica solo spostamento e zero scala`() {
    compose.mainClock.autoAdvance = false
    lateinit var controller: FluidSweepController

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(1f)) {
          controller = rememberFluidSweepController()
          FluidSweepHost(controller = controller, enablePageLean = true) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Box(
                Modifier
                  .size(160.dp)
                  .background(Color(0xFF10B981))
                  .testTag("sweep_lean_child"),
              )
            }
          }
        }
      }
    }
    advanceFrames()
    val restBounds = compose.onNodeWithTag("sweep_lean_child").fetchSemanticsNode().boundsInRoot

    compose.runOnIdle {
      controller.snapForTesting(
        phase = FluidSweepPhase.Holding,
        progress = 0f,
        origin = FluidSweepOrigin.Bottom,
        anticipation = 1f,
      )
    }
    advanceFrames()
    val bottomBounds = compose.onNodeWithTag("sweep_lean_child").fetchSemanticsNode().boundsInRoot

    assertEquals("da acceso nessuna scala X su antenato vetro", restBounds.width, bottomBounds.width, 0.1f)
    assertEquals("da acceso nessuna scala Y su antenato vetro", restBounds.height, bottomBounds.height, 0.1f)
    assertTrue(
      "da acceso con origine Bottom deve spostare verso il basso (${bottomBounds.top} > ${restBounds.top})",
      bottomBounds.top > restBounds.top + 1f,
    )

    compose.runOnIdle {
      controller.snapForTesting(
        phase = FluidSweepPhase.Holding,
        progress = 0f,
        origin = FluidSweepOrigin.Top,
        anticipation = 1f,
      )
    }
    advanceFrames()
    val topBounds = compose.onNodeWithTag("sweep_lean_child").fetchSemanticsNode().boundsInRoot

    assertEquals("da acceso (Top) nessuna scala X", restBounds.width, topBounds.width, 0.1f)
    assertEquals("da acceso (Top) nessuna scala Y", restBounds.height, topBounds.height, 0.1f)
    assertTrue(
      "da acceso con origine Top deve spostare verso l'alto (${topBounds.top} < ${restBounds.top})",
      topBounds.top < restBounds.top - 1f,
    )

    // Anche durante Sweeping non applica mai scala.
    for (p in listOf(0.05f, 0.25f, 0.55f, 0.85f)) {
      compose.runOnIdle {
        controller.snapForTesting(
          phase = FluidSweepPhase.Sweeping,
          progress = p,
          origin = FluidSweepOrigin.DefaultBottomButton,
          anticipation = 0f,
        )
      }
      advanceFrames(2)
      val sweepBounds = compose.onNodeWithTag("sweep_lean_child").fetchSemanticsNode().boundsInRoot
      assertEquals("durante Sweeping p=$p nessuna scala X", restBounds.width, sweepBounds.width, 0.1f)
      assertEquals("durante Sweeping p=$p nessuna scala Y", restBounds.height, sweepBounds.height, 0.1f)
    }
  }
}
