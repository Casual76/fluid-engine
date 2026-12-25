@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.unione

import android.graphics.PathMeasure
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.PlainOutline
import dev.antigravity.fluidglass.steps.s04.SplitScene
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Numeri, senza finestra: la sagoma delle gocce sotto Android 13 (punto 5) e la luce sulla sabbia del passo 8 (punto 10). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28, 32])
class SagomeTest {
  private fun contours(path: Path): Int { val m = PathMeasure(path.asAndroidPath(), true); var n = 0; do { if (m.length > 1f) n++ } while (m.nextContour()); return n }
  private fun union(pieces: List<FluidForm.Slab>) = Path().also { all -> for (p in pieces) all.op(all, Path().apply { addRoundRect(RoundRect(p.frame, CornerRadius(p.cornerRadii.topLeft))) }, PathOperation.Union) }
  /** Quanti gruppi di gocce che si toccano: tanti devono essere i contorni. */
  private fun groups(pieces: List<FluidForm.Slab>): Int {
    val of = IntArray(pieces.size) { it }
    for (i in pieces.indices) for (j in 0 until i) if (Stage.distance(pieces[i], pieces[j]) < 0f) { val a = of[i]; val b = of[j]; for (k in of.indices) if (of[k] == a) of[k] = b }
    return of.distinct().size
  }

  @Test fun `tirando una goccia non si apre un buco fra le altre, in nessun punto della strada`() {
    var holes = 0
    for ((name, stage) in listOf("telefono" to Stage(IntSize(360, 780), Density(1f)), "tablet" to Stage(IntSize(1205, 753), Density(1f)), "mezzo telefono" to Stage(IntSize(360, 390), Density(1f)))) {
      val rest = SplitScene().pose(stage).pieces; val outline = PlainOutline()
      for (piece in rest.indices) for ((dx, dy) in listOf(.7f to -.7f, 1f to 0f, -.7f to -.7f, -1f to 0f, 0f to 1f)) for (far in 0..80 step 2) {
        val by = Offset(dx, dy) * stage.px(far.toFloat()); val now = rest.mapIndexed { i, s -> if (i == piece) s.copy(frame = s.frame.translate(by)) else s }
        val wanted = groups(now); if (contours(union(now)) > wanted) holes++
        val drawn = outline.of(now)
        assertEquals("$name, goccia $piece tirata di $far dp verso ($dx, $dy)", wanted, contours(drawn))
        // E la sagoma di fuori e' la stessa.
        val a = drawn.getBounds(); val b = union(now).getBounds(); assertEquals(b.left, a.left, .5f); assertEquals(b.right, a.right, .5f); assertEquals(b.top, a.top, .5f); assertEquals(b.bottom, a.bottom, .5f)
      }
    }
    assertTrue("la prova guarda strade dove il buco si aprirebbe: $holes", holes > 5)
  }

  @Test fun `girando l'ora le ombre dei solchi non saltano mai, e lontano dal crepuscolo sono quelle di sempre`() {
    fun light(h: Float) = SandPalette.look(Step.Collect, h).let { Offset(it.lightX, it.lightY) * it.base }
    var before = light(0f); var h = 0f; var worst = 0f; var at = 0f
    while (h < 24f) { h += .02f; val now = light(h); val d = (now - before).getDistance(); if (d > worst) { worst = d; at = h }; before = now }
    assertTrue("il passo piu' lungo in poco piu' di un minuto e' $worst, alle $at", worst < .08f)
    for (hour in listOf(0f, 3f, 8f, 12f, 17.4f, 18.8f, 21f)) {
      val look = SandPalette.look(Step.Collect, hour); val (x, y) = SandPalette.hourLight(hour)
      assertTrue("alle $hour", abs(look.lightX - x) + abs(look.lightY - y) < .001f); assertEquals("alle $hour", .7f, look.base, .001f)
    }
  }
}
