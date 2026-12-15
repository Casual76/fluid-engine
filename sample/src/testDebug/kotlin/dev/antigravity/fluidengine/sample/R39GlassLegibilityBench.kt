@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * R39 · R39-E · Il banco della leggibilità del vetro (FY-82, MG-24, M-150): le misure fatte sulle catture PixelCopy del
 * vetro vero, in un posto solo, per le prove `R39…` del pacchetto.
 *
 * - [detail]: quanto **dettaglio delle lettere** passa attraverso un vetro. È lo scarto quadratico medio del passa-alto
 *   orizzontale della luma (il pixel meno la media dei vicini a ±[detailRadiusPx] sulla stessa riga): misura le lettere
 *   dentro una riga e ignora la fascia della riga intera (che varia in verticale). Diviso per lo stesso numero sul testo
 *   nudo dà la frazione che resta: 1 = si legge come senza vetro, 0 = niente lettere.
 * - [edgeProfile]: la transizione nero→bianco lungo una riga: dove passa il 10%, il 50% e il 90%. Per un gradino sfocato
 *   da una gaussiana la distanza 10–90% è 2,563 sigma: è la sfocatura **effettiva**, da confrontare con quella dichiarata
 *   dalla ricetta (`sigma = 0,57735 · raggio + 0,5` px, la conversione di `RenderEffect.createBlurEffect`). Il 50% contro
 *   la posizione vera del gradino è lo spostamento del campione.
 */
internal object R39GlassLegibilityBench {

  /** La luma sRGB (0..1) di un pixel ARGB. */
  fun luma(argb: Int): Float {
    val r = (argb shr 16 and 0xFF) / 255f
    val g = (argb shr 8 and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return 0.299f * r + 0.587f * g + 0.114f * b
  }

  /** La luminanza relativa WCAG di un pixel ARGB. */
  fun relativeLuminance(argb: Int): Float {
    fun ch(v: Int): Float {
      val c = v / 255f
      return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    return 0.2126f * ch(argb shr 16 and 0xFF) + 0.7152f * ch(argb shr 8 and 0xFF) + 0.0722f * ch(argb and 0xFF)
  }

  /** Il contrasto WCAG fra due luminanze relative. */
  fun contrast(a: Float, b: Float): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)

  /** La luma di [shot] dentro [region] (pixel della finestra), riga per riga. */
  fun lumaGrid(shot: Bitmap, region: Rect): Array<FloatArray> {
    val left = region.left.roundToInt().coerceIn(0, shot.width - 1)
    val top = region.top.roundToInt().coerceIn(0, shot.height - 1)
    val right = region.right.roundToInt().coerceIn(left + 1, shot.width)
    val bottom = region.bottom.roundToInt().coerceIn(top + 1, shot.height)
    val w = right - left
    val pixels = IntArray(w)
    return Array(bottom - top) { row ->
      shot.getPixels(pixels, 0, w, left, top + row, w, 1)
      FloatArray(w) { luma(pixels[it]) }
    }
  }

  /**
   * Il dettaglio delle lettere in [region]: RMS del passa-alto orizzontale a ±[detailRadiusPx]. Vedi la classe.
   *
   * Con [rowsAveraged] oltre 1 le righe si mediano a gruppi di tanti pixel prima del passa-alto. Serve sotto una
   * sfocatura larga: lì quello che resta è soprattutto il **gradino degli 8 bit** (la luma sfocata che sale e scende di
   * un livello su 255), un rumore che cambia da una riga all'altra, mentre una lettera sfocata è uguale per molte righe
   * di fila. La media di qualche riga (meno dell'altezza di una lettera) abbassa il primo e lascia la seconda.
   */
  fun detail(shot: Bitmap, region: Rect, detailRadiusPx: Int, rowsAveraged: Int = 1): Float {
    val grid = averageRows(lumaGrid(shot, region), rowsAveraged)
    var sum = 0.0
    var n = 0
    for (row in grid) {
      if (row.size <= 2 * detailRadiusPx + 1) continue
      // Media mobile con somma scorrevole.
      var window = 0f
      for (i in 0..2 * detailRadiusPx) window += row[i]
      val span = 2 * detailRadiusPx + 1
      for (x in detailRadiusPx until row.size - detailRadiusPx) {
        if (x > detailRadiusPx) window += row[x + detailRadiusPx] - row[x - detailRadiusPx - 1]
        val d = row[x] - window / span
        sum += (d * d).toDouble()
        n++
      }
    }
    return if (n == 0) 0f else sqrt(sum / n).toFloat()
  }

  /** Le righe di [grid] mediate a gruppi di [rows] (l'ultimo gruppo incompleto si lascia). 1 le lascia com'erano. */
  private fun averageRows(grid: Array<FloatArray>, rows: Int): Array<FloatArray> {
    if (rows <= 1 || grid.isEmpty()) return grid
    return Array(grid.size / rows) { group ->
      val width = grid[0].size
      FloatArray(width) { x ->
        var sum = 0f
        for (i in 0 until rows) sum += grid[group * rows + i][x]
        sum / rows
      }
    }
  }

  /** Le luminanze relative dei pixel di [region], ordinate. */
  fun sortedLuminances(shot: Bitmap, region: Rect): FloatArray {
    val left = region.left.roundToInt().coerceIn(0, shot.width - 1)
    val top = region.top.roundToInt().coerceIn(0, shot.height - 1)
    val right = region.right.roundToInt().coerceIn(left + 1, shot.width)
    val bottom = region.bottom.roundToInt().coerceIn(top + 1, shot.height)
    val w = right - left
    val pixels = IntArray(w * (bottom - top))
    shot.getPixels(pixels, 0, w, left, top, w, bottom - top)
    return FloatArray(pixels.size) { relativeLuminance(pixels[it]) }.also { it.sort() }
  }

  /**
   * Il contrasto di un **segno** (un glifo, il testo di una voce) col suo fondo dentro [region]: il fondo è la mediana
   * dei pixel, il segno il loro estremo più lontano (il 2° o il 98° percentile, così un pixel isolato non conta). È il
   * contrasto WCAG fra i due: 1 vuol dire che nel riquadro non c'è nessun segno.
   */
  fun markContrast(shot: Bitmap, region: Rect): Float {
    val l = sortedLuminances(shot, region)
    if (l.isEmpty()) return 1f
    val median = l[l.size / 2]
    val dark = l[(l.size * 0.02f).toInt().coerceIn(0, l.lastIndex)]
    val light = l[(l.size * 0.98f).toInt().coerceIn(0, l.lastIndex)]
    return max(contrast(dark, median), contrast(light, median))
  }

  /** La luma media di [region]. */
  fun meanLuma(shot: Bitmap, region: Rect): Float {
    val grid = lumaGrid(shot, region)
    var s = 0.0
    var n = 0
    for (row in grid) for (v in row) { s += v; n++ }
    return if (n == 0) 0f else (s / n).toFloat()
  }

  /** La transizione lungo la riga [y] fra [x0] e [x1] (pixel della finestra), media su ±[rows] righe. */
  class EdgeProfile(val x10: Float, val x50: Float, val x90: Float, val low: Float, val high: Float) {
    /** La sfocatura effettiva, come sigma di una gaussiana, in pixel. */
    val sigmaPx: Float get() = abs(x90 - x10) / 2.563f
    override fun toString(): String =
      "x10=${"%.1f".format(x10)} x50=${"%.1f".format(x50)} x90=${"%.1f".format(x90)} sigma=${"%.2f".format(sigmaPx)} " +
        "nero=${"%.3f".format(low)} bianco=${"%.3f".format(high)}"
  }

  fun edgeProfile(shot: Bitmap, y: Int, x0: Int, x1: Int, rows: Int = 3): EdgeProfile {
    val w = x1 - x0
    val profile = FloatArray(w)
    val pixels = IntArray(w)
    var count = 0
    for (yy in y - rows..y + rows) {
      shot.getPixels(pixels, 0, w, x0, yy, w, 1)
      for (i in 0 until w) profile[i] += luma(pixels[i])
      count++
    }
    for (i in 0 until w) profile[i] /= count
    // I piani: la media del primo e dell'ultimo decimo.
    val tenth = max(2, w / 10)
    val low = profile.take(tenth).average().toFloat()
    val high = profile.takeLast(tenth).average().toFloat()
    fun crossing(fraction: Float): Float {
      val level = low + (high - low) * fraction
      for (i in 1 until w) {
        val a = profile[i - 1]
        val b = profile[i]
        if ((a - level) * (b - level) <= 0f && a != b) return x0 + i - 1 + (level - a) / (b - a)
      }
      return Float.NaN
    }
    return EdgeProfile(crossing(0.1f), crossing(0.5f), crossing(0.9f), low, high)
  }

  /** La sigma che `RenderEffect.createBlurEffect(raggio)` usa per un raggio in pixel (`Blur::convertRadiusToSigma`). */
  fun sigmaForRadiusPx(radiusPx: Float): Float = if (radiusPx > 0f) 0.57735f * radiusPx + 0.5f else 0f

  /** PixelCopy della finestra; in [out] col nome [name], se dato. */
  fun capture(window: android.view.Window, out: File? = null, name: String? = null): Bitmap {
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    if (out != null && name != null) {
      out.mkdirs()
      File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return bitmap
  }

  /** La miniatura della sonda, resa come la rende il lettore della finestra (come in `F7p33d2MenuNearBarTest`). */
  fun renderThumbnail(layer: GraphicsLayer): ByteArray? {
    val side = 64
    val node = RenderNode("sonda").apply { setPosition(0, 0, side, side) }
    val canvas = node.beginRecording()
    try {
      CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas),
        Size(side.toFloat(), side.toFloat())) { drawLayer(layer) }
    } finally {
      node.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    val hardware = render.invoke(null, node, side, side) as? Bitmap ?: return null
    val bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    val pixels = IntArray(side * side)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    return ByteArray(side * side * 4).also { rgba ->
      for (i in pixels.indices) {
        val c = pixels[i]
        rgba[i * 4] = (c shr 16).toByte()
        rgba[i * 4 + 1] = (c shr 8).toByte()
        rgba[i * 4 + 2] = c.toByte()
        rgba[i * 4 + 3] = (c ushr 24).toByte()
      }
    }
  }
}
