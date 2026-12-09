package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R36.1 · PN-05 (Pampa Notes, P0): con le schede che salvano e ripristinano il loro ramo (`popUpTo { saveState = true }`
 * più `restoreState = true`, la ricetta di Material) l'app si chiudeva con `IllegalArgumentException: Key … was used
 * multiple times` in `SaveableStateHolderImpl`.
 *
 * La voce che `restoreState` ricrea è un oggetto nuovo con l'`id` di quella salvata. Se quella stava ancora uscendo,
 * l'host le metteva tutte e due fra le pagine da disegnare (una sopra, una sotto) nello stesso fotogramma, e le due
 * chiedevano lo stato salvabile con la stessa chiave. Il caso visto sul Tab S9: Materie → Storia → Nota → PDF, Indietro,
 * Indietro e tocco su «Materie» nella barra.
 *
 * Qui la ricetta è quella di Pampa Notes prima dell'aggiramento (`navigateTopLevelRoute`), con tre schede pari.
 * Dopo la correzione la voce ripristinata prende il posto di quella che esce, con la sua composizione: la lista della
 * cartella resta dov'era, e il movimento che c'era (la nota che esce) finisce com'era cominciato.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class R36p1PN05RestoredTabTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var nav: NavHostController
  private lateinit var host: FluidPageHostState
  private val tabs = listOf("home", "materie", "altro")

  /** Le pagine composte adesso, per nome: una pagina composta due volte ci compare due volte. */
  private val alive = mutableListOf<String>()

  /** La lista della cartella, l'ultima composta, e come spostarla. */
  private var folderList: LazyListState? = null
  private var scrollFolder: (Int) -> Unit = {}

  @Composable
  private fun Page(name: String, content: @Composable () -> Unit = { Text(name) }) {
    DisposableEffect(Unit) {
      alive += name
      onDispose { alive -= name }
    }
    content()
  }

  /** Una cartella lunga, come quella di Pampa Notes: lo scorrimento sta in un `rememberSaveable` della lista. */
  @Composable
  private fun Folder() {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    SideEffect {
      folderList = list
      scrollFolder = { row -> scope.launch { list.scrollToItem(row) } }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
      items(100) { row -> Text("Riga $row", Modifier.fillMaxWidth().height(48.dp)) }
    }
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val controller = rememberFluidNavController()
        nav = controller
        val state = rememberFluidPageHostState()
        host = state
        FluidNavHost(
          navController = controller,
          startDestination = "home",
          modifier = Modifier.fillMaxSize(),
          state = state,
          peer = FluidPeerMove { from, to ->
            val i = tabs.indexOf(from.destination.route)
            val j = tabs.indexOf(to.destination.route)
            if (i < 0 || j < 0) 0 else j - i
          },
        ) {
          for (tab in tabs) composable(tab) { Page(tab) }
          composable("cartella", transition = FluidPageTransition.Expand) { Page("cartella") { Folder() } }
          composable("nota", transition = FluidPageTransition.Expand) { Page("nota") }
          composable("pdf", transition = FluidPageTransition.Expand) { Page("pdf") }
        }
      }
    }
    compose.waitForIdle()
  }

  /**
   * Il tocco su una scheda: salva il ramo che si lascia e ripristina quello della scheda toccata. La partenza resta
   * sempre in fondo alla pila e non ripristina niente (il suo `id` in `backStackMap` è quello del ramo salvato).
   */
  private fun NavHostController.tab(route: String) {
    val start = graph.findStartDestination()
    navigate(route) {
      popUpTo(start.id) { saveState = true }
      launchSingleTop = true
      restoreState = route != start.route
    }
  }

  private fun go(block: NavHostController.() -> Unit) {
    compose.runOnIdle { nav.block() }
    compose.waitForIdle()
  }

  private fun frames(count: Int) = repeat(count) { compose.mainClock.advanceTimeByFrame() }

  private fun route(): String? = compose.runOnIdle { nav.currentBackStackEntry?.destination?.route }

  private fun folderRow(): Int = compose.runOnIdle { checkNotNull(folderList).firstVisibleItemIndex }

  private fun count(name: String): Int = compose.runOnIdle { alive.count { it == name } }

  /** Home → Materie → Storia (la cartella), con la lista scorsa alla riga 30. */
  private fun openScrolledFolder() {
    show()
    go { tab("materie") }
    go { navigate("cartella") }
    compose.runOnIdle { scrollFolder(30) }
    compose.waitForIdle()
    assertEquals("la lista e' scorsa", 30, folderRow())
  }

  @Test
  fun `doppio Indietro dal PDF e tocco sulla scheda mentre la nota esce`() {
    openScrolledFolder()
    go { navigate("nota") }
    go { navigate("pdf") }
    go { popBackStack() }

    compose.mainClock.autoAdvance = false
    // Il secondo Indietro: la nota comincia a uscire, e la cartella e' la pagina sotto.
    compose.runOnUiThread { nav.popBackStack() }
    frames(4)
    compose.runOnUiThread { assertEquals(FluidPageMove.Pop, host.kind) }
    // «Materie» mentre la nota esce: la cartella salvata torna subito, con un'altra voce e lo stesso id.
    compose.runOnUiThread { nav.tab("materie") }
    frames(4)
    compose.runOnUiThread {
      assertEquals("la nota continua a uscire", FluidPageMove.Pop, host.kind)
      assertEquals("nota", (host.from as NavBackStackEntry).destination.route)
      assertTrue("la nota e' ancora composta", "nota" in alive)
      assertEquals("la cartella e' composta una volta sola", 1, alive.count { it == "cartella" })
    }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    assertEquals("cartella", route())
    assertEquals(1, count("cartella"))
    assertEquals(0, count("nota"))
    assertEquals("la lista e' rimasta dov'era", 30, folderRow())
  }

  @Test
  fun `tocco sulla scheda con una pagina aperta - torna il ramo salvato senza muoversi`() {
    openScrolledFolder()

    go { tab("materie") }

    assertEquals("cartella", route())
    assertFalse("niente movimento: e' la stessa pagina", compose.runOnIdle { host.isMoving })
    assertEquals(1, count("cartella"))
    assertEquals("la lista e' rimasta dov'era", 30, folderRow())
  }

  @Test
  fun `tocco sulla scheda gia' in cima`() {
    show()
    go { tab("materie") }

    go { tab("materie") }

    assertEquals("materie", route())
    assertEquals(1, count("materie"))
  }

  @Test
  fun `cambio di scheda e ritorno prima che la cartella sia uscita`() {
    openScrolledFolder()

    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { nav.tab("altro") }
    frames(1)
    compose.runOnUiThread { nav.tab("materie") }
    frames(6)
    compose.runOnUiThread { assertTrue("cartella" in alive) }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    assertEquals("cartella", route())
    assertEquals(1, count("cartella"))
    assertEquals("la lista e' rimasta dov'era", 30, folderRow())
  }

  @Test
  fun `cambio di scheda e ritorno a riposo - la cartella torna con lo scorrimento`() {
    openScrolledFolder()

    go { tab("altro") }
    assertEquals("altro", route())
    assertEquals(0, count("cartella"))
    go { tab("materie") }

    assertEquals("cartella", route())
    assertEquals(1, count("cartella"))
    assertEquals("la lista e' tornata dov'era", 30, folderRow())
  }
}
