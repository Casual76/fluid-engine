package dev.antigravity.fluidengine.wear.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39CV07ListTest {
  @get:Rule val compose = createComposeRule()
  private lateinit var state: TransformingLazyColumnState
  private lateinit var scope: CoroutineScope

  private fun show(reduced: Boolean) {
    compose.setContent {
      FluidWearTheme {
        FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (reduced) 0f else 1f)) {
          scope = rememberCoroutineScope()
          state = rememberFluidWearListState(initialItem = 8)
          Box {
            FluidWearList(title = "Orario", state = state) {
              items((1..25).toList()) { n -> Box(Modifier.height(40.dp).testTag("ora$n")) }
            }
            FluidEdgeGlowRing({ 1L }, 2L, false, Modifier.testTag("anello"), listState = state)
          }
        }
      }
    }
  }

  @Test fun statoPubblicoConPosizioneIniziale() {
    val type = Class.forName("dev.antigravity.fluidengine.wear.components.FluidWearListKt")
    val int = Int::class.javaPrimitiveType
    val remember = type.getMethod("rememberFluidWearListState", int, int, androidx.compose.runtime.Composer::class.java, int, int)
    assertEquals(TransformingLazyColumnState::class.java, remember.returnType)
  }

  @Test fun lezioneInCorsoPoiSaltoSenzaAnimazione() {
    show(reduced = true)
    compose.onNodeWithTag("ora8").assertExists()
    compose.runOnIdle {
      assertEquals(8, state.anchorItemIndex)
      scope.launch { state.scrollToItem(18) }
    }
    compose.onNodeWithTag("ora18").assertExists()
    compose.runOnIdle { assertEquals(18, state.anchorItemIndex) }
  }

  @Test fun anelloAssenteDuranteLoScorrimentoEPresenteARiposo() {
    show(reduced = false)
    val ring = compose.onNodeWithTag("anello")
    ring.assertExists()
    val scroll = compose.runOnIdle { scope.launch { state.scroll { awaitCancellation() } } }
    ring.assertDoesNotExist()
    compose.runOnIdle { scroll.cancel() }
    ring.assertExists()
  }
}
