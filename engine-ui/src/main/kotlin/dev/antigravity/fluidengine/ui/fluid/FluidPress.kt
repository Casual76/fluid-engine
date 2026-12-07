/*
 * La pressione dei pulsanti (3.0) e' LibrePods.
 *
 * Il comportamento di `FluidPressFeedback.Expand` — la molla di salita e di ritorno, la deriva
 * elastica col `tanh`, l'allungamento nel verso del dito, la scala massima dei tasti con testo e dei
 * tasti tondi, l'offset che torna da solo — e' portato dal codice di LibrePods, **GPL-3.0**:
 *
 *   me.kavishdevar.librepods.presentation.components.primitives
 *     StyledButton.kt      (righe 230-255: il blocco del layer; 326-389: molle, offset, gesto)
 *     StyledIconButton.kt  (righe 134-137 e 158-177: molle e blocco del layer; 194-244: gesto)
 *   https://github.com/librepods-org/librepods, branch `android/rewrite`, commit 3d4d270.
 *
 * Quei due file, a loro volta, usano le formule di `LiquidButton.kt` di Kyant (Apache-2.0), gia'
 * citate in LICENSES/AndroidLiquidGlass.md. Il testo completo di LibrePods e' in
 * LICENSES/LibrePods.md; il testo della licenza e' https://www.gnu.org/licenses/gpl-3.0.html.
 * Chi distribuisce un'app con questo file la distribuisce sotto GPL-3.0.
 *
 * Cosa abbiamo cambiato rispetto all'originale (le formule e le costanti sono le sue):
 *   - i nomi, il formato e la lingua dei commenti; la pressione e' uno stato condiviso
 *     (`FluidPressState`) che il click, il vetro e il bagliore leggono insieme, invece di tre
 *     `Animatable` dentro il composable di ogni pulsante;
 *   - la scala massima non e' un parametro del chiamante ma una proprieta' del feedback
 *     (`FluidPressFeedback.maxScale`): 0,10 per i tasti con testo e 0,5 per quelli tondi, che in
 *     LibrePods e' un numero scritto dentro `StyledIconButton`. Un tetto sulla crescita del lato
 *     lungo (16 dp) fa da `maxScale = 0,05` a larghezza piena, che LibrePods passa a mano;
 *   - nel campo Liquid il tondo cresce del 35%. Le molle B4 e la deformazione del campo sostituiscono la scala del layer;
 *   - le animazioni ridotte: crescita dimezzata, niente deriva ne' allungamento;
 *   - l'aptica non e' `LocalHapticFeedback` ma il vocabolario dell'engine, e ha un interruttore;
 *   - il click lungo (che LibrePods non ha), nel file `FluidButtonGesture.kt`.
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.util.fastFirstOrNull
import android.view.View
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.modifier.ModifierLocalMap
import androidx.compose.ui.modifier.ModifierLocalModifierNode
import androidx.compose.ui.modifier.modifierLocalMapOf
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutDirection
import dev.antigravity.fluidengine.ui.haptics.FluidHapticGrain
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.page.FluidPageCorners
import dev.antigravity.fluidengine.ui.page.displayCornerRadii
import dev.antigravity.fluidengine.ui.haptics.FluidHapticGrainConfig
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHapticGrainConfig
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.NoOpFluidHaptics
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

// -------------------------------------------------------------------------------------------------
// La pressione, in un posto solo (2.11.0)
// -------------------------------------------------------------------------------------------------
//
// Prima ogni controllo aveva la sua: `fluidPressable` una scala in un `LaunchedEffect`, il vetro una
// molla dentro `GlassTouchHighlight`, lo slider un `animateFloatAsState`. Tre implementazioni, e lo
// stesso difetto in tutte e tre: il rilascio ripartiva da dove era arrivata la pressione.
//
// Qui ci sono tre pezzi, ognuno usato da tutti:
//
//  * [FluidPressMotion] — la corsa della pressione, da 0 a 1 e ritorno;
//  * [fluidPressTransform] — cosa diventa quella corsa, in scala e spostamento, per una taglia data;
//  * [FluidPressState] — la corsa piu' il dito: dove sta rispetto a dove e' sceso, e le tacche
//    aptiche mentre si sposta su un tasto premuto.
//
// Di chi e' il dito, dalla 3.0, lo dice un solo file: `FluidButtonGesture.kt`.

/**
 * Come un elemento risponde al dito.
 *
 * Due famiglie, e la differenza e' di sagoma, non di gusto:
 *
 *  * **[Expand]** — i pulsanti. Crescono sotto il dito **dal contatto**, lo seguono con una deriva
 *    elastica, si allungano nel verso in cui scorre e lo fanno sentire con la vibrazione di
 *    LibrePods. Un pulsante e' una cosa piccola e sola, e crescere e' il modo in cui dice "ti ho
 *    sentito" invece di "sono stato schiacciato";
 *  * **[yielding]** — le superfici: card, tessere, celle. Cedono di pochi centesimi, come sempre.
 *    Una card che crescesse invaderebbe le vicine, e una che seguisse il dito farebbe ballare la
 *    griglia in cui sta.
 *
 * @property pressedScale quanto cede una superficie a pressione piena (sotto 1). Ignorata da chi
 *   [expands]: la crescita di un pulsante e' [maxScale].
 * @property expands cresce invece di cedere.
 * @property followsFinger si sposta verso il dito (deriva elastica) e si allunga nel verso in cui scorre.
 * @property dragHaptics la grana aptica mentre il dito scorre sull'elemento premuto.
 * @property maxScale quanto cresce a pressione piena, in frazione: la scala e' `1 + maxScale`. 0,10
 *   per un tasto con testo e 0,5 per uno tondo, i numeri di LibrePods. Ignorata da chi non [expands].
 * @property longSideCapDp il tetto, in dp, della crescita del lato lungo di un tasto: oltre, la scala
 *   e' ridotta fino a stare dentro. Serve ai tasti larghi (un campo, un pulsante a tutta larghezza),
 *   dove il 10% sono trenta dp per lato: LibrePods li risolve passando 0,05 a mano a ogni tasto
 *   largo, qui lo fa la regola. Per il tasto tondo vale 24 dp in tutto, 12 per lato
 *   ([RoundLongSideCapDp]): fino a 48 dp non cambia niente (x1,5 intero), oltre cresce di quei 24 e
 *   non di piu' — un disco da 76 dp arriva a 100, non a 114, e non invade i vicini.
 */
@Immutable
data class FluidPressFeedback(
  val pressedScale: Float = DefaultYieldScale,
  val expands: Boolean = false,
  val followsFinger: Boolean = false,
  val dragHaptics: Boolean = false,
  val maxScale: Float = TextMaxScale,
  val longSideCapDp: Float = TextLongSideCapDp,
) {
  companion object {
    /** I pulsanti dell'engine con un testo dentro: crescono del 10%, seguono il dito, vibrano come LibrePods. */
    val Expand: FluidPressFeedback = FluidPressFeedback(
      pressedScale = 1f,
      expands = true,
      followsFinger = true,
      dragHaptics = true,
    )

    /**
     * Nel feedback ordinario e in Classic i tasti tondi a icona crescono del 50%, e' il carattere di `StyledIconButton` di
     * LibrePods (un tasto da 44 dp arriva a 66, e al picco della molla a 70). Per tutto il resto,
     * [Expand]. Sul vetro Liquid [FluidGel.RoundGrowth] porta un tasto da 44 dp a 59,4 dp.
     *
     * **Con un tetto, che LibrePods non ha** (3.0): la crescita del diametro non supera 24 dp in
     * tutto, 12 per lato ([RoundLongSideCapDp]). Sotto i 48 dp, il bersaglio minimo del tocco, la
     * scala e' quella di LibrePods e non cambia di un pixel: 40 e 44 dp arrivano a 60 e 66. Sopra, il
     * 50% sarebbe troppo — un disco da 76 dp a 114 dp, 19 dp per lato, finisce sul vicino — e cresce
     * di 24 dp e basta: 54 dp a 78 (x1,44), 62 a 86 (x1,39), 76 a 100 (x1,32).
     */
    val ExpandRound: FluidPressFeedback = FluidPressFeedback(
      pressedScale = 1f,
      expands = true,
      followsFinger = true,
      dragHaptics = true,
      maxScale = RoundMaxScale,
      longSideCapDp = RoundLongSideCapDp,
    )

    /** Le superfici: cedono fino a [scale] e stanno ferme. Il comportamento di sempre. */
    fun yielding(scale: Float = DefaultYieldScale): FluidPressFeedback = FluidPressFeedback(pressedScale = scale)

    /** Nessuna trasformazione: per chi si disegna la pressione da se' (un vetro, una pastiglia). */
    val None: FluidPressFeedback = FluidPressFeedback(pressedScale = 1f)

    /** La cessione storica di `fluidPressable`. */
    const val DefaultYieldScale: Float = 0.974f
  }
}

/**
 * La corsa di una pressione: va in cima, ci resta finche' il dito c'e', torna a riposo.
 *
 * Per le **superfici** e con le animazioni ridotte c'e' una regola: **il rilascio non parte prima che
 * la corsa d'ingresso sia arrivata** ([waitsForArrival]). Un [release] che cade a meta' viene messo
 * da parte, e lo esegue la corsa stessa nel fotogramma in cui passa [ArrivalFraction] — quindi un tap
 * di 20 ms fa vedere la stessa pressione completa di uno di mezzo secondo, solo senza la pausa in
 * cima. Il ritorno eredita la velocita' della salita, quindi non c'e' nessuna giuntura fra le due.
 *
 * Per i **pulsanti** la regola non c'e' (dalla 3.0): come in LibrePods il rilascio parte subito, dal
 * valore e dalla velocita' in cui trova la salita. Un tocco breve fa crescere il tasto di quanto la
 * molla ha fatto in quel tempo, e il resto lo fa il rimbalzo: e' il "scatta" invece dell'"arriva".
 *
 * Il controllo si fa nel blocco per fotogramma di `animateTo`, non con un `snapshotFlow`: funziona
 * uguale con le animazioni a durata zero (il blocco arriva una volta, gia' in cima) e si prova sul
 * computer con un orologio di fotogrammi finto, senza un Recomposer che giri.
 *
 * Una nuova [press] durante il ritorno lo interrompe e risale da dove si trova: un doppio tap non
 * aspetta che il primo sia finito. Una [press] a dito gia' giu' non fa niente.
 */
@Stable
internal class FluidPressMotion(private val scope: CoroutineScope) {

  /** La molla d'ingresso. Per i pulsanti e' quella di LibrePods: 0,5 di smorzamento, 300 di rigidezza. */
  var pressSpec: AnimationSpec<Float> = FluidPressSprings.ExpandIn

  /** La molla del ritorno. Qui si puo' rimbalzare: il dito non c'e' piu', nessuno aspetta. */
  var releaseSpec: AnimationSpec<Float> = FluidPressSprings.ExpandOut

  /** Vedi la regola sopra. Vero di serie; falso per i pulsanti, che rilasciano subito come LibrePods. */
  var waitsForArrival: Boolean = true
  /** F8.137 · 0-lag al contatto (impulso di mezzo fotogramma sul down): solo per i pulsanti che crescono. */
  var immediateImpulse: Boolean = false
  var singleRebound: Boolean = false

  private var valueState by mutableFloatStateOf(0f)
  private var runningState by mutableStateOf(false)
  private var velocity: Float = 0f
  private var animationJob: Job? = null
  private var animSerial: Int = 0
  private var arrived = true
  private var generation = 0

  /** 0 a riposo, 1 a pressione piena; le molle possono uscire di poco da entrambi i lati. */
  val value: Float get() = valueState

  /** Il dito è a contatto. Anche la sfocatura dell’icona osserva i due cambi di stato. */
  var held: Boolean by mutableStateOf(false)
    private set

  /** Vero mentre la corsa si muove: la finestra in cui chi la disegna e' davvero vivo. */
  val isRunning: Boolean get() = runningState

  private fun durationScale(): Float =
    scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f

  fun press() {
    // Un dito che e' gia' giu' (la pressione da tastiera che segue una pressione di puntatore, un
    // evento ripetuto) non riparte: la corsa e' in corso, o in cima.
    if (held) return
    held = true
    arrived = false
    val pass = ++generation
    val scale = durationScale()
    val anim = TargetBasedAnimation(
      animationSpec = pressSpec,
      typeConverter = Float.VectorConverter,
      initialValue = valueState,
      targetValue = 1f,
      initialVelocity = velocity,
    )
    // F8.137 · 0-lag al contatto: per i pulsanti che crescono (`immediateImpulse`) la molla avanza subito di mezzo
    // fotogramma a 60 Hz (8 ms) nello stesso evento di `down`, cosi' il fotogramma 0 mostra gia' la risposta visiva
    // invece di aspettare il dispatch della coroutine + il primo `withFrameNanos` a playTime = 0 (2 fotogrammi persi).
    val immediateStepNanos = if (immediateImpulse && scale > 0f && valueState < 1f) {
      (FirstFrameImpulseNanos / scale).toLong().coerceAtLeast(1L)
    } else {
      0L
    }
    if (immediateStepNanos > 0L) {
      val stepped = anim.getValueFromNanos(immediateStepNanos)
      velocity = anim.getVelocityVectorFromNanos(immediateStepNanos).value
      valueState = stepped
      if (stepped >= ArrivalFraction) {
        arrive(pass)
        if (!held) return
      }
    }
    startAnimation(
      target = 1f,
      animation = anim,
      initialPlayTimeNanos = immediateStepNanos,
      firstFrameAdvanceNanos = if (immediateImpulse && scale > 0f) FirstFrameImpulseNanos else 0L,
      pass = pass,
      singleReboundCap = false,
      checkArrival = true,
    )
  }

  fun release() {
    if (!held) return
    held = false
    if (arrived || !waitsForArrival) relax()
    // Altrimenti ci pensa la corsa d'ingresso, nel fotogramma in cui arriva.
  }

  /**
   * F8.129 (M-126): il dito e' passato a uno scorrimento o a un altro gesto: la pressione si ferma
   * subito a zero senza aspettare l'arrivo ne' fare la coda del ritorno.
   */
  fun cancel() {
    val active = held || runningState || valueState != 0f
    held = false
    arrived = true
    generation++
    animSerial++
    animationJob?.cancel()
    animationJob = null
    runningState = false
    if (!active) return
    velocity = 0f
    valueState = 0f
  }

  private fun arrive(pass: Int) {
    if (pass != generation || arrived) return
    arrived = true
    if (!held) relax()
  }

  private fun relax() {
    val scale = durationScale()
    val anim = TargetBasedAnimation(
      animationSpec = releaseSpec,
      typeConverter = Float.VectorConverter,
      initialValue = valueState,
      targetValue = 0f,
      initialVelocity = velocity,
    )
    startAnimation(
      target = 0f,
      animation = anim,
      initialPlayTimeNanos = 0L,
      firstFrameAdvanceNanos = if (immediateImpulse && scale > 0f) FirstFrameImpulseNanos else 0L,
      pass = generation,
      singleReboundCap = singleRebound,
      checkArrival = false,
    )
  }

  private fun startAnimation(
    target: Float,
    animation: TargetBasedAnimation<Float, AnimationVector1D>,
    initialPlayTimeNanos: Long,
    firstFrameAdvanceNanos: Long,
    pass: Int,
    singleReboundCap: Boolean,
    checkArrival: Boolean,
  ) {
    animationJob?.cancel()
    val mySerial = ++animSerial
    runningState = true
    animationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        val scale = durationScale()
        if (scale <= 0f) {
          withFrameNanos { }
          if (animSerial != mySerial || pass != generation) return@launch
          valueState = target
          velocity = 0f
          if (checkArrival) {
            arrive(pass)
            if (animSerial != mySerial) return@launch
          }
          return@launch
        }
        var startNanos = Long.MIN_VALUE
        var passedZero = singleReboundCap && valueState < 0f
        while (true) {
          val frameTimeNanos = withFrameNanos { it }
          if (animSerial != mySerial || pass != generation) return@launch
          if (startNanos == Long.MIN_VALUE) {
            // Al primo VSync dopo il tocco/rilascio la molla avanza subito invece di ripetere playTime = 0.
            val seedRealNanos = ((initialPlayTimeNanos * scale).toLong() + firstFrameAdvanceNanos)
            startNanos = frameTimeNanos - seedRealNanos
          }
          val playTimeNanos = ((frameTimeNanos - startNanos) / scale).toLong().coerceAtLeast(initialPlayTimeNanos)
          if (animation.isFinishedFromNanos(playTimeNanos)) {
            valueState = target
            velocity = 0f
            if (checkArrival) {
              arrive(pass)
              if (animSerial != mySerial) return@launch
            }
            break
          }
          val next = animation.getValueFromNanos(playTimeNanos)
          // Conserva velocità e primo sottopasso. Al successivo zero la corsa è finita.
          if (singleReboundCap) {
            if (!passedZero && next < 0f) {
              passedZero = true
            } else if (passedZero && next >= 0f) {
              valueState = 0f
              velocity = 0f
              break
            }
          }
          valueState = next
          velocity = animation.getVelocityVectorFromNanos(playTimeNanos).value
          if (checkArrival && !arrived && next >= ArrivalFraction) {
            arrive(pass)
            if (animSerial != mySerial) return@launch
          }
        }
      } finally {
        if (animSerial == mySerial) runningState = false
      }
    }
  }

  companion object {
    /**
     * Quando la corsa d'ingresso si considera arrivata. Non 1: una molla ci arriva in un tempo
     * infinito, e a 0.96 la differenza non si vede ma il tap non aspetta la coda.
     */
    const val ArrivalFraction: Float = 0.96f

    /** Passo iniziale al contatto per eliminare i fotogrammi morti (8 ms = un fotogramma a 120 Hz / mezzo a 60 Hz). */
    private const val FirstFrameImpulseNanos: Long = 8_000_000L
  }
}

/**
 * Le molle della pressione.
 *
 * **Per i pulsanti sono quelle di LibrePods**, `spring(0.5f, 300f, 0.001f)` sia in salita sia in
 * discesa (`StyledButton.kt:329`, `StyledIconButton.kt:134`): sottosmorzata, arriva in cima in circa
 * 0,2 s sorpassandola del 16% e, al rilascio, scende sotto il riposo di un 16% del percorso fatto
 * prima di tornarci — e' il "pop". Prima della 3.0 erano due molle nostre piu' corte (0,62 e 0,5,
 * 0,22 e 0,32 s di risposta): quella d'ingresso arrivava in meta' del tempo, e il tocco rapido
 * "arrivava" invece di "scattare".
 *
 * La deriva e l'allungamento tornano con una molla **criticamente smorzata** (1; 300), `:331`: non
 * rimbalzano, rimbalza solo la scala. Il suo punto di arrivo e' lo stesso del bagliore, che torna al
 * punto in cui il dito e' sceso.
 *
 * Le superfici tengono le molle che avevano: ingresso istantaneo e ritorno [FluidMotion.fluid].
 * Con le animazioni ridotte niente rimbalza: due molle criticamente smorzate, e la corsa resta
 * intera — a durata zero, un fotogramma premuto e uno rilasciato, ma mai uno saltato.
 */
internal object FluidPressSprings {
  val ExpandIn: AnimationSpec<Float> = spring(0.5f, 300f, 0.001f)
  val ExpandOut: AnimationSpec<Float> = spring(0.5f, 300f, 0.001f)
  val LeanReturn: AnimationSpec<Offset> = spring(1f, 300f, Offset.VisibilityThreshold)
  val YieldIn: AnimationSpec<Float> = spring(FluidMotion.DampingChrome, FluidMotion.ResponseInstant, 0.001f)
  val YieldOut: AnimationSpec<Float> = spring(FluidMotion.DampingFluid, FluidMotion.ResponseStandard, 0.001f)
  val ReducedIn: AnimationSpec<Float> = spring(FluidMotion.DampingChrome, FluidMotion.ResponseInstant, 0.001f)
  val ReducedOut: AnimationSpec<Float> = spring(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy, 0.001f)

  fun configure(motion: FluidPressMotion, feedback: FluidPressFeedback, reducedMotion: Boolean) {
    when {
      reducedMotion -> {
        motion.pressSpec = ReducedIn
        motion.releaseSpec = ReducedOut
      }
      feedback.expands -> {
        motion.pressSpec = ExpandIn
        motion.releaseSpec = ExpandOut
      }
      else -> {
        motion.pressSpec = YieldIn
        motion.releaseSpec = YieldOut
      }
    }
    // Il rilascio immediato e' dei pulsanti che si muovono davvero: con le animazioni ridotte la
    // pressione resta intera, come per le superfici.
    motion.waitsForArrival = reducedMotion || !feedback.expands
    motion.immediateImpulse = !reducedMotion && feedback.expands
  }
}

/**
 * Lo stato di una pressione, condivisibile fra chi la guida e chi la disegna.
 *
 * Il caso per cui esiste come oggetto, e non solo dentro [fluidPressable], e' il pulsante di vetro:
 * il click sta in `fluidPressable`, la sagoma in [glassControlSurface], e se ognuno tenesse la sua
 * pressione il vetro crescerebbe con un orologio e il click con un altro. Con uno stato solo,
 * `fluidPressable(pressState = s)` lo guida e `glassControlSurface(pressState = s)` lo disegna:
 * un dito, una corsa, una serie di tacche.
 *
 * Il dito e' una **somma di spostamenti** ([lean]), non una posizione: e' quello che fa LibrePods
 * (`StyledButton.kt:385`, `offsetAnimation.snapTo(value + dragAmount)`), e significa che se la
 * pagina scorre sotto un dito fermo sul tasto il tasto lo segue lo stesso — il dito si e' mosso
 * sullo schermo anche se non si e' mosso sul tasto. Al rilascio la somma torna a zero con una molla
 * criticamente smorzata e si porta dietro il bagliore.
 *
 * Tutto quello che cambia durante il gesto e' letto nel disegno o nel layer, mai nella composizione:
 * un tasto premuto e trascinato non ricompone niente.
 */
@Stable
class FluidPressState internal constructor(
  private val scope: CoroutineScope,
  feedback: FluidPressFeedback,
) {
  internal val motion = FluidPressMotion(scope)
  internal var feedback: FluidPressFeedback = feedback
    private set
  internal var reducedMotion: Boolean = false
    private set

  /** L'aptica del tema, letta da chi guida il gesto. Aggiornata a ogni composizione. */
  internal var haptics: FluidHaptics = NoOpFluidHaptics
    private set
  private var grainConfig: FluidHapticGrainConfig = FluidHapticGrainConfig.Default
  private val grain = FluidHapticGrain()
  private var gestures = 0
  private var travel = Offset.Zero
  private var leanState by mutableStateOf(Offset.Zero)
  private var leanReturnJob: Job? = null

  /**
   * F8.137 · Osservatore sincrono di contatto/movimento/rilascio (0 coroutine `snapshotFlow`, bagliore acceso al frame 0).
   * Il caso comune (un solo osservatore, `BindFingerGlow`) non alloca nessuna lista.
   */
  internal fun interface PressObserver {
    fun onPressChanged()
  }

  private var primaryObserver: PressObserver? = null
  private var extraObservers: MutableList<PressObserver>? = null

  internal fun addObserver(observer: PressObserver) {
    val first = primaryObserver
    if (first == null || first === observer) {
      primaryObserver = observer
      return
    }
    val extras = extraObservers ?: ArrayList<PressObserver>(2).also { extraObservers = it }
    if (!extras.contains(observer)) extras.add(observer)
  }

  internal fun removeObserver(observer: PressObserver) {
    if (primaryObserver === observer) {
      val extras = extraObservers
      if (extras != null && extras.isNotEmpty()) {
        primaryObserver = extras.removeAt(extras.lastIndex)
      } else {
        primaryObserver = null
      }
      return
    }
    extraObservers?.remove(observer)
  }

  private fun notifyObservers() {
    primaryObserver?.onPressChanged()
    val extras = extraObservers
    if (extras != null) {
      for (i in extras.indices) extras[i].onPressChanged()
    }
  }

  init {
    FluidPressSprings.configure(motion, feedback, reducedMotion = false)
  }

  /**
   * Dove e' sceso il dito, nelle coordinate dell'elemento. Stato, perche' lo legge il disegno del
   * bagliore e puo' cambiare mentre un ritorno e' ancora in corso.
   */
  private var downInTouchTarget by mutableStateOf(Offset.Zero)
  /** La lente di un pulsante può essere più piccola del bersaglio che guida il gesto. */
  internal var visualBounds: Rect? by mutableStateOf(null)
  internal val origin: Offset get() = downInTouchTarget - (visualBounds?.topLeft ?: Offset.Zero)

  /**
   * Quanto si e' mosso il dito dal contatto, in pixel dello schermo. Aggiornato in modo sincrono
   * durante il trascinamento (zero coroutine per evento) e riportato a zero con una molla critica
   * al rilascio solo se il dito si e' davvero spostato. Letto solo in disegno e nel layer.
   */
  internal val lean: Offset get() = leanState

  /**
   * Il centro del bagliore: dove il dito e' sceso piu' la strada che ha fatto. Torna al punto di
   * discesa insieme a [lean].
   */
  internal val glow: Offset get() = origin + lean

  /** Quanto e' premuto: 0 a riposo, 1 premuto. Le molle possono uscire di poco da entrambi i lati. */
  val progress: Float get() = motion.value

  internal fun update(
    feedback: FluidPressFeedback,
    haptics: FluidHaptics,
    reducedMotion: Boolean,
    grainConfig: FluidHapticGrainConfig = FluidHapticGrainConfig.Default,
  ) {
    val newMotion = feedback != this.feedback || reducedMotion != this.reducedMotion
    this.feedback = feedback
    this.haptics = haptics
    this.reducedMotion = reducedMotion
    if (newMotion) configureMotion()
    this.grainConfig = grainConfig
    grain.config = grainConfig
  }

  private var gelReaders = 0
  private var lastMoveMs: Long? = null

  /**
   * La velocità del dito per la flessione del gel (F7.23), in pixel al secondo: filtrata, e letta solo in disegno.
   *
   * Fino a F7.23 era la velocità di **un evento** (`spostamento / dt`), messa a posto con uno `snapTo` a ogni evento e
   * lasciata cadere con una molla: con il tocco del Tab S9 (un evento ogni 4 ms, rumore di un pixel o due) il verso
   * cambiava da un evento all'altro anche col dito che girava piano, e l'ellisse saltava d'orientamento fra due
   * fotogrammi (il video di Alessio del 25/11, fotogrammi 8-10). Ora ci sono tre filtri, tutti senza allocazioni:
   *
   *  1. la velocità di ogni evento è misurata su una **base di [FluidGel.FlexWindowMs]** (lo spostamento dal campione più
   *     vecchio della finestra, come fa `VelocityTracker`), non sull'ultimo intervallo: il rumore di posizione si divide
   *     per 60 ms invece che per 4;
   *  2. una media esponenziale sugli eventi ([FluidGel.FlexEventSmoothMs]);
   *  3. un inseguimento per fotogramma ([FluidGel.FlexFrameSmoothMs]): fra due fotogrammi il valore si muove al più di
   *     una frazione della distanza dal bersaglio, quindi la matrice della flessione è continua anche quando gli eventi
   *     arrivano a scatti. A dito fermo il bersaglio cade da solo dopo [FluidGel.FlexIdleGraceMs].
   */
  private var flexSpeed by mutableStateOf(Offset.Zero)
  private var flexTarget = Offset.Zero
  private var flexFresh = false
  private var flexIdleMs = 0f
  private var flexLoop: Job? = null
  private val flexTimes = LongArray(FlexSamples)
  private val flexX = FloatArray(FlexSamples)
  private val flexY = FloatArray(FlexSamples)
  private var flexCount = 0
  private var flexHead = 0

  internal val fingerSpeed: Offset get() = flexSpeed

  /**
   * M2 · Come il vetro Liquid premuto segue il dito: un tasto da solo come l'engine 3 ([FluidPressFollow.Button], di
   * serie), la capsula di un gruppo di tasti con l'elastico di F7.23 ([FluidPressFollow.Capsule]). Lo dice chi crea la
   * pressione; si legge solo nel disegno e al rilascio.
   */
  internal var follow: FluidPressFollow = FluidPressFollow.Button

  /** M2: la velocità filtrata serve solo all'elastico della capsula; il tasto da solo non la calcola. */
  private val tracksFlex: Boolean get() = follow == FluidPressFollow.Capsule

  internal fun bindGel(delta: Int) {
    gelReaders += delta
    configureMotion()
  }

  private fun configureMotion() {
    FluidPressSprings.configure(motion, feedback, reducedMotion)
    motion.singleRebound = gelReaders > 0 && !reducedMotion && feedback.expands
    if (motion.singleRebound) {
      motion.pressSpec = FluidGel.In
      motion.releaseSpec = FluidGel.Out
    }
  }

  /**
   * F7.35 · Il nodo a riposo del vetro che questa pressione disegna ([fluidPressPlacement]): fuori dal layer della
   * pressione, quindi dice dove sta il vetro **fermo**. Nessuno: la pressione non sa dove sta, e non tiene niente.
   */
  private var placement: FluidPressPlacementNode? = null

  /**
   * F7.35 · Lo spazio attorno al vetro fermo, fino ai bordi della vista che lo ritaglia (lo schermo, per una pagina
   * a tutto schermo) e ai suoi angoli arrotondati. Letto al contatto e alla pressione, mai in un fotogramma: un tasto
   * fermo non costa niente. La posa ([gelPose], [pressTransform]) tiene il vetro premuto e trascinato dentro.
   */
  internal var room: FluidPressRoom? = null
    private set

  internal fun place(node: FluidPressPlacementNode) {
    placement = node
  }

  internal fun unplace(node: FluidPressPlacementNode) {
    if (placement !== node) return
    placement = null
    room = null
  }

  private fun measureRoom() {
    placement?.let { room = it.measure() }
  }

  internal fun press() {
    // Anche la pressione da tastiera, senza un contatto: il tasto cresce, e cresce dentro.
    measureRoom()
    motion.press()
    notifyObservers()
  }

  internal fun release() {
    motion.release()
    notifyObservers()
  }

  /** Il dito e' sceso in [position]. Da qui si misura la strada percorsa. */
  internal fun touchDown(position: Offset, uptimeMillis: Long? = null) {
    measureRoom()
    lastMoveMs = uptimeMillis
    flexLoop?.cancel()
    flexLoop = null
    flexTarget = Offset.Zero
    flexFresh = false
    flexIdleMs = 0f
    flexCount = 0
    if (flexSpeed != Offset.Zero) flexSpeed = Offset.Zero
    downInTouchTarget = position
    travel = Offset.Zero
    leanReturnJob?.cancel()
    leanReturnJob = null
    if (leanState != Offset.Zero) leanState = Offset.Zero
    // Un seme diverso a ogni gesto: due trascinamenti uguali non suonano lo stesso treno, come due
    // strofinii sulla stessa superficie.
    gestures++
    grain.restart(seed = gestures * 7919 + 1)
    if (motion.held) notifyObservers()
  }

  /**
   * Il dito si e' mosso di [positionChange] (in pixel dello schermo) all'istante [uptimeMillis]. La
   * grana arriva a pressione in corso, e per i pulsanti la pressione parte al contatto: dal primo
   * evento. Per [FluidHapticGrainStyle.LibrePods] e' un tick per ogni evento sopra la soglia.
   *
   * @param grainEnabled falso per un controllo che ha detto di vibrare gia' per conto suo.
   */
  internal fun touchMove(
    positionChange: Offset,
    uptimeMillis: Long,
    pxPerDp: Float,
    grainEnabled: Boolean = true,
  ) {
    travel += positionChange
    if (gelReaders > 0 && !reducedMotion && feedback.followsFinger && tracksFlex) {
      val dt = lastMoveMs?.let { uptimeMillis - it }
      lastMoveMs = uptimeMillis
      if (flexCount == 0 && dt != null && dt > 0) recordFlexSample(uptimeMillis - dt, travel - positionChange)
      recordFlexSample(uptimeMillis, travel)
      if (dt != null && dt > 0) {
        val base = flexBase(uptimeMillis)
        if (base >= 0) {
          val span = (uptimeMillis - flexTimes[base]).toFloat()
          val window = Offset((travel.x - flexX[base]) * 1000f / span, (travel.y - flexY[base]) * 1000f / span)
          val follow = 1f - exp(-dt / FluidGel.FlexEventSmoothMs)
          flexTarget += (window - flexTarget) * follow
          flexFresh = true
          startFlexLoop()
        }
      }
    }
    leanReturnJob?.cancel()
    leanReturnJob = null
    leanState = travel
    if (motion.held) notifyObservers()
    val intensity = grain.onMove(positionChange.getDistance(), pxPerDp, uptimeMillis)
    if (intensity != null && grainEnabled && motion.held && feedback.dragHaptics) {
      haptics.grain(intensity, grainConfig.style)
    }
  }

  /** Il dito se n'e' andato: la strada percorsa torna a zero con la molla critica. */
  internal fun touchEnd() {
    // F7.23: senza dito non arrivano più eventi, quindi la velocità filtrata cade da subito, senza l'attesa del dito fermo:
    // la flessione dal moto non tiene acceso il vetro dopo che pressione e strada sono tornate.
    flexIdleMs = FluidGel.FlexIdleGraceMs
    flexFresh = false
    leanReturnJob?.cancel()
    leanReturnJob = null
    val initial = leanState
    // F8.137: su un tap fermo (`lean == Offset.Zero`) non lancia nessuna coroutine di ritorno.
    if (initial == Offset.Zero) return
    val gel = gelReaders > 0 && !reducedMotion && tracksFlex
    val spec = if (gel) FluidGel.PositionOut else FluidPressSprings.LeanReturn
    val scale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    leanReturnJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
      if (scale <= 0f) {
        withFrameNanos { }
        leanState = Offset.Zero
        return@launch
      }
      val anim = TargetBasedAnimation(
        animationSpec = spec,
        typeConverter = Offset.VectorConverter,
        initialValue = initial,
        targetValue = Offset.Zero,
        initialVelocity = Offset.Zero,
      )
      var startNanos = Long.MIN_VALUE
      var passedZero = false
      while (true) {
        val frameTimeNanos = withFrameNanos { it }
        if (startNanos == Long.MIN_VALUE) startNanos = frameTimeNanos
        val playTimeNanos = ((frameTimeNanos - startNanos) / scale).toLong().coerceAtLeast(0L)
        if (anim.isFinishedFromNanos(playTimeNanos)) {
          leanState = Offset.Zero
          break
        }
        val next = anim.getValueFromNanos(playTimeNanos)
        if (gel) {
          val dot = next.x * initial.x + next.y * initial.y
          if (!passedZero && dot < 0f) {
            passedZero = true
          } else if (passedZero && dot >= 0f) {
            leanState = Offset.Zero
            break
          }
        }
        leanState = next
      }
      if (gel && !motion.held) leanState = Offset.Zero
    }
  }

  /** Un campione (istante, strada percorsa) nell'anello della finestra della velocità: niente allocazioni. */
  private fun recordFlexSample(uptimeMillis: Long, at: Offset) {
    flexHead = (flexHead + 1) % FlexSamples
    flexTimes[flexHead] = uptimeMillis
    flexX[flexHead] = at.x
    flexY[flexHead] = at.y
    if (flexCount < FlexSamples) flexCount++
  }

  /**
   * Il campione più vecchio dentro la finestra di [FluidGel.FlexWindowMs] prima di [now], se è lontano almeno
   * [FluidGel.FlexMinSpanMs]; -1 se non ce n'è uno (il primo evento dopo il contatto, eventi tutti nello stesso istante).
   */
  private fun flexBase(now: Long): Int {
    var best = -1
    for (k in 1 until flexCount) {
      val i = ((flexHead - k) % FlexSamples + FlexSamples) % FlexSamples
      val age = now - flexTimes[i]
      if (age > FluidGel.FlexWindowMs) break
      best = i
    }
    if (best < 0) return -1
    return if (now - flexTimes[best] >= FluidGel.FlexMinSpanMs) best else -1
  }

  /**
   * L'inseguimento per fotogramma della velocità (F7.23): vive solo mentre c'è qualcosa da inseguire, e si ferma da solo
   * quando bersaglio e valore sono a riposo (un tasto fermo non chiede fotogrammi).
   */
  private fun startFlexLoop() {
    if (flexLoop?.isActive == true) return
    flexLoop = scope.launch {
      var last = Long.MIN_VALUE
      var settled = false
      while (!settled) {
        withFrameNanos { now ->
          val dtMs = if (last == Long.MIN_VALUE) FluidGel.FlexFirstFrameMs else ((now - last) / 1_000_000f).coerceIn(0f, 50f)
          last = now
          if (flexFresh) {
            flexFresh = false
            flexIdleMs = 0f
          } else {
            flexIdleMs += dtMs
            if (flexIdleMs > FluidGel.FlexIdleGraceMs) flexTarget *= exp(-dtMs / FluidGel.FlexDecayMs)
          }
          val next = flexSpeed + (flexTarget - flexSpeed) * (1f - exp(-dtMs / FluidGel.FlexFrameSmoothMs))
          settled = next.getDistance() < FluidGel.FlexRestSpeed && flexTarget.getDistance() < FluidGel.FlexRestSpeed
          flexSpeed = if (settled) Offset.Zero else next
          if (settled) flexTarget = Offset.Zero
        }
      }
    }
  }

  private companion object {
    /** I campioni dell'anello: 240 eventi al secondo per [FluidGel.FlexWindowMs] ci stanno con margine. */
    const val FlexSamples = 32
  }
}

/**
 * Uno stato di pressione per un controllo, da passare a chi lo guida e a chi lo disegna.
 * Vedi [FluidPressState].
 */
@Composable
fun rememberFluidPressState(feedback: FluidPressFeedback = FluidPressFeedback.Expand): FluidPressState {
  val scope = rememberCoroutineScope()
  val haptics = LocalFluidHaptics.current
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val grainConfig = LocalFluidHapticGrainConfig.current
  val state = remember(scope) { FluidPressState(scope, feedback) }
  SideEffect { state.update(feedback, haptics, reducedMotion, grainConfig) }
  return state
}

/**
 * Segue il dito su un elemento premuto: deriva, punto luce, tacche. Non e' il percorso dei pulsanti
 * ([fluidButtonGesture], in `FluidButtonGesture.kt`, che ha anche le vibrazioni del contatto e del
 * rilascio, il click lungo e il possesso del dito): e' il vetro che segue il dito **da solo**, senza
 * un click proprio.
 *
 * Legge nel passaggio Final e non consuma niente, quindi non toglie il gesto a nessuno: una
 * superficie senza un click non e' qualcosa che tiene il dito, e **non si ferma se la pagina parte a
 * scorrere** — il vetro che sta sotto il dito continua a rispondere. Con [ownsPress] e' anche lui a
 * premere e rilasciare; senza, la pressione la decide chi guida l'elemento.
 */
internal fun Modifier.fluidPressTracking(
  state: FluidPressState,
  ownsPress: Boolean,
): Modifier = this.pointerInput(state, ownsPress) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
    state.touchDown(down.position, down.uptimeMillis)
    if (ownsPress) state.press()
    try {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Final)
        val change = event.changes.fastFirstOrNull { it.id == down.id } ?: break
        if (!change.pressed) break
        if (change.positionChanged()) state.touchMove(change.positionChange(), change.uptimeMillis, density)
      }
    } finally {
      state.touchEnd()
      if (ownsPress) state.release()
    }
  }
}

/**
 * Cosa diventa una pressione, per un elemento di una certa taglia.
 *
 * Pura e senza Compose attorno, perche' e' il punto in cui un numero sbagliato si vede subito su
 * un telefono e mai in una revisione: ogni regola qui sotto e' provata in `FluidPressTest`.
 */
@Immutable
internal data class FluidPressTransform(
  val scaleX: Float,
  val scaleY: Float,
  val translationX: Float,
  val translationY: Float,
) {
  val isIdentity: Boolean
    get() = scaleX == 1f && scaleY == 1f && translationX == 0f && translationY == 0f

  companion object {
    val Identity = FluidPressTransform(1f, 1f, 0f, 0f)
  }
}

/**
 * La trasformazione di un elemento largo [width] e alto [height] (in px, con [dp] px per dp) a
 * pressione [progress], col dito spostato di [lean] da dove e' sceso. **Le formule sono quelle del
 * blocco del layer di LibrePods** (`StyledButton.kt:230-255`, `StyledIconButton.kt:158-177`), con
 * `m` il lato corto e `M` il lato lungo:
 *
 *  * **Crescita** (`expands`): scala uniforme `1 + g · progress`, con `g` da [fluidPressGrowth].
 *    Con le animazioni ridotte `g` e' dimezzata, non tolta: la risposta al dito resta, sparisce solo
 *    il movimento che ci sta attorno.
 *  * **Deriva** (`followsFinger`): `m · tanh(0,05 · lean / m)` su ciascun asse. Il guadagno iniziale
 *    e' il 5% e il tetto e' il lato corto: su un tasto da 48 dp la deriva e' 1 dp a 20 dp di
 *    trascinamento, 5 dp a 100, 14,5 dp a 300. **Non e' pesata dalla pressione**: la somma del dito
 *    ha la sua molla di ritorno, e deriva e crescita tornano ognuna col proprio passo.
 *  * **Allungamento**: `scala + 0,1 · |cos θ · lean.x / M| · min(w/h, 1)` in x e l'analogo in y, con
 *    `θ = atan2(lean.y, lean.x)`. Lineare e senza tetto: a 400 dp di trascinamento su un tasto da
 *    160 dp, un 25% in piu'. E' la parte che piu' "deforma" il tasto, ed e' di LibrePods.
 *
 * Senza animazioni ridotte, e solo per chi [FluidPressFeedback.followsFinger]. Una superficie che cede
 * ([FluidPressFeedback.yielding]) scala e sta ferma.
 */
internal fun fluidPressTransform(
  feedback: FluidPressFeedback,
  progress: Float,
  lean: Offset,
  width: Float,
  height: Float,
  dp: Float,
  reducedMotion: Boolean,
): FluidPressTransform {
  if (width <= 0f || height <= 0f) return FluidPressTransform.Identity
  val base = if (feedback.expands) {
    val growth = fluidPressGrowth(feedback, width, height, dp) * (if (reducedMotion) ReducedAmplitude else 1f)
    1f + growth * progress
  } else {
    1f + (feedback.pressedScale - 1f) * progress
  }
  if (!feedback.followsFinger || reducedMotion || lean == Offset.Zero) {
    return FluidPressTransform(base, base, 0f, 0f)
  }
  val minDimension = min(width, height)
  val maxDimension = max(width, height)
  val angle = atan2(lean.y, lean.x)
  return FluidPressTransform(
    scaleX = base + StretchGain * abs(cos(angle) * lean.x / maxDimension) * min(width / height, 1f),
    scaleY = base + StretchGain * abs(sin(angle) * lean.y / maxDimension) * min(height / width, 1f),
    translationX = minDimension * tanh(LeanGain * lean.x / minDimension),
    translationY = minDimension * tanh(LeanGain * lean.y / minDimension),
  )
}

/**
 * Di quanto cresce un pulsante a pressione piena, in frazione: la scala e' `1 + crescita`.
 *
 * E' [FluidPressFeedback.maxScale] — il numero di LibrePods — tranne che per un tasto largo: la
 * crescita del lato lungo non supera [FluidPressFeedback.longSideCapDp] dp in totale. Un tasto da
 * 120 dp cresce del 10% (12 dp), uno da 200 dp dell'8%, uno a tutta larghezza (320 dp) del 5%: che
 * e' il numero che LibrePods passa a mano a ogni suo tasto a larghezza piena. Senza il tetto il
 * 10% di un campo di 340 dp sono 34 dp, e invade i margini. Un tasto tondo ha il suo tetto,
 * [RoundLongSideCapDp]: ×1,5 fino a 48 dp in Classic. La geometria Liquid usa [fluidGelGrowth].
 */
internal fun fluidPressGrowth(feedback: FluidPressFeedback, width: Float, height: Float, dp: Float): Float {
  if (width <= 0f || height <= 0f) return 0f
  val long = max(width, height)
  return min(feedback.maxScale, feedback.longSideCapDp * dp / long).coerceAtLeast(0f)
}

/** Taratura del vetro premuto. */
internal object FluidGel {
  const val RoundGrowth = 0.35f
  const val BlurIcon = true
  /** Sigma sullo schermo al culmine del tenuto, dalla freccia WWDC25 219, f6962–6966. */
  const val BlurDp = 2.2f
  val BlurIn = tween<Float>(400, easing = CubicBezierEasing(0.30f, 0.82f, 0.75f, 1f))
  val BlurOut = tween<Float>(333, easing = CubicBezierEasing(0.35f, 0.73f, 0.78f, 1f))

  /** Il raggio accettato da RenderEffect per la sigma locale, in pixel prima della scala del layer. */
  fun blurRadiusPx(sigmaPx: Float): Float = (sigmaPx - 0.5f).coerceAtLeast(0f) / 0.57735f

  const val MaxStretch = 1.2f
  val In = spring<Float>(1f, 1100f, 0.001f)
  val Out = spring<Float>(0.57f, 385f, 0.001f)
  val PositionOut = spring<Offset>(0.58f, 180f, Offset.VisibilityThreshold)

  /**
   * La costante dell'elastico di iOS (F7.23): `f(x) = (1 − 1/(x·c/d + 1))·d = x·d·c/(d + c·x)`, con `c = 0,55`, la
   * resistenza oltre il bordo di `UIScrollView` ricavata da Grant Paul nel 2013 e ripresa da allora da chi rifà lo
   * scorrimento di iOS. Fiducia media: è la curva dello scorrimento, che Apple usa per ciò che il dito tira oltre un
   * limite; per il tasto premuto Apple non pubblica numeri. `c` è anche la pendenza all'origine: nei primi millimetri il
   * vetro fa il 55% della strada del dito, poi sempre meno, senza un tetto rigido.
   */
  const val RubberBandC = 0.55f

  /**
   * Il `d` dell'elastico della deriva di un tasto che si muove col proprio layer, in lati corti (F7.23). Con 0,75 un
   * trascinamento di 0,71 lati (quello del banco di F6.1, −30 e 9 dp su un tondo da 44) sposta il vetro di 0,26 lati,
   * Apple 0,23 a occhio (B4) e F6.1 0,20; a 3 lati 0,52, a 6 lati 0,61, e lì il vetro fa ancora il 2% della strada
   * del dito. Prima (F6.1) la deriva si fermava a 0,25 lati in un lato di strada, asse per asse: il riquadro.
   */
  const val DriftReach = 0.75f

  /**
   * Il `d` per un pezzo **fuso** in un grappolo di un `FluidGlassContainer` (una barra, un gruppo di tasti): lo stesso
   * elastico, ma verso 0,25 lati, il margine che il nodo del grappolo ha sempre avuto (`FluidGlassPressGeometry.reachPx`).
   * Il nodo di una barra non si allarga per un dito: costi e catture a riposo restano quelli di prima.
   */
  const val FusedDriftReach = 0.25f

  /**
   * Quanto la tirata verso il dito allunga il gel, per lato corto di strada (F7.23). Con 0,67, a 0,71 lati di strada e
   * dito fermo l'ellisse sta a 1,15:1, il tenuto di Apple (B4, «segue il dito: spostato di 0,23 D, ellisse 1,15:1», a
   * occhio). È l'allungamento verso il dito dei tasti di prima (LibrePods), che cresceva con la strada; qui con la
   * stessa curva morbida della velocità, e lo stesso tetto della flessione ([MaxStretch]).
   */
  const val PullFlex = 0.67f

  /** La base della velocità: lo spostamento dal campione più vecchio entro 60 ms (F7.23). */
  const val FlexWindowMs = 60L

  /** Sotto questa base la velocità non si misura: due eventi quasi nello stesso istante darebbero un numero a caso. */
  const val FlexMinSpanMs = 6L

  /** La media esponenziale sugli eventi, in ms (F7.23, a occhio sul rumore del Tab S9 del 25/11). */
  const val FlexEventSmoothMs = 24f

  /** L'inseguimento per fotogramma, in ms: a 120 Hz un fotogramma copre al più il 30% della distanza dal bersaglio. */
  const val FlexFrameSmoothMs = 24f

  /** Dopo quanto, senza eventi, il dito si considera fermo e la velocità comincia a cadere. */
  const val FlexIdleGraceMs = 24f

  /** La caduta della velocità a dito fermo, in ms: la flessione dal moto si scioglie in un decimo di secondo o poco più. */
  const val FlexDecayMs = 40f

  /** Il passo del primo fotogramma dell'inseguimento, che non ha un fotogramma prima: uno a 120 Hz. */
  const val FlexFirstFrameMs = 8.33f

  /**
   * Sotto questa velocità (px/s) la flessione dal moto è a riposo e l'inseguimento si ferma. A 2 px/s, su un tondo da
   * 44 dp a 420 dpi, la flessione cambia di circa un decimo di pixel: oltre non si vede, e un vetro fermo non ridisegna.
   */
  const val FlexRestSpeed = 2f

  /**
   * F7.35b · Quanto al più il vetro premuto si schiaccia contro un bordo, in frazione del suo mezzo lato lungo la spinta:
   * 0,3, mai raggiunto (l'elastico p·d/(d + p)). Col dito al bordo un tondo da 46 dp a 16 dp dal lato si appiattisce del
   * 15% circa e si allarga del 18% lungo il bordo. A occhio sui fotogrammi del banco (F7.35b): iOS 26 non lo pubblica.
   */
  const val SquashReach = 0.3f

  /** F7.35b · La parte dello schiacciamento che arriva al contenuto (l'icona): un quarto, così resta leggibile. */
  const val SquashContentShare = 0.25f

  /**
   * M2 · Il tetto dell'allungamento dell'engine 3 ([FluidPressFollow.Button]) sul vetro Liquid, per lato, in lati corti
   * della taglia premuta: sotto il margine della cattura del gel (`FluidGlassPressGeometry.margin`, 0,17 · (1 + crescita)
   * lati corti per lato), così il vetro allungato non viene mai tagliato dal suo nodo. Nell'engine 3 l'allungamento era
   * lineare e senza tetto (il layer del vetro di prima lo portava tutto); qui lo stesso fino al tetto, che un tondo da
   * 44 dp tocca a ~200 dp di strada del dito.
   */
  const val ButtonStretchReach = 0.3f
}

/**
 * M2 · Come il vetro Liquid premuto segue il dito (la scelta di Alessio del 28/11, «tasti trascinati»).
 *
 * Due modi, decisi da chi crea la pressione ([FluidPressState.follow]); l'aspetto (crescita, luce, il vetro che si
 * schiarisce, la sfocatura del simbolo, le molle della pressione) è lo stesso per tutti e due:
 */
internal enum class FluidPressFollow {
  /**
   * **Un tasto da solo** (l'indietro, i tondi, un tasto con scritta), di serie: la fisica del movimento dell'engine 3, cioè
   * di LibrePods. La deriva è `m · tanh(0,05 · strada / m)` asse per asse (5% della strada all'inizio, mai oltre il lato
   * corto `m`), l'allungamento nel verso del dito `0,1 · |strada| / M` sulla scala (`M` il lato lungo), senza la
   * flessione della velocità; al rilascio la strada torna con la molla critica (1; 300), senza rimbalzo. Vedi
   * [fluidPressTransform], che è la stessa formula per il vetro di prima.
   */
  Button,

  /**
   * **La capsula di un gruppo di tasti** (un gruppo della barra, come il «+» di WWDC25 219): l'elastico di F7.23, la
   * capsula intera che segue il dito molto più di un tasto da solo (0,3 lati corti in 1,7 lati di strada, B4), con la
   * flessione dalla velocità e il ritorno con un rimbalzo.
   */
  Capsule,
}

/**
 * F7.35 · Lo spazio di un vetro premuto: dal suo centro **fermo** ai quattro bordi della vista che lo ritaglia, in pixel
 * (lo schermo, per una pagina a tutto schermo), e i raggi dei quattro angoli arrotondati dello schermo (zero se la vista
 * non ne tocca uno, o sotto Android 12). Lo legge [FluidPressPlacementNode] al contatto. Puro dato.
 */
@Immutable
internal data class FluidPressRoom(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val topLeftRadius: Float = 0f,
  val topRightRadius: Float = 0f,
  val bottomRightRadius: Float = 0f,
  val bottomLeftRadius: Float = 0f,
)

/**
 * F7.35 · Lo spostamento [d] del centro su un asse, tenuto fra [lo] e [hi] (gli spostamenti con cui il vetro tocca i due
 * bordi). Identità lontano dai bordi; nella fascia [knee] prima di un bordo cede con `tanh` (pendenza 1 all'ingresso) e
 * non lo raggiunge mai. La fascia non supera lo spazio fra il riposo e il bordo, così un vetro fermo resta dov'è anche
 * a filo del bordo. Se il vetro cresciuto esce già da fermo ([hi] negativo o [lo] positivo) si sposta dentro di quanto
 * esce: è il tasto che **cresce verso l'interno**. Più largo dello spazio: al centro. Continua in tutti gli argomenti.
 * Pura.
 *
 * Dalla F7.35b la posa la usa senza fascia ([knee] zero): il vetro arriva al bordo e ci si schiaccia ([keptIn]).
 */
internal fun fluidPressEdgeClamp(d: Float, lo: Float, hi: Float, knee: Float): Float {
  if (!d.isFinite() || !lo.isFinite() || !hi.isFinite()) return d
  if (lo > hi) return (lo + hi) / 2f
  val span = hi - lo
  val wHi = minOf(knee, max(hi, 0f), span)
  val wLo = minOf(knee, max(-lo, 0f), span)
  val upper = hi - wHi
  val lower = lo + wLo
  return when {
    d > upper -> if (wHi > 0f) upper + wHi * tanh((d - upper) / wHi) else hi
    d < lower -> if (wLo > 0f) lower - wLo * tanh((lower - d) / wLo) else lo
    else -> d
  }
}

/**
 * F7.35 · [drift], lo spostamento del centro di un vetro premuto, tenuto in modo che il vetro (una capsula di mezzi
 * lati [halfX] e [halfY], quelli premuti) resti intero dentro lo spazio: sui quattro bordi con [fluidPressEdgeClamp],
 * e negli angoli arrotondati dello schermo con il tondo dell'angolo del vetro dentro quello dello schermo. Ciò che esce
 * già da fermo (mezzi lati [restHalfX] e [restHalfY], posato così da chi lo usa) può uscire quanto da fermo, non di più.
 * Lontano da bordi e angoli restituisce [drift] stesso. Pura.
 */
internal fun FluidPressRoom.keep(
  drift: Offset,
  halfX: Float,
  halfY: Float,
  restHalfX: Float,
  restHalfY: Float,
  knee: Float,
): Offset {
  val l = max(left, restHalfX)
  val t = max(top, restHalfY)
  val r = max(right, restHalfX)
  val b = max(bottom, restHalfY)
  var x = fluidPressEdgeClamp(drift.x, halfX - l, r - halfX, knee)
  var y = fluidPressEdgeClamp(drift.y, halfY - t, b - halfY, knee)
  val corner = min(halfX, halfY)
  val restCorner = min(restHalfX, restHalfY)
  for (k in 0 until 4) {
    val radius = when (k) {
      0 -> topLeftRadius
      1 -> topRightRadius
      2 -> bottomRightRadius
      else -> bottomLeftRadius
    }
    if (!(radius > corner)) continue
    val sx = if (k == 1 || k == 2) 1f else -1f
    val sy = if (k >= 2) 1f else -1f
    // Il centro dell'arco dello schermo e quello del tondo dell'angolo del vetro, dal centro fermo del vetro.
    val ax = sx * ((if (sx > 0f) r else l) - radius)
    val ay = sy * ((if (sy > 0f) b else t) - radius)
    val gx = x + sx * (halfX - corner)
    val gy = y + sy * (halfY - corner)
    if (sx * (gx - ax) <= 0f || sy * (gy - ay) <= 0f) continue
    // Quanto il vetro fermo entrava già nell'angolo: quello resta permesso.
    val rx = sx * (restHalfX - restCorner) - ax
    val ry = sy * (restHalfY - restCorner) - ay
    val restInside = sx * rx > 0f && sy * ry > 0f
    val restPoke = if (restInside) kotlin.math.hypot(rx, ry) + restCorner - radius else 0f
    val limit = radius - corner + max(restPoke, 0f)
    val dx = gx - ax
    val dy = gy - ay
    val distance = kotlin.math.hypot(dx, dy)
    if (distance <= limit || !(distance > 0f)) continue
    val k2 = limit / distance
    x += ax + dx * k2 - gx
    y += ay + dy * k2 - gy
  }
  return if (x == drift.x && y == drift.y) drift else Offset(x, y)
}

/**
 * F7.35b · La spinta del dito oltre il bordo: lo spostamento [drift] che il vetro (mezzi lati [halfX], [halfY]) chiederebbe
 * oltre lo spazio, verso fuori, in pixel; zero se il vetro ci sta. **Solo quella del dito**: il vetro che crescendo uscirebbe
 * da fermo si sposta dentro ([fluidPressEdgeClamp]) e non si schiaccia, e un vetro posato fuori da chi lo usa può uscire
 * quanto da fermo. Negli angoli arrotondati vale lo spostamento che l'arco toglie, se il dito tira verso di lui. [held] è
 * lo spostamento già tenuto dentro ([keep] senza fascia). Pura.
 */
internal fun FluidPressRoom.push(
  drift: Offset,
  halfX: Float,
  halfY: Float,
  restHalfX: Float,
  restHalfY: Float,
  held: Offset,
): Offset {
  val l = max(left, restHalfX)
  val t = max(top, restHalfY)
  val r = max(right, restHalfX)
  val b = max(bottom, restHalfY)
  fun along(d: Float, lo: Float, hi: Float): Float = when {
    lo > hi -> 0f
    d > max(hi, 0f) -> d - max(hi, 0f)
    d < min(lo, 0f) -> d - min(lo, 0f)
    else -> 0f
  }
  val px = along(drift.x, halfX - l, r - halfX)
  val py = along(drift.y, halfY - t, b - halfY)
  // L'arco dell'angolo: quanto la proiezione sull'arco ha tolto dopo i lati, verso fuori.
  val sideX = fluidPressEdgeClamp(drift.x, halfX - l, r - halfX, 0f)
  val sideY = fluidPressEdgeClamp(drift.y, halfY - t, b - halfY, 0f)
  val arcX = sideX - held.x
  val arcY = sideY - held.y
  val outward = arcX * drift.x + arcY * drift.y > 0f
  return Offset(px + if (outward) arcX else 0f, py + if (outward) arcY else 0f)
}

/**
 * F7.35b · Quanto il vetro cede lungo una spinta [push] (pixel) contro un bordo, con [extent] il suo mezzo lato in quella
 * direzione: l'elastico p·d/(d + p) con d = SquashReach · extent. Pendenza 1 al contatto, quindi il lato verso il bordo si
 * posa senza scalino e il vetro continua per un poco verso il bordo mentre si appiattisce; non arriva mai a d. Il fattore è
 * il mezzo lato schiacciato diviso per quello di prima. Pura.
 */
internal fun fluidPressSquash(push: Float, extent: Float): Float {
  if (!(push > 0f) || !(extent > 0f)) return 1f
  val reach = FluidGel.SquashReach * extent
  val give = push * reach / (reach + push)
  return ((extent - give) / extent).coerceIn(1f - FluidGel.SquashReach, 1f)
}

/**
 * F7.35b · La posa tenuta dentro [room], che **si schiaccia contro il bordo** (la scelta di Alessio del 28/11, B):
 *
 *  * finché il vetro non tocca un bordo la posa è quella di sempre, al bit (la stessa istanza);
 *  * quando il dito lo spinge oltre, il lato verso il bordo resta appoggiato al bordo (o all'arco dell'angolo dello
 *    schermo) e il vetro si appiattisce lungo la spinta e si allarga lungo il bordo, con l'area di prima: la flessione di
 *    F7.23 composta con uno schiacciamento simmetrico k·n·nᵀ + (1/k)·t·tᵀ ([fluidPressSquash]). Nell'angolo la spinta è
 *    diagonale e il vetro si schiaccia contro tutti e due i lati. La forma è la parte simmetrica della composizione
 *    (√(T·Tᵀ)), esatta per il tondo: lo shader riceve la stessa matrice di sempre;
 *  * il vetro che crescendo uscirebbe da fermo si sposta dentro senza schiacciarsi (F7.35);
 *  * il contenuto si schiaccia solo per [FluidGel.SquashContentShare] ([FluidGelPose.contentX]).
 *
 * I mezzi lati sono quelli del tondo flesso più il rigonfiamento verso il dito, per eccesso. Pura.
 */
internal fun FluidGelPose.keptIn(room: FluidPressRoom?, width: Float, height: Float): FluidGelPose {
  if (room == null || !(width > 0f) || !(height > 0f)) return this
  val restX = width / 2f
  val restY = height / 2f
  val hx = restX * scaleX + abs(tip.x)
  val hy = restY * scaleY + abs(tip.y)
  val held = room.keep(drift, hx, hy, restX, restY, knee = 0f)
  val push = room.push(drift, hx, hy, restX, restY, held)
  val strength = push.getDistance()
  if (!(strength > 0f)) return if (held == drift) this else copy(drift = held)
  val nx = push.x / strength
  val ny = push.y / strength
  val k = fluidPressSquash(strength, kotlin.math.hypot(hx * nx, hy * ny))
  if (!(k < 1f)) return if (held == drift) this else copy(drift = held)
  // Lo schiacciamento S (simmetrico, determinante 1) dopo la flessione F, l'inversa di quella della posa.
  val inv = 1f / k
  val sxx = k * nx * nx + inv * ny * ny
  val sxy = (k - inv) * nx * ny
  val syy = k * ny * ny + inv * nx * nx
  val fxx = invYY
  val fxy = -invXY
  val fyy = invXX
  val txx = sxx * fxx + sxy * fxy
  val txy = sxx * fxy + sxy * fyy
  val tyx = sxy * fxx + syy * fxy
  val tyy = sxy * fxy + syy * fyy
  // M = T·Tᵀ, P = √M = (M + I) / √(tr M + 2) col determinante 1, e la posa porta l'inversa di P.
  val mxx = txx * txx + txy * txy
  val mxy = txx * tyx + txy * tyy
  val myy = tyx * tyx + tyy * tyy
  val norm = 1f / kotlin.math.sqrt(mxx + myy + 2f)
  val pxx = (mxx + 1f) * norm
  val pxy = mxy * norm
  val pyy = (myy + 1f) * norm
  val flat = copy(invXX = pyy, invXY = -pxy, invYY = pxx)
  val kept = room.keep(drift, restX * flat.scaleX + abs(tip.x), restY * flat.scaleY + abs(tip.y), restX, restY, knee = 0f)
  val share = (1f - FluidGel.SquashContentShare).toDouble()
  val contentX = Math.pow((scaleX / flat.scaleX).toDouble(), share).toFloat()
  val contentY = Math.pow((scaleY / flat.scaleY).toDouble(), share).toFloat()
  return flat.copy(drift = kept, contentX = contentX, contentY = contentY)
}

/**
 * F7.35b · [keptIn] per la trasformazione storica ([fluidPressTransform]), su un vetro largo [width] e alto [height]: il
 * layer ha solo le due scale, quindi lo schiacciamento è asse per asse (kx/ky e ky/kx: area costante; contro due lati
 * insieme resta tenuto e non si deforma), e il contenuto, che sta nello stesso layer, si schiaccia col vetro.
 */
internal fun FluidPressTransform.keptIn(room: FluidPressRoom?, width: Float, height: Float): FluidPressTransform {
  if (room == null || !(width > 0f) || !(height > 0f)) return this
  val drift = Offset(translationX, translationY)
  val restX = width / 2f
  val restY = height / 2f
  val hx = restX * scaleX
  val hy = restY * scaleY
  val held = room.keep(drift, hx, hy, restX, restY, knee = 0f)
  val push = room.push(drift, hx, hy, restX, restY, held)
  if (push == Offset.Zero) return if (held == drift) this else copy(translationX = held.x, translationY = held.y)
  val kx = fluidPressSquash(abs(push.x), hx)
  val ky = fluidPressSquash(abs(push.y), hy)
  val sx = scaleX * kx / ky
  val sy = scaleY * ky / kx
  val kept = room.keep(drift, restX * sx, restY * sy, restX, restY, knee = 0f)
  return FluidPressTransform(sx, sy, kept.x, kept.y)
}

/**
 * F7.35 · [fluidPressTransform] con la pressione di adesso di [this], tenuta dentro lo schermo ([FluidPressState.room]).
 * [drawnWidth] e [drawnHeight] sono la taglia di ciò che si disegna premuto, se è più piccola del nodo (la lente dentro
 * il bersaglio da 48 dp).
 */
internal fun FluidPressState.pressTransform(
  width: Float,
  height: Float,
  dp: Float,
  reduced: Boolean = reducedMotion,
  drawnWidth: Float = width,
  drawnHeight: Float = height,
): FluidPressTransform =
  fluidPressTransform(feedback, progress, lean, width, height, dp, reduced).keptIn(room, drawnWidth, drawnHeight)

/**
 * F7.35 · Dice a [press] dove sta il vetro che disegna: va sul nodo del vetro **fermo**, a sinistra del layer della
 * pressione (o, con [touchTarget], sul bersaglio che disegna la lente in `visualBounds`). Non ha richiami di layout né
 * di disegno: al contatto la pressione gli chiede lo spazio ([FluidPressState.room]), e basta.
 */
internal fun Modifier.fluidPressPlacement(press: FluidPressState, touchTarget: Boolean = false): Modifier =
  this then FluidPressPlacementElement(press, touchTarget)

private data class FluidPressPlacementElement(
  val press: FluidPressState,
  val touchTarget: Boolean,
) : ModifierNodeElement<FluidPressPlacementNode>() {
  override fun create() = FluidPressPlacementNode(press, touchTarget)

  override fun update(node: FluidPressPlacementNode) {
    node.update(press, touchTarget)
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidPressPlacement"
  }
}

internal class FluidPressPlacementNode(
  private var press: FluidPressState,
  private var touchTarget: Boolean,
) : Modifier.Node(), ModifierLocalModifierNode {

  override fun onAttach() {
    press.place(this)
  }

  override fun onDetach() {
    press.unplace(this)
  }

  fun update(press: FluidPressState, touchTarget: Boolean) {
    this.touchTarget = touchTarget
    if (press === this.press) return
    if (isAttached) this.press.unplace(this)
    this.press = press
    if (isAttached) press.place(this)
  }

  /**
   * Lo spazio di adesso, o null se il nodo non è posato. Fuori da un fotogramma: al contatto.
   *
   * M2 (la scelta di Alessio del 28/11): il vetro si tiene dentro e si schiaccia contro il bordo **solo dentro un
   * contenitore che ritaglia** (un foglio, un popover, un avviso: [fluidPressClip]). In una pagina il bordo dello schermo
   * non lo tiene: il tasto si muove come nell'engine 3, e la sua deriva piccola lo lascia uscire di poco al più.
   */
  fun measure(): FluidPressRoom? {
    if (!isAttached) return null
    if (ModifierLocalFluidPressClip.current == null) return null
    // Il nodo è a sinistra dei layer della pressione: le sue coordinate sono quelle del vetro fermo.
    val here = runCatching { requireLayoutCoordinates() }.getOrNull() ?: return null
    if (!here.isAttached) return null
    val root = here.findRootCoordinates()
    val width = root.size.width.toFloat()
    val height = root.size.height.toFloat()
    if (!(width > 0f) || !(height > 0f)) return null
    val lens = if (touchTarget) press.visualBounds else null
    val local = lens?.center ?: Offset(here.size.width / 2f, here.size.height / 2f)
    val center = root.localPositionOf(here, local)
    if (!center.x.isFinite() || !center.y.isFinite()) return null
    val corners = fluidPressScreenCorners(requireView(), root)
    var left = 0f
    var top = 0f
    var right = width
    var bottom = height
    var topLeft = corners?.topLeft ?: 0f
    var topRight = corners?.topRight ?: 0f
    var bottomRight = corners?.bottomRight ?: 0f
    var bottomLeft = corners?.bottomLeft ?: 0f
    // Dentro un contenitore che ritaglia (un foglio, un avviso, un popover) vale la sua forma: dove il suo angolo sta
    // su quello dello schermo vale il più tondo dei due, altrove il suo.
    val clip = ModifierLocalFluidPressClip.current?.area(root)
    if (clip != null) {
      val box = clip.bounds
      fun near(a: Float, b: Float) = abs(a - b) <= 1f
      topLeft = if (near(box.left, 0f) && near(box.top, 0f)) max(topLeft, clip.radii.topLeft) else clip.radii.topLeft
      topRight = if (near(box.right, width) && near(box.top, 0f)) max(topRight, clip.radii.topRight) else clip.radii.topRight
      bottomRight = if (near(box.right, width) && near(box.bottom, height)) max(bottomRight, clip.radii.bottomRight)
        else clip.radii.bottomRight
      bottomLeft = if (near(box.left, 0f) && near(box.bottom, height)) max(bottomLeft, clip.radii.bottomLeft)
        else clip.radii.bottomLeft
      left = max(left, box.left)
      top = max(top, box.top)
      right = min(right, box.right)
      bottom = min(bottom, box.bottom)
    }
    return FluidPressRoom(
      left = center.x - left,
      top = center.y - top,
      right = right - center.x,
      bottom = bottom - center.y,
      topLeftRadius = topLeft,
      topRightRadius = topRight,
      bottomRightRadius = bottomRight,
      bottomLeftRadius = bottomLeft,
    )
  }
}

/**
 * F7.35 · Dichiara che questo contenitore ritaglia il suo contenuto alla forma [shape] (un foglio, un avviso, un
 * popover): un vetro premuto e trascinato là dentro resta dentro quella forma, oltre che dentro lo schermo. Va subito
 * prima del `.clip(shape)` del contenitore. Non disegna e non ha richiami: il vetro lo legge al contatto
 * ([FluidPressPlacementNode]). Un `ModifierLocal` e non un `CompositionLocal`, come il contenitore delle forme
 * concentriche: il riquadro si sa solo al layout.
 */
internal fun Modifier.fluidPressClip(shape: Shape): Modifier = this then FluidPressClipElement(shape)

/** Il contenitore che ritaglia più vicino sopra un nodo. */
internal val ModifierLocalFluidPressClip = modifierLocalOf<FluidPressClipNode?> { null }

/** Il riquadro di un contenitore che ritaglia, nelle coordinate della radice, e i raggi dei suoi angoli in pixel. */
internal class FluidPressClipArea(val bounds: Rect, val radii: FluidCornerRadii)

private data class FluidPressClipElement(val shape: Shape) : ModifierNodeElement<FluidPressClipNode>() {
  override fun create() = FluidPressClipNode(shape)

  override fun update(node: FluidPressClipNode) {
    node.shape = shape
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidPressClip"
  }
}

internal class FluidPressClipNode(var shape: Shape) : Modifier.Node(), ModifierLocalModifierNode {
  override val providedValues: ModifierLocalMap = modifierLocalMapOf(ModifierLocalFluidPressClip to this)

  /** Dove ritaglia adesso, in [root]; null se non è posato. */
  fun area(root: LayoutCoordinates): FluidPressClipArea? {
    if (!isAttached) return null
    val here = runCatching { requireLayoutCoordinates() }.getOrNull()?.takeIf { it.isAttached } ?: return null
    val size = Size(here.size.width.toFloat(), here.size.height.toFloat())
    if (!(size.width > 0f) || !(size.height > 0f)) return null
    return FluidPressClipArea(
      bounds = root.localBoundingBoxOf(here, clipBounds = false),
      radii = cornerRadiiOf(shape, size, requireDensity(), requireLayoutDirection()),
    )
  }
}

/**
 * I raggi degli angoli arrotondati dello schermo (`displayCornerRadii`, quelli del gesto indietro delle pagine), se la
 * vista radice [root] copre la finestra intera; null altrimenti: una vista che non arriva agli angoli ritaglia comunque
 * le sue cose al proprio rettangolo.
 */
private fun fluidPressScreenCorners(view: View, root: LayoutCoordinates): FluidPageCorners? {
  val window = view.rootView
  val origin = root.positionInWindow()
  if (abs(origin.x) > 0.5f || abs(origin.y) > 0.5f) return null
  if (abs(root.size.width - window.width) > 1 || abs(root.size.height - window.height) > 1) return null
  return displayCornerRadii(window).takeUnless { it.isZero }
}

/**
 * La deriva del gel (F7.23): la strada del dito [lean] passa dall'elastico di iOS ([FluidGel.RubberBandC]) sulla sua
 * **lunghezza**, e il verso resta quello del dito. Radiale: non c'è più un riquadro (F6.1 faceva `tanh` asse per asse, e
 * in diagonale il vetro andava 1,41 volte più lontano che in orizzontale, dentro un quadrato). Cresce sempre meno senza
 * fermarsi: la pendenza è [FluidGel.RubberBandC] all'origine e scende come `1/(1 + x·c/d)²`, senza mai arrivare a zero.
 * Il valore resta sotto `reach · short`, che è il margine che serve al nodo di chi lo disegna. Pura.
 */
internal fun fluidGelDrift(lean: Offset, short: Float, reach: Float): Offset {
  val distance = lean.getDistance()
  if (!(distance > 0f) || !(short > 0f) || !(reach > 0f)) return Offset.Zero
  val d = reach * short
  val moved = (1f - 1f / (distance * FluidGel.RubberBandC / d + 1f)) * d
  return lean * (moved / distance)
}

/** Il blur segue contatto e distacco anche durante un nuovo tocco a metà rientro. */
internal suspend fun FluidPressState.animateIconBlur(amount: Animatable<Float, AnimationVector1D>) {
  snapshotFlow { motion.held }.collectLatest { held ->
    val target = if (held) 1f else 0f
    if (amount.value != target) amount.animateTo(target, if (held) FluidGel.BlurIn else FluidGel.BlurOut)
  }
}

/** Scala del contenuto e matrice simmetrica inversa della sola flessione. Il filo usa pixel di schermo. */
internal data class FluidGelPose(
  val growth: Float, val invXX: Float, val invXY: Float, val invYY: Float,
  val tip: Offset, val drift: Offset,
  /**
   * F7.35b · Quanto il contenuto (l'icona) disfa lo schiacciamento contro un bordo, asse per asse: 1 senza schiacciamento.
   * Il vetro si schiaccia tutto, il contenuto solo per [FluidGel.SquashContentShare] (vedi [keptIn]).
   */
  val contentX: Float = 1f, val contentY: Float = 1f,
) {
  // Proiezioni sui due assi del layer di contenuto e dei pezzi di un campo multiplo.
  val scaleX get() = growth * kotlin.math.hypot(invYY, invXY)
  val scaleY get() = growth * kotlin.math.hypot(invXX, invXY)
  /** F7.35b · La scala del contenuto: quella del vetro, con lo schiacciamento contro il bordo in buona parte disfatto. */
  val contentScaleX get() = scaleX * contentX
  val contentScaleY get() = scaleY * contentY
  val transform get() = FluidPressTransform(scaleX, scaleY, drift.x, drift.y)

  companion object {
    val Identity = FluidGelPose(1f, 1f, 0f, 1f, Offset.Zero, Offset.Zero)
  }
}

/** Incremento uniforme effettivo del campo e del suo margine di cattura. */
internal fun fluidGelGrowth(feedback: FluidPressFeedback, width: Float, height: Float, dp: Float): Float {
  if (min(width, height) <= 0f) return 0f
  if (feedback == FluidPressFeedback.ExpandRound) return min(FluidGel.RoundGrowth, feedback.longSideCapDp * dp / max(width, height))
  return fluidPressGrowth(feedback, width, height, dp)
}

/**
 * La posa del gel premuto: crescita, flessione, rigonfiamento verso il dito e deriva. Il tetto 1,2 è della flessione
 * rispetto alla taglia premuta. La crescita uniforme è una scelta indipendente.
 *
 * Dalla correzione F7.23 (25/11, il video di Alessio sul Play da 62 dp del Tab S9):
 *
 *  * **la deriva** è [fluidGelDrift]: l'elastico di iOS sulla lunghezza della strada del dito, radiale, verso
 *    [driftReach] lati corti senza mai arrivarci. In F6.1 era `0,25 · short · tanh(1,6 · lean / short)` **asse per
 *    asse**: in un lato di strada il vetro era già al 92% del tetto e poi stava fermo, dentro un quadrato (il «riquadro»);
 *  * **la flessione** ha un asse che è la somma di due vettori continui: la **tirata** verso il dito ([lean] per
 *    [FluidGel.PullFlex]: il gel tirato resta allungato verso il dito anche a dito fermo, come il tenuto di Apple in B4
 *    e come i tasti di prima) e la **velocità filtrata** ([speed], vedi `FluidPressState.fingerSpeed`). In F6.1 era la
 *    sola velocità di un evento, che a ogni evento cambiava verso. L'asse è una direzione senza verso (la matrice di
 *    `u` e di `−u` è la stessa), e dove il vettore si annulla la flessione è l'identità: la matrice è continua ovunque.
 */
internal fun fluidGelPose(
  feedback: FluidPressFeedback, progress: Float, lean: Offset, speed: Offset, finger: Offset,
  width: Float, height: Float, dp: Float, reduced: Boolean,
  driftReach: Float = FluidGel.DriftReach,
  edges: FluidPressRoom? = null,
  follow: FluidPressFollow = FluidPressFollow.Capsule,
): FluidGelPose {
  val short = min(width, height)
  val long = max(width, height)
  if (progress == 0f && edges == null && (reduced || !feedback.followsFinger || short <= 0f || (lean == Offset.Zero && speed == Offset.Zero))) {
    return FluidGelPose.Identity
  }
  val growth = if (short > 0f && !feedback.expands) feedback.pressedScale - 1f else fluidGelGrowth(feedback, width, height, dp)
  val delta = growth * (if (reduced) ReducedAmplitude else 1f) * progress
  // B4: fino al 2,7% sotto riposo. Pendenza continua a zero.
  val size = 1f + if (!reduced && feedback.expands && delta < 0f) 0.027f * tanh(delta / 0.027f) else delta
  if (reduced || !feedback.followsFinger || short <= 0f) {
    return FluidGelPose(size, 1f, 0f, 1f, Offset.Zero, Offset.Zero).keptIn(edges, width, height)
  }
  // Il testo delle capsule lunghe resta agganciato al centro. Riserviamo il 3% della corsa al rigonfiamento locale.
  val room = (FluidGel.MaxStretch - 1f) * short / long
  val toward = Offset((finger.x - width / 2f).coerceIn(-width / 2f, width / 2f),
    (finger.y - height / 2f).coerceIn(-height / 2f, height / 2f))
  val tip = toward / max(short / 2f, toward.getDistance()) * (short * room * 0.075f * progress.coerceIn(0f, 1f))
  if (follow == FluidPressFollow.Button) return fluidGelButtonPose(size, lean, width, height, driftReach, tip, edges)
  val drift = fluidGelDrift(lean, short, driftReach)
  // La tirata e la velocità nella stessa unità: la velocità come in F6.1 (`speed / 4 lati`), la tirata in lati di strada.
  val flex = lean * (FluidGel.PullFlex / short) + speed / (short * 4f)
  val flexLength = flex.getDistance()
  val axis = if (flexLength > 0f) flex / flexLength else Offset.Zero
  val stretch = 1f + room * 0.82f * tanh(flexLength)
  val across = 1f / stretch
  // F7.35: il vetro premuto e trascinato resta dentro lo schermo (e dentro la vista che lo ritaglia).
  return FluidGelPose(size, stretch + (across - stretch) * axis.x * axis.x,
    (across - stretch) * axis.x * axis.y, stretch + (across - stretch) * axis.y * axis.y, tip, drift).keptIn(edges, width, height)
}

/**
 * M2 · La posa di un tasto da solo ([FluidPressFollow.Button]): le formule dell'engine 3 ([fluidPressTransform], quelle di
 * LibrePods) sul vetro Liquid, con la crescita [size] di oggi.
 *
 *  * **Deriva** `c · tanh(0,05 · strada / c)` su ciascun asse, con `c` il lato corto (l'engine 3, al bit). Per un pezzo
 *    **fuso** in un grappolo ([driftReach] sotto [FluidGel.DriftReach]) `c` è `driftReach` lati corti: la stessa pendenza
 *    all'inizio, e mai oltre il margine del nodo del grappolo.
 *  * **Allungamento** `0,1 · |cos θ · strada.x| / M · min(w/h, 1)` sulla scala in x, e l'analogo in y (`M` il lato lungo):
 *    il vetro si allunga nel verso del dito e non si stringe di traverso. Fino a [FluidGel.ButtonStretchReach] per lato.
 *    La matrice della posa ha determinante uno, quindi la scala delle due assi è `√(sx·sy)` per la sola flessione
 *    `diag(√(sx/sy), √(sy/sx))`: i lati disegnati sono esattamente `sx` e `sy`, come nel layer dell'engine 3.
 *  * Niente flessione dalla velocità, niente tirata a ellisse: la forma segue solo la strada.
 *
 * Il rigonfiamento verso il dito ([tip]) e il bordo dei contenitori che ritagliano ([edges]) restano quelli di oggi. Pura.
 */
internal fun fluidGelButtonPose(
  size: Float, lean: Offset, width: Float, height: Float, driftReach: Float, tip: Offset, edges: FluidPressRoom?,
): FluidGelPose {
  val short = min(width, height)
  val long = max(width, height)
  val cap = if (driftReach < FluidGel.DriftReach) driftReach * short else short
  val drift = Offset(cap * tanh(LeanGain * lean.x / cap), cap * tanh(LeanGain * lean.y / cap))
  val distance = lean.getDistance()
  val ex: Float
  val ey: Float
  if (distance > 0f) {
    val cos = lean.x / distance
    val sin = lean.y / distance
    ex = min(StretchGain * abs(cos * lean.x / long) * min(width / height, 1f), FluidGel.ButtonStretchReach * short / width * size)
    ey = min(StretchGain * abs(sin * lean.y / long) * min(height / width, 1f), FluidGel.ButtonStretchReach * short / height * size)
  } else {
    ex = 0f
    ey = 0f
  }
  val sx = size + ex
  val sy = size + ey
  if (!(sx > 0f) || !(sy > 0f)) return FluidGelPose(size, 1f, 0f, 1f, tip, drift).keptIn(edges, width, height)
  val along = kotlin.math.sqrt(sx / sy)
  // La matrice della posa porta l'inversa della flessione: invXX in y, invYY in x (vedi [FluidGelPose.scaleX]).
  return FluidGelPose(kotlin.math.sqrt(sx * sy), 1f / along, 0f, along, tip, drift).keptIn(edges, width, height)
}

internal fun FluidPressState.gelPose(width: Float, height: Float, density: Float, reduced: Boolean = reducedMotion,
  value: Float = progress, driftReach: Float = FluidGel.DriftReach) =
  fluidGelPose(feedback, value, lean, fingerSpeed, glow, width, height, density, reduced, driftReach, room, follow)

/** La scala massima di un tasto con testo: `StyledButton.kt:95`. */
internal const val TextMaxScale = 0.10f

/** La crescita storica del tondo fuori dal campo Liquid: `StyledIconButton.kt:160`, `lerp(1f, 1.5f, progress)`. */
internal const val RoundMaxScale = 0.5f

/** Il tetto della crescita del lato lungo di un tasto con testo: vedi [fluidPressGrowth]. */
internal const val TextLongSideCapDp = 16f

/**
 * Il tetto della crescita del diametro di un tasto tondo: 24 dp in tutto, 12 per lato.
 *
 * Il numero non e' libero. **Fino a 48 dp la regola di LibrePods deve restare intera**: un tasto da
 * 44 dp cresce di 22 dp (x1,5) e uno da 48 di 24, quindi il tetto non puo' stare sotto i 24, e 24
 * e' il piu' piccolo che non cambia niente per i tasti che l'engine ha sempre avuto (40, 44, e il
 * bersaglio da 48). Un tetto piu' basso accorcerebbe anche loro; uno piu' alto lascerebbe correre i
 * dischi grandi. Con 24 c'e' pure il margine per l'arrotondamento dei pixel: 44 dp a densita' 2,625
 * sono 115,5 px, misurati 116, e il tetto in px (63) sta comunque ben sopra il 50% (58).
 *
 * Oltre i 48 dp la crescita **resta di 24 dp**, 12 per lato, qualunque sia il tasto: i dischi del
 * trasporto di un player (62 e 76 dp) arrivano a 86 e 100 dp invece di 93 e 114, e con 16 dp fra
 * loro non si toccano. Non e' un numero che garantisca niente a ogni distanza: a 10 dp dal vicino
 * restano 2 dp di sovrapposizione, a 8 dp quattro. Sono i 12 dp per lato che un tasto da 48 dp ha
 * sempre avuto, e che nessuno ha mai trovato troppi; un tasto che deve stare piu' stretto passa a
 * una taglia piu' piccola, o a un `FluidPressFeedback.ExpandRound.copy(longSideCapDp = ...)`.
 *
 * (Un tetto che lasci intero il 44 e tenga il 76 a 8 dp dal vicino non esiste: il 44, da solo, esce
 * di 11 dp per lato.)
 */
internal const val RoundLongSideCapDp = 24f

/** Con le animazioni ridotte un pulsante cresce la meta': risponde, ma senza muoversi molto. */
internal const val ReducedAmplitude = 0.5f

/** Il guadagno iniziale della deriva: `initialDerivative`, `StyledButton.kt:238`. */
internal const val LeanGain = 0.05f

/** Quanto si allunga per unita' di strada: `maxDragScale`, `StyledButton.kt:245`. */
internal const val StretchGain = 0.1f

/**
 * Non fa piu' niente (3.0). Fino alla 2.13 diceva ai pulsanti sotto di essere "del dito" gia' al
 * tocco invece che dopo 100 ms, per la chrome in cui non scorre niente. Dalla 3.0 ogni pulsante e'
 * premuto **al contatto** e il dito che scende su di lui e' suo fino al sollevamento
 * ([FluidPressGrip.HoldsFinger]), quindi non c'e' piu' un'attesa da azzerare ne' una lista da non
 * attraversare. Resta dichiarato perche' le app che lo davano alla loro chrome compilino: si puo'
 * togliere, e se ne andra'.
 */
@Deprecated(
  "Non ha nessun effetto dalla 3.0: ogni pulsante e' premuto al contatto. Si puo' togliere.",
)
val LocalFluidPressImmediate = compositionLocalOf { false }
