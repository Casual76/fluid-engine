package dev.antigravity.fluidengine.ai.keys

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.OpenRouterRouting
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.StoreRevisions
import dev.antigravity.fluidengine.ai.provider.SelectionRevision
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Quanto il modello deve pensare prima di rispondere: si mappa sui parametri di ogni provider. */
enum class ThinkingLevel { LOW, MEDIUM, HIGH }

/**
 * I modelli con cui l'assistente parte, prima che l'utente li cambi. Groq e Gemini sono scelte
 * di prodotto (2026-09-02); su OpenRouter il modello di chat lo sceglie un'euristica sul
 * catalogo al momento della verifica della chiave, e qui c'e' solo il ripiego. Il livello
 * profondo non ha un default scritto: lo sceglie [dev.antigravity.fluidengine.ai.provider.TierDefaults]
 * dal catalogo vivo alla verifica della chiave.
 */
object AiDefaults {
  const val GROQ_CHAT = "qwen/qwen3.8-27b"
  const val GROQ_STT = "whisper-large-v3"

  /**
   * Lo stadio 1 su Groq gira su un modello piccolo: i limiti di Groq sono per modello. Dalla 4.0 (F9.10j) e' gpt-oss 20B:
   * `llama-3.1-8b-instant` Groq l'ha spento il 16/08/2026 per i piani gratuito e Developer (pagina «Deprecations», che
   * indica proprio gpt-oss 20B come sostituto), e il banco vero del 29/11 ha avuto un 404 a ogni chiamata del router. Fra
   * i modelli che Groq offre oggi e' il piu' piccolo che sa fare il router: veloce (~1.000 gettoni al secondo), schema
   * JSON stretto, 131k di contesto, quota sua. Gli altri piccoli no: `allam-2-7b` e' per l'arabo con 4k di contesto,
   * `llama-prompt-guard-2` e `gpt-oss-safeguard-20b` sono classificatori di sicurezza, non modelli di chat.
   */
  const val GROQ_CLASSIFIER = "openai/gpt-oss-20b"
  const val GEMINI_CHAT = "gemini-3.6-flash"
  const val GEMINI_STT = "gemini-3.5-transcribe"
  const val GEMINI_CLASSIFIER = "gemini-3.5-flash-lite"
  /** Aggiungere solo modelli con uscita immagine confermata gratuita. */
  val GEMINI_FREE_IMAGES: Set<String> = emptySet()
  const val MISTRAL_STT = "voxtral-mini-transcribe-3"
  const val OPENROUTER_STT = "openai/whisper-large-v3"

  /**
   * Se nessun modello gratuito con tool esiste nel catalogo: un flash a pagamento, con avviso. Mai con «Solo modelli
   * gratuiti» acceso (R6-C2): ne' nel piano dello stile ne' nella richiesta ([AiFreeOnly]).
   */
  const val OPENROUTER_CHAT_FALLBACK = "google/gemini-3.6-flash"

  /**
   * Il router dei modelli gratuiti di OpenRouter («Free Models Router», 4.0, F9.10j): un id del catalogo come gli altri, ma
   * a ogni richiesta OpenRouter sceglie a caso un gratuito che regge quello che la richiesta chiede (strumenti, immagini,
   * JSON strutturato). La risposta dice quale nel suo `model`: l'engine lo scrive in `ModelUse.model` e in
   * `AiUsageEvent.servedModel`. Il modello puo' cambiare da un giro all'altro della stessa domanda.
   */
  const val OPENROUTER_FREE_ROUTER = "openrouter/free"

  /**
   * I gratuiti di OpenRouter che si preferiscono, in ordine, quando ci sono nel catalogo
   * (2026-09-07, rivisti nella 1.29.0). Il tetto giornaliero del gratuito e' lo stesso per
   * qualunque modello, quindi conviene il piu' capace: per la chat uno svelto ma grosso, per il
   * profondo il piu' capace che veda immagini e legga documenti, per il router uno leggero ma non
   * stupido. Quando nessuno c'e' piu', decide l'euristica di
   * [dev.antigravity.fluidengine.ai.provider.OpenRouterCatalog].
   *
   * Dalla 4.0 (F9.10j, scelta di Alessio del 29/11) la chat parte da [OPENROUTER_FREE_ROUTER], e i due MiniMax gratuiti
   * che erano in testa (OpenRouter non li offre piu') sono tolti. Il profondo resta una lista: deve essere un modello piu'
   * capace della chat e sempre lo stesso, e un gratuito a caso puo' essere il piu' piccolo del catalogo.
   */
  val OPENROUTER_CHAT_PREFERRED = listOf(OPENROUTER_FREE_ROUTER, "nvidia/nemotron-3.5-lightning:free")
  val OPENROUTER_DEEP_PREFERRED = listOf("nvidia/nemotron-3-ultra-550b-a55b:free")
  val OPENROUTER_CLASSIFIER_PREFERRED = listOf("google/gemma-4-26b-a4b-it:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free")

  /**
   * I modelli di OpenRouter che non si propongono mai, e che una scelta salvata non tiene in vita
   * (1.29.0). Inkling (Thinking Machines) risponde solo dentro un harness agentico: a una domanda
   * di chat si rifiuta, e un telefono che lo aveva come profondo — era il primo dei preferiti
   * fino alla 1.28.0 — rispondeva "non posso" a ogni domanda complessa. Cambiare la lista dei
   * preferiti non bastava: [AiKeyVerifier] conserva una scelta finche' esiste nel catalogo, e
   * Inkling nel catalogo c'e'. Quindi chi sceglie fra i modelli
   * ([dev.antigravity.fluidengine.ai.provider.TierDefaults],
   * [dev.antigravity.fluidengine.ai.provider.OpenRouterCatalog], [AiKeyVerifier]) li tratta come
   * assenti: mai candidati, e una scelta salvata su di loro vale come nessuna scelta.
   */
  val OPENROUTER_AVOID: Set<String> = setOf("thinkingmachines/inkling:free", "thinkingmachines/inkling-small:free")

  /** Vero se [model] e' fra quelli da non usare mai ([OPENROUTER_AVOID]); null non lo e'. */
  fun avoided(model: String?): Boolean = model != null && model in OPENROUTER_AVOID

  /**
   * L'ultimo modello di una famiglia Gemini nel catalogo: `gemini-flash-latest` se Google espone
   * l'alias, altrimenti quello con la versione piu' alta (`gemini-3.6-flash` > `gemini-2.5-flash`),
   * a parita' di versione quello senza "preview". Null se nel catalogo non c'e' nessuno.
   *
   * [family] e' "flash", "pro" o "flash-lite"; le altre varianti ("flash-lite" quando si cerca
   * "flash", "flash-image", "tts") non contano.
   */
  fun latestGemini(ids: List<String>, family: String): String? {
    val alias = "gemini-$family-latest"
    if (ids.any { it == alias }) return alias
    val pattern = Regex("^gemini-(\\d+(?:\\.\\d+)?)-$family(-preview)?(?:-\\d+)?$")
    return ids.mapNotNull { id -> pattern.matchEntire(id)?.let { m -> Triple(m.groupValues[1].toDoubleOrNull() ?: 0.0, m.groupValues[2].isEmpty(), id) } }
      .maxWithOrNull(compareBy<Triple<Double, Boolean, String>> { it.first }.thenBy { it.second })
      ?.third
  }

  fun chatModel(provider: ProviderId): String? = when (provider) {
    ProviderId.GROQ -> GROQ_CHAT
    ProviderId.GEMINI -> GEMINI_CHAT
    ProviderId.OPENROUTER, ProviderId.MISTRAL -> null
  }

  fun sttModel(provider: ProviderId): String = when (provider) {
    ProviderId.GROQ -> GROQ_STT
    ProviderId.GEMINI -> GEMINI_STT
    ProviderId.OPENROUTER -> OPENROUTER_STT
    ProviderId.MISTRAL -> MISTRAL_STT
  }

  fun classifierModel(provider: ProviderId): String? = when (provider) {
    ProviderId.GROQ -> GROQ_CLASSIFIER
    ProviderId.GEMINI -> GEMINI_CLASSIFIER
    ProviderId.OPENROUTER, ProviderId.MISTRAL -> null
  }
}

/** Le impostazioni dell'assistente, gia' risolte coi default: chi le legge non ragiona sui null. */
@ConsistentCopyVisibility
data class AiSettings internal constructor(
  val enabled: Boolean = false,
  val chatOrder: List<ProviderId> = ProviderId.defaultOrder,
  val sttOrder: List<ProviderId> = ProviderId.transcriptionOrder,
  val chatModels: Map<ProviderId, String> = emptyMap(),
  val sttModels: Map<ProviderId, String> = emptyMap(),
  val classifierModels: Map<ProviderId, String> = emptyMap(),
  val deepModels: Map<ProviderId, String> = emptyMap(),
  /** Fino a due modelli di riserva che OpenRouter prova da solo se il primario fallisce. */
  val openRouterFallbacks: List<String> = emptyList(),
  /** Cosa dire a OpenRouter sull'addestramento: niente (vale l'account) o `deny`. */
  val openRouterDataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT,
  val thinking: ThinkingLevel = ThinkingLevel.MEDIUM,
  val speakReplies: Boolean = false,
  val actionsEnabled: Boolean = false,
  /** Quando l'utente ha letto e accettato cosa parte verso i provider; null se mai. */
  val consentAcceptedAtMillis: Long? = null,
  val modelsRefreshedAt: Map<ProviderId, Long> = emptyMap(),
  /**
   * Vero se l'utente ha mai toccato l'interruttore (3.0.0): [enabled] e' gia' risolto, e "spento
   * perche' l'ha spento" non si distingue da "spento perche' non ha mai scelto". Chi accende
   * l'assistente dopo una prima chiave verificata (`AiSettingsStore.enableIfNeverChosen`) guarda
   * questo, non [enabled].
   */
  val enabledChosen: Boolean = false,
  /**
   * Come OpenRouter sceglie il fornitore (4.0, F9.10d): l'interruttore «piu' affidabile / piu' economico». Di serie il piu'
   * affidabile, che lascia a OpenRouter l'instradamento di qualita' per gli strumenti; prima della 4.0 era sempre il prezzo.
   * In coda, per non spostare chi costruisce [AiSettings] per posizione.
   */
  val openRouterRouting: OpenRouterRouting = OpenRouterRouting.RELIABLE,
  /** Lo stile di Aria e la scelta guidata (4.0, F9.12): [AiModelStyleChoice], le regole in [AiModelStyles]. In coda. */
  val modelStyle: AiModelStyleChoice = AiModelStyleChoice(),
  /** Origine del router Gemini salvato. Null se non c'è una scelta salvata o il file precede il tracciamento. */
  val geminiRouterAutomatic: Boolean? = null,
) {
  /** Costruttore e maschera dei valori di serie usati dagli ospiti già compilati. */
  constructor(
    enabled: Boolean = false,
    chatOrder: List<ProviderId> = ProviderId.defaultOrder,
    sttOrder: List<ProviderId> = ProviderId.transcriptionOrder,
    chatModels: Map<ProviderId, String> = emptyMap(),
    sttModels: Map<ProviderId, String> = emptyMap(),
    classifierModels: Map<ProviderId, String> = emptyMap(),
    deepModels: Map<ProviderId, String> = emptyMap(),
    openRouterFallbacks: List<String> = emptyList(),
    openRouterDataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT,
    thinking: ThinkingLevel = ThinkingLevel.MEDIUM,
    speakReplies: Boolean = false,
    actionsEnabled: Boolean = false,
    consentAcceptedAtMillis: Long? = null,
    modelsRefreshedAt: Map<ProviderId, Long> = emptyMap(),
    enabledChosen: Boolean = false,
    openRouterRouting: OpenRouterRouting = OpenRouterRouting.RELIABLE,
    modelStyle: AiModelStyleChoice = AiModelStyleChoice(),
  ) : this(
    enabled, chatOrder, sttOrder, chatModels, sttModels,
    classifierModels, deepModels, openRouterFallbacks, openRouterDataPolicy, thinking,
    speakReplies, actionsEnabled, consentAcceptedAtMillis, modelsRefreshedAt, enabledChosen,
    openRouterRouting, modelStyle,
    geminiRouterAutomatic = null,
  )

  /** La copia storica conserva la provenienza finché l'ospite mantiene le stesse scelte del router. */
  fun copy(
    enabled: Boolean = this.enabled,
    chatOrder: List<ProviderId> = this.chatOrder,
    sttOrder: List<ProviderId> = this.sttOrder,
    chatModels: Map<ProviderId, String> = this.chatModels,
    sttModels: Map<ProviderId, String> = this.sttModels,
    classifierModels: Map<ProviderId, String> = this.classifierModels,
    deepModels: Map<ProviderId, String> = this.deepModels,
    openRouterFallbacks: List<String> = this.openRouterFallbacks,
    openRouterDataPolicy: OpenRouterDataPolicy = this.openRouterDataPolicy,
    thinking: ThinkingLevel = this.thinking,
    speakReplies: Boolean = this.speakReplies,
    actionsEnabled: Boolean = this.actionsEnabled,
    consentAcceptedAtMillis: Long? = this.consentAcceptedAtMillis,
    modelsRefreshedAt: Map<ProviderId, Long> = this.modelsRefreshedAt,
    enabledChosen: Boolean = this.enabledChosen,
    openRouterRouting: OpenRouterRouting = this.openRouterRouting,
    modelStyle: AiModelStyleChoice = this.modelStyle,
  ): AiSettings = AiSettings(
    enabled, chatOrder, sttOrder, chatModels, sttModels,
    classifierModels, deepModels, openRouterFallbacks, openRouterDataPolicy, thinking,
    speakReplies, actionsEnabled, consentAcceptedAtMillis, modelsRefreshedAt, enabledChosen,
    openRouterRouting, modelStyle,
    geminiRouterAutomatic = geminiRouterAutomatic.takeIf { classifierModels === this.classifierModels },
  )

  // Conserviamo la preferenza grezza per il riallineamento. Un ID immagine non è una scelta di chat.
  private fun chatChoice(provider: ProviderId, model: String?): String? =
    model?.takeUnless { provider == ProviderId.GEMINI && ModelCatalog.geminiImage(it) }

  fun chatModel(provider: ProviderId): String? = chatChoice(provider, chatModels[provider] ?: AiDefaults.chatModel(provider))

  /** Scelta effettiva usata sia dalla fabbrica sia per il ripiego del router Gemini. */
  internal fun geminiChatIn(catalogue: ModelCatalogue?): String? {
    val raw = chatModel(ProviderId.GEMINI)
    val id = raw?.let(ModelCatalog::geminiId)
    if (catalogue == null) return id ?: AiDefaults.GEMINI_CHAT.takeIf { raw != null }
    return id?.takeIf { catalogue.chat(it) != null } ?: ModelCatalog.geminiChat(catalogue)
  }

  fun sttModel(provider: ProviderId): String = sttModels[provider] ?: AiDefaults.sttModel(provider)
  fun classifierModel(provider: ProviderId): String? =
    chatChoice(provider, classifierModels[provider] ?: AiDefaults.classifierModel(provider))
  fun deepModel(provider: ProviderId): String? = chatChoice(provider, deepModels[provider])

  /** Il modello scelto per un livello, o null se e' la chat a fare anche quello. */
  fun model(provider: ProviderId, tier: ModelTier): String? = when (tier) {
    ModelTier.ROUTER -> classifierModel(provider)
    ModelTier.CHAT -> chatModel(provider)
    ModelTier.DEEP -> deepModel(provider)
  }

  val consentAccepted: Boolean get() = consentAcceptedAtMillis != null
}

/**
 * I valori che le impostazioni hanno finche' l'utente non sceglie (3.0.0). Ogni app aveva i suoi
 * ("azioni nell'app accese: mostra subito, agisci con conferma"; "a OpenRouter sempre `deny`") e,
 * dato che l'engine risolveva "mai scelto" in un altro modo, li imponeva riscrivendo il file con una
 * migrazione. Qui sono un parametro: un valore **assente** dal file vale quello di
 * [AiSettingsDefaults], uno **scritto** vale quello che l'utente ha scelto, e il file non si tocca.
 *
 * I default di serie sono quelli di prima (tutto spento, ordine Groq, Gemini, OpenRouter, pensiero
 * medio, la politica sui dati dell'account).
 */
data class AiSettingsDefaults(
  val enabled: Boolean = false,
  val actionsEnabled: Boolean = false,
  val speakReplies: Boolean = false,
  val thinking: ThinkingLevel = ThinkingLevel.MEDIUM,
  val openRouterDataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT,
  val chatOrder: List<ProviderId> = ProviderId.defaultOrder,
  val sttOrder: List<ProviderId> = ProviderId.transcriptionOrder,
  /** L'interruttore di OpenRouter finche' l'utente non sceglie (4.0, F9.10d): il piu' affidabile. */
  val openRouterRouting: OpenRouterRouting = OpenRouterRouting.RELIABLE,
)

private val Context.aiSettingsStore: DataStore<Preferences> by preferencesDataStore(
  name = "ai",
  corruptionHandler = AiDataStores.corruptionHandler(),
)

/**
 * Le preferenze dell'assistente, tutte in un file DataStore `ai`. Le chiavi stanno altrove
 * ([AiKeyStore]): qui non c'e' nulla di segreto, e l'export dei dati puo' includerlo.
 *
 * Dalla 3.0.0 l'app non ha piu' bisogno di aprirsi il file da se' per tre cose che l'engine non
 * faceva:
 *
 *  - **i valori di partenza** sono un parametro ([AiSettingsDefaults]);
 *  - **"mai scelto" non e' "spento"**: [enableIfNeverChosen] accende solo se l'utente non ha mai
 *    toccato l'interruttore, e [AiSettings.enabledChosen] lo dice;
 *  - **un file corrotto si butta**: il costruttore a `Context` e [open] ripartono da un file vuoto
 *    ([AiDataStores]), invece di fallire ogni lettura e ogni scrittura per sempre.
 *
 * Un file si apre una volta sola per processo: chi passa il suo [DataStore] non deve poi usare anche
 * il costruttore a `Context` (DataStore si rifiuta di avere due istanze sullo stesso file).
 */
class AiSettingsStore(
  private val store: DataStore<Preferences>,
  private val defaults: AiSettingsDefaults = AiSettingsDefaults(),
) {

  constructor(context: Context, defaults: AiSettingsDefaults = AiSettingsDefaults()) : this(context.aiSettingsStore, defaults)

  internal val revisions = StoreRevisions.of(AiSettingsStore::class.java)

  val settings: Flow<AiSettings> = store.data.map { it.toSettings() }

  suspend fun current(): AiSettings = settings.first()

  suspend fun setEnabled(enabled: Boolean) = edit { it[Enabled] = enabled }

  /**
   * Accende l'assistente solo se l'utente non ha mai scelto (3.0.0); torna vero se l'ha acceso.
   * Dopo una chiave verificata: chi incollava la chiave vedeva "ok" e tornava all'app senza sapere
   * che mancava l'interruttore. Chi l'ha spento una volta lo trova spento, e [setEnabled] a `false`
   * e' una scelta come un'altra.
   */
  suspend fun enableIfNeverChosen(): Boolean {
    var changed = false
    store.edit { prefs ->
      if (Enabled !in prefs) {
        prefs[Enabled] = true
        changed = true
      }
    }
    return changed
  }

  suspend fun setChatOrder(order: List<ProviderId>) =
    edit { it[ChatOrder] = order.joinToString(",") { p -> p.id } }

  suspend fun setSttOrder(order: List<ProviderId>) =
    edit(revisions.voice) { it[SttOrder] = order.joinToString(",") { p -> p.id } }

  suspend fun setChatModel(provider: ProviderId, model: String?) = setModel("chat_model_", provider, model)

  suspend fun setSttModel(provider: ProviderId, model: String?) = setModel("stt_model_", provider, model)

  suspend fun setClassifierModel(provider: ProviderId, model: String?) = setModel("classifier_model_", provider, model)

  suspend fun setDeepModel(provider: ProviderId, model: String?) = setModel("deep_model_", provider, model)

  suspend fun setModel(provider: ProviderId, tier: ModelTier, model: String?) = when (tier) {
    ModelTier.ROUTER -> setClassifierModel(provider, model)
    ModelTier.CHAT -> setChatModel(provider, model)
    ModelTier.DEEP -> setDeepModel(provider, model)
  }

  private suspend fun setModel(prefix: String, provider: ProviderId, model: String?) = edit(
    when {
      prefix == "stt_model_" -> revisions.voice
      provider == ProviderId.OPENROUTER -> revisions.common
      else -> null
    },
  ) { prefs -> prefs.writeModel(prefix, provider, model, automatic = false) }

  private fun MutablePreferences.writeModel(prefix: String, provider: ProviderId, model: String?, automatic: Boolean) {
    val key = modelKey(prefix, provider)
    if (model.isNullOrBlank()) this -= key else this[key] = model
    if (provider == ProviderId.GEMINI && prefix == "classifier_model_") {
      if (model.isNullOrBlank()) this -= AutomaticGeminiRouter else this[AutomaticGeminiRouter] = automatic
    }
  }

  internal suspend fun setAutomaticGeminiRouter(model: String?) =
    edit { it.writeModel("classifier_model_", ProviderId.GEMINI, model, automatic = true) }

  /** La decisione del verificatore vale solo per i dati letti. Confronto e modifica sono nello stesso updateData. */
  internal suspend fun reconcileModel(provider: ProviderId, tier: ModelTier, expected: AiSettings, model: String?) =
    edit(if (provider == ProviderId.OPENROUTER) revisions.common else null) { prefs ->
      val (prefix, choices) = when (tier) {
        ModelTier.CHAT -> "chat_model_" to expected.chatModels
        ModelTier.ROUTER -> "classifier_model_" to expected.classifierModels
        ModelTier.DEEP -> "deep_model_" to expected.deepModels
      }
      if (prefs[modelKey(prefix, provider)] != choices[provider]) return@edit
      if (tier != ModelTier.CHAT && prefs[modelKey("chat_model_", provider)] != expected.chatModels[provider]) return@edit
      if (tier == ModelTier.ROUTER && provider == ProviderId.GEMINI &&
        prefs[AutomaticGeminiRouter] != expected.geminiRouterAutomatic) return@edit
      prefs.writeModel(prefix, provider, model, automatic = true)
    }

  suspend fun setOpenRouterFallbacks(models: List<String>) =
    edit(revisions.common) { it[OpenRouterFallbacks] = models.take(2).joinToString("\n") }

  suspend fun setOpenRouterDataPolicy(policy: OpenRouterDataPolicy) = edit(revisions.provider[ProviderId.OPENROUTER]) { it[OpenRouterDataPolicyKey] = policy.name }

  /** L'interruttore «piu' affidabile / piu' economico» di OpenRouter (4.0, F9.10d). */
  suspend fun setOpenRouterRouting(routing: OpenRouterRouting) = edit(revisions.provider[ProviderId.OPENROUTER]) { it[OpenRouterRoutingKey] = routing.name }

  /** Salva la scelta (4.0, F9.12) senza toccare i modelli: per applicare uno stile c'e' [applyModelStyle]. */
  suspend fun setModelStyle(choice: AiModelStyleChoice) = edit(revisions.common) { AiModelStylePrefs.write(it, choice) }

  /** F8.122: la verifica può salvare scelte automatiche. Fissa il default prima che sembrino scelte di prima. */
  internal suspend fun keepOpenRouterFreeOnlyDefault() = edit(revisions.common) { prefs ->
    AiModelStylePrefs.keepFreeOnlyDefault(prefs, prefs.hasSavedOpenRouterModel())
  }

  suspend fun setThinking(level: ThinkingLevel) = edit { it[Thinking] = level.name }
  suspend fun setSpeakReplies(speak: Boolean) = edit { it[SpeakReplies] = speak }
  suspend fun setActionsEnabled(enabled: Boolean) = edit { it[ActionsEnabled] = enabled }

  /** Il consenso e' un istante, non un interruttore: si registra quando viene dato, si toglie con null. */
  suspend fun setConsentAccepted(atMillis: Long?) = edit { prefs ->
    if (atMillis == null) prefs -= ConsentAt else prefs[ConsentAt] = atMillis
  }

  suspend fun markModelsRefreshed(provider: ProviderId, atMillis: Long) =
    edit { it[longPreferencesKey("models_refreshed_${provider.id}")] = atMillis }

  private suspend fun edit(revision: SelectionRevision? = null, transform: (MutablePreferences) -> Unit) {
    if (revision == null) store.edit { transform(it) }
    else store.editSelection(revision) { transform(it) }
  }

  private fun Preferences.toSettings(): AiSettings = AiSettings(
    enabled = this[Enabled] ?: defaults.enabled,
    chatOrder = (this[ChatOrder]?.let(::parseOrder) ?: completeOrder(defaults.chatOrder)).filterNot { it == ProviderId.MISTRAL },
    sttOrder = ((this[SttOrder]?.let(::parseOrder) ?: completeOrder(defaults.sttOrder)) + ProviderId.MISTRAL).distinct(),
    chatModels = modelsFor("chat_model_"),
    sttModels = modelsFor("stt_model_"),
    classifierModels = modelsFor("classifier_model_"),
    geminiRouterAutomatic = this[AutomaticGeminiRouter],
    deepModels = modelsFor("deep_model_"),
    openRouterFallbacks = this[OpenRouterFallbacks]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList(),
    openRouterDataPolicy = this[OpenRouterDataPolicyKey]?.let { name -> OpenRouterDataPolicy.entries.firstOrNull { it.name == name } }
      ?: defaults.openRouterDataPolicy,
    thinking = this[Thinking]?.let { name -> ThinkingLevel.entries.firstOrNull { it.name == name } }
      ?: defaults.thinking,
    openRouterRouting = this[OpenRouterRoutingKey]?.let { name -> OpenRouterRouting.entries.firstOrNull { it.name == name } }
      ?: defaults.openRouterRouting,
    speakReplies = this[SpeakReplies] ?: defaults.speakReplies,
    actionsEnabled = this[ActionsEnabled] ?: defaults.actionsEnabled,
    consentAcceptedAtMillis = this[ConsentAt],
    modelsRefreshedAt = ProviderId.entries.mapNotNull { p ->
      this[longPreferencesKey("models_refreshed_${p.id}")]?.let { p to it }
    }.toMap(),
    enabledChosen = Enabled in this,
    modelStyle = AiModelStylePrefs.read(this, hasSavedOpenRouterModel()),
  )

  private fun Preferences.hasSavedOpenRouterModel(): Boolean =
    listOf("chat_model_", "classifier_model_", "deep_model_").any { prefix ->
      !this[modelKey(prefix, ProviderId.OPENROUTER)].isNullOrBlank()
    } || !this[OpenRouterFallbacks].isNullOrBlank()

  private fun modelKey(prefix: String, provider: ProviderId) = stringPreferencesKey("$prefix${provider.id}")

  private fun Preferences.modelsFor(prefix: String): Map<ProviderId, String> =
    ProviderId.entries.mapNotNull { p ->
      this[modelKey(prefix, p)]?.takeIf { it.isNotBlank() }?.let { p to it }
    }.toMap()

  companion object {
    private val AutomaticGeminiRouter = booleanPreferencesKey("automatic_router_gemini")
    private val Enabled = booleanPreferencesKey("enabled")
    private val ChatOrder = stringPreferencesKey("chat_order")
    private val SttOrder = stringPreferencesKey("stt_order")
    private val OpenRouterFallbacks = stringPreferencesKey("openrouter_fallbacks")
    private val OpenRouterDataPolicyKey = stringPreferencesKey("openrouter_data_policy")
    private val OpenRouterRoutingKey = stringPreferencesKey("openrouter_routing")
    private val Thinking = stringPreferencesKey("thinking")
    private val SpeakReplies = booleanPreferencesKey("speak_replies")
    private val ActionsEnabled = booleanPreferencesKey("actions_enabled")
    private val ConsentAt = longPreferencesKey("consent_at")

    /** Un ordine salvato che non nomina un provider lo accoda: una versione nuova non lo perde. */
    fun parseOrder(raw: String?): List<ProviderId> {
      val listed = raw?.split(",")?.mapNotNull { ProviderId.fromId(it.trim()) }?.distinct() ?: emptyList()
      return listed + ProviderId.defaultOrder.filterNot { it in listed }
    }

    /** Lo stesso per un ordine di default dato dall'app: senza doppioni, con in coda i provider che non nomina. */
    private fun completeOrder(order: List<ProviderId>): List<ProviderId> {
      val listed = order.distinct()
      return listed + ProviderId.defaultOrder.filterNot { it in listed }
    }

    /**
     * Le preferenze in un file scelto dall'app (3.0.0), che deve finire in `.preferences_pb`: per chi
     * non usa il file `ai` di serie, o vuole il proprio [DataStore] ([AiDataStores.open]) per
     * metterci anche altro. Un file corrotto riparte da vuoto. Una volta sola per file e per processo.
     */
    fun open(
      file: File,
      defaults: AiSettingsDefaults = AiSettingsDefaults(),
      scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ): AiSettingsStore = AiSettingsStore(AiDataStores.open(file, scope), defaults)
  }
}
