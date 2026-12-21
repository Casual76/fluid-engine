@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4a

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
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
 * R40-B4a · n. 11 · I grafici sotto la piega non devono completare la crescita fuori vista:
 * partono quando diventano visibili (>= 30% nel viewport), restano a 0 fotogrammi a riposo
 * prima e dopo la crescita, partono subito se montati in cima e rispettano `reducedMotion`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R40B4aChartsVisibilityUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  private val barGroups = listOf(
    FluidBarGroup("Gen", listOf(120f)),
    FluidBarGroup("Feb", listOf(260f)),
    FluidBarGroup("Mar", listOf(190f)),
    FluidBarGroup("Apr", listOf(310f)),
  )
  private val barSeries = listOf(FluidChartSeries("Spese", Color(0xFF1565C0)))
  private val donutEntries = listOf(
    FluidChartEntry("Principale", 620f, Color(0xFF1565C0)),
    FluidChartEntry("Promozioni", 210f, Color(0xFF2E7D32)),
    FluidChartEntry("Social", 170f, Color(0xFFD84315)),
  )

  @Before
  fun setUp() {
    compose.mainClock.autoAdvance = false
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private fun writesDuringFrames(count: Int): Int {
    var writes = 0
    val observer = Snapshot.registerGlobalWriteObserver { writes++ }
    try {
      advanceFrames(count)
    } finally {
      observer.dispose()
    }
    return writes
  }

  private fun captureRegion(bounds: Rect): Bitmap {
    val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
      .filterIsInstance<Activity>()
      .first()
    val window = activity.window
    val decor = window.decorView
    val left = bounds.left.roundToInt().coerceIn(0, decor.width - 1)
    val top = bounds.top.roundToInt().coerceIn(0, decor.height - 1)
    val right = bounds.right.roundToInt().coerceIn(left + 1, decor.width)
    val bottom = bounds.bottom.roundToInt().coerceIn(top + 1, decor.height)
    val region = android.graphics.Rect(left, top, right, bottom)
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, region, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy regione grafico", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun diffScore(a: Bitmap, b: Bitmap): Long {
    val w = minOf(a.width, b.width)
    val h = minOf(a.height, b.height)
    val pa = IntArray(w * h)
    val pb = IntArray(w * h)
    a.getPixels(pa, 0, w, 0, 0, w, h)
    b.getPixels(pb, 0, w, 0, 0, w, h)
    var sum = 0L
    for (i in pa.indices) {
      val c1 = pa[i]
      val c2 = pb[i]
      if (c1 == c2) continue
      sum += abs((c1 shr 16 and 0xFF) - (c2 shr 16 and 0xFF)) +
        abs((c1 shr 8 and 0xFF) - (c2 shr 8 and 0xFF)) +
        abs((c1 and 0xFF) - (c2 and 0xFF))
    }
    return sum
  }

  private data class MotionTrace(
    val movingFrames: Int,
    val totalStepDiff: Long,
    val worstStepDiff: Long,
    val startToEndDiff: Long,
  ) {
    val worstRatio: Float get() = if (totalStepDiff == 0L) 1f else worstStepDiff.toFloat() / totalStepDiff.toFloat()
  }

  private fun traceTagMotion(tag: String, frames: Int): MotionTrace {
    val bounds = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val first = captureRegion(bounds)
    var prev = first
    var moving = 0
    var total = 0L
    var worst = 0L
    repeat(frames) {
      stepFrame()
      val next = captureRegion(bounds)
      val d = diffScore(prev, next)
      if (d > 500L) {
        moving++
        total += d
        if (d > worst) worst = d
      }
      if (prev !== first) prev.recycle()
      prev = next
    }
    val span = diffScore(first, prev)
    if (prev !== first) prev.recycle()
    first.recycle()
    return MotionTrace(moving, total, worst, span)
  }

  private fun countBluePixels(bitmap: Bitmap): Int {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var count = 0
    for (c in pixels) {
      val r = c shr 16 and 0xFF
      val g = c shr 8 and 0xFF
      val b = c and 0xFF
      if (b > 140 && b - r > 50 && b - g > 20) count++
    }
    return count
  }

  private fun setHost(
    reducedMotion: Boolean = false,
    fontScale: Float? = null,
    content: @Composable () -> Unit,
  ) {
    compose.setContent {
      view = LocalView.current
      val baseDensity = LocalDensity.current
      val activeDensity = if (fontScale != null) Density(baseDensity.density, fontScale) else baseDensity
      FluidTheme(
        settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        CompositionLocalProvider(
          LocalDensity provides activeDensity,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White)) {
            content()
          }
        }
      }
    }
  }

  @Test
  fun `n11 bar chart sotto Spacer 1000dp non cresce in cima e anima dolcemente quando scorre in vista`() {
    lateinit var scroll: ScrollState
    setHost {
      scroll = rememberScrollState()
      Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Spacer(Modifier.height(1000.dp))
        FluidBarChart(
          groups = barGroups,
          series = barSeries,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("bar-below"),
        )
        Spacer(Modifier.height(120.dp))
      }
    }

    // In cima: lascia passare 60 fotogrammi (960 ms > 520 ms).
    advanceFrames(5)
    val writesAtTop = writesDuringFrames(55)
    assertEquals("0 fotogrammi/scritture a riposo mentre il grafico aspetta sotto la piega", 0, writesAtTop)

    // Scorri giu' fino a portare il grafico in vista.
    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    stepFrame()

    val trace = traceTagMotion("bar-below", frames = 45)
    println("n11 bar-below trace=$trace")
    assertTrue("il grafico deve animare su piu' fotogrammi quando entra in vista: $trace", trace.movingFrames >= 10)
    assertTrue("crescita visibile tra inizio e fine: $trace", trace.startToEndDiff > 10_000L)
    assertTrue("nessuno scatto singolo dominante (worst/total < 0.75): $trace", trace.worstRatio < 0.75f)

    // Dopo la posa: 0 fotogrammi a riposo.
    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo la posa del grafico", 0, writesDuringFrames(30))
  }

  @Test
  fun `n11 donut e line chart sotto la piega crescono solo quando diventano visibili`() {
    lateinit var scroll: ScrollState
    setHost {
      scroll = rememberScrollState()
      Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Spacer(Modifier.height(1000.dp))
        FluidDonutChart(
          entries = donutEntries,
          showLegend = false,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("donut-below"),
        )
        FluidLineChart(
          series = barSeries,
          points = listOf(listOf(20f, 90f, 50f, 140f)),
          xLabels = listOf("Gen", "Feb", "Mar", "Apr"),
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("line-below"),
        )
        Spacer(Modifier.height(80.dp))
      }
    }

    advanceFrames(60)
    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    stepFrame()

    val donutBounds = compose.onNodeWithTag("donut-below", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val lineBounds = compose.onNodeWithTag("line-below", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    var donutPrev = captureRegion(donutBounds)
    var linePrev = captureRegion(lineBounds)
    val donutFirst = donutPrev
    val lineFirst = linePrev
    var donutMoving = 0
    var lineMoving = 0
    repeat(45) {
      stepFrame()
      val dNext = captureRegion(donutBounds)
      val lNext = captureRegion(lineBounds)
      if (diffScore(donutPrev, dNext) > 500L) donutMoving++
      if (diffScore(linePrev, lNext) > 500L) lineMoving++
      if (donutPrev !== donutFirst) donutPrev.recycle()
      if (linePrev !== lineFirst) linePrev.recycle()
      donutPrev = dNext
      linePrev = lNext
    }
    val donutSpan = diffScore(donutFirst, donutPrev)
    val lineSpan = diffScore(lineFirst, linePrev)
    if (donutPrev !== donutFirst) donutPrev.recycle()
    if (linePrev !== lineFirst) linePrev.recycle()
    donutFirst.recycle()
    lineFirst.recycle()
    println("n11 donut-below moving=$donutMoving span=$donutSpan | line-below moving=$lineMoving span=$lineSpan")
    assertTrue("la ciambella sotto la piega deve animare all'ingresso in vista: moving=$donutMoving span=$donutSpan",
      donutMoving >= 8 && donutSpan > 5_000L)
    assertTrue("il grafico a linee sotto la piega deve animare all'ingresso in vista: moving=$lineMoving span=$lineSpan",
      lineMoving >= 8 && lineSpan > 5_000L)
    assertEquals("0 scritture a riposo dopo la posa", 0, writesDuringFrames(25))
  }

  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun `n11 horizontal bar chart 12 righe al 200 percento in colonna stretta 220dp rivela e disegna le barre`() {
    // 12 righe con etichette lunghe al 200% in colonna 220dp su finestra 800x360dp:
    // nodeArea > windowArea e nodeWidth/windowWidth = 204/800 = 0.255 < 0.30.
    val twelveGroups = (1..12).map { i ->
      FluidBarGroup("Categoria mensile dettagliata voce numero $i", listOf(80f + i * 25f))
    }
    lateinit var scroll: ScrollState
    setHost(fontScale = 2f) {
      scroll = rememberScrollState()
      Column(Modifier.width(220.dp).fillMaxSize().verticalScroll(scroll)) {
        FluidBarChart(
          groups = twelveGroups,
          series = barSeries,
          horizontal = true,
          modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("hbar-narrow-12"),
        )
      }
    }

    // Lascia completare l'animazione d'ingresso.
    advanceFrames(55)
    val topShot = captureRegion(Rect(0f, 0f, 440f, 720f))
    val blueTop = countBluePixels(topShot)
    topShot.recycle()

    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    advanceFrames(10)
    val botShot = captureRegion(Rect(0f, 0f, 440f, 720f))
    val blueBot = countBluePixels(botShot)
    botShot.recycle()

    println("n11 hbar-narrow-12 blueTop=$blueTop blueBot=$blueBot")
    assertTrue("le barre orizzontali in colonna stretta al 200% devono essere visibili in cima (blueTop=$blueTop)", blueTop > 500)
    assertTrue("le barre orizzontali in colonna stretta al 200% devono essere visibili in fondo (blueBot=$blueBot)", blueBot > 500)
    assertEquals("0 scritture a riposo dopo la posa", 0, writesDuringFrames(25))
  }

  @Test
  fun `n11 grafico in contenitore scrollabile ritagliato 220dp non parte prima dello scroll`() {
    lateinit var scroll: ScrollState
    setHost {
      scroll = rememberScrollState()
      Column(
        Modifier
          .fillMaxWidth()
          .height(220.dp)
          .verticalScroll(scroll)
          .testTag("clipped-viewport"),
      ) {
        Spacer(Modifier.height(300.dp))
        FluidBarChart(
          groups = barGroups,
          series = barSeries,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("bar-clipped"),
        )
      }
    }

    // Il grafico e' a y=300dp dentro una finestra da 640dp ma ritagliato dal contenitore da 220dp:
    // NON deve partire prima dello scroll.
    advanceFrames(5)
    val writesWhileClipped = writesDuringFrames(55)
    assertEquals("0 scritture mentre il grafico e' fuori dal contenitore ritagliato da 220dp", 0, writesWhileClipped)

    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    stepFrame()

    val viewportBounds = compose.onNodeWithTag("clipped-viewport").fetchSemanticsNode().boundsInWindow
    val first = captureRegion(viewportBounds)
    var prev = first
    var moving = 0
    repeat(45) {
      stepFrame()
      val next = captureRegion(viewportBounds)
      if (diffScore(prev, next) > 500L) moving++
      if (prev !== first) prev.recycle()
      prev = next
    }
    val span = diffScore(first, prev)
    if (prev !== first) prev.recycle()
    first.recycle()
    println("n11 bar-clipped moving=$moving span=$span")
    assertTrue("dopo lo scroll nel contenitore da 220dp il grafico deve animare: moving=$moving span=$span",
      moving >= 8 && span > 5_000L)
    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo la posa nel contenitore ritagliato", 0, writesDuringFrames(25))
  }

  @Test
  fun `n11 horizontal bar chart sotto la piega cresce solo quando entra in vista`() {
    lateinit var scroll: ScrollState
    setHost {
      scroll = rememberScrollState()
      Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Spacer(Modifier.height(1000.dp))
        FluidBarChart(
          groups = barGroups,
          series = barSeries,
          horizontal = true,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("hbar-below"),
        )
        Spacer(Modifier.height(80.dp))
      }
    }
    advanceFrames(5)
    assertEquals("0 scritture finche' HorizontalBars e' sotto la piega", 0, writesDuringFrames(55))
    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    stepFrame()
    val trace = traceTagMotion("hbar-below", frames = 45)
    println("n11 hbar-below trace=$trace")
    assertTrue("HorizontalBars sotto la piega deve animare all'ingresso in vista: $trace", trace.movingFrames >= 8)
    assertTrue("crescita visibile su HorizontalBars: $trace", trace.startToEndDiff > 5_000L)
    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo la posa di HorizontalBars", 0, writesDuringFrames(25))
  }

  @Test
  fun `n11 grafico montato subito in cima parte regolarmente e si ferma a 0 fotogrammi a riposo`() {
    setHost {
      Column(Modifier.fillMaxSize()) {
        FluidBarChart(
          groups = barGroups,
          series = barSeries,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("bar-top"),
        )
      }
    }
    stepFrame()
    val trace = traceTagMotion("bar-top", frames = 45)
    println("n11 bar-top trace=$trace")
    assertTrue("il grafico montato in cima deve animare subito su piu' fotogrammi: $trace", trace.movingFrames >= 10)
    assertTrue("crescita visibile sul grafico in cima: $trace", trace.startToEndDiff > 10_000L)
    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo la posa in cima", 0, writesDuringFrames(30))
  }

  @Test
  fun `n11 grafico sotto la piega con reducedMotion nasce gia' intero senza animare`() {
    lateinit var scroll: ScrollState
    setHost(reducedMotion = true) {
      scroll = rememberScrollState()
      Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Spacer(Modifier.height(1000.dp))
        FluidBarChart(
          groups = barGroups,
          series = barSeries,
          modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("bar-reduced"),
        )
      }
    }
    advanceFrames(10)
    compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
    stepFrame()
    val trace = traceTagMotion("bar-reduced", frames = 25)
    println("n11 bar-reduced trace=$trace")
    assertEquals("con reducedMotion 0 fotogrammi di crescita", 0, trace.movingFrames)
    assertEquals("0 scritture a riposo con reducedMotion", 0, writesDuringFrames(20))
  }

  @Test
  fun `n11 grafico in LazyColumn anima la prima volta che entra e non ricresce al ritorno`() {
    val list = LazyListState()
    setHost {
      LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        item(key = "spacer-top") { Spacer(Modifier.height(1000.dp)) }
        item(key = "chart") {
          FluidBarChart(
            groups = barGroups,
            series = barSeries,
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("bar-lazy"),
          )
        }
        item(key = "spacer-bottom") { Spacer(Modifier.height(120.dp)) }
      }
    }
    advanceFrames(60)
    compose.runOnIdle { runBlocking { list.scrollToItem(1) } }
    stepFrame()
    val firstVisit = traceTagMotion("bar-lazy", frames = 45)
    println("n11 bar-lazy firstVisit=$firstVisit")
    assertTrue("prima comparsa in LazyColumn anima: $firstVisit", firstVisit.movingFrames >= 8)

    // Torna in cima (smonta il grafico), poi torna giu': gia' riprodotto, non ricresce.
    compose.runOnIdle { runBlocking { list.scrollToItem(0) } }
    advanceFrames(5)
    compose.runOnIdle { runBlocking { list.scrollToItem(1) } }
    stepFrame()
    val secondVisit = traceTagMotion("bar-lazy", frames = 25)
    println("n11 bar-lazy secondVisit=$secondVisit")
    assertEquals("al ritorno il grafico non deve ricrescere", 0, secondVisit.movingFrames)
  }
}
