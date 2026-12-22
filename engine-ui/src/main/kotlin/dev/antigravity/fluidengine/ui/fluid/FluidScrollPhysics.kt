package dev.antigravity.fluidengine.ui.fluid

import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
  val translation = raw * dimension * c / (dimension + c * raw)
  // Una distanza enorme (l'inversa al limite rende Float.MAX_VALUE) fa traboccare il prodotto: li' la curva e' l'asintoto.
  return if (translation.isFinite()) translation else dimension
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

  // R40-B1 · Due pezzi che non si conoscono: dove sta il contenuto, e a che punto e' l'aggiornamento. Qui si decide solo
  // chi muove lo spazio: il dito finche' e' giu', poi una molla verso la meta della fase ([settle]).
  private val edge = FluidElasticEdge()
  private val refresh = FluidRefreshCycle(reducedMotion)

  /** Dove vivono molle, dissolvenze e attesa dentro `FluidScreen` ([runRefreshController]). Null altrove. */
  private var host: CoroutineScope? = null

  /** Se la pagina si vede: vedi [setOnScreen]. */
  private var onScreen by mutableStateOf(true)

  /** Il dito ha tirato in giu' e nessuna molla ha ancora mosso il contenuto: solo cosi' un rilascio chiede qualcosa. */
  private var pulled = false

  /** [onPreFling] ha visto un rilascio oltre la soglia: vale anche se il lancio della lista dura prima di [onPostFling]. */
  private var releasedArmed = false

  private var quiet: Job? = null

  private val refreshEnabled: Boolean
    get() = onRefresh != null && refreshTriggerPx > 0f

  private val armed: Boolean
    get() = pulled && refreshEnabled && !refresh.holdsSpace && offsetPx >= refreshTriggerPx

  internal val refreshPhase: FluidRefreshPhase get() = refresh.phase

  /**
   * MG-02 · Stato opzionale di scorrimento del contenitore: se presente, il rientro da overscroll orfano
   * (es. `SemanticsActions.ScrollByOffset` senza `onPostFling`) attende che lo scorrimento si fermi e poi rientra subito.
   * R36 · `FluidScreen` lo imposta sempre (vedi `FluidScreenPointerGuard.scrollInProgress`): la lista che scorre **o** un
   * dito ancora giu' sul suo contenitore, anche fermo e anche sopra una WebView. Senza, i ritardi fissi (160 ms, 1,2 s)
   * facevano rientrare un pull-to-refresh tenuto col dito fermo.
   */
  internal var isScrollInProgress: (() -> Boolean)? = null

  /** R36.1 · FY-59 · Quanti contenitori hanno un dito giu' adesso: un dito fermo non produce eventi di scorrimento. */
  private var heldPointers = 0

  /** Il movimento che il dito ha fermato o rimandato: parte quando si alza l'ultimo. Un trascinamento lo cancella. */
  private var whenReleased: (() -> Unit)? = null

  /**
   * R36.1 · FY-59 · Il dito si appoggia ([down]) o si alza dal contenitore. Finche' resta giu' niente si muove da solo:
   * una molla in corsa si ferma li' e riprende al rilascio (R40-B1), e il rientro a tempo non parte. Il rilascio di un
   * tiro lo decide poi [onPostFling]; [onPreFling] annulla la quiete.
   */
  internal fun pointerHeld(down: Boolean) {
    val wasHeld = heldPointers > 0
    heldPointers = if (down) heldPointers + 1 else (heldPointers - 1).coerceAtLeast(0)
    if (!wasHeld && down && edge.springing) {
      edge.stop()
      whenReleased = { settle() }
    } else if (wasHeld && heldPointers == 0) {
      whenReleased?.let { resume ->
        whenReleased = null
        resume()
      }
    }
  }

  /**
   * M-34 (R36) · Vero solo mentre un figlio annidato che scorre per conto suo (la pagina di `FluidWebContent`, vedi
   * `ClosedWebView.nestedForwardClaim`) consegna un post-scroll in avanti e ha ancora strada sotto: allora il bordo in
   * fondo non inghiotte il resto, che torna al figlio. Il bordo in cima (il pull-to-refresh) non cambia. Il figlio lo
   * alza subito prima della consegna, che e' sincrona, e lo riabbassa subito dopo.
   */
  internal var nestedChildClaimsForward: Boolean = false

  /** Positive pushes content down (top edge), negative pushes it up (bottom edge). */
  val offsetPx: Float get() = edge.offsetPx

  // Uno stato, non un campo: la rotella deve accorgersi della soglia che torna prima che il dito tiri.
  private var triggerPx by mutableFloatStateOf(0f)

  /** Zero disables the gesture entirely, for screens that have nothing to refresh. Valori non finiti: zero. */
  var refreshTriggerPx: Float
    get() = triggerPx
    set(value) { triggerPx = value.orZero() }

  /** Quanto resta aperto durante il lavoro. Valori non finiti: zero. */
  var refreshHoldPx: Float = 0f
    set(value) { field = value.orZero() }
  var onRefresh: (() -> Unit)? = null

  /** How close the pull is to arming a refresh, from 0 to 1. Drives the indicator's own reveal. */
  val refreshPull: Float
    get() = if (refreshTriggerPx <= 0f) 0f else (offsetPx / refreshTriggerPx).coerceIn(0f, 1f)

  /** Quanto si vede la rotella: per il lavoro o per il tiro, chi la mostra di piu'. In chiusura solo per il lavoro. */
  internal val indicatorAlpha: Float
    get() {
      val pull = if (refresh.phase == FluidRefreshPhase.Closing) 0f else smoothStep(refreshPull / RevealFraction)
      return maxOf(refresh.presence, pull)
    }

  /** Quanti raggi quando la rotella non gira: quelli del tiro, senza perdere di colpo quelli di un lavoro che sfuma. */
  internal val indicatorLevel: Float
    get() = if (onScreen) maxOf(refresh.presence, refreshPull) else 1f

  /** Gira se c'e' lavoro o se sparisce dopo un lavoro. Sotto il dito no, e una pagina nascosta non chiede fotogrammi. */
  internal val indicatorSpins: Boolean
    get() = onScreen && (
      refresh.working || refresh.phase == FluidRefreshPhase.Closing || (refresh.presence > 0f && offsetPx <= 0f)
      )

  internal val indicatorPresence: Float get() = refresh.presence

  fun updateViewport(heightPx: Float) {
    edge.resize(heightPx.orZero())
  }

  override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
    if (source != NestedScrollSource.UserInput) return Offset.Zero
    // While a refresh is running the opened space is not the user's to close: the list scrolls
    // under it exactly as it would under any other inset.
    if (refresh.holdsSpace) return Offset.Zero
    // Returning to rest always happens before the list itself moves, so the content never scrolls
    // while it is still displaced — the double movement that makes an elastic edge feel loose.
    val consumedY = edge.giveBack(available.y.orZero())
    if (consumedY == 0f) return Offset.Zero
    whenReleased = null
    if (offsetPx == 0f) onRest()
    awaitQuiet()
    return Offset(0f, consumedY)
  }

  override fun onPostScroll(
    consumed: Offset,
    available: Offset,
    source: NestedScrollSource,
  ): Offset {
    if (reducedMotion || edge.limitPx <= 0f || refresh.holdsSpace) return Offset.Zero
    // Fling leftovers are deliberately ignored here: they arrive as velocity in onPostFling, where
    // one spring can express the whole excursion instead of a per-frame accumulation.
    if (source != NestedScrollSource.UserInput) return Offset.Zero
    val leftover = available.y.orZero()
    if (leftover == 0f) return Offset.Zero
    // M-34 (R36) · Il resto in avanti appartiene al figlio che lo rivendica: il bordo in fondo resta fermo.
    if (leftover < 0f && nestedChildClaimsForward) return Offset.Zero
    // The top edge always gives: it is where a refresh is pulled from, whatever the page holds.
    // The bottom edge only exists once there is a bottom to reach.
    if (leftover < 0f && offsetPx <= 0f && !canScroll()) return Offset.Zero
    whenReleased = null
    edge.pull(leftover)
    // Il dito ha ripreso uno spazio che si chiudeva: da qui e' un tiro come gli altri.
    refresh.spaceReturned()
    pulled = offsetPx > 0f
    awaitQuiet()
    return Offset(0f, leftover)
  }

  override suspend fun onPreFling(available: Velocity): Velocity {
    // Un fling vero (anche con velocita' zero al rilascio del dito) sta per consegnare il rientro a onPostFling.
    releasedArmed = armed
    quiet?.cancel()
    // Se pero' un tocco ferma il lancio della lista, onPostFling non arriva: dentro FluidScreen si torna a guardare.
    if (isScrollInProgress != null) awaitQuiet()
    return Velocity.Zero
  }

  override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
    val leftover = available.y.orZero()
    val caller = currentCoroutineContext()
    val fire = refreshEnabled && !refresh.holdsSpace && (armed || releasedArmed)
    releasedArmed = false
    if (fire) {
      if (refreshEvent { request(host, holdSpace = true, ::confirmationExpired) }) onRefresh?.invoke()
      settle(caller = caller)?.join()
    } else if (!refresh.holdsSpace) {
      settle(leftover, caller)?.join()
    }
    return Velocity(0f, leftover)
  }

  /**
   * Un aggiornamento chiesto senza il dito (Ctrl+R). Passa dalla stessa porta del gesto ma non apre lo spazio. Rende falso
   * se non c'e' niente da chiedere: gesto spento, app al lavoro, o una richiesta che aspetta ancora la conferma.
   */
  internal fun requestRefresh(): Boolean {
    if (!refreshEnabled || !refresh.request(host, holdSpace = false, ::confirmationExpired)) return false
    onRefresh?.invoke()
    return true
  }

  private fun confirmationExpired() {
    if (refreshEvent { giveUp() }) settle()
  }

  /**
   * L'`isRefreshing` dell'app, a ogni composizione riuscita. Due valori composti, anche nello stesso fotogramma, passano
   * tutti e due; due scritture fra una composizione e l'altra no: si vede solo l'ultima, e l'attesa finisce a tempo.
   */
  internal fun syncRefreshing(refreshing: Boolean) {
    if (refreshEvent { appSays(refreshing, refreshEnabled) }) settle()
  }

  /** Un evento del ciclo: la rotella riparte da quanto si vedeva. Rende la risposta dell'evento. */
  private inline fun refreshEvent(event: FluidRefreshCycle.() -> Boolean): Boolean {
    val shown = indicatorAlpha
    val answer = refresh.event()
    refresh.updatePresence(host.takeIf { onScreen }, shown)
    return answer
  }

  /**
   * R40-B1 · n. 13 · Presta a `FluidScreen` lo scope in cui vivono molle, dissolvenze e attesa della conferma: annullare
   * il gesto che le ha chieste non le ferma, e se ne vanno con la schermata. Quando lo scope finisce lo stato arriva
   * subito dove stava andando: chi lo riattaccasse alla stessa istanza non trova niente a meta'.
   */
  internal suspend fun runRefreshController(): Unit = coroutineScope {
    host = this
    try {
      awaitCancellation()
    } finally {
      host = null
      refreshEvent { giveUp() }
      refresh.finishFade()
      arrive()
    }
  }

  /**
   * La pagina si vede o no (scheda nascosta, pagina coperta, app in secondo piano). Quando sparisce il tiro non lasciato
   * si annulla, senza richieste; il lavoro gia' partito tiene il suo spazio. Finche' e' nascosta niente chiede fotogrammi.
   */
  internal fun setOnScreen(visible: Boolean) {
    if (visible == onScreen) return
    onScreen = visible
    if (visible) return
    heldPointers = 0
    whenReleased = null
    releasedArmed = false
    refresh.finishFade()
    settle()
  }

  /** Called when the work the gesture started has finished, so the opened space can close. */
  suspend fun endRefresh() {
    if (refreshEvent { finish() }) settle(caller = currentCoroutineContext())?.join()
  }

  /**
   * L'unico posto che muove il contenuto da solo: verso la quota trattenuta se la fase tiene lo spazio, verso zero se no.
   * Col dito giu' aspetta il rilascio; senza una pagina da vedere, o senza animazioni, ci arriva subito.
   *
   * [caller] e' il contesto di chi rilascia fuori da `FluidScreen`: la molla ne usa i fotogrammi, non il `Job`. Un
   * proprietario che annulla il lancio non lascia quindi lo spazio aperto.
   */
  private fun settle(velocityPxPerSecond: Float = 0f, caller: CoroutineContext? = null): Job? {
    if (reducedMotion || !onScreen) {
      arrive()
      return null
    }
    quiet?.cancel()
    if (heldPointers > 0) {
      edge.stop()
      whenReleased = { settle() }
      return null
    }
    val scope = host ?: caller?.let { CoroutineScope(it.minusKey(Job)) } ?: looperScope() ?: return null
    pulled = false
    return edge.springTo(scope, restPx, velocityPxPerSecond, ::onRest)
  }

  /** Dove sta il contenuto quando nessuno lo muove. */
  private val restPx: Float
    get() = if (refresh.holdsSpace) refreshHoldPx else 0f

  /** Alla meta senza movimento. */
  private fun arrive() {
    quiet?.cancel()
    edge.place(restPx)
    onRest()
  }

  private fun onRest() {
    pulled = false
    refresh.spaceReturned()
  }

  /**
   * MG-02 · Quando lo scorrimento arriva senza una fase di fling (es. `SemanticsActions.ScrollByOffset`,
   * `performScrollToNode` o un gesto interrotto prima del rilascio), `onPostFling` non viene mai chiamato: dopo la quiete
   * il bordo rientra da solo. Un nuovo evento di scroll o di fling ricomincia o annulla l'attesa.
   */
  private fun awaitQuiet() {
    quiet?.cancel()
    if (refresh.holdsSpace || offsetPx == 0f) return
    val scope = looperScope() ?: return
    val scrolling = isScrollInProgress
    // R36.1 · FY-59: col dito giu' non si arma niente; la quiete comincia dal rilascio (vedi pointerHeld).
    if (scrolling == null && heldPointers > 0) {
      whenReleased = ::awaitQuiet
      return
    }
    quiet = scope.launch {
      if (scrolling != null) {
        do delay(FrameMillis) while (scrolling())
      } else {
        delay(if (offsetPx > 0f && refreshEnabled) RefreshQuietMillis else QuietMillis)
        // Un dito arrivato durante la quiete (dopo ScrollByOffset) tiene il bordo: lo riarma il suo rilascio.
        if (heldPointers > 0) {
          whenReleased = ::awaitQuiet
          return@launch
        }
      }
      quiet = null
      settle()
    }
  }
}

// Fuori dalla classe: le costanti di un companion, anche privato, diventano campi pubblici nel bytecode.
private const val QuietMillis: Long = 160L
private const val RefreshQuietMillis: Long = 1_200L
private const val FrameMillis: Long = 16L

/** La parte del tiro in cui la rotella arriva piena. */
private const val RevealFraction: Float = 0.55f

/** Gli ingressi pubblici di [FluidEdgeOverscrollState]: un numero non finito non dice niente, e vale zero. */
private fun Float.orZero(): Float = if (isFinite()) this else 0f

/**
 * Per i rientri che nessuna coroutine ha chiesto (TalkBack, la rotella del mouse): il looper principale, con un orologio
 * a 16 ms. Null nelle prove JVM, dove il looper non c'e'.
 */
private fun looperScope(): CoroutineScope? {
  if (runCatching { Looper.getMainLooper() }.getOrNull() == null) return null
  return CoroutineScope(Dispatchers.Main + LooperFrameClock)
}

private object LooperFrameClock : MonotonicFrameClock {
  override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
    delay(FrameMillis)
    return onFrame(SystemClock.uptimeMillis() * 1_000_000L)
  }
}
