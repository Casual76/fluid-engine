package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.mutableFloatStateOf
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R40-B3 · n. 4 · Regole pure per l'inseguimento del progresso: solo crescente, mai all'indietro, mai con movimento ridotto. */
class R40B3ProgressRulesTest {
  @Test fun `insegue solo il progresso crescente e scatta subito all'indietro o con movimento ridotto`() {
    assertTrue(fluidProgressChasesForward(drawn = 0.2f, lastTarget = 0.2f, nextTarget = 0.7f, reduced = false))
    assertTrue(fluidProgressChasesForward(drawn = 0.35f, lastTarget = 0.7f, nextTarget = 0.8f, reduced = false))
    assertFalse("torna indietro rispetto a drawn", fluidProgressChasesForward(drawn = 0.7f, lastTarget = 0.7f, nextTarget = 0.1f, reduced = false))
    assertFalse("torna indietro rispetto a lastTarget in volo", fluidProgressChasesForward(drawn = 0.4f, lastTarget = 0.7f, nextTarget = 0.5f, reduced = false))
    assertFalse("valore invariato", fluidProgressChasesForward(drawn = 0.5f, lastTarget = 0.5f, nextTarget = 0.5f, reduced = false))
    assertFalse("movimento ridotto", fluidProgressChasesForward(drawn = 0.2f, lastTarget = 0.2f, nextTarget = 0.7f, reduced = true))
  }

  @Test fun `sanifica NaN, infiniti e fuori intervallo`() {
    assertEquals(0f, fluidSanitizeProgress(Float.NaN), 0f)
    assertEquals(0f, fluidSanitizeProgress(Float.POSITIVE_INFINITY), 0f)
    assertEquals(0f, fluidSanitizeProgress(Float.NEGATIVE_INFINITY), 0f)
    assertEquals(0f, fluidSanitizeProgress(-0.5f), 0f)
    assertEquals(1f, fluidSanitizeProgress(1.5f), 0f)
    assertEquals(0.42f, fluidSanitizeProgress(0.42f), 0f)
  }

  @Test fun `FluidActivityMeter nasce al valore del nuovo lavoro, scatta indietro e con movimento ridotto`() {
    val p = mutableFloatStateOf(0.8f)
    val meter = FluidActivityMeter(initialSource = { p.floatValue }, initialStateBacked = true)
    assertEquals("nuovo lavoro parte subito a 0.8f", 0.8f, meter.read(), 1e-5f)
    assertFalse("nessuna molla in corsa alla creazione", meter.drawn.isRunning)

    // Ritorno indietro (0.8f -> 0.15f): read() si adegua subito sul frame 0 senza aspettare la molla.
    p.floatValue = 0.15f
    assertEquals(0.15f, meter.read(), 1e-5f)

    // Movimento ridotto: anche passato al costruttore fin dal primo ingresso, read() segue target() subito.
    val reducedMeter = FluidActivityMeter(initialSource = { p.floatValue }, initialStateBacked = true, initialReduced = true)
    assertTrue(reducedMeter.reduced)
    p.floatValue = 0.92f
    assertEquals(0.92f, reducedMeter.read(), 1e-5f)

    meter.reduced = true
    assertEquals(0.92f, meter.read(), 1e-5f)
  }
}
