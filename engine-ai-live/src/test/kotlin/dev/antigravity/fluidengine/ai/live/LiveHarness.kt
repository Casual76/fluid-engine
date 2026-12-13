package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.FakeLiveAudioIo
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveConnection
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveTransport
import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.liveTestClock
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.util.Collections
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Una chiave dalla forma vera (AIza…), mai usata: le prove cercano proprio questa stringa nei registri. */
internal const val FAKE_KEY = "AIzaSyFAKE-chiave-di-prova-0123456789"

/**
 * L'impalcatura delle prove: il trasporto finto (la prova fa il servizio), il tempo virtuale, i registri raccolti, gli
 * eventi raccolti. Un messaggio del servizio si costruisce con [GeminiLiveMessages].
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class LiveHarness(val scope: TestScope, val tariffs: LiveTariffBook = LiveTariffBook.BUILT_IN) {
  val transport = FakeLiveTransport()
  val logs: MutableList<String> = Collections.synchronizedList(mutableListOf())
  val clock: () -> Long = liveTestClock(scope.testScheduler)
  val dispatcher = StandardTestDispatcher(scope.testScheduler)
  val options = LiveOptions(transport = transport, dispatcher = dispatcher, clock = clock, log = { logs += it })
  val events: MutableList<LiveEvent> = Collections.synchronizedList(mutableListOf())

  fun provider(): LiveVoiceProvider =
    (LiveProviders.availability(ProviderId.GEMINI, freeOnly = false, LiveKey(FAKE_KEY), tariffs, options) as LiveAvailability.Ready).provider

  fun audio(rate: Int = 16_000, frameIntervalMillis: Long = 20, echo: EchoCancel = EchoCancel.Platform) =
    FakeLiveAudioIo(clock = clock, frameIntervalMillis = frameIntervalMillis, echo = echo, inputRate = rate)

  fun config(
    models: List<String> = listOf("gemini-4-live", "gemini-3.8-live"),
    tools: List<dev.antigravity.fluidengine.ai.provider.ToolSpec> = emptyList(),
    asyncTools: Set<String> = emptySet(),
    context: List<dev.antigravity.fluidengine.ai.provider.Message> = emptyList(),
  ) = LiveSessionConfig(models = models, systemInstruction = "Sei Aria. Rispondi in italiano.", tools = tools, asyncTools = asyncTools, context = context)

  /** Apre la sessione facendo il servizio: legge il setup, risponde `setupComplete` e la prima maniglia. */
  suspend fun open(
    config: LiveSessionConfig = config(),
    audio: LiveAudioIo = audio(),
    tools: LiveToolHandler = LiveToolHandler { LiveToolReply.Refused("nessuno strumento") },
  ): Opened {
    val opening = scope.async { provider().open(config, audio, tools) }
    val connection = transport.next()
    val setup = connection.socket.serverReceiveJson()!!
    connection.socket.serverSend(GeminiLiveMessages.setupComplete())
    connection.socket.serverSend(GeminiLiveMessages.resumption("maniglia-1"))
    val session = opening.await()
    scope.backgroundScope.launch { session.events.collect { events += it } }
    scope.runCurrent()
    return Opened(session, connection, setup)
  }

  class Opened(val session: LiveSession, val connection: FakeLiveConnection, val setup: JsonObject)
}

internal fun String.json(): JsonObject = Json.parseToJsonElement(this) as JsonObject

/** Tutti i messaggi che la sessione ha mandato su [connection], letti come JSON. */
internal fun FakeLiveConnection.sentJson(): List<JsonObject> = socket.sent.toList().map { it.json() }
