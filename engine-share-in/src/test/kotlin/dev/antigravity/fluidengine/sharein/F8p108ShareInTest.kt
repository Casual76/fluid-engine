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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * F8.108 · Le regole nuove che usano firme nuove, e non si compilano sulla base:
 * - E-80 · la voce «si scrive» nell'indice prima del primo byte; il pezzo verificato (peso e impronta) che si riprende
 *   senza l'altra app; quello che non combacia più, che resta; quello a metà, che si toglie; il formato 2 dell'indice e la
 *   lettura di quello della R28;
 * - E-79 · `FluidShareInFiles.release`: le voci tolte, i file mai toccati, il rilascio ripetuto o di un file estraneo, e la
 *   copia spostata dall'app che torna col suo nome.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p108ShareInTest {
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

  private fun newFolder(): File = File(FluidShareInFiles.sessionPath(File(context.filesDir, "arrivi-f8p108-firme")))

  private fun received(intent: Intent, folder: File): FluidShareInState =
    FluidShareInState(policy).also { runBlocking { it.receive(context, intent, folder) } }

  private fun uri(name: String) = F8p100OtherApp.uri(name).toString()

  private fun sha(bytes: ByteArray): String = fluidHex(MessageDigest.getInstance("SHA-256").digest(bytes))

  private fun write(folder: File, vararg entries: FluidIndexEntry) = fluidWriteIndex(folder, entries.toList()) { FileOutputStream(it) }

  private fun opens(name: String) = F8p100OtherApp.opened.count { it == name }

  private fun pieces(folder: File): List<String> = folder.list().orEmpty().filter { it.startsWith(FluidShareInPartPrefix) }.sorted()

  // --- E-80 · L'identità del pezzo prima di scriverlo --------------------------------------------------------------

  @Test fun thePieceIsInTheIndexBeforeItsFirstByte() {
    val folder = newFolder().apply { mkdirs() }
    val files = (runBlocking { FluidShareIn.read(context, share("b.jpg"), policy) } as FluidIncoming.Files).files
    val reading = CountDownLatch(1)
    val gate = CountDownLatch(1)
    var seen: List<FluidIndexEntry>? = null
    var pieceAtFirstRead: List<String>? = null
    val stuck = FluidCopyIo({
      FluidIncomingStream(object : InputStream() {
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (seen == null) {
            seen = fluidReadIndex(folder).entries
            pieceAtFirstRead = pieces(folder)
            reading.countDown()
          }
          gate.await(5, TimeUnit.SECONDS)
          b.fill(1, off, off + len)
          return len
        }
      }, null) {}
    }, { Long.MAX_VALUE })
    val job = CoroutineScope(Dispatchers.IO).launch { fluidCopyIncoming(stuck, files, policy, folder, {}) }
    assertTrue(reading.await(5, TimeUnit.SECONDS))
    val entry = seen!!.single()
    assertEquals("la voce «si scrive», prima del primo byte", FluidIndexState.Writing, entry.state)
    assertEquals(listOf(0, uri("b.jpg"), 3072L), listOf(entry.position, entry.uri, entry.bytes))
    assertEquals("la voce nomina il pezzo che si scrive", pieceAtFirstRead, listOf(entry.part))
    job.cancel()
    gate.countDown()
    runBlocking { job.join() }
    assertTrue("annullato: il pezzo si toglie", pieces(folder).isEmpty())
    assertTrue("e poi la sua voce", fluidReadIndex(folder).entries.isEmpty())
  }

  // --- E-80 · Il recupero dopo una morte -----------------------------------------------------------------------------

  @Test fun aVerifiedPieceIsResumedWithoutTheSender() {
    val folder = newFolder().apply { mkdirs() }
    val a = F8p100OtherApp.content("a.jpg")
    val b = F8p100OtherApp.content("b.jpg")
    File(folder, "a.jpg").writeBytes(a)
    val part = FluidShareInPartPrefix + "00000000000000c1"
    File(folder, part).writeBytes(b)
    // La morte fra la voce verificata (col peso e l'impronta) e la rinomina.
    write(folder,
      FluidIndexEntry(0, uri("a.jpg"), "a.jpg", a.size.toLong(), null, FluidIndexState.Complete, sha(a)),
      FluidIndexEntry(1, uri("b.jpg"), "b.jpg", b.size.toLong(), part, FluidIndexState.Verified, sha(b)))
    F8p100OtherApp.refuseAll()
    val again = received(share("a.jpg", "b.jpg"), folder)
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertArrayEquals(b, File(folder, "b.jpg").readBytes())
    assertEquals("senza riaprire l'altra app", 0, opens("b.jpg"))
    assertTrue("il pezzo ha preso il nome", pieces(folder).isEmpty())
    assertEquals(listOf(FluidIndexState.Complete, FluidIndexState.Complete), fluidReadIndex(folder).entries.map { it.state })
    assertEquals("l'impronta resta nella voce", sha(b), fluidReadIndex(folder).entries.single { it.name == "b.jpg" }.sha256)
  }

  @Test fun aVerifiedPieceThatNoLongerMatchesIsKeptAndNeverPublished() {
    val folder = newFolder().apply { mkdirs() }
    val b = F8p100OtherApp.content("b.jpg")
    val changed = b.copyOf().also { it[100] = (it[100] + 1).toByte() }
    val part = FluidShareInPartPrefix + "00000000000000c2"
    File(folder, part).writeBytes(changed)
    write(folder, FluidIndexEntry(0, uri("b.jpg"), "b.jpg", b.size.toLong(), part, FluidIndexState.Verified, sha(b)))
    F8p100OtherApp.refuseAll()
    val again = received(share("b.jpg"), folder)
    assertFalse("il peso giusto con l'impronta sbagliata non è la copia verificata", again.copies.single().ok)
    assertArrayEquals("il pezzo resta com'è: l'esito non si sa", changed, File(folder, part).readBytes())
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
    assertFalse(File(folder, "b.jpg").exists())
    // Il permesso torna: la copia nuova è verificata, e il pezzo incerto se ne va.
    F8p100OtherApp.reset()
    val third = received(share("b.jpg"), folder)
    assertTrue(third.copies.single().ok)
    assertArrayEquals(b, File(folder, "b.jpg").readBytes())
    assertTrue("il pezzo incerto se ne va: ${pieces(folder)}", pieces(folder).isEmpty())
    assertTrue(fluidReadIndex(folder).entries.all { it.state == FluidIndexState.Complete })
  }

  @Test fun aHalfPieceGoesAwayAndAnUncertainOneStays() {
    val folder = newFolder().apply { mkdirs() }
    val half = FluidShareInPartPrefix + "00000000000000d1"
    val unknown = FluidShareInPartPrefix + "00000000000000d2"
    val missing = FluidShareInPartPrefix + "00000000000000d3"
    File(folder, half).writeBytes(ByteArray(1000) { 1 })
    File(folder, unknown).writeBytes(ByteArray(1000) { 2 })
    write(folder,
      // a: 1000 byte su 3072 attesi, a metà.
      FluidIndexEntry(0, uri("a.jpg"), "", 3072L, half, FluidIndexState.Writing),
      // b: il peso non si sapeva, l'esito non si sa.
      FluidIndexEntry(1, uri("b.jpg"), "", -1L, unknown, FluidIndexState.Writing),
      // c: la morte prima che il pezzo nascesse.
      FluidIndexEntry(2, uri("c.jpg"), "", 2048L, missing, FluidIndexState.Writing))
    F8p100OtherApp.refuseAll()
    val again = received(share("a.jpg", "b.jpg", "c.jpg"), folder)
    assertEquals(listOf(false, false, false), again.copies.map { it.ok })
    assertEquals("il pezzo a metà si toglie, quello incerto resta", listOf(unknown), pieces(folder))
    assertEquals("e la sua voce con lui", listOf(unknown), fluidReadIndex(folder).entries.map { it.part })
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
  }

  @Test fun theIndexHasAVersion2AndStillReadsTheR28One() {
    val writing = FluidIndexEntry(4, "content://x/y z", "", -1L, FluidShareInPartPrefix + "0123456789abcdef", FluidIndexState.Writing)
    val back = FluidIndexEntry.parse(writing.line())!!
    assertEquals(listOf(4, "content://x/y z", "", -1L, writing.part, FluidIndexState.Writing), listOf(back.position, back.uri, back.name, back.bytes, back.part, back.state))
    val print = "0".repeat(63) + "a"
    val verified = FluidIndexEntry(1, "content://x/y", "y.jpg", 9L, FluidShareInPartPrefix + "1", FluidIndexState.Verified, print)
    assertEquals(print, FluidIndexEntry.parse(verified.line())!!.sha256)
    assertNull("un pezzo che si scrive non ha nome", FluidIndexEntry.parse(FluidIndexEntry(0, "u", "a.jpg", 1L, FluidShareInPartPrefix + "2", FluidIndexState.Writing).line()))
    assertNull("un'impronta storta", FluidIndexEntry.parse(FluidIndexEntry(0, "u", "a.jpg", 1L, null, FluidIndexState.Complete, "XYZ").line()))
    assertNull("una copia di peso ignoto", FluidIndexEntry.parse(FluidIndexEntry(0, "u", "a.jpg", -1L).line()))
    assertNull("uno stato che non c'è", FluidIndexEntry.parse("0\tu\ta.jpg\t1\t\tz\t"))
    // L'indice della R28: si legge, con le voci complete e «in pubblicazione».
    val folder = newFolder().apply { mkdirs() }
    File(folder, FluidShareInIndexName).writeText("fluid-share-in-index 1\n0\tu\ta.jpg\t3\t\n1\tv\tb.jpg\t4\t${FluidShareInPartPrefix}9\n")
    val read = fluidReadIndex(folder)
    assertTrue(read.readable)
    assertEquals(listOf(FluidIndexState.Complete, FluidIndexState.Verified), read.entries.map { it.state })
    assertEquals(listOf("", ""), read.entries.map { it.sha256 })
    // E lo riscrive nel formato 2.
    write(folder, *read.entries.toTypedArray())
    assertTrue(File(folder, FluidShareInIndexName).readText().startsWith("fluid-share-in-index 2\n"))
  }

  /**
   * Un tentativo che non riesce (e il processo vive) lascia la cartella com'era, come prima della F8.108: né il pezzo, né la
   * sua voce, né un indice vuoto. Le prove di F8.97 col `create` finto ora cadono già alla voce «si scrive»: qui il pezzo che
   * non si chiude e la voce che non si scrive, ciascuno da solo.
   */
  @Test fun aCopyThatFailsLeavesTheFolderAsItWas() {
    val files = (runBlocking { FluidShareIn.read(context, share("b.jpg"), policy) } as FluidIncoming.Files).files
    fun attempt(create: (File) -> OutputStream): Pair<FluidCopiedFile, List<String>> {
      val folder = newFolder().apply { mkdirs() }
      val io = FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }, create = create)
      val copy = runBlocking { fluidCopyIncoming(io, files, policy, folder, {}) }.single()
      return copy to folder.list().orEmpty().sorted()
    }
    // Il pezzo scritto non si chiude (la quota finita): «spazio finito», e non resta niente.
    val quota = attempt { target ->
      if (!target.name.startsWith(FluidShareInPartPrefix)) FileOutputStream(target) else object : OutputStream() {
        val real = FileOutputStream(target)
        override fun write(b: Int) = real.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = real.write(b, off, len)
        override fun close() {
          real.close()
          throw IOException("close failed", IOException("write failed: EDQUOT (Disk quota exceeded)"))
        }
      }
    }
    assertEquals(FluidShareInProblem.NoSpace, quota.first.problem)
    assertEquals("né il pezzo, né la voce, né l'indice", emptyList<String>(), quota.second)
    // La voce «si scrive» non si scrive (il disco pieno): il pezzo non nasce, e il temporaneo dell'indice non resta.
    var pieces = 0
    val full = attempt { target ->
      if (target.name.startsWith(FluidShareInPartPrefix)) pieces++
      target.createNewFile()
      throw FileNotFoundException("${target.path}: open failed: ENOSPC (No space left on device)")
    }
    assertEquals(FluidShareInProblem.NoSpace, full.first.problem)
    assertEquals("il pezzo non nasce senza la sua voce", 0, pieces)
    assertEquals("il temporaneo non resta", emptyList<String>(), full.second)
  }

  // --- E-79 · La copia passata all'app -------------------------------------------------------------------------------

  @Test fun releaseGivesTheCopiesToTheAppAndTouchesNoFile() {
    val folder = newFolder()
    received(share("a.jpg", "b.jpg"), folder)
    val a = File(folder, "a.jpg")
    assertTrue(runBlocking { FluidShareInFiles.release(folder, a) })
    assertEquals(listOf("b.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    assertArrayEquals("il file non si tocca", F8p100OtherApp.content("a.jpg"), a.readBytes())
    // Due volte, un file che l'engine non conosce, uno di un'altra cartella: niente cambia.
    assertTrue(runBlocking { FluidShareInFiles.release(folder, a) })
    assertTrue(runBlocking { FluidShareInFiles.release(folder, File(folder, "mai-visto.jpg")) })
    assertTrue(runBlocking { FluidShareInFiles.release(folder, listOf(File(folder.parentFile, "b.jpg"))) })
    assertEquals(listOf("b.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    // Un indice che non si legge: non c'è niente da togliere, e non si tocca.
    val other = newFolder().apply { mkdirs() }
    val bad = "indice di un'altra versione\n%%%\n"
    File(other, FluidShareInIndexName).writeText(bad)
    assertTrue(runBlocking { FluidShareInFiles.release(other, File(other, "a.jpg")) })
    assertEquals(bad, File(other, FluidShareInIndexName).readText())
  }

  @Test fun aCopyReleasedAndMovedComesBackUnderItsName() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    received(intent, folder)
    // La ricetta di Archive: rilasciare tutto, poi spostare.
    assertTrue(runBlocking { FluidShareInFiles.release(folder, listOf(File(folder, "a.jpg"), File(folder, "b.jpg"))) })
    val appFolder = File(context.filesDir, "archivio-f8p108-firme").apply { deleteRecursively(); mkdirs() }
    listOf("a.jpg", "b.jpg").forEach { assertTrue(File(folder, it).renameTo(File(appFolder, it))) }
    // Il foglio ricreato riceve di nuovo l'arrivo e l'altra app lo dà: copie nuove dell'engine, coi nomi di sempre.
    val again = received(intent, folder)
    assertEquals(listOf("a.jpg", "b.jpg"), again.copies.map { it.file!!.name })
    listOf("a.jpg", "b.jpg").forEach { assertArrayEquals(F8p100OtherApp.content(it), File(appFolder, it).readBytes()) }
  }

  @Test fun aReleaseLeavesAPieceThatIsStillBeingPublished() {
    val folder = newFolder().apply { mkdirs() }
    val b = F8p100OtherApp.content("b.jpg")
    val part = FluidShareInPartPrefix + "00000000000000e1"
    File(folder, part).writeBytes(b)
    write(folder, FluidIndexEntry(0, uri("b.jpg"), "b.jpg", b.size.toLong(), part, FluidIndexState.Verified, sha(b)))
    // L'app non può avere «b.jpg»: il pezzo non ha ancora preso il nome. Il rilascio non tocca la voce.
    assertTrue(runBlocking { FluidShareInFiles.release(folder, File(folder, "b.jpg")) })
    assertEquals(FluidIndexState.Verified, fluidReadIndex(folder).entries.single().state)
    F8p100OtherApp.refuseAll()
    assertTrue("la pubblicazione si finisce", received(share("b.jpg"), folder).copies.single().ok)
  }
}
