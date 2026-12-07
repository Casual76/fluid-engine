package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * F8.100 · L'«altra app» delle prove della ripresa: un provider finto che serve file di contenuto diverso per ognuno, e
 * che si può far rispondere male dopo un primo tentativo andato bene: un flusso troncato (dice 3 KB, ne dà 1), un'apertura
 * rifiutata (il permesso scaduto, `SecurityException` anche alla domanda del nome), un errore di lettura.
 */
class F8p100OtherApp : ContentProvider() {
  companion object {
    const val Authority = "com.altra.app.ripresa"
    val truncated: MutableSet<String> = Collections.synchronizedSet(HashSet())
    val refused: MutableSet<String> = Collections.synchronizedSet(HashSet())
    val broken: MutableSet<String> = Collections.synchronizedSet(HashSet())
    val opened: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** nome → byte veri (e dichiarati). */
    val sizes: Map<String, Int> = mapOf("a.jpg" to 3 * 1024, "b.jpg" to 3 * 1024, "c.jpg" to 2 * 1024)

    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")

    /** Il contenuto di [name]: un motivo suo, così una copia scambiata o riscritta si vede. */
    fun content(name: String, length: Int = sizes.getValue(name)): ByteArray {
      val seed = name.hashCode()
      return ByteArray(length) { ((it * 7 + seed) % 251).toByte() }
    }

    fun reset() {
      truncated.clear()
      refused.clear()
      broken.clear()
      opened.clear()
    }

    /** Tutto quello che l'altra app non dà più: il permesso scaduto dopo la morte del processo. */
    fun refuseAll() {
      refused += sizes.keys
    }
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String = "image/jpeg"

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
    val name = uri.lastPathSegment ?: return null
    if (name in refused) throw SecurityException("Permesso scaduto")
    val size = sizes[name] ?: return null
    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(name, size.toLong())) }
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val name = uri.lastPathSegment ?: throw FileNotFoundException()
    opened += name
    if (name in refused) throw SecurityException("Permesso scaduto")
    if (name in broken) throw IOException("L'altra app non risponde")
    val size = sizes[name] ?: throw FileNotFoundException(name)
    val length = if (name in truncated) size / 3 else size
    val file = File(context!!.cacheDir, "altra-app-ripresa-$length-$name")
    if (!file.exists() || file.length() != length.toLong()) file.writeBytes(content(name, length))
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/**
 * F8.100 · I due difetti che Pampa Archive ha trovato adottando la R25 (revisione di Sol, F3.4b). Questa classe usa solo
 * firme che c'erano già sulla base (`base-r26j`), così cade lì:
 * - E-74 · dopo una morte del processo un nuovo tentativo ricopiava **nella stessa cartella** sugli stessi nomi: un flusso
 *   troncato, un'apertura rifiutata, «Annulla» o la chiusura durante la ricopia troncavano o cancellavano una copia che
 *   era già completa;
 * - E-75 · uno zero di `getAllocatableBytes` passava allo spazio usabile, e il margine non si ricontrollava a fine copia
 *   (un flusso di peso ignoto sotto gli 8 MiB non si controllava mai durante la copia).
 *
 * Mai il foglio di condivisione di Android: gli intent e l'altra app sono finti, la morte del processo è simulata
 * fermando il tentativo in un punto e rimettendo la cartella com'era in quel momento.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p100ShareInDefectsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = compose.activity.applicationContext
  private val policy = FluidShareInPolicy()
  private val mb = 1024L * 1024

  @Before fun start() {
    Robolectric.setupContentProvider(F8p100OtherApp::class.java, F8p100OtherApp.Authority)
    F8p100OtherApp.reset()
  }

  /** Una condivisione vera di [names]: gli Uri anche nel `ClipData`, con la concessione di lettura (E-57). */
  private fun share(vararg names: String): Intent {
    val uris = names.map { F8p100OtherApp.uri(it) }
    return Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")
      .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      .also { it.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { u -> addItem(ClipData.Item(u)) } } }
  }

  /** Una cartella d'arrivo nuova nella cartella delle copie dell'app (come il `copiesIn` di Archive). */
  private fun newFolder(root: String = "arrivi-f8p100"): File = File(FluidShareInFiles.sessionPath(File(context.filesDir, root)))

  /** Uno stato nuovo che riceve [intent] nella cartella [folder]: quello che fa l'attività rifatta dopo una morte. */
  private fun received(intent: Intent, folder: File): FluidShareInState =
    FluidShareInState(policy).also { runBlocking { it.receive(context, intent, folder) } }

  /** I file in arrivo come li legge l'engine, per i tentativi fatti a mano. */
  private fun incoming(intent: Intent): List<FluidIncomingFile> =
    (runBlocking { FluidShareIn.read(context, intent, policy) } as FluidIncoming.Files).files

  /** I file visibili della cartella (quelli dell'engine cominciano col punto). */
  private fun visible(folder: File): List<String> = folder.listFiles().orEmpty().filter { !it.name.startsWith(".") }.map { it.name }.sorted()

  private fun pieces(folder: File): List<String> =
    folder.listFiles().orEmpty().map { it.name }.filter { it.startsWith(".fluid-share-in-part-") || it == ".fluid-share-in-index.tmp" }

  private fun assertIntact(folder: File, name: String, message: String) {
    val file = File(folder, name)
    assertTrue("$message: $name non c'è più (${folder.list()?.toList()})", file.isFile)
    assertArrayEquals("$message: $name non è più intero", F8p100OtherApp.content(name), file.readBytes())
  }

  private fun opens(name: String) = F8p100OtherApp.opened.count { it == name }

  /** F8.108 (E-80) · I file della cartella, visibili o nascosti, che hanno per intero il contenuto di [name]. */
  private fun wholeIn(folder: File, name: String): List<String> {
    val whole = F8p100OtherApp.content(name)
    return folder.listFiles().orEmpty().filter { it.isFile && it.length() == whole.size.toLong() && it.readBytes().contentEquals(whole) }.map { it.name }
  }

  // --- E-74 · Dopo una copia completa, un tentativo che va male --------------------------------------------------------

  @Test fun aTruncatedStreamNeverTouchesACompleteCopy() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    val first = received(intent, folder)
    assertEquals(listOf(true, true), first.copies.map { it.ok })
    // La morte del processo; poi l'altra app dà file troncati (dice 3 KB, ne dà 1).
    F8p100OtherApp.truncated += listOf("a.jpg", "b.jpg")
    val opensBefore = F8p100OtherApp.opened.size
    val again = received(intent, folder)
    assertIntact(folder, "a.jpg", "un flusso troncato dopo la copia completa")
    assertIntact(folder, "b.jpg", "un flusso troncato dopo la copia completa")
    assertEquals("le copie complete si riprendono", listOf(true, true), again.copies.map { it.ok })
    assertEquals(listOf(File(folder, "a.jpg"), File(folder, "b.jpg")), again.copies.map { it.file })
    assertEquals("l'altra app non viene interrogata di nuovo", opensBefore, F8p100OtherApp.opened.size)
    assertEquals(FluidShareInPhase.Ready, again.phase)
  }

  @Test fun aRefusedOpenNeverDeletesACompleteCopy() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    received(intent, folder)
    // Il permesso è scaduto con la morte del processo: l'altra app rifiuta tutto, anche il nome.
    F8p100OtherApp.refuseAll()
    val again = received(intent, folder)
    assertIntact(folder, "a.jpg", "un'apertura rifiutata dopo la copia completa")
    assertIntact(folder, "b.jpg", "un'apertura rifiutata dopo la copia completa")
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertEquals(FluidShareInPhase.Ready, again.phase)
    assertEquals(listOf("a.jpg", "b.jpg"), again.content!!.files.map { it.name })
  }

  // --- E-74 · La morte durante la pubblicazione ---------------------------------------------------------------------

  private class Death : Error("morte simulata del processo")

  /**
   * Un `create` che muore al punto [at]: i punti sono la creazione e la chiusura di ogni file che la copia scrive (sulla
   * base le copie; ora i pezzi e il temporaneo dell'indice). Al punto, la cartella si fotografa in [shot] (il disco come
   * lo trova Android dopo la morte) e il tentativo si ferma.
   */
  private fun dying(at: Int, folder: File, shot: File, events: MutableList<String>): (File) -> OutputStream = { target ->
    fun point(what: String) {
      val n = events.size
      events += "$what ${target.name}"
      if (n == at) {
        shot.deleteRecursively()
        folder.copyRecursively(shot, overwrite = true)
        throw Death()
      }
    }
    point("crea")
    object : FileOutputStream(target) {
      private var closed = false
      override fun close() {
        if (closed) return
        closed = true
        super.close()
        point("chiude")
      }
    }
  }

  @Test fun aDeathAtEveryPointOfPublishingLosesNoCompleteCopy() {
    val intent = share("a.jpg", "b.jpg")
    val files = incoming(intent)
    // Un giro senza morte conta i punti.
    val dry = ArrayList<String>()
    val dryFolder = newFolder().apply { mkdirs() }
    runBlocking { fluidCopyIncoming(FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }, create = dying(-1, dryFolder, File(dryFolder.path + "-foto"), dry)), files, policy, dryFolder, {}) }
    assertTrue("i punti: $dry", dry.size >= 4)
    for (at in dry.indices) {
      F8p100OtherApp.reset()
      val folder = newFolder().apply { mkdirs() }
      val shot = File(folder.path + "-foto")
      val events = ArrayList<String>()
      val death = runCatching {
        runBlocking {
          fluidCopyIncoming(FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }, create = dying(at, folder, shot, events)), files, policy, folder, {})
        }
      }.exceptionOrNull()
      assertTrue("punto $at: la morte c'è stata ($death)", death is Death)
      // Il disco come l'ha lasciato la morte; lo stato salvato ha solo la cartella: l'attività rifatta la riceve di nuovo,
      // col permesso ormai scaduto.
      folder.deleteRecursively()
      shot.copyRecursively(folder, overwrite = true)
      val before = visible(folder)
      // F8.108 (E-80) · Anche i pezzi nascosti: un pezzo intero alla morte può essere l'unica copia del file.
      val wholeAtDeath = listOf("a.jpg", "b.jpg").filter { wholeIn(folder, it).isNotEmpty() }
      F8p100OtherApp.refuseAll()
      // Si contano le aperture del tentativo dopo la morte, non quelle del tentativo che è morto.
      F8p100OtherApp.opened.clear()
      val where = "punto $at (${events.last()})"
      val again = received(intent, folder)
      before.forEach { assertIntact(folder, it, "$where: una copia completa prima della morte") }
      wholeAtDeath.forEach {
        assertTrue("$where: il contenuto intero di $it alla morte non si perde, nemmeno nascosto (${folder.list()?.toList()})", wholeIn(folder, it).isNotEmpty())
      }
      val kept = again.copies.filter { it.ok }.map { it.file!!.name }
      assertTrue("$where: le copie complete si riprendono ($before, $kept)", kept.containsAll(before))
      again.copies.filter { it.ok }.forEach { assertIntact(folder, it.file!!.name, "$where: una copia ripresa") }
      kept.forEach { assertEquals("$where: $it non si chiede di nuovo all'altra app", 0, opens(it)) }
      // F8.108 (E-80) · Un pezzo a metà si toglie; uno intero dall'esito incerto resta finché una copia verificata non lo sostituisce.
      assertTrue("$where: nessun pezzo a metà resta: ${pieces(folder)}",
        pieces(folder).all { p -> listOf("a.jpg", "b.jpg").any { File(folder, p).readBytes().contentEquals(F8p100OtherApp.content(it)) } })
      // Il permesso torna (una condivisione nuova della stessa cosa): tutto arriva, coi nomi di sempre.
      F8p100OtherApp.reset()
      val third = received(intent, folder)
      assertEquals("$where: tutto arriva", listOf(true, true), third.copies.map { it.ok })
      assertEquals("$where: i nomi di sempre, nessun «(2)»", listOf("a.jpg", "b.jpg"), visible(folder))
      listOf("a.jpg", "b.jpg").forEach { assertIntact(folder, it, "$where: alla fine") }
      assertTrue("$where: nessun pezzo a metà resta", pieces(folder).isEmpty())
    }
  }

  // --- E-74 · Due tentativi in fila ----------------------------------------------------------------------------------

  /** Un flusso che si ferma alla prima lettura finché [gate] non si apre; poi dà byte senza fine (la copia si annulla). */
  private fun stuck(opened: CountDownLatch, gate: CountDownLatch) = FluidIncomingStream(object : InputStream() {
    override fun read(): Int = 1
    override fun read(b: ByteArray, off: Int, len: Int): Int {
      opened.countDown()
      gate.await(5, TimeUnit.SECONDS)
      b.fill(1, off, off + len)
      return len
    }
  }, null) {}

  @Test fun twoAttemptsInARowNeverLoseACompleteCopy() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg", "c.jpg")
    F8p100OtherApp.broken += "c.jpg"
    val first = received(intent, folder)
    assertEquals(listOf(true, true, false), first.copies.map { it.ok })
    F8p100OtherApp.broken.clear()
    // Secondo tentativo (dopo una morte): il primo file che apre resta fermo, e la persona tocca «Annulla».
    val opened = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val files = incoming(intent)
    val stuckIo = FluidCopyIo({ stuck(opened, gate) }, { Long.MAX_VALUE })
    val job = CoroutineScope(Dispatchers.IO).launch { fluidCopyIncoming(stuckIo, files, policy, folder, {}) }
    assertTrue("il secondo tentativo apre un file", opened.await(5, TimeUnit.SECONDS))
    job.cancel()
    gate.countDown()
    runBlocking { job.join() }
    assertIntact(folder, "a.jpg", "un secondo tentativo annullato")
    assertIntact(folder, "b.jpg", "un secondo tentativo annullato")
    assertTrue("il pezzo del tentativo annullato si toglie: ${pieces(folder)}", pieces(folder).isEmpty())
    // Terzo tentativo, col permesso scaduto.
    F8p100OtherApp.refuseAll()
    val third = received(intent, folder)
    assertIntact(folder, "a.jpg", "un terzo tentativo rifiutato")
    assertIntact(folder, "b.jpg", "un terzo tentativo rifiutato")
    assertEquals(listOf(true, true, false), third.copies.map { it.ok })
    assertEquals(FluidShareInProblem.Unreadable, third.copies[2].problem)
    assertEquals(listOf("a.jpg", "b.jpg"), visible(folder))
  }

  @Test fun anOverlappingAttemptThatFailsLeavesTheFinishedCopy() {
    val folder = newFolder().apply { mkdirs() }
    val files = incoming(share("b.jpg"))
    // Il tentativo lento: 1 KB, poi si ferma, poi il flusso finisce prima dei 3 KB dichiarati.
    val started = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val slow = FluidCopyIo({
      FluidIncomingStream(object : InputStream() {
        var sent = 0
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (sent >= 1024) {
            started.countDown()
            gate.await(5, TimeUnit.SECONDS)
            return -1
          }
          val n = minOf(len, 1024 - sent)
          System.arraycopy(F8p100OtherApp.content("b.jpg"), sent, b, off, n)
          sent += n
          return n
        }
      }, null) {}
    }, { Long.MAX_VALUE })
    var slowResult: List<FluidCopiedFile>? = null
    val job = CoroutineScope(Dispatchers.IO).launch { slowResult = fluidCopyIncoming(slow, files, policy, folder, {}) }
    assertTrue(started.await(5, TimeUnit.SECONDS))
    // Intanto un altro tentativo copia lo stesso file per intero.
    val fast = runBlocking { fluidCopyIncoming(FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }), files, policy, folder, {}) }
    assertTrue(fast.single().ok)
    gate.countDown()
    runBlocking { job.join() }
    assertIntact(folder, "b.jpg", "il tentativo lento che finisce troncato")
    assertEquals(FluidShareInProblem.Unreadable, slowResult!!.single().problem)
    assertEquals(listOf("b.jpg"), visible(folder))
    assertTrue(pieces(folder).isEmpty())
  }

  @Test fun piecesLeftByADeathGoAwayAndCompleteCopiesStay() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    received(intent, folder)
    // La morte ha lasciato un pezzo e il temporaneo dell'indice. F8.108 (E-80): un pezzo che l'indice non nomina (di una
    // versione di prima, che lo registrava solo dopo la verifica) può essere l'unica copia di un file, e resta; il
    // temporaneo dell'indice si toglie. I pezzi a metà che l'indice nomina si tolgono: lo prova F8p108ShareInTest.
    val piece = File(folder, ".fluid-share-in-part-0123456789abcdef").apply { writeBytes(ByteArray(700) { 9 }) }
    File(folder, ".fluid-share-in-index.tmp").writeText("fluid-share-in-in")
    F8p100OtherApp.refuseAll()
    val again = received(intent, folder)
    assertIntact(folder, "a.jpg", "una ripresa con dei pezzi a metà")
    assertIntact(folder, "b.jpg", "una ripresa con dei pezzi a metà")
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertTrue("il pezzo che l'indice non nomina resta, il temporaneo dell'indice si toglie: ${pieces(folder)}", pieces(folder) == listOf(piece.name))
    assertArrayEquals("il pezzo che l'indice non nomina resta com'è", ByteArray(700) { 9 }, piece.readBytes())
  }

  // --- E-74 · L'indice scritto prima di una morte --------------------------------------------------------------------

  /** L'indice come lo scrive l'engine: la versione, poi una riga per copia (posto, Uri, nome, byte, pezzo). */
  private fun writeIndex(folder: File, vararg lines: List<String>) {
    fun enc(text: String) = URLEncoder.encode(text, "UTF-8")
    val text = buildString {
      append("fluid-share-in-index 1\n")
      lines.forEach { (position, name, part) -> append("$position\t${enc(F8p100OtherApp.uri(name).toString())}\t${enc(name)}\t${F8p100OtherApp.sizes.getValue(name)}\t${enc(part)}\n") }
    }
    File(folder, ".fluid-share-in-index").writeText(text)
  }

  @Test fun aVerifiedPieceWhoseRenameDidNotHappenIsFinished() {
    val folder = newFolder().apply { mkdirs() }
    // La morte fra la voce «in pubblicazione» e la rinomina: il pezzo di b è intero e verificato, a è già completa.
    File(folder, "a.jpg").writeBytes(F8p100OtherApp.content("a.jpg"))
    val part = ".fluid-share-in-part-00000000000000b1"
    File(folder, part).writeBytes(F8p100OtherApp.content("b.jpg"))
    writeIndex(folder, listOf("0", "a.jpg", ""), listOf("1", "b.jpg", part))
    F8p100OtherApp.refuseAll()
    val again = received(share("a.jpg", "b.jpg"), folder)
    assertIntact(folder, "b.jpg", "la pubblicazione interrotta")
    assertIntact(folder, "a.jpg", "la pubblicazione interrotta")
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertFalse("il pezzo ha preso il suo nome", File(folder, part).exists())
    assertEquals(0, opens("b.jpg"))
  }

  @Test fun aRenameDoneButNotRecordedIsRecorded() {
    val folder = newFolder().apply { mkdirs() }
    // La morte fra la rinomina e la voce completa: b ha il suo nome, l'indice dice ancora «in pubblicazione».
    File(folder, "a.jpg").writeBytes(F8p100OtherApp.content("a.jpg"))
    File(folder, "b.jpg").writeBytes(F8p100OtherApp.content("b.jpg"))
    writeIndex(folder, listOf("0", "a.jpg", ""), listOf("1", "b.jpg", ".fluid-share-in-part-00000000000000b2"))
    F8p100OtherApp.refuseAll()
    val again = received(share("a.jpg", "b.jpg"), folder)
    assertIntact(folder, "b.jpg", "la rinomina fatta e non registrata")
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertEquals(0, opens("b.jpg"))
  }

  @Test fun aPieceThatIsNotWholeIsNeverPublished() {
    val folder = newFolder().apply { mkdirs() }
    // Una voce «in pubblicazione» col pezzo più corto del peso scritto (non dovrebbe succedere: si scrive dopo la
    // verifica): il pezzo non diventa una copia, si toglie, e il file si copia di nuovo.
    val part = ".fluid-share-in-part-00000000000000b3"
    File(folder, part).writeBytes(F8p100OtherApp.content("b.jpg", 1000))
    writeIndex(folder, listOf("0", "b.jpg", part))
    val again = received(share("b.jpg"), folder)
    assertFalse("il pezzo a metà si toglie", File(folder, part).exists())
    assertTrue(again.copies.single().ok)
    assertIntact(folder, "b.jpg", "il file copiato di nuovo")
  }

  @Test fun aFileTheEngineDidNotWriteIsNeverOverwritten() {
    val folder = newFolder().apply { mkdirs() }
    // Un file col nome della copia che l'engine non ha scritto (l'app, una versione di prima): la copia nuova non lo riscrive.
    val stranger = ByteArray(500) { 3 }
    File(folder, "a.jpg").writeBytes(stranger)
    val copy = received(share("a.jpg"), folder).copies.single()
    assertArrayEquals("il file che c'era resta com'è", stranger, File(folder, "a.jpg").readBytes())
    assertTrue(copy.ok)
    assertEquals("la copia nuova prende un nome libero", "a (2).jpg", copy.file!!.name)
    assertArrayEquals(F8p100OtherApp.content("a.jpg"), copy.file!!.readBytes())
  }

  @Test fun anUnreadableIndexTouchesNothing() {
    val folder = newFolder().apply { mkdirs() }
    // Un indice rovinato (un'altra versione, un disco guasto), una copia che l'indice non dice e un pezzo: niente si tocca.
    val stranger = ByteArray(500) { 3 }
    File(folder, "a.jpg").writeBytes(stranger)
    val part = ".fluid-share-in-part-00000000000000a9"
    File(folder, part).writeBytes(ByteArray(300) { 4 })
    File(folder, ".fluid-share-in-index").writeText("indice di un'altra versione\n%%%\n")
    val again = received(share("a.jpg"), folder)
    assertArrayEquals("il file che l'engine non riconosce resta com'è", stranger, File(folder, "a.jpg").readBytes())
    assertTrue("il pezzo resta: l'indice che non si legge poteva nominarlo", File(folder, part).exists())
    val copy = again.copies.single()
    assertTrue(copy.ok)
    assertEquals("la copia nuova prende un nome libero", "a (2).jpg", copy.file!!.name)
    assertArrayEquals(F8p100OtherApp.content("a.jpg"), copy.file!!.readBytes())
  }

  // --- E-74 · La chiusura definitiva (F8.97) durante una ricopia -----------------------------------------------------

  @Test fun closingTheSessionDuringARecopyKeepsTheCompleteCopies() {
    val folder = newFolder("arrivi-f8p100-chiusura")
    val intent = share("a.jpg", "b.jpg", "c.jpg")
    F8p100OtherApp.broken += "c.jpg"
    received(intent, folder)
    F8p100OtherApp.broken.clear()
    val store = ViewModelStore()
    val vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T = FluidShareInSession() as T
    })[FluidShareInSession::class.java]
    var told: Pair<File, Boolean>? = null
    var whenTold: List<String>? = null
    var intactWhenTold = false
    vm.folder = folder
    vm.cleanOnClose = false
    vm.onSessionClosed = { f, saved ->
      told = f to saved
      whenTold = f.list()?.sorted()
      intactWhenTold = listOf("a.jpg", "b.jpg").all { File(f, it).let { x -> x.isFile && x.readBytes().contentEquals(F8p100OtherApp.content(it)) } }
    }
    val opened = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val files = incoming(intent)
    vm.state = FluidShareInState(policy).also {
      it.phase = FluidShareInPhase.Copying
      it.work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    // La ricopia di un'attività rifatta, ferma sul primo file che apre; poi l'attività si chiude davvero.
    vm.state!!.work!!.launch { fluidCopyIncoming(FluidCopyIo({ stuck(opened, gate) }, { Long.MAX_VALUE }), files, policy, folder, {}) }
    assertTrue(opened.await(5, TimeUnit.SECONDS))
    store.clear()
    gate.countDown()
    runBlocking { vm.closing!!.join() }
    assertNotNull("l'app lo sa", told)
    assertTrue("quando l'app lo sa, le copie complete ci sono intere: $whenTold", intactWhenTold)
    assertTrue("e nessun pezzo resta: $whenTold", whenTold.orEmpty().none { it.startsWith(".fluid-share-in-part-") })
    assertIntact(folder, "a.jpg", "la chiusura durante la ricopia")
    assertIntact(folder, "b.jpg", "la chiusura durante la ricopia")
  }

  // --- E-74 · Il nome finale di E-71: la copia che l'app ha spostato ------------------------------------------------

  @Test fun aCopyTheAppMovedIsNeverTouchedAndComesBackUnderItsName() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    received(intent, folder)
    // L'app (dopo la sua scheda) sposta b col nome scritto nella sua cartella; poi il processo muore.
    val appFolder = File(context.filesDir, "archivio-f8p100").apply { deleteRecursively(); mkdirs() }
    assertTrue(File(folder, "b.jpg").renameTo(File(appFolder, "mare.jpg")))
    F8p100OtherApp.refuseAll()
    val again = received(intent, folder)
    assertIntact(folder, "a.jpg", "dopo che l'app ha spostato l'altra copia")
    assertArrayEquals("la copia dell'app non si tocca", F8p100OtherApp.content("b.jpg"), File(appFolder, "mare.jpg").readBytes())
    assertEquals(listOf(true, false), again.copies.map { it.ok })
    assertEquals("b non c'è più e l'altra app rifiuta: non arrivato", FluidShareInProblem.Unreadable, again.copies[1].problem)
    // Il permesso torna: b si copia di nuovo, col suo nome (non «b (2)»), e quella dell'app resta.
    F8p100OtherApp.reset()
    val third = received(intent, folder)
    assertEquals(listOf(true, true), third.copies.map { it.ok })
    assertEquals(listOf("a.jpg", "b.jpg"), visible(folder))
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), File(appFolder, "mare.jpg").readBytes())
  }

  // --- E-74 · Il foglio rifatto dopo una morte (lo stato salvato e ripristinato) -------------------------------------

  private class Owner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
  }

  @Test fun aStateRestoredAfterADeathKeepsTheCompleteCopies() {
    val root = File(context.filesDir, "arrivi-f8p100-ripristino").apply { deleteRecursively() }
    val intent = share("a.jpg", "b.jpg")
    // Gli intent costruiti dalla prova non arrivano da un lancio Android.
    val activity = compose.activity
    ReflectionHelpers.setField(activity, "mInitialCaller", null)
    activity.setIntent(activity.intent)
    val restoration = StateRestorationTester(compose)
    // Il processo: un `ViewModelStore` suo. Dopo la morte ne nasce uno nuovo, e lo stato dell'attività torna salvato.
    var owner: ViewModelStoreOwner = Owner()
    var seen: FluidShareInState? = null
    restoration.setContent {
      CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        seen = rememberFluidShareInState(intent, policy, copiesIn = root)
      }
    }
    fun settle(until: () -> Boolean) = compose.waitUntil(8_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      until()
    }
    settle { seen?.phase == FluidShareInPhase.Ready }
    val first = seen!!
    val folder = first.folder!!
    assertEquals(listOf("a.jpg", "b.jpg"), visible(folder))
    // La morte: un processo nuovo, lo stato salvato (la cartella), il permesso scaduto.
    F8p100OtherApp.refuseAll()
    val opensBefore = F8p100OtherApp.opened.size
    owner = Owner()
    restoration.emulateSavedInstanceStateRestore()
    settle { seen !== first && (seen?.phase == FluidShareInPhase.Ready || seen?.phase == FluidShareInPhase.Nothing) }
    val again = seen!!
    assertEquals("la stessa cartella", folder, again.folder)
    assertIntact(folder, "a.jpg", "il foglio rifatto dopo una morte")
    assertIntact(folder, "b.jpg", "il foglio rifatto dopo una morte")
    assertEquals(FluidShareInPhase.Ready, again.phase)
    assertEquals(listOf(true, true), again.copies.map { it.ok })
    assertEquals("l'altra app non viene interrogata di nuovo", opensBefore, F8p100OtherApp.opened.size)
  }

  // --- E-75 · Il margine ---------------------------------------------------------------------------------------------

  private fun file(name: String, size: Long?) = FluidIncomingFile(Uri.parse("content://com.altra.app.finta/$name"), "application/octet-stream", name, size)

  private fun copyOne(into: File, io: FluidCopyIo, size: Long?, policy: FluidShareInPolicy = this.policy) =
    runBlocking { fluidCopyIncoming(io, listOf(file("foto.jpg", size)), policy, into, {}) }.single()

  @Test fun zeroAllocatableBytesIsAFullDisk() {
    assertEquals("zero vuol dire disco pieno, anche con lo spazio usabile", 0L, fluidRealFreeBytes(allocatable = 0, usable = 10_000 * mb))
    var opened = 0
    val io = FluidCopyIo({ opened++; FluidIncomingStream(ByteArrayInputStream(ByteArray(1024)), null) {} }, { fluidRealFreeBytes(0, 10_000 * mb) })
    val into = newFolder()
    assertEquals(FluidShareInProblem.NoSpace, copyOne(into, io, 1024L).problem)
    assertEquals("il file non si apre nemmeno", 0, opened)
    // Senza risposta (o con un numero negativo) resta lo spazio usabile.
    assertEquals(100 * mb, fluidRealFreeBytes(allocatable = null, usable = 100 * mb))
    assertEquals(100 * mb, fluidRealFreeBytes(allocatable = -1, usable = 100 * mb))
  }

  @Test fun aSmallFileOfUnknownSizeIsCheckedAtTheEnd() {
    // Un flusso di 1 MiB senza peso: il controllo a blocchi (ogni 8 MiB) non arriva mai. Lo spazio scende sotto il margine
    // mentre si copia (un'altra app scrive): prima c'era 1 GB, alla fine 10 MB.
    var checks = 0
    val io = FluidCopyIo({ FluidIncomingStream(ByteArrayInputStream(ByteArray(1024 * 1024) { 5 }), null) {} }, { if (checks++ == 0) 1024 * mb else 10 * mb })
    val into = newFolder()
    val copy = copyOne(into, io, null)
    assertEquals("sotto il margine a fine copia: spazio finito", FluidShareInProblem.NoSpace, copy.problem)
    assertTrue("niente resta: ${into.list()?.toList()}", visible(into).isEmpty() && pieces(into).isEmpty())
    assertEquals("controllato prima e alla fine", 2, checks)
  }

  @Test fun theSpaceThatDropsAfterTheLastCheckStopsTheCopy() {
    // 20 MiB: i controlli a 8 e a 16 MiB vedono spazio; dopo l'ultimo controllo lo spazio scende sotto il margine di Archive.
    var checks = 0
    val io = FluidCopyIo({ FluidIncomingStream(ByteArrayInputStream(ByteArray(20 * 1024 * 1024) { 6 }), null) {} }, { if (checks++ < 3) 2048 * mb else 500 * mb })
    val into = newFolder()
    val copy = copyOne(into, io, null, FluidShareInPolicy(minFreeBytes = 512 * mb))
    assertEquals(FluidShareInProblem.NoSpace, copy.problem)
    assertTrue("niente resta: ${into.list()?.toList()}", visible(into).isEmpty() && pieces(into).isEmpty())
    assertEquals("prima, a 8 e a 16 MiB, alla fine", 4, checks)
  }
}
