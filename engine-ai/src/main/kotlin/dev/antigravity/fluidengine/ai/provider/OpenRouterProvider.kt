package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.io.File
import java.util.Base64
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Cosa `GET /key` dice della chiave: crediti, uso, se e' un account senza acquisti. */
data class OpenRouterKeyInfo(
  val label: String?,
  val limitUsd: Double?,
  val limitRemainingUsd: Double?,
  val usageUsd: Double?,
  val usageDailyUsd: Double?,
  val isFreeTier: Boolean,
)

/**
 * Cosa dire a OpenRouter sull'addestramento, quando si manda una domanda.
 *
 * L'account ha gia' la sua politica, scelta dall'utente su openrouter.ai: e' quella che decide a
 * quali endpoint la chiave puo' arrivare. Un'app che manda `data_collection: "deny"` a ogni
 * richiesta non la rende piu' sicura -- la **sovrascrive con la piu' stretta**, e su un modello i
 * cui endpoint gratuiti registrano i prompt il conto e' zero endpoint disponibili: "No endpoints
 * found matching your data policy", e il modello smette di funzionare senza che nessuno abbia
 * cambiato niente.
 */
enum class OpenRouterDataPolicy {
  /** Non si dice niente: vale quella dell'account, cioe' la scelta che l'utente ha gia' fatto. */
  ACCOUNT,

  /** Si chiede esplicitamente `deny`: piu' stretta dell'account, e taglia fuori chi registra. */
  DENY,
}

/**
 * Come OpenRouter sceglie il fornitore di un modello (4.0, F9.10d; scelta di Alessio 4 B): l'interruttore «piu' affidabile /
 * piu' economico» delle impostazioni.
 */
enum class OpenRouterRouting {
  /**
   * Piu' affidabile, di serie: non si chiede niente e OpenRouter fa da se'. Nelle richieste con gli strumenti ordina i
   * fornitori per qualita' delle chiamate (Auto Exacto: +10–20% sui suoi banchi di strumenti) e bilancia il carico.
   */
  RELIABLE,

  /**
   * Piu' economico: `provider.sort: "price"`, il fornitore meno caro per primo. Era l'unico modo dell'engine fino alla 4.0;
   * spegne Auto Exacto e il bilanciamento.
   */
  CHEAPEST,
}

/**
 * OpenRouter: lo stesso dialetto di Groq piu' il routing (`models` di riserva, `provider` con la
 * privacy e l'ordine dei fornitori), il `reasoning` unificato, l'uso col costo. Le trascrizioni viaggiano in JSON base64
 * su `/audio/transcriptions`. Il catalogo e' pubblico e grande: lo legge [ModelCatalog].
 */
open class OpenRouterProvider(
  http: AiHttp,
  apiKey: String,
  private val referer: String,
  private val title: String,
  /** Fino a due modelli che OpenRouter prova da solo se il primario fallisce. */
  private val fallbackModels: List<String> = emptyList(),
  private val dataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT,
  /** Come scegliere il fornitore (4.0, F9.10d): di serie il piu' affidabile, senza `sort`. */
  private val routing: OpenRouterRouting = OpenRouterRouting.RELIABLE,
) : OpenAiCompatProvider(http, BASE_URL, apiKey) {

  override val id: ProviderId = ProviderId.OPENROUTER

  override val extraHeaders: Map<String, String> = mapOf("HTTP-Referer" to referer, "X-Title" to title)

  override val supportsFileParts: Boolean = true

  override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) {
    if (fallbackModels.isNotEmpty()) {
      put("models", buildJsonArray { (listOf(request.model) + fallbackModels).distinct().forEach { add(JsonPrimitive(it)) } })
    }
    // Un PDF nel messaggio: il parser di OpenRouter lo trasforma in testo per qualsiasi modello.
    // `pdf-text` e' il motore gratuito; per le scansioni ci pensa l'app con le immagini.
    // F9.13: per un modello che legge i file cosi' come sono (il catalogo dice `file`) si chiede **esplicitamente**
    // `native`: la pagina di OpenRouter non dice se un motore scelto vince sulla lettura nativa, e con `pdf-text` anche
    // Claude e Gemini ricevevano solo il testo. I file delle app che vanno come testo non sono documenti: niente parser.
    // La ricerca web e' un altro plugin: OpenRouter cerca, mette i risultati nel prompt e cita.
    if (request.hasDocuments || request.webSearch) {
      put(
        "plugins",
        buildJsonArray {
          if (request.hasDocuments) {
            val engine = if (request.pdfEngine == ChatRequest.PdfEngineNative) ChatRequest.PdfEngineNative else "pdf-text"
            add(buildJsonObject { put("id", "file-parser"); put("pdf", buildJsonObject { put("engine", engine) }) })
          }
          if (request.webSearch) add(buildJsonObject { put("id", "web"); put("max_results", request.webSearchMaxResults) })
        },
      )
    }
    // Solo la richiesta piu' stretta si manda: "allow" non serve dirlo (l'account lo dice gia'),
    // e "deny" imposto sempre e comunque e' quello che lasciava senza endpoint. L'ordine per prezzo solo se l'utente
    // l'ha scelto (F9.10d): di serie OpenRouter sceglie per qualita'. Niente da chiedere, niente oggetto.
    if (dataPolicy == OpenRouterDataPolicy.DENY || routing == OpenRouterRouting.CHEAPEST) {
      put(
        "provider",
        buildJsonObject {
          if (dataPolicy == OpenRouterDataPolicy.DENY) put("data_collection", "deny")
          if (routing == OpenRouterRouting.CHEAPEST) put("sort", "price")
        },
      )
    }
    put("usage", buildJsonObject { put("include", true) })
    // F9.10c: la sessione tiene la conversazione sullo stesso fornitore, e quindi sulla sua cache dei prompt (instradamento
    // "appiccicoso": senza, si aggancia solo dopo il primo riuso). I Claude vogliono la cache chiesta: la forma automatica
    // di OpenRouter mette il segno sull'ultimo blocco e lo sposta da sola man mano che la conversazione cresce.
    if ("session_id" !in dropped) request.cacheKey?.let { put("session_id", it.take(SESSION_ID_MAX)) }
    if ("cache_control" !in dropped && request.model.startsWith("anthropic/")) put("cache_control", buildJsonObject { put("type", "ephemeral") })
    if ("reasoning" !in dropped) {
      put(
        "reasoning",
        buildJsonObject {
          put(
            "effort",
            when (request.reasoning) {
              ReasoningLevel.NONE -> "none"
              ReasoningLevel.LOW -> "low"
              ReasoningLevel.MEDIUM -> "medium"
              ReasoningLevel.HIGH -> "high"
            },
          )
          // Il testo del ragionamento non serve a nessuno qui: solo i dettagli da rimandare.
          put("exclude", true)
        },
      )
    }
  }

  /**
   * Il tetto sul filo (4.0, F9.10d). OpenRouter da' al ragionamento una quota di `max_tokens` secondo lo sforzo (alto 80%,
   * medio 50%, basso 20%, minimo 10%): oltre alla somma di risposta e ragionamento, il tetto lascia alla risposta almeno
   * [ChatRequest.maxOutputTokens] anche dopo la quota. Solo quando l'app ha chiesto il posto per il ragionamento.
   */
  override fun outputCap(request: ChatRequest): Int? {
    val sum = super.outputCap(request) ?: return null
    val answer = request.maxOutputTokens ?: return sum
    if (request.reasoningMaxTokens == null || !profile(request).thinks(request.reasoning)) return sum
    val percent = when (request.reasoning) {
      ReasoningLevel.HIGH -> 80
      ReasoningLevel.MEDIUM -> 50
      ReasoningLevel.LOW -> 20
      ReasoningLevel.NONE -> 0
    }
    // La risposta e' il resto dopo la quota: answer / (1 - quota), arrotondato per eccesso, in interi.
    val rest = 100 - percent
    return maxOf(sum, (answer * 100 + rest - 1) / rest)
  }

  override suspend fun listModels(): ModelCatalogue {
    val response = http.getJson("$BASE_URL/models", headers())
    return ModelCatalog.openRouter(response.body)
  }

  suspend fun keyInfo(): OpenRouterKeyInfo {
    val data = http.getJson("$BASE_URL/key", headers()).body["data"]
    return OpenRouterKeyInfo(
      label = data["label"].string(),
      limitUsd = data["limit"].double(),
      limitRemainingUsd = data["limit_remaining"].double(),
      usageUsd = data["usage"].double(),
      usageDailyUsd = data["usage_daily"].double(),
      isFreeTier = data["is_free_tier"].string()?.toBooleanStrictOrNull() ?: (data["is_free_tier"].double()?.let { it != 0.0 } ?: true),
    )
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
    val format = when {
      mime.contains("wav") -> "wav"
      mime.contains("mp4") || mime.contains("m4a") -> "m4a"
      mime.contains("ogg") -> "ogg"
      mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
      else -> "wav"
    }
    val audioBytes = audio.readBytes()
    val body = buildJsonObject {
      put("model", options.model)
      put(
        "input_audio",
        buildJsonObject {
          put("data", Base64.getEncoder().encodeToString(audioBytes))
          put("format", format)
        },
      )
      options.language?.let { put("language", it) }
      // R36: come per Groq, il suggerimento di Whisper al piu' [GroqProvider.PROMPT_MAX_CHARS] caratteri.
      options.prompt?.takeIf { it.isNotBlank() }?.let { put("prompt", it.take(GroqProvider.PROMPT_MAX_CHARS)) }
      put("temperature", 0)
      put("response_format", "json")
    }
    val payload = body.toString().toByteArray(Charsets.UTF_8)
    return ProviderWireAttempt.beginTranscription(id, options.model, payload.size.toLong(), audioBytes.size.toLong()).execute {
      val result = http.postJson("$BASE_URL/audio/transcriptions", headers(), payload, onResponse = this::response)
      Transcript(text = result.body["text"].string()?.trim().orEmpty(), language = options.language)
    }
  }

  companion object {
    const val BASE_URL = "https://openrouter.ai/api/v1"

    /** La lunghezza massima di `session_id` (documentazione di OpenRouter, 27/11/2026). */
    const val SESSION_ID_MAX = 256
  }
}
