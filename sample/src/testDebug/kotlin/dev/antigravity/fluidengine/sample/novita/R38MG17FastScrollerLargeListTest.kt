package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroll
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGrid
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridSection
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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

private class LargeVirtualList(
  override val size: Int,
  private val gets: AtomicInteger,
) : AbstractList<Int>() {
  override fun get(index: Int): Int {
    gets.incrementAndGet()
    return index
  }
}

/**
 * R38 · MG-17 (MyCloud Gallery) · `FluidFastScroller` su 100.000 elementi:
 * - nessuna sovrapposizione/dissolvenza incrociata di due testi durante o subito dopo il trascinamento veloce;
 * - titolo/etichetta allineato alla griglia nello stesso fotogramma senza ritardo (anche in fondo);
 * - costo per fotogramma ridotto durante il drag su liste grandi (insieme a MG-13).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R38MG17FastScrollerLargeListTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun headerDates(): List<String> =
    compose.onAllNodes(hasText("Mese ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
      .filter { it.boundsInRoot.top < 260f } // nella testata in alto
      .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } }

  private fun bubbleLabels(): List<String> =
    compose.onAllNodes(hasText("Bolla ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
      .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
      .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } }

  @Test fun `trascinamento veloce su 100 000 elementi - nessuna sovrapposizione di testi, griglia allineata e costo O1`() {
    val gridState = FluidPreviewGridState(initialDensity = 1)
    val itemKeyCalls = AtomicInteger(0)
    val listGets = AtomicInteger(0)
    val fastLabelCalls = AtomicInteger(0)

    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f)) {
          val sections = remember {
            listOf(FluidPreviewGridSection(key = "tutte", title = null, items = LargeVirtualList(100_000, listGets)))
          }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { id ->
              itemKeyCalls.incrementAndGet()
              "k-$id"
            },
            state = gridState,
            title = "Libreria",
            dateLabel = { id -> "Mese ${id / 1_000}" },
            fastScrollLabel = { id ->
              fastLabelCalls.incrementAndGet()
              "Bolla ${id / 1_000}"
            },
            modifier = Modifier.fillMaxSize().testTag("griglia"),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
          }
        }
      }
    }
    advance(400)
    finger = MaterialFinger(view)

    // Mostra la maniglia scorrendo leggermente la griglia.
    val midX = view.width / 2f
    finger.down(Offset(midX, view.height * 0.7f))
    finger.move(Offset(midX, view.height * 0.5f))
    advance(48)
    finger.up(Offset(midX, view.height * 0.5f))
    advance(200)

    // Prendi la maniglia sul bordo destro vicino in cima (x = width - 16 px, y = 40 px).
    val thumbX = view.width - 16f
    val startY = 40f
    val trackHeight = view.height.toFloat()
    val thumbPx = 52f * 2f // xhdpi
    val travel = FluidFastScroll.travel(trackHeight, thumbPx)

    val keysBeforeDrag = itemKeyCalls.get()
    val getsBeforeDrag = listGets.get()

    finger.down(Offset(thumbX, startY))
    advance(16)

    // Trascina velocemente a salti fino in fondo (100% della pista).
    val steps = listOf(0.25f, 0.50f, 0.75f, 1.0f)
    var currentY = startY
    for (targetFrac in steps) {
      currentY = startY + targetFrac * travel
      finger.move(Offset(thumbX, currentY))
      // Un solo fotogramma (16 ms): la griglia e i testi devono essere già allineati!
      advance(16)
      val firstVisible = gridState.gridState.firstVisibleItemIndex
      val header = headerDates()
      val bubble = bubbleLabels()
      assertEquals("mai due date sovrapposte nella testata durante il drag (frazione $targetFrac): $header", 1, header.size)
      assertEquals("mai due testi sovrapposti nella bolla (frazione $targetFrac): $bubble", 1, bubble.size)
      val expectedMonth = firstVisible / 1_000
      assertEquals("la testata coincide subito con la griglia (frazione $targetFrac)", "Mese $expectedMonth", header.single())
      if (targetFrac >= 1f) {
        // In fondo: la griglia arriva all'ultima schermata (~99.9xx) e la bolla dice l'ultimo mese (99).
        assertTrue("in fondo la griglia è arrivata alla fine: $firstVisible", firstVisible >= 99_000)
        assertEquals("in fondo la bolla mostra l'ultimo mese allineato alla griglia", "Bolla 99", bubble.single())
      } else {
        assertTrue("la griglia ha saltato subito vicino a ${(targetFrac * 100_000).toInt()}: $firstVisible", firstVisible >= (targetFrac * 80_000).toInt())
      }
    }

    // Rilascio: nessuna dissolvenza incrociata ritardata nella testata subito dopo aver alzato il dito!
    finger.up(Offset(thumbX, currentY))
    advance(48)
    val afterLiftHeader = headerDates()
    assertEquals("dopo il rilascio nessuna sovrapposizione/dissolvenza incrociata di due date: $afterLiftHeader", 1, afterLiftHeader.size)

    // Costo per fotogramma su 100.000 elementi: nessun lavoro O(N) durante l'intero drag!
    val dragKeyDelta = itemKeyCalls.get() - keysBeforeDrag
    val dragGetDelta = listGets.get() - getsBeforeDrag
    assertTrue("itemKey su drag 100k resta O(visibili), non O(N): $dragKeyDelta", dragKeyDelta < 2_000)
    assertTrue("list.get su drag 100k resta O(visibili), non O(N): $dragGetDelta", dragGetDelta < 3_000)
  }

  @Test fun `FluidFastScroller esterno su FluidPreviewGrid non attiva dissolvenza incrociata e allinea in fondo`() {
    val gridState = FluidPreviewGridState(initialDensity = 1)
    val listGets = AtomicInteger(0)

    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f)) {
          val sections = remember {
            listOf(FluidPreviewGridSection(key = "tutte", title = null, items = LargeVirtualList(500, listGets)))
          }
          Box(Modifier.fillMaxSize()) {
            FluidPreviewGrid(
              sections = sections,
              itemKey = { it },
              state = gridState,
              title = "Libreria",
              dateLabel = { id -> "Mese ${id / 25}" },
              modifier = Modifier.fillMaxSize(),
            ) { id, _ ->
              Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
            }
            dev.antigravity.fluidengine.ui.fluid.FluidFastScroller(
              state = gridState.gridState,
              label = { idx -> "Bolla ${idx / 25}" },
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }
    advance(400)
    finger = MaterialFinger(view)

    // Scroll iniziale per mostrare la maniglia.
    val midX = view.width / 2f
    finger.down(Offset(midX, view.height * 0.7f))
    finger.move(Offset(midX, view.height * 0.5f))
    advance(48)
    finger.up(Offset(midX, view.height * 0.5f))
    advance(200)

    val thumbX = view.width - 16f
    val startY = 40f
    val travel = FluidFastScroll.travel(view.height.toFloat(), 52f * 2f)
    finger.down(Offset(thumbX, startY))
    advance(16)
    val endY = startY + travel
    finger.move(Offset(thumbX, endY))
    advance(16)
    val bubble = bubbleLabels()
    val header = headerDates()
    assertEquals("nessuna sovrapposizione nella bolla", 1, bubble.size)
    assertEquals("nessuna sovrapposizione nella testata", 1, header.size)
    // Con gruppi da 25 su 500 elementi (ultimo indice 499 -> 499 / 25 = 19), requestedIndex(1f) allinea la bolla all'ultimo gruppo!
    assertEquals("in fondo la bolla usa requestedIndex (ultimo gruppo 19)", "Bolla 19", bubble.single())
    finger.up(Offset(thumbX, endY))
    advance(48)
    assertEquals("nessuna dissolvenza ritardata dopo il rilascio", 1, headerDates().size)
  }

  @Test fun `R-3 in RTL la bolla di FluidFastScroller resta dentro lo schermo accanto alla maniglia`() {
    val gridState = FluidPreviewGridState(initialDensity = 1)
    val listGets = AtomicInteger(0)

    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          val sections = remember {
            listOf(FluidPreviewGridSection(key = "tutte", title = null, items = LargeVirtualList(100_000, listGets)))
          }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { it },
            state = gridState,
            title = "المكتبة",
            dateLabel = { id -> "Mese ${id / 1_000}" },
            fastScrollLabel = { id -> "Bolla ${id / 1_000}" },
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
          }
        }
      }
    }
    advance(400)
    finger = MaterialFinger(view)

    val midX = view.width / 2f
    finger.down(Offset(midX, view.height * 0.7f))
    finger.move(Offset(midX, view.height * 0.5f))
    advance(48)
    finger.up(Offset(midX, view.height * 0.5f))
    advance(200)

    // In RTL la maniglia sta sul bordo sinistro (x = 16 px).
    val thumbX = 16f
    val startY = 40f
    val travel = FluidFastScroll.travel(view.height.toFloat(), 52f * 2f)
    finger.down(Offset(thumbX, startY))
    advance(16)
    val endY = startY + travel
    finger.move(Offset(thumbX, endY))
    advance(16)

    val bubbleNodes = compose.onAllNodes(hasText("Bolla ", substring = true), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
    assertEquals("una sola bolla visibile in RTL", 1, bubbleNodes.size)
    val box = bubbleNodes.single().boundsInRoot
    assertTrue("in RTL la bolla deve stare dentro lo schermo (left >= 0): $box", box.left >= 0f)
    assertTrue("in RTL la bolla deve stare a destra della maniglia (left > $thumbX): $box", box.left > thumbX)
    assertTrue("in RTL la bolla non esce dal bordo destro (right <= ${view.width}): $box", box.right <= view.width.toFloat())
    assertEquals("una sola data nella testata in RTL", 1, headerDates().size)

    finger.up(Offset(thumbX, endY))
    advance(48)
  }
}
