package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-74 · Alla chiusura del popover modale il fuoco della tastiera torna al tasto che l'ha aperto.
 *
 * La pagina porta `fluidGlassModalObscured(descendants = true)` (A11-E6): il contenitore che nasconde la pagina sotto il
 * modale è anche quello che ricorda dove stava il fuoco, e lo ridà alla chiusura (Esc, Indietro, tocco sul velo). Prima
 * della R39 il nodo col fuoco spariva con il popover e il fuoco ripartiva dall'inizio della pagina. Con la firma di sempre
 * è ancora così, e la prova lo dice.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39P74PopoverReturnFocusTest(private val descendants: Boolean) {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val visible = mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}, modifier: Modifier = Modifier) {
    Box(modifier.testTag(name).size(width = 160.dp, height = 44.dp).clickable(onClick = onClick)) { BasicText(name) }
  }

  private fun scene(attachment: Boolean) {
    compose.setContent {
      val input = LocalInputModeManager.current
      SideEffect { input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val namespace = rememberFluidGlassNamespace()
        val source = remember(namespace) { FluidTransitionSource("aggiungi", namespace) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(
              Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants),
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Stop("Prima")
              Stop(Opener, onClick = { visible.value = true }, modifier = Modifier.fluidTransitionSource("aggiungi", namespace))
              Stop("Dopo")
            }
            if (attachment) {
              FluidGlassModalPortal(
                visible = visible.value, onDismissRequest = { visible.value = false },
                presentation = FluidGlassModalPresentation.Popover, paneTitle = "Allega", source = source,
                compactAdaptation = FluidCompactAdaptation.Popover, mode = FluidPresentationMode.Modal,
              ) { listOf("Foto", "File", "Posizione").forEach { Stop(it) } }
            } else {
              FluidGlassModalPortal(visible = visible.value, onDismissRequest = { visible.value = false }, paneTitle = "Allega") {
                listOf("Foto", "File", "Posizione").forEach { Stop(it) }
              }
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun focused(): String? = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }

  private fun key(key: Key) {
    compose.onRoot().performKeyInput { pressKey(key) }
    compose.waitForIdle()
  }

  /** La firma di sempre non ricorda il tasto: il fuoco non resta nel pannello chiuso e riparte dall'inizio della pagina. */
  private val back: String get() = if (descendants) Opener else "Prima"

  private fun open() {
    compose.onNodeWithTag(Opener).requestFocus()
    compose.waitForIdle()
    key(Key.Enter)
    assertTrue("Invio apre il popover", visible.value)
    assertEquals("il fuoco è nel popover", "Foto", focused())
    key(Key.Tab)
    assertEquals("il fuoco è sulla seconda riga", "File", focused())
  }

  private fun check(attachment: Boolean) {
    scene(attachment)
    open()
    key(Key.Escape)
    assertFalse("Esc chiude", visible.value)
    assertEquals("dopo Esc il fuoco torna al tasto che ha aperto il popover", back, focused())
    key(Key.Tab)
    assertEquals("e il Tab riprende da lì", if (descendants) "Dopo" else Opener, focused())

    open()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertFalse("Indietro chiude", visible.value)
    assertEquals("dopo Indietro il fuoco torna al tasto che ha aperto il popover", back, focused())

    open()
    compose.runOnIdle { visible.value = false }
    compose.waitForIdle()
    assertEquals("chiuso dall'app, il fuoco torna al tasto", back, focused())
  }

  @Test fun `popover di base - Esc, Indietro e chiusura riportano il fuoco al tasto`() = check(attachment = false)

  @Test fun `menu piu' della barra di scrittura - Esc, Indietro e chiusura riportano il fuoco al tasto`() = check(attachment = true)

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))

    private const val Opener = "Aggiungi"
  }
}
