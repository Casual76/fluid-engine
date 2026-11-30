package dev.antigravity.fluidengine.ui.glass.field.trace

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.FluidContextScrimTuning
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOrder
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.fluidMenuReverses
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * M6b · La fine della nascita sul vetro disegnato (l'anello della goccia come lo rende lo shader), dopo il Tab S9
 * (`sessioni/movimento/m6/tablet.md`): il gruppo e «Altro» erano fermi del tutto a ~650–690 ms invece dei 550 scelti, il
 * contestuale a ~760–775 invece di 700, con movimenti sotto i 3 px; e a vetro fermo le voci si spostavano di una frazione di
 * pixel tutte insieme in un fotogramma.
 *
 * «Fermo del tutto»: il primo istante da cui il vetro resta entro [RestPx] dalla sua posa (quanto la goccia si dice posata,
 * `FluidMotion.DropRestPx`). Deve esserlo entro la fine scelta da Alessio, al piu' un fotogramma dopo.
 */
class FineNascitaTracceTest {

  private val RestPx = FluidMotion.DropRestPx

  /** Il primo istante da cui il vetro disegnato [bounds] resta entro [px] dalla posa (l'ultimo fotogramma). */
  private fun stillAt(bounds: List<Pair<Double, Rect>>, px: Float): Double {
    val end = bounds.last().second
    fun away(r: Rect) = maxOf(abs(r.left - end.left), abs(r.top - end.top), abs(r.right - end.right), abs(r.bottom - end.bottom))
    val last = bounds.indexOfLast { away(it.second) > px }
    return bounds.getOrNull(last + 1)?.first ?: 0.0
  }

  private fun frameOf(bounds: List<Pair<Double, Rect>>): Double = bounds[1].first - bounds[0].first

  /** Il menu della fase `tasto` ([TastoTraces]), con la goccia di serie. */
  private fun bar(group: Boolean): MenuBuilt {
    val automatic = fluidMenuReverses(FluidMenuOrder.Automatic, opensUpward = true, fromButton = true)
    return buildMenuTrace(
      OggiMenuApertura.scene(
        density = 1.5f, lensDp = FluidMetrics.GlassButtonLens.value, iconDp = FluidMetrics.BarIconSize.value, reversed = automatic,
      ),
      dress = TraceDress.Liquid, name = if (group) "gruppo" else "tasto", phase = "m6b", unified = true,
      variant = MenuTraceVariant(grouped = group, pointOfLight = true, corrected = true),
    )
  }

  /** Il primo istante da cui la goccia resta dichiarata posata ([quiet]: ms, posata). */
  private fun quietAt(quiet: List<Pair<Double, Boolean>>): Double {
    val last = quiet.indexOfLast { !it.second }
    return quiet.getOrNull(last + 1)?.first ?: Double.NaN
  }

  @Test
  fun theGlassIsAtRestWithinTheChosenTimes() {
    val tasto = bar(group = false)
    val gruppo = bar(group = true)
    val contestuale = F5a4ContextTraces.build(FluidContextScrimTuning.Default, dark = false, corrected = true)
    class Row(val name: String, val bounds: List<Pair<Double, Rect>>, val quiet: List<Pair<Double, Boolean>>, val end: Double)
    val rows = listOf(
      Row("tasto", tasto.openBounds, tasto.openQuiet, FluidMotion.MenuBirthMillis.toDouble()),
      Row("gruppo (e «Altro»)", gruppo.openBounds, gruppo.openQuiet, FluidMotion.MenuBirthMillis.toDouble()),
      Row("contestuale", contestuale.menuOpenBounds, contestuale.menuOpenQuiet, FluidMotion.ContextMenuBirthMillis.toDouble()),
    )
    val table = StringBuilder(
      "| menu | fine scelta ms | fermo entro 1 px ms | entro %.2f px ms | goccia posata ms |\n|---|---|---|---|---|\n".format(RestPx),
    )
    for (r in rows) {
      table.append("| %s | %.0f | %.0f | %.0f | %.0f |\n".format(r.name, r.end, stillAt(r.bounds, 1f), stillAt(r.bounds, RestPx), quietAt(r.quiet)))
    }
    println("TRACCE-M6B fermo del tutto\n$table")
    for (r in rows) {
      val still = stillAt(r.bounds, RestPx)
      assertTrue("${r.name}: entro 0,25 px a %.0f ms, la fine scelta e' %.0f".format(still, r.end), still <= r.end + frameOf(r.bounds) + 0.5)
    }
    // La goccia si dichiara posata (la lente in moto spenta del tutto) entro ~50 ms dalla fine scelta: dopo la fine resta solo
    // la lente che si spegne (sotto lo 0,2%) e un anello che si muove di centesimi di pixel. Il tasto (B1 a) non l'ho accorciato.
    for (r in rows.drop(1)) {
      val quiet = quietAt(r.quiet)
      assertTrue("${r.name}: goccia posata a %.0f ms, la fine scelta e' %.0f".format(quiet, r.end), quiet <= r.end + 60.0)
    }
  }

  @Test
  fun theItemsDoNotJumpWhenTheGlassSettles() {
    // Lo scarto della voce piu' spostata dal suo riquadro (dp), come lo vede la lente: nel tasto e nel gruppo nati come Apple.
    for (group in listOf(false, true)) {
      val built = bar(group)
      val shift = built.rowShift
      assertTrue("nascita di Apple", built.born && shift.size > 10)
      val steps = shift.zipWithNext { a, b -> b.first to abs(b.second - a.second) }
      // Dal pieno in poi: il vetro si assesta, le voci seguono senza scatti.
      val tail = steps.filter { it.first >= 300.0 }
      val worst = tail.maxByOrNull { it.second }
      val moving = steps.filter { it.second > 0f }
      val last = moving.lastOrNull()
      val before = moving.getOrNull(moving.size - 2)
      val name = if (group) "gruppo" else "tasto"
      println("TRACCE-M6B voci $name: passo piu' grande dopo 300 ms %.4f dp a %.0f ms; gli ultimi passi %s".format(
        worst?.second ?: 0f, worst?.first ?: 0.0,
        moving.takeLast(6).joinToString { "%.4f dp a %.0f ms".format(it.second, it.first) },
      ))
      // L'ultimo passo, quando la goccia si posa e il ritaglio sparisce: non piu' grande del passo prima (le voci arrivano
      // col vetro, senza un salto alla fine), o sotto un centesimo di pixel a 1,5x.
      val lastStep = last?.second ?: 0f
      assertTrue(
        "$name: salto alla posa %.4f dp a %.0f ms, il passo prima %.4f dp".format(lastStep, last?.first ?: 0.0, before?.second ?: 0f),
        lastStep <= maxOf(0.007f, (before?.second ?: 0f) + 0.001f),
      )
    }
  }
}
