package dev.antigravity.fluidengine.sample.viewer

import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.antigravity.fluidengine.viewer.FluidFileThumbnails
import dev.antigravity.fluidengine.viewer.FluidThumbnailLook
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * F8.61 · E-45 di Pampa Archive: `immagini/disegno.svgz` del corpus dell'archivio (un SVG compresso con gzip, comincia
 * con `1f 8b`) si apriva nel preset degli archivi, e in «Icone» aveva il simbolo degli archivi. La firma gzip è
 * un **involucro** (dice come è impacchettato il file, non cosa c'è dentro): quando una famiglia riconosce il file dal
 * nome o dal MIME (`svgz`, `image/svg+xml-compressed`), vince lei. Un `.gz` qualunque, e un gzip senza un nome che una
 * famiglia conosce, restano archivi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class F8p61SvgzTest {
  private val context get() = RuntimeEnvironment.getApplication()

  @Before fun clean() {
    org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.ActivityManager::class.java)).setMemoryClass(512)
    FluidFileThumbnails.clear()
  }

  @After fun restore() = FluidFileThumbnails.clear()

  private fun corpus(name: String): File {
    val bytes = checkNotNull(javaClass.classLoader?.getResourceAsStream("corpus/$name")) { "manca corpus/$name" }.use { it.readBytes() }
    return File(context.cacheDir, name).also { it.writeBytes(bytes) }
  }

  private fun header(file: File): ByteArray = file.readBytes().copyOf(minOf(4096, file.length().toInt()))

  @Test fun `an svgz goes to the SVG of graphics, by extension and by MIME`() {
    val svgz = corpus("disegno.svgz")
    val head = header(svgz)
    assertEquals("il file del corpus è un gzip", 0x1f, head[0].toInt() and 0xff)
    assertEquals(0x8b, head[1].toInt() and 0xff)
    for ((mime, name) in listOf(null to "disegno.svgz", "image/svg+xml-compressed" to "disegno", "application/gzip" to "disegno.svgz",
      "image/svg+xml-compressed" to "disegno.svgz")) {
      val type = FluidViewerType.of(mime, name, head)
      assertEquals("$mime, $name: la famiglia", "graphics", type.family)
      assertEquals("$mime, $name: il tipo", "svg", type.familyType)
    }
  }

  @Test fun `a gz stays an archive, and so does a gzip with a name nobody knows`() {
    val gz = corpus("nota.txt.gz")
    val head = header(gz)
    assertEquals("archive", FluidViewerType.of(null, "nota.txt.gz", head).family)
    assertEquals("archive", FluidViewerType.of("application/gzip", "nota.txt.gz", head).family)
    assertEquals("archive", FluidViewerType.of(null, "senza-estensione", head).family)
    // Lo stesso SVG compresso, chiamato .gz: è un archivio (dentro c'è un file da estrarre), come prima.
    assertEquals("archive", FluidViewerType.of(null, "disegno.svg.gz", header(corpus("disegno.svgz"))).family)
  }

  @Test fun `the thumbnail of an svgz is the drawing, not the archive symbol`() {
    val svgz = corpus("disegno.svgz")
    val file = FluidViewerFile(Uri.fromFile(svgz), svgz.name, null, svgz.length())
    assertTrue("la famiglia della grafica è installata", FluidViewerRegistry.families.any { it.id == "graphics" })
    val thumbnail = runBlocking { FluidFileThumbnails.load(context, file, 240, FluidThumbnailLook.Light, timeoutMillis = 30_000) }
    val pixels = thumbnail.image.asAndroidBitmap()
    var sky = 0
    var grass = 0
    for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
      val c = pixels.getPixel(x, y)
      if (Color.blue(c) > Color.red(c) + 50 && Color.blue(c) > 150) sky++
      if (Color.green(c) > Color.red(c) + 40 && Color.green(c) > Color.blue(c) + 30) grass++
    }
    println("miniatura svgz: ${pixels.width}×${pixels.height}, cielo $sky, prato $grass, segnaposto ${thumbnail.isPlaceholder}")
    assertTrue("il cielo del disegno ($sky px)", sky > pixels.width * pixels.height / 10)
    assertTrue("il prato del disegno ($grass px)", grass > pixels.width * pixels.height / 20)
  }
}
