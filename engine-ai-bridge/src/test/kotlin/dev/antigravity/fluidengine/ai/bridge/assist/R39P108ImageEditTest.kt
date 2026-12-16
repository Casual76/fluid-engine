@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Come P32Kit, ma con l'editor o il lettore forniti dalla prova. */
internal class EditBench(
  test: TestScope,
  dir: File,
  editor: AiAssistImageEditor? = null,
  reader: AiAssistFileReader? = null,
  io: CoroutineDispatcher = StandardTestDispatcher(test.testScheduler),
  limits: AiAssistImageEditLimits = AiAssistImageEditLimits(),
  receipts: AiAssistImageEditReceipts = InMemoryAiAssistImageEditReceipts(),
) {
  val kit = P32Kit(test, dir, withPart = false, receipts = receipts)
  val log = mutableListOf<String>()
  val part = AiAssistImageEditHost(
    editor ?: kit.editor, reader ?: kit.reader, kit.temps, receipts, codec = TestImageCodec,
    limits = limits, scope = kit.process, wallClock = kit.now, io = io, log = { log += it },
  )
  val host = AiAssistHost(
    ScriptedExecutor { _, _ -> }, kit.consents, scope = kit.process, texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
    results = kit.results, parts = listOf(part),
  )
  val request = imageRequest(P32.png(16, 12), 16, 12, instruction = "colora le nuvole")

  fun start() {
    val handle = kit.sides.getValue(P32.Gallery).offer(request.image.source, P32.PampAI, P32.pampai.uid)
    val json = AiAssistImageEditWire.request(request, handle.uri, null)
    val reply = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, host, P32.caller(P32.Gallery), json,
      AiAssistListener { kit.wire += it; true }).response
    assertNull(AiAssistProtocol.errorOf(reply))
  }
}

class R39P108ImageEditTest {
  @get:Rule val dir = TemporaryFolder()

  @Test fun ilRifiutoLocaleDelTettoNonCosta() = runTest {
    val limit = AiAssistError(AiAssistError.LimitReached, retryAfterMillis = 123, reason = "dettaglio privato")
    var edits = 0
    val editor = object : AiAssistImageEditor {
      override fun capabilities(caller: AiAssistCaller) =
        AiAssistImageEditCapabilities(service = "Servizio", model = "Modello", cost = AiAssistImageEdit.CostPaid)
      override suspend fun confirm(request: AiAssistImageEditConfirmation) = true
      override suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? = limit
      override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
        edits++
        throw AiAssistException(limit) // Nella R38 è il primo punto in cui l'editor vede il lavoro.
      }
    }
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    val receipt = b.kit.receipts.all().single()
    assertEquals(AiAssistError.LimitReached, receipt.outcome)
    assertFalse(receipt.spent)
    assertEquals(123L, receipt.retryAfterMillis)
    assertNull(receipt.reason)
    assertEquals(0, edits)
    assertTrue(b.kit.wire.none { "editing" in it || "dettaglio privato" in it })
    assertTrue(b.kit.tempsEmpty())
  }

  @Test fun cambioDiModelloAncheSulloStessoServizioDopoIlSi() = runTest {
    val k = P32Kit(this, dir.root)
    k.editor.caps = k.editor.caps.copy(cost = AiAssistImageEdit.CostPaid)
    k.editor.answer = { k.editor.caps = k.editor.caps.copy(model = "Altro"); true }
    val r = imageRequest(P32.png(16, 12), 16, 12)
    val c = k.client()
    c.editImage(r)
    runCurrent()
    val status = c.imageEditStatus(r.opId)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, status.error?.reason)
    assertFalse(status.spent)
    assertTrue(k.editor.calls.isEmpty())
  }

  @Test fun laRicevutaDeveEsserciAllaPrimaChiamataDiRete() = runTest {
    val k = P32Kit(this, dir.root)
    var atSend: AiAssistImageEditReceipt? = null
    k.editor.script = { call ->
      atSend = k.receipts.all().single()
      AiAssistImageEditOutput(call.image, call.mime)
    }
    k.client().editImage(imageRequest(P32.png(16, 12), 16, 12))
    runCurrent()
    assertEquals(AiAssistImageEdit.StateEditing, atSend?.state)
    assertTrue(atSend!!.spent)
  }

  @Test fun seNonSiPuoScrivereEditingLaModificaNonParteEIlMotivoArrivaAlCliente() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateEditing) throw java.io.IOException()
        stored.put(receipt)
      }
    }
    val k = P32Kit(this, dir.root, receipts = receipts)
    val c = k.client()
    val r = imageRequest(P32.png(16, 12), 16, 12)
    c.editImage(r)
    runCurrent()
    val status = c.imageEditStatus(r.opId)
    assertFalse(status.spent)
    assertEquals("not_sent", status.error?.reason)
    assertEquals("not_sent", stored.all().single().reason)
    assertTrue(k.editor.calls.isEmpty())
  }

  @Test fun rifiutoDiPreparazioneConMotivoConosciuto() = runTest {
    val refusal = AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonModelChanged)
    val editor = object : AiAssistImageEditor {
      override fun capabilities(caller: AiAssistCaller) = AiAssistImageEditCapabilities(cost = "free")
      override suspend fun confirm(request: AiAssistImageEditConfirmation) = true
      override suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? = refusal
      override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput = throw AiAssistException(refusal)
    }
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    val status = b.kit.wire.fold(AiAssistImageEditProgress(b.request.opId), AiAssistImageEditWire::fold)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, status.error?.reason)
    assertFalse(status.spent)
  }

  @Test fun stessaChiamataAccettataPrimaEDopoLaRicevuta() = runTest {
    val receipts = InMemoryAiAssistImageEditReceipts()
    var prepared: AiAssistImageEditCall? = null
    var sent: AiAssistImageEditCall? = null
    val states = mutableListOf<String>()
    val editor = object : AiAssistImageEditor {
      override fun capabilities(caller: AiAssistCaller) =
        AiAssistImageEditCapabilities(service = "Servizio", model = "Modello", cost = AiAssistImageEdit.CostUnknown)
      override suspend fun confirm(request: AiAssistImageEditConfirmation) = true
      override suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? {
        prepared = call
        states += receipts.all().single().state
        return null
      }
      override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
        sent = call
        states += receipts.all().single().state
        return AiAssistImageEditOutput(call.image, call.mime)
      }
    }
    val b = EditBench(this, dir.root, editor = editor, receipts = receipts)
    b.start()
    runCurrent()
    assertEquals(listOf("scheduled", "editing"), states)
    assertSame(prepared, sent)
    assertTrue(b.request.opId == sent!!.opId)
    assertEquals(listOf("Servizio", "Modello", "unknown"), listOf(sent!!.service, sent!!.model, sent!!.cost))
  }

  @Test fun editorPrecedenteECostruttoreDellaChiamataRestanoValidi() {
    val s = String::class.java
    val bytes = ByteArray::class.java
    val i = Int::class.javaPrimitiveType!!
    AiAssistImageEditCall::class.java.getConstructor(AiAssistCaller::class.java, s, s, s, bytes, s,
      i, i, bytes, s, Boolean::class.javaPrimitiveType!!)
    val editor = AiAssistImageEditor::class.java
    assertTrue(editor.getMethod("prepare", AiAssistImageEditCall::class.java, kotlin.coroutines.Continuation::class.java).isDefault)
    assertTrue(editor.getMethod("confirmUri", s, s).isDefault)
  }

  @Test fun annullamentoMentreSiScriveEditingPrimaDiSpedire() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    lateinit var k: P32Kit
    val duringWrite = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateEditing) k.part!!.cancelAll()
        stored.put(receipt)
      }
    }
    k = P32Kit(this, dir.root, receipts = duringWrite)
    val r = imageRequest(P32.png(16, 12), 16, 12)
    k.client().editImage(r)
    runCurrent()
    assertTrue(k.editor.calls.isEmpty())
    assertFalse(stored.all().single().spent)
    assertEquals(AiAssistError.Cancelled, stored.all().single().outcome)
  }
}
