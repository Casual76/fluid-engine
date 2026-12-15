package dev.antigravity.fluidengine.sample.r39m

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

/**
 * R39 · M · Confronti di pixel per le prove del vetro (M-162, M-163): una prova con `GraphicsMode.NATIVE` copia la finestra
 * com'è disegnata adesso (`PixelCopy`, come `F8p62FileRowTest` e `F8p56FilesUiTest`: `captureToImage` aspetta un fotogramma che
 * con l'orologio fermo non arriva) e ne guarda il colore **medio** di una fascia, non un pixel solo: l'antialias e il vetro
 * non si fidano di un punto.
 */
internal object R39MCapture {
  /** La finestra com'è disegnata adesso. */
  fun window(compose: ComposeTestRule, activity: ComponentActivity): Bitmap {
    val window = activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy ha risposto $result" }
    return image
  }

  /**
   * Il fondo medio di una fascia a sinistra della riga col [tag]: 8 px larga, 4 px dentro il bordo sinistro del nodo, e alta 48 px
   * attorno alla sua metà. È dentro il gruppo e fuori dall'icona, dove si vede il fondo del gruppo (opaco o di vetro).
   */
  fun leftStrip(compose: ComposeTestRule, activity: ComponentActivity, tag: String): FloatArray {
    val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val image = window(compose, activity)
    val mid = ((bounds.top + bounds.bottom) / 2).toInt()
    val left = bounds.left.toInt()
    return mean(image, x0 = left + 4, x1 = left + 12, y0 = mid - 24, y1 = mid + 24)
  }

  /** Una lettura del vetro: quanti vetri vivi ci sono (nodi e superfici contati da `FluidGlassDiagnostics`) e il fondo della riga. */
  class Reading(val liveGlass: Int, val strip: FloatArray?)

  /** Quanti vetri vivi ci sono adesso. */
  fun liveGlass(): Int = FluidGlassDiagnostics.liveNodes.values.sum() + FluidGlassDiagnostics.liveSurfaces.values.sum()

  /** Legge il vetro adesso; se la copia della finestra non riesce il fondo resta nullo e conta solo il numero dei vetri. */
  fun read(compose: ComposeTestRule, activity: ComponentActivity, tag: String): Reading =
    Reading(liveGlass(), runCatching { leftStrip(compose, activity, tag) }.getOrNull())

  /**
   * Il vetro si è acceso: o ci sono più vetri vivi di prima, o il fondo del gruppo è cambiato (da `surfaceContainerLow` opaco a
   * trasparente sul fondale). Una delle due prove basta: tutte e due dicono che `glass = true` è arrivato fino a `FluidListGroup`.
   */
  fun assertGlassTurnedOn(what: String, off: Reading, on: Reading) {
    val gap = if (off.strip != null && on.strip != null) distance(off.strip, on.strip) else 0f
    println(
      "R39 $what · vetri vivi ${off.liveGlass} → ${on.liveGlass} · fondo opaco ${off.strip?.let(::show)} · acceso ${on.strip?.let(::show)} · distanza $gap",
    )
    assertTrue(
      "$what: con glass = true niente vetro in più (vetri vivi ${off.liveGlass} → ${on.liveGlass}, distanza dei colori $gap)",
      on.liveGlass > off.liveGlass || gap > 0.02f,
    )
  }

  /** Il colore medio (ARGB, in float 0..1) della fascia `[x0, x1) × [y0, y1)` dell'immagine, in pixel. */
  fun mean(image: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): FloatArray {
    val sum = FloatArray(4)
    var count = 0
    for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(image.height)) {
      for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(image.width)) {
        val c = image.getPixel(x, y)
        sum[0] += android.graphics.Color.alpha(c) / 255f
        sum[1] += android.graphics.Color.red(c) / 255f
        sum[2] += android.graphics.Color.green(c) / 255f
        sum[3] += android.graphics.Color.blue(c) / 255f
        count++
      }
    }
    check(count > 0) { "fascia vuota $x0..$x1 × $y0..$y1 su ${image.width}×${image.height}" }
    return FloatArray(4) { sum[it] / count }
  }

  /** Quanto due colori medi sono lontani: la somma delle differenze di rosso, verde e blu, da 0 a 3. */
  fun distance(a: FloatArray, b: FloatArray): Float = abs(a[1] - b[1]) + abs(a[2] - b[2]) + abs(a[3] - b[3])

  fun show(c: FloatArray): String = "a=%.3f r=%.3f g=%.3f b=%.3f".format(c[0], c[1], c[2], c[3])
}
