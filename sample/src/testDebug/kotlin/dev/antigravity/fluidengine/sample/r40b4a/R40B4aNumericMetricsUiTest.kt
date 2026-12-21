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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNumericText
import dev.antigravity.fluidengine.ui.fluid.FluidNumericTextCore
import dev.antigravity.fluidengine.ui.fluid.FluidNumericTextDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidRowValue
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
 * R40-B4a · E7 · Numeri fluidi in [FluidMetricTile] e [FluidRowValue]:
 * - le quantita' numeriche ("12" -> "48", "12,5%" -> "18,9%", "3,4 GB" -> "5,2 GB") scorrono su piu' fotogrammi;
 * - orari ("14:30" -> "14:31"), date ("21/12/2026" -> "22/12/2026"), versioni ("v4.0.0" -> "v4.1.0") e testo
 *   ("Attivo" -> "Spento") restano `Text` statici (1 fotogramma, 0 roll);
 * - 0 fotogrammi a riposo e rispetto di `reducedMotion`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R40B4aNumericMetricsUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before
  fun setUp() {
    compose.mainClock.autoAdvance = false
    FluidNumericTextDiagnostics.rolls = 0
    FluidNumericTextDiagnostics.jumps = 0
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
    assertEquals("PixelCopy regione metrica", PixelCopy.SUCCESS, result)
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

  private data class StepTrace(val movingFrames: Int, val totalDiff: Long, val worstDiff: Long) {
    val worstRatio: Float get() = if (totalDiff == 0L) 1f else worstDiff.toFloat() / totalDiff.toFloat()
  }

  private fun traceChange(tag: String, frames: Int = 45, act: () -> Unit): StepTrace {
    val bounds = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    var prev = captureRegion(bounds)
    compose.runOnUiThread(act)
    var moving = 0
    var total = 0L
    var worst = 0L
    repeat(frames) {
      stepFrame()
      val next = captureRegion(bounds)
      val d = diffScore(prev, next)
      if (d > 200L) {
        moving++
        total += d
        if (d > worst) worst = d
      }
      prev.recycle()
      prev = next
    }
    prev.recycle()
    return StepTrace(moving, total, worst)
  }

  private fun countNonWhitePixels(bitmap: Bitmap): Int {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var count = 0
    for (c in pixels) {
      val r = c shr 16 and 0xFF
      val g = c shr 8 and 0xFF
      val b = c and 0xFF
      if (r < 250 || g < 250 || b < 250) count++
    }
    return count
  }

  private fun setHost(
    reducedMotion: Boolean = false,
    fontScale: Float? = null,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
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
          LocalLayoutDirection provides layoutDirection,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
            content()
          }
        }
      }
    }
    advanceFrames(12)
  }

  @Test
  fun `E7 FluidMetricTile anima le quantita' numeriche su piu' fotogrammi e mantiene semantica Text`() {
    var value by mutableStateOf("12")
    setHost {
      FluidMetricTile(
        label = "Messaggi",
        value = value,
        modifier = Modifier.width(220.dp).testTag("metric-tile"),
      )
    }

    compose.onNodeWithText("12").assertExists()
    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val trace = traceChange("metric-tile") { value = "48" }
    println("E7 FluidMetricTile 12->48 trace=$trace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertTrue("FluidMetricTile deve animare 12 -> 48 su piu' fotogrammi: $trace", trace.movingFrames >= 8)
    assertTrue("nessun salto secco in 1 fotogramma (worst/total < 0.75): $trace", trace.worstRatio < 0.75f)
    assertTrue("FluidNumericText deve aver registrato un roll", FluidNumericTextDiagnostics.rolls > rollsBefore)
    compose.onNodeWithText("48").assertExists()

    // A riposo: 0 scritture.
    advanceFrames(15)
    assertEquals("0 scritture a riposo su FluidMetricTile", 0, writesDuringFrames(30))
  }

  @Test
  fun `E7 FluidRowValue anima le quantita' numeriche su piu' fotogrammi`() {
    var text by mutableStateOf("12")
    setHost {
      Box(Modifier.width(180.dp).padding(8.dp).testTag("row-value-box")) {
        FluidRowValue(text = text)
      }
    }

    compose.onNodeWithText("12").assertExists()
    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val trace = traceChange("row-value-box") { text = "48" }
    println("E7 FluidRowValue 12->48 trace=$trace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertTrue("FluidRowValue deve animare 12 -> 48 su piu' fotogrammi: $trace", trace.movingFrames >= 8)
    assertTrue("nessun salto secco in 1 fotogramma (worst/total < 0.75): $trace", trace.worstRatio < 0.75f)
    assertTrue("FluidNumericText deve aver registrato un roll", FluidNumericTextDiagnostics.rolls > rollsBefore)
    compose.onNodeWithText("48").assertExists()

    advanceFrames(15)
    assertEquals("0 scritture a riposo su FluidRowValue", 0, writesDuringFrames(30))
  }

  @Test
  fun `E7 orari e testo generico restano statici senza animazione numerica`() {
    var tileValue by mutableStateOf("14:30")
    var rowValue by mutableStateOf("Attivo")
    setHost {
      Column {
        FluidMetricTile(
          label = "Prossimo avviso",
          value = tileValue,
          modifier = Modifier.width(220.dp).testTag("tile-static"),
        )
        Box(Modifier.width(180.dp).padding(8.dp).testTag("row-static")) {
          FluidRowValue(text = rowValue)
        }
      }
    }

    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val timeTrace = traceChange("tile-static", frames = 20) { tileValue = "14:31" }
    val wordTrace = traceChange("row-static", frames = 20) { rowValue = "Spento" }
    println("E7 static time=$timeTrace word=$wordTrace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertEquals("orario 14:30 -> 14:31 deve cambiare in 1 solo fotogramma", 1, timeTrace.movingFrames)
    assertEquals("testo Attivo -> Spento deve cambiare in 1 solo fotogramma", 1, wordTrace.movingFrames)
    assertEquals("nessun roll FluidNumericText per orari o testo", rollsBefore, FluidNumericTextDiagnostics.rolls)
    assertEquals("0 scritture a riposo", 0, writesDuringFrames(25))
  }

  @Test
  fun `E7 FluidMetricTile 160dp al 200 percento va a capo senza sbordare nel padding ne' mozzarsi`() {
    setHost(fontScale = 2f) {
      Column {
        FluidMetricTile(
          label = "Totale",
          value = "1.240,50 €",
          modifier = Modifier.width(160.dp).testTag("tile-200"),
        )
        // Confronto di riferimento con valore corto (1 riga)
        FluidMetricTile(
          label = "Corto",
          value = "12",
          modifier = Modifier.width(160.dp).testTag("tile-short-200"),
        )
      }
    }

    val tileNode = compose.onNodeWithTag("tile-200", useUnmergedTree = true).fetchSemanticsNode()
    val shortNode = compose.onNodeWithTag("tile-short-200", useUnmergedTree = true).fetchSemanticsNode()
    val valueNode = compose.onNodeWithText("1.240,50 €", useUnmergedTree = true).fetchSemanticsNode()
    val tileBounds = tileNode.boundsInWindow
    val valueBounds = valueNode.boundsInWindow
    println("E7 tile-200 tile=$tileBounds value=$valueBounds shortH=${shortNode.boundsInWindow.height}")

    // 16dp padding su entrambi i lati -> il valore deve restare dentro i limiti della card e andare a capo (>= 2 righe).
    assertTrue("il valore in FluidMetricTile al 200% deve restare nei limiti della card: value=$valueBounds tile=$tileBounds",
      valueBounds.right <= tileBounds.right - 20f && valueBounds.left >= tileBounds.left + 20f)
    assertTrue("1.240,50 € in 160dp al 200% deve andare a capo su piu' righe (tileH=${tileBounds.height} vs shortH=${shortNode.boundsInWindow.height})",
      tileBounds.height > shortNode.boundsInWindow.height + 30f)

    // Verifica pixel nel padding destro (12dp interni al bordo destro) della tile: 0 pixel di testo sbordato.
    val padRightRect = Rect(tileBounds.right - 24f, valueBounds.top, tileBounds.right - 4f, valueBounds.bottom)
    val padShot = captureRegion(padRightRect)
    val baseShot = captureRegion(Rect(tileBounds.right - 24f, tileBounds.top + 4f, tileBounds.right - 4f, tileBounds.top + 16f))
    val baseColor = baseShot.getPixel(0, 0)
    var spillPixels = 0
    for (y in 0 until padShot.height) {
      for (x in 0 until padShot.width) {
        val c = padShot.getPixel(x, y)
        val delta = abs((c shr 16 and 0xFF) - (baseColor shr 16 and 0xFF)) +
          abs((c shr 8 and 0xFF) - (baseColor shr 8 and 0xFF)) +
          abs((c and 0xFF) - (baseColor and 0xFF))
        if (delta > 30) spillPixels++
      }
    }
    padShot.recycle()
    baseShot.recycle()
    assertEquals("0 pixel di testo sbordati nel padding destro di FluidMetricTile", 0, spillPixels)
    assertEquals("0 scritture a riposo al 200%", 0, writesDuringFrames(20))
  }

  @Test
  fun `E7 FluidRowValue 90dp al 200 percento e FluidNumericText stretto non dipingono sul fratello adiacente`() {
    setHost(fontScale = 2f) {
      Column {
        Row {
          Box(Modifier.width(90.dp).testTag("row-narrow")) {
            FluidRowValue("1.240,50 €")
          }
          // Senza sfondo opaco sopra il fratello: qualsiasi sbordo di FluidRowValue diventa visibile qui.
          Box(Modifier.width(120.dp).height(70.dp).testTag("row-sibling"))
        }
        Row {
          Box(Modifier.width(60.dp)) {
            FluidNumericText(text = "1.240,50 €", value = 1240.5)
          }
          Box(Modifier.width(120.dp).height(70.dp).testTag("direct-sibling"))
        }
      }
    }

    val rowSibling = captureRegion(compose.onNodeWithTag("row-sibling").fetchSemanticsNode().boundsInWindow)
    val rowSpill = countNonWhitePixels(rowSibling)
    rowSibling.recycle()

    val directSibling = captureRegion(compose.onNodeWithTag("direct-sibling").fetchSemanticsNode().boundsInWindow)
    val directSpill = countNonWhitePixels(directSibling)
    directSibling.recycle()

    val rowValueBounds = compose.onNodeWithText("1.240,50 €", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val containerBounds = compose.onNodeWithTag("row-narrow").fetchSemanticsNode().boundsInWindow
    println("E7 90dp-200 rowSpill=$rowSpill directSpill=$directSpill value=$rowValueBounds box=$containerBounds")
    assertTrue("FluidRowValue deve rispettare maxWidth del contenitore: $rowValueBounds vs $containerBounds",
      rowValueBounds.width <= containerBounds.width + 1f)
    assertEquals("FluidRowValue non deve dipingere nemmeno 1 pixel sopra il fratello adiacente", 0, rowSpill)
    assertEquals("FluidNumericText non deve dipingere nemmeno 1 pixel sopra il fratello adiacente", 0, directSpill)
  }

  @Test
  fun `E7 FluidNumericText espone FirstBaseline e LastBaseline per alignByBaseline in FluidRowValue`() {
    var numericFirst = AlignmentLine.Unspecified
    var numericLast = AlignmentLine.Unspecified
    var textFirst = AlignmentLine.Unspecified
    var textLast = AlignmentLine.Unspecified
    setHost {
      Column {
        Row {
          Text("Etichetta", Modifier.alignByBaseline().testTag("lbl-num"))
          FluidRowValue(
            text = "42",
            modifier = Modifier
              .alignByBaseline()
              .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                numericFirst = p[FirstBaseline]
                numericLast = p[LastBaseline]
                layout(p.width, p.height) { p.place(0, 0) }
              }
              .testTag("val-num"),
          )
        }
        Row {
          Text("Etichetta", Modifier.alignByBaseline().testTag("lbl-txt"))
          FluidRowValue(
            text = "Attivo",
            modifier = Modifier
              .alignByBaseline()
              .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                textFirst = p[FirstBaseline]
                textLast = p[LastBaseline]
                layout(p.width, p.height) { p.place(0, 0) }
              }
              .testTag("val-txt"),
          )
        }
      }
    }

    println("E7 baselines numeric=($numericFirst,$numericLast) text=($textFirst,$textLast)")
    assertNotEquals("FluidRowValue numerico deve esporre FirstBaseline", AlignmentLine.Unspecified, numericFirst)
    assertNotEquals("FluidRowValue numerico deve esporre LastBaseline", AlignmentLine.Unspecified, numericLast)
    assertTrue("FirstBaseline di FluidRowValue numerico deve coincidere con Text entro 2 px",
      abs(numericFirst - textFirst) <= 2)
  }

  @Test
  fun `E7 reducedMotion e RTL in FluidMetricTile e FluidRowValue senza sbordi e 0 scritture a riposo`() {
    var tileVal by mutableStateOf("12")
    var rowVal by mutableStateOf("1.240,50 €")
    setHost(reducedMotion = true, fontScale = 2f, layoutDirection = LayoutDirection.Rtl) {
      Column {
        FluidMetricTile(
          label = "Saldo",
          value = tileVal,
          modifier = Modifier.width(160.dp).testTag("rtl-tile"),
        )
        Row {
          Box(Modifier.width(90.dp).testTag("rtl-row-box")) {
            FluidRowValue(rowVal)
          }
          Box(Modifier.width(120.dp).height(70.dp).testTag("rtl-sibling"))
        }
      }
    }

    // In RTL con 90dp al 200%: nessun pixel sbordato sul fratello adiacente (che in RTL sta a sinistra!).
    val rtlSiblingShot = captureRegion(compose.onNodeWithTag("rtl-sibling").fetchSemanticsNode().boundsInWindow)
    val rtlSpill = countNonWhitePixels(rtlSiblingShot)
    rtlSiblingShot.recycle()
    assertEquals("in RTL FluidRowValue non deve sbordare sul fratello adiacente", 0, rtlSpill)

    // In reducedMotion il cambio di valore si assesta in dissolvenza breve e torna a 0 scritture a riposo.
    compose.runOnUiThread {
      tileVal = "1.240,50 €"
      rowVal = "48"
    }
    advanceFrames(25)
    compose.onNodeWithText("1.240,50 €").assertExists()
    compose.onNodeWithText("48").assertExists()
    assertEquals("0 scritture a riposo in reducedMotion + RTL", 0, writesDuringFrames(25))
  }

  @Test
  fun `E7 transizione dinamica overflow verso fit e viceversa senza salti di larghezza ne' riapparizioni`() {
    var rowVal by mutableStateOf("1.240,50 €")
    setHost(fontScale = 2f) {
      Row {
        Box(Modifier.width(90.dp).testTag("dyn-box")) {
          FluidRowValue(text = rowVal, modifier = Modifier.testTag("dyn-val"))
        }
        Box(Modifier.width(120.dp).height(70.dp).testTag("dyn-sibling"))
      }
    }

    val boxBounds = compose.onNodeWithTag("dyn-box").fetchSemanticsNode().boundsInWindow
    val siblingBounds = compose.onNodeWithTag("dyn-sibling").fetchSemanticsNode().boundsInWindow

    // Passaggio overflow ("1.240,50 €") -> fit ("48"): larghezza deve restare costante su tutti i 45 fotogrammi.
    compose.runOnUiThread { rowVal = "48" }
    stepFrame()
    val firstFitWidth = compose.onNodeWithTag("dyn-val", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow.width
    val firstFitShot = captureRegion(boxBounds)
    var maxWidthJump = 0f
    var maxPixelDelta = 0L
    var maxSpill = 0
    repeat(44) {
      stepFrame()
      val w = compose.onNodeWithTag("dyn-val", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow.width
      val jump = abs(w - firstFitWidth)
      if (jump > maxWidthJump) maxWidthJump = jump
      val shot = captureRegion(boxBounds)
      val delta = diffScore(firstFitShot, shot)
      if (delta > maxPixelDelta) maxPixelDelta = delta
      shot.recycle()
      val sib = captureRegion(siblingBounds)
      val spill = countNonWhitePixels(sib)
      if (spill > maxSpill) maxSpill = spill
      sib.recycle()
    }
    firstFitShot.recycle()
    println("E7 overflow->fit firstW=$firstFitWidth maxWidthJump=$maxWidthJump maxPixelDelta=$maxPixelDelta maxSpill=$maxSpill")
    assertEquals("nessun salto di larghezza durante overflow -> fit", 0f, maxWidthJump, 0.5f)
    assertEquals("nessuna riapparizione del testo vecchio durante overflow -> fit", 0L, maxPixelDelta)
    assertEquals("0 pixel sbordati sul fratello durante overflow -> fit", 0, maxSpill)

    // Passaggio inverso fit ("48") -> overflow ("1.240,50 €"): sempre dentro 90dp, 0 sbordi e 0 salti.
    compose.runOnUiThread { rowVal = "1.240,50 €" }
    stepFrame()
    val firstOverflowWidth = compose.onNodeWithTag("dyn-val", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow.width
    var maxOverflowJump = 0f
    var maxOverflowSpill = 0
    repeat(44) {
      stepFrame()
      val w = compose.onNodeWithTag("dyn-val", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow.width
      assertTrue("larghezza entro 90dp durante fit -> overflow: $w vs ${boxBounds.width}", w <= boxBounds.width + 1f)
      val jump = abs(w - firstOverflowWidth)
      if (jump > maxOverflowJump) maxOverflowJump = jump
      val sib = captureRegion(siblingBounds)
      val spill = countNonWhitePixels(sib)
      if (spill > maxOverflowSpill) maxOverflowSpill = spill
      sib.recycle()
    }
    println("E7 fit->overflow firstW=$firstOverflowWidth maxJump=$maxOverflowJump maxSpill=$maxOverflowSpill")
    assertEquals("nessun salto di larghezza durante fit -> overflow", 0f, maxOverflowJump, 0.5f)
    assertEquals("0 pixel sbordati sul fratello durante fit -> overflow", 0, maxOverflowSpill)
  }

  @Test
  fun `E7 cambio dinamico fontScale 1_5 a 2_0 invalida cache overflow e aggiorna altezza FluidMetricTile`() {
    var dynamicScale by mutableFloatStateOf(1.5f)
    var showFresh by mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      val base = LocalDensity.current
      FluidTheme(
        settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
          Column {
            CompositionLocalProvider(LocalDensity provides Density(base.density, dynamicScale)) {
              FluidMetricTile(
                label = "Dinamico",
                value = "1.240,50 €",
                modifier = Modifier.width(120.dp).testTag("tile-dyn-scale"),
              )
            }
            if (showFresh) {
              CompositionLocalProvider(LocalDensity provides Density(base.density, 2.0f)) {
                FluidMetricTile(
                  label = "Dinamico",
                  value = "1.240,50 €",
                  modifier = Modifier.width(120.dp).testTag("tile-fresh-scale"),
                )
              }
            }
          }
        }
      }
    }
    advanceFrames(10)
    val heightAt15 = compose.onNodeWithTag("tile-dyn-scale").fetchSemanticsNode().boundsInWindow.height

    compose.runOnUiThread {
      dynamicScale = 2.0f
      showFresh = true
    }
    // Lascia completare `animateContentSize(FluidMotion.intSize())` su FluidMetricTile (~550 ms).
    advanceFrames(50)

    val heightAt20 = compose.onNodeWithTag("tile-dyn-scale").fetchSemanticsNode().boundsInWindow.height
    val freshHeightAt20 = compose.onNodeWithTag("tile-fresh-scale").fetchSemanticsNode().boundsInWindow.height
    println("E7 fontScale 1.5->2.0 h15=$heightAt15 h20=$heightAt20 fresh20=$freshHeightAt20")
    assertTrue("al passaggio 1.5x -> 2.0x la tile deve crescere davvero", heightAt20 > heightAt15 + 40f)
    assertEquals("la tile aggiornata dinamicamente a 2.0x deve avere la stessa altezza di quella fresca", freshHeightAt20, heightAt20, 1.5f)
  }

  @Test
  fun `E7 minIntrinsicWidth con softWrapOnOverflow coincide con Text dentro Column IntrinsicSize Min`() {
    setHost(fontScale = 2f) {
      val style = MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
      )
      Column {
        Column(Modifier.width(IntrinsicSize.Min).testTag("intrinsic-numeric")) {
          FluidNumericTextCore(
            text = "1.240,50 €",
            value = 1240.5,
            style = style,
            softWrapOnOverflow = true,
            maxLinesOnOverflow = Int.MAX_VALUE,
            overflow = TextOverflow.Clip,
          )
        }
        Column(Modifier.width(IntrinsicSize.Min).testTag("intrinsic-text")) {
          Text(text = "1.240,50 €", style = style)
        }
      }
    }

    val numericWidth = compose.onNodeWithTag("intrinsic-numeric").fetchSemanticsNode().boundsInWindow.width
    val textWidth = compose.onNodeWithTag("intrinsic-text").fetchSemanticsNode().boundsInWindow.width
    println("E7 IntrinsicSize.Min numericW=$numericWidth textW=$textWidth")
    assertEquals("minIntrinsicWidth con softWrapOnOverflow=true deve coincidere con Text", textWidth, numericWidth, 2f)
  }
}
