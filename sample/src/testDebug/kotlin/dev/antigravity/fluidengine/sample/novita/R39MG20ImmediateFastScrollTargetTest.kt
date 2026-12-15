package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroll
import dev.antigravity.fluidengine.ui.fluid.FluidFastScrollTarget
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroller
import dev.antigravity.fluidengine.ui.fluid.ImmediateFluidFastScrollTarget
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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

/**
 * Il bersaglio di una griglia **propria** da 12.000 celle, scritto da un'app (da un altro modulo: se
 * [ImmediateFluidFastScrollTarget] non fosse pubblico, questo file non compilerebbe). Conta da dove arrivano i salti.
 */
private class CountingGridTarget(private val state: LazyGridState) : ImmediateFluidFastScrollTarget {
  val immediateJumps = mutableListOf<Int>()
  val suspendedJumps = mutableListOf<Int>()

  override val scrollKey: Any get() = state
  override val totalItems: Int get() = state.layoutInfo.totalItemsCount
  override val visibleItems: Int get() = state.layoutInfo.visibleItemsInfo.size
  override val firstIndex: Int get() = state.firstVisibleItemIndex
  override val fractionalFirstIndex: Float get() = state.firstVisibleItemIndex.toFloat()
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress

  override fun requestScrollToIndex(index: Int) {
    immediateJumps += index
    state.requestScrollToItem(index)
  }

  override suspend fun scrollToIndex(index: Int) {
    suspendedJumps += index
    state.scrollToItem(index)
  }
}

/** Lo stesso bersaglio come interfaccia **sola** [FluidFastScrollTarget]: il controllo, che passa dal canale asincrono. */
private class PlainGridTarget(private val state: LazyGridState) : FluidFastScrollTarget {
  val suspendedJumps = mutableListOf<Int>()

  override val totalItems: Int get() = state.layoutInfo.totalItemsCount
  override val visibleItems: Int get() = state.layoutInfo.visibleItemsInfo.size
  override val firstIndex: Int get() = state.firstVisibleItemIndex
  override val fractionalFirstIndex: Float get() = state.firstVisibleItemIndex.toFloat()
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress

  override suspend fun scrollToIndex(index: Int) {
    suspendedJumps += index
    state.scrollToItem(index)
  }
}

/**
 * R39 · MG-20 (MyCloud Gallery). `ImmediateFluidFastScrollTarget` è pubblico: un'app con una griglia sua da 10.000+ celle
 * lo implementa e il trascinamento della maniglia salta **nello stesso fotogramma** (`requestScrollToIndex`), senza il
 * giro del canale asincrono, come le due liste di Compose dell'engine. Un bersaglio che implementa solo
 * [FluidFastScrollTarget] resta sul canale di prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39MG20ImmediateFastScrollTargetTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var grid: LazyGridState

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

  private fun show(makeTarget: (LazyGridState) -> FluidFastScrollTarget) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          grid = rememberLazyGridState()
          LazyVerticalGrid(GridCells.Fixed(4), state = grid, modifier = Modifier.fillMaxSize()) {
            items(12_000) { Box(Modifier.aspectRatio(1f).background(Color(0xFF406080))) }
          }
          FluidFastScroller(target = remember(grid) { makeTarget(grid) }, label = { "Gruppo ${it / 1_000}" }, modifier = Modifier.fillMaxSize())
        }
      }
    }
    advance(400)
    finger = MaterialFinger(view)
    // Mostra la maniglia scorrendo un poco la griglia.
    val midX = view.width / 2f
    finger.down(Offset(midX, view.height * 0.7f))
    finger.move(Offset(midX, view.height * 0.5f))
    advance(48)
    finger.up(Offset(midX, view.height * 0.5f))
    advance(200)
  }

  /** Prende la maniglia in cima e la trascina a quarti fino in fondo; torna la riga più alta raggiunta dopo ogni passo. */
  private fun dragToTheEnd(jumpsSoFar: () -> Int = { 0 }, jumpsAfterStep: MutableList<Int> = mutableListOf()): List<Int> {
    val thumbX = view.width - 16f
    val startY = 40f
    val travel = FluidFastScroll.travel(view.height.toFloat(), 52f * 2f)
    finger.down(Offset(thumbX, startY))
    advance(16)
    val firsts = mutableListOf<Int>()
    for (fraction in listOf(0.25f, 0.5f, 0.75f, 1f)) {
      finger.move(Offset(thumbX, startY + fraction * travel))
      // Un solo fotogramma: se il salto è sincrono la griglia c'è già.
      advance(16)
      firsts += grid.firstVisibleItemIndex
      jumpsAfterStep += jumpsSoFar()
    }
    finger.up(Offset(thumbX, startY + travel))
    advance(48)
    return firsts
  }

  @Test fun `un bersaglio proprio che implementa ImmediateFluidFastScrollTarget salta nello stesso fotogramma`() {
    lateinit var target: CountingGridTarget
    show { state -> CountingGridTarget(state).also { target = it } }
    val perStep = mutableListOf<Int>()
    val firsts = dragToTheEnd({ target.immediateJumps.size }, perStep)
    val report = "salti immediati ${target.immediateJumps}, dal canale ${target.suspendedJumps}, righe in alto $firsts, salti dopo ogni passo $perStep"
    assertTrue("il trascinamento passa da requestScrollToIndex: $report", target.immediateJumps.isNotEmpty())
    assertTrue("nessun salto dal canale asincrono durante il trascinamento: $report", target.suspendedJumps.isEmpty())
    // Il primo passo (25% della corsa): il salto c'è già nello stesso fotogramma del dito, senza giro del canale.
    assertTrue("un salto subito al primo passo: $report", perStep[0] >= 1)
    assertTrue("al 25% la griglia ha saltato subito: $report", firsts[0] >= 2_000)
    // Fotogramma per fotogramma la griglia sale dove il dito l'ha portata, mai indietro.
    assertEquals("la griglia sale a ogni passo: $report", firsts.sorted(), firsts)
    assertTrue("a metà corsa la griglia è oltre i 5.000: $report", firsts.max() >= 5_000)
  }

  @Test fun `il controllo - un bersaglio che implementa solo FluidFastScrollTarget resta sul canale asincrono`() {
    lateinit var target: PlainGridTarget
    show { state -> PlainGridTarget(state).also { target = it } }
    dragToTheEnd()
    advance(200)
    assertTrue("passa dal canale: ${target.suspendedJumps}", target.suspendedJumps.isNotEmpty())
  }
}
