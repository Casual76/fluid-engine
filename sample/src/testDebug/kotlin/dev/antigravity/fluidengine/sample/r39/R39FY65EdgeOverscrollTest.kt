package dev.antigravity.fluidengine.sample.r39

import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidEdgeOverscrollState
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39 · **FY-65** (Fluidify) · `rememberFluidEdgeOverscroll(state)` per una `LazyColumn`, una griglia pigra e una colonna
 * con `verticalScroll`: `canScroll` lo ricava dallo stato, come `FluidScreen` (`canScrollForward || canScrollBackward`).
 *
 * `canScroll` decide il bordo **in fondo** (`FluidEdgeOverscrollState.onPostScroll`): il bordo in cima cede sempre, perché è
 * da lì che si tira per aggiornare. Il difetto è quello: su una pagina più corta della finestra il dito che spinge in su
 * faceva salire il contenuto sotto il titolo. Qui il dito spinge in su di 300 px: una pagina corta resta ferma, una pagina
 * lunga portata in fondo cede come sempre. La firma di prima (`canScroll`, di serie `{ true }`) non cambia: una lista
 * corta con lei sale ancora, come prima. (La prima versione della prova tirava in giù dalla cima, dove il bordo cede
 * sempre: era sbagliata la prova.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R39FY65EdgeOverscrollTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var edge: FluidEdgeOverscrollState

  /** Porta la pagina in fondo. */
  private lateinit var toEnd: suspend () -> Unit

  @Before fun setUp() {
    compose.mainClock.autoAdvance = false
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /** Il dito spinge in su di 300 px, senza alzarsi: quanto il bordo in fondo si apre (in px, positivo). */
  private fun pushUp(fromEnd: Boolean = false): Float {
    repeat(4) { stepFrame() }
    if (fromEnd) {
      compose.runOnIdle { runBlocking { toEnd() } }
      repeat(4) { stepFrame() }
    }
    compose.onNodeWithTag(Tag).performTouchInput { down(center) }
    stepFrame()
    var most = 0f
    repeat(10) {
      compose.onNodeWithTag(Tag).performTouchInput { moveBy(Offset(0f, -30f)) }
      stepFrame()
      most = maxOf(most, -edge.offsetPx)
    }
    compose.onNodeWithTag(Tag).performTouchInput { up() }
    repeat(60) { stepFrame() }
    return most
  }

  private fun lazyList(rows: Int, derived: Boolean) {
    compose.setContent {
      val list = rememberLazyListState()
      toEnd = { list.scrollToItem(rows - 1) }
      edge = if (derived) rememberFluidEdgeOverscroll(list) else rememberFluidEdgeOverscroll()
      LazyColumn(
        state = list,
        overscrollEffect = null,
        modifier = Modifier.fillMaxSize().testTag(Tag).fluidOverscrollEdge(edge).fluidOverscrollContent(edge),
      ) {
        items(rows) { BasicText("Riga $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
  }

  private fun grid(rows: Int) {
    compose.setContent {
      val state = rememberLazyGridState()
      toEnd = { state.scrollToItem(rows * 2 - 1) }
      edge = rememberFluidEdgeOverscroll(state)
      LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = state,
        overscrollEffect = null,
        modifier = Modifier.fillMaxSize().testTag(Tag).fluidOverscrollEdge(edge).fluidOverscrollContent(edge),
      ) {
        items(rows * 2) { BasicText("Cella $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
  }

  private fun column(rows: Int) {
    compose.setContent {
      val scroll = rememberScrollState()
      toEnd = { scroll.scrollTo(scroll.maxValue) }
      edge = rememberFluidEdgeOverscroll(scroll)
      Column(
        Modifier.fillMaxSize().testTag(Tag).fluidOverscrollEdge(edge)
          .verticalScroll(scroll, overscrollEffect = null).fluidOverscrollContent(edge),
      ) {
        repeat(rows) { BasicText("Riga $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
  }

  @Test fun `lista corta con lo stato della lista - niente rimbalzo`() {
    lazyList(rows = 3, derived = true)
    assertEquals("una lista di 3 righe non ha un fondo contro cui cedere", 0f, pushUp(), 0.5f)
  }

  @Test fun `lista lunga con lo stato della lista - il bordo in fondo si apre`() {
    lazyList(rows = 60, derived = true)
    val most = pushUp(fromEnd = true)
    assertTrue("una lista di 60 righe, in fondo, cede (offset $most)", most > 4f)
  }

  @Test fun `la firma di prima resta quella di sempre - una lista corta sale ancora`() {
    lazyList(rows = 3, derived = false)
    val most = pushUp()
    assertTrue("con canScroll di serie { true } il bordo si apre anche su 3 righe (offset $most)", most > 4f)
  }

  @Test fun `griglia corta - niente rimbalzo`() {
    grid(rows = 2)
    assertEquals("una griglia di 2 righe non cede", 0f, pushUp(), 0.5f)
  }

  @Test fun `griglia lunga - in fondo cede`() {
    grid(rows = 40)
    val most = pushUp(fromEnd = true)
    assertTrue("una griglia di 40 righe, in fondo, cede (offset $most)", most > 4f)
  }

  @Test fun `colonna con verticalScroll corta - niente rimbalzo`() {
    column(rows = 3)
    assertEquals("una colonna di 3 righe non cede", 0f, pushUp(), 0.5f)
  }

  @Test fun `colonna con verticalScroll lunga - in fondo cede`() {
    column(rows = 40)
    val most = pushUp(fromEnd = true)
    assertTrue("una colonna di 40 righe, in fondo, cede (offset $most)", most > 4f)
  }

  private companion object {
    const val Tag = "r39-fy65:pagina"
  }
}
