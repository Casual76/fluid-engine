@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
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
 * R39 · P-81 (PampAI, la risposta di Aria come ancora di `rememberFluidContextMenu`). Il modello di iOS: un tocco breve o uno
 * scorrimento non fanno gonfiare niente, la reazione arriva solo quando la pressione lunga parte.
 *
 * - Di serie **ogni** ancora (non solo le righe di lista) accende bagliore e gonfiore dopo l'attesa delle righe
 *   (`FluidContextRowHighlightDelayMillis`), e non li accende se il dito si alza o scorre prima. Sulla base `2f13ea06d`
 *   un'ancora di `fluidContextMenuAnchor` premeva subito: a 48 ms dal tocco era gia' gonfia, e dopo un tocco breve saliva
 *   fino al gonfiore pieno (il sobbalzo di una risposta lunga).
 * - Il gonfiore ha un tetto in dp sul lato lungo (6 dp): un elemento alto 800 dp non cresce di 16 dp, uno piccolo resta al 2%.
 * - Col movimento ridotto niente gonfiore, come prima.
 *
 * La scala e' quella viva che legge anche la card sollevata ([FluidContextMenuController.lift]), la stessa del `graphicsLayer`
 * dell'ancora.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class R39P81ContextMenuAnchorTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var menu: FluidContextMenuController
  private lateinit var list: LazyListState
  private var maxScale = 1f

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun scale(): Float = compose.runOnIdle { menu.lift.anchorScale.invoke() }

  /** Fotogrammi da 16 ms; a ogni fotogramma si legge la scala viva e si tiene la piu' alta. */
  private fun step(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
      maxScale = maxOf(maxScale, scale())
    }
  }

  private fun show(width: Dp, height: Dp, reduced: Boolean = false) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        val modals = rememberFluidGlassModalHostState()
        val motion = if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals, LocalFluidMotionPolicy provides motion) {
          Box(Modifier.fillMaxSize()) {
            val state = rememberLazyListState()
            list = state
            LazyColumn(Modifier.fillMaxSize(), state = state) {
              item { Spacer(Modifier.height(24.dp)) }
              item {
                menu = rememberFluidContextMenu(actions = { listOf(FluidContextAction("Copia") {}, FluidContextAction("Condividi") {}) })
                Box(
                  Modifier
                    .padding(horizontal = 16.dp)
                    .size(width, height)
                    .fluidContextMenuAnchor(menu)
                    .pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) }
                    .background(Color(0xFFDDDDE2))
                    .testTag("risposta"),
                )
              }
              items(40) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    step(320)
    maxScale = 1f
  }

  private fun center(): Offset = compose.onNodeWithTag("risposta").fetchSemanticsNode().boundsInRoot.center

  @Test fun `un tocco breve non gonfia l'ancora, ne' durante ne' dopo`() {
    show(380.dp, 240.dp)
    val at = center()
    compose.onRoot().performTouchInput { down(at) }
    step(48)
    compose.onRoot().performTouchInput { up() }
    step(600)
    assertEquals("un tocco breve non deve far sobbalzare l'elemento (scala piu' alta $maxScale)", 1f, maxScale, 0.0005f)
    assertEquals("nessun menu", false, compose.runOnIdle { menu.isOpen })
  }

  @Test fun `uno scorrimento che parte dall'elemento non lo gonfia`() {
    show(380.dp, 240.dp)
    val at = center()
    compose.onRoot().performTouchInput { down(at) }
    step(16)
    var y = at.y
    repeat(10) {
      y -= 14f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      step(16)
    }
    compose.onRoot().performTouchInput { up() }
    step(600)
    assertTrue("la lista deve avere preso il gesto", list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
    assertEquals("scorrendo l'elemento non si gonfia (scala piu' alta $maxScale)", 1f, maxScale, 0.0005f)
  }

  @Test fun `la pressione lunga gonfia l'elemento solo dopo l'attesa`() {
    show(160.dp, 72.dp)
    val at = center()
    compose.onRoot().performTouchInput { down(at) }
    step(48)
    assertEquals("a 48 ms dal tocco l'elemento e' ancora a riposo (scala ${scale()})", 1f, maxScale, 0.0005f)
    step(260)
    val held = scale()
    assertTrue("tenendo premuto l'elemento si gonfia ($held)", held > 1.004f)
    step(500)
    assertTrue("la pressione lunga apre il menu", compose.runOnIdle { menu.isOpen })
    compose.onRoot().performTouchInput { up() }
    step(400)
  }

  @Test fun `un elemento piccolo si gonfia come prima, del 2 per cento`() {
    show(160.dp, 72.dp)
    compose.onRoot().performTouchInput { down(center()) }
    step(380)
    assertTrue("un elemento di 160 dp arriva al gonfiore pieno ($maxScale)", maxScale > 1.016f && maxScale <= 1.0201f)
    compose.onRoot().performTouchInput { up() }
    step(400)
  }

  @Test fun `un elemento grande cresce al piu' di 6 dp sul lato lungo`() {
    val tall = 800f
    show(380.dp, tall.dp)
    compose.onRoot().performTouchInput { down(center()) }
    step(380)
    val growthDp = (maxScale - 1f) * tall
    assertTrue("si gonfia un poco ($maxScale)", maxScale > 1.002f)
    assertTrue("un elemento alto $tall dp cresce di $growthDp dp: il tetto e' 6 dp", growthDp <= 6.05f)
    compose.onRoot().performTouchInput { up() }
    step(400)
  }

  @Test fun `col movimento ridotto niente gonfiore`() {
    show(160.dp, 72.dp, reduced = true)
    compose.onRoot().performTouchInput { down(center()) }
    step(380)
    compose.onRoot().performTouchInput { up() }
    step(200)
    assertEquals("col movimento ridotto la scala resta 1 ($maxScale)", 1f, maxScale, 0f)
  }
}
