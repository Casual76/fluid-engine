package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopoverOriginTimingTest {
  private class Scene(
    private val fromOrigin: Boolean,
    restored: Boolean = false,
    scale: Float = 1f,
    private val reduced: Boolean = false,
  ) : AutoCloseable {
    val morph = FluidPopoverMorphState(restored)
    private val clock = BroadcastFrameClock()
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + clock + object : MotionDurationScale {
      override val scaleFactor = scale
    })
    private var running: Job? = null
    private var time = 0L
    private var open = true

    fun show(visible: Boolean) {
      open = visible
      running?.cancel()
      running = scope.launch { morph.animate(visible, reduced, fromOrigin) }
      dispatcher.scheduler.runCurrent()
    }

    fun step(ns: Long) {
      time += ns
      clock.sendFrame(time)
      dispatcher.scheduler.runCurrent()
    }

    val alpha get() = fluidPopoverMorphContentAlpha(
      open, reduced, morph.presence.value, morph.calm.value, morph.contentFade.value,
    )

    fun assertIdle() {
      assertTrue(running?.isCompleted == true)
      assertFalse(clock.hasAwaiters)
    }

    override fun close() = scope.cancel()
  }

  @Test fun onlyInkChangesWithinTheOriginalWindow() {
    for (hz in listOf(60, 120)) for (stall in listOf(false, true)) {
      Scene(false).use { control ->
        Scene(true).use { origin ->
          control.show(true)
          origin.show(true)
          var previous = 0f
          var middle = 0
          var first = -1
          var full = -1
          repeat(hz) { i ->
            val step = if (stall && i == 2) 98_200_000L else 1_000_000_000L / hz
            control.step(step)
            origin.step(step)
            assertEquals(control.morph.lead.value, origin.morph.lead.value, 0f)
            assertEquals(control.morph.cross.value, origin.morph.cross.value, 0f)
            assertEquals(control.morph.calm.value, origin.morph.calm.value, 0f)
            assertEquals(control.morph.presence.value, origin.morph.presence.value, 0f)
            val alpha = origin.alpha
            assertTrue(alpha in previous..control.alpha)
            if (control.alpha > 0.01f) assertTrue("nessuna posa vuota in più", alpha > 0.01f)
            if (alpha in 0.1f..0.9f) middle++
            if (alpha > 0.01f && first < 0) first = i
            if (alpha == 1f && full < 0) full = i
            previous = alpha
          }
          println("Origine $hz Hz stallo=$stall inizio=$first intermedi=$middle pieno=$full")
          assertTrue(middle >= hz * 0.075)
          assertTrue(full in 1..hz / 4)
          origin.assertIdle()
        }
      }
    }
  }

  @Test fun reversalsAndNewOpening() {
    Scene(true).use { scene ->
      scene.show(true)
      repeat(11) { scene.step(8_333_333L) }
      val partlyOpen = scene.alpha
      assertTrue(partlyOpen in 0.1f..0.8f)
      scene.show(false)
      assertEquals(partlyOpen, scene.alpha, 0.001f)
      repeat(3) { scene.step(8_333_333L) }
      val partlyClosed = scene.alpha
      assertTrue(partlyClosed in 0f..partlyOpen)
      scene.show(true)
      assertEquals(partlyClosed, scene.alpha, 0.001f)
      repeat(60) { scene.step(16_666_667L) }
      assertEquals(1f, scene.alpha, 0f)
      scene.show(false)
      repeat(9) { scene.step(16_666_667L) }
      assertEquals(0f, scene.alpha, 0f)
      repeat(24) { scene.step(16_666_667L) }
      assertTrue(scene.morph.exitFinished)
      scene.morph.markClosedAtRest()
      scene.show(true)
      repeat(6) { scene.step(16_666_667L) }
      assertEquals(partlyOpen, scene.alpha, 0.02f)
    }
  }

  @Test fun reducedRestoredAndSystemScale() {
    Scene(true, restored = true).use { scene ->
      scene.show(true)
      assertEquals(1f, scene.alpha, 0f)
      scene.assertIdle()
    }
    Scene(true, reduced = true).use { scene ->
      scene.show(true)
      repeat(12) {
        scene.step(16_666_667L)
        assertEquals(1f, scene.morph.contentFade.value, 0f)
        assertEquals(scene.morph.presence.value, scene.alpha, 0f)
      }
      scene.assertIdle()
    }
    Scene(true, scale = 0f).use { scene ->
      scene.show(true)
      scene.step(16_666_667L)
      assertEquals(1f, scene.alpha, 0f)
    }
    Scene(true, scale = 2f).use { slow ->
      Scene(true).use { normal ->
        normal.show(true)
        slow.show(true)
        repeat(30) {
          normal.step(8_333_333L)
          slow.step(16_666_666L)
          assertEquals(normal.alpha, slow.alpha, 0.001f)
        }
      }
    }
  }

  /** Riesame D2: chiusa a 83 ms e riaperta 33 ms dopo, l'inchiostro riprende la rampa senza scatti. */
  @Test fun reopeningDuringTheCloseResumesTheRamp() {
    for (hz in listOf(60, 120)) {
      val frame = 1_000_000_000L / hz
      Scene(true).use { scene ->
        scene.show(true)
        repeat(hz / 12) { scene.step(frame) }
        scene.show(false)
        repeat(hz / 30) { scene.step(frame) }
        val low = scene.alpha
        scene.show(true)
        assertEquals(low, scene.alpha, 0.001f)
        var previous = low
        var rise = 0f
        var full = -1
        val steps = mutableListOf<Float>()
        repeat(hz) { i ->
          scene.step(frame)
          val alpha = scene.alpha
          if (i < 3) steps += alpha - previous
          assertTrue("a $hz Hz la riapertura non scende: $previous → $alpha", alpha >= previous - 0.001f)
          rise = maxOf(rise, alpha - previous)
          if (alpha == 1f && full < 0) full = i
          previous = alpha
        }
        println("Riapertura $hz Hz da $low, primi passi $steps, salto massimo $rise, piena al fotogramma $full")
        // Il primo fotogramma fissa l'inizio dell'animazione. Dal secondo la ripresa sale con la pendenza del picco d'apertura.
        val peak = 1.5f * frame / 180_000_000f
        assertTrue("a $hz Hz la ripresa parte piatta: $steps contro $peak", steps[1] >= 0.8f * peak * (1f - low))
        // La rampa di 180 ms sale al più di 1,5 · passo / 180 ms (la pendenza massima della smoothstep).
        assertTrue("a $hz Hz la riapertura scatta di $rise", rise <= 1.5f * frame / 180_000_000f + 0.01f)
        assertTrue(full in 1..(hz * 0.2f).toInt())
        scene.assertIdle()
      }
    }
  }

  /** Il picco per fotogramma dell'apertura normale dall'origine, misurato sulla stessa scena. */
  private fun openingPeak(hz: Int): Float {
    val frame = 1_000_000_000L / hz
    Scene(true).use { scene ->
      scene.show(true)
      var previous = 0f
      var peak = 0f
      repeat(hz) {
        scene.step(frame)
        peak = maxOf(peak, scene.alpha - previous)
        previous = scene.alpha
      }
      return peak
    }
  }

  /**
   * Ricontrollo R5 (scansione del revisore): riapertura dopo d fotogrammi di chiusura da aperto pieno, a ogni istante della
   * chiusura. Il salto per fotogramma resta entro il picco dell'apertura normale, con 1/255 di tolleranza.
   */
  @Test fun everyReversalStaysWithinTheOpeningPeak() {
    val failures = mutableListOf<String>()
    for (hz in listOf(60, 120)) {
      val frame = 1_000_000_000L / hz
      val k = hz / 60
      val peak = openingPeak(hz)
      val rows = mutableListOf<String>()
      var worst = 0f
      for (d in 1..16 * k) {
        Scene(true).use { scene ->
          scene.show(true)
          repeat(30 * k) { scene.step(frame) }
          scene.show(false)
          repeat(d) { scene.step(frame) }
          val drawn = scene.alpha
          scene.show(true)
          var previous = drawn
          var jump = 0f
          var full = -1
          for (i in 0 until 60 * k) {
            scene.step(frame)
            val alpha = scene.alpha
            if (alpha < previous - 0.001f) failures += "a $hz Hz, d=$d la riapertura scende: $previous → $alpha"
            jump = maxOf(jump, alpha - previous)
            if (alpha >= 254f / 255f && full < 0) full = i + 1
            previous = alpha
          }
          worst = maxOf(worst, jump)
          rows += "d=$d da ${(drawn * 255).toInt()} salto ${(jump * 255).toInt()} pieno f$full"
          scene.assertIdle()
        }
      }
      println("Scansione $hz Hz, picco apertura ${(peak * 255).toInt()}/255, salto peggiore ${(worst * 255).toInt()}/255\n  " +
        rows.joinToString("\n  "))
      if (worst > peak + 1f / 255f) failures += "a $hz Hz una riapertura salta di ${worst * 255}/255 oltre il picco ${peak * 255}"
    }
    assertTrue(failures.joinToString("; "), failures.isEmpty())
  }

  /**
   * Il fotogramma fermo: una riapertura durante la chiusura avanza già al primo fotogramma, agganciata all'ultimo fotogramma
   * della chiusura. L'apertura da vuoto invece parte come sempre.
   */
  @Test fun reopeningMovesOnItsFirstFrame() {
    val failures = mutableListOf<String>()
    for (hz in listOf(60, 120)) {
      val frame = 1_000_000_000L / hz
      Scene(true).use { scene ->
        scene.show(true)
        repeat(hz / 12) { scene.step(frame) }
        scene.show(false)
        repeat(hz / 30) { scene.step(frame) }
        val low = scene.alpha
        scene.show(true)
        scene.step(frame)
        val first = scene.alpha - low
        println("Primo fotogramma della riapertura a $hz Hz: da $low sale di $first")
        if (first < 0.8f * 1.5f * frame / 180_000_000f * (1f - low)) failures += "a $hz Hz il primo fotogramma della riapertura è fermo: $first"
      }
    }
    assertTrue(failures.joinToString("; "), failures.isEmpty())
  }

  /**
   * Ricontrollo di d47cfa36: `animate(true)` rilanciato a metà ripresa (dopo 1, 3 o 6 fotogrammi da 60 Hz) non riparte
   * dall'istante di una chiusura ormai vecchia. Il salto resta entro il picco dell'apertura normale.
   */
  @Test fun relaunchingTheResumeKeepsWithinThePeak() {
    val failures = mutableListOf<String>()
    for (hz in listOf(60, 120)) {
      val frame = 1_000_000_000L / hz
      val k = hz / 60
      val peak = openingPeak(hz)
      for (wait in listOf(1, 3, 6)) {
        Scene(true).use { scene ->
          scene.show(true)
          repeat(30 * k) { scene.step(frame) }
          scene.show(false)
          repeat(8 * k) { scene.step(frame) }
          scene.show(true)
          repeat(wait * k) { scene.step(frame) }
          var previous = scene.alpha
          var jump = 0f
          scene.show(true)
          repeat(40 * k) {
            scene.step(frame)
            jump = maxOf(jump, scene.alpha - previous)
            previous = scene.alpha
          }
          println("Rilancio a $hz Hz dopo ${wait * k} fotogrammi: salto ${(jump * 255).toInt()}/255, picco ${(peak * 255).toInt()}")
          if (jump > peak + 1f / 255f) failures += "a $hz Hz, rilancio dopo ${wait * k} fotogrammi: salto ${jump * 255}/255"
          scene.assertIdle()
        }
      }
    }
    assertTrue(failures.joinToString("; "), failures.isEmpty())
  }
}
