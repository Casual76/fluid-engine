package dev.antigravity.fluidglass.unione

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.places.NoPlace
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il luogo aperto ha il suo rilievo a ogni fotogramma, come sul dispositivo: **un disegnatore solo**, che vive da un fotogramma all'altro. Le altre prove ne
 * fanno uno per fotografia e disegnano due volte, e un nodo rimasto senza la sua altezza li' non si vede. Sul Tab S9 (25/12) il cratere aperto era piatto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w1205dp-h753dp-land-mdpi")
class LuogoApertoTest {
  private val w = 1205; private val h = 753

  private class Ingressi(override val hour: Float, override val place: PlaceFrame?) : WorldInput {
    override val stones = emptyList<Stone>(); override val light: Offset? = null; override val ripples = emptyList<Ripple>(); override val trace: ImageBitmap? = null; override val scroll = 0f
  }

  /** La finestra di un dispositivo: la sabbia sta in un'immagine sua, come sotto il vetro dell'engine. */
  private inner class Schermo(private val world: SandWorld) : AutoCloseable {
    private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
    private val source = RenderNode("sorgente").apply { setPosition(0, 0, w, h); setUseCompositingLayer(true, null) }
    private val root = RenderNode("finestra").apply { setPosition(0, 0, w, h) }
    /** Quanto misura la finestra che la sabbia riempie. */
    var window = Size(w.toFloat(), h.toFloat())
    private val renderer = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(root); start() }

    /** [step] disegnato con [input]; nullo, un fotogramma in cui la sabbia non cambia. */
    fun frame(step: Step, input: WorldInput?): Bitmap {
      if (input != null) {
        val c = source.beginRecording()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(c), window) { with(world) { draw(step, step, null, input) } }
        source.endRecording()
      }
      root.beginRecording().drawRenderNode(source); root.endRecording()
      renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
      return checkNotNull(reader.acquireLatestImage()).use { i ->
        val p = i.planes[0]; Bitmap.createBitmap(p.rowStride / p.pixelStride, h, Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(p.buffer) }
      }
    }
    override fun close() { renderer.stop(); renderer.destroy(); reader.close() }
  }

  /** Quanto cambia la luce fra pixel vicini sulla sabbia attorno al lago: senza rilievo resta solo la grana. */
  private fun relief(b: Bitmap): Float {
    var sum = 0f; var n = 0
    fun light(x: Int, y: Int): Float { var s = 0; for (j in 0..3) for (i in 0..3) { val p = b.getPixel(x + i, y + j); s += Color.red(p) + Color.green(p) + Color.blue(p) }; return s / 48f }
    for (y in h / 5 until h * 4 / 5 step 6) for (x in w / 5 until w * 4 / 5 step 6) { sum += abs(light(x, y) - light(x + 8, y)) + abs(light(x, y) - light(x, y + 8)); n += 2 }
    return sum / n
  }

  private fun small(key: String, i: Int) = PlaceView(key, 12f, Rect(Offset(260f + 340f * i, 330f), 155f), 155f)
  private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

  private fun open(scale: Float): String {
    val world = SandWorld(1f) { SandOptions(scale = scale) }; val size = IntSize(w, h)
    runBlocking { world.prepare(Step.Place, size); world.prepare(Step.Collect, size) }
    val log = ArrayList<String>(); var least = Float.MAX_VALUE; var whole = 0f
    Schermo(world).use { s ->
      repeat(6) { s.frame(Step.Place, Ingressi(12f, PlaceFrame(listOf(small("duna", 0), small("costa", 2), small("cratere", 1))))).recycle() }
      for (k in 1..24) {
        val t = k / 24f; val from = small("cratere", 1).bounds
        val b = Rect(lerp(from.left, -85f, t), lerp(from.top, -85f, t), lerp(from.right, w + 85f, t), lerp(from.bottom, h + 85f, t))
        val shot = s.frame(Step.Place, Ingressi(12f, PlaceFrame(listOf(NoPlace, NoPlace, PlaceView("cratere", lerp(12f, 17.4f, t), b, lerp(155f, 120f, t))))))
        log += "%.1f".format(relief(shot)); shot.recycle()
      }
      val last = PlaceFrame(listOf(NoPlace, NoPlace, PlaceView("cratere", 17.4f, Rect(-85f, -85f, w + 85f, h + 85f), 120f)))
      // Fermo: un po' la sabbia si ridisegna uguale, un po' non si tocca niente. Poi il passo 8, con gli stessi luoghi.
      for (k in 1..12) {
        val shot = s.frame(if (k < 6) Step.Place else Step.Collect, if (k % 3 == 0) null else Ingressi(17.4f, last)); val r = relief(shot)
        whole = maxOf(whole, r); least = minOf(least, r); log += "fermo %.1f".format(r); shot.recycle()
      }
    }
    println("RILIEVO scala $scale: ${log.joinToString(" ")}")
    return if (least > .7f * whole && least > 3f) "" else "scala $scale: rilievo da $least a $whole"
  }

  /**
   * Un fotogramma senza luoghi e poi il luogo gia' aperto: Android butta il nodo che non si vede, e quello nuovo si disegna **una volta sola**, perche' poi
   * tutto e' fermo. Quello che si vede dopo il primo fotogramma e' quello che resta sullo schermo.
   */
  private fun back(scale: Float): String {
    val world = SandWorld(1f) { SandOptions(scale = scale) }; runBlocking { world.prepare(Step.Collect, IntSize(w, h)) }
    val open = PlaceFrame(listOf(NoPlace, NoPlace, PlaceView("cratere", 17.4f, Rect(-85f, -85f, w + 85f, h + 85f), 120f)))
    return Schermo(world).use { s ->
      repeat(4) { s.frame(Step.Collect, Ingressi(17.4f, open)).recycle() }
      val before = s.frame(Step.Collect, Ingressi(17.4f, open)).let { relief(it) }
      s.frame(Step.Collect, Ingressi(17.4f, null)).recycle()
      val first = s.frame(Step.Collect, Ingressi(17.4f, open)).let { relief(it) }; val then = s.frame(Step.Collect, Ingressi(17.4f, open)).let { relief(it) }
      println("RITORNO scala $scale: prima $before, primo fotogramma $first, dopo $then")
      if (first > .7f * before) "" else "scala $scale: prima $before, al ritorno $first"
    }
  }

  /** Girando il tablet la sabbia diventa piu' larga dell'immagine che aveva: anche lei deve tenere i suoi solchi. */
  private fun turned(scale: Float): String {
    val world = SandWorld(1f) { SandOptions(scale = scale) }; val none = Ingressi(7.5f, null)
    runBlocking { world.prepare(Step.Split, IntSize(w, h)); world.prepare(Step.Split, IntSize(h, w)) }
    return Schermo(world).use { s ->
      s.window = Size(h.toFloat(), w.toFloat()); repeat(3) { s.frame(Step.Split, none).recycle() }
      s.window = Size(w.toFloat(), h.toFloat()); s.frame(Step.Split, none).recycle(); val after = relief(s.frame(Step.Split, none))
      val straight = SandWorld(1f) { SandOptions(scale = scale) }.let { fresh -> runBlocking { fresh.prepare(Step.Split, IntSize(w, h)) }; Schermo(fresh).use { n -> n.frame(Step.Split, none).recycle(); relief(n.frame(Step.Split, none)) } }
      println("GIRATA scala $scale: dritta $straight, dopo il giro $after")
      if (after > .7f * straight) "" else "scala $scale: dritta $straight, dopo il giro $after"
    }
  }

  @Test fun `girando la finestra la sabbia tiene i suoi solchi`() = assertEquals("", listOf(1f, .75f, .5f).map { turned(it) }.filter { it.isNotEmpty() }.joinToString("\n"))

  @Test fun `tornando in vista il luogo ha il rilievo dal primo fotogramma`() = assertEquals("", listOf(1f, .75f, .5f).map { back(it) }.filter { it.isNotEmpty() }.joinToString("\n"))

  @Test fun `il luogo aperto ha il suo rilievo, a tutte le risoluzioni`() = assertEquals("", listOf(1f, .75f, .5f).map { open(it) }.filter { it.isNotEmpty() }.joinToString("\n"))
}
