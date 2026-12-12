package dev.antigravity.fluidengine.aiui.settings

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-73, dopo il riesame (D3; porta `RiesameP73VoiceChoiceTest`) · Nel foglio della dettatura un servizio si puo'
 * scegliere solo se, messo in testa a `sttOrder`, diventa davvero quello in uso. Con «Solo modelli gratuiti» acceso (di
 * serie) Groq con la fatturazione non dichiarata non vince su OpenRouter, che ha un gratuito: prima il foglio lo offriva e il
 * tocco non cambiava niente. Ora e' una riga spenta col perche'.
 */
class P73VoiceChoiceTest {
  private val fish = ModelInfo("fish-audio/transcribe-2-pro:free", "Transcribe 2 Pro", ModelKind.STT, free = true, pricing = mapOf("prompt" to 0.0, "completion" to 0.0))
  private val openRouter = ModelCatalogue(emptyList(), listOf(fish))
  private val groq = ModelCatalogue(emptyList(), listOf(ModelInfo("whisper-large-v3-turbo", "Whisper", ModelKind.STT)))

  private fun state(order: List<ProviderId>, freeOnly: Boolean, groqBilling: AiKeyBilling = AiKeyBilling.Unknown) = FluidAiSettingsState(
    settings = AiSettings(sttOrder = order, modelStyle = AiModelStyleChoice(freeOnly = freeOnly)),
    keys = mapOf(
      ProviderId.OPENROUTER to KeyState(present = true, verifiedAtMillis = 1L),
      ProviderId.GROQ to KeyState(present = true, verifiedAtMillis = 1L, billing = groqBilling),
    ),
    catalogues = mapOf(ProviderId.OPENROUTER to openRouter, ProviderId.GROQ to groq),
  )

  /** Ogni servizio sceglibile, toccato, diventa quello in uso: la spunta si sposta. */
  private fun assertEveryChoiceMovesTheCheck(s: FluidAiSettingsState) {
    val current = s.voiceProvider()
    for (service in s.voiceServices(current).filter { s.voiceChoosable(it, current) }) {
      val after = s.copy(settings = s.settings.copy(sttOrder = fluidSttOrderWith(s.settings.sttOrder, service)))
      assertEquals("toccato $service", service, after.voiceProvider())
    }
  }

  @Test fun senzaSoloGratuitiLaSceltaVale() {
    val s = state(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), freeOnly = false)
    assertEquals(ProviderId.OPENROUTER, s.voiceProvider())
    assertTrue(s.voiceChoosable(ProviderId.GROQ, ProviderId.OPENROUTER))
    assertEveryChoiceMovesTheCheck(s)
  }

  @Test fun conSoloGratuitiGroqEOffertoMaSpentoColPerche() {
    val s = state(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), freeOnly = true)
    val current = s.voiceProvider()
    assertEquals(ProviderId.OPENROUTER, current)
    assertTrue("il foglio lo mostra ancora", ProviderId.GROQ in s.voiceServices(current))
    assertFalse("ma spento", s.voiceChoosable(ProviderId.GROQ, current))
    assertEquals("fatturazione non dichiarata", R.string.fluid_stt_service_check_billing, s.voiceBlockedReason(ProviderId.GROQ))
    assertTrue("quello in uso si sceglie sempre", s.voiceChoosable(ProviderId.OPENROUTER, current))
    assertEveryChoiceMovesTheCheck(s)
  }

  @Test fun conSoloGratuitiUnaChiaveAPagamentoNonHaGratuiti() {
    val s = state(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), freeOnly = true, groqBilling = AiKeyBilling.Billing)
    assertFalse(s.voiceChoosable(ProviderId.GROQ, s.voiceProvider()))
    assertEquals(R.string.fluid_stt_service_no_free, s.voiceBlockedReason(ProviderId.GROQ))
  }

  @Test fun conSoloGratuitiEUnaChiaveGratuitaGroqVale() {
    val s = state(listOf(ProviderId.OPENROUTER, ProviderId.GROQ), freeOnly = true, groqBilling = AiKeyBilling.Free)
    assertTrue(s.voiceChoosable(ProviderId.GROQ, s.voiceProvider()))
    assertEveryChoiceMovesTheCheck(s)
  }
}
