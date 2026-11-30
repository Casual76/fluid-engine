package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Un provider pronto a rispondere, coi modelli con cui lo si vuole usare adesso, uno per livello:
 * [chatModel] risponde, [classifierModel] fa da router (null = la chat fa anche quello),
 * [deepModel] legge documenti e testi lunghi (null = la chat fa anche quello). Il [catalogue], se
 * c'e', dice cosa ogni modello sa prendere in ingresso.
 */
data class ReadyProvider(
  val provider: ChatProvider,
  val chatModel: String,
  val sttModel: String,
  val classifierModel: String?,
  val deepModel: String? = null,
  val catalogue: ModelCatalogue? = null,
) {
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
 * salvate prima dicevano altro. Senza nessun gratuito utilizzabile la domanda non parte e finisce come al tetto del giorno
 * dei gratuiti ([AiError.RateLimited] con `freeModelCap`), mai su un modello a pagamento. La verifica della chiave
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
   * Un involucro attorno a ogni client costruito qui (2.8.0), per la chat come per la verifica:
   * [ReadyProvider.provider] e' quello che torna da qui. Esiste per le build di debug, che ci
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

  suspend fun build(provider: ProviderId, settings: AiSettings): ReadyProvider? = create(provider, settings, freeLimit = true)

  private suspend fun create(provider: ProviderId, settings: AiSettings, freeLimit: Boolean): ReadyProvider? {
    val key = keys.key(provider) ?: return null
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
    val client = decorate(built).let { if (free != null && free.chat == null) NoFreeModels(it, clock) else it }
    return ReadyProvider(
      provider = client,
      chatModel = chat,
      sttModel = settings.sttModel(provider),
      classifierModel = if (free != null) free.router else settings.classifierModel(provider),
      deepModel = if (free != null) free.deep else settings.deepModel(provider),
      catalogue = catalogue,
    )
  }

  /** I provider con chiave verificata, nell'ordine scelto per [kind]. */
  suspend fun ordered(kind: Kind): List<ReadyProvider> {
    val current = settings.current()
    val states = keys.currentStates()
    val order = if (kind == Kind.CHAT) current.chatOrder else current.sttOrder
    return order.filter { states[it]?.verified == true }.mapNotNull { build(it, current) }
  }

  /** Un provider con chiave anche se non ancora verificata: per verificarla. */
  suspend fun forVerification(provider: ProviderId): ChatProvider? = create(provider, settings.current(), freeLimit = false)?.provider
}

/**
 * R6-C2 · «Solo modelli gratuiti» acceso e nessun gratuito utilizzabile nel catalogo: la domanda non parte. Finisce come al
 * tetto del giorno dei gratuiti ([AiError.RateLimited] con `freeModelCap`), con l'attesa fino a mezzanotte UTC, quando
 * OpenRouter rimette il tetto; con un altro servizio verificato l'orchestratore passa a lui, come per un 429. Il catalogo
 * e la trascrizione restano quelli del client vero.
 */
internal class NoFreeModels(private val inner: ChatProvider, private val clock: () -> Long) : ChatProvider by inner {
  override suspend fun complete(request: ChatRequest): ChatTurn = throw capReached()

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow { throw capReached() }

  private fun capReached(): AiError.RateLimited {
    val now = clock()
    val day = 86_400_000L
    return AiError.RateLimited(
      retryAfterSec = ((now / day + 1) * day - now) / 1000.0,
      rateLimit = RateLimitInfo.EMPTY,
      freeModelCap = true,
      message = "Solo modelli gratuiti: nessun modello gratuito disponibile",
      httpCode = null,
      providerMessage = null,
    )
  }
}
