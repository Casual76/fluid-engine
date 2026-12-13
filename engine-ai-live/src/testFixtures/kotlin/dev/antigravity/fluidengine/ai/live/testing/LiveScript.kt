@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.live.testing

import dev.antigravity.fluidengine.ai.live.LiveAudioIo
import dev.antigravity.fluidengine.ai.live.LiveAvailability
import dev.antigravity.fluidengine.ai.live.LiveKey
import dev.antigravity.fluidengine.ai.live.LiveOpenException
import dev.antigravity.fluidengine.ai.live.LiveOptions
import dev.antigravity.fluidengine.ai.live.LiveProviders
import dev.antigravity.fluidengine.ai.live.LiveSession
import dev.antigravity.fluidengine.ai.live.LiveSessionConfig
import dev.antigravity.fluidengine.ai.live.LiveTariffBook
import dev.antigravity.fluidengine.ai.live.LiveTokenMinter
import dev.antigravity.fluidengine.ai.live.LiveToolHandler
import dev.antigravity.fluidengine.ai.live.LiveVoiceProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.util.Collections
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Il 12/12/2026 alle 10 UTC: l'ora delle prove, il giorno in cui e' stato letto il listino di serie. */
const val LIVE_TEST_EPOCH: Long = 1_797_069_600_000L

/** L'orologio delle prove: [startMillis] piu' il tempo virtuale di [scheduler]. Lo stesso per la sessione e per l'audio finto. */
fun liveTestClock(scheduler: TestCoroutineScheduler, startMillis: Long = LIVE_TEST_EPOCH): () -> Long = { startMillis + scheduler.currentTime }

/**
 * P-65a · **Lo script del servizio finto.** Ogni passo e' quello che il servizio fa o aspetta, nell'ordine:
 *
 * ```kotlin
 * liveScript {
 *   onUserSpeech { say("Ciao Alessio, dimmi", millis = 1_800) }
 *   onUserSpeech { say("Allora, ti dicevo che domani", millis = 2_000); interruptAfter(600) }   // un barge-in a meta' frase
 *   toolCall("crea_promemoria", args = …)        // e aspetta la toolResponse con lo stesso id
 *   goAway(timeLeft = 5_000); resumeWithHandle()
 *   dropConnection(); usage(audioIn = 1_500, audioOut = 600)
 * }
 * ```
 *
 * Quello che la sessione ha mandato finisce in [log].
 */
class LiveScript internal constructor(internal val steps: List<LiveStep>) {
  val log: LiveScriptLog = LiveScriptLog()
}

fun liveScript(block: LiveScriptBuilder.() -> Unit): LiveScript = LiveScript(LiveScriptBuilder().apply(block).steps.toList())

internal sealed interface LiveStep {
  data object AwaitSpeech : LiveStep
  data class Hear(val text: String) : LiveStep
  data class Say(val text: String, val millis: Long, val wordTimes: Boolean) : LiveStep
  data class InterruptAfter(val millis: Long) : LiveStep
  data class ToolCall(val id: String, val name: String, val args: JsonObject, val awaitResponse: Boolean) : LiveStep
  data class CancelTools(val ids: List<String>) : LiveStep
  data class GoAway(val timeLeft: Long) : LiveStep
  data object Resume : LiveStep
  data object Drop : LiveStep
  data class Usage(val audioIn: Long, val audioOut: Long, val textIn: Long, val textOut: Long) : LiveStep
  data class Wait(val millis: Long) : LiveStep
  data class Close(val code: Int, val reason: String) : LiveStep
  data class Raw(val message: String) : LiveStep
}

class LiveScriptBuilder internal constructor() {
  internal val steps = mutableListOf<LiveStep>()
  private var calls = 0

  /** Aspetta che il microfono mandi audio, poi fa i passi di [block]. */
  fun onUserSpeech(block: LiveScriptBuilder.() -> Unit) {
    steps += LiveStep.AwaitSpeech
    steps += LiveScriptBuilder().also { it.calls = calls }.apply(block).also { calls = it.calls }.steps
  }

  /** La trascrizione di quello che ha detto la persona. */
  fun hear(text: String) {
    steps += LiveStep.Hear(text)
  }

  /**
   * Aria dice [text]: la trascrizione e [millis] ms di audio (un tono a 24 kHz), mandati subito come fa il servizio; poi,
   * dopo [millis] (il tempo di suonarli), `turnComplete`. Seguito da [interruptAfter] il turno non si chiude da solo.
   * [wordTimes]: la trascrizione a parole, coi tempi (`startOffset`/`endOffset`).
   */
  fun say(text: String, millis: Long = 1_000, wordTimes: Boolean = false) {
    steps += LiveStep.Say(text, millis, wordTimes)
  }

  /** Dopo [millis] dall'inizio dell'audio, la persona parla sopra Aria: `interrupted`, poi `turnComplete`. */
  fun interruptAfter(millis: Long) {
    steps += LiveStep.InterruptAfter(millis)
  }

  /** Il modello chiama uno strumento e aspetta la `toolResponse` con lo stesso id ([awaitResponse] falso: non aspetta). */
  fun toolCall(name: String, args: JsonObject = JsonObject(emptyMap()), id: String = "call-${++calls}", awaitResponse: Boolean = true) {
    steps += LiveStep.ToolCall(id, name, args, awaitResponse)
  }

  fun cancelTools(vararg ids: String) {
    steps += LiveStep.CancelTools(ids.toList())
  }

  /** Il servizio avvisa che chiudera' fra [timeLeft] ms. */
  fun goAway(timeLeft: Long = 5_000) {
    steps += LiveStep.GoAway(timeLeft)
  }

  /** Aspetta la riapertura della sessione con la maniglia e risponde `setupComplete`. */
  fun resumeWithHandle() {
    steps += LiveStep.Resume
  }

  /** La rete cade (1006); poi aspetta la riapertura con la maniglia, come [resumeWithHandle]. */
  fun dropConnection() {
    steps += LiveStep.Drop
  }

  /** I consumi in token per tipo (`usageMetadata`). */
  fun usage(audioIn: Long = 0, audioOut: Long = 0, textIn: Long = 0, textOut: Long = 0) {
    steps += LiveStep.Usage(audioIn, audioOut, textIn, textOut)
  }

  fun pause(millis: Long) {
    steps += LiveStep.Wait(millis)
  }

  /** Il servizio chiude col codice (1008 credenziali, 1011 quota, …). */
  fun close(code: Int = 1000, reason: String = "") {
    steps += LiveStep.Close(code, reason)
  }

  /** Un messaggio scritto a mano, per i casi che lo script non ha. */
  fun send(message: String) {
    steps += LiveStep.Raw(message)
  }
}

/** Quello che la sessione ha mandato al servizio finto, in ordine. */
class LiveScriptLog {
  private val all: MutableList<JsonObject> = Collections.synchronizedList(mutableListOf())
  internal val version = MutableStateFlow(0)

  val messages: List<JsonObject> get() = synchronized(all) { all.toList() }

  /** I `setup`, uno per apertura: la maniglia di ripresa e' in `sessionResumption.handle`. */
  val setups: List<JsonObject> get() = messages.mapNotNull { it["setup"] as? JsonObject }

  /** Quanti fotogrammi di audio sono arrivati. */
  val audioFrames: Int get() = messages.count { (it["realtimeInput"] as? JsonObject)?.get("audio") != null }

  /** Le risposte agli strumenti (`toolResponse.functionResponses[]`). */
  val toolResponses: List<JsonObject> get() = messages.flatMap { m ->
    ((m["toolResponse"] as? JsonObject)?.get("functionResponses") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
  }

  /** I testi del cliente (`clientContent`). */
  val clientTexts: List<JsonObject> get() = messages.mapNotNull { it["clientContent"] as? JsonObject }

  internal fun add(message: JsonObject) {
    all += message
    version.value++
  }

  internal suspend fun await(from: Int, predicate: (JsonObject) -> Boolean): Int {
    var found = -1
    version.first {
      val list = messages
      found = (from until list.size).firstOrNull { predicate(list[it]) } ?: -1
      found >= 0
    }
    return found
  }
}

/** Il servizio finto che recita uno [LiveScript] sopra un [FakeLiveTransport]. */
internal class LiveScriptServer(private val script: LiveScript, transport: FakeLiveTransport, private val scope: CoroutineScope) {
  private val arrivals = Channel<FakeLiveConnection>(Channel.UNLIMITED)
  private var started = false
  private var current: FakeLiveConnection? = null
  private var handles = 0

  init {
    transport.onConnect = { connection ->
      arrivals.trySend(connection)
      scope.launch {
        while (true) {
          val message = connection.socket.serverReceiveJson() ?: break
          script.log.add(message)
        }
      }
      if (!started) {
        started = true
        scope.launch { run() }
      }
    }
  }

  private suspend fun accept() {
    val connection = arrivals.receive()
    script.log.await(0) { it["setup"] != null && script.log.setups.size > handles }
    connection.socket.serverSend(GeminiLiveMessages.setupComplete())
    connection.socket.serverSend(GeminiLiveMessages.resumption("maniglia-${++handles}"))
    current = connection
  }

  private suspend fun run() {
    accept()
    val steps = script.steps
    for ((index, step) in steps.withIndex()) {
      val socket = current?.socket ?: return
      when (step) {
        LiveStep.AwaitSpeech -> {
          val mark = script.log.messages.size
          script.log.await(mark) { (it["realtimeInput"] as? JsonObject)?.get("audio") != null }
        }
        is LiveStep.Hear -> socket.serverSend(GeminiLiveMessages.inputTranscription(step.text))
        is LiveStep.Say -> {
          if (step.wordTimes) {
            val words = step.text.split(' ').filter { it.isNotEmpty() }
            val each = step.millis / words.size.coerceAtLeast(1)
            words.forEachIndexed { i, w ->
              socket.serverSend(GeminiLiveMessages.outputTranscription((if (i == 0) "" else " ") + w, i * each, (i + 1) * each))
            }
          } else {
            socket.serverSend(GeminiLiveMessages.outputTranscription(step.text))
          }
          var left = step.millis
          while (left > 0) {
            val chunk = minOf(left, 100)
            socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, chunk, 24_000, 0.3)))
            left -= chunk
          }
          socket.serverSend(GeminiLiveMessages.generationComplete())
          if (steps.getOrNull(index + 1) !is LiveStep.InterruptAfter) {
            delay(step.millis)
            socket.serverSend(GeminiLiveMessages.turnComplete())
          }
        }
        is LiveStep.InterruptAfter -> {
          delay(step.millis)
          socket.serverSend(GeminiLiveMessages.interrupted())
          socket.serverSend(GeminiLiveMessages.turnComplete())
        }
        is LiveStep.ToolCall -> {
          val mark = script.log.messages.size
          socket.serverSend(GeminiLiveMessages.toolCall(step.id, step.name, step.args))
          if (step.awaitResponse) {
            script.log.await(mark) { m ->
              ((m["toolResponse"] as? JsonObject)?.get("functionResponses") as? JsonArray).orEmpty()
                .any { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.content == step.id }
            }
          }
        }
        is LiveStep.CancelTools -> socket.serverSend(GeminiLiveMessages.toolCallCancellation(*step.ids.toTypedArray()))
        is LiveStep.GoAway -> socket.serverSend(GeminiLiveMessages.goAway(step.timeLeft))
        LiveStep.Resume -> accept()
        LiveStep.Drop -> {
          socket.drop()
          accept()
        }
        is LiveStep.Usage -> socket.serverSend(GeminiLiveMessages.usage(audioIn = step.audioIn, textIn = step.textIn, audioOut = step.audioOut, textOut = step.textOut))
        is LiveStep.Wait -> delay(step.millis)
        is LiveStep.Close -> socket.serverClose(step.code, step.reason)
        is LiveStep.Raw -> socket.serverSend(step.message)
      }
    }
  }
}

/**
 * P-65a · **Il servizio finto per le prove dell'app.** E' la sessione vera dell'engine (il dialetto di Gemini Live,
 * l'interruzione, gli strumenti, la ripresa, i consumi), passata dal cancello come in produzione, ma il WebSocket e' finto
 * e il servizio dall'altra parte recita [script]. **Niente rete e nessuna chiave vera**: anche il token effimero (se una
 * prova fa rifiutare l'intestazione con `transport.refuse`) viene da [tokens], finto.
 *
 * [freeOnly] e [service] passano davvero da `LiveProviders.availability`: con «Solo modelli gratuiti» acceso e un servizio
 * che non e' Gemini, [open] lancia `LiveOpenException` col motivo del cancello, come `LiveProviders.open`.
 *
 * ```kotlin
 * @Test fun conversazione() = runTest {
 *   val provider = FakeLiveVoiceProvider(liveScript { onUserSpeech { say("Ciao!", millis = 800) } }, testScheduler)
 *   val audio = FakeLiveAudioIo(listOf(frame), clock = liveTestClock(testScheduler))
 *   val session = provider.open(LiveSessionConfig(models = listOf("gemini-4-live"), systemInstruction = "…"), audio) { … }
 *   …
 *   session.close()
 * }
 * ```
 */
class FakeLiveVoiceProvider(
  val script: LiveScript,
  dispatcher: CoroutineDispatcher,
  clock: () -> Long,
  tariffs: LiveTariffBook = LiveTariffBook.BUILT_IN,
  freeOnly: Boolean = false,
  service: ProviderId = ProviderId.GEMINI,
  /** Il token effimero finto; chi vuole provare un rifiuto lancia un `AiError` da qui. */
  val tokens: LiveTokenMinter = LiveTokenMinter { "auth_tokens/finto" },
) : LiveVoiceProvider {
  /** Col tempo virtuale di [scheduler] e l'orologio [liveTestClock]. */
  constructor(
    script: LiveScript,
    scheduler: TestCoroutineScheduler,
    tariffs: LiveTariffBook = LiveTariffBook.BUILT_IN,
    freeOnly: Boolean = false,
    service: ProviderId = ProviderId.GEMINI,
    tokens: LiveTokenMinter = LiveTokenMinter { "auth_tokens/finto" },
  ) : this(script, StandardTestDispatcher(scheduler), liveTestClock(scheduler), tariffs, freeOnly, service, tokens)

  /** Il trasporto finto: le aperture, le intestazioni, i canali. */
  val transport: FakeLiveTransport = FakeLiveTransport()

  init {
    LiveScriptServer(script, transport, CoroutineScope(dispatcher + SupervisorJob()))
  }

  /** Il risultato del cancello: pronto, o chiuso col motivo. */
  val availability: LiveAvailability = LiveProviders.availability(
    provider = service,
    freeOnly = freeOnly,
    key = LiveKey("chiave-finta"),
    tariffs = tariffs,
    options = LiveOptions(transport = transport, dispatcher = dispatcher, clock = clock, tokens = tokens),
  )

  override val provider: ProviderId = service

  override suspend fun open(config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler): LiveSession =
    when (val a = availability) {
      is LiveAvailability.Closed -> throw LiveOpenException(a.reason)
      is LiveAvailability.Ready -> a.provider.open(config, audio, tools)
    }

  override fun toString(): String = "FakeLiveVoiceProvider(${script.steps.size} passi)"
}
