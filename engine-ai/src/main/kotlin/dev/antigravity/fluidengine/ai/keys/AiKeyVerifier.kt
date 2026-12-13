package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.at
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.CatalogAccess
import dev.antigravity.fluidengine.ai.provider.CatalogRefresh
import dev.antigravity.fluidengine.ai.provider.CatalogRequest
import dev.antigravity.fluidengine.ai.provider.CatalogWaiting
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenRouterCatalog
import dev.antigravity.fluidengine.ai.provider.OpenRouterKeyInfo
import dev.antigravity.fluidengine.ai.provider.OpenRouterProvider
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.SelectionRevision
import dev.antigravity.fluidengine.ai.provider.TierDefaults
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.antigravity.fluidengine.ai.provider.catalogId
import dev.antigravity.fluidengine.ai.provider.waitForMain
import dev.antigravity.fluidengine.ai.provider.withoutPrices
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** L'esito di una verifica: quanti modelli, e per OpenRouter anche i crediti e il default scelto. */
sealed interface VerifyResult {
  data class Ok(val catalogue: ModelCatalogue, val keyInfo: OpenRouterKeyInfo?, val chosenDefault: String?, val chosenIsFree: Boolean) : VerifyResult
  data object Invalid : VerifyResult
  data class Failed(val error: AiError?) : VerifyResult
}

/**
 * I cataloghi dei modelli su disco (`cacheDir/ai/models-<provider>.json`) e in memoria: la
 * pagina delle impostazioni li mostra subito, e li rinfresca alla verifica, alla richiesta,
 * e al massimo una volta al giorno. Codifica a mano con JsonElement, come tutto il resto.
 */
class ModelCatalogStore(private val directory: File) {

  // Identità di catalogo, generazioni e revisioni sono comuni agli alias della stessa directory.
  private class Active(val path: File) {
    val revisions = ProviderId.entries.associateWith { SelectionRevision() }
    val refreshes = ProviderId.entries.associateWith { CatalogRefresh() }
    val unavailable = MutableStateFlow<Map<ProviderId, Set<String>>>(emptyMap())
    val credits = MutableStateFlow<Map<ProviderId, OpenRouterKeyInfo>>(emptyMap())
    val writes = Mutex()
    val memory = MutableStateFlow<Map<ProviderId, ModelCatalogue>>(emptyMap())
  }

  private val active = activeFor(directory.canonicalFile)
  internal val revisions get() = active.revisions
  internal val credits get() = active.credits
  internal val unavailable get() = active.unavailable
  internal fun refresh(provider: ProviderId) = active.refreshes.getValue(provider)
  private val writes get() = active.writes
  private val memory get() = active.memory
  val catalogues: StateFlow<Map<ProviderId, ModelCatalogue>> = memory

  suspend fun load(provider: ProviderId): ModelCatalogue? {
    memory.value[provider]?.let { return it }
    // R38 · P-85: acquisisce e rilascia `writes` sempre su Dispatchers.IO, mai trattenuto verso il Main Thread.
    return withContext(Dispatchers.IO) {
      writes.withLock {
        memory.value[provider]?.let { return@withLock it }
        val file = file(provider)
        if (!file.exists()) return@withLock null
        runCatching {
          val json = Json.parseToJsonElement(file.readText())
          val decoded = decode(json) ?: return@runCatching null
          val deadline = json["retryMain"].string()?.toLongOrNull()
          refresh(provider).priceRevision = json["priceRevision"].string()
          // P-73: una cache di OpenRouter scritta prima del catalogo con le modalita' si rinfresca una volta, subito.
          refresh(provider).modalitiesStale = provider == ProviderId.OPENROUTER && json[SttModalities].string() != "true"
          when {
            json["v"].string() == "1" -> migrate(provider, decoded)
            provider == ProviderId.OPENROUTER && refresh(provider).priceRevision == null &&
              json["explicit"].string() != "true" && decoded.stt.any { it.free } ->
              decoded.copy(stt = decoded.stt.map { it.withoutPrices() }, sttRetryAtMillis = decoded.sttRetryAtMillis ?: 0L)
            else -> decoded
          }.also { refresh(provider).install(deadline, it) }
        }.getOrNull()?.also { put(provider, it) }
      }
    }
  }

  /** Non riutilizzare i prezzi confermati per una revisione ormai sostituita. */
  internal suspend fun forSelection(provider: ProviderId, snapshot: AiKeyStore.Snapshot?): ModelCatalogue? {
    val cached = load(provider)
    if (provider != ProviderId.OPENROUTER || snapshot == null) return cached
    return withContext(Dispatchers.IO) {
      writes.withLock {
        val revision = refresh(provider).priceRevision
        if (revision != null && revision != snapshot.verification) ModelCatalogue(emptyList(), emptyList())
        else memory.value[provider]
      }
    }
  }

  /** I vecchi elenchi non provano capacità, prezzo o gratuità. Si conserva soltanto la chat valida. */
  private fun migrate(provider: ProviderId, old: ModelCatalogue): ModelCatalogue {
    if (provider == ProviderId.MISTRAL) return old
    val chat = if (provider == ProviderId.GEMINI) old.chat.filterNot { ModelCatalog.geminiImage(it.id) } else old.chat
    return old.copy(
      chat = chat,
      stt = old.stt.map { it.withoutPrices() },
      sttRetryAtMillis = old.sttRetryAtMillis ?: 0L,
      image = old.image.map { it.withoutPrices() },
      imageRetryAtMillis = old.imageRetryAtMillis ?: if (provider == ProviderId.GEMINI) 0L else null,
    )
  }

  suspend fun save(provider: ProviderId, catalogue: ModelCatalogue): Unit = withContext(Dispatchers.IO) {
    val state = refresh(provider)
    state.publication.withLock {
      state.generation++
      write(provider, catalogue)
    }
  }

  /** Solo nel turno di pubblicazione del provider. Se la cache è scrivibile si sostituisce prima il file completo. */
  internal suspend fun write(provider: ProviderId, catalogue: ModelCatalogue, retryMain: Long? = null) =
    write(provider, catalogue, refresh(provider).generation, retryMain)

  internal suspend fun write(provider: ProviderId, catalogue: ModelCatalogue, ticket: Long, retryMain: Long?) =
    write(provider, catalogue, ticket, retryMain, null)

  internal suspend fun write(
    provider: ProviderId, catalogue: ModelCatalogue, ticket: Long, retryMain: Long?, verification: String?,
  ): Unit = withContext(Dispatchers.IO) {
    writes.withLock {
      revisions.getValue(provider).changing {
        val target = file(provider)
        val priceRevision = verification.takeIf { provider == ProviderId.OPENROUTER }
        val explicit = provider == ProviderId.OPENROUTER && verification == null
        // P-73: una scrittura con un'attesa del principale (deferMain) riscrive il catalogo di prima, quindi non lo rinnova.
        val stale = refresh(provider).modalitiesStale && retryMain != null
        val data = encode(catalogue, retryMain, priceRevision, explicit, modalities = !stale).toString()
        try {
          active.path.mkdirs()
          val tmp = File.createTempFile("models-", ".tmp", active.path)
          try {
            tmp.writeText(data)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
          } finally {
            tmp.delete()
          }
        } catch (_: IOException) {
          // Cache indisponibile. Evitare di ricaricare il prezzo superato se si può eliminare il vecchio file.
          if (target.isFile) target.delete()
        }
        refresh(provider).priceRevision = priceRevision
        refresh(provider).modalitiesStale = stale
        refresh(provider).record(ticket, retryMain, catalogue)
        put(provider, catalogue)
      }
    }
  }

  private fun put(provider: ProviderId, catalogue: ModelCatalogue) {
    memory.value = memory.value + (provider to catalogue)
  }

  private fun file(provider: ProviderId) = File(active.path, "models-${provider.id}.json")

  companion object {
    private val open = WeakHashMap<File, WeakReference<Active>>()

    private fun activeFor(path: File): Active = synchronized(open) {
      open[path]?.get() ?: Active(path).also { open[path] = WeakReference(it) }
    }

    fun encode(catalogue: ModelCatalogue): JsonElement = encode(catalogue, null)

    /**
     * P-73 · Il segno di un catalogo letto con le modalita' della trascrizione (`OpenRouterProvider.MODELS_PATH`). Una cache
     * senza, scritta prima, si rinfresca una volta ([CatalogRefresh.modalitiesStale]).
     */
    private const val SttModalities = "sttModalities"

    private fun encode(
      catalogue: ModelCatalogue, retryMain: Long?, priceRevision: String? = null, explicit: Boolean = false,
      modalities: Boolean = true,
    ): JsonElement = buildJsonObject {
      if (explicit) put("explicit", true)
      if (modalities) put(SttModalities, true)
      // UUID casuale della conferma. Nessuna chiave o impronta nella cache.
      if (priceRevision != null) put("priceRevision", priceRevision)
      put("v", 2)
      if (retryMain != null) put("retryMain", retryMain)
      put("sttPricingChecked", true)
      catalogue.sttRetryAtMillis?.let { put("retryStt", it) }
      catalogue.imageRetryAtMillis?.let { put("retryImage", it) }
      put("chat", buildJsonArray { catalogue.chat.forEach { add(encode(it)) } })
      put("image", buildJsonArray { catalogue.image.forEach { add(encode(it)) } })
      put("stt", buildJsonArray { catalogue.stt.forEach { add(encode(it)) } })
    }

    private fun encode(model: ModelInfo): JsonElement = buildJsonObject {
      put("id", model.id)
      put("name", model.displayName)
      put("kind", model.kind.name)
      model.contextWindow?.let { put("ctx", it) }
      model.maxOutputTokens?.let { put("out", it) }
      put("tools", model.supportsTools)
      put("reasoning", model.supportsReasoning)
      put("audio", model.audioInput)
      put("vision", model.supportsVision)
      put("visionVerified", model.visionVerified)
      put("docs", model.supportsDocuments)
      // F9.13: il modello legge i file cosi' come sono (il catalogo di OpenRouter dice `file`).
      if (model.fileInput) put("file", true)
      put("free", model.free)
      if (model.kind == ModelKind.STT) {
        put("timing", model.timing.name)
        put("vocabulary", model.vocabulary)
      }
      model.keytermLimit?.let { put("keyterms", it) }
      model.imageOutputFormat?.let { put("outputFormat", it) }
      if (model.imageOnly) put("imageOnly", true)
      if (model.pricing.isNotEmpty()) put("pricing", buildJsonObject { model.pricing.forEach { (k, v) -> put(k, v) } })
      model.pricePromptPerM?.let { put("pin", it) }
      model.priceCompletionPerM?.let { put("pout", it) }
    }

    fun decode(json: JsonElement): ModelCatalogue? {
      if (json["v"].string() !in setOf("1", "2")) return null
      fun model(e: JsonElement): ModelInfo? {
        val id = e["id"].string() ?: return null
        return ModelInfo(
          id = id,
          displayName = e["name"].string() ?: id,
          kind = ModelKind.entries.firstOrNull { it.name == e["kind"].string() } ?: ModelKind.CHAT,
          contextWindow = e["ctx"].double()?.toInt(),
          maxOutputTokens = e["out"].double()?.toInt(),
          supportsTools = (e["tools"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true,
          supportsReasoning = (e["reasoning"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          audioInput = (e["audio"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          supportsVision = (e["vision"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          visionVerified = (e["visionVerified"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          supportsDocuments = (e["docs"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          fileInput = (e["file"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          free = (e["free"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
          timing = TranscriptionTiming.entries.firstOrNull { it.name == e["timing"].string() } ?: TranscriptionTiming.NONE,
          vocabulary = e["vocabulary"].string() == "true",
          keytermLimit = e["keyterms"].string()?.toIntOrNull()?.takeIf { it > 0 },
          imageOutputFormat = e["outputFormat"].string(),
          imageOnly = e["imageOnly"].string() == "true",
          pricing = (e["pricing"] as? JsonObject)?.mapNotNull { (k, v) ->
            v.double()?.takeIf { it.isFinite() }?.let { k to it }
          }?.toMap().orEmpty(),
          pricePromptPerM = e["pin"].double(),
          priceCompletionPerM = e["pout"].double(),
        )
      }
      // Il vecchio flag free per STT guardava solo il prezzo dei token di testo.
      val checked = (json["sttPricingChecked"] as? JsonPrimitive)?.content == "true"
      val stt = json["stt"].asArray().mapNotNull { model(it) }
      return ModelCatalogue(
        sttRetryAtMillis = json["retryStt"].string()?.toLongOrNull(),
        imageRetryAtMillis = json["retryImage"].string()?.toLongOrNull(),
        image = json["image"].asArray().mapNotNull { model(it) }.filter { it.kind == ModelKind.IMAGE },
        chat = json["chat"].asArray().mapNotNull { model(it) },
        stt = if (checked) stt else stt.map { it.copy(free = false) },
      )
    }
  }
}

/**
 * La verifica di una chiave e' una chiamata vera (`GET /models`), come in KeyVoice: se risponde,
 * la chiave si segna verificata e il catalogo si salva. Per OpenRouter si leggono anche i
 * crediti e, la prima volta, si sceglie il modello gratuito con tool secondo l'euristica.
 *
 * I modelli dei tre livelli si riallineano al catalogo ([reconcile]) sia alla verifica sia al
 * rinfresco quotidiano: una scelta dell'utente vale finche' esiste e non e' fra quelli da
 * evitare ([AiDefaults.OPENROUTER_AVOID]); altrimenti si riassegna il default.
 */
class AiKeyVerifier(
  private val keys: AiKeyStore,
  private val settings: AiSettingsStore,
  private val providers: ProviderFactory,
  private val catalogs: ModelCatalogStore,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  private val info = catalogs.credits

  /** L'ultimo `GET /key` di OpenRouter, per la scheda delle impostazioni. */
  val keyInfo: StateFlow<Map<ProviderId, OpenRouterKeyInfo>> = info

  private val gone = catalogs.unavailable

  /**
   * I modelli che un provider ha detto non disponibili in questo processo (2.8.0, da
   * [markUnavailable]): [reconcile] li tratta come assenti dal catalogo.
   */
  val unavailable: StateFlow<Map<ProviderId, Set<String>>> = gone

  /**
   * Un provider ha risposto che [model] non c'e' (2.8.0): e' il gancio per
   * `AskInput.onModelUnavailable`. Il modello si segna come assente e le scelte si riallineano
   * subito sul catalogo salvato, cosi' la domanda dopo non ci ribatte contro.
   *
   * L'insieme vive **in memoria**, ed e' voluto: cio' che serve davvero sopravvivere e' il
   * sostituto, e quello [reconcile] lo scrive nelle impostazioni come ogni altra scelta. Un catalogo
   * a volte elenca per un giorno un modello gia' ritirato (quello di Groq si rinfresca una volta al
   * giorno; Gemini elenca modelli che `generateContent` rifiuta): per quel giorno basta la memoria,
   * e al riavvio l'impostazione salvata punta gia' altrove. Un modello tornato disponibile non resta
   * escluso per sempre.
   */
  suspend fun markUnavailable(provider: ProviderId, model: String) {
    val state = catalogs.refresh(provider)
    val id = provider.catalogId(model) ?: return
    withContext(Dispatchers.IO) {
      state.publication.withLock {
        state.excludedAfter = state.generation
        state.chatRevision.changing {
          gone.update { it + (provider to (it[provider].orEmpty() + id)) }
        }
        catalogs.load(provider)?.let { reconcile(provider, it) }
      }
    }
  }

  /** Un riallineamento dalla cache o un GET già in corso al momento dell'esclusione non basta. */
  private suspend fun restoreGemini(provider: ProviderId, catalogue: ModelCatalogue, ticket: Long) {
    if (provider != ProviderId.GEMINI) return
    val state = catalogs.refresh(provider)
    val excluded = gone.value[provider].orEmpty()
    if (excluded.isEmpty() || ticket <= state.excludedAfter) return
    val remaining = excluded - catalogue.chat.map { it.id }.toSet()
    if (remaining != excluded) state.chatRevision.changing {
      gone.update { if (remaining.isEmpty()) it - provider else it + (provider to remaining) }
    }
  }

  private fun isUnavailable(provider: ProviderId, model: String?): Boolean =
    model != null && provider.catalogId(model) in gone.value[provider].orEmpty()

  private class Superseded : Exception()

  suspend fun verify(provider: ProviderId): VerifyResult {
    val state = catalogs.refresh(provider)
    val now = clock()
    val ticket = withContext(Dispatchers.IO) {
      state.publication.withLock {
        catalogs.load(provider)
        if (state.retryMain?.let { it > now } == true) return@withContext null
        ++state.generation
      }
    } ?: return VerifyResult.Failed(null)
    val snapshot = keys.snapshot(provider, state.series) ?: return VerifyResult.Invalid
    val key = snapshot.value
    val client = providers.forVerification(provider, key, catalogs, clock) ?: return VerifyResult.Invalid
    val request = CatalogRequest(CatalogAccess(clock, catalogs, provider))
    return try {
      val catalogue = withContext(request) { client.listModels() }
      if (catalogue.chat.isEmpty() && catalogue.stt.isEmpty() && catalogue.image.isEmpty()) return VerifyResult.Failed(null)
      val credits = credits(client)
      val atMillis = clock()
      keys.verifyCatalog(provider, key, atMillis, snapshot) { revision ->
        withContext(Dispatchers.IO) {
          state.ifCurrent(ticket) {
            val accepted = request.preserveSkipped(catalogue)
            publish(provider, accepted, atMillis, credits, ticket, revision)
            val chosen = if (provider == ProviderId.OPENROUTER) settings.current().chatModels[provider] else null
            val chosenIsFree = accepted.chat.firstOrNull { it.id == chosen }?.free == true
            VerifyResult.Ok(accepted, credits, chosen, chosenIsFree)
          } ?: throw Superseded()
        }
      } ?: VerifyResult.Failed(null)
    } catch (_: CatalogWaiting) {
      VerifyResult.Failed(null)
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiError.Unauthorized) {
      keys.invalidate(provider, snapshot)
      VerifyResult.Invalid
    } catch (e: AiError) {
      deferMain(provider, snapshot, ticket, request)
      VerifyResult.Failed(e)
    } catch (e: Exception) {
      VerifyResult.Failed(null)
    }
  }

  private suspend fun credits(client: ChatProvider): OpenRouterKeyInfo? =
    try {
      (client as? OpenRouterProvider)?.keyInfo()
    } catch (e: AiError.Unauthorized) {
      throw e
    } catch (_: AiError) {
      null
    }

  private suspend fun publish(
    provider: ProviderId, catalogue: ModelCatalogue, at: Long, credits: OpenRouterKeyInfo?, ticket: Long, revision: String?,
  ) {
    catalogs.write(provider, catalogue, ticket, null, revision)
    restoreGemini(provider, catalogue, ticket)
    settings.markModelsRefreshed(provider, at)
    if (provider == ProviderId.OPENROUTER) {
      info.value = if (credits == null) info.value - provider else info.value + (provider to credits)
    }
    reconcile(provider, catalogue)
  }

  private suspend fun deferMain(
    provider: ProviderId,
    snapshot: AiKeyStore.Snapshot,
    ticket: Long,
    request: CatalogRequest,
  ) {
    val deadline = request.retryMain ?: return
    keys.commitCatalog(provider, snapshot) { revision ->
      withContext(Dispatchers.IO) {
        catalogs.refresh(provider).ifCurrent(ticket) {
          val old = catalogs.load(provider) ?: ModelCatalogue(emptyList(), emptyList())
          catalogs.write(provider, old.waitForMain(deadline), ticket, deadline, revision)
        }
      }
    }
  }

  /**
   * Riallinea i tre livelli di [provider] al [catalogue] (1.29.0, prima era dentro [verify]). Una
   * scelta vale finche' esiste nel catalogo e non e' da evitare; se non vale piu' si riassegna il
   * default di quel livello: per la chat di OpenRouter i gratuiti preferiti, poi l'euristica, poi
   * il flash a pagamento; per Gemini l'ultimo flash e flash-lite; per il profondo
   * [TierDefaults.pickDeep]. Lo chiama anche [refreshIfStale]: cosi' un telefono con un modello
   * ritirato o sconsigliato si ripara al primo rinfresco, senza reinserire la chiave.
   *
   * Dalla 2.8.0 anche Groq, che prima non si riallineava mai: un modello di Groq ritirato restava
   * la chat o il router finche' l'utente non lo cambiava a mano, e ogni domanda finiva in un 400.
   * I suoi default sono scritti nel codice e non si salvano: si interviene solo quando il modello
   * in uso — scelto o predefinito — non c'e' piu'. E i modelli segnati con [markUnavailable] valgono
   * come assenti dal catalogo, per tutti e tre i provider.
   */
  suspend fun reconcile(provider: ProviderId, catalogue: ModelCatalogue) {
    val usable = catalogue.copy(chat = catalogue.chat.filterNot { isUnavailable(provider, it.id) || imageOnly(provider, it.id) })
    if (provider == ProviderId.OPENROUTER) {
      settings.keepOpenRouterFreeOnlyDefault()
      ensureChat(ProviderId.OPENROUTER, usable) { _ ->
        val preferred = AiDefaults.OPENROUTER_CHAT_PREFERRED.firstNotNullOfOrNull { id -> usable.chat.firstOrNull { it.id == id && it.free && it.supportsTools } }
        (preferred ?: OpenRouterCatalog.pickDefaultFree(usable))?.id
          ?: usable.chat.firstOrNull { it.id == AiDefaults.OPENROUTER_CHAT_FALLBACK }?.id
          ?: usable.chat.firstOrNull { !AiDefaults.avoided(it.id) }?.id
      }
      ensureClassifier(ProviderId.OPENROUTER, usable) { ids -> AiDefaults.OPENROUTER_CLASSIFIER_PREFERRED.firstOrNull { it in ids } }
    }
    if (provider == ProviderId.GEMINI) {
      ensureChat(ProviderId.GEMINI, usable) { ids -> AiDefaults.latestGemini(ids, "flash") }
      ensureClassifier(ProviderId.GEMINI, usable, default = AiDefaults.GEMINI_CLASSIFIER) { ids ->
        AiDefaults.latestGemini(ids, "flash-lite")
      }
    }
    if (provider == ProviderId.GROQ) {
      ensureChat(ProviderId.GROQ, usable, default = AiDefaults.GROQ_CHAT) { ids -> AiDefaults.GROQ_CHAT.takeIf { it in ids } ?: groqChat(usable) }
      ensureClassifier(ProviderId.GROQ, usable, default = AiDefaults.GROQ_CLASSIFIER) { ids -> AiDefaults.GROQ_CLASSIFIER.takeIf { it in ids } ?: groqRouter(usable) }
    }
    ensureDeepModel(provider, usable)
  }

  /**
   * La chat di Groq quando il default non c'e' piu': un modello con tool che non sia di quelli
   * piccoli, che ragioni, col contesto piu' grande. Groq non ha gratuiti e a pagamento, e il suo
   * catalogo non dice altro.
   */
  private fun groqChat(catalogue: ModelCatalogue): String? =
    catalogue.chat.filter { it.supportsTools && !AiDefaults.avoided(it.id) }
      .maxWithOrNull(compareBy<ModelInfo>({ !isSmall(it.id) }, { it.supportsReasoning }, { it.contextWindow ?: 0 }).thenByDescending { it.id })
      ?.id

  /** Il router di Groq quando il default non c'e' piu': il primo dei piccoli; nessuno = la chat fa anche da router. */
  /**
   * Il router di Groq quando il default non c'e': il primo dei piccoli, poi quelli noti per fare
   * bene da router anche senza un nome da piccolo ([GROQ_ROUTER_FALLBACKS]). Non "il piu' piccolo
   * del catalogo" a qualunque costo: `allam-2-7b` e' piccolo ma e' un modello per l'arabo, con 4k
   * di contesto, e un router in italiano non lo vuole.
   */
  private fun groqRouter(catalogue: ModelCatalogue): String? =
    catalogue.chat.filter { isSmall(it.id) && !AiDefaults.avoided(it.id) }.minByOrNull { it.id }?.id
      ?: GROQ_ROUTER_FALLBACKS.firstOrNull { id -> catalogue.chat.any { it.id == id } && !AiDefaults.avoided(id) }

  private fun isSmall(id: String): Boolean {
    val lower = id.lowercase()
    return SMALL_HINTS.any { it in lower }
  }

  /**
   * Una scelta salvata vale se e' nel catalogo e non e' da evitare. Una scelta da evitare si
   * sostituisce sempre, anche con "nessuna" (null: il livello ricade sul suo ripiego); una che e'
   * solo sparita dal catalogo resta se non c'e' niente di meglio da mettere al suo posto.
   */
  private fun valid(provider: ProviderId, model: String?, catalogue: ModelCatalogue): Boolean =
    model != null && !AiDefaults.avoided(model) && provider.catalogId(model)?.let(catalogue::chat) != null

  private fun imageOnly(provider: ProviderId, model: String?): Boolean =
    provider == ProviderId.GEMINI && model != null && ModelCatalog.geminiImage(model)

  private fun mustReplace(provider: ProviderId, model: String?, picked: String?): Boolean =
    picked != null || AiDefaults.avoided(model) || imageOnly(provider, model)

  /**
   * La chat, se l'utente non l'ha scelta (o la sua scelta non vale piu'), segue [pick]: su Gemini
   * l'ultimo flash. Una scelta ancora valida non si tocca. Con un [default] (Groq, 2.8.0) vale
   * anche lui: se nessuno ha scelto e il default e' nel catalogo, non si salva niente, cosi' il
   * default resta quello del codice e cambia con l'engine.
   */
  private suspend fun ensureChat(provider: ProviderId, catalogue: ModelCatalogue, default: String? = null, pick: (List<String>) -> String?) {
    val now = settings.current()
    val current = now.chatModels[provider]
    if (valid(provider, current ?: default, catalogue)) return
    val picked = if (provider == ProviderId.GEMINI && (current == null || imageOnly(provider, current) || isUnavailable(provider, current))) {
      ModelCatalog.geminiChat(catalogue)
    } else pick(catalogue.chat.map { it.id })
    // Tornare al default vuol dire togliere la scelta, non scriverlo: resta quello del codice.
    if (mustReplace(provider, current, picked) || isUnavailable(provider, current)) settings.reconcileModel(provider, ModelTier.CHAT, now, picked.takeUnless { it == default })
  }

  /** Il router come la chat: la scelta dell'utente (o il [default]) vale finche' esiste, poi decide [pick]. */
  private suspend fun ensureClassifier(provider: ProviderId, catalogue: ModelCatalogue, default: String? = null, pick: (List<String>) -> String?) {
    val now = settings.current()
    val current = now.classifierModels[provider]
    val effective = current ?: default
    if (valid(provider, effective, catalogue)) return
    val picked = when {
      provider != ProviderId.GEMINI -> pick(catalogue.chat.map { it.id })
      // Il default manca. Il router automatico segue la chat valida anche senza un altro Flash Lite.
      current == null -> now.geminiChatIn(catalogue)
      imageOnly(provider, current) || isUnavailable(provider, current) || AiDefaults.avoided(current) ->
        pick(catalogue.chat.map { it.id }) ?: now.geminiChatIn(catalogue)
      else -> return // Preferenza esplicita solo temporaneamente assente.
    }
    when {
      mustReplace(provider, current, picked) || isUnavailable(provider, current) -> settings.reconcileModel(provider, ModelTier.ROUTER, now, picked.takeUnless { it == default })
      // Nessuno ha scelto, il default non c'e' piu' e [pick] non trova niente (2.8.1): il router lo
      // fa la chat. Prima non si salvava niente, il default sparito restava in uso e ogni domanda
      // cominciava con un 404 del router — con il catalogo vero di Groq del 2026-09-30, senza piu'
      // nessun modello dal nome "piccolo". Solo per il default: una scelta dell'utente sparita dal
      // catalogo resta, come prima (i modelli gratuiti di OpenRouter vanno e vengono).
      current == null && effective != null -> now.chatModel(provider)?.takeIf { valid(provider, it, catalogue) }?.let { settings.reconcileModel(provider, ModelTier.ROUTER, now, it) }
    }
  }

  /**
   * Il livello profondo non ha un default scritto nel codice: la prima volta, o se il modello
   * scelto non vale piu', lo sceglie l'euristica. Una scelta dell'utente ancora valida non si
   * tocca; una da evitare se ne va anche se l'euristica non trova niente (la chat fa da profondo).
   * Cosi' un modello segnato non disponibile (2.8.0): il profondo ha sempre il ripiego della chat.
   */
  private suspend fun ensureDeepModel(provider: ProviderId, catalogue: ModelCatalogue) {
    val current = settings.current()
    val chosen = current.deepModels[provider]
    if (valid(provider, chosen, catalogue)) return
    val picked = TierDefaults.pickDeep(provider, catalogue, current.chatModel(provider)?.let(provider::catalogId))?.id
    if (mustReplace(provider, chosen, picked) || isUnavailable(provider, chosen)) settings.reconcileModel(provider, ModelTier.DEEP, current, picked)
  }

  /**
   * Rinfresca un catalogo se e' vecchio piu' di un giorno (o subito, se [force]), e riallinea i
   * modelli al catalogo nuovo: un modello sparito o sconsigliato si sostituisce qui, non solo alla
   * verifica della chiave.
   */
  suspend fun refreshIfStale(provider: ProviderId, force: Boolean = false): ModelCatalogue? {
    val state = catalogs.refresh(provider)
    val now = clock()
    val revision = if (provider == ProviderId.OPENROUTER) keys.verificationRevision(provider) else null
    var cachedResult: ModelCatalogue? = null
    val ticket = withContext(Dispatchers.IO) {
      state.publication.withLock {
        val cached = catalogs.load(provider)
        if (cached != null) reconcile(provider, cached)
        val retry = state.retryMain
        if (retry != null && now < retry) {
          cachedResult = cached
          return@withContext null
        }
        val refreshedAt = settings.current().modelsRefreshedAt[provider] ?: 0L
        val priceChanged = state.priceRevision != null && state.priceRevision != revision
        // P-73: anche una cache letta senza le modalita' della trascrizione (state.modalitiesStale).
        val due = priceChanged || retry != null || state.modalitiesStale ||
          listOfNotNull(cached?.sttRetryAtMillis, cached?.imageRetryAtMillis).any { it <= now }
        if (!force && !due && cached != null && now - refreshedAt < DAY_MILLIS) {
          cachedResult = cached
          return@withContext null
        }
        ++state.generation
      }
    } ?: return cachedResult
    val snapshot = keys.snapshot(provider, state.series) ?: return catalogs.load(provider)
    val client = providers.forVerification(provider, snapshot.value, catalogs, clock) ?: return catalogs.load(provider)
    val request = CatalogRequest(CatalogAccess(clock, catalogs, provider))
    try {
      val catalogue = withContext(request) { client.listModels() }
      val credits = credits(client)
      val at = clock()
      keys.commitCatalog(provider, snapshot) { revision ->
        withContext(Dispatchers.IO) {
          state.ifCurrent(ticket) { publish(provider, request.preserveSkipped(catalogue), at, credits, ticket, revision) }
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiError.Unauthorized) {
      keys.invalidate(provider, snapshot)
      throw e
    } catch (_: CatalogWaiting) {
      // Il turno è rimasto senza GET. La pubblicazione che lo ha fermato resta valida.
    } catch (_: AiError) {
      deferMain(provider, snapshot, ticket, request)
    } catch (_: Exception) {
      // Un errore locale lascia disponibile l'ultima pubblicazione valida.
    }
    return catalogs.load(provider)
  }

  companion object {
    const val DAY_MILLIS = 24 * 3_600_000L

    /** Come si riconosce nel nome un modello piccolo e svelto: buono da router, non da chat. */
    private val SMALL_HINTS = listOf("instant", "8b", "mini", "nano", "lite", "1b", "3b")

    /**
     * Router di Groq di riserva, in ordine: modelli piccoli di fatto, anche se il nome non lo dice. Dalla 4.0 (F9.10j)
     * gpt-oss 20B e' anche il default ([AiDefaults.GROQ_CLASSIFIER]), quindi oggi la lista non aggiunge niente (si
     * consulta solo quando il default manca): e' il posto del prossimo ripiego.
     */
    private val GROQ_ROUTER_FALLBACKS = listOf("openai/gpt-oss-20b")
  }
}
