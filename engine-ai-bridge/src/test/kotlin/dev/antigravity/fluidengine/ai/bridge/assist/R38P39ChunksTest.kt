package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · Gruppo 5 · Pacchetto 13 (`dispositivo-ponte`) · Prove TDD complete di **P-39** (`assist_dictate_chunks`):
 * copre tutti i 15 punti di `[IA] P-39 § 8` + limiti, timeout, consenso, R-14 connessione aperta, `toString()` redatto
 * e retrocompatibilita' `dictate` v1 + riflessione campi ABI.
 */
class R38P39ChunksTest {

  private val keyboardPkg = AiAssistPolicy.KeyboardPackage
  private val keyboardCaller = AiAssistCaller(keyboardPkg, "Fluid Keyboard")

  private fun voiceWav(durationMillis: Int = 2_000, amplitude: Int = 6_000, freqHz: Double = 300.0): ByteArray {
    val samples = (AiAssistDictation.SampleRate * durationMillis) / 1_000
    val dataBytes = samples * 2L
    val out = ByteArray(AiAssistDictation.WavHeaderBytes + dataBytes.toInt())
    System.arraycopy(AiAssistDictation.wavHeader(dataBytes), 0, out, 0, AiAssistDictation.WavHeaderBytes)
    var off = AiAssistDictation.WavHeaderBytes
    for (i in 0 until samples) {
      val s = (sin(2.0 * PI * freqHz * i / AiAssistDictation.SampleRate) * amplitude).toInt().toShort().toInt()
      out[off++] = (s and 0xFF).toByte()
      out[off++] = ((s shr 8) and 0xFF).toByte()
    }
    return out
  }

  private fun ambientNoiseWav(durationMillis: Int = 2_000, amplitude: Int = 180): ByteArray {
    // Sopra SilencePeak (32) ma sotto la soglia vocale RMS (500): puro rumore d'ambiente.
    return voiceWav(durationMillis, amplitude = amplitude, freqHz = 250.0)
  }

  private fun silentWav(durationMillis: Int = 1_500): ByteArray = voiceWav(durationMillis, amplitude = 10)

  private fun audioOf(bytes: ByteArray): AiAssistDictationAudio = AiAssistDictationAudio(object : AiAssistFileSource() {
    override val size: Long = bytes.size.toLong()
    override fun open(): InputStream = ByteArrayInputStream(bytes)
    override fun close() {}
  }, AiAssistDictation.Wav)

  private class FakeAttachments(private val pkg: String) : AiAssistAttacher {
    val active = LinkedHashMap<String, ByteArray>()
    val opened = CopyOnWriteArrayList<String>()
    val offered = AtomicInteger(0)
    val closedHandles = AtomicInteger(0)
    private val registry = AiAssistAttachmentRegistry(
      authority = "$pkg.ai.attach",
      grant = { _, _ -> },
      revoke = { _, uri -> if (active.remove(uri) != null) closedHandles.incrementAndGet() },
      schedule = { _, _ -> ({}) },
      run = { it() },
    )

    override fun offer(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle =
      offerAudio(source, host, 60_000L)

    override fun offerAudio(source: AiAssistFileSource, host: AiAssistHostInfo, transferMillis: Long): AiAssistAttachmentHandle {
      offered.incrementAndGet()
      val bytes = source.open().use { it.readBytes() }
      val handle = registry.offer(AiAssistFileSource.bytes(bytes), host.packageName, host.uid, transferMillis, transferMillis)
      active[handle.uri] = bytes
      return handle
    }

    fun reader() = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = if (authority == "$pkg.ai.attach") pkg else null
      override fun open(uri: String): AiAssistIncoming {
        opened += uri
        val bytes = active[uri] ?: throw java.io.FileNotFoundException(uri)
        val stream = ByteArrayInputStream(bytes)
        return object : AiAssistIncoming {
          override val stream: InputStream = stream
          override fun checkError() {}
          override fun close() { stream.close() }
        }
      }
    }
  }

  private class FakeEngine(
    var caps: AiAssistDictateChunksCapabilities = AiAssistDictateChunksCapabilities(ready = true, rtf = 0.12, clean = true),
    var onLoad: suspend () -> Unit = {},
    var onTranscribe: suspend (AiAssistLocalChunkCall) -> AiAssistLocalChunkTranscript = { call ->
      val w = "parola${call.index}"
      AiAssistLocalChunkTranscript(
        text = w,
        words = listOf(AiAssistTimedWord(w, 100L, 600L)),
        rawText = "ehm $w",
        measuredRtf = 0.12,
      )
    },
  ) : AiAssistLocalDictationEngine {
    val loadCalls = AtomicInteger(0)
    val transcribeCalls = CopyOnWriteArrayList<Int>()
    override fun capabilities(caller: AiAssistCaller) = caps
    override suspend fun load() {
      loadCalls.incrementAndGet()
      onLoad()
    }
    override suspend fun transcribe(call: AiAssistLocalChunkCall): AiAssistLocalChunkTranscript {
      transcribeCalls += call.index
      return onTranscribe(call)
    }
  }

  private class TrackingConnector(
    private val host: AiAssistHost,
    private val caller: AiAssistCaller,
  ) : AiAssistConnector {
    val openedCount = AtomicInteger(0)
    val closedCount = AtomicInteger(0)
    val methods = CopyOnWriteArrayList<String>()
    val liveRequestIds = CopyOnWriteArrayList<String>()

    override fun open(hostInfo: AiAssistHostInfo): AiAssistConnection {
      openedCount.incrementAndGet()
      val closed = AtomicBoolean(false)
      return object : AiAssistConnection {
        override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
          methods += method
          val listener = onBatch?.let { send -> AiAssistListener { send(it); true } }
          val resp = when (method) {
            AiAssistProtocol.METHOD_NEGOTIATE -> AiAssistHostProvider.dispatchImportOrNegotiate(method, host, caller.packageName, json.toString(), null)
            AiAssistProtocol.METHOD_SCOPE -> host.scope(caller, json)
            AiAssistProtocol.METHOD_ASK -> host.ask(caller, json, listener).response
            AiAssistProtocol.METHOD_DICTATE -> host.dictate(caller, json, listener).response
            AiAssistProtocol.METHOD_DICTATE_STATUS -> host.dictationStatus(caller, json)
            AiAssistProtocol.METHOD_DICTATE_CANCEL -> host.cancelDictation(caller, json)
            else -> {
              val outcome = AiAssistHostProvider.dispatchExtension(method, host, caller, json, listener)
              outcome.session?.id?.let { liveRequestIds += it }
              outcome.response
            }
          }
          return AiAssistReply.Ok(resp)
        }
        override fun close() {
          if (closed.compareAndSet(false, true)) closedCount.incrementAndGet()
        }
      }
    }
  }

  private class Env(
    val engine: FakeEngine,
    val attachments: FakeAttachments,
    val tempsDir: File,
    val temps: DirectoryAiAssistAudioTemps,
    val chunkHost: AiAssistDictateChunksHost,
    val host: AiAssistHost,
    val connector: TrackingConnector,
    val client: AiAssistClient,
    val consents: InMemoryAiAssistConsentStore,
    val clockValue: () -> Long,
    val setClock: (Long) -> Unit,
  )

  private fun TestScope.env(
    engine: FakeEngine = FakeEngine(),
    corrector: AiAssistCorrector? = null,
    executor: AiAssistExecutor = ScriptedExecutor { _, sink -> sink.text("Testo stilizzato.") },
    extraParts: List<AiAssistHostPart> = emptyList(),
    limits: AiAssistDictateChunksLimits = AiAssistDictateChunksLimits(),
    hostReady: Boolean = true,
    allowConsent: Boolean = true,
    registry: AiAssistResultRegistry? = null,
    dictationHost: AiAssistDictationHost? = null,
    includeChunksPart: Boolean = true,
  ): Env {
    var now = 10_000L
    val dispatcher = StandardTestDispatcher(testScheduler)
    val tempsDir = Files.createTempDirectory("r38-p39-temps").toFile()
    val temps = DirectoryAiAssistAudioTemps(tempsDir)
    val attachments = FakeAttachments(keyboardPkg)
    val chunkHost = AiAssistDictateChunksHost(
      engine = engine,
      reader = attachments.reader(),
      temps = temps,
      corrector = corrector,
      limits = limits,
      scope = backgroundScope,
      clock = { now },
      io = dispatcher,
    )
    val consents = InMemoryAiAssistConsentStore().apply {
      if (allowConsent) setAppConsent(keyboardPkg, AiAssistConsentState.Allowed)
      setAppConsent(NotesP7, AiAssistConsentState.Allowed)
      setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
    }
    val allParts = buildList {
      if (includeChunksPart) add(chunkHost)
      addAll(extraParts)
    }
    val host = AiAssistHost(
      executor = executor,
      consents = consents,
      ready = { if (hostReady) ReadyState(true) else ReadyState(false, "no_key") },
      scope = backgroundScope,
      io = dispatcher,
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      dictation = dictationHost,
      results = registry,
      parts = allParts,
    )
    val connector = TrackingConnector(host, keyboardCaller)
    val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 101)
    val client = AiAssistClient(
      config = AiAssistClientConfig(requireHistory = true),
      locate = { AiAssistClient.Located.Found(info) },
      connector = connector,
      io = dispatcher,
      attacher = attachments,
    )
    return Env(engine, attachments, tempsDir, temps, chunkHost, host, connector, client, consents, { now }, { now = it })
  }

  // ── 1–3: le 3 prove TDD rosse su f6e47fc3, ora VERDI ────────────────────────────────────────────────────

  @Test fun prova01_capacitaAssistDictateChunksRegistrataSenzaToccareDictateV1() {
    assertEquals("dictate.version deve restare 1", 1, AiAssistDictationCapabilities.Version)
    val f = AiAssistFeatures.Known.firstOrNull { it.capability == "assist_dictate_chunks" }
    assertNotNull("assist_dictate_chunks deve essere registrata in AiAssistFeatures.Known", f)
    assertEquals("dictateChunks", f!!.block)
    assertEquals(1, f.version)
    assertEquals("dictate_chunks", f.needs)
  }

  @Test fun prova02_codiciErroreDictateChunksEProtocolloNeeds() {
    for (code in listOf("chunk_out_of_order", "chunk_too_long")) {
      assertTrue("codice mancante in AiAssistError.Codes: $code", code in AiAssistError.Codes)
      val itMsg = AiAssistTexts.message(AiAssistError(code), "it")
      val enMsg = AiAssistTexts.message(AiAssistError(code), "en")
      assertTrue("messaggio IT generico per $code: $itMsg", itMsg != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "it"))
      assertTrue("messaggio EN generico per $code: $enMsg", enMsg != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "en"))
    }
    val err = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf("dictate_chunks"))
    val wire = AiAssistProtocol.errorResponse(err)
    val parsed = AiAssistProtocol.errorOf(wire)!!
    assertTrue("needsOf deve preservare dictate_chunks", "dictate_chunks" in parsed.needs)
    assertTrue(parsed.needsDictateChunks)
    assertTrue(AiAssistTexts.message(parsed, "it") != AiAssistTexts.message(AiAssistError(AiAssistError.NeedsUpdate), "it"))
  }

  @Test fun prova03_negotiationRequestChiedeAssistDictateChunks() {
    val req = AiAssistProtocol.negotiationRequest()
    assertTrue("negotiationRequest deve includere assist_dictate_chunks", req.toString().contains("assist_dictate_chunks"))
  }

  // ── Prove [IA] P-39 § 8 (1–15) + robustezza ─────────────────────────────────────────────────────────────

  @Test fun p39_prova01_tastieraVecchiaDictateV1FunzionaSuPampAINuovaENuovaTastieraSuVecchiaDaNeedsUpdate() = runTest {
    // 1. PampAI nuova (con dictate v1 + assist_dictate_chunks) negoziata da tastiera vecchia (solo dictate v1)
    val dictTemps = DirectoryAiAssistAudioTemps(Files.createTempDirectory("r38-p39-v1").toFile())
    val dictHost = AiAssistDictationHost(
      transcriber = object : AiAssistTranscriber {
        override fun capabilities(caller: AiAssistCaller) = AiAssistDictationCapabilities()
        override suspend fun transcribe(call: AiAssistTranscription) = AiAssistTranscript("ciao mondo", "it")
      },
      reader = FakeAttachments(keyboardPkg).reader(),
      temps = dictTemps,
    )
    val eNew = env(dictationHost = dictHost)
    val oldClientNegotiate = AiAssistProtocol.negotiationRequest(emptyList())
    val agreedOld = AiAssistProtocol.agreement(eNew.host.negotiate(oldClientNegotiate), emptyList())!!
    assertEquals(5, agreedOld.protocol)
    assertTrue(agreedOld.dictate)
    assertEquals(1, agreedOld.dictateVersion)
    assertFalse("tastiera vecchia non negozia dictateChunks", agreedOld.has(AiAssistFeatures.DictateChunks))

    // Dettatura v1 (solo testo) sulla PampAI nuova continua a funzionare identica
    val start = eNew.client.dictate(AiAssistDictationRequest(text = "ciao mondo", style = AiAssistDictation.StyleClean))
    assertTrue(start is AiAssistDictationStart.Started)

    // 2. Nuova tastiera contro PampAI vecchia (senza AiAssistDictateChunksHost): needs_update senza creare URI!
    val eOld = env(includeChunksPart = false)
    val refused = eOld.client.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.NeedsUpdate, refused.error.code)
    assertTrue(refused.error.needsDictateChunks)
    assertEquals("nessun indirizzo creato se manca la capacita'", 0, eOld.attachments.offered.get())
    assertNull(eOld.client.check().dictateChunks)
  }

  @Test fun p39_prova02_pezziFinitiFuoriOrdineEsconoInOrdineConWordsInTempoDiSessione() = runTest {
    // Pezzo 0 resta bloccato finche' pezzo 1 non ha gia' finito -> verifica ordine rigoroso + words (prove 2 e 12)!
    val gate0 = CompletableDeferred<Unit>()
    val chunk1Done = CompletableDeferred<Unit>()
    val engine = FakeEngine(onTranscribe = { call ->
      if (call.index == 0) {
        gate0.await()
        AiAssistLocalChunkTranscript("primo pezzo", listOf(AiAssistTimedWord("primo", 100, 400), AiAssistTimedWord("pezzo", 450, 900)), rawText = "ehm primo pezzo")
      } else {
        chunk1Done.complete(Unit)
        AiAssistLocalChunkTranscript("secondo pezzo", listOf(AiAssistTimedWord("secondo", 200, 700), AiAssistTimedWord("pezzo", 750, 1200)), rawText = "secondo pezzo")
      }
    })
    val e = env(engine = engine)
    val opened = e.client.openDictationSession(AiAssistDictateChunksOpenRequest(language = "it", raw = true)) as AiAssistDictateChunksOpenResult.Opened
    val s = opened.session
    assertTrue("connessione tenuta aperta (R-14)", s.isConnectionOpen)
    assertEquals(12_500L, s.device.targetMillis) // 1500 / 0.12 = 12500 ms

    val observedOrder = CopyOnWriteArrayList<Int>()
    val collector = launch {
      s.progress.collect { p ->
        p.chunks.filter { it.replacesPhoneText }.forEach { ch ->
          if (ch.index !in observedOrder) observedOrder += ch.index
        }
      }
    }

    assertTrue(s.sendChunk(0, 1_000L, 11_000L, audioOf(voiceWav())).accepted)
    assertTrue(s.sendChunk(1, 11_000L, 21_000L, audioOf(voiceWav()), last = true).accepted)
    runCurrent()
    chunk1Done.await()
    runCurrent()

    // Pezzo 1 ha finito la trascrizione ma NON deve essere ancora uscito perche' manca lo 0!
    assertTrue("nessun clean prima dello 0", s.progress.value.chunks.none { it.index == 1 && it.replacesPhoneText })

    // Sblocchiamo lo 0 -> escono 0 poi 1 in ordine e poi session_done
    gate0.complete(Unit)
    runCurrent()

    val finalProgress = s.progress.first { it.done }
    collector.cancel()
    assertEquals(listOf(0, 1), observedOrder.toList())
    assertEquals(2, finalProgress.totalChunks)
    assertTrue(finalProgress.failedIndices.isEmpty())

    // Prova 12: `clean` ha `words` spostati in tempo di sessione (+ startMillis) e ripete startMillis/endMillis
    val c0 = finalProgress.chunks[0]
    assertEquals(1_000L, c0.startMillis)
    assertEquals(11_000L, c0.endMillis)
    assertEquals("ehm primo pezzo", c0.rawText)
    assertEquals("primo pezzo", c0.text)
    assertEquals(listOf(1_100L, 1_450L), c0.words.map { it.startMillis })
    assertEquals(listOf(1_400L, 1_900L), c0.words.map { it.endMillis })

    val c1 = finalProgress.chunks[1]
    assertEquals(11_000L, c1.startMillis)
    assertEquals(21_000L, c1.endMillis)
    assertEquals(listOf(11_200L, 11_750L), c1.words.map { it.startMillis })
    assertEquals(listOf(11_700L, 12_200L), c1.words.map { it.endMillis })

    // Tutti i temporanei cancellati e connessione chiusa solo dopo session_done
    assertTrue("temporanei cancellati", e.tempsDir.listFiles().orEmpty().isEmpty())
    assertFalse("connessione chiusa a fine sessione", s.isConnectionOpen)
    assertEquals("tutti gli handle audio chiusi alla ricevuta", 2, e.attachments.closedHandles.get())
  }

  @Test fun p39_prova03_cancelAMetaFermaTuttoZeroEventiDopoETemporaneiCancellati() = runTest {
    val started0 = CompletableDeferred<Unit>()
    val unblock0 = CompletableDeferred<Unit>()
    val engine = FakeEngine(onTranscribe = { call ->
      if (call.index == 0) {
        started0.complete(Unit)
        unblock0.await()
      }
      AiAssistLocalChunkTranscript("non deve uscire")
    })
    val e = env(engine = engine)
    val opened = e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened
    val s = opened.session

    assertTrue(s.sendChunk(0, 0L, 5_000L, audioOf(voiceWav())).accepted)
    runCurrent()
    started0.await()

    // Annullamento a meta'
    assertTrue(s.cancel())
    unblock0.complete(Unit)
    runCurrent()

    assertTrue(s.progress.value.cancelled)
    assertFalse(s.progress.value.done)
    assertTrue("nessun testo emesso dopo cancel", s.progress.value.chunks.none { it.replacesPhoneText })
    assertTrue("temporanei rimossi", e.tempsDir.listFiles().orEmpty().isEmpty())
    assertFalse(s.isConnectionOpen)

    // Un pezzo mandato dopo cancel non chiama il motore
    val callsBefore = engine.transcribeCalls.size
    val afterAck = s.sendChunk(1, 5_000L, 10_000L, audioOf(voiceWav()))
    assertFalse(afterAck.accepted)
    assertEquals(callsBefore, engine.transcribeCalls.size)
  }

  @Test fun p39_prova04_05_doppioneIdempotenteBucoOutOfOrderEPezzoOltre35sSenzaLeggere() = runTest {
    val e = env()
    val opened = e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened
    val s = opened.session

    // Pezzo 0 valido
    assertTrue(s.sendChunk(0, 0L, 10_000L, audioOf(voiceWav())).accepted)
    runCurrent()
    assertEquals(1, e.engine.transcribeCalls.size)

    // Prova 4: doppione indice 0 -> stessa risposta accepted=true, una sola trascrizione, URI non aperto!
    val openedBeforeDup = e.attachments.opened.size
    assertTrue(s.sendChunk(0, 0L, 10_000L, audioOf(voiceWav())).accepted)
    runCurrent()
    assertEquals(1, e.engine.transcribeCalls.size)
    assertEquals(openedBeforeDup, e.attachments.opened.size)

    // Buco (indice 2 prima dell'1) -> chunk_out_of_order senza aprire URI
    val openedBeforeGap = e.attachments.opened.size
    val gapAck = s.sendChunk(2, 20_000L, 30_000L, audioOf(voiceWav()))
    assertFalse(gapAck.accepted)
    assertEquals(AiAssistError.ChunkOutOfOrder, gapAck.error?.code)
    assertEquals(openedBeforeGap, e.attachments.opened.size)

    // Prova 5: pezzo oltre 35 s -> chunk_too_long senza aprire URI
    val openedBeforeLong = e.attachments.opened.size
    val tooLongDur = s.sendChunk(1, 10_000L, 46_000L, audioOf(voiceWav()))
    assertFalse(tooLongDur.accepted)
    assertEquals(AiAssistError.ChunkTooLong, tooLongDur.error?.code)
    assertEquals(openedBeforeLong, e.attachments.opened.size)

    // Anche per peso WAV > 1.120.044 byte (35 s) -> chunk_too_long senza aprire URI
    val hugeBytes = ByteArray((AiAssistDictateChunks.MaxChunkWavBytes + 100).toInt())
    val tooLongBytes = s.sendChunk(1, 10_000L, 20_000L, audioOf(hugeBytes))
    assertFalse(tooLongBytes.accepted)
    assertEquals(AiAssistError.ChunkTooLong, tooLongBytes.error?.code)
    assertEquals(openedBeforeLong, e.attachments.opened.size)

    s.cancel()
  }

  @Test fun p39_prova06_14_modelNotInstalledEBenchRtfSopra02SenzaCaricareModello() = runTest {
    // Prova 14: assist_scope.dictateChunks dice model_not_installed SENZA caricare il modello
    val engineMissing = FakeEngine(caps = AiAssistDictateChunksCapabilities(ready = false, reason = AiAssistError.ModelNotInstalled))
    val eMissing = env(engine = engineMissing)
    val scopeCaps = eMissing.client.check().dictateChunks!!
    assertFalse(scopeCaps.ready)
    assertEquals(AiAssistError.ModelNotInstalled, scopeCaps.reason)
    assertEquals(AiAssistTranscribe.DefaultInstallUri, scopeCaps.install)
    assertEquals("assist_scope non deve mai caricare il modello", 0, engineMissing.loadCalls.get())

    // Prova 6: dictate_session_open -> model_not_installed con install, 0 load, 0 URI audio
    val ref = eMissing.client.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.ModelNotInstalled, ref.error.code)
    assertEquals(AiAssistTranscribe.DefaultInstallUri, ref.install)
    assertEquals(0, engineMissing.loadCalls.get())
    assertEquals(0, eMissing.attachments.offered.get())

    // V2-14: RTF > 0.2 -> device_unsupported in scope e in open, 0 load!
    val engineSlow = FakeEngine(caps = AiAssistDictateChunksCapabilities(ready = true, rtf = 0.25))
    val eSlow = env(engine = engineSlow)
    val slowScope = eSlow.client.check().dictateChunks!!
    assertFalse(slowScope.ready)
    assertEquals(AiAssistError.DeviceUnsupported, slowScope.reason)
    val slowRef = eSlow.client.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.DeviceUnsupported, slowRef.error.code)
    assertEquals(0, engineSlow.loadCalls.get())

    // Altri rifiuti espliciti prima del load: battery, thermal, language_unsupported
    for (reason in listOf(AiAssistError.Battery, AiAssistError.Thermal)) {
      val eng = FakeEngine(caps = AiAssistDictateChunksCapabilities(ready = false, reason = reason))
      val r = env(engine = eng).client.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
      assertEquals(reason, r.error.code)
      assertEquals(0, eng.loadCalls.get())
    }
    val engLang = FakeEngine()
    val rLang = env(engine = engLang).client.openDictationSession(AiAssistDictateChunksOpenRequest(language = "sv")) as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.LanguageUnsupported, rLang.error.code)
    assertEquals(0, engLang.loadCalls.get())
  }

  @Test fun p39_prova07_11_chunkerTagliNellePauseLimiti8a30sEFallbackESilenzioInTesta() {
    // 1. Prova 7: targetMillis = 12 s, pause note a 10 s e 22 s -> tagli nelle pause, pezzi fra 8 e 30 s
    val chunker = AiAssistChunker(targetMillis = 12_000L)
    val cuts = ArrayList<AiAssistChunkCut>()
    fun feed(ms: Int, rms: Double) {
      repeat(ms / 20) { chunker.pushBlock(rms)?.let { cuts += it } }
    }
    feed(10_000, 3_000.0) // 0..10 s parlato (pausa prima di 8.4 s assente)
    feed(400, 50.0)       // pausa di 400 ms a 10 s -> taglio dentro la pausa!
    feed(12_000, 3_000.0) // parlato per 12 s
    feed(500, 40.0)       // pausa -> taglio!
    feed(600, 3_000.0)    // ultimo pezzo corto (600 ms < 1 s): ammesso solo sull'ultimo!
    chunker.finish()?.let { cuts += it }

    assertEquals(3, cuts.size)
    assertFalse(cuts[0].last)
    assertTrue("pezzo 0 fra 8 e 30 s: ${cuts[0].durationMillis}", cuts[0].durationMillis in 8_000L..30_000L)
    assertFalse(cuts[1].last)
    assertTrue("pezzo 1 fra 8 e 30 s: ${cuts[1].durationMillis}", cuts[1].durationMillis in 8_000L..30_000L)
    assertTrue("ultimo pezzo marcato last=true", cuts[2].last)
    assertTrue("ultimo pezzo puo' essere < 1 s: ${cuts[2].durationMillis}", cuts[2].durationMillis in 400L..1_000L)

    // 2. Parlato continuo senza pause per 35 s -> fallback nei 100 ms piu' silenziosi degli ultimi 2 s (<= 30 s)
    val cCont = AiAssistChunker(targetMillis = 12_000L)
    val contCuts = ArrayList<AiAssistChunkCut>()
    // 28 s di voce forte, poi 100 ms piu' bassi (ma sopra soglia: 600) a 28.8 s, poi ancora voce forte fino a 35 s
    for (block in 0 until (35_000 / 20)) {
      val t = block * 20
      val rms = if (t in 28_800 until 28_900) 600.0 else 4_000.0
      cCont.pushBlock(rms)?.let { contCuts += it }
    }
    assertEquals(1, contCuts.size)
    assertTrue("mai oltre 30 s: ${contCuts[0].durationMillis}", contCuts[0].durationMillis <= 30_000L)
    assertTrue("taglio nella finestra silenziosa 28.8..28.9 s: ${contCuts[0].endMillis}", contCuts[0].endMillis in 28_800L..28_920L)

    // 3. Prova 11: silenzio lungo (5 s) all'inizio E dopo una pausa lunga -> <= 200 ms di silenzio in testa!
    val cLead = AiAssistChunker(targetMillis = 12_000L)
    val leadCuts = ArrayList<AiAssistChunkCut>()
    repeat(5_000 / 20) { cLead.pushBlock(20.0)?.let { leadCuts += it } } // 5 s silenzio iniziale
    repeat(9_000 / 20) { cLead.pushBlock(3_000.0)?.let { leadCuts += it } } // voce da 5_000 a 14_000
    repeat(5_000 / 20) { cLead.pushBlock(20.0)?.let { leadCuts += it } } // 5 s pausa lunga (taglia a ~14_260)
    repeat(2_000 / 20) { cLead.pushBlock(3_000.0)?.let { leadCuts += it } } // voce riparte a 19_000
    cLead.finish()?.let { leadCuts += it }

    assertEquals(2, leadCuts.size)
    assertEquals("silenzio in testa al pezzo 0 <= 200 ms", 4_800L, leadCuts[0].startMillis)
    assertEquals("silenzio in testa al pezzo 1 dopo pausa lunga <= 200 ms", 18_800L, leadCuts[1].startMillis)
  }

  @Test fun p39_prova08_vocabolarioVuotoZeroChiamateAriaVocabolarioPienoFixedSoloSeCambiaEStili() = runTest {
    val correctorCalls = AtomicInteger(0)
    val corrector = AiAssistCorrector { _, _, _ ->
      correctorCalls.incrementAndGet()
      // Propone una sostituzione verso il vocabolario ("Pampaloni") e una FUORI vocabolario ("ciao" -> "salve")
      AiAssistCorrectOutput(
        """{"replacements":[{"segment":"c0","from":"Pampalini","to":"Pampaloni"},{"segment":"c0","from":"ciao","to":"salve"}]}""",
        AiAssistCorrectionReceipt("Gemini", "free", true),
      )
    }
    val engine = FakeEngine(onTranscribe = {
      AiAssistLocalChunkTranscript(
        text = "ciao Pampalini",
        words = listOf(AiAssistTimedWord("ciao", 0, 300), AiAssistTimedWord("Pampalini", 350, 900)),
      )
    })

    // 1. Vocabolario vuoto -> 0 chiamate al correttore Aria!
    val eEmpty = env(engine = engine, corrector = corrector)
    val sEmpty = (eEmpty.client.openDictationSession(AiAssistDictateChunksOpenRequest(vocabulary = emptyList())) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sEmpty.sendChunk(0, 0L, 3_000L, audioOf(voiceWav()), last = true).accepted)
    advanceUntilIdle()
    val pEmpty = sEmpty.progress.first { it.done }
    assertEquals("zero chiamate ad Aria con vocabolario vuoto", 0, correctorCalls.get())
    assertFalse(pEmpty.chunks.single().fixed)
    assertEquals("ciao Pampalini", pEmpty.chunks.single().text)

    // 2. Vocabolario non vuoto -> `fixed` applica SOLO la parola del vocabolario (scarta "ciao"->"salve") e conserva i tempi!
    val eVoc = env(engine = engine, corrector = corrector)
    val sVoc = (eVoc.client.openDictationSession(AiAssistDictateChunksOpenRequest(vocabulary = listOf("Pampaloni"))) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sVoc.sendChunk(0, 5_000L, 8_000L, audioOf(voiceWav()), last = true).accepted)
    advanceUntilIdle()
    val pVoc = sVoc.progress.first { it.done }
    assertEquals(1, correctorCalls.get())
    val ch = pVoc.chunks.single()
    assertTrue(ch.fixed)
    assertEquals("ciao Pampaloni", ch.text)
    assertEquals(listOf("ciao", "Pampaloni"), ch.words.map { it.text })
    assertEquals(listOf(5_000L, 5_350L), ch.words.map { it.startMillis })

    // 3. Stile diverso da clean (Email) -> alla chiusura emette `styled` con AiAssistDictation.prompt e history = none
    var seenCall: AiAssistCall? = null
    val styleExec = ScriptedExecutor { call, sink ->
      seenCall = call
      sink.text("Gentile Pampaloni, buongiorno.")
    }
    val eStyle = env(engine = engine, corrector = corrector, executor = styleExec)
    val sStyle = (eStyle.client.openDictationSession(
      AiAssistDictateChunksOpenRequest(style = AiAssistDictation.StyleEmail, vocabulary = listOf("Pampaloni")),
    ) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sStyle.sendChunk(0, 0L, 3_000L, audioOf(voiceWav()), last = true).accepted)
    advanceUntilIdle()
    val pStyle = sStyle.progress.first { it.done }
    assertEquals("Gentile Pampaloni, buongiorno.", pStyle.styledText)
    assertEquals(AiAssistRequest.HistoryNone, seenCall?.history)
    assertEquals(AiAssistTask.KindDictate, seenCall?.task?.kind)
    assertEquals(AiAssistDictation.StyleEmail, seenCall?.task?.style)
  }

  @Test fun p39_prova09_sessionePausaLavoroNotesDeviceERiprendeAllaChiusura() = runTest {
    val dir = Files.createTempDirectory("r38-p39-preempt").toFile()
    val registry = AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, uidOf = { 1001 })
    val jobs = InMemoryAiAssistTranscribeJobs()
    val cloud = object : AiAssistLongTranscriber {
      override fun capabilities(packageName: String) = AiAssistTranscribeCapabilities(emptyList(), "EUR", true, false, "no_key")
      override fun budget(packageName: String, key: String?, kind: String) = AiAssistBudgetStatus(0, null, "EUR")
      override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit) = error("no cloud")
    }
    val devTranscriber = object : AiAssistDeviceTranscriber {
      override fun capabilities(packageName: String) = AiAssistTranscribeDeviceCapabilities(ready = true)
      override suspend fun transcribe(attempt: AiAssistTranscribeAttempt) =
        AiAssistPiece("nota${attempt.index}", listOf(AiAssistTimedSegment(0, 500, "nota${attempt.index}", listOf(AiAssistTimedWord("nota${attempt.index}", 0, 500)))), "it", 0L, "requested", "word")
    }
    val temps = object : AiAssistTranscribeTemps {
      override fun availableBytes() = 2_000_000_000L
      override suspend fun prepare(job: AiAssistTranscribeJob) = AiAssistPreparedAudio(
        "b".repeat(64), job.audio!!.bytes, "audio/mp4", 120_000L,
        listOf(AiAssistTranscribePart(0, 60_000, 1000, "p0", "b".repeat(64)), AiAssistTranscribePart(60_000, 120_000, 1000, "p1", "b".repeat(64))),
        true,
      )
      override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) {}
    }
    val events = object : AiAssistTranscribeEvents {
      override fun enqueue(packageName: String, jobId: String, atMillis: Long) {}
      override fun bell(packageName: String, jobId: String, state: String) {}
      override fun notifyChoice(packageName: String, jobId: String) {}
      override fun screenMillis() = 0L
    }
    val txHost = AiAssistTranscriptionHost(jobs, cloud, temps, events, device = devTranscriber)
    val e = env(extraParts = listOf(txHost), registry = registry)
    val notesClient = p7Client(e.host, NotesCaller)

    val jobId = AiAssistDictation.newOpId()
    val audio = AiAssistTranscribeAudio("content://$NotesP7.ai.attach/j/${AiAssistDictation.newOpId()}", 10_000L, "b".repeat(64))
    notesClient.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 120_000L, language = "it", where = "device"), audio)
    assertTrue(txHost.step()) // prepare
    assertTrue(txHost.step()) // pezzo 0

    // Tastiera apre sessione di dettatura -> il lavoro Notes va subito in paused / device_busy!
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    val during = notesClient.transcriptionStatus(jobId)
    assertEquals("paused", during.state)
    assertEquals(AiAssistError.DeviceBusy, during.reason)
    assertFalse("seconda sessione contemporanea rifiutata con device_busy", e.client.openDictationSession() is AiAssistDictateChunksOpenResult.Opened)

    // Tastiera chiude la sessione -> il lavoro Notes si risveglia e completa il pezzo 1!
    assertTrue(s.close())
    advanceUntilIdle()
    s.progress.first { it.done }
    assertEquals("queued", notesClient.transcriptionStatus(jobId).state)
    assertTrue(txHost.step()) // pezzo 1
    assertEquals("done", notesClient.transcriptionStatus(jobId).state)
  }

  @Test fun p39_prova13_rumoreAmbienteZeroChiamateNanoEFillerOnlyEmptyTrue() = runTest {
    val engine = FakeEngine(onTranscribe = { call ->
      // Per il pezzo 2 (voce vera ma solo riempitivo "ehm...") il nano restituisce "Ehm..."
      AiAssistLocalChunkTranscript("Ehm, uhm...", listOf(AiAssistTimedWord("Ehm", 0, 200)))
    })
    val e = env(engine = engine)
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session

    // Pezzo 0: silenzio digitale -> 0 chiamate al nano, empty = true
    assertTrue(s.sendChunk(0, 0L, 1_500L, audioOf(silentWav())).accepted)
    // Pezzo 1: rumore d'ambiente (sopra SilencePeak=32 ma sotto soglia vocale) -> 0 chiamate al nano, empty = true
    assertTrue(s.sendChunk(1, 1_500L, 3_500L, audioOf(ambientNoiseWav())).accepted)
    // Pezzo 2: voce reale ma nano produce solo riempitivo "Ehm, uhm..." in clean -> empty = true
    assertTrue(s.sendChunk(2, 3_500L, 5_500L, audioOf(voiceWav()), last = true).accepted)
    advanceUntilIdle()

    val done = s.progress.first { it.done }
    assertEquals("solo il pezzo 2 con voce vera deve chiamare il nano", listOf(2), engine.transcribeCalls.toList())
    assertTrue(done.chunks[0].empty && !done.chunks[0].replacesPhoneText)
    assertTrue(done.chunks[1].empty && !done.chunks[1].replacesPhoneText)
    assertTrue(done.chunks[2].empty && !done.chunks[2].replacesPhoneText)
  }

  @Test fun p39_prova15_sessioneApertaNonBloccaDueDomandeChiediAdAria() = runTest {
    val gate = CompletableDeferred<Unit>()
    val exec = ScriptedExecutor { _, sink ->
      gate.await()
      sink.text("risposta")
    }
    val e = env(executor = exec)
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    assertEquals("askLoad della sessione deve essere 0", 0, e.chunkHost.askLoad(keyboardPkg))

    // Con la sessione di dettatura aperta, la tastiera puo' aprire 2 domande contemporanee a Chiedi ad Aria!
    val req1 = AiAssistProtocol.askRequest(AiAssistRequest(AiAssistTask.answer("domanda 1"), history = AiAssistRequest.HistoryNone))
    val req2 = AiAssistProtocol.askRequest(AiAssistRequest(AiAssistTask.answer("domanda 2"), history = AiAssistRequest.HistoryNone))
    val r1 = e.host.ask(keyboardCaller, req1, null).response
    val r2 = e.host.ask(keyboardCaller, req2, null).response
    assertNull("prima domanda ammessa: $r1", AiAssistProtocol.errorOf(r1))
    assertNull("seconda domanda ammessa: $r2", AiAssistProtocol.errorOf(r2))

    gate.complete(Unit)
    s.cancel()
    advanceUntilIdle()
  }

  @Test fun p39_codaBehindBusyTimeoutPezzoIdleTimeoutEMorteTastieraStatus() = runTest {
    // 1. Behind da 4 in su, Busy oltre 6
    val blockAll = CompletableDeferred<Unit>()
    val engQueue = FakeEngine(onTranscribe = { blockAll.await(); AiAssistLocalChunkTranscript("ok${it.index}") })
    val eQ = env(engine = engQueue)
    val sQ = (eQ.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    for (i in 0 until 6) {
      assertTrue("pezzo $i accettato", sQ.sendChunk(i, i * 2_000L, (i + 1) * 2_000L, audioOf(voiceWav())).accepted)
    }
    // Il 7° pezzo in attesa (oltre 6) -> busy!
    val seventh = sQ.sendChunk(6, 12_000L, 14_000L, audioOf(voiceWav()))
    assertFalse(seventh.accepted)
    assertEquals(AiAssistError.Busy, seventh.error?.code)
    runCurrent()
    assertTrue("evento behind emesso per waiting >= 4", (sQ.progress.value.waitingBehind ?: 0) >= 4)
    blockAll.complete(Unit)
    sQ.close()
    runCurrent()
    assertTrue(sQ.progress.first { it.done }.done)

    // 2. Timeout singolo pezzo (20 s -> chunk failed/timeout)
    val engTimeout = FakeEngine(onTranscribe = { delay(30_000L); AiAssistLocalChunkTranscript("tardi") })
    val eTo = env(engine = engTimeout, limits = AiAssistDictateChunksLimits(chunkComputeTimeoutMillis = 200L))
    val sTo = (eTo.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sTo.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    advanceTimeBy(500L)
    runCurrent()
    val pTo = sTo.progress.first { it.done }
    assertEquals(listOf(0), pTo.failedIndices)
    assertEquals(AiAssistError.Timeout, pTo.chunks.single().failedCode)

    // 3. Morte della tastiera (callerGone) + riaggancio con dictate_session_status entro keepMillis, poi scaduta
    val eDeath = env(limits = AiAssistDictateChunksLimits(keepMillis = 60_000L))
    val sDeath = (eDeath.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    val sid = sDeath.sessionId
    val rid = sDeath.requestId
    assertTrue(sDeath.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    // La tastiera muore mentre il pezzo e' in corso!
    eDeath.host.callerGone(rid, keyboardPkg)
    runCurrent()
    // Un nuovo client della tastiera rinata legge lo stato con dictate_session_status
    val recovered = eDeath.client.dictationSessionStatus(sid)
    assertTrue(recovered.known)
    assertTrue(recovered.done)
    assertEquals("parola0", recovered.chunks.single().text)
    // Dopo keepMillis (60 s) la sessione sparisce -> known = false
    eDeath.setClock(eDeath.clockValue() + 61_000L)
    val expired = eDeath.client.dictationSessionStatus(sid)
    assertFalse(expired.known)

    // 4. Idle timeout (60 s senza pezzi ne' close): PampAI chiude la sessione
    val eIdle = env(limits = AiAssistDictateChunksLimits(idleTimeoutMillis = 500L))
    val sIdle = (eIdle.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    eIdle.setClock(eIdle.clockValue() + 600L)
    advanceTimeBy(600L)
    runCurrent()
    assertTrue("sessione ferma chiusa automaticamente dopo idleTimeout", sIdle.progress.value.done)
  }

  @Test fun p39_consensoAutorizzazioneRedazioneToStringECompatRiflessione() = runTest {
    // 1. Senza consenso app -> consent_required (needs = [app], nessun foglio nuovo!)
    val eNoConsent = env(allowConsent = false)
    val refConsent = eNoConsent.client.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.ConsentRequired, refConsent.error.code)
    assertEquals(setOf(AiAssistError.NeedsApp), refConsent.error.needs)
    assertEquals(0, eNoConsent.engine.loadCalls.get())

    // 2. App senza ScopeDictate (es. Pampa Notes) -> not_authorized e nessun blocco dictateChunks
    val e = env()
    val notesClient = p7Client(e.host, NotesCaller)
    assertNull(notesClient.check().dictateChunks)
    val notesRef = notesClient.openDictationSession() as AiAssistDictateChunksOpenResult.Refused
    assertEquals(AiAssistError.NotAuthorized, notesRef.error.code)

    // 3. Zero leak di contenuti nei toString()
    val openReq = AiAssistDictateChunksOpenRequest(
      vocabulary = listOf("parola-segreta"),
      context = AiAssistDictationContext.ofThisDictation("contesto-segreto", true),
      instruction = "istruzione-segreta",
      style = AiAssistDictation.StyleCustom,
    )
    assertFalse(openReq.toString().contains("segret"))
    val chunkRes = AiAssistDictateChunksChunkResult(0, 0, 1000, text = "trascrizione-segreta", rawText = "grezzo-segreto")
    assertFalse(chunkRes.toString().contains("segret"))
    val prog = AiAssistDictateChunksProgress("sid", chunks = listOf(chunkRes), styledText = "stile-segreto")
    assertFalse(prog.toString().contains("segret"))
    val localTr = AiAssistLocalChunkTranscript("testo-segreto")
    assertFalse(localTr.toString().contains("segret"))

    // 4. Invarianti ABI dei tipi esistenti (R37/R38): numero campi invariato!
    fun fields(c: Class<*>) = c.declaredFields.count { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
    assertEquals("AiAssistLimits resta a 19 campi", 19, fields(AiAssistLimits::class.java))
    assertEquals("AiAssistStatus resta a 15 campi", 15, fields(AiAssistStatus::class.java))
    assertEquals("AiAssistError resta a 6 campi", 6, fields(AiAssistError::class.java))
  }

  // ── Prove di regressione per i 5 rilievi della revisione indipendente su a44d8b70 ───────────────────────

  @Test fun p39_rev01_loadBloccatoOTimeoutNonBloccaDeviceBusyENonLasciaWav() = runTest {
    // Caso A: engine.load() lancia TimeoutCancellationException (estende CancellationException!)
    val engInternalTimeout = FakeEngine(onLoad = {
      withTimeout(50L) { delay(500L) }
    })
    val eA = env(
      engine = engInternalTimeout,
      limits = AiAssistDictateChunksLimits(chunkComputeTimeoutMillis = 500L, idleTimeoutMillis = 500L),
    )
    val sA = (eA.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sA.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    advanceTimeBy(1_000L)
    runCurrent()

    assertTrue("la sessione deve terminare anche se load() lancia TimeoutCancellationException", sA.progress.value.done)
    assertEquals(listOf(0), sA.progress.value.failedIndices)
    assertEquals(AiAssistError.Timeout, sA.progress.value.chunks.single().failedCode)
    assertTrue("0 WAV residui dopo timeout di load()", eA.tempsDir.listFiles().orEmpty().isEmpty())
    val secondOpenA = eA.client.openDictationSession()
    assertTrue("seconda open deve riuscire senza device_busy: $secondOpenA", secondOpenA is AiAssistDictateChunksOpenResult.Opened)
    (secondOpenA as AiAssistDictateChunksOpenResult.Opened).session.cancel()
    runCurrent()

    // Caso B: engine.load() resta bloccato indefinitamente -> timeout esplicito libera slot e WAV!
    val neverCompletes = CompletableDeferred<Unit>()
    val engHung = FakeEngine(onLoad = { neverCompletes.await() })
    val eB = env(
      engine = engHung,
      limits = AiAssistDictateChunksLimits(chunkComputeTimeoutMillis = 200L, idleTimeoutMillis = 500L),
    )
    val sB = (eB.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sB.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    advanceTimeBy(600L)
    runCurrent()

    assertTrue("la sessione deve terminare con timeout se load() resta bloccato", sB.progress.value.done)
    assertEquals(listOf(0), sB.progress.value.failedIndices)
    assertEquals(AiAssistError.Timeout, sB.progress.value.chunks.single().failedCode)
    assertTrue("0 WAV residui dopo load() bloccato", eB.tempsDir.listFiles().orEmpty().isEmpty())
    val secondOpenB = eB.client.openDictationSession()
    assertTrue("seconda open deve riuscire senza device_busy: $secondOpenB", secondOpenB is AiAssistDictateChunksOpenResult.Opened)
    (secondOpenB as AiAssistDictateChunksOpenResult.Opened).session.cancel()
    runCurrent()
  }

  @Test fun p39_rev02_dictationSessionStatusConAfterMaggioreDiZeroRestituisceEventiEDone() = runTest {
    val e = env()
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(s.sendChunk(0, 0L, 2_000L, audioOf(voiceWav())).accepted)
    runCurrent()

    // Sessione ancora attiva: after = 1 (dopo chunk received) deve comunque consegnare il chunk clean (seq = 2)
    val activeAfter1 = e.client.dictationSessionStatus(s.sessionId, after = 1L)
    assertTrue(activeAfter1.known)
    assertFalse(activeAfter1.done)
    assertEquals("after=1 su sessione attiva deve restituire il chunk 0", 1, activeAfter1.chunks.size)
    assertEquals("parola0", activeAfter1.chunks.single().text)

    // Chiudiamo la sessione -> session_done (seq = 3)
    assertTrue(s.close())
    runCurrent()
    assertTrue(s.progress.first { it.done }.done)

    // Sessione terminata: after = 1 deve restituire clean + session_done (done = true)
    val doneAfter1 = e.client.dictationSessionStatus(s.sessionId, after = 1L)
    assertTrue(doneAfter1.known)
    assertTrue("after=1 su sessione terminata deve avere done=true", doneAfter1.done)
    assertEquals(1, doneAfter1.chunks.size)
    assertEquals("parola0", doneAfter1.chunks.single().text)

    // Sessione terminata con after oltre l'ultimo seq: comunque known=true e done=true
    val doneAfterAll = e.client.dictationSessionStatus(s.sessionId, after = 99L)
    assertTrue(doneAfterAll.known)
    assertTrue("after oltre l'ultimo seq su sessione terminata deve riportare done=true", doneAfterAll.done)
    assertFalse(doneAfterAll.cancelled)
  }

  @Test fun p39_rev03_wireRifiutaInt32OverflowSuIndexEProtocol() = runTest {
    val e = env()
    // 1. protocol = 2^32 + 5 (troncato a Int32 diventerebbe 5!) in dictate_session_open -> rifiutato
    val openOverflow = buildJsonObject {
      put("protocol", 4_294_967_301L)
      put("sessionId", "sid-overflow-open")
      put("history", AiAssistRequest.HistoryNone)
      put("lang", "it")
      put(AiAssistDictateChunks.Block, buildJsonObject {
        put("language", "it")
        put("style", AiAssistDictation.StyleClean)
      })
    }
    val openResp = AiAssistHostProvider.dispatchExtension(AiAssistDictateChunks.MethodOpen, e.host, keyboardCaller, openOverflow, null).response
    assertNotNull("protocol = 2^32 + 5 in open deve essere rifiutato", AiAssistProtocol.errorOf(openResp))

    // Apriamo una sessione valida
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    val openedBefore = e.attachments.opened.size

    // 2. index = 2^32 (4_294_967_296L -> troncato a Int32 diventerebbe 0!) -> rifiutato senza aprire URI
    val chunkIndexOverflow = buildJsonObject {
      put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
      put("sessionId", s.sessionId)
      put("index", 4_294_967_296L)
      put("startMillis", 0L)
      put("endMillis", 2_000L)
      put("last", false)
      put("audio", buildJsonObject {
        put("uri", "content://$keyboardPkg.ai.attach/j/overflow")
        put("mime", AiAssistDictation.Wav)
        put("size", 1024L)
      })
    }
    val idxResp = AiAssistHostProvider.dispatchExtension(AiAssistDictateChunks.MethodChunk, e.host, keyboardCaller, chunkIndexOverflow, null).response
    assertNotNull("index = 2^32 deve essere rifiutato", AiAssistProtocol.errorOf(idxResp))
    assertEquals("nessun URI aperto su index overflow", openedBefore, e.attachments.opened.size)

    // 3. protocol = 2^32 + 1 (4_294_967_297L) e 2^32 + 5 (4_294_967_301L) in dictate_session_chunk -> rifiutati
    for (badProto in listOf(4_294_967_297L, 4_294_967_301L)) {
      val chunkProtoOverflow = buildJsonObject {
        put("protocol", badProto)
        put("sessionId", s.sessionId)
        put("index", 0)
        put("startMillis", 0L)
        put("endMillis", 2_000L)
        put("last", false)
        put("audio", buildJsonObject {
          put("uri", "content://$keyboardPkg.ai.attach/j/overflow-proto")
          put("mime", AiAssistDictation.Wav)
          put("size", 1024L)
        })
      }
      val protoResp = AiAssistHostProvider.dispatchExtension(AiAssistDictateChunks.MethodChunk, e.host, keyboardCaller, chunkProtoOverflow, null).response
      assertNotNull("protocol = $badProto in chunk deve essere rifiutato", AiAssistProtocol.errorOf(protoResp))
    }
    assertEquals(openedBefore, e.attachments.opened.size)

    s.cancel()
    runCurrent()
  }

  @Test fun p39_rev04_cancelDopoSessionDoneNonMutaCancelledNeFinishedAt() = runTest {
    val e = env(limits = AiAssistDictateChunksLimits(keepMillis = 60_000L))
    val s = (e.client.openDictationSession() as AiAssistDictateChunksOpenResult.Opened).session
    val sid = s.sessionId
    assertTrue(s.close())
    runCurrent()
    assertTrue(s.progress.first { it.done }.done)

    // 40 s dopo la fine: ancora nota, finished=true, cancelled=false
    e.setClock(e.clockValue() + 40_000L)
    val beforeCancel = AiAssistHostProvider.dispatchExtension(
      AiAssistDictateChunks.MethodStatus, e.host, keyboardCaller, AiAssistDictateChunksWire.statusRequest(sid, 0L), null,
    ).response
    assertEquals(true, beforeCancel.flag("finished"))
    assertEquals(false, beforeCancel.flag("cancelled"))

    // Arriva dictate_session_cancel tardiva su sessione gia' finita
    val cancelResp = AiAssistHostProvider.dispatchExtension(
      AiAssistDictateChunks.MethodCancel, e.host, keyboardCaller, AiAssistDictateChunksWire.cancelRequest(sid), null,
    ).response
    assertEquals(false, cancelResp.flag("cancelled"))

    // Lo stato DEVE preservare cancelled = false!
    val afterCancel = AiAssistHostProvider.dispatchExtension(
      AiAssistDictateChunks.MethodStatus, e.host, keyboardCaller, AiAssistDictateChunksWire.statusRequest(sid, 0L), null,
    ).response
    assertEquals(true, afterCancel.flag("known"))
    assertEquals(true, afterCancel.flag("finished"))
    assertEquals("cancel dopo done non deve mutare cancelled in true", false, afterCancel.flag("cancelled"))

    // Altri 25 s (totale 65 s dal vero finishedAt, ma solo 25 s dal cancel tardivo): DEVE essere gia' scaduta!
    e.setClock(e.clockValue() + 25_000L)
    val expired = AiAssistHostProvider.dispatchExtension(
      AiAssistDictateChunks.MethodStatus, e.host, keyboardCaller, AiAssistDictateChunksWire.statusRequest(sid, 0L), null,
    ).response
    assertEquals("cancel dopo done non deve spostare finishedAt", false, expired.flag("known"))
  }

  @Test fun p39_rev05_receiveChunkAudioChiudeIncomingSuTimeoutECancelSenzaLeakTemp() = runBlocking {
    // Usa Dispatchers.IO reale su un InputStream che blocca in read() finche' incoming.close() non viene chiamato!
    fun blockingReader(readEntered: CountDownLatch, incomingClosed: CountDownLatch, unblockFallback: CountDownLatch) =
      object : AiAssistFileReader {
        override fun providerOwner(authority: String): String? = if (authority == "$keyboardPkg.ai.attach") keyboardPkg else null
        override fun open(uri: String): AiAssistIncoming {
          val closed = AtomicBoolean(false)
          val release = CountDownLatch(1)
          return object : AiAssistIncoming {
            override val stream: InputStream = object : InputStream() {
              override fun read(): Int = read(ByteArray(1), 0, 1)
              override fun read(b: ByteArray, off: Int, len: Int): Int {
                readEntered.countDown()
                // Simula un pipe bloccato: si sblocca solo su close() (o fallback di sicurezza del test).
                while (!closed.get() && unblockFallback.count > 0) {
                  if (release.await(20, TimeUnit.MILLISECONDS)) break
                }
                throw java.io.IOException("pipe closed")
              }
            }
            override fun checkError() {}
            override fun close() {
              if (closed.compareAndSet(false, true)) {
                incomingClosed.countDown()
                release.countDown()
              }
            }
          }
        }
      }

    // Caso A: timeout trasferimento (120 ms) su pipe bloccato -> incoming.close() sblocca read() e 0 file temp
    run {
      val readEntered = CountDownLatch(1)
      val incomingClosed = CountDownLatch(1)
      val fallback = CountDownLatch(1)
      val tempsDir = Files.createTempDirectory("r38-p39-rev05-timeout").toFile()
      val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
      try {
        val chunkHost = AiAssistDictateChunksHost(
          engine = FakeEngine(),
          reader = blockingReader(readEntered, incomingClosed, fallback),
          temps = DirectoryAiAssistAudioTemps(tempsDir),
          limits = AiAssistDictateChunksLimits(chunkTransferMillis = 120L, idleTimeoutMillis = 10_000L),
          scope = bgScope,
          io = Dispatchers.IO,
        )
        val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(keyboardPkg, AiAssistConsentState.Allowed) }
        val host = AiAssistHost(
          executor = ScriptedExecutor { _, _ -> },
          consents = consents,
          ready = { ReadyState(true) },
          scope = bgScope,
          io = Dispatchers.IO,
          texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
          parts = listOf(chunkHost),
        )
        val openResp = AiAssistHostProvider.dispatchExtension(
          AiAssistDictateChunks.MethodOpen, host, keyboardCaller, AiAssistDictateChunksWire.openRequest(AiAssistDictateChunksOpenRequest()), null,
        ).response
        val sid = openResp.string("sessionId")!!
        val chunkReq = AiAssistDictateChunksWire.chunkRequest(sid, 0, 0L, 2_000L, true, "content://$keyboardPkg.ai.attach/j/stuck1", AiAssistDictation.Wav, 64_044L)
        val chunkResp = AiAssistHostProvider.dispatchExtension(AiAssistDictateChunks.MethodChunk, host, keyboardCaller, chunkReq, null).response
        assertEquals(true, chunkResp.flag("accepted"))
        assertTrue("read() deve avviarsi", readEntered.await(2, TimeUnit.SECONDS))
        assertTrue("incoming.close() deve essere chiamato al timeout per sbloccare read()", incomingClosed.await(1, TimeUnit.SECONDS))

        // Attende completamento sessione e controlla 0 file temporanei residui
        var done = false
        for (i in 0 until 50) {
          val st = AiAssistHostProvider.dispatchExtension(
            AiAssistDictateChunks.MethodStatus, host, keyboardCaller, AiAssistDictateChunksWire.statusRequest(sid, 0L), null,
          ).response
          if (st.flag("finished") == true) { done = true; break }
          delay(25L)
        }
        assertTrue("la sessione deve terminare dopo il timeout di lettura", done)
        assertTrue("0 file temporanei residui dopo timeout lettura", tempsDir.listFiles().orEmpty().isEmpty())
      } finally {
        fallback.countDown()
        bgScope.cancel()
        tempsDir.deleteRecursively()
      }
    }

    // Caso B: dictate_session_cancel durante lettura bloccata -> incoming.close() immediato e 0 file temp
    run {
      val readEntered = CountDownLatch(1)
      val incomingClosed = CountDownLatch(1)
      val fallback = CountDownLatch(1)
      val tempsDir = Files.createTempDirectory("r38-p39-rev05-cancel").toFile()
      val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
      try {
        val chunkHost = AiAssistDictateChunksHost(
          engine = FakeEngine(),
          reader = blockingReader(readEntered, incomingClosed, fallback),
          temps = DirectoryAiAssistAudioTemps(tempsDir),
          limits = AiAssistDictateChunksLimits(chunkTransferMillis = 10_000L, idleTimeoutMillis = 10_000L),
          scope = bgScope,
          io = Dispatchers.IO,
        )
        val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(keyboardPkg, AiAssistConsentState.Allowed) }
        val host = AiAssistHost(
          executor = ScriptedExecutor { _, _ -> },
          consents = consents,
          ready = { ReadyState(true) },
          scope = bgScope,
          io = Dispatchers.IO,
          texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
          parts = listOf(chunkHost),
        )
        val openResp = AiAssistHostProvider.dispatchExtension(
          AiAssistDictateChunks.MethodOpen, host, keyboardCaller, AiAssistDictateChunksWire.openRequest(AiAssistDictateChunksOpenRequest()), null,
        ).response
        val sid = openResp.string("sessionId")!!
        val chunkReq = AiAssistDictateChunksWire.chunkRequest(sid, 0, 0L, 2_000L, false, "content://$keyboardPkg.ai.attach/j/stuck2", AiAssistDictation.Wav, 64_044L)
        assertEquals(true, AiAssistHostProvider.dispatchExtension(AiAssistDictateChunks.MethodChunk, host, keyboardCaller, chunkReq, null).response.flag("accepted"))
        assertTrue("read() deve avviarsi", readEntered.await(2, TimeUnit.SECONDS))

        // Cancel immediato durante la lettura bloccata
        val cancelResp = AiAssistHostProvider.dispatchExtension(
          AiAssistDictateChunks.MethodCancel, host, keyboardCaller, AiAssistDictateChunksWire.cancelRequest(sid), null,
        ).response
        assertEquals(true, cancelResp.flag("cancelled"))
        assertTrue("incoming.close() deve essere chiamato subito da cancel()", incomingClosed.await(1, TimeUnit.SECONDS))
        delay(100L)
        assertTrue("0 file temporanei residui dopo cancel durante lettura", tempsDir.listFiles().orEmpty().isEmpty())
      } finally {
        fallback.countDown()
        bgScope.cancel()
        tempsDir.deleteRecursively()
      }
    }
  }

  @Test fun p39_rev06_vocabCorrectorTimeoutFallbackCleanLiberaDeviceBusy() = runTest {
    // Caso A: il correttore vocabolario supera il timeout di 15 s (withTimeout(15_000L) in runVocabularyCorrection).
    // Il pezzo DEVE ricadere sul testo pulito del nano (`completeChunk`), la sessione DEVE chiudersi (`done = true`),
    // 0 WAV residui e la sessione successiva DEVE aprirsi subito (nessun deadlock `device_busy`).
    val slowCorrector = AiAssistCorrector { _, _, _ ->
      delay(30_000L)
      AiAssistCorrectOutput("""{"replacements":[]}""", AiAssistCorrectionReceipt("Gemini", "free", true))
    }
    val eA = env(
      corrector = slowCorrector,
      limits = AiAssistDictateChunksLimits(idleTimeoutMillis = 60_000L),
    )
    val sA = (eA.client.openDictationSession(
      AiAssistDictateChunksOpenRequest(language = "it", vocabulary = listOf("Mazzini")),
    ) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sA.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    advanceTimeBy(16_000L)
    runCurrent()

    assertTrue("la sessione deve chiudersi anche se il correttore vocabolario va in timeout (15 s)", sA.progress.value.done)
    assertTrue("nessun pezzo fallito: il timeout del correttore cade sul testo clean del nano", sA.progress.value.failedIndices.isEmpty())
    assertEquals(1, sA.progress.value.chunks.size)
    assertEquals("parola0", sA.progress.value.chunks.single().text)
    assertFalse(sA.progress.value.chunks.single().fixed)
    assertTrue("0 file WAV residui dopo timeout del correttore vocabolario", eA.tempsDir.listFiles().orEmpty().isEmpty())

    val secondOpenA = eA.client.openDictationSession()
    assertTrue("una seconda open deve riuscire subito senza device_busy: $secondOpenA", secondOpenA is AiAssistDictateChunksOpenResult.Opened)
    (secondOpenA as AiAssistDictateChunksOpenResult.Opened).session.cancel()
    runCurrent()

    // Caso B: il correttore lancia TimeoutCancellationException internamente -> stesso fallback sul testo clean del nano.
    val innerTimeoutCorrector = AiAssistCorrector { _, _, _ ->
      withTimeout(50L) { delay(500L) }
      AiAssistCorrectOutput("""{"replacements":[]}""", AiAssistCorrectionReceipt("Gemini", "free", true))
    }
    val eB = env(corrector = innerTimeoutCorrector)
    val sB = (eB.client.openDictationSession(
      AiAssistDictateChunksOpenRequest(language = "it", vocabulary = listOf("Mazzini")),
    ) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sB.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    advanceTimeBy(200L)
    runCurrent()

    assertTrue("la sessione deve chiudersi anche su TimeoutCancellationException interno al correttore", sB.progress.value.done)
    assertEquals("parola0", sB.progress.value.chunks.single().text)
    assertTrue(eB.tempsDir.listFiles().orEmpty().isEmpty())
    val secondOpenB = eB.client.openDictationSession()
    assertTrue("seconda open riuscita dopo TimeoutCancellationException interno: $secondOpenB", secondOpenB is AiAssistDictateChunksOpenResult.Opened)
    (secondOpenB as AiAssistDictateChunksOpenResult.Opened).session.cancel()
    runCurrent()

    // Caso C: cancel strutturale durante corr.correct() NON viene ingoiato e non emette eventi dopo cancel.
    val entered = CompletableDeferred<Unit>()
    val cancelledByParent = AtomicBoolean(false)
    val blockingCorrector = AiAssistCorrector { _, _, _ ->
      entered.complete(Unit)
      try {
        CompletableDeferred<Unit>().await()
      } catch (e: kotlinx.coroutines.CancellationException) {
        cancelledByParent.set(true)
        throw e
      }
      AiAssistCorrectOutput("""{"replacements":[]}""", AiAssistCorrectionReceipt("Gemini", "free", true))
    }
    val eC = env(corrector = blockingCorrector)
    val sC = (eC.client.openDictationSession(
      AiAssistDictateChunksOpenRequest(language = "it", vocabulary = listOf("Mazzini")),
    ) as AiAssistDictateChunksOpenResult.Opened).session
    assertTrue(sC.sendChunk(0, 0L, 2_000L, audioOf(voiceWav()), last = true).accepted)
    runCurrent()
    entered.await()
    assertTrue(sC.cancel())
    runCurrent()
    assertTrue("CancellationException strutturale propagata a corr.correct()", cancelledByParent.get())
    assertTrue(sC.progress.value.cancelled)
    assertFalse(sC.progress.value.done)
    assertTrue("nessun clean emesso dopo cancel", sC.progress.value.chunks.none { it.replacesPhoneText })
  }
}
