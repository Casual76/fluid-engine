package dev.antigravity.fluidengine.aiui.aria

import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
 * F8.68 · «Chiedi ad Aria» ospitata da una tastiera: le richieste K-07.2–K-07.5 della Fluid Keyboard (prove T0.3 sul
 * tablet, `qa/T0/k07.md`). Il campo esterno con `submit` e il cursore disegnato, nessuna richiesta di fuoco né di
 * tastiera, `keyboard` coerente; i margini di chi ospita; lo stato tenuto da chi ospita che sopravvive alla ricreazione;
 * il tetto all'altezza. La stessa superficie senza un'Activity è in [F8p68AskAriaWindowHostTest].
 *
 * Sulla base (`f748c6b`, la R17 provvisoria) queste prove non compilano: `FluidAskAriaInput`, il costruttore pubblico di
 * [FluidAskAriaState], `submit`, `windowInsets` e `maxHeight` non ci sono. Sopra ogni prova c'è che cosa faceva la base.
 *
 * La grafica è quella nativa di Robolectric: il cursore sta dove il testo lo mette, e il testo va misurato davvero. Con i
 * verdetti degli shader rifiutati, come nelle prove della galleria (il contenitore fuso non compila in Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class F8p68AskAriaHostTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidAskAriaState
  private lateinit var root: View
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  private var input by mutableStateOf<FluidAskAriaInput>(FluidAskAriaInput.Field)
  private var hostInsets by mutableStateOf<WindowInsets?>(null)
  private var maxHeight by mutableStateOf(Dp.Unspecified)
  private var shown by mutableStateOf(true)
  private var registry by mutableStateOf(newRegistry(null))

  /** Lo stato tenuto da chi ospita (K-07.4), o null: quello della pagina, salvato con lei. */
  private var held: FluidAskAriaState? = null

  private val requests = ArrayList<FluidAskAriaRequest>()
  private val sent: List<String> get() = requests.map { it.text }
  private val played = ArrayList<FluidHapticEvent>()
  private var id = "dell-app"
  private val question = "Che tempo fa domani a Firenze?"
  private val answer = "Domani a Firenze sole al mattino e qualche nuvola nel pomeriggio, fra 9 e 16 gradi.\n\n" +
    "Niente pioggia prevista: l'ombrello può restare a casa. In serata il vento gira da nord e la temperatura scende.\n\n" +
    "Dopodomani torna il sereno, con una mattina fredda: 4 gradi all'alba, 15 nel primo pomeriggio."

  private fun thinking(q: String) = FluidAskAriaTurn(id, q, FluidAriaState.Thinking, status = "Sto pensando…")
  private fun done(q: String = question, text: String = answer) = FluidAskAriaTurn(id, q, FluidAriaState.Done, answer = text, workMillis = 3000)

  private fun newRegistry(saved: Map<String, List<Any?>>?) =
    SaveableStateRegistry(saved) { it is java.io.Serializable || it is android.os.Parcelable }

  private val haptics = object : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) { played += event }
  }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @Composable
  private fun Page() {
    val backdrop = rememberGlassBackdrop()
    val aria = held ?: rememberFluidAskAriaState()
    state = aria
    Box(Modifier.fillMaxSize().testTag("schermo")) {
      Box(Modifier.fillMaxSize().fluidAskAriaPage(aria).testTag("pagina"))
      FluidAskAriaHome(aria, Modifier.align(Alignment.TopEnd).padding(16.dp), backdrop = backdrop)
      FluidAskAria(
        state = aria, turn = turn, backdrop = backdrop,
        onSend = { request ->
          requests += request
          id = request.id
          turn = thinking(request.text)
        },
        onClose = { turn = null },
        suggestions = listOf(question, "Riassumi la pagina"),
        onAdd = {}, onVoice = {},
        input = input,
        windowInsets = hostInsets ?: FluidAskAriaDefaults.windowInsets,
        maxHeight = maxHeight,
      )
    }
  }

  private fun content() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidHaptics provides haptics, LocalSaveableStateRegistry provides registry) {
          root = LocalView.current
          if (shown) Page()
        }
      }
    }
    advance(200)
  }

  /** Un fotogramma chiuso come sul dispositivo, a orologio fermo (vedi `FluidAskAriaUiTest.advance`). */
  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  /** La tastiera e la barra di sistema, come inset della finestra. */
  private fun insets(imeDp: Int, navigationDp: Int = 0) {
    compose.runOnUiThread {
      val d = root.resources.displayMetrics.density
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (navigationDp * d).toInt()))
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (imeDp * d).toInt()))
        .setVisible(WindowInsetsCompat.Type.ime(), imeDp > 0)
        .build())
    }
    Snapshot.sendApplyNotifications()
    advance(600)
  }

  private val px: Float get() = root.resources.displayMetrics.density
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun marks(): Int = compose.onAllNodesWithTag(FluidAskAriaTags.Mark, useUnmergedTree = true).fetchSemanticsNodes().size
  private fun screen(): Rect = bounds("schermo")
  private fun assertDp(expected: Float, actualPx: Float, what: String) = assertEquals(what, expected, actualPx / px, 0.6f)
  private fun focused(): Boolean =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun open() {
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(900)
  }

  private fun set(next: FluidAskAriaTurn?) {
    turn = next
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun act(block: FluidAskAriaState.() -> Unit) {
    compose.runOnUiThread { state.block() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  /** L'Invio di chi ospita: [FluidAskAriaState.submit], come lo chiama la tastiera dal suo tasto. */
  private fun submit(): FluidAskAriaRequest? {
    val request = compose.runOnUiThread { state.submit() }
    Snapshot.sendApplyNotifications()
    advance(900)
    return request
  }

  /** Chi ospita sposta il suo cursore, o lo spegne. */
  private fun external(selection: TextRange? = null, active: Boolean = true, onPlaceCursor: ((Int) -> Unit)? = null) {
    input = FluidAskAriaInput.External(selection, active, onPlaceCursor)
    Snapshot.sendApplyNotifications()
    advance(200)
  }

  /**
   * La finestra che rinasce (una rotazione): la superficie esce di scena e torna. [saved] falso è un servizio, che non
   * salva mai niente: lo stato della pagina torna vuoto.
   */
  private fun recreate(saved: Boolean) {
    val bundle = if (saved) registry.performSave() else null
    shown = false
    Snapshot.sendApplyNotifications()
    advance(100)
    registry = newRegistry(bundle)
    shown = true
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  // ---- K-07.2 · il campo esterno -------------------------------------------------------------------------------------

  /** Base: `send` era interno, e l'unico invio era il tasto «Invia» o l'azione di una tastiera di sistema. */
  @Test fun `campo esterno l'Invio di chi ospita manda la bozza con submit`() {
    external()
    content()
    // Chiusa, l'Invio di chi ospita non manda niente: i suoi tasti scrivono nell'app.
    act { draft = "ciao" }
    assertEquals(null, submit())
    assertTrue(requests.isEmpty())
    open()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("la bozza scritta prima resta nel campo", "ciao", state.draft)
    val request = submit()
    assertEquals("ciao", request?.text)
    assertEquals(listOf("ciao"), sent)
    assertSame("l'invio è quello che arriva all'app da onSend, con lo stesso identificatore", request, requests.single())
    assertEquals("", state.draft)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertTrue("mentre lavora c'è «Ferma»", exists(FluidAskAriaTags.Stop))
    // Un secondo Invio a bozza vuota, o mentre un invio aspetta, non parte.
    assertEquals(null, submit())
    act { draft = "   " }
    assertEquals("solo spazi: niente", null, submit())
    assertEquals(1, requests.size)
  }

  /** Base: aperta, la superficie chiedeva il fuoco e la tastiera, e `keyboard` restava vero per sempre. */
  @Test fun `campo esterno nessuna richiesta di fuoco né di tastiera e keyboard coerente`() {
    external()
    content()
    open()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertFalse("col campo esterno la superficie non vuole la tastiera", state.keyboard)
    act { draft = "ciao" }
    assertFalse("nessun nodo ha il fuoco", focused())
    val imm = compose.activity.getSystemService(InputMethodManager::class.java)
    assertFalse("la tastiera del telefono non è stata chiesta", shadowOf(imm).isSoftInputVisible)
    assertTrue("il campo c'è, con la bozza", exists(FluidAskAriaTags.Field))
    // L'indietro chiude subito Aria: non c'è una tastiera da togliere prima (sulla base serviva un secondo indietro).
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(900)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertFalse(state.keyboard)
  }

  /** Il controllo della prova di sopra: col campo di serie il fuoco c'è, quindi `focused()` lo vede. */
  @Test fun `col campo di serie la superficie chiede il fuoco come prima`() {
    content()
    open()
    assertTrue(state.keyboard)
    assertTrue("il campo di serie ha il fuoco", focused())
    // Passata al campo esterno la tastiera voluta prima si lascia.
    external()
    assertFalse(state.keyboard)
  }

  /** Base: il campo non aveva mai il fuoco, quindi nessun cursore. */
  @Test fun `campo esterno il cursore sta dove dice chi ospita`() {
    external(TextRange(0))
    content()
    open()
    act { draft = "ciao" }
    val field = bounds(FluidAskAriaTags.Field)
    val start = bounds(FluidAskAriaTags.Cursor)
    assertDp(2f, start.width, "il cursore è largo 2 dp, come quello del campo di serie")
    assertEquals("all'inizio della bozza", field.left, start.left, 1f)
    assertTrue("alto quanto la riga: ${start.height / px} dp", start.height / px in 18f..32f)
    assertTrue("sulla riga del testo, dentro il campo: $start in $field", start.top >= field.top - 1f && start.bottom <= field.bottom + 1f)
    external(TextRange(2))
    val middle = bounds(FluidAskAriaTags.Cursor)
    external(TextRange(4))
    val end = bounds(FluidAskAriaTags.Cursor)
    assertTrue("dopo «ci» sta più a destra dell'inizio: ${middle.left} > ${start.left}", middle.left > start.left + 4 * px)
    assertTrue("in fondo a «ciao» sta più a destra di «ci»: ${end.left} > ${middle.left}", end.left > middle.left + 4 * px)
    assertEquals("sulla stessa riga", start.top, end.top, 1f)
    // Senza una posizione il cursore sta in fondo alla bozza, come quello di chi scrive e basta.
    external(null)
    assertEquals(end.left, bounds(FluidAskAriaTags.Cursor).left, 1f)
    // Oltre la bozza si ferma al suo bordo.
    external(TextRange(99))
    assertEquals(end.left, bounds(FluidAskAriaTags.Cursor).left, 1f)
    // La bozza cresce dai tasti di chi ospita: il cursore la segue.
    act { draft = "ciao Aria" }
    external(TextRange(9))
    assertTrue(bounds(FluidAskAriaTags.Cursor).left > end.left + 4 * px)
    // Quando i tasti di chi ospita scrivono altrove, niente cursore.
    external(TextRange(2), active = false)
    assertFalse(exists(FluidAskAriaTags.Cursor))
  }

  /** Base: niente selezione nel campo. */
  @Test fun `campo esterno una selezione si vede al posto del cursore`() {
    external(TextRange(1, 3))
    content()
    open()
    act { draft = "ciao" }
    assertTrue("la parte scelta è segnata", exists(FluidAskAriaTags.Selection))
    assertFalse("e il cursore non c'è", exists(FluidAskAriaTags.Cursor))
    external(TextRange(3))
    assertFalse(exists(FluidAskAriaTags.Selection))
    assertTrue(exists(FluidAskAriaTags.Cursor))
  }

  /** Base: il cursore non si spostava, e un tocco nel campo chiedeva una tastiera che lì non arriva. */
  @Test fun `campo esterno un tocco nel campo dice a chi ospita dove mettere il cursore`() {
    val placed = ArrayList<Int>()
    external(TextRange(0), onPlaceCursor = { placed += it })
    content()
    open()
    act { draft = "ciao ciao" }
    val field = compose.onNodeWithTag(FluidAskAriaTags.Field, useUnmergedTree = true)
    // Oltre la fine del testo: il cursore va in fondo.
    field.performTouchInput { click(Offset(width - 2f, height / 2f)) }
    advance(400)
    // All'inizio.
    field.performTouchInput { click(Offset(1f, height / 2f)) }
    advance(400)
    assertEquals(listOf(9, 0), placed)
    assertFalse("il tocco non chiede il fuoco", focused())
    assertEquals(FluidAskAriaStage.Field, state.stage)
  }

  // ---- K-07.3 · i margini di chi ospita ------------------------------------------------------------------------------

  /** Base: i margini erano fissi, e dentro la finestra di una tastiera il campo saliva della barra di sistema (~48 dp). */
  @Test fun `i margini di chi ospita prendono il posto di quelli di sistema`() {
    content()
    open()
    insets(imeDp = 0, navigationDp = 48)
    assertDp(56f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "di serie a 8 dp dalla barra di sistema")
    hostInsets = WindowInsets(0)
    advance(600)
    assertDp(8f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "con WindowInsets(0) a 8 dp dal fondo di chi ospita")
    insets(imeDp = 300, navigationDp = 48)
    assertDp(8f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "nemmeno la tastiera di sistema conta più")
    hostInsets = WindowInsets(bottom = 20.dp)
    advance(600)
    assertDp(28f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "i margini suoi: 20 dp, più gli 8 della superficie")
    hostInsets = null
    advance(600)
    assertDp(308f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "tornati quelli di serie, sopra la tastiera da 300")
  }

  // ---- K-07.5 · il tetto all'altezza ---------------------------------------------------------------------------------

  /** Base: la risposta aperta arrivava al 60% dello schermo, qualunque posto avesse chi ospita. */
  @Test fun `la superficie non supera il tetto di chi ospita`() {
    maxHeight = 240.dp
    content()
    open()
    set(done(text = (answer + "\n\n").repeat(5)))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue("la risposta si vede", exists(FluidAskAriaTags.AnswerText))
    val top = bounds(FluidAskAriaTags.Glass).top
    assertTrue("tutta la superficie sta in 240 dp: ${(screen().bottom - top) / px} dp", screen().bottom - top <= 240 * px + 1f)
    assertTrue("e lo dice alla pagina: ${state.occupiedHeightPx / px} dp", state.occupiedHeightPx <= 240 * px + 1f)
    assertTrue("la risposta lunga prende il posto che c'è: ${(screen().bottom - top) / px} dp", screen().bottom - top >= 200 * px)
    assertDp(8f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "il campo resta in fondo, a 8 dp")
    // Senza tetto la stessa risposta va oltre: fino al 60% dello schermo (780 dp).
    maxHeight = Dp.Unspecified
    advance(900)
    val free = screen().bottom - bounds(FluidAskAriaTags.Glass).top
    assertTrue("senza tetto più alta: ${free / px} dp", free > 400 * px)
  }

  // ---- K-07.4 · lo stato tenuto da chi ospita ------------------------------------------------------------------------

  /**
   * Base: il costruttore era interno, e chi non salva lo stato (un servizio) dopo una rotazione ritrovava Aria chiusa e
   * la bozza persa (`askaria stage=Open` prima, `stage=Closed draft=''` dopo). E uno stato che sopravvive non deve
   * ripetere il cenno di una risposta già arrivata.
   */
  @Test fun `lo stato tenuto da chi ospita sopravvive alla ricreazione`() {
    val aria = FluidAskAriaState()
    held = aria
    external()
    content()
    open()
    act { draft = question }
    val request = submit()
    assertEquals(question, request?.text)
    // Rimpicciolita mentre lavora: la risposta arriva col cenno e la vibrazione, una volta.
    act { onPageInteraction() }
    played.clear()
    set(done())
    assertEquals(listOf(FluidHapticEvent.ReplyReady), played)
    act { onHome() }
    assertEquals(FluidAskAriaStage.Open, state.stage)
    act { draft = "E dopodomani?" }
    played.clear()

    // La finestra della tastiera rinasce, e un servizio non salva niente.
    recreate(saved = false)
    assertSame("la superficie nuova ha lo stato di chi ospita", aria, state)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertEquals("E dopodomani?", state.draft)
    assertTrue("la risposta è ancora lì", exists(FluidAskAriaTags.AnswerText))
    assertEquals("un'Aria sola", 1, marks())
    assertTrue("nessuna vibrazione ripetuta: ${played.toList()}", played.isEmpty())
    assertFalse(state.keyboard)
    // E l'Invio arriva alla superficie nuova.
    val again = submit()
    assertEquals("E dopodomani?", again?.text)
    assertEquals(2, requests.size)
    assertEquals(FluidAskAriaStage.Working, state.stage)
  }

  /** Il problema di K-07.4 com'è: lo stato della pagina, dove nessuno salva, torna chiuso e senza bozza. */
  @Test fun `senza chi lo tenga lo stato di una pagina che non salva si perde`() {
    external()
    content()
    open()
    act { draft = "ciao" }
    recreate(saved = false)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals("", state.draft)
  }

  /** Il costruttore pubblico: chiuso, con la bozza che gli si dà. */
  @Test fun `il costruttore pubblico dà uno stato chiuso`() {
    val aria = FluidAskAriaState("una bozza")
    assertEquals(FluidAskAriaStage.Closed, aria.stage)
    assertEquals("una bozza", aria.draft)
    assertFalse(aria.isOpen)
    assertEquals("senza superficie composta l'Invio non manda niente", null, aria.submit())
  }
}
