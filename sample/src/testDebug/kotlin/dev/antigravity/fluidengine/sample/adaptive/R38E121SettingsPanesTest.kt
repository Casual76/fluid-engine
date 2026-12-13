package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSettingsPanes
import dev.antigravity.fluidengine.ui.fluid.FluidSettingsPanesTags
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSettingsPanesState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-121 (`UI/FluidSettingsPanes.kt` + `UI/FluidListDetail.kt`):
 * - due pannelli da 840 dp in su, una colonna sola sotto;
 * - sezione scelta ricordata anche dopo rotazione (cambio larghezza e ricreazione salvata);
 * - Indietro dalla prima pagina del pannello destro torna all'elenco sul telefono e non fa niente di strano sul tablet
 *   (passa al genitore/attività); eventuali sottopagine dentro il pannello destro rispondono prima;
 * - Indietro segue `LocalFluidRouteFront` (in una scheda nascosta di `FluidTabPages` non ruba il back).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class R38E121SettingsPanesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var width by mutableStateOf(400.dp)
  private var tab by mutableStateOf("impostazioni")
  private var detailNav: NavHostController? = null

  private fun advance(ms: Int = 600) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun installActivityBack(): IntArray {
    val hits = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          hits[0]++
        }
      })
    }
    return hits
  }

  private fun pressBack() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(700)
  }

  @Composable
  private fun DemoSettings() {
    val state = rememberFluidSettingsPanesState(initialSection = "aspetto")
    FluidSettingsPanes(
      state = state,
      list = { twoPane, selected, onSelect ->
        FluidScreen(title = "Impostazioni") {
          item {
            FluidListGroup {
              FluidListRow(
                title = "Aspetto",
                subtitle = if (selected == "aspetto") "Scelta" else "",
                selected = twoPane && selected == "aspetto",
                onClick = { onSelect("aspetto") },
                modifier = Modifier.testTag("sec:aspetto"),
              )
              FluidListRow(
                title = "Sincronizzazione",
                subtitle = if (selected == "sync") "Scelta" else "",
                selected = twoPane && selected == "sync",
                onClick = { onSelect("sync") },
                modifier = Modifier.testTag("sec:sync"),
              )
            }
          }
        }
      },
      detail = { section, _, onBack ->
        val nav = rememberFluidNavController()
        SideEffect { detailNav = nav }
        FluidNavHost(navController = nav, startDestination = "root") {
          composable("root") {
            FluidScreen(title = "Dettaglio $section", onBack = onBack) {
              item {
                Column {
                  Text("Contenuto $section")
                  FluidButton("Apri avanzate", { nav.navigate("sub") }, modifier = Modifier.testTag("apri-sub"))
                }
              }
            }
          }
          composable("sub") {
            FluidScreen(title = "Avanzate $section", onBack = { nav.popBackStack() }) {
              item { Text("Sottopagina $section") }
            }
          }
        }
      },
    )
  }

  @Test fun `telefono sotto 840 dp - una colonna sola, Indietro dalla prima pagina del dettaglio torna all'elenco`() {
    val activityBack = installActivityBack()
    compose.mainClock.autoAdvance = false
    width = 400.dp
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) { DemoSettings() }
      }
    }
    advance(600)

    // Sul telefono parte sull'elenco: il dettaglio non si vede.
    compose.onNodeWithTag("sec:sync").assertIsDisplayed()
    assertTrue(compose.onAllNodesWithText("Contenuto aspetto").fetchSemanticsNodes().isEmpty())

    // Tocca Sincronizzazione -> apre il dettaglio.
    compose.onNodeWithTag("sec:sync").performClick()
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    // Sottopagina dentro il dettaglio -> primo Indietro chiude la sottopagina, secondo torna all'elenco.
    compose.onNodeWithTag("apri-sub").performClick()
    advance(700)
    compose.onNodeWithText("Sottopagina sync").assertIsDisplayed()

    pressBack()
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
    assertEquals(0, activityBack[0])

    // Indietro dalla prima pagina del pannello destro -> torna all'elenco sul telefono.
    pressBack()
    compose.onNodeWithTag("sec:sync").assertIsDisplayed()
    assertEquals(0, activityBack[0])

    // Un altro Indietro dall'elenco arriva all'attività.
    pressBack()
    assertEquals(1, activityBack[0])
  }

  @Test fun `tablet da 840 dp in su - due pannelli affiancati e Indietro dalla prima pagina del dettaglio passa al genitore`() {
    val activityBack = installActivityBack()
    compose.mainClock.autoAdvance = false
    width = 840.dp
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) { DemoSettings() }
      }
    }
    advance(600)

    // A 840 dp entrambi i pannelli sono visibili affiancati.
    compose.onNodeWithTag(FluidSettingsPanesTags.ListPane).assertIsDisplayed()
    compose.onNodeWithTag(FluidSettingsPanesTags.DetailPane).assertIsDisplayed()
    compose.onNodeWithText("Contenuto aspetto").assertIsDisplayed()

    // Scegliendo Sincronizzazione il dettaglio cambia accanto all'elenco.
    compose.onNodeWithTag("sec:sync").performClick()
    advance(700)
    compose.onNodeWithTag("sec:sync").assertIsDisplayed()
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    // Sottopagina nel pannello destro -> primo Indietro chiude la sottopagina.
    compose.onNodeWithTag("apri-sub").performClick()
    advance(700)
    compose.onNodeWithText("Sottopagina sync").assertIsDisplayed()
    pressBack()
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
    assertEquals(0, activityBack[0])

    // Indietro dalla prima pagina del pannello destro sul tablet non fa niente di strano: passa all'attività.
    pressBack()
    assertEquals("sul tablet Indietro dalla prima pagina del dettaglio passa al genitore", 1, activityBack[0])
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
  }

  @Test fun `soglia esatta a 839 dp vs 840 dp e rotazione che ricorda la sezione scelta`() {
    compose.mainClock.autoAdvance = false
    width = 839.dp
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) { DemoSettings() }
      }
    }
    advance(600)
    // A 839 dp colonna sola.
    assertTrue(compose.onAllNodesWithText("Contenuto aspetto").fetchSemanticsNodes().isEmpty())

    // Sceglie Sincronizzazione sul telefono, poi ruota a tablet (1000 dp) e di nuovo a telefono (400 dp).
    compose.onNodeWithTag("sec:sync").performClick()
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    compose.runOnIdle { width = 1000.dp; Snapshot.sendApplyNotifications() }
    advance(700)
    compose.onNodeWithTag(FluidSettingsPanesTags.ListPane).assertIsDisplayed()
    compose.onNodeWithTag(FluidSettingsPanesTags.DetailPane).assertIsDisplayed()
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    compose.runOnIdle { width = 400.dp; Snapshot.sendApplyNotifications() }
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
  }

  @Test fun `la sezione scelta sopravvive alla ricreazione dello stato salvato`() {
    compose.mainClock.autoAdvance = false
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(900.dp).fillMaxHeight()) { DemoSettings() }
      }
    }
    advance(600)
    compose.onNodeWithTag("sec:sync").performClick()
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    restoration.emulateSavedInstanceStateRestore()
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
  }

  @Test fun `Indietro segue LocalFluidRouteFront dentro FluidTabPages`() {
    val activityBack = installActivityBack()
    compose.mainClock.autoAdvance = false
    width = 400.dp
    tab = "impostazioni"
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidTabPages(selected = tab, modifier = Modifier.fillMaxSize()) { current ->
            if (current == "impostazioni") DemoSettings() else FluidScreen(title = "Home") { item { Text("Pagina Home") } }
          }
        }
      }
    }
    advance(600)

    // Apri Sincronizzazione nella scheda Impostazioni.
    compose.onNodeWithTag("sec:sync").performClick()
    advance(700)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()

    // Sposta Impostazioni dietro (LocalFluidRouteFront = false).
    compose.runOnIdle { tab = "home"; Snapshot.sendApplyNotifications() }
    advance(600)
    compose.onNodeWithText("Pagina Home").assertIsDisplayed()

    // Indietro non deve rubare il back dalla scheda nascosta: arriva all'attività.
    pressBack()
    assertEquals(1, activityBack[0])

    // Tornando su Impostazioni il dettaglio è ancora lì e Indietro ora torna all'elenco.
    compose.runOnIdle { tab = "impostazioni"; Snapshot.sendApplyNotifications() }
    advance(600)
    compose.onNodeWithText("Contenuto sync").assertIsDisplayed()
    pressBack()
    compose.onNodeWithTag("sec:sync").assertIsDisplayed()
    assertEquals(1, activityBack[0])
  }
}
