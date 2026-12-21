package dev.antigravity.fluidengine.sample.r40b1

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidBarMinimizeBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidPaneLayout
import dev.antigravity.fluidengine.ui.fluid.FluidPaneRole
import dev.antigravity.fluidengine.ui.fluid.FluidPaneScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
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
 * R40-B1 · M-193 · Ordine reale di attraversamento TalkBack in [FluidScreen] tramite `AccessibilityNodeProvider` di
 * `AndroidComposeViewAccessibilityDelegateCompat`:
 * (1) barra in alto -> (2) contenuto della pagina -> (3) barra in basso / overlay.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h860dp-mdpi")
class R40B1ScreenTalkBackOrderTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var backLabel = "Indietro"

  private val getChildId = AccessibilityNodeInfo::class.java.getMethod("getChildId", Int::class.javaPrimitiveType)
  private val getVirtualDescendantId =
    AccessibilityNodeInfo::class.java.getMethod("getVirtualDescendantId", Long::class.javaPrimitiveType)
  private val traversalBeforeField = AccessibilityNodeInfo::class.java.getDeclaredField("mTraversalBefore").apply {
    isAccessible = true
  }
  private val undefinedNodeId = AccessibilityNodeInfo::class.java.getDeclaredField("UNDEFINED_NODE_ID").apply {
    isAccessible = true
  }.getLong(null)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
    shadowOf(manager).setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun setScene(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        backLabel = LocalFluidLabels.current.back
        content()
      }
    }
    compose.waitForIdle()
  }

  private fun AccessibilityNodeInfo.label(): String =
    listOfNotNull(text?.toString(), contentDescription?.toString())
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .joinToString(" ")

  /**
   * Ordine effettivo di lettura TalkBack calcolato da `AndroidComposeViewAccessibilityDelegateCompat`
   * (`setTraversalValues` -> `mTraversalBefore` / `mTraversalAfter` su ogni `AccessibilityNodeInfo`).
   */
  private fun talkBackOrder(): List<String> {
    val provider = checkNotNull(view.accessibilityNodeProvider) { "AccessibilityNodeProvider mancante" }
    val infos = linkedMapOf<Int, AccessibilityNodeInfo>()
    val childrenOf = mutableMapOf<Int, MutableList<Int>>()

    fun collect(virtualId: Int) {
      if (virtualId in infos) return
      val info = provider.createAccessibilityNodeInfo(virtualId) ?: return
      infos[virtualId] = info
      val children = mutableListOf<Int>()
      for (i in 0 until info.childCount) {
        val packed = getChildId.invoke(info, i) as Long
        val childVirtualId = getVirtualDescendantId.invoke(null, packed) as Int
        children += childVirtualId
        collect(childVirtualId)
      }
      childrenOf[virtualId] = children
    }

    collect(AccessibilityNodeProvider.HOST_VIEW_ID)

    val beforeOf = mutableMapOf<Int, Int>()
    for ((id, info) in infos) {
      val beforePacked = traversalBeforeField.getLong(info)
      if (beforePacked != undefinedNodeId) {
        beforeOf[id] = getVirtualDescendantId.invoke(null, beforePacked) as Int
      }
      val extraBefore = info.extras.getInt("android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL", -1)
      if (extraBefore != -1) beforeOf.putIfAbsent(id, extraBefore)
    }

    assertTrue("AndroidComposeViewAccessibilityDelegateCompat non ha emesso l'ordine di traversal (before=$beforeOf)", beforeOf.isNotEmpty())
    val targets = beforeOf.values.toSet()
    val heads = beforeOf.keys.filter { it !in targets }
    val ordered = mutableListOf<Int>()
    val seen = mutableSetOf<Int>()
    for (head in heads) {
      var cur: Int? = head
      while (cur != null && seen.add(cur)) {
        ordered += cur
        cur = beforeOf[cur]
      }
    }
    val inChain = ordered.toSet()
    return ordered.mapNotNull { id ->
      val info = infos[id] ?: return@mapNotNull null
      if (id != AccessibilityNodeProvider.HOST_VIEW_ID && !info.isVisibleToUser) return@mapNotNull null
      val own = info.label()
      val spoken = own.ifEmpty {
        childrenOf[id].orEmpty()
          .filter { it !in inChain }
          .mapNotNull { infos[it]?.takeIf { child -> child.isVisibleToUser }?.label()?.takeIf(String::isNotEmpty) }
          .distinct()
          .joinToString(" ")
      }
      spoken.takeIf { it.isNotEmpty() }
    }
  }

  private fun assertOrder(tag: String, order: List<String>, before: String, after: String) {
    val a = order.indexOfFirst { it == before || it.contains(before) }
    val b = order.indexOfFirst { it == after || it.contains(after) }
    assertTrue("$tag: «$before» mancante nell'ordine TalkBack: $order", a >= 0)
    assertTrue("$tag: «$after» mancante nell'ordine TalkBack: $order", b >= 0)
    assertTrue("$tag: «$before» ($a) deve precedere «$after» ($b) in: $order", a < b)
  }

  @Test fun barraInAltoPrimaDelContenutoEPrimaDiBarraInBassoEOverlayConTitoloGrande() {
    setScene {
      FluidScreen(
        title = "Posta",
        onBack = {},
        toolbar = {
          button(id = "scrivi", icon = Icons.Filled.Edit, label = "Scrivi", onClick = {})
          button(
            id = "archivia",
            icon = Icons.Filled.Archive,
            label = "Archivia",
            placement = FluidToolbarPlacement.BottomBar,
            onClick = {},
          )
        },
        overlay = {
          Box(
            Modifier
              .align(Alignment.TopStart)
              .padding(top = FluidScreenDefaults.topOverlayInset())
              .height(48.dp)
              .clickable {}
              .semantics { contentDescription = "Nuovi messaggi" },
          ) { Text("Nuovi messaggi") }
        },
      ) {
        items(15) { Text("Messaggio $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }

    val topOrder = talkBackOrder()
    assertOrder("in cima", topOrder, backLabel, "Posta")
    assertOrder("in cima", topOrder, "Scrivi", "Messaggio 0")
    assertOrder("in cima", topOrder, "Messaggio 0", "Archivia")
    assertOrder("in cima", topOrder, "Messaggio 0", "Nuovi messaggi")

    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    compose.waitForIdle()

    val dockedOrder = talkBackOrder()
    assertOrder("scorsa", dockedOrder, backLabel, "Messaggio 10")
    assertOrder("scorsa", dockedOrder, "Posta", "Messaggio 10")
    assertOrder("scorsa", dockedOrder, "Scrivi", "Messaggio 10")
    assertOrder("scorsa", dockedOrder, "Messaggio 10", "Archivia")
    assertOrder("scorsa", dockedOrder, "Messaggio 10", "Nuovi messaggi")
  }

  @Test fun barraInAltoPrimaDelContenutoConTitoloInlineEAzioniLegacy() {
    setScene {
      FluidScreen(
        title = "Impostazioni",
        onBack = {},
        toolbar = {
          title(FluidToolbarTitleMode.Inline)
          button(id = "salva", icon = Icons.Filled.Add, label = "Salva", onClick = {})
          button(
            id = "condividi",
            icon = Icons.Filled.Archive,
            label = "Condividi",
            placement = FluidToolbarPlacement.BottomBar,
            onClick = {},
          )
        },
        overlay = {
          Box(
            Modifier
              .align(Alignment.TopStart)
              .padding(top = FluidScreenDefaults.topOverlayInset())
              .height(48.dp)
              .clickable {}
              .semantics { contentDescription = "Avviso overlay" },
          ) { Text("Avviso overlay") }
        },
      ) {
        items(10) { Text("Voce $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }

    val order = talkBackOrder()
    assertOrder("inline", order, backLabel, "Voce 0")
    assertOrder("inline", order, "Impostazioni", "Voce 0")
    assertOrder("inline", order, "Salva", "Voce 0")
    assertOrder("inline", order, "Voce 0", "Condividi")
    assertOrder("inline", order, "Voce 0", "Avviso overlay")
  }

  @Test fun barraRitirabileConTitoloGrandeERicercaPrincipalePrimaDellaLista() {
    setScene {
      FluidScreen(
        title = "Archivio",
        onBack = {},
        barMinimize = FluidBarMinimizeBehavior.OnScrollDown,
        search = FluidSearchSpec(
          "",
          {},
          FluidSearchPlacement.Principal,
          FluidSearchBehavior.AlwaysVisible,
          "Cerca nell'archivio",
        ),
        actions = { FluidBarAction(Icons.Filled.Add, "Nuovo", {}) },
        overlay = {
          Box(
            Modifier
              .align(Alignment.TopStart)
              .padding(top = FluidScreenDefaults.topOverlayInset())
              .height(48.dp)
              .clickable {}
              .semantics { contentDescription = "Filtro rapido" },
          ) { Text("Filtro rapido") }
        },
      ) {
        items(12) { Text("Elemento $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }

    val order = talkBackOrder()
    assertOrder("minimize", order, backLabel, "Archivio")
    assertOrder("minimize", order, "Nuovo", "Elemento 0")
    assertOrder("minimize", order, "Archivio", "Elemento 0")
    assertOrder("minimize", order, "Elemento 0", "Filtro rapido")
  }

  @Test fun senzaBarraInAltoIlContenutoPrecedeBarraInBassoEOverlay() {
    setScene {
      FluidScreen(
        title = "",
        toolbar = {
          title(FluidToolbarTitleMode.None)
          button(
            id = "azioneBasso",
            icon = Icons.Filled.Archive,
            label = "Azione basso",
            placement = FluidToolbarPlacement.BottomBar,
            onClick = {},
          )
        },
        overlay = {
          Box(
            Modifier
              .align(Alignment.TopStart)
              .padding(top = FluidScreenDefaults.topOverlayInset())
              .height(48.dp)
              .clickable {}
              .semantics { contentDescription = "Overlay flottante" },
          ) { Text("Overlay flottante") }
        },
      ) {
        items(8) { Text("Riga $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }

    val order = talkBackOrder()
    assertOrder("senza barra", order, "Riga 0", "Azione basso")
    assertOrder("senza barra", order, "Riga 0", "Overlay flottante")
  }

  @Test fun dentroFluidPageHostLaBarraDellHostPrecedeContenutoEOverlay() {
    setScene {
      FluidPageHost(stack = listOf("posta"), onBack = {}) {
        FluidScreen(
          title = "Posta",
          onBack = {},
          actions = { FluidBarAction(Icons.Filled.Add, "Scrivi", {}) },
          overlay = {
            Box(
              Modifier
                .align(Alignment.TopStart)
                .padding(top = FluidScreenDefaults.topOverlayInset())
                .height(48.dp)
                .clickable {}
                .semantics { contentDescription = "Overlay host" },
            ) { Text("Overlay host") }
          },
        ) {
          items(10) { Text("Messaggio $it", Modifier.fillMaxWidth().height(56.dp)) }
        }
      }
    }

    val order = talkBackOrder()
    assertOrder("host", order, backLabel, "Posta")
    assertOrder("host", order, "Scrivi", "Messaggio 0")
    assertOrder("host", order, "Messaggio 0", "Overlay host")
  }

  @Test fun ricercaInBarraInAltoPrecedeLaListaEOverlayRestaInFondo() {
    setScene {
      FluidScreen(
        title = "Libreria",
        onBack = {},
        toolbar = {
          search(
            FluidSearchSpec(
              "",
              {},
              FluidSearchPlacement.TopBar,
              FluidSearchBehavior.AlwaysVisible,
              "Trova libri",
            ),
          )
        },
        overlay = {
          Box(
            Modifier
              .align(Alignment.TopStart)
              .padding(top = FluidScreenDefaults.topOverlayInset())
              .height(48.dp)
              .clickable {}
              .semantics { contentDescription = "Stato libreria" },
          ) { Text("Stato libreria") }
        },
      ) {
        items(10) { Text("Libro $it", Modifier.fillMaxWidth().height(56.dp)) }
      }
    }

    val order = talkBackOrder()
    assertOrder("ricerca top", order, backLabel, "Libro 0")
    assertOrder("ricerca top", order, "Trova libri", "Libro 0")
    assertOrder("ricerca top", order, "Libro 0", "Stato libreria")
  }

  @Test fun schermataAutonomaAccantoPannelloFratelloNonScavalcaLaBarraLaterale() {
    setScene {
      Row(Modifier.fillMaxSize()) {
        Box(
          Modifier
            .width(120.dp)
            .fillMaxHeight()
            .semantics { isTraversalGroup = true },
        ) {
          Text("Barra laterale", Modifier.clickable {}.padding(16.dp))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
          FluidScreen(
            title = "Dettaglio",
            onBack = {},
            actions = { FluidBarAction(Icons.Filled.Add, "Aggiungi", {}) },
          ) {
            items(6) { Text("Riga $it", Modifier.fillMaxWidth().height(56.dp)) }
          }
        }
      }
    }

    val order = talkBackOrder()
    assertOrder("due pannelli", order, "Barra laterale", backLabel)
    assertOrder("due pannelli", order, backLabel, "Riga 0")
    assertOrder("due pannelli", order, "Aggiungi", "Riga 0")
  }

  @Test fun paneScaffoldConFluidScreenSinistraEFluidPageHostDestraNonIncrociaTalkBack() {
    val twoPane = FluidPaneLayout(
      panes = listOf(FluidPaneRole.List, FluidPaneRole.Detail),
      showRail = false,
      railWidth = 0.dp,
      sideWidth = 0.dp,
      listWidth = 200.dp,
      detailWidth = 212.dp,
      splits = true,
    )
    setScene {
      FluidPaneScaffold(
        layout = twoPane,
        list = {
          FluidScreen(
            title = "Elenco",
            actions = { FluidBarAction(Icons.Filled.Add, "Nuovo elenco", {}) },
          ) {
            items(4) { Text("Elemento $it", Modifier.fillMaxWidth().height(56.dp)) }
          }
        },
        detail = {
          FluidPageHost(stack = listOf("dettaglio"), onBack = {}) {
            FluidScreen(
              title = "Dettaglio",
              onBack = {},
              actions = { FluidBarAction(Icons.Filled.Edit, "Modifica dettaglio", {}) },
            ) {
              items(4) { Text("Riga dettaglio $it", Modifier.fillMaxWidth().height(56.dp)) }
            }
          }
        },
      )
    }

    val order = talkBackOrder()
    assertOrder("pane screen+host", order, "Nuovo elenco", "Elemento 0")
    assertOrder("pane screen+host", order, "Elemento 3", "Modifica dettaglio")
    assertOrder("pane screen+host", order, "Modifica dettaglio", "Riga dettaglio 0")
  }

  @Test fun paneScaffoldConDueFluidPageHostAffiancatiNonIncrociaTalkBack() {
    val twoPane = FluidPaneLayout(
      panes = listOf(FluidPaneRole.List, FluidPaneRole.Detail),
      showRail = false,
      railWidth = 0.dp,
      sideWidth = 0.dp,
      listWidth = 200.dp,
      detailWidth = 212.dp,
      splits = true,
    )
    setScene {
      FluidPaneScaffold(
        layout = twoPane,
        list = {
          FluidPageHost(stack = listOf("lista"), onBack = {}) {
            FluidScreen(
              title = "Elenco host",
              actions = { FluidBarAction(Icons.Filled.Add, "Aggiungi sinistra", {}) },
            ) {
              items(4) { Text("Sinistra $it", Modifier.fillMaxWidth().height(56.dp)) }
            }
          }
        },
        detail = {
          FluidPageHost(stack = listOf("destra"), onBack = {}) {
            FluidScreen(
              title = "Dettaglio host",
              onBack = {},
              actions = { FluidBarAction(Icons.Filled.Edit, "Modifica destra", {}) },
            ) {
              items(4) { Text("Destra $it", Modifier.fillMaxWidth().height(56.dp)) }
            }
          }
        },
      )
    }

    val order = talkBackOrder()
    assertOrder("pane host+host", order, "Aggiungi sinistra", "Sinistra 0")
    assertOrder("pane host+host", order, "Sinistra 3", "Modifica destra")
    assertOrder("pane host+host", order, "Modifica destra", "Destra 0")
  }

  @Test fun hostConBarraRitirabileERicercaInBarraInAltoEBarraInBassoRispettaOrdineTalkBack() {
    setScene {
      FluidPageHost(stack = listOf("archivio"), onBack = {}) {
        FluidScreen(
          title = "Archivio",
          onBack = {},
          barMinimize = FluidBarMinimizeBehavior.OnScrollDown,
          toolbar = {
            search(
              FluidSearchSpec(
                "",
                {},
                FluidSearchPlacement.TopBar,
                FluidSearchBehavior.AlwaysVisible,
                "Cerca archivio",
              ),
            )
            button(
              id = "archiviaBasso",
              icon = Icons.Filled.Archive,
              label = "Archivia basso",
              placement = FluidToolbarPlacement.BottomBar,
              onClick = {},
            )
          },
        ) {
          items(8) { Text("Voce $it", Modifier.fillMaxWidth().height(56.dp)) }
        }
      }
    }

    val order = talkBackOrder()
    assertOrder("host minimize+search", order, backLabel, "Cerca archivio")
    assertOrder("host minimize+search", order, "Cerca archivio", "Archivio")
    assertOrder("host minimize+search", order, "Archivio", "Voce 0")
    assertOrder("host minimize+search", order, "Voce 0", "Archivia basso")
  }
}
