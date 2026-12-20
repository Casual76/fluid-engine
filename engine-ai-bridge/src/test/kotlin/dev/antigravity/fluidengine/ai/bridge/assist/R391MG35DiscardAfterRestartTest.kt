@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.1 · MG-35 · La foto era già nell'indice, PampAI muore prima di scrivere `done`, e al riavvio l'indice non si legge. Chi
 * annulla o scarta in quel momento non deve ritrovarsi la foto quando l'indice torna leggibile.
 */
class R391MG35DiscardAfterRestartTest {
  @get:Rule val dir = TemporaryFolder()

  private val stored = InMemoryAiAssistImageEditReceipts()
  private val index = InMemoryAiAssistResultIndex()
  private val request = imageRequest(P32.png(20, 12), 20, 12)
  private val key = AiAssistImageEdit.receiptKey(P32.Gallery, request.opId)
  private var readable = false
  private val flaky = object : AiAssistResultIndex by index {
    override fun all(): List<AiAssistResultRecord> = if (readable) index.all() else throw IOException("indice occupato")
  }

  private fun ask(k: P32Kit, method: String): String = AiAssistHostProvider.dispatchExtension(
    method, k.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(request.opId), null).response.toString()

  /** PampAI di nuovo in piedi, con la foto sul disco e nell'indice ma senza poterlo leggere. */
  private suspend fun TestScope.restarted(): P32Kit {
    val first = P32Kit(this, dir.root, receipts = stored, index = index)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, request.opId, first.now(), AiAssistImageEdit.StateEditing, spent = true))
    val file = first.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(P32.png(20, 12)) }
    first.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit,
      AiAssistFileTypes.Png, file, opId = request.opId)
    first.process.cancel()
    val second = P32Kit(this, dir.root, receipts = stored, index = flaky)
    val receipt = stored.get(key)!!
    assertEquals(AiAssistError.Interrupted, receipt.outcome)
    assertNull(receipt.resultId)
    return second
  }

  /** L'indice torna leggibile: prima nello stesso processo, alla pulizia dopo, e poi a un altro riavvio. */
  private suspend fun TestScope.staysGone(k: P32Kit) {
    readable = true
    k.results.sweep()
    assertEquals("l'indice non è tornato leggibile", 1, k.results.forOp(P32.Gallery, request.opId).size)
    val status = k.client().imageEditStatus(request.opId)
    assertNull("la foto scartata è tornata", status.result)
    assertEquals(AiAssistError.Interrupted, status.error?.code)
    k.process.cancel()
    val third = P32Kit(this, dir.root, receipts = stored, index = flaky)
    assertNull("la foto scartata è tornata al riavvio", third.client().imageEditStatus(request.opId).result)
    assertTrue("dopo il riavvio nessun permesso nuovo", third.grants.isEmpty())
    assertTrue("lo scarto sta solo in memoria", stored.get(key)!!.released)
  }

  @Test fun `annullata dopo il riavvio con l indice illeggibile la foto non torna`() = runTest {
    val k = restarted()
    val before = ask(k, AiAssistImageEdit.MethodStatus)
    assertEquals("l'app legge lo stesso stato di prima", before, ask(k, AiAssistImageEdit.MethodCancel))
    assertEquals(before, ask(k, AiAssistImageEdit.MethodStatus))
    staysGone(k)
  }

  @Test fun `scartata dopo il riavvio con l indice illeggibile la foto non torna`() = runTest {
    val k = restarted()
    val before = ask(k, AiAssistImageEdit.MethodStatus)
    assertEquals("nessuna foto tolta davvero", AiAssistResultProtocol.releaseResponse(0).toString(), ask(k, AiAssistImageEdit.MethodRelease))
    assertEquals(before, ask(k, AiAssistImageEdit.MethodStatus))
    staysGone(k)
  }

  /** Controllo del banco: chi non scarta la ritrova, come prima. */
  @Test fun `senza scarto la foto torna quando l indice si legge`() = runTest {
    val k = restarted()
    readable = true
    k.results.sweep()
    assertNotNull(k.client().imageEditStatus(request.opId).result)
  }

  @Test fun `una ricevuta che non puo rinascere resta identica dopo annullo e scarto`() = runTest {
    val k = P32Kit(this, dir.root, receipts = stored, index = index)
    val base = AiAssistImageEditReceipt(key, P32.Gallery, request.opId, k.now(), AiAssistImageEdit.StateFailed, outcome = AiAssistError.Failed)
    for (receipt in listOf(base.copy(reason = AiAssistImageEdit.ReasonNotSent), base.copy(outcome = AiAssistError.Interrupted), base.copy(spent = true))) {
      for (method in listOf(AiAssistImageEdit.MethodCancel, AiAssistImageEdit.MethodRelease)) {
        stored.put(receipt)
        val before = ask(k, AiAssistImageEdit.MethodStatus)
        ask(k, method)
        assertEquals(method, receipt, stored.get(key))
        assertEquals(before, ask(k, AiAssistImageEdit.MethodStatus))
      }
    }
  }
}
