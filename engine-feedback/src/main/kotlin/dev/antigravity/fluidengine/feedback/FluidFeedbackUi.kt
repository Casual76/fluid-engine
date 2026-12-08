package dev.antigravity.fluidengine.feedback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidButtonLabelPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentTransition
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.PhotoLibrary
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.Public
import dev.antigravity.fluidengine.ui.fluid.icons.Screenshot
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareAction
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// F8.24 · «Segnala un problema», l'interfaccia. Non disturba: si apre solo quando l'utente lo chiede (la riga di
// «Informazioni», il Laboratorio), mai dopo uno screenshot (nota di Alessio). Il giro, come il feedback di TestFlight:
//  1. il foglio di vetro con «Cosa non va?», lo screenshot e cosa parte, tutto in vista;
//  2. «Cattura»: il foglio esce e resta una capsula di vetro in basso («Vai alla pagina col problema, poi
//     tocca qui»); l'utente va dove vuole e tocca «Cattura», la capsula sparisce in quel fotogramma e la finestra si
//     copia (PixelCopy). Oppure «Dalle foto», col selettore di Android;
//  3. lo screenshot si segna col dito, col Markup dell'engine (engine-ink); torna nel foglio, ed entra sfocato perché
//     l'ha cambiato l'app;
//  4. due strade: lo ZIP col foglio Condividi (WhatsApp in cima; scelta di Alessio, F8.24b), o la issue su GitHub nel
//     browser, già scritta.
// La capsula è vetro dell'engine, e la sua sorgente si registra solo mentre c'è (niente sorgenti a schermo intero sempre
// accese, F7). I campi e gli interruttori li muove il dito e restano nitidi.

/** I tag dei test di «Segnala un problema». */
object FluidFeedbackTags {
  const val Sheet = "fluid-feedback:foglio"
  const val Row = "fluid-feedback:riga"
  const val Description = "fluid-feedback:frase"
  const val Capture = "fluid-feedback:cattura"
  const val Pick = "fluid-feedback:foto"
  const val Thumbnail = "fluid-feedback:miniatura"
  const val Mark = "fluid-feedback:segna"
  const val Remove = "fluid-feedback:togli"
  const val Pill = "fluid-feedback:capsula"
  const val PillCapture = "fluid-feedback:capsula:cattura"
  const val PillCancel = "fluid-feedback:capsula:annulla"
  const val Markup = "fluid-feedback:segnatura"
  const val SendFile = "fluid-feedback:file"
  const val OpenIssue = "fluid-feedback:issue"
  const val Preview = "fluid-feedback:anteprima"
  const val PreviewToggle = "fluid-feedback:mostra"
  const val Credit = "fluid-feedback:crediti"

  /** L'interruttore di una parte («screenshot», «telefono», «prove», «arresti», «eventi», o `sezione:<chiave>`). */
  fun include(part: String): String = "fluid-feedback:parte:$part"
}

/** Dove sta il flusso. */
internal sealed interface FeedbackPhase {
  data object Closed : FeedbackPhase
  data object Composing : FeedbackPhase
  data object Capturing : FeedbackPhase
  data object Shooting : FeedbackPhase
  class Marking(val image: ImageBitmap, val serial: Int) : FeedbackPhase
}

/**
 * Lo stato di «Segnala un problema» di un'app (F8.24): la frase, lo screenshot e cosa allegare restano anche se il
 * foglio si chiude, finché la segnalazione non parte. Si ottiene con [rememberFluidFeedbackState] e si passa a
 * [FluidFeedbackHost]; [open] apre il foglio da qualunque punto (la riga [FluidFeedbackRow], il Laboratorio).
 *
 * Tutti i cambi avvengono sul thread principale; il lavoro (leggere la coda, scrivere i file) va in sottofondo.
 */
@Stable
class FluidFeedbackState internal constructor(
  val config: FluidFeedbackConfig,
  internal val lab: FluidLab?,
  internal val diagnostics: FluidFeedbackDiagnostics?,
  private val cacheDir: File,
) {
  internal var phase by mutableStateOf<FeedbackPhase>(FeedbackPhase.Closed)

  /** Quello che l'utente sta scrivendo. */
  var draft by mutableStateOf(FluidFeedbackDraft())
    internal set

  /** Le informazioni raccolte all'apertura del foglio, o nulla finché non sono pronte. */
  var info by mutableStateOf<FluidFeedbackInfo?>(null)
    internal set

  // F8.98 · Le lingue con cui [info] è stata raccolta: i nomi delle funzioni e delle sezioni sono in quelle.
  internal var infoLanguage: String? = null

  internal var shareItem by mutableStateOf<FluidShareItem?>(null)
  internal var busy by mutableStateOf(false)
  // F8.94 · La issue aspetta il testo delle sezioni dell'app.
  internal var opening by mutableStateOf(false)
  internal var message by mutableStateOf<String?>(null)
  private var serial = 0

  /**
   * R7-C4 (W4 2 e 4) · Il numero dell'apertura del foglio: cresce a ogni [open] da chiuso (non al ritorno dalla cattura,
   * dalla segnatura o da Condividi, che sono la stessa apertura). Un invio guarda se è ancora la sua apertura prima di
   * aprire Condividi o il browser, salvare in Download o toccare la bozza.
   */
  internal var round = 0
    private set

  /** Vero se il foglio, la capsula o la segnatura sono aperti. */
  val isOpen: Boolean get() = phase != FeedbackPhase.Closed || shareItem != null

  /**
   * Apre il foglio (dalla riga di «Informazioni», dal Laboratorio, da un tasto dell'app).
   *
   * R7-C4 (W4 2) · Da chiuso è un'apertura nuova: le informazioni (le funzioni sperimentali accese, le sezioni dell'app,
   * gli arresti) si raccolgono di nuovo, mentre bozza, screenshot e scelte delle sezioni restano. Prima si riusavano
   * quelle della prima apertura: accesa o spenta una funzione fra due aperture, la segnalazione diceva com'era prima.
   */
  fun open() {
    message = null
    if (phase == FeedbackPhase.Closed) {
      round++
      info = null
      // Un invio dell'apertura di prima ancora in corso non tiene spenti i tasti di questa.
      busy = false
      opening = false
    }
    phase = FeedbackPhase.Composing
  }

  /** Chiude tutto, tenendo la bozza per la prossima volta. */
  fun close() {
    phase = FeedbackPhase.Closed
  }

  /** Cambia la bozza. Se cambia lo screenshot, si cancella solo la vecchia copia nella cartella di lavoro. */
  fun update(transform: (FluidFeedbackDraft) -> FluidFeedbackDraft) {
    val next = transform(draft)
    draft.screenshot?.takeIf { it != next.screenshot }?.let {
      FluidFeedbackFile.deleteWorkFile(it, cacheDir, keep = next.screenshot)
    }
    draft = next
  }

  /**
   * Dimentica la bozza: dopo l'invio, o quando l'utente la butta. R3 · Con lei se ne va lo screenshot di lavoro, se è
   * della cartella di lavoro ([FluidFeedbackFile.workDir]; un file dell'app messo nella bozza da lei resta): lo ZIP e
   * la copia in Download, se c'erano, sono già fatti.
   */
  fun discard() {
    update { FluidFeedbackDraft() }
    info = null
  }

  private val exportLock = Any()
  private val activeExports = LinkedHashSet<Job>()

  private fun clearStateForWipe(): File? = Snapshot.withMutableSnapshot {
    val oldScreenshot = draft.screenshot
    round++
    phase = FeedbackPhase.Closed
    info = null
    infoLanguage = null
    shareItem = null
    message = null
    busy = false
    opening = false
    draft = FluidFeedbackDraft()
    oldScreenshot
  }

  private fun snapshotAndCancelExports(): List<Job> =
    synchronized(exportLock) { activeExports.toList() }.also { jobs -> jobs.forEach { it.cancel() } }

  /**
   * FW-03 · Azzera lo stato su wipe remoto: chiude il foglio, invalida il turno, dimentica bozza, screenshot di lavoro,
   * info e condivisione, e cancella gli export in volo. Per attendere il completamento della cancellazione prima di
   * svuotare la cache dell'app, usare [resetAndAwaitExports].
   */
  fun resetOnWipe() {
    val oldScreenshot = clearStateForWipe()
    snapshotAndCancelExports()
    if (oldScreenshot != null) {
      FluidFeedbackFile.deleteWorkFile(oldScreenshot, cacheDir)
    }
  }

  /**
   * FW-03 · Come [resetOnWipe], ma sospende finché tutti gli export in volo hanno terminato cancellazione e pulizia,
   * ritentando l'eliminazione dello screenshot di lavoro dopo la chiusura dei flussi.
   *
   * R36 · Si chiama da qualunque filo: il reset dello stato (che è di Compose) e l'annullamento degli export passano dal
   * thread principale (`Dispatchers.Main.immediate`: subito, se ci si è già), come ogni altro cambio dello stato; l'attesa
   * della loro pulizia e la cancellazione del file no. Prima, chiamata dal filo del wipe, scriveva lo stato da lì.
   */
  suspend fun resetAndAwaitExports() {
    val (oldScreenshot, jobs) = withContext(Dispatchers.Main.immediate) {
      clearStateForWipe() to snapshotAndCancelExports()
    }
    jobs.forEach { it.join() }
    if (oldScreenshot != null) {
      withContext(Dispatchers.IO) {
        FluidFeedbackFile.deleteWorkFile(oldScreenshot, cacheDir)
      }
    }
  }

  internal fun launchExport(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit): Job {
    val job = scope.launch(start = CoroutineStart.LAZY, block = block)
    synchronized(exportLock) { activeExports += job }
    job.invokeOnCompletion { synchronized(exportLock) { activeExports -= job } }
    job.start()
    return job
  }

  internal fun startCapture() {
    phase = FeedbackPhase.Capturing
  }

  internal fun mark(image: ImageBitmap) {
    phase = FeedbackPhase.Marking(image, ++serial)
  }

  internal companion object {
    /**
     * R5 (Muse 3, Opus W2 4) · Lo stato nel `Bundle`, perché una ricreazione (rotazione in un'app senza `configChanges`,
     * tema, lingua, processo ripreso) non butti la segnalazione: la fase (il foglio aperto, la capsula della cattura), la
     * bozza intera (la frase, gli interruttori, i crediti, il percorso dello screenshot: il PNG sta sul disco), l'avviso
     * e il foglio Condividi aperto ([FluidShareItem.Saver]: se lo ZIP non c'è più non torna). La segnatura aperta no:
     * l'immagine che si segna sta solo in memoria, e il foglio torna al suo posto con la bozza di prima. Le informazioni
     * si raccolgono di nuovo all'apertura del foglio, come la prima volta.
     */
    fun saver(config: FluidFeedbackConfig, lab: FluidLab?, diagnostics: FluidFeedbackDiagnostics?, cacheDir: File): Saver<FluidFeedbackState, Any> =
      listSaver<FluidFeedbackState, Any>(
        save = { state ->
          val draft = state.draft
          val phase = when (state.phase) {
            FeedbackPhase.Closed -> PhaseClosed
            FeedbackPhase.Capturing, FeedbackPhase.Shooting -> PhaseCapturing
            FeedbackPhase.Composing, is FeedbackPhase.Marking -> PhaseComposing
          }
          val share = state.shareItem?.let { item -> with(FluidShareItem.Saver) { save(item) } }
          listOf(
            phase,
            draft.description,
            draft.screenshot?.path.orEmpty(),
            draft.includeScreenshot,
            draft.includeDevice,
            draft.includeExperiments,
            draft.includeCrashes,
            draft.includeLog,
            draft.credit,
            state.message.orEmpty(),
            share ?: "",
            ArrayList(draft.excludedSections),
          )
        },
        restore = { saved ->
          FluidFeedbackState(config, lab, diagnostics, cacheDir).apply {
            val shot = (saved.getOrNull(2) as? String)?.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.exists() }
            draft = FluidFeedbackDraft(
              description = saved.getOrNull(1) as? String ?: "",
              screenshot = shot,
              includeScreenshot = saved.getOrNull(3) as? Boolean ?: true,
              includeDevice = saved.getOrNull(4) as? Boolean ?: true,
              includeExperiments = saved.getOrNull(5) as? Boolean ?: true,
              includeCrashes = saved.getOrNull(6) as? Boolean ?: true,
              includeLog = saved.getOrNull(7) as? Boolean ?: true,
              credit = saved.getOrNull(8) as? String ?: "",
              excludedSections = (saved.getOrNull(11) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
            )
            message = (saved.getOrNull(9) as? String)?.takeIf { it.isNotEmpty() }
            shareItem = saved.getOrNull(10)?.takeIf { it != "" }?.let { FluidShareItem.Saver.restore(it) }
            phase = when (saved.getOrNull(0)) {
              PhaseComposing -> FeedbackPhase.Composing
              PhaseCapturing -> FeedbackPhase.Capturing
              else -> FeedbackPhase.Closed
            }
          }
        },
      )

    private const val PhaseClosed = "chiuso"
    private const val PhaseComposing = "foglio"
    private const val PhaseCapturing = "cattura"
  }
}

/** La segnalazione della pagina, se l'app ha un [FluidFeedbackHost] sopra: `LocalFluidFeedback.current?.open()`. */
val LocalFluidFeedback = staticCompositionLocalOf<FluidFeedbackState?> { null }

/**
 * Lo stato di «Segnala un problema» ([FluidFeedbackState]). [lab] aggiunge le funzioni in prova accese; [diagnostics]
 * gli ultimi arresti della coda (di serie quella installata nel processo).
 */
@Composable
fun rememberFluidFeedbackState(
  config: FluidFeedbackConfig,
  lab: FluidLab? = null,
  diagnostics: FluidFeedbackDiagnostics? = feedbackDefaultDiagnostics(),
): FluidFeedbackState {
  val cacheDir = LocalContext.current.cacheDir
  // R5 (Muse 3, Opus W2 4): salvato, non ricordato. Con un `remember` una ricreazione chiudeva il foglio e buttava la frase
  // scritta, contro la regola dello stato nei modali (F8.29) e la promessa della bozza che resta per la prossima volta.
  return rememberSaveable(config, lab, diagnostics, cacheDir, saver = FluidFeedbackState.saver(config, lab, diagnostics, cacheDir)) {
    FluidFeedbackState(config, lab, diagnostics, cacheDir)
  }
}

/**
 * [FluidFeedbackHost] senza `onBeforeExternalLaunch`, la firma di prima di R36: nascosta, resta solo per la compatibilità
 * binaria. La documentazione è sull'overload con `onBeforeExternalLaunch`.
 */
@Deprecated("Usa l'overload con onBeforeExternalLaunch.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidFeedbackHost(
  state: FluidFeedbackState,
  modifier: Modifier = Modifier,
  labels: FluidFeedbackLabels = FluidFeedbackLabels.of(fluidLanguage()),
  shareLabels: FluidShareLabels = FluidShareLabels.of(fluidLanguage()),
  content: @Composable () -> Unit,
) = FluidFeedbackHost(state, modifier, labels, shareLabels, {}, content)

/**
 * L'ospite di «Segnala un problema» (F8.24): si mette **una volta**, attorno al contenuto dell'app (dentro `FluidTheme`,
 * attorno al `FluidNavHost`), perché la capsula della cattura deve restare sopra mentre l'utente cambia pagina. Porta
 * il foglio, la capsula, la segnatura dello screenshot e il foglio Condividi; fornisce [LocalFluidFeedback].
 *
 * @param labels le parole del foglio; in più lingue, dalle risorse dell'app con [fluidFeedbackLabels] (F8.98).
 * @param shareLabels le parole del foglio Condividi che si apre dopo «Manda un file» (F8.98): un'app in più lingue le dà
 *   con `FluidShareLabels.of(fluidLanguage()).copy(…)`.
 * @param onBeforeExternalLaunch R36 · CV-03a e CV-03b · chiamato subito prima di ogni passaggio a un'altra app: il
 *   selettore di «Dalle foto», il browser della issue, l'azione «WhatsApp» e, nel foglio Condividi dello ZIP, «Altre
 *   app…», la fila delle app Pampa e «Salva in File». Mai all'apertura del foglio o del foglio Condividi, né per le azioni
 *   che restano nell'app (Copia, il QR). Un'app con `FluidAppLock` ci chiama `allowLeaving()`; di serie non fa niente.
 */
@Composable
fun FluidFeedbackHost(
  state: FluidFeedbackState,
  modifier: Modifier = Modifier,
  labels: FluidFeedbackLabels = FluidFeedbackLabels.of(fluidLanguage()),
  shareLabels: FluidShareLabels = FluidShareLabels.of(fluidLanguage()),
  onBeforeExternalLaunch: () -> Unit = {},
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val backdrop = rememberGlassBackdrop()
  val beforeExternalLaunch by rememberUpdatedState(onBeforeExternalLaunch)
  val phase = state.phase
  val capturing = phase == FeedbackPhase.Capturing || phase == FeedbackPhase.Shooting
  CompositionLocalProvider(LocalFluidFeedback provides state) {
    Box(modifier.fillMaxSize()) {
      // La sorgente del vetro della capsula si registra solo mentre la capsula c'è.
      Box(Modifier.fillMaxSize().then(if (capturing) Modifier.glassBackdropSource(backdrop) else Modifier)) { content() }
      // F8.98: col testo grande il suggerimento e «Cattura» scritto non stanno in una riga: il tasto diventa la sua icona
      // (TalkBack legge sempre la parola) e il suggerimento si legge intero.
      val written = captureStaysWritten(labels)
      val shoot: () -> Unit = shoot@{
        if (state.phase != FeedbackPhase.Capturing) return@shoot
        val round = state.round
        state.phase = FeedbackPhase.Shooting
        state.launchExport(scope) {
          // Due fotogrammi: il primo disegna la pagina senza la capsula, il secondo è già sullo schermo.
          withFrameNanos { }
          withFrameNanos { }
          if (state.round != round || state.phase != FeedbackPhase.Shooting) return@launchExport
          val activity = context.findActivity()
          val shot = try {
            activity?.let { FluidFeedbackCapture.window(it) }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Throwable) {
            null
          }
          if (state.round != round || state.phase != FeedbackPhase.Shooting) return@launchExport
          if (shot != null) state.mark(shot.asImageBitmap()) else state.open()
        }
      }
      FluidFloatingCapsule(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
          // Nel fotogramma della copia la capsula non si disegna: lo screenshot è la pagina sola.
          .graphicsLayer { alpha = if (state.phase == FeedbackPhase.Shooting) 0f else 1f }
          .testTag(FluidFeedbackTags.Pill),
        backdrop = backdrop,
        visible = capturing,
        label = labels.captureHint,
        leading = {
          FluidCapsuleAction(
            icon = FluidIcons.Close,
            contentDescription = labels.captureCancel,
            onClick = { state.open() },
            modifier = Modifier.testTag(FluidFeedbackTags.PillCancel),
          )
        },
        trailing = {
          if (written) {
            FluidGlassButton(
              text = labels.captureAction,
              onClick = shoot,
              backdrop = backdrop,
              modifier = Modifier.testTag(FluidFeedbackTags.PillCapture),
            )
          } else {
            FluidCapsuleAction(
              icon = FluidIcons.Screenshot,
              contentDescription = labels.captureAction,
              onClick = shoot,
              modifier = Modifier.testTag(FluidFeedbackTags.PillCapture),
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        },
      ) {
        Text(
          text = labels.captureHint,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
            .then(if (written) Modifier.width(180.dp) else Modifier.widthIn(max = 280.dp)),
          maxLines = if (written) 3 else Int.MAX_VALUE,
        )
      }
      if (phase is FeedbackPhase.Marking) {
        FeedbackMarkup(state, phase, labels)
      }
    }
    FeedbackSheet(state, labels, onBeforeExternalLaunch = { beforeExternalLaunch() })
    val item = state.shareItem
    FluidShareSheet(
      item = item,
      onDismissRequest = {
        state.shareItem = null
        if (state.phase == FeedbackPhase.Closed && state.draft.canSend) state.open()
      },
      actions = remember(context, labels) { whatsappActions(context, labels) { beforeExternalLaunch() } },
      labels = shareLabels,
      onShared = {
        // Partito: la bozza si dimentica e il foglio non torna.
        state.discard()
        state.phase = FeedbackPhase.Closed
      },
      // R36 · CV-03b · Le strade del foglio stesso verso un'altra app («Altre app…», le app Pampa, «Salva in File») avvisano
      // l'app come quelle del foglio di «Segnala un problema». Per nome: è il parametro che sceglie l'overload con l'hook.
      onBeforeExternalLaunch = onBeforeExternalLaunch,
    )
  }
}

// F8.69 (K-07.11) · La segnatura dello screenshot (`FeedbackMarkup`) sta in `src/ink` (col Markup di engine-ink, sopra tutto;
// al ✓ il PNG segnato prende il posto della bozza) o in `src/noInk` (senza engine-ink lo screenshot entra com'è). Come la
// diagnostica, la cartella la sceglie `build.gradle` secondo i moduli che il build dell'app include.

/** Quanto della larghezza della capsula non è del suggerimento né della parola «Cattura»: margini, ✕ e spazi. */
private val CaptureCapsuleChrome = 152.dp

/**
 * F8.98 · Vero se nella capsula «Cattura» può restare scritto: accanto, al suggerimento resta posto per le sue parole
 * intere, in tre righe al massimo.
 */
@Composable
private fun captureStaysWritten(labels: FluidFeedbackLabels): Boolean {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val screen = LocalConfiguration.current.screenWidthDp.dp
  val action = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
  val hint = MaterialTheme.typography.bodyMedium
  return remember(measurer, labels, screen, density, action, hint) {
    fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
    val room = with(density) { screen.roundToPx() - CaptureCapsuleChrome.roundToPx() } - width(labels.captureAction, action)
    room > 0 && labels.captureHint.split(' ').all { width(it, hint) <= room } &&
      measurer.measure(labels.captureHint, hint, constraints = Constraints(maxWidth = room)).lineCount <= 3
  }
}

/** Il foglio della segnalazione. */
@Composable
private fun FeedbackSheet(
  state: FluidFeedbackState,
  labels: FluidFeedbackLabels,
  onBeforeExternalLaunch: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val beforeExternalLaunch by rememberUpdatedState(onBeforeExternalLaunch)
  // F8.53: la data di LEGGIMI.txt nella Locale delle parole della pagina (F8.98: quella delle parole dell'app, se le dà).
  val locale = labels.locale ?: fluidFormatLocale()
  // F8.98: le maiuscole delle testate nella lingua delle parole dell'app (in turco «İ»). Letta qui: il contenuto del foglio
  // lo compone l'host dei modali, che non vede una lingua scelta più in basso.
  val configuration = LocalConfiguration.current
  val language = configuration.locales.toLanguageTags()
  val headings = labels.locale ?: if (configuration.locales.isEmpty) Locale.getDefault() else configuration.locales.get(0)
  val visible = state.phase == FeedbackPhase.Composing && state.shareItem == null
  // Le informazioni si raccolgono all'apertura (la coda si legge in sottofondo) e restano per la bozza. F8.98: se la lingua
  // cambia senza ricreare l'attività si raccolgono di nuovo, coi nomi nella lingua nuova.
  if (visible && (state.info == null || state.infoLanguage.let { it != null && it != language })) {
    androidx.compose.runtime.LaunchedEffect(state, language) {
      // R5 · Lo screenshot della bozza resta: dopo un processo ripreso la bozza torna dal `Bundle` col suo PNG, che è più
      // vecchio del processo come gli orfani qui sotto.
      val keep = state.draft.screenshot
      state.info = withContext(Dispatchers.IO) {
        // R3 · Gli screenshot di lavoro rimasti da un processo ucciso dopo averli scritti se ne vanno alla riapertura.
        FluidFeedbackFile.deleteOrphanWorkFiles(context, keep = keep)
        FluidFeedbackInfo.collect(context, state.config, state.lab, state.diagnostics)
      }
      state.infoLanguage = language
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      val round = state.round
      state.launchExport(scope) {
        val image = withContext(Dispatchers.IO) {
          try {
            decodePicked(context, uri)
          } catch (e: CancellationException) {
            throw e
          } catch (_: Throwable) {
            null
          }
        }
        if (state.round != round) return@launchExport
        if (image != null) state.mark(image)
      }
    }
  }
  // Il foglio con le altezze fisse: il contenuto e' piu' alto di uno schermo di telefono e scorre dentro.
  FluidGlassSheet(
    visible = visible,
    onDismissRequest = { state.close() },
    detents = remember { setOf(FluidSheetDetent.Large) },
    paneTitle = labels.title,
  ) {
    val draft = state.draft
    val info = state.info
    FluidSheetScaffold(
      title = labels.title,
      modifier = Modifier.testTag(FluidFeedbackTags.Sheet),
      actions = {
        FluidButton(
          text = labels.sendFile,
          onClick = {
            val ready = info ?: return@FluidButton
            state.busy = true
            state.message = null
            val collects = ready.appSections.any { draft.includesSection(it.key) }
            val round = state.round
            state.launchExport(scope) {
              var file: File? = null
              try {
                // Lo ZIP (F8.24b): LEGGIMI.txt, il JSON, lo screenshot segnato e il registro pulito, nella cartella del
                // foglio Condividi, che lo manda come documento.
                file = FluidFeedbackFile.writeToFile(context, draft, ready, labels, locale)
                val item = FluidShareItem.file(context, file, FluidFeedbackFile.MimeType)
                // R7-C4 (W4 4): lo ZIP di un'apertura di prima non salta fuori su quella nuova, né il suo errore, né i suoi tasti.
                if (state.round != round) {
                  runCatching { file.delete() }
                  return@launchExport
                }
                // F8.94: se mentre si chiedevano le sezioni il foglio è stato chiuso, il foglio Condividi non salta fuori da solo.
                if (!collects || state.phase == FeedbackPhase.Composing) {
                  state.shareItem = item
                } else {
                  runCatching { file.delete() }
                }
              } catch (e: CancellationException) {
                file?.let { runCatching { it.delete() } }
                throw e
              } catch (_: Throwable) {
                file?.let { runCatching { it.delete() } }
                if (state.round == round) state.message = labels.failed
              } finally {
                if (state.round == round) state.busy = false
              }
            }
          },
          modifier = Modifier.testTag(FluidFeedbackTags.SendFile),
          size = FluidButtonSize.Large,
          enabled = draft.canSend && info != null && !state.busy && !state.opening,
          loading = state.busy,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.FolderZip, contentDescription = null) },
        )
        val github = state.config.github
        if (github != null) {
          FluidButton(
            text = labels.openIssue,
            onClick = {
              val ready = info ?: return@FluidButton
              // F8.94: con le sezioni dell'app si aspetta il loro testo, e il tasto lo dice.
              val collects = ready.appSections.any { draft.includesSection(it.key) }
              if (collects) state.opening = true
              val round = state.round
              state.launchExport(scope) {
                var saved: Uri? = null
                try {
                  val full = ready.collectAppSections(draft, labels)
                  // Chiuso il foglio mentre si aspettava: il browser non si apre da solo. R7-C4 (W4 4): nemmeno se nel
                  // frattempo il foglio è stato riaperto: quella è un'altra apertura, con la sua bozza, che resta.
                  if (state.round != round || (collects && state.phase != FeedbackPhase.Composing)) return@launchExport
                  val name = FluidFeedbackText.fileName(full, "png")
                  saved = draft.attachedScreenshot?.let { FluidFeedbackFile.saveToDownloads(context, it, name) }
                  if (state.round != round || (collects && state.phase != FeedbackPhase.Composing)) {
                    saved?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                    return@launchExport
                  }
                  val url = FluidFeedbackText.issueUrl(draft, full, github, labels, screenshotName = if (saved != null) name else null)
                  beforeExternalLaunch()
                  val opened = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                  }.isSuccess
                  if (opened) {
                    state.discard()
                    state.close()
                  } else {
                    state.message = labels.failed
                  }
                } catch (e: CancellationException) {
                  saved?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                  throw e
                } finally {
                  if (state.round == round) state.opening = false
                }
              }
            },
            modifier = Modifier.testTag(FluidFeedbackTags.OpenIssue),
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Large,
            enabled = draft.canSend && info != null && !state.busy && !state.opening,
            loading = state.opening,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Public, contentDescription = null) },
          )
          FluidSectionFootnote(labels.issueFootnote)
        }
        state.message?.let { FluidSectionFootnote(it) }
      },
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidTextField(
          value = draft.description,
          onValueChange = { text -> state.update { it.copy(description = text) } },
          modifier = Modifier.fillMaxWidth().testTag(FluidFeedbackTags.Description),
          label = labels.whatsWrong,
          placeholder = labels.whatsWrongPlaceholder,
          singleLine = false,
          minLines = 3,
          maxLines = 8,
        )
        FeedbackScreenshot(state, labels, headings, onPick = {
          beforeExternalLaunch()
          picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        FeedbackParts(state, labels, headings)
        FluidTextField(
          value = draft.credit,
          onValueChange = { text -> state.update { it.copy(credit = text.take(60)) } },
          modifier = Modifier.fillMaxWidth().testTag(FluidFeedbackTags.Credit),
          label = labels.credit,
          placeholder = labels.creditPlaceholder,
        )
      }
    }
  }
}

/** Lo screenshot: i due tasti per averlo, o la miniatura con «Segna» e «Togli» e l'avviso sui dati. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedbackScreenshot(state: FluidFeedbackState, labels: FluidFeedbackLabels, headings: Locale, onPick: () -> Unit) {
  val file = state.draft.screenshot
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FluidSectionHeader(feedbackCaps(labels.screenshot, headings))
    if (file == null) {
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        // F8.98: col testo grande o con parole lunghe una parola si spezzava a metà. Finché ogni parola sta nel suo
        // tasto è la riga di sempre; se no decide la regola dell'engine (l'etichetta sotto l'icona, o i tasti impilati).
        val each = (maxWidth - 8.dp) / 2
        val words = FluidButtonDefaults.labelPlacement("${labels.capturePage} ${labels.pickPhoto}".split(' '), each)
        val placement = if (words == FluidButtonLabelPlacement.Beside) {
          words
        } else {
          FluidButtonDefaults.labelPlacement(listOf(labels.capturePage, labels.pickPhoto), each)
        }
        val capture: @Composable (Modifier) -> Unit = { modifier ->
          FluidButton(
            text = labels.capturePage,
            onClick = { state.startCapture() },
            modifier = modifier.testTag(FluidFeedbackTags.Capture),
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            labelPlacement = placement,
            leading = { FluidIcon(FluidIcons.Screenshot, contentDescription = null) },
          )
        }
        val pick: @Composable (Modifier) -> Unit = { modifier ->
          FluidButton(
            text = labels.pickPhoto,
            onClick = onPick,
            modifier = modifier.testTag(FluidFeedbackTags.Pick),
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            labelPlacement = placement,
            leading = { FluidIcon(FluidIcons.PhotoLibrary, contentDescription = null) },
          )
        }
        if (placement == FluidButtonLabelPlacement.Stacked) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            capture(Modifier)
            pick(Modifier)
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            capture(Modifier.weight(1f))
            pick(Modifier.weight(1f))
          }
        }
      }
    } else {
      val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { FluidFeedbackFile.loadScreenshot(file, maxSide = 640) }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        // La miniatura la cambia l'app (dopo la segnatura): entra sfocata.
        FluidGlassContentTransition(
          targetState = image,
          key = { it?.let { file.path } },
          modifier = Modifier
            .height(132.dp)
            .width(72.dp)
            .clip(ContinuousCornerShape(FluidRadius.Small))
            .semantics { contentDescription = labels.screenshotDescription }
            .testTag(FluidFeedbackTags.Thumbnail),
        ) { shown ->
          if (shown != null) {
            Image(shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(labels.screenshotWarning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          // F8.98: se i due tasti non stanno accanto, il secondo va sotto (prima si schiacciava, una lettera per riga).
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Senza engine-ink non c'è niente da segnare: il tasto non compare (F8.69).
            if (FeedbackHasInk) {
              FluidButton(
                text = labels.markAgain,
                onClick = { image?.let(state::mark) },
                modifier = Modifier.testTag(FluidFeedbackTags.Mark),
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Medium,
                enabled = image != null,
                leading = { FluidIcon(FluidIcons.Edit, contentDescription = null) },
              )
            }
            FluidButton(
              text = labels.removeScreenshot,
              onClick = { state.update { it.copy(screenshot = null) } },
              modifier = Modifier.testTag(FluidFeedbackTags.Remove),
              style = FluidButtonStyle.Plain,
              size = FluidButtonSize.Medium,
            )
          }
        }
      }
    }
  }
}

/** «Cosa parte»: un interruttore per parte, e tutto il testo in vista con «Mostra tutto quello che parte». */
@Composable
private fun FeedbackParts(state: FluidFeedbackState, labels: FluidFeedbackLabels, headings: Locale) {
  val draft = state.draft
  val info = state.info
  var preview by rememberSaveable { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FluidSectionHeader(feedbackCaps(labels.sends, headings))
    val parts = buildList {
      if (draft.screenshot != null) {
        add(FeedbackPart("screenshot", labels.sendsScreenshot, "", draft.includeScreenshot) { on -> state.update { it.copy(includeScreenshot = on) } })
      }
      add(
        FeedbackPart(
          "telefono", labels.sendsDevice,
          info?.let { "${it.device} · Android ${it.android} · ${it.appName} ${it.appVersion}" }.orEmpty(), draft.includeDevice,
        ) { on -> state.update { it.copy(includeDevice = on) } },
      )
      if (info != null && info.experiments.isNotEmpty()) {
        add(
          FeedbackPart("prove", labels.sendsExperiments(info.experiments.size), info.experiments.joinToString(", "), draft.includeExperiments) { on ->
            state.update { it.copy(includeExperiments = on) }
          },
        )
      }
      if (info != null && info.crashes.isNotEmpty()) {
        add(FeedbackPart("arresti", labels.sendsCrashes(info.crashes.size), "", draft.includeCrashes) { on -> state.update { it.copy(includeCrashes = on) } })
      }
      if (info != null && info.log.isNotEmpty()) {
        add(FeedbackPart("eventi", labels.sendsLog(info.log.size), "", draft.includeLog) { on -> state.update { it.copy(includeLog = on) } })
      }
      // F8.94: un interruttore per ogni sezione dell'app. Qui c'è solo il nome: il testo si chiede all'invio.
      info?.appSections?.forEach { section ->
        add(
          FeedbackPart("sezione:${section.key}", section.title, labels.appSectionDetail, draft.includesSection(section.key)) { on ->
            state.update {
              it.copy(excludedSections = if (on) it.excludedSections - section.key else it.excludedSections + section.key)
            }
          },
        )
      }
    }
    FluidListGroup {
      parts.forEach { part ->
        FluidToggleRow(
          title = part.title,
          subtitle = part.subtitle,
          checked = part.checked,
          onCheckedChange = part.onChange,
          modifier = Modifier.testTag(FluidFeedbackTags.include(part.key)),
        )
        FluidListDivider()
      }
      FluidListRow(
        title = if (preview) labels.hideWhatSends else labels.showWhatSends,
        subtitle = "",
        modifier = Modifier.testTag(FluidFeedbackTags.PreviewToggle),
        tone = FluidTone.Primary,
        disclosure = false,
        onClick = { preview = !preview },
      )
    }
    if (preview && info != null) {
      Text(
        text = FluidFeedbackText.issueBody(draft, info, labels, screenshotName = draft.attachedScreenshot?.name),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag(FluidFeedbackTags.Preview),
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        softWrap = false,
      )
    }
  }
}

/** Una parte della segnalazione, col suo interruttore. */
private class FeedbackPart(val key: String, val title: String, val subtitle: String, val checked: Boolean, val onChange: (Boolean) -> Unit)

/**
 * La riga «Segnala un problema» per la pagina «Informazioni» (in un `FluidListGroup`). Apre il foglio di [state], o di
 * [LocalFluidFeedback] se non lo si passa.
 */
@Composable
fun FluidFeedbackRow(
  modifier: Modifier = Modifier,
  state: FluidFeedbackState? = LocalFluidFeedback.current,
  labels: FluidFeedbackLabels = FluidFeedbackLabels.of(fluidLanguage()),
) {
  if (state == null) return
  FluidListRow(
    title = labels.title,
    subtitle = labels.rowSubtitle,
    modifier = modifier.testTag(FluidFeedbackTags.Row),
    leading = { FluidIcon(FluidIcons.Forum, contentDescription = null) },
    tone = FluidTone.Primary,
    onClick = { state.open() },
  )
}

/** I pacchetti di WhatsApp (e WhatsApp Business), nell'ordine in cui si cercano. */
internal val WhatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

/** L'azione «WhatsApp» del foglio Condividi, se WhatsApp c'è: lo stesso invio, diretto a lui. */
private fun whatsappActions(
  context: Context,
  labels: FluidFeedbackLabels,
  onBeforeExternalLaunch: () -> Unit,
): List<FluidShareAction> {
  val pm = context.packageManager
  val pkg = WhatsappPackages.firstOrNull { runCatching { pm.getPackageInfo(it, 0) }.isSuccess } ?: return emptyList()
  return listOf(
    FluidShareAction(id = "whatsapp", title = labels.whatsapp, icon = FluidIcons.Forum) { item ->
      onBeforeExternalLaunch()
      runCatching {
        context.startActivity(FluidShareIntents.send(item).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    },
  )
}

private fun decodePicked(context: Context, uri: Uri, maxSide: Int = 2560): ImageBitmap {
  val bitmap = if (Build.VERSION.SDK_INT >= 28) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
      val side = max(info.size.width, info.size.height)
      if (side > maxSide) {
        val f = maxSide.toDouble() / side
        decoder.setTargetSize(max(1, (info.size.width * f).toInt()), max(1, (info.size.height * f).toInt()))
      }
      decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
  } else {
    @Suppress("DEPRECATION")
    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
  }
  return bitmap.asImageBitmap()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
