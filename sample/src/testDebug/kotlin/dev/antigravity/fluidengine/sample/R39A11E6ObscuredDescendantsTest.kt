package dev.antigravity.fluidengine.sample

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · A11-E6 · `Modifier.fluidGlassModalObscured(descendants = true)` toglie a TalkBack anche i figli della pagina.
 *
 * In Compose 1.10 `hideFromAccessibility()` nasconde solo il nodo che lo porta: con la firma di sempre,
 * `fluidGlassModalObscured()`, il contenitore della pagina sparisce ma i suoi tasti restano raggiungibili sotto un modale.
 * La variante nuova li toglie tutti finché un modale blocca la pagina, e li ridà quando si chiude. La firma di sempre fa
 * quello che faceva (le app che la usano non cambiano comportamento). Un popover parallelo non blocca la pagina: nessuna
 * delle due nasconde niente.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39A11E6ObscuredDescendantsTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val modal = mutableStateOf(false)
  private val parallel = mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable private fun Stop(name: String) {
    Box(Modifier.testTag(name).size(width = 160.dp, height = 44.dp).clickable {}) { BasicText(name) }
  }

  /** La pagina con l'una o l'altra firma; [descendants] null vuol dire la firma di sempre, `fluidGlassModalObscured()`. */
  private fun scene(descendants: Boolean?) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val namespace = rememberFluidGlassNamespace()
        val source = remember(namespace) { FluidTransitionSource("menu", namespace) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            val obscured = when (descendants) {
              null -> Modifier.fluidGlassModalObscured()
              else -> Modifier.fluidGlassModalObscured(descendants = descendants)
            }
            Column(Modifier.fillMaxSize().then(obscured).testTag(Container)) {
              Stop("Prima")
              Box(Modifier.fluidTransitionSource("menu", namespace)) { Stop("Seconda") }
            }
            FluidGlassModalPortal(visible = modal.value, onDismissRequest = { modal.value = false }, paneTitle = "Modale") {
              Stop("Nel modale")
            }
            FluidGlassModalPortal(
              visible = parallel.value, onDismissRequest = { parallel.value = false },
              presentation = FluidGlassModalPresentation.Popover, paneTitle = "Parallelo", source = source,
              compactAdaptation = FluidCompactAdaptation.Popover,
            ) { Stop("Nel parallelo") }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Per ogni nodo con un nome di prova, se il fornitore di Compose lo dà visibile a TalkBack. */
  private fun reachable(): Map<String, Boolean> {
    val provider = checkNotNull(view.accessibilityNodeProvider)
    return compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
      .mapNotNull { node ->
        val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: return@mapNotNull null
        tag to (provider.createAccessibilityNodeInfo(node.id)?.isVisibleToUser == true)
      }.toMap()
  }

  /** Un nodo che l'albero di prova non mostra più (figli tolti) conta come non raggiungibile. */
  private fun page() = reachable().let { found -> Page.associateWith { found[it] ?: false } }

  private fun buttons() = page().filterKeys { it in Buttons }

  private fun open(state: androidx.compose.runtime.MutableState<Boolean>, value: Boolean) {
    compose.runOnIdle { state.value = value }
    compose.waitForIdle()
  }

  @Test fun `la variante nuova toglie i figli della pagina sotto un modale e li ridà alla chiusura`() {
    scene(descendants = true)
    assertEquals("a modale chiuso i tasti si sentono", Buttons.associateWith { true }, buttons())
    open(modal, true)
    assertEquals("sotto il modale la pagina e i suoi figli non si sentono", Page.associateWith { false }, page())
    assertEquals("il modale si sente", true, reachable()["Nel modale"])
    open(modal, false)
    assertEquals("chiuso il modale la pagina torna", Buttons.associateWith { true }, buttons())
    open(parallel, true)
    assertEquals("un popover parallelo lascia la pagina", Buttons.associateWith { true }, buttons())
  }

  @Test fun `la firma di sempre nasconde solo il contenitore - i figli restano, come prima della R39`() {
    scene(descendants = null)
    open(modal, true)
    assertEquals("solo il contenitore sparisce", mapOf(Container to false, "Prima" to true, "Seconda" to true), page())
  }

  @Test fun `descendants = false fa quello che fa la firma di sempre`() {
    scene(descendants = false)
    open(modal, true)
    assertEquals("solo il contenitore sparisce", mapOf(Container to false, "Prima" to true, "Seconda" to true), page())
  }

  private companion object {
    const val Container = "pagina"
    val Buttons = listOf("Prima", "Seconda")
    val Page = listOf(Container) + Buttons
  }
}
