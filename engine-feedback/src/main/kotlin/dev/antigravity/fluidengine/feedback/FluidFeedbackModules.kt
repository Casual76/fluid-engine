package dev.antigravity.fluidengine.feedback

/**
 * Quali moduli facoltativi ci sono nel build di questa app (F8.69, K-07.11 della Fluid Keyboard).
 *
 * `engine-feedback` non obbliga più a portare `engine-diagnostics` (la coda degli arresti e il registro circolare; manda
 * dati in rete se l'app gli dà un indirizzo) né `engine-ink` (segnare lo screenshot col dito; porta una libreria nativa):
 * entrano se il `settings.gradle` dell'app li include, come prima, e se non ci sono la segnalazione funziona lo stesso.
 * La scelta si fa quando l'app si compila (`engine-feedback/build.gradle`), non a runtime: qui c'è il «modulo presente»
 * per chi, in un'impostazione o in una pagina, deve sapere cosa offre la segnalazione di questa app.
 *
 * ```kotlin
 * val segnatura = FluidFeedbackModules.hasInk // «Segna lo screenshot» è nel foglio solo se è vero
 * ```
 */
object FluidFeedbackModules {
  /**
   * Vero se `engine-diagnostics` è nel build: la segnalazione porta gli ultimi arresti e il registro circolare (se l'utente
   * li lascia). Falso: non li ha, e `FluidFeedbackInfo.collect` li lascia vuoti.
   */
  val hasDiagnostics: Boolean get() = FeedbackHasDiagnostics

  /**
   * Vero se `engine-ink` è nel build: lo screenshot si segna col dito prima di allegarlo. Falso: entra com'è, senza
   * il tasto «Segna».
   */
  val hasInk: Boolean get() = FeedbackHasInk
}
