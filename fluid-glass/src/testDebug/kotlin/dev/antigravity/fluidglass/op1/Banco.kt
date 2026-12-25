@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.test.MainTestClock
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.SharedRuntimeShaders
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import java.io.File
import java.time.Duration
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/**
 * Il vetro vero dei gruppi, sul PC. Skia sul PC non accetta il programma a otto pezzi («program is too large»): qui se ne mette in cache uno con
 * meno giri, quanti ne accetta. I pezzi oltre quel numero non si disegnano: [pieces] dice quanti se ne vedono.
 *
 * Anche la sonda che decide fra vetro chiaro e scuro sul PC non riceve immagini: qui legge la sua miniatura vera, come nelle prove dell'engine
 * (`F7p33dViewerGlassTest`). Si sveglia quando la finestra si disegna, quindi serve una fotografia prima di quella buona: [Banco.look].
 */
internal class VetroSulPc : AutoCloseable {
  private val cache = ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(SharedRuntimeShaders::class.java, "shaders")
  private val mine = mutableListOf<String>()
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  var pieces = 8; private set

  init {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::thumbnail
    // Per nome: `GlassBodyPairs8`, il vetro con un raggio per coppia, c'e' solo nell'engine che lo sa disegnare.
    val many = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassBodyPairs8ShaderString")
    for (source in GlassShaderSources.all.filter { it.name in many }.map { it.text }) {
      for (n in 8 downTo 1) try {
        val shader = RuntimeShader(source.replace("i < 8; ++i", "i < $n; ++i").replace("j < 8; ++j", "j < $n; ++j"))
        if (n < 8 && cache.putIfAbsent(source, shader) == null) mine += source
        pieces = minOf(pieces, n)
        break
      } catch (e: IllegalArgumentException) { if (n == 1 || e.message?.contains("program is too large") != true) throw e }
    }
  }

  override fun close() {
    mine.forEach { cache.remove(it) }
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = null
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
    FluidGlassDiagnostics.resetForTesting()
  }
}

/** Un disegno solo, come lo farebbe la scheda grafica, senza finestra. */
private fun render(width: Int, height: Int, draw: DrawScope.() -> Unit): Bitmap? {
  val node = RenderNode("prova").apply { setPosition(0, 0, width, height) }; val canvas = node.beginRecording()
  try {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(width.toFloat(), height.toFloat())) { draw() }
  } finally { node.endRecording() }
  val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
  return (render.invoke(null, node, width, height) as? Bitmap)?.copy(Bitmap.Config.ARGB_8888, false)
}

/** La miniatura della sonda in RGBA, resa come la rende il lettore della finestra. */
private fun thumbnail(layer: GraphicsLayer): ByteArray? {
  val side = 64; val bitmap = render(side, side) { drawLayer(layer) } ?: return null
  val pixels = IntArray(side * side); bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
  return ByteArray(side * side * 4).also { o ->
    pixels.forEachIndexed { i, c -> o[i * 4] = (c shr 16).toByte(); o[i * 4 + 1] = (c shr 8).toByte(); o[i * 4 + 2] = c.toByte(); o[i * 4 + 3] = (c ushr 24).toByte() }
  }
}

/** Quello che la sabbia legge, senza vetro sopra: solo l'ora e il disegno. */
internal class SabbiaNuda(override val hour: Float = 7.5f, override val trace: ImageBitmap? = null) : WorldInput {
  override val stones = emptyList<Stone>(); override val light: Offset? = null; override val ripples = emptyList<Ripple>()
  override val place: PlaceFrame? = null; override val scroll = 0f
}

internal object Banco {
  val out = File(System.getProperty("fg4.out") ?: "build/op1")

  /** Il mondo e basta, senza finestra. Due volte, come [shot]. */
  fun picture(width: Int, height: Int, draw: DrawScope.() -> Unit): Bitmap { render(width, height, draw)?.recycle(); return checkNotNull(render(width, height, draw)) }

  /** Un fotogramma dell'orologio di prova, e quello che i fili accanto hanno finito nel frattempo. */
  fun frame(clock: MainTestClock) {
    Snapshot.sendApplyNotifications()
    clock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /**
   * La finestra com'e' adesso, col vetro. Si disegna **due volte**: sul PC il primo disegno dopo un cambiamento ha ancora l'immagine di prima negli
   * strati con un filtro (vetro e luoghi), e in una striscia si vedrebbe un fantasma. Sul dispositivo si disegna ogni fotogramma.
   */
  fun shot(window: Window): Bitmap { draw(window).recycle(); return draw(window) }

  private fun draw(window: Window): Bitmap {
    val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888); var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    return bitmap
  }

  /** La fotografia buona: la finestra disegnata qualche volta, col tempo che passa in mezzo, finche' i vetri hanno scelto da che parte stare. */
  fun look(window: Window, clock: MainTestClock): Bitmap {
    // Un tablet costa il triplo: una volta sola, con piu' tempo in mezzo.
    val wakes = if (window.decorView.width * window.decorView.height > 500_000) 1 else 2
    repeat(wakes) { draw(window).recycle(); repeat(40 / wakes) { frame(clock) } }
    return shot(window)
  }

  fun save(bitmap: Bitmap, name: String) {
    val f = File(out, name); f.parentFile!!.mkdirs(); f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Una riga di fotogrammi, alti [height] pixel l'uno. */
  fun strip(frames: List<Bitmap>, name: String, height: Int = 520) {
    val w = frames.first().width * height / frames.first().height; val gap = 6
    val sheet = Bitmap.createBitmap(frames.size * (w + gap) - gap, height, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); val p = Paint(Paint.FILTER_BITMAP_FLAG)
    c.drawColor(0xFF808080.toInt())
    frames.forEachIndexed { i, b -> c.drawBitmap(b, null, android.graphics.Rect(i * (w + gap), 0, i * (w + gap) + w, height), p) }
    save(sheet, name); sheet.recycle()
  }
}
