package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import dev.antigravity.fluidengine.ui.glass.field.VoiceGlowShader
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Un pennello per istanza. Un rifiuto dello shader non ne forza la ricompilazione a ogni frame. */
internal class VoiceGlowPainter {
  private var useShader = Build.VERSION.SDK_INT >= 33
  private var runtime: VoiceGlowShader? = null
  private val fallback by lazy(LazyThreadSafetyMode.NONE) { VoiceGlowCanvas() }

  fun draw(canvas: Canvas, f: VoiceGlowFrame, density: Float) {
    if (f.opacity[3] <= 0f || f.depth <= 0f) return
    val save = canvas.save()
    try {
      canvas.scale(density, density)
      if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && useShader) {
        try {
          val shader = runtime ?: VoiceGlowShader().also { runtime = it }
          if (shader.draw(canvas, f)) return
        } catch (_: RuntimeException) {
          useShader = false
          runtime = null
        }
      }
      fallback.draw(canvas, f)
    } finally {
      canvas.restoreToCount(save)
    }
  }
}

/** API 26+. I gradienti unitari sono condivisi fra le tre impronte di ciascun lobo. */
internal class VoiceGlowCanvas {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
  private val outline = Path()
  private val curve = Path()
  private val box = RectF()
  private val shades = arrayOfNulls<RadialGradient>(7)
  private val diffuse = arrayOfNulls<ComposeShader>(7)
  private val colors = IntArray(7)
  private val boundary = LinearGradient(0f, 0f, 0f, -1.85f, 0x80ffffff.toInt(), Color.WHITE, Shader.TileMode.CLAMP)
  private val transform = Matrix()
  private val highlight = RadialGradient(0f, 0f, 1f, Color.WHITE, 0x00ffffff, Shader.TileMode.CLAMP)
  private val shadow = RadialGradient(0f, 0f, 1f, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
  private val cut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)

  fun draw(canvas: Canvas, f: VoiceGlowFrame) {
    val width = f.host[0]
    val height = f.host[1]
    val radius = f.host[2]
    val top = height - f.depth
    val save = canvas.save()
    try {
      canvas.clipRect(0f, top, width, height)
      box.set(0f, 0f, width, height)
      outline.rewind()
      outline.addRoundRect(box, radius, radius, Path.Direction.CW)
      canvas.clipPath(outline)
      // Il retino sottrae solo dalla luce. Il contenuto sottostante resta nella sua lista di disegno.
      if (f.fringe[3] > 0f) canvas.saveLayer(0f, top, width, height, null)
      for (i in colors.indices) {
        val k = 4 * i
        val rgb = Color.rgb(byte(f.ink[k]), byte(f.ink[k + 1]), byte(f.ink[k + 2]))
        if (colors[i] != rgb) {
          colors[i] = rgb
          val shade = RadialGradient(0f, 0f, 1f, rgb, rgb and 0xffffff, Shader.TileMode.CLAMP)
          shades[i] = shade
          diffuse[i] = ComposeShader(shade, boundary, PorterDuff.Mode.DST_IN)
        }
      }
      paint.style = Paint.Style.FILL
      val presence = f.opacity[3]
      val dots = f.fringe[3] > 0f
      if (!dots) {
        for (i in 6 downTo 0) {
          val k = 4 * i
          val x = f.lobes[k]
          val y = height - f.lobes[k + 1]
          val d = (x - f.beam[0]) / f.beam[2]
          val gain = presence * f.ink[k + 3] * max(0f, 1f - .85f * abs(d))
          paint.shader = shades[i]
          ellipse(canvas, x, y, f.lobes[k + 2], min(f.lobes[k + 3], 28f * f.fringe[2]), gain * f.opacity[0] * .46f)
        }
        rim(canvas, f, height, radius)
      }
      for (i in 6 downTo 0) {
        val k = 4 * i
        val x = f.lobes[k]
        val y = height - f.lobes[k + 1]
        val d = abs(x - f.beam[0]) / f.bloom[0]
        val gain = presence * f.ink[k + 3] * max(0f, 1f - d)
        val blur = f.bloom[2]
        val ry = f.radii[k + 3] / (1f + .38f * f.radii[k + 3] / f.bloom[1])
        if (dots) {
          paint.shader = shades[i]
          ellipse(canvas, x, y, f.radii[k + 2], f.radii[k + 3], gain * f.warp[0])
        } else {
          fadeAtBase(height - y, ry + blur, blur)
          paint.shader = diffuse[i]
          ellipse(canvas, x, y, f.radii[k + 2] + blur, ry + blur,
            gain * f.opacity[2] * (.65f + .19f * f.bloom[3]) * ry / (ry + blur))
        }
      }
      paint.shader = null
      band(canvas, f)
      if (dots) grid(canvas, f)
    } finally {
      canvas.restoreToCount(save)
    }
  }

  // Il bordo della superficie taglia il kernel di sfocatura. La rampa è comune
  // a tutti i lobi, riportata in coordinate locali prima di ogni disegno.
  private fun fadeAtBase(offset: Float, radius: Float, sigma: Float) {
    if (radius <= 0f) return
    transform.setScale(1f, sigma / radius)
    transform.postTranslate(0f, offset / radius)
    boundary.setLocalMatrix(transform)
  }

  private fun rim(canvas: Canvas, f: VoiceGlowFrame, height: Float, radius: Float) {
    val strength = f.canvasStroke * f.opacity[3]
    canvas.withSave {
      box.inset(1f, 1f)
      outline.rewind()
      val inner = max(0f, radius - 1f)
      outline.addRoundRect(box, inner, inner, Path.Direction.CW)
      canvas.clipOutPath(outline)
      for (i in 6 downTo 0) {
        val k = i * 4
        paint.shader = shades[i]
        val d = (f.lobes[k] - f.beam[0]) / f.beam[2]
        ellipse(canvas, f.lobes[k], height + 2f - f.lobes[k + 1], f.radii[k], f.radii[k + 1],
          f.ink[k + 3] * strength * max(0f, 1f - abs(d)))
      }
      paint.shader = if (f.bloom[3] > 0f) highlight else shadow
      ellipse(canvas, f.beam[0], height + 2f - f.beam[1], f.spot[0] * .7f, f.spot[1] * .7f,
        strength * .46f)
      if (f.hook[3] == 0f && f.bloom[3] > 0f) {
        // Sulla capsula il riflesso puntuale è molto piccolo. La diffusione sul
        // filo è più ampia e segue la maschera quando si raccoglie.
        ellipse(canvas, f.beam[0], height - f.beam[1], f.beam[2], f.beam[3], strength * .65f * f.band[3])
      }
    }
  }

  private fun ellipse(canvas: Canvas, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
    if (rx <= 0f || ry <= 0f || alpha <= .002f) return
    canvas.withTranslation(x, y) {
      canvas.scale(rx, ry)
      paint.alpha = byte(alpha)
      canvas.drawCircle(0f, 0f, 1f, paint)
    }
  }

  private val ramp = IntArray(49)
  private val wash = ComposeShader(
    RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, Color.WHITE, 0x00ffffff),
      floatArrayOf(0f, .43f, 1f), Shader.TileMode.CLAMP),
    boundary, PorterDuff.Mode.DST_IN,
  )
  private val sample = FloatArray(4)

  // Una sola sezione trasversale per tutta la cresta. Interpolando i colori fra i campioni
  // spariscono i gradini che lascerebbe una pila di tratti semitrasparenti.
  private fun bandColor(f: VoiceGlowFrame, v: Float): Int {
    sample.fill(0f)
    fun light(z: Float) = exp(-9f * z * z)
    val d = f.fringe[1] / f.band[2]
    add(f, 7, .3f * exp(-v * v))
    add(f, 8, .82f * light(v - d))
    add(f, 9, .45f * light(v - .35f * d))
    add(f, 10, .82f * light(v + d))
    add(f, 7, .77f * light(v))
    val alpha = sample[3]
    if (alpha <= 0f) return Color.TRANSPARENT
    return Color.argb(byte(alpha), byte(sample[0] / alpha), byte(sample[1] / alpha), byte(sample[2] / alpha))
  }

  private fun add(f: VoiceGlowFrame, index: Int, strength: Float) {
    val k = 4 * index
    val a = strength * f.band[3] * f.ink[k + 3]
    for (j in 0..2) sample[j] += a * (f.ink[k + j] - sample[j])
    sample[3] += a * (1f - sample[3])
  }

  private fun band(canvas: Canvas, f: VoiceGlowFrame) {
    if (f.band[3] * f.opacity[3] < .001f) return
    val height = f.host[1]
    val width = f.host[0]
    val half = 2f * f.band[2]
    for (i in ramp.indices) ramp[i] = bandColor(f, 2f - 4f * i / ramp.lastIndex)
    paint.shader = LinearGradient(0f, -half, 0f, half, ramp, null, Shader.TileMode.CLAMP)
    paint.style = Paint.Style.FILL
    // Strisce contigue con gli stessi estremi al pixel intero, senza doppia copertura
    // antialias sui lati interni. La quota e la pendenza seguono la curva del modello.
    paint.isAntiAlias = false
    val pixel = f.host[3]
    var x = 0f
    var y = height - f.ridge(0f)
    for (i in 1..56) {
      val next = (width * i / (56f * pixel)).roundToInt() * pixel
      if (next <= x) continue
      val nextY = height - f.ridge(next)
      val t = abs((x + next) * .5f - f.beam[0]) / f.beam[2]
      val fade = 1f - voiceEase((t - .64f) / .36f) * (1f - voiceEase(f.hook[0] / .08f))
      if (fade > 0f) {
        canvas.withTranslation(x, y) {
          canvas.skew(0f, (nextY - y) / (next - x))
          paint.alpha = byte(f.opacity[3] * fade)
          canvas.drawRect(0f, -half, next - x, half, paint)
        }
      }
      x = next
      y = nextY
    }
    paint.isAntiAlias = true
    if (f.bloom[3] == 0f && f.fringe[3] == 0f) {
      val rise = max(0f, f.band[0] - f.band[1]) * 1.24f
      // In rilascio la cresta attraversa l'ultimo dp. Sotto il raggio di
      // diffusione diminuisce la luce, senza comprimerla tutta sul filo.
      val extent = max(rise, f.bloom[2] * 1.1f)
      fadeAtBase(f.beam[1], extent, f.bloom[2] * .8f)
      paint.shader = wash
      ellipse(canvas, f.beam[0], height - f.beam[1], f.spot[2] * .84f, extent,
        min(1f, f.opacity[2] * 5.44f) * f.opacity[3] * (rise / extent))
    }
    paint.shader = null
  }

  private fun grid(canvas: Canvas, f: VoiceGlowFrame) {
    val pitch = max(f.fringe[3], max(f.host[0], f.depth) / 512f)
    paint.xfermode = cut
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = pitch * .23f
    paint.alpha = 210
    curve.rewind()
    var x = (f.host[0] % pitch) * .5f
    while (x < f.host[0]) {
      curve.moveTo(x, f.host[1])
      curve.lineTo(x, f.host[1]-f.depth)
      x += pitch
    }
    var y = f.host[1]
    while (y > f.host[1]-f.depth) {
      curve.moveTo(0f, y)
      curve.lineTo(f.host[0], y)
      y -= pitch
    }
    canvas.drawPath(curve, paint)
    paint.xfermode = null
  }

  private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt()
}
