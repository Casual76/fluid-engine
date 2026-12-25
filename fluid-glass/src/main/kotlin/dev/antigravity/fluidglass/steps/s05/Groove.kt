package dev.antigravity.fluidglass.steps.s05

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.antigravity.fluidglass.contract.Stage
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Il solco del dito: un'immagine da nero (sabbia intatta) a bianco (fondo), un pixel per dp della sabbia, che **cresce**. A ogni movimento si aggiunge
 * solo l'ultimo tratto e dove si passa due volte resta il punto piu' profondo, quindi il costo non dipende da quanto si e' disegnato.
 *
 * I tratti sono al massimo sei: al settimo il piu' vecchio si richiude ([refill]), con la sabbia che risale strato dopo strato.
 * Tutte le misure sono in dp della sabbia.
 */
internal class Groove(stage: Stage) {
  /** Un tratto: i punti dove e' passato il dito. */
  private class Stroke {
    var xy = FloatArray(128); var size = 0; var open = true
    fun add(x: Float, y: Float) { if (size * 2 == xy.size) xy = xy.copyOf(size * 4); xy[size * 2] = x; xy[size * 2 + 1] = y; size++ }
    fun x(i: Int) = xy[i * 2]; fun y(i: Int) = xy[i * 2 + 1]
  }

  private var width = 0; private var height = 0; private var scale = 1f
  private val strokes = ArrayList<Stroke>()
  private lateinit var base: Bitmap; private lateinit var pen: Canvas; private lateinit var plain: ImageBitmap
  /** Mentre un tratto si richiude si mostra una miscela, e la si alterna fra due immagini: la scheda grafica puo' star leggendo l'altra. */
  private var mix: Array<Bitmap>? = null; private var turn = 0; private var blended: ImageBitmap? = null
  private val path = Path()
  private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
  }
  private val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
  private val veil = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN) }

  /** L'immagine da dare alla sabbia. Nulla finche' non si e' disegnato niente. */
  val image: ImageBitmap? get() = if (strokes.isEmpty()) null else blended ?: plain
  val count: Int get() = strokes.size

  init { fit(stage) }

  private fun fit(stage: Stage) {
    width = stage.width.roundToInt().coerceAtLeast(1); height = stage.height.roundToInt().coerceAtLeast(1); scale = if (stage.landscape) 1.2f else 1f
    draw(blank()); mix = null; blended = null
  }

  private fun draw(on: Bitmap) { base = on; pen = Canvas(on); plain = on.asImageBitmap() }

  private fun blank(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }

  // --- disegnare

  fun begin(x: Float, y: Float) { strokes += Stroke().also { it.add(x, y) }; last(1) }

  /** Il dito e' andato in ([x], [y]). Torna quanta strada ha fatto, zero se e' troppo poca per contare. */
  fun add(x: Float, y: Float): Float {
    val s = strokes.lastOrNull()?.takeIf { it.open } ?: return 0f
    val far = hypot(x - s.x(s.size - 1), y - s.y(s.size - 1)); if (far < Grain) return 0f
    s.add(x, y); last(s.size); return far
  }

  /** Il dito si alza: l'ultimo mezzo segmento, fino a dove era. */
  fun end() {
    val s = strokes.lastOrNull()?.takeIf { it.open } ?: return
    s.open = false
    if (s.size > 1) { path.rewind(); path.moveTo((s.x(s.size - 2) + s.x(s.size - 1)) / 2f, (s.y(s.size - 2) + s.y(s.size - 1)) / 2f); path.lineTo(s.x(s.size - 1), s.y(s.size - 1)); carve(pen) }
  }

  /** Il punto del tratto che si sta facendo, [back] dp prima di ([x], [y]) lungo la strada; nullo se la strada e' piu' corta. */
  fun behind(x: Float, y: Float, back: Float): Offset? {
    val s = strokes.lastOrNull()?.takeIf { it.open } ?: return null
    var left = back; var px = x; var py = y
    for (i in s.size - 1 downTo 0) {
      val d = hypot(px - s.x(i), py - s.y(i))
      if (d >= left) return Offset(px + (s.x(i) - px) * left / d, py + (s.y(i) - py) * left / d)
      left -= d; px = s.x(i); py = s.y(i)
    }
    return null
  }

  /** Dipinge il pezzo che arriva col punto numero [n]: curve fra i punti di mezzo, come nella pagina. */
  private fun last(n: Int) { path.rewind(); strokes.last().piece(n); carve(pen) }

  private fun Stroke.piece(n: Int) {
    if (n == 1) { path.moveTo(x(0), y(0)); path.lineTo(x(0) + .1f, y(0)); return }
    val bx = x(n - 2); val by = y(n - 2)
    if (n == 2) path.moveTo(x(0), y(0)) else path.moveTo((x(n - 3) + bx) / 2f, (y(n - 3) + by) / 2f)
    if (n == 2) path.lineTo((bx + x(1)) / 2f, (by + y(1)) / 2f) else path.quadTo(bx, by, (bx + x(n - 1)) / 2f, (by + y(n - 1)) / 2f)
  }

  /** Un tratto intero. Da un altro filo si passano [path] e [brush] suoi. */
  private fun whole(s: Stroke, canvas: Canvas, path: Path = this.path, brush: Paint = this.brush) {
    path.rewind()
    if (s.size < 3) { path.moveTo(s.x(0), s.y(0)); path.lineTo(s.x(s.size - 1) + .1f, s.y(s.size - 1)) } else {
      path.moveTo(s.x(0), s.y(0)); path.lineTo((s.x(0) + s.x(1)) / 2f, (s.y(0) + s.y(1)) / 2f)
      for (i in 1 until s.size - 1) path.quadTo(s.x(i), s.y(i), (s.x(i) + s.x(i + 1)) / 2f, (s.y(i) + s.y(i + 1)) / 2f)
      if (!s.open) path.lineTo(s.x(s.size - 1), s.y(s.size - 1))
    }
    carve(canvas, path, brush)
  }

  /** Tre strati, dal bordo al fondo: larghezza in dp e tono. */
  private fun carve(canvas: Canvas, path: Path = this.path, brush: Paint = this.brush) {
    for (i in Widths.indices) { brush.strokeWidth = Widths[i] * scale; brush.color = Tones[i]; canvas.drawPath(path, brush) }
  }

  // --- richiudere

  val isCrowded: Boolean get() = strokes.size > Most

  /**
   * Richiude i tratti piu' vecchi finche' ne restano sei. I conti lunghi stanno su un altro filo; intanto si continua a disegnare.
   * [show] riceve l'immagine nuova a ogni fotogramma.
   */
  suspend fun refill(still: Boolean, show: (ImageBitmap) -> Unit) {
    while (isCrowded) {
      val old = strokes.first(); if (old.open) return
      val kept = strokes.drop(1).filter { !it.open }
      val from = base
      val (rest, leaving) = withContext(Dispatchers.Default) {
        val brush = Paint(brush); val path = Path()
        blank().also { b -> val c = Canvas(b); kept.forEach { whole(it, c, path, brush) } } to blank().also { whole(old, Canvas(it), path, brush) }
      }
      // Intanto la finestra e' cambiata, e con lei tutto quanto: si ricomincia.
      if (base !== from) continue
      draw(rest); strokes.remove(old)
      strokes.forEach { if (it !in kept) whole(it, pen) }
      if (!still) try {
        var t = 0f; var before = 0L
        while (t < RefillTime && base === rest) {
          blended = blend(leaving, 1f - t / RefillTime); image?.let(show)
          withFrameNanos { now -> if (before != 0L) t += ((now - before) / 1e9f).coerceAtMost(.05f); before = now }
        }
      } finally { blended = null }
      image?.let(show)
    }
  }

  private fun blend(leaving: Bitmap, share: Float): ImageBitmap {
    val both = mix ?: Array(2) { blank() }.also { mix = it }
    turn = 1 - turn
    val c = Canvas(both[turn]); c.drawBitmap(base, 0f, 0f, copy)
    // Piano, svelto, piano: gli strati si richiudono dal fondo.
    val s = share.coerceIn(0f, 1f); veil.alpha = (s * s * (3f - 2f * s) * 255f).roundToInt()
    c.drawBitmap(leaving, 0f, 0f, veil)
    return both[turn].asImageBitmap()
  }

  // --- la finestra che cambia

  /** Il disegno nella finestra nuova: stessa forma, stesse proporzioni, rimesso in mezzo. */
  fun resize(from: Stage, to: Stage) {
    val map = Fit(from, to); fit(to)
    for (s in strokes) { for (i in 0 until s.size) { val p = map(s.x(i), s.y(i)); s.xy[i * 2] = p.x; s.xy[i * 2 + 1] = p.y }; whole(s, pen) }
  }

  companion object {
    /** Quanti tratti restano sulla sabbia. */
    const val Most = 6
    /** I tre strati, giallo, arancio e rosso: numeri della pagina. */
    private val Widths = floatArrayOf(46f, 32f, 17f)
    private val Tones = intArrayOf(0xFF555555.toInt(), 0xFFAAAAAA.toInt(), 0xFFFFFFFF.toInt())
    /** Un movimento piu' corto di cosi', in dp, non aggiunge niente. */
    private const val Grain = 4f
    /** In quanti secondi la sabbia si richiude su un tratto. */
    private const val RefillTime = .55f
  }
}

/** Dalla finestra [from] alla [to], in dp della sabbia: piu' grande o piu' piccolo tutto insieme, e in mezzo. */
internal class Fit(from: Stage, to: Stage) {
  private val k = min(to.width / from.width, to.height / from.height)
  private val dx = (to.width - from.width * k) / 2f; private val dy = (to.height - from.height * k) / 2f
  operator fun invoke(x: Float, y: Float): Offset = Offset(x * k + dx, y * k + dy)
}
