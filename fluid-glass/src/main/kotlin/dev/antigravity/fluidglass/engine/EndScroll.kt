package dev.antigravity.fluidglass.engine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import dev.antigravity.fluidglass.contract.MutableWorldInput
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * Lo scorrimento della fine. La posizione e' `input.scroll`, una sola per sabbia, vetro-guida e pagina, e si scrive **da chi riceve il
 * gesto**, nello stesso istante: salgono insieme, senza un fotogramma di ritardo (contratto di `MutableWorldInput.scroll`).
 */
@Stable
internal class EndScroll(private val input: MutableWorldInput) {
  val value: Float get() = input.scroll
  /** Quanto si puo' scorrere, in pixel: lo dice la pagina misurandosi. */
  var max by mutableFloatStateOf(0f)
    private set

  val state = ScrollableState { delta -> consume(delta) }

  /** La pagina e' cambiata (un'altra scheda, una famiglia aperta, il tablet girato): non si resta oltre il fondo. */
  fun measured(limit: Float) {
    if (limit != max) max = limit
    if (input.scroll > limit) input.scroll = limit
  }

  private fun consume(delta: Float): Float {
    val from = input.scroll
    val next = (from + delta).coerceIn(0f, max)
    if (next != from) input.scroll = next
    return next - from
  }
}

/**
 * Chi prende il fuoco (tastiera, TalkBack) si porta in vista **sotto** la fascia dei tasti in alto, non sotto la sfumatura che la copre.
 * [band] e' l'altezza di quella fascia in pixel.
 */
@OptIn(ExperimentalFoundationApi::class)
private class BelowButtons(private val band: Float) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val above = offset - band
    val below = offset + size - containerSize
    return when {
      above >= 0f && below <= 0f || above < 0f && below > 0f -> 0f
      above < 0f -> above
      else -> min(below, above)
    }
  }
}

/**
 * Il dito, la rotella, la tastiera (che porta in vista chi ha il fuoco) e il lettore di schermo.
 *
 * @param band la fascia in alto dove stanno i tasti fissi, in pixel.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.endScrolling(scroll: EndScroll, band: Float): Modifier {
  val run = rememberCoroutineScope()
  val reverse = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Vertical, reverseScrolling = false)
  val focus = remember(band) { BelowButtons(band) }
  return scrollable(
    state = scroll.state, orientation = Orientation.Vertical, overscrollEffect = null, reverseDirection = reverse, bringIntoViewSpec = focus,
  )
    .semantics {
      verticalScrollAxisRange = ScrollAxisRange({ scroll.value }, { scroll.max })
      scrollBy { _, y -> run.launch { scroll.state.animateScrollBy(y) }; true }
    }
}
