package dev.antigravity.fluidengine.sample

import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-74 · Il popover modale nell'albero che legge TalkBack.
 *
 * La pagina porta `fluidGlassModalObscured(descendants = true)`. Col menu «+» aperto (forma di `FluidAttachmentMenu`:
 * sorgente e `FluidPresentationMode.Modal`) TalkBack trova solo il popover: le tre righe, nell'ordine, e niente della
 * pagina sotto; quindi il primo passo di TalkBack è nel contenuto, subito dopo il tasto che l'ha aperto (che non è più
 * raggiungibile finché il popover è aperto). Nemmeno l'ancora del fuoco da 1 dp dell'host (A11-E27) è nell'albero.
 * Chiuso il popover, la pagina torna tutta.
 *
 * Qui i nodi si leggono uno per uno dal fornitore di Compose, senza la regola degli antenati di `F8p48MailA11yTest`:
 * un nodo della pagina «sentito» qui è un nodo che TalkBack raggiunge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39P74PopoverTalkBackTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val visible = mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}, modifier: Modifier = Modifier) {
    Box(modifier.testTag(name).size(width = 160.dp, height = 44.dp).clickable(onClick = onClick)) { BasicText(name) }
  }

  private fun scene() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val namespace = rememberFluidGlassNamespace()
        val source = remember(namespace) { FluidTransitionSource("aggiungi", namespace) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(
              Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants = true),
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Stop("Prima")
              Stop("Aggiungi", onClick = { visible.value = true }, modifier = Modifier.fluidTransitionSource("aggiungi", namespace))
              Stop("Dopo")
            }
            FluidGlassModalPortal(
              visible = visible.value, onDismissRequest = { visible.value = false },
              presentation = FluidGlassModalPresentation.Popover, paneTitle = "Allega", source = source,
              compactAdaptation = FluidCompactAdaptation.Popover, mode = FluidPresentationMode.Modal,
            ) { Rows.forEach { Stop(it) } }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** I nodi che TalkBack raggiunge, nell'ordine dell'albero: quelli che il fornitore dà come visibili all'utente. */
  private fun heard(): List<AccessibilityNodeInfo> {
    val provider = checkNotNull(view.accessibilityNodeProvider) { "il fornitore di accessibilità di Compose" }
    return compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
      .mapNotNull { provider.createAccessibilityNodeInfo(it.id) }
      .filter { it.isVisibleToUser }
  }

  private fun AccessibilityNodeInfo.name(): String = listOfNotNull(text, contentDescription).joinToString(" ").trim()

  private fun List<AccessibilityNodeInfo>.names() = map { it.name() }.filter { it.isNotEmpty() }

  private fun List<AccessibilityNodeInfo>.dump() = joinToString("\n") {
    val bounds = android.graphics.Rect().also(it::getBoundsInScreen)
    "  ${it.className} «${it.name()}» focus=${it.isFocusable} $bounds"
  }

  @Test fun `col popover modale aperto TalkBack legge solo il contenuto, nell'ordine`() {
    scene()
    assertTrue("a popover chiuso la pagina si sente", heard().names().containsAll(Page))

    compose.runOnIdle { visible.value = true }
    compose.waitForIdle()
    val open = heard()
    val names = open.names()
    assertTrue("niente della pagina sotto il popover:\n${open.dump()}", names.none { it in Page })
    assertEquals("le righe del popover, nell'ordine:\n${open.dump()}", Rows, names.filter { it in Rows })
    // L'ancora del fuoco da 1 dp (2 px a xhdpi) non è un nodo che TalkBack raggiunge (A11-E27).
    val tiny = open.filter { val r = android.graphics.Rect().also(it::getBoundsInScreen); r.width() <= 2 && r.height() <= 2 }
    assertTrue("nessun nodo da 1 dp nell'albero:\n${tiny.dump()}", tiny.isEmpty())

    compose.runOnIdle { visible.value = false }
    compose.waitForIdle()
    val closed = heard()
    assertTrue("chiuso il popover la pagina torna tutta:\n${closed.dump()}", closed.names().containsAll(Page))
    assertTrue("e il popover non c'è più:\n${closed.dump()}", closed.names().none { it in Rows })
  }

  private companion object {
    val Page = listOf("Prima", "Aggiungi", "Dopo")
    val Rows = listOf("Foto", "File", "Posizione")
  }
}
