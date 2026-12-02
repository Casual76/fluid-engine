package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidSyncAction
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * F8.67 · Le richieste M-72 (seconda parte) e M-76 di Pampa Mail, nell'albero vero di una `FluidScreen` con la barra
 * dichiarata. Questa classe usa solo la DSL che c'era già, quindi compila anche sulla base `1fc4ca7` e lì cade.
 *
 * - **M-72 · Un controllo dentro un elemento libero.** `item { … }` senza nome, tocco e menu è un controllo suo: TalkBack lo
 *   legge col suo nome e lo attiva, e il dito lo tocca. Sulla base la barra ne cancellava la semantica
 *   (`clearAndSetSemantics` sulla faccia): `FluidSyncAction` lì dentro non c'era per TalkBack.
 * - **M-76 · L'anteprima del menu contestuale.** Un'ancora di `fluidContextMenuAnchor` dentro un elemento della barra, col
 *   menu aperto dal tocco sul bersaglio della barra (come l'avatar di Mail): la card sollevata deve mostrare l'elemento.
 *   Sulla base registrava solo sotto il dito sull'ancora, e il bersaglio della barra sta sopra: la card era vuota (il
 *   cerchio bianco visto da Mail).
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p67ItemControlsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** La pagina col tema e l'host dei modali, come un'app: i fogli e i menu si aprono lì. */
  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    advance(900)
  }

  /** Il nodo che TalkBack trova con questo nome e che si può attivare (il doppio tocco). */
  private fun clickable(name: String): SemanticsNode {
    val found = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes()
    assertTrue("TalkBack non trova «$name»: ${found.size} nodi", found.isNotEmpty())
    return found.firstOrNull { SemanticsActions.OnClick in it.config }
      ?: error("«$name» non si attiva con TalkBack: ${found.map { it.config }}")
  }

  private fun tap(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun shows(text: String): Boolean = compose.onAllNodes(
    hasText(text, substring = true) or hasContentDescription(text, substring = true), useUnmergedTree = true,
  ).fetchSemanticsNodes().isNotEmpty()

  // --- M-72 · Un controllo dentro un elemento libero ---------------------------------------------------------------

  @Test fun `un controllo dentro un elemento libero si legge e si tocca con TalkBack e col dito`() {
    var hits = 0
    show {
      FluidScreen(title = "Posta", toolbar = {
        item("controllo") {
          Box(
            Modifier
              .size(32.dp)
              .clickable(role = Role.Button) { hits++ }
              .semantics { contentDescription = "Controllo interno" },
          )
        }
      }) {
        items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
    val control = clickable("Controllo interno")
    assertEquals("il ruolo del controllo resta il suo", Role.Button, control.config.getOrNull(SemanticsProperties.Role))
    tap(control)
    assertEquals("il doppio tocco di TalkBack arriva al controllo", 1, hits)

    val id = control.id
    compose.onNode(SemanticsMatcher("nodo $id") { it.id == id }).performTouchInput { click(center) }
    advance(600)
    assertEquals("anche il dito arriva al controllo", 2, hits)
  }

  @Test fun `FluidSyncAction dentro un elemento libero si legge, si tocca e apre il suo dettaglio`() {
    var retries = 0
    val status = SyncStatus(state = SyncState.ERROR, message = "Il server della posta non risponde")
    show {
      FluidScreen(title = "Posta", toolbar = {
        item("sync") { FluidSyncAction(status = status, onRetry = { retries++ }) }
      }) {
        items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
    // Il nome è quello che l'indicatore si dà da solo: niente da ricopiare nell'app.
    val sync = clickable("Sincronizzazione non riuscita")
    tap(sync)
    assertTrue("il dettaglio è aperto", shows("Il server della posta non risponde"))
    val retry = compose.onAllNodesWithText("Riprova adesso").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    tap(retry)
    assertEquals(1, retries)
    assertFalse("il dettaglio si chiude", shows("Il server della posta non risponde"))
  }

  @Test fun `un elemento col nome o col tocco resta un bersaglio solo, con la faccia muta`() {
    var taps = 0
    show {
      FluidScreen(title = "Posta", toolbar = {
        item("avatar", label = "Account", onClick = { taps++ }) {
          Box(Modifier.size(32.dp).semantics { contentDescription = "Faccia" })
        }
      }) {
        items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
    // Come prima: il nome lo dice il bersaglio della barra, e la faccia non si legge una seconda volta.
    assertTrue(compose.onAllNodesWithContentDescription("Faccia").fetchSemanticsNodes().isEmpty())
    tap(clickable("Account"))
    assertEquals(1, taps)
  }

  // --- M-76 · L'anteprima del menu contestuale dentro la barra ------------------------------------------------------

  private val mark = Color(0xFFE0115F)

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap,
        { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun Bitmap.count(color: Color): Int {
    var n = 0
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    for (p in pixels) {
      val c = Color(p)
      if (abs(c.red - color.red) < 0.1f && abs(c.green - color.green) < 0.1f && abs(c.blue - color.blue) < 0.1f) n++
    }
    return n
  }

  @Test fun `il menu contestuale aperto dal bersaglio della barra mostra l'elemento, non una card vuota`() {
    show {
      val menu = rememberFluidContextMenu(actions = {
        listOf(FluidContextAction("Tutti gli account") {}, FluidContextAction("Impostazioni") {})
      })
      FluidScreen(title = "Posta", toolbar = {
        item("avatar", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = { menu.open() }) {
          Box(Modifier.size(32.dp).fluidContextMenuAnchor(menu)) {
            Box(Modifier.fillMaxSize().background(mark))
          }
        }
      }) {
        items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }
    val before = window().count(mark)
    assertTrue("l'avatar si vede nella barra ($before px)", before > 400)
    tap(clickable("Account"))
    advance(900)
    assertTrue("il menu è aperto", shows("Tutti gli account"))
    val lifted = window().count(mark)
    assertTrue("la card sollevata mostra l'avatar ($lifted px; nella barra erano $before)", lifted > before / 2)
  }
}
