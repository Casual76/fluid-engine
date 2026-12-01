package dev.antigravity.fluidengine.viewer.graphics

import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidDecodedImage
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicsDeviceTest {
  private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

  @Test
  fun nativeHeicAndAvif() = runBlocking {
    for (name in listOf("studio.heic", "studio.avif")) {
      FluidViewerRegistry.open(context, context.corpusSource(name)).use { document ->
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Image)
      }
    }
  }

  @Test
  fun cameraRawShowsPreviewAndExif() = runBlocking {
    for (name in listOf("camera.cr2", "camera.cr3", "camera.nef", "camera.arw")) {
      FluidViewerRegistry.open(context, context.corpusSource(name)).use { document ->
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Image)
        assertTrue(name, document.details.any { it.value == "Sviluppo della fotocamera" })
        assertTrue(name, document.details.any { it.label == "Modello" })
      }
    }
  }

  @Test
  fun cameraDngDecodesOnPlatform() = runBlocking {
    FluidViewerRegistry.open(context, context.corpusSource("camera-pixel.dng")).use { document ->
      assertNull(document.failure)
      assertTrue(document.content is FluidViewerContent.Image)
      assertTrue(document.details.joinToString(), document.details.any { it.value == "Decodifica DNG di Android" })
    }
  }

  @Test
  fun tiffRendersTwoDistinctPages() = runBlocking {
    FluidViewerRegistry.open(context, context.corpusSource("studio-pages.tiff")).use { document ->
      val pages = (document.content as FluidViewerContent.Pages).source
      assertEquals(2, pages.count)
      val colors = (0 until pages.count).map { pages.render(it, IntSize(180, 120)).asAndroidBitmap().getPixel(0, 0) }
      assertEquals(0xff163548.toInt(), colors[0])
      assertEquals(0xff713951.toInt(), colors[1])
      assertNotEquals(colors[0], colors[1])
    }
  }

  @Test
  fun photoshopUsesCompositeOrJpegThumbnail() = runBlocking {
    for ((name, expected) in mapOf("composito.psd" to "Immagine composita", "miniatura.psd" to "Miniatura salvata in Photoshop")) {
      FluidViewerRegistry.open(context, context.corpusSource(name)).use { document ->
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Image)
        assertTrue(name, document.details.any { it.value == expected })
      }
    }
  }

  @Test
  fun sfntVariationsAndWoffBuildPlatformTypefaces() = runBlocking {
    for (name in listOf("studio.ttf", "studio.otf", "studio.ttc", "studio-variable.ttf", "studio.woff")) {
      FluidViewerRegistry.open(context, context.corpusSource(name)).use { document ->
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Custom)
        if (name == "studio-variable.ttf") assertTrue(document.details.any { it.value == "wght" })
      }
    }
  }

  /**
   * F8.38 · HEIF, AVIF e DNG da un descrittore proxy, che Android non riapre da `/proc/self/fd/N` (il NAS e la cartella
   * sicura di Pampa Archive). Dall'`Uri` di un fornitore che dà proxy: l'HEIC lo apre il visore di serie, il DNG la
   * famiglia con la decodifica di Android (non l'anteprima della fotocamera). Da una sorgente scritta a mano con le copie
   * spente (`sourceMaxCopyBytes = 0`, come la cassaforte): il visore di serie non può copiare e tocca alla famiglia.
   */
  @Test
  fun f838ProxyDescriptorsDecodeWithoutReopeningByPath() = runBlocking<Unit> {
    val names = listOfNotNull("studio.heic", "studio.avif".takeIf { Build.VERSION.SDK_INT >= 31 }, "camera-pixel.dng")
    // Il DNG del Pixel (12 MP) ridotto a 4 MP: la decodifica è la stessa, e pesa meno sulla memoria dei visori.
    val small = FluidViewerOptions(imageMaxPixels = 4_000_000)
    // La parte che F8.38 cambia, il DNG decodificato da Android **dal proxy**, si prova anche da sola: sugli emulatori il
    // DNG intero (la famiglia legge prima tutti gli 11 MB del RAW per l'EXIF) supera la memoria dei visori, anche col
    // codice di prima («Memoria disponibile insufficiente»), e allora l'apertura dal registro non arriva alla decodifica.
    val dng = ProxyCorpusProvider.corpusFile(context, "camera-pixel.dng")
    val direct = FluidDecodedImage.decode(context, FluidViewerSource.of(context, ProxyCorpusProvider.uri("camera-pixel.dng"),
      "camera-pixel.dng", "image/x-adobe-dng"), maxPixels = 1_000_000, animate = false)
    // Lo stesso DNG dal file: dal proxy deve uscire la stessa immagine (la misura dipende da come Android sviluppa il DNG su
    // quel telefono: sull'emulatore Android 15 x86_64 è 672 × 502).
    val fromFile = FluidDecodedImage.decode(dng, maxPixels = 1_000_000, animate = false)
    Log.i("F8.38", "DNG dal proxy, decodifica di Android: ${direct.width} × ${direct.height} da ${direct.sourceWidth} × " +
      "${direct.sourceHeight}; dal file ${fromFile.width} × ${fromFile.height} da ${fromFile.sourceWidth} × ${fromFile.sourceHeight}")
    assertTrue("il DNG dal proxy, decodificato da Android", direct.width > 0 && direct.height > 0)
    assertEquals("la stessa immagine che dal file", fromFile.sourceWidth to fromFile.sourceHeight, direct.sourceWidth to direct.sourceHeight)
    assertEquals(fromFile.width to fromFile.height, direct.width to direct.height)
    ProxyCorpusProvider.proxy(context, dng).use { pfd ->
      // La strada di prima su questo stesso proxy: riaprire il percorso.
      val old = runCatching { FluidDecodedImage.decode(File("/proc/self/fd/${pfd.fd}"), 4_000_000, animate = false) }
      Log.i("F8.38", "DNG dal proxy con la strada di prima (/proc): ${old.exceptionOrNull() ?: "decodificato"}")
    }
    /** Il registro, se il RAW intero sta nella memoria dei visori; se no il motivo è solo la memoria, e si dice. */
    fun memoryOnly(name: String, failure: Exception?): Boolean =
      name.endsWith(".dng") && failure?.message == "Memoria disponibile insufficiente per questa anteprima"
    for (name in names) {
      val file = ProxyCorpusProvider.corpusFile(context, name)
      ProxyCorpusProvider.proxy(context, file).use { pfd ->
        val reopened = runCatching { FileInputStream(File("/proc/self/fd/${pfd.fd}")).use { it.read() } }
        Log.i("F8.38", "$name: riaprire /proc/self/fd/${pfd.fd} di un proxy dà $reopened (Android ${Build.VERSION.SDK_INT})")
      }
      val mime = ProxyCorpusProvider().getType(ProxyCorpusProvider.uri(name))
      // L'Uri di un fornitore di proxy, la strada dell'archivio.
      FluidViewerRegistry.open(context, FluidViewerSource.of(context, ProxyCorpusProvider.uri(name), name, mime), small).use { document ->
        Log.i("F8.38", "$name dall'Uri: famiglia ${document.type.family}, ${document.failure}, ${document.details.joinToString { "${it.label}=${it.value}" }}")
        if (memoryOnly(name, document.failure)) return@use
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Image)
        if (name.endsWith(".dng")) assertTrue(name, document.details.any { it.value == "Decodifica DNG di Android" })
        else assertNull("$name: vince il visore di serie", document.type.family)
      }
      // Una sorgente scritta a mano coi proxy e le copie spente.
      val entry = name
      val source = object : FluidViewerSource {
        override val name = entry
        override val mimeType = mime
        override val sizeBytes = file.length()
        override suspend fun open(): InputStream = ParcelFileDescriptor.AutoCloseInputStream(ProxyCorpusProvider.proxy(context, file))
        override suspend fun seekable(): ParcelFileDescriptor = ProxyCorpusProvider.proxy(context, file)
      }
      FluidViewerRegistry.open(context, source, small.copy(sourceMaxCopyBytes = 0)).use { document ->
        Log.i("F8.38", "$name a mano: famiglia ${document.type.family}, ${document.failure}")
        if (memoryOnly(name, document.failure)) return@use
        assertNull("$name: ${document.failure}", document.failure)
        assertTrue(name, document.content is FluidViewerContent.Image)
        if (name.endsWith(".dng")) assertTrue(name, document.details.any { it.value == "Decodifica DNG di Android" })
      }
      val thumbnail = FluidViewerRegistry.thumbnail(context, source, 128, FluidViewerOptions(sourceMaxCopyBytes = 0))
      assertNotNull("$name: la miniatura dal proxy", thumbnail)
    }
    assertTrue("nessuna copia in cache", File(context.cacheDir, "fluid-viewer").list().orEmpty().isEmpty())
  }

  @Test
  fun svgAndSvgzCanDrawAtFourTimesTheSize() = runBlocking {
    for (name in listOf("tracce.svg", "tracce.svgz")) {
      context.corpusSource(name).use { source ->
        val small = FluidViewerRegistry.thumbnail(context, source, 90)
        val large = FluidViewerRegistry.thumbnail(context, source, 360)
        assertNotNull(name, small)
        assertNotNull(name, large)
        assertEquals(small!!.width * 4, large!!.width)
        assertEquals(small.height * 4, large.height)
        assertTrue(large.asAndroidBitmap().getPixel(273, 75) != large.asAndroidBitmap().getPixel(273, 35))
      }
    }
  }
}
