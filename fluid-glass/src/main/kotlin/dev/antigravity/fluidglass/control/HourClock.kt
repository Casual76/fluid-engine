package dev.antigravity.fluidglass.control

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import kotlin.math.max

/**
 * L'ora scritta dentro il comando. Le dieci cifre si misurano una volta e poi si disegnano: mentre il dito trascina non si compone, non si
 * misura e non nasce nessuna scritta nuova. Ogni cifra ha lo stesso posto, cosi' l'ora non trema.
 */
internal class HourClock(private val measurer: TextMeasurer, private val style: TextStyle) {
  private var size = -1f
  private var digits: List<TextLayoutResult> = emptyList()
  private var colon: TextLayoutResult? = null
  private var cell = 0f

  /** Il corpo, in pixel. */
  fun fit(px: Float, density: Density) {
    if (px == size) return
    size = px
    val s = style.copy(fontSize = with(density) { px.toSp() })
    digits = List(10) { measurer.measure(it.toString(), s, density = density) }
    colon = measurer.measure(":", s, density = density)
    cell = digits.maxOf { it.size.width }.toFloat() - px * .02f
  }

  val width: Float get() = 4 * cell + (colon?.size?.width ?: 0)

  fun DrawScope.draw(hour: Float, color: Color) {
    val dots = colon ?: return; val minutes = minutesOf(hour); val y = size.height / 2f + this@HourClock.size * .36f - dots.firstBaseline
    digit(minutes / 600, 0f, y, color); digit(minutes / 60 % 10, cell, y, color)
    drawText(dots, color, Offset(2 * cell, y - this@HourClock.size * .04f))
    val after = 2 * cell + dots.size.width
    digit(minutes % 60 / 10, after, y, color); digit(minutes % 10, after + cell, y, color)
  }

  private fun DrawScope.digit(d: Int, x: Float, y: Float, color: Color) { val t = digits[d]; drawText(t, color, Offset(x + (cell - t.size.width) / 2f, y)) }

  val height: Int get() = max(1, colon?.size?.height ?: 1)
}

/** I minuti di quell'ora dalla mezzanotte, come li scrive e li dice il comando. */
internal fun minutesOf(hour: Float): Int = (((hour % 24f) + 24f) % 24f * 60f + 1e-2f).toInt().coerceIn(0, 24 * 60 - 1)
