/*
 * engine-map (4.0, F8.26): il disegno della mappa, per le prove sul computer e per la galleria senza rete, coi gesti
 * del dito (trascinare, lanciare, pizzicare, ruotare, doppio tocco). Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import dev.antigravity.fluidengine.diagnostics.FluidLogFailure
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * I colori del disegno, chiaro e scuro: quelli di Liberty e Dark di OpenFreeMap, campionati dallo stile il 26/11/2026,
 * perche' passando dal disegno alla mappa vera il colore non salti.
 */
@Immutable
data class FluidSketchPalette(
  val land: Color,
  val water: Color,
  val park: Color,
  val road: Color,
  val minorRoad: Color,
) {
  companion object {
    val Light = FluidSketchPalette(Color(0xFFF8F4F0), Color(0xFFA0C8F0), Color(0xFFD8E8C8), Color(0xFFFFFFFF), Color(0xFFEDE7E0))
    val Dark = FluidSketchPalette(Color(0xFF1F2430), Color(0xFF16263A), Color(0xFF223326), Color(0xFF3A4252), Color(0xFF2B313D))
  }
}

/**
 * La mappa disegnata dall'engine: terra, acqua, parchi e strade **inventati** (una griglia con le celle scelte da un
 * numero fisso), ma fermi sul luogo, cosi' che trascinare, pizzicare e ruotare si vedano e si misurino. Niente rete e
 * niente librerie native: e' il motore delle prove sul computer (MapLibre non si disegna in Robolectric), della galleria
 * senza rete e dell'anteprima di una mappa.
 *
 * I gesti sono quelli di Mappe e di MapLibre: un dito trascina (e lancia, con l'attrito di [FlingFriction]), due dita
 * pizzicano e ruotano attorno al punto fra le dita, il doppio tocco avvicina di un passo attorno al tocco. Niente blur
 * su niente di cio' che muove il dito.
 */
class FluidSketchMapEngine(
  private val palette: (dark: Boolean) -> FluidSketchPalette = { if (it) FluidSketchPalette.Dark else FluidSketchPalette.Light },
) : FluidMapEngine {
  override val glassSamplesMap: Boolean get() = true

  /**
   * FW-02 · Gli strati raster dell'ultima mappa composta con questo motore, per le prove: quali sono montati e in che
   * ordine nello stile ([FluidMapRasterStats.stack], con [BaseLayer] e [LabelsLayer] al posto degli strati dello stile),
   * quante volte lo stile e' arrivato e ha ricevuto tutti gli strati, quanti cambi sono stati fatti sul posto, quanti
   * strati rifatti, spostati o tolti. Il disegno non scarica le tessere e non le disegna: tiene i conti come li terrebbe
   * MapLibre (`FluidMapLibreEngine` usa lo stesso allineamento), in modo deterministico, alla composizione. Si legge dal
   * thread principale.
   */
  @Volatile
  var rasters: FluidMapRasterStats = FluidMapRasterStats()
    private set

  private val styleFailureListeners = ArrayList<(String) -> Boolean>()
  private val tileFailureListeners = ArrayList<(String) -> Boolean>()
  private val tileEventListeners = ArrayList<(FluidMapTileEvent) -> Boolean>()

  /**
   * FW-02 · Fa come uno stile che non arriva: ogni mappa composta adesso con questo motore chiama il suo
   * `onStyleLoadFailed` con [reason], **una volta per caricamento dello stile**, come MapLibre (che ritenta e ripete il
   * fallimento): una seconda chiamata prima di un cambio di stile o di tema non arriva all'app. Vero se almeno una mappa
   * l'ha preso come fallimento nuovo. Dal thread principale (in una prova Compose:
   * `compose.runOnIdle { engine.failStyleLoad("…") }`).
   */
  fun failStyleLoad(reason: String): Boolean {
    var told = false
    for (listener in styleFailureListeners.toList()) if (listener(reason)) told = true
    return told
  }

  /**
   * R37 · FW-15 · Fa come una tessera che non arriva, come la dice MapLibre (`TileOperation.Error`): di uno strato raster
   * dell'app ([rasterLayerId], [FluidMapLoadFailureKind.RasterLayer]) o della mappa (null, [FluidMapLoadFailureKind.Tile]).
   * Ogni mappa composta adesso con questo motore la dice al suo `onLoadFailed` (la superficie di R37) **una volta per
   * sorgente** finche' lo stile non cambia, come MapLibre; uno strato che non e' nella lista non si dice, e la superficie
   * di R36 col testo non la sente mai. Vero se almeno una mappa l'ha detta all'app. Dal thread principale.
   */
  fun failTileLoad(rasterLayerId: String? = null): Boolean {
    val sourceId = rasterLayerId?.let { FluidMapRasterPrefix + it } ?: BaseLayer
    var told = false
    for (listener in tileFailureListeners.toList()) if (listener(sourceId)) told = true
    return told
  }

  /**
   * R38 · FW-18 · Simula un evento di tessera ([kind]) per uno strato raster dell'app ([rasterLayerId]) o per la mappa
   * (null): lo consegna a `onTileEvent`, e se [kind] e' `Error` o un caricamento riuscito (`LoadedFromNetwork`,
   * `LoadedFromCache`, `ParseFinished`) aggiorna anche la porta degli errori/recupero (`onLoadFailed` / `onLoadRecovered`).
   * Vero se almeno una superficie ha ricevuto l'evento o un cambio di stato. Dal thread principale.
   */
  fun emitTileEvent(
    kind: FluidMapTileEventKind,
    rasterLayerId: String? = null,
    zoom: Int = 0,
    x: Int = 0,
    y: Int = 0,
  ): Boolean {
    val sourceId = rasterLayerId?.let { FluidMapRasterPrefix + it } ?: BaseLayer
    val event = FluidMapTileEvent(kind, sourceId, rasterLayerId, zoom, x, y)
    var delivered = false
    for (listener in tileEventListeners.toList()) if (listener(event)) delivered = true
    return delivered
  }

  /**
   * R38 · FW-18 · Scorciatoia di prova: simula una tessera caricata dalla rete ([FluidMapTileEventKind.LoadedFromNetwork])
   * per [rasterLayerId] (o per la mappa se null), facendo scattare `onLoadRecovered` se la sorgente era in errore.
   */
  fun succeedTileLoad(rasterLayerId: String? = null): Boolean =
    emitTileEvent(FluidMapTileEventKind.LoadedFromNetwork, rasterLayerId)

  @Composable
  override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) {
    Surface(state, style, dark, modifier, emptyList(), null)
  }

  /** FW-02 · Lo stile finto di una superficie: la sessione degli strati e la chiave dello stile caricato. */
  private inner class SketchStyleHolder {
    val session = FluidMapStyleSession<FluidSketchRasterStyle>(targetFor = { it }, isLoaded = { true }, onError = { rasterFailed(it) })
    var key: Pair<FluidMapStyle, Boolean>? = null
    val tiles = FluidMapTileFailureGate()
    var styleHadFailure = false
  }

  /**
   * FW-02 · Il disegno con gli strati raster: li tiene allineati su uno stile finto ([BaseLayer] e [LabelsLayer]) con la
   * stessa sessione di MapLibre, uno stile nuovo a ogni cambio dello stile **intero** (anche lo stesso id con un altro
   * indirizzo) o del tema, e scrive i conti in [rasters]. Un [FluidMapState] nuovo tiene lo stile e i suoi strati.
   * [failStyleLoad] chiama [onStyleLoadFailed] una volta per caricamento.
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onStyleLoadFailed: ((String) -> Unit)?,
  ) {
    SketchSurface(state, style, dark, modifier, rasterLayers, onStyleLoadFailed, null, null, null, null)
  }

  /**
   * R37 · FW-15 · Il disegno col motivo tipato ([failStyleLoad] e [failTileLoad] lo fanno arrivare a [onLoadFailed]) e
   * con la pressione lunga: il dito fermo oltre il tempo della pressione lunga del sistema dice il punto sotto di lui a
   * [onMapLongClick], e lasciato non fa anche un tocco. Senza [onMapLongClick] il dito fermo resta un tocco, come prima.
   * Con [FluidMapState.rotateGesturesEnabled] falso due dita non girano la mappa.
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
  ) {
    SketchSurface(state, style, dark, modifier, rasterLayers, null, onLoadFailed, onMapLongClick, null, null)
  }

  /**
   * R38 · FW-18 · Il disegno con eventi di tessera ([onTileEvent]), recupero dopo errore ([onLoadRecovered]), motivo
   * tipato ([onLoadFailed]) e pressione lunga ([onMapLongClick]). Scrive da se' `sizePx`, `density`, `reducedMotion` e
   * `renderCount` su [state] anche quando e' usato senza [FluidMap].
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
    onTileEvent: ((FluidMapTileEvent) -> Unit)?,
    onLoadRecovered: ((FluidMapLoadRecovery) -> Unit)?,
  ) {
    SketchSurface(state, style, dark, modifier, rasterLayers, null, onLoadFailed, onMapLongClick, onTileEvent, onLoadRecovered)
  }

  @Composable
  internal fun SketchSurface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onStyleLoadFailed: ((String) -> Unit)?,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
    onTileEvent: ((FluidMapTileEvent) -> Unit)?,
    onLoadRecovered: ((FluidMapLoadRecovery) -> Unit)?,
  ) {
    val density = LocalDensity.current.density
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    var lastSize by remember { mutableStateOf(IntSize.Zero) }
    SideEffect {
      state.reducedMotion = reduced
      if (lastSize != IntSize.Zero) state.reportViewport(lastSize, density) else state.density = density
    }
    val holder = remember { SketchStyleHolder() }
    val styleFailed = rememberUpdatedState(onStyleLoadFailed)
    val loadFailed = rememberUpdatedState(onLoadFailed)
    val longClick = rememberUpdatedState(onMapLongClick)
    val tileEvent = rememberUpdatedState(onTileEvent)
    val loadRecovered = rememberUpdatedState(onLoadRecovered)
    DisposableEffect(this) {
      val listener: (String) -> Boolean = { reason ->
        holder.session.styleFailed().also { fresh ->
          if (fresh) {
            holder.styleHadFailure = true
            styleFailed.value?.invoke(reason)
            loadFailed.value?.invoke(FluidMapLoadFailure(FluidMapLoadFailureKind.Style, fluidMapLoadFailureMessage(reason)))
          }
        }
      }
      val tiles: (String) -> Boolean = { sourceId ->
        val rasterId = fluidMapRasterIdFromSource(sourceId)
        tileEvent.value?.invoke(FluidMapTileEvent(FluidMapTileEventKind.Error, sourceId, rasterId))
        val failure = if (loadFailed.value != null || loadRecovered.value != null) {
          holder.tiles.failed(sourceId, holder.session.layers)
        } else {
          null
        }
        if (failure != null) loadFailed.value?.invoke(failure)
        failure != null
      }
      val events: (FluidMapTileEvent) -> Boolean = { event ->
        var hit = false
        tileEvent.value?.let {
          it(event)
          hit = true
        }
        when (event.kind) {
          FluidMapTileEventKind.Error -> {
            if (loadFailed.value != null || loadRecovered.value != null) {
              val failure = holder.tiles.failed(event.sourceId, holder.session.layers)
              if (failure != null) {
                loadFailed.value?.invoke(failure)
                hit = true
              }
            }
          }
          FluidMapTileEventKind.LoadedFromNetwork,
          FluidMapTileEventKind.LoadedFromCache,
          FluidMapTileEventKind.ParseFinished -> {
            val recovery = holder.tiles.succeeded(event.sourceId, holder.session.layers)
            if (recovery != null) {
              loadRecovered.value?.invoke(recovery)
              hit = true
            }
          }
          else -> Unit
        }
        hit
      }
      styleFailureListeners += listener
      tileFailureListeners += tiles
      tileEventListeners += events
      onDispose {
        styleFailureListeners -= listener
        tileFailureListeners -= tiles
        tileEventListeners -= events
        holder.tiles.reset()
        holder.styleHadFailure = false
      }
    }
    SideEffect {
      val session = holder.session
      val key = style to dark
      val reload = holder.key != key
      // Lo stile nuovo parte prima della lista, cosi' arriva gia' con la lista di adesso (niente lavoro doppio).
      if (reload) {
        session.styleRequested()
        holder.tiles.styleRequested()
      }
      session.setLayers(rasterLayers)
      holder.tiles.syncLayers(rasterLayers)
      if (reload) {
        holder.key = key
        session.styleLoaded(FluidSketchRasterStyle())
        if (holder.styleHadFailure) {
          holder.styleHadFailure = false
          loadRecovered.value?.invoke(FluidMapLoadRecovery(FluidMapLoadFailureKind.Style))
        }
      }
      rasters = session.stats.copy(layers = session.mounted, stack = session.loadedStyle?.stack().orEmpty())
    }
    val colors = palette(dark)
    val scope = rememberCoroutineScope()
    val doubleTapMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
    val longPressMillis = LocalViewConfiguration.current.longPressTimeoutMillis
    val slop = LocalViewConfiguration.current.touchSlop
    // Il volo e' quello dello stato (questo motore non vola da se'): nessun conducente da collegare.
    Canvas(
      modifier
        .fillMaxSize()
        .onSizeChanged { size ->
          lastSize = size
          state.reportViewport(size, density)
        }
        .pointerInput(state) {
          var lastTapAt = 0L
          var lastTapPosition = Offset.Zero
          var fling: Job? = null
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            fling?.cancel()
            scope.launch { state.stopFlight() }
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var moved = false
            var multi = false
            var travelled = 0f
            var pointers = 1
            // Il tratto prima della soglia non si perde: superata la soglia la mappa raggiunge il dito, e il punto toccato
            // resta sotto il dito (come MapLibre).
            var pending = Offset.Zero
            // R37 · FW-15: la pressione lunga, solo se qualcuno l'ascolta (senza, il dito fermo resta un tocco).
            var longPressed = false
            var lastUptime = down.uptimeMillis
            do {
              val event: PointerEvent
              if (longClick.value != null && !moved && !multi && !longPressed) {
                val left = (down.uptimeMillis + longPressMillis - lastUptime).coerceAtLeast(0L)
                val next = withTimeoutOrNull(left) { awaitPointerEvent() }
                if (next == null) {
                  longPressed = true
                  state.projector()?.let { projector -> longClick.value?.invoke(projector.toGeo(down.position)) }
                  continue
                }
                event = next
              } else {
                event = awaitPointerEvent()
              }
              event.changes.firstOrNull()?.let { lastUptime = it.uptimeMillis }
              val pressed = event.changes.count { it.pressed }
              if (pressed == 0) break
              pointers = max(pointers, pressed)
              if (pressed > 1) multi = true
              var pan = event.calculatePan()
              val zoom = event.calculateZoom()
              val rotation = if (state.rotateGesturesEnabled) event.calculateRotation() else 0f
              travelled += pan.getDistance()
              if (!moved) pending += pan
              if (!moved && (travelled > slop || abs(zoom - 1f) > 0.02f || abs(rotation) > 2f)) {
                moved = true
                pan = pending
                state.reportGesture(true)
              }
              if (moved) {
                val projector = state.projector()
                if (projector != null) {
                  val centroid = event.calculateCentroid(useCurrent = true)
                  var next = projector.camera
                  if (pressed > 1 && (zoom != 1f || rotation != 0f)) {
                    next = projector.transformed(centroid, ln(zoom.toDouble()) / ln(2.0), rotation.toDouble(), state.minZoom, state.maxZoom)
                  }
                  next = FluidMapProjector(next, projector.widthPx, projector.heightPx, projector.density).panned(pan)
                  state.report(next, byGesture = true)
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
              }
              event.changes.firstOrNull { it.id == down.id && it.pressed }?.let { tracker.addPosition(it.uptimeMillis, it.position) }
            } while (true)
            if (!moved && longPressed) return@awaitEachGesture
            if (!moved) {
              // Un tocco: il secondo entro il doppio tocco avvicina attorno al dito, il primo dice il punto alla mappa.
              val now = down.uptimeMillis
              if (now - lastTapAt < doubleTapMillis && (down.position - lastTapPosition).getDistance() < slop * 4) {
                lastTapAt = 0L
                val projector = state.projector()
                if (projector != null) {
                  val target = projector.transformed(down.position, 1.0, 0.0, state.minZoom, state.maxZoom)
                  scope.launch { state.animateTo(target, FluidMapMotion.DoubleTapMillis) }
                }
              } else {
                lastTapAt = now
                lastTapPosition = down.position
                state.projector()?.let { state.reportTap(it.toGeo(down.position)) }
              }
              return@awaitEachGesture
            }
            val velocity = if (multi) Velocity.Zero else tracker.calculateVelocity()
            if (hypot(velocity.x, velocity.y) < MinFlingVelocity) {
              state.reportGesture(false)
              return@awaitEachGesture
            }
            fling = scope.launch {
              try {
                var last = Offset.Zero
                AnimationState(Offset.VectorConverter, Offset.Zero, Offset(velocity.x, velocity.y)).animateDecay(exponentialDecay(FlingFriction)) {
                  val step = value - last
                  last = value
                  val projector = state.projector() ?: return@animateDecay
                  state.report(projector.panned(step), byGesture = true)
                }
              } finally {
                state.reportGesture(false)
              }
            }
          }
        },
    ) {
      val projector = FluidMapProjector(state.camera, size.width, size.height, density)
      drawSketch(projector, colors)
      state.reportRendered()
    }
  }

  override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap {
    val image = ImageBitmap(request.widthPx.coerceAtLeast(1), request.heightPx.coerceAtLeast(1))
    val canvas = ComposeCanvas(image)
    val size = Size(image.width.toFloat(), image.height.toFloat())
    CanvasDrawScope().draw(Density(request.density), LayoutDirection.Ltr, canvas, size) {
      drawSketch(FluidMapProjector(request.camera, size.width, size.height, request.density), palette(request.dark))
    }
    return image
  }

  private fun rasterFailed(e: RuntimeException) {
    Log.w(FluidMapLog, "strati raster del disegno: allineamento fallito, li rimetto da capo; ${FluidLogFailure.describe(e)}")
  }

  companion object {
    /** L'attrito del lancio: quello di `exponentialDecay` a 1,5, che si ferma in circa mezzo secondo come Mappe. A occhio, 26/11/2026. */
    const val FlingFriction: Float = 1.5f

    /** Sotto questa velocita' (px/s) il dito si ferma senza lancio. */
    const val MinFlingVelocity: Float = 400f

    /** FW-02 · Lo strato di terra, acqua e strade dello stile finto del disegno, in fondo a [FluidMapRasterStats.stack]. */
    const val BaseLayer: String = "sketch:base"

    /** FW-02 · Lo strato delle scritte dello stile finto del disegno: gli strati sotto le scritte gli stanno sotto. */
    const val LabelsLayer: String = "sketch:labels"
  }
}

/** Il disegno della mappa per [projector]: senza allocazioni, solo le righe e le celle che si vedono. */
internal fun DrawScope.drawSketch(projector: FluidMapProjector, colors: FluidSketchPalette) {
  drawRect(colors.land)
  val world = projector.worldPx
  // Le strade: una griglia del mondo il cui passo sta fra 72 e 144 px sullo schermo, e le minori a meta'.
  var cells = 1.0
  while (world / cells > 144.0 && cells < (1 shl 26)) cells *= 2.0
  val step = 1.0 / cells
  val radius = projector.screenRadiusNormalized()
  val cx = projector.centerX
  val cy = projector.centerY
  val x0 = floor((cx - radius) / step).toLong()
  val x1 = floor((cx + radius) / step).toLong()
  val y0 = max(0L, floor((cy - radius) / step).toLong())
  val y1 = min((cells - 1).toLong(), floor((cy + radius) / step).toLong())
  val bearing = projector.camera.bearing.toFloat()
  val c = Offset(size.width / 2f, size.height / 2f)
  // Le celle e le strade si disegnano nel riferimento del nord, e la tela ruota attorno al centro.
  val north = FluidMapProjector(projector.camera.copy(bearing = 0.0), size.width, size.height, projector.density)
  rotate(-bearing, c) {
    // L'acqua e i parchi: celle scelte da un numero fisso della cella (sempre le stesse a quello zoom).
    for (gx in x0..x1) for (gy in y0..y1) {
      val h = cellHash(gx, gy, cells)
      val kind = h % 23
      if (kind != 0L && kind != 7L && kind != 11L) continue
      val tl = north.toScreenNormalized(gx * step, gy * step)
      val br = north.toScreenNormalized((gx + 1) * step, (gy + 1) * step)
      val color = if (kind == 0L) colors.water else colors.park
      drawRect(color, topLeft = Offset(min(tl.x, br.x), min(tl.y, br.y)), size = Size(abs(br.x - tl.x), abs(br.y - tl.y)))
    }
    val half = step / 2
    val minorWidth = 1.2f * projector.density
    val roadWidth = 3.2f * projector.density
    for (gx in x0..x1 + 1) {
      val a = north.toScreenNormalized(gx * step, (cy - radius).coerceAtLeast(0.0))
      val b = north.toScreenNormalized(gx * step, (cy + radius).coerceAtMost(1.0))
      drawLine(colors.road, a, b, roadWidth, StrokeCap.Butt)
      val m1 = north.toScreenNormalized(gx * step + half, (cy - radius).coerceAtLeast(0.0))
      val m2 = north.toScreenNormalized(gx * step + half, (cy + radius).coerceAtMost(1.0))
      drawLine(colors.minorRoad, m1, m2, minorWidth, StrokeCap.Butt)
    }
    for (gy in y0..y1 + 1) {
      val a = north.toScreenNormalized(cx - radius, gy * step)
      val b = north.toScreenNormalized(cx + radius, gy * step)
      drawLine(colors.road, a, b, roadWidth, StrokeCap.Butt)
      val m1 = north.toScreenNormalized(cx - radius, gy * step + half)
      val m2 = north.toScreenNormalized(cx + radius, gy * step + half)
      drawLine(colors.minorRoad, m1, m2, minorWidth, StrokeCap.Butt)
    }
  }
}

/** Un numero fisso per la cella ([x], [y]) di una griglia di [cells] per lato (il giro del mondo riportato). */
private fun cellHash(x: Long, y: Long, cells: Double): Long {
  val n = cells.toLong().coerceAtLeast(1)
  val wx = ((x % n) + n) % n
  var h = wx * 73856093L xor (y * 19349663L) xor (n * 83492791L)
  h = h xor (h ushr 13)
  h *= 0x5bd1e995L
  h = h xor (h ushr 15)
  return abs(h)
}
