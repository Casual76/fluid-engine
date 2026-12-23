package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveFilter
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidVariant
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeMinIntervalMillis
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedBody
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40 · E1 · Una targa di vetro col suo inchiostro che attraversa un confine bianco-nero, col filtro, lo stato adattivo e
 * la ricetta veri: lo sfondo è due campiture, la sonda legge al suo passo più svelto, l'orologio lo dà la prova.
 *
 * Che cosa si pretende: **un giro solo** a ogni velocità, e il testo sopra 4,5:1 prima e dopo l'attraversamento. In mezzo
 * il filtro aspetta di proposito (200 ms) e un inchiostro solo non regge due metà opposte: col vetro di serie il contrasto
 * sulla media di ciò che sta sotto resta sopra 4,5:1 solo al passo lento. Quanto dura il tratto sotto soglia si scrive
 * nell'uscita della prova, per il vetro di serie e per la goccia, e ha un tetto.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R40E1InkCrossingTest {

  private class Crossing(val flips: Int, val before: Float, val after: Float, val worst: Float, val underMillis: Int)

  /** La targa è larga 160 dp e parte tutta sul bianco; [speed] in dp al secondo. */
  private suspend fun TestScope.cross(variant: GlassLiquidVariant, speed: Float): Crossing {
    val clock = BroadcastFrameClock()
    val filter = GlassAdaptiveFilter(initialDark = false)
    val state = GlassAdaptiveState()
    state.reset(darkSide = false, flipping = true, inking = true)
    val material = GlassAdaptiveMaterial()
    var follow: Job? = null
    var turn: Job? = null
    var wanted = Int.MIN_VALUE
    var lastRead = Long.MIN_VALUE
    var stats: GlassBackdropStats? = null
    var before = Float.NaN
    var worst = Float.MAX_VALUE
    var under = 0
    var contrast = Float.NaN
    var sides = 0
    var side = false
    val start = 10_000L
    val lead = 1_200L
    val end = start + lead + (160f / speed * 1000f).toLong() + 1_500L
    var now = start
    while (now <= end) {
      val black = ((now - start - lead) * speed / 1000f / 160f).coerceIn(0f, 1f)
      val light = 1f - black
      if ((lastRead == Long.MIN_VALUE || now - lastRead >= GlassProbeMinIntervalMillis) && stats?.luminance != light) {
        val read = GlassBackdropStats(light, light * black, 0f, light, light, light, 1f)
        stats = read
        lastRead = now
        filter.sample(now, light)
        val target = filter.target(now, read)
        follow?.cancel()
        follow = launch(clock) { state.follow(target, read, darkSide = false, continuous = false) }
      } else {
        filter.advance(now)
      }
      val target = filter.target(now, stats)
      val want = state.wanted(target)
      if (want != wanted) {
        wanted = want
        turn?.cancel()
        turn = launch(clock) { state.turn(want, darkSide = false) { target.luminance } }
      }
      runCurrent()
      clock.sendFrame(now * 1_000_000L)
      runCurrent()
      if (state.inkOnDark != side) {
        side = state.inkOnDark
        sides++
      }
      state.noteComposedInk(state.inkOnDark)
      val recipe = glassRecipe(
        GlassRole.Floating, 160f, 56f, darkSide = false, variant = variant, adaptive = state.fill(material),
      )
      val body = glassPaintedBody(recipe, Color(light, light, light))
      contrast = fluidContrastRatio(if (side) FluidGlassInkOnDark else FluidGlassInkOnLight, body)
      if (black == 0f) before = contrast
      if (state.inkAlpha() >= 0.5f) {
        worst = minOf(worst, contrast)
        if (contrast < 4.5f) under += FrameMillis.toInt()
      }
      now += FrameMillis
    }
    follow?.cancel()
    turn?.cancel()
    assertEquals("il filtro e l'inchiostro girano insieme", filter.flips, sides)
    return Crossing(sides, before, contrast, worst, under)
  }

  @Test fun `una targa che passa dal bianco al nero gira una volta sola a tre velocita`() = runTest {
    val drop = FluidGlass.clear(dimming = 0f, magnification = 0.22f).liquidVariant
    for ((name, variant) in listOf("di serie" to GlassLiquidVariant.Regular, "goccia" to drop)) {
      for (speed in listOf(80f, 320f, 1280f)) {
        val c = cross(variant, speed)
        println(
          "R40E1 $name a $speed dp/s: giri ${c.flips}, prima ${c.before}, dopo ${c.after}, peggiore ${c.worst}, " +
            "sotto 4,5:1 per ${c.underMillis} ms",
        )
        assertEquals("$name a $speed dp/s", 1, c.flips)
        assertTrue("$name a $speed dp/s, prima: ${c.before}", c.before >= 4.5f)
        assertTrue("$name a $speed dp/s, dopo: ${c.after}", c.after >= 4.5f)
        if (variant == GlassLiquidVariant.Regular && speed == 80f) assertTrue("al passo lento: ${c.worst}", c.worst >= 4.5f)
        if (variant == GlassLiquidVariant.Regular) assertTrue("$speed dp/s, sotto soglia ${c.underMillis} ms", c.underMillis <= 300)
      }
    }
  }

  private companion object {
    const val FrameMillis = 8L
  }
}
