package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class F8p122AssistTest {
  @Test
  fun pageAddressReachesExecutorAndHistoryWithPageConsent() = runTest {
    val address = "pampamail://message/thread%2F42"
    val history = InMemoryAiAssistHistory()
    val executor = ScriptedExecutor { _, sink -> sink.text("Risposta di prova") }
    val consents = allowedConsents()
    val host = host(executor, consents, history = history)
    val raw = askJson(AiAssistRequest(AiAssistTask.answer("Domanda di prova"), AiAssistPage("Messaggio")))
    val page = raw.getValue("page") as JsonObject
    val request = raw.with("page", page.with("address", JsonPrimitive(address)))

    assertEquals(AiAssistError.ConsentRequired, host.ask(Apps.school, request, null).response.errorCode())
    assertTrue(history.entries().isEmpty())
    consents.setPageConsent(Apps.School, AiAssistConsentState.Allowed)
    assertNotNull(host.ask(Apps.school, request, null).requestId)
    advanceUntilIdle()

    assertEquals(JsonPrimitive(address), AiAssistProtocol.pageJson(executor.calls.single().page!!)["address"])
    assertEquals(address, history.entries().single().pageAddress)
  }

  @Test
  fun originReachesExecutorAndHistoryAndDefaultsForOldRequests() = runTest {
    val history = InMemoryAiAssistHistory()
    val executor = ScriptedExecutor { _, sink -> sink.text("Risposta di prova") }
    val host = host(executor, history = history)
    val old = askJson(AiAssistRequest(AiAssistTask.answer("Domanda di prova")))
    assertNull(old["origin"])
    for (wire in listOf(old, old.with("origin", JsonPrimitive("background")), old.with("origin", JsonPrimitive("futuro")))) {
      assertNotNull(host.ask(Apps.weather, wire, null).requestId)
      advanceUntilIdle()
    }

    val origins = listOf("foreground", "background", "foreground")
    assertEquals(origins, executor.calls.map { it.origin })
    assertEquals(origins, history.entries().asReversed().map { it.origin })
  }

  @Test
  fun failedExpiryKeepsPathAndRetriesWithoutReusingExpiredCopy() = runTest {
    val kit = FilesKit()
    try {
      val created = kit.storage.newTemp().apply { writeText("copia di prova") }
      val copy = kit.storage.keep(created)
      assertTrue(copy.delete())
      // Directory non vuota al posto del file: File.delete() fallisce anche senza dipendere dai permessi del PC.
      assertTrue(copy.mkdir())
      val blocker = File(copy, "prova").apply { writeText("occupato") }
      val id = AiAssistChatIds.next()
      val file = AiAssistChatFile(copy.path, "Allegato.pdf", AiAssistFileTypes.Pdf,
        AiAssistFileForm.Original, AiAssistFileTypes.Pdf, 10, "hash-di-prova", untilMillis = 1L)
      kit.chats.put(AiAssistChatRecord(id, Archive.Pkg, ready = true, createdAtMillis = 0L, file = file))
      val executor = ScriptedExecutor { _, _ -> error("La copia scaduta non va al modello") }
      val host = filesHost(executor, kit)

      host.sweepFiles()
      assertEquals(file, kit.chats.get(id)?.file)
      assertNull(kit.chats.get(id)?.fileRemovedAtMillis)
      assertEquals(AiAssistError.FileExpired,
        host.ask(Archive.caller, askFile("Domanda di prova", AiAssistChat.Existing(id)), null).response.errorCode())
      assertTrue(executor.calls.isEmpty())

      assertTrue(blocker.delete())
      host.chatQueue.withChat(id) {
        host.sweepFiles()
        assertTrue(copy.exists())
      }
      host.sweepFiles()
      assertFalse(copy.exists())
      assertTrue(kit.chats.get(id)!!.fileExpired)
      host.sweepFiles()
      assertTrue(kit.chats.get(id)!!.fileExpired)
    } finally {
      kit.dir.deleteRecursively()
    }
  }

  @Test
  fun classeVivaAloneGainsFileScopeAndStillNeedsConsent() = runTest {
    val pkg = "dev.antigravity.classevivaexpressive"
    val kit = FilesKit()
    try {
      val policy = AiAssistPolicy()
      val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(pkg, AiAssistConsentState.Allowed) }
      val caller = AiAssistCaller(pkg, "ClasseViva")
      val reader = FakeArchive(pkg)
      val files = AiAssistFileHost(kit.chats, kit.storage, kit.pdf, reader, kit.models)
      val executor = ScriptedExecutor { _, sink -> sink.text("Risposta di prova") }
      val host = host(executor, consents, files = files, policy = policy)
      val request = AiAssistProtocol.scopeRequest(AiAssistProtocol.PROTOCOL_FILES)
      val response = host.scope(caller, request)
      // R36 (PN-03): Pampa Notes ha anche lei il file; l'app senza resta Fluid Transit.
      val transit = host.scope(AiAssistCaller("dev.antigravity.fluidtransit", "Transit"), request)
      assertNotNull(response["files"])
      assertNull(transit["files"])
      assertTrue(AiAssistPolicy.ScopeFile in policy.entryFor(pkg)!!.scopes)
      assertFalse(AiAssistPolicy.ScopeFile in AiAssistPolicy.AllScopes)
      assertFalse(AiAssistPolicy.ScopeFile in policy.entryFor("dev.antigravity.fluidtransit")!!.scopes)
      val caps = AiAssistProtocol.filesOf(response["files"] as? JsonObject)
      assertFalse(caps!!.consent == AiAssistConsentState.Allowed)

      val pdf = fakePdf(pages = 1)
      val ask = askFile("Domanda di prova", AiAssistChat.New, bytes = pdf, uri = reader.serve(pdf))
      val withoutConsent = AiAssistProtocol.errorOf(host.ask(caller, ask, null).response)
      assertEquals(AiAssistError.ConsentRequired, withoutConsent?.code)
      assertEquals(setOf(AiAssistError.NeedsFile), withoutConsent?.needs)
      assertTrue(reader.opened.isEmpty())
      host.setFileConsent(pkg, AiAssistConsentState.Allowed)
      assertNotNull(host.ask(caller, ask, null).requestId)
      advanceUntilIdle()
      assertEquals(pkg, executor.calls.single().caller.packageName)
    } finally {
      kit.dir.deleteRecursively()
    }
  }

  @Test
  fun optionalMetadataRoundTripsAndBadAddressDoesNotReplacePageText() {
    val task = AiAssistTask.answer("Domanda di prova")
    val address = "pampamail://message/thread%2F42"
    val page = AiAssistPage("Messaggio", address = address)
    val raw = AiAssistProtocol.askRequest(AiAssistRequest(task, page, origin = AiAssistOrigin.Background))
    val read = AiAssistProtocol.askOf(raw)!!
    assertEquals(AiAssistProtocol.PROTOCOL, read.protocol)
    assertEquals(page, read.page)
    assertEquals(AiAssistOrigin.Background, read.origin)
    assertEquals("Messaggio", read.page!!.preview())

    val v5 = AiAssistRequest(task, history = AiAssistRequest.HistoryNone, origin = AiAssistOrigin.Background)
    assertEquals(AiAssistOrigin.Background, AiAssistProtocol.askOf(AiAssistProtocol.askRequest(v5))?.origin)
    for (badAddress in listOf("non valido", "file:///prova", "pampamail://message/%0A", "pampamail://message/" + "a".repeat(2048))) {
      val clean = AiAssistPage("Messaggio", address = badAddress)
      assertNull(clean.address)
      assertEquals("Messaggio", clean.preview())
    }
  }
}
