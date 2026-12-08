package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R36 · FW-02 · Gli strati raster con [FluidMap] vera sul disegno dell'engine (Robolectric): la lista dell'app arriva al
 * motore nell'ordine giusto, un radar a fotogrammi cambia solo opacita', gli strati a opacita' 0 restano montati, il
 * cambio di tema e di stile li rimette tutti, `onStyleLoadFailed` arriva all'app, i crediti degli strati si vedono e un
 * motore che non conosce gli strati raster (scritto prima di R36) continua a funzionare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R36MapRasterUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val engine = FluidSketchMapEngine()
  private val duomo = FluidGeoPoint(43.77310, 11.25600)

  private var dark by mutableStateOf(false)

  private fun frame(i: Int, visible: Int) = FluidMapRasterLayer(
    id = "radar-$i",
    tiles = listOf("https://radar.example.org/frames/$i/{z}/{x}/{y}.png"),
    maxZoom = 12,
    opacity = if (i == visible) 0.7f else 0f,
    fadeDurationMillis = 200L,
    attribution = "Radar Tiles",
  )

  /** Aspetta un nodo col tag [tag] al piu' [timeoutMs] di tempo vero: i segnaposto si calcolano in sottofondo. */
  private fun awaitTag(tag: String, timeoutMs: Long = 10_000): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      if (compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return true
      settle(48)
      Thread.sleep(20)
    }
    return false
  }

  private fun show(mapEngine: FluidMapEngine = engine, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMapEngine provides mapEngine) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              content()
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    settle()
  }

  private fun settle(ms: Long = 400) {
    var t = 0L
    while (t < ms) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      t += 16
    }
    compose.waitForIdle()
  }

  @Test
  fun `la lista dell'app arriva al motore sotto le scritte e in cima, e un radar cambia solo opacita'`() {
    var visible by mutableStateOf(0)
    val heat = FluidMapRasterLayer("calore", listOf("https://heat.example.org/{z}/{x}/{y}.png"), placement = FluidMapRasterPlacement.Top)
    show {
      FluidMap(
        FluidMapState(FluidMapCamera(duomo, 9.0)),
        Modifier.fillMaxSize(),
        rasterLayers = listOf(heat) + (0 until 4).map { frame(it, visible) },
      )
    }
    val frames = (0 until 4).map { "radar-$it" }
    val first = engine.rasters
    assertEquals(frames + "calore", first.layers.map { it.id })
    assertEquals(listOf(FluidSketchMapEngine.BaseLayer) + frames + FluidSketchMapEngine.LabelsLayer + "calore", first.stack)
    assertEquals(1, first.styleLoads)
    assertEquals(1, first.reapplied)
    assertEquals(5, first.added)
    // Il giro del radar: due opacita' per passo, nessuno strato tolto o rifatto, quelli a 0 sempre montati.
    for (step in 1..12) {
      visible = step % frames.size
      settle(32)
      assertEquals(frames + "calore", engine.rasters.layers.map { it.id })
      assertEquals(0.7f, engine.rasters.layers.first { it.id == "radar-$visible" }.opacity)
    }
    val looped = engine.rasters
    assertEquals(24, looped.updatedInPlace)
    assertEquals(5, looped.added)
    assertEquals(0, looped.recreated)
    assertEquals(0, looped.moved)
    assertEquals(0, looped.removed)
    assertEquals(1, looped.styleLoads)
  }

  @Test
  fun `il cambio di tema e di stile rimette tutti gli strati, senza rifarne le sorgenti per conto suo`() {
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val layers = (0 until 3).map { frame(it, visible = 1) }
    show { FluidMap(state, Modifier.fillMaxSize(), rasterLayers = layers) }
    assertEquals(1, engine.rasters.styleLoads)
    dark = true
    settle()
    assertEquals(2, engine.rasters.styleLoads)
    assertEquals(2, engine.rasters.reapplied)
    state.styleId = FluidMapStyles.Vivid.id
    settle()
    val after = engine.rasters
    assertEquals(3, after.styleLoads)
    assertEquals(3, after.reapplied)
    assertEquals(listOf("radar-0", "radar-1", "radar-2"), after.layers.map { it.id })
    assertEquals(
      listOf(FluidSketchMapEngine.BaseLayer, "radar-0", "radar-1", "radar-2", FluidSketchMapEngine.LabelsLayer),
      after.stack,
    )
    assertEquals(0, after.recreated)
    assertEquals(0, after.updatedInPlace)
  }

  @Test
  fun `togliere uno strato lo toglie, e una lista vuota lascia lo stile pulito`() {
    var layers by mutableStateOf((0 until 3).map { frame(it, visible = 0) })
    show { FluidMap(FluidMapState(FluidMapCamera(duomo, 9.0)), Modifier.fillMaxSize(), rasterLayers = layers) }
    layers = layers.filter { it.id != "radar-1" }
    settle(64)
    assertEquals(listOf("radar-0", "radar-2"), engine.rasters.layers.map { it.id })
    assertEquals(1, engine.rasters.removed)
    layers = emptyList()
    settle(64)
    assertEquals(listOf(FluidSketchMapEngine.BaseLayer, FluidSketchMapEngine.LabelsLayer), engine.rasters.stack)
    assertEquals(3, engine.rasters.removed)
  }

  @Test
  fun `uno stile che non arriva lo sente l'app, col motivo del motore`() {
    val reasons = ArrayList<String>()
    show {
      FluidMap(FluidMapState(FluidMapCamera(duomo, 9.0)), Modifier.fillMaxSize(), onStyleLoadFailed = { reasons += it })
    }
    var heard = false
    compose.runOnIdle { heard = engine.failStyleLoad("HTTP 503") }
    assertTrue(heard)
    assertEquals(listOf("HTTP 503"), reasons)
  }

  @Test
  fun `senza chi ascolta il fallimento dello stile la mappa non cade`() {
    var shown by mutableStateOf(true)
    show { if (shown) FluidMap(FluidMapState(FluidMapCamera(duomo, 9.0)), Modifier.fillMaxSize()) }
    var heard = false
    compose.runOnIdle { heard = engine.failStyleLoad("HTTP 503") }
    // La mappa c'e' e riceve il fallimento, ma nessuno lo ascolta: niente da chiamare, niente che cade.
    assertTrue(heard)
    shown = false
    settle(64)
    compose.runOnIdle { heard = engine.failStyleLoad("HTTP 503") }
    assertFalse("nessuna mappa composta", heard)
  }

  @Test
  fun `i crediti degli strati si aggiungono alla scritta dei crediti, una volta sola`() {
    show {
      FluidMap(
        FluidMapState(FluidMapCamera(duomo, 9.0)),
        Modifier.fillMaxSize(),
        rasterLayers = (0 until 3).map { frame(it, visible = 0) },
      )
    }
    val description = compose.onNodeWithTag(FluidMapTags.Attribution).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
    assertEquals("Crediti della mappa: ${FluidMapStyles.OpenFreeMapAttribution.short} · Radar Tiles", description)
  }

  /**
   * Review R36 (1) · Le chiamate di R35 compilano com'erano: tutti gli argomenti per posizione con `markerContent`
   * quindicesimo, e `markerContent` come lambda finale. Quelle che nominano gli strati raster vanno alla funzione nuova,
   * anche con la lambda finale. Se una di queste righe non compilasse, la prova non partirebbe.
   */
  @Test
  fun `le chiamate di R35 per posizione e con la lambda finale compilano ancora, e gli strati si nominano`() {
    val markers = listOf(FluidMapMarker("duomo", duomo, "Duomo"))
    var which by mutableStateOf(0)
    show {
      val backdrop = rememberGlassBackdrop()
      val state = remember { FluidMapState(FluidMapCamera(duomo, 14.0)) }
      when (which) {
        0 -> FluidMap(
          state, Modifier.fillMaxSize(), markers, null, {}, null, null, null, FluidMapStyles.OpenFreeMap, engine,
          FluidMapControls.All, PaddingValues(0.dp), FluidMapLabels(), backdrop,
          { _, _ -> Box(Modifier.size(12.dp).testTag("contenuto-0")) },
        )
        1 -> FluidMap(state, Modifier.fillMaxSize(), markers) { _, _ -> Box(Modifier.size(12.dp).testTag("contenuto-1")) }
        else -> FluidMap(state, Modifier.fillMaxSize(), markers, rasterLayers = listOf(frame(0, visible = 0))) { _, _ ->
          Box(Modifier.size(12.dp).testTag("contenuto-2"))
        }
      }
    }
    for (i in 0..2) {
      which = i
      settle(64)
      assertTrue("il segnaposto dell'app della chiamata $i", awaitTag("contenuto-$i"))
      assertEquals(if (i == 2) listOf("radar-0") else emptyList<String>(), engine.rasters.layers.map { it.id })
    }
  }

  /**
   * Review R36 (3) · Un [FluidMapState] nuovo sulla stessa mappa (a parita' di stile) tiene lo stile caricato e i suoi
   * strati: gli aggiornamenti dopo il cambio arrivano, senza ricaricare lo stile ne' rifare sorgenti.
   */
  @Test
  fun `uno stato nuovo sulla stessa mappa non perde gli strati e i cambi dopo arrivano`() {
    var state by mutableStateOf(FluidMapState(FluidMapCamera(duomo, 9.0)))
    var visible by mutableStateOf(0)
    show { FluidMap(state, Modifier.fillMaxSize(), rasterLayers = (0 until 3).map { frame(it, visible) }) }
    state = FluidMapState(FluidMapCamera(duomo, 9.0))
    settle(64)
    visible = 2
    settle(64)
    val after = engine.rasters
    assertEquals(listOf("radar-0", "radar-1", "radar-2"), after.layers.map { it.id })
    assertEquals(0.7f, after.layers.first { it.id == "radar-2" }.opacity)
    assertEquals(1, after.styleLoads)
    assertEquals(3, after.added)
    assertEquals(2, after.updatedInPlace)
    assertEquals(0, after.recreated)
  }

  /** Review R36 (3) · Lo stile si confronta intero: lo stesso id con un altro indirizzo e' uno stile nuovo. */
  @Test
  fun `uno stile dell'app con lo stesso id e un altro indirizzo si ricarica e riceve gli strati`() {
    var custom by mutableStateOf(FluidMapStyle(id = "mio", label = "Mio", uri = "https://styles.example.org/a.json"))
    show {
      FluidMap(
        FluidMapState(FluidMapCamera(duomo, 9.0), styleId = "mio"),
        Modifier.fillMaxSize(),
        styles = listOf(custom),
        rasterLayers = listOf(frame(0, visible = 0)),
      )
    }
    assertEquals(1, engine.rasters.styleLoads)
    custom = custom.copy(uri = "https://styles.example.org/b.json")
    settle(64)
    assertEquals(2, engine.rasters.styleLoads)
    assertEquals(2, engine.rasters.reapplied)
    assertEquals(listOf("radar-0"), engine.rasters.layers.map { it.id })
    // Lo stesso stile, uguale campo per campo ma un oggetto nuovo, non ricarica niente.
    custom = custom.copy()
    settle(64)
    assertEquals(2, engine.rasters.styleLoads)
  }

  /** Review R36 (4) · MapLibre ritenta e ripete il fallimento: l'app lo sente una volta per tentativo di caricamento. */
  @Test
  fun `il fallimento ripetuto dello stesso caricamento arriva all'app una volta sola`() {
    val reasons = ArrayList<String>()
    show {
      FluidMap(FluidMapState(FluidMapCamera(duomo, 9.0)), Modifier.fillMaxSize(), onStyleLoadFailed = { reasons += it })
    }
    val told = ArrayList<Boolean>()
    compose.runOnIdle {
      told += engine.failStyleLoad("HTTP 503")
      told += engine.failStyleLoad("HTTP 503")
      told += engine.failStyleLoad("timeout")
    }
    assertEquals(listOf(true, false, false), told)
    assertEquals(listOf("HTTP 503"), reasons)
    // Il tema cambia: un caricamento nuovo, e il suo fallimento si sente.
    dark = true
    settle()
    compose.runOnIdle { told += engine.failStyleLoad("HTTP 404") }
    assertEquals(listOf("HTTP 503", "HTTP 404"), reasons)
  }

  /** Un motore scritto prima di R36: conosce solo la superficie senza strati. */
  private class OldEngine : FluidMapEngine {
    var surfaces = 0
    override val glassSamplesMap: Boolean get() = true

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) {
      surfaces++
      Box(modifier.testTag("motore-vecchio"))
    }

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? = null
  }

  @Test
  fun `un motore che non conosce gli strati raster disegna la sua mappa e li ignora`() {
    val old = OldEngine()
    show(old) {
      FluidMap(
        FluidMapState(FluidMapCamera(duomo, 9.0)),
        Modifier.fillMaxSize(),
        rasterLayers = listOf(frame(0, visible = 0)),
        onStyleLoadFailed = { throw AssertionError("un motore vecchio non lo chiama") },
      )
    }
    compose.onNodeWithTag("motore-vecchio", useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(old.surfaces >= 1)
  }
}
