package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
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
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageHost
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
 * R37 · E-108 (Pampa Archive): l'Indietro delle pagine è della scheda **davanti**. Dentro `FluidTabPages` ogni scheda ha
 * il suo `FluidNavHost`, e la scheda nascosta resta composta con la sua pila. Fino alla R36 il gestore dell'host di una
 * scheda nascosta con una pagina aperta restava acceso: se era stato registrato dopo quello della scheda davanti, per
 * l'ordine dei gestori (l'ultimo vince) si prendeva il suo Indietro e chiudeva una pagina che non si vede.
 *
 * Il caso di Pampa Archive: in Sfoglia si apre `/Download`, si passa a Cerca, si apre un risultato, si torna a Sfoglia e
 * si preme Indietro: si chiudeva il risultato in Cerca, invisibile, e non la cartella.
 *
 * L'ordine al ritorno davanti: una scheda che torna davanti con una pagina aperta passa prima dei gestori che la chrome
 * compone nello stesso passo (il «torna alla scheda di prima» della ricerca, qui la chrome vera di
 * `FluidAdaptiveNavigation`, telefono e tablet), e i gestori della pagina restano prima del suo host.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class R37E108TabPagesBackTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("sfoglia")
  private var query by mutableStateOf("")
  private val navs = mutableMapOf<String, NavHostController>()

  /** Il gestore della pagina di Cerca (una selezione, una ricerca aperta dentro la pagina). */
  private var innerActive by mutableStateOf(false)
  private var innerHits = 0


  /** Le pile di [FluidPageHost], per la variante senza navigation. */
  private val stacks = mutableMapOf("sfoglia" to mutableStateOf(listOf("radice")), "cerca" to mutableStateOf(listOf("radice")))

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Chi riceve Indietro quando nessuna pagina lo vuole: l'attività, registrata prima di tutto. */
  private fun installActivityBack(): IntArray {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    return received
  }

  private fun showNav() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidTabPages(selected = selected) { tab -> TabHost(tab) }
      }
    }
    advance(400)
  }

  /**
   * Come Pampa Archive: la navigazione adattiva con la ricerca (`SearchTabSelection`) e un `FluidNavHost` per scheda in
   * `FluidTabPages`. Il campo resta anche con una pagina aperta: la chrome compone il suo «torna alla scheda di prima» ogni
   * volta che si sceglie Cerca, dopo le pagine.
   */
  private fun showAdaptive(width: Dp) {
    compose.mainClock.autoAdvance = false
    val items = listOf(
      FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
      FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
    )
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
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
    }
    advance(600)
  }

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    SideEffect { navs[tab] = controller }
    FluidNavHost(navController = controller, startDestination = "radice") {
      composable("radice") { Text("Radice $tab") }
      composable("pagina") {
        if (tab == "cerca") FluidBackHandler(enabled = innerActive) {
          innerActive = false
          innerHits++
        }
        Text("Pagina $tab")
      }
    }
  }

  private fun showPages() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidTabPages(selected = selected) { tab ->
          val stack = stacks.getValue(tab)
          FluidPageHost(stack = stack.value, onBack = { stack.value = stack.value.dropLast(1) }) { page ->
            Text("$page $tab")
          }
        }
      }
    }
    advance(400)
  }

  /** Una scrittura dalla prova, annunciata subito a Compose (l'orologio è fermo). */
  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  private fun select(tab: String) {
    write { selected = tab }
    advance(400)
  }

  private fun open(tab: String) {
    write { navs.getValue(tab).navigate("pagina") }
    advance(800)
  }

  private fun route(tab: String): String? = compose.runOnIdle { navs.getValue(tab).currentBackStackEntry?.destination?.route }

  private fun pressBack() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      // Quello che il gestore ha scritto (la pila accorciata) arriva subito alla composizione.
      Snapshot.sendApplyNotifications()
    }
    advance(800)
  }

  @Test
  fun `E-108 due schede con una pagina aperta ciascuna - Indietro chiude solo quella davanti`() {
    showNav()
    open("sfoglia")
    select("cerca")
    open("cerca")

    // Sfoglia davanti: il suo host fu registrato prima di quello di Cerca.
    select("sfoglia")
    pressBack()
    assertEquals("si chiude la cartella di Sfoglia, davanti", "radice", route("sfoglia"))
    assertEquals("il risultato di Cerca, nascosto, resta", "pagina", route("cerca"))

    // E al contrario.
    open("sfoglia")
    select("cerca")
    pressBack()
    assertEquals("radice", route("cerca"))
    assertEquals("pagina", route("sfoglia"))
  }

  @Test
  fun `E-108 lo stesso dopo un cambio di scheda avanti e indietro`() {
    showNav()
    open("sfoglia")
    select("cerca")
    open("cerca")
    select("sfoglia")
    select("cerca")
    select("sfoglia")

    pressBack()
    assertEquals("radice", route("sfoglia"))
    assertEquals("pagina", route("cerca"))

    select("cerca")
    pressBack()
    assertEquals("radice", route("cerca"))
    assertEquals("radice", route("sfoglia"))
  }

  @Test
  fun `E-108 una scheda nascosta con la pila alta non risponde a onBackPressed`() {
    val activity = installActivityBack()
    showNav()
    select("cerca")
    open("cerca")
    select("sfoglia")

    pressBack()
    assertEquals("Indietro arriva all'attività: davanti non c'è niente da chiudere", 1, activity[0])
    assertEquals("la scheda nascosta tiene la sua pagina", "pagina", route("cerca"))
  }

  private fun checkOrder(width: Dp) {
    showAdaptive(width)
    select("cerca")
    open("cerca")
    write { innerActive = true }
    advance(100)

    select("sfoglia")
    // Cerca torna davanti, e la chrome compone il suo «torna alla scheda di prima» nello stesso passo.
    select("cerca")

    pressBack()
    assertEquals("il primo Indietro è della pagina (il suo gestore)", 1, innerHits)
    assertEquals("pagina", route("cerca"))
    assertEquals("cerca", selected)

    pressBack()
    assertEquals("il secondo chiude la pagina e non cambia scheda", "radice", route("cerca"))
    assertEquals("cerca", selected)

    pressBack()
    assertEquals("alla radice, Indietro torna alla scheda di prima", "sfoglia", selected)
    assertEquals(1, innerHits)
  }

  @Test
  fun `E-108 ordine al ritorno davanti - telefono, la pagina prima del tondo della ricerca`() = checkOrder(400.dp)

  @Test
  fun `E-108 ordine al ritorno davanti - tablet, la pagina prima del campo in cima`() = checkOrder(800.dp)

  @Test
  fun `E-108 FluidPageHost con la sua pila - la scheda nascosta non prende Indietro`() {
    val activity = installActivityBack()
    showPages()
    write { stacks.getValue("sfoglia").value = listOf("radice", "cartella") }
    advance(800)
    select("cerca")
    write { stacks.getValue("cerca").value = listOf("radice", "risultato") }
    advance(800)
    select("sfoglia")

    pressBack()
    assertEquals(listOf("radice"), stacks.getValue("sfoglia").value)
    assertEquals(listOf("radice", "risultato"), stacks.getValue("cerca").value)

    pressBack()
    assertEquals("davanti non c'è più niente: l'attività", 1, activity[0])
    assertEquals(listOf("radice", "risultato"), stacks.getValue("cerca").value)
  }
}
