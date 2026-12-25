package dev.antigravity.fluidglass.world

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.WorldInput
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * La sabbia per Android 12 e precedenti, e per chi disegna senza scheda grafica. Immagini gia' pronte (`assets/sabbia`), prodotte da
 * `banco.py` con gli stessi shader; niente solchi attorno al vetro e niente onde.
 *
 * Titolo, cifre e pista non stanno nelle immagini, cosi' cadono al posto giusto in ogni finestra. I passi col colore dell'ora usano
 * una sabbia grigia, colorata quando si disegna. Ogni luogo ha tre immagini (mattino, sera, notte) che si mescolano con l'ora.
 */
internal class SandImages(private val assets: AssetManager?) {
  private val loaded = ConcurrentHashMap<String, Bitmap>()
  private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
  private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
  private val veil = Paint()
  private val clip = Path(); private val matrix = Matrix(); private val box = RectF()

  fun prepare(step: Step, layout: SandLayout) {
    image(name(step), layout)
    if (step == Step.Place || step == Step.Collect || step == Step.Engine) SandPlace.entries.forEach { p -> Times.forEach { image("${p.key}-${it.first}", layout) } }
  }

  private fun name(step: Step) = if (step == Step.Sun || step == Step.Collect) "ore" else step.key
  private fun image(name: String, layout: SandLayout): Bitmap? {
    val file = "sabbia/$name-${if (layout.landscape) "largo" else "alto"}.webp"
    return loaded[file] ?: try {
      assets?.open(file)?.use { BitmapFactory.decodeStream(it) }?.also { loaded[file] = it }
    } catch (_: java.io.IOException) { null }
  }

  fun draw(canvas: Canvas, layout: SandLayout, from: Step, to: Step, front: Front?, input: WorldInput) {
    val w = layout.widthPx.toFloat(); val h = layout.heightPx.toFloat()
    if (front == null) scene(canvas, layout, to, input) else {
      scene(canvas, layout, from, input)
      val x = front.center.x; val y = front.center.y; val u = front.progress.coerceIn(0f, 1f)
      canvas.save(); clip.rewind(); clip.addCircle(x, y, hypot(max(x, w - x), max(y, h - y)) * (1f - (1f - u).pow(2.1f)) + 1f, Path.Direction.CW)
      canvas.clipPath(clip); scene(canvas, layout, to, input); canvas.restore()
    }
    input.place?.views?.forEach { place(canvas, layout, it) }
  }

  private fun srgb(c: FloatArray, i: Int) = Color.rgb(channel(c[i * 3]), channel(c[i * 3 + 1]), channel(c[i * 3 + 2]))
  private fun channel(v: Float) = (v.coerceIn(0f, 1f).pow(1f / 2.2f) * 255f + .5f).toInt()

  private fun scene(canvas: Canvas, layout: SandLayout, step: Step, input: WorldInput) {
    val look = SandPalette.look(step, input.hour); val bitmap = image(name(step), layout)
    box.set(0f, 0f, layout.widthPx.toFloat(), layout.heightPx.toFloat())
    if (bitmap == null) { flat.style = Paint.Style.FILL; flat.color = srgb(look.colors, 0); canvas.drawRect(box, flat) } else {
      paint.colorFilter = if (step == Step.Sun || step == Step.Collect) tint(look.colors) else null
      cover(canvas, bitmap, 1f)
    }
    val d = layout.pxPerDp
    canvas.save(); canvas.scale(d, d)
    if (step == Step.Drop) carve(canvas, SandTables.titlePath(layout), look)
    if (step == Step.Sun) {
      flat.style = Paint.Style.STROKE; flat.strokeWidth = 8.6f; flat.color = srgb(look.colors, 3)
      canvas.drawOval(layout.orbitX - layout.orbitA, layout.orbitY - layout.orbitB, layout.orbitX + layout.orbitA, layout.orbitY + layout.orbitB, flat)
      val c = ClockFace(input.hour); val s = layout.clockScale; val x = layout.clockX(input.hour); val half = (c.tensWidth + layout.clockGap + c.unitsWidth) / 2f
      val late = c.blend > .5f
      carve(canvas, SandTables.digitPath(if (late) c.tensNext else c.tensNow, x - (half - c.tensWidth / 2f) * s, layout.orbitY, s), look)
      carve(canvas, SandTables.digitPath(if (late) c.unitsNext else c.unitsNow, x + (half - c.unitsWidth / 2f) * s, layout.orbitY, s), look)
    }
    canvas.restore()
    input.trace?.let { if (step == Step.Draw) trace(canvas, it.asAndroidBitmap(), look) }
  }

  /** Tre gradini di colore dentro una lettera: fondo, poi due bordi sempre piu' stretti. */
  private fun carve(canvas: Canvas, path: Path, look: SandLook) {
    canvas.save(); canvas.clipPath(path)
    flat.style = Paint.Style.FILL; flat.color = srgb(look.colors, 4); canvas.drawPath(path, flat)
    flat.style = Paint.Style.STROKE; flat.strokeJoin = Paint.Join.ROUND
    flat.color = srgb(look.colors, 3); flat.strokeWidth = look.step * 2f; canvas.drawPath(path, flat)
    flat.color = srgb(look.colors, 2); flat.strokeWidth = look.step; canvas.drawPath(path, flat)
    canvas.restore()
  }

  /** Il solco del dito: l'immagine va da nero (sabbia) a bianco (fondo) in tre gradini, e diventa i tre strati. */
  private fun trace(canvas: Canvas, bitmap: Bitmap, look: SandLook) {
    // Tre passate, una per strato: il colore e' fisso, l'opacita' scatta quando il livello supera il gradino.
    for (i in 0..2) {
      val c = srgb(look.colors, 2 + i); val gain = 12f; val from = -(i + .5f) / 3f * gain * 255f
      paint.colorFilter = ColorMatrixColorFilter(floatArrayOf(
        0f, 0f, 0f, 0f, Color.red(c).toFloat(), 0f, 0f, 0f, 0f, Color.green(c).toFloat(), 0f, 0f, 0f, 0f, Color.blue(c).toFloat(), gain, 0f, 0f, 0f, from,
      ))
      canvas.drawBitmap(bitmap, null, box, paint)
    }
    paint.colorFilter = null
  }

  /** Dal grigio della sabbia pronta ai colori dell'ora: nero diventa l'ombra, bianco la sabbia. */
  private fun tint(c: FloatArray): ColorMatrixColorFilter {
    val m = FloatArray(20)
    for (k in 0..2) { val low = c[3 + k].pow(1f / 2.2f); val high = c[k].coerceAtMost(1f).pow(1f / 2.2f); m[k * 5 + k] = high - low; m[k * 5 + 4] = low * 255f }
    m[18] = 1f
    return ColorMatrixColorFilter(ColorMatrix(m))
  }

  private fun place(canvas: Canvas, layout: SandLayout, v: PlaceView) {
    if (v.alpha <= .01f) return
    val b = v.bounds; val r = min(v.corner, min(b.width, b.height) / 2f)
    box.set(b.left, b.top, b.right, b.bottom)
    canvas.save(); clip.rewind(); clip.addRoundRect(box, r, r, Path.Direction.CW); canvas.clipPath(clip)
    paint.colorFilter = null
    val h = SandPalette.wrap(v.hour).let { if (it < Times[0].second) it + 24f else it }; val i = Times.indices.last { Times[it].second <= h }
    val next = Times[(i + 1) % Times.size]; val end = if (next.second > Times[i].second) next.second else next.second + 24f
    image("${v.place}-${Times[i].first}", layout)?.let { cover(canvas, it, v.alpha) }
    val t = ((h - Times[i].second) / (end - Times[i].second)).coerceIn(0f, 1f)
    if (t > .01f) image("${v.place}-${next.first}", layout)?.let { cover(canvas, it, v.alpha * t) }
    paint.alpha = 255
    // Il velo sotto le scritte, come con gli shader: senza, il bianco di una frase sulla costa a mezzogiorno non si legge.
    v.veil?.let { veil ->
      val c = SandPalette.veil(SandPlace.of(v.place), v.hour)
      band(canvas, c, veil.topAlpha * v.alpha, b.top + veil.top * .25f, b.top + veil.top, b.top)
      band(canvas, c, veil.bottomAlpha * v.alpha, b.bottom - veil.bottom * .35f, b.bottom - veil.bottom, b.bottom)
    }
    canvas.restore()
  }

  /** Una fascia piena dal bordo [edge] fino a [full], che sfuma fino a [gone]: `band` di [SandPainter]. */
  private fun band(canvas: Canvas, c: FloatArray, alpha: Float, full: Float, gone: Float, edge: Float) {
    if (alpha <= .005f || full == gone) return
    veil.shader = LinearGradient(0f, full, 0f, gone, IntArray(6) { i -> Color.argb((alpha * (1f - ss(0f, 1f, i / 5f)) * 255f + .5f).toInt(), (c[0] * 255f).toInt(), (c[1] * 255f).toInt(), (c[2] * 255f).toInt()) }, null, Shader.TileMode.CLAMP)
    canvas.drawRect(box.left, min(edge, gone), box.right, max(edge, gone), veil)
  }

  private fun cover(canvas: Canvas, bitmap: Bitmap, alpha: Float) {
    val k = max(box.width() / bitmap.width, box.height() / bitmap.height)
    matrix.setScale(k, k); matrix.postTranslate(box.centerX() - bitmap.width * k / 2f, box.centerY() - bitmap.height * k / 2f)
    paint.alpha = (alpha * 255f).toInt(); canvas.save(); canvas.clipRect(box); canvas.drawBitmap(bitmap, matrix, paint); canvas.restore(); paint.alpha = 255
  }

  private companion object {
    /** Le tre immagini di un luogo e l'ora a cui valgono. */
    val Times = listOf("mattino" to 9f, "sera" to 17.4f, "notte" to 22f)
  }
}
