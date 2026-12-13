package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-6b3, E-9. Con la regola v1 (`junit4.createComposeRule()`, di serie) l'apertura di FluidScreen con 40
 * messaggi non cade più con «performMeasureAndLayout called during measure layout»: il primo salto in fondo
 * aspetta un fotogramma. Resta consigliata la regola v2.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R38C6b3RuleV1Test {
  @get:Rule val compose = createComposeRule()

  @Test fun opensFluidScreenWithFortyMessages() {
    lateinit var scroll: FluidChatScroll
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        val chat = rememberFluidChatScroll("v1")
        SideEffect { scroll = chat }
        FluidScreen(
          title = "Aria", listState = chat.list, toolbar = { title(FluidToolbarTitleMode.Inline) },
          extraBottomPadding = 120.dp,
        ) {
          items(40, key = { it }) { i ->
            if (i % 3 == 0) Text("Messaggio $i") else Spacer(Modifier.height(48.dp))
          }
        }
        FluidFollowBottom(chat)
      }
    }
    compose.waitForIdle()
    assertTrue(scroll.positioned)
    assertTrue(scroll.following.value)
    assertEquals(40, scroll.list.layoutInfo.totalItemsCount)
    assertEquals(0, scroll.list.distanceToEnd())
    // Anche il comando dopo l'apertura passa senza misure annidate.
    compose.runOnIdle { scroll.jumpToEndAndFollow() }
    compose.waitForIdle()
    assertEquals(0, scroll.list.distanceToEnd())
  }
}
