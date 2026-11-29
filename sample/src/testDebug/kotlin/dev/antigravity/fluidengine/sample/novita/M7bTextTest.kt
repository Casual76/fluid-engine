@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.aiui.chat.FluidComposerVoiceLine
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidArrivingText
import dev.antigravity.fluidengine.ui.fluid.FluidExpandableText
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidRevealingText
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.antigravity.fluidengine.ui.fluid.FluidTextMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidRevealProbe
import dev.antigravity.fluidengine.ui.fluid.RevealPending
import dev.antigravity.fluidengine.ui.fluid.RevealTracker
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M7b · le tre risposte di Alessio del 29 novembre 2026 sul testo che appare (seguito di M7):
 *
 * 1. **quanto sale una lettera lo sceglie l'app** ([FluidTextArrival.rise]: 0,1 del corpo di serie, 0,2 per ciò che deve
 *    apparire più lentamente);
 * 2. **il testo che compare tutto in una volta non ha animazione** («Cambia», una descrizione caricata, il resto dopo
 *    «altro»): compare e basta, e di serie anche il vecchio va via di colpo (scelta A delle 13:00: con l'uscita sfocata
 *    per ~80 ms si leggevano due testi); l'app può chiedere l'uscita sfocata;
 * 3. **la dettatura compare subito**, senza aspettare la parola dopo.
 *
 * Ogni prova mette nella stessa composizione, negli stessi fotogrammi, l'arrivo com'era in M7 (la «prima», che si può
 * ancora chiedere: [FluidTextArrival.Lines], [FluidTextArrival.Streaming]) e quello nuovo di serie (la «dopo»): la prima
 * mostra il difetto, la dopo no. Le prove guardano i pixel del testo vero o la sonda del tracker.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class M7bTextTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(millis: Long) = repeat(((millis + 15) / 16).toInt()) { frame() }

  private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
        FluidMotionPolicyProvider(FluidMotionPolicy.Default) {
          // 24 dp come M7: le regioni dell'inchiostro (fino a 40 px oltre il testo) restano sul bianco. Con 16 dp prendevano
          // il fondo grigio della finestra sotto la scatola, contato come inchiostro (la prima corsa del 29/11).
          Box(Modifier.background(if (dark) MaterialTheme.colorScheme.background else Color.White).padding(24.dp)) { content() }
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
      val box = clamp(r)
      val (l, t, rr, b) = listOf(box[0], box[1], box[2], box[3])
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
      val box = clamp(r)
      val (l, t, rr, b) = listOf(box[0], box[1], box[2], box[3])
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

    /** La prima e l'ultima riga con inchiostro (oltre il 2% della riga più piena): dove arriva l'alone sopra e sotto. */
    fun rows(r: Rect): String {
      val box = clamp(r)
      val (l, t, rr, b) = listOf(box[0], box[1], box[2], box[3])
      val row = IntArray(rr - l)
      val sums = FloatArray(b - t)
      for (y in t until b) {
        image.getPixels(row, 0, row.size, l, y, row.size, 1)
        var sum = 0f
        for (c in row) sum += dark(c)
        sums[y - t] = sum
      }
      val max = sums.maxOrNull() ?: 0f
      if (max <= 0f) return "vuoto"
      val first = sums.indexOfFirst { it > max * 0.02f } + t
      val last = sums.indexOfLast { it > max * 0.02f } + t
      return "$first–$last"
    }
  }

  /** Come le prove di M7: una ridisegnata forzata (Robolectric non ridisegna da solo), poi `PixelCopy` della finestra. */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("M7b")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun shot() = Shot(capture())

  /** Dove sta un testo: l'angolo e la misura in finestra, e il layout se il componente lo dà. */
  private class Placed {
    var origin: Offset = Offset.Zero
    var size: IntSize = IntSize.Zero
    var layout: TextLayoutResult? = null

    fun region(from: Int, to: Int, padY: Float): Rect {
      val l = layout!!
      var r = l.getBoundingBox(from)
      for (i in from + 1 until to) {
        val b = l.getBoundingBox(i)
        r = Rect(minOf(r.left, b.left), minOf(r.top, b.top), maxOf(r.right, b.right), maxOf(r.bottom, b.bottom))
      }
      return Rect(r.left + origin.x, r.top + origin.y - padY, r.right + origin.x, r.bottom + origin.y + padY)
    }
  }

  private fun Modifier.placed(p: Placed) = onGloballyPositioned {
    p.origin = it.positionInWindow()
    p.size = it.size
  }

  private val black = Color.Black

  // ---- 2: il testo che compare tutto in una volta -----------------------------------------------------------------

  @Test
  fun `il testo che compare intero compare e basta, e il vecchio va via come sceglie l'app`() {
    val short = "Breve."
    val long = "Zeta: un testo nuovo e lungo, che va su tre righe almeno, diverso dal primo carattere, e compare tutto insieme."
    var changed by mutableStateOf(false)
    val style = TextStyle(fontSize = 18.sp)
    val prima = Placed()
    val dopo = Placed()
    val sfocata = Placed()
    var dopoLeaving = false
    var dopoTokens = 0
    var sfocataLeaving = false
    show {
      Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Com'era in M7 (di serie fino a ieri): le righe arrivano una dopo l'altra, sfocate.
        FluidArrivingText(if (changed) long else short, Modifier.width(300.dp).placed(prima), style = style, color = black, arrival = FluidTextArrival.Lines)
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, _: Long ->
            if (changed) {
              dopoLeaving = dopoLeaving || tracker.leaving
              dopoTokens = maxOf(dopoTokens, tracker.revealing.size)
            }
          },
        ) {
          FluidArrivingText(if (changed) long else short, Modifier.width(300.dp).placed(dopo), style = style, color = black)
        }
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, _: Long -> if (changed) sfocataLeaving = sfocataLeaving || tracker.leaving },
        ) {
          // L'uscita sfocata, se l'app la chiede: il nuovo compare e basta lo stesso.
          FluidArrivingText(
            if (changed) long else short,
            Modifier.width(300.dp).placed(sfocata),
            style = style,
            color = black,
            arrival = FluidTextArrival.Whole.copy(exit = FluidTextExit.Blur),
          )
        }
      }
    }
    advance(1_200)
    val firstLine = dopo.size.height.toFloat()
    assertTrue("il testo breve sta su una riga: $firstLine", firstLine > 10f)
    changed = true
    val early = (1..2).map {
      frame()
      shot()
    }
    advance(1_500)
    val end = shot()
    // Le righe dopo la prima: lì il testo vecchio non c'era, c'è solo il nuovo.
    fun below(p: Placed) = Rect(p.origin.x, p.origin.y + firstLine + 8f, p.origin.x + p.size.width, p.origin.y + p.size.height + 4f)
    assertTrue("il testo nuovo va su più righe: ${dopo.size.height} contro $firstLine", dopo.size.height > 2.5f * firstLine)
    val fullPrima = end.ink(below(prima))
    val fullDopo = end.ink(below(dopo))
    val fullSfocata = end.ink(below(sfocata))
    early.forEachIndexed { index, s ->
      val p = s.ink(below(prima)) / fullPrima
      val d = s.ink(below(dopo)) / fullDopo
      val b = s.ink(below(sfocata)) / fullSfocata
      println("M7b-INTERO fotogramma ${index + 1}: prima (righe, M7) $p · dopo (di serie) $d · uscita sfocata chiesta $b")
      assertTrue("prima (M7, riga per riga): al fotogramma ${index + 1} le righe nuove non sono ancora dentro ($p)", p < 0.5f)
      assertTrue("dopo: al fotogramma ${index + 1} il testo nuovo è già tutto dentro ($d)", d > 0.95f)
      assertTrue("uscita sfocata: al fotogramma ${index + 1} il testo nuovo è già tutto dentro ($b)", b > 0.95f)
    }
    assertEquals("di serie nessun pezzo in arrivo", 0, dopoTokens)
    assertFalse("di serie anche il vecchio va via di colpo", dopoLeaving)
    assertTrue("se l'app chiede l'uscita sfocata, il vecchio esce sfocandosi anche se il nuovo non ha animazione", sfocataLeaving)
  }

  /**
   * La scelta A di Alessio (29/11, 13:00). Con l'uscita sfocata (la consegna delle 11) il nuovo era pieno dal primo
   * fotogramma e il vecchio restava nitido sopra di lui per ~80 ms: due testi leggibili insieme. Di serie, ora, il vecchio
   * va via di colpo: dal primo fotogramma si vede solo il testo nuovo, uguale a quello finito.
   */
  @Test
  fun `quando il testo compare e basta nessun fotogramma mostra due testi`() {
    val texts = listOf(
      "Il testo che compare tutto in una volta non ha animazione: compare e basta, senza righe che arrivano.",
      "Una descrizione caricata dalla rete, una nota riaperta, una risposta che cambia: il resto compare dal primo carattere diverso.",
    )
    var index by mutableIntStateOf(0)
    val style = TextStyle(fontSize = 18.sp)
    val prima = Placed()
    val dopo = Placed()
    show {
      Column(verticalArrangement = Arrangement.spacedBy(40.dp)) {
        // La consegna delle 11: il nuovo compare e basta, il vecchio esce sfocandosi.
        FluidArrivingText(texts[index], Modifier.width(300.dp).placed(prima), style = style, color = black, arrival = FluidTextArrival.Whole.copy(exit = FluidTextExit.Blur))
        // Di serie: anche il vecchio va via di colpo.
        FluidArrivingText(texts[index], Modifier.width(300.dp).placed(dopo), style = style, color = black)
      }
    }
    advance(1_200)
    index = 1
    val frames = (1..20).map {
      frame()
      shot()
    }
    advance(1_000)
    val end = shot()
    fun around(p: Placed) = Rect(p.origin.x - 12f, p.origin.y - 12f, p.origin.x + p.size.width + 12f, p.origin.y + p.size.height + 12f)
    val fullPrima = end.ink(around(prima))
    val fullDopo = end.ink(around(dopo))
    val p = frames.map { it.ink(around(prima)) / fullPrima }
    val d = frames.map { it.ink(around(dopo)) / fullDopo }
    fun List<Float>.line() = joinToString(" ") { "%.2f".format(it) }
    println("M7b-DUE-TESTI inchiostro contro il testo finito, un fotogramma ogni 16 ms: prima (uscita sfocata) ${p.line()} · dopo (di serie) ${d.line()}")
    assertTrue("prima (uscita sfocata): nei primi fotogrammi c'è il testo vecchio sopra il nuovo (${p.line()})", p.take(4).max() >= 1.3f)
    d.forEachIndexed { i, r ->
      assertTrue("dopo: al fotogramma ${i + 1} c'è solo il testo nuovo, uguale a quello finito (${d.line()})", kotlin.math.abs(r - 1f) <= 0.01f)
    }
  }

  @Test
  fun `dopo altro il resto compare e basta, e altro va via di colpo`() {
    var clicked = false
    var primaTokens = 0
    var dopoTokens = 0
    var dopoLeaving = false
    show {
      Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, _: Long -> if (clicked) primaTokens = maxOf(primaTokens, tracker.revealing.size) },
        ) {
          // Com'era in M7: aperto, le righe nuove arrivavano una dopo l'altra.
          FluidExpandableText(F8p1Description, Modifier.width(340.dp).testTag("prima"), collapsedMaxLines = 2, arrival = FluidTextArrival.Lines)
        }
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, _: Long ->
            if (clicked) {
              dopoTokens = maxOf(dopoTokens, tracker.revealing.size)
              dopoLeaving = dopoLeaving || tracker.leaving
            }
          },
        ) {
          FluidExpandableText(F8p1Description, Modifier.width(340.dp).testTag("dopo"), collapsedMaxLines = 2)
        }
      }
    }
    advance(300)
    clicked = true
    compose.onNodeWithTag("prima").performClick()
    compose.onNodeWithTag("dopo").performClick()
    advance(1_500)
    assertEquals("tutti e due aperti", 2, compose.onAllNodesWithText(F8p1Description).fetchSemanticsNodes().size)
    println("M7b-ALTRO pezzi in arrivo: prima (righe, M7) $primaTokens · dopo (di serie) $dopoTokens · uscita sfocata di «… altro» $dopoLeaving")
    assertTrue("prima (M7): le righe nuove arrivavano a pezzi ($primaTokens)", primaTokens > 0)
    assertEquals("dopo: il resto compare e basta, nessun pezzo in arrivo", 0, dopoTokens)
    assertFalse("dopo: «… altro» va via di colpo (l'uscita di serie del testo intero)", dopoLeaving)
  }

  // ---- 3: la dettatura --------------------------------------------------------------------------------------------

  @Test
  fun `la dettatura compare subito, senza aspettare la parola dopo`() {
    var partial by mutableStateOf("Ciao")
    var changed = false
    val tail = "Ciao ".length
    var primaFirst = Long.MIN_VALUE
    var primaBorn = Long.MIN_VALUE
    var dopoFirst = Long.MIN_VALUE
    var dopoBorn = Long.MIN_VALUE
    show {
      Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, now: Long ->
            if (changed && now != Long.MIN_VALUE) {
              if (primaFirst == Long.MIN_VALUE) primaFirst = now
              val s = tracker.revealing.firstOrNull { it.start == tail }
              if (s != null && s.born != RevealPending && primaBorn == Long.MIN_VALUE) primaBorn = s.born
            }
          },
        ) {
          // La riga della voce com'era in M7: l'arrivo del testo generato, che aspetta la fine dell'ultima parola.
          Box(Modifier.width(340.dp)) {
            FluidRevealingText(AnnotatedString(partial), MaterialTheme.typography.bodyLarge, black, animateFirst = true)
          }
        }
        CompositionLocalProvider(
          LocalFluidRevealProbe provides { tracker: RevealTracker, now: Long ->
            if (changed && now != Long.MIN_VALUE) {
              if (dopoFirst == Long.MIN_VALUE) dopoFirst = now
              val s = tracker.revealing.firstOrNull { it.start == tail }
              if (s != null && s.born != RevealPending && dopoBorn == Long.MIN_VALUE) dopoBorn = s.born
            }
          },
        ) {
          // La riga della voce vera del composer.
          Box(Modifier.width(340.dp)) { FluidComposerVoiceLine(partial = partial, transcribing = false, amplitude = { 0f }, onTap = {}) }
        }
      }
    }
    advance(800)
    changed = true
    // Il riconoscitore manda «stai» intera, senza lo spazio dopo: è l'ultima parola detta.
    partial = "Ciao stai"
    advance(600)
    assertTrue("prima: «stai» è nata", primaBorn != Long.MIN_VALUE)
    assertTrue("dopo: «stai» è nata", dopoBorn != Long.MIN_VALUE)
    val primaMs = (primaBorn - primaFirst) / 1_000_000L
    val dopoMs = (dopoBorn - dopoFirst) / 1_000_000L
    println("M7b-DETTATURA «stai» nasce dopo: prima (M7) $primaMs ms · dopo (riga della voce) $dopoMs ms")
    assertTrue("prima (M7): l'ultima parola aspettava la parola dopo, fino a ${FluidTextMotion.TailHoldMillis} ms ($primaMs ms)", primaMs >= 150L)
    assertTrue("dopo: l'ultima parola detta compare subito ($dopoMs ms)", dopoMs <= 48L)
  }

  // ---- 1: quanto sale una lettera ---------------------------------------------------------------------------------

  @Test
  fun `quanto sale una lettera lo sceglie l'app - 0,1 o 0,2 del corpo, o niente`() {
    val arrivals = listOf(
      FluidTextArrival.Streaming,
      FluidTextArrival.Streaming.copy(rise = FluidTextMotion.ArrivalRiseSlow),
      FluidTextArrival.Streaming.copy(rise = 0f),
    )
    val places = arrivals.map { Placed() }
    show {
      Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        arrivals.forEachIndexed { index, arrival ->
          val p = places[index]
          FluidRevealingText(
            AnnotatedString("H "),
            TextStyle(fontSize = 40.sp),
            black,
            Modifier.placed(p),
            onTextLayout = { p.layout = it },
            animateFirst = true,
            arrival = arrival,
          )
        }
      }
    }
    val shots = ArrayList<Shot>()
    repeat(60) {
      frame()
      shots += shot()
    }
    val rest = shots.last()
    val regions = places.map { it.region(0, 1, 40 * 2 * 0.5f) }
    // Lo stesso istante per le tre «H»: la stessa opacità e la stessa sfocatura, cambia solo la salita.
    val still = regions[2]
    val full = rest.ink(still)
    val frames = shots.filter { it.ink(still) / full in 0.15f..0.98f }
    fun offset(shot: Shot, k: Int) = shot.centroidY(regions[k]) - rest.centroidY(regions[k])
    // La salita si misura contro la copia ferma, nello stesso fotogramma: opacità e sfocatura sono le stesse e ciò che non
    // è salita si toglie (alla prima corsa del 29/11 il fondo grigio sotto la scatola spostava il baricentro della ferma di
    // 4 px quando la lettera era ancora leggera).
    val fast = frames.map { offset(it, 0) - offset(it, 2) }
    val slow = frames.map { offset(it, 1) - offset(it, 2) }
    val blurOnly = frames.map { offset(it, 2) }
    fun List<Float>.line() = joinToString(" ") { "%.2f".format(it) }
    println("M7b-SALITA fotogrammi ${frames.size} · 0,1 contro ferma: ${fast.line()} · 0,2 contro ferma: ${slow.line()} · ferma contro finita (solo sfocatura): ${blurOnly.line()}")
    frames.forEachIndexed { i, s ->
      println("M7b-SALITA-BORDI fotogramma $i: righe d'inchiostro della ferma ${s.rows(still)} · finita ${rest.rows(still)}")
    }
    assertTrue("fotogrammi in arrivo: ${frames.size}", frames.size >= 3)
    assertTrue("0,1 del corpo: parte un poco sotto il suo posto (${fast.line()})", fast.max() >= 0.75f)
    for (i in frames.indices) {
      // Sotto 1,5 px il testo si disegna su pixel interi: mezzo pixel e un pixel escono tutti e due come un pixel.
      if (fast[i] < 1.5f) continue
      val ratio = slow[i] / fast[i]
      assertTrue("0,2 sale il doppio di 0,1 nello stesso istante: fotogramma $i, $ratio (${slow.line()} contro ${fast.line()})", ratio in 1.7f..2.3f)
    }
    assertTrue("non vanno mai sopra il loro posto (non scendono): ${fast.line()} · ${slow.line()}", fast.min() >= -0.4f && slow.min() >= -0.4f)
    for (i in 1 until frames.size) {
      assertTrue("sale e basta: ${fast.line()}", fast[i] <= fast[i - 1] + 0.3f)
      assertTrue("sale e basta: ${slow.line()}", slow[i] <= slow[i - 1] + 0.3f)
    }
  }

  // ---- i fotogrammi per le tavole del rapporto (non giudicano: salvano) ------------------------------------------------
  //
  // Un fotogramma ogni 16 ms dell'orologio della prova, ritagliato su ciascun testo, in
  // `build/m7b-fotogrammi/<scena>-<prima|dopo>-<chiaro|scuro>/f###.png`.

  private fun save(tag: String, dir: File, index: Int, image: Bitmap, padPx: Int = 24) {
    val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val left = (bounds.left.toInt() - padPx).coerceAtLeast(0)
    val top = (bounds.top.toInt() - padPx).coerceAtLeast(0)
    val right = (bounds.right.toInt() + padPx).coerceAtMost(image.width)
    val bottom = (bounds.bottom.toInt() + padPx).coerceAtMost(image.height)
    val crop = Bitmap.createBitmap(image, left, top, right - left, bottom - top)
    dir.mkdirs()
    File(dir, "f%03d.png".format(index)).outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun out(scene: String, side: String, dark: Boolean) =
    File("build/m7b-fotogrammi/$scene-$side-${if (dark) "scuro" else "chiaro"}").also { it.deleteRecursively() }

  private fun saveBoth(scene: String, dark: Boolean, frames: Int, padPx: Int = 24, before: (Int) -> Unit = {}) {
    val prima = out(scene, "prima", dark)
    val dopo = out(scene, "dopo", dark)
    for (f in 0 until frames) {
      before(f)
      frame()
      val image = capture()
      save("prima", prima, f, image, padPx)
      save("dopo", dopo, f, image, padPx)
    }
  }

  /** «Cambia»: un testo che compare intero e poi cambia. Prima: riga per riga (M7). Dopo: cambia di colpo (M7b). */
  private fun change(dark: Boolean) {
    val texts = listOf(
      "Il testo che compare tutto in una volta non ha animazione: compare e basta, senza righe che arrivano.",
      "Una descrizione caricata dalla rete, una nota riaperta, una risposta che cambia: il resto compare dal primo carattere diverso.",
    )
    var index by mutableIntStateOf(0)
    show(dark) {
      Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
        // Il colore esplicito: fuori da una FluidScreen il colore del contenuto resta nero anche in tema scuro.
        val ink = MaterialTheme.colorScheme.onSurface
        Box(Modifier.width(340.dp).testTag("prima")) { FluidArrivingText(texts[index], color = ink, arrival = FluidTextArrival.Lines) }
        Box(Modifier.width(340.dp).testTag("dopo")) { FluidArrivingText(texts[index], color = ink) }
      }
    }
    repeat(80) { frame() }
    index = 1
    saveBoth("cambia", dark, 45)
  }

  @Test fun `tavola cambia chiaro`() = change(false)

  @Test fun `tavola cambia scuro`() = change(true)

  /** «Cambia», l'uscita: prima il vecchio esce sfocandosi (la consegna delle 11), dopo va via di colpo (scelta A). */
  private fun changeExit(dark: Boolean) {
    val texts = listOf(
      "Il testo che compare tutto in una volta non ha animazione: compare e basta, senza righe che arrivano.",
      "Una descrizione caricata dalla rete, una nota riaperta, una risposta che cambia: il resto compare dal primo carattere diverso.",
    )
    var index by mutableIntStateOf(0)
    show(dark) {
      Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
        val ink = MaterialTheme.colorScheme.onSurface
        Box(Modifier.width(340.dp).testTag("prima")) {
          FluidArrivingText(texts[index], color = ink, arrival = FluidTextArrival.Whole.copy(exit = FluidTextExit.Blur))
        }
        Box(Modifier.width(340.dp).testTag("dopo")) { FluidArrivingText(texts[index], color = ink) }
      }
    }
    repeat(80) { frame() }
    index = 1
    saveBoth("uscita", dark, 30)
  }

  @Test fun `tavola uscita chiaro`() = changeExit(false)

  @Test fun `tavola uscita scuro`() = changeExit(true)

  /** «altro»: prima le righe nuove arrivavano (M7), dopo il resto compare e basta e «… altro» va via di colpo. */
  private fun more(dark: Boolean) {
    show(dark) {
      Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
        FluidExpandableText(F8p1Description, Modifier.width(340.dp).testTag("prima"), collapsedMaxLines = 2, arrival = FluidTextArrival.Lines)
        FluidExpandableText(F8p1Description, Modifier.width(340.dp).testTag("dopo"), collapsedMaxLines = 2)
      }
    }
    repeat(20) { frame() }
    compose.onNodeWithTag("prima").performClick()
    compose.onNodeWithTag("dopo").performClick()
    saveBoth("altro", dark, 50)
  }

  @Test fun `tavola altro chiaro`() = more(false)

  @Test fun `tavola altro scuro`() = more(true)

  /** La dettatura: il riconoscitore manda la frase intera ogni 250 ms. Prima: l'ultima parola aspettava; dopo: subito. */
  private fun dictation(dark: Boolean) {
    val partials = listOf("Ciao", "Ciao come", "Ciao come stai", "Ciao come stai oggi")
    var index by mutableIntStateOf(0)
    show(dark) {
      Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
        val ink = MaterialTheme.colorScheme.onSurface
        val style = MaterialTheme.typography.bodyLarge
        Box(Modifier.width(340.dp).testTag("prima")) { FluidRevealingText(AnnotatedString(partials[index]), style, ink, animateFirst = true) }
        Box(Modifier.width(340.dp).testTag("dopo")) {
          FluidRevealingText(AnnotatedString(partials[index]), style, ink, animateFirst = true, arrival = FluidTextArrival.Dictation)
        }
      }
    }
    repeat(40) { frame() }
    saveBoth("dettatura", dark, 80, padPx = 16) { f -> if (f % 16 == 0 && f / 16 + 1 < partials.size) index = f / 16 + 1 }
  }

  @Test fun `tavola dettatura chiaro`() = dictation(false)

  @Test fun `tavola dettatura scuro`() = dictation(true)

  /** Quanto sale: 0,1 del corpo (di serie, sopra) e 0,2 (per ciò che deve apparire più lentamente, sotto). */
  private fun rise(dark: Boolean) {
    show(dark) {
      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val ink = MaterialTheme.colorScheme.onSurface
        FluidRevealingText(AnnotatedString("Parolona "), TextStyle(fontSize = 40.sp), ink, Modifier.testTag("prima"), animateFirst = true)
        FluidRevealingText(
          AnnotatedString("Parolona "),
          TextStyle(fontSize = 40.sp),
          ink,
          Modifier.testTag("dopo"),
          animateFirst = true,
          arrival = FluidTextArrival.Streaming.copy(rise = FluidTextMotion.ArrivalRiseSlow),
        )
      }
    }
    saveBoth("salita", dark, 40)
  }

  @Test fun `tavola salita chiaro`() = rise(false)

  @Test fun `tavola salita scuro`() = rise(true)
}
