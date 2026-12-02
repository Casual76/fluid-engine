package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.ui.glass.field.trace.TodaySpring
import dev.antigravity.fluidengine.ui.glass.field.trace.glassTraceTimeNanos
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropFaces
import dev.antigravity.fluidengine.ui.glass.interaction.glassDropFaceAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Il peso delle voci durante il viaggio della goccia da una voce all'altra. */
class FluidSegmentedLabelTest {

  private val count = 3
  private val fps = 120

  /** Un fotogramma di un tocco: dove sta la goccia, quanto è premuta. */
  private class Frame(val value: Float, val pressure: Float)

  /** Un tocco dal segmento [from] al segmento [to], con le molle e la regola del rilascio di `GlassDragAnimation`. */
  private fun tap(from: Int, to: Int): List<Frame> {
    val value = TodaySpring(FluidMotion.dropValue(0.001f), from.toFloat(), to.toFloat())
    val pressIn = TodaySpring(FluidMotion.DropPress, 0f, 1f)
    val threshold = (count - 1) * 0.025f
    var release = 0
    while (release < fps * 2) {
      val n = glassTraceTimeNanos(release, fps)
      if (abs(value.value(n) - to) < threshold && pressIn.value(n) >= 0.96f) break
      release++
    }
    val at = glassTraceTimeNanos(release, fps)
    val pressOut = TodaySpring(FluidMotion.DropPress, pressIn.value(at), 0f, pressIn.velocity(at))
    val frames = ArrayList<Frame>()
    for (k in 0 until fps * 2) {
      val n = glassTraceTimeNanos(k, fps)
      val p = if (k < release) pressIn.value(n) else pressOut.value(glassTraceTimeNanos(k - release, fps))
      frames += Frame(value.value(n), p)
      if (k > release && pressOut.finished(glassTraceTimeNanos(k - release, fps)) && value.finished(n)) break
    }
    return frames
  }

  /** Quante volte una sequenza di valori cambia. */
  private fun <T> changes(seq: List<T>): Int = seq.zipWithNext().count { (a, b) -> a != b }

  @Test
  fun `during a tap each label changes look once, and only when the drop reaches it`() {
    for ((from, to) in listOf(0 to 2, 2 to 0, 0 to 1, 1 to 2)) {
      val frames = tap(from, to)
      val drop = frames.map { segmentedDropIndex(it.value, count) }
      val arriving = drop.map { segmentedLabelLooksSelected(to, it) }
      val leaving = drop.map { segmentedLabelLooksSelected(from, it) }
      assertEquals("$from → $to: l'etichetta d'arrivo", 1, changes(arriving))
      assertEquals("$from → $to: quella di partenza", 1, changes(leaving))
      // Cambia quando la goccia ci arriva sopra (oltre metà strada), non al tocco.
      val flip = arriving.indexOfFirst { it }
      assertTrue("$from → $to: cambia al fotogramma $flip", abs(frames[flip].value - to) <= 0.5f)
      assertTrue("$from → $to: non al tocco", flip > 0)
      // Prima l'aspetto seguiva la scelta (`currentIndex`), che diventa [to] al tocco: l'etichetta d'arrivo cambiava
      // al fotogramma zero, con la goccia ancora sull'altra.
      assertTrue("$from → $to: al tocco la goccia non c'è ancora", drop.first() != to)
    }
  }

  @Test
  fun `inside the drop the row of labels fades as the face does, and the lens gives back the rest`() {
    // F8.59: dentro la goccia la fila che si vede vale quanto la faccia (1 − p); quello che manca lo mostra la lente,
    // che sotto la faccia legge la copia d'accento nello stesso punto. Le due parti fanno sempre una voce intera.
    for (dark in listOf(false, true)) {
      val face = GlassDropFaces.forSurface(dark)
      assertEquals(1f, segmentedLabelsInsideDrop(face, 0f), 0f)
      assertEquals(0f, segmentedLabelsInsideDrop(face, 1f), 0f)
      for (f in tap(0, 2)) {
        val row = segmentedLabelsInsideDrop(face, f.pressure)
        val lens = 1f - glassDropFaceAlpha(face, f.pressure) / face.alpha
        assertEquals("dark=$dark pressione ${f.pressure}", 1f, row + lens, 0.0001f)
        assertTrue(row in 0f..1f)
      }
    }
  }

  @Test
  fun `the drop index is the nearest segment, inside the track`() {
    assertEquals(0, segmentedDropIndex(0.49f, 3))
    assertEquals(1, segmentedDropIndex(0.5f, 3))
    assertEquals(2, segmentedDropIndex(2.3f, 3))
    assertEquals(0, segmentedDropIndex(-0.4f, 3))
    assertEquals(0, segmentedDropIndex(Float.NaN, 3))
  }
}
