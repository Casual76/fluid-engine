package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * Un provider pronto a rispondere, coi modelli con cui lo si vuole usare adesso, uno per livello:
 * [chatModel] risponde, [classifierModel] fa da router (null = la chat fa anche quello),
 * [deepModel] legge documenti e testi lunghi (null = la chat fa anche quello). Il [catalogue], se
 * c'e', dice cosa ogni modello sa prendere in ingresso. [sttModel] è null senza una trascrizione utilizzabile.
 *
 * R38 · P-31c: [billing] e' lo stato della fatturazione della chiave ([AiKeyBilling], detto in «Chiavi»), che chi sceglie il
 * servizio di un lavoro lungo o di un'immagine passa ad [AiFreeOnly.cost]. Di serie [AiKeyBilling.Unknown].
 */
data class ReadyProvider(
  val provider: ChatProvider,
  val chatModel: String,
  val sttModel: String?,
  val classifierModel: String?,
  val deepModel: String? = null,
  val catalogue: ModelCatalogue? = null,
  val billing: AiKeyBilling = AiKeyBilling.Unknown,
) {
  /** La firma della R37, senza [billing]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    provider: ChatProvider,
    chatModel: String,
    sttModel: String?,
    classifierModel: String?,
    deepModel: String? = null,
    catalogue: ModelCatalogue? = null,
  ) : this(provider, chatModel, sttModel, classifierModel, deepModel, catalogue, AiKeyBilling.Unknown)

  /** La `copy` della R37, senza [billing] (che resta quello di questo provider): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    provider: ChatProvider = this.provider,
    chatModel: String = this.chatModel,
    sttModel: String? = this.sttModel,
    classifierModel: String? = this.classifierModel,
    deepModel: String? = this.deepModel,
    catalogue: ModelCatalogue? = this.catalogue,
  ): ReadyProvider = ReadyProvider(provider, chatModel, sttModel, classifierModel, deepModel, catalogue, billing)

  fun model(tier: ModelTier): String = when (tier) {
    ModelTier.ROUTER -> classifierModel ?: chatModel
    ModelTier.CHAT -> chatModel
    ModelTier.DEEP -> deepModel ?: chatModel
  }

  fun capabilities(model: String): ModelCapabilities = ProviderCapabilities.of(provider.id, model, catalogue)
}

/**
 * Costruisce i provider per ogni domanda leggendo le chiavi dal loro deposito: una chiave cambiata
 * nelle impostazioni vale alla domanda dopo, senza riavvii. L'ordine e' quello dell'utente,
 * filtrato sui provider che hanno una chiave verificata.
 *
 * **«Solo modelli gratuiti»** (R6-C2) vale qui, a ogni domanda: su OpenRouter con l'interruttore acceso la chat, il modello
 * delle domande difficili, quello dietro le quinte e le riserve sono solo gratuiti ([AiFreeOnly]), anche se le scelte
 * salvate prima dicevano altro. Per la voce serve un modello STT gratuito nel catalogo. Senza nessun gratuito utilizzabile la domanda non parte e finisce come al tetto del giorno
 * dei gratuiti ([AiError.RateLimited] con `freeModelCap`). F8.122: prima dell'invio si controlla anche il modello effettivo
 * della richiesta, che l'app può aver cambiato dopo la costruzione del provider. La ricerca web è a pagamento
 * anche con un modello gratuito, quindi viene rifiutata. La verifica della chiave
 * ([forVerification]) usa il client vero, senza limite: legge il catalogo e i crediti, non fa domande.
 */
class ProviderFactory(
  private val http: AiHttp,
  private val keys: AiKeyStore,
  private val settings: AiSettingsStore,
  private val referer: String,
  private val appTitle: String,
  /** I cataloghi salvati, per sapere cosa vede e cosa legge ogni modello; opzionale. */
  private val catalogs: ModelCatalogStore? = null,
  /**
   * Un involucro attorno a ogni client costruito qui (2.8.0), per la chat come per la verifica.
   * Nella chat il limite dei gratuiti si controlla prima di passare all'involucro. Esiste per le build di debug, che ci
   * mettono un iniettore di guasti (un 400 `tool_use_failed`, un 404 da modello ritirato, un 413,
   * un 429, uno stream che tace) per vedere sul telefono vero il failover e il foglio "Dettagli"
   * senza aspettare che un provider sbagli davvero. Il default non cambia niente. Un involucro
   * nasconde il tipo concreto: con lui attivo `AiKeyVerifier` non legge i crediti di OpenRouter
   * (`keyInfo` resta vuoto), e va bene cosi' per una build di prova.
   */
  private val decorate: (ChatProvider) -> ChatProvider = { it },
  /** L'ora, per dire quando riparte il tetto dei gratuiti (R6-C2): a mezzanotte UTC, come fa OpenRouter. */
  private val clock: () -> Long = System::currentTimeMillis,
) {

  enum class Kind { CHAT, STT }

  suspend fun build(provider: ProviderId, settings: AiSettings): ReadyProvider? {
    val key = keys.key(provider) ?: return null
    return create(provider, settings, key, freeLimit = true)
  }

  private suspend fun create(provider: ProviderId, settings: AiSettings, key: String, freeLimit: Boolean): ReadyProvider? {
    val catalogue = catalogs?.load(provider)
    // R6-C2: «Solo modelli gratuiti» nella richiesta, non solo nel piano dello stile.
    val free = if (freeLimit && AiFreeOnly.applies(settings, provider)) AiFreeOnly.limit(settings, catalogue) else null
    val chat = when {
      free != null -> free.chat ?: AiDefaults.OPENROUTER_FREE_ROUTER
      else -> settings.chatModel(provider) ?: if (provider == ProviderId.OPENROUTER) AiDefaults.OPENROUTER_CHAT_FALLBACK else return null
    }
    val built: ChatProvider = when (provider) {
      ProviderId.GROQ -> GroqProvider(http, key)
      ProviderId.GEMINI -> GeminiProvider(http, key)
      ProviderId.OPENROUTER -> OpenRouterProvider(
        http = http,
        apiKey = key,
        referer = referer,
        title = appTitle,
        fallbackModels = free?.fallbacks ?: settings.openRouterFallbacks,
        dataPolicy = settings.openRouterDataPolicy,
        routing = settings.openRouterRouting,
      )
    }
    val client = decorate(built)
    val guarded = if (free != null) FreeOnlyChatProvider(client, catalogue, free.chat != null, clock) else client
    return ReadyProvider(
      provider = guarded,
      chatModel = chat,
      sttModel = if (free != null) free.stt else settings.sttModel(provider),
      classifierModel = if (free != null) free.router else settings.classifierModel(provider),
      deepModel = if (free != null) free.deep else settings.deepModel(provider),
      catalogue = catalogue,
      // R38 · P-31c: lo stato della chiave, per la regola di AiFreeOnly.cost sui lavori lunghi e sulle immagini.
      billing = keys.billing(provider),
    )
  }

  /** I provider con chiave verificata, nell'ordine di [kind]. Per [Kind.STT] servono anche modelli utilizzabili. */
  suspend fun ordered(kind: Kind): List<ReadyProvider> {
    val current = settings.current()
    val states = keys.currentStates()
    val order = if (kind == Kind.CHAT) current.chatOrder else current.sttOrder
    return order.filter { states[it]?.verified == true }
      .mapNotNull { build(it, current) }
      .filter { kind != Kind.STT || it.sttModel != null }
  }

  /** Un provider con chiave anche se non ancora verificata: per verificarla. */
  suspend fun forVerification(provider: ProviderId): ChatProvider? {
    val key = keys.key(provider) ?: return null
    return forVerification(provider, key)
  }

  internal suspend fun forVerification(provider: ProviderId, key: String): ChatProvider? =
    create(provider, settings.current(), key, freeLimit = false)?.provider
}

/** Controlla il modello effettivo prima che il provider o il suo decoratore faccia partire la richiesta. */
private class FreeOnlyChatProvider(
  private val inner: ChatProvider,
  private val catalogue: ModelCatalogue?,
  private val hasFreeChat: Boolean,
  private val clock: () -> Long,
) : ChatProvider by inner {
  override suspend fun complete(request: ChatRequest): ChatTurn {
    checkModel(request)
    return inner.complete(request)
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    checkModel(request)
    emitAll(inner.stream(request))
  }

  private fun checkModel(request: ChatRequest) {
    if (request.webSearch) reject("la ricerca web di OpenRouter ha un costo separato")
    if (hasFreeChat && AiFreeOnly.isFree(request.model, catalogue)) return
    reject(if (hasFreeChat) "il modello richiesto non è gratuito" else "nessun modello gratuito disponibile")
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
    if (!AiFreeOnly.isFreeStt(options.model, catalogue)) reject("il modello di trascrizione non risulta gratuito")
    return inner.transcribe(audio, mime, options)
  }

  private fun reject(reason: String): Nothing {
    val now = clock()
    val day = 86_400_000L
    throw AiError.RateLimited(
      retryAfterSec = ((now / day + 1) * day - now) / 1000.0,
      rateLimit = RateLimitInfo.EMPTY,
      freeModelCap = true,
      message = "Solo modelli gratuiti: $reason",
      httpCode = null,
      providerMessage = null,
    )
  }
}
