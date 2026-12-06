package dev.antigravity.fluidengine.sample.novita

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.116 (FY-52 di Fluidify) · Il caso dell'app, come lo scrive `WrappedBackTest` di Fluidify: la regola Compose v1,
 * `FluidNavHost` con un controller di androidx, il visore in una pagina con un tasto suo in `actions` e il foglio Condividi
 * dichiarato chiuso accanto, l'orologio fermo mosso a passi lunghi. Per ogni giro: un gesto annullato, poi un Indietro (a
 * tasto la prima volta, a gesto in pausa la seconda).
 *
 * Il difetto stava nella **chiusura** che l'host chiamava: il Wrapped passa `onDismissRequest = ::closeViewer`, una
 * funzione locale che controlla di essere ancora dell'apertura di adesso (`opening !== currentOpening`). Per Kotlin i
 * riferimenti a quella funzione sono tutti uguali, e la voce del modale, che li teneva per uguaglianza, restava con quello
 * della prima composizione, a visore chiuso: Indietro lo chiamava, la guardia lo trovava scaduto e il visore restava
 * aperto. [WrappedClone] è il Wrapped prima del ripiego, senza musica e senza Soloist: sulla base cade, dopo F8.116 passa.
 * Le varianti senza la guardia ([Wrapped]) passavano già: la chiusura vecchia lì faceva lo stesso lavoro della nuova.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp-port-mdpi")
class F8p116StoriesBackAppTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val stories = listOf(
    FluidStory(key = "intro", description = "Wrapped", durationMillis = 7_000L) { Text("Wrapped") },
  )

  private val visible = mutableStateOf(false)
  private var closed = 0
  private var parentBacks = 0

  // --- Il Wrapped di Fluidify, con la guardia dell'apertura: cadeva sulla base -----------------------------------------

  @Test fun copiaDelWrapped() = backRounds(clone = true)

  @Test
  @Config(qualifiers = "w1200dp-h800dp-land-mdpi")
  fun copiaDelWrappedInOrizzontale() = backRounds(clone = true)

  @Test fun copiaDelWrappedFuoriDaNavHost() = backRounds(clone = true, inNavHost = false)

  /** L'anteprima predittiva segue il dito anche dopo un gesto annullato, e il gesto confermato chiude. */
  @Test
  fun copiaDelWrappedAnteprimaDopoUnAnnullo() {
    show(clone = true)
    open()
    val full = width()
    cancelledGesture()
    assertEquals("annullato, il visore torna intero", full, width(), 0.5f)
    started()
    progressed(.5f)
    settle(32)
    assertTrue("l'anteprima segue il dito (largo ${width()} su $full)", width() < full * 0.99f)
    compose.runOnIdle { dispatcher.onBackPressed() }
    settle()
    assertEquals(1, closed)
    assertEquals(0, parentBacks)
    compose.onNodeWithTag(FluidStoriesTags.Close).assertDoesNotExist()
  }

  /** La X chiudeva già: passa dal contenuto del visore, non dalla chiusura tenuta dalla voce. */
  @Test
  fun copiaDelWrappedLaXDopoUnAnnullo() {
    show(clone = true)
    open()
    cancelledGesture()
    compose.onNodeWithTag(FluidStoriesTags.Close).performClick()
    settle()
    assertEquals(1, closed)
    compose.onNodeWithTag(FluidStoriesTags.Close).assertDoesNotExist()
  }

  /** Riaperto dopo una chiusura (un'apertura nuova, una guardia nuova), Indietro chiude ancora. */
  @Test
  fun copiaDelWrappedRiaperto() {
    show(clone = true)
    repeat(3) { round ->
      open()
      compose.runOnIdle { dispatcher.onBackPressed() }
      settle()
      assertEquals("apertura ${round + 1}", round + 1, closed)
    }
    assertEquals(0, parentBacks)
  }

  // --- Senza la guardia: passavano già ---------------------------------------------------------------------------------

  @Test fun comeFluidifySenzaGuardia() = backRounds(clone = false, androidxController = true, share = true, actions = true)

  @Test fun soloIlVisore() = backRounds(clone = false, androidxController = false, share = false, actions = false)

  // --- Il giro di WrappedBackTest ---------------------------------------------------------------------------------------

  private fun backRounds(
    clone: Boolean,
    inNavHost: Boolean = true,
    androidxController: Boolean = true,
    share: Boolean = true,
    actions: Boolean = true,
  ) {
    show(clone, inNavHost, androidxController, share, actions)
    for (paused in listOf(false, true)) {
      open()
      if (paused) {
        compose.onNodeWithTag(FluidStoriesTags.Pause).performClick()
        settle(32)
      }
      cancelledGesture()
      compose.runOnIdle {
        if (paused) {
          dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
          dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 300f, .5f, BackEventCompat.EDGE_LEFT))
        }
        dispatcher.onBackPressed()
      }
      settle()
      assertEquals("Indietro chiude il visore (giro in pausa: $paused)", if (paused) 2 else 1, closed)
      assertEquals("chi sta sotto non riceve Indietro", 0, parentBacks)
      compose.onNodeWithTag(FluidStoriesTags.Close).assertDoesNotExist()
    }
    compose.runOnIdle { dispatcher.onBackPressed() }
    assertEquals("a visore chiuso Indietro torna sotto", 1, parentBacks)
  }

  private val dispatcher get() = compose.activity.onBackPressedDispatcher

  private fun started() = compose.runOnIdle {
    dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
  }

  private fun progressed(progress: Float) = compose.runOnIdle {
    dispatcher.dispatchOnBackProgressed(BackEventCompat(200f * progress, 300f, progress, BackEventCompat.EDGE_LEFT))
  }

  private fun cancelledGesture() {
    val before = closed
    started()
    progressed(.5f)
    settle(32)
    compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
    settle(32)
    compose.onNodeWithTag(FluidStoriesTags.Close).assertExists()
    assertEquals("un gesto annullato non chiude", before, closed)
  }

  private fun open() {
    compose.runOnIdle { visible.value = true }
    settle()
    compose.onNodeWithTag(FluidStoriesTags.Close).assertExists()
  }

  private fun width(): Float = compose.onNodeWithTag(FluidStoriesTags.Root).fetchSemanticsNode().boundsInRoot.width

  private fun show(
    clone: Boolean,
    inNavHost: Boolean = true,
    androidxController: Boolean = true,
    share: Boolean = true,
    actions: Boolean = true,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK) }, systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            BackHandler { parentBacks++ }
            val onDismiss = {
              closed++
              visible.value = false
            }
            val viewer: @Composable () -> Unit = {
              if (clone) WrappedClone(visible.value, onDismiss) else Wrapped(visible.value, share, actions, onDismiss)
            }
            if (inNavHost) {
              val navigation: NavHostController =
                if (androidxController) rememberNavController() else rememberFluidNavController()
              FluidNavHost(navigation, startDestination = "home") {
                composable("home") { viewer() }
              }
            } else {
              viewer()
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    settle()
  }

  @Composable
  private fun Wrapped(visible: Boolean, share: Boolean, actions: Boolean, onDismiss: () -> Unit) {
    FluidStories(
      visible = visible,
      stories = stories,
      onDismissRequest = onDismiss,
      state = rememberFluidStoriesState(),
      title = "Wrapped 2026",
      actions = if (actions) {
        { _ -> Box(Modifier.size(40.dp).testTag("condividi").clickable { }) }
      } else null,
    )
    if (share) {
      val item: FluidShareItem? = null
      FluidShareSheet(item = item, onDismissRequest = {})
    }
  }

  /**
   * Il Wrapped di Fluidify prima del ripiego (`WrappedStories.kt`, `6c6370c3^1`), senza musica e senza Soloist: la guardia
   * dell'apertura, la chiusura come funzione locale passata per riferimento, la pausa per la condivisione, l'osservatore
   * del ciclo di vita e il foglio Condividi chiuso.
   */
  @Composable
  private fun WrappedClone(visible: Boolean, onDismiss: () -> Unit) {
    val state = rememberFluidStoriesState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val opening = remember(visible) { Any() }
    var request by remember(opening) { mutableStateOf<Any?>(null) }
    var pausedForShare by rememberSaveable { mutableStateOf(false) }
    val currentOpening by rememberUpdatedState(opening)
    val dismiss by rememberUpdatedState(onDismiss)
    fun endShare() {
      if (opening !== currentOpening) return
      request = null
      if (pausedForShare) {
        pausedForShare = false
        state.resume()
      }
    }
    fun closeViewer() {
      if (opening !== currentOpening) return
      endShare()
      dismiss()
    }
    LaunchedEffect(opening, state.index, request, state.paused) {
      if (request == null) {
        endShare()
      } else if (!state.paused) {
        pausedForShare = true
        state.pause()
      }
    }
    if (visible) {
      DisposableEffect(lifecycle, opening) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) closeViewer() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
      }
    }
    FluidStories(
      visible = visible,
      stories = stories,
      onDismissRequest = ::closeViewer,
      state = state,
      title = "Wrapped 2026",
      actions = { _ -> Box(Modifier.size(40.dp).testTag("condividi").clickable { request = Any() }) },
    )
    val item: FluidShareItem? = null
    FluidShareSheet(item = item, onDismissRequest = ::endShare)
  }

  private fun settle(millis: Long = 1_000) {
    compose.mainClock.advanceTimeByFrame()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(millis)
    compose.waitForIdle()
  }
}
