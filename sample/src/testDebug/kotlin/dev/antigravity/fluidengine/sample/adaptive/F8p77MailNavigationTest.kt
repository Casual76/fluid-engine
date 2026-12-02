package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidChromeController
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.FluidTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.77, le tre richieste di Pampa Mail sulla navigazione adattiva (report di F3.2, punti 8-10):
 * - M-89: la pillola sta sopra la barra di navigazione del sistema e la pagina resta a finestra intera; se l'app la toglie
 *   ancora al contenitore la pillola resta allo stesso posto (la barra non si conta due volte);
 * - M-90: un salto programmato in cima alla lista davanti (che non passa dallo scorrimento annidato) riapre la pillola;
 * - M-91: la navigazione si registra nel registro della chrome di fuori, così i modali della radice rifrangono la zona.
 *
 * La barra di sistema è finta: 48 px (24 dp a xhdpi) consegnati alla vista di Compose, come in `FluidAdaptiveStatusBarTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class F8p77MailNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("cartelle", "Cartelle archiviate", FluidIcons.Folder),
  )
  private lateinit var view: View
  private var insets = PaddingValues()

  private fun settle(ms: Int = 1_200) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun navigationBar(px: Int) {
    compose.runOnUiThread {
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), px > 0)
        .build()
      ViewCompat.dispatchApplyWindowInsets(view, bars)
    }
    settle(400)
  }

  /** La scheda «Posta» della pillola (le copie nascoste della riga non hanno semantica). */
  private fun pillBottom(): Dp = compose.onAllNodesWithText("Posta").onFirst().getBoundsInRoot().bottom

  private fun bottom(tag: String): Dp = compose.onNodeWithTag(tag).getBoundsInRoot().bottom

  private fun showPill(consumedOutside: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        view = LocalView.current
        val outer = if (consumedOutside) Modifier.fillMaxSize().navigationBarsPadding() else Modifier.fillMaxSize()
        Box(outer.testTag("contenitore")) {
          FluidAdaptiveNavigation(items, "posta", onSelect = {}) { padding ->
            insets = padding
            Box(Modifier.fillMaxSize().testTag("pagina"))
          }
        }
      }
    }
    settle()
  }

  @Test fun `M-89 la pillola sta sopra la barra di sistema e la pagina resta a finestra intera`() {
    showPill(consumedOutside = false)
    val pill = pillBottom()
    val page = bottom("pagina")
    navigationBar(48)
    assertEquals("la pillola sale di quanto è alta la barra di sistema", (pill - 24.dp).value, pillBottom().value, .5f)
    assertEquals("la pagina resta a finestra intera: ci scorre sotto", page.value, bottom("pagina").value, .5f)
    assertEquals("lo spazio in fondo è quello della pillola, la barra esclusa (la conta la pagina, come FluidScreen)",
      FluidTabBarDefaults.ContentInset.value, insets.calculateBottomPadding().value, .5f)
  }

  @Test fun `M-89 una barra di sistema gia tolta al contenitore non si conta due volte`() {
    showPill(consumedOutside = true)
    val pill = pillBottom()
    navigationBar(48)
    // Il contenitore si accorcia di 24 dp e la pillola sale con lui: di 24, non di 48.
    assertEquals((pill - 24.dp).value, pillBottom().value, .5f)
    assertEquals(bottom("contenitore").value, bottom("pagina").value, .5f)
  }

  @Test fun `M-89 tre tasti la pillola sopra la barra piu alta`() {
    showPill(consumedOutside = false)
    val pill = pillBottom()
    navigationBar(96)
    assertEquals((pill - 48.dp).value, pillBottom().value, .5f)
  }

  @Test fun `M-90 un salto programmato in cima riapre la pillola ripiegata`() {
    lateinit var list: LazyListState
    lateinit var scope: CoroutineScope
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        list = rememberLazyListState()
        scope = rememberCoroutineScope()
        FluidAdaptiveNavigation(items, "posta", onSelect = {}) {
          FluidScreen(title = "Elenco", modifier = Modifier.testTag("pagina"), listState = list) {
            items(80) { Text("Riga $it", Modifier.height(56.dp)) }
          }
        }
      }
    }
    settle()
    assertTrue(compose.onAllNodesWithText("Cartelle archiviate").fetchSemanticsNodes().isNotEmpty())
    compose.onNodeWithTag("pagina").performTouchInput { swipeUp(startY = bottom * .8f, endY = bottom * .2f) }
    settle()
    // Ripiegata: le altre schede escono dall'albero (il criterio di F8p51NavigationTest).
    assertEquals(0, compose.onAllNodesWithText("Cartelle archiviate").fetchSemanticsNodes().size)
    assertTrue(list.firstVisibleItemIndex > 0)
    compose.runOnIdle { scope.launch { list.scrollToItem(0) } }
    settle()
    assertEquals(0, list.firstVisibleItemIndex)
    assertTrue("in cima la pillola è di nuovo aperta",
      compose.onAllNodesWithText("Cartelle archiviate").fetchSemanticsNodes().isNotEmpty())
  }

  @Test fun `M-90 lo scorrimento col dito la ripiega ancora`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidAdaptiveNavigation(items, "posta", onSelect = {}) {
          FluidScreen(title = "Elenco", modifier = Modifier.testTag("pagina")) {
            items(80) { Text("Riga $it", Modifier.height(56.dp)) }
          }
        }
      }
    }
    settle()
    compose.onNodeWithTag("pagina").performTouchInput { swipeUp(startY = bottom * .8f, endY = bottom * .5f) }
    settle()
    assertEquals(0, compose.onAllNodesWithText("Cartelle archiviate").fetchSemanticsNodes().size)
  }

  @Test fun `M-91 la navigazione si vede dal registro della radice e una pagina sopra vince`() {
    lateinit var root: FluidChromeController
    var detail by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        root = rememberFluidChromeController()
        ProvideFluidChrome(controller = root, bottomInset = 0.dp, scrollToTop = remember { FluidScrollToTopBus() }) {
          Box(Modifier.fillMaxSize()) {
            FluidAdaptiveNavigation(items, "posta", onSelect = {}) {
              FluidScreen(title = "Elenco") { items(20) { Text("Riga $it", Modifier.height(56.dp)) } }
            }
            if (detail) FluidScreen(title = "Dettaglio") { item { Text("Il messaggio") } }
          }
        }
      }
    }
    settle()
    val zone: GlassBackdropState? = root.activeBackdrop.value
    assertNotNull("i modali della radice vedono il fondale della navigazione, non quello di riserva", zone)
    compose.runOnIdle { detail = true }
    settle()
    assertNotNull(root.activeBackdrop.value)
    assertNotSame("la pagina di dettaglio, registrata dopo e davanti, vince", zone, root.activeBackdrop.value)
    compose.runOnIdle { detail = false }
    settle()
    assertSame("chiusa la pagina, torna la zona", zone, root.activeBackdrop.value)
  }
}
