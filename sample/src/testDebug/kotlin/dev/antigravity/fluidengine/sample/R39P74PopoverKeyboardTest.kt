package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.test.withKeyDown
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
 * R39 · P-74 · Il popover che blocca la pagina si comporta da modale, come su iOS, con la tastiera.
 *
 * Una pagina con tre tasti («Prima», «Aggiungi», «Dopo») e il popover che «Aggiungi» apre, con tre righe (Foto, File,
 * Posizione). Due forme del popover modale: quella del portale di base (senza sorgente) e quella del menu «+» della barra
 * di scrittura (`FluidAttachmentMenu`: sorgente, `FluidPresentationMode.Modal`, `FluidCompactAdaptation.Popover`).
 *
 * Con la tastiera:
 * - all'apertura il fuoco entra nella prima riga del popover (prima andava su un'ancora invisibile da 1 dp);
 * - il Tab gira dentro le tre righe e non arriva mai alla pagina sotto (prima, dopo «Posizione», passava a «Prima»);
 * - Maiusc+Tab gira all'indietro dentro le righe;
 * - Esc chiude il popover (in Robolectric Esc non ricade su Indietro: lo deve gestire l'host), e così Indietro.
 *
 * Ogni prova gira con le due varianti di `fluidGlassModalObscured`.
 *
 * Il popover parallelo (il portale con sorgente, senza `mode`) resta com'era: non prende il fuoco e lascia la pagina.
 * Il ritorno del fuoco al tasto è in [R39P74PopoverReturnFocusTest]; l'albero di TalkBack in [R39P74PopoverTalkBackTest].
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39P74PopoverKeyboardTest(private val descendants: Boolean) {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val visible = mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private enum class Form { Base, Attachment, Parallel }

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}, modifier: Modifier = Modifier) {
    Box(modifier.testTag(name).size(width = 160.dp, height = 44.dp).clickable(onClick = onClick)) { BasicText(name) }
  }

  private fun scene(form: Form) {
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
              Stop(First)
              Stop(Opener, onClick = { visible.value = true }, modifier = Modifier.fluidTransitionSource("aggiungi", namespace))
              Stop(Last)
            }
            val rows: @Composable ColumnScope.() -> Unit = { Rows.forEach { Stop(it) } }
            when (form) {
              Form.Base -> FluidGlassModalPortal(
                visible = visible.value, onDismissRequest = { visible.value = false }, paneTitle = "Allega", content = rows,
              )
              Form.Attachment -> FluidGlassModalPortal(
                visible = visible.value, onDismissRequest = { visible.value = false },
                presentation = FluidGlassModalPresentation.Popover, paneTitle = "Allega", source = source,
                compactAdaptation = FluidCompactAdaptation.Popover, mode = FluidPresentationMode.Modal, content = rows,
              )
              Form.Parallel -> FluidGlassModalPortal(
                visible = visible.value, onDismissRequest = { visible.value = false },
                presentation = FluidGlassModalPresentation.Popover, paneTitle = "Allega", source = source,
                compactAdaptation = FluidCompactAdaptation.Popover, content = rows,
              )
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Il nome del nodo che ha il fuoco ora, letto dall'albero (null se non ce l'ha nessuno con un nome). */
  private fun focused(): String? = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }

  private fun key(key: Key, shift: Boolean = false) {
    compose.onRoot().performKeyInput { if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key) }
    compose.waitForIdle()
  }

  /** Il fuoco sul tasto «Aggiungi» e Invio: il popover si apre. */
  private fun openWithKeyboard() {
    compose.onNodeWithTag(Opener).requestFocus()
    compose.waitForIdle()
    assertEquals("prima di aprire il fuoco sta sul tasto", Opener, focused())
    key(Key.Enter)
    assertTrue("Invio sul tasto apre il popover", visible.value)
  }

  private fun checkModal(form: Form) {
    scene(form)
    openWithKeyboard()
    assertEquals("$form: all'apertura il fuoco entra nel contenuto", Rows.first(), focused())

    val forward = List(7) { key(Key.Tab); focused() ?: "nessuno" }
    assertEquals("$form: col Tab il fuoco gira dentro il popover e non arriva alla pagina",
      listOf("File", "Posizione", "Foto", "File", "Posizione", "Foto", "File"), forward)

    val backward = List(4) { key(Key.Tab, shift = true); focused() ?: "nessuno" }
    assertEquals("$form: con Maiusc+Tab gira all'indietro dentro il popover",
      listOf("Foto", "Posizione", "File", "Foto"), backward)

    key(Key.Escape)
    assertFalse("$form: Esc chiude il popover", visible.value)
    compose.onNodeWithTag(Rows.first()).assertDoesNotExist()

    openWithKeyboard()
    assertEquals("$form: riaperto, il fuoco rientra nel contenuto", Rows.first(), focused())
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertFalse("$form: Indietro chiude il popover", visible.value)
  }

  @Test fun `popover di base - il fuoco entra, il Tab resta dentro, Esc e Indietro chiudono`() = checkModal(Form.Base)

  @Test fun `menu piu' della barra di scrittura - il fuoco entra, il Tab resta dentro, Esc e Indietro chiudono`() =
    checkModal(Form.Attachment)

  @Test fun `il popover parallelo resta com'era - il fuoco resta sul tasto e il Tab raggiunge la pagina`() {
    scene(Form.Parallel)
    openWithKeyboard()
    assertEquals("il parallelo non prende il fuoco", Opener, focused())
    key(Key.Tab)
    val next = focused()
    assertTrue("dal tasto il Tab va avanti (pagina o popover): $next", next != null && next != Opener)
  }

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))

    private const val First = "Prima"
    private const val Opener = "Aggiungi"
    private const val Last = "Dopo"
    private val Rows = listOf("Foto", "File", "Posizione")
  }
}
