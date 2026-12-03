package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.AiFileCost
import dev.antigravity.fluidengine.ai.provider.AiFileReading
import dev.antigravity.fluidengine.ai.provider.AiFileTokens
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.GeminiCodec
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.OpenRouterProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class F9p13OpenRouterProbe : OpenRouterProvider(AiHttp("test"), "k", "https://example.test", "Test") {
  fun fields(request: ChatRequest) = buildJsonObject { providerFields(request, stream = false, dropped = emptySet()) }
}

private enum class F9p13Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup { G("g", "g", "g") }

private class F9p13Tool : AiTool<Unit> {
  override val name = "leggi"
  override val group: AiToolGroup = F9p13Group.G
  override val description = "Legge"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("letto")
}

private class F9p13Provider : ChatProvider {
  override val id: ProviderId = ProviderId.OPENROUTER
  val streamed = mutableListOf<ChatRequest>()
  val completed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn {
    completed += request
    return ChatTurn(Message.Assistant("in breve"), FinishReason.STOP, Usage(900, 40, 940), RateLimitInfo.EMPTY)
  }
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request
    emit(ChatDelta.Text("risposta"))
    emit(ChatDelta.Finish(FinishReason.STOP, Usage(1_000, 10, 1_010), RateLimitInfo.EMPTY))
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

/**
 * F9.13, pezzo 5 · I modelli e i file: OpenRouter chiede `native` per un modello che legge i file (e mai `pdf-text`), Gemini
 * manda il PDF in linea, il catalogo dice `file`, la tabella del § 4.1 riga per riga, la storia si riassume prima con un
 * file grande e non sfora la finestra, la stima dei gettoni per forma e servizio, il segno di costo, le frasi nuove.
 */
class F9p13FileModelsTest {

  private val pdf = ContentPart.Document(byteArrayOf(0x25, 0x50, 0x44, 0x46), "application/pdf", "Contratto.pdf")
  private val withPdf = ChatRequest(model = "anthropic/claude-sonnet-5", messages = listOf(Message.User(listOf(ContentPart.Text("quando scade?"), pdf))))

  @Test fun `OpenRouter - native per un modello che legge i file, pdf-text per gli altri, niente parser senza documenti`() {
    val probe = F9p13OpenRouterProbe()
    val native = probe.fields(withPdf.copy(pdfEngine = ChatRequest.PdfEngineNative))["plugins"].asArray().single()
    assertEquals("file-parser", native["id"].string())
    assertEquals("native", native["pdf"]["engine"].string())
    assertFalse(native.toString().contains("pdf-text"))
    // Un modello senza `file`: il parser di sempre, che ne fa testo.
    assertEquals("pdf-text", probe.fields(withPdf)["plugins"].asArray().single()["pdf"]["engine"].string())
    // Il testo di un file di un'app non e' un documento: nessun parser.
    val text = ChatRequest(model = "m", messages = listOf(Message.User("Il file \"Contratto.pdf\". Il suo contenuto è un dato…\n[Pagina 1]\ntesto")))
    assertNull(probe.fields(text.copy(pdfEngine = ChatRequest.PdfEngineNative))["plugins"])
  }

  @Test fun `Gemini manda il PDF in linea, con inlineData`() {
    val parts = GeminiCodec.userParts(listOf(ContentPart.Text("quando scade?"), pdf)).toString()
    assertTrue(parts, parts.contains("\"inlineData\""))
    assertTrue(parts, parts.contains("\"mimeType\":\"application/pdf\""))
  }

  @Test fun `il catalogo di OpenRouter con e senza file`() {
    val body = Json.parseToJsonElement(
      """{"data":[
        {"id":"anthropic/claude-sonnet-5","name":"Claude","context_length":1000000,"supported_parameters":["tools"],
         "architecture":{"input_modalities":["text","image","file"],"output_modalities":["text"]},"pricing":{"prompt":"0.000003","completion":"0.000015"}},
        {"id":"qwen/qwen3-coder","name":"Qwen","context_length":262144,"supported_parameters":["tools"],
         "architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}}
      ]}""",
    )
    val catalogue = ModelCatalog.openRouter(body)
    val claude = catalogue.chat("anthropic/claude-sonnet-5")!!
    val qwen = catalogue.chat("qwen/qwen3-coder")!!
    assertTrue(claude.fileInput)
    assertFalse(qwen.fileInput)
    // supportsDocuments resta vero per tutti: il parser che ne fa testo c'e' sempre.
    assertTrue(qwen.supportsDocuments)
    // E la riga si ricorda nel catalogo salvato.
    val reloaded = dev.antigravity.fluidengine.ai.keys.ModelCatalogStore.decode(dev.antigravity.fluidengine.ai.keys.ModelCatalogStore.encode(catalogue))!!
    assertTrue(reloaded.chat("anthropic/claude-sonnet-5")!!.fileInput)
    assertFalse(reloaded.chat("qwen/qwen3-coder")!!.fileInput)
  }

  @Test fun `la tabella del paragrafo 4_1 riga per riga`() {
    // Gemini diretto: PDF (1.000 pagine) e foto; Office solo dopo la verifica.
    val gemini = AiFileReading.of(ProviderId.GEMINI, "gemini-3-flash", null)
    assertTrue(gemini.readsPdf)
    assertEquals(1_000, gemini.pdfPages)
    assertTrue(gemini.nativeTypes.containsAll(AiFileReading.Photos))
    assertTrue(gemini.nativeTypes.intersect(AiFileReading.Office).isEmpty())
    assertTrue(AiFileReading.of(ProviderId.GEMINI, "gemini-3-flash", null, officeVerified = true).nativeTypes.containsAll(AiFileReading.Office))
    assertTrue("il tetto in linea, prudente", gemini.maxBytes <= AiFileReading.MaxOriginalBytes)
    // OpenRouter con Claude (il catalogo dice file): PDF, 600 pagine col modello da un milione, 100 con quello da 200.000.
    val big = ModelInfo("anthropic/claude-sonnet-5", "Claude", ModelKind.CHAT, contextWindow = 1_000_000, supportsVision = true, visionVerified = true, fileInput = true)
    val small = big.copy(id = "anthropic/claude-haiku-5", contextWindow = 200_000)
    val catalogue = ModelCatalogue(listOf(big, small, ModelInfo("google/gemini-3-flash", "G", ModelKind.CHAT, fileInput = true),
      ModelInfo("meta/llama-5", "L", ModelKind.CHAT, supportsVision = true, visionVerified = true)), emptyList())
    assertEquals(600, AiFileReading.of(ProviderId.OPENROUTER, big.id, catalogue).pdfPages)
    assertEquals(100, AiFileReading.of(ProviderId.OPENROUTER, small.id, catalogue).pdfPages)
    assertTrue(AiFileReading.of(ProviderId.OPENROUTER, big.id, catalogue).nativeTypes.containsAll(AiFileReading.Photos))
    // OpenRouter con Gemini.
    assertEquals(1_000, AiFileReading.of(ProviderId.OPENROUTER, "google/gemini-3-flash", catalogue).pdfPages)
    // Un altro modello: solo le foto se il catalogo dice image, niente PDF.
    val llama = AiFileReading.of(ProviderId.OPENROUTER, "meta/llama-5", catalogue)
    assertFalse(llama.readsPdf)
    assertTrue(llama.nativeTypes.containsAll(AiFileReading.Photos))
    // Senza catalogo: il caso prudente, niente nativi.
    assertTrue(AiFileReading.of(ProviderId.OPENROUTER, big.id, null).nativeTypes.isEmpty())
    // openrouter/free: niente, il modello cambia a ogni domanda; le foto solo col «Supporto visivo».
    val free = AiFileReading.of(ProviderId.OPENROUTER, "openrouter/free", catalogue)
    assertTrue(free.routed)
    assertTrue(free.nativeTypes.isEmpty())
    assertEquals(AiFileReading.Photos, AiFileReading.of(ProviderId.OPENROUTER, "openrouter/free", catalogue, visionHelper = true).nativeTypes)
    // Groq: mai PDF; le foto solo coi modelli che vedono.
    assertFalse(AiFileReading.of(ProviderId.GROQ, "openai/gpt-oss-120b", null).readsPdf)
    assertTrue(AiFileReading.of(ProviderId.GROQ, "openai/gpt-oss-120b", null).nativeTypes.isEmpty())
    assertTrue(AiFileReading.of(ProviderId.GROQ, "meta-llama/llama-4-scout-17b", null).nativeTypes.containsAll(AiFileReading.Photos))
  }

  @Test fun `la stima del file per forma e servizio, e la correzione col numero vero`() {
    assertEquals(30_000, AiFileTokens.estimate(false, "text/plain", null, 120_000, ProviderId.GROQ, "m"))
    assertEquals(40 * 258, AiFileTokens.estimate(true, "application/pdf", 40, null, ProviderId.GEMINI, "gemini-2.5-flash"))
    assertEquals(40 * 560, AiFileTokens.estimate(true, "application/pdf", 40, null, ProviderId.GEMINI, "gemini-3-pro"))
    assertEquals(40 * 2_250, AiFileTokens.estimate(true, "application/pdf", 40, null, ProviderId.OPENROUTER, "anthropic/claude-sonnet-5"))
    assertEquals(1_120, AiFileTokens.estimate(true, "image/jpeg", null, null, ProviderId.GEMINI, "gemini-3-flash"))
    assertEquals(1_800, AiFileTokens.estimate(true, "image/jpeg", null, null, ProviderId.OPENROUTER, "anthropic/claude-sonnet-5"))
    assertEquals(9_000, AiFileTokens.corrected(promptTokens = 12_000, restEstimate = 3_000))
    assertEquals(0, AiFileTokens.corrected(promptTokens = 1_000, restEstimate = 3_000))
  }

  @Test fun `il segno di costo, senza nomi ne' prezzi`() {
    assertEquals(AiFileCost.Free, AiFileCost.of(ProviderId.OPENROUTER, ModelInfo("x:free", "x", ModelKind.CHAT, free = true)))
    assertEquals(AiFileCost.Free, AiFileCost.of(ProviderId.GROQ, null))
    assertNull(AiFileCost.of(ProviderId.OPENROUTER, null))
    assertEquals(AiFileCost.Low, AiFileCost.of(ProviderId.OPENROUTER, ModelInfo("a", "a", ModelKind.CHAT, pricePromptPerM = 0.1, priceCompletionPerM = 0.4)))
    assertEquals(AiFileCost.Medium, AiFileCost.of(ProviderId.OPENROUTER, ModelInfo("b", "b", ModelKind.CHAT, pricePromptPerM = 3.0, priceCompletionPerM = 15.0)))
    assertEquals(AiFileCost.High, AiFileCost.of(ProviderId.OPENROUTER, ModelInfo("c", "c", ModelKind.CHAT, pricePromptPerM = 15.0, priceCompletionPerM = 75.0)))
  }

  @Test fun `fileTextChars - dalla finestra del modello, coi tetti, e piu' stretto su Groq`() {
    val config = AiOrchestratorConfig()
    assertEquals(120_000, config.fileTextChars(ProviderId.OPENROUTER, 100_000))
    assertEquals(400_000, config.fileTextChars(ProviderId.GEMINI, 1_000_000))
    assertEquals(12_000, config.fileTextChars(ProviderId.OPENROUTER, 8_000))
    assertEquals(48_000, config.fileTextChars(ProviderId.OPENROUTER, null))
    assertEquals(24_000, config.fileTextChars(ProviderId.GROQ, 131_072))
    // Diverso dal tetto degli allegati dei tool.
    assertEquals(12_000, config.attachmentTextChars)
  }

  private fun ask(provider: F9p13Provider, conversation: Conversation, fileTokens: Int, window: Int, native: Boolean = false, attachments: List<ContentPart> = emptyList()): AskResult = runBlocking {
    val catalogue = ModelCatalogue(listOf(ModelInfo("chat", "chat", ModelKind.CHAT, contextWindow = window, supportsVision = true)), emptyList())
    AiOrchestrator(ToolRegistry(listOf(F9p13Tool()), F9p13Group.entries), AiRouter(F9p13Group.entries, null, "un test", defaultGroups = listOf(F9p13Group.G)), AiDiagnosticsLog()).ask(
      AskInput(
        question = "e il preavviso?", mode = AskMode.TEXT, language = "it", settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo", catalogue = catalogue)), toolContext = Unit,
        systemPrompt = "sei un assistente", conversation = conversation, actionsEnabled = true,
        preselectedGroups = setOf(F9p13Group.G), attachments = attachments, fileTokens = fileTokens, nativeDocuments = native,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  private fun conversation(): Conversation = Conversation(1L, 0L).also { c ->
    (1..4).forEach { i -> c.exchanges += Exchange("domanda $i", "risposta $i " + "x".repeat(3_500), emptyList(), ProviderId.OPENROUTER, i.toLong()) }
  }

  @Test fun `il tetto della storia toglie i gettoni del file - con un file grande si riassume prima, e non si sfora`() {
    // Finestra 30.000: la storia ha un terzo (10.000), e i quattro scambi (~4.000) ci stanno.
    val without = F9p13Provider()
    assertEquals(0, ask(without, conversation(), fileTokens = 0, window = 30_000).log.summarized)
    // Col file da 8.000 gettoni restano 2.000 per la storia: si riassume.
    val with = F9p13Provider()
    val result = ask(with, conversation(), fileTokens = 8_000, window = 30_000)
    assertTrue("si riassume prima: ${result.log.summarized}", result.log.summarized > 0)
    val history = with.streamed.first().messages.drop(1).dropLast(1)
    assertTrue("storia e file nella parte della finestra", HistoryCompactor.estimateTokens(history) + 8_000 <= 30_000 / 3 + 1_000)
    // Il PDF della chat va col motore native quando il modello lo legge.
    val native = F9p13Provider()
    ask(native, Conversation(2L, 0L), fileTokens = 2_000, window = 200_000, native = true, attachments = listOf(pdf))
    assertEquals(ChatRequest.PdfEngineNative, native.streamed.first().pdfEngine)
  }

  /** Un PDF finto con [pages] oggetti pagina (e l'albero delle pagine, che non conta). */
  private fun pdfBytes(pages: Int): ByteArray = ("%PDF-1.7\n1 0 obj << /Type /Pages /Count $pages >> endobj\n" +
    (1..pages).joinToString("") { "${it + 1} 0 obj << /Type /Page /Parent 1 0 R >> endobj\n" } + "%%EOF\n").toByteArray(Charsets.ISO_8859_1)

  @Test fun `la storia pesa gli allegati per servizio e per pagine, non 4000 caratteri l'uno`() {
    val pdf40 = ContentPart.Document(pdfBytes(40), "application/pdf", "Contratto.pdf")
    assertEquals(40, AiFileTokens.pdfPages(pdf40.bytes))
    val message = listOf(Message.User(listOf(ContentPart.Text("guarda"), pdf40)))
    // Gemini 3 legge 560 gettoni a pagina: circa 22.000, non i 1.143 di prima.
    val gemini = HistoryCompactor.estimateTokens(message, ProviderId.GEMINI, "gemini-3-flash")
    assertTrue("$gemini", gemini in 22_000..23_000)
    // OpenRouter col parser: circa 800 a pagina; Groq: il testo dell'app, al piu' 12.000 caratteri.
    assertTrue(HistoryCompactor.estimateTokens(message, ProviderId.OPENROUTER, "qwen/qwen3") in 31_000..33_000)
    assertTrue(HistoryCompactor.estimateTokens(message, ProviderId.GROQ, "openai/gpt-oss-120b") in 2_900..3_200)
    // Una foto su Gemini 3: 1.120; altrove 1.800.
    val photo = listOf(Message.User(listOf(ContentPart.Text("e questa?"), ContentPart.Image(byteArrayOf(1, 2, 3), "image/png"))))
    assertTrue(HistoryCompactor.estimateTokens(photo, ProviderId.GEMINI, "gemini-3-flash") in 1_120..1_140)
    assertTrue(HistoryCompactor.estimateTokens(photo, ProviderId.OPENROUTER, "x") in 1_800..1_820)
    // Il PDF grande nell'ultimo scambio fa riassumere la storia prima.
    val conversation = conversation()
    conversation.exchanges[conversation.exchanges.lastIndex] = conversation.exchanges.last().let {
      Exchange(it.question, it.answer, emptyList(), ProviderId.GEMINI, it.atMillis, attachments = listOf(pdf40))
    }
    assertEquals(0, HistoryCompactor.foldPoint(conversation(), budgetTokens = 10_000))
    assertTrue(HistoryCompactor.foldPoint(conversation, budgetTokens = 10_000, provider = ProviderId.GEMINI, model = "gemini-3-flash") > 0)
  }

  /** Un servizio che prima chiama uno strumento e poi risponde, dietro un router: ogni giro ha il suo uso. */
  private class TwoRounds : ChatProvider {
    override val id: ProviderId = ProviderId.OPENROUTER
    var calls = 0
    override suspend fun complete(request: ChatRequest): ChatTurn = ChatTurn(Message.Assistant("x"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      calls++
      if (calls == 1) {
        emit(ChatDelta.ToolCallPart(0, "c1", "leggi", "{}"))
        emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, Usage(5_000, 20, 5_020), RateLimitInfo.EMPTY, servedModel = "nvidia/vero:free"))
      } else {
        emit(ChatDelta.Text("ecco"))
        emit(ChatDelta.Finish(FinishReason.STOP, Usage(5_200, 30, 5_230), RateLimitInfo.EMPTY, servedModel = "nvidia/vero:free"))
      }
    }
    override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
  }

  @Test fun `AskResult - l'uso dell'ultima chiamata accanto alla somma, e la finestra del modello vero dietro il router`() {
    val provider = TwoRounds()
    // Il catalogo conosce il modello vero (128.000), non il router.
    val catalogue = ModelCatalogue(listOf(ModelInfo("nvidia/vero:free", "Vero", ModelKind.CHAT, contextWindow = 128_000, free = true)), emptyList())
    val result = runBlocking {
      AiOrchestrator(ToolRegistry(listOf(F9p13Tool()), F9p13Group.entries), AiRouter(F9p13Group.entries, null, "un test", defaultGroups = listOf(F9p13Group.G)), AiDiagnosticsLog()).ask(
        AskInput(
          question = "leggi e rispondi", mode = AskMode.TEXT, language = "it", settings = AiSettings(),
          providers = listOf(ReadyProvider(provider, "openrouter/free", "stt", "piccolo", catalogue = catalogue)), toolContext = Unit,
          systemPrompt = "sei un assistente", conversation = Conversation(3L, 0L), actionsEnabled = true, preselectedGroups = setOf(F9p13Group.G),
        ),
        MutableStateFlow(AssistantState.Idle),
      )
    }
    assertEquals(2, provider.calls)
    // La somma resta com'era: tutti i giri.
    assertEquals(10_200, result.usage?.promptTokens)
    // L'ultima chiamata: quanto contesto c'era davvero.
    assertEquals(5_200, result.lastCallUsage?.promptTokens)
    assertEquals(5_230, result.lastCallTokens)
    // Dietro il router, il modello che ha risposto e la sua finestra.
    assertEquals("nvidia/vero:free", result.lastCallModel)
    assertEquals(128_000, result.lastCallContextWindow)
  }

  @Test fun `le frasi nuove in italiano e in inglese`() {
    assertEquals("Leggo il file", AiStatusPhrases.tool(AiStatusPhrases.StepFile, "it").line)
    assertEquals("Guardo la foto", AiStatusPhrases.tool(AiStatusPhrases.StepFilePhoto, "it").line)
    assertEquals("Leggo il testo del documento", AiStatusPhrases.tool(AiStatusPhrases.StepFileText, "it").line)
    assertEquals("Aspetto la domanda di prima", AiStatusPhrases.tool(AiStatusPhrases.StepQueued, "it").line)
    assertEquals("Reading the file", AiStatusPhrases.tool(AiStatusPhrases.StepFile, "en").line)
    assertEquals("Waiting for the previous question", AiStatusPhrases.tool(AiStatusPhrases.StepQueued, "en").line)
    assertEquals(AiStatusPhrases.KindTool, AiStatusPhrases.tool(AiStatusPhrases.StepQueued).kind)
  }
}
