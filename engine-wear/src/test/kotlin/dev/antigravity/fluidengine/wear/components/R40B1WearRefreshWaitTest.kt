package dev.antigravity.fluidengine.wear.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderNode
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.InternalComposeApi
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
/**
 * R40-B1 · n. 13 (`engine-wear`) · L'arco fra il gesto e la conferma dell'app, e in modalita' ambiente. Il banco (orologio
 * di fotogrammi e immagine della fascia in alto) e' quello di `R40B1WearRefreshAnimationTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(InternalComposeTracingApi::class, InternalComposeApi::class, ExperimentalComposeRuntimeApi::class)
class R40B1WearRefreshWaitTest {

  private fun runScenario(
    policyScale: Float = 1f,
    systemScale: Float = 1f,
    ambient: Boolean = false,
    refreshFromBezel: Boolean = false,
    onRefreshRequested: (Harness.() -> Unit)? = null,
    body: Harness.() -> Unit,
  ) {
    val clock = BroadcastFrameClock()
    val scale = object : MotionDurationScale {
      var factor by mutableFloatStateOf(systemScale)
      override val scaleFactor: Float get() = factor
    }
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock + scale)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    val main = shadowOf(Looper.getMainLooper())
    val display = RenderNode("wear-refresh")
    try {
      val activity = controller.setup().get()
      val harness = Harness(clock, main, display, activity, policyScale)
      val content = ComposeView(activity)
      content.setParentCompositionContext(recomposer)
      content.setContent {
        FluidWearTheme {
          FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = harness.policyScale)) {
            SideEffect { harness.compositions++ }
            val listState = rememberTransformingLazyColumnState()
            val focus = remember { FocusRequester() }
            val refresh = rememberWearRefresh(
              state = listState,
              onRefresh = {
                harness.refreshCalls++
                onRefreshRequested?.invoke(harness)
              },
              refreshing = harness.refreshing,
              refreshFromBezel = refreshFromBezel,
            )
            if (refreshFromBezel) {
              LaunchedEffect(focus) { focus.requestFocus() }
            }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
              TransformingLazyColumn(
                state = listState,
                modifier = Modifier
                  .fillMaxSize()
                  .then(refresh.modifier)
                  .then(if (refreshFromBezel) Modifier.focusRequester(focus).focusable() else Modifier),
              ) {
                items(12) { Box(Modifier.fillMaxWidth().height(40.dp)) }
              }
              CompositionLocalProvider(LocalFluidWearAmbient provides FluidAmbientState.preview(ambient || harness.dimmed)) {
                refresh.Indicator()
              }
            }
          }
        }
      }
      activity.setContentView(content)
      // ScreenScaffold di Wear tiene lo ScrollIndicator visibile per ~1,5-2,5 s e poi lo dissolve:
      // superiamo il ritardo di auto-hide prima di iniziare le misure di riposo reale.
      repeat(180) { harness.tick(draw = false) }
      var settle = 0
      while (clock.hasAwaiters && settle < 120) {
        harness.tick(draw = false)
        settle++
      }
      harness.tick()
      harness.body()
      content.disposeComposition()
    } finally {
      display.discardDisplayList()
      controller.close()
      recomposer.cancel()
      scope.cancel()
      main.idle()
    }
  }

  private class Harness(
    val clock: BroadcastFrameClock,
    private val main: org.robolectric.shadows.ShadowLooper,
    private val display: RenderNode,
    private val activity: ComponentActivity,
    val policyScale: Float,
  ) {
    var refreshing by mutableStateOf(false)
    var dimmed by mutableStateOf(false)
    var refreshCalls = 0
    var compositions = 0
    private var now = 1_000_000_000L
    private val stepNs = 16_666_667L
    private var downTimeMs = 1_000L
    private var eventTimeMs = 1_000L

    fun pullDownAndRelease(during: () -> Unit = {}) {
      val w = activity.window.decorView.width.toFloat()
      val h = activity.window.decorView.height.toFloat()
      val cx = w * 0.5f
      val startY = h * 0.22f
      val endY = h * 0.85f
      downTimeMs = eventTimeMs
      val down = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_DOWN, cx, startY, 0)
      try { activity.window.decorView.dispatchTouchEvent(down) } finally { down.recycle() }
      tick()
      for (i in 1..8) {
        eventTimeMs += 16L
        val y = startY + (endY - startY) * (i / 8f)
        val move = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_MOVE, cx, y, 0)
        try { activity.window.decorView.dispatchTouchEvent(move) } finally { move.recycle() }
        tick()
      }
      eventTimeMs += 16L
      during()
      val up = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_UP, cx, endY, 0)
      try { activity.window.decorView.dispatchTouchEvent(up) } finally { up.recycle() }
      tick()
    }

    fun bezelDetent(amount: Float = 1f) {
      eventTimeMs += 16L
      val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
      val coords = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, amount) })
      val event = MotionEvent.obtain(
        eventTimeMs, eventTimeMs, MotionEvent.ACTION_SCROLL, 1, props, coords,
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0,
      )
      try { activity.dispatchGenericMotionEvent(event) } finally { event.recycle() }
      tick()
    }

    fun triggerBezelRefresh() {
      repeat(3) { bezelDetent(1f) }
      // Supera RotaryReleaseMillis (220 ms ≈ 14 tick).
      repeat(16) { tick() }
    }

    fun tick(draw: Boolean = true) {
      now += stepNs
      Snapshot.sendApplyNotifications()
      main.idleFor(Duration.ofNanos(stepNs))
      Snapshot.sendApplyNotifications()
      main.idle()
      clock.sendFrame(now)
      Snapshot.sendApplyNotifications()
      if (draw) {
        val decor = activity.window.decorView
        display.setPosition(0, 0, decor.width, decor.height)
        val canvas = display.beginRecording()
        try { decor.draw(canvas) } finally { display.endRecording() }
      }
    }

    val window get() = activity.window

    fun capture(): Bitmap = FluidWearCapture.round(activity.window)

    fun topArcInk(baseline: Bitmap): Double {
      val current = capture()
      return try {
        val d = current.width
        var sum = 0.0
        for (y in 0 until d / 6) {
          for (x in d / 4 until 3 * d / 4) {
            val a = baseline.getPixel(x, y)
            val b = current.getPixel(x, y)
            if (a != b) {
              sum += abs(AndroidColor.red(b) - AndroidColor.red(a)) +
                abs(AndroidColor.green(b) - AndroidColor.green(a)) +
                abs(AndroidColor.blue(b) - AndroidColor.blue(a))
            }
          }
        }
        sum / (255.0 * 3.0)
      } finally {
        current.recycle()
      }
    }
  }

  /** Salva una striscia di ritagli della meta' alta, uno per istante, per guardare l'animazione. */
  private fun Harness.strip(name: String, frames: List<Bitmap>) {
    val cell = frames.first()
    val sheet = Bitmap.createBitmap(cell.width * frames.size, cell.height / 2, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(sheet)
    frames.forEachIndexed { index, frame -> canvas.drawBitmap(frame, index * cell.width.toFloat(), 0f, null); frame.recycle() }
    val file = java.io.File("build/r40b1-strisce/orologio-$name.png").apply { parentFile?.mkdirs() }
    file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    sheet.recycle()
  }

  @Test fun `in ambiente l arco e pieno dal primo fotogramma e non chiede fotogrammi`() = runScenario(ambient = true) {
    val base = capture()
    refreshing = true
    val samples = List(12) { tick(); topArcInk(base) to clock.hasAwaiters }
    assertTrue("pieno dal primo fotogramma: $samples", samples.first().first > 1_500.0)
    assertTrue("sempre uguale: $samples", samples.all { it.first == samples.first().first })
    assertTrue("nessun fotogramma chiesto: $samples", samples.drop(1).none { it.second })
    refreshing = false
    repeat(3) { tick() }
    assertEquals("spento subito", 0.0, topArcInk(base), 0.01)
    assertFalse(clock.hasAwaiters)
    base.recycle()
  }

  @Test fun `l arco resta pieno dal rilascio del dito alla conferma tardiva`() = waitForConfirmation(bezel = false)

  @Test fun `l arco resta pieno dalla ghiera alla conferma tardiva`() = waitForConfirmation(bezel = true)

  private fun waitForConfirmation(bezel: Boolean) = runScenario(refreshFromBezel = bezel) {
    val name = if (bezel) "ghiera" else "dito"
    val base = capture()
    val frames = mutableListOf(capture())
    if (bezel) {
      repeat(3) { bezelDetent(); frames += capture() }
      repeat(16) { tick() }
    } else {
      pullDownAndRelease { frames += capture() }
    }
    assertEquals(1, refreshCalls)
    // A tempo e non a tick: anche le immagini fanno avanzare l'orologio di sistema.
    val started = android.os.SystemClock.uptimeMillis()
    val waiting = mutableListOf<Double>()
    while (android.os.SystemClock.uptimeMillis() - started < 800) {
      if (waiting.size % 12 == 0) frames += capture()
      tick()
      waiting += topArcInk(base)
    }
    assertTrue("$name: l'arco non sparisce in attesa: $waiting", waiting.all { it > 1_500.0 })
    assertFalse("$name: in attesa nessun fotogramma", clock.hasAwaiters)
    refreshing = true
    val confirmed = List(20) { tick(); topArcInk(base) }
    frames += capture()
    assertTrue("$name: nemmeno alla conferma: $confirmed", confirmed.all { it > 1_500.0 })
    assertFalse(clock.hasAwaiters)
    refreshing = false
    repeat(60) {
      tick()
      if (it in listOf(2, 5, 8, 11)) frames += capture()
    }
    frames += capture()
    assertEquals(0.0, topArcInk(base), 0.01)
    assertFalse(clock.hasAwaiters)
    strip(name, frames)
    base.recycle()
  }

  @Test fun `durante l attesa un secondo gesto non chiede di nuovo e un tocco non spegne l arco`() = runScenario {
    val base = capture()
    pullDownAndRelease()
    repeat(10) { tick() }
    pullDownAndRelease()
    repeat(5) { tick() }
    assertEquals(1, refreshCalls)
    assertTrue("l'arco c'e' ancora: ${topArcInk(base)}", topArcInk(base) > 1_500.0)
    repeat(90) { tick() }
    assertEquals("mai confermato: si spegne", 0.0, topArcInk(base), 0.01)
    assertFalse(clock.hasAwaiters)
    pullDownAndRelease()
    assertEquals("e il gesto torna", 2, refreshCalls)
    base.recycle()
  }

  // Giro 5 · dalla seconda revisione -------------------------------------------------------------------------------------

  @Test fun `l app che parte col dito giu tiene l arco pieno dal primo disegno`() = runScenario {
    val base = capture()
    val samples = mutableListOf<Double>()
    pullDownAndRelease {
      samples += topArcInk(base)
      refreshing = true
      repeat(15) { tick(); samples += topArcInk(base) }
    }
    repeat(20) { tick(); samples += topArcInk(base) }
    assertEquals("nessuna richiesta doppia", 0, refreshCalls)
    assertTrue("l'arco non scende mai: $samples", samples.first() > 1_500.0 && samples.all { it >= samples.first() - 1.0 })
    refreshing = false
    repeat(40) { tick() }
    assertEquals(0.0, topArcInk(base), 0.01)
    base.recycle()
  }

  @Test fun `l app che parte a ghiera girata a meta non fa sparire l arco`() = runScenario(refreshFromBezel = true) {
    val base = capture()
    bezelDetent()
    repeat(8) { tick() }
    val before = topArcInk(base)
    refreshing = true
    val samples = List(20) { tick(); topArcInk(base) }
    assertTrue("l'arco non scende sotto $before: $samples", before > 0.0 && samples.all { it >= before - 1.0 })
    assertEquals(0, refreshCalls)
    base.recycle()
  }

  private fun Harness.refreshAction(): CustomAccessibilityAction {
    val found = mutableListOf<CustomAccessibilityAction>()
    fun walk(view: View) {
      if (view is RootForTest) view.semanticsOwner.getAllSemanticsNodes(false).forEach { node ->
        if (SemanticsActions.CustomActions in node.config) found += node.config[SemanticsActions.CustomActions]
      }
      if (view is ViewGroup) repeat(view.childCount) { walk(view.getChildAt(it)) }
    }
    walk(window.decorView)
    return found.single()
  }

  @Test fun `due azioni di accessibilita durante l attesa chiedono una volta sola e l arco entra sfumando`() = runScenario {
    val base = capture()
    refreshAction().action()
    val enter = List(20) { tick(); topArcInk(base) }
    refreshAction().action()
    pullDownAndRelease()
    assertEquals("una richiesta in attesa vale per tutte le strade", 1, refreshCalls)
    assertTrue("l'attesa si vede: $enter", enter.last() > 1_500.0)
    assertTrue("entra sfumando, non c'era niente prima: $enter", enter.count { it > 1.0 && it < enter.last() * 0.9 } >= 3)
    repeat(90) { tick() }
    refreshAction().action()
    assertEquals("dopo la scadenza si puo' richiedere", 2, refreshCalls)
    base.recycle()
  }

  @Test fun `il livello dell arco non ricompone a ogni passo`() = runScenario(refreshFromBezel = true) {
    repeat(35) { tick() }
    val detent = compositionsOf { bezelDetent(); repeat(52) { tick() } }
    assertTrue("uno scatto: $detent", detent.values.all { it <= 5 })
    val finger = compositionsOf { pullDownAndRelease() }
    assertTrue("un tiro di otto movimenti: $finger", finger.values.all { it <= 4 })
    assertTrue("il tracciatore vede l'indicatore: $detent $finger", detent.keys.any { "Indicator" in it })
  }

  /** Quante volte Compose esegue l'indicatore e l'arco durante [block]. */
  private fun compositionsOf(block: () -> Unit): Map<String, Int> {
    val counts = sortedMapOf<String, Int>()
    Composer.setTracer(object : CompositionTracer {
      override fun isTraceInProgress() = true
      override fun traceEventEnd() = Unit
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
        if ("WearRefresh.Indicator" in info || "EdgeLevelArc" in info) {
          val name = info.substringBefore(" (").substringAfterLast("components.")
          counts[name] = (counts[name] ?: 0) + 1
        }
      }
    })
    try { block() } finally { Composer.setTracer(null) }
    return counts
  }

  @Test fun `entrare in ambiente a meta scatto ferma la molla e l avvio dopo e subito pieno`() =
    runScenario(refreshFromBezel = true) {
      val base = capture()
      bezelDetent()
      repeat(3) { tick() }
      dimmed = true
      repeat(4) { tick() }
      assertTrue("la molla non continua", List(7) { tick(); clock.hasAwaiters }.count { it } <= 1)
      repeat(45) { tick() }
      refreshing = true
      tick()
      assertTrue("pieno al primo disegno", topArcInk(base) > 1_500.0)
      assertFalse(clock.hasAwaiters)
      base.recycle()
    }

  @Test fun `col movimento ridotto e senza, dito e ghiera scadono a zero e accettano un altro gesto`() {
    for (scale in listOf(0f, 1f)) for (bezel in listOf(false, true)) {
      runScenario(policyScale = scale, refreshFromBezel = bezel) {
        val base = capture()
        if (bezel) triggerBezelRefresh() else pullDownAndRelease()
        repeat(45) { tick() }
        // Col movimento ridotto l'arco non ha l'alone, e misura meno.
        val waiting = topArcInk(base)
        assertTrue("scala=$scale ghiera=$bezel in attesa: $waiting", waiting > if (scale == 0f) 20.0 else 1_500.0)
        assertFalse(clock.hasAwaiters)
        repeat(50) { tick() }
        assertEquals("scala=$scale ghiera=$bezel scaduto", 0.0, topArcInk(base), 0.01)
        assertFalse(clock.hasAwaiters)
        if (bezel) triggerBezelRefresh() else pullDownAndRelease()
        assertEquals(2, refreshCalls)
        base.recycle()
      }
    }
  }

  @Test fun `tre scatti e uno indietro non chiedono, ghiera e dito insieme chiedono una volta`() =
    runScenario(refreshFromBezel = true) {
      repeat(3) { bezelDetent() }
      bezelDetent(-1f)
      repeat(50) { tick() }
      assertEquals(0, refreshCalls)
      repeat(3) { bezelDetent() }
      pullDownAndRelease { repeat(3) { bezelDetent() } }
      repeat(90) { tick() }
      assertEquals(1, refreshCalls)
      assertFalse(clock.hasAwaiters)
    }
}
