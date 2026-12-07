package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.OpenRouterProvider
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Il Keystore non c'e' sul computer: la cifratura e' un involucro trasparente. */
private class R6c2Cipher : SecretCipher {
  override fun encrypt(plain: String): String = "plain:$plain"
  override fun decrypt(blob: String): String? = blob.removePrefix("plain:").takeIf { blob.startsWith("plain:") }
}

/**
 * R6 · C2 (review R6, W2 Sol 1) · «Solo modelli gratuiti» promette «Niente costi». Il limite vale anche quando si
 * costruisce la richiesta: il modello principale, quello delle domande difficili, quello dietro le quinte e **tutte** le
 * riserve, anche quelle salvate prima di accendere l'interruttore. Quando i gratuiti utilizzabili finiscono, la domanda
 * finisce come al tetto del giorno (quello che l'interruttore promette), mai su un modello a pagamento.
 *
 * Nessuna chiamata di rete: le prove guardano la richiesta costruita, e il ripiego senza gratuiti risponde da solo.
 */
class R6c2FreeOnlyTest {

  private fun chat(id: String, free: Boolean, price: Double? = if (free) null else 0.30, sees: Boolean = false) =
    ModelInfo(id, id, ModelKind.CHAT, contextWindow = 131_072, supportsReasoning = true, supportsVision = sees, free = free, pricePromptPerM = price, priceCompletionPerM = price)

  private val paid = "google/gemini-3.6-flash"
  private val paidReserve = "minimax/minimax-m3"
  private val paidDeep = "anthropic/claude-sonnet-5.5"

  /** Il catalogo di oggi: il router dei gratuiti, due gratuiti e tre a pagamento. */
  private val mixed = ModelCatalogue(
    chat = listOf(
      chat("openrouter/free", free = true, sees = true),
      chat("nvidia/nemotron-3.5-lightning:free", free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", free = true),
      chat(paid, free = false, sees = true),
      chat(paidReserve, free = false),
      chat(paidDeep, free = false, sees = true),
    ),
    stt = emptyList(),
  )

  /** Un catalogo senza nessun gratuito: c'e' solo il modello a pagamento di ripiego. */
  private val paidOnly = ModelCatalogue(chat = listOf(chat(paid, free = false, sees = true), chat(paidReserve, free = false)), stt = emptyList())

  private class Fixture(val settings: AiSettingsStore, val factory: ProviderFactory, val catalogs: ModelCatalogStore, val keys: AiKeyStore)

  private fun fixture(decorate: (ChatProvider) -> ChatProvider = { it }): Fixture {
    val dir = Files.createTempDirectory("ai-r6c2").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), R6c2Cipher())
    val catalogs = ModelCatalogStore(File(dir, "models"))
    val factory = ProviderFactory(AiHttp("test"), keys, settings, "https://test.invalid", "test", catalogs, decorate = decorate)
    return Fixture(settings, factory, catalogs, keys)
  }

  /** Le riserve che il client di OpenRouter manda nel campo `models` (private: si leggono per riflessione). */
  private fun reservesOf(provider: ChatProvider): List<String> {
    val field = OpenRouterProvider::class.java.getDeclaredField("fallbackModels")
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    return field.get(provider) as List<String>
  }

  private fun isFree(id: String?, catalogue: ModelCatalogue): Boolean =
    id != null && (id.endsWith(":free") || id == "openrouter/free" || catalogue.chat.firstOrNull { it.id == id }?.free == true)

  private fun ReadyProvider.models(): List<String?> = listOf(chatModel, deepModel, classifierModel)

  @Test
  fun `il piano senza gratuiti nel catalogo non sceglie il modello a pagamento di ripiego`() {
    for (style in AiModelStyle.entries) {
      val plan = AiModelStyles.plan(ProviderId.OPENROUTER, paidOnly, AiModelStyleChoice(style = style, freeOnly = true))
      // Prima: google/gemini-3.6-flash sia per «Conversare» sia per «Domande difficili».
      assertFalse("$style · conversare: ${plan.chat}", plan.chat == paid || plan.chat == paidReserve)
      assertFalse("$style · domande difficili: ${plan.deep}", plan.deep == paid || plan.deep == paidReserve)
    }
    // Senza l'interruttore il ripiego a pagamento resta quello di prima.
    assertEquals(paid, AiModelStyles.plan(ProviderId.OPENROUTER, paidOnly, AiModelStyleChoice(freeOnly = false)).chat)
  }

  @Test
  fun `con solo gratuiti la richiesta non porta i modelli e le riserve a pagamento gia' salvati`() = runBlocking {
    lateinit var built: ChatProvider
    val f = fixture { it.also { provider -> built = provider } }
    f.keys.set(ProviderId.OPENROUTER, "sk-or-${""}prova")
    f.catalogs.save(ProviderId.OPENROUTER, mixed)
    // Salvati prima dell'interruttore: la chat, il profondo e il router a pagamento, e due riserve a pagamento.
    f.settings.setChatModel(ProviderId.OPENROUTER, paid)
    f.settings.setDeepModel(ProviderId.OPENROUTER, paidDeep)
    f.settings.setClassifierModel(ProviderId.OPENROUTER, paidReserve)
    f.settings.setOpenRouterFallbacks(listOf(paidReserve, "nvidia/nemotron-3.5-lightning:free"))
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))

    val ready = f.factory.build(ProviderId.OPENROUTER, f.settings.current())!!
    for (model in ready.models()) assertTrue("nella richiesta: $model", model == null || isFree(model, mixed))
    val reserves = reservesOf(built)
    assertTrue("riserve: $reserves", reserves.all { isFree(it, mixed) })
    assertEquals("la riserva gratuita resta", listOf("nvidia/nemotron-3.5-lightning:free"), reserves)

    // Spento l'interruttore, le scelte a pagamento tornano a valere: la persona le ha volute.
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    val free = f.factory.build(ProviderId.OPENROUTER, f.settings.current())!!
    assertEquals(paid, free.chatModel)
    assertEquals(listOf(paidReserve, "nvidia/nemotron-3.5-lightning:free"), reservesOf(built))
  }

  @Test
  fun `con solo gratuiti e nessun gratuito utilizzabile la domanda finisce come al tetto del giorno`() = runBlocking {
    val f = fixture()
    f.keys.set(ProviderId.OPENROUTER, "sk-or-${""}prova")
    f.catalogs.save(ProviderId.OPENROUTER, paidOnly)
    // Nessuna chat salvata: prima l'engine ripiegava sul flash a pagamento.
    f.settings.setOpenRouterFallbacks(listOf(paidReserve))
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))

    val ready = f.factory.build(ProviderId.OPENROUTER, f.settings.current())!!
    for (model in ready.models()) assertFalse("nella richiesta: $model", model == paid || model == paidReserve)
    // Il client vero di OpenRouter manderebbe la domanda: qui non deve partire niente.
    assertFalse("nessuna richiesta al servizio", ready.provider is OpenRouterProvider)
    val request = ChatRequest(model = ready.chatModel, messages = listOf(Message.User("ciao")))
    try {
      ready.provider.complete(request)
      fail("doveva finire come al tetto del giorno")
    } catch (e: AiError.RateLimited) {
      assertTrue("il tetto dei gratuiti", e.freeModelCap)
      assertTrue("riprova domani: ${e.retryAfterSec}", (e.retryAfterSec ?: 0.0) > 0.0)
    }
    // Il catalogo e la verifica della chiave non cambiano: il client per la verifica resta quello vero.
    assertTrue(f.factory.forVerification(ProviderId.OPENROUTER) is OpenRouterProvider)
  }

  @Test
  fun `senza un catalogo la chat di serie con solo gratuiti e' il router dei gratuiti`() = runBlocking {
    val f = fixture()
    f.keys.set(ProviderId.OPENROUTER, "sk-or-${""}prova")
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    // Prima della verifica non c'e' catalogo: il ripiego era il flash a pagamento.
    val ready = f.factory.build(ProviderId.OPENROUTER, f.settings.current())!!
    assertEquals(AiDefaults.OPENROUTER_FREE_ROUTER, ready.chatModel)
  }

  @Test
  fun existingOpenRouterChoiceSurvivesUpgradeUntilUserEnablesFreeOnly() = runBlocking {
    val f = fixture()
    val provider = ProviderId.OPENROUTER
    f.keys.set(provider, "sk-or-${""}prova")
    assertTrue(f.settings.current().modelStyle.freeOnly)
    f.settings.setChatModel(provider, paid)
    f.settings.setDeepModel(provider, paidDeep)
    f.settings.setClassifierModel(provider, paidReserve)
    val existing = f.settings.current()
    assertFalse(existing.modelStyle.freeOnly)
    assertEquals(listOf(paid, paidDeep, paidReserve), f.factory.build(provider, existing)!!.models())

    f.settings.setModelStyle(existing.modelStyle.copy(freeOnly = true))
    assertTrue(f.settings.current().modelStyle.freeOnly)
    assertEquals(AiDefaults.OPENROUTER_FREE_ROUTER, f.factory.build(provider, f.settings.current())!!.chatModel)
  }

  @Test
  fun firstVerificationKeepsFreeOnlyOnEvenWhenItSavesModels() = runBlocking {
    val f = fixture()
    val provider = ProviderId.OPENROUTER
    AiKeyVerifier(f.keys, f.settings, f.factory, f.catalogs).reconcile(provider, paidOnly)
    val settings = f.settings.current()
    assertEquals(paid, settings.chatModels[provider])
    assertTrue(settings.modelStyle.freeOnly)
  }

  @Test
  fun paidTranscriptionIsRejectedBeforeReachingTheProvider() = runBlocking {
    val sent = mutableListOf<String>()
    val f = fixture { inner ->
      object : ChatProvider by inner {
        override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
          sent += options.model
          return Transcript("transcribed", options.language)
        }
      }
    }
    val provider = ProviderId.OPENROUTER
    f.keys.set(provider, "test")
    f.catalogs.save(provider, mixed.copy(chat = emptyList()))
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    val ready = f.factory.build(provider, f.settings.current())!!
    val error = runCatching {
      ready.provider.transcribe(File("unused.wav"), "audio/wav", TranscribeOptions(AiDefaults.OPENROUTER_STT, "it", null))
    }.exceptionOrNull()
    assertEquals(emptyList<String>(), sent)
    assertTrue((error as? AiError.RateLimited)?.freeModelCap == true)
  }

  @Test
  fun sttOrderSkipsOpenRouterWithoutFreeTranscription() = runBlocking {
    val f = fixture()
    val order = listOf(ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.GEMINI)
    for (provider in order) {
      f.keys.set(provider, "test")
      f.keys.markVerified(provider, 1L)
    }
    f.settings.setSttOrder(order)
    f.catalogs.save(ProviderId.OPENROUTER, mixed.copy(stt = listOf(
      ModelInfo(AiDefaults.OPENROUTER_STT, "Whisper", ModelKind.STT),
    )))
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))

    assertEquals(order.drop(1), f.factory.ordered(ProviderFactory.Kind.STT).map { it.provider.id })
    assertNull(f.factory.build(ProviderId.OPENROUTER, f.settings.current())!!.sttModel)

    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    assertEquals(order, f.factory.ordered(ProviderFactory.Kind.STT).map { it.provider.id })
  }

  @Test
  fun cataloguedFreeSttWorksWithoutFreeChatAndSavedFreeChoiceWins() = runBlocking {
    val sent = mutableListOf<String>()
    val f = fixture { inner ->
      object : ChatProvider by inner {
        override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
          sent += options.model
          return Transcript("transcribed", options.language)
        }
      }
    }
    val provider = ProviderId.OPENROUTER
    val fallback = "a/transcribe"
    val selected = "b/whisper"
    f.keys.set(provider, "test")
    f.keys.markVerified(provider, 1L)
    f.catalogs.save(provider, paidOnly.copy(stt = listOf(
      ModelInfo(fallback, fallback, ModelKind.STT, free = true),
      ModelInfo(selected, selected, ModelKind.STT, free = true),
    )))
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    assertEquals(fallback, f.factory.ordered(ProviderFactory.Kind.STT).single().sttModel)

    f.settings.setSttModel(provider, selected)
    val ready = f.factory.ordered(ProviderFactory.Kind.STT).single()
    assertEquals(selected, ready.sttModel)
    val audio = File("unused.wav")
    val options = TranscribeOptions(selected, "it", null)
    val unlisted = runCatching {
      ready.provider.transcribe(audio, "audio/wav", options.copy(model = "a/not-transcription:free"))
    }.exceptionOrNull()
    assertTrue((unlisted as? AiError.RateLimited)?.freeModelCap == true)
    assertEquals("transcribed", ready.provider.transcribe(audio, "audio/wav", options).text)
    assertEquals(listOf(selected), sent)
  }

  @Test
  fun catalogChecksAudioPricesAndDiscardsLegacyFreeSttFlags() {
    val parsed = ModelCatalog.openRouter(Json.parseToJsonElement(
      """{"data":[
        {"id":"a/whisper-paid","pricing":{"prompt":"0","completion":"0","audio":"0.001"}},
        {"id":"a/whisper-free","pricing":{"prompt":"0","completion":"0","audio":"0","request":"0"}},
        {"id":"a/whisper-unpriced","pricing":{"prompt":"0","completion":"0"}},
        {"id":"a/whisper-request","pricing":{"prompt":"0","completion":"0","audio":"0","request":"0.001"}}
      ]}"""
    ))
    val freeStt = listOf("a/whisper-free")
    assertEquals(freeStt, parsed.stt.filter { it.free }.map { it.id })
    val reloaded = ModelCatalogStore.decode(ModelCatalogStore.encode(parsed))!!
    assertEquals(freeStt, reloaded.stt.filter { it.free }.map { it.id })

    val legacy = ModelCatalogStore.decode(Json.parseToJsonElement(
      """{"v":1,
        "chat":[{"id":"a/chat:free","free":true}],
        "stt":[{"id":"a/whisper-paid","kind":"STT","free":true,"pin":0,"pout":0}]
      }"""
    ))!!
    assertTrue(legacy.chat.single().free)
    assertFalse(legacy.stt.single().free)
  }

  @Test
  fun webPluginWithFreeChatIsRejectedBeforeCompleteAndStream() = runBlocking {
    val sent = mutableListOf<String>()
    val f = fixture { inner ->
      object : ChatProvider by inner {
        override suspend fun complete(request: ChatRequest): ChatTurn {
          sent += "complete"
          error("unexpected complete")
        }

        override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
          sent += "stream"
        }
      }
    }
    val provider = ProviderId.OPENROUTER
    f.keys.set(provider, "test")
    f.catalogs.save(provider, mixed)
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    val ready = f.factory.build(provider, f.settings.current())!!
    val request = ChatRequest(
      model = "nvidia/nemotron-3.5-lightning:free",
      messages = listOf(Message.User("Domanda di prova")),
      webSearch = true,
    )

    val complete = runCatching { ready.provider.complete(request) }.exceptionOrNull()
    val stream = runCatching { ready.provider.stream(request).collect() }.exceptionOrNull()
    assertEquals(emptyList<String>(), sent)
    for (error in listOf(complete, stream)) {
      assertTrue((error as? AiError.RateLimited)?.freeModelCap == true)
      assertTrue(error!!.message.orEmpty().contains("web"))
    }
  }

  @Test
  fun paidOverrideNeverReachesCompleteOrStreamWithFreeOnlyOn() = runBlocking {
    val sent = mutableListOf<String>()
    val f = fixture { inner ->
      object : ChatProvider by inner {
        override suspend fun complete(request: ChatRequest): ChatTurn {
          sent += request.model
          error("Fine della prova senza rete")
        }

        override fun stream(request: ChatRequest) = flow<ChatDelta> {
          sent += request.model
          emit(ChatDelta.Text("Risposta di prova"))
        }
      }
    }
    val provider = ProviderId.OPENROUTER
    f.keys.set(provider, "sk-or-${""}prova")
    f.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    val ready = f.factory.build(provider, f.settings.current())!!.copy(chatModel = paid)
    val request = ChatRequest(model = ready.chatModel, messages = listOf(Message.User("Domanda di prova")))

    val complete = runCatching { ready.provider.complete(request) }.exceptionOrNull()
    val stream = runCatching { ready.provider.stream(request).collect() }.exceptionOrNull()
    assertEquals(emptyList<String>(), sent)
    assertTrue((complete as? AiError.RateLimited)?.freeModelCap == true)
    assertTrue((stream as? AiError.RateLimited)?.freeModelCap == true)

    ready.provider.stream(request.copy(model = AiDefaults.OPENROUTER_FREE_ROUTER)).collect()
    assertEquals(listOf(AiDefaults.OPENROUTER_FREE_ROUTER), sent)
  }
}
