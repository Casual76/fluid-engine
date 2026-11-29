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
import androidx.compose.runtime.mutableStateOf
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
 * R5 C9 (trovato da C3, `FluidMapPostcard.kt:154`) · La cartolina segue il tema anche quando la sua immagine e' gia' in
 * memoria.
 *
 * Con `produceState` il contenitore dell'immagine non si azzera al cambio della richiesta, e il lavoro usciva senza
 * scrivere quando la cartolina nuova era gia' in cache: in chiaro, poi in scuro, poi di nuovo in chiaro restava la mappa
 * scura (quella chiara era in memoria). Lo stesso tornando su un luogo gia' visto.
 *
 * Il motore finto fa una cartolina rossa in chiaro e blu in scuro; la prova legge il colore della cartolina nei pixel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidMapPostcardThemeC9Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class TwoColourEngine : FluidMapEngine {
    var made = 0
    override val glassSamplesMap: Boolean get() = false

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) = Unit

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap {
      made++
      val bitmap = Bitmap.createBitmap(request.widthPx.coerceAtLeast(1), request.heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(if (request.dark) Blue.toArgb() else Red.toArgb())
      return bitmap.asImageBitmap()
    }
  }

  private val engine = TwoColourEngine()
  private val theme = mutableStateOf(ThemeMode.LIGHT)
  /** Un punto che nessun'altra prova usa: le cartoline in memoria e su disco sono solo di questa. */
  private val place = FluidGeoPoint(45.43713, 12.33265)

  @Before fun start() {
    FluidMapSnapshots.clearMemory()
    File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "fluid-map").deleteRecursively()
  }

  @After fun stop() = FluidMapSnapshots.clearMemory()

  private fun settle(ms: Long = 600) {
    var t = 0L
    while (t < ms) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      t += 16
    }
    compose.waitForIdle()
  }

  /** Il colore della cartolina lontano dal segnaposto (al centro) e dai crediti (in basso a sinistra). */
  private fun postcardColour(): Color {
    // La finestra con PixelCopy (`captureToImage` non gira sotto Robolectric), letta nel riquadro della cartolina.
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
  private fun isBlue(c: Color) = c.blue > 0.8f && c.red < 0.2f

  /** Aspetta, a tempo vero, che la cartolina mostri il colore atteso (il motore e il disco lavorano fuori dal filo). */
  private fun awaitColour(what: String, timeoutMs: Long = 10_000, test: (Color) -> Boolean): Color {
    val deadline = System.currentTimeMillis() + timeoutMs
    var last = Color.Unspecified
    while (System.currentTimeMillis() < deadline) {
      settle(200)
      last = postcardColour()
      if (test(last)) return last
      Thread.sleep(20)
    }
    return last.also { assertTrue("$what: la cartolina e' ${it.toArgb().toUInt().toString(16)}", test(it)) }
  }

  @Test
  fun `chiaro, scuro e di nuovo chiaro, torna la cartolina chiara`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme.value)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            FluidMapPostcard(place, Modifier.size(320.dp, 180.dp), title = "Rialto", engine = remember { engine })
          }
        }
      }
    }
    awaitColour("in chiaro la cartolina chiara", test = ::isRed)
    assertEquals("una cartolina fatta", 1, engine.made)

    compose.runOnUiThread { theme.value = ThemeMode.DARK }
    awaitColour("in scuro la cartolina scura", test = ::isBlue)
    assertEquals("la cartolina scura si fa", 2, engine.made)

    // Di nuovo in chiaro: la cartolina chiara e' in memoria. Prima della correzione restava quella scura.
    compose.runOnUiThread { theme.value = ThemeMode.LIGHT }
    awaitColour("di nuovo in chiaro torna la cartolina chiara (dalla memoria)", timeoutMs = 3_000, test = ::isRed)
    assertEquals("dalla memoria, senza rifarla", 2, engine.made)

    // E il giro opposto: di nuovo in scuro, anche quella dalla memoria.
    compose.runOnUiThread { theme.value = ThemeMode.DARK }
    awaitColour("di nuovo in scuro torna la cartolina scura (dalla memoria)", timeoutMs = 3_000, test = ::isBlue)
    assertEquals(2, engine.made)
  }

  private companion object {
    val Red = Color(0xFFE5251B)
    val Blue = Color(0xFF1B3FE5)
  }
}
