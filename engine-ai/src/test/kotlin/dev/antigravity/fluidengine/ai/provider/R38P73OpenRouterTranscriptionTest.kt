package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-73 · La trascrizione con OpenRouter, sulle fixture ridotte degli elenchi pubblici del 12/12/2026 (letti senza
 * chiave: `/api/v1/models?output_modalities=text,transcription` e `/api/v1/audio/transcriptions/models`, nove e cinque voci
 * delle 505 e delle 36). Tutto offline.
 *
 * - Il catalogo generale si legge **con le modalità**: una chiamata sola da' i modelli della chat e quelli di trascrizione
 *   coi prezzi; le chiamate restano tre (generale, capacità della voce, immagini), come prima.
 * - I modelli di trascrizione che l'elenco delle capacità non ha ancora entrano coi prezzi: `fish-audio/transcribe-2-pro:free`,
 *   il primo gratuito, compare e passa «Solo gratuiti»; le varianti `:batch` no.
 * - Il prezzo per un modello a pagamento resta senza unità: `pricing.prompt` e' documentato come «per token» nel listino e
 *   «al secondo o per token, secondo il fornitore» nella guida della trascrizione. Si sa che costa, non quanto al minuto.
 */
class R38P73OpenRouterTranscriptionTest {
  private fun fixture(name: String) = javaClass.getResourceAsStream("/r38-p73/$name")!!.use { it.readBytes().toString(Charsets.UTF_8) }

  private fun catalogue(opened: MutableList<String> = CopyOnWriteArrayList()): ModelCatalogue = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/api/v1/models") { _, r -> r.reply(200, fixture("models-text-transcription.json")) }
      server.handle("/api/v1/audio/transcriptions/models") { _, r -> r.reply(200, fixture("audio-transcriptions-models.json")) }
      OpenRouterProvider(server.localHttp { opened += it.file }, "", "", "").listModels()
    }
  }

  @Test fun ilCatalogoGeneraleSiLeggeConLeModalitaInUnaChiamataSola() {
    val opened = CopyOnWriteArrayList<String>()
    val catalogue = catalogue(opened)
    assertEquals(
      "le chiamate di prima, con le modalità sul catalogo generale",
      listOf("/api/v1/models?output_modalities=text,transcription", "/api/v1/audio/transcriptions/models", "/api/v1/models?output_modalities=image"),
      opened.toList(),
    )
    assertEquals("la chat non prende i modelli di trascrizione", setOf("nvidia/nemotron-3.5-lightning:free", "google/gemini-3.6-flash"), catalogue.chat.map { it.id }.toSet())
  }

  @Test fun iModelliDiTrascrizioneHannoIPrezziEIlGratuito() {
    val stt = catalogue().stt.associateBy { it.id }
    assertEquals(
      setOf(
        "openai/whisper-1", "openai/gpt-4o-mini-transcribe", "microsoft/mai-transcribe-2.5", "cohere/transcribe-2",
        "mistralai/voxtral-mini-transcribe-3-0", "fish-audio/transcribe-2-pro:free",
      ),
      stt.keys,
    )
    assertFalse("le varianti :batch restano fuori", stt.keys.any { it.endsWith(":batch") })
    assertEquals(0.0001, stt.getValue("openai/whisper-1").pricing["prompt"]!!, 0.0)
    assertFalse(stt.getValue("openai/whisper-1").free)
    val fish = stt.getValue("fish-audio/transcribe-2-pro:free")
    assertTrue("il primo gratuito", fish.free)
    assertEquals(mapOf("prompt" to 0.0, "completion" to 0.0), fish.pricing)
    assertEquals("capacità prudenti per chi non e' nell'elenco delle capacità", TranscriptionTiming.NONE, fish.timing)
    assertEquals("le capacità di chi c'e' restano", TranscriptionTiming.WORD, stt.getValue("cohere/transcribe-2").timing)
  }

  @Test fun soloGratuitiTrovaIlModelloGratuito() {
    val catalogue = catalogue()
    val free = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
    val selectable = TranscriptionModels.selectable(ProviderId.OPENROUTER, free, AiKeyBilling.Unknown, catalogue)
    assertEquals(listOf("fish-audio/transcribe-2-pro:free"), selectable.map { it.id })
    assertEquals("fish-audio/transcribe-2-pro:free", TranscriptionModels.select(ProviderId.OPENROUTER, free, AiKeyBilling.Unknown, catalogue))
    assertTrue(AiFreeOnly.isFreeStt("fish-audio/transcribe-2-pro:free", catalogue))
    assertEquals(AiKeyCost.Free, TranscriptionModels.cost(ProviderId.OPENROUTER, AiKeyBilling.Unknown, "fish-audio/transcribe-2-pro:free", catalogue))
  }

  @Test fun unModelloAPagamentoCostaMaSenzaUnitaCerta() {
    val catalogue = catalogue()
    for (id in listOf("openai/whisper-1", "openai/gpt-4o-mini-transcribe", "microsoft/mai-transcribe-2.5")) {
      assertEquals(id, AiKeyCost.Paid, TranscriptionModels.cost(ProviderId.OPENROUTER, AiKeyBilling.Unknown, id, catalogue))
      val rates = catalogue.stt.single { it.id == id }.pricing
      assertTrue("$id: nessuna voce con un'unità certa (audio al secondo, richiesta)", listOf("audio", "request").none { (rates[it] ?: 0.0) > 0.0 })
    }
    // Il listino mescola unità: 0,0001 (whisper-1, al secondo secondo la guida) e 0,1 (MAI) nella stessa voce `prompt`.
    assertTrue(catalogue.stt.single { it.id == "microsoft/mai-transcribe-2.5" }.pricing.getValue("prompt") >= 1000 * catalogue.stt.single { it.id == "openai/whisper-1" }.pricing.getValue("prompt"))
  }

  @Test fun ilCatalogoSiSalvaESiRilegge() {
    val catalogue = catalogue()
    assertEquals(catalogue, ModelCatalogStore.decode(ModelCatalogStore.encode(catalogue)))
  }
}
