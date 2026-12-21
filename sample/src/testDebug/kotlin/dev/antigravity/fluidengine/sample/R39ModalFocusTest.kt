package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il fuoco nei modali, con tutte e due le varianti di `fluidGlassModalObscured` sulla pagina sotto. */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39ModalFocusTest(private val descendants: Boolean) {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val open = mutableStateOf(false)
  private val alert = mutableStateOf(false)
  private val popover = mutableStateOf(false)
  private val hosted = mutableStateOf(true)
  private val page = FocusRequester()
  private var escapePassed = false
  private var input: InputModeManager? = null
  private var manager: FocusManager? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** La finestra dell'app, che riceve i tasti: col cursore in un campo ce n'è un'altra, la sua maniglia. */
  private fun window() = compose.onAllNodes(isRoot()).onFirst()

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}) {
    BasicText(name, Modifier.testTag(name).size(160.dp, 44.dp).clickable(onClick = onClick))
  }

  private fun show(
    presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Sheet,
    keyboard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
  ) {
    compose.setContent {
      val input = LocalInputModeManager.current
      val manager = LocalFocusManager.current
      SideEffect {
        this.input = input
        this.manager = manager
      }
      if (keyboard) SideEffect { input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().onKeyEvent {
            if (it.key == Key.Escape) escapePassed = true
            false
          }) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants)) {
              if (keyboard) repeat(12) { Stop("pagina$it") }
              else {
                BasicTextField("", {}, Modifier.testTag("pagina").size(200.dp, 48.dp).focusRequester(page), singleLine = true)
                BasicTextField("", {}, Modifier.testTag("pagina-due").size(200.dp, 48.dp), singleLine = true)
              }
            }
            FluidGlassModalPortal(
              visible = open.value, onDismissRequest = { open.value = false },
              presentation = presentation, paneTitle = "Scelta", content = content,
            )
            if (alert.value) FluidAlert(
              onDismissRequest = { alert.value = false }, title = "Eliminare la bozza?",
              actions = listOf(FluidAlertAction("Annulla", { alert.value = false }), FluidAlertAction("Elimina", { alert.value = false })),
            )
            FluidGlassModalPortal(visible = popover.value, onDismissRequest = { popover.value = false }, paneTitle = "Allega") {
              Stop("Foto")
            }
            if (hosted.value) FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.runOnIdle { open.value = true }
    compose.waitForIdle()
  }

  private fun tap(tag: String) = compose.onNodeWithTag(tag).performTouchInput { click() }

  private fun clearFocus(presentation: FluidGlassModalPresentation) {
    show(presentation) {
      val manager = LocalFocusManager.current
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      Stop("Fine") { manager.clearFocus() }
    }
    tap("campo").assertIsFocused()
    tap("Fine")
    compose.onNodeWithTag("campo").assertIsNotFocused()
  }

  @Test fun fineNelFoglio() = clearFocus(FluidGlassModalPresentation.Sheet)
  @Test fun fineNellaPaginaIntera() = clearFocus(FluidGlassModalPresentation.FullScreen)
  @Test fun fineNelPopoverModale() = clearFocus(FluidGlassModalPresentation.Popover)

  @Test fun cercaLasciaIlCampoDelFoglio() {
    show { FluidSearchField("Posta", {}, autoFocus = false) }
    val field = compose.onNode(hasSetTextAction() and !hasTestTag("pagina") and !hasTestTag("pagina-due"))
    field.performTouchInput { click() }.assertIsFocused()
    field.performImeAction()
    field.assertIsNotFocused()
  }

  private fun rispondi(presentation: FluidGlassModalPresentation, clearFirst: Boolean = false) {
    show(presentation) {
      val manager = LocalFocusManager.current
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      Stop("Rispondi") {
        open.value = false
        if (clearFirst) manager.clearFocus()
        page.requestFocus()
      }
    }
    tap("campo").assertIsFocused()
    tap("Rispondi")
    compose.waitForIdle()
    assertFalse(open.value)
    compose.onNodeWithTag("pagina").assertIsFocused()
  }

  @Test fun rispondiDalFoglio() = rispondi(FluidGlassModalPresentation.Sheet)
  @Test fun rispondiDallaPaginaIntera() = rispondi(FluidGlassModalPresentation.FullScreen)
  @Test fun rispondiDalPopover() = rispondi(FluidGlassModalPresentation.Popover)
  @Test fun rispondiDopoAverToltoIlCursore() = rispondi(FluidGlassModalPresentation.Sheet, clearFirst = true)

  /** Il dito e poi la tastiera fisica, come su un tablet. */
  private fun press(key: Key, shift: Boolean = false) {
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    window().performKeyInput { if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key) }
    compose.waitForIdle()
  }

  /** Come si chiama il controllo col fuoco; null per il bersaglio da 1 dp del pannello, o se il fuoco non c'è. */
  private fun focused(): String? = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    .firstNotNullOfOrNull { node ->
      node.config.getOrNull(SemanticsProperties.TestTag) ?: name(node) ?: "senza nome ${node.boundsInRoot}".takeIf { node.size.width > 2 }
    }

  private fun name(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
    ?: node.children.firstNotNullOfOrNull(::name)

  private fun fineColDito(presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Sheet) {
    clearFocus(presentation)
    assertEquals("Nessun controllo ha il cursore dopo «Fine»", null, focused())
  }

  private fun fineETab(presentation: FluidGlassModalPresentation, vararg stops: String) {
    fineColDito(presentation)
    val seen = List(6) { press(Key.Tab); focused() }
    assertEquals("Il Tab resta nel pannello", List(6) { stops[it % stops.size] }, seen)
  }

  @Test fun dopoFineIlTabRestaNelFoglio() = fineETab(FluidGlassModalPresentation.Sheet, "campo", "Fine")
  @Test fun dopoFineIlTabRestaNellaPaginaIntera() = fineETab(FluidGlassModalPresentation.FullScreen, "Chiudi", "campo", "Fine")
  @Test fun dopoFineIlTabRestaNelPopover() = fineETab(FluidGlassModalPresentation.Popover, "campo", "Fine")

  @Test fun dopoFineMaiuscTabVaAllUltimoElementoDelFoglio() {
    fineColDito()
    press(Key.Tab, shift = true)
    assertEquals("Fine", focused())
  }

  @Test fun dopoFineLeFrecceRestanoNelFoglio() {
    fineColDito()
    for (key in listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionUp, Key.DirectionLeft)) {
      press(key)
      assertNotEquals("pagina", focused())
    }
  }

  @Test fun dopoFineEscChiudeIlFoglio() {
    fineColDito()
    press(Key.Escape)
    assertFalse("Esc deve arrivare al foglio", open.value)
    assertFalse("Esc non deve passare oltre", escapePassed)
  }

  @Test fun escUsatoDalCampoNonChiudeAncheIlFoglio() {
    var text by mutableStateOf("Posta")
    show {
      BasicTextField(text, { text = it }, Modifier.testTag("campo").size(200.dp, 48.dp).onKeyEvent {
        val mine = it.key == Key.Escape && it.type == KeyEventType.KeyDown && text.isNotEmpty()
        if (mine) text = ""
        mine
      })
    }
    tap("campo").assertIsFocused()
    press(Key.Escape)
    assertEquals("", text)
    assertTrue("Il primo Esc svuota il campo e basta", open.value)
    press(Key.Escape)
    assertFalse("Il secondo chiude il foglio", open.value)
  }

  /** Il campo usa prima il rilascio e poi la pressione: il foglio non deve unire le due metà di due Esc diversi. */
  @Test fun dueMetaDiEscDiverseNonChiudonoIlFoglio() {
    var presses = 0
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp).onKeyEvent {
        if (it.key != Key.Escape) return@onKeyEvent false
        if (it.type == KeyEventType.KeyDown) presses++
        if (it.type == KeyEventType.KeyDown) presses == 2 else presses == 1
      })
    }
    tap("campo").assertIsFocused()
    repeat(2) {
      press(Key.Escape)
      assertTrue("Esc ${it + 1} è del campo", open.value)
    }
    press(Key.Escape)
    assertFalse("Il terzo è tutto del foglio", open.value)
  }

  /** Un avviso sopra il foglio, aperto col dito: il fuoco è ancora nel campo del foglio quando si prende la tastiera. */
  @Test fun conUnAvvisoSopraIlFoglioIlTabGiraNellAvviso() {
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      Stop("Apri") { alert.value = true }
    }
    tap("campo").assertIsFocused()
    tap("Apri")
    compose.waitForIdle()
    val forward = List(5) { press(Key.Tab); focused() }
    assertEquals(listOf("Annulla", "Elimina", "Annulla", "Elimina", "Annulla"), forward)
    val backward = List(3) { press(Key.Tab, shift = true); focused() }
    assertEquals(listOf("Elimina", "Annulla", "Elimina"), backward)
    for (key in listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionUp, Key.DirectionLeft)) repeat(2) {
      press(key)
      assertTrue("Le frecce restano nell'avviso · ${focused()}", focused() in listOf("Annulla", "Elimina"))
    }
    press(Key.Escape)
    assertFalse("Esc chiude l'avviso", alert.value)
    assertTrue("Il foglio resta", open.value)
    press(Key.Tab)
    assertTrue("Il Tab è di nuovo nel foglio · ${focused()}", focused() in listOf("campo", "Apri"))
  }

  @Test fun conUnAvvisoApertoDaTastieraIlFuocoTornaAlTastoDelFoglio() {
    show(keyboard = true) {
      Stop("uno")
      Stop("Apri") { alert.value = true }
    }
    press(Key.Tab)
    assertEquals("Apri", focused())
    press(Key.Enter)
    assertTrue(alert.value)
    assertEquals("Annulla", focused())
    val seen = List(3) { press(Key.Tab); focused() }
    assertEquals(listOf("Elimina", "Annulla", "Elimina"), seen)
    press(Key.Escape)
    assertFalse(alert.value)
    assertEquals("Apri", focused())
  }

  /** Un avviso sopra la pagina, senza foglio: stessa regola. */
  @Test fun conUnAvvisoSopraLaPaginaIlTabGiraNellAvviso() {
    show { BasicText("Niente") }
    compose.runOnIdle { open.value = false }
    compose.waitForIdle()
    tap("pagina").assertIsFocused()
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    val seen = List(6) { press(Key.Tab); focused() }
    // La pagina con la firma di sempre non sa niente del fuoco: il primo Tab può ancora uscire da lei, gli altri no.
    if (descendants) assertFalse("Il Tab non resta nella pagina · $seen", "pagina" in seen)
    assertFalse("Il Tab non torna nella pagina · $seen", "pagina" in seen.drop(1))
    assertTrue("Il Tab arriva all'avviso · $seen", seen.containsAll(listOf("Annulla", "Elimina")))
  }

  /** Chiuso col dito un popover sopra il foglio, la tastiera riparte dal foglio e non dalla pagina. */
  @Test fun chiusoColDitoUnPopoverSopraIlFoglioIlTabRestaNelFoglio() {
    show {
      Stop("uno")
      Stop("Allega") { popover.value = true }
    }
    tap("Allega")
    compose.waitForIdle()
    assertTrue(popover.value)
    compose.runOnIdle { popover.value = false }
    compose.waitForIdle()
    val seen = List(4) { press(Key.Tab); focused() }
    assertEquals(listOf("uno", "Allega", "uno", "Allega"), seen)
  }

  /**
   * Un tasto consegnato alla finestra come fa il sistema (`ViewRootImpl`), senza passare prima alla tastiera: è il primo
   * tasto dopo il dito, e può non trovare il fuoco da nessuna parte. `dispatchKeyEvent` salterebbe i tasti non usati.
   */
  private fun firstKey(
    code: Int,
    actions: List<Int> = listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP),
  ) {
    for (action in actions) {
      compose.runOnUiThread {
        val root = android.view.View::class.java.getMethod("getViewRootImpl").invoke(compose.activity.window.decorView)
        root.javaClass.getMethod("dispatchInputEvent", android.view.InputEvent::class.java)
          .invoke(root, android.view.KeyEvent(action, code))
      }
      compose.waitForIdle()
    }
  }

  private fun escOnAlert(sheet: Boolean) {
    assertTrue(alert.value)
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    assertFalse("Il primo Esc chiude l'avviso", alert.value)
    assertEquals("Il foglio resta com'era", sheet, open.value)
  }

  @Test fun ilPrimoEscChiudeLAvvisoColCursoreNelFoglio() {
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      Stop("Elimina") { alert.value = true }
    }
    tap("campo").assertIsFocused()
    tap("Elimina")
    compose.waitForIdle()
    escOnAlert(sheet = true)
    assertFalse("Esc è dell'avviso e non passa all'app", escapePassed)
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    assertFalse("Il secondo chiude il foglio", open.value)
  }

  private fun withoutSheet() {
    show { BasicText("Niente") }
    compose.runOnIdle { open.value = false }
    compose.waitForIdle()
  }

  @Test fun ilPrimoEscChiudeLAvvisoColCursoreNellaPagina() {
    withoutSheet()
    tap("pagina").assertIsFocused()
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    escOnAlert(sheet = false)
    if (descendants) assertFalse("Esc è dell'avviso e non passa all'app", escapePassed)
  }

  /** Il caso più comune: si è toccato solo un tasto, e nessuno ha il fuoco. */
  @Test fun ilPrimoEscChiudeLAvvisoSeNessunoHaIlFuoco() {
    withoutSheet()
    compose.runOnIdle { manager!!.clearFocus(force = true) }
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    compose.runOnIdle { manager!!.clearFocus(force = true) }
    escOnAlert(sheet = false)
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
  }

  @Test fun ilPrimoEscChiudeIlFoglioSeNessunoHaIlFuoco() {
    show { BasicText("Niente") }
    compose.runOnIdle { manager!!.clearFocus(force = true) }
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    assertFalse(open.value)
  }

  /** Un menu contestuale non ha il contorno dei pannelli: Esc chiude lui, e il foglio sotto resta. */
  @Composable private fun MenuStop() {
    val menu = rememberFluidContextMenu({
      listOf(FluidContextAction("Copia") {}, FluidContextAction("Sposta", children = listOf(FluidContextAction("Archivio") {})) {})
    })
    BasicText("Altro", Modifier.testTag("Altro").size(160.dp, 44.dp).fluidContextMenuAnchor(menu).clickable { menu.open() })
  }

  private fun escOnMenu() {
    compose.onNodeWithText("Sposta").assertExists()
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    compose.onNodeWithText("Sposta").assertDoesNotExist()
    assertTrue("Il foglio resta", open.value)
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    assertFalse("Il secondo chiude il foglio", open.value)
  }

  @Test fun escChiudeIlMenuColCursoreNelFoglio() {
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      MenuStop()
    }
    tap("campo").assertIsFocused()
    tap("Altro")
    compose.waitForIdle()
    escOnMenu()
  }

  @Test fun escChiudeIlMenuColFuocoSuUnaVoce() {
    show(keyboard = true) { MenuStop() }
    assertEquals("Altro", focused())
    press(Key.Enter)
    press(Key.Tab)
    assertTrue("Il fuoco è su una voce · ${focused()}", focused() in listOf("Copia", "Sposta"))
    escOnMenu()
  }

  @Test fun escInUnSottomenuTornaAlMenu() {
    show { MenuStop() }
    tap("Altro")
    compose.onNodeWithText("Sposta").performTouchInput { click() }
    compose.onNodeWithText("Archivio").assertExists()
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    compose.onNodeWithText("Archivio").assertDoesNotExist()
    escOnMenu()
  }

  /** Esc giù sul foglio, si apre un avviso, Esc su: la pressione è finita, e un rilascio da solo non vale per il foglio. */
  @Test fun unaPressioneDiEscNonRestaSegnataSulFoglio() {
    val down = listOf(android.view.KeyEvent.ACTION_DOWN)
    val up = listOf(android.view.KeyEvent.ACTION_UP)
    show { Stop("uno") }
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE, down)
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE, up)
    assertTrue("La pressione non era dell'avviso", alert.value)
    compose.runOnIdle { alert.value = false }
    compose.waitForIdle()
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE, up)
    assertTrue("Un rilascio da solo non chiude il foglio", open.value)
    firstKey(android.view.KeyEvent.KEYCODE_ESCAPE)
    assertFalse("Una pressione intera sì", open.value)
  }

  /** L'app toglie l'host col foglio ancora aperto: la tastiera si muove di nuovo nella pagina. */
  @Test fun toltoLHostIlTabSiMuoveNellaPagina() {
    show { Stop("uno") }
    compose.runOnIdle { hosted.value = false }
    compose.waitForIdle()
    compose.runOnIdle { page.requestFocus() }
    compose.waitForIdle()
    assertEquals("pagina", focused())
    press(Key.Tab)
    assertEquals("pagina-due", focused())
  }

  /** Dopo «Fine» il fuoco resta nel foglio: il primo Tab non passa dalla pagina, nemmeno senza cambiare modo prima. */
  @Test fun dopoFineIlPrimoTabDirettoEntraNelFoglio() {
    show {
      val manager = LocalFocusManager.current
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp), singleLine = true)
      Stop("Fine") { manager.clearFocus() }
    }
    tap("campo").assertIsFocused()
    tap("Fine")
    window().performKeyInput { pressKey(Key.Tab) }
    compose.waitForIdle()
    assertEquals("campo", focused())
  }

  /** Una pagina con più controlli: il primo Tab entra nell'avviso, non nel controllo accanto al cursore. */
  @Test fun dallaPaginaIlPrimoTabEntraNellAvviso() {
    org.junit.Assume.assumeTrue("La firma di sempre non sa niente del fuoco", descendants)
    withoutSheet()
    tap("pagina").assertIsFocused()
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    assertEquals(listOf("Annulla", "Elimina", "Annulla"), List(3) { press(Key.Tab); focused() })
  }

  /** Un menu aperto dal foglio non ha la trappola: il suo Tab però non entra nel foglio che copre. */
  @Test fun ilTabDelMenuNonEntraNelFoglioSotto() {
    show(keyboard = true) {
      Stop("uno")
      MenuStop()
    }
    press(Key.Tab)
    assertEquals("Altro", focused())
    press(Key.Enter)
    compose.onNodeWithText("Sposta").assertExists()
    val seen = List(6) { press(Key.Tab); focused() }
    assertFalse("Il Tab è entrato nel foglio sotto il menu · $seen", seen.any { it in listOf("uno", "Altro") })
  }

  /** L'app porta il cursore nella pagina col foglio aperto; un avviso si apre e si chiude: si torna al foglio. */
  @Test fun chiusoUnAvvisoIlFuocoNonTornaNellaPaginaSottoIlFoglio() {
    show { Stop("uno") }
    compose.runOnIdle { page.requestFocus() }
    compose.waitForIdle()
    assertEquals("pagina", focused())
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    compose.runOnIdle { alert.value = true }
    compose.waitForIdle()
    assertEquals("Annulla", focused())
    press(Key.Escape)
    assertFalse(alert.value)
    assertTrue(open.value)
    assertEquals("Il fuoco è sul foglio, non nella pagina che copre", null, focused())
    press(Key.Tab)
    assertEquals("uno", focused())
  }

  @Test fun leFrecceSiMuovonoNelFoglioESiFermanoAiBordi() {
    show(keyboard = true) {
      Stop("uno")
      Stop("due")
    }
    val seen = mutableSetOf<String>()
    for (key in listOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight)) repeat(4) {
      window().performKeyInput { pressKey(key) }
      val nodes = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
      assertTrue("Il fuoco è uscito dalla finestra", nodes.isNotEmpty())
      seen += nodes.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
      assertFalse("Le frecce sono arrivate alla pagina sotto · $seen", seen.any { it.startsWith("pagina") })
    }
    assertTrue("Le frecce raggiungono il contenuto · $seen", seen.containsAll(listOf("uno", "due")))
  }

  /** R40-B2 · D4: tolto l'host col fuoco dentro un foglio, il Tab rientra nella pagina. */
  @Test fun toltoLHostColFuocoNelFoglioIlTabEntraNellaPagina() {
    org.junit.Assume.assumeTrue("La firma di sempre non sa niente del fuoco", descendants)
    show(keyboard = true) { Stop("uno") }
    press(Key.Tab)
    compose.runOnIdle { hosted.value = false }
    compose.waitForIdle()
    press(Key.Tab)
    assertTrue("Il Tab entra nella pagina · ${focused()}", focused()?.startsWith("pagina") == true)
  }

  /** R40-B2 · D4 guardia: un menu aperto non ha focusTrap ma continua a bloccare il Tab sulla pagina sotto. */
  @Test fun conUnMenuApertoIlTabNonEntraNellaPagina() {
    org.junit.Assume.assumeTrue("La firma di sempre non sa niente del fuoco", descendants)
    compose.setContent {
      val input = LocalInputModeManager.current
      val manager = LocalFocusManager.current
      SideEffect {
        this.input = input
        this.manager = manager
        input.requestInputMode(InputMode.Keyboard)
      }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants)) {
              Stop("pagina0")
              MenuStop()
              Stop("pagina1")
            }
            if (hosted.value) FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    press(Key.Tab)
    press(Key.Tab)
    assertEquals("Altro", focused())
    press(Key.Enter)
    compose.onNodeWithText("Sposta").assertExists()
    val seen = List(6) { press(Key.Tab); focused() }
    assertFalse("Il Tab non deve tornare nella pagina sotto il menu · $seen", seen.any { it == "pagina0" || it == "pagina1" || it == "Altro" })
    // Tolto l'host con il menu aperto, il Tab torna a poter entrare nella pagina.
    compose.runOnIdle { hosted.value = false }
    compose.waitForIdle()
    press(Key.Tab)
    assertTrue("Tolto l'host anche il menu smette di bloccare la pagina · ${focused()}",
      focused() in listOf("pagina0", "Altro", "pagina1"))
  }

  /** R40-B2 · D5: chiusi insieme avviso e foglio, il fuoco torna al bottone opener nella pagina. */
  @Test fun chiusiInsiemeAvvisoEFoglioIlFuocoTornaAllaPagina() {
    org.junit.Assume.assumeTrue("La firma di sempre non sa niente del fuoco", descendants)
    compose.setContent {
      val input = LocalInputModeManager.current
      val manager = LocalFocusManager.current
      SideEffect {
        this.input = input
        this.manager = manager
        input.requestInputMode(InputMode.Keyboard)
      }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants)) {
              Stop("pagina0")
              Stop("opener") { open.value = true }
              Stop("pagina1")
            }
            FluidGlassModalPortal(
              visible = open.value, onDismissRequest = { open.value = false },
              presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Scelta",
            ) {
              Stop("uno")
              Stop("Chiedi") { alert.value = true }
            }
            if (alert.value) FluidAlert(
              onDismissRequest = { alert.value = false }, title = "Confermare?",
              actions = listOf(
                FluidAlertAction("Annulla", { alert.value = false }),
                FluidAlertAction("Conferma", { alert.value = false; open.value = false }),
              ),
            )
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    press(Key.Tab)
    assertEquals("pagina0", focused())
    press(Key.Tab)
    assertEquals("opener", focused())
    press(Key.Enter)
    assertTrue(open.value)
    assertEquals("uno", focused())
    press(Key.Tab)
    assertEquals("Chiedi", focused())
    press(Key.Enter)
    assertTrue(alert.value)
    assertEquals("Annulla", focused())
    compose.runOnIdle {
      alert.value = false
      open.value = false
    }
    compose.waitForIdle()
    assertEquals("opener", focused())
  }

  /**
   * R40-B2 · D5 (giro 2): foglio composto condizionalmente (`if (open.value) FluidGlassModalPortal(visible = true)`),
   * chiuso nello stesso fotogramma dell'avviso sopra di lui (`unregister` senza azzerare `entry.visible`): il fuoco
   * deve comunque risalire la catena dei custodi e tornare a `opener` nella pagina.
   */
  @Test fun chiusiInsiemeAvvisoEFoglioCondizionaleIlFuocoTornaAllaPagina() {
    org.junit.Assume.assumeTrue("La firma di sempre non sa niente del fuoco", descendants)
    compose.setContent {
      val input = LocalInputModeManager.current
      val manager = LocalFocusManager.current
      SideEffect {
        this.input = input
        this.manager = manager
        input.requestInputMode(InputMode.Keyboard)
      }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured(descendants)) {
              Stop("pagina0")
              Stop("opener") { open.value = true }
              Stop("pagina1")
            }
            if (open.value) FluidGlassModalPortal(
              visible = true, onDismissRequest = { open.value = false },
              presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Scelta",
            ) {
              Stop("uno")
              Stop("Chiedi") { alert.value = true }
            }
            if (alert.value) FluidAlert(
              onDismissRequest = { alert.value = false }, title = "Confermare?",
              actions = listOf(
                FluidAlertAction("Annulla", { alert.value = false }),
                FluidAlertAction("Conferma", { alert.value = false; open.value = false }),
              ),
            )
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    press(Key.Tab)
    assertEquals("pagina0", focused())
    press(Key.Tab)
    assertEquals("opener", focused())
    press(Key.Enter)
    assertTrue(open.value)
    assertEquals("uno", focused())
    press(Key.Tab)
    assertEquals("Chiedi", focused())
    press(Key.Enter)
    assertTrue(alert.value)
    assertEquals("Annulla", focused())
    compose.runOnIdle {
      alert.value = false
      open.value = false
    }
    compose.waitForIdle()
    assertEquals("opener", focused())
  }

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
  }
}
