package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
 * F8.67 · La richiesta M-75 di Pampa Mail: **smontare un `FluidNavHost` non deve far cadere l'app** con
 * `ConcurrentModificationException`, anche quando nel dispatcher delle pagine restano due o più gestori del back composti in
 * sotto-composizioni (il contenuto di una `FluidScreen`, un `SubcomposeLayout`), e con la ricerca dichiarata nella barra.
 *
 * Il difetto è di androidx.navigationevent 1.0.0 (`NavigationEventDispatcher.dispose`, riga 444: scorre i suoi gestori e li
 * toglie dallo stesso insieme che sta scorrendo; la prima prova lo fissa sul dispatcher nudo). L'engine ne cadeva perché
 * il ramo delle pagine (`FluidModalBackScope.kt`) si chiudeva nella composizione di sopra, **prima** che le
 * sotto-composizioni togliessero i loro gestori. Questa classe usa solo API che c'erano già: compila sulla base e lì cade.
 *
 * La pagina è quella della Posta di Mail in piccolo: due gestori dell'app in sotto-composizioni (uno acceso e uno spento),
 * la barra dichiarata con la ricerca sempre visibile e l'avatar fissato a destra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h900dp-xhdpi")
class F8p67NavHostDisposeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var hostShown by mutableStateOf(true)
  private var secondParent by mutableStateOf(false)
  private var backs = 0
  private var query by mutableStateOf("")

  private lateinit var first: NavigationEventDispatcherOwner
  private lateinit var second: NavigationEventDispatcherOwner

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** La composizione, poi il giro dopo del filo principale (dove l'engine chiude il ramo delle pagine), poi di nuovo. */
  private fun settle() {
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    compose.waitForIdle()
  }

  private fun branch(parent: NavigationEventDispatcher?): NavigationEventDispatcherOwner = object : NavigationEventDispatcherOwner {
    override val navigationEventDispatcher: NavigationEventDispatcher =
      if (parent == null) NavigationEventDispatcher() else NavigationEventDispatcher(parent)
  }

  @Composable
  private fun MailPage() {
    // Due gestori dell'app composti in sotto-composizioni: si smontano dopo il ramo delle pagine che li contiene.
    SubcomposeLayout { constraints ->
      subcompose("attivo") { BackHandler { backs++ } }
      subcompose("inattivo") { BackHandler(enabled = false) { backs += 100 } }
      layout(constraints.minWidth, constraints.minHeight) {}
    }
    FluidScreen(
      title = "Posta",
      toolbar = {
        search(
          FluidSearchSpec.search(
            query = query,
            onQueryChange = { query = it },
            prompt = "Cerca nella posta",
            placement = FluidSearchPlacement.TopBar,
            behavior = FluidSearchBehavior.AlwaysVisible,
            expansion = FluidSearchExpansion.StayAtTop,
            active = false,
            onActiveChange = {},
          ),
        )
        item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
          Box(Modifier.size(32.dp))
        }
      },
    ) {
      items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
    }
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        val activity = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
        first = remember { branch(activity) }
        second = remember { branch(activity) }
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides modals,
          LocalNavigationEventDispatcherOwner provides if (secondParent) second else first,
        ) {
          Box(Modifier.fillMaxSize()) {
            if (hostShown) {
              val controller = rememberFluidNavController()
              FluidNavHost(navController = controller, startDestination = "posta", modifier = Modifier.fillMaxSize()) {
                composable("posta") { MailPage() }
              }
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    settle()
    assertTrue("la pagina c'è", compose.onAllNodesWithText("Messaggio 0").fetchSemanticsNodes().isNotEmpty())
  }

  /** Un «indietro» intero dal dispatcher [owner], come il gesto di sistema. */
  private fun back(owner: NavigationEventDispatcherOwner) {
    compose.runOnIdle {
      val input = DirectNavigationEventInput()
      owner.navigationEventDispatcher.addInput(input)
      input.backStarted(NavigationEvent(touchX = 0f, touchY = 400f, progress = 0f, swipeEdge = NavigationEvent.EDGE_LEFT,
        frameTimeMillis = 16L))
      input.backCompleted()
      owner.navigationEventDispatcher.removeInput(input)
    }
    settle()
  }

  private class Handler : NavigationEventHandler<NavigationEventInfo>(Info, true)

  private object Info : NavigationEventInfo()

  @Test fun `androidx navigationevent 1_0_0 cade chiudendo un dispatcher con due gestori ancora dentro`() {
    // Il difetto da segnalare ad androidx, sul dispatcher nudo: se un giorno questa prova cade, androidx l'ha corretto.
    val parent = NavigationEventDispatcher()
    val pages = NavigationEventDispatcher(parent)
    pages.addHandler(Handler())
    pages.addHandler(Handler())
    assertThrows(ConcurrentModificationException::class.java) { pages.dispose() }
  }

  @Test fun `smontare l'host con piu' gestori e la ricerca dichiarata non cade`() {
    show()
    compose.runOnIdle { hostShown = false }
    settle()
    assertTrue(compose.onAllNodesWithText("Messaggio 0").fetchSemanticsNodes().isEmpty())
    // E l'host torna, nuovo, col back che arriva alla pagina.
    compose.runOnIdle { hostShown = true }
    settle()
    back(first)
    assertEquals("il back va al gestore acceso della pagina", 1, backs)
  }

  @Test fun `cambiando il dispatcher di sopra il ramo delle pagine si chiude senza cadere e il back arriva`() {
    show()
    compose.runOnIdle { secondParent = true }
    settle()
    back(second)
    assertEquals("il back dal dispatcher nuovo arriva al gestore della pagina", 1, backs)
    // E di nuovo indietro, sul dispatcher di prima: il ramo che ne nasce prende i gestori della pagina.
    compose.runOnIdle { secondParent = false }
    settle()
    back(first)
    assertEquals(2, backs)
  }

  @Test fun `ricreare l'attivita' con l'host composto non cade`() {
    show()
    compose.activityRule.scenario.recreate()
    shadowOf(Looper.getMainLooper()).idle()
  }
}
