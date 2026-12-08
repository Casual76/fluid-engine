package dev.antigravity.fluidengine.ui.fluid

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36 · chiusura di M-34 (bordo elastico che lascia il resto alla pagina), MG-02 (il dito fermo tiene il bordo) ed
 * ENG-NEW-05 (nessun doppio margine in fondo dentro `FluidScreen`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36CloseOverscrollAndInsetTest {

  private fun idle(millis: Long, step: Long = 20L) {
    repeat((millis / step).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)) }
  }

  private fun change(id: Long, pressed: Boolean, previousPressed: Boolean = pressed) = PointerInputChange(
    id = PointerId(id),
    uptimeMillis = 0L,
    position = Offset.Zero,
    pressed = pressed,
    previousUptimeMillis = 0L,
    previousPosition = Offset.Zero,
    previousPressed = previousPressed,
    isInitiallyConsumed = false,
  )

  private fun event(vararg changes: PointerInputChange) = PointerEvent(changes.toList())

  /** Il bordo elastico di una FluidScreen con il pull-to-refresh, collegato al guardiano del dito come in produzione. */
  private fun refreshEdge(guard: FluidScreenPointerGuard, listScrolling: () -> Boolean): FluidEdgeOverscrollState =
    FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true }).apply {
      updateViewport(2_400f)
      refreshTriggerPx = 80f
      refreshHoldPx = 64f
      onRefresh = {}
      isScrollInProgress = guard.scrollInProgress(listScrolling)
    }

  // M-34 (3) ------------------------------------------------------------------------------------------------------------

  @Test
  fun `M-34 con la rivendicazione il bordo in fondo non prende il resto, quello in cima si`() {
    val edge = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    edge.updateViewport(2_000f)
    edge.nestedChildClaimsForward = true

    val forward = edge.onPostScroll(Offset.Zero, Offset(0f, -120f), NestedScrollSource.UserInput)
    assertEquals("il resto in avanti torna al figlio", Offset.Zero, forward)
    assertEquals("il bordo in fondo resta fermo", 0f, edge.offsetPx, 0f)

    val pull = edge.onPostScroll(Offset.Zero, Offset(0f, 120f), NestedScrollSource.UserInput)
    assertEquals("il bordo in cima (pull-to-refresh) prende tutto come sempre", Offset(0f, 120f), pull)
    assertTrue(edge.offsetPx > 0f)
  }

  @Test
  fun `M-34 senza rivendicazione il bordo in fondo prende il resto come prima`() {
    val edge = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    edge.updateViewport(2_000f)
    assertFalse("di serie nessuno rivendica", edge.nestedChildClaimsForward)

    val forward = edge.onPostScroll(Offset.Zero, Offset(0f, -120f), NestedScrollSource.UserInput)
    assertEquals(Offset(0f, -120f), forward)
    assertTrue(edge.offsetPx < 0f)
  }

  // MG-02 ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `MG-02 il guardiano e' giu' finche' almeno un dito e' premuto`() {
    val guard = FluidScreenPointerGuard()
    assertFalse(guard.pressed)
    guard.observe(event(change(1, pressed = true, previousPressed = false)))
    assertTrue(guard.pressed)
    // Un secondo dito si alza, il primo resta giu'.
    guard.observe(event(change(1, pressed = true), change(2, pressed = false, previousPressed = true)))
    assertTrue(guard.pressed)
    guard.observe(event(change(1, pressed = false, previousPressed = true)))
    assertFalse(guard.pressed)
    guard.observe(event(change(3, pressed = true, previousPressed = false)))
    guard.reset()
    assertFalse("il modificatore che se ne va non lascia un dito giu'", guard.pressed)
  }

  @Test
  fun `MG-02 fluidScreenScrollActive vale la lista che scorre o il dito giu'`() {
    assertFalse(fluidScreenScrollActive(listScrolling = false, pointerPressed = false))
    assertTrue(fluidScreenScrollActive(listScrolling = true, pointerPressed = false))
    assertTrue(fluidScreenScrollActive(listScrolling = false, pointerPressed = true))
    assertTrue(fluidScreenScrollActive(listScrolling = true, pointerPressed = true))
  }

  @Test
  fun `MG-02 il pull-to-refresh tenuto col dito fermo oltre 1,2 s non rientra, e rientra al rilascio`() {
    val guard = FluidScreenPointerGuard()
    // Il dito tira (sopra una WebView la lista non e' in un suo gesto: non scorre) e poi si ferma.
    val edge = refreshEdge(guard) { false }
    guard.observe(event(change(1, pressed = true, previousPressed = false)))
    edge.onPostScroll(Offset.Zero, Offset(0f, 300f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    assertTrue("oltre la soglia del refresh", pulled >= edge.refreshTriggerPx)

    // Fermo ben oltre i 1,2 s del vecchio ritardo fisso: nessun evento di scorrimento, il bordo resta.
    idle(2_000)
    assertEquals("il dito fermo tiene il bordo", pulled, edge.offsetPx, 0f)

    // Il dito si alza senza fling (nessun onPostFling): il bordo torna a riposo.
    guard.observe(event(change(1, pressed = false, previousPressed = true)))
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  @Test
  fun `MG-02 scorrimento senza fling e senza dito rientra appena la lista si ferma`() {
    val guard = FluidScreenPointerGuard()
    var listScrolling = true
    // ScrollByOffset, TalkBack, rotella del mouse: la lista scorre (isScrollInProgress), nessun dito.
    val edge = refreshEdge(guard) { listScrolling }
    edge.onPostScroll(Offset(0f, -600f), Offset(0f, -200f), NestedScrollSource.UserInput)
    val pulled = edge.offsetPx
    assertTrue(pulled < 0f)

    idle(300)
    assertEquals("finche' la lista scorre il bordo aspetta", pulled, edge.offsetPx, 0f)

    listScrolling = false
    // Ben prima dei 160 ms + rientro del vecchio percorso a tempo fisso non serve aspettare: si chiude e basta.
    idle(1_000)
    assertEquals(0f, edge.offsetPx, 0.01f)
  }

  // ENG-NEW-05 ----------------------------------------------------------------------------------------------------------

  @Test
  fun `ENG-NEW-05 dentro la lista di FluidScreen la barra di navigazione non si conta due volte`() {
    assertEquals(
      "coperta dal contentPadding del contenitore: nessun margine in piu'",
      0,
      fluidWebSafeBottomInsetPx(
        internalScroll = true,
        navigationBarBottomPx = 72,
        consumedBottomPx = 0,
        viewportHeightPx = 1_200,
        containerCoversBottom = true,
      ),
    )
    assertEquals(
      "fuori da FluidScreen resta il margine di prima",
      72,
      fluidWebSafeBottomInsetPx(
        internalScroll = true,
        navigationBarBottomPx = 72,
        consumedBottomPx = 0,
        viewportHeightPx = 1_200,
        containerCoversBottom = false,
      ),
    )
  }
}
