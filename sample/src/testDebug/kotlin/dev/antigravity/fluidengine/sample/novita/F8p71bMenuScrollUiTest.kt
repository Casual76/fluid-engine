package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.71b (M-98, Pampa Mail): il menu dell'avatar col testo al 200% nel menu vero dell'host dei modali.
 * - La frase di Mail senza Store («…Tap to install it») va a capo intera: prima si fermava a tre righe, «Tocca per i…».
 * - Un menu piu' alto della finestra non esce piu' dallo schermo: il pannello sta fra i margini e scorre, con TalkBack e
 *   col dito dell'ancora tenuto vicino al bordo; una volta raggiunte, le ultime voci si scelgono al tocco.
 *
 * Il testo che va a capo si vede in Robolectric perche' la prova disegna davvero (`@GraphicsMode(NATIVE)`): senza, il
 * testo non ha misure vere e una frase lunga «sta» su una riga. Usa solo l'API che c'era gia', cosi' gira anche sulla base.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p71bMenuScrollUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /**
   * La frase di Mail senza Store (F3.4b2: «With Pampa Store, share theme, glass and icon. Tap to install it», che al 200%
   * finiva con «Tocca per i…»), allungata: sul telefono finto da 360 dp quella vera sta in tre righe, e la prova deve
   * vedere una voce che ne chiede di piu'.
   */
  private val mailNoStore = "With Pampa Store, share theme, glass and icon with every Pampa app on this phone. Tap to install it"
  private val mailboxes = List(12) { "Mailbox ${it + 1} of Alessio Pampaloni" }
  private var picked: String? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun setMenu(actions: List<FluidContextAction>) {
    compose.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
        FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              Box(
                Modifier
                  .align(Alignment.TopCenter)
                  .padding(vertical = 24.dp)
                  .size(64.dp)
                  .fluidContextMenu(actions = { actions })
                  .testTag("avatar"),
              )
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Il tenuto premuto sull'avatar: il menu si apre e il dito resta giu', passato al menu. */
  private fun pressAndOpen() {
    compose.onNodeWithTag("avatar").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
  }

  private fun openMenu(actions: List<FluidContextAction>) {
    setMenu(actions)
    pressAndOpen()
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    settle()
  }

  private fun settle(ms: Long = 1_500) {
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(ms)
    compose.waitForIdle()
  }

  private fun longMenu() = listOf(
    FluidContextAction("Pampa Account", subtitle = mailNoStore, leading = FluidContextLeading.Icon(FluidIcons.Person)) {},
  ) + mailboxes.mapIndexed { i, name -> FluidContextAction(name, startsSection = i == 0) { picked = name } }

  private fun node(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().single()

  /** La parte della voce che si vede nella finestra (vuota se e' fuori dal pannello o dallo schermo). */
  private fun seen(text: String): Rect = node(text).boundsInWindow

  private fun layout(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    node(text).config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  private fun windowHeight(): Float = compose.activity.window.decorView.height.toFloat()

  @Test
  fun `al 200 per cento la frase di Mail va a capo intera, oltre le tre righe`() {
    openMenu(
      listOf(
        FluidContextAction("Pampa Account", subtitle = mailNoStore, leading = FluidContextLeading.Icon(FluidIcons.Person)) {},
        FluidContextAction("Settings", startsSection = true) {},
      ),
    )
    val l = layout(mailNoStore)
    val i = l.layoutInput
    val about = "righe ${l.lineCount}/${i.maxLines}, vincoli ${i.constraints}, misura ${l.size}, fontScale ${i.density.fontScale}"
    assertTrue("la frase ha bisogno di piu' di tre righe: $about", l.lineCount > 3)
    assertFalse("la frase non ci sta nelle sue righe: $about", l.multiParagraph.didExceedMaxLines)
    assertFalse("la frase esce dalla riga: $about", l.didOverflowHeight)
    assertFalse("la frase finisce coi puntini: $about", l.isLineEllipsized(l.lineCount - 1))
  }

  @Test
  fun `un menu piu' alto della finestra sta fra i margini e TalkBack lo scorre fino all'ultima voce, che si sceglie`() {
    openMenu(longMenu())
    val density = compose.density.density
    val last = mailboxes.last()
    val panel = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInWindow
    assertTrue("il pannello (${panel.bottom}) esce dalla finestra (${windowHeight()})", panel.bottom <= windowHeight() - 15f * density)
    assertTrue("il pannello parte dal margine: ${panel.top}", panel.top >= 15f * density)
    assertEquals("l'ultima voce all'inizio non si vede", 0f, seen(last).height, 0.5f)

    compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    settle(300)
    val shown = seen(last)
    assertTrue("dopo lo scorrimento l'ultima voce si vede: $shown", shown.height > 20f * density)
    assertTrue("e sta nel pannello: $shown dentro $panel", shown.bottom <= panel.bottom + 1f && shown.top >= panel.top - 1f)
    assertEquals("la prima voce ora e' sopra il bordo", 0f, seen("Pampa Account").height, 0.5f)

    compose.onNode(hasText(last) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(last, picked)
  }

  @Test
  fun `il dito passato dall'ancora scorre fino in fondo e il rilascio lascia aperto il menu`() {
    setMenu(longMenu())
    val avatar = compose.onNodeWithTag("avatar").fetchSemanticsNode().boundsInWindow
    pressAndOpen()
    settle(600)
    val density = compose.density.density
    val panel = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInWindow
    assertEquals(0f, seen(mailboxes.last()).height, 0.5f)
    // Il dito che ha aperto il menu scende vicino al bordo basso del pannello e resta li'.
    val target = Offset(avatar.width / 2f, panel.bottom - 12f * density - avatar.top)
    compose.onNodeWithTag("avatar").performTouchInput { moveTo(target) }
    settle(4_000)
    val shown = seen(mailboxes.last())
    assertTrue("tenendo il dito in basso l'ultima voce arriva: $shown", shown.height > 20f * density)
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    settle()
    assertEquals("il rilascio dopo lo scorrimento non sceglie una voce", null, picked)
    compose.onNode(hasText(mailboxes.last()) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(mailboxes.last(), picked)
  }
}
