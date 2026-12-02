package dev.antigravity.fluidengine.viewer

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.49 · E-34 di Pampa Archive nel visore vero: un'app che passa `FluidLabels.english()` alla radice ha in inglese il
 * telaio, il menu del file, la scheda dello sconosciuto, il pannello info e il preset delle pagine **senza passare
 * nessuna parola**. Senza, tutto resta in italiano come prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h891dp-xhdpi")
class F8p49EnglishViewerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val file = FluidViewerFile(Uri.parse("content://dev.prova.archivio.file/scena"), "Scena.blend", null, 2_400_000L)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun show(labels: FluidLabels?, content: FluidViewerContent) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidLabels provides (labels ?: FluidLabels())) {
          val opened = rememberFluidViewerFiles(listOf(file))
          FluidViewerInfoProvider({ FluidViewerInfo(file.info) }) {
            FluidFileViewer(1, content = { content }, onBack = {}, fileActions = { opened.fileActions(it) })
          }
        }
      }
    }
    settle()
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
  }.joinToString(" | ")

  private fun waitFor(what: String, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(10_000) { condition() } }.isSuccess
    assertTrue("non arriva: $what (${texts()})", ok)
  }

  private fun clickable(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher and hasClickAction()).fetchSemanticsNodes()

  private fun tap(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
  }

  /** Apre il menu del file dal nome in cima. */
  private fun openMenu() {
    var title: SemanticsNode? = null
    waitFor("il nome in cima") {
      clickable(hasText("Scena")).firstOrNull { it.config.getOrNull(SemanticsProperties.Role) == Role.DropdownList }
        ?.also { title = it } != null
    }
    tap(title!!)
  }

  @Test fun `con le parole inglesi il visore e' in inglese senza passargli niente`() {
    show(FluidLabels.english(), FluidViewerContent.Unknown(file.info))
    waitFor("la scheda dello sconosciuto") { nodes(hasText("No preview for this kind of file")).isNotEmpty() }
    openMenu()
    for (row in listOf("Share", "Open with…", "Copy", "Info")) waitFor("la voce «$row»") { clickable(hasText(row)).isNotEmpty() }
    tap(clickable(hasText("Info")).last())
    // Il pannello info: le righe del file con le parole inglesi, il tipo e la dimensione.
    for (row in listOf("Name", "Size", "FILE")) waitFor("«$row» nel pannello") { nodes(hasText(row)).isNotEmpty() }
    assertTrue("niente italiano: ${texts()}", listOf("Condividi", "Apri con…", "Copia", "Informazioni", "Nome", "Dimensione")
      .none { word -> nodes(hasText(word)).isNotEmpty() })
  }

  @Test fun `anche il preset delle pagine prende le parole inglesi`() {
    val empty = FluidViewerContent.Pages(object : FluidPageSource {
      override val count = 0
      override suspend fun size(index: Int): IntSize = error("nessuna pagina")
      override suspend fun render(index: Int, target: IntSize): ImageBitmap = error("nessuna pagina")
    })
    show(FluidLabels.english(), empty)
    waitFor("«No pages»") { nodes(hasText("No pages")).isNotEmpty() }
  }

  @Test fun `senza le parole dell'app resta l'italiano di prima`() {
    show(null, FluidViewerContent.Unknown(file.info))
    waitFor("la scheda in italiano") { nodes(hasText("Nessuna anteprima per questo tipo di file")).isNotEmpty() }
    openMenu()
    for (row in listOf("Condividi", "Apri con…", "Copia", "Informazioni")) {
      waitFor("la voce «$row»") { clickable(hasText(row)).isNotEmpty() }
    }
  }
}
