package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagesPreset
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-126 di Pampa Archive (bassa) · **`onPageChange` del preset a pagine.** `FluidPagesPreset` non diceva all'app la
 * pagina corrente; la ricavavano da `FluidViewerResumeSlot.save`, che arriva solo a pagina ferma, e
 * `FluidFileViewer(onPageChange)` dice il **file**, non la pagina. Ora `FluidPagesPreset(…, onPageChange)`: la pagina in
 * vista (da 0) la prima volta e a ogni cambio, la stessa del contatore («Pagina 31 di 60»). Accanto a
 * `F8p18BudgetResumeTest`, con la stessa barra di scorrimento.
 *
 * Rossa sulla base `cf4862a0` per compilazione (`onPageChange` del preset non c'era).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R38E126PageChangeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val count = 60

  private inner class Document : FluidPageSource {
    override val count = this@R38E126PageChangeTest.count
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width.coerceAtLeast(1), target.height.coerceAtLeast(1))
  }

  private fun counter(): String = compose.onNodeWithContentDescription("Miniature delle pagine").fetchSemanticsNode()
    .config.getOrNull(SemanticsProperties.StateDescription).orEmpty()

  private fun currentPage(): Int = counter().removePrefix("Pagina ").substringBefore(" di").toInt()

  @Test fun `la pagina in vista arriva all'app, la prima volta e a ogni cambio, e coincide col contatore`() {
    val pages = Collections.synchronizedList(mutableListOf<Int>())
    val files = Collections.synchronizedList(mutableListOf<Int>())
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val document = remember { FluidViewerContent.Pages(Document()) }
        FluidFileViewer(1, content = { document }, onPageChange = { files += it }, renderContent = { content, visible ->
          if (content is FluidViewerContent.Pages) FluidPagesPreset(content, visible, onPageChange = { pages += it })
        })
      }
    }
    compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Pagina 1 di $count").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    assertEquals("la prima volta: la pagina 1 (indice 0)", 0, pages.first())
    val scrubber = compose.onNode(hasContentDescription("Scorri il documento"), useUnmergedTree = true)
    scrubber.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
    compose.waitUntil(20_000) { currentPage() > 20 }
    compose.waitForIdle()
    assertEquals("l'ultima pagina detta all'app è quella del contatore", currentPage() - 1, pages.last())
    assertTrue("nessun doppione di fila: $pages", pages.zipWithNext().none { (a, b) -> a == b })
    assertEquals("FluidFileViewer.onPageChange resta l'indice del file", listOf(0), files.distinct())
  }

  @Test fun `anche mentre si scorre - le pagine arrivano durante il lancio, prima che la lista si fermi`() {
    val pages = Collections.synchronizedList(mutableListOf<Int>())
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val document = remember { FluidViewerContent.Pages(Document()) }
        FluidFileViewer(1, content = { document }, renderContent = { content, visible ->
          if (content is FluidViewerContent.Pages) FluidPagesPreset(content, visible, onPageChange = { pages += it })
        })
      }
    }
    compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Pagina 1 di $count").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    val before = pages.size
    // Un lancio lungo verso il basso del documento: la lista corre per un po' dopo che il dito si alza.
    compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.85f, endY = top + bottom * 0.1f, durationMillis = 80) }
    repeat(12) { compose.mainClock.advanceTimeBy(16) }
    val during = pages.size
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertTrue("durante il lancio arrivano già pagine nuove ($before → $during: $pages)", during > before)
    assertEquals("e l'ultima è quella del contatore", currentPage() - 1, pages.last())
  }

  @Test fun `senza onPageChange il preset fa come prima`() {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val document = remember { FluidViewerContent.Pages(Document()) }
        FluidFileViewer(1, content = { document })
      }
    }
    compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Pagina 1 di $count").fetchSemanticsNodes().isNotEmpty() }
    assertEquals(1, currentPage())
  }
}
