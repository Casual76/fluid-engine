package dev.antigravity.fluidengine.sample.novita

import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantActions
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantCard
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantDock
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.FluidDetectedTextUiTest
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class R38P43SelectableBubbleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun customChipsInEveryStream() {
    val options = FluidAssistantMarkdownOptions.copy(chipTypes = setOf("radar"), links = false)
    val raw = "Testo[[radar]] [pagina](https://a.it)"
    var component by mutableIntStateOf(0)
    var done by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        val backdrop = rememberGlassBackdrop()
        val state = if (done) AssistantState.Done(
          "Domanda", raw, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 500,
        ) else AssistantState.Answering("Domanda", raw, ProviderId.GROQ)
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          when (component) {
            0 -> FluidLiveBubble(state, null, { _, _ -> }, markdownOptions = options, selectable = true)
            1 -> FluidAssistantCard(state, null, backdrop, {}, {}, { _, _ -> }, markdownOptions = options)
            else -> FluidAssistantDock(state, MicLevel(), null, backdrop, FluidAssistantActions({}, {}), markdownOptions = options)
          }
        }
      }
    }
    for (finished in listOf(false, true)) for (i in 0..2) {
      compose.runOnIdle { component = i; done = finished }
      val node = compose.onNodeWithText("Testo pagina", useUnmergedTree = true).fetchSemanticsNode()
      val text = node.config[SemanticsProperties.Text].single()
      assertTrue(text.getLinkAnnotations(0, text.length).isEmpty())
    }
  }

  @Test fun followUpsAndTypesFromStreamToDone() {
    val raw = "Uno [[radar:X]]. Due [[apri:Y]]. [[segue:Ancora]]"
    var types by mutableStateOf(setOf("radar"))
    var count by mutableIntStateOf(2)
    var done by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        val options = fluidAssistantMarkdownOptions(types, count)
        val saved = ChipParser.parse(raw, followUps = count, types = types)
        val state = if (done) AssistantState.Done(
          "Domanda", saved.text, saved.chips, ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 500, followUps = saved.followUps,
        ) else AssistantState.Answering("Domanda", raw, ProviderId.GROQ)
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidLiveBubble(state, null, { _, _ -> }, markdownOptions = options,
            below = { (state as? AssistantState.Done)?.followUps?.forEach { Text(it.value!!) } })
        }
      }
    }
    for (set in listOf(setOf("radar"), emptySet())) for (n in listOf(2, 0)) for (finished in listOf(false, true)) {
      compose.runOnIdle { types = set; count = n; done = finished }
      val expected = ChipParser.parse(raw, types = set, followUps = n).text
      val shown = compose.onNodeWithText("Uno", substring = true, useUnmergedTree = true)
        .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
      assertEquals(expected, shown.trimEnd())
      compose.onAllNodesWithText("Ancora").assertCountEquals(if (finished && n > 0) 1 else 0)
    }
  }

  @Test
  @Config(shadows = [FluidDetectedTextUiTest.MagnifierWithoutSurface::class])
  fun inlineCodeSurvivesStreamStorageAndCopy() {
    var menu: TextContextMenuDataProvider? = null
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    val session = object : TextContextMenuSession { override fun close() {} }
    var text by mutableStateOf("")
    var live by mutableStateOf(true)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbar, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidAssistantBubble(text, contentKey = "nb", streaming = live, settled = !live,
            selectable = true, modifier = Modifier.padding(24.dp))
        }
      }
    }
    val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)!!
    val marker = "[[apri:X]]"
    for (newline in listOf("\n", "\r\n")) for (prefix in listOf("\u00a0", "\t\u00a0", "Testo$newline\u00a0", " \t")) {
      val raw = "$prefix> a `x$newline$marker`"
      val quote = '\u00a0' !in prefix
      val saved = ChipParser.parse(raw)
      assertEquals(if (quote) listOf(AnswerChip("apri", "X")) else emptyList(), saved.chips)
      val expected = (if (prefix.startsWith("Testo")) "Testo " else "") + "> a x $marker"
      for (streaming in listOf(true, false)) {
        compose.runOnIdle { live = streaming; text = if (live) raw else saved.text }
        if (quote) {
          compose.onNodeWithText(marker, substring = true, useUnmergedTree = true).assertDoesNotExist()
          continue
        }
        val node = compose.onNodeWithText(expected, useUnmergedTree = true)
        val annotated = node.assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(annotated.spanStyles.any {
          it.start == expected.indexOf("x ") && it.end == expected.length &&
            it.item.background != androidx.compose.ui.graphics.Color.Unspecified
        })
        if (streaming) continue
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val position = layouts.single().getBoundingBox(expected.indexOf('a')).center
        compose.runOnIdle { menu = null; clipboard.clearPrimaryClip() }
        node.performTouchInput { longClick(position) }
        compose.waitUntil(3000) { menu != null }
        fun tap(vararg labels: String) {
          compose.runOnIdle {
            menu!!.data().components.filterIsInstance<TextContextMenuItem>()
              .single { entry -> labels.any { entry.label.equals(it, ignoreCase = true) } }.onClick(session)
          }
          compose.waitForIdle()
        }
        tap("Seleziona tutto", "Select all")
        tap("Copia", "Copy")
        assertEquals(expected, clipboard.primaryClip!!.getItemAt(0).text.toString())
      }
    }
  }

  @Test fun linksOff() {
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidAssistantBubble("Uno [[apri:x]] [pagina](https://a.it) e https://b.it", selectable = true, links = false)
      }
    }
    val text = compose.onNodeWithText("Uno", substring = true, useUnmergedTree = true)
      .fetchSemanticsNode().config[SemanticsProperties.Text].single()
    assertFalse(text.text.contains("[["))
    assertTrue(text.getLinkAnnotations(0, text.length).isEmpty())
  }

  private fun press(word: String, hold: Boolean) {
    val node = compose.onNode(hasText("Parola", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
      useUnmergedTree = true).fetchSemanticsNode()
    val values = mutableListOf<TextLayoutResult>()
    compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(values) }
    val layout = values.single()
    val p = node.positionInRoot + layout.getBoundingBox(layout.layoutInput.text.text.indexOf(word) + 1).center
    compose.onRoot().performTouchInput { if (hold) longClick(p) else click(p) }
  }

  @Test
  @Config(shadows = [FluidDetectedTextUiTest.MagnifierWithoutSurface::class])
  fun fingerCopyAndAppMenu() {
    var menu: TextContextMenuDataProvider? = null
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    val session = object : TextContextMenuSession { override fun close() {} }
    var shared = false
    var tapped = ""
    var streaming by mutableStateOf(true)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbar, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidAssistantBubble(
            "Parola[[radar]] [[apri:x]][pagina](https://a.it)", modifier = Modifier.padding(24.dp),
            markdownOptions = FluidAssistantMarkdownOptions.copy(chipTypes = FluidMarkdownOptions.DefaultChipTypes + "radar"),
            streaming = streaming, selectable = true, selectionActions = listOf(FluidMessageAction("Condividi con me") { shared = true }),
            chips = listOf(AnswerChip("apri", "Meteo")), onChip = { tapped = it.value!! }, onLinkClick = { tapped = it },
            below = { Text("Seguito dell’app") },
          )
        }
      }
    }
    compose.onNodeWithText("Parola pagina", useUnmergedTree = true).assertExists()
    press("Parola", true)
    assertNull(menu)
    compose.runOnIdle { streaming = false }
    compose.onNodeWithText("Seguito dell’app").assertExists()
    press("pagina", false)
    compose.runOnIdle { assertEquals("https://a.it", tapped) }
    compose.onNodeWithText("Meteo").performTouchInput { click() }
    compose.runOnIdle { assertEquals("Meteo", tapped) }
    press("Parola", true)
    compose.waitUntil(3000) { menu != null }
    fun entries() = compose.runOnIdle { menu!!.data().components.filterIsInstance<TextContextMenuItem>() }
    val commands = entries()
    assertTrue(commands.toString(), commands.any { it.label.contains("tutto", true) || it.label.contains("all", true) })
    compose.runOnIdle { commands.single { it.label == "Condividi con me" }.onClick(session) }
    assertTrue(shared)
    compose.runOnIdle { commands.single { it.label.equals("Copia", true) || it.label.equals("Copy", true) }.onClick(session) }
    compose.waitForIdle()
    val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)!!
    assertEquals("Parola", clipboard.primaryClip!!.getItemAt(0).text.toString())
  }
}
