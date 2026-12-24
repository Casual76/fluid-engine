package dev.antigravity.fluidengine.sample

import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidToken
import dev.antigravity.fluidengine.ui.fluid.FluidTokenField
import dev.antigravity.fluidengine.ui.fluid.FluidTokenFieldValue
import dev.antigravity.fluidengine.ui.fluid.FluidUnitField
import dev.antigravity.fluidengine.foundation.FluidUnits
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Una riga sola: il Tab passa al prossimo, invece di scriversi. */
private val OneLine = TextFieldLineLimits.SingleLine

/**
 * M-215 (Pampa Mail) · Una pagina coperta perde il fuoco e la tastiera. Si scriveva una risposta, un banner apriva una pagina
 * sopra: la tastiera restava su e le lettere finivano nella risposta nascosta sotto. Qui i campi sono veri, e chi scrive è
 * la connessione che la tastiera aveva aperto col primo campo: è lei che continuava a consegnare.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class FluidPageFocusUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var stack by mutableStateOf(listOf("A"))
  private var peers = false
  private lateinit var state: FluidPageHostState
  private lateinit var view: View

  /** Il campo di A, col cursore in mezzo; un secondo campo di A sta dentro una lista. */
  private val reply = TextFieldState("ciao", TextRange(2))
  private var note by mutableStateOf(TextFieldValue("nota"))
  private val replyFocus = FocusRequester()
  private val noteFocus = FocusRequester()

  /** I campi di G che scrivono qualcosa quando si smette di scriverci. */
  private var people by mutableStateOf(FluidTokenFieldValue(listOf(FluidToken("anna", "Anna"))))
  private val peopleFocus = FocusRequester()
  private var amount by mutableStateOf<BigDecimal?>(null)
  private var amounts = 0
  private val amountFocus = FocusRequester()

  /** Il campo di B, che B può chiedere appena nasce. */
  private val search = TextFieldState("")
  private val searchFocus = FocusRequester()
  private var autofocus = false
  private var askLater = false

  /** Chi ha il fuoco adesso. */
  private val focused = mutableSetOf<String>()
  private var hides = 0
  private val keyboard = object : SoftwareKeyboardController {
    override fun show() = Unit
    override fun hide() { hides++ }
  }
  private var composed = 0

  private fun Modifier.named(name: String) = onFocusChanged { if (it.isFocused) focused += name else focused -= name }

  @Composable
  private fun Page(page: String) {
    SideEffect { composed++ }
    when (page) {
      "A" -> Column(Modifier.fillMaxSize()) {
        BasicTextField(reply, Modifier.focusRequester(replyFocus).named("risposta").size(200.dp, 48.dp), lineLimits = OneLine)
        LazyColumn(Modifier.weight(1f)) {
          item {
            BasicTextField(note, { note = it }, Modifier.focusRequester(noteFocus).named("nota").size(200.dp, 48.dp), singleLine = true)
          }
          items(30) { Text("riga $it", Modifier.size(200.dp, 48.dp)) }
        }
      }
      "G" -> Column(Modifier.fillMaxSize()) {
        FluidTokenField(people, { people = it }, { raw, _ -> FluidToken(raw, raw) }, label = "A", inputFocusRequester = peopleFocus)
        FluidUnitField(amount, { amount = it; amounts++ }, FluidUnits.Euro, label = "Importo", modifier = Modifier.focusRequester(amountFocus))
        BasicTextField(reply, Modifier.focusRequester(replyFocus).named("risposta").size(200.dp, 48.dp), lineLimits = OneLine)
      }
      else -> Column(Modifier.fillMaxSize()) {
        if (autofocus) LaunchedEffect(Unit) {
          if (askLater) withFrameNanos { }
          searchFocus.requestFocus()
        }
        BasicTextField(search, Modifier.focusRequester(searchFocus).named("cerca").size(200.dp, 48.dp), lineLimits = OneLine)
        for (name in listOf("uno", "due")) Box(Modifier.named("$page $name").focusable().size(200.dp, 48.dp))
      }
    }
  }

  @Composable
  private fun Bench(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      view = LocalView.current
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard, content = content)
    }
  }

  private fun show(vararg pages: String = arrayOf("A")) {
    stack = pages.toList()
    compose.setContent {
      Bench {
        state = rememberFluidPageHostState()
        FluidPageHost(
          stack, onBack = { stack = stack.dropLast(1) }, state = state,
          peer = if (peers) FluidPeerMove { from, to -> if (from == "T" || to == "T") 1 else 0 } else null,
        ) { page -> Page(page) }
      }
    }
    compose.waitForIdle()
  }

  /** Mette il fuoco e torna la connessione che la tastiera apre lì. */
  private fun focus(requester: FocusRequester, name: String): InputConnection {
    compose.runOnIdle { requester.requestFocus() }
    compose.waitForIdle()
    assertEquals(setOf(name), focused)
    return compose.runOnIdle { checkNotNull(view.onCreateInputConnection(EditorInfo())) }
  }

  private fun go(vararg pages: String) {
    compose.runOnIdle { stack = pages.toList() }
    compose.waitForIdle()
    assertEquals(FluidPageMove.None, state.kind)
  }

  /** Una scrittura dell'app a orologio fermo: chi compone la vede al fotogramma dopo. */
  private fun now(write: () -> Unit) = compose.runOnUiThread {
    write()
    Snapshot.sendApplyNotifications()
  }

  /** Lettere e «Cancella» come li manda la tastiera del telefono, dalla connessione di prima, e quelli di una fisica. */
  private fun type(old: InputConnection) {
    compose.runOnIdle {
      for (connection in listOfNotNull(old, view.onCreateInputConnection(EditorInfo()))) {
        connection.commitText("xyz", 1)
        connection.deleteSurroundingText(1, 0)
      }
    }
    compose.onRoot().performKeyInput {
      pressKey(Key.X)
      pressKey(Key.Backspace)
      pressKey(Key.Backspace)
    }
    compose.waitForIdle()
  }

  private fun assertReplyUntouched() {
    assertEquals("ciao", reply.text.toString())
    assertEquals("il cursore è dov'era", TextRange(2), reply.selection)
  }

  // --- La pagina che si copre ----------------------------------------------------------------------

  @Test fun `una pagina aperta sopra toglie il fuoco e le lettere non arrivano sotto`() {
    show()
    val connection = focus(replyFocus, "risposta")
    go("A", "B")
    type(connection)
    assertReplyUntouched()
    assertEquals("", search.text.toString())
    assertEquals(emptySet<String>(), focused)
    assertEquals("la tastiera scende", 1, hides)
    assertFalse("nessun campo aspetta lettere", compose.runOnIdle { view.onCheckIsTextEditor() })
  }

  @Test fun `la tastiera scende mentre la pagina arriva e non alla fine`() {
    show()
    focus(replyFocus, "risposta")
    compose.mainClock.autoAdvance = false
    now { stack = listOf("A", "B") }
    var frames = 0
    while (focused.isNotEmpty() && frames++ < 60) compose.mainClock.advanceTimeByFrame()
    assertTrue("al fotogramma $frames", frames in 1..6)
    assertEquals(1, hides)
    assertEquals(FluidPageMove.Push, state.kind)
    assertTrue("è ancora all'inizio: ${state.progress}", state.progress < 0.5f)
  }

  @Test fun `anche una sostituzione e un passo fra pari`() {
    peers = true
    show()
    focus(replyFocus, "risposta")
    go("A", "T")
    assertEquals(emptySet<String>(), focused)
    assertEquals(1, hides)
    go("A")
    focus(replyFocus, "risposta")
    go("S")
    assertEquals(emptySet<String>(), focused)
    assertReplyUntouched()
  }

  @Test fun `un campo dentro una lista perde il fuoco come gli altri`() {
    show()
    val connection = focus(noteFocus, "nota")
    go("A", "B")
    type(connection)
    assertEquals("nota", note.text)
    assertEquals(emptySet<String>(), focused)
  }

  @Test fun `se la pagina nuova vuole scrivere la tastiera resta su`() {
    peers = true
    autofocus = true
    show()
    // Un push, una sostituzione e un passo fra pari; e una pagina che per chiedere il fuoco aspetta un fotogramma.
    for (late in listOf(false, true)) for (next in listOf(listOf("A", "B"), listOf("S"), listOf("A", "T"))) {
      val case = "$next, in ritardo $late"
      askLater = late
      go("A")
      focus(replyFocus, "risposta")
      compose.mainClock.autoAdvance = false
      now { stack = next }
      repeat(40) {
        compose.mainClock.advanceTimeByFrame()
        assertEquals("$case, fotogramma $it: il fuoco passa da un campo all'altro", 1, focused.size)
        assertTrue("$case, fotogramma $it: c'è sempre un campo che scrive", compose.runOnUiThread { view.onCheckIsTextEditor() })
      }
      assertEquals(case, setOf("cerca"), focused)
      assertEquals("$case: mai scesa", 0, hides)
      compose.runOnUiThread { checkNotNull(view.onCreateInputConnection(EditorInfo())).commitText("o", 1) }
      compose.mainClock.autoAdvance = true
      compose.waitForIdle()
      assertReplyUntouched()
    }
    assertEquals("oooooo", search.text.toString())
  }

  // --- Finché è coperta ----------------------------------------------------------------------------

  @Test fun `una richiesta in ritardo non riporta il fuoco sotto`() {
    show("A", "B")
    for (requester in listOf(replyFocus, noteFocus)) {
      compose.runOnIdle { requester.requestFocus() }
      compose.waitForIdle()
      assertEquals(emptySet<String>(), focused)
    }
    // Col fuoco già sulla pagina di sopra, una richiesta da sotto non glielo porta via.
    focus(searchFocus, "cerca")
    for (requester in listOf(replyFocus, noteFocus)) {
      compose.runOnIdle { requester.requestFocus() }
      compose.waitForIdle()
      assertEquals(setOf("cerca"), focused)
    }
    assertEquals(0, hides)
  }

  @Test fun `il tab di una tastiera fisica gira solo nella pagina davanti`() {
    show("A", "B")
    val seen = mutableListOf<String>()
    repeat(7) {
      compose.onRoot().performKeyInput { pressKey(Key.Tab) }
      compose.waitForIdle()
      seen += focused.singleOrNull() ?: "nessuno"
    }
    assertEquals(setOf("cerca", "B uno", "B due"), seen.toSet())
  }

  // --- Il ritorno ----------------------------------------------------------------------------------

  @Test fun `al ritorno il fuoco non torna da solo e si puo richiedere`() {
    show()
    focus(replyFocus, "risposta")
    go("A", "B")
    go("A")
    assertEquals(emptySet<String>(), focused)
    assertFalse(compose.runOnIdle { view.onCheckIsTextEditor() })
    assertReplyUntouched()
    val connection = focus(replyFocus, "risposta")
    compose.runOnIdle { connection.commitText("o ci", 1) }
    compose.waitForIdle()
    assertEquals("cio ciao", reply.text.toString())
  }

  @Test fun `la pagina che torna puo chiedere il fuoco gia durante l uscita dell altra`() {
    show("A", "B")
    compose.mainClock.autoAdvance = false
    now { stack = listOf("A") }
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    assertEquals(FluidPageMove.Pop, state.kind)
    compose.runOnUiThread { replyFocus.requestFocus() }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(setOf("risposta"), focused)
    assertEquals(0, hides)
  }

  @Test fun `un gesto indietro annullato lascia il fuoco alla pagina di sopra`() {
    show("A", "B")
    focus(searchFocus, "cerca")
    compose.onRoot().performTouchInput {
      down(Offset(5f, 600f))
      repeat(20) { moveBy(Offset(8f, 0f), delayMillis = 16L) }
    }
    compose.waitForIdle()
    assertTrue(state.isInteractive)
    assertEquals(setOf("cerca"), focused)
    compose.runOnIdle { replyFocus.requestFocus() }
    assertEquals("l'anteprima sotto il dito non lo prende", setOf("cerca"), focused)
    compose.onRoot().performTouchInput {
      repeat(16) { moveBy(Offset(-8f, 0f), delayMillis = 16L) }
      up()
    }
    compose.waitForIdle()
    assertEquals(listOf("A", "B"), stack)
    assertEquals(setOf("cerca"), focused)
    assertTrue(compose.runOnIdle { view.onCheckIsTextEditor() })
    assertEquals(0, hides)
  }

  // --- I campi che scrivono quando perdono il fuoco ------------------------------------------------

  /** Un indirizzo lasciato a metà nel campo a gettoni di G. */
  private fun writeHalf() {
    compose.runOnIdle { peopleFocus.requestFocus() }
    compose.waitForIdle()
    compose.runOnIdle { checkNotNull(view.onCreateInputConnection(EditorInfo())).commitText("mar", 1) }
    compose.waitForIdle()
    assertHalf()
  }

  private fun assertHalf() = compose.runOnUiThread {
    assertEquals("mar", people.draft.text)
    assertEquals(listOf("Anna"), people.tokens.map { it.label })
  }

  @Test fun `un indirizzo a meta resta a meta se la pagina si copre`() {
    show("G")
    writeHalf()
    go("G", "B")
    assertHalf()
    go("G")
    assertHalf()
    // Anche quando è il campo della pagina nuova a prendersi il fuoco.
    compose.runOnIdle { peopleFocus.requestFocus() }
    autofocus = true
    go("G", "C")
    assertEquals(setOf("cerca"), focused)
    assertHalf()
  }

  @Test fun `un indirizzo a meta resta a meta se la pagina se ne va`() {
    show("A", "G")
    writeHalf()
    go("A")
    assertHalf()
    // La pagina che torna si prende il fuoco mentre l'altra sta ancora uscendo.
    go("A", "G")
    compose.runOnIdle { peopleFocus.requestFocus() }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    now { stack = listOf("A") }
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    compose.runOnUiThread { replyFocus.requestFocus() }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(setOf("risposta"), focused)
    assertHalf()
  }

  @Test fun `un indirizzo a meta resta a meta se l host o l attivita si smontano`() {
    var mounted by mutableStateOf(true)
    stack = listOf("G")
    compose.setContent {
      Bench { if (mounted) FluidPageHost(stack, onBack = {}) { page -> Page(page) } }
    }
    compose.waitForIdle()
    writeHalf()
    compose.runOnIdle { mounted = false }
    compose.waitForIdle()
    assertHalf()
    compose.runOnIdle { mounted = true }
    compose.waitForIdle()
    compose.runOnIdle { peopleFocus.requestFocus() }
    compose.waitForIdle()
    compose.activityRule.scenario.recreate()
    assertHalf()
  }

  @Test fun `la pagina di un host dentro una pagina coperta segue la stessa regola`() {
    compose.setContent {
      Bench {
        state = rememberFluidPageHostState()
        FluidPageHost(stack, onBack = {}, state = state) { page ->
          if (page == "A") FluidPageHost(listOf("G"), onBack = {}) { inner -> Page(inner) } else Page(page)
        }
      }
    }
    compose.waitForIdle()
    writeHalf()
    go("A", "B")
    assertHalf()
    for (requester in listOf(peopleFocus, replyFocus)) {
      compose.runOnIdle { requester.requestFocus() }
      compose.waitForIdle()
      assertFalse(compose.runOnIdle { view.onCheckIsTextEditor() })
    }
    assertEquals(1, hides)
  }

  @Test fun `chi va su un altro campo della stessa pagina conferma l indirizzo come prima`() {
    show("G")
    writeHalf()
    focus(replyFocus, "risposta")
    assertEquals(listOf("Anna", "mar"), people.tokens.map { it.label })
    assertEquals("", people.draft.text)
  }

  @Test fun `un importo a meta non richiama l app quando la pagina si copre`() {
    show("G")
    compose.runOnIdle { amountFocus.requestFocus() }
    compose.waitForIdle()
    compose.runOnIdle { checkNotNull(view.onCreateInputConnection(EditorInfo())).commitText("12", 1) }
    compose.waitForIdle()
    assertEquals(0, BigDecimal(12).compareTo(amount))
    val before = amounts
    go("G", "B")
    assertEquals(before, amounts)
    assertEquals(0, BigDecimal(12).compareTo(amount))
  }

  // --- Che cosa non cambia -------------------------------------------------------------------------

  @Test fun `un pannello sopra la pagina non e una pagina`() {
    var open by mutableStateOf(false)
    compose.setContent {
      Bench {
        state = rememberFluidPageHostState()
        FluidPageHost(stack, onBack = {}, state = state) { page ->
          Page(page)
          if (open) Popup { Text("menu") }
        }
      }
    }
    compose.waitForIdle()
    val connection = focus(replyFocus, "risposta")
    compose.runOnIdle { open = true }
    compose.waitForIdle()
    assertEquals(setOf("risposta"), focused)
    assertEquals(0, hides)
    compose.runOnIdle { connection.commitText("!", 1) }
    compose.waitForIdle()
    assertEquals("ci!ao", reply.text.toString())
  }

  @Test fun `due host affiancati tengono ognuno il suo fuoco`() {
    var right by mutableStateOf(listOf("B"))
    compose.setContent {
      Bench {
        Row(Modifier.fillMaxSize()) {
          FluidPageHost(stack, onBack = {}, modifier = Modifier.weight(1f)) { page -> Page(page) }
          FluidPageHost(right, onBack = {}, modifier = Modifier.weight(1f)) { page -> Page(page) }
        }
      }
    }
    compose.waitForIdle()
    focus(replyFocus, "risposta")
    compose.runOnIdle { right = listOf("B", "C") }
    compose.waitForIdle()
    assertEquals("si è coperta la pagina dell'altro pannello", setOf("risposta"), focused)
    assertEquals(0, hides)
    compose.runOnIdle { stack = listOf("A", "D") }
    compose.waitForIdle()
    assertEquals(emptySet<String>(), focused)
    assertEquals(1, hides)
  }

  @Test fun `a riposo nessuno ricompone le pagine`() {
    show()
    focus(replyFocus, "risposta")
    go("A", "B")
    compose.mainClock.autoAdvance = false
    val before = composed
    repeat(60) { compose.mainClock.advanceTimeByFrame() }
    assertEquals(before, composed)
  }

  // --- Le schede tenute vive -----------------------------------------------------------------------

  @Test fun `una scheda nascosta perde il fuoco e non lo riprende`() {
    var tab by mutableStateOf("A")
    compose.setContent { Bench { FluidTabPages(tab, Modifier.fillMaxSize()) { page -> Page(page) } } }
    compose.waitForIdle()
    val connection = focus(replyFocus, "risposta")
    compose.runOnIdle { tab = "B" }
    compose.waitForIdle()
    assertEquals(emptySet<String>(), focused)
    assertEquals(1, hides)
    type(connection)
    assertReplyUntouched()
    compose.runOnIdle { noteFocus.requestFocus() }
    compose.waitForIdle()
    assertEquals(emptySet<String>(), focused)
    compose.runOnIdle { tab = "A" }
    compose.waitForIdle()
    assertEquals("tornando non si riaccende", emptySet<String>(), focused)
    assertNotNull(focus(replyFocus, "risposta"))
  }
}
