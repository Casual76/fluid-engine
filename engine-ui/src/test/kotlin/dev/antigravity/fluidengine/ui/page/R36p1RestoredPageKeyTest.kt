package dev.antigravity.fluidengine.ui.page

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36.1 · PN-05 (Pampa Notes): una voce ripresa con `restoreState` è un oggetto nuovo con la chiave di quella salvata.
 * Lo stato dell'host la tratta come la stessa pagina: prende il posto della vecchia, e la pagina sopra e quella sotto
 * non hanno mai la stessa chiave (in composizione sarebbero due `SaveableStateProvider` con la stessa chiave). La prova
 * con `FluidNavHost` vero e `restoreState` è `R36p1PN05RestoredTabTest`, nel modulo `sample`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R36p1RestoredPageKeyTest {
  /** Come una `NavBackStackEntry`: uguale solo a se stessa, con la chiave nell'id. */
  private class Entry(val id: String) {
    override fun toString() = id
  }

  private val clock = BroadcastFrameClock()
  private val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher() + clock)
  private var settled = 0
  private val state = FluidPageHostState().also {
    it.scope = scope
    it.width = 1600f
    it.keyOf = { page -> (page as Entry).id }
    it.onSettled = { settled++ }
  }
  private var now = 0L

  private val home = Entry("home")
  private val materie = Entry("materie")
  private val cartella = Entry("cartella")
  private val nota = Entry("nota")
  private val altro = Entry("altro")
  private val materie2 = Entry("materie")
  private val cartella2 = Entry("cartella")

  @After fun close() = scope.cancel()

  private fun frames(count: Int) = repeat(count) {
    now += 16_666_667L
    clock.sendFrame(now)
    assertOneKeyOnStage()
  }

  private fun assertOneKeyOnStage() {
    val upper = state.upper ?: return
    val lower = state.lower ?: return
    assertNotEquals("sopra e sotto con la stessa chiave", state.keyOf(upper), state.keyOf(lower))
  }

  @Test fun laVoceRipresaPrendeIlPostoDiQuellaSottoEIlPopContinua() {
    state.onStack(listOf(home, materie, cartella, nota))
    state.onStack(listOf(home, materie, cartella))
    frames(3)
    assertEquals(FluidPageMove.Pop, state.kind)
    val travel = state.travelPx
    assertTrue(travel > 0f)

    state.onStack(listOf(home, materie2, cartella2))

    assertOneKeyOnStage()
    assertEquals(FluidPageMove.Pop, state.kind)
    assertSame(nota, state.upper)
    assertSame(cartella2, state.lower)
    assertSame(nota, state.from)
    assertSame(cartella2, state.to)
    assertEquals("il fotogramma non salta", travel, state.travelPx, 0f)
    frames(120)
    assertFalse(state.isMoving)
    assertSame(cartella2, state.upper)
    assertSame(materie2, state.lower)
  }

  @Test fun aRiposoLaVoceRipresaNonMuoveNienteETieneIRegistri() {
    state.onStack(listOf(home, materie, cartella))
    state.ownPageBackground[cartella] = Color.Black
    val before = settled

    state.onStack(listOf(home, materie2, cartella2))

    assertFalse(state.isMoving)
    assertSame(cartella2, state.upper)
    assertSame(materie2, state.lower)
    assertEquals("a riposo subito: le voci finiscono la transizione", before + 1, settled)
    assertEquals(Color.Black, state.ownPageBackground[cartella2])
    assertFalse(cartella in state.ownPageBackground)
  }

  @Test fun laSchedaLasciataPrimaDiPosarsiNonFaMuovereLaPaginaCheTorna() {
    state.onStack(listOf(home, materie, cartella))
    state.onStack(listOf(home, altro))
    assertSame(altro, state.pendingPlacement)
    assertSame(cartella, state.lower)

    state.onStack(listOf(home, materie2, cartella2))

    assertOneKeyOnStage()
    assertFalse("si vedeva gia' la cartella: niente da muovere", state.isMoving)
    assertSame(cartella2, state.upper)
    assertSame(materie2, state.lower)
  }

  @Test fun laSchedaPosataLasciaIlPostoAllaPaginaCheTornaConUnPush() {
    state.onStack(listOf(home, materie, cartella))
    state.onStack(listOf(home, altro))
    state.pagePlaced(altro)

    state.onStack(listOf(home, materie2, cartella2))

    assertOneKeyOnStage()
    assertEquals(FluidPageMove.Push, state.kind)
    assertSame(cartella2, state.upper)
    assertSame(altro, state.lower)
    frames(120)
    assertFalse(state.isMoving)
    assertSame(cartella2, state.upper)
  }
}
