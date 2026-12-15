package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrase
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.ai.tools.AiStatusThought
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.foundation.FluidLanguage

/** Pacchetto per l'icona e nome visibile dello strumento, forniti dall'app che conosce il catalogo. */
data class AiStatusToolApp(val packageName: String? = null, val name: String? = null)

/**
 * La riga di stato da mostrare per un assistente attivo, con le stesse frasi fisse del ponte.
 * Gli stati conclusi e il riposo restituiscono null.
 *
 * [thoughtSummary] è l'eventuale sintesi già filtrata dall'app per la propria UI. Viene formattata
 * come titolo e paragrafi, separati dalla frase fissa. [thinkingIndex] permette di mantenere la
 * stessa frase quando si aggiorna la sintesi. Di serie la frase è stabile per la domanda.
 * [resolveToolApp] riceve il nome dello strumento, o la chiave del gruppo per uno stato precedente
 * all'introduzione di [AssistantState.Working.toolName]. Il nome visibile è l'etichetta dell'app.
 *
 * R39 · P-94 · Con [modelThoughts] (di serie) e senza [thoughtSummary], mentre il modello pensa la riga mostra il suo
 * pensiero di adesso ([AssistantState.Working.currentThought]: il titolo, o l'inizio del paragrafo) al posto della sola
 * frase fissa, che resta per TalkBack. Ogni passo nuovo del ragionamento e' un passo nuovo anche per
 * `AiStatusStep.append`; la sequenza intera, senza buchi, e' [AssistantState.Working.reasoning]. Falso: come prima.
 */
fun AssistantState.toAiStatusStep(
  language: String = FluidLanguage.current.tag,
  thoughtSummary: String? = null,
  thinkingIndex: Int? = null,
  resolveToolApp: (String) -> AiStatusToolApp? = { null },
  modelThoughts: Boolean = true,
): AiStatusStep? = when (this) {
  AssistantState.Idle, AssistantState.HeardNothing,
  is AssistantState.Done, is AssistantState.Failed, is AssistantState.Cancelled -> null

  is AssistantState.Listening -> fixedStep(AiStatusPhrases.StepListen, language)
  AssistantState.Transcribing -> fixedStep(AiStatusPhrases.StepTranscribe, language)
  is AssistantState.Classifying -> fixedStep(AiStatusPhrases.StepSearchTools, language)
  is AssistantState.WaitingRateLimit -> fixedStep(AiStatusPhrases.StepWait, language)
  is AssistantState.SwitchingProvider -> fixedStep(AiStatusPhrases.StepSwitchProvider, language)
  is AssistantState.Answering -> fixedStep(AiStatusPhrases.StepWrite, language)
  is AssistantState.AwaitingConfirmation -> fixedStep(AiStatusPhrases.StepConfirm, language)

  is AssistantState.Working -> when {
    statusKey == "more_tools" -> fixedStep(AiStatusPhrases.StepSearchTools, language)
    statusKey == "deep_model" -> fixedStep(AiStatusPhrases.StepDeep, language)
    toolName != null -> toolStatusStep(toolName, language, resolveToolApp)
    else -> {
      val index = thinkingIndex ?: AiStatusPhrases.firstThinking(question.hashCode())
      val app = statusKey.takeUnless { it == "thinking" }?.let(resolveToolApp)?.valid()
      val phrase = AiStatusPhrases.fromLine(statusKey, language, hasApp = app?.packageName != null, seed = index, appName = app?.name)
      if (phrase.kind != AiStatusPhrases.KindThinking) phrase.step(app?.packageName)
      else {
        val thought = thoughtSummary?.let { AiStatusPhrases.thought(it) }
          ?: currentThought?.takeIf { modelThoughts }?.let { AiStatusThought(it.title, it.text) }
        AiStatusStep(
          AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, language),
          icon = AiStatusPhrases.IconThinking, title = thought?.title, text = thought?.text,
        )
      }
    }
  }
}

/** La firma di R38, senza `modelThoughts` (R39, P-94): chi e' compilato su R38 vede la riga di prima, senza i pensieri. */
@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
fun AssistantState.toAiStatusStep(
  language: String = FluidLanguage.current.tag,
  thoughtSummary: String? = null,
  thinkingIndex: Int? = null,
  resolveToolApp: (String) -> AiStatusToolApp? = { null },
): AiStatusStep? = toAiStatusStep(language, thoughtSummary, thinkingIndex, resolveToolApp, modelThoughts = false)

/**
 * Il passo di uno strumento [name]: la frase fissa del catalogo, con l'icona e il nome dell'app se [resolveToolApp] li sa.
 * Gli strumenti dell'engine hanno i loro passi: cercare uno strumento (`cerca_strumenti`, `altri_tool`, `apri_categoria`,
 * `apri_sottocategoria`) e passare al modello profondo (`modello_avanzato`).
 */
internal fun toolStatusStep(name: String, language: String, resolveToolApp: (String) -> AiStatusToolApp?): AiStatusStep = when (name) {
  ToolRegistry.MORE_TOOLS, ToolRegistry.OPEN_CATEGORY, ToolRegistry.OPEN_GROUP, ToolRegistry.SEARCH_TOOLS -> fixedStep(AiStatusPhrases.StepSearchTools, language)
  ToolRegistry.DEEP_MODEL -> fixedStep(AiStatusPhrases.StepDeep, language)
  else -> {
    val app = resolveToolApp(name)?.valid()
    AiStatusPhrases.tool(name, language, hasApp = app?.packageName != null, appName = app?.name).step(app?.packageName)
  }
}

private fun fixedStep(key: String, language: String): AiStatusStep = AiStatusPhrases.tool(key, language).step()

private fun AiStatusPhrase.step(app: String? = null) = AiStatusStep(kind, line, app, icon)

private val AppPackage = Regex("[A-Za-z0-9_.]{1,128}")
private val AppLabel = Regex("[\\p{L}\\p{N} .'&+-]{1,32}")

private fun AiStatusToolApp.valid(): AiStatusToolApp? {
  val pkg = packageName?.takeIf(AppPackage::matches)
  val label = name?.trim()?.takeIf(AppLabel::matches)
  return if (pkg == null && label == null) null else AiStatusToolApp(pkg, label)
}
