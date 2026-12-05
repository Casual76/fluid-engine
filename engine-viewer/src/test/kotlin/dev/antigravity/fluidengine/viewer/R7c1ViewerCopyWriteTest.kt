package dev.antigravity.fluidengine.viewer

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import dev.antigravity.fluidengine.foundation.FluidLanguage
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * R7-C1 (review R7, W1 difetti 1 e 4) · La copia privata che il telefono non riesce a scrivere **a metà** (una scrittura o
 * la chiusura che falliscono, lo spazio che finisce) e le frasi nuove. Il NAS è finto ([FluidViewerCopy.openForTest]) e
 * anche la copia ([FluidViewerCopy.outputForTest], nuovo con R7-C1: per questo queste prove non girano sulla base).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R7c1ViewerCopyWriteTest {
  private val context get() = RuntimeEnvironment.getApplication()
  private val copies get() = File(context.cacheDir, "fluid-viewer")
  private val crashes = CopyOnWriteArrayList<Throwable>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> crashes += e })

  private val text = "Verbale del condominio, riga di prova.\n".repeat(20_000).toByteArray()
  private val nas = FluidViewerFile(Uri.parse("content://r7c1.nas/share/Verbale.txt"), "Verbale.txt", "text/plain",
    sizeBytes = text.size.toLong())
  private val slow = FluidViewerOptions(sourceMaxCopyBytes = 200_000_000L, copyBeforeOpen = true)
  @Volatile private var sourceClosed = false

  /** Il provider del NAS finto: dice solo il peso ([SizeProvider.size]), il flusso lo dà [FluidViewerCopy.openForTest]. */
  class SizeProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
      MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { size?.let { addRow(arrayOf<Any>(it)) } }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
      @Volatile var size: Long? = null
    }
  }

  private fun source(bytes: ByteArray = text): InputStream = object : InputStream() {
    private val data = ByteArrayInputStream(bytes)
    override fun read(): Int = data.read()
    override fun read(b: ByteArray, off: Int, len: Int): Int = data.read(b, off, len)
    override fun close() { sourceClosed = true }
  }

  /** Una copia che accetta [okBytes] byte, poi lancia [error] (in scrittura, o alla chiusura con [onClose]). */
  private fun failingSink(target: File, okBytes: Long, error: IOException, onClose: Boolean = false): OutputStream =
    object : OutputStream() {
      private val file = FileOutputStream(target)
      private var written = 0L
      override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
      override fun write(b: ByteArray, off: Int, len: Int) {
        if (!onClose && written + len > okBytes) throw error
        file.write(b, off, len)
        written += len
      }
      override fun close() {
        file.close()
        if (onClose) throw error
      }
    }

  @Before fun start() {
    copies.deleteRecursively()
    crashes.clear()
    sourceClosed = false
    SizeProvider.size = null
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) source() else null }
  }

  @After fun stop() {
    FluidViewerCopy.openForTest = null
    FluidViewerCopy.outputForTest = null
    SizeProvider.size = null
    scope.cancel()
    copies.deleteRecursively()
  }

  private fun privateCopies(): List<File> = copies.listFiles()?.filter { it.name.startsWith("copy-") }.orEmpty()

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val until = System.nanoTime() + millis * 1_000_000
    while (!condition()) {
      assertTrue("Non arriva: $what", System.nanoTime() < until)
      Thread.sleep(5)
    }
  }

  private fun openFails(): FluidViewerException {
    val document = runBlocking { nas.open(context, slow) }
    val failure = document.failure ?: throw AssertionError("Il file si è aperto da una copia non scritta")
    assertEquals(failure.notice, (document.content as FluidViewerContent.Unknown).notice)
    assertTrue("La copia a metà è cancellata: ${privateCopies()}", privateCopies().isEmpty())
    assertTrue("Il flusso del NAS è chiuso", sourceClosed)
    document.close()
    return failure
  }

  @Test fun `una scrittura che fallisce a metà dice che il file non si è salvato`() {
    FluidViewerCopy.outputForTest = { failingSink(it, 300_000L, IOException("EIO (I/O error)")) }
    val failure = openFails()
    assertEquals(FluidViewerFailure.Unreadable, failure.failure)
    assertEquals(FluidViewerCopyStrings.current.notSaved, failure.notice)
    assertEquals(FluidViewerErrorStrings.current.copyNotSaved("Verbale.txt"), failure.message)
  }

  @Test fun `il telefono pieno durante la copia ha il suo motivo e la sua frase`() {
    FluidViewerCopy.outputForTest = { failingSink(it, 300_000L, IOException("write failed: ENOSPC (No space left on device)")) }
    val failure = openFails()
    assertEquals(FluidViewerFailure.NoSpace, failure.failure)
    assertEquals(FluidViewerCopyStrings.current.noSpace, failure.notice)
    assertEquals(FluidViewerErrorStrings.current.noSpaceFor("Verbale.txt"), failure.message)
  }

  @Test fun `il telefono pieno alla chiusura della copia ha il suo motivo`() {
    // La chiusura scrive gli ultimi byte: tutto letto, ma la copia non è intera sul disco.
    FluidViewerCopy.outputForTest = { failingSink(it, Long.MAX_VALUE, IOException("close failed: ENOSPC (No space left on device)"), onClose = true) }
    val failure = openFails()
    assertEquals(FluidViewerFailure.NoSpace, failure.failure)
  }

  @Test fun `lo spazio finito si riconosce anche dentro le cause e dall'errno`() {
    assertTrue(fluidViewerNoSpace(IOException("copia", IOException("write failed: ENOSPC (No space left on device)"))))
    assertTrue(fluidViewerNoSpace(IOException("There is not enough space on the disk")))
    assertTrue(fluidViewerNoSpace(IOException("copia", android.system.ErrnoException("write", android.system.OsConstants.ENOSPC))))
    assertFalse(fluidViewerNoSpace(IOException("EIO (I/O error)")))
  }

  @Test fun `nel visore la copia che non si scrive a metà non chiude l'app`() {
    FluidViewerCopy.outputForTest = { failingSink(it, 300_000L, IOException("write failed: ENOSPC (No space left on device)")) }
    val files = FluidViewerFiles(context, scope).apply {
      this.files = listOf(nas)
      this.optionsFor = { slow }
    }
    files.content(0)
    val copy = files.copy(0)!!
    copy.start()
    waitFor("il documento, o l'errore che chiuderebbe l'app") { files.document(0) != null || crashes.isNotEmpty() }
    assertTrue("Il lavoro del visore è caduto: $crashes", crashes.isEmpty())
    val document = files.document(0)!!
    assertEquals(FluidViewerFailure.NoSpace, document.failure?.failure)
    assertEquals(FluidViewerCopyStrings.current.noSpace, (document.content as FluidViewerContent.Unknown).notice)
    assertEquals(FluidViewerCopyPhase.Done, copy.phase)
    assertTrue(privateCopies().isEmpty())
    files.closeAll()
  }

  @Test fun `una copia corta ha la frase dello scaricamento interrotto`() {
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) source("Prima riga.\nSeco".toByteArray()) else null }
    val failure = openFails()
    assertEquals(FluidViewerFailure.Unreadable, failure.failure)
    assertEquals(FluidViewerCopyStrings.current.incomplete, failure.notice)
  }

  @Test fun `una copia corta vale se il provider dice che il file adesso è così`() {
    // Il peso dell'app viene da un elenco vecchio: il file sul NAS è cambiato ed è più corto, ma intero.
    Robolectric.setupContentProvider(SizeProvider::class.java, "r7c1.nas")
    val now = "Il verbale riscritto, più corto.\n".toByteArray()
    SizeProvider.size = now.size.toLong()
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) source(now) else null }
    val copy = FluidViewerCopy(nas, slow.sourceMaxCopyBytes).apply { start() }
    val document = runBlocking {
      fluidOpenAfterCopy(context, nas, copy, slow, null, null, null, documentOwnsCopy = true)
    }
    assertNull(document.failure)
    val lines: FluidTextSource = (document.content as FluidViewerContent.Text).source
    assertEquals("Il verbale riscritto, più corto.", runBlocking { lines.readLines(0, 1) }.single())
    assertEquals("Il peso ora è quello vero", now.size.toLong(), copy.totalBytes)
    assertEquals(1f, copy.fraction)
    document.close()

    // Se il provider dice ancora il peso di prima, la copia è a metà.
    SizeProvider.size = text.size.toLong()
    FluidViewerCopy.openForTest = { if (it.uri == nas.uri) source(now) else null }
    val again = runBlocking { nas.open(context, slow) }
    assertEquals(FluidViewerCopyStrings.current.incomplete, again.failure?.notice)
    again.close()
  }

  @Test fun `le frasi nuove in italiano e in inglese`() {
    val it = FluidViewerCopyStrings.of(FluidLanguage.Italian)
    val en = FluidViewerCopyStrings.of(FluidLanguage.English)
    assertEquals("Non c'è abbastanza spazio libero per scaricare il file.", it.noSpace)
    assertEquals("There isn't enough free space to download the file.", en.noSpace)
    assertEquals("Il file non si è potuto salvare sul telefono per aprirlo.", it.notSaved)
    assertEquals("The file couldn't be saved on this device to open it.", en.notSaved)
    assertEquals("Lo scaricamento si è interrotto: è arrivata solo una parte del file.", it.incomplete)
    assertEquals("The download stopped: only part of the file arrived.", en.incomplete)
    val itErrors = FluidViewerErrorStrings.of(FluidLanguage.Italian)
    val enErrors = FluidViewerErrorStrings.of(FluidLanguage.English)
    assertEquals("Copia non salvata: Verbale.txt", itErrors.copyNotSaved("Verbale.txt"))
    assertEquals("The copy couldn’t be saved: Verbale.txt", enErrors.copyNotSaved("Verbale.txt"))
    assertEquals("Spazio libero insufficiente per la copia: Verbale.txt", itErrors.noSpaceFor("Verbale.txt"))
    assertEquals("Not enough free space for the copy: Verbale.txt", enErrors.noSpaceFor("Verbale.txt"))
    assertEquals("NoSpace", FluidViewerFailure.NoSpace.toString())
    assertNotEquals(FluidViewerFailure.Unreadable, FluidViewerFailure.NoSpace)
  }
}
