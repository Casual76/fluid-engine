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
import androidx.compose.runtime.CompositionLocalProvider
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
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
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
 * M5b · Il vetro della tab bar al cambio di scheda, fotogramma per fotogramma, col vetro nuovo vero.
 *
 * Sul Tab S9 (M5, `tablet.md`, punto 2), in tutti i 48 cambi ripresi, la pagina sopra la barra è già quella nuova mentre
 * sotto il vetro della barra si vede ancora la vecchia per **due fotogrammi** (16–36 ms): la barra riceve il fondale della
 * pagina nuova da una ricomposizione della shell che arriva al fotogramma dopo, e il contenitore della barra lo pubblica al
 * passo dopo ancora (punto (c) della diagnosi `pillola`). Qui la stessa shell di un'app (la chrome, le pagine vive in
 * [FluidTabPages], ogni pagina una [FluidScreen], la tab bar che prende `activeBackdrop`), con tre pagine di tre colori
 * pieni: rossa, blu, verde. In ogni fotogramma si guarda di che colore è la pagina appena sopra la barra e di che colore è
 * il vetro della barra (la fascia del pannello sopra le schede). Devono essere la stessa pagina.
 *
 * Con `M5B_DIR` scrive i fotogrammi della banda in basso e un CSV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5bTabSwitchGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5B_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "vetro-al-cambio") }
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

  /**
   * [lateral]: il passo laterale fra le schede (`step`), quello delle app con una pagina aperta dentro una scheda. [reduced]:
   * il movimento ridotto (la barra sceglie nel fotogramma del tocco). Di serie il cambio è in un fotogramma, come nella 3.x
   * (F8.58; dalla M5c alla R16 era una dissolvenza con la bolla), e arriva quando la bolla si posa.
   */
  private fun scene(lateral: Boolean = false, reduced: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
          LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(0f) else FluidMotionPolicy.Default,
        ) {
          val chrome = rememberFluidChromeController()
          val fallback = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          val top = remember { FluidScrollToTopBus() }
          // Come la galleria e le app: la shell legge il fondale eletto e lo passa alla barra.
          val backdrop = chrome.activeBackdrop.value ?: fallback
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = top) {
              Box(Modifier.fillMaxSize().fluidChromePages().nestedScroll(scroll)) {
                FluidTabPages(
                  selected = selected,
                  step = { from, to ->
                    if (lateral) pages.indexOfFirst { it.first == to } - pages.indexOfFirst { it.first == from } else 0
                  },
                ) { key ->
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

  /** I tasti della barra: l'unione dei nodi cliccabili nella banda in basso (150 dp). */
  private fun bar(): Rect {
    val top = view.height - 150f * view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= top && it.width > 0f }
    return Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  private fun tabCenter(index: Int): Offset {
    val r = bar()
    return Offset(r.left + r.width * (index + 0.5f) / pages.size, r.center.y)
  }

  /** La pagina (indice in [pages]) il cui colore è il più vicino alla media di una fascia: per tinta, non per luce. */
  private fun pageOf(bitmap: Bitmap, left: Int, top: Int, width: Int, height: Int): Pair<Int, String> {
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
    val mean = floatArrayOf(r / n, g / n, b / n)
    // La tinta della media senza la sua parte grigia (il velo del vetro, il bianco del chiaro).
    val floor = mean.min()
    val hue = mean.map { it - floor }
    val best = pages.indices.minBy { i ->
      val c = pages[i].third
      val ref = floatArrayOf(c.red * 255, c.green * 255, c.blue * 255)
      val refFloor = ref.min()
      val refHue = ref.map { it - refFloor }
      val scale = (hue.max() / refHue.max()).takeIf { it.isFinite() && it > 0f } ?: 1f
      (0..2).sumOf { k -> ((hue[k] - refHue[k] * scale) * (hue[k] - refHue[k] * scale)).toDouble() }
    }
    return best to "%.0f/%.0f/%.0f".format(mean[0], mean[1], mean[2])
  }

  private class Seen(val frame: Int, val page: Int, val glass: Int, val pageRgb: String, val glassRgb: String)

  /**
   * Un tocco sulla scheda [index] e i primi fotogrammi da quando la scelta arriva all'app: di che pagina è la fascia sopra la
   * barra e di che il vetro. F8.58: col tocco della 3.x la scelta arriva `TabPuckLeadMillis` dopo il tocco (col movimento
   * ridotto subito); fino ad allora si guarda solo che la pagina resti quella di prima.
   */
  private fun switchTo(case: String, index: Int): List<Seen> {
    val density = view.resources.displayMetrics.density
    val r = bar()
    val at = tabCenter(index)
    val target = pages[index].first
    finger.down(at)
    frame()
    finger.up(at)
    var waited = 0
    while (selected != target && waited < 30) {
      frame()
      waited++
    }
    assertEquals("$case: la scelta arriva all'app", target, selected)
    val seen = ArrayList<Seen>()
    for (i in 0 until 8) {
      frame()
      val bitmap = window()
      // La pagina: una fascia alta 6 dp, 40 dp sopra i tasti, nel mezzo dello schermo.
      val pageTop = (r.top - 40f * density).toInt()
      val (page, pageRgb) = pageOf(bitmap, (view.width * 0.2f).toInt(), pageTop, (view.width * 0.6f).toInt(), (6 * density).toInt())
      // Il vetro: la fascia del pannello sopra le schede (fra 3 e 1 dp sopra i tasti), lontano dai bordi della capsula.
      val glassTop = (r.top - 3f * density).toInt()
      val (glass, glassRgb) = pageOf(bitmap, (r.left + r.width * 0.12f).toInt(), glassTop, (r.width * 0.76f).toInt(), (2 * density).toInt())
      seen += Seen(i, page, glass, pageRgb, glassRgb)
      out?.let { dir ->
        val file = File(dir, "$case/f%02d.png".format(i))
        file.parentFile?.mkdirs()
        val band = (view.height - 220 * density).toInt()
        file.outputStream().use { Bitmap.createBitmap(bitmap, 0, band, bitmap.width, bitmap.height - band).compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      bitmap.recycle()
    }
    out?.let { dir ->
      File(dir, "$case/valori.csv").apply { parentFile?.mkdirs() }.writeText(
        "fotogramma,pagina,vetro,pagina_rgb,vetro_rgb\n" +
          seen.joinToString("\n") { "${it.frame},${pages[it.page].first},${pages[it.glass].first},${it.pageRgb},${it.glassRgb}" } + "\n",
      )
    }
    advance(800)
    return seen
  }

  private fun check(case: String, seen: List<Seen>, target: Int) {
    val shown = seen.indexOfFirst { it.page == target }
    assertTrue("$case: la pagina nuova non è mai comparsa: ${describe(seen)}", shown >= 0)
    // In ogni fotogramma il vetro della barra rifrange la pagina che si vede: né quella di prima sotto la nuova (fino a
    // M5b, due fotogrammi), né la nuova sopra quella di prima.
    val apart = seen.filter { it.glass != it.page }
    assertTrue("$case: in ${apart.size} fotogrammi il vetro della barra mostra un'altra pagina " +
      "(${apart.joinToString { "f${it.frame}" }}): ${describe(seen)}", apart.isEmpty())
    // E la pagina cambia subito: al più un fotogramma dopo il tocco (la consegna, vedi `FluidTabPages`).
    assertTrue("$case: la pagina nuova arriva al fotogramma $shown dopo il tocco: ${describe(seen)}", shown <= 1)
    assertTrue("$case: alla fine il vetro mostra la pagina nuova: ${describe(seen)}", seen.last().glass == target)
  }

  private fun describe(seen: List<Seen>) =
    seen.joinToString("; ") { "f${it.frame} pagina=${pages[it.page].first}(${it.pageRgb}) vetro=${pages[it.glass].first}(${it.glassRgb})" }

  // F8.58: il cambio di serie è di nuovo quello in un fotogramma della M5b (dalla M5c alla R16 la prova girava col movimento
  // ridotto, e il cambio di serie era la dissolvenza di `M5cTabSwitchTest`, tolta).
  @Test fun `al cambio di scheda il vetro della barra mostra la pagina nuova insieme alla pagina`() = glassFollowsThePage(reduced = false)

  @Test fun `col movimento ridotto il vetro della barra mostra la pagina nuova insieme alla pagina`() = glassFollowsThePage(reduced = true)

  private fun glassFollowsThePage(reduced: Boolean) {
    scene(reduced = reduced)
    // A riposo il vetro mostra la pagina rossa.
    val rest = window()
    val r = bar()
    val density = view.resources.displayMetrics.density
    val (glass, rgb) = pageOf(rest, (r.left + r.width * 0.12f).toInt(), (r.top - 3f * density).toInt(), (r.width * 0.76f).toInt(), (2 * density).toInt())
    assertEquals("a riposo il vetro della barra mostra la pagina rossa ($rgb)", 0, glass)
    rest.recycle()

    // Prima visita della blu (la pagina si compone), ritorno alla rossa (viva), di nuovo la blu (viva), poi la verde.
    // Tutti i cambi prima, le asserzioni dopo: il resoconto li ha tutti anche quando il primo cade.
    val runs = listOf("prima-visita-blu" to 1, "ritorno-rossa" to 0, "seconda-visita-blu" to 1, "prima-visita-verde" to 2)
      .map { (case, target) -> Triple(case, target, switchTo(case, target)) }
    for ((case, _, seen) in runs) println("M5bTabSwitchGlass $case: ${describe(seen)}")
    for ((case, target, seen) in runs) check(case, seen, target)
  }

  // R6-C3 (review R6 W3, il sospetto di Sol su M5b) · Fino alla R6-C3 la consegna di M5b c'era solo per il cambio in un
  // fotogramma: col passo laterale la pagina nuova si vedeva (al suo 13%) dal fotogramma del tocco, e sotto il vetro della
  // barra c'era ancora la pagina di prima.
  @Test fun `nel passo laterale il vetro della barra mostra la pagina nuova insieme alla pagina`() {
    scene(lateral = true)
    val runs = listOf("laterale-blu" to 1, "laterale-rossa" to 0, "laterale-verde" to 2, "laterale-blu-indietro" to 1)
      .map { (case, target) -> Triple(case, target, switchTo(case, target)) }
    for ((case, _, seen) in runs) println("M5bTabSwitchGlass $case: ${describe(seen)}")
    for ((case, target, seen) in runs) check(case, seen, target)
  }
}
