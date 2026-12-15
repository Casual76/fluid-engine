package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.glass.field.glassOpaquePanel
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.NoOpFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

enum class FluidNotificationTone {
  Info,
  Success,
  Warning,
  Error,
}

/**
 * F8.106 (D-90 di Alessio, M-109 di Pampa Mail) · Dove compare una [FluidNotification].
 *
 * Dopo uno scorrimento a metà lista, su un telefono grande e con una mano sola, un «Annulla» in cima allo schermo è
 * lontano dal pollice. Per questo di serie un avviso con un'azione in linea sta **in basso**, sopra tutto quello che c'è
 * già lì (la pillola delle schede col mini player, la barra in basso, una capsula, la tastiera, i tasti di sistema), come
 * in Gmail; uno che informa e basta resta in alto, com'è sempre stato.
 */
enum class FluidNotificationPlacement {
  /** Di serie: [Bottom] se l'avviso ha almeno un'azione in linea ([FluidNotification.inlineActions]), [Top] se no. */
  Automatic,

  /** In cima, sotto la barra di stato: il banner di sempre. */
  Top,

  /** In fondo, sopra quello che sta già in basso e sopra la tastiera; nella colonna del contenuto sul tablet. */
  Bottom,
}

/** F8.106 · La card va in basso? [FluidNotificationPlacement.Automatic] guarda le azioni in linea. Pura. */
internal fun fluidNotificationAtBottom(notification: FluidNotification): Boolean = when (notification.placement) {
  FluidNotificationPlacement.Top -> false
  FluidNotificationPlacement.Bottom -> true
  FluidNotificationPlacement.Automatic -> notification.inlineActions.isNotEmpty()
}

/**
 * R39 · M-171 (Pampa Mail) · La card in alto lascia libera la riga dei tasti della barra (Indietro e le azioni)? Sì per
 * una card che non ha niente da far fare, cioè una conferma («Messaggio spostato»): nessuna azione, né in linea né
 * all'apertura, e il posto di serie ([FluidNotificationPlacement.Automatic]). Si posa sotto la riga dei tasti invece
 * che sopra, e per i suoi secondi di lettura Indietro e le azioni restano da toccare. Una card con azioni resta dov'era
 * (chi la legge ha qualcosa da fare lì), e così una card con [FluidNotificationPlacement.Top] scelto dall'app. Pura.
 */
internal fun fluidNotificationClearsTopBar(notification: FluidNotification): Boolean =
  notification.placement == FluidNotificationPlacement.Automatic &&
    notification.actions.isEmpty() &&
    notification.inlineActions.isEmpty()

/**
 * Un'azione della notifica: in [FluidNotification.actions] compare all'apertura;
 * in [FluidNotification.inlineActions] e' subito visibile.
 *
 * Toccarla la esegue e chiude la notifica. Una o due, con etichetta corta: stanno in una riga sotto
 * il testo, e una terza non avrebbe dove andare senza spingere la card fuori misura.
 */
@Immutable
data class FluidNotificationAction(
  val label: String,
  val onClick: () -> Unit,
  /** Finestra illustrata attorno a quest'azione quando è in linea. La scadenza resta dell'app. */
  val countdown: FluidNotificationCountdown? = null,
) {
  constructor(label: String, onClick: () -> Unit) : this(label, onClick, null)
}

/**
 * Una notifica in-app.
 *
 * La card si tocca con il dito (2.12.0): tenuta ferma il conto alla rovescia si ferma; tirata in giu'
 * si apre — testo intero e [actions] — e da aperta resta finche' non la chiudi tu; spinta in su
 * (o lanciata) se ne va. Per questo [message] puo' essere piu' lungo di quanto ne entra nella card
 * chiusa, che ne mostra due righe.
 *
 * @param actions mostrate solo a card aperta. Vuote per le notifiche che informano e basta.
 * @param inlineActions fino a due azioni su righe dedicate, anche da chiusa e al 200% del testo.
 * Ogni callback termina questa presentazione. Per aggregare operazioni ancora valide, l'app puo'
 * pubblicare nel callback una nuova card con ID nuovo e lo stesso gruppo; oppure aprire una
 * destinazione durevole. La politica di protezione delle operazioni appartiene all'app.
 * @param replaceGroup sostituzione esplicita nello stesso gruppo; null conserva la FIFO storica.
 * Le chiamate concorrenti devono usare il thread UI. Gli ID identificano una singola presentazione;
 * ripetere un ID ancora pendente condivide consegna ed esito, senza aggiornarne il contenuto.
 */
@Immutable
data class FluidNotification(
  val id: String,
  val title: String,
  val message: String,
  val tone: FluidNotificationTone = FluidNotificationTone.Info,
  val durationMillis: Long = 6_000L,
  val actions: List<FluidNotificationAction> = emptyList(),
  /** Azioni sempre visibili, al massimo due. Le scadenze reali restano responsabilita' del chiamante. */
  val inlineActions: List<FluidNotificationAction> = emptyList(),
  /** Opt-in: sostituisce le richieste dello stesso gruppo, anche durante l'uscita. */
  val replaceGroup: String? = null,
  /** Punto di partenza letto da [FluidNotificationHostState] al momento della pubblicazione. */
  val source: FluidTransitionSource? = null,
  /**
   * F8.106 (D-90, M-109 di Pampa Mail) · Dove compare la card. Di serie ([FluidNotificationPlacement.Automatic]) in basso,
   * vicino al pollice, se ha un'azione in linea ([inlineActions], l'«Annulla» di «Archiviata · Annulla»), e in alto come
   * sempre se non ne ha. Si decide quando la card va in scena e non cambia fino alla sua uscita: togliere l'azione scaduta
   * con [FluidNotificationHostState.updateCurrent] non la sposta. Con una [source] la card nasce dal tasto e il posto non
   * conta.
   */
  val placement: FluidNotificationPlacement = FluidNotificationPlacement.Automatic,
) {
  init { require(inlineActions.size <= 2) { "Al massimo due azioni inline" } }

  companion object {
    /**
     * Avviso con un solo Annulla in linea. [seconds] misura l'anello dalla creazione del preset;
     * l'app decide la scadenza reale e può togliere l'azione con [FluidNotificationHostState.updateCurrent].
     * Il tempo di lettura include quello che serve per mostrare l'esito dopo la scadenza.
     * Per «Annulla invio» in un tasto usare invece [FluidUndoCountdown]. Questo preset è per un
     * avviso con testo che l'app sceglie di mostrare.
     *
     * F8.53 · [undoLabel] di serie è [FluidLabels.undo] della lingua del telefono: «Annulla» in italiano, «Undo» in inglese.
     */
    fun undo(
      title: String,
      seconds: Int,
      onUndo: () -> Unit,
      source: FluidTransitionSource? = null,
      group: String? = null,
      id: String = java.util.UUID.randomUUID().toString(),
      message: String = title,
      undoLabel: String = FluidLabels.of(FluidLanguage.current).undo,
    ): FluidNotification {
      val countdown = FluidNotificationCountdown(seconds * 1_000L)
      return FluidNotification(
        id = id,
        title = if (title == message) "" else title,
        message = message,
        durationMillis = countdown.durationMillis + NotificationResumeFloorMillis,
        inlineActions = listOf(FluidNotificationAction(undoLabel, onUndo, countdown)),
        replaceGroup = group,
        source = source,
      )
    }

    /** Esito positivo o negativo, con il tono corrispondente. */
    fun result(
      success: Boolean,
      title: String,
      message: String = title,
      source: FluidTransitionSource? = null,
      id: String = java.util.UUID.randomUUID().toString(),
    ): FluidNotification = FluidNotification(
      id, if (title == message) "" else title, message,
      tone = if (success) FluidNotificationTone.Success else FluidNotificationTone.Error,
      source = source,
    )

    /** Promemoria con l'azione disponibile a card chiusa. */
    fun reminder(
      action: FluidNotificationAction,
      title: String,
      message: String = title,
      source: FluidTransitionSource? = null,
      id: String = java.util.UUID.randomUUID().toString(),
    ): FluidNotification = FluidNotification(
      id, if (title == message) "" else title, message, inlineActions = listOf(action), source = source,
    )
  }
}

/** Esito UI, distinto dalla consegna: non autorizza ne' programma transazioni dell'app. */
sealed interface FluidNotificationResult {
  /** Il callback dell'azione e' stato accettato una volta sola. */
  data class ActionPerformed(val label: String) : FluidNotificationResult
  /** Chiusura esplicita o rimozione di un host dopo la presentazione. */
  data object Dismissed : FluidNotificationResult
  /** Budget di lettura terminato, indipendente dalle scadenze delle operazioni. */
  data object TimedOut : FluidNotificationResult
  /** Una richiesta piu' recente dello stesso gruppo ha preso il posto di questa. */
  data object Replaced : FluidNotificationResult
  /** ID o messaggio vuoto. */
  data object Rejected : FluidNotificationResult
}

/** A durable producer acknowledges only after the card has been genuinely presented. */
enum class FluidNotificationDelivery {
  Presented,
  Rejected,
}

private enum class FluidNotificationRequestCompletion {
  Presented,
  Rejected,
}

private class FluidNotificationRequest(
  var notification: FluidNotification,
  val source: FluidNotificationSource?,
) {
  val result = CompletableDeferred<FluidNotificationResult>()
  val replaced = CompletableDeferred<Unit>()
  val presented = CompletableDeferred<Unit>()
  val exitCompleted = CompletableDeferred<Unit>()
  val completion = CompletableDeferred<FluidNotificationRequestCompletion>()
}

private sealed interface FluidNotificationTimerEvent {
  data class Dismissed(val id: String) : FluidNotificationTimerEvent
  data class HostActivityChanged(val isActive: Boolean) : FluidNotificationTimerEvent
  data object HoldChanged : FluidNotificationTimerEvent
  data object TimedOut : FluidNotificationTimerEvent
}

/**
 * Il minimo che resta alla card quando la lasci andare.
 *
 * Un dito che ha tenuto ferma la card per quattro secondi di sei non deve vederla sparire due
 * secondi dopo averla mollata, e uno che l'ha toccata all'ultimo istante non deve vederla sparire
 * sotto il dito: dopo un tocco c'e' sempre il tempo di accorgersi che e' ancora li'.
 */
internal const val NotificationResumeFloorMillis = 1_500L

/** Quanto conta ancora il tempo di lettura dopo un rilascio: quello che restava, mai meno del minimo. */
internal fun fluidNotificationResumeMillis(remainingMillis: Long): Long =
  remainingMillis.coerceAtLeast(NotificationResumeFloorMillis)

@Immutable
internal data class FluidNotificationPresentation(
  val notification: FluidNotification? = null,
  val visible: Boolean = false,
  val source: FluidNotificationSource? = null,
  /** F8.106 · In basso: deciso all'entrata in scena ([fluidNotificationAtBottom]) e tenuto fino all'uscita. */
  val atBottom: Boolean = false,
)

/**
 * A small FIFO for transient, app-wide messages.
 *
 * [FluidNotification.replaceGroup] opts into replacement within one group. Calls and updates belong
 * to the UI thread; the mutex serializes suspended producers, not arbitrary background UI writes.
 *
 * IDs are deduplicated while queued or visible. This matters for repository events: several screens
 * can observe the same sync completion, but the person should only ever see one notice for it.
 */
@Stable
class FluidNotificationHostState internal constructor() {
  private val requests = Channel<FluidNotificationRequest>(Channel.UNLIMITED)
  private val dismissals = Channel<String>(Channel.CONFLATED)
  private val pendingRequests = mutableMapOf<String, FluidNotificationRequest>()
  private val queueMutex = Mutex()
  private val runnerMutex = Mutex()
  private val hostActivityChanges = Channel<Boolean>(Channel.CONFLATED)
  private val holdChanges = Channel<Unit>(Channel.CONFLATED)
  @Volatile private var isHostActive = false

  // Le due cose che fermano il conto: un dito sulla card, o la card aperta. `releases` conta i
  // rilasci invece di ricordare un booleano: un tocco piu' breve di un giro del timer sparirebbe
  // fra due letture, e il minimo concesso dopo il rilascio andrebbe perso con lui.
  @Volatile private var isTouched = false
  @Volatile private var isExpanded = false
  // F8.120 · La card in basso aspetta il suo posto (la tastiera non le lascia spazio nemmeno compatta): non si vede, e il
  // suo tempo non scorre. Quando torna, riparte come dopo un rilascio, mai da meno del minimo.
  @Volatile private var isWaiting = false
  @Volatile private var releases = 0
  private var retryFirst: FluidNotificationRequest? = null
  private var currentRequest: FluidNotificationRequest? = null

  internal var presentation by mutableStateOf(FluidNotificationPresentation())
    private set

  internal val currentNotification: FluidNotification?
    get() = presentation.notification.takeIf { presentation.visible }

  // R39 · MG-23 · L'id della scheda che un host attivo ha disegnato davvero ([markPresented]); azzerato a ogni giro.
  private var presentedId by mutableStateOf<String?>(null)

  /**
   * R39 · MG-23 (MyCloud Gallery) · Un avviso è **a schermo** adesso: una scheda disegnata da un host attivo (quella che
   * [show] conta come presentata), dal primo fotogramma fino a quando comincia a uscire (chiusa, scaduta, sostituita).
   * Non lo è una scheda in coda, né una in scena che nessuno ha ancora visto (la finestra senza fuoco), né una che sta
   * uscendo. Con la finestra che perde il fuoco dopo la comparsa resta vero: la scheda è ancora in scena e il suo tempo
   * di lettura è fermo.
   *
   * Si legge da Compose come uno stato (chi lo legge si ricompone quando cambia), così l'app non tiene una copia sua:
   *
   * ```kotlin
   * val noticeOnScreen = LocalFluidNotificationHostState.current?.isOnScreen == true
   * ```
   */
  val isOnScreen: Boolean
    get() {
      val id = presentedId ?: return false
      return presentation.visible && presentation.notification?.id == id
    }

  // F8.106 · Quello che sta in basso (la pillola delle schede col mini player, la barra in basso, una capsula, il campo di
  // ricerca in basso) e la colonna del contenuto, nelle coordinate della finestra. Lo dicono i pezzi stessi
  // ([fluidNotificationAvoidance]), perché l'host sta alla radice e non li vede; la card in basso li legge in layout.
  private val areas = mutableStateMapOf<Any, FluidNotificationArea>()

  internal val reportedAreas: Collection<FluidNotificationArea> get() = areas.values

  internal fun reportArea(key: Any, area: FluidNotificationArea) {
    if (areas[key] != area) areas[key] = area
  }

  internal fun forgetArea(key: Any) {
    areas.remove(key)
  }

  /**
   * Suspends until this ID is actually laid out by an active host. Concurrent calls for the same ID
   * await the same delivery instead of duplicating the banner. A host lifecycle interruption
   * transparently re-enqueues an unpresented request.
   */
  suspend fun show(notification: FluidNotification): FluidNotificationDelivery {
    val request = enqueue(notification) ?: return FluidNotificationDelivery.Rejected
    return when (request.completion.await()) {
      FluidNotificationRequestCompletion.Presented -> FluidNotificationDelivery.Presented
      else -> FluidNotificationDelivery.Rejected
    }
  }

  /** Attende l'esito condiviso dagli osservatori dello stesso ID. Cancellare l'attesa non ritira la card. */
  suspend fun showForResult(notification: FluidNotification): FluidNotificationResult =
    enqueue(notification)?.result?.await() ?: FluidNotificationResult.Rejected

  private suspend fun enqueue(notification: FluidNotification): FluidNotificationRequest? {
    if (notification.id.isBlank() || notification.message.isBlank()) return null
    // Prima di sospendere: dopo la pubblicazione il chiamante può togliere il compositore.
    val source = notification.source?.let(FluidNotificationSource::capture)
    return queueMutex.withLock {
      // FY-75: una richiesta ritirata con [cancel] e rimasta nella mappa (il lucchetto era preso) non conta più.
      pendingRequests[notification.id]?.takeUnless { it.replaced.isCompleted }?.let { return@withLock it }
      val request = FluidNotificationRequest(notification, source)
      val group = notification.replaceGroup
      val replacesCurrent = group != null && currentRequest?.notification?.replaceGroup == group
      if (group != null) {
        pendingRequests.values.filter { it.notification.replaceGroup == group }.forEach {
          it.result.complete(FluidNotificationResult.Replaced)
          it.completion.complete(FluidNotificationRequestCompletion.Rejected)
          it.replaced.complete(Unit)
          pendingRequests.remove(it.notification.id)
        }
      }
      pendingRequests[notification.id] = request
      if (replacesCurrent) {
        // Il successore precede gli altri gruppi e non aspetta la vecchia animazione di uscita.
        retryFirst = request
      } else {
        requests.trySend(request).getOrThrow()
      }
      request
    }
  }

  /**
   * Aggiorna solo la card visibile con lo stesso ID/gruppo, senza riavviare il budget di lettura.
   * Un nuovo durationMillis non modifica il timeout gia' avviato.
   * L'app rimuove qui le azioni scadute e rivalida la propria transazione anche nel callback.
   * Va chiamato sul thread UI, come gli altri mutatori dello stato di presentazione.
   */
  fun updateCurrent(notification: FluidNotification): Boolean {
    val request = currentRequest ?: return false
    if (!presentation.visible || request.result.isCompleted || notification.message.isBlank() ||
      request.notification.id != notification.id || request.notification.replaceGroup != notification.replaceGroup) return false
    request.notification = notification
    presentation = presentation.copy(notification = notification)
    return true
  }

  internal fun performAction(id: String, action: FluidNotificationAction) {
    val request = currentRequest ?: return
    if (!presentation.visible || request.notification.id != id ||
      (request.notification.actions + request.notification.inlineActions).none { it === action }) return
    if (request.result.complete(FluidNotificationResult.ActionPerformed(action.label))) action.onClick()
  }

  /** Called by the composed card after it has a real layout, not merely after being queued. */
  internal fun markPresented(id: String) {
    val request = currentRequest
    if (isHostActive && presentation.visible && request?.notification?.id == id) {
      request.presented.complete(Unit)
      request.completion.complete(FluidNotificationRequestCompletion.Presented)
      // MG-23: una scheda già chiusa (ritirata prima del primo fotogramma, FY-75) non diventa «a schermo».
      if (!request.result.isCompleted && presentedId != id) presentedId = id
    }
  }

  /** The host is active only while its lifecycle is resumed and its window owns focus. */
  internal fun setHostActive(isActive: Boolean) {
    if (isHostActive == isActive) return
    isHostActive = isActive
    hostActivityChanges.trySend(isActive)
  }

  /** Completes the FIFO hand-off only after AnimatedVisibility has actually settled off-screen. */
  internal fun markExitCompleted(id: String) {
    val request = currentRequest
    if (!presentation.visible && request?.notification?.id == id) {
      request.exitCompleted.complete(Unit)
    }
  }

  fun dismissCurrent() {
    currentNotification?.id?.let(dismissals::trySend)
  }

  /**
   * R39 · FY-75 (Fluidify) · Ritira la scheda [id]: un avviso diventato falso prima che tocchi a lui («Sessione
   * scaduta», e la sessione è già rientrata) non deve lampeggiare.
   *
   * - **Non ancora comparsa** (in coda, o in scena ma non ancora disegnata da un host attivo): esce dalla coda e non si
   *   vede mai. Chi l'aspettava con [show] riceve [FluidNotificationDelivery.Rejected] (non è stata presentata), chi con
   *   [showForResult] riceve [FluidNotificationResult.Dismissed]. Lo stesso [id] si può pubblicare di nuovo: è una scheda
   *   nuova.
   * - **A schermo**: come [dismissCurrent], con l'uscita di sempre.
   *
   * Risponde `false` se non c'era niente da ritirare: un id sconosciuto, o una scheda che sta già uscendo. Va chiamato
   * sul thread UI, come gli altri mutatori dello stato.
   */
  fun cancel(id: String): Boolean {
    val current = currentRequest
    if (current != null && current.notification.id == id) {
      if (current.result.isCompleted) return false
      if (current.presented.isCompleted) {
        dismissals.trySend(id)
      } else {
        // In scena ma mai disegnata: si chiude senza farla vedere. Prima la consegna (non presentata), poi l'esito.
        current.completion.complete(FluidNotificationRequestCompletion.Rejected)
        current.result.complete(FluidNotificationResult.Dismissed)
      }
      return true
    }
    // Il lucchetto serializza i produttori sospesi; sul thread UI è libero (nessuna sospensione dentro i suoi blocchi).
    // Se non lo fosse, la richiesta si segna comunque come sostituita: la coda la salta e `enqueue` non la riusa.
    val locked = queueMutex.tryLock()
    try {
      val pending = pendingRequests[id]?.takeUnless { it.replaced.isCompleted } ?: return false
      pending.completion.complete(FluidNotificationRequestCompletion.Rejected)
      pending.result.complete(FluidNotificationResult.Dismissed)
      pending.replaced.complete(Unit)
      if (locked) {
        pendingRequests.remove(id)
        if (retryFirst === pending) retryFirst = null
      }
      return true
    } finally {
      if (locked) queueMutex.unlock()
    }
  }

  /**
   * Un dito e' sulla card (o ne e' appena sceso). Finche' c'e' il tempo di lettura non scorre; al
   * rilascio riparte da quello che restava, ma non da meno di [NotificationResumeFloorMillis].
   * Una notifica che non e' piu' quella in scena non ascolta: il dito era sulla precedente.
   */
  internal fun setTouched(id: String, touched: Boolean) {
    if (currentRequest?.notification?.id != id || isTouched == touched) return
    isTouched = touched
    if (!touched) releases++
    holdChanges.trySend(Unit)
  }

  /**
   * La card e' stata aperta tirandola in giu': da qui non scade piu', resta finche' qualcuno la
   * chiude, tocca un'azione o la lancia via. Chi l'ha aperta ha deciso di leggerla, e un conto
   * alla rovescia sopra un testo lungo la porterebbe via a meta' riga.
   */
  internal fun setExpanded(id: String, expanded: Boolean) {
    if (currentRequest?.notification?.id != id || isExpanded == expanded) return
    isExpanded = expanded
    holdChanges.trySend(Unit)
  }

  /**
   * F8.120 · La card in basso aspetta un posto ([FluidNotificationForm.Waiting]): lo dice il layout dell'host, a ogni
   * cambio. Finché aspetta il tempo di lettura non scorre; quando ha di nuovo un posto riparte da quello che restava, non da
   * meno di [NotificationResumeFloorMillis]. Una card che non è più quella in scena non ascolta.
   */
  internal fun setWaiting(id: String, waiting: Boolean) {
    if (currentRequest?.notification?.id != id || isWaiting == waiting) return
    isWaiting = waiting
    if (!waiting) releases++
    holdChanges.trySend(Unit)
  }

  internal suspend fun runQueue(
    recommendedTimeout: (FluidNotification) -> Long,
    monotonicTimeMillis: () -> Long = { System.nanoTime() / 1_000_000L },
  ) {
    // A state must never have two consumers: apart from corrupting currentRequest, two collectors
    // could let B overtake an interrupted A. The second host waits until the first has fully left.
    runnerMutex.lock()
    try {
      while (true) {
        val request = queueMutex.withLock {
          retryFirst?.also { retryFirst = null }
        } ?: requests.receive()
        if (request.replaced.isCompleted) {
          // FY-75: una richiesta ritirata mentre il lucchetto era preso è rimasta nella mappa; qui se ne va.
          queueMutex.withLock {
            val id = request.notification.id
            if (pendingRequests[id] === request) pendingRequests.remove(id)
          }
          continue
        }
        runRequest(request, recommendedTimeout, monotonicTimeMillis)
      }
    } finally {
      runnerMutex.unlock()
    }
  }

  private suspend fun runRequest(
    request: FluidNotificationRequest,
    recommendedTimeout: (FluidNotification) -> Long,
    monotonicTimeMillis: () -> Long,
  ) {
    val notification = request.notification
    try {
      currentRequest = request
      // MG-23: un giro nuovo non è a schermo finché l'host non lo disegna, anche con lo stesso id di prima.
      presentedId = null
      // Il dito e l'apertura sono della card che c'era: la nuova parte da ferma. L'attesa di un posto la dice il layout.
      isTouched = false
      isExpanded = false
      isWaiting = false
      // Payload and visibility change atomically, so the previous FIFO item cannot re-enter for
      // a frame while a LaunchedEffect catches up with the new notification.
      presentation = FluidNotificationPresentation(
        notification = notification, visible = true, source = request.source,
        atBottom = fluidNotificationAtBottom(notification),
      )
      // markPresented is accepted only when the card has layout, the lifecycle is RESUMED and the
      // window owns focus. The reading budget below is then counted only during the same state.
      coroutineScope {
        val lifetime = launch {
          select<Unit> {
            request.presented.onAwait { }
            request.result.onAwait { }
          }
          if (!request.result.isCompleted) {
            val timeout = recommendedTimeout(request.notification).coerceAtLeast(NotificationResumeFloorMillis)
            val timer = async { awaitDismissalOrActiveTimeout(notification.id, timeout, monotonicTimeMillis) }
            try {
              select<Unit> {
                request.result.onAwait { }
                timer.onAwait { request.result.complete(it) }
              }
            } finally { timer.cancel() }
          }
          if (!request.replaced.isCompleted) {
            presentation = presentation.copy(visible = false)
            request.exitCompleted.await()
          }
        }
        try {
          select<Unit> {
            lifetime.onJoin { }
            request.replaced.onAwait { }
          }
        } finally { lifetime.cancel() }
      }
    } finally {
      if (currentRequest === request) currentRequest = null
      isTouched = false
      isExpanded = false
      isWaiting = false
      if (!request.replaced.isCompleted && presentation.notification?.id == notification.id) {
        presentation = FluidNotificationPresentation(notification = notification, visible = false, atBottom = presentation.atBottom)
      }
      withContext(NonCancellable) {
        queueMutex.withLock {
          if (!request.completion.isCompleted && !request.result.isCompleted) {
            // The current, unpresented item must stay ahead of items already in the channel.
            retryFirst = request
          } else if (pendingRequests[notification.id] === request) {
            pendingRequests.remove(notification.id)
            request.result.complete(FluidNotificationResult.Dismissed)
            request.completion.complete(FluidNotificationRequestCompletion.Rejected)
          }
        }
      }
    }
  }

  private suspend fun awaitDismissalOrActiveTimeout(
    notificationId: String,
    timeoutMillis: Long,
    monotonicTimeMillis: () -> Long,
  ): FluidNotificationResult {
    var remainingMillis = timeoutMillis
    var seenReleases = releases
    while (true) {
      // Il tempo finito vale anche se la finestra ha perso il fuoco proprio ora: non si aspetta di
      // riaverlo per dirlo. Una card tenuta o aperta, invece, non e' mai "finita".
      if (remainingMillis <= 0L && !isTouched && !isExpanded && !isWaiting) return FluidNotificationResult.TimedOut
      while (!isHostActive) {
        hostActivityChanges.receive()
      }

      // Il conto scorre solo a card libera e chiusa. Con un dito sopra, o aperta, si aspetta e
      // basta: un evento (rilascio, chiusura, cambio di finestra) e' l'unica cosa che sveglia.
      val counting = !isTouched && !isExpanded && !isWaiting

      val activeStartedAt = monotonicTimeMillis()
      val event = awaitTimerEvent(if (counting) remainingMillis else null)
      if (counting) {
        val activeElapsed = (monotonicTimeMillis() - activeStartedAt)
          .coerceIn(0L, remainingMillis)
        remainingMillis -= activeElapsed
      }
      if (releases != seenReleases) {
        seenReleases = releases
        remainingMillis = fluidNotificationResumeMillis(remainingMillis)
      }

      when (event) {
        is FluidNotificationTimerEvent.Dismissed -> if (event.id == notificationId) return FluidNotificationResult.Dismissed
        is FluidNotificationTimerEvent.HostActivityChanged -> Unit
        FluidNotificationTimerEvent.HoldChanged -> Unit
        FluidNotificationTimerEvent.TimedOut -> return FluidNotificationResult.TimedOut
      }
    }
  }

  /** [remainingMillis] nullo = nessuna scadenza: si aspetta solo un evento. */
  private suspend fun awaitTimerEvent(remainingMillis: Long?): FluidNotificationTimerEvent =
    coroutineScope {
      val timeout = remainingMillis?.let { millis ->
        async {
          delay(millis)
          FluidNotificationTimerEvent.TimedOut
        }
      }
      try {
        select {
          dismissals.onReceive(FluidNotificationTimerEvent::Dismissed)
          hostActivityChanges.onReceive(FluidNotificationTimerEvent::HostActivityChanged)
          holdChanges.onReceive { FluidNotificationTimerEvent.HoldChanged }
          if (timeout != null) timeout.onAwait { it }
        }
      } finally {
        timeout?.cancel()
      }
    }
}

@Composable
fun rememberFluidNotificationHostState(): FluidNotificationHostState =
  remember { FluidNotificationHostState() }

/** Lets any feature publish into the single root host without owning or duplicating its UI. */
val LocalFluidNotificationHostState: ProvidableCompositionLocal<FluidNotificationHostState?> =
  staticCompositionLocalOf { null }

/**
 * A top-of-app notice inspired by iOS banners, hosted outside navigation content.
 *
 * F8.106 · Un avviso con un'azione in linea («Archiviata · Annulla») sta invece in basso, vicino al pollice, sopra la
 * tab bar, le barre in basso, la capsula e la tastiera ([FluidNotificationPlacement]); il [modifier] resta quello di
 * sempre (`Modifier.align(Alignment.TopCenter)`).
 *
 * La card si tocca (2.12.0): con un dito sopra il tempo di lettura si ferma, tirata in giu' si apre
 * (testo intero e azioni, senza scadenza), spinta o lanciata in su se ne va. Da TalkBack le stesse
 * cose sono le azioni "Espandi" e "Chiudi". Il dettaglio sta in `FluidNotificationDragState`.
 */
@Composable
fun FluidNotificationHost(
  state: FluidNotificationHostState,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
) {
  val accessibilityManager by rememberUpdatedState(LocalAccessibilityManager.current)
  val lifecycleOwner = LocalLifecycleOwner.current
  val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
  val isWindowFocused = LocalWindowInfo.current.isWindowFocused
  val isHostActive = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && isWindowFocused
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val presentation = state.presentation
  val sourced = presentation.source != null
  val visibilityState = remember(state, sourced) { MutableTransitionState(false) }
  var laidOutNotificationId by remember(state) { mutableStateOf<String?>(null) }
  // La card lanciata via se ne e' gia' andata, dissolvendosi: la sua uscita di ordinanza sarebbe
  // una scena vuota che tiene in coda la notifica dopo.
  var thrownNotificationId by remember(state) { mutableStateOf<String?>(null) }

  DisposableEffect(state, isHostActive) {
    state.setHostActive(isHostActive)
    onDispose {
      if (isHostActive) state.setHostActive(false)
    }
  }

  LaunchedEffect(
    state,
    isHostActive,
    presentation.notification?.id,
    presentation.visible,
    laidOutNotificationId,
    sourced,
  ) {
    val notificationId = presentation.notification?.id
    if (!sourced && isHostActive && presentation.visible && laidOutNotificationId == notificationId) {
      notificationId?.let(state::markPresented)
    }
    if (!presentation.visible) laidOutNotificationId = null
  }

  LaunchedEffect(visibilityState, presentation.visible) {
    if (presentation.visible) thrownNotificationId = null
    visibilityState.targetState = !sourced && presentation.visible
  }

  LaunchedEffect(
    presentation.notification?.id,
    presentation.visible,
    visibilityState.currentState,
    visibilityState.targetState,
    visibilityState.isIdle,
    sourced,
  ) {
    val notificationId = presentation.notification?.id
    if (
      !sourced && notificationId != null &&
      !presentation.visible &&
      visibilityState.isIdle &&
      !visibilityState.currentState &&
      !visibilityState.targetState
    ) {
      state.markExitCompleted(notificationId)
    }
  }

  LaunchedEffect(state) {
    state.runQueue(
      recommendedTimeout = { notification ->
        accessibilityManager?.calculateRecommendedTimeoutMillis(
          originalTimeoutMillis = notification.durationMillis,
          containsIcons = true,
          containsText = true,
          containsControls = true,
        ) ?: notification.durationMillis
      },
    )
  }

  // Il colore del testo sulla card (3.0.1): la card lo dice gia' (`contentColor`), l'host lo dice per
  // tutto il resto che ci finisce sopra, fuori da una `Surface`.
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    val source = presentation.source
    val notification = presentation.notification
    if (source != null && notification != null) {
      key(source) {
        FluidNotificationSourceCard(
          source = source,
          notification = notification,
          visible = presentation.visible,
          hostActive = isHostActive,
          backdrop = backdrop,
          modifier = modifier,
          onPresented = { state.markPresented(notification.id) },
          onExit = { state.markExitCompleted(notification.id) },
          onDismiss = { if (state.currentNotification?.id == notification.id) state.dismissCurrent() },
          onAction = { state.performAction(notification.id, it) },
          onTouchChanged = { state.setTouched(notification.id, it) },
          onExpandedChanged = { state.setExpanded(notification.id, it) },
        )
      }
      return@CompositionLocalProvider
    }
    // F8.106 (D-90): la card con un'azione in linea sta in basso, vicino al pollice, sopra quello che c'è già
    // ([fluidNotificationBottomArea]); entra ed esce dal basso. Entrambe le card rispettano la colonna del contenuto.
    val atBottom = presentation.atBottom
    val bottomTravelPx = with(LocalDensity.current) { NotificationAvoidGap.roundToPx() - 1 }.coerceAtLeast(0)
    // F8.120 · La forma della card in basso (piena o compatta su una riga), decisa dal posto che resta sopra la tastiera.
    val bottomForm = remember(state) { FluidNotificationBottomForm() }
    // Il layout chiede la forma con un flusso (la misura non scrive stati); qui diventa lo stato che la card compone.
    LaunchedEffect(bottomForm) { bottomForm.wanted.collect { bottomForm.compact = it } }
    val compactWanted = atBottom && bottomForm.compact
    // R39 · M-171: una conferma in alto si posa sotto la riga dei tasti della barra (quella di `FluidScreen`, più la fascia
    // della capsula delle schede in alto se l'host ci sta dentro), non sopra Indietro e le azioni.
    val clearsTopBar = !atBottom && presentation.notification?.let(::fluidNotificationClearsTopBar) == true
    val topBarRow = FluidScreenDefaults.ControlRowHeight + LocalFluidTopChromeBand.current
    Box(
      modifier = if (atBottom) {
        modifier.fluidNotificationBottomArea(state, bottomForm)
      } else {
        modifier.fluidNotificationTopArea(state)
          .then(if (clearsTopBar) Modifier.padding(top = topBarRow) else Modifier)
      },
      contentAlignment = if (atBottom) Alignment.BottomCenter else Alignment.TopCenter,
    ) {
      // Lanciata via, la card se ne va col dito: niente uscita.
      val exitNone = reducedMotion ||
        thrownNotificationId != null && thrownNotificationId == presentation.notification?.id
      // Il verso del viaggio: dall'alto per la card in cima, dal basso per quella in fondo (la regola «ciò che sta in basso
      // entra ed esce dal basso»).
      // In basso il margine è anche lo spazio disponibile per il viaggio, sopra i controlli o il campo con il fuoco.
      // Lasciamo un pixel per l'arrotondamento della posizione del fondo.
      fun travel(height: Int, divisor: Int): Int =
        if (atBottom) minOf(height / divisor, bottomTravelPx) else -height / divisor
      val enterFade = if (backdrop == null) {
        fadeIn(animationSpec = FluidMotion.fadeIn(NotificationEnterMillis))
      } else {
        EnterTransition.None
      }
      AnimatedVisibility(
        visibleState = visibilityState,
        // Lo spostamento sta su un layer *fuori* dal vetro (il vetro lo vede come una pagina che scorre). La
        // crescita no: fino alla 4.0 era uno `scaleIn` da 0,97, cioe' un layer scalato **antenato del vetro**, che
        // rifrange cio' che non c'e' piu' (`ref/regole.md`, «un ingresso non scala un vetro»). Ora e' la sagoma a
        // nascere piu' piccola e a crescere ([fluidNotificationShapeScale] qui sotto), con la stessa molla.
        enter = if (reducedMotion) EnterTransition.None else slideInVertically(
          initialOffsetY = { travel(it, 3) },
          animationSpec = FluidMotion.intOffset(
            dampingRatio = FluidMotion.DampingChrome,
            stiffness = FluidMotion.ResponseSnappy,
          ),
        ) + enterFade,
        exit = if (exitNone) {
          ExitTransition.None
        } else {
          val slide = slideOutVertically(
            targetOffsetY = { travel(it, 4) },
            animationSpec = FluidMotion.intOffset(
              dampingRatio = FluidMotion.DampingChrome,
              stiffness = FluidMotion.ResponseSnappy,
            ),
          )
          if (backdrop == null) slide + fadeOut(animationSpec = FluidMotion.fadeOut(NotificationExitMillis)) else slide
        },
      ) {
        // La taglia della sagoma: 0,97 all'arrivo e 0,985 all'uscita, ancorata in alto al centro, con la molla che
        // aveva la scala (`snappy`). Letta nel layout della card, mai nella composizione: la molla non ricompone.
        val shapeScale = transition.animateFloat(
          transitionSpec = { FluidMotion.snappy() },
          label = "notification shape",
        ) { state ->
          fluidNotificationShapeScale(state, reducedMotion = reducedMotion, exitNone = exitNone)
        }
        // F8.131 · Il vetro copre la pagina per tutta la dissolvenza del contenuto. A riposo non c'è un layer in più.
        val moving = transition.currentState != EnterExitState.Visible || transition.targetState != EnterExitState.Visible
        val contentAlpha = if (backdrop != null && !reducedMotion && moving) {
          transition.animateFloat(
            transitionSpec = {
              when {
                targetState == EnterExitState.Visible -> FluidMotion.fadeIn(NotificationEnterMillis)
                exitNone -> snap()
                else -> FluidMotion.fadeOut(NotificationExitMillis)
              }
            },
            label = "notification content opacity",
          ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        } else {
          null
        }
        presentation.notification?.let { notification ->
          FluidNotificationCard(
            notification = notification,
            shapeScale = { shapeScale.value },
            visibilityAlpha = contentAlpha,
            dismissing = !presentation.visible,
            atBottom = atBottom,
            bottomForm = if (atBottom) bottomForm else null,
            compactWanted = compactWanted,
            onDismiss = { if (state.currentNotification?.id == notification.id) state.dismissCurrent() },
            onAction = { state.performAction(notification.id, it) },
            backdrop = backdrop,
            onTouchChanged = { touched -> state.setTouched(notification.id, touched) },
            onExpandedChanged = { expanded -> state.setExpanded(notification.id, expanded) },
            onThrown = { thrownNotificationId = notification.id },
            modifier = Modifier.onGloballyPositioned {
              if (
                state.presentation.visible &&
                state.presentation.notification?.id == notification.id
              ) {
                laidOutNotificationId = notification.id
              }
            },
          )
        }
      }
    }
  }
}

@Immutable
internal data class FluidNotificationIconColors(
  val container: Color,
  val content: Color,
)

internal fun fluidNotificationIconColors(
  tone: FluidNotificationTone,
  colorScheme: ColorScheme,
): FluidNotificationIconColors = when (tone) {
  FluidNotificationTone.Info -> FluidNotificationIconColors(
    container = colorScheme.primary,
    content = colorScheme.onPrimary,
  )
  FluidNotificationTone.Success -> Color(0xFF28A745).let { accent ->
    FluidNotificationIconColors(accent, highestContrastNotificationContent(accent))
  }
  FluidNotificationTone.Warning -> Color(0xFFFF9500).let { accent ->
    FluidNotificationIconColors(accent, highestContrastNotificationContent(accent))
  }
  FluidNotificationTone.Error -> FluidNotificationIconColors(
    container = colorScheme.error,
    content = colorScheme.onError,
  )
}

// -------------------------------------------------------------------------------------------------
// Il dito sulla card (2.12.0)
// -------------------------------------------------------------------------------------------------
//
// Una notifica in-app e' un oggetto che si tocca: la prima cosa che uno fa con un banner e' metterci
// un dito sopra. Fino alla 2.11.0 quel dito non cambiava niente — il conto alla rovescia correva
// sotto di lui e la card se ne andava mentre la si leggeva. Adesso:
//
//  * **un dito sopra ferma il conto**, e al rilascio riparte da quello che restava (mai da meno di
//    un secondo e mezzo): vive in `FluidNotificationHostState`;
//  * **tirata in giu'** la card segue il dito con resistenza (la curva elastica del resto
//    dell'engine) e si allunga un poco; rilasciata oltre 72 dp, o con una spinta verso il basso, si
//    apre — testo intero e azioni — e da aperta non scade piu';
//  * **spinta in su** segue il dito uno a uno (sta andando dove vuole andare); oltre 40 dp, o con
//    una spinta, viene lanciata via e la notifica si chiude;
//  * altrimenti torna dov'era con una molla senza rimbalzi.
//
// Le decisioni sono funzioni pure qui sotto, provate in `FluidNotificationGestureTest`: il dito si
// muove in dp e in dp/s, e un numero sbagliato si vede subito su un telefono e mai in una revisione.

/** Cosa fare quando il dito lascia la card. */
internal enum class FluidNotificationRelease {
  /** Aprirla: testo intero, azioni, niente scadenza. */
  Expand,

  /** Lanciarla via e chiudere la notifica. */
  Dismiss,

  /** Rimetterla dov'era. */
  SpringBack,
}

/** Quanto si tira in giu' (il dito, non la card) perche' un rilascio apra la card. */
internal const val NotificationExpandDistanceDp = 72f

/** Quanto si spinge in su perche' un rilascio lanci via la card. Meno dell'apertura: si butta con meno. */
internal const val NotificationDismissDistanceDp = 40f

/** Da qui un rilascio e' una spinta e conta piu' di dove sta la card. */
internal const val NotificationFlingVelocityDpPerSecond = 1_000f

/** Quanto corre almeno una card lanciata via, anche da un dito lento: deve avere dove andare mentre sfuma. */
internal const val NotificationThrowMinVelocityDpPerSecond = 900f

/**
 * L'asintoto della curva elastica in giu', in dp. Fisso e non ricavato dalla finestra come nel resto
 * dell'engine: qui ad essere tirata e' una card di 72 dp, e la corsa che le sta bene non cresce con
 * lo schermo. A 160 dp la card ha percorso circa 32 dp quando il dito ne ha fatti 72.
 */
internal const val NotificationPullDimensionDp = 160f

/** Di quanto si allunga la card per ogni px di spostamento: poco, e' un accenno di "c'e' altro". */
internal const val NotificationStretchFraction = 0.3f

/** Il tetto dell'allungamento: oltre non e' piu' un accenno, e' una card che cambia misura. */
internal const val NotificationStretchMaxDp = 14f

/**
 * Isteresi del tick aptico sulla soglia di apertura. Un dito fermo sulla soglia trema di un paio
 * di dp, e senza questo margine ogni tremito sarebbe un tick.
 */
internal const val NotificationTickHysteresisDp = 6f

/** La dissolvenza di una card lanciata via: abbastanza da vederla andare, non da farla indugiare. */
internal const val NotificationThrowFadeMillis = 200

/** La dissolvenza con le animazioni ridotte: c'e', ma non si nota. */
internal const val NotificationReducedFadeMillis = 100

/** Sotto questa opacita' il contenuto non si disegna affatto: vedi la seconda trappola in `regole.md`. */
internal const val NotificationGateAlpha = 0.004f

/**
 * Cosa succede al rilascio, dato dove sta il dito e quanto veloce va.
 *
 * @param travelDp quanto il dito ha percorso dal riposo, in dp; positivo e' verso il basso.
 * @param velocityDpPerSecond la velocita' al rilascio, in dp/s; positiva e' verso il basso.
 * @param expanded la card e' gia' aperta: tirarla ancora non la apre di nuovo, torna.
 *
 * Una spinta batte la distanza — e' quello che il dito stava dicendo un istante fa — con una
 * sola eccezione: chi aveva gia' passato la soglia di una parte e rilascia con una spinta
 * dall'altra sta ripensandoci, e la card torna. Lanciare via una notifica perche' si e' tirata in
 * giu' troppo e si e' tornati su di scatto sarebbe la peggiore delle sorprese.
 */
internal fun fluidNotificationRelease(
  travelDp: Float,
  velocityDpPerSecond: Float,
  expanded: Boolean = false,
): FluidNotificationRelease {
  val flungUp = velocityDpPerSecond <= -NotificationFlingVelocityDpPerSecond
  val flungDown = velocityDpPerSecond >= NotificationFlingVelocityDpPerSecond
  val open = if (expanded) FluidNotificationRelease.SpringBack else FluidNotificationRelease.Expand
  return when {
    flungUp && travelDp >= NotificationExpandDistanceDp -> FluidNotificationRelease.SpringBack
    flungDown && travelDp <= -NotificationDismissDistanceDp -> FluidNotificationRelease.SpringBack
    flungUp -> FluidNotificationRelease.Dismiss
    flungDown -> open
    travelDp <= -NotificationDismissDistanceDp -> FluidNotificationRelease.Dismiss
    travelDp >= NotificationExpandDistanceDp -> open
    else -> FluidNotificationRelease.SpringBack
  }
}

/**
 * Dove sta la card quando il dito e' [rawPx] dal riposo. In su e' uno a uno; in giu' passa per la
 * curva elastica di `FluidScrollPhysics`, la stessa dei bordi di ogni lista.
 */
internal fun fluidNotificationOffsetPx(rawPx: Float, dimensionPx: Float): Float =
  if (rawPx >= 0f) rubberBandTranslation(rawPx, dimensionPx) else rawPx

/** L'inverso: dov'e' il dito se la card sta a [offsetPx]. Serve a riprendere una card in volo. */
internal fun fluidNotificationRawPx(offsetPx: Float, dimensionPx: Float): Float =
  if (offsetPx >= 0f) {
    inverseRubberBandTranslation(offsetPx, dimensionPx).coerceAtMost(dimensionPx * 8f)
  } else {
    offsetPx
  }

/**
 * Quanto la card segue il dito, da 0 a 1, a [rawPx] di distanza. Serve a dare alla molla di ritorno
 * la velocita' *della card* e non quella del dito: in giu' le due differiscono per la resistenza, e
 * una molla che parte piu' veloce dell'oggetto che muove fa uno scatto al rilascio.
 */
internal fun fluidNotificationFollow(rawPx: Float, dimensionPx: Float): Float {
  if (rawPx < 0f) return 1f
  val c = OverscrollResistance
  val d = dimensionPx.coerceAtLeast(1f)
  val denominator = d + c * rawPx
  return d * d * c / (denominator * denominator)
}

/**
 * La velocita' con cui la molla di ritorno parte, data quella della card al rilascio.
 *
 * Verso il riposo non puo' essere qualunque. Una molla critica arriva a zero senza oltrepassarlo
 * solo se parte con meno di `omega * distanza`; una card staccata a 10 dp con il dito che la
 * rimandava giu' a 1000 dp/s ne faceva 12 oltre il riposo, un rimbalzo di contenitore che nessuna
 * smorzatura "quasi critica" nasconde. La velocita' in eccesso la assorbe l'attrito del dito che
 * lascia. Allontanandosi dal riposo non serve limite: e' la molla stessa a frenare e riportare.
 */
internal fun fluidNotificationReturnVelocity(offsetPx: Float, cardVelocityPx: Float): Float {
  if (offsetPx == 0f || cardVelocityPx * offsetPx >= 0f) return cardVelocityPx
  val ceiling = NotificationSpringOmega * abs(offsetPx)
  return if (abs(cardVelocityPx) > ceiling) {
    -sign(offsetPx) * ceiling
  } else {
    cardVelocityPx
  }
}

/** La pulsazione della molla di ritorno: la rigidezza e' `omega^2`, con massa uno. */
private val NotificationSpringOmega: Float = sqrt(FluidMotion.ResponseSnappy)

/** Di quanto cresce la card in altezza, in px, quando e' [offsetPx] sotto il riposo. Zero se ridotto. */
internal fun fluidNotificationStretchPx(offsetPx: Float, density: Float, reducedMotion: Boolean): Float {
  if (reducedMotion || offsetPx <= 0f) return 0f
  return minOf(offsetPx * NotificationStretchFraction, NotificationStretchMaxDp * density)
}

/** Se l'apertura e' armata a [travelDp]: con isteresi, per non tremare sulla soglia. */
internal fun fluidNotificationArmed(wasArmed: Boolean, travelDp: Float): Boolean =
  if (wasArmed) {
    travelDp >= NotificationExpandDistanceDp - NotificationTickHysteresisDp
  } else {
    travelDp >= NotificationExpandDistanceDp
  }

/**
 * La molla del ritorno: quasi critica, e non per pigrizia.
 *
 * Una card e' un contenitore, e un contenitore che rimbalza dice "il layout e' sciolto". A 0.9 resta
 * l'ombra di un assestamento — la parte di sensazione fisica che serve — e l'oltrepasso, misurato in
 * `FluidNotificationGestureTest` per ogni rilascio che torna indietro, resta sotto il dp.
 */
internal fun notificationSpringBack(): SpringSpec<Float> =
  FluidMotion.pixels(FluidMotion.DampingStandard, FluidMotion.ResponseSnappy)

/**
 * Lo stato del dito su una card: dove sta, quanto e' opaca, se e' aperta.
 *
 * Tutto cio' che cambia durante il gesto e' letto nel layer, nel layout o nel disegno, mai nella
 * composizione: tirare una card non ricompone niente. La dissolvenza e lo spostamento stanno su un
 * `graphicsLayer` *fuori* dal vetro, e il vetro li vede come vede una pagina intera che scorre: la
 * card si muove, il fondale che campiona no.
 */
@Stable
internal class FluidNotificationDragState(private val scope: CoroutineScope) {

  /**
   * Spostamento verticale della card dal riposo, in px; positivo e' **via dal bordo** da cui la card e' entrata: verso il
   * basso per la card in alto, verso l'alto per quella in basso (F8.106). Lo spostamento a schermo e' [translationPx].
   */
  var offsetPx by mutableFloatStateOf(0f)
    private set

  /** F8.106 · 1 per la card in alto, -1 per quella in basso: il dito lavora nel verso «via dal bordo». */
  private var edgeSign = 1f

  /** Lo spostamento a schermo, in px (positivo verso il basso): [offsetPx] nel verso della card. Letto nel layer. */
  val translationPx: Float get() = offsetPx * edgeSign

  var alpha by mutableFloatStateOf(1f)
    private set

  var expanded by mutableStateOf(false)
    private set

  /** Lanciata via: da qui in poi la card non risponde piu' al dito. Non torna. */
  var thrown by mutableStateOf(false)
    private set

  val draggableState = DraggableState { delta -> onDelta(delta) }

  private var rawPx = 0f
  private var armed = false
  private var settle: Job? = null

  private var density = 1f
  private var reducedMotion = false
  private var haptics: FluidHaptics = NoOpFluidHaptics
  private var onDismiss: () -> Unit = {}
  private var onExpandedChanged: (Boolean) -> Unit = {}
  private var onThrown: () -> Unit = {}
  private var returnToSource: () -> Boolean = { false }

  private val dimensionPx: Float get() = NotificationPullDimensionDp * density

  /** Di quanto la card e' piu' alta del suo contenuto, mentre la si tira. Letto dal layout. */
  val stretchPx: Float get() = fluidNotificationStretchPx(offsetPx, density, reducedMotion)

  fun update(
    density: Float,
    haptics: FluidHaptics,
    reducedMotion: Boolean,
    onDismiss: () -> Unit,
    onExpandedChanged: (Boolean) -> Unit,
    onThrown: () -> Unit,
    returnToSource: () -> Boolean = { false },
    atBottom: Boolean = false,
  ) {
    this.edgeSign = if (atBottom) -1f else 1f
    this.density = density
    this.haptics = haptics
    this.reducedMotion = reducedMotion
    this.onDismiss = onDismiss
    this.onExpandedChanged = onExpandedChanged
    this.onThrown = onThrown
    this.returnToSource = returnToSource
  }

  /**
   * Il dito ha superato lo slop. Se la card stava ancora tornando la si riprende da dove e': il
   * dito ricomincia da li', non da un riposo che non ha ancora raggiunto.
   */
  fun onDragStarted() {
    if (thrown) return
    settle?.cancel()
    settle = null
    rawPx = fluidNotificationRawPx(offsetPx, dimensionPx)
    armed = !expanded && fluidNotificationArmed(false, rawPx / density)
  }

  fun onDelta(delta: Float) {
    if (thrown) return
    // In basso (F8.106) «via dal bordo» e' verso l'alto: tirata su la card si apre, spinta giu' se ne va.
    rawPx += delta * edgeSign
    offsetPx = fluidNotificationOffsetPx(rawPx, dimensionPx)
    if (expanded) return
    val nowArmed = fluidNotificationArmed(armed, rawPx / density)
    if (nowArmed != armed) {
      armed = nowArmed
      haptics.play(FluidHapticEvent.Tick)
    }
  }

  fun onDragStopped(screenVelocityPx: Float) {
    if (thrown) return
    val velocityPx = screenVelocityPx * edgeSign
    when (fluidNotificationRelease(rawPx / density, velocityPx / density, expanded)) {
      FluidNotificationRelease.Expand -> {
        expand()
        springBack(velocityPx)
      }
      FluidNotificationRelease.Dismiss -> throwAway(velocityPx)
      FluidNotificationRelease.SpringBack -> springBack(velocityPx)
    }
  }

  /** Apre la card: dal dito e da TalkBack ("Espandi"). Idempotente. */
  fun expand() {
    if (expanded || thrown) return
    expanded = true
    onExpandedChanged(true)
  }

  private fun springBack(fingerVelocityPx: Float) {
    settle?.cancel()
    val velocity = fluidNotificationReturnVelocity(
      offsetPx = offsetPx,
      cardVelocityPx = fingerVelocityPx * fluidNotificationFollow(rawPx, dimensionPx),
    )
    settle = scope.launch {
      animate(
        initialValue = offsetPx,
        targetValue = 0f,
        initialVelocity = velocity,
        animationSpec = notificationSpringBack(),
      ) { value, _ -> offsetPx = value }
      offsetPx = 0f
    }
  }

  /**
   * La card continua verso l'alto con la velocita' del rilascio mentre sfuma, e a dissolvenza finita
   * la notifica si chiude.
   *
   * Si muove e sfuma, non si rimpicciolisce: scalare il layer di un vetro scala anche il fondale
   * che campiona, e la pagina dietro sembrerebbe muoversi. E la chiusura aspetta che sia
   * invisibile: l'uscita di ordinanza della notifica (scorrimento, scala, dissolvenza) rigiocherebbe
   * il commiato su una card che e' gia' andata.
   */
  private fun throwAway(fingerVelocityPx: Float) {
    thrown = true
    settle?.cancel()
    haptics.play(FluidHapticEvent.Threshold)
    if (returnToSource()) {
      onDismiss()
      return
    }
    onThrown()
    val upwardPx = -maxOf(-fingerVelocityPx, NotificationThrowMinVelocityDpPerSecond * density)
    settle = scope.launch {
      if (reducedMotion) {
        animate(
          initialValue = alpha,
          targetValue = 0f,
          animationSpec = FluidMotion.fadeOut<Float>(NotificationReducedFadeMillis),
        ) { value, _ -> alpha = value }
      } else {
        coroutineScope {
          val flight = launch {
            animateDecay(
              initialValue = offsetPx,
              initialVelocity = upwardPx,
              animationSpec = FloatExponentialDecaySpec(),
            ) { value, _ -> offsetPx = value }
          }
          animate(
            initialValue = alpha,
            targetValue = 0f,
            animationSpec = FluidMotion.fadeOut<Float>(NotificationThrowFadeMillis),
          ) { value, _ -> alpha = value }
          flight.cancel()
        }
      }
      alpha = 0f
      onDismiss()
    }
  }
}

/**
 * Sa quando un dito e' sulla card, e non la tocca: il gesto resta di chi lo prende. Legge nel
 * passaggio Initial, prima di tutti, cosi' il conto si ferma anche se un tasto della card si
 * prende il tocco, e vede il rilascio anche quando il trascinamento ha consumato il gesto.
 */
@Composable
private fun Modifier.fluidNotificationTouch(onTouchChanged: (Boolean) -> Unit): Modifier {
  val current by rememberUpdatedState(onTouchChanged)
  return pointerInput(Unit) {
    awaitEachGesture {
      awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      current(true)
      try {
        do {
          val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.fastAny { it.pressed })
      } finally {
        current(false)
      }
    }
  }
}

/**
 * Allunga il contenuto di [extraPx] in fondo. E' il *layout* che cambia, non un layer: la card ha una
 * misura sua, il vetro la segue e ricampiona quello che ha dietro. Letto nella misura, quindi tirare
 * rimisura la card e basta, senza ricomporre.
 *
 * F8.106 · Con [atBottom] l'allungamento e' in cima: il contenuto resta attaccato al bordo da cui la card e' entrata,
 * come in alto, e la card cresce dalla parte del dito.
 */
private fun Modifier.fluidNotificationStretch(atBottom: Boolean = false, extraPx: () -> Float): Modifier =
  layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val extra = extraPx().toInt().coerceAtLeast(0)
    layout(placeable.width, placeable.height + extra) { placeable.place(0, if (atBottom) extra else 0) }
  }

// -------------------------------------------------------------------------------------------------
// La comparsa per geometria (4.0, F1B.5)
// -------------------------------------------------------------------------------------------------
//
// La card arriva un poco piu' bassa e cresce. Fino alla 4.0 lo faceva uno `scaleIn(0,97)` sull'
// `AnimatedVisibility`, cioe' un layer scalato sopra il vetro: il vetro della card campionava una
// pagina che il layer poi rimpiccioliva, e mentre cresceva il fondale "respirava" dentro di lei (la
// prima delle tre trappole del vetro in movimento, `ref/regole.md`). Adesso cresce la **sagoma**.
//
// Una misura sola (giro di correzione di F1B): la colonna della card dichiara, in ogni fotogramma, la
// sagoma di quel fotogramma, e vetro, `Surface`, ritaglio, ombra e materiale esportato la leggono dallo
// stesso nodo. La prima versione restringeva il nodo del vetro a 0,97 della **larghezza** e misurava il
// contenuto pieno: per un quarto dell'arrivo il contenuto sporgeva di mezzo 3% per lato (14-18 px sul
// tablet) proprio dove sta il tasto di chiusura, che campiona il materiale esportato dalla card, piu'
// stretto di lui; sul tablet erano il blocco tagliato a destra e i bordi impilati (S2, parte 2.3). Ora
// cresce **solo l'altezza**, ancorata in alto come il `transformOrigin` di prima: la larghezza e' sempre
// quella piena, il testo non va a capo in un altro punto, e cio' che avanza in basso (al piu' il 3%
// dell'altezza, dentro il margine di 12 dp) lo ritaglia la stessa sagoma.

/** La taglia della sagoma della card all'arrivo, in frazione della card intera: quella dello `scaleIn` di prima. */
internal const val NotificationEnterShapeScale: Float = 0.97f

/** La taglia della sagoma della card a fine uscita: quella dello `scaleOut` di prima. */
internal const val NotificationExitShapeScale: Float = 0.985f

/**
 * La taglia della sagoma in ogni stato della comparsa: piena a card visibile; piccola prima dell'arrivo e dopo
 * l'uscita, salvo che l'arrivo o l'uscita non ci siano (animazioni ridotte, card lanciata via).
 */
internal fun fluidNotificationShapeScale(state: EnterExitState, reducedMotion: Boolean, exitNone: Boolean): Float =
  when (state) {
    EnterExitState.Visible -> 1f
    EnterExitState.PreEnter -> if (reducedMotion) 1f else NotificationEnterShapeScale
    EnterExitState.PostExit -> if (exitNone) 1f else NotificationExitShapeScale
  }

/**
 * Un lato della sagoma a [scale] del lato pieno [fullPx], in pixel interi: mai piu' grande del pieno, mai
 * negativo. A scala uno (o non finita) e' il pieno, al pixel: la card a riposo non cambia di un pixel.
 */
internal fun fluidNotificationShapeSide(fullPx: Int, scale: Float): Int {
  if (fullPx <= 0) return fullPx.coerceAtLeast(0)
  if (!scale.isFinite() || scale >= 1f) return fullPx
  return (fullPx * scale.coerceAtLeast(0f) + 0.5f).toInt().coerceIn(0, fullPx)
}

/**
 * La misura della card in un fotogramma della comparsa: [width] x [height] e' la sagoma (vetro, `Surface`, ritaglio,
 * ombra, materiale esportato: un nodo solo), [contentWidth] x [contentHeight] il contenuto, posato in alto a sinistra.
 */
internal class NotificationShapeLayout(
  val width: Int,
  val height: Int,
  val contentWidth: Int,
  val contentHeight: Int,
)

/**
 * La regola della comparsa, pura: il contenuto misurato [width] x [contentHeight] alla sua misura; la sagoma larga
 * quanto lui e alta [scale] di lui ([fluidNotificationShapeSide]). Mai piu' larga ne' piu' alta del contenuto.
 */
internal fun fluidNotificationShapeLayout(width: Int, contentHeight: Int, scale: Float): NotificationShapeLayout =
  NotificationShapeLayout(
    width = width,
    height = fluidNotificationShapeSide(contentHeight, scale),
    contentWidth = width,
    contentHeight = contentHeight,
  )

/**
 * La sagoma della card nella comparsa ([fluidNotificationShapeLayout]): va sulla colonna dentro la `Surface`, che ne
 * prende la misura, e con lei il vetro, il ritaglio, l'ombra e il materiale esportato. Il contenuto resta della sua
 * misura; mentre la sagoma e' piu' bassa, cio' che avanza in fondo lo ritaglia [shape] alla misura della sagoma (un
 * layer letto in disegno, acceso solo durante la crescita: a riposo la colonna non ha un ritaglio in piu').
 */
private fun Modifier.fluidNotificationShape(shape: Shape, scale: () -> Float, atBottom: Boolean = false): Modifier =
  this
    .graphicsLayer {
      val growing = scale() < 1f
      clip = growing
      this.shape = shape
    }
    .layout { measurable, constraints ->
      val placeable = measurable.measure(constraints)
      val frame = fluidNotificationShapeLayout(placeable.width, placeable.height, scale())
      val height = constraints.constrainHeight(frame.height)
      // F8.106 · In basso la sagoma cresce dal bordo di sotto: il contenuto vi resta attaccato (l'«Annulla» si vede dal primo
      // fotogramma) e cio' che avanza in cima lo ritaglia la sagoma. In alto, com'era: ancorata in cima.
      layout(frame.width, height) { placeable.place(0, if (atBottom) height - placeable.height else 0) }
    }

/**
 * FY-57 · Vero mentre la tastiera (IME) sta salendo o scendendo: sia durante una corsa di piattaforma
 * (`imeSourceBottomPx != imeTargetBottomPx`), sia sul fotogramma di un salto netto (`imeBottomPx != previousImeBottomPx`).
 */
internal fun fluidNotificationImeMoving(
  imeBottomPx: Int,
  previousImeBottomPx: Int,
  imeSourceBottomPx: Int,
  imeTargetBottomPx: Int,
): Boolean = imeSourceBottomPx != imeTargetBottomPx || imeBottomPx != previousImeBottomPx

/**
 * FY-57 · Decide se [FluidNotificationCard] usa la molla lenta `animateContentSize` sulla variazione d'altezza:
 * durante la salita/discesa IME o il cambio automatico esteso<->compatto (`compactChanged && !expanded`),
 * l'altezza e la posizione si agganciano al fotogramma dell'IME senza rincorsa di ~0,5 s; quando l'IME e' fermo
 * (es. apertura manuale della card) l'animazione morbida resta preservata.
 */
internal fun fluidNotificationShouldAnimateSize(
  reducedMotion: Boolean,
  expanded: Boolean,
  compactChanged: Boolean,
  imeMoving: Boolean,
): Boolean = !reducedMotion && !imeMoving && !(compactChanged && !expanded)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FluidNotificationCard(
  notification: FluidNotification,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  shapeScale: () -> Float = { 1f },
  visibilityAlpha: State<Float>? = null,
  dismissing: Boolean = false,
  backdrop: GlassBackdropState? = null,
  onTouchChanged: (Boolean) -> Unit = {},
  onExpandedChanged: (Boolean) -> Unit = {},
  onThrown: () -> Unit = {},
  onAction: (FluidNotificationAction) -> Unit = {},
  flight: FluidNotificationFlightContent? = null,
  interactive: Boolean = true,
  /** F8.106 · La card sta in basso: il dito la apre tirandola su e la butta spingendola giu', e cresce verso l'alto. */
  atBottom: Boolean = false,
  /**
   * F8.120 · La forma decisa dall'host per la card in basso: compatta su una riga (testo, azioni in linea, ×) quando sopra
   * la tastiera c'è poco posto. La card ci scrive la sua altezza naturale. Null: sempre piena, com'era.
   */
  bottomForm: FluidNotificationBottomForm? = null,
  /** F8.120 · La forma compatta chiesta dall'host ([FluidNotificationBottomForm.compact]), con [bottomForm]. */
  compactWanted: Boolean = false,
) {
  val iconColors = fluidNotificationIconColors(notification.tone, MaterialTheme.colorScheme)
  // Le parole per TalkBack vengono dall'app (3.0.1): erano scritte qui in italiano.
  val labels = LocalFluidLabels.current
  val accent = iconColors.container
  val icon = when (notification.tone) {
    FluidNotificationTone.Info -> FluidIcons.Info
    FluidNotificationTone.Success -> FluidIcons.Filled.CheckCircle
    FluidNotificationTone.Warning -> FluidIcons.Warning
    FluidNotificationTone.Error -> FluidIcons.Error
  }
  val surface = fluidNotificationSurfaceColor(accent)

  val shape = FluidGlassRoundedShape(FluidNotificationRadius)
  // The card publishes its own material so the close button standing on it refracts the card and
  // not the page behind it — see LocalGlassBackdrop.
  val cardGlass = flight?.exports ?: rememberGlassBackdrop()
  // Senza fondo la card e' piena (4.0.0, F1A.13): col materiale nuovo pubblica il proprio colore e fa da
  // contenitore, cosi' la chiusura e le azioni stanno sulla card come su un pannello di vetro (la regola
  // dell'annidato, il verde della card) invece di campionare il fondo vuoto. Col vetro di prima, null: com'era.
  val panelGlass = if (backdrop == null && flight == null) rememberGlassOpaquePanel() else null
  val controlBackdrop = if (backdrop != null) {
    rememberCombinedGlassBackdrop(backdrop, cardGlass)
  } else {
    panelGlass
  }
  // F2.3b: la notifica possiede il suo testo e scurisce in continuo (un grande, `Modal`); il testo la segue.
  val notificationInk = flight?.ink ?: rememberGlassInk()
  val glassBackdrop = if (flight == null) backdrop else null
  val glassModifier = if (glassBackdrop != null) {
    Modifier.glassSurfaceInked(
      ink = notificationInk,
      state = glassBackdrop,
      tint = GlassDefaults.panelTint(),
      shape = shape,
      role = GlassRole.Modal,
      // Il pannello flottante di ogni altra cosa (popover, menu, foglio), con la sfocatura piu'
      // alta di chi arriva sopra una pagina nitida: nessuno scrim l'ha sfocata prima.
      optics = GlassDefaults.panelOptics(overSharpPage = true),
      exports = cardGlass,
    )
  } else {
    Modifier
  }

  val scope = rememberCoroutineScope()
  val haptics = rememberFluidHaptics()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val layoutDensity = LocalDensity.current
  val density = layoutDensity.density
  val imeBottomPx = WindowInsets.ime.getBottom(layoutDensity)
  val imeSourceBottomPx = WindowInsets.imeAnimationSource.getBottom(layoutDensity)
  val imeTargetBottomPx = WindowInsets.imeAnimationTarget.getBottom(layoutDensity)
  // Per notifica: un'altra card, un altro dito. Lo stato non passa da una all'altra.
  val drag = flight?.drag ?: remember(notification.id, scope) { FluidNotificationDragState(scope) }
  SideEffect {
    drag.update(
      density = density,
      haptics = haptics,
      reducedMotion = reducedMotion,
      onDismiss = onDismiss,
      onExpandedChanged = onExpandedChanged,
      onThrown = onThrown,
      returnToSource = flight?.returnToSource ?: { false },
      atBottom = atBottom,
    )
  }
  val expanded = drag.expanded
  val showActions = expanded && notification.actions.isNotEmpty()
  // F8.120 · Compatta su una riga solo una card in basso con un'azione in linea, chiusa: aperta a mano torna piena.
  val compact = bottomForm != null && compactWanted && !expanded && flight == null &&
    notification.inlineActions.isNotEmpty()
  // FY-57 · Rileva moto IME e cambio automatico esteso<->compatto per agganciare posizione/altezza al frame IME.
  var lastImeBottomPx by remember(notification.id) { mutableIntStateOf(imeBottomPx) }
  var lastCompact by remember(notification.id) { mutableStateOf(compact) }
  val imeMoving = fluidNotificationImeMoving(imeBottomPx, lastImeBottomPx, imeSourceBottomPx, imeTargetBottomPx)
  val compactChanged = compact != lastCompact
  SideEffect {
    lastImeBottomPx = imeBottomPx
    lastCompact = compact
  }
  val animateSize = fluidNotificationShouldAnimateSize(
    reducedMotion = reducedMotion,
    expanded = expanded,
    compactChanged = compactChanged,
    imeMoving = imeMoving,
  )

  val contentFade = if (glassBackdrop != null && (visibilityAlpha != null || drag.thrown)) {
    Modifier.glassContentFade { drag.alpha * (visibilityAlpha?.value ?: 1f) }
  } else {
    Modifier
  }

  val cardModifier = modifier
    .fillMaxWidth()
    .widthIn(max = FluidNotificationMaxWidth)
    .then(if (interactive) Modifier.fluidNotificationTouch(onTouchChanged) else Modifier)
    // Il trascinamento sta *fuori* dal layer che muove la card, come nel foglio del modale: il
    // riferimento del dito non si muove con l'oggetto che il dito sposta.
    .draggable(
      state = drag.draggableState,
      orientation = Orientation.Vertical,
      enabled = interactive && !drag.thrown,
      onDragStarted = { drag.onDragStarted() },
      onDragStopped = { velocity -> drag.onDragStopped(velocity) },
    )
    // Traslazione del blocco. Sul vetro anche il lancio dissolve il solo contenuto.
    .graphicsLayer {
      translationY = drag.translationPx
      alpha = if (glassBackdrop == null) drag.alpha else 1f
    }
    // Il vetro può disegnarsi prima del contenuto. In uscita sparisce col contenuto anche se la molla sta ancora girando.
    .drawWithContent {
      val exitAlpha = if (dismissing) visibilityAlpha?.value ?: 1f else 1f
      if (drag.alpha * exitAlpha > NotificationGateAlpha) drawContent()
    }
    // Nel lancio la cattura può uscire dalla finestra prima dell'ultimo pezzo di card.
    .then(
      if (glassBackdrop != null && drag.thrown) Modifier.background(GlassDefaults.panelTint().fallback, shape)
      else Modifier,
    )
    .then(glassModifier)
    .then(if (interactive) Modifier.semantics {
      paneTitle = labels.notification
      liveRegion = LiveRegionMode.Polite
      // Il trascinamento non e' per tutti: le stesse due cose si fanno anche da TalkBack.
      customActions = buildList {
        notification.inlineActions.forEach { action ->
          add(CustomAccessibilityAction(action.label) { onAction(action); true })
        }
        if (!drag.expanded) add(CustomAccessibilityAction(labels.notificationExpand) { drag.expand(); true })
        add(CustomAccessibilityAction(labels.notificationDismiss) { onDismiss(); true })
      }
    } else Modifier.clearAndSetSemantics { })
  val content: @Composable () -> Unit = {
    CompositionLocalProvider(LocalGlassBackdrop provides controlBackdrop) {
      GlassInkContent(notificationInk, LocalContentColor.current) {
        Column(
          modifier = (flight?.contentModifier ?: Modifier)
            .then(contentFade)
            // La comparsa: la sagoma di questo fotogramma, per la colonna e quindi per la `Surface`, il vetro, il
            // ritaglio e l'ombra; il contenuto alla sua misura, ritagliato dalla stessa sagoma.
            .fluidNotificationShape(shape, shapeScale, atBottom)
            // La card piena col suo materiale (F1A.13): lo stesso colore che la `Surface` dipinge, ripetuto qui
            // perche' sia anche cio' che i controlli campionano. Solo il fondo, mai il contenuto.
            .then(
              if (panelGlass != null) {
                Modifier.glassOpaquePanel(panelGlass.layerBackdrop, surface, shape).glassContainer(panelGlass)
              } else {
                Modifier
              },
            )
            // L'allungamento del dito sta fuori da `animateContentSize`: e' il dito a guidarlo, e
            // passato per una molla seguirebbe con un ritardo che si leggerebbe come elasticita'.
            .fluidNotificationStretch(atBottom) { drag.stretchPx }
            // L'apertura cambia l'altezza del contenitore, e il vetro la segue: e' layout, non scala.
            // Critica, perche' un contenitore non rimbalza. FY-57: durante la salita/discesa IME o il cambio
            // automatico esteso<->compatto si aggancia al fotogramma senza rincorsa di ~0,5 s.
            .then(
              if (animateSize) {
                Modifier.animateContentSize(
                  animationSpec = FluidMotion.intSize(
                    dampingRatio = FluidMotion.DampingChrome,
                    stiffness = FluidMotion.ResponseStandard,
                  ),
                  // F8.106 · In basso la card si apre verso l'alto: il contenuto resta attaccato al bordo di sotto (le azioni in
                  // linea non spariscono dietro il ritaglio mentre cresce).
                  alignment = if (atBottom) Alignment.BottomStart else Alignment.TopStart,
                )
              } else {
                Modifier
              },
            )
            // F8.120 · L'altezza naturale della forma composta, dentro la molla: all'host serve per decidere la forma.
            .then(
              if (bottomForm != null) {
                Modifier.layout { measurable, constraints ->
                  val placeable = measurable.measure(constraints)
                  bottomForm.measured(notification.id, compact, expanded, placeable.height)
                  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
              } else {
                Modifier
              },
            ),
        ) {
          if (compact) FluidNotificationCompactRow(notification, interactive, labels.notificationClose, onDismiss, onAction)
          if (!compact) Row(
            modifier = Modifier.padding(
              start = 14.dp,
              top = 12.dp,
              end = 6.dp,
              bottom = if (showActions) 0.dp else 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            // In alto, e non al centro: a card aperta il testo cresce, e l'icona e il tasto devono
            // restare dove l'occhio li cerca. Per una riga sola i 5 dp sopra e sotto rifanno
            // esattamente il centro di prima (tasto da 48, tessera da 38).
            verticalAlignment = Alignment.Top,
          ) {
            Box(
              modifier = Modifier
                .padding(top = 5.dp)
                .size(38.dp)
                .background(iconColors.container, ContinuousCornerShape(11.dp)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(icon, contentDescription = null, tint = iconColors.content, modifier = Modifier.size(21.dp))
            }
            Column(
              modifier = Modifier
                .weight(1f)
                // F8.40 (M-09, Pampa Mail): senza titolo la frase sta al centro della riga dell'icona e della X (48 dp
                // con i 5 sopra e sotto), come una notifica di una riga sola. Col titolo la colonna e' gia' alta 48.
                .then(if (notification.title.isEmpty()) Modifier.heightIn(min = NotificationOneLineRow) else Modifier)
                .padding(vertical = 5.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
              val text = notification.title to notification.message
              val wording: @Composable (Pair<String, String>) -> Unit = { (title, message) ->
                // F8.40 (M-09): un titolo vuoto non si disegna. Prima, senza azioni, restava un testo vuoto alto una riga
                // e la frase scendeva sotto di lui.
                if (title.isNotEmpty()) Text(
                  text = title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = message,
                  style = MaterialTheme.typography.bodySmall,
                  color = if (title.isEmpty()) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant,
                  // Chiusa: due righe, e il resto si apre tirando. Aperta: tutto.
                  maxLines = if (expanded) Int.MAX_VALUE else NotificationCollapsedLines,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (flight == null) wording(text)
              else FluidGlassContentTransition(text, contentAlignment = Alignment.TopStart) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { wording(it) }
              }
            }
            FluidGlassIconButton(onClick = onDismiss, enabled = interactive) {
              // R39 · M-150: l'inchiostro del vetro del tasto (`LocalContentColor`, come ogni tasto di vetro), non la tinta
              // fissa `onSurfaceVariant`: il vetro della «×» ha il suo lato, e con la tinta fissa era un cerchio senza segno.
              FluidIcon(
                imageVector = FluidIcons.Close,
                contentDescription = labels.notificationClose,
              )
            }
          }
          if (!compact && notification.inlineActions.isNotEmpty()) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              notification.inlineActions.forEach { action ->
                val countdown = action.countdown
                if (countdown == null) {
                  FluidGlassButton(
                    text = action.label,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = { onAction(action) },
                    enabled = interactive,
                  )
                } else {
                  FluidNotificationCountdownButton(action, countdown, interactive) { onAction(action) }
                }
              }
            }
          }
          if (showActions) {
            Row(
              // Allineate al testo (14 + 38 + 12), non all'icona: sono cose che si fanno *su* quel testo.
              modifier = Modifier.padding(start = 64.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              notification.actions.forEach { action ->
                FluidGlassButton(
                  text = action.label,
                  enabled = interactive,
                  onClick = {
                    onAction(action)
                  },
                )
              }
            }
          }
        }
      }
    }
  }
  if (flight != null) {
    Box(cardModifier) { content() }
  } else {
    Surface(
      modifier = cardModifier,
      shape = shape,
      color = if (backdrop == null) surface else Color.Transparent,
      contentColor = MaterialTheme.colorScheme.onSurface,
      border = if (backdrop == null) BorderStroke(0.5.dp, accent.copy(alpha = 0.22f)) else null,
      // Su un vetro l'ombra di piattaforma trapela dalla sagoma. La dipinge il materiale.
      shadowElevation = if (backdrop == null) 12.dp else 0.dp,
      content = content,
    )
  }
}

/**
 * F8.120 · La card in basso compatta, su una riga sola: il testo, le azioni in linea («Annulla») e la ×, come i banner di
 * iOS sopra la tastiera. Senza la tessera dell'icona, che in una riga ruberebbe il posto al testo; il testo sta su una riga
 * (il titolo sopra, se c'è) e il resto si legge aprendo la card, che torna piena. Alta 64 dp: le azioni da 48 col loro
 * bersaglio, 8 sopra e sotto.
 */
@Composable
private fun FluidNotificationCompactRow(
  notification: FluidNotification,
  interactive: Boolean,
  closeLabel: String,
  onDismiss: () -> Unit,
  onAction: (FluidNotificationAction) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      if (notification.title.isNotEmpty()) Text(
        text = notification.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = notification.message,
        style = MaterialTheme.typography.bodySmall,
        color = if (notification.title.isEmpty()) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    notification.inlineActions.forEach { action ->
      val countdown = action.countdown
      if (countdown == null) {
        FluidGlassButton(
          text = action.label,
          modifier = Modifier.heightIn(min = 48.dp),
          onClick = { onAction(action) },
          enabled = interactive,
          sizing = FluidButtonSizing.Fitted,
        )
      } else {
        FluidNotificationCountdownButton(action, countdown, interactive) { onAction(action) }
      }
    }
    FluidGlassIconButton(onClick = onDismiss, enabled = interactive) {
      // R39 · M-150: l'inchiostro del vetro del tasto, come la «×» della card in alto.
      FluidIcon(imageVector = FluidIcons.Close, contentDescription = closeLabel)
    }
  }
}

@Composable
internal fun fluidNotificationSurfaceColor(accent: Color): Color = lerp(
  MaterialTheme.colorScheme.surfaceContainerHigh,
  accent,
  // Si chiede al tema: la luminanza della pellicola traslucida ignora l'alfa e inganna sul tema scuro.
  if (GlassDefaults.isDarkSurface()) 0.09f else 0.045f,
)

internal val FluidNotificationRadius = 20.dp
internal val FluidNotificationMaxWidth = 560.dp

private fun highestContrastNotificationContent(background: Color): Color {
  val dark = Color(0xFF121214)
  val light = Color(0xFFFDFDFF)
  fun ratio(foreground: Color): Float {
    val high = maxOf(foreground.luminance(), background.luminance())
    val low = minOf(foreground.luminance(), background.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }
  return if (ratio(dark) >= ratio(light)) dark else light
}

private const val NotificationEnterMillis = 150
internal const val NotificationExitMillis = 180

/** Le righe del messaggio a card chiusa. */
private const val NotificationCollapsedLines = 2

/** F8.40 (M-09): l'altezza della riga dell'icona (38 dp con 5 sopra) e della X (48): una notifica di una riga sola. */
private val NotificationOneLineRow = 48.dp
