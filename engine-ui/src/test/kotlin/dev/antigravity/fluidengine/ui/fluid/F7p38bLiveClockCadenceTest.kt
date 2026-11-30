package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F7.38b · R5 (W1 Sol 5) · L'orologio dello sfondo vivo di un fondale col vsync di un pannello vero: a 30, 60, 90 e 120 Hz
 * lo sfondo che si vede avanza 30 volte al secondo e il vetro **10** (un passo su [FluidLiveGlass.Every]), ogni 100 ms.
 *
 * La prova di F7.38 (`F7p38LiveGlassClockTest`) gira coi fotogrammi da 16 ms dell'orologio di Compose, che arrivano 16 ms
 * dopo la richiesta: il ramo dello schermo a 30 Hz (il Tab S9 fermo), dove il fotogramma del vetro fa anche il passo che si
 * vede, non ci passava mai. Lì il passo condiviso non entrava nel conto dei tre, e il vetro rileggeva lo sfondo un passo su
 * quattro: ogni 133 ms invece di 100 (7,5 al secondo).
 *
 * Qui il vsync è una griglia: un fotogramma chiesto in qualunque istante arriva al vsync dopo, col tempo del vsync, come
 * il `Choreographer`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class F7p38bLiveClockCadenceTest {
  /** Un pannello a [hz]. Annota l'ora di ogni fotogramma che ha fatto avanzare lo sfondo che si vede o quello del vetro. */
  private class Panel(hz: Int, private val scheduler: TestCoroutineScheduler, private val state: FluidLiveBackgroundState) :
    MonotonicFrameClock {
    val periodNs = 1_000_000_000L / hz
    val visible = ArrayList<Long>()
    val glass = ArrayList<Long>()
    var together = 0

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      val now = scheduler.currentTime * 1_000_000L
      val vsync = (now / periodNs + 1) * periodNs
      delay((vsync - now + 999_999L) / 1_000_000L)
      val v = state.framesDrawn
      val g = state.glassFramesDrawn
      val result = onFrame(vsync)
      val dv = state.framesDrawn > v
      val dg = state.glassFramesDrawn > g
      if (dv) visible += vsync
      if (dg) glass += vsync
      if (dv && dg) together++
      return result
    }
  }

  private fun gaps(times: List<Long>): List<Double> = times.zipWithNext { a, b -> (b - a) / 1e6 }

  private fun run(hz: Int, seconds: Long = 12): Panel {
    lateinit var panel: Panel
    runTest {
      val state = FluidLiveBackgroundState()
      panel = Panel(hz, testScheduler, state)
      val clock = launch(panel) { runLiveClock(state, FluidLiveBackgroundDefaults.FrameRateHz, FluidLiveGlass.Every, held = { false }) }
      testScheduler.advanceTimeBy(seconds * 1_000)
      clock.cancel()
    }
    return panel
  }

  private fun check(hz: Int) {
    val panel = run(hz)
    val visible = panel.visible.size
    val glass = panel.glass.size
    // Il primo secondo è l'avvio: le cadenze si guardano dopo.
    val steadyGlass = gaps(panel.glass.filter { it >= 1_000_000_000L })
    val steadyVisible = gaps(panel.visible.filter { it >= 1_000_000_000L })
    println(
      "F7.38b a $hz Hz, 12 s: $visible passi visibili, $glass del vetro, ${panel.together} insieme; vetro ogni " +
        "${steadyGlass.minOrNull()}–${steadyGlass.maxOrNull()} ms, visibili ogni ${steadyVisible.minOrNull()}–${steadyVisible.maxOrNull()} ms",
    )
    assertTrue("lo sfondo che si vede a $hz Hz: $visible passi in 12 s (attesi ~360)", visible in 354..366)
    assertTrue("il vetro a $hz Hz: $glass passi in 12 s (attesi ~120, uno su tre)", glass in 117..123)
    assertTrue(
      "il vetro a $hz Hz rilegge ogni ${steadyGlass.minOrNull()}–${steadyGlass.maxOrNull()} ms (atteso 100)",
      steadyGlass.all { it in 95.0..106.0 },
    )
    assertTrue(
      "lo sfondo a $hz Hz avanza ogni ${steadyVisible.minOrNull()}–${steadyVisible.maxOrNull()} ms (atteso 33)",
      steadyVisible.all { it in 30.0..36.0 },
    )
  }

  @Test fun aTrentaHzIlVetroDieciVolteAlSecondo() {
    check(30)
    // A 30 Hz in mezzo non c'è posto: il fotogramma del vetro fa anche il passo che si vede (scritto nel codice).
    val panel = run(30)
    assertEquals("a 30 Hz ogni passo del vetro è anche un passo visibile", panel.glass.size, panel.together)
  }

  @Test fun aSessantaHz() {
    check(60)
    assertEquals("a 60 Hz il vetro ha un fotogramma suo", 0, run(60).together)
  }

  @Test fun aNovantaHz() {
    check(90)
    assertEquals("a 90 Hz il vetro ha un fotogramma suo", 0, run(90).together)
  }

  @Test fun aCentoventiHz() {
    check(120)
    assertEquals("a 120 Hz il vetro ha un fotogramma suo", 0, run(120).together)
  }
}
