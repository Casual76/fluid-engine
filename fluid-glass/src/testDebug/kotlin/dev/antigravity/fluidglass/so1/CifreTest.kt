package dev.antigravity.fluidglass.so1

import android.graphics.PathMeasure
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.steps.s02.SunTrack
import dev.antigravity.fluidglass.world.ClockFace
import dev.antigravity.fluidglass.world.SandTables
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La cifra e' scavata al centro della pista: il sole e la luna non la toccano mai, a nessuna ora, in nessuna finestra (design 3.1). Si misura
 * dal contorno vero delle cifre (lo stesso che la sabbia scava), non da un riquadro: le cifre sono tonde e gli angoli sono vuoti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CifreTest {
  private fun stage(w: Int, h: Int, fontScale: Float = 1f) = Stage(IntSize(w, h), Density(1f, fontScale))

  /** I punti dei contorni di ogni cifra a (0, 0), alti 210 dp: si spostano dove serve. */
  private val outlines: List<List<FloatArray>> by lazy {
    (0..9).map { d ->
      val measure = PathMeasure(SandTables.digitPath(d, 0f, 0f, 1f), false)
      val points = ArrayList<FloatArray>(); val at = FloatArray(2)
      do {
        val length = measure.length; var s = 0f
        while (s <= length) { measure.getPosTan(s, at, null); points += floatArrayOf(at[0], at[1]); s += 2f }
      } while (measure.nextContour())
      points
    }
  }

  @Test fun `sole e luna non toccano le cifre, a nessuna ora, anche alle 6 e alle 23 e 58`() {
    val windows = listOf(
      "telefono" to stage(360, 780), "telefono testo 200%" to stage(360, 780, 2f), "telefono piccolo" to stage(320, 640),
      "tablet sdraiato" to stage(1205, 753), "tablet in piedi" to stage(753, 1205), "mezzo telefono" to stage(360, 390), "mezzo tablet" to stage(602, 753),
    )
    val wrong = ArrayList<String>(); val report = StringBuilder()
    for ((name, st) in windows) {
      val s = st.sand; val scale = s.clockScale
      var worst = 1e9f; var worstAt = 0f
      var hour = 0f
      val hours = ArrayList<Float>().apply { while (hour < 24f) { add(hour); hour += 1f / 20f }; add(6f); add(23f + 58f / 60f) }
      for (h in hours) {
        val clock = ClockFace(h); val half = (clock.tensWidth + s.clockGap + clock.unitsWidth) / 2f
        val x = s.clockX(h); val y = s.orbitY
        val a = SunTrack.angleOf(h); val cx = s.orbitX + cos(a) * s.orbitA; val cy = s.orbitY + sin(a) * s.orbitB
        // Durante la dissolvenza si vedono tutte e due le cifre.
        val tens = if (clock.blend <= 0f) listOf(clock.tensNow) else listOf(clock.tensNow, clock.tensNext).distinct()
        val units = if (clock.blend <= 0f) listOf(clock.unitsNow) else listOf(clock.unitsNow, clock.unitsNext).distinct()
        var gap = 1e9f
        for ((digits, centre) in listOf(tens to x - (half - clock.tensWidth / 2f) * scale, units to x + (half - clock.unitsWidth / 2f) * scale)) {
          for (d in digits) for (p in outlines[d]) gap = minOf(gap, hypot(centre + p[0] * scale - cx, y + p[1] * scale - cy))
        }
        // La goccia premuta e' piu' grande dell'8%.
        gap -= s.sunRadius * 1.08f
        if (gap < worst) { worst = gap; worstAt = h }
      }
      report.append("cifre e sole, $name: il punto piu' vicino e' a ${"%.1f".format(worst)} dp alle ${"%.2f".format(worstAt)}\n")
      if (worst < 3f) wrong += "$name: ${"%.1f".format(worst)} dp alle $worstAt"
    }
    println(report)
    assertTrue(wrong.joinToString("\n") + "\n" + report, wrong.isEmpty())
  }
}
