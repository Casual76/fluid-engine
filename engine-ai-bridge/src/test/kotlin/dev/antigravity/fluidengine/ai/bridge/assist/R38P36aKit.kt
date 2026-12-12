package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

internal const val NotesP7 = "dev.pampa.pampanotes"
internal val NotesCaller = AiAssistCaller(NotesP7, "Notes")
internal fun p7Consents() = InMemoryAiAssistConsentStore().apply {
  setAppConsent(NotesP7, AiAssistConsentState.Allowed)
  for (need in listOf("transcribe", "correct")) setNeedConsent(NotesP7, need, AiAssistConsentState.Allowed)
}

internal fun TestScope.p7Host(
  part: AiAssistHostPart? = null,
  consent: AiAssistConsentStore = p7Consents(),
  registry: AiAssistResultRegistry? = null,
) = AiAssistHost(ScriptedExecutor { _, _ -> }, consent, scope = this, io = StandardTestDispatcher(testScheduler),
  texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = registry, parts = listOfNotNull(part))

internal fun TestScope.p7Client(host: AiAssistHost, caller: AiAssistCaller = NotesCaller): AiAssistClient {
  val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 101)
  return AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, AiAssistConnector {
    object : AiAssistConnection {
      override fun close() {}
      override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
        return AiAssistReply.Ok(when (method) {
          AiAssistProtocol.METHOD_NEGOTIATE -> AiAssistHostProvider.dispatchImportOrNegotiate(
            method, host, caller.packageName, json.toString(), null)
          AiAssistProtocol.METHOD_SCOPE -> host.scope(caller, json)
          else -> AiAssistHostProvider.dispatchExtension(method, host, caller, json,
            onBatch?.let { send -> AiAssistListener { send(it); true } }).response
        })
      }
    }
  }, StandardTestDispatcher(testScheduler))
}
