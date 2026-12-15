package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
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
import org.robolectric.shadows.ShadowTrace

/**
 * R39 · FY-73 · Le sezioni `Trace` asincrone dei modali, con l'host vero e il `Trace` di Robolectric (API 35).
 *
 * Un popover, un foglio e un avviso si aprono e si chiudono. A tracciamento acceso ognuno lascia tre sezioni chiuse
 * (`fluid.modal.open`, `fluid.modal.firstFrame`, `fluid.modal.close`) con lo stesso identificativo, diverso da quello degli
 * altri, e nessuna sezione resta aperta. A tracciamento spento (`Trace.isEnabled()` falso) non ne parte nessuna: il
 * `Trace` di Robolectric registrerebbe comunque le sezioni chiamate, quindi la prova vede se l'engine chiede prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39FY73ModalTraceTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val popover = mutableStateOf(false)
  private val sheet = mutableStateOf(false)
  private val alert = mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    ShadowTrace.reset()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    ShadowTrace.reset()
  }

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            BasicText("La pagina")
            FluidGlassModalPortal(visible = popover.value, onDismissRequest = { popover.value = false }, paneTitle = "Popover") {
              BasicText("Nel popover")
            }
            FluidGlassSheet(visible = sheet.value, onDismissRequest = { sheet.value = false }, paneTitle = "Foglio") {
              BasicText("Nel foglio")
            }
            FluidConfirmationDialog(
              visible = alert.value, onDismissRequest = { alert.value = false },
              title = "Eliminare la voce?", actions = listOf(FluidAlertAction("Elimina", {})),
            )
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun toggle(state: androidx.compose.runtime.MutableState<Boolean>) {
    compose.runOnIdle { state.value = true }
    compose.waitForIdle()
    compose.runOnIdle { state.value = false }
    compose.waitForIdle()
  }

  private fun modalSections(sections: Collection<ShadowTrace.AsyncTraceSection>) =
    sections.filter { it.sectionName.startsWith("fluid.modal.") }

  @Test fun `a tracciamento acceso ogni modale lascia tre sezioni in coppia col suo identificativo`() {
    ShadowTrace.setEnabled(true)
    scene()
    toggle(popover)
    toggle(sheet)
    toggle(alert)

    assertEquals("nessuna sezione dei modali resta aperta", emptyList<String>(),
      modalSections(ShadowTrace.getCurrentAsyncSections()).map { "${it.sectionName}#${it.cookie}" })
    val done = modalSections(ShadowTrace.getPreviousAsyncSections())
    val byCookie = done.groupBy { it.cookie }.mapValues { (_, list) -> list.map { it.sectionName }.toSet() }
    assertEquals("tre modali, tre identificativi: $byCookie", 3, byCookie.size)
    val expected = setOf("fluid.modal.open", "fluid.modal.firstFrame", "fluid.modal.close")
    byCookie.forEach { (cookie, names) -> assertEquals("le sezioni del modale $cookie", expected, names) }
  }

  @Test fun `a tracciamento spento nessuna sezione`() {
    ShadowTrace.setEnabled(false)
    scene()
    toggle(popover)
    toggle(sheet)
    toggle(alert)
    val all = modalSections(ShadowTrace.getCurrentAsyncSections()) + modalSections(ShadowTrace.getPreviousAsyncSections())
    assertTrue("nessuna sezione dei modali: ${all.map { it.sectionName }}", all.isEmpty())
  }
}
