package dev.antigravity.fluidengine.aiui

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.aiui.aria.AriaPearlPalette
import dev.antigravity.fluidengine.aiui.halo.FluidHaloColours
import dev.antigravity.fluidengine.aiui.halo.FluidHaloMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.68 · `FluidHaloColours.aurora()` (K-07.7 della Fluid Keyboard): l'alone accanto alla Perla coi colori della Perla,
 * non con quelli del tema (con quelli di serie verde acqua). Sulla base (`f748c6b`) non compila: il preset non c'è.
 */
class F8p68HaloAuroraTest {
  @Test fun `aurora ha i tre colori di Aria e il rosso della Perla`() {
    val aurora = FluidHaloColours.aurora()
    assertEquals("il blu", Color(0xFF3457FF), aurora.accent)
    assertEquals("il viola", Color(0xFF8B5CFF), aurora.secondary)
    assertEquals("il filo d'acqua", Color(0xFF3FD9F2), aurora.tertiary)
    assertEquals("il primo tono d'errore della Perla", Color(0xFFD93A4A), aurora.error)
  }

  @Test fun `aurora si legge dalla Perla stessa`() {
    val aurora = FluidHaloColours.aurora()
    val tones = AriaPearlPalette.Aurora
    listOf(aurora.accent, aurora.secondary, aurora.tertiary).forEachIndexed { i, colour ->
      assertEquals("rosso del tono $i", tones[i * 3], colour.red, 0.5f / 255f)
      assertEquals("verde del tono $i", tones[i * 3 + 1], colour.green, 0.5f / 255f)
      assertEquals("blu del tono $i", tones[i * 3 + 2], colour.blue, 0.5f / 255f)
    }
    val error = AriaPearlPalette.Error
    assertEquals(error[0], aurora.error.red, 0.5f / 255f)
    assertEquals(error[1], aurora.error.green, 0.5f / 255f)
    assertEquals(error[2], aurora.error.blue, 0.5f / 255f)
  }

  @Test fun `i cicli dell'alone aurora restano nei colori di Aria`() {
    val aurora = FluidHaloColours.aurora()
    val aria = setOf(aurora.accent, aurora.secondary, aurora.tertiary)
    for (mood in listOf(FluidHaloMood.IDLE, FluidHaloMood.LISTENING, FluidHaloMood.WORKING, FluidHaloMood.WRITING, FluidHaloMood.DONE)) {
      val cycle = aurora.cycle(mood)
      assertEquals(6, cycle.size)
      assertTrue("$mood: ${cycle.map { it.copy(alpha = 1f) }}", cycle.all { it.copy(alpha = 1f) in aria })
    }
    // L'errore è il rosso della Perla, con un accenno del blu.
    assertTrue(aurora.cycle(FluidHaloMood.ERROR).all { it.copy(alpha = 1f) == aurora.error || it.copy(alpha = 1f) == aurora.accent })
  }
}
