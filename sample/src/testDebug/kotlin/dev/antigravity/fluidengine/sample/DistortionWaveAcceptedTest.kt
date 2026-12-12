@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import java.util.IdentityHashMap
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Una finestra può annullare il disegno dopo aver notificato la nuova posizione. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveAcceptedTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private val point = Offset(210f, 41f)
  private val host get() = ui.onNodeWithTag("host")
  private val time get() = ui.mainClock.currentTime
  private val requests = listOf("A", "B").associateWith { FocusRequester() }
  private val actions = mutableListOf<String>()
  private val cancels = mutableListOf<Long>()
  private val draws = mutableListOf<Pair<Int, Float>>()
  private var focused: String? = null
  private var compact by mutableStateOf(false)
  private var expanded by mutableStateOf(false)
  private var height = 0
  private var reject = false
  private var vetoes = 0
  private var crossing = false
  private var stop: (() -> Unit)? = null

  @Before fun guard() {
    var last = Long.MIN_VALUE
    var count = 0
    val sizes = IdentityHashMap<Any, Int>()
    val handle = Snapshot.registerApplyObserver { changes, _ ->
      synchronized(this) {
        if (time != last) {
          last = time
          count = 0
          sizes.clear()
        }
        check(++count < 1024)
        for (item in changes) {
          if (item !is MutableState<*> || Snapshot.withoutReadObservation { item.value } !is IntSize) continue
          val n = 1 + (sizes[item] ?: 0)
          sizes[item] = n
          check(n < 128)
        }
      }
    }
    stop = { handle.dispose() }
  }

  @After fun disarm() { stop?.invoke() }

  @Composable
  private fun face(name: String, fluid: Boolean) {
    val source = remember { MutableInteractionSource() }
    LaunchedEffect(source) {
      source.interactions.collect { if (it is PressInteraction.Cancel) cancels += time }
    }
    val tap: () -> Unit = { actions += name }
    val hold: () -> Unit = { actions += "long$name" }
    Column(Modifier.fillMaxWidth().background(if (name == "A") Color.Green else Color.Blue)) {
      val m = Modifier.fillMaxWidth().height(40.dp).testTag(name).focusRequester(requests.getValue(name))
        .onFocusChanged {
          if (it.isFocused) focused = name else if (focused == name) focused = null
        }.focusable()
      Box(
        if (fluid) m.fluidPressable(
          interactionSource = source, onClick = tap, onLongClick = hold, feedback = FluidPressFeedback.Expand,
        ) else m.combinedClickable(interactionSource = source, indication = null, onClick = tap, onLongClick = hold),
      )
      if (expanded) repeat(3) { Spacer(Modifier.height(40.dp)) }
      Spacer(Modifier.fillMaxWidth().height(40.dp).background(Color.Yellow))
    }
  }

  private fun mount(p: Float, fluid: Boolean = false) {
    ui.setContent {
      LookaheadScope {
        wave = rememberFluidDistortionWaveState()
        val view = LocalView.current
        DisposableEffect(view) {
          val tree = view.viewTreeObserver
          val listener = ViewTreeObserver.OnPreDrawListener {
            if (wave.progress == 0.25f) crossing = true
            if (reject && vetoes == 0) {
              vetoes++
              false
            } else true
          }
          tree.addOnPreDrawListener(listener)
          onDispose { if (tree.isAlive) tree.removeOnPreDrawListener(listener) }
        }
        Column(Modifier.width(300.dp).testTag("host")) {
          Box(
            Modifier.animateBounds(
              this@LookaheadScope, modifier = Modifier.height(if (compact) 80.dp else 200.dp),
              boundsTransform = { _, _ -> tween(300) },
            ),
          ) {
            val m = Modifier.fillMaxWidth().onSizeChanged { height = it.height }
              .drawBehind { draws += size.height.toInt() to wave.progress }
            FluidDistortionWave(wave, m, revealedContent = { face("B", fluid) }) { face("A", fluid) }
          }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    ui.runOnIdle { wave.seekTo(p) }
    ui.frames(5)
    ui.recordWaveFrame()
  }

  private fun veto(change: () -> Unit) {
    ui.runOnIdle {
      reject = true
      change()
      Snapshot.sendApplyNotifications()
    }
    ui.mainClock.advanceTimeByFrame()
    val looper = shadowOf(Looper.getMainLooper())
    var steps = 0
    while (vetoes == 0 && steps++ < 32) looper.runOneTask()
    assertEquals(1, vetoes)
  }

  private fun down() = host.performTouchInput { down(point) }
  private fun up() = host.performTouchInput { up() }

  private fun retained(name: String, focusOnly: Boolean) {
    val t = time
    if (!focusOnly) up()
    assertEquals(if (focusOnly) emptyList<String>() else listOf(name), actions)
    if (focusOnly) assertEquals(name, focused)
    assertTrue(cancels.isEmpty())
    actions.clear()
    ui.onNodeWithTag(name).performSemanticsAction(SemanticsActions.OnClick)
    host.performTouchInput { down(point); up() }
    assertEquals(listOf(name, name), actions)
    assertEquals(t, time)
  }

  private fun shrinking(p: Float, steps: Int, skipped: Int, drawn: Int, focusOnly: Boolean) {
    mount(p)
    ui.runOnIdle { compact = true }
    repeat(steps) { ui.frames(1); ui.waitForIdle() }
    if (focusOnly) ui.runOnIdle { assertTrue(requests.getValue("B").requestFocus()) } else down()
    ui.recordWaveFrame()
    draws.clear()
    veto { expanded = true }
    assertEquals(skipped, height)
    ui.frames(1)
    ui.waitForIdle()
    retained("B", focusOnly)
    ui.recordWaveFrame()
    assertEquals(drawn, height)
    assertTrue(draws.isNotEmpty() && draws.all { it.first == drawn })
  }

  @Test(timeout = 90_000) fun resizePress() = shrinking(0.325f, 7, 299, 267, false)
  @Test(timeout = 90_000) fun resizeFocus() = shrinking(0.3305f, 4, 382, 362, true)

  private fun stationary(name: String, fluid: Boolean) {
    val start = if (name == "A") 0.09f else 0.45f
    mount(start, fluid)
    down()
    draws.clear()
    veto { wave.seekTo(0.25f) }
    ui.runOnUiThread { wave.seekTo(start) }
    ui.frames(1)
    ui.waitForIdle()
    retained(name, false)
    assertTrue(draws.none { it.second == 0.25f })
  }

  @Test(timeout = 90_000) fun rejectedOnA() = stationary("A", false)
  @Test(timeout = 90_000) fun rejectedOnB() = stationary("B", true)

  private fun accepted(fluid: Boolean) {
    mount(0.45f, fluid)
    ui.runOnIdle { assertTrue(requests.getValue("B").requestFocus()) }
    down()
    val start = time
    ui.frames(30)
    draws.clear()
    ui.runOnIdle { wave.seekTo(0.25f) }
    Snapshot.sendApplyNotifications()
    ui.mainClock.advanceTimeByFrame()
    val looper = shadowOf(Looper.getMainLooper())
    var steps = 0
    while (!crossing && steps++ < 32) looper.runOneTask()
    assertTrue(crossing)
    ui.recordWaveFrame()
    assertEquals(start + 496, time)
    assertTrue(draws.any { it.second == 0.25f })
    // Tornare subito, senza letture dell’albero o attese di idle prima del prossimo tick.
    ui.runOnUiThread {
      wave.seekTo(0.45f)
      Snapshot.sendApplyNotifications()
    }
    ui.mainClock.advanceTimeByFrame()
    ui.waitForIdle()
    assertNull(focused)
    up()
    ui.frames(35)
    ui.waitForIdle()
    assertEquals(listOf(start + 496), cancels)
    assertTrue(actions.isEmpty())
  }

  @Test(timeout = 90_000) fun coveredForOneDraw() = accepted(false)
  @Test(timeout = 90_000) fun coveredForOneDrawExpand() = accepted(true)
}

// Robolectric può eseguire il pre-disegno senza disegnare la finestra. Registriamo il contenuto
// con lo stesso orologio, senza un secondo tick né un altro giro della coda di Compose.
internal fun F8p149ComposeRule.recordWaveFrame() = runOnUiThread {
  val root = activity.window.decorView
  val node = RenderNode("wave").apply { setPosition(0, 0, root.width, root.height) }
  val canvas = node.beginRecording()
  try { root.draw(canvas) } finally { node.endRecording() }
}
