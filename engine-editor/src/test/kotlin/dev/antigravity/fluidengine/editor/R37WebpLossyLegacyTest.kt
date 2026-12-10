package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-111 · Sotto Android 11 non c'e' `WEBP_LOSSY`: l'unico codificatore WebP e' il vecchio `WEBP`. Il ripiego di
 * `Format.webp(quality)` e' quello, con la qualita' tenuta sotto il 100: a 100 il vecchio `WEBP` scrive **senza perdita**
 * (come `WebpLossless` sotto Android 11), che e' proprio il file pesante che `webp()` serve a evitare.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], shadows = [RecordingCompressBitmap::class])
class R37WebpLossyLegacyTest {

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
  private val dir = File(context.cacheDir, "r37-webp-old").apply { mkdirs() }

  @Before fun start() = RecordingCompressBitmap.clearCalls()

  @After fun clean() {
    dir.deleteRecursively()
    RecordingCompressBitmap.clearCalls()
  }

  private fun photo(w: Int = 192, h: Int = 144): Bitmap {
    val rnd = Random(7)
    val pixels = IntArray(w * h) { i ->
      val x = i % w
      val y = i / w
      fun ch(base: Int) = (base + rnd.nextInt(25) - 12).coerceIn(0, 255)
      0xFF000000.toInt() or (ch(x * 255 / w) shl 16) or (ch(y * 255 / h) shl 8) or ch((x + y) * 255 / (w + h))
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
  }

  private fun export(format: FluidImageExport.Format, name: String): File {
    val out = File(dir, name)
    runBlocking { FluidImageExport.export(context, FluidEditorSource.bitmap(photo()), FluidImageEdit.Original, out, format) }
    return out
  }

  @Suppress("DEPRECATION")
  @Test fun `sotto Android 11 il ripiego e il vecchio WEBP e il tipo e image webp`() {
    val f = FluidImageExport.Format.webp(80)
    assertEquals(Bitmap.CompressFormat.WEBP, f.compress)
    assertEquals(80, f.quality)
    assertEquals("image/webp", f.mimeType)
  }

  @Suppress("DEPRECATION")
  @Test fun `sotto Android 11 la qualita arriva al compressore`() {
    export(FluidImageExport.Format.webp(55), "q55.webp")
    assertEquals(listOf(Bitmap.CompressFormat.WEBP to 55), RecordingCompressBitmap.calls.toList())
  }

  @Test fun `sotto Android 11 il vecchio WEBP a 100 scrive senza perdita, e webp a 100 no`() {
    // Il perche' del tetto: il vecchio `WEBP` a 100 e' senza perdita ...
    val old = File(dir, "vecchio100.webp")
    @Suppress("DEPRECATION")
    old.outputStream().use { photo().compress(Bitmap.CompressFormat.WEBP, 100, it) }
    assertTrue("il vecchio WEBP a 100: senza perdita (`VP8L`): ${WebpChunks.of(old)}", WebpChunks.isLossless(old))
    // ... e `webp(100)` resta con perdita.
    val file = export(FluidImageExport.Format.webp(100), "webp100.webp")
    assertTrue("webp(100) sotto Android 11: con perdita (`VP8 `): ${WebpChunks.of(file)}", WebpChunks.isLossy(file))
  }

  @Test fun `sotto Android 11 il WebP con perdita pesa meno del senza perdita`() {
    val lossless = export(FluidImageExport.Format.WebpLossless, "a.webp").length()
    val lossy = export(FluidImageExport.Format.webp(85), "b.webp").length()
    assertTrue("con perdita ($lossy) meno del senza ($lossless)", lossy < lossless)
  }
}
