package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

// F8.63 · Gli attrezzi delle prove della tastiera (K-02, K-03, K-05): la tabella con Fluid Keyboard vera, un'altra app
// con le chat di testo (per le chat d'altri), la scuola (la strada della 3) e l'archivio (i file); l'ospite del 5.

internal object Kbd {
  const val Pkg = AiAssistPolicy.KeyboardPackage
  const val Other = "dev.prova.altra.tastiera"

  val caller = AiAssistCaller(Pkg, "Fluid Keyboard")
  val other = AiAssistCaller(Other, "Altra tastiera")

  /** La voce della tastiera e' quella vera della tabella di serie. */
  val policy = AiAssistPolicy(
    mapOf(
      Pkg to AiAssistPolicy.DEFAULT.getValue(Pkg),
      Other to AiAssistPolicy.Entry(Other, "Altra tastiera", setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeChat)),
      Apps.School to AiAssistPolicy.Entry(Apps.School, "Scuola", AiAssistPolicy.AllScopes),
      Archive.Pkg to AiAssistPolicy.Entry(Archive.Pkg, "Archivio", setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeFile)),
    ),
  )

  fun consents(): InMemoryAiAssistConsentStore = InMemoryAiAssistConsentStore().apply {
    listOf(Pkg, Other, Apps.School, Archive.Pkg).forEach { setAppConsent(it, AiAssistConsentState.Allowed) }
    setFileConsent(Archive.Pkg, AiAssistConsentState.Allowed)
  }
}

/** L'ospite del 5 (con [texts]) o di prima (senza), con la cronologia «Dalle app» da guardare. */
internal fun TestScope.v5Host(
  executor: AiAssistExecutor,
  history: AiAssistHistory? = InMemoryAiAssistHistory(),
  texts: AiAssistTextChats? = AiAssistTextChats(InMemoryAiAssistChatStore()),
  consents: AiAssistConsentStore = Kbd.consents(),
  limits: AiAssistLimits = AiAssistLimits(),
  files: AiAssistFileHost? = null,
  policy: AiAssistPolicy = Kbd.policy,
  ready: () -> ReadyState = { ReadyState(true) },
): AiAssistHost = AiAssistHost(
  executor, consents, policy, limits, ready, this, clock = { testScheduler.currentTime }, history = history,
  wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = files,
  io = StandardTestDispatcher(testScheduler), texts = texts,
)

/** Una domanda del 5 sul filo, come la scrive il cliente. */
internal fun v5Json(request: AiAssistRequest, sendId: String? = AiAssistChatIds.next()): JsonObject = AiAssistProtocol.askRequest(request, sendId)

internal fun none(task: AiAssistTask, field: AiAssistField? = null, language: String = "it") =
  AiAssistRequest(task, history = AiAssistRequest.HistoryNone, field = field, language = language)

internal fun full(question: String, chat: AiAssistChat = AiAssistChat.New, field: AiAssistField? = null) =
  AiAssistRequest(AiAssistTask.answer(question), chat = chat, history = AiAssistRequest.HistoryFull, field = field, language = "it")

/** Il JSON con un campo cambiato (per le richieste che il cliente non scriverebbe mai). */
internal fun JsonObject.with(key: String, value: kotlinx.serialization.json.JsonElement): JsonObject = JsonObject(this + (key to value))

internal fun JsonObject.without(vararg keys: String): JsonObject = JsonObject(this - keys.toSet())

/** Tutto quello che e' restato in PampAI: le voci di «Dalle app» e le chat. */
internal fun traces(history: AiAssistHistory?, texts: AiAssistTextChats?): Int =
  ((history as? InMemoryAiAssistHistory)?.entries()?.size ?: 0) + (texts?.chats?.all()?.size ?: 0)
