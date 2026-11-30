package dev.antigravity.fluidengine.ai.provider

/**
 * I «router di modelli» (4.0, F9.12): un nome di modello che non e' un modello, ma un servizio che a ogni richiesta ne
 * sceglie uno. Su OpenRouter sono quelli che cominciano per `openrouter/`: `openrouter/free` (un gratuito a caso, la chat
 * di serie dalla F9.10j) e `openrouter/auto` (sceglie anche fra quelli a pagamento). La risposta dice quale ha usato
 * davvero (`ChatTurn.servedModel`).
 *
 * L'orchestratore li usa per tenere lo stesso modello per tutta una domanda (`AiOrchestratorConfig.keepTurnModel`);
 * l'interfaccia per chiamarli con un nome umano («Gratuiti a rotazione») e per sapere che le risposte cambiano modello.
 */
object ModelRouting {

  /** Vero se [model] su [provider] sceglie un modello a ogni richiesta. */
  fun isRouter(provider: ProviderId, model: String?): Boolean =
    provider == ProviderId.OPENROUTER && model != null && model.startsWith("openrouter/")
}
