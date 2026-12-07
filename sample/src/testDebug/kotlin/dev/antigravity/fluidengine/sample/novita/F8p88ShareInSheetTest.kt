package dev.antigravity.fluidengine.sample.novita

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sharein.FluidShareInContent
import dev.antigravity.fluidengine.sharein.FluidShareInDestination
import dev.antigravity.fluidengine.sharein.FluidShareInPhase
import dev.antigravity.fluidengine.sharein.FluidShareInPolicy
import dev.antigravity.fluidengine.sharein.FluidShareInSheet
import dev.antigravity.fluidengine.sharein.FluidShareInState
import dev.antigravity.fluidengine.sharein.FluidShareInTags
import dev.antigravity.fluidengine.sharein.rememberFluidShareInState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CountDownLatch

/**
 * Un'altra app che condivide e a volte non risponde: un file in [broken] lancia `IOException` (l'app occupata), uno in
 * [denied] `SecurityException` (il permesso non c'è più).
 */
class F8p88FlakyApp : ContentProvider() {
  companion object {
    const val Authority = "dev.antigravity.altraapp.ballerina"
    val broken: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    val denied: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /**
     * R7-C5: se c'e', l'app non apre nessun file finche' la prova non lo lascia andare (`countDown`): la copia del foglio
     * resta ferma dove la prova la vuole, senza un tempo di attesa. Si toglie in [F8p88ShareInSheetTest.stop].
     */
    @Volatile var hold: CountDownLatch? = null
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String = if (uri.lastPathSegment!!.endsWith(".pdf")) "application/pdf" else "image/jpeg"

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
    MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(uri.lastPathSegment, 4096L)) }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    hold?.await()
    val name = uri.lastPathSegment ?: throw FileNotFoundException()
    if (name in denied) throw SecurityException("Permesso scaduto")
    if (name in broken) throw IOException("L'altra app non risponde")
    val file = File(context!!.cacheDir, "ballerina-$name").apply { if (length() != 4096L) writeBytes(ByteArray(4096) { 3 }) }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/**
 * F8.88 · Il foglio degli arrivi con le richieste di Pampa Archive, col dito vero (Robolectric, mai il foglio di Android):
 * - E-54 · il nome di un file solo si cambia con l'estensione protetta; «Scegli…» apre la scelta dell'app prima di «Salva»
 *   e la cartella scelta compare fra le destinazioni;
 * - E-55 · con `copiesIn` le copie stanno nella cartella dell'app;
 * - E-56 · «Riprova» riporta un file che non rispondeva, e un permesso scaduto lo dice la riga di stato.
 * Di serie (senza i parametri nuovi) niente di tutto questo compare: il foglio di prima.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p88ShareInSheetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = compose.activity
  private val policy = FluidShareInPolicy()
  private val destinations = listOf(FluidShareInDestination("appunti", "Appunti"), FluidShareInDestination("scuola", "Scuola"))

  @Before fun start() {
    // Gli intent costruiti dalla prova non arrivano da un lancio Android.
    val activity = compose.activity
    ReflectionHelpers.setField(activity, "mInitialCaller", null)
    activity.setIntent(activity.intent)
    Robolectric.setupContentProvider(F8p88FlakyApp::class.java, F8p88FlakyApp.Authority)
    F8p88FlakyApp.broken.clear()
    F8p88FlakyApp.denied.clear()
    F8p88FlakyApp.hold = null
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    // Una copia ancora ferma non resta appesa dopo la prova.
    F8p88FlakyApp.hold?.countDown()
    F8p88FlakyApp.hold = null
    FluidGlassDiagnostics.resetForTesting()
  }

  /** Una condivisione vera: gli Uri nel `ClipData` con la concessione di lettura, come fa `startActivity` (E-57). */
  private fun share(vararg names: String): Intent {
    val uris = names.map { F8p88FlakyApp.uri(it) }
    val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    intent.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }

  private fun sheet(
    intent: Intent,
    destinations: List<FluidShareInDestination> = this.destinations,
    editableName: Boolean = false,
    onChoose: (suspend () -> FluidShareInDestination?)? = null,
    showRetry: Boolean = false,
    copiesIn: File? = null,
    onState: (FluidShareInState) -> Unit = {},
    onSave: (FluidShareInDestination, FluidShareInContent) -> Unit,
  ) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(intent, policy, copiesIn = copiesIn)
        onState(state)
        FluidShareInSheet(state, destinations, onSave = { d, c -> onSave(d, c) }, onClose = {}, title = "Pampa Archive",
          editableName = editableName, onChooseDestination = onChoose, showRetry = showRetry)
      }
    }
  }

  /** Il lavoro della sessione (`Dispatchers.Main` del ViewModel) gira fuori dall'orologio di Compose: si fa girare a mano. */
  private fun settle(until: () -> Boolean) {
    // Il limite serve solo a non restare appesi se qualcosa si rompe (R7-C5): la prova va avanti appena la condizione e'
    // vera, e con il PC carico (il lotto intero) un limite stretto scattava prima del tempo.
    compose.waitUntil(60_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      until()
    }
  }

  private fun exists(tag: String) = runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess
  private fun ready() = runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess
  private fun status(): String =
    compose.onAllNodes(hasAnyAncestor(hasTestTag(FluidShareInTags.Status)), useUnmergedTree = true).fetchSemanticsNodes()
      .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } }.joinToString("\n")

  // --- Di serie: il foglio di prima ---------------------------------------------------------------------------------

  @Test fun byDefaultNothingNewAppears() {
    F8p88FlakyApp.broken += "b.jpg"
    sheet(share("a.jpg", "b.jpg"), onSave = { _, _ -> })
    settle { ready() }
    assertFalse("niente campo del nome", exists(FluidShareInTags.Name))
    assertFalse("niente «Scegli…»", exists(FluidShareInTags.Choose))
    assertFalse("niente «Riprova»", exists(FluidShareInTags.Retry))
  }

  @Test fun byDefaultASingleFileKeepsItsName() {
    sheet(share("Pagella.pdf"), onSave = { _, _ -> })
    settle { ready() }
    assertFalse("un file solo, ma il nome non si cambia se l'app non lo chiede", exists(FluidShareInTags.Name))
  }

  // --- E-54 · Il nome di un file solo -------------------------------------------------------------------------------

  private fun nameField() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidShareInTags.Name)))

  @Test fun aSingleFileCanBeRenamedAndKeepsItsExtension() {
    var saved: FluidShareInContent? = null
    sheet(share("Pagella.pdf"), editableName = true, onSave = { _, c -> saved = c })
    settle { ready() && exists(FluidShareInTags.Name) }
    val shown = nameField().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    assertEquals("si scrive il nome; «.pdf» si vede dopo, fuori dal testo", "Pagella", shown?.removeSuffix(".pdf"))
    // Un nome vuoto spegne «Salva».
    nameField().performTextReplacement("   ")
    compose.waitForIdle()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    nameField().performTextReplacement("Pagella primo quadrimestre")
    compose.waitForIdle()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled()
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    val file = saved!!.files.single()
    // F8.97 (E-71): la copia non si rinomina; il nome scritto arriva come nome finale.
    assertEquals("l'estensione resta", "Pagella primo quadrimestre.pdf", saved!!.nameOf(file))
    assertEquals("la copia resta col suo nome", "Pagella.pdf", file.name)
    assertEquals(4096L, file.length())
  }

  @Test fun twoFilesHaveNoNameField() {
    sheet(share("a.jpg", "b.jpg"), editableName = true, onSave = { _, _ -> })
    settle { ready() }
    assertFalse(exists(FluidShareInTags.Name))
  }

  // --- E-54 · «Scegli…» prima di «Salva» ----------------------------------------------------------------------------

  @Test fun chooseOpensTheAppPickerBeforeSave() {
    var asked = 0
    var answer = CompletableDeferred<FluidShareInDestination?>()
    var saved: FluidShareInDestination? = null
    var state: FluidShareInState? = null
    sheet(share("a.jpg"), destinations = emptyList(), onChoose = { asked++; answer.await() }, onState = { state = it }, onSave = { d, _ -> saved = d })
    // R7-C5: «Salva» si accende con la copia finita e una cartella scelta. La prova aspetta la copia (la fase «Pronto»), non
    // un tempo: con il PC carico la copia non era finita quando si controllava «Salva» (caduta nel lotto della R28), e prima
    // della copia «Salva» e' spento anche con una cartella scelta, quindi il controllo qui sotto sarebbe stato vero lo stesso.
    settle { exists(FluidShareInTags.Choose) && state?.phase == FluidShareInPhase.Ready }
    // Nessuna destinazione ancora: «Salva» resta spento, il foglio delle cartelle non si apre al tocco di «Salva».
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.onNodeWithTag(FluidShareInTags.Choose).performTouchInput { click() }
    settle { asked == 1 }
    assertEquals(1, asked)
    // Annullato: niente cambia.
    answer.complete(null)
    settle { true }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    // Di nuovo, e questa volta l'app sceglie.
    answer = CompletableDeferred()
    compose.onNodeWithTag(FluidShareInTags.Choose).performTouchInput { click() }
    settle { asked == 2 }
    assertEquals(2, asked)
    answer.complete(FluidShareInDestination("ricette", "Ricette", "Archivio › Casa"))
    // La cartella scelta compare fra le destinazioni, scelta, e «Salva» si accende: si aspetta che accada (la scelta passa dal
    // filo della sessione, fuori dall'orologio di Compose), poi si controlla com'e' fatta.
    settle { exists(FluidShareInTags.destination("ricette")) && ready() }
    val row = compose.onNodeWithTag(FluidShareInTags.destination("ricette")).fetchSemanticsNode()
    assertEquals("la cartella scelta compare, scelta", true, row.config.getOrNull(SemanticsProperties.Selected))
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled()
    assertNull("«Salva» parte solo dopo", saved)
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    assertEquals("ricette", saved!!.id)
  }

  @Test fun saveStaysOffWhileTheCopyIsHeldEvenWithAFolderChosen() {
    // R7-C5: la caduta della R28, resa ferma. Con la copia trattenuta una cartella scelta non accende «Salva»: si accende
    // quando la copia finisce, e solo allora. Una prova che controllava «Salva» subito dopo la scelta, senza aspettare la
    // copia, cadeva proprio qui.
    val hold = CountDownLatch(1)
    F8p88FlakyApp.hold = hold
    var state: FluidShareInState? = null
    sheet(share("a.jpg"), destinations = emptyList(), onChoose = { FluidShareInDestination("ricette", "Ricette") }, onState = { state = it }, onSave = { _, _ -> })
    settle { exists(FluidShareInTags.Choose) }
    compose.onNodeWithTag(FluidShareInTags.Choose).performTouchInput { click() }
    settle { exists(FluidShareInTags.destination("ricette")) }
    assertNotEquals("la copia e' trattenuta", FluidShareInPhase.Ready, state!!.phase)
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    hold.countDown()
    settle { ready() }
    assertEquals(FluidShareInPhase.Ready, state!!.phase)
    val row = compose.onNodeWithTag(FluidShareInTags.destination("ricette")).fetchSemanticsNode()
    assertEquals("la cartella scelta e' ancora scelta", true, row.config.getOrNull(SemanticsProperties.Selected))
  }

  @Test fun theChosenFolderJoinsTheListAndTheListStillWorks() {
    var saved: FluidShareInDestination? = null
    sheet(share("a.jpg"), onChoose = { FluidShareInDestination("bollette", "Bollette") }, onSave = { d, _ -> saved = d })
    settle { ready() && exists(FluidShareInTags.Choose) }
    compose.onNodeWithTag(FluidShareInTags.Choose).performTouchInput { click() }
    compose.waitForIdle()
    assertTrue(exists(FluidShareInTags.destination("bollette")))
    // Il dito torna su una destinazione della lista.
    compose.onNodeWithTag(FluidShareInTags.destination("scuola")).performTouchInput { click() }
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    assertEquals("scuola", saved!!.id)
  }

  // --- E-55 · La cartella delle copie ------------------------------------------------------------------------------

  @Test fun copiesInPutsThePrivateCopiesInTheAppFolder() {
    val root = File(context.filesDir, "arrivi-archivio")
    var state: FluidShareInState? = null
    var saved: FluidShareInContent? = null
    sheet(share("a.jpg"), copiesIn = root, onState = { state = it }, onSave = { _, c -> saved = c })
    settle { ready() }
    assertEquals(root, state!!.folder!!.parentFile)
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    assertTrue("la copia sta nei file privati, non nella cache", saved!!.files.single().path.startsWith(root.path))
  }

  // --- E-56 · «Riprova» -------------------------------------------------------------------------------------------

  @Test fun retryBringsBackAFileThatDidNotAnswer() {
    F8p88FlakyApp.broken += "b.jpg"
    var saved: FluidShareInContent? = null
    sheet(share("a.jpg", "b.jpg"), showRetry = true, onSave = { _, c -> saved = c })
    settle { ready() && exists(FluidShareInTags.Retry) }
    assertTrue(status(), "b.jpg (non si legge)" in status())
    F8p88FlakyApp.broken.clear()
    compose.onNodeWithTag(FluidShareInTags.Retry).performTouchInput { click() }
    settle { !exists(FluidShareInTags.Retry) && ready() }
    assertFalse(status(), "Non arrivati" in status())
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    assertEquals(listOf("a.jpg", "b.jpg"), saved!!.files.map { it.name })
  }

  @Test fun aPermissionThatIsGoneIsSaidAndNotRetried() {
    F8p88FlakyApp.broken += "b.jpg"
    sheet(share("a.jpg", "b.jpg"), showRetry = true, onSave = { _, _ -> })
    settle { ready() && exists(FluidShareInTags.Retry) }
    F8p88FlakyApp.broken.clear()
    F8p88FlakyApp.denied += "b.jpg"
    compose.onNodeWithTag(FluidShareInTags.Retry).performTouchInput { click() }
    settle { !exists(FluidShareInTags.Retry) && ready() }
    assertTrue(status(), "b.jpg (permesso scaduto" in status())
  }
}
