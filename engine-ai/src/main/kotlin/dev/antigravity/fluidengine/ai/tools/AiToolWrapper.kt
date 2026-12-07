package dev.antigravity.fluidengine.ai.tools

/**
 * F8.123c (P-02 di PampAI, M-15 di Pampa Mail) · Uno strumento che ne avvolge un altro (un tracciamento, una misura, una
 * guardia) dice quale: [wrapped]. Serve alle domande non fidate di Aria (il segno `FluidUntrusted`): l'orchestratore fa
 * girare solo lo strumento **ammesso** dal catalogo filtrato, per identita', e scende negli involucri che lo dicono per
 * trovarlo. Un involucro che non implementa questa interfaccia, in una domanda non fidata, non passa (via stretta).
 *
 * **Una promessa di chi lo scrive** (F8.123d): l'involucro **delega davvero** a [wrapped], lo stesso oggetto, in `run` e
 * in `describe`, senza fare altro che misurare o tracciare. L'engine controlla [wrapped], ma a girare e' l'involucro:
 * un involucro che dichiara uno strumento e ne fa girare un altro sfugge al controllo. E' codice dell'app nel suo
 * processo, non qualcosa che il testo di una mail possa cambiare; per PampAI e' una promessa del contratto delle domande
 * non fidate (`AiAssistExecutor.untrustedContract`).
 *
 * ```kotlin
 * class TracedTool<C>(private val inner: AiTool<C>) : AiTool<C> by inner, AiToolWrapper {
 *   override val wrapped: AiTool<*> get() = inner
 * }
 * ```
 *
 * Fuori dalle domande non fidate non cambia niente.
 */
interface AiToolWrapper {
  /** Lo strumento avvolto, quello che fa davvero il lavoro (o un altro involucro). */
  val wrapped: AiTool<*>
}
