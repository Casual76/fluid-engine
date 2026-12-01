package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R6-C3d (Tab S9, R13, `sessioni/unione-r13/tablet/tablet.md`, punto 1): chiudendo «Duna» al buio col tasto Indietro, a
 * circa +300 ms il gruppo «Archivia · Sposta · Elimina» passa da 94 a 63 livelli fra le icone e da 104 a 73 sotto, **fra
 * due vsync** (i fotogrammi originali a 291,7 e 299,9 ms, 8,2 ms l'uno dall'altro, con fotogrammi ogni 8 ms prima e dopo).
 * Sulla R12 lo stesso salto a +209 ms.
 *
 * **La causa.** I tasti della barra sono ospitati dalla decisione della striscia (F2.3c). All'inizio della chiusura il
 * fondale della barra cambia e la decisione rinasce senza misura (i fondali di transizione, R6-C3c): i tasti hanno
 * l'aspetto del tema, il velo scuro dei piccoli (94). Sul tablet la sonda legge a pagina quasi ferma, dopo 200–300 ms, e la
 * prima misura **decideva subito**: sopra un fondo con una parte chiara il velo scuro dei piccoli passa a quello dei grandi
 * (`darkDeepenFrom`–`darkDeepenTo`) e il corpo scendeva a 63 in un fotogramma.
 *
 * **Ora** una prima lettura che arriva tardi (il vetro si è già visto senza misura per più di 150 ms, M1b) fa entrare la
 * misura in ~300 ms, come il soffitto del gruppo (M3c) e l'ombra sul testo (M4); una lettura che arriva col vetro decide
 * subito come prima. Le prove leggono la luce del corpo di un tasto ospitato sul tema scuro (il velo della ricetta sopra
 * lo sfondo), fotogramma per fotogramma a 8 ms, come i 120 Hz del tablet.
 */
class R6c3dFirstReadingTest {
  private val frameMillis = 8L

  /** La striscia della barra sopra la griglia scura con le miniature: una parte chiara oltre 0,40 (il velo dei grandi). */
  private val backdrop = 0.30f
  private val grid = GlassAdaptiveTarget(
    dark = true, luminance = backdrop, smoothedLuminance = backdrop, texture = 0f, color = Color(0xFF4D4D4D), measured = true,
  )
  private val gridStats = GlassBackdropStats(backdrop, 0.0225f, 0f, backdrop, backdrop, backdrop, 1f)

  private class Sample(val t: Long, val measured: Boolean, val body: Float)

  /** La luce del corpo (0..255) di un tasto della barra sopra lo sfondo [backdrop], con la ricetta di adesso. */
  private fun body(material: GlassAdaptiveMaterial, recipe: GlassRecipe, side: GlassRecipe): Float {
    val r = glassRecipe(GlassRole.Interactive, 44f, 44f, darkSide = true, adaptive = material, out = recipe, scratch = side)
    val v = r.veilColor
    val veil = 0.2126f * v.red + 0.7152f * v.green + 0.0722f * v.blue
    return (veil * v.alpha + backdrop * (1f - v.alpha)) * 255f
  }

  /**
   * La decisione della barra sul tema scuro (un vetro che gira, l'inchiostro che segue: `rememberFluidScrollEdgeShade`):
   * i tasti la disegnano da `t = 0`, e la prima lettura (la griglia) arriva a [readingAt].
   */
  private fun run(readingAt: Long, untilMillis: Long): List<Sample> {
    val state = GlassAdaptiveState()
    state.reset(darkSide = true, flipping = true, inking = true)
    var now = 0L
    state.nowMillis = { now }
    val out = GlassAdaptiveMaterial()
    val recipe = GlassRecipe()
    val side = GlassRecipe()
    val samples = mutableListOf<Sample>()
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      val job: Job = launch {
        // Come `rememberGlassAdaptiveState`: prima della lettura il bersaglio senza misura, poi la lettura.
        state.follow(GlassAdaptiveTarget.unmeasured(true), null, darkSide = true, continuous = false)
        while (true) {
          val t = withFrameMillis { it } - 10_000L
          if (t + frameMillis >= readingAt) break
        }
        state.follow(grid, gridStats, darkSide = true, continuous = false)
      }
      var t = 0L
      while (t <= untilMillis) {
        now = t
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        val m = state.fill(out)
        samples += Sample(t, m.measured, body(m, recipe, side))
        t += frameMillis
      }
      job.cancel()
    }
    return samples
  }

  private fun List<Sample>.table(): String = joinToString("\n") {
    String.format(Locale.ROOT, "t=%4d  misurato=%-5s  corpo %.1f", it.t, it.measured, it.body)
  }

  /** La luce del corpo con la misura intera (la ricetta misurata di sempre). */
  private fun measuredBody(): Float {
    val m = GlassAdaptiveMaterial().measure(backdrop, 0.15f, 0f, grid.color)
    m.darkness = 1f
    return body(m, GlassRecipe(), GlassRecipe())
  }

  @Test fun `la prima lettura tardi della decisione della barra fa entrare la misura senza scalino`() {
    val samples = run(readingAt = 300L, untilMillis = 1_000L)
    val table = samples.table()
    println("R6-C3d · la prima lettura a 300 ms (la decisione della barra al buio)\n$table")
    val before = samples.last { !it.measured }
    val first = samples.first { it.measured }
    val target = measuredBody()
    assertTrue("prova: la misura cambia il corpo di più di 20 livelli (${before.body} → $target)", before.body - target > 20f)
    val worst = samples.zipWithNext { a, b -> abs(b.body - a.body) }.maxOrNull() ?: 0f
    // Prima: dal velo dei piccoli a quello dei grandi in un fotogramma (≈ −30 livelli fra due vsync).
    assertTrue("il corpo cambia al più di $worst livelli in un fotogramma da 8 ms\n$table", worst <= 4f)
    assertEquals("il primo fotogramma misurato è ancora quello di prima\n$table", before.body, first.body, 1f)
    assertEquals("alla fine è la misura intera\n$table", target, samples.last().body, 0.01f)
    // Coi tempi del soffitto del gruppo (M3c) e dell'ombra sul testo (M4): ~300 ms.
    val half = samples.first { it.measured && before.body - it.body >= (before.body - target) / 2f }.t - first.t
    val there = samples.first { it.measured && abs(it.body - target) <= 1f }.t - first.t
    assertTrue("a metà dopo $half ms\n$table", half in 60L..200L)
    assertTrue("arrivato (entro un livello) dopo $there ms\n$table", there in 150L..400L)
  }

  @Test fun `la prima lettura che arriva col vetro decide subito`() {
    // Il vetro nasce e la sonda legge al terzo fotogramma: nessuno ha visto l'aspetto senza misura, la misura è intera.
    val samples = run(readingAt = 24L, untilMillis = 200L)
    val first = samples.first { it.measured }
    println("R6-C3d · la prima lettura a 24 ms\n${samples.table()}")
    assertEquals("la misura intera dal primo fotogramma misurato", measuredBody(), first.body, 0.01f)
  }
}
