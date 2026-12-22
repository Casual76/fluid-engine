package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** R40-B1 · n. 13 · A che punto è un aggiornamento chiesto col gesto. Vedi [FluidRefreshCycle]. */
internal enum class FluidRefreshPhase {
  /** Nessuna richiesta in corso. Se il bordo è aperto, lo ha aperto il dito o un lancio. */
  Idle,

  /** Richiesta partita, l'app non ha ancora detto `isRefreshing = true`: lo spazio aspetta circa un secondo. */
  AwaitingConfirmation,

  /** L'app lavora e lo spazio resta aperto. */
  Refreshing,

  /** Finito, oppure mai confermato: lo spazio si richiude. Una conferma tardiva lo riapre. */
  Closing,
}

/**
 * R40-B1 · n. 13 · Il ciclo dell'aggiornamento, separato dalla fisica del bordo ([FluidElasticEdge]).
 *
 * ```
 *            rilascio oltre soglia              l'app conferma
 *   Idle ───────────────────────▶ Awaiting ───────────────────▶ Refreshing
 *    ▲  └─ rilascio oltre soglia, app già al lavoro ──────────▶    │  ▲
 *    │                               │ ~1 s, o gesto tolto         │  │ conferma tardiva
 *    │                               ▼                             ▼  │
 *    └─── spazio a zero, o dito ── Closing ◀───── l'app ha finito ─┴──┘
 * ```
 *
 * **Lo spazio** è del dito finché è giù; poi va dove dice la fase: alla quota trattenuta se [holdsSpace], a zero se no.
 * **L'opacità** della rotella è di [presence], che dipende solo da «c'è lavoro» ([working]) e mai da dove sta la lista.
 */
@Stable
internal class FluidRefreshCycle(private val reducedMotion: Boolean) {

  var phase by mutableStateOf(FluidRefreshPhase.Idle)
    private set

  /** 0..1 · Quanto c'è la rotella perché c'è lavoro. Il tiro la mostra per conto suo, dalla posizione. */
  var presence by mutableFloatStateOf(0f)
    private set

  /** `isRefreshing` dell'app, anche quando l'aggiornamento è partito da codice. */
  var appBusy by mutableStateOf(false)
    private set

  val holdsSpace: Boolean
    get() = phase == FluidRefreshPhase.AwaitingConfirmation || phase == FluidRefreshPhase.Refreshing

  val working: Boolean get() = appBusy || holdsSpace

  private var fade: Job? = null
  private var fadeTarget = 0f

  /** La richiesta partita e non ancora confermata: finché c'è, nessun'altra strada ne fa una seconda. */
  private var confirmation: Job? = null

  /** L'app dice se lavora. Rende vero se lo spazio deve muoversi. */
  fun appSays(busy: Boolean, gestureEnabled: Boolean): Boolean {
    appBusy = busy
    if (busy || !gestureEnabled) closeRequest()
    val next = when (phase) {
      FluidRefreshPhase.AwaitingConfirmation -> when {
        busy -> FluidRefreshPhase.Refreshing
        gestureEnabled -> phase
        else -> FluidRefreshPhase.Closing
      }
      FluidRefreshPhase.Refreshing -> if (busy) phase else FluidRefreshPhase.Closing
      FluidRefreshPhase.Closing -> if (busy) FluidRefreshPhase.Refreshing else phase
      FluidRefreshPhase.Idle -> phase
    }
    return moveTo(next)
  }

  /**
   * La porta unica per chiedere un aggiornamento: il rilascio del dito e Ctrl+R. Rende vero se l'app va chiamata adesso,
   * cioè se non lavora già e se nessuna richiesta aspetta ancora la sua conferma.
   *
   * Con [holdSpace] (il dito ha lasciato oltre la soglia) lo spazio resta aperto comunque, anche per un lavoro o una
   * richiesta partiti da un'altra strada. L'attesa è a tempo e non a fotogrammi: uno schermo fermo non ne disegna. Senza
   * [scope] (fuori da `FluidScreen`) non scade: chiude chi chiama `endRefresh()`.
   */
  fun request(scope: CoroutineScope?, holdSpace: Boolean, onExpired: () -> Unit): Boolean {
    val ask = !appBusy && !holdsSpace && confirmation == null
    if (holdSpace) moveTo(if (appBusy) FluidRefreshPhase.Refreshing else FluidRefreshPhase.AwaitingConfirmation)
    if (ask || (holdSpace && !appBusy)) {
      closeRequest()
      confirmation = scope?.launch {
        delay(ConfirmationTimeoutMillis)
        confirmation = null
        onExpired()
      }
    }
    return ask
  }

  /** L'attesa è finita senza conferma. */
  fun giveUp(): Boolean {
    closeRequest()
    return phase == FluidRefreshPhase.AwaitingConfirmation && moveTo(FluidRefreshPhase.Closing)
  }

  /** Chi ha avviato il lavoro col gesto dice che è finito. */
  fun finish(): Boolean {
    closeRequest()
    return holdsSpace && moveTo(FluidRefreshPhase.Closing)
  }

  /** Lo spazio non è più dell'aggiornamento: è tornato a zero, o l'ha ripreso il dito. */
  fun spaceReturned() {
    if (phase == FluidRefreshPhase.Closing) moveTo(FluidRefreshPhase.Idle)
  }

  private fun moveTo(next: FluidRefreshPhase): Boolean {
    if (next == phase) return false
    phase = next
    return true
  }

  private fun closeRequest() {
    confirmation?.cancel()
    confirmation = null
  }

  /**
   * Porta la rotella dove dice [working]. [shownAlpha] è quanto si vedeva prima dell'evento: la dissolvenza parte da lì.
   * Senza [scope] (animazioni ridotte, pagina nascosta, prima composizione) ci arriva subito.
   */
  fun updatePresence(scope: CoroutineScope?, shownAlpha: Float) {
    val target = if (working) 1f else 0f
    if (target == fadeTarget) return
    fadeTarget = target
    fade?.cancel()
    fade = null
    if (scope == null || reducedMotion) {
      presence = target
      return
    }
    presence = shownAlpha
    if (shownAlpha == target) return
    fade = scope.launch {
      animate(shownAlpha, target, animationSpec = FluidMotion.crossFade()) { value, _ -> presence = value }
    }
  }

  /** La pagina non si vede più: niente dissolvenze in corso. */
  fun finishFade() {
    fade?.cancel()
    fade = null
    presence = fadeTarget
  }
}

private const val ConfirmationTimeoutMillis: Long = 1_000L
