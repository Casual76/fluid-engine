@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h400dp-land-mdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
abstract class R39FieldFixture {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var root: View
  protected val draft = FluidComposerState()

  protected fun screen(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        root = LocalView.current
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f), content = content)
      }
    }
    compose.waitForIdle()
  }

  protected fun keyboard(px: Int) {
    compose.runOnIdle {
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), px > 0).build())
    }
    compose.waitForIdle()
  }

  @Composable
  protected fun assistant(lines: Int = 6, pills: (@Composable () -> Unit)? = null) =
    fluidAssistantField(draft, FluidComposerAction.Voice, onSend = {}, active = true, onActiveChange = {},
      strings = FluidChatStrings(voiceStart = "Parla adesso"), halo = false, maxLines = lines, pills = pills,
      requestMicPermission = false)
}

class R39P89AssistantScreenTest : R39FieldFixture() {
  @Test fun aperturaGestitaDallaPaginaNellHost() {
    var builds = 0
    var items = 0
    screen {
      FluidPageHost(stack = listOf("chat"), onBack = {}) {
        val spec = fluidAssistantField(draft, FluidComposerAction.Send, onSend = {}, halo = false, active = true)
        FluidScreen("Chat", search = spec) {
          builds++
          items(15) { i ->
            SideEffect { items++ }
            Text("Riga $i")
          }
        }
      }
    }
    val editor = compose.onNode(hasSetTextAction())
    editor.performClick()
    compose.runOnIdle {
      assertTrue(builds > 0 && items > 0)
      builds = 0
      items = 0
    }
    "abcdefghij".forEach { editor.performTextInput(it.toString()); compose.waitForIdle() }
    editor.assertTextEquals("abcdefghij")
    assertEquals(listOf(0, 0), listOf(builds, items))
    compose.runOnIdle { draft.fill("nota") }
    editor.assertTextEquals("abcdefghij\n\nnota")
  }

  @Test fun dieciCaratteriNonRicompongonoLaLista() {
    var builds = 0
    var items = 0
    var calls = 0
    screen {
      val spec = assistant()
      SideEffect { calls++ }
      FluidScreen(title = "Chat", search = spec) {
        builds++
        items(15) { i ->
          SideEffect { items++ }
          Text("Riga $i")
        }
      }
    }
    val editor = compose.onNode(hasSetTextAction())
    editor.performClick()
    compose.runOnIdle {
      assertTrue(builds > 0 && items > 0)
      builds = 0
      items = 0
      calls = 0
    }
    "abcdefghij".forEach { editor.performTextInput(it.toString()); compose.waitForIdle() }
    editor.assertTextEquals("abcdefghij")
    assertEquals("abcdefghij", draft.text)
    println("10 caratteri, pagina=$calls, content=$builds, righe=$items")
    assertEquals(listOf(0, 0, 0), listOf(calls, builds, items))
    compose.runOnIdle { draft.sent() }
    editor.assertTextEquals("")
  }
}

class R39P90TabletSearchTest : R39FieldFixture() {
  @Test fun campoCentratoComeLaLista() = measure(false)
  @Test fun campoCentratoNellHost() = measure(true)

  private fun measure(host: Boolean) {
    screen {
      val page: @Composable () -> Unit = {
        FluidScreen("Chat", contentMaxWidth = 600.dp, search = assistant()) {
          item { Box(Modifier.fillMaxWidth().height(40.dp).testTag("colonna")) }
        }
      }
      if (host) FluidPageHost(stack = listOf("chat"), onBack = {}) { page() } else page()
    }
    val column = compose.onNodeWithTag("colonna").getUnclippedBoundsInRoot()
    val editor = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    println("colonna=$column, editor=$editor")
    assertEquals(600f, column.width.value, 1f)
    assertTrue(editor.left >= column.left && editor.right <= column.right)
    assertEquals((column.left + column.right).value / 2, (editor.left + editor.right).value / 2, 8f)
    assertTrue(editor.width > 450.dp)
  }
}

class R39P91VoiceSearchTest : R39FieldFixture() {
  @Test fun ilMicrofonoLeggeIlNomeDellAssistente() {
    screen { FluidScreen("Chat", search = assistant()) {} }
    compose.onNodeWithContentDescription("Parla adesso").assertExists()
  }

  @Test fun senzaEtichettaRestaDettatura() {
    var label = ""
    screen {
      label = LocalFluidLabels.current.search.dictate
      val spec = FluidSearchSpec.assistant("", {}, {}, active = true, onActiveChange = {},
        composer = FluidComposerSlots(trailing = FluidSearchTrailing.voice({})))
      FluidScreen("Chat", search = spec) {}
    }
    compose.onNodeWithContentDescription(label).assertExists()
  }
}

class R39P92LandscapeComposerTest : R39FieldFixture() {
  @Test fun unaRigaConPocoSpazio() = checkBounds(1, 2f)
  @Test fun seiRigheConPocoSpazio() = checkBounds(6, 1f)

  private fun checkBounds(lines: Int, scale: Float) {
    var inset = 0.dp
    draft.text = "una\ndue\ntre\nquattro\ncinque\nsei"
    screen {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
        FluidScreen("Chat", search = assistant(lines), overlay = { inset = FluidScreenDefaults.topOverlayInset() }) {}
      }
    }
    val height = compose.onRoot().getUnclippedBoundsInRoot().height
    val ime = (height - inset - 48.dp).value.toInt()
    assertTrue(ime > 0)
    keyboard(ime)
    val editor = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    println("velo=$inset, editor=$editor, tastiera=${height - ime.dp}")
    assertTrue(editor.height > 0.dp && editor.top >= inset - 1.dp && editor.bottom <= height - ime.dp)
  }
}

class R39P77AboveChromeScreenTest : R39FieldFixture() {
  @After fun reset() = FluidGlassDiagnostics.resetForTesting()
  @Test fun sopraIlVelo() = measure(false)
  @Test fun sopraIlVeloDellHost() = measure(true)

  private fun measure(host: Boolean) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    var bar = 0.dp
    var veil = 0.dp
    var taps = 0
    var shift by mutableStateOf(0.dp)
    screen {
      val page: @Composable () -> Unit = {
        val list = rememberLazyListState(initialFirstVisibleItemIndex = 5)
        FluidScreen("Chat", modifier = Modifier.padding(start = shift), listState = list, overlayAboveChrome = {
          bar = FluidScreenDefaults.topBarHeight()
          veil = FluidScreenDefaults.topOverlayInset()
          Box(Modifier.size(140.dp, 32.dp).testTag("pillola").clickable { taps++ }.background(Color.White, CircleShape)
            .drawBehind {
              for (x in 20..112 step 8) drawRect(Color.Black, Offset(x.toFloat(), -8f), Size(4f, 35f))
            })
        }) { items(40) { Box(Modifier.fillMaxWidth().height(54.dp).background(Color.White)) } }
      }
      if (host) FluidPageHost(stack = listOf("chat"), onBack = {}) { page() } else page()
    }
    keyboard(230)
    compose.runOnIdle { R39Pixels.copyWindow(compose.activity)?.recycle() }
    val image = compose.runOnIdle { checkNotNull(R39Pixels.copyWindow(compose.activity)) }
    val edge = bar.value.toInt()
    fun contrast(y: Int, x: Int = 0, capture: android.graphics.Bitmap = image): Int {
      val lum = (24..108).map { R39Pixels.luminance(capture.getPixel(x + it, y)) }
      return lum.max() - lum.min()
    }
    println("host=$host, barra=$bar, velo=$veil, contrasto=${contrast(edge + 6)}, sopra=${contrast(edge - 5)}")
    assertTrue(veil > bar + 6.dp)
    assertTrue(contrast(edge + 6) >= 250)
    assertTrue(contrast(edge - 5) < 70)
    if (host) {
      // La pagina si sposta rispetto alla barra dell'host. La pillola la segue e non lascia una copia.
      compose.runOnIdle { shift = 160.dp }
      compose.waitForIdle()
      val moved = compose.runOnIdle { checkNotNull(R39Pixels.copyWindow(compose.activity)) }
      assertTrue(contrast(edge + 6, 160, moved) >= 250)
      assertTrue(contrast(edge + 6, 0, moved) < 70)
      moved.recycle()
    }
    image.recycle()
    compose.onNodeWithTag("pillola").performTouchInput { click() }
    compose.runOnIdle { assertEquals(1, taps) }
  }
}

@Config(qualifiers = "w412dp-h800dp-port-mdpi")
class R39A11E7ScreenTest : R39FieldFixture() {
  @Test fun barraPrimaDellaLista() = checkBar(false)
  @Test fun barraDellHostPrimaDellaLista() = checkBar(true)

  private fun checkBar(host: Boolean) {
    var back = ""
    screen {
      back = LocalFluidLabels.current.back
      val page: @Composable () -> Unit = {
        FluidScreen("Posta", onBack = {}, actions = { FluidBarAction(FluidIcons.Add, "Scrivi", {}) }) {
          items(20) { Text("Messaggio $it") }
        }
      }
      if (host) FluidPageHost(stack = listOf("posta"), onBack = {}) { page() } else page()
    }
    fun ancestors(node: SemanticsNode) = generateSequence(node) { it.parent }
    fun group(node: SemanticsNode) = ancestors(node).firstOrNull {
      it.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true
    } ?: error("Gruppo mancante per $node")
    val list = group(compose.onNodeWithText("Messaggio 0", useUnmergedTree = true).fetchSemanticsNode())
    val nav = group(compose.onNodeWithContentDescription(back, useUnmergedTree = true).fetchSemanticsNode())
    val action = group(compose.onNodeWithContentDescription("Scrivi", useUnmergedTree = true).fetchSemanticsNode())
    assertEquals(nav.id, action.id)
    // I contenitori intermedi dell'host possono avere semantica senza formare gruppi di attraversamento.
    // Verifichiamo il genitore comune fra i gruppi, cioè il livello in cui si confrontano gli indici.
    fun parentGroup(node: SemanticsNode) = ancestors(node).drop(1).firstOrNull {
      it.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true || it.parent == null
    }?.id
    assertEquals(parentGroup(list), parentGroup(nav))
    assertTrue((nav.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f) <
      (list.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f))
    fun heading(): SemanticsNode {
      val titles = compose.onAllNodesWithText("Posta", useUnmergedTree = true).fetchSemanticsNodes()
      return titles.single { node -> ancestors(node).none { SemanticsProperties.HideFromAccessibility in it.config } }
        .also { assertTrue(SemanticsProperties.Heading in it.config) }
    }
    assertEquals(list.id, group(heading()).id)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    compose.waitForIdle()
    assertEquals(nav.id, group(heading()).id)
  }
}

class R39E144ToolbarReasonTest : R39FieldFixture() {
  @Test fun selezioneSpenta() = checkTap(true, false, "Serve la connessione")
  @Test fun tastoSpento() = checkTap(false, false, "Serve la connessione")
  @Test fun senzaMotivo() = checkTap(false, false, null)
  @Test fun tastoAcceso() = checkTap(false, true, "Serve la connessione")

  @Test fun ilTastoDivisoSpiegaEntrambeLeZone() {
    var calls = 0
    screen {
      FluidScreen("Posta", toolbar = {
        split("send", "Invia", { calls++ }, menuLabel = "Altre opzioni", enabled = false,
          disabledReason = "Manca il destinatario") { calls++; emptyList() }
      }) {}
    }
    for (name in listOf("Invia", "Altre opzioni")) {
      val button = compose.onNodeWithContentDescription(name)
      button.assertIsNotEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Manca il destinatario"))
      button.performTouchInput { click() }
      compose.onNodeWithText("Manca il destinatario").assertExists()
      assertEquals(0, calls)
    }
  }

  private fun checkTap(selectionBar: Boolean, enabled: Boolean, why: String?) {
    var calls = 0
    val state = FluidSelectionState<Int>().apply { select(1) }
    val command: FluidToolbarScope.() -> Unit = {
      button("add", FluidIcons.Add, "Salva", { calls++ }, enabled = enabled, disabledReason = why)
    }
    screen {
      FluidScreen("Posta", toolbar = {
        if (selectionBar) selection(state, 1, null, {}, actions = command) else command()
      }) { item { Text("Contenuto") } }
    }
    val button = compose.onNodeWithContentDescription("Salva")
    if (!enabled) button.assertIsNotEnabled() else button.assertIsEnabled()
    button.performTouchInput { click() }
    compose.waitForIdle()
    assertEquals(if (enabled) 1 else 0, calls)
    if (!enabled && why != null) {
      button.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, why))
      compose.onNodeWithText(why).assertExists()
    } else compose.onNodeWithTag(FluidDisabledReasonBubbleTag).assertDoesNotExist()
  }
}
