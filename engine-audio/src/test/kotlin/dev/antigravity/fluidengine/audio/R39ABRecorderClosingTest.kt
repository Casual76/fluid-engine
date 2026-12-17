package dev.antigravity.fluidengine.audio

import android.media.MediaCodec
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaCodec

/** Il codificatore che si ferma dentro la chiamata finche' la prova non apre [gate]. */
@Implements(MediaCodec::class)
class GatedCodec : ShadowMediaCodec() {
  @Implementation
  override fun native_dequeueInputBuffer(timeoutUs: Long): Int {
    if (broken) throw IllegalStateException("codificatore fermo")
    gate?.let {
      waiting.incrementAndGet()
      it.await(20, TimeUnit.SECONDS)
    }
    return super.native_dequeueInputBuffer(timeoutUs)
  }

  companion object {
    @Volatile var gate: CountDownLatch? = null

    /** Una scrittura che lancia, come un `CodecException`. */
    @Volatile var broken = false
    val waiting = AtomicInteger()
  }
}

/** R39-AB · N1: mentre `stop()` chiude, nessun altro comando mescola due registrazioni e «Annulla» annulla davvero. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [GatedCodec::class])
class R39ABRecorderClosingTest {
  @get:Rule val folder = TemporaryFolder()

  private class Mic : FluidPcmSource {
    val starts = AtomicInteger()
    @Volatile var open = false
    override var onInterrupted: (() -> Unit)? = null
    override fun start(sampleRate: Int): Boolean { starts.incrementAndGet(); open = true; return true }
    override fun read(frame: ShortArray): Int { Thread.sleep(2); frame.fill(1000); return frame.size }
    override fun stop() { open = false }
  }

  private val mic = Mic()
  private val gate = CountDownLatch(1)
  private val first get() = File(folder.root, "uno.m4a")
  private val second get() = File(folder.root, "due.m4a")

  @Before fun before() { GatedCodec.gate = null; GatedCodec.broken = false; GatedCodec.waiting.set(0) }
  @After fun after() { gate.countDown(); GatedCodec.gate = null; GatedCodec.broken = false }

  private suspend fun waitFor(what: String, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000L
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "non e' successo in tempo: $what" }
      delay(2)
    }
  }

  private suspend fun recording(trimSilence: Boolean = false): FluidAudioRecorder {
    val recorder = FluidAudioRecorder(mic, FluidRecorderConfig(format = FluidRecordingFormat.Aac, trimSilence = trimSilence))
    assertTrue(recorder.start(first))
    waitFor("un secondo di audio") { recorder.envelope.size >= 50 }
    return recorder
  }

  /** Chiude il cancello e aspetta che la chiusura (o la cattura) ci sia dentro. */
  private suspend fun held() = waitFor("il codificatore fermo") { GatedCodec.waiting.get() > 0 }

  private inline fun quick(what: String, block: () -> Unit) {
    val at = System.nanoTime()
    block()
    val millis = (System.nanoTime() - at) / 1_000_000
    assertTrue("$what ha aspettato $millis ms", millis < 1_000)
  }

  @Test fun mentreSiChiudeUnaNuovaRegistrazioneNonParteEQuellaSalvataRestaLaSua() = closingRefusesStart(failed = false)

  /** Il caso del critico: la cattura si e' fermata da sola, la persona salva e tocca subito il tasto rosso. */
  @Test fun dopoUnaCatturaFallitaLaChiusuraLentaNonLasciaRipartireIlMicrofono() = closingRefusesStart(failed = true)

  private fun closingRefusesStart(failed: Boolean) = runBlocking {
    val recorder = recording()
    if (failed) {
      GatedCodec.broken = true
      waitFor("la cattura fallita") { recorder.status.value is FluidRecorderStatus.Failed && !mic.open }
      GatedCodec.broken = false
    } else recorder.pause()
    val size = recorder.envelope.size
    val before = recorder.status.value
    assertFalse(recorder.closing.value)
    GatedCodec.gate = gate
    val saving = async(Dispatchers.Default) { recorder.stop() }
    held()
    quick("start") { assertFalse("rifiutata", recorder.start(second)) }
    assertEquals("il microfono non si e' riacceso", 1, mic.starts.get())
    assertFalse(second.exists())
    assertTrue("e si sa perche'", recorder.closing.value)
    assertEquals("rifiutare non cambia lo stato", before, recorder.status.value)
    gate.countDown()
    val saved = saving.await()
    assertNotNull("${recorder.status.value}", saved)
    assertEquals(size, saved!!.envelope.size)
    assertEquals(size * 20L, saved.durationMillis)
    assertEquals(FluidRecorderStatus.Finished(saved), recorder.status.value)
    assertFalse(recorder.closing.value)
    assertEquals(!failed, saved.complete)
    GatedCodec.gate = null
    assertTrue("finita la chiusura si ricomincia", recorder.start(second))
    recorder.discard()
    assertTrue("la prima non si tocca", first.isFile)
  }

  @Test fun annullareMentreSiChiudeCancellaSubitoPerChiGuardaEDavveroSulDisco() = runBlocking {
    for (trim in listOf(false, true)) {
      GatedCodec.gate = null
      GatedCodec.waiting.set(0)
      val door = CountDownLatch(1)
      val recorder = recording(trimSilence = trim)
      recorder.pause()
      GatedCodec.gate = door
      val saving = async(Dispatchers.Default) { recorder.stop() }
      held()
      quick("discard") { recorder.discard() }
      assertEquals(FluidRecorderStatus.Idle, recorder.status.value)
      assertEquals(0L, recorder.elapsedMillis())
      assertTrue("il file si sta ancora togliendo", recorder.closing.value)
      assertFalse("lo stesso nome si riusa solo dopo", recorder.start(first))
      door.countDown()
      assertNull("chi aspettava la registrazione sa che non c'e'", saving.await())
      assertEquals(FluidRecorderStatus.Idle, recorder.status.value)
      assertFalse(recorder.closing.value)
      assertFalse("il file non resta", first.exists())
      assertEquals("niente accanto", emptyList<String>(), folder.root.list()!!.toList())
      assertEquals(0, recorder.envelope.size)
      assertEquals(0L, recorder.elapsedMillis())
    }
  }

  /** Lo stop aspetta il thread della cattura, fermo dentro il codificatore: chi annulla dal filo principale no. */
  @Test fun annullareNonAspettaLaCatturaCheLoStopStaFermando() = runBlocking {
    val recorder = recording()
    GatedCodec.gate = gate
    held()
    val saving = async(Dispatchers.Default) { recorder.stop() }
    waitFor("lo stop e' partito") { saving.isActive }
    delay(100)
    quick("start") { assertFalse(recorder.start(second)) }
    quick("pause") { recorder.pause() }
    quick("discard") { recorder.discard() }
    assertEquals(FluidRecorderStatus.Idle, recorder.status.value)
    gate.countDown()
    assertNull(saving.await())
    assertEquals(FluidRecorderStatus.Idle, recorder.status.value)
    assertFalse(first.exists())
    assertFalse("il microfono e' spento", mic.open)
    assertEquals(0, recorder.envelope.size)
  }

  @Test fun dueStopConsegnanoLaStessaRegistrazione() = runBlocking {
    val recorder = recording()
    recorder.pause()
    GatedCodec.gate = gate
    val one = async(Dispatchers.Default) { recorder.stop() }
    held()
    val two = async(Dispatchers.Default) { recorder.stop() }
    delay(100)
    gate.countDown()
    val saved = one.await()
    assertNotNull(saved)
    assertEquals(saved, two.await())
    assertNull("dopo non c'e' piu' niente da fermare", recorder.stop())
  }

  @Test fun pausaRipresaERiposoNonToccanoLaChiusura() = runBlocking {
    val recorder = recording()
    recorder.pause()
    GatedCodec.gate = gate
    val saving = async(Dispatchers.Default) { recorder.stop() }
    held()
    quick("resume") { assertFalse(recorder.resume()) }
    quick("pause") { recorder.pause() }
    quick("reset") { recorder.reset() }
    mic.onInterrupted?.invoke()
    assertEquals("il microfono resta spento", 1, mic.starts.get())
    gate.countDown()
    val saved = saving.await()
    assertNotNull(saved)
    assertEquals(FluidRecorderStatus.Finished(saved!!), recorder.status.value)
    assertTrue(first.isFile)
  }

  /** Chi smette di aspettare lo stop non perde la registrazione, e non lascia il registratore chiuso. */
  @Test fun chiSmetteDiAspettareTrovaLaRegistrazioneNelloStato() = runBlocking {
    val recorder = recording()
    recorder.pause()
    GatedCodec.gate = gate
    val waiting = launch(Dispatchers.Default) { recorder.stop() }
    held()
    waiting.cancel()
    gate.countDown()
    waiting.cancelAndJoin()
    waitFor("la fine") { recorder.status.value is FluidRecorderStatus.Finished }
    GatedCodec.gate = null
    assertTrue(recorder.start(second))
    recorder.discard()
    assertTrue(first.isFile)
  }
}
