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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBadge
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Notifications
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
 * R40-B4a · n. 2 · Il badge numerico ([FluidBadge] e badge in `FluidToolbar`) anima l'entrata
 * (`0 -> 3` / `null -> 3`) e l'uscita (`4 -> 0` / `4 -> null`) invece di apparire/sparire in 1 fotogramma,
 * continua a rotolare tra valori positivi (`3 -> 4`), lascia 0 fotogrammi e 0 semantica residua a `0`/`null`,
 * e rispetta `reducedMotion`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R40B4aBadgeAnimationUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before
  fun setUp() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.resetForTesting()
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
    assertEquals("PixelCopy regione badge", PixelCopy.SUCCESS, result)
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

  private data class StepTrace(val movingFrames: Int, val totalDiff: Long, val worstDiff: Long, val spanDiff: Long) {
    val worstRatio: Float get() = if (totalDiff == 0L) 1f else worstDiff.toFloat() / totalDiff.toFloat()
  }

  private fun traceBounds(bounds: Rect, frames: Int = 35, act: () -> Unit): StepTrace {
    val first = captureRegion(bounds)
    var prev = first
    compose.runOnUiThread(act)
    var moving = 0
    var total = 0L
    var worst = 0L
    repeat(frames) {
      stepFrame()
      val next = captureRegion(bounds)
      val d = diffScore(prev, next)
      if (d > 250L) {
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
    return StepTrace(moving, total, worst, span)
  }

  private fun setHost(reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(
        settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White)) {
            content()
          }
        }
      }
    }
    advanceFrames(10)
  }

  @Test
  fun `n2 FluidBadge anima entrata 0 a 3, rotola 3 a 4, anima uscita 4 a 0 e azzera semantica a riposo`() {
    var count by mutableIntStateOf(0)
    setHost {
      Box(
        modifier = Modifier.size(96.dp).testTag("badge-stage"),
        contentAlignment = Alignment.Center,
      ) {
        FluidBadge(
          count = count,
          color = Color(0xFFE53935),
          contentDescription = if (count > 0) "$count non lette" else null,
          modifier = Modifier.testTag("badge-node"),
        )
      }
    }

    val stage = compose.onNodeWithTag("badge-stage").fetchSemanticsNode().boundsInWindow
    // A count = 0 iniziale: nessuna semantica e 0 fotogrammi a riposo.
    assertEquals(0, compose.onAllNodesWithContentDescription("non lette", substring = true).fetchSemanticsNodes().size)
    assertEquals(0, writesDuringFrames(20))
    val emptySnapshot = captureRegion(stage)

    // 0 -> 3: entrata fluida su piu' fotogrammi.
    val enter = traceBounds(stage) { count = 3 }
    println("n2 FluidBadge 0->3 enter=$enter")
    assertTrue("entrata 0 -> 3 deve animare su piu' fotogrammi: $enter", enter.movingFrames >= 6)
    assertTrue("entrata 0 -> 3 senza scatto singolo (worst/total < 0.75): $enter", enter.worstRatio < 0.75f)
    assertEquals(1, compose.onAllNodesWithContentDescription("3 non lette").fetchSemanticsNodes().size)

    // 3 -> 4: continua a rotolare.
    val roll = traceBounds(stage, frames = 40) { count = 4 }
    println("n2 FluidBadge 3->4 roll=$roll")
    assertTrue("passaggio 3 -> 4 deve continuare a rotolare su piu' fotogrammi: $roll", roll.movingFrames >= 6)
    assertEquals(1, compose.onAllNodesWithContentDescription("4 non lette").fetchSemanticsNodes().size)

    // 4 -> 0: uscita fluida su piu' fotogrammi, poi smontato e 0 semantica residua.
    val exit = traceBounds(stage) { count = 0 }
    println("n2 FluidBadge 4->0 exit=$exit")
    assertTrue("uscita 4 -> 0 deve animare su piu' fotogrammi: $exit", exit.movingFrames >= 6)
    assertTrue("uscita 4 -> 0 senza sparizione in 1 fotogramma (worst/total < 0.75): $exit", exit.worstRatio < 0.75f)

    advanceFrames(10)
    val afterExitSnapshot = captureRegion(stage)
    assertEquals("dopo l'uscita il riquadro torna pulito come all'inizio", 0L, diffScore(emptySnapshot, afterExitSnapshot))
    emptySnapshot.recycle()
    afterExitSnapshot.recycle()
    assertEquals("nessuna semantica residua a count = 0", 0,
      compose.onAllNodesWithContentDescription("non lette", substring = true).fetchSemanticsNodes().size)
    assertEquals("nessun nodo badge montato a riposo a count = 0", 0,
      compose.onAllNodes(androidx.compose.ui.test.hasTestTag("badge-node"), useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals("0 fotogrammi/scritture a riposo dopo l'uscita", 0, writesDuringFrames(25))
  }

  @Test
  fun `n2 FluidScreen button badge anima null a 3, rotola 3 a 4 e anima 4 a null`() {
    var badge by mutableStateOf<Int?>(null)
    setHost {
      FluidScreen(
        title = "Posta",
        toolbar = {
          button(
            id = "notif",
            icon = FluidIcons.Notifications,
            label = "Notifiche",
            onClick = {},
            badge = badge,
          )
        },
      ) { }
    }

    val buttonBounds = compose.onNode(hasContentDescription("Notifiche")).fetchSemanticsNode().boundsInWindow
    assertNull("a badge null nessuno stateDescription",
      compose.onNode(hasContentDescription("Notifiche")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

    // null -> 3
    val enter = traceBounds(buttonBounds) { badge = 3 }
    println("n2 Toolbar badge null->3 enter=$enter")
    assertTrue("toolbar badge null -> 3 deve animare su piu' fotogrammi: $enter", enter.movingFrames >= 6)
    assertTrue("toolbar badge null -> 3 worst/total < 0.75: $enter", enter.worstRatio < 0.75f)
    assertEquals("3",
      compose.onNode(hasContentDescription("Notifiche")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

    // 3 -> 4
    val roll = traceBounds(buttonBounds, frames = 40) { badge = 4 }
    println("n2 Toolbar badge 3->4 roll=$roll")
    assertTrue("toolbar badge 3 -> 4 continua a rotolare: $roll", roll.movingFrames >= 5)

    // 4 -> null
    val exit = traceBounds(buttonBounds) { badge = null }
    println("n2 Toolbar badge 4->null exit=$exit")
    assertTrue("toolbar badge 4 -> null deve animare su piu' fotogrammi: $exit", exit.movingFrames >= 6)
    assertTrue("toolbar badge 4 -> null worst/total < 0.75: $exit", exit.worstRatio < 0.75f)
    assertNull("a badge null stateDescription rimosso",
      compose.onNode(hasContentDescription("Notifiche")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

    advanceFrames(10)
    assertEquals("0 scritture a riposo nella toolbar dopo uscita badge", 0, writesDuringFrames(25))
  }

  @Test
  fun `n2 FluidBadge rispetta reducedMotion senza fotogrammi di animazione`() {
    var count by mutableIntStateOf(0)
    setHost(reducedMotion = true) {
      Box(Modifier.size(96.dp).testTag("badge-reduced"), contentAlignment = Alignment.Center) {
        FluidBadge(count = count, color = Color(0xFFE53935), contentDescription = if (count > 0) "$count" else null)
      }
    }
    val stage = compose.onNodeWithTag("badge-reduced").fetchSemanticsNode().boundsInWindow
    val enter = traceBounds(stage, frames = 15) { count = 3 }
    val exit = traceBounds(stage, frames = 15) { count = 0 }
    println("n2 reduced enter=$enter exit=$exit")
    assertEquals("con reducedMotion 0 -> 3 cambia in 1 fotogramma", 1, enter.movingFrames)
    assertEquals("con reducedMotion 3 -> 0 sparisce in 1 fotogramma", 1, exit.movingFrames)
    assertEquals("0 scritture a riposo con reducedMotion", 0, writesDuringFrames(20))
  }

  @Test
  fun `n2 toggle rapido durante overshoot rientra esattamente a 1f e variante glass anima senza layer a riposo`() {
    var count by mutableIntStateOf(0)
    var glassCount by mutableIntStateOf(0)
    setHost {
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.White)) {
        Box(Modifier.size(96.dp).align(Alignment.TopStart).testTag("overshoot-stage"), contentAlignment = Alignment.Center) {
          FluidBadge(count = count, color = Color(0xFFE53935), contentDescription = if (count > 0) "$count" else null)
        }
        Box(Modifier.size(96.dp).align(Alignment.TopEnd).testTag("glass-stage"), contentAlignment = Alignment.Center) {
          FluidBadge(
            count = glassCount,
            color = Color(0xFFE53935),
            glass = true,
            backdrop = backdrop,
            contentDescription = if (glassCount > 0) "$glassCount" else null,
          )
        }
      }
    }

    val stage = compose.onNodeWithTag("overshoot-stage").fetchSemanticsNode().boundsInWindow
    // Riferimento a riposo completo a count = 5.
    compose.runOnUiThread { count = 5 }
    advanceFrames(45)
    val settledRef = captureRegion(stage)
    compose.runOnUiThread { count = 0 }
    advanceFrames(35)

    // 0 -> 5, avanza fino al picco di overshoot di FluidMotion.fluid() (~282 ms, frame 18, progress ~1.0315 > 1f),
    // poi toggle 0 -> 5 con 1 ms fra i due stati (ricompone e riavvia LaunchedEffect mentre progress e' ancora > 1f:
    // una guardia errata `< 1f` salta il rientro e congela il badge sopra scala 1f).
    compose.runOnUiThread { count = 5 }
    advanceFrames(18)
    compose.runOnUiThread { count = 0 }
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(1L)
    shadowOf(Looper.getMainLooper()).idle()
    compose.runOnUiThread { count = 5 }
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(1L)
    shadowOf(Looper.getMainLooper()).idle()
    advanceFrames(45)
    val afterOvershootToggle = captureRegion(stage)
    val settleDiff = diffScore(settledRef, afterOvershootToggle)
    settledRef.recycle()
    afterOvershootToggle.recycle()
    println("n2 overshoot toggle settleDiff=$settleDiff")
    assertEquals("dopo un toggle durante l'overshoot il badge deve posarsi esattamente identico a 1f", 0L, settleDiff)
    assertEquals("0 scritture a riposo dopo overshoot toggle", 0, writesDuringFrames(20))

    // Variante glass = true: 0 -> 3 anima su piu' fotogrammi, 3 -> 0 esce su piu' fotogrammi, 0 scritture a riposo.
    val glassStage = compose.onNodeWithTag("glass-stage").fetchSemanticsNode().boundsInWindow
    val glassEnter = traceBounds(glassStage) { glassCount = 3 }
    val glassExit = traceBounds(glassStage) { glassCount = 0 }
    println("n2 glass badge enter=$glassEnter exit=$glassExit")
    assertTrue("FluidBadge(glass=true) 0 -> 3 deve animare su piu' fotogrammi: $glassEnter", glassEnter.movingFrames >= 6)
    assertTrue("FluidBadge(glass=true) 3 -> 0 deve animare su piu' fotogrammi: $glassExit", glassExit.movingFrames >= 6)
    advanceFrames(10)
    assertEquals("0 scritture a riposo su FluidBadge(glass=true)", 0, writesDuringFrames(20))
  }
}
