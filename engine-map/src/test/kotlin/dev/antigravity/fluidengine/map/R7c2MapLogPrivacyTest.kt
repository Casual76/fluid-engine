package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

/**
 * R7-C2 (difetto 1 del revisore Muse) · Le coordinate del posto non vanno nei log di sistema.
 *
 * Una cartolina scriveva `cartolina ${request.camera.center}: …`, e il `toString` di `FluidGeoPoint` stampa latitudine e
 * longitudine in chiaro: dove la persona stava guardando la mappa. I log escono con un bug report e con `adb logcat`. Per
 * capire una cartolina bastano l'esito e il motivo (scelta di Alessio, risposta «a» del revisore: toglierle del tutto).
 *
 * Il motore vero (MapLibre) non gira al PC: qui la strada della cartolina con un motore finto che non la fa, la fa vuota o
 * lancia con le coordinate nel suo messaggio. I due punti dentro il motore vero li guarda `R7c2LogPrivacySourceTest`
 * (engine-foundation). Il registro si legge come `adb logcat`: la frase e la traccia. Usa solo le API di prima: sulla base
 * cade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R7c2MapLogPrivacyTest {
  private val place = FluidGeoPoint(43.76956, 11.25581)
  private val request = FluidMapSnapshotRequest(FluidMapCamera(place, 14.0), 160, 90, 1f, FluidMapStyles.Explore, false)
  private val secrets = listOf("43.76956", "11.25581", "43.769", "11.255", "latitude", "longitude")

  private class StubEngine(private val make: (FluidMapSnapshotRequest) -> ImageBitmap?) : FluidMapEngine {
    override val glassSamplesMap: Boolean get() = false

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) = Unit

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? = make(request)
  }

  @Before fun clean() {
    ShadowLog.clear()
    FluidMapSnapshots.clearMemory()
  }

  @After fun tidy() = FluidMapSnapshots.clearMemory()

  private fun logcat(): String = ShadowLog.getLogsForTag(FluidMapLog).joinToString("\n") { item ->
    item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "")
  }

  private fun assertNoPlace(text: String) {
    for (secret in secrets) assertFalse("«$secret» è nel registro:\n$text", text.contains(secret))
  }

  private fun fetch(engine: FluidMapEngine): FluidMapSnapshotFetch = runBlocking { FluidMapSnapshots.fetch(engine, request, null) }

  @Test
  fun `una cartolina che non arriva non scrive il posto`() {
    val result = fetch(StubEngine { null })
    assertTrue(result is FluidMapSnapshotFetch.Missing)
    val text = logcat()
    assertTrue("il registro dice cosa è successo:\n$text", text.contains("cartolina"))
    assertNoPlace(text)
  }

  @Test
  fun `una cartolina senza tessere non scrive il posto`() {
    val empty = StubEngine { r ->
      val bitmap = Bitmap.createBitmap(r.widthPx, r.heightPx, Bitmap.Config.ARGB_8888)
      // Il fondo dello stile e nient'altro: la fotografia di MapLibre quando le tessere non arrivano.
      bitmap.eraseColor((if (r.dark) r.style.darkSwatch else r.style.swatch).toArgb())
      bitmap.asImageBitmap()
    }
    val result = fetch(empty)
    assertTrue(result is FluidMapSnapshotFetch.Missing)
    val text = logcat()
    assertTrue("il registro dice cosa è successo:\n$text", text.contains("cartolina"))
    assertNoPlace(text)
  }

  @Test
  fun `un motore che lancia con il posto nel messaggio non lo lascia nel registro`() {
    val result = fetch(StubEngine { throw IllegalStateException("la camera ${it.camera.center} è rifiutata dal motore") })
    assertTrue(result is FluidMapSnapshotFetch.Broken)
    val text = logcat()
    assertTrue("il registro dice cosa è successo:\n$text", text.contains("cartolina"))
    assertTrue("il tipo dell'errore resta, è codice:\n$text", text.contains("IllegalStateException"))
    assertNoPlace(text)
  }
}
