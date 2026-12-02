package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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
 * F8.48 · La richiesta M-56 di Pampa Mail (dal suo F2.8): l'albero dell'accessibilità, letto come lo leggono TalkBack e
 * `agent-device` (il fornitore di nodi di Compose, solo i nodi visibili all'utente), nella forma della shell di Mail.
 *
 * 1. Col menu di vetro aperto le schede della pillola e «Scrivi», che stanno accanto alle pagine e non dentro la scatola
 *    che l'app nasconde con `fluidGlassModalObscured()`, non si devono raggiungere.
 * 2. Nelle pagine con l'indietro e senza azioni («Informazioni», «Pannello di debug») non ci deve essere un pulsante
 *    senza nome accanto a «Torna all'inizio» e «Indietro».
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p48MailA11yTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before
  fun talkBack() {
    // Un servizio di accessibilità acceso prima di setContent (come in F8p4ListsUiTest).
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /**
   * Quello che `agent-device` raggiunge: i nodi del fornitore di Compose visibili all'utente **con tutti i loro antenati
   * visibili** (UiAutomator non scende sotto un nodo invisibile). In Compose 1.10 `hideFromAccessibility()` rende
   * invisibile solo il nodo che lo porta: i figli restano visibili, e senza la regola degli antenati la pagina nascosta
   * dall'app sotto un modale risulterebbe raggiungibile.
   */
  private fun heard(): List<AccessibilityNodeInfo> {
    val provider = checkNotNull(view.accessibilityNodeProvider) { "il fornitore di accessibilità di Compose" }
    val nodes = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
    val infos = nodes.associate { it.id to provider.createAccessibilityNodeInfo(it.id) }
    fun visible(id: Int) = infos[id]?.isVisibleToUser ?: true
    return nodes.filter { node ->
      infos[node.id]?.isVisibleToUser == true &&
        generateSequence(node.parent) { it.parent }.all { visible(it.id) }
    }.mapNotNull { infos[it.id] }
  }

  private fun AccessibilityNodeInfo.name(): String = listOfNotNull(text, contentDescription).joinToString(" ").trim()

  private fun List<AccessibilityNodeInfo>.dump(): String = joinToString("\n") {
    val bounds = android.graphics.Rect().also(it::getBoundsInScreen)
    "  ${it.className} «${it.name()}» click=${it.isClickable} focus=${it.isFocusable} $bounds"
  }

  private fun List<AccessibilityNodeInfo>.hears(name: String) = any { it.name() == name }

  private val settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)

  // --- 1 · Il menu aperto copre la pillola come un dialogo ---------------------------------------------------------

  private lateinit var tabScroll: FluidFloatingTabBarScrollConnection

  /** La shell di Mail in piccolo: le pagine nascoste dall'app sotto un modale, la pillola accanto, l'host sopra. */
  private fun mailShell(folded: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings }) {
        val host = rememberFluidGlassModalHostState()
        val chrome = rememberFluidChromeController()
        val fallback = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
              Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().fluidGlassModalObscured()) {
                  FluidScreen(
                    title = "In arrivo",
                    actions = {
                      FluidBarAction(
                        icon = FluidIcons.Info,
                        contentDescription = "Account e impostazioni",
                        onClick = {},
                        actions = {
                          listOf(FluidContextAction("Impostazioni") {}, FluidContextAction("Informazioni") {})
                        },
                        opensOn = FluidMenuOpensOn.Tap,
                      )
                    },
                  ) {
                    items(30) { Text("Messaggio $it", Modifier.height(56.dp)) }
                  }
                }
                Box(Modifier.align(Alignment.BottomCenter)) {
                  tabScroll = rememberFluidFloatingTabBarScrollConnection(initialIsInline = folded)
                  FluidFloatingTabBar(
                    selectedTabKey = "posta",
                    scrollConnection = tabScroll,
                    backdrop = chrome.activeBackdrop.value ?: fallback,
                  ) {
                    tab("posta", { Text("Posta") }, { FluidIcon(FluidIcons.Home, null) }, {})
                    tab("cerca", { Text("Cerca") }, { FluidIcon(FluidIcons.Search, null) }, {})
                    standaloneTab("scrivi", { FluidIcon(FluidIcons.Favorite, "Scrivi") }, onClick = {})
                  }
                }
              }
            }
            FluidGlassModalHost(state = host, backdrop = chrome.activeBackdrop.value ?: fallback)
          }
        }
      }
    }
    advance(800)
  }

  @Test
  fun `M-56 - col menu di vetro aperto TalkBack non arriva alle schede della pillola ne' a Scrivi`() {
    mailShell()
    val before = heard()
    for (name in listOf("Posta", "Cerca", "Scrivi", "Messaggio 0")) {
      assertTrue("prima del menu «$name» si raggiunge:\n${before.dump()}", before.hears(name))
    }

    compose.onNodeWithContentDescription("Account e impostazioni").performClick()
    advance(1200)
    val open = heard()
    assertTrue("il menu non si è aperto:\n${open.dump()}", open.hears("Impostazioni"))
    // La pagina la nasconde l'app (`fluidGlassModalObscured`): qui solo per dire che la prova legge l'albero giusto.
    assertTrue("la pagina dietro il menu si raggiunge:\n${open.dump()}", !open.hears("Messaggio 0"))
    val behind = listOf("Posta", "Cerca", "Scrivi").filter { open.hears(it) }
    assertEquals("col menu aperto TalkBack raggiunge ancora:\n${open.dump()}", emptyList<String>(), behind)

    // Chiuso il menu la pillola torna.
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(1200)
    val closed = heard()
    assertTrue("il menu non si è chiuso:\n${closed.dump()}", !closed.hears("Impostazioni"))
    for (name in listOf("Posta", "Cerca", "Scrivi", "Messaggio 0")) {
      assertTrue("chiuso il menu «$name» non torna:\n${closed.dump()}", closed.hears(name))
    }
  }

  // --- M-61 · La scheda della pillola ripiegata ------------------------------------------------------------------

  @Test
  fun `M-61 - con la pillola ripiegata la scheda c'e', col nome e lo stato, e il tocco apre la pillola`() {
    mailShell(folded = true)
    assertTrue("la pillola non è ripiegata", tabScroll.isInline)
    val nodes = heard()
    assertTrue("«Scrivi» non c'è:\n${nodes.dump()}", nodes.hears("Scrivi"))
    assertTrue("ripiegata, «Cerca» non deve esserci:\n${nodes.dump()}", !nodes.hears("Cerca"))
    assertTrue("la scheda ripiegata «Posta» non si raggiunge:\n${nodes.dump()}", nodes.hears("Posta"))
    // Il nodo che si tocca è la scheda: il nome «Posta» sta sotto di lui (TalkBack lo legge da lì) ed è quella scelta.
    // Il testo «Posta» che si raggiunge (la pillola ripiegata tiene composte anche copie fuori dall'albero o invisibili).
    val provider = checkNotNull(view.accessibilityNodeProvider)
    val titles = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(AnnotatedString("Posta"))),
      useUnmergedTree = true).fetchSemanticsNodes()
    val tab = checkNotNull(titles.firstNotNullOfOrNull { title ->
      val info = provider.createAccessibilityNodeInfo(title.id)
      if (info?.isVisibleToUser != true) null
      else generateSequence(title) { it.parent }.firstOrNull { SemanticsActions.OnClick in it.config }
    }) { "nessun nodo che si tocca sopra un «Posta» visibile" }
    val info = checkNotNull(provider.createAccessibilityNodeInfo(tab.id))
    assertTrue("la scheda non si tocca", info.isClickable)
    // Come le schede della pillola aperta: `selected` senza ruolo, che Compose dice come «selezionata» (spuntata).
    assertTrue("la scheda ripiegata non dice di essere quella scelta", info.isSelected || info.isChecked)
    // Il tocco di TalkBack apre la pillola.
    compose.runOnUiThread { provider.performAction(tab.id, AccessibilityNodeInfo.ACTION_CLICK, null) }
    advance(1200)
    assertTrue("il tocco non ha aperto la pillola", !tabScroll.isInline)
    val open = heard()
    assertTrue("aperta, «Cerca» non c'è:\n${open.dump()}", open.hears("Cerca"))
  }

  // --- 2 · Nessun pulsante senza nome nella barra di una pagina con l'indietro -------------------------------------

  private fun nameless(nodes: List<AccessibilityNodeInfo>) = nodes.filter { node ->
    node.name().isEmpty() && (node.isClickable || node.className?.toString()?.endsWith("Button") == true)
  }

  private lateinit var nav: NavHostController

  /** Le pagine di Mail: «Informazioni» col sottotitolo e «Pannello di debug» senza, tutte e due con l'indietro. */
  private fun mailPages(page: String) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings }) {
        nav = rememberFluidNavController()
        FluidNavHost(nav, "posta") {
          composable("posta") {
            FluidScreen(title = "Posta") { items(30) { Text("Messaggio $it", Modifier.height(56.dp)) } }
          }
          composable("info") {
            FluidScreen(title = "Informazioni", subtitle = "Pampa Mail", onBack = { nav.popBackStack() }) {
              items(30) { Text("Voce $it", Modifier.height(56.dp)) }
            }
          }
          composable("debug") {
            FluidScreen(title = "Pannello di debug", onBack = { nav.popBackStack() }) {
              items(30) { Text("Voce $it", Modifier.height(56.dp)) }
            }
          }
        }
      }
    }
    advance(800)
    compose.runOnUiThread { nav.navigate(page) }
    advance(1500)
  }

  private fun checkPage(page: String, title: String) {
    mailPages(page)
    val nodes = heard()
    assertTrue("la pagina «$title» non c'è:\n${nodes.dump()}", nodes.any { it.name().contains(title) })
    assertTrue("l'indietro non c'è:\n${nodes.dump()}", nodes.any { it.name() == "Indietro" && it.isClickable })
    assertEquals("pulsanti senza nome nella pagina «$title»:\n${nodes.dump()}", emptyList<String>(), nameless(nodes).map {
      val bounds = android.graphics.Rect().also(it::getBoundsInScreen)
      "${it.className} $bounds"
    })
  }

  @Test
  fun `M-56 - Informazioni non ha pulsanti senza nome`() = checkPage("info", "Informazioni")

  @Test
  fun `M-56 - il Pannello di debug non ha pulsanti senza nome`() = checkPage("debug", "Pannello di debug")

  /** La stessa pagina fuori dall'host delle pagine: la barra è quella di `FluidScreen`. */
  @Test
  fun `M-56 - una FluidScreen con l'indietro fuori dall'host non ha pulsanti senza nome`() {
    val list = LazyListState()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings }) {
        FluidScreen(title = "Informazioni", subtitle = "Pampa Mail", onBack = {}, listState = list) {
          items(30) { Text("Voce $it", Modifier.height(56.dp)) }
        }
      }
    }
    advance(800)
    val nodes = heard()
    assertEquals("pulsanti senza nome:\n${nodes.dump()}", emptyList<String>(), nameless(nodes).map { "${it.className}" })
  }
}
