package dev.antigravity.fluidengine.sharein

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import java.io.IOException

/**
 * Un'altra app finta che condivide: file veri col loro nome e (se lo dice) il peso. Un file in [broken] non risponde
 * (`IOException`, l'app occupata); uno in [denied] non ha più il permesso (`SecurityException`, l'attività che lo aveva
 * ricevuto si è chiusa, o l'altra app lo ha tolto).
 */
class F8p88OtherApp : ContentProvider() {
  companion object {
    const val Authority = "com.altra.app.condivisione"
    val broken: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    val denied: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    val opened: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())

    /** nome → (byte veri, peso dichiarato). */
    val files: Map<String, Pair<Int, Long?>> = mapOf(
      "a.jpg" to (3 * 1024 to 3L * 1024),
      "b.jpg" to (3 * 1024 to 3L * 1024),
      "senza-peso.bin" to (3 * 1024 to null),
      "Pagella.pdf" to (1024 to 1024L),
    )

    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String = if (uri.lastPathSegment!!.endsWith(".pdf")) "application/pdf" else "image/jpeg"

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
    val (_, size) = files[uri.lastPathSegment] ?: return null
    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(uri.lastPathSegment, size)) }
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val name = uri.lastPathSegment ?: throw FileNotFoundException()
    opened += name
    if (name in denied) throw SecurityException("Permesso scaduto")
    if (name in broken) throw IOException("L'altra app non risponde")
    val (bytes, _) = files[name] ?: throw FileNotFoundException(name)
    val file = File(context!!.cacheDir, "altra-app-$name")
    if (!file.exists() || file.length() != bytes.toLong()) file.outputStream().use { out -> out.write(ByteArray(bytes) { (it % 251).toByte() }) }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/**
 * F8.88 · Le richieste di Pampa Archive sul modello e sulla copia, con Uri finti e mai il foglio di Android:
 * - E-55 · la cartella delle copie private la sceglie l'app (di serie la cache, come prima), e la pulizia la decide lei;
 * - E-56 · «Riprova» ricopia i file scartati con «non si legge», e un permesso che non c'è più lo dice con un esito,
 *   senza eccezioni;
 * - E-54 · le regole pure del nome con l'estensione protetta e della copia rinominata.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p88ShareInModelTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun start() {
    Robolectric.setupContentProvider(F8p88OtherApp::class.java, F8p88OtherApp.Authority)
    F8p88OtherApp.broken.clear()
    F8p88OtherApp.denied.clear()
    F8p88OtherApp.opened.clear()
  }

  /** Una condivisione vera: gli Uri anche nel `ClipData`, con la concessione di lettura (E-57), come fa `startActivity`. */
  private fun many(vararg names: String): Intent {
    val uris = names.map { F8p88OtherApp.uri(it) }
    return Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
      .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      .also { it.clipData = android.content.ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { u -> addItem(android.content.ClipData.Item(u)) } } }
  }

  /** Uno stato che ha già ricevuto [intent] nella cartella [into]. */
  private fun received(intent: Intent, into: File = File(FluidShareInFiles.sessionPath(context)), policy: FluidShareInPolicy = FluidShareInPolicy()) =
    FluidShareInState(policy).also { runBlocking { it.receive(context, intent, into) } }

  // --- E-55 · La cartella delle copie --------------------------------------------------------------------------------

  @Test fun byDefaultTheCopiesStayInTheCacheAsBefore() {
    val state = received(many("a.jpg"), into = File(FluidShareInFiles.sessionPath(context)))
    val folder = state.folder!!
    assertEquals("di serie la cartella dell'arrivo sta in cacheDir/fluid-share-in", FluidShareInFiles.root(context), folder.parentFile)
    assertEquals(File(context.cacheDir, "fluid-share-in"), FluidShareInFiles.root(context))
    assertEquals(folder, state.copies.single().file!!.parentFile)
  }

  @Test fun anAppFolderKeepsTheCopiesOutOfTheCache() {
    val root = File(context.filesDir, "arrivi-archivio")
    val state = received(many("a.jpg", "b.jpg"), into = File(FluidShareInFiles.sessionPath(root)))
    assertEquals(root, state.folder!!.parentFile)
    assertTrue(state.copies.all { it.ok && it.file!!.parentFile == state.folder })
    assertFalse("niente nella cache", state.copies.any { it.file!!.path.startsWith(context.cacheDir.path) })
    assertEquals(root, FluidShareInFiles.newSession(root).parentFile)
  }

  @Test fun cleaningAnAppFolderIsTheAppsChoice() {
    val root = File(context.filesDir, "arrivi-pulizia").apply { deleteRecursively(); mkdirs() }
    val day = 24L * 60 * 60 * 1000
    val now = 100L * day
    val old = FluidShareInFiles.newSession(root).apply { File(this, "x.jpg").writeText("x"); setLastModified(now - 31 * day) }
    val young = FluidShareInFiles.newSession(root).apply { File(this, "y.jpg").writeText("y"); setLastModified(now - 29 * day) }
    // La pulizia della cache non tocca la cartella dell'app.
    FluidShareInFiles.clean(context, olderThanMillis = 0L, now = now)
    assertTrue(old.exists() && young.exists())
    // L'app pulisce la sua coi suoi 30 giorni.
    FluidShareInFiles.clean(root, olderThanMillis = 30 * day, now = now)
    assertFalse("oltre 30 giorni se ne va", old.exists())
    assertTrue("sotto i 30 giorni resta", young.exists())
  }

  // --- E-56 · «Riprova» ---------------------------------------------------------------------------------------------

  @Test fun aFileThatDidNotAnswerArrivesOnRetry() {
    F8p88OtherApp.broken += "b.jpg"
    val state = received(many("a.jpg", "b.jpg"))
    assertEquals(listOf(true, false), state.copies.map { it.ok })
    assertEquals(listOf("b.jpg"), state.retryable.map { it.source.name })
    assertEquals(FluidShareInPhase.Ready, state.phase)

    F8p88OtherApp.broken.clear()
    val result = runBlocking { state.retry(context) }
    assertEquals(listOf(FluidShareInRetryOutcome.Copied), result.retried.map { it.outcome })
    assertEquals(listOf("b.jpg"), result.recovered.map { it.file!!.name })
    assertTrue(state.copies.all { it.ok })
    assertTrue("nella stessa cartella dell'arrivo", state.copies.all { it.file!!.parentFile == state.folder })
    assertEquals(listOf("a.jpg", "b.jpg"), state.content!!.files.map { it.name })
    assertEquals(3L * 1024, state.content!!.files[1].length())
    assertTrue(state.retryable.isEmpty())
    assertEquals(FluidShareInPhase.Ready, state.phase)
    assertNull(state.progress)
  }

  @Test fun aPermissionThatIsGoneIsAnOutcomeNotAnException() {
    F8p88OtherApp.broken += "b.jpg"
    val state = received(many("a.jpg", "b.jpg"))
    // L'attività che aveva ricevuto si è chiusa: il permesso non c'è più.
    F8p88OtherApp.broken.clear()
    F8p88OtherApp.denied += "b.jpg"
    val result = runCatching { runBlocking { state.retry(context) } }
    assertTrue("niente eccezione: ${result.exceptionOrNull()}", result.isSuccess)
    assertEquals(listOf(FluidShareInRetryOutcome.PermissionGone), result.getOrThrow().retried.map { it.outcome })
    assertEquals(listOf("b.jpg"), result.getOrThrow().permissionGone.map { it.name })
    assertTrue("non si riprova più", state.retryable.isEmpty())
    assertEquals(FluidShareInPhase.Ready, state.phase)
    assertTrue(statusText(state, FluidShareInLabels(), failed = false), "b.jpg (permesso scaduto" in statusText(state, FluidShareInLabels(), failed = false))
    assertTrue("permission expired" in statusText(state, FluidShareInLabels.english(), failed = false))

    val opens = F8p88OtherApp.opened.count { it == "b.jpg" }
    val again = runBlocking { state.retry(context) }
    assertTrue(again.nothingToRetry)
    assertEquals("il permesso scaduto non si richiede", opens, F8p88OtherApp.opened.count { it == "b.jpg" })
  }

  @Test fun stillUnreadableCanBeTriedAgainLater() {
    F8p88OtherApp.broken += "b.jpg"
    val state = received(many("a.jpg", "b.jpg"))
    val first = runBlocking { state.retry(context) }
    assertEquals(listOf(FluidShareInRetryOutcome.StillUnreadable), first.retried.map { it.outcome })
    assertEquals(listOf("b.jpg"), state.retryable.map { it.source.name })
    F8p88OtherApp.broken.clear()
    assertEquals(listOf(FluidShareInRetryOutcome.Copied), runBlocking { state.retry(context) }.retried.map { it.outcome })
  }

  @Test fun whenNothingArrivedARetryCanMakeItReady() {
    F8p88OtherApp.broken += "a.jpg"
    val state = received(many("a.jpg"))
    assertEquals(FluidShareInPhase.Nothing, state.phase)
    assertNull(state.content)
    F8p88OtherApp.broken.clear()
    runBlocking { state.retry(context) }
    assertEquals(FluidShareInPhase.Ready, state.phase)
    assertEquals(listOf("a.jpg"), state.content!!.files.map { it.name })
  }

  @Test fun theCapsCountWhatAlreadyArrived() {
    // 5 KB in tutto: a.jpg (3 KB) è arrivato; senza-peso.bin (3 KB veri, peso non detto) non rispondeva.
    F8p88OtherApp.broken += "senza-peso.bin"
    val state = received(many("a.jpg", "senza-peso.bin"), policy = FluidShareInPolicy(maxTotalBytes = 5L * 1024))
    F8p88OtherApp.broken.clear()
    val result = runBlocking { state.retry(context) }
    val retried = result.retried.single()
    assertEquals(FluidShareInRetryOutcome.NotAccepted, retried.outcome)
    assertEquals(FluidShareInProblem.TooLarge, retried.copy.problem)
    assertEquals("la copia a metà si cancella", listOf("a.jpg"), state.folder!!.listFiles()!!.map { it.name })
  }

  @Test fun aRetryWhileBusyDoesNothing() {
    F8p88OtherApp.broken += "b.jpg"
    val state = received(many("a.jpg", "b.jpg"))
    F8p88OtherApp.broken.clear()
    state.phase = FluidShareInPhase.Saving
    val opens = F8p88OtherApp.opened.size
    assertTrue(runBlocking { state.retry(context) }.nothingToRetry)
    assertEquals(opens, F8p88OtherApp.opened.size)
    assertEquals(FluidShareInPhase.Saving, state.phase)
  }

  @Test fun theLowLevelRetryLeavesOtherProblemsAlone() {
    val into = FluidShareInFiles.newSession(context)
    val other = listOf(
      FluidCopiedFile(FluidIncomingFile(F8p88OtherApp.uri("a.jpg"), "image/jpeg", "a.jpg", 3L * 1024), null, FluidShareInProblem.TooLarge),
      FluidCopiedFile(FluidIncomingFile(F8p88OtherApp.uri("b.jpg"), "image/jpeg", "b.jpg", 3L * 1024), null, FluidShareInProblem.TypeNotAccepted),
    )
    val result = runBlocking { FluidShareIn.retry(context, other, FluidShareInPolicy(), into) }
    assertTrue(result.nothingToRetry)
    assertEquals(other, result.copies)
    assertTrue("niente si apre", F8p88OtherApp.opened.isEmpty())
    // Un Uri dell'app stessa, scartato come «non si legge» da chi chiama a mano, non si apre lo stesso.
    val own = FluidCopiedFile(FluidIncomingFile(Uri.parse("file:///sdcard/x.jpg"), "image/jpeg", "x.jpg", 1L), null, FluidShareInProblem.Unreadable)
    val refused = runBlocking { FluidShareIn.retry(context, listOf(own), FluidShareInPolicy(), into) }
    assertEquals(FluidShareInRetryOutcome.NotAccepted, refused.retried.single().outcome)
    assertEquals(FluidShareInProblem.UnsafeUri, refused.copies.single().problem)
  }

  // --- E-54 · Il nome con l'estensione protetta ----------------------------------------------------------------------

  @Test fun theNameSplitsBeforeARealExtension() {
    assertEquals("Pagella" to ".pdf", fluidSplitName("Pagella.pdf"))
    assertEquals("foto.del.mare" to ".jpeg", fluidSplitName("foto.del.mare.jpeg"))
    assertEquals(".gitignore" to "", fluidSplitName(".gitignore"))
    assertEquals("senza" to "", fluidSplitName("senza"))
    assertEquals("finisce." to "", fluidSplitName("finisce."))
    assertEquals("Verbale. riunione di marzo" to "", fluidSplitName("Verbale. riunione di marzo"))
    assertEquals("x.estensionelunghissima" to "", fluidSplitName("x.estensionelunghissima"))
  }

  @Test fun aWrittenNameIsCleanedLikeTheCopies() {
    assertEquals("Pagella_primo quadrimestre", fluidCleanStem("  Pagella/primo quadrimestre  "))
    assertEquals("a_b_c", fluidCleanStem("a:b*c"))
    assertEquals("", fluidCleanStem("  ..  "))
  }

  @Test fun theSingleFileNameKeepsItsExtension() {
    val state = received(many("Pagella.pdf"))
    assertNotNull(state.single)
    assertEquals("Pagella.pdf", state.singleName())
    state.nameStem = "Pagella del primo quadrimestre"
    assertEquals("Pagella del primo quadrimestre.pdf", state.singleName())
    state.nameStem = "   "
    assertNull("un nome vuoto non si salva", state.singleName())
    assertNull("con due file il nome non si cambia", received(many("a.jpg", "b.jpg")).single)
  }

  @Test fun theCopyIsRenamedInItsFolder() {
    val dir = FluidShareInFiles.newSession(context)
    val file = File(dir, "foto.jpg").apply { writeText("ciao") }
    val renamed = fluidRenameCopy(file, "Al mare.jpg")
    assertEquals(File(dir, "Al mare.jpg"), renamed)
    assertEquals("ciao", renamed.readText())
    assertFalse(file.exists())
    // Solo le maiuscole: passa da un nome di mezzo, e il contenuto resta.
    val upper = fluidRenameCopy(renamed, "AL MARE.jpg")
    assertEquals("AL MARE.jpg", upper.name)
    assertEquals("ciao", upper.readText())
    assertEquals(listOf("AL MARE.jpg"), dir.listFiles()!!.map { it.name })
  }

  @Test fun theExtensionIsShownButTheCursorStaysInTheName() {
    val suffix = FluidShareInExtensionSuffix(".pdf", Color.Gray)
    val shown = suffix.filter(AnnotatedString("Pagella"))
    assertEquals("Pagella.pdf", shown.text.text)
    assertEquals(7, shown.offsetMapping.originalToTransformed(7))
    assertEquals("un tocco sull'estensione torna in fondo al nome", 7, shown.offsetMapping.transformedToOriginal(11))
    assertEquals(3, shown.offsetMapping.transformedToOriginal(3))
    assertEquals("Leggimi", FluidShareInExtensionSuffix("", Color.Gray).filter(AnnotatedString("Leggimi")).text.text)
  }
}
