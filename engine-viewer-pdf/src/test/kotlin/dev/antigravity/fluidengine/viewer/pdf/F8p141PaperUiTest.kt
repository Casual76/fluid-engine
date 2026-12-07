package dev.antigravity.fluidengine.viewer.pdf

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p141PaperUiTest {
  @get:Rule val compose = createComposeRule()

  private val render = CompletableDeferred<Unit>()
  private val source = object : FluidPageSource {
    override val count = 4
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap {
      render.await()
      return Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
        .apply { eraseColor(android.graphics.Color.WHITE) }.asImageBitmap()
    }
  }

  private fun show() {
    val page = FluidViewerContent.Pages(source)
    val info = FluidViewerInfo(FluidFileInfo("relazione.pdf", "application/pdf"))
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        FluidViewerInfoProvider({ info }) {
          FluidFileViewer(1, content = { page }, onBack = {})
        }
      }
    }
  }

  @Test fun `il foglio non registra una seconda sagoma con elevazione`() {
    render.complete(Unit)
    show()
    val pages = compose.onAllNodesWithContentDescription("Pagina 1 di 4", useUnmergedTree = true)
    compose.waitUntil(5_000) { pages.fetchSemanticsNodes().isNotEmpty() }
    val image = pages.fetchSemanticsNodes().first()
    val layers = generateSequence(image.layoutInfo) { it.parentInfo }.take(2)
      .flatMap { it.getModifierInfo().asSequence() }.map { it.modifier.toString() }.toList()
    assertFalse(layers.toString(), layers.any { it.startsWith("ShadowGraphicsLayerElement(") })
  }

  @Test fun `il contatore accompagna il primo foglio disponibile`() {
    show()
    val counter = compose.onAllNodesWithContentDescription("Miniature delle pagine", useUnmergedTree = true)
    compose.waitForIdle()
    assertTrue("Il contatore e da solo prima del primo foglio", counter.fetchSemanticsNodes().isEmpty())
    render.complete(Unit)
    compose.waitUntil(5_000) { counter.fetchSemanticsNodes().isNotEmpty() }
  }
}
