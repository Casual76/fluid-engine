package dev.antigravity.fluidengine.viewer.pdf

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLinks
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutline
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * F8.31 · Le capacità del documento nel preset delle pagine, con una sorgente finta che le ha tutte (quella vera è il PDF del
 * processo isolato, che sulla JVM non c'è): la richiesta della password con l'errore e il nuovo tentativo, «Indice» in
 * «•••» che porta alla pagina, i collegamenti toccabili (interno, esterno, e uno `javascript:` che non c'è), il testo per
 * TalkBack, la selezione con la presa lunga e «Copia», e lo sconosciuto che dice «Non riesco ad aprirlo».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfPagesPresetUiTest {
  @get:Rule val compose = createComposeRule()

  /** Un documento di 10 pagine A4: testo sulla prima («Il gatto dorme sul divano.»), collegamenti, indice, password. */
  private class FakePdf(locked: Boolean) : FluidPageSource, FluidPagePassword, FluidPageOutline, FluidPageLinks, FluidPageText {
    var attempts = 0
    private var open by mutableStateOf(!locked)
    override val count: Int get() = if (open) 10 else 0
    override val countFinal: Boolean get() = open
    override val locked: Boolean get() = !open
    override suspend fun unlock(password: String): Boolean {
      attempts++
      if (password != "segreta") return false
      open = true
      return true
    }
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
    override suspend fun outline() = listOf(
      FluidPageOutlineItem("Introduzione", 0),
      FluidPageOutlineItem("Capitoli", 1, listOf(FluidPageOutlineItem("Capitolo sette", 6))),
    )
    override suspend fun links(index: Int): List<FluidPageLink> = if (index != 0) emptyList() else listOf(
      FluidPageLink(Rect(0.1f, 0.30f, 0.5f, 0.34f), page = 2),
      FluidPageLink(Rect(0.1f, 0.40f, 0.5f, 0.44f), uri = "https://www.esempio.it/prova"),
      FluidPageLink(Rect(0.1f, 0.50f, 0.5f, 0.54f), uri = "javascript:alert(1)"),
    )
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      if (index != 0) return FluidPageTextLayout.Empty
      val text = "Il gatto dorme sul divano."
      val boxes = FloatArray(text.length * 4)
      for (i in text.indices) {
        val left = 0.1f + i * 0.025f
        boxes[i * 4] = left; boxes[i * 4 + 1] = 0.15f; boxes[i * 4 + 2] = left + 0.022f; boxes[i * 4 + 3] = 0.19f
      }
      return FluidPageTextLayout(text, boxes)
    }
  }

  private val opened = mutableListOf<String>()
  private var scene by mutableIntStateOf(0)

  private fun show(content: FluidViewerContent) {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
          override fun openUri(uri: String) { opened += uri }
        }) {
          FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo("relazione.pdf", "application/pdf", 4218)) }) {
            FluidFileViewer(count = 1, onBack = {}, content = { content }, modifier = Modifier.fillMaxSize())
          }
        }
      }
    }
    advance(1500)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(120) {
      if (condition()) return
      advance(100)
      Thread.sleep(5)
    }
    assertTrue("non arriva: $what", condition())
  }

  private fun texts(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes()
  private fun described(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes()

  private fun click(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun pageState(): String? = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
    .firstOrNull { it.startsWith("Pagina ") }

  @Test
  fun `a locked document asks for the password, says a wrong one, and opens with the right one`() {
    val pdf = FakePdf(locked = true)
    show(FluidViewerContent.Pages(pdf))
    assertTrue("la richiesta della password, non «Nessuna pagina»", texts("Documento protetto").isNotEmpty())
    assertTrue("col nome del file", texts("«relazione.pdf» è protetto da una password.").isNotEmpty())
    assertTrue(texts("Nessuna pagina").isEmpty())
    assertTrue("niente «0 pagine» sotto il nome di un documento chiuso", texts("0 pagine").isEmpty())
    val field = compose.onNode(hasSetTextAction())
    field.performTextInput("sbagliata")
    advance(300)
    click(compose.onAllNodesWithText("Apri").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config })
    waitFor("l'errore della password") { texts("Password non corretta. Riprova.").isNotEmpty() }
    assertEquals(1, pdf.attempts)
    assertTrue("ancora chiuso", texts("Documento protetto").isNotEmpty())
    field.performTextClearance()
    field.performTextInput("segreta")
    advance(300)
    click(compose.onAllNodesWithText("Apri").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config })
    waitFor("le pagine dopo la password giusta") { texts("Documento protetto").isEmpty() && described("Pagina 1 di 10").isNotEmpty() }
    assertEquals(2, pdf.attempts)
  }

  @Test
  fun `the outline is in more and takes to the page of the entry`() {
    show(FluidViewerContent.Pages(FakePdf(locked = false)))
    waitFor("«•••»") { described("Altro").any { SemanticsActions.OnClick in it.config } }
    click(described("Altro").first { SemanticsActions.OnClick in it.config })
    waitFor("«Indice» nel menu") { texts("Indice").any { SemanticsActions.OnClick in it.config } }
    click(texts("Indice").first { SemanticsActions.OnClick in it.config })
    waitFor("la voce dell'indice") { described("Capitolo sette, pagina 7").isNotEmpty() }
    click(described("Capitolo sette, pagina 7").first())
    waitFor("la pagina 7") { pageState() == "Pagina 7 di 10" }
  }

  @Test
  fun `links are tappable, the internal one goes to its page, the external one opens, javascript is not there`() {
    show(FluidViewerContent.Pages(FakePdf(locked = false)))
    waitFor("i collegamenti della prima pagina") { described("Vai a pagina 3").isNotEmpty() }
    assertTrue(described("Collegamento: esempio.it").isNotEmpty())
    assertTrue("un collegamento javascript: non diventa un bersaglio",
      compose.onAllNodes(SemanticsMatcher("javascript") { n ->
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains("alert") || it.contains("javascript") }
      }).fetchSemanticsNodes().isEmpty())
    click(described("Collegamento: esempio.it").first())
    assertEquals(listOf("https://www.esempio.it/prova"), opened)
    click(described("Vai a pagina 3").first())
    waitFor("la pagina 3") { pageState() == "Pagina 3 di 10" }
  }

  @Test
  fun `the page text is for TalkBack, a long press selects the word and Copia copies it`() {
    show(FluidViewerContent.Pages(FakePdf(locked = false)))
    val textNode = SemanticsMatcher("il testo della pagina") { n ->
      n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Il gatto dorme sul divano." }
    }
    waitFor("il testo della pagina 1 per TalkBack") { compose.onAllNodes(textNode).fetchSemanticsNodes().isNotEmpty() }
    // La presa lunga sulla «a» di «gatto» (carattere 4: x = 0,1 + 4 · 0,025 + 0,011 della pagina, y a metà riga).
    compose.onAllNodes(textNode)[0].performTouchInput {
      longClick(Offset(width * (0.1f + 4 * 0.025f + 0.011f), height * 0.17f))
    }
    advance(900)
    waitFor("il menu della selezione") { texts("Copia").any { SemanticsActions.OnClick in it.config } }
    click(texts("Copia").first { SemanticsActions.OnClick in it.config && it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "Copia" })
    val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
    assertEquals("gatto", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
  }

  @Test
  fun `a pdf that does not open says so, instead of no preview`() {
    show(FluidViewerContent.Unknown(FluidFileInfo("ostile.pdf", "application/pdf", 4105), openWith = {}, notice = "Non riesco ad aprirlo."))
    assertTrue(texts("Non riesco ad aprirlo.").isNotEmpty())
    assertTrue(texts("Nessuna anteprima per questo tipo di file").isEmpty())
  }
}
