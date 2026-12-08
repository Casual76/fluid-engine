package dev.antigravity.fluidengine.ui.fluid

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * R36 · chiusura di M-34: lo scroll annidato della pagina di [FluidWebContent] arriva davvero alla lista di `FluidScreen`.
 *
 * - (1) la radice Android ([fluidWebContainer]) abilita lo scroll annidato: `AndroidViewHolder` risponde con il valore
 *   della radice e, con false, scarta pre-scroll, post-scroll e fling (qui un genitore che lo imita);
 * - (2) in fondo alla lista il bordo elastico non inghiotte il resto finche' la pagina ha strada sotto;
 * - (4) dopo che il genitore ha preso una parte del gesto, ogni evento (MOVE anche fermo, UP, CANCEL) arriva alla pagina
 *   spostato dello scarto accumulato, mai nelle coordinate grezze a meta' gesto;
 * - la lista che sposta la vista fra un evento e l'altro (come fa Compose, dopo il layout) non dimezza lo scorrimento e
 *   non fa vedere alla pagina un dito che torna indietro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36CloseWebNestedScrollTest {

  /** La pagina con scorrimento interno controllato dal test, e ogni evento che raggiungerebbe WebView. */
  private class ProbeWeb(context: Context) : ClosedWebView(context, darkening = false) {
    var canDown = false
    var canUp = false
    val delivered = mutableListOf<Pair<Int, Float>>()

    init {
      internalScroll = true
    }

    override fun canScrollVertically(direction: Int): Boolean = if (direction > 0) canDown else canUp

    override fun deliverToWeb(event: MotionEvent): Boolean {
      delivered += event.actionMasked to event.y
      return true
    }
  }

  /**
   * Imita `AndroidViewHolder` di Compose 1.10.5: accetta lo scroll verticale, ma pre-scroll, post-scroll e fling passano
   * solo se la **radice** della vista ospitata (il primo figlio) ha `isNestedScrollingEnabled`.
   */
  private class HolderMimic(
    context: Context,
    var preTakePx: Int = 0,
    var postTakePx: Int = 0,
  ) : FrameLayout(context), NestedScrollingParent3 {
    val pre = mutableListOf<Int>()
    val post = mutableListOf<Int>()
    var preFlings = 0
    var flings = 0

    private fun rootEnabled(): Boolean = getChildAt(0)?.isNestedScrollingEnabled == true

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
      (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

    override fun onStopNestedScroll(target: View, type: Int) = Unit

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
      if (!rootEnabled()) return
      pre += dy
      val take = if (dy > 0) minOf(dy, preTakePx) else 0
      preTakePx -= take
      consumed[1] += take
    }

    override fun onNestedScroll(
      target: View,
      dxConsumed: Int,
      dyConsumed: Int,
      dxUnconsumed: Int,
      dyUnconsumed: Int,
      type: Int,
      consumed: IntArray,
    ) {
      if (!rootEnabled()) return
      post += dyUnconsumed
      val take = if (dyUnconsumed > 0) minOf(dyUnconsumed, postTakePx) else 0
      postTakePx -= take
      consumed[1] += take
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int, type: Int) =
      onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean {
      if (!rootEnabled()) return false
      preFlings++
      return false
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean {
      if (!rootEnabled()) return false
      flings++
      return false
    }
  }

  /**
   * La lista di `FluidScreen` arrivata in fondo: non consuma niente, e il resto del post-scroll va al bordo elastico vero
   * ([FluidEdgeOverscrollState.onPostScroll]), con la conversione di segno di `AndroidViewHolder`.
   */
  private class ListAtEnd(context: Context, val edge: FluidEdgeOverscrollState) : FrameLayout(context), NestedScrollingParent3 {
    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
      (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

    override fun onStopNestedScroll(target: View, type: Int) = Unit

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) = Unit

    override fun onNestedScroll(
      target: View,
      dxConsumed: Int,
      dyConsumed: Int,
      dxUnconsumed: Int,
      dyUnconsumed: Int,
      type: Int,
      consumed: IntArray,
    ) {
      val eaten = edge.onPostScroll(
        consumed = Offset(0f, -dyConsumed.toFloat()),
        available = Offset(0f, -dyUnconsumed.toFloat()),
        source = NestedScrollSource.UserInput,
      )
      consumed[1] += (-eaten.y).roundToInt()
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int, type: Int) =
      onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false
  }

  /**
   * Un genitore che scorre come la `LazyColumn` di Compose: consuma tutto in post-scroll, non sposta la vista durante la
   * consegna (`offsetInWindow` resta zero) e la sposta solo al layout dopo, prima dell'evento seguente.
   */
  private class DeferredList(context: Context) : FrameLayout(context), NestedScrollingParent3 {
    var consumedTotal = 0
    var pendingMove = 0

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
      (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

    override fun onStopNestedScroll(target: View, type: Int) = Unit

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) = Unit

    override fun onNestedScroll(
      target: View,
      dxConsumed: Int,
      dyConsumed: Int,
      dxUnconsumed: Int,
      dyUnconsumed: Int,
      type: Int,
      consumed: IntArray,
    ) {
      consumedTotal += dyUnconsumed
      pendingMove += dyUnconsumed
      consumed[1] += dyUnconsumed
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int, type: Int) =
      onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false
  }

  private val context: Context get() = RuntimeEnvironment.getApplication()

  private fun FrameLayout.settle(width: Int = 400, height: Int = 800) {
    measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
    )
    layout(0, 0, width, height)
  }

  private fun FrameLayout.host(web: ProbeWeb): ProbeWeb {
    addView(web, FrameLayout.LayoutParams(400, 800))
    settle()
    return web
  }

  /** Un gesto verticale con passi di 16 ms; ogni evento viene riciclato. */
  private fun ProbeWeb.gesture(vararg steps: Pair<Int, Float>, x: Float = 200f) {
    val downTime = SystemClock.uptimeMillis()
    steps.forEachIndexed { index, (action, y) ->
      val event = MotionEvent.obtain(downTime, downTime + 16L * index, action, x, y, 0)
      try {
        onTouchEvent(event)
      } finally {
        event.recycle()
      }
    }
  }

  @Test
  fun `M-34 la radice di FluidWebContent abilita lo scroll annidato`() {
    val container = fluidWebContainer(context)
    assertTrue("AndroidViewHolder legge isNestedScrollingEnabled dalla radice", container.isNestedScrollingEnabled)
    assertTrue("il ritaglio del margine in fondo resta", container.clipToPadding)
    assertFalse("controprova: un FrameLayout nasce senza scroll annidato", FrameLayout(context).isNestedScrollingEnabled)
  }

  @Test
  fun `M-34 attraverso la radice il genitore riceve pre-scroll, post-scroll e fling`() {
    val holder = HolderMimic(context, preTakePx = 40)
    val container = fluidWebContainer(context)
    holder.addView(container, FrameLayout.LayoutParams(400, 800))
    val web = ProbeWeb(context)
    container.addView(web, FrameLayout.LayoutParams(400, 800))
    holder.settle()

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_MOVE to 380f,
      MotionEvent.ACTION_UP to 380f,
    )

    assertTrue("pre-scroll consegnato", holder.pre.any { it > 0 })
    assertTrue("post-scroll consegnato", holder.post.any { it > 0 })
    assertEquals("pre-fling consegnato", 1, holder.preFlings)
    assertEquals("fling consegnato", 1, holder.flings)
  }

  @Test
  fun `M-34 controprova con la radice di prima il genitore non riceve niente`() {
    val holder = HolderMimic(context, preTakePx = 40)
    val container = FrameLayout(context)
    holder.addView(container, FrameLayout.LayoutParams(400, 800))
    val web = ProbeWeb(context)
    container.addView(web, FrameLayout.LayoutParams(400, 800))
    holder.settle()

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_MOVE to 380f,
      MotionEvent.ACTION_UP to 380f,
    )

    assertTrue(holder.pre.isEmpty() && holder.post.isEmpty())
    assertEquals(0, holder.preFlings + holder.flings)
  }

  @Test
  fun `M-34 in fondo alla lista la pagina che ha strada si tiene il resto e il bordo resta fermo`() {
    val edge = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    edge.updateViewport(2_000f)
    val list = ListAtEnd(context, edge)
    val web = list.host(ProbeWeb(context)).apply { canDown = true }
    val claims = mutableListOf<Boolean>()
    // Lo stesso gancio che mette FluidWebContent, piu' il registro delle chiamate.
    web.nestedForwardClaim = { claim -> claims += claim; edge.nestedChildClaimsForward = claim }

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_MOVE to 380f,
    )

    assertEquals("il bordo elastico non ha preso niente", 0f, edge.offsetPx, 0f)
    assertFalse("la rivendicazione dura solo la consegna", edge.nestedChildClaimsForward)
    assertEquals(listOf(true, false, true, false), claims)
    // Niente preso dal genitore: la pagina vede il dito dov'e', e scorre lei.
    assertEquals(listOf(MotionEvent.ACTION_DOWN to 500f, MotionEvent.ACTION_MOVE to 440f, MotionEvent.ACTION_MOVE to 380f), web.delivered)
  }

  @Test
  fun `M-34 controprova in fondo alla pagina il resto va al bordo elastico`() {
    val edge = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    edge.updateViewport(2_000f)
    val list = ListAtEnd(context, edge)
    val web = list.host(ProbeWeb(context)).apply {
      canDown = false
      nestedForwardClaim = { edge.nestedChildClaimsForward = it }
    }

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
    )

    assertTrue("senza strada nella pagina il bordo in fondo si apre", edge.offsetPx < 0f)
    // Il genitore ha preso tutto: la pagina vede il dito fermo.
    assertEquals(MotionEvent.ACTION_MOVE to 500f, web.delivered.last())
  }

  @Test
  fun `M-34 dopo la presa del genitore ogni evento arriva spostato, MOVE fermo e UP compresi`() {
    val holder = HolderMimic(context, postTakePx = 50)
    val web = holder.host(ProbeWeb(context)).apply { canDown = true }

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      // dy 60: il genitore ne prende 50, la pagina 10.
      MotionEvent.ACTION_MOVE to 440f,
      // dy 0: nessuna consegna annidata, ma lo stesso scarto.
      MotionEvent.ACTION_MOVE to 440f,
      // dy 20: il genitore non prende piu' niente.
      MotionEvent.ACTION_MOVE to 420f,
      MotionEvent.ACTION_UP to 420f,
    )

    assertEquals(
      listOf(
        MotionEvent.ACTION_DOWN to 500f,
        MotionEvent.ACTION_MOVE to 490f,
        MotionEvent.ACTION_MOVE to 490f,
        MotionEvent.ACTION_MOVE to 470f,
        MotionEvent.ACTION_UP to 470f,
      ),
      web.delivered,
    )
  }

  @Test
  fun `M-34 gesto tutto del genitore si chiude con CANCEL spostato`() {
    val holder = HolderMimic(context, postTakePx = 1_000)
    val web = holder.host(ProbeWeb(context)).apply { canDown = false }

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_UP to 440f,
    )

    assertEquals(
      listOf(
        MotionEvent.ACTION_DOWN to 500f,
        MotionEvent.ACTION_MOVE to 500f,
        MotionEvent.ACTION_MOVE to 500f,
        // UP diventa CANCEL (nessun clic dopo uno scorrimento del genitore), nelle stesse coordinate spostate.
        MotionEvent.ACTION_CANCEL to 500f,
      ),
      web.delivered,
    )
  }

  @Test
  fun `M-34 CANCEL del sistema arriva spostato`() {
    val holder = HolderMimic(context, postTakePx = 30)
    val web = holder.host(ProbeWeb(context)).apply { canDown = true }

    web.gesture(
      MotionEvent.ACTION_DOWN to 500f,
      MotionEvent.ACTION_MOVE to 440f,
      MotionEvent.ACTION_CANCEL to 430f,
    )

    assertEquals(MotionEvent.ACTION_CANCEL to 460f, web.delivered.last())
  }

  @Test
  fun `M-34 la lista che sposta la vista dopo il layout segue il dito uno a uno e la pagina vede il dito fermo`() {
    val list = DeferredList(context)
    val web = list.host(ProbeWeb(context)).apply { canDown = true }
    val downTime = SystemClock.uptimeMillis()
    // Dove sta la vista sullo schermo: la lista la porta su, ma solo al layout che segue la consegna.
    var top = 100f
    var rawY = 600f
    fun send(action: Int, index: Int) {
      val event = MotionEvent.obtain(downTime, downTime + 16L * index, action, 200f, rawY, 0)
      try {
        event.offsetLocation(0f, -top)
        assertEquals("rawY resta quella dello schermo", rawY, event.rawY, 0f)
        web.onTouchEvent(event)
      } finally {
        event.recycle()
      }
      top -= list.pendingMove
      list.pendingMove = 0
    }

    send(MotionEvent.ACTION_DOWN, 0)
    repeat(4) { step ->
      rawY -= 30f
      send(MotionEvent.ACTION_MOVE, step + 1)
    }

    assertEquals("la lista scorre quanto il dito, non la meta'", 120, list.consumedTotal)
    assertEquals("la pagina vede sempre il dito dove si e' posato", List(5) { 500f }, web.delivered.map { it.second })
  }

  @Test
  fun `M-34 fluidWebClaimsForward solo in avanti e con strada nella pagina`() {
    assertTrue(fluidWebClaimsForward(postDy = 12, canScrollDown = true))
    assertFalse(fluidWebClaimsForward(postDy = 12, canScrollDown = false))
    assertFalse(fluidWebClaimsForward(postDy = -12, canScrollDown = true))
    assertFalse(fluidWebClaimsForward(postDy = 0, canScrollDown = true))
  }
}
