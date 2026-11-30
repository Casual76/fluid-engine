package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidModelTip
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsState
import dev.antigravity.fluidengine.aiui.settings.FluidModelQuota
import dev.antigravity.fluidengine.aiui.settings.FluidModelWords
import dev.antigravity.fluidengine.aiui.settings.FluidOpenRouterQuota
import dev.antigravity.fluidengine.aiui.settings.fluidAiPrimaryService
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.12 · Le parole dei modelli: nomi umani al posto dei codici, cosa sa fare, il costo a parole («Gratis · oggi 12 di
 * 1.000», «Circa 0,3 centesimi a domanda»; Alessio, domanda 6), e quando compare il consiglio in chat (una volta; domanda 4).
 */
class FluidModelWordsTest {

  private val italian = FluidAiSettingsStrings()

  @Test
  fun `i codici dei modelli diventano nomi da leggere`() {
    assertEquals("Qwen 3.8 27B", FluidModelWords.humanize("qwen/qwen3.8-27b"))
    assertEquals("GPT-OSS 20B", FluidModelWords.humanize("openai/gpt-oss-20b"))
    assertEquals("GPT-OSS 120B", FluidModelWords.humanize("openai/gpt-oss-120b"))
    assertEquals("Whisper Large v3", FluidModelWords.humanize("whisper-large-v3"))
    assertEquals("Gemma 4 26B A4B", FluidModelWords.humanize("google/gemma-4-26b-a4b-it:free"))
    assertEquals("Nemotron 3 Ultra 550B A55B", FluidModelWords.humanize("nvidia/nemotron-3-ultra-550b-a55b:free"))
    // Un nome da catalogo resta quello, senza il fornitore davanti e senza «(free)».
    assertEquals("Nemotron 3.5 Super VL", FluidModelWords.humanize("NVIDIA: Nemotron 3.5 Super VL (free)"))
    assertEquals("Gemini 3.6 Flash", FluidModelWords.humanize("Gemini 3.6 Flash"))
  }

  @Test
  fun `il router dei gratuiti si chiama per quello che fa`() {
    assertEquals("Gratuiti a rotazione", FluidModelWords.name(ProviderId.OPENROUTER, "openrouter/free", null, italian))
    assertEquals("Scelta automatica di OpenRouter", FluidModelWords.name(ProviderId.OPENROUTER, "openrouter/auto", null, italian))
    assertEquals("Rotating free models", FluidModelWords.name(ProviderId.OPENROUTER, "openrouter/free", null, FluidAiSettingsStrings.english()))
    // Il nome del catalogo vince sul codice.
    val catalogue = ModelCatalogue(listOf(ModelInfo("gemini-3.6-pro", "Gemini 3.6 Pro", ModelKind.CHAT)), emptyList())
    assertEquals("Gemini 3.6 Pro", FluidModelWords.name(ProviderId.GEMINI, "gemini-3.6-pro", catalogue, italian))
  }

  @Test
  fun `il costo si dice a parole`() {
    val paid = ModelInfo("minimax/minimax-m3", "MiniMax M3", ModelKind.CHAT, pricePromptPerM = 0.30, priceCompletionPerM = 1.20)
    // 6.000 gettoni a 0,30 $ e 600 a 1,20 $ al milione: 0,252 centesimi.
    assertEquals("Circa 0,3 centesimi a domanda", FluidModelWords.cost(paid, null, italian))
    assertEquals("About 0.3 cents per question", FluidModelWords.cost(paid, null, FluidAiSettingsStrings.english()))
    val cheap = paid.copy(pricePromptPerM = 0.01, priceCompletionPerM = 0.02)
    assertEquals("Meno di 0,1 centesimi a domanda", FluidModelWords.cost(cheap, null, italian))
    val free = ModelInfo("x:free", "X", ModelKind.CHAT, free = true)
    assertEquals("Gratis · oggi 12 di 1000", FluidModelWords.cost(free, FluidModelQuota(12, 1000), italian).replace(".", ""))
    assertEquals("Gratis, con un tetto al giorno", FluidModelWords.cost(free, null, italian))
    assertEquals("Gratis, con un tetto al giorno", FluidModelWords.cost(null, null, italian))
  }

  @Test
  fun `la quota viene dai dati che la pagina ha gia'`() {
    val free = ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, free = true)
    val paid = ModelInfo("minimax/minimax-m3", "MiniMax M3", ModelKind.CHAT, pricePromptPerM = 0.3)
    val log = AiRequestLog(
      startedAtMillis = 0, question = "?", mode = AskMode.TEXT, provider = ProviderId.GROQ, model = "qwen/qwen3.8-27b",
      switchedTo = emptyList(), groups = emptyList(), classifierUsed = false, tools = emptyList(), steps = 1, usage = null,
      durationMillis = 1, outcome = "ok", error = null, rateLimit = RateLimitInfo(limitRequests = 1000, remainingRequests = 988), waitedSeconds = 0,
    )
    val state = FluidAiSettingsState(
      catalogues = mapOf(ProviderId.OPENROUTER to ModelCatalogue(listOf(free, paid), emptyList())),
      openRouterQuota = FluidOpenRouterQuota(used = 8, cap = 50),
      recent = listOf(log),
    )
    assertEquals(FluidModelQuota(8, 50), FluidModelWords.quota(state, ProviderId.OPENROUTER, "openrouter/free"))
    assertNull("un modello a pagamento non ha il tetto dei gratuiti", FluidModelWords.quota(state, ProviderId.OPENROUTER, "minimax/minimax-m3"))
    assertEquals(FluidModelQuota(12, 1000), FluidModelWords.quota(state, ProviderId.GROQ, "qwen/qwen3.8-27b"))
    assertNull(FluidModelWords.quota(state, ProviderId.GEMINI, "gemini-3.6-flash"))
  }

  @Test
  fun `cosa sa fare un modello`() {
    val router = ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, supportsVision = true, free = true)
    assertEquals(listOf("Cambia a ogni domanda", "Vede le foto"), FluidModelWords.traits(ProviderId.OPENROUTER, router, italian))
    val gemini = ModelInfo("gemini-3.6-pro", "Gemini 3.6 Pro", ModelKind.CHAT, supportsReasoning = true, supportsVision = true, supportsDocuments = true)
    assertEquals(listOf("Vede le foto", "Legge i PDF", "Pensa"), FluidModelWords.traits(ProviderId.GEMINI, gemini, italian))
  }

  @Test
  fun `un servizio per tutti i compiti, il primo verificato dell'ordine`() {
    val keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L), ProviderId.OPENROUTER to KeyState(true, 1L))
    assertEquals(ProviderId.GEMINI, fluidAiPrimaryService(FluidAiSettingsState(keys = keys)))
    val order = AiSettings(chatOrder = listOf(ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.GEMINI))
    assertEquals(ProviderId.OPENROUTER, fluidAiPrimaryService(FluidAiSettingsState(settings = order, keys = keys)))
    assertNull(fluidAiPrimaryService(FluidAiSettingsState()))
  }

  @Test
  fun `il consiglio in chat compare una volta, dopo cinque risposte, a chi non ha mai scelto`() {
    val never = AiModelStyleChoice()
    assertFalse(FluidModelTip.shouldShow(never, answers = 4))
    assertTrue(FluidModelTip.shouldShow(never, answers = 5))
    assertFalse("gia' comparso", FluidModelTip.shouldShow(never.copy(tipShown = true), answers = 9))
    assertFalse("ha scelto", FluidModelTip.shouldShow(never.copy(style = AiModelStyle.FAST, chosenAtMillis = 1L), answers = 9))
    assertTrue(FluidModelTip.rotating(ProviderId.OPENROUTER, "openrouter/free"))
    assertFalse(FluidModelTip.rotating(ProviderId.GROQ, "qwen/qwen3.8-27b"))
  }

  @Test
  fun `gli stili hanno un nome e una frase, e Su misura quando non ce n'e' uno`() {
    assertEquals("Svelta", FluidModelWords.style(AiModelStyle.FAST, italian))
    assertEquals("Equilibrata", FluidModelWords.style(AiModelStyle.BALANCED, italian))
    assertEquals("Accurata", FluidModelWords.style(AiModelStyle.ACCURATE, italian))
    assertEquals("Su misura", FluidModelWords.style(null, italian))
  }
}
