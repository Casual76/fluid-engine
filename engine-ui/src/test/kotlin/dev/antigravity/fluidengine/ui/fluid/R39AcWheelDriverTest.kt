package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-AC · Il moto di una colonna quando qualcuno vuole il valore **prima** che si fermi: «Conferma» del foglio data e ora
 * ([FluidWheelDriver.stopOnCentre]), un'azione di TalkBack o una freccia della tastiera ([FluidWheelDriver.step]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R39AcWheelDriverTest {
  private object Silent : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) = Unit
  }

  /** Una ruota col suo chiamante, che accetta ogni scelta come farebbe l'app. */
  private class Wheel(
    private val count: Int, var selected: Int, private val cyclic: Boolean = true, private val reduced: Boolean = false,
    private val allowed: ((Int) -> Boolean)? = null,
  ) {
    private val clock = BroadcastFrameClock()
    private val dispatcher = StandardTestDispatcher()
    private var nanos = 0L
    val told = mutableListOf<Int>()
    private fun column() = FluidWheelColumn(count, selected, { told += it; selected = it }, { it.toString() }, cyclic = cyclic, isEnabled = allowed)
    val driver = FluidWheelDriver(CoroutineScope(dispatcher + clock + Job()), column())

    init { compose() }

    fun compose() {
      driver.update(column(), rowPx = 64f, reducedMotion = reduced, haptics = Silent, enabled = true)
      driver.follow(selected)
    }

    fun frames(n: Int) {
      dispatcher.scheduler.runCurrent()
      repeat(n) {
        nanos += 16_666_667L
        clock.sendFrame(nanos)
        dispatcher.scheduler.runCurrent()
        compose()
      }
    }

    fun fling(speed: Float) { driver.grab(); driver.startDrag(); driver.release(speed) }
  }

  @Test fun `fermata a meta' lancio resta sulla voce al centro e non avvisa piu'`() {
    for (after in listOf(3, 12, 30, 90)) {
      val wheel = Wheel(60, 0)
      wheel.fling(24f)
      wheel.frames(after)
      assertTrue("gira ancora dopo $after", wheel.driver.turning)
      val seen = wheel.driver.centred
      wheel.driver.stopOnCentre()
      assertFalse(wheel.driver.turning)
      assertEquals("la voce al centro non salta", seen, wheel.driver.centred)
      wheel.selected = seen
      wheel.frames(300)
      assertEquals(seen, wheel.driver.centred)
      assertEquals("ferma su una voce intera", fluidDetentRound(wheel.driver.position), wheel.driver.position, 0f)
      assertEquals("nessun avviso dalla corsa fermata", emptyList<Int>(), wheel.told)
    }
  }

  @Test fun `ferma o gia' scelta, fermarla non fa niente`() {
    val wheel = Wheel(60, 7)
    wheel.driver.stopOnCentre()
    assertEquals(7f, wheel.driver.position, 0f)
    wheel.selected = 12
    wheel.frames(2)
    assertFalse("insegue una scelta, non gira per il dito", wheel.driver.turning)
    wheel.driver.stopOnCentre()
    wheel.frames(240)
    assertEquals(12, wheel.driver.centred)
  }

  @Test fun `lasciata correre avvisa una volta, e poi non gira piu'`() {
    val wheel = Wheel(60, 0)
    wheel.fling(12f)
    wheel.frames(600)
    assertFalse(wheel.driver.turning)
    assertEquals(listOf(wheel.driver.centred), wheel.told)
  }

  @Test fun `un passo durante il lancio parte dalla voce al centro e vince sul lancio`() {
    for (reduced in listOf(false, true)) {
      val wheel = Wheel(60, 0, reduced = reduced)
      wheel.fling(if (reduced) 10f else 24f)
      wheel.frames(if (reduced) 6 else 20)
      assertTrue(wheel.driver.turning)
      val seen = wheel.driver.centred
      assertTrue(wheel.driver.step(1))
      wheel.frames(400)
      assertEquals(listOf(seen + 1), wheel.told)
      assertEquals(seen + 1, wheel.driver.centred)
    }
  }

  @Test fun `in fondo a una ruota che non gira un passo in piu' ferma il lancio e basta`() {
    val wheel = Wheel(10, 5, cyclic = false)
    wheel.fling(40f)
    while (wheel.driver.turning && wheel.driver.centred < 9) wheel.frames(1)
    assertTrue(wheel.driver.turning)
    assertTrue(wheel.driver.step(1))
    wheel.frames(300)
    assertEquals(listOf(9), wheel.told)
    assertFalse("da ferma, oltre l'ultima non c'e' niente", wheel.driver.step(1))
  }

  @Test fun `una voce spenta al centro si ferma sulla piu' vicina che si puo' scegliere`() {
    val wheel = Wheel(60, 0, allowed = { it % 10 == 0 })
    wheel.fling(24f)
    wheel.frames(20)
    wheel.driver.stopOnCentre()
    wheel.selected = fluidWheelNearestEnabled(wheel.driver.centred, 60, true) { it % 10 == 0 }
    wheel.frames(300)
    assertEquals(0, wheel.driver.centred % 10)
  }

  @Test fun `una freccia tenuta premuta cambia meta senza aspettare`() {
    val wheel = Wheel(60, 0)
    repeat(12) { wheel.driver.step(1); wheel.compose(); wheel.frames(3) }
    assertEquals(12, wheel.selected)
    assertTrue("la ruota sta dietro al valore: ${wheel.driver.position}", 12f - wheel.driver.position < 4f)
    wheel.frames(240)
    assertEquals(12f, wheel.driver.position, 1e-3f)
    assertEquals((1..12).toList(), wheel.told)
  }
}
