@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** I fotogrammi a 120 Hz, come il Tab S9 a regime: ogni chiamata aspetta il prossimo e ne legge l'istante. */
private class MenuPaceFrames(private val scheduler: TestCoroutineScheduler, private val base: Long) : MonotonicFrameClock {
  fun at(k: Int): Long = base + (k * 25L) / 3L

  override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
    val now = scheduler.currentTime
    var k = 0
    while (at(k) <= now) k++
    delay(at(k) - now)
    return onFrame(at(k) * 1_000_000L)
  }
}

/**
 * M6 · I tempi dei menu (diagnosi `sessioni/movimento/tempi-menu`). Il 28/11 il menu del tasto «Azione» era fermo a ~400 ms e
 * il contestuale a ~870: due orologi diversi (B1 a e la graffetta B1 b di Apple, presi a tempo di clip) per due menu che in
 * Apple sono lo stesso. Le scelte di Alessio: il menu del tasto (e ogni menu che nasce da un tasto) **fermo a ~550 ms**, il
 * contestuale **fermo a ~700 ms**, il gruppo, «Altro» e i popover allineati al tasto, le voci a fuoco **insieme in tutti i
 * menu** a ~270 ms.
 *
 * Qui la nascita vera ([FluidMenuJourney.run], [FluidContextBirth.open]) sull'orologio costante dei menu, a 120 Hz, dal
 * primo fotogramma dell'animazione: quando e' fermo il vetro (l'orologio della nascita e il progresso del viaggio finiti),
 * quando e' pieno (progresso ≥ 0,99), quando le voci sono a fuoco. Prima di M6 il tasto era fermo a ~400 ms, il gruppo e
 * il contestuale a ~867, la messa a fuoco del gruppo e del contestuale a 334 ms con una curva sua.
 */
class TempiDeiMenuTest {
  private val panel = Rect(24f, 300f, 276f, 504f)
  private val radius = 22f
  private val button = Rect(24f, 458f, 70f, 504f)
  private val capsule = Rect(24f, 458f, 162f, 504f)
  private val trigger = Rect(116f, 458f, 162f, 504f)

  /** Un fotogramma: ms dal primo fotogramma della nascita, l'orologio, il progresso, la messa a fuoco, se corre ancora. */
  private class Sample(val ms: Double, val clock: Float, val progress: Float, val focus: Float, val running: Boolean)

  private class Birth(val name: String, val samples: List<Sample>) {
    /** Il primo fotogramma col vetro fermo: orologio e viaggio finiti. */
    val still: Double get() = samples.first { !it.running }.ms
    val full: Double get() = samples.first { it.progress >= 0.99f }.ms
    val focused: Double get() = samples.first { it.focus >= 0.999f }.ms
    val peak: Sample get() = samples.maxBy { it.progress }
    fun at(ms: Double): Sample = samples.last { it.ms <= ms + 1e-6 }
    fun firstAt(progress: Float): Double = samples.first { it.progress >= progress }.ms
    fun row() = "$name: 50%% %.0f, 90%% %.0f, pieno %.0f, picco %.3f a %.0f, voci a fuoco %.0f, fermo %.0f ms".format(
      firstAt(0.5f), firstAt(0.9f), full, peak.progress, peak.ms, focused, still,
    )
  }

  /** Fa correre [start] su fotogrammi a 120 Hz e legge [read] a ogni fotogramma, per [frames] fotogrammi. */
  private fun TestScope.record(
    name: String,
    frames: Int = 140,
    start: suspend CoroutineScope.() -> Unit,
    read: () -> Sample,
  ): Birth {
    val job = SupervisorJob()
    val clock = MenuPaceFrames(testScheduler, testScheduler.currentTime)
    val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + clock)
    scope.launch { start() }
    runCurrent()
    val raw = ArrayList<Pair<Long, Sample>>()
    var at = testScheduler.currentTime
    for (k in 0 until frames) {
      val t = clock.at(k)
      if (t > at) advanceTimeBy(t - at)
      runCurrent()
      at = t
      raw += t to read()
    }
    job.cancel()
    // Il primo fotogramma dell'animazione (il primo dopo il lancio) e' quello in cui l'orologio legge zero: da li' si contano i ms.
    val t0 = clock.at(1)
    return Birth(name, raw.filter { it.first >= t0 }.map { (t, s) -> Sample((t - t0).toDouble(), s.clock, s.progress, s.focus, s.running) })
  }

  private fun TestScope.journeyBirth(name: String, group: Boolean): Birth {
    val anchor = FluidMenuAnchor().apply {
      restBounds = if (group) trigger else button
      pressedBounds = restBounds
      if (group) groupBounds = capsule
    }
    val journey = FluidMenuJourney().apply {
      prepare(anchor, Offset.Zero, panel, radius, FluidMenuInflation.None, liquidMenu = true, appleBirth = true)
      retarget(1f)
    }
    return record(name, start = { journey.run(reducedMotion = false) }) {
      Sample(
        0.0, journey.birthClock.value, journey.progress.value, journey.focus.value,
        journey.birthClock.isRunning || journey.progress.isRunning,
      )
    }
  }

  private fun TestScope.contextBirth(): Birth {
    val seed = Rect(136f, 270f, 164f, 298f)
    val journey = FluidMenuJourney().apply {
      prepare(null, Offset.Zero, panel, radius, FluidMenuInflation.None, seed = seed, liquidMenu = true)
      retarget(1f)
    }
    val birth = FluidContextBirth().apply {
      this.radius = 22f
      prepare(fresh = true)
    }
    return record("contestuale", start = { withContext(fluidSteadyFrames(coroutineContext)) { birth.open(journey) } }) {
      Sample(
        0.0, birth.millis(), journey.progress.value, journey.focus.value,
        birth.clock.isRunning || journey.progress.isRunning,
      )
    }
  }

  /** Un fotogramma a 120 Hz: 8,3 ms. Le tolleranze sono di due fotogrammi. */
  private val frame = 25.0 / 3.0

  @Test
  fun theButtonMenuIsStillAt550Ms() = runTest {
    val tasto = journeyBirth("tasto", group = false)
    println("TEMPI ${tasto.row()}")
    assertEquals("tasto: fermo a ${tasto.still} ms", 550.0, tasto.still, 2 * frame)
    // Pieno vicino ad Apple (B1 a, ~133 ms), un poco dopo perche' il tasto e' piu' lento: mai prima di 130 ne' dopo 200 ms.
    assertTrue("tasto: pieno a ${tasto.full} ms", tasto.full in 130.0..200.0)
  }

  @Test
  fun theGroupMenuIsStillWithTheButton() = runTest {
    val tasto = journeyBirth("tasto", group = false)
    val gruppo = journeyBirth("gruppo", group = true)
    println("TEMPI ${gruppo.row()}")
    assertEquals("gruppo: fermo a ${gruppo.still} ms, il tasto a ${tasto.still}", tasto.still, gruppo.still, 2 * frame)
    assertEquals("gruppo: fermo a ${gruppo.still} ms", 550.0, gruppo.still, 2 * frame)
  }

  @Test
  fun theContextMenuIsStillAt700Ms() = runTest {
    val contestuale = contextBirth()
    println("TEMPI ${contestuale.row()}")
    assertEquals("contestuale: fermo a ${contestuale.still} ms", 700.0, contestuale.still, 2 * frame)
    // La graffetta resta la sua, solo piu' rapida: pieno dopo il tasto e prima della meta' della nascita.
    assertTrue("contestuale: pieno a ${contestuale.full} ms", contestuale.full in 230.0..320.0)
  }

  @Test
  fun theItemsComeIntoFocusTogetherInEveryMenu() = runTest {
    val births = listOf(journeyBirth("tasto", group = false), journeyBirth("gruppo", group = true), contextBirth())
    for (b in births) {
      println("TEMPI ${b.row()}")
      assertEquals("${b.name}: voci a fuoco a ${b.focused} ms", 270.0, b.focused, 2 * frame)
    }
    // Insieme: la stessa messa a fuoco, fotogramma per fotogramma.
    for (ms in listOf(33.0, 67.0, 100.0, 133.0, 167.0, 200.0, 233.0)) {
      val values = births.map { it.at(ms).focus }
      assertTrue("a $ms ms le voci a fuoco $values", values.max() - values.min() <= 0.035f)
    }
  }

  @Test
  fun thePopoverFollowsTheMenuOfTheButton() = runTest {
    val spec = FluidMotion.PopoverTravelOpen
    val duration = spec.durationMillis
    // La posa a vista di «Altro» (467 ms della clip) al passo dei menu dal tasto: 467 × 550 / 867,5.
    assertEquals("popover: $duration ms", 296.0, duration.toDouble(), 2.0)
    fun popoverAt(progress: Float): Double {
      var f = 0f
      while (f < 1f && spec.easing.transform(f) < progress) f += 0.001f
      return f.toDouble() * duration
    }
    val gruppo = journeyBirth("gruppo", group = true)
    println("TEMPI popover: 50%% %.0f, 90%% %.0f, fermo %d ms".format(popoverAt(0.5f), popoverAt(0.9f), duration))
    assertTrue(
      "popover a meta' a ${popoverAt(0.5f)} ms, il gruppo a ${gruppo.firstAt(0.5f)}",
      abs(popoverAt(0.5f) - gruppo.firstAt(0.5f)) <= 2 * frame,
    )
  }
}
