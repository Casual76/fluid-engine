@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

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
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidChromeController
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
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
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.LayerBackdrop
import dev.antigravity.fluidengine.ui.page.FluidTabPages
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
 * F8.58 · La pillola della 3.x, fotogramma per fotogramma, nella shell di un'app (la chrome, le pagine vive in
 * [FluidTabPages], ogni pagina una [FluidScreen] con accanto un tasto di vetro che rifrange il fondale della chrome, come i
 * tasti flottanti di «Materiale» nella galleria, e la tab bar che prende `activeBackdrop`). Tre pagine di tre colori pieni.
 *
 * Alessio sul Tab S9 (1/12, R16, formato telefono): «mi mancano degli interi frame quando mollo il dito», «al cambio pagina
 * c'è il lag finale», «l'apertura della pillola è un po' robotica», «l'apertura dei tasti adesso è un'entrata blurrata», e
 * sei crash del bench col cambio pagina veloce (SIGSEGV nel RenderThread, migliaia di `RenderNode::prepareTreeImpl`: un
 * giro chiuso di RenderNode). La sua scelta: «la vecchia pillola, quella dell'engine 3.x, andava sempre».
 *
 * - **Il tocco** (3.x): la bolla fa il viaggio premuto (`animateToValue`: si preme, attraversa, si posa) e l'app riceve la
 *   scelta [FluidMotion.TabPuckLeadMillis] dopo il tocco, mentre la bolla si posa; la pagina cambia **in un fotogramma**, e
 *   il vetro della barra la mostra insieme a lei (sotto Robolectric col fotogramma di ritardo della cattura). Dalla M5 alla
 *   R16 la pagina cambiava nel fotogramma del tocco, e dalla M5c si dissolveva sopra la nuova per ~270 ms.
 * - **Il rilascio** (3.x): trascinata, la bolla segue il dito e la pagina non cambia; al rilascio l'app riceve la scelta, la
 *   pagina cambia in un fotogramma, e la bolla si posa sulla scheda.
 * - **La piega** (3.x): la barra si ripiega e si riapre con la dissolvenza fra le due barre e gli elementi condivisi, in più
 *   fotogrammi, senza il viaggio del piano (F4B.3: il palco, l'inchiostro in volo sfocato).
 * - **Nessun giro chiuso**: un vetro dentro una pagina non rifrange mai una registrazione che lo contiene. Sulla base
 *   (`1fc4ca7`) durante la dissolvenza di M5c il fondale della chrome era il contenitore delle pagine: questa prova cade.
 *
 * Con `F8P58_DIR` scrive le fasce in basso di ogni fotogramma e i CSV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class F8p58PillTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("F8P58_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var chrome: FluidChromeController
  private lateinit var connection: FluidFloatingTabBarScrollConnection
  private var selected by mutableStateOf("rossa")

  /** Le scelte che l'app ha ricevuto dalla barra, con l'ora dell'orologio della prova. */
  private val clicks = ArrayList<Pair<String, Long>>()

  /** Dove sta il tasto di vetro di ogni pagina (quello che rifrange il fondale della chrome). */
  private val readers = HashMap<String, LayoutCoordinates>()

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

  private fun scene() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          chrome = rememberFluidChromeController()
          val fallback = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          connection = scroll
          val top = remember { FluidScrollToTopBus() }
          // Come la galleria e le app: la shell legge il fondale eletto e lo passa alla barra, e ai vetri delle pagine.
          val backdrop = chrome.activeBackdrop.value ?: fallback
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = top) {
              Box(Modifier.fillMaxSize().fluidChromePages().nestedScroll(scroll)) {
                FluidTabPages(selected = selected) { key ->
                  val (_, title, color) = pages.first { it.first == key }
                  Box(Modifier.fillMaxSize()) {
                    FluidScreen(title = title) {
                      item(key = "pieno") { Box(Modifier.fillMaxWidth().height(3_000.dp).background(color)) }
                    }
                    // Il tasto flottante della pagina, come in «Materiale»: rifrange il fondale della chrome.
                    FluidGlassIconButton(
                      onClick = {},
                      backdrop = backdrop,
                      modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)
                        .onGloballyPositioned { readers[key] = it },
                    ) { Text("+") }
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
                    onClick = {
                      clicks += key to compose.mainClock.currentTime
                      selected = key
                    },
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

  private class Seen(val frame: Int, val ms: Long, val page: Float, val glass: Float)

  private fun describe(seen: List<Seen>) = seen.joinToString("; ") { "f${it.frame} (${it.ms} ms) pagina %.2f vetro %.2f".format(it.page, it.glass) }

  /**
   * [frames] fotogrammi da adesso, dopo [act] (il gesto): quanto della pagina nuova si vede nella fascia sopra la barra, e
   * quanto ne mostra il vetro della barra. I tempi sono dall'istante [from] dell'orologio della prova.
   */
  private fun watch(case: String, glassTab: Int, frames: Int, from: () -> Long, act: () -> Unit): List<Seen> {
    val density = view.resources.displayMetrics.density
    val bands = Bands(bar(), glassTab)
    val rest = window()
    val pageFrom = bands.page(rest)
    val glassFrom = bands.glass(rest)
    rest.recycle()
    act()
    val t0 = from()
    val shots = ArrayList<Triple<Long, FloatArray, FloatArray>>()
    for (i in 0 until frames) {
      frame()
      val bitmap = window()
      shots += Triple(compose.mainClock.currentTime - t0, bands.page(bitmap), bands.glass(bitmap))
      out?.let { dir ->
        val file = File(dir, "$case/f%02d.png".format(i))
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
    val seen = shots.mapIndexed { i, (ms, page, glass) ->
      Seen(i, ms, fraction(page, pageFrom, pageTo), fraction(glass, glassFrom, glassTo))
    }
    out?.let { dir ->
      File(dir, "$case/valori.csv").apply { parentFile?.mkdirs() }.writeText(
        "fotogramma,ms,pagina_nuova,vetro_nuovo\n" + seen.joinToString("\n") { "${it.frame},${it.ms},%.3f,%.3f".format(it.page, it.glass) } + "\n",
      )
    }
    return seen
  }

  /**
   * La pagina cambia in un fotogramma, e in ogni fotogramma il vetro mostra la pagina che si vede (la consegna di M5b:
   * pagina e vetro cambiano insieme), mai l'altra. Il vetro si giudica dalla parte in cui sta: nel fotogramma del cambio la
   * sua frazione passa 1 (il vetro appena ricatturato è più saturo di quello a riposo), ed è comunque la pagina nuova.
   */
  private fun assertOneFrameChange(case: String, seen: List<Seen>) {
    val mid = seen.filter { it.page > 0.08f && it.page < 0.92f }
    assertTrue("$case: la pagina deve cambiare in un fotogramma (3.x), ne ha ${mid.size} a metà: ${describe(seen)}", mid.isEmpty())
    val apart = seen.filter { (it.glass > 0.5f) != (it.page > 0.5f) }
    assertTrue("$case: in ${apart.size} fotogrammi il vetro della barra mostra un'altra pagina " +
      "(${apart.joinToString { "f${it.frame}" }}): ${describe(seen)}", apart.isEmpty())
    assertTrue("$case: alla fine il vetro mostra la pagina nuova: ${describe(seen)}", seen.last().glass > 0.95f)
  }

  @Test fun `al tocco la bolla viaggia premuta e la pagina cambia in un fotogramma quando si posa, come nella 3x`() {
    scene()
    // La blu alla prima visita (la pagina si compone), il ritorno alla rossa (viva), la verde (due schede di distanza).
    val runs = listOf(Triple("tocco-prima-visita-blu", 1, 2), Triple("tocco-ritorno-rossa", 0, 2), Triple("tocco-verde", 2, 0))
      .map { (case, target, glassTab) ->
        clicks.clear()
        var up = 0L
        val at = tabCenter(target)
        val seen = watch(case, glassTab, frames = 24, from = { up }) {
          finger.down(at)
          frame()
          up = compose.mainClock.currentTime
          finger.up(at)
        }
        Triple(case, target, seen to clicks.toList().map { it.first to it.second - up })
      }
    for ((case, _, run) in runs) println("F8p58Pill $case: scelta ${run.second}; ${describe(run.first)}")
    for ((case, target, run) in runs) {
      val (seen, chosen) = run
      assertEquals("$case: l'app riceve una scelta sola, quella toccata", listOf(pages[target].first), chosen.map { it.first })
      val lead = chosen.single().second
      // 3.x: la pagina aspetta la bolla, `TabPuckLeadMillis` (160 ms) dopo il tocco, a meno di un fotogramma.
      assertTrue("$case: l'app riceve la scelta $lead ms dopo il tocco (3.x: ${FluidMotion.TabPuckLeadMillis})",
        lead >= FluidMotion.TabPuckLeadMillis - 16 && lead <= FluidMotion.TabPuckLeadMillis + 32)
      val first = seen.first { it.page > 0.5f }
      assertTrue("$case: la pagina nuova si vede a ${first.ms} ms, prima della scelta ($lead ms): ${describe(seen)}", first.ms >= lead)
      assertTrue("$case: la pagina nuova si vede a ${first.ms} ms, oltre due fotogrammi dopo la scelta ($lead ms): ${describe(seen)}",
        first.ms <= lead + 48)
      assertOneFrameChange(case, seen)
    }
  }

  @Test fun `trascinata, la bolla segue il dito e al rilascio la pagina cambia in un fotogramma`() {
    scene()
    val density = view.resources.displayMetrics.density
    val start = tabCenter(0)
    val end = tabCenter(2)
    clicks.clear()
    var released = 0L
    val dragged = ArrayList<String>()
    val seen = watch("trascinata-rossa-verde", glassTab = 1, frames = 24, from = { released }) {
      finger.down(start)
      repeat(4) { frame() }
      // Il dito porta la bolla sulla terza scheda in 12 fotogrammi (~3,7 dp a fotogramma… a 400 dp: ~240 dp in 192 ms).
      for (i in 1..12) {
        finger.move(lerp(start, end, i / 12f))
        frame()
        if (clicks.isNotEmpty()) dragged += "f$i ${clicks.map { it.first }}"
      }
      finger.move(Offset(end.x + 2f * density, end.y))
      frame()
      released = compose.mainClock.currentTime
      finger.up(Offset(end.x + 2f * density, end.y))
    }
    println("F8p58Pill trascinata: scelte ${clicks.map { it.first to it.second - released }}; ${describe(seen)}")
    assertTrue("durante il trascinamento la pagina non cambia: $dragged", dragged.isEmpty())
    assertEquals("al rilascio l'app riceve la scheda sotto il dito", listOf("verde"), clicks.map { it.first })
    val lead = clicks.single().second - released
    assertTrue("al rilascio (3.x: `onDragStopped`) l'app riceve la scelta subito, qui dopo $lead ms", lead <= 16)
    assertEquals("verde", selected)
    assertOneFrameChange("trascinata", seen)
  }

  /** La fascia in basso (150 dp), per vedere quanti fotogrammi dura un movimento della barra. */
  private fun barBand(bitmap: Bitmap): IntArray {
    val band = (view.height - 150 * view.resources.displayMetrics.density).toInt()
    val pixels = IntArray(bitmap.width * (bitmap.height - band))
    bitmap.getPixels(pixels, 0, bitmap.width, 0, band, bitmap.width, bitmap.height - band)
    return pixels
  }

  private fun difference(a: IntArray, b: IntArray): Float {
    var sum = 0L
    for (i in a.indices) {
      val x = a[i]
      val y = b[i]
      sum += abs(((x shr 16) and 0xFF) - ((y shr 16) and 0xFF)) + abs(((x shr 8) and 0xFF) - ((y shr 8) and 0xFF)) +
        abs((x and 0xFF) - (y and 0xFF))
    }
    return sum / (a.size * 3f)
  }

  /** [frames] fotogrammi dopo [act]: quanti cambiano la fascia della barra rispetto al fotogramma prima. */
  private fun moving(case: String, frames: Int, act: () -> Unit): Int {
    var previous = barBand(window())
    act()
    var changed = 0
    val rows = StringBuilder("fotogramma,differenza\n")
    for (i in 0 until frames) {
      frame()
      val now = window()
      val band = barBand(now)
      val d = difference(previous, band)
      rows.append("$i,%.3f\n".format(d))
      if (d > 0.05f) changed++
      out?.let { dir ->
        val file = File(dir, "$case/f%02d.png".format(i))
        file.parentFile?.mkdirs()
        val top = (view.height - 150 * view.resources.displayMetrics.density).toInt()
        file.outputStream().use { Bitmap.createBitmap(now, 0, top, now.width, now.height - top).compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      now.recycle()
      previous = band
    }
    out?.let { File(it, "$case/differenze.csv").apply { parentFile?.mkdirs() }.writeText(rows.toString()) }
    println("F8p58Pill $case: $rows")
    return changed
  }

  @Test fun `si ripiega e si riapre con la dissolvenza della 3x, senza il viaggio del piano`() {
    scene()
    val journeys = FluidGlassContainerDiagnostics.totalJourneys
    val fold = moving("piega", 30) { compose.runOnUiThread { connection.inline() } }
    assertTrue("la barra si è ripiegata", connection.isInline)
    advance(400)
    val unfold = moving("riapertura", 30) { compose.runOnUiThread { connection.expand() } }
    assertTrue("la barra si è riaperta", !connection.isInline)
    // F4B.3: il piano faceva un viaggio a ogni piega e a ogni riapertura (il palco, l'inchiostro in volo sfocato). La 3.x
    // è la dissolvenza fra le due barre, con gli elementi condivisi e l'impulso gommoso: nessun viaggio del piano.
    assertEquals("nessun viaggio del piano nella piega e nella riapertura", journeys, FluidGlassContainerDiagnostics.totalJourneys)
    assertTrue("la piega si vede in più fotogrammi ($fold)", fold >= 4)
    assertTrue("la riapertura si vede in più fotogrammi ($unfold)", unfold >= 4)
  }

  /**
   * I vetri delle pagine che adesso rifrangono una registrazione che li contiene: il giro chiuso di RenderNode della R16
   * (sul Tab S9 lo stack del RenderThread finiva, SIGSEGV). Guarda il fondale della chrome, quello che i vetri delle
   * pagine rifrangono, e per ogni sua registrazione se il tasto di una pagina sta dentro il nodo che la registra.
   */
  private fun closedLoops(): List<String> {
    val state = chrome.activeBackdrop.value ?: return emptyList()
    val sources = state.backdrop.layerSources.filterIsInstance<LayerBackdrop>()
    val found = ArrayList<String>()
    for ((key, reader) in readers) {
      if (!reader.isAttached) continue
      for (source in sources) {
        val container = source.layerCoordinates ?: continue
        if (!container.isAttached) continue
        var ancestor: LayoutCoordinates? = reader
        while (ancestor != null) {
          if (ancestor === container) {
            found += key
            break
          }
          ancestor = ancestor.parentCoordinates
        }
      }
    }
    return found
  }

  @Test fun `nessun giro chiuso, un vetro dentro una pagina non rifrange mai la registrazione che lo contiene`() {
    scene()
    val seen = ArrayList<String>()
    fun look(tag: String) {
      for (key in closedLoops()) seen += "$tag: il tasto di $key"
    }
    look("riposo")
    // Tocchi veloci, come Alessio quando il bench cadeva: uno ogni 3 fotogrammi, poi uno con calma.
    val taps = listOf(1, 2, 0, 1, 0, 2, 1)
    for ((n, index) in taps.withIndex()) {
      val at = tabCenter(index)
      finger.down(at)
      frame()
      look("tocco $n, giù")
      finger.up(at)
      repeat(if (n % 2 == 0) 3 else 24) { i ->
        frame()
        look("tocco $n, f$i")
      }
    }
    advance(600)
    look("fine")
    assertEquals("ogni pagina ha il suo tasto di vetro", 3, readers.size)
    assertTrue("in ${seen.size} fotogrammi un vetro rifrangeva la registrazione che lo contiene:\n" +
      seen.take(20).joinToString("\n"), seen.isEmpty())
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Il costo dei fotogrammi dal tocco alla posa della bolla, nella galleria vera (da `M5cTabSwitchTest`, tolta con la
  // dissolvenza). Stampa i tempi; con `F8P58_DIR` li scrive. Nella scheda Materiale ci sono i tasti flottanti che
  // rifrangono il fondale della chrome: la stessa scena dei crash della R16.
  // ---------------------------------------------------------------------------------------------------------------

  private lateinit var nav: GalleryNav

  private fun gallery(start: String) {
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

  private fun galleryTab(label: String): Offset {
    val band = view.height - 150f * view.resources.displayMetrics.density
    return compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.first { it.width > 0f && it.top >= band }.center
  }

  private fun timedTap(label: String, frames: Int, onFrame: (Int) -> Unit = {}): List<Pair<Long, Long>> {
    val at = galleryTab(label)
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

  @OptIn(InternalComposeTracingApi::class)
  @Test fun `il costo dei fotogrammi dal tocco alla posa della bolla, galleria vera`() {
    gallery(RouteMaterial)
    repeat(5) {
      timedTap("Impostazioni", 4)
      timedTap("Materiale", 4)
    }
    val frames = 30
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
    try {
      repeat(2) {
        for (label in listOf("Impostazioni", "Materiale")) {
          timedTap(label, frames, onFrame = { i -> tracer.tag = if (i < 0) "" else "f%02d".format(i) })
        }
      }
    } finally {
      Composer.setTracer(null)
    }
    val groups = tracer.report(top = 12)
    println(groups)
    assertEquals(RouteMaterial, nav.route)
    out?.let { dir ->
      File(dir, "profilo").mkdirs()
      File(dir, "profilo/posa-bolla-tempi.txt").writeText(times)
      File(dir, "profilo/posa-bolla-composable.txt").writeText(groups)
    }
  }
}
