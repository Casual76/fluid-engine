package dev.antigravity.fluidengine.ui.glass.field

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.GlassInk
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** AD-6 · La stessa trasformazione usata da prepareThumbnail, sulla tela nativa. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39AD6MenuSamplingTest {
  private val side = GlassProbeReadSide

  @Test
  fun soloIlMenuChiaroConPellicolaFissa() {
    val ink = GlassInk.menu()
    val ordinary = GlassInk()
    for (mode in GlassTintMode.entries) {
      val tint = GlassTint(Color.White, Color.Gray, Color.Transparent, mode)
      for (role in GlassRole.entries) {
        assertFalse(ordinary.samplesMenu(role, false, tint))
        assertFalse(ink.samplesMenu(role, true, tint))
        assertEquals(role == GlassRole.Modal && mode == GlassTintMode.Fixed, ink.samplesMenu(role, false, tint))
      }
    }
  }

  @Suppress("DEPRECATION")
  @Test
  fun ilLettoreRisaleAllaSorgenteColVersoGiustoEConMarginePerIlFiltro() {
    val native = android.graphics.Canvas(Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888))
    val end = side.toFloat()
    // Bastano gli estremi del quadrato chiuso, compresi i bordi esterni dei pixel. La mappa è affine.
    for (area in listOf(
      Rect(169.25f, 34f, 704.75f, 595f), Rect(169.25f, 34f, 704.75f, 748f),
      Rect(1012.25f, 34f, 1547.75f, 748f), Rect(0f, 0f, 714f, 535.5f), Rect(0f, 0f, 48f, 64f),
    )) {
      val inverse = Matrix()
      GlassMenuSampling.draw(Canvas(native), area) { assertTrue(native.matrix.invert(inverse)) }
      val corners = floatArrayOf(0f, 0f, end, 0f, end, end, 0f, end)
      inverse.mapPoints(corners)
      for (i in corners.indices step 2) {
        assertTrue(corners[i] in area.left + .999f..area.right - .999f)
        assertTrue(corners[i + 1] in area.top + .999f..area.bottom - .999f)
      }
      // Un solo campione di margine per i pannelli reali. Un ritaglio più stretto perderebbe fondo.
      if (minOf(area.width, area.height) >= side) {
        assertEquals(1f, (corners[1] - area.top) * side / area.height, .001f)
        assertEquals(1f, (area.right - corners[2]) * side / area.width, .001f)
        val point = FloatArray(2)
        for (y in 0 until side) for (x in 0 until side) {
          point[0] = x + .5f
          point[1] = y + .5f
          inverse.mapPoints(point)
          // Griglia centrata con tan θ = 1/64 e proiezione sui due assi di 62 campioni.
          val u = x + .5f - side / 2f
          val v = y + .5f - side / 2f
          val step = (side - 2f) / (side + 1f)
          assertEquals(area.center.x + (u - v / side) * step * area.width / side, point[0], .001f)
          assertEquals(area.center.y + (v + u / side) * step * area.height / side, point[1], .001f)
        }
      }
      val dx = (corners[2] - corners[0]) / area.width
      val dy = (corners[3] - corners[1]) / area.height
      assertEquals(1f / side, dy / dx, .00001f)
      assertEquals(area.center.x, (corners[0] + corners[4]) / 2f, .001f)
      assertEquals(area.center.y, (corners[1] + corners[5]) / 2f, .001f)
    }
  }

  @Test
  fun dueCaselleAdiacentiSenzaBordiTrasparentiNeSovrapposizioni() {
    val pixels = Bitmap.createBitmap(side * 2 + 2, side + 2, Bitmap.Config.ARGB_8888)
    val native = android.graphics.Canvas(pixels)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val source = Bitmap.createBitmap(873, 1893, Bitmap.Config.ARGB_8888)
    val page = android.graphics.Canvas(source)
    // Il rettangolo del menu al 200% è interamente circondato da un colore estraneo.
    val area = Rect(169.25f, 34f, 704.75f, 748f)
    val colors = intArrayOf(android.graphics.Color.RED, android.graphics.Color.BLUE)
    var calls = 0
    for (slot in colors.indices) {
      source.eraseColor(android.graphics.Color.GREEN)
      paint.color = colors[slot]
      page.drawRect(area.left, area.top, area.right, area.bottom, paint)
      native.save()
      native.translate(1f + side * slot, 1f)
      GlassMenuSampling.draw(Canvas(native), area) {
        calls++
        native.drawBitmap(source, 0f, 0f, paint)
      }
      native.restore()
    }
    assertEquals(2, calls)
    for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
      val inside = x in 1..side * 2 && y in 1..side
      assertEquals(if (inside) colors[(x - 1) / side] else 0, pixels.getPixel(x, y))
    }
  }

  @Suppress("DEPRECATION")
  @Test
  fun ancheSuEccezioneRipristinaMatriceERitaglio() {
    val native = android.graphics.Canvas(Bitmap.createBitmap(2 * side, 2 * side, Bitmap.Config.ARGB_8888))
    native.translate(7f, 9f)
    val before = native.matrix
    val clip = native.clipBounds
    val depth = native.saveCount
    val problem = IllegalStateException()
    val failure = runCatching {
      GlassMenuSampling.draw(Canvas(native), Rect(0f, 0f, 536f, 714f)) { throw problem }
    }
    assertSame(problem, failure.exceptionOrNull())
    assertEquals(depth, native.saveCount)
    assertEquals(before, native.matrix)
    assertEquals(clip, native.clipBounds)
  }
}
