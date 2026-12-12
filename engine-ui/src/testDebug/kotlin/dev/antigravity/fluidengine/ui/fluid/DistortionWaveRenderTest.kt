package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.glass.field.DistortionWaveRenderer
import dev.antigravity.fluidengine.ui.glass.field.distortionWaveSupported
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Compila le sorgenti vere, fotografa gli uniform su due nodi e legge solo il risultato del collaudo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DistortionWaveRenderTest {
  private val area = Size(393f, 852f)
  private fun layer(name: String, block: Canvas.() -> Unit) = RenderNode(name).apply {
    setPosition(0, 0, area.width.toInt(), area.height.toInt())
    val canvas = beginRecording()
    try { canvas.block() } finally { endRecording() }
  }

  private fun photo(root: RenderNode): Bitmap {
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hardware = render.invoke(null, root, root.width, root.height) as Bitmap
    return checkNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false))
  }

  @Test fun trueLensTwoSidesAndLightAfterTheFront() {
    assertTrue(distortionWaveSupported())
    val g = DistortionWaveGeometry(FluidDistortionWaveStyle(), area, 1f, null, null, 24f, false)
    val paint = DistortionWaveRenderer(g)
    val lens = paint.Lens()
    fun shot(progress: Float, color: Boolean = false): Bitmap {
      val f = g.frame(progress)
      val mix = !f.cleared && f.flying > 0f
      val incoming = layer("nuova") { drawColor(Color.BLUE) }
      val outgoing = layer("prima") {
        drawColor(Color.RED)
        drawRect(42f, 610f, 346f, 615f, Paint().apply { this.color = Color.WHITE })
      }
      incoming.setRenderEffect(lens.effect(f, if (mix) -1f else 0f)?.asAndroidRenderEffect())
      outgoing.setRenderEffect(lens.effect(f, if (mix) 1f else 0f)?.asAndroidRenderEffect())
      return photo(layer("onda") {
        if (f.flying > 0f) drawRenderNode(incoming)
        if (!f.cleared) drawRenderNode(outgoing)
        if (color) CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(this), area) {
          paint.draw(this, f)
        }
      })
    }
    val start = shot(0f)
    val pull = shot(0.1f)
    assertEquals(Color.WHITE, start.getPixel(196, 612))
    assertNotEquals("il tratto deve piegarsi verso il controllo", start.getPixel(196, 612), pull.getPixel(196, 612))
    val cross = shot(0.2f)
    assertEquals(Color.RED, cross.getPixel(196, 30))
    assertEquals(Color.BLUE, cross.getPixel(196, 800))
    val trail = shot(0.5f, color = true)
    assertEquals(Color.BLUE, trail.getPixel(196, 426))
    assertNotEquals(Color.BLUE, trail.getPixel(2, 60))
    assertTrue("il filtro viene tolto quando resta solo il bordo", lens.effect(g.frame(0.5f), 0f) == null)
  }

  @Test fun heldCenterKeepsHighFrequencyDetail() {
    val g = DistortionWaveGeometry(FluidDistortionWaveStyle(FluidDistortionWaveType.Radial), area, 1f,
      Rect(Offset(196.5f, 426f), 32f), null, 0f, false)
    val lens = DistortionWaveRenderer(g).Lens()
    val node = layer("righe") {
      drawColor(Color.BLACK)
      val white = Paint().apply { color = Color.WHITE }
      for (y in 0 until area.height.toInt() step 4) drawRect(0f, y.toFloat(), area.width, y + 2f, white)
    }
    val sharp = photo(node)
    node.setRenderEffect(lens.effect(g.frame(0.1f), 0f)!!.asAndroidRenderEffect())
    val effect = photo(node)
    assertFalse(sharp.sameAs(effect))
    for (x in 184..208) for (y in 414..438) assertEquals(sharp.getPixel(x, y), effect.getPixel(x, y))
  }
}
