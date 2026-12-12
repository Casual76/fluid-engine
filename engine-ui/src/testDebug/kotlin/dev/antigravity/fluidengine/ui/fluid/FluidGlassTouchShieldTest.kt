package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers

/** La pagina e due lastre distinte, con scala e traslazione del contenitore. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class FluidGlassTouchShieldTest {
  private var page = 0
  private var action = 0
  private var enabled by mutableStateOf(true)
  private var right by mutableStateOf(true)
  private var first = Rect.Zero
  private var second = Rect.Zero
  private lateinit var activity: ComponentActivity
  private lateinit var container: FluidGlassContainerState
  private lateinit var rightId: FluidGlassQualifiedId

  private fun advance(count: Int = 75) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun scene(gap: Int = 48) {
    // Col tempo automatico di Robolectric la lastra può essere già sparita al primo contatto.
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().clickable { page++ })
        val ids = rememberFluidGlassNamespace()
        val glass = rememberGlassBackdrop()
        FluidGlassContainer(Modifier.offset(28.dp, 80.dp).size(280.dp, 140.dp)
          .graphicsLayer { scaleX = .85f; scaleY = .8f; translationY = 37f }
          .fluidGlassTouchShield(enabled)) {
          val current = checkNotNull(LocalFluidGlassContainer.current)
          SideEffect {
            container = current
            rightId = FluidGlassQualifiedId(ids, "right")
          }
          Box(Modifier.offset(16.dp, 20.dp).size(100.dp)
            .onGloballyPositioned { first = it.boundsInWindow() }
            .fluidGlassId("left", ids).fluidGlass(backdrop = glass))
          if (right) Box(Modifier.offset((116 + gap).dp, 20.dp).size(100.dp)
            .onGloballyPositioned { second = it.boundsInWindow() }
            .fluidGlassId("right", ids).fluidGlass(backdrop = glass)
            .clickable { action++ })
        }
      }
    }
    advance()
    assertTrue(first.width > 0 && second.left > first.right)
  }

  private fun tap(at: Offset, between: () -> Unit = {}) {
    val start = SystemClock.uptimeMillis()
    fun send(type: Int) {
      val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), type, at.x, at.y, 0)
      try { activity.window.decorView.dispatchTouchEvent(event) } finally { event.recycle() }
    }
    send(MotionEvent.ACTION_DOWN)
    between()
    send(MotionEvent.ACTION_UP)
    advance(4)
  }

  @Test fun onlyPaintedAreaTakesTheDown() {
    scene()
    tap(first.topLeft + Offset(2f, 2f))
    tap(Offset((first.right + second.left) / 2, first.center.y))
    assertEquals(2, page)
    tap(second.center)
    assertEquals(1, action)
    tap(first.center)
    assertEquals(2, page)
    enabled = false
    advance()
    tap(first.center)
    assertEquals(3, page)
  }

  @Test fun turningOffDuringPressDoesNotTransferIt() {
    scene()
    tap(first.center) { enabled = false; advance(8) }
    assertEquals(0, page)
    tap(first.center)
    assertEquals(1, page)
  }

  @Test fun theGapBetweenMembersOfAClusterIsFree() {
    scene(gap = 8)
    assertEquals(2, container.restFields.single().slabs.size)
    tap(first.center)
    assertEquals(0, page)
    tap(Offset((first.right + second.left) / 2, first.center.y))
    assertEquals(1, page)
    tap(second.center)
    assertEquals(1, action)
  }

  // Full classico a 7 dp. La forma del piano resta identica con e senza il ritaglio finale.
  @Test fun aClippedBridgeLeavesThePageFree() = checkCredit(held = true)

  @Test fun anUnclippedBridgeTakesTheDown() = checkCredit(held = false)

  private fun checkCredit(held: Boolean) {
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
    val budget = FluidGlassResources.get(RuntimeEnvironment.getApplication()).budget
    val category = FluidMemoryCategory.GLASS
    val usage = budget.usage(category)
    val reservation = if (held) {
      checkNotNull(budget.tryReserve(category, usage.limitBytes - usage.usedBytes)).use { checkNotNull(it.confirm()) }
    } else null
    try {
      ShadowChoreographer.setPaused(true)
      ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
      activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
      activity.setContent {
        FluidTheme(settings = EngineSettings()) {
          val glass = rememberGlassBackdrop()
          val tint = GlassDefaults.floatingTint()
          val ids = rememberFluidGlassNamespace()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(glass).background(Color(0xff22364e)).clickable { page++ })
            FluidGlassContainer(Modifier.offset(28.dp, 80.dp).size(280.dp, 140.dp)
              .graphicsLayer { scaleX = .85f; scaleY = .8f; translationY = 37f }
              .fluidGlassTouchShield()) {
              Box(Modifier.offset(16.dp, 20.dp).size(100.dp).onGloballyPositioned { first = it.boundsInWindow() }
                .fluidGlassId("left", ids).fluidGlassPanel(glass, tint, FluidCapsuleShape, large = false))
              Box(Modifier.offset(123.dp, 20.dp).size(100.dp).onGloballyPositioned { second = it.boundsInWindow() }
                .fluidGlassId("right", ids).fluidGlassPanel(glass, tint, FluidCapsuleShape, large = false)
                .clickable { action++ })
            }
          }
        }
      }
      advance(180)
      val point = Offset((first.right + second.left) / 2, first.center.y)
      checkBridge(point, visible = !held)
      tap(point)
      assertEquals(if (held) 1 else 0, page)
      assertEquals(0, action)
      tap(first.center)
      assertEquals(if (held) 1 else 0, page)
      tap(second.center)
      assertEquals(1, action)
      assertEquals(if (held) 1 else 0, page)
    } finally {
      reservation?.close()
    }
  }

  private fun checkBridge(point: Offset, visible: Boolean) {
    val window = activity.window
    val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    try {
      var status = -1
      PixelCopy.request(window, bitmap, { status = it }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals(PixelCopy.SUCCESS, status)
      fun red(at: Offset) = android.graphics.Color.red(bitmap.getPixel(at.x.toInt(), at.y.toInt()))
      assertTrue(red(first.center) > 115 && red(second.center) > 115)
      for (dx in -4..4) for (dy in -4..4) {
        val value = red(point + Offset(dx.toFloat(), dy.toFloat()))
        assertTrue("Ponte visibile=$visible, rosso=$value", if (visible) value > 115 else value < 70)
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test fun aDepartingPieceStillOwnsItsVisibleCenter() {
    scene()
    val was = second.center
    right = false
    advance(2)
    val flight = checkNotNull(container.flightOf(rightId))
    assertTrue(checkNotNull(container.coordinates).windowToLocal(was) in flight.bounds)
    tap(was)
    assertEquals(0, action)
    assertEquals(0, page)
    advance()
    tap(was)
    assertEquals(1, page)
  }
}
