package dev.antigravity.fluidengine.viewer

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
import org.robolectric.shadows.ShadowToast

/**
 * F8.49 · E-35 di Pampa Archive: il file esce verso un'altra app, e l'app dà l'indirizzo (e il permesso) **solo al
 * tocco** di «Condividi», «Apri con…» e «Copia» (`FluidViewerFileCommands.outgoing`).
 *
 * La scena è quella dell'archivio: tre file di un suo provider, che lascia leggere **solo** gli indirizzi concessi, e
 * l'app che concede dentro `outgoing`. Sulla base (`e675ee3`) l'indirizzo si chiedeva a ogni disegno della pagina
 * (`shareableUri`) e «Copia» non aveva un modo di concedere: chi incollava non leggeva.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-xhdpi")
class F8p49FileExitTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val files = (1..3).map {
    FluidViewerFile(Uri.parse("content://$Authority/doc/$it"), "Documento $it.pdf", "application/pdf", sizeBytes = 1_000L * it)
  }

  /** Ciò che l'app ha dato, al tocco: il nome del file e il gesto. */
  private val asked = mutableListOf<Pair<String, FluidViewerExit>>()

  /** L'indirizzo concesso per un gesto: uno per gesto, così si vede quando nasce la concessione di ognuno. */
  private fun granted(file: FluidViewerFile, exit: FluidViewerExit): Uri =
    Uri.parse("content://$Authority/concesso/$exit/${Uri.encode(file.name)}")

  private val archive = FluidViewerFileCommands(outgoing = { file, exit ->
    asked += file.name to exit
    val uri = granted(file, exit)
    Leases.allowed += uri
    FluidViewerOutgoing(uri)
  })

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    Leases.allowed.clear()
    Leases.file = File(compose.activity.cacheDir, "f8p49.pdf").apply { writeText("%PDF-1.4 prova") }
    Robolectric.buildContentProvider(Leases::class.java).create(Authority)
    // Un'altra app che apre i PDF e li riceve: senza, «Apri con…» direbbe che non c'è nessun'altra app.
    val pm = shadowOf(compose.activity.packageManager)
    val other = ComponentName("com.altra.lettore", "com.altra.lettore.LettorePdf")
    pm.addActivityIfNotPresent(other)
    listOf(Intent.ACTION_VIEW, Intent.ACTION_SEND).forEach { action ->
      pm.addIntentFilterForActivity(other, IntentFilter(action).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("application/pdf")
      })
    }
    // Il foglio di condivisione copia i file dell'app nella sua cartella: sulla JVM il FileProvider vero non trova le radici.
    FluidShareFiles.overrideUrisForTesting { file -> Uri.parse("content://$Authority/copia/${Uri.encode(file.name)}") }
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidShareFiles.overrideUrisForTesting(null)
  }

  // --- La scena --------------------------------------------------------------------------------------------------------

  /** I tre file nel visore, come li mette un'app: col nome in cima (il menu del file) e le azioni del visore. */
  @Composable
  private fun Viewer(commands: FluidViewerFileCommands, sheet: Boolean = false) {
    val opened = rememberFluidViewerFiles(files)
    val content: (Int) -> FluidViewerContent = { FluidViewerContent.Unknown(files[it].info) }
    var open by rememberSaveable { mutableStateOf(true) }
    FluidViewerInfoProvider({ i -> FluidViewerInfo(files[i].info) }) {
      if (!sheet) {
        FluidFileViewer(files.size, content = content, onBack = {}, fileActions = { opened.fileActions(it, commands) })
      } else if (open) {
        FluidFileViewer(files.size, content = content, fileActions = { opened.fileActions(it, commands) },
          onDismissRequest = { open = false })
      }
    }
  }

  @Composable
  private fun Page(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun texts(): String = nodes(SemanticsMatcher("ogni nodo") { true }).mapNotNull {
    it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text }
      ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      ?: it.config.getOrNull(SemanticsProperties.PaneTitle)?.let { p -> "[riquadro $p]" }
  }.joinToString(" | ")

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(millis) { condition() } }.isSuccess
    assertTrue("non arriva: $what (${texts()})", ok)
  }

  private fun clickable(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher and hasClickAction()).fetchSemanticsNodes()

  private fun tap(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
  }

  /** Il nome senza estensione in cima, che apre il menu del file. */
  private fun title(text: String): SemanticsNode? = clickable(hasText(text))
    .firstOrNull { it.config.getOrNull(SemanticsProperties.Role) == Role.DropdownList }

  /** Apre il menu del file di [page] e tocca la voce [row]. */
  private fun menu(row: String, page: Int = 1) {
    waitFor("il nome del file $page in cima") { title("Documento $page") != null }
    val before = clickable(hasText(row)).map { it.id }.toSet()
    tap(title("Documento $page")!!)
    var entry: SemanticsNode? = null
    waitFor("la voce «$row»") { clickable(hasText(row)).firstOrNull { it.id !in before }?.also { entry = it } != null }
    tap(entry!!)
  }

  private fun started(activity: Activity = compose.activity): List<Intent> =
    generateSequence { shadowOf(activity).nextStartedActivity }.toList()

  private fun clipboard(): ClipboardManager = compose.activity.getSystemService(ClipboardManager::class.java)

  /** Legge [uri] come farebbe l'app che riceve: il provider lascia solo gli indirizzi concessi. */
  private fun read(uri: Uri): String = compose.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }

  @Suppress("DEPRECATION")
  private fun inner(chooser: Intent): Intent = chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!

  // --- Le prove ----------------------------------------------------------------------------------------------------------

  @Test fun `mentre si disegna non si chiede niente, ne' per le pagine accanto`() {
    var oldAsked = 0
    val seen = mutableListOf<String>()
    val commands = archive.copy(shareableUri = { oldAsked++; it.uri }, canLeave = { seen += it.name; true })
    var tick by mutableIntStateOf(0)
    var pages: List<FluidViewerFileActions?> = emptyList()
    compose.setContent {
      val opened = rememberFluidViewerFiles(files)
      val now = tick
      // La pagina a vista e le due accanto, ridisegnate a ogni giro.
      val actions = (0..2).map { key(it) { opened.fileActions(it, commands) } }
      SideEffect { if (now >= 0) pages = actions }
    }
    repeat(5) {
      tick++
      settle()
    }
    assertEquals("outgoing non si chiama mentre si disegna", emptyList<Pair<String, FluidViewerExit>>(), asked)
    assertEquals("con outgoing il vecchio shareableUri non si usa", 0, oldAsked)
    assertTrue("canLeave decide le voci di ogni pagina: $seen", seen.toSet() == files.map { it.name }.toSet())
    for (page in pages) {
      assertNotNull(page!!.share)
      assertNotNull(page.openWith)
      assertNotNull(page.copy)
      assertNull("niente oggetto preparato prima", page.shareItem)
      assertNotNull("si prepara al tocco", page.shareItemAtTap)
    }
    assertEquals(emptyList<Pair<String, FluidViewerExit>>(), asked)
  }

  @Test fun `un tocco chiede una volta sola, col suo gesto, e l'altra app puo' leggere`() {
    compose.setContent { Page { Viewer(archive) } }
    settle()
    waitFor("il primo file") { title("Documento 1") != null }
    // Si sfoglia avanti e indietro: le pagine accanto si disegnano, e nessuna chiede niente.
    compose.onRoot().performTouchInput { swipeLeft() }
    settle()
    waitFor("il secondo file") { title("Documento 2") != null }
    compose.onRoot().performTouchInput { swipeRight() }
    settle()
    waitFor("di nuovo il primo") { title("Documento 1") != null }
    assertEquals(emptyList<Pair<String, FluidViewerExit>>(), asked)

    menu("Condividi")
    assertEquals(listOf("Documento 1.pdf" to FluidViewerExit.Share), asked)
    val share = started().single()
    assertEquals(Intent.ACTION_CHOOSER, share.action)
    val shareUri = granted(files[0], FluidViewerExit.Share)
    @Suppress("DEPRECATION")
    assertEquals(shareUri, inner(share).getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
    assertTrue("col permesso di lettura", inner(share).flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals("e nel ClipData", shareUri, inner(share).clipData!!.getItemAt(0).uri)

    menu("Apri con…")
    assertEquals(listOf(FluidViewerExit.Share, FluidViewerExit.OpenWith), asked.map { it.second })
    val open = started().single()
    val view = inner(open)
    assertEquals(Intent.ACTION_VIEW, view.action)
    assertEquals(granted(files[0], FluidViewerExit.OpenWith), view.data)
    assertTrue("col permesso di lettura", view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

    // «Copia»: prima del tocco chi incolla non leggerebbe, dopo sì.
    val copyUri = granted(files[0], FluidViewerExit.Copy)
    assertThrows(SecurityException::class.java) { read(copyUri) }
    menu("Copia")
    assertEquals(listOf(FluidViewerExit.Share, FluidViewerExit.OpenWith, FluidViewerExit.Copy), asked.map { it.second })
    val clip = clipboard().primaryClip!!
    assertEquals(1, clip.itemCount)
    assertEquals("l'indirizzo dato per Copia", copyUri, clip.getItemAt(0).uri)
    assertTrue("col tipo del provider: ${clip.description}", clip.description.hasMimeType("application/pdf"))
    assertEquals("Documento 1.pdf", clip.description.label)
    assertEquals("%PDF-1.4 prova", read(clip.getItemAt(0).uri))
    assertTrue("Copia non apre niente", started().isEmpty())
  }

  @Test fun `il tasto in alto a destra del foglio chiede una volta, e il foglio torna dopo la ricreazione senza chiedere`() {
    val content: @Composable () -> Unit = { Page { Viewer(archive, sheet = true) } }
    compose.setContent(content)
    settle()
    val viewerSheet = SemanticsMatcher("il foglio del visore") {
      val pane = it.config.getOrNull(SemanticsProperties.PaneTitle)
      pane != null && pane != "Condividi"
    }
    val button = hasContentDescription("Condividi") and hasAnyAncestor(viewerSheet)
    waitFor("condividi in alto a destra") { clickable(button).isNotEmpty() }
    assertEquals("il foglio disegnato non ha chiesto niente", emptyList<Pair<String, FluidViewerExit>>(), asked)
    tap(clickable(button).first())
    val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")
    waitFor("il foglio di condivisione") { nodes(shareSheet).isNotEmpty() }
    waitFor("col nome del file e «Apri nell'app predefinita»") {
      nodes(hasText("Documento 1.pdf") and hasAnyAncestor(shareSheet)).isNotEmpty() &&
        nodes(hasText("Apri nell'app predefinita") and hasAnyAncestor(shareSheet)).isNotEmpty()
    }
    assertEquals(listOf("Documento 1.pdf" to FluidViewerExit.Share), asked)

    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
    waitFor("il foglio di condivisione è ancora aperto") { nodes(shareSheet).isNotEmpty() }
    assertEquals("senza chiedere di nuovo", listOf("Documento 1.pdf" to FluidViewerExit.Share), asked)
  }

  @Test fun `un rifiuto, un errore e un file privato non fanno partire niente, e il visore lo dice`() {
    val refuses = FluidViewerFileCommands(outgoing = { file, exit ->
      asked += file.name to exit
      when (exit) {
        FluidViewerExit.Share -> null
        FluidViewerExit.OpenWith -> FluidViewerOutgoing(Uri.fromFile(Leases.file))
        else -> throw IOException("il disco non c'è")
      }
    })
    compose.setContent { Page { Viewer(refuses) } }
    settle()
    val failed = hasText("Impossibile completare l’azione")
    for ((row, exit) in listOf("Condividi" to FluidViewerExit.Share, "Apri con…" to FluidViewerExit.OpenWith,
      "Copia" to FluidViewerExit.Copy)) {
      menu(row)
      assertEquals(exit, asked.last().second)
      waitFor("l'avviso dopo «$row»") { nodes(failed).isNotEmpty() }
    }
    assertEquals(3, asked.size)
    assertTrue("niente parte: ${started()}", started().isEmpty())
    assertTrue("e gli appunti restano vuoti", clipboard().primaryClip == null)
  }

  @Test fun `Copia mette il ClipData che l'app ha preparato`() {
    val own = FluidViewerFileCommands(outgoing = { file, exit ->
      val uri = granted(file, exit).also { Leases.allowed += it }
      val description = ClipDescription("Il mio nome", arrayOf("application/pdf"))
      FluidViewerOutgoing(uri, ClipData(description, ClipData.Item(uri)))
    })
    var copy: (() -> Unit)? = null
    compose.setContent {
      val opened = rememberFluidViewerFiles(files)
      val actions = opened.fileActions(0, own)
      SideEffect { copy = actions?.copy }
    }
    settle()
    compose.runOnUiThread { copy!!.invoke() }
    val clip = clipboard().primaryClip!!
    assertEquals("Il mio nome", clip.description.label)
    assertEquals(granted(files[0], FluidViewerExit.Copy), clip.getItemAt(0).uri)
  }

  @Test fun `canLeave falso - niente voci e nessuna domanda`() {
    var actions: FluidViewerFileActions? = null
    compose.setContent {
      val opened = rememberFluidViewerFiles(files)
      val now = opened.fileActions(0, archive.copy(canLeave = { false }))
      SideEffect { actions = now }
    }
    settle()
    assertNull(actions!!.share)
    assertNull(actions!!.openWith)
    assertNull(actions!!.copy)
    assertNull(actions!!.shareItem)
    assertNull(actions!!.shareItemAtTap)
    assertTrue(asked.isEmpty())
  }

  @Test fun `i comandi dati a rememberFluidViewerFiles restano i primi, Copia chiede a outgoing`() {
    val calls = mutableListOf<String>()
    var actions: FluidViewerFileActions? = null
    compose.setContent {
      val opened = rememberFluidViewerFiles(files, share = { calls += "app-condividi" }, openWith = { calls += "app-apri" })
      val now = opened.fileActions(0, archive)
      SideEffect { actions = now }
    }
    settle()
    assertNull("il Condividi dell'app è anche quello del foglio", actions!!.shareItemAtTap)
    compose.runOnUiThread {
      actions!!.share!!.invoke()
      actions!!.openWith!!.invoke()
      actions!!.copy!!.invoke()
    }
    assertEquals(listOf("app-condividi", "app-apri"), calls)
    assertEquals(listOf("Documento 1.pdf" to FluidViewerExit.Copy), asked)
  }

  @Test fun `senza outgoing vale il modo di prima, adattato`() {
    var oldAsked = 0
    val old = Uri.parse("content://$Authority/vecchio")
    var actions: FluidViewerFileActions? = null
    compose.setContent {
      val opened = rememberFluidViewerFiles(files)
      val now = opened.fileActions(0, FluidViewerFileCommands(shareableUri = { oldAsked++; old }))
      SideEffect { actions = now }
    }
    settle()
    // Come prima: l'indirizzo si prepara disegnando, l'oggetto del foglio è pronto e niente è chiesto al tocco.
    assertTrue(oldAsked > 0)
    assertEquals(old, actions!!.shareItem!!.uris.single())
    assertNull(actions!!.shareItemAtTap)
    compose.runOnUiThread { actions!!.copy!!.invoke() }
    assertEquals(old, clipboard().primaryClip!!.getItemAt(0).uri)
    compose.runOnUiThread { actions!!.openWith!!.invoke() }
    assertEquals(old, inner(started().single()).data)
  }

  @Test fun `l'avviso di serie di Apri con parla la lingua del visore, quello dell'app resta`() {
    val strange = listOf(FluidViewerFile(Uri.parse("content://$Authority/strano"), "strano.xyz", "application/x-prova", 10L))
    var open: (() -> Unit)? = null
    var openOwn: (() -> Unit)? = null
    compose.setContent {
      CompositionLocalProvider(LocalFluidLabels provides FluidLabels.english()) {
        val opened = rememberFluidViewerFiles(strange)
        val actions = opened.fileActions(0)
        val own = opened.fileActions(0, FluidViewerFileCommands(noOtherApp = "Nothing here opens it"))
        SideEffect {
          open = actions?.openWith
          openOwn = own?.openWith
        }
      }
    }
    settle()
    compose.runOnUiThread { open!!.invoke() }
    settle()
    assertEquals("No other app opens this file", ShadowToast.getTextOfLatestToast())
    compose.runOnUiThread { openOwn!!.invoke() }
    settle()
    assertEquals("Nothing here opens it", ShadowToast.getTextOfLatestToast())
  }

  /** Il provider dell'archivio di prova: legge solo chi ha un indirizzo concesso. */
  class Leases : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "application/pdf"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
      if (uri !in allowed) throw SecurityException("Nessuna concessione per $uri")
      return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
      sortOrder: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
      val allowed = mutableSetOf<Uri>()
      lateinit var file: File
    }
  }

  private companion object {
    const val Authority = "dev.prova.archivio.file"
  }
}
