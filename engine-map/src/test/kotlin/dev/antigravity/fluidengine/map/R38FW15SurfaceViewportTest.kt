package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · FW-15 punto 4 + FW-17 · Una [FluidMapEngine.Surface] composta **da sola** (senza [FluidMap] e senza
 * scritture a mano di `sizePx`/`density`/`reducedMotion`) popola da se' lo stato, espone `sizePx`, `density` e
 * `renderCount` pubblici in lettura, fornisce `projector() != null`, gestisce drag/zoom/pressione lunga su
 * [FluidSketchMapEngine] e rispetta `reducedMotion`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38FW15SurfaceViewportTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val duomo = FluidGeoPoint(43.77310, 11.25600)
  private val surfaceTag = "r38-bare-surface"

  /** In Robolectric il pass di disegno della decorView non gira automaticamente con il solo `waitForIdle()`. */
  private fun renderFrame() {
    compose.runOnUiThread {
      val root = compose.activity.window.decorView
      val w = root.width.coerceAtLeast(1)
      val h = root.height.coerceAtLeast(1)
      val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      root.draw(AndroidCanvas(bitmap))
      bitmap.recycle()
    }
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  @Test
  fun bareSurfaceWritesViewportDensityAndEnablesGesturesWithoutManualWiring() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 14.0))
    val longClicks = mutableListOf<FluidGeoPoint>()
    val observedRenders = mutableListOf<Long>()
    compose.setContent {
      FluidTheme(EngineSettings()) {
        LaunchedEffect(state) {
          snapshotFlow { state.renderCount }.collect { observedRenders += it }
        }
        // Nessun Box.onSizeChanged, nessun FluidMap: SOLO engine.Surface!
        engine.Surface(
          state = state,
          style = FluidMapStyles.Explore,
          dark = false,
          modifier = Modifier.fillMaxSize().testTag(surfaceTag),
          rasterLayers = emptyList(),
          onLoadFailed = null,
          onMapLongClick = { longClicks += it },
        )
      }
    }
    compose.waitForIdle()
    renderFrame()

    val expectedDensity = compose.activity.resources.displayMetrics.density
    assertNotEquals("sizePx deve essere valorizzato dalla Surface", IntSize.Zero, state.sizePx)
    assertTrue("widthPx > 0", state.sizePx.width > 0)
    assertTrue("heightPx > 0", state.sizePx.height > 0)
    assertEquals("density deve corrispondere allo schermo", expectedDensity, state.density, 1e-3f)
    assertNotNull("projector() non deve essere null su una Surface da sola", state.projector())
    val initialRenders = state.renderCount
    assertTrue("renderCount deve salire al primo disegno: $initialRenders", initialRenders >= 1L)

    // Trascinamento sul disegno senza scritture manuali.
    val beforeDrag = state.camera.center
    compose.onNodeWithTag(surfaceTag).performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(-15f, 10f)); advanceEventTime(32) }
      advanceEventTime(120)
      up()
    }
    compose.waitForIdle()
    renderFrame()
    assertNotEquals("il drag sulla Surface sola deve muovere la camera", beforeDrag, state.camera.center)
    assertTrue(
      "renderCount deve crescere dopo il ridisegno della camera: $initialRenders -> ${state.renderCount}",
      state.renderCount > initialRenders,
    )
    assertTrue("snapshotFlow su renderCount deve osservare i ridisegni: $observedRenders", observedRenders.last() == state.renderCount)

    // Pizzico (zoom) sulla Surface sola.
    val beforeZoom = state.camera.zoom
    compose.onNodeWithTag(surfaceTag).performTouchInput {
      pinch(center - Offset(100f, 0f), center - Offset(200f, 0f), center + Offset(100f, 0f), center + Offset(200f, 0f), 300)
    }
    compose.waitForIdle()
    assertTrue("il pinch sulla Surface sola deve aumentare lo zoom: $beforeZoom -> ${state.camera.zoom}", state.camera.zoom > beforeZoom + 0.5)

    // Pressione lunga sulla Surface sola.
    compose.onNodeWithTag(surfaceTag).performTouchInput { longClick(center) }
    compose.waitForIdle()
    assertEquals("la pressione lunga deve arrivare con il punto geografico", 1, longClicks.size)
  }

  @Test
  fun bareSurfaceRespectsReducedMotionPolicy() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          engine.Surface(
            state = state,
            style = FluidMapStyles.Explore,
            dark = false,
            modifier = Modifier.fillMaxSize().testTag(surfaceTag),
          )
        }
      }
    }
    compose.waitForIdle()
    assertTrue("la Surface deve propagare reducedMotion allo stato", state.reducedMotion)

    // Con reducedMotion = true, animateTo salta subito senza frame clock.
    val milan = FluidMapCamera(FluidGeoPoint(45.4642, 9.1900), 13.0)
    runBlocking { state.animateTo(milan, durationMillis = 450) }
    assertEquals(milan.center.latitude, state.camera.center.latitude, 1e-6)
    assertEquals(milan.center.longitude, state.camera.center.longitude, 1e-6)
  }

  @Test
  fun replacingStateOnMeasuredSurfaceStillPopulatesViewport() {
    val engine = FluidSketchMapEngine()
    val first = FluidMapState(FluidMapCamera(duomo, 12.0))
    val second = FluidMapState(FluidMapCamera(duomo, 14.0))
    var active by mutableStateOf(first)
    compose.setContent {
      FluidTheme(EngineSettings()) {
        engine.Surface(active, FluidMapStyles.Explore, false, Modifier.fillMaxSize())
      }
    }
    compose.waitForIdle()
    assertNotEquals(IntSize.Zero, first.sizePx)

    active = second
    compose.waitForIdle()
    assertEquals("il nuovo stato riceve subito la misura gia' nota", first.sizePx, second.sizePx)
    assertEquals(first.density, second.density, 1e-6f)
    assertNotNull(second.projector())
  }
}
