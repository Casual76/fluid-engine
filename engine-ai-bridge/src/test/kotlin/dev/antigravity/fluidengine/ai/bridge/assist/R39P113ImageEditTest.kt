@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P113ImageEditTest {
  @get:Rule val dir = TemporaryFolder()

  private class Editor(val address: String?) : AiAssistImageEditor {
    val answer = CompletableDeferred<Boolean>()
    var calls = 0
    override fun capabilities(caller: AiAssistCaller) = AiAssistImageEditCapabilities(cost = "paid")
    override fun confirmUri(packageName: String, opId: String): String? = address
    override suspend fun confirm(request: AiAssistImageEditConfirmation) = answer.await()
    override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
      calls++
      return AiAssistImageEditOutput(call.image, call.mime)
    }
  }

  private fun EditBench.status(): JsonObject = AiAssistHostProvider.dispatchExtension(
    "image_edit_status", host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(request.opId), null,
  ).response

  private fun EditBench.events() = kit.wire.flatMap {
    AiAssistProtocol.parse(it)!!.getValue("events").jsonArray.map { e -> e.jsonObject }
  }

  @Test fun indirizzoPresenteSoloDuranteAttesaEAprireNonAutorizza() = runTest {
    val uri = "pampai://image-edit/confirm/${AiAssistImageEdit.newOpId()}"
    val editor = Editor(uri)
    val b = EditBench(this, dir.root, editor)
    b.start()
    assertFalse("confirmUri" in b.status())
    runCurrent()
    val waiting = b.events().single { it["state"] == JsonPrimitive("waiting") }
    assertTrue(waiting["confirmUri"] == JsonPrimitive(uri))
    assertTrue(b.status()["confirmUri"] == JsonPrimitive(uri))
    assertEquals(0, editor.calls)
    editor.answer.complete(false)
    runCurrent()
    assertFalse("confirmUri" in b.status())
    assertEquals(1, b.events().count { "confirmUri" in it })
    assertFalse(b.kit.receipts.all().single().spent)
    assertEquals(0, editor.calls)
  }

  @Test fun senzaIndirizzoRestaLaConfermaDiPrima() = runTest {
    val editor = Editor(null)
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    assertTrue(AiAssistImageEditWire.progressOf(b.request.opId, b.status()).awaitingConfirmation)
    assertFalse("confirmUri" in b.status())
    assertTrue(b.events().none { "confirmUri" in it })
    editor.answer.complete(true)
    runCurrent()
    assertEquals(1, editor.calls)
  }

  @Test fun identificativiAssentiDaToString() {
    val id = AiAssistImageEdit.newOpId()
    val values = listOf(AiAssistImageEditProgress(id), AiAssistImageEditStart.Started(id),
      AiAssistImageEditStart.Refused(id, AiAssistError(AiAssistError.Failed)))
    assertTrue(values.none { id in it.toString() })
  }

  @Test fun aperturaMonousoSoloPerChiHaChiestoENessunSiAutomatico() = runTest {
    val uri = AiAssistImageEdit.newConfirmUri()
    val editor = Editor(uri)
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    val initial = AiAssistImageEditProgress(b.request.opId)
    val waiting = b.kit.wire.fold(initial, AiAssistImageEditWire::fold)
    assertTrue(waiting.awaitingConfirmation && waiting.confirmUri == uri)
    assertTrue(AiAssistImageEditWire.progressOf(initial.opId, b.status()).confirmUri == uri)
    assertFalse(uri in waiting.toString() || initial.opId in waiting.toString())
    assertNull(b.part.claimConfirmation(P32.Keyboard, uri))
    assertNull(b.part.claimConfirmation(P32.Gallery, AiAssistImageEdit.newConfirmUri()))
    assertTrue(initial.opId == b.part.claimConfirmation(P32.Gallery, uri))
    assertNull(b.part.claimConfirmation(P32.Gallery, uri))
    assertFalse("confirmUri" in b.status())
    assertTrue(AiAssistImageEditWire.progressOf(initial.opId, b.status()).awaitingConfirmation)
    assertEquals(0, editor.calls)
    editor.answer.complete(true)
    runCurrent()
    assertEquals(1, editor.calls)
    assertNull(b.kit.wire.fold(initial, AiAssistImageEditWire::fold).confirmUri)
    assertNull(b.part.claimConfirmation(P32.Gallery, uri))
  }

  @Test fun clienteR38IgnoraIlCampoEAttendeLaRispostaInPampAI() = runTest {
    val editor = Editor(AiAssistImageEdit.newConfirmUri())
    val b = EditBench(this, dir.root, editor)
    // Il lettore degli eventi comuni e il suo assemblatore sono quelli della R38. Il loro
    // AiAssistWireEvent non ha confirmUri. Passano dal JSON originale, senza togliere il campo.
    val reader = AiAssistAssembler()
    var consumed = 0
    fun receive() {
      while (consumed < b.kit.wire.size) {
        val batch = AiAssistProtocol.batchOf(b.kit.wire[consumed++])!!
        reader.add(batch.events)
      }
    }
    b.start()
    runCurrent()
    assertTrue(b.kit.wire.any { "confirmUri" in it })
    receive()
    assertEquals(1, reader.confirmations)
    assertTrue(reader.awaitingConfirmation)
    assertFalse(reader.finished)
    assertEquals(0, editor.calls)
    editor.answer.complete(true)
    runCurrent()
    receive()
    assertEquals(2, reader.confirmations)
    assertFalse(reader.awaitingConfirmation)
    assertTrue(reader.progress.done)
    assertEquals(1, editor.calls)
  }

  @Test fun revocaGiaScrittaPrimaDellaNotificaAllOspiteBloccaIlGettone() = runTest {
    val uri = AiAssistImageEdit.newConfirmUri()
    val editor = Editor(uri)
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    val store = b.kit.consents
    store.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertNull(b.part.claimConfirmation(P32.Gallery, uri))
    assertEquals(0, editor.calls)
    editor.answer.complete(false)
    runCurrent()
  }

  @Test fun dopoTimeoutEConIndirizzoNonValidoNonSiApre() = runTest {
    val uri = AiAssistImageEdit.newConfirmUri()
    val b = EditBench(this, dir.newFolder(), Editor(uri), limits = AiAssistImageEditLimits(confirmMillis = 10))
    b.start()
    testScheduler.advanceUntilIdle()
    assertNull(b.part.claimConfirmation(P32.Gallery, uri))
    assertFalse("confirmUri" in b.status())
    val other = EditBench(this, dir.newFolder(), Editor("https://example.test/"))
    other.start()
    runCurrent()
    assertTrue(other.events().none { "confirmUri" in it })
    assertFalse("confirmUri" in other.status())
    other.part.cancelAll()
    runCurrent()
  }

  @Test fun firmeR38DiStatoCopiaEComponenti() {
    val type = AiAssistImageEditProgress::class.java
    val old = type.constructors.single { it.parameterCount == 13 }.parameterTypes
    type.getMethod("copy", *old)
    assertTrue(type.constructors.any { it.parameterCount == 15 })
    assertTrue(type.methods.any { it.name == "copy\$default" && it.parameterCount == 16 })
    old.forEachIndexed { index, p -> assertEquals(p, type.getMethod("component${index + 1}").returnType) }
  }

  @Test fun seSiChiudeLaDomandaDiPampAINonRestaUnIndirizzoAttivo() = runTest {
    val uri = AiAssistImageEdit.newConfirmUri()
    val editor = Editor(uri)
    val b = EditBench(this, dir.root, editor)
    b.start()
    runCurrent()
    editor.answer.cancel()
    runCurrent()
    val status = AiAssistImageEditWire.progressOf(b.request.opId, b.status())
    assertFalse(status.awaitingConfirmation)
    assertEquals(AiAssistError.Cancelled, status.error?.code)
    assertNull(status.confirmUri)
    assertNull(b.part.claimConfirmation(P32.Gallery, uri))
    assertFalse(status.spent)
  }
}
