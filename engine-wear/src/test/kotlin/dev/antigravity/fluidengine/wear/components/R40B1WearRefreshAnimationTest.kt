package dev.antigravity.fluidengine.wear.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderNode
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.BroadcastFrameClock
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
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
 * R40-B1 · n. 13 (`engine-wear`) · `FluidWearRefresh`: quando `refreshing` cambia da codice (`false -> true` e
 * `true -> false`) senza gesto del dito né della ghiera, l'arco entra ed esce dolcemente su più fotogrammi, rispetta
 * movimento ridotto e `durationScale == 0f`, e a riposo non richiede fotogrammi né ricomposizioni.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40B1WearRefreshAnimationTest {

  private fun runScenario(
    policyScale: Float = 1f,
    systemScale: Float = 1f,
    withScaffold: Boolean = true,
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
            if (withScaffold) {
              FluidWearList(
                title = null,
                onRefresh = {
                  harness.refreshCalls++
                  onRefreshRequested?.invoke(harness)
                },
                refreshing = harness.refreshing,
                refreshFromBezel = refreshFromBezel,
              ) {
                items((1..12).toList()) { Box(Modifier.fillMaxWidth().height(40.dp)) }
              }
            } else {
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
    var refreshCalls = 0
    var compositions = 0
    private var now = 1_000_000_000L
    private val stepNs = 16_666_667L
    private var downTimeMs = 1_000L
    private var eventTimeMs = 1_000L

    fun pullDownAndRelease() {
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

  @Test
  fun `refreshing programmatico entra ed esce gradualmente e tace a riposo`() = runScenario {
    assertFalse("a riposo iniziale non deve chiedere fotogrammi", clock.hasAwaiters)
    val baseline = capture()
    try {
      val restCompBefore = compositions
      repeat(15) { tick(draw = false) }
      assertFalse("a riposo continua a non chiedere fotogrammi", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo", restCompBefore, compositions)

      // Ingresso programmatico: false -> true senza gesto
      refreshing = true
      val enter = mutableListOf(0.0)
      repeat(30) {
        tick()
        enter += topArcInk(baseline)
      }
      val enterTotal = enter.last()
      val enterWorst = enter.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val enterMid = enter.count { it > enterTotal * 0.1 && it < enterTotal * 0.9 }
      println("R40B1-WEAR ENTER total=$enterTotal worst=$enterWorst ratio=${enterWorst / enterTotal.coerceAtLeast(1e-6)} mid=$enterMid series=${enter.take(16)}")
      assertTrue("l'arco deve essere visibile a fine ingresso: total=$enterTotal", enterTotal > 20.0)
      assertTrue(
        "ingresso in un fotogramma solo: worst=$enterWorst total=$enterTotal ratio=${enterWorst / enterTotal}",
        enterWorst / enterTotal < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in ingresso: mid=$enterMid series=$enter", enterMid >= 3)

      // Uscita programmatica: true -> false senza gesto
      refreshing = false
      val exit = mutableListOf(enterTotal)
      repeat(30) {
        tick()
        exit += topArcInk(baseline)
      }
      val exitStart = exit.first()
      val exitWorst = exit.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val exitMid = exit.count { it > exitStart * 0.1 && it < exitStart * 0.9 }
      println("R40B1-WEAR EXIT start=$exitStart end=${exit.last()} worst=$exitWorst ratio=${exitWorst / exitStart.coerceAtLeast(1e-6)} mid=$exitMid series=${exit.take(16)}")
      assertEquals("l'arco deve sparire a fine uscita", 0.0, exit.last(), 0.01)
      assertTrue(
        "uscita in un fotogramma solo: worst=$exitWorst total=$exitStart ratio=${exitWorst / exitStart}",
        exitWorst / exitStart < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in uscita: mid=$exitMid series=$exit", exitMid >= 3)

      // Riposo finale: 0 fotogrammi richiesti e 0 ricomposizioni
      assertFalse("dopo uscita nessun fotogramma appeso", clock.hasAwaiters)
      val afterComp = compositions
      repeat(20) { tick(draw = false) }
      assertFalse("a riposo finale nessun fotogramma", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo finale", afterComp, compositions)
    } finally {
      baseline.recycle()
    }
  }

  @Test
  fun `movimento ridotto e scala sistema zero completano subito senza animazioni appese`() {
    for ((policy, system) in listOf(0f to 1f, 1f to 0f)) {
      runScenario(policyScale = policy, systemScale = system) {
        val baseline = capture()
        try {
          refreshing = true
          repeat(3) { tick() }
          val shown = topArcInk(baseline)
          assertTrue("con policy=$policy system=$system l'arco deve comparire ($shown)", shown > 20.0)
          assertFalse("con policy=$policy system=$system nessuna animazione appesa in ingresso", clock.hasAwaiters)

          refreshing = false
          repeat(3) { tick() }
          assertEquals("con policy=$policy system=$system l'arco deve sparire subito", 0.0, topArcInk(baseline), 0.01)
          assertFalse("con policy=$policy system=$system nessuna animazione appesa in uscita", clock.hasAwaiters)
        } finally {
          baseline.recycle()
        }
      }
    }
  }

  @Test
  fun `pull manuale passa a refreshing senza dissolvenza in sottofondo ne crolli su uscita rapida`() =
    runScenario(withScaffold = false, onRefreshRequested = { refreshing = true }) {
      assertFalse("riposo iniziale 0 awaiter", clock.hasAwaiters)
      val baseline = capture()
      try {
        pullDownAndRelease()
        // Due tick per completare la ricomposizione post-rilascio e il LaunchedEffect di hand-off.
        repeat(2) { tick() }
        assertEquals("il tiro deve invocare onRefresh", 1, refreshCalls)
        assertTrue("refreshing deve essere attivo", refreshing)
        val fullInk = topArcInk(baseline)
        assertTrue("arco pieno visibile dopo rilascio ($fullInk)", fullInk > 1500.0)
        assertFalse(
          "dopo passaggio da gesto a refreshing non deve partire crossFade in sottofondo",
          clock.hasAwaiters,
        )

        // Uscita rapida (~50 ms, dati in cache): deve sfumare da arco pieno senza crollare in 1 fotogramma.
        repeat(2) { tick() }
        refreshing = false
        val exit = mutableListOf(fullInk)
        repeat(30) {
          tick()
          exit += topArcInk(baseline)
        }
        val exitWorst = exit.zipWithNext().maxOf { (a, b) -> abs(b - a) }
        val exitMid = exit.count { it > fullInk * 0.1 && it < fullInk * 0.9 }
        println("R40B1-WEAR FAST-EXIT start=$fullInk end=${exit.last()} worst=$exitWorst ratio=${exitWorst / fullInk} mid=$exitMid series=${exit.take(16)}")
        assertEquals("arco spento a fine uscita", 0.0, exit.last(), 0.01)
        assertTrue(
          "uscita rapida dopo gesto crollata in un fotogramma: worst=$exitWorst start=$fullInk ratio=${exitWorst / fullInk} series=${exit.take(10)}",
          exitWorst / fullInk < 0.75,
        )
        assertTrue("servono fotogrammi intermedi in uscita rapida: mid=$exitMid", exitMid >= 3)
        assertFalse("0 awaiter a riposo dopo uscita rapida", clock.hasAwaiters)
      } finally {
        baseline.recycle()
      }
    }

  @Test
  fun `pull manuale ignorato da onRefresh non impedisce la dissolvenza di un refreshing programmatico successivo`() =
    runScenario(onRefreshRequested = { /* throttling: refreshing resta false */ }) {
      assertFalse("riposo iniziale 0 awaiter", clock.hasAwaiters)
      val baseline = capture()
      try {
        pullDownAndRelease()
        // Supera l'auto-hide dello ScrollIndicator risvegliato dal tocco sulla lista.
        repeat(180) { tick(draw = false) }
        var settle = 0
        while (clock.hasAwaiters && settle < 120) {
          tick(draw = false)
          settle++
        }
        tick()
        assertEquals("onRefresh deve essere chiamato", 1, refreshCalls)
        assertFalse("refreshing resta false", refreshing)
        assertEquals("arco tornato a zero", 0.0, topArcInk(baseline), 0.01)
        assertFalse("0 awaiter dopo pull ignorato", clock.hasAwaiters)

        // Successivo refreshing programmatico: deve entrare gradualmente, non scattare in 1 fotogramma.
        refreshing = true
        val enter = mutableListOf(0.0)
        repeat(30) {
          tick()
          enter += topArcInk(baseline)
        }
        val enterTotal = enter.last()
        val enterWorst = enter.zipWithNext().maxOf { (a, b) -> abs(b - a) }
        val enterMid = enter.count { it > enterTotal * 0.1 && it < enterTotal * 0.9 }
        println("R40B1-WEAR AFTER-IGNORED ENTER total=$enterTotal worst=$enterWorst ratio=${enterWorst / enterTotal.coerceAtLeast(1e-6)} mid=$enterMid")
        assertTrue("arco visibile: $enterTotal", enterTotal > 20.0)
        assertTrue(
          "refreshing programmatico dopo pull ignorato è scattato in 1 fotogramma: ratio=${enterWorst / enterTotal}",
          enterWorst / enterTotal < 0.75,
        )
        assertTrue("servono fotogrammi intermedi dopo pull ignorato: mid=$enterMid", enterMid >= 3)
      } finally {
        baseline.recycle()
      }
    }

  @Test
  fun `ghiera passa a refreshing senza molla attiva ne crolli su uscita rapida`() =
    runScenario(withScaffold = false, refreshFromBezel = true, onRefreshRequested = { refreshing = true }) {
      assertFalse("riposo iniziale 0 awaiter", clock.hasAwaiters)
      val baseline = capture()
      try {
        triggerBezelRefresh()
        repeat(2) { tick() }
        assertEquals("la ghiera deve invocare onRefresh", 1, refreshCalls)
        assertTrue("refreshing attivo dopo ghiera", refreshing)
        val fullInk = topArcInk(baseline)
        println("R40B1-WEAR BEZEL-HANDOFF fullInk=$fullInk awaiters=${clock.hasAwaiters}")
        assertTrue("arco pieno visibile dopo ghiera ($fullInk)", fullInk > 1500.0)
        assertFalse(
          "dopo handoff da ghiera la molla bezel non deve restare attiva sotto refreshing=true",
          clock.hasAwaiters,
        )

        // Uscita rapida a ~50 ms (3 tick): deve sfumare da arco pieno senza bloccarsi ne' crollare in 1 fotogramma.
        repeat(3) { tick() }
        assertFalse("ancora 0 awaiter a 50 ms sotto refreshing=true", clock.hasAwaiters)
        refreshing = false
        val exit = mutableListOf(fullInk)
        repeat(30) {
          tick()
          exit += topArcInk(baseline)
        }
        val exitWorst = exit.zipWithNext().maxOf { (a, b) -> abs(b - a) }
        val exitMid = exit.count { it > fullInk * 0.1 && it < fullInk * 0.9 }
        println("R40B1-WEAR BEZEL-FAST-EXIT start=$fullInk end=${exit.last()} worst=$exitWorst ratio=${exitWorst / fullInk} mid=$exitMid series=${exit.take(18)}")
        assertEquals("arco spento a fine uscita ghiera", 0.0, exit.last(), 0.01)
        assertTrue(
          "uscita rapida dopo ghiera crollata: worst=$exitWorst start=$fullInk ratio=${exitWorst / fullInk} series=${exit.take(18)}",
          exitWorst / fullInk < 0.75,
        )
        assertTrue("servono fotogrammi intermedi in uscita rapida dopo ghiera: mid=$exitMid", exitMid >= 3)
        assertFalse("0 awaiter a riposo dopo uscita ghiera", clock.hasAwaiters)
      } finally {
        baseline.recycle()
      }
    }

  @Test
  fun `conferma asincrona a 1 fotogramma, 100 ms e 500 ms conserva il passaggio di testimone e la scadenza tace`() =
    runScenario(withScaffold = false, onRefreshRequested = { /* controllato dal test */ }) {
      assertFalse("riposo iniziale 0 awaiter", clock.hasAwaiters)
      val baseline = capture()
      try {
        // Sonda E2 + conferme ritardate (1 tick, 100 ms ≈ 6 tick, 500 ms ≈ 30 tick).
        for ((label, waitTicks) in listOf("1frame" to 1, "100ms" to 6, "500ms" to 30)) {
          val expectedCalls = refreshCalls + 1
          pullDownAndRelease()
          assertEquals("[$label] onRefresh invocato", expectedCalls, refreshCalls)
          repeat(waitTicks) {
            tick()
            assertFalse("[$label] durante l'attesa a tempo non deve chiedere fotogrammi", clock.hasAwaiters)
          }
          refreshing = true
          repeat(2) { tick() }
          val fullInk = topArcInk(baseline)
          println("R40B1-WEAR ASYNC-$label fullInk=$fullInk awaiters=${clock.hasAwaiters}")
          assertTrue("[$label] l'handoff deve restare valido e mostrare l'arco pieno ($fullInk)", fullInk > 1500.0)
          assertFalse("[$label] nessun crossFade in sottofondo dopo conferma ritardata", clock.hasAwaiters)
          refreshing = false
          repeat(30) { tick() }
          assertEquals("[$label] arco spento a fine uscita", 0.0, topArcInk(baseline), 0.01)
          assertFalse("[$label] 0 awaiter a riposo", clock.hasAwaiters)
        }

        // Richiesta ignorata: attesa a tempo (~1 s) senza richieste di fotogrammi, poi scade e il programmatico sfuma.
        val ignoredCalls = refreshCalls + 1
        pullDownAndRelease()
        assertEquals("pull ignorato invoca onRefresh", ignoredCalls, refreshCalls)
        assertFalse("subito dopo rilascio ignorato 0 awaiter", clock.hasAwaiters)
        repeat(55) {
          tick(draw = false)
          assertFalse("durante l'attesa a tempo 0 awaiter (tick=$it)", clock.hasAwaiters)
        }
        // Alla scadenza l'arco, rimasto acceso per tutta l'attesa, sfuma in 200 ms.
        repeat(30) { tick(draw = false) }
        tick()
        assertEquals("arco spento dopo scadenza", 0.0, topArcInk(baseline), 0.01)
        assertFalse("0 awaiter dopo scadenza", clock.hasAwaiters)

        refreshing = true
        val enter = mutableListOf(0.0)
        repeat(30) {
          tick()
          enter += topArcInk(baseline)
        }
        val enterTotal = enter.last()
        val enterWorst = enter.zipWithNext().maxOf { (a, b) -> abs(b - a) }
        val enterMid = enter.count { it > enterTotal * 0.1 && it < enterTotal * 0.9 }
        println("R40B1-WEAR POST-EXPIRY-PROG total=$enterTotal worst=$enterWorst ratio=${enterWorst / enterTotal.coerceAtLeast(1e-6)} mid=$enterMid")
        assertTrue("arco programmatico visibile ($enterTotal)", enterTotal > 1500.0)
        assertTrue("programmatico dopo scadenza deve sfumare: ratio=${enterWorst / enterTotal}", enterWorst / enterTotal < 0.75)
        assertTrue("servono fotogrammi intermedi: mid=$enterMid", enterMid >= 3)
      } finally {
        baseline.recycle()
      }
    }
}
