package dev.antigravity.fluidengine.sample.r40b1

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.InternalComposeApi
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B1 · n. 13 (`engine-ui`) · Il tira per aggiornare dentro due schede vere (`FluidTabPages`): conferma e avvio da
 * codice col dito giu', cambio di scheda, lista sostituita, rotazione. Il banco e' quello di
 * `R40B1ScreenRefreshAnimationTest`; le strisce di fotogrammi finiscono in `build/r40b1-strisce`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
@OptIn(InternalComposeTracingApi::class, InternalComposeApi::class, ExperimentalComposeRuntimeApi::class)
class R40B1ScreenRefreshLifeTest {

  private val warm = FluidGlassDiagnostics.warmUpEnabled

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
  }

  private fun runScenario(
    reducedMotion: Boolean = false,
    systemScale: Float = 1f,
    blankChrome: Boolean = false,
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
    val display = RenderNode("screen-refresh")
    try {
      val activity = controller.setup().get()
      val harness = Harness(clock, main, display, activity, reducedMotion)
      lateinit var content:ComposeView
      fun bind(activity:ComponentActivity) {
      content = ComposeView(activity)
      content.setParentCompositionContext(recomposer)
      content.setContent {
        FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (harness.reducedMotion) 0f else 1f)) {
          FluidTheme(
            EngineSettings(
              themeMode = ThemeMode.LIGHT,
              dynamicColorEnabled = false,
              reducedMotion = harness.reducedMotion,
            ),
          ) {
            val chrome = rememberFluidChromeController()
            SideEffect { harness.command = chrome::refreshFront }
            CompositionLocalProvider(
              LocalRouteMotionSignals provides rememberRouteMotionSignals(),
              LocalFluidChromeController provides if (harness.withChrome) chrome else null,
            ) {
              val density = LocalDensity.current
              val barTop = FluidScreenDefaults.topBarHeight()
              SideEffect {
                harness.compositions++
                harness.topBarHeightPx = with(density) { barTop.toPx().roundToInt() }
                harness.boxHalfPx = with(density) { 24.dp.toPx().roundToInt() }
                harness.pullScanBottomPx = with(density) { 120.dp.toPx().roundToInt() }
              }
              if (harness.mounted) {
                FluidTabPages(selected=harness.tab) { page ->
                  val list = key(harness.generation) {
                    rememberLazyListState()
                  }
                  FluidScreen(
                    title = "",
                    listState = list,
                    isRefreshing = if(page==0) harness.isRefreshing else harness.other,
                    onRefresh = if (!harness.enabled) null else ({
                      if (page==0) harness.refreshCalls++ else harness.otherCalls++
                      onRefreshRequested?.invoke(harness)
                      Unit
                    }),
                  ) {
                    items(42) { index ->
                      Spacer(Modifier.fillMaxWidth().height(56.dp).then(
                        if(index==0) Modifier.onGloballyPositioned {
                          if(page==0) harness.firstItemTopPx=it.positionInRoot().y
                          else harness.topB=it.positionInRoot().y
                        } else Modifier
                      ))
                    }
                  }
                }
              }
            }
          }
        }
      }
      activity.setContentView(content)
      }
      bind(activity)
      harness.background = { controller.pause().stop() }
      harness.foreground = { controller.restart().start().resume() }
      harness.rotate={
        content.disposeComposition()
        org.robolectric.RuntimeEnvironment.setQualifiers("+w800dp-h400dp-land")
        controller.recreate()
        harness.activity=controller.get()
        bind(harness.activity)
      }
      repeat(12) { harness.tick() }
      harness.restItemTopPx = harness.firstItemTopPx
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
    var activity: ComponentActivity,
    val reducedMotion: Boolean,
  ) {
    lateinit var rotate: () -> Unit
    lateinit var background: () -> Unit
    lateinit var foreground: () -> Unit
    /** Ctrl+R: `FluidChromeController.refreshFront`. */
    lateinit var command: () -> Boolean
    var withChrome by mutableStateOf(false)
    var tab by mutableStateOf(0)
    var generation by mutableStateOf(0)
    var mounted by mutableStateOf(true)
    var other by mutableStateOf(false)
    var enabled by mutableStateOf(true)
    var otherCalls=0
    var topB=0f
    var isRefreshing by mutableStateOf(false)
    var refreshCalls = 0
    var compositions = 0
    var topBarHeightPx = 0
    var boxHalfPx = 48
    var pullScanBottomPx = 240
    var firstItemTopPx = 0f
    var restItemTopPx = 0f
    val overscrollOffsetPx: Float get() = firstItemTopPx - restItemTopPx
    private var now = 1_000_000_000L
    private val stepNs = 16_666_667L
    private var downTimeMs = 1_000L
    private var eventTimeMs = 1_000L

    fun touchDown(x: Float, y: Float) {
      downTimeMs = eventTimeMs
      val ev = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_DOWN, x, y, 0)
      try { activity.window.decorView.dispatchTouchEvent(ev) } finally { ev.recycle() }
    }

    fun touchMove(x: Float, y: Float) {
      eventTimeMs += 16L
      val ev = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_MOVE, x, y, 0)
      try { activity.window.decorView.dispatchTouchEvent(ev) } finally { ev.recycle() }
    }

    fun touchUp(x: Float, y: Float) {
      eventTimeMs += 16L
      val ev = MotionEvent.obtain(downTimeMs, eventTimeMs, MotionEvent.ACTION_UP, x, y, 0)
      try { activity.window.decorView.dispatchTouchEvent(ev) } finally { ev.recycle() }
    }

    fun pullPastThresholdAndRelease(steps: Int = 12, dy: Float = 52f) {
      val cx = widthPx * 0.5f
      val startY = heightPx * 0.30f
      touchDown(cx, startY)
      for (step in 1..steps) {
        touchMove(cx, startY + step * dy)
        tick()
      }
      touchUp(cx, startY + steps * dy)
      repeat(2) { tick() }
    }

    fun flushSnapshotNoTick() {
      Snapshot.sendApplyNotifications()
      main.idle()
    }

    fun sendSameFrame() {
      Snapshot.sendApplyNotifications()
      main.idle()
      clock.sendFrame(now)
      Snapshot.sendApplyNotifications()
    }

    fun pullBandInk(baseline: Bitmap): Double {
      val current = capture()
      return try {
        val cx = current.width / 2
        val left = (cx - boxHalfPx).coerceAtLeast(0)
        val right = (cx + boxHalfPx).coerceAtMost(current.width)
        val top = (topBarHeightPx - boxHalfPx).coerceAtLeast(0)
        val bottom = (topBarHeightPx + pullScanBottomPx).coerceAtMost(current.height)
        var sum = 0.0
        for (y in top until bottom) {
          for (x in left until right) {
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

    val widthPx: Float get() = activity.window.decorView.width.toFloat()
    val heightPx: Float get() = activity.window.decorView.height.toFloat()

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

    fun capture(): Bitmap {
      val decor = activity.window.decorView
      val image = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
      var result = -1
      PixelCopy.request(activity.window, image, { result = it }, Handler(Looper.getMainLooper()))
      main.idle()
      assertEquals(PixelCopy.SUCCESS, result)
      return image
    }

    fun spinnerInk(baseline: Bitmap): Double {
      val current = capture()
      return try {
        val cx = current.width / 2
        val left = (cx - boxHalfPx).coerceAtLeast(0)
        val right = (cx + boxHalfPx).coerceAtMost(current.width)
        val top = (topBarHeightPx - boxHalfPx).coerceAtLeast(0)
        val bottom = (topBarHeightPx + boxHalfPx).coerceAtMost(current.height)
        var sum = 0.0
        for (y in top until bottom) {
          for (x in left until right) {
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

  private val frames = mutableListOf<Bitmap>()

  /** Un ritaglio della parte alta della pagina, da mettere in fila con gli altri. */
  private fun Harness.shoot() {
    val full = capture()
    frames += Bitmap.createBitmap(full, full.width / 4, 0, full.width / 2, (topBarHeightPx * 2.6f).roundToInt())
    full.recycle()
  }

  private fun strip(name: String) {
    val cell = frames.first()
    val sheet = Bitmap.createBitmap((cell.width + 4) * frames.size, cell.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(sheet)
    frames.forEachIndexed { index, frame -> canvas.drawBitmap(frame, index * (cell.width + 4f), 0f, null); frame.recycle() }
    frames.clear()
    val file = java.io.File("build/r40b1-strisce/telefono-$name.png").apply { parentFile?.mkdirs() }
    file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    sheet.recycle()
  }

  private fun Harness.settleIn(): Bitmap {
    repeat(40) { tick() }
    assertFalse("a riposo nessun fotogramma", clock.hasAwaiters)
    return capture()
  }

  private fun Harness.assertRest(what: String, base: Bitmap) {
    assertEquals("$what: lista a zero", 0f, overscrollOffsetPx, 0.1f)
    assertEquals("$what: rotella spenta", 0.0, pullBandInk(base), 0.01)
    assertFalse("$what: nessun fotogramma", clock.hasAwaiters)
  }

  /** Il dito tira di [steps] passi da 52 px e resta giu'. */
  private fun Harness.pull(steps: Int = 12, shoot: Boolean = false) {
    touchDown(widthPx / 2f, heightPx * 0.3f)
    repeat(steps) {
      touchMove(widthPx / 2f, heightPx * 0.3f + 52 * (it + 1))
      tick()
      if (shoot && it % 3 == 2) shoot()
    }
  }

  private fun Harness.lift(steps: Int = 12) = touchUp(widthPx / 2f, heightPx * 0.3f + 52 * steps)

  @Test fun `tiro, attesa, conferma tardiva e chiusura senza buchi`() = runScenario {
    val base = settleIn()
    shoot()
    pull(shoot = true)
    lift()
    // A tempo e non a tick: anche le immagini fanno avanzare l'orologio di sistema.
    val started = android.os.SystemClock.uptimeMillis()
    val waiting = mutableListOf<Double>()
    while (android.os.SystemClock.uptimeMillis() - started < 900) {
      tick()
      if (waiting.size in listOf(1, 5, 10)) shoot()
      waiting += pullBandInk(base)
    }
    shoot()
    assertEquals(1, refreshCalls)
    assertTrue("in attesa la rotella c'e' sempre: $waiting", waiting.all { it > 50.0 })
    isRefreshing = true
    val working = List(30) { tick(); if (it in listOf(1, 15)) shoot(); pullBandInk(base) }
    assertTrue("alla conferma anche: $working", working.all { it > 50.0 })
    isRefreshing = false
    val closing = List(70) { tick(); if (it in listOf(2, 5, 8, 12, 20, 40)) shoot(); pullBandInk(base) }
    assertTrue("la chiusura non riaccende: $closing", closing.zipWithNext().all { (a, b) -> b <= a * 1.25 + 1.0 })
    assertRest("alla fine", base)
    assertEquals(1, refreshCalls)
    strip("tiro-attesa-conferma-chiusura")
    base.recycle()
  }

  @Test fun `l app che parte col dito giu tiene la rotella accesa fino alla fine`() = runScenario {
    val base = settleIn()
    pull()
    shoot()
    val held = overscrollOffsetPx
    isRefreshing = true
    val down = List(20) { tick(); if (it % 6 == 0) shoot(); pullBandInk(base) }
    assertEquals("niente si muove sotto il dito", held, overscrollOffsetPx, 0.1f)
    lift()
    val up = List(55) { tick(); if (it in listOf(1, 4, 8, 14, 30, 54)) shoot(); pullBandInk(base) }
    assertTrue("rotella sempre visibile: $down $up", (down + up).all { it > 50.0 })
    assertEquals("nessuna richiesta doppia", 0, refreshCalls)
    isRefreshing = false
    repeat(75) { tick(); if (it in listOf(2, 5, 8, 12, 20)) shoot() }
    assertRest("alla fine", base)
    strip("conferma-col-dito-giu")
    base.recycle()
  }

  @Test fun `l app che parte dopo un tiro corto richiude la lista ma tiene la rotella`() = runScenario {
    val base = settleIn()
    pull(steps = 4)
    isRefreshing = true
    val ink = MutableList(15) { tick(); pullBandInk(base) }
    lift(steps = 4)
    ink += List(60) { tick(); pullBandInk(base) }
    assertEquals(0f, overscrollOffsetPx, 0.1f)
    assertTrue("rotella sempre visibile: $ink", ink.drop(12).all { it > 50.0 } && ink.all { it > 0.0 })
    assertEquals(0, refreshCalls)
    isRefreshing = false
    repeat(30) { tick() }
    assertRest("alla fine", base)
    base.recycle()
  }

  @Test fun `onRefresh che torna a dito fermo riceve il rilascio`() = runScenario {
    enabled = false
    settleIn().recycle()
    pull()
    enabled = true
    repeat(10) { tick() }
    lift()
    repeat(5) { tick() }
    assertEquals(1, refreshCalls)
  }

  @Test fun `col dito fermo sul tiro nessun fotogramma chiesto`() = runScenario {
    settleIn().recycle()
    pull()
    repeat(5) { tick() }
    val held = overscrollOffsetPx
    val asked = List(100) { tick(draw = false); clock.hasAwaiters }
    assertEquals(held, overscrollOffsetPx, 0f)
    assertTrue("fotogrammi chiesti a dito fermo: ${asked.count { it }}", asked.none { it })
    lift()
  }

  @Test fun `un dito fermo sul rientro lo ferma e il rilascio lo riprende`() = runScenario {
    val base = settleIn()
    pullPastThresholdAndRelease(steps = 5, dy = 35f)
    repeat(2) { tick() }
    touchDown(widthPx / 2f, heightPx * 0.3f)
    tick()
    val caught = overscrollOffsetPx
    assertTrue("a meta' rientro: $caught", caught > 2f)
    repeat(40) { tick() }
    assertEquals("fermo sotto il dito", caught, overscrollOffsetPx, 0.1f)
    touchUp(widthPx / 2f, heightPx * 0.3f)
    repeat(80) { tick() }
    assertRest("dopo il rilascio", base)
    assertEquals(0, refreshCalls)
    base.recycle()
  }

  @Test fun `toccare a distanze diverse dal rilascio non riapre il gesto`() = runScenario {
    val base = settleIn()
    for (after in listOf(1, 3, 7, 10)) {
      pullPastThresholdAndRelease(steps = 5, dy = 35f)
      repeat(after) { tick() }
      touchDown(widthPx / 2f, heightPx * 0.3f)
      tick()
      touchUp(widthPx / 2f, heightPx * 0.3f)
      repeat(120) { tick() }
      assertRest("tocco dopo $after", base)
      assertEquals(0, refreshCalls)
    }
    base.recycle()
  }

  // Giro 5 · dalla seconda revisione -------------------------------------------------------------------------------------

  @Test fun `una richiesta in attesa vale per il dito e per la tastiera`() = runScenario {
    withChrome = true
    val base = settleIn()
    pullPastThresholdAndRelease()
    repeat(18) { tick() }
    assertFalse("Ctrl+R in attesa del tiro", command())
    assertEquals(1, refreshCalls)
    isRefreshing = true
    repeat(35) { tick() }
    assertFalse("Ctrl+R a lavoro in corso", command())
    isRefreshing = false
    repeat(75) { tick() }
    assertRest("finito", base)

    assertTrue("Ctrl+R da fermo", command())
    assertEquals(2, refreshCalls)
    repeat(5) { tick() }
    assertFalse("Ctrl+R due volte", command())
    assertEquals("la tastiera non apre la lista", 0f, overscrollOffsetPx, 0.1f)
    pullPastThresholdAndRelease()
    assertEquals("il tiro durante l'attesa di Ctrl+R non chiede di nuovo", 2, refreshCalls)
    assertTrue("ma tiene lo spazio e la rotella", overscrollOffsetPx > 60f && pullBandInk(base) > 50.0)
    repeat(140) { tick() }
    assertRest("mai confermato", base)
    assertTrue("dopo la scadenza Ctrl+R torna", command())
    assertEquals(3, refreshCalls)
    base.recycle()
  }

  @Test fun `rimesso onRefresh il primo tiro mostra subito la rotella`() {
    for (early in listOf(true, false)) runScenario {
      enabled = false
      val base = settleIn()
      if (early) { enabled = true; repeat(10) { tick() } }
      pull()
      if (!early) enabled = true
      repeat(10) { tick() }
      assertTrue("prima del tiro=$early, sotto il dito: ${pullBandInk(base)}", pullBandInk(base) > 50.0)
      lift()
      repeat(5) { tick() }
      assertEquals(1, refreshCalls)
      base.recycle()
    }
  }

  @Test fun `in secondo piano col dito giu e ritorno, la lista risponde ancora`() = runScenario {
    val base = settleIn()
    pull()
    background()
    repeat(20) { tick() }
    lift()
    foreground()
    repeat(40) { tick() }
    assertRest("tornando", base)
    pullPastThresholdAndRelease()
    assertEquals(1, refreshCalls)
    base.recycle()
  }

  @Test fun `a riposo, scorrendo e a lavoro avviato la schermata non ricompone`() = runScenario {
    settleIn().recycle()
    fun quiet(what: String, block: () -> Unit) {
      val before = compositions
      val counts = compositionsOf(block)
      assertTrue("$what: $counts", counts.isEmpty())
      assertEquals(what, before, compositions)
    }
    quiet("a riposo") { repeat(30) { tick() } }
    touchDown(widthPx / 2f, heightPx * 0.8f)
    quiet("scorrendo") { repeat(36) { touchMove(widthPx / 2f, heightPx * 0.8f - 20f * (it + 1)); tick() } }
    touchUp(widthPx / 2f, heightPx * 0.8f - 720f)
    repeat(130) { tick() }
    isRefreshing = true
    repeat(45) { tick() }
    quiet("al lavoro") { repeat(45) { tick() } }
  }

  @Test fun `il tiro ricompone la rotella solo quando compare`() = runScenario {
    settleIn().recycle()
    val counts = compositionsOf { pull() }
    lift()
    assertTrue("$counts", counts.isNotEmpty() && counts.values.all { it <= 2 })
  }

  /** Quante volte Compose esegue la schermata, la rotella e il suo contenitore durante [block]. */
  private fun compositionsOf(block: () -> Unit): Map<String, Int> {
    val counts = sortedMapOf<String, Int>()
    Composer.setTracer(object : CompositionTracer {
      override fun isTraceInProgress() = true
      override fun traceEventEnd() = Unit
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
        if (listOf("RefreshIndicator", "FluidSpinner", "FluidScreenLayout").any { it in info }) {
          val name = info.substringBefore(" (").substringAfterLast("fluid.")
          counts[name] = (counts[name] ?: 0) + 1
        }
      }
    })
    try { block() } finally { Composer.setTracer(null) }
    return counts
  }

  // Schede -------------------------------------------------------------------------------------------------------------

  @Test fun `una scheda nascosta al lavoro non chiede fotogrammi e le due schede restano indipendenti`() = runScenario {
    val base = settleIn()
    pullPastThresholdAndRelease()
    isRefreshing = true
    repeat(45) { tick() }
    val open = overscrollOffsetPx
    val restB = topB
    tab = 1
    repeat(80) { tick() }
    assertFalse("scheda nascosta: nessun fotogramma", clock.hasAwaiters)
    assertEquals("della rotella nascosta non si vede niente", 0.0, pullBandInk(base), 0.01)
    pullPastThresholdAndRelease()
    other = true
    repeat(45) { tick() }
    assertTrue("la seconda ha il suo spazio", topB - restB > 0f)
    tab = 0
    repeat(5) { tick() }
    assertEquals("tornando, il lavoro ha ancora il suo spazio", open, overscrollOffsetPx, 0.1f)
    assertTrue("e la rotella gira", clock.hasAwaiters && pullBandInk(base) > 50.0)
    isRefreshing = false
    repeat(100) { tick() }
    assertRest("prima scheda finita, seconda nascosta al lavoro", base)
    assertEquals(1, refreshCalls)
    assertEquals(1, otherCalls)
    base.recycle()
  }

  @Test fun `cambiare scheda col dito giu annulla il tiro senza richieste`() = runScenario {
    val base = settleIn()
    pull(steps = 5)
    assertTrue(overscrollOffsetPx > 0f)
    tab = 1
    repeat(5) { tick() }
    lift(steps = 5)
    repeat(120) { tick() }
    tab = 0
    repeat(3) { tick() }
    assertEquals(0, refreshCalls)
    assertRest("tornando", base)
    // La pagina nascosta non riceve il rilascio: senza rimedio la sua lista resta sorda a ogni gesto dopo.
    pullPastThresholdAndRelease()
    assertEquals("il gesto dopo funziona", 1, refreshCalls)
    base.recycle()
  }

  @Test fun `nascondere o togliere la pagina in ogni fase la lascia a riposo`() = runScenario {
    val base = settleIn()
    for (remove in listOf(false, true)) for (stage in 1..3) {
      val before = refreshCalls
      pullPastThresholdAndRelease()
      if (stage >= 2) { isRefreshing = true; repeat(40) { tick() } }
      if (stage == 3) { isRefreshing = false; repeat(5) { tick() } }
      if (remove) mounted = false else tab = 1
      repeat(5) { tick() }
      isRefreshing = false
      repeat(120) { tick() }
      mounted = true
      tab = 0
      repeat(70) { tick() }
      assertRest("tolta=$remove fase=$stage", base)
      assertEquals(1, refreshCalls - before)
    }
    base.recycle()
  }

  @Test fun `sostituire la lista in attesa permette un altro tiro`() = runScenario {
    val base = settleIn()
    pullPastThresholdAndRelease()
    generation++
    repeat(100) { tick() }
    assertRest("lista nuova", base)
    pullPastThresholdAndRelease()
    assertEquals(2, refreshCalls)
    base.recycle()
  }

  @Test fun `ruotare durante l aggiornamento non chiede di nuovo e finisce a riposo`() = runScenario {
    settleIn().recycle()
    pullPastThresholdAndRelease()
    isRefreshing = true
    repeat(45) { tick() }
    rotate()
    repeat(50) { tick() }
    isRefreshing = false
    repeat(100) { tick() }
    assertEquals(1, refreshCalls)
    assertFalse(clock.hasAwaiters)
  }
}
