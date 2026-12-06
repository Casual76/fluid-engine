package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * F8.116 (FY-52 di Fluidify) · Indietro chiude il visore delle storie anche dichiarato in una pagina di `FluidNavHost`,
 * con `FluidGlassModalHost` alla radice come in un'app vera. Il caso del Tab S9: un gesto di Indietro **annullato**, poi
 * un Indietro **confermato** (a tasto o a gesto). Il visore deve chiudersi una volta sola, l'anteprima predittiva deve
 * seguire il dito (il visore si stringe col `progress`), la pagina sotto non deve tornare indietro al posto suo, e a
 * visore chiuso Indietro torna a chi sta sotto. Anche il caso semplice (un Indietro solo) e il visore fuori da
 * `FluidNavHost`. In verticale e in orizzontale.
 *
 * Qui la chiusura è una lambda dell'app: queste passavano già sulla base (il difetto, una chiusura vecchia tenuta dalla
 * voce del modale, si vede solo con una chiusura che controlla di essere dell'apertura di adesso: vedi
 * [F8p116StoriesBackAppTest]). Restano come guardia del giro intero: l'anteprima che si stringe col dito e torna intera
 * all'annullo, la pagina sotto che non torna indietro al posto del visore, Indietro che a visore chiuso torna alla pagina.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class F8p116StoriesBackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(false)
  private var dismissed = 0
  private var parentBacks = 0
  private lateinit var nav: NavHostController

  private val stories = (0 until 3).map { i ->
    FluidStory(key = "s$i", description = "Storia ${i + 1}", durationMillis = 7_000L) { Text("Storia ${i + 1}") }
  }

  @Composable
  private fun Viewer() {
    FluidStories(
      visible = open,
      stories = stories,
      onDismissRequest = {
        dismissed++
        open = false
      },
      title = "Wrapped 2026",
    )
  }

  /**
   * [inNavHost]: il visore dichiarato nella pagina «dettaglio» di un `FluidNavHost` con due pagine (la pila ne ha due,
   * quindi il back della pagina è acceso sotto il visore), o in una pagina sola come in Fluidify ([twoPages] falso). Se
   * no, il visore sta accanto all'host dei modali, fuori da ogni `FluidNavHost`.
   */
  private fun show(inNavHost: Boolean, twoPages: Boolean = true) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK) }, systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            // Chi sta sotto tutto: riceve Indietro solo quando nessuno sopra lo vuole (Android chiuderebbe l'attività).
            BackHandler { parentBacks++ }
            if (inNavHost) {
              val controller = rememberFluidNavController()
              nav = controller
              FluidNavHost(controller, startDestination = "home") {
                composable("home") {
                  Box(Modifier.fillMaxSize()) {
                    Text("Home")
                    if (!twoPages) Viewer()
                  }
                }
                composable("dettaglio") {
                  Box(Modifier.fillMaxSize()) {
                    Text("Dettaglio")
                    Viewer()
                  }
                }
              }
            } else {
              Text("Pagina")
              Viewer()
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    settle()
    if (inNavHost && twoPages) {
      compose.runOnIdle { nav.navigate("dettaglio") }
      settle()
      assertEquals("dettaglio", route())
    }
    compose.runOnIdle { open = true }
    settle()
    compose.onNodeWithTag(FluidStoriesTags.Close).assertExists()
  }

  private fun route(): String? = compose.runOnIdle { nav.currentBackStackEntry?.destination?.route }

  private fun settle(millis: Int = 1_000) {
    repeat((millis + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idle()
    }
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private val dispatcher get() = compose.activity.onBackPressedDispatcher

  private fun started() = compose.runOnUiThread {
    dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
  }

  private fun progressed(progress: Float) = compose.runOnUiThread {
    dispatcher.dispatchOnBackProgressed(BackEventCompat(200f * progress, 300f, progress, BackEventCompat.EDGE_LEFT))
  }

  private fun cancelled() = compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }

  private fun completed() = compose.runOnUiThread { dispatcher.onBackPressed() }

  /** Un gesto annullato a metà: il visore si stringe col dito, poi torna intero e resta aperto. */
  private fun cancelledGesture() {
    started()
    progressed(0.5f)
    settle(48)
    assertTrue("l'anteprima segue il dito (largo ${width()} su ${fullWidth()})", width() < fullWidth() * 0.99f)
    cancelled()
    settle(400)
    compose.onNodeWithTag(FluidStoriesTags.Close).assertExists()
    assertEquals("un gesto annullato non chiude", 0, dismissed)
    assertEquals(fullWidth(), width(), 0.5f)
  }

  private var full = 0f

  private fun fullWidth(): Float = full

  private fun width(): Float = compose.onNodeWithTag(FluidStoriesTags.Root).fetchSemanticsNode().boundsInRoot.width

  private fun measureAtRest() {
    full = width()
    assertTrue(full > 0f)
  }

  private fun assertClosedOnce(expectedRoute: String?) {
    settle()
    assertEquals("Indietro chiude il visore, una volta", 1, dismissed)
    assertEquals("chi sta sotto non riceve Indietro", 0, parentBacks)
    compose.onNodeWithTag(FluidStoriesTags.Close).assertDoesNotExist()
    if (expectedRoute != null) assertEquals("la pagina sotto non torna indietro", expectedRoute, route())
  }

  /** A visore chiuso, Indietro torna a chi sta sotto: la pagina (con due pagine) o il gestore della radice. */
  private fun assertBackGoesBelow(twoPagesInNavHost: Boolean) {
    completed()
    settle()
    if (twoPagesInNavHost) {
      assertEquals("home", route())
      assertEquals(0, parentBacks)
    } else {
      assertEquals(1, parentBacks)
    }
    assertEquals(1, dismissed)
  }

  // --- Dentro FluidNavHost --------------------------------------------------------------------------------------------

  @Test
  fun dentroNavHostAnnullatoPoiIndietro() {
    show(inNavHost = true)
    measureAtRest()
    cancelledGesture()
    completed()
    assertClosedOnce("dettaglio")
    assertBackGoesBelow(twoPagesInNavHost = true)
  }

  @Test
  fun dentroNavHostAnnullatoPoiGestoConAnteprima() {
    show(inNavHost = true)
    measureAtRest()
    cancelledGesture()
    started()
    progressed(0.5f)
    settle(48)
    assertTrue("l'anteprima segue il dito anche dopo un annullo (largo ${width()} su ${fullWidth()})", width() < fullWidth() * 0.99f)
    assertEquals("la pagina sotto resta", "dettaglio", route())
    completed()
    assertClosedOnce("dettaglio")
    assertBackGoesBelow(twoPagesInNavHost = true)
  }

  @Test
  fun dentroNavHostPaginaSolaAnnullatoPoiIndietro() {
    show(inNavHost = true, twoPages = false)
    measureAtRest()
    cancelledGesture()
    completed()
    assertClosedOnce("home")
    assertBackGoesBelow(twoPagesInNavHost = false)
  }

  @Test
  fun dentroNavHostDueAnnulliPoiGesto() {
    show(inNavHost = true)
    measureAtRest()
    cancelledGesture()
    cancelledGesture()
    started()
    progressed(0.5f)
    settle(48)
    assertTrue(width() < fullWidth() * 0.99f)
    completed()
    assertClosedOnce("dettaglio")
  }

  @Test
  fun dentroNavHostUnIndietroSolo() {
    show(inNavHost = true)
    completed()
    assertClosedOnce("dettaglio")
    assertBackGoesBelow(twoPagesInNavHost = true)
  }

  @Test
  fun dentroNavHostGestoConAnteprima() {
    show(inNavHost = true)
    measureAtRest()
    started()
    progressed(0.5f)
    settle(48)
    assertTrue("l'anteprima segue il dito", width() < fullWidth() * 0.99f)
    completed()
    assertClosedOnce("dettaglio")
  }

  @Test
  @Config(qualifiers = "w640dp-h360dp-land-mdpi")
  fun dentroNavHostInOrizzontaleAnnullatoPoiIndietro() {
    show(inNavHost = true)
    measureAtRest()
    cancelledGesture()
    completed()
    assertClosedOnce("dettaglio")
    assertBackGoesBelow(twoPagesInNavHost = true)
  }

  // --- Fuori da FluidNavHost ------------------------------------------------------------------------------------------

  @Test
  fun fuoriDaNavHostAnnullatoPoiIndietro() {
    show(inNavHost = false)
    measureAtRest()
    cancelledGesture()
    completed()
    assertClosedOnce(null)
    assertBackGoesBelow(twoPagesInNavHost = false)
  }

  @Test
  fun fuoriDaNavHostAnnullatoPoiGestoConAnteprima() {
    show(inNavHost = false)
    measureAtRest()
    cancelledGesture()
    started()
    progressed(0.5f)
    settle(48)
    assertTrue("l'anteprima segue il dito anche dopo un annullo", width() < fullWidth() * 0.99f)
    completed()
    assertClosedOnce(null)
  }

  @Test
  fun fuoriDaNavHostUnIndietroSolo() {
    show(inNavHost = false)
    completed()
    assertClosedOnce(null)
    assertBackGoesBelow(twoPagesInNavHost = false)
  }
}
