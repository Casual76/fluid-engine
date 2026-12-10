package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import java.io.OutputStream
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowNativeBitmap
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector

/**
 * R37 · Cosa arriva davvero a `Bitmap.compress`: il formato e la qualita' di ogni chiamata, poi la codifica vera. Per le
 * prove del WebP con perdita (E-111): "la qualita' arriva al compressore". Estende l'ombra nativa, come
 * [FailingCompressBitmap].
 */
@Implements(value = Bitmap::class, minSdk = 26, isInAndroidSdk = false, callNativeMethodsByDefault = true)
class RecordingCompressBitmap : ShadowNativeBitmap() {
  @RealObject private lateinit var real: Bitmap

  @Implementation
  protected fun compress(format: Bitmap.CompressFormat, quality: Int, stream: OutputStream): Boolean {
    calls += format to quality
    return reflector(BitmapReflector::class.java, real).compress(format, quality, stream)
  }

  @ForType(Bitmap::class)
  interface BitmapReflector {
    @Direct fun compress(format: Bitmap.CompressFormat, quality: Int, stream: OutputStream): Boolean
  }

  companion object {
    /** Le chiamate a `compress` dall'ultimo [clearCalls], nell'ordine. */
    @JvmStatic val calls: MutableList<Pair<Bitmap.CompressFormat, Int>> = java.util.Collections.synchronizedList(mutableListOf())

    @JvmStatic fun clearCalls() = calls.clear()
  }
}
