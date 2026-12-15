package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import java.util.WeakHashMap

/** Come un servizio vuole il JSON del router per una famiglia di modelli (4.0, F9.10d). */
enum class StructuredOutput {
  /** `response_format` `json_schema` con `strict: true`: lo schema e' un vincolo (gpt-oss su Groq, OpenRouter). */
  STRICT_SCHEMA,

  /** `json_schema` senza `strict`: il modello prova a seguirlo (Kimi e Llama 4 su Groq). */
  SCHEMA,

  /** Il JSON e basta (`json_object`): lo schema lo dice il prompt (i Llama 3 di Groq, che lo schema non lo reggono). */
  JSON_OBJECT,
}

/**
 * Con quale campo Groq decide se il ragionamento si vede (4.0, F9.10d): `reasoning_format`, `include_reasoning`, o nessuno.
 * I nomi dicono il valore senza stream, quello di prima; dalla R39 (P-94) nello stream il ragionamento si fa mandare a parte.
 */
enum class ReasoningVisibility {
  /**
   * `reasoning_format` quando il modello ragiona (Qwen; con gli strumenti Groq vuole parsed o hidden): `"hidden"` senza stream,
   * `"parsed"` nello stream (R39, P-94: il campo `reasoning` del delta).
   */
  FORMAT_HIDDEN,

  /** `include_reasoning` (gpt-oss, che `reasoning_format` non lo accetta): falso senza stream, vero nello stream (R39, P-94). */
  INCLUDE_FALSE,

  /** Nessun campo: il modello non ragiona a comando. */
  NONE,
}

/**
 * Come parlare a una famiglia di modelli (4.0, F9.10d). Prima ogni adattatore mandava a tutti i modelli la stessa forma, e
 * quella che un modello non conosceva era un 400 e una riprova, a ogni domanda: `minimal` ai Gemini Pro e ai Flash dal 3.7,
 * il livello del pensiero ai Gemini 2.5 (che vogliono un budget), `reasoning_effort` e lo schema `strict` al router Llama di
 * Groq, `reasoning_format` a gpt-oss.
 *
 * - [reasoning]: il valore da mandare per ogni livello, nel vocabolario del servizio (`reasoning_effort` di Groq,
 *   `thinkingLevel` di Gemini, `reasoning.effort` di OpenRouter). Un livello che manca = il campo non parte; vuota = il
 *   modello non ragiona a comando. Un livello che il modello non ha diventa il piu' vicino che ha: ai Pro di Gemini
 *   `NONE` arriva come `low`, perche' non si spengono.
 * - [thinkingBudget]: i Gemini 2.5, che al posto del livello vogliono i gettoni del pensiero (0 lo spegne nei Flash).
 * - [acceptsTemperature]: falso dove il modello la ignora o la rifiuta (i Gemini dal 3.6). La temperatura di serie non
 *   parte comunque (`AiOrchestratorConfig.temperature`, scelta di Alessio): questo vale per chi la chiede, come il router.
 * - [structuredOutput] e [reasoningVisibility]: il formato del JSON del router e come si nasconde il ragionamento, su Groq.
 *
 * Un modello che l'engine non conosce ha il profilo di prima del suo servizio; se il servizio rifiuta un campo, l'adattatore
 * lo toglie e se lo ricorda per quel modello ([RejectedFields]).
 */
data class ModelProfile(
  val family: String,
  val reasoning: Map<ReasoningLevel, String>,
  val thinkingBudget: Map<ReasoningLevel, Int>? = null,
  val acceptsTemperature: Boolean = true,
  val structuredOutput: StructuredOutput = StructuredOutput.STRICT_SCHEMA,
  val reasoningVisibility: ReasoningVisibility = ReasoningVisibility.FORMAT_HIDDEN,
) {
  /** Il valore del ragionamento da mandare per [level]; null = il campo non parte. */
  fun reasoningValue(level: ReasoningLevel): String? = reasoning[level]

  /** Vero se con [level] il modello ragiona davvero: allora il tetto d'uscita gli fa posto (`ChatRequest.reasoningMaxTokens`). */
  fun thinks(level: ReasoningLevel): Boolean =
    thinkingBudget?.let { (it[level] ?: 0) > 0 } ?: reasoning[level]?.let { it != "none" } ?: false
}

/** I profili delle famiglie che l'engine conosce (4.0, F9.10d; documentazione dei servizi del 27/11/2026). */
object ModelProfiles {

  private val LEVELS = mapOf(
    ReasoningLevel.NONE to "none",
    ReasoningLevel.LOW to "low",
    ReasoningLevel.MEDIUM to "medium",
    ReasoningLevel.HIGH to "high",
  )

  /** Groq per un modello che non si conosce, OpenRouter per tutti (normalizza lui lo sforzo): come prima della 4.0. */
  val GROQ_DEFAULT = ModelProfile("groq", LEVELS)
  val OPENROUTER = ModelProfile("openrouter", LEVELS)

  private val NO_REASONING = ModelProfile("senza ragionamento", emptyMap(), reasoningVisibility = ReasoningVisibility.NONE)

  /** gpt-oss: basso, medio, alto; non si spegne (NONE -> low) e non accetta `reasoning_format`. */
  private val GPT_OSS = ModelProfile("gpt-oss", LEVELS + (ReasoningLevel.NONE to "low"), reasoningVisibility = ReasoningVisibility.INCLUDE_FALSE)

  /** Qwen 3 dei primi (`qwen3-32b`): acceso o spento, `default` o `none`. */
  private val QWEN3_TOGGLE = ModelProfile(
    "qwen3",
    mapOf(ReasoningLevel.NONE to "none", ReasoningLevel.LOW to "default", ReasoningLevel.MEDIUM to "default", ReasoningLevel.HIGH to "default"),
    structuredOutput = StructuredOutput.SCHEMA,
  )

  private val QWEN_LEVELS = ModelProfile("qwen", LEVELS, structuredOutput = StructuredOutput.SCHEMA)

  private val GEMINI_MINIMAL = ModelProfile("gemini", LEVELS + (ReasoningLevel.NONE to "minimal"))
  private val GEMINI_NO_MINIMAL = ModelProfile("gemini senza minimal", LEVELS + (ReasoningLevel.NONE to "low"))
  private val GEMINI_PRO_PREVIEW = ModelProfile(
    "gemini 3 pro",
    mapOf(ReasoningLevel.NONE to "low", ReasoningLevel.LOW to "low", ReasoningLevel.MEDIUM to "high", ReasoningLevel.HIGH to "high"),
  )
  private val GEMINI_NO_THINKING = ModelProfile("gemini senza pensiero", emptyMap())

  /** I budget dei Gemini 2.5: 0 spegne i Flash; i Pro non si spengono e 128 e' il loro minimo. */
  private fun gemini25(pro: Boolean) = ModelProfile(
    "gemini 2.5",
    emptyMap(),
    thinkingBudget = mapOf(
      ReasoningLevel.NONE to if (pro) 128 else 0,
      ReasoningLevel.LOW to 1_024,
      ReasoningLevel.MEDIUM to 4_096,
      ReasoningLevel.HIGH to 16_384,
    ),
  )

  fun of(provider: ProviderId, model: String): ModelProfile = when (provider) {
    ProviderId.MISTRAL -> NO_REASONING
    ProviderId.GROQ -> groq(model)
    ProviderId.GEMINI -> gemini(model)
    ProviderId.OPENROUTER -> OPENROUTER
  }

  private val QWEN_VERSION = Regex("qwen(\\d+)(?:\\.(\\d+))?")

  fun groq(model: String): ModelProfile {
    val id = model.lowercase()
    val qwen = QWEN_VERSION.find(id)
    return when {
      "gpt-oss" in id -> GPT_OSS
      qwen != null -> {
        val major = qwen.groupValues[1].toIntOrNull() ?: 0
        val minor = qwen.groupValues[2].toIntOrNull()
        when {
          // Qwen 3.8 e dopo: i quattro livelli (none, low, medium, high). I Qwen 3 senza versione minore: acceso o spento.
          major > 3 || (major == 3 && minor != null && minor >= 8) -> QWEN_LEVELS
          major == 3 && minor == null -> QWEN3_TOGGLE
          else -> GROQ_DEFAULT
        }
      }
      "llama-4" in id || "llama4" in id -> NO_REASONING.copy(family = "llama 4", structuredOutput = StructuredOutput.SCHEMA)
      "kimi" in id -> NO_REASONING.copy(family = "kimi", structuredOutput = StructuredOutput.SCHEMA)
      "llama" in id || "gemma" in id || "mistral" in id || "mixtral" in id || "allam" in id ->
        NO_REASONING.copy(family = "llama", structuredOutput = StructuredOutput.JSON_OBJECT)
      "compound" in id -> NO_REASONING.copy(family = "compound", structuredOutput = StructuredOutput.JSON_OBJECT)
      else -> GROQ_DEFAULT
    }
  }

  private val GEMINI_ALIAS = Regex("^gemini-(pro|flash|flash-lite)-latest$")
  private val GEMINI_VERSION = Regex("^gemini-(\\d+)(?:\\.(\\d+))?-(flash-lite|flash|pro)")

  fun gemini(model: String): ModelProfile {
    val id = model.lowercase().removePrefix("models/")
    GEMINI_ALIAS.matchEntire(id)?.let { alias ->
      // Gli alias puntano all'ultimo modello: dal 3.6 la temperatura e' ignorata, e dal 3.7 i Flash non hanno minimal.
      val base = if (alias.groupValues[1] == "flash-lite") GEMINI_MINIMAL else GEMINI_NO_MINIMAL
      return base.copy(acceptsTemperature = false)
    }
    // Un nome che non si legge: il pensiero senza minimal, che tutti i Gemini 3 accettano.
    val match = GEMINI_VERSION.find(id) ?: return GEMINI_NO_MINIMAL
    val major = match.groupValues[1].toIntOrNull() ?: 0
    val minor = match.groupValues[2].toIntOrNull() ?: 0
    val family = match.groupValues[3]
    val profile = when {
      major < 2 || (major == 2 && minor < 5) -> GEMINI_NO_THINKING
      major == 2 -> gemini25(pro = family == "pro")
      family == "pro" && major == 3 && minor == 0 -> GEMINI_PRO_PREVIEW
      family == "flash-lite" -> GEMINI_MINIMAL
      family == "flash" && major == 3 && minor <= 6 -> GEMINI_MINIMAL
      else -> GEMINI_NO_MINIMAL
    }
    return profile.copy(acceptsTemperature = major < 3 || (major == 3 && minor < 6))
  }
}

/**
 * I campi che un servizio ha rifiutato, per modello (4.0, F9.10d). Quando un 400 nomina un campo facoltativo, l'adattatore
 * lo toglie e riprova; se la riprova va, il campo si ricorda qui, e la domanda dopo parte gia' senza. Prima il provider si
 * rifaceva a ogni domanda (`ProviderFactory`) e ripagava lo stesso 400: col router di Groq, a ogni domanda.
 *
 * Una memoria per client ([of], cioe' per app: la `ProviderFactory` ne ha uno), solo in memoria, al massimo [capacity]
 * modelli (i meno usati escono). Un'app riavviata riprova i campi: un servizio che impara un campo nuovo torna a riceverlo.
 * La chiave e' servizio, indirizzo e modello: un modello che rifiuta un campo non lo toglie agli altri.
 */
class RejectedFields(private val capacity: Int = 128) {

  private val entries = object : LinkedHashMap<String, Set<String>>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Set<String>>?): Boolean = size > capacity
  }

  private fun key(provider: ProviderId, endpoint: String, model: String) = "${provider.id}|$endpoint|$model"

  /** I campi gia' rifiutati da [model] su questo servizio; vuoto se nessuno. */
  fun of(provider: ProviderId, endpoint: String, model: String): Set<String> =
    synchronized(entries) { entries[key(provider, endpoint, model)].orEmpty() }

  /** Ricorda [fields] per [model]: si chiama dopo una riprova riuscita, mai sul solo 400. */
  fun remember(provider: ProviderId, endpoint: String, model: String, fields: Set<String>) {
    if (fields.isEmpty()) return
    synchronized(entries) {
      val k = key(provider, endpoint, model)
      entries[k] = entries[k].orEmpty() + fields
    }
  }

  fun clear() = synchronized(entries) { entries.clear() }

  companion object {
    private val byClient = WeakHashMap<AiHttp, RejectedFields>()

    /** La memoria del client [http]: tutti i provider costruiti con lo stesso client la condividono. */
    fun of(http: AiHttp): RejectedFields = synchronized(byClient) { byClient.getOrPut(http) { RejectedFields() } }
  }
}
