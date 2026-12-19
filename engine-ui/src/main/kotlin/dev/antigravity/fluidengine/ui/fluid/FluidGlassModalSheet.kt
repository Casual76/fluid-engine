package dev.antigravity.fluidengine.ui.fluid

import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import dev.antigravity.fluidengine.ui.glass.field.glassProbe
import kotlinx.coroutines.flow.first
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.glass.backdrop.Backdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassLayerProbe
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.backdrop.glassFrameMarker
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.LayerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.layerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import dev.antigravity.fluidengine.ui.glass.field.glassOpaquePanel
import dev.antigravity.fluidengine.ui.glass.quality.android.ObserveGlassMotion
import dev.antigravity.fluidengine.ui.glass.quality.android.glassWindowFor
import dev.antigravity.fluidengine.ui.page.displayCornerRadii
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Il foglio dal basso e la pagina intera: il pannello che arriva viaggiando e si congeda col dito, con la
// barra in cima della pagina intera. Spezzato da `FluidGlassModal.kt` in F5A.0; lo chiama
// `FluidGlassModalPaneLayer` (`FluidGlassModalHost.kt`). Dalla 4.0 (F5B.2), quando lo dichiara un `FluidGlassSheet`
// (`FluidGlassSheet.kt`), il foglio ha i detent ed e' di vetro staccato dai bordi; il foglio di oggi resta com'era.

/**
 * The bottom-anchored variants: the sheet and the full-screen page.
 *
 * The only presentations whose edge is against the screen rather than against the thing that opened
 * them, and therefore the only ones that behave like a sheet: they travel in from below on a spring,
 * and they can be **pushed back out with a finger, from anywhere on them**.
 *
 * "From anywhere" is the part that takes work, because a sheet is allowed to contain a list and a
 * downward drag is then ambiguous. It is resolved the way Material resolves it, with nested scroll:
 * the content gets the gesture first and keeps it for as long as it has somewhere to scroll; the
 * moment it runs out — [NestedScrollConnection.onPostScroll] reporting leftover downward travel —
 * the sheet takes the remainder and starts moving. Letting go hands the fling to whichever of the
 * two is holding the gesture. A sheet with nothing scrollable in it never reaches that negotiation
 * and is simply dragged.
 *
 * La pagina intera ([fullScreen]) e' quella di sempre ([FluidFullScreenPane]). Il foglio ([FluidSheetPane]) con i detent
 * di un [FluidGlassSheet] (4.0) e' una lastra di vetro staccata dai bordi con gli angoli bassi concentrici allo schermo,
 * sale e scende fra le sue altezze e a tutta altezza diventa opaco; senza, e' il foglio di sempre, alto quanto il
 * contenuto e a filo dei bordi.
 */
@Composable
internal fun FluidGlassModalSheet(
  paneTitle: String?,
  visible: Boolean,
  paneTint: Color?,
  /** Il fondo della pagina intera, se l'app ne ha dato uno: vedi `FluidGlassModalPortal(pageColor)`. */
  pageColor: Color?,
  backdrop: GlassBackdropState?,
  slide: () -> Float,
  backProgress: () -> Float,
  reducedMotion: Boolean,
  /** [FluidGlassModalPresentation.FullScreen]: tutta l'altezza, la barra in cima, lo scorrimento. */
  fullScreen: Boolean,
  /** F8.99 · Con [fullScreen]: la pagina intera senza la sua pagina (le storie), [FluidImmersivePane]. */
  immersive: Boolean = false,
  onDismiss: () -> Unit,
  footer: (@Composable ColumnScope.() -> Unit)?,
  content: @Composable ColumnScope.() -> Unit,
  sheetBackground: FluidSheetBackground,
  /** F8.27b · Un foglio pagina, detto dal portale: ha la sua forma dal primo fotogramma. */
  page: Boolean = false,
) {
  if (fullScreen && immersive) {
    FluidImmersivePane(
      paneTitle = paneTitle,
      slide = slide,
      backProgress = backProgress,
      reducedMotion = reducedMotion,
      content = content,
    )
  } else if (fullScreen) {
    FluidFullScreenPane(
      paneTitle = paneTitle,
      paneTint = paneTint,
      pageColor = pageColor,
      slide = slide,
      backProgress = backProgress,
      reducedMotion = reducedMotion,
      onDismiss = onDismiss,
      footer = footer,
      content = content,
    )
  } else {
    val sheetBackdrop = if (!page && backdrop != null) {
      val view = LocalView.current
      val configuration = LocalConfiguration.current
      val window = glassWindowFor(view, activityToo = true)
      val translucent = remember(window, configuration) { window?.let(::fluidSheetWindowIsTranslucent) == true }
      backdrop.takeIf {
        it.supported && !translucent && fluidSheetBackdropHasPage(it.backdrop)
      }
    } else {
      backdrop
    }
    // M1c2 (scelta di Alessio del 29/11: il foglio di vetro «sale già scuro» sopra un fondo scuro) · La misura dei vetri del
    // foglio, una sola: la riempie la sonda ferma del foglio al suo posto d'arrivo (`FluidSheetPane`), e la usa il suo vetro.
    val probe = dev.antigravity.fluidengine.ui.glass.field.rememberGlassProbeState(GlassDefaults.isDarkSurface())
    // Il nome per il registro dei fogli (spento di serie): le sonde di questa misura dicono cosa fanno.
    val sheetProbe = remember(probe) {
      probe.apply {
        logLabel = "foglio ${System.identityHashCode(this)}"
        // La sua prima lettura non aspetta il RenderThread libero oltre 33 ms: deve tornare prima che il foglio si veda.
        urgentFirstReading = true
      }
    }
    val glassSheet = sheetBackdrop != null && !page
    CompositionLocalProvider(
      dev.antigravity.fluidengine.ui.glass.field.LocalGlassProbeShared provides sheetProbe.takeIf { glassSheet },
    ) {
      FluidSheetPane(
        paneTitle = paneTitle,
        visible = visible,
        paneTint = paneTint,
        backdrop = sheetBackdrop,
        slide = slide,
        backProgress = backProgress,
        reducedMotion = reducedMotion,
        onDismiss = onDismiss,
        footer = footer,
        content = content,
        sheetBackground = sheetBackground,
        page = page,
        sheetProbe = sheetProbe.takeIf { glassSheet },
      )
    }
  }
}

private fun fluidSheetWindowIsTranslucent(window: Window): Boolean {
  if (window.isFloating) return true
  val attributes = window.context.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
  return try {
    attributes.getBoolean(0, false)
  } finally {
    attributes.recycle()
  }
}

/** L'host aggiunge lo scrim in cima. Solo gli strati sotto lo scrim possono portare la pagina nel vetro. */
internal fun fluidSheetBackdropHasPage(backdrop: Backdrop): Boolean {
  val layers = backdrop.stackedBackdrops
  return (0 until layers.lastIndex).any { index ->
    when (val layer = layers[index]) {
      // La pagina si registra su richiesta. Il proprietario è già sufficiente prima del primo disegno.
      is LayerBackdrop -> !layer.graphicsLayer.isReleased &&
        (layer.ownerNode?.isAttached == true || layer.layerCoordinates?.isAttached == true)
      else -> layer !== emptyBackdrop() && layer.isReadyToSample()
    }
  }
}

/** Completa i pixel trasparenti nella cattura del foglio con la sua superficie. */
private class FluidSheetCoveredBackdrop(private val input: Backdrop, private val fill: Color) : Backdrop by input {
  override fun DrawScope.drawBackdrop(
    density: Density,
    coordinates: LayoutCoordinates?,
    layerBlock: (GraphicsLayerScope.() -> Unit)?,
  ) {
    with(input) { drawBackdrop(density, coordinates, layerBlock) }
    drawRect(fill, blendMode = BlendMode.DstOver)
  }
}

/** M1c2 · Il nodo della sonda ferma di un foglio (`FluidSheetPane`), nel `Layout` del foglio. */
private val FluidSheetProbeId: Any = "fluid-sheet-probe"

/**
 * M1c2 · Il fondale della sonda ferma: quello del vetro del foglio, ma **pronto appena lo è la sua parte più in basso** (la
 * pagina o il visore). Sotto un foglio il velo segue la corsa del foglio (M1b) e a forza zero non si disegna (il cancello
 * di `FluidGlassModalScrim`): alla nascita del foglio la sua registrazione non c'è ancora, e il fondale «pagina + velo»
 * non era pronto finché il foglio non si muoveva (al PC 90 ms, sul Tab S9 di più). La sonda ferma legge allora la pagina
 * senza il velo, che scurisce di poco e non cambia il lato; all'arrivo il vetro rilegge col velo, come sempre.
 */
private class FluidSheetBirthBackdrop(private val inner: Backdrop) : Backdrop by inner {
  override fun isReadyToSample(): Boolean = inner.stackedBackdrops.firstOrNull()?.isReadyToSample() ?: inner.isReadyToSample()
}

/**
 * M1c3 · Quanto un foglio di vetro che entra aspetta il suo lato prima di farsi vedere: al più **150 ms** dalla nascita,
 * quanto una prima misura può arrivare ed essere ancora presa «subito» dal vetro (`GlassAdaptiveLateFirstReadingMillis`,
 * M1b: oltre, il vetro grande la insegue piano, e aspettare non servirebbe più). Sul Tab S9 (R12, 30/11) la prima lettura
 * della sonda ferma arrivava fra 31 e 53 ms dalla nascita, e in 2 aperture su 5 dopo il primo fotogramma in cui il foglio
 * si vedeva: il titolo nero sul vetro ancora chiaro, e un fotogramma dopo tutto scuro col titolo bianco. Oltre il tetto il
 * foglio si mostra lo stesso, col lato del tema (la riserva di M1b).
 */
private const val FluidSheetSideWaitMillis: Long = 150L

/** M1c3 · In quanto il foglio compare quando il lato c'è: 48 ms (tre fotogrammi a 60 Hz), così a metà salita non scatta. */
private const val FluidSheetSideFadeMillis: Int = 48

// --- La pagina intera (com'era prima di F5B.2) ----------------------------------------------------------------------

@Composable
private fun FluidFullScreenPane(
  paneTitle: String?,
  paneTint: Color?,
  pageColor: Color?,
  slide: () -> Float,
  backProgress: () -> Float,
  reducedMotion: Boolean,
  onDismiss: () -> Unit,
  footer: (@Composable ColumnScope.() -> Unit)?,
  content: @Composable ColumnScope.() -> Unit,
) {
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val dismissThresholdPx = with(density) { FluidSheetDismissTravel.toPx() }
  val flingDismissPx = with(density) { FluidSheetDismissVelocity.toPx() }

  // Plain state, not an `Animatable`: nested-scroll callbacks are not suspending, and a drag has to
  // land on the same frame as the finger. The animatable only comes out to settle it.
  var dragPx by remember { mutableFloatStateOf(0f) }

  fun settle(velocity: Float) {
    val shouldDismiss = dragPx > dismissThresholdPx || velocity > flingDismissPx
    if (shouldDismiss) {
      onDismiss()
      return
    }
    scope.launch {
      val from = dragPx
      animate(
        initialValue = from,
        targetValue = 0f,
        initialVelocity = velocity,
        animationSpec = FluidMotion.SheetSettle,
      ) { value, _ -> dragPx = value }
    }
  }

  val nested = remember(dismissThresholdPx, flingDismissPx) {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Pulling back up while the sheet is already out of place closes that gap first, before the
        // content is allowed to scroll. Otherwise a half-dragged sheet scrolls its list instead of
        // returning, which reads as the drag having been ignored.
        if (source != NestedScrollSource.UserInput || available.y >= 0f || dragPx <= 0f) {
          return Offset.Zero
        }
        val used = (-available.y).coerceAtMost(dragPx)
        dragPx -= used
        return Offset(0f, -used)
      }

      override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
      ): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        dragPx += available.y
        return Offset(0f, available.y)
      }

      override suspend fun onPreFling(available: Velocity): Velocity {
        if (dragPx <= 0f) return Velocity.Zero
        settle(available.y)
        return available
      }
    }
  }

  // Il pannello sta in fondo allo schermo e le app girano edge-to-edge, quindi la finestra non si
  // ridimensiona da sola: senza questo, la tastiera copre i campi di testo che il pannello contiene.
  BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
    // Una pagina intera su uno schermo largo si stacca dai bordi. Un modulo a tutta larghezza su un
    // tablet e' un muro, e il margine intorno e' quello che lo fa leggere come una cosa sopra la
    // pagina invece che come un'altra pagina.
    val detached = maxWidth >= FluidFullScreenDetachWidth
    val shape = if (detached) {
      ContinuousCornerShape(FluidRadius.Sheet)
    } else {
      ContinuousCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
    }
    // Una pagina intera e' opaca di proposito. Il vetro sta sulle cose che galleggiano sopra un contenuto, e una
    // pagina non galleggia: copre. Di vetro sarebbe l'intera interfaccia sfocata, con la pagina di sotto che si legge
    // attraverso il titolo — cioe' esattamente il difetto per cui il vetro va tenuto sugli elementi piccoli. La tinta,
    // se c'e', resta come un velo: e' il colore da cui la pagina e' nata.
    val surface = MaterialTheme.colorScheme.surface
    val page = pageColor
      ?: paneTint?.let { androidx.compose.ui.graphics.lerp(surface, it, 0.08f) }
      ?: surface
    Column(
      modifier = Modifier
        .then(
          if (detached) {
            // I margini stanno PRIMA del materiale nella catena: la superficie si disegna dentro
            // di essi, e la molla che porta il pannello in scena muove solo il pannello.
            Modifier
              .fillMaxHeight()
              .windowInsetsPadding(WindowInsets.systemBars)
              .padding(FluidFullScreenDetachedMargin)
              .widthIn(max = FluidScreenDefaults.ContentMaxWidth)
              .fillMaxWidth()
          } else {
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.statusBars)
          },
        )
        .nestedScroll(nested)
        .draggable(
          orientation = Orientation.Vertical,
          state = rememberDraggableState { delta -> dragPx = (dragPx + delta).coerceAtLeast(0f) },
          onDragStopped = { velocity -> settle(velocity) },
        )
        .graphicsLayer {
          val travelled = slide().coerceIn(0f, 1f)
          // Below the screen at 0, home at 1, and the drag is added on top in raw pixels so it
          // tracks the finger exactly rather than through an eased curve.
          translationY = if (reducedMotion) {
            dragPx
          } else {
            size.height * (1f - travelled) + dragPx
          }
          // The alpha only covers the last sliver of the exit; the travel is the animation.
          alpha = (travelled * 4f).coerceIn(0f, 1f)
          val retreat = 1f - backProgress() * 0.06f
          scaleX = retreat
          scaleY = retreat
          transformOrigin = TransformOrigin(0.5f, 1f)
        }
        .background(page, shape)
        // F7.35: un tasto premuto e trascinato in cima al foglio resta dentro la sua forma.
        .fluidPressClip(shape)
        // F7.37: il ritaglio sulla GPU; la sagoma continua la disegna il fondo qui sopra.
        .fluidClip(shape)
        .semantics {
          paneTitle?.let { this.paneTitle = it }
          isTraversalGroup = true
        },
    ) {
      FluidGrabber()
      // Il testo sulla pagina e' quello che ci si legge sopra: `onSurface` sulla pagina del tema, il chiaro
      // sul nero di un visualizzatore (3.0.1).
      val pageContent = pageColor?.let { fluidContentColorOn(it) } ?: MaterialTheme.colorScheme.onSurface
      CompositionLocalProvider(LocalContentColor provides pageContent) {
        FluidFullScreenHeader(title = paneTitle, onDismiss = onDismiss)
        // Lo scorrimento sta qui e non nel contenuto, perche' e' un compito della pagina: il
        // chiamante mette i suoi campi e basta. La chiusura trascinando passa di qui lo stesso —
        // quando la colonna non ha piu' niente da scorrere verso l'alto, il resto del gesto arriva
        // alla connessione del pannello.
        // La barra di sistema in fondo la scavalca l'ultima cosa della pagina: i tasti se ci sono,
        // altrimenti la coda del contenuto. Staccata dai bordi non serve: il margine e' gia' fuori.
        val clearsSystemBar = if (detached) Modifier else Modifier.navigationBarsPadding()
        Column(
          modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .then(if (footer == null) clearsSystemBar else Modifier),
          content = content,
        )
        if (footer != null) {
          Column(modifier = Modifier.fillMaxWidth().then(clearsSystemBar), content = footer)
        }
      }
    }
  }
}

/**
 * F8.99 · La pagina intera **senza la sua pagina**: le storie (`FluidStories`). Riempie la finestra fino ai bordi, senza
 * maniglia, barra, scorrimento, margini né inset: il contenuto è opaco e pensa da sé alle barre di sistema. Del modale
 * resta il viaggio: sale dal basso e scende sulla molla dell'host (col movimento ridotto c'è o non c'è), e arretra col
 * back predittivo come la pagina intera; mentre si muove è una carta con gli angoli del foglio, ferma tocca i bordi.
 * Su uno schermo largo non si stacca: il fondo di una storia è lo schermo, e le storie stringono da sé le loro parole.
 */
@Composable
private fun FluidImmersivePane(
  paneTitle: String?,
  slide: () -> Float,
  backProgress: () -> Float,
  reducedMotion: Boolean,
  content: @Composable ColumnScope.() -> Unit,
) {
  val shape = ContinuousCornerShape(FluidRadius.Sheet).fluidClipShape
  Column(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val travelled = slide().coerceIn(0f, 1f)
        val back = backProgress()
        translationY = if (reducedMotion) 0f else size.height * (1f - travelled)
        // Come la pagina intera: l'alfa copre solo l'ultimo tratto dell'uscita, il viaggio è l'animazione.
        alpha = (travelled * 4f).coerceIn(0f, 1f)
        val retreat = 1f - back * 0.06f
        scaleX = retreat
        scaleY = retreat
        transformOrigin = TransformOrigin(0.5f, 1f)
        this.shape = shape
        clip = travelled < 1f || back > 0f
      }
      .semantics {
        paneTitle?.let { this.paneTitle = it }
        isTraversalGroup = true
      },
    content = content,
  )
}

// --- Il foglio (F5B.2) ----------------------------------------------------------------------------------------------

/**
 * Dove sta lo schermo per il foglio: la misura dell'area dell'host e il raggio degli angoli bassi del display (0 dove
 * non ce ne sono). Scritto al layout, letto in composizione per la forma.
 */
@Immutable
private data class FluidSheetScreen(val size: Size, val cornerPx: Float) {
  companion object {
    val Unknown = FluidSheetScreen(Size.Zero, 0f)
  }
}

/** Page colour currently drawn over the sheet's glass, including the live fade while dragging. */
internal class FluidSheetPageVeil(val color: Color, val alpha: () -> Float, val enlargement: () -> Float) {
  /** Il contenuto mescola già da sé vetro e pagina (il pannello info del visore): il vetro non gli cambia lato per lei. */
  var contentOwnsInk by mutableStateOf(false)
}
internal val LocalFluidSheetPageVeil = androidx.compose.runtime.staticCompositionLocalOf<FluidSheetPageVeil?> { null }

/**
 * R6-C1b · Quanto il contenuto di un foglio a detent è più stretto di come sarà in cima, in pixel: a un detent parziale il
 * foglio rientra di [FluidSheetFloatingInset] per lato (10 dp in tutto su un telefono) e si allarga a filo mentre sale.
 * Lo scrive il layout del foglio, prima di misurare il contenuto, e lo legge la misura del contenuto nello stesso
 * passaggio. Chi conta le colonne dalla larghezza ([fluidSheetSteadyColumns]) le conta con la larghezza di cima: senza,
 * le miniature del PDF a 411 dp erano 2 a metà foglio e 3 in cima, e saltavano mentre il foglio saliva.
 */
internal class FluidSheetWidthSlack {
  var px: Int = 0
}

internal val LocalFluidSheetWidthSlack = androidx.compose.runtime.staticCompositionLocalOf<FluidSheetWidthSlack?> { null }

/**
 * R6-C1b · Le colonne di una griglia di celle larghe almeno [minCellPx], come `GridCells.Adaptive`, ma contate sulla
 * larghezza che il contenuto avrà col foglio in cima ([slack] in più di [availablePx]): il numero di colonne dipende solo
 * dalla larghezza dello schermo, come in Anteprima e in File di iOS, e non dall'altezza del foglio.
 */
internal fun fluidSheetSteadyColumns(availablePx: Int, spacingPx: Int, minCellPx: Int, slack: FluidSheetWidthSlack?): Int {
  val steady = availablePx + (slack?.px ?: 0).coerceAtLeast(0)
  return ((steady + spacingPx) / (minCellPx.coerceAtLeast(1) + spacingPx)).coerceAtLeast(1)
}

/**
 * Lo stato del moto di un foglio: il detent in cui sta e quanto il dito (o la molla) lo ha spostato da lì.
 *
 * La posizione e' un'altezza: quella del detent di riposo più [drag] (positivo verso l'alto). Il dito scrive [drag] al
 * pixel, la molla lo porta all'altezza del detent di arrivo, e solo a molla ferma il detent di riposo cambia e [drag]
 * torna a zero: così un dito che riprende il foglio a metà corsa ferma la molla dov'è e continua da lì (F5B-e).
 *
 * I campi semplici sono la geometria dell'ultimo layout: li scrive il layout e li leggono i gesti e il disegno dello
 * stesso fotogramma.
 */
@Stable
private class FluidSheetMotion {
  /** Il detent di riposo; null finché il foglio non si è mosso: allora vale quello scelto dall'app, o il più basso. */
  var restDetent: FluidSheetDetent? by mutableStateOf(null)
  var drag: Float by mutableFloatStateOf(0f)

  /**
   * Il velo opaco, 0..1: insegue la «grandezza» nella sua fascia con un piccolo ritardo ([fluidSheetVeilStep]). -1 finché
   * il foglio non ha la sua prima misura: allora prende il bersaglio senza inseguirlo (un foglio che si apre in cima è
   * già opaco).
   */
  var veil: Float by mutableFloatStateOf(-1f)

  /** Il dito sul foglio, per il chiarore (coordinate del pannello, prima dello spostamento). */
  var touch: Offset by mutableStateOf(Offset.Unspecified)
  val glow = Animatable(0f)
  var job: Job? by mutableStateOf(null)

  var stops: FluidSheetStops? = null
  var stopsKey: Any? = null
  var largePx: Float = 0f
  var windowHeightPx: Float = 0f

  /** Vero se il foglio ha i detent di un [FluidGlassSheet]; falso per il foglio alto quanto il contenuto. */
  var detented: Boolean = false

  /**
   * Il riquadro del foglio al suo detent, nelle coordinate dell'area dell'host: un campo del layout, letto dal disegno
   * dello stesso fotogramma (il velo della pagina per i contenuti). M1 (28/11): il foglio sale e scende sempre dal basso,
   * lo zoom dalla sorgente di F5B.3 è tolto, e con lui la sagoma che cresceva dal tasto.
   */
  var panelBounds: Rect = Rect.Zero

  /** F8.10, diagnostica: lo strato del contenuto per la fotografia a riposo ([GlassStateDump]). */
  val dumpLayer = GlassLayerProbe("sheetLayer")

  /** R6-C1b · La larghezza che manca al contenuto per essere quella di cima ([LocalFluidSheetWidthSlack]). */
  val widthSlack = FluidSheetWidthSlack()

  /**
   * Lo stesso fatto come stato, per la composizione (la forma): lo scrive il layout quando cambia. Un foglio con i detent
   * ha la forma del foglio staccato dal primo fotogramma in cui si vede; nel primo di tutti è ancora sotto lo schermo.
   */
  var detentedLook: Boolean by mutableStateOf(false)

  /**
   * F8.27 · Il foglio è una pagina ([FluidSheetSpec.page]): niente vetro, niente scena, niente maniglia, a tutta larghezza.
   * Come [detentedLook] lo scrive il layout quando cambia; nel primo fotogramma il foglio è ancora sotto lo schermo.
   */
  var pageLook: Boolean by mutableStateOf(false)

  /**
   * R6-C3 · Il detent rimesso dalla ricreazione ([FluidSheetRestMemory.restore]) quando l'app ne sceglie un altro: lo
   * scrive il primo layout, e un effetto lo dice all'app con `onSelectedDetentChange` (vedi sotto).
   */
  var restoredNotice: FluidSheetDetent? by mutableStateOf(null)

  fun restIndex(stops: FluidSheetStops, selected: FluidSheetDetent?): Int {
    val rest = stops.indexOf(restDetent)
    if (rest >= 0) return rest
    val chosen = stops.indexOf(selected)
    return if (chosen >= 0) chosen else 0
  }

  fun position(stops: FluidSheetStops, selected: FluidSheetDetent?): Float = stops.heights[restIndex(stops, selected)] + drag

  /** Fissa il detent di riposo prima di muoversi, perché la posizione non salti se l'app cambia scelta a metà gesto. */
  fun hold(stops: FluidSheetStops, selected: FluidSheetDetent?) {
    if (stops.indexOf(restDetent) < 0) restDetent = stops.detents[restIndex(stops, selected)]
  }
}

/**
 * M1b (R5 W2 Opus 2) · Il detent di riposo di un foglio, salvato con lo stato del modale (F8.29): al salvataggio legge
 * dove sta il foglio adesso ([motion]), alla ricreazione lo rimette una volta sola ([restore]), al primo layout.
 *
 * R6-C3 (review R6 W3, Sol 3) · Si salva **il detent** (il tipo e il suo valore, [fluidSheetDetentKey]), non la sua
 * posizione fra quelli ordinati per altezza: ruotando, `Medium` (52% della finestra) passa sotto un `Height(200.dp)` e la
 * stessa posizione era un altro detent. Si salva anche quando il foglio sta al detent scelto dall'app (Sol 1): un'app che
 * tiene la sua scelta in un `remember` la perde nella ricreazione, il foglio no. Se il detent salvato non c'è più fra quelli
 * dichiarati, il foglio va alla scelta di serie (quella dell'app, o il più basso).
 */
private class FluidSheetRestMemory(private var pending: FluidSheetDetent? = null) {
  var motion: FluidSheetMotion? = null

  /** La scelta dell'app adesso (`selectedDetent`), per il detent di un foglio che il dito non ha mosso. */
  var selected: () -> FluidSheetDetent? = { null }

  /** Il detent di riposo adesso, o null se il foglio non ha (ancora) i suoi detent. */
  fun current(): FluidSheetDetent? {
    val m = motion ?: return null
    val stops = m.stops ?: return null
    if (!m.detented) return null
    return stops.detents[m.restIndex(stops, selected())]
  }

  /**
   * Rimette il detent salvato, se c'è fra quelli di adesso e se il foglio non ha ancora un detent suo; restituisce il
   * detent rimesso, null se non ha rimesso niente.
   */
  fun restore(stops: FluidSheetStops): FluidSheetDetent? {
    val saved = pending ?: return null
    pending = null
    val m = motion ?: return null
    if (m.restDetent != null) return null
    val index = stops.indexOf(saved)
    if (index < 0) return null
    return stops.detents[index].also { m.restDetent = it }
  }

  companion object {
    val Saver: androidx.compose.runtime.saveable.Saver<FluidSheetRestMemory, String> =
      androidx.compose.runtime.saveable.Saver(
        save = { memory -> memory.current()?.let { fluidSheetDetentKey(it) } },
        restore = { FluidSheetRestMemory(fluidSheetDetentOfKey(it)) },
      )
  }
}

/** E-176. Il foglio ha sotto un altro pannello dell'host, con immagini e testo propri. */
internal val LocalFluidStackedSheet = compositionLocalOf { false }

/** Il marcatore dell'unico «detent» di un foglio alto quanto il suo contenuto. */
private val FluidSheetContentDetents: List<FluidSheetDetent> = listOf(FluidSheetDetent.Large)

@Composable
private fun FluidSheetPane(
  paneTitle: String?,
  visible: Boolean,
  paneTint: Color?,
  backdrop: GlassBackdropState?,
  slide: () -> Float,
  backProgress: () -> Float,
  reducedMotion: Boolean,
  onDismiss: () -> Unit,
  footer: (@Composable ColumnScope.() -> Unit)?,
  content: @Composable ColumnScope.() -> Unit,
  sheetBackground: FluidSheetBackground,
  page: Boolean,
  /**
   * M1c2 · La misura condivisa dei vetri del foglio (`LocalGlassProbeShared`), null per un foglio senza vetro. Finché non
   * ha la sua prima lettura, una sonda ferma posata al posto d'arrivo del foglio la riempie (vedi il `Layout`).
   */
  sheetProbe: dev.antigravity.fluidengine.ui.glass.field.GlassProbeState? = null,
) {
  val density = LocalDensity.current
  val view = LocalView.current
  // M1c2 · La sonda ferma del foglio: legge lo sfondo del posto d'arrivo dal primo fotogramma, quando il foglio è ancora
  // sotto lo schermo, come legge alla nascita una barra di vetro ferma (il vetro del foglio, che vola, tace fino
  // all'arrivo). Il vetro del foglio usa la stessa misura e sale già del suo lato: scuro sopra il nero, chiaro sopra il
  // bianco. Tornata la prima lettura la sonda ferma esce di scena: una lettura in più all'apertura, non una a fotogramma;
  // poi legge la sonda del vetro, come prima. Se non legge niente resta la riserva di M1b (lo scurimento lento).
  var sheetProbeLive by remember(sheetProbe) { mutableStateOf(sheetProbe != null) }
  // M1c3 · Un foglio di vetro che entra non si vede finché non ha il suo lato: vetro e scritte compaiono insieme, già
  // scuri sopra il nero (prima, se la prima lettura arrivava dopo il primo fotogramma visibile, il titolo si vedeva nero
  // per un fotogramma). Si aspetta al più [FluidSheetSideWaitMillis], poi il foglio compare in [FluidSheetSideFadeMillis];
  // la posizione segue la molla come sempre, cambia solo l'opacità dei primi fotogrammi (il foglio è ancora in fondo e
  // quasi trasparente). Non per un foglio rimesso al suo posto (la rotazione, M1b: la corsa è già alla fine) né senza la
  // sonda (sotto Android 10).
  val sideGate = remember(sheetProbe) {
    val entering = sheetProbe != null && sheetProbe.firstDeliveredAt == Long.MIN_VALUE &&
      android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
      androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { slide() } < 0.01f
    Animatable(if (entering) 0f else 1f)
  }
  if (sheetProbe != null) LaunchedEffect(sheetProbe) {
    val born = android.os.SystemClock.uptimeMillis()
    dev.antigravity.fluidengine.ui.glass.field.GlassSheetProbeLog.d {
      "foglio ${System.identityHashCode(sheetProbe)}: nasce, sonda ferma al posto d'arrivo"
    }
    if (sideGate.value < 1f) launch {
      val arrived = kotlinx.coroutines.withTimeoutOrNull(FluidSheetSideWaitMillis) {
        snapshotFlow { sheetProbe.firstDeliveredAt }.first { it != Long.MIN_VALUE }
      }
      dev.antigravity.fluidengine.ui.glass.field.GlassSheetProbeLog.d {
        val waited = android.os.SystemClock.uptimeMillis() - born
        "foglio ${System.identityHashCode(sheetProbe)}: " +
          (if (arrived != null) "lato pronto a $waited ms" else "lato non arrivato in $FluidSheetSideWaitMillis ms") +
          ", il foglio si mostra"
      }
      sideGate.animateTo(1f, androidx.compose.animation.core.tween(
        FluidSheetSideFadeMillis, easing = androidx.compose.animation.core.LinearEasing,
      ))
    }
    val at = snapshotFlow { sheetProbe.firstDeliveredAt }.first { it != Long.MIN_VALUE }
    sheetProbeLive = false
    dev.antigravity.fluidengine.ui.glass.field.GlassSheetProbeLog.d {
      val target = sheetProbe.target
      "foglio ${System.identityHashCode(sheetProbe)}: prima lettura ${at - born} ms dopo la nascita, " +
        "luce ${sheetProbe.stats?.luminance}, lato ${if (target.dark) "scuro" else "chiaro"}; sonda ferma tolta"
    }
  }
  val scope = rememberCoroutineScope()
  // Il foglio registra se stesso come il pop-up (2.13.0): una card di vetro, un interruttore, un
  // tasto messi nel foglio rifrangono il foglio, non la pagina dietro lo scrim. Registrato solo se
  // dentro c'e' del vetro che lo campiona.
  val sheetGlass = rememberGlassBackdrop()
  // E-176. Sul foglio di sotto possono esserci colori opposti. La pellicola fissa protegge anche
  // onSurfaceVariant (#68686E sul bianco al 92% sopra nero, #AAAAB2 sul nero al 76% sopra bianco:
  // almeno 4,6:1). Come nel menu su foto, il colore del testo rimane quello della pellicola.
  // Una tinta esplicita dell'app e un foglio singolo mantengono il comportamento adattivo.
  val protectedSheet = LocalFluidStackedSheet.current && !page && backdrop != null && paneTint == null
  val sheetInk = rememberGlassInk(large = if (protectedSheet) false else null)
  val sheetTint = if (protectedSheet) {
    val tint = GlassDefaults.paneTintOnPhoto()
    val minimum = if (GlassDefaults.isDarkSurface()) 0.76f else 0.92f
    tint.copy(overlay = tint.overlay.copy(alpha = max(tint.overlay.alpha, minimum)))
  } else GlassDefaults.panelTint(paneTint)
  // Senza fondo il foglio e' pieno (4.0.0, F1A.13): col materiale nuovo pubblica il proprio colore e fa da
  // contenitore, come la notifica senza fondo, perche' il vetro che ci sta dentro sia vetro su vetro e non un
  // tasto che campiona il niente.
  val sheetFill = if (backdrop == null) rememberGlassOpaquePanel() else null
  val opaqueColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
  val opaqueInk = MaterialTheme.colorScheme.onSurface
  val capturedBackdrop = if (backdrop != null && !page) {
    remember(backdrop, opaqueColor) {
      GlassBackdropState(FluidSheetCoveredBackdrop(backdrop.backdrop, opaqueColor), null, backdrop.blurRadius)
    }
  } else null
  val sink = remember { FluidSheetSink() }
  // F8.27b: un foglio pagina ha la sua forma dal primo fotogramma (lo dice il portale, `page`). Se la scrivesse il primo
  // layout, come per gli altri fogli coi detent, il primo fotogramma comporrebbe il contenuto dentro il vetro del foglio e
  // il secondo, il primo della salita, lo butterebbe via per ricomporlo fuori (rami diversi più sotto).
  val motion = remember { FluidSheetMotion().apply { if (page) { detentedLook = true; pageLook = true } } }
  // F7.26h: il foglio sotto il dito, e la molla che lo porta al detent, sono moto come uno scorrimento: il vetro rimanda
  // alla posa i suoi cambi, e dal gradino più basso esce a gesto finito. Un booleano derivato: niente ricomposizioni per
  // fotogramma.
  val sheetMoving by remember(motion) { derivedStateOf { motion.drag != 0f || motion.job != null } }
  ObserveGlassMotion(sheetMoving)
  // F8.27: un foglio pagina non ha vetro, quindi nemmeno la scena a tutto schermo che il vetro campionerebbe.
  val scene = if (capturedBackdrop != null && motion.detentedLook && !motion.pageLook) {
    rememberSheetScene(capturedBackdrop)
  } else null
  val currentOnDismiss by rememberUpdatedState(onDismiss)
  val currentReduced by rememberUpdatedState(reducedMotion)
  val currentVisible by rememberUpdatedState(visible)
  // M1b (R5, `review/R5/w2/opus.md` 1; scelta del 29/11: «la tastiera si chiude e il foglio sale a tutta altezza», come
  // Quick Look su iPhone) · Un foglio pagina (il visore) aperto mentre si scrive (un allegato toccato nel composer di Aria,
  // in una mail) chiude la tastiera. Il fuoco lascia già il campo (l'host lo porta dentro il modale); qui la tastiera, che
  // altrimenti restava su, e il foglio non si accorcia più fino a lei (vedi l'`imePadding` del `Layout` sotto). Chiuso il
  // foglio, la tastiera torna toccando il campo.
  if (page) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (currentVisible) keyboard?.hide() }
  }
  // M1b (R5 W2 Opus 2) · Il detent di riposo dopo la ricreazione dell'attività: il foglio torna dove l'aveva lasciato il
  // dito (il foglio di condivisione tirato a tutta altezza resta a tutta altezza), non al detent di partenza.
  val restMemory = androidx.compose.runtime.saveable.rememberSaveable(saver = FluidSheetRestMemory.Saver) {
    FluidSheetRestMemory()
  }
  restMemory.motion = motion
  restMemory.selected = { sink.spec?.selected }
  // R6-C3 (review R6 W3, Sol 1) · Il detent rimesso dalla ricreazione, detto all'app: una scelta tenuta in un `remember`
  // (il sample della mappa fino alla R6-C3) ripartiva dal suo valore iniziale e diceva un'altra altezza a chi la legge (la
  // mappa sotto, che metteva comandi e crediti sopra il foglio basso). Fuori dal layout, una volta per ricreazione.
  LaunchedEffect(motion, sink) {
    snapshotFlow { motion.restoredNotice }.collect { restored ->
      if (restored == null) return@collect
      motion.restoredNotice = null
      sink.onDetentChange(restored)
    }
  }
  val statusBars = WindowInsets.statusBars
  // Il velo che a tutta altezza fa del foglio una pagina: il colore della pagina del tema (bianco sul chiaro, il grigio
  // rialzato #1B1B1E sullo scuro: quelli del foglio di Apple).
  val pageInk = MaterialTheme.colorScheme.surface
  val glowAlpha = if (GlassDefaults.isDarkSurface()) FluidSheetPressGlowDark else FluidSheetPressGlowLight

  // La forma: angoli alti del foglio (`FluidRadius.Sheet`, 38 dp continui ≈ 32 circolari, come quelli del foglio di
  // Apple misurati su 323 f12203); con i detent angoli bassi concentrici a quelli dello schermo (F3.5), il foglio di oggi
  // a filo del fondo come prima. Cambia solo quando cambia lo schermo: un raggio che seguisse il moto rifarebbe il vetro a
  // ogni fotogramma.
  var screen by remember { mutableStateOf(FluidSheetScreen.Unknown) }
  val topRadiusPx = with(density) { FluidRadius.Sheet.toPx() }
  val restInsetPx = fluidSheetInsetPx(0f, density.density)
  val bottomRadiusPx = if (!motion.detentedLook || motion.pageLook || sink.spec?.edgeToEdge == true) {
    0f
  } else if (screen.size == Size.Zero) {
    topRadiusPx
  } else {
    val restWidth = min(screen.size.width - 2f * restInsetPx, with(density) { FluidSheetMaxWidth.toPx() })
    fluidSheetBottomRadiusPx(
      windowSize = screen.size,
      sheetWidthPx = restWidth,
      insetPx = restInsetPx,
      displayCornerPx = screen.cornerPx,
      topRadiusPx = topRadiusPx,
      minimumPx = with(density) { FluidRadius.Card.toPx() },
    ).roundToInt().toFloat()
  }
  val shape = remember(topRadiusPx, bottomRadiusPx) {
    ContinuousCornerShape(
      topStart = CornerSize(topRadiusPx),
      topEnd = CornerSize(topRadiusPx),
      bottomEnd = CornerSize(bottomRadiusPx),
      bottomStart = CornerSize(bottomRadiusPx),
    )
  }

  fun animateTo(target: Int, velocityUp: Float) {
    val stops = motion.stops ?: return
    val selected = sink.spec?.selected
    motion.hold(stops, selected)
    val rest = motion.restIndex(stops, selected)
    val to = stops.heights[target] - stops.heights[rest]
    val changes = target != rest
    motion.job?.cancel()
    motion.job = scope.launch {
      if (currentReduced) {
        motion.drag = to
      } else {
        // Il foglio alto quanto il contenuto torna com'e' sempre tornato; quello con i detent con la molla del foglio
        // di Apple: salendo supera appena, scendendo arriva da sopra senza rimbalzo.
        val spec = when {
          !motion.detented -> FluidMotion.SheetSettle
          to < motion.drag -> FluidSheetDetentSpringDown
          else -> FluidSheetDetentSpring
        }
        animate(motion.drag, to, velocityUp, spec) { value, _ -> motion.drag = value }
      }
      motion.restDetent = stops.detents[target]
      motion.drag = 0f
      motion.job = null
      if (changes && motion.detented) sink.onDetentChange(stops.detents[target])
    }
  }

  /** Il dito tocca il foglio: la molla si ferma dov'è e il foglio è del dito. */
  fun grab() {
    motion.job?.cancel()
    motion.job = null
    val stops = motion.stops ?: return
    motion.hold(stops, sink.spec?.selected)
  }

  /** F8.27: il contenuto di un foglio pagina lo tiene (il visore col pannello info aperto): il dito non lo muove. */
  fun held(): Boolean = sink.spec?.held?.invoke() == true

  fun dragBy(deltaDown: Float) {
    if (held()) return
    val next = motion.drag - deltaDown
    // Il foglio alto quanto il contenuto non sale: come prima, il dito lo può solo spingere giù.
    motion.drag = if (motion.detented) next else next.coerceAtMost(0f)
  }

  fun settle(velocityUp: Float) {
    val stops = motion.stops ?: return
    val position = motion.position(stops, sink.spec?.selected)
    val target = fluidSheetSettleTarget(stops, position, velocityUp, density.density)
    if (target == FluidSheetDismiss && held()) {
      animateTo(0, 0f)
      return
    }
    if (target == FluidSheetDismiss) {
      motion.job?.cancel()
      motion.job = null
      if (motion.pageLook && !currentReduced) {
        // F8.27: il foglio pagina lasciato andare verso il basso parte alla velocità del dito, come il foglio di Apple che
        // esce dal colpo; la molla d'uscita dell'host parte da ferma, e da sola il foglio si fermava un istante sotto il
        // dito. Il dito qui si spegne da solo (una molla critica col bersaglio a v/ω: parte a v e decade, monotona), e
        // l'uscita dell'host porta il foglio da dove l'ha lasciato il dito al fondo (vedi la traslazione sotto): le due
        // corse non si sommano. Se l'app lo tiene aperto, il ritorno qui sotto (due fotogrammi dopo) ferma questa corsa.
        val from = motion.drag
        val omega = sqrt(FluidPageSheetFlingStiffness)
        val down = velocityUp.coerceAtMost(0f)
        motion.job = scope.launch {
          animate(from, from + down / omega, down, spring(1f, FluidPageSheetFlingStiffness)) { value, _ -> motion.drag = value }
        }
        currentOnDismiss()
        scope.launch {
          withFrameNanos { }
          withFrameNanos { }
          if (currentVisible) animateTo(0, 0f)
        }
        return
      }
      currentOnDismiss()
      // F8.26: un foglio che l'app tiene aperto (il foglio sopra la mappa, che come in Mappe non si chiude) torna al
      // detent piu' basso con la molla, invece di restare dove l'ha lasciato il dito. Due fotogrammi: il tempo perche'
      // un `visible = false` dell'app arrivi fin qui.
      if (motion.detented) motion.job = scope.launch {
        withFrameNanos { }
        withFrameNanos { }
        if (currentVisible) animateTo(0, velocityUp)
      }
      return
    }
    animateTo(target, velocityUp)
  }

  /** La maniglia toccata: il detent successivo, e dall'ultimo il primo (in iOS «toccare la maniglia scorre i detent»). */
  fun cycle() {
    val stops = motion.stops ?: return
    if (!motion.detented || stops.heights.size < 2) return
    grab()
    val rest = motion.restIndex(stops, sink.spec?.selected)
    animateTo((rest + 1) % stops.heights.size, 0f)
  }

  // Il velo insegue l'altezza nel tempo (F5B.2): il bersaglio e' la «grandezza» nella fascia del velo all'altezza di
  // adesso, e il velo lo raggiunge con un ritardo di 60 ms, come il bianco del foglio di Apple che arriva dopo il foglio.
  // Il ciclo dei fotogrammi gira solo mentre velo e bersaglio sono diversi: a foglio fermo non chiede niente.
  LaunchedEffect(motion, sink) {
    snapshotFlow {
      // Letti sempre, anche prima della prima misura: sono loro a far rivalutare il bersaglio quando il foglio si muove.
      val selected = sink.spec?.selected
      motion.drag
      motion.restDetent
      val stops = motion.stops
      when {
        // Prima della prima misura non c'e' un bersaglio: il disegno usa quello del momento (vedi sotto).
        stops == null -> null
        !motion.detented -> 0f
        else -> {
          val visible = fluidSheetVisibleHeight(motion.position(stops, selected), stops, motion.windowHeightPx)
          fluidSheetLargeness(visible, stops, motion.largePx, FluidSheetOpaqueBand)
        }
      }
    }.collectLatest { target ->
      if (target == null) return@collectLatest
      if (motion.veil < 0f || currentReduced) {
        motion.veil = target
        return@collectLatest
      }
      var last = 0L
      while (abs(motion.veil - target) > 0.002f) {
        withFrameNanos { now ->
          if (last != 0L) motion.veil = fluidSheetVeilStep(motion.veil, target, (now - last) / 1_000_000f)
          last = now
        }
      }
      motion.veil = target
    }
  }

  // M1 (28/11): qui c'erano l'orologio della nitidezza, il fuoco e l'inchiostro del ritorno e la restituzione della
  // sorgente dello zoom (F5B.3). Il foglio sale e scende dal basso: nessun tasto da consumare né da restituire.

  // La scelta dell'app: quando cambia, il foglio ci va con la molla. La prima scelta e' quella in cui si apre.
  LaunchedEffect(sink, motion) {
    var last: FluidSheetDetent? = null
    var first = true
    snapshotFlow { sink.spec?.selected }.collect { wanted ->
      val previous = last
      last = wanted
      if (first) {
        first = false
        return@collect
      }
      val stops = motion.stops ?: return@collect
      val target = stops.indexOf(wanted)
      if (target < 0) return@collect
      if (motion.restDetent == null) {
        val was = stops.indexOf(previous)
        motion.restDetent = stops.detents[if (was >= 0) was else 0]
      }
      if (target != motion.restIndex(stops, wanted)) animateTo(target, 0f)
    }
  }

  val nested = remember(motion, sink) {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Il dito sale: finché il foglio non e' al detent piu' alto sale lui, e la lista resta ferma (iOS:
        // «lo scorrimento del contenuto lo espande»). Il foglio alto quanto il contenuto chiude solo il vuoto lasciato
        // da un trascinamento verso il basso, come prima.
        if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
        val stops = motion.stops ?: return Offset.Zero
        val position = motion.position(stops, sink.spec?.selected)
        val ceiling = if (motion.detented) stops.highest else stops.lowest
        if (position >= ceiling - 0.01f) return Offset.Zero
        grab()
        val used = (-available.y).coerceAtMost(ceiling - position)
        motion.drag += used
        return Offset(0f, -used)
      }

      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Il dito scende e la lista e' in cima: il resto del gesto abbassa il foglio.
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        if (motion.stops == null || held()) return Offset.Zero
        grab()
        motion.drag -= available.y
        return Offset(0f, available.y)
      }

      override suspend fun onPreFling(available: Velocity): Velocity {
        if (motion.drag == 0f && motion.job == null) return Velocity.Zero
        settle(-available.y)
        return available
      }
    }
  }

  Layout(
    // Il pannello sta in fondo allo schermo e le app girano edge-to-edge, quindi la finestra non si
    // ridimensiona da sola: senza questo, la tastiera copre i campi di testo che il pannello contiene.
    // M1b: un foglio pagina no (il visore): sale a tutta altezza anche mentre la tastiera scende, e il suo contenuto la
    // tiene da sé dove serve («Trova» nel testo e nel PDF ha il suo `imePadding`, come nella rotta). Prima si accorciava a
    // ogni fotogramma della tastiera, e con lui tutto il visore si rimisurava.
    modifier = Modifier
      .fillMaxSize()
      .then(if (page) Modifier else Modifier.imePadding())
      .onSizeChanged { size ->
        val corners = displayCornerRadii(view)
        val next = FluidSheetScreen(size.toSize(), max(corners.bottomLeft, corners.bottomRight))
        if (next != screen) screen = next
      },
    content = {
      val pageSheet = motion.pageLook
      // F8.27: il velo della pagina sotto un foglio pagina segue quanto il foglio è in scena (la salita, il dito, l'uscita).
      // R6-C3b (review R6 W3, Opus 3; scelta di Alessio del 30/11, 6:30): anche sotto gli altri fogli il velo segue il dito
      // che tira giù il foglio oltre il detent più basso: si schiarisce mentre il foglio scende, torna se il dito lo riporta
      // su, e all'uscita parte da lì (la molla dell'host lo moltiplica fino a zero, senza salti). Fino alla R6-C3b la pagina
      // restava scura al 23% finché il dito non lasciava, e si schiariva solo con la molla dell'uscita.
      SideEffect {
        sheetBackground.travel = if (!pageSheet) null else ({
          val stops = motion.stops
          val sunk = if (stops != null) fluidSheetSinkPx(motion.position(stops, sink.spec?.selected), stops) else 0f
          // La parte in scena, con la stessa traslazione del foglio qui sotto: la corsa per il resto lasciato dal dito.
          (fluidPageSheetTravel(slide()) * (1f - sunk / max(1f, motion.largePx))).coerceIn(0f, 1f)
        })
        // Il velo dei fogli e lo scrim di vetro dei fogli alti quanto il contenuto: l'host lo moltiplica per la presenza.
        sheetBackground.finger = if (pageSheet) null else ({
          val stops = motion.stops
          if (stops == null) 1f else {
            fluidSheetFingerVeil(fluidSheetSinkPx(motion.position(stops, sink.spec?.selected), stops), stops.lowest)
          }
        })
      }
      val sharedMaterial = motion.detentedLook && !pageSheet
      // Read the same value in the glass painter and in content that needs to adapt its ink.
      fun paintedVeil(height: Float): Float {
        val stops = motion.stops
        // Letto sempre: `stops` non è uno stato, e chi osserva il velo (l'inchiostro) deve sapere quando arriva.
        val veil = motion.veil
        return when {
          !sharedMaterial || stops == null -> 0f
          veil < 0f -> fluidSheetLargeness(height, stops, motion.largePx, FluidSheetOpaqueBand)
          else -> veil
        }
      }
      val pageVeil = remember(motion, sharedMaterial, pageInk, slide) {
        FluidSheetPageVeil(pageInk, alpha = { paintedVeil(motion.panelBounds.height) }, enlargement = {
          val stops = motion.stops
          if (stops == null || stops.highest <= stops.lowest) 0f else {
            val position = motion.position(stops, sink.spec?.selected)
            ((position - stops.lowest) / (stops.highest - stops.lowest)).coerceIn(0f, 1f)
          }
        })
      }
      // E-179: a tutta altezza il testo sta su questa pagina, non sul vetro che lei copre.
      if (sheetInk.cover !== pageVeil) sheetInk.cover = pageVeil
      Box(
        propagateMinConstraints = true,
        modifier = Modifier
          .nestedScroll(nested)
          .draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { delta -> dragBy(delta) },
            // F8.27: un foglio pagina che il contenuto tiene non prende il dito (lo lascia al pannello info).
            enabled = !held(),
            startDragImmediately = motion.detented && motion.job != null,
            onDragStarted = { grab() },
            onDragStopped = { velocity -> settle(-velocity) },
          )
          // Il chiarore del dito: si accende al contatto e si spegne al rilascio, ovunque sul foglio, senza prendere
          // il gesto a nessuno (passaggio iniziale, niente consumato).
          .pointerInput(motion) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              motion.touch = down.position
              scope.launch {
                if (currentReduced) motion.glow.snapTo(1f) else motion.glow.animateTo(1f, FluidMotion.GlowPress)
              }
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change != null && change.pressed) motion.touch = change.position
                if (event.changes.none { it.pressed }) break
              }
              scope.launch {
                if (currentReduced) motion.glow.snapTo(0f) else motion.glow.animateTo(0f, FluidMotion.GlowPress)
              }
            }
          }
          .graphicsLayer {
            val spec = sink.spec
            val stops = motion.stops
            val travelled = slide().coerceIn(0f, 1f)
            // Sotto il detent piu' basso il foglio scende intero, in pixel del dito.
            val sinkPx = if (stops != null) fluidSheetSinkPx(motion.position(stops, spec?.selected), stops) else 0f
            // M1 (28/11): sempre dal basso, qualunque tasto apra il foglio (lo zoom dalla sorgente di F5B.3 è tolto).
            if (spec?.transition == FluidSheetTransition.CrossFade) {
              // Entra al suo posto, in dissolvenza (iOS 27 `.crossFade`): la molla del foglio letta come opacita'.
              translationY = sinkPx
              alpha = fluidSheetCrossFadeAlpha(slide()) * sideGate.value
            } else {
              // Below the screen at 0, home at 1, and the drag is added on top in raw pixels so it
              // tracks the finger exactly rather than through an eased curve. F8.27: a page sheet lands softly.
              val course = if (pageSheet) fluidPageSheetTravel(slide()) else travelled
              translationY = when {
                reducedMotion -> sinkPx
                // F8.27: il foglio pagina esce da dove l'ha lasciato il dito (la corsa dell'host va da lì al fondo).
                pageSheet -> fluidPageSheetTranslation(sinkPx, size.height, course)
                else -> size.height * (1f - course) + sinkPx
              }
              // The alpha only covers the last sliver of the exit; the travel is the animation.
              // M1b (R5, `review/R5/w2/opus.md` 8): un foglio pagina sale opaco, come il foglio di Apple (opacità piena dal
              // primo fotogramma). Con l'opacità a un quarto della corsa e `ModulateAlpha` qui sotto, il fondo nero del
              // foglio e quello del visore sfumavano ognuno per conto suo e si sommavano: nei primi 1–2 fotogrammi della
              // salita la striscia in cima era più scura (175 → 130 in chiaro) e la X e il nome più tenui (242 → 163).
              // L'uscita sfuma come prima nell'ultimo quarto.
              // Il foglio pieno resta leggibile finché è in scena. Lo nasconde la traslazione.
              alpha = if ((pageSheet && currentVisible) || (!pageSheet && backdrop == null && travelled > 0f)) {
                1f
              } else {
                (travelled * 4f).coerceIn(0f, 1f)
              }
              // M1c3: finché il foglio che entra non ha il suo lato, non si vede (vedi `sideGate`).
              alpha *= sideGate.value
            }
            // F8.27b: un foglio pagina è grande quanto lo schermo. Con l'opacità sotto 1 (il primo quarto della salita,
            // l'ultimo dell'uscita) Android lo disegnava in uno strato suo, intero (1080 × 2245 sul Tab S9): allocato e
            // riempito con tutto il visore, anche la parte ancora sotto lo schermo, nei primi fotogrammi della salita
            // (17–22 ms di RenderThread). Qui l'opacità passa a ogni disegno: si disegna solo la striscia in scena.
            if (pageSheet) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            val retreat = 1f - backProgress() * 0.06f
            scaleX = retreat
            scaleY = retreat
            transformOrigin = TransformOrigin(0.5f, 1f)
          }
          .then(
            if (sharedMaterial || pageSheet) Modifier
            else sheetBaseMaterial(capturedBackdrop, sheetFill, sheetGlass, sheetInk, sheetTint, shape, motion, opaqueColor),
          )
          .semantics {
            paneTitle?.let { this.paneTitle = it }
            isTraversalGroup = true
          },
      ) {
        if (sharedMaterial) {
          // Il pannello e i vetri al suo interno leggono la stessa immagine, compreso il velo.
          // La registrazione è sotto la colonna: testo e controlli non possono campionare se stessi.
          Box(
            Modifier.matchParentSize()
              .glassMaterialSource(sheetGlass)
              .then(sheetBaseMaterial(scene?.backdrop ?: capturedBackdrop, sheetFill, null, sheetInk, sheetTint, shape, motion, opaqueColor))
              .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                onDrawBehind {
                  val veil = paintedVeil(size.height)
                  if (veil > 0f) drawOutline(outline, pageInk.copy(alpha = veil))
                }
              },
          )
        }
        Column(
          Modifier
            .then(if (sharedMaterial) Modifier.glassContainer(sheetGlass) else Modifier)
            // F7.35: un tasto premuto e trascinato in cima al foglio resta dentro la sua forma.
            .fluidPressClip(shape)
            .fluidClip(shape)
            .drawWithCache {
              onDrawBehind {
                val glow = if (backdrop != null) motion.glow.value.coerceIn(0f, 1f) else 0f
                val touch = motion.touch
                if (motion.detented && !pageSheet && glow > 0.001f && touch.isSpecified) {
                  val sinkPx = motion.stops?.let { fluidSheetSinkPx(motion.position(it, sink.spec?.selected), it) } ?: 0f
                  drawRect(Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = glowAlpha * glow), Color.Transparent),
                    center = Offset(touch.x, touch.y - sinkPx),
                    radius = size.width * 0.75f,
                  ))
                }
              }
            }
            // M1 (28/11): qui lo zoom di F5B.3 misurava il contenuto alla misura d'arrivo dentro la sagoma che cresceva, e
            // lo sfocava e spegneva al ritorno nel tasto. Il foglio sale dal basso intero: resta lo strato del contenuto,
            // senza effetti, per la diagnostica di F8.10.
            .graphicsLayer {
              // F8.10, diagnostica: i valori che lo strato del contenuto ha davvero adesso (la «x» rimasta sfocata).
              GlassFrameDiagnostics.event("sheetLayer", motion) {
                "ink=$alpha effect=${renderEffect != null}"
              }
              if (GlassStateDump.active) {
                // Letto qui e nel contenuto: la prova `foglio` rifà le proprietà dello strato e il suo contenuto.
                GlassStateDump.readSheetTick()
                motion.dumpLayer.applied("ink=$alpha effect=${renderEffect != null}")
              }
            }
            // F8.10, diagnostica: quando il contenuto dello strato si registra di nuovo. Solo col log acceso, o nella
            // fotografia a riposo di un'app debuggable.
            .then(if (GlassFrameDiagnostics.enabled) Modifier.glassFrameMarker("sheet.content") else Modifier)
            .then(
              if (GlassStateDump.active) {
                Modifier.drawWithContent {
                  GlassStateDump.readSheetTick()
                  motion.dumpLayer.recorded()
                  drawContent()
                }
              } else {
                Modifier
              },
            ),
        ) {
          // Davanti alla tab bar in alto della navigazione adattiva: la sua fascia qui non conta (F6B.12). Il velo della
          // pagina passa ai contenuti per l'inchiostro del pannello info (F6C.9).
          CompositionLocalProvider(
            LocalFluidSheetSink provides sink,
            LocalFluidSheetPageVeil provides pageVeil,
            LocalFluidSheetWidthSlack provides motion.widthSlack,
            LocalFluidTopChromeBand provides 0.dp,
            // M1c2: la misura del foglio è del suo vetro; un vetro nel contenuto o un foglio aperto dentro no.
            dev.antigravity.fluidengine.ui.glass.field.LocalGlassProbeShared provides null,
          ) {
            // La maniglia: c'e' sempre (lo spazio in cima e' lo stesso di prima); un foglio che non la vuole la nasconde
            // in disegno. Toccata, passa al detent successivo. F8.27: un foglio pagina non ha né la maniglia né il suo spazio.
            if (!pageSheet) FluidGrabber(
              modifier = Modifier
                .graphicsLayer { alpha = if (sink.spec?.dragIndicator == false) 0f else 1f }
                .pointerInput(motion, sink) { detectTapGestures { cycle() } },
            )
            if (backdrop != null && !pageSheet) {
              // Come nel pop-up: il canvas del contenuto e' il foglio, e il vetro che ci sta sopra e'
              // vetro impilato (`LocalFluidCanvasIsGlass`), non una card su una pagina.
              CompositionLocalProvider(
                LocalFluidCanvasBackdrop provides sheetGlass,
                LocalFluidCanvasIsGlass provides true,
              ) {
                GlassInkContent(sheetInk, LocalContentColor.current) {
                  content()
                  footer?.invoke(this)
                }
              }
            } else if (!pageSheet) {
              CompositionLocalProvider(LocalContentColor provides opaqueInk) {
                content()
                footer?.invoke(this)
              }
            } else {
              content()
              footer?.invoke(this)
            }
          }
        }
      }
      if (scene != null) Box(Modifier.fillMaxSize().then(scene.source))
      // M1c2: la sonda ferma, al posto d'arrivo (lo posa il layout qui sotto), sullo stesso fondale del vetro del foglio.
      if (sheetProbe != null && backdrop != null && sheetProbeLive) {
        val birth = remember(backdrop.backdrop) { FluidSheetBirthBackdrop(backdrop.backdrop) }
        Box(Modifier.layoutId(FluidSheetProbeId).glassProbe(birth, sheetProbe))
      }
    },
  ) { measurables, constraints ->
    // `density` qui fuori e' l'oggetto di composizione: nel layout serve il numero dello scope.
    val scale = this.density
    val windowWidth = constraints.maxWidth.toFloat()
    val windowHeight = constraints.maxHeight.toFloat()
    val spec = sink.spec
    val topInset = statusBars.getTop(this).toFloat()
    val large = fluidSheetLargeHeightPx(windowHeight, topInset, scale)
    val maxWidth = FluidSheetMaxWidth.toPx()
    motion.largePx = large
    motion.windowHeightPx = windowHeight
    // M1c2: la sonda ferma si posa con la misura e al posto del pannello a riposo; non è il pannello né la scena.
    val probe = measurables.firstOrNull { it.layoutId == FluidSheetProbeId }
    val parts = if (probe == null) measurables else measurables.filter { it !== probe }
    val panel = parts.first()
    val source = parts.getOrNull(1)?.measure(constraints)
    if (spec != null) {
      // I detent di un FluidGlassSheet: il pannello e' alto quanto la sua altezza visibile, il contenuto con lui.
      val key = Triple(spec.detents, windowHeight, topInset)
      val stops = motion.stops.takeIf { motion.stopsKey == key && motion.detented }
        ?: fluidSheetStops(spec.detents, windowHeight, topInset, scale).also {
          motion.stops = it
          motion.stopsKey = key
        }
      motion.detented = true
      if (!motion.detentedLook) motion.detentedLook = true
      if (motion.pageLook != spec.page) motion.pageLook = spec.page
      // M1b: il detent di prima della ricreazione, una volta sola, prima di leggere la posizione. R6-C3: se l'app ne
      // sceglie un altro, il foglio glielo dice (l'effetto di `restoredNotice`).
      restMemory.restore(stops)?.let { restored -> if (restored != spec.selected) motion.restoredNotice = restored }
      val position = motion.position(stops, spec.selected)
      // La soglia di `undimmedUpTo`: il tocco e il fuoco cambiano di colpo alla quota, il velo cresce con la strada fino al
      // detent sopra (F5B, giro di correzione). Senza un detent sopra la pagina resta attiva e chiara a ogni altezza.
      val backgroundLimit = spec.undimmedUpTo?.let { fluidSheetDetentHeightPx(it, windowHeight, large, scale) }
      val dimCeiling = backgroundLimit?.let { fluidSheetDimCeilingPx(stops, it) }
      sheetBackground.undimmed = fluidSheetIsUndimmed(position, backgroundLimit) || (backgroundLimit != null && dimCeiling == null)
      sheetBackground.dim = fluidSheetDim(position, backgroundLimit, dimCeiling)
      val visible = fluidSheetVisibleHeight(position, stops, windowHeight)
      val largeness = fluidSheetLargeness(visible, stops, large)
      val inset = if (spec.edgeToEdge || spec.page) 0f else fluidSheetInsetPx(largeness, scale)
      // F8.27: un foglio pagina è a tutta larghezza anche sul tablet (il visore «a tutto schermo» di Alessio).
      val width = (if (spec.page) windowWidth else min(windowWidth - 2f * inset, maxWidth)).coerceAtLeast(0f).roundToInt()
      val height = visible.roundToInt().coerceAtLeast(0)
      val left = ((windowWidth - width) / 2f).roundToInt()
      val top = (windowHeight - inset).roundToInt() - height
      // M1 (28/11): sempre dal basso. Il pannello sta al suo detent; la salita, l'uscita e il dito sono la traslazione del
      // suo strato (sopra). Prima, con una sorgente (F5B.3), qui il vetro prendeva la sagoma che cresceva dal tasto.
      motion.panelBounds = Rect(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat())
      // R6-C1b: quanto manca alla larghezza di cima (il rientro dei detent parziali), prima di misurare il contenuto.
      motion.widthSlack.px = if (spec.page) 0 else (min(windowWidth, maxWidth).roundToInt() - width).coerceAtLeast(0)
      val placeable = panel.measure(Constraints.fixed(width, height))
      val probed = probe?.measure(Constraints.fixed(width, height))
      layout(constraints.maxWidth, constraints.maxHeight) {
        source?.place(0, 0)
        placeable.place(left, top)
        probed?.place(left, top)
      }
    } else {
      // Il foglio di sempre, alto quanto il suo contenuto: com'era (piano, F5B-d), a filo dei lati fino a 620 dp e del
      // fondo, al più 640 dp. Un rientro qui stringerebbe il contenuto delle app di 10 dp: il pannello della matrice
      // della galleria, che non scorre, andava a capo e perdeva il tasto in fondo sotto il tetto (sessioni/f5b-2).
      val width = min(windowWidth, maxWidth).coerceAtLeast(0f).roundToInt()
      val cap = min(FluidSheetMaxHeight.toPx(), windowHeight).roundToInt().coerceAtLeast(0)
      motion.widthSlack.px = 0
      val placeable = panel.measure(Constraints(minWidth = width, maxWidth = width, minHeight = 0, maxHeight = cap))
      motion.stops = FluidSheetStops(FluidSheetContentDetents, floatArrayOf(placeable.height.toFloat()))
      motion.stopsKey = null
      motion.detented = false
      sheetBackground.undimmed = false
      sheetBackground.dim = 1f
      if (motion.detentedLook) motion.detentedLook = false
      val probed = probe?.measure(Constraints.fixed(placeable.width, placeable.height))
      layout(constraints.maxWidth, constraints.maxHeight) {
        source?.place(0, 0)
        val x = ((windowWidth - placeable.width) / 2f).roundToInt()
        val y = windowHeight.roundToInt() - placeable.height
        placeable.place(x, y)
        probed?.place(x, y)
      }
    }
  }
}

internal class FluidSheetScene(val backdrop: GlassBackdropState, val source: Modifier)

/** Pagina e scrim si rasterizzano alla misura della finestra, anche quando il foglio cambia altezza.
 * La lastra legge così la porzione corrente di una texture stabile, mantenendo posizione e ottica del vetro.
 */
@Composable
internal fun rememberSheetScene(input: GlassBackdropState): FluidSheetScene {
  var origin by remember { mutableStateOf<LayoutCoordinates?>(null) }
  val texture = rememberGraphicsLayer()
  // AA-1. La scena non cambia quando un foglio sotto finisce di uscire: la disegna l'ingresso di adesso, nella stessa
  // texture. Una scena nuova farebbe ripartire il vetro da capo, e per un fotogramma il foglio avrebbe un altro colore.
  val current = rememberUpdatedState(input)
  val scene = rememberLayerBackdrop(texture) {
    val density = this
    with(current.value.backdrop) { drawBackdrop(density, origin, null) }
  }
  // Il vetro conta come lettore delle parti che vede la prima volta: se ne arriva una nuova deve rileggerle.
  val parts = remember { arrayOf(input.backdrop.stackedBackdrops) }
  val now = input.backdrop.stackedBackdrops
  if (!parts[0].containsAll(now)) parts[0] = now
  return remember(parts[0], input.blurRadius, scene) {
    scene.onDemand = true
    texture.compositingStrategy = CompositingStrategy.Offscreen
    val image = object : Backdrop by scene {
      // Le sonde e il prestito della pagina devono continuare a vedere le sorgenti originali.
      override val layerSources get() = current.value.backdrop.layerSources
      override fun forEachPart(block: (Backdrop) -> Unit) {
        block(scene)
        current.value.backdrop.forEachPart(block)
      }
      override fun isReadyToSample() = scene.isReadyToSample() && current.value.backdrop.isReadyToSample()
    }
    FluidSheetScene(
      GlassBackdropState(image, null, input.blurRadius),
      Modifier.graphicsLayer().onGloballyPositioned { origin = it }.layerBackdrop(scene),
    )
  }
}

@Composable
private fun sheetBaseMaterial(
  backdrop: GlassBackdropState?,
  sheetFill: GlassBackdropState?,
  exports: GlassBackdropState?,
  ink: GlassInk,
  tint: GlassTint,
  shape: Shape,
  motion: FluidSheetMotion,
  opaqueColor: Color,
): Modifier = if (backdrop != null) {
  Modifier.glassSurfaceInked(
    ink = ink,
    state = backdrop,
    tint = tint,
    shape = shape,
    role = GlassRole.Modal,
    optics = GlassDefaults.panelOptics(),
    pressed = { if (motion.detented) motion.glow.value.coerceIn(0f, 1f) else 0f },
    exports = exports,
  )
} else {
  val hairline = GlassDefaults.modalTint().hairline
  Modifier
    .glassOpaquePanel(sheetFill?.layerBackdrop, opaqueColor, shape)
    .then(if (sheetFill != null) Modifier.glassContainer(sheetFill) else Modifier)
    // drawOutline sul Path evita il bitmap pieno a ogni pixel di resize di Modifier.border su Outline.Generic.
    .drawWithCache {
      val outline = shape.createOutline(size, layoutDirection, this)
      val stroke = Stroke(width = 1f)
      onDrawWithContent {
        drawContent()
        drawOutline(outline, hairline, style = stroke)
      }
    }
}

/**
 * Il colore del testo su un fondo qualunque: il ruolo «on» del tema se il fondo e' un ruolo del tema,
 * altrimenti nero o bianco secondo la luminanza (3.0.1, per `FluidGlassModalPortal(pageColor)`).
 */
@Composable
internal fun fluidContentColorOn(background: Color): Color =
  MaterialTheme.colorScheme.contentColorFor(background).takeOrElse {
    if (background.luminance() > 0.5f) Color.Black.copy(alpha = 0.87f) else Color.White
  }

/**
 * La barra in cima a una pagina intera: il titolo nel mezzo, la chiusura a destra.
 *
 * La chiusura e' un **tasto di vetro** ([FluidGlassIconButton], la croce al centro), come ogni altro
 * tasto di una barra: la pagina intera e' opaca di proposito, ma i comandi che le stanno sopra sono
 * della stessa famiglia di quelli di ogni barra dell'app, e un cerchio dipinto accanto a un tasto di
 * vetro e' la differenza che si legge. Sotto API 31 non c'e' un vetro da attraversare e resta il
 * cerchio pieno con la croce di prima, lo stesso segno del tasto che svuota un campo.
 */
@Composable
private fun FluidFullScreenHeader(title: String?, onDismiss: () -> Unit) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(FluidScreenDefaults.ControlRowHeight)
      // 4.0 (F1A.11): il vetro della croce sta a 16 dp dal bordo come ogni tasto di barra ([FluidMetrics.ScreenEdgeMargin]);
      // prima il riquadro da 48 stava a 8 e il vetro a 10. [FluidBarEdgeInset] e' il margine del riquadro, non del vetro.
      .padding(horizontal = FluidBarEdgeInset),
  ) {
    if (title != null) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        // Il colore della pagina (3.0.1): `onSurface` di serie, il chiaro su un fondo scuro dell'app.
        color = LocalContentColor.current,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier
          .align(Alignment.Center)
          // Il titolo non entra nel riquadro del tasto (48 dp, [FluidMetrics.TouchTarget]) e il margine e' simmetrico.
          .padding(horizontal = FluidMetrics.TouchTarget),
      )
    }
    FluidFullScreenCloseButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd))
  }
}

@Composable
private fun FluidFullScreenCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  // Il nome per TalkBack viene dalle parole dell'app (3.0.1): era «Chiudi» scritto qui.
  val closeLabel = LocalFluidLabels.current.close
  if (isRenderEffectSupported()) {
    // Il tasto tondo di vetro delle barre: pressione di LibrePods, luce del dito, `Tap`. Il fondale e'
    // quello che c'e' in scope, e su una pagina opaca e' vuoto — il tasto tiene il bordo, l'ombra e la
    // risposta al dito, e niente da piegare, come ogni tasto di vetro su una pagina piatta.
    FluidGlassIconButton(
      onClick = onClick,
      modifier = modifier,
    ) {
      // A inchiostro pieno dalla 4.0 (era all'80%): le icone dei tasti di vetro sono nell'inchiostro del testo (R6).
      FluidIcon(
        imageVector = FluidIcons.Close,
        contentDescription = closeLabel,
        size = FluidFullScreenCloseGlyph,
      )
    }
    return
  }
  val fill = LocalContentColor.current.copy(alpha = 0.10f)
  val glyph = LocalContentColor.current.copy(alpha = 0.70f)
  Box(
    modifier = modifier
      .size(FluidFullScreenCloseTouchTarget)
      .fluidPressable(onClick = onClick, role = Role.Button, feedback = FluidPressFeedback.ExpandRound)
      .semantics { contentDescription = closeLabel },
    contentAlignment = Alignment.Center,
  ) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(FluidFullScreenCloseSize)) {
      val radius = size.minDimension / 2f
      drawCircle(color = fill, radius = radius)
      val arm = radius * 0.36f
      val stroke = radius * 0.14f
      listOf(
        Offset(-arm, -arm) to Offset(arm, arm),
        Offset(-arm, arm) to Offset(arm, -arm),
      ).forEach { (from, to) ->
        drawLine(color = glyph, start = center + from, end = center + to, strokeWidth = stroke, cap = StrokeCap.Round)
      }
    }
  }
}

/** Il tetto del foglio alto quanto il suo contenuto (sotto c'e' anche l'altezza di `FluidSheetDetent.Large`). */
private val FluidSheetMaxHeight = 640.dp

/** Oltre questa larghezza un foglio non si stira: resta in mezzo, largo quanto un pop-up. */
private val FluidSheetMaxWidth = 620.dp

/** Da questa larghezza in su una pagina intera si stacca dai bordi invece di stare a filo. */
private val FluidFullScreenDetachWidth = 600.dp
private val FluidFullScreenDetachedMargin = 24.dp
private val FluidFullScreenCloseSize = 30.dp
private val FluidFullScreenCloseTouchTarget = 44.dp

/**
 * La croce dentro il tasto di vetro: 0,6 del lato della lente (44 dp), come ogni icona di un tasto tondo, cioe'
 * 26 dp dalla 4.0 (era la meta', 20: R6).
 */
private val FluidFullScreenCloseGlyph = FluidMetrics.BarIconSize
