package dev.antigravity.fluidengine.ui.fluid.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidConditionPhrases
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidNumericText
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityOutcome
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityLabels
import dev.antigravity.fluidengine.ui.fluid.icons.CloudDownload
import dev.antigravity.fluidengine.ui.fluid.icons.CloudUpload
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.DriveFileMove
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.Unarchive
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidEmptyPreset
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate

// ================================================================================================================
// La pagina «Trasferimenti» (F8.20, `centro-trasferimenti`)
//
// F8.33: anche le operazioni sui file di un'app (Copia, Sposta, Comprimi, Estrai), con la loro icona e le loro parole.
// Gli elenchi di download di Safari e dell'App Store: una riga per trasferimento, col nome, la barra, «12,4 MB di 48 MB ·
// 2,1 MB/s · ancora 17 s», e il tasto che serve adesso (Pausa, Riprendi, Riprova, Fallo comunque). Legge il modello di
// foundation (`FluidTransferItem`): la coda e' `engine-transfer`, o una coda dell'app che implementa
// `FluidTransferControls`. Fuori dalla pagina il lavoro si vede nella pillola ([FluidTransferActivity]).
// ================================================================================================================

/**
 * F8.33 · Le parole di un'operazione sui file nella pagina «Trasferimenti» (Copia, Sposta, Comprimi, Estrai), scritte per
 * intero perché il genere cambia («Copia completata», «Spostamento completato»): [name] sta davanti ai numeri mentre
 * corre e nelle frasi ferme, [running] quando non c'è ancora una percentuale, le altre alla fine.
 */
@Immutable
data class FluidTransferOperationLabels(
  val name: String,
  val running: String,
  val completed: String,
  val failed: String,
  val cancelled: String,
)

/** Le parole dei trasferimenti, di serie in italiano ([english] per l'inglese). Si cambiano con [LocalFluidTransferLabels]. */
@Immutable
data class FluidTransferLabels(
  val title: String = "Trasferimenti",
  val inProgress: String = "In corso",
  val failedSection: String = "Non riusciti",
  val finishedSection: String = "Completati",
  val queued: String = "In coda",
  val waiting: String = "In attesa",
  val paused: String = "In pausa",
  val failed: String = "Non riuscito",
  val completed: String = "Completato",
  val cancelled: String = "Annullato",
  val pause: String = "Pausa",
  val resume: String = "Riprendi",
  val retry: String = "Riprova",
  val force: String = "Fallo comunque",
  val cancel: String = "Annulla",
  val clearFinished: String = "Togli i completati",
  val of: String = "di",
  val perSecond: (String) -> String = { "$it/s" },
  val remaining: (String) -> String = { "ancora $it" },
  /** Un tentativo automatico dopo un errore che passa: «Nuovo tentativo fra poco (2 di 3)». */
  val retrying: (attempt: Int, of: Int) -> String = { a, n -> "Nuovo tentativo fra poco ($a di $n)" },
  /** Il server non riprende: dopo una pausa il trasferimento ricomincia. */
  val restarts: String = "Ricomincia da capo dopo una pausa",
  val failureNetwork: String = "La connessione si è interrotta",
  val failureServer: (Int?) -> String = { code -> if (code != null) "Il server non risponde ($code)" else "Il server non risponde" },
  val failureNotFound: String = "Il file non c'è più",
  val failureUnauthorized: String = "Accesso negato",
  val failureStorage: String = "Spazio o file non disponibile",
  val failureIntegrity: String = "Il file arrivato non è quello atteso",
  val failureUnknown: String = "Qualcosa non è andato",
  val empty: String = "Nessun trasferimento",
  val emptyDetail: String = "Gli scaricamenti e i caricamenti lunghi compaiono qui, anche con l'app chiusa.",
  /** Il riassunto della pillola con piu' trasferimenti: «3 trasferimenti». */
  val count: (Int) -> String = { n -> if (n == 1) "Un trasferimento" else "$n trasferimenti" },
  val conditions: FluidConditionPhrases = FluidConditionPhrases(),
  /** L'azione di TalkBack che apre la riga. */
  val open: String = "Apri",
  // F8.33 · Le operazioni sui file (E-12 di Pampa Archive).
  val copy: FluidTransferOperationLabels = FluidTransferOperationLabels(
    "Copia", "Copia in corso", "Copia completata", "Copia non riuscita", "Copia annullata"),
  val move: FluidTransferOperationLabels = FluidTransferOperationLabels(
    "Spostamento", "Spostamento in corso", "Spostamento completato", "Spostamento non riuscito", "Spostamento annullato"),
  val compress: FluidTransferOperationLabels = FluidTransferOperationLabels(
    "Compressione", "Compressione in corso", "Compressione completata", "Compressione non riuscita", "Compressione annullata"),
  val extract: FluidTransferOperationLabels = FluidTransferOperationLabels(
    "Estrazione", "Estrazione in corso", "Estrazione completata", "Estrazione non riuscita", "Estrazione annullata"),
  /** F8.33 · «3 di 12 file»: [done] e [total] già scritti nella lingua, [count] il totale (per il plurale). */
  val files: (done: String, total: String, count: Int) -> String = { done, total, _ -> "$done di $total file" },
  /** F8.33 · «12 file», alla fine di un'operazione. */
  val fileCount: (formatted: String, count: Int) -> String = { formatted, _ -> "$formatted file" },
  val failurePassword: String = "Serve la password giusta",
  val failureConflict: String = "C'è già un elemento con lo stesso nome",
  val failureUnsupported: String = "Questo file non si apre qui",
  val failureDamaged: String = "Il file è danneggiato",
  val failureChanged: String = "Il file è cambiato nel frattempo",
  val failureLimit: String = "Supera i limiti di sicurezza",
) {
  /**
   * Il motivo di [failure], in parole. La frase dell'app ([FluidTransferFailure.phrase], F8.33) vince su quella di serie del
   * genere: chi ha fatto l'operazione sa dire meglio cosa è successo.
   */
  fun failure(failure: FluidTransferFailure?): String = failure?.phrase ?: when (failure?.kind) {
    null -> failed
    FluidTransferFailure.Network -> failureNetwork
    FluidTransferFailure.Server -> failureServer(failure.code)
    FluidTransferFailure.NotFound -> failureNotFound
    FluidTransferFailure.Unauthorized -> failureUnauthorized
    FluidTransferFailure.Storage -> failureStorage
    FluidTransferFailure.Integrity -> failureIntegrity
    FluidTransferFailure.Password -> failurePassword
    FluidTransferFailure.Conflict -> failureConflict
    FluidTransferFailure.Unsupported -> failureUnsupported
    FluidTransferFailure.Damaged -> failureDamaged
    FluidTransferFailure.Changed -> failureChanged
    FluidTransferFailure.Limit -> failureLimit
    else -> failureUnknown
  }

  /** F8.33 · Le parole dell'operazione di [direction], o null per lo scaricamento e il caricamento (le righe di prima). */
  fun operation(direction: FluidTransferDirection): FluidTransferOperationLabels? = when (direction) {
    FluidTransferDirection.Copy -> copy
    FluidTransferDirection.Move -> move
    FluidTransferDirection.Compress -> compress
    FluidTransferDirection.Extract -> extract
    else -> null
  }

  companion object {
    fun english(): FluidTransferLabels = FluidTransferLabels(
      title = "Transfers",
      inProgress = "In progress",
      failedSection = "Failed",
      finishedSection = "Completed",
      queued = "Queued",
      waiting = "Waiting",
      paused = "Paused",
      failed = "Failed",
      completed = "Completed",
      cancelled = "Cancelled",
      pause = "Pause",
      resume = "Resume",
      retry = "Retry",
      force = "Do it anyway",
      cancel = "Cancel",
      clearFinished = "Clear completed",
      of = "of",
      perSecond = { "$it/s" },
      remaining = { "$it left" },
      retrying = { a, n -> "Retrying soon ($a of $n)" },
      restarts = "Starts over after a pause",
      failureNetwork = "The connection dropped",
      failureServer = { code -> if (code != null) "The server isn't responding ($code)" else "The server isn't responding" },
      failureNotFound = "The file is gone",
      failureUnauthorized = "Access denied",
      failureStorage = "Storage or file unavailable",
      failureIntegrity = "The file isn't the one expected",
      failureUnknown = "Something went wrong",
      empty = "No transfers",
      emptyDetail = "Long downloads and uploads show up here, even with the app closed.",
      count = { n -> if (n == 1) "1 transfer" else "$n transfers" },
      conditions = FluidConditionPhrases.english(),
      open = "Open",
      copy = FluidTransferOperationLabels("Copy", "Copying", "Copy complete", "Copy failed", "Copy cancelled"),
      move = FluidTransferOperationLabels("Move", "Moving", "Move complete", "Move failed", "Move cancelled"),
      compress = FluidTransferOperationLabels("Compression", "Compressing", "Compression complete", "Compression failed",
        "Compression cancelled"),
      extract = FluidTransferOperationLabels("Extraction", "Extracting", "Extraction complete", "Extraction failed",
        "Extraction cancelled"),
      files = { done, total, count -> if (count == 1) "$done of $total file" else "$done of $total files" },
      fileCount = { formatted, count -> if (count == 1) "$formatted file" else "$formatted files" },
      failurePassword = "The right password is needed",
      failureConflict = "An item with the same name already exists",
      failureUnsupported = "This file can't be opened here",
      failureDamaged = "The file is damaged",
      failureChanged = "The file changed in the meantime",
      failureLimit = "It exceeds the safety limits",
    )
  }
}

/** Le parole dei trasferimenti, di serie in italiano. */
val LocalFluidTransferLabels = staticCompositionLocalOf { FluidTransferLabels() }

/** I tag per le prove. */
object FluidTransferTags {
  fun row(id: String): String = "fluid:transfer:$id"
  fun action(id: String): String = "fluid:transfer:$id:action"
  fun cancel(id: String): String = "fluid:transfer:$id:cancel"
  const val ClearFinished: String = "fluid:transfer:clear"
}

/**
 * Le frasi di una riga, pure (le prove le leggono): [amount] «12,4 MB di 48 MB», [pace] «2,1 MB/s · ancora 17 s» o il
 * perche' dell'attesa, [status] lo stato in parole («In attesa · Aspetto il Wi-Fi»).
 */
@Immutable
data class FluidTransferPhrases(
  val amount: String,
  val pace: String?,
  val status: String,
  /**
   * La riga sotto la barra quando il trasferimento **non** corre (F8.20b): una frase sola, che si tronca invece di
   * accavallarsi. «In pausa · 12,7 MB di 48 MB», «Aspetto il Wi-Fi · Rete a consumo», «Non riuscito · Il server non
   * risponde (503)», «Completato · 48 MB». Mentre corre la riga sono [amount] e [pace], coi numeri che scorrono.
   */
  val line: String = listOfNotNull(status, pace).joinToString(" · "),
)

/**
 * Le frasi della riga di [item]. Pura. Per un'operazione sui file (F8.33: Copia, Sposta, Comprimi, Estrai) le frasi dicono
 * l'operazione col genere giusto («Estrazione · 42%», «Compressione completata · 12 file · 48 MB») e i file contati vengono
 * prima dei byte («3 di 12 file · 50,4 MB di 120 MB»); le righe di scaricamento e caricamento restano quelle di prima.
 */
fun fluidTransferPhrases(item: FluidTransferItem, labels: FluidTransferLabels, maxRetries: Int = 3): FluidTransferPhrases {
  val operation = labels.operation(item.direction)
  val bytes = fluidTransferBytes(item, labels)
  val files = fluidTransferFiles(item, labels)
  val amount = when {
    files == null -> bytes
    fluidTransferSaysBytes(item) -> "$files · $bytes"
    else -> files
  }
  val state = item.state
  val pace = when {
    state == FluidTransferState.Running -> {
      listOfNotNull(fluidTransferSpeed(item, labels), fluidTransferLeft(item, labels)).joinToString(" · ").ifEmpty { null }
    }
    state == FluidTransferState.Waiting -> labels.conditions.waitingFor(item.waitingFor)
    state == FluidTransferState.Failed -> labels.failure(item.failure)
    state == FluidTransferState.Queued && item.failure != null -> labels.retrying(item.attempts, maxRetries)
    state == FluidTransferState.Paused && !item.resumable -> labels.restarts
    else -> null
  }
  val status = when (state) {
    FluidTransferState.Queued -> labels.queued
    FluidTransferState.Running -> {
      val percent = item.progress?.let { FluidFormat.percent(it.toDouble()) }
      if (operation == null) percent ?: labels.inProgress else percent?.let { "${operation.name} · $it" } ?: operation.running
    }
    FluidTransferState.Waiting -> listOfNotNull(labels.waiting, item.waitingFor.firstOrNull()?.let(labels.conditions::reason)).joinToString(" · ")
    FluidTransferState.Paused -> labels.paused
    FluidTransferState.Failed -> operation?.failed ?: labels.failed
    FluidTransferState.Completed -> operation?.completed ?: labels.completed
    FluidTransferState.Cancelled -> operation?.cancelled ?: labels.cancelled
    else -> state.name
  }
  val total = item.bytesTotal.takeIf { it > 0L }?.let(FluidFormat::bytes)
  val line = when (state) {
    FluidTransferState.Paused -> listOfNotNull(operation?.name, labels.paused, amount.takeIf { item.bytesDone > 0L || files != null }, pace)
    // Il perche' prima, lo stato dopo: «Aspetto il Wi-Fi · Rete a consumo» (il «In attesa» lo dice gia' la frase).
    FluidTransferState.Waiting -> listOfNotNull(operation?.name) + listOfNotNull(pace, item.waitingFor.firstOrNull()?.let(labels.conditions::reason))
      .ifEmpty { listOf(labels.waiting) }
    FluidTransferState.Completed -> if (operation == null) listOfNotNull(labels.completed, total ?: amount)
    else listOfNotNull(operation.completed, item.filesTotal.takeIf { it > 0 }?.let { labels.fileCount(FluidFormat.number(it.toDouble()), it) },
      total ?: bytes.takeIf { item.bytesDone > 0L })
    FluidTransferState.Queued -> listOfNotNull(operation?.name, status, pace)
    else -> listOfNotNull(status, pace)
  }.distinct().joinToString(" · ")
  return FluidTransferPhrases(amount, pace, status, line)
}

/** «50,4 MB di 120 MB», o i soli byte fatti senza un totale. */
private fun fluidTransferBytes(item: FluidTransferItem, labels: FluidTransferLabels): String =
  if (item.bytesTotal > 0L) "${FluidFormat.bytes(item.bytesDone)} ${labels.of} ${FluidFormat.bytes(item.bytesTotal)}"
  else FluidFormat.bytes(item.bytesDone.coerceAtLeast(0L))

/** F8.33 · «3 di 12 file», o null senza un conteggio dei file. */
private fun fluidTransferFiles(item: FluidTransferItem, labels: FluidTransferLabels): String? =
  item.filesTotal.takeIf { it > 0 }?.let { total ->
    labels.files(FluidFormat.number(item.filesDone.coerceIn(0, total).toDouble()), FluidFormat.number(total.toDouble()), total)
  }

/** Coi file contati, i byte si dicono solo se ci sono. */
private fun fluidTransferSaysBytes(item: FluidTransferItem): Boolean = item.bytesTotal > 0L || item.bytesDone > 0L

/** «2,1 MB/s», o null senza una velocità. */
private fun fluidTransferSpeed(item: FluidTransferItem, labels: FluidTransferLabels): String? =
  item.bytesPerSecond.takeIf { it > 0L }?.let { labels.perSecond(FluidFormat.bytes(it)) }

/** «ancora 17 s», o null senza una stima. */
private fun fluidTransferLeft(item: FluidTransferItem, labels: FluidTransferLabels): String? =
  item.remainingMillis?.let { labels.remaining(FluidFormat.duration(Duration.ofMillis(it.coerceAtLeast(1_000L)), maxUnits = 1)) }

/**
 * R6 (review W1, difetto 5) · Un pezzo della riga che corre: il nome dell'operazione, i file, i byte, la velocità o il
 * tempo che manca. [separated]: va dopo un «·». [rank]: chi cede per primo quando la riga è stretta (0 il primo);
 * [Main], il numero principale, non cede mai. [value]: il valore del numero che scorre; null per una parola ferma.
 */
@Immutable
internal class FluidTransferLinePiece(
  val key: String,
  val text: String,
  val value: Double?,
  val separated: Boolean,
  val rank: Int,
) {
  companion object {
    const val Main: Int = Int.MAX_VALUE
  }
}

/**
 * R6 · I pezzi della riga di [item] che corre, nell'ordine in cui si leggono: per un'operazione sui file il nome, i file e
 * i byte, per uno scaricamento i byte; poi la velocità e il tempo che manca. Gli stessi testi di [fluidTransferPhrases]
 * (`amount` e `pace`), divisi dove si possono lasciare: cedono interi il tempo, poi la velocità, i byte e il nome.
 */
internal fun fluidTransferRunningPieces(item: FluidTransferItem, labels: FluidTransferLabels): List<FluidTransferLinePiece> =
  buildList {
    fluidTransferRunningPrefix(item, labels)?.let { add(FluidTransferLinePiece("name", "$it · ", null, separated = false, rank = 3)) }
    val bytes = fluidTransferBytes(item, labels)
    val files = fluidTransferFiles(item, labels)
    if (files != null) {
      add(FluidTransferLinePiece("files", files, item.filesDone.toDouble(), separated = false, rank = FluidTransferLinePiece.Main))
      if (fluidTransferSaysBytes(item)) add(FluidTransferLinePiece("bytes", bytes, item.bytesDone.toDouble(), separated = true, rank = 2))
    } else {
      add(FluidTransferLinePiece("bytes", bytes, item.bytesDone.toDouble(), separated = false, rank = FluidTransferLinePiece.Main))
    }
    fluidTransferSpeed(item, labels)?.let {
      add(FluidTransferLinePiece("speed", it, item.bytesPerSecond.toDouble(), separated = true, rank = 1))
    }
    fluidTransferLeft(item, labels)?.let {
      add(FluidTransferLinePiece("left", it, (item.remainingMillis ?: 0L).toDouble(), separated = true, rank = 0))
    }
  }

/**
 * R6 · Quali pezzi stanno interi in [available] pixel, larghi [widths]: cedono prima quelli di rango ([ranks]) più basso,
 * il pezzo [FluidTransferLinePiece.Main] resta. Vero = si mostra. Pura (le prove la leggono).
 */
internal fun fluidTransferLineFit(widths: IntArray, ranks: IntArray, available: Int): BooleanArray {
  val shown = BooleanArray(widths.size) { true }
  var total = widths.sum()
  for (i in widths.indices.filter { ranks[it] != FluidTransferLinePiece.Main }.sortedBy { ranks[it] }) {
    if (total <= available) break
    shown[i] = false
    total -= widths[i]
  }
  return shown
}

/**
 * **La pagina «Trasferimenti»** (F8.20): i trasferimenti in corso (anche in coda, in attesa e in pausa), quelli non
 * riusciti e quelli completati, ognuno con la sua barra, il suo stato e il tasto che serve adesso.
 *
 * ```
 * val items by transfers.items.collectAsState()                          // engine-transfer
 * FluidTransfersPage(items, controls = transfers, onBack = { nav.popBackStack() })
 * ```
 *
 * - **I numeri** (byte, velocita', tempo che manca) cambiano da soli, quindi scorrono sfocati ([FluidNumericText]) e al
 *   piu' una volta al secondo, come in Safari; la barra segue ogni avanzamento.
 * - **Un trasferimento che aspetta** dice il perche' («Aspetto il Wi-Fi · Rete a consumo») e offre «Fallo comunque»
 *   quando si puo' forzare; uno non riuscito dice il motivo e offre «Riprova».
 * - **TalkBack**: una riga e' un nodo solo (nome, stato, avanzamento) con le azioni come azioni di accessibilita'.
 *
 * @param onOpen il tocco su un trasferimento completato (aprire il file); null: la riga non si tocca.
 */
@Composable
fun FluidTransfersPage(
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  title: String? = null,
  onOpen: ((FluidTransferItem) -> Unit)? = null,
) {
  val labels = LocalFluidTransferLabels.current
  val running = items.filter { it.state.active || it.state == FluidTransferState.Paused }
  val failed = items.filter { it.state == FluidTransferState.Failed }
  val finished = items.filter { it.state.finished }.sortedByDescending { it.finishedAtMillis ?: 0L }
  FluidScreen(title = title ?: labels.title, modifier = modifier, onBack = onBack) {
    if (items.isEmpty()) {
      item(key = "vuoto") {
        FluidEmptyState(FluidEmptyPreset.Empty, title = labels.empty, detail = labels.emptyDetail)
      }
    }
    if (running.isNotEmpty()) {
      item(key = "in-corso") {
        FluidTransferSection(labels.inProgress, running, controls, onOpen)
      }
    }
    if (failed.isNotEmpty()) {
      item(key = "non-riusciti") {
        FluidTransferSection(labels.failedSection, failed, controls, onOpen)
      }
    }
    if (finished.isNotEmpty()) {
      item(key = "completati") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidTransferSection(labels.finishedSection, finished, controls, onOpen)
          FluidButton(
            text = labels.clearFinished,
            onClick = controls::clearFinished,
            style = FluidButtonStyle.Plain,
            size = FluidButtonSize.Small,
            modifier = Modifier.testTag(FluidTransferTags.ClearFinished),
          )
        }
      }
    }
  }
}

@Composable
private fun FluidTransferSection(
  title: String,
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  onOpen: ((FluidTransferItem) -> Unit)?,
) {
  Column {
    FluidSectionHeader(title = title)
    FluidListGroup {
      items.forEachIndexed { index, item ->
        if (index > 0) FluidListDivider()
        androidx.compose.runtime.key(item.id) {
          val open = onOpen?.takeIf { item.state == FluidTransferState.Completed }
          FluidTransferRow(item, controls, onOpen = open?.let { { it(item) } })
        }
      }
    }
  }
}

/**
 * Una riga di trasferimento, per una lista dell'app: l'icona del verso, il nome, la barra, i numeri e il tasto che serve
 * adesso. La stessa di [FluidTransfersPage].
 */
@Composable
fun FluidTransferRow(
  item: FluidTransferItem,
  controls: FluidTransferControls,
  modifier: Modifier = Modifier,
  onOpen: (() -> Unit)? = null,
) {
  val labels = LocalFluidTransferLabels.current
  val scheme = MaterialTheme.colorScheme
  // I numeri al piu' una volta al secondo (Safari); lo stato subito.
  val latest by rememberUpdatedState(item)
  var shown by remember { mutableStateOf(item) }
  LaunchedEffect(Unit) {
    snapshotFlow { latest }.conflate().collect { next ->
      val steady = next.state == shown.state
      shown = next
      if (steady) delay(TextIntervalMillis)
    }
  }
  val current = shown.copy(state = item.state, failure = item.failure, waitingFor = item.waitingFor)
  val phrases = fluidTransferPhrases(current, labels)
  val action = fluidTransferAction(item, labels)
  // F8.33 · TalkBack dice anche l'operazione quando lo stato non la nomina già («Documenti, Copia, In pausa, …»).
  val operation = labels.operation(item.direction)?.name?.takeIf { it !in phrases.status }
  val spoken = listOfNotNull(item.title, operation, phrases.status, phrases.amount, phrases.pace).joinToString(", ")
  val accessibility = buildList {
    for (each in fluidTransferAccessibilityActions(item, labels)) {
      add(CustomAccessibilityAction(each.label) { each.run(controls, item.id); true })
    }
    if (onOpen != null) add(CustomAccessibilityAction(labels.open) { onOpen(); true })
  }
  Row(
    modifier = modifier
      .fillMaxWidth()
      .testTag(FluidTransferTags.row(item.id))
      .then(if (onOpen != null) Modifier.fluidPressable(onClick = onOpen, pressedScale = 1f) else Modifier)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FluidIcon(
      fluidTransferIcon(item.direction),
      null,
      size = 22.dp,
      tint = if (item.state == FluidTransferState.Failed) scheme.error else scheme.primary,
    )
    Spacer(Modifier.width(12.dp))
    Column(
      modifier = Modifier
        .weight(1f)
        .clearAndSetSemantics {
          contentDescription = spoken
          stateDescription = phrases.status
          customActions = accessibility
        },
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        item.title,
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      item.subtitle?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (!item.state.finished && item.state != FluidTransferState.Failed) {
        val fraction = item.progress
        FluidProgressBar(
          progress = { fraction ?: 0f },
          modifier = Modifier
            .padding(vertical = 2.dp)
            .alpha(if (item.state == FluidTransferState.Running) 1f else DimmedAlpha),
        )
      }
      if (item.state == FluidTransferState.Running) {
        // Mentre corre: i byte e il passo scorrono sfocati. F8.33: il nome dell'operazione sta fermo davanti ai numeri che
        // scorrono («Estrazione · 3 di 12 file · …»). R6: solo i pezzi interi che stanno nella colonna.
        val pieces = remember(current, labels) { fluidTransferRunningPieces(current, labels) }
        FluidTransferRunningLine(pieces, percent = current.progress?.let { FluidFormat.percent(it.toDouble()) },
          color = scheme.onSurfaceVariant)
      } else {
        // Fermo: una frase sola, che si tronca. Prima erano due testi affiancati che, stretti, si accavallavano
        // («In attesa · Rete a consumoAspetto il Wi-Fi», Tab S9 25/11) e la pausa non diceva «In pausa».
        Text(
          phrases.line,
          style = MaterialTheme.typography.bodySmall,
          color = if (item.state == FluidTransferState.Failed) scheme.error else scheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (action != null) {
      Spacer(Modifier.width(8.dp))
      FluidButton(
        text = action.label,
        onClick = { action.run(controls, item.id) },
        style = if (action.primary) FluidButtonStyle.Tinted else FluidButtonStyle.Plain,
        size = FluidButtonSize.Small,
        // Per TalkBack il tasto e' gia' un'azione della riga (una riga, un nodo): qui resta solo per il dito (R2: prima
        // «Pausa» era due volte, l'azione della riga e un nodo a parte).
        modifier = Modifier.widthIn(min = 44.dp).testTag(FluidTransferTags.action(item.id)).clearAndSetSemantics { },
      )
    }
  }
}

/**
 * R6 (review W1, difetto 5) · La riga sotto la barra mentre il trasferimento corre: i [pieces] **interi** che stanno nella
 * colonna, nell'ordine in cui si leggono. Quando la colonna è stretta (il telefono, il tasto «Annulla», una lingua lunga)
 * cedono interi il tempo che manca, poi la velocità, i byte e il nome dell'operazione ([fluidTransferLineFit]); il numero
 * principale (i file di un'operazione, i byte di uno scaricamento) resta, e se nemmeno lui ci sta resta la percentuale
 * [percent], col nome se c'è posto. Prima i numeri si disegnavano interi anche oltre la colonna: a 411 dp «Estrazione · 3
 * di 12 file · 50,4 MB di 120 MB» passava sotto «Annulla», e la card tagliava «… 312 MB di 1,5» senza l'unità. Ora niente
 * esce dalla colonna e nessun numero perde la sua unità. Il TalkBack della riga dice sempre tutto.
 */
@Composable
private fun FluidTransferRunningLine(pieces: List<FluidTransferLinePiece>, percent: String?, color: Color) {
  val small = MaterialTheme.typography.bodySmall
  val numeric = FluidTextStyles.numeric.merge(small)
  Layout(
    content = {
      for (piece in pieces) {
        key(piece.key) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (piece.separated) Text(" · ", style = small, color = color, maxLines = 1, softWrap = false)
            val value = piece.value
            if (value != null) FluidNumericText(text = piece.text, value = value, style = numeric, color = color)
            else Text(piece.text, style = small, color = color, maxLines = 1, softWrap = false)
          }
        }
      }
      if (percent != null) Text(percent, style = numeric, color = color, maxLines = 1, softWrap = false)
    },
    // Il ritaglio resta per l'ultimo caso: un numero principale più largo della colonna senza una percentuale.
    modifier = Modifier.fillMaxWidth().clipToBounds(),
  ) { measurables, constraints ->
    // Interi: misurati senza i limiti della colonna, poi tenuti solo se ci stanno.
    val placeables = measurables.map { it.measure(Constraints()) }
    val parts = placeables.take(pieces.size)
    val fallback = if (percent != null) placeables.last() else null
    val available = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
    val shown = fluidTransferLineFit(IntArray(parts.size) { parts[it].width }, IntArray(pieces.size) { pieces[it].rank }, available)
    var line: List<Placeable> = parts.filterIndexed { i, _ -> shown[i] }
    if (fallback != null && line.sumOf { it.width } > available) {
      val name = pieces.indexOfFirst { it.key == "name" }.takeIf { it >= 0 }?.let { parts[it] }
      line = if (name != null && name.width + fallback.width <= available) listOf(name, fallback) else listOf(fallback)
    }
    val height = placeables.maxOfOrNull { it.height } ?: 0
    layout(if (constraints.hasBoundedWidth) constraints.maxWidth else line.sumOf { it.width }, height) {
      var x = 0
      for (p in line) {
        p.placeRelative(x, (height - p.height) / 2)
        x += p.width
      }
    }
  }
}

/**
 * Le azioni di TalkBack di una riga, senza «Apri»: il tasto che serve adesso, poi «Annulla» se si può annullare
 * ([FluidTransferItem.canCancel], F8.33) e non è già il tasto.
 */
internal fun fluidTransferAccessibilityActions(item: FluidTransferItem, labels: FluidTransferLabels): List<FluidTransferAction> =
  buildList {
    val action = fluidTransferAction(item, labels)
    action?.let(::add)
    if (item.canCancel && action?.cancels != true && !item.state.finished && item.state != FluidTransferState.Failed) {
      add(fluidTransferCancel(labels))
    }
  }

/** Le parole delle azioni di TalkBack di una riga (per le prove). */
internal fun fluidTransferAccessibilityLabels(item: FluidTransferItem, labels: FluidTransferLabels): List<String> =
  fluidTransferAccessibilityActions(item, labels).map { it.label }

/** F8.33 · Il nome dell'operazione davanti ai numeri di una riga che corre; null per scaricare e caricare. */
internal fun fluidTransferRunningPrefix(item: FluidTransferItem, labels: FluidTransferLabels): String? =
  labels.operation(item.direction)?.name

/**
 * L'icona del verso di un trasferimento, quella della riga e della pillola: la nuvola per la rete, e dalla F8.33 le
 * operazioni sui file (Copia, Sposta, Comprimi, Estrai).
 */
fun fluidTransferIcon(direction: FluidTransferDirection): ImageVector = when (direction) {
  FluidTransferDirection.Upload -> FluidIcons.CloudUpload
  FluidTransferDirection.Copy -> FluidIcons.ContentCopy
  FluidTransferDirection.Move -> FluidIcons.DriveFileMove
  FluidTransferDirection.Compress -> FluidIcons.FolderZip
  FluidTransferDirection.Extract -> FluidIcons.Unarchive
  else -> FluidIcons.CloudDownload
}

/** Il tasto che serve adesso a [item]. */
@Immutable
internal class FluidTransferAction(
  val label: String,
  val primary: Boolean,
  val cancels: Boolean = false,
  val run: (FluidTransferControls, String) -> Unit,
)

private fun fluidTransferCancel(labels: FluidTransferLabels) =
  FluidTransferAction(labels.cancel, primary = false, cancels = true) { c, id -> c.cancel(id) }

/**
 * Il tasto che serve adesso a [item]: «Pausa» se la pausa ha senso ([FluidTransferItem.canPause], F8.33), se no «Annulla»
 * se si può annullare, se no niente; «Riprendi», «Fallo comunque», «Riprova» come prima.
 */
internal fun fluidTransferAction(item: FluidTransferItem, labels: FluidTransferLabels): FluidTransferAction? {
  val pause = if (item.canPause) FluidTransferAction(labels.pause, false) { c, id -> c.pause(id) } else null
  val cancel = if (item.canCancel) fluidTransferCancel(labels) else null
  return when (item.state) {
    FluidTransferState.Running, FluidTransferState.Queued -> pause ?: cancel
    FluidTransferState.Paused -> FluidTransferAction(labels.resume, true) { c, id -> c.resume(id) }
    FluidTransferState.Waiting -> if (item.canForce) FluidTransferAction(labels.force, true) { c, id -> c.force(id) } else pause ?: cancel
    FluidTransferState.Failed -> FluidTransferAction(labels.retry, true) { c, id -> c.retry(id) }
    else -> null
  }
}

/**
 * **La pillola dei trasferimenti**: pubblica in [activities] l'attivita' dei trasferimenti in giro ([overview]) e la
 * tiene aggiornata; quando non ce ne sono piu' la chiude con l'esito (la spunta, o il motivo dell'errore). Si mette alla
 * radice, accanto all'host della pillola: dentro l'app si vede nella barra, fuori la porta `engine-notify` (F8.19).
 *
 * L'avanzamento la pillola lo legge da uno stato (niente ripubblicazioni a ogni byte); l'attivita' si ripubblica solo
 * quando cambia cosa dice (il titolo, la pausa, l'attesa).
 *
 * @param onOpen «Apri» nella card: di solito la pagina «Trasferimenti».
 */
@Composable
fun FluidTransferActivity(
  activities: FluidActivityHostState,
  overview: FluidTransferOverview,
  controls: FluidTransferControls,
  onOpen: (() -> Unit)? = null,
  id: String = FluidTransferActivityId,
) {
  val labels = LocalFluidTransferLabels.current
  val activityLabels = LocalFluidActivityLabels.current
  val progress = remember { mutableFloatStateOf(0f) }
  val lead = overview.running ?: overview.active.firstOrNull() ?: overview.paused.firstOrNull()
  val fraction = overview.progress ?: lead?.progress ?: 0f
  // L'avanzamento lo legge la pillola mentre disegna: si scrive dopo la composizione, non durante.
  SideEffect { progress.floatValue = fraction }
  val face = lead?.let { item ->
    FluidTransferFace(
      leadId = item.id,
      title = if (overview.active.size + overview.paused.size > 1) labels.count(overview.active.size + overview.paused.size) else item.title,
      upload = item.direction == FluidTransferDirection.Upload,
      icon = fluidTransferIcon(item.direction),
      canPause = item.canPause,
      canCancel = item.canCancel,
      paused = overview.active.isEmpty(),
      detail = when (item.state) {
        FluidTransferState.Waiting -> labels.conditions.waitingFor(item.waitingFor)
        FluidTransferState.Paused -> labels.paused
        else -> item.title.takeIf { overview.active.size > 1 }
      },
    )
  }
  val last = remember { mutableStateOf<FluidTransferItem?>(null) }
  // L'ultimo trasferimento visto, per l'esito quando la pillola si chiude.
  val seen = lead ?: overview.items.maxByOrNull { it.finishedAtMillis ?: 0L }
  val currentControls by rememberUpdatedState(controls)
  val currentOpen by rememberUpdatedState(onOpen)
  LaunchedEffect(face) {
    // L'esito si decide sull'ultimo visto: quello di questa composizione, anche se l'effetto parte prima del SideEffect.
    if (face == null && seen != null) last.value = seen
    if (face != null) {
      activities.publish(
        FluidActivity.transfer(
          id = id,
          progress = { progress.floatValue },
          title = face.title,
          upload = face.upload,
          icon = face.icon,
          detail = face.detail,
          paused = face.paused,
          onPause = if (face.canPause) ({ currentControls.pause(face.leadId) }) else null,
          onResume = { currentControls.resume(face.leadId) },
          onCancel = if (face.canCancel) ({ currentControls.cancel(face.leadId) }) else null,
          onOpen = currentOpen?.let { open -> { open() } },
          labels = activityLabels,
        ),
      )
    } else {
      val ended = last.value
      when {
        ended == null -> activities.remove(id)
        ended.state == FluidTransferState.Failed -> activities.finish(id, FluidActivityOutcome.failed(labels.failure(ended.failure)))
        ended.state == FluidTransferState.Cancelled -> activities.remove(id)
        else -> activities.finish(id, FluidActivityOutcome.succeeded())
      }
    }
  }
  SideEffect { if (seen != null) last.value = seen }
  DisposableEffect(activities, id) { onDispose { activities.remove(id) } }
}

/** Cosa dice la pillola: si ripubblica solo quando cambia. */
@Immutable
private data class FluidTransferFace(
  val leadId: String,
  val title: String,
  val upload: Boolean,
  val icon: ImageVector,
  val canPause: Boolean,
  val canCancel: Boolean,
  val paused: Boolean,
  val detail: String?,
)

/** L'id di serie dell'attivita' dei trasferimenti nella pillola. */
const val FluidTransferActivityId: String = "transfers"

/** I numeri della riga cambiano al piu' una volta al secondo, come nell'elenco dei download di Safari (a occhio). */
private const val TextIntervalMillis = 1_000L

/** La barra di un trasferimento fermo (in coda, in attesa, in pausa) si attenua. */
private const val DimmedAlpha = 0.45f
