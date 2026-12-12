package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import android.view.View
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MultiMeasureLayout
import androidx.compose.ui.layout.Remeasurement
import androidx.compose.ui.layout.RemeasurementModifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.unit.toSize
import androidx.core.view.OneShotPreDrawListener
import dev.antigravity.fluidengine.ui.glass.field.DistortionWaveRenderer
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUp
import dev.antigravity.fluidengine.ui.glass.field.distortionWaveSupported
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val WavePixelLimit = 9_000_000L
private const val FadeTile = 2048

internal fun IntSize.fitsDistortionWave() =
  width in 2..4096 && height in 2..4096 && width.toLong() * height <= WavePixelLimit

// La dissolvenza può superare il lato della lente, ma non il budget di pixel. Al più quattro
// porzioni lungo un asse, anche per un contenuto stretto e lunghissimo.
internal fun IntSize.fitsDistortionFade() =
  width <= 4 * FadeTile && height <= 4 * FadeTile && width.toLong() * height <= WavePixelLimit

private enum class WavePart { First, Second, Shield, Light, Overlay }

private enum class WaveStage(
  val top: WavePart,
  val both: Boolean = false,
  val tiled: Boolean = false,
) {
  First(WavePart.First),
  Second(WavePart.Second),
  Crossing(WavePart.First, true),
  FadeOut(WavePart.First, true),
  FadeIn(WavePart.Second, true),
  TiledOut(WavePart.First, both = true, tiled = true),
  TiledIn(WavePart.Second, both = true, tiled = true);

  val interactive get() = if (this == Crossing) null else top
}

/**
 * Rivela [revealedContent] dietro il fronte. Senza una seconda vista deforma [content] una volta sola.
 *
 * Dare alle due facce un fondo opaco e una misura comune. Solo la faccia in vista resta composta a riposo.
 * L'eventuale [overlay] resta interattivo, nitido e fuori da entrambi i filtri. Applicare
 * [fluidDistortionWaveSource] a un suo tasto, oppure specificare [source] e [focus] in pixel locali.
 * [cornerRadius] ritaglia l'intero riquadro e guida il filetto.
 *
 * [onSettled] riceve la destinazione dopo l'arrivo, mai per l'inizializzazione, seek, reset o dismissione.
 * Con movimento ridotto o senza AGSL si passa da una faccia all'altra in dissolvenza. Una vista sola resta
 * ferma in quel caso. Oltre 8.192 px per lato o 9 milioni di pixel lo scambio è netto a metà corsa.
 * Effetto locale facoltativo, da tenere fuori dalle transizioni delle pagine.
 */
@Composable
fun FluidDistortionWave(
  state: FluidDistortionWaveState,
  modifier: Modifier = Modifier,
  style: FluidDistortionWaveStyle = remember { FluidDistortionWaveStyle() },
  cornerRadius: Dp = 0.dp,
  source: Rect? = null,
  focus: Offset? = null,
  revealedContent: (@Composable BoxScope.() -> Unit)? = null,
  overlay: (@Composable BoxScope.() -> Unit)? = null,
  onSettled: (Boolean) -> Unit = {},
  content: @Composable BoxScope.() -> Unit,
) {
  require(cornerRadius.value.isFinite() && cornerRadius.value >= 0f)
  val policy = LocalFluidMotionPolicy.current
  val view = LocalView.current
  val density = LocalDensity.current
  val light = when (style.appearance) {
    FluidDistortionWaveAppearance.Auto -> MaterialTheme.colorScheme.surface.luminance() > 0.5f
    FluidDistortionWaveAppearance.Light -> true
    FluidDistortionWaveAppearance.Dark -> false
  }
  var measured by remember { mutableStateOf(IntSize.Zero) }
  val hardware = !policy.reducedMotion && Build.VERSION.SDK_INT >= 33 && view.isHardwareAccelerated
  val gpu by remember(hardware) {
    derivedStateOf { hardware && measured.fitsDistortionWave() && distortionWaveSupported() }
  }
  if (gpu) LaunchedEffect(view) { GlassWarmUp.request(GlassWarmFamily.DistortionWave, view) }
  DisposableEffect(state) { onDispose { state.detach() } }

  val run = state.run
  if (run != null) {
    val scale = policy.durationScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    // La misura sceglie la durata al via. Se cambia durante la corsa, sostituiamo il filtro
    // senza riavviare l'orologio: per questo gpu non è una chiave dell'effetto.
    LaunchedEffect(state, run, hardware, scale, style.durationMillis, style.returnSpeed) {
      state.animate(run, style, fade = !gpu, scale)
    }
  }
  // Un contenuto spostabile non più usato viene rilasciato dopo i SideEffect dello stesso giro.
  // Alla consegna deve essere rimasta solo la faccia di arrivo. La corsa è già ferma e un
  // nuovo comando, anche nell'ultimo fotogramma, può ancora annullare la notifica precedente.
  state.settled?.let { command ->
    val notify by rememberUpdatedState(onSettled)
    LaunchedEffect(state, command) {
      withFrameNanos { }
      state.deliver(command, notify)
    }
  }

  val single = revealedContent == null
  val active by remember(state) { derivedStateOf { state.progress > 0f && state.progress < 1f } }
  val second by remember(state, single) { derivedStateOf { !single && state.progress >= 0.5f } }
  val rect = source ?: state.source
  val point = focus ?: if (source == null) state.focus(rect) else null
  val opticsState = remember(active, state, hardware, style, density, rect, point, cornerRadius, light) {
    derivedStateOf {
      if (active && gpu) {
        val geometry = DistortionWaveGeometry(
          style, measured.toSize(), density.density, rect, point, with(density) { cornerRadius.toPx() }, light,
        )
        WaveRenderer(geometry)
      } else null
    }
  }
  val renderer by opticsState
  val frame by remember(state, opticsState) { derivedStateOf { renderer?.geometry?.frame(state.progress) } }
  val stage by remember(state, single, opticsState) {
    derivedStateOf {
      val f = frame
      when {
        single -> WaveStage.First
        !active || !measured.fitsDistortionFade() -> if (second) WaveStage.Second else WaveStage.First
        f == null && !measured.fitsDistortionWave() -> if (second) WaveStage.TiledIn else WaveStage.TiledOut
        f == null -> if (second) WaveStage.FadeIn else WaveStage.FadeOut
        f.cleared -> WaveStage.Second
        f.flying <= 0f -> WaveStage.First
        else -> WaveStage.Crossing
      }
    }
  }
  val shape = remember(cornerRadius) { ContinuousCornerShape(cornerRadius) }
  val viewport = remember { WaveViewport() }
  val firstInput = remember { WaveFaceInput(WavePart.First, viewport) }
  val secondInput = remember { WaveFaceInput(WavePart.Second, viewport) }
  WaveLayout(
    modifier = modifier.fluidPressClip(shape).clip(shape).drawWithContent {
      drawContent()
      firstInput.drawn()
      secondInput.drawn()
    }.onGloballyPositioned {
      state.host = it
      state.locate()
    },
    current = viewport,
  ) { constraints, confirmed ->
    // SubcomposeLayout prepara le facce in previsione e le riusa nel layout corrente.
    // La previsione osserva il ruolo effettivo, ma solo il layout corrente pubblica l'area
    // che governa la lente e l'input. Le due misure possono differire durante animateBounds.
    if (!isLookingAhead && confirmed != null) {
      measured = confirmed
      viewport.phase = stage
    }
    val phase = if (isLookingAhead) stage else viewport.phase
    val inFlight = active
    val anchor = if (second) WavePart.Second else WavePart.First
    // Compose riusa nel layout corrente la composizione della previsione. Leggere qui la
    // chiave permette di annullare il solo contatto uscente con una misura ordinaria.
    val firstKey = firstInput.key
    val secondKey = secondInput.key
    val children = buildList {
      // Tenere uno slot per faccia fino all’estremo. Una nuova misura cambia il ruolo del
      // contenitore, lasciando intatte la composizione del contenuto e quella dell’overlay.
      fun addPart(part: WavePart, draw: @Composable () -> Unit) {
        add(subcompose(part, draw).single())
      }
      if (anchor == WavePart.First || inFlight) addPart(WavePart.First) {
        WaveFace(firstInput, firstKey, phase, state, content)
      }
      if (revealedContent != null && (anchor == WavePart.Second || inFlight)) addPart(WavePart.Second) {
        WaveFace(secondInput, secondKey, phase, state, revealedContent)
      }
      if (inFlight && !single) addPart(WavePart.Shield) {
        Spacer(Modifier.layoutId(WavePart.Shield).pointerInput(Unit) {
          awaitPointerEventScope { while (true) awaitPointerEvent() }
        })
      }
      if (inFlight && hardware) addPart(WavePart.Light) {
        Spacer(Modifier.layoutId(WavePart.Light).drawWithContent {
          val f = frame ?: return@drawWithContent
          if (state.progress > 0f && state.progress < 1f) renderer?.painter?.draw(this, f)
        })
      }
      if (overlay != null) addPart(WavePart.Overlay) { Box(Modifier.layoutId(WavePart.Overlay), content = overlay) }
    }
    val main = children.first { it.layoutId == anchor }.measure(constraints)
    val area = IntSize(main.width, main.height)
    // Se l'ancora cambia da sola, la sua nuova misura risale al coordinatore. La posa
    // è riservata alla passata che ha confermato i ruoli su quell'area.
    if (area != confirmed) return@WaveLayout layout(area.width, area.height) {}
    val exact = Constraints.fixed(area.width, area.height)
    val forecast = isLookingAhead
    val optics = if (forecast) null else renderer
    val placed = children.mapNotNull { child ->
      val part = child.layoutId as WavePart
      val visible = when (part) {
        WavePart.First, WavePart.Second -> phase.both || phase.top == part
        WavePart.Shield -> phase.both
        WavePart.Light -> optics != null
        WavePart.Overlay -> true
      }
      // La posa corrente può richiedere per la prima volta lo scudo, la luce o l'altra
      // faccia. Tutti gli slot presenti devono avere una misura predittiva valida.
      if (!forecast && !visible) return@mapNotNull null
      val node = if (part == anchor) main else child.measure(exact)
      if (visible) part to node else null
    }
    layout(area.width, area.height) {
      for ((part, node) in placed) {
        when (part) {
          WavePart.Overlay -> node.place(0, 0, zIndex = 4f)
          WavePart.Light -> node.place(0, 0, zIndex = 3f)
          WavePart.Shield -> node.place(0, 0, zIndex = if (phase == WaveStage.Crossing) 3f else 1f)
          WavePart.First, WavePart.Second -> {
            val top = phase.top == part
            val z = if (top) 2f else 0f
            when {
              forecast -> node.place(0, 0, z)
              optics != null && Build.VERSION.SDK_INT >= 33 -> node.placeWithLayer(0, 0, z) {
                val side = if (!phase.both) 0f else if (top) 1f else -1f
                renderEffect = frame?.let { optics.lens?.effect(it, side) }
              }
              top && (phase == WaveStage.FadeOut || phase == WaveStage.FadeIn) -> node.placeWithLayer(0, 0, z) {
                alpha = if (part == WavePart.Second) state.progress else 1f - state.progress
              }
              else -> node.place(0, 0, z)
            }
          }
        }
      }
    }
  }
}

private class WaveViewport : RemeasurementModifier {
  private lateinit var layout: Remeasurement
  override fun onRemeasurementAvailable(remeasurement: Remeasurement) {
    layout = remeasurement
  }

  fun detachPress() = layout.forceRemeasure()

  var limits: Constraints? = null
  var phase = WaveStage.First
  var probe: Constraints? = null
  var size = IntSize.Zero
}

// La sonda e la conferma misurano la stessa ancora con i vincoli del genitore. Se la faccia
// cresce o si contrae, anche l'ultima misura conservata da Compose può cambiare ingombro.
@Suppress("DEPRECATION")
@Composable
private fun WaveLayout(
  modifier: Modifier,
  current: WaveViewport,
  measure: SubcomposeMeasureScope.(Constraints, IntSize?) -> MeasureResult,
) {
  // Una passata non deve sovrascrivere l'ingombro o la sonda dell'altra.
  val prediction = remember { WaveViewport() }
  MultiMeasureLayout(modifier, content = {
    SubcomposeLayout(modifier = current) { incoming ->
      val viewport = if (isLookingAhead) prediction else current
      // forceRemeasure riparte dai vincoli correnti anche in previsione. Conservare quelli
      // assegnati dal genitore alla previsione evita di posare uno slot ancora senza misura.
      val limits = if (isLookingAhead && viewport.probe == null) prediction.limits ?: incoming else incoming
      val probe = viewport.probe
      if (probe != null) {
        val result = measure(probe, null)
        viewport.size = IntSize(result.width, result.height)
        layout(limits.minWidth, limits.minHeight) {}
      } else {
        if (limits.hasFixedWidth && limits.hasFixedHeight) {
          viewport.size = IntSize(limits.maxWidth, limits.maxHeight)
        }
        measure(limits, viewport.size)
      }
    }
  }) { children, constraints ->
    val viewport = if (isLookingAhead) prediction else current
    if (isLookingAhead) prediction.limits = constraints
    val child = children.single()
    if (!constraints.hasFixedWidth || !constraints.hasFixedHeight) {
      // Vincoli distinti solo sul nodo privato, così Compose non riusa la misura precedente
      // o quella preliminare. L'ancora non li riceve e la sonda non viene mai posata.
      val edge = if (viewport.size == IntSize.Zero) 1 else 0
      viewport.probe = constraints
      try {
        child.measure(Constraints.fixed(edge, edge))
      } finally {
        viewport.probe = null
      }
    }
    val node = child.measure(constraints)
    layout(node.width, node.height) { node.place(0, 0) }
  }
}

private class WaveRenderer(val geometry: DistortionWaveGeometry) {
  val painter = DistortionWaveRenderer(geometry)
  val lens = if (Build.VERSION.SDK_INT >= 33) painter.Lens() else null
}

// Più pose possono precedere un unico disegno e la finestra può rifiutarlo. Lo scudo
// segue la posa, ma solo il disegno del riquadro può confermare una perdita irreversibile.
private class WaveFaceInput(val part: WavePart, private val viewport: WaveViewport) {
  var key by mutableStateOf(Any())
    private set
  private var pending by mutableStateOf<Decision?>(null)

  val interactive get() = viewport.phase.interactive == part

  fun drawn() {
    // Anche il layer ritagliato già in cache deve essere invalidato per una nuova decisione.
    val decision = pending ?: return
    if (!interactive) decision.confirm()
  }

  fun awaitDraw(view: View, scope: CoroutineScope, action: () -> Unit): () -> Unit {
    val decision = Decision(view, scope, action)
    pending = decision
    return {
      if (pending === decision) pending = null
      decision.dispose()
    }
  }

  private inner class Decision(
    private val view: View,
    private val scope: CoroutineScope,
    private val action: () -> Unit,
  ) : Runnable {
    private var accepted = false
    private var queued = false
    private val beforeDraw = OneShotPreDrawListener.add(view) {
      // Il messaggio precede un eventuale timer già in coda, ma potrà partire solo
      // dopo la traversata. Se un altro listener la rifiuta, accepted resta false.
      queued = view.handler?.postAtFrontOfQueue(this) == true
    }

    fun confirm() {
      if (accepted) return
      accepted = true
      if (queued) return
      // Disegno diretto o ripresa dopo un veto. Il clock di Compose e la coda Android
      // possono procedere separatamente. Vale la prima consegna fuori dalla registrazione.
      view.post(this)
      var recording = true
      scope.launch {
        if (!recording) this@Decision.run()
      }
      recording = false
    }

    override fun run() {
      queued = false
      if (!accepted || pending !== this) return
      pending = null
      dispose()
      action()
    }

    fun dispose() {
      beforeDraw.removeListener()
      view.removeCallbacks(this)
    }
  }

  fun cancelPress() {
    Snapshot.withMutableSnapshot { key = Any() }
    // La prossima misura ordinaria potrebbe arrivare dopo la scadenza del lungo.
    viewport.detachPress()
  }
}

/** Il timer di una pressione lunga può scadere anche se dopo il down non arriva nessun evento.
 * Solo se c'è ancora un contatto spostiamo la composizione della faccia in un nuovo contenitore:
 * Compose stacca i nodi di input, annullando anche i timer, e conserva remember ed effetti del contenuto.
 * Ripristinare la faccia prima del rilascio non ricrea il down. L'overlay non si sposta mai. */
private class WaveContact {
  var held = false
}

@Composable
private fun WaveFace(
  input: WaveFaceInput,
  slot: Any,
  phase: WaveStage,
  state: FluidDistortionWaveState,
  content: @Composable BoxScope.() -> Unit,
) {
  val part = input.part
  val interactive = phase.interactive == part
  val contact = remember { WaveContact() }
  val move = remember { movableContentOf<BoxScope, @Composable BoxScope.() -> Unit> { scope, draw -> scope.draw() } }
  val manager = LocalFocusManager.current
  var ownsFocus by remember { mutableStateOf(false) }
  if (!interactive) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    DisposableEffect(input, view, manager) {
      if (!contact.held && !ownsFocus) {
        onDispose {}
      } else {
        val dispose = input.awaitDraw(view, scope) {
          if (ownsFocus) manager.clearFocus(force = true)
          if (contact.held) input.cancelPress()
        }
        onDispose { dispose() }
      }
    }
  }
  val gate = Modifier
    .onFocusChanged { ownsFocus = it.hasFocus }
    .focusProperties { if (!interactive) onEnter = { cancelFocusChange() } }
    .focusGroup()
    .then(if (interactive) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }.onPreviewKeyEvent { true })
    .pointerInput(contact) {
      try {
        awaitPointerEventScope {
          while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            contact.held = changes.any { it.pressed }
            // Non consegnare un up alla faccia inattiva mentre si attende il disegno.
            if (!input.interactive) changes.forEach { if (!it.pressed) it.consume() }
          }
        }
      } finally {
        contact.held = false
      }
    }
  key(slot) {
    // Solo la faccia che il layout poserà sopra riceve l'alfa. Il draw ne legge l'intensità,
    // senza scegliere di nuovo la faccia al passaggio della metà.
    val tiled = phase.tiled && phase.top == part
    val face = gate.layoutId(part)
    Box(if (tiled) face.waveFadeTiles(state, part == WavePart.Second) else face) { move(this, content) }
  }
}

/** Applica l'alfa al risultato dell'intera faccia. Il ritaglio esplicito limita la superficie temporanea
 * anche per un contenuto largo che sporge dalla finestra. Le porzioni non si sovrappongono. */
private fun Modifier.waveFadeTiles(state: FluidDistortionWaveState, second: Boolean): Modifier = drawWithContent {
  val opacity = ((if (second) state.progress else 1f - state.progress) * 255f).roundToInt()
  if (opacity == 255) {
    drawContent()
  } else if (opacity > 0) {
    val canvas = drawContext.canvas.nativeCanvas
    val (width, height) = size.toIntSize()
    for (top in 0 until height step FadeTile) for (left in 0 until width step FadeTile) {
      val right = minOf(left + FadeTile, width)
      val bottom = minOf(top + FadeTile, height)
      val saved = canvas.save()
      try {
        if (canvas.clipRect(left, top, right, bottom)) {
          canvas.saveLayerAlpha(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), opacity)
          drawContent()
        }
      } finally {
        canvas.restoreToCount(saved)
      }
    }
  }
}
