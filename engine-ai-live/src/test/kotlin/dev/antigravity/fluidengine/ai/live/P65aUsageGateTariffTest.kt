package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveAudioIo
import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** P-65a § 9.1 prove 6, 7 e 8: i consumi, il cancello (DC-26) e il listino. */
class P65aUsageGateTariffTest {
  // ── prova 6: i consumi ────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `usageMetadata si somma per tipo e il costo viene dal listino in micro-unita'`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val socket = opened.connection.socket
    socket.serverSend(GeminiLiveMessages.usage(audioIn = 1_000, textIn = 200, audioOut = 400, textOut = 50))
    socket.serverSend(GeminiLiveMessages.usage(audioIn = 500, audioOut = 200, thoughts = 50))
    runCurrent()
    val usage = h.events.filterIsInstance<LiveEvent.Usage>()
    assertEquals(2, usage.size)
    val total = usage.last().total
    assertEquals(LiveCertainty.REPORTED, total.certainty)
    assertEquals(1_500L, total.audioInTokens)
    assertEquals(600L, total.audioOutTokens)
    assertEquals(200L, total.textInTokens)
    assertEquals(100L, total.textOutTokens) // 50 di testo + 50 di ragionamento
    // 1500×3 + 600×12 + 200×0,75 + 100×4,5 (dollari per milione) = 4500 + 7200 + 150 + 450 micro$
    assertEquals(12_300L, total.cost)
    assertEquals(500L, usage.last().delta.audioInTokens)
    assertEquals(total.cost!! - usage.first().total.cost!!, usage.last().delta.cost)
    assertEquals(total, opened.session.close().usage)
  }

  @Test
  fun `senza usageMetadata per tipo la stima viene dai secondi ed e' ESTIMATED`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val socket = opened.connection.socket
    repeat(50) { audio.push(PcmFrame(LivePcmSamples.tone(300.0, 20, 16_000), 16_000)) } // 1 s di microfono
    advanceTimeBy(1_100)
    socket.serverSend(GeminiLiveMessages.usageTotalsOnly(999)) // solo i totali: non bastano
    repeat(20) { socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000))) } // 2 s di Aria
    socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    val total = h.events.filterIsInstance<LiveEvent.Usage>().last().total
    assertEquals(LiveCertainty.ESTIMATED, total.certainty)
    assertEquals(1_000L, total.audioInMillis)
    assertEquals(2_000L, total.audioOutMillis)
    assertNull(total.audioInTokens)
    // 1 s × 5000/min (83,3 → 84) + 2 s × 18000/min (600), arrotondato verso l'alto.
    assertEquals(684L, total.cost)
    opened.session.close()
  }

  // ── prova 7 e DC-26: il cancello ──────────────────────────────────────────────────────────────────────────────

  @Test
  fun `DC-26 - con «Solo modelli gratuiti» acceso si apre solo Gemini Live`() {
    val key = LiveKey(FAKE_KEY)
    val open = LiveProviders.availability(ProviderId.GEMINI, freeOnly = true, key = key, tariffs = LiveTariffBook.BUILT_IN)
    assertTrue(open is LiveAvailability.Ready)
    assertEquals(ProviderId.GEMINI, (open as LiveAvailability.Ready).provider.provider)
    for (other in ProviderId.entries - ProviderId.GEMINI) {
      assertEquals(LiveAvailability.Closed(LiveRefusal.FreeOnly(other)), LiveProviders.availability(other, true, key, LiveTariffBook.BUILT_IN))
    }
    assertEquals(LiveRefusal.FreeOnlyChain, LiveProviders.turnChain(freeOnly = true))
  }

  @Test
  fun `DC-26 - con l'interruttore spento non c'e' cancello, solo i servizi che non hanno la voce dal vivo`() {
    val key = LiveKey(FAKE_KEY)
    assertTrue(LiveProviders.availability(ProviderId.GEMINI, freeOnly = false, key = key, tariffs = LiveTariffBook.BUILT_IN) is LiveAvailability.Ready)
    for (other in ProviderId.entries - ProviderId.GEMINI) {
      assertEquals(LiveAvailability.Closed(LiveRefusal.NotLive(other)), LiveProviders.availability(other, false, key, LiveTariffBook.BUILT_IN))
    }
    assertNull(LiveProviders.turnChain(freeOnly = false))
    assertNull(LiveProviders.gate(ProviderId.GEMINI, freeOnly = false))
    assertEquals(LiveAvailability.Closed(LiveRefusal.NoKey), LiveProviders.availability(ProviderId.GEMINI, false, null, LiveTariffBook.BUILT_IN))
  }

  @Test
  fun `il cancello vale anche per open - un altro servizio coi gratuiti non apre nemmeno l'audio`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    try {
      LiveProviders.open(ProviderId.OPENROUTER, true, LiveKey(FAKE_KEY), LiveTariffBook.BUILT_IN, h.config(), audio, { LiveToolReply.Refused("") }, h.options)
      fail("doveva restare chiuso")
    } catch (e: LiveOpenException) {
      assertEquals(LiveRefusal.FreeOnly(ProviderId.OPENROUTER), e.reason)
    }
    assertNull(audio.openedWith)
    assertTrue(h.transport.connections.isEmpty())
  }

  // ── prova 8: il listino ───────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `un prezzo scaduto o assente impedisce l'apertura, prima di toccare la rete`() = runTest {
    val h = LiveHarness(this)
    val expired = LiveTariffBook(LiveTariffBook.BUILT_IN.tariffs.map { it.copy(verifiedOn = "2026-06-01") }, maxAgeDays = 120)
    val missing = LiveTariffBook(LiveTariffBook.BUILT_IN.tariffs.filter { it.model != "gemini-4-live" })
    for ((book, label) in listOf(expired to "scaduto", missing to "assente")) {
      val audio = h.audio()
      val provider = (LiveProviders.availability(ProviderId.GEMINI, false, LiveKey(FAKE_KEY), book, h.options) as LiveAvailability.Ready).provider
      try {
        provider.open(h.config(), audio) { LiveToolReply.Refused("") }
        fail("prezzo $label: doveva rifiutare")
      } catch (e: LiveOpenException) {
        assertEquals(LiveRefusal.NoPrice("gemini-4-live"), e.reason)
      }
      assertTrue(audio.closed)
    }
    assertTrue(h.transport.connections.isEmpty())
    assertEquals(LiveRefusal.NoPrice("gemini-4-live"), LiveProviders.price("gemini-4-live", expired, h.clock()))
    assertNull(LiveProviders.price("gemini-4-live", LiveTariffBook.BUILT_IN, h.clock()))
  }

  @Test
  fun `il listino remoto si usa solo se valido, e completa quello di serie`() {
    val good = """{"maxAgeDays":90,"tariffs":[{"model":"gemini-4-live","currency":"USD","audioInPerMinute":6000,
      "audioOutPerMinute":20000,"audioInPerMillion":3500000,"audioOutPerMillion":13000000,"textInPerMillion":750000,
      "textOutPerMillion":4500000,"verifiedOn":"2027-01-10","source":"https://aistudio.google.com/docs/pricing"}]}"""
    val parsed = LiveTariffBook.parse(good)
    assertNotNull(parsed)
    assertEquals(LiveTariffOrigin.Remote, parsed!!.origin)
    val resolved = LiveTariffBook.resolve(good)
    assertEquals(6_000L, resolved.tariffs.single { it.model == "gemini-4-live" }.audioInPerMinute)
    assertEquals(5_000L, resolved.tariffs.single { it.model == "gemini-3.8-live" }.audioInPerMinute) // dalla copia di serie
    assertEquals(90, resolved.tariffs.single { it.model == "gemini-4-live" }.maxAgeDays) // il remoto vale per le sue righe
    assertEquals(120, resolved.tariffs.single { it.model == "gemini-3.8-live" }.maxAgeDays)

    val broken = listOf(
      "non json",
      """{"tariffs":[]}""",
      good.replace("\"USD\"", "\"usd\""),
      good.replace("6000", "-1"),
      good.replace("https://", "http://"),
      good.replace("2027-01-10", "10/01/2027"),
      good.replace("\"maxAgeDays\":90", "\"maxAgeDays\":0"),
      good.replace("]}", ",{\"model\":\"gemini-4-live\"}]}"),
      good.replace("\"textOutPerMillion\":4500000,", ""),
    )
    for (json in broken) {
      assertNull(json, LiveTariffBook.parse(json))
      assertSame(LiveTariffBook.BUILT_IN, LiveTariffBook.resolve(json))
    }
    assertSame(LiveTariffBook.BUILT_IN, LiveTariffBook.resolve(null))
  }

  @Test
  fun `il foglio della prima volta - costo, «se la chiave ha la fatturazione» e avviso sulla privacy`() {
    val tariff = LiveTariffBook.BUILT_IN.tariffs.first()
    val estimate = LiveCosts.estimate(tariff)
    assertEquals(122_000L, estimate.forMinutes) // 10 min × 0,005 + 4 min × 0,018 = 0,122 $
    assertEquals(5_000L, estimate.listenPerMinute)
    assertEquals(23_000L, estimate.speakPerMinute)
    assertTrue(estimate.atLeast)

    assertEquals(LiveNotice(null, costIfBilling = false, privacyFreeTier = true), LiveCosts.notice(tariff, AiKeyBilling.Free, freeOnly = true))
    assertEquals(LiveNotice(estimate, costIfBilling = false, privacyFreeTier = false), LiveCosts.notice(tariff, AiKeyBilling.Billing, freeOnly = false))
    assertEquals(LiveNotice(estimate, costIfBilling = false, privacyFreeTier = true), LiveCosts.notice(tariff, AiKeyBilling.Billing, freeOnly = true))
    assertEquals(LiveNotice(estimate, costIfBilling = true, privacyFreeTier = true), LiveCosts.notice(tariff, AiKeyBilling.Unknown, freeOnly = false))
    assertEquals(LiveNotice(estimate, costIfBilling = true, privacyFreeTier = true), LiveCosts.notice(tariff, AiKeyBilling.BillingAssumed, freeOnly = true))
  }

  // ── la riserva dei modelli e il token effimero ────────────────────────────────────────────────────────────────

  @Test
  fun `«modello inesistente» fa aprire il successivo nella stessa apertura, e lo segnala`() = runTest {
    val h = LiveHarness(this)
    val opening = async { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverClose(1008, "models/gemini-4-live is not found for API version v1beta, or is not supported for bidiGenerateContent.")
    val second = h.transport.next()
    assertEquals("models/gemini-3.8-live", second.socket.serverReceiveJson()!!["setup"]!!.jsonObject["model"]!!.jsonPrimitive.content)
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    val session = opening.await()
    runCurrent()
    assertEquals("gemini-3.8-live", session.model)
    val events = mutableListOf<LiveEvent>()
    backgroundScope.launch { session.events.collect { events += it } }
    runCurrent()
    assertEquals(LiveEvent.Warning(LiveWarning.ModelFallback("gemini-4-live", "gemini-3.8-live")), events.first())
    assertEquals("gemini-3.8-live", session.close().model)
  }

  @Test
  fun `un altro errore non fa provare la riserva, e senza riserve il modello mancante e' un rifiuto`() = runTest {
    val h = LiveHarness(this)
    val opening = async { runCatching { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverClose(1007, "Invalid JSON payload received.")
    val result = opening.await()
    val reason = (result.exceptionOrNull() as LiveOpenException).reason as LiveRefusal.Service
    assertTrue(reason.error is dev.antigravity.fluidengine.ai.net.AiError.BadRequest)
    assertEquals(1, h.transport.connections.size)

    val onlyOne = async { runCatching { h.provider().open(h.config(models = listOf("gemini-4-live")), h.audio()) { LiveToolReply.Refused("") } } }
    val c = h.transport.next()
    c.socket.serverReceiveJson()
    c.socket.serverClose(1008, "models/gemini-4-live is not found")
    val refused = (onlyOne.await().exceptionOrNull() as LiveOpenException).reason as LiveRefusal.Service
    assertEquals(dev.antigravity.fluidengine.ai.net.BadReason.MODEL_UNAVAILABLE, (refused.error as dev.antigravity.fluidengine.ai.net.AiError.BadRequest).reason)
  }

  @Test
  fun `se il WebSocket non accetta la chiave nell'intestazione si passa al token effimero, mai nell'indirizzo`() = runTest {
    val h = LiveHarness(this)
    h.options.tokens = LiveTokenMinter { key -> assertEquals(FAKE_KEY, key.reveal()); "auth_tokens/token-di-prova" }
    h.transport.refuse = { _, headers -> if (headers.containsKey("x-goog-api-key")) 403 else null }
    val opening = async { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } }
    val c = h.transport.next()
    c.socket.serverReceiveJson()
    c.socket.serverSend(GeminiLiveMessages.setupComplete())
    val session = opening.await()
    assertEquals(GeminiLiveProtocol.URL_CONSTRAINED, c.url)
    assertEquals(mapOf("Authorization" to "Token auth_tokens/token-di-prova"), c.headers)
    assertTrue(h.transport.connections.none { it.url.contains("key=") || it.url.contains("access_token") || it.url.contains("token-di-prova") })
    assertTrue(h.logs.none { it.contains("token-di-prova") || it.contains(FAKE_KEY) })
    session.close()
  }

  @Test
  fun `una chiave non valida e' Unauthorized, senza token e senza riserva`() = runTest {
    val h = LiveHarness(this)
    var minted = 0
    h.options.tokens = LiveTokenMinter { minted++; "t" }
    val opening = async { runCatching { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } } }
    val c = h.transport.next()
    c.socket.serverReceiveJson()
    c.socket.serverClose(1008, "API key not valid. Please pass a valid API key.")
    val reason = (opening.await().exceptionOrNull() as LiveOpenException).reason as LiveRefusal.Service
    assertTrue(reason.error is dev.antigravity.fluidengine.ai.net.AiError.Unauthorized)
    assertEquals(0, minted)
    assertEquals(1, h.transport.connections.size)
  }

  @Test
  fun `l'audio che non si apre ferma l'apertura col motivo`() = runTest {
    val h = LiveHarness(this)
    val audio = FakeLiveAudioIo(clock = h.clock, failOpen = SecurityException("RECORD_AUDIO negato"))
    val result = runCatching { h.provider().open(h.config(), audio) { LiveToolReply.Refused("") } }
    assertEquals(LiveRefusal.AudioUnavailable("RECORD_AUDIO negato"), (result.exceptionOrNull() as LiveOpenException).reason)
    assertTrue(h.transport.connections.isEmpty())
  }

  @Test
  fun `senza cancellazione dell'eco arriva l'avviso, e il tetto di durata chiude la sessione`() = runTest {
    val h = LiveHarness(this)
    val config = LiveSessionConfig(models = listOf("gemini-4-live"), systemInstruction = "x", maxDurationMillis = 120_000, warnBeforeEndMillis = 60_000)
    val opened = h.open(config, h.audio(echo = EchoCancel.None))
    assertTrue(h.events.contains(LiveEvent.Warning(LiveWarning.NoEchoCanceller)))
    advanceTimeBy(60_001)
    runCurrent()
    assertTrue(h.events.contains(LiveEvent.Warning(LiveWarning.EndingSoon(60_000))))
    advanceTimeBy(60_000)
    runCurrent()
    assertEquals(LiveState.Ended(LiveEnd.TimeLimit), opened.session.state.value)
    assertEquals(1000, opened.connection.socket.closeCode)
  }
}
