package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
 * R6 · C4b · Le cartoline vuote del Tab S9 (`sessioni/unione-r11/tablet/tablet.md`, punto 5): «Piazza della Signoria» e
 * «Giardino di Boboli» mostravano solo il fondo dello stile, il segnaposto e i crediti anche 12 s dopo che la mappa viva
 * aveva caricato le strade. La cartolina chiedeva la sua immagine **una volta sola**: se il motore non la dava (stile o rete
 * che mancano, una fotografia che non risponde) restava vuota fino a una composizione nuova; e se il motore dava una
 * fotografia senza tessere (il solo colore di fondo dello stile, quello che MapLibre disegna quando le tessere non
 * arrivano), la teneva in memoria e su disco, e la cartolina restava vuota anche dopo, a ogni apertura.
 *
 * Al PC MapLibre non gira: il motore finto fa la prima volta quello che sul tablet faceva la fotografia, la seconda una
 * cartolina rossa. La cartolina deve arrivare rossa, e quella vuota non deve restare in memoria né su disco. Un motore che
 * lancia (la libreria nativa che manca) non si riprova.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c4bPostcardRetryTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** La prima fotografia come [first] la decide, poi una cartolina rossa. */
  private class FlakyEngine(private val first: (FluidMapSnapshotRequest) -> ImageBitmap?) : FluidMapEngine {
    var made = 0
    override val glassSamplesMap: Boolean get() = false

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) = Unit

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? {
      made++
      if (made == 1) return first(request)
      return fill(request, Red)
    }
  }

  private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

  @Before fun start() {
    FluidMapSnapshots.clearMemory()
    File(context.cacheDir, "fluid-map").deleteRecursively()
  }

  @After fun stop() = FluidMapSnapshots.clearMemory()

  @Test fun unaCartolinaCheNonArrivaSiRiprova() {
    val engine = FlakyEngine { null }
    mount(engine, FluidGeoPoint(43.76956, 11.25581))
    awaitColour("la cartolina arriva al secondo tentativo", engine) { isRed(it) }
    assertEquals("due fotografie: quella mancata e quella buona", 2, engine.made)
  }

  @Test fun unaCartolinaSenzaTessereNonSiTieneESiRiprova() {
    // Il fondo dello stile e nient'altro: la fotografia di MapLibre quando le tessere non arrivano.
    val engine = FlakyEngine { request -> fill(request, if (request.dark) request.style.darkSwatch else request.style.swatch) }
    val place = FluidGeoPoint(43.76250, 11.24840)
    mount(engine, place)
    awaitColour("la cartolina vuota si rifà, e arriva", engine) { isRed(it) }
    assertEquals(2, engine.made)
    val files = File(context.cacheDir, "fluid-map").listFiles { f -> f.name.endsWith(".img") }.orEmpty()
    assertEquals("su disco solo la cartolina buona", 1, files.size)
  }

  @Test fun unMotoreCheLanciaNonSiRiprova() {
    // Al PC MapLibre non ha la libreria nativa e lancia: una libreria che manca non torna, e i nuovi tentativi darebbero
    // solo lavoro a una scena ferma (il bilancio di «cartolina-visore», F8.26, lo vedeva nella posa).
    val engine = FlakyEngine { throw UnsatisfiedLinkError("niente libreria nativa") }
    mount(engine, FluidGeoPoint(43.77311, 11.25560))
    repeat(40) {
      settle(200)
      Thread.sleep(10)
    }
    assertEquals("una fotografia sola in 8 s", 1, engine.made)
  }

  private fun mount(engine: FluidMapEngine, place: FluidGeoPoint) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            FluidMapPostcard(place, Modifier.size(320.dp, 180.dp), title = "Firenze", engine = remember { engine })
          }
        }
      }
    }
  }

  private fun settle(ms: Long) {
    var t = 0L
    while (t < ms) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idle()
      t += 16
    }
  }

  /** Il colore della cartolina lontano dal segnaposto (al centro) e dai crediti (in basso a sinistra). */
  private fun postcardColour(): Color {
    val window = compose.activity.window
    val full = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    compose.runOnUiThread { PixelCopy.request(window, full, { }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    val box = compose.onNodeWithTag(FluidMapTags.Postcard).fetchSemanticsNode().boundsInWindow
    val x = (box.left + box.width * 0.85f).toInt().coerceIn(0, full.width - 1)
    val y = (box.top + box.height * 0.15f).toInt().coerceIn(0, full.height - 1)
    return Color(full.getPixel(x, y))
  }

  private fun isRed(c: Color) = c.red > 0.8f && c.blue < 0.2f

  /**
   * Aspetta che la cartolina mostri il colore atteso: col tempo della prova (i nuovi tentativi aspettano qualche secondo)
   * e un po' di tempo vero (il disco lavora fuori dal filo). Al più 40 s di orologio della prova.
   */
  private fun awaitColour(what: String, engine: FlakyEngine, test: (Color) -> Boolean) {
    var last = Color.Unspecified
    repeat(200) {
      settle(200)
      Thread.sleep(10)
      last = postcardColour()
      if (test(last)) return
    }
    assertTrue("$what: la cartolina è ${last.toArgb().toUInt().toString(16)} dopo ${engine.made} fotografie", test(last))
  }

  private companion object {
    val Red = Color(0xFFE5251B)

    fun fill(request: FluidMapSnapshotRequest, colour: Color): ImageBitmap {
      val bitmap = Bitmap.createBitmap(request.widthPx.coerceAtLeast(1), request.heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(colour.toArgb())
      return bitmap.asImageBitmap()
    }
  }
}
