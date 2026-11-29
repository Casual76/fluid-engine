package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il Keystore non c'e' sul computer: la cifratura e' un involucro trasparente. */
private class FreeRouterCipher : SecretCipher {
  override fun encrypt(plain: String): String = "plain:$plain"
  override fun decrypt(blob: String): String? = blob.removePrefix("plain:").takeIf { blob.startsWith("plain:") }
}

/**
 * F9.10j - La chat di serie su OpenRouter e' il router dei gratuiti, `openrouter/free` (scelta di Alessio del 29/11). Il
 * catalogo e' un pezzo dell'elenco pubblico di OpenRouter letto il 29/11 (`/api/v1/models`, senza chiave), coi campi che
 * l'engine legge: i due MiniMax gratuiti che erano in testa ai preferiti non ci sono piu', ci sono solo a pagamento.
 * Prima la chat finiva su Nemotron 3.5 Lightning (3 miliardi di parametri attivi).
 */
class OpenRouterFreeRouterTest {

  private fun entry(id: String, name: String, ctx: Int, prompt: String, completion: String, inputs: String, params: String) =
    """{"id":"$id","name":"$name","context_length":$ctx,"pricing":{"prompt":"$prompt","completion":"$completion"},""" +
      """"architecture":{"input_modalities":[$inputs],"output_modalities":["text"]},"supported_parameters":[$params],""" +
      """"top_provider":{"context_length":null,"max_completion_tokens":null}}"""

  private val tools = """"max_tokens","reasoning","response_format","structured_outputs","temperature","tool_choice","tools""""
  private val toolsNoFormat = """"max_tokens","reasoning","temperature","tool_choice","tools""""

  /** Il pezzo dell'elenco del 29/11: il router, i gratuiti dei preferiti e due a pagamento. */
  private val listing = """{"data":[""" + listOf(
    entry("openrouter/free", "Free Models Router", 200_000, "0", "0", "\"text\",\"image\"", tools),
    entry("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", 1_000_000, "0", "0", "\"text\"", toolsNoFormat),
    entry("nvidia/nemotron-3-ultra-550b-a55b:free", "NVIDIA: Nemotron 3 Ultra (free)", 1_000_000, "0", "0", "\"text\"", toolsNoFormat),
    entry("nvidia/nemotron-3.5-super-vl:free", "NVIDIA: Nemotron 3.5 Super VL (free)", 1_000_000, "0", "0", "\"text\",\"image\",\"video\"", tools),
    entry("google/gemma-4-26b-a4b-it:free", "Google: Gemma 4 26B A4B (free)", 262_144, "0", "0", "\"image\",\"text\",\"video\"", tools),
    entry("minimax/minimax-m3", "MiniMax: MiniMax M3", 1_048_576, "0.0000003", "0.0000012", "\"text\",\"image\",\"video\"", tools),
    entry("google/gemini-3.6-flash", "Google: Gemini 3.6 Flash", 1_048_576, "0.00000075", "0.00000375", "\"text\",\"image\"", tools),
  ).joinToString(",") + "]}"

  private val catalogue = ModelCatalog.openRouter(Json.parseToJsonElement(listing))

  private fun fixture(): Pair<AiKeyVerifier, AiSettingsStore> {
    val dir = Files.createTempDirectory("ai-free-router").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FreeRouterCipher())
    val catalogs = ModelCatalogStore(File(dir, "models"))
    val factory = ProviderFactory(AiHttp("test"), keys, settings, "https://test.invalid", "test", catalogs)
    return AiKeyVerifier(keys, settings, factory, catalogs) to settings
  }

  @Test
  fun `il catalogo legge il router dei gratuiti come un gratuito con gli strumenti`() {
    val router = catalogue.chat.single { it.id == "openrouter/free" }
    assertTrue(router.free && router.supportsTools && router.supportsVision)
    assertEquals(200_000, router.contextWindow)
  }

  @Test
  fun `senza una scelta la chat e' openrouter free, il profondo Nemotron Ultra, il router Gemma`() = runBlocking {
    val (verifier, settings) = fixture()
    verifier.reconcile(ProviderId.OPENROUTER, catalogue)
    val after = settings.current()
    // Prima: nvidia/nemotron-3.5-lightning:free, il primo dei preferiti rimasto nel catalogo.
    assertEquals("openrouter/free", after.chatModel(ProviderId.OPENROUTER))
    assertEquals("nvidia/nemotron-3-ultra-550b-a55b:free", after.deepModel(ProviderId.OPENROUTER))
    assertEquals("google/gemma-4-26b-a4b-it:free", after.classifierModel(ProviderId.OPENROUTER))
  }

  @Test
  fun `una scelta su un MiniMax gratuito sparito passa al router, una ancora valida resta`() = runBlocking {
    val (verifier, settings) = fixture()
    settings.setChatModel(ProviderId.OPENROUTER, "minimax/minimax-m3:free")
    verifier.reconcile(ProviderId.OPENROUTER, catalogue)
    assertEquals("openrouter/free", settings.current().chatModel(ProviderId.OPENROUTER))

    // Un telefono che il riallineamento aveva gia' portato su Lightning lo tiene: per l'engine e' una scelta come le altre,
    // perche' non sa distinguere una scelta dell'utente da una automatica (lo sapra' F9.12).
    val (verifier2, settings2) = fixture()
    settings2.setChatModel(ProviderId.OPENROUTER, "nvidia/nemotron-3.5-lightning:free")
    verifier2.reconcile(ProviderId.OPENROUTER, catalogue)
    assertEquals("nvidia/nemotron-3.5-lightning:free", settings2.current().chatModel(ProviderId.OPENROUTER))
  }

  @Test
  fun `nei preferiti non resta nessun MiniMax gratuito`() {
    val preferred = AiDefaults.OPENROUTER_CHAT_PREFERRED + AiDefaults.OPENROUTER_DEEP_PREFERRED + AiDefaults.OPENROUTER_CLASSIFIER_PREFERRED
    assertTrue(preferred.toString(), preferred.none { it.startsWith("minimax/") })
    assertEquals("openrouter/free", AiDefaults.OPENROUTER_CHAT_PREFERRED.first())
  }
}
