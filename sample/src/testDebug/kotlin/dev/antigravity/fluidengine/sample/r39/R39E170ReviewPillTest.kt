package dev.antigravity.fluidengine.sample.r39

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityKind
import dev.antigravity.fluidengine.ui.fluid.activity.toLiveUpdate
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferActivity
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39E170ReviewPillTest : R39TransferScene() {
  private val review = FluidTransferItem("a", "Foto", FluidTransferDirection.Copy, FluidTransferState.Review, 75L, 100L)
  private val active = review.copy(state = FluidTransferState.Running, bytesDone = 25L)
  private var items by mutableStateOf(listOf(review))

  private fun host(scale: Float = 1f, glass: Boolean = false) {
    show(scale, glass) {
      FluidTransferActivity(activities, FluidTransferOverview(items), controls, onOpen = { calls += "open" })
      FluidScreen(title = "Archivio", toolbar = { title(FluidToolbarTitleMode.Inline) }) {}
    }
  }

  private fun speech(title: String) = compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes()
    .mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
    .also { assertTrue("Titolo assente: $title", it.isNotEmpty()) }

  private fun noProgress(title: String, reviewOnly: Boolean = true) {
    val spoken = speech(title)
    assertTrue("TalkBack: $spoken", spoken.none { "%" in it })
    if (reviewOnly) {
      assertTrue("TalkBack: $spoken", spoken.all { it == "Da controllare" })
      assertTrue(activities.current!!.actions.isEmpty())
    }
    assertNull(activities.current!!.progress)
    assertNull(activities.current!!.toLiveUpdate().progress)
    assertTrue(compose.onAllNodesWithText("%", substring = true).fetchSemanticsNodes().isEmpty())
  }

  private fun open(title: String) {
    compose.onNode(hasContentDescription(title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    advance(900)
    assertTrue(activities.expanded)
  }

  @Test fun esitoConByteResiduiApriERimozioneSenzaSpunta() {
    host()
    noProgress("Foto")
    open("Foto")
    noProgress("Foto")
    compose.onNode(hasText("Apri") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    advance(600)
    assertEquals(listOf("open"), calls)
    items = emptyList()
    advance(200)
    assertNull(activities.current)
    assertFalse(activities.expanded)
  }

  @Test fun laSchedaMostraSoloIconaComeUnAttivitaSenzaAnello() {
    host(glass = true)
    open("Foto")
    fun iconPixels(): List<Int> {
      repeat(3) { shot().recycle(); advance(100) }
      val row = compose.onAllNodesWithContentDescription("Foto").fetchSemanticsNodes()
        .maxBy { it.boundsInWindow.top }.boundsInWindow
      val image = shot()
      val size = (30 * compose.density.density).roundToInt()
      val top = row.center.y.roundToInt() - size / 2
      return List(size * size) { image.getPixel(row.left.roundToInt() + it % size, top + it / size) }
    }
    val actual = iconPixels()
    val shown = activities.current!!
    // Riferimento con lo stesso disegno e la stessa posizione, esplicitamente senza anello.
    val plain = FluidActivityKind.custom("fermo", shown.icon!!, ring = false)
    compose.runOnIdle { activities.publish(shown.copy(kind = plain, progress = null)) }
    advance(900)
    val expected = iconPixels()
    assertTrue("icona visibile", expected.distinct().size > 5)
    assertTrue("icona intera senza anello", expected.indices.count { expected[it] != actual[it] } < expected.size / 100)
  }

  @Test fun piuEsitiSenzaTotaleAlDuecentoPerCento() {
    items = listOf(review.copy(bytesTotal = -1L), review.copy(id = "b"))
    host(2f)
    noProgress("2 trasferimenti")
    open("2 trasferimenti")
    noProgress("2 trasferimenti")
    compose.onNode(hasText("Apri") and hasClickAction()).assertExists()
  }

  @Test fun daControllarePoiAttivoPoiDiNuovoDaControllare() {
    host()
    items = listOf(active)
    advance(800)
    assertTrue(speech("Foto").all { "25%" in it })
    items = listOf(review)
    advance(800)
    noProgress("Foto")
  }

  @Test fun unAttivoEQuattroEsitiNonMostranoLaPercentualeDelSoloAttivo() {
    items = listOf(active) + List(4) { review.copy(id = "r$it") }
    host()
    noProgress("5 trasferimenti", reviewOnly = false)
    assertEquals("Da controllare: 4", activities.current!!.detail)
    open("5 trasferimenti")
    assertTrue(compose.onAllNodesWithText("Da controllare: 4").fetchSemanticsNodes().isNotEmpty())
    noProgress("5 trasferimenti", reviewOnly = false)
    compose.onNode(hasText("Pausa") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(listOf("pause:a"), calls)
    // Stesso capofila e titolo di prima. Cambia solo la presenza di esiti nel totale.
    items = listOf(active) + List(4) { review.copy(id = "r$it", state = FluidTransferState.Paused) }
    advance(900)
    assertEquals(0.65f, activities.current!!.progress!!.invoke(), 0.001f)
    items = listOf(active, review.copy(id = "b", state = FluidTransferState.Paused))
    advance(900)
    assertEquals(0.5f, activities.current!!.progress!!.invoke(), 0.001f)
    assertTrue(speech("2 trasferimenti").all { "50%" in it })
  }

  @Test fun unAttivoEUnConflittoNonMostranoLaPercentualeDelSoloAttivo() {
    val conflict = review.copy(id = "c", state = FluidTransferState.Conflict)
    items = listOf(active, conflict)
    host()
    noProgress("2 trasferimenti", reviewOnly = false)
    // Due conflitti: nessuna delle due frazioni è quella del totale.
    items = listOf(conflict, conflict.copy(id = "d", bytesDone = 10L))
    advance(900)
    noProgress("2 trasferimenti", reviewOnly = false)
    // Da solo il conflitto tiene la sua misura, e l'attivo da solo riprende la sua.
    items = listOf(conflict)
    advance(900)
    assertEquals(0.75f, activities.current!!.progress!!.invoke(), 0.001f)
    items = listOf(active)
    advance(900)
    assertEquals(0.25f, activities.current!!.progress!!.invoke(), 0.001f)
  }
}
