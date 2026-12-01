package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * F8.38 · `FluidDecodedImage.decode(context, source)`: la decodifica di Android da una sorgente del registro **senza
 * riaprire il descrittore per percorso** (`/proc/self/fd/N`), e i tasselli dello zoom che riaprono l'originale dalla
 * sorgente. Prima `engine-viewer-graphics` decodificava da `File("/proc/self/fd/N")` e chiudeva il descrittore: allo zoom i
 * tasselli riaprivano quel numero già chiuso (niente tasselli, o i byte di un altro file che l'aveva preso).
 *
 * Sulla JVM le prove stanno su Android 9 e 8.1, dove la decodifica passa da `BitmapFactory` sul flusso: l'`ImageDecoder`
 * di Robolectric non legge da un descrittore con la firma nativa di Android 12 e oltre. La strada di Android 10+
 * (`ImageDecoder` su un `AssetFileDescriptor` della sorgente) la provano gli emulatori, coi proxy veri
 * (`F8p38ProxyDeviceTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p38DecodeFromSourceTest {
  private val context: Context = RuntimeEnvironment.getApplication()
  private lateinit var png: ByteArray
  private lateinit var dir: File

  @Before fun setUp() {
    dir = File(context.cacheDir, "f838").apply { mkdirs() }
    val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
    for (y in 0 until 300) for (x in 0 until 400) bitmap.setPixel(x, y, Color.rgb(x % 256, y % 256, (x + y) % 256))
    png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  @After fun clean() {
    dir.deleteRecursively()
  }

  /** Una sorgente scritta a mano (come quella di un archivio): né un `Uri` né un file dell'app. */
  private inner class HandMade : FluidViewerSource {
    override val name = "foto.png"
    override val mimeType = "image/png"
    var seekables = 0
    var streams = 0
    private val backing = File(dir, "dietro.bin").apply { writeBytes(png) }

    override suspend fun open(): InputStream {
      streams++
      return ByteArrayInputStream(png)
    }

    override suspend fun seekable(): ParcelFileDescriptor {
      seekables++
      return ParcelFileDescriptor.open(backing, ParcelFileDescriptor.MODE_READ_ONLY)
    }
  }

  private fun ParcelFileDescriptor.bytes(): ByteArray = use { FileInputStream(it.fileDescriptor).readBytes() }

  @Test
  @Config(sdk = [28])
  fun `a hand-made source decodes and its tiles reopen the same bytes from the source`() = runBlocking {
    val source = HandMade()
    val image = FluidDecodedImage.decode(context, source, maxPixels = 30_000, animate = false)
    assertTrue("ridotta sotto il tetto: ${image.width} × ${image.height}", image.width < 400 && image.width * image.height <= 30_000)
    assertEquals(400, image.sourceWidth)
    assertEquals(300, image.sourceHeight)
    val before = source.seekables
    // Allo zoom il tassello riapre l'originale: dalla sorgente, a ogni volta, e sono i suoi byte.
    val region = image.openRegionForTest()
    assertNotNull("la foto ridotta ha i tasselli", region)
    assertArrayEquals(png, region!!.bytes())
    assertEquals("il tassello chiede un descrittore nuovo alla sorgente", before + 1, source.seekables)
    assertArrayEquals(png, image.openRegionForTest()!!.bytes())
    assertEquals(before + 2, source.seekables)
  }

  @Test
  @Config(sdk = [28])
  fun `on Android 9 a hand-made source decodes from its stream, never from a descriptor`() = runBlocking {
    val source = HandMade()
    val image = FluidDecodedImage.decode(context, source, maxPixels = 30_000, animate = false)
    assertTrue(image.width < 400)
    assertEquals(400, image.sourceWidth)
    assertEquals("su Android 9 nessun descrittore per decodificare", 0, source.seekables)
    assertTrue(source.streams >= 2)
    assertArrayEquals(png, image.openRegionForTest()!!.bytes())
    assertEquals("il descrittore lo chiede solo il tassello", 1, source.seekables)
  }

  @Test
  @Config(sdk = [27])
  fun `an app Uri and an app file keep their own routes`() = runBlocking {
    val file = File(dir, "foto.png").apply { writeBytes(png) }
    val fromUri = FluidDecodedImage.decode(context, FluidViewerSource.of(context, Uri.fromFile(file), "foto.png", "image/png"),
      maxPixels = 30_000, animate = false)
    assertArrayEquals(png, fromUri.openRegionForTest()!!.bytes())
    val fromFile = FluidDecodedImage.decode(context, FluidViewerSource.of(file), maxPixels = 30_000, animate = false)
    assertArrayEquals(png, fromFile.openRegionForTest()!!.bytes())
  }
}
