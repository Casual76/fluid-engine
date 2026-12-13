package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGrid
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridSection
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridState
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lista virtuale O(1) senza allocare N elementi, come MyCloud Gallery (risposta § 6 per MG-13). */
private class VirtualIntList(
  override val size: Int,
  private val gets: AtomicInteger,
) : AbstractList<Int>() {
  override fun get(index: Int): Int {
    gets.incrementAndGet()
    return index
  }
}

/**
 * R38 · MG-13 (MyCloud Gallery) · Con 50.000 elementi in una lista virtuale (`AbstractList<Int>`) e `itemKey` costoso
 * (UUID stringa), [FluidPreviewGrid] non fa lavoro O(N) sul thread principale: niente appiattimento `entries` né
 * scansione `repeatedKeys` su tutte le N a ogni cambio di `sections`; `itemKey` si chiama solo per le celle composte
 * e la selezione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R38MG13LazyKeysTest {
  @get:Rule val compose = createComposeRule()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long = 320) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  @Test fun `50 000 elementi virtuali - itemKey e get chiamati solo per le celle composte e la selezione`() {
    val itemKeyCalls = AtomicInteger(0)
    val listGets = AtomicInteger(0)
    val selection = FluidSelectionState<String>()
    val gridState = FluidPreviewGridState(initialDensity = 1)
    var version by mutableIntStateOf(0)

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember(version) {
            listOf(FluidPreviewGridSection(key = "tutte", title = null, items = VirtualIntList(50_000, listGets)))
          }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { id ->
              itemKeyCalls.incrementAndGet()
              UUID(0L, id.toLong()).toString()
            },
            state = gridState,
            selection = selection,
            inSelectionMode = true,
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
          }
        }
      }
    }
    advance()

    val afterFirstCompose = itemKeyCalls.get()
    val getsAfterFirst = listGets.get()
    assertTrue("itemKey chiamato solo per le celle visibili/prefetch, non O(N): $afterFirstCompose", afterFirstCompose in 1..600)
    assertTrue("list.get chiamato solo per le celle visibili/prefetch, non O(N): $getsAfterFirst", getsAfterFirst in 1..600)

    // Cambio riferimento `sections` (nuova pagina/scheda): nessun giro O(N).
    val beforeSwitch = itemKeyCalls.get()
    val getsBeforeSwitch = listGets.get()
    version++
    advance()
    val switchKeyDelta = itemKeyCalls.get() - beforeSwitch
    val switchGetDelta = listGets.get() - getsBeforeSwitch
    assertTrue("cambio sections senza O(N) su itemKey: delta=$switchKeyDelta", switchKeyDelta < 600)
    assertTrue("cambio sections senza O(N) su list.get: delta=$switchGetDelta", switchGetDelta < 600)

    // Selezione su una cella: funziona e non scansiona la lista.
    val beforeTap = itemKeyCalls.get()
    compose.onNodeWithTag("cella:0", useUnmergedTree = true).performClick()
    advance()
    assertTrue("la cella 0 è selezionata", selection.isSelected(UUID(0L, 0L).toString()))
    assertTrue("il tocco di selezione non scansiona N: delta=${itemKeyCalls.get() - beforeTap}", itemKeyCalls.get() - beforeTap < 100)

    // Salto lontano su 50.000 elementi: O(1), poche chiamate a itemKey.
    val beforeJump = itemKeyCalls.get()
    compose.runOnUiThread { gridState.gridState.requestScrollToItem(40_000) }
    advance()
    assertEquals(40_000, gridState.gridState.firstVisibleItemIndex)
    assertTrue("salto a 40.000 senza O(N): delta=${itemKeyCalls.get() - beforeJump}", itemKeyCalls.get() - beforeJump < 600)
  }

  @Test fun `piu' sezioni con 50 000 elementi non fanno scansioni O(N) e reggono chiavi ripetute`() {
    val itemKeyCalls = AtomicInteger(0)
    val listGets = AtomicInteger(0)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember {
            listOf(
              FluidPreviewGridSection(key = "a", title = "A", items = VirtualIntList(25_000, listGets)),
              FluidPreviewGridSection(key = "b", title = "B", items = VirtualIntList(25_000, listGets)),
            )
          }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { id ->
              itemKeyCalls.incrementAndGet()
              "id-$id"
            },
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().testTag("cella:$id"))
          }
        }
      }
    }
    advance()
    assertTrue("multi-sezione 50k senza O(N) su itemKey: ${itemKeyCalls.get()}", itemKeyCalls.get() in 1..600)
    assertTrue("multi-sezione 50k senza O(N) su list.get: ${listGets.get()}", listGets.get() in 1..600)
  }

  @Test fun `R-4 lista paginata AbstractList su SnapshotStateMap aggiorna chiave e selezione senza chiavi stantie`() {
    val loaded = mutableStateMapOf<Int, String>().apply { put(0, "placeholder-0") }
    val pagedList = object : AbstractList<String>() {
      override val size: Int = 20_000
      override fun get(index: Int): String = loaded[index] ?: "placeholder-$index"
    }
    val selection = FluidSelectionState<String>()
    val itemKeyCalls = AtomicInteger(0)

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection(key = "tutte", title = null, items = pagedList)) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { value ->
              itemKeyCalls.incrementAndGet()
              value
            },
            selection = selection,
            inSelectionMode = true,
            modifier = Modifier.fillMaxSize(),
          ) { value, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("paged:$value"))
          }
        }
      }
    }
    advance()
    assertTrue("prima composizione 20k resta O(visibili): ${itemKeyCalls.get()}", itemKeyCalls.get() in 1..600)

    // Popola in posto l'elemento 0 a parità di riferimento `sections` (come Paging/SnapshotStateMap).
    loaded[0] = "uuid-reale-0"
    advance()

    compose.onNodeWithTag("paged:uuid-reale-0", useUnmergedTree = true).performClick()
    advance()
    assertTrue("la selezione deve usare la chiave aggiornata 'uuid-reale-0'", selection.isSelected("uuid-reale-0"))
    assertTrue("nessuna chiave stantia 'placeholder-0' selezionata", !selection.isSelected("placeholder-0"))
  }

  @Test fun `R-4b tocco e inizio scorrimento su segnaposto null con selection e inSelectionMode false non lancia NPE`() {
    val loaded = mutableStateMapOf<Int, String?>()
    val pagedList = object : AbstractList<String?>() {
      override val size: Int = 20_000
      override fun get(index: Int): String? = if (index == 0) loaded[0] else (loaded[index] ?: "item-$index")
    }
    val selection = FluidSelectionState<String>()
    val clicked = mutableListOf<String?>()

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection(key = "tutte", title = null, items = pagedList)) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { value -> value ?: "null-placeholder" },
            columns = listOf(3),
            state = remember { FluidPreviewGridState(initialDensity = 0) },
            selection = selection,
            inSelectionMode = false,
            onItemClick = { clicked += it },
            modifier = Modifier.fillMaxSize().testTag("griglia-null-browse"),
          ) { value, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("browse:${value ?: "null"}"))
          }
        }
      }
    }
    advance()

    // 1) Tocco normale sulla cella segnaposto null (inSelectionMode = false): niente NPE.
    compose.onNodeWithTag("browse:null", useUnmergedTree = true).performClick()
    advance()
    assertEquals("il clic sul segnaposto null arriva a onItemClick", listOf<String?>(null), clicked)
    assertTrue("nessuna selezione attivata fuori dal modo selezione", !selection.isActive)

    // 2) Inizio scorrimento verticale partendo sopra la cella segnaposto null: niente NPE.
    val grid = compose.onNodeWithTag("griglia-null-browse")
    val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
    val nullCenter = compose.onNodeWithTag("browse:null", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center - origin
    grid.performTouchInput {
      down(nullCenter)
      moveBy(Offset(0f, -120f))
      up()
    }
    advance()
    assertTrue("lo scorrimento sopra il segnaposto null non seleziona", !selection.isActive)
  }

  @Test fun `R-4b drag-select e cambio chiave null-reale-null in AbstractList nullable senza NPE ne' chiavi stantie`() {
    val loaded = mutableStateMapOf<Int, String?>()
    val pagedList = object : AbstractList<String?>() {
      override val size: Int = 20_000
      override fun get(index: Int): String? = if (index == 0) loaded[0] else (loaded[index] ?: "item-$index")
    }
    val selection = FluidSelectionState<String>()
    val itemKeyCalls = AtomicInteger(0)

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection(key = "tutte", title = null, items = pagedList)) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { value ->
              itemKeyCalls.incrementAndGet()
              value ?: "null-placeholder"
            },
            columns = listOf(3),
            state = remember { FluidPreviewGridState(initialDensity = 0) },
            selection = selection,
            inSelectionMode = true,
            modifier = Modifier.fillMaxSize().testTag("griglia-null-select"),
          ) { value, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("sel:${value ?: "null"}"))
          }
        }
      }
    }
    advance()
    assertTrue("prima composizione 20k resta O(visibili): ${itemKeyCalls.get()}", itemKeyCalls.get() in 1..600)

    // Drag-select orizzontale dalla cella null (indice 0) attraverso item-1 e item-2.
    val grid = compose.onNodeWithTag("griglia-null-select")
    val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
    fun center(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center - origin
    val c0 = center("sel:null")
    val c1 = center("sel:item-1")
    val c2 = center("sel:item-2")

    grid.performTouchInput {
      down(c0)
      moveTo(Offset((c0.x + c1.x) / 2f, c0.y))
      moveTo(c1)
      moveTo(c2)
      up()
    }
    advance()
    assertTrue("drag-select seleziona il segnaposto null", selection.isSelected("null-placeholder"))
    assertTrue("drag-select seleziona item-1", selection.isSelected("item-1"))
    assertTrue("drag-select seleziona item-2", selection.isSelected("item-2"))
    assertTrue("drag-select non seleziona item-3", !selection.isSelected("item-3"))

    // Transizione in posto null -> uuid-0 a parita' di riferimento `sections`.
    selection.clear()
    loaded[0] = "uuid-0"
    advance()
    compose.onNodeWithTag("sel:uuid-0", useUnmergedTree = true).performClick()
    advance()
    assertTrue("dopo il caricamento seleziona la chiave 'uuid-0'", selection.isSelected("uuid-0"))
    assertTrue("non usa la vecchia chiave 'null-placeholder'", !selection.isSelected("null-placeholder"))

    // Transizione inversa uuid-0 -> null (es. evizione pagina).
    selection.clear()
    loaded.remove(0)
    advance()
    compose.onNodeWithTag("sel:null", useUnmergedTree = true).performClick()
    advance()
    assertTrue("dopo l'evizione torna a selezionare 'null-placeholder'", selection.isSelected("null-placeholder"))
    assertTrue("non usa la chiave evitta 'uuid-0'", !selection.isSelected("uuid-0"))
  }

  @Test fun `R-4b multi-sezione con intestazioni e segnaposto null distingue header da cella senza NPE`() {
    val selection = FluidSelectionState<String>()
    val sectionA = object : AbstractList<String?>() {
      override val size: Int = 3
      override fun get(index: Int): String? = if (index == 0) null else "a-$index"
    }
    val sectionB = listOf<String?>("b-0", "b-1")

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember {
            listOf(
              FluidPreviewGridSection(key = "a", title = "Sezione A", items = sectionA),
              FluidPreviewGridSection(key = "b", title = "Sezione B", items = sectionB),
            )
          }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { value -> value ?: "null-a0" },
            columns = listOf(3),
            state = remember { FluidPreviewGridState(initialDensity = 0) },
            selection = selection,
            inSelectionMode = true,
            header = { sec ->
              Box(Modifier.fillMaxWidth().height(40.dp).testTag("hdr:${sec.key}"))
            },
            modifier = Modifier.fillMaxSize(),
          ) { value, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("multi:${value ?: "null"}"))
          }
        }
      }
    }
    advance()

    // Tocco sull'intestazione: ignorato dalla selezione, nessun crash.
    compose.onNodeWithTag("hdr:a", useUnmergedTree = true).performClick()
    advance()
    assertTrue("l'intestazione non si seleziona", !selection.isActive)

    // Tocco sul segnaposto null subito dopo l'intestazione: seleziona 'null-a0' senza NPE.
    compose.onNodeWithTag("multi:null", useUnmergedTree = true).performClick()
    advance()
    assertTrue("il segnaposto null in multi-sezione si seleziona senza NPE", selection.isSelected("null-a0"))
  }
}
