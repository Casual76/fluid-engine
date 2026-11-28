package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * F7.35b · Il vetro premuto si schiaccia contro il bordo (la scelta di Alessio del 28/11): le regole che usano le costanti
 * nuove ([FluidGel.SquashReach], [FluidGel.SquashContentShare]). Le altre, rosse sulla F7.35 dove il vetro frenava e si
 * fermava, sono in `F7p35EdgeRoomTest`; la prova col dito vero è `F7p35EdgeGlassTest` (sample).
 */
class F7p35bSquashTest {

  private val d = 46f

  private fun room(cx: Float, cy: Float) = FluidPressRoom(cx, cy, 411f - cx, 891f - cy)

  private fun pose(lean: Offset, room: FluidPressRoom?) =
    fluidGelPose(FluidPressFeedback.ExpandRound, 1f, lean, Offset.Zero, lean + Offset(d / 2, d / 2), d, d, 1f, false,
      FluidGel.DriftReach, room)

  private fun drawn(p: FluidGelPose, cx: Float, cy: Float): FloatArray {
    val hx = d / 2f * p.scaleX + abs(p.tip.x)
    val hy = d / 2f * p.scaleY + abs(p.tip.y)
    val x = cx + p.drift.x
    val y = cy + p.drift.y
    return floatArrayOf(x - hx, y - hy, x + hx, y + hy)
  }

  /** Il tasto delle barre in alto a sinistra, dito fermo. */
  private fun barPose(finger: Offset): Triple<FluidGelPose, FluidGelPose, FloatArray> {
    val cx = 16f + d / 2f
    val cy = 16f + d / 2f
    val lean = finger - Offset(cx, cy)
    val kept = pose(lean, room(cx, cy))
    return Triple(pose(lean, null), kept, drawn(kept, cx, cy))
  }

  /** F7.35b · Più il dito spinge, più si schiaccia, con l'elastico: dal contatto senza scalino, mai oltre il 30%. */
  @Test fun theSquashGrowsWithThePushAndHasALimit() {
    val cx = 16f + d / 2f
    val cy = 16f + d / 2f
    var previous = 1f
    var previousLeft = Float.NaN
    var touched = false
    var worstStep = 0f
    for (step in 0..400) {
      val lean = Offset(-step * 0.5f, 0f)
      val raw = pose(lean, null)
      val kept = pose(lean, room(cx, cy))
      val ratio = kept.scaleX / raw.scaleX
      assertTrue("mai più tondo di quanto era: $ratio dopo $previous", ratio <= previous + 1e-5f)
      assertTrue("con un limite: $ratio", ratio > 1f - FluidGel.SquashReach - 1e-4f)
      val left = drawn(kept, cx, cy)[0]
      if (left < 0.05f) touched = true
      if (!previousLeft.isNaN()) worstStep = max(worstStep, abs(left - previousLeft))
      previousLeft = left
      previous = ratio
    }
    assertTrue("arriva al bordo", touched)
    assertTrue("e ci resta senza scatti: il passo peggiore del lato è $worstStep px", worstStep < 0.5f)
    // Lontano dal bordo, il dito che tira appena: nessuno schiacciamento.
    assertEquals(1f, pose(Offset(-2f, 0f), room(cx, cy)).scaleX / pose(Offset(-2f, 0f), null).scaleX, 1e-6f)
  }

  /** F7.35b · L'icona si schiaccia solo per un quarto del vetro, e resta leggibile. */
  @Test fun theIconSquashesAQuarterOfTheGlass() {
    val cy = 16f + d / 2f
    val (raw, kept, _) = barPose(Offset(1f, cy))
    val glass = kotlin.math.ln(kept.scaleX / raw.scaleX)
    val icon = kotlin.math.ln(kept.contentScaleX / raw.scaleX)
    assertEquals("un quarto: icona $icon, vetro $glass", FluidGel.SquashContentShare, icon / glass, 0.01f)
    assertEquals(FluidGel.SquashContentShare, kotlin.math.ln(kept.contentScaleY / raw.scaleY) /
      kotlin.math.ln(kept.scaleY / raw.scaleY), 0.01f)
    // Senza schiacciamento il contenuto ha la scala del vetro, come sempre.
    val far = pose(Offset(10f, 0f), room(205f, 445f))
    assertEquals(far.scaleX, far.contentScaleX)
  }

}
