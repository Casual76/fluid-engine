package dev.antigravity.fluidengine.aiui.aria

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState

/**
 * Lo stato della Perla dallo stato dell'assistente di `engine-ai`: un'app che ha già un `AssistantState` scrive
 * `FluidAriaMark(state = assistant.ariaState())` e non tiene una seconda macchina a stati.
 *
 * - riposo: [AssistantState.Idle], «non ho sentito niente», una domanda annullata, e **l'attesa di una conferma**:
 *   lì Aria non sta lavorando, aspetta chi la usa;
 * - ascolto: [AssistantState.Listening] (il livello del microfono non sta nello stato: va in `level`);
 * - pensa: la trascrizione, il router, l'attesa di un limite, il cambio di servizio, e il giro dei tool quando la
 *   chiave di stato è `thinking`;
 * - strumenti: ogni altro giro dei tool (la chiave di un gruppo di strumenti, `more_tools`);
 * - risponde, finito, errore: [AssistantState.Answering], [AssistantState.Done], [AssistantState.Failed].
 */
fun AssistantState.ariaState(): FluidAriaState = when (this) {
  is AssistantState.Listening -> FluidAriaState.Listening
  AssistantState.Transcribing, is AssistantState.Classifying, is AssistantState.WaitingRateLimit,
  is AssistantState.SwitchingProvider,
  -> FluidAriaState.Thinking
  is AssistantState.Working -> if (statusKey == ThinkingStatusKey) FluidAriaState.Thinking else FluidAriaState.UsingTools
  is AssistantState.Answering -> FluidAriaState.Answering
  is AssistantState.Done -> FluidAriaState.Done
  is AssistantState.Failed -> FluidAriaState.Error
  AssistantState.Idle, AssistantState.HeardNothing, is AssistantState.AwaitingConfirmation, is AssistantState.Cancelled,
  -> FluidAriaState.Idle
}

/** La chiave di stato con cui l'orchestratore dice «sto pensando» fra un giro di strumenti e l'altro. */
private const val ThinkingStatusKey = "thinking"
