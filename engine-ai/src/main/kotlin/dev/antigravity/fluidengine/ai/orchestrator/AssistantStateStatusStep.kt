package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrase
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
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
 */
fun AssistantState.toAiStatusStep(
  language: String = FluidLanguage.current.tag,
  thoughtSummary: String? = null,
  thinkingIndex: Int? = null,
  resolveToolApp: (String) -> AiStatusToolApp? = { null },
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
    toolName != null -> {
      val app = resolveToolApp(toolName)?.valid()
      val phrase = AiStatusPhrases.tool(toolName, language, hasApp = app?.packageName != null, appName = app?.name)
      phrase.step(app?.packageName)
    }
    else -> {
      val index = thinkingIndex ?: AiStatusPhrases.firstThinking(question.hashCode())
      val app = statusKey.takeUnless { it == "thinking" }?.let(resolveToolApp)?.valid()
      val phrase = AiStatusPhrases.fromLine(statusKey, language, hasApp = app?.packageName != null, seed = index, appName = app?.name)
      if (phrase.kind != AiStatusPhrases.KindThinking) phrase.step(app?.packageName)
      else {
        val thought = thoughtSummary?.let { AiStatusPhrases.thought(it) }
        AiStatusStep(
          AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, language),
          icon = AiStatusPhrases.IconThinking, title = thought?.title, text = thought?.text,
        )
      }
    }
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
