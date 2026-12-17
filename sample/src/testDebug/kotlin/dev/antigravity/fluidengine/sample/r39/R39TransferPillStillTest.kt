package dev.antigravity.fluidengine.sample.r39

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithContentDescription
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.activity.toLiveUpdate
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R39 · E-170 · L'anello della pillola gira solo se un lavoro è davvero in corso, per ogni mescolanza di stati. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39TransferPillStillTest : R39TransferScene() {
  private var items by mutableStateOf(emptyList<FluidTransferItem>())

  private fun item(id: String, state: FluidTransferState, total: Long = 100L) =
    FluidTransferItem(id, "Foto $id", FluidTransferDirection.Copy, state, 25L, total)

  private fun host(glass: Boolean) = show(glass = glass) {
    FluidTransferActivity(activities, FluidTransferOverview(items), controls, onOpen = {})
    FluidScreen(title = "Archivio", toolbar = { title(FluidToolbarTitleMode.Inline) }) {}
  }

  /** La stessa regola del disegno: senza misura, senza pausa e senza «aspetta la persona» l'anello gira. */
  private fun spins(): Boolean = activities.current!!.let { it.progress == null && !it.paused && !it.attention }

  @Test fun tutteLeMescolanze() {
    items = listOf(item("a", FluidTransferState.Queued))
    host(glass = false)
    val states = listOf(
      FluidTransferState.Queued, FluidTransferState.Running, FluidTransferState.Waiting,
      FluidTransferState.Paused, FluidTransferState.Conflict, FluidTransferState.Review,
    )
    val wrong = mutableListOf<String>()
    // Ogni gruppo di stati presenti insieme, col peso noto e ignoto, nei due ordini.
    for (mask in 1 until (1 shl states.size)) {
      val present = states.filterIndexed { bit, _ -> mask and (1 shl bit) != 0 }
      for (total in listOf(100L, -1L)) for (order in listOf(present, present.reversed())) {
        items = order.mapIndexed { index, state -> item("$index", state, total) }
        advance(32)
        if (FluidTransferState.Running in present) continue
        if (spins()) wrong += "$present peso $total"
        val outside = activities.current!!.toLiveUpdate()
        if (outside.indeterminate && !outside.paused) wrong += "notifica: $present peso $total"
      }
    }
    assertEquals("gira senza un lavoro in corso", emptyList<String>(), wrong)
  }

  private var where = ""

  /** Quanti pixel della pillola cambiano da soli, a riposo. */
  private fun moving(title: String): Int {
    val box = compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().first().boundsInWindow
    repeat(6) { advance(700); shot().recycle() }
    fun pixels(): IntArray {
      val image = shot()
      val area = IntArray(box.width.toInt() * box.height.toInt())
      image.getPixels(area, 0, box.width.toInt(), box.left.toInt(), box.top.toInt(), box.width.toInt(), box.height.toInt())
      image.recycle()
      return area
    }
    val before = pixels()
    advance(200)
    val after = pixels()
    val changed = before.indices.filter { before[it] != after[it] }
    if (changed.isNotEmpty()) {
      // Se la prova cade: l'anello muove circa 300 pixel a ogni passo; un cambio grande e uno solo non è l'anello.
      val width = box.width.toInt()
      val next = List(4) { advance(200); pixels() }
      val steps = (listOf(after) + next).zipWithNext { a, b -> a.indices.count { a[it] != b[it] } }
      where = "x ${changed.minOf { it % width }}..${changed.maxOf { it % width }}, y ${changed.first() / width}..${changed.last() / width} " +
        "su ${width}x${box.height.toInt()}, poi $steps"
    }
    return changed.size
  }

  @Test fun inAttesaDelWifiConUnEsitoStaFerma() {
    items = listOf(item("a", FluidTransferState.Waiting), item("r", FluidTransferState.Review))
    host(glass = true)
    val moved = moving("2 trasferimenti")
    assertEquals("la pillola si muove da ferma: $where", 0, moved)
  }

  @Test fun conUnLavoroInCorsoEUnEsitoGira() {
    items = listOf(item("a", FluidTransferState.Running), item("r", FluidTransferState.Review))
    host(glass = true)
    assert(moving("2 trasferimenti") > 50) { "un lavoro in corso si vede" }
  }
}
