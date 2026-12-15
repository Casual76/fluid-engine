package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiKeyUse
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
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

  /**
   * Costruisce un [ReadyProvider] per [provider] con le [settings] passate dal chiamante.
   * Il controllo di invio confronta lo store al momento di `build()` contro quello attuale e ammette solo
   * `openRouterFallbacks` come sottosequenza ordinata dello store (es. `emptyList()`) e `freeOnly` non meno
   * restrittivo; su `sttModels`, `sttOrder`, `openRouterDataPolicy` e `openRouterRouting` esige corrispondenza stretta.
   */
  suspend fun build(provider: ProviderId, settings: AiSettings): ReadyProvider? {
    val snapshot = keys.snapshot(provider) ?: return null
    return create(provider, settings, snapshot.value, snapshot)
  }

  private suspend fun create(
    provider: ProviderId, settings: AiSettings, key: String, snapshot: AiKeyStore.Snapshot?,
    catalogStore: ModelCatalogStore? = catalogs, catalogClock: () -> Long = clock,
    storeSettings: AiSettings? = null,
  ): ReadyProvider? {
    val freeLimit = snapshot != null
    val storeAtBuild = if (snapshot == null) null else storeSettings ?: this@ProviderFactory.settings.current()
    val billing = snapshot?.billing ?: AiKeyBilling.Unknown
    val raw = catalogStore?.forSelection(provider, snapshot)
    val excluded = if (freeLimit && provider == ProviderId.GEMINI) catalogStore?.excludedChats().orEmpty() else emptySet()
    val usable = if (excluded.isEmpty()) raw else raw?.copy(chat = raw.chat.filterNot { it.id in excluded })
      ?: ModelCatalogue(emptyList(), emptyList())
    val catalogue = if (freeLimit) usable?.availableImages(provider, settings, billing) else usable
    // R6-C2: «Solo modelli gratuiti» nella richiesta, non solo nel piano dello stile.
    val free = if (freeLimit && AiFreeOnly.applies(settings, provider)) AiFreeOnly.limit(settings, catalogue) else null
    val chat = when {
      provider == ProviderId.MISTRAL || catalogue?.chat?.isEmpty() == true -> ""
      provider == ProviderId.GEMINI -> settings.geminiChatIn(catalogue).orEmpty()
      free != null -> free.chat ?: AiDefaults.OPENROUTER_FREE_ROUTER
      else -> settings.chatModel(provider) ?: if (provider == ProviderId.OPENROUTER) AiDefaults.OPENROUTER_CHAT_FALLBACK else return null
    }
    // Anche il client amministrativo deve vedere le attese alla lettura. Resta del tipo concreto
    // per permettere al verificatore di leggere i crediti, senza ammissioni o nuovi turni condivisi.
    val access = CatalogAccess(catalogClock, catalogStore, provider)
    val built: ChatProvider = when (provider) {
      ProviderId.MISTRAL -> MistralProvider(http, key).also { it.catalogAccess = access }
      ProviderId.GROQ -> GroqProvider(http, key).also { it.catalogAccess = access }
      ProviderId.GEMINI -> GeminiProvider(http, key).also { it.catalogAccess = access }
      ProviderId.OPENROUTER -> OpenRouterProvider(
        http = http,
        apiKey = key,
        referer = referer,
        title = appTitle,
        fallbackModels = free?.fallbacks ?: settings.openRouterFallbacks,
        dataPolicy = settings.openRouterDataPolicy,
        routing = settings.openRouterRouting,
      ).also { it.lastCatalogue = raw; it.now = catalogClock; it.catalogAccess = access }
    }
    val requireListedChat = provider == ProviderId.GEMINI && catalogue != null
    val client = decorate(built)
    val guarded = if (snapshot == null) client else {
      val baseline = checkNotNull(storeAtBuild)
      val check = DispatchCheck { kind ->
        val prefs = this@ProviderFactory.settings
        // Prima di qualunque lettura sospendibile. Le stesse revisioni vengono verificate alla consegna.
        val read = SelectionRevision.Read(buildList {
          add(prefs.revisions.common)
          add(prefs.revisions.provider.getValue(provider))
          if (kind == ProviderAttemptKind.TRANSCRIPTION) add(prefs.revisions.voice)
          add(keys.revisions.provider.getValue(provider))
          catalogStore?.let {
            add(it.revisions.getValue(provider))
            if (kind == ProviderAttemptKind.CHAT && provider == ProviderId.GEMINI) add(it.refresh(provider).chatRevision)
          }
          if (built is OpenRouterProvider) add(built.catalogueRevision)
        })
        val current = prefs.current()
        val voiceChanged = kind == ProviderAttemptKind.TRANSCRIPTION && (
          settings.sttModels[provider] != current.sttModels[provider] ||
            baseline.sttModels[provider] != current.sttModels[provider] ||
            settings.sttOrder != current.sttOrder ||
            baseline.sttOrder != current.sttOrder
          )
        val routerChanged = provider == ProviderId.OPENROUTER && (
          settings.openRouterDataPolicy != current.openRouterDataPolicy ||
            baseline.openRouterDataPolicy != current.openRouterDataPolicy ||
            settings.openRouterRouting != current.openRouterRouting ||
            baseline.openRouterRouting != current.openRouterRouting ||
            (kind == ProviderAttemptKind.CHAT && (
              baseline.openRouterFallbacks != current.openRouterFallbacks ||
                !settings.openRouterFallbacks.isOrderedSubsequenceOf(current.openRouterFallbacks)
              ))
          )
        val exclusionsChanged = kind == ProviderAttemptKind.CHAT && provider == ProviderId.GEMINI &&
          excluded != catalogStore?.excludedChats().orEmpty()
        // R38 · P-85: cintura di sicurezza — un chiamante non può aggirare `freeOnly = true` dello store passando `false` a build().
        val freeBypass = !settings.modelStyle.freeOnly && current.modelStyle.freeOnly
        if (baseline.modelStyle.freeOnly != current.modelStyle.freeOnly || freeBypass || voiceChanged || routerChanged || exclusionsChanged ||
          (built is OpenRouterProvider && !sameCatalogue(kind, raw, built.lastCatalogue)) ||
          !sameCatalogue(kind, raw, catalogStore?.forSelection(provider, snapshot)) || !keys.isCurrent(provider, snapshot)) {
          throw ProviderAdmissionDenied("selection_changed", provider)
        }
        read.check()
        read
      }
      val policy = DispatchPolicy(settings, billing, catalogue, check, snapshot.verifiedAt != null, requireListedChat, access)
      if (client is ImageEditProvider) GuardedImageProvider(client, free?.chat != null, clock, policy)
      else FreeOnlyChatProvider(client, free?.chat != null, clock, policy)
    }
    // Anche al primo avvio, prima di reconcile. Un livello nullo usa la chat di ReadyProvider.
    fun level(model: String?) = model?.let(provider::catalogId)?.takeIf {
      chat.isNotEmpty() && (!requireListedChat || catalogue?.chat(it) != null)
    }
    return ReadyProvider(
      provider = guarded,
      chatModel = chat,
      sttModel = TranscriptionModels.select(provider, settings, billing, catalogue),
      classifierModel = if (free != null) free.router else level(settings.classifierModel(provider)),
      deepModel = if (free != null) free.deep else level(settings.deepModel(provider)),
      catalogue = catalogue,
      // R38 · P-31c: lo stato della chiave, per la regola di AiFreeOnly.cost sui lavori lunghi e sulle immagini.
      billing = billing,
    )
  }

  /** I provider con chiave verificata, nell'ordine di [kind]. Per [Kind.STT] servono anche modelli utilizzabili. */
  suspend fun ordered(kind: Kind): List<ReadyProvider> {
    val current = settings.current()
    val order = if (kind == Kind.CHAT) current.chatOrder else current.sttOrder
    val ready = order.mapNotNull { id ->
      if (kind == Kind.CHAT && id == ProviderId.MISTRAL) return@mapNotNull null
      val snapshot = keys.snapshot(id)?.takeIf { it.verifiedAt != null } ?: return@mapNotNull null
      create(id, current, snapshot.value, snapshot, storeSettings = current)
    }
    if (kind == Kind.CHAT) return ready.filter { it.chatModel.isNotEmpty() }
    val voice = ready.filter { it.sttModel != null }
    if (!current.modelStyle.freeOnly) return voice
    return voice.filter {
      TranscriptionModels.cost(it.provider.id, it.billing, it.sttModel!!, it.catalogue) == AiKeyCost.Free
    }.ifEmpty { voice }
  }

  /** Un provider con chiave anche se non ancora verificata: per verificarla. */
  suspend fun forVerification(provider: ProviderId): ChatProvider? {
    val key = keys.key(provider) ?: return null
    return forVerification(provider, key)
  }

  internal suspend fun forVerification(provider: ProviderId, key: String): ChatProvider? =
    create(provider, settings.current(), key, snapshot = null)?.provider

  /** Anche un decoratore deve ricevere già le attese del deposito di chi sta rinnovando. */
  internal suspend fun forVerification(
    provider: ProviderId, key: String, store: ModelCatalogStore, now: () -> Long,
  ): ChatProvider? = create(provider, settings.current(), key, null, store, now)?.provider
}

/** Il catalogo Gemini espone ID canonici. La preferenza G1 può contenere un solo prefisso. */
internal fun ProviderId.catalogId(model: String): String? =
  if (this == ProviderId.GEMINI) ModelCatalog.geminiId(model) else model

private fun ModelCatalogStore.excludedChats() = unavailable.value[ProviderId.GEMINI].orEmpty()

/** Vero se [this] è una sottosequenza ordinata di [allowed] (es. vuota o sottoinsieme nello stesso ordine). */
private fun List<String>.isOrderedSubsequenceOf(allowed: List<String>): Boolean {
  var i = 0
  for (item in allowed) {
    if (i == size) return true
    if (this[i] == item) i++
  }
  return i == size
}

private fun sameCatalogue(kind: ProviderAttemptKind, old: ModelCatalogue?, current: ModelCatalogue?): Boolean = when (kind) {
  ProviderAttemptKind.CHAT -> old?.chat == current?.chat
  ProviderAttemptKind.TRANSCRIPTION -> old?.stt == current?.stt && old?.sttRetryAtMillis == current?.sttRetryAtMillis
  ProviderAttemptKind.IMAGE_EDIT -> old?.image == current?.image && old?.imageRetryAtMillis == current?.imageRetryAtMillis
}

private class DispatchPolicy(
  val settings: AiSettings,
  val billing: AiKeyBilling,
  val catalogue: ModelCatalogue?,
  val check: DispatchCheck,
  val verified: Boolean,
  val requireListedChat: Boolean,
  val access: CatalogAccess,
)

/** Controlla il modello effettivo prima che il provider o il suo decoratore faccia partire la richiesta. */
private open class FreeOnlyChatProvider(
  private val inner: ChatProvider,
  private val hasFreeChat: Boolean,
  private val clock: () -> Long,
  protected val policy: DispatchPolicy,
) : ChatProvider by inner {
  protected val settings get() = policy.settings
  protected val billing get() = policy.billing
  protected val catalogue get() = policy.catalogue

  protected suspend fun <T> guarded(kind: ProviderAttemptKind, block: suspend () -> T): T {
    if (!policy.verified) throw ProviderAdmissionDenied("not_ready", id)
    id.naming { policy.check.validate(kind) }
    return withContext(policy.check) { block() }
  }

  override suspend fun listModels(): ModelCatalogue {
    val latest = policy.access.readCatalog { inner.listModels() }
    return latest.availableImages(id, settings, billing)
  }

  override suspend fun complete(request: ChatRequest): ChatTurn {
    checkModel(request)
    id.naming { policy.check.validate(ProviderAttemptKind.CHAT) }
    return withContext(policy.check) { inner.complete(request) }
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    checkModel(request)
    id.naming { policy.check.validate(ProviderAttemptKind.CHAT) }
    emitAll(inner.stream(request))
  }.flowOn(policy.check)

  private fun checkModel(request: ChatRequest) {
    val target = id.catalogId(request.model) ?: throw ProviderAdmissionDenied("not_ready", id)
    if (catalogue?.chat?.isEmpty() == true || id == ProviderId.MISTRAL ||
      (policy.requireListedChat && catalogue?.chat(target) == null) ||
      (id == ProviderId.GEMINI && ModelCatalog.geminiImage(request.model))) throw ProviderAdmissionDenied("not_ready", id)
    if (!AiFreeOnly.applies(settings, id)) return
    if (request.webSearch) reject("la ricerca web di OpenRouter ha un costo separato")
    if (hasFreeChat && AiFreeOnly.isFree(request.model, catalogue)) return
    reject(if (hasFreeChat) "il modello richiesto non è gratuito" else "nessun modello gratuito disponibile")
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
    val cost = TranscriptionModels.cost(id, billing, options.model, catalogue)
    // P-31c / P-37: ProviderAdmissionDenied estende intenzionalmente CancellationException per impedire failover silenziosi;
    // chi vuole gestire `key_billing` deve intercettare ProviderAdmissionDenied prima di CancellationException.
    if (cost == AiKeyCost.Ask && (settings.modelStyle.freeOnly || options.longJob)) throw ProviderAdmissionDenied("key_billing", id)
    if (settings.modelStyle.freeOnly && cost != AiKeyCost.Free) reject("il modello di trascrizione non risulta gratuito")
    if (cost == AiKeyCost.Unavailable) throw ProviderAdmissionDenied("not_ready", id)
    val model = catalogue?.stt?.singleOrNull { it.id == options.model }
    if (id == ProviderId.OPENROUTER && model != null && options.timestamps > model.timing) {
      throw ProviderAdmissionDenied("timing_unavailable", id)
    }
    return guarded(ProviderAttemptKind.TRANSCRIPTION) { inner.transcribe(audio, mime, options) }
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

private fun imageCost(id: ProviderId, model: String, catalogue: ModelCatalogue?, billing: AiKeyBilling): AiKeyCost {
  val free = if (id == ProviderId.GEMINI) model in AiDefaults.GEMINI_FREE_IMAGES else AiFreeOnly.isFreeImage(model, catalogue)
  return AiFreeOnly.cost(id, billing, AiKeyUse.Image, free)
}

private fun ModelCatalogue.availableImages(id: ProviderId, settings: AiSettings, billing: AiKeyBilling): ModelCatalogue =
  copy(image = if (imageRetryAtMillis != null) emptyList() else image.filter {
    val cost = imageCost(id, it.id, this, billing)
    val usable = id != ProviderId.OPENROUTER || (!ModelCatalog.vectorOnly(it.id) &&
      (!it.imageOnly || it.imageOutputFormat in ModelCatalog.rasterFormats))
    usable && (cost == AiKeyCost.Free || (cost == AiKeyCost.Paid && !settings.modelStyle.freeOnly))
  })

/** Controllo anche sul modello della richiesta, che può essere diverso dalla scelta salvata. */
private class GuardedImageProvider(
  client: ChatProvider,
  hasFreeChat: Boolean,
  clock: () -> Long,
  policy: DispatchPolicy,
) : FreeOnlyChatProvider(client, hasFreeChat, clock, policy), ImageEditProvider {
  private val editor = client as ImageEditProvider

  override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
    val cost = imageCost(id, request.model, catalogue, billing)
    if (cost == AiKeyCost.Unavailable) throw ProviderAdmissionDenied("image_no_model", id)
    if (settings.modelStyle.freeOnly && cost != AiKeyCost.Free) throw ProviderAdmissionDenied("image_free_only", id)
    val info = catalogue?.image?.singleOrNull { it.id == request.model }
    if (catalogue != null && info == null) throw ProviderAdmissionDenied("image_no_model", id)
    val effective = if (info == null || request.imageOnly == info.imageOnly) request else ImageEditRequest(
      request.model, request.bytes, request.mime, request.instruction, request.mask, request.size, info.imageOnly, request.lifecycle,
    )
    return guarded(ProviderAttemptKind.IMAGE_EDIT) { editor.editImage(effective) }
  }
}
