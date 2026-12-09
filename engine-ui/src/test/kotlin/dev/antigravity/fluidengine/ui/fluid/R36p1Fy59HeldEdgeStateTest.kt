package dev.antigravity.fluidengine.ui.fluid

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36.1 · FY-59 · Il rientro a tempo del bordo elastico (quello senza `isScrollInProgress`, fuori da `FluidScreen`) e il
 * dito che `fluidOverscrollEdge` gli segnala con `pointerHeld`. La prova col dito vero su una `LazyColumn` sta nel modulo
 * `sample` (`R36p1Fy59EdgeHeldFingerTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36p1Fy59HeldEdgeStateTest {

  private fun idle(millis: Long, step: Long = 20L) {
    repeat((millis / step).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)) }
  }

  /** Il bordo di `rememberFluidEdgeOverscroll`: nessun `isScrollInProgress`, vale il rientro a tempo. */
  private fun standaloneEdge(): FluidEdgeOverscrollState =
    FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true }).apply { updateViewport(2_000f) }

  @Test
  fun `FY-59 col dito fermo il bordo resta oltre i 160 ms e dopo il rilascio rientra con la quiete solita`() {
    val edge = standaloneEdge()
    edge.pointerHeld(true)
    edge.onPostScroll(Offset.Zero, Offset(0f, -240f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    assertTrue(pulled < 0f)

    idle(1_000)
    assertEquals("il dito fermo tiene il bordo", pulled, edge.offsetPx, 0f)

    edge.pointerHeld(false)
    idle(100)
    assertEquals("la quiete di 160 ms comincia dal rilascio", pulled, edge.offsetPx, 0f)
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  @Test
  fun `FY-59 la ripresa dopo la sosta continua dall'offset tenuto, senza ripartire da zero`() {
    val edge = standaloneEdge()
    edge.pointerHeld(true)
    edge.onPostScroll(Offset.Zero, Offset(0f, 200f), NestedScrollSource.UserInput)
    val held = edge.offsetPx
    idle(1_000)
    edge.onPostScroll(Offset.Zero, Offset(0f, 20f), NestedScrollSource.UserInput)
    assertTrue("la gomma riparte da $held, non da zero (ora ${edge.offsetPx})", edge.offsetPx > held)
  }

  @Test
  fun `FY-59 il tiro per aggiornare tenuto oltre 1,2 s resta armato e il lancio al rilascio se lo prende`() = runTest {
    val edge = standaloneEdge().apply {
      refreshTriggerPx = 80f
      refreshHoldPx = 64f
      onRefresh = {}
    }
    edge.pointerHeld(true)
    edge.onPostScroll(Offset.Zero, Offset(0f, 300f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    assertTrue(pulled >= edge.refreshTriggerPx)

    idle(2_000)
    assertEquals("oltre il vecchio ritardo di 1,2 s il tiro resta", pulled, edge.offsetPx, 0f)

    // Il rilascio arriva prima del lancio (passo Initial): il rientro che arma lo annulla subito `onPreFling`.
    edge.pointerHeld(false)
    edge.onPreFling(Velocity.Zero)
    idle(2_000)
    assertEquals("il lancio decide il resto (onPostFling): nessun rientro orfano", pulled, edge.offsetPx, 0f)
  }

  @Test
  fun `FY-59 un dito che arriva durante la quiete ferma il rientro finche' resta giu'`() {
    val edge = standaloneEdge()
    // ScrollByOffset: niente dito, niente lancio.
    edge.onPostScroll(Offset.Zero, Offset(0f, -240f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    idle(100)
    edge.pointerHeld(true)
    idle(1_000)
    assertEquals("il dito appoggiato prima dello scadere tiene il bordo", pulled, edge.offsetPx, 0f)
    edge.pointerHeld(false)
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  @Test
  fun `FY-59 due contenitori sullo stesso bordo contano ognuno il suo dito`() {
    val edge = standaloneEdge()
    edge.pointerHeld(false) // un rilascio in piu' non porta il conto sotto zero
    edge.pointerHeld(true)
    edge.pointerHeld(true)
    edge.onPostScroll(Offset.Zero, Offset(0f, -240f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    edge.pointerHeld(false)
    idle(1_000)
    assertEquals("l'altro dito e' ancora giu'", pulled, edge.offsetPx, 0f)
    edge.pointerHeld(false)
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  @Test
  fun `FY-59 senza dito il rientro a tempo di MG-02 resta quello della R36`() {
    val edge = standaloneEdge()
    edge.onPostScroll(Offset.Zero, Offset(0f, -240f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    idle(100)
    assertEquals("prima dei 160 ms il bordo e' ancora fuori", pulled, edge.offsetPx, 0f)
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  @Test
  fun `FY-59 un tocco senza trascinamento dopo il lancio non arma un secondo rientro`() = runTest {
    val edge = standaloneEdge()
    edge.pointerHeld(true)
    edge.onPostScroll(Offset.Zero, Offset(0f, 240f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    assertTrue(pulled > 0f)
    // Il rilascio col lancio: il rientro lo prende `onPostFling` (`settleTo`), che qui non facciamo girare.
    edge.pointerHeld(false)
    edge.onPreFling(Velocity.Zero)

    // Un tocco fermo mentre il lancio rientra: nessun onPreFling dopo, e nessun rientro a tempo da riarmare.
    edge.pointerHeld(true)
    edge.pointerHeld(false)
    idle(1_000)
    assertEquals("il rientro resta del lancio: il tocco non ne arma un secondo", pulled, edge.offsetPx, 0f)
  }
}
