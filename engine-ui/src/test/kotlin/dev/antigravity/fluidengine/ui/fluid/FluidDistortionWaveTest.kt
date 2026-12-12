package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.distortionWaveSupported
import kotlin.math.abs
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class FluidDistortionWaveTest {
  // Dati di model.ts (580ac1f), defaultStyle, waveFront, particleAt (quinta) e rimLumps (prima terna).
  // Colonne: tipo, progresso, raggio, inclinazione, semisegmento, tiro, energia, bordo, cancellazioni,
  // curvatura, centro, luce, posizione e opacità particella, centro, lunghezza e profondità della zona.
  @Test fun publicTimeline() {
    val errors = FloatArray(18)
    val rows = javaClass.getResourceAsStream("/DistortionWaveReference.csv")!!.bufferedReader().use { it.readLines() }
    assertEquals(27, rows.size)
    for (row in rows) {
      val fields = row.split(',')
      val (type, rect, touch) = when (fields.first()) {
        "vertical" -> Triple(FluidDistortionWaveType.Vertical, Rect(38f, 750f, 355f, 808f), Offset(293f, 779f))
        "horizontal" -> Triple(FluidDistortionWaveType.Horizontal, Rect(16f, 114f, 64f, 738f), Offset(40f, 235f))
        "center" -> Triple(FluidDistortionWaveType.Radial, Rect(164.5f, 394f, 228.5f, 458f), Offset(196.5f, 426f))
        else -> error(row)
      }
      val style = FluidDistortionWaveStyle(type)
      assertEquals(if (type.radial) 4180 else 3620, style.durationMillis)
      val geometry = DistortionWaveGeometry(style, Size(393f, 852f), 1f, rect, touch, if (type.radial) 48f else 62f, false)
      val f = geometry.frame(fields[1].toFloat())
      val dot = DistortionWaveParticle(5, geometry)
      val alpha = dot.place(f)
      val rim = DistortionWaveRim(geometry).at(f.seconds)
      val values = listOf(f.radius, f.tilt, f.spine, f.gravity, f.energy, f.rim, f.clear, f.hairClear,
        f.swell, f.origin.x, f.origin.y, f.glow, dot.position.x, dot.position.y, alpha, rim[0], rim[1], rim[2])
      values.forEachIndexed { i, value ->
        val reference = fields[i + 2].toFloat()
        errors[i] = maxOf(errors[i], abs(reference - value))
        assertEquals("$type p=${fields[1]} col=${i+2}", reference, value,
          if (i in listOf(1, 4, 5, 11, 14)) 0.00001f else 0.001f)
      }
    }
    println("DistortionWave max error = ${errors.joinToString()}")
  }

  @Test fun limitsGeometryAndPalette() {
    assertTrue(IntSize(1440, 3200).fitsDistortionWave())
    assertFalse(IntSize(0, 200).fitsDistortionWave())
    assertFalse(IntSize(4096, 4096).fitsDistortionWave())
    assertFalse(IntSize(2, Int.MAX_VALUE).fitsDistortionWave())
    assertTrue(IntSize(4200, 480).fitsDistortionFade())
    assertTrue(IntSize(8192, 1024).fitsDistortionFade())
    assertFalse(IntSize(8193, 100).fitsDistortionFade())
    assertFalse(IntSize(3000, 3001).fitsDistortionFade())
    val style = FluidDistortionWaveStyle()
    val light = DistortionWaveGeometry(style, Size(10f, 10f), 3f, Rect.Zero, Offset.Unspecified, 400f, true)
    assertTrue(light.frame(0.5f).radius.isFinite())
    assertEquals(0.6f, light.scale)
    assertEquals(light.size.minDimension / 2, light.corner)
    val g = DistortionWaveGeometry(style, Size(786f, 1704f), 2f, null, null, 0f, false)
    assertEquals(2f, g.unit)
    assertEquals(Offset(196.5f, 799f), g.center)
    assertEquals(0f, g.frame(0.5f).tilt)
    assertFalse(style.palette.colors(false).contentEquals(style.palette.colors(true)))
    val list = mutableListOf(Color.Red)
    val palette = FluidDistortionWavePalette.custom(list, Color.Blue, Color.Green)
    list.clear()
    assertEquals(1, palette.count)
    assertThrows(IllegalArgumentException::class.java) { style.copy(particleCount = 100000) }
    assertThrows(IllegalArgumentException::class.java) { style.copy(blur = Float.NaN) }
    assertThrows(IllegalArgumentException::class.java) { style.copy(travelMillis = 0) }
  }

  @Test fun onlyTheLensAndLightWarmTogether() {
    assertEquals(
      setOf(GlassShaderSources.DistortionLens, GlassShaderSources.DistortionLight),
      GlassWarmFamily.DistortionWave.sources.toSet(),
    )
    assertEquals(listOf(GlassShaderSources.SweepWave), GlassWarmFamily.Sweep.sources)
  }

  @Test fun refusalOfEitherProgramDisablesTheWholeWave() {
    try {
      for (denied in listOf(GlassShaderSources.DistortionLight, GlassShaderSources.DistortionLens)) {
        GlassFieldHealth.installForTesting(agsl = true, compile = { if (it === denied) error("test") }) { _, _ -> }
        assertFalse(distortionWaveSupported())
        assertTrue(GlassFieldHealth.usable(GlassShaderSources.SweepWave))
        GlassFieldHealth.resetForTesting()
      }
    } finally { GlassFieldHealth.resetForTesting() }
  }

  @Test fun interruptedCollapseAndNoPhantomCompletion() = runTest {
    val state = FluidDistortionWaveState(false)
    val style = FluidDistortionWaveStyle()
    val history = mutableListOf<Float>()
    val clock = object : MonotonicFrameClock {
      var ticks = 0
      override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        history += state.progress
        if (++ticks == 4) state.reverse()
        check(ticks < 20)
        return onFrame(ticks * 362_000_000L)
      }
    }
    withContext(clock) {
      state.reveal()
      state.animate(state.run!!, style, false, 1f)
      assertEquals(0.2f, state.progress, 0.00001f)
      assertNull(state.settled)
      state.animate(state.run!!, style, false, 1.45f)
      assertEquals(0.2f * (1f - waveCurve(0.1f)), history[6], 0.00001f)
      assertEquals(0f, state.progress)
      val result = state.settled!!
      val calls = mutableListOf<Boolean>()
      repeat(2) { state.deliver(result) { calls += it } }
      assertEquals(listOf(false), calls)
      state.play()
      state.seekTo(0.3f)
      assertFalse(state.isRunning)
      state.reverse()
      state.detach()
      assertFalse(state.isRunning)
      assertNull(state.settled)
    }
  }
}
