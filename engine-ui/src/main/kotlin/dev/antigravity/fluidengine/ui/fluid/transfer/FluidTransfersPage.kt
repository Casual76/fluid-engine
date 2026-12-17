package dev.antigravity.fluidengine.ui.fluid.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidConditionPhrases
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferLiveUpdateId
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidButtonWithLabelAlignment
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidNumericText
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidDimmed
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityOutcome
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityPlacement
import dev.antigravity.fluidengine.ui.fluid.activity.activity
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityLabels
import dev.antigravity.fluidengine.ui.fluid.icons.CloudDownload
import dev.antigravity.fluidengine.ui.fluid.icons.CloudUpload
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCut
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteForever
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.DriveFileMove
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.Publish
import dev.antigravity.fluidengine.ui.fluid.icons.RestoreFromTrash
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
 * F8.33 · Le parole di un'operazione sui file nella pagina «Trasferimenti». Dalla F8.36 la classe sta in `engine-foundation`
 * ([dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels], con [spoken][FluidTransferOperationLabels.spoken]
 * per TalkBack e [plural][FluidTransferOperationLabels.plural]), perché le usa anche la notifica di `engine-transfer`; questo
 * nome resta, ed è la stessa classe.
 */
typealias FluidTransferOperationLabels = dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels

/**
 * F8.36 · **Un'operazione dell'app** per la pagina «Trasferimenti», la riga e la pillola (E-14 di Pampa Archive): il
 * verso ([FluidTransferDirection.custom], un nome stabile che l'app salva col suo lavoro e rilegge con
 * [FluidTransferDirection.named] anche dopo che il processo è stato ucciso), l'[icon] e le parole ([labels]: il nome, le
 * frasi della riga, il singolare e il plurale, il nome per TalkBack). Si dichiara nelle parole della pagina:
 *
 * ```
 * val shred = FluidTransferOperation(
 *   FluidTransferDirection.custom("archivio.distruggi"), FluidIcons.DeleteForever,
 *   FluidTransferOperationLabels("Distruzione", "Distruzione in corso", "Distruzione completata",
 *     "Distruzione non riuscita", "Distruzione annullata", spoken = "Distruzione sicura"),
 * )
 * val parole = LocalFluidTransferLabels.current   // F8.53: di serie quelle della lingua del telefono
 * CompositionLocalProvider(LocalFluidTransferLabels provides parole.copy(operations = listOf(shred))) { … }
 * ```
 *
 * Un'operazione dichiarata col verso di una di serie (per esempio [FluidTransferDirection.Trash]) ne prende il posto:
 * così un'app dice «Spostamento nel cestino» invece di «Eliminazione», con le sue parole e la sua icona.
 */
@Immutable
data class FluidTransferOperation(
  val direction: FluidTransferDirection,
  val icon: ImageVector,
  val labels: FluidTransferOperationLabels,
)

/** Le parole di serie di un'operazione dell'engine, per i valori di [FluidTransferLabels]. */
internal fun italianOperation(direction: FluidTransferDirection): FluidTransferOperationLabels =
  FluidTransferOperationLabels.italian(direction) ?: error("Nessuna parola di serie per $direction")

internal fun englishOperation(direction: FluidTransferDirection): FluidTransferOperationLabels =
  FluidTransferOperationLabels.english(direction) ?: error("No default words for $direction")

/**
 * Le parole dei trasferimenti. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese;
 * `FluidTransferLabels()` resta l'italiano, [english] l'inglese. Si cambiano con [LocalFluidTransferLabels].
 */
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
  // F8.33 · Le operazioni sui file (E-12 di Pampa Archive). Dalla F8.36 le parole di serie vengono da foundation
  // (`FluidTransferOperationLabels.italian`), le stesse della notifica: «Copia», «Spostamento», «Compressione», «Estrazione».
  val copy: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Copy),
  val move: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Move),
  val compress: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Compress),
  val extract: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Extract),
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
  // F8.36 · Le altre operazioni di un gestore di file (E-14 di Pampa Archive).
  val trash: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Trash),
  val restore: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Restore),
  val emptyTrash: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.EmptyTrash),
  val protect: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Protect),
  val publish: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Publish),
  val trim: FluidTransferOperationLabels = italianOperation(FluidTransferDirection.Trim),
  /**
   * F8.36 · Le operazioni dell'app ([FluidTransferOperation]): il verso, l'icona e le parole. Vincono su quelle di serie
   * con lo stesso verso.
   */
  val operations: List<FluidTransferOperation> = emptyList(),
  /** F8.36 · Lo stato [FluidTransferState.Conflict]: l'operazione aspetta una scelta. */
  val conflict: String = "Serve una scelta",
  /** F8.36 · Lo stato [FluidTransferState.Review]: l'esito va controllato. */
  val review: String = "Da controllare",
  /** F8.36 · Il titolo della sezione di quelli da controllare. */
  val reviewSection: String = "Da controllare",
  /** F8.36 · Il tasto di un conflitto: apre il foglio dell'app dove si sceglie. */
  val choose: String = "Scegli",
  /** F8.36 · Il tasto di un esito da controllare: apre il foglio dell'app. */
  val check: String = "Controlla",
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

  /**
   * F8.33 · Le parole dell'operazione di [direction], o null per lo scaricamento e il caricamento (le righe di prima). Dalla
   * F8.36 prima quelle dichiarate dall'app ([operations]), poi le dieci di serie; un'operazione dell'app non dichiarata
   * non ha parole sue e si mostra con quelle generiche («In corso», «Completato»).
   */
  fun operation(direction: FluidTransferDirection): FluidTransferOperationLabels? =
    operations.firstOrNull { it.direction == direction }?.labels ?: when (direction) {
      FluidTransferDirection.Copy -> copy
      FluidTransferDirection.Move -> move
      FluidTransferDirection.Compress -> compress
      FluidTransferDirection.Extract -> extract
      FluidTransferDirection.Trash -> trash
      FluidTransferDirection.Restore -> restore
      FluidTransferDirection.EmptyTrash -> emptyTrash
      FluidTransferDirection.Protect -> protect
      FluidTransferDirection.Publish -> publish
      FluidTransferDirection.Trim -> trim
      else -> null
    }

  /** F8.36 · Le parole dell'operazione di [item], al singolare o al plurale secondo i suoi file. */
  internal fun operation(item: FluidTransferItem): FluidTransferOperationLabels? =
    operation(item.direction)?.forCount(fluidTransferCount(item))

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidTransferLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidTransferLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidTransferLabels = ByLanguage.of(language)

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
      copy = englishOperation(FluidTransferDirection.Copy),
      move = englishOperation(FluidTransferDirection.Move),
      compress = englishOperation(FluidTransferDirection.Compress),
      extract = englishOperation(FluidTransferDirection.Extract),
      files = { done, total, count -> if (count == 1) "$done of $total file" else "$done of $total files" },
      fileCount = { formatted, count -> if (count == 1) "$formatted file" else "$formatted files" },
      failurePassword = "The right password is needed",
      failureConflict = "An item with the same name already exists",
      failureUnsupported = "This file can't be opened here",
      failureDamaged = "The file is damaged",
      failureChanged = "The file changed in the meantime",
      failureLimit = "It exceeds the safety limits",
      trash = englishOperation(FluidTransferDirection.Trash),
      restore = englishOperation(FluidTransferDirection.Restore),
      emptyTrash = englishOperation(FluidTransferDirection.EmptyTrash),
      protect = englishOperation(FluidTransferDirection.Protect),
      publish = englishOperation(FluidTransferDirection.Publish),
      trim = englishOperation(FluidTransferDirection.Trim),
      // Le operazioni dell'app non sono parole di serie: nessuna, come nell'italiano.
      operations = emptyList(),
      conflict = "Needs a choice",
      review = "Needs checking",
      reviewSection = "Needs checking",
      choose = "Choose",
      check = "Check",
    )
  }
}

/**
 * F8.36 · Quanti elementi conta l'operazione di [item], per il singolare e il plurale delle sue parole: i file, se li conta;
 * se no uno (la riga porta il nome di quell'uno).
 */
internal fun fluidTransferCount(item: FluidTransferItem): Int = if (item.filesTotal > 0) item.filesTotal else 1

/** Le parole dei trasferimenti: di serie (F8.53) quelle della lingua del telefono ([LocalFluidLanguage]). */
val LocalFluidTransferLabels: ProvidableCompositionLocal<FluidTransferLabels> = compositionLocalWithComputedDefaultOf {
  FluidTransferLabels.of(LocalFluidLanguage.currentValue)
}

/** I tag per le prove. */
object FluidTransferTags {
  fun row(id: String): String = "fluid:transfer:$id"
  fun action(id: String): String = "fluid:transfer:$id:action"
  fun cancel(id: String): String = "fluid:transfer:$id:cancel"

  /** R37 · E-113 · La barra di una riga: la sua `ProgressBarRangeInfo` dice se e' indeterminata o a che punto e'. */
  fun bar(id: String): String = "fluid:transfer:$id:bar"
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
 *
 * F8.36: le parole dell'operazione al singolare o al plurale secondo i file ([FluidTransferOperationLabels.forCount]), la
 * frase d'attesa dell'app al posto di quella di serie («Pubblicazione · Non sei a casa»), e i due stati che aspettano la
 * persona («Copia · Serve una scelta · C'è già «Affitto.pdf»», «Pubblicazione · Da controllare»).
 */
fun fluidTransferPhrases(item: FluidTransferItem, labels: FluidTransferLabels, maxRetries: Int = 3): FluidTransferPhrases {
  val operation = labels.operation(item)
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
    // F8.36 · La frase d'attesa dell'app («Non sei a casa») al posto di quella di serie del primo motivo.
    state == FluidTransferState.Waiting -> item.waitingPhrase ?: labels.conditions.waitingFor(item.waitingFor)
    state == FluidTransferState.Failed -> labels.failure(item.failure)
    // F8.36 · Un conflitto o un esito da controllare dicono il perché, se l'app lo dà («C'è già «Foto.jpg»»).
    state.attention -> item.failure?.let(labels::failure)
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
    FluidTransferState.Conflict -> labels.conflict
    FluidTransferState.Review -> labels.review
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
    // F8.36 · «Copia · Serve una scelta · C'è già un elemento con lo stesso nome», «Pubblicazione · Da controllare».
    FluidTransferState.Conflict, FluidTransferState.Review -> listOfNotNull(operation?.name, status, pace)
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
 * - **TalkBack** legge insieme nome, stato e avanzamento. «Pausa» e «Riprendi» sono azioni della riga.
 *   «Controlla» ha un bersaglio proprio, come i due pulsanti di un fallimento con `openFailed = true`.
 * - **Le operazioni** (F8.33, F8.36): Copia, Sposta, Comprimi, Estrai, Elimina nel cestino, Ripristina, Svuota, Proteggi,
 *   Pubblica, Taglia e quelle dell'app ([FluidTransferOperation]) hanno la loro icona e le loro parole.
 * - **Chi aspetta la persona** (F8.36): un conflitto ([FluidTransferState.Conflict]) sta fra quelli in corso e offre
 *   «Scegli», un esito incerto ([FluidTransferState.Review]) ha la sua sezione «Da controllare» e offre «Controlla»; tutti e
 *   due aprono [onOpen], il foglio dell'app.
 * - **La barra e la fase** (R37 · E-113): un lavoro che corre senza una frazione nota (peso ignoto, una conversione di
 *   durata incerta) ha la barra indeterminata ([dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar]), non una
 *   barra vuota; con la frazione nota la barra e' quella di sempre. [FluidTransferItem.phase] («Passo 2 di 3») sta in un
 *   testo suo accanto al sottotitolo, e TalkBack lo legge.
 *
 * @param onOpen il tocco su un trasferimento completato (aprire il file) e, dalla F8.36, su uno che aspetta la persona
 *   (aprire il foglio dove si sceglie o si controlla); null: la riga non si tocca.
 */
@Composable
fun FluidTransfersPage(
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  title: String? = null,
  onOpen: ((FluidTransferItem) -> Unit)? = null,
) = FluidTransfersPage(
  items, controls, openFailed = false, modifier = modifier, onBack = onBack, title = title, onOpen = onOpen,
)

/**
 * La pagina «Trasferimenti» con la possibilità di aprire anche le righe «Non riuscito».
 *
 * @param openFailed se vero, il tocco su una riga non riuscita chiama [onOpen] e TalkBack offre «Apri».
 *   Il tasto «Riprova» continua a chiamare [FluidTransferControls.retry].
 * @param onOpen apre il dettaglio del lavoro selezionato, per esempio il foglio dove scegliere come proseguire.
 *   Se è null, le righe non offrono «Apri».
 */
@Composable
fun FluidTransfersPage(
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  openFailed: Boolean,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  title: String? = null,
  onOpen: ((FluidTransferItem) -> Unit)? = null,
) = FluidTransfersPage(
  items, controls, failureAction = { null }, openFailed = openFailed,
  modifier = modifier, onBack = onBack, title = title, onOpen = onOpen,
)

/** Un'azione della riga «Non riuscito», con l'etichetta localizzata e il comando forniti dall'app. */
@Immutable
data class FluidTransferFailureAction(val label: String, val onClick: () -> Unit)

/**
 * R39 · E-143 · Il nome comune dell'azione che l'app dà a una riga: [FluidTransferFailureAction] per una riga «Non riuscito»
 * (`failureAction`) e per una riga «In attesa» (`waitingAction`). È la stessa classe: un nome in più, nessuna firma cambiata.
 */
typealias FluidTransferAppAction = FluidTransferFailureAction

/**
 * F8.121 · La pagina «Trasferimenti» con un'azione dell'app accanto a «Riprova».
 *
 * @param failureAction chiamata per le righe [FluidTransferState.Failed]. Restituisce il tasto dell'app, o null per la riga
 *   di sempre. L'etichetta è anche il nome dell'azione in TalkBack. Quando manca spazio, i tasti vanno a capo.
 * @param openFailed se vero, il tocco su una riga non riuscita chiama [onOpen] e TalkBack offre «Apri».
 *   R39 · E-169 · Con i due tasti, ciascuno è anche un pulsante autonomo di almeno 48 dp. Il menu della riga resta.
 * @param onOpen apre il dettaglio del lavoro selezionato. Il tasto dell'app e «Riprova» hanno comandi propri.
 */
@Composable
fun FluidTransfersPage(
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  failureAction: (FluidTransferItem) -> FluidTransferFailureAction?,
  openFailed: Boolean = false,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  title: String? = null,
  onOpen: ((FluidTransferItem) -> Unit)? = null,
) = FluidTransfersPage(
  items, controls, waitingAction = { null }, failureAction = failureAction, openFailed = openFailed,
  modifier = modifier, onBack = onBack, title = title, onOpen = onOpen,
)

/**
 * R39 · E-143 (Pampa Archive, E-C11) · La pagina «Trasferimenti» con un'azione dell'app anche sulle righe «In attesa».
 *
 * Una conversione ferma in attesa dei motori deve dire «Scarica…» e aprire una domanda dell'app (motore, peso, dati
 * mobili), non «Fallo comunque», che forza. Con [waitingAction] l'app dà alla riga la sua azione.
 *
 * @param waitingAction chiamata per le righe [FluidTransferState.Waiting], con la stessa forma di [failureAction]: il tasto
 *   dell'app ([FluidTransferAppAction], l'etichetta già tradotta e il comando), o null per la riga di sempre. Con un'azione
 *   dell'app la riga «In attesa» **non offre «Fallo comunque»**: al suo posto c'è il tasto dell'app (la sua etichetta, lo
 *   stesso nome in TalkBack, a capo se manca spazio) e il suo `onClick`; `controls.force` non si chiama mai. Una riga che non
 *   si può forzare ([FluidTransferItem.canForce] falso, il suo tasto è «Pausa» o «Annulla») non perde il tasto e riceve
 *   quello dell'app accanto. **Qui non ha un valore di serie**: è ciò che distingue questa pagina da quella di prima, che
 *   resta com'è. Un `{ null }` di serie in coda alle firme di prima avrebbe preso il posto della lambda finale di chi
 *   scrive `FluidTransfersPage(items, controls) { item -> apri(item) }` (era [onOpen]).
 * @param failureAction chiamata per le righe [FluidTransferState.Failed], come nella pagina di prima. Di serie `{ null }`.
 * @param openFailed come nella pagina di prima: il tocco su una riga non riuscita chiama [onOpen].
 * @param onOpen come nella pagina di prima.
 */
@Composable
fun FluidTransfersPage(
  items: List<FluidTransferItem>,
  controls: FluidTransferControls,
  waitingAction: (FluidTransferItem) -> FluidTransferAppAction?,
  failureAction: (FluidTransferItem) -> FluidTransferFailureAction? = { null },
  openFailed: Boolean = false,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  title: String? = null,
  onOpen: ((FluidTransferItem) -> Unit)? = null,
) {
  val labels = LocalFluidTransferLabels.current
  val running = items.filter {
    it.state.active || it.state == FluidTransferState.Paused || it.state == FluidTransferState.Conflict
  }
  val review = items.filter { it.state == FluidTransferState.Review }
  val failed = items.filter { it.state == FluidTransferState.Failed }
  val finished = items.filter { it.state.finished }.sortedByDescending { it.finishedAtMillis ?: 0L }
  FluidScreen(
    title = title ?: labels.title,
    modifier = modifier,
    onBack = onBack,
    toolbar = { activity(placement = FluidActivityPlacement.Trailing) },
  ) {
    if (items.isEmpty()) {
      item(key = "vuoto") {
        FluidEmptyState(FluidEmptyPreset.Empty, title = labels.empty, detail = labels.emptyDetail)
      }
    }
    if (running.isNotEmpty()) {
      item(key = "in-corso") {
        FluidTransferSection(labels.inProgress, running, controls, onOpen, waitingAction = waitingAction)
      }
    }
    if (review.isNotEmpty()) {
      item(key = "da-controllare") {
        FluidTransferSection(labels.reviewSection, review, controls, onOpen)
      }
    }
    if (failed.isNotEmpty()) {
      item(key = "non-riusciti") {
        FluidTransferSection(labels.failedSection, failed, controls, onOpen, failureAction, openFailed = openFailed)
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
  failureAction: ((FluidTransferItem) -> FluidTransferFailureAction?)? = null,
  waitingAction: ((FluidTransferItem) -> FluidTransferAppAction?)? = null,
  openFailed: Boolean = false,
) {
  Column {
    FluidSectionHeader(title = title)
    FluidListGroup {
      items.forEachIndexed { index, item ->
        if (index > 0) FluidListDivider()
        androidx.compose.runtime.key(item.id) {
          val open = onOpen?.takeIf {
            item.state == FluidTransferState.Completed || item.state.attention || (openFailed && item.state == FluidTransferState.Failed)
          }
          // R39 · E-143: la domanda all'app, per ogni riga, solo per lo stato che quel resolver riguarda.
          val appAction = failureAction?.invoke(item)
            ?: if (item.state == FluidTransferState.Waiting) waitingAction?.invoke(item) else null
          FluidTransferRowContent(item, controls, Modifier, open?.let { { it(item) } }, appAction, openFailed)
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
) = FluidTransferRowContent(item, controls, modifier, onOpen, appAction = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FluidTransferRowContent(
  item: FluidTransferItem,
  controls: FluidTransferControls,
  modifier: Modifier,
  onOpen: (() -> Unit)?,
  appAction: FluidTransferAppAction?,
  openFailed: Boolean = false,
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
  val current = shown.copy(state = item.state, failure = item.failure, waitingFor = item.waitingFor,
    waitingPhrase = item.waitingPhrase, phase = item.phase)
  val phrases = fluidTransferPhrases(current, labels)
  val action = fluidTransferAction(item, labels, canOpen = onOpen != null)
  val spoken = fluidTransferSpoken(current, phrases, labels)
  val textMaxLines = if (appAction == null) 1 else Int.MAX_VALUE
  // R39 · E-143 · Una riga «In attesa» che «Fallo comunque» farebbe partire: l'azione dell'app prende il suo posto.
  val replaces = appAction != null && item.state == FluidTransferState.Waiting && item.canForce
  val accessibility = buildList {
    for (each in fluidTransferAccessibilityActions(item, labels, canOpen = onOpen != null)) {
      if (item.state == FluidTransferState.Review && each.opens) continue
      if (replaces && each.forces && appAction != null) {
        add(CustomAccessibilityAction(appAction.label) { appAction.onClick(); true })
        continue
      }
      add(CustomAccessibilityAction(each.label) { if (each.opens) onOpen?.invoke() else each.run(controls, item.id); true })
    }
    if (appAction != null && !replaces) {
      add(CustomAccessibilityAction(appAction.label) {
        appAction.onClick()
        true
      })
    }
    // «Apri» quando nessuna azione apre già (F8.36: «Scegli» e «Controlla» aprono il foglio dell'app).
    if (onOpen != null && action?.opens != true) add(CustomAccessibilityAction(labels.open) { onOpen(); true })
  }
  Row(
    modifier = modifier
      .fillMaxWidth()
      .testTag(FluidTransferTags.row(item.id))
      .then(if (onOpen != null) Modifier.fluidPressable(onClick = onOpen, pressedScale = 1f) else Modifier)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = if (appAction == null) Alignment.CenterVertically else Alignment.Top,
  ) {
    FluidIcon(
      fluidTransferIcon(item.direction, labels),
      null,
      size = 22.dp,
      tint = if (item.state == FluidTransferState.Failed) scheme.error else scheme.primary,
    )
    Spacer(Modifier.width(12.dp))
    // E-169 · Il riassunto sostituisce solo i testi. I tasti sono suoi fratelli, con i clic propri di FluidButton.
    val summary = Modifier.clearAndSetSemantics {
      contentDescription = spoken
      stateDescription = phrases.status
      customActions = accessibility
    }
    val spacing = Arrangement.spacedBy(4.dp)
    val details: @Composable ColumnScope.() -> Unit = {
      Text(
        item.title,
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
        maxLines = textMaxLines,
        overflow = TextOverflow.Ellipsis,
      )
      // R37 · E-113: il passo («Passo 2 di 3») e' un testo suo, accanto al sottotitolo e mai dentro. Senza passo la riga e'
      // quella di sempre: il sottotitolo e' un figlio della colonna, senza riga in mezzo.
      val phase = item.phase?.takeIf { it.isNotBlank() }
      if (phase == null) {
        item.subtitle?.let {
          Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = textMaxLines,
            overflow = TextOverflow.Ellipsis,
          )
        }
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          item.subtitle?.let {
            Text(
              it,
              modifier = Modifier.weight(1f, fill = false),
              style = MaterialTheme.typography.bodySmall,
              color = scheme.onSurfaceVariant,
              maxLines = textMaxLines,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            phase,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      // F8.36: un esito da controllare è finito, senza barra; un conflitto è fermo a metà, con la barra attenuata.
      if (!item.state.finished && item.state != FluidTransferState.Failed && item.state != FluidTransferState.Review) {
        val fraction = item.progress
        val barModifier = Modifier
          .padding(vertical = 2.dp)
          .fluidDimmed(item.state == FluidTransferState.Running, DimmedAlpha)
          .testTag(FluidTransferTags.bar(item.id))
        if (fraction == null && item.state == FluidTransferState.Running) {
          // R37 · E-113: corre ma non si sa a che punto e': una barra indeterminata, non una vuota che sembra ferma. Alta
          // come quella determinata (4 dp), cosi' la riga non salta quando la frazione diventa nota. Un lavoro fermo
          // (in coda, in pausa, in attesa) senza frazione non anima niente: la sua pista resta quella di prima.
          FluidIndeterminateBar(
            modifier = barModifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
            height = 4.dp,
          )
        } else {
          FluidProgressBar(
            progress = { fraction ?: 0f },
            modifier = barModifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction ?: 0f, 0f..1f) },
          )
        }
      }
      if (item.state == FluidTransferState.Running) {
        // Mentre corre: i byte e il passo scorrono sfocati. F8.33: il nome dell'operazione sta fermo davanti ai numeri che
        // scorrono («Estrazione · 3 di 12 file · …»). R6: solo i pezzi interi che stanno nella colonna.
        val pieces = remember(current, labels) { fluidTransferRunningPieces(current, labels) }
        FluidTransferRunningLine(pieces, percent = current.progress?.let { FluidFormat.percent(it.toDouble()) },
          color = scheme.onSurfaceVariant)
      } else {
        // Fermo: stato e motivo in un solo testo. Con due tasti, il motivo può andare a capo nella colonna.
        Text(
          phrases.line,
          style = MaterialTheme.typography.bodySmall,
          color = if (item.state == FluidTransferState.Failed) scheme.error else scheme.onSurfaceVariant,
          maxLines = textMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (appAction == null) {
      Column(Modifier.weight(1f).then(summary), verticalArrangement = spacing, content = details)
    } else {
      Column(Modifier.weight(1f), verticalArrangement = spacing) {
        Column(Modifier.fillMaxWidth().then(summary), verticalArrangement = spacing, content = details)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          // Il tasto centra il riquadro di testo. Le lettere partono dal bordo del riquadro anche quando FlowRow
          // offre più spazio della larghezza del tasto.
          if (action != null && !replaces) {
            FluidTransferRowButton(
              action.label, action.primary, Modifier.testTag(FluidTransferTags.action(item.id)),
              textAlign = TextAlign.Start, accessible = openFailed,
            ) {
              action.run(controls, item.id)
            }
          }
          // Al posto di «Fallo comunque» (E-143) il tasto è il principale della riga, col suo identificativo; accanto a
          // «Riprova» (F8.121) o a un tasto che resta («Pausa», «Annulla») è un secondo tasto.
          FluidTransferRowButton(
            appAction.label, primary = replaces,
            modifier = if (replaces) Modifier.testTag(FluidTransferTags.action(item.id)) else Modifier,
            textAlign = TextAlign.Start, accessible = openFailed, onClick = appAction.onClick,
          )
        }
      }
    }
    if (appAction == null && action != null) {
      Spacer(Modifier.width(8.dp))
      FluidTransferRowButton(
        action.label, action.primary, Modifier.testTag(FluidTransferTags.action(item.id)),
        accessible = item.state == FluidTransferState.Review,
      ) {
        if (action.opens) onOpen?.invoke() else action.run(controls, item.id)
      }
    }
  }
}

@Composable
private fun FluidTransferRowButton(
  label: String,
  primary: Boolean,
  modifier: Modifier = Modifier,
  textAlign: TextAlign = TextAlign.Center,
  accessible: Boolean = false,
  onClick: () -> Unit,
) {
  FluidButtonWithLabelAlignment(
    text = label,
    onClick = onClick,
    textAlign = textAlign,
    style = if (primary) FluidButtonStyle.Tinted else FluidButtonStyle.Plain,
    size = FluidButtonSize.Small,
    // «Controlla» e i due tasti del fallimento apribile hanno bersagli propri. Gli altri sono azioni della riga.
    modifier = if (accessible) modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
    else Modifier.widthIn(min = 44.dp).then(modifier).clearAndSetSemantics { },
  )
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
 * F8.36 · Ciò che TalkBack dice di una riga: il nome, l'operazione quando lo stato non la nomina già («Documenti, Copia, In
 * pausa, …», F8.33) o quando ha un nome suo per l'orecchio («Foto, Eliminazione nel cestino, Eliminazione · 42%, …»), lo
 * stato, la fase dell'app ([FluidTransferItem.phase], R37 · E-113), i numeri e il passo (anche la frase d'attesa
 * dell'app). Pura.
 */
internal fun fluidTransferSpoken(item: FluidTransferItem, phrases: FluidTransferPhrases, labels: FluidTransferLabels): String {
  val operation = labels.operation(item)
  val named = operation?.let { if (it.spoken != it.name || it.name !in phrases.status) it.spoken else null }
  // R37 · E-113: il passo («Passo 2 di 3») si legge dopo lo stato.
  val phase = item.phase?.takeIf { it.isNotBlank() }
  return listOfNotNull(item.title, named, phrases.status, phase, phrases.amount, phrases.pace).joinToString(", ")
}

/**
 * Le azioni di TalkBack di una riga, senza «Apri»: il tasto che serve adesso, poi «Annulla» se si può annullare
 * ([FluidTransferItem.canCancel], F8.33) e non è già il tasto. [canOpen]: la riga apre il foglio dell'app (F8.36).
 */
internal fun fluidTransferAccessibilityActions(
  item: FluidTransferItem,
  labels: FluidTransferLabels,
  canOpen: Boolean = false,
): List<FluidTransferAction> =
  buildList {
    val action = fluidTransferAction(item, labels, canOpen)
    action?.let(::add)
    if (item.canCancel && action?.cancels != true && !item.state.finished && item.state != FluidTransferState.Failed &&
      item.state != FluidTransferState.Review
    ) {
      add(fluidTransferCancel(labels))
    }
  }

/** Le parole delle azioni di TalkBack di una riga (per le prove). */
internal fun fluidTransferAccessibilityLabels(
  item: FluidTransferItem,
  labels: FluidTransferLabels,
  canOpen: Boolean = false,
): List<String> = fluidTransferAccessibilityActions(item, labels, canOpen).map { it.label }

/** F8.33 · Il nome dell'operazione davanti ai numeri di una riga che corre; null per scaricare e caricare. */
internal fun fluidTransferRunningPrefix(item: FluidTransferItem, labels: FluidTransferLabels): String? =
  labels.operation(item)?.name

/**
 * L'icona del verso di un trasferimento, quella della riga e della pillola: la nuvola per la rete, dalla F8.33 le
 * operazioni sui file (Copia, Sposta, Comprimi, Estrai) e dalla F8.36 le altre (il cestino, il ripristino, lo
 * svuotamento, il lucchetto, la pubblicazione, le forbici).
 *
 * F8.36: con [labels] vince l'icona di un'operazione dichiarata dall'app ([FluidTransferLabels.operations]); un'operazione
 * dell'app non dichiarata ha l'icona di un documento, non la nuvola dello scaricamento.
 */
fun fluidTransferIcon(direction: FluidTransferDirection, labels: FluidTransferLabels? = null): ImageVector =
  labels?.operations?.firstOrNull { it.direction == direction }?.icon ?: when (direction) {
    FluidTransferDirection.Download -> FluidIcons.CloudDownload
    FluidTransferDirection.Upload -> FluidIcons.CloudUpload
    FluidTransferDirection.Copy -> FluidIcons.ContentCopy
    FluidTransferDirection.Move -> FluidIcons.DriveFileMove
    FluidTransferDirection.Compress -> FluidIcons.FolderZip
    FluidTransferDirection.Extract -> FluidIcons.Unarchive
    FluidTransferDirection.Trash -> FluidIcons.Delete
    FluidTransferDirection.Restore -> FluidIcons.RestoreFromTrash
    FluidTransferDirection.EmptyTrash -> FluidIcons.DeleteForever
    FluidTransferDirection.Protect -> FluidIcons.Lock
    FluidTransferDirection.Publish -> FluidIcons.Publish
    FluidTransferDirection.Trim -> FluidIcons.ContentCut
    else -> FluidIcons.Description
  }

/** Il tasto che serve adesso a [item]. [opens]: apre il foglio dell'app (F8.36) invece di chiamare i comandi. */
@Immutable
internal class FluidTransferAction(
  val label: String,
  val primary: Boolean,
  val cancels: Boolean = false,
  val opens: Boolean = false,
  /** R39 · E-143 · È «Fallo comunque»: l'azione dell'app per una riga «In attesa» ne prende il posto. */
  val forces: Boolean = false,
  val run: (FluidTransferControls, String) -> Unit,
)

private fun fluidTransferCancel(labels: FluidTransferLabels) =
  FluidTransferAction(labels.cancel, primary = false, cancels = true) { c, id -> c.cancel(id) }

/**
 * Il tasto che serve adesso a [item]: «Pausa» se la pausa ha senso ([FluidTransferItem.canPause], F8.33), se no «Annulla»
 * se si può annullare, se no niente; «Riprendi», «Fallo comunque», «Riprova» come prima. F8.36: un conflitto offre
 * «Scegli» e un esito incerto «Controlla», che aprono il foglio dell'app, quando la riga lo sa aprire ([canOpen]); se no
 * il conflitto offre «Annulla» (se si può) e l'esito niente.
 */
internal fun fluidTransferAction(item: FluidTransferItem, labels: FluidTransferLabels, canOpen: Boolean = false): FluidTransferAction? {
  val pause = if (item.canPause) FluidTransferAction(labels.pause, false) { c, id -> c.pause(id) } else null
  val cancel = if (item.canCancel) fluidTransferCancel(labels) else null
  return when (item.state) {
    FluidTransferState.Running, FluidTransferState.Queued -> pause ?: cancel
    FluidTransferState.Paused -> FluidTransferAction(labels.resume, true) { c, id -> c.resume(id) }
    FluidTransferState.Waiting -> if (item.canForce) FluidTransferAction(labels.force, true, forces = true) { c, id -> c.force(id) } else pause ?: cancel
    FluidTransferState.Failed -> FluidTransferAction(labels.retry, true) { c, id -> c.retry(id) }
    FluidTransferState.Conflict -> if (canOpen) FluidTransferAction(labels.choose, true, opens = true) { _, _ -> } else cancel
    FluidTransferState.Review -> if (canOpen) FluidTransferAction(labels.check, true, opens = true) { _, _ -> } else null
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
 * F8.36: l'icona di un'operazione dell'app ([FluidTransferLabels.operations]); per un'operazione sola in corso il dettaglio
 * dice cosa fa («Eliminazione in corso»), anche nella notifica viva che la specchia fuori; un'attesa dice la frase dell'app
 * ([FluidTransferItem.waitingPhrase]) se c'è. Un conflitto o un esito da controllare tengono la pillola, ferma, finché la
 * persona non li ha visti: «Serve una scelta», «Da controllare», senza «Riprendi».
 *
 * F8.111 (E-81 ed E-82 di Pampa Archive): la pausa è quella del lavoro mostrato ([FluidTransferState.Paused]), non «nessun
 * lavoro attivo»: un conflitto o un esito da controllare non dicono «In pausa» né mostrano il segno della pausa, e TalkBack
 * dice cosa aspettano ([FluidActivity.attention]). Quando la pillola si chiude, la spunta c'è solo se il trasferimento che
 * mostrava è finito riuscito ([FluidTransferState.Completed]); se non è riuscito, il motivo; se è stato annullato, se è
 * sparito dalla lista o se è finito in un altro modo, la pillola si chiude senza esito. L'esito di un altro trasferimento
 * della lista non conta.
 *
 * R39 · E-170 · Con soli esiti da controllare resta l'icona, senza anello. Se il totale comprende anche esiti
 * da controllare o conflitti, la percentuale dei soli lavori in corso o in pausa non descrive il totale e viene omessa.
 * L'anello senza percentuale gira solo se un lavoro è davvero in corso; se tutti aspettano resta l'icona, ferma.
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
  val active = overview.active
  val paused = overview.paused
  val attention = overview.attention
  val lead = overview.running ?: active.firstOrNull() ?: paused.firstOrNull() ?: attention.firstOrNull()
  val around = active.size + paused.size + attention.size
  val toReview = attention.count { it.state == FluidTransferState.Review }
  // E-170 · I byte dei tentativi conclusi non misurano il lavoro rimasto. Il conflitto da solo conserva la sua frazione; in
  // mezzo ad altri no: il titolo li conta tutti e la percentuale sarebbe solo di una parte.
  val showProgress = attention.isEmpty() || (around == 1 && attention.none { it.state == FluidTransferState.Review })
  if (showProgress) {
    val fraction = overview.progress ?: lead?.progress ?: 0f
    // Scriviamo dopo la composizione. Nel passaggio a «Da controllare» la vecchia faccia non torna allo zero.
    SideEffect { progress.floatValue = fraction }
  }
  val face = lead?.let { item ->
    FluidTransferFace(
      leadId = item.id,
      showProgress = showProgress,
      // Senza misura e senza nessun lavoro in corso l'anello girerebbe a vuoto: chi aspetta il Wi-Fi o il suo turno sta fermo.
      // In pausa l'anello è già fermo da sé.
      still = !showProgress && overview.running == null && item.state != FluidTransferState.Paused,
      title = if (around > 1) labels.count(around) else item.title,
      upload = item.direction == FluidTransferDirection.Upload,
      icon = fluidTransferIcon(item.direction, labels),
      canPause = item.canPause && !item.state.attention,
      canResume = !item.state.attention,
      canCancel = item.canCancel && item.state != FluidTransferState.Review,
      paused = item.state == FluidTransferState.Paused,
      attention = item.state.attention,
      detail = when (item.state) {
        FluidTransferState.Waiting -> item.waitingPhrase ?: labels.conditions.waitingFor(item.waitingFor)
        FluidTransferState.Paused -> labels.paused
        FluidTransferState.Conflict -> labels.conflict
        FluidTransferState.Review -> labels.review
        // Un lavoro solo in corso accanto agli esiti: il titolo conta tutti, la riga dice quanti aspettano la persona.
        else -> item.title.takeIf { active.size > 1 }
          ?: "${labels.review}: $toReview".takeIf { toReview > 0 }
          ?: labels.operation(item)?.running?.takeIf { around == 1 }
      },
    )
  }
  // F8.111 (E-82): il trasferimento che la pillola mostra (scritto quando si pubblica, mai letto in composizione); l'esito si
  // decide sul suo stato in questa composizione, non sull'ultimo finito della lista.
  val shown = remember { FluidTransferShown() }
  val currentControls by rememberUpdatedState(controls)
  val currentOpen by rememberUpdatedState(onOpen)
  LaunchedEffect(face) {
    if (face != null) {
      shown.id = face.leadId
      val transfer = FluidActivity.transfer(
        id = id,
        progress = { progress.floatValue },
        title = face.title,
        upload = face.upload,
        icon = face.icon,
        detail = face.detail,
        paused = face.paused,
        attention = face.attention,
        onPause = if (face.canPause) ({ currentControls.pause(face.leadId) }) else null,
        onResume = if (face.canResume) ({ currentControls.resume(face.leadId) }) else null,
        onCancel = if (face.canCancel) ({ currentControls.cancel(face.leadId) }) else null,
        onOpen = currentOpen?.let { open -> { open() } },
        labels = activityLabels,
      )
      // Senza sorgente, niente cifre nella barra, nella scheda, nell'annuncio e nello specchio esterno.
      activities.publish(if (face.showProgress) transfer else transfer.copy(progress = null, attention = face.attention || face.still))
    } else {
      val ended = shown.id?.let { leadId -> overview.items.firstOrNull { it.id == leadId } }
      shown.id = null
      when {
        // Sparito senza esito: nessuna spunta.
        ended == null -> activities.remove(id)
        ended.state == FluidTransferState.Completed -> activities.finish(id, FluidActivityOutcome.succeeded())
        ended.state == FluidTransferState.Failed -> activities.finish(id, FluidActivityOutcome.failed(labels.failure(ended.failure)))
        // Annullato o finito in un altro modo: nessuna spunta.
        else -> activities.remove(id)
      }
    }
  }
  DisposableEffect(activities, id) { onDispose { activities.remove(id) } }
}

/** Cosa dice la pillola: si ripubblica solo quando cambia. */
@Immutable
private data class FluidTransferFace(
  val leadId: String,
  val showProgress: Boolean,
  val still: Boolean,
  val title: String,
  val upload: Boolean,
  val icon: ImageVector,
  val canPause: Boolean,
  val canResume: Boolean,
  val canCancel: Boolean,
  val paused: Boolean,
  val attention: Boolean,
  val detail: String?,
)

/** F8.111 (E-82) · L'id del trasferimento che la pillola mostra: un segnaposto, non uno stato di Compose. */
private class FluidTransferShown {
  var id: String? = null
}

/** L'id di serie dell'attivita' dei trasferimenti nella pillola. */
const val FluidTransferActivityId: String = FluidTransferLiveUpdateId

/** I numeri della riga cambiano al piu' una volta al secondo, come nell'elenco dei download di Safari (a occhio). */
private const val TextIntervalMillis = 1_000L

/** La barra di un trasferimento fermo (in coda, in attesa, in pausa) si attenua. */
private const val DimmedAlpha = 0.45f
