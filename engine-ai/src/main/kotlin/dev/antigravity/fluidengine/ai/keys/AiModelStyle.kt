package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenRouterCatalog
import dev.antigravity.fluidengine.ai.provider.ProviderCapabilities
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TierDefaults
import dev.antigravity.fluidengine.ai.provider.catalogId

/**
 * Lo stile di Aria (4.0, F9.12; scelta di Alessio del 29/11, strada B): **decide i modelli di tutti i compiti** di un servizio,
 * cosi' la persona sceglie con parole sue invece che fra nomi di modelli.
 *
 * - [FAST], «Svelta»: risponde subito, per le domande brevi; un modello piccolo e veloce per conversare, quello di serie
 *   per le domande difficili, ragionamento basso.
 * - [BALANCED], «Equilibrata»: i modelli di serie dell'engine, gli stessi che sceglie la verifica della chiave
 *   ([AiKeyVerifier.reconcile]); ragionamento medio. Chi non ha mai scelto e' qui.
 * - [ACCURATE], «Accurata»: il modello piu' capace del servizio per tutto, ragionamento alto. Piu' lenta, e con alcuni
 *   servizi costa.
 *
 * Un servizio per tutti i compiti (domanda 3): lo stile sceglie fra i modelli di un servizio solo. Le domande difficili,
 * le foto e i documenti restano un compito solo, il livello profondo (domanda 2).
 */
enum class AiModelStyle { FAST, BALANCED, ACCURATE }

/**
 * La scelta della persona (4.0, F9.12): lo stile e le due domande della scelta guidata.
 *
 * @param freeOnly «Solo modelli gratuiti»: su OpenRouter si sceglie solo fra i `:free` (e il router dei gratuiti). Groq e
 *   Gemini sono gratuiti fino al tetto del giorno della chiave, e non cambiano. Dalla R6-C2 vale anche nella richiesta, per
 *   ogni compito e per le riserve ([AiFreeOnly]): un modello a pagamento non parte mai.
 * @param mediaOften «Mando spesso foto e documenti»: il modello delle domande difficili deve vedere le immagini.
 * @param chosenAtMillis quando la persona ha scelto (la scelta guidata o lo stile nelle impostazioni); null = mai, i modelli
 *   sono quelli scelti da Aria. Dice all'app a chi proporre la scelta.
 * @param tipShown il consiglio in chat («Vuoi sceglierne uno fisso?») e' gia' comparso: si mostra una volta sola.
 */
data class AiModelStyleChoice(
  val style: AiModelStyle = AiModelStyle.BALANCED,
  val freeOnly: Boolean = true,
  val mediaOften: Boolean = false,
  val chosenAtMillis: Long? = null,
  val tipShown: Boolean = false,
) {
  /** La persona ha scelto almeno una volta. */
  val chosen: Boolean get() = chosenAtMillis != null
}

/**
 * I modelli di uno stile su un servizio. [deep] e' il modello delle domande difficili, delle foto e dei documenti (uguale a
 * [chat] quando la chat fa anche quello); [router] quello «dietro le quinte» (capire cosa serve, riassumere): sempre
 * l'automatico del servizio. Null dove non c'e' un catalogo da cui scegliere (OpenRouter prima della verifica) e, con «Solo
 * modelli gratuiti», dove il catalogo non ha un gratuito utilizzabile (R6-C2: mai il ripiego a pagamento).
 */
data class AiModelPlan(val chat: String?, val deep: String?, val router: String?, val thinking: ThinkingLevel)

/**
 * R6-C2b · Un modello scelto a mano che non rispetta più la scelta (Alessio, 30/11: in «Su misura» «Solo modelli gratuiti» e
 * «Mando spesso foto e documenti» tengono i modelli della persona e cambiano solo questi). [tier] il compito, [from] il
 * modello di prima, [to] quello che lo sostituisce, [reason] perché.
 */
data class AiModelFix(val tier: ModelTier, val from: String, val to: String, val reason: Reason) {
  enum class Reason {
    /** Era a pagamento e «Solo modelli gratuiti» è acceso. */
    Paid,

    /** Le domande difficili non vedevano le foto e «Mando spesso foto e documenti» è acceso. */
    NoImages,
  }
}

/** Le regole degli stili (4.0, F9.12): pure, provate in `AiModelStylesTest`. */
object AiModelStyles {

  /** Su OpenRouter, il gratuito svelto che si preferisce per «Svelta» (3 miliardi di parametri attivi). */
  const val OPENROUTER_FAST = "nvidia/nemotron-3.5-lightning:free"

  /** Su Groq, il modello piu' capace per «Accurata» quando c'e'. */
  const val GROQ_ACCURATE = "openai/gpt-oss-120b"

  private val smallHints = listOf("instant", "8b", "mini", "nano", "lite", "1b", "3b")

  /** Il ragionamento di uno stile. */
  fun thinking(style: AiModelStyle): ThinkingLevel = when (style) {
    AiModelStyle.FAST -> ThinkingLevel.LOW
    AiModelStyle.BALANCED -> ThinkingLevel.MEDIUM
    AiModelStyle.ACCURATE -> ThinkingLevel.HIGH
  }

  /** Il modello vede le immagini: dal catalogo, o dal nome. */
  fun sees(provider: ProviderId, model: ModelInfo): Boolean =
    model.supportsVision || ProviderCapabilities.guess(provider, model.id).vision

  /** [model] vede le immagini: dal catalogo se c'è, se no dal nome. */
  private fun sees(provider: ProviderId, catalogue: ModelCatalogue?, model: String): Boolean =
    catalogue?.chat?.firstOrNull { it.id == model }?.let { sees(provider, it) } ?: ProviderCapabilities.guess(provider, model).vision

  /**
   * R6-C2b · «Su misura» (i modelli scelti a mano) con la scelta nuova [choice]: i compiti di [provider] che non la rispettano
   * più, e chi li sostituisce. Tutti gli altri restano come la persona li ha scelti.
   *
   * - Con «Solo modelli gratuiti» (su OpenRouter, l'unico con modelli a pagamento accanto ai gratuiti) una chat, un modello
   *   delle domande difficili o uno dietro le quinte **a pagamento** lascia il posto a quello gratuito del piano dello stile.
   * - Con «Mando spesso foto e documenti» il modello delle domande difficili (o la chat, se fa anche quelle) che **non vede le
   *   foto** lascia il posto al migliore che le vede (quello del piano).
   *
   * Senza un sostituto che rispetti la scelta il compito resta com'è (per i costi vale comunque il limite della richiesta,
   * [AiFreeOnly]). Senza catalogo niente: non si sa cosa costa né cosa vede. Il ragionamento non cambia.
   */
  fun customFixes(provider: ProviderId, catalogue: ModelCatalogue?, settings: AiSettings, choice: AiModelStyleChoice): List<AiModelFix> {
    catalogue ?: return emptyList()
    val plan = plan(provider, catalogue, choice)
    val freeLimit = choice.freeOnly && provider == ProviderId.OPENROUTER
    fun free(id: String): Boolean = !freeLimit || AiFreeOnly.isFree(id, catalogue)
    fun seeing(id: String): Boolean = !choice.mediaOften || sees(provider, catalogue, id)
    val fixes = ArrayList<AiModelFix>()
    val chat = settings.chatModel(provider)
    var chatNow = chat
    if (chat != null && !free(chat)) {
      plan.chat?.takeIf { it != chat && free(it) }?.let { fixes += AiModelFix(ModelTier.CHAT, chat, it, AiModelFix.Reason.Paid); chatNow = it }
    }
    // Le domande difficili: quelle scelte, o la chat che fa anche loro.
    val deep = settings.deepModel(provider) ?: chatNow
    if (deep != null && (!free(deep) || !seeing(deep))) {
      val reason = if (!free(deep)) AiModelFix.Reason.Paid else AiModelFix.Reason.NoImages
      (plan.deep ?: plan.chat)?.takeIf { it != deep && free(it) && seeing(it) }?.let { fixes += AiModelFix(ModelTier.DEEP, deep, it, reason) }
    }
    // Dietro le quinte: solo uno scelto (l'automatico non e' una scelta della persona).
    val router = settings.classifierModels[provider]
    if (router != null && !free(router)) {
      plan.router?.takeIf { it != router && free(it) }?.let { fixes += AiModelFix(ModelTier.ROUTER, router, it, AiModelFix.Reason.Paid) }
    }
    return fixes
  }

  /** I modelli fra cui uno stile sceglie: con gli strumenti, non da evitare, e su OpenRouter con «solo gratuiti» i `:free`. */
  fun candidates(provider: ProviderId, catalogue: ModelCatalogue?, freeOnly: Boolean): List<ModelInfo>? =
    catalogue?.chat?.filter { it.supportsTools && !AiDefaults.avoided(it.id) && (!freeOnly || provider != ProviderId.OPENROUTER || it.free) }

  /** Il piano di [choice] (lo stile e le due domande) su [provider], dal suo catalogo. */
  fun plan(provider: ProviderId, catalogue: ModelCatalogue?, choice: AiModelStyleChoice): AiModelPlan {
    val usable = candidates(provider, catalogue, choice.freeOnly)
    val ids = usable?.map { it.id }
    fun has(id: String?): Boolean = id != null && (ids == null || id in ids)
    // R6-C2: con «Solo modelli gratuiti» il flash a pagamento di ripiego non e' una scelta (il catalogo intero lo ha).
    val balancedChat = balancedChat(provider, catalogue, usable, paidFallback = !choice.freeOnly)
    val balancedDeep = usable?.let { TierDefaults.pickDeep(provider, ModelCatalogue(it, emptyList()), balancedChat)?.id } ?: balancedChat
    val (chat, deep) = when (choice.style) {
      AiModelStyle.BALANCED -> balancedChat to balancedDeep
      AiModelStyle.FAST -> {
        val fast = when (provider) {
          ProviderId.MISTRAL -> null
          ProviderId.GROQ -> AiDefaults.GROQ_CLASSIFIER.takeIf { has(it) && ids != null }
          ProviderId.GEMINI -> ids?.let { AiDefaults.latestGemini(it, "flash-lite") }
          ProviderId.OPENROUTER -> OPENROUTER_FAST.takeIf { has(it) && ids != null }
        } ?: balancedChat
        fast to (balancedChat.takeIf { it != fast } ?: balancedDeep)
      }
      AiModelStyle.ACCURATE -> {
        val best = when (provider) {
          ProviderId.MISTRAL -> null
          ProviderId.GROQ -> GROQ_ACCURATE.takeIf { has(it) && ids != null } ?: balancedDeep
          ProviderId.GEMINI -> ids?.let { AiDefaults.latestGemini(it, "pro") } ?: balancedDeep
          ProviderId.OPENROUTER -> AiDefaults.OPENROUTER_DEEP_PREFERRED.firstOrNull { has(it) && ids != null }
            ?: usable?.maxWithOrNull(compareBy<ModelInfo> { TierDefaults.score(provider, it) }.thenByDescending { it.contextWindow ?: 0 })?.id
            ?: balancedDeep
        }
        best to best
      }
    }
    val seeing = if (choice.mediaOften && usable != null) seeingDeep(provider, usable, deep ?: chat) else deep
    return AiModelPlan(chat, seeing ?: chat, balancedRouter(provider, catalogue, chat), thinking(choice.style))
  }

  /**
   * Lo stile che i modelli salvati di [provider] seguono ancora: prima quello scelto, poi gli altri; null = «Su misura» (la
   * persona ha cambiato un compito a mano, o il catalogo e' cambiato). Contano la chat e le domande difficili: «dietro le
   * quinte» ha il suo «Automatico».
   */
  fun current(settings: AiSettings, provider: ProviderId, catalogue: ModelCatalogue?): AiModelStyle? {
    val choice = settings.modelStyle
    val order = listOf(choice.style) + AiModelStyle.entries.filter { it != choice.style }
    return order.firstOrNull { style -> matches(settings, provider, catalogue, choice.copy(style = style)) }
  }

  /** I modelli salvati di [provider] sono quelli del piano di [choice]. */
  fun matches(settings: AiSettings, provider: ProviderId, catalogue: ModelCatalogue?, choice: AiModelStyleChoice): Boolean {
    val plan = plan(provider, catalogue, choice)
    val chat = settings.chatModel(provider)?.let(provider::catalogId)
    return chat == plan.chat && (settings.deepModel(provider)?.let(provider::catalogId) ?: chat) == (plan.deep ?: plan.chat)
  }

  /** Destinazione della scelta Automatica, anche con una chat personalizzata. */
  fun automaticRouter(settings: AiSettings, provider: ProviderId, catalogue: ModelCatalogue?): String? =
    balancedRouter(provider, catalogue, if (provider == ProviderId.GEMINI) settings.geminiChatIn(catalogue) else null)

  /** Per Gemini conta la provenienza della scelta, anche quando il modello manuale coincide con l'automatico. */
  fun routerIsAutomatic(settings: AiSettings, provider: ProviderId, catalogue: ModelCatalogue?): Boolean {
    if (provider == ProviderId.GEMINI) {
      return settings.classifierModels[provider].isNullOrBlank() || settings.geminiRouterAutomatic == true
    }
    val automatic = automaticRouter(settings, provider, catalogue)
    return automatic == null || settings.classifierModel(provider) == automatic
  }

  /**
   * Fino a tre modelli consigliati per un compito ([tier]) su [provider], in ordine: quelli che gli stili scelgono per quel
   * compito, poi i migliori del catalogo. Per il foglio «Per conversare», «Per le domande difficili».
   */
  fun recommended(provider: ProviderId, catalogue: ModelCatalogue?, tier: ModelTier, choice: AiModelStyleChoice, limit: Int = 3): List<ModelInfo> {
    val usable = candidates(provider, catalogue, choice.freeOnly) ?: return emptyList()
    val plans = AiModelStyle.entries.map { plan(provider, catalogue, choice.copy(style = it)) }
    val picked = when (tier) {
      ModelTier.CHAT -> listOf(plans[1].chat, plans[0].chat, plans[2].chat)
      ModelTier.DEEP -> listOf(plans[1].deep, plans[2].deep, seeingDeep(provider, usable, null))
      ModelTier.ROUTER -> listOf(plans[1].router)
    }
    val byScore = usable.sortedWith(compareByDescending<ModelInfo> { TierDefaults.score(provider, it) }.thenByDescending { it.contextWindow ?: 0 })
    return (picked.mapNotNull { id -> usable.firstOrNull { it.id == id } } + byScore).distinctBy { it.id }.take(limit)
  }

  /**
   * La chat «Equilibrata»: la stessa scelta della verifica della chiave ([AiKeyVerifier.reconcile]). Su OpenRouter, senza
   * gratuiti utilizzabili, il flash a pagamento [AiDefaults.OPENROUTER_CHAT_FALLBACK] solo se [paidFallback].
   */
  private fun balancedChat(provider: ProviderId, catalogue: ModelCatalogue?, usable: List<ModelInfo>?, paidFallback: Boolean): String? {
    if (usable == null) return AiDefaults.chatModel(provider)
    val ids = usable.map { it.id }
    return when (provider) {
      ProviderId.MISTRAL -> null
      ProviderId.GROQ -> AiDefaults.GROQ_CHAT.takeIf { it in ids }
        ?: usable.maxWithOrNull(compareBy<ModelInfo>({ !isSmall(it.id) }, { it.supportsReasoning }, { it.contextWindow ?: 0 }).thenByDescending { it.id })?.id
      ProviderId.GEMINI -> ModelCatalog.geminiChat(ModelCatalogue(usable, emptyList()))
      ProviderId.OPENROUTER -> AiDefaults.OPENROUTER_CHAT_PREFERRED.firstOrNull { id -> usable.any { it.id == id && it.free } }
        ?: OpenRouterCatalog.pickDefaultFree(ModelCatalogue(usable, emptyList()))?.id
        ?: catalogue?.chat?.firstOrNull { it.id == AiDefaults.OPENROUTER_CHAT_FALLBACK }?.id?.takeIf { paidFallback }
        ?: usable.firstOrNull()?.id
    }
  }

  /** Il router automatico: lo stesso della verifica della chiave. */
  private fun balancedRouter(provider: ProviderId, catalogue: ModelCatalogue?, chat: String?): String? {
    val ids = catalogue?.chat?.map { it.id }
    return when (provider) {
      ProviderId.MISTRAL -> null
      ProviderId.GROQ -> AiDefaults.GROQ_CLASSIFIER
      ProviderId.GEMINI -> AiDefaults.GEMINI_CLASSIFIER.takeIf { ids == null || it in ids } ?: chat
      ProviderId.OPENROUTER -> ids?.let { AiDefaults.OPENROUTER_CLASSIFIER_PREFERRED.firstOrNull { id -> id in it } }
    }
  }

  /** Il modello delle domande difficili quando servono le immagini: [current] se le vede, se no il migliore che le vede. */
  private fun seeingDeep(provider: ProviderId, usable: List<ModelInfo>, current: String?): String? {
    val now = usable.firstOrNull { it.id == current }
    if (now != null && sees(provider, now)) return current
    return usable.filter { sees(provider, it) }
      .maxWithOrNull(compareBy<ModelInfo> { TierDefaults.score(provider, it) }.thenByDescending { it.contextWindow ?: 0 })?.id ?: current
  }

  private fun isSmall(id: String): Boolean = smallHints.any { it in id.lowercase() }
}

/**
 * «Solo modelli gratuiti» quando si costruisce la richiesta (R6-C2, review R6 W2 Sol 1). L'interruttore promette «Niente
 * costi», e scegliere fra i gratuiti nel piano non bastava: una chat, un modello delle domande difficili, uno «dietro le
 * quinte» o una riserva a pagamento **salvati prima** restavano nella richiesta, e le riserve OpenRouter le prova da solo
 * quando il gratuito e' al limite. Qui il limite vale per tutti, e lo applica `ProviderFactory` a ogni domanda:
 *
 * - un modello salvato che non e' gratuito lascia il posto a quello del piano dello stile, se e' gratuito; per le domande
 *   difficili e il router, se il piano non ne ha uno gratuito, fa la chat (null);
 * - le riserve a pagamento restano salvate (spento l'interruttore tornano) ma non partono;
 * - senza un catalogo (prima della verifica) la chat di serie e' il router dei gratuiti, non il flash a pagamento;
 * - con un catalogo senza nessun gratuito utilizzabile [Models.chat] e' null: la domanda non parte e finisce come al tetto
 *   del giorno dei gratuiti, quello che l'interruttore dice («Aria lo dice e aspetta domani»).
 *
 * Solo OpenRouter: Groq e Gemini sono gratuiti fino al tetto del giorno della chiave, e l'interruttore non li cambia.
 *
 * R38 · P-31c: per i lavori lunghi e le immagini conta anche **lo stato della chiave** Gemini o Groq ([AiKeyBilling], in
 * «Chiavi»), letto con una regola sola: [countsAsPaid], [cost] e [admits]. Le domande di Aria seguono la regola di prima.
 */
object AiFreeOnly {

  /** I modelli di una richiesta su OpenRouter con l'interruttore acceso; [chat] null = nessun gratuito utilizzabile. */
  data class Models @JvmOverloads constructor(
    val chat: String?,
    val deep: String?,
    val router: String?,
    val fallbacks: List<String>,
    /** Null se il catalogo non dichiara una trascrizione gratuita. */
    val stt: String? = null,
  ) {
    @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
    fun copy(
      chat: String? = this.chat,
      deep: String? = this.deep,
      router: String? = this.router,
      fallbacks: List<String> = this.fallbacks,
    ): Models = Models(chat, deep, router, fallbacks, stt)
  }

  /** L'interruttore vale per [provider]: e' acceso, e il servizio ha modelli a pagamento accanto ai gratuiti. */
  fun applies(settings: AiSettings, provider: ProviderId): Boolean = provider == ProviderId.OPENROUTER && settings.modelStyle.freeOnly

  /** [model] non costa: lo dice il nome (`:free`, il router dei gratuiti) o il catalogo (prezzi a zero). */
  fun isFree(model: String, catalogue: ModelCatalogue?): Boolean =
    model.lowercase().endsWith(":free") || model == AiDefaults.OPENROUTER_FREE_ROUTER || catalogue?.chat?.firstOrNull { it.id == model }?.free == true

  /** Una modifica richiede il listino completo. Il solo suffisso :free non basta. */
  fun isFreeImage(model: String, catalogue: ModelCatalogue?): Boolean =
    catalogue?.image?.singleOrNull { it.id == model }?.let {
      it.free && ModelCatalog.freeImage(model, it.pricing)
    } == true

  /** Per la voce serve un modello STT che il catalogo dichiara gratuito. */
  internal fun isFreeStt(model: String, catalogue: ModelCatalogue?): Boolean =
    catalogue != null && catalogue.sttRetryAtMillis == null &&
      catalogue.stt.singleOrNull { it.id == model }?.let { it.free && it.pricing.values.all { rate -> rate == 0.0 } } == true

  /**
   * R38 · P-31c · **La regola sola** dello stato delle chiavi: una chiave Gemini o Groq conta a pagamento ([AiKeyBilling.Billing]
   * e, per H5, [AiKeyBilling.BillingAssumed]), e' gratuita ([AiKeyBilling.Free]), o non si sa ([AiKeyBilling.Unknown]:
   * null). Su OpenRouter null: il prezzo e' del modello. [cost] e [admits] la usano per ogni uso, cosi' la trascrizione
   * (P-37, P-36) e le immagini (P-33, P-32) danno la stessa risposta per la stessa chiave.
   */
  fun countsAsPaid(provider: ProviderId, billing: AiKeyBilling): Boolean? = when {
    !AiKeyBilling.applies(provider) -> null
    billing == AiKeyBilling.Billing || billing == AiKeyBilling.BillingAssumed -> true
    billing == AiKeyBilling.Free -> false
    else -> null
  }

  /**
   * R38 · P-31c · Cosa costa [use] con una chiave di [provider] nello stato [billing] (la tabella di P-31c):
   *
   * | Stato | [AiKeyUse.LongJob] | [AiKeyUse.Image] | [AiKeyUse.Chat] |
   * |---|---|---|---|
   * | `unknown` | [AiKeyCost.Ask]: la domanda la prima volta | [AiKeyCost.Paid] (la regola di oggi) | la regola di oggi |
   * | `free` | [AiKeyCost.Free] | [AiKeyCost.Unavailable] (Gemini non ha un livello gratuito per le immagini) | la regola di oggi |
   * | `billing` | [AiKeyCost.Paid] | [AiKeyCost.Paid] | la regola di oggi |
   * | `billing_assumed` | [AiKeyCost.Paid] (H5) | [AiKeyCost.Paid] | la regola di oggi |
   *
   * «La regola di oggi» per Gemini e Groq e' [AiKeyCost.Free]: gratuite fino al tetto del giorno. [modelFree] e' il prezzo
   * del modello quando lo si sa: su OpenRouter decide da solo ([AiKeyCost.Free] solo se vero: un prezzo non detto si
   * paga); su Gemini fa gratuita un'immagine con una chiave `free` solo per un modello dell'elenco esplicito dei gratuiti
   * (oggi vuoto, Allegato A § 5.2).
   */
  fun cost(provider: ProviderId, billing: AiKeyBilling, use: AiKeyUse, modelFree: Boolean? = null): AiKeyCost {
    if (!AiKeyBilling.applies(provider)) return if (modelFree == true) AiKeyCost.Free else AiKeyCost.Paid
    val paid = countsAsPaid(provider, billing)
    return when (use) {
      AiKeyUse.Chat -> AiKeyCost.Free
      AiKeyUse.LongJob -> when (paid) {
        true -> AiKeyCost.Paid
        false -> AiKeyCost.Free
        null -> AiKeyCost.Ask
      }
      AiKeyUse.Image -> when (paid) {
        true -> AiKeyCost.Paid
        false -> if (modelFree == true) AiKeyCost.Free else AiKeyCost.Unavailable
        null -> AiKeyCost.Paid
      }
    }
  }

  /**
   * R38 · P-31c · [use] con questa chiave si puo' fare adesso? Con «Solo modelli gratuiti» acceso ([AiModelStyleChoice.freeOnly])
   * passano il gratuito e la domanda della prima volta ([AiKeyCost.Ask]: la risposta decide prima di spendere); una chiave
   * che conta a pagamento no (PampAI usa altri servizi gratuiti, H5). Spento passa tutto tranne [AiKeyCost.Unavailable].
   */
  fun admits(settings: AiSettings, provider: ProviderId, billing: AiKeyBilling, use: AiKeyUse, modelFree: Boolean? = null): Boolean {
    val cost = cost(provider, billing, use, modelFree)
    return if (settings.modelStyle.freeOnly) cost == AiKeyCost.Free || cost == AiKeyCost.Ask else cost != AiKeyCost.Unavailable
  }

  /** I modelli di [settings] su OpenRouter, col limite dei gratuiti, dal [catalogue] salvato (null prima della verifica). */
  fun limit(settings: AiSettings, catalogue: ModelCatalogue?): Models {
    val provider = ProviderId.OPENROUTER
    fun free(id: String?): String? = id?.takeIf { isFree(it, catalogue) }
    val plan = catalogue?.let { AiModelStyles.plan(provider, it, settings.modelStyle) }
    val chat = free(settings.chatModel(provider))
      ?: free(plan?.chat)
      ?: AiDefaults.OPENROUTER_FREE_ROUTER.takeIf { router -> catalogue == null || catalogue.chat.any { it.id == router } }
    val deep = settings.deepModel(provider)?.let { saved -> free(saved) ?: free(plan?.deep) }
    val router = settings.classifierModel(provider)?.let { saved -> free(saved) ?: free(plan?.router) }
    val stt = settings.sttModel(provider).takeIf { isFreeStt(it, catalogue) }
      ?: catalogue?.stt?.firstOrNull { it.free }?.id
    return Models(chat, deep, router, settings.openRouterFallbacks.filter { isFree(it, catalogue) }, stt)
  }
}

/**
 * Applica uno stile (4.0, F9.12): per ogni servizio di [providers] scrive i modelli del suo piano (chat, domande difficili,
 * dietro le quinte), poi il ragionamento dello stile e la scelta. La chat e il router di serie di Groq non si scrivono
 * (restano quelli del codice, come fa la verifica della chiave); il profondo si scrive sempre, anche quando e' la chat,
 * perche' il riallineamento del catalogo non lo cambi.
 *
 * Un servizio senza catalogo ([catalogues]) prende i default dell'engine. L'app la chiama dalla scelta guidata, dallo stile
 * nelle impostazioni, da «Solo modelli gratuiti», e dopo la verifica di una chiave nuova se la persona aveva gia' scelto.
 */
suspend fun AiSettingsStore.applyModelStyle(
  choice: AiModelStyleChoice,
  catalogues: Map<ProviderId, ModelCatalogue>,
  providers: Collection<ProviderId>,
) {
  for (provider in providers) {
    val plan = AiModelStyles.plan(provider, catalogues[provider], choice)
    val chat = plan.chat ?: continue
    setChatModel(provider, chat.takeUnless { provider == ProviderId.GROQ && it == AiDefaults.GROQ_CHAT })
    setDeepModel(provider, plan.deep ?: chat)
    plan.router?.let { router ->
      val saved = router.takeUnless { it == AiDefaults.classifierModel(provider) }
      if (provider == ProviderId.GEMINI) setAutomaticGeminiRouter(saved) else setClassifierModel(provider, saved)
    }
  }
  setThinking(AiModelStyles.thinking(choice.style))
  setModelStyle(choice)
}

/** Le chiavi della scelta nel file `ai` (4.0, F9.12). F8.122: una scelta di modello salvata precede il nuovo default. */
internal object AiModelStylePrefs {
  private val Style = stringPreferencesKey("model_style")
  private val FreeOnly = booleanPreferencesKey("model_style_free_only")
  private val MediaOften = booleanPreferencesKey("model_style_media")
  private val ChosenAt = longPreferencesKey("model_style_chosen_at")
  private val TipShown = booleanPreferencesKey("model_tip_shown")

  fun read(prefs: Preferences, hasSavedOpenRouterModel: Boolean): AiModelStyleChoice {
    val defaults = AiModelStyleChoice()
    return AiModelStyleChoice(
      style = prefs[Style]?.let { name -> AiModelStyle.entries.firstOrNull { it.name == name } } ?: defaults.style,
      freeOnly = prefs[FreeOnly] ?: !hasSavedOpenRouterModel,
      mediaOften = prefs[MediaOften] ?: defaults.mediaOften,
      chosenAtMillis = prefs[ChosenAt],
      tipShown = prefs[TipShown] ?: defaults.tipShown,
    )
  }

  fun keepFreeOnlyDefault(prefs: MutablePreferences, hasSavedOpenRouterModel: Boolean) {
    if (FreeOnly !in prefs) prefs[FreeOnly] = !hasSavedOpenRouterModel
  }

  fun write(prefs: MutablePreferences, choice: AiModelStyleChoice) {
    prefs[Style] = choice.style.name
    prefs[FreeOnly] = choice.freeOnly
    prefs[MediaOften] = choice.mediaOften
    val chosenAt = choice.chosenAtMillis
    if (chosenAt != null) prefs[ChosenAt] = chosenAt else prefs.remove(ChosenAt)
    prefs[TipShown] = choice.tipShown
  }
}
