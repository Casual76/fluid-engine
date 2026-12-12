package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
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
class R38P63UserBubbleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun inheritedInkOnlyInsideBubble() {
    var dark by mutableStateOf(false)
    var variant by mutableIntStateOf(0)
    var colors = FluidBubbleColors(Color.Unspecified, Color.Unspecified)
    var interior = Color.Unspecified
    var leading = Color.Unspecified
    var below = Color.Unspecified
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        colors = when (variant) {
          0 -> FluidBubbleDefaults.colors()
          1 -> FluidBubbleDefaults.neutralColors()
          else -> FluidBubbleColors(Color.Black, Color.White)
        }
        CompositionLocalProvider(LocalContentColor provides Color.Black) {
          FluidUserBubble("Domanda", markdown = true, colors = colors,
            leading = { leading = LocalContentColor.current; Text("A") },
            attachments = {
              interior = LocalContentColor.current
              Text("Foto")
              Text("Colore", color = Color.Magenta)
            },
            below = { below = LocalContentColor.current; Text("B") })
        }
      }
    }
    for (night in listOf(false, true)) for (i in 0..2) {
      compose.runOnIdle { dark = night; variant = i }
      compose.waitForIdle()
      val a = interior.luminance()
      val b = colors.container.luminance()
      val contrast = (maxOf(a,b) + 0.05f) / (minOf(a,b) + 0.05f)
      println("dark=$night variant=$i contrast=$contrast")
      assertTrue("Contrasto $contrast", contrast >= 4.5f)
      assertEquals(colors.content, interior)
      assertEquals(Color.Black, leading)
      assertEquals(Color.Black, below)
      val layouts = mutableListOf<TextLayoutResult>()
      compose.onNodeWithText("Colore", useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
      assertEquals(Color.Magenta, layouts.single().layoutInput.style.color)
    }
  }

  @Test fun markdownWrapsShortAnswer() {
    var markdown by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidUserBubble("Sì", markdown = markdown, actions = listOf(FluidMessageAction("Modifica") {}))
      }
    }
    fun bounds() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).fetchSemanticsNode().boundsInRoot
    val original = bounds()
    compose.runOnIdle { markdown = true }
    val actual = bounds()
    assertEquals(original.right, actual.right, 1f)
    assertEquals(original.width, actual.width, 1f)
  }

  @Test fun realWrappedLines() {
    var body by mutableStateOf("")
    var scale by mutableFloatStateOf(1f)
    var collapse by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(2f, scale), LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidUserBubble(body, markdown = true, collapse = if (collapse) FluidBubbleCollapse() else null)
        }
      }
    }
    for (font in listOf(1f, 1.5f)) for (prefix in listOf("> ", "- ", "12. ", "> - ")) {
      val observed = mutableSetOf<Int>()
      for (n in listOf(42, 36, 22, 16, 20, 24, 28, 32, 38, 40, 44, 46, 48, 50) + (10..52)) {
        val raw = "Mare ".repeat(n).trimEnd()
        compose.runOnIdle { scale = font; body = prefix + raw; collapse = false }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(raw, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val lines = layouts.single().lineCount
        if (lines !in 6..7 || !observed.add(lines)) continue
        compose.runOnIdle { collapse = true }
        val expected = if (lines > 6) 1 else 0
        println("font=$font prefix=$prefix words=$n lines=$lines width=${layouts.single().size.width}")
        compose.onAllNodesWithText("Mostra tutto").assertCountEquals(expected)
        if (observed.size == 2) break
      }
      assertEquals("font=$font prefix=$prefix", setOf(6,7), observed)
    }
  }

  @Test fun orderedMarkerAndBodyShareTheLineBudget() {
    var start by mutableIntStateOf(10)
    var count by mutableIntStateOf(4)
    var scale by mutableFloatStateOf(1.5f)
    var compact by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f), LocalDensity provides Density(2f, scale)) {
          val question = (start until start + count).joinToString("\n") { "$it. Mare" }
          FluidUserBubble(question, markdown = true, collapse = if (compact) FluidBubbleCollapse() else null)
        }
      }
    }
    for (first in listOf(10, 100)) for (font in listOf(1.5f, 2f, 1f)) for (n in listOf(4, 6, 7)) {
      compose.runOnIdle { scale = font; count = n; start = first; compact = false }
      val layouts = mutableListOf<TextLayoutResult>()
      val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), true).fetchSemanticsNodes()
      compose.runOnIdle { nodes.forEach { it.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) } }
      val numbers = layouts.filter { it.layoutInput.text.text.endsWith(".") }
      val words = layouts.filter { it.layoutInput.text.text == "Mare" }
      assertEquals(n, numbers.size)
      assertEquals(n, words.size)
      val lines = numbers.zip(words).sumOf { (number, word) -> maxOf(number.lineCount, word.lineCount) }
      compose.runOnIdle { compact = true }
      compose.onAllNodesWithText("Mostra tutto").assertCountEquals(if (lines > 6) 1 else 0)
      assertTrue(numbers.all { it.lineCount == 1 && !it.hasVisualOverflow })
    }
  }

  @Test fun hiddenLinksCannotReceiveFocus() {
    val question = "[Prima](https://a.it)\n" + (2..8).joinToString("\n") { "Riga $it" } + "\n[Ultima](https://b.it)"
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidUserBubble(question, markdown = true, collapse = FluidBubbleCollapse())
      }
    }
    fun links() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true)
      .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }.flatMap { it.getLinkAnnotations(0, it.length) }
    compose.onNodeWithText("Ultima", substring = true, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(1, links().size)
    val focusable = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus), true).fetchSemanticsNodes()
    assertTrue(focusable.none { it.size.width == 0 || it.size.height == 0 })
    compose.onNodeWithText("Mostra tutto").performClick()
    assertEquals(2, links().size)
  }

  @Test fun collapseAndActions() {
    val question = (1..20).joinToString("\n") { "Riga $it" }
    val restore = StateRestorationTester(compose)
    restore.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidUserBubble(question, messageKey = "uno", collapse = FluidBubbleCollapse(), actions = listOf(FluidMessageAction("Modifica") {}), attachments = { Text("Foto") }, below = { Text("Sotto") })
      }
    }
    compose.onNodeWithText("Mostra tutto").assertIsDisplayed()
    compose.onNodeWithText("Foto", true, true).assertIsDisplayed()
    compose.onNodeWithText("Sotto").assertIsDisplayed()
    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    compose.onNodeWithText("Riga 1\nRiga 2\nRiga 3", useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    assertEquals(3, layouts.single().lineCount)
    val compact = compose.onNodeWithText("Mostra tutto")
    val bounds = compact.fetchSemanticsNode().boundsInRoot
    val config = compact.fetchSemanticsNode().config
    assertEquals("Compatta", config[SemanticsProperties.StateDescription])
    assertEquals(listOf("Modifica", "Mostra tutto"), config[SemanticsActions.CustomActions].map { it.label })
    assertNotNull(config[SemanticsActions.OnLongClick].action)
    compact.performTouchInput { click() }
    val full = compose.onNodeWithText("Mostra meno")
    assertTrue(full.fetchSemanticsNode().boundsInRoot.height > bounds.height)
    restore.emulateSavedInstanceStateRestore()
    full.assertIsDisplayed()
    val hide = full.fetchSemanticsNode().config[SemanticsActions.CustomActions].last()
    compose.runOnIdle { hide.action() }
    compact.assertIsDisplayed()
  }

  @Test fun lightweight() {
    val question = "# Prova 2*3*4 a*b snake_case\n**grassetto** *corsivo* `codice` [sito](https://a.it)\n- voce\n> citazione"
    compose.setContent {
      FluidTheme(settings = EngineSettings()) { FluidUserBubble(question, markdown = true) }
    }
    val body = compose.onNodeWithText("# Prova", substring = true, useUnmergedTree = true)
      .fetchSemanticsNode().config[SemanticsProperties.Text].single()
    assertEquals("# Prova 2*3*4 a*b snake_case\ngrassetto corsivo codice sito", body.text)
    assertTrue(body.spanStyles.any { it.item.fontWeight == androidx.compose.ui.text.font.FontWeight.Bold })
    assertTrue(body.spanStyles.any { it.item.fontStyle == androidx.compose.ui.text.font.FontStyle.Italic })
    assertEquals(1, body.getLinkAnnotations(0, body.length).size)
    compose.onNodeWithText("voce", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("citazione", useUnmergedTree = true).assertExists()
  }

  @Test fun pressAndHoldDoesNotExpand() {
    val question = "Domanda ".repeat(80)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            FluidUserBubble(question, collapse = FluidBubbleCollapse(), modifier = Modifier.padding(top = 120.dp),
              actions = listOf(FluidMessageAction("Modifica la domanda") {}))
            FluidGlassModalHost(state = host, backdrop = backdrop, modifier = Modifier.drawWithContent { })
          }
        }
      }
    }
    compose.onNodeWithText("Mostra tutto").performTouchInput { longClick() }
    compose.onNodeWithText("Modifica la domanda").assertExists()
    compose.onNodeWithText("Mostra meno").assertDoesNotExist()
  }

  @Test fun sameShapeInEveryState() {
    val enabled = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    try {
      checkShapes()
    } finally {
      FluidGlassDiagnostics.enabled = enabled
      FluidGlassDiagnostics.resetForTesting()
    }
  }

  private fun checkShapes() {
    val tail = FluidBubbleDefaults.TailShape as CornerBasedShape
    val density = Density(1f)
    for (h in listOf(40f, 44f, 200f)) {
      val size = Size(160f, h)
      assertEquals(6f, tail.bottomEnd.toPx(size, density), 0f)
      assertEquals(22f, tail.bottomStart.toPx(size, density), 0f)
      for (direction in LayoutDirection.entries) {
        val outline = tail.createOutline(size, direction, density)
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
        val pixels = android.graphics.Bitmap.createBitmap(160, h.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(pixels).drawPath(path.asAndroidPath(), android.graphics.Paint())
        assertEquals(direction == LayoutDirection.Ltr, pixels.getPixel(157, h.toInt() - 3) != 0)
        assertEquals(direction == LayoutDirection.Rtl, pixels.getPixel(2, h.toInt() - 3) != 0)
        pixels.recycle()
      }
    }
    var direction by mutableStateOf(LayoutDirection.Ltr)
    var model by mutableStateOf(FluidGlassModel.Liquid)
    var dark by mutableStateOf(false)
    var glass by mutableStateOf(false)
    val user = "Domanda"
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        val canvas = rememberGlassBackdrop()
        val neutral = FluidBubbleDefaults.neutralColors()
        for (pair in listOf(neutral, FluidBubbleDefaults.colors())) {
          val a = pair.container.luminance()
          val b = pair.content.luminance()
          check((maxOf(a,b) + 0.05f) / (minOf(a,b) + 0.05f) >= 4.5f)
        }
        Box {
          Box(Modifier.fillMaxSize().glassBackdropSource(canvas).background(MaterialTheme.colorScheme.surface))
          CompositionLocalProvider(LocalFluidCanvasBackdrop provides canvas, LocalFluidGlassModel provides model,
            LocalLayoutDirection provides direction, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
            Column {
              FluidUserBubble(user, shape = tail, colors = neutral, glass = glass)
              FluidQueuedBubble(user, {}, shape = tail, colors = neutral, glass = glass)
              FluidLiveBubble(AssistantState.Answering(user, "Risposta", ProviderId.GROQ), null, { _, _ -> },
                shape = tail, colors = neutral, glass = glass)
            }
          }
        }
      }
    }
    for (rtl in LayoutDirection.entries) for (theme in listOf(false, true)) for (material in FluidGlassModel.entries) for (on in listOf(false, true)) {
      compose.runOnIdle { direction = rtl; dark = theme; model = material; glass = on }
      val nodes = compose.onAllNodesWithText(user, useUnmergedTree = true).fetchSemanticsNodes()
      assertEquals(3, nodes.size)
      val surfaces = compose.runOnIdle { FluidGlassDiagnostics.liveSurfaces }
      assertEquals("Vetro $material con richiesta $on ($surfaces)", if (on) 3 else 0, surfaces[material] ?: 0)
      val left = nodes.first().boundsInRoot.left
      assertTrue(nodes.all { it.boundsInRoot.left == left })
      assertEquals(rtl == LayoutDirection.Ltr, left > 200f)
    }
  }
}
