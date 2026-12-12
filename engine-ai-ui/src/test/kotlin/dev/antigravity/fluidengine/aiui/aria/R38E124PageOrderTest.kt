package dev.antigravity.fluidengine.aiui.aria

import org.junit.Assert.assertEquals
import org.junit.Test

class R38E124PageOrderTest {
  private val state = FluidAskAriaState()
  private val turns = ('A'..'H').associateWith { FluidAskAriaTurn(it.toString(), "Domanda $it", FluidAriaState.Done) }

  private fun page(ids: String, partial: Boolean = true) {
    state.syncTurns(ids.map { turns.getValue(it) }, partial, state.conversationKey)
  }

  private val shown get() = (state.earlier + listOfNotNull(state.turn)).joinToString("") { it.id }

  @Test fun interleavedPagesPreserveTheAbsentPredecessors() {
    page("ACEH")
    page("ABDF")
    // La seconda pagina non conosce H. La terza colloca D prima di C,
    // ma non ripete B che deve precedere D, né E che segue C.
    assertEquals("H", state.turn?.id)
    page("DCFH")
    assertEquals("ABDC", shown.take(4))
    assertEquals("H", state.turn?.id)
    repeat(4) {
      page("EFGH")
      page("ABDF")
      page("DCFH")
      assertEquals("ABDCEFGH", shown)
    }
    page("ABDCEFGH", partial = false)
    assertEquals("ABDCEFGH", shown)
  }

  @Test fun aPartialPageCanOrderAllKnownTurnsBeforeTheCompleteList() {
    page("ACD")
    page("AB")
    page("ABCD")
    assertEquals("ABCD", shown)
    page("ACD", partial = false)
    page("ABCD")
    assertEquals("ACD", shown)
  }

  @Test fun allPairsOfPagesAndFullListsEndLikeTheDirectList() {
    val slices = (0..15).map { mask -> "ABCD".filterIndexed { index, _ -> mask and (1 shl index) != 0 } }
    for (first in slices) for (second in slices) for (last in slices) {
      val current = FluidAskAriaState()
      fun receive(ids: String, partial: Boolean) = current.syncTurns(ids.map { turns.getValue(it) }, partial)
      receive(first, true)
      receive(second, true)
      receive(last, false)
      assertEquals("$first, $second, $last", last, (current.earlier + listOfNotNull(current.turn)).joinToString("") { it.id })
    }
  }
}
