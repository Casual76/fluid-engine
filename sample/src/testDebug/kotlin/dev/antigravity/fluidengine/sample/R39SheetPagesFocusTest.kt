package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSheetPages
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-74 · La tastiera fisica in un foglio a pagine: il fuoco segue la pagina in cima. Con le due varianti di
 * `fluidGlassModalObscured` sulla pagina sotto, con le animazioni accese e spente.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39SheetPagesFocusTest(private val descendants: Boolean, private val still: Boolean) {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var open by mutableStateOf(false)
  private var alert by mutableStateOf(false)
  private var popover by mutableStateOf(false)
  private var ask: () -> Unit = { alert = true }
  private var confirm: () -> Unit = { alert = false }
  private var asked = 0
  private var pages by mutableStateOf(listOf("una"))
  private val header = FocusRequester()
  private var pushed = 0
  private var input: InputModeManager? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}) {
    BasicText(name, Modifier.testTag(name).size(160.dp, 44.dp).clickable(onClick = onClick))
  }

  private fun show(second: @Composable () -> Unit) {
    compose.setContent {
      val input = LocalInputModeManager.current
      SideEffect { this.input = input }
      FluidTheme(settings = remember { EngineSettings(reducedMotion = still) }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants)) {
              repeat(12) { Stop("pagina$it") }
            }
            FluidGlassModalPortal(
              visible = open, onDismissRequest = { open = false },
              presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Opzioni",
            ) {
              BasicText("testata", Modifier.testTag("testata").size(160.dp, 44.dp).focusRequester(header).clickable {})
              FluidSheetPages(pages, onBack = { pages = pages.dropLast(1) }) { page ->
                Column(Modifier.padding(8.dp)) {
                  if (page == "una") {
                    BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
                    Stop("Avvisa") { ask() }
                    Stop("Avanti") {
                      pushed++
                      pages = listOf("una", "due")
                    }
                  } else {
                    second()
                  }
                }
              }
            }
            if (alert) FluidAlert(
              onDismissRequest = { alert = false }, title = "Eliminare la bozza?",
              actions = listOf(FluidAlertAction("Annulla", { alert = false }), FluidAlertAction("Elimina", { confirm() })),
            )
            FluidGlassModalPortal(visible = popover, onDismissRequest = { popover = false }, paneTitle = "Formato") {
              Stop("Scegli") { confirm() }
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.runOnIdle { open = true }
    compose.waitForIdle()
  }

  private val two: @Composable () -> Unit = {
    Stop("due-a")
    Stop("due-b")
  }

  private fun window() = compose.onAllNodes(isRoot()).onFirst()

  private fun press(key: Key, shift: Boolean = false) {
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    window().performKeyInput { if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key) }
    compose.waitForIdle()
  }

  /** Come si chiama il controllo col fuoco; null per i bersagli senza nome del pannello e della pagina. */
  private fun focused(): String? = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    .firstNotNullOfOrNull { node -> node.config.getOrNull(SemanticsProperties.TestTag) ?: name(node) }

  private fun name(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    ?: node.children.firstNotNullOfOrNull(::name)

  private fun tabs(count: Int, shift: Boolean = false) = List(count) { press(Key.Tab, shift); focused() }

  /** Da tastiera fino ad «Avanti», e Invio. */
  private fun advance() {
    tabs(4)
    assertEquals("Avanti", focused())
    press(Key.Enter)
    assertEquals(listOf("una", "due"), pages)
  }

  @Test fun avantiColTastoInvioPortaNellaPaginaNuova() {
    show(two)
    advance()
    assertEquals("Il primo Tab entra nella pagina nuova", listOf("due-a", "due-b", "testata", "due-a"), tabs(4))
    assertEquals(listOf("testata", "due-b"), tabs(2, shift = true))
    for (key in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)) repeat(2) {
      press(key)
      assertTrue("Le frecce restano fra i tasti che si vedono · ${focused()}", focused() in listOf("testata", "due-a", "due-b"))
    }
    assertEquals("«Avanti» non si preme da nascosto", 1, pushed)
  }

  private fun firstArrow(key: Key, to: String) {
    show(two)
    advance()
    press(key)
    assertEquals(to, focused())
  }

  @Test fun laPrimaFrecciaGiuEntraNellaPaginaNuova() = firstArrow(Key.DirectionDown, "due-a")
  @Test fun laPrimaFrecciaDestraEntraNellaPaginaNuova() = firstArrow(Key.DirectionRight, "due-a")
  @Test fun laPrimaFrecciaSuVaAllaTestata() = firstArrow(Key.DirectionUp, "testata")

  @Test fun invioDopoAvantiNonPremeIlTastoNascosto() {
    show(two)
    advance()
    press(Key.Enter)
    press(Key.Spacebar)
    assertEquals(1, pushed)
  }

  @Test fun tornandoIndietroIlFuocoTornaDoveEra() {
    show(two)
    advance()
    press(Key.Tab)
    assertEquals("due-a", focused())
    press(Key.Escape)
    assertEquals("Esc torna alla pagina di prima", listOf("una"), pages)
    assertTrue(open)
    assertEquals("Avanti", focused())
    assertEquals(listOf("testata", "campo", "Avvisa", "Avanti"), tabs(4))
  }

  @Test fun tornandoIndietroColTastoDellaPaginaIlFuocoTornaDoveEra() {
    show { Stop("Indietro") { pages = listOf("una") } }
    advance()
    press(Key.Tab)
    press(Key.Enter)
    assertEquals(listOf("una"), pages)
    assertEquals("Avanti", focused())
  }

  @Test fun daUnaPaginaSenzaNienteDaToccareSiTorna() {
    show { BasicText("Niente", Modifier.size(160.dp, 44.dp)) }
    advance()
    press(Key.Escape)
    assertEquals(listOf("una"), pages)
    assertTrue(open)
    assertEquals("Avanti", focused())
  }

  @Test fun inUnaPaginaSenzaNienteDaToccareIlTabVaAllaTestata() {
    show { BasicText("Niente", Modifier.size(160.dp, 44.dp)) }
    advance()
    val seen = tabs(3)
    assertTrue("Il Tab resta fra i controlli che si vedono · $seen", seen.all { it == null || it == "testata" } && "testata" in seen)
  }

  @Test fun colDitoIlCursoreLasciaIlCampoNascosto() {
    show(two)
    compose.onNodeWithTag("campo").performTouchInput { click() }.assertIsFocused()
    compose.onNodeWithTag("Avanti").performTouchInput { click() }
    compose.waitForIdle()
    assertEquals("Il campo nascosto non tiene il cursore", null, focused())
    press(Key.Tab)
    assertEquals("due-a", focused())
  }

  /** Col dito nessun campo si riaccende da solo, né andando avanti né tornando. */
  @Test fun colDitoTornandoNessunCampoSiRiaccende() {
    show(two)
    compose.onNodeWithTag("campo").performTouchInput { click() }.assertIsFocused()
    compose.onNodeWithTag("Avanti").performTouchInput { click() }
    compose.waitForIdle()
    compose.runOnIdle { pages = listOf("una") }
    compose.waitForIdle()
    assertEquals(null, focused())
  }

  @Test fun ilCampoAttivatoDallaPaginaNuovaRestaAttivo() {
    show {
      val field = remember { FocusRequester() }
      LaunchedEffect(Unit) { field.requestFocus() }
      Stop("due-a")
      BasicTextField("", {}, Modifier.testTag("cerca").size(200.dp, 48.dp).focusRequester(field), singleLine = true)
    }
    advance()
    assertEquals("cerca", focused())
    press(Key.Escape)
    assertEquals("Avanti", focused())
  }

  /** Lo stesso se la pagina di prima non c'è più: sostituita, non coperta. */
  @Test fun ilCampoDellaPaginaCheNeSostituisceUnAltraRestaAttivo() {
    show {
      val field = remember { FocusRequester() }
      LaunchedEffect(Unit) { field.requestFocus() }
      Stop("due-a")
      BasicTextField("", {}, Modifier.testTag("cerca").size(200.dp, 48.dp).focusRequester(field), singleLine = true)
    }
    advance()
    compose.runOnIdle { pages = listOf("una", "tre") }
    compose.waitForIdle()
    assertEquals("cerca", focused())
  }

  /** Anche fuori dalle pagine: se la pagina nuova porta il fuoco altrove, resta dove l'ha messo lei. */
  @Test fun ilFuocoPortatoFuoriDallaPaginaNuovaResta() {
    show {
      LaunchedEffect(Unit) { header.requestFocus() }
      Stop("due-a")
    }
    advance()
    assertEquals("testata", focused())
  }

  /** Il fuoco fuori dalle pagine, in una parte del foglio che resta in vista, non si tocca. */
  @Test fun ilFuocoNellaTestataNonSiMuove() {
    show(two)
    press(Key.Tab)
    assertEquals("testata", focused())
    compose.runOnIdle { pages = listOf("una", "due") }
    compose.waitForIdle()
    assertEquals("testata", focused())
    compose.runOnIdle { pages = listOf("una") }
    compose.waitForIdle()
    assertEquals("testata", focused())
  }

  @Test fun dopoUnAvvisoIlFuocoTornaAlTastoDellaPagina() {
    show(two)
    tabs(3)
    assertEquals("Avvisa", focused())
    press(Key.Enter)
    assertTrue(alert)
    press(Key.Escape)
    assertFalse(alert)
    assertEquals("Avvisa", focused())
  }

  /** Il tasto col fuoco apre un avviso o un popover; la conferma lo chiude e porta la pila a [to], in [order]. */
  private fun confirmChangesPage(byPopover: Boolean, to: List<String>, order: ConfirmOrder) {
    ask = {
      asked++
      if (byPopover) popover = true else alert = true
    }
    val close = {
      alert = false
      popover = false
    }
    confirm = {
      when (order) {
        ConfirmOrder.Together -> {
          close()
          pages = to
        }
        ConfirmOrder.PageFirst -> pages = to
        ConfirmOrder.CloseFirst -> close()
      }
    }
    press(Key.Enter)
    if (byPopover) assertEquals("Scegli", focused()) else assertEquals(listOf("Annulla", "Elimina"), listOf(focused()) + tabs(1))
    // La pagina che se ne va si vede ancora per tutta la corsa: nemmeno allora il fuoco può tornarci.
    compose.mainClock.autoAdvance = false
    window().performKeyInput { pressKey(Key.Enter) }
    compose.mainClock.advanceTimeByFrame()
    compose.runOnIdle { if (order == ConfirmOrder.PageFirst) close() else if (order == ConfirmOrder.CloseFirst) pages = to }
    val covered = if (to.size > 1) "Avvisa" else "Togli"
    repeat(6) {
      compose.mainClock.advanceTimeByFrame()
      compose.waitForIdle()
      if (it > 2) assertFalse("Fotogramma $it: il fuoco è sul tasto che non c'è più", focused() == covered)
    }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(to, pages)
    assertFalse("Il fuoco è sul tasto coperto", focused() == covered)
    val shown = if (to.size > 1) listOf("testata", "due-a", "due-b") else listOf("testata", "campo", "Avvisa", "Avanti")
    if (to.size > 1) {
      press(Key.Enter)
      assertEquals("Invio non ripreme il tasto coperto", 1, asked)
    }
    val seen = tabs(shown.size)
    assertEquals("Il Tab gira fra i comandi che si vedono", shown.toSet(), seen.toSet())
  }

  private fun forward(byPopover: Boolean, order: ConfirmOrder) {
    show(two)
    tabs(3)
    assertEquals("Avvisa", focused())
    confirmChangesPage(byPopover, listOf("una", "due"), order)
  }

  private fun backward(byPopover: Boolean, order: ConfirmOrder) {
    show { Stop("Togli") { ask() } }
    advance()
    press(Key.Tab)
    assertEquals("Togli", focused())
    confirmChangesPage(byPopover, listOf("una"), order)
  }

  @Test fun unAvvisoCheMandaAvantiNonRidaIlFuocoAllaPaginaCoperta() = forward(byPopover = false, ConfirmOrder.Together)
  @Test fun unPopoverCheMandaAvantiNonRidaIlFuocoAllaPaginaCoperta() = forward(byPopover = true, ConfirmOrder.Together)
  @Test fun unAvvisoChiusoDopoIlCambioDiPagina() = forward(byPopover = false, ConfirmOrder.PageFirst)
  @Test fun unPopoverChiusoDopoIlCambioDiPagina() = forward(byPopover = true, ConfirmOrder.PageFirst)
  @Test fun unAvvisoChiusoPrimaDelCambioDiPagina() = forward(byPopover = false, ConfirmOrder.CloseFirst)
  @Test fun unPopoverChiusoPrimaDelCambioDiPagina() = forward(byPopover = true, ConfirmOrder.CloseFirst)
  @Test fun unAvvisoCheTornaIndietroNonRidaIlFuocoAllaPaginaCheEsce() = backward(byPopover = false, ConfirmOrder.Together)
  @Test fun unPopoverCheTornaIndietroNonRidaIlFuocoAllaPaginaCheEsce() = backward(byPopover = true, ConfirmOrder.Together)
  @Test fun unAvvisoChiusoDopoIlRitorno() = backward(byPopover = false, ConfirmOrder.PageFirst)
  @Test fun unPopoverChiusoDopoIlRitorno() = backward(byPopover = true, ConfirmOrder.PageFirst)

  @Test fun confermatoElimina_IlFuocoTornaAdAvanti() {
    show { Stop("Togli") { ask() } }
    advance()
    press(Key.Tab)
    assertEquals("Togli", focused())
    confirm = {
      alert = false
      pages = listOf("una")
    }
    press(Key.Enter)
    assertTrue(alert)
    assertEquals("Annulla", focused())
    press(Key.Tab)
    assertEquals("Elimina", focused())
    press(Key.Enter)
    assertFalse(alert)
    assertEquals(listOf("una"), pages)
    assertEquals("Avanti", focused())
  }

  @Test fun confermatoAvanti_IlPrimoTabEntraNellaPaginaNuova() {
    show(two)
    tabs(3)
    assertEquals("Avvisa", focused())
    confirm = {
      alert = false
      pages = listOf("una", "due")
    }
    press(Key.Enter)
    assertTrue(alert)
    assertEquals("Annulla", focused())
    press(Key.Tab)
    assertEquals("Elimina", focused())
    press(Key.Enter)
    assertFalse(alert)
    assertEquals(listOf("una", "due"), pages)
    press(Key.Tab)
    assertEquals("due-a", focused())
  }

  private enum class ConfirmOrder { Together, PageFirst, CloseFirst }

  /** Mentre la pagina nuova entra, quella di prima si vede ancora: il Tab non ci deve tornare. */
  @Test fun durantelAnimazioneIlTabNonTornaNellaPaginaCoperta() {
    show(two)
    tabs(4)
    assertEquals("Avanti", focused())
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    compose.mainClock.autoAdvance = false
    window().performKeyInput { pressKey(Key.Enter) }
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    val seen = List(6) {
      window().performKeyInput { pressKey(Key.Tab) }
      compose.mainClock.advanceTimeByFrame()
      focused()
    }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertFalse("Il Tab è tornato nella pagina coperta · $seen", seen.any { it in listOf("campo", "Avvisa", "Avanti") })
    assertTrue("Il Tab è nella pagina nuova · $seen", "due-a" in seen)
  }

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}, fermo {1}")
    fun variants() = listOf(false, true).flatMap { a -> listOf(false, true).map { b -> arrayOf<Any>(a, b) } }
  }
}
