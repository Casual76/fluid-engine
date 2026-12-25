package dev.antigravity.fluidglass

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidPredictiveBackHandler
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsInk
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.Story
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.guide.BackButton
import dev.antigravity.fluidglass.guide.DoneAnnouncement
import dev.antigravity.fluidglass.guide.GuideState
import dev.antigravity.fluidglass.guide.GuideSurface
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.guide.NextButton
import dev.antigravity.fluidglass.guide.RealGlass
import dev.antigravity.fluidglass.guide.Slot
import dev.antigravity.fluidglass.guide.barsInk
import dev.antigravity.fluidglass.guide.measureWords
import dev.antigravity.fluidglass.guide.StepWords
import dev.antigravity.fluidglass.guide.phraseOf
import dev.antigravity.fluidglass.guide.spoken
import dev.antigravity.fluidglass.invite.Invite
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.sceneOf
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

/**
 * Il percorso intero: la sabbia sotto, un vetro solo sopra, il passo di adesso e, durante un passaggio, quello che arriva. In fondo i tasti.
 *
 * Tutto sta dentro il colore di testo del tema ([LocalContentColor]). L'engine lo usa per quello che si scrive su un vetro che sta dalla parte del
 * tema; senza, resta il nero di serie di Compose, e in tema scuro le frecce e «All'ombra» uscivano nere sul vetro scuro.
 *
 * @param world la sabbia per questa densita'. @param onFirstSand la prima sabbia e' pronta: da qui in poi si puo' disegnare.
 * @param watch per le prove: il percorso appena nato. @param sheet il foglio Aspetto, sopra tutto.
 */
@Composable
internal fun JourneyApp(
  prefs: JourneyPrefs, world: World, take: RegiaStart? = null, scenes: (Step) -> StepScene = ::sceneOf, onFirstSand: () -> Unit = {}, watch: (Journey) -> Unit = {},
  sheet: @Composable (open: Boolean, close: () -> Unit) -> Unit = { _, _ -> },
) = CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { BoxWithConstraints(Modifier.fillMaxSize()) {
  val stage = stageOf(IntSize(constraints.maxWidth, constraints.maxHeight))
  if (stage.size.width <= 0 || stage.size.height <= 0) return@BoxWithConstraints
  val journey = rememberJourney(prefs, take, stage, scenes)
  LaunchedEffect(journey) { watch(journey); journey.run() }
  Prepare(journey, world, onFirstSand)
  SystemBars(journey)
  take?.log?.let { Register(journey, world, it) }

  val backdrop = rememberGlassBackdrop()
  Spacer(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind {
    val p = journey.passage
    with(world) { if (p == null) draw(journey.step, journey.step, null, journey.input) else draw(p.from, p.to, p.front, journey.input) }
  })
  GuideSurface(journey.guide, backdrop)
  // Prima delle scene: vince l'ultimo che si iscrive, quindi un passo con qualcosa di aperto (`FluidBackHandler` nel suo Content) viene prima.
  BackGesture(journey)
  CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    // Chi ascolta e chi legge vede solo il passo di adesso; il dito passa di qui prima che dalle scene.
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }.watchTouches(journey)) {
      journey.slots.forEach { slot -> key(slot.step) { SlotContent(journey, slot, take) } }
    }
    if (take?.bare != true) Buttons(journey, backdrop)
    val now = journey.current
    val gesture = now.scene.takeIf { journey.passage == null && !now.isDone && !LocalFluidMotionPolicy.current.reducedMotion && take?.script == null }?.invite(now)
    if (gesture != null) Invite(gesture, journey.touches, journey.isTouched)
    // Un host solo, e solo per il foglio Aspetto.
    val sheets = rememberFluidGlassModalHostState()
    CompositionLocalProvider(LocalFluidGlassModalHostState provides sheets) { sheet(journey.isAppearanceOpen) { journey.isAppearanceOpen = false } }
    FluidGlassModalHost(sheets, backdrop)
  }
} }

/** La finestra di adesso. Cambia girando il tablet, dividendo lo schermo, cambiando il testo di sistema o le barre. */
@Composable
private fun stageOf(size: IntSize): Stage {
  val density = LocalDensity.current; val direction = LocalLayoutDirection.current
  val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
  val insets = IntRect(bars.getLeft(density, direction), bars.getTop(density), bars.getRight(density, direction), bars.getBottom(density))
  val resources = LocalResources.current
  return remember(size, density, insets, resources) { Stage(size, density, insets).let { it.copy(words = measureWords(resources, it)) } }
}

/** Il percorso, che ricomincia da dove si era: girando lo schermo e dopo la morte del processo dallo stato salvato, riaprendo l'app dalle preferenze. */
@Composable
private fun rememberJourney(prefs: JourneyPrefs, take: RegiaStart?, stage: Stage, scenes: (Step) -> StepScene): Journey {
  val seed = rememberSaveable(saver = SeedSaver) { Seed((take?.step ?: prefs.resume).key, take?.place ?: prefs.place, take?.hour ?: prefs.hour) }
  val physics = rememberFluidPhysicsState(remember { FluidForm.Group(listOf(FluidForm.circle(Offset.Zero, 1f))) })
  val clear = rememberFluidPhysicsInk(); val plate = rememberFluidPhysicsInk()
  val still = LocalFluidMotionPolicy.current.reducedMotion
  val reads = RealGlass && LocalFluidSystemContrast.current <= 0f; val lens = reads && !currentFluidReduceTransparency()
  val journey = remember {
    // L'orologio e' uno, ma guida e percorso si svegliano a vicenda: il canale nasce prima di tutti e due.
    val wake = Channel<Unit>(Channel.CONFLATED); val awake: () -> Unit = { wake.trySend(Unit) }
    val guide = GuideState(physics, clear, plate, stage, awake).also { it.reducedMotion = still; it.glassPieces = take?.levers?.glass ?: Int.MAX_VALUE }
    Journey(Step.of(seed.step) ?: Step.Drop, Story(seed.place, seed.hour), stage, guide, scenes, wake).also { seed.live = it }
  }
  // Scritti componendo, prima di chi li legge: il vetro e' giusto dal primo fotogramma.
  journey.guide.hasLens = lens; journey.guide.readsSand = reads
  val mode = LocalInputModeManager.current
  SideEffect { journey.guide.reducedMotion = still; journey.byKeyboard = { mode.inputMode == InputMode.Keyboard } }
  // Il primo disegno con la finestra nuova ha gia' tutto al suo posto: scritte e tasti componendo, vetro e passaggio subito dopo.
  journey.resize(stage)
  SideEffect { journey.settle() }
  LaunchedEffect(journey.step, journey.passage == null) {
    if (journey.passage == null && take == null) prefs.arrived(journey.step, journey.story.place, journey.story.hour)
  }
  return journey
}

/** Da dove si ricomincia. Quando Android salva lo stato si legge il percorso com'e' in quel momento, ora del luogo compresa. */
private class Seed(val step: String, val place: String, val hour: Float) { var live: Journey? = null }
private val SeedSaver = listSaver<Seed, Any>(
  save = { s -> s.live?.let { listOf(it.step.key, it.story.place, it.story.hour) } ?: listOf(s.step, s.place, s.hour) },
  restore = { Seed(it[0] as String, it[1] as String, it[2] as Float) },
)

/** La sabbia del passo di adesso, poi quella del prossimo; quando e' pronta, il prossimo passo si compone nascosto. */
@Composable
private fun Prepare(journey: Journey, world: World, onFirstSand: () -> Unit) {
  val next = journey.toPrepare; val stage = journey.stage
  LaunchedEffect(world, stage.size, stage.density, next) {
    if (next != null) { try { world.prepare(next, stage.size) } finally { onFirstSand() }; journey.prepared(next, stage) }
  }
  val still = journey.passage == null && journey.guide.isResting
  LaunchedEffect(next, still, journey.step) { if (next == null && still) journey.warmNext() }
}

/** Una riga al secondo su che cosa si e' ricalcolato, se si e' disegnato qualcosa. Solo con una Regia che la chiede: non chiede fotogrammi. */
@Composable
private fun Register(journey: Journey, world: World, log: (String) -> Unit) = LaunchedEffect(journey, world, log) {
  while (true) { delay(1000); world.report()?.let { log("passo=${journey.step.key} $it pezzi=${journey.guide.pieces.size}") } }
}

/** Un passo sullo schermo. Quello che non e' ancora arrivato e' composto e misurato, ma non posato: non si vede, non si tocca e non si legge. */
@Composable
private fun SlotContent(journey: Journey, slot: Slot, take: RegiaStart?) {
  val shown = journey.step == slot.step || journey.passage != null
  val said = (slot.line?.text ?: phraseOf(slot.step)?.let { stringResource(it) } ?: stringResource(R.string.name_engine)).spoken()
  val pane = if (slot.step == Step.Engine) said else stringResource(R.string.a11y_step, said, slot.step.number, Step.Count)
  val here = journey.step == slot.step
  Box(
    Modifier.fillMaxSize()
      .layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { if (shown) p.place(0, 0, zIndex = if (here) 1f else 0f) } }
      .then(if (here) Modifier.semantics { paneTitle = pane; isTraversalGroup = true; traversalIndex = 0f } else Modifier.clearAndSetSemantics {}.deaf()),
  ) {
    StepWords(slot, journey.input, phrases = take?.phrases != false, count = take?.bare != true)
    slot.scene.Content(slot)
    if (here) DoneAnnouncement(slot)
  }
}

@Composable
private fun Buttons(journey: Journey, backdrop: GlassBackdropState) {
  val step = journey.step; val owner = LocalOnBackPressedDispatcherOwner.current
  // Dopo il passo, nell'ordine in cui si legge: avanti, poi indietro.
  Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true; traversalIndex = 1f }) {
    // Nei passi 1 e 7 si va avanti col gesto: cosi' nessuno salta la scelta del luogo.
    NextButton(journey.stage, backdrop, step != Step.Drop && step != Step.Place && step != Step.Engine, journey.current.isDone, journey::next)
    // Come il gesto di Android: prima chi ha qualcosa di aperto, poi il passo prima.
    BackButton(journey.stage, backdrop, journey.canGoBack) { owner?.onBackPressedDispatcher?.onBackPressed() ?: journey.commitBack() }
  }
}

/** Indietro di Android, col passo prima che si intravede sotto il dito. Nel primo passo non c'e': si lascia l'app. */
@Composable
private fun BackGesture(journey: Journey) {
  FluidPredictiveBackHandler(enabled = journey.canGoBack && !journey.isAppearanceOpen) { events ->
    try {
      events.collect { journey.peek(it.progress, Offset(it.touchX, it.touchY)) }
      journey.commitBack()
    } catch (e: CancellationException) {
      journey.cancelBack(); throw e
    }
  }
}

/** Ogni dito che si posa si conta e si segue finche' resta giu' (l'invito aspetta), e nel primo istante di un passaggio non arriva a nessuno. */
private fun Modifier.watchTouches(journey: Journey): Modifier = pointerInput(journey) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    journey.touched()
    val deaf = (journey.passage?.takeIf { !it.reversed }?.time ?: 1f) < DeafFor
    if (deaf) down.consume()
    try {
      do { val e = awaitPointerEvent(PointerEventPass.Initial); if (deaf) e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
    } finally { journey.released() }
  }
}

/** Il passo che se ne va non riceve piu' niente, nemmeno la fine di un gesto cominciato li'. */
private fun Modifier.deaf(): Modifier = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }

/**
 * Le icone delle barre di sistema, chiare o scure secondo quello che hanno sotto ([barsInk]).
 *
 * L'inchiostro si legge **componendo**, come chiave dell'effetto. Letto solo dentro un effetto nessuno lo guarda, e le icone restano per sempre quelle
 * del primo passo. Anche la configurazione e' una chiave: a ogni rotazione o cambio di tema `enableEdgeToEdge` rimette le sue, e l'effetto deve ripartire.
 */
@Composable
private fun SystemBars(journey: Journey) {
  val view = LocalView.current; val activity = LocalActivity.current ?: return
  val ink by remember(journey) { derivedStateOf { journey.barsInk() } }
  LaunchedEffect(ink, activity, LocalConfiguration.current) {
    WindowCompat.getInsetsController(activity.window, view).apply { isAppearanceLightStatusBars = !ink.status; isAppearanceLightNavigationBars = !ink.navigation }
  }
}

/** Secondi: un tocco dato mentre lo schermo sta cambiando era per il passo di prima. */
private const val DeafFor = .22f
