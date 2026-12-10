package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.UiSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

/**
 * R37 · FW-15 punti 2, 3 e 7 (e il segnale `isAttached` del punto 1), per chi usa [FluidMapEngine.Surface] da solo come il
 * radar di FluidWeather:
 *
 * - **2 · la rotazione spegnibile** ([FluidMapState.rotateGesturesEnabled]): i settaggi di MapLibre la spengono al
 *   collegamento e a ogni cambio, e il disegno dell'engine non ruota piu' con due dita;
 * - **3 · il motivo tipato** ([FluidMapLoadFailure]): lo stile che non arriva e' [FluidMapLoadFailureKind.Style], una
 *   tessera della mappa [FluidMapLoadFailureKind.Tile], una tessera di uno strato dell'app
 *   [FluidMapLoadFailureKind.RasterLayer]; la richiamata di R36 col testo sente solo lo stile, come prima;
 * - **7 · la pressione lunga** (`onMapLongClick`): arriva col punto giusto e non fa anche un tocco; senza richiamata la
 *   mappa fa come prima.
 *
 * MapLibre non si disegna in Robolectric: i settaggi sono quelli veri di MapLibre (`UiSettings`, costruiti senza mappa),
 * i gesti e i fallimenti passano dal disegno dell'engine ([FluidSketchMapEngine]), che usa la stessa porta dei motivi
 * delle tessere di MapLibre ([FluidMapTileFailureGate]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R37MapFw15Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val duomo = FluidGeoPoint(43.77310, 11.25600)
  private val tag = "r37-map"

  private fun radar(id: String, frame: Int = 0) =
    FluidMapRasterLayer(id, listOf("https://radar.example.org/frames/$frame/{z}/{x}/{y}.png"), maxZoom = 12)

  /** La sola superficie, come il radar di FluidWeather: la misura la scrive chi la usa. */
  @Composable
  private fun BareSurface(
    engine: FluidMapEngine,
    state: FluidMapState,
    rasterLayers: List<FluidMapRasterLayer> = emptyList(),
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)? = null,
    onMapLongClick: ((FluidGeoPoint) -> Unit)? = null,
  ) {
    val density = LocalDensity.current.density
    Box(
      Modifier
        .fillMaxSize()
        .onSizeChanged {
          state.density = density
          state.sizePx = it
        }
        .testTag(tag),
    ) {
      engine.Surface(state, FluidMapStyles.Explore, false, Modifier.fillMaxSize(), rasterLayers, onLoadFailed, onMapLongClick)
    }
  }

  private fun show(content: @Composable () -> Unit) {
    compose.setContent { FluidTheme(EngineSettings()) { content() } }
    compose.waitForIdle()
  }

  // --- 1 · isAttached ---------------------------------------------------------------------------------------------

  @Test
  fun `isAttached dice se un motore ha collegato la mappa vera`() {
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    val driver = object : FluidMapCameraDriver {
      override fun jump(camera: FluidMapCamera) = Unit
      override suspend fun fly(camera: FluidMapCamera, durationMillis: Int) = Unit
    }
    val other = object : FluidMapCameraDriver {
      override fun jump(camera: FluidMapCamera) = Unit
      override suspend fun fly(camera: FluidMapCamera, durationMillis: Int) = Unit
    }
    assertFalse(state.isAttached)
    state.attach(driver)
    assertTrue(state.isAttached)
    state.detach(other) // un altro conducente non stacca quello collegato
    assertTrue(state.isAttached)
    state.detach(driver)
    assertFalse(state.isAttached)
  }

  // --- 2 · la rotazione -------------------------------------------------------------------------------------------

  private fun mapLibreUiSettings(): UiSettings {
    val types = arrayOf(
      Class.forName("org.maplibre.android.maps.Projection"),
      Class.forName("org.maplibre.android.maps.FocalPointChangeListener"),
      Float::class.javaPrimitiveType,
      Class.forName("org.maplibre.android.maps.MapView"),
    )
    val constructor = UiSettings::class.java.getDeclaredConstructor(*types)
    constructor.isAccessible = true
    return constructor.newInstance(null, null, 1f, null)
  }

  @Test
  fun `i settaggi di MapLibre hanno la rotazione spenta e seguono il cambio`() {
    val ui = mapLibreUiSettings()
    assertTrue("MapLibre di serie ruota", ui.isRotateGesturesEnabled)
    val binder = MapLibreUiSettingsBinder()
    binder.rotateGesturesEnabled = false // prima che la mappa ci sia
    binder.bind(ui)
    assertFalse(ui.isRotateGesturesEnabled)
    assertFalse("l'inclinazione resta spenta", ui.isTiltGesturesEnabled)
    assertFalse(ui.isCompassEnabled)
    assertFalse(ui.isLogoEnabled)
    assertFalse(ui.isAttributionEnabled)
    binder.rotateGesturesEnabled = true
    assertTrue("il cambio arriva alla mappa collegata", ui.isRotateGesturesEnabled)
    binder.rotateGesturesEnabled = false
    assertFalse(ui.isRotateGesturesEnabled)
    // Di serie ruota, come prima.
    val plain = mapLibreUiSettings()
    MapLibreUiSettingsBinder().bind(plain)
    assertTrue(plain.isRotateGesturesEnabled)
  }

  @Test
  fun `la rotazione spenta resta dopo la ricreazione dell'attivita'`() {
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    assertTrue("di serie ruota", state.rotateGesturesEnabled)
    state.rotateGesturesEnabled = false
    val scope = object : SaverScope {
      override fun canBeSaved(value: Any): Boolean = true
    }
    val saved = with(FluidMapState.Saver) { scope.save(state) }!!
    val restored = FluidMapState.Saver.restore(saved)!!
    assertFalse(restored.rotateGesturesEnabled)
    // Un salvataggio di prima (senza il valore) torna con la rotazione accesa.
    @Suppress("UNCHECKED_CAST") val old = (saved as List<Any>).take(5)
    assertTrue(FluidMapState.Saver.restore(old)!!.rotateGesturesEnabled)
  }

  /** Due dita che ruotano di [degrees] gradi attorno al centro, alla stessa distanza (niente zoom). */
  private fun twoFingerRotate(degrees: Float) {
    compose.onNodeWithTag(FluidMapTags.Map).performTouchInput {
      val c = center
      val r = 220f
      fun at(sign: Float, angle: Double) = c + Offset((sign * r * cos(angle)).toFloat(), (sign * r * sin(angle)).toFloat())
      down(0, at(-1f, 0.0))
      down(1, at(1f, 0.0))
      val steps = 12
      for (i in 1..steps) {
        val a = Math.toRadians((degrees * i / steps).toDouble())
        updatePointerTo(0, at(-1f, a))
        updatePointerTo(1, at(1f, a))
        move()
      }
      up(0)
      up(1)
    }
    compose.waitForIdle()
  }

  @Test
  fun `con la rotazione spenta due dita non girano la mappa, e il cambio vale subito`() {
    val state = FluidMapState(FluidMapCamera(duomo, 12.0))
    show {
      CompositionLocalProvider(LocalFluidMapEngine provides FluidSketchMapEngine()) {
        FluidMap(state, Modifier.fillMaxSize())
      }
    }
    twoFingerRotate(40f)
    assertNotEquals("di serie le due dita girano la mappa", 0.0, state.camera.bearing, 1.0)
    compose.runOnIdle {
      state.rotateGesturesEnabled = false
      state.moveTo(state.camera.copy(bearing = 0.0))
    }
    twoFingerRotate(40f)
    assertEquals("spenta, la mappa resta col nord in alto", 0.0, state.camera.bearing, 1e-6)
    compose.runOnIdle { state.rotateGesturesEnabled = true }
    twoFingerRotate(40f)
    assertNotEquals("riaccesa, gira di nuovo", 0.0, state.camera.bearing, 1.0)
  }

  // --- 7 · la pressione lunga -------------------------------------------------------------------------------------

  @Test
  fun `la pressione lunga arriva col punto sotto il dito e non fa anche un tocco`() {
    val state = FluidMapState(FluidMapCamera(duomo, 14.0))
    val long = mutableListOf<FluidGeoPoint>()
    val taps = mutableListOf<FluidGeoPoint>()
    state.onTap = { taps += it }
    show { BareSurface(FluidSketchMapEngine(), state, onMapLongClick = { long += it }) }
    compose.onNodeWithTag(tag).performTouchInput { longClick(center) }
    compose.waitForIdle()
    assertEquals(1, long.size)
    assertEquals(duomo.latitude, long[0].latitude, 1e-5)
    assertEquals(duomo.longitude, long[0].longitude, 1e-5)
    assertTrue("niente tocco dopo la pressione lunga: $taps", taps.isEmpty())
    // Un punto fuori dal centro: quello sotto il dito.
    val offCenter = Offset(120f, 300f)
    val expected = compose.runOnIdle { state.projector()!!.toGeo(offCenter) }
    compose.onNodeWithTag(tag).performTouchInput { longClick(offCenter) }
    compose.waitForIdle()
    assertEquals(2, long.size)
    assertEquals(expected.latitude, long[1].latitude, 1e-5)
    assertEquals(expected.longitude, long[1].longitude, 1e-5)
    // Un tocco breve resta un tocco.
    compose.onNodeWithTag(tag).performTouchInput { click(center) }
    compose.waitForIdle()
    assertEquals(1, taps.size)
    assertEquals(2, long.size)
  }

  @Test
  fun `senza richiamata la pressione lunga fa come prima, un tocco`() {
    val state = FluidMapState(FluidMapCamera(duomo, 14.0))
    val taps = mutableListOf<FluidGeoPoint>()
    state.onTap = { taps += it }
    show { BareSurface(FluidSketchMapEngine(), state) }
    val before = state.camera
    compose.onNodeWithTag(tag).performTouchInput { longClick(center) }
    compose.waitForIdle()
    assertEquals(1, taps.size)
    assertEquals(before, state.camera)
  }

  // --- 3 · il motivo tipato ---------------------------------------------------------------------------------------

  @Test
  fun `stile rotto, tessera della mappa e tessera di uno strato hanno ciascuno il suo motivo`() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val failures = mutableListOf<FluidMapLoadFailure>()
    show { BareSurface(engine, state, rasterLayers = listOf(radar("radar-0")), onLoadFailed = { failures += it }) }
    compose.runOnIdle { assertTrue(engine.failStyleLoad("loading style failed: HTTP 503")) }
    compose.runOnIdle { assertTrue(engine.failTileLoad("radar-0")) }
    compose.runOnIdle { assertTrue(engine.failTileLoad()) }
    assertEquals(
      listOf(FluidMapLoadFailureKind.Style, FluidMapLoadFailureKind.RasterLayer, FluidMapLoadFailureKind.Tile),
      failures.map { it.kind },
    )
    assertEquals("loading style failed: HTTP 503", failures[0].message)
    assertNull(failures[0].rasterLayerId)
    assertEquals("radar-0", failures[1].rasterLayerId)
    assertNull(failures[2].rasterLayerId)
    // Le tessere che MapLibre ritenta non ripetono l'avviso: una volta per sorgente e per stile.
    compose.runOnIdle {
      assertFalse(engine.failTileLoad("radar-0"))
      assertFalse(engine.failTileLoad())
      assertFalse(engine.failStyleLoad("di nuovo"))
    }
    assertEquals(3, failures.size)
    // Uno strato che non c'e' (un fotogramma gia' tolto) non e' un fallimento da dire.
    compose.runOnIdle { assertFalse(engine.failTileLoad("radar-9")) }
    assertEquals(3, failures.size)
  }

  @Test
  fun `la richiamata di R36 col testo sente solo lo stile, mai una tessera`() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val reasons = mutableListOf<String>()
    show {
      engine.Surface(state, FluidMapStyles.Explore, false, Modifier.fillMaxSize(), listOf(radar("radar-0")), { reasons += it })
    }
    compose.runOnIdle {
      assertFalse("nessuna richiamata tipata: la tessera non si dice", engine.failTileLoad("radar-0"))
      assertFalse(engine.failTileLoad())
      assertTrue(engine.failStyleLoad("stile rotto"))
    }
    assertEquals(listOf("stile rotto"), reasons)
  }

  @Test
  fun `il motivo tipato dello stile non porta indirizzi completi ne' chiavi`() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val failures = mutableListOf<FluidMapLoadFailure>()
    show { BareSurface(engine, state, onLoadFailed = { failures += it }) }
    val secret = "Zx9aQ7mP2kL5vB8nR3tY6wE1uI4oS0dF"
    compose.runOnIdle {
      engine.failStyleLoad("loading style failed: https://tiles.example.org/styles/liberty.json?key=$secret")
    }
    val message = failures.single().message
    assertFalse(message, message.contains(secret))
    assertFalse(message, message.contains("liberty.json"))
    assertTrue(message, message.contains("tiles.example.org"))
  }

  @Test
  fun `la porta delle tessere distingue la mappa dagli strati e si riarma col nuovo stile o con le tessere nuove`() {
    val gate = FluidMapTileFailureGate()
    val layers = listOf(radar("radar-0", frame = 1))
    assertEquals(FluidMapLoadFailureKind.Tile, gate.failed("openmaptiles", layers)?.kind)
    assertNull(gate.failed("openmaptiles", layers))
    val raster = gate.failed(FluidMapRasterPrefix + "radar-0", layers)
    assertEquals(FluidMapLoadFailureKind.RasterLayer, raster?.kind)
    assertEquals("radar-0", raster?.rasterLayerId)
    assertNull(gate.failed(FluidMapRasterPrefix + "radar-0", layers))
    // Lo stesso strato con le tessere di un altro fotogramma: e' una sorgente nuova.
    assertEquals(FluidMapLoadFailureKind.RasterLayer, gate.failed(FluidMapRasterPrefix + "radar-0", listOf(radar("radar-0", frame = 2)))?.kind)
    // Uno strato che l'app ha gia' tolto: niente.
    assertNull(gate.failed(FluidMapRasterPrefix + "radar-7", layers))
    gate.styleRequested()
    assertEquals(FluidMapLoadFailureKind.Tile, gate.failed("openmaptiles", layers)?.kind)
  }

  // --- compatibilita' -----------------------------------------------------------------------------------------------

  /** Un motore scritto per R36: conosce solo la superficie col testo, e dice uno stile che non arriva. */
  private class R36Engine : FluidMapEngine {
    override val glassSamplesMap: Boolean get() = true

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) = Unit

    @Composable
    override fun Surface(
      state: FluidMapState,
      style: FluidMapStyle,
      dark: Boolean,
      modifier: Modifier,
      rasterLayers: List<FluidMapRasterLayer>,
      onStyleLoadFailed: ((String) -> Unit)?,
    ) {
      LaunchedEffect(Unit) { onStyleLoadFailed?.invoke("stile del motore R36") }
    }

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? = null
  }

  @Test
  fun `un motore di R36 riceve la superficie nuova e il suo errore di stile arriva tipato`() {
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val failures = mutableListOf<FluidMapLoadFailure>()
    show { BareSurface(R36Engine(), state, onLoadFailed = { failures += it }, onMapLongClick = {}) }
    assertEquals(listOf(FluidMapLoadFailure(FluidMapLoadFailureKind.Style, "stile del motore R36")), failures)
  }
}
