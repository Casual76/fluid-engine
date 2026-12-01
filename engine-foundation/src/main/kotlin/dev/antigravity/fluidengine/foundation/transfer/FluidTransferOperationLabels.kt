package dev.antigravity.fluidengine.foundation.transfer

// F8.36 · Le parole di un'operazione sui file stanno qui, in foundation, dalla F8.36: le usano la pagina «Trasferimenti»
// e la pillola (engine-ui, che le tiene in `FluidTransferLabels`) e la notifica viva della coda (engine-transfer, nelle
// sue `TransferNotificationPhrases`), che non dipendono l'una dall'altra. Prima (F8.33) la classe stava in engine-ui:
// `dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferOperationLabels` resta come alias, chi la importava da li'
// non cambia niente.

/**
 * F8.33 · Le parole di un'operazione sui file nella pagina «Trasferimenti» (Copia, Sposta, Comprimi, Estrai e dalla F8.36
 * le altre), scritte per intero perché il genere cambia («Copia completata», «Spostamento completato»): [name] sta
 * davanti ai numeri mentre corre e nelle frasi ferme, [running] quando non c'è ancora una percentuale, le altre alla fine.
 *
 * F8.36:
 * - [spoken] è il nome che TalkBack dice, quando quello scritto è corto e il senso pieno serve all'orecchio
 *   («Eliminazione» si vede, «Eliminazione nel cestino» si sente). Di serie è [name].
 * - [plural] sono le parole per più elementi, quando cambiano col numero («Spostato nel cestino», «Spostati nel cestino»).
 *   La pagina e la notifica scelgono con [forCount]: il singolare per un elemento solo (o per un'operazione che non conta
 *   i file), il plurale da 2 in su e per 0. Di serie le parole non cambiano: le operazioni dell'engine hanno un nome che
 *   non si accorda col numero.
 */
data class FluidTransferOperationLabels(
  val name: String,
  val running: String,
  val completed: String,
  val failed: String,
  val cancelled: String,
  val spoken: String = name,
  val plural: FluidTransferOperationLabels? = null,
) {
  /** Le parole per [count] elementi: queste per uno, [plural] (se c'è) per gli altri numeri. */
  fun forCount(count: Int): FluidTransferOperationLabels = if (count == 1) this else plural ?: this

  companion object {
    /** Le parole di serie, in italiano, di un'operazione dell'engine; null per scaricare, caricare e le operazioni dell'app. */
    fun italian(direction: FluidTransferDirection): FluidTransferOperationLabels? = Italian[direction]

    /** Le parole di serie, in inglese; null come per [italian]. */
    fun english(direction: FluidTransferDirection): FluidTransferOperationLabels? = English[direction]

    private val Italian: Map<FluidTransferDirection, FluidTransferOperationLabels> by lazy {
      mapOf(
        FluidTransferDirection.Copy to FluidTransferOperationLabels(
          "Copia", "Copia in corso", "Copia completata", "Copia non riuscita", "Copia annullata"),
        FluidTransferDirection.Move to FluidTransferOperationLabels(
          "Spostamento", "Spostamento in corso", "Spostamento completato", "Spostamento non riuscito", "Spostamento annullato"),
        FluidTransferDirection.Compress to FluidTransferOperationLabels(
          "Compressione", "Compressione in corso", "Compressione completata", "Compressione non riuscita",
          "Compressione annullata"),
        FluidTransferDirection.Extract to FluidTransferOperationLabels(
          "Estrazione", "Estrazione in corso", "Estrazione completata", "Estrazione non riuscita", "Estrazione annullata"),
        FluidTransferDirection.Trash to FluidTransferOperationLabels(
          "Eliminazione", "Eliminazione in corso", "Eliminazione completata", "Eliminazione non riuscita",
          "Eliminazione annullata", spoken = "Eliminazione nel cestino"),
        FluidTransferDirection.Restore to FluidTransferOperationLabels(
          "Ripristino", "Ripristino in corso", "Ripristino completato", "Ripristino non riuscito", "Ripristino annullato",
          spoken = "Ripristino dal cestino"),
        FluidTransferDirection.EmptyTrash to FluidTransferOperationLabels(
          "Svuotamento", "Svuotamento in corso", "Svuotamento completato", "Svuotamento non riuscito",
          "Svuotamento annullato", spoken = "Svuotamento del cestino"),
        FluidTransferDirection.Protect to FluidTransferOperationLabels(
          "Protezione", "Protezione in corso", "Protezione completata", "Protezione non riuscita", "Protezione annullata"),
        FluidTransferDirection.Publish to FluidTransferOperationLabels(
          "Pubblicazione", "Pubblicazione in corso", "Pubblicazione completata", "Pubblicazione non riuscita",
          "Pubblicazione annullata"),
        FluidTransferDirection.Trim to FluidTransferOperationLabels(
          "Taglio", "Taglio in corso", "Taglio completato", "Taglio non riuscito", "Taglio annullato"),
      )
    }

    private val English: Map<FluidTransferDirection, FluidTransferOperationLabels> by lazy {
      mapOf(
        FluidTransferDirection.Copy to FluidTransferOperationLabels("Copy", "Copying", "Copy complete", "Copy failed", "Copy cancelled"),
        FluidTransferDirection.Move to FluidTransferOperationLabels("Move", "Moving", "Move complete", "Move failed", "Move cancelled"),
        FluidTransferDirection.Compress to FluidTransferOperationLabels(
          "Compression", "Compressing", "Compression complete", "Compression failed", "Compression cancelled"),
        FluidTransferDirection.Extract to FluidTransferOperationLabels(
          "Extraction", "Extracting", "Extraction complete", "Extraction failed", "Extraction cancelled"),
        FluidTransferDirection.Trash to FluidTransferOperationLabels(
          "Move to Trash", "Moving to Trash", "Moved to Trash", "Move to Trash failed", "Move to Trash cancelled"),
        FluidTransferDirection.Restore to FluidTransferOperationLabels(
          "Restore", "Restoring", "Restore complete", "Restore failed", "Restore cancelled", spoken = "Restore from Trash"),
        FluidTransferDirection.EmptyTrash to FluidTransferOperationLabels(
          "Empty Trash", "Emptying Trash", "Trash emptied", "Empty Trash failed", "Empty Trash cancelled"),
        FluidTransferDirection.Protect to FluidTransferOperationLabels(
          "Protection", "Protecting", "Protection complete", "Protection failed", "Protection cancelled"),
        FluidTransferDirection.Publish to FluidTransferOperationLabels(
          "Publish", "Publishing", "Published", "Publish failed", "Publish cancelled"),
        FluidTransferDirection.Trim to FluidTransferOperationLabels("Trim", "Trimming", "Trim complete", "Trim failed", "Trim cancelled"),
      )
    }
  }
}
