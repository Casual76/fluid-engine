package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * R38 · P-34 · Livello di lavoro della maschera di selezione nell'editor:
 * rasterizzazione del pennello (aggiungi/togli), inverti, cancella, cronologia annulla/ripristina con
 * snapshot compatti in RLE (sicuro anche su telefoni da 3–4 GB) e bitmap di sovrapposizione colorata.
 */
internal class EditorSelectionLayer {
  private class Snapshot(
    val width: Int,
    val height: Int,
    val rle: ByteArray,
    val points: List<FluidSubjectPoint>,
    val origin: String,
    val hasAuto: Boolean,
    val hasBrush: Boolean,
  )

  private var width: Int = 0
  private var height: Int = 0
  private var buffer: ByteArray = ByteArray(0)
  private var points: List<FluidSubjectPoint> = emptyList()
  private var hasAuto: Boolean = false
  private var hasBrush: Boolean = false

  private val undoStack = ArrayDeque<Snapshot>()
  private val redoStack = ArrayDeque<Snapshot>()
  private var strokeStartSnapshot: Snapshot? = null
  private var strokeDirty: Boolean = false
  private var lastStrokeX: Float = Float.NaN
  private var lastStrokeY: Float = Float.NaN

  private var cachedOverlayVersion: Int = -1
  private var cachedOverlayTint: Int = 0
  private var cachedOverlay: Bitmap? = null
  private var cachedOverlayPixels: IntArray? = null

  var version: Int = 0
    private set

  val canUndo: Boolean get() = undoStack.isNotEmpty()
  val canRedo: Boolean get() = redoStack.isNotEmpty()
  val subjectPoints: List<FluidSubjectPoint> get() = points

  val origin: String
    get() = when {
      hasAuto && hasBrush -> FluidSelectionOrigin.Mixed
      hasAuto -> FluidSelectionOrigin.Auto
      else -> FluidSelectionOrigin.Brush
    }

  val hasSelection: Boolean
    get() {
      for (b in buffer) if ((b.toInt() and 0xFF) >= FluidSelectionMask.Threshold) return true
      return false
    }

  /** Assicura che il buffer di lavoro corrisponda alle proporzioni della foto mostrata (lato lungo ≤ 1024). */
  fun ensureSize(displayWidth: Int, displayHeight: Int) {
    if (displayWidth <= 0 || displayHeight <= 0) return
    val scale = min(1f, MaxWorkingSide.toFloat() / max(displayWidth, displayHeight))
    val w = max(1, (displayWidth * scale).roundToInt())
    val h = max(1, (displayHeight * scale).roundToInt())
    if (w == width && h == height && buffer.size == w * h) return
    if (width > 0 && height > 0 && buffer.size == width * height && hasSelection) {
      val resized = FluidSelectionMask.fromAlpha(width, height, buffer).resized(w, h)
      buffer = resized.copyValues()
    } else {
      buffer = ByteArray(w * h)
    }
    width = w
    height = h
    releaseOverlayBitmap()
  }

  /** Maschera corrente (immutabile), o `null` se il buffer non è inizializzato o è vuoto. */
  fun currentMaskOrNull(): FluidSelectionMask? {
    if (width <= 0 || height <= 0 || buffer.isEmpty() || !hasSelection) return null
    return FluidSelectionMask.fromAlpha(width, height, buffer)
  }

  /** Maschera corrente (anche vuota) pronta per l'esportazione. */
  fun currentMaskForExport(displayWidth: Int, displayHeight: Int): FluidSelectionMask {
    ensureSize(displayWidth, displayHeight)
    return FluidSelectionMask.fromAlpha(width, height, buffer)
  }

  /** Inizia un tratto manuale col pennello a coordinate normalizzate `(nx, ny)` in `0..1`. */
  fun beginStroke(displayWidth: Int, displayHeight: Int, nx: Float, ny: Float, add: Boolean, radiusFraction: Float) {
    ensureSize(displayWidth, displayHeight)
    if (width <= 0 || height <= 0) return
    strokeStartSnapshot = capture()
    strokeDirty = false
    val px = nx.coerceIn(0f, 1f) * (width - 1).coerceAtLeast(1)
    val py = ny.coerceIn(0f, 1f) * (height - 1).coerceAtLeast(1)
    lastStrokeX = px
    lastStrokeY = py
    val r = brushRadiusPx(radiusFraction)
    if (paintCapsule(px, py, px, py, r, if (add) 255.toByte() else 0.toByte())) {
      strokeDirty = true
      hasBrush = true
      bump()
    }
  }

  /** Continua il tratto manuale col pennello verso `(nx, ny)`. */
  fun continueStroke(nx: Float, ny: Float, add: Boolean, radiusFraction: Float) {
    if (width <= 0 || height <= 0) return
    val px = nx.coerceIn(0f, 1f) * (width - 1).coerceAtLeast(1)
    val py = ny.coerceIn(0f, 1f) * (height - 1).coerceAtLeast(1)
    val x0 = if (lastStrokeX.isNaN()) px else lastStrokeX
    val y0 = if (lastStrokeY.isNaN()) py else lastStrokeY
    lastStrokeX = px
    lastStrokeY = py
    val r = brushRadiusPx(radiusFraction)
    if (paintCapsule(x0, y0, px, py, r, if (add) 255.toByte() else 0.toByte())) {
      strokeDirty = true
      hasBrush = true
      bump()
    }
  }

  /** Chiude il tratto manuale e salva un solo passo nella cronologia. */
  fun endStroke() {
    val start = strokeStartSnapshot
    strokeStartSnapshot = null
    lastStrokeX = Float.NaN
    lastStrokeY = Float.NaN
    if (strokeDirty && start != null) {
      pushUndo(start)
      if (cachedOverlayVersion == version) cachedOverlayVersion = version + 1
      version++
    }
    strokeDirty = false
  }

  /** Applica una spezzata completa di punti normalizzati `(0..1)` come unico passo annullabile. */
  fun paintPolyline(
    displayWidth: Int,
    displayHeight: Int,
    strokePoints: List<Pair<Float, Float>>,
    add: Boolean,
    radiusFraction: Float,
  ) {
    if (strokePoints.isEmpty()) return
    ensureSize(displayWidth, displayHeight)
    if (width <= 0 || height <= 0) return
    val before = capture()
    val r = brushRadiusPx(radiusFraction)
    val value = if (add) 255.toByte() else 0.toByte()
    var changed = false
    var prevX = strokePoints.first().first.coerceIn(0f, 1f) * (width - 1).coerceAtLeast(1)
    var prevY = strokePoints.first().second.coerceIn(0f, 1f) * (height - 1).coerceAtLeast(1)
    if (paintCapsule(prevX, prevY, prevX, prevY, r, value)) changed = true
    for (i in 1 until strokePoints.size) {
      val nx = strokePoints[i].first.coerceIn(0f, 1f) * (width - 1).coerceAtLeast(1)
      val ny = strokePoints[i].second.coerceIn(0f, 1f) * (height - 1).coerceAtLeast(1)
      if (paintCapsule(prevX, prevY, nx, ny, r, value)) changed = true
      prevX = nx
      prevY = ny
    }
    if (changed) {
      hasBrush = true
      pushUndo(before)
      bump()
    }
  }

  /** Applica la maschera prodotta dal selettore automatico insieme ai tocchi usati. */
  fun applyAutoSelection(displayWidth: Int, displayHeight: Int, mask: FluidSelectionMask, newPoints: List<FluidSubjectPoint>) {
    ensureSize(displayWidth, displayHeight)
    if (width <= 0 || height <= 0) return
    val before = capture()
    val fitted = if (mask.width == width && mask.height == height) mask else mask.resized(width, height)
    buffer = fitted.copyValues()
    points = newPoints.toList()
    hasAuto = true
    hasBrush = false
    pushUndo(before)
    bump()
  }

  /** Inverte ogni pixel della maschera (`255 - v`). */
  fun invert(displayWidth: Int, displayHeight: Int) {
    ensureSize(displayWidth, displayHeight)
    if (width <= 0 || height <= 0) return
    val before = capture()
    for (i in buffer.indices) {
      buffer[i] = (255 - (buffer[i].toInt() and 0xFF)).toByte()
    }
    pushUndo(before)
    bump()
  }

  /** Svuota maschera e tocchi automatici (passo annullabile se c'era qualcosa). */
  fun clear() {
    if (buffer.isEmpty() || (!hasSelection && points.isEmpty())) return
    val before = capture()
    buffer.fill(0)
    points = emptyList()
    hasAuto = false
    hasBrush = false
    pushUndo(before)
    releaseOverlayBitmap()
    bump()
  }

  /** Ripulisce tutto al cambio geometria della foto (evita disallineamenti con la vecchia maschera). */
  fun resetForGeometryChange() {
    if (width == 0 && height == 0 && buffer.isEmpty() && points.isEmpty()) return
    buffer = ByteArray(0)
    width = 0
    height = 0
    points = emptyList()
    hasAuto = false
    hasBrush = false
    undoStack.clear()
    redoStack.clear()
    releaseOverlayBitmap()
    bump()
  }

  fun undo() {
    val prev = undoStack.removeLastOrNull() ?: return
    redoStack.addLast(capture())
    restore(prev)
    bump()
  }

  fun redo() {
    val next = redoStack.removeLastOrNull() ?: return
    undoStack.addLast(capture())
    restore(next)
    bump()
  }

  /** Bitmap traslucida per il disegno sopra la foto in `EditorPhoto`, rigenerata solo se `version` o tinta cambiano. */
  fun overlayBitmap(tintRgb: Int, overlayAlpha: Float = 0.42f): Bitmap? {
    if (width <= 0 || height <= 0 || buffer.isEmpty() || !hasSelection) return null
    val rgb = tintRgb and 0x00FFFFFF
    if (cachedOverlay != null && !cachedOverlay!!.isRecycled && cachedOverlayVersion == version && cachedOverlayTint == rgb) {
      return cachedOverlay
    }
    val count = width * height
    val bmp = cachedOverlay?.takeIf { !it.isRecycled && it.width == width && it.height == height }
      ?: run {
        cachedOverlay?.let { if (!it.isRecycled) it.recycle() }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      }
    val px = cachedOverlayPixels?.takeIf { it.size == count }
      ?: IntArray(count).also { cachedOverlayPixels = it }
    val aScale = overlayAlpha.coerceIn(0f, 1f)
    for (i in 0 until count) {
      val v = buffer[i].toInt() and 0xFF
      px[i] = if (v > 0) {
        val a = (v * aScale).roundToInt().coerceIn(0, 255)
        (a shl 24) or rgb
      } else {
        0
      }
    }
    bmp.setPixels(px, 0, width, 0, 0, width, height)
    cachedOverlay = bmp
    cachedOverlayVersion = version
    cachedOverlayTint = rgb
    return bmp
  }

  private fun brushRadiusPx(radiusFraction: Float): Float {
    val clamped = radiusFraction.coerceIn(MinBrushFraction, MaxBrushFraction)
    return max(1.5f, clamped * min(width, height))
  }

  private fun paintCapsule(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float, value: Byte): Boolean {
    val minX = max(0, floor(min(x0, x1) - radius).toInt())
    val maxX = min(width - 1, ceil(max(x0, x1) + radius).toInt())
    val minY = max(0, floor(min(y0, y1) - radius).toInt())
    val maxY = min(height - 1, ceil(max(y0, y1) + radius).toInt())
    val dx = x1 - x0
    val dy = y1 - y0
    val lenSq = dx * dx + dy * dy
    val rSq = radius * radius
    var changed = false
    for (y in minY..maxY) {
      val row = y * width
      val py = y.toFloat()
      for (x in minX..maxX) {
        val px = x.toFloat()
        val t = if (lenSq <= 1e-6f) 0f else (((px - x0) * dx + (py - y0) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = x0 + t * dx
        val cy = y0 + t * dy
        val dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy)
        if (dSq <= rSq) {
          val idx = row + x
          if (buffer[idx] != value) {
            buffer[idx] = value
            changed = true
          }
        }
      }
    }
    return changed
  }

  private fun pushUndo(snapshot: Snapshot) {
    undoStack.addLast(snapshot)
    if (undoStack.size > MaxHistorySteps) undoStack.removeFirst()
    redoStack.clear()
  }

  private fun capture(): Snapshot = Snapshot(
    width = width,
    height = height,
    rle = rleEncode(buffer),
    points = points.toList(),
    origin = origin,
    hasAuto = hasAuto,
    hasBrush = hasBrush,
  )

  private fun restore(s: Snapshot) {
    val sizeChanged = s.width != width || s.height != height
    width = s.width
    height = s.height
    buffer = rleDecode(s.rle, width * height)
    points = s.points
    hasAuto = s.hasAuto
    hasBrush = s.hasBrush
    if (sizeChanged) releaseOverlayBitmap() else invalidateOverlay()
  }

  private fun releaseOverlayBitmap() {
    cachedOverlay?.let { if (!it.isRecycled) it.recycle() }
    cachedOverlay = null
    cachedOverlayPixels = null
    cachedOverlayVersion = -1
  }

  private fun invalidateOverlay() {
    cachedOverlayVersion = -1
  }

  private fun bump() {
    cachedOverlayVersion = -1
    version++
  }

  companion object {
    const val MaxWorkingSide: Int = 1024
    const val MaxHistorySteps: Int = 30
    const val MinBrushFraction: Float = 0.015f
    const val MaxBrushFraction: Float = 0.20f
    const val DefaultBrushFraction: Float = 0.06f

    /** RLE semplice a coppie `[count (1..255), value]`: comprime una maschera tipica di 20–100×. */
    private fun rleEncode(input: ByteArray): ByteArray {
      if (input.isEmpty()) return ByteArray(0)
      val out = java.io.ByteArrayOutputStream(max(64, input.size / 16))
      var i = 0
      while (i < input.size) {
        val v = input[i]
        var run = 1
        while (i + run < input.size && input[i + run] == v && run < 255) run++
        out.write(run)
        out.write(v.toInt() and 0xFF)
        i += run
      }
      return out.toByteArray()
    }

    private fun rleDecode(rle: ByteArray, expectedSize: Int): ByteArray {
      val out = ByteArray(expectedSize)
      var pos = 0
      var i = 0
      while (i + 1 < rle.size && pos < expectedSize) {
        val run = rle[i].toInt() and 0xFF
        val value = rle[i + 1]
        val end = min(expectedSize, pos + run)
        out.fill(value, pos, end)
        pos = end
        i += 2
      }
      return out
    }
  }
}
