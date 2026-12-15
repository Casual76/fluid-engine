package dev.antigravity.fluidengine.sample.r39k

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidPinchColumnsState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.fluidPinchColumns
import dev.antigravity.fluidengine.ui.fluid.fluidPinchRows
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPinchColumnsState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · A11-E25 (registro di Pampa Archive): le azioni «Più colonne» e «Meno colonne» di `fluidPinchColumns` stavano sulla
 * pagina intera (il `modifier` della `FluidScreen`), senza nome e grande quanto la finestra: TalkBack non ci si fermava.
 * Qui stanno sulla prima fila in vista della griglia, che ha un nome («Griglia» di serie) e il numero delle colonne: un
 * nodo solo, raggiungibile, anche dopo uno scorrimento.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39A11E25PinchColumnsNameTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var pinch: FluidPinchColumnsState
  private lateinit var list: LazyListState

  private fun show(modifier: @Composable (FluidPinchColumnsState, LazyListState) -> Modifier = { p, l -> Modifier.fluidPinchColumns(p, l) }) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        pinch = rememberFluidPinchColumnsState()
        list = rememberLazyListState()
        FluidScreen(title = "Foto", listState = list, itemSpacing = 2.dp, modifier = modifier(pinch, list)) {
          fluidPinchRows(pinch, (0 until 300).toList(), spacing = 2.dp) { i ->
            Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("cella:$i")
              .background(if (i % 2 == 0) Color(0xFF6B8FB4) else Color(0xFFB48F6B)))
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private val withMore = SemanticsMatcher("ha «Più colonne»") { node ->
    node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "Più colonne" } == true
  }

  /** Il nodo delle azioni: uno solo nell'albero intero, lo stesso in quello unito che vede TalkBack. */
  private fun gridNode(): SemanticsNode {
    val unmerged = compose.onAllNodes(withMore, useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("un solo nodo con le azioni: ${unmerged.map(R39KTalkBack::describe)}", 1, unmerged.size)
    val merged = compose.onAllNodes(withMore).fetchSemanticsNodes()
    assertEquals(1, merged.size)
    return merged.single()
  }

  private fun act(node: SemanticsNode, label: String) {
    val action = node.config[SemanticsActions.CustomActions].first { it.label == label }
    compose.runOnUiThread { assertTrue("«$label» non ha fatto niente", action.action()) }
    compose.waitForIdle()
  }

  @Test fun `le azioni stanno su un nodo con nome e numero di colonne, su cui TalkBack si ferma`() {
    show()
    val grid = gridNode()
    assertEquals("Griglia", R39KTalkBack.name(grid))
    assertEquals("5 colonne", grid.config.getOrNull(SemanticsProperties.StateDescription))
    assertTrue("TalkBack si ferma sulla griglia: ${R39KTalkBack.describe(grid)}", grid.isTalkBackStop())
    assertEquals(listOf("Meno colonne", "Più colonne"), R39KTalkBack.actions(grid))

    act(grid, "Più colonne")
    assertEquals(2, pinch.density)
    val denser = gridNode()
    assertEquals("9 colonne", denser.config.getOrNull(SemanticsProperties.StateDescription))
    assertTrue(R39KTalkBack.describe(denser), denser.isTalkBackStop())
    act(denser, "Meno colonne")
    act(gridNode(), "Meno colonne")
    assertEquals(0, pinch.density)
    assertEquals("3 colonne", gridNode().config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test fun `dopo uno scorrimento le azioni passano alla prima fila in vista, sempre una`() {
    show()
    compose.runOnIdle { list.requestScrollToItem(30) }
    compose.waitForIdle()
    val grid = gridNode()
    assertTrue("la fila delle azioni si vede: ${R39KTalkBack.describe(grid)}", grid.boundsInRoot.bottom > 0f)
    assertTrue(R39KTalkBack.describe(grid), grid.isTalkBackStop())
    assertEquals("Griglia", R39KTalkBack.name(grid))
    act(grid, "Meno colonne")
    assertEquals(0, pinch.density)
    gridNode()
  }

  @Test fun `il nome della griglia lo puo dare l'app`() {
    show { p, l -> Modifier.fluidPinchColumns(p, l, contentDescription = "Le foto di Roma") }
    val grid = gridNode()
    assertEquals("Le foto di Roma", R39KTalkBack.name(grid))
    assertEquals("5 colonne", grid.config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test fun `in inglese la griglia si chiama Grid`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        androidx.compose.runtime.CompositionLocalProvider(
          dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage provides dev.antigravity.fluidengine.foundation.FluidLanguage.English,
        ) {
          pinch = rememberFluidPinchColumnsState()
          list = rememberLazyListState()
          FluidScreen(title = "Photos", listState = list, modifier = Modifier.fluidPinchColumns(pinch, list)) {
            fluidPinchRows(pinch, (0 until 60).toList()) { i -> Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("cella:$i")) }
          }
        }
      }
    }
    compose.waitForIdle()
    val grid = compose.onAllNodes(SemanticsMatcher("ha «More columns»") { node ->
      node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "More columns" } == true
    }).fetchSemanticsNodes().single()
    assertEquals("Grid", R39KTalkBack.name(grid))
    assertEquals("5 columns", grid.config.getOrNull(SemanticsProperties.StateDescription))
  }
}
