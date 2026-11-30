@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerProbe
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidMenuProbeFrame
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreVert
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
 * M6 · I tempi dei menu, nel layer vero dei menu ([FluidMenuLayerProbe]): la barra di una schermata col tasto «Altro» (il
 * trabocco, un menu contestuale aperto dal tasto), un tasto della pagina che apre il suo menu al tocco, il gruppo della
 * barra in basso e una riga col contestuale. Il 28/11 il tasto era fermo a ~400 ms, il gruppo, «Altro» e il contestuale a
 * ~867: le scelte di Alessio sono il tasto, il gruppo e «Altro» a ~550 ms, il contestuale a ~700.
 *
 * Si misura l'orologio della nascita (in ms veri dal suo primo fotogramma) e il fotogramma in cui il vetro e' fermo, a
 * fotogrammi di 16 ms. Il vetro liquido non si disegna (il backend Skia di Robolectric non lo rende): si leggono i numeri.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class TempiDeiMenuLayerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var diagnosticsWere = false
  private val frames = ArrayList<FluidMenuProbeFrame>()

  @Before fun start() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidMenuLayerProbe.onFrame = { frames += it }
  }

  @After fun stop() {
    FluidMenuLayerProbe.onFrame = null
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun step(ms: Int) {
    compose.mainClock.advanceTimeBy(ms.toLong())
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms.toLong()))
    compose.waitForIdle()
  }

  private fun advance(ms: Int) = repeat(ms / 16) { step(16) }

  private fun page() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val chrome = rememberFluidChromeController()
      val host = rememberFluidGlassModalHostState()
      val fallback = rememberGlassBackdrop()
      val backdrop = chrome.activeBackdrop.value ?: fallback
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = remember { FluidScrollToTopBus() }) {
              Box(Modifier.fillMaxSize().fluidChromePages().fluidGlassModalObscured()) { MenusPage() }
            }
            FluidGlassModalHost(state = host, backdrop = backdrop, modifier = Modifier.drawWithContent { })
          }
        }
      }
    }
    advance(256)
  }

  private fun waitForMenu(label: String) {
    var waited = 0
    while (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()) {
      advance(16)
      waited += 16
      assertTrue("il menu non si apre", waited < 2_000)
    }
  }

  /** La nascita misurata: l'orologio alla fine, i ms dal primo fotogramma al vetro fermo e al pieno. */
  private class Birth(val name: String, val end: Float, val still: Double, val full: Double, val born: Boolean) {
    fun row() = "$name: orologio alla fine %.1f ms, fermo a %.0f ms, pieno a %.0f ms, nascita accesa %s".format(end, still, full, born)
  }

  private fun measure(name: String, contextual: Boolean): Birth {
    advance(1_400)
    val open = frames.filter { it.visible && !it.closing }
    assertTrue("$name: nessun fotogramma del menu", open.isNotEmpty())
    // Il viaggio tiene 10 000 ms come «nascita finita» prima di partire: non e' un orologio che corre.
    fun clock(f: FluidMenuProbeFrame): Float? =
      (if (contextual) f.birthMillis else f.journeyBirth.takeIf { f.born })?.takeIf { it < 5_000f }
    fun running(f: FluidMenuProbeFrame) = f.progressRunning || (!contextual && f.birthRunning)
    // Il primo fotogramma che si muove: l'orologio vale i ms dal fotogramma in cui la nascita e' partita.
    val moving = open.first { (clock(it) ?: 0f) > 0f }
    val t0 = moving.nanos - ((clock(moving) ?: 0f) * 1_000_000f).toLong()
    val still = open.first { it.nanos > moving.nanos && !running(it) && it.progress >= 0.999f }
    val full = open.first { it.progress >= 0.99f }
    val birth = Birth(
      name, clock(still) ?: Float.NaN, (still.nanos - t0) / 1e6, (full.nanos - t0) / 1e6,
      born = open.any { clock(it) != null },
    )
    println("TEMPI-LAYER ${birth.row()}")
    return birth
  }

  /**
   * M6b · Quando il menu e' fermo **del tutto** a vista, in ms dal primo fotogramma della nascita: il vetro disegnato entro
   * 0,25 px dalla posa e le voci entro un centesimo di pixel. Sul Tab S9 (M6) il gruppo e «Altro» lo erano a
   * ~650–690 ms, il contestuale a ~760–775, con l'orologio finito a 550 e 700; e quando la goccia si posava le voci saltavano di
   * una frazione di pixel. [lastItemsStep]: l'ultimo spostamento delle voci fra due fotogrammi, in px; [itemsStepBefore] quello
   * prima: le voci arrivano col vetro senza salto se l'ultimo non e' piu' grande (o e' sotto 0,02 px).
   */
  private class Rest(
    val name: String,
    val quiet: Double,
    val lastItemsStep: Float,
    val lastItemsAt: Double,
    val itemsStepBefore: Float,
  ) {
    val noJump: Boolean get() = lastItemsStep <= maxOf(0.02f, itemsStepBefore + 0.005f)
    fun row() = "$name: fermo del tutto a %.0f ms, ultimo passo delle voci %.3f px a %.0f ms (prima %.3f px)".format(
      quiet, lastItemsStep, lastItemsAt, itemsStepBefore,
    )
  }

  private fun measureRest(name: String, contextual: Boolean): Rest {
    advance(1_400)
    val open = frames.filter { it.visible && !it.closing }
    fun clock(f: FluidMenuProbeFrame): Float? =
      (if (contextual) f.birthMillis else f.journeyBirth.takeIf { f.born })?.takeIf { it < 5_000f }
    val moving = open.first { (clock(it) ?: 0f) > 0f }
    val t0 = moving.nanos - ((clock(moving) ?: 0f) * 1_000_000f).toLong()
    val after = open.filter { it.nanos >= moving.nanos }
    val end = after.last()
    fun away(a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect) = maxOf(
      maxOf(kotlin.math.abs(a.left - b.left), kotlin.math.abs(a.top - b.top)),
      maxOf(kotlin.math.abs(a.right - b.right), kotlin.math.abs(a.bottom - b.bottom)),
    )
    // Fermo a vista: il vetro disegnato entro 0,25 px dalla posa (quanto la goccia si dice posata) e le voci entro un
    // centesimo di pixel. La goccia che si dichiara posata (`liquidQuiet`, la lente in moto spenta del tutto) si stampa a parte.
    val lastMoving = after.indexOfLast { away(it.drawn, end.drawn) > 0.25f || away(it.items, end.items) > 0.01f }
    val quiet = after.getOrNull(lastMoving + 1) ?: end
    val lastLoud = after.indexOfLast { !it.liquidQuiet }
    val settled = after.getOrNull(lastLoud + 1) ?: end
    println("TEMPI-LAYER M6B $name: la goccia si dichiara posata a %.0f ms".format((settled.nanos - t0) / 1e6))
    val steps = after.zipWithNext { a, b -> b to away(a.items, b.items) }.filter { it.second > 0f }
    val step = steps.lastOrNull()
    val rest = Rest(
      name, (quiet.nanos - t0) / 1e6, step?.second ?: 0f, step?.let { (it.first.nanos - t0) / 1e6 } ?: 0.0,
      steps.getOrNull(steps.size - 2)?.second ?: 0f,
    )
    println("TEMPI-LAYER M6B ${rest.row()}; gli ultimi passi delle voci " +
      steps.takeLast(6).joinToString { "%.3f px a %.0f ms".format(it.second, (it.first.nanos - t0) / 1e6) })
    return rest
  }

  @Test fun `il gruppo e' fermo del tutto entro 550 ms`() {
    page()
    val at = compose.onNodeWithContentDescription("Menu del gruppo").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    waitForMenu("Condividi")
    val r = measureRest("gruppo", contextual = false)
    assertTrue("gruppo: ${r.row()}", r.quiet <= 550.0 + 20.0)
    assertTrue("gruppo: le voci saltano alla posa, ${r.row()}", r.noJump)
  }

  @Test fun `Altro della barra e' fermo del tutto entro 550 ms`() {
    page()
    compose.onNodeWithContentDescription("Altro della barra").performTouchInput { click() }
    waitForMenu("Rinomina")
    val r = measureRest("altro", contextual = true)
    assertTrue("altro: ${r.row()}", r.quiet <= 550.0 + 20.0)
    assertTrue("altro: le voci saltano alla posa, ${r.row()}", r.noJump)
  }

  @Test fun `il menu del tasto non fa saltare le voci alla posa`() {
    // «Ordina», la stella e i tre puntini sul Tab S9: le voci si spostavano tutte insieme a ~600–650 ms, a vetro fermo.
    page()
    compose.onNodeWithTag("m6-tasto").performScrollTo()
    advance(160)
    compose.onNodeWithTag("m6-tasto").performTouchInput { click() }
    waitForMenu("Condividi")
    val r = measureRest("tasto", contextual = false)
    assertTrue("tasto: le voci saltano alla posa, ${r.row()}", r.noJump)
  }

  @Test fun `il contestuale e' fermo del tutto entro 700 ms`() {
    page()
    compose.onNodeWithTag("m6-riga").performScrollTo()
    advance(160)
    val at = compose.onNodeWithTag("m6-riga").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    waitForMenu("Condividi")
    val r = measureRest("contestuale", contextual = true)
    assertTrue("contestuale: ${r.row()}", r.quiet <= 700.0 + 20.0)
    assertTrue("contestuale: le voci saltano alla posa, ${r.row()}", r.noJump)
  }

  @Test fun `il menu del tasto e' fermo a 550 ms`() {
    page()
    compose.onNodeWithTag("m6-tasto").performScrollTo()
    advance(160)
    compose.onNodeWithTag("m6-tasto").performTouchInput { click() }
    waitForMenu("Condividi")
    val b = measure("tasto", contextual = false)
    assertTrue("tasto: nascita di Apple", b.born)
    assertEquals("tasto: orologio alla fine", 550f, b.end, 1f)
    assertEquals("tasto: fermo", 550.0, b.still, 20.0)
  }

  @Test fun `il menu del gruppo e' fermo col tasto`() {
    page()
    val at = compose.onNodeWithContentDescription("Menu del gruppo").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    waitForMenu("Condividi")
    val b = measure("gruppo", contextual = false)
    assertTrue("gruppo: nascita di Apple", b.born)
    assertEquals("gruppo: orologio alla fine", 550f, b.end, 1f)
    assertEquals("gruppo: fermo", 550.0, b.still, 20.0)
  }

  @Test fun `Altro della barra e' fermo col tasto`() {
    page()
    compose.onNodeWithContentDescription("Altro della barra").performTouchInput { click() }
    waitForMenu("Rinomina")
    val b = measure("altro", contextual = true)
    assertNotNull("altro: la nascita del contestuale", frames.firstOrNull { it.birthMillis != null })
    assertEquals("altro: orologio alla fine", 550f, b.end, 1f)
    assertEquals("altro: fermo", 550.0, b.still, 20.0)
  }

  @Test fun `il contestuale e' fermo a 700 ms`() {
    page()
    compose.onNodeWithTag("m6-riga").performScrollTo()
    advance(160)
    val at = compose.onNodeWithTag("m6-riga").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    waitForMenu("Condividi")
    val b = measure("contestuale", contextual = true)
    assertNotNull("contestuale: la nascita del contestuale", frames.firstOrNull { it.birthMillis != null })
    assertEquals("contestuale: orologio alla fine", 700f, b.end, 1f)
    assertEquals("contestuale: fermo", 700.0, b.still, 20.0)
  }
}

private fun actions(): List<FluidContextAction> = listOf(
  FluidContextAction(label = "Condividi", icon = FluidIcons.Share) {},
  FluidContextAction(label = "Aggiungi ai preferiti", icon = FluidIcons.Filled.Star) {},
  FluidContextAction(label = "Elimina", icon = FluidIcons.Delete, destructive = true, startsSection = true) {},
)

/**
 * I quattro menu: «Altro» della barra in alto (il trabocco, con due azioni sempre lì), il gruppo in basso col tasto del suo
 * menu, un tasto della pagina che apre il suo menu al tocco, una riga col contestuale.
 */
@Composable
private fun MenusPage() {
  FluidScreen(
    title = "Tempi dei menu",
    onBack = {},
    toolbar = {
      group("foto", placement = FluidToolbarPlacement.BottomBar) {
        button("condividi-foto", FluidIcons.Share, "Condividi foto", onClick = {})
        button("preferiti-foto", FluidIcons.Filled.Star, "Preferiti foto", onClick = {})
        action("menu-foto", FluidIcons.MoreVert, "Menu del gruppo", menu = { actions() })
      }
      overflow(label = "Altro della barra") {
        button("rinomina", FluidIcons.Edit, "Rinomina", onClick = {})
        button("elimina", FluidIcons.Delete, "Elimina", onClick = {})
      }
    },
  ) {
    item { Text("M6 · i tempi dei menu") }
    item {
      Box(Modifier.fillMaxWidth().height(72.dp)) {
        FluidBarAction(
          icon = FluidIcons.MoreVert,
          contentDescription = "Tasto",
          onClick = {},
          actions = { actions() },
          opensOn = FluidMenuOpensOn.Tap,
          modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).testTag("m6-tasto"),
        )
      }
    }
    item {
      FluidListGroup {
        FluidListRow(
          title = "Nota della riunione",
          subtitle = "Tieni premuto",
          onClick = {},
          contextActions = { actions() },
          modifier = Modifier.testTag("m6-riga"),
        )
      }
    }
    items(12) { i -> Text("Riga di pagina ${i + 1}", modifier = Modifier.fillMaxWidth().height(48.dp)) }
  }
}
