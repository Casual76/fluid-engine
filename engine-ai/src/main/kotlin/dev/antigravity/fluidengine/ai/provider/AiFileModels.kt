package dev.antigravity.fluidengine.ai.provider

import kotlin.math.ceil

// F9.13 · Cosa legge ogni modello (§ 4.1 della bozza di F9.13): i tipi letti cosi' come sono, le pagine di un PDF, il
// tetto di un originale, il segno di costo, la stima dei gettoni del file. Le pagine dei fornitori sono state lette il
// 29/11/2026; quello che non e' verificato su un servizio vero resta fuori dai nativi (il caso prudente e' il testo).

/** Cosa un modello legge cosi' com'e' ([nativeTypes], MIME), le pagine di un PDF, il tetto di un originale, se e' un router. */
data class AiFileReading(
  val nativeTypes: Set<String>,
  val pdfPages: Int?,
  val maxBytes: Long,
  val routed: Boolean,
) {
  /** Il modello legge il PDF cosi' com'e'. */
  val readsPdf: Boolean get() = Pdf in nativeTypes

  companion object {
    const val Pdf = "application/pdf"
    val Photos: Set<String> = setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")

    /** DOCX, XLSX, PPTX, ODT: Gemini dice di leggerli, **da provare** prima di metterli fra i nativi (§ 4.1). */
    val Office: Set<String> = setOf(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      "application/vnd.openxmlformats-officedocument.presentationml.presentation",
      "application/vnd.oasis.opendocument.text",
    )

    /** Il tetto di un originale scelto da Alessio (22.6): 25 MB. */
    const val MaxOriginalBytes: Long = 25L * 1024 * 1024

    /**
     * Gemini in linea: 20 MB per richiesta **contando il base64** nelle pagine che si conoscevano (50 MB per file nella
     * pagina di oggi): da verificare. Il caso prudente: 14 MB di file, che col base64 stanno sotto i 20.
     */
    const val GeminiInlineBytes: Long = 14L * 1024 * 1024

    /** OpenRouter: un margine sotto i 32 MB per richiesta di Claude, col base64. */
    const val OpenRouterInlineBytes: Long = 20L * 1024 * 1024

    /** Groq: le immagini in base64 fino a 4 MB per richiesta. */
    const val GroqImageBytes: Long = 3L * 1024 * 1024

    /** Le pagine che Gemini legge di un PDF. */
    const val GeminiPdfPages = 1_000

    /** Claude: 600 pagine, 100 coi modelli da 200.000 gettoni. */
    const val ClaudePdfPages = 600
    const val ClaudeSmallPdfPages = 100

    /** Un altro modello di OpenRouter che dichiara `file`: il caso prudente. */
    const val OtherPdfPages = 100

    /** Un router (`openrouter/free`, `openrouter/auto`): il modello cambia a ogni domanda. */
    fun isRouter(provider: ProviderId, model: String): Boolean = ModelRouting.isRouter(provider, model.trim().lowercase())

    /**
     * Cosa legge [model] di [provider] col catalogo [catalogue]. [visionHelper] e' il «Supporto visivo» di PampAI (le
     * foto descritte da un modello che vede, anche per un router); [officeVerified] mette Office fra i nativi di Gemini,
     * solo dopo la prova su un servizio vero.
     */
    fun of(provider: ProviderId, model: String, catalogue: ModelCatalogue?, visionHelper: Boolean = false, officeVerified: Boolean = false): AiFileReading {
      val info = catalogue?.chat(model)
      val lower = model.lowercase()
      if (isRouter(provider, model)) {
        return AiFileReading(if (visionHelper) Photos else emptySet(), null, OpenRouterInlineBytes, routed = true)
      }
      return when (provider) {
        ProviderId.GEMINI -> AiFileReading(
          nativeTypes = setOf(Pdf) + Photos + (if (officeVerified) Office else emptySet()),
          pdfPages = GeminiPdfPages,
          maxBytes = GeminiInlineBytes,
          routed = false,
        )
        ProviderId.OPENROUTER -> {
          val pdf = info?.fileInput == true
          val sees = info != null && info.supportsVision && info.visionVerified
          val pages = when {
            !pdf -> null
            lower.startsWith("anthropic/") -> if ((info?.contextWindow ?: 0) > 200_000) ClaudePdfPages else ClaudeSmallPdfPages
            lower.startsWith("google/") -> GeminiPdfPages
            else -> OtherPdfPages
          }
          AiFileReading(
            nativeTypes = (if (pdf) setOf(Pdf) else emptySet()) + (if (sees || visionHelper) Photos else emptySet()),
            pdfPages = pages,
            maxBytes = OpenRouterInlineBytes,
            routed = false,
          )
        }
        ProviderId.MISTRAL -> AiFileReading(emptySet(), null, 0, routed = false)
        ProviderId.GROQ -> {
          val sees = ProviderCapabilities.of(provider, model, catalogue).vision
          AiFileReading(if (sees || visionHelper) Photos else emptySet(), null, GroqImageBytes, routed = false)
        }
      }
    }
  }
}

/**
 * La stima dei gettoni del file in una domanda (§ 11.3): a occhio, da correggere col primo numero vero del fornitore
 * ([corrected]). Testo: i caratteri diviso 4; un PDF letto da Gemini 258 gettoni a pagina (560 coi Gemini 3); da Claude
 * da 1.500 a 3.000 (qui 2.250); una foto da 1.000 a 2.600 (qui 1.800).
 */
object AiFileTokens {
  const val CharsPerToken = 4
  const val GeminiPerPage = 258
  const val Gemini3PerPage = 560
  const val ClaudePerPage = 2_250
  const val OtherPerPage = 1_500
  const val PerPhoto = 1_800

  /** Una foto su Gemini 3: un numero fisso di gettoni, qualunque sia la grandezza. */
  const val Gemini3PerPhoto = 1_120

  /** Un PDF trasformato in testo dal parser di OpenRouter (`pdf-text`): circa 800 gettoni a pagina. */
  const val ParsedPerPage = 800

  /** Su Groq un PDF diventa il testo che ne estrae l'app, al piu' 12.000 caratteri. */
  const val GroqPdfTextTokens = 12_000 / CharsPerToken

  /**
   * I gettoni stimati di un file: [original] vero per l'originale (allora contano il tipo [mime] e le [pages]), falso per
   * il testo (contano i [chars]). Un PDF originale va al modello cosi' com'e' (Gemini in linea, OpenRouter `native`).
   */
  fun estimate(original: Boolean, mime: String, pages: Int?, chars: Int?, provider: ProviderId, model: String): Int {
    if (!original) return ceil((chars ?: 0) / CharsPerToken.toDouble()).toInt()
    val base = mime.substringBefore(';').trim().lowercase()
    if (base in AiFileReading.Photos) return photo(provider, model)
    val n = (pages ?: 1).coerceAtLeast(1)
    return n * nativePerPage(provider, model)
  }

  private fun nativePerPage(provider: ProviderId?, model: String?): Int {
    val lower = model.orEmpty().lowercase()
    return when {
      provider == ProviderId.GEMINI || lower.startsWith("google/") -> if ("gemini-3" in lower) Gemini3PerPage else GeminiPerPage
      lower.startsWith("anthropic/") || "claude" in lower -> ClaudePerPage
      else -> OtherPerPage
    }
  }

  /** I gettoni di una foto per servizio: fissi su Gemini 3, altrove la stima di mezzo. */
  fun photo(provider: ProviderId?, model: String?): Int {
    val lower = model.orEmpty().lowercase()
    val gemini = provider == ProviderId.GEMINI || lower.startsWith("google/")
    return if (gemini && "gemini-3" in lower) Gemini3PerPhoto else PerPhoto
  }

  /**
   * I gettoni di una parte binaria di un messaggio (la storia: `HistoryCompactor`), per servizio e per grandezza o
   * pagine: una foto ([photo]); un PDF per le sue pagine, come lo legge quel servizio (Gemini in linea, OpenRouter col
   * parser che ne fa testo, Groq il testo dell'app al piu' 12.000 caratteri); un altro documento per i suoi byte. Fino
   * alla 4.0 ogni parte valeva 4.000 caratteri, comunque fosse grande.
   */
  fun part(part: ContentPart, provider: ProviderId? = null, model: String? = null): Int = when (part) {
    is ContentPart.Text -> ceil(part.text.length / CharsPerToken.toDouble()).toInt()
    is ContentPart.Image -> photo(provider, model)
    is ContentPart.Document -> {
      val mime = part.mime.substringBefore(';').trim().lowercase()
      if (mime != AiFileReading.Pdf) {
        ceil(part.bytes.size / CharsPerToken.toDouble()).toInt()
      } else {
        val pages = pdfPages(part.bytes)
        when (provider) {
          ProviderId.GEMINI -> pages * nativePerPage(provider, model)
          ProviderId.GROQ -> minOf(pages * ParsedPerPage, GroqPdfTextTokens)
          else -> pages * ParsedPerPage
        }
      }
    }
  }

  private val pageCache = java.util.Collections.synchronizedMap(java.util.WeakHashMap<ByteArray, Int>())
  private val PageObject = Regex("/Type\\s*/Page(?![a-zA-Z])")

  /**
   * Le pagine di un PDF, contate dagli oggetti `/Type /Page` (senza aprirlo); se sono in flussi compressi e non si
   * vedono, una pagina ogni 50 kB. Si ricordano per lo stesso array.
   */
  fun pdfPages(bytes: ByteArray): Int = pageCache.getOrPut(bytes) {
    val counted = PageObject.findAll(String(bytes, Charsets.ISO_8859_1)).count()
    if (counted > 0) counted else (bytes.size / 50_000).coerceAtLeast(1)
  }

  /**
   * La stima corretta dopo la prima domanda: i gettoni veri in ingresso ([promptTokens], dal fornitore) meno la stima del
   * resto ([restEstimate]: storia, sistema e domanda). Si salva con la chat e le domande dopo partono da li'.
   */
  fun corrected(promptTokens: Int, restEstimate: Int): Int = (promptTokens - restEstimate).coerceAtLeast(0)
}

/**
 * Il costo di una domanda tipica di Aria, **in un posto solo** (4.0, F9.12 e F9.13): sistema, strumenti e storia in
 * ingresso (6.000 gettoni), una risposta breve (600). Lo usano le parole dei modelli di `engine-ai-ui`
 * (`FluidModelWords.cost`, «Circa 0,3 centesimi a domanda») e il segno di costo dei file ([AiFileCost]).
 */
object AiModelCost {
  const val TypicalInputTokens = 6_000
  const val TypicalOutputTokens = 600

  /** I centesimi di dollaro di una domanda tipica con [model]; null se il prezzo non si sa o e' zero. */
  fun centsPerQuestion(model: ModelInfo?): Double? {
    val price = model?.pricePromptPerM?.takeIf { it > 0.0 } ?: return null
    return (TypicalInputTokens * price + TypicalOutputTokens * (model.priceCompletionPerM ?: price)) / 1_000_000.0 * 100.0
  }
}

/**
 * Il segno di costo di un modello per «Cosa vede Aria» (`files.cost`): le chiavi `free`, `low`, `medium`, `high`, senza
 * nomi ne' prezzi, dalla domanda tipica di [AiModelCost]; con un file a ogni domanda costa di piu', e «Cosa vede Aria» lo
 * dice a parole.
 */
object AiFileCost {
  const val Free = "free"
  const val Low = "low"
  const val Medium = "medium"
  const val High = "high"
  const val TypicalInputTokens = AiModelCost.TypicalInputTokens
  const val TypicalOutputTokens = AiModelCost.TypicalOutputTokens

  /** Il segno per [model] di [provider]; null se il prezzo non si sa e il servizio non ha un gratuito. */
  fun of(provider: ProviderId, model: ModelInfo?): String? {
    if (model?.free == true) return Free
    // Groq e Gemini con la chiave gratuita: gratis, con un tetto al giorno.
    val cents = AiModelCost.centsPerQuestion(model)
      ?: return if (provider == ProviderId.GROQ || provider == ProviderId.GEMINI) Free else null
    return when {
      cents < 0.5 -> Low
      cents < 5.0 -> Medium
      else -> High
    }
  }
}
