package dev.antigravity.fluidengine.ai.bridge.assist.testing

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditOutput
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscript
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistDictationReceipts
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** I pezzi di prova per montare un [dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost] senza rete. */
class AiAssistHostFixtures(
  val transcriber: FakeAiAssistTranscriber = FakeAiAssistTranscriber(),
  script: suspend (AiAssistCall, AiAssistSink) -> Unit,
) {
  val executor = ScriptedAiAssistExecutor(script)
  val chats = InMemoryAiAssistChatStore()
  val receipts = InMemoryAiAssistDictationReceipts()
  val importer = InMemoryAiAssistChatImporter()
}

/** Un esecutore a copione, che ricorda le chiamate e se e' stato cancellato. */
class ScriptedAiAssistExecutor(private val script: suspend (AiAssistCall, AiAssistSink) -> Unit) : AiAssistExecutor {
  val calls = ArrayList<AiAssistCall>()
  var cancelled = 0
  var finished = 0

  override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
    calls += call
    try {
      script(call, sink)
      finished++
    } catch (e: CancellationException) {
      cancelled++
      throw e
    }
  }
}

/** Il servizio di trascrizione finto: le capacita' da cambiare, il copione, le chiamate e cosa ha visto. */
class FakeAiAssistTranscriber(
  var caps: AiAssistDictationCapabilities? = AiAssistDictationCapabilities(),
  var script: suspend (AiAssistTranscription) -> AiAssistTranscript = { delay(100); AiAssistTranscript(DefaultText, "it") },
) : AiAssistTranscriber {
  val calls = ArrayList<AiAssistTranscription>()

  /** Quanti byte c'erano nella copia di PampAI quando il servizio l'ha letta (-1: la copia non c'era). */
  val sawBytes = ArrayList<Long>()
  var cancelled = 0

  override fun capabilities(caller: AiAssistCaller): AiAssistDictationCapabilities? = caps

  override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript {
    calls += call
    sawBytes += if (call.audio.isFile) call.audio.length() else -1L
    try {
      return script(call)
    } catch (e: CancellationException) {
      cancelled++
      throw e
    }
  }

  companion object {
    const val DefaultText = "ehm ciao Marco virgola ci vediamo domani alle cinque"
  }
}

/**
 * R38 · P-32 · Il servizio di modifica delle foto finto (Allegato A § 10): capacita' da cambiare ([caps]), il sì
 * dell'utente a copione ([answer]), la risposta a copione ([script], di serie l'immagine ricevuta rimandata uguale), le
 * chiamate e le conferme chieste. Nessuna rete: le prove contano le chiamate.
 */
class FakeAiAssistImageEditor(
  var caps: AiAssistImageEditCapabilities = AiAssistImageEditCapabilities(
    ready = true, cost = AiAssistImageEdit.CostFree, service = FakeService, model = FakeModel,
  ),
  var answer: suspend (AiAssistImageEditConfirmation) -> Boolean = { true },
  var script: suspend (AiAssistImageEditCall) -> AiAssistImageEditOutput = { call ->
    AiAssistImageEditOutput(call.image, call.mime, "Fatto.", FakeService, FakeModel, AiAssistImageEdit.CostFree)
  },
) : AiAssistImageEditor {
  val calls = ArrayList<AiAssistImageEditCall>()
  val confirmations = ArrayList<AiAssistImageEditConfirmation>()
  var cancelled = 0

  override fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities = caps

  override suspend fun confirm(request: AiAssistImageEditConfirmation): Boolean {
    confirmations += request
    return answer(request)
  }

  override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
    calls += call
    try {
      return script(call)
    } catch (e: CancellationException) {
      cancelled++
      throw e
    }
  }

  companion object {
    const val FakeService = "Servizio finto"
    const val FakeModel = "Modello finto"
  }
}
