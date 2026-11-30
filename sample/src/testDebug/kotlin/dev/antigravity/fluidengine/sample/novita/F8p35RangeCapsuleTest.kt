package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import java.io.File
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.35 · Il calendario: la selezione di un periodo. Alessio (29/11, 17:10, Tab S9 in formato telefono, «I voti di un
 * periodo», dal 9 al 20 novembre): la fascia della prima riga finiva sul 15 con un cerchio in più, la seconda ripartiva
 * dal 16 con un altro cerchio, e solo il 9 e il 20 erano pieni. Scelta delle 17:20, «Capsula per riga»:
 *  - ogni riga del periodo è **una forma piena sola** nell'accento, arrotondata all'inizio, alla fine e dove va a capo;
 *  - **tutti** i giorni del periodo hanno lo stesso numero (l'inchiostro del tema sull'accento, `onPrimary`), il primo e
 *    l'ultimo come quelli in mezzo; «oggi» dentro il periodo è in semigrassetto;
 *  - un periodo di un giorno è un cerchio;
 *  - lo stesso col testo grande (130% e 200%), e sopra «Foto chiara» e «Foto scura».
 *
 * Le prove guardano i pixel (PixelCopy della finestra): per ogni riga del periodo due linee orizzontali sopra le cifre,
 * al 62% e all'88% del raggio della forma. Su ognuna ci deve essere **un tratto solo** di accento pieno, che comincia e
 * finisce dove lo mette una capsula col centro delle estremità sul centro del primo e dell'ultimo giorno della riga; la
 * linea più alta deve essere più corta a tutti e due i capi (il bordo è arrotondato, non dritto). Due righe vicine non si
 * toccano. Ogni numero del periodo sta sull'accento pieno e fa almeno 4,5:1. Le catture e la tabella `misure.tsv` vanno
 * in `sample/build/reports/f8-35/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F8p35RangeCapsuleTest : R4EgPhoneBase() {
  private val out = File("build/reports/f8-35").apply { mkdirs() }
  private var onAccent = Color.Unspecified
  private val problems = ArrayList<String>()
  private val table = ArrayList<String>()

  /**
   * I tre periodi: quello della scena (due righe), uno su tre righe con oggi (il 24) dentro, e un giorno solo; con la frase
   * che la scena scrive sotto (F8.35b: un giorno solo e' «1 giorno», non «1 giorni»).
   */
  private enum class Period(val label: String, val first: Int, val last: Int, val readout: String) {
    TwoRows("due-righe", 9, 20, "Dal 9/11 al 20/11: 12 giorni, 288 ore"),
    ThreeRows("tre-righe", 9, 27, "Dal 9/11 al 27/11: 19 giorni, 456 ore"),
    OneDay("un-giorno", 12, 12, "Dal 12/11 al 12/11: 1 giorno, 24 ore"),
  }

  @Test fun ogniRigaDelPeriodoEUnaCapsulaPiena() {
    for (dark in listOf(false, true)) {
      for (period in Period.entries) {
        mountRange(dark, 1f)
        choose(period)
        measure(period, dark, 1f, "pagina")
      }
    }
    finish("testo-normale")
  }

  @Test fun colTestoGrandeAl200PerCento() {
    for (dark in listOf(false, true)) {
      for (period in Period.entries) {
        mountRange(dark, 2f)
        choose(period)
        measure(period, dark, 2f, "pagina")
      }
    }
    finish("testo-200")
  }

  @Test fun colTestoAl130PerCento() {
    mountRange(false, 1.3f)
    measure(Period.TwoRows, false, 1.3f, "pagina")
    finish("testo-130")
  }

  /** «Foto chiara» e «Foto scura», i due sfondi della scena: il calendario sta su un pannello di vetro sopra la foto. */
  @Test fun sulleFotoLaCapsulaEINumeriSiLeggono() {
    for (dark in listOf(false, true)) {
      for (ground in listOf("Foto chiara", "Foto scura")) {
        mountRange(dark, 1f)
        chooseGround(ground)
        measure(Period.TwoRows, dark, 1f, if (ground == "Foto chiara") "foto-chiara" else "foto-scura")
      }
    }
    finish("foto")
  }

  // --- la scena ----------------------------------------------------------------------------------------------------------

  private fun mountRange(dark: Boolean, fontScale: Float) = mount(null, dark) {
    onAccent = MaterialTheme.colorScheme.onPrimary
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
      NewElementsPageAt(onBack = {}, initial = "calendario-intervallo")
    }
  }

  /** La scena parte dal 9 al 20: il periodo si cambia coi tocchi di TalkBack (un tocco a periodo completo ricomincia). */
  private fun choose(period: Period) {
    when (period) {
      Period.TwoRows -> Unit
      Period.ThreeRows -> { tapDay(9); tapDay(27) }
      Period.OneDay -> { tapDay(12); tapDay(12) }
    }
    val readout = compose.onNodeWithTag(F8p8Tags.Readout, useUnmergedTree = true).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    check(readout.startsWith("Dal ${period.first}/11 al ${period.last}/11")) { "${period.label}: la scena dice «$readout»" }
    if (readout != period.readout) problems += "${period.label}: la scena scrive «$readout», non «${period.readout}»"
  }

  private fun chooseGround(label: String) {
    val node = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes()
      .first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    advance(1_400)
  }

  private fun dayNode(day: Int): SemanticsNode = compose.onAllNodes(
    SemanticsMatcher("il giorno $day novembre") { node ->
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "$day novembre" || it.startsWith("$day novembre,") } == true
    },
  ).fetchSemanticsNodes().first()

  private fun tapDay(day: Int) {
    val node = dayNode(day)
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    advance(400)
  }

  /** Una cella del mese, senza il taglio dei contenitori (col testo grande la griglia scorre di lato). */
  private class Cell(val day: Int, val left: Float, val top: Float, val width: Float, val height: Float) {
    val cx: Float get() = left + width / 2f
    val cy: Float get() = top + height / 2f
  }

  private fun cell(day: Int): Cell {
    val n = dayNode(day)
    return Cell(day, n.positionInWindow.x, n.positionInWindow.y, n.size.width.toFloat(), n.size.height.toFloat())
  }

  private fun scrollNodes(key: androidx.compose.ui.semantics.SemanticsPropertyKey<*>): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(key)).fetchSemanticsNodes()
      .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }

  /** Col testo grande il periodo può finire sotto lo schermo: la pagina scorre finché la prima riga è a 150 dp dall'alto. */
  private fun bringIntoView(period: Period) {
    val last = cell(period.last)
    val height = compose.activity.window.decorView.height
    if (last.top + last.height <= height - 40f * px) return
    val page = scrollNodes(SemanticsProperties.VerticalScrollAxisRange).maxByOrNull { it.size.width.toLong() * it.size.height } ?: return
    val by = cell(period.first).top - 150f * px
    compose.runOnUiThread { page.config[SemanticsActions.ScrollBy].action?.invoke(0f, by) }
    advance(700)
  }

  /** La griglia che scorre di lato col testo grande, se c'è. */
  private fun gridScroll(calendar: Rect): SemanticsNode? = scrollNodes(SemanticsProperties.HorizontalScrollAxisRange)
    .firstOrNull { calendar.contains(it.boundsInWindow.center) }

  // --- la misura ---------------------------------------------------------------------------------------------------------

  private fun measure(period: Period, dark: Boolean, scale: Float, ground: String) {
    bringIntoView(period)
    val calendar = compose.onNodeWithTag(F8p8Tags.Calendar).fetchSemanticsNode().boundsInWindow
    val name = "${period.label}-${theme(dark)}-${(scale * 100).toInt()}-$ground"
    // Le estremità di ogni riga controllate almeno una volta: col testo grande la riga intera non entra nello schermo.
    val seen = HashMap<String, Int>()
    val grid = gridScroll(calendar)
    val shots = if (grid == null) 1 else 2
    for (shotIndex in 0 until shots) {
      if (shotIndex == 1) {
        compose.runOnUiThread { grid!!.config[SemanticsActions.ScrollBy].action?.invoke(100_000f, 0f) }
        advance(500)
      }
      val shot = capture()
      val suffix = if (shots == 1) "" else if (shotIndex == 0) "-inizio" else "-fine"
      save(shot, "$name$suffix")
      val window = Rect(maxOf(calendar.left, 0f), maxOf(calendar.top, 110f * px), minOf(calendar.right, shot.width.toFloat()),
        minOf(calendar.bottom, shot.height.toFloat()))
      val days = (period.first..period.last).map(::cell)
      val weeks = days.groupBy { (it.cy / 4f).toInt() }.values.map { w -> w.sortedBy { it.cx } }.sortedBy { it.first().cy }
      for ((index, week) in weeks.withIndex()) {
        val label = "$name$suffix riga ${week.first().day}–${week.last().day}"
        val ends = checkWeek(shot, label, week, window, weeks.getOrNull(index + 1))
        seen.merge("${week.first().day}", ends, Int::or)
      }
      checkNumbers(shot, "$name$suffix", days, window)
    }
    for ((week, ends) in seen) {
      if (ends != 3) problems += "$name riga dal $week: estremità controllate $ends su 3 (1 sinistra, 2 destra)"
    }
  }

  /**
   * Una riga del periodo: un tratto solo di accento pieno su due linee sopra le cifre, coi capi dove li mette la capsula e
   * arrotondati; la riga dopo non tocca questa. Restituisce le estremità controllate (1 la sinistra, 2 la destra).
   */
  private fun checkWeek(shot: Bitmap, label: String, week: List<Cell>, window: Rect, next: List<Cell>?): Int {
    val accent = primary.toArgb()
    val first = week.first()
    val last = week.last()
    // Il bordo alto della forma: scendendo dal bordo della cella al centro di un giorno visibile (le cifre stanno più in basso).
    val probe = week.firstOrNull { it.cx in window.left + 2f..window.right - 2f } ?: return 0
    val x = probe.cx.toInt()
    val y0 = probe.top.toInt().coerceAtLeast(0)
    val top = (y0..probe.cy.toInt()).firstOrNull { isFill(shot.getPixel(x, it), accent) }
    if (top == null) {
      problems += "$label: sopra il ${probe.day} non c'è l'accento pieno"
      return 0
    }
    val half = probe.cy - top
    // Le due linee stanno sopra le cifre anche se il numero non e' proprio al centro: al 62% e all'88% del raggio.
    val y1 = (probe.cy - MidLine * half).toInt()
    val y2 = (probe.cy - HighLine * half).toInt()
    val from = maxOf(window.left, first.cx - first.width * 0.5f).toInt()
    val to = minOf(window.right, last.cx + last.width * 0.5f).toInt() - 1
    val mid = runs(shot, y1, from, to, accent)
    val high = runs(shot, y2, from, to, accent)
    val tol = 3f + 0.06f * half
    var ends = 0
    val line = StringBuilder()
    if (mid.size != 1 || high.size != 1) {
      problems += "$label: ${mid.size} tratti pieni a metà altezza e ${high.size} in alto, non uno solo: $mid $high"
    } else {
      val m = mid.single()
      val h = high.single()
      val leftExpected = first.cx - MidChord * half
      val rightExpected = last.cx + MidChord * half
      if (leftExpected >= window.left + 2f) {
        ends = ends or 1
        if (abs(m.first - leftExpected) > tol) problems += "$label: comincia a ${m.first}, la capsula a ${leftExpected.toInt()}"
        if (h.first - m.first < 0.18f * half) problems += "$label: a sinistra il bordo è dritto (${h.first - m.first} px su ${half.toInt()})"
      } else if (m.first > window.left + 3f) {
        problems += "$label: a sinistra si ferma a ${m.first} prima del bordo della griglia (${window.left.toInt()})"
      }
      if (rightExpected <= window.right - 2f) {
        ends = ends or 2
        if (abs(m.last - rightExpected) > tol) problems += "$label: finisce a ${m.last}, la capsula a ${rightExpected.toInt()}"
        if (m.last - h.last < 0.18f * half) problems += "$label: a destra il bordo è dritto (${m.last - h.last} px su ${half.toInt()})"
      } else if (m.last < window.right - 4f) {
        problems += "$label: a destra si ferma a ${m.last} prima del bordo della griglia (${window.right.toInt()})"
      }
      line.append("${m.first}\t${m.last}\t${leftExpected.toInt()}\t${rightExpected.toInt()}\t${h.first - m.first}\t${m.last - h.last}")
    }
    // Due righe vicine non si toccano: fra il fondo di questa e la cima della dopo c'è il fondo della pagina.
    var gap = "-"
    if (next != null) {
      val below = next.firstOrNull { abs(it.cx - probe.cx) < 1f } ?: next.firstOrNull { it.cx in window.left + 2f..window.right - 2f }
      if (below != null && below.cx in window.left + 2f..window.right - 2f) {
        val gx = (if (abs(below.cx - probe.cx) < 1f) probe.cx else below.cx).toInt()
        val column = (probe.cy.toInt()..below.cy.toInt()).map { isFill(shot.getPixel(gx, it), accent) }
        // Dal centro di questa riga si scende: le cifre interrompono la forma, ma fra le due righe ci vuole almeno un pixel vuoto
        // dopo il fondo della forma di sopra e prima della cima di quella di sotto.
        val bottom = (probe.cy + half).toInt()
        val nextTop = (below.cy - half).toInt()
        val between = (bottom - probe.cy.toInt() + 1..nextTop - probe.cy.toInt() - 1).count { it in column.indices && !column[it] }
        gap = between.toString()
        if (between < 1) problems += "$label: tocca la riga di sotto (nessun pixel libero fra le due forme)"
      }
    }
    val ground = shot.getPixel(x, (top - 3).coerceAtLeast(0))
    val edge = ratio(luminance(accent), luminance(ground))
    table += listOf(label, "%.1f".format(Locale.ROOT, half), line.ifEmpty { "-\t-\t-\t-\t-\t-" }, gap, "%.2f".format(Locale.ROOT, edge))
      .joinToString("\t")
    return ends
  }

  /**
   * Ogni numero del periodo: sta sull'accento pieno, ha l'inchiostro del tema sull'accento (`onPrimary`), fa almeno 4,5:1, e
   * ha lo stesso peso degli altri; oggi più pesante.
   */
  private fun checkNumbers(shot: Bitmap, name: String, days: List<Cell>, window: Rect) {
    val accent = primary.toArgb()
    val weights = HashMap<Int, FontWeight?>()
    for (d in days) {
      if (d.cx - d.width * 0.3f < window.left || d.cx + d.width * 0.3f > window.right) continue
      if (d.cy - d.height * 0.3f < window.top || d.cy + d.height * 0.3f > window.bottom) continue
      val text = compose.onAllNodes(SemanticsMatcher("il numero ${d.day}") { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "${d.day}" } == true
      }, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull { n ->
        val c = n.boundsInWindow.center
        c.x in d.left..d.left + d.width && c.y in d.top..d.top + d.height
      }
      if (text == null) {
        problems += "$name: il numero ${d.day} non si trova"
        continue
      }
      val results = ArrayList<TextLayoutResult>()
      text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
      val style = results.firstOrNull()?.layoutInput?.style
      weights[d.day] = style?.fontWeight
      if (style?.color != onAccent) problems += "$name: il ${d.day} è scritto in ${style?.color}, non nell'inchiostro sull'accento $onAccent"
      // Il fondo intorno al numero: la mediana di un riquadro largo quanto mezza cella e alto quanto mezza forma.
      val box = Rect(d.cx - d.width * 0.3f, d.cy - d.height * 0.3f, d.cx + d.width * 0.3f, d.cy + d.height * 0.3f)
      val pixels = pixelsOf(shot, box)
      val median = pixels.sortedBy { luminance(it) }[pixels.size / 2]
      if (distance(median, accent) > 14.0) problems += "$name: il ${d.day} non sta sull'accento pieno (fondo %06x)".format(median and 0xFFFFFF)
      val inkPixels = pixelsOf(shot, text.boundsInWindow)
      val ink = inkPixels.maxByOrNull { distance(it, accent) } ?: continue
      val contrast = ratio(luminance(ink), luminance(accent))
      if (contrast < 4.5) problems += "$name: il ${d.day} fa %.2f:1 sull'accento".format(Locale.ROOT, contrast)
      table += listOf("$name numero ${d.day}", style?.fontWeight?.weight?.toString() ?: "?", "%06x".format(median and 0xFFFFFF),
        "%.2f".format(Locale.ROOT, contrast)).joinToString("\t")
    }
    val today = F8p8Today.dayOfMonth
    val others = weights.filterKeys { it != today }.values.toSet()
    if (others.size > 1) problems += "$name: i giorni del periodo hanno pesi diversi: $weights"
    val todayWeight = weights[today]
    if (todayWeight != null) {
      val other = others.firstOrNull()?.weight ?: 400
      if ((todayWeight.weight) <= other) problems += "$name: oggi (il $today) non si distingue: peso ${todayWeight.weight} contro $other"
    }
  }

  // --- i pixel -----------------------------------------------------------------------------------------------------------

  /** Accento pieno: entro 40 (distanza RGB) dal colore dell'accento; i bordi sfumati contano oltre la metà. */
  private fun isFill(pixel: Int, accent: Int): Boolean = distance(pixel, accent) <= FillDistance

  /** I tratti di accento pieno lunghi almeno 3 px sulla riga [y], fra [x0] e [x1] compresi. */
  private fun runs(shot: Bitmap, y: Int, x0: Int, x1: Int, accent: Int): List<IntRange> {
    val found = ArrayList<IntRange>()
    if (y !in 0 until shot.height) return found
    var start = -1
    for (x in x0.coerceAtLeast(0)..x1.coerceAtMost(shot.width - 1) + 1) {
      val fill = x <= x1.coerceAtMost(shot.width - 1) && isFill(shot.getPixel(x, y), accent)
      if (fill && start < 0) start = x
      if (!fill && start >= 0) {
        if (x - start >= 3) found += start until x
        start = -1
      }
    }
    return found
  }

  private fun pixelsOf(shot: Bitmap, r: Rect): IntArray {
    val left = r.left.toInt().coerceIn(0, shot.width - 1)
    val right = r.right.toInt().coerceIn(left + 1, shot.width)
    val top = r.top.toInt().coerceIn(0, shot.height - 1)
    val bottom = r.bottom.toInt().coerceIn(top + 1, shot.height)
    val pixels = IntArray((right - left) * (bottom - top))
    shot.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
    return pixels
  }

  private fun save(shot: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun finish(name: String) {
    File(out, "misure-$name.tsv").writeText(
      (listOf("riga o numero\tmezza altezza o peso\tinizio\tfine\tinizio atteso\tfine atteso\trientro sx\trientro dx\tpixel liberi sotto\tcontrasto col fondo") + table)
        .joinToString("\n", postfix = "\n"),
    )
    println("F8.35 $name:\n" + table.joinToString("\n"))
    assertTrue("F8.35 $name, ${problems.size} problemi:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  private companion object {
    const val FillDistance = 40.0
    const val MidLine = 0.62f
    const val HighLine = 0.88f

    /** Mezza corda di un cerchio di raggio 1 alla linea di mezzo: dove comincia una capsula col capo tondo. */
    val MidChord: Float = kotlin.math.sqrt(1f - MidLine * MidLine)
  }
}
