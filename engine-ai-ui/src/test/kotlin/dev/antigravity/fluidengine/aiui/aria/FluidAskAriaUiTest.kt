package dev.antigravity.fluidengine.aiui.aria

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F9.16 · La superficie «Chiedi ad Aria», in formato telefono (360 × 780 dp), in orizzontale e su tablet: il campo
 * appoggiato alla tastiera, Invia intero, i suggerimenti che spariscono, gli stadi e il rimpicciolirsi, un'Aria per
 * pagina, TalkBack, il testo al 200%.
 *
 * F9.16b · Le correzioni della review dedicata, ognuna con la prova che sulla base (`31928ea`) cadeva: un invio solo,
 * la ricreazione, «Riprova» in vista, la domanda nuova che riparte, la pagina che non è più davanti, «Riduci movimento»,
 * la goccia che non viene tagliata, gli annunci di TalkBack, il volo della Perla, il cenno di un errore, «PampAI ↗».
 *
 * L'orologio è a mano: la Perla, mentre Aria lavora, chiede un fotogramma dopo l'altro, e `waitForIdle` non tornerebbe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class FluidAskAriaUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidAskAriaState
  private lateinit var root: View
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  private var recovering by mutableStateOf(false)
  private var reduced by mutableStateOf(false)
  private val front = mutableStateOf(true)
  private var tab by mutableStateOf("aria")
  private var registry by mutableStateOf(newRegistry(null))
  private var shown by mutableStateOf(true)

  /** F9.17 · Aria qui non si può chiamare, e perché: la pagina lo dà al posto della goccia. */
  private var unavailable by mutableStateOf<FluidAskAriaUnavailable?>(null)
  private var actions = 0

  /** L'app che non ha ancora dato il primo aggiornamento (il ponte aspetta la connessione): l'invio resta in attesa. */
  private var slow = false
  private val requests = ArrayList<FluidAskAriaRequest>()
  private val sent: List<String> get() = requests.map { it.text }
  private val played = ArrayList<FluidHapticEvent>()
  private var closes = 0

  /** L'identificatore della domanda di adesso: quello dell'ultimo invio, o uno dell'app. */
  private var id = "dell-app"
  private val question = "Perché questo voto abbassa la media?"
  private val answer = "Perché il 5½ della verifica del 12 novembre vale per intero: è uno scritto con peso 100%.\n\n" +
    "Gli altri voti del quadrimestre facevano 7,1 di media. Un voto sotto la media, a peso pieno, la porta a 6,8: tre decimi in meno.\n\n" +
    "Con un 7 alla verifica di recupero di giovedì torneresti sopra il 7."

  private fun thinking(q: String = question) = FluidAskAriaTurn(id, q, FluidAriaState.Thinking, status = "Sto pensando…")
  private fun tools() = FluidAskAriaTurn(id, question, FluidAriaState.UsingTools, status = "Guardo nel registro…")
  private fun writing(chars: Int) = FluidAskAriaTurn(id, question, FluidAriaState.Answering, status = "Scrivo la risposta…", answer = answer.take(chars))
  private fun done() = FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = answer, workMillis = 6000)
  private fun failed(text: String = "") =
    FluidAskAriaTurn(id, question, FluidAriaState.Error, answer = text, error = "Connessione interrotta", retryable = true)

  private fun newRegistry(saved: Map<String, List<Any?>>?) =
    SaveableStateRegistry(saved) { it is java.io.Serializable || it is android.os.Parcelable }

  private val haptics = object : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) { played += event }
  }

  @Composable
  private fun Page(boxHeight: Dp?) {
    val backdrop = rememberGlassBackdrop()
    val aria = rememberFluidAskAriaState()
    state = aria
    Box((if (boxHeight != null) Modifier.fillMaxWidth().height(boxHeight) else Modifier.fillMaxSize()).testTag("schermo")) {
      Box(Modifier.fillMaxSize().fluidAskAriaPage(aria).testTag("pagina"))
      FluidAskAriaHome(aria, Modifier.align(Alignment.TopEnd).padding(16.dp), backdrop = backdrop, unavailable = unavailable)
      FluidAskAria(
        state = aria, turn = turn, backdrop = backdrop,
        onSend = { request ->
          requests += request
          id = request.id
          if (!slow) turn = thinking(request.text)
        },
        recovering = recovering,
        onStop = { turn = null },
        onRetry = { turn = thinking() }, onClose = { closes++; turn = null },
        suggestions = listOf(question, "Aggiungi la verifica di recupero al calendario", "Riassumi la pagina"),
        onAdd = {}, onVoice = {}, onCopy = {}, onContinue = {},
      )
    }
  }

  private fun content(dark: Boolean = false, fontScale: Float = 1f, boxHeight: Dp? = null, tabs: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(density.density, fontScale),
          LocalFluidHaptics provides haptics,
          LocalFluidRouteFront provides front,
          LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(durationScale = 0f) else FluidMotionPolicy.Default,
          LocalSaveableStateRegistry provides registry,
        ) {
          root = LocalView.current
          if (shown) {
            // Le schede tenute vive di una tab bar: la pagina nascosta resta composta, ma non è più davanti.
            if (tabs) FluidTabPages(selected = tab) { key -> if (key == "aria") Page(boxHeight) else Box(Modifier.fillMaxSize().testTag("altra")) }
            else Page(boxHeight)
          }
        }
      }
    }
    advance(200)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      // Uno stato scritto durante la misura (lo spazio stretto, i posti della Perla) arriva alla composizione solo con le
      // notifiche: sul dispositivo le manda il sistema a ogni fotogramma, a orologio fermo le manda la prova.
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      // E il fotogramma si chiude come sul dispositivo: composizione, misura e coroutine in attesa, prima del prossimo
      // (l'orologio resta fermo: la Perla che lavora non lo fa aspettare per sempre). Senza, una catena di più passi
      // (lo spazio che torna, la goccia che rientra, la Perla che vola) resta indietro di un fotogramma a passo.
      compose.waitForIdle()
    }
  }

  private fun set(next: FluidAskAriaTurn?) {
    turn = next
    Snapshot.sendApplyNotifications()
    advance(900)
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
  private fun mark(): Offset? =
    compose.onAllNodesWithTag(FluidAskAriaTags.Mark, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.center
  private fun screen(): Rect = bounds("schermo")
  private fun assertDp(expected: Float, actualPx: Float, what: String) = assertEquals(what, expected, actualPx / px, 0.6f)

  private fun open() {
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(900)
  }

  /** Il nome dell'azione del tasto della goccia: quello che TalkBack dice dopo «tocca due volte per». */
  private fun homeAction(): String? =
    compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label

  /** Scrive la domanda e la manda col tasto: a orologio fermo il tasto Invia c'è dal fotogramma dopo la prima lettera. */
  private fun ask(text: String = question) {
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput(text)
    advance(300)
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    advance(900)
  }

  /** Una chiamata allo stato, come la farebbe la pagina. */
  private fun act(block: FluidAskAriaState.() -> Unit) {
    compose.runOnUiThread { state.block() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  // ---- chiusa, aperta, la tastiera ---------------------------------------------------------------------------------

  @Test fun `chiusa di Aria si vede solo la goccia al suo posto`() {
    content()
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertFalse("chiusa, la superficie non disegna niente", exists(FluidAskAriaTags.Dock))
    assertEquals("un'Aria sola", 1, marks())
    val home = bounds(FluidAskAriaTags.Home)
    val mark = bounds(FluidAskAriaTags.Mark)
    assertTrue("la Perla sta dentro il suo posto: $mark in $home", home.contains(mark.center))
    assertEquals("Chiedi ad Aria", compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.first())
    assertEquals("a riposo il tasto non dice nessuno stato", null,
      compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals("Chiedi ad Aria", homeAction())
    open()
    // F9.16d: con Aria scesa il tasto sfuma (Alessio dal tablet: un tasto vuoto col puntino) e TalkBack non lo trova.
    assertEquals("con Aria scesa il tasto non ha un'azione", null, homeAction())
  }

  @Test fun `aperta il campo sta a 8 dp dal fondo ed è una capsula da 52`() {
    content()
    open()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertTrue("senza niente da leggere la tastiera sale subito", state.keyboard)
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(8f, screen().bottom - glass.bottom, "il campo a 8 dp dal fondo")
    assertDp(52f, glass.height, "il campo a una riga è alto 52 dp")
    assertDp(16f, glass.left, "a 16 dp dal bordo sinistro")
    assertDp(16f, screen().right - glass.right, "a 16 dp dal bordo destro")
    assertEquals("un'Aria sola", 1, marks())
    // La goccia sta subito sopra il campo, sull'asse del «+».
    val mark = bounds(FluidAskAriaTags.Mark)
    val add = bounds(FluidAskAriaTags.Add)
    assertDp(0f, mark.center.x - add.center.x, "la Perla sull'asse del «+»")
    assertDp(26f, add.center.x - glass.left, "il «+» col centro a 26 dp dal bordo")
    val pill = bounds(FluidAskAriaTags.Pill)
    assertTrue("la goccia sta sopra il campo: ${pill.bottom} <= ${glass.top}", pill.bottom <= glass.top + 1f)
    assertDp(26f, glass.top - mark.center.y, "il centro della goccia a 26 dp dal campo (6 di varco più mezzo tondo)")
    assertDp(0f, mark.center.y - pill.center.y, "la Perla al centro del tondo della goccia")
  }

  @Test fun `il campo resta a 8 dp dalla tastiera e la barra di sistema non si conta due volte`() {
    content()
    open()
    insets(imeDp = 300, navigationDp = 48)
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(308f, screen().bottom - glass.bottom, "il campo a 8 dp dalla tastiera da 300, non da tastiera più barra")
    assertDp(52f, glass.height, "la capsula non cambia")
    insets(imeDp = 0, navigationDp = 48)
    assertDp(56f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "senza tastiera, a 8 dp dalla barra di sistema")
  }

  @Test fun `col campo in scena la finestra non si sposta`() {
    // Il modo di serie di un'Activity che si sposta con la tastiera (come nella prova di F6B.15).
    compose.runOnUiThread { compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN) }
    content()
    val window = compose.activity.window
    val mask = WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
    val before = window.attributes.softInputMode and mask
    assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, before)
    open()
    assertEquals("adjustNothing: la tastiera arriva solo come inset, e il campo sale una volta sola",
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, window.attributes.softInputMode and mask)
    act { onPageInteraction() }
    assertEquals("chiusa, il modo di prima", before, window.attributes.softInputMode and mask)
  }

  // ---- i suggerimenti e Invia --------------------------------------------------------------------------------------

  @Test fun `i suggerimenti spariscono alla prima lettera e tornano a campo vuoto`() {
    content()
    open()
    assertTrue(exists(FluidAskAriaTags.suggestion(0)))
    assertTrue(exists(FluidAskAriaTags.suggestion(2)))
    val row = bounds(FluidAskAriaTags.suggestion(0))
    val pill = bounds(FluidAskAriaTags.Pill)
    assertTrue("su una riga sola, accanto alla goccia", row.center.y in pill.top..pill.bottom && row.left >= pill.right)
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("P")
    advance(600)
    assertFalse("alla prima lettera non ci sono più, nemmeno per TalkBack", exists(FluidAskAriaTags.suggestion(0)))
    assertFalse(exists(FluidAskAriaTags.Suggestions))
    compose.runOnUiThread { state.draft = "" }
    advance(600)
    assertTrue("a campo vuoto tornano", exists(FluidAskAriaTags.suggestion(0)))
  }

  @Test fun `Invia è un tondo intero da 44 col centro a 26 dal bordo`() {
    content()
    open()
    assertTrue("a campo vuoto c'è il microfono", exists(FluidAskAriaTags.Voice))
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("Perché")
    advance(600)
    val send = bounds(FluidAskAriaTags.Send)
    val glass = bounds(FluidAskAriaTags.Glass)
    // R40 · E-214: il bersaglio tattile di Invia è 48×48 dp (disco visivo da 44 dp centrato dentro).
    assertDp(48f, send.width, "Invia largo 48 dp")
    assertDp(48f, send.height, "Invia alto 48 dp")
    assertDp(26f, glass.right - send.center.x, "col centro a 26 dp dal bordo destro")
    assertDp(26f, glass.bottom - send.center.y, "e a 26 dp dal fondo del campo")
    assertFalse(exists(FluidAskAriaTags.Voice))
  }

  @Test fun `Invia resta intero anche quando lo spazio è poco`() {
    // Il caso della schermata di Alessio: la colonna aveva meno altezza del campo e il tasto, misurato per ultimo, cedeva.
    content(boxHeight = 36.dp)
    compose.runOnUiThread { state.onHome(); state.draft = "Perché" }
    advance(900)
    // La misura del nodo, non il riquadro a vista: in 36 dp di schermo il campo è ritagliato, ma il tasto non si restringe.
    val send = compose.onNodeWithTag(FluidAskAriaTags.Send, useUnmergedTree = true).fetchSemanticsNode().size
    assertDp(48f, send.width.toFloat(), "Invia largo 48 dp con 36 dp di schermo")
    assertDp(48f, send.height.toFloat(), "Invia alto 48 dp con 36 dp di schermo")
  }

  @Test fun `un suggerimento toccato parte come domanda`() {
    content()
    open()
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(2)).performClick()
    advance(900)
    assertEquals(listOf("Riassumi la pagina"), sent)
    assertEquals(FluidAskAriaStage.Working, state.stage)
  }

  @Test fun `lo stesso suggerimento toccato due volte parte una volta sola`() {
    // Review di Aria (Sol 1): l'app non ha ancora dato il primo aggiornamento, e il suggerimento era ancora lì da toccare.
    slow = true
    content()
    open()
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(2)).performClick()
    advance(128)
    // Il secondo tocco, 128 ms dopo: il suggerimento sta ancora sfumando, ma l'invio è già registrato.
    if (exists(FluidAskAriaTags.suggestion(2))) compose.onNodeWithTag(FluidAskAriaTags.suggestion(2)).performClick()
    advance(600)
    assertEquals("un invio solo", listOf("Riassumi la pagina"), sent)
    assertFalse("mandato, i suggerimenti non ci sono più", exists(FluidAskAriaTags.suggestion(2)))
    // La superficie non aspetta l'app per dire che ha capito: Aria pensa, e c'è «Ferma».
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertEquals(requests.single(), state.pending)
    assertTrue(exists(FluidAskAriaTags.Stop))
    assertEquals(1, marks())
    // Anche da tastiera o dal tasto: finché l'invio aspetta non ne parte un altro.
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("E in breve?")
    advance(300)
    assertFalse("mentre l'invio aspetta il tasto è «Ferma», non «Invia»", exists(FluidAskAriaTags.Send))
    assertEquals(1, requests.size)
    // L'app accetta: da lì la domanda è sua, e il campo torna a mandare.
    set(thinking("Riassumi la pagina"))
    assertEquals(null, state.pending)
    assertTrue("il testo scritto intanto è rimasto, e adesso si può mandare", exists(FluidAskAriaTags.Send))
  }

  @Test fun `il secondo tocco di un doppio tocco su Invia non ferma la domanda`() {
    // «Ferma» compare dove c'era «Invia»: con una tastiera fisica il campo non si sposta, e un doppio tocco fermava
    // la domanda appena mandata (un rischio segnalato dalla review di Aria).
    content()
    open()
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput(question)
    advance(300)
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    advance(96)
    assertTrue(exists(FluidAskAriaTags.Stop))
    compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
    advance(300)
    assertEquals("un decimo di secondo dopo l'invio «Ferma» non conta", FluidAriaState.Thinking, turn?.state)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    // Un attimo dopo sì: è un tocco voluto.
    advance(300)
    compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
    advance(600)
    assertEquals(null, turn)
    assertEquals(FluidAskAriaStage.Field, state.stage)
  }

  @Test fun `se l'app rifiuta l'invio il campo si sblocca col testo dentro`() {
    slow = true
    content()
    open()
    ask()
    assertEquals(FluidAskAriaStage.Working, state.stage)
    // Manca il sì, o non c'è PampAI: l'app non manda la domanda e lo dice alla superficie.
    act { release(requests.single().id) }
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("la persona non riscrive la domanda", question, state.draft)
    assertTrue(exists(FluidAskAriaTags.Send))
    // «Ferma» mentre l'invio aspetta: si chiude lì, senza rimettere il testo.
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    advance(600)
    compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
    advance(600)
    assertEquals(null, state.pending)
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("", state.draft)
  }

  // ---- gli stadi ----------------------------------------------------------------------------------------------------

  @Test fun `mandata la domanda restano il campo e la pillola e la pagina è libera`() {
    content()
    open()
    ask()
    assertEquals(listOf(question), sent)
    assertEquals("", state.draft)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertFalse("la tastiera scende da sola", state.keyboard)
    assertEquals("Sto pensando…", compose.onNodeWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.first()?.text)
    assertTrue("mentre lavora c'è Ferma", exists(FluidAskAriaTags.Stop))
    val dock = bounds(FluidAskAriaTags.Dock)
    assertTrue("campo e pillola stanno in 106 dp: ${dock.height / px}", dock.height / px <= 106.5f)
    assertEquals(1, marks())
    // La frase nuova prende il posto della vecchia: la riga resta una.
    set(tools())
    assertEquals(1, compose.onAllNodesWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals(LiveRegionMode.Polite, compose.onNodeWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
  }

  @Test fun `appena scrive la risposta compare nello stesso vetro del campo`() {
    content()
    open()
    ask()
    set(writing(40))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    assertFalse("la goccia è entrata nel campo", exists(FluidAskAriaTags.Pill))
    val glass = bounds(FluidAskAriaTags.Glass)
    val text = bounds(FluidAskAriaTags.AnswerText)
    val field = bounds(FluidAskAriaTags.Field)
    assertTrue("la risposta e la riga di scrittura stanno nello stesso vetro", glass.contains(text.center) && glass.contains(field.center))
    assertDp(8f, screen().bottom - glass.bottom, "il fondo del campo non si muove")
    val short = glass.height
    set(done())
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue("il vetro cresce col testo", bounds(FluidAskAriaTags.Glass).height > short)
    assertEquals(1, marks())
    assertEquals("Risposta di Aria", compose.onNodeWithTag(FluidAskAriaTags.Answer, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.PaneTitle))
  }

  @Test fun `la goccia e il campo sono due pezzi dello stesso vetro e la goccia non viene mai tagliata`() {
    // Review di Aria (Opus 1): erano due contenitori, e la goccia usciva ritagliata a mezzaluna. Ora è un pezzo dello
    // stesso contenitore del campo: quando arriva la risposta esce di scena intera, e ci pensa il piano a farla confluire.
    content()
    open()
    ask()
    set(tools())
    val full = bounds(FluidAskAriaTags.Pill).height
    assertDp(48f, full, "il bersaglio della goccia")
    // I due vetri, come li vede il piano: nello stesso contenitore, vicini abbastanza da essere un grappolo solo.
    val rest = FluidGlassContainerDiagnostics.lastRest.filter { it.id == "ask-aria-goccia" || it.id == "ask-aria-campo" }
    println("FUSIONE riposo: ${rest.map { "${it.id} grappolo di ${it.clusterSize}" }}")
    if (rest.isNotEmpty()) {
      assertEquals("la goccia e il campo sono pezzi dello stesso contenitore", setOf<Any?>("ask-aria-goccia", "ask-aria-campo"), rest.map { it.id }.toSet())
      assertTrue("e sono un grappolo solo: a 6 dp, sotto la distanza di fusione", rest.all { it.clusterSize == 2 })
    }
    val journeys = FluidGlassContainerDiagnostics.totalJourneys
    fun trace(frame: Int) {
      val pill = if (exists(FluidAskAriaTags.Pill)) bounds(FluidAskAriaTags.Pill) else null
      val glass = bounds(FluidAskAriaTags.Glass)
      println("TRACCIA fusione $frame goccia=${pill?.let { "${it.left / px},${it.top / px},${it.right / px},${it.bottom / px}" } ?: "-"} " +
        "campo=${glass.left / px},${glass.top / px},${glass.right / px},${glass.bottom / px} perla=${mark()?.let { "${it.x / px},${it.y / px}" } ?: "-"} " +
        "volo=${state.flying} stadio=${state.stage}")
    }
    trace(0)
    turn = writing(60)
    var least = full
    repeat(40) { frame ->
      advance(16)
      if (exists(FluidAskAriaTags.Pill)) least = minOf(least, bounds(FluidAskAriaTags.Pill).height)
      trace(frame + 1)
    }
    assertEquals("finché c'è, la goccia è intera (niente mezzaluna)", full / px, least / px, 0.6f)
    assertFalse(exists(FluidAskAriaTags.Pill))
    val flights = FluidGlassContainerDiagnostics.lastJourney
    println("FUSIONE viaggio: partiti ${FluidGlassContainerDiagnostics.totalJourneys - journeys}, $flights")
    if (FluidGlassContainerDiagnostics.totalJourneys > journeys) {
      assertTrue("la goccia confluisce nel campo: $flights", flights.any { it.fromId == "ask-aria-goccia" && it.mergesIntoId == "ask-aria-campo" })
    }
    assertEquals(1, marks())
  }

  @Test fun `la risposta si riduce a due righe e si riapre`() {
    turn = done()
    content()
    assertEquals("una risposta che c'era già non apre niente da sola", FluidAskAriaStage.Closed, state.stage)
    open()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertFalse("tornando su una risposta la tastiera non sale", state.keyboard)
    val open = bounds(FluidAskAriaTags.Glass).height
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Brief, state.stage)
    val brief = bounds(FluidAskAriaTags.Glass)
    assertTrue("due righe e il campo stanno in 130 dp: ${brief.height / px}", brief.height / px <= 130f && brief.height < open)
    assertDp(26f, bounds(FluidAskAriaTags.Mark).center.x - brief.left, "la Perla in testa al vetro, nel centro dell'angolo")
    assertDp(26f, bounds(FluidAskAriaTags.Mark).center.y - brief.top, "la Perla in testa al vetro, nel centro dell'angolo")
    compose.onNodeWithTag(FluidAskAriaTags.Brief).performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    compose.onNodeWithTag(FluidAskAriaTags.Close).performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals("la X dimentica la domanda", 1, closes)
  }

  @Test fun `una risposta arrivata insieme al tocco si apre senza tastiera`() {
    // Il tocco trova ancora «niente da leggere» e chiede la tastiera; nello stesso fotogramma arriva la risposta.
    content()
    turn = done()
    compose.runOnUiThread { state.onHome() }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertFalse("il fuoco chiesto in ritardo non rimette la tastiera", state.keyboard)
  }

  @Test fun `una domanda nuova mentre Aria scrive riparte dalla pillola e la vecchia non torna`() {
    // Review di Aria (Sol 4): la domanda nuova ereditava il pannello aperto di quella di prima.
    content()
    open()
    ask()
    val first = id
    set(writing(120))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    slow = true
    ask("Spiegami il passaggio finale")
    assertEquals(listOf(question, "Spiegami il passaggio finale"), sent)
    assertEquals("la domanda nuova non eredita il pannello della vecchia", FluidAskAriaStage.Working, state.stage)
    assertTrue("la goccia è rinata dal campo", exists(FluidAskAriaTags.Pill))
    assertFalse(exists(FluidAskAriaTags.Answer))
    assertDp(52f, bounds(FluidAskAriaTags.Glass).height, "il campo è tornato a una riga")
    // La prima scrive ancora per un attimo: il suo testo non deve tornare sullo schermo.
    set(FluidAskAriaTurn(first, question, FluidAriaState.Answering, answer = answer))
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertFalse("un aggiornamento tardivo della domanda sostituita non conta", exists(FluidAskAriaTags.AnswerText))
    // L'app accetta la nuova, e poi quella di prima finisce in ritardo: ancora niente.
    set(thinking("Spiegami il passaggio finale"))
    set(FluidAskAriaTurn(first, question, FluidAriaState.Done, answer = answer))
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertEquals("Sto pensando…", compose.onNodeWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.first()?.text)
    assertEquals(1, marks())
  }

  @Test fun `toccare la pagina rimpicciolisce tutto e resta solo il logo`() {
    content()
    open()
    ask()
    set(tools())
    compose.onNodeWithTag("pagina").performTouchInput { down(center); up() }
    advance(1200)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertFalse("il campo rientra", exists(FluidAskAriaTags.Dock))
    assertFalse("nessuna scritta di Aria da rimpicciolita", exists(FluidAskAriaTags.Status))
    assertEquals("un'Aria sola", 1, marks())
    assertTrue("la Perla è tornata al suo posto", bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
    val home = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
    assertEquals("lo stato lo dice TalkBack arrivando sul tasto", "Aria sta usando uno strumento", home.getOrNull(SemanticsProperties.StateDescription))
    // Review di Aria (Opus 8): mentre lavora non è un'area viva, se no interrompe la lettura della pagina a ogni passo.
    assertEquals("ma mentre lavora non si annuncia da solo", null, home.getOrNull(SemanticsProperties.LiveRegion))
    // Finisce mentre si usa l'app: cambia solo il logo, col cenno; niente ricompare.
    played.clear()
    set(done())
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertTrue(state.unread)
    assertEquals(1, state.nudges)
    assertFalse(exists(FluidAskAriaTags.Dock))
    val ready = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
    assertEquals("Aria: risposta pronta", ready.getOrNull(SemanticsProperties.StateDescription))
    assertEquals("la fine sì, si annuncia: una volta", LiveRegionMode.Polite, ready.getOrNull(SemanticsProperties.LiveRegion))
    assertEquals("la vibrazione della risposta pronta", listOf(FluidHapticEvent.ReplyReady), played)
    // Un tocco: torna la risposta col campo, senza tastiera.
    open()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    assertTrue(exists(FluidAskAriaTags.Field))
    assertFalse(state.keyboard)
    assertEquals(1, marks())
  }

  @Test fun `un errore mentre si naviga ha la sua vibrazione e si annuncia`() {
    // Review di Aria (Opus 9): un errore aveva la vibrazione e il cerchio di una risposta pronta.
    content()
    open()
    ask()
    set(tools())
    act { onPageInteraction() }
    played.clear()
    set(failed())
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals("la vibrazione dell'errore, non quella della risposta pronta", listOf(FluidHapticEvent.Error), played)
    assertTrue("e il cerchio è nel colore d'errore", state.nudgeFailed)
    val home = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
    assertEquals("Aria: qualcosa non è andato", home.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(LiveRegionMode.Polite, home.getOrNull(SemanticsProperties.LiveRegion))
  }

  @Test fun `quando la pagina non è più davanti la superficie si rimpicciolisce e lascia la finestra`() {
    // Review di Aria (Sol 5): un'altra scheda di `FluidTabPages`. La pagina resta composta, e teneva aperta la superficie
    // e ferma la finestra anche da nascosta.
    compose.runOnUiThread { compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN) }
    content(tabs = true)
    open()
    ask()
    set(writing(80))
    val mask = WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
    assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, compose.activity.window.attributes.softInputMode and mask)
    tab = "altra"
    advance(900)
    assertEquals("nascosta, la superficie è rimpicciolita", FluidAskAriaStage.Closed, state.stage)
    assertEquals("e la finestra torna com'era per la scheda che arriva",
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, compose.activity.window.attributes.softInputMode and mask)
    // La domanda resta alla goccia: tornando, un tocco riporta la risposta.
    set(done())
    tab = "aria"
    advance(900)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertTrue("finita mentre si guardava l'altra scheda: da vedere", state.unread)
    open()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.AnswerText))
  }

  @Test fun `alla ricreazione la risposta in due righe resta in due righe mentre l'app la ricollega`() {
    // Review di Aria (Sol 2): lo stato salvato tornava, la risposta no, e lo stadio si rimetteva al campo vuoto; quando
    // poi l'app la ricollegava si riapriva intera, come una domanda nuova.
    turn = done()
    content()
    open()
    act { brief() }
    assertEquals(FluidAskAriaStage.Brief, state.stage)
    val saved = registry.performSave()
    shown = false
    turn = null
    advance(64)
    registry = newRegistry(saved)
    // L'app ricreata sa che una risposta c'era e la sta rileggendo: lo dice.
    recovering = true
    shown = true
    advance(300)
    assertEquals("mentre l'app la ricollega lo stadio salvato resta", FluidAskAriaStage.Brief, state.stage)
    assertTrue("c'è il campo, con la goccia che aspetta sopra", exists(FluidAskAriaTags.Field) && exists(FluidAskAriaTags.Pill))
    assertFalse("senza la domanda non c'è niente da mostrare, e non compare un pannello vuoto", exists(FluidAskAriaTags.Brief))
    assertEquals(1, marks())
    turn = done()
    recovering = false
    advance(900)
    assertEquals("ricollegata, è dove la si era lasciata", FluidAskAriaStage.Brief, state.stage)
    assertTrue(exists(FluidAskAriaTags.Brief))
    assertEquals("e non c'è nessun cenno per una risposta già vista", 0, state.nudges)
    assertEquals(1, marks())
    // Se invece la risposta non c'è più, solo allora resta il campo.
    val lost = registry.performSave()
    shown = false
    turn = null
    advance(64)
    registry = newRegistry(lost)
    recovering = true
    shown = true
    advance(200)
    recovering = false
    advance(600)
    assertEquals(FluidAskAriaStage.Field, state.stage)
  }

  @Test fun `non ci sono mai due Perle nemmeno durante i passaggi`() {
    // Fotogramma per fotogramma, in ogni passaggio: mentre la Perla vola, mentre la goccia entra nel campo, e mentre «due
    // righe» e la risposta aperta si danno il cambio sovrapposte (lì, con la Perla dentro ognuna, per un attimo erano due).
    content()
    var most = 0
    fun watch(ms: Int) = repeat((ms + 15) / 16) {
      advance(16)
      most = maxOf(most, marks())
    }
    fun change(block: () -> Unit) {
      compose.runOnUiThread(block)
      Snapshot.sendApplyNotifications()
    }
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    watch(900)                                            // chiusa → campo: la Perla scende
    change { turn = thinking() }
    watch(900)                                            // campo → lavoro
    change { turn = writing(60) }
    watch(900)                                            // lavoro → risposta: la goccia entra nel campo, la Perla sale in testa
    change { turn = done() }
    watch(600)
    change { state.brief() }
    watch(900)                                            // risposta → due righe
    change { state.expand() }
    watch(900)                                            // due righe → risposta
    change { state.onPageInteraction() }
    watch(1200)                                           // → chiusa: la Perla torna al suo posto
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    watch(900)                                            // chiusa → risposta
    change { state.close() }
    watch(1200)
    assertEquals("mai due Perle, in nessun fotogramma", 1, most)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
  }

  @Test fun `c'è una Perla sola in ogni stadio`() {
    content()
    assertEquals("chiusa", 1, marks())
    open()
    assertEquals("campo", 1, marks())
    set(thinking())
    assertEquals("lavora", 1, marks())
    set(writing(60))
    assertEquals("scrive", 1, marks())
    set(done())
    assertEquals("risposta", 1, marks())
    act { brief() }
    assertEquals("due righe", 1, marks())
    act { onPageInteraction() }
    assertEquals("rimpicciolita", 1, marks())
  }

  // ---- il volo della Perla -------------------------------------------------------------------------------------------

  @Test fun `se la goccia cambia meta a metà volo non salta`() {
    // Review di Aria (Opus 4): il volo cancellato scriveva il posto vecchio, e quello nuovo ripartiva da lì: un salto.
    content()
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    val path = ArrayList<Offset>()
    repeat(7) { advance(16); mark()?.let(path::add) }
    // Ci si ripensa a metà volo: un tocco sulla pagina la rimanda al suo posto.
    compose.onNodeWithTag("pagina").performTouchInput { down(Offset(40f, 300f)); up() }
    repeat(70) { advance(16); mark()?.let(path::add) }
    val steps = path.zipWithNext { a, b -> (b - a).getDistance() / px }
    println("TRACCIA volo-ripensamento ${path.joinToString(" ") { "${it.x / px},${it.y / px}" }}")
    val worst = steps.maxOrNull() ?: 0f
    assertTrue("nessun salto: il passo più lungo è di $worst dp (${steps.map { it.toInt() }})", worst < 120f)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertFalse(state.flying)
    assertTrue("ed è tornata al suo posto", bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
    assertEquals(1, marks())
  }

  @Test fun `il volo della goccia arriva piano e si chiude appena è arrivata`() {
    // Review di Aria (Opus 5): la goccia arrivava a velocità piena (11 dp nell'ultimo passo a 120 Hz) e poi restava ferma
    // un quarto di secondo dentro il volo, finché la molla finiva la sua coda.
    content()
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    val path = ArrayList<Offset>()
    val flying = ArrayList<Boolean>()
    repeat(70) { advance(16); mark()?.let { path += it; flying += state.flying } }
    val end = path.last()
    val steps = path.zipWithNext { a, b -> (b - a).getDistance() / px }
    println("TRACCIA volo-arrivo ${path.joinToString(" ") { "${it.x / px},${it.y / px}" }}")
    val lastMove = steps.indexOfLast { it > 0.05f }
    assertTrue("l'ultimo passo è piccolo, la goccia frena: ${steps[lastMove]} dp (${steps.map { it.toInt() }})", steps[lastMove] < 3f)
    // Frena davvero: da metà strada in poi ogni passo è più corto di quello prima (entro un pixel).
    val peak = steps.indexOf(steps.max())
    val braking = steps.subList(peak, lastMove + 1)
    assertTrue("dopo il colmo rallenta sempre: ${braking.map { it.toInt() }}", braking.zipWithNext().all { (a, b) -> b <= a + 1.5f })
    // Arrivata (a meno di 1 dp dalla meta), il volo si chiude in pochi fotogrammi: non resta ferma dentro il volo.
    val arrived = path.indexOfFirst { (it - end).getDistance() / px < 1f }
    val closed = flying.indexOfFirst { !it }.let { if (it < 0) flying.size else it }
    assertTrue("il volo si chiude all'arrivo: arrivata al fotogramma $arrived, chiuso al $closed", abs(closed - arrived) <= 4)
  }

  // ---- gli errori ----------------------------------------------------------------------------------------------------

  @Test fun `un errore resta nella pillola con Riprova`() {
    content()
    open()
    set(thinking())
    set(FluidAskAriaTurn(id, question, FluidAriaState.Error, error = "Limite raggiunto", retryable = true))
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertEquals("Limite raggiunto", compose.onNodeWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.first()?.text)
    assertFalse("fallita, non c'è niente da fermare", exists(FluidAskAriaTags.Stop))
    compose.onNodeWithTag(FluidAskAriaTags.Retry, useUnmergedTree = true).performClick()
    advance(900)
    assertEquals(FluidAriaState.Thinking, turn?.state)
  }

  @Test fun `dopo una risposta lunga interrotta Riprova si vede senza scorrere`() {
    // Review di Aria (Sol 3): l'avviso e «Riprova» stavano in fondo allo scorrimento, sotto il testo parziale.
    content()
    open()
    ask()
    set(writing(200))
    val long = (answer + "\n\n").repeat(6)
    set(FluidAskAriaTurn(id, question, FluidAriaState.Answering, status = "Scrivo la risposta…", answer = long))
    val reading = bounds(FluidAskAriaTags.AnswerText)
    set(failed(long))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    val glass = bounds(FluidAskAriaTags.Glass)
    val notice = bounds(FluidAskAriaTags.Notice)
    val retry = bounds(FluidAskAriaTags.Retry)
    assertTrue("l'avviso è in vista dentro il pannello: $notice in $glass", notice.height > 20f * px && glass.contains(notice.center))
    assertTrue("«Riprova» è in vista, intero: $retry in $glass", retry.height > 20f * px && glass.contains(retry.center))
    assertTrue("sopra la riga di scrittura", notice.bottom <= bounds(FluidAskAriaTags.Field).top + 1f)
    // Il testo parziale resta dove si leggeva: l'avviso non lo fa scorrere.
    assertDp(0f, bounds(FluidAskAriaTags.AnswerText).top - reading.top, "il testo non si è mosso")
    assertEquals("l'errore è un'area viva: TalkBack lo dice, con le sue parole", 1,
      compose.onAllNodesWithText("Connessione interrotta", useUnmergedTree = true).fetchSemanticsNodes()
        .count { it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite })
    assertFalse("sotto un errore non c'è «Copia»", exists(FluidAskAriaTags.Copy))
    compose.onNodeWithTag(FluidAskAriaTags.Retry, useUnmergedTree = true).performClick()
    advance(900)
    assertEquals(FluidAriaState.Thinking, turn?.state)
  }

  @Test fun `un errore non si annuncia come risposta pronta e la risposta sì`() {
    // Review di Aria (Opus 2): TalkBack diceva «Risposta pronta. Non riesco a raggiungere PampAI», e poi l'errore di nuovo.
    val manager = compose.activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
    shadowOf(manager).setEnabledAccessibilityServiceList(listOf(android.accessibilityservice.AccessibilityServiceInfo()))
    fun said(): List<String> = shadowOf(manager).sentAccessibilityEvents
      .filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }.flatMap { it.text }.map { it.toString() }
    content()
    open()
    ask()
    set(tools())
    set(FluidAskAriaTurn(id, question, FluidAriaState.Error, error = "Non riesco a raggiungere PampAI", retryable = true))
    assertTrue("nessun annuncio di «Risposta pronta» per un errore: ${said()}", said().none { it.startsWith("Risposta pronta") })
    // L'errore lo dice la sua riga, che è un'area viva: una volta, con le sue parole.
    assertEquals(LiveRegionMode.Polite, compose.onNodeWithTag(FluidAskAriaTags.Status, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
    // Una risposta vera sì, una volta sola.
    compose.onNodeWithTag(FluidAskAriaTags.Retry, useUnmergedTree = true).performClick()
    advance(600)
    set(writing(60))
    set(done())
    set(done().copy(workMillis = 7000))
    assertEquals("la risposta pronta si annuncia una volta: ${said()}", 1, said().count { it.startsWith("Risposta pronta. Perché il 5½") })
  }

  @Test fun `la goccia sopra il campo ha un nome per TalkBack`() {
    // Review di Aria (Opus 3): senza la frase era un pulsante senza nome.
    content()
    open()
    // F9.16d: senza la frase la goccia è il logo, col nome di Aria; il tocco comincia una chat nuova.
    val idle = compose.onNodeWithTag(FluidAskAriaTags.Logo).fetchSemanticsNode().config
    assertEquals("a riposo dice chi è", "Aria", idle.getOrNull(SemanticsProperties.ContentDescription)?.first())
    assertEquals("Nuova chat", idle.getOrNull(SemanticsActions.OnClick)?.label)
    // Con la frase accanto il nome è la frase: non si sente due volte.
    set(tools())
    val working = compose.onNodeWithTag(FluidAskAriaTags.Pill).fetchSemanticsNode().config
    assertEquals(null, working.getOrNull(SemanticsProperties.ContentDescription))
    assertEquals("Mostra i passaggi", working.getOrNull(SemanticsActions.OnClick)?.label)
  }

  @Test fun `toccare la pillola mentre lavora apre i passaggi svolti`() {
    content()
    open()
    set(tools())
    compose.onNodeWithTag(FluidAskAriaTags.Pill).performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.Answer))
    assertFalse("non ha ancora scritto niente", exists(FluidAskAriaTags.AnswerText))
  }

  @Test fun `Ferma mentre scrive lascia il campo a una riga`() {
    content()
    open()
    ask()
    set(writing(120))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue("mentre scrive il vetro è cresciuto", bounds(FluidAskAriaTags.Glass).height / px > 100f)
    // «Ferma»: l'app dimentica la domanda.
    set(null)
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertFalse(exists(FluidAskAriaTags.Answer))
    assertDp(52f, bounds(FluidAskAriaTags.Glass).height, "resta la capsula a una riga")
    assertDp(8f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "a 8 dp dal fondo")
    assertTrue("e la goccia torna sopra il campo", exists(FluidAskAriaTags.Pill))
    assertEquals(1, marks())
  }

  // ---- sotto la risposta ----------------------------------------------------------------------------------------------

  @Test fun `sotto la risposta ci sono Copia e la capsula PampAI`() {
    // Review di Aria (Opus 12): «Continua in PampAI» era la sola freccia, un «apri fuori» qualunque.
    turn = done()
    content()
    open()
    assertTrue(exists(FluidAskAriaTags.Copy))
    val chip = compose.onNodeWithTag(FluidAskAriaTags.Continue).fetchSemanticsNode()
    assertEquals("la capsula dice dove porta", 1, compose.onAllNodesWithText("PampAI", useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals("Continua in PampAI", chip.config.getOrNull(SemanticsProperties.ContentDescription)?.first())
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("sta nel vetro della risposta, sopra la riga di scrittura", glass.contains(chip.boundsInRoot.center) && chip.boundsInRoot.bottom <= bounds(FluidAskAriaTags.Field).top)
  }

  @Test fun `ogni riga piccola ha il suo esito e la spunta non copre un'azione incerta`() {
    // Review di Aria (Sol 9): una ricevuta non confermata prendeva la spunta di una cosa fatta.
    turn = done().copy(notes = listOf(
      FluidAskAriaNote("Aggiunto al calendario", FluidAskAriaNoteKind.Done),
      FluidAskAriaNote("Aria ha letto la pagina", FluidAskAriaNoteKind.Info),
      FluidAskAriaNote("Da verificare nel calendario", FluidAskAriaNoteKind.Uncertain),
      FluidAskAriaNote("Il promemoria non è stato creato", FluidAskAriaNoteKind.Failed),
    ))
    content()
    open()
    for (text in listOf("Aggiunto al calendario", "Aria ha letto la pagina", "Da verificare nel calendario", "Il promemoria non è stato creato")) {
      assertEquals(text, 1, compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size)
    }
    // L'esito è un argomento obbligato: una riga senza esito non compila più (era `Done` di serie).
    assertNotEquals(FluidAskAriaNoteKind.Done, FluidAskAriaNote("x", FluidAskAriaNoteKind.Uncertain).kind)
  }

  // ---- «Riduci movimento» ---------------------------------------------------------------------------------------------

  @Test fun `con Riduci movimento il tasto del campo cambia subito e niente si sposta`() {
    // Review di Aria (Sol 7 e Opus 10): il tasto fra microfono, Invia e Ferma sfumava lo stesso; il campo e la goccia
    // comparivano di colpo. Ora il tasto cambia subito, e il resto sfuma breve senza spostarsi.
    reduced = true
    content()
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(32)
    val first = bounds(FluidAskAriaTags.Glass)
    assertDp(8f, screen().bottom - first.bottom, "il campo è già al suo posto dal primo fotogramma: non sale")
    assertEquals("la Perla non vola: compare sopra il campo", 1, marks())
    assertFalse(state.flying)
    advance(600)
    assertEquals(first, bounds(FluidAskAriaTags.Glass))
    assertTrue(exists(FluidAskAriaTags.Voice))
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("P")
    advance(48)
    assertTrue(exists(FluidAskAriaTags.Send))
    assertFalse("il microfono non resta a sfumare sotto Invia", exists(FluidAskAriaTags.Voice))
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    advance(48)
    assertTrue(exists(FluidAskAriaTags.Stop))
    assertFalse(exists(FluidAskAriaTags.Send))
    // La risposta: la goccia sfuma (ha un vetro suo, non viene ritagliata) e il pannello compare alla sua misura.
    set(writing(60))
    assertFalse(exists(FluidAskAriaTags.Pill))
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    assertEquals(1, marks())
  }

  // ---- il tetto, il testo grande, l'orizzontale, il tablet ---------------------------------------------------------

  @Test fun `la risposta non passa mai sopra la barra di stato nemmeno con la tastiera`() {
    turn = done().copy(answer = (answer + "\n\n").repeat(6))
    content()
    open()
    var glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("aperta è alta al più il 60% dello schermo più il campo: ${glass.height / px}", glass.height / px <= 780 * 0.6f + 53f)
    insets(imeDp = 300)
    glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("con la tastiera resta sotto il bordo alto: ${glass.top / px}", glass.top / px >= 7.5f)
    assertDp(308f, screen().bottom - glass.bottom, "e a 8 dp dalla tastiera")
    assertTrue("la riga di scrittura resta nel vetro", glass.contains(bounds(FluidAskAriaTags.Field).center))
  }

  @Test fun `col testo al 200 per cento niente esce dallo schermo e Invia resta intero`() {
    content(fontScale = 2f)
    open()
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("Perché")
    advance(600)
    assertDp(48f, bounds(FluidAskAriaTags.Send).width, "Invia largo 48 dp")
    assertDp(48f, bounds(FluidAskAriaTags.Send).height, "Invia alto 48 dp")
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    advance(900)
    set(tools())
    val pill = bounds(FluidAskAriaTags.Pill)
    assertTrue("la pillola sta nello schermo: $pill", pill.left >= 0f && pill.right <= screen().right)
    assertTrue("e sopra il campo", pill.bottom <= bounds(FluidAskAriaTags.Glass).top + 1f)
    assertTrue("la Perla resta nella pillola", pill.contains(bounds(FluidAskAriaTags.Mark).center))
    set(done())
    insets(imeDp = 300)
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("la risposta sta sotto il bordo alto: ${glass.top / px}", glass.top / px >= 7.5f)
    assertDp(308f, screen().bottom - glass.bottom, "il campo a 8 dp dalla tastiera")
  }

  /**
   * Il modo della tastiera che il `ViewRootImpl` manda al window manager (la sua copia `mWindowAttributes`): è quello che
   * decide se la finestra si sposta, e non sempre è quello della `Window`.
   */
  private fun sentAdjust(): Int {
    var mode = 0
    compose.runOnUiThread {
      val viewRoot = compose.activity.window.decorView.parent
      val field = viewRoot.javaClass.getDeclaredField("mWindowAttributes").apply { isAccessible = true }
      mode = (field.get(viewRoot) as WindowManager.LayoutParams).softInputMode
    }
    return mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
  }

  /**
   * L'app lascia il primo piano e ci torna: l'attività va in pausa, Android nasconde la vista radice della finestra, poi
   * la rimostra (`ActivityThread.updateVisibility`) e l'attività riprende.
   */
  private fun awayAndBack() {
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
    compose.runOnUiThread { compose.activity.window.decorView.visibility = View.INVISIBLE }
    advance(100)
    compose.runOnUiThread { compose.activity.window.decorView.visibility = View.VISIBLE }
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    advance(100)
  }

  @Test fun `al 200 per cento il campo ripreso dopo che l'app è tornata in primo piano non conta la tastiera due volte`() {
    // Un'Activity Compose di serie: nessun modo dichiarato, e Android sceglie da sé quello che sposta la finestra.
    content(fontScale = 2f)
    assertEquals("la premessa", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, sentAdjust())
    open()
    insets(imeDp = 300, navigationDp = 48)
    assertEquals("col campo la finestra non si sposta", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, sentAdjust())
    assertDp(308f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "il campo a 8 dp dalla tastiera")
    // La tastiera giù (il tasto indietro del sistema): il campo resta aperto, senza fuoco.
    insets(imeDp = 0, navigationDp = 48)
    assertTrue(state.isOpen)
    assertFalse("la tastiera chiusa dal sistema: la superficie lo sa", state.keyboard)
    awayAndBack()
    assertEquals("tornata in primo piano, la finestra non è di nuovo in adjustPan: si sposterebbe mentre il campo sale da sé",
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, sentAdjust())
    // Si ridà il fuoco al campo già aperto e si scrive una lettera, come sul tablet.
    compose.onNodeWithTag(FluidAskAriaTags.Field).performClick()
    advance(300)
    assertTrue("il tocco sul campo ridà il fuoco", state.keyboard)
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("a")
    insets(imeDp = 300, navigationDp = 48)
    assertEquals("e nemmeno con la tastiera su", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, sentAdjust())
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(308f, screen().bottom - glass.bottom, "il campo a 8 dp dalla tastiera, una volta sola")
    val send = bounds(FluidAskAriaTags.Send)
    assertDp(48f, send.width, "Invia largo 48 dp")
    assertTrue("Invia sta nel vetro: $send in $glass", glass.contains(send.topLeft) && glass.contains(send.bottomRight - Offset(1f, 1f)))
    // Rimpicciolita, il campo non tiene più la finestra; riaperta, la tiene di nuovo.
    act { onPageInteraction() }
    awayAndBack()
    open()
    assertEquals("riaperta dopo un altro giro, la finestra è di nuovo ferma",
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, sentAdjust())
  }

  @Test @Config(qualifiers = "it-rIT-w780dp-h360dp-land-xhdpi")
  fun `in orizzontale la superficie è larga al più 520 e con la tastiera resta la goccia`() {
    turn = done()
    content()
    open()
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(520f, glass.width, "larga 520 dp")
    assertDp(0f, glass.center.x - screen().center.x, "al centro")
    assertTrue("sotto il bordo alto: ${glass.top / px}", glass.top / px >= 7.5f)
    insets(imeDp = 200)
    advance(900)
    assertTrue("160 dp sopra la tastiera non bastano per la risposta", state.squeezed)
    assertFalse("con la tastiera non c'è posto per la risposta", exists(FluidAskAriaTags.Answer))
    assertTrue("resta la goccia", exists(FluidAskAriaTags.Pill))
    assertEquals(1, marks())
    assertDp(52f, bounds(FluidAskAriaTags.Glass).height, "e il campo a una riga")
    assertDp(208f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "a 8 dp dalla tastiera")
    assertEquals("la goccia in orizzontale dice che c'è una risposta", "Aria: risposta pronta",
      compose.onNodeWithTag(FluidAskAriaTags.Logo).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.first())
    // Giù la tastiera, il posto torna: la risposta riappare nel vetro del campo e la Perla torna in testa.
    insets(imeDp = 0)
    advance(900)
    assertFalse(state.squeezed)
    assertTrue("senza tastiera la risposta torna", exists(FluidAskAriaTags.AnswerText))
    assertFalse(exists(FluidAskAriaTags.Pill))
    assertEquals(1, marks())
  }

  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi")
  fun `su tablet la superficie è larga al più 520 e sta al centro`() {
    content()
    open()
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(520f, glass.width, "larga 520 dp")
    assertDp(0f, glass.center.x - screen().center.x, "al centro")
    assertDp(8f, screen().bottom - glass.bottom, "a 8 dp dal fondo")
  }

  // ---- F9.16c: le scelte di Alessio del 30 novembre -----------------------------------------------------------------

  /** Un nodo che dice di essere vetro tinto (la chiave di `FluidTintedGlass.kt`), lui o uno dei suoi figli. */
  private fun tinted(node: SemanticsNode): Boolean =
    node.config.any { it.key.name == "FluidTintedGlass" } || node.children.any { tinted(it) }

  /** Il dito giù in [start] (coordinate dello schermo), poi [steps] passi da [stepDp] in giù (o di lato), uno a fotogramma. */
  private fun finger(start: Offset, steps: Int, stepDp: Float, sideways: Boolean = false, periodMillis: Long = 16) {
    val screen = compose.onNodeWithTag("schermo")
    screen.performTouchInput { down(start) }
    advance(16)
    repeat(steps) {
      screen.performTouchInput { moveBy(if (sideways) Offset(stepDp * px, 0f) else Offset(0f, stepDp * px), periodMillis) }
      advance(16)
    }
  }

  /** Il dito fermo per qualche fotogramma: così al rilascio non c'è slancio, e conta solo la strada fatta. */
  private fun hold(frames: Int = 8) {
    repeat(frames) {
      compose.onNodeWithTag("schermo").performTouchInput { moveBy(Offset.Zero, 16) }
      advance(16)
    }
  }

  private fun lift() {
    compose.onNodeWithTag("schermo").performTouchInput { up() }
    advance(16)
  }

  /** Lo scarto del tocco del dispositivo, in dp: quanto il dito si muove prima che il gesto cominci (in Robolectric 16). */
  private val slopDp: Float get() = ViewConfiguration.get(root.context).scaledTouchSlop / px

  @Test fun `Invia è vetro tinto come il tasto del campo dei messaggi`() {
    // Scelta 1: un tasto solo in tutto il sistema. Era un disco pieno d'accento, diverso da «Invia» di PampAI.
    content()
    open()
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("Perché")
    advance(600)
    val send = compose.onNodeWithTag(FluidAskAriaTags.Send, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("«Invia» è il disco di vetro tinto di FluidSendKey, non un disco pieno", tinted(send))
    assertDp(48f, send.boundsInRoot.width, "bersaglio tattile da 48 dp")
    assertDp(48f, send.boundsInRoot.height, "tondo")
    assertEquals("Invia", send.config.getOrNull(SemanticsProperties.ContentDescription)?.first())
  }

  @Test fun `trascinata in giù la superficie segue il dito e sotto la soglia torna su`() {
    // Scelta 3: il gesto. Sulla base la superficie non si muoveva.
    content()
    open()
    val rest = bounds(FluidAskAriaTags.Glass)
    val markRest = mark()!!
    finger(bounds(FluidAskAriaTags.Add).center, steps = 10, stepDp = 4f)          // 40 dp in 160 ms: piano
    val pulled = bounds(FluidAskAriaTags.Glass)
    val down = (pulled.top - rest.top) / px
    assertEquals("il campo segue il dito passo per passo: 40 dp meno lo scarto del tocco", 40f - slopDp, down, 0.6f)
    assertDp(down, mark()!!.y - markRest.y, "e la goccia scende con lui")
    assertDp(52f, pulled.height, "senza cambiare misura")
    assertEquals(FluidAskAriaStage.Field, state.stage)
    hold()
    lift()
    advance(900)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - rest.top, "lasciata sotto la soglia torna al suo posto")
    assertEquals("e resta aperta", FluidAskAriaStage.Field, state.stage)
  }

  @Test fun `trascinata oltre la soglia si rimpicciolisce nella goccia e la risposta resta`() {
    content()
    open()
    ask()
    set(done())
    assertEquals(FluidAskAriaStage.Open, state.stage)
    val glass = bounds(FluidAskAriaTags.Glass)
    // Dalla testa della risposta (la domanda), che non è un tasto e non scorre.
    finger(Offset(glass.center.x, glass.top + 26f * px), steps = 12, stepDp = 9f)  // 108 dp in 192 ms: 560 dp al secondo
    assertDp(108f - slopDp, bounds(FluidAskAriaTags.Glass).top - glass.top, "la risposta segue il dito passo per passo")
    assertEquals("finché il dito è giù non succede altro", FluidAskAriaStage.Open, state.stage)
    hold()
    lift()
    advance(1500)
    assertEquals("oltre la soglia si rimpicciolisce", FluidAskAriaStage.Closed, state.stage)
    assertFalse(exists(FluidAskAriaTags.Dock))
    assertEquals("una Perla sola, tornata al suo posto", 1, marks())
    assertTrue(bounds(FluidAskAriaTags.Home).contains(mark()!!))
    assertEquals("la risposta non si perde: non è la X", FluidAriaState.Done, turn?.state)
    assertEquals(0, closes)
    // Un tocco sulla goccia la riporta, al suo posto.
    open()
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    assertDp(8f, screen().bottom - bounds(FluidAskAriaTags.Glass).bottom, "riaperta è a 8 dp dal fondo, non dov'era stata lasciata")
  }

  @Test fun `un colpo veloce in giù la rimpicciolisce anche sotto la soglia`() {
    content()
    open()
    ask()
    set(done())
    val glass = bounds(FluidAskAriaTags.Glass)
    // 48 dp in 32 ms, cioè 1500 dp al secondo, e meno strada della soglia (48 meno lo scarto del tocco). Tutto in un colpo
    // solo: a orologio fermo il tempo degli eventi segue i fotogrammi, e un passo a fotogramma non è mai «veloce».
    assertTrue(48f - slopDp < FluidAskAriaDefaults.PullTravel.value)
    compose.onNodeWithTag("schermo").performTouchInput {
      down(Offset(glass.center.x, glass.top + 26f * px))
      repeat(4) { moveBy(Offset(0f, 12f * px), 8) }
      up()
    }
    advance(1500)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals(FluidAriaState.Done, turn?.state)
  }

  @Test fun `la risposta lunga scorre prima lei e solo in cima la superficie segue il dito`() {
    // Come i fogli di iOS: il gesto non ruba lo scorrimento della risposta.
    content()
    open()
    ask()
    set(FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = (answer + "\n\n").repeat(5), workMillis = 6000))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    fun textTop() = compose.onNodeWithTag(FluidAskAriaTags.AnswerText, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
    val glass = bounds(FluidAskAriaTags.Glass)
    val top = textTop()
    val inside = Offset(glass.center.x, glass.center.y)
    // Si scorre la risposta di 150 dp (il dito sale): la superficie resta ferma.
    finger(inside, steps = 10, stepDp = -15f)
    hold()
    lift()
    advance(600)
    val scrolled = (top - textTop()) / px
    assertTrue("la risposta è scorsa di $scrolled dp", scrolled > 100f)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - glass.top, "e la superficie non si è mossa")
    // Il dito scende di 60 dp: scorre la risposta, non la superficie.
    finger(inside, steps = 6, stepDp = 10f)
    assertTrue("la risposta torna giù col dito", (top - textTop()) / px < scrolled - 30f)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - glass.top, "la superficie resta ferma finché la risposta non è in cima")
    // Ancora giù, oltre la cima: adesso è la superficie che segue.
    repeat(16) {
      compose.onNodeWithTag("schermo").performTouchInput { moveBy(Offset(0f, 10f * px), 16) }
      advance(16)
    }
    assertDp(0f, top - textTop() + (bounds(FluidAskAriaTags.Glass).top - glass.top), "la risposta è in cima")
    val down = (bounds(FluidAskAriaTags.Glass).top - glass.top) / px
    assertTrue("in cima la superficie segue il dito: scesa di $down dp", down > 20f)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    // Si torna su col dito prima di lasciare: la superficie risale prima che la risposta scorra.
    repeat(12) {
      compose.onNodeWithTag("schermo").performTouchInput { moveBy(Offset(0f, -10f * px), 16) }
      advance(16)
    }
    hold()
    lift()
    advance(900)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - glass.top, "riportata su col dito resta aperta, al suo posto")
    assertEquals(FluidAskAriaStage.Open, state.stage)
  }

  @Test fun `dalla testa della risposta si trascina anche quando la risposta è scorsa`() {
    // La testa non scorre: da lì il gesto è sempre della superficie, come dalla maniglia di un foglio. E la risposta
    // resta dov'era stata scorsa.
    content()
    open()
    ask()
    set(FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = (answer + "\n\n").repeat(5), workMillis = 6000))
    fun textTop() = compose.onNodeWithTag(FluidAskAriaTags.AnswerText, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
    val glass = bounds(FluidAskAriaTags.Glass)
    val top = textTop()
    finger(glass.center, steps = 10, stepDp = -10f)
    hold()
    lift()
    advance(600)
    val scrolled = (top - textTop()) / px
    assertTrue("la risposta è scorsa di $scrolled dp", scrolled > 50f)
    finger(Offset(glass.center.x, glass.top + 26f * px), steps = 10, stepDp = 5f)
    val down = (bounds(FluidAskAriaTags.Glass).top - glass.top) / px
    assertEquals("dalla testa la superficie segue il dito", 50f - slopDp, down, 0.6f)
    assertDp(scrolled, top + down * px - textTop(), "e la risposta resta dov'era stata scorsa")
    hold()
    lift()
    advance(900)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - glass.top, "lasciata sotto la soglia torna su")
    assertEquals(FluidAskAriaStage.Open, state.stage)
  }

  @Test fun `in testa alla risposta la Perla è contenuto del vetro del campo e resta dentro mentre la risposta cresce`() {
    // Dal tablet (R12): mentre la risposta cresceva la Perla sporgeva per un attimo sopra il bordo del campo, poi
    // rientrava. Stava sopra i vetri, posata dalla misura, mentre il vetro e il suo contenuto li disegna il piano (un
    // fotogramma dopo, o con la sua molla mentre la goccia confluisce). Ora in testa alla risposta è contenuto del vetro
    // del campo: il piano la disegna col vetro. Al PC il vetro vero non si vede: qui si prova che la Perla è dentro il
    // vetro nell'albero e nella misura, a ogni fotogramma della crescita.
    content()
    open()
    ask()
    set(tools())
    fun within(node: SemanticsNode): Boolean =
      node.config.getOrNull(SemanticsProperties.TestTag) == FluidAskAriaTags.Mark || node.children.any { within(it) }
    fun glassNode() = compose.onNodeWithTag(FluidAskAriaTags.Glass, useUnmergedTree = true).fetchSemanticsNode()
    assertFalse("nella goccia sopra il campo la Perla sta sopra il vetro, non dentro", within(glassNode()))
    var checked = 0
    var landed = 0
    var chars = 8
    while (chars <= answer.length) {
      // La risposta arriva a pezzi: qualche carattere a fotogramma, come quando Aria scrive.
      turn = writing(chars)
      Snapshot.sendApplyNotifications()
      advance(16)
      // Dal secondo fotogramma dopo l'atterraggio: nel primo la composizione sta ancora passando la Perla dal volo al suo
      // posto in testa alla risposta (nello stesso punto dello schermo).
      landed = if (state.markPlace == AskAriaMarkPlace.Header && !state.flying) landed + 1 else 0
      if (landed >= 2) {
        val glass = bounds(FluidAskAriaTags.Glass)
        val perla = bounds(FluidAskAriaTags.Mark)
        assertTrue("a $chars caratteri la Perla è contenuto del vetro del campo", within(glassNode()))
        assertTrue("a $chars caratteri la Perla sta tutta dentro il vetro: $perla in $glass",
          perla.top >= glass.top && perla.bottom <= glass.bottom && perla.left >= glass.left && perla.right <= glass.right)
        assertDp(26f, perla.center.y - glass.top, "col centro a 26 dp dal bordo alto: il centro dell'angolo del vetro")
        checked++
      }
      chars += 3
    }
    assertTrue("la crescita è stata guardata fotogramma per fotogramma ($checked)", checked > 20)
    assertEquals("una Perla sola", 1, marks())
    set(done())
    assertTrue(within(glassNode()))
    // In due righe è la stessa, allo stesso posto.
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(900)
    assertTrue(exists(FluidAskAriaTags.Brief))
    assertTrue(within(glassNode()))
    assertEquals(1, marks())
  }

  @Test fun `con Riduci movimento la superficie segue il dito e lasciata torna subito`() {
    reduced = true
    content()
    open()
    val rest = bounds(FluidAskAriaTags.Glass)
    finger(bounds(FluidAskAriaTags.Add).center, steps = 10, stepDp = 4f)
    assertDp(40f - slopDp, bounds(FluidAskAriaTags.Glass).top - rest.top, "seguire il dito non è un'animazione: vale anche qui")
    lift()
    advance(48)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - rest.top, "lasciata torna al suo posto senza molla")
    assertEquals(FluidAskAriaStage.Field, state.stage)
  }

  @Test fun `un trascinamento di lato non sposta la superficie e nessuna zona è tolta ai gesti di sistema`() {
    // Il gesto è solo verticale, e la superficie non chiede al sistema di cederle i bordi: il gesto «indietro» dal bordo
    // e quello dal fondo restano del sistema.
    content()
    open()
    ask()
    set(done())
    val glass = bounds(FluidAskAriaTags.Glass)
    finger(Offset(glass.center.x, glass.top + 26f * px), steps = 10, stepDp = 8f, sideways = true)
    assertDp(0f, bounds(FluidAskAriaTags.Glass).top - glass.top, "di lato non si muove")
    lift()
    advance(600)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    finger(Offset(glass.center.x, glass.top + 26f * px), steps = 6, stepDp = 6f)
    lift()
    advance(900)
    assertTrue("nessun riquadro escluso dai gesti di sistema", ViewCompat.getSystemGestureExclusionRects(root).isEmpty())
  }

  @Test fun `un tocco sul vetro dove non ci sono tasti non rimpicciolisce la superficie`() {
    // Trovato scrivendo il gesto: la testa della risposta (la domanda) non aveva niente che prendesse il tocco, che
    // passava alla pagina sotto e rimpiccioliva la superficie. Sulla base tre prove del gesto cadevano per questo, già
    // al primo tocco. Ora il vetro prende i suoi tocchi.
    content()
    open()
    ask()
    set(done())
    val glass = bounds(FluidAskAriaTags.Glass)
    compose.onNodeWithTag("schermo").performTouchInput { down(Offset(glass.center.x, glass.top + 26f * px)) }
    advance(16)
    compose.onNodeWithTag("schermo").performTouchInput { up() }
    advance(900)
    assertEquals("toccata sulla domanda resta aperta", FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    // La pagina, fuori dal vetro, rimpicciolisce come sempre.
    compose.onNodeWithTag("pagina").performTouchInput { down(Offset(40f, 300f)); up() }
    advance(900)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
  }

  @Test fun `le tracce del gesto per le tavole`() {
    // Scrive, fotogramma per fotogramma, il dito, la superficie e lo scorrimento della risposta (in dp): la tavola del
    // gesto si disegna da qui (`strumenti/f9p16c/tavole_c.py`).
    content()
    open()
    ask()
    set(FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = (answer + "\n\n").repeat(5), workMillis = 6000))
    fun textTop() = compose.onNodeWithTag(FluidAskAriaTags.AnswerText, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
    val rest = bounds(FluidAskAriaTags.Glass)
    val top = textTop()
    val screen = compose.onNodeWithTag("schermo")
    var finger = 0f
    var touching = false
    val lines = ArrayList<String>()
    fun sample() {
      val there = exists(FluidAskAriaTags.Glass) && exists(FluidAskAriaTags.AnswerText)
      val down = if (there) (bounds(FluidAskAriaTags.Glass).top - rest.top) / px else Float.NaN
      val scrolled = if (there) (top + down * px - textTop()) / px else Float.NaN
      lines += String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f,%d", finger, down, scrolled, if (touching) 1 else 0)
    }
    fun move(dy: Float, frames: Int) = repeat(frames) {
      screen.performTouchInput { moveBy(Offset(0f, dy * px), 16) }
      finger += dy
      advance(16)
      sample()
    }
    fun wait(frames: Int) = repeat(frames) {
      advance(16)
      sample()
    }
    fun start(at: Offset) {
      finger = 0f
      lines.clear()
      touching = true
      screen.performTouchInput { down(at) }
      advance(16)
      sample()
    }
    val head = Offset(rest.center.x, rest.top + 26f * px)
    // 1 · Sotto la soglia: giù di 48 dp dalla testa della risposta, fermo, lasciato. Torna su.
    start(head)
    move(4f, 12)
    move(0f, 8)
    screen.performTouchInput { up() }
    touching = false
    wait(44)
    println("TRACCIA gesto-ritorno " + lines.joinToString(" "))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    // 2 · La risposta lunga: il dito sale di 150 dp (scorre lei), poi scende di 150 (prima scorre lei, in cima scende la
    // superficie), fermo, lasciato sotto la soglia. Torna su.
    start(rest.center)
    move(-10f, 15)
    move(0f, 8)
    move(10f, 15)
    move(0f, 8)
    screen.performTouchInput { up() }
    touching = false
    wait(44)
    println("TRACCIA gesto-risposta " + lines.joinToString(" "))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    // 3 · Oltre la soglia: giù di 108 dp dalla testa, fermo, lasciato. Si rimpicciolisce nella goccia.
    start(head)
    move(9f, 12)
    move(0f, 8)
    screen.performTouchInput { up() }
    touching = false
    wait(60)
    println("TRACCIA gesto-rimpicciolita " + lines.joinToString(" "))
    assertEquals(FluidAskAriaStage.Closed, state.stage)
  }

  // ---- la goccia spenta (F9.17, la richiesta E-17 di Pampa Archive) ------------------------------------------------

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(600)
  }

  private fun tapHome() {
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(700)
  }

  private fun texts(part: String): Int = compose.onAllNodesWithText(part, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size

  @Test fun `spenta la goccia resta al suo posto e al tocco mostra la riga e l'azione al posto del campo`() {
    unavailable = FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI") { actions++ }
    content()
    val window = compose.activity.window
    val mode = window.attributes.softInputMode
    // Spenta, non nascosta: il tasto c'è, la Perla c'è, e il tasto dice perché.
    assertEquals("un'Aria sola, al suo posto", 1, marks())
    assertTrue(bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
    val home = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
    assertEquals("Chiedi ad Aria", home.getOrNull(SemanticsProperties.ContentDescription)?.first())
    assertEquals("TalkBack sente la ragione arrivando sul tasto", "PampAI non c'è", home.getOrNull(SemanticsProperties.StateDescription))
    assertEquals("Mostra perché", homeAction())
    assertFalse(exists(FluidAskAriaTags.Unavailable))
    tapHome()
    assertFalse("il campo non si apre", state.isOpen)
    assertFalse(exists(FluidAskAriaTags.Field))
    assertFalse("la tastiera non sale", state.keyboard)
    assertEquals("e la finestra non cambia modo: non c'è un campo", mode, window.attributes.softInputMode)
    // La riga, dove sarebbe comparso il campo: 16 dp dai lati, 8 dal fondo, alta almeno 52.
    val row = bounds(FluidAskAriaTags.Unavailable)
    assertDp(8f, screen().bottom - row.bottom, "la riga a 8 dp dal fondo")
    assertDp(16f, row.left, "a 16 dp dal bordo sinistro")
    assertDp(16f, screen().right - row.right, "a 16 dp dal bordo destro")
    assertTrue("alta almeno quanto il campo: ${row.height / px}", row.height / px >= 51.5f)
    assertEquals(1, texts("PampAI non c'è"))
    val action = bounds(FluidAskAriaTags.UnavailableAction)
    assertTrue("l'azione sta dentro la riga, a destra: $action in $row", row.contains(action.topLeft) && row.contains(action.bottomRight - Offset(1f, 1f)) && action.center.x > row.center.x)
    assertEquals("Nascondi il motivo", homeAction())
    assertEquals("la Perla resta al suo posto: non scende", 1, marks())
    assertTrue(bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
    compose.onNodeWithTag(FluidAskAriaTags.UnavailableAction).performClick()
    advance(300)
    assertEquals("il tasto fa l'azione dell'app", 1, actions)
    assertTrue("niente è partito verso l'app", sent.isEmpty())
    tapHome()
    assertFalse("un altro tocco sulla goccia toglie la riga", exists(FluidAskAriaTags.Unavailable))
  }

  @Test fun `la riga del perché se ne va toccando la pagina e con l'indietro, e un tocco sulla riga non la toglie`() {
    unavailable = FluidAskAriaUnavailable("Aria non legge i file della cartella sicura")
    content()
    tapHome()
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    assertFalse("senza niente da fare non c'è un tasto", exists(FluidAskAriaTags.UnavailableAction))
    // Un tocco sulla riga è suo: non passa alla pagina sotto.
    compose.onNodeWithTag(FluidAskAriaTags.Unavailable, useUnmergedTree = true).performTouchInput { click(center) }
    advance(600)
    assertTrue("la riga resta", exists(FluidAskAriaTags.Unavailable))
    compose.onNodeWithTag("pagina").performTouchInput { click(Offset(centerX, height * 0.3f)) }
    advance(700)
    assertFalse("toccata la pagina, la riga se ne va", exists(FluidAskAriaTags.Unavailable))
    tapHome()
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    back()
    assertFalse("l'indietro la toglie", exists(FluidAskAriaTags.Unavailable))
    assertFalse(state.isOpen)
  }

  @Test fun `aperta e diventata non disponibile rientra nella goccia, e tornata disponibile si riapre`() {
    content()
    open()
    assertTrue(state.isOpen)
    // Si è sfogliato verso un file che Aria non può leggere.
    unavailable = FluidAskAriaUnavailable("Aria non legge i file della cartella sicura")
    Snapshot.sendApplyNotifications()
    advance(1200)
    assertFalse("la superficie rientra da sola", state.isOpen)
    assertFalse(exists(FluidAskAriaTags.Field))
    assertEquals(1, marks())
    assertTrue("la Perla è tornata al suo posto", bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
    tapHome()
    assertFalse(state.isOpen)
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    unavailable = null
    Snapshot.sendApplyNotifications()
    advance(900)
    assertFalse("tornata disponibile, la riga se ne va", exists(FluidAskAriaTags.Unavailable))
    tapHome()
    assertTrue("e il tocco chiama di nuovo Aria", state.isOpen)
  }

  @Test fun `col testo al 200 per cento la riga del perché cresce e l'azione resta intera`() {
    unavailable = FluidAskAriaUnavailable("Per leggere i file con Aria, PampAI va aggiornata", "Aggiorna PampAI") { actions++ }
    content(fontScale = 2f)
    tapHome()
    val row = bounds(FluidAskAriaTags.Unavailable)
    val action = bounds(FluidAskAriaTags.UnavailableAction)
    assertTrue("la riga sta nello schermo: $row", row.left >= 0f && row.right <= screen().right && row.top >= 0f)
    assertTrue("l'azione sta dentro la riga: $action in $row", row.contains(action.topLeft) && row.contains(action.bottomRight - Offset(1f, 1f)))
    assertTrue("e si tocca: alta ${action.height / px} dp", action.height / px >= 40f)
    assertDp(8f, screen().bottom - row.bottom, "sempre a 8 dp dal fondo")
  }

  @Test fun `in scuro le misure sono le stesse`() {
    content(dark = true)
    open()
    val glass = bounds(FluidAskAriaTags.Glass)
    assertDp(52f, glass.height, "il campo a una riga")
    assertDp(8f, screen().bottom - glass.bottom, "a 8 dp dal fondo")
    assertEquals(1, marks())
  }

  // ---- F9.16d · quello che Alessio ha visto col dito sul Tab S9 (R13) ----------------------------------------------------

  /** Il dito che scorre la pagina verso l'alto, piano, partendo da [fromDp]: uno scorrimento vero, non un tocco. */
  private fun scrollPage(fromDp: Float, byDp: Float = 120f) {
    val finger = compose.onNodeWithTag("pagina")
    finger.performTouchInput { down(Offset(width / 2f, fromDp * px)) }
    advance(16)
    repeat(12) {
      finger.performTouchInput { moveBy(Offset(0f, -byDp / 12f * px), 16) }
      advance(16)
    }
    finger.performTouchInput { up() }
    advance(900)
  }

  /** Un tocco dove sta la Perla: il logo di Aria, così come si vede. */
  private fun tapLogo() {
    val at = mark()!!
    compose.onNode(androidx.compose.ui.test.isRoot()).performTouchInput { down(at); up() }
    advance(900)
  }

  @Test fun `F9p16d - scorrere la pagina non rimpicciolisce la chat e toccarla sì`() {
    // Scelta di Alessio dal tablet (R13): rimpicciolita la chat, scorrere la pagina non la riporta alla goccia; resta
    // aperta in basso. Gli altri modi di rientrare restano: il tocco sulla pagina, il gesto «trascina giù», l'indietro.
    content()
    open()
    ask()
    set(done())
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Brief, state.stage)
    scrollPage(fromDp = 300f)
    assertEquals("scorsa la pagina, la chat resta in due righe", FluidAskAriaStage.Brief, state.stage)
    assertTrue(exists(FluidAskAriaTags.Brief))
    // Anche con la risposta aperta e col campo.
    act { expand() }
    scrollPage(fromDp = 160f)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    // Toccarla sì.
    compose.onNodeWithTag("pagina").performTouchInput { down(Offset(40f, 120f * px)); up() }
    advance(1200)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
  }

  @Test fun `F9p16d - indietro chiude tutto anche dalle due righe`() {
    content()
    open()
    ask()
    set(done())
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(900)
    scrollPage(fromDp = 300f)
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(1200)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertTrue("la Perla è tornata al suo posto", bounds(FluidAskAriaTags.Home).contains(mark()!!))
  }

  @Test fun `F9p16d - toccare il logo in testa alla risposta comincia una chat nuova`() {
    content()
    open()
    ask()
    set(done())
    assertEquals(FluidAskAriaStage.Open, state.stage)
    val before = closes
    tapLogo()
    assertEquals("la Perla fa il suo tuffo", 1, state.cues)
    assertEquals("l'app dimentica la domanda (la X, se l'app non ha un modo suo)", before + 1, closes)
    assertEquals("resta il campo", FluidAskAriaStage.Field, state.stage)
    assertTrue("pronto: la tastiera sale", state.keyboard)
    assertFalse(exists(FluidAskAriaTags.Answer))
    assertTrue("i suggerimenti sono tornati", exists(FluidAskAriaTags.suggestion(0)))
    assertEquals(1, marks())
  }

  @Test fun `F9p16d - mentre lavora la goccia apre i passaggi e il logo in testa ferma la domanda e comincia da capo`() {
    content()
    open()
    ask()
    set(tools())
    assertEquals(FluidAskAriaStage.Working, state.stage)
    // Mentre lavora la goccia, Perla compresa, è il tasto dei passaggi (la scelta 6): un tocco appena mandata la domanda,
    // con la pillola ancora stretta, non la ferma.
    assertFalse("nella goccia che lavora il logo non è un tasto suo", exists(FluidAskAriaTags.Logo))
    tapLogo()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue("i passaggi svolti", state.pose.steps)
    assertTrue("la domanda c'è ancora", turn != null)
    // In testa ai passaggi il logo comincia una chat nuova, e ferma la domanda.
    tapLogo()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("la domanda non c'è più", null, turn)
    assertFalse(exists(FluidAskAriaTags.Status))
  }

  @Test fun `F9p16d - a campo aperto il logo sopra il campo non rimanda Aria al suo posto`() {
    content()
    open()
    tapLogo()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertTrue(exists(FluidAskAriaTags.suggestion(0)))
  }

  @Test fun `F9p16d - con Aria aperta il tasto della goccia non resta vuoto col puntino`() {
    content()
    open()
    val home = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
    assertEquals("nessuna azione per un tasto che non si vede", null, home.getOrNull(SemanticsActions.OnClick)?.label)
    assertTrue("TalkBack non lo trova", home.contains(SemanticsProperties.HideFromAccessibility))
    // Rientrata Aria il tasto torna, con la Perla dentro e la sua azione.
    compose.onNodeWithTag("pagina").performTouchInput { down(Offset(40f, 300f)); up() }
    advance(1200)
    assertEquals("Chiedi ad Aria", homeAction())
    assertFalse(compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config.contains(SemanticsProperties.HideFromAccessibility))
  }
}
