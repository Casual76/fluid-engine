package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
class R38P44CodeUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  @Config(qualifiers = "en-w400dp-h900dp-xhdpi")
  fun openBlockInEnglish() {
    var streaming by mutableStateOf(true)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidMarkdown("```py\nprint(\"open", streaming = streaming)
        }
      }
    }
    val block = compose.onNodeWithContentDescription("Python code block, 1 line")
    assertFalse(block.fetchSemanticsNode().config[SemanticsActions.CustomActions].any { it.label == "Copy code" })
    compose.runOnIdle { streaming = false }
    assertTrue(block.fetchSemanticsNode().config[SemanticsActions.CustomActions].any { it.label == "Copy code" })
  }

  @Test fun copyKeepsIndentationAndLiteralMarkers() {
    val body = "if True:\n\tpass\n\n\t# [[apri:X]]"
    val raw = "1.\t```py\n" + body.prependIndent("\t") + "\n\t```\nFine [[apri:Y]]"
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidMarkdown(raw, options = FluidMarkdownOptions(hideChipMarkers = true))
      }
    }
    val block = compose.onNodeWithContentDescription("Blocco di codice Python, 4 righe").fetchSemanticsNode()
    compose.runOnIdle { block.config[SemanticsActions.CustomActions].single { it.label == "Copia il codice" }.action() }
    val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)!!
    assertEquals(body, clipboard.primaryClip!!.getItemAt(0).text.toString())
    compose.onNodeWithText("Fine", substring = true, useUnmergedTree = true).assertExists()
  }

  @Test fun orderedCodeKeepsRoomForTextAndCopy() {
    var width by mutableIntStateOf(320)
    var scale by mutableFloatStateOf(1f)
    var rtl by mutableStateOf(false)
    var depth by mutableIntStateOf(13)
    val literal = "[[apri:X]]"
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalDensity provides Density(2f, scale),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
        ) {
          val raw = (0 until depth).joinToString("\n") { "   ".repeat(it) + "1. " + if (it == depth - 1) "```py" else "p" }
          val pad = "   ".repeat(depth)
          Column(Modifier.width(width.dp).verticalScroll(rememberScrollState())) {
            FluidMarkdown("$raw\n$pad$literal\n$pad```\nFine [[apri:Y]]", options = FluidMarkdownOptions(true))
          }
        }
      }
    }
    val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)!!
    for (dp in listOf(320, 360, 400)) for (font in listOf(1f, 1.5f, 2f)) {
      for (reverse in listOf(false, true)) for (levels in listOf(13, 30)) {
        compose.runOnIdle { width = dp; scale = font; rtl = reverse; depth = levels }
        val block = compose.onNodeWithContentDescription("Blocco di codice Python, 1 riga")
        block.performScrollTo().assertIsDisplayed()
        val size = block.fetchSemanticsNode().size
        assertTrue("dp=$dp font=$font rtl=$reverse depth=$levels size=$size", size.width >= 360)
        val label = compose.onNodeWithText("copia", useUnmergedTree = true)
        val body = compose.onNodeWithText(literal, useUnmergedTree = true)
        for (node in listOf(label, body)) {
          node.assertIsDisplayed()
          val results = mutableListOf<TextLayoutResult>()
          node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
          val layout = results.single()
          val description = "$dp dp font=$font rtl=$reverse levels=$levels text=${layout.layoutInput.text.text} " +
            "layout=${layout.size} width=${layout.multiParagraph.width} height=${layout.multiParagraph.height} " +
            "visible=${node.fetchSemanticsNode().boundsInRoot}"
          println(description)
          // Il paragrafo della label può occupare tutta la larghezza proposta dal
          // genitore. Controlla ogni glifo nella misura effettiva e nell'area visibile.
          val visible = node.fetchSemanticsNode().boundsInRoot
          assertEquals(description, 1, layout.lineCount)
          assertFalse(description, layout.isLineEllipsized(0))
          assertTrue(description, visible.width + 1 >= layout.size.width && visible.height + 1 >= layout.size.height)
          for (i in layout.layoutInput.text.indices) {
            val glyph = layout.getBoundingBox(i)
            assertTrue(description, glyph.left >= -1 && glyph.right <= layout.size.width + 1 &&
              glyph.top >= -1 && glyph.bottom <= layout.size.height + 1)
          }
        }
        compose.runOnIdle { clipboard.clearPrimaryClip() }
        label.performTouchInput { click() }
        compose.runOnIdle { assertEquals(literal, clipboard.primaryClip!!.getItemAt(0).text.toString()) }
        compose.mainClock.advanceTimeBy(1700)
      }
    }
  }

  @Test fun mixedTabCopiesResidualColumns() {
    val raw = "- ```py\n  if True:\n\tpass # [[apri:X]]  \n\n\t\tprint(1)   \n  ```\nFine [[apri:Y]]"
    compose.setContent {
      FluidTheme(settings = EngineSettings()) { FluidMarkdown(raw, options = FluidMarkdownOptions(true)) }
    }
    val button = compose.onNodeWithText("copia", useUnmergedTree = true)
    button.assertIsDisplayed().performTouchInput { click() }
    val expected = "if True:\n  pass # [[apri:X]]  \n\n  \tprint(1)   "
    val board = compose.activity.getSystemService(android.content.ClipboardManager::class.java)!!
    compose.runOnIdle { assertEquals(expected, board.primaryClip!!.getItemAt(0).text.toString()) }
    compose.onNodeWithText(expected, useUnmergedTree = true).assertIsDisplayed()
  }

  @Test fun blockAndCopy() {
    val code = (1..400).joinToString("\n") { "val n$it = $it" }
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          FluidMarkdown("```kotlin\n$code\n```", selectable = true)
        }
      }
    }
    val block = compose.onNodeWithContentDescription("Blocco di codice Kotlin, 400 righe")
    val node = block.fetchSemanticsNode()
    assertTrue(node.size.height > 400)
    val actions = node.config[SemanticsActions.CustomActions]
    compose.runOnIdle { actions.single { it.label == "Copia il codice" }.action() }
    val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)!!
    assertEquals(code, clipboard.primaryClip!!.getItemAt(0).text.toString())
    compose.runOnIdle { actions.single { it.label == "Leggi riga per riga" }.action() }
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(code).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    assertEquals(400, layouts.single().lineCount)
    assertTrue(layouts.single().layoutInput.text.spanStyles.size >= 800)
  }
}
