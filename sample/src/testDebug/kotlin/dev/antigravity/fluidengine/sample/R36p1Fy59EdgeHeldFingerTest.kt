package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidEdgeOverscrollState
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val ListTag = "fy59-list"
private const val HeaderTag = "fy59-header"

/**
 * R36.1 · FY-59 (Fluidify): il bordo elastico di una lista che **non** e' una `FluidScreen` (Home, Libreria, Cerca e
 * Impostazioni di Fluidify), cioe' una `LazyColumn` con solo `rememberFluidEdgeOverscroll()` + `fluidOverscrollEdge` +
 * `fluidOverscrollContent`.
 *
 * Nella R36 il rientro orfano di MG-02 aspettava il dito solo dentro `FluidScreen`; qui valeva il ritardo fisso di
 * 160 ms, riarmato solo dagli eventi di scorrimento. Un dito fermo oltre il bordo non ne produce: il ritardo scadeva, il
 * contenuto tornava a 0 sotto il dito e, alla ripresa, l'offset ripartiva da zero con un salto.
 *
 * Il dito vero (`performTouchInput`), un secondo fermo, la ripresa e il rilascio, in cima e in fondo; poi la stessa lista
 * con `ScrollByOffset` e nessun dito, che deve continuare a rientrare da sola (lo scopo di MG-02).
 *
 * Dalla revisione di FY-59: un tocco senza trascinamento mentre il bordo rientra dal lancio non deve armare un secondo
 * rientro (prima i due scrivevano lo stesso offset e il bordo, gia' a 0, risaltava fuori di qualche pixel); un
 * `ACTION_CANCEL` col dito giu' e due dita, di cui una si alza, non lasciano il conto del dito storto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R36p1Fy59EdgeHeldFingerTest {

  @get:Rule
  val compose = createComposeRule()

  private lateinit var edge: FluidEdgeOverscrollState
  private lateinit var list: LazyListState
  private lateinit var scope: CoroutineScope

  @Before
  fun setUp() {
    compose.mainClock.autoAdvance = false
  }

  /** Un fotogramma di Compose e lo stesso tempo sul looper principale, dove vive il rientro orfano. */
  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceMillis(millis: Long) = repeat((millis / 16L).toInt()) { stepFrame() }

  /**
   * Come le pagine di Fluidify: solo i due modificatori pubblici, nessuna `FluidScreen`. Con [withHeader] il bordo sta
   * su una colonna che ha sopra la lista una fascia ferma: il posto per toccare dentro il contenitore senza fermare il
   * lancio della lista.
   */
  private fun showList(withHeader: Boolean = false) {
    compose.setContent {
      list = rememberLazyListState()
      edge = rememberFluidEdgeOverscroll()
      scope = rememberCoroutineScope()
      if (withHeader) {
        Column(Modifier.fillMaxSize().fluidOverscrollEdge(edge)) {
          Box(Modifier.fillMaxWidth().height(100.dp).testTag(HeaderTag))
          LazyColumn(
            state = list,
            overscrollEffect = null,
            modifier = Modifier.fillMaxSize().testTag(ListTag).fluidOverscrollContent(edge),
          ) {
            items(60) { index -> BasicText("Riga $index", Modifier.fillMaxWidth().height(56.dp)) }
          }
        }
      } else {
        LazyColumn(
          state = list,
          overscrollEffect = null,
          modifier = Modifier
            .fillMaxSize()
            .testTag(ListTag)
            .fluidOverscrollEdge(edge)
            .fluidOverscrollContent(edge),
        ) {
          items(60) { index -> BasicText("Riga $index", Modifier.fillMaxWidth().height(56.dp)) }
        }
      }
    }
    advanceMillis(64)
  }

  private fun scrollToEnd() {
    compose.runOnIdle { scope.launch { list.scrollToItem(59) } }
    advanceMillis(64)
    assertFalse("la lista e' in fondo", list.canScrollForward)
  }

  /** Il dito [pointer] tira di [dy] px in [steps] passi da un fotogramma, senza alzarsi. */
  private fun drag(dy: Float, steps: Int, pointer: Int = 0) {
    repeat(steps) {
      compose.onNodeWithTag(ListTag).performTouchInput { moveBy(pointer, Offset(0f, dy / steps)) }
      stepFrame()
    }
  }

  /**
   * Lancia la lista in cima verso il basso (il bordo si apre e il lancio lo fa rientrare con `settleTo`) e registra
   * l'offset fotogramma per fotogramma; con [tap] un dito tocca la fascia ferma, senza trascinare, mentre il bordo rientra.
   */
  private fun flingTopTrace(tap: Boolean): List<Float> {
    showList(withHeader = true)
    compose.onNodeWithTag(ListTag).performTouchInput {
      swipeDown(startY = top + 10f, endY = bottom - 10f, durationMillis = 200)
    }
    val trace = mutableListOf<Float>()
    repeat(3) { stepFrame(); trace += edge.offsetPx }
    if (tap) compose.onNodeWithTag(HeaderTag).performTouchInput { down(center) }
    stepFrame(); trace += edge.offsetPx
    if (tap) compose.onNodeWithTag(HeaderTag).performTouchInput { up() }
    repeat(80) { stepFrame(); trace += edge.offsetPx }
    return trace
  }

  /**
   * Il rientro di una molla smorzata in modo critico: dal picco in poi l'ampiezza non cresce (0,5 px di tolleranza) e,
   * arrivato a riposo, il bordo ci resta. Due rientri che scrivono lo stesso offset rompono l'una o l'altra cosa.
   */
  private fun assertSingleSettle(trace: List<Float>, what: String) {
    val shown = trace.joinToString { "%.1f".format(it) }
    val peak = trace.indices.maxBy { abs(trace[it]) }
    assertTrue("$what: il lancio ha aperto il bordo in cima ($shown)", trace[peak] > 0.5f)
    for (i in peak + 1 until trace.size) {
      assertTrue(
        "$what: dopo il picco il bordo non risale (fotogramma $i: ${trace[i - 1]} -> ${trace[i]}; $shown)",
        abs(trace[i]) <= abs(trace[i - 1]) + 0.5f,
      )
    }
    val rest = (peak until trace.size).firstOrNull { abs(trace[it]) < 0.5f }
    assertTrue("$what: il bordo arriva a riposo ($shown)", rest != null)
    for (i in rest!! until trace.size) {
      assertTrue("$what: arrivato a riposo ci resta (fotogramma $i: ${trace[i]}; $shown)", abs(trace[i]) < 0.5f)
    }
  }

  /** Trascina oltre il bordo, resta fermo un secondo col dito giu', riparte e lascia: i numeri di ogni fase. */
  private fun pullHoldResumeRelease(direction: Float, where: String) {
    compose.onNodeWithTag(ListTag).performTouchInput { down(center) }
    stepFrame()
    drag(direction * 320f, steps = 10)
    val pulled = edge.offsetPx
    assertTrue("$where: il dito ha aperto il bordo (offset $pulled)", pulled * direction > 0f)

    // Fermo un secondo, ben oltre i 160 ms del ritardo fisso: nessun evento di scorrimento arriva.
    advanceMillis(1_000)
    val held = edge.offsetPx
    assertEquals("$where: col dito fermo il bordo resta (aperto $pulled, dopo 1 s $held)", pulled, held, 0.5f)

    // Il dito riparte nella stessa direzione: l'offset continua da dov'era, senza ripartire da zero.
    drag(direction * 30f, steps = 3)
    val resumed = edge.offsetPx
    assertTrue(
      "$where: alla ripresa nessun salto (fermo $held, dopo la ripresa $resumed)",
      resumed * direction >= held * direction - 0.5f,
    )

    // Il rilascio chiude il bordo.
    compose.onNodeWithTag(ListTag).performTouchInput { up() }
    advanceMillis(1_200)
    assertEquals("$where: dopo il rilascio il bordo e' a riposo", 0f, edge.offsetPx, 0.5f)
  }

  @Test
  fun `FY-59 in cima il dito fermo per 1 s tiene il bordo, la ripresa continua e il rilascio lo chiude`() {
    showList()
    pullHoldResumeRelease(direction = 1f, where = "in cima")
  }

  @Test
  fun `FY-59 in fondo il dito fermo per 1 s tiene il bordo, la ripresa continua e il rilascio lo chiude`() {
    showList()
    scrollToEnd()
    pullHoldResumeRelease(direction = -1f, where = "in fondo")
  }

  @Test
  fun `FY-59 con ScrollByOffset e nessun dito il bordo in fondo rientra da solo come in MG-02`() {
    showList()
    scrollToEnd()
    val scrollByOffset = compose.onNodeWithTag(ListTag).fetchSemanticsNode().config[SemanticsActions.ScrollByOffset]
    // TalkBack e le prove: scorrimento oltre la fine senza un dito e senza lancio (nessun onPostFling).
    compose.runOnIdle { scope.launch { scrollByOffset(Offset(0f, 400f)) } }
    var peak = 0f
    repeat(30) {
      stepFrame()
      if (abs(edge.offsetPx) > abs(peak)) peak = edge.offsetPx
    }
    assertTrue("ScrollByOffset oltre la fine apre il bordo in fondo (picco $peak)", peak < 0f)

    advanceMillis(1_500)
    assertEquals("senza dito il bordo rientra da solo (picco $peak)", 0f, edge.offsetPx, 0.5f)
  }

  @Test
  fun `FY-59 un tocco senza trascinamento mentre il bordo rientra dal lancio non lo fa risaltare`() {
    assertSingleSettle(flingTopTrace(tap = true), "col tocco")
  }

  @Test
  fun `FY-59 senza tocco il bordo rientra dal lancio una volta sola e resta a riposo`() {
    assertSingleSettle(flingTopTrace(tap = false), "senza tocco")
  }

  @Test
  fun `FY-59 ACTION_CANCEL col dito giu' fa rientrare il bordo e non lascia il dito contato`() {
    showList()
    compose.onNodeWithTag(ListTag).performTouchInput { down(center) }
    stepFrame()
    drag(320f, steps = 10)
    val pulled = edge.offsetPx
    assertTrue("il dito ha aperto il bordo (offset $pulled)", pulled > 0f)
    compose.onNodeWithTag(ListTag).performTouchInput { cancel() }
    advanceMillis(1_500)
    assertEquals("dopo ACTION_CANCEL il bordo rientra (aperto $pulled)", 0f, edge.offsetPx, 0.5f)

    // Se il gesto annullato restasse contato come dito giu', ScrollByOffset non rientrerebbe piu'.
    val scrollByOffset = compose.onNodeWithTag(ListTag).fetchSemanticsNode().config[SemanticsActions.ScrollByOffset]
    compose.runOnIdle { scope.launch { scrollByOffset(Offset(0f, -400f)) } }
    var peak = 0f
    repeat(20) {
      stepFrame()
      if (edge.offsetPx > peak) peak = edge.offsetPx
    }
    assertTrue("ScrollByOffset oltre la cima apre il bordo (picco $peak)", peak > 0f)
    advanceMillis(1_500)
    assertEquals("dopo l'annullo ScrollByOffset rientra da solo (picco $peak)", 0f, edge.offsetPx, 0.5f)
  }

  @Test
  fun `FY-59 con due dita il primo si alza e il secondo fermo tiene il bordo fino al suo rilascio`() {
    showList()
    compose.onNodeWithTag(ListTag).performTouchInput { down(0, center) }
    stepFrame()
    drag(320f, steps = 10, pointer = 0)
    compose.onNodeWithTag(ListTag).performTouchInput { down(1, center + Offset(40f, 0f)) }
    stepFrame()
    compose.onNodeWithTag(ListTag).performTouchInput { up(0) }
    stepFrame()
    val pulled = edge.offsetPx
    assertTrue("le due dita tengono il bordo aperto (offset $pulled)", pulled > 0f)
    advanceMillis(1_000)
    assertEquals("il secondo dito fermo tiene il bordo (dopo 1 s ${edge.offsetPx})", pulled, edge.offsetPx, 0.5f)
    compose.onNodeWithTag(ListTag).performTouchInput { up(1) }
    advanceMillis(1_500)
    assertEquals("al rilascio dell'ultimo dito il bordo rientra", 0f, edge.offsetPx, 0.5f)
  }
}
