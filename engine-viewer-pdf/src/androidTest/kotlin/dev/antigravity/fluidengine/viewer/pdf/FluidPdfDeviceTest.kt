package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * F8.31 · Il PDF completo sul dispositivo, con PDFium vero nel processo isolato vero (`:engine-viewer-pdf:
 * connectedDebugAndroidTest`, o l'APK di prova con `am instrument`). I file vengono da `prove/genera_pdf.py`: testo,
 * collegamenti, indice, un modulo compilato, un'annotazione, una pagina girata, la password, la cifratura senza password,
 * un file rotto, uno troncato, un indice in cerchio e una pagina di cinque metri.
 */
@RunWith(AndroidJUnit4::class)
class FluidPdfDeviceTest {
  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

  private fun asset(name: String): File {
    val out = File(context.filesDir, "f831/$name")
    out.parentFile!!.mkdirs()
    InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    return out
  }

  private fun log(message: String) = Log.i("F8.31", message)

  private inline fun <T> timed(what: String, block: () -> T): T {
    val start = SystemClock.elapsedRealtime()
    return block().also { log("$what: ${SystemClock.elapsedRealtime() - start} ms (Android ${Build.VERSION.SDK_INT})") }
  }

  @Test
  fun aCompletePdfHasItsTextLinksOutlineAndProperties() = runBlocking {
    timed("apertura a freddo di completo.pdf") { FluidPdfDocument.open(context, asset("completo.pdf")) }.use { pdf ->
      assertFalse(pdf.locked)
      assertEquals(5, pdf.count)
      val p = checkNotNull(pdf.properties)
      assertEquals("Relazione di prova", p.title)
      assertEquals("Fluid Engine", p.author)
      assertEquals("Prove del visore PDF", p.subject)
      assertEquals("pdf, prova, visore", p.keywords)
      assertEquals("genera_pdf.py", p.creator)
      assertEquals("Fluid Engine F8.31", p.producer)
      assertEquals("1.7", p.version)
      assertEquals(PdfDates.parse("D:20261129103000+01'00'"), p.createdAtMillis)
      assertEquals(PdfDates.parse("D:20261129113000Z"), p.modifiedAtMillis)
      assertFalse(p.encrypted)
      assertEquals(IntSize(595, 842), pdf.size(0))

      // Il testo vero, coi riquadri dove sta sulla pagina.
      val text = timed("testo della pagina 1") { pdf.pageText(0) }
      assertTrue(text.text, text.text.contains("Il gatto dorme sul divano."))
      val g = text.text.indexOf("gatto")
      val box = checkNotNull(text.box(g))
      log("riquadro di «g»: $box")
      assertTrue("$box", box.left in 0.12f..0.25f && box.top in 0.14f..0.175f && box.bottom in 0.155f..0.19f)
      assertEquals(g, text.charAt(box.center.x, box.center.y))
      assertEquals(g until g + 5, text.wordAt(g + 1))

      // I collegamenti: interno a pagina 3, esterno, e quello JavaScript che non diventa niente.
      val links = pdf.links(0)
      log("collegamenti: $links")
      val internal = links.single { it.page != null }
      assertEquals(2, internal.page)
      assertEquals(70f / 595, internal.bounds.left, 0.01f)
      assertEquals((842f - 675) / 842, internal.bounds.top, 0.01f)
      assertEquals(180f / 595, internal.bounds.right, 0.01f)
      assertEquals((842f - 655) / 842, internal.bounds.bottom, 0.01f)
      assertTrue(links.any { it.uri == "https://www.esempio.it/prova" && it.isSafeExternal })
      assertTrue("niente di JavaScript fra i collegamenti che si aprono", links.none { it.isSafeExternal && it.uri!!.contains("alert") })
      // L'indirizzo scritto nel testo della pagina 4.
      val web = pdf.links(3)
      log("indirizzi nel testo: $web")
      assertTrue(web.any { it.uri.orEmpty().contains("fluidengine.it") })

      // L'indice.
      val outline = pdf.outline()
      assertEquals(listOf("Introduzione", "Moduli", "Capitolo tre"), outline.map { it.title })
      assertEquals(listOf(0, 1, 2), outline.map { it.page })
      assertEquals("Campo nome", outline[1].children.single().title)

      // «Trova».
      val matches = timed("ricerca di «gatto» in 5 pagine") { pdf.searchPages("GATTO") }
      assertEquals(1, matches.size)
      assertEquals(0, matches[0].page)
      val hit = matches[0].bounds.first()
      assertTrue("$hit", hit.left in 0.12f..0.25f && hit.top in 0.14f..0.175f)

      // La pagina girata: orizzontale, e il testo che va dall'alto in basso.
      val turned = pdf.size(4)
      assertTrue("$turned", turned.width > turned.height)
      val rotated = pdf.pageText(4)
      val a = checkNotNull(rotated.box(0))
      val b = checkNotNull(rotated.box(3))
      log("pagina girata: ${rotated.text} $a $b")
      assertTrue("girata di 90°: le lettere scendono", b.top > a.top)

      // Il testo per l'app.
      val all = pdf.text()
      assertTrue(all.text.contains("Capitolo tre"))
      assertFalse(all.truncated)
      assertTrue(pdf.text(maxChars = 10).truncated)
    }
  }

  @Test
  fun formsAndAnnotationsAreDrawnReadOnly() = runBlocking {
    FluidPdfDocument.open(context, asset("completo.pdf")).use { pdf ->
      val w = 595
      val h = 842
      val form = pdf.render(1, IntSize(w, h)).asAndroidBitmap()
      // Il campo «nome» (120..320 × 700..724 in punti): il fondo blu della sua apparenza.
      val field = form.getPixel(150, 842 - 703)
      log("pixel del campo: ${Integer.toHexString(field)}")
      assertTrue("il campo compilato si vede", Color.blue(field) > 150 && Color.red(field) < 80)
      val square = pdf.render(2, IntSize(w, h)).asAndroidBitmap().getPixel(350, 842 - 450)
      log("pixel dell'annotazione: ${Integer.toHexString(square)}")
      assertTrue("l'annotazione quadrata rossa si vede", Color.red(square) > 200 && Color.green(square) < 60)
      val paper = form.getPixel(500, 400)
      assertEquals("la carta è bianca", Color.WHITE, paper)
    }
  }

  /**
   * Il confronto con il preset di serie (`PdfRenderer` della piattaforma, dentro il processo dell'app): gli stessi due pixel
   * del modulo compilato e dell'annotazione. Si scrive nel registro per la tabella della scheda; la prova chiede solo che
   * PDFium li disegni sempre (sopra) e che la piattaforma, dove li salta, lo faccia davvero (la ragione del modulo).
   */
  @Test
  fun thePlatformRendererIsComparedOnTheSamePixels() {
    val file = asset("completo.pdf")
    android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
      android.graphics.pdf.PdfRenderer(fd).use { renderer ->
        fun pixel(page: Int, x: Int, y: Int): Int = renderer.openPage(page).use { p ->
          val bitmap = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
          bitmap.eraseColor(Color.WHITE)
          p.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          bitmap.getPixel(x, y)
        }
        val field = pixel(1, 150, 842 - 703)
        val square = pixel(2, 350, 842 - 450)
        log("PdfRenderer della piattaforma, Android ${Build.VERSION.SDK_INT}: campo ${Integer.toHexString(field)}, " +
          "annotazione ${Integer.toHexString(square)} (bianco = non disegnati)")
      }
    }
  }

  @Test
  fun aPasswordPdfOpensClosedThenWithTheRightPassword() = runBlocking {
    FluidPdfDocument.open(context, asset("password.pdf")).use { pdf ->
      assertTrue(pdf.locked)
      assertEquals(0, pdf.count)
      assertNull(pdf.properties)
      assertTrue(pdf.outline().isEmpty())
      assertFalse(pdf.unlock("sbagliata"))
      assertTrue(pdf.locked)
      assertTrue(pdf.unlock("segreta"))
      assertFalse(pdf.locked)
      assertEquals(2, pdf.count)
      val p = checkNotNull(pdf.properties)
      assertTrue(p.encrypted)
      assertTrue(p.passwordProtected)
      assertEquals("Documento con password", p.title)
      assertTrue(pdf.pageText(1).text.contains("Pagina segreta 2"))
    }
    // La password data subito apre senza passare dal chiuso.
    FluidPdfDocument.open(context, asset("password.pdf"), password = "segreta").use { assertFalse(it.locked) }
  }

  @Test
  fun anEncryptedPdfWithoutUserPasswordOpensAndSaysEncrypted() = runBlocking {
    FluidPdfDocument.open(context, asset("cifrato-aperto.pdf")).use { pdf ->
      assertFalse(pdf.locked)
      val p = checkNotNull(pdf.properties)
      assertTrue(p.encrypted)
      assertFalse(p.passwordProtected)
      assertTrue(pdf.pageText(0).text.contains("Pagina segreta 1"))
    }
  }

  @Test
  fun aBrokenPdfSaysCannotOpenWithoutCrashing() = runBlocking {
    val failure = runCatching { FluidPdfDocument.open(context, asset("rotto.pdf")) }.exceptionOrNull()
    log("rotto.pdf: $failure")
    assertTrue(failure is FluidViewerException)
    assertEquals("Non riesco ad aprirlo.", (failure as FluidViewerException).notice)
    // Troncato: PDFium ricostruisce quello che può, o dice che non si apre; mai una caduta dell'app.
    val truncated = runCatching { FluidPdfDocument.open(context, asset("troncato.pdf")).use { it.count } }
    log("troncato.pdf: $truncated")
    assertTrue(truncated.isSuccess || (truncated.exceptionOrNull() as? FluidViewerException)?.notice != null)
  }

  @Test
  fun aPdfThatKillsTheEngineLeavesTheAppStandingAndTheOtherDocumentsOpen() = runBlocking {
    val other = FluidPdfDocument.open(context, asset("cifrato-aperto.pdf"))
    try {
      FluidPdfDocument.open(context, asset("completo.pdf")).use { pdf ->
        pdf.render(0, IntSize(300, 424))
        pdf.crashEngineForTest()
        val failure = runCatching { pdf.render(1, IntSize(300, 424)) }.exceptionOrNull()
        log("dopo la caduta del motore: $failure")
        assertEquals("Non riesco ad aprirlo.", (failure as? FluidViewerException)?.notice)
        // Non si riapre all'infinito: la pagina dopo dà lo stesso errore, subito.
        val start = SystemClock.elapsedRealtime()
        assertNotNull(runCatching { pdf.pageText(2) }.exceptionOrNull())
        assertTrue(SystemClock.elapsedRealtime() - start < 2_000)
      }
      if (Build.VERSION.SDK_INT >= 29) {
        // Un processo per documento: l'altro documento non se n'è accorto.
        assertTrue(other.pageText(0).text.contains("Pagina segreta 1"))
      }
    } finally {
      other.close()
    }
  }

  @Test
  fun theEngineRunsInAnIsolatedProcessThatCannotReadTheAppFiles() = runBlocking {
    val secret = File(context.filesDir, "segreto.txt").apply { writeText("dati dell'app") }
    FluidPdfDocument.open(context, asset("completo.pdf")).use { first ->
      val probe = first.probeForTest(secret.absolutePath)
      log("processo del motore: $probe, app uid ${Process.myUid()} pid ${Process.myPid()}")
      assertNull(probe.loadFailure)
      if (Build.VERSION.SDK_INT >= 28) assertTrue("Process.isIsolated()", probe.isolated)
      assertNotEquals("un uid suo, non quello dell'app", Process.myUid(), probe.uid)
      assertNotEquals(Process.myPid(), probe.pid)
      assertEquals("il file dell'app non si legge", -1, probe.readBytes)
      if (Build.VERSION.SDK_INT >= 29) FluidPdfDocument.open(context, asset("cifrato-aperto.pdf")).use { second ->
        assertNotEquals("un processo per documento", probe.pid, second.probeForTest(secret.absolutePath).pid)
      }
    }
  }

  /**
   * Il contratto dei descrittori ricevuti (richiesta dell'orchestratore, con F8.32): il processo isolato chiude sempre il suo
   * duplicato. Un descrittore proxy come quello della cassaforte (`openProxyFileDescriptor`) chiama `onRelease` solo quando
   * **tutti** i duplicati sono chiusi: chiuso il visore, deve arrivare. Se la lettura comincia a dare `EACCES` (la sezione
   * chiusa) e il motore se ne accorge, il processo chiude il documento e il duplicato subito.
   */
  @Test
  fun theIsolatedProcessAlwaysClosesTheDescriptorItReceived() = runBlocking {
    val bytes = asset("completo.pdf").readBytes()
    val thread = android.os.HandlerThread("F831-proxy").apply { start() }
    val deny = java.util.concurrent.atomic.AtomicBoolean(false)
    val released = java.util.concurrent.CountDownLatch(1)
    val storage = context.getSystemService(android.os.storage.StorageManager::class.java)
    val proxy = storage.openProxyFileDescriptor(android.os.ParcelFileDescriptor.MODE_READ_ONLY,
      object : android.os.ProxyFileDescriptorCallback() {
        override fun onGetSize(): Long = bytes.size.toLong()
        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
          if (deny.get()) throw android.system.ErrnoException("onRead", android.system.OsConstants.EACCES)
          val n = minOf(size.toLong(), bytes.size - offset).toInt().coerceAtLeast(0)
          System.arraycopy(bytes, offset.toInt(), data, 0, n)
          return n
        }
        override fun onRelease() { released.countDown() }
      }, android.os.Handler(thread.looper))
    try {
      val opened = runCatching { FluidPdfDocument.open(context, proxy) }
      log("descrittore proxy nel processo isolato: ${opened.exceptionOrNull() ?: "aperto"}")
      // F8.31c · Stretta: il processo isolato **deve** leggere il descrittore proxy (prima la prova accettava anche il rifiuto).
      val pdf = opened.getOrElse { e -> throw AssertionError("il processo isolato non legge il descrittore proxy: $e", e) }
      assertFalse("dal descrittore, non da una copia", pdf.readsFromCopyForTest)
      assertTrue(pdf.pageText(0).text.contains("Il gatto dorme sul divano."))
      assertEquals(1, pdf.searchPages("gatto").size)
      pdf.render(0, IntSize(300, 424))
      assertEquals(1, pdf.probeForTest("/").openDocuments)
      deny.set(true)
      // Le pagine già lette possono stare nella cache del kernel (la cassaforte le butta alla chiusura, qui restano): se la
      // lettura le trova lì non c'è errore, e conta la chiusura qui sotto.
      val failure = runCatching { pdf.render(3, IntSize(300, 424)) }.exceptionOrNull()
      val probe = pdf.probeForTest("/")
      log("lettura negata: errore=$failure, documenti aperti nel processo=${probe.openDocuments}")
      if (failure != null) assertEquals("il processo isolato ha chiuso il suo duplicato", 0, probe.openDocuments)
      pdf.close()
      assertTrue("chiuso il visore, nessun duplicato resta aperto (onRelease)",
        released.await(5, java.util.concurrent.TimeUnit.SECONDS))
    } finally {
      thread.quitSafely()
    }
  }

  @Test
  fun hostileOutlinesAndHugePagesStayBounded() = runBlocking {
    FluidPdfDocument.open(context, asset("indice-in-cerchio.pdf")).use { pdf ->
      val outline = timed("indice in cerchio") { pdf.outline() }
      val total = outline.sumOf { it.flatten().size }
      log("indice in cerchio: $total voci")
      assertTrue("finito", total in 1..PdfProtocol.MaxOutline)
    }
    FluidPdfDocument.open(context, asset("pagina-enorme.pdf")).use { pdf ->
      assertEquals(IntSize(14400, 14400), pdf.size(0))
      val page = timed("pagina di cinque metri a 2048 px") { pdf.render(0, IntSize(2048, 2048)) }
      log("pagina di cinque metri resa a ${page.width} × ${page.height}")
      // La memoria del visore può ridurre il lato (il bilancio di F8.18, sui dispositivi con poca memoria): mai oltre il chiesto.
      assertTrue(page.width in 1..2048 && page.width == page.height)
    }
  }

  @Test
  fun theViewerRegistryOpensPdfsWithTheIsolatedEngine() = runBlocking {
    FluidViewerRegistry.open(context, FluidViewerSource.of(asset("completo.pdf"), "application/pdf")).use { doc ->
      assertEquals("pdf", doc.type.family)
      val source = (doc.content as FluidViewerContent.Pages).source
      assertTrue(source is FluidPdfDocument)
      assertTrue(doc.details.any { it.label == "Titolo" && it.value == "Relazione di prova" })
    }
    FluidViewerRegistry.open(context, FluidViewerSource.of(asset("password.pdf"), "application/pdf")).use { doc ->
      val source = (doc.content as FluidViewerContent.Pages).source as FluidPdfDocument
      assertTrue("si apre chiuso, e il preset chiede la password", source.locked)
    }
    FluidViewerRegistry.open(context, FluidViewerSource.of(asset("rotto.pdf"), "application/pdf")).use { doc ->
      val unknown = doc.content as FluidViewerContent.Unknown
      assertEquals("Non riesco ad aprirlo.", unknown.notice)
      assertEquals("Non riesco ad aprirlo.", doc.failure?.notice)
    }
    val thumbnail = timed("miniatura dal processo delle miniature") {
      FluidViewerRegistry.thumbnail(context, FluidViewerSource.of(asset("completo.pdf"), "application/pdf"), 256)
    }
    assertNotNull(thumbnail)
    assertEquals(256, maxOf(thumbnail!!.width, thumbnail.height))
  }

  @Test
  fun theAppGetsTheTextForAria() = runBlocking {
    val text = FluidPdfDocument.readText(context, Uri.fromFile(asset("completo.pdf")))
    log("testo per Aria: ${text.text.length} caratteri, ${text.pagesRead}/${text.pageCount} pagine")
    assertTrue(text.text.contains("Il gatto dorme sul divano."))
    assertTrue(text.text.contains("Capitolo tre"))
    assertEquals(5, text.pageCount)
    assertFalse(text.truncated)
    val locked = FluidPdfDocument.readText(context, Uri.fromFile(asset("password.pdf")))
    assertEquals("", locked.text)
    try {
      FluidPdfDocument.readText(context, Uri.fromFile(asset("rotto.pdf")))
      fail("un PDF rotto non ha testo")
    } catch (e: FluidViewerException) {
      assertEquals("Non riesco ad aprirlo.", e.notice)
    }
  }

  /**
   * R6-C2 · Il testo per Aria dalla scoperta vera: il fornitore di questo modulo (`META-INF/services`) e la chiamata
   * pubblica di `FluidViewerText` coi parametri di serie, col motore vero nel processo isolato. Senza «Leggi testo».
   */
  @Test
  fun r6c2AriaGetsTheRealTextThroughDiscovery() = runBlocking {
    assertEquals(listOf(FluidPdfAriaText::class.java), FluidViewerText.pdfProviders.map { it.javaClass })
    val result = timed("testo per Aria dalla scoperta") { FluidViewerText.pdf(context, Uri.fromFile(asset("completo.pdf")), maxChars = 50_000) }
    assertTrue(result.text, result.text.startsWith("[Pagina 1]\n"))
    assertTrue(result.text, result.text.contains("Il gatto dorme sul divano."))
    assertTrue(result.text, result.text.contains("[Pagina 5]"))
    assertEquals(5, result.pageCount)
    // Chiuso dalla password: niente testo, e senza «Leggi testo» NoText.
    try {
      FluidViewerText.pdf(context, Uri.fromFile(asset("password.pdf")), maxChars = 1_000)
      fail("un PDF chiuso non da' testo")
    } catch (e: FluidViewerTextException) {
      assertEquals(FluidViewerTextFailure.NoText, e.failure)
    }
  }
}
