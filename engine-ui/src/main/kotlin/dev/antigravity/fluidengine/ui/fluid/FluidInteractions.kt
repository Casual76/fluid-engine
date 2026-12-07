package dev.antigravity.fluidengine.ui.fluid

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.onLongClick as semanticsOnLongClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics

/**
 * Press feedback in the shape Apple gives it: the element itself answers the finger.
 *
 * Deliberately different from the Material default in three ways, each of which is a reason the
 * previous treatment read as "off":
 *
 *  * **No ripple.** A ripple announces a touch point; a change of size announces that the *thing you
 *    touched* responded. The second is what makes a surface feel physical.
 *  * **No shape morphing here.** Animating a corner radius from a screen forces a re-clip every
 *    frame and makes the element's silhouette wobble against its neighbours. Since 1.9.0 shape
 *    morphing exists, but it lives in ONE place — Fluid-physics
 *    ([dev.antigravity.fluidengine.ui.fluidphysics]) — which earns it with its own discipline: the
 *    layer clip never chases the shape (the shader's alpha mask sculpts the silhouette), and the
 *    morph is transient by contract (at rest the surface holds one stable Shape instance). A
 *    corner radius animated ad hoc in a screen is still the bug it always was.
 *  * **The press is one thing.** Since 2.11.0 the movement is a [FluidPressState], shared by whoever
 *    drives it and whoever draws it, so the click, the glass and the light all read the same number.
 *
 * Two families of feedback, see [FluidPressFeedback]: surfaces **yield** a few hundredths
 * ([pressedScale], the behaviour this modifier always had), buttons **expand**
 * ([FluidPressFeedback.Expand], what every button of the engine uses since 2.11.0).
 *
 * **Un pulsante e' LibrePods, e tiene il dito (3.0).** Per [FluidPressFeedback.Expand] il puntatore lo
 * guida [fluidButtonGesture]: la pressione, la crescita, la deriva, le vibrazioni sono quelle di
 * LibrePods, che Alessio ha scelto come riferimento. Una cosa no: in LibrePods la pagina scorre sotto
 * un dito partito da un tasto, e in mano non andava. Qui vale la regola della 2.12, senza l'attesa:
 *
 *  * **La pressione parte al contatto**, senza ritardo e senza soglia, in una lista come in una barra.
 *  * **Il dito che scende su un pulsante e' del pulsante fino al sollevamento** ([FluidPressGrip.HoldsFinger],
 *    di serie). Appena si muove oltre un tremito il pulsante consuma i suoi spostamenti, nel passaggio
 *    Main, prima di ogni antenato: una `LazyColumn`, un `verticalScroll`, un pager e il back a
 *    scorrimento non partono. Per scorrere si parte fuori dai pulsanti. Una riga che cede
 *    ([fluidRowPressable], le superfici) non consuma e la lista scorre se il dito parte da lei.
 *  * **Il click** scatta se il dito si solleva sul pulsante piu' un margine di 16 dp, **anche dopo un
 *    trascinamento**. Un tocco fermo e' di `clickable`, come in LibrePods; dopo che il pulsante ha
 *    consumato `clickable` annulla, e il click lo fa il gesto, con lo stesso `PressClick`. Oltre il
 *    margine, solo il rilascio. Tastiera (Invio, Spazio, fuoco), TalkBack e ruolo sono di
 *    `clickable`, e non sono cambiati.
 *  * **Un pulsante in una fila che scorre** (i chip) passa [grip] = [FluidPressGrip.YieldsToScroll]:
 *    non consuma, e appena la fila si prende il gesto il pulsante si scioglie e non clicca.
 *  * **Il click lungo resta** (ai menu serve): scatta se il dito e' rimasto entro lo slop per il tempo
 *    del click lungo, e dopo non c'e' click al rilascio.
 *  * **Tre colpi per tocco**, con le costanti di sistema: [FluidHapticEvent.PressDown] al contatto,
 *    [FluidHapticEvent.PressRelease] al rilascio, [FluidHapticEvent.PressClick] al click, piu' la
 *    grana mentre il dito corre. Vedi [haptic].
 *
 * Le superfici che cedono (card, tessere, [fluidRowPressable]) tengono `clickable` anche per il
 * puntatore e non cambiano: una card non e' qualcosa a cui aggrapparsi mentre si scorre.
 *
 * The transform is applied in the draw phase from state read there, so a press — and a finger
 * dragged across a pressed button — invalidates only this node's drawing: nothing recomposes, and
 * no separate RenderNode is kept alive for every clickable card while it is at rest. Put this
 * modifier *before* the clip and the background of what it presses, or only the content inside
 * them will move.
 *
 * @param pressedScale how far a surface yields, when [feedback] is not given.
 * @param feedback how the element answers the finger. Null keeps the historical behaviour:
 *   `FluidPressFeedback.yielding(pressedScale)`. Since 2.11.0.
 * @param pressState a press shared with whoever *draws* it — a pane of glass reads it in its own
 *   layer, see [glassControlSurface]. Given one, this modifier drives it (press, release, finger,
 *   ticks) and draws no transform of its own; its feedback is the state's, and [feedback] and
 *   [pressedScale] are ignored. Since 2.11.0.
 * @param interactionSource riceve le interazioni di `clickable`: `PressInteraction` (dal contatto, o
 *   dopo il ritardo di `clickable` dentro uno scorrevole), il fuoco, la tastiera. Dalla 3.0 e'
 *   `clickable` e basta, anche per un pulsante: non emette piu' niente di suo. Un pulsante che ha
 *   consumato un trascinamento e poi clicca lo fa senza passare di qui: `clickable` ha mandato un
 *   `Cancel`, e il click e' del gesto.
 * @param grip di chi e' il dito di un pulsante ([FluidPressFeedback.expands]) quando la pagina sotto
 *   vuole scorrere: del pulsante ([FluidPressGrip.HoldsFinger], di serie) o della pagina
 *   ([FluidPressGrip.YieldsToScroll], per un pulsante dentro una fila che scorre). Non conta per una
 *   superficie che cede. Dalla 3.0.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.fluidPressable(
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  pressedScale: Float = FluidPressFeedback.DefaultYieldScale,
  role: androidx.compose.ui.semantics.Role? = null,
  interactionSource: MutableInteractionSource? = null,
  /**
   * Cosa si sente al click; null per un controllo che vibra gia' per conto suo.
   *
   * Per un pulsante che cresce ([FluidPressFeedback.expands]) il default, [FluidHapticEvent.Tap],
   * vuol dire il click di LibrePods, [FluidHapticEvent.PressClick]; un evento diverso (un tasto che
   * apre un menu passa `Open`) lo **sostituisce**, e i colpi del contatto e del rilascio restano.
   * `null` spegne tutto: contatto, rilascio, grana e click, perche' un controllo che ha il suo colpo
   * non deve averne tre in piu'.
   */
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  /**
   * La sagoma in cui mostrare il fuoco da tastiera con un velo dell'accento, oltre al farsi
   * avanti. Serve a chi non ha una superficie propria che si vede avanzare — un segmento, un'icona
   * di vetro — e dove il 3% su un'etichetta non si nota. Null: solo il farsi avanti.
   */
  focusShape: Shape? = null,
  feedback: FluidPressFeedback? = null,
  pressState: FluidPressState? = null,
  /** Cosa si sente quando scatta il click lungo; null per un controllo che ha il suo colpo. */
  longClickHaptic: FluidHapticEvent? = FluidHapticEvent.GestureStart,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
): Modifier = fluidPressableCore(
  onClick = onClick,
  onLongClick = onLongClick,
  enabled = enabled,
  pressedScale = pressedScale,
  role = role,
  interactionSource = interactionSource,
  haptic = haptic,
  focusShape = focusShape,
  feedback = feedback,
  pressState = pressState,
  longClickHaptic = longClickHaptic,
  grip = grip,
)

@Composable
internal fun Modifier.fluidPressableCore(
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  pressedScale: Float = FluidPressFeedback.DefaultYieldScale,
  role: androidx.compose.ui.semantics.Role? = null,
  interactionSource: MutableInteractionSource? = null,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  focusShape: Shape? = null,
  feedback: FluidPressFeedback? = null,
  pressState: FluidPressState? = null,
  longClickHaptic: FluidHapticEvent? = FluidHapticEvent.GestureStart,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  toGlass: ((Offset) -> Offset)? = null,
  onHeldChange: ((Boolean) -> Unit)? = null,
): Modifier {
  if (onClick == null && onLongClick == null) return this

  val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
  // F8.137: evita di allocare un FluidPressState inutilizzato quando il chiamante passa gia' il suo.
  val press = pressState ?: rememberFluidPressState(feedback ?: FluidPressFeedback.yielding(pressedScale))
  val drawsPress = pressState == null
  // Un pulsante — tutto cio' che cresce sotto il dito — risponde al dito dal contatto e se lo tiene
  // (o lo cede alla pagina, `grip`); una superficie che cede lo lascia alla pagina e a `clickable`,
  // come ha sempre fatto.
  val expands = press.feedback.expands
  val ownsGesture = enabled && expands
  // Il fuoco da tastiera e' il gesto opposto alla pressione: la cosa si fa avanti invece di
  // cedere, come su tvOS. Senza, con una tastiera attaccata al tablet Tab spostava il fuoco su
  // elementi che non lo mostravano in nessun modo. Col dito il fuoco non arriva mai qui (in
  // modalita' touch un clickable non lo prende), quindi al tocco non cambia niente.
  val focused by resolvedInteractionSource.collectIsFocusedAsState()
  val focusLift = remember { Animatable(1f) }
  val haptics = LocalFluidHaptics.current

  // F8.137: letto in fase di disegno (zero ricomposizioni durante l'animazione del fuoco).
  val focusWashState = if (focusShape != null) {
    animateFloatAsState(
      targetValue = if (focused) 1f else 0f,
      animationSpec = if (focused) FluidMotion.instant() else FluidMotion.fadeOut(160),
      label = "fluid focus wash",
    )
  } else {
    null
  }
  val focusColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

  LaunchedEffect(focused) {
    val target = if (focused) FocusedScale else 1f
    if (focusLift.value != target) focusLift.animateTo(target, FluidMotion.fluid())
  }

  // La pressione di una superficie che cede viene dalle interazioni di `clickable`: sa gia' quando
  // un tocco e' una pressione (dopo il suo ritardo dentro uno scorrevole, cosi' uno scorrimento
  // che parte su una card non la accende mai) e quando glielo hanno portato via. Raccolta, non letta
  // con `collectIsPressedAsState`, cosi' una pressione non ricompone niente.
  //
  // **Quella di un pulsante no**, ed e' il punto: se la pagina parte a scorrere `clickable` annulla
  // e manda un `Cancel`, e il pulsante si scioglierebbe sotto un dito che e' ancora giu'. Il
  // pulsante la prende dal suo gesto (il puntatore) e da `fluidButtonKeys` (la tastiera).
  if (!expands) {
    LaunchedEffect(resolvedInteractionSource, press) {
      resolvedInteractionSource.interactions.collect { interaction ->
        when (interaction) {
          is PressInteraction.Press -> press.press()
          is PressInteraction.Release -> press.release()
          is PressInteraction.Cancel -> press.release()
        }
      }
    }
  }
  val tracksFinger = press.feedback.followsFinger || press.feedback.dragHaptics

  // Le stesse due azioni per il puntatore, la tastiera e TalkBack. Il gesto le legge attraverso uno
  // State: il suo ciclo del puntatore sopravvive alle lambda di ogni singola composizione.
  val clickHaptic = if (expands && haptic == FluidHapticEvent.Tap) FluidHapticEvent.PressClick else haptic
  val click: () -> Unit = {
    clickHaptic?.let { haptics.play(it) }
    onClick?.invoke()
  }
  val longClick: (() -> Unit)? = onLongClick?.let {
    {
      longClickHaptic?.let { event -> haptics.play(event) }
      it()
    }
  }
  val currentClick by rememberUpdatedState(click)
  val currentLongClick by rememberUpdatedState(longClick)

  return this
    // F7.35: un pulsante che cresce e disegna la sua pressione dice dove sta, per crescere dentro lo schermo.
    .then(if (drawsPress && expands) Modifier.fluidPressPlacement(press, touchTarget = true) else Modifier)
    .drawWithContent {
      val focusWash = focusWashState?.value ?: 0f
      if (focusShape != null && focusWash > 0.001f) {
        val bounds = press.visualBounds
        val offset = bounds?.topLeft ?: Offset.Zero
        translate(offset.x, offset.y) {
          drawOutline(
            focusShape.createOutline(bounds?.size ?: size, layoutDirection, this),
            focusColor.copy(alpha = focusColor.alpha * focusWash),
          )
        }
      }
      val lift = focusLift.value
      val transform = if (drawsPress && (press.progress != 0f || press.lean != Offset.Zero)) {
        // F7.35: tenuta dentro lo schermo; cio' che si disegna premuto e' la lente, se il bersaglio e' piu' grande.
        val lens = press.visualBounds
        press.pressTransform(size.width, size.height, density, press.reducedMotion,
          drawnWidth = lens?.width ?: size.width, drawnHeight = lens?.height ?: size.height)
      } else {
        FluidPressTransform.Identity
      }
      if (transform.isIdentity && lift == 1f) {
        drawContent()
      } else {
        withTransform({
          translate(transform.translationX, transform.translationY)
          scale(transform.scaleX * lift, transform.scaleY * lift, pivot = press.visualBounds?.center ?: center)
        }) {
          this@drawWithContent.drawContent()
        }
      }
    }
    // La tastiera prima di `clickable` nella catena: l'anteprima dei tasti va dai genitori ai
    // figli, e il fuoco e' sul nodo di `clickable`.
    .then(if (ownsGesture) Modifier.fluidButtonKeys(press) else Modifier)
    .then(
      if (expands) {
        // Il click di un tocco e' di `clickable`, come in LibrePods; quello di un dito che ha
        // trascinato, dopo che il gesto qui sotto ha consumato e `clickable` ha annullato, e' del
        // gesto. Il click lungo non passa da `clickable` (il suo scatterebbe senza lo slop, e in
        // piu' il gesto lo sa gia'): a lui resta solo il ruolo e, per TalkBack, l'azione.
        Modifier
          .clickable(
            interactionSource = resolvedInteractionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = click,
          )
          .semantics {
            if (enabled && longClick != null) {
              semanticsOnLongClick(label = null) {
                currentLongClick?.invoke()
                true
              }
            }
          }
      } else {
        Modifier.combinedClickable(
          interactionSource = resolvedInteractionSource,
          indication = null,
          enabled = enabled,
          role = role,
          onClick = click,
          onLongClick = longClick,
          // Il click lungo ha gia' il suo colpo, dal vocabolario (`longClickHaptic`): quello di
          // piattaforma che `combinedClickable` suona da se' gli si sommava sotto.
          hapticFeedbackEnabled = false,
        )
      },
    )
    // Dopo `clickable` nella catena: e' piu' interno, quindi nel passaggio Main vede il puntatore
    // *prima* di lui. Il rilascio passa di qui (`PressRelease`) e poi dal click (`PressClick`).
    .then(
      when {
        ownsGesture -> Modifier.fluidButtonGesture(
          state = press,
          playsHaptics = haptic != null,
          onLongClick = if (longClick != null) ({ currentLongClick?.invoke() }) else null,
          // Il click di un dito che ha trascinato: `clickable` ha annullato, e lo fa il gesto.
          onClick = { currentClick() },
          grip = grip,
          toGlass = toGlass,
          onHeldChange = onHeldChange,
        )
        enabled && tracksFinger -> Modifier.fluidPressTracking(press, ownsPress = false)
        else -> Modifier
      },
    )
}

/**
 * Press feedback for a row inside a grouped list.
 *
 * Rows must not scale: a single row shrinking inside a stack of identical rows breaks the group's
 * silhouette. iOS instead tints the row's background for as long as the finger is down, which is
 * what this does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.fluidRowPressable(
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  animateFeedback: Boolean = true,
  shape: Shape? = null,
  highlightColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  /**
   * Cosa si sente quando scatta il click lungo; null per chi ha un colpo suo (3.0). Una riga che
   * apre il proprio menu contestuale passa null e suona `Open` lei, solo se il menu si e' aperto:
   * prima suonavano GestureStart qui e Open nel menu, due colpi per un momento.
   */
  longClickHaptic: FluidHapticEvent? = FluidHapticEvent.GestureStart,
  /**
   * Il ruolo che la riga dice a TalkBack (3.0, fase 10). Nullo di serie: una riga che e' un
   * interruttore o una scelta ha il suo ruolo, detto da chi la costruisce, e un secondo ruolo qui lo
   * contraddirebbe. Una riga che apre qualcosa dice [Role.Button].
   */
  role: Role? = null,
): Modifier {
  if (onClick == null && onLongClick == null) return this

  val interactionSource = remember { MutableInteractionSource() }
  // Una riga non si fa avanti — romperebbe il gruppo, come la scala alla pressione — quindi il
  // fuoco da tastiera e' un bordo dell'accento lungo la riga. Solo da tastiera: al tocco una riga
  // non prende mai il fuoco.
  val focused by interactionSource.collectIsFocusedAsState()
  val focusRing by animateFloatAsState(
    targetValue = if (focused) 1f else 0f,
    animationSpec = if (focused) FluidMotion.instant() else FluidMotion.fadeOut(160),
    label = "fluid row focus",
  )
  val focusColor = MaterialTheme.colorScheme.primary
  val haptics = LocalFluidHaptics.current
  // Con un mouse o un trackpad la riga sotto il puntatore si accende a meta': dice cosa si
  // aprirebbe cliccando, come nelle liste di iPadOS. Col dito non c'e' hover.
  val hovered by interactionSource.collectIsHoveredAsState()
  val hover by animateFloatAsState(
    targetValue = if (animateFeedback && hovered) 0.5f else 0f,
    animationSpec = if (hovered) FluidMotion.instant() else FluidMotion.fadeOut(FluidRowHighlightFadeMillis),
    label = "fluid row hover",
  )
  // La tinta del dito (F8.109, M-116 / F8.129, M-126 di Pampa Mail), dalle pressioni e non dallo stato «premuto»:
  // vedi [fluidRowPressTint]. Letta solo nel disegno: un tocco non ricompone la riga.
  val press = remember { Animatable(0f) }
  // Vero finche' il dito non si e' mosso oltre [FluidRowStillSlopFraction] dello slop: evita il lampo grigio se lo
  // scorrimento parte piano a 120 Hz e non supera ancora lo slop pieno prima dei 150 ms.
  val fingerStill = remember { booleanArrayOf(true) }
  LaunchedEffect(interactionSource, animateFeedback) {
    if (!animateFeedback) {
      press.snapTo(0f)
      return@LaunchedEffect
    }
    fluidRowPressTint(interactionSource, press, isStill = { fingerStill[0] })
  }

  return this
    .drawWithContent {
      drawContent()
      if (focusRing <= 0.001f) return@drawWithContent
      val width = 2.dp.toPx()
      val color = focusColor.copy(alpha = focusRing)
      if (shape == null) {
        drawRect(
          color = color,
          topLeft = Offset(width / 2, width / 2),
          size = Size(size.width - width, size.height - width),
          style = Stroke(width),
        )
      } else {
        drawOutline(shape.createOutline(size, layoutDirection, this), color, style = Stroke(width))
      }
    }
    .drawBehind {
      val highlight = maxOf(press.value, hover)
      if (highlight <= 0.001f) return@drawBehind
      val color = highlightColor.copy(alpha = highlightColor.alpha * highlight)
      if (shape == null) {
        drawRect(color)
      } else {
        drawOutline(shape.createOutline(size, layoutDirection, this), color)
      }
    }
    .then(if (animateFeedback) RowStillPointerElement(fingerStill) else Modifier)
    .combinedClickable(
      interactionSource = interactionSource,
      indication = null,
      enabled = enabled,
      role = role,
      onClick = {
        haptic?.let { haptics.play(it) }
        onClick?.invoke()
      },
      onLongClick = onLongClick?.let {
        {
          longClickHaptic?.let { event -> haptics.play(event) }
          it()
        }
      },
      // Il colpo del click lungo e' quello del vocabolario, qui sopra: niente LongPress di
      // piattaforma sommato sotto.
      hapticFeedbackEnabled = false,
    )
}

/**
 * F8.109 (M-116 di Pampa Mail) · La tinta di una riga sotto il dito, come le celle di iOS:
 *
 * - **aspetta un attimo prima di accendersi** ([FluidRowHighlightDelayMillis] dopo la pressione). Dentro una lista che
 *   scorre `clickable` dice «premuto» gia' 100 ms dopo il tocco (il `tapTimeout` di Android); un dito che parte piano
 *   per scorrere supera lo slop dopo, e la riga si accendeva per un attimo. iOS aspetta di piu' (`delaysContentTouches`,
 *   circa 150 ms): con l'attesa in piu' la somma e' la stessa;
 * - **si spegne subito se il dito scorre** (la pressione annullata): prima la tinta si spegneva in 260 ms anche li', e
 *   il lampo grigio restava sotto la lista che gia' si muoveva (Mail, rilievo G0-33, il residuo del suo R1 chiuso in
 *   F8.39: «la riga non si evidenzia se si scorre»);
 * - **un tocco breve la accende comunque**: al rilascio la riga si accende piena e si spegne in
 *   [FluidRowHighlightFadeMillis], anche se il dito e' stato giu' meno dell'attesa. E' la regola di sempre («il velo
 *   resta visibile almeno quanto la dissolvenza, cosi' un tocco rapido non sembra un lampo»); prima, a un tocco piu'
 *   corto del ritardo della lista, «premuto» e «rilasciato» arrivavano insieme e la riga poteva non accendersi affatto.
 *
 * Un dito tenuto fermo accende la riga e la tiene accesa finche' resta giu' (e il click lungo, se c'e', la trova accesa).
 */
internal suspend fun fluidRowPressTint(
  interactions: InteractionSource,
  tint: Animatable<Float, AnimationVector1D>,
  isStill: () -> Boolean = { true },
) =
  coroutineScope {
    val down = ArrayList<PressInteraction.Press>()
    var lighting: Job? = null
    var fading: Job? = null
    interactions.interactions.collect { interaction ->
      when (interaction) {
        is PressInteraction.Press -> {
          down += interaction
          fading?.cancel()
          lighting?.cancel()
          lighting = launch {
            delay(FluidRowHighlightDelayMillis)
            if (isStill()) tint.snapTo(1f)
          }
        }
        is PressInteraction.Release -> {
          down -= interaction.press
          if (down.isEmpty()) {
            lighting?.cancel()
            fading?.cancel()
            fading = launch {
              tint.snapTo(1f)
              tint.animateTo(0f, FluidMotion.fadeOut(FluidRowHighlightFadeMillis))
            }
          }
        }
        is PressInteraction.Cancel -> {
          down -= interaction.press
          if (down.isEmpty()) {
            lighting?.cancel()
            fading?.cancel()
            fading = launch { tint.snapTo(0f) }
          }
        }
      }
    }
  }

/**
 * F8.129 (M-126): frazione dello slop entro cui il dito e' ancora considerato fermo sopra una riga prima che scatti
 * la tinta di pressione o il bagliore del menu contestuale. Un dito che parte gia' scorrendo a 120 Hz supera questa
 * soglia gia' nei primi fotogrammi, prima dello slop pieno che avvia lo scorrimento della lista.
 */
internal const val FluidRowStillSlopFraction = 0.20f

/**
 * Vero finche' il dito non si e' spostato dal punto di contatto [origin] oltre [FluidRowStillSlopFraction] di
 * [touchSlop]. Un tocco fermo resta vero; uno scorrimento lento che parte subito diventa falso prima dei 150 ms. Pura.
 */
internal fun fluidRowFingerStill(origin: Offset, now: Offset, touchSlop: Float): Boolean {
  if (touchSlop <= 0f) return true
  return (now - origin).getDistance() <= touchSlop * FluidRowStillSlopFraction
}

private class RowStillPointerElement(private val still: BooleanArray) : ModifierNodeElement<RowStillPointerNode>() {
  override fun create(): RowStillPointerNode = RowStillPointerNode(still)
  override fun update(node: RowStillPointerNode) { node.still = still }
  override fun equals(other: Any?): Boolean = other is RowStillPointerElement && other.still === still
  override fun hashCode(): Int = System.identityHashCode(still)
  override fun InspectorInfo.inspectableProperties() {
    name = "fluidRowStillPointer"
  }
}

private class RowStillPointerNode(var still: BooleanArray) :
  Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {

  private var origin: Offset? = null

  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
    if (pass != PointerEventPass.Initial) return
    val changes = pointerEvent.changes
    if (changes.size > 1) {
      still[0] = false
      return
    }
    val change = changes.firstOrNull() ?: return
    if (!change.pressed) {
      origin = null
      still[0] = true
      return
    }
    val start = origin
    if (start == null) {
      origin = change.position
      still[0] = true
    } else if (still[0] && !fluidRowFingerStill(start, change.position, currentValueOf(LocalViewConfiguration).touchSlop)) {
      still[0] = false
    }
  }

  override fun onCancelPointerInput() {
    origin = null
    still[0] = false
  }
}

/**
 * Quanto aspetta la tinta di una riga dopo la pressione (F8.109): 50 ms, che dentro una lista si sommano ai 100 del
 * `tapTimeout` di Android, come i circa 150 ms di iOS.
 */
internal const val FluidRowHighlightDelayMillis = 50L

/** La dissolvenza della tinta di una riga al rilascio (e del mezzo velo del puntatore): 260 ms, come sempre. */
internal const val FluidRowHighlightFadeMillis = 260

/** Quanto si fa avanti un elemento col fuoco da tastiera: abbastanza da vederlo, non da spostare i vicini. */
private const val FocusedScale = 1.03f
