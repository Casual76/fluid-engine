package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.speech.Transcriber
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39 · P-88 (PampAI, 14/12). `ProviderAdmissionDenied` porta il [ProviderId] che ha negato l'ammissione, perche' un'app
 * con piu' servizi (`DualSttEngine`) possa dire nei log **quale** servizio ha detto no.
 *
 * Il costruttore di prima `(reason)` resta nel bytecode; il servizio e' in coda, nullo di serie; il messaggio resta il
 * solo motivo (niente chiavi, niente dati dell'utente).
 */
class R39P88AdmissionServiceTest {
  @get:Rule val folder = TemporaryFolder()

  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1, 2)) }
  private val router = ProviderId.OPENROUTER

  @Test fun theOldConstructorStaysAndTheServiceIsOptional() {
    val type = ProviderAdmissionDenied::class.java
    // Firma JVM di R38: `(Ljava/lang/String;)V`. Chi e' compilato su R38 non deve accorgersi di niente.
    assertNotNull(type.getConstructor(String::class.java))
    assertNotNull(type.getConstructor(String::class.java, ProviderId::class.java))
    val old = type.getConstructor(String::class.java).newInstance("key_billing")
    assertEquals("key_billing", old.reason)
    assertNull(old.provider)
    assertEquals(ProviderId.GROQ, ProviderAdmissionDenied("budget", ProviderId.GROQ).provider)
    assertNull(ProviderAdmissionDenied("budget").provider)
    // Resta una `CancellationException`: attraversa le barriere senza essere mangiata come failover.
    assertTrue(ProviderAdmissionDenied("x", ProviderId.MISTRAL) is kotlinx.coroutines.CancellationException)
  }

  @Test fun theMessageIsOnlyTheReason() {
    for (id in ProviderId.entries) {
      val denied = ProviderAdmissionDenied("key_billing", id)
      assertEquals("key_billing", denied.message)
      assertEquals("key_billing", denied.reason)
      assertTrue(id.id !in denied.message.orEmpty() && id.label !in denied.message.orEmpty())
      assertNull(denied.cause)
    }
  }

  @Test fun anAttributionNeverOverwritesAServiceAlreadyNamed() {
    val unmarked = ProviderAdmissionDenied("budget")
    assertSame(unmarked, unmarked.attributedTo(ProviderId.GEMINI))
    assertEquals(ProviderId.GEMINI, unmarked.provider)
    // Il primo che lo sa vince: un secondo passaggio piu' in alto non lo cambia.
    unmarked.attributedTo(ProviderId.GROQ)
    assertEquals(ProviderId.GEMINI, unmarked.provider)
    assertEquals(ProviderId.MISTRAL, ProviderAdmissionDenied("budget", ProviderId.MISTRAL).attributedTo(ProviderId.GROQ).provider)
  }

  @Test fun theProvidersNameThemselvesWhereTheyDeny() = runBlocking {
    val router = OpenRouterProvider(AiHttp("fixture"), "", "", "")
    router.lastCatalogue = ModelCatalogue(emptyList(), emptyList())
    val image = runCatching { router.editImage(ImageEditRequest("vendor/photo", byteArrayOf(1), "image/png", "blu")) }.exceptionOrNull()
    assertEquals("image_no_model", (image as ProviderAdmissionDenied).reason)
    assertEquals(ProviderId.OPENROUTER, image.provider)

    val voice = runCatching { router.transcribe(audio, "audio/x-sconosciuto", TranscribeOptions("m", null, null)) }.exceptionOrNull()
    assertEquals("audio_unsupported", (voice as ProviderAdmissionDenied).reason)
    assertEquals(ProviderId.OPENROUTER, voice.provider)

    val gemini = GeminiProvider(AiHttp("fixture"), "")
    // Un modello di immagini non e' una chat; un secondo prefisso `models/` non identifica un modello.
    for (model in listOf("gemini-nano-banana-3", "models/models/gemini-2.5-pro")) {
      val chat = runCatching { gemini.complete(ChatRequest(model, listOf(Message.User("ciao")))) }.exceptionOrNull()
      assertEquals(model, "not_ready", (chat as ProviderAdmissionDenied).reason)
      assertEquals(model, ProviderId.GEMINI, chat.provider)
    }
  }

  private val paid = "google/gemini-3.6-flash"
  private val catalogue = ModelCatalogue(
    chat = listOf(ModelInfo(paid, paid, ModelKind.CHAT, supportsTools = true, free = false, pricePromptPerM = 0.2, priceCompletionPerM = 0.4)),
    stt = listOf(ModelInfo(AiDefaults.OPENROUTER_STT, "Whisper", ModelKind.STT, free = false)),
    image = listOf(ModelInfo("vendor/photo", "Photo", ModelKind.IMAGE, free = false)),
  )

  @Test fun theFactoryNamesTheServiceOnEveryKindOfCall() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.newFolder(), server.localHttp()).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        c.settings.setChatModel(router, paid)
        // Una costruzione che aggira `freeOnly`: ogni chiamata e' respinta con `selection_changed`, senza rete.
        val ready = c.factory.build(router, c.settings.current().copy(modelStyle = AiModelStyleChoice(freeOnly = false)))!!
        val request = ChatRequest(paid, listOf(Message.User("ciao")))
        val failures = listOf(
          runCatching { ready.provider.complete(request) }.exceptionOrNull(),
          runCatching { ready.provider.stream(request).toList() }.exceptionOrNull(),
          runCatching { ready.provider.transcribe(audio, "audio/wav", TranscribeOptions(AiDefaults.OPENROUTER_STT, "it", null)) }.exceptionOrNull(),
          runCatching {
            (ready.provider as ImageEditProvider).editImage(ImageEditRequest("vendor/photo", byteArrayOf(1), "image/png", "blu"))
          }.exceptionOrNull(),
        )
        failures.forEach { failure ->
          assertEquals("selection_changed", (failure as ProviderAdmissionDenied).reason)
          assertEquals(router, failure.provider)
        }
      }
    }
  }

  @Test fun theBillingDenialNamesTheServiceThatAsked() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.newFolder(), server.localHttp()).use { c ->
        for (id in ProviderId.entries.filter { AiKeyBilling.applies(it) }) {
          val client = c.ready(id, AiKeyBilling.Unknown).provider
          val options = TranscribeOptions(AiDefaults.sttModel(id), null, null, TranscriptionTiming.WORD)
          val failure = runCatching { client.transcribe(audio, "audio/wav", options) }.exceptionOrNull()
          assertEquals("$id", "key_billing", (failure as ProviderAdmissionDenied).reason)
          assertEquals("$id", id, failure.provider)
        }
      }
    }
  }

  /** Un servizio di prova con l'id che si vuole; la trascrizione si lascia scrivere dalla prova. */
  private fun service(server: TinyHttpServer, name: ProviderId, onTranscribe: suspend () -> Transcript = { error("unused") }) =
    object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "fixture") {
      override val id = name
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = onTranscribe()
    }

  @Test fun aDenialFromTheHostLedgerIsNamedByTheAttemptItStopped() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/chat/completions") { _, r -> r.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""") }
      val ledger = object : ProviderAttemptLifecycle {
        override suspend fun beforeAttempt(attempt: ProviderAttempt) { throw ProviderAdmissionDenied("budget") }
        override suspend fun afterAttempt(settlement: ProviderSettlement) = Unit
      }
      val request = ChatRequest("exact", listOf(Message.User("ciao")), lifecycle = ledger)
      for (id in listOf(ProviderId.GROQ, ProviderId.GEMINI)) {
        val failure = runCatching { service(server, id).complete(request) }.exceptionOrNull()
        assertEquals("budget", (failure as ProviderAdmissionDenied).reason)
        assertEquals(id, failure.provider)
      }
      // Un ospite che il servizio lo sa gia' dire non viene corretto.
      val sure = object : ProviderAttemptLifecycle {
        override suspend fun beforeAttempt(attempt: ProviderAttempt) { throw ProviderAdmissionDenied("budget", ProviderId.MISTRAL) }
        override suspend fun afterAttempt(settlement: ProviderSettlement) = Unit
      }
      val kept = runCatching { service(server, ProviderId.GROQ).complete(request.copy(lifecycle = sure)) }.exceptionOrNull()
      assertEquals(ProviderId.MISTRAL, (kept as ProviderAdmissionDenied).provider)
    }
  }

  @Test fun theSelectionCheckAtTheTransportNamesTheService() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/chat/completions") { _, r -> r.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""") }
      // La revisione della scelta (`SelectionRevision`) non conosce il servizio: lo dice il tentativo che l'ha incontrata.
      val check = DispatchCheck { throw ProviderAdmissionDenied("selection_changed") }
      val failure = runCatching {
        withContext(check) { service(server, ProviderId.GROQ).complete(ChatRequest("exact", listOf(Message.User("ciao")))) }
      }.exceptionOrNull()
      assertEquals("selection_changed", (failure as ProviderAdmissionDenied).reason)
      assertEquals(ProviderId.GROQ, failure.provider)
    }
  }

  @Test fun theTranscriberNamesTheServiceItWasAsking() = runBlocking {
    TinyHttpServer().use { server ->
      val first = service(server, ProviderId.GROQ) { throw ProviderAdmissionDenied("budget") }
      val failure = runCatching {
        Transcriber { listOf(ReadyProvider(first, "chat", "stt", "piccolo")) }.dictate(audio, "it", null)
      }.exceptionOrNull()
      assertEquals("budget", (failure as ProviderAdmissionDenied).reason)
      assertEquals(ProviderId.GROQ, failure.provider)

      // Un diniego che sa gia' chi e' resta com'e' (e il giro si ferma lo stesso: non passa al servizio dopo).
      val second = service(server, ProviderId.GEMINI) { throw ProviderAdmissionDenied("key_billing", ProviderId.GEMINI) }
      val reserve = service(server, ProviderId.OPENROUTER) { Transcript("non deve partire", null) }
      val stopped = runCatching {
        Transcriber { listOf(ReadyProvider(second, "chat", "stt", "piccolo"), ReadyProvider(reserve, "chat", "stt", "piccolo")) }
          .dictate(audio, "it", null)
      }.exceptionOrNull()
      assertEquals(ProviderId.GEMINI, (stopped as ProviderAdmissionDenied).provider)
      assertEquals("key_billing", stopped.reason)
    }
  }
}
