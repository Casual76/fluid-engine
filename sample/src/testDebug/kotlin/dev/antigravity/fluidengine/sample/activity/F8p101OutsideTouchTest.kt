package dev.antigravity.fluidengine.sample.activity

import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.101 (E-76 di Pampa Archive) · Di serie il primo gesto **fuori** dal pannello di un compito parallelo (la card della
 * pillola, un popover parallelo) lo chiude e basta: la pagina sotto non ne riceve niente. In Archive, con una selezione
 * attiva, il tocco che chiudeva la card arrivava anche a «Elimina» nella barra sotto e mandava la selezione nel cestino.
 *
 * Questa classe non nomina l'API nuova ([dev.antigravity.fluidengine.ui.fluid.FluidOutsideTouch]): compila anche sulla
 * base e lì cade (il tocco fuori arrivava alla pagina). Le prove dell'opzione stanno in `F8p101OutsideTouchOptionTest`.
 * Il dito è vero (`performTouchInput`), le parole italiane dell'engine (`it-`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-xhdpi")
class F8p101OutsideTouchTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val page = F8p101Page()

  /** I tasti della card prendono il dito (F8.95); il primo tocco fuori chiude la card e «Elimina» non clicca; il secondo sì. */
  private fun cardTapOutsideOnlyCloses() {
    val activities = FluidActivityHostState()
    compose.f8p101Folder(page, activities) { state, content -> FluidActivityHost(state) { content() } }
    val commands = compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)

    compose.f8p101Tap("Pausa")
    assertEquals("«Pausa» agisce", 1, commands.paused)
    assertEquals("e la riga sotto non riceve niente", emptyList<Int>(), page.rowTaps)
    assertTrue("«Pausa» lascia la card aperta", activities.expanded)

    compose.f8p101Tap("Elimina")
    assertFalse("il primo tocco fuori chiude la card", activities.expanded)
    assertEquals("e «Elimina» nella barra sotto non riceve il clic", 0, page.deleted)

    compose.f8p101Tap("Elimina")
    assertEquals("a card chiusa la pagina risponde dal tocco dopo", 1, page.deleted)
  }

  @Test fun `tablet - la card chiusa da un tocco fuori, e il tasto sotto non riceve il clic`() = cardTapOutsideOnlyCloses()

  @Test
  @Config(qualifiers = "it-w411dp-h900dp-xhdpi")
  fun `telefono - la card chiusa da un tocco fuori, e il tasto sotto non riceve il clic`() = cardTapOutsideOnlyCloses()

  /** Uno scorrimento che comincia fuori dalla card non scorre la lista: chiude la card quando il dito si solleva. */
  @Test fun `tablet - uno scorrimento che parte fuori chiude la card e non scorre la lista`() {
    val activities = FluidActivityHostState()
    compose.f8p101Folder(page, activities) { state, content -> FluidActivityHost(state) { content() } }
    compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)
    val before = compose.f8p101RowTop(12)
    compose.onNodeWithTag("riga-12", useUnmergedTree = true).performTouchInput {
      swipeUp(startY = centerY, endY = centerY - 600f, durationMillis = 300)
    }
    compose.f8p101Settle()
    assertEquals("la lista non è scorsa", before, compose.f8p101RowTop(12), 1f)
    assertFalse("la card si è chiusa al sollevamento", activities.expanded)
    assertEquals("e nessuna riga ha ricevuto un tocco", emptyList<Int>(), page.rowTaps)
  }

  /** Un popover parallelo (qui dichiarato con `mode = Parallel`) segue la stessa serie della card. */
  @Test fun `tablet - un popover parallelo chiuso da un tocco fuori, e il tasto sotto non riceve il clic`() {
    var anchor: Rect? = null
    var picked = 0
    val open = androidx.compose.runtime.mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Box(
              Modifier.align(Alignment.TopCenter).padding(top = 160.dp).size(120.dp, 44.dp)
                .onGloballyPositioned { anchor = it.boundsInRoot() },
            )
            page.DeleteButton(this)
            dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal(
              visible = open.value,
              onDismissRequest = { open.value = false },
              origin = { anchor },
              presentation = dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation.Popover,
              mode = dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode.Parallel,
            ) {
              FluidButton("Uno", onClick = { picked++ }, modifier = Modifier.padding(16.dp))
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.f8p101Settle()
    open.value = true
    compose.f8p101Settle()
    compose.f8p101Tap("Uno")
    assertEquals("«Uno» agisce", 1, picked)
    compose.f8p101Tap("Elimina")
    assertFalse("il primo tocco fuori chiude il popover", open.value)
    assertEquals("e «Elimina» non riceve il clic", 0, page.deleted)
  }
}

// ---------------------------------------------------------------------------------------------------------------
// La scena, in comune con `F8p101OutsideTouchOptionTest`
// ---------------------------------------------------------------------------------------------------------------

/** I contatori della pagina: le righe toccate e i clic su «Elimina», il tasto della barra della selezione di Archive. */
internal class F8p101Page {
  val rowTaps = mutableListOf<Int>()
  var deleted = 0

  /** «Elimina» in basso, sopra la lista: un tasto della pagina, sotto l'host dei modali. */
  @Composable
  fun DeleteButton(scope: BoxScope) = with(scope) {
    FluidButton(
      "Elimina",
      onClick = { deleted++ },
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).testTag("elimina"),
    )
  }
}

internal class F8p101Commands {
  var paused = 0
  var opened = 0
}

internal fun AndroidComposeTestRule<*, *>.f8p101Advance(ms: Long) {
  var left = ms
  while (left > 0) {
    Snapshot.sendApplyNotifications()
    mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    left -= 16
  }
}

internal fun AndroidComposeTestRule<*, *>.f8p101Settle(ms: Long = 800) {
  Snapshot.sendApplyNotifications()
  waitForIdle()
  f8p101Advance(ms)
  waitForIdle()
}

/** La cartella di Archive in piccolo: trenta righe che si toccano, la pillola nella barra in alto, «Elimina» in basso. */
internal fun AndroidComposeTestRule<*, *>.f8p101Folder(
  page: F8p101Page,
  activities: FluidActivityHostState,
  host: @Composable (FluidActivityHostState, @Composable () -> Unit) -> Unit,
) {
  setContent {
    FluidTheme(settings = remember { EngineSettings() }) {
      val modals = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
        host(activities) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Cartella", onBack = {}, toolbar = { title(FluidToolbarTitleMode.Inline) }) {
              items(30) { i ->
                Text("Riga $i", Modifier.fillMaxWidth().height(56.dp).testTag("riga-$i").clickable { page.rowTaps += i })
              }
            }
            page.DeleteButton(this)
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
  }
  f8p101Settle()
}

internal fun AndroidComposeTestRule<*, *>.f8p101Publish(activities: FluidActivityHostState): F8p101Commands {
  val commands = F8p101Commands()
  activities.publish(FluidActivity.transfer("copia", progress = { 0.4f }, title = "grande.bin", detail = "1 di 3 file",
    onPause = { commands.paused++ }, onOpen = { commands.opened++ }))
  f8p101Settle()
  return commands
}

/** Il dito sulla pillola (il nodo col suo nome e l'azione «Mostra i dettagli»): la card si apre. */
internal fun AndroidComposeTestRule<*, *>.f8p101OpenCard(activities: FluidActivityHostState) {
  val pill = hasContentDescription("grande.bin") and SemanticsMatcher("apre la card") {
    it.config.getOrNull(SemanticsActions.OnClick)?.label == "Mostra i dettagli"
  }
  onNode(pill).performTouchInput { click() }
  f8p101Settle()
  assertTrue("il dito sulla pillola apre la card", activities.expanded)
}

internal fun AndroidComposeTestRule<*, *>.f8p101Tap(label: String) {
  onNodeWithText(label).performTouchInput { click() }
  f8p101Settle()
}

internal fun AndroidComposeTestRule<*, *>.f8p101RowTop(index: Int): Float =
  onNodeWithTag("riga-$index", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

/** Una riga della pagina sotto il centro di [label], se c'è (per i controlli che hanno senso solo con una riga sotto). */
internal fun AndroidComposeTestRule<*, *>.f8p101HasRowUnder(label: String): Boolean {
  val center = onNodeWithText(label).fetchSemanticsNode().boundsInRoot.center
  return onAllNodes(SemanticsMatcher("una riga") {
    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("riga-") == true
  }, useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.contains(center) }
}
