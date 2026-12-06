package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * F8.100 · Le regole nuove della ripresa (E-74) che usano firme nuove, e non si compilano sulla base:
 * - `FluidShareInFiles.completeCopies`, le copie complete della cartella d'arrivo secondo l'indice;
 * - due tentativi sullo stesso file che finiscono tutti e due: una copia sola, quella pubblicata per prima;
 * - il formato dell'indice: gli Uri strani passano, i nomi che non sono copie no.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p100ShareInTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val policy = FluidShareInPolicy()

  @Before fun start() {
    Robolectric.setupContentProvider(F8p100OtherApp::class.java, F8p100OtherApp.Authority)
    F8p100OtherApp.reset()
  }

  private fun share(vararg names: String): Intent {
    val uris = names.map { F8p100OtherApp.uri(it) }
    return Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")
      .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      .also { it.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { u -> addItem(ClipData.Item(u)) } } }
  }

  private fun newFolder(): File = File(FluidShareInFiles.sessionPath(File(context.filesDir, "arrivi-f8p100-firme")))

  private fun received(intent: Intent, folder: File): FluidShareInState =
    FluidShareInState(policy).also { runBlocking { it.receive(context, intent, folder) } }

  @Test fun completeCopiesListsTheVerifiedCopiesInOrder() {
    val folder = newFolder()
    F8p100OtherApp.broken += "b.jpg"
    received(share("c.jpg", "b.jpg", "a.jpg"), folder)
    assertEquals("nell'ordine della lista, senza quella non arrivata", listOf("c.jpg", "a.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    assertTrue("l'indice c'è, e non è una copia", File(folder, FluidShareInIndexName).isFile)
    // L'app sposta una copia: per l'engine non c'è più.
    File(folder, "c.jpg").renameTo(File(folder.parentFile, "spostata.jpg"))
    assertEquals(listOf("a.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    // Una copia cambiata (un altro peso) non è più quella verificata.
    File(folder, "a.jpg").appendBytes(byteArrayOf(1))
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
    assertTrue("una cartella che non c'è non ha copie", FluidShareInFiles.completeCopies(File(folder, "niente")).isEmpty())
  }

  @Test fun twoAttemptsThatBothFinishKeepOneCopy() {
    val folder = newFolder().apply { mkdirs() }
    val files = (runBlocking { FluidShareIn.read(context, share("b.jpg"), policy) } as FluidIncoming.Files).files
    // Il primo tentativo legge tutto e si ferma prima della fine; intanto il secondo copia e pubblica.
    val started = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val whole = F8p100OtherApp.content("b.jpg")
    val slow = FluidCopyIo({
      FluidIncomingStream(object : InputStream() {
        var sent = 0
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (sent == whole.size) {
            started.countDown()
            gate.await(5, TimeUnit.SECONDS)
            return -1
          }
          val n = minOf(len, whole.size - sent)
          System.arraycopy(whole, sent, b, off, n)
          sent += n
          return n
        }
      }, null) {}
    }, { Long.MAX_VALUE })
    var slowResult: List<FluidCopiedFile>? = null
    val job = CoroutineScope(Dispatchers.IO).launch { slowResult = fluidCopyIncoming(slow, files, policy, folder, {}) }
    assertTrue(started.await(5, TimeUnit.SECONDS))
    val fast = runBlocking { fluidCopyIncoming(FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }), files, policy, folder, {}) }
    gate.countDown()
    runBlocking { job.join() }
    assertEquals(File(folder, "b.jpg"), fast.single().file)
    assertEquals("il secondo a finire tiene la copia del primo", File(folder, "b.jpg"), slowResult!!.single().file)
    assertEquals("una copia sola, nessun «b (2)»", listOf("b.jpg"), folder.list()!!.filter { !it.startsWith(".") })
    assertTrue("nessun pezzo resta", folder.list()!!.none { it.startsWith(FluidShareInPartPrefix) })
    assertArrayEquals(whole, File(folder, "b.jpg").readBytes())
  }

  @Test fun theIndexKeepsStrangeUrisAndRefusesNamesThatAreNotCopies() {
    val uri = "content://com.altra.app/a b\tc\nd%20é/€?x=1&y=#z"
    val entry = FluidIndexEntry(3, uri, "Pagella (2) 東京.pdf", 1234L, "$FluidShareInPartPrefix" + "0123456789abcdef")
    val back = FluidIndexEntry.parse(entry.line())!!
    assertEquals(listOf(3, uri, "Pagella (2) 東京.pdf", 1234L, entry.part), listOf(back.position, back.uri, back.name, back.bytes, back.part))
    // F8.108 · Il formato 2 ha sette campi: in più lo stato della voce e l'impronta.
    assertTrue("una riga sola, senza a capo né tabulazioni in più", '\n' !in entry.line() && entry.line().count { it == '\t' } == 6)
    assertNull(FluidIndexEntry.parse(FluidIndexEntry(0, uri, "../fuori.jpg", 1L).line()))
    assertNull(FluidIndexEntry.parse(FluidIndexEntry(0, uri, FluidShareInIndexName, 1L).line()))
    assertNull(FluidIndexEntry.parse(FluidIndexEntry(0, uri, "a.jpg", 1L, "../a.jpg").line()))
    assertNull(FluidIndexEntry.parse("0\turi\ta.jpg\t-5\t"))
    // Un indice scritto e riletto.
    val folder = newFolder().apply { mkdirs() }
    fluidWriteIndex(folder, listOf(entry, FluidIndexEntry(0, "content://x/y", "y.jpg", 9L)), { java.io.FileOutputStream(it) })
    val read = fluidReadIndex(folder)
    assertTrue(read.readable)
    assertEquals(listOf("Pagella (2) 東京.pdf", "y.jpg"), read.entries.map { it.name })
    assertTrue("il temporaneo non resta", !File(folder, FluidShareInIndexTemp).exists())
  }
}
