package dev.antigravity.fluidengine.audio

import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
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

/**
 * R39-AB · C1: quando la persona ha chiesto di salvare, la pulizia di una schermata che se ne va non cancella niente. Le
 * uscite sono quelle delle app: Indietro, la rotazione, l'app in sfondo. Solo chiamate che c'erano gia' nella R38.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [GatedCodec::class])
class R39ABRecorderLeaveTest {
  @get:Rule val folder = TemporaryFolder()

  private class Mic : FluidPcmSource {
    @Volatile var open = false
    override var onInterrupted: (() -> Unit)? = null
    override fun start(sampleRate: Int): Boolean { open = true; return true }
    override fun read(frame: ShortArray): Int { Thread.sleep(1); frame.fill(1000); return frame.size }
    override fun stop() { open = false }
  }

  private val gate = CountDownLatch(1)

  @Before fun before() { GatedCodec.gate = null; GatedCodec.broken = false; GatedCodec.waiting.set(0) }
  @After fun after() { gate.countDown(); GatedCodec.gate = null; GatedCodec.broken = false }

  private suspend fun waitFor(what: String, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000L
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "non e' successo in tempo: $what" }
      delay(1)
    }
  }

  private suspend fun recording(file: File, format: FluidRecordingFormat = FluidRecordingFormat.Aac): FluidAudioRecorder {
    val recorder = FluidAudioRecorder(Mic(), FluidRecorderConfig(format = format))
    assertTrue(recorder.start(file))
    waitFor("un secondo di audio") { recorder.envelope.size >= 50 }
    return recorder
  }

  /**
   * Finita la chiusura, la registrazione e' sul disco con la sua onda. Si guarda il disco e non solo lo stato: se il
   * salvataggio finisce prima dell'uscita, il `reset()` della pulizia riporta lo stato a riposo, ed e' giusto.
   */
  private suspend fun kept(what: String, recorder: FluidAudioRecorder, file: File) {
    waitFor("$what chiusa") { !recorder.closing.value }
    assertTrue("$what: il file", file.isFile && file.length() > 44)
    val shape = FluidAudioEnvelopes.load(file)
    assertTrue("$what: l'onda dura ${shape?.durationMillis}", shape != null && shape.durationMillis >= 1_000L)
    (recorder.status.value as? FluidRecorderStatus.Finished)?.let { assertTrue(what, it.recording.complete) }
  }

  /** La pulizia di `onDispose` o di `onCleared`, come nella galleria: il lavoro della schermata si annulla, il resto si butta. */
  private fun leave(recorder: FluidAudioRecorder, screen: CoroutineScope) {
    screen.cancel()
    val status = recorder.status.value
    if (status is FluidRecorderStatus.Recording || status is FluidRecorderStatus.Paused) recorder.discard()
    recorder.reset()
  }

  private val exits = mapOf<String, suspend (FluidAudioRecorder, CoroutineScope) -> Unit>(
    "indietro" to { recorder, screen -> leave(recorder, screen) },
    // La schermata rinasce con un registratore suo.
    "rotazione" to { recorder, screen ->
      leave(recorder, screen)
      val other = recording(File(folder.root, "altra"))
      other.discard()
    },
    // L'app in sfondo mette in pausa, e poi il sistema chiude la schermata.
    "sfondo" to { recorder, screen ->
      recorder.pause()
      leave(recorder, screen)
    },
  )

  @Test fun uscireMentreSiSalvaTieneLaRegistrazione() = runBlocking {
    for ((name, exit) in exits) for (format in FluidRecordingFormat.entries) {
      GatedCodec.gate = null
      GatedCodec.waiting.set(0)
      val file = File(folder.root, "$name-$format")
      val recorder = recording(file, format)
      val screen = CoroutineScope(Dispatchers.Default + Job())
      val door = CountDownLatch(1)
      if (format == FluidRecordingFormat.Aac) GatedCodec.gate = door
      screen.launch(start = CoroutineStart.UNDISPATCHED) { recorder.stop() }
      if (format == FluidRecordingFormat.Aac) waitFor("la chiusura") { GatedCodec.waiting.get() > 0 }
      // La rotazione apre un altro codificatore: il cancello fermerebbe anche quello.
      if (name == "rotazione") door.countDown()
      exit(recorder, screen)
      door.countDown()
      kept("$name $format", recorder, file)
      // Col cancello chiuso fino a dopo l'uscita, la registrazione si ritrova anche nello stato.
      if (format == FluidRecordingFormat.Aac && name != "rotazione") {
        assertTrue("$name: ${recorder.status.value}", recorder.status.value is FluidRecorderStatus.Finished)
      }
      recorder.discard()
      assertTrue("consegnata, e' dell'app", file.isFile)
    }
  }

  /** «Fine» e Indietro nello stesso istante: `stop()` e' stato chiamato, ma il lavoro in fondo non e' ancora partito. */
  @Test fun laRichiestaDiSalvareValeDallaChiamata() = runBlocking {
    for (format in FluidRecordingFormat.entries) repeat(20) { n ->
      val file = File(folder.root, "subito-$format-$n")
      val recorder = recording(file, format)
      val screen = CoroutineScope(Dispatchers.Unconfined + Job())
      screen.launch(start = CoroutineStart.UNDISPATCHED) { recorder.stop() }
      leave(recorder, screen)
      kept("$format $n", recorder, file)
    }
  }

  /** Dopo una cattura fallita il file a meta' si tiene solo con `stop()` (26 novembre): chiesto quello, `reset()` aspetta. */
  @Test fun riposoDuranteLaChiusuraDiUnaCatturaFallitaNonLaButta() = runBlocking {
    val file = File(folder.root, "fallita.m4a")
    val recorder = recording(file)
    GatedCodec.broken = true
    waitFor("la cattura fallita") { recorder.status.value is FluidRecorderStatus.Failed }
    GatedCodec.broken = false
    GatedCodec.gate = gate
    val saving = async(Dispatchers.Default) { recorder.stop() }
    waitFor("la chiusura") { GatedCodec.waiting.get() > 0 }
    recorder.reset()
    assertTrue("$file", file.isFile)
    gate.countDown()
    val saved = saving.await()
    assertNotNull("${recorder.status.value}", saved)
    assertFalse(saved!!.complete)
    assertTrue(file.isFile)
    assertEquals(FluidRecorderStatus.Finished(saved), recorder.status.value)
  }

  /** Chi non ha chiesto di salvare butta come prima, e chi chiede di salvare dopo avere buttato non trova niente. */
  @Test fun senzaUnaRichiestaDiSalvareSiButta() = runBlocking {
    for (paused in listOf(false, true)) {
      val file = File(folder.root, "via-$paused")
      val recorder = recording(file)
      if (paused) recorder.pause()
      recorder.discard()
      assertFalse(file.exists())
      assertEquals(FluidRecorderStatus.Idle, recorder.status.value)
      assertNull(recorder.stop())
      assertTrue("si ricomincia subito", recorder.start(file))
      recorder.discard()
    }
  }
}
