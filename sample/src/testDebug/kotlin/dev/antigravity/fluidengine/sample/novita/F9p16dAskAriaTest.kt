@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidRevealProbe
import dev.antigravity.fluidengine.ui.fluid.RevealTracker
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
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
 * F9.16d · Le cinque cose che Alessio ha visto col dito sul Tab S9 (R13, formato telefono), sulla scena «Matematica» della
 * galleria (412 × 915 dp, xhdpi), in chiaro e in scuro. Ogni prova fa prima le sue catture (in `sample/build/f9p16d-pixels/`
 * o in `F9P16D_TAVOLE`: le tavole prima e dopo) e poi controlla.
 *
 * 1. La fila dei suggerimenti scorsa non ha un taglio dritto accanto al logo: sparisce dietro la goccia.
 * 2. Toccare il logo di Aria comincia una chat nuova: la conversazione si azzera e il campo resta pronto.
 * 3. Con Aria aperta, in alto a destra non resta un tasto vuoto col puntino.
 * 4. Scorrere la pagina non rimpicciolisce la chat; l'indietro chiude tutto.
 * 5. Il testo della risposta che si espande entra carattere per carattere (il testo che appare di M7).
 *
 * Le prove usano solo quello che c'era già (i tag, le misure, la sonda del testo che appare): girano anche sul codice di
 * prima, ed è lì che cadono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p16dAskAriaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("F9P16D_TAVOLE") ?: "build/f9p16d-pixels")
  private var dark by mutableStateOf(false)
  private var epoch by mutableIntStateOf(0)
  private var keyboardDp by mutableIntStateOf(0)
  private var root: View? = null

  /** La sonda del testo che appare: quanti pezzi al più sono in arrivo insieme, da quando [armed] è vero. */
  private var armed = false
  private var arriving = 0
  private val probe: (RevealTracker, Long) -> Unit = { tracker, _ -> if (armed) arriving = max(arriving, tracker.revealing.size) }

  private val question = F9p16Suggestions[0]
  private fun done() = FluidAskAriaTurn("prova", question, FluidAriaState.Done, answer = F9p16Answer, workMillis = 3600)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    F9p16Stage.force = false
    F9p16Stage.forced = null
    F9p16Aria.reset(false)
    F9p16Aria.reset(true)
    out.mkdirs()
  }

  @After fun stop() {
    F9p16Stage.force = false
    F9p16Stage.forced = null
    FluidGlassDiagnostics.resetForTesting()
  }

  // ---- l'attrezzatura (quella di F9p16AskAriaUiTest) -------------------------------------------------------------------

  private val density: Float get() = compose.activity.resources.displayMetrics.density

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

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

  /** Gli inset di nuovo (aprire il campo li azzera in Robolectric) e il tempo per fermarsi. */
  private fun settle() {
    insets()
    advance(1800)
  }

  /** Una copia della finestra. [twice]: la seconda copia, quella buona per un vetro grande appena nato. */
  private fun capture(twice: Boolean = true): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    repeat(if (twice) 2 else 1) { pass ->
      var status = PixelCopy.ERROR_UNKNOWN
      compose.runOnUiThread {
        PixelCopy.request(window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { status = it }, Handler(Looper.getMainLooper()))
      }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals(PixelCopy.SUCCESS, status)
      if (twice && pass == 0) advance(64)
    }
    return bitmap
  }

  private fun save(bitmap: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun shot(name: String, twice: Boolean = true) {
    val bitmap = capture(twice)
    try {
      save(bitmap, name)
    } finally {
      bitmap.recycle()
    }
  }

  /** La scena «Matematica» con l'host dei modali alla radice, come la galleria, e la sonda del testo che appare. */
  private fun mount() {
    compose.setContent {
      val settings = remember(dark) { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }
      FluidTheme(settings) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalFluidRevealProbe provides probe) {
          Box(Modifier.fillMaxSize()) {
            key(epoch) { F9p16Section.scenes[0].content {} }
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

  /** In chiaro e poi in scuro: per lo scuro la scena rinasce da capo, senza domande. */
  private fun themes(steps: (String) -> Unit) {
    mount()
    steps("chiaro")
    compose.runOnUiThread {
      F9p16Stage.force = false
      F9p16Stage.forced = null
      F9p16Aria.reset(false)
      dark = true
      epoch++
    }
    advance(400)
    insets(0)
    advance(1200)
    steps("scuro")
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  /** Scrive dove sta [tag] (in px della finestra) accanto alle catture: le tavole si ritagliano da qui. */
  private fun note(name: String, vararg tags: String) {
    val lines = tags.filter { exists(it) }.joinToString("") { tag ->
      val b = bounds(tag)
      "$name $tag ${b.left.toInt()} ${b.top.toInt()} ${b.right.toInt()} ${b.bottom.toInt()}\n"
    }
    File(out, "riquadri.txt").appendText(lines)
  }

  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun marks(): Int = compose.onAllNodesWithTag(FluidAskAriaTags.Mark, useUnmergedTree = true).fetchSemanticsNodes().size
  private fun mark(): Offset = bounds(FluidAskAriaTags.Mark).center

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

  /** Un tocco dove sta il dito, in coordinate della radice: come Alessio, che tocca quello che vede. */
  private fun tap(at: Offset) {
    compose.onRoot().performTouchInput { down(at); up() }
  }

  /** Il dito che scorre la pagina verso l'alto (la pagina va giù), piano, e si ferma prima di lasciare. */
  private fun scrollPage(fromDp: Float, byDp: Float) {
    val x = compose.activity.window.decorView.width / 2f
    val finger = compose.onRoot()
    finger.performTouchInput { down(Offset(x, fromDp * density)) }
    advance(16)
    repeat(12) {
      finger.performTouchInput { moveBy(Offset(0f, -byDp / 12f * density), 16) }
      advance(16)
    }
    repeat(6) {
      finger.performTouchInput { moveBy(Offset.Zero, 16) }
      advance(16)
    }
    finger.performTouchInput { up() }
  }

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(1500)
  }

  /** La differenza fra due pixel: il canale che cambia di più. */
  private fun diff(a: Int, b: Int): Int = maxOf(
    abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
    abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
    abs((a and 0xFF) - (b and 0xFF)),
  )

  // ---- 1 · la fila dei suggerimenti accanto al logo ---------------------------------------------------------------------

  @Test fun `1 - la fila dei suggerimenti scorsa sparisce dietro la goccia senza un taglio dritto`() {
    val report = StringBuilder()
    val results = ArrayList<String>()
    themes { theme ->
      open()
      insets(300)
      settle()
      val pill = bounds(FluidAskAriaTags.Pill)
      // Il dito scorre la fila verso sinistra di 70 dp, piano, e si ferma prima di lasciare: niente slancio.
      val finger = compose.onRoot()
      finger.performTouchInput { down(Offset(pill.right + 200f * density, pill.center.y)) }
      advance(16)
      repeat(14) {
        finger.performTouchInput { moveBy(Offset(-5f * density, 0f), 16) }
        advance(16)
      }
      repeat(8) {
        finger.performTouchInput { moveBy(Offset.Zero, 16) }
        advance(16)
      }
      finger.performTouchInput { up() }
      advance(1500)
      val full = capture()
      save(full, "1-fila-$theme")
      note("1-fila-$theme", FluidAskAriaTags.Pill, FluidAskAriaTags.Glass)
      // La stessa schermata senza la fila: una lettera nel campo toglie i suggerimenti, e il resto resta com'è.
      compose.onNodeWithTag(FluidAskAriaTags.Field).performTextInput("x")
      advance(1200)
      settle()
      val empty = capture()
      save(empty, "1-senza-fila-$theme")
      // Quanto la fila cambia la schermata, colonna per colonna, nelle righe del vetro dei suggerimenti sopra e sotto il
      // testo (fra 11 e 19 dp dal centro della riga: niente lettere, solo il vetro). Dal centro della goccia fino a 48 dp
      // dopo il punto in cui la fila cominciava prima (8 dp dopo la goccia).
      val rows = ((-19 * 2)..(-11 * 2)).map { pill.center.y + it * density / 2f } + ((11 * 2)..(19 * 2)).map { pill.center.y + it * density / 2f }
      val from = pill.center.x.toInt()
      val edge = (pill.right + 8f * density).toInt()
      val to = (edge + 48f * density).toInt()
      val column = IntArray(to - from + 1) { i ->
        val x = from + i
        rows.sumOf { y -> diff(full.getPixel(x, y.toInt()), empty.getPixel(x, y.toInt())) }
      }
      full.recycle()
      empty.recycle()
      val plateauFrom = edge + (16f * density).toInt() - from
      val plateau = column.slice(plateauFrom until column.size).average()
      var jump = 0
      var at = from
      for (i in 1..(edge + (16f * density).toInt() - from)) {
        val step = abs(column[i] - column[i - 1])
        if (step > jump) {
          jump = step
          at = from + i
        }
      }
      val ratio = jump / plateau
      report.append("$theme: vetro della fila (piena) $plateau; salto più forte fra due colonne vicine $jump a x=$at px ")
        .append("(la fila cominciava a x=$edge, la goccia finisce a x=${pill.right.toInt()}): ${"%.2f".format(ratio)} della fila piena\n")
      report.append("$theme: profilo ogni 4 px dal centro della goccia: ${column.filterIndexed { i, _ -> i % 4 == 0 }.joinToString(" ")}\n")
      results += "$theme|$plateau|$ratio"
    }
    File(out, "1-profilo.txt").writeText(report.toString())
    println("F9p16d-FILA\n$report")
    for (r in results) {
      val (theme, plateau, ratio) = r.split("|")
      assertTrue("$theme: la fila si vede (${plateau}): senza, la misura non dice niente", plateau.toDouble() > 40.0)
      assertTrue("$theme: accanto alla goccia la fila non si taglia di netto (salto ${ratio} della fila piena)\n$report", ratio.toDouble() < 0.25)
    }
  }

  // ---- 2 · il logo comincia una chat nuova -------------------------------------------------------------------------

  @Test fun `2 - toccare il logo in testa alla risposta comincia una chat nuova col campo pronto`() = themes { theme ->
    open()
    // Una domanda vera della scena: pensa, guarda nel registro, scrive, finisce.
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(0)).performClick()
    advance(9000)
    settle()
    assertTrue("la risposta è arrivata", exists(FluidAskAriaTags.AnswerText))
    shot("2-risposta-$theme")
    note("2-risposta-$theme", FluidAskAriaTags.Mark, FluidAskAriaTags.Glass)
    val at = mark()
    tap(at)
    // La Perla, fotogramma per fotogramma, nei primi sei decimi di secondo.
    var elapsed = 0
    for (ms in listOf(64, 160, 288, 416, 608)) {
      advance(ms - elapsed)
      elapsed = ms
      shot("2-tocco-${ms}ms-$theme", twice = false)
    }
    advance(900)
    settle()
    shot("2-dopo-$theme")
    note("2-dopo-$theme", FluidAskAriaTags.Mark, FluidAskAriaTags.Glass, FluidAskAriaTags.Pill)
    val script = F9p16Aria.script(false)
    assertEquals("$theme: la conversazione è azzerata (l'app l'ha dimenticata)", null, script.turn)
    assertFalse("$theme: la risposta non c'è più", exists(FluidAskAriaTags.Answer))
    assertTrue("$theme: c'è il campo", exists(FluidAskAriaTags.Field))
    assertTrue("$theme: i suggerimenti sono tornati, come all'inizio", exists(FluidAskAriaTags.suggestion(0)))
    assertEquals("$theme: il campo è pronto (ha il fuoco: la tastiera sale)", true,
      compose.onNodeWithTag(FluidAskAriaTags.Field, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused))
    assertEquals(1, marks())
    assertTrue("$theme: la Perla è tornata sopra il campo", bounds(FluidAskAriaTags.Pill).contains(mark()))
  }

  @Test fun `2 - anche dalle due righe il logo comincia una chat nuova e non apre la risposta`() {
    mount()
    open()
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(0)).performClick()
    advance(9000)
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(1200)
    settle()
    assertTrue(exists(FluidAskAriaTags.Brief))
    tap(mark())
    advance(1200)
    settle()
    assertFalse("la risposta non si è aperta", exists(FluidAskAriaTags.Answer))
    assertFalse("e le due righe non ci sono più", exists(FluidAskAriaTags.Brief))
    assertEquals(null, F9p16Aria.script(false).turn)
    assertTrue(exists(FluidAskAriaTags.suggestion(0)))
  }

  @Test fun `2 - a campo aperto il logo sopra il campo non rimanda Aria al suo posto`() {
    mount()
    open()
    insets(300)
    settle()
    shot("2-campo-prima-del-tocco-chiaro")
    tap(mark())
    advance(1200)
    settle()
    shot("2-campo-dopo-il-tocco-chiaro")
    assertTrue("Aria resta aperta", exists(FluidAskAriaTags.Dock))
    assertTrue("col campo e i suggerimenti", exists(FluidAskAriaTags.Field) && exists(FluidAskAriaTags.suggestion(0)))
    assertTrue("la Perla resta sopra il campo", bounds(FluidAskAriaTags.Pill).contains(mark()))
  }

  // ---- 3 · il tasto in alto a destra ----------------------------------------------------------------------------------

  @Test fun `3 - con Aria aperta in alto a destra non resta un tasto vuoto col puntino`() {
    val notes = StringBuilder()
    themes { theme ->
      val home = bounds(FluidAskAriaTags.Home)
      open()
      insets(300)
      settle()
      val bitmap = capture()
      save(bitmap, "3-aperta-$theme")
      note("3-aperta-$theme", FluidAskAriaTags.Home)
      // Il centro del tasto contro il fondo della barra subito accanto, a sinistra e a destra.
      val y = home.center.y.toInt()
      val centre = bitmap.getPixel(home.center.x.toInt(), y)
      val left = bitmap.getPixel((home.left - 6f * density).toInt(), y)
      val right = bitmap.getPixel((home.right + 6f * density).toInt().coerceAtMost(bitmap.width - 1), y)
      val ring = bitmap.getPixel((home.left + 3f * density).toInt(), y)
      bitmap.recycle()
      val config = compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config
      val label = config.getOrNull(SemanticsActions.OnClick)?.label
      notes.append("$theme: centro contro il fondo ${diff(centre, left)} e ${diff(centre, right)}, bordo del tasto ${diff(ring, left)}; azione «$label»\n")
      assertTrue("$theme: al centro del posto non c'è il puntino (${diff(centre, left)}, ${diff(centre, right)})", diff(centre, left) <= 10 && diff(centre, right) <= 10)
      assertTrue("$theme: e non c'è il tondo di vetro vuoto (${diff(ring, left)})", diff(ring, left) <= 10)
      assertEquals("$theme: TalkBack non trova un tasto che non si vede", null, label)
      // Chiusa di nuovo, il tasto torna con la Perla dentro, e il tocco la chiama.
      compose.onNodeWithTag(F9p16Tags.Page).performTouchInput { down(center); up() }
      advance(1500)
      settle()
      shot("3-chiusa-$theme")
      assertEquals("$theme: chiusa, il tasto c'è", "Chiedi ad Aria",
        compose.onNodeWithTag(FluidAskAriaTags.Home).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label)
      assertTrue(bounds(FluidAskAriaTags.Home).contains(mark()))
    }
    println("F9p16d-TASTO\n$notes")
  }

  // ---- 4 · scorrere la pagina non rimpicciolisce la chat -------------------------------------------------------------

  @Test fun `4 - rimpicciolita la chat scorrere la pagina la lascia aperta e indietro chiude tutto`() = themes { theme ->
    open()
    force(done())
    compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
    advance(1200)
    settle()
    assertTrue(exists(FluidAskAriaTags.Brief))
    val page = bounds(F9p16Tags.Page)
    scrollPage(fromDp = 560f, byDp = 160f)
    advance(1500)
    settle()
    shot("4-scorsa-$theme")
    val moved = (page.top - bounds(F9p16Tags.Page).top) / density
    println("F9p16d-SCORRE $theme: la pagina è scorsa di $moved dp")
    assertTrue("$theme: scorsa la pagina, la chat resta aperta in basso, in due righe", exists(FluidAskAriaTags.Brief) && exists(FluidAskAriaTags.Dock))
    assertEquals(1, marks())
    // L'indietro chiude tutto: la goccia torna al suo posto.
    back()
    settle()
    shot("4-indietro-$theme")
    assertFalse("$theme: l'indietro chiude tutto", exists(FluidAskAriaTags.Dock))
    assertTrue(bounds(FluidAskAriaTags.Home).contains(mark()))
  }

  @Test fun `4 - anche con la risposta aperta o col campo scorrere la pagina non chiude Aria e toccarla sì`() {
    mount()
    open()
    force(done())
    settle()
    scrollPage(fromDp = 260f, byDp = 120f)
    advance(1500)
    assertTrue("la risposta aperta resta", exists(FluidAskAriaTags.AnswerText))
    // Toccare la pagina resta il modo di rimandare Aria al suo posto.
    tap(Offset(compose.activity.window.decorView.width / 2f, 200f * density))
    advance(1500)
    assertFalse("toccata la pagina, Aria rientra", exists(FluidAskAriaTags.Dock))
  }

  // ---- 5 · la risposta che si espande entra carattere per carattere -----------------------------------------------------

  @Test fun `5 - la risposta che si espande dalle due righe entra carattere per carattere`() {
    val seen = ArrayList<String>()
    themes { theme ->
      open()
      force(done())
      compose.onNodeWithTag(FluidAskAriaTags.Reduce).performClick()
      advance(1200)
      settle()
      assertTrue(exists(FluidAskAriaTags.Brief))
      note("5-due-righe-$theme", FluidAskAriaTags.Glass)
      arriving = 0
      armed = true
      compose.onNodeWithTag(FluidAskAriaTags.Brief).performClick()
      var elapsed = 0
      for (ms in listOf(48, 128, 208, 320, 480, 720)) {
        advance(ms - elapsed)
        elapsed = ms
        shot("5-espande-${ms}ms-$theme", twice = false)
      }
      advance(900)
      armed = false
      val expanded = arriving
      assertTrue("$theme: aperta", exists(FluidAskAriaTags.AnswerText))
      shot("5-aperta-$theme")
      note("5-aperta-$theme", FluidAskAriaTags.Glass, FluidAskAriaTags.AnswerText)
      // E riaperta dalla goccia: anche lì la risposta si espande dal suo posto.
      tap(Offset(compose.activity.window.decorView.width / 2f, 200f * density))
      advance(1500)
      assertFalse(exists(FluidAskAriaTags.Dock))
      arriving = 0
      armed = true
      compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
      advance(1500)
      armed = false
      val reopened = arriving
      seen += "$theme|$expanded|$reopened"
      println("F9p16d-ESPANDE $theme: caratteri in arrivo insieme, al più: dalle due righe $expanded, dalla goccia $reopened")
    }
    for (s in seen) {
      val (theme, expanded, reopened) = s.split("|")
      assertTrue("$theme: dalle due righe il testo entra carattere per carattere ($expanded pezzi in arrivo)", expanded.toInt() >= 40)
      assertTrue("$theme: riaperta dalla goccia, anche ($reopened pezzi in arrivo)", reopened.toInt() >= 40)
    }
  }
}
