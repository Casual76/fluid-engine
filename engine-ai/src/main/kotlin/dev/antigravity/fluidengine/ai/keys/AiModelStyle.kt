package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenRouterCatalog
import dev.antigravity.fluidengine.ai.provider.ProviderCapabilities
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TierDefaults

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
 *   Gemini sono gratuiti fino al tetto del giorno della chiave, e non cambiano.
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
 * l'automatico del servizio. Null dove non c'e' un catalogo da cui scegliere (OpenRouter prima della verifica).
 */
data class AiModelPlan(val chat: String?, val deep: String?, val router: String?, val thinking: ThinkingLevel)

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

  /** I modelli fra cui uno stile sceglie: con gli strumenti, non da evitare, e su OpenRouter con «solo gratuiti» i `:free`. */
  fun candidates(provider: ProviderId, catalogue: ModelCatalogue?, freeOnly: Boolean): List<ModelInfo>? =
    catalogue?.chat?.filter { it.supportsTools && !AiDefaults.avoided(it.id) && (!freeOnly || provider != ProviderId.OPENROUTER || it.free) }

  /** Il piano di [choice] (lo stile e le due domande) su [provider], dal suo catalogo. */
  fun plan(provider: ProviderId, catalogue: ModelCatalogue?, choice: AiModelStyleChoice): AiModelPlan {
    val usable = candidates(provider, catalogue, choice.freeOnly)
    val ids = usable?.map { it.id }
    fun has(id: String?): Boolean = id != null && (ids == null || id in ids)
    val balancedChat = balancedChat(provider, catalogue, usable)
    val balancedDeep = usable?.let { TierDefaults.pickDeep(provider, ModelCatalogue(it, emptyList()), balancedChat)?.id } ?: balancedChat
    val (chat, deep) = when (choice.style) {
      AiModelStyle.BALANCED -> balancedChat to balancedDeep
      AiModelStyle.FAST -> {
        val fast = when (provider) {
          ProviderId.GROQ -> AiDefaults.GROQ_CLASSIFIER.takeIf { has(it) && ids != null }
          ProviderId.GEMINI -> ids?.let { AiDefaults.latestGemini(it, "flash-lite") }
          ProviderId.OPENROUTER -> OPENROUTER_FAST.takeIf { has(it) && ids != null }
        } ?: balancedChat
        fast to (balancedChat.takeIf { it != fast } ?: balancedDeep)
      }
      AiModelStyle.ACCURATE -> {
        val best = when (provider) {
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
    return AiModelPlan(chat, seeing ?: chat, balancedRouter(provider, catalogue), thinking(choice.style))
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
    val chat = settings.chatModel(provider)
    return chat == plan.chat && (settings.deepModel(provider) ?: chat) == (plan.deep ?: plan.chat)
  }

  /** «Dietro le quinte» e' sull'automatico: il modello del router e' quello che sceglierebbe l'engine. */
  fun routerIsAutomatic(settings: AiSettings, provider: ProviderId, catalogue: ModelCatalogue?): Boolean {
    val automatic = balancedRouter(provider, catalogue)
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

  /** La chat «Equilibrata»: la stessa scelta della verifica della chiave ([AiKeyVerifier.reconcile]). */
  private fun balancedChat(provider: ProviderId, catalogue: ModelCatalogue?, usable: List<ModelInfo>?): String? {
    if (usable == null) return AiDefaults.chatModel(provider)
    val ids = usable.map { it.id }
    return when (provider) {
      ProviderId.GROQ -> AiDefaults.GROQ_CHAT.takeIf { it in ids }
        ?: usable.maxWithOrNull(compareBy<ModelInfo>({ !isSmall(it.id) }, { it.supportsReasoning }, { it.contextWindow ?: 0 }).thenByDescending { it.id })?.id
      ProviderId.GEMINI -> AiDefaults.latestGemini(ids, "flash") ?: AiDefaults.GEMINI_CHAT
      ProviderId.OPENROUTER -> AiDefaults.OPENROUTER_CHAT_PREFERRED.firstOrNull { id -> usable.any { it.id == id && it.free } }
        ?: OpenRouterCatalog.pickDefaultFree(ModelCatalogue(usable, emptyList()))?.id
        ?: catalogue?.chat?.firstOrNull { it.id == AiDefaults.OPENROUTER_CHAT_FALLBACK }?.id
        ?: usable.firstOrNull()?.id
    }
  }

  /** Il router automatico: lo stesso della verifica della chiave. */
  private fun balancedRouter(provider: ProviderId, catalogue: ModelCatalogue?): String? {
    val ids = catalogue?.chat?.map { it.id }
    return when (provider) {
      ProviderId.GROQ -> AiDefaults.GROQ_CLASSIFIER
      ProviderId.GEMINI -> ids?.let { AiDefaults.latestGemini(it, "flash-lite") } ?: AiDefaults.GEMINI_CLASSIFIER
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
    plan.router?.let { router -> setClassifierModel(provider, router.takeUnless { it == AiDefaults.classifierModel(provider) }) }
  }
  setThinking(AiModelStyles.thinking(choice.style))
  setModelStyle(choice)
}

/** Le chiavi della scelta nel file `ai` (4.0, F9.12). Una chiave assente vale il default di [AiModelStyleChoice]. */
internal object AiModelStylePrefs {
  private val Style = stringPreferencesKey("model_style")
  private val FreeOnly = booleanPreferencesKey("model_style_free_only")
  private val MediaOften = booleanPreferencesKey("model_style_media")
  private val ChosenAt = longPreferencesKey("model_style_chosen_at")
  private val TipShown = booleanPreferencesKey("model_tip_shown")

  fun read(prefs: Preferences): AiModelStyleChoice {
    val defaults = AiModelStyleChoice()
    return AiModelStyleChoice(
      style = prefs[Style]?.let { name -> AiModelStyle.entries.firstOrNull { it.name == name } } ?: defaults.style,
      freeOnly = prefs[FreeOnly] ?: defaults.freeOnly,
      mediaOften = prefs[MediaOften] ?: defaults.mediaOften,
      chosenAtMillis = prefs[ChosenAt],
      tipShown = prefs[TipShown] ?: defaults.tipShown,
    )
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
