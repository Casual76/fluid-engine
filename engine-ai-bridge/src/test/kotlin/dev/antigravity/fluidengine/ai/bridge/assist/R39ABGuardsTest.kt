@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.File
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** R39-AB · 8. Una prova per ogni controllo su soldi e consensi che nessuna proteggeva: cade se il controllo si toglie. */
class R39ABGuardsTest {
  @get:Rule val dir = TemporaryFolder()

  private val unknown = AiAssistImageEditCapabilities(
    ready = true, cost = AiAssistImageEdit.CostUnknown, service = "Servizio", model = "senza-prezzo",
  )

  private fun photo() = imageRequest(P32.png(16, 12), 16, 12)

  /** `stale` in `AiAssistImageEditHost.editNow`. */
  @Test fun unaFotoInCodaNonParteSeNelFrattempoServeUnSiNuovo() = runTest {
    val work = FakeWork().apply { start = false }
    val k = P32Kit(this, dir.newFolder(), editor = FakeAiAssistImageEditor(caps = unknown), work = work)
    val approvals = k.part!!.approvals
    approvals.approve(P32.Keyboard, "Servizio|senza-prezzo")
    val client = k.client(P32.Keyboard)
    suspend fun queued(revoke: Boolean): AiAssistImageEditProgress {
      val id = client.editImage(photo()).opId
      runCurrent()
      assertEquals("gia' approvato: entra in coda senza chiedere", 0, k.editor.confirmations.size)
      if (revoke) approvals.revoke(P32.Keyboard)
      k.process.launch { k.part.runWork(P32.Keyboard, id) }
      runCurrent()
      return client.imageEditStatus(id)
    }
    assertTrue("con l'approvazione ancora valida parte", queued(revoke = false).done)
    assertEquals(1, k.editor.calls.size)

    val stopped = queued(revoke = true)
    assertEquals("nessuna spesa senza il si' nuovo", 1, k.editor.calls.size)
    assertEquals(AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonModelChanged), stopped.error)
    assertFalse(stopped.spent)
  }

  /** `approvals.revoke` in `AiAssistImageEditHost.consentChanged`. */
  @Test fun toltoERidatoIlSiIlPrezzoSconosciutoSiChiedeDiNuovo() = runTest {
    for (need in listOf(AiAssistError.NeedsImageEdit, AiAssistError.NeedsApp)) {
      val k = P32Kit(this, dir.newFolder(), editor = FakeAiAssistImageEditor(caps = unknown))
      val client = k.client(P32.Keyboard)
      suspend fun edit() {
        val id = client.editImage(photo()).opId
        runCurrent()
        assertTrue(client.imageEditStatus(id).done)
      }
      edit()
      edit()
      assertEquals("la seconda volta non chiede", 1, k.editor.confirmations.size)
      k.host.setNeedConsent(P32.Keyboard, need, AiAssistConsentState.Denied)
      assertEquals(AiAssistChoiceOutcome.Applied, k.host.setNeedConsent(P32.Keyboard, need, AiAssistConsentState.Allowed))
      edit()
      assertEquals("$need: dopo la revoca chiede di nuovo", 2, k.editor.confirmations.size)
      assertTrue(k.editor.confirmations.last().unknownPriceFirstTime)
    }
  }

  /** `consentRefusal` nella risposta «non ancora pronta» di `AiAssistHost`. */
  @Test fun senzaPermessoNonSiInvitaARiprovareMentreLArchivioSiApre() = runTest {
    scenario {
      start()
      worker = AiAssistTranscriptionHost(jobs, cloud, temps, events) { now }.deferUntil { false }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
      assertEquals("col permesso si riprova", AiAssistError.NotReady, client.transcriptionStatus(First).error?.code)

      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      val refused = client.transcriptionStatus(First)
      assertEquals(AiAssistError.ConsentRequired, refused.error?.code)
      assertEquals(setOf(AiAssistError.NeedsTranscribe), refused.error?.needs)
      assertEquals("consent", refused.action)

      host.setBlocked(NotesP7, true)
      val blocked = client.transcriptionStatus(First)
      assertEquals(AiAssistError.NotAuthorized, blocked.error?.code)
      assertFalse(blocked.retryable)
    }
  }

  /** `ensureAttached(editHost)` in `AiAssistHost.startImageEditFor`. */
  @Test fun unaModificaNonPartePrimaCheLaSuaParteSiaPronta() = runTest {
    val memory = InMemoryAiAssistImageEditReceipts()
    var readable = false
    val receipts = object : AiAssistImageEditReceipts by memory {
      override fun all(): List<AiAssistImageEditReceipt> =
        if (readable) memory.all() else object : AbstractList<AiAssistImageEditReceipt>() {
          override val size get() = throw IOException("archivio in apertura")
          override fun get(index: Int) = throw IOException("archivio in apertura")
        }
    }
    val editor = FakeAiAssistImageEditor()
    val bench = HeldBench(this, dir.newFolder(), receipts, editor)
    val early = bench.start()
    assertEquals(AiAssistError.NotReady, (early as AiAssistImageEditStart.Refused).error.code)
    runCurrent()
    assertEquals(0, editor.calls.size)
    assertEquals("nessuna ricevuta", 0, memory.all().size)

    readable = true
    assertTrue(bench.start() is AiAssistImageEditStart.Started)
    runCurrent()
    assertEquals(1, editor.calls.size)
  }

  /** PampAI con una foto trovata e tenuta, pronta da modificare. */
  private class HeldBench(test: TestScope, root: File, receipts: AiAssistImageEditReceipts, editor: FakeAiAssistImageEditor) {
    private val now = { 1_765_000_000_000L + test.testScheduler.currentTime }
    private val io = StandardTestDispatcher(test.testScheduler)
    private val images = AiAssistImagesHost(
      provider = { AiAssistImagesCapabilities(webReady = true, webService = "Ricerca") },
      fetcher = { _, _ -> AiAssistImageFetchData(P32.jpeg(64, 48), AiAssistFileTypes.Jpeg) },
      codec = TestImageCodec, temps = DirectoryAiAssistImageTemps(File(root, "held")), scope = test,
      clock = { test.testScheduler.currentTime }, wallClock = now, io = io,
    )
    private val edits = AiAssistImageEditHost(
      editor = editor,
      reader = object : AiAssistFileReader {
        override fun providerOwner(authority: String): String? = null
        override fun open(uri: String): AiAssistIncoming = error("nessun indirizzo in questa prova")
      },
      temps = DirectoryAiAssistImageTemps(File(root, "in")), receipts = receipts, codec = TestImageCodec, scope = test,
      clock = { test.testScheduler.currentTime }, wallClock = now, io = io,
    )
    private val host = AiAssistHost(
      ScriptedExecutor { _, _ -> },
      P32.consents().apply { setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed) },
      scope = test, clock = { test.testScheduler.currentTime }, wallClock = now, io = io,
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = AiAssistResultRegistry("${P32.PampAI}.ai.result", File(root, "results"), uidOf = { P32.uids[it] },
        clock = now, monotonic = { test.testScheduler.currentTime }),
      parts = listOf(images, edits),
    )

    suspend fun start(): AiAssistImageEditStart {
      val batch = images.publishBatch(P32.caller(P32.Keyboard), listOf(AiAssistImageCandidate(
        source = AiAssistImages.SourceWeb, thumbBytes = P32.jpeg(64, 48), fullMime = AiAssistFileTypes.Jpeg,
        fullWidth = 64, fullHeight = 48, site = AiAssistImageSite("Sito", "https://example.org/foto"),
        sourceRef = AiAssistImageSourceRef.Web("https://example.org/foto.jpg", AiAssistFileTypes.Jpeg), title = "Faro", id = "i1",
      ))).batch
      return host.startImageEditFor(P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(batch.resultId, "i1"),
        "in bianco e nero", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next())
    }
  }
}
