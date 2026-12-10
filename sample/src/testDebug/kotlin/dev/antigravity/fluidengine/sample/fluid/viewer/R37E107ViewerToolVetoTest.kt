package dev.antigravity.fluidengine.sample.fluid.viewer

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-107 (Pampa Archive): lo strumento del visore può dire no alla chiusura, e l'app lo chiude da sé.
 *
 * - `tool(…, onCloseRequest = { index, reason -> … })`: con `false` lo strumento resta aperto, per «Fine» e per Indietro
 *   (tasto, gesto predittivo). Con «Fine», `onDone` parte solo se la chiusura è accettata.
 * - `rememberFluidViewerToolState()` passato a `FluidFileViewer(toolState = …)`: `close()` e `select(id)` dall'app, senza
 *   mandare un Indietro al dispatcher.
 * - I casi forzati (la lista vuota, il file sotto lo strumento sparito, lo strumento tolto, il visore che esce) chiudono lo
 *   strumento anche col veto, e l'app ne riceve l'avviso (`onToolDismissed(id, Forced)`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R37E107ViewerToolVetoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var count by mutableIntStateOf(2)
  private var initial = 0
  private var allow = false
  private var dones = 0
  private var backs = 0
  private val requests = mutableListOf<FluidViewerToolCloseReason>()
  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private lateinit var tools: FluidViewerToolState

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        tools = rememberFluidViewerToolState(onToolDismissed = { id, reason -> dismissed += id to reason })
        Box(Modifier.fillMaxSize()) {
          FluidFileViewer(count, initial = initial, content = { FluidViewerContent.Image {} }, onBack = { backs++ }, tools = {
            tool("crop", FluidIcons.Info, "Ritaglia", onDone = { dones++ }, onCloseRequest = { _, reason ->
              requests += reason
              allow
            }) { Text("Editor aperto") }
          }, toolState = tools)
        }
      }
    }
    settle()
  }

  private fun back() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      // Quello che il gestore ha scritto (la pila accorciata) arriva subito alla composizione.
      Snapshot.sendApplyNotifications()
    }
    settle()
  }

  private fun predictiveBack() {
    val dispatcher = compose.activity.onBackPressedDispatcher
    compose.runOnIdle {
      dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
      dispatcher.dispatchOnBackProgressed(BackEventCompat(120f, 300f, .6f, BackEventCompat.EDGE_LEFT))
      dispatcher.onBackPressed()
    }
    settle()
  }

  private fun openTool() {
    compose.onNodeWithContentDescription("Ritaglia").performClick()
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
  }

  private fun assertClosed() {
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    compose.onNodeWithContentDescription("Ritaglia").assertIsDisplayed()
    assertNull(tools.selected)
  }

  @Test fun `E-107 col veto Indietro e Fine lasciano lo strumento aperto e onDone non parte`() {
    show()
    openTool()

    back()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    predictiveBack()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    compose.onNodeWithContentDescription("Fine").performClick()
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals(listOf(FluidViewerToolCloseReason.Back, FluidViewerToolCloseReason.Back, FluidViewerToolCloseReason.Done), requests)
    assertEquals("col no, «Fine» non salva", 0, dones)
    assertEquals("Indietro non arriva alla pagina", 0, backs)
    assertEquals(emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
  }

  @Test fun `E-107 col si' si chiude come prima`() {
    show()
    allow = true
    openTool()
    back()
    assertClosed()
    assertEquals(0, dones)

    openTool()
    compose.onNodeWithContentDescription("Fine").performClick()
    settle()
    assertClosed()
    assertEquals("«Fine» accettato salva", 1, dones)
    assertEquals(listOf("crop" to FluidViewerToolCloseReason.Back, "crop" to FluidViewerToolCloseReason.Done), dismissed)
    assertEquals(0, backs)
  }

  @Test fun `E-107 close e select dall'app senza passare dal dispatcher`() {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    show()
    compose.runOnIdle { tools.select("crop") }
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals("crop", tools.selected)

    compose.runOnIdle { tools.close() }
    settle()
    assertClosed()
    assertEquals("la chiusura dell'app non chiede il veto", emptyList<FluidViewerToolCloseReason>(), requests)
    assertEquals("e non manda un Indietro", 0, received[0])
    assertEquals(0, backs)
  }

  @Test fun `E-107 la chiusura forzata con la lista vuota avvisa l'app anche col veto`() {
    show()
    openTool()
    compose.runOnIdle { count = 0 }
    settle()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    assertNull(tools.selected)
    assertEquals(listOf("crop" to FluidViewerToolCloseReason.Forced), dismissed)
    assertEquals("il veto non vale", emptyList<FluidViewerToolCloseReason>(), requests)

    compose.runOnIdle { count = 2 }
    settle()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
  }

  @Test fun `E-107 il file sotto lo strumento sparito lo chiude, un file in piu' no`() {
    initial = 1
    show()
    openTool()
    compose.runOnIdle { count = 3 }
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals("un file in più non chiude niente", emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)

    // L'ultimo file se ne va: il visore passa a un altro file, e lo strumento non lo segue.
    compose.runOnIdle { count = 1 }
    settle()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    assertNull(tools.selected)
    assertEquals(listOf("crop" to FluidViewerToolCloseReason.Forced), dismissed)
    assertEquals(emptyList<FluidViewerToolCloseReason>(), requests)
  }
}
