package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * R38 · FW-15 punto 5 · [FluidMapUserDot] e [FluidMapCompass] sono pubblici e componibili sopra una
 * [FluidMapEngine.Surface] da sola; i crediti di [FluidMap] restano sempre visibili (obbligo di licenza).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38FW15DotCompassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val duomo = FluidGeoPoint(43.77310, 11.25600)

  @Test
  fun publicUserDotAndCompassComposeOverBareSurface() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 14.0, bearing = 0.0))
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            engine.Surface(state, FluidMapStyles.Explore, false, Modifier.fillMaxSize())
            FluidMapUserDot(state = state, modifier = Modifier.matchParentSize())
            FluidMapCompass(
              state = state,
              modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
              backdrop = backdrop,
            )
          }
        }
      }
    }
    compose.waitForIdle()

    // Senza posizione e con nord in alto: nessuno dei due e' presente.
    assertEquals(0, compose.onAllNodesWithTag(FluidMapTags.UserDot).fetchSemanticsNodes().size)
    assertEquals(0, compose.onAllNodesWithTag(FluidMapTags.Compass).fetchSemanticsNodes().size)

    // Imposta posizione con accuratezza e direzione -> il puntino compare.
    compose.runOnIdle {
      state.userLocation = FluidMapUserLocation(duomo, accuracyMeters = 35f, headingDegrees = 90f)
    }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidMapTags.UserDot).assertIsDisplayed()
    val dotDesc = compose.onNodeWithTag(FluidMapTags.UserDot).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.ContentDescription)?.first()
    assertEquals("La tua posizione", dotDesc)

    // Ruota la mappa -> la bussola compare, mostra i gradi e toccata riporta il nord a 0.
    compose.runOnIdle { state.moveTo(state.camera.copy(bearing = 60.0)) }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidMapTags.Compass).assertIsDisplayed()
    val compassDesc = compose.onNodeWithTag(FluidMapTags.Compass).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.ContentDescription)?.first()
    assertEquals("Bussola, 60 gradi. Tocca per tornare al nord", compassDesc)

    compose.onNodeWithTag(FluidMapTags.Compass).performClick()
    compose.waitForIdle()
    assertEquals(0.0, abs(state.camera.bearing) % 360.0, 1e-6)
    assertEquals(0, compose.onAllNodesWithTag(FluidMapTags.Compass).fetchSemanticsNodes().size)
  }

  @Test
  fun fluidMapCreditsRemainAlwaysVisibleEvenWithControlsNone() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 14.0))
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides engine) {
          FluidMap(state = state, modifier = Modifier.fillMaxSize(), controls = FluidMapControls.None)
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidMapTags.Attribution).assertIsDisplayed()
  }
}
