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
  /** R38 · P-35: gruppo immagini acceso (`ScopeImages`, `assist_images`, `images.accept`), solo con `tools = keyboard`. */
  val images: Boolean = false,
  /** R38 · P-35 (H3): gruppo web acceso (`ScopeWeb`, `assist_web`, `web.accept`), solo con `tools = keyboard`. */
  val web: Boolean = false,
) {
  /** La firma della R37, senza [images] e [web]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    untrusted: Boolean,
    tools: String,
    caller: AiAssistCaller,
    gate: FluidUntrusted? = null,
  ) : this(untrusted, tools, caller, gate, images = false, web = false)

  /** Si possono usare strumenti, almeno uno. Chiusa per modalita' (V3-4): una modalita' sconosciuta vale falso. */
  val allowsTools: Boolean
    get() = when (tools) {
      AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly -> !untrusted || caller.toolsAuthority != null
      AiAssistRequest.ToolsKeyboard -> !untrusted && (images || web)
      AiAssistRequest.ToolsNone -> false
      else -> false
    }

  /** Gli strumenti delle altre app (con la ricerca degli strumenti). Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsOtherApps: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller -> true
      AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone, AiAssistRequest.ToolsKeyboard -> false
      else -> false
    }

  /** Azioni e scritture (anche confermate), invii, uscite di dati. Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsActions: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly -> true
      AiAssistRequest.ToolsNone, AiAssistRequest.ToolsKeyboard -> false
      else -> false
    }

  /** Le conferme dell'utente durante la domanda. Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsConfirmations: Boolean get() = allowsActions

  /** I connettori (MCP). Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsConnectors: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone -> true
      AiAssistRequest.ToolsKeyboard -> false
      else -> false
    }

  /** La rete: il web, i link, i contenuti remoti. In `keyboard` vera solo se almeno un gruppo e' acceso. */
  val allowsNetwork: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone -> true
      AiAssistRequest.ToolsKeyboard -> images || web
      else -> false
    }

  /** La memoria: leggere i ricordi, proporne di nuovi. Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsMemory: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone -> true
      AiAssistRequest.ToolsKeyboard -> false
      else -> false
    }

  /** Gli strumenti di PampAI stessa (telefono: contatti, calendario, SMS…). Mai in una domanda non fidata ne' in `keyboard`. */
  val allowsHostTools: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsCaller -> true
      AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone, AiAssistRequest.ToolsKeyboard -> false
      else -> false
    }

  /** R38 · P-35: gli strumenti delle immagini (`cerca_immagini`, `cerca_foto`, `modifica_immagine`). */
  val allowsImages: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsKeyboard -> images
      else -> false
    }

  /** R38 · P-35 (H3): gli strumenti web di testo (`cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`, `valuta`). */
  val allowsWeb: Boolean
    get() = !untrusted && when (tools) {
      AiAssistRequest.ToolsKeyboard -> web
      else -> false
    }

  /** [tool] puo' girare per questa domanda? Chiusa per modalita' (V3-4): una modalita' sconosciuta non ammette niente. */
  fun admits(tool: AiTool<*>): Boolean {
    val base = (tool as? Guarded<*>)?.inner ?: tool
    return when (tools) {
      AiAssistRequest.ToolsNone -> false
      AiAssistRequest.ToolsCaller -> if (!untrusted) true else ownedByCaller(base) && reads(base)
      AiAssistRequest.ToolsCallerOnly -> if (!untrusted) ownedByCaller(base) else ownedByCaller(base) && reads(base)
      AiAssistRequest.ToolsKeyboard -> {
        if (untrusted || base is RemoteTool<*>) return false
        (images && base.name in KeyboardImageTools) || (web && base.name in KeyboardWebTools)
      }
      else -> false
    }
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

    /** R38 · P-35: i tre strumenti del gruppo immagini in `tools = keyboard`. */
    val KeyboardImageTools: Set<String> = setOf("cerca_immagini", "cerca_foto", "modifica_immagine")

    /** R38 · P-35 (H3): i cinque strumenti del gruppo web in `tools = keyboard`. */
    val KeyboardWebTools: Set<String> = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta")

    /** R38 · P-35 (V3-4): gli otto soli nomi ammessi in `tools = keyboard`. */
    val KeyboardTools: Set<String> = KeyboardImageTools + KeyboardWebTools

    /**
     * R38 · P-35 § 1 (H3, V2-1, V3-6): gli strumenti web il cui testo libero **tocca** la domanda/chat
     * (`valuta` no: restituisce solo numeri di cambio).
     */
    val TouchingWebTools: Set<String> = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione")
  }
}
