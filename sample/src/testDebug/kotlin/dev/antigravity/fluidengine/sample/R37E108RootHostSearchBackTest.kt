package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Revisione della R37 · E-108 · **Un host di pagine che contiene le schede non spegne il «torna alla scheda di prima».**
 *
 * Con E-108 la chrome (la tab bar, la navigazione adattiva) si fa da parte finché un host di pagine davanti ha una pagina
 * da togliere. Ma la contava anche un `FluidNavHost` **di radice** che contiene tutta la schermata con le schede (una pila
 * `[benvenuto, principale]`, o una pila sintetica da un deep link con la pagina delle schede in cima): l'host di radice
 * «aveva una pagina da togliere», il gestore della ricerca restava spento per sempre, e Indietro su Cerca chiudeva la
 * pagina di radice invece di tornare alla scheda di prima. Nella R36 tornava alla scheda di prima.
 *
 * Ora contano solo gli host **sotto** la chrome (dentro le pagine delle schede), non quelli che la contengono. L'ordine di
 * E-108 resta: con un risultato aperto in Cerca il primo Indietro chiude il risultato.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class R37E108RootHostSearchBackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("sfoglia")
  private var query by mutableStateOf("")
  private lateinit var root: NavHostController
  private val navs = mutableMapOf<String, NavHostController>()

  private val items = listOf(
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    SideEffect { navs[tab] = controller }
    FluidNavHost(navController = controller, startDestination = "radice") {
      composable("radice") { Text("Radice $tab") }
      composable("pagina") { Text("Pagina $tab") }
    }
  }

  /** La schermata delle schede come pagina di un `FluidNavHost` di radice, sotto la chrome della finestra. */
  private fun showRoot(start: String, main: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val chrome = rememberFluidChromeController()
        val scrollToTop = remember { FluidScrollToTopBus() }
        ProvideFluidChrome(chrome, 0.dp, scrollToTop) {
          val controller = rememberFluidNavController()
          SideEffect { root = controller }
          FluidNavHost(navController = controller, startDestination = start) {
            composable("benvenuto") { Text("Benvenuto") }
            composable("principale") { main() }
          }
        }
      }
    }
    advance(600)
  }

  /** La tab bar a DSL con la ricerca (`SearchTabSelection`) sopra `FluidTabPages`, un `FluidNavHost` per scheda. */
  @Composable
  private fun DslTabs() {
    val scroll = rememberFluidFloatingTabBarScrollConnection()
    Box(Modifier.fillMaxSize()) {
      FluidTabPages(selected = selected) { tab -> TabHost(tab) }
      FluidFloatingTabBar(
        selectedTabKey = selected,
        scrollConnection = scroll,
        modifier = Modifier.align(Alignment.BottomCenter),
        searchBarContent = { field -> FluidSearchField(query, { query = it }, field, autoFocus = false) },
        searchActivation = FluidTabSearchActivation.SearchTabSelection,
      ) {
        tab(key = "sfoglia", title = { Text("Sfoglia") }, icon = { FluidIcon(FluidIcons.Folder, null) },
          onClick = { selected = "sfoglia" })
        standaloneTab(key = "cerca", icon = { FluidIcon(FluidIcons.Search, "Cerca") }, role = FluidTabRole.Search,
          onClick = { selected = "cerca" })
      }
    }
  }

  @Composable
  private fun AdaptiveTabs(width: Dp) {
    Box(Modifier.width(width).fillMaxHeight()) {
      FluidAdaptiveNavigation(
        items, selected, { selected = it.route },
        searchActivation = FluidTabSearchActivation.SearchTabSelection,
        searchBarContent = { field -> FluidSearchField(query, { query = it }, field, autoFocus = false) },
      ) {
        FluidTabPages(selected = selected) { tab -> TabHost(tab) }
      }
    }
  }

  private fun select(tab: String) {
    write { selected = tab }
    advance(400)
  }

  private fun rootRoute(): String? = compose.runOnIdle { root.currentBackStackEntry?.destination?.route }
  private fun route(tab: String): String? = compose.runOnIdle { navs.getValue(tab).currentBackStackEntry?.destination?.route }

  private fun pressBack() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
  }

  /** La pila di radice `[benvenuto, principale]`: Indietro su Cerca torna alla scheda di prima, poi chiude la principale. */
  private fun checkPushed(main: @Composable () -> Unit) {
    showRoot("benvenuto", main)
    write { root.navigate("principale") }
    advance(800)
    assertEquals("principale", rootRoute())

    select("cerca")
    pressBack()
    assertEquals("Indietro su Cerca torna alla scheda di prima", "sfoglia", selected)
    assertEquals("e non chiude la pagina di radice", "principale", rootRoute())

    // E-108 resta: con un risultato aperto in Cerca il primo Indietro è del risultato.
    select("cerca")
    write { navs.getValue("cerca").navigate("pagina") }
    advance(800)
    pressBack()
    assertEquals("radice", route("cerca"))
    assertEquals("cerca", selected)
    pressBack()
    assertEquals("sfoglia", selected)
    assertEquals("principale", rootRoute())

    // Da Sfoglia, alla sua radice, Indietro è dell'host di radice.
    pressBack()
    assertEquals("benvenuto", rootRoute())
  }

  @Test fun `tab bar a DSL dentro un FluidNavHost di radice - Indietro su Cerca torna alla scheda di prima`() =
    checkPushed { DslTabs() }

  @Test fun `navigazione adattiva sul telefono dentro un FluidNavHost di radice`() = checkPushed { AdaptiveTabs(400.dp) }

  @Test fun `navigazione adattiva sul tablet dentro un FluidNavHost di radice`() = checkPushed { AdaptiveTabs(800.dp) }
}
