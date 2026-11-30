@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidLiveAmbientLayers
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidLiveBackgroundState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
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
 * F7.38b (C8b) · L'orologio dello sfondo vivo segna i fotogrammi che chiede, perché il rilevatore del moto della finestra
 * non li conti come moto (`GlassAmbientFrames`, la prova della politica è `C8bAmbientPageTest` in `engine-ui`): un segno
 * per ogni fotogramma in cui lo sfondo avanza, quello che si vede e quello del vetro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class C8bAmbientMarkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidLiveBackgroundState

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
  }

  @Test fun ogniPassoDelloSfondoESegnato() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        // Il tema, in Robolectric, legge l'animazione di sistema come spenta: lo sfondo starebbe fermo.
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy.Default) {
          state = rememberFluidLiveBackgroundState()
          FluidLiveAmbientLayers(FluidLiveBackground.Aurora, rememberGlassBackdrop(), FluidHeroTone.Primary, 1f, state = state)
        }
      }
    }
    repeat(10) { frame() }
    val ambient = FluidGlassResources.get(compose.activity).renderState(compose.activity.window).ambient
    val marks0 = ambient.marks
    val visible0 = state.framesDrawn
    val glass0 = state.glassFramesDrawn
    repeat(125) { frame() }
    val marks = ambient.marks - marks0
    val visible = (state.framesDrawn - visible0).toInt()
    val glass = (state.glassFramesDrawn - glass0).toInt()
    println("C8b · in 2 s: $visible passi visibili, $glass del vetro, $marks fotogrammi segnati")
    assertTrue("lo sfondo si muove ($visible passi)", visible >= 40)
    // Coi fotogrammi da 16 ms della prova il passo del vetro ha sempre un fotogramma suo.
    assertEquals("un segno per ogni fotogramma dello sfondo", visible + glass, marks)
  }
}
