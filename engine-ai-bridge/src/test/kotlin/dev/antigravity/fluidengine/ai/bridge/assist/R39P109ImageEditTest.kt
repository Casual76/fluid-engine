@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P109ImageEditTest {
  @get:Rule val dir = TemporaryFolder()
  private val stored = InMemoryAiAssistImageEditReceipts()
  private val index = InMemoryAiAssistResultIndex()
  private val request = imageRequest(P32.png(24, 16), 24, 16)
  private val noDone = object : AiAssistImageEditReceipts by stored {
    override fun put(receipt: AiAssistImageEditReceipt) {
      if (receipt.state == AiAssistImageEdit.StateDone) throw IOException()
      stored.put(receipt)
    }
  }

  @Test fun seFallisceLaRicevutaFinaleIlRisultatoRestaAncheDopoIlRiavvio() = runTest {
    val first = P32Kit(this, dir.root, receipts = noDone, index = index)
    val client = first.client()
    client.editImage(request)
    runCurrent()
    val id = index.all().single().id
    assertEquals(id, client.imageEditStatus(request.opId).result?.ref?.id)
    first.process.cancel()
    val second = P32Kit(this, dir.root, receipts = noDone, index = index)
    val again = second.client()
    val result = again.imageEditStatus(request.opId).result
    assertEquals(id, result?.ref?.id)
    assertEquals(24, result!!.width)
    assertEquals(16, result.height)
    assertArrayEquals(P32.png(24, 16), second.open(result.ref))
    assertTrue((again.editImage(request) as AiAssistImageEditStart.Started).duplicate)
    assertEquals(AiAssistImageEditWorkResult.Failure, second.part!!.runWork(P32.Gallery, request.opId))
    assertEquals(id, again.imageEditStatus(request.opId).result?.ref?.id)
    assertTrue(again.releaseImageEdit(request.opId))
    assertNull(again.imageEditStatus(request.opId).result)
    assertTrue(index.all().isEmpty())
    assertEquals(1, first.editor.calls.size)
    assertTrue(second.editor.calls.isEmpty())
  }

  @Test fun cadutaFraPubblicazioneERicevutaR38() = runTest {
    val first = P32Kit(this, dir.root, receipts = stored, index = index)
    // Stato su disco della R38 all'istante della caduta, senza la misura sulla ricevuta.
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, request.opId)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, request.opId, first.now(), "editing",
      spent = true, service = "Servizio", model = "Modello", cost = "paid"))
    val file = first.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(P32.png(20, 12)) }
    val result = first.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit,
      AiAssistFileTypes.Png, file, opId = request.opId)
    first.process.cancel()
    val second = P32Kit(this, dir.root, receipts = stored, index = index)
    val status = second.client().imageEditStatus(request.opId)
    assertEquals(result.id, status.result?.ref?.id)
    assertEquals(20, status.result!!.width)
    assertEquals(12, status.result!!.height)
    assertEquals("Modello", status.result!!.model)
    assertEquals(result.id, stored.get(key)?.resultId)
    assertTrue(status.spent)
    assertTrue(second.editor.calls.isEmpty())
  }

  @Test fun stessoOpIdDiAltraAppOAltroTipoNonRecuperaNulla() = runTest {
    val first = P32Kit(this, dir.root, receipts = stored, index = index)
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, request.opId)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, request.opId, first.now(), "editing", spent = true))
    for ((app, kind) in listOf(P32.Keyboard to AiAssistResult.KindEdit, P32.Gallery to AiAssistResult.KindTranscript)) {
      val file = first.results.newFile(kind).apply { writeBytes(P32.png(24, 16)) }
      first.results.publish(app, kind, AiAssistFileTypes.Png, file, opId = request.opId)
    }
    first.process.cancel()
    val second = P32Kit(this, dir.root, receipts = stored, index = index)
    val status = second.client().imageEditStatus(request.opId)
    assertEquals(AiAssistError.Interrupted, status.error?.code)
    assertTrue(status.spent)
    assertNull(status.result)
    assertTrue(second.grants.isEmpty())
  }

  @Test fun indiceNonScrittoNonSiAnnunciaUnaConsegnaDurevole() = runTest {
    val unavailable = object : AiAssistResultIndex by index {
      override fun put(record: AiAssistResultRecord) = throw IOException()
    }
    val k = P32Kit(this, dir.root, receipts = stored, index = unavailable)
    k.client().editImage(request)
    runCurrent()
    assertTrue(k.wire.none { "\"type\":\"done\"" in it })
    assertTrue(stored.all().single().spent)
    assertNotEquals(AiAssistImageEdit.StateDone, stored.all().single().state)
  }

  @Test fun dopoErroreTransitorioDiIndiceRecuperoEAnnullamentoNonLascianoLaFoto() = runTest {
    var available = false
    val delayed = object : AiAssistResultIndex by index {
      override fun put(record: AiAssistResultRecord) {
        if (!available) throw IOException()
        index.put(record)
      }
    }
    val k = P32Kit(this, dir.root, receipts = stored, index = delayed)
    val c = k.client()
    c.editImage(request)
    runCurrent()
    assertEquals(AiAssistError.NoSpace, c.imageEditStatus(request.opId).error?.code)
    available = true
    val result = c.imageEditStatus(request.opId).result!!
    assertEquals(24, result.width)
    assertTrue(index.all().single().id == result.ref.id)
    c.cancelImageEdit(request.opId)
    assertNull(c.imageEditStatus(request.opId).result)
    assertTrue(index.all().isEmpty())
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun unaRevocaDopoIlRecuperoNonRinnovaIlPermesso() = runTest {
    val first = P32Kit(this, dir.root, receipts = noDone, index = index)
    first.client().editImage(request)
    runCurrent()
    first.process.cancel()
    val second = P32Kit(this, dir.root, receipts = noDone, index = index)
    second.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertNull(second.client().imageEditStatus(request.opId).result)
    assertTrue(second.grants.isEmpty())
    assertTrue(second.editor.calls.isEmpty())
  }
}
