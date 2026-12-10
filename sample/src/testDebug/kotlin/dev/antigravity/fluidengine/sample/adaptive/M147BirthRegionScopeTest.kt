@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassBirthRegion
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * Revisione della R37 · M-147 · **La zona della «nascita col vetro» è dei due pannelli.**
 *
 * `FluidGlassBirthRegion` (un contenitore del vetro che nasce in un posto già mostrato ha il vetro di nascita) avvolgeva
 * tutto `FluidListDetailScaffold`, anche il pannello solo del telefono. Ora vale solo coi due pannelli affiancati.
 *
 * Secondo giro: un host di pagine dentro un pannello spegne la zona **solo per i vetri che nascono con una sua pagina**,
 * cioè nel suo primo fotogramma e durante la transizione d'entrata, che li copre. Dopo, la zona del pannello vale di
 * nuovo: la barra di una mail aperta come pagina di un `FluidNavHost` nel dettaglio, che passa da «caricamento» a
 * «caricata» a pagina ferma, nasce col vetro (il primo giro la spegneva per tutta la pagina, e tornava il fotogramma
 * senza «‹» e senza tasti). Il probe legge la zona come la legge un contenitore: una volta, quando nasce.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class M147BirthRegionScopeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Chi ha visto la zona e se, nascendo, era «già mostrata» (`null`: fuori dalla zona). */
  private val seen = mutableMapOf<String, Boolean?>()
  private var stack by mutableStateOf(listOf("radice"))
  private var late by mutableStateOf(false)
  private var mid by mutableStateOf(false)
  private var prepared by mutableStateOf(false)
  private var loaded by mutableStateOf(false)
  private lateinit var nav: NavHostController

  @Before fun start() {
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** La sonda: alla prova serve solo che nasca, e legga la zona come la legge un contenitore. */
  @Composable
  private fun Probe(name: String) {
    val region = LocalFluidGlassBirthRegion.current
    val atBirth = remember { region?.inView }
    SideEffect { seen[name] = atBirth }
    Box(Modifier.size(1.dp))
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) {
    compose.runOnIdle {
      block()
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  private fun show(width: Dp) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidListDetailScaffold(
            ambient = null,
            showDetail = true,
            list = { Probe("elenco") },
            detail = {
              Box {
                Probe("dettaglio")
                FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }) { page ->
                  Probe("pagina $page")
                  if (late) Probe("dopo in $page")
                }
              }
            },
          )
        }
      }
    }
    settle()
  }

  @Test fun `col pannello solo l'elenco e' fuori dalla zona`() {
    show(400.dp)
    assertTrue("un pannello solo non è un posto che mostra cose nuove senza transizione", "elenco" in seen)
    assertEquals(null, seen["elenco"])
  }

  @Test fun `coi due pannelli la zona c'e', e un host nel pannello la spegne solo per chi nasce con la pagina`() {
    show(1200.dp)
    assertNotNull("l'elenco accanto al dettaglio", seen["elenco"])
    assertNotNull("il dettaglio accanto all'elenco (la barra della mail di M-147)", seen["dettaglio"])
    assertEquals("la pagina nata con l'host, nel primo fotogramma", false, seen["pagina radice"])

    write { stack = listOf("radice", "cartella") }
    assertEquals("una pagina che entra con la sua transizione", false, seen["pagina cartella"])

    // A pagina ferma, una cosa nuova nella pagina nasce in un posto già mostrato: la zona del pannello vale di nuovo.
    write { late = true }
    assertEquals("nato dopo l'entrata, nella pagina in cima", true, seen["dopo in cartella"])
  }

  private fun frames(count: Int) = repeat(count) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /**
   * Terzo giro della revisione (punti 5 e 6): una sonda che nasce **a metà dell'entrata** della pagina (l'orologio fermo
   * dopo tre fotogrammi del passo) legge «non mostrato»: senza il controllo dell'host in movimento leggeva «mostrato»,
   * e le prove di prima restavano verdi. E una sonda che nasce in una pagina **composta in anticipo** (`precomposePage`,
   * fuori dal disegno) legge «non mostrato»: la pagina preparata non è in vista.
   */
  @Test fun `una sonda nata a meta' dell'entrata, o in una pagina preparata, legge non mostrato`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(1200.dp).fillMaxHeight()) {
          FluidListDetailScaffold(
            ambient = null,
            showDetail = true,
            list = { Probe("elenco") },
            detail = {
              FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }, precomposePage = "pronta") { page ->
                Probe("pagina $page")
                if (mid) Probe("a metà in $page")
                if (prepared) Probe("dopo in $page")
              }
            },
          )
        }
      }
    }
    frames(60)
    // La pagina preparata c'è già, ferma e fuori dal disegno: una cosa che ci nasce ora non è in vista.
    compose.runOnIdle { prepared = true }
    frames(3)
    assertEquals("nato nella pagina preparata in anticipo", false, seen["dopo in pronta"])
    assertEquals("nato a pagina ferma, nella pagina in cima", true, seen["dopo in radice"])

    compose.runOnIdle { stack = listOf("radice", "cartella") }
    frames(3)
    compose.runOnIdle { mid = true }
    frames(1)
    assertEquals("nato a metà dell'entrata della pagina", false, seen["a metà in cartella"])
  }

  @Test fun `la barra della mail che si carica in una pagina di un FluidNavHost nel dettaglio nasce col vetro`() {
    FluidGlassContainerDiagnostics.trackForTesting = true
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(1200.dp).fillMaxHeight()) {
          FluidListDetailScaffold(
            ambient = null,
            showDetail = true,
            list = { Text("Posta in arrivo") },
            detail = {
              val controller = rememberFluidNavController()
              SideEffect { nav = controller }
              FluidNavHost(controller, "vuoto") {
                composable("vuoto") { Text("Nessuna mail aperta") }
                composable("mail") {
                  // Come Mail: «caricamento» col titolo e la «‹», poi la mail caricata coi suoi tasti.
                  if (!loaded) {
                    FluidScreen(title = "Offerta sintetica", onBack = { nav.popBackStack() }) {
                      item(key = "caricamento") { Box(Modifier.fillMaxWidth().height(120.dp)) }
                    }
                  } else {
                    FluidScreen(
                      title = "Offerta sintetica",
                      onBack = { nav.popBackStack() },
                      toolbar = {
                        button("archivia", FluidIcons.Archive, "Archivia", onClick = {})
                        button("elimina", FluidIcons.Delete, "Elimina", onClick = {})
                      },
                    ) {
                      items(6) { Text("Riga della mail $it") }
                    }
                  }
                }
              }
            },
          )
        }
      }
    }
    settle()
    val initial = FluidGlassContainerDiagnostics.trackedForTesting.toSet()
    write { nav.navigate("mail") }
    val before = FluidGlassContainerDiagnostics.trackedForTesting.toSet()
    val entered = before.filter { it !in initial }
    assertTrue("la pagina che entra ha la sua barra", entered.isNotEmpty())
    assertFalse("i vetri che nascono con la pagina non hanno il vetro di nascita (li copre la transizione): " +
      entered.map { it.birthInView }, entered.any { it.birthInView })

    write { loaded = true }
    val born = FluidGlassContainerDiagnostics.trackedForTesting.filter { it !in before }
    assertTrue("la barra caricata ha dei contenitori nuovi", born.isNotEmpty())
    assertTrue(
      "la barra che nasce a pagina ferma, nel dettaglio già mostrato, ha il vetro di nascita: " +
        born.map { it.birthInView },
      born.all { it.birthInView },
    )
  }
}
