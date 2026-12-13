@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-35 · Prove permanenti dei 7 rilievi della revisione indipendente su `acd8ce3c`
 * (verificate rosse su `acd8ce3c`, poi verdi dopo la correzione) + sonde di hardening:
 * - Rilievo 1 (H4/V3-13): nessuna approvazione permanente su `unknown` senza l'avviso V3-13 (`touched`/`background`/`raffica`);
 * - Rilievo 2 (PA-06/H4): cambio modello `unknown` non approvato o `free -> paid` sullo stesso servizio in coda -> `model_changed`;
 * - Rilievo 3 (Prova 15 & Allegato A § 6.3): chiave Brave `BSA…` in `Stream` > 256 char senza spazi e in `edit_started.instruction`;
 *   `toString()` redatti per i tipi P-35;
 * - Rilievo 4 (V3-15 / Prova 40): `SourceEdit` registrato prima di `TYPE_DONE` e `{resultId, itemId}` trasmesso sul filo in `done`/`status`;
 * - Rilievo 5 (SSRF Prova 11): IPv4 ottali/hex/abbreviati e prefissi IPv6 NAT64/6to4/IPv4-translated/Teredo/discard/doc rifiutati;
 * - Rilievo 6 (Protocollo): revoca consenso durante `images_fetch` in corso -> `consent_required`/`not_authorized` immediato;
 * - Rilievo 7 (Minore): `temps?.cleanTemps()` in `attach`, `protocol == null` rifiutato in `images_fetch`, potatura mappe.
 */
class R38P35RevisioneTest {

  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p35revfix").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private class RevKit(
    private val testScope: TestScope,
    val root: File,
    val executor: ScriptedExecutor = ScriptedExecutor { _, sink -> sink.text("ok") },
    val chats: InMemoryAiAssistChatStore = InMemoryAiAssistChatStore(),
    val consents: InMemoryAiAssistConsentStore = defaultConsents(),
    val receipts: InMemoryAiAssistImageEditReceipts = InMemoryAiAssistImageEditReceipts(),
    val approvals: InMemoryAiAssistImageEditApprovals = InMemoryAiAssistImageEditApprovals(),
    val editor: FakeAiAssistImageEditor = FakeAiAssistImageEditor(),
    var fetchHandler: suspend (AiAssistCaller, AiAssistImageSourceRef) -> AiAssistImageFetchData = { _, _ ->
      AiAssistImageFetchData(P32.jpeg(200, 120), AiAssistFileTypes.Jpeg)
    },
    val policy: AiAssistPolicy = AiAssistPolicy(),
    val imagesTempsDir: File = File(root, "images-held"),
    var nowMillis: Long = 1_765_000_000_000L,
  ) {
    val uids = mapOf(P32.Keyboard to 10_200, P32.Gallery to 10_300, P32.Notes to 10_400)
    val registry = AiAssistResultRegistry(
      authority = "${P32.PampAI}.ai.result",
      directory = File(root, "results"),
      uidOf = { uids[it] },
      clock = { nowMillis + testScope.testScheduler.currentTime },
      monotonic = { testScope.testScheduler.currentTime },
    )
    val reader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = null
      override fun open(uri: String): AiAssistIncoming = throw java.io.FileNotFoundException()
    }
    val imagesTemps = DirectoryAiAssistImageTemps(imagesTempsDir)
    val imagesHost = AiAssistImagesHost(
      provider = { AiAssistImagesCapabilities(webReady = true, webService = "Brave Search", galleryReady = true, galleryReason = null) },
      fetcher = { c, s -> fetchHandler(c, s) },
      codec = TestImageCodec,
      temps = imagesTemps,
      scope = testScope,
      clock = { testScope.testScheduler.currentTime },
      wallClock = { nowMillis + testScope.testScheduler.currentTime },
      io = StandardTestDispatcher(testScope.testScheduler),
    )
    val webHost = AiAssistWebHost(wallClock = { nowMillis + testScope.testScheduler.currentTime })
    val editHost = AiAssistImageEditHost(
      editor = editor,
      reader = reader,
      temps = DirectoryAiAssistImageTemps(File(root, "edit-in")),
      receipts = receipts,
      codec = TestImageCodec,
      scope = testScope,
      clock = { testScope.testScheduler.currentTime },
      wallClock = { nowMillis + testScope.testScheduler.currentTime },
      io = StandardTestDispatcher(testScope.testScheduler),
      approvals = approvals,
    )
    val host = AiAssistHost(
      executor = executor.contracted(),
      consents = consents,
      policy = policy,
      scope = testScope,
      clock = { testScope.testScheduler.currentTime },
      wallClock = { nowMillis + testScope.testScheduler.currentTime },
      io = StandardTestDispatcher(testScope.testScheduler),
      texts = AiAssistTextChats(chats),
      results = registry,
      parts = listOf(imagesHost, webHost, editHost),
    )

    fun client(
      pkg: String = P32.Keyboard,
      onWire: ((String, JsonObject, JsonObject) -> Unit)? = null,
      onBatchWire: ((String) -> Unit)? = null,
    ): AiAssistClient {
      val caller = P32.caller(pkg)
      val connector = AiAssistConnector {
        object : AiAssistConnection {
          override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
            val listener = onBatch?.let { cb ->
              AiAssistListener { b ->
                onBatchWire?.invoke(b)
                cb(b)
                true
              }
            }
            val resp = when (method) {
              AiAssistProtocol.METHOD_NEGOTIATE -> host.negotiate(json, supportsImport = false, verifiedPackage = pkg)
              AiAssistProtocol.METHOD_SCOPE -> host.scope(caller, json)
              AiAssistProtocol.METHOD_ASK -> host.ask(caller, json, listener).response
              AiAssistProtocol.METHOD_POLL -> host.poll(caller, json)
              AiAssistProtocol.METHOD_CANCEL -> host.cancel(caller, json)
              AiAssistProtocol.METHOD_CHAT -> host.chat(caller, json)
              else -> AiAssistHostProvider.dispatchExtension(method, host, caller, json, listener).response
            }
            onWire?.invoke(method, json, resp)
            return AiAssistReply.Ok(resp)
          }
          override fun close() {}
        }
      }
      return AiAssistClient(
        config = AiAssistClientConfig(requireHistory = pkg == P32.Keyboard),
        locate = { AiAssistClient.Located.Found(P32.pampai) },
        connector = connector,
        io = StandardTestDispatcher(testScope.testScheduler),
        clock = { testScope.testScheduler.currentTime },
      )
    }

    companion object {
      fun defaultConsents(): InMemoryAiAssistConsentStore = InMemoryAiAssistConsentStore().apply {
        for (p in listOf(P32.Keyboard, P32.Gallery, P32.Notes)) setAppConsent(p, AiAssistConsentState.Allowed)
        setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
        setNeedConsent(P32.Keyboard, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
        setNeedConsent(P32.Keyboard, AiAssistError.NeedsWeb, AiAssistConsentState.Allowed)
        setNeedConsent(P32.Keyboard, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
        setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      }
    }
  }

  private fun webCand(url: String = "https://cdn.example.org/a.jpg", id: String = "i1") = AiAssistImageCandidate(
    source = AiAssistImages.SourceWeb,
    thumbBytes = P32.jpeg(320, 200),
    fullMime = AiAssistFileTypes.Jpeg,
    fullWidth = 1024,
    fullHeight = 683,
    site = AiAssistImageSite("Example", "https://example.org/p"),
    sourceRef = AiAssistImageSourceRef.Web(url, AiAssistFileTypes.Jpeg),
    title = "Title",
    id = id,
  )

  // ── Rilievo #1 (BLOCCANTE · H4/V3-13) ────────────────────────────────────────────────────────────────────

  @Test fun `rilievo01_H4 non approva permanentemente un modello unknown su turno toccato o background`() = runTest {
    val editor = FakeAiAssistImageEditor(
      caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostUnknown, service = "OpenRouter", model = "secret-price-v1"),
    )
    val kit = RevKit(this, dir, editor = editor)
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "u1")))

    // 1a modifica: turno toccato -> mostra solo conferma puntuale (unknownPriceFirstTime == false), MAI approvazione permanente!
    val s1 = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "u1"),
      "modifica toccata", AiAssistOrigin.Foreground, touched = true, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    advanceUntilIdle()
    assertTrue(kit.client().imageEditStatus(s1.opId).done)
    assertEquals(1, editor.confirmations.size)
    assertFalse(editor.confirmations.single().unknownPriceFirstTime)
    assertFalse("non approvato su turno toccato", kit.approvals.isApproved(P32.Keyboard, "OpenRouter|secret-price-v1"))

    // 2a modifica: background -> ancora nessuna approvazione permanente!
    val sBg = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "u1"),
      "modifica background", AiAssistOrigin.Background, touched = false, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    advanceUntilIdle()
    assertTrue(kit.client().imageEditStatus(sBg.opId).done)
    assertEquals(2, editor.confirmations.size)
    assertFalse(editor.confirmations.last().unknownPriceFirstTime)
    assertFalse("non approvato su background", kit.approvals.isApproved(P32.Keyboard, "OpenRouter|secret-price-v1"))

    // 3a modifica: turno pulito (foreground, non toccato, non raffica) -> ORA mostra la frase H4/V3-13 e approva!
    val sClean = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "u1"),
      "modifica pulita", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    advanceUntilIdle()
    assertTrue(kit.client().imageEditStatus(sClean.opId).done)
    assertEquals(3, editor.confirmations.size)
    assertTrue("mostra l'avviso V3-13", editor.confirmations.last().unknownPriceFirstTime)
    assertTrue(editor.confirmations.last().text("it").contains("senza un limite di spesa"))
    assertTrue("approvato solo dopo l'avviso H4/V3-13", kit.approvals.isApproved(P32.Keyboard, "OpenRouter|secret-price-v1"))
  }

  // ── Rilievo #2 (BLOCCANTE · PA-06/H4) ────────────────────────────────────────────────────────────────────

  @Test fun `rilievo02a_editNow rifiuta cambio verso modello unknown non approvato sullo stesso servizio`() = runTest {
    val firstGate = CompletableDeferred<Unit>()
    val editor = FakeAiAssistImageEditor(
      caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostUnknown, service = "OpenRouter", model = "model-A"),
      script = { call ->
        if (call.instruction == "occupa-posto") firstGate.await()
        AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, "ok", "OpenRouter", "model-B", AiAssistImageEdit.CostUnknown)
      },
    )
    val kit = RevKit(this, dir, editor = editor)
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "q1")))

    kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "q1"),
      "occupa-posto", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    )
    runCurrent()
    assertTrue(kit.approvals.isApproved(P32.Keyboard, "OpenRouter|model-A"))

    // 2a modifica confermata su model-A in turno toccato, entra in coda
    val queued = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "q1"),
      "in-coda", AiAssistOrigin.Foreground, touched = true, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    runCurrent()
    assertEquals(AiAssistImageEdit.PhaseQueued, kit.client().imageEditStatus(queued.opId).phase)

    // In coda il modello su OpenRouter cambia a model-B (unknown, MAI approvato!)
    editor.caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostUnknown, service = "OpenRouter", model = "model-B")
    firstGate.complete(Unit)
    advanceUntilIdle()

    val status = kit.client().imageEditStatus(queued.opId)
    assertFalse("model-B non approvato non deve essere eseguito", status.done)
    assertEquals(AiAssistError.Failed, status.error?.code)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, status.error?.reason)
    assertEquals("zero spese per model-B", 1, editor.calls.size)
  }

  @Test fun `rilievo02b_editNow rifiuta passaggio free a paid sullo stesso servizio in keyboard`() = runTest {
    val firstGate = CompletableDeferred<Unit>()
    val editor = FakeAiAssistImageEditor(
      caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostFree, service = "Gemini", model = "free-v1"),
      script = { call ->
        if (call.instruction == "occupa") firstGate.await()
        AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, "ok", "Gemini", "paid-v1", AiAssistImageEdit.CostPaid)
      },
    )
    val kit = RevKit(this, dir, editor = editor)
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "fp1")))

    kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "fp1"),
      "occupa", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    )
    runCurrent()

    val queued = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "fp1"),
      "in-coda-free", AiAssistOrigin.Foreground, touched = true, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    runCurrent()
    assertFalse(editor.confirmations.single().text("it").contains("Può costare"))

    // Passaggio da free a paid sullo stesso servizio Gemini -> deve fallire con model_changed!
    editor.caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostPaid, service = "Gemini", model = "paid-v1")
    firstGate.complete(Unit)
    advanceUntilIdle()

    val status = kit.client().imageEditStatus(queued.opId)
    assertFalse("free->paid sullo stesso servizio deve fermarsi", status.done)
    assertEquals(AiAssistError.Failed, status.error?.code)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, status.error?.reason)
    assertEquals(1, editor.calls.size)
  }

  // ── Rilievo #3 (BLOCCANTE · Prova 15 & Privacy Allegato A § 6.3) ─────────────────────────────────────────

  @Test fun `rilievo03_chiave Brave oscurata anche in Stream sopra maxHold e edit_started e toString redatti`() = runTest {
    val braveKey = "BSA${""}1234567890abcdefghijklmnop"

    // 3a: Stream > 256 char senza spazi tagliato esattamente dentro BSA
    val sSplit = AiAssistRedaction.Stream()
    val totalSplit = sSplit.push("x".repeat(250) + ":" + braveKey.substring(0, 10) + "a".repeat(20)) +
      sSplit.push("b".repeat(10) + " ") + sSplit.drain()
    assertFalse("chiave spezzata non trapela: $totalSplit", totalSplit.contains("BSA${""}1234"))
    assertTrue("sostituita da Hidden: $totalSplit", totalSplit.contains(AiAssistRedaction.Hidden))

    // 3b: JSON > 256 char senza spazi con chiave Brave completa
    val sReal = AiAssistRedaction.Stream()
    val totalReal = sReal.push("{\"url\":\"https://api.search.brave.com/" + "a".repeat(215) + "\",\"v\":\"" + braveKey) +
      sReal.push("\",\"code\":401}") + sReal.drain()
    assertFalse("chiave Brave oscurata nel JSON > 256 char: $totalReal", totalReal.contains(braveKey))
    assertTrue(totalReal.contains(AiAssistRedaction.Hidden))

    // 3c: taglio su "B" | "SA..." e su "BS" | "A..."
    val sB = AiAssistRedaction.Stream()
    val outB = sB.push("k=B") + sB.push("SA${""}1234567890abcdefghijklmnop ") + sB.drain()
    assertFalse("taglio dopo B oscurato: $outB", outB.contains(braveKey))
    assertTrue(outB.contains(AiAssistRedaction.Hidden))

    val sBS = AiAssistRedaction.Stream()
    val outBS = sBS.push("k=BS") + sBS.push("A1234567890abcdefghijklmnop ") + sBS.drain()
    assertFalse("taglio dopo BS oscurato: $outBS", outBS.contains(braveKey))
    assertTrue(outBS.contains(AiAssistRedaction.Hidden))

    // 3d: edit_started.instruction passa da AiAssistRedaction.scrub
    lateinit var kit: RevKit
    val editor = FakeAiAssistImageEditor(
      caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostFree, service = "Gemini", model = "free"),
    )
    val executor = ScriptedExecutor { call, sink ->
      val ctx = call.images!!.context.single()
      kit.host.startImageEditFor(call, sink, AiAssistImageEditSource.Held(ctx.resultId, ctx.itemId), "usa $braveKey per modificare")
      sink.text("ok")
    }
    kit = RevKit(this, dir, executor = executor, editor = editor)
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "k1")))
    val prog = kit.client().ask(
      AiAssistRequest(
        AiAssistTask.answer("modifica"),
        history = AiAssistRequest.HistoryNone,
        images = AiAssistImageOptions(accept = true, context = listOf(AiAssistImageContext(pub.batch.resultId, "k1"))),
      ),
    ).toList().last()
    val ev = prog.editStarted.single()
    assertFalse("chiave Brave rimossa da edit_started.instruction: ${ev.instruction}", ev.instruction.contains(braveKey))
    assertTrue(ev.instruction.contains(AiAssistRedaction.Hidden))

    // 3e: toString() dei tipi P-35 non espone istruzioni, titoli, URL, percorsi o modelView
    val startedStr = AiAssistImageEditStarted("res1", "i1", AiAssistImageEdit.newOpId(), "togli la mia ex fidanzata").toString()
    assertFalse("AiAssistImageEditStarted.toString nasconde instruction", startedStr.contains("ex fidanzata"))

    val itemStr = pub.batch.items.single().toString()
    assertFalse("AiAssistImageItem.toString nasconde title", itemStr.contains("Title"))
    assertFalse("AiAssistImageItem.toString nasconde site.page", itemStr.contains("https://example.org/p"))

    assertFalse(AiAssistImageSourceRef.Web("https://secret.example/token=abc").toString().contains("secret.example"))
    assertFalse(AiAssistImageSourceRef.Gallery("photo-segreta-42").toString().contains("photo-segreta-42"))
    assertFalse(AiAssistImageSourceRef.Edit("/data/user/0/segreto.jpg", AiAssistFileTypes.Jpeg).toString().contains("segreto.jpg"))
    assertFalse("AiAssistPublishedImages.toString nasconde modelView", pub.toString().contains("Trovate"))
  }

  // ── Rilievo #4 (ALTA · Contratto V3-15 / Prova 40) ───────────────────────────────────────────────────────

  @Test fun `rilievo04_V3-15 SourceEdit registrato prima di done e resultId itemId trasmessi sul filo`() = runTest {
    val editGate = CompletableDeferred<Unit>()
    val editor = FakeAiAssistImageEditor(
      caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostFree, service = "Gemini", model = "free"),
      script = { call ->
        if (call.instruction == "prima modifica") editGate.await()
        AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, "ok", "Gemini", "free", AiAssistImageEdit.CostFree)
      },
    )
    val kit = RevKit(this, dir, editor = editor)
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "e0")))

    val wireStatuses = ArrayList<JsonObject>()
    val kbd = kit.client(onWire = { method, _, resp ->
      if (method == AiAssistImageEdit.MethodStatus) wireStatuses += resp
    })

    // Verifica anche assenza di race: nel momento stesso in cui `observeImageEdit` vede `done`, `SourceEdit` e' GIA' vivo!
    val s1 = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(pub.batch.resultId, "e0"),
      "prima modifica", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    var resolvedOnDone = false
    val observed = ArrayList<AiAssistImageEditProgress>()
    val obsJob = launch {
      kbd.observeImageEdit(s1.opId).collect { p ->
        observed += p
        if (p.done) {
          val ei = p.result?.editItem
          resolvedOnDone = ei != null && kit.imagesHost.resolveContext(P32.Keyboard, listOf(ei)).size == 1
        }
      }
    }
    runCurrent()
    editGate.complete(Unit)
    advanceUntilIdle()
    obsJob.join()
    assertTrue("SourceEdit gia' registrato prima di done (niente race)", resolvedOnDone)
    assertNotNull("observeImageEdit riceve editItem direttamente in done", observed.last().result?.editItem)

    val status = kbd.imageEditStatus(s1.opId)
    assertTrue(status.done)

    // Sul filo `done` deve portare `editItem: {resultId, itemId}` utilizzabile in un processo separato!
    val doneObj = wireStatuses.last()["done"] as? JsonObject
    val editItemObj = doneObj?.get("editItem") as? JsonObject
    assertNotNull("done sul filo porta editItem per V3-15: $doneObj", editItemObj)
    val wireEditResultId = editItemObj!!["resultId"]!!.jsonPrimitive.content
    val wireEditItemId = editItemObj["itemId"]!!.jsonPrimitive.content
    assertEquals(status.result!!.ref.id, wireEditResultId)
    assertEquals(AiAssistImages.EditItemId, wireEditItemId)
    assertEquals(AiAssistImageContext(wireEditResultId, wireEditItemId), status.result!!.editItem)

    // Anche dopo releaseImageEdit, il cliente con il solo {resultId, itemId} ricevuto sul filo puo' fare la 2a modifica!
    assertTrue(kbd.releaseImageEdit(s1.opId))
    val wireCtx = AiAssistImageContext(wireEditResultId, wireEditItemId)
    val resolved = kit.imagesHost.resolveContext(P32.Keyboard, listOf(wireCtx))
    assertEquals(1, resolved.size)
    assertEquals(AiAssistImages.SourceEdit, resolved.single().source)

    val s2 = kit.host.startImageEditFor(
      P32.caller(P32.Keyboard), AiAssistImageEditSource.Held(wireCtx.resultId, wireCtx.itemId),
      "seconda modifica dal filo", AiAssistOrigin.Foreground, touched = false, sendId = AiAssistChatIds.next(),
    ) as AiAssistImageEditStart.Started
    advanceUntilIdle()
    assertTrue("2a modifica riuscita usando {resultId, itemId} dal filo", kbd.imageEditStatus(s2.opId).done)
    assertEquals(2, editor.calls.size)
  }

  // ── Rilievo #5 (MEDIA · SSRF Prova 11) ───────────────────────────────────────────────────────────────────

  @Test fun `rilievo05_SSRF AiAssistWebGuard e images_fetch rifiutano IPv4 ottali hex e IPv6 NAT64 6to4 Teredo`() = runTest {
    val forbiddenUrls = listOf(
      "https://0177.0.0.1/secret.jpg",
      "https://012.0.0.1/secret.jpg",
      "https://0x7f.0.0.1/secret.jpg",
      "https://0x7f000001/secret.jpg",
      "https://2130706433/secret.jpg",
      "https://127.1/secret.jpg",
      "https://127.000.000.001/secret.jpg",
      "https://[64:ff9b::127.0.0.1]/secret.jpg",
      "https://[64:ff9b::169.254.169.254]/meta",
      "https://[64:ff9b:1::1]/secret.jpg",
      "https://[2002:7f00:0001::]/secret.jpg",
      "https://[::ffff:0:127.0.0.1]/secret.jpg",
      "https://[2001:0000::1]/secret.jpg",
      "https://[100::1]/secret.jpg",
      "https://[2001:db8::1]/secret.jpg",
      "https://[::127.0.0.1]/secret.jpg",
    )
    for (u in forbiddenUrls) {
      val check = AiAssistWebGuard.validateUrl(u)
      assertTrue("URL non pubblico deve essere rifiutato: $u -> $check", check is AiAssistWebUrlCheck.Refused)
    }

    // URL pubblici reali (domini, IPv4 pubblico canonico, IPv6 pubblico) restano ammessi!
    for (ok in listOf(
      "https://cdn.example.org/pic.jpg",
      "https://1.1.1.1/pic.jpg",
      "https://[2606:4700:4700::1111]/pic.jpg",
    )) {
      val check = AiAssistWebGuard.validateUrl(ok)
      assertTrue("URL pubblico ammesso: $ok -> $check", check is AiAssistWebUrlCheck.Allowed)
    }

    // images_fetch non deve mai chiamare il fetcher su 0177.0.0.1 o 64:ff9b::127.0.0.1
    var fetchedCount = 0
    val kit = RevKit(this, dir, fetchHandler = { _, _ ->
      fetchedCount++
      AiAssistImageFetchData(P32.jpeg(32, 32), AiAssistFileTypes.Jpeg)
    })
    val pub = kit.imagesHost.publishBatch(
      P32.caller(P32.Keyboard),
      listOf(
        webCand(url = "https://0177.0.0.1/secret.jpg", id = "oct"),
        webCand(url = "https://[64:ff9b::127.0.0.1]/secret.jpg", id = "nat64"),
      ),
    )
    val r1 = kit.client().fetchImage(pub.batch.resultId, "oct") as AiAssistImageFetchResult.Failed
    val r2 = kit.client().fetchImage(pub.batch.resultId, "nat64") as AiAssistImageFetchResult.Failed
    assertEquals(AiAssistError.ImageFetchFailed, r1.error.code)
    assertEquals(AiAssistImages.FetchRefused, r1.error.reason)
    assertEquals(AiAssistError.ImageFetchFailed, r2.error.code)
    assertEquals(AiAssistImages.FetchRefused, r2.error.reason)
    assertEquals("fetcher mai chiamato su URL SSRF", 0, fetchedCount)
  }

  // ── Rilievo #6 (MEDIA · Protocollo) ──────────────────────────────────────────────────────────────────────

  @Test fun `rilievo06_revoca consenso durante images_fetch in corso notifica subito errore senza timeout`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val kit = RevKit(this, dir, fetchHandler = { _, _ ->
      gate.await()
      AiAssistImageFetchData(P32.jpeg(32, 32), AiAssistFileTypes.Jpeg)
    })
    val pub = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "rev1")))
    val kbd = kit.client()

    val deferred = async { kbd.fetchImage(pub.batch.resultId, "rev1") }
    runCurrent()
    kit.host.setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Denied)
    advanceTimeBy(1_000L)
    assertTrue("il client deve ricevere subito l'errore dopo la revoca", deferred.isCompleted)
    val res = deferred.await() as AiAssistImageFetchResult.Failed
    assertEquals(AiAssistError.ConsentRequired, res.error.code)
    assertEquals(setOf(AiAssistError.NeedsImages), res.error.needs)

    // Anche revoca dell'app (`NeedsApp` -> Denied) durante un fetch in corso notifica subito `not_authorized`!
    kit.host.setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
    val pub2 = kit.imagesHost.publishBatch(P32.caller(P32.Keyboard), listOf(webCand(id = "rev2")))
    val deferred2 = async { kbd.fetchImage(pub2.batch.resultId, "rev2") }
    runCurrent()
    kit.host.setAppConsent(P32.Keyboard, AiAssistConsentState.Denied)
    advanceTimeBy(1_000L)
    assertTrue("il client deve ricevere subito not_authorized", deferred2.isCompleted)
    val res2 = deferred2.await() as AiAssistImageFetchResult.Failed
    assertEquals(AiAssistError.NotAuthorized, res2.error.code)
  }

  // ── Rilievo #7 (MINORE · Startup cleanup, protocol == null, potatura mappe) ──────────────────────────────

  @Test fun `rilievo07_attach pulisce temps orfani, fetch rifiuta protocol null e mappe si potano`() = runTest {
    // 7a: file temporaneo orfano rimosso all'avvio di AiAssistImagesHost.attach
    val orphanDir = File(dir, "orphan-temps").apply { mkdirs() }
    val orphan = File(orphanDir, "old-edit.img").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    assertTrue(orphan.exists())
    val kit = RevKit(this, File(dir, "startup-check"), imagesTempsDir = orphanDir)
    assertFalse("file temporaneo orfano rimosso in AiAssistImagesHost.attach", orphan.exists())

    // 7b: images_fetch senza `protocol` rifiutato con `needs_update`
    val noProto = buildJsonObject {
      put("resultId", "res12345678901234")
      put("itemId", "i1")
    }
    val resp = kit.host.partMethod(AiAssistImages.MethodFetch)!!
      .call(P32.caller(P32.Keyboard), noProto, null).response
    assertEquals("protocol == null rifiutato con needs_update", AiAssistError.NeedsUpdate, resp.errorCode())

    // 7c: potatura mappe per giorno e oltre 512 domande in AiAssistWebHost
    repeat(600) { i ->
      kit.webHost.tryConsumeTool(P32.Keyboard, "q-$i", "cerca_web")
    }
    kit.nowMillis += 86_400_000L // giorno successivo: i contatori del giorno precedente vengono potati e ripartono!
    assertNull("il giorno dopo la quota giornaliera riparte", kit.webHost.tryConsumeTool(P32.Keyboard, "q-next", "cerca_web"))
  }

  // ── Sonde di hardening permanenti (spoofing 12 varianti, untrusted matrix, PNG alfa/opaco, >20 MiB, timeout) ─

  @Test fun `hardening_spoofing 12 varianti tools su v3 v4 v5 e matrice untrusted e images_fetch`() = runTest {
    val kit = RevKit(this, dir)
    val filesKit = FilesKit()
    try {
      val hostV4 = AiAssistHost(
        kit.executor.contracted(),
        RevKit.defaultConsents().apply { setFileConsent(P32.Notes, AiAssistConsentState.Allowed) },
        AiAssistPolicy(), scope = this, io = StandardTestDispatcher(testScheduler), files = filesKit.host,
      )
      val variants: List<Pair<String, JsonElement>> = listOf(
        "exact" to JsonPrimitive("keyboard"),
        "upper" to JsonPrimitive("KEYBOARD"),
        "mixed" to JsonPrimitive("Keyboard"),
        "leading_space" to JsonPrimitive(" keyboard"),
        "trailing_space" to JsonPrimitive("keyboard "),
        "null_char" to JsonPrimitive("keyboard\u0000"),
        "empty" to JsonPrimitive(""),
        "json_null" to JsonNull,
        "number" to JsonPrimitive(1),
        "bool" to JsonPrimitive(true),
        "array" to JsonArray(listOf(JsonPrimitive("keyboard"))),
        "object" to buildJsonObject { put("mode", "keyboard") },
      )
      for ((label, value) in variants) {
        val v5 = v5Json(none(AiAssistTask.answer("ciao"))).with("tools", value)
        assertEquals("v5/$label", AiAssistError.NeedsUpdate, kit.host.ask(P32.caller(P32.Keyboard), v5, null).response.errorCode())

        val v3 = buildJsonObject {
          put("protocol", 3)
          put("task", buildJsonObject { put("kind", "answer"); put("text", "ciao") })
          put("tools", value)
        }
        assertEquals("v3/$label", AiAssistError.NeedsUpdate, kit.host.ask(P32.caller(P32.Notes), v3, null).response.errorCode())

        val v4 = buildJsonObject {
          put("protocol", 4)
          put("sendId", AiAssistChatIds.next())
          put("task", buildJsonObject { put("kind", "answer"); put("text", "ciao") })
          put("tools", value)
          put("chat", buildJsonObject { put("new", true) })
        }
        assertEquals("v4/$label", AiAssistError.NeedsUpdate, hostV4.ask(P32.caller(P32.Notes), v4, null).response.errorCode())
      }
      advanceUntilIdle()
      assertTrue(kit.executor.calls.isEmpty())
    } finally {
      filesKit.dir.deleteRecursively()
    }

    // PNG trasparente -> PNG; PNG opaco -> JPEG; >20 MiB -> too_large; timeout web 20s -> network; galleria 60s -> unreachable
    var handler: suspend (AiAssistCaller, AiAssistImageSourceRef) -> AiAssistImageFetchData = { _, _ ->
      AiAssistImageFetchData(P32.jpeg(32, 32), AiAssistFileTypes.Jpeg)
    }
    val kit2 = RevKit(this, File(dir, "fetch-cases"), fetchHandler = { c, r -> handler(c, r) })
    val kbd = kit2.client()
    val pub = kit2.imagesHost.publishBatch(
      P32.caller(P32.Keyboard),
      listOf(
        webCand(id = "trans"),
        webCand(id = "opaque"),
        webCand(id = "oversize"),
        webCand(id = "wtimeout"),
        AiAssistImageCandidate(
          source = AiAssistImages.SourceGallery,
          thumbBytes = P32.jpeg(100, 80),
          fullMime = AiAssistFileTypes.Jpeg,
          fullWidth = 1000,
          fullHeight = 800,
          site = AiAssistImageSite("MyCloud Gallery", null),
          sourceRef = AiAssistImageSourceRef.Gallery("p-nas"),
          id = "gtimeout",
        ),
      ),
    )
    val alphaPng = TestImageCodec.encode(AiAssistRaster(10, 10, IntArray(100) { 0x80FF0000.toInt() }), AiAssistFileTypes.Png, 100)
    handler = { _, _ -> AiAssistImageFetchData(alphaPng, AiAssistFileTypes.Png) }
    assertEquals(AiAssistFileTypes.Png, (kbd.fetchImage(pub.batch.resultId, "trans") as AiAssistImageFetchResult.Ready).full.ref.mime)

    handler = { _, _ -> AiAssistImageFetchData(P32.png(10, 10), AiAssistFileTypes.Png) }
    assertEquals(AiAssistFileTypes.Jpeg, (kbd.fetchImage(pub.batch.resultId, "opaque") as AiAssistImageFetchResult.Ready).full.ref.mime)

    handler = { _, _ -> AiAssistImageFetchData(ByteArray(20 * 1024 * 1024 + 1), AiAssistFileTypes.Jpeg) }
    val rBig = kbd.fetchImage(pub.batch.resultId, "oversize") as AiAssistImageFetchResult.Failed
    assertEquals(AiAssistImages.FetchTooLarge, rBig.error.reason)

    handler = { _, _ -> delay(120_000L); AiAssistImageFetchData(P32.jpeg(8, 8), AiAssistFileTypes.Jpeg) }
    assertEquals(AiAssistImages.FetchNetwork, (kbd.fetchImage(pub.batch.resultId, "wtimeout") as AiAssistImageFetchResult.Failed).error.reason)
    assertEquals(AiAssistImages.FetchUnreachable, (kbd.fetchImage(pub.batch.resultId, "gtimeout") as AiAssistImageFetchResult.Failed).error.reason)
  }
}
