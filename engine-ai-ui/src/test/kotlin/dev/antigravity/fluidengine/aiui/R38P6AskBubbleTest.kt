package dev.antigravity.fluidengine.aiui

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.widget.Magnifier
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
@OptIn(ExperimentalFoundationApi::class)
class R38P6AskBubbleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val clipboard get() = compose.activity.getSystemService(ClipboardManager::class.java)!!
  private var state by mutableStateOf<AssistantState>(AssistantState.Idle)
  private val tapped = mutableListOf<AnswerChip>()
  private var menu: TextContextMenuDataProvider? = null

  private fun showBubble(softBreak: String = " ") {
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f), LocalTextContextMenuToolbarProvider provides toolbar) {
          val done = state as? AssistantState.Done
          FluidAssistantBubble(
            (state as? AssistantState.Answering)?.partial ?: done?.answer.orEmpty(),
            markdownOptions = FluidAssistantMarkdownOptions.copy(softBreak = softBreak, links = true),
            contentKey = "nb", streaming = done == null, settled = done != null, selectable = true,
            modifier = Modifier.padding(20.dp), chips = done?.chips.orEmpty(),
            chipLabel = { "azione ${it.value}" }, onChip = { tapped += it },
            below = { done?.followUps?.forEach { Text(it.value!!) } },
          )
        }
      }
    }
  }

  private fun show(liveOrDone: AssistantState) {
    compose.runOnIdle { state = liveOrDone }
    compose.waitForIdle()
  }

  private fun copySelection(node: SemanticsNodeInteraction, index: Int): String {
    val layouts = mutableListOf<TextLayoutResult>()
    node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val pos = layouts.single().getBoundingBox(index).center
    compose.runOnIdle { menu = null; clipboard.clearPrimaryClip() }
    node.performTouchInput { longClick(pos) }
    compose.waitUntil(3000) { menu != null }
    val session = object : TextContextMenuSession { override fun close() {} }
    for (labels in listOf(listOf("Seleziona tutto", "Select all"), listOf("Copia", "Copy"))) {
      compose.runOnIdle {
        menu!!.data().components.filterIsInstance<TextContextMenuItem>()
          .single { entry -> labels.any { entry.label.equals(it, ignoreCase = true) } }.onClick(session)
      }
      compose.waitForIdle()
    }
    return clipboard.primaryClip!!.getItemAt(0).text.toString()
  }

  // Robolectric non crea la superficie della lente. Il gesto e il menu restano quelli di Compose.
  @Implements(Magnifier::class)
  class NoLens {
    @Implementation fun show(x: Float, y: Float) = Unit
    @Implementation fun show(x: Float, y: Float, centerX: Float, centerY: Float) = Unit
    @Implementation fun dismiss() = Unit
    @Implementation fun update() = Unit
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun inlineExampleStaysSelectableAndNeverBecomesAnAction() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) {
      for (prefix in listOf("\u00a0>", " \t\u00a0\t >", "\u202f>", "\u00a0-", "\u00a01.", "Testo$nl\u00a0>")) {
        val suffix = if (prefix.startsWith(" ")) " coda oltre la soglia di pubblicazione." else ""
        val raw = "$prefix a `x$nl[[apri:X]]`$suffix"
        val local = LocalAnswer(if (suffix.isEmpty()) listOf(raw) else listOf(raw.take(25), raw.drop(25)))
        val done = local.ask()
        val direct = ChipParser.parse(raw)
        assertTrue(direct.chips.isEmpty())
        assertEquals(raw, local.partials.last().partial)
        assertEquals(if (suffix.isEmpty()) 1 else 2, local.partials.size)
        val sign = if (prefix.startsWith("Testo")) "Testo >" else prefix.trim()
        val expected = "$sign a x [[apri:X]]$suffix"
        for (s in listOf(local.partials.last(), done, done.copy(answer = direct.text, chips = direct.chips))) {
          show(s)
          compose.onNodeWithText("azione X").assertDoesNotExist()
          val node = compose.onNodeWithText(expected, useUnmergedTree = true).assertIsDisplayed()
          val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
          assertTrue(text.spanStyles.any {
            it.start == expected.indexOf("x ") && it.end == expected.indexOf("]]") + 2 && it.item.background != Color.Unspecified
          })
          if (s === done) assertEquals(expected, copySelection(node, expected.indexOf("a ")))
        }
      }
    }
    assertTrue(tapped.isEmpty())
  }

  private fun frame(): Bitmap {
    compose.mainClock.advanceTimeBy(1300)
    compose.waitForIdle()
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return image
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun literalPrefixKeepsTheSamePixelsCodeAndSelectionAfterAsk() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) for ((prefix, _, sign) in literalPrefixes) {
      val raw = "$prefix a `x$nl[[apri:X]]`"
      val expected = "$sign a x [[apri:X]]"
      val local = LocalAnswer(raw.chunked(13))
      val done = local.ask()
      fun checkBubble(s: AssistantState): Bitmap {
        show(s)
        val image = frame()
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(0)
        val node = compose.onNodeWithText(expected, useUnmergedTree = true).assertIsDisplayed()
        val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(text.spanStyles.any {
          it.start == expected.indexOf("x ") && it.end == expected.length && it.item.background != Color.Unspecified
        })
        if (s is AssistantState.Done) assertEquals(expected, copySelection(node, expected.indexOf('a')))
        return image
      }
      val live = checkBubble(local.partials.single())
      val saved = checkBubble(done)
      assertTrue(raw, live.sameAs(saved))
      live.recycle()
      saved.recycle()
    }
    assertTrue(tapped.isEmpty())
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun realQuoteAndExternalChipStayActionable() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) {
      for ((prefix, literal) in listOf(" \t>" to false, " \t1." to false, "\u00a0>" to true, "\u00a0\u2009>" to true)) {
        val body = "> a x [[apri:X]] [[ignoto:Z]]"
        val raw = "$prefix a `x$nl[[apri:X]]`" +
          if (literal) " [[ignoto:Z]]$nl[[apri:Y]]$nl[[segue:Ancora?]]" else ""
        val local = LocalAnswer(listOf(raw))
        val done = local.ask(followUps = 2)
        val expected = AnswerChip("apri", if (literal) "Y" else "X")
        tapped.clear()
        show(local.partials.single())
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(0)
        // Le due interruzioni morbide prima dei marcatori sono ancora nel parziale.
        if (literal) compose.onNodeWithText("$body  ", useUnmergedTree = true).assertIsDisplayed()
        show(done)
        if (!literal) {
          compose.onNodeWithText("[[apri:X]]", substring = true, useUnmergedTree = true).assertDoesNotExist()
        } else {
          compose.onNodeWithText("azione X").assertDoesNotExist()
          compose.onNodeWithText(body, useUnmergedTree = true).assertIsDisplayed()
          compose.onAllNodesWithText("Ancora?").assertCountEquals(1)
        }
        compose.onNodeWithText("azione ${expected.value}").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(expected), tapped)
        if (literal) {
          val node = compose.onNodeWithText(body, useUnmergedTree = true)
          assertEquals(body, copySelection(node, body.indexOf('a')))
        }
      }
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun listAndExternalLineKeepTheirOwnDelimitersAndActions() {
    showBubble()
    val x = "[[apri:X]]"
    val y = "[[apri:Y]]"
    for (nl in listOf("\n", "\r\n")) for (tick in listOf("`", "``")) {
      val first = "esempio ${tick}x"
      for ((source, last, code) in listOf(
        Triple("$x$tick", tick, null),
        Triple("$tick$x$tick", x, x),
        Triple("$x $tick$y$tick", y, y),
      )) {
        val a = " - $first$nl $source."
        val local = LocalAnswer(listOf(a, " Due. Tre"))
        val done = local.ask()
        val chips = if (code == x) emptyList() else listOf(AnswerChip("apri", "X"))
        assertEquals(chips, done.chips)
        tapped.clear()
        val body = "$last. Due. Tre"
        fun checkBubble(s: AssistantState): Bitmap {
          show(s)
          val image = frame()
          val end = s is AssistantState.Done
          compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(if (end) chips.size else 0)
          compose.onNodeWithText(first, useUnmergedTree = true).assertIsDisplayed()
          // Nel grezzo rimane lo spazio fra l'azione nascosta e il codice esterno.
          val line = if (!end && code == y) " $body" else body
          val node = compose.onNodeWithText(line, useUnmergedTree = true).assertIsDisplayed()
          val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
          val styled = text.spanStyles.filter { it.item.background != Color.Unspecified }
          assertEquals(listOfNotNull(code), styled.map { text.text.substring(it.start, it.end) })
          return image
        }
        val live = checkBubble(local.partials.last())
        val saved = checkBubble(done)
        if (chips.isEmpty()) assertTrue(a, live.sameAs(saved))
        live.recycle()
        saved.recycle()
        if (chips.isNotEmpty()) {
          compose.onNodeWithText("azione X").assertIsDisplayed().performTouchInput { click() }
          compose.waitForIdle()
        }
        assertEquals(chips, tapped)
        val node = compose.onNodeWithText(first, useUnmergedTree = true)
        assertEquals("•\n$first\n$body", copySelection(node, 0))
      }
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun removingActionsKeepsTheCodeInTheSelection() = checkActions(" ")

  @Test
  @Config(shadows = [NoLens::class])
  fun selectedPythonCommentKeepsTheConfiguredBreak() = checkActions("\n")

  private fun checkActions(soft: String) {
    showBubble(soft)
    val x = "[[apri:X]]"
    val y = "[[apri:Y]]"
    val tail = " Due. Tre"
    for (nl in listOf("\n", "\r\n")) for ((source, code, copy) in listOf(
      Triple("$x - esempio ```x$nl $y```.", "x$soft$y", "•\nesempio x$soft$y."),
      Triple("$x - nota.$nl esempio ```x$nl$y```.", "x$soft$y", "•\nnota.${soft}esempio x$soft$y."),
      Triple("$x - esempio ``x$nl - $x$nl ``$y``.", y, "•\nesempio ``x\n$y."),
      Triple("- vera.$nl $x - nota.$nl 2. esempio ``x$nl ``$y``.", y, "•\nvera.\n•\nnota.\n2.\nesempio ``x\n$y."),
      Triple("nota `x$nl- $x```# nota$nl   print(a) `a` ``b`` fine $y```.",
        "# nota${soft}print(a) `a` ``b`` fine $y", "nota `x\n- # nota${soft}print(a) `a` ``b`` fine $y."),
      Triple("$x - esempio `x$nl 2. $y`.", "x${soft}2. $y", "•\nesempio x${soft}2. $y."),
      Triple(">$x - esempio `x$nl>$y`.", "x$soft$y", "•\nesempio x$soft$y."),
      Triple(">>$x - esempio ``x$nl>>2. $y``.", "x${soft}2. $y", "•\nesempio x${soft}2. $y."),
      Triple(">$x - esempio$nl>2. `x $y`.", "x $y", "•\nesempio${soft}2. x $y."),
      Triple("$x - ```# nota$nl print(a)```.", "# nota${soft}print(a)", "•\n# nota${soft}print(a)."),
      Triple("$x - ```# nota$nl print(a) `a` ``b`` fine```.", "# nota${soft}print(a) `a` ``b`` fine",
        "- # nota${soft}print(a) `a` ``b`` fine."),
      Triple("nota.$nl$x 2. ```# nota$nl print(a)```.", "# nota${soft}print(a)", "nota.${soft}2. # nota${soft}print(a)."),
      Triple("- esempio `x$nl - $x$nl `$y`.", y, "•\nesempio `x\n$y."),
      Triple("- esempio ``x$nl> $x$nl ``$y``.", y, "•\nesempio ``x\n$y."),
    )) {
      val local = LocalAnswer(listOf(source, tail))
      val done = local.ask()
      tapped.clear()
      for (s in local.partials + done) {
        show(s)
        val words = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true)
          .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }
        val styled = words.flatMap { word ->
          word.spanStyles.filter { it.item.background != Color.Unspecified }.map { word.text.substring(it.start, it.end) }
        }
        assertEquals(source, listOf(code), styled)
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(if (s === done) 1 else 0)
      }
      compose.onNodeWithText("azione X").assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(listOf(AnswerChip("apri", "X")), tapped)
      val anchor = when {
        copy.startsWith("nota `") -> "nota `x"
        "esempio" in copy -> "esempio"
        else -> "nota"
      }
      val first = compose.onNodeWithText(anchor, substring = true, useUnmergedTree = true)
      assertEquals(copy + tail, copySelection(first, 0))
    }
  }

  @Test fun copyingListFenceExcludesTheActionAndTail() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) for ((exit, body) in listOf(
      "[[apri:X]] " to "pass", "[[apri:X]]\t" to "pass", "[[apri:X]]" to "pass",
      "- [[apri:X]]$nl - " to "if True:\n    pass", "> [[apri:X]]$nl\t> " to "if True:\n    pass",
      "[[apri:X]]$nl - " to "if True:\n    pass", "- [[apri:X]]$nl - esempio `x$nl " to "if True:\n    pass",
    )) {
      val source = body.replace("\n", "$nl  ")
      val raw = "- ```py$nl  $source$nl$exit`[[apri:Y]]`."
      val local = LocalAnswer(listOf(raw, " Due. Tre"))
      val done = local.ask()
      tapped.clear()
      for (s in local.partials + done) {
        show(s)
        compose.onNodeWithText(body, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("[[apri:Y]].", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(if (s === done) 1 else 0)
      }
      compose.onNodeWithText("azione X").assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(listOf(AnswerChip("apri", "X")), tapped)
      compose.mainClock.advanceTimeBy(1700)
      compose.runOnIdle { clipboard.clearPrimaryClip() }
      compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(body, clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
  }

  @Test fun closingTheFenceKeepsTheWholeCommonTabInTheCopiedBlock() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) {
      val source = "1. ~~~~py$nl\tif True:$nl\t    pass  $nl[[apri:X]]$nl - `[[apri:Y]]`."
      val local = LocalAnswer(listOf(source, " Due. Tre"))
      val done = local.ask()
      for (s in local.partials) {
        show(s)
        compose.onNodeWithText("if True:\n    pass  ", useUnmergedTree = true).assertIsDisplayed()
      }
      show(done)
      compose.mainClock.advanceTimeBy(1700)
      compose.runOnIdle { clipboard.clearPrimaryClip() }
      compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals("if True:\n    pass  ", clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
  }

  @Test fun aCompactQuoteHasOneCopyActionPerProgram() {
    showBubble()
    for (nl in listOf("\n", "\r\n")) for (q in listOf(">", ">>")) {
      val first = "$q- ```py$nl$q  pass$nl$q- [[apri:X]]$nl"
      val second = "$q 2. ~~~~py$nl$q    print(a)$nl$q    ~~~~$nl"
      for (extra in listOf("", second)) {
        val local = LocalAnswer(listOf(first + extra + q + "Fine.", " Due. Tre"))
        val done = local.ask()
        val programs = if (extra.isEmpty()) listOf("pass") else listOf("pass", "print(a)")
        for (s in local.partials + done) {
          show(s)
          compose.onNodeWithText("Fine.", substring = true, useUnmergedTree = true).assertIsDisplayed()
          for (program in programs) compose.onNodeWithText(program, useUnmergedTree = true).assertIsDisplayed()
        }
        compose.mainClock.advanceTimeBy(1900)
        val buttons = compose.onAllNodesWithText("copia", useUnmergedTree = true)
        buttons.assertCountEquals(programs.size)
        for ((i, program) in programs.withIndex()) {
          compose.runOnIdle { clipboard.clearPrimaryClip() }
          buttons[i].assertIsDisplayed().performTouchInput { click() }
          compose.waitForIdle()
          assertEquals(program, clipboard.primaryClip!!.getItemAt(0).text.toString())
          compose.mainClock.advanceTimeBy(1900)
        }
      }
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun exposedItemKeepsTheNumberAndTheIndependentSelection() {
    showBubble("\n")
    val y = "[[apri:Y]]"
    val x = "[[apri:X]]"
    for (nl in listOf("\n", "\r\n")) for ((source, expected) in listOf(
      " - vera.$nl  $x - nota ``x$nl ``$y``." to "•\nvera.\n•\nnota ``x\n$y.",
      "- vera.$nl $x - ```a$nl  `b` ``c`` d```.$nl 2. esempio ``x$nl ``$y``." to
        "•\nvera.\n- a\n`b` ``c`` d.\n2.\nesempio ``x\n$y.",
    )) {
      val local = LocalAnswer(listOf(source, " Due. Tre"))
      val done = local.ask()
      tapped.clear()
      for (s in local.partials + done) {
        show(s)
        val node = compose.onNodeWithText(y, substring = true, useUnmergedTree = true).assertIsDisplayed()
        val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(text.spanStyles.any { it.item.background != Color.Unspecified && text.text.substring(it.start, it.end) == y })
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(if (s === done) 1 else 0)
      }
      compose.onNodeWithText("azione X").assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(listOf(AnswerChip("apri", "X")), tapped)
      assertEquals("$expected Due. Tre", copySelection(compose.onNodeWithText("vera.", useUnmergedTree = true), 0))
    }
  }

  @Test fun copyingAfterALiteralMarkerReturnsPythonInsteadOfTheTail() {
    showBubble("\n")
    for (nl in listOf("\n", "\r\n")) for (body in listOf("print(a)", "print(\"[[apri:Y]]\")")) {
      val raw = "- [[apri:X]]```# nota$nl   print(a) `a` ``b`` fine```.${nl}2. ```py$nl   $body$nl   ```${nl}Fine."
      val local = LocalAnswer(listOf(raw, " Due. Tre"))
      val done = local.ask()
      for (s in local.partials + done) {
        show(s)
        compose.onNodeWithText(body, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Fine.", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("azione ", substring = true).assertCountEquals(if (s === done) 1 else 0)
      }
      compose.runOnIdle { clipboard.clearPrimaryClip() }
      compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(body, clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
  }

  @Test fun pythonCopiesTheSameColumnsAfterAsk() {
    showBubble()
    val fence = "```"
    for (nl in listOf("\n", "\r\n")) for ((source, code) in listOf(
      "\t1. ${fence}py\n\t   if True:\n\t\tpass\n\t   $fence" to "if True:\n pass",
      "   1. ${fence}py\n      if True:\n      \tpass\n      $fence" to "if True:\n\tpass",
      "- ${fence}py\n  if True:\n\tpass # [[apri:X]]\n  $fence" to "if True:\n  pass # [[apri:X]]",
      "${fence}py\nif True:\n\tpass # [[apri:X]]   \n\n" to "if True:\n\tpass # [[apri:X]]   \n\n",
    )) {
      val raw = source.replace("\n", nl)
      val local = LocalAnswer(listOf(raw))
      val done = local.ask()
      val direct = ChipParser.parse(raw)
      assertEquals(raw, direct.text)
      assertTrue(direct.chips.isEmpty())
      for (s in listOf(local.partials.single(), done, done.copy(answer = direct.text, chips = direct.chips))) {
        show(s)
        compose.onNodeWithText("azione X").assertDoesNotExist()
        compose.onNodeWithText(code, useUnmergedTree = true).assertIsDisplayed()
        if (s === done) {
          compose.runOnIdle { clipboard.clearPrimaryClip() }
          compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
          compose.waitForIdle()
          assertEquals(code, clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
      }
      assertEquals(raw, done.answer)
    }
  }

  @Test fun theNestedProgramAndItsNumberKeepTheirColumns() {
    showBubble()
    val x = "[[apri:X]]"
    val z = "[[apri:Z]]"
    val py = " 2. ```py\n    pass\n    ```\nFine."
    for (prefix in listOf(" $x - ```a\n  `b` ``c`` d```.", " $x\n segue.", " $x - nota.\n $z\n segue.")) {
      val local = LocalAnswer(listOf("- vera.\n$prefix\n$py", " Due. Tre"))
      val done = local.ask()
      fun columns(s: AssistantState): List<Float> {
        show(s)
        compose.mainClock.advanceTimeBy(600)
        return listOf("2.", "pass").map {
          compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
        }
      }
      val live = columns(local.partials.last())
      assertEquals(live, columns(done))
      compose.mainClock.advanceTimeBy(1900)
      compose.runOnIdle { clipboard.clearPrimaryClip() }
      compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals("pass", clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun selectionAfterRemovedContinuationKeepsTheExternalCode() {
    showBubble()
    val y = "[[apri:Y]]"
    for (prefix in listOf("  [[apri:X]]", "  [[apri:X]] - nota.\n  [[apri:Z]]")) {
      val source = " - vera.\n$prefix\n  altro ``x\n ``$y``."
      val local = LocalAnswer(listOf(source, " Due. Tre"))
      val done = local.ask()
      tapped.clear()
      for (s in local.partials + done) {
        show(s)
        val node = compose.onNodeWithText(y, substring = true, useUnmergedTree = true).assertIsDisplayed()
        val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(text.spanStyles.any { it.item.background != Color.Unspecified && text.text.substring(it.start, it.end) == y })
        compose.onNodeWithText("azione Y").assertDoesNotExist()
      }
      for (chip in done.chips) compose.onNodeWithText("azione ${chip.value}").performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(done.chips, tapped)
      val note = if (done.chips.size == 2) "•\nnota.\n" else ""
      assertEquals("•\nvera.\n${note}altro ``x\n$y. Due. Tre",
        copySelection(compose.onNodeWithText("vera.", useUnmergedTree = true), 0))
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun selectionAfterTwoDifferentRemovalsKeepsLiteralY() {
    showBubble()
    val y = "[[apri:Y]]"
    val local = LocalAnswer(listOf("- vera.\n [[apri:X]]\n - [[apri:Z]]\n testo ``x\n$y``.", " Due. Tre"))
    val done = local.ask()
    for (s in local.partials + done) {
      show(s)
      val node = compose.onNodeWithText(y, substring = true, useUnmergedTree = true).assertIsDisplayed()
      val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
      assertTrue(text.spanStyles.any { it.item.background != Color.Unspecified && text.text.substring(it.start, it.end) == "x $y" })
      compose.onNodeWithText("azione Y").assertDoesNotExist()
    }
    for (action in listOf("X", "Z")) compose.onNodeWithText("azione $action").performTouchInput { click() }
    compose.waitForIdle()
    assertEquals(listOf("X", "Z"), tapped.map { it.value })
    assertEquals("•\nvera.\ntesto x $y. Due. Tre", copySelection(compose.onNodeWithText("vera.", useUnmergedTree = true), 0))
  }

  @Test fun aSiblingAndAChildDoNotCollapseToTheSameColumn() {
    showBubble()
    val columns = mutableListOf<List<Float>>()
    for (leading in listOf(" ", "")) {
      val a = "$leading- madre.\n\n  testo.\n\n 2. ```py\n    pass\n    ```\nFine."
      val local = LocalAnswer(listOf(a, " Due. Tre"))
      val done = local.ask()
      val states = (local.partials + done).map { s ->
        show(s)
        compose.mainClock.advanceTimeBy(600)
        listOf("2.", "pass").map {
          compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
        }
      }
      assertEquals(3, states.size)
      assertEquals(states.first(), states[1])
      assertEquals(states.first(), states.last())
      columns += states.last()
    }
    assertTrue(columns.first().zip(columns.last()).all { (sibling, child) -> sibling < child })
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun restartingAListPreservesTheNumbersInTheBubbleAndSelection() {
    showBubble()
    val x = "[[apri:X]]"
    val z = "[[apri:Z]]"
    for (prefix in listOf("  7. Prima.\n   $x\n  > $z", "  7. Prima.\n  > $z", "7. Prima.\n> $z")) {
      val local = LocalAnswer(listOf("$prefix\n 2. Importa.\n 3. Esporta.", " Due. Tre"))
      val done = local.ask()
      for (state in local.partials + done) {
        show(state)
        for (number in listOf("7.", "2.", "3.")) compose.onNodeWithText(number, useUnmergedTree = true).assertIsDisplayed()
        for (number in listOf("8.", "9.")) compose.onNodeWithText(number, useUnmergedTree = true).assertDoesNotExist()
      }
      val first = compose.onNodeWithText("Prima.", useUnmergedTree = true)
      assertEquals("7.\nPrima.\n2.\nImporta.\n3.\nEsporta. Due. Tre", copySelection(first, 0))
    }
  }

  @Test fun twoProgramsRemainSiblingsAfterRemovingAnExternalQuote() {
    showBubble()
    val a = " - Prima.\n  [[apri:X]]\n > [[apri:Z]]\n 2. ~~~py\n    pass\n    ~~~\n\n 3. ~~~py\n    print(a)\n    ~~~\nFine."
    val local = LocalAnswer(listOf(a, " Due. Tre"))
    val done = local.ask()
    val columns = (local.partials + done).map { state ->
      show(state)
      compose.mainClock.advanceTimeBy(600)
      listOf("2.", "pass", "3.", "print(a)").map {
        compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
      }
    }
    assertEquals(3, columns.size)
    assertEquals(columns.first().take(2), columns.first().takeLast(2))
    assertEquals(listOf(columns.first(), columns.first()), columns.drop(1))
    for ((index, body) in listOf("pass", "print(a)").withIndex()) {
      compose.mainClock.advanceTimeBy(1900)
      compose.runOnIdle { clipboard.clearPrimaryClip() }
      compose.onAllNodesWithText("copia", useUnmergedTree = true)[index].assertIsDisplayed().performTouchInput { click() }
      compose.waitForIdle()
      assertEquals(body, clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun returningFromAChildCopiesTheNumbersAtTheSurvivingLevel() {
    showBubble()
    val head = " 7. Prima.\n   - Dettaglio.\n"
    for ((quote, start) in listOf(" > [[apri:Z]]" to 2, "  > [[apri:Z]]" to 8)) {
      val local = LocalAnswer(listOf(head + quote + "\n 2. Importa.\n 2. Esporta.", " Due. Tre"))
      val done = local.ask()
      for (s in local.partials + done) {
        show(s)
        for (n in listOf(7, start, start + 1)) {
          compose.onNodeWithText("$n.", useUnmergedTree = true).assertIsDisplayed()
        }
      }
      val first = compose.onNodeWithText("Prima.", useUnmergedTree = true)
      assertEquals("7.\nPrima.\n–\nDettaglio.\n$start.\nImporta.\n${start + 1}.\nEsporta. Due. Tre",
        copySelection(first, 0))
    }
  }

  @Test fun twoOccurrencesOfOneRetainTheirOwnColumnsAndTheCode() {
    showBubble()
    val program = "print('[[apri:Y]]')"
    val raw = "1. Prima.\n\n   [[apri:X]]\n   1. ~~~py\n      $program\n      ~~~\n1. Ultima."
    val local = LocalAnswer(listOf(raw, " Due. Tre"))
    val done = local.ask()
    val positions = (local.partials + done).map { s ->
      show(s)
      compose.mainClock.advanceTimeBy(600)
      val ones = compose.onAllNodesWithText("1.", useUnmergedTree = true).assertCountEquals(2)
        .fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.boundsInRoot.left }
      val rest = listOf(program, "2.").map {
        compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
      }
      ones + rest
    }
    assertEquals(3, positions.size)
    val first = positions.first()
    assertEquals(first[0], first[3])
    assertTrue(first[0] < first[1] && first[1] < first[2])
    assertEquals(listOf(first, first), positions.drop(1))
    compose.onNodeWithText("azione Y").assertDoesNotExist()
    compose.onNodeWithText("azione X").performTouchInput { click() }
    compose.runOnIdle { clipboard.clearPrimaryClip() }
    compose.onNodeWithText("copia", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click() }
    compose.waitForIdle()
    assertEquals(listOf("X"), tapped.map { it.value })
    assertEquals(program, clipboard.primaryClip!!.getItemAt(0).text.toString())
  }

  @Test
  @Config(shadows = [NoLens::class])
  fun siblingListsRestartWithoutNewTextInTheSelection() {
    showBubble()
    val a = "7. Prima.\n 1. Uno.\n > [[apri:X]]\n 1. Due.\n > [[apri:Z]]\n 1. Tre.\n7. Ultima."
    val local = LocalAnswer(listOf(a, " Due. Tre"))
    val done = local.ask()
    val columns = (local.partials + done).map { s ->
      show(s)
      compose.mainClock.advanceTimeBy(600)
      compose.onAllNodesWithText("1.", useUnmergedTree = true).assertCountEquals(3)
        .fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.boundsInRoot.left }
    }
    assertEquals(1, columns.flatten().distinct().size)
    val first = compose.onNodeWithText("Prima.", useUnmergedTree = true)
    assertEquals("7.\nPrima.\n1.\nUno.\n1.\nDue.\n1.\nTre.\n8.\nUltima. Due. Tre", copySelection(first, 0))
  }
}
