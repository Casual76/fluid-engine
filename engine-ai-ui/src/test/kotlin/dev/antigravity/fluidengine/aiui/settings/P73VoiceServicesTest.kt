package dev.antigravity.fluidengine.aiui.settings

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R38 · P-73 · Le regole pure del foglio della dettatura: fra quali servizi si sceglie, come cambia `sttOrder`, e il costo a
 * parole di un modello di trascrizione (mai per milione di token, perche' l'unita' di OpenRouter non e' certa).
 */
class P73VoiceServicesTest {
  private val stt = ModelInfo("whisper-large-v3-turbo", "Whisper", ModelKind.STT)
  private val withStt = ModelCatalogue(emptyList(), listOf(stt))
  private val withoutStt = ModelCatalogue(listOf(ModelInfo("m", "m", ModelKind.CHAT, supportsTools = true)), emptyList())
  private val verified = KeyState(present = true, verifiedAtMillis = 1L)

  private fun state(order: List<ProviderId>, catalogues: Map<ProviderId, ModelCatalogue?>, keys: Set<ProviderId> = catalogues.keys) =
    FluidAiSettingsState(
      settings = AiSettings(sttOrder = order),
      keys = keys.associateWith { verified },
      catalogues = catalogues.filterValues { it != null }.mapValues { it.value!! },
    )

  @Test fun iServiziSonoQuelliVerificatiCheTrascrivonoNellOrdineDellaVoce() {
    val s = state(
      order = listOf(ProviderId.GROQ, ProviderId.OPENROUTER),
      catalogues = mapOf(ProviderId.OPENROUTER to withStt, ProviderId.GROQ to withStt, ProviderId.GEMINI to withoutStt),
    )
    assertEquals(listOf(ProviderId.GROQ, ProviderId.OPENROUTER), s.voiceServices(ProviderId.GROQ))
  }

  @Test fun quelloInUsoCeSempreAncheSenzaModelli() {
    val s = state(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), mapOf(ProviderId.OPENROUTER to withoutStt, ProviderId.GROQ to withStt))
    assertEquals(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), s.voiceServices(ProviderId.OPENROUTER))
    assertEquals(listOf(ProviderId.GROQ), s.voiceServices(ProviderId.GROQ))
  }

  @Test fun unCatalogoNonAncoraLettoContaFraQuelliCheTrascrivono() {
    val s = FluidAiSettingsState(
      settings = AiSettings(sttOrder = listOf(ProviderId.MISTRAL)),
      keys = mapOf(ProviderId.MISTRAL to verified, ProviderId.GROQ to verified, ProviderId.GEMINI to KeyState(present = true, verifiedAtMillis = null)),
    )
    assertEquals("Mistral dall'ordine, poi Groq; Gemini non e' verificato", listOf(ProviderId.MISTRAL, ProviderId.GROQ), s.voiceServices(null))
  }

  @Test fun sceglierneUnoLoMetteInTestaASttOrder() {
    assertEquals(listOf(ProviderId.GROQ, ProviderId.OPENROUTER, ProviderId.MISTRAL),
      fluidSttOrderWith(listOf(ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.MISTRAL), ProviderId.GROQ))
    assertEquals("anche se non c'era", listOf(ProviderId.GEMINI, ProviderId.GROQ), fluidSttOrderWith(listOf(ProviderId.GROQ), ProviderId.GEMINI))
  }

  @Test fun ilCostoDiUnModelloDiTrascrizioneNonSiStimaPerToken() {
    // Un listino come quello di OpenRouter (pricing.prompt per un modello di trascrizione): niente centesimi a domanda.
    val priced = ModelInfo("openai/whisper-1", "Whisper", ModelKind.STT, pricePromptPerM = 100.0, priceCompletionPerM = 0.0, pricing = mapOf("prompt" to 0.0001))
    assertEquals("—", FluidModelWords.cost(priced, null, FluidAiSettingsStrings()))
    assertEquals("—", FluidModelWords.cost(priced, null, FluidAiSettingsStrings.english()))
  }
}
