@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.File
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R40 · Prove di regressione per P-122, P-123, P-125, P-129 e seguito R39.1 `sweep` in `AiAssistImageEditHost`.
 */
class R40P122ImageEditFixesTest {
  @get:Rule val dir = TemporaryFolder()

  private fun small() = P32.png(24, 16)

  // ── P-122 · Morte processo fra ricevuta e ritiro ──────────────────────────────────────────────────────────

  @Test fun `P-122 in stop il ritiro del risultato avviene prima della ricevuta e dell evento terminale`() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    val index = InMemoryAiAssistResultIndex()
    val root = dir.newFolder()
    lateinit var k: P32Kit
    var indexAtFailedReceipt: Int? = null
    var liveAtFailedReceipt: Int? = null
    var filesAtFailedReceipt: Int? = null
    var indexAtFailedEvent: Int? = null
    var liveAtFailedEvent: Int? = null
    var filesAtFailedEvent: Int? = null

    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateDone) {
          // Risultato già pubblicato nell'indice e abbinato sulla ricevuta in memoria: ora arriva cancelAll.
          k.part!!.cancelAll()
        }
        if (indexAtFailedReceipt == null && receipt.state == AiAssistImageEdit.StateFailed && receipt.outcome == AiAssistError.Cancelled && receipt.resultId != null) {
          indexAtFailedReceipt = index.all().size
          liveAtFailedReceipt = k.results.live(P32.Gallery)
          filesAtFailedReceipt = File(root, "results/edit").listFiles().orEmpty().size
        }
        stored.put(receipt)
      }
    }

    k = P32Kit(this, root, receipts = receipts, index = index)
    val req = imageRequest(small(), 24, 16)
    val handle = k.sides.getValue(P32.Gallery).offer(req.image.source, P32.PampAI, P32.pampai.uid)
    val json = AiAssistImageEditWire.request(req, handle.uri, null)
    val listener = AiAssistListener { batch ->
      if ("\"type\":\"failed\"" in batch && "\"error\":\"cancelled\"" in batch) {
        indexAtFailedEvent = index.all().size
        liveAtFailedEvent = k.results.live(P32.Gallery)
        filesAtFailedEvent = File(root, "results/edit").listFiles().orEmpty().size
      }
      true
    }
    AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, k.host, P32.caller(P32.Gallery), json, listener)
    runCurrent()

    assertEquals("all'istante della ricevuta annullata l'indice deve essere già vuoto", 0, indexAtFailedReceipt)
    assertEquals("all'istante della ricevuta annullata nessuna voce viva", 0, liveAtFailedReceipt)
    assertEquals("all'istante della ricevuta annullata il file deve essere già rimosso", 0, filesAtFailedReceipt)
    assertEquals("all'istante dell'evento terminale l'indice deve essere già vuoto", 0, indexAtFailedEvent)
    assertEquals("all'istante dell'evento terminale nessuna voce viva", 0, liveAtFailedEvent)
    assertEquals("all'istante dell'evento terminale il file deve essere già rimosso", 0, filesAtFailedEvent)
  }

  // ── P-123 · Tetto del giorno (limitRefusal) ───────────────────────────────────────────────────────────────

  @Test fun `P-123 not_sent e busy non consumano il tetto del giorno mentre no e timeout conferma si`() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    val work = FakeWork()
    var failEditingWrite = false
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (failEditingWrite && receipt.state == AiAssistImageEdit.StateEditing) throw IOException("disco pieno")
        stored.put(receipt)
      }
    }
    val k = P32Kit(
      this, dir.newFolder(),
      editor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostPaid, perDay = 2)),
      receipts = receipts,
      work = work,
      limits = AiAssistImageEditLimits(perMinute = 6, perDay = 2, confirmMillis = 1_000L),
    )
    val c = k.client()

    // 1. Due `not_sent` (spent=false) + due `busy` (WorkManager rifiuta, spent=false): NON consumano il tetto del giorno!
    failEditingWrite = true
    repeat(2) {
      val id = c.editImage(imageRequest(small(), 24, 16)).opId
      runCurrent()
      val st = c.imageEditStatus(id)
      assertEquals(AiAssistImageEdit.ReasonNotSent, st.error?.reason)
      assertFalse(st.spent)
    }
    failEditingWrite = false
    work.accept = false
    repeat(2) {
      val started = c.editImage(imageRequest(small(), 24, 16))
      assertTrue("not_sent non deve esaurire il tetto del giorno: $started", started is AiAssistImageEditStart.Started)
      runCurrent()
      val st = c.imageEditStatus(started.opId)
      assertEquals(AiAssistError.Busy, st.error?.code)
      assertFalse(st.spent)
    }
    work.accept = true

    // Il limite al minuto conta ancora tutti gli accettati (4 fin qui; 2 in più arrivano a 6).
    // Avanza oltre il minuto: il tetto del giorno (2) deve essere ancora a 0/2!
    advanceTimeBy(61_000L)

    // 2. Un «no» della persona alla conferma (anti-spam) conta 1/2.
    k.editor.answer = { false }
    val deniedId = c.editImage(imageRequest(small(), 24, 16)).opId
    runCurrent()
    assertEquals(AiAssistError.Cancelled, c.imageEditStatus(deniedId).error?.code)
    assertFalse(c.imageEditStatus(deniedId).spent)

    // 3. Una conferma lasciata scadere (anti-spam) conta 2/2.
    k.editor.answer = { kotlinx.coroutines.awaitCancellation() }
    val expiredId = c.editImage(imageRequest(small(), 24, 16)).opId
    runCurrent()
    advanceTimeBy(1_001L)
    runCurrent()
    assertEquals(AiAssistError.Timeout, c.imageEditStatus(expiredId).error?.code)
    assertFalse(c.imageEditStatus(expiredId).spent)

    // 4. Ora (anche dopo un minuto) il tetto del giorno è pieno (2/2): la richiesta successiva riceve limit_reached.
    advanceTimeBy(61_000L)
    // Sul filo i codici di «no» e conferma scaduta restano puliti (nessun reason interno esposto neanche dopo prune).
    assertNull(c.imageEditStatus(deniedId).error?.reason)
    assertNull(c.imageEditStatus(expiredId).error?.reason)
    k.editor.answer = { true }
    val refused = c.editImage(imageRequest(small(), 24, 16))
    assertTrue("atteso limit_reached al tetto del giorno, ottenuto $refused", refused is AiAssistImageEditStart.Refused)
    assertEquals(AiAssistError.LimitReached, (refused as AiAssistImageEditStart.Refused).error.code)
  }

  @Test fun `P-123 cancelImageEdit prima della conferma su modello gratuito non consuma il tetto del giorno`() = runTest {
    val k = P32Kit(
      this, dir.newFolder(),
      editor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostFree, perDay = 1)),
      limits = AiAssistImageEditLimits(perMinute = 6, perDay = 1),
    )
    val c = k.client()

    val first = c.editImage(imageRequest(small(), 24, 16))
    assertTrue(first is AiAssistImageEditStart.Started)
    // Annulla prima ancora della lettura foto (in PhaseAccepted).
    val cancelled = c.cancelImageEdit(first.opId)
    assertEquals(AiAssistError.Cancelled, cancelled.error?.code)
    assertNull(cancelled.error?.reason)
    assertFalse(cancelled.spent)
    runCurrent()
    assertTrue(k.editor.calls.isEmpty())

    advanceTimeBy(61_000L)
    val second = c.editImage(imageRequest(small(), 24, 16))
    assertTrue("cancelImageEdit pre-conferma non deve consumare perDay: $second", second is AiAssistImageEditStart.Started)
    runCurrent()
    assertNotNull(c.imageEditStatus(second.opId).result)
  }

  @Test fun `P-123 cancelAll prima della conferma e timeout di prepare non consumano il tetto del giorno`() = runTest {
    // 1. cancelAll() su operazione non spesa prima della conferma.
    run {
      val k = P32Kit(
        this, dir.newFolder(),
        editor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostPaid, perDay = 1)),
        limits = AiAssistImageEditLimits(perMinute = 6, perDay = 1),
      )
      val c = k.client()
      val first = c.editImage(imageRequest(small(), 24, 16))
      assertTrue(first is AiAssistImageEditStart.Started)
      k.host.cancelAll()
      runCurrent()
      val st = c.imageEditStatus(first.opId)
      assertEquals(AiAssistError.Cancelled, st.error?.code)
      assertNull(st.error?.reason)
      assertFalse(st.spent)

      advanceTimeBy(61_000L)
      val second = c.editImage(imageRequest(small(), 24, 16))
      assertTrue("cancelAll() pre-conferma non deve consumare perDay: $second", second is AiAssistImageEditStart.Started)
      runCurrent()
      assertNotNull(c.imageEditStatus(second.opId).result)
    }

    // 2. Timeout locale dentro editor.prepare (spent = false) non consuma perDay.
    run {
      var hangPrepare = true
      val baseEditor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostFree, perDay = 1))
      val hangingEditor = object : AiAssistImageEditor by baseEditor {
        override suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? =
          if (hangPrepare) kotlinx.coroutines.awaitCancellation() else null
      }
      val kit = P32Kit(this, dir.newFolder(), withPart = false)
      val part = AiAssistImageEditHost(
        editor = hangingEditor, reader = kit.reader, temps = kit.temps, receipts = kit.receipts, codec = TestImageCodec,
        limits = AiAssistImageEditLimits(perMinute = 6, perDay = 1, editMillis = 1_000L),
        scope = kit.process, clock = { testScheduler.currentTime }, wallClock = kit.now,
        io = StandardTestDispatcher(testScheduler),
      )
      val host = AiAssistHost(
        ScriptedExecutor { _, _ -> }, kit.consents, scope = kit.process,
        clock = { testScheduler.currentTime }, wallClock = kit.now, io = StandardTestDispatcher(testScheduler),
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = kit.results, parts = listOf(part),
      )
      fun sendEdit(req: AiAssistImageEditRequest): kotlinx.serialization.json.JsonObject {
        val handle = kit.sides.getValue(P32.Gallery).offer(req.image.source, P32.PampAI, P32.pampai.uid)
        return AiAssistHostProvider.dispatchExtension(
          AiAssistImageEdit.MethodEdit, host, P32.caller(P32.Gallery), AiAssistImageEditWire.request(req, handle.uri, null), null,
        ).response
      }
      val req1 = imageRequest(small(), 24, 16)
      assertNull(AiAssistProtocol.errorOf(sendEdit(req1)))
      runCurrent()
      advanceTimeBy(1_001L)
      runCurrent()
      val st1 = AiAssistImageEditWire.progressOf(
        req1.opId,
        AiAssistHostProvider.dispatchExtension(
          AiAssistImageEdit.MethodStatus, host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(req1.opId), null,
        ).response,
      )
      assertEquals(AiAssistError.Timeout, st1.error?.code)
      assertNull(st1.error?.reason)
      assertFalse(st1.spent)
      assertTrue(baseEditor.calls.isEmpty())

      hangPrepare = false
      advanceTimeBy(61_000L)
      val req2 = imageRequest(small(), 24, 16)
      val reply2 = sendEdit(req2)
      assertNull("timeout di prepare non deve consumare perDay: $reply2", AiAssistProtocol.errorOf(reply2))
      runCurrent()
      assertEquals(1, baseEditor.calls.size)
    }

    // 3. Annullo durante PhaseConfirming conta invece nel tetto giornaliero (anti-spam consenso).
    run {
      val k = P32Kit(
        this, dir.newFolder(),
        editor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostPaid, perDay = 1)),
        limits = AiAssistImageEditLimits(perMinute = 6, perDay = 1, confirmMillis = 10_000L),
      )
      k.editor.answer = { kotlinx.coroutines.awaitCancellation() }
      val c = k.client()
      val first = c.editImage(imageRequest(small(), 24, 16))
      assertTrue(first is AiAssistImageEditStart.Started)
      runCurrent()
      assertEquals(AiAssistImageEdit.PhaseConfirming, c.imageEditStatus(first.opId).phase)
      val cancelled = c.cancelImageEdit(first.opId)
      assertEquals(AiAssistError.Cancelled, cancelled.error?.code)
      assertNull(cancelled.error?.reason)
      runCurrent()

      advanceTimeBy(61_000L)
      assertNull(c.imageEditStatus(first.opId).error?.reason)
      val second = c.editImage(imageRequest(small(), 24, 16))
      assertTrue("annullo in PhaseConfirming deve contare per anti-spam: $second", second is AiAssistImageEditStart.Refused)
      assertEquals(AiAssistError.LimitReached, (second as AiAssistImageEditStart.Refused).error.code)
    }
  }

  @Test fun `P-123 il limite al minuto conta comunque anche i tentativi busy e not_sent`() = runTest {
    val work = FakeWork().apply { accept = false }
    val k = P32Kit(
      this, dir.newFolder(),
      work = work,
      limits = AiAssistImageEditLimits(perMinute = 2, perDay = 10),
    )
    val c = k.client()
    repeat(2) {
      val id = c.editImage(imageRequest(small(), 24, 16)).opId
      runCurrent()
      assertEquals(AiAssistError.Busy, c.imageEditStatus(id).error?.code)
    }
    val third = c.editImage(imageRequest(small(), 24, 16)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.LimitReached, third.error.code)
    assertTrue(third.error.retryAfterMillis!! in 1L..60_000L)
  }

  // ── P-125 · «Forse spesa» di troppo al riavvio ────────────────────────────────────────────────────────────

  @Test fun `P-125 ricevuta in editing con spent false al riavvio non esce forse spesa`() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    val opId = AiAssistImageEdit.newOpId()
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, opId)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, opId, 1_764_000_000_000L, AiAssistImageEdit.StateEditing, spent = false))

    val restarted = P32Kit(this, dir.newFolder(), receipts = stored)
    val receipt = stored.get(key)!!
    assertEquals(AiAssistImageEdit.StateFailed, receipt.state)
    assertEquals(AiAssistError.Interrupted, receipt.outcome)
    assertFalse("non deve risultare spesa se non è mai partita verso il modello", receipt.spent)

    val status = restarted.client().imageEditStatus(opId)
    assertEquals(AiAssistError.Interrupted, status.error?.code)
    assertFalse(status.spent)
  }

  @Test fun `P-125 lavoratore rilanciato su editing con spent false chiude senza spesa`() = runTest {
    val stored = InMemoryAiAssistImageEditReceipts()
    val opId = AiAssistImageEdit.newOpId()
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, opId)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, opId, 1_764_000_000_000L, AiAssistImageEdit.StateEditing, spent = false))

    val never = FakeAiAssistImageEditor(script = { error("mai chiamare la rete") })
    val kit = P32Kit(this, dir.newFolder(), withPart = false)
    val lone = AiAssistImageEditHost(never, kit.reader, kit.temps, stored, codec = TestImageCodec)
    assertEquals(AiAssistImageEditWorkResult.Failure, lone.runWork(P32.Gallery, opId))
    val receipt = stored.get(key)!!
    assertEquals(AiAssistImageEdit.StateFailed, receipt.state)
    assertEquals(AiAssistError.Interrupted, receipt.outcome)
    assertFalse(receipt.spent)
    assertTrue(never.calls.isEmpty())
  }

  // ── P-129 · Limiti contati su lista vuota se receipts.all() fallisce ──────────────────────────────────────

  @Test fun `P-129 se receipts all fallisce editImage risponde not_ready invece di azzerare i tetti`() = runTest {
    val base = InMemoryAiAssistImageEditReceipts()
    var failAll = false
    val flaky = object : AiAssistImageEditReceipts by base {
      override fun all(): List<AiAssistImageEditReceipt> = if (failAll) throw IOException("db occupato") else base.all()
    }
    val k = P32Kit(this, dir.newFolder(), receipts = flaky, limits = AiAssistImageEditLimits(perMinute = 1, perDay = 1))
    val c = k.client()
    // Prima modifica: ok, riempie il tetto.
    val first = c.editImage(imageRequest(small(), 24, 16))
    assertTrue(first is AiAssistImageEditStart.Started)
    runCurrent()
    assertEquals(1, k.editor.calls.size)

    // Avanza oltre il minuto così il lavoro esce da `jobs` e dal tetto al minuto, restando solo nelle ricevute (tetto giorno).
    advanceTimeBy(61_000L)
    // Ora receipts.all() fallisce: NON deve azzerare i tetti e far partire una seconda modifica, deve dare not_ready!
    failAll = true
    val second = c.editImage(imageRequest(small(), 24, 16))
    assertTrue("atteso Refused(not_ready), ottenuto $second", second is AiAssistImageEditStart.Refused)
    assertEquals(AiAssistError.NotReady, (second as AiAssistImageEditStart.Refused).error.code)
    runCurrent()
    assertEquals(1, k.editor.calls.size)
  }

  // ── P-126 · limit_reached da capabilities conserva retryAfterMillis ───────────────────────────────────────

  @Test fun `P-126 limit_reached da capabilities conserva retryAfterMillis in editImage e editNow`() = runTest {
    val limited = AiAssistImageEditCapabilities(
      ready = false,
      refusal = AiAssistError.LimitReached,
      retryAfterMillis = 45_000L,
    )
    // 1. In ingresso (editImage) e in assist_scope.
    val k1 = P32Kit(this, dir.newFolder(), editor = FakeAiAssistImageEditor(caps = limited))
    val refused = k1.client().editImage(imageRequest(small(), 24, 16)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.LimitReached, refused.error.code)
    assertEquals(45_000L, refused.error.retryAfterMillis)
    val scopeReason = k1.client().check().imageEdit?.reason.orEmpty()
    assertTrue("il messaggio di scope deve usare retryAfterMillis: $scopeReason", "più tardi" !in scopeReason && "later" !in scopeReason)

    // 2. All'invio (editNow) dopo che capabilities diventa limit_reached durante la conferma.
    val k2 = P32Kit(
      this, dir.newFolder(),
      editor = FakeAiAssistImageEditor(caps = AiAssistImageEditCapabilities(cost = AiAssistImageEdit.CostPaid, service = "S", model = "M")),
    )
    k2.editor.answer = { k2.editor.caps = limited; true }
    val c2 = k2.client()
    val id = c2.editImage(imageRequest(small(), 24, 16)).opId
    runCurrent()
    val status = c2.imageEditStatus(id)
    assertEquals(AiAssistError.LimitReached, status.error?.code)
    assertEquals(45_000L, status.error?.retryAfterMillis)
    assertEquals(45_000L, k2.receipts.all().single().retryAfterMillis)

    // 3. Compatibilità binaria di AiAssistImageEditCapabilities: restano firme a 0, 11, 12 e 13 parametri.
    val capsClass = AiAssistImageEditCapabilities::class.java
    assertTrue(capsClass.constructors.any { it.parameterCount == 0 })
    assertTrue(capsClass.constructors.any { it.parameterCount == 11 })
    assertTrue(capsClass.constructors.any { it.parameterCount == 12 })
    assertTrue(capsClass.constructors.any { it.parameterCount == 13 })
    assertTrue(capsClass.declaredMethods.any { it.name == "copy" && it.parameterCount == 11 })
    assertTrue(capsClass.declaredMethods.any { it.name == "copy" && it.parameterCount == 12 })
    assertTrue(capsClass.declaredMethods.any { it.name == "copy" && it.parameterCount == 13 })
  }

  // ── P-128 · approve porta opId con piena compatibilità binaria ────────────────────────────────────────────

  @Test fun `P-128 approve passa opId dopo confirm e un implementazione precedente continua a funzionare`() = runTest {
    val unknown = AiAssistImageEditCapabilities(
      ready = true,
      cost = AiAssistImageEdit.CostUnknown,
      service = "Servizio",
      model = "senza-prezzo",
    )
    val seen = ArrayList<Triple<String, String, String>>()
    val base = InMemoryAiAssistImageEditApprovals()
    val tracking = object : AiAssistImageEditApprovals by base {
      override fun approve(packageName: String, modelKey: String, opId: String) {
        seen += Triple(packageName, modelKey, opId)
        base.approve(packageName, modelKey)
      }
    }
    val kit = P32Kit(this, dir.newFolder(), withPart = false, editor = FakeAiAssistImageEditor(caps = unknown))
    val part = AiAssistImageEditHost(
      editor = kit.editor, reader = kit.reader, temps = kit.temps, receipts = kit.receipts, codec = TestImageCodec,
      scope = kit.process, clock = { testScheduler.currentTime }, wallClock = kit.now,
      io = StandardTestDispatcher(testScheduler), approvals = tracking,
    )
    val host = AiAssistHost(
      ScriptedExecutor { _, _ -> }, kit.consents, scope = kit.process,
      clock = { testScheduler.currentTime }, wallClock = kit.now, io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = kit.results, parts = listOf(part),
    )
    val req = imageRequest(small(), 24, 16)
    val handle = kit.sides.getValue(P32.Keyboard).offer(req.image.source, P32.PampAI, P32.pampai.uid)
    val json = AiAssistImageEditWire.request(req, handle.uri, null)
    val reply = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, host, P32.caller(P32.Keyboard), json, null).response
    assertNull(AiAssistProtocol.errorOf(reply))
    runCurrent()

    assertEquals("approve(pkg, modelKey, opId) deve ricevere l'opId della modifica confermata",
      listOf(Triple(P32.Keyboard, "Servizio|senza-prezzo", req.opId)), seen)
    assertTrue(tracking.isApproved(P32.Keyboard, "Servizio|senza-prezzo"))

    // Compatibilità binaria: il sovraccarico a 3 argomenti è default nell'interfaccia e delega a quello a 2 argomenti.
    val legacyCalls = ArrayList<Pair<String, String>>()
    val legacy = object : AiAssistImageEditApprovals {
      override fun isApproved(packageName: String, modelKey: String) = (packageName to modelKey) in legacyCalls
      override fun approve(packageName: String, modelKey: String) { legacyCalls += packageName to modelKey }
      override fun revoke(packageName: String, modelKey: String?) { legacyCalls.clear() }
    }
    legacy.approve(P32.Keyboard, "Servizio|senza-prezzo", req.opId)
    assertEquals(listOf(P32.Keyboard to "Servizio|senza-prezzo"), legacyCalls)
    val s = String::class.java
    assertTrue(AiAssistImageEditApprovals::class.java.getMethod("approve", s, s, s).isDefault)
  }

  @Test fun `P-129 se receipts all fallisce startImageEditFor risponde not_ready`() = runTest {
    val root = dir.newFolder()
    val base = InMemoryAiAssistImageEditReceipts()
    var failAll = false
    val flaky = object : AiAssistImageEditReceipts by base {
      override fun all(): List<AiAssistImageEditReceipt> = if (failAll) throw IOException("db occupato") else base.all()
    }
    val now = { 1_765_000_000_000L + testScheduler.currentTime }
    val io = StandardTestDispatcher(testScheduler)
    val editor = FakeAiAssistImageEditor()
    val images = AiAssistImagesHost(
      provider = { AiAssistImagesCapabilities(webReady = true, webService = "Ricerca") },
      fetcher = { _, _ -> AiAssistImageFetchData(P32.jpeg(64, 48), AiAssistFileTypes.Jpeg) },
      codec = TestImageCodec, temps = DirectoryAiAssistImageTemps(File(root, "held")), scope = this,
      clock = { testScheduler.currentTime }, wallClock = now, io = io,
    )
    val edits = AiAssistImageEditHost(
      editor = editor,
      reader = object : AiAssistFileReader {
        override fun providerOwner(authority: String): String? = null
        override fun open(uri: String): AiAssistIncoming = error("non usato")
      },
      temps = DirectoryAiAssistImageTemps(File(root, "in")), receipts = flaky, codec = TestImageCodec, scope = this,
      clock = { testScheduler.currentTime }, wallClock = now, io = io,
    )
    val host = AiAssistHost(
      ScriptedExecutor { _, _ -> },
      P32.consents().apply { setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed) },
      scope = this, clock = { testScheduler.currentTime }, wallClock = now, io = io,
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = AiAssistResultRegistry("${P32.PampAI}.ai.result", File(root, "results"), uidOf = { P32.uids[it] },
        clock = now, monotonic = { testScheduler.currentTime }),
      parts = listOf(images, edits),
    )
    val batch = images.publishBatch(P32.caller(P32.Keyboard), listOf(AiAssistImageCandidate(
      source = AiAssistImages.SourceWeb, thumbBytes = P32.jpeg(64, 48), fullMime = AiAssistFileTypes.Jpeg,
      fullWidth = 64, fullHeight = 48, site = AiAssistImageSite("Sito", "https://example.org/foto"),
      sourceRef = AiAssistImageSourceRef.Web("https://example.org/foto.jpg", AiAssistFileTypes.Jpeg), title = "Faro", id = "i1",
    ))).batch

    failAll = true
    val refused = host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(batch.resultId, "i1"),
      "in bianco e nero", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    )
    assertTrue("atteso Refused(not_ready), ottenuto $refused", refused is AiAssistImageEditStart.Refused)
    assertEquals(AiAssistError.NotReady, (refused as AiAssistImageEditStart.Refused).error.code)
    runCurrent()
    assertTrue(editor.calls.isEmpty())
  }

  // ── Seguito R39.1 sweep · pulizia foto con ricevuta già released ──────────────────────────────────────────

  @Test fun `seguito R39-1 al riavvio dopo scarto con indice illeggibile la foto rilasciata viene rimossa`() = runTest {
    val root = dir.newFolder()
    val stored = InMemoryAiAssistImageEditReceipts()
    val index = InMemoryAiAssistResultIndex()
    var readable = false
    val flaky = object : AiAssistResultIndex by index {
      override fun all(): List<AiAssistResultRecord> = if (readable) index.all() else throw IOException("indice occupato")
    }
    val req = imageRequest(small(), 24, 16)
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, req.opId)

    // Processo 1: foto pubblicata in indice, caduta prima di done.
    val first = P32Kit(this, root, receipts = stored, index = index)
    stored.put(AiAssistImageEditReceipt(key, P32.Gallery, req.opId, first.now(), AiAssistImageEdit.StateEditing, spent = true))
    val file = first.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(small()) }
    first.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, AiAssistFileTypes.Png, file, opId = req.opId)
    first.process.cancel()

    // Processo 2: indice illeggibile, l'app scarta (ricevuta -> released=true, file/indice ancora lì).
    val second = P32Kit(this, root, receipts = stored, index = flaky)
    AiAssistHostProvider.dispatchExtension(
      AiAssistImageEdit.MethodRelease, second.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(req.opId), null,
    )
    assertTrue(stored.get(key)!!.released)

    // L'indice torna leggibile nello stesso processo: part.sweep() deve togliere foto, indice e file.
    readable = true
    second.part!!.sweep()
    assertEquals("part.sweep() deve rimuovere la foto rilasciata dal registro", 0, second.results.forOp(P32.Gallery, req.opId).size)
    assertTrue("part.sweep() deve rimuovere il record rilasciato dall'indice", index.all().isEmpty())
    assertEquals("part.sweep() deve rimuovere il file rilasciato dal disco", 0, File(root, "results/edit").listFiles().orEmpty().size)
    second.process.cancel()

    // Ripeti lo stesso scenario verificando anche il riavvio diretto (attach) con indice tornato leggibile.
    val root2 = dir.newFolder()
    val stored2 = InMemoryAiAssistImageEditReceipts()
    val index2 = InMemoryAiAssistResultIndex()
    var readable2 = false
    val flaky2 = object : AiAssistResultIndex by index2 {
      override fun all(): List<AiAssistResultRecord> = if (readable2) index2.all() else throw IOException("indice occupato")
    }
    val req2 = imageRequest(small(), 24, 16)
    val key2 = AiAssistImageEdit.receiptKey(P32.Gallery, req2.opId)
    val p1 = P32Kit(this, root2, receipts = stored2, index = index2)
    stored2.put(AiAssistImageEditReceipt(key2, P32.Gallery, req2.opId, p1.now(), AiAssistImageEdit.StateEditing, spent = true))
    val f2 = p1.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(small()) }
    p1.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, AiAssistFileTypes.Png, f2, opId = req2.opId)
    p1.process.cancel()
    val p2 = P32Kit(this, root2, receipts = stored2, index = flaky2)
    AiAssistHostProvider.dispatchExtension(
      AiAssistImageEdit.MethodRelease, p2.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(req2.opId), null,
    )
    p2.process.cancel()

    readable2 = true
    val third = P32Kit(this, root2, receipts = stored2, index = flaky2)
    assertEquals("foto rilasciata rimasta viva nel registro al riavvio", 0, third.results.forOp(P32.Gallery, req2.opId).size)
    assertTrue("record rilasciato rimasto nell'indice al riavvio", index2.all().isEmpty())
    assertEquals("file rilasciato rimasto sul disco al riavvio", 0, File(root2, "results/edit").listFiles().orEmpty().size)
    assertNull(third.client().imageEditStatus(req2.opId).result)
  }
}
