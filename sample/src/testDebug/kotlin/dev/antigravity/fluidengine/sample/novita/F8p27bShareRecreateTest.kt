package dev.antigravity.fluidengine.sample.novita

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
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
 * F8.27b (trovato da F8.29b) · Il foglio di condivisione del visore resta aperto quando Android rifà la pagina: una
 * rotazione vera di un'app senza `configChanges` (`ActivityScenario.recreate()`). Prima il visore teneva il suo «aperto» in
 * un `remember(index)`: il foglio del visore tornava (lo stato di un modale si salva da F8.29), il foglio di condivisione no.
 * L'oggetto da condividere non si salva: torna da sé dalle azioni del file (`FluidViewerFileActions.shareItem`).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p27bShareRecreateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private val photo = FluidViewerContent.Image(aspectRatio = 1.5f) {
    Box(Modifier.fillMaxSize().background(Color(0xFF2B3A55)))
  }

  private val item = FluidShareItem(
    title = "Lancio.jpg",
    mimeType = "image/jpeg",
    uris = listOf(Uri.parse("content://dev.antigravity.fluidengine.prova/lancio.jpg")),
    fileName = "Lancio.jpg",
  )

  private val viewerSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")
  private val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")

  private fun shareSheetOpen(): Boolean =
    compose.onAllNodes(shareSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Composable
  private fun Scene() {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          // L'app tiene il file aperto con `rememberSaveable`, come deve: il foglio del visore torna dopo la ricreazione.
          var open by rememberSaveable { mutableStateOf(true) }
          if (open) {
            FluidFileViewer(count = 1, content = { photo }, fileActions = { FluidViewerFileActions(shareItem = item) },
              onDismissRequest = { open = false })
          }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  @Test fun `il foglio di condivisione del visore resta aperto dopo la ricreazione`() {
    val content: @Composable () -> Unit = { Scene() }
    compose.setContent(content)
    settle()
    assertTrue("il foglio del visore è aperto", compose.onAllNodes(viewerSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    val share = compose.onAllNodes(hasContentDescription("Condividi") and hasClickAction() and hasAnyAncestor(viewerSheet))
      .fetchSemanticsNodes().first()
    compose.runOnUiThread { share.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
    assertTrue("il foglio di condivisione si apre", shareSheetOpen())
    assertTrue("con «Apri nell'app predefinita»",
      compose.onAllNodes(hasText("Apri nell'app predefinita"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())

    // Il telefono gira: l'attività si rifà da capo, come in un'app senza `configChanges`.
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
    assertTrue("dopo la ricreazione il foglio del visore c'è ancora",
      compose.onAllNodes(viewerSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    assertTrue("e il foglio di condivisione è ancora aperto", shareSheetOpen())
  }
}
