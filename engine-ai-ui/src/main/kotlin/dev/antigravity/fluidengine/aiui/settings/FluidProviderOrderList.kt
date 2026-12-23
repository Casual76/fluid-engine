package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.DragHandle
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowDown
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowUp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile

/**
 * L'ordine dei provider, con le frecce su e giu' **e** il trascinamento. ClasseViva e PampAI avevano le
 * frecce, FluidWeather le frecce piu' il trascinamento (tenendo premuto, come la griglia della sua
 * home): le frecce restano perche' sono l'unica strada per chi non puo' trascinare (tastiera, TalkBack),
 * il trascinamento perche' e' quella che la mano si aspetta. [draggable] falso toglie la maniglia.
 *
 * Solo i provider con una chiave verificata compaiono; gli altri restano in coda all'ordine salvato, e
 * ci tornano quando avranno una chiave ([FluidProviderOrder.move]).
 *
 * **Una vibrazione per momento**: `GestureStart` quando la riga si prende, un `Tick` a ogni posto che
 * passa, `GestureEnd` quando si lascia.
 */
@Composable
fun FluidProviderOrderList(
  order: List<ProviderId>,
  available: Set<ProviderId>,
  onReorder: (List<ProviderId>) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  glass: Boolean = false,
  draggable: Boolean = true,
  /** P-72 · Il marchio di ogni servizio a inizio riga, dopo la maniglia ([FluidAiBrands.service]); di serie nessuno. */
  brands: FluidAiBrands = FluidAiBrands.None,
) {
  val visible = FluidProviderOrder.visible(order, available)
  val haptics = rememberFluidHaptics()
  val rowHeightPx = with(LocalDensity.current) { RowHeight.toPx() }
  var dragging by remember { mutableIntStateOf(-1) }
  var dragOffset by remember { mutableFloatStateOf(0f) }

  fun move(from: Int, to: Int) {
    val next = FluidProviderOrder.move(order, available, from, to)
    if (next != order) onReorder(next)
  }

  FluidListGroup(modifier = modifier, glass = glass) {
    visible.forEachIndexed { index, provider ->
      if (index > 0) FluidListDivider()
      val isDragging = dragging == index
      val brand = brands.service(provider)
      val handle = draggable && visible.size > 1
      FluidListRow(
        title = provider.label,
        subtitle = if (index == 0) strings.orderFirst else strings.orderBackup,
        modifier = if (draggable && visible.size > 1) {
          Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
            .pointerInput(visible) {
              detectDragGesturesAfterLongPress(
                onDragStart = {
                  dragging = index
                  dragOffset = 0f
                  haptics.play(FluidHapticEvent.GestureStart)
                },
                onDrag = { change, delta ->
                  change.consume()
                  dragOffset += delta.y
                  val target = FluidProviderOrder.dragTarget(index, dragOffset, rowHeightPx, visible.size)
                  if (target != index) {
                    move(index, target)
                    haptics.play(FluidHapticEvent.Tick)
                    dragging = -1
                    dragOffset = 0f
                  }
                },
                onDragEnd = {
                  if (dragging == index) haptics.play(FluidHapticEvent.GestureEnd)
                  dragging = -1
                  dragOffset = 0f
                },
                onDragCancel = {
                  dragging = -1
                  dragOffset = 0f
                },
              )
            }
        } else {
          Modifier
        },
        leading = when {
          // P-72: col marchio la maniglia resta in testa, nella sua piastrella, e il marchio le sta accanto.
          brand != null -> {
            {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (handle) {
                  FluidToneTile(tone = FluidTone.Neutral) {
                    FluidIcon(FluidIcons.DragHandle, contentDescription = strings.orderDrag, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                }
                FluidAiBrandTile(brand)
              }
            }
          }
          handle -> {
            { FluidIcon(FluidIcons.DragHandle, contentDescription = strings.orderDrag, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
          }
          else -> null
        },
        leadingTile = brand == null,
        badge = {
          Row {
            ArrowButton(FluidIcons.KeyboardArrowUp, strings.orderMoveUp, enabled = index > 0) { move(index, index - 1) }
            ArrowButton(FluidIcons.KeyboardArrowDown, strings.orderMoveDown, enabled = index < visible.lastIndex) { move(index, index + 1) }
          }
        },
      )
    }
  }
}

/** La firma di prima della P-72, senza `brands`: mantenuta per la compatibilita' binaria. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidProviderOrderList(
  order: List<ProviderId>,
  available: Set<ProviderId>,
  onReorder: (List<ProviderId>) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  glass: Boolean = false,
  draggable: Boolean = true,
) = FluidProviderOrderList(order, available, onReorder, modifier, strings, glass, draggable, FluidAiBrands.None)

/** L'altezza di una riga, per sapere quando il dito ne ha attraversata una intera. */
private val RowHeight = 64.dp

/**
 * Una freccia che non si può premere (la prima non sale, l'ultima non scende): l'opacità dei tasti spenti di vetro, 0,38
 * (R7-C5, Muse 5). Prima era 0,25, il solo spento dell'engine che non somigliava a nessun altro, accanto alle righe
 * spente a 0,5 nella stessa pagina.
 */
private const val ArrowDisabledAlpha = 0.38f

@Composable
private fun ArrowButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
  // La dissolvenza breve di tutti i controlli che si spengono o si accendono (R40).
  val still = LocalFluidMotionPolicy.current.reducedMotion
  val lit = if (enabled) 0.8f else ArrowDisabledAlpha
  val fading by animateFloatAsState(
    targetValue = lit,
    animationSpec = if (still) snap() else FluidMotion.fadeOut(150),
    label = "fluid provider arrow",
  )
  // Il movimento ridotto acceso a metà chiude anche la dissolvenza già partita.
  val opacity = if (still) lit else fading
  Box(
    modifier = Modifier
      .size(36.dp)
      .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = description,
      tint = MaterialTheme.colorScheme.onSurface.copy(alpha = opacity),
      modifier = Modifier.size(20.dp),
    )
  }
}
