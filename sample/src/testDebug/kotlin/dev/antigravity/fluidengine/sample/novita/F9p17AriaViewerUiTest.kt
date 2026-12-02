package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaStage
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.fluidAskAriaPage
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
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
 * F9.17 · «Chiedi ad Aria» sopra un file del visore (la richiesta E-15 di Pampa Archive), in formato telefono
 * (412 × 915 dp, xhdpi), a tutto schermo e nel foglio (F8.27).
 *
 * - **Lo spazio in fondo**: il campo sta sopra la capsula degli strumenti, a 8 dp, e non si sposta quando le barre si
 *   nascondono; con la tastiera sta a 8 dp dalla tastiera, una volta sola.
 * - **Le barre al tocco**: un tocco sul file con Aria aperta la rimpicciolisce, e le barre restano; il tocco dopo le
 *   nasconde, come sempre.
 * - **L'indietro**: prima Aria (si rimpicciolisce), poi lo strumento attivo, poi il visore.
 * - **Nel foglio**: la superficie sta dentro il foglio, non nella pagina sotto.
 *
 * Il visore si monta da [F9p17TestViewer]: qui con lo slot `overlay`; sul codice di prima, col ripiego di Pampa Archive.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p17AriaViewerUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var aria: FluidAskAriaState
  private var root: View? = null
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  private var shown by mutableStateOf(true)
  private var keyboardDp = 0

  /** L'indietro arrivato fino al visore a tutto schermo, e il foglio chiuso. */
  private var backs = 0
  private var dismissed = 0

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    println("F9.17 · il visore si monta con: $F9p17HostName")
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  /** La barra di stato e quella di sistema da 24 dp, e la tastiera. */
  private fun insets(imeDp: Int = keyboardDp) {
    compose.runOnUiThread {
      keyboardDp = imeDp
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 48, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeDp * 2))
        .setVisible(WindowInsetsCompat.Type.ime(), imeDp > 0)
        .build()
      root?.let { ViewCompat.dispatchApplyWindowInsets(it, bars) }
    }
    advance(600)
  }

  /** Aprire il campo fa ridistribuire alla finestra i suoi inset veri (zero): le barre finte vanno rimesse. */
  private fun settle() {
    insets()
    advance(1500)
  }

  private fun mount(sheet: Boolean) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().testTag("schermo")) {
            // La pagina dell'app sotto il visore, col suo indietro: quello che riceve chi è arrivato in fondo.
            Box(Modifier.fillMaxSize().background(Color(0xFFEFEFF4)))
            BackHandler { backs++ }
            val state = rememberFluidAskAriaState()
            aria = state
            if (shown) {
              F9p17TestViewer(
                count = 2,
                content = { i -> FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color.DarkGray).testTag("file-$i")) } },
                // Il posto della goccia: un tasto della barra del visore, con la Perla dentro.
                toolbar = { item("aria", "Chiedi ad Aria", onClick = { state.onHome() }) { FluidAskAriaHomeMark(state, announce = false) } },
                tools = { tool("ritaglia", FluidIcons.Info, "Ritaglia") { Text("Editor $it", Modifier.testTag("editor")) } },
                onBack = { backs++ },
                onDismissRequest = if (sheet) ({ dismissed++; shown = false }) else null,
                page = Modifier.fluidAskAriaPage(state),
              ) { glass ->
                FluidAskAria(
                  state = state, turn = turn, backdrop = glass,
                  onSend = { request -> turn = FluidAskAriaTurn(request.id, request.text, FluidAriaState.Thinking, status = "Sto pensando…") },
                )
              }
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
    insets(0)
    advance(1500)
  }

  private val px: Float get() = root!!.resources.displayMetrics.density
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun described(label: String): List<SemanticsNode> = compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes()

  /** Le barre del visore sono in vista: il tasto dello strumento, nella capsula in basso, c'è. */
  private fun bars(): Boolean = described("Ritaglia").isNotEmpty()

  /** Il tasto dello strumento nella capsula in basso. */
  private fun toolKey(): Rect = described("Ritaglia").first().boundsInRoot

  private fun tap(label: String) {
    compose.onAllNodesWithContentDescription(label).onFirst().performClick()
    advance(900)
  }

  /** Un tocco sul file, in alto: lontano dalla superficie e dalle barre. */
  private fun tapFile() {
    compose.onNodeWithTag("schermo").performTouchInput { click(Offset(width / 2f, height * 0.36f)) }
    advance(1200)
  }

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(1200)
  }

  /** «Nascondi controlli», l'azione che il visore dà a TalkBack: nasconde le barre senza toccare il file. */
  private fun hideControls() {
    val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions), useUnmergedTree = true).fetchSemanticsNodes()
    val action = nodes.flatMap { it.config[SemanticsActions.CustomActions] }.first { it.label == "Nascondi controlli" }
    compose.runOnUiThread { action.action() }
    advance(1200)
  }

  /** Aria chiamata dal suo tasto nella barra: senza niente da leggere, il campo. */
  private fun call() {
    tap("Chiedi ad Aria")
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    settle()
  }

  /** Il campo aperto da codice, senza tastiera: per gli stati che il dito non raggiunge (uno strumento attivo). */
  private fun openField() {
    compose.runOnUiThread { aria.openField() }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertTrue(aria.isOpen)
    assertFalse("senza tastiera: l'indietro rimpicciolisce subito", aria.keyboard)
  }

  private fun insideSheet(node: SemanticsNode): Boolean {
    var parent = node.parent
    while (parent != null) {
      if (parent.config.getOrNull(SemanticsProperties.PaneTitle) != null) return true
      parent = parent.parent
    }
    return false
  }

  // ---- lo spazio in fondo -------------------------------------------------------------------------------------------

  @Test fun `il campo di Aria sta sopra la capsula degli strumenti`() {
    mount(sheet = false)
    call()
    val glass = bounds(FluidAskAriaTags.Glass)
    val key = toolKey()
    assertTrue("il campo non copre la capsula degli strumenti: il suo fondo ${glass.bottom / px} dp, la cima del tasto ${key.top / px} dp",
      glass.bottom <= key.top + 1f)
    // Dal vetro della capsula sono 8 dp; il bersaglio del tasto può sporgere di qualche dp dal vetro, quindi fino al tasto
    // la misura è fra 3 e 16.
    val gap = (key.top - glass.bottom) / px
    assertTrue("e le sta subito sopra (fino al bersaglio del tasto: $gap dp)", gap in 3f..16f)
  }

  @Test fun `con la tastiera il campo sta a 8 dp dalla tastiera, una volta sola`() {
    mount(sheet = false)
    call()
    insets(imeDp = 300)
    advance(900)
    val screen = bounds("schermo")
    assertEquals("la tastiera da 300 dp più gli 8 del campo", 308f, (screen.bottom - bounds(FluidAskAriaTags.Glass).bottom) / px, 0.6f)
  }

  @Test fun `nascoste le barre la superficie resta dov'è`() {
    mount(sheet = false)
    call()
    val before = bounds(FluidAskAriaTags.Glass)
    hideControls()
    // Nascondere le barre fa ridistribuire alla finestra i suoi inset veri: quelli finti vanno rimessi, come dopo l'apertura.
    settle()
    assertFalse("le barre sono nascoste", bars())
    assertTrue("Aria resta aperta: nessuno ha toccato il file", aria.isOpen)
    assertEquals("e non salta: il posto della capsula resta suo anche quando non si vede", before, bounds(FluidAskAriaTags.Glass))
  }

  // ---- le barre al tocco --------------------------------------------------------------------------------------------

  @Test fun `un tocco sul file rimpicciolisce Aria e le barre restano, il tocco dopo le nasconde`() {
    mount(sheet = false)
    call()
    tapFile()
    assertFalse("il tocco sul file rimpicciolisce Aria", aria.isOpen)
    assertTrue("e non nasconde le barre: la goccia torna al suo tasto, che deve esserci", bars())
    tapFile()
    assertFalse("il tocco dopo nasconde le barre, come sempre", bars())
    tapFile()
    assertTrue("e quello dopo ancora le rimostra", bars())
  }

  @Test fun `sfogliando verso un altro file Aria resta aperta`() {
    // F9.16d, seguito (scelta di Alessio del 1° dicembre): scorrere il file, e sfogliarlo verso un altro, non chiude
    // Aria. Si chiude toccando fuori o con l'indietro. In F9.17 lo sfoglio la rimpiccioliva.
    mount(sheet = false)
    call()
    compose.onNodeWithTag("schermo").performTouchInput {
      swipe(Offset(width * 0.8f, height * 0.36f), Offset(width * 0.2f, height * 0.36f), durationMillis = 200)
    }
    advance(1200)
    assertTrue("sfogliando Aria resta aperta", aria.isOpen)
    assertTrue("le barre restano", bars())
  }

  @Test fun `aprire uno strumento rimpicciolisce Aria`() {
    mount(sheet = false)
    call()
    tap("Ritaglia")
    assertTrue("lo strumento è aperto", exists("editor"))
    assertFalse("lo strumento prende il file: Aria rientra nella goccia", aria.isOpen)
  }

  // ---- l'indietro ---------------------------------------------------------------------------------------------------

  @Test fun `l'indietro - prima Aria, poi lo strumento, poi il visore`() {
    mount(sheet = false)
    tap("Ritaglia")
    assertTrue(exists("editor"))
    openField()
    back()
    assertFalse("il primo indietro rimpicciolisce Aria", aria.isOpen)
    assertTrue("e lo strumento resta aperto", exists("editor"))
    assertEquals(0, backs)
    back()
    assertFalse("il secondo chiude lo strumento", exists("editor"))
    assertTrue(bars())
    assertEquals("il visore c'è ancora", 0, backs)
    back()
    assertEquals("il terzo arriva al visore", 1, backs)
  }

  @Test fun `l'indietro con Aria aperta e nessuno strumento la rimpicciolisce e basta`() {
    mount(sheet = false)
    openField()
    back()
    assertFalse(aria.isOpen)
    assertEquals(0, backs)
    back()
    assertEquals(1, backs)
  }

  /** Il pannello informazioni del visore è in scena. */
  private fun infoPanel(): Boolean =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Informazioni"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test fun `l'indietro col pannello informazioni aperto - prima il pannello, poi Aria`() {
    // Questa prova è nata dopo le altre: sul codice di prima non è girata.
    mount(sheet = false)
    openField()
    tap("Informazioni")
    assertTrue("il pannello informazioni è aperto", infoPanel())
    assertTrue("Aria resta aperta sotto il pannello: nessuno ha toccato il file", aria.isOpen)
    back()
    assertFalse("il primo indietro chiude il pannello, che sta sopra", infoPanel())
    assertTrue(aria.isOpen)
    back()
    assertFalse("il secondo rimpicciolisce Aria", aria.isOpen)
    assertEquals("il visore c'è ancora", 0, backs)
  }

  // ---- nel foglio (F8.27) -------------------------------------------------------------------------------------------

  @Test fun `nel foglio la superficie sta dentro il foglio e sopra la capsula`() {
    mount(sheet = true)
    call()
    val glass = compose.onNodeWithTag(FluidAskAriaTags.Glass, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("il campo di Aria è contenuto del foglio, non della pagina sotto", insideSheet(glass))
    val key = toolKey()
    assertTrue("e sta sopra la capsula del foglio: il suo fondo ${glass.boundsInRoot.bottom / px} dp, la cima del tasto ${key.top / px} dp",
      glass.boundsInRoot.bottom <= key.top + 1f)
  }

  @Test fun `nel foglio l'indietro - prima Aria, poi lo strumento, poi il foglio`() {
    mount(sheet = true)
    tap("Ritaglia")
    assertTrue(exists("editor"))
    openField()
    back()
    assertFalse("il primo indietro rimpicciolisce Aria", aria.isOpen)
    assertTrue("e lo strumento resta aperto", exists("editor"))
    back()
    assertFalse("il secondo chiude lo strumento", exists("editor"))
    assertEquals("il foglio c'è ancora", 0, dismissed)
    back()
    advance(1500)
    assertEquals("il terzo chiude il foglio", 1, dismissed)
    assertEquals("e la pagina sotto non ha ricevuto nessun indietro", 0, backs)
  }

  @Test fun `nel foglio un tocco sul file rimpicciolisce Aria e le barre restano`() {
    mount(sheet = true)
    call()
    tapFile()
    assertFalse(aria.isOpen)
    assertTrue(bars())
    assertEquals("il foglio non si chiude", 0, dismissed)
  }
}
