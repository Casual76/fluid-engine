package dev.antigravity.fluidengine.aiui.settings

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import org.junit.Assert.*
import org.junit.Test

class R38P8VoiceSettingsTest {
  @Test fun noFreePromiseForAnUnknownOrPaidTranscription() {
    val prices = listOf(emptyMap(), mapOf("audio" to 0.001), mapOf("request" to 0.002))
    for (pricing in prices) for (strings in listOf(FluidAiSettingsStrings(), FluidAiSettingsStrings.english())) {
      val model = ModelInfo("speech", "speech", ModelKind.STT, pricing = pricing)
      assertNotEquals(strings.costFreeTier, FluidModelWords.cost(model, null, strings))
    }
  }

  @Test fun voiceSettingsStayReachableWithoutChat() {
    val state = FluidAiSettingsState(keys = mapOf(ProviderId.MISTRAL to KeyState(true, 1)))
    assertNull(fluidAiPrimaryService(state))
    assertTrue(fluidAiShowsModels(state, FluidAiSettingsOptions(models = true, transcription = true)))
    assertFalse(fluidAiShowsModels(state, FluidAiSettingsOptions(models = true, transcription = false)))
    assertFalse(state.enabled)
  }

  @Test fun freeOnlyAndEffectiveProvider() {
    val groq = ProviderId.GROQ
    val gemini = ProviderId.GEMINI
    val router = ProviderId.OPENROUTER
    val id = "openai/whisper-1"
    val catalog = ModelCatalogue(emptyList(), listOf(ModelInfo(id, id, ModelKind.STT)))
    val state = FluidAiSettingsState(
      settings = AiSettings(sttOrder = listOf(router, groq, gemini)),
      keys = mapOf(groq to KeyState(true, 1), gemini to KeyState(true, 2, AiKeyBilling.Free), router to KeyState(true, 3)),
      catalogues = mapOf(router to catalog),
    )
    assertEquals(gemini, state.voiceProvider())
    assertTrue(state.voiceModels(router).isEmpty())
    val all = state.copy(settings = state.settings.copy(modelStyle = AiModelStyleChoice(freeOnly = false)))
    assertEquals(router, all.voiceProvider())
    assertEquals(id, all.voiceModel(router))
    assertEquals(listOf(id), all.voiceModels(router).map { it.id })
    assertNull(all.copy(settings = all.settings.copy(sttModels = mapOf(router to "removed"))).voiceModel(router))
    val mixed = state.copy(keys = mapOf(groq to KeyState(true, 1), ProviderId.MISTRAL to KeyState(true, 2)))
    assertEquals(groq, fluidAiPrimaryService(mixed))
  }
}
