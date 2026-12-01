package dev.antigravity.fluidengine.sample.viewer

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.ViewerGallery
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6-C1b · Il percorso di Alessio: galleria › Visori › «Quaderno di campo», e il pizzico a due dita. Il PDF vero sulla
 * JVM non c'è (PDFium è nativo): al suo posto sei pagine col testo, come il quaderno, dentro il visore vero della galleria
 * (il foglio pagina, l'host delle pagine, il pager dei file). Telefono 411 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c1bGalleryPdfPinchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class Quaderno : FluidPageSource, FluidPageText {
    override val count: Int get() = 6
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width.coerceAtLeast(1), target.height.coerceAtLeast(1))
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      val text = "Il vento sposta la sabbia lungo il versante dolce."
      val boxes = FloatArray(text.length * 4)
      for (i in text.indices) {
        val l = 0.08f + i * 0.016f
        boxes[i * 4] = l; boxes[i * 4 + 1] = 0.3f; boxes[i * 4 + 2] = l + 0.014f; boxes[i * 4 + 3] = 0.33f
      }
      return FluidPageTextLayout(text, boxes)
    }
  }

  private val pages = FluidViewerContent.Pages(Quaderno())
  private val deps = VisoriDeps(content = { file -> if (file.tipo == VisoreTipo.Pagine) pages else null })

  private fun waitFor(what: String, condition: () -> Boolean) {
    try {
      compose.waitUntil(10_000) { condition() }
    } catch (e: ComposeTimeoutException) {
      throw AssertionError("Non compare: $what", e)
    }
  }

  private fun zoom(): Int {
    val state = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription), useUnmergedTree = true)
      .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
      .firstOrNull { it.startsWith("Zoom") } ?: return -1
    return state.removePrefix("Zoom ").removeSuffix("%").trim().toInt()
  }

  private fun openQuaderno() {
    compose.setContent { FluidTheme(settings = remember { EngineSettings() }) { ViewerGallery(deps) {} } }
    compose.waitForIdle()
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("visori-quaderno"))
    compose.onNodeWithTag("visori-quaderno").performClick()
    compose.waitForIdle()
    waitFor("il quaderno aperto") {
      compose.onAllNodesWithContentDescription("Miniature delle pagine", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
        zoom() == 100
    }
    compose.mainClock.advanceTimeBy(1500)
  }

  private fun pinch(holdMs: Long, a: (Offset) -> Offset, b: (Offset) -> Offset, a1: (Offset) -> Offset, b1: (Offset) -> Offset) {
    compose.onRoot().performTouchInput {
      val c = Offset(width * 0.5f, height * 0.45f)
      down(0, a(c))
      down(1, b(c))
      if (holdMs > 0) {
        advanceEventTime(holdMs)
        move()
      }
      for (i in 1..24) {
        val t = i / 24f
        updatePointerTo(0, a(c) + (a1(c) - a(c)) * t)
        updatePointerTo(1, b(c) + (b1(c) - b(c)) * t)
        move()
      }
      up(0)
      up(1)
    }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
  }

  @Test fun `nella galleria il pizzico di lato ingrandisce il quaderno`() {
    openQuaderno()
    pinch(0, { it - Offset(90f, 0f) }, { it + Offset(90f, 0f) }, { it - Offset(300f, 0f) }, { it + Offset(300f, 0f) })
    println("R6C1B galleria, di lato: zoom ${zoom()}%")
    assertTrue("il quaderno si ingrandisce col pizzico di lato (zoom ${zoom()}%)", zoom() >= 200)
  }

  @Test fun `nella galleria il pizzico in diagonale ingrandisce il quaderno`() {
    openQuaderno()
    pinch(0, { it + Offset(-70f, 70f) }, { it + Offset(70f, -70f) }, { it + Offset(-220f, 220f) }, { it + Offset(220f, -220f) })
    println("R6C1B galleria, in diagonale: zoom ${zoom()}%")
    assertTrue("il quaderno si ingrandisce col pizzico in diagonale (zoom ${zoom()}%)", zoom() >= 200)
  }

  @Test fun `nella galleria il pizzico dopo una sosta ingrandisce il quaderno`() {
    openQuaderno()
    pinch(700, { it - Offset(90f, 0f) }, { it + Offset(90f, 0f) }, { it - Offset(300f, 0f) }, { it + Offset(300f, 0f) })
    println("R6C1B galleria, dopo una sosta: zoom ${zoom()}%")
    assertTrue("il quaderno si ingrandisce dopo una sosta (zoom ${zoom()}%)", zoom() >= 200)
  }
}
