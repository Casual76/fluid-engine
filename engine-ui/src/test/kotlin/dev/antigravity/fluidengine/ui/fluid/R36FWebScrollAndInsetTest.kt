package dev.antigravity.fluidengine.ui.fluid

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R36-F (M-34 + ENG-NEW-05) · Test TDD per ClosedWebView nested-scroll interop e inset inferiore sicuro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36FWebScrollAndInsetTest {

  private class RecordingNestedParent(
    context: Context,
    var preScrollHeaderPx: Int = 0,
    var postScrollHeaderPx: Int = 0,
  ) : FrameLayout(context), NestedScrollingParent3 {
    val preScrollDeltas = mutableListOf<Int>()
    val postScrollUnconsumed = mutableListOf<Int>()
    var preFlingCalls = 0
    var postFlingCalls = 0
    var disallowInterceptCalls = 0

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
      if (disallowIntercept) disallowInterceptCalls++
      super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
      (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

    override fun onStopNestedScroll(target: View, type: Int) = Unit

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
      preScrollDeltas += dy
      if (dy > 0 && preScrollHeaderPx > 0) {
        val take = minOf(dy, preScrollHeaderPx)
        preScrollHeaderPx -= take
        consumed[1] += take
      }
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
      postScrollUnconsumed += dyUnconsumed
      if (dyUnconsumed > 0 && postScrollHeaderPx > 0) {
        val take = minOf(dyUnconsumed, postScrollHeaderPx)
        postScrollHeaderPx -= take
        consumed[1] += take
      }
    }

    override fun onNestedScroll(
      target: View,
      dxConsumed: Int,
      dyConsumed: Int,
      dxUnconsumed: Int,
      dyUnconsumed: Int,
      type: Int,
    ) {
      postScrollUnconsumed += dyUnconsumed
    }

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean {
      preFlingCalls++
      return false
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean {
      postFlingCalls++
      return false
    }
  }

  private fun attachWebView(parent: RecordingNestedParent): ClosedWebView {
    val web = ClosedWebView(parent.context, darkening = false).apply {
      internalScroll = true
    }
    parent.addView(web, FrameLayout.LayoutParams(400, 800))
    parent.measure(
      View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
    )
    parent.layout(0, 0, 400, 800)
    return web
  }

  @Test
  fun `M-34 ClosedWebView implementa NestedScrollingChild3 e invia pre-scroll al genitore`() {
    val context = RuntimeEnvironment.getApplication()
    val parent = RecordingNestedParent(context, preScrollHeaderPx = 200)
    val web = attachWebView(parent)

    assertTrue(
      "ClosedWebView deve implementare NestedScrollingChild3",
      NestedScrollingChild3::class.java.isAssignableFrom(ClosedWebView::class.java),
    )

    val downTime = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 200f, 500f, 0)
    val move1 = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 200f, 440f, 0)
    val move2 = MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_MOVE, 200f, 380f, 0)
    val up = MotionEvent.obtain(downTime, downTime + 48, MotionEvent.ACTION_UP, 200f, 380f, 0)
    try {
      web.onTouchEvent(down)
      web.onTouchEvent(move1)
      web.onTouchEvent(move2)
      web.onTouchEvent(up)
    } finally {
      down.recycle()
      move1.recycle()
      move2.recycle()
      up.recycle()
    }

    assertTrue("ClosedWebView deve inviare dispatchNestedPreScroll al genitore", parent.preScrollDeltas.any { it > 0 })
    assertTrue("Il genitore deve poter compattare l'intestazione prima della WebView", parent.preScrollHeaderPx < 200)
    assertTrue("Al rilascio deve notificare il fling al genitore Compose", parent.preFlingCalls > 0 && parent.postFlingCalls > 0)
  }

  @Test
  fun `M-34 genitore Compose LazyColumn che consuma in post-scroll compatta header prima della WebView`() {
    val context = RuntimeEnvironment.getApplication()
    // Simula LazyColumn di FluidScreen: non consuma in onNestedPreScroll, consuma in onNestedScroll.
    val parent = RecordingNestedParent(context, preScrollHeaderPx = 0, postScrollHeaderPx = 100)
    val web = attachWebView(parent)

    val downTime = SystemClock.uptimeMillis()
    val events = listOf(
      MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 200f, 500f, 0),
      MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 200f, 440f, 0),
      MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_MOVE, 200f, 340f, 0),
      MotionEvent.obtain(downTime, downTime + 48, MotionEvent.ACTION_UP, 200f, 340f, 0),
    )
    try {
      events.forEach { web.onTouchEvent(it) }
    } finally {
      events.forEach { it.recycle() }
    }

    assertEquals("L'intestazione del LazyColumn deve compattarsi completamente prima che la WebView scorra", 0, parent.postScrollHeaderPx)
    assertTrue("Deve consegnare il delta residuo al post-scroll del genitore", parent.postScrollUnconsumed.any { it > 0 })
  }

  @Test
  fun `M-34 fluidWebNestedScrollStep cede prima al genitore in discesa e svuota scrollY in salita`() {
    // Discesa (remainingDy > 0): cede l'intero delta al post-scroll del genitore (LazyColumn) prima della WebView.
    val down = fluidWebNestedScrollStep(
      remainingDy = 60,
      canScrollDown = true,
      canScrollUp = false,
      webScrollY = 0,
    )
    assertEquals(0, down.webConsumedBeforePostY)
    assertEquals(60, down.dispatchPostUnconsumedY)

    // Salita (remainingDy < 0) con WebView scorsa a 40 px: prima la WebView torna a 0 (-40), poi cede -60 al genitore.
    val up = fluidWebNestedScrollStep(
      remainingDy = -100,
      canScrollDown = true,
      canScrollUp = true,
      webScrollY = 40,
    )
    assertEquals(-40, up.webConsumedBeforePostY)
    assertEquals(-60, up.dispatchPostUnconsumedY)

    // Salita gia' in cima (scrollY == 0): cede tutto al genitore per riaprire header e pull-to-refresh.
    val upAtTop = fluidWebNestedScrollStep(
      remainingDy = -80,
      canScrollDown = true,
      canScrollUp = false,
      webScrollY = 0,
    )
    assertEquals(0, upAtTop.webConsumedBeforePostY)
    assertEquals(-80, upAtTop.dispatchPostUnconsumedY)

    // Fling ownership: se solo il genitore ha scorso, o fling in salita con WebView in cima, il genitore possiede il fling.
    assertTrue(fluidWebParentOwnsFling(velocityY = 1200f, parentScrolledInGesture = true, webScrolledInGesture = false, webScrollY = 0))
    assertTrue(fluidWebParentOwnsFling(velocityY = -900f, parentScrolledInGesture = false, webScrolledInGesture = true, webScrollY = 0))
    assertEquals(
      false,
      fluidWebParentOwnsFling(velocityY = 1200f, parentScrolledInGesture = true, webScrolledInGesture = true, webScrollY = 120),
    )
  }

  @Test
  fun `ENG-NEW-05 fluidWebSafeBottomInsetPx riserva la barra gestuale solo in scorrimento interno non consumato`() {
    assertEquals(
      "senza scorrimento interno nessun padding extra",
      0,
      fluidWebSafeBottomInsetPx(internalScroll = false, navigationBarBottomPx = 72, consumedBottomPx = 0, viewportHeightPx = 1200),
    )
    assertEquals(
      "in scorrimento interno senza consumo antenato riserva tutta la nav bar",
      72,
      fluidWebSafeBottomInsetPx(internalScroll = true, navigationBarBottomPx = 72, consumedBottomPx = 0, viewportHeightPx = 1200),
    )
    assertEquals(
      "sottrae quanto gia' consumato da un antenato (es. Scaffold / FluidScreen)",
      24,
      fluidWebSafeBottomInsetPx(internalScroll = true, navigationBarBottomPx = 72, consumedBottomPx = 48, viewportHeightPx = 1200),
    )
    assertEquals(
      "non va mai sotto zero se l'antenato ha consumato oltre la nav bar",
      0,
      fluidWebSafeBottomInsetPx(internalScroll = true, navigationBarBottomPx = 72, consumedBottomPx = 120, viewportHeightPx = 1200),
    )
    assertEquals(
      "su viewport piccolissima lascia sempre almeno 1 px utile alla WebView",
      19,
      fluidWebSafeBottomInsetPx(internalScroll = true, navigationBarBottomPx = 72, consumedBottomPx = 0, viewportHeightPx = 20),
    )
  }
}
