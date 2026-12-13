package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicy
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerSealed
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-139 ed E-137, revisione indipendente di `8cc5cf1e` (B1, C1; prova scritta dal revisore) · La regola del visore (`FluidViewerPolicy`) è un `CompositionLocal` dato attorno a
 * `FluidFileViewer`; i fogli che il visore (o una famiglia dentro di lui) apre si registrano nell'host più vicino, e
 * l'host compone il loro contenuto **dove sta lui**. Con un visore a pagina intera e l'host dell'app alla radice (il caso
 * che il CHANGELOG propone ad Archive togliendo il rimedio) il contenuto del foglio e il visore annidato (la voce di un
 * archivio, che si apre «nel foglio del visore») leggono la regola di serie: non sono più sigillati.
 *
 * Rosse sul commit rivisto `8cc5cf1e` (il foglio e il visore annidato leggevano la regola di serie; «Stampa» nel foglio di
 * condivisione), verdi dalla correzione: `FluidGlassModalPortal` ridà la regola al contenuto del modale, e il foglio di
 * condivisione del visore prende `FluidShareOptions(print = …)` dalla regola.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-mdpi")
class R38E139SealedHostTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var inSheet: Boolean? = null
  private var nested: Boolean? = null

  @Composable
  private fun SealedViewer() {
    FluidViewerPolicyProvider(FluidViewerPolicy(sealed = true)) {
      FluidFileViewer(1, content = {
        FluidViewerContent.Custom {
          // Un foglio di una famiglia (come «Indice» del Markdown, gli allegati della mail, «Leggi testo»).
          FluidGlassSheet(visible = true, onDismissRequest = {}, paneTitle = "Foglio della famiglia") {
            inSheet = currentFluidViewerSealed()
            Text("nel foglio")
          }
          // Il visore annidato di una voce (ArchivePage: FluidFileViewer con onDismissRequest, «nel foglio del visore»).
          FluidFileViewer(1, content = {
            FluidViewerContent.Custom {
              nested = currentFluidViewerSealed()
              Text("voce")
            }
          }, onDismissRequest = {})
        }
      }, onBack = {})
    }
  }

  private fun show(remedy: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            if (remedy) CompositionLocalProvider(LocalFluidGlassModalHostState provides null) { SealedViewer() }
            else SealedViewer()
            FluidGlassModalHost(modal, null)
          }
        }
      }
    }
    compose.waitUntil(20_000) { inSheet != null && nested != null }
    compose.waitForIdle()
  }

  @Test fun `con l'host dell'app (senza il rimedio di Archive) il foglio e il visore annidato restano sigillati`() {
    show(remedy = false)
    assertEquals("il foglio aperto dal visore sigillato", true, inSheet)
    assertEquals("il visore annidato (voce di un archivio)", true, nested)
  }

  /**
   * E-137 · «Stampa» spenta ovunque? Il foglio di condivisione che il visore stesso compone (il tasto in alto a destra del
   * visore in un foglio, `FluidViewerChrome`) prende `FluidShareOptions()` di serie, con «Stampa».
   */
  @Test fun `E-137 con print falso il foglio di condivisione del visore non ha Stampa`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            FluidViewerPolicyProvider(FluidViewerPolicy(print = false)) {
              FluidFileViewer(1, content = { FluidViewerContent.Custom { Text("contenuto") } },
                fileActions = { dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions(
                  shareItem = dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem.text("Testo sintetico da non stampare")) },
                onDismissRequest = {})
            }
            FluidGlassModalHost(modal, null)
          }
        }
      }
    }
    compose.waitUntil(20_000) {
      compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Condividi"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Condividi") and androidx.compose.ui.test.hasClickAction())[0]
      .performClick()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    val print = compose.onAllNodes(androidx.compose.ui.test.hasText("Stampa"), useUnmergedTree = true).fetchSemanticsNodes().size
    assertEquals("print = false: niente «Stampa» nemmeno nel foglio di condivisione del visore", 0, print)
  }

  @Test fun `col rimedio di Archive (host null attorno al visore) restano sigillati`() {
    show(remedy = true)
    assertEquals(true, inSheet)
    assertEquals(true, nested)
  }
}
