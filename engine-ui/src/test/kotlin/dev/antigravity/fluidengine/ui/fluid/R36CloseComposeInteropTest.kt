package dev.antigravity.fluidengine.ui.fluid

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.viewinterop.AndroidView
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36 · le stesse chiusure di M-34 e MG-02 dentro una composizione vera, con l'`AndroidViewHolder` di Compose e la sua
 * consegna dei tocchi (non un'imitazione):
 * - la radice di [fluidWebContainer] fa passare lo scroll annidato della pagina alla catena Compose (controprova: un
 *   `FrameLayout` qualsiasi lo fa scartare). Il fling no: AndroidViewHolder lo inoltra con coroutine sul dispatcher della
 *   composizione, che Robolectric senza compose ui-test non fa girare; lo prova l'imitazione in R36CloseWebNestedScrollTest;
 * - [fluidScreenPointerGuard] vede il dito posato su una `AndroidView` che il tocco lo prende per se', senza toglierglielo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36CloseComposeInteropTest {

  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity: ComponentActivity get() = controller.get()

  @After
  fun tearDown() {
    controller.pause().stop().destroy()
  }

  private fun frames(count: Int = 6) = repeat(count) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

  private class Recorder : NestedScrollConnection {
    val pre = mutableListOf<Float>()
    val post = mutableListOf<Float>()

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
      pre += available.y
      return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
      post += available.y
      return Offset.Zero
    }
  }

  /** Una pagina che ha strada (il genitore non prende niente) e che quindi chiude il gesto con un fling. */
  private class ScrollingWeb(context: Context) : ClosedWebView(context, darkening = false) {
    var flingsSent = 0

    init {
      internalScroll = true
    }

    override fun dispatchNestedFling(velocityX: Float, velocityY: Float, consumed: Boolean): Boolean {
      flingsSent++
      return super.dispatchNestedFling(velocityX, velocityY, consumed)
    }

    override fun canScrollVertically(direction: Int): Boolean = true

    override fun deliverToWeb(event: MotionEvent): Boolean = true
  }

  private fun composeWeb(recorder: Recorder, root: (Context) -> FrameLayout): ScrollingWeb {
    var web: ScrollingWeb? = null
    activity.setContent {
      Box(Modifier.fillMaxSize().nestedScroll(recorder)) {
        AndroidView(
          factory = { context ->
            root(context).also { container ->
              val page = ScrollingWeb(context)
              web = page
              container.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
    frames()
    return checkNotNull(web) { "la AndroidView non e' stata creata" }
  }

  private fun ScrollingWeb.swipeUp() {
    val downTime = SystemClock.uptimeMillis()
    listOf(
      MotionEvent.ACTION_DOWN to 600f,
      MotionEvent.ACTION_MOVE to 540f,
      MotionEvent.ACTION_MOVE to 480f,
      MotionEvent.ACTION_UP to 480f,
    ).forEachIndexed { index, (action, y) ->
      val event = MotionEvent.obtain(downTime, downTime + 16L * index, action, 200f, y, 0)
      try {
        onTouchEvent(event)
      } finally {
        event.recycle()
      }
    }
    frames()
  }

  @Test
  fun `M-34 con fluidWebContainer AndroidViewHolder consegna pre-scroll e post-scroll a Compose`() {
    val recorder = Recorder()
    val web = composeWeb(recorder, ::fluidWebContainer)
    web.swipeUp()

    assertTrue("pre-scroll arrivato a Compose (il dito sale: y negativa)", recorder.pre.isNotEmpty() && recorder.pre.all { it < 0f })
    assertTrue("post-scroll arrivato a Compose", recorder.post.isNotEmpty())
    // Il fling AndroidViewHolder lo inoltra con coroutine sul dispatcher della composizione, che qui (Robolectric senza
    // compose ui-test) non gira: si prova che la pagina lo manda, e il cancello `isNestedScrollingEnabled` che lo lascia
    // passare e' lo stesso di pre-scroll e post-scroll (vedi HolderMimic in R36CloseWebNestedScrollTest).
    assertEquals("la pagina ha mandato il fling", 1, web.flingsSent)
  }

  @Test
  fun `M-34 controprova con un FrameLayout di serie AndroidViewHolder scarta tutto`() {
    val recorder = Recorder()
    val web = composeWeb(recorder) { context -> FrameLayout(context) }
    web.swipeUp()

    assertEquals("la pagina il fling lo manda lo stesso", 1, web.flingsSent)
    assertTrue(recorder.pre.isEmpty())
    assertTrue(recorder.post.isEmpty())
  }

  @Test
  fun `MG-02 il guardiano vede il dito su una AndroidView che prende il tocco, senza toglierglielo`() {
    val guard = FluidScreenPointerGuard()
    val seen = mutableListOf<Int>()
    activity.setContent {
      Box(Modifier.fillMaxSize().fluidScreenPointerGuard(guard)) {
        AndroidView(
          factory = { context ->
            object : View(context) {
              override fun onTouchEvent(event: MotionEvent): Boolean {
                seen += event.actionMasked
                return true
              }
            }
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
    frames()
    val window = activity.window.decorView
    val downTime = SystemClock.uptimeMillis()
    fun send(action: Int, at: Long, y: Float) {
      val event = MotionEvent.obtain(downTime, downTime + at, action, 200f, y, 0)
      try {
        window.dispatchTouchEvent(event)
      } finally {
        event.recycle()
      }
    }

    send(MotionEvent.ACTION_DOWN, 0, 400f)
    assertTrue("il dito posato sulla AndroidView conta", guard.pressed)
    // Fermo: nessun evento per 600 ms.
    frames(38)
    assertTrue("fermo da 600 ms, ancora giu'", guard.pressed)
    send(MotionEvent.ACTION_MOVE, 620, 420f)
    assertTrue(guard.pressed)
    send(MotionEvent.ACTION_UP, 640, 420f)
    assertFalse("alzato", guard.pressed)
    assertEquals(
      "la AndroidView riceve tutto il gesto: il guardiano non consuma",
      listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP),
      seen,
    )
  }
}
