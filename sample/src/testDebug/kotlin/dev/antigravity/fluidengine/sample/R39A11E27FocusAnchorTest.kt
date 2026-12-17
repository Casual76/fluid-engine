package dev.antigravity.fluidengine.sample

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · A11-E27 · L'ancora del fuoco da 1 dp dell'host dei modali e del cassetto non è un nodo di TalkBack.
 *
 * L'host (per i pannelli che bloccano la pagina) e il cassetto chiedono il fuoco a un `Box` da 1 dp focalizzabile: è lì
 * che la tastiera arriva quando il contenuto non ha niente da prendere il fuoco, e il ritorno del cassetto parte da lì.
 * Prima della R39 quel quadratino era anche un nodo dell'albero di accessibilità, visibile e senza nome: TalkBack ci si
 * fermava («senza etichetta»). Ora porta `hideFromAccessibility()`: il fuoco della tastiera ci arriva come prima (in
 * modalità tocco e in modalità tastiera), TalkBack non lo vede.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39A11E27FocusAnchorTest(private val descendants: Boolean) {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** Il nodo che ha il fuoco: deve esserci, ed essere l'ancora da 1 dp (2 px a xhdpi). */
  private fun anchor(what: String): SemanticsNode {
    val focused = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("$what: un solo nodo col fuoco", 1, focused.size)
    val node = focused.single()
    val size = node.size
    assertTrue("$what: il fuoco sta sull'ancora da 1 dp ($size)", size.width <= 2 && size.height <= 2)
    return node
  }

  private fun assertHidden(what: String, node: SemanticsNode) {
    val provider = assertNotNullAnd(view.accessibilityNodeProvider)
    val info = provider.createAccessibilityNodeInfo(node.id)
    assertTrue("$what: l'ancora non è un nodo che TalkBack raggiunge (${info?.className}, visibile=${info?.isVisibleToUser})",
      info == null || !info.isVisibleToUser)
  }

  private fun <T : Any> assertNotNullAnd(value: T?): T { assertNotNull(value); return value!! }

  private fun modal(keyboard: Boolean) {
    val visible = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      if (keyboard) {
        val input = LocalInputModeManager.current
        SideEffect { input.requestInputMode(InputMode.Keyboard) }
      }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fluidGlassModalObscured(descendants)) { BasicText("La pagina") }
            // Un contenuto senza niente che prenda il fuoco: il fuoco va all'ancora, come prima della R39.
            FluidGlassModalPortal(visible = visible.value, onDismissRequest = { visible.value = false }, paneTitle = "Avviso") {
              BasicText("Solo testo")
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.runOnIdle { visible.value = true }
    compose.waitForIdle()
  }

  @Test fun `host dei modali in modalità tocco - il fuoco va all'ancora e TalkBack non la vede`() {
    modal(keyboard = false)
    assertHidden("host, tocco", anchor("host, tocco"))
  }

  @Test fun `host dei modali in modalità tastiera - il fuoco va all'ancora e TalkBack non la vede`() {
    modal(keyboard = true)
    assertHidden("host, tastiera", anchor("host, tastiera"))
  }

  private fun drawer(keyboard: Boolean) {
    val state = FluidDrawerState()
    compose.setContent {
      view = LocalView.current
      if (keyboard) {
        val input = LocalInputModeManager.current
        SideEffect { input.requestInputMode(InputMode.Keyboard) }
      }
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          BasicText("La pagina")
          FluidDrawer(state = state, backdrop = null, paneTitle = "Cartelle") {
            item { BasicText("Posta in arrivo") }
          }
        }
      }
    }
    compose.waitForIdle()
    compose.runOnIdle { state.open() }
    compose.waitForIdle()
  }

  @Test fun `cassetto in modalità tocco - il fuoco va all'ancora e TalkBack non la vede`() {
    drawer(keyboard = false)
    assertHidden("cassetto, tocco", anchor("cassetto, tocco"))
  }

  @Test fun `cassetto in modalità tastiera - il fuoco va all'ancora e TalkBack non la vede`() {
    drawer(keyboard = true)
    assertHidden("cassetto, tastiera", anchor("cassetto, tastiera"))
  }

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
  }
}
