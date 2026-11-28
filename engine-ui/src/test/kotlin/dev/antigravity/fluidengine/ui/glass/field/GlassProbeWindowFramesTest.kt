package dev.antigravity.fluidengine.ui.glass.field

import android.os.Looper
import android.os.SystemClock
import android.view.View
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F7.33e · Il ponte fra i fotogrammi della finestra e le sonde ([GlassProbeWindowFrames]), sull'`OnDrawListener` vero di
 * una vista: un cliente armato sente **un** fotogramma, poi niente finché non si riarma (a ogni lettura partita); il
 * silenzio di prima è quello fra due fotogrammi della finestra; l'ultimo cliente stacca l'ascolto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GlassProbeWindowFramesTest {

  private val view = View(RuntimeEnvironment.getApplication())

  private fun draw() = view.viewTreeObserver.dispatchOnDraw()

  private fun pause(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  @After fun stop() = GlassFieldLevers.resetForTesting()

  @Test fun `un cliente armato sente un fotogramma solo, poi aspetta di riarmarsi`() {
    val frames = GlassProbeWindowFrames.obtain(view)
    val heard = mutableListOf<Long>()
    val client = GlassProbeFrameClient { _, quiet -> heard += quiet }
    frames.add(client)
    draw()
    assertEquals("non armato: niente", emptyList<Long>(), heard)
    frames.arm(client)
    frames.arm(client)
    draw()
    draw()
    draw()
    assertEquals("armato due volte, tre fotogrammi: un avviso solo", 1, heard.size)
    pause(300)
    frames.arm(client)
    draw()
    assertEquals("il silenzio prima del fotogramma: 300 ms", 300L, heard.last())
    frames.arm(client)
    pause(8)
    draw()
    assertEquals("dentro un disegno continuo il silenzio è un fotogramma", 8L, heard.last())
    frames.remove(client)
  }

  @Test fun `due sonde della stessa finestra, un ascolto solo, e l'ultima lo stacca`() {
    val a = mutableListOf<Long>()
    val b = mutableListOf<Long>()
    val first = GlassProbeFrameClient { now, _ -> a += now }
    val second = GlassProbeFrameClient { now, _ -> b += now }
    val frames = GlassProbeWindowFrames.obtain(view)
    assertTrue("una finestra, un ponte", frames === GlassProbeWindowFrames.obtain(view))
    frames.add(first)
    frames.add(second)
    frames.arm(first)
    frames.arm(second)
    draw()
    assertEquals(1, a.size)
    assertEquals(1, b.size)
    frames.remove(first)
    frames.arm(second)
    frames.arm(first)
    draw()
    assertEquals("chi è uscito non sente più", 1, a.size)
    assertEquals(2, b.size)
    val before = GlassProbeWindowFrames.liveCount
    frames.remove(second)
    assertEquals("l'ultimo cliente chiude il ponte", before - 1, GlassProbeWindowFrames.liveCount)
    frames.arm(second)
    draw()
    assertEquals("staccato: nessun avviso", 2, b.size)
  }

  @Test fun `il costo per fotogramma senza nessuno armato`() {
    // Il caso di un video: la finestra disegna a ogni fotogramma, le sonde si armano una volta per lettura (al più ogni
    // 120 ms). Qui 64 clienti iscritti e nessuno armato: il fotogramma costa un confronto.
    val frames = GlassProbeWindowFrames.obtain(view)
    val clients = List(64) { GlassProbeFrameClient { _, _ -> } }
    clients.forEach(frames::add)
    repeat(20_000) { draw() }
    val start = System.nanoTime()
    repeat(200_000) { draw() }
    val idle = (System.nanoTime() - start) / 200_000.0
    val armedStart = System.nanoTime()
    repeat(20_000) {
      clients.forEach(frames::arm)
      draw()
    }
    val armed = (System.nanoTime() - armedStart) / 20_000.0
    clients.forEach(frames::remove)
    println("GlassProbeWindowFrames: fotogramma senza armati ${"%.0f".format(idle)} ns, con 64 armati ${"%.0f".format(armed)} ns (armo compreso)")
    // Larghissimo: è la JVM delle prove, col dispatch di ViewTreeObserver dentro. Il numero vero va nel rapporto.
    assertTrue("senza armati: $idle ns", idle < 20_000.0)
  }

  @Test fun `una lettura della sonda sul filo di lavoro, la riduzione di una miniatura`() {
    // La parte della lettura che il PC sa misurare: i conti sulla miniatura 64 × 64 (sul tablet stanno sul filo di
    // lavoro del lettore; il principale paga la richiesta, 0,3 ms col RenderThread libero, F7.25).
    val rgba = ByteArray(GlassProbeReadSide * GlassProbeReadSide * 4) { (it * 37 % 251).toByte() }
    repeat(2_000) { glassProbeStats(rgba) }
    val start = System.nanoTime()
    repeat(5_000) { glassProbeStats(rgba) }
    val each = (System.nanoTime() - start) / 5_000.0 / 1_000.0
    println("GlassProbeWindowFrames: conti di una lettura ${"%.1f".format(each)} µs")
    assertTrue("conti di una lettura: $each µs", each < 5_000.0)
  }

  @Test fun `di serie la leva e' accesa`() {
    GlassFieldLevers.resetForTesting()
    assertTrue(GlassFieldLevers.probeFrames)
  }

  @Test fun `il tempo del ponte e' quello della sonda`() {
    // Il silenzio si conta con lo stesso orologio dello schedulatore ([SystemClock.uptimeMillis]).
    val frames = GlassProbeWindowFrames.obtain(view)
    var at = Long.MIN_VALUE
    val client = GlassProbeFrameClient { now, _ -> at = now }
    frames.add(client)
    frames.arm(client)
    draw()
    assertEquals(SystemClock.uptimeMillis(), at)
    frames.remove(client)
  }
}

/**
 * F7.33e · Quante letture fa una sonda coi fotogrammi della finestra, sul banco di [GlassProbeRestTest] (lo schedulatore e
 * il riposo come nel nodo, un passo ogni 8 ms): il nodo si arma a ogni lettura partita, il primo fotogramma della finestra
 * dopo la sveglia una volta ([GlassProbeNode.onWindowFrame]) e diventa una revisione dal suo istante, col silenzio di prima
 * al riposo ([GlassProbeRest.onWindowFrame]).
 */
class GlassProbeFrameReadsTest {

  private class Bench(val framesOn: Boolean = true, val latencyMillis: Long = 8L) {
    val scheduler = GlassProbeScheduler(
      minIntervalMillis = 120L,
      cadenceMillis = 500L,
      fastPxPerSecond = 1_000f,
      motionQuietMillis = 100L,
      maxBackoffMillis = 2_000L,
    )
    val rest = GlassProbeRest()
    val reads = mutableListOf<Long>()
    var hints = 0
    var windowFrames = 0
    var under: (Long) -> GlassBackdropStats = { Light }

    /** Com'è finita la lettura partita a un istante: di serie letta; `Skipped` se la sorgente non è pronta. */
    var outcome: (Long) -> GlassProbeOutcome = { GlassProbeOutcome.Read }
    private var armed = true
    private var lastFrameAt = Long.MIN_VALUE
    private var returnsAt = Long.MAX_VALUE
    private var returning: GlassBackdropStats = Light
    private var returningOutcome = GlassProbeOutcome.Read
    private var waitingEvent = false

    /** Un passo di 8 ms; [draws]: la finestra disegna in questo passo. */
    fun frame(now: Long, draws: Boolean) {
      if (now >= returnsAt) {
        returnsAt = Long.MAX_VALUE
        scheduler.onReadDone(now, returningOutcome)
        if (returningOutcome == GlassProbeOutcome.Read) rest.onReading(returning)
        // Come il nodo ([GlassProbeNode.onProbeResult]): dopo una lettura saltata si riarma, entro il tetto.
        if (returningOutcome == GlassProbeOutcome.Skipped) {
          // Dopo una lettura saltata il nodo non si sveglia da solo: aspetta il prossimo evento.
          waitingEvent = true
          if (scheduler.emptyReadsLeft) armed = true
        }
      }
      if (draws) {
        windowFrames++
        val quiet = if (lastFrameAt == Long.MIN_VALUE) Long.MAX_VALUE else now - lastFrameAt
        lastFrameAt = now
        if (framesOn && armed) {
          armed = false
          hints++
          if (scheduler.emptyReadsLeft) {
            scheduler.onWindowFrame(now)
            rest.onWindowFrame(quiet)
            waitingEvent = false
          }
        }
      }
      if (waitingEvent) return
      val decision = scheduler.next(now)
      if (decision is GlassProbeDecision.Read) {
        val notBefore = glassProbeRestGate(decision, rest, unannounced = false, enabled = true)
        if (now >= notBefore) {
          scheduler.onReadSent(now, decision.rerecord)
          rest.onReadSent(now)
          armed = true
          reads += now
          returning = under(now)
          returningOutcome = outcome(now)
          returnsAt = now + latencyMillis
        }
      }
    }

    fun run(from: Long, until: Long, draws: (Long) -> Boolean) {
      var now = from
      while (now < until) {
        frame(now, draws(now))
        now += FrameMillis
      }
    }

    fun born() {
      scheduler.onGeometry(0L, 0f)
      frame(0L, draws = true)
    }
  }

  /** Un fotogramma di un video a 30 al secondo, diverso dal precedente di qualche livello (cambia poco). */
  private fun videoFrame(at: Long): GlassBackdropStats {
    val n = (at / 33L).toInt()
    val wobble = ((n * 7) % 9 - 4) / 255f * 3f
    return Light.copy(luminance = 0.55f + wobble, red = 0.55f + wobble, green = 0.55f + wobble, blue = 0.55f + wobble)
  }

  @Test fun `a pagina ferma niente, la finestra non disegna`() {
    val bench = Bench()
    bench.born()
    val born = bench.hints
    bench.run(8L, 10_000L) { false }
    assertEquals(listOf(0L), bench.reads)
    assertEquals("nessun avviso dopo la nascita", born, bench.hints)
  }

  @Test fun `un video di 10 s, prima e dopo`() {
    val before = Bench(framesOn = false).apply {
      under = { videoFrame(it) }
      born()
      run(8L, 10_000L) { it % 33L < FrameMillis }
    }
    val after = Bench().apply {
      under = { videoFrame(it) }
      born()
      run(8L, 10_000L) { it % 33L < FrameMillis }
    }
    println(
      "GlassProbeFrameReads video 10 s: ${after.windowFrames} fotogrammi della finestra; letture ${before.reads.size} prima, " +
        "${after.reads.size} dopo; avvisi alla sonda ${after.hints}",
    )
    assertEquals("prima: la sonda legge solo alla nascita", listOf(0L), before.reads)
    // Un video cambia sempre: la cadenza dello zoom, al più una lettura ogni 120 ms (più il fotogramma del video).
    assertTrue("dopo: ${after.reads.size}", after.reads.size in 66..84)
    for (i in 1 until after.reads.size) assertTrue(after.reads[i] - after.reads[i - 1] >= 120L)
    // Un avviso per lettura, non uno per fotogramma.
    assertTrue("avvisi ${after.hints}, letture ${after.reads.size}", after.hints <= after.reads.size + 1)
    assertTrue("fotogrammi ${after.windowFrames}, avvisi ${after.hints}", after.windowFrames > 3 * after.hints)
  }

  @Test fun `la finestra che disegna per qualcosa altrove riposa come F7_4`() {
    val bench = Bench().apply {
      born()
      run(8L, 10_000L) { true }
    }
    println("GlassProbeFrameReads altrove 10 s: ${bench.reads.size} letture, ${bench.hints} avvisi: ${bench.reads.take(8)}")
    assertEquals(listOf(0L, 120L, 240L, 480L, 960L, 1_440L), bench.reads.take(6))
    assertTrue("letture ${bench.reads.size}", bench.reads.size in 20..25)
  }

  @Test fun `la foto che finisce di caricarsi su una pagina ferma si legge nello stesso fotogramma`() {
    val bench = Bench()
    bench.born()
    bench.run(8L, 2_000L) { it < 300L }
    bench.under = { at -> if (at < 3_000L) Light else Dark }
    bench.run(2_000L, 3_200L) { it == 3_000L }
    assertEquals(3_000L, bench.reads.last())
  }

  @Test fun `un cambio mentre la finestra disegna di continuo arriva al piu' dopo il tetto del riposo`() {
    val bench = Bench()
    bench.under = { at -> if (at < 5_000L) Light else Dark }
    bench.born()
    bench.run(8L, 7_000L) { true }
    val first = bench.reads.first { it >= 5_000L }
    assertTrue("letta a $first", first - 5_000L <= GlassProbeRestMaxMillis + FrameMillis)
  }

  @Test fun `nata prima della sua sorgente, dopo la lettura saltata resta armata`() {
    // Il visore della prova del sample, a JVM fredda: la sonda della barra legge alla nascita prima che la sorgente sia
    // disegnata, la lettura salta, e il fotogramma che la sveglia arriva mentre la lettura è in volo. Senza riarmarla dopo
    // la lettura saltata restava ferma per sempre: la foto che arriva dopo non si leggeva.
    val bench = Bench(latencyMillis = 24L)
    bench.outcome = { at -> if (at < 100L) GlassProbeOutcome.Skipped else GlassProbeOutcome.Read }
    bench.born()
    bench.run(8L, 600L) { it == 16L || it == 200L }
    assertTrue("riletta al fotogramma di 200 ms: ${bench.reads}", 200L in bench.reads)
    bench.under = { Dark }
    bench.run(600L, 1_200L) { it == 1_000L }
    assertEquals("la foto che arriva a 1 s si legge subito: ${bench.reads}", 1_000L, bench.reads.last())
  }

  @Test fun `un fondale che nessuno registra non si rilegge a ogni fotogramma`() {
    // F2.3c: oltre il tetto delle letture a vuoto di fila si aspetta un avviso vero. I fotogrammi della finestra non lo
    // sono: con la finestra che disegna di continuo, la nascita e tre tentativi, poi niente.
    val bench = Bench()
    bench.outcome = { GlassProbeOutcome.Empty }
    bench.born()
    bench.run(8L, 10_000L) { true }
    assertTrue("letture ${bench.reads}", bench.reads.size <= 1 + GlassProbeMaxRetries + 1)
  }

  private companion object {
    const val FrameMillis = 8L

    val Light = GlassBackdropStats(
      luminance = 0.92f, variance = 0.0021f, gradientEnergy = 0.0009f, red = 0.93f, green = 0.92f, blue = 0.90f,
      coverage = 1f, darkShare = 0f, textEnergy = 0.0007f,
    )

    val Dark = Light.copy(luminance = 0.08f, red = 0.07f, green = 0.08f, blue = 0.09f, darkShare = 1f)
  }
}
