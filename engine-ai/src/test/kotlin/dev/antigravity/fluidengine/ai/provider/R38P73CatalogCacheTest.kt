package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · P-73, dopo il riesame · La cache del catalogo di OpenRouter scritta prima del catalogo con le modalita' (com'era a
 * `259585a1`: niente segno `sttModalities`, niente `fish-audio/transcribe-2-pro:free`) si rinfresca **una volta**, al primo
 * `refreshIfStale`, anche se il catalogo e' stato letto da meno di un giorno. Prima restava fino a 24 ore, e con «Solo
 * modelli gratuiti» il foglio della dettatura restava vuoto. Dopo il rinfresco il file ha il segno e non si rilegge piu'.
 * Tutto offline, sulle fixture ridotte del 12/12/2026.
 */
class R38P73CatalogCacheTest {
  @get:Rule val folder = TemporaryFolder()

  private fun fixture(name: String) = javaClass.getResourceAsStream("/r38-p73/$name")!!.use { it.readBytes().toString(Charsets.UTF_8) }

  private val now = 3_900_000_000L
  private val router = ProviderId.OPENROUTER

  /** Il catalogo come lo leggeva la versione di prima: la chat, e la trascrizione dal solo elenco delle capacità, senza prezzi. */
  private val old = ModelCatalogue(
    chat = listOf(ModelInfo("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", ModelKind.CHAT, supportsTools = true, free = true)),
    stt = listOf(
      ModelInfo("openai/whisper-1", "OpenAI: Whisper", ModelKind.STT, audioInput = true),
      ModelInfo("cohere/transcribe-2", "Cohere: Transcribe 2", ModelKind.STT, audioInput = true, timing = TranscriptionTiming.WORD),
    ),
  )

  /** Il file come lo scriveva `259585a1`: la stessa forma di adesso, senza il segno delle modalità. */
  private fun writeOldCache(dir: File) {
    val encoded = ModelCatalogStore.encode(old).jsonObject
    File(dir, "models-openrouter.json").writeText(JsonObject(encoded - "sttModalities").toString())
  }

  @Test fun unaCacheDiPrimaSiRinfrescaUnaVoltaSola() = runBlocking {
    val dir = folder.newFolder()
    writeOldCache(dir)
    val mainGets = AtomicInteger()
    TinyHttpServer().use { server ->
      server.handle("/api/v1/models") { _, r -> r.reply(200, fixture("models-text-transcription.json")) }
      server.handle("/api/v1/audio/transcriptions/models") { _, r -> r.reply(200, fixture("audio-transcriptions-models.json")) }
      server.handle("/api/v1/key") { _, r -> r.reply(200, """{"data":{"usage":0}}""") }
      val http = server.localHttp { if (it.path == "/api/v1/models" && it.query?.startsWith("output_modalities=text") != false) mainGets.incrementAndGet() }
      R38Clients(dir, http).use { c ->
        c.ready(router, AiKeyBilling.Unknown, freeOnly = true)
        // Letto un'ora fa: per l'eta' non sarebbe da rinfrescare.
        c.settings.markModelsRefreshed(router, now - 3_600_000L)
        val cached = c.catalogs.load(router)!!
        assertFalse("la cache di prima non ha il gratuito", cached.stt.any { it.id == "fish-audio/transcribe-2-pro:free" })
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { now }

        val first = verifier.refreshIfStale(router)!!
        assertEquals("una lettura del catalogo generale", 1, mainGets.get())
        assertTrue("dopo il rinfresco c'e' il gratuito", first.stt.any { it.id == "fish-audio/transcribe-2-pro:free" && it.free })

        verifier.refreshIfStale(router)
        assertEquals("una volta sola", 1, mainGets.get())
      }
      // Il file ha ora il segno: un processo nuovo che lo rilegge non lo considera piu' da rinfrescare.
      val written = File(dir, "models-openrouter.json").readText()
      assertTrue("il segno delle modalita' nel file: $written", "\"sttModalities\":true" in written)
    }
  }
}
