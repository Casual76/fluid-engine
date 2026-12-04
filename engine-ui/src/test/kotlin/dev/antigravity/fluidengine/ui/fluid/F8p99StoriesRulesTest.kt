package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.99 (FY-10) · Le regole pure del visore di storie: dove un tocco torna indietro (rovesciato da destra a sinistra), il
 * trascinamento (giù col dito, su con l'elastico) e quando chiude, il «Tempo per agire» che allunga e mai accorcia, lo stato
 * (avanti, indietro, la fine che chiude, la pausa, la nuova apertura) e le parole nelle due lingue.
 */
class F8p99StoriesRulesTest {

  @Test
  fun `il terzo d'inizio torna indietro, rovesciato da destra a sinistra`() {
    val width = 900f
    assertTrue(fluidStoryTapGoesBack(10f, width, rtl = false))
    assertTrue(fluidStoryTapGoesBack(299f, width, rtl = false))
    assertFalse(fluidStoryTapGoesBack(301f, width, rtl = false))
    assertFalse(fluidStoryTapGoesBack(890f, width, rtl = false))
    // Da destra a sinistra l'inizio è a destra.
    assertTrue(fluidStoryTapGoesBack(890f, width, rtl = true))
    assertTrue(fluidStoryTapGoesBack(601f, width, rtl = true))
    assertFalse(fluidStoryTapGoesBack(599f, width, rtl = true))
    assertFalse(fluidStoryTapGoesBack(10f, width, rtl = true))
  }

  @Test
  fun `giu segue il dito, su cede come un elastico`() {
    val rubber = 48f
    assertEquals(0f, fluidStoriesPullOffset(0f, rubber), 0f)
    assertEquals(137f, fluidStoriesPullOffset(137f, rubber), 0f)
    val small = fluidStoriesPullOffset(-10f, rubber)
    assertTrue("in su si muove poco meno del dito: $small", small < 0f && small > -10f)
    val far = fluidStoriesPullOffset(-1_000f, rubber)
    assertTrue("in su al più l'elastico: $far", far >= -rubber && far < -47f)
  }

  @Test
  fun `chiude oltre la distanza o con una spinta giu, mai in su`() {
    val distance = 110f
    val velocity = 900f
    assertFalse(fluidStoriesPullCloses(80f, 100f, distance, velocity))
    assertTrue(fluidStoriesPullCloses(111f, 0f, distance, velocity))
    assertTrue("una spinta veloce chiude anche presto", fluidStoriesPullCloses(20f, 1_200f, distance, velocity))
    assertFalse("una spinta in su no", fluidStoriesPullCloses(-30f, -2_000f, distance, velocity))
    assertFalse("tirata giù e poi spinta in su torna", fluidStoriesPullCloses(60f, -900f, distance, velocity))
  }

  @Test
  fun `il tempo per agire allunga la storia e non la accorcia mai`() {
    assertEquals(7_000L, fluidStoryMillis(7_000L, null))
    assertEquals(20_000L, fluidStoryMillis(7_000L) { 20_000 })
    assertEquals(7_000L, fluidStoryMillis(7_000L) { 3_000 })
    assertEquals(7_000L, fluidStoryMillis(7_000L) { it })
  }

  @Test
  fun `avanti, indietro, e dopo l'ultima si chiude`() {
    val state = FluidStoriesState(initialIndex = 0, index = 0, paused = false)
    var ended = 0
    state.count = 3
    state.onEnd = { ended++ }
    state.progressState.floatValue = 0.5f
    state.next()
    assertEquals(1, state.index)
    assertEquals("una storia nuova parte da capo", 0f, state.progress, 0f)
    state.next()
    assertEquals(2, state.index)
    state.next()
    assertEquals("dopo l'ultima si chiude", 1, ended)
    assertEquals(2, state.index)
    state.previous()
    state.previous()
    assertEquals(0, state.index)
    state.progressState.floatValue = 0.7f
    state.previous()
    assertEquals("sulla prima, la stessa da capo", 0, state.index)
    assertEquals(0f, state.progress, 0f)
    state.goTo(9)
    assertEquals(2, state.index)
  }

  @Test
  fun `la pausa e una nuova apertura`() {
    val state = FluidStoriesState(initialIndex = 1, index = 1, paused = false)
    state.count = 4
    state.pause()
    assertTrue(state.paused)
    state.togglePause()
    assertFalse(state.paused)
    state.goTo(3)
    state.pause()
    state.held = true
    state.barsHidden = true
    state.restart()
    assertEquals("si riparte da quella chiesta", 1, state.index)
    assertFalse(state.paused)
    assertFalse(state.held)
    assertFalse(state.barsHidden)
  }

  @Test
  fun `l'inchiostro si legge sul fondo`() {
    assertEquals(Color.White, fluidStoryInkOn(Color(0xFF0B1E3F)))
    assertEquals(Color.Black.copy(alpha = 0.87f), fluidStoryInkOn(Color(0xFFFFD6E3)))
  }

  @Test
  fun `le parole nelle due lingue`() {
    val it = FluidStoriesLabels.of(FluidLanguage.Italian)
    val en = FluidStoriesLabels.of(FluidLanguage.English)
    assertEquals(listOf("Successiva", "Precedente", "Pausa", "Riprendi", "Chiudi"), listOf(it.next, it.previous, it.pause, it.resume, it.close))
    assertEquals(listOf("Next", "Previous", "Pause", "Resume", "Close"), listOf(en.next, en.previous, en.pause, en.resume, en.close))
    assertEquals("Storia 2 di 5", it.position(2, 5))
    assertEquals("Story 2 of 5", en.position(2, 5))
    assertEquals(FluidStoriesLabels(), it)
  }
}
