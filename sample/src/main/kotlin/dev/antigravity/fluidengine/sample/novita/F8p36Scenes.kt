package dev.antigravity.fluidengine.sample.novita

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteSweep
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferOperation
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.fluid.transfer.LocalFluidTransferLabels

// F8.36 · E-14 di Pampa Archive: le operazioni di un gestore di file nella pagina «Trasferimenti» vera. Una coda finta in
// memoria, ferma (niente avanzamento che corre da solo: la pagina a riposo non ridisegna), che risponde ai tasti come una
// coda vera: «Pausa», «Riprendi», «Annulla», «Riprova»; «Scegli» e «Controlla» fanno quello che farebbe il foglio dell'app
// (tiene tutti e due i file, segna l'esito come visto).

/** L'operazione dell'app della scena: dichiarata con un nome stabile, la sua icona e le sue parole, anche al plurale. */
internal val F8p36Shred: FluidTransferOperation = run {
  val many = FluidTransferOperationLabels("Distruzione", "Distruzione in corso", "Distrutti per sempre", "Non distrutti",
    "Distruzione annullata", spoken = "Distruzione sicura")
  FluidTransferOperation(
    FluidTransferDirection.custom("galleria.distruggi"), FluidIcons.DeleteSweep,
    FluidTransferOperationLabels("Distruzione", "Distruzione in corso", "Distrutto per sempre", "Non distrutto",
      "Distruzione annullata", spoken = "Distruzione sicura", plural = many),
  )
}

/** Le righe della scena, nell'ordine in cui si leggono (anche per le prove). */
internal fun f8p36Items(): List<FluidTransferItem> = listOf(
  FluidTransferItem("cestino", "Foto 2025", FluidTransferDirection.Trash, FluidTransferState.Running, 12_000_000L, 48_000_000L,
    3_200_000L, 11_000L, subtitle = "Nel cestino per 30 giorni", filesDone = 30, filesTotal = 120, canPause = false),
  FluidTransferItem("estrai", "Vacanze.zip", FluidTransferDirection.Extract, FluidTransferState.Running, 50_400_000L,
    120_000_000L, 2_100_000L, 17_000L, filesDone = 3, filesTotal = 12),
  FluidTransferItem("ripristina", "Documenti", FluidTransferDirection.Restore, FluidTransferState.Paused, 12_700_000L, 48_000_000L,
    filesDone = 2, filesTotal = 5),
  FluidTransferItem("svuota", "Cestino", FluidTransferDirection.EmptyTrash, FluidTransferState.Queued, filesTotal = 340),
  FluidTransferItem("nas", "Foto per il NAS", FluidTransferDirection.Publish, FluidTransferState.Waiting, 0L, 860_000_000L,
    filesTotal = 214, waitingPhrase = "Non sei a casa"),
  FluidTransferItem("chiavetta", "Copia di sicurezza", FluidTransferDirection.Copy, FluidTransferState.Waiting, 4_000_000L,
    2_000_000_000L, filesDone = 12, filesTotal = 1_480, waitingPhrase = "Chiavetta scollegata"),
  FluidTransferItem("conflitto", "Contratti", FluidTransferDirection.Copy, FluidTransferState.Conflict, 3_000_000L, 9_000_000L,
    filesDone = 4, filesTotal = 9, failure = FluidTransferFailure.conflict("C'è già «Affitto.pdf»")),
  FluidTransferItem("controlla", "Album del mare", FluidTransferDirection.Publish, FluidTransferState.Review, 64_000_000L,
    64_000_000L, filesDone = 31, filesTotal = 31, failure = FluidTransferFailure.unknown().withPhrase("Il NAS non ha confermato"),
    finishedAtMillis = 4L),
  FluidTransferItem("taglia-ko", "Intervista.m4a", FluidTransferDirection.Trim, FluidTransferState.Failed,
    failure = FluidTransferFailure.damaged()),
  FluidTransferItem("proteggi", "Passaporto.pdf", FluidTransferDirection.Protect, FluidTransferState.Completed, 2_400_000L,
    2_400_000L, filesDone = 1, filesTotal = 1, finishedAtMillis = 3L),
  FluidTransferItem("taglia", "Gita.mp4", FluidTransferDirection.Trim, FluidTransferState.Completed, 38_000_000L, 38_000_000L,
    finishedAtMillis = 2L),
  FluidTransferItem("distruggi", "Vecchi estratti conto", F8p36Shred.direction, FluidTransferState.Completed, filesDone = 3,
    filesTotal = 3, finishedAtMillis = 1L),
)

/** Le scene di F8.36. */
internal val F8p36Section = NewElementSection(
  pack = "F8.36",
  title = "Operazioni nei trasferimenti",
  detail = "Elimina, Ripristina, Svuota, Proteggi, Pubblica e Taglia accanto a Copia ed Estrai, un'operazione dell'app, le " +
    "attese dell'app, un conflitto e un esito da controllare",
  scenes = listOf(
    NewElementScene(
      "trasferimenti-operazioni", "Operazioni sui file",
      "La pagina «Trasferimenti» di un gestore di file: ogni operazione con la sua icona e le sue parole, «Non sei a casa» e " +
        "«Chiavetta scollegata», «Serve una scelta» con «Scegli», «Da controllare» con «Controlla»",
    ) { F8p36OperationsScene(it) },
  ),
)

internal val F8p36TryItems = listOf(
  TryItem(
    "f8-36-operazioni", TryArea.Pages, "Le operazioni sui file",
    "Ogni riga ha l'icona e le parole della sua operazione (Eliminazione, Ripristino, Svuotamento, Pubblicazione, Taglio, " +
      "Protezione e «Distrutti per sempre» dell'app); con TalkBack la prima dice «Eliminazione nel cestino»; col testo al " +
      "200% niente esce dalla riga.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Operazioni sui file"),
  ),
  TryItem(
    "f8-36-attese", TryArea.Pages, "Attese, scelte e controlli",
    "«Foto per il NAS» dice «Non sei a casa», «Copia di sicurezza» «Chiavetta scollegata»; «Contratti» offre «Scegli» (tiene " +
      "tutti e due i file e riparte), «Album del mare» offre «Controlla» (finisce fra i completati).",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Operazioni sui file"),
  ),
)

@Composable
private fun F8p36OperationsScene(onBack: () -> Unit) {
  val items = remember { mutableStateListOf<FluidTransferItem>().apply { addAll(f8p36Items()) } }
  val controls = remember(items) { F8p36Queue(items) }
  val labels = LocalFluidTransferLabels.current
  CompositionLocalProvider(LocalFluidTransferLabels provides labels.copy(operations = listOf(F8p36Shred))) {
    FluidTransfersPage(
      items = items,
      controls = controls,
      onBack = onBack,
      title = "Operazioni sui file",
      onOpen = { item -> controls.open(item.id) },
    )
  }
}

/** La coda finta della scena: cambia lo stato come una coda vera, senza far correre niente. */
private class F8p36Queue(private val items: SnapshotStateList<FluidTransferItem>) : FluidTransferControls {
  private var clock = 10L

  private fun update(id: String, change: (FluidTransferItem) -> FluidTransferItem) {
    val index = items.indexOfFirst { it.id == id }
    if (index >= 0) items[index] = change(items[index])
  }

  override fun pause(id: String) = update(id) { it.copy(state = FluidTransferState.Paused) }
  override fun resume(id: String) = update(id) { it.copy(state = FluidTransferState.Running) }
  override fun retry(id: String) = update(id) { it.copy(state = FluidTransferState.Queued, failure = null) }
  override fun force(id: String) = update(id) { it.copy(state = FluidTransferState.Running) }
  override fun cancel(id: String) = update(id) { it.copy(state = FluidTransferState.Cancelled, finishedAtMillis = clock++) }
  override fun clearFinished() {
    items.removeAll { it.state.finished }
  }

  /** Quello che farebbe il foglio dell'app: il conflitto si risolve tenendo tutti e due, l'esito incerto si segna visto. */
  fun open(id: String) = update(id) {
    when (it.state) {
      FluidTransferState.Conflict -> it.copy(state = FluidTransferState.Running, failure = null, subtitle = "Tenuti tutti e due")
      FluidTransferState.Review -> it.copy(state = FluidTransferState.Completed, failure = null, finishedAtMillis = clock++)
      else -> it
    }
  }
}
