package dev.antigravity.fluidengine.ui.fluid

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * How much of the finger's travel the content still follows at the very start of an overscroll.
 * UIKit uses 0.55; anything higher stops reading as resistance, anything lower as a dead edge.
 */
internal const val OverscrollResistance = 0.55f

/** Hard ceiling on the bounce, as a fraction of the viewport. Keeps a violent fling on screen. */
internal const val MaximumBounceFraction = 0.24f

/** Velocity beyond this buys no extra travel: past it a fling is "as hard as it gets". */
internal const val MaximumBounceVelocityPxPerSecond = 5_500f

/**
 * UIKit's rubber band.
 *
 * `f(x) = x·d·c / (d + c·x)` — it starts by following the finger at [resistance] of its speed and
 * decays smoothly towards an asymptote at [dimensionPx], so there is never a point at which the
 * content stops dead or jumps. Deriving the asymptote from the viewport rather than from a fixed
 * dp value is what makes the give feel proportional to the surface being dragged.
 */
internal fun rubberBandTranslation(
  rawDistancePx: Float,
  dimensionPx: Float,
  resistance: Float = OverscrollResistance,
): Float {
  val dimension = dimensionPx.coerceAtLeast(0f)
  val raw = rawDistancePx.coerceAtLeast(0f)
  val c = resistance.coerceIn(0.01f, 1f)
  if (dimension <= 0f || raw <= 0f) return 0f
  return raw * dimension * c / (dimension + c * raw)
}

/** Inverse of [rubberBandTranslation]; recovers the raw drag that produced a visual offset. */
internal fun inverseRubberBandTranslation(
  visualDistancePx: Float,
  dimensionPx: Float,
  resistance: Float = OverscrollResistance,
): Float {
  val dimension = dimensionPx.coerceAtLeast(0f)
  val c = resistance.coerceIn(0.01f, 1f)
  val visual = visualDistancePx.coerceIn(0f, dimension)
  if (dimension <= 0f || visual <= 0f) return 0f
  if (visual >= dimension) return Float.MAX_VALUE
  return dimension * visual / (c * (dimension - visual))
}

/** Signed variants: a positive offset pushes content down (top edge), a negative one up (bottom). */
internal fun signedRubberBandTranslation(rawDistancePx: Float, dimensionPx: Float): Float =
  sign(rawDistancePx) * rubberBandTranslation(abs(rawDistancePx), dimensionPx)

internal fun signedInverseRubberBandTranslation(visualDistancePx: Float, dimensionPx: Float): Float =
  sign(visualDistancePx) * inverseRubberBandTranslation(abs(visualDistancePx), dimensionPx)

/**
 * How far the large title has travelled towards the compact bar, from 0 to 1.
 *
 * Derived from the list's own scroll offset rather than from re-measured text bounds. A measured
 * baseline is only correct on the frame that produced it: during a fast fling the title item is
 * recycled, its coordinates go stale, and the progress that drives the morph lags behind the
 * content by whole frames — which is exactly what a handoff that "changes font and does not line
 * up" looks like. The scroll offset, by contrast, is exact on every frame.
 */
internal fun titleCollapseProgress(scrolledPx: Float, travelPx: Float): Float {
  if (!travelPx.isFinite() || travelPx <= 1f) return if (scrolledPx > 0f) 1f else 0f
  return (scrolledPx / travelPx).coerceIn(0f, 1f)
}

/** Where the scroll must land so the title is never left stranded between its two positions. */
internal fun titleSnapTarget(scrolledPx: Float, travelPx: Float): Float =
  if (scrolledPx >= travelPx * 0.5f) travelPx else 0f

/**
 * Continues a settled fling into the nearer of the title's two resting places.
 *
 * It has to happen *inside* the fling. Watching the list go idle from an effect and then asking it
 * to scroll again means competing for the scroll session the gesture still owns: that second scroll
 * is refused outright, and the refusal arrives as a cancellation that quietly takes the watcher
 * down with it. Running here, the snap is simply the tail of the same gesture — a new touch takes
 * the session back and interrupts it, which is exactly the behaviour a finger should have.
 */
internal class FluidTitleSnapFlingBehavior(
  private val delegate: FlingBehavior,
  private val animated: Boolean,
  private val snapDeltaPx: () -> Float,
) : FlingBehavior {
  override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
    val remaining = with(delegate) { performFling(initialVelocity) }
    val delta = snapDeltaPx()
    if (!delta.isFinite() || abs(delta) < 0.5f) return remaining
    if (!animated) {
      scrollBy(delta)
      return 0f
    }
    var applied = 0f
    animate(
      initialValue = 0f,
      targetValue = delta,
      animationSpec = FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy),
    ) { value, _ ->
      applied += scrollBy(value - applied)
    }
    return 0f
  }
}

internal fun shouldMorphTitle(
  fontScale: Float,
  expandedLineCount: Int,
  reducedMotion: Boolean,
): Boolean = !reducedMotion && fontScale < 1.3f && expandedLineCount <= 1

/**
 * While the title morphs there is only ever one copy on screen: the bar's, transformed onto the
 * large title's own anchor. Cross-fading two copies is what made the type appear to change weight
 * halfway through, because the two copies were never the same size at the same instant.
 */
internal fun expandedTitleAlpha(
  progress: Float,
  morphing: Boolean,
  reducedMotion: Boolean,
): Float = when {
  reducedMotion -> if (progress < 1f) 1f else 0f
  morphing -> 0f
  else -> 1f - smoothStep(((progress - 0.60f) / 0.18f).coerceIn(0f, 1f))
}

/** The compact copy is either the moving title or an accessibility-safe, occluded handoff. */
internal fun compactTitleAlpha(
  progress: Float,
  morphing: Boolean,
  reducedMotion: Boolean,
): Float = when {
  reducedMotion -> if (progress >= 1f) 1f else 0f
  morphing -> 1f
  else -> smoothStep(((progress - 0.82f) / 0.18f).coerceIn(0f, 1f))
}

/**
 * One elastic edge for both ends of a scrolling body, and the gesture that refreshes it.
 *
 * Pull-to-refresh used to be a second, separate elastic effect stacked on the first: Material's
 * `PullToRefreshBox` owned the top edge and moved the page by a fixed twelve dp while its indicator
 * was positioned independently of it. That is why the top edge barely gave at all and why the
 * spinner appeared to pass through the content instead of arriving with it. Here there is one
 * displacement, the refresh threshold is a point along it, and the indicator lives in the space
 * that displacement opens — so the two can no longer disagree about where anything is.
 *
 * The rest follows from the same principle of a single source of truth:
 *
 *  * **Both edges give**, with the same curve, derived from the viewport rather than a fixed dp.
 *  * **A fling is absorbed, not clamped.** Leftover fling distance used to be accumulated frame by
 *    frame, so a fast flick reached its cap within two frames and read as a snap. The leftover
 *    *velocity* is handed to a critically damped spring instead, which is what turns reaching the
 *    end of a list into one physical excursion.
 */
/**
 * R40-B1 · n. 13 · Stato unico dell'aggiornamento nel bordo elastico ([FluidEdgeOverscrollState]).
 * [FluidScreen] legge queste fasi solo per disegnare la rotella e non mantiene bandierine parallele.
 */
internal enum class FluidRefreshPhase {
  /** A riposo, oppure elastico puro (senza aggiornamento abilitato o sul bordo inferiore). */
  Idle,
  /** Tiro manuale attivo sul bordo superiore con aggiornamento abilitato (o rientro sotto soglia). */
  Pulling,
  /** Rilascio oltre soglia: spazio trattenuto a `refreshHoldPx` in attesa di `isRefreshing = true` (~1 s). */
  AwaitingConfirmation,
  /** Spazio trattenuto confermato dall'app (`isRefreshing = true`). */
  Refreshing,
  /** Rientro a zero dello spazio dell'aggiornamento; interrompibile da nuovo trascinamento o conferma. */
  Closing,
}

@Stable
class FluidEdgeOverscrollState(
  private val reducedMotion: Boolean,
  /**
   * Whether the list has anywhere to go at all.
   *
   * A page shorter than its viewport has no "end" to bounce against — there is nothing the give
   * could be telling you. Letting it bounce anyway pushed the whole page, large title included,
   * up past the status bar, because the one thing a short page cannot do is scroll its title away
   * first. UIKit makes the same distinction, and for the same reason.
   */
  private val canScroll: () -> Boolean = { true },
) : NestedScrollConnection {

  private var dimensionPx = 0f
  private var rawDistancePx = 0f
  private var cachedHandler: Handler? = null
  private var orphanRunnable: Runnable? = null
  private var orphanToken: Int = 0
  private var settleToken: Int = 0
  private var activeSettleJob: Job? = null
  private var settleVelocityPxPerSec: Float = 0f
  private var appRefreshing: Boolean = false
  private var controllerActive: Boolean = false
  private var refreshRestartTick by mutableIntStateOf(0)

  /**
   * R40-B1 · n. 13 · Fase corrente del ciclo di aggiornamento del bordo elastico.
   * Letta da `FluidScreenRefreshIndicator` per il solo disegno.
   */
  internal var refreshPhase by mutableStateOf(FluidRefreshPhase.Idle)
    private set

  private val refreshEnabled: Boolean
    get() = onRefresh != null && refreshTriggerPx > 0f

  private val isHoldingSpace: Boolean
    get() = refreshPhase == FluidRefreshPhase.AwaitingConfirmation ||
      refreshPhase == FluidRefreshPhase.Refreshing

  /**
   * MG-02 · Stato opzionale di scorrimento del contenitore: se presente, il rientro da overscroll orfano
   * (es. `SemanticsActions.ScrollByOffset` senza `onPostFling`) attende che lo scorrimento si fermi e poi rientra subito.
   * R36 · `FluidScreen` lo imposta sempre (vedi `FluidScreenPointerGuard.scrollInProgress`): la lista che scorre **o** un
   * dito ancora giu' sul suo contenitore, anche fermo e anche sopra una WebView. Senza, i ritardi fissi (160 ms, 1,2 s)
   * facevano rientrare un pull-to-refresh tenuto col dito fermo.
   */
  internal var isScrollInProgress: (() -> Boolean)? = null

  /**
   * R36.1 · FY-59 · Quanti contenitori con [fluidOverscrollEdge] hanno un dito giu' adesso. Vale solo per il rientro a
   * tempo (senza [isScrollInProgress], cioe' fuori da `FluidScreen`): un dito fermo non produce eventi di scorrimento, e
   * senza questo conto il ritardo fisso riportava il contenuto a 0 sotto il dito.
   */
  private var heldPointers = 0

  /**
   * R36.1 · FY-59 · Vero quando un rientro a tempo e' stato rimandato perche' il dito era giu': solo allora il rilascio lo
   * riarma. Un tocco fermo mentre il bordo rientra da un lancio (`settleTo`, che non passa di qui) non deve armarne un
   * secondo, che scriverebbe lo stesso offset e lo farebbe risaltare fuori. Lo spegne [cancelOrphanSettle].
   */
  private var settleWaitsForRelease = false

  /**
   * R36.1 · FY-59 · Il dito si appoggia ([down]) o si alza da un contenitore con [fluidOverscrollEdge]. Finche' resta giu'
   * il rientro a tempo non parte; al rilascio dell'ultimo dito, se un rientro lo aspettava, ricomincia la quiete solita
   * (160 ms, 1,2 s col tiro per aggiornare), che il lancio del rilascio annulla in `onPreFling` come sempre. Un rientro
   * gia' in corso non si ferma.
   */
  internal fun pointerHeld(down: Boolean) {
    val wasHeld = heldPointers > 0
    heldPointers = if (down) heldPointers + 1 else (heldPointers - 1).coerceAtLeast(0)
    if (wasHeld && heldPointers == 0 && settleWaitsForRelease) scheduleOrphanSettle()
  }

  /**
   * M-34 (R36) · Vero solo mentre un figlio annidato che scorre per conto suo (la pagina di `FluidWebContent`, vedi
   * `ClosedWebView.nestedForwardClaim`) consegna un post-scroll in avanti e ha ancora strada sotto: allora il bordo in
   * fondo non inghiotte il resto, che torna al figlio. Il bordo in cima (il pull-to-refresh) non cambia. Il figlio lo
   * alza subito prima della consegna, che e' sincrona, e lo riabbassa subito dopo.
   */
  internal var nestedChildClaimsForward: Boolean = false

  /** Positive pushes content down (top edge), negative pushes it up (bottom edge). */
  var offsetPx by mutableFloatStateOf(0f)
    private set

  /** Zero disables the gesture entirely, for screens that have nothing to refresh. */
  var refreshTriggerPx: Float = 0f
  var refreshHoldPx: Float = 0f
  var onRefresh: (() -> Unit)? = null

  /** How close the pull is to arming a refresh, from 0 to 1. Drives the indicator's own reveal. */
  val refreshPull: Float
    get() = if (refreshTriggerPx <= 0f) 0f else (offsetPx / refreshTriggerPx).coerceIn(0f, 1f)

  fun updateViewport(heightPx: Float) {
    dimensionPx = (heightPx * MaximumBounceFraction).coerceAtLeast(0f)
  }

  override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
    if (source != NestedScrollSource.UserInput) return Offset.Zero
    // While a refresh is running the opened space is not the user's to close: the list scrolls
    // under it exactly as it would under any other inset.
    if (isHoldingSpace) return Offset.Zero
    val offset = offsetPx
    if (offset == 0f || available.y == 0f) return Offset.Zero
    // Returning to rest always happens before the list itself moves, so the content never scrolls
    // while it is still displaced — the double movement that makes an elastic edge feel loose.
    val consumedY = when {
      offset > 0f && available.y < 0f -> max(available.y, -offset)
      offset < 0f && available.y > 0f -> min(available.y, -offset)
      else -> return Offset.Zero
    }
    cancelOrphanSettle()
    cancelActiveSettle()
    applyOffset(offset + consumedY)
    if (offsetPx == 0f && (refreshPhase == FluidRefreshPhase.Pulling || refreshPhase == FluidRefreshPhase.Closing)) {
      refreshPhase = FluidRefreshPhase.Idle
    }
    if (offsetPx != 0f) scheduleOrphanSettle()
    return Offset(0f, consumedY)
  }

  override fun onPostScroll(
    consumed: Offset,
    available: Offset,
    source: NestedScrollSource,
  ): Offset {
    if (reducedMotion || dimensionPx <= 0f || isHoldingSpace) return Offset.Zero
    // Fling leftovers are deliberately ignored here: they arrive as velocity in onPostFling, where
    // one spring can express the whole excursion instead of a per-frame accumulation.
    if (source != NestedScrollSource.UserInput) return Offset.Zero
    val leftover = available.y
    if (leftover == 0f) return Offset.Zero
    // M-34 (R36) · Il resto in avanti appartiene al figlio che lo rivendica: il bordo in fondo resta fermo.
    if (leftover < 0f && nestedChildClaimsForward) return Offset.Zero
    // The top edge always gives: it is where a refresh is pulled from, whatever the page holds.
    // The bottom edge only exists once there is a bottom to reach.
    if (leftover < 0f && offsetPx <= 0f && rawDistancePx <= 0f && !canScroll()) return Offset.Zero
    cancelOrphanSettle()
    val interruptedSettle = cancelActiveSettle()
    if (refreshPhase == FluidRefreshPhase.Closing || interruptedSettle) {
      // Un nuovo trascinamento durante il rientro (o un elastico in corsa) riparte dall'offsetPx attuale senza salti.
      rawDistancePx = signedInverseRubberBandTranslation(offsetPx, dimensionPx)
    }
    rawDistancePx += leftover
    val nextOffset = signedRubberBandTranslation(rawDistancePx, dimensionPx)
    offsetPx = nextOffset
    if (nextOffset > 0f && refreshEnabled && !appRefreshing) {
      if (refreshPhase == FluidRefreshPhase.Idle || refreshPhase == FluidRefreshPhase.Closing) {
        refreshPhase = FluidRefreshPhase.Pulling
      }
    } else if (nextOffset <= 0f && (refreshPhase == FluidRefreshPhase.Pulling || refreshPhase == FluidRefreshPhase.Closing)) {
      refreshPhase = FluidRefreshPhase.Idle
    }
    scheduleOrphanSettle()
    return Offset(0f, leftover)
  }

  override suspend fun onPreFling(available: Velocity): Velocity {
    // Un fling vero (anche con velocita' zero al rilascio del dito) sta per consegnare il rientro a onPostFling.
    cancelOrphanSettle()
    return Velocity.Zero
  }

  override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
    cancelOrphanSettle()
    val leftover = available.y
    if (isHoldingSpace) return Velocity(0f, leftover)
    val refresh = onRefresh
    if (
      refreshPhase == FluidRefreshPhase.Pulling &&
      refresh != null &&
      refreshTriggerPx > 0f &&
      !appRefreshing &&
      offsetPx >= refreshTriggerPx
    ) {
      refreshPhase = FluidRefreshPhase.AwaitingConfirmation
      refreshRestartTick++
      refresh()
      if (!controllerActive) {
        settleTo(refreshHoldPx, velocityY = 0f)
      }
      return Velocity(0f, leftover)
    }
    if (refreshPhase == FluidRefreshPhase.Closing) {
      val finished = settleTo(0f, leftover)
      if (finished && refreshPhase == FluidRefreshPhase.Closing && offsetPx == 0f) {
        refreshPhase = FluidRefreshPhase.Idle
      }
      return Velocity(0f, leftover)
    }
    val finished = settleTo(0f, leftover)
    if (finished && refreshPhase == FluidRefreshPhase.Pulling && offsetPx == 0f) {
      refreshPhase = FluidRefreshPhase.Idle
    }
    return Velocity(0f, leftover)
  }

  /**
   * R40-B1 · n. 13 · Sincronizza il booleano `isRefreshing` dell'app nella macchina a stati del bordo.
   * Chiamato da `SideEffect` così anche `true -> false` nello stesso fotogramma passa da `Refreshing` a `Closing`.
   */
  internal fun syncRefreshing(refreshing: Boolean) {
    val previous = appRefreshing
    appRefreshing = refreshing
    if (refreshing) {
      when (refreshPhase) {
        FluidRefreshPhase.AwaitingConfirmation -> {
          refreshPhase = FluidRefreshPhase.Refreshing
          refreshRestartTick++
        }
        FluidRefreshPhase.Closing -> {
          if (offsetPx > 0f) {
            refreshPhase = FluidRefreshPhase.Refreshing
            refreshRestartTick++
          } else {
            refreshPhase = FluidRefreshPhase.Idle
          }
        }
        FluidRefreshPhase.Idle,
        FluidRefreshPhase.Pulling,
        FluidRefreshPhase.Refreshing -> Unit
      }
    } else {
      when (refreshPhase) {
        FluidRefreshPhase.Refreshing -> {
          refreshPhase = FluidRefreshPhase.Closing
          refreshRestartTick++
        }
        FluidRefreshPhase.AwaitingConfirmation -> {
          if (!refreshEnabled) {
            refreshPhase = FluidRefreshPhase.Closing
            refreshRestartTick++
          }
        }
        FluidRefreshPhase.Closing -> {
          if (previous && offsetPx > 0f) {
            refreshRestartTick++
          }
        }
        FluidRefreshPhase.Idle, FluidRefreshPhase.Pulling -> Unit
      }
    }
  }

  /**
   * R40-B1 · n. 13 · Coordina gli assestamenti dello spazio dell'aggiornamento e la finestra a tempo
   * ([RefreshConfirmationTimeoutMillis], tramite `delay` senza richiedere fotogrammi) per `AwaitingConfirmation`.
   */
  internal suspend fun runRefreshController() {
    controllerActive = true
    try {
      snapshotFlow { refreshPhase to refreshRestartTick }.collectLatest { (phase, _) ->
        when (phase) {
          FluidRefreshPhase.AwaitingConfirmation -> {
            coroutineScope {
              val hold = launch { settleTo(refreshHoldPx, velocityY = settleVelocityPxPerSec) }
              delay(RefreshConfirmationTimeoutMillis)
              hold.cancel()
              if (refreshPhase == FluidRefreshPhase.AwaitingConfirmation) {
                refreshPhase = FluidRefreshPhase.Closing
                refreshRestartTick++
              }
            }
          }
          FluidRefreshPhase.Refreshing -> {
            settleTo(refreshHoldPx, velocityY = settleVelocityPxPerSec)
          }
          FluidRefreshPhase.Closing -> {
            val finished = settleTo(0f, velocityY = settleVelocityPxPerSec)
            if (finished && refreshPhase == FluidRefreshPhase.Closing && offsetPx == 0f) {
              refreshPhase = FluidRefreshPhase.Idle
            }
          }
          FluidRefreshPhase.Idle, FluidRefreshPhase.Pulling -> Unit
        }
      }
    } finally {
      controllerActive = false
    }
  }

  /** Called when the work the gesture started has finished, so the opened space can close. */
  suspend fun endRefresh() {
    if (refreshPhase == FluidRefreshPhase.Idle && offsetPx <= 0f) return
    if (refreshPhase == FluidRefreshPhase.Pulling) return
    cancelOrphanSettle()
    refreshPhase = FluidRefreshPhase.Closing
    val finished = settleTo(0f, velocityY = settleVelocityPxPerSec)
    if (finished && refreshPhase == FluidRefreshPhase.Closing && offsetPx == 0f) {
      refreshPhase = FluidRefreshPhase.Idle
    }
  }

  private fun applyOffset(value: Float) {
    val clamped = value.coerceIn(-dimensionPx, dimensionPx)
    offsetPx = clamped
    rawDistancePx = signedInverseRubberBandTranslation(clamped, dimensionPx)
  }

  private fun cancelActiveSettle(): Boolean {
    val job = activeSettleJob
    val wasRunning = job != null && job.isActive
    settleToken++
    activeSettleJob = null
    settleVelocityPxPerSec = 0f
    job?.cancel()
    return wasRunning
  }

  private suspend fun settleTo(target: Float, velocityY: Float): Boolean {
    cancelOrphanSettle()
    val token = ++settleToken
    activeSettleJob?.cancel()
    activeSettleJob = null
    if (offsetPx == target && velocityY == 0f) {
      rawDistancePx = signedInverseRubberBandTranslation(target, dimensionPx)
      settleVelocityPxPerSec = 0f
      return true
    }
    if (reducedMotion || dimensionPx <= 0f) {
      offsetPx = target
      rawDistancePx = signedInverseRubberBandTranslation(target, dimensionPx)
      settleVelocityPxPerSec = 0f
      return true
    }
    val ceiling = dimensionPx
    var completed = false
    try {
      coroutineScope {
        val job = launch {
          animate(
            initialValue = offsetPx,
            targetValue = target,
            initialVelocity = velocityY.coerceIn(
              -MaximumBounceVelocityPxPerSecond,
              MaximumBounceVelocityPxPerSecond,
            ),
            animationSpec = FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseStandard),
          ) { value, velocity ->
            if (token != settleToken) throw CancellationException()
            val clamped = value.coerceIn(-ceiling, ceiling)
            offsetPx = clamped
            rawDistancePx = signedInverseRubberBandTranslation(clamped, dimensionPx)
            settleVelocityPxPerSec = velocity
          }
          if (token == settleToken) {
            offsetPx = target
            rawDistancePx = signedInverseRubberBandTranslation(target, dimensionPx)
            settleVelocityPxPerSec = 0f
            completed = true
          }
        }
        activeSettleJob = job
        job.join()
      }
    } finally {
      if (token == settleToken) activeSettleJob = null
    }
    return completed
  }

  private fun mainHandler(): Handler? {
    cachedHandler?.let { return it }
    val looper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return null
    return Handler(looper).also { cachedHandler = it }
  }

  private fun uptimeMillis(): Long =
    runCatching { SystemClock.uptimeMillis() }.getOrElse { System.nanoTime() / 1_000_000L }

  private fun cancelOrphanSettle() {
    orphanToken++
    settleWaitsForRelease = false
    val pending = orphanRunnable ?: return
    orphanRunnable = null
    cachedHandler?.removeCallbacks(pending)
  }

  /**
   * MG-02 · Quando lo scorrimento arriva senza una fase di fling (es. `SemanticsActions.ScrollByOffset`,
   * `performScrollToNode` o un gesto interrotto prima del rilascio), `onPostFling` non viene mai chiamato:
   * schedula un rientro elastico a 0 dopo la quiete, subito annullato se arriva un nuovo evento di scroll o fling.
   */
  private fun scheduleOrphanSettle() {
    cancelOrphanSettle()
    if (isHoldingSpace || offsetPx == 0f) return
    val handler = mainHandler() ?: return
    val token = ++orphanToken
    val activeScroll = isScrollInProgress
    if (activeScroll != null) {
      val poll = object : Runnable {
        override fun run() {
          if (token != orphanToken || isHoldingSpace || offsetPx == 0f) return
          if (activeScroll()) {
            orphanRunnable = this
            handler.postDelayed(this, OrphanFrameMillis)
          } else {
            orphanRunnable = null
            startOrphanSpring()
          }
        }
      }
      orphanRunnable = poll
      handler.postDelayed(poll, OrphanFrameMillis)
      return
    }
    // R36.1 · FY-59: col dito giu' non si arma niente; la quiete comincia dal rilascio (vedi pointerHeld).
    if (heldPointers > 0) {
      settleWaitsForRelease = true
      return
    }
    val delayMs = if (offsetPx > 0f && onRefresh != null && refreshTriggerPx > 0f) {
      RefreshOrphanSettleDelayMillis
    } else {
      OrphanSettleDelayMillis
    }
    val settle = Runnable {
      if (token != orphanToken) return@Runnable
      orphanRunnable = null
      if (isHoldingSpace || offsetPx == 0f) return@Runnable
      // Un dito arrivato durante la quiete (dopo ScrollByOffset) tiene il bordo: lo riarma il suo rilascio.
      if (heldPointers > 0) {
        settleWaitsForRelease = true
        return@Runnable
      }
      startOrphanSpring()
    }
    orphanRunnable = settle
    handler.postDelayed(settle, delayMs)
  }

  private fun startOrphanSpring() {
    if (isHoldingSpace || offsetPx == 0f) {
      cancelOrphanSettle()
      return
    }
    if (reducedMotion || dimensionPx <= 0f) {
      offsetPx = 0f
      rawDistancePx = 0f
      if (refreshPhase == FluidRefreshPhase.Pulling || refreshPhase == FluidRefreshPhase.Closing) {
        refreshPhase = FluidRefreshPhase.Idle
      }
      return
    }
    val handler = mainHandler() ?: return
    val ceiling = dimensionPx
    val animation = TargetBasedAnimation(
      animationSpec = FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseStandard),
      typeConverter = Float.VectorConverter,
      initialValue = offsetPx,
      targetValue = 0f,
      initialVelocity = 0f,
    )
    val startTimeMs = uptimeMillis()
    val token = ++orphanToken
    val step = object : Runnable {
      override fun run() {
        if (token != orphanToken || isHoldingSpace) return
        val elapsedNanos = (uptimeMillis() - startTimeMs).coerceAtLeast(0L) * 1_000_000L
        if (animation.isFinishedFromNanos(elapsedNanos)) {
          offsetPx = 0f
          rawDistancePx = 0f
          orphanRunnable = null
          if (refreshPhase == FluidRefreshPhase.Pulling || refreshPhase == FluidRefreshPhase.Closing) {
            refreshPhase = FluidRefreshPhase.Idle
          }
        } else {
          val value = animation.getValueFromNanos(elapsedNanos).coerceIn(-ceiling, ceiling)
          offsetPx = value
          rawDistancePx = signedInverseRubberBandTranslation(value, dimensionPx)
          orphanRunnable = this
          handler.postDelayed(this, OrphanFrameMillis)
        }
      }
    }
    orphanRunnable = step
    handler.postDelayed(step, OrphanFrameMillis)
  }

  private companion object {
    const val OrphanSettleDelayMillis: Long = 160L
    const val RefreshOrphanSettleDelayMillis: Long = 1_200L
    const val RefreshConfirmationTimeoutMillis: Long = 1_000L
    const val OrphanFrameMillis: Long = 16L
  }
}
