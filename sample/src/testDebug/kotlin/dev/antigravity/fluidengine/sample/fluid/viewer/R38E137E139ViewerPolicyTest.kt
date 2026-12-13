package dev.antigravity.fluidengine.sample.fluid.viewer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLinks
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicy
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicyProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-137 ed E-139 di Pampa Archive, nel visore intero · **La regola del visore** (`FluidViewerPolicy`):
 *
 * - **E-137** «Stampa» spegnibile per visore: con `print = false` il menu del nome non ha «Stampa», né quella del visore
 *   per un documento a pagine né quella dell'app (`FluidViewerFileActions.print`);
 * - **E-139** il visore sigillato: le righe del pannello Informazioni non si copiano (né la presa lunga né TalkBack), la
 *   pagina col testo vero non offre «Copia il testo della pagina» (il testo resta per TalkBack), e un collegamento esterno
 *   del documento non c'è; quelli fra le pagine sì.
 *
 * Di serie tutto come prima. Dati sintetici. Rossa sulla base `cf4862a0` per compilazione (`FluidViewerPolicy` non c'era).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-mdpi")
class R38E137E139ViewerPolicyTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var policy by mutableStateOf(FluidViewerPolicy())

  /** Una relazione di due pagine col testo vero e un collegamento esterno sulla prima. */
  private class Report : FluidPageSource, FluidPageText, FluidPageLinks {
    override val count = 2
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width.coerceAtLeast(1), target.height.coerceAtLeast(1))
    override suspend fun pageText(index: Int) = "Relazione sintetica pagina ${index + 1}".let { FluidPageTextLayout(it, FloatArray(it.length * 4)) }
    override suspend fun links(index: Int) = if (index == 0)
      listOf(FluidPageLink(Rect(.1f, .1f, .5f, .15f), uri = "https://esempio.invalid/fonte"),
        FluidPageLink(Rect(.1f, .2f, .5f, .25f), page = 1)) else emptyList()
  }

  private fun show() {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val document = remember { FluidViewerContent.Pages(Report()) }
        // L'host dei modali alla radice, come nelle app: il menu del nome e il pannello si compongono lì (revisione M5).
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            FluidViewerPolicyProvider(policy) {
              FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo("relazione.pdf", "application/pdf", 4096)) }) {
                FluidFileViewer(1, content = { document }, onBack = {},
                  fileActions = { FluidViewerFileActions(share = {}, print = {}) })
              }
            }
            FluidGlassModalHost(modal, null)
          }
        }
      }
    }
    compose.waitUntil(20_000) { has(hasContentDescription("Pagina 1 di 2", substring = true)) }
    compose.waitForIdle()
  }

  private fun has(matcher: SemanticsMatcher) = compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun openNameMenu() {
    compose.onNode(hasText("relazione") and hasClickAction()).performClick()
    compose.waitForIdle()
  }

  @Test fun `E-137 di serie il menu del nome ha Stampa`() {
    show()
    openNameMenu()
    assertTrue(has(hasText("Stampa")))
  }

  @Test fun `E-137 con print falso niente Stampa, nemmeno quella dell'app`() {
    policy = FluidViewerPolicy(print = false)
    show()
    openNameMenu()
    assertTrue("il menu c'è", has(hasText("Condividi")))
    assertFalse(has(hasText("Stampa")))
  }

  private fun infoRowCopies(): Boolean {
    compose.onNodeWithContentDescription("Informazioni").performClick()
    compose.waitForIdle()
    val rows = compose.onAllNodes(hasText("relazione.pdf", substring = true), useUnmergedTree = false).fetchSemanticsNodes()
    return rows.any { it.config.getOrNull(SemanticsActions.OnLongClick) != null }
  }

  @Test fun `E-139 di serie la riga del pannello si copia con la presa lunga`() {
    show()
    assertTrue(infoRowCopies())
  }

  @Test fun `E-139 sigillato la riga del pannello non si copia`() {
    policy = FluidViewerPolicy(sealed = true)
    show()
    assertFalse(infoRowCopies())
  }

  private fun pageCopyAction(): Boolean = compose.onAllNodes(hasText("Relazione sintetica pagina 1"), useUnmergedTree = true)
    .fetchSemanticsNodes().any { node ->
      node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Copia il testo della pagina" }
    }

  @Test fun `E-139 la pagina - di serie copia e collegamento esterno, sigillata solo il testo e il collegamento interno`() {
    show()
    compose.waitUntil(10_000) { has(hasText("Relazione sintetica pagina 1")) }
    assertTrue("di serie «Copia il testo della pagina»", pageCopyAction())
    assertTrue("di serie il collegamento esterno", has(hasContentDescription("esempio.invalid", substring = true)))
    policy = FluidViewerPolicy(sealed = true)
    compose.waitForIdle()
    assertTrue("il testo resta per TalkBack", has(hasText("Relazione sintetica pagina 1")))
    assertFalse("sigillata: niente copia", pageCopyAction())
    assertFalse("sigillata: niente collegamento esterno", has(hasContentDescription("esempio.invalid", substring = true)))
    assertTrue("il collegamento fra le pagine resta", has(hasContentDescription("pagina 2", substring = true)))
  }
}
