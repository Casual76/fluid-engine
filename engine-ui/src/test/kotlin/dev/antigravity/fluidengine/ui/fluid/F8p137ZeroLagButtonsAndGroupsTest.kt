@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScopeImpl
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidSurface
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.137 · Prove JVM su fisica 0-lag dei tasti, osservatore sincrono, cache della posa,
 * pre-riserva del margine del gel e geometria concentrica di [FluidGlassButtonGroup].
 */
class F8p137ZeroLagButtonsAndGroupsTest {

  private class Frames(private val scheduler: TestCoroutineScheduler, private val stepMs: Long = 16L) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      delay(stepMs)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  private class Scale(override val scaleFactor: Float) : MotionDurationScale

  @Test
  fun expandingButtonRespondsAtFrameZeroBeforeAnyFrameClockTick() = runTest {
    val job = SupervisorJob()
    val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale(1f))
    val state = FluidPressState(scope, FluidPressFeedback.ExpandRound)
    state.bindGel(1)
    try {
      assertEquals(0f, state.progress, 0f)
      // Frame 0: prima ancora di `advanceTimeBy` o `runCurrent`, la molla avanza subito.
      state.press()
      assertTrue("al frame 0 il tasto deve gia' muoversi: ${state.progress}", state.progress > 0f)
      assertTrue("la corsa deve essere attiva", state.motion.isRunning)

      // Frame 1 (+16 ms): progredisce ancora in modo continuo (niente due frame morti).
      val f0 = state.progress
      advanceTimeBy(16L)
      runCurrent()
      val f1 = state.progress
      assertTrue("al frame 1 deve salire oltre frame 0: f0=$f0 f1=$f1", f1 > f0)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun synchronousPressObserverFiresImmediatelyOnDownMoveAndRelease() = runTest {
    val job = SupervisorJob()
    val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale(1f))
    val state = FluidPressState(scope, FluidPressFeedback.Expand)
    val events = mutableListOf<Pair<Boolean, Offset>>()
    val observer = FluidPressState.PressObserver { events += state.motion.held to state.glow }
    state.addObserver(observer)
    try {
      state.touchDown(Offset(20f, 10f))
      state.press()
      // Sincrono, senza `runCurrent` né frame clock!
      assertEquals(1, events.size)
      assertEquals(true to Offset(20f, 10f), events.last())

      // Anche `touchMove` aggiorna `lean` e notifica in modo sincrono (zero coroutine per evento).
      state.touchMove(Offset(12f, -4f), uptimeMillis = 8L, pxPerDp = 1f)
      assertEquals(Offset(12f, -4f), state.lean)
      assertEquals(2, events.size)
      assertEquals(true to Offset(32f, 6f), events.last())

      state.touchEnd()
      state.release()
      assertEquals(3, events.size)
      assertFalse(events.last().first)

      state.removeObserver(observer)
      state.press()
      assertEquals("dopo removeObserver non deve piu' ricevere eventi", 3, events.size)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun stationaryTapDoesNotAllocatePoseOnDriftAndCachesPosePerFrame() = runTest {
    val job = SupervisorJob()
    val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale(1f))
    val state = FluidPressState(scope, FluidPressFeedback.ExpandRound)
    state.bindGel(1)
    val geometry = FluidGlassPressGeometry(state, reducedMotion = false)
    try {
      // A riposo restituisce il singleton `FluidGelPose.Identity`.
      val restPose = geometry.pose(138f, 138f, 3f)
      assertSame(FluidGelPose.Identity, restPose)

      state.touchDown(Offset(69f, 69f))
      state.press()
      // Su un tap fermo (lean == Zero, room == null), `drift` torna Zero senza calcolare pose.
      assertEquals(Offset.Zero, geometry.drift(138f, 138f, 3f))

      // Letture ripetute nello stesso fotogramma condividono la stessa istanza di `FluidGelPose`.
      val p1 = geometry.pose(138f, 138f, 3f)
      val p2 = geometry.pose(138f, 138f, 3f)
      assertSame("cache a 1 voce per fotogramma", p1, p2)
      assertTrue(p1.growth > 1f)

      // Al fotogramma successivo la cache si aggiorna con il nuovo progress.
      advanceTimeBy(16L)
      runCurrent()
      val p3 = geometry.pose(138f, 138f, 3f)
      assertTrue("nuovo fotogramma -> crescita maggiore: ${p1.growth} -> ${p3.growth}", p3.growth > p1.growth)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun reserveGelMarginKeepsCapturePaddingConstantAcrossPressAndRelease() = runTest {
    val job = SupervisorJob()
    val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale(1f))
    val state = FluidPressState(scope, FluidPressFeedback.ExpandRound)
    state.bindGel(1)
    val geometry = FluidGlassPressGeometry(state, reducedMotion = false)
    val surface = GlassLiquidSurface(
      role = GlassRole.Interactive,
      optics = GlassDefaults.buttonOptics().sanitized(),
      shape = FluidCapsuleShape,
      darkSide = false,
      screenDensity = 2f,
      intensity = { 1f },
      opticalDepth = { 1f },
      pressed = { state.progress.coerceIn(0f, 1f) },
      quality = { 1f },
      film = { Color.Unspecified },
      tint = { Color.Unspecified },
      touch = { null },
      onPanel = { false },
      adaptive = null,
      gel = geometry,
      reserveGelMargin = true,
    )
    val effectScope = object : BackdropEffectScopeImpl() {
      override val shape: Shape = FluidCapsuleShape
    }.also {
      it.density = 2f
      it.size = Size(92f, 92f)
    }
    var lastPadding = Float.NaN
    var lastOffsetX = Float.NaN
    val previousProbe = glassBodyProbe
    glassBodyProbe = { _, inputs: GlassDrawInputs ->
      lastPadding = inputs.paddingPx
      lastOffsetX = inputs.bodyOffsetX
    }
    try {
      effectScope.apply(surface.effects)
      val restPadding = lastPadding
      val restOffsetX = lastOffsetX
      assertTrue(restPadding > 0f)
      assertEquals(-restPadding, restOffsetX, 0f)

      state.touchDown(Offset(46f, 46f))
      state.press()
      advanceTimeBy(64L)
      runCurrent()
      effectScope.apply(surface.effects)
      val pressedPadding = lastPadding
      val pressedOffsetX = lastOffsetX

      assertEquals("con reserveGelMargin il padding non cambia al tocco (0 ricatture)", restPadding, pressedPadding, 0f)
      assertEquals("bodyOffset resta allineato al padding", -pressedPadding, pressedOffsetX, 0f)

      state.touchEnd()
      state.release()
      advanceTimeBy(600L)
      runCurrent()
      effectScope.apply(surface.effects)
      assertEquals("il padding non cambia neanche al rilascio (0 ricatture)", restPadding, lastPadding, 0f)
    } finally {
      glassBodyProbe = previousProbe
      job.cancel()
    }
  }

  @Test
  fun buttonGroupGeometryHasExactConcentricCornersAndHalfHeightSeparators() {
    // Orizzontale: pillola completa.
    for (size in FluidGlassSize.entries) {
      assertSame(
        FluidCapsuleShape,
        FluidGlassButtonGroupDefaults.containerShape(FluidGlassButtonGroupOrientation.Horizontal, size),
      )
    }

    // Verticale: angoli continui concentrici `itemHeight / 2 + bodyPadding`.
    assertEquals(24.dp, FluidGlassButtonGroupDefaults.concentricCornerRadius(40.dp, 4.dp))
    assertEquals(26.dp, FluidGlassButtonGroupDefaults.concentricCornerRadius(44.dp, 4.dp))
    assertEquals(30.dp, FluidGlassButtonGroupDefaults.concentricCornerRadius(52.dp, 4.dp))
    for (size in FluidGlassSize.entries) {
      val expectedRadius = FluidGlassButtonGroupDefaults.itemHeight(size) / 2 + FluidGlassButtonGroupDefaults.BodyPadding
      val shape = FluidGlassButtonGroupDefaults.containerShape(FluidGlassButtonGroupOrientation.Vertical, size)
      assertEquals(ContinuousCornerShape(expectedRadius), shape)
      assertEquals(
        (FluidGlassButtonGroupDefaults.itemHeight(size).value * 0.5f).dp,
        FluidGlassButtonGroupDefaults.separatorLength(size),
      )
    }

    // Gap fra gruppi separati = metrica ufficiale dell'engine (`8.dp`).
    assertEquals(FluidMetrics.GlassSpacing, FluidGlassButtonGroupDefaults.NestedGap)
    assertEquals(8.dp, FluidGlassButtonGroupDefaults.NestedGap)

    // Tempo rapido di scambio etichetta/icona sui tasti = 250 ms.
    assertEquals(250f, GlassContentTiming.QuickButton.durationMs, 0f)
    assertTrue(GlassContentTiming.QuickButton.peakBlur in 0.08f..0.14f)
  }

  @Test
  fun contentWidthInterpolationGrowsAndContractsMonotonicallyWithoutFrameZeroSnap() {
    // Estremi esatti e clamp fuori intervallo.
    assertEquals(0f, glassContentWidthProgress(0f), 0f)
    assertEquals(0f, glassContentWidthProgress(-0.5f), 0f)
    assertEquals(0f, glassContentWidthProgress(Float.NaN), 0f)
    assertEquals(1f, glassContentWidthProgress(1f), 0f)
    assertEquals(1f, glassContentWidthProgress(1.5f), 0f)

    // F8.137b: su `QuickButton` (250 ms), la larghezza cresce in modo monotono e continuo
    // senza scattare al fotogramma 0 e senza mai superare il traguardo (zero overshoot).
    val timing = GlassContentTiming.QuickButton
    val journey = GlassContentJourney.start("Salva", "Salvato", timing)
    val enterLayer = journey.layers.last()
    assertEquals(0f, glassContentWidthFraction(enterLayer, timing, 0.0), 0f)
    assertEquals(88f, glassContentInterpolatedWidth(88f, 120f, 0f), 0f)

    var prevP = 0f
    var prevW = 88f
    var maxStep = 0f
    for (ms in 1..250) {
      val u = glassContentWidthFraction(enterLayer, timing, ms.toDouble())
      val p = glassContentWidthProgress(u)
      val w = glassContentInterpolatedWidth(88f, 120f, u)
      assertTrue("monotonia progress a $ms ms: prev=$prevP now=$p", p >= prevP)
      assertTrue("nessun overshoot a $ms ms: p=$p", p in 0f..1f)
      assertTrue("monotonia larghezza a $ms ms: prev=$prevW now=$w", w >= prevW)
      maxStep = maxOf(maxStep, p - prevP)
      prevP = p
      prevW = w
    }
    assertEquals(1f, prevP, 1e-5f)
    assertEquals(120f, prevW, 1e-4f)
    assertTrue("nessuno scalino per millisecondo: maxStep=$maxStep", maxStep < 0.02f)

    // Fotogrammi intermedi chiave (`t = 32, 64, 112, 176 ms`) sono strettamente intermedi e crescenti.
    val sampled = listOf(0.0, 32.0, 64.0, 112.0, 176.0, 250.0).map { t ->
      glassContentInterpolatedWidth(88f, 120f, glassContentWidthFraction(enterLayer, timing, t))
    }
    assertEquals(88f, sampled.first(), 1e-4f)
    assertEquals(120f, sampled.last(), 1e-4f)
    for (i in 1 until sampled.size) {
      assertTrue("crescita stretta ai campioni chiave: $sampled", sampled[i] > sampled[i - 1])
    }

    // Simmetria in contrazione (`Salvato -> Salva`): scende in modo monotono da 120 a 88.
    val shrink = listOf(0.0, 32.0, 64.0, 112.0, 176.0, 250.0).map { t ->
      glassContentInterpolatedWidth(120f, 88f, glassContentWidthFraction(enterLayer, timing, t))
    }
    assertEquals(120f, shrink.first(), 1e-4f)
    assertEquals(88f, shrink.last(), 1e-4f)
    for (i in 1 until shrink.size) {
      assertTrue("contrazione stretta ai campioni chiave: $shrink", shrink[i] < shrink[i - 1])
    }

    // Interruzione a meta' corsa (`t = 100 ms`, dove `fromU > 0`): riparte esattamente da frazione 0
    // (zero salto) e raggiunge 1 prima della posa finale del viaggio.
    val interrupted = journey.retarget(100.0, "Salva")
    val retargetLayer = interrupted.layers.last()
    assertTrue("su interruzione fromU > 0", retargetLayer.fromU > 0f)
    assertEquals("zero salto all'istante dell'interruzione", 0f, glassContentWidthFraction(retargetLayer, timing, 100.0), 0f)
    var settledAtMs = 100.0
    while (!interrupted.frame(settledAtMs).finished && settledAtMs < 600.0) settledAtMs += 1.0
    assertEquals(
      "la larghezza raggiunge 1 entro la posa del viaggio interrotto",
      1f,
      glassContentWidthFraction(retargetLayer, timing, settledAtMs),
      1e-5f,
    )
  }
}
