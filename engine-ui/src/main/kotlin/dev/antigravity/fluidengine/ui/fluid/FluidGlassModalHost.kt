package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import android.os.Trace
import android.view.View
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.core.view.ViewCompat
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.scrimBackdrop
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedScrim
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.concurrent.atomic.AtomicInteger

// Il lato della radice di un modale: lo stato dell'host, la voce che ogni modale vi registra, l'host che li
// disegna e i layer per famiglia (avviso, menu, pannello di contenuto). Prima di F5A.0 stava tutto in
// `FluidGlassModal.kt`. Chi dichiara un modale sta in `FluidGlassModalPortal.kt`; quello che il pannello
// disegna ha ognuno il suo file: `FluidGlassModalPopover`, `FluidGlassModalSheet`, `FluidGlassModalScrim`,
// `FluidLiftedPreview` e `FluidContextMenu`.

/**
 * A modal that lives *inside* the app's composition.
 *
 * The reason this exists is a system boundary, not a shortcoming. [FluidSheet] is a `ModalBottomSheet`
 * and [FluidAlert] is a `Dialog`: both open a **separate platform window**, and a separate window
 * cannot read the app's `GraphicsLayer`. That is why they fall back to painted gradients, and it is
 * not fixable from this side. A pop-up that keeps the page visible and *refracted* behind it has to
 * be composed with the page.
 *
 * The precedent was already here and already shipping: [FluidNotificationHost] is an in-root overlay
 * that takes a [GlassBackdropState] and draws real glass. This is the same shape, with three things
 * it needs that a notification does not — a scrim, an expansion from the thing you touched, and a way
 * out.
 *
 * The awkward part is that the *feature* wants to declare the modal where its data lives (inside the
 * `NavHost`, next to the screen state) while the *pixel* has to come out above the tab bar. So
 * [FluidGlassModalPortal] declares and does not draw: it hands its content lambda to the host and the
 * host runs it at the root. The lambda executes inside the host's composition and reads the same
 * snapshot state the feature reads, so it stays live without anything being pushed through it.
 */
@Stable
class FluidGlassModalHostState internal constructor() {

  internal val entries = mutableStateListOf<FluidGlassModalEntry>()

  /**
   * Le ancore registrate da [fluidExpandOrigin], coi loro limiti e la loro registrazione.
   *
   * Esiste perche' "il tasto stesso diventa il pop-up" ha bisogno di due cose che il solo
   * rettangolo di `origin` non puo' dare: nascondere DAVVERO la riga mentre la finestra e' in
   * scena (non una dissolvenza accanto: la stessa sparizione secca del menu che si espande), e
   * un'immagine registrata della riga da far viaggiare con la finestra. Il layer del modale
   * ritrova l'ancora per coincidenza di rettangoli — e' la stessa geometria che `origin` riporta.
   */
  internal val expandAnchors = mutableStateListOf<FluidExpandAnchorNode>()

  /**
   * Chi vuole sapere di un tocco FUORI da una zona dello schermo (3.0): il menu che si trasforma,
   * quando il suo host non e' a schermo intero. L'host di quel menu prende i tocchi solo dentro i
   * propri limiti — montato in un palco, un tocco sopra il palco non lo chiudeva — e l'unico posto
   * che vede tutto lo schermo e' questo, alla radice. Qui si disegnano quattro fasce attorno alla
   * zona: un tocco su una fascia chiude, dentro la zona i tocchi restano dell'host.
   */
  internal val outsideCatchers = mutableStateListOf<FluidOutsideTapCatcher>()

  private var sequence = 0

  internal var menuOpeningPose: CompletableDeferred<Unit>? = null
    private set

  /**
   * Attende la fine della prossima apertura, compreso l'assestamento del vetro. Per le misure: chiamare sul filo
   * principale prima del gesto. Un solo osservatore alla volta, che il chiamante può annullare se il menu non si apre.
   */
  suspend fun awaitNextMenuOpeningPose() {
    check(menuOpeningPose == null)
    val pose = CompletableDeferred<Unit>()
    menuOpeningPose = pose
    try {
      pose.await()
    } finally {
      menuOpeningPose = null
      pose.cancel()
    }
  }

  /** Whether anything is currently open. An app can use it to obscure the page behind. */
  val isPresenting: Boolean get() = entries.any { it.visible }

  internal val blocksPage: Boolean get() = entries.any { it.visible && it.blocksPage }

  /**
   * Whether anything still has pixels on screen, the exit animation included.
   *
   * [isPresenting] turns false the instant a dismiss is *requested*, which is the right answer for
   * accessibility and the wrong one for anything the modal is borrowing from the page: give a
   * lifted row back at that moment and it reappears underneath a pane that is still folding into
   * it, for the whole length of the exit.
   */
  val isOnScreen: Boolean get() = entries.any { it.visible || it.lifted }

  internal val rootOnScreen: Boolean get() = entries.any { it.rootOnScreen }

  /** Chiede il congedo dall'alto e aspetta anche l'ultimo fotogramma del ritorno. */
  internal suspend fun awaitRootDismissal() {
    val original = entries.filter { it.rootOnScreen }.sortedByDescending { it.openedAt }
    for (entry in original) {
      // Un congedo può aver aperto una conferma sopra il modale successivo.
      snapshotFlow {
        entry !in entries || !entry.visible || entries.none { it.rootOnScreen && it.openedAt > entry.openedAt }
      }.first { it }
      if (entry in entries && entry.visible) entry.onDismissRequest()
      snapshotFlow { entry !in entries || !entry.rootOnScreen }.first { it }
    }
    // Un congedo può chiedere conferma. La nuova finestra appartiene all'utente.
    snapshotFlow { !rootOnScreen }.first { it }
  }

  /** F8.29 · I nomi dello stato salvato delle voci tolte, da buttare dopo la prossima composizione ([dropOrphans]). */
  private val orphans = ArrayList<String>()

  internal fun register(entry: FluidGlassModalEntry) {
    if (entries.any { it === entry }) return
    entry.saved = FluidModalSavedKey(freeSavedName(entry.declaration))
    entries.add(entry)
  }

  internal fun unregister(entry: FluidGlassModalEntry) {
    if (entries.removeAll { it === entry }) entry.saved?.let { orphans += it.name }
    // FY-73: una voce tolta (il portale è uscito dalla composizione) non lascia sezioni `Trace` aperte.
    entry.trace.dispose()
  }

  /**
   * R39 · P-74 · I custodi del fuoco: i contenitori che possono ridare il fuoco a chi l'aveva prima di un modale (le
   * pagine con `fluidGlassModalObscured(descendants = true)`, e i pannelli aperti sotto un altro modale). Una lista
   * semplice, non uno stato: la scrivono gli effetti e la leggono solo gli effetti.
   */
  internal val focusKeepers = ArrayList<FluidModalFocusKeeper>()

  /** Il modale più recente che blocca quello che ha sotto: è lui a dover avere la tastiera. Null: non ce n'è. */
  internal fun blockingEntry(): FluidGlassModalEntry? =
    entries.filter { it.visible && it.blocksPage }.maxByOrNull { it.openedAt }

  /**
   * R40-B2 · D4 · La pagina rifiuta il Tab solo se esiste un modale montato che può ricevere o schermare la tastiera
   * (una trappola del fuoco attiva o un menu aperto). Se l'host è smontato nessuno dei due è attaccato e il Tab rientra.
   */
  internal fun blocksFocus(): Boolean {
    val top = blockingEntry() ?: return false
    return top.focusTrap != null || top.menuAttached
  }

  /** Chi dei custodi ha il fuoco adesso lo ricorda (prima che un modale lo prenda): sono quelli da cui tornare. */
  internal fun saveFocus(except: FluidModalFocusKeeper?): List<FluidModalFocusKeeper> =
    focusKeepers.filter { it !== except && runCatching { it.requester.saveFocusedChild() }.getOrDefault(false) }

  /**
   * Il primo nome libero per una voce dichiarata in [declaration]: il punto, e un numero per due voci nate nello stesso
   * punto (una lista senza `key`, un modale rifatto mentre quello di prima esce ancora).
   */
  private fun freeSavedName(declaration: Long): String {
    val base = declaration.toString(36)
    var slot = 0
    while (true) {
      val name = "$base.$slot"
      if (entries.none { it.saved?.name == name }) return name
      slot++
    }
  }

  /**
   * F8.29 · Butta lo stato salvato delle voci tolte, se nessuna voce viva ha preso il loro nome. Lo chiama l'host dopo una
   * composizione, mai `unregister`: quando l'attività si distrugge i portali si tolgono dopo il salvataggio, e in una
   * rotazione la mappa salvata può essere la stessa che il `Bundle` porta alla nuova attività.
   */
  internal fun dropOrphans(holder: SaveableStateHolder) {
    if (orphans.isEmpty()) return
    for (name in orphans) if (entries.none { it.saved?.name == name }) holder.removeState(name)
    orphans.clear()
  }

  /**
   * Il chiamante se n'e' andato, ma l'uscita deve vedersi (3.0, per [FluidAlert] nell'host): la voce
   * resta registrata, si chiude, e la toglie [finishExit] quando il layer ha finito di uscire. Con
   * `unregister` l'avviso tolto dalla composizione spariva di colpo, testo e vetro insieme, nel
   * fotogramma stesso in cui il chiamante l'aveva tolto.
   */
  internal fun retire(entry: FluidGlassModalEntry) {
    if (entries.none { it === entry }) return
    entry.retiring = true
    entry.visible = false
  }

  /** L'uscita di una voce ritirata e' finita: ora la si toglie davvero. Non tocca le altre. */
  internal fun finishExit(entry: FluidGlassModalEntry) {
    if (entry.retiring) unregister(entry)
  }

  /** The innermost open modal: the most recently *opened* one, not the most recently declared. */
  internal fun topEntry(): FluidGlassModalEntry? =
    entries.filter { it.visible }.maxByOrNull { it.openedAt }

  internal fun nextSequence(): Int = ++sequence

  /**
   * R39 · P-74 · Il modale in cima quando Esc è sceso senza che il contenuto lo usasse: solo per lui il rilascio vale
   * Indietro. Una sola pressione per tutto l'host: se intanto si apre o si chiude qualcosa, non resta segnata su nessuno.
   */
  internal var escapeDown: FluidGlassModalEntry? = null

  /** Esc per [top], il modale in cima: vale Indietro al rilascio, con gli stessi gestori del gesto. */
  internal fun escape(top: FluidGlassModalEntry, type: KeyEventType, back: androidx.activity.OnBackPressedDispatcher?) {
    val pressed = escapeDown
    escapeDown = if (type == KeyEventType.KeyDown) top else null
    if (type == KeyEventType.KeyUp && pressed === top) back?.onBackPressed() ?: top.onDismissRequest()
  }

  /** Asks whatever is innermost to close. This is what back and a tap on the scrim call. */
  fun dismissTop() {
    topEntry()?.onDismissRequest?.invoke()
  }
}

/**
 * Una zona dello schermo ([hole], pixel della radice) fuori dalla quale un tocco chiama [onTap]: vedi
 * [FluidGlassModalHostState.outsideCatchers].
 */
@Stable
internal class FluidOutsideTapCatcher(val onTap: () -> Unit) {
  var hole by mutableStateOf(Rect.Zero)
}

/** Un'ancora di [fluidExpandOrigin]: dove sta, la sua immagine registrata, e chi la nasconde. */
@Stable
internal class FluidExpandAnchorNode(val layer: GraphicsLayer) {
  var bounds: Rect = Rect.Zero

  /**
   * Vero mentre la finestra nata da questa ancora e' in scena: la riga non disegna niente — e
   * nel primo draw da nascosta si registra nel [layer], che e' l'immagine che viaggia.
   */
  var hidden by mutableStateOf(false)
}

@Composable
fun rememberFluidGlassModalHostState(): FluidGlassModalHostState =
  remember { FluidGlassModalHostState() }

/** Lets any feature declare a modal without owning, or duplicating, the single root host. */
val LocalFluidGlassModalHostState: ProvidableCompositionLocal<FluidGlassModalHostState?> =
  staticCompositionLocalOf { null }

/**
 * F8.29 · La chiave di una voce nell'host, per il suo layer e per lo stato salvato dentro il modale.
 *
 * Compose dà il nome allo stato di `rememberSaveable` con gli `hashCode` delle chiavi lungo il cammino. Il layer stava
 * sotto `key(entry)`, e la voce è un oggetto nuovo a ogni ricreazione dell'attività (rotazione, tema, lingua): il nome
 * cambiava, e lo stato dentro un foglio, un pop-up, un avviso o una pagina intera non si ritrovava. Questa chiave ha
 * l'`hashCode` del suo [name], che dopo una ricreazione è lo stesso, ma è uguale solo a se stessa, come la voce: una voce
 * rifatta nello stesso punto è un layer nuovo, e non eredita le molle e il contenuto tenuto di quella di prima.
 */
internal class FluidModalSavedKey(val name: String) {
  override fun hashCode(): Int = name.hashCode()

  override fun equals(other: Any?): Boolean = other === this
}

@Stable
internal class FluidGlassModalEntry(
  val atRoot: Boolean = true,
  /** Il punto della composizione in cui il modale è dichiarato (F8.29): lo stesso dopo una ricreazione. */
  val declaration: Long = 0L,
) {
  /** Il nome dello stato salvato dentro il modale: lo dà l'host alla registrazione ([FluidModalSavedKey]). */
  var saved: FluidModalSavedKey? = null
  val rootOnScreen get() = atRoot && (visible || lifted || retiring)

  /**
   * R39 · FY-73 · Le sezioni `Trace` asincrone di questa voce (`fluid.modal.open`, `.firstFrame`, `.close`): le muovono le
   * scritture di [visible] e di [lifted], qualunque famiglia le faccia (pannello, menu, avviso). A tracciamento spento
   * non fa niente oltre a leggere `Trace.isEnabled()` all'apertura e alla chiusura.
   */
  internal val trace = FluidModalTraceSpan()

  private val visibleState = mutableStateOf(false)
  var visible: Boolean
    get() = visibleState.value
    set(value) {
      val was = Snapshot.withoutReadObservation { visibleState.value }
      visibleState.value = value
      if (value == was) return
      if (value) trace.opened() else trace.closing(onScreen = Snapshot.withoutReadObservation { liftedState.value })
    }
  var openedAt by mutableIntStateOf(0)
  /**
   * F8.116 (FY-52 di Fluidify) · Le funzioni che il portale scrive a ogni composizione ([onDismissRequest], [origin],
   * [content], [footer]) si tengono **per identità** (`referentialEqualityPolicy`), non per uguaglianza. Per Kotlin due
   * riferimenti alla stessa funzione locale (`onDismissRequest = ::closeViewer`) sono uguali anche quando catturano valori
   * diversi: con l'uguaglianza di serie lo stato scartava la scrittura nuova e teneva la funzione della **prima**
   * composizione. Indietro e il tocco sul velo chiamavano così una chiusura vecchia: nel Wrapped di Fluidify,
   * dentro `FluidNavHost`, la guardia dell'apertura (`if (opening !== currentOpening) return`) la trovava scaduta e il
   * visore restava aperto. La X chiamava quella giusta, perché passa dal contenuto e non da questo stato.
   */
  var onDismissRequest: () -> Unit by mutableStateOf({}, referentialEqualityPolicy())
  var origin: () -> Rect? by mutableStateOf({ null }, referentialEqualityPolicy())
  var presentation by mutableStateOf(FluidGlassModalPresentation.Popover)
  var source: FluidTransitionSource? by mutableStateOf(null)
  var mode: FluidPresentationMode? by mutableStateOf(null)
  var inlineConfirmation by mutableStateOf(false)

  /**
   * F8.27b · La voce è un foglio pagina ([FluidGlassPageSheet]): lo scrive il portale prima che l'host la componga, così il
   * foglio ha la forma di pagina dal primo fotogramma. Prima lo sapeva solo dal layout del primo fotogramma: il primo
   * fotogramma componeva il foglio col vetro, la maniglia e l'inchiostro del vetro, e il secondo (il primo della salita)
   * buttava via il contenuto e lo ricomponeva da capo (sul Tab S9 il visore: 3,5 ms di composizione e 9–10 ms di misura).
   */
  var pageSheet by mutableStateOf(false)

  /**
   * F8.99 · Una pagina intera **senza la sua pagina** (le storie, `FluidStories`): niente maniglia, barra, scorrimento,
   * margini o angoli; il contenuto riempie la finestra fino ai bordi e pensa da sé agli inset. L'host le dà il resto della
   * pagina intera: sale dal basso e scende, Indietro, il fuoco, la pagina sotto nascosta.
   */
  var immersive by mutableStateOf(false)

  /**
   * F8.101 · Il gesto fuori dal pannello, se la voce è un compito parallelo: lo scrive il portale. Le voci che il portale
   * non scrive (la conferma sopra il comando) restano di serie, [FluidOutsideTouch.Dismiss].
   */
  var outsideTouch by mutableStateOf(FluidOutsideTouch.Dismiss)

  /**
   * R39.2 · P-141 · Se il tocco sullo scrim fuori dall'avviso chiama [onDismissRequest]. Vero di serie;
   * con falso lo scrim resta modale (blocca la pagina sotto) ma non chiude l'avviso, mentre Indietro
   * continua sempre a chiamare [onDismissRequest].
   */
  var dismissOnClickOutside by mutableStateOf(true)

  /**
   * P-71 · Il raggio di un `Popover` chiesto dal portale; null, di serie, [FluidPopoverRadius]. Le voci che il portale non
   * scrive restano di serie.
   */
  var popoverRadius: Dp? by mutableStateOf(null)
  val sheetBackground = FluidSheetBackground()
  val outsideTapArea = FluidModalHitArea()
  val blocksPage: Boolean get() =
    mode != FluidPresentationMode.Parallel && !inlineConfirmation && !sheetBackground.undimmed
  var paneTitle: String? by mutableStateOf(null)
  var paneTint: Color? by mutableStateOf(null)

  /** Il fondo di una pagina intera, al posto di `surface` (3.0.1). Null: quello del tema. */
  var pageColor: Color? by mutableStateOf(null)
  var content: (@Composable ColumnScope.() -> Unit) by mutableStateOf({}, referentialEqualityPolicy())

  /** I tasti in fondo a una pagina intera, fermi mentre il contenuto scorre. Null: non ce ne sono. */
  var footer: (@Composable ColumnScope.() -> Unit)? by mutableStateOf(null, referentialEqualityPolicy())

  /**
   * Whether the anchored element has been lifted into the overlay and must stop drawing itself.
   *
   * Separate from [visible] because it has to outlast it. It is set when the menu opens and cleared
   * only when the overlay has finished leaving — if the row came back the instant the dismiss was
   * requested, the last 130 ms of every exit would show the row and its own lifted copy at once,
   * one of them sliding.
   */
  private val liftedState = mutableStateOf(false)
  var lifted: Boolean
    get() = liftedState.value
    set(value) {
      val was = Snapshot.withoutReadObservation { liftedState.value }
      liftedState.value = value
      // FY-73: la voce chiusa ha finito di uscire (non ha più pixel sullo schermo): finisce `fluid.modal.close`.
      if (was && !value && !Snapshot.withoutReadObservation { visibleState.value }) trace.exited()
    }

  /** Context menus and expanding buttons: the actions to offer, and the picture of the row. */
  var preview: GraphicsLayer? by mutableStateOf(null)
  var previewSize: Rect? by mutableStateOf(null)
  var actions: List<FluidContextAction> by mutableStateOf(emptyList())

  /**
   * Il tasto da cui un menu `Expand` nasce (3.0): la sua sagoma premuta, il suo materiale, la sua
   * faccia e il cancello che lo nasconde. Null per il menu contestuale, che cresce da un seme.
   */
  var menuAnchor: FluidMenuAnchor? by mutableStateOf(null)

  /** La scelta del menu di questa voce: il pannello le scrive la geometria, l'ancora le passa il dito. */
  val selection = FluidMenuSelection()

  /**
   * F7.30 · Il menu di questa voce va composto anche senza azioni: un dito e' sceso sull'ancora di un menu `Expand` che non
   * si era mai aperto ([FluidMenuReadiness]). L'host compone allora il layer dei menu parcheggiato (vedi `FluidMenuLayer`),
   * e la prima apertura trova la sua struttura gia' fatta. Lo scrive il filo principale, dal dito.
   */
  var menuReady by mutableStateOf(false)

  /** Quello che il ponte del dito chiama alla pressione ([FluidMenuHandOff.onPress]): una lambda sola per voce. */
  val readyOnPress: () -> Unit = { if (!menuReady) menuReady = true }

  /**
   * Il ponte del dito di chi ha aperto il menu (l'ancora o la riga): il layer lo scollega al congedo, cosi'
   * un dito ancora giu' dopo un back non tiene ferma la lista attorno.
   */
  var menuHandOff: FluidMenuHandOff? = null

  /**
   * R39 · P-74 · Il fuoco del pannello di questa voce, mentre è composto: chi sta sotto gli passa la tastiera. Non è uno
   * stato: lo scrivono gli effetti e lo leggono i gestori dei tasti.
   */
  internal var focusTrap: FluidModalFocusTrap? = null

  /**
   * R40-B2 · D4 · Vero mentre il layer del menu (`FluidMenuLayer`) è montato nell'host: i menu non usano [focusTrap],
   * ma finché il menu è montato la pagina sotto non deve ricevere il Tab.
   */
  internal var menuAttached: Boolean = false

  /** Un [FluidAlert] nell'host: titolo, messaggio, pulsanti e contenuto. Null per tutto il resto. */
  var alert: FluidAlertSpec? by mutableStateOf(null)

  /** Ritirata con [FluidGlassModalHostState.retire]: il layer la toglie a uscita finita. */
  var retiring: Boolean by mutableStateOf(false)

  /**
   * F8.39 · Cosa liberare quando il layer di questa voce ritirata se ne va: l'immagine della riga di un menu contestuale
   * la cui riga e' uscita mentre il menu si chiudeva (vedi `rememberFluidContextMenu`). Null per tutto il resto.
   */
  var releaseOnExit: (() -> Unit)? = null
}

/**
 * Hides everything under it from accessibility while a modal is open.
 *
 * A translucent pop-up that still lets the focus walk into the page behind it is *worse* than an
 * opaque one: the page is visible, so nothing warns the person that what they just landed on is not
 * reachable. Apply it to whatever the app puts under [FluidGlassModalHost].
 *
 * F8.48 (M-56): segna `hideFromAccessibility()` sul nodo che lo porta. In Compose 1.10 quella proprietà rende invisibile
 * il nodo, non i suoi figli (`SemanticsNode.isHidden` non guarda i genitori): chi legge l'albero saltando i rami invisibili
 * (`agent-device`, UiAutomator) non vede la pagina, ma i figli restano nell'albero. Resta così di proposito: togliere i
 * discendenti farebbe sparire i nodi della pagina anche dalle prove di Compose mentre un menu è aperto o si chiude.
 *
 * **Quale usare** (R39, A11-E6):
 * - questa, la firma di sempre, se l'app ha prove o strumenti che leggono i nodi della pagina mentre un modale è aperto
 *   (con `onNodeWithText`, con `agent-device` saltando i rami invisibili): TalkBack però raggiunge ancora i tasti della
 *   pagina sotto il modale;
 * - `fluidGlassModalObscured(descendants = true)` per le app nuove e dove conta TalkBack: sotto un modale la pagina
 *   sparisce intera, figli compresi, come un dialogo copre la finestra sotto (è quello che fa già la chrome dell'engine), e
 *   in più il contenitore ricorda dove stava il fuoco della tastiera e glielo ridà alla chiusura del modale.
 */
@Composable
fun Modifier.fluidGlassModalObscured(): Modifier {
  val host = LocalFluidGlassModalHostState.current ?: return this
  if (!host.blocksPage) return this
  return this.semantics { hideFromAccessibility() }
}

/**
 * R39 · A11-E6 · Come [fluidGlassModalObscured], ma con [descendants] vero toglie a TalkBack **anche i figli** del
 * contenitore finché un modale blocca la pagina (un foglio, una pagina intera, un popover modale, un avviso, un menu), e li
 * ridà quando si chiude. Un popover parallelo non blocca la pagina e non nasconde niente.
 *
 * Con [descendants] vero il contenitore fa anche tre cose per la tastiera (P-74):
 * - è un gruppo di fuoco (`focusGroup`);
 * - finché un modale blocca la pagina il fuoco non ci entra né col Tab né con le frecce. Ci entra solo se l'app lo chiede
 *   (`requestFocus`), per esempio per un tasto del modale che lo chiude e porta il cursore su un campo della pagina. Se il
 *   fuoco era rimasto nella pagina, Tab e frecce lo portano nel modale, ed Esc chiude il modale;
 * - all'apertura di un modale ricorda quale dei suoi figli diretti aveva il fuoco, e alla chiusura, se il fuoco era nel
 *   modale e si usa la tastiera, glielo ridà: il fuoco torna al tasto che ha aperto il modale. Se il tasto sta dentro un
 *   contenitore che fa da gruppo di fuoco (una lista che scorre, per esempio), il fuoco torna al contenitore, cioè al suo
 *   primo elemento: per tornare proprio al tasto si mette `Modifier.focusRestorer()` su quel contenitore.
 *
 * Con [descendants] falso è la firma di sempre, identica. Quando usare l'una o l'altra: vedi [fluidGlassModalObscured].
 * Si mette sul contenitore delle pagine, accanto al [FluidGlassModalHost] (non dentro). Senza un host non aggiunge niente.
 * Lo stato dell'host si osserva dal nodo, non in composizione: aprire un modale rifà la semantica e non ricompone la pagina.
 */
@Composable
fun Modifier.fluidGlassModalObscured(descendants: Boolean): Modifier {
  if (!descendants) return fluidGlassModalObscured()
  val host = LocalFluidGlassModalHostState.current ?: return this
  val keeper = remember(host) { FluidModalFocusKeeper() }
  val focusManager = LocalFocusManager.current
  DisposableEffect(host, keeper) {
    host.focusKeepers += keeper
    onDispose { host.focusKeepers -= keeper }
  }
  return this then FluidModalObscuredElement(host) then
    Modifier
      // Si ferma la navigazione, non la richiesta dell'app: nello stesso tocco che chiude il modale l'host blocca ancora.
      // R40-B2 · D4: blocca solo finché esiste un pannello con trappola o un menu montato (se l'host è smontato, sblocca).
      .focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter && host.blocksFocus()) cancelFocusChange() } }
      .onPreviewKeyEvent { event ->
        // Un modale aperto col dito può lasciare il cursore qui: Tab, frecce ed Esc sono suoi.
        val above = host.blockingEntry()?.focusTrap
        when {
          above == null -> false
          event.key == Key.Escape -> above.escape(event.type)
          else -> event.movesFocus() && above.takeOver(event, focusManager)
        }
      }
      .focusRequester(keeper.requester)
      .focusGroup()
}

/** R39 · P-74 · Un contenitore che ricorda il figlio col fuoco prima di un modale e glielo ridà dopo. */
internal class FluidModalFocusKeeper(
  /** La trappola del pannello proprietario di questo custode, o null per la pagina sotto l'host (R40-B2 · D5). */
  val owner: FluidModalFocusTrap? = null,
) {
  val requester = FocusRequester()

  /** Ridà il fuoco al figlio ricordato; falso se non ce n'è uno (o non si può più). */
  fun restore(): Boolean {
    restoring = true
    return try { runCatching { requester.restoreFocusedChild() }.getOrDefault(false) } finally { restoring = false }
  }

  companion object {
    /** Il fuoco sta tornando da un modale chiuso: non è una richiesta dell'app. */
    var restoring = false
  }
}

/**
 * F8.48 (M-56, Pampa Mail) · Quello che usa da sé la chrome dell'engine che sta **fuori** dalla scatola delle pagine (la
 * pillola delle schede, il rail): con un menu o un modale aperto toglie il nodo dall'albero dell'accessibilità,
 * **discendenti compresi**, come un dialogo copre la finestra sotto.
 *
 * I discendenti spariscono davvero: in Compose 1.10 `hideFromAccessibility()` nasconde solo il nodo che lo porta
 * (`SemanticsNode.isHidden` non guarda i genitori). E lo stato dell'host si osserva dal nodo, non in composizione: aprire
 * il menu rifà la semantica e non ricompone niente nel fotogramma della nascita del menu, il più caro. Senza un host non
 * aggiunge niente.
 */
@Composable
internal fun Modifier.fluidGlassModalObscuredQuietly(): Modifier {
  val host = LocalFluidGlassModalHostState.current ?: return this
  return this then FluidModalObscuredElement(host)
}

private data class FluidModalObscuredElement(val host: FluidGlassModalHostState) : ModifierNodeElement<FluidModalObscuredNode>() {
  override fun create() = FluidModalObscuredNode(host)
  override fun update(node: FluidModalObscuredNode) {
    if (node.host !== host) {
      node.host = host
      node.observe()
    }
  }
  override fun InspectorInfo.inspectableProperties() {
    name = "fluidGlassModalObscuredQuietly"
  }
}

private class FluidModalObscuredNode(var host: FluidGlassModalHostState) :
  Modifier.Node(), SemanticsModifierNode, ObserverModifierNode {
  private var blocking = false

  override val shouldClearDescendantSemantics: Boolean get() = blocking

  override fun onAttach() = observe()

  override fun onObservedReadsChanged() = observe()

  fun observe() {
    var now = false
    observeReads { now = host.blocksPage }
    if (now != blocking) {
      blocking = now
      invalidateSemantics()
    }
  }

  override fun SemanticsPropertyReceiver.applySemantics() {
    if (blocking) hideFromAccessibility()
  }
}

/**
 * The host. One per app, at the root, next to [FluidNotificationHost].
 *
 * @param backdrop what the scrim refracts: the chrome's backdrop, which contains the whole page.
 *   Un foglio o un avviso aperto sopra un altro foglio o una pagina intera vede anche quel pannello,
 *   con il suo contenuto. Vale anche per [FluidGlassModalPortal] con presentazione Sheet.
 */
@Composable
fun FluidGlassModalHost(
  state: FluidGlassModalHostState,
  backdrop: GlassBackdropState?,
  modifier: Modifier = Modifier,
) {
  // F8.29: lo stato salvato dentro i modali, uno per voce ([FluidModalSavedState]). Prima del ritorno qui sotto: anche
  // F8.129 (M-124): aggancia subito il listener degli inset sulla finestra anche prima che si apra il primo
  // menu, cosi' `WindowInsets.safeDrawing` ha gia' barra di stato e barra di navigazione al primo fotogramma.
  WindowInsets.safeDrawing
  // l'ultima voce che se ne va lascia il suo stato da buttare.
  val saved = rememberSaveableStateHolder()
  SideEffect { state.dropOrphans(saved) }
  if (state.entries.isEmpty() && state.outsideCatchers.isEmpty()) return
  // Chi disegna il pannello dichiara il colore di quello che ci sta sopra (3.0.1), come
  // `FluidSheetScaffold` e `FluidScreen`. L'host sta alla radice, quasi sempre fuori da una `Surface`,
  // e li' `LocalContentColor` vale nero: un `Text` senza colore in un pop-up, un foglio, una pagina
  // intera o un avviso era nero sul tema scuro (il selettore dei formati di universal_converter).
  // `onSurface` e' il testo sul vetro dei pannelli e sulla pagina intera, che e' `surface`.
  // Taglia, stile e larghezza dei tasti tornano quelli di serie (F6.4): in iOS 27 un foglio o un popover non eredita
  // `controlSize` e `buttonSizing` di chi lo apre, e un host messo dentro una barra di tasti `Compact` non li passa.
  // F7.18: tutto quello che sta qui è davanti alla pagina, e ha la precedenza sul tetto del vetro (vedi [LocalGlassFrontLayer]).
  CompositionLocalProvider(
    LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    LocalGlassFrontLayer provides true,
    *fluidGlassButtonDefaults(),
  ) {
    // F8.95 (E-64 di Pampa Archive) · Un modale parallelo (un popover con una sorgente o con `mode = Parallel`, la card della
    // pillola, la conferma sopra la sua sorgente) lascia viva la pagina: un tocco FUORI dal pannello lo chiude e arriva anche a ciò che sta
    // sotto. Lo osserva un nodo che divide il tocco coi fratelli (`sharePointerInputWithSiblings`). Fino alla R24 quel nodo
    // stava sulla radice dell'host, grande quanto la finestra: Compose divideva coi fratelli ANCHE i tocchi sul pannello, e
    // nel passaggio principale la pagina (in coda al percorso del tocco) li riceveva prima del pannello. La riga sotto un
    // tasto della card prendeva il dito, e il tasto non agiva. Ora l'osservatore è un nodo suo, SOTTO l'host: un tocco sul
    // pannello lo prende l'host, che non divide niente; un tocco fuori non tocca niente dell'host e scende all'osservatore.
    // F8.101 (E-76 di Pampa Archive): di serie l'osservatore NON divide più il tocco fuori ([FluidOutsideTouch.Dismiss]):
    // il gesto chiude il compito e la pagina non ne riceve niente, come un popover di iOS. Con
    // [FluidOutsideTouch.PassThrough] lo divide con la pagina, come prima di F8.101.
    val parallel = state.topEntry()?.takeIf { !it.blocksPage && !fluidModalSlidesUp(it.presentation) }
    val space = remember { FluidModalHostSpace() }
    val outsideTap = if (parallel != null) {
      val slop = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop
      FluidParallelModalTapElement(
        parallel.outsideTapArea, slop, parallel.onDismissRequest, space,
        passThrough = parallel.outsideTouch == FluidOutsideTouch.PassThrough,
      )
    } else null
    // Sopra un altro modale aperto (un popover nato da un foglio o da un altro popover) l'osservatore sta nell'host, subito
    // sotto il pannello parallelo: con PassThrough divide il tocco coi modali sotto (un tocco su di loro chiude il popover e
    // arriva a loro); di serie lo tiene. Lì l'host prende ogni tocco fuori dal pannello, quindi la pagina non lo riceve: se
    // il modale sotto la copre è giusto; se è anche lui parallelo, il primo tocco sulla pagina chiude solo il popover di sopra.
    val overModal = parallel != null && state.entries.any { it !== parallel && it.visible }
    if (outsideTap != null && !overModal) FluidParallelOutsideTaps(outsideTap)
    FluidMenuEscape(state)
    Box(modifier = modifier.fillMaxSize().onPlaced { space.coordinates = it }) {
      // Every registered entry, in the order they were opened, so a menu raised from inside a modal
      // sits over it instead of replacing it. An entry that is closed and finished animating draws
      // nothing at all and costs one float animation.
      FluidLayerModalBackScope(state) {
        val ordered = state.entries.sortedBy { it.openedAt }
        // E-176. Un foglio o un avviso legge anche i pannelli che lo precedono, fino alla fine
        // dell'uscita. Senza un lettore sopra il foglio non ha nemmeno lo strato in cui si registrerebbe (a riposo la
        // registrazione non parte comunque: è su richiesta).
        val lastReader = ordered.indexOfLast {
          (it.visible || it.lifted) && (it.alert != null || it.presentation == FluidGlassModalPresentation.Sheet && !it.pageSheet)
        }
        var scene = backdrop
        var overOpen = false
        ordered.forEachIndexed { index, entry ->
          if (outsideTap != null && overModal && entry === parallel) {
            key(FluidParallelOutsideTapsKey) { FluidParallelOutsideTaps(outsideTap) }
          }
          key(entry.saved ?: entry) {
            val pane = fluidModalSlidesUp(entry.presentation) && (entry.visible || entry.lifted)
            val input = if (pane || entry.alert != null) scene else backdrop
            // AA-1. Il foglio sceglie il suo materiale quando entra in scena e lo tiene finché non ne è uscito. Se lo
            // cambiasse quando quello sotto ha finito di uscire, passerebbe da quasi pieno a trasparente in un fotogramma.
            // Conta solo chi resta: un foglio aperto al posto di uno che sta uscendo nasce già da foglio singolo.
            // Riaperto mentre esce, un foglio torna sopra gli altri: la prende anche lui, se non l'aveva.
            val protected = remember(pane) { booleanArrayOf(false) }
            val stackedSheet = remember(pane, entry.openedAt) {
              protected[0] || overOpen && pane && entry.presentation == FluidGlassModalPresentation.Sheet
            }
            protected[0] = stackedSheet
            val export = if (pane && index < lastReader && input != null) {
              val layer = rememberGlassBackdrop()
              scene = rememberCombinedGlassBackdrop(input, layer)
              layer
            } else null
            if (pane && entry.visible) overOpen = true
            FluidModalSavedState(saved, entry) {
              CompositionLocalProvider(LocalFluidStackedSheet provides stackedSheet) {
                FluidGlassModalLayer(entry, input, state, export)
              }
            }
          }
        }
      }
      // Sopra tutto: un menu che si trasforma aperto in un palco si chiude toccando ovunque fuori.
      state.outsideCatchers.forEach { catcher ->
        key(catcher) { FluidOutsideTapStrips(catcher) }
      }
    }
  }
}

/**
 * R39 · P-74 · Esc con un menu in cima: vale Indietro, come per i pannelli (un sottomenu torna al menu di prima). Un menu
 * non ha il contorno dei pannelli ([rememberFluidModalFocusModifier]), quindi il tasto si prende quando nella finestra non
 * l'ha usato nessuno. L'ascolto sta nell'host, non nel menu: aprirne uno non costa niente di più.
 */
@Composable
private fun FluidMenuEscape(state: FluidGlassModalHostState) {
  val view = LocalView.current
  val dispatcher by rememberUpdatedState(
    androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher,
  )
  DisposableEffect(view, state) {
    val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, native ->
      val event = KeyEvent(native)
      val menu = if (event.key != Key.Escape) null else state.topEntry()?.takeIf {
        it.alert == null && fluidModalShowsActions(it.presentation, it.actions.isNotEmpty())
      }
      if (menu != null) state.escape(menu, event.type, dispatcher)
      menu != null
    }
    ViewCompat.addOnUnhandledKeyEventListener(view, listener)
    onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
  }
}

/**
 * F8.29 · Lo stato salvato dentro un modale (un `rememberSaveable` in un foglio, un pop-up, un avviso, una pagina intera):
 * ogni voce ha il suo, col nome della voce, e sopravvive alla ricreazione dell'attività mentre il modale è in scena. Su iOS
 * una rotazione non rifà niente, e un foglio resta com'era: qui lo stesso.
 *
 * Chiuso, il contenuto esce dalla composizione e non lascia niente da salvare; una voce tolta la butta l'host
 * ([FluidGlassModalHostState.dropOrphans]). Una voce che **nasce chiusa** butta quello che trova col suo nome: è di un
 * modale aperto quando l'attività si è salvata e che l'app dopo non ha riaperto (il suo `visible` era in un `remember`).
 * Alla prossima apertura il contenuto parte da zero, come prima.
 */
@Composable
private fun FluidModalSavedState(
  holder: SaveableStateHolder,
  entry: FluidGlassModalEntry,
  content: @Composable () -> Unit,
) {
  val name = entry.saved?.name
  if (name == null) {
    content()
    return
  }
  val savedKey = remember(holder, name) {
    if (!Snapshot.withoutReadObservation { entry.visible }) holder.removeState(name)
    name
  }
  holder.SaveableStateProvider(savedKey, content)
}

/**
 * Le quattro fasce attorno al buco di [catcher]: invisibili, prendono un tocco e chiamano chi le ha
 * chieste. Dentro il buco non c'e' niente, quindi i tocchi arrivano a cio' che sta sotto (il menu e
 * il suo host). Un trascinamento che parte su una fascia non scorre la pagina: con un menu aperto la
 * pagina e' ferma, come quando l'host e' a schermo intero.
 */
@Composable
private fun FluidOutsideTapStrips(catcher: FluidOutsideTapCatcher) {
  Layout(
    modifier = Modifier.fillMaxSize(),
    content = {
      repeat(4) {
        Box(modifier = Modifier.pointerInput(catcher) { detectTapGestures(onTap = { catcher.onTap() }) })
      }
    },
  ) { measurables, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    val hole = catcher.hole
    val l = hole.left.roundToInt().coerceIn(0, w)
    val t = hole.top.roundToInt().coerceIn(0, h)
    val r = hole.right.roundToInt().coerceIn(l, w)
    val b = hole.bottom.roundToInt().coerceIn(t, h)
    // In alto, in basso, a sinistra, a destra.
    val boxes = listOf(
      IntRect(0, 0, w, t),
      IntRect(0, b, w, h),
      IntRect(0, t, l, b),
      IntRect(r, t, w, b),
    )
    val placeables = measurables.mapIndexed { i, m ->
      m.measure(Constraints.fixed(boxes[i].width.coerceAtLeast(0), boxes[i].height.coerceAtLeast(0)))
    }
    layout(w, h) {
      placeables.forEachIndexed { i, p -> p.place(boxes[i].left, boxes[i].top) }
    }
  }
}

/**
 * One open modal: its scrim, its material, and the physics that gets it on screen.
 *
 * The motion is deliberately the tab bar indicator's, not a dialog's. Two springs, one per axis,
 * with **different damping ratios** — 0.62 across, 0.74 down — because a single scale spring
 * produces a balloon and two mismatched ones produce a squash. That squash is the entire difference
 * between something that appeared and something that *arrived*, and it is what makes this read as
 * the same material as the pill you can pick up and drag in the navigation bar.
 */
@Composable
private fun FluidGlassModalLayer(
  entry: FluidGlassModalEntry,
  backdrop: GlassBackdropState?,
  host: FluidGlassModalHostState,
  export: GlassBackdropState?,
) {
  // Tre famiglie, un host (3.0, fase 7): l'avviso, i menu (contestuale ed Expand con azioni: il
  // pannello unico, il viaggio unico, la goccia) e i pannelli di contenuto di sempre.
  val alert = entry.alert
  // F7.30: un menu `Expand` si prepara alla prima pressione della sua ancora, prima di avere le azioni (le da' l'apertura).
  val hasActions = fluidModalShowsActions(entry.presentation, entry.actions.isNotEmpty() || entry.menuReady)
  val isPopover = alert == null && !hasActions && entry.presentation == FluidGlassModalPresentation.Popover
  if (alert == null && entry.presentation == FluidGlassModalPresentation.Expand) {
    SideEffect { entry.menuHandOff?.onPress = if (FluidMenuReadiness.enabled) entry.readyOnPress else null }
  }
  val sourceJourney = rememberFluidModalSourceJourney(
    entry, enabled = !isPopover && !hasActions && !fluidModalSlidesUp(entry.presentation) &&
      entry.presentation != FluidGlassModalPresentation.ContextMenu,
    motion = when {
      alert?.confirmationCancel != null -> FluidModalSourceMotion.Confirmation
      alert != null -> FluidModalSourceMotion.Alert
      else -> FluidModalSourceMotion.Popover
    },
  )
  val restored = rememberFluidModalRestored(entry)
  // FY-73: la composizione che mostra il modale chiede di chiudere `fluid.modal.firstFrame` dopo il suo fotogramma (per
  // tutte e tre le famiglie). Senza una sezione aperta è un controllo e basta.
  if (entry.visible) {
    val view = LocalView.current
    SideEffect { entry.trace.awaitFirstFrame(view) }
  }
  when {
    alert != null -> FluidAlertLayer(entry, alert, backdrop, host, sourceJourney, restored)
    hasActions ->
      FluidMenuLayer(entry = entry, backdrop = backdrop, host = host)
    else -> FluidGlassModalPaneLayer(entry, backdrop, host, sourceJourney, export, restored)
  }
}

/**
 * M1b (R5, `review/R5/w2/opus.md` 2; scelta del 29/11: «è già al suo posto, senza rifare l'entrata») · Vero se questa voce
 * era in scena quando l'attività si è salvata e lo è di nuovo al suo primo fotogramma dopo la ricreazione (una rotazione in
 * un'app senza `configChanges`, come PampAI e Pampa Mail; il tema, la lingua). Allora il foglio, il foglio di condivisione,
 * il pop-up o l'avviso partono **al loro posto**, velo compreso, come su iPhone dove una rotazione non ripresenta niente.
 * Prima le molle nascevano a zero e ogni modale aperto rifaceva la sua entrata (il visore risaliva dal fondo).
 *
 * Il segno si salva col nome della voce (F8.29, [FluidModalSavedState]): una voce senza nome, o che nasce chiusa, parte
 * come sempre. Letto una volta, alla nascita del layer: dopo, ogni apertura è un'apertura vera.
 */
@Composable
private fun rememberFluidModalRestored(entry: FluidGlassModalEntry): Boolean {
  if (entry.saved == null) return false
  // [0]: la voce era in scena all'ultima composizione, cioè quando l'attività si è salvata. Un array e non uno stato: si
  // scrive in composizione senza ricomporre nessuno, e il salvataggio legge il valore di quel momento.
  val shown = androidx.compose.runtime.saveable.rememberSaveable { booleanArrayOf(false) }
  val restored = remember { shown[0] && Snapshot.withoutReadObservation { entry.visible } }
  shown[0] = entry.visible
  return restored
}

@Composable
private fun FluidGlassModalPaneLayer(
  entry: FluidGlassModalEntry,
  backdrop: GlassBackdropState?,
  host: FluidGlassModalHostState,
  sourceJourney: FluidSourceJourney?,
  export: GlassBackdropState?,
  /** M1b · La voce era aperta prima della ricreazione dell'attività: parte al suo posto ([rememberFluidModalRestored]). */
  restored: Boolean = false,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val isPopover = entry.presentation == FluidGlassModalPresentation.Popover
  val popoverMorph = if (isPopover) remember { FluidPopoverMorphState(restored) } else null
  val popoverSource = rememberFluidPopoverSourceLease(entry, enabled = isPopover)
  // 0 = at the anchor's size, 1 = at its own. What "0" actually means in pixels is solved by the
  // layout below, per axis, from the two rectangles. M1b: a restored entry starts at its own.
  val start = if (restored) 1f else 0f
  val scaleX = remember { Animatable(start) }
  val verticalScale = remember { Animatable(start) }
  val fade = remember { Animatable(start) }
  // M1b (29/11, dal tablet su M1: «lo scattino d'assestamento») · Un foglio sale sulla molla 0,74 / 260, che supera la
  // cima del 3% e torna sotto di 0,03² ≈ 0,1% prima di fermarsi. Il foglio taglia la corsa a 1, quindi il superamento non
  // si vedeva, ma il rimbalzo sì: ~300 ms dopo l'arrivo il contenuto scendeva di 2 px (1 nei fogli a metà) per ~80 ms e
  // tornava su di colpo quando la molla si dichiarava ferma. Qui la molla si ferma la prima volta che tocca la cima: fino
  // all'arrivo la corsa è la stessa al pixel, dopo resta in cima (i contenitori non rimbalzano). Solo per ciò che sale dal
  // basso: il pop-up vuole il suo superamento.
  val slidesUp = fluidModalSlidesUp(entry.presentation)
  val scaleY = remember(verticalScale, slidesUp) {
    verticalScale.apply { updateBounds(upperBound = if (slidesUp) 1f else null) }
  }

  // Fluid Engine, 1.9.5: tutto quello che nasce da un'ancora (pop-up con origine, Expand) apre la
  // finestra di Fluid-physics — la sagoma viaggia dall'ancora al pannello con la rifrazione
  // addosso. Il menu contestuale resta com'era, per scelta: la sua riga sollevata e' gia' la sua
  // storia. Il foglio pure.
  val journeyMode = backdrop != null &&
    entry.presentation != FluidGlassModalPresentation.ContextMenu &&
    !fluidModalSlidesUp(entry.presentation)

  LaunchedEffect(entry.visible, reducedMotion) {
    if (popoverMorph != null) {
      popoverSource?.onVisibilityChanged(entry.visible)
      // Decide il percorso effettivo: senza una sorgente risolta il viaggio parte dall'origine, qualunque overload.
      popoverMorph.animate(
        entry.visible, reducedMotion,
        geometricOrigin = entry.visible && !reducedMotion && backdrop != null &&
          popoverSource == null && entry.origin() != null,
      )
      return@LaunchedEffect
    }
    // R4 · Una voce mai aperta (o gia' chiusa del tutto) non ha niente da animare. Animare la dissolvenza da 0 a 0 la
    // teneva «in corsa» per tutta la sua durata, e intanto [exitFinished] era falso: il pannello intero (velo, vetro,
    // contenuto) si componeva nascosto per un centinaio di millisecondi a ogni voce nuova, cioe' a ogni `FluidPickerRow`
    // che entra in composizione, anche scorrendo una lista lunga.
    if (!entry.visible && fade.value == 0f && scaleX.value == 0f && scaleY.value == 0f) return@LaunchedEffect
    // M1b: una voce aperta e gia' al suo posto (quella ritrovata dopo la ricreazione) non ha un'entrata da fare.
    if (entry.visible && fade.value == 1f && scaleX.value == 1f && scaleY.value == 1f) return@LaunchedEffect
    if (reducedMotion) {
      scaleX.snapTo(if (entry.visible) 1f else 0f)
      scaleY.snapTo(if (entry.visible) 1f else 0f)
      fade.snapTo(if (entry.visible) 1f else 0f)
      return@LaunchedEffect
    }
    if (entry.visible && entry.presentation == FluidGlassModalPresentation.Popover) {
      // Il popover con sorgente guida da sé il contorno e l'inchiostro. Senza sorgente si
      // parte dal perno di sempre, sugli stessi orologi di apertura.
      withContext(fluidSteadyFrames(coroutineContext)) {
        launch {
          fade.animateTo(1f, FluidMotion.fadeIn(FluidMotion.ContextMenuFocusMillis))
        }
        if (sourceJourney == null) {
          launch { scaleX.animateTo(1f, FluidMotion.PopoverTravelOpen) }
          launch { scaleY.animateTo(1f, FluidMotion.PopoverTravelOpen) }
        }
      }
    } else if (entry.visible) {
      // Opacity arrives well before the geometry finishes. Tying them together makes the pop-up
      // fade *in* as it grows, which reads as a dissolve; separating them lets the shape do the
      // arriving while the content is already legible.
      launch { fade.animateTo(1f, FluidMotion.fadeIn(FluidMotion.PopoverFadeInMillis)) }
      if (journeyMode && entry.origin() != null) {
        // Nessun colpo qui (3.0): un momento, un evento, e il momento e' il tocco sulla riga, che il
        // suo colpo ce l'ha gia'. Il layer che suonava Open si sommava a quello di chi apriva.
        // La formula, detta parola per parola: ACCELERAZIONE CONTINUA finche' non raggiunge il
        // bordo, poi oltre, frena, e torna alla posizione finale. Quindi: una rincorsa tutta in
        // ease-in che copre quasi l'intero viaggio ancora in accelerazione, e una molla che ne
        // eredita la velocita' — l'oltrepasso e' slancio vero, non un calcio dato alla fine.
        launch {
          scaleX.animateTo(FluidMotion.PopoverWindowRunUpEnd, FluidMotion.PopoverWindowRunUp)
          scaleX.animateTo(1f, FluidMotion.PopoverWindowSettleX)
        }
        launch {
          scaleY.animateTo(FluidMotion.PopoverWindowRunUpEnd, FluidMotion.PopoverWindowRunUp)
          scaleY.animateTo(1f, FluidMotion.PopoverWindowSettleY)
        }
      } else {
        launch { scaleX.animateTo(1f, FluidMotion.PopoverOpenX) }
        launch { scaleY.animateTo(1f, FluidMotion.PopoverOpenY) }
      }
    } else if (journeyMode && entry.origin() != null) {
      // La chiusura della finestra e' UN gesto: la sagoma rientra nella riga (piu' rigida che
      // altrove, cosi' atterra PRIMA che la dissolvenza finisca) e l'immagine della riga le
      // riappare dentro strada facendo — quando il layer si smonta, quello che c'e' sotto e'
      // gia' identico. La versione morbida chiudeva la dissolvenza con la sagoma ancora a meta'
      // corsa: il pannello svaniva PER ARIA e la riga ricompariva di colpo — "fa degli effetti
      // pop", ed era vero.
      launch { fade.animateTo(0f, FluidMotion.fadeOut(FluidMotion.PopoverWindowFadeOutMillis)) }
      launch { scaleX.animateTo(0f, FluidMotion.PopoverWindowExit) }
      launch { scaleY.animateTo(0f, FluidMotion.PopoverWindowExit) }
    } else {
      // Leaving is critically damped: an overshoot on the way out reads as the pop-up bouncing off
      // the screen rather than being put away. But not *stiff* — at 900 the pane crossed most of
      // its travel inside two frames while a 130 ms fade was still at full alpha, and what the eye
      // caught was a modal that vanished with its text and a scrim left standing alone. The exit
      // has to be one gesture: the pane shrinks back onto the row it came from *while* it fades,
      // and the scrim, which reads the same fade, leaves with it.
      launch { fade.animateTo(0f, FluidMotion.fadeOut(FluidMotion.PopoverFadeOutMillis)) }
      launch { scaleX.animateTo(0f, FluidMotion.PopoverExit) }
      launch { scaleY.animateTo(0f, FluidMotion.PopoverExit) }
    }
  }

  // Read through a lambda by whoever *draws*, never as a composed value. `fade.value` read here
  // subscribed this whole layer — scrim, lifted row, popover, its `Layout` — to every frame of
  // every arrival, and recomposing means re-measuring the modal's content: a paragraph-heavy
  // detail re-laid-out sixty times a second is precisely the stutter an entrance cannot have.
  // Composition needs exactly one coarse fact, and it is the boolean below.
  val presence: () -> Float = if (popoverMorph != null) {
    { popoverMorph.presence.value }
  } else {
    { fade.value }
  }

  // `derivedStateOf` recomputes on every animation frame but invalidates composition only when
  // the boolean flips — once per exit, instead of once per frame.
  //
  // **Solo il foglio aspetta le molle.** Per tutto il resto la verita' e' la dissolvenza, e
  // aspettare la coda della molla di scala era un difetto vero: l'opacita' arrivava a zero a 240 ms
  // e il layer restava fino a circa 590, con la riga ancorata ancora nascosta per tutto quel tempo.
  // Quello che si vedeva era un buco al posto della riga per un terzo di secondo, e poi la riga che
  // ricompariva di colpo. Il foglio invece *e'* la sua molla: la sua opacita' dipende da quanto ha
  // ancora da viaggiare, quindi li' la coda va aspettata.
  val waitsForSprings = fluidModalSlidesUp(entry.presentation)
  val exitFinished by remember(waitsForSprings, popoverMorph) {
    derivedStateOf {
      if (popoverMorph != null) {
        popoverMorph.exitFinished
      } else {
        fade.value <= 0.001f && !fade.isRunning && (!waitsForSprings || !scaleY.isRunning)
      }
    }
  }

  // Everything the exit still needs is held from the last frame the modal was open. These are
  // *values* — an actions list, a rectangle, a title — and values survive a dismissal. What CANNOT
  // be preserved this way is the content composable: a composable lambda is one mutable holder per
  // call site whose block the compiler swaps in place, so the reference kept here IS the fresh
  // lambda, captures and all. What keeps the pane full during the exit is therefore the *data*
  // overload of [FluidGlassModalPortal], which freezes the last shown item and hands it back to the
  // very same lambda.
  var lastContent by remember { mutableStateOf(entry.content) }
  var lastFooter by remember { mutableStateOf(entry.footer) }
  var lastOrigin by remember { mutableStateOf<Rect?>(null) }
  var lastPaneTitle by remember { mutableStateOf(entry.paneTitle) }
  // Tenuto come tutto il resto: alla chiusura la finestra deve continuare a essere del colore da
  // cui e' nata per tutto il viaggio di ritorno, non tornare grigia a meta' strada.
  var lastPaneTint by remember { mutableStateOf(entry.paneTint) }
  var lastPageColor by remember { mutableStateOf(entry.pageColor) }
  if (entry.visible) {
    lastContent = entry.content
    lastFooter = entry.footer
    lastOrigin = entry.origin()
    lastPaneTitle = entry.paneTitle
    lastPaneTint = entry.paneTint
    lastPageColor = entry.pageColor
    // Not only a context menu lifts its row out of the page: anything that morphs out of an anchor
    // does, because the pane is glass and the anchor would otherwise be legible through it.
    entry.lifted = true
  }

  // L'ancora VERA — la riga registrata da fluidExpandOrigin i cui limiti coincidono con l'origine.
  // Trovarla e' cio' che trasforma "un pannello compare dov'era la riga" in "la riga diventa il
  // pannello": la riga smette di disegnarsi nello stesso fotogramma in cui la finestra appare
  // sulla sua sagoma, e la sua immagine registrata parte col viaggio.
  var anchorNode by remember { mutableStateOf<FluidExpandAnchorNode?>(null) }
  if (entry.visible && popoverSource == null && sourceJourney == null && journeyMode && entry.presentation != FluidGlassModalPresentation.ContextMenu) {
    val origin = lastOrigin
    if (origin != null && anchorNode == null) {
      anchorNode = host.expandAnchors.firstOrNull { node ->
        (node.bounds.center - origin.center).getDistance() < 4f &&
          abs(node.bounds.width - origin.width) < 4f &&
          abs(node.bounds.height - origin.height) < 4f
      }
    }
    anchorNode?.hidden = true
  }
  DisposableEffect(entry) {
    onDispose { anchorNode?.hidden = false }
  }

  // R39 · P-74 · Il fuoco di un pannello che blocca la pagina (popover modale, foglio, pagina intera), prima del ritorno
  // qui sotto: la chiusura deve poter ridare il fuoco anche se il layer smette di comporsi.
  val inputModes = LocalInputModeManager.current
  val focusManager = LocalFocusManager.current
  val focus = remember(host, entry) { FluidModalFocusTrap(host, entry) }
  LaunchedEffect(entry.visible) {
    if (entry.visible) {
      if (!entry.blocksPage) return@LaunchedEffect
      // Prima di spostarlo: chi ha il fuoco adesso (il tasto che ha aperto) lo ricorda nel suo custode.
      focus.returnTo = host.saveFocus(except = focus.keeper)
      focus.backwards = false
      runCatching { focus.anchor.requestFocus() }
      // Con la tastiera il fuoco entra nel contenuto, sul primo elemento (come su iOS). In modalità tocco no: un campo di
      // testo prenderebbe il fuoco e aprirebbe la tastiera a schermo.
      if (inputModes.inputMode == InputMode.Keyboard) focus.enterFirst(focusManager)
    } else {
      focus.giveBack(keyboard = inputModes.inputMode == InputMode.Keyboard)
    }
  }

  // The fade is short and the springs are not, and a sheet slides out on the springs. Dropping
  // the layer the moment the alpha reached zero cut every exit in half.
  if (!entry.visible && (sourceJourney?.returned ?: exitFinished)) {
    // Whatever was lifted out of the page is handed back to it here, and not one frame earlier.
    SideEffect {
      popoverMorph?.markClosedAtRest()
      popoverSource?.release()
      entry.lifted = false
      entry.sheetBackground.undimmed = false
      entry.sheetBackground.dim = 1f
      anchorNode?.hidden = false
      anchorNode = null
    }
    return
  }

  // Predictive back drives the same retreat the drag does, so letting go halfway puts the modal
  // back where it was instead of jumping.
  var backProgress by remember { mutableFloatStateOf(0f) }
  FluidPredictiveBackHandler(enabled = entry.visible) { events ->
    try {
      events.collect { backProgress = it.progress.coerceIn(0f, 1f) }
      backProgress = 0f
      entry.onDismissRequest()
    } catch (_: CancellationException) {
      backProgress = 0f
    }
  }

  val scrimGlass = rememberGlassBackdrop()
  // The pop-up refracts the page *as the scrim left it* — dimmed and lightly frosted — not the raw
  // page. Handing it the page directly punches a clear hole straight through the scrim, which is
  // exactly what it looks like.
  val popoverBackdrop = if (backdrop != null) {
    rememberCombinedGlassBackdrop(backdrop, scrimGlass)
  } else {
    null
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      // Si registra il pannello finito, velo e contenuto compresi, prima del fratello che lo legge.
      // Lo strato conserva la registrazione anche quando si muove solo il foglio di sopra.
      .then(export?.layerBackdrop?.let { Modifier.graphicsLayer().scrimBackdrop(it) } ?: Modifier)
      .semantics { isTraversalGroup = true }
      .then(rememberFluidModalFocusModifier(focus)),
  ) {
    FluidPresentationScrim(
      entry = entry,
      backdrop = backdrop,
      exports = scrimGlass,
      // M1b (dal tablet su M1: il velo arrivava al 60–80% in un fotogramma) · Sotto un foglio il velo segue anche la corsa
      // del foglio, come Apple (WWDC25 284, il velo arriva col foglio): la dissolvenza da sola (110 ms) va sull'orologio
      // dei fotogrammi, e dopo il primo fotogramma caro del foglio (comporre il contenuto: 25–45 ms sul Tab S9) il primo
      // fotogramma visibile la trovava già a metà o oltre, col foglio ancora in fondo. La molla parte piano (≈15% a 40 ms)
      // e il velo con lei. Il foglio pagina la sua corsa la dà già al velo (`FluidSheetBackground.travel`, F8.27).
      // R6-C3b (Opus 3; scelta di Alessio del 30/11): e il dito che tira giù il foglio lo schiarisce
      // (`FluidSheetBackground.finger`); fino alla R6-C3b restava pieno finché il dito non lasciava.
      intensity = if (slidesUp && !entry.pageSheet) {
        {
          val finger = entry.sheetBackground.finger?.invoke() ?: 1f
          presence() * scaleY.value.coerceIn(0f, 1f) * (1f - backProgress * 0.6f) * finger.coerceIn(0f, 1f)
        }
      } else {
        { presence() * (1f - backProgress * 0.6f) }
      },
      // Anche un portale Sheet senza mode scurisce il primo foglio come FluidGlassSheet.
      plain = entry.mode != null || LocalFluidStackedSheet.current,
    )

    // An invisible focus target inside the overlay: without one, the first D-pad or keyboard move
    // after opening lands somewhere in the page underneath — the same failure the accessibility
    // rule on [fluidGlassModalObscured] is about.
    FluidModalFocusStart(focus)

    if (fluidModalSlidesUp(entry.presentation)) {
      CompositionLocalProvider(LocalFluidModalFocusTrap provides focus) {
        FluidGlassModalSheet(
          paneTitle = lastPaneTitle,
          visible = entry.visible,
          paneTint = lastPaneTint,
          pageColor = lastPageColor,
          backdrop = popoverBackdrop,
          // Sheets arrive by *travelling*, not by fading: the spring is the animation, and the alpha
          // only exists so the last few pixels of the exit do not pop.
          slide = { scaleY.value },
          backProgress = { backProgress },
          reducedMotion = reducedMotion,
          fullScreen = entry.presentation == FluidGlassModalPresentation.FullScreen,
          immersive = entry.immersive,
          onDismiss = entry.onDismissRequest,
          footer = lastFooter,
          content = lastContent,
          sheetBackground = entry.sheetBackground,
          page = entry.pageSheet,
        )
      }
      FluidModalFocusEnd(focus)
      return@Box
    }

    // Le azioni (menu contestuale, Expand) hanno il loro layer, `FluidMenuLayer`: qui arrivano solo
    // i pannelli di contenuto, anche quando dichiarano una di quelle presentazioni.
    val menu = entry.presentation == FluidGlassModalPresentation.ContextMenu
    val expand = entry.presentation == FluidGlassModalPresentation.Expand

    val popoverRadius = fluidPopoverRadiusOrDefault(entry.popoverRadius)
    val anchorRadiusPx = with(LocalDensity.current) {
      val origin = lastOrigin
      when {
        expand && origin != null ->
          // Il tasto Expand e' una capsula: la finestra parte dalla SUA sagoma, non da un rettangolo
          // qualsiasi — e' l'intera differenza fra "il tasto diventa il pannello" e "un pannello
          // compare dov'era il tasto".
          origin.height / 2f
        isPopover && origin != null ->
          // F8.140: un popover che nasce da un tasto a capsula o da una riga raggruppata parte dal
          // raggio coerente con la sua ancora (capsula piena per tasti bassi, raggio gruppo per righe).
          // P-71: col raggio del portale, se ne ha uno, così l'origine e il pannello parlano la stessa forma.
          popoverRadius.toPx().coerceAtMost(origin.minDimension / 2f)
        else -> FluidRadius.Control.toPx()
      }
    }
    CompositionLocalProvider(LocalFluidModalFocusTrap provides focus) {
      FluidAnchoredPopover(
        anchor = lastOrigin,
        paneTitle = lastPaneTitle ?: if (menu || expand) LocalFluidLabels.current.actions else null,
        // Il menu contestuale no: il colore sta sulla riga sollevata, che e' l'oggetto. Una lista di
        // azioni tinta come la cosa da cui nasce diventa il secondo oggetto colorato della scena, e
        // a quel punto non si capisce piu' quale dei due si stia guardando.
        paneTint = if (menu) null else lastPaneTint,
        backdrop = popoverBackdrop,
        compact = menu || expand,
        // Tutto quello che nasce da un'ancora si apre **sopra di lei**, tranne il menu contestuale:
        // quello ha la riga sollevata li' accanto, e crescere sopra la riga significherebbe coprire
        // proprio l'oggetto che il sollevamento sta presentando.
        overAnchor = !menu,
        anchorRadiusPx = anchorRadiusPx,
        outgoing = anchorNode?.layer,
        windowBackdrop = backdrop,
        open = { entry.visible },
        presence = presence,
        growth = { scaleX.value },
        growthCross = { scaleY.value },
        retreat = { backProgress },
        sourceJourney = sourceJourney,
        modal = entry.blocksPage,
        parallelHitArea = entry.outsideTapArea.takeIf { !entry.blocksPage },
        popoverMorph = popoverMorph,
        popoverSource = popoverSource,
        popoverRadius = popoverRadius,
      ) {
        lastContent()
      }
    }
    FluidModalFocusEnd(focus)
  }
}

/**
 * R39 · P-74 · Il fuoco di un pannello che blocca la pagina: l'ancora (sentinella d'inizio), la sentinella di fine, il
 * custode del pannello (per un modale aperto sopra di lui) e i custodi a cui ridare il fuoco alla chiusura.
 *
 * Solo API pubbliche di Compose: le sentinelle sono due `focusable` da 1 dp ai due capi del contenuto, e il fuoco ci
 * passa sopra con `moveFocus` (come le trappole del fuoco del web). Le mosse si fanno in una coroutine, dopo il cambio di
 * fuoco che le ha chieste, e ognuna ricontrolla che il fuoco sia ancora lì.
 */
/** R40-B2 · D2 · La trappola del fuoco del pannello che racchiude questo contenuto (es. `FluidSheetPages`). */
internal val LocalFluidModalFocusTrap = staticCompositionLocalOf<FluidModalFocusTrap?> { null }

internal class FluidModalFocusTrap(private val host: FluidGlassModalHostState, internal val entry: FluidGlassModalEntry) {
  val anchor = FocusRequester()
  val end = FocusRequester()
  val keeper = FluidModalFocusKeeper(owner = this)
  var anchorFocused = false
  var endFocused = false

  /** Il pannello (un suo discendente) ha il fuoco. */
  var holds = false

  /** L'ultimo Tab dentro il pannello era all'indietro (Maiusc+Tab). */
  var backwards = false

  /** I custodi che avevano il fuoco quando il pannello si è aperto. */
  var returnTo: List<FluidModalFocusKeeper> = emptyList()

  /**
   * L'ultimo tasto premuto è una freccia: cerca il bersaglio più vicino, e le due sentinelle non sono un posto dove
   * fermarsi. Senza, dall'ultimo tasto di un avviso «giù» portava il fuoco su un punto invisibile.
   */
  var arrows = false

  /** Come il pannello riprende il fuoco quando si chiude quello che lo copriva. Null: con l'ancora, senza accendere campi. */
  var refocus: (() -> Unit)? = null

  /**
   * R40-B2 · D2 · Ripresa del fuoco delegata al contenuto (es. `FluidSheetPages`) quando `keeper.restore()` fallisce
   * perché la pagina in cima è cambiata mentre il fuoco era nel modale sopra. Restituisce vero se ha gestito il fuoco.
   */
  var recover: ((keyboard: Boolean) -> Boolean)? = null

  /**
   * Il pannello trattiene il fuoco solo se è aperto, blocca la pagina ed è quello in cima (un menu o un popover aperto
   * da lui deve poterlo prendere). Letto al momento, nei gestori del fuoco: non ricompone niente.
   */
  fun trapping(): Boolean = entry.visible && entry.blocksPage && onTop()

  fun onTop(): Boolean = host.topEntry() === entry

  /** Il modale che copre questo pannello, se ce n'è uno. */
  fun coveredBy(): FluidGlassModalEntry? = host.blockingEntry()?.takeIf { it !== entry && it.openedAt > entry.openedAt }

  /** Il fuoco va all'ancora: nel pannello, senza accendere nessun controllo. */
  fun rest() {
    backwards = false
    arrows = false
    runCatching { anchor.requestFocus() }
  }

  /** Un Tab o una freccia premuti sotto questo pannello: il fuoco entra qui, dal capo giusto. Vero se l'ha preso. */
  fun takeOver(event: KeyEvent, focusManager: FocusManager): Boolean {
    rest()
    if (event.key == Key.Tab && event.isShiftPressed) wrapToLast(focusManager) else enterFirst(focusManager)
    return true
  }

  fun attach() {
    entry.focusTrap = this
    host.focusKeepers += keeper
  }

  fun detach() {
    host.focusKeepers -= keeper
    // L'host può uscire dalla composizione a modale ancora aperto: nessuno deve più passargli i tasti.
    if (entry.focusTrap === this) entry.focusTrap = null
  }

  fun answersEscape(): Boolean = entry.visible && onTop()

  fun forgetEscape() {
    host.escapeDown = null
  }

  /** Da dove passa Indietro, scritto dal contorno del pannello. */
  var dispatcher: () -> androidx.activity.OnBackPressedDispatcher? = { null }

  /**
   * Esc, da chiunque arrivi: il pannello, il contenuto che ha il cursore sotto di lui, o la finestra se nessuno ha il
   * fuoco. Vale Indietro al rilascio, con gli stessi gestori, compresi quelli del contenuto. Vero se Esc è di questo
   * pannello: pressione e rilascio si consumano tutti e due, per non avere un secondo Indietro dal sistema.
   */
  fun escape(type: KeyEventType): Boolean {
    if (!answersEscape()) return false
    host.escape(entry, type, dispatcher())
    return true
  }

  /**
   * Alla chiusura, se il fuoco era ancora nel pannello: con la tastiera torna dov'era prima dell'apertura; altrimenti (o se
   * quel posto non c'è più) va al modale rimasto aperto sotto, come dice il suo [refocus]: un avviso torna com'era
   * all'apertura, un foglio lo riceve sull'ancora, senza accendere nessun campo. Con un modale ancora aperto sotto il fuoco
   * torna solo lì, mai nella pagina che quello copre. Senza, non lo prende nessuno.
   */
  fun giveBack(keyboard: Boolean) {
    // R40-B2 · D5: se questo pannello non ha il fuoco (es. foglio chiuso nello stesso fotogramma dell'avviso sopra),
    // conserva `returnTo` così l'avviso può risalire la catena dei custodi fino alla pagina o al modale rimasto aperto.
    if (!holds) return
    val keepers = returnTo
    returnTo = emptyList()
    val below = host.blockingEntry()
    val places = resolveKeepers(keepers, below)
    if (keyboard && places.any { it.restore() }) return
    below?.focusTrap?.let { trap ->
      // R40-B2 · D2: lascia decidere a `FluidSheetPages` (`takeBack()` / `land()`) prima di ripiegare su `rest()`.
      if (trap.recover?.invoke(keyboard) == true) return
      trap.refocus?.invoke() ?: trap.rest()
    }
  }

  private fun resolveKeepers(
    initial: List<FluidModalFocusKeeper>,
    below: FluidGlassModalEntry?,
  ): List<FluidModalFocusKeeper> {
    val out = ArrayList<FluidModalFocusKeeper>(initial.size)
    val visited = HashSet<FluidModalFocusKeeper>()
    val queue = ArrayDeque(initial)
    while (queue.isNotEmpty()) {
      val k = queue.removeFirst()
      if (!visited.add(k)) continue
      val owner = k.owner
      // R40-B2 · D5: un portale composto condizionalmente esce tramite `unregister` (tolto da `host.entries` e staccato
      // dal `focusTrap`) senza azzerare `entry.visible`; consideriamo chiuso il proprietario in tutti e tre i casi.
      val ownerClosed = owner != null &&
        (!owner.entry.visible || owner.entry !in host.entries || owner.entry.focusTrap !== owner)
      when {
        below != null -> if (k === below.focusTrap?.keeper) out += k
          else if (ownerClosed) queue.addAll(owner.returnTo)
        owner == null -> out += k
        ownerClosed -> queue.addAll(owner.returnTo)
      }
    }
    return out
  }

  /** Dall'ancora al primo elemento del contenuto; se non ce n'è nessuno, il fuoco resta sull'ancora. */
  fun enterFirst(focusManager: FocusManager) {
    if (!anchorFocused) return
    backwards = false
    runCatching { focusManager.moveFocus(FocusDirection.Next) }
    if (endFocused) runCatching { anchor.requestFocus() }
  }

  /** Il Tab dall'ultimo elemento è arrivato alla sentinella di fine: il fuoco torna al primo. */
  fun wrapToFirst(focusManager: FocusManager) {
    if (!endFocused) return
    if (!trapping()) return
    arrows = false
    runCatching { anchor.requestFocus() }
    enterFirst(focusManager)
  }

  /** Maiusc+Tab dal primo elemento è arrivato all'ancora: il fuoco va all'ultimo (se non ce n'è nessuno, resta qui). */
  fun wrapToLast(focusManager: FocusManager) {
    backwards = false
    if (!anchorFocused || !trapping()) return
    runCatching { end.requestFocus() }
    if (!endFocused) return
    runCatching { focusManager.moveFocus(FocusDirection.Previous) }
    // Il contenuto non ha niente da prendere il fuoco: torna all'ancora.
    if (endFocused) runCatching { anchor.requestFocus() }
  }
}

/** Tab e frecce: i tasti che spostano il fuoco. Solo la pressione. */
private fun KeyEvent.movesFocus(): Boolean = type == KeyEventType.KeyDown &&
  (key == Key.Tab || key == Key.DirectionUp || key == Key.DirectionDown || key == Key.DirectionLeft || key == Key.DirectionRight)

/**
 * R39 · P-74 · Il contorno di un pannello dell'host (popover, foglio, pagina intera, avviso) per la tastiera: ne trattiene
 * Tab e frecce, tiene il fuoco quando il contenuto lo lascia, e porta Esc a Indietro. Lo registra anche come custode: un
 * modale aperto sopra di lui gli ridà il fuoco alla chiusura.
 */
@Composable
internal fun rememberFluidModalFocusModifier(focus: FluidModalFocusTrap): Modifier {
  val focusManager = LocalFocusManager.current
  val dispatcher by rememberUpdatedState(
    androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher,
  )
  DisposableEffect(focus) {
    focus.dispatcher = { dispatcher }
    focus.attach()
    onDispose { focus.detach() }
  }
  // Il primo tasto dopo il dito può non trovare il fuoco da nessuna parte, o trovarlo in una pagina che non sa dei modali:
  // Esc allora non arriva al pannello, e lo si prende quando nessuno nella finestra l'ha usato. Risponde solo quello in cima.
  val view = LocalView.current
  DisposableEffect(view, focus) {
    val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
      KeyEvent(event).let { it.key == Key.Escape && focus.escape(it.type) }
    }
    ViewCompat.addOnUnhandledKeyEventListener(view, listener)
    onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
  }
  return remember(focus, focusManager) {
    Modifier
      .focusProperties {
        // Sotto un altro modale ci si arriva solo su richiesta dell'app, non col Tab o con le frecce dell'altro.
        onEnter = { if (requestedFocusDirection != FocusDirection.Enter && focus.coveredBy() != null) cancelFocusChange() }
        onExit = {
          if (focus.trapping()) when (requestedFocusDirection) {
            // L'app chiede il fuoco altrove, di solito mentre chiude il pannello: passa.
            FocusDirection.Enter -> Unit
            // Un campo lascia il cursore (Fine, Cerca): lo perde, ma il fuoco resta nel pannello, sull'ancora. Senza, il
            // Tab dopo ripartirebbe dalla pagina sotto ed Esc non arriverebbe qui.
            FocusDirection.Exit -> focus.rest()
            else -> cancelFocusChange()
          }
        }
      }
      .onFocusChanged { focus.holds = it.hasFocus }
      .onPreviewKeyEvent { event ->
        focus.arrows = event.movesFocus() && event.key != Key.Tab
        // Un modale aperto col dito può lasciare il cursore qui sotto: il primo Esc è il suo, come Indietro.
        if (event.key == Key.Escape && focus.coveredBy()?.focusTrap?.escape(event.type) == true) return@onPreviewKeyEvent true
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        // Ogni pressione di Esc comincia da capo: se la usa il contenuto, il suo rilascio non chiude il pannello.
        if (event.key == Key.Escape) focus.forgetEscape()
        // Il verso dell'ultimo Tab, per la sentinella d'inizio: Maiusc+Tab dal primo elemento torna sull'ultimo.
        if (event.key == Key.Tab) focus.backwards = event.isShiftPressed
        // Come Esc, anche Tab e frecce vanno al modale che sta sopra.
        val above = if (event.movesFocus()) focus.coveredBy()?.focusTrap else null
        when {
          above != null -> above.takeOver(event, focusManager)
          // Dall'ancora (dopo «Fine») indietro non c'è niente: il giro passa subito all'ultimo.
          focus.backwards && focus.anchorFocused && focus.trapping() -> {
            focus.wrapToLast(focusManager)
            true
          }
          else -> false
        }
      }
      .onKeyEvent { event -> event.key == Key.Escape && focus.escape(event.type) }
      .focusRequester(focus.keeper.requester)
      .focusGroup()
  }
}

/**
 * Il primo figlio del pannello: l'ancora da 1 dp che prende il fuoco all'apertura.
 *
 * A11-E27 · Non è un nodo di TalkBack (era un quadratino senza nome dove TalkBack si fermava); il fuoco della tastiera ci
 * arriva come prima. P-74 · È anche la sentinella d'inizio della trappola: Maiusc+Tab dal primo elemento del contenuto
 * arriva qui, e il fuoco passa all'ultimo.
 */
@Composable
internal fun FluidModalFocusStart(focus: FluidModalFocusTrap) {
  val focusManager = LocalFocusManager.current
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  Box(
    modifier = Modifier
      .size(1.dp)
      .semantics { hideFromAccessibility() }
      .focusProperties { canFocus = !focus.arrows }
      .onFocusChanged { state ->
        focus.anchorFocused = state.isFocused
        if (state.isFocused && focus.backwards) scope.launch { focus.wrapToLast(focusManager) }
      }
      .focusRequester(focus.anchor)
      .focusable(),
  )
}

/**
 * P-74 · L'ultimo figlio del pannello, la sentinella di fine: il Tab dall'ultimo elemento arriva qui, e il fuoco torna al
 * primo. Si può raggiungere solo mentre il pannello trattiene il fuoco; per TalkBack non c'è.
 */
@Composable
internal fun FluidModalFocusEnd(focus: FluidModalFocusTrap) {
  val focusManager = LocalFocusManager.current
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  Box(
    modifier = Modifier
      .size(1.dp)
      .semantics { hideFromAccessibility() }
      .focusProperties { canFocus = focus.trapping() && !focus.arrows }
      .onFocusChanged { state ->
        focus.endFocused = state.isFocused
        if (state.isFocused) scope.launch { focus.wrapToFirst(focusManager) }
      }
      .focusRequester(focus.end)
      .focusable(),
  )
}

/**
 * Sotto un foglio la sorgente dello scrim è un colore, campionato dal vetro alla forza del fotogramma.
 *
 * Un foglio scurisce la pagina di più degli altri modali ([fluidSheetDimColor], 23% come Apple, contro il 12% di
 * avvisi e popover modali) e del tanto che il foglio dice ([FluidSheetBackground.dim]): oltre la soglia di
 * `undimmedUpTo` il velo cresce con l'altezza del foglio. La frazione si legge solo qui nel disegno, così un foglio
 * trascinato ridisegna lo scrim e non lo ricompone.
 */
@Composable
internal fun FluidPresentationScrim(
  entry: FluidGlassModalEntry,
  backdrop: GlassBackdropState?,
  exports: GlassBackdropState,
  intensity: () -> Float,
  plain: Boolean,
) {
  if (!plain) {
    if (entry.blocksPage) {
      val dismissFromScrim = remember(entry) { { if (entry.dismissOnClickOutside) entry.onDismissRequest() } }
      FluidGlassModalScrim(backdrop, exports, intensity, entry.visible, dismissFromScrim)
    }
    return
  }
  if (entry.mode == FluidPresentationMode.Parallel || entry.inlineConfirmation) return
  val dark = GlassDefaults.isDarkSurface()
  val sheet = entry.presentation == FluidGlassModalPresentation.Sheet
  val tint = if (sheet) fluidSheetDimColor(dark) else GlassPaintedScrim.color(dark)
  Box(
    Modifier.fillMaxSize()
      .then(if (entry.visible && entry.blocksPage) Modifier.pointerInput(entry) {
        detectTapGestures { if (entry.dismissOnClickOutside) entry.onDismissRequest() }
      } else Modifier)
      .then(exports.layerBackdrop?.let { Modifier.scrimBackdrop(it) } ?: Modifier)
      .drawBehind {
        if (entry.blocksPage) {
          // F8.27: sotto un foglio pagina il velo segue la corsa del foglio (la salita, il dito, l'uscita), come Apple.
          val dim = if (sheet) (entry.sheetBackground.travel?.invoke() ?: entry.sheetBackground.dim).coerceIn(0f, 1f) else 1f
          drawRect(tint.copy(alpha = tint.alpha * intensity().coerceIn(0f, 1f) * dim))
        }
      },
  )
}

internal class FluidModalHitArea {
  var bounds: Rect = Rect.Zero
}

/**
 * Riserva i tap sulla superficie al pannello anche nei punti privi di azioni. F8.95: è anche ciò che fa del pannello un
 * punto dell'host che il tocco colpisce, quindi un tocco sul pannello non scende all'osservatore e alla pagina sotto.
 */
internal fun Modifier.fluidParallelModalPanel(): Modifier =
  pointerInput(Unit) { detectTapGestures { } }

/** F8.95 · Dove sta la radice dell'host: i limiti del pannello parallelo ([FluidModalHitArea]) sono nelle sue coordinate. */
internal class FluidModalHostSpace {
  var coordinates: LayoutCoordinates? = null
}

private object FluidParallelOutsideTapsKey {
  override fun toString(): String = "fluid:parallel-outside-taps"
}

/**
 * F8.95 · L'osservatore del tocco fuori da un modale parallelo: una scatola vuota grande quanto la finestra, **sorella** di
 * ciò su cui il tocco deve continuare (la pagina, o il modale sotto il pannello parallelo) e sotto il pannello. Compose
 * divide il tocco coi fratelli solo nel livello del nodo che lo chiede: per questo sta accanto alla pagina, non dentro
 * l'host. Il pannello è sopra di lei (è dell'host, o sta più in alto nell'host): un tocco sul pannello non arriva qui.
 *
 * F8.101 · Di serie non divide niente: la scatola è colpita in ogni punto fuori dal pannello, e Compose si ferma lì.
 */
@Composable
private fun FluidParallelOutsideTaps(element: FluidParallelModalTapElement) {
  Box(Modifier.fillMaxSize().then(element))
}

private data class FluidParallelModalTapElement(
  val area: FluidModalHitArea,
  val slop: Float,
  val onDismiss: () -> Unit,
  val space: FluidModalHostSpace,
  /** F8.101 · [FluidOutsideTouch.PassThrough]: il tocco fuori arriva anche a ciò che sta sotto. */
  val passThrough: Boolean,
) : ModifierNodeElement<FluidParallelModalTapNode>() {
  override fun create() = FluidParallelModalTapNode(area, slop, onDismiss, space, passThrough)
  override fun update(node: FluidParallelModalTapNode) {
    node.area = area
    node.slop = slop
    node.onDismiss = onDismiss
    node.space = space
    if (node.passThrough != passThrough) {
      node.passThrough = passThrough
      node.onCancelPointerInput()
    }
  }
  override fun InspectorInfo.inspectableProperties() { name = "fluidParallelModalOutsideTap" }
}

private class FluidParallelModalTapNode(
  var area: FluidModalHitArea,
  var slop: Float,
  var onDismiss: () -> Unit,
  var space: FluidModalHostSpace,
  var passThrough: Boolean,
) : Modifier.Node(), PointerInputModifierNode {
  private var pointer: PointerId? = null
  private var origin = Offset.Zero

  /** F8.101 · Un gesto cominciato fuori che questo nodo tiene per sé ([FluidOutsideTouch.Dismiss]). */
  private var held = false

  override fun sharePointerInputWithSiblings(): Boolean = passThrough

  /** [position] (nelle coordinate di questo nodo) in quelle della radice dell'host, dove stanno i limiti del pannello. */
  private fun inHost(position: Offset): Offset {
    val host = space.coordinates?.takeIf { it.isAttached } ?: return position
    val own = requireLayoutCoordinates()
    return if (own.isAttached) host.localPositionOf(own, position) else position
  }

  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
    if (pass != PointerEventPass.Initial) return
    if (!passThrough) {
      holdOutsideGesture(pointerEvent)
      return
    }
    val change = pointerEvent.changes.singleOrNull() ?: run { onCancelPointerInput(); return }
    val position = inHost(change.position)
    if (!change.previousPressed && change.pressed) {
      pointer = change.id.takeIf { !area.bounds.contains(position) }
      origin = position
    } else if (pointer == change.id) {
      if ((position - origin).getDistance() > slop) onCancelPointerInput()
      if (!change.pressed && pointer != null) {
        onCancelPointerInput()
        if (!area.bounds.contains(position)) onDismiss()
      }
    }
  }

  /**
   * F8.101 · [FluidOutsideTouch.Dismiss]: il gesto che comincia fuori dal pannello è di questo nodo dal primo dito
   * all'ultimo, e chiude il compito quando tutte le dita si sollevano (un tocco, una pressione lunga, uno scorrimento).
   * Sotto non c'è nessuno a riceverlo (il nodo non divide); ogni cambio si consuma anche per chi sta sopra nell'albero
   * (un antenato che scorre o che chiude la tastiera al tocco), che lo legge dopo, nel passaggio principale.
   * Un punto dentro i limiti del pannello che il pannello non prende (un angolo fuori dalla sagoma tonda) non chiude.
   */
  private fun holdOutsideGesture(pointerEvent: PointerEvent) {
    val changes = pointerEvent.changes
    if (changes.isEmpty()) return
    if (!held) {
      val down = changes.firstOrNull { !it.previousPressed && it.pressed } ?: return
      held = true
      pointer = down.id.takeIf { !area.bounds.contains(inHost(down.position)) }
    }
    changes.forEach { it.consume() }
    if (changes.none { it.pressed }) {
      val dismiss = pointer != null
      onCancelPointerInput()
      if (dismiss) onDismiss()
    }
  }

  override fun onCancelPointerInput() {
    pointer = null
    held = false
  }
}

/**
 * R39 · FY-73 · Le sezioni `Trace` **asincrone** dei modali, per separare nelle tracce Perfetto il costo dell'app da quello
 * dell'engine. Tre nomi, e per ogni modale un identificativo suo (il `cookie` della sezione, sempre nuovo):
 * - [Open], `fluid.modal.open`: dalla richiesta di apertura (la voce diventa visibile) a quella di chiusura;
 * - [FirstFrame], `fluid.modal.firstFrame`: dalla richiesta di apertura al primo fotogramma disegnato col modale (si chiude
 *   subito dopo quel fotogramma, sul filo principale);
 * - [Close], `fluid.modal.close`: dalla richiesta di chiusura alla fine dell'uscita (la voce non ha più pixel sullo schermo).
 *
 * Solo da API 29 (`Trace.beginAsyncSection` c'è da lì); prima, niente. A tracciamento spento (`Trace.isEnabled()` falso)
 * nessuna chiamata: la sola spesa è quella lettura, all'apertura e alla chiusura di un modale, mai per fotogramma. Si chiude
 * solo quello che si è aperto: un tracciamento acceso a modale già aperto ne vede solo la chiusura.
 */
internal object FluidModalTrace {
  const val Open = "fluid.modal.open"
  const val FirstFrame = "fluid.modal.firstFrame"
  const val Close = "fluid.modal.close"

  /** Il tracciatore: quello di Android di serie, uno finto nelle prove di unità. */
  interface Backend {
    val enabled: Boolean
    fun begin(name: String, cookie: Int)
    fun end(name: String, cookie: Int)
  }

  private object Platform : Backend {
    override val enabled: Boolean get() = Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()

    override fun begin(name: String, cookie: Int) {
      if (Build.VERSION.SDK_INT >= 29) Trace.beginAsyncSection(name, cookie)
    }

    override fun end(name: String, cookie: Int) {
      if (Build.VERSION.SDK_INT >= 29) Trace.endAsyncSection(name, cookie)
    }
  }

  @Volatile internal var backend: Backend = Platform

  private val cookies = AtomicInteger(0)

  fun nextCookie(): Int = cookies.incrementAndGet()
}

/**
 * R39 · FY-73 · Le sezioni di una voce dell'host ([FluidGlassModalEntry.trace]). Le chiamate arrivano dal filo principale
 * (le scritture di `visible` e `lifted`, il fotogramma dopo la composizione).
 */
internal class FluidModalTraceSpan {
  private var cookie = 0
  private var open = false
  private var firstFrame = false
  private var close = false
  private var framePosted = false

  /** La voce è diventata visibile: comincia `open` e `firstFrame`, con un identificativo nuovo. */
  fun opened() {
    endClose()
    framePosted = false
    val backend = FluidModalTrace.backend
    if (!backend.enabled) return
    cookie = FluidModalTrace.nextCookie()
    backend.begin(FluidModalTrace.Open, cookie)
    open = true
    backend.begin(FluidModalTrace.FirstFrame, cookie)
    firstFrame = true
  }

  /** Il primo fotogramma col modale è disegnato: finisce `firstFrame` (le volte dopo, niente). */
  fun firstFrameDrawn() {
    if (!firstFrame) return
    firstFrame = false
    FluidModalTrace.backend.end(FluidModalTrace.FirstFrame, cookie)
  }

  /**
   * Chiede di chiudere `firstFrame` dopo il fotogramma in corso: la chiama l'host in un `SideEffect` della composizione che
   * mostra il modale; il messaggio arriva al filo principale dopo il disegno di quel fotogramma. Senza una sezione aperta
   * non fa niente (nemmeno il messaggio).
   */
  fun awaitFirstFrame(view: View) {
    if (!firstFrame || framePosted) return
    framePosted = true
    val expected = cookie
    view.post { if (cookie == expected) firstFrameDrawn() }
  }

  /** La voce si chiude: finiscono `open` (e `firstFrame`, se il fotogramma non è arrivato) e comincia `close`. */
  fun closing(onScreen: Boolean) {
    firstFrameDrawn()
    val backend = FluidModalTrace.backend
    if (open) {
      open = false
      backend.end(FluidModalTrace.Open, cookie)
    }
    if (close || !backend.enabled) return
    if (cookie == 0) cookie = FluidModalTrace.nextCookie()
    backend.begin(FluidModalTrace.Close, cookie)
    close = true
    // Una voce che non è mai salita sullo schermo non ha un'uscita da aspettare.
    if (!onScreen) endClose()
  }

  /** L'uscita è finita: finisce `close`. */
  fun exited() = endClose()

  /** La voce se ne va: finisce tutto quello che è ancora aperto. */
  fun dispose() {
    firstFrameDrawn()
    if (open) {
      open = false
      FluidModalTrace.backend.end(FluidModalTrace.Open, cookie)
    }
    endClose()
  }

  private fun endClose() {
    if (!close) return
    close = false
    FluidModalTrace.backend.end(FluidModalTrace.Close, cookie)
    // Il prossimo giro (una nuova apertura, o una chiusura a tracciamento acceso dopo) prende un identificativo nuovo.
    cookie = 0
  }
}
