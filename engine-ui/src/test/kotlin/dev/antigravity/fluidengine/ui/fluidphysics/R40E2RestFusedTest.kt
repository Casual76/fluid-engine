package dev.antigravity.fluidengine.ui.fluidphysics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldKernel8
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowMask8
import java.io.File
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Distanze in dp, geometria e campioni del campo in pixel. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class R40E2RestFusedTest {
  private class Clock(val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    var frames = 0
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
      frames++
      delay(8)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  private fun GlassFieldPlan.connected(i: Int = 1) =
    distance((rects[4 * i - 4] + rects[4 * i]) / 2f, rects[1]) < 0f

  private fun sameField(a: GlassFieldPlan, b: GlassFieldPlan) {
    assertEquals(a.count, b.count)
    assertArrayEquals(a.rects, b.rects, 0f)
    assertArrayEquals(a.radii, b.radii, 0f)
    assertArrayEquals(a.smooth, b.smooth, 0f)
    assertArrayEquals(a.blend, b.blend, 0f)
    assertArrayEquals(a.soft, b.soft, 0f)
  }

  @Test
  fun springLandsConnectedAndRequestsNoFramesForTwoSeconds() = runTest {
    val clock = Clock(testScheduler)
    val state = FluidPhysicsState(group(52f))
    backgroundScope.launch(clock) { state.runLiquid() }
    val job = launch(clock) { state.morphTo(group(8f)) }
    job.join()
    runCurrent()
    val plan = state.ensurePlan()
    val shape = plan.shape
    val before = field(plan)
    assertTrue(before.connected())
    assertFalse(state.isMorphing)
    val frames = clock.frames
    advanceTimeBy(2000)
    runCurrent()
    assertEquals(frames, clock.frames)
    assertSame(plan, state.ensurePlan())
    assertSame(shape, state.ensurePlan().shape)
    sameField(before, field(state.ensurePlan()))
  }

  @Test
  fun lastMovingFieldAndFirstRestFieldCoincideEvenWithAPartialNeck() = runTest {
    // Solo il collo cambia. Un confronto sulla geometria in moto confonderebbe il passo con uno scatto.
    for (gap in listOf(8f, 27f, 39f)) {
      val target = group(gap)
      val state = FluidPhysicsState(target.copy(restFused = false))
      launch(Clock(testScheduler)) { state.morphTo(target, tween(400, easing = LinearEasing)) }
      advanceTimeBy(400)
      runCurrent()
      assertTrue(state.isMorphing)
      val last = field(state.ensurePlan())
      val expected = physicsNeckEncode(physicsNeckReachCoordinate(gap * 3f, 66f))
      assertEquals(expected, state.ensurePlan().fusion, 0f)
      advanceTimeBy(8)
      runCurrent()
      assertFalse(state.isMorphing)
      assertEquals(expected, state.ensurePlan().fusion, 0f)
      sameField(last, field(state.ensurePlan()))
    }
  }

  @Test
  fun pullingApartBreaksOnceAtThreeSpeedsAndRejoinsOnce() {
    val near = group(8f)
    val far = group(52f)
    for (steps in listOf(1024, 80, 8)) {
      var t = 0f
      val state = FluidPhysicsState(near)
      state.driveExternally(near, far) { t }
      for (range in listOf(0..steps, steps downTo 0)) {
        val samples = range.map {
          t = it.toFloat() / steps
          field(state.ensurePlan()).connected()
        }
        assertEquals(range.first == 0, samples.first())
        assertEquals(1, samples.zipWithNext().count { (a, b) -> a != b })
      }
    }
  }

  @Test
  fun smallReversalsAtTheBreakDoNotRepeatedlyRejoin() {
    val state = FluidPhysicsState(group(8f))
    fun connected(gap: Float): Boolean {
      state.snapTo(group(gap))
      return field(state.ensurePlan()).connected()
    }
    assertTrue(connected(32f))
    assertFalse(connected(33.1f))
    repeat(5) {
      assertFalse(connected(32.95f))
      assertFalse(connected(33.05f))
    }
    assertTrue(connected(32f))
  }

  @Test
  fun cancellationAndReversalKeepTheFieldThatWasOnScreen() = runTest {
    val clock = Clock(testScheduler)
    val state = FluidPhysicsState(group(48f))
    val job = launch(clock) { state.morphTo(group(8f), tween(400, easing = LinearEasing)) }
    advanceTimeBy(208)
    runCurrent()
    val shown = field(state.ensurePlan())
    assertTrue(shown.connected())
    job.cancelAndJoin()
    sameField(shown, field(state.ensurePlan()))
    launch(clock) { state.morphTo(group(48f)) }
    runCurrent()
    sameField(shown, field(state.ensurePlan()))
  }

  @Test
  fun fiveDropsKeepFourBridgesAndOnlyThePulledOneBreaks() {
    for (density in listOf(1f, 2.125f, 3f)) {
      val five = group(8f, 5, density)
      assertEquals(22f * density, five.blendRadius, 0f)
      val state = FluidPhysicsState(five)
      val joined = field(state.ensurePlan())
      for (i in 1..4) assertTrue(joined.connected(i))
      val last = five.pieces.last() as FluidForm.Slab
      state.snapTo(five.copy(pieces = five.pieces.dropLast(1) + last.copy(frame = last.frame.translate(48f * density, 0f))))
      val pulled = field(state.ensurePlan())
      for (i in 1..3) assertTrue(pulled.connected(i))
      assertFalse(pulled.connected(4))
      assertEquals(0f, pulled.blend[4], 0f)
    }
  }

  @Test
  fun contourAndShadowReadTheSameBridge() {
    val plan = FluidPhysicsState(group(8f)).ensurePlan()
    val joined = field(plan)
    assertTrue(joined.blend[1] > 2f * 8f * 3f)
    assertEquals(joined.blend[1] / 2f, physicsFieldPlan(plan, 0.5f, GlassFieldPlan()).blend[1], 0f)
    assertTrue("max(pieceBlend[i]," in GlassFieldKernel8)
    assertTrue("float blend = pieceBlend[i]" in GlassShadowMask8)
    assertTrue("pieceRadii[j], blend, sigma)" in GlassShadowMask8)
    assertEquals(0f, field(FluidPhysicsState(group(52f)).ensurePlan()).blend[1], 0f)
  }

  @Test
  fun defaultAndLegacySignaturesStayAvailableAndFallbackNeedsNoShader() {
    val pieces = group(8f).pieces
    val original = FluidForm.Group(pieces)
    assertFalse(original.restFused)
    assertEquals(48f, original.blendRadius, 0f)
    val off = FluidPhysicsState(original).ensurePlan()
    assertEquals(0f, off.fusion, 0f)
    assertFalse(field(off).connected())
    sameField(field(off), field(FluidPhysicsState(FluidForm.Group(pieces, 48f, false)).ensurePlan()))
    val type = FluidForm.Group::class.java
    val old = type.getDeclaredConstructor(List::class.java, Float::class.javaPrimitiveType).newInstance(pieces, 48f)
    assertEquals(original, old)
    assertTrue(type.declaredConstructors.any { it.parameterCount == 4 })
    assertTrue(type.declaredMethods.any { it.name == "copy" && it.parameterCount == 2 })
    assertTrue(type.declaredMethods.any { it.name == "copy\$default" && it.parameterCount == 5 })
    for (sdk in listOf(28, 31, 32)) {
      val glass = resolvePhysicsGlass(sdk, sdk >= 31, false, { error("Classic") }, { error("Liquid") },
        requestedTier = null, requestedModel = FluidGlassModel.Liquid)
      assertFalse(glass.liquid)
      assertFalse(glass.tier == FluidPhysicsTier.Full)
    }
  }
}

private fun group(gap: Float, count: Int = 2, density: Float = 3f): FluidForm.Group {
  val pieces = List(count) { i ->
    FluidForm.circle(Offset((32f + i * (56f + gap)) * density, 32f * density), 28f * density)
  }
  return FluidForm.Group.fromDp(pieces, 22.dp, Density(density), restFused = true)
}

private fun field(plan: PhysicsRenderPlan) = physicsFieldPlan(plan, 1f, GlassFieldPlan())

private fun GlassFieldPlan.distance(x: Float, y: Float) =
  GlassFieldGeometry.fieldDistance(count, rects, radii, blend, smooth, x, y)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class R40E2RestFusedStripsTest {
  /** Strisce del campo di distanza reale sulla JVM, senza simulare la luce o la rifrazione del dispositivo. */
  @Test
  fun writeLandingAndTearStrips() {
    val gaps = listOf(8f, 20f, 26f, 30f, 32f, 33f, 36f, 44f)
    for (landing in listOf(true, false)) {
      val sequence = if (landing) gaps.reversed() + 8f else gaps
      val width = 360 * sequence.size
      val pixels = IntArray(width * 160)
      val from = group(sequence.first(), density = 2f)
      val to = group(sequence.last(), density = 2f)
      val state = FluidPhysicsState(from)
      var t = 0f
      state.driveExternally(from, to) { t }
      sequence.forEachIndexed { index, gap ->
        t = (gap - sequence.first()) / (sequence.last() - sequence.first())
        if (landing && index == sequence.lastIndex - 1) t = Math.nextDown(1f)
        val f = field(state.ensurePlan())
        for (y in 0 until 160) for (x in 0 until 360) {
          val d = f.distance(x - 24f, y.toFloat())
          val rgb = when {
            d < -1f -> 0x107F84
            d <= 0f -> 0xF5BD53
            else -> 0x082436
          }
          pixels[y * width + index * 360 + x] = rgb or Color.BLACK
        }
      }
      val image = Bitmap.createBitmap(width, 160, Bitmap.Config.ARGB_8888)
      image.setPixels(pixels, 0, width, 0, 0, width, 160)
      val canvas = Canvas(image)
      val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f
      }
      sequence.forEachIndexed { index, gap ->
        val label = if (landing && index == sequence.lastIndex) "ferme" else "${gap.toInt()} dp"
        canvas.drawText(label, index * 360f + 24f, 145f, caption)
      }
      val dir = File("build/reports/r40-e2").apply { mkdirs() }
      File(dir, if (landing) "posa.png" else "strappo.png").outputStream().use {
        assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
      }
    }
  }
}
