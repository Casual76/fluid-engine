package dev.antigravity.fluidengine.aiui.settings

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiModelFix
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.provider.AiModelCost
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelRouting
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.fluidFormat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.Locale

/** La quota di oggi di un modello, quando il servizio la dice: quante domande usate, e il tetto. */
data class FluidModelQuota(val used: Int, val limit: Int)

/**
 * Le parole dei modelli per la persona (4.0, F9.12): un nome umano invece del codice («Qwen 3.8 27B», non
 * `qwen/qwen3.8-27b`; «Gratuiti a rotazione», non `openrouter/free`), cosa sa fare, e quanto costa **a parole** («Gratis ·
 * oggi 12 di 1.000», «Circa 0,3 centesimi a domanda»; scelta di Alessio del 29/11, domanda 6). Il codice del modello resta
 * nei dettagli del catalogo. Pure: provate in `FluidModelWordsTest`.
 *
 * Senza parole passate (F8.53) usano quelle della lingua del processo ([FluidLanguage.current]); i componenti
 * dell'engine passano sempre le loro.
 */
object FluidModelWords {

  /**
   * La domanda tipica di Aria per stimare il costo: sistema, strumenti e storia in ingresso, una risposta breve. F9.13: i
   * numeri e il conto stanno in un posto solo, `AiModelCost` di `engine-ai`, che usa anche il segno di costo dei file.
   */
  const val TYPICAL_INPUT_TOKENS = AiModelCost.TypicalInputTokens
  const val TYPICAL_OUTPUT_TOKENS = AiModelCost.TypicalOutputTokens

  private val brands = mapOf(
    "qwen" to "Qwen", "gpt" to "GPT", "oss" to "OSS", "llama" to "Llama", "gemini" to "Gemini", "gemma" to "Gemma",
    "whisper" to "Whisper", "nemotron" to "Nemotron", "minimax" to "MiniMax", "deepseek" to "DeepSeek", "mistral" to "Mistral",
    "kimi" to "Kimi", "glm" to "GLM", "claude" to "Claude", "flash" to "Flash", "pro" to "Pro", "lite" to "Lite",
    "large" to "Large", "turbo" to "Turbo", "instant" to "Instant", "super" to "Super", "ultra" to "Ultra",
    "lightning" to "Lightning", "vl" to "VL", "nano" to "Nano", "mini" to "Mini", "omni" to "Omni", "versatile" to "Versatile",
    "transcribe" to "Transcribe", "scout" to "Scout", "maverick" to "Maverick", "reasoning" to "Reasoning",
  )
  private val size = Regex("^(a)?(\\d+(?:\\.\\d+)?)([bm])$")
  private val brandWithVersion = Regex("^([a-z]+)(\\d+(?:\\.\\d+)*)$")

  /** Il nome umano di un modello: dal catalogo se c'e' un nome vero, se no dal codice. */
  fun name(provider: ProviderId, id: String, catalogue: ModelCatalogue?, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): String {
    if (ModelRouting.isRouter(provider, id)) return if (id == AiDefaults.OPENROUTER_FREE_ROUTER) strings.nameFreeRouter else strings.nameAutoRouter
    val display = (catalogue?.chat?.firstOrNull { it.id == id } ?: catalogue?.stt?.firstOrNull { it.id == id })?.displayName
    return humanize(display?.takeIf { it != id } ?: id)
  }

  /**
   * Un nome da catalogo o un codice resi leggibili: senza il fornitore davanti («NVIDIA: …», «openai/…») e senza
   * «(free)» o «:free», con le famiglie e le misure scritte come le scrivono loro («GPT-OSS 120B»).
   */
  fun humanize(raw: String): String {
    var text = raw.trim()
    if (": " in text) text = text.substringAfter(": ")
    text = text.removeSuffix(" (free)").removeSuffix(":free").trim()
    // Un nome gia' umano (ha spazi): solo ripulito.
    if (' ' in text) return text
    text = text.substringAfterLast('/')
    val words = text.split('-', '_').filter { it.isNotBlank() }.flatMap { token -> word(token.lowercase()) }
    val joined = words.joinToString(" ")
    return joined.replace("GPT OSS", "GPT-OSS").ifBlank { raw }
  }

  private fun word(token: String): List<String> {
    brands[token]?.let { return listOf(it) }
    size.matchEntire(token)?.let { m -> return listOf((if (m.groupValues[1].isNotEmpty()) "A" else "") + m.groupValues[2] + m.groupValues[3].uppercase()) }
    // Una versione («v3», «3.5») resta com'e': prima di leggerla come famiglia piu' numero («V 3»).
    if (token.matches(Regex("^v\\d+$")) || token.matches(Regex("^\\d+(\\.\\d+)*$"))) return listOf(token)
    brandWithVersion.matchEntire(token)?.let { m ->
      val brand = brands[m.groupValues[1]] ?: m.groupValues[1].replaceFirstChar { it.uppercase() }
      return listOf(brand, m.groupValues[2])
    }
    if (token == "it" || token == "free") return emptyList()
    return listOf(token.replaceFirstChar { it.uppercase() })
  }

  /** Cosa sa fare, in poche parole: vede le foto, legge i PDF, pensa; per un router, che cambia a ogni domanda. */
  fun traits(provider: ProviderId, model: ModelInfo, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): List<String> = buildList {
    if (ModelRouting.isRouter(provider, model.id)) add(strings.traitRotates)
    if (AiModelStyles.sees(provider, model)) add(strings.traitSees)
    if (model.supportsDocuments) add(strings.traitPdf)
    if (model.supportsReasoning) add(strings.traitThinks)
  }

  /**
   * Quanto costa, a parole. La quota del giorno se il servizio la dice; per un modello a pagamento il costo di una domanda
   * tipica ([TYPICAL_INPUT_TOKENS], [TYPICAL_OUTPUT_TOKENS]) in centesimi; se no «Gratis, con un tetto al giorno»: Groq e
   * Gemini con la chiave gratuita, e i gratuiti di OpenRouter.
   */
  fun cost(model: ModelInfo?, quota: FluidModelQuota?, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): String {
    // Senza chiave e provider il prezzo della voce non si può dedurre dai gettoni della chat. P-73: nemmeno al minuto
    // d'audio, perche' OpenRouter non dice in che unita' sta `pricing.prompt` di un modello di trascrizione (al secondo
    // per alcuni fornitori, per token per altri); il costo della voce lo dice `voiceCost`, a parole.
    if (model?.kind == dev.antigravity.fluidengine.ai.provider.ModelKind.STT) return "—"
    val cents = AiModelCost.centsPerQuestion(model)
    return when {
      cents != null -> if (cents < 0.1) strings.costUnderTenth else fluidFormat(strings.costPerQuestion, decimal(cents, strings))
      quota != null -> fluidFormat(strings.costQuota, quota.used, quota.limit)
      else -> strings.costFreeTier
    }
  }

  private fun decimal(cents: Double, strings: FluidAiSettingsStrings): String {
    val rounded = if (cents >= 10) String.format(Locale.ROOT, "%.0f", cents) else String.format(Locale.ROOT, "%.1f", cents)
    return rounded.replace(".", strings.decimalSeparator)
  }

  /**
   * La quota di oggi di [model] su [provider], dai dati che la sezione ha gia': i gratuiti di OpenRouter dal conteggio del
   * giorno ([FluidAiSettingsState.openRouterQuota]); Groq dalle intestazioni dell'ultima richiesta a quel modello (le
   * richieste al giorno). Gemini non la dice: null.
   */
  fun quota(state: FluidAiSettingsState, provider: ProviderId, model: String?): FluidModelQuota? {
    if (model == null) return null
    return when (provider) {
      ProviderId.OPENROUTER -> {
        val info = state.catalogues[provider]?.chat?.firstOrNull { it.id == model }
        state.openRouterQuota?.takeIf { info?.free == true || ModelRouting.isRouter(provider, model) }?.let { FluidModelQuota(it.used, it.cap) }
      }
      ProviderId.GROQ -> state.recent.firstOrNull { it.provider == provider && it.model == model && it.rateLimit?.limitRequests != null }?.rateLimit?.let { limit ->
        val total = limit.limitRequests ?: return@let null
        FluidModelQuota((total - (limit.remainingRequests ?: total)).coerceAtLeast(0), total)
      }
      ProviderId.GEMINI, ProviderId.MISTRAL -> null
    }
  }

  /** Il nome di uno stile. */
  fun style(style: AiModelStyle?, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): String = when (style) {
    AiModelStyle.FAST -> strings.styleFast
    AiModelStyle.BALANCED -> strings.styleBalanced
    AiModelStyle.ACCURATE -> strings.styleAccurate
    null -> strings.styleCustom
  }

  /** La frase di uno stile. */
  fun styleDetail(style: AiModelStyle?, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): String = when (style) {
    AiModelStyle.FAST -> strings.styleFastDetail
    AiModelStyle.BALANCED -> strings.styleBalancedDetail
    AiModelStyle.ACCURATE -> strings.styleAccurateDetail
    null -> strings.styleCustomDetail
  }

  /**
   * R6-C2b · La frase breve di «Su misura» dopo un interruttore: i modelli scelti a mano restano, e per ogni compito cambiato
   * perché non rispettava più la scelta il compito, il motivo e il modello nuovo. «Tengo i modelli che hai scelto.
   * «Conversare» era a pagamento: ora usa Gratuiti a rotazione.»
   */
  fun customNote(fixes: List<AiModelFix>, provider: ProviderId, catalogue: ModelCatalogue?, strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(FluidLanguage.current)): String =
    (listOf(strings.customKept) + fixes.map { fix ->
      val task = when (fix.tier) {
        ModelTier.CHAT -> strings.taskChat
        ModelTier.DEEP -> strings.taskDeep
        ModelTier.ROUTER -> strings.taskRouter
      }
      val format = if (fix.reason == AiModelFix.Reason.Paid) strings.customFixPaid else strings.customFixSees
      fluidFormat(format, task, name(provider, fix.to, catalogue, strings))
    }).joinToString(" ")
}
