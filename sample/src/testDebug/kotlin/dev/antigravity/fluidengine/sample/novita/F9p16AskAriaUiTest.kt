package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNote
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot

/**
 * F9.16 · Le scene di «Chiedi ad Aria» nella galleria, in formato telefono (412 × 915 dp, xhdpi), in chiaro e in scuro,
 * con le catture in `sample/build/f9p16-pixels/` (o in `F9P16_TAVOLE`): la goccia fra i tasti della pagina, il campo sopra
 * la tastiera, la pillola con la frase, la risposta nello stesso vetro, le due righe, il rimpicciolirsi, il file.
 *
 * Gli stadi si fermano con [F9p16Stage]: il copione della scena ha i suoi tempi, e una tavola vuole uno stadio fermo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p16AskAriaUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("F9P16_TAVOLE") ?: "build/f9p16-pixels")
  private var dark by mutableStateOf(false)
  private var epoch by mutableIntStateOf(0)
  private var keyboardDp by mutableIntStateOf(0)
  private var root: View? = null

  private val question = F9p16Suggestions[0]
  private fun tools() = FluidAskAriaTurn("prova", question, FluidAriaState.UsingTools, status = "Guardo nel registro…")
  private fun done() = FluidAskAriaTurn("prova", question, FluidAriaState.Done, answer = F9p16Answer, workMillis = 3600)

  /** Una risposta lunga interrotta a metà dalla rete: il testo parziale resta, e sotto c'è l'avviso con «Riprova». */
  private fun interrupted() = FluidAskAriaTurn("prova", question, FluidAriaState.Error, answer = (F9p16Answer + "\n\n").repeat(4),
    error = "Connessione interrotta", retryable = true)

  /** Un'azione il cui esito non è certo: la riga «da verificare», senza la spunta. */
  private fun uncertain() = FluidAskAriaTurn("prova", F9p16Uncertain, FluidAriaState.Done, answer = F9p16CalendarAnswer, workMillis = 3600,
    notes = listOf(FluidAskAriaNote("Da verificare nel calendario: giovedì 3 dicembre, seconda ora", FluidAskAriaNoteKind.Uncertain)))

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    F9p16Stage.force = false
    F9p16Stage.forced = null
    // Le risposte della galleria stanno fuori dalle pagine, per tutto il processo: ogni prova comincia senza.
    F9p16Aria.reset(false)
    F9p16Aria.reset(true)
    out.mkdirs()
  }

  @After fun stop() {
    F9p16Stage.force = false
    F9p16Stage.forced = null
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      // Il fotogramma si chiude come sul dispositivo (vedi `FluidAskAriaUiTest.advance`): senza, una catena di più passi
      // (la goccia che entra nel campo, la Perla che vola) resta indietro di un fotogramma a passo.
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

  private fun shot(name: String) {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    try {
      // Due copie: in Robolectric la finestra si disegna solo qui, e il primo disegno di un vetro grande può essere
      // l'attesa della lettura della memoria (niente cattura, quindi niente sfocatura: la pagina si vedrebbe nitida
      // dietro la risposta). La seconda copia è quella buona.
      repeat(2) { pass ->
        var status = PixelCopy.ERROR_UNKNOWN
        compose.runOnUiThread {
          PixelCopy.request(window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { status = it }, Handler(Looper.getMainLooper()))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, status)
        if (pass == 0) advance(64)
      }
      File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } finally {
      bitmap.recycle()
    }
  }

  /** Monta [content] con l'host dei modali alla radice, come la galleria; la tastiera finta è un riquadro grigio in fondo. */
  private fun mount(content: @Composable () -> Unit) {
    compose.setContent {
      val settings = remember(dark) { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }
      FluidTheme(settings) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            key(epoch) { content() }
            if (keyboardDp > 0) {
              Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(keyboardDp.dp).background(if (dark) Color(0xFF1B1D24) else Color(0xFFDDE1EA)))
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
    insets(0)
    advance(1200)
  }

  /** Lo stesso stadio in chiaro e in scuro: per lo scuro la scena rinasce da capo e i passi si rifanno. */
  private fun both(name: String, scene: Int, steps: () -> Unit, check: () -> Unit = {}) =
    bothOf(name, { F9p16Section.scenes[scene].content {} }, steps, check)

  private fun bothOf(name: String, content: @Composable () -> Unit, steps: () -> Unit, check: () -> Unit = {}) {
    mount(content)
    steps()
    settle()
    check()
    shot("$name-chiaro")
    compose.runOnUiThread {
      F9p16Stage.force = false
      F9p16Stage.forced = null
      dark = true
      epoch++
    }
    advance(400)
    insets(0)
    advance(1200)
    steps()
    settle()
    check()
    shot("$name-scuro")
  }

  /**
   * Gli inset di nuovo, e il tempo per fermarsi. Aprire il campo cambia il modo della finestra (`FluidFieldKeepsWindow`), e
   * in Robolectric la finestra ridistribuisce i suoi inset veri, che sono zero: barre e tastiera finte vanno rimesse.
   */
  private fun settle() {
    insets()
    advance(1800)
  }

  /** La ricreazione dell'attività: lo stato salvabile torna in un registro nuovo, tutto il resto rinasce. */
  private class Recreation {
    var registry by mutableStateOf(newRegistry(null))
    var shown by mutableStateOf(true)

    private fun newRegistry(saved: Map<String, List<Any?>>?) =
      SaveableStateRegistry(saved) { it is java.io.Serializable || it is android.os.Parcelable }

    @Composable
    fun Host(content: @Composable () -> Unit) {
      CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { if (shown) content() }
    }

    fun recreate(frames: (Long) -> Unit) {
      val saved = registry.performSave()
      shown = false
      frames(64)
      registry = newRegistry(saved)
      shown = true
      frames(64)
    }
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun marks(): Int = compose.onAllNodesWithTag(FluidAskAriaTags.Mark, useUnmergedTree = true).fetchSemanticsNodes().size
  private val screenBottom: Float get() = compose.activity.window.decorView.height.toFloat()
  private val screenWidth: Float get() = compose.activity.window.decorView.width.toFloat()

  private fun open() {
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(1200)
  }

  private fun force(turn: FluidAskAriaTurn?) {
    compose.runOnUiThread {
      F9p16Stage.forced = turn
      F9p16Stage.force = true
    }
    advance(1200)
  }

  @Test fun `il pacchetto è nella galleria con le sue due scene`() {
    assertEquals(listOf("chiedi-ad-aria", "chiedi-ad-aria-file"), F9p16Section.scenes.map { it.id })
    assertTrue(NewElementSections.contains(F9p16Section))
    assertEquals(4, F9p16TryItems.size)
  }

  @Test fun `chiusa - la goccia sta in alto a destra fra i tasti della pagina`() = both("1-chiusa", 0, steps = {}) {
    val home = bounds(FluidAskAriaTags.Home)
    assertTrue("in alto a destra: $home", home.center.x > screenWidth * 0.75f && home.top < 260f)
    assertFalse(exists(FluidAskAriaTags.Dock))
    assertEquals(1, marks())
  }

  @Test fun `aperta - il campo a 8 dp dalla tastiera coi suggerimenti su una riga`() = both("2-aperta", 0, steps = { open(); insets(300) }) {
    val glass = bounds(FluidAskAriaTags.Glass)
    assertEquals("a 8 dp dalla tastiera da 300", 308f, (screenBottom - glass.bottom) / 2f, 0.6f)
    assertEquals("la capsula da 52", 52f, glass.height / 2f, 0.6f)
    assertTrue(exists(FluidAskAriaTags.suggestion(0)))
    assertEquals(1, marks())
  }

  @Test fun `scrive - i suggerimenti spariti e Invia intero`() = both("3-scrive", 0, steps = {
    open(); insets(300)
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("Perché questo voto")
    advance(600)
  }) {
    assertFalse(exists(FluidAskAriaTags.suggestion(0)))
    val send = bounds(FluidAskAriaTags.Send)
    assertEquals(44f, send.width / 2f, 0.6f)
    assertEquals(44f, send.height / 2f, 0.6f)
  }

  @Test fun `lavora - il campo senza tastiera a 8 dp dalla barra di sistema e la pillola con la frase`() = both("4-lavora", 0, steps = { open(); force(tools()) }) {
    val glass = bounds(FluidAskAriaTags.Glass)
    assertEquals("a 8 dp dalla barra di sistema da 24", 32f, (screenBottom - glass.bottom) / 2f, 0.6f)
    assertTrue(exists(FluidAskAriaTags.Status))
    assertEquals(1, marks())
  }

  @Test fun `la risposta aperta nello stesso vetro del campo`() = both("5-risposta", 0, steps = { open(); force(done()) }) {
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue(glass.contains(bounds(FluidAskAriaTags.AnswerText).center) && glass.contains(bounds(FluidAskAriaTags.Field).center))
    assertTrue("sotto la barra di stato: ${glass.top}", glass.top >= 48f + 15f)
    assertEquals(1, marks())
    assertEquals("sotto la risposta c'è «Copia»", 1, compose.onAllNodesWithContentDescription("Copia").fetchSemanticsNodes().size)
  }

  @Test fun `la risposta in due righe`() = both("6-due-righe", 0, steps = {
    open(); force(done())
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(1200)
  }) {
    assertTrue(exists(FluidAskAriaTags.Brief))
    assertTrue("due righe e il campo stanno in 130 dp", bounds(FluidAskAriaTags.Glass).height / 2f <= 130f)
  }

  @Test fun `rimpicciolita - toccata la pagina resta solo la goccia al suo posto`() = both("7-rimpicciolita", 0, steps = {
    open(); force(tools())
    compose.onNodeWithTag(F9p16Tags.Page).performTouchInput { down(center); up() }
    advance(1500)
    force(done())
  }) {
    assertFalse(exists(FluidAskAriaTags.Dock))
    assertFalse(exists(FluidAskAriaTags.Status))
    assertEquals(1, marks())
    assertTrue(bounds(FluidAskAriaTags.Home).contains(bounds(FluidAskAriaTags.Mark).center))
  }

  @Test fun `col file - le pagine e Cosa vede Aria nel vassoio del campo`() = both("8-file", 1, steps = { open() }) {
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("le pagine nel vetro del campo", glass.contains(bounds(F9p16Tags.Pages).center))
    assertTrue("«Cosa vede Aria» nel vetro del campo", glass.contains(bounds(F9p16Tags.Sees).center))
    assertTrue(glass.contains(bounds(FluidAskAriaTags.Field).center))
  }

  @Test fun `col file - la proposta del cambio di modello arriva dove arriva la risposta`() = both("9-cambio-modello", 1, steps = {
    open(); force(FluidAskAriaTurn("prova", F9p16NeedsText, FluidAriaState.Done, workMillis = 3600))
  }) {
    assertTrue(bounds(FluidAskAriaTags.Glass).contains(bounds(F9p16Tags.Switch).center))
    assertEquals("senza una risposta non c'è niente da copiare", 0, compose.onAllNodesWithContentDescription("Copia").fetchSemanticsNodes().size)
  }

  @Test fun `la risposta interrotta - l'avviso e Riprova in vista sotto il testo`() = both("11-interrotta", 0, steps = { open(); force(interrupted()) }) {
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("«Riprova» è in vista nel pannello", glass.contains(bounds(FluidAskAriaTags.Retry).center) && bounds(FluidAskAriaTags.Retry).height > 40f)
    assertTrue(glass.contains(bounds(FluidAskAriaTags.AnswerText).center))
  }

  @Test fun `l'azione incerta - la riga da verificare non ha la spunta`() = both("12-incerta", 0, steps = { open(); force(uncertain()) }) {
    assertEquals(1, compose.onAllNodesWithText("Da verificare nel calendario: giovedì 3 dicembre, seconda ora", useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals("la capsula «PampAI» sotto la risposta", 1, compose.onAllNodesWithTag(FluidAskAriaTags.Continue, useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  @Test fun `nella galleria la risposta aperta c'è ancora dopo la ricreazione`() {
    // Review di Aria (Sol 2): la scena teneva la risposta nella pagina, e una rotazione la perdeva.
    val recreation = Recreation()
    mount { recreation.Host { F9p16Section.scenes[0].content {} } }
    open()
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(0)).performClick()
    advance(9000) // il copione: pensa, guarda nel registro, scrive, finisce
    assertTrue("la risposta è arrivata", exists(FluidAskAriaTags.AnswerText))
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(900)
    assertTrue(exists(FluidAskAriaTags.Brief))
    recreation.recreate { advance(it.toInt()) }
    // La pagina ricreata ricollega la sua risposta (un quarto di secondo, qui): intanto lo stadio resta.
    advance(1500)
    assertTrue("dopo la ricreazione la risposta è ancora lì, in due righe com'era", exists(FluidAskAriaTags.Brief))
    assertEquals(1, marks())
    // E una visita nuova alla scena comincia pulita.
    compose.runOnUiThread { epoch++ }
    advance(1500)
    assertFalse(exists(FluidAskAriaTags.Dock))
    open()
    assertTrue("niente risposte di una visita di prima", exists(FluidAskAriaTags.suggestion(0)))
  }

  @Test fun `nella galleria la risposta lunga si interrompe a metà e Riprova la finisce`() {
    // Per guardare sul dispositivo l'avviso, «Riprova» e il cenno dell'errore (review di Aria: Sol 3, Opus 2 e 9): la
    // galleria non aveva una domanda che fallisce.
    mount { F9p16Section.scenes[0].content {} }
    open()
    compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput(F9p16Interrupted)
    advance(300)
    compose.onNodeWithTag(FluidAskAriaTags.Send).performClick()
    val words = Regex("\\S+").findAll(F9p16PlanAnswer).count()
    val whole = (F9p16Script.ThinkMillis + F9p16Script.ToolMillis + words * F9p16Script.WordMillis).toInt()
    advance(whole)
    val script = F9p16Aria.script(false)
    assertEquals("la connessione è caduta a metà", FluidAriaState.Error, script.turn?.state)
    val partial = script.turn?.answer.orEmpty()
    assertTrue("il testo parziale resta", partial.isNotEmpty() && partial.length < F9p16PlanAnswer.length && F9p16PlanAnswer.startsWith(partial))
    settle()
    val glass = bounds(FluidAskAriaTags.Glass)
    assertTrue("l'avviso è in vista nel pannello", glass.contains(bounds(FluidAskAriaTags.Notice).center))
    assertTrue("«Riprova» è in vista nel pannello", glass.contains(bounds(FluidAskAriaTags.Retry).center) && bounds(FluidAskAriaTags.Retry).height > 40f)
    assertEquals(1, compose.onAllNodesWithText(F9p16InterruptedNotice, useUnmergedTree = true).fetchSemanticsNodes().size)
    shot("13-interrotta-galleria-chiaro")
    compose.onNodeWithTag(FluidAskAriaTags.Retry).performClick()
    advance(whole + 1500)
    assertEquals("«Riprova» la finisce", FluidAriaState.Done, script.turn?.state)
    assertEquals(F9p16PlanAnswer, script.turn?.answer)
    assertFalse(exists(FluidAskAriaTags.Notice))
  }

  @Test fun `il gesto - trascinata in giù la risposta segue il dito`() {
    // F9.16c: la cattura a metà gesto, in chiaro e in scuro, per la tavola. Il dito scende di 48 dp dalla testa della
    // risposta e non lascia: la superficie è scesa con lui. Lasciata sotto la soglia torna al suo posto.
    mount { F9p16Section.scenes[0].content {} }
    val density = compose.activity.resources.displayMetrics.density
    for (theme in listOf("chiaro", "scuro")) {
      if (theme == "scuro") {
        compose.runOnUiThread {
          F9p16Stage.force = false
          F9p16Stage.forced = null
          dark = true
          epoch++
        }
        advance(400)
        insets(0)
        advance(1200)
      }
      open()
      force(done())
      settle()
      val glass = bounds(FluidAskAriaTags.Glass)
      val finger = compose.onRoot()
      finger.performTouchInput { down(Offset(glass.center.x, glass.top + 26f * density)) }
      advance(16)
      repeat(12) {
        finger.performTouchInput { moveBy(Offset(0f, 4f * density), 16) }
        advance(16)
      }
      val moved = (bounds(FluidAskAriaTags.Glass).top - glass.top) / density
      assertTrue("la risposta segue il dito: scesa di $moved dp su 48", moved in 30f..48.5f)
      shot("14-gesto-$theme")
      repeat(8) {
        finger.performTouchInput { moveBy(Offset.Zero, 16) }
        advance(16)
      }
      finger.performTouchInput { up() }
      advance(1200)
      assertEquals("lasciata sotto la soglia torna al suo posto", glass.top, bounds(FluidAskAriaTags.Glass).top, 1f)
    }
  }

  @Test fun `Cosa vede Aria mostra il testo che parte e spenta la pagina non parte`() {
    // Review di Aria (Sol 8): mancava l'anteprima, e l'interruttore non cambiava ciò che partiva.
    mount { F9p16Section.scenes[0].content {} }
    open()
    insets()
    compose.onNodeWithTag(FluidAskAriaTags.Add).performClick()
    advance(1500)
    fun preview() = compose.onNodeWithTag(F9p16Tags.Preview, useUnmergedTree = true).fetchSemanticsNode()
      .config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
    assertEquals("l'anteprima è il testo che parte", F9p16Page.preview(), preview())
    assertEquals("e il conto è il suo", 1,
      compose.onAllNodesWithText("${F9p16Page.length} caratteri su 2.400: passa solo con la domanda", useUnmergedTree = true).fetchSemanticsNodes().size)
    compose.onNodeWithTag(F9p16Tags.PageToggle).performClick()
    advance(600)
    assertEquals("La pagina non parte: Aria riceve solo la domanda.", preview())
    compose.onNodeWithTag(F9p16Tags.SheetDone).performClick()
    advance(1500)
    // La scelta vale all'invio: senza la pagina Aria lo dice.
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(0)).performClick()
    advance(9000)
    assertEquals(1, compose.onAllNodesWithText("Aria non ha visto la pagina", useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  // Il «prima»: la scena F9.1 com'è sulla base (il composer di prima con le pillole a pila e «Questa pagina»), per le
  // tavole del rapporto. La risposta di prima la fotografa `F9p1AssistUiTest` (in `build/f9p1d-pixels/`).
  @Test fun `prima - la scena F9 1 a riposo`() = bothOf("prima-1-riposo", { F9p1Section.scenes[0].content {} }, steps = {})

  @Test fun `prima - la scena F9 1 con la tastiera`() = bothOf("prima-2-tastiera", { F9p1Section.scenes[0].content {} }, steps = { insets(300) })

  @Test fun `il foglio Cosa vede Aria si apre dal più`() {
    mount { F9p16Section.scenes[0].content {} }
    open()
    insets()
    compose.onNodeWithTag(FluidAskAriaTags.Add).performClick()
    advance(1500)
    assertTrue(exists(F9p16Tags.Sheet))
    assertTrue(exists(F9p16Tags.PageToggle))
    shot("10-cosa-vede-chiaro")
  }
}
