package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.74 (K-10 della Fluid Keyboard) · **`play` non aspetta il vibratore.** La prova che cade sulla base.
 *
 * Il motore di `fluidHapticsFor` su un vibratore finto lento come quello del Tab S9 (niente primitive, ogni colpo una
 * costante di piattaforma che costa qualche millisecondo): sulla base `play` resta dentro il vibratore per tutto quel
 * tempo, sul filo di chi chiama; adesso torna subito e il colpo lo consegna il filo della coda, in ordine.
 *
 * Usa solo `fluidHapticsForPort` (il motore di `fluidHapticsFor` su una porta qualunque) e
 * `FluidHapticQueue.Process.awaitIdle`: per la corsa sulla base i due nomi li da' un file di raccordo che rifà
 * `fluidHapticsFor` com'era (vedi il rapporto di F8.74).
 */
class F8p74PlayDoesNotWaitTest {

  /** Un vibratore come quello del Tab S9: niente primitive, e ogni colpo tiene dentro chi lo chiama [costMillis]. */
  private class SlowPlatformPort(private val costMillis: Long) : HapticPort {
    val types = mutableListOf<HapticFeedbackType>()
    val threads = mutableListOf<Thread>()
    override val hasVibrator = true
    override val systemHapticsEnabled = true
    override val powerSave = false
    override fun supportedPrimitives(ids: IntArray): Set<Int> = emptySet()
    override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean = false
    override fun platform(type: HapticFeedbackType) {
      Thread.sleep(costMillis)
      synchronized(this) {
        types += type
        threads += Thread.currentThread()
      }
    }
  }

  @Test
  fun `venti tasti su un vibratore lento non fermano chi li suona`() {
    val port = SlowPlatformPort(costMillis = 5)
    val haptics = fluidHapticsForPort(port, enabled = { true }, strength = { 1f })
    // Il primo colpo carica le classi e fa partire il filo: non conta per il tempo.
    haptics.play(FluidHapticEvent.KeyTap)
    assertTrue(FluidHapticQueue.Process.awaitIdle(5_000))

    val events = List(20) { if (it % 5 == 4) FluidHapticEvent.PressClick else FluidHapticEvent.KeyTap }
    val durations = LongArray(events.size)
    events.forEachIndexed { i, event ->
      val start = System.nanoTime()
      haptics.play(event)
      durations[i] = System.nanoTime() - start
    }
    assertTrue("la coda deve svuotarsi", FluidHapticQueue.Process.awaitIdle(5_000))

    val median = durations.sorted()[durations.size / 2] / 1_000_000.0
    val total = durations.sum() / 1_000_000.0
    println("F8.74 · play su un vibratore da 5 ms: mediana ${"%.3f".format(median)} ms, somma ${"%.1f".format(total)} ms")

    // Ogni colpo e' arrivato, una volta, nell'ordine degli eventi.
    val expected = listOf(FluidHapticPatterns.fallback(FluidHapticEvent.KeyTap)) + events.map { FluidHapticPatterns.fallback(it) }
    assertEquals(expected, synchronized(port) { port.types.toList() })
    // Il vibratore non e' mai stato chiamato dal filo di chi suona.
    val caller = Thread.currentThread()
    assertTrue("il vibratore e' stato chiamato dal filo di chi suona", synchronized(port) { port.threads.none { it === caller } })
    // E chi suona non ha aspettato: sulla base ogni play costa i 5 ms del vibratore (100 ms in tutto).
    assertTrue("play aspetta il vibratore: mediana $median ms", median < 1.0)
    assertTrue("venti play costano $total ms", total < 50.0)
  }
}
