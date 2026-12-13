package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R38 · P-77, dalla revisione indipendente (rilievo 2) · La tastiera già aperta che cambia altezza (la striscia dei
 * suggerimenti, le emoji, un'altra tastiera): Android anima da un'altezza aperta all'altra. Con `ControlRow` il velo resta
 * accorciato per tutto il passaggio, senza riallungarsi; con `controlRowWhenTight` alla soglia passa in modo continuo,
 * senza salti fra due fotogrammi.
 */
class R38P77ImeResizeTest {
  private val row = FluidTopVeilWithIme.ModeControlRow
  private val tight = FluidTopVeilWithIme.ModeWhenTight

  private fun trace(mode: Int, from: Int, to: Int, room: Float = 1000f, needed: Float = 0f): List<Float> =
    (0..10).map { i ->
      val now = from + (to - from) * i / 10
      // a metà animazione: sorgente e bersaglio; alla fine ferma (sorgente = bersaglio = adesso)
      if (i == 10) fluidTopVeilShortening(mode, false, to, to, to, room, needed)
      else fluidTopVeilShortening(mode, false, now, from, to, room, needed)
    }

  @Test fun controlRow_tastieraCheCresceDaAperta_restaAccorciato() {
    val before = fluidTopVeilShortening(row, false, 600, 600, 600, 1000f, 0f)
    val t = trace(row, 600, 800)
    println("R38 P-77 cresce 600→800: prima=$before durante=$t")
    assertEquals(1f, before, 0f)
    t.forEach { assertEquals("ControlRow, cresce: $t", 1f, it, 0.001f) }
  }

  @Test fun controlRow_tastieraCheCalaDaAperta_restaAccorciato() {
    val t = trace(row, 800, 600)
    println("R38 P-77 cala 800→600: durante=$t")
    t.forEach { assertEquals("ControlRow, cala: $t", 1f, it, 0.001f) }
  }

  @Test fun whenTight_attraversaLaSoglia_salto() {
    // spazio 1000 px, chiede 300: 600 basta (400 restano), 800 no (200).
    val before = fluidTopVeilShortening(tight, false, 600, 600, 600, 1000f, 300f)
    val up = trace(tight, 600, 800, 1000f, 300f)
    val down = trace(tight, 800, 600, 1000f, 300f)
    println("R38 P-77 soglia: prima=$before cresce=$up cala=$down")
    val jumps = (listOf(before) + up).zipWithNext { a, b -> kotlin.math.abs(b - a) }.max()
    val jumpsDown = down.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max()
    assertEquals("salto massimo fra due fotogrammi, cresce: $up", 0f, jumps, 0.2f)
    assertEquals("salto massimo fra due fotogrammi, cala: $down", 0f, jumpsDown, 0.2f)
  }
}
