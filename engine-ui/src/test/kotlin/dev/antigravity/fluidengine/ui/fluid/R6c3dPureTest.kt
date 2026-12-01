package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R6-C3d · I pezzi della misura che entra: la ricetta fra senza misura e misurata ([GlassAdaptiveMaterial.measureShare]), e
 * la decisione della barra nata dalla memoria che continua da quanta misura mostrava quella di prima
 * ([GlassAdaptiveState.enterFrom], [GlassAdaptiveState.measureShareNow]).
 */
class R6c3dPureTest {
  private val backdrop = 0.30f
  private val grid = GlassAdaptiveTarget(
    dark = true, luminance = backdrop, smoothedLuminance = backdrop, texture = 0f, color = Color(0xFF4D4D4D), measured = true,
  )
  private val gridStats = GlassBackdropStats(backdrop, 0.0225f, 0f, backdrop, backdrop, backdrop, 1f)

  private fun recipe(material: GlassAdaptiveMaterial?): GlassRecipe =
    glassRecipe(GlassRole.Interactive, 44f, 44f, darkSide = true, adaptive = material, out = GlassRecipe(), scratch = GlassRecipe())

  private fun body(r: GlassRecipe): Float {
    val v = r.veilColor
    val veil = 0.2126f * v.red + 0.7152f * v.green + 0.0722f * v.blue
    return (veil * v.alpha + backdrop * (1f - v.alpha)) * 255f
  }

  private fun measured(share: Float) = GlassAdaptiveMaterial().measure(backdrop, 0.15f, 0.2f, grid.color).also {
    it.darkness = 1f
    it.measureShare = share
  }

  @Test fun `la ricetta della misura che entra va da quella senza misura a quella misurata, al bit ai due capi`() {
    val none = recipe(GlassAdaptiveMaterial().unmeasured().also { it.darkness = 1f })
    val full = recipe(measured(1f))
    val zero = recipe(measured(0f))
    val half = recipe(measured(0.5f))
    println(String.format(Locale.ROOT, "R6-C3d · corpo senza misura %.1f, a metà %.1f, misurato %.1f", body(none), body(half), body(full)))
    assertTrue("prova: la misura cambia il velo", body(none) - body(full) > 20f)
    assertEquals("a zero il velo è quello senza misura", none.veilColor, zero.veilColor)
    assertEquals("a zero l'ombra è quella senza misura", none.shadowContactAlpha, zero.shadowContactAlpha, 0f)
    assertEquals("a zero il colore dell'ombra è quello senza misura", none.shadowColor, zero.shadowColor)
    val plain = recipe(measured(1f))
    assertEquals("a uno il velo è quello misurato, al bit", plain.veilColor, full.veilColor)
    assertTrue("a metà strada il corpo sta in mezzo: ${body(half)}", body(half) < body(none) - 5f && body(half) > body(full) + 5f)
    // Un numero rotto non apre la dissolvenza: è la misura intera.
    assertEquals(plain.veilColor, recipe(measured(Float.NaN)).veilColor)
  }

  @Test fun `quanta misura mostra una decisione`() {
    val state = GlassAdaptiveState()
    state.reset(darkSide = true, flipping = true, inking = true)
    var now = 0L
    state.nowMillis = { now }
    assertEquals("mai vista: niente da continuare", 1f, state.measureShareNow, 0f)
    state.fill(GlassAdaptiveMaterial())
    assertEquals("vista senza misura", 0f, state.measureShareNow, 0f)
    state.seed(grid, gridStats, darkSide = true, continuous = false)
    assertEquals("misurata", 1f, state.measureShareNow, 0f)
    state.enterFrom(0.25f)
    assertEquals("la misura che entra da un quarto", 0.25f, state.measureShareNow, 0f)
    assertEquals(0.25f, state.fill(GlassAdaptiveMaterial()).measureShare, 0f)
    state.reset(darkSide = true, flipping = true, inking = true)
    state.seed(grid, gridStats, darkSide = true, continuous = false)
    assertEquals("rinata e misurata: la misura intera", 1f, state.fill(GlassAdaptiveMaterial()).measureShare, 0f)
  }

  @Test fun `la decisione nata dalla memoria continua da quella di prima senza scalino`() {
    // La decisione della transizione, vista senza misura (al PC la sua sonda non legge mai durante la chiusura).
    val before = GlassAdaptiveState().apply {
      reset(darkSide = true, flipping = true, inking = true)
      nowMillis = { 0L }
      fill(GlassAdaptiveMaterial())
    }
    val unmeasured = body(recipe(GlassAdaptiveMaterial().unmeasured().also { it.darkness = 1f }))
    // Quella della griglia, dalla memoria (R6-C3c): misurata alla nascita, entra da quanta misura mostrava l'altra.
    val state = GlassAdaptiveState()
    state.reset(darkSide = true, flipping = true, inking = true)
    state.seed(grid, gridStats, darkSide = true, continuous = false)
    state.enterFrom(before.measureShareNow)
    val out = GlassAdaptiveMaterial()
    val bodies = ArrayList<Float>()
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      // La prima lettura che la segue (quella della memoria, già misurata): fa correre gli inseguitori.
      val job = launch { state.follow(grid, gridStats, darkSide = true, continuous = false) }
      var t = 0L
      while (t <= 800L) {
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        bodies += body(recipe(state.fill(out)))
        t += 8L
      }
      job.cancel()
    }
    val target = body(recipe(measured(1f)))
    val table = bodies.withIndex().joinToString(" ") { String.format(Locale.ROOT, "%d:%.1f", it.index * 8, it.value) }
    println("R6-C3d · la decisione della griglia dopo una transizione senza misura\n$table")
    assertEquals("il primo fotogramma è quello di prima", unmeasured, bodies.first(), 0.5f)
    val worst = bodies.zipWithNext { a, b -> abs(b - a) }.maxOrNull() ?: 0f
    assertTrue("il corpo cambia al più di $worst livelli in 8 ms\n$table", worst <= 4f)
    assertEquals("alla fine la misura della griglia, intera\n$table", target, bodies.last(), 0.01f)
    // Una decisione di prima già misurata non cambia niente.
    val settled = GlassAdaptiveState().apply {
      reset(darkSide = true, flipping = true, inking = true)
      seed(grid, gridStats, darkSide = true, continuous = false)
    }
    val again = GlassAdaptiveState().apply {
      reset(darkSide = true, flipping = true, inking = true)
      seed(grid, gridStats, darkSide = true, continuous = false)
      enterFrom(settled.measureShareNow)
    }
    assertEquals(1f, again.fill(GlassAdaptiveMaterial()).measureShare, 0f)
  }
}
