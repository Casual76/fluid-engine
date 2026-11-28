@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidLiveAmbientLayers
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundState
import dev.antigravity.fluidengine.ui.fluid.FluidLiveGlass
import dev.antigravity.fluidengine.ui.fluid.rememberFluidLiveBackgroundState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F7.38 · L'orologio dello sfondo vivo di un fondale: lo sfondo che si vede a 30 Hz, il vetro un passo su tre, mai nello
 * stesso fotogramma di un passo visibile, e mentre la pagina scorre il vetro non rilegge (al più una volta al secondo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class F7p38LiveGlassClockTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidLiveBackgroundState
  private var held by mutableStateOf(false)

  private fun mount() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        state = rememberFluidLiveBackgroundState()
        val source = rememberGlassBackdrop()
        FluidLiveAmbientLayers(FluidLiveBackground.Aurora, source, FluidHeroTone.Primary, 1f, held = { held }, state = state)
      }
    }
    repeat(10) { frame() }
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
  }

  /** I fotogrammi da 16 ms di [frames]: quanti passi visibili, quanti del vetro, quanti insieme. */
  private data class Counts(val visible: Int, val glass: Int, val together: Int)

  private fun count(frames: Int): Counts {
    var visible = 0
    var glass = 0
    var together = 0
    repeat(frames) {
      val v = state.framesDrawn
      val g = state.glassFramesDrawn
      frame()
      val dv = (state.framesDrawn - v).toInt()
      val dg = (state.glassFramesDrawn - g).toInt()
      visible += dv
      glass += dg
      if (dv > 0 && dg > 0) together++
    }
    return Counts(visible, glass, together)
  }

  @Test fun loSfondoATrentaHzIlVetroUnPassoSuTre() {
    mount()
    assertTrue(state.isRunning)
    val c = count(125)
    println("F7.38 in 2 s: ${c.visible} passi visibili, ${c.glass} del vetro, ${c.together} insieme")
    // Coi fotogrammi da 16 ms della prova un passo visibile ogni 2 o 3 fotogrammi.
    assertTrue("lo sfondo che si vede: ${c.visible} passi in 2 s", c.visible in 40..72)
    val expected = c.visible / FluidLiveGlass.Every
    assertTrue("il vetro: ${c.glass} passi in 2 s, attesi circa $expected", c.glass in expected - 2..expected + 2)
    assertEquals("un passo del vetro non sta mai nel fotogramma di un passo visibile", 0, c.together)
    val gap = kotlin.math.abs(state.seconds - state.glassSeconds)
    assertTrue("l'istante del vetro sta a $gap s da quello che si vede (al più un passo del vetro)", gap <= 0.2f)
  }

  @Test fun mentreLaPaginaScorreIlVetroNonRilegge() {
    mount()
    held = true
    val scrolling = count(125)
    println("F7.38 mentre scorre, in 2 s: ${scrolling.visible} passi visibili, ${scrolling.glass} del vetro")
    assertTrue("lo sfondo che si vede continua: ${scrolling.visible}", scrolling.visible >= 40)
    // Al più uno ogni FluidLiveGlass.HeldRefreshMillis.
    assertTrue("il vetro mentre scorre: ${scrolling.glass} passi in 2 s (al più 3)", scrolling.glass <= 3)
    held = false
    val after = count(63)
    assertTrue("finito lo scorrimento il vetro riprende: ${after.glass} passi in 1 s", after.glass >= 5)
  }
}
