@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleOutcome
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import java.io.File
import dev.antigravity.fluidengine.ui.fluid.FluidArrivingText
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidRevealingText
import dev.antigravity.fluidengine.ui.fluid.LocalFluidRevealProbe
import dev.antigravity.fluidengine.ui.fluid.RevealPending
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M7 · Il testo che appare (diagnosi `sessioni/movimento/testo-che-appare`). Le prove guardano i **pixel** del testo vero
 * (o la sonda del tracker), così la stessa prova gira sul codice della base `4bc2034` (rossa) e sulla correzione (verde):
 * carattere per carattere, ~400 ms veri come Apple, una copia sola, le parole in attesa invisibili, la fine della risposta
 * che non scatta, le mezze parole che non saltano, il soffio che sale, il pezzo grande senza blocchi, la bolla che non
 * taglia e non salta, il pallino con la sua parola, «Ripeti la risposta», il testo vecchio che esce sfocandosi, e le
 * righe di prima che non si rifanno mentre il testo arriva.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class M7TextAppearsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(millis: Long) = repeat(((millis + 15) / 16).toInt()) { frame() }

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidMotionPolicyProvider(FluidMotionPolicy.Default) {
          Box(Modifier.background(Color.White).padding(24.dp)) { content() }
        }
      }
    }
  }

  /** La finestra di un fotogramma; l'inchiostro è quanto è scuro un pixel (0 bianco, 1 nero). */
  private class Shot(private val image: Bitmap) {
    private fun clamp(r: Rect): IntArray {
      val l = r.left.toInt().coerceIn(0, image.width)
      val t = r.top.toInt().coerceIn(0, image.height)
      val rr = kotlin.math.ceil(r.right).toInt().coerceIn(l, image.width)
      val b = kotlin.math.ceil(r.bottom).toInt().coerceIn(t, image.height)
      return intArrayOf(l, t, rr, b)
    }

    private fun dark(c: Int): Float {
      val luma = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / (3f * 255f)
      return (1f - luma).coerceIn(0f, 1f)
    }

    fun ink(r: Rect): Float {
      val (l, t, rr, b) = clamp(r).let { listOf(it[0], it[1], it[2], it[3]) }
      if (rr <= l || b <= t) return 0f
      val row = IntArray(rr - l)
      var sum = 0f
      for (y in t until b) {
        image.getPixels(row, 0, row.size, l, y, row.size, 1)
        for (c in row) sum += dark(c)
      }
      return sum
    }

    /** Il baricentro verticale dell'inchiostro, in pixel della finestra. */
    fun centroidY(r: Rect): Float {
      val (l, t, rr, b) = clamp(r).let { listOf(it[0], it[1], it[2], it[3]) }
      val row = IntArray(rr - l)
      var sum = 0.0
      var weight = 0.0
      for (y in t until b) {
        image.getPixels(row, 0, row.size, l, y, row.size, 1)
        for (c in row) {
          val d = dark(c)
          sum += d * y
          weight += d
        }
      }
      return if (weight == 0.0) Float.NaN else (sum / weight).toFloat()
    }
  }

  /** Come le prove di F8.1: una ridisegnata forzata, poi `PixelCopy` della finestra intera. */
  private fun shot(): Shot {
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("M7")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return Shot(image)
  }

  /** Dove sta il testo: il layout e l'angolo in finestra, per sapere dove cade ogni carattere. */
  private class Placed {
    var layout: TextLayoutResult? = null
    var origin: Offset = Offset.Zero

    /** Le colonne dei caratteri [from, to) sulla loro riga, alte quanto la riga più [padY] sopra e sotto. */
    fun region(from: Int, to: Int, padY: Float): Rect {
      val l = layout!!
      var r = l.getBoundingBox(from)
      for (i in from + 1 until to) {
        val b = l.getBoundingBox(i)
        r = Rect(minOf(r.left, b.left), minOf(r.top, b.top), maxOf(r.right, b.right), maxOf(r.bottom, b.bottom))
      }
      return Rect(r.left + origin.x, r.top + origin.y - padY, r.right + origin.x, r.bottom + origin.y + padY)
    }

    fun whole(pad: Float): Rect {
      val l = layout!!
      return Rect(origin.x - pad, origin.y - pad, origin.x + l.size.width + pad, origin.y + l.size.height + pad)
    }
  }

  private fun Modifier.placed(p: Placed) = onGloballyPositioned { p.origin = it.positionInWindow() }

  private val black = Color.Black

  // ---- 1–3 e 7: una parola che arriva ---------------------------------------------------------------------------

  /** Una parola sola, che nasce adesso: un fotogramma ogni 16 ms per [millis]. Lo spazio in coda la dice intera. */
  private fun oneWord(text: String, sizeSp: Int, millis: Long): Pair<Placed, List<Shot>> {
    val placed = Placed()
    show {
      FluidRevealingText(
        AnnotatedString(text),
        TextStyle(fontSize = sizeSp.sp),
        black,
        Modifier.placed(placed),
        onTextLayout = { placed.layout = it },
        animateFirst = true,
      )
    }
    val shots = ArrayList<Shot>()
    repeat((millis / 16).toInt()) {
      frame()
      shots += shot()
    }
    return placed to shots
  }

  @Test
  fun `carattere per carattere - la prima lettera e' piu' avanti dell'ultima`() {
    val (p, shots) = oneWord("Parolona ", 28, 1_200)
    val pad = 28 * 2 * 0.35f
    val first = p.region(0, 1, pad)
    val last = p.region(7, 8, pad)
    val f0 = shots.last().ink(first)
    val f7 = shots.last().ink(last)
    val lead = shots.maxOf { it.ink(first) / f0 - it.ink(last) / f7 }
    assertTrue("la «P» deve arrivare prima della «a» finale, non tutta la parola insieme: $lead", lead > 0.25f)
  }

  @Test
  fun `ogni carattere si mette a fuoco in circa 400 ms veri`() {
    val (p, shots) = oneWord("Parolona ", 28, 1_200)
    val first = p.region(0, 1, 28 * 2 * 0.35f)
    val full = shots.last().ink(first)
    val at112 = shots[6].ink(first) / full
    val at448 = shots[27].ink(first) / full
    assertTrue("a 112 ms la prima lettera non è ancora piena (Apple ~0,2): $at112", at112 < 0.5f)
    assertTrue("a 448 ms è dentro: $at448", at448 > 0.9f)
  }

  @Test
  fun `una copia sola - mai piu' inchiostro del testo finito`() {
    val (p, shots) = oneWord("Parolona ", 28, 1_200)
    val around = p.whole(36f)
    val full = shots.last().ink(around)
    val worst = shots.maxOf { it.ink(around) / full }
    assertTrue("il lampo scuro: la parola a metà ha più inchiostro di quella finita ($worst)", worst <= 1.03f)
  }

  @Test
  fun `mentre arriva sale di un soffio e non scende`() {
    val (p, shots) = oneWord("H ", 40, 1_000)
    val region = p.region(0, 1, 40 * 2 * 0.5f)
    val rest = shots.last()
    val full = rest.ink(region)
    val target = rest.centroidY(region)
    val moving = shots.filter { it.ink(region) / full in 0.15f..0.98f }.map { it.centroidY(region) - target }
    assertTrue("fotogrammi in arrivo: ${moving.size}", moving.size >= 3)
    assertTrue("parte un poco sotto il suo posto: $moving", moving.max() >= 0.75f)
    assertTrue("non va mai sopra il suo posto (non scende): $moving", moving.min() >= -0.4f)
    for (i in 1 until moving.size) {
      assertTrue("sale e basta: $moving", moving[i] <= moving[i - 1] + 0.3f)
    }
  }

  // ---- 4: le parole in attesa ----------------------------------------------------------------------------------

  @Test
  fun `le parole in attesa del loro turno non si vedono`() {
    var text by mutableStateOf("Uno ")
    val p = Placed()
    show { FluidRevealingText(AnnotatedString(text), TextStyle(fontSize = 22.sp), black, Modifier.width(340.dp).placed(p), onTextLayout = { p.layout = it }) }
    advance(200)
    val full = "Uno due tre quattro cinque sei sette otto nove dieci undici dodici "
    text = full
    val early = (1..3).map {
      frame()
      shot()
    }
    val start = full.indexOf("dodici")
    val region = p.region(start, start + 6, 22 * 2 * 0.35f)
    advance(2_000)
    val done = shot().ink(region)
    early.forEachIndexed { index, s ->
      val seen = s.ink(region) / done
      assertTrue("fotogramma ${index + 1} dopo il pezzo: «dodici» si vede già ($seen), il grigio d'attesa", seen <= 0.02f)
    }
  }

  // ---- 5: la fine della risposta -------------------------------------------------------------------------------

  @Test
  fun `a fine risposta le parole in volo finiscono da sole`() {
    var text by mutableStateOf("Ciao ")
    var open by mutableStateOf(true)
    val p = Placed()
    show { FluidRevealingText(AnnotatedString(text), TextStyle(fontSize = 22.sp), black, Modifier.width(340.dp).placed(p), onTextLayout = { p.layout = it }, reveal = open) }
    advance(200)
    val full = "Ciao a tutti quanti voi, buona sera "
    text = full
    advance(160)
    open = false
    val after = (1..2).map {
      frame()
      shot()
    }
    advance(1_500)
    val end = shot()
    val chars = (5 until full.length).filter { !full[it].isWhitespace() }
    val pad = 22 * 2 * 0.35f
    val flying = after.flatMap { s -> chars.map { s.ink(p.region(it, it + 1, pad)) / end.ink(p.region(it, it + 1, pad)) } }
    assertTrue("dopo il «fatto» qualche carattere è ancora a metà strada: ${flying.map { "%.2f".format(it) }}", flying.any { it in 0.15f..0.85f })
  }

  // ---- 6: le mezze parole ---------------------------------------------------------------------------------------

  @Test
  fun `una parola a meta' non si vede finche' non e' intera`() {
    var text by mutableStateOf("Una riga ")
    val p = Placed()
    show { FluidRevealingText(AnnotatedString(text), TextStyle(fontSize = 22.sp), black, Modifier.width(340.dp).placed(p), onTextLayout = { p.layout = it }) }
    advance(200)
    text = "Una riga va avan"
    advance(96)
    val start = "Una riga va ".length
    val region = p.region(start, start + 4, 22 * 2 * 0.35f)
    val half = shot().ink(region)
    text = "Una riga va avanti piano "
    advance(1_200)
    val whole = shot().ink(region)
    assertTrue("«avan» non deve vedersi prima che la parola sia intera: ${half / whole}", half / whole <= 0.05f)
  }

  // ---- 8: un pezzo grande ---------------------------------------------------------------------------------------

  @Test
  fun `un pezzo grande nasce in ordine, un pezzo dopo l'altro, senza blocchi`() {
    var text by mutableStateOf("Inizio ")
    var births: List<Long> = emptyList()
    show {
      CompositionLocalProvider(
        LocalFluidRevealProbe provides { tracker, now -> if (now != Long.MIN_VALUE) births = tracker.revealing.map { it.born } },
      ) {
        FluidRevealingText(AnnotatedString(text), TextStyle(fontSize = 18.sp), black, Modifier.width(340.dp))
      }
    }
    advance(200)
    text = "Inizio " + (1..30).joinToString(" ") { "parola$it" } + " "
    advance(256)
    val born = births.filter { it != RevealPending }
    assertTrue("tutti nati entro il ritardo massimo: ${born.size} su ${births.size}", born.size == births.size && born.isNotEmpty())
    for (i in 1 until born.size) assertTrue("in ordine", born[i] >= born[i - 1])
    val distinct = born.distinct().size
    assertTrue("ogni pezzo la sua nascita, non trenta parole nello stesso istante: $distinct su ${born.size}", distinct >= born.size * 0.9)
  }

  // ---- 9–10: la bolla --------------------------------------------------------------------------------------------

  @Test
  fun `nella bolla la riga nuova non e' tagliata e a fine risposta l'altezza non salta`() {
    var outcome by mutableStateOf<FluidBubbleOutcome>(FluidBubbleOutcome.None)
    var streaming by mutableStateOf(true)
    show {
      Column(Modifier.width(340.dp)) {
        FluidAssistantBubble(
          text = "Una riga di risposta.",
          streaming = streaming,
          contentKey = 1,
          outcome = outcome,
          modifier = Modifier.testTag("bolla"),
        )
      }
    }
    advance(1_200)
    val message = "Connessione persa, riprova"
    outcome = FluidBubbleOutcome.Failed(message)
    frame()
    frame()
    // La posizione e la misura vere del testo (non i limiti visibili, che il ritaglio della bolla accorcia).
    val node = compose.onNodeWithText(message).fetchSemanticsNode()
    val line = Rect(node.positionInWindow, androidx.compose.ui.geometry.Size(node.size.width.toFloat(), node.size.height.toFloat()))
    val growing = shot().ink(Rect(line.left, line.top, line.right, line.bottom))
    streaming = false
    frame()
    val heightAfterDone = compose.onNodeWithTag("bolla").fetchSemanticsNode().size.height
    advance(1_200)
    val finalHeight = compose.onNodeWithTag("bolla").fetchSemanticsNode().size.height
    val settled = shot().ink(Rect(line.left, line.top, line.right, line.bottom))
    assertTrue("la riga nuova si vede intera mentre la bolla cresce: ${growing / settled}", growing / settled >= 0.8f)
    assertTrue("a fine risposta l'altezza continua la sua molla ($heightAfterDone → $finalHeight)", heightAfterDone < finalHeight - 2)
  }

  // ---- 11: il pallino --------------------------------------------------------------------------------------------

  @Test
  fun `il pallino dell'elenco arriva con la sua parola`() {
    var md by mutableStateOf("Ecco un elenco:")
    show {
      Column(Modifier.width(340.dp)) {
        FluidMarkdown(md, streaming = true, animateFirst = true)
      }
    }
    advance(800)
    md = "Ecco un elenco:\n\n- Prima voce dell'elenco"
    val shots = (1..8).map {
      frame()
      shot()
    }
    val bullet = compose.onNodeWithText("•").fetchSemanticsNode().boundsInWindow
    val item = compose.onNodeWithText("Prima voce dell'elenco").fetchSemanticsNode().boundsInWindow
    val size = 16 * 2f
    val firstChar = Rect(item.left, item.top, item.left + size * 0.6f, item.top + size * 1.5f)
    val bulletRect = Rect(bullet.left, bullet.top, bullet.right, bullet.bottom)
    advance(1_500)
    val end = shot()
    val b0 = end.ink(bulletRect)
    val c0 = end.ink(firstChar)
    shots.forEachIndexed { index, s ->
      val b = s.ink(bulletRect) / b0
      val c = s.ink(firstChar) / c0
      assertTrue("fotogramma ${index + 1}: pallino $b, prima lettera $c: il pallino non arriva prima", b <= c + 0.2f)
    }
  }

  // ---- 12: «Ripeti la risposta» ----------------------------------------------------------------------------------

  @Test
  fun `ripeti la risposta riparte da una bolla vuota`() {
    show { NewElementsPage(onBack = {}, initial = "testo-arriva") }
    advance(600)
    compose.onNodeWithTag(F8p1Tags.Replay).performClick()
    advance(5_000)
    val node = compose.onAllNodesWithText("Certo!", substring = true).fetchSemanticsNodes().first().boundsInWindow
    val first = Rect(node.left, node.top, node.left + 70f, node.top + 44f)
    val before = shot().ink(first)
    compose.onNodeWithTag(F8p1Tags.Replay).performClick()
    advance(48)
    val again = shot().ink(first)
    assertTrue("«Certo!» deve riarrivare con la risposta nuova, non restare ferma: ${again / before}", again / before <= 0.5f)
  }

  // ---- 13: il testo che cambia -----------------------------------------------------------------------------------

  @Test
  fun `quando il testo cambia il vecchio esce sfocandosi mentre entra il nuovo`() {
    val texts = listOf(
      "Il primo testo che compare riga per riga, sfocato.",
      "Zeta: un secondo testo, diverso dal primo carattere.",
    )
    var index by mutableIntStateOf(0)
    val p = Placed()
    show {
      FluidArrivingText(
        texts[index],
        Modifier.width(300.dp).placed(p),
        style = TextStyle(fontSize = 20.sp),
        color = black,
        // Le righe che arrivano, come in M7: dalla M7b il testo intero di serie cambia di colpo (`Whole`, uscita `Cut`).
        arrival = dev.antigravity.fluidengine.ui.fluid.FluidTextArrival.Lines,
      )
    }
    advance(1_500)
    val region = Rect(p.origin.x - 30f, p.origin.y - 30f, p.origin.x + 600f + 30f, p.origin.y + 200f)
    val before = shot().ink(region)
    index = 1
    frame()
    val a1 = shot().ink(region) / before
    frame()
    val a2 = shot().ink(region) / before
    assertTrue("il testo vecchio non sparisce in un fotogramma: $a1, $a2", a1 >= 0.6f && a2 >= 0.5f)
  }

  // ---- il costo: una risposta lunga da un modello veloce ------------------------------------------------------------

  /**
   * Misura, non giudica (gira uguale sulla base e sulla correzione): una risposta di ~1000 caratteri in Markdown che
   * arriva a 24 caratteri ogni 32 ms (750 al secondo, un modello veloce) nella bolla vera. Stampa i millisecondi del filo
   * principale per fotogramma (composizione, layout e registrazione del disegno in Robolectric: una stima del lato CPU,
   * non della GPU) e quanti fotogrammi ridisegnano.
   */
  @Test
  fun `costo per fotogramma su una risposta lunga`() {
    val answer = listOf(F8p1Answer, F8p1Answer.replace("Certo!", "Poi"), F8p1Answer.replace("Certo!", "Infine")).joinToString("\n\n")
    var shown by mutableStateOf("")
    var streaming by mutableStateOf(true)
    show {
      Column(Modifier.width(360.dp)) {
        FluidAssistantBubble(text = shown, streaming = streaming, contentKey = 7)
      }
    }
    advance(400)
    val times = ArrayList<Double>()
    val draws = ArrayList<Double>()
    val window = compose.activity.window.decorView
    val node = android.graphics.RenderNode("M7-costo")
    var i = 0
    var frameIndex = 0
    while (i < answer.length || frameIndex < 400) {
      if (frameIndex % 2 == 0 && i < answer.length) {
        i = (i + 24).coerceAtMost(answer.length)
        shown = answer.substring(0, i)
        if (i == answer.length) streaming = false
      }
      val start = System.nanoTime()
      frame()
      times += (System.nanoTime() - start) / 1e6
      // In Robolectric la finestra non si ridisegna da sola: il disegno (la registrazione, il lato CPU) si forza e si misura.
      node.setPosition(0, 0, window.width, window.height)
      val drawStart = System.nanoTime()
      val canvas = node.beginRecording()
      try { window.draw(canvas) } finally { node.endRecording() }
      draws += (System.nanoTime() - drawStart) / 1e6
      frameIndex++
      if (i >= answer.length && frameIndex > 2 * answer.length / 24 + 80) break
    }
    fun List<Double>.line(): String {
      val steady = drop(10).sorted()
      val p95 = steady[(steady.size * 95 / 100).coerceAtMost(steady.size - 1)]
      return "media=${"%.2f".format(steady.average())} ms p95=${"%.2f".format(p95)} ms max=${"%.2f".format(steady.last())} ms"
    }
    println("M7-COSTO fotogrammi=${times.size - 10} composizione+layout ${times.line()} | disegno ${draws.line()} | caratteri=${answer.length}")
    compose.onAllNodesWithText("Infine", substring = true).fetchSemanticsNodes().let { assertTrue("la risposta è arrivata", it.isNotEmpty()) }
  }

  // ---- i fotogrammi per le tavole del rapporto (non giudicano: salvano) ------------------------------------------------
  //
  // Un fotogramma ogni 16 ms dell'orologio della prova, ritagliato sul testo, in
  // `build/m7-fotogrammi/<scena>-<chiaro|scuro>/f###.png`. Solo API pubbliche: le stesse catture sulla base e sulla
  // correzione.

  private fun showThemed(dark: Boolean, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
        FluidMotionPolicyProvider(FluidMotionPolicy.Default) {
          Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) { content() }
        }
      }
    }
  }

  private fun save(tag: String, dir: File, index: Int, padPx: Int = 24) {
    val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("M7")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    val left = (bounds.left.toInt() - padPx).coerceAtLeast(0)
    val top = (bounds.top.toInt() - padPx).coerceAtLeast(0)
    val right = (bounds.right.toInt() + padPx).coerceAtMost(image.width)
    val bottom = (bounds.bottom.toInt() + padPx).coerceAtMost(image.height)
    val crop = Bitmap.createBitmap(image, left, top, right - left, bottom - top)
    dir.mkdirs()
    File(dir, "f%03d.png".format(index)).outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun out(scene: String, dark: Boolean) = File("build/m7-fotogrammi/$scene-${if (dark) "scuro" else "chiaro"}").also {
    it.deleteRecursively()
  }

  /** La risposta di Aria come nella galleria: il modello finto a pezzi di 2–6 parole ogni 70–110 ms, per 2,4 s. */
  private fun answer(dark: Boolean) {
    var shown by mutableStateOf("")
    var streaming by mutableStateOf(true)
    showThemed(dark) {
      Column(Modifier.width(360.dp).testTag("bolla")) {
        FluidAssistantBubble(text = shown, streaming = streaming, contentKey = 1)
      }
    }
    repeat(4) { frame() }
    val dir = out("risposta", dark)
    val words = F8p1Answer.split(' ')
    var i = 0
    var chunk = 0
    var nextChunkAt = 0
    for (f in 0 until 150) {
      if (f >= nextChunkAt && i < words.size) {
        val take = 2 + (chunk * 7 % 5)
        i = (i + take).coerceAtMost(words.size)
        shown = words.take(i).joinToString(" ")
        chunk++
        nextChunkAt = f + ((70 + (chunk * 13 % 40)) / 16)
        if (i >= words.size) {
          shown = F8p1Answer
          streaming = false
        }
      }
      frame()
      save("bolla", dir, f, padPx = 8)
    }
  }

  @Test fun `risposta chiaro`() = answer(false)

  @Test fun `risposta scuro`() = answer(true)

  /** Una parola grande che nasce adesso, un fotogramma ogni 16 ms per 640 ms. */
  private fun word(dark: Boolean) {
    showThemed(dark) {
      FluidRevealingText(
        AnnotatedString("Parolona "),
        TextStyle(fontSize = 40.sp),
        MaterialTheme.colorScheme.onSurface,
        Modifier.testTag("parola"),
        animateFirst = true,
      )
    }
    val dir = out("parola", dark)
    for (f in 0 until 40) {
      frame()
      save("parola", dir, f)
    }
  }

  @Test fun `parola chiaro`() = word(false)

  @Test fun `parola scuro`() = word(true)

  /** «Cambia»: un testo che compare intero e poi cambia (dalla M7b compare e basta, e il vecchio esce sfocandosi). */
  private fun change(dark: Boolean) {
    val texts = listOf(
      "Il testo che arriva non compare tutto insieme: le righe entrano una dopo l'altra, sfocate, e si mettono a fuoco.",
      "Una descrizione caricata dalla rete, una nota riaperta, una risposta che cambia: il resto arriva dal primo carattere diverso.",
    )
    var index by mutableIntStateOf(0)
    showThemed(dark) {
      // Il colore esplicito: fuori da una FluidScreen il colore del contenuto resta nero anche in tema scuro (M7b).
      Box(Modifier.width(340.dp).testTag("cambia")) { FluidArrivingText(texts[index], color = MaterialTheme.colorScheme.onSurface) }
    }
    repeat(80) { frame() }
    val dir = out("cambia", dark)
    index = 1
    for (f in 0 until 45) {
      frame()
      save("cambia", dir, f)
    }
  }

  @Test fun `cambia chiaro`() = change(false)

  @Test fun `cambia scuro`() = change(true)

  // ---- 14: le righe di prima ------------------------------------------------------------------------------------

  @Test
  fun `mentre il testo arriva le righe di prima non si rifanno`() {
    val words = (
      "Il vetro liquido dell'engine rifrange ciò che sta sotto, si piega ai bordi e prende la luce dal dito; " +
        "i tasti crescono sotto il dito e lo seguono, il contenuto che cambia entra sfocato e si mette a fuoco, " +
        "e da fermo non ridisegna niente: è lo stesso vetro di Apple, rifatto con gli strumenti di Android."
      ).split(' ')
    var text by mutableStateOf("")
    val layouts = ArrayList<Pair<String, TextLayoutResult>>()
    show {
      Box(Modifier.width(280.dp)) {
        FluidRevealingText(
          AnnotatedString(text),
          MaterialTheme.typography.bodyLarge,
          black,
          onTextLayout = { layouts += text to it },
        )
      }
    }
    frame()
    words.forEach { w ->
      text += "$w "
      frame()
    }
    val moved = ArrayList<String>()
    for (k in 1 until layouts.size) {
      val (a, la) = layouts[k - 1]
      val (b, lb) = layouts[k]
      if (a.isEmpty() || !b.startsWith(a)) continue
      var i = 0
      while (i < a.length) {
        if (!a[i].isWhitespace() && (i == 0 || a[i - 1].isWhitespace())) {
          if (la.getLineForOffset(i) != lb.getLineForOffset(i)) moved += "«${a.substring(i).substringBefore(' ')}» dopo «${b.trim().substringAfterLast(' ')}»"
        }
        i++
      }
    }
    assertTrue("parole già sulle righe di prima che cambiano riga quando ne arriva un'altra: $moved", moved.isEmpty())
  }
}
