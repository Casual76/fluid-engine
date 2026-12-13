package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * C-6b3, E-10 · P-67 nella scena di PampAI: FluidScreen, xxhdpi, 180 dp di margine per il composer e 40
 * messaggi. Sotto una risposta fallita compaiono due file di tasti: la risposta cresce di 80 dp durante la
 * corsa e di altri 80 dp cinque fotogrammi dopo. A riposo i tasti stanno sopra il campo, in tutte e tre le
 * varianti: `revealLatest` senza e con lo slot dopo la risposta, `revealTurn`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xxhdpi")
class Z6b3P67ScreenTest {
  @get:Rule val compose = createComposeRule()
  private val keys = mutableIntStateOf(0)
  private lateinit var scroll: FluidChatScroll
  // Posizione e misura senza i ritagli dei genitori: i limiti semantici sono tagliati dalla lista.
  private var keysTop = 0f
  private var keysHeight = 0
  private var fieldTop = 0f

  private fun advance(frames: Int) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun scene(slot: Boolean, turn: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(1f)) {
          val chat = rememberFluidChatScroll("p67")
          SideEffect { scroll = chat }
          FluidScreen(
            title = "Aria", listState = chat.list, toolbar = { title(FluidToolbarTitleMode.Inline) },
            modifier = Modifier.height(640.dp), extraBottomPadding = 180.dp,
            overlay = { Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(180.dp).onGloballyPositioned { fieldTop = it.positionInRoot().y }) },
          ) {
            items(40, key = { it }) { Spacer(Modifier.height(48.dp)) }
            val answer: @Composable () -> Unit = {
              Spacer(Modifier.height(96.dp))
              Spacer(Modifier.height(keys.intValue.dp).onGloballyPositioned { keysTop = it.positionInRoot().y; keysHeight = it.size.height })
            }
            if (turn) {
              fluidChatTurn(chat, key = "domanda") {
                Spacer(Modifier.height(48.dp))
                answer()
              }
            } else {
              item(key = "risposta") { androidx.compose.foundation.layout.Column { answer() } }
            }
            if (slot) item(key = "slot") { Spacer(Modifier.height(24.dp)) }
          }
          FluidFollowBottom(chat)
        }
      }
    }
    advance(12)
    assertEquals(0, scroll.list.distanceToEnd())
    // Il lettore è risalito nella cronologia: la richiesta parte con una corsa vera.
    scroll.requestReadingPosition(8)
    advance(6)
    assertFalse(scroll.following.value)
  }

  private fun runWithTwoGrowths(request: () -> Unit) {
    request()
    var midRun = false
    repeat(20) {
      if (!midRun) {
        advance(1)
        midRun = scroll.list.isScrollInProgress
      }
    }
    assertTrue("Manca la corsa", midRun)
    keys.intValue += 80
    advance(5)
    assertTrue("La seconda crescita deve avvenire durante la corsa", scroll.list.isScrollInProgress)
    keys.intValue += 80
    advance(120)
    assertFalse(scroll.list.isScrollInProgress)
    assertTrue(scroll.following.value)
    assertEquals(160 * 3, keysHeight)
    assertTrue("Tasti sotto il campo: ${keysTop + keysHeight} > $fieldTop", keysTop + keysHeight <= fieldTop + 0.5f)
  }

  @Test fun revealLatestWithoutSlot() {
    scene(slot = false, turn = false)
    runWithTwoGrowths { scroll.revealLatest() }
    assertEquals(0, scroll.list.distanceToEnd())
  }

  @Test fun revealLatestWithSlot() {
    scene(slot = true, turn = false)
    runWithTwoGrowths { scroll.revealLatest() }
    assertEquals(0, scroll.list.distanceToEnd())
  }

  @Test fun revealTurn() {
    scene(slot = false, turn = true)
    runWithTwoGrowths { scroll.revealTurn("domanda") }
    assertEquals(0, scroll.list.distanceToEnd())
  }
}
