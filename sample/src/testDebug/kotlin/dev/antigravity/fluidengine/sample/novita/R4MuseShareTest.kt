@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.text.MeasuredText
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.F8p10LayoutCallback
import android.print.F8p10WriteCallback
import android.print.PageRange
import android.print.PrintAttributes
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.output.FluidDocumentPrintAdapter
import dev.antigravity.fluidengine.ui.fluid.output.FluidPdf
import dev.antigravity.fluidengine.ui.fluid.output.FluidPdfFilePrintAdapter
import dev.antigravity.fluidengine.ui.fluid.output.FluidPdfStyle
import dev.antigravity.fluidengine.ui.fluid.output.fluidPdfDocument
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidCopyCheck
import dev.antigravity.fluidengine.ui.fluid.share.FluidCopyChoice
import dev.antigravity.fluidengine.ui.fluid.share.FluidCopyOption
import dev.antigravity.fluidengine.ui.fluid.share.FluidPrepareCopyTags
import dev.antigravity.fluidengine.ui.fluid.share.FluidPreparedCopy
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareCopyOptions
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareOutcome
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.fluid.share.fluidSaveCopy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * R4 · I rilievi di Muse sulla condivisione e sulla stampa (pacchetto B dello smistamento, nn. 14–18, e due rischi del
 * paragrafo 4 su R2-F4):
 * - 14: una riga «etichetta — valore» col **valore** piu' alto di una pagina si spezza fra le righe del valore;
 * - 15: una stampa annullata si ferma al pezzo dopo e risponde «annullata» subito, non a lavoro finito;
 * - 16: dopo una rotazione il foglio riusa la copia del file gia' fatta, senza una seconda copia nella cache;
 * - 17: dopo una rotazione la pagina «Opzioni» resta aperta con la scelta non ancora confermata;
 * - 18: mentre «Salva in File» scrive, il foglio dice «Salvo…» e niente lo chiude; finito, l'esito arriva;
 * - R2-F4: una copia col documento da stampare tiene «Stampa» dopo la rotazione, e una copia enorme non va nel `Bundle`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R4MuseShareTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = compose.activity

  @Before fun start() {
    Robolectric.setupContentProvider(F8p10OtherApp::class.java, F8p10OtherApp.Authority)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidShareFiles.overrideUrisForTesting(null)
    File(compose.activity.filesDir, "r4-muse-b").deleteRecursively()
  }

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

  private fun waitForTag(tag: String, millis: Long = 5_000) = compose.waitUntil(millis) { exists(tag) }

  private fun tap(tag: String) {
    waitForTag(tag)
    compose.onNodeWithTag(tag).performTouchInput { click() }
    compose.waitForIdle()
  }

  private fun hasText(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  private fun enabled(tag: String) = runCatching { compose.onNodeWithTag(tag).assertIsEnabled() }.isSuccess

  private fun nextIntent(): Intent? = shadowOf(compose.activity).nextStartedActivity

  /** «Altre app…» e l'Uri che parte col foglio di Android. */
  private fun sentStream(): Uri {
    tap(FluidShareSheetTags.MoreApps)
    val chooser = nextIntent()!!
    @Suppress("DEPRECATION")
    val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    @Suppress("DEPRECATION")
    return send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
  }

  // --- 14 · Il PDF: una riga col valore piu' alto di una pagina ------------------------------------------------------

  /** Una tela che scrive davvero e intanto registra ogni testo: dove (in punti della pagina) e che cosa. */
  private class TextCanvas(bitmap: Bitmap) : Canvas(bitmap) {
    class Run(val text: String, val top: Float, val bottom: Float)
    val runs = ArrayList<Run>()
    private val matrix = Matrix()

    private fun record(text: CharSequence, y: Float, paint: Paint) {
      @Suppress("DEPRECATION") getMatrix(matrix)
      val pts = floatArrayOf(0f, y)
      matrix.mapPoints(pts)
      val scale = FloatArray(9).also(matrix::getValues)[Matrix.MSCALE_Y]
      val metrics = paint.fontMetrics
      runs += Run(text.toString(), pts[1] + metrics.ascent * scale, pts[1] + metrics.descent * scale)
    }

    override fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: Paint) {
      record(String(text, index, count), y, paint); super.drawText(text, index, count, x, y, paint)
    }
    override fun drawText(text: String, x: Float, y: Float, paint: Paint) { record(text, y, paint); super.drawText(text, x, y, paint) }
    override fun drawText(text: String, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
      record(text.substring(start, end), y, paint); super.drawText(text, start, end, x, y, paint)
    }
    override fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
      record(text.subSequence(start, end), y, paint); super.drawText(text, start, end, x, y, paint)
    }
    override fun drawTextRun(text: CharArray, index: Int, count: Int, contextIndex: Int, contextCount: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) {
      record(String(text, index, count), y, paint); super.drawTextRun(text, index, count, contextIndex, contextCount, x, y, isRtl, paint)
    }
    override fun drawTextRun(text: CharSequence, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) {
      record(text.subSequence(start, end), y, paint); super.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint)
    }
    override fun drawTextRun(text: MeasuredText, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) {
      runs += Run("<misurato>", y, y); super.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint)
    }
  }

  @Test fun aValueTallerThanAPageBreaksBetweenItsLines() {
    // Muse 14: `row("Commento", testoLunghissimo)`. Prima i soli punti di taglio erano i fondi delle righe dell'etichetta
    // e del dettaglio: il valore si tagliava al bordo della pagina, a meta' riga, e la riga tagliata usciva su due pagine.
    val value = (1..900).joinToString(" ") { "v$it" }
    val document = fluidPdfDocument("Commenti", locale = Locale.ITALY) { row("Commento", value) }
    val layout = FluidPdf.layout(document)
    assertTrue("piu' pagine: ${layout.pageCount}", layout.pageCount >= 2)
    val size = document.pageSize
    val contentTop = document.marginPt
    val contentBottom = size.heightPt - document.marginPt
    val seen = ArrayList<String>()
    for (page in 1..layout.pageCount) {
      val bitmap = Bitmap.createBitmap(size.widthPt, size.heightPt, Bitmap.Config.ARGB_8888)
      val canvas = TextCanvas(bitmap)
      canvas.drawColor(AndroidColor.WHITE)
      layout.draw(page, canvas)
      bitmap.recycle()
      for (run in canvas.runs.filter { it.text != "Commenti" && !it.text.startsWith("Pagina ") }) {
        assertTrue("«${run.text}» a pagina $page sopra il margine: ${run.top}", run.top >= contentTop - 0.5f)
        assertTrue("«${run.text}» a pagina $page sotto il margine: ${run.bottom} > $contentBottom", run.bottom <= contentBottom + 0.5f)
        seen += run.text.split(' ', '\n').filter { it.startsWith("v") }
      }
    }
    assertEquals("ogni parola una volta sola", seen.distinct().size, seen.size)
    assertEquals("tutte le parole ci sono", 900, seen.distinct().size)
  }

  // --- 15 · La stampa annullata ------------------------------------------------------------------------------------

  private val a4 = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()

  private val long = "Lo studente partecipa con interesse e continuità, interviene in modo pertinente e rispetta le " +
    "consegne, e nel secondo periodo cura l'esposizione orale."

  @Test fun aCancelledPdfCopyStopsAtTheNextPieceAndAnswersAtOnce() {
    // Una copia lenta (200 pezzi da 1 KB, 20 ms l'uno: quattro secondi). Annullata dopo i primi pezzi, prima rispondeva
    // solo a copia finita, e la copia arrivava in fondo.
    val written = AtomicInteger(0)
    val adapter: FluidPdfFilePrintAdapter = FluidPdfFilePrintAdapter("Prova") { out ->
      repeat(200) {
        out.write(ByteArray(1024))
        written.incrementAndGet()
        Thread.sleep(20)
      }
    }
    val file = File(compose.activity.cacheDir, "r4-stampa-annullata.pdf")
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
    val write = F8p10WriteCallback()
    val signal = CancellationSignal()
    compose.runOnUiThread {
      adapter.onStart()
      adapter.onWrite(arrayOf(PageRange.ALL_PAGES), pfd, signal, write)
    }
    val waitStart = System.nanoTime()
    while (written.get() < 3 && System.nanoTime() - waitStart < 10_000_000_000L) Thread.sleep(5)
    assertTrue("la copia e' partita", written.get() >= 3)
    signal.cancel()
    val atCancel = written.get()
    assertTrue("la risposta arriva subito, non a copia finita", write.done.await(1_500, TimeUnit.MILLISECONDS))
    assertTrue("annullata", write.cancelled)
    Thread.sleep(200)
    assertEquals("una risposta sola", 1, write.answers)
    assertTrue("la copia si ferma al pezzo dopo: $atCancel all'annullamento, ${written.get()} alla fine", written.get() <= atCancel + 1)
    compose.runOnUiThread { adapter.onFinish() }
    pfd.close()
  }

  @Test fun aCancelledLayoutAnswersBeforeTheLayoutEnds() {
    // Un documento lungo da impaginare: annullato a lavoro iniziato, prima rispondeva solo a impaginazione finita.
    val document = fluidPdfDocument("Prova di stampa", locale = Locale.ITALY) { repeat(1_500) { paragraph("$long $long") } }
    val adapter: FluidDocumentPrintAdapter = FluidDocumentPrintAdapter(compose.activity, document, "Prova di stampa", FluidPdfStyle.Default, null)
    val signal = CancellationSignal()
    val cancelled = F8p10LayoutCallback()
    compose.runOnUiThread {
      adapter.onStart()
      adapter.onLayout(null, a4, signal, cancelled, null)
    }
    Thread.sleep(10)
    val cancelAt = System.nanoTime()
    signal.cancel()
    assertTrue(cancelled.done.await(120, TimeUnit.SECONDS))
    val cancelMillis = (System.nanoTime() - cancelAt) / 1_000_000
    assertTrue("annullata: ${cancelled.info?.pageCount} pagine", cancelled.cancelled)

    // La stessa impaginazione intera, per misura: l'annullata deve rispondere in molto meno.
    val full = F8p10LayoutCallback()
    val fullAt = System.nanoTime()
    compose.runOnUiThread { adapter.onLayout(null, a4, CancellationSignal(), full, null) }
    assertTrue(full.done.await(120, TimeUnit.SECONDS))
    val fullMillis = (System.nanoTime() - fullAt) / 1_000_000
    assertNotNull("intera: ${full.failure}", full.info)
    assertTrue("l'annullata risponde in $cancelMillis ms, l'intera dura $fullMillis ms", cancelMillis * 4 < fullMillis)
    Thread.sleep(100)
    assertEquals("una risposta sola", 1, cancelled.answers)
    compose.runOnUiThread { adapter.onFinish() }
  }

  // --- 16 · La copia da condividere dopo una rotazione ----------------------------------------------------------------

  /** Il provider finto: sul JVM di Windows il `FileProvider` vero non trova le sue radici. */
  private fun fakeUris() = FluidShareFiles.overrideUrisForTesting { file ->
    Uri.parse("content://${F8p10OtherApp.Authority}/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
  }

  private fun appFile(name: String, size: Int): File =
    File(context.filesDir, "r4-muse-b/$name").also { file ->
      file.parentFile?.mkdirs()
      file.writeBytes(ByteArray(size) { (it % 251).toByte() })
    }

  @Test fun theStagedCopyIsReusedAfterARotation() {
    // Muse 16: prima ogni rotazione ricopiava il file in una cartella nuova, e la copia di prima restava orfana in cache.
    fakeUris()
    val photo = appFile("Fiori.jpg", 300_000)
    val item = FluidShareItem.file(context, photo, "image/jpeg", title = "1 foto")
    val root = FluidShareFiles.root(context)
    val before = root.listFiles()?.map { it.name }?.toSet().orEmpty()
    val restoration = StateRestorationTester(compose)
    restoration.setContent { Hosted { FluidShareSheet(item, onDismissRequest = {}) } }
    waitForTag(FluidShareSheetTags.MoreApps)
    val staged = root.listFiles()!!.map { it.name }.toSet() - before
    assertEquals("una copia: $staged", 1, staged.size)
    restoration.emulateSavedInstanceStateRestore()
    compose.waitForIdle()
    waitForTag(FluidShareSheetTags.MoreApps)
    val after = root.listFiles()!!.map { it.name }.toSet() - before
    assertEquals("dopo la rotazione ancora una copia sola: $after", staged, after)
    val uri = sentStream()
    assertEquals("parte la copia di prima", staged.single(), uri.pathSegments[1])
    assertTrue(photo.readBytes().contentEquals(File(File(root, staged.single()), "Fiori.jpg").readBytes()))
  }

  // --- 17 · La pagina «Opzioni» dopo una rotazione --------------------------------------------------------------------

  private fun pngItem(): FluidShareItem =
    FluidShareItem.file(F8p10OtherApp.uri("foto.jpg"), "Voto di matematica.png", "image/png", 245L * 1024, title = "Voto di matematica")

  private val strippedUri: Uri get() = F8p10OtherApp.uri("senza-posizione.jpg")

  private fun strippedOptions(prepared: MutableList<FluidCopyChoice>) = FluidShareCopyOptions(
    prepare = { choice ->
      prepared += choice
      val kept = choice.includes("posizione")
      val item = if (kept) pngItem().copy(detail = "Posizione inclusa") else
        FluidShareItem.file(strippedUri, "Voto di matematica.png", "image/png", 200L * 1024, title = "Voto di matematica").copy(detail = "Senza posizione")
      FluidPreparedCopy(item, listOf(FluidCopyCheck("Posizione", if (kept) "presente" else "tolta", option = "posizione")))
    },
    options = listOf(FluidCopyOption("posizione", "Posizione")),
  )

  @Test fun theOptionsPageAndTheUnconfirmedChoiceSurviveARotation() {
    // Muse 17: «Posizione» spenta nella pagina «Opzioni» e non ancora confermata. Prima, dopo la rotazione, la pagina si
    // chiudeva e la modifica si perdeva.
    val prepared = mutableListOf<FluidCopyChoice>()
    val options = strippedOptions(prepared)
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      Hosted { FluidShareSheet(pngItem().copy(detail = "Posizione inclusa"), onDismissRequest = {}, copyOptions = options) }
    }
    tap(FluidShareSheetTags.Options)
    compose.waitUntil(3_000) { enabled(FluidPrepareCopyTags.Done) }
    tap(FluidPrepareCopyTags.option("posizione"))
    compose.waitUntil(3_000) { hasText("tolta") }
    restoration.emulateSavedInstanceStateRestore()
    compose.waitForIdle()
    waitForTag(FluidPrepareCopyTags.Page, millis = 3_000)
    compose.waitUntil(3_000) { hasText("tolta") }
    compose.waitUntil(3_000) { enabled(FluidPrepareCopyTags.Done) }
    assertFalse("la posizione resta tolta: ${prepared.last()}", prepared.last().includes("posizione"))
    tap(FluidPrepareCopyTags.Done)
    compose.waitUntil(3_000) { hasText("Senza posizione") }
    assertEquals("parte la copia senza posizione", strippedUri, sentStream())
  }

  // --- 18 · «Salva in File» mentre scrive ------------------------------------------------------------------------------

  @Test fun whileSavingNothingClosesTheSheetAndTheOutcomeArrives() {
    // Muse 18: prima un «Salva in File» lento non diceva niente, e la «x», il back o un'altra azione chiudevano il
    // foglio: il file si finiva di scrivere, ma l'esito non arrivava a nessuno.
    val target = Uri.parse("content://r4.salva.prova/Nota.txt")
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val sink = ByteArrayOutputStream()
    val slow = object : OutputStream() {
      override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
      override fun write(b: ByteArray, off: Int, len: Int) {
        started.countDown()
        release.await(20, TimeUnit.SECONDS)
        sink.write(b, off, len)
      }
    }
    shadowOf(context.contentResolver).registerOutputStream(target, slow)
    var dismissed = 0
    val outcomes = mutableListOf<FluidShareOutcome>()
    var item by mutableStateOf<FluidShareItem?>(FluidShareItem.text("Una nota da salvare", title = "Nota"))
    compose.setContent {
      Hosted { FluidShareSheet(item, onDismissRequest = { dismissed++; item = null }, onShared = { outcomes += it }) }
    }
    try {
      tap(FluidShareSheetTags.Save)
      val request = shadowOf(compose.activity).nextStartedActivityForResult
      assertNotNull("il selettore dei documenti", request)
      assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
      compose.runOnUiThread { shadowOf(compose.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(target)) }
      // Il salvataggio parte in una coroutine del thread principale: aspettarlo bloccando quel thread non lo farebbe
      // partire mai. `waitUntil` fa girare il thread principale mentre aspetta.
      compose.waitUntil(5_000) { started.count == 0L }
      compose.waitUntil(3_000) { hasText("Salvo…") }
      // La «x», il back e un'altra azione: niente chiude il foglio, niente secondo esito.
      compose.onNodeWithTag(FluidShareSheetTags.Close).performTouchInput { click() }
      compose.waitForIdle()
      compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
      compose.waitForIdle()
      tap(FluidShareSheetTags.Copy)
      assertEquals("il foglio resta aperto mentre salva", 0, dismissed)
      assertTrue("nessun esito mentre salva: $outcomes", outcomes.isEmpty())
    } finally {
      release.countDown()
    }
    // R6-C1: la scrittura finisce nella sessione dell'attività (`Dispatchers.Main` del ViewModel), fuori dall'orologio di
    // Compose: il looper principale e le notifiche dello snapshot si fanno girare a mano, come in `R5c2RecreateTest`.
    compose.waitUntil(5_000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      outcomes.any { it is FluidShareOutcome.Saved }
    }
    compose.waitUntil(5_000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      dismissed == 1
    }
    assertEquals("un esito solo", 1, outcomes.size)
    assertEquals("Una nota da salvare", sink.toString(Charsets.UTF_8.name()))
  }

  // --- R2-F4 · I rischi del paragrafo 4: «Stampa» dopo la rotazione, il Bundle --------------------------------------

  @Test fun aCopyWithItsPrintDocumentKeepsPrintAfterARotation() {
    // Prima la copia si salvava senza il documento da stampare: dopo la rotazione «Stampa» spariva. Ora una copia col
    // documento non si salva, e il foglio la rifa' dalla scelta.
    val document = fluidPdfDocument("Archivio", locale = Locale.ITALY) { paragraph("Indice dell'archivio") }
    val archive = FluidShareItem.file(F8p10OtherApp.uri("nota.txt"), "Archivio.zip", "application/zip", 2_048L, title = "Archivio")
    val prepared = AtomicInteger(0)
    val options = FluidShareCopyOptions(
      prepare = { _ ->
        prepared.incrementAndGet()
        FluidPreparedCopy(archive.copy(print = document, detail = "Senza posizione"), listOf(FluidCopyCheck("Posizione", "tolta", option = "posizione")))
      },
      options = listOf(FluidCopyOption("posizione", "Posizione", included = false)),
    )
    val restoration = StateRestorationTester(compose)
    restoration.setContent { Hosted { FluidShareSheet(archive, onDismissRequest = {}, copyOptions = options) } }
    waitForTag(FluidShareSheetTags.Print)
    restoration.emulateSavedInstanceStateRestore()
    compose.waitForIdle()
    waitForTag(FluidShareSheetTags.MoreApps)
    waitForTag(FluidShareSheetTags.Print, millis = 3_000)
    assertTrue("la copia si rifa' dalla scelta: ${prepared.get()}", prepared.get() >= 2)
  }

  @Test fun aCopyWithHugeFieldsStaysOutOfTheBundle() {
    // Prima il tetto valeva solo per `text`: una nota o un titolo enormi andavano nel Bundle e lo facevano sforare.
    val small = FluidPreparedCopy(FluidShareItem.text("Una nota", title = "Nota").copy(detail = "Senza posizione"), emptyList())
    assertNotNull("una copia normale si salva", fluidSaveCopy(small))
    val huge = FluidPreparedCopy(FluidShareItem.text("Una nota", title = "Nota").copy(detail = "a".repeat(30_000)), emptyList())
    assertNull("una nota enorme non va nel Bundle", fluidSaveCopy(huge))
    val checks = FluidPreparedCopy(FluidShareItem.text("Una nota", title = "Nota"), List(400) { FluidCopyCheck("Verifica $it", "x".repeat(100)) })
    assertNull("nemmeno quattrocento verifiche lunghe", fluidSaveCopy(checks))
  }
}
