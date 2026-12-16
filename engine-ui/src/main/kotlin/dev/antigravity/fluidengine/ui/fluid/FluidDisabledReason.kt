package dev.antigravity.fluidengine.ui.fluid

import android.content.res.Configuration
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.R
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Legge le parole del componente anche quando l’app sceglie una lingua diversa da quella di Android. */
@Composable
internal fun disabledReasonString(@StringRes id: Int): String {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val language = fluidLanguage()
  if (language == FluidLanguage.of(context)) return stringResource(id)
  return remember(context, configuration, language, id) {
    val localized = Configuration(configuration).apply { setLocale(language.locale) }
    context.createConfigurationContext(localized).getString(id)
  }
}

// R39 · E-144 (Archive, F8.6b): il **motivo** di un comando spento, detto a chi lo tocca. Un file a se', interno, perche'
// lo usano piu' componenti: le voci del menu (`FluidMenuLayer`, qui nella R39-J) e i tasti della barra (R39-D, dopo).
//
// Come si usa, in tre pezzi:
//
//  1. lo stato, uno per chi mostra i motivi (un menu, una barra): `val reasons = rememberFluidDisabledReasonState()`;
//  2. il fumetto, **dentro il layout nelle cui coordinate si da' il punto**: `FluidDisabledReasonBubble(reasons)`. Il menu
//     lo mette nel suo host (le celle sono in pixel dell'host); un tasto lo puo' mettere dentro se stesso e dare i suoi
//     limiti, `Rect(Offset.Zero, size)`;
//  3. al tocco del comando spento: `reasons.show(reason, rect)`, con [fluidDisabledReasonTap] che fa la scelta fra
//     l'azione e il motivo. La semantica del comando spento la mette [fluidDisabledReason] (TalkBack: «disattivato» e il
//     motivo).
//
// Il fumetto e' un `Popup` che non prende ne' il fuoco ne' il dito (passa attraverso a quello che c'e' sotto: il menu resta
// usabile), si annuncia da se' a TalkBack (`liveRegion`), sta sopra il comando (sotto se sopra non c'e' posto), e se ne
// va da solo dopo [FluidDisabledReasonDefaults.timeoutMillis] (allungato dalle impostazioni di accessibilita'), quando
// chi lo ospita chiama [FluidDisabledReasonState.dismiss] (il menu: al tocco dopo, al cambio di livello, alla chiusura)
// o quando il suo ospite esce dalla composizione.

/**
 * Un motivo a schermo: il testo, il rettangolo del comando nelle coordinate dell'ospite del fumetto, e un numero che cambia a
 * ogni [FluidDisabledReasonState.show] (lo stesso motivo mostrato due volte riparte da capo, col suo tempo).
 */
@Immutable
internal class FluidDisabledReasonShown(val reason: String, val anchor: Rect, val serial: Int)

/**
 * Lo stato del fumetto dei motivi (R39 · E-144): al piu' un motivo alla volta, l'ultimo chiesto.
 *
 * Non sa niente di menu o di tasti: [show] col testo e il rettangolo del comando spento, [dismiss] per toglierlo. Lo legge
 * [FluidDisabledReasonBubble].
 */
@Stable
internal class FluidDisabledReasonState {
  /** Il motivo a schermo, o null. */
  var shown: FluidDisabledReasonShown? by mutableStateOf(null)
    private set

  private var serial = 0

  /**
   * Mostra [reason] accanto ad [anchor], il rettangolo del comando spento nelle coordinate del layout che ospita
   * [FluidDisabledReasonBubble]. Prende il posto del motivo di prima, se c'era. Un motivo vuoto non mostra niente.
   */
  fun show(reason: String, anchor: Rect) {
    if (reason.isBlank()) return
    serial++
    shown = FluidDisabledReasonShown(reason, anchor, serial)
  }

  /** Toglie il motivo a schermo, se c'e'. */
  fun dismiss() {
    shown = null
  }

  /** Toglie il motivo solo se e' ancora quello del numero [serial]: il tempo di uno vecchio non spegne uno nuovo. */
  internal fun dismiss(serial: Int) {
    if (shown?.serial == serial) shown = null
  }
}

/** Uno stato dei motivi, che vive quanto chi lo chiama. */
@Composable
internal fun rememberFluidDisabledReasonState(): FluidDisabledReasonState = remember { FluidDisabledReasonState() }

/** Misure e tempi del fumetto dei motivi. */
internal object FluidDisabledReasonDefaults {
  /** Il `testTag` del fumetto, per le prove. */
  const val BubbleTestTag = "FluidDisabledReasonBubble"

  /** La distanza fra il fumetto e il comando. */
  val Gap = 6.dp

  /** Il margine minimo dai bordi della finestra. */
  val WindowMargin = 16.dp

  /** La larghezza massima: un motivo lungo va a capo invece di attraversare lo schermo. */
  val MaxWidth = 280.dp

  /** Il tempo minimo a schermo (prima delle impostazioni di accessibilita'). */
  const val BaseTimeoutMillis = 4_000L

  /** Il tetto, per un motivo lunghissimo. */
  const val MaxTimeoutMillis = 10_000L

  /** La comparsa (saltata col moto ridotto). */
  const val FadeInMillis = 120

  /**
   * Quanto resta a schermo [reason], prima delle impostazioni di accessibilita': [BaseTimeoutMillis] fino a 40 caratteri,
   * poi 50 ms per carattere in piu' (il tempo di leggerlo), fino a [MaxTimeoutMillis].
   */
  fun timeoutMillis(reason: String): Long =
    (BaseTimeoutMillis + max(0, reason.length - 40) * 50L).coerceAtMost(MaxTimeoutMillis)
}

/** Il `testTag` del fumetto dei motivi ([FluidDisabledReasonDefaults.BubbleTestTag]). */
internal const val FluidDisabledReasonBubbleTag = FluidDisabledReasonDefaults.BubbleTestTag

/**
 * Il fumetto del motivo a schermo in [state], se ce n'e' uno. Va messo **dentro il layout** nelle cui coordinate sono i
 * rettangoli passati a [FluidDisabledReasonState.show]: il `Popup` si ancora a quel layout e ci aggiunge il rettangolo.
 *
 * [visible] falso lo nasconde e toglie il motivo (il menu che si chiude, o che resta parcheggiato fra due aperture).
 */
@Composable
internal fun FluidDisabledReasonBubble(state: FluidDisabledReasonState, visible: Boolean = true) {
  val shown = state.shown
  LaunchedEffect(visible) { if (!visible) state.dismiss() }
  if (shown == null || !visible) return
  val accessibility = LocalAccessibilityManager.current
  val timeout = remember(shown.serial, accessibility) {
    val base = FluidDisabledReasonDefaults.timeoutMillis(shown.reason)
    accessibility?.calculateRecommendedTimeoutMillis(base, containsIcons = false, containsText = true, containsControls = false)
      ?: base
  }
  LaunchedEffect(shown.serial) {
    delay(timeout)
    state.dismiss(shown.serial)
  }
  val density = LocalDensity.current
  val gapPx = with(density) { FluidDisabledReasonDefaults.Gap.roundToPx() }
  val marginPx = with(density) { FluidDisabledReasonDefaults.WindowMargin.roundToPx() }
  val position = remember(shown.anchor, gapPx, marginPx) { FluidDisabledReasonPosition(shown.anchor, gapPx, marginPx) }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val appear = remember(shown.serial) { Animatable(if (reducedMotion) 1f else 0f) }
  LaunchedEffect(shown.serial, reducedMotion) {
    if (reducedMotion) appear.snapTo(1f) else appear.animateTo(1f, FluidMotion.fadeIn(FluidDisabledReasonDefaults.FadeInMillis))
  }
  val dismissLabel = disabledReasonString(R.string.fluid_disabled_reason_dismiss)
  Popup(
    popupPositionProvider = position,
    onDismissRequest = { state.dismiss(shown.serial) },
    // Non prende il fuoco (la tastiera e Indietro restano al menu) e non prende il dito: un tocco dove sta il fumetto va
    // a quello che c'e' sotto, e chi lo ospita lo toglie al tocco dopo.
    properties = PopupProperties(
      flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
      dismissOnBackPress = false,
      dismissOnClickOutside = false,
    ),
  ) {
    Text(
      text = shown.reason,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.inverseOnSurface,
      modifier = Modifier
        .testTag(FluidDisabledReasonDefaults.BubbleTestTag)
        .graphicsLayer { alpha = appear.value }
        .semantics {
          liveRegion = LiveRegionMode.Polite
          // TalkBack ci arriva anche col dito: il doppio tocco lo chiude.
          onClick(label = dismissLabel) {
            state.dismiss(shown.serial)
            true
          }
        }
        .widthIn(max = FluidDisabledReasonDefaults.MaxWidth)
        .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 8.dp),
    )
  }
}

/**
 * Dove sta il fumetto: centrato sul comando [anchor] (coordinate dell'ospite, che il `Popup` riceve come `anchorBounds` in
 * coordinate della finestra), sopra di lui a [gapPx], sotto se sopra non ci sta, dentro la finestra a [marginPx] dai bordi.
 */
internal class FluidDisabledReasonPosition(
  private val anchor: Rect,
  private val gapPx: Int,
  private val marginPx: Int,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset = fluidDisabledReasonPlacement(
    target = anchor.translate(anchorBounds.left.toFloat(), anchorBounds.top.toFloat()),
    window = windowSize,
    bubble = popupContentSize,
    gapPx = gapPx,
    marginPx = marginPx,
  )
}

/**
 * Il punto in alto a sinistra del fumetto grande [bubble] per il comando [target] (coordinate della finestra), in una finestra
 * grande [window]: sopra il comando a [gapPx], oppure sotto se sopra non resta [marginPx] dal bordo; in orizzontale centrato
 * sul comando e tenuto dentro i margini (attaccato al margine sinistro se e' piu' largo dello spazio).
 */
internal fun fluidDisabledReasonPlacement(target: Rect, window: IntSize, bubble: IntSize, gapPx: Int, marginPx: Int): IntOffset {
  val maxX = window.width - marginPx - bubble.width
  val x = (target.center.x - bubble.width / 2f).roundToInt().let { if (maxX < marginPx) marginPx else it.coerceIn(marginPx, maxX) }
  val above = target.top.roundToInt() - gapPx - bubble.height
  val below = target.bottom.roundToInt() + gapPx
  val y = when {
    above >= marginPx -> above
    below + bubble.height <= window.height - marginPx -> below
    else -> max(marginPx, window.height - marginPx - bubble.height)
  }
  return IntOffset(x, y)
}

/**
 * La semantica di un comando che puo' essere spento con un motivo: spento, TalkBack legge «disattivato» e poi [reason]
 * (come `stateDescription`). Acceso o senza motivo non aggiunge niente. Per un comando il cui `clickable` resta acceso per
 * mostrare il motivo al tocco: e' questo che lo dice spento.
 */
internal fun Modifier.fluidDisabledReason(enabled: Boolean, reason: String?): Modifier =
  if (enabled || reason == null) this else this.semantics { fluidDisabledReason(reason) }

/** La stessa semantica di [fluidDisabledReason] dentro un blocco `semantics` che c'e' gia'. */
internal fun SemanticsPropertyReceiver.fluidDisabledReason(reason: String) {
  disabled()
  stateDescription = reason
}

/**
 * Il tocco su un comando che puo' essere spento con un motivo: acceso fa [onClick]; spento con un motivo lo mostra in [state]
 * accanto ad [anchor] e dice vero; spento senza motivo non fa niente. Vero se ha mostrato il motivo (chi chiama ci aggiunge
 * l'aptica del rifiuto).
 */
internal fun fluidDisabledReasonTap(
  enabled: Boolean,
  reason: String?,
  state: FluidDisabledReasonState,
  anchor: () -> Rect?,
  onClick: () -> Unit,
): Boolean {
  if (enabled) {
    onClick()
    return false
  }
  val rect = anchor() ?: return false
  if (reason.isNullOrBlank()) return false
  state.show(reason, rect)
  return true
}
