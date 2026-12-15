package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import java.time.Duration
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.robolectric.Shadows.shadowOf

/**
 * R39 · Gli aiuti comuni delle prove a pixel del pacchetto R39-B (titolo e barra): la copia della finestra (come le prove di
 * F8.93), il fotogramma nell'ordine del dispositivo e l'inchiostro di una scritta in un riquadro.
 */
internal object R39Pixels {
  /** Quanto deve staccare dal fondo un pixel per essere inchiostro (luminosità 0..255). */
  const val InkStep = 90

  fun luminance(color: Int): Int = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000

  /** L'inchiostro in un riquadro: i bordi, quanti pixel. */
  class Ink(val left: Int, val right: Int, val top: Int, val bottom: Int, val count: Int) {
    override fun toString() = "($left..$right, $top..$bottom) n=$count"
  }

  /** [exclude]: riquadri da saltare dentro [band] (un tasto che sta nello stesso riquadro, per esempio). */
  fun ink(
    image: Bitmap,
    band: android.graphics.Rect,
    background: Int,
    dark: Boolean = false,
    step: Int = InkStep,
    exclude: List<android.graphics.Rect> = emptyList(),
  ): Ink? {
    val w = band.width()
    val h = band.height()
    if (w <= 0 || h <= 0) return null
    val px = IntArray(w * h)
    image.getPixels(px, 0, w, band.left, band.top, w, h)
    var l = Int.MAX_VALUE
    var r = -1
    var t = Int.MAX_VALUE
    var b = -1
    var count = 0
    for (y in 0 until h) for (x in 0 until w) {
      if (exclude.any { it.contains(band.left + x, band.top + y) }) continue
      val lum = luminance(px[y * w + x])
      val d = if (dark) lum - background else background - lum
      if (d > step) {
        count++
        l = min(l, x)
        r = max(r, x)
        t = min(t, y)
        b = max(b, y)
      }
    }
    return if (count == 0) null else Ink(band.left + l, band.left + r, band.top + t, band.top + b, count)
  }

  /** La mediana della luminosità delle due righe in cima a [band]. */
  fun background(image: Bitmap, band: android.graphics.Rect): Int {
    val w = band.width()
    val values = listOf(band.top, band.top + 1).filter { it in band.top until band.bottom }.flatMap { y ->
      val px = IntArray(w)
      image.getPixels(px, 0, w, band.left, y, w, 1)
      px.map(::luminance)
    }.sorted()
    return values[values.size / 2]
  }

  /** La finestra disegnata adesso: il disegno fa prima il layout che manca, nella stessa passata. */
  fun copyWindow(activity: ComponentActivity): Bitmap? = runCatching {
    val window = activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    image.takeIf { result == PixelCopy.SUCCESS }
  }.getOrNull()

  /** A riposo: il looper gira fra un fotogramma e l'altro. */
  fun settle(compose: AndroidComposeTestRule<*, *>, ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Il pannello che scorre attorno a [node]: il primo antenato con lo scorrimento (la lista della `FluidScreen`). */
  fun scrollPane(node: SemanticsNode): Rect? {
    var current: SemanticsNode? = node.parent
    while (current != null) {
      if (current.config.contains(SemanticsActions.ScrollBy) && current.config.contains(SemanticsActions.ScrollToIndex)) {
        return current.boundsInRoot
      }
      current = current.parent
    }
    return null
  }

  fun rect(left: Float, top: Float, right: Float, bottom: Float, image: Bitmap): android.graphics.Rect {
    val l = left.roundToInt().coerceIn(0, image.width)
    val r = right.roundToInt().coerceIn(l, image.width)
    val t = top.roundToInt().coerceIn(0, image.height)
    val b = bottom.roundToInt().coerceIn(t, image.height)
    return android.graphics.Rect(l, t, r, b)
  }
}
