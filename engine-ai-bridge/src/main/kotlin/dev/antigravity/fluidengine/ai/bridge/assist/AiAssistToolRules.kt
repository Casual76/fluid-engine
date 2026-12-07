package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import kotlinx.serialization.json.JsonObject

// F8.123 (M-15 di Pampa Mail, P-02 di PampAI) · Cosa puo' usare l'esecutore per una domanda di un'app, deciso
// dall'engine. Kotlin puro.

/**
 * Gli strumenti e i servizi di una domanda (`AiAssistCall.rules`), dalla tabella di F12.pampai.4a1.
 *
 * **Domanda non fidata** ([untrusted], `AiAssistRequest.untrusted`): valgono **solo le letture dell'app che chiede**.
 * Uno strumento passa se e' dell'app che chiama (uno strumento remoto con l'autorita' e il pacchetto che il sistema ha
 * dato per chi chiama, `AiAssistCaller.toolsAuthority`) **e** legge: non `isAction`, non `needsConfirmation`, non
 * `longRunning`, non `awaitsConfirmation`. Niente strumenti delle altre app, niente strumenti di PampAI (telefono:
 * contatti, calendario, SMS), niente connettori, niente rete (web, link, contenuti remoti), niente memoria (ne' leggere
 * ne' proporre ricordi), nessuna azione **neanche confermata**. Nel dubbio: no.
 *
 * **Domanda fidata**: le regole di prima. `tools = none` nessuno strumento; `caller_only` solo quelli dell'app che
 * chiede; `caller` (di serie) quello che decide PampAI ([admits] vero, [registry] torna il catalogo com'e'). I
 * `allows*` sono veri: l'engine non toglie niente, la tabella di PampAI resta sua.
 *
 * Come si usa, nell'esecutore:
 * ```kotlin
 * val rules = call.rules
 * val registry = rules.registry(catalogoCompleto)        // l'orchestratore vede solo questi
 * AskInput(…, actionsEnabled = rules.allowsActions, …)
 * val ricordi = if (rules.allowsMemory) memoria.pertinenti(domanda) else emptyList()
 * ```
 * **Il filtro va prima degli involucri dell'esecutore** (F8.123b, il `TracedTool` di PampAI): riconosce gli strumenti
 * remoti dell'app che chiede, e dentro un involucro non li vede (li scarta). Dopo il filtro gli involucri vanno bene:
 * l'orchestratore controlla i nomi ammessi.
 *
 * Ogni strumento del catalogo filtrato e' **avvolto in una guardia** che ricontrolla subito prima di girare: uno
 * strumento che non passa risponde con un errore senza chiamare niente. In piu' l'ospite ferma la domanda non fidata
 * se l'esecutore scrive una ricevuta, chiede una conferma o usa lo strumento di un'altra app (`AiAssistHost`).
 */
class AiAssistToolRules(
  val untrusted: Boolean,
  val tools: String,
  val caller: AiAssistCaller,
  /**
   * F8.123b: il segno della domanda nel contesto dell'esecutore. [registry] ci scrive i nomi degli strumenti ammessi:
   * l'orchestratore fa girare, in una domanda non fidata, solo quelli (anche dentro un involucro dell'app).
   */
  private val gate: FluidUntrusted? = null,
) {

  /** Si possono usare strumenti, almeno uno. */
  val allowsTools: Boolean get() = tools != AiAssistRequest.ToolsNone && (!untrusted || caller.toolsAuthority != null)

  /** Gli strumenti delle altre app (con la ricerca degli strumenti). Mai in una domanda non fidata. */
  val allowsOtherApps: Boolean get() = !untrusted && tools == AiAssistRequest.ToolsCaller

  /** Azioni e scritture (anche confermate), invii, uscite di dati. Mai in una domanda non fidata. */
  val allowsActions: Boolean get() = !untrusted && tools != AiAssistRequest.ToolsNone

  /** Le conferme dell'utente durante la domanda. Mai in una domanda non fidata. */
  val allowsConfirmations: Boolean get() = allowsActions

  /** I connettori (MCP). Mai in una domanda non fidata. */
  val allowsConnectors: Boolean get() = !untrusted

  /** La rete: il web, i link, i contenuti remoti (anche il precaricamento). Mai in una domanda non fidata. */
  val allowsNetwork: Boolean get() = !untrusted

  /** La memoria: leggere i ricordi, proporne di nuovi. Mai in una domanda non fidata. */
  val allowsMemory: Boolean get() = !untrusted

  /** Gli strumenti di PampAI stessa (telefono: contatti, calendario, SMS…). Mai in una domanda non fidata. */
  val allowsHostTools: Boolean get() = !untrusted && tools == AiAssistRequest.ToolsCaller

  /** [tool] puo' girare per questa domanda? */
  fun admits(tool: AiTool<*>): Boolean {
    val base = (tool as? Guarded<*>)?.inner ?: tool
    if (tools == AiAssistRequest.ToolsNone) return false
    if (!untrusted) return tools != AiAssistRequest.ToolsCallerOnly || ownedByCaller(base)
    return ownedByCaller(base) && reads(base)
  }

  /** Lo strumento e' dell'app che chiede: uno strumento remoto col suo ospite, come l'ha trovato il sistema. */
  fun ownedByCaller(tool: AiTool<*>): Boolean {
    val remote = ((tool as? Guarded<*>)?.inner ?: tool) as? RemoteTool<*> ?: return false
    val authority = caller.toolsAuthority ?: return false
    return remote.catalog.authority == authority && remote.catalog.packageName == caller.packageName
  }

  /**
   * Il catalogo per questa domanda. Fidata con `caller`: [full] com'e'. Altrimenti **solo** gli strumenti ammessi
   * ([admits]), ognuno avvolto nella guardia ([guard]), coi loro gruppi (e i padri) e **senza gruppi differiti**: la
   * ricerca degli strumenti non ha niente da trovare fuori da qui.
   */
  fun <C> registry(full: ToolRegistry<C>): ToolRegistry<C> {
    if (!untrusted && tools == AiAssistRequest.ToolsCaller) return full
    val kept = full.tools.filter { admits(it) }.map { guard(it) }
    // F8.123b/c: il segno ricorda i nomi e gli oggetti ammessi (la guardia e lo strumento vero): l'orchestratore e
    // `RemoteTool` fanno girare solo quelli, anche sotto un involucro dell'app che lo dice (`AiToolWrapper`).
    if (untrusted) kept.forEach { g -> gate?.admit(g, g.name); (g as? Guarded<*>)?.inner?.let { gate?.admit(it, g.name) } }
    val needed = LinkedHashSet<AiToolGroup>()
    kept.forEach { t -> var g: AiToolGroup? = t.group; while (g != null && needed.add(g)) g = g.parent }
    val groups = full.groups.filter { it in needed }
    return ToolRegistry(kept, groups, actionGroup = full.actionGroup?.takeIf { it in needed })
  }

  /** [tool] con la guardia: ricontrolla [admits] subito prima di girare, e se non passa risponde con un errore. */
  fun <C> guard(tool: AiTool<C>): AiTool<C> = if (tool is Guarded<C> && tool.rules === this) tool else Guarded(tool, this)

  private fun reads(tool: AiTool<*>): Boolean =
    !tool.isAction && !tool.needsConfirmation && !tool.longRunning && !tool.awaitsConfirmation

  /** Uno strumento con la guardia: tutto come [inner], ma [run] passa solo se le regole lo ammettono. */
  private class Guarded<C>(val inner: AiTool<C>, val rules: AiAssistToolRules) : AiTool<C>, AiToolWrapper {
    override val wrapped: AiTool<*> get() = inner
    override val name: String get() = inner.name
    override val group: AiToolGroup get() = inner.group
    override val description: String get() = inner.description
    override val parameters: JsonObject get() = inner.parameters
    override val needsConfirmation: Boolean get() = inner.needsConfirmation
    override val longRunning: Boolean get() = inner.longRunning
    override val isAction: Boolean get() = inner.isAction
    override val timeoutMillis: Long? get() = inner.timeoutMillis
    override val awaitsConfirmation: Boolean get() = inner.awaitsConfirmation

    override suspend fun describe(args: JsonObject, ctx: C): ConfirmationText? = inner.describe(args, ctx)

    override suspend fun run(args: JsonObject, ctx: C): ToolOutput =
      if (rules.admits(inner)) inner.run(args, ctx) else refused()

    override suspend fun run(args: JsonObject, ctx: C, execution: ToolExecution): ToolOutput =
      if (rules.admits(inner)) inner.run(args, ctx, execution) else refused()

    private fun refused(): ToolOutput = ToolOutput.error(RefusedText)
  }

  companion object {
    /** Cosa riceve il modello da uno strumento non ammesso. */
    const val RefusedText = "strumento non consentito in questa domanda"
  }
}
