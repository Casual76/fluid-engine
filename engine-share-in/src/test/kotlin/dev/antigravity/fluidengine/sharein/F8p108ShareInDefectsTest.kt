package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/**
 * F8.108 · Le due richieste di Pampa Archive dopo l'adozione della R28 (controllo di Sol). Le prove E-79 ed E-80 usano
 * firme che c'erano già sulla base (`base-r29i`), così cadono lì sul comportamento:
 * - E-80 · Una copia già scritta per intero, morta dopo i controlli e prima che l'indice la nominasse, si cancellava al
 *   riavvio: col permesso scaduto il file non tornava più. Ora l'identità del pezzo è nell'indice prima che si scriva, e la
 *   verifica (peso e impronta) prima della pubblicazione: dopo una morte il pezzo verificato si riprende senza riaprire
 *   l'altra app, quello dall'esito incerto (scritto, ma senza la verifica nell'indice) si tiene. Nessun pezzo che può essere
 *   l'unica copia si cancella.
 * - E-79 · L'app che sposta le copie nella sua cartella le dà all'app prima di spostarle (`FluidShareInFiles.release`,
 *   chiamata per riflessione: sulla base non c'è): un foglio ricreato non le riprende come sue.
 * - F8.118 (E-87) · Dalla stessa morte, la chiusura del foglio e la scadenza conservano l'unica copia. Le due prove su
 *   questi percorsi usano le firme della `base-r31i`; le altre controllano anche le nuove operazioni dell'app.
 *
 * Mai il foglio di condivisione di Android: gli intent e l'altra app ([F8p100OtherApp]) sono finti, la morte del processo è
 * simulata fermando il tentativo in un punto e rimettendo la cartella com'era in quel momento.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p108ShareInDefectsTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val policy = FluidShareInPolicy()
  private val names = listOf("a.jpg", "b.jpg")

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

  private fun newFolder(root: String = "arrivi-f8p108"): File = File(FluidShareInFiles.sessionPath(File(context.filesDir, root)))

  /** Uno stato nuovo che riceve [intent] nella cartella [folder]: quello che fa l'attività rifatta dopo una morte. */
  private fun received(intent: Intent, folder: File): FluidShareInState =
    FluidShareInState(policy).also { runBlocking { it.receive(context, intent, folder) } }

  private fun incoming(intent: Intent): List<FluidIncomingFile> =
    (runBlocking { FluidShareIn.read(context, intent, policy) } as FluidIncoming.Files).files

  private fun visible(folder: File): List<String> = folder.listFiles().orEmpty().filter { !it.name.startsWith(".") }.map { it.name }.sorted()

  private fun pieces(folder: File): List<File> = folder.listFiles().orEmpty().filter { it.name.startsWith(FluidShareInPartPrefix) }

  /** I file della cartella, visibili o nascosti, che hanno per intero il contenuto di [name]. */
  private fun wholeIn(folder: File, name: String): List<String> {
    val whole = F8p100OtherApp.content(name)
    return folder.listFiles().orEmpty().filter { it.isFile && it.length() == whole.size.toLong() && it.readBytes().contentEquals(whole) }.map { it.name }
  }

  private fun assertIntact(folder: File, name: String, message: String) {
    val file = File(folder, name)
    assertTrue("$message: $name non c'è più (${folder.list()?.toList()})", file.isFile)
    assertArrayEquals("$message: $name non è più intero", F8p100OtherApp.content(name), file.readBytes())
  }

  private fun opens(name: String) = F8p100OtherApp.opened.count { it == name }

  // --- E-80 · La morte fra la fine della scrittura e la voce pubblicata ----------------------------------------------

  private class Death : Error("morte simulata del processo")

  /**
   * Un `create` che muore al punto [at]: i punti sono la creazione e la chiusura di ogni file che la copia scrive (i pezzi
   * e il temporaneo dell'indice). Al punto la cartella si fotografa in [shot] (il disco come lo trova Android dopo la morte)
   * e il tentativo si ferma.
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

  private fun io(create: (File) -> OutputStream) = FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { Long.MAX_VALUE }, create = create)

  private fun uncertainAfterDeath(): File {
    val folder = newFolder().apply { mkdirs() }
    val shot = File(context.filesDir, "snapshot-f8p118")
    val events = ArrayList<String>()
    val death = runCatching {
      runBlocking {
        fluidCopyIncoming(io(dying(11, folder, shot, events)), incoming(share("a.jpg", "b.jpg")), policy, folder, {})
      }
    }.exceptionOrNull()
    assertTrue("punto 11: la morte segue la chiusura del secondo pezzo", death is Death && events.last().startsWith("chiude $FluidShareInPartPrefix"))
    folder.deleteRecursively()
    shot.copyRecursively(folder, overwrite = true)
    shot.deleteRecursively()
    F8p100OtherApp.refuseAll()
    assertEquals(listOf("a.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), pieces(folder).single().readBytes())
    return folder
  }

  @Test fun e87ClosingTheSheetKeepsTheOnlyWholePieceEvenAfterExpiry() {
    val folder = uncertainAfterDeath()
    val piece = pieces(folder).single()
    runBlocking { fluidCloseSession(folder, work = null, clean = true) {}.join() }
    assertTrue("E-87: alla chiusura del foglio resta l'unica copia", piece.isFile)
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), piece.readBytes())
    assertTrue("la copia verificata va via con la sessione", !File(folder, "a.jpg").exists())
    FluidShareInFiles.clean(folder.parentFile!!, olderThanMillis = 0, now = Long.MAX_VALUE)
    assertTrue("E-87: la stessa copia resta anche dopo la scadenza", piece.isFile)
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), piece.readBytes())
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
  }

  @Test fun e87ExpiryKeepsTheOnlyWholePieceWithoutReopeningTheSheet() {
    val folder = uncertainAfterDeath()
    val piece = pieces(folder).single()
    FluidShareInFiles.clean(folder.parentFile!!, olderThanMillis = 0, now = Long.MAX_VALUE)
    assertTrue("E-87: alla scadenza resta l'unica copia", piece.isFile)
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), piece.readBytes())
    assertTrue("la copia verificata va via con la sessione", !File(folder, "a.jpg").exists())
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
  }

  @Test fun e87DropNowKeepsTheReviewCopyUntilTheSameFileIsVerified() {
    val folder = uncertainAfterDeath()
    val piece = pieces(folder).single()
    assertTrue(FluidShareInFiles.dropNow(folder))
    FluidShareInFiles.clean(folder.parentFile!!, olderThanMillis = 0, now = Long.MAX_VALUE)
    val review = runBlocking { FluidShareInFiles.copiesToReview(folder) }.single()
    assertEquals(piece, review.file)
    assertEquals(1, review.position)
    assertEquals(piece.length(), review.expectedBytes)
    assertEquals(F8p100OtherApp.content("b.jpg").size.toLong(), review.bytes)
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())

    val intent = share("a.jpg", "b.jpg")
    assertEquals(listOf(false, false), received(intent, folder).copies.map { it.ok })
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), piece.readBytes())
    F8p100OtherApp.reset()
    // Stesso posto, altro Uri: non è il file che stiamo conservando.
    assertEquals(listOf(true, true), received(share("a.jpg", "c.jpg"), folder).copies.map { it.ok })
    assertEquals(piece, runBlocking { FluidShareInFiles.copiesToReview(folder) }.single().file)
    F8p100OtherApp.broken += "b.jpg"
    assertEquals(listOf(true, false), received(intent, folder).copies.map { it.ok })
    assertArrayEquals(F8p100OtherApp.content("b.jpg"), piece.readBytes())
    F8p100OtherApp.reset()
    assertEquals(listOf(true, true), received(intent, folder).copies.map { it.ok })
    assertIntact(folder, "b.jpg", "E-87: la sostituzione è stata verificata")
    assertTrue(!piece.exists())
    assertTrue(runBlocking { FluidShareInFiles.copiesToReview(folder) }.isEmpty())
  }

  @Test fun e87DiscardOnlyRemovesTheSelectedPieceAndKeepsUnknownPiecesDiscoverable() = runBlocking {
    val folder = uncertainAfterDeath()
    val piece = pieces(folder).single()
    val orphan = File(folder, FluidShareInPartPrefix + "legacy").apply { writeBytes(byteArrayOf(4, 5, 6)) }
    assertEquals(listOf(piece, orphan), FluidShareInFiles.copiesToReview(folder).map { it.file })
    assertTrue(!FluidShareInFiles.discardCopyToReview(folder, File(folder, "a.jpg")))
    assertTrue(!FluidShareInFiles.discardCopyToReview(newFolder(), piece))
    assertIntact(folder, "a.jpg", "E-87: lo scarto riguarda solo i pezzi da verificare")

    assertTrue(FluidShareInFiles.dropNow(folder))
    assertTrue(FluidShareInFiles.discardCopyToReview(folder, piece))
    assertTrue(FluidShareInFiles.discardCopyToReview(folder, piece))
    assertTrue(!piece.exists())
    val unknown = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(orphan, unknown.file)
    assertEquals(3L, unknown.bytes)
    assertEquals(null, unknown.expectedBytes)
    assertEquals(null, unknown.position)
    assertTrue(FluidShareInFiles.discardCopyToReview(folder, orphan))
    FluidShareInFiles.clean(folder.parentFile!!, olderThanMillis = 0, now = Long.MAX_VALUE)
    assertTrue(!folder.exists())
  }

  @Test fun e87ReviewLeavesVerifiedPiecesToPublicationAndKnownPartialPiecesToCleanup() = runBlocking {
    val folder = uncertainAfterDeath()
    val short = pieces(folder).single().apply { writeBytes(byteArrayOf(1)) }
    val verified = File(folder, FluidShareInPartPrefix + "verified").apply { writeBytes(byteArrayOf(1, 2)) }
    val entry = FluidIndexEntry(2, F8p100OtherApp.uri("c.jpg").toString(), "c.jpg", verified.length(), verified.name,
      sha256 = fluidSha256(verified))
    fluidWriteIndex(folder, fluidReadIndex(folder).entries + entry, ::FileOutputStream)
    // E-102: a sessione inattiva il pezzo Verified pendente (senza file finale) è esposto in copiesToReview col suo nome.
    val pendingBefore = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(verified, pendingBefore.file)
    assertEquals("c.jpg", pendingBefore.displayName)
    assertTrue(!FluidShareInFiles.discardCopyToReview(folder, short))
    assertTrue(FluidShareInFiles.dropNow(folder))
    assertTrue(!short.exists())
    assertTrue(!File(folder, "a.jpg").exists())
    assertTrue(verified.isFile)
    assertEquals(FluidIndexState.Verified, fluidReadIndex(folder).entries.single().state)
    val pendingAfter = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(verified, pendingAfter.file)
    assertEquals("c.jpg", pendingAfter.displayName)
  }

  @Test fun e87ExpiryAndDropNowLeaveACopyInProgressAlone() = runBlocking {
    val folder = newFolder()
    val files = incoming(share("a.jpg", "b.jpg"))
    var tested = false
    val copies = fluidCopyIncoming(io(::FileOutputStream), files, policy, folder, { progress ->
      if (progress.fileIndex == 0 && File(folder, "a.jpg").isFile) {
        // Fra i due file: il primo è già pubblicato e il secondo pezzo non esiste ancora.
        assertTrue(!FluidShareInFiles.dropNow(folder))
        FluidShareInFiles.clean(folder.parentFile!!, olderThanMillis = 0, now = Long.MAX_VALUE)
        assertIntact(folder, "a.jpg", "E-87: la sessione sta ancora copiando")
        tested = true
      }
    })
    assertTrue(tested)
    assertEquals(listOf(true, true), copies.map { it.ok })
    assertTrue(FluidShareInFiles.dropNow(folder))
    assertTrue(!folder.exists())
  }

  /**
   * La morte in ogni punto dalla fine della scrittura del primo file (la chiusura del suo pezzo) in poi, col permesso
   * scaduto: l'altra app rifiuta ogni nuova apertura. Per ogni file già scritto per intero quando il processo muore:
   * - il suo contenuto intero non si perde mai, né visibile né nascosto (sulla base il pezzo si cancellava);
   * - dalla prima scrittura dell'indice dopo la chiusura del pezzo (la verifica registrata) la copia si riprende, senza
   *   riaprire l'altra app;
   * - prima (l'esito incerto: scritto, ma la verifica non è nell'indice) il pezzo intero resta nascosto, anche dopo un
   *   secondo tentativo rifiutato, e non diventa mai una copia.
   * Poi il permesso torna: tutto arriva coi nomi di sempre, e nessun pezzo resta.
   */
  @Test fun aDeathAfterTheWritingLosesNoWholeCopyAndResumesTheVerifiedOnes() {
    val intent = share("a.jpg", "b.jpg")
    val files = incoming(intent)
    val dry = ArrayList<String>()
    val dryFolder = newFolder().apply { mkdirs() }
    runBlocking { fluidCopyIncoming(io(dying(-1, dryFolder, File(dryFolder.path + "-foto"), dry)), files, policy, dryFolder, {}) }
    assertEquals("otto punti di morte per file", 16, dry.size)
    // La fine della scrittura di ogni file: la chiusura del suo pezzo.
    val ends = dry.indices.filter { dry[it].startsWith("chiude $FluidShareInPartPrefix") }
    assertEquals("un pezzo per file: $dry", names.size, ends.size)
    var uncertain = 0
    var verified = 0
    for (at in ends.first() until dry.size) {
      F8p100OtherApp.reset()
      val folder = newFolder().apply { mkdirs() }
      val shot = File(folder.path + "-foto")
      val events = ArrayList<String>()
      val death = runCatching { runBlocking { fluidCopyIncoming(io(dying(at, folder, shot, events)), files, policy, folder, {}) } }.exceptionOrNull()
      assertTrue("punto $at: la morte c'è stata ($death)", death is Death)
      folder.deleteRecursively()
      shot.copyRecursively(folder, overwrite = true)
      val where = "punto $at (${events.last()})"
      val wholeAtDeath = names.associateWith { wholeIn(folder, it) }
      // L'attività rifatta riceve di nuovo l'arrivo, col permesso scaduto; si contano solo le aperture di dopo la morte.
      F8p100OtherApp.refuseAll()
      F8p100OtherApp.opened.clear()
      val again = received(intent, folder)
      names.forEachIndexed { i, name ->
        val end = ends[i]
        if (at < end) return@forEachIndexed
        assertTrue("$where: $name era intero alla morte (${folder.list()?.toList()})", wholeAtDeath.getValue(name).isNotEmpty())
        assertTrue("$where: la copia intera di $name non si perde (alla morte in ${wholeAtDeath[name]}, ora ${folder.list()?.toList()})",
          wholeIn(folder, name).isNotEmpty())
        val copy = again.copies[i]
        if (at > end + 2) {
          verified++
          assertTrue("$where: $name, verificato, si riprende (${copy.problem})", copy.ok)
          assertEquals("$where: col suo nome", name, copy.file!!.name)
          assertIntact(folder, name, "$where: la copia ripresa")
          assertEquals("$where: $name non si chiede di nuovo all'altra app", 0, opens(name))
        } else if (!copy.ok) {
          uncertain++
          assertTrue("$where: il pezzo intero di $name, dall'esito incerto, resta nascosto (${folder.list()?.toList()})",
            wholeIn(folder, name).any { it.startsWith(FluidShareInPartPrefix) })
          assertTrue("$where: un pezzo dall'esito incerto non è una copia", FluidShareInFiles.completeCopies(folder).none { it.name.startsWith(".") })
        }
      }
      // Nessun pezzo a metà: ogni pezzo che resta ha una copia intera.
      pieces(folder).forEach { piece ->
        assertTrue("$where: il pezzo ${piece.name} che resta è intero", names.any { piece.readBytes().contentEquals(F8p100OtherApp.content(it)) })
      }
      assertTrue("$where: il temporaneo dell'indice si toglie", !File(folder, ".fluid-share-in-index.tmp").exists())
      // Un secondo tentativo rifiutato non toglie niente.
      val kept = names.associateWith { wholeIn(folder, it) }
      received(intent, folder)
      names.forEach { name ->
        if (kept.getValue(name).isNotEmpty()) assertTrue("$where: un secondo tentativo rifiutato non toglie $name", wholeIn(folder, name).isNotEmpty())
      }
      // Il permesso torna (una condivisione nuova della stessa cosa): tutto arriva, coi nomi di sempre, e i pezzi se ne vanno.
      F8p100OtherApp.reset()
      val third = received(intent, folder)
      assertEquals("$where: tutto arriva", listOf(true, true), third.copies.map { it.ok })
      assertEquals("$where: i nomi di sempre, nessun «(2)»", names, visible(folder))
      names.forEach { assertIntact(folder, it, "$where: alla fine") }
      assertTrue("$where: con le copie verificate nessun pezzo resta: ${pieces(folder).map { it.name }}", pieces(folder).isEmpty())
    }
    assertTrue("ci sono punti dall'esito incerto ($uncertain) e punti verificati ($verified)", uncertain > 0 && verified > 0)
  }

  /**
   * Il caso di E-80 lasciato da una versione di prima: la copia di b era intera e controllata, ma la morte è arrivata prima
   * che l'indice la nominasse. Un pezzo che l'indice non nomina può essere l'unica copia: non si cancella mai.
   */
  @Test fun aWholePieceTheIndexDoesNotNameIsNeverDeleted() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    F8p100OtherApp.broken += "b.jpg"
    received(intent, folder)
    val piece = File(folder, FluidShareInPartPrefix + "00000000000000b8").apply { writeBytes(F8p100OtherApp.content("b.jpg")) }
    F8p100OtherApp.reset()
    F8p100OtherApp.refuseAll()
    val again = received(intent, folder)
    assertIntact(folder, "a.jpg", "la ripresa accanto a un pezzo che l'indice non nomina")
    assertTrue("il pezzo intero che l'indice non nomina resta (${folder.list()?.toList()})", piece.isFile)
    assertArrayEquals("e resta intero", F8p100OtherApp.content("b.jpg"), piece.readBytes())
    assertEquals("non diventa una copia: l'esito non si sa", listOf(true, false), again.copies.map { it.ok })
    assertEquals(listOf("a.jpg"), FluidShareInFiles.completeCopies(folder).map { it.name })
    // Il permesso torna: b arriva col suo nome, e il pezzo di prima l'engine non lo tocca (non sa di chi è).
    F8p100OtherApp.reset()
    val third = received(intent, folder)
    assertEquals(listOf(true, true), third.copies.map { it.ok })
    assertEquals(names, visible(folder))
    assertTrue("il pezzo che l'indice non nomina non si tocca", piece.isFile)
  }

  // --- E-79 · La copia passata all'app -------------------------------------------------------------------------------

  /**
   * `FluidShareInFiles.release(folder, files)` per riflessione (sulla base non c'è: allora non fa niente e dà false). È una
   * funzione sospesa: la chiamata le passa la continuazione di [runBlocking].
   */
  private fun release(folder: File, files: List<File>): Boolean {
    val method = FluidShareInFiles::class.java.methods.firstOrNull {
      it.name == "release" && it.parameterTypes.toList() == listOf(File::class.java, Collection::class.java, Continuation::class.java)
    } ?: return false
    return runBlocking { suspendCoroutineUninterceptedOrReturn<Any?> { c -> method.invoke(FluidShareInFiles, folder, files, c) } } == true
  }

  /**
   * Archive dà all'app le copie dell'arrivo (tutte insieme, prima di spostarne una), sposta a e muore prima di spostare b.
   * Il foglio ricreato riceve di nuovo l'intent: b, ancora nella cartella, non è più dell'engine e non si riprende.
   */
  @Test fun aCopyReleasedToTheAppIsNotTakenBackByARecreatedSheet() {
    val folder = newFolder()
    val intent = share("a.jpg", "b.jpg")
    val first = received(intent, folder)
    assertEquals(listOf(true, true), first.copies.map { it.ok })
    val released = release(folder, first.copies.map { it.file!! })
    val appFolder = File(context.filesDir, "archivio-f8p108").apply { deleteRecursively(); mkdirs() }
    assertTrue(File(folder, "a.jpg").renameTo(File(appFolder, "a.jpg")))
    F8p100OtherApp.refuseAll()
    val again = received(intent, folder)
    assertEquals("nessuna delle due copie passate all'app si riprende come dell'engine", listOf(false, false), again.copies.map { it.ok })
    assertTrue("per l'engine non sono copie sue: ${FluidShareInFiles.completeCopies(folder)}", FluidShareInFiles.completeCopies(folder).isEmpty())
    assertIntact(folder, "b.jpg", "la copia passata all'app e non ancora spostata")
    // Il permesso torna: l'engine fa copie sue; quella dell'app, ancora nella cartella, non si tocca.
    F8p100OtherApp.reset()
    val third = received(intent, folder)
    assertEquals(listOf(true, true), third.copies.map { it.ok })
    assertEquals("la copia nuova di b non prende il nome di quella dell'app", listOf("a.jpg", "b (2).jpg"), third.copies.map { it.file!!.name })
    assertIntact(folder, "b.jpg", "la copia dell'app dopo la ricopia")
    assertArrayEquals(F8p100OtherApp.content("a.jpg"), File(appFolder, "a.jpg").readBytes())
    assertTrue("il rilascio risponde di sì", released)
  }
}
