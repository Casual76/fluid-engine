@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarIds
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * F8.67 · Le richieste M-71 e M-72 di Pampa Mail con la DSL nuova (sulla base `1fc4ca7` questa classe non compila: `item`
 * non ha `menu` né `opensOn`, e `sync` non c'è). La barra è quella della Posta di Mail: il ☰ a sinistra, l'indicatore della
 * sincronizzazione e l'avatar fissato a destra.
 *
 * - **M-71 · `item(…, menu)`**: l'avatar apre il suo menu **dal suo vetro**, il menu della barra (presentazione `Expand`,
 *   con l'ancora del tasto e l'origine nel posto dell'elemento), non il menu contestuale. Con `onClick` la pressione lunga
 *   apre il menu e TalkBack lo trova fra le azioni del tasto; con `opensOn = Tap` il tocco apre il menu.
 * - **M-72 · `sync(status, onRetry)`**: l'indicatore è un bersaglio della barra di 48 dp, «pulsante», col nome dello stato
 *   dalle parole dell'engine; il doppio tocco di TalkBack apre il dettaglio e «Riprova adesso» chiama `onRetry`. Anche dal
 *   menu «Altro». Tolto mentre il dettaglio è aperto, il dettaglio si chiude.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p67ToolbarMenuSyncTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var modals: FluidGlassModalHostState
  private var picked = ""
  private var opened = 0
  private var retries = 0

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

  /**
   * [ms] millisecondi di fotogrammi. Ogni fotogramma consegna prima a Compose le scritture di stato della prova
   * (`Snapshot.sendApplyNotifications()`), come `frame()` in `F8p50TabPagesBarTest` e in `F8p58PillTest`. Senza, la
   * consegna la fa da solo `GlobalSnapshotManager` col looper (`AndroidUiDispatcher.Main`), che è uno per tutta la JVM di
   * Robolectric: una prova che si chiude con una scrittura ancora da consegnare (Robolectric svuota il looper fra una prova
   * e l'altra) lo lascia fermo per tutte quelle dopo, e un cambio senza animazioni non arriva più alla barra (F8.67c: le
   * due rosse della R18).
   */
  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** La Posta con la barra dichiarata [toolbar] e l'host dei modali. */
  private fun show(toolbar: FluidToolbarScope.() -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        modals = host
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Posta", toolbar = toolbar) {
              items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    advance(900)
  }

  private fun accounts(): List<FluidContextAction> = listOf(
    FluidContextAction("Tutti gli account") { picked = "tutti" },
    FluidContextAction("Lavoro") { picked = "lavoro" },
  )

  @Composable
  private fun Avatar() = Box(Modifier.size(32.dp).background(Color(0xFF34C759), CircleShape))

  private fun node(name: String): SemanticsNode {
    val found = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes()
    return found.firstOrNull { SemanticsActions.OnClick in it.config }
      ?: error("TalkBack non trova un pulsante «$name»: ${found.map { it.config }}")
  }

  private fun textNode(text: String): SemanticsNode = compose.onAllNodesWithText(text).fetchSemanticsNodes()
    .first { SemanticsActions.OnClick in it.config }

  /** Il riquadro del nodo in px della radice, **non ritagliato** dal genitore (il bersaglio da 48 dp esce dal vetro). */
  private fun SemanticsNode.px(): Rect {
    val id = this.id
    val box = compose.onNode(SemanticsMatcher("nodo $id") { it.id == id }, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val d = compose.density.density
    return Rect(box.left.value * d, box.top.value * d, box.right.value * d, box.bottom.value * d)
  }

  private fun SemanticsNode.isTarget(what: String) {
    val d = compose.density.density
    val box = px()
    assertTrue("$what: ${box.width / d} × ${box.height / d} dp", box.width / d >= 47.9f && box.height / d >= 47.9f)
    assertEquals(what, Role.Button, config.getOrNull(SemanticsProperties.Role))
  }

  private fun tap(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    advance(900)
  }

  private fun longPress(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnLongClick].action
    compose.runOnUiThread { check(action?.invoke() == true) }
    advance(900)
  }

  private fun shows(text: String): Boolean = compose.onAllNodes(
    hasText(text, substring = true) or hasContentDescription(text, substring = true), useUnmergedTree = true,
  ).fetchSemanticsNodes().isNotEmpty()

  /** Il pannello aperto adesso, se è il menu **della barra**: presentazione `Expand` con l'ancora di un tasto. */
  private fun toolbarMenuOrigin(): Rect? {
    val open = modals.entries.filter { it.visible }
    assertEquals("un pannello aperto: ${open.map { it.presentation }}", 1, open.size)
    val entry = open.single()
    val anchor = entry.menuAnchor
    if (entry.presentation != FluidGlassModalPresentation.Expand || anchor == null) return null
    // L'origine del pannello è il posto del tasto a riposo (`FluidToolbarMenu`: `origin = { anchor.restBounds }`).
    return anchor.restBounds
  }

  // --- M-71 · L'elemento libero col suo menu -------------------------------------------------------------------------

  @Test fun `l'avatar fissato apre il suo menu dal suo vetro, e la voce scelta arriva all'app`() {
    show {
      button("cartelle", FluidIcons.Menu, "Cartelle", onClick = {}, placement = FluidToolbarPlacement.Navigation)
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = ::accounts) { Avatar() }
    }
    val account = node("Account")
    account.isTarget("Account")
    val target = account.px()
    tap(account)
    assertTrue("il menu è aperto", shows("Tutti gli account"))
    val origin = toolbarMenuOrigin()
    assertNotNull("il menu è quello della barra (dal vetro del tasto), non il menu contestuale", origin)
    val d = compose.density.density
    assertEquals("nasce dal posto dell'avatar", target.center.x, origin!!.center.x, 2f * d)
    assertEquals(target.center.y, origin.center.y, 2f * d)
    assertEquals("largo quanto il suo vetro", FluidMetrics.GlassButtonLens.value, origin.width / d, 1f)
    tap(textNode("Lavoro"))
    assertEquals("lavoro", picked)
    assertTrue("il menu si chiude", modals.entries.none { it.visible })
  }

  @Test fun `con onClick il tocco fa l'azione e la pressione lunga apre il menu, che TalkBack trova fra le azioni`() {
    show {
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = { opened++ },
        menu = ::accounts) { Avatar() }
    }
    val account = node("Account")
    assertEquals("TalkBack: l'azione del menu", "Altro (Account)",
      account.config[SemanticsActions.OnLongClick].label)
    tap(account)
    assertEquals(1, opened)
    assertFalse(shows("Tutti gli account"))
    longPress(node("Account"))
    assertTrue(shows("Tutti gli account"))
    assertNotNull(toolbarMenuOrigin())
    assertEquals("la pressione lunga non fa l'azione", 1, opened)
  }

  @Test fun `con opensOn Tap il tocco apre il menu e onClick non viene chiamato`() {
    show {
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = { opened++ },
        menu = ::accounts, opensOn = FluidMenuOpensOn.Tap) { Avatar() }
    }
    tap(node("Account"))
    assertTrue(shows("Tutti gli account"))
    assertNotNull(toolbarMenuOrigin())
    assertEquals(0, opened)
  }

  // --- M-72 · L'indicatore della sincronizzazione ------------------------------------------------------------------

  private val failed = SyncStatus(state = SyncState.ERROR, message = "Il server della posta non risponde")

  @Test fun `sync e' un pulsante della barra col nome dello stato, e il doppio tocco apre il dettaglio`() {
    show {
      sync(failed, onRetry = { retries++ })
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = ::accounts) { Avatar() }
    }
    val sync = node("Sincronizzazione non riuscita")
    sync.isTarget("Sincronizzazione non riuscita")
    tap(sync)
    assertTrue("il dettaglio dice cosa è successo", shows("Il server della posta non risponde"))
    assertTrue("col titolo del dettaglio", shows("Sincronizzazione"))
    tap(textNode("Riprova adesso"))
    assertEquals(1, retries)
    assertFalse("il dettaglio si chiude", shows("Il server della posta non risponde"))
  }

  @Test fun `il nome di sync segue lo stato, con le parole dell'engine`() {
    var status by mutableStateOf(SyncStatus(state = SyncState.SYNCING))
    show { sync(status) }
    node("Aggiornamento in corso")
    compose.runOnIdle { status = SyncStatus(state = SyncState.OFFLINE, pending = 3) }
    advance(600)
    node("Offline · 3 modifiche in attesa")
    compose.runOnIdle { status = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1L) }
    advance(600)
    node("Sincronizzazione completata")
  }

  @Test fun `sync nel menu Altro e' una voce col suo nome che apre lo stesso dettaglio`() {
    show {
      overflow { sync(failed, onRetry = { retries++ }) }
    }
    tap(node("Altro"))
    tap(textNode("Sincronizzazione non riuscita"))
    assertTrue("il dettaglio è aperto", shows("Il server della posta non risponde"))
    tap(textNode("Riprova adesso"))
    assertEquals(1, retries)
  }

  @Test fun `tolto mentre il dettaglio e' aperto, il dettaglio si chiude e la barra resta`() {
    var syncing by mutableStateOf(true)
    show {
      if (syncing) sync(failed, id = FluidToolbarIds.Sync)
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = ::accounts) { Avatar() }
    }
    tap(node("Sincronizzazione non riuscita"))
    assertTrue(shows("Il server della posta non risponde"))
    compose.runOnIdle { syncing = false }
    advance(1_200)
    assertFalse("il dettaglio è uscito", shows("Il server della posta non risponde"))
    assertTrue("nessun pannello aperto", modals.entries.none { it.visible })
    assertNull(compose.onAllNodesWithContentDescription("Sincronizzazione non riuscita").fetchSemanticsNodes().firstOrNull())
    node("Account")
  }

  @Test fun `l'indicatore e l'avatar non si toccano`() {
    show {
      sync(failed)
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = ::accounts) { Avatar() }
    }
    val a = node("Sincronizzazione non riuscita").px()
    val b = node("Account").px()
    val overlap = a.intersect(b)
    assertTrue("si toccano: $a e $b", overlap.width <= 0.5f || overlap.height <= 0.5f)
  }
}
