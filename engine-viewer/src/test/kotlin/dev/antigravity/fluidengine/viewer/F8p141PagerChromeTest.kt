@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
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
class F8p141PagerChromeTest {
  @get:Rule val compose = createComposeRule()

  private fun dragPastMiddle(forward: Boolean) {
    compose.onRoot().performTouchInput {
      val start = if (forward) 0.88f else 0.12f
      val end = 1f - start
      val row = height * 0.5f
      down(Offset(width * start, row))
      moveTo(Offset(width * end, row), delayMillis = 80)
    }
    compose.mainClock.advanceTimeBy(64)
  }

  private fun release() {
    compose.onRoot().performTouchInput { up() }
    compose.mainClock.advanceTimeBy(720)
  }

  @Test fun `il pager cambia lato con la pagina e senza una seconda dissolvenza della sonda`() {
    val light = FluidViewerContent.Unknown(FluidFileInfo("grande.bin"))
    val photo = FluidViewerContent.Image(1f) {}
    var adaptive = false
    var ink = Color.Unspecified
    var index = -1
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo(if (it == 0) "foto.jpg" else "grande.bin")) }) {
          FluidFileViewer(2, content = { if (it == 0) photo else light }, onBack = {}, toolbar = { page ->
            item("ink", placement = FluidToolbarPlacement.Trailing) {
              val shade = LocalFluidScrollEdgeShade.current
              val color = LocalContentColor.current
              SideEffect {
                adaptive = shade?.host != null
                ink = color
                index = page
              }
            }
          })
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    fun checkInk(page: Int) = compose.runOnIdle {
      assertEquals(page, index)
      assertFalse("La sonda puo sovrascrivere il lato del file $page", adaptive)
      assertEquals(page == 0, ink.luminance() > 0.5f)
    }
    checkInk(0)
    dragPastMiddle(true)
    checkInk(1)
    release()
    checkInk(1)
    dragPastMiddle(false)
    checkInk(0)
    release()
    checkInk(0)
  }

  @Test fun `i comandi del PDF lasciano subito la capsula al testo e viceversa`() {
    val pdf = FluidViewerContent.Pages(object : FluidPageSource {
      override val count = 4
      override suspend fun size(index: Int) = IntSize(595, 842)
      override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width, target.height)
    })
    val text = FluidViewerContent.Text(object : FluidTextSource {
      override val lineCount = 1
      override suspend fun readLines(start: Int, count: Int) = if (start == 0) listOf("Una nota") else emptyList()
    })
    var dockOwner = -1
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        FluidViewerInfoProvider({
          if (it == 0) FluidViewerInfo(FluidFileInfo("relazione.pdf", "application/pdf"), searchPages = { emptyList() })
          else FluidViewerInfo(FluidFileInfo("nota.txt", "text/plain"))
        }) {
          FluidFileViewer(2, content = { if (it == 0) pdf else text }, onBack = {}, toolbar = { page ->
            item("dock-owner", placement = FluidToolbarPlacement.BottomBar) {
              val mountedFor = remember { page }
              SideEffect { dockOwner = mountedFor }
            }
          })
        }
      }
    }
    compose.waitForIdle()
    val find = compose.onAllNodesWithText("Trova", useUnmergedTree = true)
    val reading = compose.onAllNodesWithContentDescription("Dimensione del testo", useUnmergedTree = true)
    assertTrue(find.fetchSemanticsNodes().isNotEmpty())
    compose.mainClock.autoAdvance = false
    dragPastMiddle(true)
    assertTrue(reading.fetchSemanticsNodes().isNotEmpty())
    assertEquals("La capsula del PDF e ancora montata sulla nota", 1, dockOwner)
    release()
    dragPastMiddle(false)
    assertTrue(reading.fetchSemanticsNodes().isEmpty())
    assertTrue(find.fetchSemanticsNodes().isNotEmpty())
    release()
  }
}
