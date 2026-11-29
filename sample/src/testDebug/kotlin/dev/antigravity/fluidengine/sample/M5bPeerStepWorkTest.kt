package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assume.assumeTrue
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
 * M5b · Il **lavoro di disegno** del passo laterale fra schede della galleria (da «I buchi delle app» sopra Chrome a
 * Fisica e a Impostazioni), fotogramma per fotogramma, al PC.
 *
 * Sul Tab S9 (M5, `tablet.md`, punto 3) il passo verso Fisica fa 18 fotogrammi in 400 ms (RenderThread+GPU fino a 68 ms),
 * verso Impostazioni 25–32. Al PC la GPU non c'è: si misura quanto costa **rasterizzare** la finestra di ogni fotogramma
 * (la `PixelCopy` di Robolectric disegna le display list della finestra con Skia sulla CPU, ritagli e strati compresi),
 * che cresce con quanto si disegna. Nel passo ci sono due pagine intere: quella che arriva, opaca e sopra, e quella che
 * esce, sotto, che sfuma. Della pagina che esce si vede solo la striscia che l'altra non copre ancora (dal 13% della
 * larghezza a zero).
 *
 * Nessuna soglia: il prima e il dopo dalla stessa prova. A densità 1× (400 × 860 px): la rasterizzazione di Robolectric,
 * con le sfocature del vetro sulla CPU, costa secondi per fotogramma (a 2× una `PixelCopy` della pagina dei buchi ne costa
 * 12). Gira solo con `M5B_DIR` (una misura di minuti, non una prova del lotto), e lì scrive `passo/<caso>.csv` e `.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-mdpi")
class M5bPeerStepWorkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5B_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "passo") }
  private lateinit var nav: GalleryNav

  @Before fun start() = FluidGlassDiagnostics.resetForTesting()
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  /** La finestra rasterizzata (display list aggiornate e disegnate), in nanosecondi. */
  private fun rasterNanos(bitmap: Bitmap): Long {
    val view = compose.activity.window.decorView
    var result = -1
    val t0 = System.nanoTime()
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    val nanos = System.nanoTime() - t0
    assertEquals(PixelCopy.SUCCESS, result)
    return nanos
  }

  private fun shown(text: String) =
    compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  private fun measure(case: String, route: String) {
    assumeTrue("la misura del passo gira solo con M5B_DIR", out != null)
    nav = GalleryNav(listOf(GalleryEntry.Tab(RouteChrome), GalleryEntry.Page(GalleryPage.Gaps)))
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Gallery(settings = EngineSettings(), onSettingsChange = {}, nav = nav, tools = GalleryTools())
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    advance(600)
    val view = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    // La finestra a riposo, sulla pagina di partenza: il metro.
    rasterNanos(bitmap)
    val restGaps = (0 until 3).map { rasterNanos(bitmap) }.sorted()[1]

    val rows = StringBuilder("fotogramma,ms_rasterizzazione,catture\n")
    val step = ArrayList<Long>()
    // Due passi: il primo visita la scheda per la prima volta (non misurato), il secondo la trova viva.
    repeat(2) { round ->
      if (round > 0) {
        compose.runOnUiThread { nav.selectTab(RouteChrome) }
        advance(500)
        compose.runOnUiThread { nav.open(GalleryPage.Gaps) }
        advance(800)
        assertTrue("$case: si è di nuovo nei buchi delle app", shown("I buchi delle app"))
        rasterNanos(bitmap)
      }
      compose.runOnUiThread { nav.selectTab(route) }
      for (i in 0 until 24) {
        val captures = FluidGlassDiagnostics.totalCaptures
        frame()
        // La prima visita e i fotogrammi dopo il dodicesimo (la pagina che esce è sparita a 150 ms) solo avanzano.
        if (round == 0 || i >= 12) continue
        val nanos = rasterNanos(bitmap)
        rows.append(i).append(',').append("%.3f".format(nanos / 1e6)).append(',')
          .append(FluidGlassDiagnostics.totalCaptures - captures).append('\n')
        step += nanos
      }
      advance(600)
    }
    rasterNanos(bitmap)
    val restArrived = (0 until 3).map { rasterNanos(bitmap) }.sorted()[1]
    val line = "$case: rasterizzazione a riposo sui buchi %.0f ms, sulla scheda d'arrivo %.0f ms; nel passo (seconda visita) "
      .format(restGaps / 1e6, restArrived / 1e6) +
      "fotogrammi 0–11: " + step.joinToString(" ") { "%.0f".format(it / 1e6) } + "; somma %.0f ms".format(step.sum() / 1e6)
    println("M5bPeerStepWork $line")
    out?.let { dir ->
      dir.mkdirs()
      File(dir, "$case.csv").writeText(rows.toString())
      File(dir, "$case.txt").writeText(line + "\n")
    }
    bitmap.recycle()
  }

  @Test fun `passo laterale verso Fisica, lavoro di disegno`() = measure("verso-fisica", RoutePlayground)

  @Test fun `passo laterale verso Impostazioni, lavoro di disegno`() = measure("verso-impostazioni", RouteSettings)
}
