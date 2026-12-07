package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Intent

/**
 * F9.13 · La logica dell'**Activity di passaggio** di PampAI (§ 9 della bozza), senza grafica: l'app la apre con
 * `AiAssistClient.openChatIntent(chatId)` e `StartActivityForResult` («Continua in PampAI», «Apri PampAI»). PampAI:
 *
 * 1. legge chi chiede dal sistema (`callingPackage`, con la firma: [AiAssistConsent.callerOf]);
 * 2. controlla che l'app sia in tabella con l'ambito `file`, non bloccata, e che la chat sia **sua** e pronta (F8.63:
 *    o, con l'ambito `chat`, una sua chat di testo del protocollo 5, per «Continua in PampAI» della tastiera);
 * 3. apre la chat dentro «Dalle app», nel suo task (Indietro torna all'app).
 *
 * Se qualcosa non torna apre PampAI **senza** la chat e senza dire altro ([Target.Home]): un'app non scopre se una chat
 * d'altri esiste.
 */
class AiAssistChatLink(private val host: AiAssistHost) {

  sealed interface Target {
    /** Aprire la chat [chatId] di [packageName] in «Dalle app». */
    class Chat(val chatId: String, val packageName: String) : Target {
      override fun toString(): String = "Target.Chat(…)"
    }

    /** Aprire PampAI e basta. */
    data object Home : Target
  }

  /** Dove portare una richiesta di [callingPackage] (dal sistema, gia' controllato nella firma) per [chatId]. */
  fun resolve(callingPackage: String?, chatId: String?): Target = resolveChat(callingPackage) { chatId }

  private inline fun resolveChat(callingPackage: String?, readChatId: () -> String?): Target {
    callingPackage ?: return Target.Home
    val entry = host.policy.entryFor(callingPackage) ?: return Target.Home
    if (AiAssistPolicy.ScopeFile !in entry.scopes && AiAssistPolicy.ScopeChat !in entry.scopes) return Target.Home
    if (host.consents.appConsent(callingPackage) == AiAssistConsentState.Denied) return Target.Home
    val record = host.ownedChat(callingPackage, readChatId())
      ?.takeIf { if (it.text) AiAssistPolicy.ScopeChat in entry.scopes else AiAssistPolicy.ScopeFile in entry.scopes }
      ?: return Target.Home
    return Target.Chat(record.chatId, callingPackage)
  }

  /** La stessa cosa, dall'Activity: il chiamante dal sistema e la chat dall'extra. */
  fun resolve(activity: Activity): Target {
    val intent = activity.intent
    if (!isRequest(intent)) return Target.Home
    return resolveChat(AiAssistConsent.callerOf(activity, host.policy)) {
      try {
        intent.getStringExtra(EXTRA_CHAT)
      } catch (_: RuntimeException) {
        // Android può lanciare BadParcelableException mentre legge il Bundle degli extra.
        null
      }
    }
  }

  companion object {
    /** L'azione dell'Activity di passaggio. */
    const val ACTION = "dev.antigravity.fluidengine.ai.action.OPEN_ASSIST_CHAT"

    /** L'extra col nome segreto della chat. */
    const val EXTRA_CHAT = "dev.antigravity.fluidengine.ai.extra.ASSIST_CHAT"

    fun isRequest(intent: Intent?): Boolean = intent?.action == ACTION
  }
}
