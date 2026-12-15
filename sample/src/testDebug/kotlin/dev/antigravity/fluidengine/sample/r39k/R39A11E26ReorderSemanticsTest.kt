package dev.antigravity.fluidengine.sample.r39k

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.fluidMoved
import dev.antigravity.fluidengine.ui.fluid.fluidReorderable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidReorderState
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

/**
 * R39 · A11-E26 (registro di Pampa Archive): «Sposta prima» e «Sposta dopo» di `fluidReorderable` stavano sull'involucro
 * dell'elemento, senza nome: TalkBack leggeva il testo dentro (un nodo a parte) e le azioni non le offriva mai. Qui
 * l'involucro unisce il suo contenuto: TalkBack si ferma sull'elemento, ne legge il testo e ha le due azioni.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h800dp-xhdpi")
class R39A11E26ReorderSemanticsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var rows by mutableStateOf(listOf("A", "B", "C", "D"))

  private fun showColumn(enabled: Boolean = true) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val listState = rememberLazyListState()
        val reorder = rememberFluidReorderState(listState = listState, onMove = { from, to -> rows = rows.fluidMoved(from, to) })
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
          itemsIndexed(rows, key = { _, name -> name }) { _, name ->
            Column(fluidReorderable(reorder, key = name, enabled = enabled).testTag("row-$name").fillMaxWidth().height(72.dp)) {
              Text("Riga $name")
              Text("Dettaglio $name")
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun row(name: String): SemanticsNode = compose.onNodeWithTag("row-$name").fetchSemanticsNode()

  private fun actions(node: SemanticsNode) = node.config.getOrNull(SemanticsActions.CustomActions).orEmpty()

  @Test fun `colonna - le azioni stanno sul nodo che TalkBack legge, col testo della riga`() {
    showColumn()
    val b = row("B")
    assertEquals(listOf("Sposta prima", "Sposta dopo"), actions(b).map { it.label })
    assertEquals("il nodo delle azioni ha il testo della riga: ${R39KTalkBack.describe(b)}",
      "Riga B, Dettaglio B", R39KTalkBack.name(b))
    assertTrue("TalkBack si ferma sulla riga con le azioni: ${R39KTalkBack.describe(b)}", b.isTalkBackStop())
    // Il testo non è più un nodo a parte senza azioni: TalkBack non si ferma due volte sulla stessa riga.
    val texts = compose.onAllNodes(androidx.compose.ui.test.hasText("Riga B")).fetchSemanticsNodes()
    assertEquals("un solo nodo con «Riga B»: ${texts.map(R39KTalkBack::describe)}", 1, texts.size)
    assertEquals(b.id, texts.single().id)

    compose.runOnUiThread { assertTrue(actions(b).first { it.label == "Sposta dopo" }.action()) }
    compose.waitForIdle()
    assertEquals(listOf("A", "C", "B", "D"), rows)
  }

  @Test fun `colonna spenta - come oggi, niente azioni e il testo resta un nodo suo`() {
    showColumn(enabled = false)
    val b = row("B")
    assertTrue(actions(b).isEmpty())
    assertFalse("spenta la riga non unisce il suo contenuto", b.config.isMergingSemanticsOfDescendants)
    assertEquals("", R39KTalkBack.name(b))
  }

  @Test fun `griglia - la tessera unisce il suo testo e ha le azioni`() {
    var tiles by mutableStateOf((1..6).map { "Città $it" })
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val gridState = rememberLazyGridState()
        val reorder = rememberFluidReorderState(gridState = gridState, onMove = { from, to -> tiles = tiles.fluidMoved(from, to) })
        LazyVerticalGrid(columns = GridCells.Fixed(3), state = gridState, modifier = Modifier.fillMaxSize()) {
          itemsIndexed(tiles, key = { _, name -> name }) { _, name ->
            Column(fluidReorderable(reorder, key = name).testTag(name).aspectRatio(1f)) { Text(name) }
          }
        }
      }
    }
    compose.waitForIdle()
    val tile = compose.onNodeWithTag("Città 2").fetchSemanticsNode()
    assertEquals("Città 2", R39KTalkBack.name(tile))
    assertEquals(listOf("Sposta prima", "Sposta dopo"), actions(tile).map { it.label })
    assertTrue(R39KTalkBack.describe(tile), tile.isTalkBackStop())
    compose.runOnUiThread { assertTrue(actions(tile).first { it.label == "Sposta prima" }.action()) }
    compose.waitForIdle()
    assertEquals("Città 2", tiles.first())
  }
}
