package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.catalog.RowsAndSheetsDemo
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.29b · L'avviso con un campo (`FluidPromptAlert`) dopo la ricreazione vera dell'attività: il testo scritto resta.
 *
 * F8.29 fa tornare lo stato salvato **dentro** un modale; `FluidPromptAlert` però teneva il campo in un `remember` dove
 * l'avviso è dichiarato, quindi anche un avviso che l'app riapre tornava al testo iniziale. Nella galleria «Rinomina» e
 * «Calibra» (pagina «Righe e fogli») tenevano anche l'«aperto» in un `remember`, e l'avviso spariva.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class F8p29bPromptRecreateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun recreate(content: @Composable () -> Unit) {
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
  }

  private fun fieldText(): String? = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
    .singleOrNull()?.config?.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text

  private fun write(text: String) {
    compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
    val field = compose.onNode(hasSetTextAction())
    field.performTextClearance()
    field.performTextInput(text)
    settle()
  }

  @Test fun `l avviso con un campo riaperto dall app tiene il testo scritto`() {
    val content: @Composable () -> Unit = {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        if (open) FluidPromptAlert(title = "Rinomina", initialValue = "Cucina", onDismissRequest = { open = false }, onConfirm = { open = false })
      }
    }
    compose.setContent(content)
    settle()
    write("Soggiorno")
    assertEquals("Soggiorno", fieldText())

    recreate(content)

    compose.waitUntil(5_000) { fieldText() != null }
    assertEquals("il testo scritto resta", "Soggiorno", fieldText())
  }

  @Test fun `scrivere in Rinomina sostituisce solo il nome del file`() {
    compose.setContent {
      Hosted {
        FluidPromptAlert(
          title = "Rinomina",
          initialValue = "Vacanze.zip",
          initialSelection = TextRange(0, 7),
          onDismissRequest = {},
          onConfirm = {},
        )
      }
    }
    compose.waitUntil(5_000) { fieldText() != null }
    val field = compose.onNode(hasSetTextAction())
    assertEquals(TextRange(0, 7), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    field.performTextInput("Mare")
    settle()
    assertEquals("Mare.zip", fieldText())
  }

  @Test fun `righe e fogli - Rinomina resta aperto col testo scritto`() {
    val content: @Composable () -> Unit = { Hosted { RowsAndSheetsDemo() } }
    compose.setContent(content)
    settle()
    val row = hasText("Rinomina") and hasClickAction()
    // La riga sta nel capitolo dei fogli, sotto la piega: la lista la compone solo quando ci si arriva.
    compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(row)
    settle()
    compose.waitUntil(5_000) { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodes(row)[0].performSemanticsAction(SemanticsActions.OnClick)
    settle()
    write("Soggiorno")

    recreate(content)

    val back = runCatching { compose.waitUntil(5_000) { fieldText() != null } }.isSuccess
    assertTrue("dopo la ricreazione «Rinomina» non c'è più", back)
    assertEquals("il testo scritto resta", "Soggiorno", fieldText())
  }
}
