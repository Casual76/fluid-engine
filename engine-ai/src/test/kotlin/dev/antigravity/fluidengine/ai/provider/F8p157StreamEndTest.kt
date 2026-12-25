package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.FailoverDecision
import dev.antigravity.fluidengine.ai.orchestrator.FailoverPolicy
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.smAsk
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class F8p157StreamEndTest {
  private val request = ChatRequest("fixture", listOf(Message.User("q")))

  @Test fun emptyEofAndMetadataOnlyEofAreParseFailuresWithoutFailover() = runBlocking {
    val incomplete = listOf(
      "",
      ": keep-alive\n\n",
      event("""{"model":"fixture","choices":[{"delta":{"role":"assistant"},"finish_reason":null}]}"""),
      blankText,
    )
    for (wire in incomplete) {
      TinyHttpServer().use { server ->
        server.handle("/chat/completions") { _, response -> sse(response, wire) }
        val deltas = mutableListOf<ChatDelta>()
        val failure = runCatching { provider(server).stream(request).toList(deltas) }.exceptionOrNull()
        assertTrue("Atteso errore di stream per ${wire.replace("\n", "\\n")}, ricevuto $deltas", failure is AiError.Parse)
        assertTrue(deltas.none { it is ChatDelta.Finish })
        assertEquals(
          FailoverDecision.Fail(FailureKind.PROVIDER, null),
          FailoverPolicy().decide(failure!!, ProviderId.OPENROUTER, listOf(ProviderId.GROQ), 0, 0, 90_000),
        )
      }
    }
  }

  @Test fun anEmptyEofDoesNotReplayTheHttpRequest() = assertNoReplay("")

  @Test fun aWhitespaceOnlyEofDoesNotReplayTheHttpRequest() = assertNoReplay(blankText)

  private fun assertNoReplay(firstReply: String) {
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/chat/completions") { _, response ->
        val wire = if (requests.incrementAndGet() == 1) firstReply else event("""{"choices":[{"delta":{"content":"retry"}}]}""")
        sse(response, wire)
      }
      val failure = runCatching { smAsk(ReadyProvider(provider(server), "fixture", "stt", null)) }.exceptionOrNull()
      assertEquals(1, requests.get())
      assertEquals(FailureKind.PROVIDER, (failure as? AssistantFailure)?.kind)
    }
  }

  @Test fun doneAloneCompletesEvenWithoutATerminatingBlankLine() = runBlocking {
    for (wire in listOf(event("[DONE]") + event("""{"choices":[{"delta":{"content":"late"}}]}"""), "data: [DONE]")) {
      val finish = collect(wire).single() as ChatDelta.Finish
      assertEquals(FinishReason.STOP, finish.reason)
      assertNull(finish.usage)
    }
  }

  @Test fun textAndToolCallCanFinishAtEof() = runBlocking {
    val text = collect(event("""{"choices":[{"delta":{"content":"ok"}}]}"""))
    assertEquals(ChatDelta.Text("ok"), text.first())
    assertTrue(text.last() is ChatDelta.Finish)
    // R39.5 · A2: una chiamata a strumento senza [DONE] ne' finish_reason non chiude come valida (rischio argomenti
    // mancanti diventati {}); con la fine confermata da finish_reason o [DONE] chiude normalmente.
    val unconfirmed = runCatching {
      collect(event("""{"choices":[{"delta":{"tool_calls":[{"id":"call","function":{"name":"lookup","arguments":"{}"}}]}}]}"""))
    }.exceptionOrNull()
    assertTrue("atteso AiError.Parse su chiamata senza conferma di fine, avuto $unconfirmed", unconfirmed is AiError.Parse)
    val tool = collect(
      event("""{"choices":[{"delta":{"tool_calls":[{"id":"call","function":{"name":"lookup","arguments":"{}"}}]}}]}""") +
        event("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}"""),
    )
    assertEquals(ChatDelta.ToolCallPart(0, "call", "lookup", "{}"), tool.first())
    assertTrue(tool.last() is ChatDelta.Finish)
  }

  @Test fun finishReasonOrUsageCanFinishAtEofWithoutContent() = runBlocking {
    val finish = collect(event("""{"choices":[{"delta":{},"finish_reason":"length"}]}""")).single() as ChatDelta.Finish
    assertEquals(FinishReason.LENGTH, finish.reason)
    val usage = collect(event("""{"choices":[],"usage":{"prompt_tokens":3,"completion_tokens":0}}""")).single() as ChatDelta.Finish
    assertEquals(3, usage.usage?.totalTokens)
  }

  private suspend fun collect(wire: String): List<ChatDelta> = TinyHttpServer().use { server ->
    server.handle("/chat/completions") { _, response -> sse(response, wire) }
    provider(server).stream(request).toList()
  }

  private fun event(data: String): String = "data: $data\n\n"

  private val blankText = event("""{"choices":[{"delta":{"content":" "},"finish_reason":null}]}""")

  private fun sse(response: TinyHttpServer.Response, wire: String) {
    response.begin(200, mapOf("Content-Type" to "text/event-stream"))
    response.write(wire)
  }

  private fun provider(server: TinyHttpServer) = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "fixture") {
    override val id = ProviderId.OPENROUTER
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels(): ModelCatalogue = error("non previsto")
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non previsto")
  }
}
