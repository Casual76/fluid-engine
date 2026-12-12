package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import java.nio.file.Files
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class R38P36aWorkerTest {
  private val root = Files.createTempDirectory("p7").toFile()
  private var now = 1_800_000_000_000L
  private val db = InMemoryAiAssistTranscribeJobs()
  private val store = p7Consents()
  private val index = InMemoryAiAssistResultIndex()
  private val id = AiAssistDictation.newOpId()
  private val input = AiAssistTranscribeRequest(id, "audio/mp4", ui = AiAssistTranscribeUi("app", true))
  private val uri = "content://$NotesP7.ai.attach/j/${AiAssistDictation.newOpId()}"
  private val audio = AiAssistTranscribeAudio(uri, 80, "a".repeat(64))
  private val known = AiAssistTranscribeService("OpenRouter", "test", "word", "paid", auto = true, microsPerMinute = 2)
  private val free = AiAssistTranscribeService("Groq", "test", "word", "free", auto = true, billing = AiKeyBilling.Free)
  private var caps = AiAssistTranscribeCapabilities(listOf(known), "EUR", freeOnly = false)
  private var budgetCap: Long? = null
  private var calls = 0
  private var opens = 0
  private var space = Long.MAX_VALUE
  private var preparingOnly = false
  private var splits = 0
  private var latestService = ""
  private var lost = false
  private var changed = false
  private var failure: String? = null
  private var notices = 0
  private var bells = 0
  private var screen = 0L
  private val plans = listOf(AiAssistTranscribePart(0, 600_000, 32), AiAssistTranscribePart(600_000, 620_000, 16))
  private val temps = object : AiAssistTranscribeTemps {
    override fun availableBytes() = space
    override suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio {
      opens++
      if (lost) assistFail("uri_lost")
      if (preparingOnly) return AiAssistPreparedAudio(audio.fingerprint!!, 80, "audio/mp4", 620_000, plans.take(1), false)
      return AiAssistPreparedAudio(if (changed) "b".repeat(64) else audio.fingerprint!!, 80, "audio/mp4", 620_000, plans)
    }
    override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart): List<AiAssistTranscribePart> {
      splits++
      val mid = (part.startMillis + part.endMillis) / 2
      return listOf(part.copy(endMillis = mid), part.copy(startMillis = mid))
    }
    override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) {}
  }
  private val cloud = object : AiAssistLongTranscriber {
    override fun capabilities(packageName: String) = caps
    override fun budget(packageName: String, key: String?, kind: String) = AiAssistBudgetStatus(0, budgetCap, "EUR")
    override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
      onDispatch()
      calls++
      latestService = attempt.service.service
      when (failure) {
        "wait" -> kotlinx.coroutines.awaitCancellation()
        "large" -> throw AiAssistCloudFailure(413)
        "lost" -> throw java.io.IOException()
        "quota" -> throw AiAssistCloudFailure(429, now + 30_000)
        "auth" -> throw AiAssistCloudFailure(401)
      }
      return AiAssistPiece("  sintetico $calls.", listOf(AiAssistTimedSegment(0, 10, "sintetico",
        listOf(AiAssistTimedWord("sintetico", 0, 10, .95)))), language = "it", chargedMicros = attempt.reservedMicros)
    }
  }
  private val events = object : AiAssistTranscribeEvents {
    override fun enqueue(packageName: String, jobId: String, atMillis: Long) {}
    override fun bell(packageName: String, jobId: String, state: String) { bells++ }
    override fun notifyChoice(packageName: String, jobId: String) { notices++ }
    override fun screenMillis() = screen
  }
  private lateinit var worker: AiAssistTranscriptionHost
  private lateinit var client: AiAssistClient
  private lateinit var host: AiAssistHost
  private lateinit var results: AiAssistResultRegistry
  private fun TestScope.restart() {
    results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, uidOf = { 71 }, clock = { now })
    worker = AiAssistTranscriptionHost(db, cloud, temps, events, clock = { now })
    host = p7Host(worker, store, results)
    client = p7Client(host)
  }
  private suspend fun status(partial: Boolean = false) = client.transcriptionStatus(id, partial)
  private suspend fun step() = worker.step()
  private fun read(status: AiAssistTranscriptionStatus): AiAssistTranscriptionResult =
    AiAssistTranscriptionResult.parse(results.open(status.result!!.id, 71).readText())

  @After fun clear() { root.deleteRecursively() }

  @Test fun ammissionePrimaDiLeggereEVersioni() = runTest {
    restart()
    assertEquals(setOf("cloud"), client.check().transcription!!.where)
    assertFalse(p7Host().negotiate(AiAssistProtocol.negotiationRequest()).containsKey("transcribe"))
    assertFalse(host.negotiate(AiAssistProtocol.negotiationRequest(emptyList())).containsKey("transcribe"))
    assertEquals("needs_update", p7Client(p7Host()).transcribe(input, audio).error!!.code)
    assertEquals("not_authorized", p7Client(host, Apps.stranger).transcribe(input, audio).error!!.code)
    assertEquals("audio_too_large", client.transcribe(input, audio.copy(bytes = 4_294_967_297L)).error!!.code)
    assertEquals("audio_too_long", client.transcribe(input.copy(durationMillis = 86_400_001), audio).error!!.code)
    val wrong = client.transcribe(input.copy(budget = AiAssistTranscribeBudget(maxMicros = 5, currency = "USD")), audio)
    assertEquals("budget_invalid", wrong.error!!.code)
    assertEquals("EUR", wrong.expectedCurrency)
    budgetCap = 100
    caps = caps.copy(services = listOf(known.copy(microsPerMinute = null)))
    assertEquals("price_unknown_with_cap", client.transcribe(input, audio).error!!.code)
    assertEquals(0, opens)
    caps = caps.copy(services = caps.services + known.copy(model = "secondo"))
    assertNull(client.transcribe(input, audio).error)
    assertEquals("job_conflict", client.transcribe(input, audio.copy(bytes = 81)).error!!.code)
    assertNull(client.transcribe(input, audio).error)
    assertEquals(1, client.transcriptions().size)
    assertEquals(0, calls)
  }

  @Test fun perditaPermessoRiavvioRisultatoParzialeETempiAssoluti() = runTest {
    restart()
    client.transcribe(input, audio)
    lost = true
    step()
    assertEquals("uri_lost", status().reason)
    lost = false
    restart()
    client.resumeTranscription(id, uri = uri)
    step()
    assertTrue(status().audioReleased)
    step()
    val partial = status(true)
    assertFalse(read(partial).complete)
    assertEquals(partial.result, status(true).result)
    restart()
    step()
    val done = status()
    assertEquals("done", done.state)
    val transcript = read(done)
    assertEquals("  sintetico 1.\n\n  sintetico 2.", transcript.text)
    assertEquals(600_010L, transcript.segments.last().words.single().endMillis)
    assertEquals("service", transcript.languageSource)
    assertEquals(2, calls)
    assertFalse(transcript.toString().contains("sintetico"))
    assertEquals(21L, done.receipt!!.spentMicros)
    now += 601_000
    assertEquals(done.result!!.sha256, status().result!!.sha256)
    repeat(2) { client.releaseTranscription(id) }
    assertTrue(status().resultGone)
    assertTrue(client.transcriptions().isEmpty())
    assertEquals(0, results.live())
  }

  @Test fun spesaIncertaFermaIlProssimoPezzoAPagamentoMaiInvioAutomatico() = runTest {
    restart()
    client.transcribe(input, audio)
    step()
    failure = "lost"
    step()
    restart()
    failure = null
    val pause = status()
    assertEquals("uncertain_spend", pause.reason)
    assertEquals(20L, pause.receipt!!.uncertainMicros)
    val other = AiAssistDictation.newOpId()
    client.transcribe(input.copy(jobId = other), audio)
    repeat(3) { step() }
    assertEquals("charge_unresolved", client.transcriptionStatus(other).reason)
    assertEquals(1, calls)
    client.resumeTranscription(id, uncertain = "skip", decisionId = status().decisionId)
    step()
    assertEquals("skipped", read(status()).chunks.first().status)
    assertEquals(2, calls)
    repeat(2) { client.cancelTranscription(other) }
    assertEquals("cancelled", client.transcriptionStatus(other).state)
  }

  @Test fun continuaLasciaIlBucoELaSpesa() = runTest {
    restart()
    client.transcribe(input.copy(budget = AiAssistTranscribeBudget(onUnknownCharge = "continue")), audio)
    step()
    failure = "lost"
    step()
    failure = null
    restart()
    step()
    assertEquals(2, calls)
    assertEquals("unresolved", read(status()).chunks.first().status)
    assertEquals(1, status().receipt!!.uncertainChunks)
  }

  @Test fun capDelLavoroEQuotaParole() = runTest {
    restart()
    budgetCap = 200
    client.transcribe(input.copy(budget = AiAssistTranscribeBudget(maxMicros = 10, currency = "EUR")), audio)
    repeat(2) { step() }
    assertEquals("budget", status().reason)
    assertEquals(0, calls)
    client.cancelTranscription(id)
    val other = AiAssistDictation.newOpId()
    failure = "quota"
    client.transcribe(input.copy(jobId = other), audio)
    repeat(2) { step() }
    val state = client.transcriptionStatus(other)
    assertTrue(state.needsChoice)
    assertEquals(listOf("wait", "continue_without_words"), state.choices)
    client.resumeTranscription(other, words = "wait", decisionId = client.transcriptionStatus(other).decisionId)
    failure = null
    restart()
    step()
    assertEquals("waiting_quota", client.transcriptionStatus(other).reason)
    assertEquals(1, calls)
    now += 30_000
    step()
    assertEquals(2, calls)
  }

  @Test fun costoSconosciutoInCodaERiservaUnaSolaVolta() = runTest {
    restart()
    caps = caps.copy(services = listOf(known.copy(microsPerMinute = null)))
    val state = client.transcribe(input, audio)
    assertEquals("price_confirm", state.reason)
    assertEquals("pampai", state.answerIn)
    assertNotNull(state.position)
    assertEquals(0, notices)
    assertEquals(1, bells)
    step()
    assertEquals(0, calls)
    screen += 3_600_000
    repeat(2) { worker.sweep() }
    assertEquals(1, notices)
    assertNotNull(client.resumeTranscription(id, uncertain = "retry", decisionId = status().decisionId).error)
    worker.confirmPrice(NotesP7, id, false, status().decisionId)
    assertEquals("price_refused", status().reason)
    assertEquals(0L, status().receipt!!.spentMicros)
  }

  @Test fun fatturazionePrimaDellInvioECambioChiave() = runTest {
    restart()
    caps = caps.copy(services = listOf(free.copy(billing = AiKeyBilling.Unknown)), freeOnly = true)
    client.transcribe(input, audio)
    repeat(2) { step() }
    assertEquals("key_billing", status().reason)
    caps = caps.copy(services = listOf(free.copy(billing = AiKeyBilling.BillingAssumed)))
    worker.billingChanged(NotesP7, id)
    step()
    assertEquals(0, calls)
    caps = caps.copy(services = listOf(free))
    step()
    assertEquals(1, calls)
    host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
    assertEquals("consent_revoked", status().reason)
    assertEquals(0, results.live())
  }

  @Test fun scadenzaDaUltimoAvanzamentoEAudioCambiato() = runTest {
    restart()
    client.transcribe(input, audio)
    step()
    now += 6 * 86_400_000L
    step()
    now += 2 * 86_400_000L
    assertFalse(status().finished)
    now += 5 * 86_400_000L
    worker.sweep()
    assertEquals("expired", status().reason)
    assertFalse(read(status()).complete)
    assertEquals(1, calls)
    changed = true
    val other = AiAssistDictation.newOpId()
    client.transcribe(input.copy(jobId = other), audio)
    step()
    assertEquals("audio_changed", client.transcriptionStatus(other).reason)
  }

  @Test fun morteDelProcessoDopoLaPrenotazioneEPrimaODopoLaPartenza() = runTest {
    restart()
    client.transcribe(input, audio)
    step()
    fun kill(dispatched: Boolean) {
      val j = db.get(NotesP7, id)!!
      val n = j.chunks.size
      val a = AiAssistTranscribeAttempt(AiAssistDictation.newOpId(), NotesP7, id, n, j.parts[n], known, 1, input, dispatched)
      db.put(j.copy(attempt = a, state = "transcribing", receipt = j.receipt.copy(reservedMicros = 1)))
      restart()
    }
    kill(false)
    step()
    assertEquals(1, calls)
    kill(true)
    repeat(3) { step() }
    assertEquals(1, calls)
    assertEquals("uncertain_spend", status().reason)
    assertEquals(1L, status().receipt!!.uncertainMicros)
    client.resumeTranscription(id, uncertain = "retry", decisionId = status().decisionId)
    step()
    assertEquals(2, calls)
    assertEquals(2, read(status()).chunks.size)
    assertEquals("done", status().state)
  }

  @Test fun riavvioConPezziProntiDuranteLaCoda() = runTest {
    restart()
    client.transcribe(input, audio)
    step()
    val other = AiAssistDictation.newOpId()
    client.transcribe(input.copy(jobId = other), audio)
    step()
    restart()
    assertEquals(0, calls)
    assertTrue(client.transcriptionStatus(other).audioReleased)
    assertEquals(2, opens)
    step()
    assertEquals(1, calls)
    restart()
    step()
    assertEquals(2, calls)
    assertEquals(2, opens)
  }

  @Test fun costoStimatoRiservaLettaENuovoModello() = runTest {
    restart()
    assertEquals(21L, client.transcriptionEstimate(620_000).minMicros)
    assertTrue(client.transcriptionEstimate(620_000).maxMicros!! >= 21L)
    budgetCap = 100L
    assertEquals(100L, client.budgetStatus("cartella").capMicros)
    budgetCap = null
    caps = caps.copy(services = listOf(known.copy(microsPerMinute = null)))
    val events = mutableListOf<String>()
    client.transcribe(input, audio) { events.add(it) }
    assertEquals("price_confirm", status().reason)
    screen += 3_600_000L
    worker.sweep()
    assertEquals(0, notices)
    worker.confirmPrice(NotesP7, id, true, status().decisionId)
    repeat(2) { step() }
    assertEquals(1, calls)
    caps = caps.copy(services = listOf(known.copy(model = "cambiato", microsPerMinute = null)))
    step()
    assertEquals("price_confirm", status().reason)
    assertEquals(1, calls)
    assertTrue(events.all { it.length < 512 && "sintetico" !in it && uri !in it })
    assertTrue(events.any { "confirm" in it && "waiting" in it })
    assertTrue(events.any { "confirm" in it && "done" in it })
  }

  @Test fun soloGratisFermoSenzaChiaveERipiegoSenzaParole() = runTest {
    restart()
    caps = caps.copy(services = listOf(free.copy(billing = AiKeyBilling.Billing)), freeOnly = true)
    assertEquals("not_ready", client.transcribe(input, audio).error!!.code)
    caps = caps.copy(services = listOf(free, known.copy(timing = "segment")), freeOnly = false)
    client.transcribe(input.copy(onWordsQuota = "continue_without_words"), audio)
    failure = "quota"
    repeat(2) { step() }
    failure = null
    repeat(2) { step() }
    assertEquals("OpenRouter", read(status()).chunks.first().service)
  }

  @Test fun ilRipiegoEsplicitoNonRimandaAlServizioInQuota() = runTest {
    restart()
    caps = caps.copy(services = listOf(known, free.copy(timing = "segment")))
    client.transcribe(input, audio)
    failure = "quota"
    repeat(2) { step() }
    client.resumeTranscription(id, words = "continue_without_words", decisionId = client.transcriptionStatus(id).decisionId)
    failure = null
    step()
    assertEquals("Groq", latestService)
  }

  @Test fun annullamentoDuranteInvioChiudeUnaSolaVolta() = runTest {
    restart()
    client.transcribe(input, audio)
    step()
    failure = "wait"
    val active = launch { step() }
    while (calls == 0) yield()
    host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
    active.join()
    val row = db.get(NotesP7, id)!!
    assertEquals("consent_revoked", row.reason)
    assertTrue(row.request == null && row.parts.isEmpty() && row.segments.isEmpty())
    assertEquals(20L, row.receipt.uncertainMicros)
    restart()
    step()
    assertEquals(1, calls)
  }

  @Test fun preparazioneACheckpointE413UnaVoltaSola() = runTest {
    restart()
    client.transcribe(input, audio)
    preparingOnly = true
    step()
    restart()
    assertEquals(600_000L, status().preparedMillis)
    preparingOnly = false
    step()
    failure = "large"
    repeat(2) { step() }
    assertEquals(1, splits)
    assertEquals("failed", status().state)
  }

  @Test fun noSpaceCodaPienaETempoDiVitaDellaRicevuta() = runTest {
    restart()
    space = 1
    assertEquals("no_space", client.transcribe(input, audio).error!!.code)
    space = Long.MAX_VALUE
    repeat(20) { assertNull(client.transcribe(input.copy(jobId = AiAssistDictation.newOpId(), durationMillis = 620_000), audio).error) }
    assertEquals("queue_full", client.transcribe(input, audio).error!!.code)
    assertEquals(0, opens)
    host.cancelAll()
    now += 30L * 86_400_000
    worker.sweep()
    assertTrue(db.all().isEmpty())
  }

  @Test fun clienteSenzaOspiteNonCreaIlGettoneECapacitaSoloConAmbito() = runTest {
    restart()
    val old = p7Client(p7Host())
    val result = old.transcribe(input, audio)
    assertEquals(setOf("transcribe"), result.error!!.needs)
    val noScope = AiAssistHostProvider.dispatchImportOrNegotiate(AiAssistProtocol.METHOD_NEGOTIATE,
      host, AiAssistPolicy.MailPackage, AiAssistProtocol.negotiationRequest().toString(), null)
    assertFalse("transcribe" in noScope)
    assertFalse("transcribe" in host.scope(NotesCaller, AiAssistProtocol.scopeRequest(4)))
  }

  @Test fun risultatoSopravviveAlRiavvioFinoAlRilascio() = runTest {
    restart()
    client.transcribe(input, audio)
    repeat(3) { step() }
    val ref = status().result!!
    assertEquals(600_000L, ref.expiresInMillis)
    restart()
    assertEquals(ref, status().result)
    assertEquals(2, calls)
    now += AiAssistTranscribe.Lifetime
    worker.sweep()
    assertTrue(status().resultGone)
    assertEquals(0, results.live())
    assertTrue(db.get(NotesP7, id)!!.segments.isEmpty())
  }

  @Test fun ilRegistroConservaIlPostoAncheDuranteUnInvio() = runTest {
    restart()
    client.transcribe(input, audio)
    val reservation = results.admit(NotesP7, AiAssistResult.KindTranscript, results.limits.maxBytesPerApp)
    assertTrue(reservation is AiAssistResultAdmission.Refused)
    client.cancelTranscription(id)
    (results.admit(NotesP7, AiAssistResult.KindTranscript, results.limits.maxBytesPerApp)
      as AiAssistResultAdmission.Admitted).reservation.close()
  }

  @Test fun consensoPrimaDiLeggereEUnAltroServizioConLeParole() = runTest {
    restart()
    host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.NotAsked)
    assertEquals("consent_required", client.transcribe(input, audio).error!!.code)
    assertEquals(0, opens)
    host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
    caps = caps.copy(services = listOf(known, free))
    client.transcribe(input, audio)
    failure = "quota"
    repeat(2) { step() }
    assertTrue("other_service" in status().choices)
    client.resumeTranscription(id, words = "other_service", decisionId = client.transcriptionStatus(id).decisionId)
    failure = null
    step()
    assertEquals("Groq", latestService)
  }

  @Test fun unPezzoGratisNonRestaBloccatoDaUnaSpesaIncerta() = runTest {
    restart()
    client.transcribe(input, audio)
    failure = "lost"
    repeat(2) { step() }
    val other = AiAssistDictation.newOpId()
    caps = caps.copy(services = listOf(free))
    failure = null
    client.transcribe(input.copy(jobId = other), audio)
    repeat(3) { step() }
    assertEquals("done", client.transcriptionStatus(other).state)
    assertEquals("uncertain_spend", status().reason)
  }
}
