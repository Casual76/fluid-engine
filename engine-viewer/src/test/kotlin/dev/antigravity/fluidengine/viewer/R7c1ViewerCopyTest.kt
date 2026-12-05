package dev.antigravity.fluidengine.viewer

import android.net.Uri
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * R7-C1 (review R7, W1 difetti 1, 2 e 4) · La copia privata di un file lento ([FluidViewerCopy], F8.89) quando qualcosa va
 * storto: il telefono che non scrive la copia, «Annulla» mentre il NAS sta ancora aprendo il file, un flusso che finisce
 * prima del peso promesso. Il NAS è finto ([FluidViewerCopy.openForTest]).
 *
 * Le prove usano solo ciò che c'era già sulla base (`base-r28i`): sulla base cadono sul comportamento, non sulla
 * compilazione. Le frasi nuove e la copia che non si scrive a metà sono in [R7c1ViewerCopyWriteTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R7c1ViewerCopyTest {
  private val context get() = RuntimeEnvironment.getApplication()
  private val copies get() = File(context.cacheDir, "fluid-viewer")

  /** Quello che nell'app chiuderebbe il processo: un'eccezione che esce dal lavoro del visore. */
  private val crashes = CopyOnWriteArrayList<Throwable>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> crashes += e })

  /** Il documento del NAS: circa 78 KB di testo. */
  private val text = "Verbale del condominio, riga di prova.\n".repeat(2_000).toByteArray()
  private val nas = FluidViewerFile(Uri.parse("content://r7c1.nas/share/Verbale.txt"), "Verbale.txt", "text/plain",
    sizeBytes = text.size.toLong())
  private val slow = FluidViewerOptions(sourceMaxCopyBytes = 200_000_000L, copyBeforeOpen = true)

  /** Un flusso del NAS che dice se qualcuno l'ha chiuso. */
  private class TrackedStream(bytes: ByteArray) : InputStream() {
    private val data = ByteArrayInputStream(bytes)
    @Volatile var closed = false
    override fun read(): Int = data.read()
    override fun read(b: ByteArray, off: Int, len: Int): Int = data.read(b, off, len)
    override fun close() { closed = true }
  }

  @Before fun start() {
    copies.deleteRecursively()
    crashes.clear()
  }

  @After fun stop() {
    FluidViewerCopy.openForTest = null
    scope.cancel()
    copies.deleteRecursively()
  }

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val until = System.nanoTime() + millis * 1_000_000
    while (!condition()) {
      assertTrue("Non arriva: $what", System.nanoTime() < until)
      Thread.sleep(5)
    }
  }

  private fun privateCopies(): List<File> = copies.listFiles()?.filter { it.name.startsWith("copy-") }.orEmpty()

  private fun viewer(files: List<FluidViewerFile>) = FluidViewerFiles(context, scope).apply {
    this.files = files
    this.optionsFor = { slow }
  }

  /** La cartella delle copie è un file: il telefono non può creare la copia, come con la memoria piena. */
  private fun blockCopies() {
    copies.deleteRecursively()
    copies.writeText("non una cartella")
  }

  // --- Difetto 1 · La copia che non si scrive ----------------------------------------------------------------------------

  @Test fun `una copia che non si scrive da un file che non si apre, non un'eccezione`() {
    blockCopies()
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) TrackedStream(text) else null }
    val document = try {
      runBlocking { nas.open(context, slow) }
    } catch (e: Throwable) {
      throw AssertionError("L'apertura lancia invece di dire perché il file non si apre: $e", e)
    }
    assertEquals(FluidViewerFailure.Unreadable, document.failure?.failure)
    val unknown = document.content as FluidViewerContent.Unknown
    assertNotNull("La pagina dice perché", unknown.notice)
    document.close()
  }

  @Test fun `nel visore una copia che non si scrive non chiude l'app`() {
    blockCopies()
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) TrackedStream(text) else null }
    val files = viewer(listOf(nas))
    files.content(0)
    val copy = files.copy(0)!!
    copy.start()
    waitFor("il documento, o l'errore che chiuderebbe l'app") { files.document(0) != null || crashes.isNotEmpty() }
    assertTrue("Il lavoro del visore è caduto (nell'app la chiusura): $crashes", crashes.isEmpty())
    val document = files.document(0)!!
    assertEquals(FluidViewerFailure.Unreadable, document.failure?.failure)
    assertNotNull((document.content as FluidViewerContent.Unknown).notice)
    assertEquals(FluidViewerCopyPhase.Done, copy.phase)
    files.closeAll()
  }

  // --- Difetto 2 · «Annulla» mentre il NAS apre il file -----------------------------------------------------------------

  @Test fun `Annulla mentre il NAS apre il file chiude il flusso che arriva dopo`() {
    val opening = CountDownLatch(1)
    val answer = CountDownLatch(1)
    val late = TrackedStream(text)
    val opened = AtomicInteger()
    FluidViewerCopy.openForTest = { file ->
      if (file.uri != nas.uri) null
      else if (opened.incrementAndGet() == 1) {
        // Il NAS lento: il file si apre solo quando la prova lo dice.
        opening.countDown()
        answer.await(10, TimeUnit.SECONDS)
        late
      } else TrackedStream(text)
    }
    val files = viewer(listOf(nas))
    files.content(0)
    val copy = files.copy(0)!!
    copy.start()
    assertTrue("Il NAS non comincia ad aprire", opening.await(10, TimeUnit.SECONDS))
    copy.cancel()
    assertEquals(FluidViewerCopyPhase.Canceled, copy.phase)
    // Il NAS risponde dopo il tocco.
    answer.countDown()
    try {
      waitFor("il flusso chiuso", millis = 3_000) { late.closed }
    } catch (open: AssertionError) {
      throw AssertionError("Il flusso arrivato dopo «Annulla» resta aperto", open)
    }
    waitFor("nessuna copia a metà") { privateCopies().isEmpty() }
    Thread.sleep(100)
    assertNull("Annullato: niente documento", files.document(0))
    assertEquals(FluidViewerCopyPhase.Canceled, copy.phase)
    assertTrue(crashes.toString(), crashes.isEmpty())

    // «Scarica di nuovo» riparte e apre il file.
    copy.start()
    waitFor("il documento dopo «Scarica di nuovo»") { files.document(0) != null }
    assertNull(files.document(0)!!.failure)
    assertEquals(2, opened.get())
    files.closeAll()
  }

  @Test fun `la pagina che esce mentre il NAS apre il file chiude il flusso che arriva dopo`() {
    val opening = CountDownLatch(1)
    val answer = CountDownLatch(1)
    val late = TrackedStream(text)
    FluidViewerCopy.openForTest = { file ->
      if (file.uri != nas.uri) null else {
        opening.countDown()
        answer.await(10, TimeUnit.SECONDS)
        late
      }
    }
    val files = viewer(listOf(nas))
    files.content(0)
    files.copy(0)!!.start()
    assertTrue(opening.await(10, TimeUnit.SECONDS))
    files.closeAll()
    answer.countDown()
    waitFor("il flusso chiuso", millis = 3_000) { late.closed }
    waitFor("nessuna copia a metà") { privateCopies().isEmpty() }
    assertTrue(crashes.toString(), crashes.isEmpty())
  }

  // --- Difetto 4 · La copia più corta del peso promesso --------------------------------------------------------------------

  @Test fun `un flusso che finisce prima del peso promesso non apre la copia a metà`() {
    val promised = nas.copy(sizeBytes = 100L)
    val short = "Prima riga.\nSeco".toByteArray()
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) TrackedStream(short) else null }
    val document = runBlocking { promised.open(context, slow) }
    assertEquals("Una copia di ${short.size} byte su 100 promessi", FluidViewerFailure.Unreadable, document.failure?.failure)
    assertNotNull((document.content as FluidViewerContent.Unknown).notice)
    assertTrue("La copia a metà è cancellata: ${privateCopies()}", privateCopies().isEmpty())
    document.close()
  }

  @Test fun `nel visore la copia corta finisce con il motivo e senza copia`() {
    val promised = nas.copy(sizeBytes = 100L)
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) TrackedStream("Prima riga.\nSeco".toByteArray()) else null }
    val files = viewer(listOf(promised))
    files.content(0)
    val copy = files.copy(0)!!
    copy.start()
    waitFor("il documento") { files.document(0) != null || crashes.isNotEmpty() }
    assertTrue(crashes.toString(), crashes.isEmpty())
    assertEquals(FluidViewerFailure.Unreadable, files.document(0)!!.failure?.failure)
    assertEquals(FluidViewerCopyPhase.Done, copy.phase)
    assertTrue(privateCopies().isEmpty())
    files.closeAll()
  }

  @Test fun `un flusso che dice l'errore solo alla chiusura non apre la copia a metà`() {
    // Come la pipe di un provider chiusa con closeWithError: la lettura finisce come se il file fosse finito, l'errore
    // arriva quando si chiude il flusso.
    val broken = object : InputStream() {
      private val data = ByteArrayInputStream("Prima riga.\nSeco".toByteArray())
      override fun read(): Int = data.read()
      override fun read(b: ByteArray, off: Int, len: Int): Int = data.read(b, off, len)
      override fun close() = throw java.io.IOException("Il NAS ha chiuso la lettura con un errore")
    }
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) broken else null }
    val document = try {
      runBlocking { nas.copy(sizeBytes = null).open(context, slow) }
    } catch (e: Throwable) {
      throw AssertionError("L'apertura lancia invece di dire perché il file non si apre: $e", e)
    }
    assertEquals(FluidViewerFailure.Unreadable, document.failure?.failure)
    assertTrue("La copia a metà è cancellata: ${privateCopies()}", privateCopies().isEmpty())
    document.close()
  }

  @Test fun `senza un peso noto la copia si apre come prima`() {
    val unknownSize = nas.copy(sizeBytes = null)
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) TrackedStream(text) else null }
    val document = runBlocking { unknownSize.open(context, slow) }
    assertNull(document.failure)
    val source: FluidTextSource = (document.content as FluidViewerContent.Text).source
    assertEquals("Verbale del condominio, riga di prova.", runBlocking { source.readLines(0, 1) }.single())
    document.close()
  }
}
