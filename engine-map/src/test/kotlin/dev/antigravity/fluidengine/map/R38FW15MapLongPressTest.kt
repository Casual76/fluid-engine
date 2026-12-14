package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · FW-15 · `onLoadFailed` (motivo tipato) e `onMapLongClick` esposti direttamente su [FluidMap] e inoltrati
 * alla superficie, con ponte `@Deprecated(HIDDEN)` per compatibilita' binaria 100% delle firme precedenti.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38FW15MapLongPressTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val duomo = FluidGeoPoint(43.77310, 11.25600)

  @Test
  fun fluidMapForwardsTypedLoadFailureAndLongClickWithoutTriggeringTap() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 14.0))
    val failures = mutableListOf<FluidMapLoadFailure>()
    val longClicks = mutableListOf<FluidGeoPoint>()
    val taps = mutableListOf<FluidGeoPoint>()
    val radar = FluidMapRasterLayer("radar-0", listOf("https://radar.example.org/{z}/{x}/{y}.png"))

    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides engine) {
          FluidMap(
            state = state,
            modifier = Modifier.fillMaxSize(),
            onMapClick = { taps += it },
            rasterLayers = listOf(radar),
            onLoadFailed = { failures += it },
            onMapLongClick = { longClicks += it },
          ) { _, _ ->
            Box(Modifier.size(8.dp))
          }
        }
      }
    }
    compose.waitForIdle()

    // 1. Pressione lunga su FluidMap -> arriva il punto, nessun tocco.
    compose.onNodeWithTag(FluidMapTags.Map).performTouchInput { longClick(center) }
    compose.waitForIdle()
    assertEquals(1, longClicks.size)
    assertEquals(duomo.latitude, longClicks[0].latitude, 1e-5)
    assertEquals(duomo.longitude, longClicks[0].longitude, 1e-5)
    assertTrue("la pressione lunga non deve generare onMapClick: $taps", taps.isEmpty())

    // 2. Tocco breve -> arriva onMapClick, non onMapLongClick.
    compose.onNodeWithTag(FluidMapTags.Map).performTouchInput { click(center) }
    compose.waitForIdle()
    assertEquals(1, taps.size)
    assertEquals(1, longClicks.size)

    // 3. Motivo tipato su FluidMap: stile, strato raster e tessera mappa.
    compose.runOnIdle {
      assertTrue(engine.failStyleLoad("HTTP 503"))
      assertTrue(engine.failTileLoad("radar-0"))
      assertTrue(engine.failTileLoad())
    }
    assertEquals(
      listOf(FluidMapLoadFailureKind.Style, FluidMapLoadFailureKind.RasterLayer, FluidMapLoadFailureKind.Tile),
      failures.map { it.kind },
    )
    assertEquals("radar-0", failures[1].rasterLayerId)
    assertNull(failures[2].rasterLayerId)
  }

  @Test
  fun legacyFluidMapWithOnlyOnStyleLoadFailedIgnoresTileErrors() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    val styleErrors = mutableListOf<String>()
    val radar = FluidMapRasterLayer("radar-0", listOf("https://radar.example.org/{z}/{x}/{y}.png"))

    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides engine) {
          FluidMap(
            state = state,
            modifier = Modifier.fillMaxSize(),
            rasterLayers = listOf(radar),
            onStyleLoadFailed = { styleErrors += it },
          )
        }
      }
    }
    compose.waitForIdle()

    compose.runOnIdle {
      assertFalse("senza onLoadFailed le tessere non si segnalano", engine.failTileLoad("radar-0"))
      assertTrue(engine.failStyleLoad("timeout"))
    }
    assertEquals(listOf("timeout"), styleErrors)
  }

  @Test
  fun fluidMapWithOnStyleLoadFailedAndOnMapLongClickOnlyIgnoresTileErrorsAndPreservesRawReason() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    val styleErrors = mutableListOf<String>()
    val longClicks = mutableListOf<FluidGeoPoint>()
    val radar = FluidMapRasterLayer("radar-0", listOf("https://radar.example.org/{z}/{x}/{y}.png"))

    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides engine) {
          FluidMap(
            state = state,
            modifier = Modifier.fillMaxSize(),
            rasterLayers = listOf(radar),
            onStyleLoadFailed = { styleErrors += it },
            onMapLongClick = { longClicks += it },
          )
        }
      }
    }
    compose.waitForIdle()

    compose.onNodeWithTag(FluidMapTags.Map).performTouchInput { longClick(center) }
    compose.waitForIdle()
    assertEquals(1, longClicks.size)

    val rawReason = "raw https://secret.example.org/path timeout"
    compose.runOnIdle {
      assertFalse("senza onLoadFailed gli errori tessera non devono armarsi", engine.failTileLoad("radar-0"))
      assertTrue(engine.failStyleLoad(rawReason))
    }
    assertEquals("onStyleLoadFailed deve ricevere il motivo originale intatto", listOf(rawReason), styleErrors)
  }

  @Test
  fun jvmBinaryCompatibilityPreservesR35AndR36FluidMapOverloads() {
    val fluidMapMethods = Class.forName("dev.antigravity.fluidengine.map.FluidMapKt")
      .declaredMethods
      .filter { it.name == "FluidMap" }
    val parameterCounts = fluidMapMethods.map { it.parameterCount }.toSet()
    // Compose aggiunge (Composer, changed, changed1, default) ai parametri della funzione:
    // - R35 (15 parametri Kotlin) -> 15 + 4 = 19 parametri JVM
    // - R36 HIDDEN bridge (17 parametri Kotlin) -> 17 + 4 = 21 parametri JVM
    // - R38 (19 parametri Kotlin) -> 19 + 4 = 23 parametri JVM
    assertTrue("firma JVM R35 (19 params) mancante: $parameterCounts", 19 in parameterCounts)
    assertTrue("ponte JVM HIDDEN R36 (21 params) mancante: $parameterCounts", 21 in parameterCounts)
    assertTrue("firma JVM R38 (23 params) mancante: $parameterCounts", 23 in parameterCounts)
  }
}
