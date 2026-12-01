package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.icons.Animation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * M5c · Il cambio di scheda con la pillola, fotogramma per fotogramma, nella shell di un'app (la chrome, le pagine vive in
 * [FluidTabPages], ogni pagina una [FluidScreen], la tab bar che prende `activeBackdrop`): l'uso normale dell'API, non la
 * galleria. Tre pagine di tre colori pieni.
 *
 * Alessio sul Tab S9 (R13): «la pagina cambia senza animazione». In Apple Music su iOS 26 (MacStories, 60 Hz, f620–f637)
 * la pagina **si dissolve** in ~90 ms mentre la lente della bolla si sgonfia, fra ~180 e ~270 ms dal primo movimento
 * della barra; fino a M5c la pagina cambiava in un fotogramma. Qui si misura, in ogni fotogramma dal tocco, **quanto** della
 * pagina nuova si vede (0 la pagina di prima, 1 la nuova) nella fascia sopra la barra, e quanto ne mostra il vetro della
 * barra (una fascia del pannello lontana dalla bolla): la pagina deve dissolversi in più fotogrammi, e il vetro deve
 * mostrare la pagina com'è sullo schermo. Il vetro della barra, sotto Robolectric, la mostra com'era un fotogramma prima
 * (16 ms qui, 8 a 120 Hz): durante la dissolvenza si confronta col fotogramma prima, mai con un'altra pagina.
 *
 * La seconda prova misura il tempo di composizione e del giro della vista per fotogramma, dal tocco fino a dopo la fine
 * della bolla, nella galleria vera (Materiale ↔ Impostazioni), per vedere se gli ultimi fotogrammi della bolla costano.
 *
 * Con `M5C_DIR` scrive le fasce in basso di ogni fotogramma, i CSV e i tempi.
 */
@OptIn(InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5cTabSwitchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5C_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private var selected by mutableStateOf("rossa")

  private val pages = listOf(
    Triple("rossa", "Rossa", Color(0xFFE53935)),
    Triple("blu", "Blu", Color(0xFF1E5BD8)),
    Triple("verde", "Verde", Color(0xFF2E9E44)),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    Composer.setTracer(null)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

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

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun scene() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          val chrome = rememberFluidChromeController()
          val fallback = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          val top = remember { FluidScrollToTopBus() }
          val backdrop = chrome.activeBackdrop.value ?: fallback
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = top) {
              Box(Modifier.fillMaxSize().fluidChromePages().nestedScroll(scroll)) {
                FluidTabPages(selected = selected) { key ->
                  val color = pages.first { it.first == key }.third
                  FluidScreen(title = pages.first { it.first == key }.second) {
                    item(key = "pieno") { Box(Modifier.fillMaxWidth().height(3_000.dp).background(color)) }
                  }
                }
              }
            }
            Box(
              Modifier.align(Alignment.BottomCenter).padding(
                horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
                vertical = FluidFloatingTabBarDefaults.BottomMargin,
              ),
            ) {
              FluidFloatingTabBar(selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop) {
                pages.forEachIndexed { index, (key, label, _) ->
                  tab(
                    key = key,
                    title = { Text(label) },
                    icon = {
                      FluidIcon(
                        imageVector = when (index) { 0 -> FluidIcons.Filled.Home; 1 -> FluidIcons.Filled.Animation; else -> FluidIcons.Settings },
                        contentDescription = null,
                      )
                    },
                    onClick = { selected = key },
                  )
                }
              }
            }
          }
        }
      }
    }
    advance(1_000)
    finger = MaterialFinger(view)
  }

  private fun bar(): Rect {
    val top = view.height - 150f * view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= top && it.width > 0f }
    return Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  private fun mean(bitmap: Bitmap, left: Int, top: Int, width: Int, height: Int): FloatArray {
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, left, top, width, height)
    var r = 0L
    var g = 0L
    var b = 0L
    for (c in pixels) {
      r += (c shr 16) and 0xFF
      g += (c shr 8) and 0xFF
      b += c and 0xFF
    }
    val n = pixels.size.toFloat()
    return floatArrayOf(r / n, g / n, b / n)
  }

  /** Quanto [now] è andato da [from] verso [to], proiettato sul segmento fra i due colori: 0 l'uno, 1 l'altro. */
  private fun fraction(now: FloatArray, from: FloatArray, to: FloatArray): Float {
    var dot = 0f
    var len = 0f
    for (k in 0..2) {
      dot += (now[k] - from[k]) * (to[k] - from[k])
      len += (to[k] - from[k]) * (to[k] - from[k])
    }
    return if (len > 1f) dot / len else 0f
  }

  /** Le due fasce: la pagina 40 dp sopra i tasti; il vetro sopra la scheda [glassTab], lontana dal viaggio della bolla. */
  private inner class Bands(val r: Rect, glassTab: Int) {
    private val density = view.resources.displayMetrics.density
    private val pageTop = (r.top - 40f * density).toInt()
    private val glassTop = (r.top - 3f * density).toInt()
    private val cell = r.width / pages.size
    private val glassLeft = (r.left + cell * glassTab + cell * 0.2f).toInt()
    private val glassWidth = (cell * 0.6f).toInt()
    fun page(bitmap: Bitmap) = mean(bitmap, (view.width * 0.2f).toInt(), pageTop, (view.width * 0.6f).toInt(), (6 * density).toInt())
    fun glass(bitmap: Bitmap) = mean(bitmap, glassLeft, glassTop, glassWidth, (2 * density).toInt())
  }

  private class Seen(val frame: Int, val page: Float, val glass: Float, val pageRgb: FloatArray, val glassRgb: FloatArray)

  private fun rgb(c: FloatArray) = "%.0f/%.0f/%.0f".format(c[0], c[1], c[2])

  /** Un tocco sulla scheda [index], e [frames] fotogrammi da lì: quanto della pagina nuova si vede, e nel vetro. */
  private fun switchTo(case: String, index: Int, glassTab: Int, frames: Int = 30): List<Seen> {
    val density = view.resources.displayMetrics.density
    val r = bar()
    val bands = Bands(r, glassTab)
    val rest = window()
    val pageFrom = bands.page(rest)
    val glassFrom = bands.glass(rest)
    rest.recycle()
    val at = Offset(r.left + r.width * (index + 0.5f) / pages.size, r.center.y)
    finger.down(at)
    frame()
    finger.up(at)
    val shots = ArrayList<Pair<FloatArray, FloatArray>>()
    for (i in 0 until frames) {
      frame()
      val bitmap = window()
      shots += bands.page(bitmap) to bands.glass(bitmap)
      out?.let { dir ->
        val file = File(dir, "cambio/$case/f%02d.png".format(i))
        file.parentFile?.mkdirs()
        val band = (view.height - 260 * density).toInt()
        file.outputStream().use { Bitmap.createBitmap(bitmap, 0, band, bitmap.width, bitmap.height - band).compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      bitmap.recycle()
    }
    advance(800)
    val end = window()
    val pageTo = bands.page(end)
    val glassTo = bands.glass(end)
    end.recycle()
    val seen = shots.mapIndexed { i, (page, glass) ->
      Seen(i, fraction(page, pageFrom, pageTo), fraction(glass, glassFrom, glassTo), page, glass)
    }
    out?.let { dir ->
      File(dir, "cambio/$case/valori.csv").apply { parentFile?.mkdirs() }.writeText(
        "fotogramma,ms_dal_tocco,pagina_nuova,vetro_nuovo,pagina_rgb,vetro_rgb\n" +
          seen.joinToString("\n") { "${it.frame},${(it.frame + 1) * 16},%.3f,%.3f,${rgb(it.pageRgb)},${rgb(it.glassRgb)}".format(it.page, it.glass) } +
          "\nprima,,0,0,${rgb(pageFrom)},${rgb(glassFrom)}\ndopo,,1,1,${rgb(pageTo)},${rgb(glassTo)}\n",
      )
    }
    return seen
  }

  private fun describe(seen: List<Seen>) = seen.joinToString("; ") { "f${it.frame} pagina %.2f vetro %.2f".format(it.page, it.glass) }

  @Test fun `al tocco la pagina si dissolve mentre la bolla si posa, e il vetro mostra la pagina com'e'`() {
    scene()
    // La blu alla prima visita (la pagina si compone), il ritorno alla rossa (viva), la verde (due schede di distanza).
    val runs = listOf(Triple("prima-visita-blu", 1, 2), Triple("ritorno-rossa", 0, 2), Triple("verde", 2, 0))
      .map { (case, target, glassTab) -> case to switchTo(case, target, glassTab) }
    for ((case, seen) in runs) println("M5cTabSwitch $case: ${describe(seen)}")
    for ((case, seen) in runs) {
      // Il tempo dal tocco del fotogramma i: il rilascio, poi i+1 passi da 16 ms.
      fun ms(frame: Int) = (frame + 1) * 16
      val mid = seen.filter { it.page > 0.05f && it.page < 0.95f }
      assertTrue("$case: la pagina deve dissolversi in più fotogrammi (Apple: ~90 ms), ne ha ${mid.size} a metà: " +
        describe(seen), mid.size >= 3)
      val starts = seen.first { it.page > 0.05f }.frame
      val ends = seen.firstOrNull { it.page >= 0.98f }?.frame ?: Int.MAX_VALUE
      assertTrue("$case: la dissolvenza parte con la bolla che si sgonfia (Apple ~180 ms), qui a ${ms(starts)} ms: " +
        describe(seen), ms(starts) >= 130)
      assertTrue("$case: e finisce entro ~300 ms dal tocco (Apple ~270), qui a ${if (ends == Int.MAX_VALUE) "mai" else ms(ends)} ms: " +
        describe(seen), ends != Int.MAX_VALUE && ms(ends) <= 340)
      // Il vetro mostra la pagina del fotogramma prima (vedi sopra), entro 0,15: né quella di prima tenuta, né la nuova avanti.
      val apart = seen.zipWithNext().filter { (before, now) -> kotlin.math.abs(now.glass - before.page) > 0.15f }.map { it.second }
      assertTrue("$case: in ${apart.size} fotogrammi il vetro della barra mostra un'altra pagina " +
        "(${apart.joinToString { "f${it.frame}" }}): ${describe(seen)}", apart.isEmpty())
      assertTrue("$case: alla fine il vetro mostra la pagina nuova: ${describe(seen)}", seen.last().glass > 0.95f)
    }
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Il costo dei fotogrammi dal tocco alla fine della bolla, nella galleria vera.
  // ---------------------------------------------------------------------------------------------------------------

  private lateinit var nav: GalleryNav

  private fun gallery(start: String) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    nav = GalleryNav(listOf(GalleryEntry.Tab(start)))
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Gallery(settings = EngineSettings(), onSettingsChange = {}, nav = nav, tools = GalleryTools())
      }
    }
    advance(1_500)
    finger = MaterialFinger(view)
  }

  private fun tabCenter(label: String): Offset {
    val band = view.height - 150f * view.resources.displayMetrics.density
    return compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.first { it.width > 0f && it.top >= band }.center
  }

  private fun timedTap(label: String, frames: Int, onFrame: (Int) -> Unit = {}): List<Pair<Long, Long>> {
    val at = tabCenter(label)
    finger.down(at)
    frame()
    finger.up(at)
    val timings = ArrayList<Pair<Long, Long>>()
    for (i in 0 until frames) {
      onFrame(i)
      Snapshot.sendApplyNotifications()
      val t0 = System.nanoTime()
      compose.mainClock.advanceTimeByFrame()
      val t1 = System.nanoTime()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      val t2 = System.nanoTime()
      timings += (t1 - t0) to (t2 - t1)
    }
    onFrame(-1)
    advance(700)
    return timings
  }

  @Test fun `il costo dei fotogrammi dal tocco alla fine della bolla, galleria vera`() {
    gallery(RouteMaterial)
    repeat(5) {
      timedTap("Impostazioni", 4)
      timedTap("Materiale", 4)
    }
    val frames = 26
    val plain = ArrayList<List<Pair<Long, Long>>>()
    repeat(4) {
      plain += timedTap("Impostazioni", frames)
      plain += timedTap("Materiale", frames)
    }
    val times = buildString {
      appendLine("materiale-impostazioni-liquid: tempi al PC per fotogramma dal tocco (ms; composizione, giro della vista), otto tocchi")
      for (i in 0 until frames) {
        val c = plain.map { it[i].first / 1e6 }.sorted()
        val t = plain.map { it[i].second / 1e6 }.sorted()
        appendLine("f%02d (%3d ms): composizione mediana %.2f (%.2f–%.2f), giro mediana %.2f (%.2f–%.2f)".format(
          i, (i + 1) * 16, c[c.size / 2], c.first(), c.last(), t[t.size / 2], t.first(), t.last()))
      }
    }
    println(times)
    val tracer = M5bCompositionTracer()
    Composer.setTracer(tracer)
    repeat(2) {
      for (label in listOf("Impostazioni", "Materiale")) {
        timedTap(label, frames, onFrame = { i -> tracer.tag = if (i < 0) "" else "f%02d".format(i) })
      }
    }
    Composer.setTracer(null)
    val groups = tracer.report(top = 12)
    println(groups)
    assertEquals(RouteMaterial, nav.route)
    out?.let { dir ->
      File(dir, "profilo").mkdirs()
      File(dir, "profilo/fine-bolla-tempi.txt").writeText(times)
      File(dir, "profilo/fine-bolla-composable.txt").writeText(groups)
    }
  }
}
