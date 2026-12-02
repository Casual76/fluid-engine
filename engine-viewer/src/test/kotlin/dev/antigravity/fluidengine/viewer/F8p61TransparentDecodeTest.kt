package dev.antigravity.fluidengine.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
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
import java.io.InputStream

/**
 * F8.61 · E-46 di Pampa Archive, il decodificatore: `immagini/png-trasparente.png` del corpus (PNG RGBA) è trasparente,
 * una foto JPEG no, e il contenuto del visore porta il segno al telaio, che mette dietro la scacchiera chiara
 * ([F8p61TransparentImageTest]). Su Android 9 con una sorgente scritta a mano la decodifica passa da `BitmapFactory`
 * sul flusso, che sulla JVM legge i byte veri (come `F8p38DecodeFromSourceTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28])
class F8p61TransparentDecodeTest {
  @Before fun start() {
    FluidGlassResources.get(RuntimeEnvironment.getApplication())
  }

  private fun corpus(name: String): ByteArray =
    checkNotNull(javaClass.classLoader?.getResourceAsStream("corpus/$name")) { "manca corpus/$name" }.use { it.readBytes() }

  /** Una sorgente scritta a mano: né un `Uri` né un file dell'app. */
  private class Bytes(override val name: String, private val bytes: ByteArray) : FluidViewerSource {
    override val mimeType = if (name.endsWith(".png")) "image/png" else "image/jpeg"
    private val backing = File.createTempFile("f8p61", ".bin").apply { writeBytes(bytes); deleteOnExit() }
    override suspend fun open(): InputStream = ByteArrayInputStream(bytes)
    override suspend fun seekable(): ParcelFileDescriptor = ParcelFileDescriptor.open(backing, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  @Test
  fun `the decoder says a transparent png is transparent and a jpeg is not`() = runBlocking {
    val context = RuntimeEnvironment.getApplication()
    val png = FluidDecodedImage.decode(context, Bytes("png-trasparente.png", corpus("png-trasparente.png")), animate = false)
    assertTrue("il PNG RGBA del corpus ha il canale alfa", png.transparent)
    assertTrue("e il contenuto lo porta al telaio", png.content("png-trasparente.png").transparent)
    val opaque = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 120, 40)) }
    val jpeg = ByteArrayOutputStream().also { opaque.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    val photo = FluidDecodedImage.decode(context, Bytes("foto.jpg", jpeg), animate = false)
    assertFalse("una foto JPEG non ha la scacchiera", photo.transparent)
  }
}
