package dev.antigravity.fluidengine.ui.glass.field.trace

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.FluidContextScrimTuning
import dev.antigravity.fluidengine.ui.fluid.FluidMenuBirthPace
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOrder
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.fluidMenuReverses
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * M6 · La tavola dei tempi dei menu dal vetro disegnato (l'anello della goccia, come lo rende lo shader), per il rapporto:
 * il tasto (B1 a), il gruppo (la graffetta) e il contestuale al passo nuovo, contro Apple allo stesso passo; e, per il gruppo e
 * il contestuale, la goccia con l'ancora di serie (110 dp) accanto a una piu' tesa (200 e 300 dp), per decidere se al passo
 * piu' rapido la goccia resta indietro (diagnosi `tempi-menu`, punto 5).
 *
 * Non giudica: stampa. Le soglie stanno in `TastoTraceTest` e `ContestualeTraceTest`.
 */
class TempiDeiMenuTracceTest {

  /** Le frazioni del corpo [body] nel pannello [panel]: vicino, lontano, larghezza. [up]: il pannello si apre verso l'alto. */
  private fun fractions(panel: Rect, body: Rect, up: Boolean): DoubleArray = if (up) {
    doubleArrayOf(
      ((panel.bottom - body.bottom) / panel.height).toDouble(),
      ((panel.bottom - body.top) / panel.height).toDouble(),
      (body.width / panel.width).toDouble(),
    )
  } else {
    doubleArrayOf(
      ((body.top - panel.top) / panel.height).toDouble(),
      ((body.bottom - panel.top) / panel.height).toDouble(),
      (body.width / panel.width).toDouble(),
    )
  }

  private class Summary(
    val name: String,
    val half: Double,
    val ninety: Double,
    val full: Double,
    val farPeak: Double,
    val farPeakMs: Double,
    val widthPeak: Double,
    val widthPeakMs: Double,
    val still: Double,
    val worstFar: Double,
    val worstNear: Double,
    val worstWidth: Double,
  ) {
    fun row() = "| %s | %.0f | %.0f | %.0f | %+.1f%% a %.0f | %+.1f%% a %.0f | %.0f | %.3f | %.3f | %.3f |".format(
      name, half, ninety, full, farPeak * 100, farPeakMs, widthPeak * 100, widthPeakMs, still, worstFar, worstNear, worstWidth,
    )
  }

  /**
   * I tempi del vetro disegnato [bounds] nel pannello [panel] e lo scarto da Apple ([apple]: ms della clip, vicino, lontano,
   * larghezza) al passo [pace]. [widthFrom]: da quale ms della clip si confronta la larghezza (prima la goccia della graffetta
   * ha le sue proporzioni).
   */
  private fun summary(
    name: String,
    bounds: List<Pair<Double, Rect>>,
    panel: Rect,
    up: Boolean,
    apple: List<DoubleArray>,
    pace: Double,
    widthFrom: Double,
  ): Summary {
    val f = bounds.map { (t, r) -> t to fractions(panel, r, up) }
    val heights = bounds.map { (t, r) -> t to (r.height / panel.height).toDouble() }
    val half = heights.first { it.second >= 0.5 }.first
    val ninety = heights.first { it.second >= 0.9 }.first
    val full = bounds.first { (_, r) -> r.height >= panel.height * 0.99f && r.width >= panel.width * 0.99f }.first
    val farPeak = f.maxBy { it.second[1] }
    val widthPeak = f.maxBy { it.second[2] }
    val end = bounds.last().second
    fun away(r: Rect) = maxOf(abs(r.left - end.left), abs(r.top - end.top), abs(r.right - end.right), abs(r.bottom - end.bottom))
    val last = bounds.indexOfLast { away(it.second) > 1f }
    val still = bounds.getOrNull(last + 1)?.first ?: 0.0
    var worstFar = 0.0
    var worstNear = 0.0
    var worstWidth = 0.0
    val table = StringBuilder("ms clip;ms veri;vicino;Apple;lontano;Apple;larghezza;Apple\n")
    for (a in apple) {
      val t = a[0] / pace
      val m = fractions(panel, TastoTraces.boundsAt(bounds, t), up)
      worstNear = maxOf(worstNear, abs(m[0] - a[1]))
      worstFar = maxOf(worstFar, abs(m[1] - a[2]))
      if (a[0] >= widthFrom) worstWidth = maxOf(worstWidth, abs(m[2] - a[3]))
      table.append("%.1f;%.1f;%.3f;%.3f;%.3f;%.3f;%.3f;%.3f\n".format(a[0], t, m[0], a[1], m[1], a[2], m[2], a[3]))
    }
    println("TRACCE-M6 $name contro Apple al passo nuovo\n$table")
    return Summary(name, half, ninety, full, farPeak.second[1] - 1.0, farPeak.first, widthPeak.second[2] - 1.0, widthPeak.first,
      still, worstFar, worstNear, worstWidth)
  }

  /** Il menu della fase `tasto` (lo stesso di [TastoTraces]), con la goccia a [reach] dp se chiesta. */
  private fun bar(group: Boolean, reach: Float?): MenuBuilt {
    val automatic = fluidMenuReverses(FluidMenuOrder.Automatic, opensUpward = true, fromButton = true)
    return buildMenuTrace(
      OggiMenuApertura.scene(
        density = 1.5f, lensDp = FluidMetrics.GlassButtonLens.value, iconDp = FluidMetrics.BarIconSize.value, reversed = automatic,
      ),
      dress = TraceDress.Liquid, name = if (group) "gruppo" else "tasto", phase = "m6", unified = true,
      variant = MenuTraceVariant(grouped = group, pointOfLight = true, corrected = true), dropReachDp = reach,
    )
  }

  /** B1 (a) nelle stesse colonne del contestuale: ms, vicino, lontano, larghezza. */
  private val appleButton = TastoTraces.AppleButton.map { doubleArrayOf(it[0], it[1], it[2], it[4] - it[3]) }

  @Test
  fun theTableOfTheMenuTimesAgainstApple() {
    val rows = ArrayList<Summary>()
    val tasto = bar(group = false, reach = null)
    rows += summary("tasto (B1 a, 550 ms)", tasto.openBounds, tasto.panelPx, true, appleButton, FluidMenuBirthPace.Button.toDouble(), 60.0)
    // Di serie (null) la goccia della graffetta di M6 (`FluidContextBirthProfile.DropReachDp`); 110 dp e' quella di R8.
    for (reach in listOf(null, 110f, 140f, 200f)) {
      val g = bar(group = true, reach = reach)
      val label = "gruppo (graffetta, 550 ms), goccia " + (reach?.let { "%.0f dp".format(it) } ?: "di serie")
      rows += summary(label, g.openBounds, g.panelPx, true, ContestualeTraces.Apple, FluidMenuBirthPace.Group.toDouble(), 300.0)
    }
    var card: List<Pair<Double, Rect>> = emptyList()
    for (reach in listOf(null, 110f, 140f, 200f)) {
      val c = F5a4ContextTraces.build(FluidContextScrimTuning.Default, dark = false, corrected = true, dropReachDp = reach)
      if (reach == null) card = c.cardOpenBounds
      val label = "contestuale (graffetta, 700 ms), goccia " + (reach?.let { "%.0f dp".format(it) } ?: "di serie")
      rows += summary(label, c.menuOpenBounds, c.panel, false, ContestualeTraces.Apple, FluidMenuBirthPace.Context.toDouble(), 300.0)
    }
    val head = "| menu | meta' altezza ms | 90% ms | pieno ms | picco del lontano | picco della larghezza | fermo (1 px) ms | " +
      "scarto lontano | scarto vicino | scarto larghezza |\n|---|---|---|---|---|---|---|---|---|---|\n"
    println("TRACCE-M6 tavola\n" + head + rows.joinToString("\n") { it.row() })
    // La card del contestuale: quando e' posata (entro 1 px), accanto al menu.
    val cardEnd = card.last().second
    val cardStill = card.indexOfLast { (_, r) ->
      maxOf(abs(r.left - cardEnd.left), abs(r.top - cardEnd.top), abs(r.right - cardEnd.right), abs(r.bottom - cardEnd.bottom)) > 1f
    }.let { card.getOrNull(it + 1)?.first ?: 0.0 }
    println("TRACCE-M6 la card sollevata del contestuale e' posata (entro 1 px) a %.0f ms; il velo e' pieno a %d ms".format(
      cardStill, dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerFadeInMillis))
    println("TRACCE-M6 voci a fuoco in tutti i menu a ${FluidMotion.MenuContentFocusMillis} ms (il contestuale a ${FluidMotion.ContextMenuFocusMillis})")
    for (r in rows) assertTrue("${r.name}: la nascita finisce", r.still > 0.0)
  }
}
