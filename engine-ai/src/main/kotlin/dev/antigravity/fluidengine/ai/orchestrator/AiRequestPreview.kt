package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.provider.AiFileTokens
import dev.antigravity.fluidengine.ai.provider.GeminiCodec
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec

/**
 * Il primo giro della domanda, con il payload neutro che l'engine passa agli adapter.
 * [estimatesRouting] e [estimatesSummary] indicano quando l'anteprima locale ha usato il
 * ripiego del router o del riassunto. [contextWindow] è null se il catalogo non la dichiara.
 */
data class AiRequestPreview(
  val systemPrompt: String,
  val messages: List<Message>,
  val tools: List<ToolSpec>,
  val modelId: String,
  val contextWindow: Int?,
  val breakdown: AiContextBreakdown,
  val estimatesRouting: Boolean,
  val estimatesSummary: Boolean,
)

/**
 * I gettoni stimati in ingresso. [history] comprende il riassunto e i risultati degli strumenti
 * riletti. In [question] rientrano il contesto del turno e l'eventuale richiesta di concludere.
 * I ripieghi testuali di nuovi allegati contano in [newAttachments].
 */
data class AiContextBreakdown(
  val system: Int,
  val tools: Int,
  val history: Int,
  val historyAttachments: Int,
  val newAttachments: Int,
  val question: Int,
) {
  val total: Int get() = system + tools + history + historyAttachments + newAttachments + question
}

internal fun estimateRequestContext(
  messages: List<Message>,
  tools: List<ToolSpec>,
  questionIndex: Int,
  questionWithContext: String,
  provider: ProviderId,
  model: String,
): AiContextBreakdown {
  val system = messages.take(1)
  val history = messages.subList(1, questionIndex)
  val user = messages[questionIndex] as Message.User
  val finalPrompt = messages.subList(questionIndex + 1, messages.size)

  fun estimate(group: List<Message>) = HistoryCompactor.estimateTokens(group, provider, model)
  fun binaryTokens(message: Message.User) =
    message.parts.filterNot { it.isText }.sumOf { AiFileTokens.part(it, provider, model) }

  val oldFiles = history.filterIsInstance<Message.User>().sumOf(::binaryTokens)
  val historyText = HistoryCompactor.estimateTokens(
    history.map { message ->
      if (message is Message.User && message.hasBinaryParts) Message.User(message.text) else message
    }, provider, model,
  )
  val currentText = estimate(listOf(Message.User(user.text)) + finalPrompt)
  val question = estimate(listOf(Message.User(questionWithContext)) + finalPrompt)
  val toolJson = if (provider == ProviderId.GEMINI) GeminiCodec.declarations(tools) else OpenAiCompatCodec.tools(tools)
  return AiContextBreakdown(
    system = estimate(system),
    tools = HistoryCompactor.estimateTokens(toolJson.toString()),
    history = historyText,
    historyAttachments = oldFiles,
    newAttachments = binaryTokens(user) + (currentText - question).coerceAtLeast(0),
    question = question,
  )
}

/** Copia i contenitori mutabili toccati dalla preparazione del turno senza ricopiare gli allegati. */
internal fun Conversation.copyForRequestPreview(): Conversation = Conversation(id, startedAtMillis).also { copy ->
  copy.exchanges += exchanges
  copy.lastToolRound = lastToolRound
  copy.lastGroups = lastGroups
  copy.lastToolNames = lastToolNames
  copy.loadedGroups += loadedGroups
  copy.loadedCategories += loadedCategories
  copy.loadedTools += loadedTools
  copy.summary = summary
}
