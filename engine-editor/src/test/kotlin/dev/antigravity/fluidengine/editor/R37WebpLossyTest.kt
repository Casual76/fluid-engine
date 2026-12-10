package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-111 · WebP **con perdita** in uscita: `Format.webp(quality)`. «Modifica» su un WebP con perdita usciva senza
 * perdita (`Format.WebpLossless`) e il file pesava molto di piu'. Qui (Android 15): la qualita' arriva al compressore, il
 * tipo e' `image/webp`, il file e' davvero con perdita (il blocco `VP8 `, non `VP8L`) e pesa meno di quello senza perdita.
 * Sotto Android 11: [R37WebpLossyLegacyTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], shadows = [RecordingCompressBitmap::class])
class R37WebpLossyTest {

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
  private val dir = File(context.cacheDir, "r37-webp").apply { mkdirs() }

  @Before fun start() = RecordingCompressBitmap.clearCalls()

  @After fun clean() {
    dir.deleteRecursively()
    RecordingCompressBitmap.clearCalls()
  }

  /** Una foto di prova con un po' di grana, come una foto vera: senza perdita pesa molto, con perdita poco. */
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

  private fun export(format: FluidImageExport.Format, name: String, source: FluidEditorSource = FluidEditorSource.bitmap(photo())): Pair<File, FluidImageExport.Result> {
    val out = File(dir, name)
    val result = runBlocking { FluidImageExport.export(context, source, FluidImageEdit.Original, out, format) }
    return out to result
  }

  @Test fun `Format webp porta la qualita e il tipo giusti`() {
    val f = FluidImageExport.Format.webp(80)
    assertEquals(80, f.quality)
    assertEquals("image/webp", f.mimeType)
    assertEquals("con perdita, da Android 11", Bitmap.CompressFormat.WEBP_LOSSY, f.compress)
  }

  @Test fun `Format webp senza qualita ha un valore di serie come il JPEG, 90`() {
    // Revisione R37: `jpeg(quality = 95)` aveva il suo valore e `webp(quality)` no.
    val f = FluidImageExport.Format.webp()
    assertEquals(90, f.quality)
    assertEquals("image/webp", f.mimeType)
    assertEquals(Bitmap.CompressFormat.WEBP_LOSSY, f.compress)
    assertEquals(FluidImageExport.Format.webp(90).quality, f.quality)
    // E' con perdita: non coincide con WebpLossless (qualita' 100).
    assertFalse(f.compress == FluidImageExport.Format.WebpLossless.compress)
  }

  @Test fun `il valore di serie del WebP arriva al compressore`() {
    export(FluidImageExport.Format.webp(), "serie.webp")
    assertEquals(listOf(Bitmap.CompressFormat.WEBP_LOSSY to 90), RecordingCompressBitmap.calls.toList())
  }

  @Test fun `la qualita fuori misura si porta dentro 1 e 100 come per il JPEG`() {
    assertEquals(1, FluidImageExport.Format.webp(0).quality)
    assertEquals(1, FluidImageExport.Format.webp(-40).quality)
    assertEquals(100, FluidImageExport.Format.webp(101).quality)
    assertEquals(FluidImageExport.Format.jpeg(500).quality, FluidImageExport.Format.webp(500).quality)
  }

  @Test fun `WebpLossless resta senza perdita`() {
    val f = FluidImageExport.Format.WebpLossless
    assertEquals(Bitmap.CompressFormat.WEBP_LOSSLESS, f.compress)
    assertEquals(100, f.quality)
    assertEquals("image/webp", f.mimeType)
  }

  @Test fun `la qualita arriva al compressore`() {
    export(FluidImageExport.Format.webp(37), "q37.webp")
    assertEquals(listOf(Bitmap.CompressFormat.WEBP_LOSSY to 37), RecordingCompressBitmap.calls.toList())
    RecordingCompressBitmap.clearCalls()
    export(FluidImageExport.Format.webp(91), "q91.webp")
    assertEquals(listOf(Bitmap.CompressFormat.WEBP_LOSSY to 91), RecordingCompressBitmap.calls.toList())
  }

  @Test fun `il file e un WebP con perdita e il risultato dice image webp`() {
    val (file, result) = export(FluidImageExport.Format.webp(80), "lossy.webp")
    assertEquals("image/webp", result.mimeType)
    assertTrue("i pixel sono nel blocco `VP8 `, con perdita: ${WebpChunks.of(file)}", WebpChunks.isLossy(file))
    assertEquals(file.length(), result.bytes)
    val back = BitmapFactory.decodeFile(file.absolutePath)
    assertEquals(192, back.width)
    assertEquals(144, back.height)
  }

  @Test fun `WebpLossless scrive senza perdita`() {
    val (file, result) = export(FluidImageExport.Format.WebpLossless, "lossless.webp")
    assertEquals("image/webp", result.mimeType)
    assertTrue("i pixel sono nel blocco `VP8L`, senza perdita: ${WebpChunks.of(file)}", WebpChunks.isLossless(file))
  }

  @Test fun `con perdita pesa meno e piu qualita pesa di piu`() {
    val lossless = export(FluidImageExport.Format.WebpLossless, "a.webp").first.length()
    val q90 = export(FluidImageExport.Format.webp(90), "b.webp").first.length()
    val q20 = export(FluidImageExport.Format.webp(20), "c.webp").first.length()
    assertTrue("q90 ($q90) pesa meno del senza perdita ($lossless)", q90 < lossless)
    assertTrue("q20 ($q20) pesa meno di q90 ($q90): la qualita' conta", q20 < q90)
  }

  @Test fun `Modifica su un WebP con perdita esce piu leggera col WebP con perdita`() {
    // Il caso di Pampa Archive: la foto di partenza e' un WebP con perdita.
    val src = File(dir, "partenza.webp")
    src.outputStream().use { photo().compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }
    RecordingCompressBitmap.clearCalls()
    val source = FluidEditorSource.uri(Uri.fromFile(src))
    val before = src.readBytes()
    val lossy = export(FluidImageExport.Format.webp(80), "uscita-lossy.webp", source)
    val lossless = export(FluidImageExport.Format.WebpLossless, "uscita-lossless.webp", source)
    assertTrue("la copia con perdita (${lossy.first.length()}) pesa meno di quella senza (${lossless.first.length()})",
      lossy.first.length() < lossless.first.length())
    assertEquals("image/webp", lossy.second.mimeType)
    assertTrue("l'originale non si tocca", before.contentEquals(src.readBytes()))
  }

  @Test fun `dallo stato dell'editor il formato webp arriva fino al file`() = runBlocking {
    val state = FluidImageEditorState(FluidEditorSource.bitmap(photo()), FluidImageEdit.Original, FluidImageEdit.Original, context)
    val out = File(dir, "stato.webp")
    val result = state.export(out, FluidImageExport.Format.webp(65))
    assertEquals("image/webp", result.mimeType)
    assertTrue("con perdita: ${WebpChunks.of(out)}", WebpChunks.isLossy(out))
    assertFalse(RecordingCompressBitmap.calls.isEmpty())
    assertEquals(Bitmap.CompressFormat.WEBP_LOSSY to 65, RecordingCompressBitmap.calls.last())
  }
}
