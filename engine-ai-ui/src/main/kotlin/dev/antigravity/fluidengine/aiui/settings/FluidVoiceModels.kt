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

/**
 * P-73 · I servizi fra cui scegliere la dettatura: quelli con una chiave verificata che sanno trascrivere (un catalogo con
 * modelli di trascrizione, o non ancora letto), nell'ordine di `sttOrder` e poi in quello di serie. Quello in uso
 * ([current]) c'e' sempre, anche col catalogo vuoto: e' il servizio di cui il foglio dice che non ha modelli.
 */
internal fun FluidAiSettingsState.voiceServices(current: ProviderId?): List<ProviderId> =
  (settings.sttOrder + ProviderId.transcriptionOrder).distinct().filter {
    it in verified && (it == current || catalogues[it]?.stt?.isNotEmpty() != false)
  }

/** P-73 · La dettatura passa a [chosen]: in testa a `sttOrder`, gli altri dopo nell'ordine di prima. */
internal fun fluidSttOrderWith(order: List<ProviderId>, chosen: ProviderId): List<ProviderId> =
  listOf(chosen) + order.filter { it != chosen }

/**
 * P-73, dopo il riesame (D3) · [service] si puo' scegliere per la dettatura: messo in testa a `sttOrder` diventa davvero il
 * servizio in uso ([voiceProvider]) col filtro di adesso. Quello in uso ([current]) si puo' scegliere sempre. Con «Solo
 * modelli gratuiti» acceso, che e' di serie, un servizio senza un modello gratuito certo non vince su uno che ce l'ha:
 * toccarlo cambiava `sttOrder` e lasciava in uso l'altro, con la spunta ferma.
 */
internal fun FluidAiSettingsState.voiceChoosable(service: ProviderId, current: ProviderId?): Boolean =
  service == current || copy(settings = settings.copy(sttOrder = fluidSttOrderWith(settings.sttOrder, service))).voiceProvider() == service

/**
 * P-73, dopo il riesame (D3) · Perche' [service] non si puo' scegliere, come risorsa della riga spenta: il catalogo aspetta
 * il rinfresco, e intanto ogni modello e' indisponibile, gratuito compreso (dopo il ricontrollo, R2: prima diceva «Nessun
 * modello gratuito»); il modello c'e' ma la chiave non dice se e' gratuita; nessun modello gratuito con «Solo modelli
 * gratuiti»; nessun modello.
 */
internal fun FluidAiSettingsState.voiceBlockedReason(service: ProviderId): Int {
  val model = voiceModel(service)
  return when {
    catalogues[service]?.sttRetryAtMillis != null -> R.string.fluid_stt_unavailable
    model != null && voiceCost(service, model) == R.string.fluid_stt_unknown_billing -> R.string.fluid_stt_service_check_billing
    settings.modelStyle.freeOnly -> R.string.fluid_stt_service_no_free
    else -> R.string.fluid_stt_unavailable
  }
}

internal val FluidAiSettingsState.chatServices: Set<ProviderId>
  get() = verified.filterTo(linkedSetOf()) { it != ProviderId.MISTRAL && catalogues[it]?.chat?.isNotEmpty() != false }
