package dev.antigravity.fluidengine.wear.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlin.math.roundToInt

/**
 * R39 · FY-70. Una riga con interruttore sull'orologio: l'etichetta, forse una seconda riga, forse un'icona, e a destra
 * l'interruttore. Prende il posto di `SwitchButton` di Wear M3 nello stile Fluid.
 *
 * Lo stile è quello di [FluidWearListRow]: **senza contenitore**, su nero, e risponde al dito con la scala di pressione
 * dell'engine (`fluidPressable`). L'interruttore è disegnato qui, piccolo (40 × 24 dp) e senza vetro: quello del telefono
 * (64 dp, con la lente) su un cerchio da 200 dp mangia mezza riga, e un vetro che si ricattura a ogni cambio costa batteria
 * per un segno che dice solo «acceso» o «spento».
 *
 * **Il tocco è su tutta la riga**, non sul solo interruttore: l'altezza minima è 48 dp ([FluidWearDimens.MinTouchTarget]).
 * Chi lo tocca ottiene [onCheckedChange] col valore **nuovo** (il contrario di [checked]): la riga non tiene stato, lo tiene
 * chi la usa.
 *
 * **Per TalkBack** è un solo nodo, un interruttore (`Role.Switch`) con lo stato («attivo» / «non attivo», nelle parole di
 * sistema), il nome e la seconda riga letti insieme. Spenta ([enabled] falso) non risponde, lo dice, e sfuma al 38%: lo stato
 * resta leggibile.
 *
 * **Si sente una vibrazione sola** per cambio: [FluidHapticEvent.ToggleOn] o [FluidHapticEvent.ToggleOff] secondo dove va,
 * la stessa di `FluidToggleRow` del telefono (la riga non suona anche il `Tap`: le due si fonderebbero, e a restare sarebbe
 * quella sbagliata).
 *
 * **Il pomello scivola** (`FluidMotion.snappy`) e, con «Riduci animazioni» (la scala di animazione a zero), arriva subito.
 * A riposo non disegna nessun fotogramma: lo stato dell'animazione si legge solo nel disegno, non ricompone la riga.
 *
 * @param label l'etichetta: due righe al massimo.
 * @param checked lo stato attuale.
 * @param onCheckedChange chiamata col valore nuovo a ogni tocco, mai se [enabled] è falso.
 * @param secondaryLabel una seconda riga sotto l'etichetta (lo stato in parole, un dettaglio): due righe al massimo.
 * @param icon un'icona davanti all'etichetta (24 dp), nel colore dell'accento quando è acceso. Senza: la riga parte
 *   dall'etichetta.
 * @param enabled falso: la riga non risponde e sfuma.
 * @param labelMaxLines righe massime del nome.
 * @param secondaryLabelMaxLines righe massime della seconda etichetta.
 * @param labelStyle stile base dell'etichetta; se la parola più lunga non entra nella larghezza disponibile scende di
 *   passo tipografico fino a un minimo leggibile (R40 · P-117).
 */
@Composable
fun FluidWearToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  secondaryLabel: String? = null,
  icon: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
  labelMaxLines: Int = 2,
  secondaryLabelMaxLines: Int = 2,
  labelStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
  require(labelMaxLines > 0 && secondaryLabelMaxLines > 0)
  val haptics = LocalFluidHaptics.current
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // Lo stato dell'animazione, non il suo valore: lo leggono il layout e il disegno dell'interruttore, e la riga non si
  // ricompone a ogni fotogramma.
  val position = animateFloatAsState(
    targetValue = if (checked) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.snappy(),
    label = "fluid wear switch",
  )
  // Si spegne e si accende con la dissolvenza breve di tutti i controlli (R40): letta nel layer, senza ricomporre.
  val opacity = animateFloatAsState(
    targetValue = if (enabled) 1f else DisabledAlpha,
    animationSpec = if (reducedMotion) snap() else FluidMotion.fadeOut(EnabledFadeMillis),
    label = "fluid wear enabled",
  )
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = FluidWearDimens.MinTouchTarget)
      // Il movimento ridotto acceso a metà chiude anche la dissolvenza già partita.
      .graphicsLayer { alpha = if (!reducedMotion) opacity.value else if (enabled) 1f else DisabledAlpha }
      // Il suono è dell'interruttore (`ToggleOn`/`ToggleOff`) e non del `Tap` della riga: `haptic = null` spegne i colpi del
      // contatto e del rilascio, e `onClick` suona il suo.
      .fluidPressable(
        onClick = {
          val next = !checked
          haptics.play(if (next) FluidHapticEvent.ToggleOn else FluidHapticEvent.ToggleOff)
          onCheckedChange(next)
        },
        enabled = enabled,
        role = Role.Switch,
        haptic = null,
      )
      .semantics { toggleableState = ToggleableState(checked) }
      .padding(vertical = RowVerticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(RowGap),
  ) {
    if (icon != null && LocalDensity.current.fontScale < WearIconFontScaleLimit) {
      Box(Modifier.size(FluidWearDimens.IconMedium), contentAlignment = Alignment.Center) {
        val tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        CompositionLocalProvider(LocalContentColor provides tint) { icon() }
      }
    }
    BoxWithConstraints(modifier = Modifier.weight(1f)) {
      val fittedLabelStyle = rememberWearFittedTextStyle(label, labelStyle, constraints.maxWidth)
      val secondaryStyle = MaterialTheme.typography.bodySmall
      val fittedSecondaryStyle = if (!secondaryLabel.isNullOrEmpty()) {
        rememberWearFittedTextStyle(secondaryLabel, secondaryStyle, constraints.maxWidth)
      } else {
        secondaryStyle
      }
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = label,
          style = fittedLabelStyle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = labelMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
        if (!secondaryLabel.isNullOrEmpty()) {
          Text(
            text = secondaryLabel,
            style = fittedSecondaryStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = secondaryLabelMaxLines,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
    FluidWearSwitchMark(position)
  }
}

@Deprecated("Firma precedente allo stile dell'etichetta", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWearToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  secondaryLabel: String? = null,
  icon: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
  labelMaxLines: Int = 2,
  secondaryLabelMaxLines: Int = 2,
) = FluidWearToggleRow(
  label, checked, onCheckedChange, modifier, secondaryLabel, icon, enabled,
  labelMaxLines, secondaryLabelMaxLines, MaterialTheme.typography.titleMedium,
)

@Deprecated("Firma precedente ai limiti delle etichette", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWearToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  secondaryLabel: String? = null,
  icon: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
) = FluidWearToggleRow(
  label, checked, onCheckedChange, modifier, secondaryLabel, icon, enabled,
  2, 2, MaterialTheme.typography.titleMedium,
)

/**
 * R40 · P-117 · Adatta [baseStyle] solo quando la parola più lunga di [text] non entra in [maxWidthPx] (es. su
 * orologio rotondo da 192 dp), scendendo di passo tipografico fino a un minimo leggibile ([WearMinReadableFontDp]).
 * Quando la parola più lunga entra già, restituisce [baseStyle] invariato (227 dp intatto).
 */
@Composable
internal fun rememberWearFittedTextStyle(
  text: String,
  baseStyle: TextStyle,
  maxWidthPx: Int,
): TextStyle {
  if (maxWidthPx <= 0 || text.isBlank() || !baseStyle.fontSize.isSp) return baseStyle
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val typography = MaterialTheme.typography
  return remember(text, baseStyle, maxWidthPx, density, typography, measurer) {
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return@remember baseStyle
    fun widthOf(word: String, style: TextStyle): Int =
      measurer.measure(text = word, style = style, maxLines = 1, softWrap = false).size.width

    var widestWord = words[0]
    var widestPx = widthOf(widestWord, baseStyle)
    for (i in 1 until words.size) {
      val w = widthOf(words[i], baseStyle)
      if (w > widestPx) {
        widestPx = w
        widestWord = words[i]
      }
    }
    if (widestPx <= maxWidthPx) return@remember baseStyle

    val basePx = with(density) { baseStyle.fontSize.toPx() }
    val lineRatio = if (baseStyle.lineHeight.isSpecified && baseStyle.lineHeight.isSp && baseStyle.fontSize.value > 0f) {
      baseStyle.lineHeight.value / baseStyle.fontSize.value
    } else {
      1.25f
    }
    val candidates = ArrayList<TextStyle>()
    fun addIfSmaller(style: TextStyle) {
      val px = with(density) { style.fontSize.toPx() }
      if (px < basePx - 0.5f && candidates.none { with(density) { kotlin.math.abs(it.fontSize.toPx() - px) < 0.5f } }) {
        candidates += style
      }
    }
    // Passi tipografici di Wear M3, preservando peso e famiglia dello stile di partenza.
    addIfSmaller(
      baseStyle.copy(
        fontSize = typography.titleSmall.fontSize,
        lineHeight = typography.titleSmall.lineHeight,
        letterSpacing = typography.titleSmall.letterSpacing,
      ),
    )
    addIfSmaller(
      baseStyle.copy(
        fontSize = typography.bodySmall.fontSize,
        lineHeight = typography.bodySmall.lineHeight,
        letterSpacing = typography.bodySmall.letterSpacing,
      ),
    )
    // Passi intermedi in dp fisici fino al minimo leggibile (copre fontScale 1.15 e 1.3 su 192 dp con icona).
    val minDp = WearMinReadableFontDp
    val startDp = with(density) { baseStyle.fontSize.toDp().value }.coerceAtMost(15f)
    var stepDp = kotlin.math.floor(startDp.toDouble()).toFloat()
    while (stepDp >= minDp) {
      val sp = with(density) { stepDp.dp.toSp() }
      addIfSmaller(baseStyle.copy(fontSize = sp, lineHeight = sp * lineRatio))
      stepDp -= 1f
    }
    val floorSp = with(density) { minDp.dp.toSp() }
    addIfSmaller(baseStyle.copy(fontSize = floorSp, lineHeight = floorSp * lineRatio))
    candidates.sortByDescending { with(density) { it.fontSize.toPx() } }

    for (candidate in candidates) {
      if (widthOf(widestWord, candidate) <= maxWidthPx) return@remember candidate
    }
    candidates.lastOrNull() ?: baseStyle
  }
}

/** Minimo leggibile in dp fisici sullo schermo dell'orologio (equivalente a ~10 sp a 1.0x). */
private const val WearMinReadableFontDp = 10f

/** L'interruttore: una pista e un pomello, disegnati. Non ha un nodo suo per TalkBack: lo dice la riga. */
@Composable
private fun FluidWearSwitchMark(position: State<Float>) {
  val scheme = MaterialTheme.colorScheme
  val trackOn = scheme.primary
  val trackOff = scheme.onSurface.copy(alpha = TrackOffAlpha)
  val thumbOn = scheme.onPrimary
  val thumbOff = scheme.onSurface
  Box(
    modifier = Modifier
      .size(TrackWidth, TrackHeight)
      .drawBehind {
        drawRoundRect(
          color = lerp(trackOff, trackOn, position.value),
          cornerRadius = CornerRadius(size.height / 2f),
        )
      },
    contentAlignment = Alignment.CenterStart,
  ) {
    Box(
      modifier = Modifier
        .offset {
          val travel = (TrackWidth - ThumbSize - ThumbInset * 2).toPx()
          IntOffset((ThumbInset.toPx() + travel * position.value).roundToInt(), 0)
        }
        .size(ThumbSize)
        // Dopo `offset`: il marchio misura il pomello dove sta, non il posto da cui parte.
        .testTag(FluidWearSwitchThumbTag)
        .drawBehind { drawCircle(color = lerp(thumbOff, thumbOn, position.value)) },
    )
  }
}

/** Il marchio del pomello per le prove: la sua posizione dice dove sta l'animazione. */
internal const val FluidWearSwitchThumbTag = "fluid-wear-switch-thumb"

private val RowVerticalPadding = 6.dp
private val RowGap = 10.dp
private val TrackWidth = 40.dp
private val TrackHeight = 24.dp
private val ThumbSize = 18.dp
private val ThumbInset = 3.dp
private const val TrackOffAlpha = 0.28f
private const val DisabledAlpha = 0.38f

/** Quanto dura la dissolvenza di un controllo che si spegne o si accende: come in tutto l'engine (`FluidDimMillis`). */
private const val EnabledFadeMillis = 150
