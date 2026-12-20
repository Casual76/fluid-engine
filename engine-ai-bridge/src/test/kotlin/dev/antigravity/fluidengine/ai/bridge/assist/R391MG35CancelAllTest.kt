@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.1 · MG-35 · L'assistenza che si spegne (`cancelAll`) e il sì tolto (`consentChanged`) mentre una foto si consegna: quella in
 * ritardo non deve arrivare, quella già consegnata non si tocca. Le prime tre vengono dalle sonde della revisione indipendente.
 */
class R391MG35CancelAllTest {
  @get:Rule val dir = TemporaryFolder()

  private fun photos(k: P32Kit, id: String) = k.results.forOp(P32.Gallery, id).size

  private fun revoke(k: P32Kit) {
    k.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
  }

  /** Una foto sola: [during] arriva mentre il risultato si ricompone, dopo [elapsed] millisecondi dall'inizio della consegna. */
  private suspend fun TestScope.delivering(elapsed: Long, during: (P32Kit, String) -> Unit): Pair<P32Kit, String> {
    var paid = false
    lateinit var k: P32Kit
    lateinit var id: String
    val codec = object : AiAssistImageCodec by TestImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
        if (paid) {
          paid = false
          testScheduler.advanceTimeBy(elapsed)
          during(k, id)
        }
        return TestImageCodec.decode(bytes, maxPixels)
      }
    }
    k = P32Kit(this, dir.newFolder(), codec = codec)
    k.editor.script = { call -> paid = true; AiAssistImageEditOutput(call.image, call.mime) }
    val request = imageRequest(P32.png(64, 48), 64, 48)
    id = request.opId
    k.client().editImage(request)
    runCurrent()
    runCurrent()
    assertEquals(1, k.editor.calls.size)
    assertFalse("la consegna non è passata di qui", paid)
    return k to id
  }

  /** Due lavori vivi; [off] chiude il primo, che aspetta una conferma, e in quel momento il secondo passa la scadenza. */
  private suspend fun TestScope.deadlineWhileClosingAnother(off: (P32Kit) -> Unit) {
    var armed = false
    var paid = false
    lateinit var k: P32Kit
    val base = InMemoryAiAssistImageEditReceipts()
    val receipts = object : AiAssistImageEditReceipts by base {
      override fun put(receipt: AiAssistImageEditReceipt) {
        base.put(receipt)
        if (armed) { armed = false; testScheduler.advanceTimeBy(60_001) }
      }
    }
    val codec = object : AiAssistImageCodec by TestImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
        if (paid) { paid = false; armed = true; off(k) }
        return TestImageCodec.decode(bytes, maxPixels)
      }
    }
    k = P32Kit(this, dir.newFolder(), receipts = receipts, codec = codec)
    k.editor.answer = { awaitCancellation() }
    k.editor.script = { paid = true; AiAssistImageEditOutput(it.image, it.mime) }
    k.client().editImage(imageRequest(P32.png(64, 48), 64, 48, untrusted = true))
    runCurrent()
    val r = imageRequest(P32.png(64, 48), 64, 48)
    k.client().editImage(r)
    runCurrent()
    assertEquals(1, k.editor.confirmations.size)
    assertEquals(1, k.editor.calls.size)
    assertFalse("il primo lavoro non si è chiuso", armed)
    assertEquals(AiAssistImageEdit.ReasonDeliveryTimeout, base.all().single { it.opId == r.opId }.reason)
    assertEquals("la foto è arrivata lo stesso", 0, photos(k, r.opId))
  }

  @Test fun `spenta mentre scatta la scadenza la foto non arriva`() = runTest { deadlineWhileClosingAnother { it.host.cancelAll() } }

  @Test fun `il si tolto mentre scatta la scadenza la foto non arriva`() = runTest { deadlineWhileClosingAnother(::revoke) }

  /** La foto è finita e l'app ha già ricevuto `done`; `cancelAll` arriva prima che la funzione di consegna ritorni. */
  @Test fun `spenta dopo il done la foto gia consegnata resta`() = runTest {
    val k = P32Kit(this, dir.newFolder())
    val r = imageRequest(P32.png(64, 48), 64, 48)
    var done = false
    k.editor.script = { call ->
      val json = Json.parseToJsonElement(k.wire.first { "\"instruction\"" in it }) as JsonObject
      AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, k.host, P32.caller(P32.Gallery), json,
        AiAssistListener { batch -> if ("\"done\"" in batch) { done = true; k.host.cancelAll() }; true })
      AiAssistImageEditOutput(call.image, call.mime)
    }
    k.client().editImage(r)
    runCurrent()
    assertTrue("done non visto", done)
    assertEquals("cancelAll ha tolto una foto già consegnata", 1, photos(k, r.opId))
    assertNotNull(k.client().imageEditStatus(r.opId).result)
  }

  @Test fun `spenta a consegna finita la foto resta`() = runTest {
    val k = P32Kit(this, dir.newFolder())
    val r = imageRequest(P32.png(64, 48), 64, 48)
    k.client().editImage(r)
    runCurrent()
    k.host.cancelAll()
    assertEquals(1, photos(k, r.opId))
    assertNotNull(k.client().imageEditStatus(r.opId).result)
  }

  /**
   * `stop` chiamato su un lavoro che la scadenza ha chiuso un istante prima. È quello che fa `consentChanged` quando la scadenza
   * cade fra il suo controllo («è vivo») e la chiusura: in quel punto non c'è niente a cui agganciare una prova, e quindi si
   * chiama direttamente la funzione.
   */
  private fun stopTooLate(k: P32Kit, id: String, error: AiAssistError) {
    val jobs = AiAssistImageEditHost::class.java.getDeclaredField("jobs").apply { isAccessible = true }.get(k.part) as Map<*, *>
    val op = jobs[AiAssistImageEdit.receiptKey(P32.Gallery, id)]!!
    assertEquals(AiAssistImageEdit.ReasonDeliveryTimeout, k.receipts.all().single().reason)
    val stop = AiAssistImageEditHost::class.java.getDeclaredMethod("stop", op.javaClass, AiAssistError::class.java).apply { isAccessible = true }
    try { stop.invoke(k.part, op, error) } catch (e: InvocationTargetException) { throw e.targetException }
  }

  @Test fun `chi scarta e arriva un istante dopo la scadenza ferma la foto`() = runTest {
    val errors = listOf(
      AiAssistError(AiAssistError.Cancelled), AiAssistError(AiAssistError.NotAuthorized),
      AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsImageEdit)), AiAssistError(AiAssistError.ResultGone),
    )
    val arrived = errors.filter { error ->
      val (k, id) = delivering(60_001) { k, id -> stopTooLate(k, id, error) }
      photos(k, id) != 0
    }
    assertEquals("la foto è arrivata lo stesso", emptyList<String>(), arrived.map { it.code })
  }

  /** Un istante più tardi ancora: la consegna in ritardo ha già salvato la foto ed è finita, e `stop` arriva solo adesso. */
  @Test fun `chi scarta e trova la consegna in ritardo appena finita toglie la foto`() = runTest {
    val (k, id) = delivering(60_001) { _, _ -> }
    assertEquals("la consegna in ritardo non è arrivata", 1, photos(k, id))
    stopTooLate(k, id, AiAssistError(AiAssistError.Cancelled))
    assertEquals("la foto è rimasta", 0, photos(k, id))
    assertNull(k.client().imageEditStatus(id).result)
  }

  @Test fun `un interruzione del sistema dopo la scadenza lascia la foto recuperabile`() = runTest {
    for (code in listOf(AiAssistError.Interrupted, AiAssistError.Timeout)) {
      val (k, id) = delivering(60_001) { k, id -> stopTooLate(k, id, AiAssistError(code)) }
      assertEquals(code, 1, photos(k, id))
      assertNotNull(code, k.client().imageEditStatus(id).result)
    }
  }

  /** Il ricontrollo in fondo a `stop` non cambia quello che l'app legge quando la scadenza non c'entra. */
  @Test fun `entro il minuto i codici di errore restano gli stessi`() = runTest {
    fun ask(k: P32Kit, id: String) {
      AiAssistHostProvider.dispatchExtension(
        AiAssistImageEdit.MethodCancel, k.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(id), null)
    }
    val cases = listOf<Pair<String, (P32Kit, String) -> Unit>>(
      AiAssistError.Cancelled to { k, id -> ask(k, id) },
      AiAssistError.Cancelled to { k, _ -> k.host.cancelAll() },
      AiAssistError.ConsentRequired to { k, _ -> revoke(k) },
    )
    for ((code, act) in cases) {
      val (k, id) = delivering(1_000, act)
      assertEquals(0, photos(k, id))
      val receipt = k.receipts.all().single()
      assertEquals(code, receipt.outcome)
      assertNull(receipt.reason)
      assertFalse("un annullo normale non passa dallo scarto", receipt.released)
      if (code == AiAssistError.Cancelled) assertEquals(code, k.client().imageEditStatus(id).error?.code)
    }
  }
}
