@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P109FinishTest {
  @get:Rule val dir = TemporaryFolder()

  /** Il lavoratore fermato da Android in [point], dopo che il servizio ha risposto (la foto è pagata). */
  private fun TestScope.stopAt(point: String, relaunch: Boolean = false): Pair<P32Kit, String> {
    val stored = InMemoryAiAssistImageEditReceipts()
    val mem = InMemoryAiAssistResultIndex()
    var job: Job? = null
    var paid = false
    lateinit var k: P32Kit
    lateinit var id: String
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        stored.put(receipt)
        if (point == "misura" && paid && receipt.state == AiAssistImageEdit.StateEditing && receipt.width != null) job?.cancel()
        if (point == "done" && receipt.state == AiAssistImageEdit.StateDone) job?.cancel()
      }
    }
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) {
        if (point == "indice") { job?.cancel(); if (relaunch) { job = null; runBlocking { k.part!!.runWork(P32.Gallery, id) } } }
        mem.put(record)
      }
    }
    val codec = object : AiAssistImageCodec by TestImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
        if (point == "ricomposizione" && paid) job?.cancel()
        return TestImageCodec.decode(bytes, maxPixels)
      }
    }
    k = P32Kit(this, dir.root, receipts = receipts, index = index, work = FakeWork().apply { start = false }, codec = codec)
    k.editor.script = { call -> paid = true; AiAssistImageEditOutput(call.image, call.mime) }
    val r = imageRequest(P32.png(16, 12), 16, 12)
    id = r.opId
    launch { k.client().editImage(r) }
    runCurrent()
    job = k.process.launch { k.part!!.runWork(P32.Gallery, r.opId) }
    runCurrent()
    return k to r.opId
  }

  private suspend fun TestScope.verify(point: String, relaunch: Boolean = false) {
    val (k, id) = stopAt(point, relaunch)
    val s = k.client().imageEditStatus(id)
    advanceTimeBy(61_000); runCurrent()
    val later = k.client().imageEditStatus(id)
    assertNotNull(s.result)
    assertTrue(s.spent)
    assertTrue(s.result!!.ref.id == later.result?.ref?.id)
    assertEquals(1, k.editor.calls.size)
    assertTrue(k.wire.none { "\"type\":\"failed\"" in it })
    assertEquals(AiAssistImageEdit.StateDone, k.receipts.all().single().state)
  }

  @Test fun g1_stopDuranteRicomposizione() = runTest { verify("ricomposizione") }
  @Test fun g2_stopPrimaDiPubblicare() = runTest { verify("misura") }
  @Test fun g3_stopSuIndice() = runTest { verify("indice") }
  @Test fun g4_stopSuDone() = runTest { verify("done") }
  @Test fun g5_rilancioMentreIlPrimoPubblica() = runTest { verify("indice", relaunch = true) }

  @Test fun h_releaseMentreLavora() = runTest {
    val k = P32Kit(this, dir.root)
    val go = CompletableDeferred<Unit>()
    k.editor.script = { go.await(); AiAssistImageEditOutput(it.image, it.mime) }
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val reply = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodRelease, k.host, P32.caller(P32.Gallery),
      AiAssistImageEditWire.statusRequest(id), null).response
    assertEquals(AiAssistResultProtocol.releaseResponse(0), reply)
    go.complete(Unit); runCurrent()
    val s = k.client().imageEditStatus(id)
    assertNotNull(s.result)
    assertFalse(k.receipts.all().single().released)
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun n_annulloMentreLoStatoRecupera() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    var puts = 0
    lateinit var k: P32Kit
    lateinit var id: String
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) {
        if (++puts <= 2) throw java.io.IOException()
        if (puts == 3) AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodCancel, k.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(id), null)
        mem.put(record)
      }
    }
    k = P32Kit(this, dir.root, index = index)
    val r = imageRequest(P32.png(16, 12), 16, 12); id = r.opId
    k.client().editImage(r); runCurrent()
    val s = k.client().imageEditStatus(id)
    advanceTimeBy(61_000); runCurrent()
    val later = k.client().imageEditStatus(id)
    assertNull(s.result); assertNull(later.result); assertTrue(mem.all().isEmpty())
  }

  @Test fun rilascioDalloStessoClienteLasciaApertoIlCanale() = runTest {
    val k = P32Kit(this, dir.root)
    val go = CompletableDeferred<Unit>()
    k.editor.script = { go.await(); AiAssistImageEditOutput(it.image, it.mime) }
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val live = c.imageEdits.getValue(id)
    assertTrue(c.releaseImageEdit(id))
    assertSame(live, c.imageEdits[id])
    go.complete(Unit)
    runCurrent()
    assertTrue(live.state.value.done)
    assertTrue(c.releaseImageEdit(id))
    assertFalse(c.imageEdits.containsKey(id))
    assertTrue(k.index.all().isEmpty())
  }

  @Test fun lavoratoreDoppioDuranteLaReteNonChiudeIlPrimo() = runTest {
    val k = P32Kit(this, dir.root)
    val go = CompletableDeferred<Unit>()
    k.editor.script = { go.await(); AiAssistImageEditOutput(it.image, it.mime) }
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    assertEquals(AiAssistImageEditWorkResult.Failure, k.part!!.runWork(P32.Gallery, id))
    assertEquals(AiAssistImageEdit.StateEditing, k.receipts.all().single().state)
    go.complete(Unit)
    runCurrent()
    assertTrue(c.imageEditStatus(id).done)
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun annulloEsplicitoFraRispostaEPubblicazioneNonConsegna() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    lateinit var k: P32Kit
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        stored.put(receipt)
        if (receipt.state == AiAssistImageEdit.StateEditing && receipt.width != null) k.part!!.cancelAll()
      }
    }
    k = P32Kit(this, dir.root, receipts = receipts)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val state = c.imageEditStatus(id)
    assertEquals(AiAssistError.Cancelled, state.error?.code)
    assertTrue(state.spent)
    assertTrue(k.grants.isEmpty())
    assertTrue(k.index.all().isEmpty())
    assertTrue(k.tempsEmpty())
  }

  @Test fun seIlDiscoNonRispondeLaConsegnaScadeESiLiberaIlPosto() = runTest {
    val io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
    val waiting = ArrayList<Runnable>()
    var pause = false
    val gate = object : kotlinx.coroutines.CoroutineDispatcher() {
      override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
        if (pause) waiting += block else io.dispatch(context, block)
      }
    }
    val b = EditBench(this, dir.root, io = gate)
    b.kit.editor.script = { call ->
      pause = true
      AiAssistImageEditOutput(call.image, call.mime)
    }
    b.start()
    runCurrent()
    assertTrue(waiting.isNotEmpty())
    advanceTimeBy(59_999)
    runCurrent()
    assertEquals(1, b.host.inFlight(P32.Gallery))
    advanceTimeBy(2)
    runCurrent()
    val receipt = b.kit.receipts.all().single()
    assertEquals(AiAssistError.Timeout, receipt.outcome)
    assertEquals("delivery_timeout", receipt.reason)
    assertTrue(receipt.spent)
    assertEquals(0, b.host.inFlight(P32.Gallery))
    val progress = b.kit.wire.fold(AiAssistImageEditProgress(b.request.opId), AiAssistImageEditWire::fold)
    assertTrue(progress.spent)
    assertEquals(receipt.reason, progress.error?.reason)
    assertNotEquals(AiAssistImageEdit.ActionRetry, AiAssistImageEdit.actionFor(progress.error!!))
    pause = false
    waiting.forEach { it.run() }
    runCurrent()
    assertTrue(b.kit.index.all().isEmpty())
    assertEquals(receipt, b.kit.receipts.all().single())
    assertEquals(1, b.kit.editor.calls.size)
  }

  @Test fun rilancioPrimaDellaReteNonFermaIlPrimoLavoratore() = runTest {
    val k = P32Kit(this, dir.root, work = FakeWork().apply { start = false })
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val part = k.part!!
    val worker = k.process.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
      part.runWork(P32.Gallery, id)
    }
    assertFalse(worker.isCompleted)
    assertEquals(AiAssistImageEditWorkResult.Failure, part.runWork(P32.Gallery, id))
    runCurrent()
    assertTrue(c.imageEditStatus(id).done)
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun indiceTardivoRecuperabileDopoLaScadenza() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    val stored = InMemoryAiAssistImageEditReceipts()
    var reason: String? = null
    var first = true
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) {
        if (first) {
          first = false
          // Il tempo della consegna scade mentre la pubblicazione è già entrata nell'indice.
          testScheduler.advanceTimeBy(60_001)
          reason = stored.all().single().reason
        }
        mem.put(record)
      }
    }
    val k = P32Kit(this, dir.root, receipts = stored, index = index)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    runCurrent()
    assertEquals("delivery_timeout", reason)
    assertTrue(c.imageEditStatus(id).done)
    assertEquals(1, k.editor.calls.size)
    assertEquals(1, mem.all().size)
    c.cancelImageEdit(id)
    assertTrue(mem.all().isEmpty())
  }
}
