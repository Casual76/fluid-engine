package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * F8.31c · Il PDF da un descrittore proxy (`StorageManager.openProxyFileDescriptor`), come lo darà Pampa Archive per i file
 * del NAS e della cartella sicura. Le prove **pretendono** che il processo isolato lo legga: apertura, ricerca, testo,
 * pagine. Il proxy di prova fa da NAS: lento ([NasProxy.delayMillis]), con un errore passeggero ([NasProxy.failNext],
 * [NasProxy.failUntil]) o con una lettura appesa ([NasProxy.stallOnceMillis]).
 *
 * Le soglie della guardia si accorciano per le prove (`FluidPdfConnection.limitsForTest`, solo nelle app di debug).
 * Il registro `F8.31c` dice quante letture ha servito il proxy e quanto è durata ogni prova.
 */
@RunWith(AndroidJUnit4::class)
class F8p31cProxyDeviceTest {
  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

  private fun log(message: String) = Log.i("F8.31c", "$message (Android ${Build.VERSION.SDK_INT})")

  @Before fun reset() {
    FluidPdfConnection.limitsForTest = null
    PdfSession.refuseInEngineForTest = false
    File(context.cacheDir, "fluid-viewer").listFiles()?.filter { it.name.startsWith("pdf-") }?.forEach { it.delete() }
  }

  @After fun restore() = reset()

  /** Il NAS finto: un descrittore proxy sopra [bytes], con un filo suo come quello dell'archivio. */
  class NasProxy(private val bytes: ByteArray) : ProxyFileDescriptorCallback() {
    private val thread = HandlerThread("F831c-nas").apply { start() }
    @Volatile var delayMillis = 0L
    @Volatile var stallOnceMillis = 0L
    val failNext = AtomicInteger(0)
    @Volatile var failUntil = 0L
    @Volatile var deny = false
    val reads = AtomicInteger(0)
    val errorsServed = AtomicInteger(0)
    val released = CountDownLatch(1)

    fun open(context: Context): ParcelFileDescriptor =
      context.getSystemService(StorageManager::class.java)
        .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, this, Handler(thread.looper))

    override fun onGetSize(): Long = bytes.size.toLong()

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
      reads.incrementAndGet()
      val stall = stallOnceMillis
      if (stall > 0) {
        stallOnceMillis = 0
        SystemClock.sleep(stall)
      }
      if (delayMillis > 0) SystemClock.sleep(delayMillis)
      if (deny) throw ErrnoException("onRead", OsConstants.EACCES)
      if (failNext.get() > 0 && failNext.getAndDecrement() > 0 || SystemClock.elapsedRealtime() < failUntil) {
        errorsServed.incrementAndGet()
        throw ErrnoException("onRead", OsConstants.EIO)
      }
      val n = minOf(size.toLong(), bytes.size - offset).toInt().coerceAtLeast(0)
      System.arraycopy(bytes, offset.toInt(), data, 0, n)
      return n
    }

    override fun onRelease() {
      released.countDown()
      thread.quitSafely()
    }
  }

  /**
   * Un PDF di [pages] pagine col testo vero («Pagina N»; «unicorno» solo a pagina [word]) e, se [noise], un'ultima pagina
   * con una foto di rumore non comprimibile di qualche MB: per renderla il motore deve leggere byte mai letti prima.
   */
  private fun pdf(pages: Int, word: Int = pages - 3, noise: Boolean = false): ByteArray {
    val document = PdfDocument()
    val ink = Paint().apply { color = Color.BLACK; textSize = 28f }
    repeat(pages) { i ->
      val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
      page.canvas.drawText("Pagina ${i + 1} del NAS di prova", 72f, 120f, ink)
      if (i == word) page.canvas.drawText("Qui dorme un unicorno.", 72f, 200f, ink)
      document.finishPage(page)
    }
    if (noise) {
      val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pages + 1).create())
      val random = Random(831)
      val bitmap = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
      val row = IntArray(1200)
      for (y in 0 until 1200) {
        for (x in 0 until 1200) row[x] = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
        bitmap.setPixels(row, 0, 1200, 0, y, 1200, 1)
      }
      page.canvas.drawBitmap(bitmap, null, android.graphics.Rect(40, 40, 555, 555), null)
      page.canvas.drawText("La foto del NAS", 72f, 700f, ink)
      document.finishPage(page)
    }
    return ByteArrayOutputStream().also { document.writeTo(it); document.close() }.toByteArray()
  }

  /**
   * Soglie corte per le prove. Non più corte del necessario: su un emulatore con la grafica via software, carico dopo una
   * suite lunga, il motore può restare fermo più di un secondo e mezzo anche in un'apertura normale (visto su Android 15).
   */
  private fun shortLimits(idle: Long = 3_000, stalled: Long = 5_000) {
    FluidPdfConnection.limitsForTest = PdfGuard.Limits(idleMillis = idle, stalledReadMillis = stalled, callMillis = 120_000, tickMillis = 100)
  }

  private fun copies(): List<String> = File(context.cacheDir, "fluid-viewer").list()?.filter { it.startsWith("pdf-") }.orEmpty()

  @Test
  fun aSlowNasProxyOpensSearchesAndReadsTheText() = runBlocking<Unit> {
    val bytes = pdf(pages = 60)
    val nas = NasProxy(bytes).apply { delayMillis = 60 }
    val start = SystemClock.elapsedRealtime()
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      log("NAS lento: aperto in ${SystemClock.elapsedRealtime() - start} ms, ${nas.reads.get()} letture del proxy, ${bytes.size} byte")
      assertFalse(pdf.locked)
      assertEquals(60, pdf.count)
      assertFalse("dal descrittore, senza copie", pdf.readsFromCopyForTest)
      assertTrue(pdf.pageText(0).text.contains("Pagina 1 del NAS"))
      val matches = pdf.searchPages("UNICORNO")
      log("ricerca in 60 pagine: ${matches.map { it.page }}, letture ${nas.reads.get()}")
      assertEquals(listOf(57), matches.map { it.page })
      assertTrue(pdf.pageText(59).text.contains("Pagina 60"))
      assertTrue(pdf.text().text.contains("Qui dorme un unicorno."))
      val first = pdf.render(0, IntSize(300, 424)).asAndroidBitmap()
      val last = pdf.render(59, IntSize(300, 424)).asAndroidBitmap()
      assertEquals(300, first.width)
      assertEquals(300, last.width)
      assertEquals(1, pdf.probeForTest("/").openDocuments)
    }
    assertTrue("chiuso il visore, nessun duplicato resta aperto (onRelease)", nas.released.await(5, TimeUnit.SECONDS))
    log("NAS lento: ${nas.reads.get()} letture in tutto, ${SystemClock.elapsedRealtime() - start} ms")
  }

  @Test
  fun aSlowFileIsNotMistakenForAHostileOne() = runBlocking<Unit> {
    shortLimits(idle = 3_000, stalled = 5_000)
    val nas = NasProxy(pdf(pages = 3, noise = true))
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      val pid = pdf.probeForTest("/").pid
      // Ogni lettura sta sotto la soglia senza letture (3 s); la pagina intera no.
      nas.delayMillis = 400
      val before = nas.reads.get()
      val start = SystemClock.elapsedRealtime()
      val page = pdf.render(3, IntSize(300, 424)).asAndroidBitmap()
      val took = SystemClock.elapsedRealtime() - start
      log("pagina con la foto da un NAS lento: $took ms, ${nas.reads.get() - before} letture")
      assertTrue("la pagina deve durare più della soglia senza letture ($took ms): se no la prova non prova niente", took > 3_000)
      assertNotEquals(Color.WHITE, page.getPixel(100, 100))
      assertEquals("il motore è lo stesso: la guardia non l'ha fermato", pid, pdf.probeForTest("/").pid)
      assertNull(pdf.brokenForTest)
    }
  }

  @Test
  fun anEngineThatSpinsWithoutReadingIsStillStoppedAndTheDocumentBroken() = runBlocking<Unit> {
    shortLimits(idle = 3_000)
    val nas = NasProxy(pdf(pages = 3))
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      val failure = runCatching { pdf.spinEngineForTest(20_000) }.exceptionOrNull()
      log("motore che gira a vuoto: $failure")
      assertEquals("Non riesco ad aprirlo.", (failure as? FluidViewerException)?.notice)
      assertNotNull("un PDF che gira a vuoto resta rotto", pdf.brokenForTest)
      val start = SystemClock.elapsedRealtime()
      assertNotNull(runCatching { pdf.pageText(0) }.exceptionOrNull())
      assertTrue("e non si riapre", SystemClock.elapsedRealtime() - start < 2_000)
    }
    assertTrue(nas.released.await(5, TimeUnit.SECONDS))
  }

  @Test
  fun aStalledReadStopsTheEngineButNotTheDocument() = runBlocking<Unit> {
    // La soglia senza letture larga: qui conta solo quella della lettura appesa.
    shortLimits(idle = 10_000, stalled = 2_000)
    val nas = NasProxy(pdf(pages = 3, noise = true))
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      assertTrue(pdf.pageText(0).text.contains("Pagina 1"))
      val pid = pdf.probeForTest("/").pid
      nas.stallOnceMillis = 6_000
      val start = SystemClock.elapsedRealtime()
      val failure = runCatching { pdf.render(3, IntSize(300, 424)) }.exceptionOrNull()
      log("lettura appesa: ${SystemClock.elapsedRealtime() - start} ms, $failure")
      assertEquals("Il file arriva troppo piano. Riprova tra poco.", (failure as? FluidViewerException)?.notice)
      assertNull("un file lento non è un PDF rotto", pdf.brokenForTest)
      // Finita la lettura appesa, la pagina si apre in un processo nuovo.
      SystemClock.sleep(6_000)
      val page = pdf.render(3, IntSize(300, 424)).asAndroidBitmap()
      assertNotEquals(Color.WHITE, page.getPixel(100, 100))
      assertNotEquals("un processo nuovo", pid, pdf.probeForTest("/").pid)
    }
  }

  @Test
  fun aPassingReadErrorIsRetriedInsideTheRead() = runBlocking<Unit> {
    val nas = NasProxy(pdf(pages = 3, noise = true))
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      nas.failNext.set(1)
      val page = pdf.render(3, IntSize(300, 424)).asAndroidBitmap()
      log("un EIO solo: ${nas.errorsServed.get()} errori serviti, ${nas.reads.get()} letture")
      assertEquals("l'errore deve arrivare al motore: se no la pagina era nella cache del kernel", 1, nas.errorsServed.get())
      assertNotEquals(Color.WHITE, page.getPixel(100, 100))
      assertNull(pdf.brokenForTest)
    }
  }

  @Test
  fun aReadErrorThatLastsFailsThePageButNotTheDocument() = runBlocking<Unit> {
    val nas = NasProxy(pdf(pages = 3, noise = true))
    FluidPdfDocument.open(context, nas.open(context)).use { pdf ->
      val pid = pdf.probeForTest("/").pid
      nas.failUntil = SystemClock.elapsedRealtime() + 2_500
      val failure = runCatching { pdf.render(3, IntSize(300, 424)) }.exceptionOrNull()
      log("EIO per 2,5 s: ${nas.errorsServed.get()} errori serviti, $failure")
      assertTrue("l'errore deve arrivare al motore", nas.errorsServed.get() >= 3)
      assertEquals("Il file non risponde. Riprova tra poco.", (failure as? FluidViewerException)?.notice)
      assertNull("un errore passeggero non rende il PDF inservibile", pdf.brokenForTest)
      SystemClock.sleep(2_600)
      val page = pdf.render(3, IntSize(300, 424)).asAndroidBitmap()
      assertNotEquals(Color.WHITE, page.getPixel(100, 100))
      assertTrue(pdf.pageText(1).text.contains("Pagina 2"))
      assertEquals("lo stesso processo: il documento si è riaperto nel motore", pid, pdf.probeForTest("/").pid)
    }
  }

  @Test
  fun aRefusedProxyOpensFromABoundedPrivateCopyThatGoesAwayOnClose() = runBlocking<Unit> {
    PdfSession.refuseInEngineForTest = true
    val nas = NasProxy(pdf(pages = 5))
    FluidPdfDocument.open(context, nas.open(context), maxCopyBytes = 64L * 1024 * 1024).use { pdf ->
      assertTrue(pdf.readsFromCopyForTest)
      assertTrue(pdf.pageText(4).text.contains("Pagina 5"))
      assertEquals(1, copies().size)
      assertTrue("fatta la copia, il proxy del NAS si chiude subito", nas.released.await(5, TimeUnit.SECONDS))
    }
    // La chiusura del documento gira sul filo delle pagine, un attimo dopo `close()`.
    val deadline = SystemClock.uptimeMillis() + 5_000
    while (copies().isNotEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
    assertEquals("la copia si cancella con il documento", emptyList<String>(), copies())
  }

  @Test
  fun aRefusedProxyWithCopiesOffSaysSoAndCopiesNothing() = runBlocking<Unit> {
    PdfSession.refuseInEngineForTest = true
    val nas = NasProxy(pdf(pages = 2))
    val failure = runCatching { FluidPdfDocument.open(context, nas.open(context)) }.exceptionOrNull()
    log("rifiuto con le copie spente: $failure")
    assertEquals("Su questo telefono il PDF si apre solo da una copia, e per questo file le copie sono spente.",
      (failure as? FluidViewerException)?.notice)
    assertEquals(emptyList<String>(), copies())
    assertTrue(nas.released.await(5, TimeUnit.SECONDS))
    // Troppo grande per la copia permessa.
    val big = NasProxy(pdf(pages = 2))
    val tooLarge = runCatching { FluidPdfDocument.open(context, big.open(context), maxCopyBytes = 100) }.exceptionOrNull()
    assertEquals("Il PDF è troppo grande per aprirlo da una copia.", (tooLarge as? FluidViewerException)?.notice)
    assertEquals(emptyList<String>(), copies())
    // Dal registro, come la cartella sicura dell'archivio (`sourceMaxCopyBytes = 0`): si ferma con la frase, niente
    // PdfRenderer dentro il processo dell'app.
    val secret = pdf(pages = 2)
    // Un proxy nuovo a ogni richiesta, ognuno col suo filo, come fa la cassaforte.
    val source = object : FluidViewerSource {
      override val name = "segreto.pdf"
      override val mimeType = "application/pdf"
      override suspend fun open(): InputStream = ParcelFileDescriptor.AutoCloseInputStream(NasProxy(secret).open(context))
      override suspend fun seekable(): ParcelFileDescriptor = NasProxy(secret).open(context)
    }
    FluidViewerRegistry.open(context, source, FluidViewerOptions(sourceMaxCopyBytes = 0)).use { doc ->
      val unknown = doc.content as FluidViewerContent.Unknown
      assertEquals("Su questo telefono il PDF si apre solo da una copia, e per questo file le copie sono spente.", unknown.notice)
    }
    assertEquals(emptyList<String>(), copies())
  }

  private fun assertNotEquals(message: String, unexpected: Any?, actual: Any?) =
    org.junit.Assert.assertNotEquals(message, unexpected, actual)

  private fun assertNotEquals(unexpected: Any?, actual: Any?) = org.junit.Assert.assertNotEquals(unexpected, actual)
}
