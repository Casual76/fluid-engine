package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.*
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.overlay.assistantSentences
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Solo il trasporto è finto. La pubblicazione dei parziali e la storia sono quelle di ask. */
internal class LocalAnswer(
  private val parts: List<String>,
  private val interrupted: Boolean = false,
  private val emptyFirst: Boolean = false,
  config: AiOrchestratorConfig = AiOrchestratorConfig(),
) : ChatProvider {
  private enum class Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
    ONE("uno", "one", "uno"),
  }

  override val id = ProviderId.GEMINI
  val requests = mutableListOf<ChatRequest>()
  private var completions = 0
  val partials = mutableListOf<AssistantState.Answering>()
  val conversation = Conversation(1L, 0L)
  private val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
  private val usage = Usage(3, 5, 8)
  private val engine = AiOrchestrator(
    ToolRegistry<Unit>(emptyList(), Group.entries, actionGroup = Group.ONE),
    AiRouter(Group.entries, Group.ONE, "locale", defaultGroups = listOf(Group.ONE)),
    AiDiagnosticsLog(), config = config, clock = { 1_000L },
  )

  private fun capture() {
    val live = state.value as? AssistantState.Answering ?: return
    if (partials.lastOrNull() != live) partials += live
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    requests += request
    if (emptyFirst && requests.size == 1) {
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
      return@flow
    }
    if (interrupted) {
      emit(ChatDelta.Text("Prefisso interrotto"))
      throw AiError.Network("Interruzione simulata")
    }
    for (part in parts) {
      emit(ChatDelta.Text(part))
      capture()
    }
    emit(ChatDelta.Finish(FinishReason.STOP, usage, RateLimitInfo.EMPTY))
  }

  override suspend fun complete(request: ChatRequest): ChatTurn {
    check(interrupted)
    completions++
    return ChatTurn(Message.Assistant(parts.singleOrNull()), FinishReason.STOP, usage, RateLimitInfo.EMPTY)
  }

  override suspend fun listModels(): ModelCatalogue = error("Catalogo inatteso")
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("Audio inatteso")

  fun ask(question: String = "Prima", followUps: Int = 0): AssistantState.Done = runBlocking {
    val input = AskInput(
      question = question, mode = AskMode.VOICE, language = "it", settings = AiSettings(),
      providers = listOf(ReadyProvider(this@LocalAnswer, "modello", "stt", "piccolo")),
      toolContext = Unit, systemPrompt = "test", conversation = conversation, actionsEnabled = false,
      // Il classificatore userebbe complete anche prima di avviare lo stream.
      skipRouter = true, followUps = followUps,
    )
    val before = completions
    val result = engine.ask(input, state)
    assertFalse(result.log.classifierUsed)
    assertEquals(if (interrupted) 1 else 0, completions - before)
    capture() // Sotto la soglia il primo parziale esce solo dopo Finish.
    val done = AssistantState.Done(
      question, result.answer, result.chips, result.provider, input.mode, result.usage, result.toolsUsed,
      result.log.durationMillis, result.tierReached, result.log.switches, result.followUps,
    )
    val exchange = conversation.exchanges.last()
    assertEquals(question, exchange.question)
    assertEquals(id, exchange.provider)
    assertEquals(id, done.provider)
    assertEquals(usage, done.usage)
    assertEquals(exchange.answer, done.answer)
    assertEquals(exchange.chips, done.chips)
    assertEquals(exchange.followUps, done.followUps)
    done
  }
}

// Prefisso originale, prefisso salvato e segno da leggere. Il margine ridondante può sparire.
internal val literalPrefixes = listOf(
  Triple("\u2007>", "\u2007>", ">"),
  Triple("\u00a0\u2009>", "\u2009>", ">"),
  Triple("\u202f\u2009>", "\u2009>", ">"),
  Triple("\u20071.", "\u20071.", "1."),
)

class R38P6AskTest {
  @Test fun literalExampleSurvivesBothKindsOfHistory() {
    val options = fluidAssistantMarkdownOptions()
    for (nl in listOf("\n", "\r\n")) for ((prefix, savedPrefix, sign) in literalPrefixes) {
      val body = " a `x$nl[[apri:X]]`"
      val raw = prefix + body
      val saved = savedPrefix + body
      val expected = "$sign a x [[apri:X]]"
      for (long in listOf(true, false)) {
        val local = LocalAnswer(raw.chunked(13), config = AiOrchestratorConfig(longHistory = long))
        val done = local.ask()
        val exchange = local.conversation.exchanges.single()
        assertEquals(raw, local.partials.single().partial)
        assertEquals(saved, done.answer)
        assertTrue(done.chips.isEmpty())
        assertTrue(done.followUps.isEmpty())
        assertEquals(listOf(Message.Assistant(raw)), exchange.messages.filterIsInstance<Message.Assistant>())
        local.ask("Seconda")
        val replay = local.requests.last().messages.filterIsInstance<Message.Assistant>().single()
        assertEquals(if (long) raw else saved, replay.text)
        assertEquals(exchange, local.conversation.exchanges.first())
        for (text in listOf(raw, done.answer, exchange.answer, replay.text!!)) {
          assertEquals(expected, FluidMarkdownParser.plainText(text, options = options))
        }
      }
    }
  }

  @Test fun speechFollowsThePublishedStatesAndTheRealResult() {
    val options = fluidAssistantMarkdownOptions()
    for (nl in listOf("\n", "\r\n")) {
      val literal = "> esempio x [[apri:X]]."
      for ((prefix, first) in listOf(
        "\u00a0>" to listOf(literal),
        " \t\u00a0\t >" to listOf(literal),
        "\u202f>" to listOf(literal),
        "Nota.$nl\u00a0>" to listOf("Nota.", literal),
        "\t>" to listOf("esempio `x", "`."),
        "\u00a0-" to listOf("- esempio x [[apri:X]]."),
        "\u00a01." to listOf("1.", "esempio x [[apri:X]]."),
      ) + literalPrefixes.map { (prefix, _, sign) ->
        prefix to if (sign == "1.") listOf("1.", "esempio x [[apri:X]].") else listOf(literal)
      }) {
        val a = "$prefix esempio `x$nl[[apri:X]]`."
        val raw = "$a Due. Tre"
        val local = LocalAnswer(listOf(a, " Due. Tre"))
        val done = local.ask()
        assertEquals(listOf(a, raw), local.partials.map { it.partial })
        val direct = ChipParser.parse(raw)
        for (answer in listOf(done.answer, direct.text)) for (useB in listOf(false, true)) {
          var offset = 0
          val spoken = mutableListOf<String>()
          fun send(text: String, final: Boolean, expected: List<String>) {
            spoken += expected
            repeat(2) { i ->
              val next = assistantSentences(text, offset, final, options)
              assertEquals(text, if (i == 0) expected else emptyList(), next.sentences)
              assertEquals(text, spoken.joinToString(" ").length, next.nextOffset)
              offset = next.nextOffset
            }
          }
          send(local.partials.first().partial, false, first)
          if (useB) send(local.partials.last().partial, false, listOf("Due."))
          send(answer, true, if (useB) listOf("Tre") else listOf("Due.", "Tre"))
        }
        assertEquals(direct.chips, done.chips)
      }
    }
  }

  @Test fun literalNumberBeforeAnActionDoesNotStealTheNextWord() {
    for (nl in listOf("\n", "\r\n")) {
      val a = "\u00a01. [[apri:Esempio molto lungo"
      val local = LocalAnswer(listOf(a, "]]${nl}Due. Tre"))
      val done = local.ask()
      val options = fluidAssistantMarkdownOptions()
      val first = assistantSentences(local.partials.first().partial, 0, false, options)
      assertEquals(listOf("1."), first.sentences)
      val end = assistantSentences(done.answer, first.nextOffset, true, options)
      assertEquals(listOf("Due.", "Tre"), end.sentences)
      assertEquals("1. Due. Tre".length, end.nextOffset)
      assertEquals(listOf(AnswerChip("apri", "Esempio molto lungo")), done.chips)
    }
  }

  @Test fun replayKeepsExactlyOneOriginalAnswerWithItsMarkers() {
    for (nl in listOf("\n", "\r\n")) {
      val body = "\u00a0> a `x$nl[[apri:X]]` [[ignoto:Z]]"
      val raw = " \t$body$nl[[apri:Y]]$nl[[segue:Ancora?]]  "
      for (local in listOf(
        LocalAnswer(listOf(raw.take(25), raw.drop(25))),
        LocalAnswer(listOf(raw), interrupted = true),
        LocalAnswer(listOf(raw), emptyFirst = true),
        LocalAnswer(listOf(raw), config = AiOrchestratorConfig(maxRounds = 1)),
      )) {
        val done = local.ask(followUps = 2)
        assertEquals(raw, local.partials.last().partial)
        assertEquals(body, done.answer)
        assertEquals(listOf(AnswerChip("apri", "Y")), done.chips)
        assertEquals(listOf(AnswerChip("segue", "Ancora?")), done.followUps)
        val saved = local.conversation.exchanges.single()
        assertEquals(listOf(Message.Assistant(raw)), saved.messages.filterIsInstance<Message.Assistant>())
        assertEquals(Message.Assistant(raw), saved.messages.last())
        local.ask("Seconda", followUps = 2)
        assertEquals(2, local.conversation.exchanges.size)
        val replay = local.requests.last().messages
        assertEquals(listOf(Message.Assistant(raw)), replay.filterIsInstance<Message.Assistant>())
        assertEquals(1, replay.windowed(saved.messages.size).count { it == saved.messages })
        assertEquals(saved, local.conversation.exchanges.first())
      }
    }
  }

  @Test fun onlyOrdinaryProseIsTrimmed() {
    for (nl in listOf("\n", "\r\n")) {
      val open = "```py${nl}if True:$nl\tpass # [[apri:X]]   $nl$nl"
      for ((raw, clean) in listOf(" \t${nl}\u00a0Ciao!  $nl" to "Ciao!", open to open)) {
        val local = LocalAnswer(listOf(raw))
        val done = local.ask()
        assertEquals(clean, done.answer)
        assertTrue(done.chips.isEmpty())
        assertEquals(raw, (local.conversation.exchanges.single().messages.last() as Message.Assistant).text)
        assertEquals(clean, ChipParser.parse(raw).text)
      }
    }
  }

  @Test fun absentAndBlankAnswersStillFailWithoutHistory() {
    for (parts in listOf(emptyList(), listOf(""), listOf(" \t\u00a0\r\n"))) for (interrupted in listOf(false, true)) {
      val local = LocalAnswer(parts, interrupted)
      val failure = assertThrows(AssistantFailure::class.java) { local.ask() }
      assertEquals(SwitchReason.EMPTY_ANSWER, failure.reason)
      assertEquals(2, local.requests.size)
      assertTrue(local.conversation.exchanges.isEmpty())
    }
  }
}
