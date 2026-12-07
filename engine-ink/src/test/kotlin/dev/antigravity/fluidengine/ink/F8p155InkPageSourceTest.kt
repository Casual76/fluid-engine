package dev.antigravity.fluidengine.ink

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowNativeBitmap
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p155InkPageSourceTest {
  @get:Rule val files = TemporaryFolder()

  @Test
  fun pagesUseSourceDimensionsAndClosingLeavesSourceAndBitmapsAlive() = runBlocking {
    val source = CachedInkPageSource()
    val sheet = FluidInkSheet.pdf(source)
    val pages = checkNotNull(sheet.pdf)
    assertEquals(listOf(Rect(0f, 0f, 320f, 480f), Rect(59.75f, 492f, 260.25f, 652f)), sheet.pages)
    assertEquals("application/pdf", sheet.mimeType)
    assertNull(sheet.uri)

    pages.prepare(0, 320)
    pages.prepare(1, 320)
    assertEquals(listOf(0 to IntSize(320, 480), 1 to IntSize(320, 255)), source.requests)
    assertSame(source.bitmaps[0], pages.ready.getValue(0).image.asAndroidBitmap())
    assertSame(source.bitmaps[1], pages.ready.getValue(1).image.asAndroidBitmap())

    pages.close()
    pages.close()
    assertTrue(pages.ready.isEmpty())
    assertNull(pages.render(0, 320))
    assertFalse(source.closed)
    assertTrue(source.bitmaps.none { it.isRecycled })
    source.close()
  }

  @Test
  fun pdfExportUsesEverySourcePageAndKeepsTheCachedSoftwareBitmaps() = runBlocking {
    val source = CachedInkPageSource()
    val writer = FluidInkExportTest.RecordingWriter()
    val result = FluidInkExport.pdfWith(FluidInkSheet.pdf(source), emptyList(), ByteArrayOutputStream(), 1f, writer)

    assertEquals(FluidInkExportResult(320, 480, "application/pdf", 2), result)
    assertEquals(listOf(320 to 480, 201 to 160), writer.pages.map { it.width to it.height })
    assertEquals(listOf(Color.BLUE, Color.GREEN), writer.pages.map { it.getPixel(10, 10) })
    assertTrue(writer.finished)
    assertTrue(writer.closed)
    assertEquals(listOf(0 to IntSize(320, 480), 1 to IntSize(201, 160)), source.requests)
    assertFalse(source.closed)
    assertTrue(source.bitmaps.none { it.isRecycled })
    source.close()
  }

  @Test
  @Config(shadows = [TrackingInkPdfBitmap::class])
  fun pdfExportDrawsAndRecyclesOnlyTheSoftwareCopyOfAHardwarePage() = runBlocking {
    val source = CachedInkPageSource()
    TrackingInkPdfBitmap.hardware = source.bitmaps[0]
    try {
      val writer = FluidInkExportTest.RecordingWriter()
      val result = FluidInkExport.pdfWith(FluidInkSheet.pdf(source), emptyList(), ByteArrayOutputStream(), 2f, writer)
      assertEquals(2, result.pages)
      val copy = checkNotNull(TrackingInkPdfBitmap.softwareCopy)
      assertEquals(Bitmap.Config.ARGB_8888, TrackingInkPdfBitmap.copyConfig)
      assertTrue(copy.isRecycled)
      assertEquals(Color.BLUE, writer.pages[0].getPixel(10, 10))
      assertTrue(writer.finished)
      assertTrue(source.bitmaps.none { it.isRecycled })
    } finally {
      TrackingInkPdfBitmap.hardware = null
      TrackingInkPdfBitmap.softwareCopy = null
      TrackingInkPdfBitmap.copyConfig = null
      source.close()
    }
  }

  @Test
  @Config(shadows = [TrackingInkPdfBitmap::class])
  fun pdfExportStopsWhenCopyReturnsNullAndLeavesTheSourceIntact() = runBlocking {
    val source = CachedInkPageSource()
    TrackingInkPdfBitmap.hardware = source.bitmaps[0]
    TrackingInkPdfBitmap.rejectCopy = true
    try {
      val output = ByteArrayOutputStream()
      val writer = FluidInkExportTest.RecordingWriter()
      val error = runCatching {
        FluidInkExport.pdfWith(FluidInkSheet.pdf(source), emptyList(), output, 2f, writer)
      }.exceptionOrNull()
      assertTrue("esito: $error", error is IOException)
      assertEquals(Bitmap.Config.ARGB_8888, TrackingInkPdfBitmap.copyConfig)
      assertEquals(0, output.size())
      assertFalse(writer.finished)
      assertTrue(writer.closed)
      assertTrue(source.bitmaps.none { it.isRecycled })
    } finally {
      TrackingInkPdfBitmap.hardware = null
      TrackingInkPdfBitmap.rejectCopy = false
      TrackingInkPdfBitmap.copyConfig = null
      source.close()
    }
  }

  @Test
  @Config(shadows = [RejectingInkPdfRenderer::class])
  fun rendererOpenFailureClosesTheDescriptor() {
    val file = files.newFile("unreadable.pdf")
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      val fileDescriptor = descriptor.fileDescriptor
      assertTrue(fileDescriptor.valid())
      assertThrows(IOException::class.java) { InkPdfRendererPages.open(descriptor) }
      assertThrows(IllegalStateException::class.java) { descriptor.fd }
      assertFalse(fileDescriptor.valid())
    }
  }

  @Test
  @Config(shadows = [InkPdfRendererWithBrokenPageCount::class])
  fun rendererMetadataFailureClosesRendererAndDescriptor() {
    InkPdfRendererWithBrokenPageCount.closed = false
    val file = files.newFile("unreadable-page-count.pdf")
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      val fileDescriptor = descriptor.fileDescriptor
      assertTrue(fileDescriptor.valid())
      assertThrows(IllegalStateException::class.java) { InkPdfRendererPages.open(descriptor) }
      assertTrue(InkPdfRendererWithBrokenPageCount.closed)
      assertFalse(fileDescriptor.valid())
    }
  }

  private class CachedInkPageSource : FluidPageSource, Closeable {
    val bitmaps = listOf(Color.BLUE, Color.GREEN).map { color ->
      Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    }
    val requests = mutableListOf<Pair<Int, IntSize>>()
    var closed = false
      private set
    override val count = bitmaps.size

    override suspend fun size(index: Int): IntSize = listOf(IntSize(320, 480), IntSize(201, 160))[index]

    override suspend fun sheet(index: Int): FluidPageSheet =
      if (index == 0) super.sheet(index) else FluidPageSheet(200.5f, 160f)

    override suspend fun render(index: Int, target: IntSize): ImageBitmap {
      check(!closed)
      requests.add(index to target)
      return bitmaps[index].asImageBitmap()
    }

    override fun close() {
      closed = true
      bitmaps.forEach(Bitmap::recycle)
    }
  }
}

@Implements(PdfRenderer::class)
class RejectingInkPdfRenderer {
  @Implementation
  protected fun __constructor__(descriptor: ParcelFileDescriptor) {
    check(descriptor.fileDescriptor.valid())
    throw IOException("PDF non valido")
  }
}

@Implements(PdfRenderer::class)
class InkPdfRendererWithBrokenPageCount {
  @Implementation
  protected fun __constructor__(descriptor: ParcelFileDescriptor) {
    check(descriptor.fileDescriptor.valid())
  }

  @Implementation
  protected fun getPageCount(): Int = error("Conteggio delle pagine indisponibile")

  @Implementation
  protected fun close() {
    closed = true
  }

  companion object {
    var closed = false
  }
}

/** I pixel restano di Skia, mentre l'ombra simula la configurazione GPU e registra la copia di lettura. */
@Implements(value = Bitmap::class, isInAndroidSdk = false, callNativeMethodsByDefault = true)
class TrackingInkPdfBitmap : ShadowNativeBitmap() {
  @RealObject private lateinit var real: Bitmap

  @Implementation
  protected fun getConfig(): Bitmap.Config? =
    if (real === hardware) Bitmap.Config.HARDWARE else reflector(DirectBitmap::class.java, real).getConfig()

  @Implementation
  protected fun copy(config: Bitmap.Config, mutable: Boolean): Bitmap? {
    if (real === hardware) {
      copyConfig = config
      if (rejectCopy) return null
    }
    val copy = reflector(DirectBitmap::class.java, real).copy(config, mutable)
    if (real === hardware) softwareCopy = copy
    return copy
  }

  @ForType(Bitmap::class)
  interface DirectBitmap {
    @Direct fun getConfig(): Bitmap.Config?
    @Direct fun copy(config: Bitmap.Config, mutable: Boolean): Bitmap?
  }

  companion object {
    var rejectCopy = false
    var hardware: Bitmap? = null
    var softwareCopy: Bitmap? = null
    var copyConfig: Bitmap.Config? = null
  }
}
