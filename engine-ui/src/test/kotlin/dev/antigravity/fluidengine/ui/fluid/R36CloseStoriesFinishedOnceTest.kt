package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R36 · MG-06 · `onFinished` di [FluidStories] scatta **una volta** per ogni arrivo in fondo: altri «Successiva» (il tocco,
 * l'azione di TalkBack, l'orologio) sulla storia finale già a 1f non lo richiamano. Torna a valere solo lasciando la fine
 * ([FluidStoriesState.previous], [FluidStoriesState.goTo], `next()` verso un'altra storia) o a una nuova apertura
 * (`restart()`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it")
class R36CloseStoriesFinishedOnceTest {

  private class Ends(val state: FluidStoriesState) {
    var finished = 0
    var closed = 0

    init {
      state.onEnd = fluidStoriesEndHandler(state = state, onFinished = { finished++ }, close = { closed++ })
    }
  }

  private fun stories(count: Int, index: Int): FluidStoriesState =
    FluidStoriesState(initialIndex = 0, index = index, paused = false).also { it.count = count }

  @Test
  fun `MG-06 tre Successiva in fondo chiamano onFinished una volta sola`() {
    val state = stories(count = 3, index = 2)
    val ends = Ends(state)

    repeat(3) { state.next() }

    assertEquals("onFinished una volta, non a ogni tocco in fondo", 1, ends.finished)
    assertEquals("con onFinished il visore non si chiude", 0, ends.closed)
    assertEquals(2, state.index)
    assertEquals("la barra resta piena", 1f, state.progress, 0f)
  }

  @Test
  fun `MG-06 previous e poi di nuovo in fondo richiama onFinished`() {
    val state = stories(count = 3, index = 2)
    val ends = Ends(state)

    state.next()
    state.next()
    assertEquals(1, ends.finished)

    state.previous()
    assertEquals(1, state.index)
    state.next()
    assertEquals("next() verso la storia finale non e' ancora la fine", 1, ends.finished)
    assertEquals(2, state.index)
    state.next()
    assertEquals("di nuovo in fondo dopo esserne uscito: richiama", 2, ends.finished)
    state.next()
    assertEquals(2, ends.finished)
  }

  @Test
  fun `MG-06 una storia sola - previous e goTo la riaprono da capo e lasciano la fine`() {
    val state = stories(count = 1, index = 0)
    val ends = Ends(state)

    state.next()
    state.next()
    assertEquals(1, ends.finished)

    // Sulla prima, previous() la riprende da capo: la fine e' lasciata.
    state.previous()
    assertEquals(0f, state.progress, 0f)
    state.next()
    state.next()
    assertEquals(2, ends.finished)

    state.goTo(0)
    state.next()
    state.next()
    assertEquals(3, ends.finished)
  }

  @Test
  fun `MG-06 restart azzera il segno`() {
    val state = stories(count = 1, index = 0)
    val ends = Ends(state)

    state.next()
    state.next()
    assertEquals(1, ends.finished)

    assertTrue(state.finishedFired)
    state.restart()
    assertFalse("una nuova apertura azzera il segno", state.finishedFired)
    state.next()
    state.next()
    assertEquals("una nuova apertura richiama onFinished in fondo", 2, ends.finished)
  }

  @Test
  fun `MG-06 il segno si salva a una rotazione e un salvataggio di prima vale no`() {
    val state = stories(count = 3, index = 2)
    Ends(state)
    state.next()
    assertTrue(state.finishedFired)

    val scope = SaverScope { true }
    val saved = with(FluidStoriesState.Saver) { scope.save(state) }!!
    val restored = FluidStoriesState.Saver.restore(saved)!!
    assertEquals(2, restored.index)
    assertTrue("dopo la rotazione onFinished non scatta di nuovo", restored.finishedFired)
    val restoredEnds = Ends(restored.also { it.count = 3 })
    restored.next()
    assertEquals(0, restoredEnds.finished)

    // Lo stato salvato prima della R36 (tre numeri) si ripristina senza il segno.
    val legacy = FluidStoriesState.Saver.restore(listOf(0, 2, 0))!!
    assertFalse(legacy.finishedFired)
    assertEquals(2, legacy.index)
  }

  @Test
  fun `MG-06 senza onFinished la fine chiude come sempre`() {
    val state = stories(count = 2, index = 1)
    var closed = 0
    state.onEnd = fluidStoriesEndHandler(state = state, onFinished = null, close = { closed++ })

    state.next()

    assertEquals(1, closed)
  }
}
