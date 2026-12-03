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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Animation
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
 * M5 · La pillola e le schede, fotogramma per fotogramma, col vetro vero (verdetti degli shader accettati: la barra ha i
 * suoi tre vetri da un pezzo, che il corpo a un pezzo sa disegnare anche in Robolectric).
 *
 * La scena è quella della galleria in piccolo: una lista a strisce (o piatta, per misurare la sagoma) che fa da fondale, e
 * la tab bar flottante a cinque schede, con la connessione dello scorrimento sull'antenato. Le stesse prove girano col
 * vetro nuovo (`Liquid`: il piano, la pillola nuova) e con quello di prima (`Classic`: la piega a elementi condivisi e la
 * pillola dell'engine 3, che nella 4.0 resta il ramo del vetro di prima).
 *
 * Con `M5_DIR` (percorso assoluto) le prove scrivono i fotogrammi della barra e un CSV per caso; senza, solo le asserzioni.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5PillFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var connection: FluidFloatingTabBarScrollConnection
  private lateinit var list: LazyListState
  private var selected by mutableStateOf("materiale")
  private val clicks = mutableListOf<Pair<String, Long>>()

  private class Tab(val key: String, val label: String, val icon: ImageVector)

  private val tabs = listOf(
    Tab("materiale", "Materiale", FluidIcons.Filled.Home),
    Tab("fisica", "Fisica", FluidIcons.Filled.Animation),
    Tab("controlli", "Controlli", FluidIcons.Filled.GridView),
    Tab("chrome", "Chrome", FluidIcons.Filled.AutoAwesome),
    Tab("impostazioni", "Impostazioni", FluidIcons.Settings),
  )

  private val out: File? = System.getenv("M5_DIR")?.takeIf { it.isNotBlank() }?.let(::File)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** Un fotogramma dell'orologio di Compose (16 ms), con il looper e le notifiche delle istantanee. */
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

  private fun stripe(index: Int, dark: Boolean): Color = when (index % 4) {
    0 -> if (dark) Color(0xFF15304F) else Color(0xFF1E3A5F)
    1 -> if (dark) Color(0xFF2B2B2E) else Color(0xFFF4E9D8)
    2 -> Color(0xFF7A9E7E)
    else -> if (dark) Color(0xFF5A1F1F) else Color(0xFFE8B4B4)
  }

  private fun flatColor(dark: Boolean) = if (dark) Color(0xFF202024) else Color(0xFFDDDDDD)

  private fun scene(dark: Boolean, liquid: Boolean, flat: Boolean, accent: Color? = null) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides if (liquid) FluidGlassModel.Liquid else FluidGlassModel.Classic,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          connection = scroll
          val state = rememberLazyListState()
          list = state
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            LazyColumn(state = state, modifier = Modifier.fillMaxSize().background(flatColor(dark)).glassBackdropSource(page)) {
              items(400) { index ->
                Box(Modifier.fillMaxWidth().height(56.dp).background(if (flat) flatColor(dark) else stripe(index, dark))) {
                  if (!flat) Text("Riga $index", color = if (index % 4 == 1 && !dark) Color.Black else Color.White)
                }
              }
            }
            Box(
              Modifier.align(Alignment.BottomCenter).padding(
                horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
                vertical = FluidFloatingTabBarDefaults.BottomMargin,
              ),
            ) {
              FluidFloatingTabBar(selectedTabKey = selected, scrollConnection = scroll, backdrop = page, accentColor = accent) {
                tabs.forEach { item ->
                  tab(
                    key = item.key,
                    title = { Text(item.label) },
                    icon = { FluidIcon(imageVector = item.icon, contentDescription = null) },
                    onClick = {
                      clicks += item.key to compose.mainClock.currentTime
                      selected = item.key
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
    advance(800)
    finger = MaterialFinger(view)
  }

  /** La banda in basso dove sta la barra: 150 dp. */
  private fun barTop(bitmap: Bitmap): Int = (bitmap.height - 150f * view.resources.displayMetrics.density).toInt()

  private class Row(val frame: Int, val ms: Long, val values: List<Any>)

  private fun save(case: String, frame: Int, bitmap: Bitmap) {
    val dir = out ?: return
    val top = barTop(bitmap)
    val file = File(dir, "$case/f%03d.png".format(frame))
    file.parentFile?.mkdirs()
    file.outputStream().use { Bitmap.createBitmap(bitmap, 0, top, bitmap.width, bitmap.height - top).compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun csv(case: String, header: String, rows: List<Row>) {
    val dir = out ?: return
    val file = File(dir, "$case/valori.csv")
    file.parentFile?.mkdirs()
    file.writeText(header + "\n" + rows.joinToString("\n") { row -> (listOf(row.frame, row.ms) + row.values).joinToString(",") } + "\n")
  }

  /**
   * La sagoma della barra su un fondo piatto: la riga di mezzo della barra aperta e la colonna di mezzo del tondo
   * ripiegato, dove il vetro (velo, bordo, ombra) si stacca dal fondo di più di [threshold] livelli.
   */
  private fun silhouette(bitmap: Bitmap, background: Color, threshold: Int = 10): List<Int> {
    val top = barTop(bitmap)
    val w = bitmap.width
    val h = bitmap.height - top
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, top, w, h)
    val br = (background.red * 255).toInt()
    val bg = (background.green * 255).toInt()
    val bb = (background.blue * 255).toInt()
    fun off(i: Int): Boolean {
      val c = pixels[i]
      return abs(((c shr 16) and 0xFF) - br) + abs(((c shr 8) and 0xFF) - bg) + abs((c and 0xFF) - bb) > threshold * 3
    }
    var left = w
    var right = -1
    var upper = h
    var lower = -1
    for (y in 0 until h) for (x in 0 until w) {
      if (!off(y * w + x)) continue
      if (x < left) left = x
      if (x > right) right = x
      if (y < upper) upper = y
      if (y > lower) lower = y
    }
    return listOf(left, right, upper + top, lower + top)
  }

  // --- La piega allo scorrimento ---------------------------------------------------------------------------------

  private fun fold(case: String, dark: Boolean, liquid: Boolean, flat: Boolean) {
    scene(dark, liquid, flat)
    val density = view.resources.displayMetrics.density
    val start = Offset(view.width / 2f, view.height * 0.55f)
    val rows = mutableListOf<Row>()
    val t0 = compose.mainClock.currentTime
    var at = start
    finger.down(at)
    // Uno scorrimento lungo e regolare (600 dp/s): la barra si ripiega a metà, e la pagina continua a correre sotto il vetro.
    for (frame in 0 until 60) {
      if (frame < 56) {
        at = Offset(at.x, at.y - 10f * density)
        finger.move(at)
      } else if (frame == 56) {
        finger.up(at)
      }
      frame()
      val bitmap = window()
      save(case, frame, bitmap)
      val shape = if (flat) silhouette(bitmap, flatColor(dark)) else listOf(0, 0, 0, 0)
      rows += Row(frame, compose.mainClock.currentTime - t0, shape + listOf(
        connection.isInline, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset,
        FluidGlassContainerDiagnostics.totalJourneys, FluidGlassContainerDiagnostics.totalRetargets,
        FluidGlassContainerDiagnostics.totalArrivals,
      ))
    }
    csv(case, "fotogramma,ms,sinistra,destra,alto,basso,ripiegata,prima,scarto,viaggi,ripartenze,arrivi", rows)
    assertTrue("$case: la barra si è ripiegata", connection.isInline)
  }

  // Col vetro nuovo la piega non si fotografa al PC: il palco del piano usa il corpo a più lastre, che sotto Robolectric
  // non compila («program is too large»). La sua traccia senza disegno è in [M5FoldTraceTest].
  @Test fun `piega, vetro di prima, fondo piatto, chiaro`() = fold("piega-classic-piatto-chiaro", dark = false, liquid = false, flat = true)
  @Test fun `piega, vetro di prima, strisce, chiaro`() = fold("piega-classic-strisce-chiaro", dark = false, liquid = false, flat = false)

  // --- Il tocco su una scheda e la lente della bolla ----------------------------------------------------------------

  private fun tabCenter(label: String): Offset {
    val node = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .first { it.boundsInRoot.width > 0f }
    return node.boundsInRoot.center
  }

  private fun tap(case: String, dark: Boolean, liquid: Boolean) {
    scene(dark, liquid, flat = false)
    clicks.clear()
    val target = tabCenter("Chrome")
    val rows = mutableListOf<Row>()
    val t0 = compose.mainClock.currentTime
    finger.down(target)
    for (frame in 0 until 30) {
      if (frame == 1) finger.up(target)
      frame()
      val bitmap = window()
      save(case, frame, bitmap)
      rows += Row(frame, compose.mainClock.currentTime - t0, listOf(selected, clicks.lastOrNull()?.second?.minus(t0) ?: -1))
    }
    csv(case, "fotogramma,ms,scelta,clic_ms", rows)
    assertEquals("$case: la scheda toccata è scelta", "chrome", selected)
  }

  @Test fun `tocco, vetro nuovo, chiaro`() = tap("tocco-liquid-chiaro", dark = false, liquid = true)
  @Test fun `tocco, vetro nuovo, scuro`() = tap("tocco-liquid-scuro", dark = true, liquid = true)
  @Test fun `tocco, vetro di prima, chiaro`() = tap("tocco-classic-chiaro", dark = false, liquid = false)
  @Test fun `tocco, vetro di prima, scuro`() = tap("tocco-classic-scuro", dark = true, liquid = false)

  /** La bolla tenuta premuta (la lente piena), ferma sulla sua scheda e poi trascinata a metà fra due. */
  private fun hold(case: String, dark: Boolean, liquid: Boolean) {
    // F8.83: un accento grigio. Le frange si contano come i pixel più colorati del fotogramma a riposo, e dalla F8.83 a
    // riposo la scheda scelta è l'accento pieno (il verde di serie, croma 130–170): nessuna frangia lo supera. Fino alla
    // F8.83 era l'accento portato quasi al bianco o al nero, e la soglia la faceva la pagina. Col grigio il glifo resta
    // senza colore, a riposo e premuto, e il colore nella lente è solo quello della dispersione.
    scene(dark, liquid, flat = false, accent = NeutralAccent)
    val density = view.resources.displayMetrics.density
    val puck = tabCenter("Materiale")
    finger.down(puck)
    val rows = mutableListOf<Row>()
    val t0 = compose.mainClock.currentTime
    var restChroma = -1
    var fringes = 0
    for (frame in 0 until 24) {
      // Dopo 250 ms il dito porta la bolla a metà strada verso la scheda accanto, e la tiene lì.
      if (frame in 16..19) finger.move(Offset(puck.x + (frame - 15) * 10f * density, puck.y))
      frame()
      val bitmap = window()
      save(case, frame, bitmap)
      if (frame == 0) restChroma = chroma(bitmap).max()
      val count = chroma(bitmap).count { it > restChroma + 8 }
      if (frame == 15) fringes = count
      rows += Row(frame, compose.mainClock.currentTime - t0, listOf(selected, count))
    }
    finger.up(Offset(puck.x + 40f * density, puck.y))
    advance(600)
    csv(case, "fotogramma,ms,scelta,frange", rows)
    // M5: premuta, la bolla del vetro nuovo è la lente dell'engine 3, con le frange della dispersione ai bordi. Fino a M5
    // nessun pixel oltre la croma del fotogramma a riposo (0 su 0 in chiaro e in scuro); il vetro di prima 150–1000.
    if (liquid) assertTrue("$case: la lente premuta non ha frange colorate ($fringes pixel)", fringes > 50)
  }

  /**
   * La croma (canale più alto meno il più basso) dei pixel della bolla sulla prima scheda: nella banda della barra, 0..330
   * px in orizzontale e 140..300 px dall'alto della banda (gli stessi numeri di `frange.py` del rapporto).
   */
  private fun chroma(bitmap: Bitmap): List<Int> {
    val top = barTop(bitmap) + 140
    val w = 330
    val h = 160
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, top, w, h)
    return pixels.map { c ->
      val r = (c shr 16) and 0xFF
      val g = (c shr 8) and 0xFF
      val b = c and 0xFF
      maxOf(r, g, b) - minOf(r, g, b)
    }
  }

  /** L'accento delle scene della bolla premuta: un grigio, senza croma (vedi [hold]). */
  private val NeutralAccent = Color(0xFF8A8A8E)

  @Test fun `bolla premuta, vetro nuovo, chiaro`() = hold("premuta-liquid-chiaro", dark = false, liquid = true)
  @Test fun `bolla premuta, vetro nuovo, scuro`() = hold("premuta-liquid-scuro", dark = true, liquid = true)
  @Test fun `bolla premuta, vetro di prima, chiaro`() = hold("premuta-classic-chiaro", dark = false, liquid = false)
  @Test fun `bolla premuta, vetro di prima, scuro`() = hold("premuta-classic-scuro", dark = true, liquid = false)

  // --- Il tocco della 3.x: la pagina aspetta la bolla (F8.58) --------------------------------------------------------

  /**
   * F8.58 · Toccata una scheda, la bolla fa il viaggio premuto e l'app riceve il tocco `TabPuckLeadMillis` (160 ms) dopo,
   * mentre la bolla si posa: il tocco della 3.x, che sul Tab S9 «andava sempre». Dalla M5 alla R16 l'app lo riceveva nel
   * fotogramma del tocco (la scelta di Alessio del 28/11, «insieme, come iOS», ritirata il 1/12).
   */
  private fun tapWaitsForThePuck(liquid: Boolean) {
    scene(dark = false, liquid = liquid, flat = false)
    clicks.clear()
    val target = tabCenter("Impostazioni")
    finger.down(target)
    frame()
    val up = compose.mainClock.currentTime
    finger.up(target)
    frame()
    frame()
    advance(400)
    val glass = if (liquid) "nuovo" else "di prima"
    val clicked = clicks.singleOrNull { it.first == "impostazioni" }
    assertTrue("vetro $glass: la scheda non è stata scelta", clicked != null)
    val delay = clicked!!.second - up
    val lead = FluidMotion.TabPuckLeadMillis
    assertTrue("vetro $glass: la pagina è cambiata $delay ms dopo il tocco (3.x: $lead)", delay >= lead - 16 && delay <= lead + 32)
  }

  @Test fun `toccata una scheda, la pagina aspetta la bolla come nella 3x, vetro nuovo`() = tapWaitsForThePuck(liquid = true)

  @Test fun `toccata una scheda, la pagina aspetta la bolla come nella 3x, vetro di prima`() = tapWaitsForThePuck(liquid = false)
}
