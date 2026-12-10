package dev.antigravity.fluidengine.aiui.markdown

import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions

/**
 * Come si legge il testo di una risposta dell'assistente: i marcatori `[[tipo:valore]]` che il modello
 * scrive per i chip sotto la risposta (`apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`, `segue`: i tipi di serie,
 * `FluidMarkdownOptions.DefaultChipTypes`) spariscono dal testo
 * (a fine risposta diventano chip, e mostrarli mentre arrivano non dice niente), **ma non dentro il codice**
 * e non quelli che non cominciano con un tipo conosciuto (`[[1, 2]]` resta testo): la stessa regola di `ChipParser`. Un'app con tipi
 * suoi (`[[radar]]`) disegna con `FluidAssistantMarkdownOptions.copy(chipTypes = FluidMarkdownOptions.DefaultChipTypes + setOf("radar"))`
 * (le bolle, la card e il pannello dell'engine usano quello di serie: il testo finito, quello salvato, e' gia' pulito da
 * `AskInput.chipTypes`).
 *
 * Il Markdown e' quello di engine-ui (`FluidMarkdown`, `FluidMarkdownParser`), che di serie non li
 * tocca: un testo qualunque puo' usare le parentesi doppie per se'. Qui sta la parte che sa cos'e' un
 * assistente. Le bolle, la card e il pannello lo passano da soli; chi disegna una risposta per conto
 * suo (una cronologia, un'anteprima) lo passa come `options`.
 */
val FluidAssistantMarkdownOptions = FluidMarkdownOptions(hideChipMarkers = true)
