package dev.antigravity.fluidengine.sample.r39k

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidReorderState
import dev.antigravity.fluidengine.ui.fluid.FluidReorderStrings
import dev.antigravity.fluidengine.ui.fluid.fluidMoved
import dev.antigravity.fluidengine.ui.fluid.fluidReorderHandle
import dev.antigravity.fluidengine.ui.fluid.fluidReorderable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidReorderState
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-69 (Fluidify) · `Modifier.fluidReorderHandle`: il dito sulla maniglia solleva subito l'elemento, senza la
 * pressione lunga, con la stessa aptica di sempre; il resto della riga fa quello che faceva (la pressione lunga di serie,
 * niente con `longPressToLift = false`); un trascinamento di lato del pannello attorno non si confonde con quello della
 * maniglia. Col dito finto vero (`MotionEvent` sulla vista) e l'orologio fermo, un fotogramma alla volta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h800dp-xhdpi")
class R39FY69ReorderHandleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class Haptics : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Composition
    val played = mutableListOf<FluidHapticEvent>()
    override fun play(event: FluidHapticEvent) {
      played += event
    }
  }

  private val haptics = Haptics()
  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var reorder: FluidReorderState
  private var rows by mutableStateOf(listOf("A", "B", "C", "D", "E"))
  private var paneX by mutableFloatStateOf(0f)
  private var ended = 0

  @Before fun start() {
    compose.mainClock.autoAdvance = false
  }

  /** Un fotogramma alla volta: l'orologio di Compose e il looper principale avanzano insieme. */
  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /** Una colonna riordinabile dentro un pannello che si trascina di lato; ogni riga ha la sua maniglia a destra. */
  private fun show(longPressToLift: Boolean = true, handleEnabled: Boolean = true) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidHaptics provides haptics) {
          val pane = rememberDraggableState { paneX += it }
          Box(
            Modifier.fillMaxSize()
              .offset { IntOffset(paneX.roundToInt(), 0) }
              .draggable(pane, Orientation.Horizontal)
              .testTag("pannello"),
          ) {
            val listState = rememberLazyListState()
            reorder = rememberFluidReorderState(
              listState = listState,
              onMove = { from, to -> rows = rows.fluidMoved(from, to) },
              onDragEnd = { ended++ },
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
              itemsIndexed(rows, key = { _, name -> name }) { _, name ->
                Row(
                  fluidReorderable(reorder, key = name, longPressToLift = longPressToLift)
                    .testTag("row-$name").fillMaxWidth().height(72.dp).background(Color.Gray),
                ) {
                  Text("Riga $name", Modifier.weight(1f).testTag("text-$name"))
                  Box(
                    Modifier.testTag("handle-$name")
                      .fluidReorderHandle(reorder, key = name, enabled = handleEnabled)
                      .size(24.dp)
                      .background(Color.DarkGray),
                  )
                }
              }
            }
          }
        }
      }
    }
    advance(400)
    finger = MaterialFinger(view)
  }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun center(tag: String): Offset = bounds(tag).center

  /** Il dito si sposta di [by] in [steps] passi, un fotogramma per passo. */
  private fun move(from: Offset, by: Offset, steps: Int = 12): Offset {
    var at = from
    repeat(steps) {
      at += Offset(by.x / steps, by.y / steps)
      finger.move(at)
      advance(16)
    }
    return at
  }

  @Test fun `tocco sulla maniglia - il riordino parte subito, con la stessa aptica`() {
    show(longPressToLift = false)
    val start = center("handle-B")
    finger.down(start)
    advance(32)
    // Ben prima della pressione lunga (400 ms e più): l'elemento è già in mano.
    assertEquals("B", reorder.draggingKey)
    assertTrue(reorder.isDragging)
    assertEquals(listOf(FluidHapticEvent.GestureStart), haptics.played)

    // Giù di due righe: il centro di B passa il bordo di C (a mezza riga) e di D (a una riga e mezza), non quello di E
    // (a due righe e mezza). Un colpo per posto.
    val rowHeight = bounds("row-B").height
    val end = move(start, Offset(0f, rowHeight * 2f), steps = 20)
    finger.up(end)
    advance(800)
    assertNull(reorder.draggingKey)
    assertEquals(listOf("A", "C", "D", "B", "E"), rows)
    assertEquals(1, ended)
    assertEquals(FluidHapticEvent.GestureStart, haptics.played.first())
    assertEquals(FluidHapticEvent.GestureEnd, haptics.played.last())
    assertEquals(2, haptics.played.count { it == FluidHapticEvent.Tick })
  }

  @Test fun `la riga di serie fa come oggi - un tocco breve niente, la pressione lunga solleva`() {
    show()
    val at = center("text-C")
    finger.down(at)
    advance(96)
    assertNull("un tocco breve sulla riga non solleva", reorder.draggingKey)
    advance(900)
    assertEquals("la pressione lunga sulla riga solleva ancora", "C", reorder.draggingKey)
    finger.up(at)
    advance(800)
    assertNull(reorder.draggingKey)
  }

  @Test fun `con longPressToLift falso la riga non solleva piu, la maniglia si`() {
    show(longPressToLift = false)
    val at = center("text-C")
    finger.down(at)
    advance(1200)
    assertNull("la riga senza pressione lunga non solleva", reorder.draggingKey)
    finger.up(at)
    advance(200)
    finger.down(center("handle-C"))
    advance(32)
    assertEquals("C", reorder.draggingKey)
    finger.up(center("handle-C"))
    advance(800)
  }

  @Test fun `un trascinamento di lato dalla maniglia non sposta il pannello`() {
    show(longPressToLift = false)
    val start = center("handle-B")
    finger.down(start)
    advance(32)
    val end = move(start, Offset(-200f, 0f))
    assertEquals("il pannello resta fermo", 0f, paneX, 0.5f)
    assertEquals("B", reorder.draggingKey)
    finger.up(end)
    advance(800)
    assertEquals(listOf("A", "B", "C", "D", "E"), rows)
  }

  private fun sidewaysFromRow(longPress: Boolean) {
    show(longPressToLift = longPress)
    val start = center("text-B")
    finger.down(start)
    advance(16)
    val end = move(start, Offset(-200f, 0f))
    assertTrue("il pannello segue il dito (pressione lunga $longPress): $paneX", paneX < -100f)
    assertNull(reorder.draggingKey)
    finger.up(end)
    advance(400)
    assertNull(reorder.draggingKey)
  }

  @Test fun `un trascinamento di lato dal resto della riga resta del pannello`() = sidewaysFromRow(longPress = false)

  @Test fun `di serie un trascinamento di lato dalla riga resta del pannello, come oggi`() = sidewaysFromRow(longPress = true)

  @Test fun `la maniglia ha un bersaglio di 48 dp, un nome e le due azioni`() {
    show(longPressToLift = false)
    val handle = compose.onNodeWithTag("handle-B").fetchSemanticsNode()
    val density = view.resources.displayMetrics.density
    assertTrue("larga almeno 48 dp: ${handle.boundsInRoot}", handle.boundsInRoot.width >= 48f * density - 0.5f)
    assertTrue("alta almeno 48 dp: ${handle.boundsInRoot}", handle.boundsInRoot.height >= 48f * density - 0.5f)
    assertEquals(FluidReorderStrings().handle, R39KTalkBack.name(handle))
    assertEquals("Riordina", R39KTalkBack.name(handle))
    assertTrue(R39KTalkBack.describe(handle), handle.isTalkBackStop())
    val actions = handle.config[SemanticsActions.CustomActions]
    assertEquals(listOf("Sposta prima", "Sposta dopo"), actions.map { it.label })
    compose.runOnUiThread { assertTrue(actions.first { it.label == "Sposta prima" }.action()) }
    advance(100)
    assertEquals(listOf("B", "A", "C", "D", "E"), rows)
    // Il dito nell'anello attorno all'icona (fuori dai suoi 24 dp, dentro i 48) prende la maniglia.
    val icon = bounds("handle-C")
    finger.down(Offset(icon.center.x, icon.top + 4f))
    advance(32)
    assertEquals("C", reorder.draggingKey)
    finger.up(Offset(icon.center.x, icon.top + 4f))
    advance(800)
  }

  @Test fun `maniglia spenta - non prende il dito e non ha azioni`() {
    show(longPressToLift = false, handleEnabled = false)
    val at = center("handle-B")
    finger.down(at)
    advance(600)
    assertNull(reorder.draggingKey)
    finger.up(at)
    advance(100)
    val handle = compose.onNodeWithTag("handle-B", useUnmergedTree = true).fetchSemanticsNode()
    assertFalse(handle.config.contains(SemanticsActions.CustomActions))
  }
}
