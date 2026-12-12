package dev.antigravity.fluidengine.aiui.settings

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TranscriptionModels
import dev.antigravity.fluidengine.aiui.R

internal fun FluidAiSettingsState.voiceCost(provider: ProviderId, model: String): Int {
  val catalogue = catalogues[provider]
  val billing = keys[provider]?.billing ?: AiKeyBilling.Unknown
  return when (TranscriptionModels.cost(provider, billing, model, catalogue)) {
    AiKeyCost.Ask -> R.string.fluid_stt_unknown_billing
    AiKeyCost.Unavailable -> R.string.fluid_stt_unavailable
    AiKeyCost.Free -> R.string.fluid_stt_free
    AiKeyCost.Paid -> {
      val rates = catalogue?.stt?.singleOrNull { it.id == model }?.pricing.orEmpty()
      if (provider == ProviderId.OPENROUTER && listOf("audio", "request").none { (rates[it] ?: -1.0) > 0.0 }) {
        R.string.fluid_stt_unknown_price
      } else R.string.fluid_stt_paid
    }
  }
}

internal fun FluidAiSettingsState.voiceModels(id: ProviderId) =
  TranscriptionModels.selectable(id, settings, keys[id]?.billing ?: AiKeyBilling.Unknown, catalogues[id])

internal fun FluidAiSettingsState.voiceModel(id: ProviderId) =
  TranscriptionModels.select(id, settings, keys[id]?.billing ?: AiKeyBilling.Unknown, catalogues[id])

/** Il primo modello utilizzabile, poi il servizio su cui chiedere la fatturazione o ripristinare una scelta. */
internal fun FluidAiSettingsState.voiceProvider(): ProviderId? {
  val order = settings.sttOrder.filter { it in verified && catalogues[it]?.stt?.isNotEmpty() != false }
  val candidates = order.filter { voiceModel(it) != null }
  return candidates.firstOrNull { !settings.modelStyle.freeOnly || voiceCost(it, voiceModel(it)!!) == R.string.fluid_stt_free }
    ?: candidates.firstOrNull() ?: order.firstOrNull { voiceModels(it).isNotEmpty() } ?: order.firstOrNull()
}

internal val FluidAiSettingsState.chatServices: Set<ProviderId>
  get() = verified.filterTo(linkedSetOf()) { it != ProviderId.MISTRAL && catalogues[it]?.chat?.isNotEmpty() != false }
