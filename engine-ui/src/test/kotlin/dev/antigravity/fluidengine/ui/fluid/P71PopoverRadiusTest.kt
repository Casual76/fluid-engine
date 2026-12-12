@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import java.lang.reflect.Method
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-71 · Il raggio facoltativo del popover (`FluidGlassModalPortal(popoverRadius = …)`), prove pure su JVM:
 * - di serie (null o non specificato) il raggio è quello di sempre, [FluidPopoverRadius];
 * - il raggio del pannello posato non supera mai metà del lato più corto (un raggio enorme diventa una capsula);
 * - lungo il viaggio MORPH reale (le molle di [FluidPopoverMorphState], apertura e chiusura) gli angoli della sagoma
 *   restano fra il raggio di partenza e quello d'arrivo, mai oltre metà lato: nessun angolo di un'altra forma;
 * - le firme di prima restano nel bytecode, nascoste, per chi è compilato contro la base.
 */
class P71PopoverRadiusTest {

  private class Frames(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      delay(16L)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  private class Scale : MotionDurationScale {
    override val scaleFactor: Float = 1f
  }

  private fun TestScope.frameScope(): Pair<Job, CoroutineScope> {
    val job = SupervisorJob()
    return job to CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale())
  }

  @Test fun `di serie il raggio e' quello di sempre`() {
    assertEquals(FluidRadius.Group, FluidPopoverRadius)
    assertEquals(22.dp, fluidPopoverRadiusOrDefault(null))
    assertEquals(22.dp, fluidPopoverRadiusOrDefault(Dp.Unspecified))
    assertEquals(32.dp, fluidPopoverRadiusOrDefault(32.dp))
    assertEquals("un raggio negativo vale zero", 0.dp, fluidPopoverRadiusOrDefault((-4).dp))
  }

  @Test fun `il raggio del pannello posato si ferma a meta' del lato piu' corto`() {
    val pane = Rect(0f, 0f, 600f, 180f)
    assertEquals("al raggio di serie su un pannello alto non cambia niente", 44f, fluidPopoverRestRadiusPx(44f, pane), 0f)
    assertEquals(64f, fluidPopoverRestRadiusPx(64f, pane), 0f)
    assertEquals("un raggio enorme diventa una capsula", 90f, fluidPopoverRestRadiusPx(10_000f, pane), 0f)
    assertEquals(0f, fluidPopoverRestRadiusPx(-3f, pane), 0f)
    assertEquals("un pannello ancora vuoto non dà un raggio negativo", 0f, fluidPopoverRestRadiusPx(44f, Rect.Zero), 0f)
  }

  /** Il viaggio con le molle vere: a ogni fotogramma gli angoli stanno fra partenza e arrivo, e al massimo a metà lato. */
  private suspend fun TestScope.assertCoherentJourney(label: String, start: FluidForm.Slab, end: FluidForm.Slab) {
    val (job, scope) = frameScope()
    try {
      val morph = FluidPopoverMorphState(restored = false)
      val lo = minOf(start.cornerRadii.topLeft, end.cornerRadii.topLeft)
      val hi = maxOf(start.cornerRadii.topLeft, end.cornerRadii.topLeft)
      fun check(phase: String, frame: Int) {
        val slab = fluidPopoverMorphSlab(
          start = start, end = end, lead = morph.lead.value, cross = morph.cross.value, calm = morph.calm.value,
          availWidth = 1080f, edgeMinPx = 12f,
        )
        val half = minOf(slab.frame.width, slab.frame.height) / 2f
        val r = slab.cornerRadii
        val corners = listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft)
        assertEquals("$label/$phase/$frame: i quattro angoli sono lo stesso angolo", 1, corners.toSet().size)
        assertTrue("$label/$phase/$frame: ${r.topLeft} fuori da [$lo, $hi]", r.topLeft in (lo - 0.01f)..(hi + 0.01f))
        assertTrue("$label/$phase/$frame: ${r.topLeft} oltre metà lato $half", r.topLeft <= half + 0.01f)
      }
      val open = scope.launch { morph.animate(visible = true, reducedMotion = false) }
      for (frame in 0 until 40) { advanceTimeBy(16); runCurrent(); check("apertura", frame) }
      open.join()
      assertTrue(morph.isAtRest)
      val rest = fluidPopoverMorphSlab(start, end, 1f, 1f, 1f, 1080f, 12f)
      assertEquals("$label: a riposo l'angolo è quello del pannello", end.cornerRadii.topLeft, rest.cornerRadii.topLeft, 0.01f)
      val close = scope.launch { morph.animate(visible = false, reducedMotion = false) }
      for (frame in 0 until 30) { advanceTimeBy(16); runCurrent(); check("chiusura", frame) }
      close.join()
    } finally {
      job.cancel()
    }
  }

  @Test fun `32 dp dall'origine geometrica e dalla sorgente restano coerenti in apertura riposo e chiusura`() = runTest {
    val density = 2.625f
    val r32 = 32f * density
    val pane = Rect(100f, 300f, 900f, 900f)
    val end = FluidForm.Slab(pane, FluidCornerRadii.all(fluidPopoverRestRadiusPx(r32, pane)))
    // Dall'origine geometrica: il raggio d'inizio lo calcola l'host, il raggio del portale limitato dall'ancora.
    val origin = Rect(400f, 200f, 640f, 316f)
    val fromOrigin = FluidForm.Slab(origin, FluidCornerRadii.all(r32.coerceAtMost(origin.minDimension / 2f)))
    assertCoherentJourney("origine", fromOrigin, end)
    // Dalla sorgente: gli angoli della sorgente (qui una capsula bassa) verso i 32 dp del pannello.
    val source = Rect(420f, 220f, 620f, 296f)
    assertCoherentJourney("sorgente", FluidForm.Slab(source, FluidCornerRadii.all(source.minDimension / 2f)), end)
    // Senza ancora: dal seme a 0,42 col raggio del pannello in scala.
    val seed = fluidMenuSeedFrame(pane, pane.center, 0.42f)
    assertCoherentJourney("seme", FluidForm.Slab(seed, FluidCornerRadii.all(end.cornerRadii.topLeft * 0.42f)), end)
  }

  @Test fun `un raggio piu' grande di meta' lato diventa capsula e il viaggio non lo supera mai`() = runTest {
    val pane = Rect(100f, 300f, 700f, 460f)
    val end = FluidForm.Slab(pane, FluidCornerRadii.all(fluidPopoverRestRadiusPx(5_000f, pane)))
    assertEquals(80f, end.cornerRadii.topLeft, 0f)
    val origin = Rect(300f, 200f, 500f, 260f)
    assertCoherentJourney("capsula", FluidForm.Slab(origin, FluidCornerRadii.all(origin.minDimension / 2f)), end)
  }

  // --- Firme ----------------------------------------------------------------------------------------------------

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  @Test fun `le quattro firme del portale di prima restano e ognuna ha la gemella con popoverRadius prima del contenuto`() {
    val all = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortalKt").declaredMethods
      .filter { (it.name == "FluidGlassModalPortal" || it.name.startsWith("FluidGlassModalPortal-")) && !it.name.endsWith("\$default") }
      .map(::realParams)
    assertEquals("quattro di prima e quattro nuove", 8, all.size)
    val news = all.filter { it.size >= 2 && it[it.size - 2] == Dp::class.javaObjectType }
    assertEquals(4, news.size)
    for (n in news) {
      val before = n.toMutableList().apply { removeAt(size - 2) }
      assertEquals("la firma di prima di $n resta", 1, all.count { it == before })
    }
  }
}
