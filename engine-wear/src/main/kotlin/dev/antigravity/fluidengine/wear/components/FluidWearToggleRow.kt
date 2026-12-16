package dev.antigravity.fluidengine.wear.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = FluidWearDimens.MinTouchTarget)
      .graphicsLayer { alpha = if (enabled) 1f else DisabledAlpha }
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
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = labelMaxLines,
        overflow = TextOverflow.Ellipsis,
      )
      if (!secondaryLabel.isNullOrEmpty()) {
        Text(
          text = secondaryLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = secondaryLabelMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    FluidWearSwitchMark(position)
  }
}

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
) = FluidWearToggleRow(label, checked, onCheckedChange, modifier, secondaryLabel, icon, enabled, 2, 2)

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
