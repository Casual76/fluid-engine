package dev.antigravity.fluidengine.sample.novita

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantActions
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantCard
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantCardOptions
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantDock
import dev.antigravity.fluidengine.aiui.strings.FluidAssistantStrings
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import org.junit.Assert.*
import org.junit.Test

/** Il sample compila come consumatore delle librerie. I descrittori da soli non verificano
 * a quale parametro il compilatore Kotlin assegni una lambda fuori dalle parentesi. */
class R38P6SourceTest {
  @Test fun defaultsAndBody() {
    val create = ::FluidAssistantCardOptions
    val defaults = create(380.dp, null, true, null, null, null, null)
    val options = FluidMarkdownOptions(links = false)
    val configured = FluidAssistantCardOptions.withMarkdown(options, showSwitchLine = false) { _, _ -> }
    assertSame(options, configured.markdownOptions)
    assertFalse(configured.showSwitchLine)
    assertNotNull(configured.body)
    assertSame(options, FluidAssistantCardOptions.withMarkdown(markdownOptions = options).markdownOptions)
    val body: @Composable (String, Boolean) -> Unit = { _, _ -> }
    val calls = listOf(
      FluidAssistantCardOptions { _, _ -> },
      FluidAssistantCardOptions(body = body),
      FluidAssistantCardOptions(380.dp, null, true, null, null, null, body),
    )
    assertNull(defaults.body)
    for (call in calls) {
      assertNotNull(call.body)
      assertEquals(defaults.markdownOptions, call.markdownOptions)
      assertTrue(call.markdownOptions.hideChipMarkers)
    }
  }

  @Suppress("unused")
  @Composable
  private fun consumer(s: AssistantState, b: GlassBackdropState, a: FluidAssistantActions) {
    val words = FluidAssistantStrings()
    val body: @Composable (String, Boolean) -> Unit = { _, _ -> }
    val options = FluidMarkdownOptions(links = false)
    FluidAssistantCard(s, null, b, {}, {}, { _, _ -> })
    FluidAssistantCard(s, null, b, {}, {}, { _, _ -> }) { _, _ -> }
    FluidAssistantCard(s, null, b, {}, {}, { _, _ -> }, body = body)
    FluidAssistantCard(s, null, b, {}, {}, { _, _ -> }, Modifier, {}, words, { it.id }, 380.dp, null, null, null, true, null, null, body)
    FluidAssistantCard(s, null, b, {}, {}, { _, _ -> }, markdownOptions = options, body = body)
    FluidAssistantDock(s, MicLevel(), null, b, a)
    FluidAssistantDock(s, MicLevel(), null, b, a) { }
    FluidAssistantDock(s, MicLevel(), null, b, a, onClose = {})
    FluidAssistantDock(s, MicLevel(), null, b, a, Modifier, words, { it.id }, emptyList(), 3, 280.dp, true, null, {})
    FluidAssistantDock(s, MicLevel(), null, b, a, markdownOptions = options, onClose = {})
  }
}
