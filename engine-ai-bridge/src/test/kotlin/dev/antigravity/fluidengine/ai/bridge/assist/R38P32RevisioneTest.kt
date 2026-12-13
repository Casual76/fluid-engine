package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * REVISIONE del pacchetto 9 (P-32): prove temporanee dei rilievi. Ognuna dice il comportamento **giusto**: rossa = difetto
 * confermato. La R2b e' verde: e' la prova che mancava perche' il controllo `editing` del lavoratore conti.
 */
class R38P32RevisioneTest {
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p32rev").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun small() = P32.png(64, 48)

  /** R1 · A2: gratuita all'accettazione, a pagamento all'invio: la guardia PA-06 rilegge il modello ma non chiede il sì. */
  @Test fun `R1 il costo passa a pagamento fra accettazione e invio - niente spesa senza il si`() = runTest {
    val work = FakeWork().apply { start = false }
    val kit = P32Kit(this, dir, work = work)
    val req = imageRequest(small(), 64, 48)
    kit.client().editImage(req)
    runCurrent()
    assertTrue(kit.editor.confirmations.isEmpty())
    assertEquals(1, work.enqueued.size)
    // L'utente cambia il modello in «Modelli» (ora a pagamento) mentre il lavoro aspetta di partire.
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostPaid, service = "Gemini")
    kit.part!!.runWork(P32.Gallery, req.opId)
    advanceUntilIdle()
    assertTrue(
      "chiamato un modello a pagamento senza conferma: calls=${kit.editor.calls.size}, conferme=${kit.editor.confirmations.size}",
      kit.editor.calls.isEmpty() || kit.editor.confirmations.isNotEmpty(),
    )
  }

  /** R2 · Il lavoratore fermato da WorkManager prima della rete e rilanciato nello stesso processo: la modifica resta appesa. */
  @Test fun `R2 lavoratore fermato prima di editing e rilanciato - la modifica deve finire`() = runTest {
    val work = FakeWork().apply { start = false }
    val kit = P32Kit(this, dir, work = work)
    val client = kit.client()
    val req = imageRequest(small(), 64, 48)
    client.editImage(req)
    runCurrent()
    val worker = kit.process.launch(UnconfinedTestDispatcher(testScheduler)) { kit.part!!.runWork(P32.Gallery, req.opId) }
    worker.cancel() // onStopped: il lavoratore e' sospeso in withContext(io) { plan }
    runCurrent()
    assertTrue(kit.editor.calls.isEmpty())
    assertEquals(AiAssistImageEditWorkResult.Failure, kit.part!!.runWork(P32.Gallery, req.opId))
    advanceUntilIdle()
    val s = client.imageEditStatus(req.opId)
    assertEquals("posti delle domande occupati per sempre", 0, kit.host.inFlight(P32.Gallery))
    assertTrue("stato mai finito: phase=${s.phase} error=${s.error}", s.finished)
  }

  /** R2b · (verde) Fermato durante la chiamata e rilanciato nello stesso processo: interrupted con la spesa, una chiamata. */
  @Test fun `R2b lavoratore fermato durante editing e rilanciato nello stesso processo - interrupted, una sola chiamata`() = runTest {
    val work = FakeWork().apply { start = false }
    val kit = P32Kit(this, dir, work = work)
    kit.editor.script = { awaitCancellation() }
    val client = kit.client()
    val req = imageRequest(small(), 64, 48)
    client.editImage(req)
    runCurrent()
    val worker = kit.process.launch(UnconfinedTestDispatcher(testScheduler)) { kit.part!!.runWork(P32.Gallery, req.opId) }
    runCurrent()
    assertEquals(1, kit.editor.calls.size)
    worker.cancel()
    runCurrent()
    assertEquals(AiAssistImageEditWorkResult.Failure, kit.part!!.runWork(P32.Gallery, req.opId))
    advanceUntilIdle()
    val s = client.imageEditStatus(req.opId)
    assertEquals(AiAssistError.Interrupted, s.error?.code)
    assertTrue(s.spent)
    assertEquals(1, kit.editor.calls.size)
    assertEquals(0, kit.host.inFlight(P32.Gallery))
    assertTrue(kit.tempsEmpty())
  }

  /** R3 · Un OutOfMemoryError nella decodifica della maschera (una maschera da 50 MP) esce dalla coroutine dell'ospite. */
  @Test fun `R3 memoria finita nella maschera - errore chiuso, niente eccezione fuori`() = runTest {
    val escaped = Collections.synchronizedList(ArrayList<Throwable>())
    val oom = object : AiAssistImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster =
        if (maxPixels == 50_000_000L) throw OutOfMemoryError("finto: maschera da 50 MP") else TestImageCodec.decode(bytes, maxPixels)
      override fun encode(raster: AiAssistRaster, mime: String, quality: Int) = TestImageCodec.encode(raster, mime, quality)
    }
    val process = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, e -> escaped += e })
    val kit = P32Kit(this, dir, codec = oom, process = process)
    val client = kit.client()
    val req = imageRequest(P32.png(400, 300), 400, 300, mask = P32.mask(400, 300) { x, y -> x in 10..20 && y in 10..20 })
    client.editImage(req)
    advanceUntilIdle()
    val s = client.imageEditStatus(req.opId)
    assertTrue("eccezioni uscite dalla coroutine (in PampAI: processo chiuso): $escaped", escaped.isEmpty())
    assertTrue("stato mai finito: phase=${s.phase}", s.finished)
  }

  /** R4 · Una zona piccola sparisce riducendo la maschera a maxOutputPixels: si paga e torna l'originale. */
  @Test fun `R4 maschera piccola che sparisce nella riduzione - mask_empty prima della spesa, non una copia uguale pagata`() = runTest {
    val kit = P32Kit(this, dir, limits = AiAssistImageEditLimits(maxOutputPixels = 10_000))
    kit.editor.script = { call -> AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, null, "S", "M") }
    val client = kit.client()
    val req = imageRequest(P32.png(400, 300), 400, 300, mask = P32.mask(400, 300) { x, y -> x == 1 && y == 1 })
    client.editImage(req)
    advanceUntilIdle()
    val p = client.imageEditStatus(req.opId)
    val red = p.result?.let { r -> P32.decode(kit.open(r.ref)).pixels.count { it == P32.Red } } ?: -1
    assertTrue(
      "chiamate=${kit.editor.calls.size} (${kit.editor.calls.firstOrNull()?.let { "${it.width}x${it.height}" }}), spent=${p.spent}, pixel rossi nella copia=$red",
      (p.result == null && kit.editor.calls.isEmpty()) || red > 0,
    )
  }

  /** R5 · Tre image_edit insieme dalla stessa app: limitRefusal sotto il lucchetto, ma l'op entra in `jobs` dopo la ricevuta. */
  @Test fun `R5 tre richieste insieme dalla stessa app - al piu' una in corso e una in coda`() = runTest {
    val latch = CountDownLatch(3)
    val inner = InMemoryAiAssistImageEditReceipts()
    val slow = object : AiAssistImageEditReceipts by inner {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateAccepted) { latch.countDown(); latch.await(2, TimeUnit.SECONDS) }
        inner.put(receipt)
      }
    }
    val kit = P32Kit(this, dir, receipts = slow)
    val outs = Collections.synchronizedList(ArrayList<String>())
    val threads = (1..3).map { n ->
      thread {
        val json = AiAssistImageEditWire.request(imageRequest(small(), 64, 48), "content://${P32.Gallery}.ai.attach/f/x$n", null)
        outs += AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, kit.host, P32.caller(P32.Gallery), json, null).response.toString()
      }
    }
    threads.forEach { it.join() }
    val accepted = outs.count { "requestId" in it && "error" !in it }
    kit.process.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    assertTrue("accettate $accepted su 3 (limite 1 in corso + 1 in coda per app): $outs", accepted <= 2)
  }
}
