package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiKeyUse
import dev.antigravity.fluidengine.ai.keys.AiSettings

/** Regola comune del selettore, della fabbrica e del controllo sul modello effettivo. */
object TranscriptionModels {
  fun cost(id: ProviderId, billing: AiKeyBilling, model: String, catalogue: ModelCatalogue?): AiKeyCost {
    if (catalogue != null && (catalogue.sttRetryAtMillis != null || catalogue.stt.none { it.id == model })) {
      return AiKeyCost.Unavailable
    }
    val supportedFree = when (id) {
      ProviderId.GROQ -> model == AiDefaults.GROQ_STT || model == "whisper-large-v3-turbo"
      ProviderId.GEMINI -> model.removePrefix("models/") == AiDefaults.GEMINI_STT
      ProviderId.OPENROUTER -> AiFreeOnly.isFreeStt(model, catalogue)
      ProviderId.MISTRAL -> false
    }
    val key = AiFreeOnly.cost(id, billing, AiKeyUse.LongJob, supportedFree)
    return if (!supportedFree && key == AiKeyCost.Free) AiKeyCost.Paid else key
  }

  /** Con filtro attivo Ask serve per chiedere la dichiarazione solo in mancanza di un gratuito. */
  fun select(id: ProviderId, settings: AiSettings, billing: AiKeyBilling, catalogue: ModelCatalogue?): String? {
    val saved = settings.sttModels[id]
    val preferred = saved ?: AiDefaults.sttModel(id)
    val models = catalogue?.stt?.map { it.id } ?: listOf(preferred)
    val order = if (preferred in models) listOf(preferred) + models.filterNot { it == preferred } else models
    fun price(model: String) = cost(id, billing, model, catalogue)
    if (saved != null && saved !in models) return order.firstOrNull { price(it) == AiKeyCost.Free }
    if (settings.modelStyle.freeOnly) {
      return order.firstOrNull { price(it) == AiKeyCost.Free }
        ?: order.firstOrNull { price(it) == AiKeyCost.Ask }
    }
    return order.firstOrNull { price(it) != AiKeyCost.Unavailable }
  }

  fun selectable(id: ProviderId, settings: AiSettings, billing: AiKeyBilling, catalogue: ModelCatalogue?): List<ModelInfo> =
    catalogue?.stt.orEmpty().filter {
      val cost = cost(id, billing, it.id, catalogue)
      cost != AiKeyCost.Unavailable && (!settings.modelStyle.freeOnly || cost == AiKeyCost.Free)
    }
}
