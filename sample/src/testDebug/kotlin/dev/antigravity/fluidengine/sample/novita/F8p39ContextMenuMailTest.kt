@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLifts
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerProbe
import dev.antigravity.fluidengine.ui.fluid.FluidMenuProbeFrame
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * F8.39 · Richiesta M-03 di Pampa Mail: il menu contestuale nelle liste raggruppate, come lo usa la posta (una
 * [FluidListRow] con `contextActions` dentro [fluidGroupedItems]).
 *
 * 1. **La riga non resta gonfia mentre si scorre.** Il dito tiene premuta una riga, la riga si gonfia e si accende (la
 *    scala viva che legge anche la card sollevata, [FluidContextLifts]); poi il dito sale e la lista prende il gesto. Da
 *    li', col dito ancora giu', la riga torna a riposo. Fino alla 4.0 la luce guardava il consumo solo nel passaggio
 *    `Main`, dove la riga arriva prima della lista, e restava accesa fino al rilascio: dentro `fluidGroupedItems` (il
 *    caso di Mail, rilievo C1-1) e dentro `FluidListGroup` (il gruppo liberava solo il ritaglio degli angoli).
 * 2. **«Archivia» dal menu non lascia un buco ne' un salto.** L'azione toglie l'elemento dalla lista mentre il menu si
 *    chiude. La riga sotto sale con l'animazione della lista (passando per le posizioni di mezzo) fino al posto della
 *    riga tolta, e il menu si chiude fino in fondo: l'ultimo fotogramma del suo layer ha il velo spento. Fino alla 4.0
 *    la riga uscita dalla composizione toglieva la voce dall'host, e menu, velo e card sparivano in un fotogramma a
 *    meta' dell'uscita (rilievo P5). Con il vetro liquido e con quello di prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class F8p39ContextMenuMailTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: FluidGlassModalHostState
  private lateinit var list: LazyListState
  private val mails = mutableStateListOf<Int>()
  private val frames = ArrayList<FluidMenuProbeFrame>()
  private var diagnosticsWere = false

  @Before fun start() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidMenuLayerProbe.onFrame = { frames += it }
  }

  @After fun stop() {
    FluidMenuLayerProbe.onFrame = null
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun step(ms: Int) {
    repeat(ms / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Mail(id: Int, archive: () -> Unit) {
    FluidListRow(
      title = "Mail $id",
      subtitle = "Un messaggio della casella",
      onClick = {},
      contextActions = { listOf(FluidContextAction("Archivia", onClick = archive)) },
    )
  }

  // --- 1. Lo scorrimento spegne la luce ---------------------------------------------------------------------------

  @Test fun loScorrimentoSpegneLaLuceDentroFluidGroupedItems() = scrollingTurnsTheLightOff(grouped = true)

  @Test fun loScorrimentoSpegneLaLuceDentroFluidListGroup() = scrollingTurnsTheLightOff(grouped = false)

  /** La scala viva della riga piu' gonfia: 1 a riposo, fino a 1,02 sotto il dito. */
  private fun swell(): Float = compose.runOnIdle {
    host.entries.maxOfOrNull { FluidContextLifts.of(it)?.anchorScale?.invoke() ?: 1f } ?: 1f
  }

  private fun scrollingTurnsTheLightOff(grouped: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val modals = rememberFluidGlassModalHostState()
      host = modals
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          val state = rememberLazyListState()
          list = state
          LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(16.dp)) {
            if (grouped) {
              fluidGroupedItems(count = 40, key = { "mail-$it" }) { id -> Mail(id) {} }
            } else {
              item { FluidListGroup { repeat(40) { id -> Mail(id) {} } } }
            }
          }
        }
      }
    }
    step(160)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(160)
    val pressed = swell()
    assertTrue("sotto il dito la riga si gonfia ($pressed)", pressed > 1.004f)
    // Il dito sale prima che scatti la pressione lunga: la lista prende il gesto e scorre. Il dito resta giu'.
    var y = at.y
    repeat(6) {
      y -= 30f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      step(16)
    }
    assertTrue(
      "la lista deve avere preso il gesto",
      list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0,
    )
    step(480)
    val scrolling = swell()
    val opened = compose.runOnIdle { host.entries.any { it.visible } }
    compose.onRoot().performTouchInput { up() }
    step(640)
    assertFalse("scorrendo non si apre nessun menu", opened)
    assertEquals("con la lista che scorre la riga torna a riposo, col dito ancora giu'", 1f, scrolling, 0.001f)
    assertEquals("e a dito alzato resta a riposo", 1f, swell(), 0.001f)
  }

  // --- 2. Archivia dal menu: niente buco, niente salto ------------------------------------------------------------

  @Test fun archiviaDalMenuColVetroLiquido() = archiveFromTheMenu(liquid = true)

  @Test fun archiviaDalMenuColVetroDiPrima() = archiveFromTheMenu(liquid = false)

  private fun top(text: String): Float = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

  private fun archiveFromTheMenu(liquid: Boolean) {
    if (liquid) {
      FluidGlassDiagnostics.enabled = true
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    }
    mails.clear()
    mails.addAll(0 until 12)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val chrome = rememberFluidChromeController()
      val scrollToTop = remember { FluidScrollToTopBus() }
      val modals = rememberFluidGlassModalHostState()
      host = modals
      val fallback = rememberGlassBackdrop()
      val backdrop = chrome.activeBackdrop.value ?: fallback
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = scrollToTop) {
              Box(Modifier.fillMaxSize().fluidChromePages().fluidGlassModalObscured()) {
                val state = rememberLazyListState()
                list = state
                LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(16.dp)) {
                  fluidGroupedItems(items = mails, key = { "mail-$it" }) { id -> Mail(id) { mails.remove(id) } }
                }
              }
            }
            FluidGlassModalHost(state = modals, backdrop = backdrop, modifier = Modifier.drawWithContent { })
          }
        }
      }
    }
    step(256)

    // Il menu della terza mail, con la pressione lunga; il dito si alza senza muoversi e il menu resta aperto.
    val slot = top("Mail 3")
    val below = top("Mail 4")
    assertTrue("la riga sotto sta sotto ($slot, $below)", below > slot + 20f)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    var waited = 0
    while (compose.onAllNodesWithText("Archivia").fetchSemanticsNodes().isEmpty()) {
      step(16)
      waited += 16
      assertTrue("il menu non si apre", waited < 2_000)
    }
    compose.onRoot().performTouchInput { up() }
    step(1_200)
    assertTrue("il menu e' aperto", compose.runOnIdle { host.entries.any { it.visible } })

    // «Archivia»: l'app toglie la mail dalla lista nel momento della scelta, mentre il menu si chiude.
    val target = compose.onNodeWithText("Archivia").fetchSemanticsNode().boundsInRoot.center
    frames.clear()
    compose.onRoot().performTouchInput {
      down(target)
      up()
    }
    val rises = ArrayList<Float>()
    repeat(100) {
      step(16)
      rises += top("Mail 4")
    }
    assertFalse("la mail e' archiviata", 3 in mails)

    // La riga sotto sale fino al posto della riga tolta, passando per le posizioni di mezzo: l'animazione della lista,
    // non un salto in un fotogramma.
    assertEquals("la riga sotto prende il posto della riga tolta", slot, rises.last(), 1.5f)
    val between = rises.filter { it < below - 1f && it > slot + 1f }.distinct()
    assertTrue("la riga sotto sale con l'animazione della lista: ${rises.take(30)}", between.size >= 3)

    // Il menu si chiude fino in fondo: il suo ultimo fotogramma ha il velo e la finestra spenti.
    val closing = frames.filter { !it.visible }
    assertTrue("il menu deve avere disegnato la sua uscita", closing.isNotEmpty())
    val last = closing.last()
    assertTrue(
      "il layer del menu non deve sparire a meta' uscita: ultimo fotogramma col velo a ${last.fade} e la finestra a " +
        "${last.window} (${closing.size} fotogrammi di uscita)",
      last.fade <= 0.02f && last.window <= 0.02f,
    )
    compose.runOnIdle {
      assertFalse("niente resta in scena", host.isOnScreen)
      assertTrue("la voce della riga tolta se n'e' andata dall'host", host.entries.none { it.retiring })
    }
  }
}
