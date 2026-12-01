package dev.antigravity.fluidengine.map

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

/**
 * R6-C4c · La cartolina con MapLibre vero, sul dispositivo (`:engine-map:connectedDebugAndroidTest`, o l'APK di prova con
 * `am instrument -w dev.antigravity.fluidengine.map.test/androidx.test.runner.AndroidJUnitRunner`). Senza rete.
 *
 * Sul Tab S9 (R13) le cartoline uscivano vuote: lo stile scaricato va a MapLibre come testo, il testo si carica **dentro**
 * il costruttore di `MapSnapshotter`, e le aggiunte del posto del segnaposto (R10-A) arrivavano a MapLibre prima che la
 * fotografia esistesse: `IllegalStateException: invalid native peer`. Qui lo stile «scaricato» e' l'ultima copia nella
 * cache dell'app di un indirizzo che non esiste (`.invalid`): il motore la usa come sul tablet, senza rete.
 *
 * Che cosa si guarda: la fotografia arriva, senza eccezioni e con la mappa (il riquadro blu dello stile); e la fotografia
 * buona e' quella **col posto del segnaposto**, non il ripiego senza ([FluidMapLibreEngine.reserveWorks] resta vero).
 * Lo stile ha poi un'icona rossa **sul punto** della cartolina e una uguale **lontano**, nello stesso strato (lo sprite
 * sta negli asset della prova, `asset://r6-c4c/sprite`): se l'icona lontana si vede, quella sul punto non deve vedersi,
 * perche' il posto del segnaposto la toglie come toglie le scritte di Mappe. Sull'emulatore Android 15 x86_64
 * (SwiftShader) le icone dello sprite non arrivano nella fotografia nemmeno senza il posto (provato il 30/11, sprite in
 * `file://` e in `asset://`): li' il controllo dei pixel si salta e lo dice il registro (`R6-C4c`). Le fotografie restano
 * nella cache della prova (i `.png` in `cache/r6-c4c`, con `run-as`).
 *
 * E una fotografia fermata a meta' da un altro filo (il tempo massimo delle cartoline scade sul `DefaultExecutor`) non deve
 * far cadere l'app: `MapSnapshotter.cancel()` vuole il thread principale (emulatore, 1/12, dopo la correzione).
 */
@RunWith(AndroidJUnit4::class)
class R6c4cPostcardDeviceTest {
  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
  private val density = context.resources.displayMetrics.density

  /** Piazza della Signoria, la prima cartolina della scena «La cartolina». */
  private val center = FluidGeoPoint(43.76956, 11.25581)

  @Before
  fun reserveOn() {
    // Ogni prova parte col posto del segnaposto acceso, come un processo nuovo.
    FluidMapLibreEngine.reserveWorks = true
  }

  @Test
  fun conLoStileScaricatoLaCartolinaSiFaColPostoDelSegnaposto(): Unit = runBlocking {
    val uri = "https://fluid-engine-prova.invalid/r6-c4c/stile-${System.nanoTime()}.json"
    val stored = File(File(context.cacheDir, "fluid-map-styles"), sha1(uri) + ".json")
    stored.parentFile!!.mkdirs()
    stored.writeText(style(Sprite))
    checkPostcard(snapshot(uri), "stile scaricato (dato a MapLibre come testo)", "in-linea")
  }

  @Test
  fun conLoStilePerIndirizzoLaCartolinaSiFaColPostoDelSegnaposto(): Unit = runBlocking {
    val file = File(context.cacheDir, "r6-c4c/stile-${System.nanoTime()}.json")
    file.parentFile!!.mkdirs()
    file.writeText(style(Sprite))
    checkPostcard(snapshot("file://" + file.absolutePath), "stile per indirizzo (MapLibre lo legge da se')", "per-indirizzo")
  }

  @Test
  fun unaFotografiaFermataDaUnAltroFiloNonFaCadereLApp(): Unit = runBlocking {
    val uri = "https://fluid-engine-prova.invalid/r6-c4c/fermata-${System.nanoTime()}.json"
    val stored = File(File(context.cacheDir, "fluid-map-styles"), sha1(uri) + ".json")
    stored.parentFile!!.mkdirs()
    stored.writeText(style(Sprite))
    val engine = FluidMapLibreEngine(context)
    val request = request(uri)
    // Come FluidMapSnapshots: il tempo massimo intorno alla fotografia, fuori dal thread principale. Tempi diversi, perche'
    // qualcuno scada mentre MapLibre disegna. Prima della correzione il processo cadeva qui.
    var stopped = 0
    for (millis in listOf(30L, 60L, 120L, 250L, 500L, 1_000L)) {
      if (withContext(Dispatchers.Default) { withTimeoutOrNull(millis) { engine.snapshot(request) } } == null) stopped++
    }
    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    delay(1_000)
    Log.i("R6-C4c", "fotografie fermate dal tempo massimo: $stopped su 6")
    assertTrue("nessuna fotografia fermata: la prova non prova niente", stopped > 0)
    // L'app c'e' ancora, e la fotografia dopo si fa.
    assertNotNull("dopo le fotografie fermate il motore non fa piu' fotografie", withTimeout(30_000) { engine.snapshot(request) })
  }

  private fun request(uri: String): FluidMapSnapshotRequest {
    val style = FluidMapStyle(
      id = "r6-c4c-${uri.hashCode()}", label = "prova R6-C4c", uri = uri, swatch = Background, darkSwatch = Background,
    )
    return FluidMapSnapshotRequest(
      FluidMapCamera(center, Zoom), (WidthDp * density).roundToInt(), (HeightDp * density).roundToInt(), density, style,
      dark = false,
    )
  }

  private suspend fun snapshot(uri: String): Bitmap {
    val request = request(uri)
    // Come la cartolina: il motore vero, e niente deve uscire come eccezione (sul Tab S9 usciva «invalid native peer").
    val image = withTimeout(30_000) { FluidMapLibreEngine(context).snapshot(request) }
    assertNotNull("il motore non ha dato la fotografia", image)
    val bitmap = image!!.asAndroidBitmap()
    return if (Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
      bitmap.copy(Bitmap.Config.ARGB_8888, false)
    } else {
      bitmap
    }
  }

  private fun checkPostcard(bitmap: Bitmap, what: String, name: String) {
    File(context.cacheDir, "r6-c4c/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    val centerX = bitmap.width / 2
    val centerY = bitmap.height / 2
    val offset = (ControlOffsetDp * density).roundToInt()
    val box = (IconDp * density).roundToInt()
    val onPoint = redPixels(bitmap, centerX, centerY, box)
    val away = redPixels(bitmap, centerX + offset, centerY, box)
    val blue = countPixels(bitmap, 0, 0, bitmap.width, bitmap.height) { r, g, b -> b > 160 && r < 90 && g < 120 }
    val reserve = FluidMapLibreEngine.reserveWorks
    Log.i("R6-C4c", "$what: ${bitmap.width}x${bitmap.height}, rosso sul punto $onPoint, rosso lontano $away, blu $blue, posto $reserve")
    assertTrue("$what: la fotografia non ha la mappa (nessun pixel della sorgente)", blue > 0)
    assertTrue("$what: la cartolina e' il ripiego senza il posto del segnaposto", reserve)
    val iconArea = box * box
    if (away > iconArea / 4) {
      assertEquals("$what: l'icona sul punto si vede: la fotografia e' senza il posto del segnaposto", 0, onPoint)
    } else {
      Log.w("R6-C4c", "$what: le icone dello sprite non si vedono ($away pixel): il controllo dei pixel non si fa")
    }
  }

  private fun redPixels(bitmap: Bitmap, cx: Int, cy: Int, box: Int): Int =
    countPixels(bitmap, cx - box, cy - box, cx + box, cy + box) { r, g, b -> r > 200 && g < 70 && b < 70 }

  private inline fun countPixels(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int, test: (Int, Int, Int) -> Boolean): Int {
    var count = 0
    for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height)) {
      for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) {
        val c = bitmap.getPixel(x, y)
        if (test(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))) count++
      }
    }
    return count
  }

  /**
   * Lo stile della prova: il fondo, un riquadro blu a ovest del punto, l'icona rossa sul punto e una uguale a est, lontana
   * dal segnaposto. Le icone non si sovrappongono a niente (`icon-allow-overlap` falso), come le scritte della mappa.
   */
  private fun style(sprite: String): String {
    val lat = center.latitude
    val lon = center.longitude
    fun f(v: Double) = String.format(Locale.ROOT, "%.6f", v)
    val away = lon + ControlOffsetDp * DegreesPerDp
    return """
      {
        "version": 8,
        "name": "R6-C4c",
        "sprite": "$sprite",
        "sources": {
          "terra": {"type": "geojson", "data": {"type": "Feature", "properties": {}, "geometry": {"type": "Polygon",
            "coordinates": [[[${f(lon - 0.02)}, ${f(lat - 0.02)}], [${f(lon - 0.002)}, ${f(lat - 0.02)}],
              [${f(lon - 0.002)}, ${f(lat + 0.02)}], [${f(lon - 0.02)}, ${f(lat + 0.02)}], [${f(lon - 0.02)}, ${f(lat - 0.02)}]]]}}},
          "punti": {"type": "geojson", "data": {"type": "FeatureCollection", "features": [
            {"type": "Feature", "properties": {}, "geometry": {"type": "Point", "coordinates": [${f(lon)}, ${f(lat)}]}},
            {"type": "Feature", "properties": {}, "geometry": {"type": "Point", "coordinates": [${f(away)}, ${f(lat)}]}}
          ]}}
        },
        "layers": [
          {"id": "fondo", "type": "background", "paint": {"background-color": "#E9E4DA"}},
          {"id": "terra", "type": "fill", "source": "terra", "paint": {"fill-color": "#3050D0"}},
          {"id": "icone", "type": "symbol", "source": "punti",
            "layout": {"icon-image": "rosso", "icon-allow-overlap": false, "icon-ignore-placement": false}}
        ]
      }
    """.trimIndent()
  }

  private fun sha1(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

  private companion object {
    const val WidthDp = 320
    const val HeightDp = 180
    const val Zoom = 14.0

    /** Il lato dell'icona rossa, in dp. */
    const val IconDp = 20

    /** Quanto sta a est l'icona lontana: ben fuori dal posto del segnaposto (38 × 41 dp sopra il punto). */
    const val ControlOffsetDp = 90

    /** I gradi di longitudine di un dp allo zoom [Zoom]: il mondo e' 512 × 2^zoom dp. */
    val DegreesPerDp = 360.0 / (512.0 * Math.pow(2.0, Zoom))

    val Background = Color(0xFFE9E4DA)

    /** Lo sprite della prova negli asset (`src/androidTest/assets/r6-c4c`): un quadrato rosso pieno, a 1× e a 2×. */
    const val Sprite = "asset://r6-c4c/sprite"
  }
}
