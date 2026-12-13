package dev.antigravity.fluidengine.viewer.data

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicy
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicyProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R38 · E-139, revisione indipendente di `8cc5cf1e` (B2; prova scritta dal revisore, più la presa lunga su SDK 35) · Il Markdown della famiglia dei dati nel visore sigillato. `DataMarkdownPage`
 * compone `FluidMarkdown(…, selectable = true)` senza guardare la regola: la presa lunga seleziona e chiede il menu del
 * testo della piattaforma con «Copia»; il blocco di codice ha il tasto «Copia il codice» e la stessa azione per TalkBack.
 *
 * Rosse sul commit rivisto `8cc5cf1e`, verdi dalla correzione: `FluidMarkdown` dentro un visore sigillato non si
 * seleziona e il blocco di codice non ha «Copia» né l'azione di TalkBack «Copia il codice».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h820dp")
class R38E139SealedMarkdownTest {
  @get:Rule val compose = createComposeRule()

  private var copyOffered = false

  private val toolbar = object : TextToolbar {
    private var shown = false
    override val status: TextToolbarStatus get() = if (shown) TextToolbarStatus.Shown else TextToolbarStatus.Hidden
    override fun hide() { shown = false }
    override fun showMenu(rect: Rect, onCopyRequested: (() -> Unit)?, onPasteRequested: (() -> Unit)?,
      onCutRequested: (() -> Unit)?, onSelectAllRequested: (() -> Unit)?) {
      shown = true
      if (onCopyRequested != null) copyOffered = true
    }
  }

  private fun show() {
    val context = RuntimeEnvironment.getApplication()
    val file = File(context.cacheDir, "nota-sigillata.md").apply {
      writeText("# Nota\n\nTesto segreto sintetico della cartella.\n\n```kotlin\nval chiave = 1\n```\n")
    }
    val document = runBlocking { FluidViewerRegistry.open(context, FluidViewerSource.of(file)) }
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        FluidViewerPolicyProvider(FluidViewerPolicy(sealed = true)) {
          CompositionLocalProvider(LocalTextToolbar provides toolbar) {
            FluidFileViewer(count = 1, content = { document.content }, onBack = {})
          }
        }
      }
    }
    compose.waitUntil(20_000) {
      compose.onAllNodes(hasText("Testo segreto sintetico", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.waitForIdle()
  }

  @Test fun `sigillato - il blocco di codice non offre Copia il codice`() {
    show()
    val copyCode = SemanticsMatcher("Copia il codice") { node ->
      node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Copia il codice" }
    }
    val found = compose.onAllNodes(copyCode, useUnmergedTree = true).fetchSemanticsNodes().size
    assertTrue("sigillato: niente «Copia il codice» ($found nodi)", found == 0)
  }

  // SDK 27: senza la lente della piattaforma (da 28), che su Robolectric cade alla chiusura della selezione.
  @Test @Config(sdk = [27], qualifiers = "it-w400dp-h820dp")
  fun `sigillato - la presa lunga sul testo non apre un menu con Copia`() {
    show()
    compose.onNode(hasText("Testo segreto sintetico", substring = true), useUnmergedTree = true).performTouchInput { longClick() }
    compose.waitForIdle()
    assertFalse("sigillato: la selezione non offre «Copia»", copyOffered)
  }

  /**
   * La presa lunga su SDK 35, dove la selezione della piattaforma apre la lente (`Magnifier`): sul commit rivisto la
   * selezione partiva e Robolectric cadeva alla chiusura della lente; sigillato non parte, e il tocco dopo non trova niente
   * da chiudere.
   */
  @Test fun `sigillato - la presa lunga su SDK 35 non avvia la selezione`() {
    show()
    compose.onNode(hasText("Testo segreto sintetico", substring = true), useUnmergedTree = true).performTouchInput { longClick() }
    compose.waitForIdle()
    compose.onNode(hasText("Testo segreto sintetico", substring = true), useUnmergedTree = true).performTouchInput { click() }
    compose.waitForIdle()
    assertFalse("sigillato: nessun menu del testo con «Copia»", copyOffered)
  }
}
