@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P108ReviewTest {
  @get:Rule val dir = TemporaryFolder()

  private fun statusOf(host: AiAssistHost, pkg: String, opId: String, method: String = AiAssistImageEdit.MethodStatus) =
    AiAssistImageEditWire.progressOf(opId, AiAssistHostProvider.dispatchExtension(method, host, P32.caller(pkg),
      AiAssistImageEditWire.statusRequest(opId), null).response)

  @Test fun a_annulloMentreLaRichiestaEntra() = runTest {
    val r = imageRequest(P32.png(16, 12), 16, 12)
    lateinit var b: EditBench
    var cancelled: AiAssistImageEditProgress? = null
    var sent = 0
    val editor = object : AiAssistImageEditor {
      override fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities {
        if (cancelled == null) cancelled = statusOf(b.host, P32.Keyboard, r.opId, AiAssistImageEdit.MethodCancel)
        return AiAssistImageEditCapabilities(service = "S", model = "M", cost = "paid")
      }
      override suspend fun confirm(request: AiAssistImageEditConfirmation) = error("non chiesto")
      override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput { sent++; return AiAssistImageEditOutput(call.image, call.mime) }
    }
    b = EditBench(this, dir.root, editor)
    val h = b.kit.sides.getValue(P32.Keyboard).offer(r.image.source, P32.PampAI, P32.pampai.uid)
    AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, b.host, P32.caller(P32.Keyboard), AiAssistImageEditWire.request(r, h.uri, null), null)
    runCurrent()
    assertEquals(AiAssistError.Cancelled, cancelled!!.error?.code)
    assertEquals(0, sent)
  }

  @Test fun annulloDuranteIngressoDiUnaFotoGiaInPampAI() = runTest {
    val pkg = P32.Keyboard
    val id = AiAssistImageEdit.newOpId()
    val k = P32Kit(this, dir.root, withPart = false)
    lateinit var host: AiAssistHost
    var cancelled: AiAssistImageEditProgress? = null
    val editor = object : AiAssistImageEditor by k.editor {
      override fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities {
        if (cancelled == null) cancelled = statusOf(host, pkg, id, AiAssistImageEdit.MethodCancel)
        return k.editor.caps
      }
    }
    val io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
    val part = AiAssistImageEditHost(editor, k.reader, k.temps, k.receipts, codec = TestImageCodec,
      scope = k.process, wallClock = k.now, io = io)
    val images = AiAssistImagesHost(codec = TestImageCodec, temps = DirectoryAiAssistImageTemps(dir.newFolder()),
      scope = k.process, io = io, wallClock = k.now)
    host = AiAssistHost(ScriptedExecutor { _, _ -> }, k.consents, scope = k.process,
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = k.results, parts = listOf(images, part))
    val source = images.registerEditResult(pkg, AiAssistImageEdit.newOpId(), P32.png(16, 12), AiAssistFileTypes.Png, 16, 12)
    val start = part.startFor(P32.caller(pkg), AiAssistImageEditSource.Held(source.resultId, source.itemId),
      "colora", AiAssistOrigin.Foreground, false, id, "it")
    runCurrent()
    assertEquals(AiAssistError.Cancelled, cancelled?.error?.code)
    assertTrue(k.editor.calls.isEmpty())
    assertEquals(AiAssistError.Cancelled, (start as? AiAssistImageEditStart.Refused)?.error?.code)
    assertFalse(k.receipts.all().single().accepted)
    assertEquals(0, host.inFlight(pkg))
  }

  @Test fun cancellazioneCheScriveDopoLaRegistrazioneDelLavoro() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    lateinit var b: EditBench
    var entered = false
    val receiptStore = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (!receipt.accepted && !entered) {
          entered = true
          b.start()
        }
        stored.put(receipt)
      }
    }
    b = EditBench(this, dir.root, receipts = receiptStore)
    val status = statusOf(b.host, P32.Gallery, b.request.opId, AiAssistImageEdit.MethodCancel)
    runCurrent()
    assertEquals(AiAssistError.Cancelled, status.error?.code)
    assertTrue(entered)
    assertTrue(b.kit.editor.calls.isEmpty())
    assertEquals(AiAssistError.Cancelled, stored.all().single().outcome)
  }

  @Test fun cambioDiSoloCostoFraDueClassiCheRichiedonoConferma() = runTest {
    val k = P32Kit(this, dir.root)
    k.editor.caps = k.editor.caps.copy(cost = AiAssistImageEdit.CostPaid)
    k.editor.answer = { k.editor.caps = k.editor.caps.copy(cost = AiAssistImageEdit.CostUnknown); true }
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val status = c.imageEditStatus(id)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, status.error?.reason)
    assertFalse(status.spent)
    assertTrue(k.editor.calls.isEmpty())
  }

  @Test fun costoFuoriVocabolarioConTettoSiTrattaComeSconosciuto() = runTest {
    val k = P32Kit(this, dir.root)
    k.editor.caps = k.editor.caps.copy(cost = "imprevisto", spendingCapActive = true)
    val result = k.client().editImage(imageRequest(P32.png(16, 12), 16, 12))
    runCurrent()
    assertEquals(AiAssistError.PriceUnknownWithCap, (result as? AiAssistImageEditStart.Refused)?.error?.code)
    assertTrue(k.opened.isEmpty())
  }

  @Test fun annulloDuranteScheduledRestaUltimaRicevuta() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    lateinit var k: P32Kit
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateScheduled) k.part!!.cancelAll()
        stored.put(receipt)
      }
    }
    k = P32Kit(this, dir.root, receipts = receipts)
    k.client().editImage(imageRequest(P32.png(16, 12), 16, 12))
    runCurrent()
    assertEquals(AiAssistError.Cancelled, stored.all().single().outcome)
    assertTrue(k.editor.calls.isEmpty())
  }
}
