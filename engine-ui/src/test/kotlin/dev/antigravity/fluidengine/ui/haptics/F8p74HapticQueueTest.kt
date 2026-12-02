package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * F8.74 (K-10 della Fluid Keyboard) · La coda dell'aptica: l'ordine dei colpi sotto raffica, l'interruttore spento a meta',
 * la costante del tema sul filo principale, il filo che si ferma e non tiene niente.
 *
 * Ogni prova ha la sua coda (non quella del processo) e un orologio finto: le reti si decidono sul filo della prova, come
 * nelle prove di sempre, e solo la consegna passa dal filo della coda.
 */
class F8p74HapticQueueTest {

  /** Un colpo come lo vede il vibratore: una composizione, un colpo d'ampiezza o una costante, e da che filo. */
  private data class Shot(val what: String, val thread: String = "")

  /** Un vibratore finto che annota tutto, con un ritardo a caso per colpo (per mescolare i tempi della coda). */
  private class RecordingPort(
    primitives: Boolean,
    override val hasAmplitudeControl: Boolean = false,
    private val jitterMicros: Int = 0,
    private val gate: CountDownLatch? = null,
  ) : HapticPort {
    private val supported = if (primitives) HapticPrimitive.all.toSet() else emptySet()
    private val random = Random(74)
    val shots = mutableListOf<Shot>()
    override val hasVibrator = true
    override val systemHapticsEnabled = true
    override val powerSave = false
    override fun supportedPrimitives(ids: IntArray): Set<Int> = ids.filter { it in supported }.toSet()

    private fun record(what: String) {
      gate?.await(5, TimeUnit.SECONDS)
      if (jitterMicros > 0) {
        val micros = random.nextInt(jitterMicros).toLong()
        Thread.sleep(micros / 1000, ((micros % 1000) * 1000).toInt())
      }
      synchronized(this) { shots += Shot(what, Thread.currentThread().name) }
    }

    override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean {
      record("composition ${steps.joinToString { "${HapticPrimitive.label(it.id)}@${it.scale}+${it.delayMillis}" }} $attention")
      return true
    }

    override fun vibrateOneShot(durationMillis: Int, amplitude: Int, attention: Boolean): Boolean {
      record("oneShot $durationMillis $amplitude $attention")
      return true
    }

    override fun platform(type: HapticFeedbackType) = record("platform $type")

    fun whats(): List<String> = synchronized(this) { shots.map { it.what } }
  }

  private fun queued(port: HapticPort, queue: FluidHapticQueue, clock: () -> Long, enabled: () -> Boolean = { true }, strength: () -> Float = { 1f }) =
    FluidHapticsImpl(port, enabled, clock, strength, FluidHapticDelivery(queue, mainThread = null))

  /** Un passo di una raffica: all'istante [at] un evento ([event]) o un granello ([event] nullo) di [style] e [intensity]. */
  private class Step(val at: Long, val event: FluidHapticEvent?, val intensity: Float = 0f, val style: FluidHapticGrainStyle = FluidHapticGrainStyle.Fluid)

  /** Una raffica di eventi di ogni genere, con gli istanti: tasti, tocchi che si fondono, tick, ripetizioni, grana, allerte. */
  private fun burst(seed: Int): List<Step> {
    val random = Random(seed)
    val events = FluidHapticEvent.entries
    var t = 1_000L
    return List(600) {
      t += random.nextLong(0, 30)
      when (random.nextInt(10)) {
        0 -> Step(t, null, random.nextFloat())
        1 -> Step(t, null, 1f, FluidHapticGrainStyle.LibrePods)
        2, 3, 4 -> Step(t, FluidHapticEvent.KeyTap)
        5 -> Step(t, FluidHapticEvent.KeyRepeat)
        else -> Step(t, events[random.nextInt(events.size)])
      }
    }
  }

  private fun runBurst(port: RecordingPort, queue: FluidHapticQueue?, strength: Float, seed: Int): List<String> {
    var now = 0L
    val haptics = if (queue == null) {
      FluidHapticsImpl(port, enabled = { true }, clock = { now }, strength = { strength })
    } else {
      queued(port, queue, clock = { now }, strength = { strength })
    }
    burst(seed).forEach { step ->
      now = step.at
      val event = step.event
      if (event == null) haptics.grain(step.intensity, step.style) else haptics.play(event)
    }
    if (queue != null) assertTrue(queue.awaitIdle(10_000))
    return port.whats()
  }

  @Test
  fun `sotto raffica la coda consegna gli stessi colpi del motore di prima, nello stesso ordine`() {
    // Tre telefoni: con le primitive (S25), senza ne' primitive ne' ampiezza (Tab S9), con l'ampiezza e la forza
    // regolata (la strada del colpo breve dei tasti).
    val cases = listOf(
      Triple(true, false, 1f),
      Triple(false, false, 1f),
      Triple(false, true, 1.6f),
    )
    cases.forEachIndexed { i, (primitives, amplitude, strength) ->
      val reference = runBurst(RecordingPort(primitives, amplitude), queue = null, strength = strength, seed = 10 + i)
      val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
      val port = RecordingPort(primitives, amplitude, jitterMicros = 300)
      val delivered = runBurst(port, queue, strength, seed = 10 + i)
      assertEquals("telefono $i: i colpi o il loro ordine sono cambiati", reference, delivered)
      assertTrue("telefono $i: la raffica deve suonare qualcosa", delivered.size > 300)
      assertTrue("telefono $i: tutti dal filo della coda", synchronized(port) { port.shots.all { it.thread == FluidHapticQueue.WorkerName } })
      assertEquals(0L, queue.overflowed)
    }
  }

  @Test
  fun `due motori sulla stessa coda suonano nell'ordine in cui sono stati chiamati`() {
    // La tastiera e un secondo motore (per esempio il tema): una coda sola per il processo, quindi un ordine solo.
    val port = RecordingPort(primitives = false, jitterMicros = 500)
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    var now = 0L
    val first = queued(port, queue, clock = { now })
    val second = queued(port, queue, clock = { now })
    val order = listOf(FluidHapticEvent.KeyTap, FluidHapticEvent.Open, FluidHapticEvent.Success, FluidHapticEvent.PressDown, FluidHapticEvent.Error)
    val expected = mutableListOf<String>()
    repeat(50) { i ->
      now += 100 // fuori dalla rete dei 70 ms: ogni evento suona
      val event = order[i % order.size]
      (if (i % 2 == 0) first else second).play(event)
      expected += "platform ${FluidHapticPatterns.fallback(event)}"
    }
    assertTrue(queue.awaitIdle(10_000))
    assertEquals(expected, port.whats())
  }

  @Test
  fun `l'interruttore spento a meta' raffica non lascia arrivare i colpi vecchi`() {
    val gate = CountDownLatch(1)
    val port = RecordingPort(primitives = false, gate = gate)
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    var on = true
    val haptics = queued(port, queue, clock = { 0L }, enabled = { on })

    // Dieci tasti: il primo resta nel vibratore (bloccato), gli altri nove aspettano in coda.
    haptics.play(FluidHapticEvent.KeyTap)
    awaitInFlight(queue)
    repeat(9) { haptics.play(FluidHapticEvent.KeyTap) }
    // L'aptica si spegne; il prossimo evento lo legge e ritira i colpi in coda.
    on = false
    haptics.play(FluidHapticEvent.KeyTap)
    gate.countDown()
    assertTrue(queue.awaitIdle(5_000))
    assertEquals("solo il colpo che era gia' nel vibratore", 1, port.shots.size)

    // Riaccesa, si suona di nuovo.
    on = true
    haptics.play(FluidHapticEvent.KeyTap)
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(2, port.shots.size)
  }

  @Test
  fun `l'interruttore spento ritira anche la grana in coda`() {
    val gate = CountDownLatch(1)
    val port = RecordingPort(primitives = true, gate = gate)
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    var on = true
    var now = 0L
    val haptics = queued(port, queue, clock = { now }, enabled = { on })
    haptics.grain(0.5f)
    awaitInFlight(queue)
    repeat(5) {
      now += 10
      haptics.grain(0.5f)
    }
    on = false
    haptics.grain(0.5f)
    gate.countDown()
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(1, port.shots.size)
  }

  /** Il filo principale finto: un filo suo, su cui il filo della coda manda la costante e aspetta che sia suonata. */
  private class FakeMainThread : FluidHapticMainThread {
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "main-finto").apply { isDaemon = true } }
    override fun platform(port: HapticPort, type: HapticFeedbackType) {
      executor.submit { port.platform(type) }.get(5, TimeUnit.SECONDS)
    }
  }

  @Test
  fun `col tema la costante resta sul filo di chi chiama a coda vuota, e passa dal filo principale in ordine se no`() {
    val gate = CountDownLatch(1)
    val port = RecordingPort(primitives = true, gate = gate)
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    var now = 0L
    val theme = FluidHapticsImpl(port, { true }, { now }, { 1f }, FluidHapticDelivery(queue, FakeMainThread()))
    val caller = Thread.currentThread().name

    // Una composizione (va alla coda e resta nel vibratore), poi una costante: deve aspettare il suo turno.
    theme.play(FluidHapticEvent.Open)
    now += 100
    theme.play(FluidHapticEvent.PressDown)
    assertTrue("la costante non deve scavalcare la composizione", port.shots.isEmpty())
    gate.countDown()
    assertTrue(queue.awaitIdle(5_000))
    // A coda vuota la costante non aspetta niente: suona subito, dal filo di chi chiama.
    theme.play(FluidHapticEvent.PressRelease)

    val shots = synchronized(port) { port.shots.toList() }
    assertEquals(3, shots.size)
    assertTrue(shots[0].what.startsWith("composition"))
    assertEquals(FluidHapticQueue.WorkerName, shots[0].thread)
    assertEquals(Shot("platform ${FluidHapticPatterns.fallback(FluidHapticEvent.PressDown)}", "main-finto"), shots[1])
    assertEquals(Shot("platform ${FluidHapticPatterns.fallback(FluidHapticEvent.PressRelease)}", caller), shots[2])
  }

  @Test
  fun `il filo si ferma da solo quando non serve e non tiene in vita il motore`() {
    val queue = FluidHapticQueue(idleMillis = 150, onWorkerStart = {})
    val engineRef = playOnceAndForget(queue)
    assertTrue(queue.awaitIdle(5_000))
    val worker = queue.workerThread()
    assertTrue("il filo c'e' finche' serve", worker != null && worker.isAlive)

    worker!!.join(5_000)
    assertFalse("il filo si ferma dopo la pausa", worker.isAlive)
    assertFalse(queue.workerAlive)
    assertNull(queue.workerThread())

    // Il motore e la sua porta non sono tenuti da nessuno: la coda ha svuotato il suo posto.
    repeat(20) {
      if (engineRef.get() == null) return@repeat
      System.gc()
      Thread.sleep(20)
    }
    assertNull("la coda tiene in vita il motore", engineRef.get())

    // Al colpo dopo il filo riparte, uno solo.
    val port = RecordingPort(primitives = false)
    queued(port, queue, clock = { 0L }).play(FluidHapticEvent.KeyTap)
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(1, port.shots.size)
    assertEquals(2, queue.workerStarts)
  }

  private fun playOnceAndForget(queue: FluidHapticQueue): WeakReference<FluidHapticsImpl> {
    val engine = queued(RecordingPort(primitives = false), queue, clock = { 0L })
    engine.play(FluidHapticEvent.KeyTap)
    return WeakReference(engine)
  }

  @Test
  fun `il filo e' uno solo per processo, demone, e non trattiene il processo`() {
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    val port = RecordingPort(primitives = false)
    val engines = List(5) { queued(port, queue, clock = { 0L }) }
    engines.forEach { it.play(FluidHapticEvent.KeyTap) }
    val worker = queue.workerThread()
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(1, queue.workerStarts)
    if (worker != null) {
      assertTrue(worker.isDaemon)
      assertEquals(FluidHapticQueue.WorkerName, worker.name)
    }
    assertSame(FluidHapticQueue.Process, FluidHapticDelivery.Viewless.queue)
    assertEquals(5, port.shots.size)
  }

  @Test
  fun `la coda piena scarta il colpo nuovo e lo conta, senza fermare chi chiama`() {
    val gate = CountDownLatch(1)
    val port = RecordingPort(primitives = false, gate = gate)
    val queue = FluidHapticQueue(idleMillis = 1_000, maxPending = 8, onWorkerStart = {})
    val haptics = queued(port, queue, clock = { 0L })
    haptics.play(FluidHapticEvent.KeyTap) // nel vibratore, bloccato
    // Da quando il filo l'ha preso l'anello ha otto posti liberi.
    awaitInFlight(queue)
    repeat(10) { haptics.play(FluidHapticEvent.KeyTap) }
    assertEquals(2L, queue.overflowed)
    gate.countDown()
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(9, port.shots.size)
  }

  /** Aspetta che il filo della coda abbia in mano il primo colpo (e l'anello sia vuoto). */
  private fun awaitInFlight(queue: FluidHapticQueue) {
    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (queue.isIdle() || queueSize(queue) > 0) {
      check(System.nanoTime() < until) { "il filo della coda non ha preso il colpo" }
      Thread.sleep(1)
    }
  }

  private fun queueSize(queue: FluidHapticQueue): Int {
    val field = FluidHapticQueue::class.java.getDeclaredField("size")
    field.isAccessible = true
    val lock = FluidHapticQueue::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(queue)
    return synchronized(lock) { field.getInt(queue) }
  }

  @Test
  fun `l'anello cresce sotto una raffica piu' lunga dei suoi posti, senza perdere niente`() {
    val gate = CountDownLatch(1)
    val port = RecordingPort(primitives = false, gate = gate)
    val queue = FluidHapticQueue(idleMillis = 1_000, onWorkerStart = {})
    var now = 0L
    val haptics = queued(port, queue, clock = { now })
    val expected = mutableListOf<String>()
    repeat(FluidHapticQueue.InitialCapacity * 3) { i ->
      now += 100
      val event = if (i % 2 == 0) FluidHapticEvent.KeyTap else FluidHapticEvent.Open
      haptics.play(event)
      expected += "platform ${FluidHapticPatterns.fallback(event)}"
    }
    gate.countDown()
    assertTrue(queue.awaitIdle(5_000))
    assertEquals(expected, port.whats())
  }
}
