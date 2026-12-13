package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * La chiave dell'utente per la voce dal vivo. **Non si legge da fuori dal modulo**, e il `toString` non la contiene: va
 * solo nell'intestazione della richiesta (o nella richiesta del token effimero), mai nell'indirizzo ne' nei registri.
 */
class LiveKey(value: String) {
  private val value: String = value.trim()

  init {
    require(this.value.isNotEmpty()) { "chiave vuota" }
  }

  internal fun reveal(): String = value

  override fun toString(): String = "LiveKey(***)"
}

/**
 * Come gira il servizio dal vivo. Di serie: il client WebSocket dell'engine, l'ora del telefono, un thread alla volta per
 * sessione (tutto lo stato di una sessione vive su un solo esecutore). Le prove passano un trasporto finto, l'ora e il
 * dispatcher del test.
 *
 * [log] riceve solo stati, codici, durate e nomi dei modelli: mai la chiave, l'audio o il testo.
 */
class LiveOptions(
  val transport: LiveTransport = LiveTransport.Default,
  /** Null: un esecutore seriale sopra `Dispatchers.Default`, uno per sessione. */
  val dispatcher: CoroutineDispatcher? = null,
  val clock: () -> Long = System::currentTimeMillis,
  val log: (String) -> Unit = {},
  /** Quanto aspettare `setupComplete` dopo l'apertura del canale. */
  val setupTimeoutMillis: Long = 15_000,
  /**
   * Le attese prima dei tentativi di riconnessione: tre tentativi, poi `Ended(Network)`. Ogni tentativo (connessione e
   * `setupComplete`) ha al piu' [setupTimeoutMillis]: di serie la fine arriva entro 0,5 + 2 + 5 + 3 × 15 = 52,5 s.
   */
  val reconnectDelaysMillis: List<Long> = listOf(500, 2_000, 5_000),
  /**
   * Chi chiede il token effimero quando Gemini non accetta la chiave nell'intestazione del WebSocket. Null: quello di
   * Gemini (`POST /v1beta/auth_tokens`). Un'app con un suo server che distribuisce i token, o una prova, ne passa un altro.
   */
  tokens: LiveTokenMinter? = null,
) {
  internal var tokens: LiveTokenMinter = tokens ?: GeminiTokenMinter()

  override fun toString(): String = "LiveOptions(transport=$transport, setupTimeoutMillis=$setupTimeoutMillis)"
}

/**
 * P-65a · **Il punto d'ingresso della voce dal vivo**, col cancello dentro. `ProviderFactory` di engine-ai resta com'e':
 * la voce dal vivo e' un modulo a parte, e chi non la usa non la porta.
 *
 * **Il cancello DC-26** (12/12/2026):
 * - con «Solo modelli gratuiti» acceso si apre **solo Gemini Live**, perche' ha un livello gratuito; ogni altro servizio
 *   dal vivo resta chiuso con [LiveRefusal.FreeOnly], e la catena trascrizione → modello → voce coi gratuiti resta
 *   esclusa ([turnChain]);
 * - con l'interruttore spento non c'e' cancello: si apre ogni servizio che ha una voce dal vivo nell'engine (oggi Gemini).
 *
 * Il prezzo e' l'altra condizione: senza un prezzo valido nel listino per il modello che si apre, la sessione non si apre
 * ([LiveRefusal.NoPrice]); l'avviso sulla privacy o il costo li sceglie [LiveCosts.notice].
 */
object LiveProviders {
  /** I servizi che hanno una voce dal vivo nell'engine. */
  val LIVE: Set<ProviderId> = setOf(ProviderId.GEMINI)

  /** Il cancello, da solo: null = aperto; altrimenti il motivo da dire sul tasto spento. */
  fun gate(provider: ProviderId, freeOnly: Boolean): LiveRefusal? = when {
    freeOnly && provider != ProviderId.GEMINI -> LiveRefusal.FreeOnly(provider)
    provider !in LIVE -> LiveRefusal.NotLive(provider)
    else -> null
  }

  /** Le mani libere a turni (la catena del § 2.2): coi gratuiti no (DC-17, confermata da DC-26). */
  fun turnChain(freeOnly: Boolean): LiveRefusal? = if (freeOnly) LiveRefusal.FreeOnlyChain else null

  /**
   * Il servizio dal vivo di [provider], dopo il cancello: [LiveAvailability.Ready] con un [LiveVoiceProvider] da aprire,
   * o [LiveAvailability.Closed] col motivo. Non apre niente e non usa la rete.
   */
  fun availability(
    provider: ProviderId,
    freeOnly: Boolean,
    key: LiveKey?,
    tariffs: LiveTariffBook,
    options: LiveOptions = LiveOptions(),
  ): LiveAvailability {
    gate(provider, freeOnly)?.let { return LiveAvailability.Closed(it) }
    if (key == null) return LiveAvailability.Closed(LiveRefusal.NoKey)
    return LiveAvailability.Ready(GeminiLiveProvider(key, tariffs, options))
  }

  /**
   * Il cancello, il listino e l'apertura in una chiamata.
   *
   * @throws LiveOpenException col motivo: il cancello, la chiave, il prezzo, l'audio o il servizio.
   */
  suspend fun open(
    provider: ProviderId,
    freeOnly: Boolean,
    key: LiveKey?,
    tariffs: LiveTariffBook,
    config: LiveSessionConfig,
    audio: LiveAudioIo,
    tools: LiveToolHandler,
    options: LiveOptions = LiveOptions(),
  ): LiveSession = when (val a = availability(provider, freeOnly, key, tariffs, options)) {
    is LiveAvailability.Closed -> throw LiveOpenException(a.reason)
    is LiveAvailability.Ready -> a.provider.open(config, audio, tools)
  }

  /** Il prezzo per il tasto: null se [model] ha un prezzo valido adesso, altrimenti [LiveRefusal.NoPrice]. */
  fun price(model: String, tariffs: LiveTariffBook, nowMillis: Long = System.currentTimeMillis()): LiveRefusal? =
    if (tariffs.valid(model, nowMillis) != null) null else LiveRefusal.NoPrice(model)
}

/** Gli strumenti dal vivo con la conferma col tocco. */
object LiveTools {
  /**
   * Una risposta [LiveToolReply.AwaitingTap] sopra il cancello delle conferme dell'app ([AiConfirmationGate]): la card
   * compare (`gate.current`), e [action] parte **solo** al tocco su Conferma. Un no o il tempo scaduto danno al modello un
   * esito che dice di non averlo fatto. [scope] e' quello della sessione dell'app: chiuderlo ferma l'attesa. Il tocco si
   * segnala a parte ([LiveToolReply.AwaitingTap.tapped]): la finestra della conferma copre l'attesa del tocco, non la
   * durata dell'azione, e un'azione confermata non viene mai interrotta dalla sessione.
   */
  fun awaitingTap(
    gate: AiConfirmationGate,
    prompt: ConfirmationText,
    scope: CoroutineScope,
    action: suspend () -> ToolOutput,
  ): LiveToolReply.AwaitingTap {
    val tapped = CompletableDeferred<Boolean>()
    val outcome = scope.async {
      when (gate.ask(prompt.title, prompt.detail)) {
        ConfirmationOutcome.CONFIRMED -> {
          tapped.complete(true)
          action()
        }
        ConfirmationOutcome.REJECTED -> {
          tapped.complete(false)
          notDone("not_confirmed", "l'utente non ha confermato: non fatto")
        }
        ConfirmationOutcome.TIMEOUT -> {
          tapped.complete(false)
          notDone("confirmation_timeout", "nessun tocco in tempo: ho lasciato perdere, non fatto")
        }
      }
    }
    outcome.invokeOnCompletion { tapped.complete(false) } // annullato prima del tocco: nessun tocco
    return LiveToolReply.AwaitingTap(prompt, outcome, tapped)
  }

  internal fun notDone(code: String, text: String): ToolOutput =
    ToolOutput(text, result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError(code, text)))
}

/**
 * Chi chiede un token effimero per il WebSocket. La chiave ([LiveKey]) non si legge da fuori dal modulo: un richiedente
 * dell'app (un server suo, una prova) restituisce un token senza vederla.
 */
fun interface LiveTokenMinter {
  suspend fun mint(key: LiveKey): String
}

/**
 * Il token effimero di Gemini (`POST /v1beta/auth_tokens`, con la chiave nell'intestazione `x-goog-api-key`): una sola
 * sessione (`uses: 1`), da aprire entro un minuto, valido 30 minuti. La sessione lo tiene e lo riusa per le riprese con la
 * maniglia (la documentazione lo permette anche con `uses: 1`) finche' ha meno di 25 minuti; una sessione nuova ne chiede
 * sempre uno nuovo. Si chiede
 * solo se il WebSocket non accetta la chiave nell'intestazione: il token poi viaggia in `Authorization: Token …`, mai
 * nell'indirizzo.
 */
internal class GeminiTokenMinter(
  private val http: AiHttp = AiHttp(userAgent = "FluidEngine-AiLive"),
  private val url: String = "https://generativelanguage.googleapis.com/v1beta/auth_tokens",
  private val clock: () -> Long = System::currentTimeMillis,
) : LiveTokenMinter {
  override suspend fun mint(key: LiveKey): String {
    val now = clock()
    val body = buildJsonObject {
      put("uses", 1)
      put("expireTime", Instant.ofEpochMilli(now + 30 * 60_000L).toString())
      put("newSessionExpireTime", Instant.ofEpochMilli(now + 60_000L).toString())
    }
    val response = http.postJson(url, mapOf("x-goog-api-key" to key.reveal()), body)
    return response.body["name"].string()?.takeIf { it.isNotBlank() }
      ?: throw dev.antigravity.fluidengine.ai.net.AiError.Parse("token effimero senza nome")
  }

  override fun toString(): String = "GeminiTokenMinter"
}
