package dev.antigravity.fluidengine.media

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
class R36DeliveryClockTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun mg07_waitForIdleCompletesDuringActiveDeliveryInNormalMotion() {
    val state = FluidDeliveryThumbnailState()
    val finished = AtomicBoolean(false)

    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        Box(Modifier.size(96.dp)) {
          FluidDeliveryThumbnailEffect(
            state = state,
            photo = null,
            placeholder = Color.Gray,
            reducedMotion = false,
            onFinished = { finished.set(true) },
          )
        }
      }
    }

    // MG-07: con withInfiniteAnimationFrameNanos, waitForIdle() su consegna attiva non deve mai restare bloccato.
    compose.waitForIdle()
    assertFalse(finished.get())

    // Anche con avanzamento in corso waitForIdle() ritorna pulitamente.
    state.updateProgress(0.4f)
    compose.waitForIdle()
    assertFalse(finished.get())

    // Alla conclusione l'effetto termina e chiama onFinished.
    compose.runOnUiThread { state.finish(success = true) }
    compose.waitForIdle()
    assertTrue("onFinished deve essere chiamato a consegna conclusa", finished.get())
  }

  @Test
  fun mg07_waitForIdleCompletesDuringActiveDeliveryInReducedMotion() {
    val state = FluidDeliveryThumbnailState()
    val finished = AtomicBoolean(false)

    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        Box(Modifier.size(96.dp)) {
          FluidDeliveryThumbnailEffect(
            state = state,
            photo = null,
            placeholder = Color.Gray,
            reducedMotion = true,
            onFinished = { finished.set(true) },
          )
        }
      }
    }

    compose.waitForIdle()
    assertFalse(finished.get())

    state.updateProgress(0.6f)
    compose.waitForIdle()
    assertFalse(finished.get())

    compose.runOnUiThread { state.finish(success = true) }
    compose.waitForIdle()
    assertTrue("onFinished deve arrivare anche in reducedMotion", finished.get())
  }

  @Test
  fun mg07_reducedMotionAdvancesToSettledThenWakesOnProgressAndFinish() {
    val state = FluidDeliveryThumbnailState()
    val finished = AtomicBoolean(false)

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        Box(Modifier.size(96.dp)) {
          FluidDeliveryThumbnailEffect(
            state = state,
            photo = null,
            placeholder = Color.Gray,
            reducedMotion = true,
            onFinished = { finished.set(true) },
          )
        }
      }
    }

    // Porta oltre GraceMillis (150ms) + InMillis (240ms) con frame manuali.
    repeat(40) { compose.mainClock.advanceTimeByFrame() }
    assertTrue("la consegna deve essere visibile dopo grace+in", state.look.visible)
    assertTrue("in reducedMotion l'orologio deve segnare settled", state.look.settled)
    assertEquals(FluidDeliveryLookProfile.ReducedReveal, state.look.reveal, 0.01f)
    assertFalse(finished.get())

    // Un nuovo progress sveglia l'orologio ridotto, aggiorna la barra e poi si riassesta.
    state.updateProgress(0.6f)
    repeat(80) { compose.mainClock.advanceTimeByFrame() }
    assertEquals(0.6f, state.look.bar, 0.02f)
    assertTrue("dopo aver raggiunto 0.6f deve riassestarsi", state.look.settled)

    // finish() sveglia l'orologio ridotto e porta l'uscita a onFinished.
    compose.runOnUiThread { state.finish(success = true) }
    repeat(60) { compose.mainClock.advanceTimeByFrame() }
    assertTrue("onFinished deve essere chiamato al termine dell'uscita", finished.get())
    assertEquals(1f, state.look.reveal, 0.001f)
    assertEquals(0f, state.look.barAlpha, 0.001f)
  }

  @Test
  fun mg07_clockUsesInfiniteAnimationPolicyAndStopsSpinningWhenReducedSettled() = runBlocking {
    val policyHits = AtomicInteger(0)
    val frameRequests = AtomicInteger(0)
    var nowNanos = 0L

    val customPolicy = object : InfiniteAnimationPolicy {
      override suspend fun <R> onInfiniteOperation(block: suspend () -> R): R {
        policyHits.incrementAndGet()
        return block()
      }
    }
    val clock = object : MonotonicFrameClock {
      override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        yield()
        val n = frameRequests.incrementAndGet()
        nowNanos += 16_000_000L
        if (n > 300) throw CancellationException("spinning")
        return onFrame(nowNanos)
      }
    }

    val d = FluidDelivery()
    var reduced = true
    val job = launch(clock + customPolicy) {
      runDeliveryClockLoop(d, reduced = { reduced })
    }

    // Lascia girare abbastanza yield/tempo perché superi GraceMillis (150ms) + InMillis (240ms) (~25 frame).
    repeat(80) { yield() }
    val framesAfterSettle = frameRequests.get()
    repeat(50) { yield() }
    val framesWhileIdle = frameRequests.get()
    assertEquals(
      "MG-07: dopo l'assestamento in reducedMotion non deve richiedere altri frame a vuoto",
      framesAfterSettle,
      framesWhileIdle,
    )
    assertTrue(
      "MG-07: FluidDeliveryClock deve passare da withInfiniteAnimationFrameNanos (policyHits=${policyHits.get()})",
      policyHits.get() > 0,
    )
    assertTrue(
      "MG-07: in reducedMotion dopo l'assestamento deve sospendersi invece di girare a vuoto (frameRequests=$framesWhileIdle)",
      framesWhileIdle < 60,
    )

    // Sveglia con progress e verifica che avanzi, poi ri-sospenda senza girare a vuoto.
    d.progress = 0.5f
    repeat(120) { yield() }
    val framesAfterProgress = frameRequests.get()
    assertTrue("MG-07: progress deve svegliare l'orologio", framesAfterProgress > framesWhileIdle)
    assertEquals(0.5f, d.bar, 0.02f)
    repeat(50) { yield() }
    assertEquals(
      "MG-07: dopo essersi riassestato sul nuovo progress non deve girare a vuoto",
      framesAfterProgress,
      frameRequests.get(),
    )

    // Spegnere reducedMotion e chiamare wake() riprende il ciclo; poi finish() termina pulitamente.
    reduced = false
    d.wake()
    repeat(10) { yield() }
    assertTrue("MG-07: spegnere reducedMotion deve risvegliare i frame", frameRequests.get() > framesAfterProgress)

    d.delivered = true
    d.finished = true
    job.join()
    assertEquals(1f, d.reveal, 0.001f)
    assertEquals(0f, d.barAlpha, 0.001f)
  }
}
