package dev.antigravity.fluidengine.viewer.graphics

import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * F8.38 · La famiglia `graphics` decodifica HEIF, AVIF e DNG con Android **dalla sorgente**, senza riaprire il suo
 * descrittore da `/proc/self/fd/N`. Qui la sorgente è scritta a mano e le copie sono spente
 * (`sourceMaxCopyBytes = 0`, come la cassaforte di un archivio): il visore di serie non può copiare e tocca alla famiglia.
 * Sulla JVM di Windows `/proc` non c'è: la strada di prima falliva qui come su un descrittore proxy che Android non riapre
 * (rossa sul codice di prima, 30/11). Su Android 9 la decodifica passa da `BitmapFactory` sul flusso, che Robolectric sa
 * fare; la strada di Android 10+ e i proxy veri sono in `GraphicsDeviceTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28])
class F8p38GraphicsSourceTest {
  private val context get() = RuntimeEnvironment.getApplication()

  private fun png(width: Int, height: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.rgb(22, 53, 72))
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  private class HandMade(override val name: String, override val mimeType: String, private val bytes: ByteArray, dir: File) : FluidViewerSource {
    private val backing = File(dir, "dietro-$name").apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    override val sizeBytes: Long get() = bytes.size.toLong()
    override suspend fun open(): InputStream = ByteArrayInputStream(bytes)
    override suspend fun seekable(): ParcelFileDescriptor = ParcelFileDescriptor.open(backing, ParcelFileDescriptor.MODE_READ_ONLY)
    override fun close() { backing.delete() }
  }

  @Test
  fun `heif is decoded by the family from a hand-made source with copies off`() = runBlocking {
    // Un PNG col nome e il tipo di un HEIC: `ImageDecoder` guarda i byte, la famiglia guarda il tipo.
    val source = HandMade("studio.heic", "image/heic", png(320, 200), File(context.cacheDir, "f838"))
    FluidViewerRegistry.open(context, source, FluidViewerOptions(sourceMaxCopyBytes = 0)).use { document ->
      assertNull("${document.failure}", document.failure)
      assertTrue("${document.content}", document.content is FluidViewerContent.Image)
      assertEquals("graphics", document.type.family)
      assertEquals("heif", document.type.familyType)
    }
  }

  @Test
  fun `the dng thumbnail falls back on Android's decoder from the source`() = runBlocking {
    // Un «DNG» senza anteprima JPEG (sono i byte di un PNG 100 × 80): l'ultimo tentativo è la decodifica di Android.
    val source = HandMade("scatto.dng", "image/x-adobe-dng", png(100, 80), File(context.cacheDir, "f838"))
    source.use {
      val thumbnail = FluidViewerRegistry.thumbnail(context, it, 128, FluidViewerOptions(sourceMaxCopyBytes = 0))
      assertNotNull("una miniatura dalla decodifica di Android", thumbnail)
      // Non si ingrandisce, e tiene le proporzioni dei byte veri (5:4).
      assertTrue("${thumbnail!!.width} × ${thumbnail.height}", thumbnail.width in 1..128 &&
        kotlin.math.abs(thumbnail.width.toFloat() / thumbnail.height - 1.25f) < 0.05f)
    }
  }
}
