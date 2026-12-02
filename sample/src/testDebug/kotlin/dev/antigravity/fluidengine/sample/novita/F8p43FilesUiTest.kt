package dev.antigravity.fluidengine.sample.novita

import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.files.FluidFileBrowser
import dev.antigravity.fluidengine.files.FluidFileBrowserDefaults
import dev.antigravity.fluidengine.files.FluidFileBrowserState
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileFolderGlyph
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFilePage
import dev.antigravity.fluidengine.files.FluidFileQuery
import dev.antigravity.fluidengine.files.FluidFileRow
import dev.antigravity.fluidengine.files.FluidFileSource
import dev.antigravity.fluidengine.files.FluidFileTile
import dev.antigravity.fluidengine.files.FluidFileUnread
import dev.antigravity.fluidengine.files.fluidFileItemInfo
import dev.antigravity.fluidengine.files.rememberFluidFileBrowserState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidPinchColumnsState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidPinchColumns
import dev.antigravity.fluidengine.ui.fluid.fluidPinchRows
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPinchColumnsState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfoSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.43 · Le richieste E-21…E-26 di Pampa Archive sullo sfoglia-file e sui suoi pezzi, col dito vero e col vetro vero.
 *
 * E-21: una sorgente che rimanda una pagina fatta solo di elementi già arrivati (un inventario riletto da capo, un segno a
 * spostamento) non deve fermare il caricamento. Prima la pagina dopo si chiedeva con un effetto legato al numero di
 * elementi arrivati: una pagina senza elementi nuovi non lo cambiava, e la cartella restava a metà per sempre.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class F8p43FilesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var state: FluidFileBrowserState

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(300) {
      if (condition()) return
      advance(32)
      Thread.sleep(2)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun hasWords(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun center(tag: String): Offset = bounds(tag).center

  private fun description(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
    .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

  private fun tap(tag: String) {
    val at = center(tag)
    finger.down(at)
    advance(48)
    finger.up(at)
    advance(32)
  }

  /** Una pagina col tema, l'host dei modali e il dito vero. */
  private fun page(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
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
    advance(600)
    finger = MaterialFinger(view)
  }

  private fun show(source: FluidFileSource) = page {
    state = rememberFluidFileBrowserState()
    FluidFileBrowser(state = state, sources = listOf(source), locations = null, recents = null)
  }

  /**
   * Un inventario riletto da capo: la prima pagina ha quattro file, la seconda (col suo segno) **gli stessi quattro**, la
   * terza i due nuovi. I segni sono tutti diversi, quindi non è la sorgente rotta che ripete il cursore. Pochi file
   * perché la riga «Caricamento» in fondo sia in vista: la lista pigra la compone solo vicino alla vista.
   */
  private class RereadSource : FluidFileSource {
    override val id = "inventario"
    override val title = "Inventario"
    val cursors = mutableListOf<String?>()

    private fun item(i: Int) = FluidFileItem("f$i", "Nota %02d.txt".format(i), mimeType = "text/plain", sizeBytes = 10L + i,
      uri = Uri.parse("content://inventario/$i"))

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      cursors += query.cursor
      return when (query.cursor) {
        null -> FluidFilePage((0 until 4).map(::item), next = "giro-2")
        "giro-2" -> FluidFilePage((0 until 4).map(::item), next = "giro-3")
        else -> FluidFilePage((4 until 6).map(::item))
      }
    }
  }

  @Test fun `E-21 - una pagina di soli elementi gia' visti non ferma il caricamento`() {
    val source = RereadSource()
    show(source)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    waitFor("la prima pagina") { has(FluidFileBrowserTags.item("f0")) }
    // La cartella è corta: la riga «Caricamento» in fondo è in vista e chiede le pagine dopo da sola.
    waitFor("la riga in fondo dopo la prima pagina") { source.cursors.size >= 2 }
    try {
      waitFor("le pagine dopo quella ripetuta") { source.cursors.size >= 3 }
    } catch (stalled: AssertionError) {
      // Il segno della base (9a8c4eb): si ferma dopo la pagina ripetuta, a [null, giro-2].
      throw AssertionError("la cartella si è fermata: segni chiesti ${source.cursors}", stalled)
    }
    waitFor("i file della terza pagina") { has(FluidFileBrowserTags.item("f5")) }
    assertEquals(listOf(null, "giro-2", "giro-3"), source.cursors)
    val folder = state.folder(source, null, source.title)
    assertEquals(6, folder.loadedCount)
    assertEquals(true, folder.complete)
  }

  /** Una cartella che non è riuscita a leggere tre elementi, su due pagine. */
  private class IncompleteSource : FluidFileSource {
    override val id = "incompleta"
    override val title = "Incompleta"
    private fun item(i: Int) = FluidFileItem("g$i", "Foto %02d.jpg".format(i), mimeType = "image/jpeg", sizeBytes = 10L + i)
    override suspend fun list(query: FluidFileQuery): FluidFilePage = when (query.cursor) {
      null -> FluidFilePage((0 until 4).map(::item), next = "2", unread = FluidFileUnread(2, "Accesso negato"))
      else -> FluidFilePage((4 until 6).map(::item), unread = FluidFileUnread(1, "Errore del disco"))
    }
  }

  @Test fun `E-24 - l'elenco incompleto lo dice in fondo con una riga discreta`() {
    val source = IncompleteSource()
    show(source)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    waitFor("la riga dell'elenco incompleto") { has(FluidFileBrowserTags.item("g5")) && has(FluidFileBrowserTags.Unread) }
    advance(400)
    val text = compose.onNodeWithTag(FluidFileBrowserTags.Unread, useUnmergedTree = true).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
    assertEquals("3 elementi non letti · Accesso negato", text)
    // In fondo: sotto l'ultimo file.
    assertTrue(bounds(FluidFileBrowserTags.Unread).top >= bounds(FluidFileBrowserTags.item("g5")).bottom)
  }

  @Test fun `E-23 - tessera, riga e cartella disegnata sono pezzi pubblici`() {
    val file = FluidFileItem("pdf", "Preventivo.pdf", mimeType = "application/pdf", sizeBytes = 120_000,
      modifiedAtMillis = 1_764_000_000_000L)
    val folder = FluidFileItem("cartella", "Bozze", isFolder = true, childCount = 2)
    val taps = mutableListOf<String>()
    var selected by mutableStateOf(false)
    page {
      Column(Modifier.fillMaxSize()) {
        Row {
          FluidFileTile(file, Modifier.width(FluidFileBrowserDefaults.GridCellWidth), selecting = true, selected = selected) {
            taps += "tessera"
            selected = !selected
          }
          FluidFileTile(folder, Modifier.width(FluidFileBrowserDefaults.GridCellWidth)) { taps += "cartella" }
          FluidFileFolderGlyph(Modifier.size(48.dp).testTag("glifo"))
        }
        FluidListGroup { FluidFileRow(file.copy(id = "riga"), Modifier.fillMaxWidth()) { taps += "riga" } }
      }
    }
    assertTrue(description(FluidFileBrowserTags.item("pdf")), description(FluidFileBrowserTags.item("pdf")).startsWith("Preventivo.pdf, PDF"))
    assertTrue(description(FluidFileBrowserTags.item("cartella")).startsWith("Bozze, Cartella"))
    assertTrue(description(FluidFileBrowserTags.item("cartella")).contains("2 elementi"))
    assertTrue(description(FluidFileBrowserTags.item("riga")).startsWith("Preventivo.pdf, PDF"))
    assertTrue(has("glifo"))
    tap(FluidFileBrowserTags.item("pdf"))
    advance(200)
    tap(FluidFileBrowserTags.item("cartella"))
    advance(200)
    tap(FluidFileBrowserTags.item("riga"))
    advance(200)
    assertEquals(listOf("tessera", "cartella", "riga"), taps)
    // In selezione la tessera dice a TalkBack se è scelta.
    assertEquals(true, compose.onNodeWithTag(FluidFileBrowserTags.item("pdf"), useUnmergedTree = true).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Selected))
    assertEquals(FluidFileBrowserDefaults.MinColumns, FluidFileBrowserDefaults.gridColumns(368.dp))
    assertEquals(FluidFileBrowserDefaults.MaxColumns, FluidFileBrowserDefaults.gridColumns(2000.dp))
  }

  private lateinit var pinch: FluidPinchColumnsState
  private lateinit var list: LazyListState

  private fun showPinch() = page {
    pinch = rememberFluidPinchColumnsState()
    list = rememberLazyListState()
    FluidScreen(title = "Foto", listState = list, itemSpacing = 2.dp, modifier = Modifier.fluidPinchColumns(pinch, list)) {
      fluidPinchRows(pinch, (0 until 300).toList(), spacing = 2.dp) { i ->
        Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("cella:$i")
          .background(if (i % 2 == 0) Color(0xFF6B8FB4) else Color(0xFFB48F6B)))
      }
    }
  }

  @Test fun `E-22 - il pizzico dentro una FluidScreen allarga a 3 colonne e tiene la cella sotto le dita`() {
    showPinch()
    assertEquals(1, pinch.density)
    // Cinque colonne: la cella 17 è la terza della quarta fila, alla stessa altezza della 15.
    val target = bounds("cella:17")
    assertEquals("cinque per fila", bounds("cella:15").top, target.top, 1f)
    val focal = Offset(target.center.x, target.top + target.height * 0.3f)
    var a = Offset(focal.x - 60f, focal.y)
    var b = Offset(focal.x + 60f, focal.y)
    finger.downAll(listOf(a, b))
    // Le dita si allargano fino a 1,7 volte (oltre √(5/3) ≈ 1,29): un cambio a 3 colonne, come la griglia.
    repeat(16) {
      advance(16)
      a = Offset(a.x - 3f, a.y)
      b = Offset(b.x + 3f, b.y)
      finger.moveAll(listOf(a, b))
    }
    advance(32)
    assertEquals("a 3 colonne", 0, pinch.density)
    assertTrue("le file seguono le dita: ${pinch.pinchScale}", pinch.pinchScale > 1f)
    finger.upAll(listOf(a, b))
    advance(800)
    assertEquals(1f, pinch.pinchScale, 0.01f)
    val after = bounds("cella:17")
    println("F8p43 pizzico: cella 17 prima ${target.top}..${target.bottom}, dopo ${after.top}..${after.bottom}, punto ${focal.y}")
    assertTrue("la cella è più grande", after.height > target.height * 1.5f)
    assertTrue("la cella resta sotto le dita: ${after.top}..${after.bottom} contro ${focal.y}", focal.y in after.top..after.bottom)
    assertEquals("stessa frazione della cella", 0.3f, (focal.y - after.top) / after.height, 0.1f)

    // TalkBack: «Più colonne» torna a 5, come la griglia.
    val actions = compose.onAllNodes(SemanticsMatcher("le azioni del pizzico") { node ->
      node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "Più colonne" } == true
    }, useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(1, actions.size)
    compose.runOnUiThread {
      actions.first().config[SemanticsActions.CustomActions].first { it.label == "Più colonne" }.action()
    }
    advance(100)
    assertEquals(1, pinch.density)
  }

  @Test fun `E-22 - uno scorrimento a un dito resta della pagina`() {
    showPinch()
    val from = center("cella:20")
    finger.down(from)
    var at = from
    repeat(12) {
      advance(16)
      at = Offset(at.x, at.y - 40f)
      finger.move(at)
    }
    finger.up(at)
    advance(600)
    assertEquals(1, pinch.density)
    assertTrue("ha scorso", list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
  }

  @Test fun `E-26 - il pannello Informazioni si apre fuori dal visore e si chiude con la x`() {
    val file = FluidFileItem("p", "Preventivo.pdf", mimeType = "application/pdf", sizeBytes = 2048,
      modifiedAtMillis = 1_764_000_000_000L)
    var info by mutableStateOf<FluidViewerInfo?>(null)
    var dismissed = 0
    page {
      FluidScreen(title = "Recenti") {
        item { FluidFileRow(file, Modifier.fillMaxWidth()) { info = fluidFileItemInfo(file, where = "Archivio › Lavoro") } }
      }
      FluidFileInfoSheet(info, onDismissRequest = { dismissed++; info = null })
    }
    assertFalse(hasWords("Archivio › Lavoro"))
    tap(FluidFileBrowserTags.item("p"))
    waitFor("il pannello") { hasWords("Archivio › Lavoro") }
    advance(800)
    // Le righe del pannello del visore: il tipo.
    assertTrue(hasWords("PDF"))
    val close = compose.onAllNodes(hasContentDescription("Chiudi") and hasClickAction()).fetchSemanticsNodes().first()
    compose.runOnUiThread { close.config[SemanticsActions.OnClick].action?.invoke() }
    advance(900)
    assertEquals(1, dismissed)
    waitFor("il pannello chiuso") { !hasWords("Archivio › Lavoro") }
  }
}
