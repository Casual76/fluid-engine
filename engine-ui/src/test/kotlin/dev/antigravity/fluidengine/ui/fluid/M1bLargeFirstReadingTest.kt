package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M1b (29/11, dal tablet su M1: «il foglio di condivisione del visore sale chiaro e diventa scuro di colpo all'arrivo»).
 *
 * Il foglio di condivisione è un **grande** (scurisce in continuo con la quota di nero, R4 A6). Sopra il visore nero la sua
 * sonda tace mentre sale (il vetro vola) e legge a foglio fermo, ~350 ms dopo che si è disegnato la prima volta. La prima
 * lettura faceva scattare tutto, lo scurimento compreso: sul Tab S9 il corpo passava da 135–142 a 48 in un fotogramma. Ora
 * una prima lettura **tardi** (il vetro si è già visto sul lato del tema) fa scurire il grande coi suoi tempi (≈1,5 s); una
 * prima lettura che arriva col vetro decide subito come prima. Le prove leggono il lato della ricetta e la luce del corpo
 * stimata ([glassLargeBodyLuma]), fotogramma per fotogramma a 8 ms.
 */
class M1bLargeFirstReadingTest {
  private val frameMillis = 8L

  private val black = GlassAdaptiveTarget(
    dark = true, luminance = 0f, smoothedLuminance = 0f, texture = 0f, color = Color.Black, measured = true,
  )
  private val blackStats = GlassBackdropStats(0f, 0f, 0f, 0f, 0f, 0f, 1f)

  private class Sample(val t: Long, val measured: Boolean, val darkness: Float, val body: Float)

  /**
   * Un grande (pannello o foglio, inchiostro che segue) sul tema chiaro: si disegna da `t = 0`, e la prima lettura (il
   * nero) arriva a [readingAt].
   */
  private fun run(readingAt: Long, untilMillis: Long): List<Sample> {
    val state = GlassAdaptiveState()
    state.reset(darkSide = false, flipping = false, inking = true)
    var now = 0L
    state.nowMillis = { now }
    val out = GlassAdaptiveMaterial()
    val samples = mutableListOf<Sample>()
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      val job: Job = launch {
        // Come `rememberGlassAdaptiveState`: prima della lettura il bersaglio senza misura, poi la lettura.
        state.follow(GlassAdaptiveTarget.unmeasured(false), null, darkSide = false, continuous = true)
        while (true) {
          val t = withFrameMillis { it } - 10_000L
          if (t + frameMillis >= readingAt) break
        }
        state.follow(black, blackStats, darkSide = false, continuous = true)
      }
      var t = 0L
      while (t <= untilMillis) {
        now = t
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        val m = state.fill(out)
        val side = if (m.darkness.isFinite()) m.darkness else 0f
        samples += Sample(t, m.measured, side, glassLargeBodyLuma(0f, side, GlassLiquidProfile.Default) * 255f)
        t += frameMillis
      }
      job.cancel()
    }
    return samples
  }

  private fun List<Sample>.table(): String = filter { it.t % 32L == 0L || it === firstOrNull { s -> s.measured } }
    .joinToString("\n") { "t=%4d  misurato=%-5s  lato %.3f  corpo %.0f".format(it.t, it.measured, it.darkness, it.body) }

  @Test
  fun laPrimaLetturaTardiDiUnGrandeLoScurisceAPocoAPoco() {
    val samples = run(readingAt = 350L, untilMillis = 2_400L)
    val table = samples.table()
    println("M1b · la prima lettura a 350 ms\n$table")
    val start = samples.first { it.measured }
    val end = samples.last()
    assertEquals("alla fine è scuro (la quota di nero intera)", 1f, end.darkness, 0.01f)
    // Prima: dal lato chiaro a quello scuro in un fotogramma (il corpo da ≈140 a ≈48).
    val worst = samples.zipWithNext { a, b -> abs(b.darkness - a.darkness) }.maxOrNull() ?: 0f
    assertTrue("il lato cambia al più di $worst in un fotogramma da 8 ms\n$table", worst <= 0.05f)
    assertTrue("il primo fotogramma misurato è ancora chiaro: lato ${start.darkness}\n$table", start.darkness <= 0.05f)
    // Coi tempi dei grandi (R4 A6, ≈1,5 s): a metà strada fra 200 e 900 ms dopo la lettura.
    val half = samples.first { it.darkness >= 0.5f }.t - start.t
    assertTrue("a metà dello scurimento dopo $half ms\n$table", half in 200L..900L)
  }

  @Test
  fun laPrimaLetturaCheArrivaColVetroDecideSubito() {
    // Un vetro che nasce sopra il nero: la lettura arriva al terzo fotogramma e decide subito, come prima di M1b.
    val samples = run(readingAt = 24L, untilMillis = 200L)
    val first = samples.first { it.measured }
    println("M1b · la prima lettura a 24 ms\n${samples.table()}")
    assertEquals("scuro dal primo fotogramma misurato", 1f, first.darkness, 1e-4f)
  }
}
