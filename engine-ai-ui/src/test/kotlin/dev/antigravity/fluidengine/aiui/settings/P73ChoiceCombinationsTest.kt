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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-73, dopo il ricontrollo (R2; porta `RicontrolloP73ChoiceTest` del revisore) · Tutte le combinazioni di tre servizi
 * verificati (OpenRouter, Groq, Gemini), fatturazione, catalogo, filtro e ordine: il servizio in uso non e' mai spento; un
 * servizio acceso, toccato, diventa quello in uso; uno spento, toccato, non cambierebbe niente; e il perche' corrisponde alla
 * causa. Con il catalogo in attesa del rinfresco (`sttRetryAtMillis`) ogni modello e' indisponibile, gratuito compreso: il
 * perche' e' «Nessun modello di trascrizione disponibile», non «Nessun modello gratuito». Prima lo era in 2142 righe su 6804.
 * Per le righe col catalogo non in attesa la prova stampa un'impronta dei perche', da confrontare prima e dopo.
 */
class P73ChoiceCombinationsTest {
  private val fish = ModelInfo("fish-audio/transcribe-2-pro:free", "Transcribe 2 Pro", ModelKind.STT, free = true, pricing = mapOf("prompt" to 0.0, "completion" to 0.0))
  private val whisperOr = ModelInfo("openai/whisper-1", "Whisper", ModelKind.STT, pricing = mapOf("prompt" to 0.0001))

  private fun catalogues(p: ProviderId): List<Pair<String, ModelCatalogue?>> = when (p) {
    ProviderId.OPENROUTER -> listOf(
      "nonletto" to null,
      "gratis" to ModelCatalogue(emptyList(), listOf(fish, whisperOr)),
      "pagamento" to ModelCatalogue(emptyList(), listOf(whisperOr)),
      "attesa" to ModelCatalogue(emptyList(), listOf(fish, whisperOr), sttRetryAtMillis = 0L),
    )
    ProviderId.GROQ -> listOf(
      "nonletto" to null,
      "turbo" to ModelCatalogue(emptyList(), listOf(ModelInfo("whisper-large-v3-turbo", "Whisper", ModelKind.STT))),
      "attesa" to ModelCatalogue(emptyList(), listOf(ModelInfo("whisper-large-v3-turbo", "Whisper", ModelKind.STT)), sttRetryAtMillis = 0L),
    )
    else -> listOf(
      "nonletto" to null,
      "flash" to ModelCatalogue(emptyList(), listOf(ModelInfo("models/gemini-2.5-flash", "Flash", ModelKind.STT))),
      "altro" to ModelCatalogue(emptyList(), listOf(ModelInfo("models/gemini-x-pro", "Pro", ModelKind.STT))),
    )
  }

  private fun <T> permutations(list: List<T>): List<List<T>> =
    if (list.size <= 1) listOf(list) else list.flatMap { x -> permutations(list - x).map { listOf(x) + it } }

  @Test fun tutteLeCombinazioni() {
    val providers = listOf(ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.GEMINI)
    val billings = listOf(AiKeyBilling.Unknown, AiKeyBilling.Free, AiKeyBilling.Billing)
    var states = 0
    var rows = 0
    var disabled = 0
    val reasons = mutableMapOf<String, Int>()
    var others = 17
    val imprecise = mutableListOf<String>()
    val failures = mutableListOf<String>()
    for (freeOnly in listOf(true, false)) for (order in permutations(providers))
      for (bo in billings) for (bg in billings) for (bm in billings)
        for (co in catalogues(ProviderId.OPENROUTER)) for (cg in catalogues(ProviderId.GROQ)) for (cm in catalogues(ProviderId.GEMINI)) {
          val billing = mapOf(ProviderId.OPENROUTER to bo, ProviderId.GROQ to bg, ProviderId.GEMINI to bm)
          val cats = mapOf(ProviderId.OPENROUTER to co, ProviderId.GROQ to cg, ProviderId.GEMINI to cm)
          val s = FluidAiSettingsState(
            settings = AiSettings(sttOrder = order, modelStyle = AiModelStyleChoice(freeOnly = freeOnly)),
            keys = providers.associateWith { KeyState(present = true, verifiedAtMillis = 1L, billing = billing.getValue(it)) },
            catalogues = cats.mapNotNull { (k, v) -> v.second?.let { k to it } }.toMap(),
          )
          states++
          val current = s.voiceProvider()
          val services = s.voiceServices(current)
          val label = "freeOnly=$freeOnly order=$order billing=$billing cat=${cats.mapValues { it.value.first }} current=$current"
          if (current != null && current in services && !s.voiceChoosable(current, current)) failures += "in uso spento: $label"
          for (service in services) {
            rows++
            val after = s.copy(settings = s.settings.copy(sttOrder = fluidSttOrderWith(s.settings.sttOrder, service))).voiceProvider()
            val choosable = s.voiceChoosable(service, current)
            if (choosable && service != current && after != service) failures += "acceso ma inutile $service: $label"
            if (!choosable && after == service) failures += "spento ma vincerebbe $service: $label"
            if (!choosable && after != current) failures += "spento ma il tocco cambierebbe in $after $service: $label"
            if (!choosable) {
              disabled++
              val reason = s.voiceBlockedReason(service)
              val name = when (reason) {
                R.string.fluid_stt_service_check_billing -> "verifica fatturazione"
                R.string.fluid_stt_service_no_free -> "nessun gratuito"
                R.string.fluid_stt_unavailable -> "nessun modello"
                else -> "altro $reason"
              }
              reasons[name] = (reasons[name] ?: 0) + 1
              val cat = s.catalogues[service]
              val hasFree = s.voiceModels(service).isNotEmpty() && freeOnly
              if (reason == R.string.fluid_stt_service_no_free && hasFree) failures += "«nessun gratuito» ma ce l'ha $service: $label"
              if (reason == R.string.fluid_stt_service_no_free && cat?.sttRetryAtMillis != null && imprecise.size < 5) {
                imprecise += "«nessun gratuito» con il catalogo in attesa $service: $label"
              }
              if (reason == R.string.fluid_stt_service_no_free && cat?.sttRetryAtMillis != null) reasons["  di cui catalogo in attesa"] = (reasons["  di cui catalogo in attesa"] ?: 0) + 1
              if (cat?.sttRetryAtMillis != null && reason != R.string.fluid_stt_unavailable) {
                failures += "catalogo in attesa ma il perche' e' $name $service: $label"
              }
              // Le righe col catalogo non in attesa non devono cambiare: un'impronta dei perche', in ordine.
              if (cat?.sttRetryAtMillis == null) others = 31 * others + "$label|$service|$name".hashCode()
            }
          }
        }
    println("P73-SCELTA stati=$states righe=$rows spente=$disabled perche=$reasons impronta-altre=$others\nesempi imprecisi:\n${imprecise.joinToString("\n")}")
    assertTrue("${failures.size} righe sbagliate, per esempio:\n" + failures.take(10).joinToString("\n"), failures.isEmpty())
  }
}
