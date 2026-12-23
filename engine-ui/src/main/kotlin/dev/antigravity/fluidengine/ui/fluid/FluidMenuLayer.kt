package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.LocalGlassModalCaptureBounds
import dev.antigravity.fluidengine.ui.glass.backdrop.glassFrameMarker
import dev.antigravity.fluidengine.ui.glass.field.glassMenuPointOfLight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsTier
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurface
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * I due layer nuovi dell'host dei modali (3.0, fase 7): i MENU (contestuale ed Expand con azioni) e
 * l'AVVISO. Stanno nell'host perche' li' il vetro e' vero — la pagina rifratta, non dipinta — e
 * condividono con il menu che si trasforma tutto quello che si vede: il viaggio ([FluidMenuJourney]),
 * il pannello e la goccia ([FluidGlassMenuPanel]), il materiale (`panelOptics`), l'aptica (Open dal
 * gesto, Tick per voce, Tap alla scelta, niente al congedo).
 */

/**
 * Un menu dell'host: la finestra di Fluid-physics che nasce dal tasto (`Expand`) o da un seme accanto
 * alla riga sollevata (menu contestuale), con dentro [FluidGlassMenuPanel].
 *
 * - **Expand**: il pannello si posa SULL'ancora e si apre sotto il dito; la sagoma parte dal tasto
 *   premuto, col suo materiale, e la sua faccia la segue nella prima parte del viaggio.
 * - **Menu contestuale**: la riga si solleva (una card di vetro sorella, [FluidLiftedPreview]) e il
 *   pannello cresce accanto a lei, da un seme sul perno piu' vicino: per geometria, non per un layer
 *   scalato. Prima il pannello classico scalava il proprio vetro.
 *
 * Il layer non suona niente: l'Open e' del gesto che apre, e solo se apre. Il congedo — scrim, back,
 * una scelta — e' silenzioso (la scelta ha il suo Tap). A dito giu', il congedo scollega il dito.
 */
@Composable
internal fun FluidMenuLayer(
  entry: FluidGlassModalEntry,
  backdrop: GlassBackdropState?,
  host: FluidGlassModalHostState,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val liquidMenu = backdrop != null && fluidMenuUsesField()
  val journey = remember { FluidMenuJourney() }
  val fade = remember { Animatable(0f, 0.001f) }
  val physics = remember { FluidPhysicsState(FluidForm.circle(Offset(1f, 1f), 1f)) }
  val selection = entry.selection
  // La nascita del contestuale col vetro liquido (sessione «contestuale»): B1 (b) di Apple, con un orologio suo e la card
  // sulla sua molla. Il menu dal tasto e quello del gruppo non la vedono: il loro viaggio resta quello di `FluidMenuJourney`.
  val birth = remember { FluidContextBirth() }
  val bornLiquid = liquidMenu && !reducedMotion && entry.presentation == FluidGlassModalPresentation.ContextMenu
  // F8.39 (M-03 di Pampa Mail): la riga e' uscita dalla lista mentre il menu era in scena o si chiudeva (la voce e'
  // ritirata, `retiring`). Non c'e' piu' una riga su cui la card possa posarsi e ricomparire: col menu aperto la card si
  // dissolve dov'e', e l'uscita aspetta anche lei.
  // F8.109 (M-115 di Pampa Mail): **col menu gia' chiuso, o che si chiude, la card se ne va subito.** La card sta sopra la
  // pagina; al posto della riga tolta salgono le righe sotto, e la sua dissolvenza da 180 ms le copriva per qualche
  // fotogramma: i testi di due righe uno sopra l'altro («Archivia» dal menu, col ritorno della card finito o quasi). La
  // lista fa uscire la riga da se', sotto le righe che salgono, come una riga tolta senza menu.
  val orphanFade = remember { Animatable(1f, 0.001f) }
  LaunchedEffect(entry.retiring, reducedMotion) {
    when {
      !entry.retiring -> orphanFade.snapTo(1f)
      reducedMotion || !entry.visible -> orphanFade.snapTo(0f)
      else -> orphanFade.animateTo(0f, FluidMotion.fadeOut(FluidContextOrphanFadeMillis))
    }
  }
  // L'uscita aspetta anche la goccia (3.0): un'azione della barra torna al suo tasto solo quando la
  // coda si e' posata su di lui, se no il tasto vero comparirebbe sopra una goccia ancora in moto. Il
  // contestuale a quel punto e' gia' spento (la dissolvenza), e non aspetta niente; la card della nascita, si'.
  val exitFinished by remember {
    derivedStateOf {
      journey.settledClosed && !fade.isRunning && fade.value <= 0.001f &&
        (entry.presentation != FluidGlassModalPresentation.Expand || physics.liquid.quiet) &&
        !birth.card.isRunning && birth.card.value <= 0.001f &&
        (!entry.retiring || (!orphanFade.isRunning && orphanFade.value <= 0.001f))
    }
  }
  // F8.39: l'immagine di una riga uscita resta viva finche' questo layer c'e'; poi si libera (vedi `releaseOnExit`).
  // R40-B2 · D4: il menu non ha una `FluidModalFocusTrap`, quindi segnala qui la sua presenza viva nell'host così
  // `blocksFocus()` conserva il blocco del Tab sulla pagina sottostante finché il menu è montato.
  DisposableEffect(entry) {
    entry.menuAttached = true
    onDispose {
      entry.menuAttached = false
      entry.releaseOnExit?.invoke()
      entry.releaseOnExit = null
    }
  }

  // Quello che l'uscita deve ancora mostrare, tenuto dall'ultimo fotogramma aperto: sono valori, e i
  // valori sopravvivono al congedo.
  var lastActions by remember { mutableStateOf(entry.actions) }
  var lastOrigin by remember { mutableStateOf<Rect?>(null) }
  var lastPreview by remember { mutableStateOf(entry.preview) }
  var lastPreviewBounds by remember { mutableStateOf(entry.previewSize) }
  var lastPaneTitle by remember { mutableStateOf(entry.paneTitle) }
  var lastPaneTint by remember { mutableStateOf(entry.paneTint) }
  var lastAnchor by remember { mutableStateOf(entry.menuAnchor) }
  var fromGroup by remember { mutableStateOf(false) }
  // F5A.4: il sollevamento del contestuale (scala viva del dito, anteprima, forma), tenuto come gli altri.
  var lastLift by remember { mutableStateOf<FluidContextLift?>(null) }
  if (entry.visible) {
    lastLift = FluidContextLifts.of(entry)
    lastActions = entry.actions
    lastOrigin = entry.origin()
    lastPreview = entry.preview
    lastPreviewBounds = entry.previewSize
    lastPaneTitle = entry.paneTitle
    lastPaneTint = entry.paneTint
    lastAnchor = entry.menuAnchor
    fromGroup = lastAnchor?.groupBounds != null
    entry.lifted = true
  }

  // Il verso si decide QUI, nella composizione che vede cambiare `visible`: la velocita' della molla
  // va letta prima che l'effetto vecchio venga cancellato (cancellato, l'Animatable la azzera). Un back
  // a meta' apertura torna indietro da dove si trova, con lo slancio che aveva.
  // Il contestuale col vetro liquido torna sempre sul contorno, dalla sagoma che si vedeva (S4c, NO 2): la si legge qui,
  // prima di cambiare verso, senza osservarla (non e' una dipendenza della composizione).
  if (bornLiquid && !entry.visible && !journey.closing) {
    birth.noteDrawnAtDismiss(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { physics.ensurePlan().bounds })
  }
  // Un congedo dal gesto Indietro parte dalla sagoma che il gesto stava tirando (S4f, NO 5), non dal pannello pieno.
  if (!entry.visible && !journey.closing) {
    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
      if (journey.backPull.value > 0f) journey.noteBackHome(physics.dropRestSlabNow())
    }
  }
  journey.retarget(if (entry.visible) 1f else 0f, onContour = bornLiquid)
  // F7.30 · Il menu tenuto pronto ([FluidMenuReadiness]): letto una volta per layer, perche' un layer non cambi strada a meta'.
  // Il menu preparato alla pressione e mai aperto non ha niente da congedare.
  val keepsReady = remember { FluidMenuReadiness.enabled }
  val everOpened = remember { booleanArrayOf(false) }
  if (entry.visible) everOpened[0] = true

  LaunchedEffect(entry.visible, reducedMotion) {
    if (keepsReady && !entry.visible && !everOpened[0]) return@LaunchedEffect
    val pose = host.menuOpeningPose?.takeIf { entry.visible }
    val openedAt = if (pose != null) entry.openedAt else 0
    // Il velo, la nascita e il congedo sull'orologio costante dei menu (S4f, NO 1): i primi fotogrammi di un menu, a 30 Hz e
    // i piu' cari, non fanno correre la nascita di nascosto. Lo stesso istante per tutti, e per la goccia (1/30 s al piu').
    withContext(fluidSteadyFrames(coroutineContext)) {
      if (entry.visible) {
        launch {
          if (reducedMotion) fade.snapTo(1f) else fade.animateTo(1f, FluidMotion.fadeIn(FluidMenuLayerFadeInMillis))
        }
      } else {
        // Congedo: nessuna scelta in corso, e il dito (se e' ancora giu') non e' piu' del menu.
        selection.cancel()
        entry.menuHandOff?.sink = null
        launch {
          if (reducedMotion) fade.snapTo(0f) else fade.animateTo(0f, FluidMotion.fadeOut(FluidMotion.MenuFadeOutMillis))
        }
      }
      when {
        !bornLiquid -> journey.run(reducedMotion, withLens = liquidMenu)
        entry.visible -> birth.open(journey)
        else -> birth.close(journey, reducedMotion)
      }
    }
    if (pose?.isActive == true) {
      pose.publishWhenMenuQuiet(
        stillOpening = { entry.openedAt == openedAt && host.topEntry() === entry },
        glassQuiet = { physics.liquid.quiet },
      )
    }
  }

  // Preparato alla pressione e mai aperto: parcheggiato, e l'ancora non si tocca (nessuna uscita da finire).
  val neverOpened = keepsReady && !everOpened[0]
  val exited = !entry.visible && (exitFinished || neverOpened)
  if (exited) {
    // La riga e il tasto tornano alla pagina qui, e non un fotogramma prima: fino ad ora c'era la
    // sagoma che li stava riportando a casa.
    if (!neverOpened) SideEffect {
      entry.lifted = false
      lastAnchor?.consume(false)
      // F8.39: la voce ritirata (la sua riga e' uscita) si toglie adesso, non un fotogramma prima.
      host.finishExit(entry)
    }
    if (!keepsReady) return
  }

  val groupAtHome = fromGroup && !entry.visible && journey.settledClosed && physics.liquid.quiet
  if (groupAtHome && lastAnchor?.hidden == true) SideEffect { lastAnchor?.consume(false) }
  // F7.30: il corpo (tutto tranne il velo) si parcheggia quando il gruppo e' a casa o l'uscita e' finita; il velo quando
  // l'uscita e' finita. Una generazione per ogni ritorno dal parcheggio: le parti che devono nascere ogni volta la seguono.
  val bodyParked = keepsReady && (exited || groupAtHome)
  val generation = remember { intArrayOf(0, 0) }
  if (bodyParked) {
    generation[1] = 1
  } else if (generation[1] == 1 && entry.visible) {
    generation[1] = 0
    generation[0]++
  }
  FluidMenuLayerContent(
    entry = entry,
    backdrop = backdrop,
    journey = journey,
    physics = physics,
    // S4f, NO 1: nella nascita dal tasto e dal gruppo il velo non va mai avanti alla goccia. L'animazione del velo parte un
    // fotogramma prima dell'orologio della nascita (lo dice la sonda: in Robolectric il velo al 63% con la nascita a 16 ms), e
    // sul Tab S9 a 30 Hz un fotogramma sono 33 ms: il velo al 60% con la goccia ancora sul tasto (f0004). Qui il velo e' la sua
    // dissolvenza letta sull'orologio della nascita, se e' piu' indietro; a nascita finita, o in chiusura, quella di sempre.
    fade = {
      val f = fade.value
      if (journey.born && !journey.closing) min(f, fluidMenuBirthFade(journey.birthClock.value)) else f
    },
    actions = lastActions,
    origin = lastOrigin,
    preview = lastPreview,
    previewBounds = lastPreviewBounds,
    paneTitle = lastPaneTitle,
    paneTint = lastPaneTint,
    anchor = if (entry.presentation == FluidGlassModalPresentation.Expand) lastAnchor else null,
    lift = lastLift,
    withLens = liquidMenu,
    birth = if (bornLiquid) birth else null,
    groupAtHome = groupAtHome,
    parking = if (keepsReady) FluidMenuParkingState(body = bodyParked, scrim = exited, generation = generation[0]) else null,
    previewAlpha = { orphanFade.value },
  )
}

/**
 * F7.30 · Il menu tenuto pronto. Fino a F7.29 il contenuto di un menu nasceva nel fotogramma della sua apertura e moriva a
 * uscita finita: a ogni apertura, anche la decima, si componevano da capo 467 funzioni, 21 nodi e 25 layer (al PC, il menu
 * del gruppo in basso), e sul Tab S9 quel fotogramma lavorava 27–34 ms sul filo principale (F7.27). Ora il contenuto resta
 * composto fra un'apertura e l'altra, **parcheggiato**: misurato ma non posato (niente disegno, niente tocchi), fuori
 * dall'albero di TalkBack e dal giro del fuoco, e **senza vetro ne' layer**: le superfici di vetro (finestra, velo, goccia,
 * anteprima del contestuale), i due materiali e lo strato della lente non si compongono finche' il menu e' parcheggiato, e
 * rinascono freschi a ogni apertura, come prima. Un
 * menu `Expand` che non si e' mai aperto si prepara alla prima pressione della sua ancora
 * ([FluidGlassModalEntry.menuReady]).
 *
 * Il menu si vede e si muove come prima: le parti che dipendono dall'istante della nascita (il vetro con la sua sonda e il
 * suo lato, gli indietro) nascono a ogni apertura. Restano le celle, il testo misurato, la struttura e il pannello.
 *
 * L'unico punto da cambiare: [enabled]. Spento, il menu nasce e muore con ogni apertura, come fino a F7.29 (le prove al bit
 * di F7.30 confrontano le due strade). Lo legge ogni layer quando nasce.
 */
internal object FluidMenuReadiness {
  @Volatile var enabled: Boolean = true
}

/** Che cosa del menu e' parcheggiato adesso ([FluidMenuReadiness]) e quante volte e' tornato dal parcheggio. */
@Immutable
internal data class FluidMenuParkingState(val body: Boolean, val scrim: Boolean, val generation: Int)

/**
 * Dove il corpo di un menu aspetta parcheggiato ([FluidMenuReadiness]): lo misura sempre (la sottocomposizione del pannello
 * gira nella misura, e il testo resta misurato), lo posa solo quando non e' parcheggiato. Parcheggiato non ha semantica e
 * il fuoco non ci entra; il gruppo del fuoco resta sempre, cambia solo la proprieta'. [afterMeasure] gira dopo la misura
 * del corpo, quando non e' parcheggiato.
 */
@Composable
private fun FluidMenuParking(parked: Boolean, afterMeasure: () -> Unit, content: @Composable () -> Unit) {
  val parkedNow by androidx.compose.runtime.rememberUpdatedState(parked)
  Layout(
    content = content,
    modifier = Modifier
      .fillMaxSize()
      .then(if (parked) Modifier.clearAndSetSemantics { } else Modifier)
      .focusProperties { onEnter = { if (parkedNow) cancelFocusChange() } }
      .focusGroup(),
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val placeables = measurables.map { it.measure(loose) }
    // Dopo il corpo, nella misura: dove la nascita di prima dava all'ancora la fase delle sue facce (vedi
    // `FluidMenuJourney.prepare(anchorPhase)`).
    if (!parked) afterMeasure()
    layout(constraints.maxWidth, constraints.maxHeight) {
      if (!parked) placeables.forEach { it.placeRelative(0, 0) }
    }
  }
}

@Composable
private fun FluidMenuLayerContent(
  entry: FluidGlassModalEntry,
  backdrop: GlassBackdropState?,
  journey: FluidMenuJourney,
  physics: FluidPhysicsState,
  fade: () -> Float,
  actions: List<FluidContextAction>,
  origin: Rect?,
  preview: androidx.compose.ui.graphics.layer.GraphicsLayer?,
  previewBounds: Rect?,
  paneTitle: String?,
  paneTint: Color?,
  anchor: FluidMenuAnchor?,
  lift: FluidContextLift? = null,
  withLens: Boolean,
  /** La nascita del contestuale col vetro liquido, o null: il viaggio dei menu di sempre. */
  birth: FluidContextBirth? = null,
  groupAtHome: Boolean,
  /** F7.30: il parcheggio del menu tenuto pronto ([FluidMenuReadiness]), o null: il contenuto nasce e muore con l'apertura. */
  parking: FluidMenuParkingState? = null,
  /** F8.39: quanto si vede la card del contestuale; scende a zero solo se la sua riga e' uscita (la voce ritirata). */
  previewAlpha: () -> Float = { 1f },
) {
  val density = LocalDensity.current
  val haptics = LocalFluidHaptics.current
  val touchSlop = LocalViewConfiguration.current.touchSlop
  val metrics = rememberFluidMenuPanelMetrics()
  val selection = entry.selection
  val bodyParked = parking?.body == true
  // La sagoma della card sollevata nasce con ogni apertura, come quando il contenuto nasceva con lei (F7.30).
  val previewPhysics = remember(parking?.generation) { FluidPhysicsState(FluidForm.circle(Offset(1f, 1f), 1f)) }
  physics.density = density.density
  // F5A.3: le voci lette una volta per composizione (il contenuto vivo di `FluidMenuActions` si rilegge qui, e una
  // voce che lascia il menu aperto si aggiorna), l'ordine e la taglia dichiarati, e i livelli del sottomenu.
  // F7.30: parcheggiato, il contenuto vivo si legge senza seguirlo: un menu chiuso non si ricompone a ogni cambio delle
  // sue voci (all'apertura si rilegge, seguito, come prima).
  val list = if (bodyParked) {
    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { fluidMenuSnapshot(actions) }
  } else {
    fluidMenuSnapshot(actions)
  }
  val order = fluidMenuOrderOf(actions)
  val elementSize = fluidMenuElementSizeOf(actions)
  val levels = remember { FluidMenuLevels() }
  levels.subscribe()
  val scope = rememberCoroutineScope()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // Le celle del livello che si vede e il pannello del livello verso cui si va: le scrive la composizione, le leggono
  // la scelta e il cambio di livello.
  val shownCells = remember { arrayOfNulls<List<FluidMenuEntry>>(1) }
  val targetPanel = remember { arrayOfNulls<Rect>(1) }

  // R39 · E-144: il motivo di una voce spenta, nel fumetto dell'engine (`FluidDisabledReason.kt`). L'origine dell'host nella
  // radice la scrive l'host qui sotto: le celle della scelta sono in pixel della radice, il fumetto in quelli dell'host.
  val reasons = rememberFluidDisabledReasonState()
  val reasonHostOrigin = remember { arrayOf(Offset.Zero) }

  // Una scelta: un colpo (Tap), poi secondo la cella. L'intestazione di un sottomenu torna indietro, una voce coi figli
  // apre il sottomenu dentro lo stesso vetro, una voce che lascia il menu aperto fa la sua azione e basta; le altre
  // chiedono il congedo e fanno l'azione, come prima. Un menu in uscita o a meta' di un cambio di livello: niente.
  // Una voce spenta: niente, e se ha un motivo (R39 · E-144) lo mostra accanto a se', col colpo del rifiuto, senza
  // chiamare `onClick` e **senza chiudere il menu**: chi tocca una voce spenta sta ancora scegliendo, il motivo parla
  // di una voce che ha sotto gli occhi, e chiuso il menu il fumetto non avrebbe piu' niente accanto a cui stare.
  val pick: (Int) -> Unit = remember(entry, haptics, levels, scope, reducedMotion, reasons) {
    { index ->
      val cell = shownCells[0]?.getOrNull(index)
      if (entry.visible && cell != null && !levels.swapping) {
        if (cell.enabled) {
          reasons.dismiss()
          haptics.play(FluidHapticEvent.Tap)
          when {
            cell.kind == FluidMenuCellKind.Header -> levels.change(-1, targetPanel[0], scope, reducedMotion)
            cell.opensSubmenu -> levels.change(cell.source, targetPanel[0], scope, reducedMotion)
            cell.action.keepsMenuOpen -> cell.action.onClick()
            else -> {
              entry.onDismissRequest()
              cell.action.onClick()
            }
          }
        } else if (cell.explainsDisabled) {
          val reason = cell.action.disabledReason
          val rect = selection.geometry?.cells?.getOrNull(index)?.takeIf { !it.isEmpty }
          if (reason != null && rect != null) {
            haptics.play(FluidHapticEvent.Reject)
            reasons.show(reason, rect.translate(-reasonHostOrigin[0]))
          }
        }
      }
    }
  }
  SideEffect {
    selection.touchSlop = touchSlop
    // R39 · E-144: la voce spenta col motivo si sceglie (per mostrarlo) ma non si accende: niente tick passandoci sopra.
    selection.onTick = {
      if (shownCells[0]?.getOrNull(selection.hovered)?.explainsDisabled != true) haptics.play(FluidHapticEvent.Tick)
    }
    selection.onPick = pick
  }
  // Il fumetto se ne va al primo dito che torna sul menu (il tocco dopo), come un avviso che si e' letto.
  LaunchedEffect(selection, reasons) {
    snapshotFlow { selection.held }.collect { if (it) reasons.dismiss() }
  }

  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(entry.visible) {
    if (entry.visible) runCatching { focusRequester.requestFocus() }
  }

  // Il back predittivo arretra lo scrim e tira il vetro verso la sorgente col dito (S4f, NO 5: sul Tab S9 il vetro restava
  // fermo fino al rilascio); completato, congeda, e il viaggio torna indietro dalla sagoma tirata. Annullato, torna al
  // pannello con la molla del menu. Lo scrim resta dov'e' al congedo: la dissolvenza parte da li'.
  var backProgress by remember { mutableFloatStateOf(0f) }
  LaunchedEffect(entry.visible) { if (entry.visible) backProgress = 0f }
  // F7.30: i due indietro si registrano di nuovo a ogni ritorno dal parcheggio. Il distributore chiama per primo l'ultimo
  // registrato: un menu tenuto pronto da prima deve stare davanti a cio' che la pagina ha registrato dopo, come quando
  // nasceva all'apertura.
  key(parking?.generation) {
    FluidPredictiveBackHandler(enabled = entry.visible) { events ->
      try {
        events.collect { event ->
          val p = event.progress.coerceIn(0f, 1f)
          backProgress = p
          if (!reducedMotion) journey.backPull.snapTo(p)
        }
        entry.onDismissRequest()
      } catch (_: CancellationException) {
        scope.launch {
          launch { journey.backPull.animateTo(0f, FluidMotion.dropOpen()) }
          androidx.compose.animation.core.animate(backProgress, 0f, animationSpec = FluidMotion.dropOpen()) { v, _ -> backProgress = v }
        }
      }
    }
    // Il back dentro un sottomenu torna al menu di prima (F5A.3); al primo livello resta quello predittivo, che congeda.
    // Composto dopo il predittivo, e quindi davanti a lui finche' un sottomenu e' aperto.
    FluidBackHandler(enabled = entry.visible && levels.openParent >= 0) {
      if (!levels.swapping) levels.change(-1, targetPanel[0], scope, reducedMotion)
    }
  }

  val noBackdrop = rememberEmptyGlassBackdrop()
  // F7.30: i materiali del velo e del pannello sono layer. Parcheggiati non si compongono (il materiale vuoto ne tiene il
  // posto): nessun layer vivo a riposo, con dentro l'ultima apertura, e alla prossima rinascono vuoti, come prima.
  val scrimGlass = if (parking?.scrim == true) noBackdrop else rememberGlassBackdrop()
  val paneGlass = if (bodyParked) noBackdrop else rememberGlassBackdrop()
  val dark = GlassDefaults.isDarkSurface()
  val panelTint = GlassDefaults.panelTint()
  // F5A.4: il contestuale ha uno scrim suo, piu' scuro di quello dei menu dal tasto (scelta di Alessio: la
  // pagina dietro scurita con una sfocatura leggera). C è di serie; la manopola `ctxscrim` serve alle catture.
  val scrimLook = if (anchor == null) FluidContextScrimTuning.look else FluidScrimLook.Modal
  // La pellicola del pannello con dentro la quota di scrim: la finestra campiona la pagina CRUDA (gli
  // exports dello scrim lo registrano a forza piena, la terza trappola), quindi lo scurimento se lo
  // dipinge da se'. Lo stesso nero dello scrim, composto sotto la pellicola.
  // F6C.20: la finestra porta la voce distruttiva in rosso, e sul tema scuro sopra uno sfondo chiaro si fa profonda
  // quanto serve al rosso (`GlassLiquidMenuDarkCeiling`), non solo al testo chiaro.
  val windowTint = remember(panelTint, dark, scrimLook) {
    panelTint.copy(overlay = panelTint.overlay.compositeOver(scrimLook.color(dark)),
      darkCeiling = dev.antigravity.fluidengine.ui.glass.field.GlassLiquidMenuDarkCeiling)
  }
  val progress: () -> Float = { journey.progress.value }
  val liquidMenu = withLens
  val pointOfLight = LocalFluidMenuPointOfLight.current

  // F7.30: parcheggiato, il menu lascia il fuoco che aveva, come quando usciva dalla composizione.
  val hadFocus = remember { booleanArrayOf(false) }
  if (bodyParked) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    SideEffect {
      if (hadFocus[0]) {
        hadFocus[0] = false
        focusManager.clearFocus(force = true)
      }
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .semantics { isTraversalGroup = true }
      .then(if (parking != null) Modifier.onFocusChanged { hadFocus[0] = it.hasFocus } else Modifier)
      .focusGroup(),
  ) {
    FluidGlassModalScrim(
      backdrop = backdrop,
      exports = scrimGlass,
      intensity = { fade() * (1f - backProgress * 0.6f) },
      interactive = entry.visible,
      onDismiss = entry.onDismissRequest,
      look = scrimLook,
      menu = true,
      parked = parking?.scrim == true,
    )
    if (groupAtHome && parking == null) return@Box // solo il velo finisce la propria dissolvenza dopo la consegna
    // F7.30: col menu tenuto pronto il corpo legge l'apertura da qui, non dallo stato della voce. Cosi' all'apertura il corpo
    // si ricompone nella misura (il suo contenuto cambia), come quando nasceva nella misura, e non prima, nella composizione:
    // il vetro che rinasce dentro di lui fa partire i suoi effetti allo stesso punto del fotogramma di prima.
    val visibleOutside = entry.visible
    val openedOutside = entry.openedAt
    FluidMenuBodyHost(parking, afterMeasure = { if (entry.visible) journey.attachAnchorPhase() }) {
    // R39 · A11-E27: l'ancora di fuoco serve alla tastiera (il fuoco entra nel menu da qui), non a TalkBack: senza
    // `hideFromAccessibility` era un nodo focalizzabile senza nome, muto, in cima a ogni menu. Il fuoco non cambia.
    Box(
      modifier = Modifier
        .size(1.dp)
        .semantics { hideFromAccessibility() }
        .focusRequester(focusRequester)
        .focusable(),
    )

    val labelWidth = rememberFluidMenuLabelMeasure()
    val subtitleWidth = rememberFluidMenuSubtitleMeasure()
    val structureMetrics = rememberFluidMenuStructureMetrics(metrics, elementSize)
    val textWrap = rememberFluidMenuTextWrap()
    val densityValue = LocalDensity.current.density
    // I figli si posano in coordinate della finestra, come il vetro: l'allineamento d'inizio in RTL li metteva a destra
    // (x = larghezza dell'host - la loro), e `absoluteOffset` ci aggiungeva il loro `left` (S4c sul Tab S9, ripresa 24).
    // M-145a (Pampa Mail, R36) · Dove sta l'host nella finestra. Il pannello si risolve in coordinate dell'host, ma la
    // scelta (`FluidMenuSelection`) parla in pixel della radice: il pannello di vetro scrive la sua geometria con
    // `localToRoot` e il dito arriva con `toRoot`. Con l'host alla radice le due misure coincidono; dentro un foglio
    // (`ViewerSheet`, `FluidGlassPageSheet`) l'host parte ~110 px piu' in basso, e la geometria scritta qui in coordinate
    // dell'host spostava il tocco sulla voce sotto («Apri con…» sceglieva «Stampa»).
    var hostRootOffset by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().onGloballyPositioned {
        val origin = it.localToRoot(Offset.Zero)
        if (origin != hostRootOffset) hostRootOffset = origin
        reasonHostOrigin[0] = origin
      },
      contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
      val host = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
      // R39 · E-144: il fumetto del motivo, ancorato a questo host (le celle meno [hostRootOffset]). Via col menu.
      FluidDisabledReasonBubble(reasons, visible = (if (parking == null) entry.visible else visibleOutside) && !bodyParked)
      // Un'apertura si prepara una volta (la sequenza la distingue dalla riapertura e dalle
      // ricomposizioni); in uscita non si tocca niente: il viaggio torna dove era partito. Un'apertura nuova riparte
      // dal primo livello (F5A.3), anche se il menu di prima si era chiuso dentro un sottomenu.
      val prepared = remember { intArrayOf(-1) }
      val visible = if (parking == null) entry.visible else visibleOutside
      val openedAt = if (parking == null) entry.openedAt else openedOutside
      val fresh = visible && prepared[0] != openedAt
      if (fresh) levels.reset()
      // Le celle del primo livello nell'ordine scritto: l'altezza non dipende dal capovolgimento, quindi il pannello si
      // risolve con queste e l'ordine si sceglie dopo, sapendo da che parte si apre.
      val writtenEntries = remember(list, elementSize) { fluidMenuEntries(list, elementSize, reversed = false) }
      // F8.129 (M-124): l'area sicura dell'host (barra di stato, barra di navigazione e ritagli) vale per ogni menu,
      // non solo per le anteprime personalizzate: al 200% di testo il pannello non entra mai nella barra di stato ne' in
      // quella di navigazione, e oltre l'area sicura scorre. Senza inset coincide al bit con `Rect(Offset.Zero, host)`.
      val safeInsets = WindowInsets.safeDrawing
      val direction = LocalLayoutDirection.current
      val safeArea = fluidMenuSafeArea(
        host = host,
        left = safeInsets.getLeft(density, direction).toFloat(),
        top = safeInsets.getTop(density).toFloat(),
        right = safeInsets.getRight(density, direction).toFloat(),
        bottom = safeInsets.getBottom(density).toFloat(),
      )
      // Largo quanto serve alla voce piu' lunga, fino a un tetto (3.0.1): vedi [fluidMenuPanelWidth].
      val panelWidth = remember(writtenEntries, metrics, labelWidth, subtitleWidth, safeArea.width) {
        fluidMenuLevelWidth(writtenEntries, metrics, labelWidth, subtitleWidth, densityValue, safeArea.width)
      }
      // F8.71 (M-80): l'altezza viene dopo la larghezza, perche' un testo che non ci sta va a capo e alza la sua riga.
      val written = remember(writtenEntries, structureMetrics, panelWidth, textWrap) {
        fluidMenuStructure(writtenEntries, structureMetrics, textWrap.lines(writtenEntries, panelWidth))
      }
      // F5A.4: il contestuale si apre accanto alla card SOLLEVATA (o all'anteprima personalizzata, alla sua
      // taglia misurata), non accanto alla riga a riposo: la card cresce attorno al centro, e un'anteprima
      // piu' grande dell'elemento lo coprirebbe.
      val customPreview = lift?.preview
      val previewMargins = fluidPreviewMargins(safeArea, metrics.marginPx)
      val liftTarget = if (anchor == null && origin != null) {
        val measured = lift?.previewSize
        if (customPreview != null && measured != null) {
          fluidPreviewFit(origin.center, Size(measured.width.toFloat(), measured.height.toFloat()), previewMargins)
        } else fluidLiftedFrame(origin)
      } else null
      val anchorRect = anchor?.restBounds ?: liftTarget ?: origin ?: Rect(host.width / 2f, host.height / 2f, host.width / 2f, host.height / 2f)
      // F8.129 (M-133): se in orizzontale lo spazio libero sopra o sotto tiene almeno due righe, il contestuale si
      // restringe li' e scorre invece di sovrapporsi alla riga sollevata.
      val minScrollHeightPx = if (anchor == null) structureMetrics.rowHeightPx * 2f + metrics.paddingPx * 2f else 0f
      val rootPanel = solveFluidMenuPanel(
        anchor = anchorRect,
        host = host,
        width = panelWidth,
        // F8.71b (M-98) / F8.129 (M-124): mai piu' alto dell'area sicura fra i margini; oltre, il pannello scorre.
        height = fluidMenuViewportHeight(written.height, safeArea.height, metrics.marginPx),
        gapPx = metrics.gapPx,
        marginPx = metrics.marginPx,
        placement = if (anchor != null) FluidMenuPlacement.OverAnchor else FluidMenuPlacement.BesideAnchor,
        safeArea = safeArea,
        minScrollHeightPx = minScrollHeightPx,
      )
      // L'ancora distingue il menu dal tasto dal contestuale. Se si apre verso l'alto, la priorità mette
      // le prime voci vicino al tasto che ha aperto il menu.
      val upward = fluidMenuOpensUpward(anchorRect, rootPanel)
      val reversed = fluidMenuReverses(order, upward, fromButton = anchor != null)
      val root = if (!reversed) {
        written
      } else {
        remember(list, elementSize, structureMetrics, panelWidth, textWrap) {
          val entries = fluidMenuEntries(list, elementSize, reversed = true)
          fluidMenuStructure(entries, structureMetrics, textWrap.lines(entries, panelWidth))
        }
      }
      // Il sottomenu aperto, se c'e' (e se la voce madre ha ancora dei figli: il contenuto vivo puo' averli tolti).
      fun submenuLevel(parentIndex: Int): Pair<FluidMenuStructure, Rect>? {
        val parent = list.getOrNull(parentIndex)?.takeIf { it.children.isNotEmpty() } ?: return null
        val entries = fluidMenuSubmenuEntries(parent, reversed)
        val width = fluidMenuLevelWidth(entries, metrics, labelWidth, subtitleWidth, densityValue, safeArea.width)
        val cells = fluidMenuStructure(entries, structureMetrics, textWrap.lines(entries, width))
        val height = fluidMenuViewportHeight(cells.height, safeArea.height, metrics.marginPx)
        return cells to fluidMenuSubmenuPanel(rootPanel, width, height, host, metrics.marginPx, upward, safeArea = safeArea)
      }
      // Il pannello disegna il livello verso cui si va da subito; finche' il contenuto cambia, anche quello che se ne va.
      val target = submenuLevel(levels.openParent) ?: (root to rootPanel)
      val (shownStructure, panel) = target
      val leaving = if (levels.swapping) submenuLevel(levels.previousParent) ?: (root to rootPanel) else null
      val destination = target.second
      shownCells[0] = shownStructure.entries
      targetPanel[0] = destination
      // Dove il dito ha tenuto premuto, fermato all'apertura: la goccia del contestuale nasce li' sotto
      // e il menu ci torna. Seguire il dito mentre scorre sulle voci sposterebbe la partenza in volo.
      val touch = remember { floatArrayOf(Float.NaN) }
      if (visible) {
        prepared[0] = openedAt
        if (fresh) touch[0] = entry.menuHandOff?.takeIf { it.pointerDown }?.lastRoot?.x ?: Float.NaN
        journey.prepare(
          anchor = anchor,
          hostOrigin = Offset.Zero,
          // Il pannello verso cui si va: dentro un sottomenu e' il suo, e il congedo riporta a casa quella sagoma.
          panel = destination,
          radius = metrics.radiusPx,
          inflation = fluidDropInflation(destination.width, host.width, metrics.edgeMinPx),
          // Il contestuale nasce da una goccia appesa alla riga, sotto il dito (3.0, il vetro liquido):
          // il corpo esce dalla riga e la goccia resta un istante a svuotarsi, col collo fra le due.
          seed = if (anchor == null) {
            fluidMenuDropSeed(
              row = anchorRect,
              panel = destination,
              touchX = touch[0].takeIf { !it.isNaN() },
              diameterPx = with(density) { FluidMenuDropSeedDiameter.toPx() },
              overlapPx = with(density) { FluidMenuDropSeedOverlap.toPx() },
            )
          } else {
            null
          },
          freshStart = fresh && journey.progress.value <= 0.001f,
          liquidMenu = liquidMenu,
          // Il menu dal tasto e dal gruppo nasce come quelli di Apple (B1 a e la graffetta B1 b): sessione contestuale.
          appleBirth = liquidMenu && anchor != null,
          // F7.30: col menu tenuto pronto la fase dell'ancora la da' la misura del parcheggio (`FluidMenuBodyHost`).
          anchorPhase = parking == null,
        )
        journey.backPullMinPx = FluidMenuBackPullMinFarDp * densityValue
        // Mentre il vetro passa da un livello all'altro (F5A.3) lo guida il cambio di livello, da dove stava al
        // pannello nuovo, con la molla d'andata del menu; finito, torna al viaggio, che a quel punto sta proprio li'.
        val from = levels.fromPanel
        if (levels.morphing && from != null) {
          physics.driveExternally(
            from = FluidForm.Slab(from, FluidCornerRadii.all(metrics.radiusPx)),
            to = FluidForm.Slab(destination, FluidCornerRadii.all(metrics.radiusPx)),
            progress = { levels.morph.value },
          )
          levels.driving = true
        } else {
          installMenuTravel(journey, physics, birth)
          levels.driving = false
        }
        if (anchor?.groupBounds != null) {
          // Al ritorno le icone sono intere (S4f, NO 3): tornano quando il vetro e' la capsula, non ritagliate dalla bolla che
          // si allarga. All'andata il ritaglio della goccia le porta via con la capsula che si stringe.
          anchor.groupClip = { if (journey.closing) null else anchor.groupBounds?.let { physics.travelClipIn(it, progress()) } }
          journey.groupCover = { anchor.groupBounds?.let { fluidMenuGroupFaceCover(physics.ensurePlan().bounds, it) } ?: 1f }
        }
        if (birth != null) {
          birth.radius = metrics.radiusPx
          // M6: il menu di un tasto che lo apre al tocco («Altro» della barra) nasce al passo del tasto, il contestuale al suo.
          birth.prepare(
            fresh = fresh && journey.progress.value <= 0.001f,
            pace = if (lift?.fromButton == true) FluidMenuBirthPace.Group else FluidMenuBirthPace.Context,
          )
        }
        val g = selection.geometry
        // R39 · E-144: le voci spente col motivo si scelgono (il loro rilascio mostra il motivo), come nel pannello.
        val enabled = fluidMenuPickable(shownStructure.entries, explains = true)
        // M-145a: la scelta parla in pixel della radice, come il pannello di vetro e il dito.
        val panelInRoot = fluidMenuPanelInRoot(panel, hostRootOffset)
        if (g == null || g.panel != panelInRoot || g.enabled != enabled || g.cells.size != shownStructure.size) {
          // Subito, prima del layout del pannello: il dito passato si muove gia' adesso.
          // F8.71b: un pannello che scorre tiene lo scorrimento di adesso (lo corregge il pannello alla misura).
          selection.geometry = shownStructure.pickableGeometry(panelInRoot, g?.scrollPx ?: 0f, explains = true)
        }
      } else if (levels.driving) {
        // Congedo a meta' di un cambio di livello: il ritorno lo fa il viaggio, dalla sagoma del livello di arrivo.
        installMenuTravel(journey, physics, birth)
        levels.driving = false
      }

      // F7.30: la card sollevata e' vetro: parcheggiata non si compone, e rinasce con l'apertura.
      if (bodyParked) {
        // niente
      } else if (anchor == null && customPreview != null && previewBounds != null) {
        FluidCustomLiftedPreview(
          source = previewBounds, recording = preview, custom = customPreview, shape = lift.previewShape,
          viewport = safeArea, margins = previewMargins,
          progress = if (birth != null) ({ birth.card.value }) else progress,
          anchorScale = lift.anchorScale, presence = fade, paneTint = paneTint, backdrop = backdrop,
          onMeasured = { if (lift.previewSize != it) lift.previewSize = it },
          opacity = previewAlpha,
        )
      } else if (anchor == null) {
        FluidLiftedPreview(
          preview = preview,
          bounds = previewBounds,
          paneTint = paneTint,
          backdrop = backdrop,
          physics = previewPhysics,
          // Nella nascita del contestuale la card ha la sua molla (la stessa di prima): non rallenta col menu.
          progress = if (birth != null) ({ birth.card.value }) else progress,
          presence = fade,
          swells = true,
          target = liftTarget,
          closing = { !entry.visible },
          anchorScale = lift?.anchorScale ?: { 1f },
          shape = lift?.previewShape,
          opacity = previewAlpha,
        )
        // R39 · N-E3: quello che sporge dall'elemento (la puntina della codina) oltre la cornice della card.
        FluidLiftedPreviewOverflow(preview = preview, bounds = previewBounds, physics = previewPhysics, opacity = previewAlpha)
      }

      // Expand: la sagoma E' il tasto alla partenza e al ritorno, a piena forza (il tasto vero e'
      // nascosto). Contestuale: la goccia esce dalla riga mentre si accende e, al ritorno, si spegne
      // mentre la riga la riassorbe — mai un seme fermo che sfuma da solo (era il rettangolo pallido
      // che restava a mezz'aria dopo la chiusura).
      // F8.128 (M-123 di Pampa Mail): **il vetro del contestuale che si chiude vive quanto le sue voci**, e se ne va con il
      // loro inchiostro (fermo ~67 ms, via entro ~167 ms dalla scelta) mentre la sagoma crolla verso la riga. Una riga non è
      // vetro: la goccia che rientrava nella card fino alla fine del ritorno (233 ms) era, dopo l'inchiostro, un riquadro
      // sfocato e vuoto sopra le righe già nitide, poi un disco scuro sopra il testo della riga accanto (l'emulatore di Mail,
      // V10); sul Samsung S25 Mail toglie la riga ~150 ms dopo «Archivia», e lo stesso pezzo di vetro restava fermo sopra la
      // riga che sale. Il menu dal tasto resta com'era: lì la goccia rientra nel vetro del tasto (B1 a).
      // Senza la nascita liquida (il vetro di prima, le animazioni ridotte) vale solo per la riga uscita.
      val closingGlass: () -> Float = when {
        anchor != null -> ({ 1f })
        birth != null -> ({ if (!entry.visible) journey.contentVisibility.value else 1f })
        else -> ({ if (entry.retiring && !entry.visible) fluidMenuContentAlpha(progress(), closing = true) else 1f })
      }
      val windowAmount: () -> Float = when {
        anchor != null -> ({ 1f })
        birth != null -> ({ fade() * birth.presence(journey) * closingGlass() })
        else -> ({ fade() * fluidMenuDropPresence(progress()) * closingGlass() })
      }
      // F2.3b: il menu possiede le sue voci e scurisce in continuo (un grande, `Modal`); le voci lo seguono. F7.30: nasce con
      // ogni apertura, come la superficie che lo lega.
      val menuInk = key(parking?.generation) { remember { GlassInk.menu() } }
      FluidMenuReturnSurface(journey.controlledReturn) {
        // F7.30: parcheggiata la finestra non e' vetro (niente nodo, niente sonda, niente materiale pubblicato): rinasce
        // fresca all'apertura, col lato e l'inchiostro del tasto di adesso.
        if (bodyParked) return@FluidMenuReturnSurface Modifier.fillMaxSize()
        Modifier
          .fillMaxSize()
          .menuDrawMarker("surface")
          .menuBirthMarker(journey, physics)
          .drawWithContent {
            // Il vetro di questo fotogramma decide le icone del gruppo al ritorno (S4g-quater, d): prima di lui, una volta sola.
            journey.noteGroupGlass()
            if (windowAmount() > 0.004f) drawContent()
          }
          .fluidPhysicsSurfaceInked(
            menuSource = anchor?.groupBounds ?: anchor?.pressedBounds ?: journey.seed,
            limitMissingJourney = true,
            ink = menuInk,
            state = physics,
            backdrop = backdrop ?: noBackdrop,
            tint = windowTint,
            role = GlassRole.Modal,
            optics = GlassDefaults.panelOptics(compact = true),
            tier = if (backdrop == null) FluidPhysicsTier.Lite else null,
            intensity = windowAmount,
            tintFrom = anchor?.tintFrom,
            tintBlend = { fluidMenuMaterialBlend(progress()) },
            opticsFrom = anchor?.opticsFrom,
            opticsBlend = { fluidMenuMaterialBlend(progress()) },
            exports = if (backdrop != null) paneGlass else null,
            // G1 (C-R2): il pannello nasce col lato, la misura e l'inchiostro del tasto.
            adoptFrom = anchor?.ink?.state,
          )
          .then(if (liquidMenu && pointOfLight && android.os.Build.VERSION.SDK_INT >= 33) {
            Modifier.glassMenuPointOfLight(journey, physics)
          } else Modifier)
      }

      // F7.30: la faccia del tasto ha il suo testo («Ordina»): parcheggiata non si compone, e rinasce con l'apertura.
      if (!bodyParked && anchor != null && anchor.groupBounds == null) {
        val rest = anchor.restBounds
        Box(
          modifier = Modifier
            .absoluteOffset { IntOffset(rest.left.roundToInt(), rest.top.roundToInt()) }
            .size(
              width = with(density) { rest.width.toDp() },
              height = with(density) { rest.height.toDp() },
            )
            .graphicsLayer {
              alpha = journey.faceAlpha(physics) * fluidMenuAnchorInkAlpha(anchor)
              val map = fluidMenuContentMap(target = rest, current = physics.contentBoundsNow())
              translationX = map.translation.x
              translationY = map.translation.y
              scaleX = map.scale
              scaleY = map.scale
            },
          contentAlignment = Alignment.Center,
        ) {
          FluidMenuAnchorFace(anchor)
        }
      }
      // Le icone del gruppo al ritorno, sopra il vetro che torna capsula (S4b, NO 4): le registra la barra, qui si disegnano.
      if (anchor != null && anchor.groupBounds != null) {
        Box(Modifier.fillMaxSize().drawWithContent { fluidMenuDrawGroupFaces(anchor) })
      }

      GlassInkContent(menuInk, LocalContentColor.current) {
      val panelInLayout = panel.translate(
        panel.left.roundToInt() - panel.left,
        panel.top.roundToInt() - panel.top,
      )
      // F7.30: un contenitore senza stato, ricordato: una lente nuova a ogni composizione ricomponeva tutto il pannello.
      val lens = if (liquidMenu) remember(journey, physics, panelInLayout) { FluidMenuLens(journey, physics, panelInLayout) } else null
      // L'opacita' del contenuto prima del cambio di livello: il viaggio (o la lente) e l'inchiostro.
      val baseAlpha: () -> Float = {
        // Nella nascita del contestuale le voci entrano nella goccia quando in B1 (b): a 67 ms la goccia e' solo lente. Nella
        // nascita del menu dal tasto subito (B1 a), in quella dal gruppo come nel contestuale.
        val alpha = if (lens != null) journey.lensInkAlpha() * windowAmount() * (birth?.inkPresence(journey) ?: 1f) else
          fluidMenuContentAlpha(progress(), journey.closing)
        alpha * (menuInk.state?.inkAlpha() ?: 1f)
      }
      val blurAvailable = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
      // Dove si disegnano le voci in questo istante: la stessa mappa per il layer e per il dito che sceglie.
      val contentMapNow: () -> FluidMenuContentMap = {
        if (levels.swapping || levels.morphing) {
          // Il livello sta fermo dove si posa e cambia solo di poco la scala: e' il vetro che cambia forma attorno.
          FluidMenuContentMap(Offset.Zero, if (levels.swapping) fluidMenuLevelEnterScale(levels.swap.value) else 1f)
        } else {
          lens?.contentMap() ?: fluidMenuLiquidContentMap(
            target = panel,
            current = physics.contentBoundsNow(),
            alpha = fluidMenuContentAlpha(progress(), closing = journey.closing) * (menuInk.state?.inkAlpha() ?: 1f),
          )
        }
      }
      // Il pannello e' posato all'intero piu' vicino: il ritaglio parla le stesse coordinate. Mentre il vetro passa da un livello
      // all'altro il ritaglio segue la sua sagoma anche a viaggio d'apertura finito. Nella nascita resta finche' il vetro non
      // contiene il pannello, anche senza la goccia (S4k).
      val travelClipNow: () -> RoundRect? = {
        val placed = Rect(panel.left.roundToInt().toFloat(), panel.top.roundToInt().toFloat(), panel.right, panel.bottom)
        physics.travelClipIn(
          placed,
          if (levels.morphing) levels.morph.value.coerceAtMost(FluidMenuLevelClipCeiling) else journey.clipProgress(physics, placed),
        )
      }
      // Solo nei test (S4c, NO 2): il menu fotogramma per fotogramma, letto come lo disegna il pannello. Null altrove.
      val probe = FluidMenuLayerProbe.onFrame
      // Parcheggiato il menu non ha fotogrammi da dire, e un giro di fotogrammi senza fine terrebbe l'app occupata (F7.30).
      if (probe != null && !bodyParked) {
        LaunchedEffect(probe, entry) {
          while (true) {
            withFrameNanos { now ->
              probe(
                FluidMenuProbeFrame(
                  nanos = now,
                  layer = System.identityHashCode(journey),
                  visible = entry.visible,
                  closing = journey.closing,
                  controlledReturn = journey.controlledReturn,
                  progress = journey.progress.value,
                  birthMillis = birth?.millis(),
                  frozen = birth?.frozen?.frame,
                  drawn = physics.ensurePlan().bounds,
                  liquidQuiet = physics.liquid.quiet,
                  window = windowAmount(),
                  contentScale = contentMapNow().scale,
                  inkAlpha = baseAlpha(),
                  backdrop = backdrop,
                  fade = fade(),
                  journeyBirth = journey.birthClock.value,
                  born = journey.born,
                  birthRunning = journey.birthClock.isRunning,
                  progressRunning = journey.progress.isRunning,
                  items = contentMapNow().let { m ->
                    val half = Offset(panel.width / 2f, panel.height / 2f) * m.scale
                    val center = panel.center + m.translation
                    Rect(center - half, center + half)
                  },
                  itemsClipped = physics.ensurePlan().dropRest != null || travelClipNow() != null,
                ),
              )
            }
          }
        }
      }
      // Il dito mira alle voci che vede (sessione contestuale, fase tasto): durante la nascita le voci stanno col corpo,
      // staccato dalla barra o rimpicciolito nella goccia; la scelta cerca la voce a riposo sotto il punto riportato indietro.
      // Durante un cambio di livello il dito resta sui riquadri del livello che arriva, com'era.
      SideEffect {
        selection.pointerMap = { root ->
          // M-145a: il punto del dito e' in pixel della radice, quindi anche il centro del pannello a riposo.
          if (levels.swapping || levels.morphing) root
          else fluidMenuPointerAtRest(root, fluidMenuPanelInRoot(panelInLayout, hostRootOffset), contentMapNow())
        }
      }
      // F5A.3: il livello che se ne va, posato dov'era e disegnato sotto quello che arriva finche' svanisce.
      val outgoing = leaving?.let { (cells, rect) ->
        FluidMenuOutgoingLevel(
          structure = cells,
          offset = IntOffset(rect.left.roundToInt() - panel.left.roundToInt(), rect.top.roundToInt() - panel.top.roundToInt()),
          size = androidx.compose.ui.unit.IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
          tileLabels = elementSize == FluidMenuElementSize.Medium,
          alpha = { baseAlpha() * fluidMenuLevelExitAlpha(levels.swap.value, blurAvailable) },
          scale = { fluidMenuLevelExitScale(levels.swap.value) },
          blurDp = { fluidMenuLevelExitBlur(levels.swap.value) * FluidMenuLevelPeakBlurDp },
        )
      }
      FluidGlassMenuPanel(
        actions = remember(shownStructure) { shownStructure.entries.map { it.action } },
        selection = selection,
        layout = null,
        panelMaterial = if (backdrop != null) paneGlass else null,
        pageBackdrop = backdrop,
        // F2.3b: la dissolvenza dell'inchiostro attorno al passaggio di lato (le voci stanno in un nodo fratello).
        // F5A.3: e, durante un cambio di livello, quella del livello che arriva.
        contentAlpha = {
          val level = if (levels.swapping) fluidMenuLevelEnterAlpha(levels.swap.value, blurAvailable) else 1f
          val alpha = baseAlpha() * level
          GlassFrameDiagnostics.event("menu.ink", journey) {
            // S4k: se il pannello ritaglia le voci sul vetro, e dove la lente mette il loro nodo (scala e spostamento).
            val map = contentMapNow()
            val clipped = physics.ensurePlan().dropRest != null || travelClipNow() != null
            "alpha=$alpha closing=${journey.closing} phase=${anchor?.groupProgress()} group=${anchor?.groupBounds != null} " +
              "clipped=$clipped scale=${map.scale} shift=${map.translation.x},${map.translation.y}"
          }
          alpha
        },
        contentMap = contentMapNow,
        onPick = pick,
        modifier = Modifier
          // In coordinate della finestra come il vetro: `offset` in RTL specchiava le voci dall'altra parte (S4b, NO 5), e il
          // contenitore deve posare in alto a sinistra anche in RTL (S4c).
          .absoluteOffset { IntOffset(panel.left.roundToInt(), panel.top.roundToInt()) }
          .menuDrawMarker("items")
          .size(
            width = with(density) { panel.width.toDp() },
            height = with(density) { panel.height.toDp() },
          ),
        // Parcheggiato il pannello non ha titolo: un menu chiuso non si annuncia, nemmeno nell'albero non unito (F7.30).
        paneTitle = if (bodyParked) null else paneTitle ?: LocalFluidLabels.current.actions,
        lens = lens,
        travelClip = travelClipNow,
        structure = shownStructure,
        tileLabels = elementSize == FluidMenuElementSize.Medium,
        levelBlurDp = { if (levels.swapping) fluidMenuLevelEnterBlur(levels.swap.value) * FluidMenuLevelPeakBlurDp else 0f },
        outgoing = outgoing,
        // In chiusura il pannello non prende il dito: un tocco sul tasto lo riapre (S4i).
        interactive = visible,
        // R39 · E-144: le voci spente col motivo prendono il tocco, e `pick` mostra il motivo.
        explainsDisabled = true,
        parked = bodyParked,
        // F8.71b: un menu capovolto che scorre parte dalla fine, dove sta la sua prima voce.
        scrollFromEnd = reversed,
      )
      }
    }
    }
  }
}

/**
 * Il corpo del menu (tutto tranne il velo) com'era, o nel suo parcheggio ([FluidMenuParking]) quando il menu e' tenuto
 * pronto ([FluidMenuReadiness]). La strada non cambia per la vita di un layer.
 */
@Composable
private inline fun FluidMenuBodyHost(
  parking: FluidMenuParkingState?,
  noinline afterMeasure: () -> Unit,
  crossinline content: @Composable () -> Unit,
) {
  if (parking == null) content() else FluidMenuParking(parking.body, afterMeasure) { content() }
}

/**
 * La nascita e il ritorno sul dispositivo, a ogni fotogramma disegnato (S4g, NO 2): l'orologio della nascita, il progresso, la
 * sagoma disegnata e quella che la goccia insegue. Con `setprop log.tag.FluidGlassFrame VERBOSE`, come gli altri marcatori.
 */
internal fun Modifier.menuBirthMarker(journey: FluidMenuJourney, physics: FluidPhysicsState): Modifier =
  if (GlassFrameDiagnostics.enabled) {
    drawWithContent {
      GlassFrameDiagnostics.event("menu.birth", journey) {
        val plan = physics.ensurePlan()
        val b = plan.bounds
        val r = plan.dropRest?.frame
        "clock=${journey.birthClock.value} born=${journey.born} closing=${journey.closing} progress=${journey.progress.value} " +
          "drawn=${b.left},${b.top},${b.right},${b.bottom} rest=${r?.left},${r?.top},${r?.right},${r?.bottom}"
      }
      drawContent()
    }
  } else this

/** Marcatori per distinguere il velo, la finestra fisica e le voci nel rilievo sul dispositivo. */
internal fun Modifier.menuDrawMarker(name: String): Modifier = if (GlassFrameDiagnostics.enabled) {
  glassFrameMarker("menu.$name")
} else this

/**
 * Le icone del gruppo al ritorno, sopra il vetro che torna capsula (S4b, NO 4): le registra la barra ([FluidMenuAnchor.groupFaces]),
 * qui si disegnano con l'opacita' della loro fase ([fluidMenuGroupFacesAlpha]), la stessa che spegne le voci.
 *
 * S4g-quater (d), coi marcatori sul Tab S9: durante il ritorno lo strato delle icone della barra non si ricalcola mai (l'ultima
 * volta all'apertura, a fase 0 e opacita' 1), e fino a S4g-ter qui si disegnavano cosi' com'erano appena la fase scendeva sotto
 * [FluidMotion.MenuGroupFaceProgressSpan]: icone piene mentre le voci vivevano fino a [FluidMenuGroupFaceVisiblePhase] (chiaro
 * f0129, scuro f0119). Ora l'opacita' la mette l'host, nel suo disegno, e la barra durante il ritorno le lascia piene.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.fluidMenuDrawGroupFaces(anchor: FluidMenuAnchor) {
  if (!anchor.groupFacesAbove()) return
  val faces = anchor.groupFaces ?: return
  val at = anchor.groupBounds ?: return
  val phase = anchor.groupProgress()
  if (faces.isReleased || phase >= FluidMotion.MenuGroupFaceProgressSpan) return
  val alpha = fluidMenuGroupFacesAlpha(phase, blurAvailable = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
  GlassFrameDiagnostics.event("menu.faces", anchor) { "phase=$phase alpha=$alpha" }
  if (alpha <= 0.004f) return
  translate(at.left, at.top) {
    if (alpha >= 0.996f) {
      drawLayer(faces)
    } else {
      // Uno strato grande quanto la capsula (piu' un margine per le icone che ne escono), solo nei fotogrammi in cui entrano.
      val pad = at.height * 0.25f
      val bounds = androidx.compose.ui.geometry.Rect(-pad, -pad, faces.size.width + pad, faces.size.height + pad)
      drawContext.canvas.saveLayer(bounds, androidx.compose.ui.graphics.Paint().apply { this.alpha = alpha })
      drawLayer(faces)
      drawContext.canvas.restore()
    }
  }
}

/**
 * La sagoma del menu al servizio del suo viaggio: quello dei menu ([FluidMenuJourney.install]) o, per il contestuale col
 * vetro liquido, la nascita di B1 (b) ([FluidContextBirth.travel]) fra la goccia appesa alla card e il pannello, col suo
 * contorno deformato ([FluidContextBirth.warp]: goccia, fagiolo, uovo con la coda verso la card). Gratis se gli estremi
 * non cambiano, come `install`.
 */
private fun installMenuTravel(journey: FluidMenuJourney, physics: FluidPhysicsState, birth: FluidContextBirth?) {
  val seed = journey.seed
  if (birth == null || seed == null) {
    journey.install(physics)
    return
  }
  // M6: la goccia della graffetta piu' tesa, perche' tenga il passo nuovo del contestuale.
  physics.dropAnchorReachDp = FluidContextBirthProfile.DropReachDp
  physics.driveExternally(
    from = FluidForm.Slab(seed, FluidCornerRadii.all(seed.minDimension / 2f)),
    to = FluidForm.Slab(journey.to, FluidCornerRadii.all(journey.toRadius)),
    progress = { journey.progress.value },
    startFrame = null,
    travelSlab = { journey.backPulled(birth.travel(journey)) },
    travelWarp = { birth.warp(journey) },
  )
}

// --- I livelli di un menu (4.0, F5A.3) ------------------------------------------------------------

/**
 * Il sottomenu aperto e il passaggio fra due livelli dello stesso menu.
 *
 * Due orologi, perche' sono due cose: [swap] e' il tempo del contenuto in frazioni di T (le voci di prima che se ne
 * vanno sfocandosi, quelle nuove che arrivano e si mettono a fuoco: il cambio di contenuto di F3.4, lineare fino a
 * [FluidMenuLevelEnd]), [morph] e' la forma del vetro che passa dal pannello di prima a quello nuovo, con la molla
 * d'andata del menu. Il pannello disegna [openParent] da subito e, finche' il contenuto cambia, anche [previousParent],
 * il livello che se ne va.
 *
 * Stato semplice, non di snapshot: chi lo cambia (la scelta, le coroutine) incrementa [version], che la composizione
 * legge. [reset] lo azzera DENTRO la composizione di un'apertura nuova, prima che qualcuno lo legga.
 */
@Stable
internal class FluidMenuLevels {
  var version by mutableIntStateOf(0)
    private set

  /** La voce madre del sottomenu aperto (indice nella lista dichiarata), o −1 al primo livello. */
  var openParent: Int = -1
    private set

  /** Il livello che se ne va durante un cambio (−1: il primo livello). */
  var previousParent: Int = -1
    private set

  /** Il pannello da cui il vetro e' partito per il cambio in corso. */
  var fromPanel: Rect? = null
    private set

  var swap: Animatable<Float, AnimationVector1D> = Animatable(FluidMenuLevelEnd, LevelThreshold)
    private set
  var morph: Animatable<Float, AnimationVector1D> = Animatable(1f, LevelThreshold)
    private set

  /** Il contenuto sta cambiando livello: niente scelte, e i due livelli hanno l'opacita' e la sfocatura del cambio. */
  var swapping: Boolean = false
    private set

  /** Il vetro sta cambiando forma fra due livelli: lo guida [morph], non il viaggio. */
  var morphing: Boolean = false
    private set

  /** La superficie e' guidata dal cambio di livello (la composizione lo scrive, il congedo lo legge). */
  var driving: Boolean = false

  private var swapJob: Job? = null
  private var morphJob: Job? = null

  /** Legge [version]: la composizione che la chiama si ricompone a ogni cambio di livello e a ogni sua tappa. */
  fun subscribe(): Int = version

  /** Un'apertura nuova: il primo livello, fermo. */
  fun reset() {
    swapJob?.cancel()
    morphJob?.cancel()
    openParent = -1
    previousParent = -1
    fromPanel = null
    swap = Animatable(FluidMenuLevelEnd, LevelThreshold)
    morph = Animatable(1f, LevelThreshold)
    swapping = false
    morphing = false
  }

  /**
   * Va al livello [parent] (−1: il primo). [current] e' il pannello del livello di adesso: il vetro parte da li', o da
   * dove stava se un altro cambio lo stava ancora muovendo.
   */
  fun change(parent: Int, current: Rect?, scope: CoroutineScope, reducedMotion: Boolean) {
    if (parent == openParent) return
    val from = fromPanel
    val start = if (morphing && from != null && current != null) {
      androidx.compose.ui.geometry.lerp(from, current, morph.value.coerceIn(0f, 1f))
    } else {
      current
    }
    swapJob?.cancel()
    morphJob?.cancel()
    previousParent = openParent
    openParent = parent
    fromPanel = start
    if (reducedMotion || start == null) {
      swap = Animatable(FluidMenuLevelEnd, LevelThreshold)
      morph = Animatable(1f, LevelThreshold)
      swapping = false
      morphing = false
      version++
      return
    }
    val s = Animatable(0f, LevelThreshold)
    val m = Animatable(0f, LevelThreshold)
    swap = s
    morph = m
    swapping = true
    morphing = true
    version++
    swapJob = scope.launch {
      s.animateTo(FluidMenuLevelEnd, tween((GlassContentDefaults.DurationMs * FluidMenuLevelEnd).roundToInt(), easing = LinearEasing))
      swapping = false
      version++
    }
    morphJob = scope.launch {
      m.animateTo(1f, FluidMotion.dropOpen())
      morphing = false
      version++
    }
  }

  private companion object {
    const val LevelThreshold = 0.001f
  }
}

/** Sotto questo valore della molla il ritaglio segue la sagoma del vetro (vedi `travelClipIn`, che a 1 lo spegne). */
internal const val FluidMenuLevelClipCeiling = 0.999f

/**
 * Quanto e' largo il pannello di un livello: [fluidMenuPanelWidth] sulle sue righe (le tessere della fila si dividono
 * la larghezza che c'e' e non la allargano), con l'etichetta o il sottotitolo, il piu' largo dei due; la colonna della
 * spunta vale anche per il gallone di un sottomenu.
 */
internal fun fluidMenuLevelWidth(
  entries: List<FluidMenuEntry>,
  metrics: FluidMenuPanelMetrics,
  labelWidth: (String) -> Float,
  subtitleWidth: (String) -> Float,
  density: Float,
  hostWidthPx: Float,
): Float {
  val rows = entries.filter { it.kind != FluidMenuCellKind.Tile }
  return fluidMenuPanelWidth(
    metrics = metrics,
    labelWidthsPx = rows.map { e -> maxOf(labelWidth(e.action.label), e.action.subtitle?.let(subtitleWidth) ?: 0f) },
    hasIcon = rows.any { it.action.icon != null },
    hasCheck = rows.any { (it.action.selected && it.kind == FluidMenuCellKind.Row) || it.opensSubmenu || it.kind == FluidMenuCellKind.Header },
    density = density,
    hostWidthPx = hostWidthPx,
    // F8.40 (M-06): la colonna del segno a inizio riga, come la disegna `FluidMenuCells`.
    hasLeading = fluidMenuHasLeadingColumn(entries),
  )
}

/** La larghezza di un sottotitolo di menu nel suo tipo (`bodyMedium`), per [fluidMenuLevelWidth]. */
@Composable
internal fun rememberFluidMenuSubtitleMeasure(): (String) -> Float {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val style = MaterialTheme.typography.bodyMedium
  return remember(measurer, style) {
    { text -> measurer.measure(text, style = style, maxLines = 1).size.width.toFloat() }
  }
}

/** Le misure verticali delle celle dalla densita' e dal tipo del tema: la riga, quella col sottotitolo, la tessera. */
@Composable
internal fun rememberFluidMenuStructureMetrics(
  metrics: FluidMenuPanelMetrics,
  elementSize: FluidMenuElementSize,
): FluidMenuStructureMetrics {
  val density = LocalDensity.current
  val body = MaterialTheme.typography.bodyLarge
  val subtitle = MaterialTheme.typography.bodyMedium
  val tile = MaterialTheme.typography.bodySmall
  return remember(density, body, subtitle, tile, metrics, elementSize) {
    with(density) {
      fun line(style: androidx.compose.ui.text.TextStyle) =
        if (style.lineHeight.isSpecified) style.lineHeight.toDp() else (style.fontSize.toDp() * 1.4f)
      FluidMenuStructureMetrics(
        rowHeightPx = metrics.rowHeightPx,
        subtitleRowHeightPx = fluidMenuSubtitleRowHeight(line(body), line(subtitle)).toPx(),
        tileHeightPx = if (elementSize == FluidMenuElementSize.Medium) {
          fluidMenuMediumTileHeight(line(tile)).toPx()
        } else {
          metrics.rowHeightPx
        },
        paddingPx = metrics.paddingPx,
        sectionGapPx = metrics.sectionGapPx,
        // F8.71 (M-80): una riga di testo in piu' quando la voce va a capo.
        labelLinePx = line(body).toPx(),
        subtitleLinePx = line(subtitle).toPx(),
        // F8.71b (M-98): il respiro di una riga che va a capo, attorno al testo misurato.
        labelPaddingPx = 24.dp.toPx(),
        subtitlePaddingPx = FluidMenuSubtitleRowPadding.toPx(),
      )
    }
  }
}

/**
 * F8.71 (M-80): chi misura quante righe prende il testo delle voci, con lo stesso tipo che le disegna (`bodyLarge`,
 * in grassetto per l'intestazione di un sottomenu; `bodyMedium` per il sottotitolo) e i limiti della scala del testo di
 * adesso ([fluidMenuWrapLimits]). Al testo di serie misura solo i sottotitoli.
 */
@Composable
internal fun rememberFluidMenuTextWrap(): FluidMenuTextWrap {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val density = LocalDensity.current
  val body = MaterialTheme.typography.bodyLarge
  val subtitle = MaterialTheme.typography.bodyMedium
  return remember(measurer, density, body, subtitle) {
    val header = body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    with(density) {
      FluidMenuTextWrap(
        limits = fluidMenuWrapLimits(fontScale),
        sidePx = FluidMenuRowSidePadding.roundToPx(),
        columnPx = FluidMenuRowGlyph.roundToPx() + FluidMenuRowGap.roundToPx(),
      ) { text, isHeader, isSubtitle, widthPx, maxLines ->
        val result = measurer.measure(
          text,
          style = if (isSubtitle) subtitle else if (isHeader) header else body,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
          maxLines = maxLines,
          constraints = androidx.compose.ui.unit.Constraints(maxWidth = widthPx),
        )
        // F8.71b: le righe e l'altezza vera, quella che la riga disegnera'.
        FluidMenuMeasuredText(result.lineCount, result.size.height.toFloat())
      }
    }
  }
}

/** Portale leggero della barra. La posa del gruppo si legge prima di consegnarne il vetro all'host. */
@Composable
internal fun rememberFluidToolbarMenu(): FluidToolbarMenu {
  val host = LocalFluidGlassModalHostState.current
  val entry = rememberFluidGlassModalEntry(host)
  val menu = remember(host, entry) { FluidToolbarMenu(host, entry) }
  DisposableEffect(host, menu) {
    host?.register(menu.entry)
    onDispose {
      menu.entry.visible = false
      menu.anchor.consume(false)
      menu.anchor.handOff.sink = null
      host?.unregister(menu.entry)
    }
  }
  return menu
}

internal class FluidToolbarMenu(private val host: FluidGlassModalHostState?, val entry: FluidGlassModalEntry) {
  val anchor = FluidMenuAnchor()
  init {
    entry.presentation = FluidGlassModalPresentation.Expand
    entry.menuAnchor = anchor
    entry.menuHandOff = anchor.handOff
    entry.origin = { anchor.restBounds }
    entry.onDismissRequest = { entry.visible = false }
  }

  fun open(actions: List<FluidContextAction>, group: Rect?, groupLease: (Boolean) -> Unit): Boolean {
    val owner = host ?: return false
    if (actions.isEmpty() || anchor.hidden || anchor.restBounds.isEmpty) return false
    anchor.pressedBounds = anchor.restBounds
    anchor.groupBounds = group?.takeUnless { it.isEmpty || it.width <= anchor.restBounds.width + 1f }
    anchor.groupLease = groupLease
    entry.actions = actions
    entry.openedAt = owner.nextSequence()
    entry.selection.cancel()
    entry.visible = true
    anchor.consume(true)
    anchor.handOff.attach(entry.selection)
    return true
  }
}

// --- L'avviso nell'host ------------------------------------------------------------------------

/** Quello che un [FluidAlert] nell'host deve mostrare, anche dopo che il chiamante l'ha tolto. */
@Immutable
internal data class FluidAlertSpec(
  val title: String,
  val message: String?,
  val actions: List<FluidAlertAction>,
  val content: (@Composable ColumnScope.() -> Unit)?,
  val modifier: Modifier,
  val confirmationCancel: FluidAlertAction? = null,
  val icon: ImageVector? = null,
  val dismissOnClickOutside: Boolean = true,
)

/**
 * [FluidAlert] dentro l'host (3.0+, rivisto in F8.136): vetro vero, la pagina rifratta dietro invece del
 * vetro dipinto di una finestra di piattaforma, angoli concentrici (`38 dp`) e tasti a capsula tattili 3D.
 *
 * - **Arrivo**: la sagoma sale da `0,92` a `1,0` con molla morbida ([FluidMotion.dialogEnter], `omega = 16, zeta = 0,6`,
 *   durata ~`600 ms`, lieve posa), pannello e scrim entrano in `200 ms` CSS `ease-out` ([FluidMotion.dialogFadeIn] /
 *   [FluidMotion.dialogScrimEnter]); il contenuto segue la sagoma in scala uniforme.
 * - **Uscita**: il pannello si ritira `1,0 → 0,97` e sfuma in `150 ms` `cubic-bezier(0.23, 1, 0.32, 1)`
 *   ([FluidMotion.dialogExit]), mentre lo scrim sfuma separato in `150 ms` CSS `ease-out` ([FluidMotion.dialogScrimExit])
 *   così sfondo e sfocatura rientrano gradualmente senza scatti.
 * - **Moto ridotto**: `scale = 1,0` fermo e sola dissolvenza secca ([FluidMotion.reducedFade]).
 * - **Pulsanti**: capsule 3D alte `48 dp`, affiancate per 2 scelte corte e impilate automaticamente per 3+
 *   scelte, etichette lunghe o testo al 200%, con risposta alla pressione immediata e aptica (`Tick` al
 *   passaggio del dito, `Tap` alla scelta).
 * - Scrim e back chiamano `onDismissRequest`, come il Dialog; il titolo e' il titolo del pannello per
 *   TalkBack; il fuoco resta dentro.
 * - **Vita**: il chiamante lo toglie dalla composizione e l'avviso esce lo stesso, fino in fondo
 *   (`retire` / `finishExit`).
 */
@Composable
internal fun FluidAlertLayer(
  entry: FluidGlassModalEntry,
  spec: FluidAlertSpec,
  backdrop: GlassBackdropState?,
  host: FluidGlassModalHostState,
  sourceJourney: FluidSourceJourney?,
  /**
   * M1b (R5 W2 Opus 2) · L'avviso era aperto prima della ricreazione dell'attività: parte al suo posto, senza rifare
   * l'entrata (`rememberFluidModalRestored` in `FluidGlassModalHost.kt`).
   */
  restored: Boolean = false,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val geometry = remember { Animatable(if (restored || reducedMotion) 1f else 0f, 0.001f) }
  val fade = remember { Animatable(if (restored) 1f else 0f, 0.001f) }
  // F8.136d: lo scrim ha il suo orologio separato (`200 ms` CSS `ease-out` in entrata, `150 ms` CSS `ease-out` in
  // uscita come `glass-dialog.tsx:189`), distinto dalla curva rapida `cubic-bezier(0.23, 1, 0.32, 1)` del pannello.
  val scrimFade = remember { Animatable(if (restored) 1f else 0f, 0.001f) }
  val exitFinished by remember {
    derivedStateOf {
      fade.value <= 0.001f && !fade.isRunning &&
        scrimFade.value <= 0.001f && !scrimFade.isRunning &&
        !geometry.isRunning
    }
  }

  LaunchedEffect(entry.visible, reducedMotion) {
    if (entry.visible) {
      if (reducedMotion) {
        geometry.snapTo(1f)
        if (fade.value < 1f) launch { fade.animateTo(1f, FluidMotion.reducedFade()) }
        if (scrimFade.value < 1f) scrimFade.animateTo(1f, FluidMotion.reducedFade())
        return@LaunchedEffect
      }
      // M1b: già al suo posto (ritrovato dopo la ricreazione), niente da animare.
      if (fade.value == 1f && scrimFade.value == 1f && geometry.value == 1f) return@LaunchedEffect
      // Se si riapre da chiuso (es. overload `item` o `FluidConfirmationDialog(visible)`), riparte da `0,92`.
      // Se interrompe una chiusura in corso, prosegue dalla scala corrente senza salti discontinui.
      if (fade.value <= 0.001f && scrimFade.value <= 0.001f) {
        geometry.snapTo(0f)
      }
      launch { fade.animateTo(1f, FluidMotion.dialogFadeIn()) }
      launch { scrimFade.animateTo(1f, FluidMotion.dialogScrimEnter()) }
      geometry.animateTo(1f, FluidMotion.dialogEnter())
    } else {
      entry.selection.cancel()
      // Voce mai aperta (es. `FluidConfirmationDialog(visible = false)`): niente da animare.
      if (fade.value <= 0.001f && scrimFade.value <= 0.001f) return@LaunchedEffect
      if (reducedMotion) {
        geometry.snapTo(1f)
        launch { fade.animateTo(0f, FluidMotion.reducedFade()) }
        scrimFade.animateTo(0f, FluidMotion.reducedFade())
        return@LaunchedEffect
      }
      launch { fade.animateTo(0f, FluidMotion.dialogExit()) }
      launch { scrimFade.animateTo(0f, FluidMotion.dialogScrimExit()) }
      // Stessa curva e stessa durata del pannello (`150 ms`, `cubic-bezier(0.23, 1, 0.32, 1)`):
      // rientra in modo continuo da qualsiasi scala corrente fino a `0,97` (`DialogExitProgress = 0,625`).
      geometry.animateTo(FluidMotion.DialogExitProgress, FluidMotion.dialogExit())
    }
  }

  if (!entry.visible && (sourceJourney?.returned ?: exitFinished)) {
    SideEffect {
      entry.lifted = false
      entry.inlineConfirmation = false
      host.finishExit(entry)
    }
    return
  }
  val inline = spec.confirmationCancel != null && sourceJourney != null
  SideEffect {
    entry.lifted = true
    entry.inlineConfirmation = inline
  }
  val shownSpec = remember(spec, inline) {
    val cancel = spec.confirmationCancel
    if (cancel != null && !inline) spec.copy(actions = spec.actions + cancel) else spec
  }

  FluidAlertLayerContent(
    host = host,
    entry = entry,
    spec = shownSpec,
    backdrop = backdrop,
    geometry = { geometry.value },
    fade = { fade.value },
    scrimFade = { scrimFade.value },
    sourceJourney = sourceJourney,
    inline = inline,
  )
}

/** Il rettangolo dell'avviso, scritto dalla misura e letto dal disegno e dalla geometria dei pulsanti. */
private class FluidAlertPane {
  var rect by mutableStateOf(Rect.Zero)

  /** R40-B2 · L6 · Inviluppo statico di cattura per l'avviso centrato senza sorgente. */
  var captureBounds by mutableStateOf<Rect?>(null)

  /** Il fuoco è già nella card: l'ha preso il contenuto, o la persona. */
  var holdsFocus: Boolean = false

  /** M-145a · Il layout dell'host dell'avviso, per portare [rect] in pixel della radice (dove parla il dito). */
  var host: LayoutCoordinates? = null

  /** M-145a · Ricalcola la geometria dei pulsanti quando l'host si posa (anche dopo i pulsanti). */
  var onHostPlaced: () -> Unit = {}

  /** L'origine dell'host nella finestra: `Offset.Zero` alla radice, ~110 px in basso dentro un foglio. */
  val hostRootOffset: Offset
    get() = host?.takeIf { it.isAttached }?.localToRoot(Offset.Zero) ?: Offset.Zero
}

@Composable
private fun FluidAlertLayerContent(
  host: FluidGlassModalHostState,
  entry: FluidGlassModalEntry,
  spec: FluidAlertSpec,
  backdrop: GlassBackdropState?,
  geometry: () -> Float,
  fade: () -> Float,
  scrimFade: () -> Float,
  sourceJourney: FluidSourceJourney?,
  inline: Boolean,
) {
  val density = LocalDensity.current
  val haptics = LocalFluidHaptics.current
  val touchSlop = LocalViewConfiguration.current.touchSlop
  val selection = entry.selection
  val physics = remember { FluidPhysicsState(FluidForm.circle(Offset(1f, 1f), 1f)) }
  physics.density = density.density
  val pane = remember { FluidAlertPane() }
  val alertGlass = rememberGlassBackdrop()
  val scrimGlass = rememberGlassBackdrop()
  val noBackdrop = rememberEmptyGlassBackdrop()
  val dark = GlassDefaults.isDarkSurface()
  val panelTint = GlassDefaults.panelTint()
  val windowTint = remember(panelTint, dark, inline) {
    if (inline) panelTint else
      panelTint.copy(overlay = panelTint.overlay.compositeOver(Color.Black.copy(alpha = if (dark) 0.20f else 0.12f)),
        // F6C.20: come il menu, l'avviso porta la voce distruttiva in rosso.
        darkCeiling = dev.antigravity.fluidengine.ui.glass.field.GlassLiquidMenuDarkCeiling)
  }
  val current by androidx.compose.runtime.rememberUpdatedState(spec)
  val progress = { sourceJourney?.clock?.value ?: geometry() }
  val materialAlpha: () -> Float = { sourceJourney?.bodyAlpha(progress(), physics) ?: fade() }

  val pick: (Int) -> Unit = remember(entry, haptics) {
    { index ->
      val action = current.actions.getOrNull(index)
      if (entry.visible && action != null && action.enabled) {
        haptics.play(FluidHapticEvent.Tap)
        action.onClick()
      }
    }
  }
  SideEffect {
    selection.touchSlop = touchSlop
    selection.onTick = { haptics.play(FluidHapticEvent.Tick) }
    selection.onPick = pick
  }

  FluidBackHandler(enabled = entry.visible) { entry.onDismissRequest() }
  // E-168 · La card può accogliere il fuoco prima del gruppo (Card) o lasciarlo al primo
  // controllo (FirstControl). Una richiesta per apertura, dopo il montaggio nell'host.
  val focusRequester = remember { FocusRequester() }
  // R39 · P-74 · La stessa trappola dei fogli: Tab e frecce girano nell'avviso, Esc è Indietro, e alla chiusura il fuoco
  // torna a chi l'aveva.
  val inputModes = LocalInputModeManager.current
  // Un campo che l'app ha attivato da sé resta attivo: la card chiede il fuoco solo se dentro non l'ha nessuno.
  val takeFocus: () -> Unit = remember(entry, focusRequester, pane) {
    { if (entry.visible && !pane.holdsFocus) runCatching { focusRequester.requestFocus() } }
  }
  val focus = remember(host, entry) { FluidModalFocusTrap(host, entry).also { it.refocus = takeFocus } }
  LaunchedEffect(entry.visible) {
    if (entry.visible) {
      if (entry.blocksPage) focus.returnTo = host.saveFocus(except = focus.keeper)
      withFrameNanos { }
      // Sotto un altro avviso aspetta il proprio turno, invece di rinunciare.
      snapshotFlow { host.topEntry() === entry }.first { it }
      takeFocus()
    } else {
      focus.giveBack(keyboard = inputModes.inputMode == InputMode.Keyboard)
    }
  }

  // F8.136 / F8.136d: sagoma con angoli concentrici (38 dp); intervallo fisso `0,92 → 1,0` con
  // oltrepasso continuo (`0,08`) così sia l'entrata (`0 → 1`) sia l'uscita (`current → 0,625 = 0,97`)
  // non producono mai salti discontinui nemmeno se interrotte a metà apertura.
  val radiusPx = with(density) { FluidAlertDefaults.OuterCornerRadius.toPx() }
  val marginPx = with(density) { FluidAlertDefaults.ScreenHorizontalMargin.toPx() }
  val maxWidthPx = with(density) { fluidAlertMaxWidth(hasContent = spec.content != null).toPx() }
  val contentMap: () -> FluidMenuContentMap = {
    if (sourceJourney != null) fluidModalContentMap(physics, pane.rect, progress(), sourceJourney.focus.value)
    else fluidMenuContentMap(target = pane.rect, current = physics.contentBoundsNow(), minScale = 0.9f, maxScale = 1.1f)
  }
  // F2.3b: l'avviso possiede il suo testo e i suoi pulsanti e scurisce in continuo (un grande, `Modal`).
  val alertInk = rememberGlassInk()
  val lens = rememberFluidModalLens(sourceJourney != null)

  Box(
    modifier = Modifier
      .fillMaxSize()
      .semantics { isTraversalGroup = true }
      .then(rememberFluidModalFocusModifier(focus)),
  ) {
    FluidModalFocusStart(focus)
    if (!inline) {
      FluidPresentationScrim(entry, backdrop, scrimGlass, scrimFade, plain = sourceJourney != null)
    }
    val alertCaptureBounds: (() -> Rect?)? = remember(pane, sourceJourney) {
      if (sourceJourney == null && FluidPopoverLimitsCapture) {
        { pane.captureBounds ?: Rect.Zero }
      } else null
    }
    CompositionLocalProvider(LocalGlassModalCaptureBounds provides alertCaptureBounds) {
      FluidMenuReturnSurface(sourceJourney?.controlledReturn == true) {
        Modifier
          .fillMaxSize()
          // F8.136c: l'arrivo e la chiusura del dialogo sfumano il pannello di vetro finito in alpha
          // (come `FluidGlassModalScrim`), tenendo il materiale a intensità piena (`1f`). Ridurre
          // `intensity` durante la chiusura faceva scendere sfocatura e padding a ogni fotogramma
          // (forzando ricatture a scala ridotta fino a 0,0625×) ed esponeva opaca la texture
          // downscalata senza blur sopra la pagina già nitida (in Balanced/Classic e in Liquid).
          .graphicsLayer {
            alpha = fluidAlertSurfaceAlpha(materialAlpha())
          }
          .drawWithContent { if (fluidAlertSurfaceVisible(materialAlpha())) drawContent() }
          .fluidPhysicsSurfaceInked(
            ink = alertInk,
            state = physics,
            backdrop = backdrop ?: noBackdrop,
            tint = windowTint,
            role = GlassRole.Modal,
            optics = GlassDefaults.panelOptics(),
            tier = if (backdrop == null) FluidPhysicsTier.Lite else null,
            intensity = FluidAlertFullIntensity,
            exports = if (backdrop != null) alertGlass else null,
          )
      }
    }
    sourceJourney?.SourceFace(physics, progress)

    Layout(
      // Sopra la tastiera: un avviso con un campo (il prompt) non deve finirle sotto. Solo in basso,
      // quindi l'origine resta quella dell'host e la sagoma e la card parlano le stesse coordinate.
      modifier = Modifier.fillMaxSize()
        .onGloballyPositioned {
          sourceJourney?.rootOrigin = it.positionInRoot()
          // M-145a: l'origine dell'host per la geometria dei pulsanti (in pixel della radice, come il dito).
          pane.host = it
          pane.onHostPlaced()
        }
        .imePadding(),
      content = {
        GlassInkContent(alertInk, LocalContentColor.current) {
          FluidAlertCard(
            spec = spec,
            selection = selection,
            focusRequester = focusRequester,
            pane = pane,
            material = if (backdrop != null) alertGlass else null,
            // F2.3b: la dissolvenza dell'inchiostro attorno al passaggio di lato.
            fade = {
              val alpha = sourceJourney?.contentAlpha(progress()) ?: fade()
              alpha * (alertInk.state?.inkAlpha() ?: 1f)
            },
            contentMap = contentMap,
            contentEffect = sourceJourney?.let { journey ->
              { map -> fluidModalLensEffect(lens, physics, pane.rect, map, journey.focus.value) }
            },
            onPick = pick,
            travelClip = sourceJourney?.let { journey ->
              Modifier.graphicsLayer {
                val round = fluidModalTravelClip(physics, pane.rect, progress(), journey.focus.value)
                if (round != null) shape = FluidPopoverTravelClipShape(round)
                clip = round != null
              }
            } ?: Modifier,
            inline = inline,
          )
        }
      },
    ) { measurables, constraints ->
      val w = min(maxWidthPx, constraints.maxWidth - marginPx * 2f).roundToInt().coerceAtLeast(1)
      val maxH = (constraints.maxHeight * FluidAlertDefaults.MaxHeightFraction).roundToInt().coerceAtLeast(1)
      val placeable = measurables.first().measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = maxH))
      val anchor = sourceJourney?.bounds?.takeIf { inline }
      val rect = fluidConfirmationFrame(
        anchor, Size(placeable.width.toFloat(), placeable.height.toFloat()),
        Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
        marginPx, FluidMenuAnchorGap.toPx(),
      )
      pane.rect = if (sourceJourney != null) {
        rect.translate(rect.left.roundToInt() - rect.left, rect.top.roundToInt() - rect.top)
      } else rect
      entry.outsideTapArea.bounds = rect
      if (sourceJourney != null) {
        pane.captureBounds = null
        sourceJourney.drive(physics, rect, radiusPx, constraints.maxWidth.toFloat(), this, layoutDirection, progress)
      } else {
        val seedScale = FluidMotion.DialogEnterScale
        val overshoot = 1f - FluidMotion.DialogEnterScale
        val padX = rect.width * overshoot * 0.5f
        val padY = rect.height * overshoot * 0.5f
        pane.captureBounds = if (rect.isEmpty) null else Rect(
          rect.left - padX, rect.top - padY, rect.right + padX, rect.bottom + padY,
        )
        val seed = fluidMenuSeedFrame(rect, rect.center, seedScale)
        physics.driveExternally(
          from = FluidForm.Slab(seed, FluidCornerRadii.all(radiusPx * seedScale)),
          to = FluidForm.Slab(rect, FluidCornerRadii.all(radiusPx)),
          progress = geometry,
          overshootInflationX = overshoot,
          overshootInflationY = overshoot,
        )
      }
      layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
      }
    }
    FluidModalFocusEnd(focus)
  }
}

/**
 * La card dell'avviso moderno nell'host (F8.136): condivide al bit layout, angoli concentrici (`38 dp`),
 * disposizione adattiva dei tasti e capsule a tinta unita con bordicino vetroso sottile con
 * [FluidAlertDialog] tramite [FluidAlertPanelContent], mantenendo la selezione a trascinamento
 * (`FluidMenuSelection`) e l'aptica.
 */
@Composable
private fun FluidAlertCard(
  spec: FluidAlertSpec,
  selection: FluidMenuSelection,
  focusRequester: FocusRequester,
  pane: FluidAlertPane,
  material: GlassBackdropState?,
  fade: () -> Float,
  contentMap: () -> FluidMenuContentMap,
  contentEffect: (GraphicsLayerScope.(FluidMenuContentMap) -> RenderEffect?)?,
  onPick: (Int) -> Unit,
  travelClip: Modifier,
  inline: Boolean,
) {
  val count = spec.actions.size
  val card = remember { FluidMenuCoordinates() }
  val buttons = remember(count) { arrayOfNulls<LayoutCoordinates>(count) }
  val area = remember { FluidMenuCoordinates() }
  val enabled = remember(spec.actions) { spec.actions.map { it.enabled } }

  // Le celle in pixel della radice alla posa finale: i pulsanti misurati DENTRO la card (quindi senza
  // la scala del viaggio, che e' fra la card e la pagina) e portati sul rettangolo dell'avviso.
  fun refresh() {
    val c = card.value ?: return
    if (!c.isAttached || count == 0) return
    // M-145a: la posa finale dell'avviso in pixel della radice (l'host puo' non stare alla radice, dentro un foglio).
    val paneInRoot = fluidMenuPanelInRoot(pane.rect, pane.hostRootOffset)
    val origin = paneInRoot.topLeft
    val cells = ArrayList<Rect>(count)
    for (b in buttons) {
      if (b == null || !b.isAttached) return
      cells += c.localBoundingBoxOf(b, clipBounds = false).translate(origin)
    }
    val g = FluidMenuGeometry(cells, enabled, paneInRoot)
    if (selection.geometry != g) selection.geometry = g
  }
  pane.onHostPlaced = { refresh() }

  Box(
    modifier = travelClip
      .then(if (inline) Modifier.fluidParallelModalPanel() else Modifier)
      .then(if (material != null) Modifier.glassContainer(material) else Modifier),
  ) {
    FluidAlertPanelContent(
      title = spec.title,
      message = spec.message,
      icon = spec.icon,
      actions = spec.actions,
      forceStackActions = spec.confirmationCancel != null,
      showHeader = spec.confirmationCancel == null || spec.title.isNotBlank() || spec.icon != null || !spec.message.isNullOrBlank() || spec.content != null,
      modifier = Modifier
        .fluidContainerShape(FluidAlertDefaults.PanelShape)
        .graphicsLayer {
          alpha = fade().coerceIn(0f, 1f)
          val map = contentMap()
          translationX = map.translation.x
          translationY = map.translation.y
          scaleX = map.scale
          scaleY = map.scale
          renderEffect = contentEffect?.invoke(this, map)
        }
        // Il fondo lo disegna la superficie di vetro sotto (senza fondale, il suo ripiego opaco): qui solo il contenuto.
        .onFocusChanged { pane.holdsFocus = it.hasFocus }
        .focusRequester(focusRequester)
        .then(spec.modifier)
        .onGloballyPositioned {
          card.value = it
          refresh()
        }
        .semantics { if (spec.title.isNotBlank()) paneTitle = spec.title }
        .focusGroup(),
      actionsAreaModifier = Modifier
        .onGloballyPositioned { area.value = it }
        .fluidMenuPointerArea(selection, area),
      hoveredIndex = { selection.hovered },
      onActionPlaced = { index, coords ->
        buttons[index] = coords
        refresh()
      },
      onActionClick = onPick,
      content = spec.content,
    )
  }
}

/** Il titolo per TalkBack di un menu che non ne ha dato uno. */

/** L'arrivo dello scrim e del materiale dei menu dell'host; interna per la traccia del contestuale (F5A.4). */
internal const val FluidMenuLayerFadeInMillis = 110

/**
 * F8.39 · Quanto ci mette a dissolversi la card di una riga uscita dalla lista mentre il menu si chiudeva: quanto la
 * riga che esce dalla lista ([FluidMotion.GroupedItemFadeOutMillis]) piu' poco, cosi' la card non resta dopo che le
 * righe sotto sono salite. A occhio, da guardare sul telefono.
 */
internal const val FluidContextOrphanFadeMillis = 180

/** Il velo che entra ([FluidMenuLayerFadeInMillis], EaseOut) letto a [birthMillis] dalla nascita del menu (S4f, NO 1). */
internal fun fluidMenuBirthFade(birthMillis: Float): Float =
  androidx.compose.animation.core.EaseOut.transform((birthMillis / FluidMenuLayerFadeInMillis).coerceIn(0f, 1f))

/** F8.136c: il materiale dell'avviso resta a piena forza mentre il layer sfuma in alpha. */
internal val FluidAlertFullIntensity: () -> Float = { 1f }

/** F8.136c: opacità composita del pannello di vetro dell'avviso (0..1) durante apertura e chiusura. */
internal fun fluidAlertSurfaceAlpha(materialAlpha: Float): Float =
  if (materialAlpha.isFinite()) materialAlpha.coerceIn(0f, 1f) else 0f

/** F8.136c: cancello del fotogramma di confine del pannello di vetro dell'avviso (evita lampi a materiale spento). */
internal fun fluidAlertSurfaceVisible(materialAlpha: Float): Boolean =
  materialAlpha.isFinite() && materialAlpha > FluidAlertSurfaceVisibilityThreshold

private const val FluidAlertSurfaceVisibilityThreshold = 0.004f

/**
 * Solo per i test: chi guarda il menu fotogramma per fotogramma (S4c, NO 2: il salto dopo «Condividi» si riproduce al PC
 * nell'ordine dell'app). Null fuori dai test, e allora non si compone niente.
 */
@androidx.annotation.VisibleForTesting
internal object FluidMenuLayerProbe {
  @Volatile var onFrame: ((FluidMenuProbeFrame) -> Unit)? = null
}

/** Un fotogramma del menu per [FluidMenuLayerProbe]: lo stato del viaggio e la sagoma che il pannello disegna. */
internal data class FluidMenuProbeFrame(
  val nanos: Long,
  val layer: Int,
  val visible: Boolean,
  val closing: Boolean,
  val controlledReturn: Boolean,
  val progress: Float,
  val birthMillis: Float?,
  val frozen: Rect?,
  val drawn: Rect,
  val liquidQuiet: Boolean,
  val window: Float,
  val contentScale: Float,
  val inkAlpha: Float,
  val backdrop: GlassBackdropState?,
  /** Il velo e l'orologio della nascita dal tasto e dal gruppo (S4f, NO 1). */
  val fade: Float = 0f,
  val journeyBirth: Float = 0f,
  val born: Boolean = false,
  val birthRunning: Boolean = false,
  val progressRunning: Boolean = false,
  /**
   * Dove la mappa della lente mette il nodo delle voci (il pannello), in coordinate dell'host, e se il pannello le ritaglia sul
   * vetro (la goccia o il ritaglio del viaggio, `drawInMenuSilhouette` e il `clipInk` della lente). S4k: non ritagliate, devono
   * stare nel vetro.
   */
  val items: Rect = Rect.Zero,
  val itemsClipped: Boolean = false,
)

/**
 * M-145a (Pampa Mail, R36) · Il pannello [panel], risolto in coordinate dell'host del menu, in pixel della radice: lo
 * sposta di [hostRootOffset], l'origine dell'host nella finestra (`Offset.Zero` per un host alla radice, ~110 px in
 * basso dentro un foglio). E' lo spazio in cui `FluidGlassMenuPanel` scrive la geometria della scelta e in cui
 * `fluidMenuPointerArea` porta il dito. Pura.
 */
internal fun fluidMenuPanelInRoot(panel: Rect, hostRootOffset: Offset): Rect =
  if (hostRootOffset == Offset.Zero) panel else panel.translate(hostRootOffset)
