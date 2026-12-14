package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · Gruppo 5 · Pacchetto 13 (`dispositivo-ponte`) · Prove TDD di **P-36b** (`where = "device"` in `assist_transcribe`):
 * - [IA] P-36 § 2, § 3, § 4, § 7, § 13, § 15 (parte `device`):
 *   - `model_not_installed` (con `install`) controllato PRIMA di leggere/aprire l'audio;
 *   - `device_unsupported`, `foreground_not_allowed` (prima di leggere l'audio), `language_unsupported`;
 *   - zero chiamate di rete / cloud anche senza chiave cloud, con `freeOnly = true`, tetto 0, o un altro lavoro in `uncertain_spend`;
 *   - `battery` e `thermal` pause + ripresa automatica;
 *   - dettatura che parte a meta' -> `device_busy` -> ripresa automatica dal pezzo giusto;
 *   - `onTimeout` -> `device_time_limit` + `needsChoice` + `resume`;
 *   - ripresa da secondo piano rifiutata -> `waiting_foreground` + `needsChoice` + `resume` (e rifiuto `foreground_not_allowed`);
 *   - disinstallazione modello a meta' -> `paused / model_not_installed` + reinstallazione + `resume`;
 *   - `words_quota` offre `"device"` SOLO se nano installato e supporta la lingua -> passaggio al nano senza altre chiamate cloud;
 *   - `languageSource`: `requested` con lingua esplicita, `detected_text` col nano e `language = "auto"`;
 *   - crash a meta' di un pezzo device -> recupero pulito senza `uncertain_spend` ne' `waiting_network`;
 *   - `transcribe_estimate(where = "device")`, revoca consenso, `toString()` redatto e retrocompatibilita' cloud.
 */
class R38P36bDeviceTest {

  private class FakeCloud(
    var ready: Boolean = true,
    var services: List<AiAssistTranscribeService> = listOf(
      AiAssistTranscribeService("Groq", "whisper-large-v3-turbo", "word", "free", vocabulary = true, auto = true),
    ),
    var freeOnly: Boolean = true,
    var capMicros: Long? = null,
    var onTranscribe: suspend (AiAssistTranscribeAttempt) -> AiAssistPiece = {
      AiAssistPiece("cloud text", listOf(AiAssistTimedSegment(0, 1000, "cloud text", listOf(AiAssistTimedWord("cloud", 0, 500), AiAssistTimedWord("text", 500, 1000)))), "it")
    },
  ) : AiAssistLongTranscriber {
    val calls = AtomicInteger(0)
    override fun capabilities(packageName: String) = AiAssistTranscribeCapabilities(services, "EUR", freeOnly, ready, if (ready) null else "no_key")
    override fun budget(packageName: String, key: String?, kind: String) = AiAssistBudgetStatus(0L, capMicros, "EUR")
    override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
      calls.incrementAndGet()
      onDispatch()
      return onTranscribe(attempt)
    }
  }

  private class FakeDevice(
    var caps: AiAssistTranscribeDeviceCapabilities = AiAssistTranscribeDeviceCapabilities(ready = true),
    var foregroundAllowed: Boolean = true,
    var blockedReason: String? = null,
    var detectedLanguage: String? = "it",
    var onTranscribe: suspend (AiAssistTranscribeAttempt) -> AiAssistPiece = { a ->
      val label = "pezzo${a.index}"
      AiAssistPiece(
        text = label,
        segments = listOf(AiAssistTimedSegment(0, 500, label, listOf(AiAssistTimedWord(label, 0, 500)))),
        language = null,
        chargedMicros = 0L,
        languageSource = "unknown",
        timing = "word",
      )
    },
  ) : AiAssistDeviceTranscriber {
    val transcribeCalls = ArrayList<AiAssistTranscribeAttempt>()
    val foregroundCalls = AtomicInteger(0)
    override fun capabilities(packageName: String) = caps
    override fun startForeground(packageName: String, jobId: String): Boolean {
      foregroundCalls.incrementAndGet()
      return foregroundAllowed
    }
    override fun blockedBy(job: AiAssistTranscribeJob): String? = blockedReason
    override suspend fun transcribe(attempt: AiAssistTranscribeAttempt): AiAssistPiece {
      transcribeCalls += attempt
      return onTranscribe(attempt)
    }
    override fun detectLanguage(text: String): String? = detectedLanguage
  }

  private class FakeTemps(
    val chunkCount: Int = 2,
    val chunkDurationMs: Long = 60_000L,
  ) : AiAssistTranscribeTemps {
    val prepareCalls = AtomicInteger(0)
    val deleted = ArrayList<AiAssistTranscribePart?>()
    override fun availableBytes(): Long = 2_000_000_000L
    override suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio {
      prepareCalls.incrementAndGet()
      val parts = (0 until chunkCount).map { i ->
        AiAssistTranscribePart(i * chunkDurationMs, (i + 1) * chunkDurationMs, 10_000L, "part-$i", "a".repeat(64))
      }
      return AiAssistPreparedAudio("a".repeat(64), job.audio!!.bytes, job.request!!.mime, chunkCount * chunkDurationMs, parts, true)
    }
    override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) { deleted += part }
  }

  private class FakeEvents : AiAssistTranscribeEvents {
    val bells = ArrayList<Pair<String, String>>()
    val choicesNotified = ArrayList<String>()
    val enqueued = ArrayList<Pair<String, Long>>()
    var screenMs: Long = 0L
    override fun enqueue(packageName: String, jobId: String, atMillis: Long) { enqueued += jobId to atMillis }
    override fun bell(packageName: String, jobId: String, state: String) { bells += jobId to state }
    override fun notifyChoice(packageName: String, jobId: String) { choicesNotified += jobId }
    override fun screenMillis(): Long = screenMs
  }

  private class Env(
    val dir: File,
    val cloud: FakeCloud,
    val device: FakeDevice?,
    val temps: FakeTemps,
    val events: FakeEvents,
    val jobs: InMemoryAiAssistTranscribeJobs,
    val part: AiAssistTranscriptionHost,
    val host: AiAssistHost,
    val client: AiAssistClient,
    val registry: AiAssistResultRegistry,
    val consents: InMemoryAiAssistConsentStore,
    var now: Long,
  )

  private fun TestScope.env(
    cloud: FakeCloud = FakeCloud(),
    device: FakeDevice? = FakeDevice(),
    temps: FakeTemps = FakeTemps(),
    events: FakeEvents = FakeEvents(),
    jobs: InMemoryAiAssistTranscribeJobs = InMemoryAiAssistTranscribeJobs(),
    hostReady: Boolean = true,
  ): Env {
    var now = 1_000_000L
    val dir = Files.createTempDirectory("r38-p36b").toFile()
    val registry = AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, uidOf = { 1001 }, clock = { now })
    val part = AiAssistTranscriptionHost(jobs, cloud, temps, events, device = device, clock = { now })
    val consents = p7Consents()
    val host = AiAssistHost(
      executor = ScriptedExecutor { _, _ -> },
      consents = consents,
      ready = { if (hostReady) ReadyState(true) else ReadyState(false, "no_key") },
      scope = this,
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = registry,
      parts = listOf(part),
    )
    val client = p7Client(host)
    return Env(dir, cloud, device, temps, events, jobs, part, host, client, registry, consents, now)
  }

  private fun sampleAudio(pkg: String = NotesP7, token: String = AiAssistDictation.newOpId()) =
    AiAssistTranscribeAudio("content://$pkg.ai.attach/j/$token", 123_456L, "a".repeat(64))

  // ── 1–4: le 4 prove TDD rosse su f6e47fc3, ora VERDI ────────────────────────────────────────────────────

  @Test fun prova01_codiciErroreEMotiviDeviceInProtocolloETesti() {
    val requiredCodes = listOf(
      "model_not_installed", "device_unsupported", "foreground_not_allowed",
      "device_busy", "device_time_limit", "battery", "thermal",
    )
    for (code in requiredCodes) {
      assertTrue("codice mancante in AiAssistError.Codes: $code", code in AiAssistError.Codes)
      val itMsg = AiAssistTexts.transcription(code, "it")
      val enMsg = AiAssistTexts.transcription(code, "en")
      assertTrue("testo IT generico per $code: $itMsg", itMsg != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "it"))
      assertTrue("testo EN generico per $code: $enMsg", enMsg != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "en"))
    }
    val waitFgIt = AiAssistTexts.transcription("waiting_foreground", "it")
    val waitFgEn = AiAssistTexts.transcription("waiting_foreground", "en")
    assertTrue("waiting_foreground IT mancante: $waitFgIt", waitFgIt != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "it"))
    assertTrue("waiting_foreground EN mancante: $waitFgEn", waitFgEn != AiAssistTexts.message(AiAssistError(AiAssistError.Failed), "en"))
  }

  @Test fun prova02_wireWhereDeviceAccettatoDaTranscribeWire() {
    val token = AiAssistDictation.newOpId()
    val jobId = AiAssistDictation.newOpId()
    val json = buildJsonObject {
      put("protocol", 5)
      put("jobId", jobId)
      put("where", "device")
      put("language", "it")
      put("mode", "clean")
      put("timestamps", "word")
      put("audio", buildJsonObject {
        put("uri", "content://$NotesP7.ai.attach/j/$token")
        put("mime", "audio/mp4")
        put("bytes", 123_456L)
        put("durationMillis", 12_000L)
      })
    }
    val (req, _) = AiAssistTranscribeWire.requestOf(NotesP7, json)
    assertEquals(jobId, req.jobId)
    assertEquals(AiAssistTranscribe.WhereDevice, req.where)
  }

  @Test fun prova03_pausedWaitingForegroundEDeviceTimeLimitRichiedonoSceltaEResume() {
    val wf = AiAssistTranscriptionStatus(AiAssistDictation.newOpId(), "paused", "waiting_foreground", choices = listOf("resume"))
    assertTrue("waiting_foreground deve avere needsChoice = true", wf.needsChoice)
    assertEquals("resume", wf.action)

    val tl = AiAssistTranscriptionStatus(AiAssistDictation.newOpId(), "paused", "device_time_limit", choices = listOf("resume"))
    assertTrue("device_time_limit deve avere needsChoice = true", tl.needsChoice)
    assertEquals("resume", tl.action)
  }

  @Test fun prova04_azioniDeviceEResumeInAiAssistTexts() {
    assertNotEquals(AiAssistTexts.action(AiAssistEntry.ActionOpen, "it"), AiAssistTexts.action("device", "it"))
    assertNotEquals(AiAssistTexts.action(AiAssistEntry.ActionOpen, "en"), AiAssistTexts.action("device", "en"))
    assertNotEquals(AiAssistTexts.action(AiAssistEntry.ActionOpen, "it"), AiAssistTexts.action("resume", "it"))
    assertNotEquals(AiAssistTexts.action(AiAssistEntry.ActionOpen, "en"), AiAssistTexts.action("resume", "en"))
  }

  // ── 5–16: tutte le prove P-36 § 15 (parte device) ───────────────────────────────────────────────────────

  @Test fun prova05_modelNotInstalledConInstallPrimaDiAprireAudio() = runTest {
    val dev = FakeDevice(caps = AiAssistTranscribeDeviceCapabilities(ready = false, reason = AiAssistError.ModelNotInstalled))
    val e = env(device = dev)
    val scope = e.client.check()
    val caps = scope.transcription!!
    assertEquals(setOf("cloud", "device"), caps.where)
    assertNotNull(caps.device)
    assertFalse(caps.device!!.ready)
    assertEquals(AiAssistError.ModelNotInstalled, caps.device!!.reason)
    assertEquals(AiAssistTranscribe.DefaultInstallUri, caps.device!!.install)
    assertEquals(14, caps.device!!.languages.size)

    val jobId = AiAssistDictation.newOpId()
    val st = e.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 120_000L, language = "it", mode = "clean", where = "device"), sampleAudio())
    assertEquals("refused", st.state)
    assertEquals(AiAssistError.ModelNotInstalled, st.error?.code)
    assertEquals(AiAssistTranscribe.DefaultInstallUri, st.install)
    assertEquals(AiAssistEntry.ActionOpen, st.action)
    assertEquals("nessuna apertura audio se manca il modello", 0, e.temps.prepareCalls.get())
    assertEquals("nessuna chiamata cloud", 0, e.cloud.calls.get())
    assertEquals("nessun avvio primo piano se manca il modello", 0, dev.foregroundCalls.get())
  }

  @Test fun prova06_foregroundNotAllowedEDeviceUnsupportedELanguageUnsupportedPrimaDiLeggere() = runTest {
    // 1. foreground_not_allowed prima di leggere l'audio
    val devFg = FakeDevice(foregroundAllowed = false)
    val eFg = env(device = devFg)
    val fgStatus = eFg.client.transcribe(
      AiAssistTranscribeRequest(AiAssistDictation.newOpId(), "audio/mp4", 60_000L, language = "it", where = "device"),
      sampleAudio(),
    )
    assertEquals("refused", fgStatus.state)
    assertEquals(AiAssistError.ForegroundNotAllowed, fgStatus.error?.code)
    assertEquals(AiAssistEntry.ActionOpen, fgStatus.action)
    assertEquals(0, eFg.temps.prepareCalls.get())

    // 2. device_unsupported prima di leggere l'audio
    val devUnsup = FakeDevice(caps = AiAssistTranscribeDeviceCapabilities(ready = false, reason = AiAssistError.DeviceUnsupported))
    val eUnsup = env(device = devUnsup)
    val uStatus = eUnsup.client.transcribe(
      AiAssistTranscribeRequest(AiAssistDictation.newOpId(), "audio/mp4", 60_000L, language = "it", where = "device"),
      sampleAudio(),
    )
    assertEquals("refused", uStatus.state)
    assertEquals(AiAssistError.DeviceUnsupported, uStatus.error?.code)
    assertEquals(0, eUnsup.temps.prepareCalls.get())

    // 3. language_unsupported (fuori dalle 14 lingue del nano)
    val eLang = env()
    val lStatus = eLang.client.transcribe(
      AiAssistTranscribeRequest(AiAssistDictation.newOpId(), "audio/mp4", 60_000L, language = "sv", where = "device"),
      sampleAudio(),
    )
    assertEquals("refused", lStatus.state)
    assertEquals(AiAssistError.LanguageUnsupported, lStatus.error?.code)
    assertEquals(0, eLang.temps.prepareCalls.get())
  }

  @Test fun prova07_whereDeviceZeroReteSenzaChiaveCloudESenzaBloccoBudgetOUncertainSpend() = runTest {
    val cloud = FakeCloud(ready = false, services = emptyList(), freeOnly = true, capMicros = 0L)
    val dev = FakeDevice()
    val e = env(cloud = cloud, device = dev, hostReady = false)

    // Anche con cloud spento / nessuna chiave, device e' ready e assist_scope.transcribe.ready e' true
    val caps = e.client.check().transcription!!
    assertTrue(caps.ready)
    assertFalse(caps.cloudReady)
    assertTrue(caps.device!!.ready)

    // Inseriamo un altro lavoro cloud in uncertain_spend: NON deve bloccare il lavoro device (P-36 § 15 prova 8)
    val otherId = AiAssistDictation.newOpId()
    e.jobs.put(AiAssistTranscribeJob(
      NotesP7, otherId, 1_000L,
      AiAssistTranscribeRequest(otherId, "audio/mp4", 60_000L, where = "cloud"),
      sampleAudio(), AiAssistTranscriptionReceipt("EUR", spent = true, cost = "paid"),
      state = "paused", reason = "uncertain_spend", audioReleased = true,
    ))

    val jobId = AiAssistDictation.newOpId()
    val started = e.client.transcribe(
      AiAssistTranscribeRequest(
        jobId, "audio/mp4", 120_000L, language = "it", mode = "clean",
        vocabulary = listOf("Mazzini"), where = "device",
      ),
      sampleAudio(),
    )
    assertEquals("preparing", started.state)
    assertEquals("device", started.where)

    // Prepara + trascrive i 2 pezzi localmente
    assertTrue(e.part.step())
    assertTrue(e.part.step())
    assertTrue(e.part.step())
    assertFalse(e.part.step())

    val done = e.client.transcriptionStatus(jobId)
    assertEquals("done", done.state)
    assertEquals(2, done.chunksDone)
    assertEquals(0, cloud.calls.get())
    assertEquals(2, dev.transcribeCalls.size)
    // Il nano non riceve vocabolario (P-36 § 2)
    assertTrue(dev.transcribeCalls.all { it.request.vocabulary.isEmpty() })
    // Zero spesa, costo free
    assertEquals(0L, done.receipt!!.spentMicros)
    assertFalse(done.receipt!!.spent)
    assertEquals("free", done.receipt!!.cost)

    // Controlla JSON del risultato: languageSource = requested, timing = word, service = device
    val outFile = e.registry.open(e.jobs.get(NotesP7, jobId)!!.resultId!!, 1001)
    val parsed = AiAssistTranscriptionResult.parse(outFile.readText())
    assertTrue(parsed.complete)
    assertEquals("it", parsed.language)
    assertEquals("requested", parsed.languageSource)
    assertEquals("word", parsed.timing)
    assertEquals("pezzo0\n\npezzo1", parsed.text)
    assertTrue(parsed.chunks.all { it.service == "device" })
  }

  @Test fun prova08_languageAutoSulNanoUsaDetectedText() = runTest {
    val dev = FakeDevice(detectedLanguage = "it")
    val e = env(device = dev, temps = FakeTemps(chunkCount = 1))
    val jobId = AiAssistDictation.newOpId()
    e.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 60_000L, language = "auto", where = "device"), sampleAudio())
    assertTrue(e.part.step())
    assertTrue(e.part.step())
    val done = e.client.transcriptionStatus(jobId)
    assertEquals("done", done.state)
    val outFile = e.registry.open(e.jobs.get(NotesP7, jobId)!!.resultId!!, 1001)
    val parsed = AiAssistTranscriptionResult.parse(outFile.readText())
    assertEquals("it", parsed.language)
    assertEquals("detected_text", parsed.languageSource)
    assertFalse(parsed.languageDetected)
  }

  @Test fun prova09_dettaturaPreemptaLavoroDeviceConDeviceBusyERiprendeDalPezzoGiusto() = runTest {
    val dev = FakeDevice()
    val e = env(device = dev, temps = FakeTemps(chunkCount = 3))
    val jobId = AiAssistDictation.newOpId()
    e.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 180_000L, language = "it", where = "device"), sampleAudio())
    assertTrue(e.part.step()) // prepare
    assertTrue(e.part.step()) // pezzo 0
    assertEquals(1, e.client.transcriptionStatus(jobId).chunksDone)

    // Parte una dettatura a pezzi: il lavoro device va subito in device_busy
    e.part.onDictationStarted()
    val paused = e.client.transcriptionStatus(jobId)
    assertEquals("paused", paused.state)
    assertEquals(AiAssistError.DeviceBusy, paused.reason)
    assertEquals("wait", paused.action)
    assertFalse(e.part.step()) // finche' la dettatura e' attiva non avanza
    assertEquals(1, dev.transcribeCalls.size)

    // Finisce la dettatura: riprende dal pezzo 1 (non rifa' lo 0!)
    e.part.onDictationFinished()
    assertTrue(e.part.step()) // pezzo 1
    assertTrue(e.part.step()) // pezzo 2
    val done = e.client.transcriptionStatus(jobId)
    assertEquals("done", done.state)
    assertEquals(listOf(0, 1, 2), dev.transcribeCalls.map { it.index })
  }

  @Test fun prova10_batteryEThermalPauseERipresaAutomatica() = runTest {
    val dev = FakeDevice()
    val e = env(device = dev, temps = FakeTemps(chunkCount = 2))
    val jobId = AiAssistDictation.newOpId()
    e.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 120_000L, language = "it", where = "device"), sampleAudio())
    assertTrue(e.part.step()) // prepare
    assertTrue(e.part.step()) // pezzo 0

    // Batteria scarica -> pausa battery
    dev.blockedReason = AiAssistError.Battery
    assertFalse(e.part.step())
    val bat = e.client.transcriptionStatus(jobId)
    assertEquals("paused", bat.state)
    assertEquals(AiAssistError.Battery, bat.reason)
    assertEquals("wait", bat.action)
    assertFalse(bat.needsChoice)

    // Passa a thermal
    dev.blockedReason = AiAssistError.Thermal
    assertFalse(e.part.step())
    val th = e.client.transcriptionStatus(jobId)
    assertEquals("paused", th.state)
    assertEquals(AiAssistError.Thermal, th.reason)

    // Si raffredda e si ricarica -> riprende da solo dal pezzo 1
    dev.blockedReason = null
    assertTrue(e.part.step())
    val done = e.client.transcriptionStatus(jobId)
    assertEquals("done", done.state)
    assertEquals(2, done.chunksDone)
  }

  @Test fun prova11_onTimeoutEDeviceTimeLimitEWaitingForegroundConResumeEForegroundRefused() = runTest {
    val dev = FakeDevice()
    val e = env(device = dev, temps = FakeTemps(chunkCount = 3))
    val jobId = AiAssistDictation.newOpId()
    val req = AiAssistTranscribeRequest(
      jobId, "audio/mp4", 180_000L, language = "it", where = "device",
      ui = AiAssistTranscribeUi(choices = "app", bell = true),
    )
    e.client.transcribe(req, sampleAudio())
    assertTrue(e.part.step()) // prepare
    assertTrue(e.part.step()) // pezzo 0

    // 1. Android Service.onTimeout -> device_time_limit con needsChoice, campanello, nessuna notifica PampAI
    e.part.onDeviceTimeout(NotesP7, jobId)
    val tl = e.client.transcriptionStatus(jobId)
    assertEquals("paused", tl.state)
    assertEquals(AiAssistError.DeviceTimeLimit, tl.reason)
    assertTrue(tl.needsChoice)
    assertEquals(listOf("resume"), tl.choices)
    assertEquals("app", tl.answerIn)
    assertEquals("resume", tl.action)
    assertNotNull(tl.decisionId)
    assertTrue(e.events.bells.any { it.first == jobId && it.second == "paused" })
    assertTrue("con ui.choices=app nessuna notifica di PampAI", e.events.choicesNotified.isEmpty())
    assertFalse("non riparte senza tocco", e.part.step())

    // Tocco con decisionId vecchio -> ignorato
    val stale = e.client.resumeTranscription(jobId, decisionId = "vecchio-id-non-valido", resume = true)
    assertEquals("paused", stale.state)
    assertEquals(AiAssistError.DeviceTimeLimit, stale.reason)

    // Tocco mentre Android nega ancora il primo piano -> rifiutato foreground_not_allowed, lavoro resta in pausa
    dev.foregroundAllowed = false
    val denied = e.client.resumeTranscription(jobId, decisionId = tl.decisionId, resume = true)
    assertEquals("refused", denied.state)
    assertEquals(AiAssistError.ForegroundNotAllowed, denied.error?.code)
    assertEquals("paused", e.client.transcriptionStatus(jobId).state)

    // Tocco con primo piano concesso -> riprende dal pezzo 1
    dev.foregroundAllowed = true
    val resumed = e.client.resumeTranscription(jobId, decisionId = tl.decisionId, resume = true)
    assertEquals("queued", resumed.state)
    assertTrue(e.part.step()) // pezzo 1

    // 2. Ripresa in secondo piano rifiutata -> waiting_foreground via AiAssistDevicePause durante pezzo 2
    val nextAttemptGate = dev.onTranscribe
    dev.onTranscribe = { throw AiAssistDevicePause("waiting_foreground") }
    assertTrue(e.part.step()) // esegue sendDevicePiece che lancia AiAssistDevicePause
    val wf = e.client.transcriptionStatus(jobId)
    assertEquals("paused", wf.state)
    assertEquals("waiting_foreground", wf.reason)
    assertTrue(wf.needsChoice)
    assertEquals(listOf("resume"), wf.choices)
    assertEquals("resume", wf.action)
    assertEquals(0, wf.receipt!!.uncertainChunks)
    assertNotNull(wf.decisionId)

    // Tocco «Tocca per riprendere» -> finisce il pezzo 2
    dev.onTranscribe = nextAttemptGate
    val resumed2 = e.client.resumeTranscription(jobId, decisionId = wf.decisionId, resume = true)
    assertEquals("queued", resumed2.state)
    assertTrue(e.part.step()) // pezzo 2
    assertEquals("done", e.client.transcriptionStatus(jobId).state)
    assertEquals(3, e.client.transcriptionStatus(jobId).chunksDone)
  }

  @Test fun prova12_disinstallazioneModelloAMetaLavoroERipresaDopoReinstallazione() = runTest {
    val dev = FakeDevice()
    val e = env(device = dev, temps = FakeTemps(chunkCount = 2))
    val jobId = AiAssistDictation.newOpId()
    e.client.transcribe(
      AiAssistTranscribeRequest(jobId, "audio/mp4", 120_000L, language = "it", where = "device", ui = AiAssistTranscribeUi("app", true)),
      sampleAudio(),
    )
    assertTrue(e.part.step()) // prepare
    assertTrue(e.part.step()) // pezzo 0

    // Utente disinstalla il nano a meta' lavoro
    dev.caps = AiAssistTranscribeDeviceCapabilities(ready = false, reason = AiAssistError.ModelNotInstalled)
    assertFalse(e.part.step())
    val paused = e.client.transcriptionStatus(jobId)
    assertEquals("paused", paused.state)
    assertEquals(AiAssistError.ModelNotInstalled, paused.reason)
    assertEquals(AiAssistTranscribe.DefaultInstallUri, paused.install)
    assertEquals(AiAssistEntry.ActionOpen, paused.action)

    // Resume prima della reinstallazione -> rifiutato model_not_installed
    val stillMissing = e.client.resumeTranscription(jobId, resume = true)
    assertEquals("refused", stillMissing.state)
    assertEquals(AiAssistError.ModelNotInstalled, stillMissing.error?.code)

    // Reinstallato il nano -> resume completa il pezzo 1
    dev.caps = AiAssistTranscribeDeviceCapabilities(ready = true)
    val woken = e.client.resumeTranscription(jobId, resume = true)
    assertEquals("queued", woken.state)
    assertTrue(e.part.step())
    assertEquals("done", e.client.transcriptionStatus(jobId).state)
  }

  @Test fun prova13_wordsQuotaOffreDeviceSoloSeNanoInstallatoESwitchaSenzaAltreChiamateCloud() = runTest {
    val groq = AiAssistTranscribeService("Groq", "whisper-large-v3-turbo", "word", "free", auto = true, billing = AiKeyBilling.Free)
    val mistral = AiAssistTranscribeService("Mistral", "voxtral-mini-transcribe-3", "segment", "free", auto = true, billing = AiKeyBilling.Free)
    var failQuota = false
    val cloud = FakeCloud(services = listOf(groq, mistral), onTranscribe = { a ->
      if (failQuota) throw AiAssistCloudFailure.refused(429, 9_999_999L)
      AiAssistPiece("cloud${a.index}", listOf(AiAssistTimedSegment(0, 500, "cloud${a.index}", listOf(AiAssistTimedWord("cloud${a.index}", 0, 500)))), "it")
    })
    val dev = FakeDevice(caps = AiAssistTranscribeDeviceCapabilities(ready = false, reason = AiAssistError.ModelNotInstalled))
    val e = env(cloud = cloud, device = dev, temps = FakeTemps(chunkCount = 2))
    val jobId = AiAssistDictation.newOpId()
    val req = AiAssistTranscribeRequest(
      jobId, "audio/mp4", 120_000L, language = "it", where = "cloud",
      timestamps = "word", onWordsQuota = "ask", ui = AiAssistTranscribeUi("app", true),
    )
    e.client.transcribe(req, sampleAudio())
    assertTrue(e.part.step()) // prepare
    assertTrue(e.part.step()) // pezzo 0 su cloud
    assertEquals(1, cloud.calls.get())

    // Pezzo 1 riceve 429 su cloud -> words_quota
    failQuota = true
    assertTrue(e.part.step())
    val qNoNano = e.client.transcriptionStatus(jobId)
    assertEquals("paused", qNoNano.state)
    assertEquals("words_quota", qNoNano.reason)
    assertFalse("senza nano installato `device` NON deve comparire nelle scelte", "device" in qNoNano.choices)

    // Ora il nano viene installato -> `device` compare fra le scelte di words_quota!
    dev.caps = AiAssistTranscribeDeviceCapabilities(ready = true)
    val qWithNano = e.client.transcriptionStatus(jobId)
    assertTrue("con nano installato `device` DEVE comparire nelle scelte", "device" in qWithNano.choices)

    // L'utente sceglie `device` («Trascrivi qui col nano»): zero altre chiamate cloud!
    val switched = e.client.resumeTranscription(jobId, words = "device", decisionId = qWithNano.decisionId)
    assertEquals("queued", switched.state)
    assertEquals("device", switched.where)
    assertTrue(e.part.step()) // pezzo 1 sul nano!
    val done = e.client.transcriptionStatus(jobId)
    assertEquals("done", done.state)
    assertEquals(2, done.chunksDone)
    assertEquals("zero chiamate cloud dopo il passaggio al nano", 2, cloud.calls.get()) // 1 riuscito + 1 429
    assertEquals(1, dev.transcribeCalls.size)
    assertEquals(1, dev.transcribeCalls.single().index)
  }

  @Test fun prova14_crashAMetaPezzoDeviceRecuperaSenzaUncertainSpendENeWaitingNetwork() = runTest {
    val jobs = InMemoryAiAssistTranscribeJobs()
    val dev = FakeDevice()
    val e1 = env(device = dev, jobs = jobs, temps = FakeTemps(chunkCount = 2))
    val jobId = AiAssistDictation.newOpId()
    e1.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 120_000L, language = "it", where = "device"), sampleAudio())
    assertTrue(e1.part.step()) // prepare

    // Simuliamo un crash di PampAI con un tentativo device lasciato aperto nella riga durevole
    val stored = jobs.get(NotesP7, jobId)!!
    val fakeService = AiAssistTranscribeService("device", AiAssistTranscribe.DefaultNanoModel, "word", "free", auto = true)
    val openAttempt = AiAssistTranscribeAttempt("att-crash", NotesP7, jobId, 0, stored.parts[0], fakeService, 0L, stored.request!!, dispatched = true)
    jobs.put(stored.copy(state = "transcribing", attempt = openAttempt))

    // Riavvio di PampAI (attach su nuova istanza AiAssistTranscriptionHost con gli stessi jobs)
    val e2 = env(device = dev, jobs = jobs, temps = FakeTemps(chunkCount = 2))
    val recovered = e2.client.transcriptionStatus(jobId)
    assertEquals("queued", recovered.state)
    assertNull(recovered.reason)
    assertEquals(0, recovered.receipt!!.uncertainChunks)
    assertFalse(recovered.receipt!!.spent)
    assertTrue(e2.part.step()) // pezzo 0
    assertTrue(e2.part.step()) // pezzo 1
    assertEquals("done", e2.client.transcriptionStatus(jobId).state)
  }

  @Test fun prova15_transcribeEstimateDeviceERevocaConsensoEBackwardCompatCloud() = runTest {
    // 1. transcribe_estimate(where = "device") -> 0 costo, unknown = false, service = "device"
    val e = env(cloud = FakeCloud(ready = false, services = emptyList()), hostReady = false)
    val est = e.client.transcriptionEstimate(600_000L, where = "device")
    assertEquals(0L, est.minMicros)
    assertEquals(0L, est.maxMicros)
    assertFalse(est.unknown)
    assertEquals("device", est.service)

    // 2. Revoca consenso ferma il lavoro device in corso e pulisce
    val startedGate = CompletableDeferred<Unit>()
    val finishGate = CompletableDeferred<Unit>()
    val devSlow = FakeDevice(onTranscribe = {
      startedGate.complete(Unit)
      finishGate.await()
      AiAssistPiece("testo segreto", language = "it")
    })
    val e2 = env(device = devSlow, temps = FakeTemps(chunkCount = 1))
    val jobId = AiAssistDictation.newOpId()
    e2.client.transcribe(AiAssistTranscribeRequest(jobId, "audio/mp4", 60_000L, language = "it", where = "device"), sampleAudio())
    assertTrue(e2.part.step()) // prepare
    val stepJob = launch { e2.part.step() }
    advanceUntilIdle()
    startedGate.await()
    e2.host.setNeedConsent(NotesP7, AiAssistError.NeedsTranscribe, AiAssistConsentState.Denied)
    finishGate.complete(Unit)
    stepJob.join()
    val afterRevoke = e2.client.transcriptionStatus(jobId)
    assertEquals("cancelled", afterRevoke.state)
    assertEquals("consent_revoked", afterRevoke.reason)

    // 3. Senza device: where resta {"cloud"} (compatibilita' totale con P-36a)
    val eCloudOnly = env(device = null)
    val cloudOnlyCaps = eCloudOnly.client.check().transcription!!
    assertEquals(setOf("cloud"), cloudOnlyCaps.where)
    assertNull(cloudOnlyCaps.device)
  }

  @Test fun prova16_toStringRedattoZeroLeakContenuti() {
    val devCaps = AiAssistTranscribeDeviceCapabilities(
      ready = false, reason = AiAssistError.ModelNotInstalled, install = "pampai://segreto-uri",
      model = "segreto-modello",
    )
    assertFalse(devCaps.toString().contains("segreto"))
    val req = AiAssistTranscribeRequest(
      AiAssistDictation.newOpId(), "audio/mp4", 60_000L, vocabulary = listOf("parola-segreta"),
      budget = AiAssistTranscribeBudget("k", "cartella-segreta", 100, "EUR"), where = "device",
    )
    assertFalse(req.toString().contains("parola-segreta"))
    assertFalse(req.toString().contains("cartella-segreta"))
    val st = AiAssistTranscriptionStatus(
      AiAssistDictation.newOpId(), "paused", "waiting_foreground",
      install = "pampai://segreto", where = "device",
    )
    assertFalse(st.toString().contains("segreto"))
  }
}
