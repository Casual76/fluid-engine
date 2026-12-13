package dev.antigravity.fluidengine.aiui.markdown

import dev.antigravity.fluidengine.ai.orchestrator.AskInput
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions

/**
 * Come si legge il testo di una risposta dell'assistente: i marcatori `[[tipo:valore]]` che il modello
 * scrive per i chip sotto la risposta (`apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`, `segue`: i tipi di serie,
 * `FluidMarkdownOptions.DefaultChipTypes`) spariscono dal testo
 * (a fine risposta diventano chip, e mostrarli mentre arrivano non dice niente), **ma non dentro il codice**
 * e non quelli che non cominciano con un tipo conosciuto (`[[1, 2]]` resta testo): la stessa regola di `ChipParser`. Un'app con tipi
 * suoi (`[[radar]]`) disegna con `FluidAssistantMarkdownOptions.copy(chipTypes = FluidMarkdownOptions.DefaultChipTypes + setOf("radar"))`
 * in `markdownOptions` delle bolle di risposta, della card, delle opzioni dell'overlay e del pannello,
 * anche mentre il testo arriva. Gli stessi tipi vanno in `AskInput.chipTypes`.
 *
 * Il Markdown e' quello di engine-ui (`FluidMarkdown`, `FluidMarkdownParser`), che di serie non li
 * tocca: un testo qualunque puo' usare le parentesi doppie per se'. Qui sta la parte che sa cos'e' un
 * assistente. Le bolle, la card e il pannello lo passano da soli; chi disegna una risposta per conto
 * suo (una cronologia, un'anteprima) lo passa come `options`.
 */
val FluidAssistantMarkdownOptions = FluidMarkdownOptions(hideChipMarkers = true)

/** Opzioni per la vista e per la voce integrata, con gli stessi parametri di [AskInput].
 * Un insieme vuoto disattiva i chip d'azione. `segue` resta sempre fra i tipi da togliere, come nel
 * testo salvato: con [followUps] positivo sono i seguiti, con zero spariscono e basta (C-6b3). */
fun fluidAssistantMarkdownOptions(
  chipTypes: Set<String> = ChipParser.KnownTypes,
  followUps: Int = 0,
): FluidMarkdownOptions = FluidAssistantMarkdownOptions.copy(chipTypes = ChipParser.effectiveTypes(chipTypes, followUps))

/** Le opzioni di una domanda, da passare anche durante lo stream a bolle, card e pannello. */
fun AskInput<*>.markdownOptions(): FluidMarkdownOptions = fluidAssistantMarkdownOptions(chipTypes, followUps)
