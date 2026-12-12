package dev.antigravity.fluidengine.sample.dynamic

import android.os.Looper
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-xhdpi")
class R38P70BeforeTrailingTest {
  @get:Rule val compose = createComposeRule()
  private val state = FluidComposerState()
  private var active by mutableStateOf(false)
  private var action by mutableStateOf(FluidComposerAction.Voice)
  private var accessory by mutableStateOf(false)
  private var tray by mutableStateOf(false)
  private var compact by mutableStateOf(false)
  private var hidden by mutableStateOf(false)
  private var enabled by mutableStateOf(true)
  private var touches = 0
  private val others = mutableListOf<String>()
  private lateinit var root: View

  private fun settle() {
    repeat(24) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(rtl: Boolean = false, neighbours: Int = 0, plus: Boolean = true) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        root = LocalView.current
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          LocalDensity provides Density(LocalDensity.current.density, if (rtl) 1.6f else 1f),
        ) {
          val command: (@Composable () -> Unit)? = if (!accessory) null else {
            { FluidCapsuleAction(FluidIcons.Add, "Opzioni", { touches++ }, enabled = enabled, size = FluidSearchFieldDefaults.ActionSize) }
          }
          val spec = fluidAssistantField(
            state, action, onSend = { others += "invio" }, onVoice = { others += "voce" },
            onStop = { others += "stop" }, onStopListening = { others += "fine" }, onAdd = if (plus) ({ others += "più" }) else null,
            active = active, onActiveChange = { active = it; others += "apertura" }, halo = false, requestMicPermission = false,
            pills = if (tray) { { Box(Modifier.height(40.dp).testTag("allegato")) } } else null,
            beforeTrailing = command,
            voiceLine = { Box(Modifier.fillMaxSize().testTag("voce")) },
          )
          FluidScreen(title = "Aria", toolbar = if (neighbours == 0) null else ({
            repeat(neighbours) { i ->
              button("other$i", FluidIcons.Add, "Esterno$i", { others += "esterno" }, placement = FluidToolbarPlacement.BottomBar)
            }
          }), search = spec.copy(
            behavior = if (compact) FluidSearchBehavior.CollapseToButton else FluidSearchBehavior.AlwaysVisible,
            showsAtRest = !hidden,
          )) { items(40) { Box(Modifier.height(48.dp)) } }
        }
      }
    }
    settle()
  }

  private fun bounds(label: String) = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot

  private fun checkPair(label: String, rtl: Boolean = false): Rect {
    val button = bounds("Opzioni")
    val key = bounds(label)
    assertEquals(96f, button.width, 1f)
    assertEquals(96f, button.height, 1f)
    assertEquals(96f, key.width, 1f)
    assertEquals(button.center.y, key.center.y, 1f)
    if (rtl) assertEquals(key.right, button.left, 1f) else assertEquals(button.right, key.left, 1f)
    val before = touches
    val wasActive = active
    val events = others.toList()
    for (point in listOf(button.center, button.centerLeft + Offset(1f, 0f), button.centerRight - Offset(1f, 0f))) {
      compose.onRoot().performTouchInput { click(point) }
      settle()
    }
    assertEquals(before + 3, touches)
    assertEquals(wasActive, active)
    assertEquals(events, others)
    return button
  }

  @Test fun disabledSlotDoesNotOpenTheField() {
    accessory = true
    enabled = false
    start()
    val button = bounds("Opzioni")
    compose.onRoot().performTouchInput { click(button.center) }
    settle()
    assertEquals(0, touches)
    assertFalse(active)
    assertTrue(others.isEmpty())
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
  }

  @Test fun idleAndVoiceKeepIndependentTargets() {
    start()
    val key = bounds("Dettatura")
    accessory = true
    settle()
    checkPair("Dettatura")
    assertFalse(active)
    assertEquals(key, bounds("Dettatura"))
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
    compose.onRoot().performTouchInput { click(key.center) }
    settle()
    assertEquals(listOf("voce"), others)
    action = FluidComposerAction.StopListening
    settle()
    val button = checkPair("Smetti di ascoltare")
    assertTrue(compose.onNodeWithTag("voce", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.right <= button.left)
    compact = true
    settle()
    compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
    compact = false
    hidden = true
    settle()
    compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
  }

  private fun growing(rtl: Boolean) {
    active = true
    state.text = "Una risposta"
    action = FluidComposerAction.Send
    start(rtl)
    val key = bounds("Invia")
    accessory = true
    settle()
    checkPair("Invia", rtl)
    assertEquals(key, bounds("Invia"))
    state.text = "Una risposta molto lunga ".repeat(20)
    tray = true
    action = FluidComposerAction.StopAndQueue
    settle()
    compose.runOnUiThread {
      val ime = WindowInsetsCompat.Type.ime()
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(ime, Insets.of(0, 0, 0, 540)).setVisible(ime, true).build())
    }
    settle()
    val button = checkPair("Ferma", rtl)
    compose.onNodeWithTag("allegato").assertExists()
    val editor = compose.onNode(hasSetTextAction()).assertIsFocused().fetchSemanticsNode().boundsInRoot
    if (rtl) assertTrue(editor.left >= button.right) else assertTrue(editor.right <= button.left)
    assertTrue(button.bottom <= root.height - 540)
    assertEquals(key.center.x, bounds("Ferma").center.x, 1f)
  }

  @Test fun growingWithKeyboardAndAttachments() = growing(false)
  @Test fun rtlAndLargeText() = growing(true)

  private fun tap(at: Offset) {
    compose.onRoot().performTouchInput { click(at) }
    settle()
  }

  private fun narrow(neighbours: Int, editing: Boolean, rtl: Boolean = false) {
    state.text = "Bozza"
    active = editing
    action = FluidComposerAction.Send
    start(rtl, neighbours)
    val old = bounds("Invia")
    accessory = true
    settle()
    val key = bounds("Invia")
    val draft = compose.onNodeWithText("Bozza", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    println("width=${root.width} old=$old new=$key draft=$draft")
    assertTrue("La bozza deve essere leggibile", draft.width > 0)
    assertEquals(96f, key.width, 1f)
    assertEquals(96f, key.height, 1f)
    if (editing) {
      assertEquals(old, key)
      assertTrue(draft.width >= 95f)
      val expand = bounds("Mostra comandi del campo")
      assertEquals(96f, expand.width, 1f)
      assertFalse(expand.overlaps(draft))
      assertFalse(key.overlaps(draft))
      compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
      tap(expand.center)
      assertEquals(key, bounds("Invia"))
      assertTrue(active)
      assertEquals(96f, bounds("Aggiungi").width, 1f)
    } else {
      compose.onNodeWithContentDescription("Altro").assertExists()
    }
    val option = bounds("Opzioni")
    assertFalse(option.overlaps(key))
    assertFalse(option.overlaps(draft))
    assertEquals(96f, option.width, 1f)
    assertEquals(96f, option.height, 1f)
    assertFalse(option.contains(old.center))
    val events = others.toList()
    tap(option.center)
    assertEquals(1, touches)
    assertEquals(events, others)
    assertEquals(editing, active)
    if (old.center != key.center) {
      tap(old.center)
      assertEquals(1, touches)
      assertEquals(key, bounds("Invia"))
      assertTrue(others.none { it == "invio" })
    }
    tap(key.center)
    assertEquals(1, others.count { it == "invio" })
    assertEquals(1, touches)
  }

  @Test @Config(qualifiers = "it-rIT-w168dp-h640dp-xhdpi") fun active168() = narrow(0, true)
  @Test @Config(qualifiers = "it-rIT-w180dp-h640dp-xhdpi") fun active180Rtl() = narrow(0, true, true)
  @Test @Config(qualifiers = "it-rIT-w232dp-h640dp-xhdpi") fun active232() = narrow(1, true)
  @Test @Config(qualifiers = "it-rIT-w168dp-h640dp-xhdpi") fun active168Rtl() = narrow(0, true, true)
  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun idle320() = narrow(3, false)
  @Test @Config(qualifiers = "it-rIT-w348dp-h640dp-xhdpi") fun idle348() = narrow(4, false)
  @Test @Config(qualifiers = "it-rIT-w360dp-h640dp-xhdpi") fun idle360() = narrow(4, false)

  @Test
  @Config(qualifiers = "it-rIT-w232dp-h640dp-xhdpi")
  fun voiceAndKeyboardKeepTheExpansionAndStopReachable() {
    active = true
    accessory = true
    start(rtl = true, neighbours = 1)
    val mic = bounds("Dettatura")
    val expand = bounds("Mostra comandi del campo")
    val ime = WindowInsetsCompat.Type.ime()
    compose.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(ime, Insets.of(0, 0, 0, 460)).setVisible(ime, true).build())
    }
    action = FluidComposerAction.StopListening
    tray = true
    settle()
    val key = bounds("Smetti di ascoltare")
    assertEquals(mic.center.x, key.center.x, 1f)
    assertTrue(key.bottom <= root.height - 460)
    assertEquals(96f, key.width, 1f)
    val more = bounds("Mostra comandi del campo")
    assertEquals(expand.center.x, more.center.x, 1f)
    val voice = compose.onNodeWithTag("voce", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(voice.width >= 95f && !key.overlaps(voice) && !more.overlaps(voice))
    tap(more.center)
    assertEquals(key, bounds("Smetti di ascoltare"))
    tap(bounds("Opzioni").center)
    assertEquals(1, touches)
    tap(bounds("Aggiungi").center)
    assertEquals("più", others.last())
    tap(bounds("Nascondi comandi del campo").center)
    compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
    tap(key.center)
    assertEquals("fine", others.last())
  }

  @Test
  @Config(qualifiers = "it-rIT-w220dp-h640dp-xhdpi")
  fun inlineAfterRecoveringTheMargin() {
    active = true
    state.text = "Bozza"
    action = FluidComposerAction.Send
    start(rtl = true)
    val send = bounds("Invia")
    accessory = true
    settle()
    val button = checkPair("Invia", rtl = true)
    val editor = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
    assertTrue(editor.width >= 95f && !editor.overlaps(button))
    assertEquals(send, bounds("Invia"))
  }

  @Test fun oneLinePreviewKeepsAllTheTextAndTheSlotPosition() {
    val draft = "uno\ndue\ntre"
    state.text = draft
    action = FluidComposerAction.Send
    start()
    val node = compose.onNodeWithText(draft, useUnmergedTree = true)
    val original = node.fetchSemanticsNode().boundsInRoot
    accessory = true
    settle()
    val preview = node.fetchSemanticsNode().boundsInRoot
    assertEquals(original.height / 3, preview.height, 1f)
    val command = bounds("Opzioni")
    val send = bounds("Invia")
    tap(preview.center)
    compose.onNode(hasSetTextAction()).assertIsFocused()
    assertEquals(draft, state.text)
    assertTrue(node.fetchSemanticsNode().boundsInRoot.height >= original.height)
    state.text = ""
    action = FluidComposerAction.Voice
    settle()
    assertEquals(send.center.x, bounds("Dettatura").center.x, 1f)
    action = FluidComposerAction.StopListening
    settle()
    assertEquals(send.center.x, bounds("Smetti di ascoltare").center.x, 1f)
    assertEquals(command.center.x, bounds("Opzioni").center.x, 1f)
  }

  private fun expandThenEdit(neighbours: Int, rtl: Boolean = false) {
    accessory = true
    state.text = "uno"
    action = FluidComposerAction.Send
    start(rtl, neighbours)
    val single = compose.onNodeWithText("uno", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val draft = "uno\ndue\ntre"
    state.text = draft
    settle()
    val preview = compose.onNodeWithText(draft, useUnmergedTree = true)
    assertEquals(single.height, preview.fetchSemanticsNode().boundsInRoot.height, 1f)
    val toggle = bounds("Mostra comandi del campo")
    val send = bounds("Invia")
    assertEquals(96f, toggle.width, 1f)
    assertEquals(96f, toggle.height, 1f)
    compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
    tap(toggle.center)
    val option = bounds("Opzioni")
    assertEquals(96f, option.width, 1f)
    assertEquals(96f, option.height, 1f)
    assertFalse(option.overlaps(send) || option.overlaps(toggle) || option.overlaps(bounds("Aggiungi")))
    for (point in listOf(option.centerLeft + Offset(1f, 0f), option.center, option.centerRight - Offset(1f, 0f))) tap(point)
    assertEquals(3, touches)
    assertFalse(active)
    assertTrue(others.isEmpty())
    tap(bounds("Nascondi comandi del campo").center)
    compose.onNodeWithContentDescription("Opzioni").assertDoesNotExist()
    assertEquals(send, bounds("Invia"))
    tap(preview.fetchSemanticsNode().boundsInRoot.center)
    val editor = compose.onNode(hasSetTextAction()).assertIsFocused()
    assertEquals(draft, state.text)
    editor.performTextReplacement("Ancora qui")
    settle()
    assertEquals("Ancora qui", state.text)
    assertEquals(3, touches)
    assertTrue(others.none { it == "invio" })
  }

  @Test @Config(qualifiers = "it-rIT-w168dp-h640dp-xhdpi") fun expand168() = expandThenEdit(0)
  @Test @Config(qualifiers = "it-rIT-w180dp-h640dp-xhdpi") fun expand180() = expandThenEdit(0, rtl = true)
  @Test @Config(qualifiers = "it-rIT-w232dp-h640dp-xhdpi") fun expand232() = expandThenEdit(1)

  private fun interruptedAndSettled(neighbours: Int) {
    state.text = "Bozza"
    action = FluidComposerAction.Send
    start(neighbours = neighbours)
    val old = bounds("Invia")
    compose.onRoot().performTouchInput { down(old.center) }
    accessory = true
    settle()
    compose.onRoot().performTouchInput { up() }
    settle()
    assertEquals(0, touches)
    assertTrue(others.all { it == "invio" })
    val key = bounds("Invia")
    val option = bounds("Opzioni")
    println("Pressione interrotta, vecchio=${old.center} nuovo=${key.center} eventi=$others")
    compose.onRoot().performTouchInput { down(option.center) }
    accessory = false
    settle()
    val beforeRelease = others.toList()
    compose.onRoot().performTouchInput { up() }
    settle()
    assertEquals(beforeRelease, others)
    accessory = true
    settle()
    assertEquals(key, bounds("Invia"))
    assertEquals(option, bounds("Opzioni"))
    val count = touches
    val sent = others.count { it == "invio" }
    tap(old.center)
    assertEquals(count, touches)
    assertEquals(sent, others.count { it == "invio" })
    assertEquals(key, bounds("Invia"))
    assertEquals(option, bounds("Opzioni"))
    state.text = ""
    action = FluidComposerAction.Voice
    settle()
    assertEquals(key, bounds("Dettatura"))
    assertEquals(option, bounds("Opzioni"))
    state.text = "Un messaggio su molte righe. ".repeat(20)
    action = FluidComposerAction.Send
    tray = true
    settle()
    assertEquals(key, bounds("Invia"))
    assertEquals(option, bounds("Opzioni"))
    tap(key.center)
    assertEquals(sent + 1, others.count { it == "invio" })
    assertEquals(count, touches)
    action = FluidComposerAction.StopAndQueue
    settle()
    assertEquals(key, bounds("Ferma"))
    assertEquals(option, bounds("Opzioni"))
    val ime = WindowInsetsCompat.Type.ime()
    compose.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(ime, Insets.of(0, 0, 0, 460)).setVisible(ime, true).build())
    }
    settle()
    val aboveKeyboard = bounds("Ferma")
    val neighbour = bounds("Opzioni")
    assertEquals(key.center.x, aboveKeyboard.center.x, 1f)
    assertEquals(option.center.x, neighbour.center.x, 1f)
    assertEquals(aboveKeyboard.center.y, neighbour.center.y, 1f)
    assertTrue(aboveKeyboard.bottom <= root.height - 460)
    assertFalse(neighbour.overlaps(aboveKeyboard))
    tap(neighbour.center)
    assertEquals(count + 1, touches)
    assertEquals(sent + 1, others.count { it == "invio" })
  }

  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun changes320() = interruptedAndSettled(3)
  @Test @Config(qualifiers = "it-rIT-w348dp-h640dp-xhdpi") fun changes348() = interruptedAndSettled(4)
  @Test @Config(qualifiers = "it-rIT-w360dp-h640dp-xhdpi") fun changes360() = interruptedAndSettled(4)

  private fun withoutLeading(neighbours: Int, rtl: Boolean) {
    state.text = "Bozza"
    accessory = true
    active = true
    action = FluidComposerAction.Send
    start(rtl, neighbours, plus = false)
    val button = checkPair("Invia", rtl)
    val editor = compose.onNode(hasSetTextAction()).assertIsFocused()
    val area = editor.fetchSemanticsNode().boundsInRoot
    assertFalse(area.overlaps(button) || area.overlaps(bounds("Invia")))
    assertTrue("Editor $area", area.width >= 96f)
    editor.performTextReplacement("Scrivo ancora")
    settle()
    assertEquals("Scrivo ancora", state.text)
    tap(bounds("Invia").center)
    assertEquals(1, others.count { it == "invio" })
  }

  @Test @Config(qualifiers = "it-rIT-w168dp-h640dp-xhdpi") fun noPlus168() = withoutLeading(0, false)
  @Test @Config(qualifiers = "it-rIT-w180dp-h640dp-xhdpi") fun noPlus180() = withoutLeading(0, true)
  @Test @Config(qualifiers = "it-rIT-w232dp-h640dp-xhdpi") fun noPlus232() = withoutLeading(1, false)
}
