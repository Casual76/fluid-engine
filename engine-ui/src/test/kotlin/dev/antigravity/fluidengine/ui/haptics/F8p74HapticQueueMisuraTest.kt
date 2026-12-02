package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.concurrent.locks.LockSupport

/**
 * F8.74 (K-10) · Le misure al PC: quanto costa `play` a chi chiama prima (motore che chiama il vibratore) e dopo (coda),
 * quanto tarda il colpo fra l'evento e il vibratore, e quanta memoria chiede `play` sul filo di chi chiama.
 *
 * Il vibratore finto costa quanto la mediana del Tab S9 (2,5 ms, un'attesa attiva: `sleep` sul PC arrotonda al
 * millisecondo). I numeri si stampano con il segno `F8.74 misura`; le soglie sono larghe, solo per accorgersi di un
 * ritorno all'indietro, perche' un PC carico non e' un telefono.
 */
class F8p74HapticQueueMisuraTest {

  /** Un vibratore senza primitive che costa [costMicros] a chi lo chiama, e annota quando e' stato raggiunto. */
  private class CostlyPort(private val costMicros: Long, size: Int) : HapticPort {
    val reachedAt = LongArray(size)
    var count = 0
    override val hasVibrator = true
    override val systemHapticsEnabled = true
    override val powerSave = false
    override fun supportedPrimitives(ids: IntArray): Set<Int> = emptySet()
    override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean = false
    override fun platform(type: HapticFeedbackType) {
      val now = System.nanoTime()
      if (count < reachedAt.size) reachedAt[count] = now
      count++
      val until = now + costMicros * 1_000
      while (System.nanoTime() < until) Thread.onSpinWait()
    }
  }

  private fun stats(nanos: LongArray): String {
    val sorted = nanos.sorted()
    fun ms(v: Long) = String.format(Locale.ROOT, "%.3f", v / 1_000_000.0)
    return "mediana ${ms(sorted[sorted.size / 2])} ms, p95 ${ms(sorted[(sorted.size * 95) / 100])} ms, massimo ${ms(sorted.last())} ms"
  }

  private fun measure(haptics: FluidHaptics, port: CostlyPort, queue: FluidHapticQueue?, taps: Int): Pair<LongArray, LongArray> {
    val playNanos = LongArray(taps)
    val playedAt = LongArray(taps)
    repeat(taps) { i ->
      val start = System.nanoTime()
      playedAt[i] = start
      haptics.play(FluidHapticEvent.KeyTap)
      playNanos[i] = System.nanoTime() - start
      // Un tasto ogni 8 ms: un dito che scrive in fretta.
      LockSupport.parkNanos(8_000_000)
    }
    queue?.awaitIdle(10_000)
    assertEquals(taps, port.count)
    val latency = LongArray(taps) { port.reachedAt[it] - playedAt[it] }
    return playNanos to latency
  }

  @Test
  fun `prima e dopo, sul filo di chi chiama e fra evento e colpo`() {
    val taps = 400
    // Prima: il motore chiama il vibratore sul filo di chi chiama (la base, e ancora FluidHapticsImpl costruito a mano).
    val beforePort = CostlyPort(2_500, taps + 50)
    val before = FluidHapticsImpl(beforePort, enabled = { true })
    repeat(50) { before.play(FluidHapticEvent.KeyTap) } // riscaldamento
    beforePort.count = 0
    val (beforePlay, _) = measure(before, beforePort, null, taps)

    // Dopo: la coda (una sua, per non mescolarsi con altre prove), filo a priorita' massima.
    val queue = FluidHapticQueue(idleMillis = 5_000)
    val afterPort = CostlyPort(2_500, taps + 50)
    val after = FluidHapticsImpl(afterPort, { true }, System::currentTimeMillis, { 1f }, FluidHapticDelivery(queue, null))
    repeat(50) { after.play(FluidHapticEvent.KeyTap) }
    assertTrue(queue.awaitIdle(10_000))
    afterPort.count = 0
    val (afterPlay, afterLatency) = measure(after, afterPort, queue, taps)

    println("F8.74 misura · prima, play: ${stats(beforePlay)}")
    println("F8.74 misura · dopo,  play: ${stats(afterPlay)}")
    println("F8.74 misura · dopo,  evento -> vibratore: ${stats(afterLatency)}")

    val beforeMedian = beforePlay.sorted()[taps / 2]
    val afterMedian = afterPlay.sorted()[taps / 2]
    assertTrue("prima play deve costare il vibratore", beforeMedian >= 2_400_000)
    assertTrue("dopo play non deve costare il vibratore: ${afterMedian / 1e6} ms", afterMedian < 500_000)
    assertTrue("il colpo arriva in fretta: ${afterLatency.sorted()[taps / 2] / 1e6} ms", afterLatency.sorted()[taps / 2] < 5_000_000)
  }

  @Test
  fun `play non chiede memoria sul filo di chi chiama`() {
    // `java.lang.management` non e' nel classpath Android delle prove: si raggiunge per riflessione sul JVM che le corre.
    val bean = runCatching {
      Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    }.getOrNull() ?: return
    val api = runCatching { Class.forName("com.sun.management.ThreadMXBean") }.getOrNull() ?: return
    if (!api.isInstance(bean)) return
    if (api.getMethod("isThreadAllocatedMemorySupported").invoke(bean) != true) return
    api.getMethod("setThreadAllocatedMemoryEnabled", Boolean::class.javaPrimitiveType).invoke(bean, true)
    val allocatedBytes = api.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    fun allocatedNow(id: Long): Long = allocatedBytes.invoke(bean, id) as Long
    val id = Thread.currentThread().id
    // Quanto chiede la misura da sola (la riflessione incassa argomenti e risultato): si toglie dal conto.
    var empty = 0L
    repeat(125) {
      val start = allocatedNow(id)
      empty += allocatedNow(id) - start
    }

    /** Byte chiesti a tasto sul filo della prova: riscaldamento, poi 2000 tasti a gruppi di 16, la coda svuotata fra i gruppi. */
    fun perPlay(haptics: FluidHaptics, queue: FluidHapticQueue?): Double {
      repeat(200) {
        repeat(16) { haptics.play(FluidHapticEvent.KeyTap) }
        queue?.awaitIdle(5_000)
      }
      var allocated = 0L
      repeat(125) {
        val start = allocatedNow(id)
        repeat(16) { haptics.play(FluidHapticEvent.KeyTap) }
        allocated += allocatedNow(id) - start
        queue?.awaitIdle(5_000)
      }
      return (allocated - empty).coerceAtLeast(0).toDouble() / 2_000
    }

    // Lo stesso motore sincrono (la base) e quello con la coda, sullo stesso vibratore istantaneo. Il motore di sempre chiede
    // gia' qualche byte a tasto (la `Float` che il lambda `strength` restituisce impacchettata): la coda non deve aggiungerne.
    val sync = perPlay(FluidHapticsImpl(CostlyPort(0, 0), enabled = { true }), null)
    val queue = FluidHapticQueue(idleMillis = 5_000)
    val queued = perPlay(FluidHapticsImpl(CostlyPort(0, 0), { true }, System::currentTimeMillis, { 1f }, FluidHapticDelivery(queue, null)), queue)
    println(
      "F8.74 misura · memoria chiesta da play sul filo di chi chiama: sincrono ${String.format(Locale.ROOT, "%.2f", sync)}, " +
        "con la coda ${String.format(Locale.ROOT, "%.2f", queued)} byte per tasto (misura vuota ${empty / 125} byte per finestra, tolta)",
    )
    assertTrue("la coda aggiunge ${queued - sync} byte per tasto", queued - sync < 2.0)
  }
}
