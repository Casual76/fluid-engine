package dev.antigravity.fluidengine.aiui.aria

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified as isSpSpecified
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoning
import dev.antigravity.fluidengine.aiui.chat.FollowAnswer
import dev.antigravity.fluidengine.aiui.fluidAiDimmed
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantPanelContent
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantSmallGlass
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantSurface
import dev.antigravity.fluidengine.aiui.overlay.FluidChipPill
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAnimation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNested
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.fluidGlassPanel
import dev.antigravity.fluidengine.ui.fluid.fluidGlassTouchShield
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowDown
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowUp
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Stop
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidFieldKeepsWindow
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import dev.antigravity.fluidengine.ui.fluid.FluidSendKey
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileTouch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlin.math.abs
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.semantics.hideFromAccessibility
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

// «Chiedi ad Aria», la superficie (F9.16): il modo di chiamare Aria da qualunque pagina e visore. Un componente solo,
// che vive in una `Box` qualunque sopra la pagina (lo slot `overlay` di `FluidScreen`, la radice di un visore) e non
// conosce la barra: per questo il campo non è `fluidAssistantField` (che vive nella barra di `FluidScreen`), ma ne
// tiene le misure, quelle di F8.34. Le regole sono in `FluidAskAriaState.kt`.
//
// F9.16b (la review dedicata, 30/11/2026): la goccia e il campo sono due pezzi dello **stesso** contenitore di vetro, e
// quando c'è da leggere la goccia confluisce nel campo (la scelta 2a di Alessio: «si fonde col campo»).

/**
 * La superficie «Chiedi ad Aria»: il campo in fondo, la goccia subito sopra, e quello che Aria ha da dire **nello stesso
 * vetro del campo**. Va in una `Box` grande quanto la pagina, sopra di lei (in `FluidScreen`, lo slot `overlay`).
 *
 * Chiusa non disegna niente: di Aria c'è solo la goccia, nel posto che la pagina le dà con [FluidAskAriaHome]. Chiamata,
 * la goccia scende sopra il campo; mentre Aria lavora restano la goccia con una frase e il campo; appena scrive, la
 * goccia **si fonde col campo** e la risposta compare nello stesso vetro, carattere per carattere; toccando la pagina
 * ([fluidAskAriaPage], o [FluidAskAriaState.onPageInteraction]) tutto rientra nella goccia, che torna al suo posto e
 * mostra lo stato col solo logo. **Scorrere la pagina no** (F9.16d): la chat resta aperta in basso. **La Perla è una
 * sola**: lo stesso nodo, che si sposta.
 *
 * - **Il logo è una chat nuova** (F9.16d). Toccare la Perla sopra il campo o in testa alla risposta azzera la
 *   conversazione in corso e lascia il campo pronto, con la tastiera; la Perla fa il suo tuffo. L'app dimentica la
 *   domanda in [onNewChat] (di serie [onClose]).
 * - **Il posto della goccia non resta vuoto** (F9.16d). Aria scesa, il tasto di [FluidAskAriaHome] sfuma e il suo posto
 *   resta libero; torna mentre la goccia rientra.
 *
 * - **La tastiera.** Il campo sta a [FluidAskAriaDefaults.KeyboardGap] dalla più alta fra la tastiera e la barra di
 *   sistema, e la finestra non si sposta ([FluidFieldKeepsWindow]). La tastiera sale da sola solo quando non c'è niente
 *   da leggere; mandata la domanda scende.
 * - **Un invio alla volta.** Ogni invio ha il suo identificatore ([FluidAskAriaRequest]); finché l'app non lo accetta
 *   (passando una [FluidAskAriaTurn] con quell'identificatore) o non lo lascia ([FluidAskAriaState.release]) il campo
 *   non ne manda un altro. Una domanda nuova fa ripartire la superficie dalla pillola, anche se quella di prima stava
 *   scrivendo; gli aggiornamenti tardivi di quella di prima non contano.
 * - **Trascinata in giù si rimpicciolisce.** La superficie segue il dito; lasciata oltre
 *   [FluidAskAriaDefaults.PullTravel] (o con un colpo più veloce di [FluidAskAriaDefaults.PullVelocity]) rientra nella
 *   goccia, se no torna su. La risposta lunga scorre per prima: il gesto comincia quando è in cima.
 * - **Invia è intero.** La riga di scrittura si misura per prima, coi suoi tasti da [FluidAskAriaDefaults.ActionSize];
 *   quello che Aria ha da dire prende lo spazio che resta e, se non basta, scorre dentro. La superficie non passa mai
 *   sopra la barra di stato.
 * - **I suggerimenti** stanno su una riga accanto alla goccia e ci sono solo a campo vuoto, prima della prima domanda.
 * - **Quando la pagina non è più davanti** (un'altra scheda di `FluidTabPages`, una pagina sopra) la superficie si
 *   rimpicciolisce e lascia la finestra; la domanda resta alla goccia.
 * - **TalkBack.** La frase di stato è un'area viva; la risposta pronta si annuncia una volta; un errore lo dice il suo
 *   avviso, con le sue parole; il pannello ha il suo nome.
 *
 * @param state lo stato, della pagina: [rememberFluidAskAriaState].
 * @param turn la domanda in corso o l'ultima risposta; null: nessuna (o non ancora: vedi [recovering]).
 * @param backdrop quello che il vetro rifrange: il fondale della pagina (quello che `FluidScreen` dà al suo `overlay`).
 * @param onSend un invio parte: l'app lo manda e, da lì, passa [turn] con lo stesso identificatore.
 * @param recovering vero mentre l'app **ricollega** la domanda dopo una ricreazione (la sta rileggendo da dove la tiene):
 *   finché è vero un [turn] null non vuol dire «nessuna domanda», e lo stadio salvato resta. Senza, una risposta aperta
 *   tornerebbe un campo vuoto a ogni rotazione.
 * @param onStop «Ferma», mentre Aria lavora.
 * @param onRetry «Riprova», dopo un errore che lo permette ([FluidAskAriaTurn.retryable]).
 * @param onClose la X: l'app dimentica la domanda (passa `turn = null`).
 * @param suggestions le frasi suggerite: le scrive l'app.
 * @param onAdd il «+» del campo: gli allegati, e «Cosa vede Aria». Null: niente «+».
 * @param onVoice il microfono, a campo vuoto. Null: niente microfono.
 * @param level il livello della voce, 0–1, letto solo nel disegno della Perla.
 * @param tray le capsule sopra la riga di scrittura, nello stesso vetro (col campo aperto): «Pagine 1–40 · cambia»,
 *   «Cosa vede Aria», un allegato.
 * @param details quello che sta sotto la risposta aperta: una proposta di Aria, un avviso.
 * @param onCopy «Copia» sotto la risposta; null: niente.
 * @param onContinue «Continua in PampAI» sotto la risposta (la capsula «PampAI ↗»); null: niente.
 * @param onNewChat il tocco sul logo di Aria (F9.16d): una chat nuova. La superficie la comincia da sé (la domanda di
 *   prima non si mostra più, resta il campo pronto); l'app dimentica la domanda (passa `turn = null`). Di serie è
 *   [onClose]. Se Aria ci lavorava ancora, prima arriva [onStop].
 * @param input chi scrive la bozza (F8.68, K-07.2): di serie il campo, con la tastiera del telefono;
 *   [FluidAskAriaInput.External] se la scrive chi ospita coi suoi tasti (una tastiera): allora niente fuoco e niente
 *   tastiera, il cursore lo disegna la superficie, e l'Invio di chi ospita chiama [FluidAskAriaState.submit].
 * @param windowInsets i margini di sistema che la superficie lascia liberi (F8.68, K-07.3): di serie la barra di stato,
 *   la barra di sistema e la tastiera ([FluidAskAriaDefaults.windowInsets]). Dentro la finestra di una tastiera, dove la
 *   barra di sistema sta sotto i tasti, `WindowInsets(0)`.
 * @param maxHeight quanto può essere alta la superficie intera (F8.68, K-07.5), dalla goccia sopra il campo al fondo,
 *   con gli 8 dp sopra e sotto e senza i margini di [windowInsets]: la risposta aperta prende quello che resta, e poi
 *   scorre dentro. Di serie nessun tetto: la risposta arriva al più al 60% dello schermo.
 */
@Composable
fun BoxScope.FluidAskAria(
  state: FluidAskAriaState,
  turn: FluidAskAriaTurn?,
  backdrop: GlassBackdropState,
  onSend: (FluidAskAriaRequest) -> Unit,
  modifier: Modifier = Modifier,
  recovering: Boolean = false,
  onStop: () -> Unit = {},
  onRetry: (() -> Unit)? = null,
  onClose: () -> Unit = {},
  suggestions: List<String> = emptyList(),
  onAdd: (() -> Unit)? = null,
  onVoice: (() -> Unit)? = null,
  onStopListening: () -> Unit = {},
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  tray: (@Composable RowScope.() -> Unit)? = null,
  details: (@Composable ColumnScope.() -> Unit)? = null,
  onCopy: (() -> Unit)? = null,
  onContinue: (() -> Unit)? = null,
  strings: FluidAskAriaStrings = FluidAskAriaStrings.of(fluidLanguage()),
  maxWidth: Dp = FluidAskAriaDefaults.MaxWidth,
  onNewChat: () -> Unit = onClose,
  input: FluidAskAriaInput = FluidAskAriaInput.Field,
  windowInsets: WindowInsets = FluidAskAriaDefaults.windowInsets,
  maxHeight: Dp = Dp.Unspecified,
) {
  // La firma singola aspetta l'ID dell'invio. Un vuoto nel frattempo non
  // ritira la risposta di prima. La conferma la sostituisce per intero.
  val waiting = state.pending?.id
  val current = if (waiting != null && waiting != turn?.id) null else turn
  FluidAskAria(
    state, listOfNotNull(current), backdrop, onSend, modifier, current == null && (recovering || waiting != null),
    onStop, onRetry, onClose, suggestions, onAdd, onVoice, onStopListening, level, tray, details, onCopy, onContinue,
    strings, maxWidth, onNewChat, input, windowInsets, maxHeight,
  )
}

/** Mantiene anche l'ingresso a lista senza chiave di conversazione. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun BoxScope.FluidAskAria(
  state: FluidAskAriaState,
  turns: List<FluidAskAriaTurn>,
  backdrop: GlassBackdropState,
  onSend: (FluidAskAriaRequest) -> Unit,
  modifier: Modifier = Modifier,
  recovering: Boolean = false,
  onStop: () -> Unit = {},
  onRetry: (() -> Unit)? = null,
  onClose: () -> Unit = {},
  suggestions: List<String> = emptyList(),
  onAdd: (() -> Unit)? = null,
  onVoice: (() -> Unit)? = null,
  onStopListening: () -> Unit = {},
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  tray: (@Composable RowScope.() -> Unit)? = null,
  details: (@Composable ColumnScope.() -> Unit)? = null,
  onCopy: (() -> Unit)? = null,
  onContinue: (() -> Unit)? = null,
  strings: FluidAskAriaStrings = FluidAskAriaStrings.of(fluidLanguage()),
  maxWidth: Dp = FluidAskAriaDefaults.MaxWidth,
  onNewChat: () -> Unit = onClose,
  input: FluidAskAriaInput = FluidAskAriaInput.Field,
  windowInsets: WindowInsets = FluidAskAriaDefaults.windowInsets,
  maxHeight: Dp = Dp.Unspecified,
) = FluidAskAria(
  state, turns, backdrop, onSend, modifier, recovering, onStop, onRetry, onClose, suggestions, onAdd, onVoice,
  onStopListening, level, tray, details, onCopy, onContinue, strings, maxWidth, onNewChat, input, windowInsets, maxHeight,
  conversationKey = state.conversationKey,
)

/**
 * Conversazione nel vetro. [turns] contiene le domande in ordine di invio. Usa identificatori stabili,
 * distinti anche fra due aperture consecutive. Una pagina parziale può confermare l'invio senza
 * ritirare i turni assenti. L'elenco completo ritira gli assenti anche se un altro invio è in attesa.
 * L'ultima guida la Perla e le azioni. L'app tiene le risposte precedenti, anche se arrivano mentre la domanda
 * successiva è in coda, e toglie [FluidAskAriaTurn.queued] quando parte. Con una chat nuova passa una lista vuota.
 *
 * @param conversationKey per le consegne asincrone conserva [FluidAskAriaState.conversationKey] all'avvio
 *   della raccolta e passala insieme ai turni. Una consegna di un'altra apertura viene ignorata.
 *   Il valore di serie è per chi consegna solo la lista corrente, già filtrata dall'app.
 */
@Composable
fun BoxScope.FluidAskAria(
  state: FluidAskAriaState,
  turns: List<FluidAskAriaTurn>,
  backdrop: GlassBackdropState,
  onSend: (FluidAskAriaRequest) -> Unit,
  modifier: Modifier = Modifier,
  recovering: Boolean = false,
  onStop: () -> Unit = {},
  onRetry: (() -> Unit)? = null,
  onClose: () -> Unit = {},
  suggestions: List<String> = emptyList(),
  onAdd: (() -> Unit)? = null,
  onVoice: (() -> Unit)? = null,
  onStopListening: () -> Unit = {},
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  tray: (@Composable RowScope.() -> Unit)? = null,
  details: (@Composable ColumnScope.() -> Unit)? = null,
  onCopy: (() -> Unit)? = null,
  onContinue: (() -> Unit)? = null,
  strings: FluidAskAriaStrings = FluidAskAriaStrings.of(fluidLanguage()),
  maxWidth: Dp = FluidAskAriaDefaults.MaxWidth,
  onNewChat: () -> Unit = onClose,
  input: FluidAskAriaInput = FluidAskAriaInput.Field,
  windowInsets: WindowInsets = FluidAskAriaDefaults.windowInsets,
  maxHeight: Dp = Dp.Unspecified,
  conversationKey: String = state.conversationKey,
) {
  // F8.68 · Chi scrive la bozza: col campo esterno la superficie non vuole mai la tastiera (lo dice allo stato per primo).
  val external = input is FluidAskAriaInput.External
  SideEffect { state.inputIs(external) }
  SideEffect { state.syncTurns(turns, recovering, conversationKey) }
  // F8.68 · L'Invio di chi scrive la bozza da sé ([FluidAskAriaState.submit]) arriva qui, come il tasto «Invia». Uscendo
  // di scena la superficie lascia lo stato pulito: chi lo tiene fuori dalla composizione lo ridà a quella che viene dopo.
  val currentSend by rememberUpdatedState(onSend)
  DisposableEffect(state) {
    val deliver: (FluidAskAriaRequest) -> Unit = { currentSend(it) }
    state.attach(deliver)
    onDispose { state.detach(deliver) }
  }
  // La domanda che si mostra: quella accettata o, mentre un invio aspetta l'app, quella appena mandata. Non `turn`: un
  // aggiornamento tardivo di una domanda già sostituita non deve arrivare allo schermo.
  val shown = state.turn
  // Il tocco sul logo (F9.16d): una chat nuova. La superficie la comincia da sé; l'app dimentica la domanda e, se Aria ci
  // lavorava ancora (o un invio aspettava), prima la ferma.
  val currentStop by rememberUpdatedState(onStop)
  val currentNewChat by rememberUpdatedState(onNewChat)
  val newChat: () -> Unit = remember(state) {
    {
      val waiting = state.pending != null
      val before = state.newChat()
      if (before != null) {
        if (waiting || before.working) currentStop()
        currentNewChat()
      }
    }
  }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val open = state.isOpen
  // Davanti: non lo è la pagina di una scheda nascosta (resta composta), né una pagina coperta da un'altra. Lì la
  // superficie si rimpicciolisce e lascia la finestra alla pagina che arriva; la domanda resta alla goccia.
  val front = LocalFluidRouteFront.current.value
  LaunchedEffect(front) { if (!front) state.onPageInteraction() }
  // La finestra resta ferma mentre il campo c'è: senza, in una finestra `adjustPan` Android la sposta e il campo aggiunge
  // la tastiera, cioè sale due volte (il difetto 1 di F9.1). Col campo esterno nessuna tastiera sale per il campo.
  if (open && front && !external) FluidFieldKeepsWindow()
  // Sopra un file del visore (lo slot `overlay` di `FluidFileViewer`, F9.17): il dito che torna al file rimpicciolisce
  // Aria, come [fluidAskAriaPage] su una pagina, e quel tocco non nasconde le barre. Fuori da un visore non fa niente.
  FluidViewerFileTouch(enabled = open || state.showsWhy) { state.onPageInteraction() }
  // Con «Riduci movimento» il campo sfuma, senza spostarsi.
  val presence by animateFloatAsState(if (open) 1f else 0f, if (reduced) FluidMotion.reducedFade() else FluidMotion.standard(), label = "ask aria presence")
  val haptics = rememberFluidHaptics()
  // Il cenno che c'era quando la superficie è entrata in scena non vibra di nuovo (F8.68: uno stato tenuto fuori dalla
  // composizione torna con i suoi cenni già dati, a ogni rotazione).
  val felt = remember(state) { intArrayOf(state.nudges) }
  LaunchedEffect(state.nudges) {
    if (state.nudges != felt[0]) {
      felt[0] = state.nudges
      haptics.play(if (state.nudgeFailed) FluidHapticEvent.Error else FluidHapticEvent.ReplyReady)
    }
  }
  // Il vetro viaggia solo mentre la goccia entra nel campo o ne esce: finito quel cambio torna a seguire il contenuto.
  LaunchedEffect(state.fusions) {
    if (state.fusing) {
      delay(FuseMillis)
      state.fusing = false
    }
  }
  // La risposta pronta si dice una volta, a parole, quando la superficie è in vista; rimpicciolita lo dice il tasto della
  // goccia. Solo la risposta: un errore lo dice il suo avviso (un'area viva), con le sue parole e una volta sola.
  val view = LocalView.current
  val done = shown?.finished == true && shown.state == FluidAriaState.Done
  val doneId = shown?.id.takeIf { done }
  val spoken = remember { arrayOf(doneId) }
  LaunchedEffect(doneId) {
    if (doneId != null && spoken[0] != doneId && state.isOpen) {
      @Suppress("DEPRECATION")
      view.announceForAccessibility(strings.ready + ". " + shown?.answer.orEmpty().take(AnnouncedChars))
    }
    if (doneId != null) spoken[0] = doneId
  }
  FluidBackHandler(enabled = open || state.showsWhy) { if (open && state.keyboard) state.keyboardGone() else state.onPageInteraction() }
  var origin by remember { mutableStateOf(Offset.Zero) }
  Box(modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }) {
    if (open || presence > 0.001f) {
      AskAriaDock(state, shown, backdrop, { presence }, reduced, onSend, onStop, onRetry, onClose, suggestions, onAdd, onVoice,
        onStopListening, level, tray, details, onCopy, onContinue, strings, maxWidth, newChat, input, windowInsets, maxHeight)
    }
    AskAriaFlight(state, { origin }, reduced, level)
    AskAriaWhy(state, backdrop, reduced, maxWidth, windowInsets)
  }
}

/** Quanti caratteri della risposta dice TalkBack quando è pronta: come il pannello ancorato. */
private const val AnnouncedChars = 600

/**
 * Per quanto il vetro della superficie viaggia dopo che la goccia è entrata nel campo o ne è uscita: la confluenza del
 * piano flottante (540 ms a vista) e la sua coda. Poi il vetro torna a seguire il contenuto senza viaggio.
 */
private const val FuseMillis = 900L

/** La sagoma del campo: gli angoli della capsula a una riga, anche quando cresce (F8.34). */
private val AskAriaFieldShape = ContinuousCornerShape(FluidAskAriaDefaults.FieldRadius)

/** La pillola con una frase su due righe non è più una capsula: gli angoli della capsula a una riga. */
private val AskAriaPillShape = ContinuousCornerShape(FluidAskAriaDefaults.PillHeight / 2)

/** Le identità dei due vetri della superficie nel loro contenitore: la goccia confluisce nel campo e ne rinasce. */
private const val PillGlassId = "ask-aria-goccia"
private const val FieldGlassId = "ask-aria-campo"

// ---- il posto della goccia -----------------------------------------------------------------------------------------

/**
 * Il posto della goccia quando Aria è chiusa o rimpicciolita: **lo sceglie l'app**, mettendo questo tasto dove vuole
 * (fra le azioni della barra, in un angolo, fra i tasti di un visore). È un tasto tondo di vetro con la Perla dentro; la
 * Perla mostra lo stato col solo logo, senza scritte. Un tocco chiama Aria. **Quando Aria è scesa il tasto sfuma** e il
 * suo posto resta libero (nella barra niente si sposta); torna mentre la goccia rientra (F9.16d: fino a F9.16c restava un
 * tasto vuoto col puntino, e Alessio sul Tab S9 lo ha visto come un difetto). Per rimandarla su restano il tocco sulla
 * pagina, il gesto «trascina giù» e l'indietro. Chi vuole un tasto suo usa [FluidAskAriaHomeMark] dentro il suo.
 *
 * @param backdrop quello che il vetro del tasto rifrange; di serie quello del punto in cui sta.
 * @param size il lato del tasto.
 * @param markSize il lato della Perla: 24 dp in un tasto da 44, di più in un tondo più grande.
 * @param onLongPress la pressione lunga: di solito apre il campo e fa partire l'ascolto (scelta 8a).
 * @param unavailable Aria qui non si può chiamare, e perché (F9.17): la goccia resta al suo posto, spenta; un tocco
 *   mostra la riga e l'azione dove sarebbe comparso il campo, e non apre niente. Null: si può chiamare.
 */
@Composable
fun FluidAskAriaHome(
  state: FluidAskAriaState,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentGlassBackdrop(),
  size: Dp = FluidAskAriaDefaults.HomeSize,
  markSize: Dp = FluidAskAriaDefaults.MarkSize,
  onLongPress: (() -> Unit)? = null,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  strings: FluidAskAriaStrings = FluidAskAriaStrings.of(fluidLanguage()),
  unavailable: FluidAskAriaUnavailable? = null,
) {
  // Lo stato lo dice il tasto, una volta: la Perla dentro tace (se parlassero tutti e due TalkBack lo leggerebbe doppio).
  // E solo quando la Perla è qui: scesa sopra il campo, lo stato lo dice la frase della pillola.
  val aria = if (state.isOpen) FluidAriaState.Idle else state.markState
  val words = strings.mark.describeTurn(aria, !state.isOpen && state.turn?.queued == true)
  // Da solo si annuncia solo la fine (una risposta pronta, un errore): gli altri stati si sentono arrivando sul tasto,
  // e non interrompono la lettura della pagina a ogni passo di Aria.
  val announces = aria == FluidAriaState.Done || aria == FluidAriaState.Error
  // Aria scesa: il tasto sfuma mentre la Perla parte e torna mentre rientra. Il posto resta, e TalkBack non lo trova.
  val away = state.isOpen
  val owner = rememberAriaCommandOwner(state, enabled = !away)
  val open = { if (owner.valid() && !state.isOpen) state.onHome() }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val shown by animateFloatAsState(if (away) 0f else 1f, if (reduced) FluidMotion.reducedFade() else FluidMotion.standard(), label = "ask aria home")
  FluidAssistantSmallGlass(modifier.graphicsLayer { alpha = shown }) { outer ->
    Box(
      outer
        .size(size)
        .glassControlSurface(backdrop = backdrop, shape = FluidCapsuleShape)
        // Scritta prima del tasto: è questa l'azione che TalkBack legge.
        .semantics(mergeDescendants = true) {
          if (away) {
            hideFromAccessibility()
            return@semantics
          }
          contentDescription = strings.ask
          // Spenta: il tasto dice perché, e il tocco mostra la riga con l'azione (non apre il campo).
          if (unavailable != null) stateDescription = unavailable.note
          else if (aria != FluidAriaState.Idle) stateDescription = words
          if (announces && unavailable == null) liveRegion = LiveRegionMode.Polite
          val action = when {
            unavailable != null -> if (state.showsWhy) strings.hideWhy else strings.showWhy
            state.isOpen -> strings.sendHome
            else -> strings.ask
          }
          onClick(label = action) { open(); true }
        }
        .fluidPressable(onClick = open, onLongClick = onLongPress?.takeIf { unavailable == null }?.let { press ->
          { if (owner.valid() && !state.isOpen) press() }
        }, enabled = !away, role = Role.Button)
        .testTag(FluidAskAriaTags.Home),
      contentAlignment = Alignment.Center,
    ) {
      AskAriaHomeMark(state, markSize, level, announce = false, unavailable = unavailable, dot = false)
      AskAriaNudge(state)
    }
  }
}

/**
 * La Perla al suo posto, da sola: per chi ha già un tasto suo (un'azione della barra, il tondo di una capsula) e vuole
 * solo dire «Aria sta qui». Il tocco è del tasto dell'app, che chiama [FluidAskAriaState.onHome]. Quando Aria è scesa
 * resta un puntino: il posto è suo.
 *
 * @param announce vero perché TalkBack dica lo stato dalla Perla (non c'è nessuna scritta accanto); falso se lo dice già
 *   il tasto dell'app.
 * @param unavailable Aria qui non si può chiamare, e perché (F9.17): la Perla resta al suo posto, spenta, e
 *   [FluidAskAriaState.onHome] non apre il campo ma mostra la riga con l'azione. Null: si può chiamare.
 */
@Composable
fun FluidAskAriaHomeMark(
  state: FluidAskAriaState,
  size: Dp = FluidAskAriaDefaults.MarkSize,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  announce: Boolean = true,
  unavailable: FluidAskAriaUnavailable? = null,
) = AskAriaHomeMark(state, size, level, announce, unavailable, dot = true)

/**
 * La Perla al suo posto. [dot]: con Aria scesa resta un puntino (il tasto è dell'app, e resta); [FluidAskAriaHome] non lo
 * vuole, perché il suo tasto sfuma tutto (F9.16d).
 */
@Composable
private fun AskAriaHomeMark(
  state: FluidAskAriaState,
  size: Dp,
  level: () -> Float,
  announce: Boolean,
  unavailable: FluidAskAriaUnavailable?,
  dot: Boolean,
) {
  // Il lato del vetro in cui la Perla sta qui: lo porta con sé nella prima metà del volo.
  val side = LocalFluidGlassAppearance.current
  SideEffect {
    state.homeMarkSize = size
    state.homeSide = side
    // Il posto della goccia dice alla superficie se Aria si può chiamare (F9.17).
    state.unavailableIs(unavailable)
  }
  val place = Modifier.size(size).onGloballyPositioned { state.homeCenter = it.boundsInRoot().center }
    // Spenta, non nascosta: la Perla resta dov'è, attenuata. Senza una scritta accanto, la ragione la dice lei.
    .fluidAiDimmed(enabled = unavailable == null, UnavailableAlpha)
    .then(if (unavailable == null || !announce) Modifier else Modifier.semantics { stateDescription = unavailable.note })
  Box(place, contentAlignment = Alignment.Center) {
    if (state.markPlace == AskAriaMarkPlace.Home && !state.flying) state.Mark(size, announce = announce, level = level)
    else if (dot) Box(Modifier.size(5.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
  }
}

/** Quanto si attenua la Perla al suo posto quando Aria non si può chiamare: spenta, non nascosta. */
private const val UnavailableAlpha = 0.42f

/**
 * La riga del perché Aria qui non si può chiamare ([FluidAskAriaUnavailable], F9.17): **al posto del campo**, con le sue
 * misure (16 dp dai lati, 8 dal fondo, alta almeno 52 dp), la riga a sinistra e l'azione a destra. Non è la superficie
 * aperta: non c'è un campo, la tastiera non sale, la finestra non cambia modo. Se ne va con un altro tocco sulla goccia,
 * con un tocco sulla pagina o sul file, o con l'indietro.
 */
@Composable
private fun BoxScope.AskAriaWhy(
  state: FluidAskAriaState, backdrop: GlassBackdropState, reduced: Boolean, maxWidth: Dp, windowInsets: WindowInsets,
) {
  val reason = state.unavailable
  val shown = state.showsWhy && reason != null
  val presence by animateFloatAsState(if (shown) 1f else 0f, if (reduced) FluidMotion.reducedFade() else FluidMotion.standard(), label = "ask aria why")
  // Mentre esce resta l'ultima ragione: le parole non spariscono prima del vetro.
  val last = remember { arrayOfNulls<FluidAskAriaUnavailable>(1) }
  if (reason != null) last[0] = reason
  val words = last[0] ?: return
  if (!shown && presence <= 0.001f) return
  val entry = with(LocalDensity.current) { DockEntry.toPx() }
  val tint = GlassDefaults.floatingTint()
  FluidGlassContainer(
    // I margini della superficie, in fondo e ai lati (F8.68: quelli che dà chi ospita).
    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
      .padding(horizontal = FluidAskAriaDefaults.SideMargin, vertical = FluidAskAriaDefaults.KeyboardGap)
      .widthIn(max = maxWidth).fillMaxWidth()
      // Entra come il campo: sale di poco e compare. Con «Riduci movimento» compare e basta.
      .offset { IntOffset(0, if (reduced) 0 else ((1f - presence.coerceIn(0f, 1f)) * entry).roundToInt()) }
      .graphicsLayer { alpha = (presence.coerceIn(0f, 1f) * 1.6f).coerceAtMost(1f) },
    animation = FluidGlassAnimation.None,
  ) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = FluidAskAriaDefaults.FieldHeight)
        .fluidGlassPanel(backdrop = backdrop, tint = tint, shape = AskAriaFieldShape, role = FluidAssistantSurface.Composer.role, large = false)
        .clip(AskAriaFieldShape)
        // Il nome per le prove e l'area viva stanno sul vetro intero, prima dei margini del contenuto. Un'area viva:
        // TalkBack dice la riga quando compare, senza che il fuoco si sposti dal tasto.
        .testTag(FluidAskAriaTags.Unavailable)
        .semantics { liveRegion = LiveRegionMode.Polite }
        // Il vetro prende i suoi tocchi: senza, un tocco sulla riga passerebbe alla pagina sotto, che la toglierebbe.
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
        .padding(start = 20.dp, end = FluidAskAriaDefaults.ActionInset * 2, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidAssistantPanelContent {
        Text(
          words.note,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        val label = words.actionLabel
        if (label != null) {
          Spacer(Modifier.width(10.dp))
          val owner = rememberAriaCommandOwner(state, enabled = shown)
          FluidButton(label, onClick = {
            if (owner.valid() && state.showsWhy && state.unavailable === words) state.unavailableAction?.invoke()
          }, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small,
            modifier = Modifier.testTag(FluidAskAriaTags.UnavailableAction))
        }
      }
    }
  }
}

/**
 * Il cenno mentre Aria è rimpicciolita: un cerchio che si allarga attorno al suo posto, una volta. Nel colore d'accento
 * per una risposta pronta, in quello d'errore se la domanda è fallita.
 */
@Composable
private fun BoxScope.AskAriaNudge(state: FluidAskAriaState) {
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val pulse = remember { Animatable(1f) }
  // Il cenno che c'era quando il tasto è entrato in scena non si ripete (F8.68: lo stato tenuto fuori dalla composizione).
  val seen = remember(state) { intArrayOf(state.nudges) }
  LaunchedEffect(state.nudges) {
    if (state.nudges == seen[0]) return@LaunchedEffect
    seen[0] = state.nudges
    if (!reduced) {
      pulse.snapTo(0f)
      pulse.animateTo(1f, FluidMotion.nudge())
    }
  }
  val colour = if (state.nudgeFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
  Canvas(Modifier.matchParentSize()) {
    val p = pulse.value
    if (p < 1f) drawCircle(colour.copy(alpha = (1f - p) * 0.6f), radius = size.minDimension / 2f * (0.7f + 0.9f * p), style = Stroke(2.dp.toPx()))
  }
}

/**
 * Uno dei posti della Perla sopra o dentro il campo: **dice dov'è**, e basta. La Perla non sta dentro i vetri della
 * superficie ma sopra (vedi `AskAriaDock`): i contenuti che si danno il cambio non ne mostrano mai due, e il vetro di un
 * pezzo che confluisce non se ne porta dietro un'immagine.
 */
@Composable
private fun AskAriaMarkSlot(state: FluidAskAriaState, place: AskAriaMarkPlace, modifier: Modifier = Modifier) {
  Spacer(
    modifier.size(FluidAskAriaDefaults.MarkSize).onGloballyPositioned {
      val center = it.boundsInRoot().center
      if (place == AskAriaMarkPlace.Pill) state.pillCenter = center else state.headerCenter = center
    },
  )
}

/**
 * La Perla in viaggio fra due posti (dal posto della pagina alla pillola, dalla pillola alla testa della risposta, e
 * ritorno): lo stesso nodo, sopra tutto, per il tempo del viaggio. Con «Riduci movimento» non viaggia: sparisce da un
 * posto e compare nell'altro.
 *
 * - **Arriva piano.** La molla non ha rimbalzo, quindi la goccia frena su tutti e due gli assi; il volo si chiude appena
 *   manca meno di un pixel, non alla fine della coda della molla.
 * - **Se la meta cambia a metà volo non salta.** Un volo cancellato non scrive niente (né il posto, né «non vola più»):
 *   quello nuovo riparte da dove la goccia si è vista l'ultima volta.
 * - **Il lato del vetro.** In volo la Perla è fuori da ogni vetro: nella prima metà tiene il lato del posto da cui
 *   parte, nella seconda prende quello del posto in cui arriva. Senza, sopra un PDF bianco nel tema scuro prenderebbe
 *   il lato del tema per mezzo secondo: due lampi di colore.
 */
@Composable
private fun BoxScope.AskAriaFlight(state: FluidAskAriaState, origin: () -> Offset, reduced: Boolean, level: () -> Float) {
  val target = state.targetPlace
  val fly = remember { Animatable(1f) }
  // Il volo in corso: da dove, da quale posto, verso quale posto. Sono del volo, non della composizione: quando la
  // meta cambia, fino a che il volo nuovo non parte la goccia resta sul percorso di quello di prima.
  var from by remember { mutableStateOf(Offset.Unspecified) }
  var fromPlace by remember { mutableStateOf(state.markPlace) }
  var toPlace by remember { mutableStateOf(state.markPlace) }
  val seen = remember { arrayOf(Offset.Unspecified) }
  val density = LocalDensity.current
  LaunchedEffect(target, reduced) {
    if (state.markPlace == target && !state.flying) return@LaunchedEffect
    // Un volo già in corso verso un'altra meta: si riparte da dove la goccia è adesso, non dal posto di prima.
    val start = if (state.flying && seen[0].isSpecified) seen[0] else state.centerOf(state.markPlace)
    if (reduced || !start.isSpecified) {
      state.markPlace = target
      state.flying = false
      return@LaunchedEffect
    }
    if (!state.flying) fromPlace = state.markPlace
    fly.snapTo(0f)
    from = start
    toPlace = target
    seen[0] = start
    state.flying = true
    // Un fotogramma: il posto d'arrivo, appena composto, dice dov'è.
    withFrameNanos { }
    val end = state.centerOf(target)
    if (end.isSpecified) {
      val distance = (end - start).getDistance()
      val close = with(density) { 0.5.dp.toPx() }
      coroutineScope {
        val run = launch { fly.animateTo(1f, FluidMotion.FlightTravel) }
        // Il volo si chiude quando la goccia è arrivata a vista, non quando la molla ha finito la sua coda.
        snapshotFlow { fly.value }.first { (1f - it) * distance <= close }
        run.cancel()
      }
    }
    // Solo qui, a volo finito: un volo cancellato a metà lascia la Perla in volo, e quello nuovo la prende da lì.
    state.markPlace = target
    state.flying = false
  }
  if (state.flying) {
    val sizePx = with(density) { FluidAskAriaDefaults.MarkSize.toPx() }
    val arriving by remember { derivedStateOf { fly.value >= 0.5f } }
    Box(
      Modifier
        .offset {
          val to = state.centerOf(toPlace).takeIf { it.isSpecified } ?: from
          val t = fly.value.coerceIn(0f, 1f)
          // La goccia cade: di lato arriva un poco prima, in giù segue la molla. Tutti e due gli assi frenano con lei.
          val x = from.x + (to.x - from.x) * t.pow(0.85f)
          val y = from.y + (to.y - from.y) * t
          seen[0] = Offset(x, y)
          val o = origin()
          IntOffset((x - o.x - sizePx / 2f).roundToInt(), (y - o.y - sizePx / 2f).roundToInt())
        }
        .size(FluidAskAriaDefaults.MarkSize),
      contentAlignment = Alignment.Center,
    ) {
      val side = state.sideOf(if (arriving) toPlace else fromPlace) ?: state.sideOf(if (arriving) fromPlace else toPlace)
      CompositionLocalProvider(LocalFluidGlassAppearance provides side) {
        state.Mark(FluidAskAriaDefaults.MarkSize, announce = false, level = level)
      }
    }
  }
}

// ---- il campo, la goccia e quello che Aria ha da dire ----------------------------------------------------------------

/** I pezzi del piano della superficie, per la sua misura. */
private enum class AskAriaSlot { Pill, Suggestions, Field, Mark, Marker }

// Una funzione semantica può sopravvivere al nodo. Il vecchio stato può essere
// ancora aperto, anche in un'altra superficie. Revoca solo i comandi di questo ramo.
private class AriaCommandOwner(
  private val state: FluidAskAriaState,
  private val conversation: String,
  private val turnId: String?,
) {
  var mounted = false
  fun valid(): Boolean = mounted && state.conversationKey == conversation && state.turn?.id == turnId
}

@Composable
private fun rememberAriaCommandOwner(
  state: FluidAskAriaState, id: String? = state.turn?.id, enabled: Boolean = true,
): AriaCommandOwner {
  val conversation = state.conversationKey
  val owner = remember(state, conversation, id, enabled) { AriaCommandOwner(state, conversation, id) }
  DisposableEffect(owner) {
    owner.mounted = enabled
    onDispose { owner.mounted = false }
  }
  return owner
}

@Composable
private fun BoxScope.AskAriaDock(
  state: FluidAskAriaState, turn: FluidAskAriaTurn?, backdrop: GlassBackdropState, presence: () -> Float, reduced: Boolean,
  onSend: (FluidAskAriaRequest) -> Unit, onStop: () -> Unit, onRetry: (() -> Unit)?, onClose: () -> Unit, suggestions: List<String>,
  onAdd: (() -> Unit)?, onVoice: (() -> Unit)?, onStopListening: () -> Unit, level: () -> Float,
  tray: (@Composable RowScope.() -> Unit)?, details: (@Composable ColumnScope.() -> Unit)?, onCopy: (() -> Unit)?,
  onContinue: (() -> Unit)?, strings: FluidAskAriaStrings, maxWidth: Dp, newChat: () -> Unit,
  input: FluidAskAriaInput, windowInsets: WindowInsets, maxHeight: Dp,
) {
  val stage = state.stage
  val density = LocalDensity.current
  val entry = with(density) { DockEntry.toPx() }
  // Dalla barra di stato alla più alta fra tastiera e barra di sistema: la superficie non esce mai da qui. Sono i margini
  // di serie: chi ospita può dare i suoi (F8.68, K-07.3), e un tetto all'altezza, 8 dp sopra e sotto compresi (K-07.5).
  val area = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(windowInsets)
    .then(if (maxHeight.isSpSpecified) Modifier.heightIn(max = maxHeight) else Modifier)
    .padding(top = FluidAskAriaDefaults.KeyboardGap, bottom = FluidAskAriaDefaults.KeyboardGap)
  // Il posto per la risposta, tolte la riga di scrittura e la riga della goccia: se non ce n'è (in orizzontale con la
  // tastiera) resta la goccia. Lo misura una scatola vuota grande quanto l'area; vale dal fotogramma dopo.
  val needed = with(density) {
    (FluidAskAriaDefaults.FieldHeight + FluidAskAriaDefaults.PillTarget + AboveFieldGap + FluidAskAriaDefaults.TrayMinRoom).roundToPx()
  }
  Spacer(area.fillMaxHeight().width(1.dp).onSizeChanged { size -> state.squeeze(size.height < needed) })

  // Il gesto «trascina in giù» (F9.16c): la superficie segue il dito e, lasciata oltre la soglia, si rimpicciolisce
  // nella goccia come quando si tocca la pagina (la domanda resta, la tastiera scende).
  val scope = rememberCoroutineScope()
  val pull = remember { AskAriaPull(scope) }
  val pullTravel = with(density) { FluidAskAriaDefaults.PullTravel.toPx() }
  val pullFling = with(density) { FluidAskAriaDefaults.PullVelocity.toPx() }
  SideEffect {
    pull.travelPx = pullTravel
    pull.flingPx = pullFling
    pull.reduced = reduced
    pull.onShrink = { state.onPageInteraction() }
  }
  // Riaperta prima di essere sparita del tutto: riparte dal suo posto, non da dove era stata lasciata.
  LaunchedEffect(state.isOpen) { if (state.isOpen) pull.reset() }

  val kind = fluidAskAriaTray(stage, hasChips = tray != null, squeezed = state.squeezed, hasTurn = turn != null)
  // La goccia sopra il campo. Mentre la superficie se ne va resta com'era: non confluisce nel campo che sta sfumando.
  val lastPill = remember { booleanArrayOf(false) }
  if (state.isOpen) lastPill[0] = state.showsPill
  val pillShown = lastPill[0]
  val suggestionsShown = fluidAskAriaShowsSuggestions(stage, state.draft, turn, suggestions.size, sending = state.pending != null)
  // Lo spazio che la riga della goccia occupa sopra il campo (per il margine della pagina): si chiude col suo tempo.
  val room by animateFloatAsState(if (pillShown) 1f else 0f, if (reduced) snap() else FluidMotion.standard(), label = "ask aria pill room")
  // Un invio solo: lo registra lo stato prima di chiamare l'app, da un suggerimento come dal tasto o dalla tastiera.
  val currentSend by rememberUpdatedState(onSend)
  val sender = rememberAriaCommandOwner(state, turn?.id, state.isOpen)
  val send: (String) -> Unit = remember(sender) {
    { text -> if (sender.valid() && state.isOpen) state.send(text)?.let { currentSend(it) } }
  }
  // La pellicola si legge qui, fuori dal contenitore: è quella del lato del tema. Il lato lo fa il contenitore.
  val tint = GlassDefaults.floatingTint()
  val ids = rememberFluidGlassNamespace()
  // La goccia e il campo sono pezzi dello stesso contenitore: quando c'è da leggere la goccia **confluisce nel campo**,
  // e ne rinasce quando Aria torna a lavorare (il piano flottante, da Android 13). Il vetro viaggia solo in quel cambio:
  // il resto del tempo segue il contenuto nel fotogramma dopo, come ogni pannello che cresce mentre la risposta arriva.
  // Con «Riduci movimento», o dove il piano non c'è, la goccia ha un vetro suo e sfuma, senza essere ritagliata.
  val fused = !reduced && isRuntimeShaderSupported()
  FluidGlassContainer(
    modifier = area
      .fluidGlassTouchShield()
      .widthIn(max = maxWidth + FluidAskAriaDefaults.SideMargin * 2)
      .fillMaxWidth()
      .fillMaxHeight()
      // L'entrata è uno spostamento di layout e non la traslazione di uno strato: così i posti della Perla sanno dove
      // sono a ogni fotogramma, e il volo arriva dove la goccia è davvero (con lo strato il posto restava quello del
      // primo fotogramma, e all'arrivo c'era uno scatto di qualche dp). Con «Riduci movimento» il campo non si sposta.
      // Il trascinamento in giù sposta il contenitore intero, come l'entrata: il vetro e il contenuto restano insieme.
      .offset {
        IntOffset(0, (if (reduced) 0 else ((1f - presence().coerceIn(0f, 1f)) * entry).roundToInt()) + pull.offset.roundToInt())
      }
      .graphicsLayer { alpha = (presence().coerceIn(0f, 1f) * 1.6f).coerceAtMost(1f) },
    animation = if (fused && state.fusing) FluidGlassAnimation.Default else FluidGlassAnimation.None,
  ) {
    // Chi si misura per primo: la riga di scrittura ha sempre il suo posto (52 dp); la riga della goccia prende quello che
    // resta, e quello che Aria ha da dire viene per ultimo. Così con poco spazio cede la risposta, mai il tasto Invia.
    // Il contenitore è grande quanto l'area e il campo sta appoggiato in fondo: il suo vetro cresce verso l'alto.
    Layout(
      content = {
        if (fused) {
          if (pillShown) {
            // L'identità va scritta prima del vetro, nella stessa catena: è così che il piano sa chi confluisce in chi.
            AskAriaPill(state, turn, onRetry, strings, reduced, Modifier.layoutId(AskAriaSlot.Pill).askAriaPullDrag(pull)) {
              fluidGlassId(PillGlassId, ids).askAriaPillGlass(backdrop, tint)
            }
          }
        } else {
          AnimatedVisibility(
            visible = pillShown,
            modifier = Modifier.layoutId(AskAriaSlot.Pill),
            enter = fadeIn(FluidMotion.reducedFade()),
            exit = fadeOut(FluidMotion.reducedFade()),
          ) {
            FluidGlassNested {
              FluidGlassContainer(modifier = Modifier.askAriaPullDrag(pull), animation = FluidGlassAnimation.None) {
                AskAriaPill(state, turn, onRetry, strings, reduced, Modifier) { askAriaPillGlass(backdrop, tint) }
              }
            }
          }
        }
        // I suggerimenti, a destra della goccia, scorrono di lato fino al bordo dello schermo. Non sono pezzi del piano:
        // una riga che scorre dentro un contenitore sarebbe un viaggio a ogni fotogramma. Verso la goccia spariscono
        // **dietro di lei** (F9.16d): la finestra della fila comincia al centro della goccia, e lì la fila sfuma e si
        // ferma al suo bordo curvo ([askAriaSuggestionsEdge]).
        FluidGlassNested {
          AnimatedVisibility(
            visible = suggestionsShown,
            modifier = Modifier.layoutId(AskAriaSlot.Suggestions),
            enter = fadeIn(if (reduced) FluidMotion.reducedFade() else FluidMotion.fadeIn()),
            exit = fadeOut(if (reduced) FluidMotion.reducedFade() else FluidMotion.fadeOut()),
          ) {
            val chips = rememberScrollState()
            Row(
              Modifier.askAriaPullDrag(pull).askAriaSuggestionsEdge(chips).horizontalScroll(chips)
                .padding(start = SuggestionsLead, end = FluidAskAriaDefaults.SideMargin)
                .semantics { contentDescription = strings.suggestions }.testTag(FluidAskAriaTags.Suggestions),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              suggestions.forEachIndexed { index, text ->
                key(index, text) {
                  val owner = rememberAriaCommandOwner(state, enabled = suggestionsShown)
                  FluidChipPill(text, backdrop, onClick = { if (owner.valid()) send(text) }, modifier = Modifier.testTag(FluidAskAriaTags.suggestion(index)))
                }
              }
            }
          }
        }
        AskAriaField(state, turn, backdrop, tint, ids, kind, reduced, pull, send, onStop, onRetry, onClose, onAdd, onVoice, onStopListening,
          level, tray, details, onCopy, onContinue, strings, newChat, input, maxHeight, Modifier.layoutId(AskAriaSlot.Field))
        // La Perla nella goccia sopra il campo sta **sopra** il vetro e non dentro: quando la goccia confluisce nel campo
        // il suo vetro esce col suo contenuto, e la Perla non deve restarci come un'ombra. In testa alla risposta invece è
        // contenuto del vetro del campo (vedi [AskAriaField]). Il suo posto è il logo (F9.16d): un tocco, una chat nuova.
        val side = LocalFluidGlassAppearance.current
        SideEffect { state.dockSide = side }
        if (pillShown) {
          // Mentre Aria lavora la goccia (con la sua Perla) è il tasto dei passaggi, la scelta 6: il logo non è un tasto
          // suo, così un tocco appena mandata la domanda (la pillola è ancora stretta) non la ferma. Il suo posto segue il
          // dito senza ascoltarlo, e il tocco passa alla goccia.
          val logo = stage != FluidAskAriaStage.Working
          AskAriaLogo(
            state, strings, newChat,
            Modifier.layoutId(AskAriaSlot.Mark).then(if (logo) Modifier.askAriaPullDrag(pull) else Modifier.offset { IntOffset(0, pull.offset.roundToInt()) }),
            enabled = logo,
          ) {
            if (state.markPlace == AskAriaMarkPlace.Pill && !state.flying) {
              // In chat la frase accanto dice già lo stato: la Perla non lo ripete a TalkBack.
              state.Mark(FluidAskAriaDefaults.MarkSize, announce = false, level = level)
            }
          }
        }
        Spacer(Modifier.layoutId(AskAriaSlot.Marker).testTag(FluidAskAriaTags.Dock))
      },
      modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
      val width = constraints.maxWidth
      val height = constraints.maxHeight
      val side = FluidAskAriaDefaults.SideMargin.roundToPx()
      val gap = AboveFieldGap.roundToPx()
      val pillStart = PillStart.roundToPx()
      val reserved = FluidAskAriaDefaults.FieldHeight.roundToPx()
      val rowMax = (height - reserved).coerceAtLeast(0)
      val pill = measurables.firstOrNull { it.layoutId == AskAriaSlot.Pill }
        ?.measure(Constraints(maxWidth = (width - pillStart - side).coerceAtLeast(0), maxHeight = rowMax))
      // La finestra della fila comincia al centro della goccia, sotto di lei: la fila ci sparisce dietro (F9.16d). Da ferma
      // comincia 8 dp dopo la goccia, come prima ([SuggestionsLead], dentro lo scorrimento).
      val suggestionsStart = pillStart + FluidAskAriaDefaults.PillHeight.roundToPx() / 2
      val chips = measurables.firstOrNull { it.layoutId == AskAriaSlot.Suggestions }
        ?.measure(Constraints(maxWidth = (width - suggestionsStart).coerceAtLeast(0), maxHeight = rowMax))
      // La riga della goccia: alta quanto il suo bersaglio (48 dp), o quanto una frase su due righe col testo grande.
      val rowBox = max(pill?.height ?: 0, FluidAskAriaDefaults.PillTarget.roundToPx())
      val above = ((rowBox + gap) * room).roundToInt().coerceIn(0, rowMax)
      val fieldWidth = (width - side * 2).coerceAtLeast(0)
      val field = measurables.first { it.layoutId == AskAriaSlot.Field }
        .measure(Constraints(minWidth = fieldWidth, maxWidth = fieldWidth, maxHeight = (height - above).coerceAtLeast(0)))
      val occupied = (above + field.height).coerceAtMost(height)
      val markSize = FluidAskAriaDefaults.MarkSize.roundToPx()
      val logo = LogoTarget.roundToPx()
      val mark = measurables.firstOrNull { it.layoutId == AskAriaSlot.Mark }?.measure(Constraints.fixed(logo, logo))
      val marker = measurables.first { it.layoutId == AskAriaSlot.Marker }.measure(Constraints.fixed(width, occupied))
      val total = occupied + (FluidAskAriaDefaults.KeyboardGap * 2).roundToPx()
      if (state.occupiedHeightPx != total) state.occupiedHeightPx = total
      layout(width, height) {
        val fieldTop = height - field.height
        // I pezzi che si possono trascinare si posano più su di quanto la superficie è scesa: chi ascolta il dito resta
        // fermo nella finestra, e il loro vetro riscende di altrettanto (vedi [askAriaPullDrag]).
        val pulled = pull.offset.roundToInt()
        field.place(side, fieldTop - pulled)
        val rowBottom = fieldTop - gap
        pill?.place(pillStart, rowBottom - pill.height - pulled)
        chips?.place(suggestionsStart, rowBottom - (rowBox + chips.height) / 2 - pulled)
        // La Perla nel tondo della goccia, sull'asse del «+», al centro del bersaglio del logo. Il logo si trascina come
        // la goccia: si posa più su e il suo contenuto riscende (vedi [askAriaPullDrag]).
        val markX = side + FluidAskAriaDefaults.FieldRadius.roundToPx() - markSize / 2
        mark?.place(markX - (logo - markSize) / 2, rowBottom - (pill?.height ?: rowBox) / 2 - markSize / 2 - (logo - markSize) / 2 - pulled)
        marker.place(0, height - occupied)
      }
    }
  }
}

/** Di quanto sale il campo entrando, quando non lo porta la tastiera. */
private val DockEntry = 28.dp

/**
 * Il trascinamento in giù della superficie (F9.16c, scelta di Alessio del 30 novembre 2026): **la superficie segue il
 * dito**; lasciata oltre la soglia si rimpicciolisce nella goccia, sotto torna su con la molla dei fogli
 * ([fluidAskAriaPullEnd]). Si prende dal vetro: il campo, la goccia, i suggerimenti ([askAriaPullDrag]).
 *
 * - **Non ruba lo scorrimento.** Dentro una zona che scorre ([askAriaPullZone]: la risposta lunga, una bozza di molte
 *   righe) il gesto è della zona finché ha da scorrere indietro; quando è in cima e il dito scende ancora, quello che
 *   lei non usa passa alla superficie ([connection]) e da lì in poi il gesto è della superficie. Dalla testa della
 *   risposta, che non scorre, si trascina sempre.
 * - **Non ruba i gesti di sistema.** È solo verticale e solo in giù, parte dal vetro e non dichiara zone escluse: il
 *   gesto «indietro» dai bordi e quello dal fondo restano del sistema. Se il sistema si prende il dito a metà, la
 *   superficie torna al suo posto.
 *
 * Lo spostamento è uno stato semplice e non un `Animatable`: deve arrivare nello stesso fotogramma del dito.
 * L'animazione serve solo per tornare a posto.
 */
@Stable
private class AskAriaPull(private val scope: CoroutineScope) {
  /** Di quanto la superficie è scesa sotto il suo posto, in px. */
  var offset by mutableFloatStateOf(0f)
    private set

  // Scritti a ogni composizione: le soglie in px, «Riduci movimento», e che cosa vuol dire rimpicciolirsi.
  var travelPx = 0f
  var flingPx = 0f
  var reduced = false
  var onShrink: () -> Unit = {}

  /** Le zone che scorrono in verticale dentro la superficie. */
  val zones = ArrayList<AskAriaPullZone>()

  private var settling: Job? = null

  /** Il dito sposta la superficie di [delta] px (in giù positivo), mai sopra il suo posto. Restituisce quanto ne ha usato. */
  fun dragBy(delta: Float): Float {
    settling?.cancel()
    val before = offset
    offset = (before + delta).coerceAtLeast(0f)
    return offset - before
  }

  /**
   * Vero se un trascinamento in giù partito da [at] (coordinate della radice) è della superficie: non lo è dentro una
   * zona che ha ancora da scorrere indietro.
   */
  fun free(at: Offset): Boolean = zones.none { zone -> zone.keeps() && zone.bounds()?.contains(at) == true }

  /** Il dito la lascia con [velocity] px al secondo. Rimpicciolita resta dov'è mentre sfuma: la rimette a posto [reset]. */
  fun release(velocity: Float) {
    if (offset <= 0f) return
    when (fluidAskAriaPullEnd(offset, velocity, travelPx, flingPx)) {
      AskAriaPullEnd.Shrink -> {
        settling?.cancel()
        onShrink()
      }
      AskAriaPullEnd.Back -> settle(velocity)
    }
  }

  /** Torna al suo posto: con la molla dei fogli, o subito con «Riduci movimento». */
  fun settle(velocity: Float = 0f) {
    settling?.cancel()
    if (offset <= 0f) return
    if (reduced) {
      offset = 0f
      return
    }
    settling = scope.launch {
      animate(offset, 0f, initialVelocity = velocity, animationSpec = FluidMotion.SheetSettle) { value, _ ->
        offset = value.coerceAtLeast(0f)
      }
    }
  }

  fun reset() {
    settling?.cancel()
    offset = 0f
  }

  /**
   * Quello che una zona che scorre lascia alla superficie: è arrivata in cima e il dito scende ancora. È il passaggio
   * di mano: dal fotogramma dopo la superficie è scesa, e il gesto lo tiene [askAriaPullDrag].
   */
  val connection = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
      // Solo il dito, mai lo slancio di uno scorrimento: una risposta lanciata verso la cima non trascina la superficie.
      if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
      return Offset(0f, dragBy(available.y))
    }
  }
}

/** Una zona della superficie che scorre in verticale: finché [keeps] è vero, un trascinamento partito lì dentro è suo. */
private class AskAriaPullZone(val bounds: () -> Rect?, val keeps: () -> Boolean)

/** Dichiara questo pezzo come zona che scorre: [keeps] dice se adesso ha da scorrere indietro (non è in cima). */
@Composable
private fun Modifier.askAriaPullZone(pull: AskAriaPull, keeps: () -> Boolean): Modifier {
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  val currentKeeps by rememberUpdatedState(keeps)
  DisposableEffect(pull) {
    val zone = AskAriaPullZone({ coordinates[0]?.takeIf { it.isAttached }?.boundsInRoot() }, { currentKeeps() })
    pull.zones += zone
    onDispose { pull.zones -= zone }
  }
  return onPlaced { coordinates[0] = it }
}

/**
 * Il trascinamento in giù preso da un pezzo della superficie: il campo, la goccia, i suggerimenti.
 *
 * **Chi ascolta il dito resta fermo nella finestra.** Un nodo che segue il dito esattamente non lo vede più muoversi
 * (nelle sue coordinate la posizione non cambia), e Compose non gli consegna quell'evento: con `Modifier.draggable` sul
 * pezzo la superficie seguiva il dito a metà, e leggendo il dito nelle coordinate della radice a scatti, un evento
 * saltato ogni tre. Per questo il modificatore fa due cose, in quest'ordine: **ascolta**, e poi **riabbassa** quello che
 * viene dopo di lui (il vetro, il contenuto) di quanto la superficie è scesa. Il contenitore scende, chi lo posa mette il
 * pezzo più su di altrettanto ([AskAriaDock]), e il pezzo riscende: il vetro e il contenuto restano fermi nel
 * contenitore (nessun viaggio del piano), chi ascolta resta fermo nella finestra. Va quindi scritto **prima** del vetro.
 *
 * Il dito si guarda **prima dei figli** (il passaggio iniziale): così il gesto parte anche da sopra un tasto, e mentre la
 * superficie è scesa la risposta sotto il dito non scorre.
 */
@Composable
private fun Modifier.askAriaPullDrag(pull: AskAriaPull): Modifier {
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  return this.onPlaced { coordinates[0] = it }.pointerInput(pull) {
    val slop = viewConfiguration.touchSlop
    val tracker = VelocityTracker()
    awaitEachGesture {
      fun root(change: PointerInputChange): Offset =
        coordinates[0]?.takeIf { it.isAttached }?.localToRoot(change.position) ?: change.position
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      val start = root(down)
      var last = start.y
      var mine = false
      var sideways = false
      var lifted = false
      tracker.resetTracking()
      tracker.addPosition(down.uptimeMillis, start)
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          val at = root(change)
          tracker.addPosition(change.uptimeMillis, at)
          if (!change.pressed) {
            // Lasciata: vale anche per quello che lo scorrimento della risposta le ha passato all'ultimo momento.
            lifted = true
            if (mine) pull.dragBy(at.y - last)
            if (pull.offset > 0f) pull.release(tracker.calculateVelocity().y)
            break
          }
          val step = at.y - last
          last = at.y
          if (!mine && !sideways) {
            val dx = at.x - start.x
            val dy = at.y - start.y
            when {
              // Già scesa (sta tornando su, o la risposta le ha appena passato il gesto): la si riprende al volo.
              pull.offset > 0f -> mine = true
              // Un gesto di lato (la fila dei suggerimenti, il gesto «indietro» dal bordo): non è suo.
              abs(dx) > slop && abs(dx) >= abs(dy) -> sideways = true
              dy > slop && pull.free(start) -> {
                mine = true
                // Lo scarto del tocco non si recupera: la superficie parte da ferma.
                pull.dragBy(dy - slop)
                change.consume()
                continue
              }
            }
          }
          if (mine) {
            pull.dragBy(step)
            change.consume()
          }
        }
      } finally {
        // Il gesto tolto a metà (il sistema si è preso il dito, il pezzo è uscito dalla composizione): non resta a metà.
        if (!lifted && mine) pull.settle()
      }
    }
  }.offset { IntOffset(0, pull.offset.roundToInt()) }
}

/** Lo spazio fra il bersaglio della goccia (48 dp, col tondo da 40 al centro) e il campo: col margine del bersaglio fa 6 dp. */
private val AboveFieldGap = FluidAskAriaDefaults.PillGap - (FluidAskAriaDefaults.PillTarget - FluidAskAriaDefaults.PillHeight) / 2

/** Dove comincia la goccia: 6 dp dentro il bordo del campo, così il centro del tondo da 40 sta a 26 dp, sull'asse del «+». */
private val PillStart = FluidAskAriaDefaults.SideMargin + (FluidAskAriaDefaults.FieldRadius - FluidAskAriaDefaults.PillHeight / 2)

/** Il bersaglio del logo attorno alla Perla da 24 dp: 48 dp, come ogni tasto. */
private val LogoTarget = 48.dp

/** Di quanto il bersaglio del logo esce dalla Perla, da ogni lato. */
private val LogoReach = (LogoTarget - FluidAskAriaDefaults.MarkSize) / 2

/**
 * Il logo di Aria come tasto (F9.16d, scelta di Alessio del 30/11 dal tablet): nella goccia sopra il campo e in testa
 * alla risposta. Un tocco comincia **una chat nuova** ([FluidAskAriaState.newChat]) e la Perla fa il suo tuffo: la
 * piccola si tuffa nella grande e riesce, il gesto del riposo, che è lo stato di una chat appena cominciata. Il bersaglio
 * è di 48 dp attorno alla Perla; la Perla la mette [content] (se in quel momento sta lì), qui c'è il tocco. Per TalkBack
 * è un tasto col nome di Aria e il suo stato, e l'azione «Nuova chat».
 */
@Composable
private fun AskAriaLogo(
  state: FluidAskAriaState, strings: FluidAskAriaStrings, onNewChat: () -> Unit, modifier: Modifier,
  enabled: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val name = strings.mark.describeTurn(state.markState, state.turn?.queued == true)
  val owner = rememberAriaCommandOwner(state, enabled = enabled)
  val start = { if (owner.valid() && state.isOpen) onNewChat() }
  Box(
    modifier
      .size(LogoTarget)
      // Spento (mentre Aria lavora, nella goccia) è solo il posto della Perla: niente tocco e niente nome, che sono della
      // goccia che lo contiene.
      .then(
        if (!enabled) {
          Modifier
        } else {
          Modifier
            .semantics(mergeDescendants = true) {
              contentDescription = name
              onClick(label = strings.newChat) { start(); true }
            }
            .fluidPressable(onClick = start, pressedScale = 1f, role = Role.Button)
            .testTag(FluidAskAriaTags.Logo)
        },
      ),
    contentAlignment = Alignment.Center,
    content = content,
  )
}

/** Dove la fila dei suggerimenti comincia da ferma, nella sua finestra che parte dal centro della goccia: 8 dp dopo la goccia. */
private val SuggestionsLead = FluidAskAriaDefaults.PillHeight / 2 + 8.dp

/** Il bordo morbido del tondo della goccia dietro cui la fila sparisce. */
private val SuggestionsSoftEdge = 4.dp

/** Quanto sopra e sotto la fila si tiene di quello che i suggerimenti disegnano fuori da sé (l'ombra del vetro). */
private val SuggestionsShadowRoom = 30.dp

/**
 * La fila dei suggerimenti sparisce **dietro la goccia** (F9.16d). Sul Tab S9 Alessio ha visto un taglio dritto accanto al
 * logo: era il bordo della finestra della fila, che cominciava 8 dp dopo la goccia e tagliava di netto i suggerimenti e
 * la loro ombra (un riquadro alto quanto la fila più l'ombra). Ora la finestra comincia al centro della goccia e qui, sul
 * disegno della fila:
 *
 * - dentro il tondo della goccia la fila non c'è: ci entra dal bordo curvo, morbido di [SuggestionsSoftEdge], come gli
 *   allegati dietro il bordo del campo (F8.34b);
 * - quello che le si avvicina sfuma: trasparente al centro della goccia, pieno appena fuori dal suo bordo. Così anche
 *   l'ombra sopra e sotto la goccia non ha un bordo dritto.
 *
 * Il disegno passa da uno strato suo, alto quanto la fila più [SuggestionsShadowRoom] sopra e sotto (l'ombra resta
 * intera), e solo quando la fila è scorsa: da ferma niente le arriva vicino, e si disegna come prima. Il bersaglio dei
 * tocchi non cambia.
 */
private fun Modifier.askAriaSuggestionsEdge(scroll: ScrollState): Modifier = drawWithContent {
  if (scroll.value == 0) {
    drawContent()
    return@drawWithContent
  }
  val r = (FluidAskAriaDefaults.PillHeight / 2).toPx()
  val soft = SuggestionsSoftEdge.toPx()
  val room = SuggestionsShadowRoom.toPx()
  val centre = Offset(0f, size.height / 2f)
  val area = Rect(-(r + soft), -room, size.width, size.height + room)
  drawIntoCanvas { canvas ->
    canvas.saveLayer(area, Paint())
    drawContent()
    drawCircle(
      Brush.radialGradient(0f to Color.Black, r / (r + soft) to Color.Black, 1f to Color.Transparent, center = centre, radius = r + soft),
      radius = r + soft,
      center = centre,
      blendMode = BlendMode.DstOut,
    )
    drawRect(
      Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = r + soft),
      topLeft = area.topLeft,
      size = area.size,
      blendMode = BlendMode.DstIn,
    )
    canvas.restore()
  }
}

/** Il vetro della goccia: un pannello piccolo, che gira col lato come la pillola ridotta dell'assistente. */
@Composable
private fun Modifier.askAriaPillGlass(backdrop: GlassBackdropState, tint: GlassTint): Modifier = fluidGlassPanel(
  backdrop = backdrop, tint = tint, shape = AskAriaPillShape,
  role = FluidAssistantSurface.CollapsedPill.role, large = FluidAssistantSurface.CollapsedPill.large,
)

/**
 * La goccia sopra il campo: un tondo di vetro col posto della Perla; con una frase, una pillola larga quanto la frase.
 * [glass] le dà il vetro, e si chiama **dentro** il contenitore che lo disegna: un pezzo del contenitore della superficie
 * (e allora confluisce nel campo), o un vetro suo.
 */
@Composable
private fun AskAriaPill(
  state: FluidAskAriaState, turn: FluidAskAriaTurn?, onRetry: (() -> Unit)?,
  strings: FluidAskAriaStrings, reduced: Boolean, modifier: Modifier, glass: @Composable Modifier.() -> Modifier,
) {
  val working = state.stage == FluidAskAriaStage.Working
  val text = when {
    !working -> null
    turn?.queued == true -> stringResource(R.string.fluid_aria_queued)
    else -> turn?.error ?: turn?.status
  }
  val failed = working && turn?.state == FluidAriaState.Error
  val retry = failed && turn?.retryable == true && onRetry != null
  val owner = rememberAriaCommandOwner(state, turn?.id, working)
  val show = { if (owner.valid() && state.stage == FluidAskAriaStage.Working) state.onPill() }
  val name = strings.mark.describeTurn(state.markState, state.turn?.queued == true)
  Box(
    modifier
      .heightIn(min = FluidAskAriaDefaults.PillTarget)
      // Col campo la goccia è il logo, e il tocco è suo (F9.16d: una chat nuova, [AskAriaLogo], col nome di Aria per
      // TalkBack). Mentre Aria lavora la goccia intera, Perla compresa, apre i passaggi svolti (la scelta 6): è questa
      // l'azione che TalkBack legge, e senza la frase accanto dice chi è.
      .then(
        if (!working) {
          Modifier
        } else {
          Modifier
            .semantics(mergeDescendants = true) {
              if (text == null) contentDescription = name
              onClick(label = strings.showSteps) { show(); true }
            }
            .fluidPressable(onClick = show, pressedScale = 1f, role = Role.Button)
        },
      )
      .testTag(FluidAskAriaTags.Pill),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      Modifier
        .heightIn(min = FluidAskAriaDefaults.PillHeight)
        .glass()
        .then(if (reduced) Modifier else Modifier.animateContentSize(FluidMotion.standard()))
        .padding(horizontal = (FluidAskAriaDefaults.PillHeight - FluidAskAriaDefaults.MarkSize) / 2, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidAssistantPanelContent {
        AskAriaMarkSlot(state, AskAriaMarkPlace.Pill)
        if (text != null) {
          Spacer(Modifier.width(8.dp))
          // La frase nuova sale e prende il posto della vecchia; per TalkBack è un'area viva, detta a ogni cambio.
          AnimatedContent(
            targetState = text,
            transitionSpec = {
              if (reduced) fadeIn(FluidMotion.reducedFade()) togetherWith fadeOut(FluidMotion.reducedFade())
              else (slideInVertically(FluidMotion.standard()) { it / 2 } + fadeIn(FluidMotion.fadeIn())) togetherWith
                (slideOutVertically(FluidMotion.standard()) { -it / 2 } + fadeOut(FluidMotion.fadeOut()))
            },
            modifier = Modifier.weight(1f, fill = false),
            label = "ask aria status",
          ) { line ->
            Text(
              line,
              style = MaterialTheme.typography.labelLarge,
              color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(FluidAskAriaTags.Status),
            )
          }
          if (retry) {
            key(state.conversationKey, turn?.id) {
              val retryOwner = rememberAriaCommandOwner(state, turn?.id)
              FluidButton(strings.retry, onClick = {
                val now = state.turn
                if (retryOwner.valid() && state.stage == FluidAskAriaStage.Working &&
                  now?.state == FluidAriaState.Error && now.retryable && !now.queued
                ) onRetry?.invoke()
              }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small,
                modifier = Modifier.testTag(FluidAskAriaTags.Retry))
            }
          }
        }
      }
    }
  }
}

/** Il vetro del campo: sopra, quello che Aria ha da dire; in fondo, la riga di scrittura, che si misura per prima. */
@Composable
private fun AskAriaField(
  state: FluidAskAriaState, turn: FluidAskAriaTurn?, backdrop: GlassBackdropState, tint: GlassTint, ids: FluidGlassNamespace,
  kind: AskAriaTray, reduced: Boolean, pull: AskAriaPull, send: (String) -> Unit, onStop: () -> Unit, onRetry: (() -> Unit)?, onClose: () -> Unit,
  onAdd: (() -> Unit)?, onVoice: (() -> Unit)?, onStopListening: () -> Unit, level: () -> Float,
  tray: (@Composable RowScope.() -> Unit)?, details: (@Composable ColumnScope.() -> Unit)?, onCopy: (() -> Unit)?,
  onContinue: (() -> Unit)?, strings: FluidAskAriaStrings, newChat: () -> Unit, input: FluidAskAriaInput, maxHeight: Dp,
  modifier: Modifier,
) {
  // Con del testo da leggere il campo è un pannello, e come i pannelli con del testo scurisce in continuo (F3.2e);
  // vuoto è una capsula, che gira.
  val reading = kind == AskAriaTray.Brief || kind == AskAriaTray.Open
  val largeText = LocalDensity.current.fontScale > 1.2f
  // Il tetto della risposta: il 60% dello schermo; col tetto di chi ospita (F8.68, K-07.5) quello che resta sotto di lui.
  val openMax = if (largeText || maxHeight.isSpSpecified) Dp.Unspecified
    else (LocalConfiguration.current.screenHeightDp * FluidAskAriaDefaults.OpenMaxFraction).dp
  Box(
    modifier
      // Il gesto «trascina in giù»: chi ascolta il dito sta prima del vetro, fermo nella finestra (vedi [askAriaPullDrag]).
      .askAriaPullDrag(pull)
      .fluidGlassId(FieldGlassId, ids)
      .fluidGlassPanel(backdrop = backdrop, tint = tint, shape = AskAriaFieldShape, role = FluidAssistantSurface.Composer.role, large = reading)
      .clip(AskAriaFieldShape)
      .testTag(FluidAskAriaTags.Glass)
      // Quello che la risposta che scorre lascia alla superficie, quando è in cima.
      .nestedScroll(pull.connection),
  ) {
    Column(Modifier.fillMaxWidth()) {
      val column = this
      FluidAssistantPanelContent {
        with(column) {
          AnimatedContent(
            targetState = kind,
            modifier = Modifier.weight(1f, fill = false).then(if (openMax.isSpSpecified) Modifier.heightIn(max = openMax) else Modifier),
            transitionSpec = {
              if (reduced) {
                (fadeIn(FluidMotion.reducedFade()) togetherWith fadeOut(FluidMotion.reducedFade())) using SizeTransform(clip = false) { _, _ -> snap() }
              } else {
                // In ingresso la forma la porta il vetro. In uscita anche l'area dei
                // tocchi si restringe con la molla, senza scoprire subito la pagina.
                (fadeIn(FluidMotion.shapeFirstFadeIn()) togetherWith fadeOut(FluidMotion.shapeFirstFadeOut())) using
                  SizeTransform(clip = false) { _, _ -> if (state.fusing && targetState != AskAriaTray.None) snap() else FluidMotion.standard() }
              }
            },
            contentAlignment = Alignment.TopStart,
            label = "ask aria tray",
          ) { shown ->
            when (shown) {
              AskAriaTray.None -> Spacer(Modifier.fillMaxWidth())
              AskAriaTray.Chips -> Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = TrayInset, end = TrayInset, top = TrayInset),
                horizontalArrangement = Arrangement.spacedBy(TrayInset),
                verticalAlignment = Alignment.CenterVertically,
              ) { tray?.invoke(this) }
              AskAriaTray.Brief -> AskAriaBrief(state, turn, strings)
              AskAriaTray.Open -> {
                // AnimatedContent tiene ancora in scena il pannello che sta uscendo.
                // Finisce di mostrare la sua risposta, anche se il campo ha già inviato
                // la prossima. La copia vive solo quanto questo ramo dell'animazione.
                val last = remember { mutableStateOf<AskAriaPanel?>(null) }
                val panel = if (shown == kind && turn != null) {
                  val current = AskAriaPanel(state.conversationKey, turn, state.earlier, state.pose.steps,
                    details, onCopy, onContinue, onRetry)
                  SideEffect { last.value = current }
                  current
                } else last.value
                if (panel != null && panel.conversation == state.conversationKey) {
                  val owner = rememberAriaReadingOwner(state)
                  key(panel.turn.id) {
                    val reading = rememberAriaReading(owner, panel)
                    // Anche dopo Done il massimo può crescere con la misura animata.
                    val follow = panel.earlier.isNotEmpty() || panel.turn.writing || panel.turn.queued
                    reading.followOrRestore(shown == kind && follow)
                    // I nodi cliccabili aggiornano la callback anche a pressione iniziata.
                    // L'identità dei nodi include l'apertura, quella dello scarto solo il turno.
                    key(panel.conversation) {
                      AskAriaOpen(state, panel, reading, backdrop, reduced, pull, onClose, strings, active = shown == kind)
                    }
                  }
                }
              }
            }
          }
          AskAriaInputRow(state, turn, reduced, pull, send, onStop, onAdd, onVoice, onStopListening, strings, input)
        }
      }
    }
    // La Perla in testa alla risposta: **contenuto del vetro del campo**, fuori dai contenuti che si danno il cambio (mai
    // due). Il vetro e il suo contenuto li disegna il piano, un fotogramma dopo la misura o con la sua molla: posata sopra
    // i vetri, mentre la risposta cresceva la Perla sporgeva per un attimo dal bordo (visto sul tablet, R12). Qui dentro
    // sale col vetro, nello stesso fotogramma. Il suo posto è il logo (F9.16d): un tocco, una chat nuova. Sta sopra le due
    // righe e la testa della risposta, che hanno i loro tocchi: sul logo vince il logo.
    val header = state.markPlace == AskAriaMarkPlace.Header && !state.flying
    if (reading || header) {
      AskAriaLogo(state, strings, newChat, Modifier.padding(start = HeaderInset - LogoReach, top = HeaderInset - LogoReach)) {
        if (header) {
          // In chat la domanda accanto dice già di chi è la risposta: la Perla non ripete lo stato a TalkBack.
          state.Mark(FluidAskAriaDefaults.MarkSize, announce = false, level = level)
        }
      }
    }
  }
}

/** Il margine del vassoio dentro il vetro: 6 dp, come nel campo della barra (una capsula da 40 a 6 dp è concentrica). */
private val TrayInset = 6.dp

/** La risposta in due righe: il posto della Perla, l'inizio del testo, e un tocco per aprirla. */
@Composable
private fun AskAriaBrief(state: FluidAskAriaState, turn: FluidAskAriaTurn?, strings: FluidAskAriaStrings) {
  val owner = rememberAriaCommandOwner(state, turn?.id, state.stage == FluidAskAriaStage.Brief)
  val expand = { if (owner.valid() && state.stage == FluidAskAriaStage.Brief) state.expand() }
  Column(Modifier.fillMaxWidth()) {
    Row(
      Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) { onClick(label = strings.openAnswer) { expand(); true } }
        .fluidPressable(onClick = expand, pressedScale = 1f, role = Role.Button)
        .padding(start = HeaderInset, end = 12.dp, top = HeaderInset, bottom = 10.dp)
        .testTag(FluidAskAriaTags.Brief),
      verticalAlignment = Alignment.Top,
    ) {
      AskAriaMarkSlot(state, AskAriaMarkPlace.Header)
      Spacer(Modifier.width(12.dp))
      Text(
        turn?.answer.orEmpty().ifBlank { turn?.error.orEmpty() }.replace('\n', ' '),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(top = 2.dp),
      )
      Spacer(Modifier.width(8.dp))
      FluidIcon(FluidIcons.KeyboardArrowUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 20.dp, modifier = Modifier.padding(top = 2.dp))
    }
    AskAriaDivider()
  }
}

/** Il centro della Perla in testa al vetro sta nel centro dell'angolo (26 dp), come il «+» in fondo: (52 − 24) / 2. */
private val HeaderInset = (FluidAskAriaDefaults.FieldHeight - FluidAskAriaDefaults.MarkSize) / 2

/**
 * La riga fra quello che Aria dice e la riga di scrittura: l'inchiostro del lato del vetro, tenue. Non `outlineVariant`:
 * sul buio spariva, e le righe della pagina dietro il vetro diventavano il segno più forte in quel punto.
 */
@Composable
private fun AskAriaDivider() {
  Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)))
}

/** L'inchiostro di un'azione incerta, come il tono «attenzione» dell'engine: ambra sul buio, arancio fondo sul chiaro. */
@Composable
private fun askAriaUncertainInk(): Color = if (GlassDefaults.isDarkSurface()) Color(0xFFFFB74D) else Color(0xFFE65100)

private class AskAriaPanel(
  val conversation: String,
  val turn: FluidAskAriaTurn,
  val earlier: List<FluidAskAriaTurn>,
  val steps: Boolean,
  val details: (@Composable ColumnScope.() -> Unit)?,
  val onCopy: (() -> Unit)?,
  val onContinue: (() -> Unit)?,
  val onRetry: (() -> Unit)?,
) {
  // Un'azione già acquisita dal nodo può arrivare dopo un invio e prima
  // della prossima composizione. Verifichiamo il destinatario al tocco.
  fun current(state: FluidAskAriaState): Boolean = state.conversationKey == conversation &&
    state.stage == FluidAskAriaStage.Open && !state.squeezed && state.turn?.id == turn.id
}

private class AriaReading(val id: String, val scroll: ScrollState, following: Boolean, restore: Int? = null) {
  val attached = mutableStateOf(following)
  var pendingOffset by mutableStateOf(restore?.takeIf { !following && it > 0 })
  var completeHeight by mutableStateOf<Int?>(null)
}

// Durante il recupero può arrivare prima la sola risposta breve. Il massimo
// provvisorio non sostituisce la scelta del lettore, nemmeno se si salva di nuovo.
@Composable
private fun AriaReading.followOrRestore(follow: Boolean) {
  val target = pendingOffset
  if (target == null) {
    FollowAnswer(scroll, follow, attached)
    return
  }
  LaunchedEffect(this, target) {
    val destination = snapshotFlow {
      val max = scroll.maxValue
      val height = completeHeight
      when {
        scroll.isScrollInProgress || scroll.lastScrolledBackward || scroll.lastScrolledForward -> -1
        max == Int.MAX_VALUE -> null
        max >= target -> target
        height != null && max == (height - scroll.viewportSize).coerceAtLeast(0) -> max
        else -> null
      }
    }.first { it != null }
    if (pendingOffset == target) {
      if (destination != null && destination >= 0 && destination != scroll.value) scroll.scrollTo(destination)
      pendingOffset = null
    }
  }
}

private class AriaReadingOwner(val restoredId: String? = null, val followed: Boolean = true) {
  var current: AriaReading? = null
}

@Composable
private fun rememberAriaReadingOwner(state: FluidAskAriaState) = rememberSaveable(
  state,
  saver = listSaver<AriaReadingOwner, Any>(
    save = { owner -> owner.current?.let { listOf(it.id, it.attached.value) }.orEmpty() },
    restore = { AriaReadingOwner(it[0] as String, it[1] as Boolean) },
  ),
) { AriaReadingOwner() }

/**
 * L'apertura cambia chiave alla ricreazione, il turno logico conserva il proprio ID.
 * La voce intera di ScrollState resta leggibile solo con l'identità salvata accanto.
 */
@Composable
private fun rememberAriaReading(owner: AriaReadingOwner, panel: AskAriaPanel): AriaReading {
  val id = panel.turn.id
  val reading = rememberSaveable(owner, id, saver = Saver<AriaReading, Int>(
    save = { it.pendingOffset ?: it.scroll.value },
    restore = { if (owner.restoredId == id) AriaReading(id, ScrollState(it), owner.followed, restore = it) else null },
  )) {
    // Durante una promozione in vita il testo che si stava leggendo può
    // essere ancora nella stessa storia. La scelta del lettore prevale.
    val held = owner.current?.takeIf { old ->
      old.pendingOffset == null && !old.attached.value && panel.earlier.any { it.id == old.id }
    }
    val offset = held?.scroll?.value ?: if (panel.earlier.isEmpty()) 0 else Int.MAX_VALUE
    AriaReading(id, ScrollState(offset), following = held == null)
  }
  SideEffect { owner.current = reading }
  return reading
}

/**
 * La risposta aperta, o i passaggi svolti mentre Aria lavora: in testa il posto della Perla e la domanda, poi quello che
 * ha fatto («Ci ho lavorato 6 s»), il testo che compare carattere per carattere mentre arriva e le righe piccole col loro
 * esito. Il corpo prende lo spazio che resta e scorre dentro. Sotto, **fuori dallo scorrimento**: l'avviso di una
 * risposta interrotta con «Riprova» (sempre in vista, anche sotto un testo lungo: il testo resta dove si leggeva), oppure
 * «Copia» e «PampAI ↗».
 */
@Composable
private fun AskAriaOpen(
  state: FluidAskAriaState, panel: AskAriaPanel, reading: AriaReading, backdrop: GlassBackdropState, reduced: Boolean, pull: AskAriaPull,
  onClose: () -> Unit, strings: FluidAskAriaStrings, active: Boolean,
) {
  val t = panel.turn
  val earlier = panel.earlier
  val owner = rememberAriaCommandOwner(state, t.id, active)
  fun current() = owner.valid() && panel.current(state)
  val previous = remember { BringIntoViewRequester() }
  val scope = rememberCoroutineScope()
  val scheme = MaterialTheme.colorScheme
  val largeText = LocalDensity.current.fontScale > 1.2f
  val hasAnswer = t.answer.isNotBlank()
  // La risposta già scritta che si espande (dalle due righe, o riaperta dalla goccia) entra carattere per carattere, col
  // testo che appare di M7, come quando arrivava (F9.16d, «mi ero spiegato male»): per un passaggio il testo è «quello
  // che arriva», poi è finito, e i caratteri in volo finiscono il loro arrivo. Con «Riduci movimento» compare e basta.
  val entering = remember { state.arrive && !reduced }
  var arriving by remember { mutableStateOf(entering) }
  LaunchedEffect(Unit) {
    state.arrive = false
    if (arriving) {
      withFrameNanos { }
      arriving = false
    }
  }
  val semantics = if (active) Modifier.semantics { paneTitle = strings.answerPane }.testTag(FluidAskAriaTags.Answer)
    else Modifier.clearAndSetSemantics { }
  Column(Modifier.fillMaxWidth().then(semantics)) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = FluidAskAriaDefaults.FieldHeight).padding(start = HeaderInset, end = FluidAskAriaDefaults.ActionInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // In alto, anche quando la domanda va su due righe (testo grande): lo stesso posto di «due righe».
      AskAriaMarkSlot(state, AskAriaMarkPlace.Header, Modifier.align(Alignment.Top).padding(top = HeaderInset))
      Spacer(Modifier.width(12.dp))
      Text(if (earlier.isEmpty()) t.question else strings.answerPane, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant,
        maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      if (earlier.isNotEmpty()) {
        FluidCapsuleAction(FluidIcons.KeyboardArrowUp, stringResource(R.string.fluid_aria_previous_answer),
          {
            if (current() && state.earlier.lastOrNull()?.id == earlier.last().id) {
              reading.attached.value = false
              reading.pendingOffset = null
              scope.launch { if (current()) previous.bringIntoView() }
            }
          }, size = FluidAskAriaDefaults.ActionSize, tint = scheme.onSurfaceVariant)
      }
      if (hasAnswer) {
        FluidCapsuleAction(FluidIcons.KeyboardArrowDown, strings.reduce, { if (current()) state.brief() }, size = FluidAskAriaDefaults.ActionSize,
          tint = scheme.onSurfaceVariant, modifier = Modifier.testTag(FluidAskAriaTags.Reduce))
      }
      FluidCapsuleAction(FluidIcons.Close, strings.close, { if (current()) { state.close(); onClose() } }, size = FluidAskAriaDefaults.ActionSize,
        tint = scheme.onSurfaceVariant, modifier = Modifier.testTag(FluidAskAriaTags.Close))
    }
    val scroll = reading.scroll
    // Misura naturale, dentro animateContentSize. Solo l'elenco completo può
    // confermare che la storia è diventata davvero più corta.
    val measure = if (reading.pendingOffset == null || state.recoveringTurns) Modifier else Modifier.layout { child, constraints ->
      val body = child.measure(constraints)
      reading.completeHeight = body.height
      layout(body.width, body.height) { body.place(0, 0) }
    }
    Column(
      // Il gesto «trascina in giù» non ruba lo scorrimento: finché la risposta non è in cima, qui dentro è suo.
      Modifier.weight(1f, fill = false).askAriaPullZone(pull) { scroll.value > 0 }.verticalScroll(scroll).padding(horizontal = 20.dp)
        .then(if (reduced) Modifier else Modifier.animateContentSize(FluidMotion.standard())).then(measure),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      earlier.forEach { old ->
        key(old.id) {
          Text(old.question, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant,
            modifier = if (old.id == earlier.last().id) Modifier.bringIntoViewRequester(previous) else Modifier)
          AskAriaTurnBody(old, reduced)
          old.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error) }
          AskAriaDivider()
        }
      }
      if (earlier.isNotEmpty()) Text(t.question, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
      key(t.id) { AskAriaTurnBody(t, reduced, current = true, arriving = arriving, showSteps = panel.steps) }
      // Lo slot può leggere già il turno successivo. All'uscita smontiamo i
      // suoi nodi, annullando anche una pressione iniziata durante la lettura.
      if (active && panel.current(state)) panel.details?.invoke(this)
      Spacer(Modifier.height(2.dp))
    }
    val error = t.error
    if (error != null) {
      // L'avviso breve di una domanda fallita o interrotta: fuori dallo scorrimento, sempre in vista. Per TalkBack è
      // un'area viva: l'errore si sente una volta, con le sue parole (non «Risposta pronta»).
      Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag(FluidAskAriaTags.Notice),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FluidIcon(FluidIcons.Error, null, tint = scheme.error, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(error, style = MaterialTheme.typography.bodyMedium, color = scheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        if (t.retryable && panel.onRetry != null) {
          val retry = rememberAriaCommandOwner(state, t.id, active)
          FluidButton(strings.retry, onClick = {
            val now = state.turn
            if (retry.valid() && current() && now?.state == FluidAriaState.Error && now.retryable && !now.queued) panel.onRetry()
          }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small,
            modifier = Modifier.testTag(FluidAskAriaTags.Retry))
        }
      }
    } else if (t.finished && hasAnswer && (panel.onCopy != null || panel.onContinue != null)) {
      // «Copia» e «PampAI ↗» solo se c'è una risposta: sotto una proposta non hanno niente da portare.
      Row(Modifier.fillMaxWidth().padding(start = FluidAskAriaDefaults.ActionInset, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        if (panel.onCopy != null) {
          val copy = rememberAriaCommandOwner(state, t.id, active)
          FluidCapsuleAction(FluidIcons.ContentCopy, strings.copy, { if (copy.valid() && current()) panel.onCopy() },
            size = FluidAskAriaDefaults.ActionSize, tint = scheme.onSurfaceVariant,
            modifier = Modifier.testTag(FluidAskAriaTags.Copy))
        }
        if (panel.onContinue != null) {
          val chip = rememberAriaCommandOwner(state, t.id, active)
          AskAriaPampaiChip(backdrop, strings) { if (chip.valid() && current()) panel.onContinue() }
        }
      }
    }
    AskAriaDivider()
  }
}

@Composable
private fun AskAriaTurnBody(
  t: FluidAskAriaTurn, reduced: Boolean, current: Boolean = false, arriving: Boolean = false, showSteps: Boolean = false,
) {
  val scheme = MaterialTheme.colorScheme
  val hasAnswer = t.answer.isNotBlank()
  val status = if (t.queued) stringResource(R.string.fluid_aria_queued) else t.status
  if (t.steps.isNotEmpty() && !t.queued) {
    // I passaggi svolti: mentre lavora la sequenza cresce (aperta, se si è toccata la pillola); poi «Ci ho lavorato 6 s».
    FluidAssistantReasoning(steps = t.steps, working = !t.finished && !hasAnswer, workMillis = t.workMillis,
      initiallyExpanded = showSteps)
  } else if (t.working && !hasAnswer && status != null) {
    Text(status, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
  }
  if (hasAnswer) {
    // Il testo compare mentre arriva, carattere per carattere (M7), e così entra quando si espande (F9.16d); con
    // «Riduci movimento» compare fermo.
    FluidMarkdown(t.answer.trimEnd(), streaming = (t.writing || arriving) && !reduced, modifier = if (current) Modifier.testTag(FluidAskAriaTags.AnswerText) else Modifier)
  }
  t.notes.forEach { note ->
    // Ogni riga col suo esito: la spunta solo per una cosa fatta. Un'azione incerta o fallita ha il suo segno e il
    // suo colore (non solo il colore), perché non la si creda conclusa.
    Row(verticalAlignment = Alignment.CenterVertically) {
      FluidIcon(
        when (note.kind) {
          FluidAskAriaNoteKind.Done -> FluidIcons.CheckCircle
          FluidAskAriaNoteKind.Info -> FluidIcons.Info
          FluidAskAriaNoteKind.Uncertain -> FluidIcons.Warning
          FluidAskAriaNoteKind.Failed -> FluidIcons.Error
        },
        null,
        tint = when (note.kind) {
          FluidAskAriaNoteKind.Done -> scheme.primary
          FluidAskAriaNoteKind.Info -> scheme.onSurfaceVariant
          FluidAskAriaNoteKind.Uncertain -> askAriaUncertainInk()
          FluidAskAriaNoteKind.Failed -> scheme.error
        },
        size = 18.dp,
      )
      Spacer(Modifier.width(8.dp))
      Text(note.text, style = MaterialTheme.typography.bodyMedium,
        color = if (note.kind == FluidAskAriaNoteKind.Failed) scheme.error else scheme.onSurfaceVariant)
    }
  }
}

/** Il nome di PampAI: è un nome proprio, uguale in ogni lingua. */
private const val PampaiName = "PampAI"

/**
 * «Continua in PampAI», com'è nel prototipo approvato: una capsula con la scritta «PampAI» e la freccia che esce. La
 * scritta dice dove porta; la sola freccia era un «apri fuori» qualunque.
 *
 * R39.2 · P-140: altezza minima `32 dp` con margine verticale, cosi' a testo normale resta 32 dp al pixel e al 200%
 * cresce senza tagliare la scritta.
 */
@Composable
private fun AskAriaPampaiChip(backdrop: GlassBackdropState, strings: FluidAskAriaStrings, onClick: () -> Unit) {
  val ink = MaterialTheme.colorScheme.onSurface
  Box(
    Modifier
      .heightIn(min = 32.dp)
      .semantics(mergeDescendants = true) { contentDescription = strings.continueInPampai }
      .fluidPressable(onClick = onClick, role = Role.Button)
      .testTag(FluidAskAriaTags.Continue),
    contentAlignment = Alignment.Center,
  ) {
    // Durante un'inversione rapida il vetro annidato può essere registrato
    // fuori dal ritaglio del pannello. Il testo e l'icona si disegnano nello
    // stesso ramo di Copia e non dipendono dalla registrazione della lente.
    Spacer(Modifier.matchParentSize().glassControlSurface(backdrop = backdrop, shape = FluidCapsuleShape))
    Row(Modifier.padding(start = 12.dp, end = 10.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(PampaiName, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
      Spacer(Modifier.width(4.dp))
      FluidIcon(FluidIcons.OpenInNew, null, tint = ink, size = 16.dp)
    }
  }
}

/** Che cosa mostra il tasto a destra del campo. */
private enum class AskAriaKey { Voice, Send, Stop, StopListening, None }

/** Quante righe mostra il campo prima di scorrere dentro. */
private const val DraftLines = 6

/** Per quanto, dopo un invio, un tocco su «Ferma» non conta: il secondo tocco di un doppio tocco su «Invia». */
private const val SendGuardMillis = 400L

/**
 * La riga di scrittura, con le misure di F8.34: il «+» e il tasto a destra sono dischi da 44 dp a 4 dp dal bordo, col
 * centro a 26 dp (il centro dell'angolo); il centro della riga del testo sta sulla loro linea, anche sull'ultima di più
 * righe. Il tasto a destra ha la sua misura e non la cede (`requiredSize`): non si può schiacciare.
 */
@Composable
private fun AskAriaInputRow(
  state: FluidAskAriaState, turn: FluidAskAriaTurn?, reduced: Boolean, pull: AskAriaPull, send: (String) -> Unit, onStop: () -> Unit,
  onAdd: (() -> Unit)?, onVoice: (() -> Unit)?, onStopListening: () -> Unit, strings: FluidAskAriaStrings,
  input: FluidAskAriaInput,
) {
  val scheme = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val style = MaterialTheme.typography.bodyLarge
  val lineHeight = with(density) { if (style.lineHeight.isSp) style.lineHeight.toDp() else 24.dp }
  val line = fluidAskAriaTextLine(FluidAskAriaDefaults.FieldHeight, lineHeight, density)
  val focus = remember { FocusRequester() }
  // F8.68 · Col campo esterno la bozza la scrive chi ospita: niente fuoco e niente tastiera, mai (K-07.2).
  val external = input as? FluidAskAriaInput.External
  if (external == null) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val wanted = state.keyboard
    val had = remember { booleanArrayOf(false) }
    LaunchedEffect(wanted) {
      if (wanted) {
        // Fra la composizione e qui lo stadio può essere già cambiato (una risposta arrivata nello stesso fotogramma del
        // tocco): il fuoco chiesto adesso rimetterebbe la tastiera che nessuno vuole più.
        if (!state.keyboard) return@LaunchedEffect
        runCatching { focus.requestFocus() }
        keyboard?.show()
      } else if (had[0]) {
        focusManager.clearFocus()
        keyboard?.hide()
      }
      had[0] = wanted
    }
    // La tastiera chiusa dal sistema (il tasto indietro, il gesto): la superficie lo sa, e resta dov'è.
    val ime = WindowInsets.ime
    LaunchedEffect(wanted, density) {
      if (!wanted) return@LaunchedEffect
      var up = false
      snapshotFlow { ime.getBottom(density) > 0 }.collect { visible ->
        if (up && !visible) state.keyboardGone()
        up = visible
      }
    }
  }
  // «Ferma» compare dove c'era «Invia»: il secondo tocco di un doppio tocco (con una tastiera fisica il campo non si
  // sposta) fermerebbe la domanda appena mandata. Per un attimo dopo l'invio quel tocco non conta.
  val sentAt = remember { longArrayOf(0L) }
  val sendHere: (String) -> Unit = { text ->
    sentAt[0] = SystemClock.uptimeMillis()
    send(text)
  }
  val listening = turn?.state == FluidAriaState.Listening
  val owner = state.conversationKey
  val turnId = turn?.id
  val action = when {
    listening -> AskAriaKey.StopListening
    // Finché un invio aspetta l'app non se ne manda un altro: il tasto è «Ferma».
    state.draft.isNotBlank() && state.pending == null -> AskAriaKey.Send
    turn?.working == true -> AskAriaKey.Stop
    onVoice != null -> AskAriaKey.Voice
    else -> AskAriaKey.None
  }
  val prompt = if (turn != null) strings.placeholderAgain else strings.placeholder
  // Una bozza con più righe di quante il campo ne mostra scorre dentro il campo: lì il trascinamento è suo.
  var draftScrolls by remember { mutableStateOf(false) }
  Row(Modifier.fillMaxWidth().heightIn(min = line.row), verticalAlignment = Alignment.Bottom) {
    if (onAdd != null) {
      Box(Modifier.width(FluidAskAriaDefaults.ActionInset + FluidAskAriaDefaults.ActionSize).height(line.row)
        .padding(start = FluidAskAriaDefaults.ActionInset), contentAlignment = Alignment.Center) {
        val addOwner = rememberAriaCommandOwner(state, turnId)
        FluidCapsuleAction(FluidIcons.Add, strings.add, { if (addOwner.valid() && state.isOpen) onAdd() },
          size = FluidAskAriaDefaults.ActionSize, modifier = Modifier.testTag(FluidAskAriaTags.Add))
      }
    } else {
      Spacer(Modifier.width(20.dp))
    }
    Box(Modifier.weight(1f).heightIn(min = line.row).padding(vertical = line.padding), contentAlignment = Alignment.CenterStart) {
      if (state.draft.isEmpty()) {
        Text(prompt, style = style, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (external != null) {
        AskAriaExternalDraft(state, external, style.copy(color = scheme.onSurface), lineHeight, reduced, pull, prompt)
      } else {
        BasicTextField(
          value = state.draft,
          onValueChange = { state.draft = it },
          maxLines = DraftLines,
          onTextLayout = { draftScrolls = it.lineCount > DraftLines },
          textStyle = style.copy(color = scheme.onSurface),
          cursorBrush = SolidColor(scheme.primary),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions = KeyboardActions(onSend = { sendHere(state.draft) }),
          modifier = Modifier.fillMaxWidth().askAriaPullZone(pull) { draftScrolls }
            .focusRequester(focus).onFocusChanged { if (it.isFocused) state.focusField() }
            .semantics { contentDescription = prompt }.testTag(FluidAskAriaTags.Field),
        )
      }
    }
    // Il tasto a destra: uno solo, sulla stessa sagoma; la sua misura non si tocca.
    Box(
      Modifier.requiredSize(FluidAskAriaDefaults.ActionSize + FluidAskAriaDefaults.ActionInset * 2, line.row)
        .padding(horizontal = FluidAskAriaDefaults.ActionInset),
      contentAlignment = Alignment.Center,
    ) {
      AnimatedContent(
        targetState = action,
        // Con «Riduci movimento» il tasto cambia e basta: è il cambio più frequente della superficie.
        transitionSpec = {
          if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
          else fadeIn(FluidMotion.fadeIn()) togetherWith fadeOut(FluidMotion.fadeOut())
        },
        contentAlignment = Alignment.Center,
        label = "ask aria key",
      ) { face ->
        key(owner, turnId) {
          val command = rememberAriaCommandOwner(state, turnId, face == action && state.isOpen)
          fun current() = command.valid() && state.isOpen
          when (face) {
            // «Invia» è il tasto di tutto il sistema (F9.16c, scelta di Alessio del 30 novembre 2026): il disco di vetro
            // tinto del campo dei messaggi di PampAI, da 44 dp. Prima era un disco pieno d'accento, solo qui.
            AskAriaKey.Send -> FluidSendKey(
              strings.send, onClick = { if (current()) sendHere(state.draft) },
              modifier = Modifier.requiredSize(FluidAskAriaDefaults.ActionSize).testTag(FluidAskAriaTags.Send),
            )
            AskAriaKey.Stop -> FluidCapsuleAction(
              FluidIcons.Filled.Stop, strings.stop,
              // Un invio che aspetta ancora l'app si chiude qui (una sua risposta tardiva non conterà); poi lo ferma l'app.
              {
                if (current() && state.turn?.working == true && SystemClock.uptimeMillis() - sentAt[0] >= SendGuardMillis) {
                  state.stopPending()
                  onStop()
                }
              },
              size = FluidAskAriaDefaults.ActionSize, modifier = Modifier.testTag(FluidAskAriaTags.Stop),
            )
            AskAriaKey.StopListening -> FluidCapsuleAction(FluidIcons.Filled.Stop, strings.stopListening, { if (current()) onStopListening() },
              size = FluidAskAriaDefaults.ActionSize, tint = scheme.error, modifier = Modifier.testTag(FluidAskAriaTags.Stop))
            AskAriaKey.Voice -> FluidCapsuleAction(FluidIcons.Mic, strings.voice, { if (current()) onVoice?.invoke() }, size = FluidAskAriaDefaults.ActionSize,
              modifier = Modifier.testTag(FluidAskAriaTags.Voice))
            AskAriaKey.None -> Spacer(Modifier.size(FluidAskAriaDefaults.ActionSize))
          }
        }
      }
    }
  }
}

/** Il cursore del campo esterno: largo come quello del campo di serie. */
private val CursorWidth = 2.dp

/** Il lampeggio del cursore del campo esterno: mezzo secondo acceso e mezzo spento, come quello del campo di serie. */
private const val CursorBlinkMillis = 500L

/**
 * F8.68 · Il campo esterno (K-07.2): la bozza la scrive chi ospita ([FluidAskAriaInput.External]), e qui non c'è un
 * campo di testo. Niente fuoco e niente tastiera: è il testo della bozza, con le misure del campo di serie (fino a
 * [DraftLines] righe, poi scorre dentro, e lì il trascinamento è suo), e sopra **il cursore** o la selezione dove dice chi
 * ospita.
 *
 * - Il cursore è quello del campo di serie: 2 dp, il colore d'accento, alto quanto la riga. Lampeggia mezzo secondo
 *   acceso e mezzo spento e si riaccende a ogni lettera e a ogni spostamento; con «Riduci movimento» resta acceso.
 * - La selezione ha il colore delle selezioni del tema, dietro il testo, e allora il cursore non c'è.
 * - La riga col cursore resta in vista: in fondo mentre si scrive, più su se chi ospita sposta il cursore indietro.
 * - Un tocco dà a chi ospita il carattere più vicino al dito ([FluidAskAriaInput.External.onPlaceCursor]).
 */
@Composable
private fun AskAriaExternalDraft(
  state: FluidAskAriaState, input: FluidAskAriaInput.External, style: TextStyle, lineHeight: Dp, reduced: Boolean,
  pull: AskAriaPull, prompt: String,
) {
  val draft = state.draft
  val length = draft.length
  val asked = input.selection
  val selection = if (asked == null) TextRange(length) else TextRange(asked.start.coerceIn(0, length), asked.end.coerceIn(0, length))
  val caret = if (input.active && selection.collapsed) selection.end else null
  val marked = input.active && !selection.collapsed
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val scroll = rememberScrollState()
  // Acceso a ogni lettera e a ogni spostamento, poi lampeggia; fermo con «Riduci movimento».
  var lit by remember { mutableStateOf(true) }
  LaunchedEffect(draft, caret, reduced) {
    lit = true
    if (caret == null || reduced) return@LaunchedEffect
    while (true) {
      delay(CursorBlinkMillis)
      lit = !lit
    }
  }
  val density = LocalDensity.current
  val window = with(density) { (lineHeight * DraftLines).roundToPx() }
  LaunchedEffect(selection.end, layout, window) {
    val measured = layout ?: return@LaunchedEffect
    val rect = measured.getCursorRect(selection.end.coerceAtMost(measured.layoutInput.text.length))
    val shown = minOf(window, measured.size.height)
    val top = rect.top.roundToInt()
    val bottom = rect.bottom.roundToInt()
    if (top < scroll.value) scroll.scrollTo(top) else if (bottom > scroll.value + shown) scroll.scrollTo(bottom - shown)
  }
  val currentPlace by rememberUpdatedState(input.onPlaceCursor)
  val place = input.onPlaceCursor != null
  val selectionColour = LocalTextSelectionColors.current.backgroundColor
  val cursorColour = MaterialTheme.colorScheme.primary
  Box(
    Modifier
      .fillMaxWidth()
      .heightIn(max = lineHeight * DraftLines)
      .askAriaPullZone(pull) { (layout?.lineCount ?: 0) > DraftLines }
      .then(
        if (!place) {
          Modifier
        } else {
          Modifier.pointerInput(Unit) {
            detectTapGestures { at ->
              val measured = layout ?: return@detectTapGestures
              currentPlace?.invoke(measured.getOffsetForPosition(Offset(at.x, at.y + scroll.value)))
            }
          }
        },
      )
      .verticalScroll(scroll)
      .semantics { contentDescription = prompt }
      .testTag(FluidAskAriaTags.Field),
  ) {
    Box(Modifier.fillMaxWidth()) {
      val measured = layout?.takeIf { it.layoutInput.text.text == draft }
      if (marked && measured != null) {
        val path = measured.getPathForRange(selection.min, selection.max)
        Spacer(Modifier.matchParentSize().drawBehind { drawPath(path, selectionColour) }.testTag(FluidAskAriaTags.Selection))
      }
      BasicText(draft, Modifier.fillMaxWidth(), style = style, onTextLayout = { layout = it })
      if (caret != null && measured != null) {
        val rect = measured.getCursorRect(caret)
        Box(
          Modifier
            .offset {
              // Come il cursore del campo di serie: dentro il bordo destro anche a fine riga.
              val x = minOf(rect.left.roundToInt(), measured.size.width - CursorWidth.roundToPx()).coerceAtLeast(0)
              IntOffset(x, rect.top.roundToInt())
            }
            .size(CursorWidth, with(density) { rect.height.toDp() })
            .graphicsLayer { alpha = if (lit) 1f else 0f }
            .background(cursorColour)
            .testTag(FluidAskAriaTags.Cursor),
        )
      }
    }
  }
}
