package dev.antigravity.fluidengine.viewer.ocr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageAccessory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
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
 * R38 · E-139 ed E-138 di Pampa Archive · **«Leggi testo» nella cartella sicura, con le azioni spente.** Nel visore
 * sigillato (`FluidViewerPolicy(sealed = true)`) i comandi di «Leggi testo» restano (il tasto di Testo attivo, «Testo»), ma
 * senza l'azione rapida (chiama, mappa, link, mail) e senza «Copia tutto»; il menu della selezione perde «Copia» e
 * «Condividi» (lo toglie il pezzo comune di engine-ui). Di serie tutto come prima. Dati sintetici.
 *
 * Rossa sulla base `cf4862a0` per compilazione (`FluidViewerPolicy` non c'era).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38E139LiveTextSealedTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var sealed by mutableStateOf(false)

  private val text: FluidRecognizedText = run {
    var x = 0.05f
    val words = "Chiama 0612345678".split(' ').map { w ->
      val width = 0.03f * w.length
      FluidRecognizedWord(w, FluidTextQuad.of(Rect(x, 0.1f, x + width, 0.13f)), 0.95f).also { x += width + 0.02f }
    }
    FluidRecognizedText(listOf(FluidRecognizedBlock(listOf(FluidRecognizedLine(words, FluidTextQuad.of(Rect(0.05f, 0.1f, x, 0.13f)))),
      FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), 1000, 1000)
  }

  private fun tagged(tag: String) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag),
    useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  /** Come `LiveTextControlsPhoneTest`: la foto nel visore, il disegno e i comandi nell'accessorio della pagina. */
  private fun show() {
    val picture = android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888)
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidViewerPolicyProvider(FluidViewerPolicy(sealed = sealed)) {
          FluidFileViewer(count = 1, onBack = {}, content = {
            FluidViewerContent.Image(1f) {
              Image(remember { picture.asImageBitmap() }, null, Modifier.fillMaxSize())
              val state = remember { FluidLiveTextState(1f).also { it.show(text); it.active = true } }
              FluidLiveTextOverlay(state)
              FluidViewerPageAccessory { FluidLiveTextControls(state) }
            }
          })
        }
      }
    }
    compose.mainClock.advanceTimeBy(1_000)
    compose.waitForIdle()
  }

  @Test fun `di serie l'azione rapida del numero c'e'`() {
    show()
    assertTrue("l'azione rapida", tagged(FluidLiveTextTags.QuickAction))
    assertTrue("il tasto di Testo attivo", tagged(FluidLiveTextTags.Button))
  }

  @Test fun `sigillato - niente azione rapida e niente Copia tutto, il tasto resta`() {
    sealed = true
    show()
    assertFalse("nessuna azione rapida", tagged(FluidLiveTextTags.QuickAction))
    assertFalse("nessun «Copia tutto»", tagged(FluidLiveTextTags.CopyAll))
    assertTrue("«Leggi testo» resta", tagged(FluidLiveTextTags.Button))
  }
}
