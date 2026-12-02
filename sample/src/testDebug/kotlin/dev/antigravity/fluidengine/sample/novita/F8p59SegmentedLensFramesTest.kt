package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.59 · Le voci del segmentato reagiscono al vetro che ci passa sopra, e al rilascio vince la voce sotto la lente.
 *
 * Il comportamento della R14 (prima di F8.42), dalle prove col dito di Alessio sulla R16 (1/12): «I tasti sotto non
 * reagiscono più al vetro, e il cambio non è più in base a dove si trova il vetro ma soltanto al dito». Con le due cose
 * buone di F8.42: una scritta sola in ogni fotogramma, e la tinta d'accento nella lente durante la pressione.
 *
 * Il controllo vero, in Robolectric con la grafica nativa, a 268 dp, in chiaro e in scuro: una foto ogni 16 ms mentre il
 * dito tiene la goccia su «Giorno», la porta su «Mese», la tiene lì, la porta su «Anno» e la lascia; poi un tocco su
 * «Giorno» (la lente torna indietro passando sopra «Mese»); poi la goccia lasciata fra «Mese» e «Anno». Per ogni voce si
 * misura quanta parte del suo inchiostro pieno è d'accento ([Ink.accentShare]) e quanto il colore della sua sagoma si è
 * spostato da quello di riposo ([Ink.shift]). Un secondo segmentato, fermo su «Mese», dà la sagoma di «Mese» in
 * semigrassetto: sotto la lente ferma «Mese» deve avere quella sagoma e nessun'altra.
 *
 * Quello che sulla base (`1fc4ca7`) non c'è: mentre la lente viaggia, le voci che copre si accendono per la parte coperta,
 * due insieme quando la lente sta a cavallo ([Crossing]). Sulla base la voce più vicina alla goccia cambiava colore tutta
 * insieme a metà strada, sopra il vetro, e la lente passava sotto le parole senza toccarle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h430dp-xhdpi")
class F8p59SegmentedLensFramesTest : R4EgPhoneBase() {

  @Test fun laLenteAccendeLeVociCheAttraversaEAlRilascioVinceQuellaSottoDiLei() {
    val problems = mutableListOf<String>()
    val out = File("build/reports/f8-59").apply { mkdirs() }
    val rows = mutableListOf(
      "tema,fase,fotogramma,ms,voce,inchiostro_pieno,quota_accento,spostamento_colore,nuovi_pixel,pixel_persi",
    )
    for (dark in listOf(false, true)) {
      val theme = theme(dark)
      var restInk = 0
      val chosen = mutableListOf<String>()
      mount(scene = null, dark = dark, settleMs = 320) {
        restInk = MaterialTheme.colorScheme.onSurface.toArgb()
        var selected by remember { mutableStateOf(Labels[0]) }
        Column(
          Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
          verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          FluidSegmentedControl(
            options = Labels,
            selected = selected,
            onSelect = {
              selected = it
              chosen += it
            },
            modifier = Modifier.width(Width.dp).testTag("lente"),
            label = { it },
          )
          FluidSegmentedControl(
            options = Labels,
            selected = Labels[1],
            onSelect = {},
            modifier = Modifier.width(Width.dp).testTag("riferimento"),
            label = { it },
          )
        }
      }
      val accent = primary.toArgb()
      val finger = compose.onNodeWithTag("lente")
      val lens = finger.fetchSemanticsNode().boundsInWindow
      val reference = compose.onNodeWithTag("riferimento").fetchSemanticsNode().boundsInWindow
      val inset = 2 * px
      val segment = (lens.width - 2 * inset) / Labels.size
      // Dove sta il centro del segmento [value] nel controllo, e il centro verticale: le coordinate del tocco.
      fun at(value: Float) = inset + (value + 0.5f) * segment
      val middle = lens.height / 2f
      val half = Labels.indices.map { textBounds(Labels[it]).width / 2f + 6 * px }
      fun crop(control: Rect, index: Int) = Rect(
        left = control.left + at(index.toFloat()) - half[index],
        top = control.center.y - 12 * px,
        right = control.left + at(index.toFloat()) + half[index],
        bottom = control.center.y + 12 * px,
      )
      val strip = Rect(lens.left, lens.top - 10 * px, lens.right, lens.bottom + 10 * px)

      // A riposo: la sagoma e il colore di ogni voce, e «Mese» in semigrassetto dal segmentato di riferimento.
      val rest = capture()
      val restCrops = Labels.indices.map { slice(rest, crop(lens, it)) }
      val restCoverage = restCrops.map { coverage(it, pixels(it), restInk) }
      val restCores = restCoverage.map { c -> c.indices.filter { c[it] >= FullInk } }
      val restMeans = restCrops.indices.map { mean(pixels(restCrops[it]), restCores[it]) }
      val referenceCrop = slice(rest, crop(reference, 1))
      val referenceCoverage = coverage(referenceCrop, pixels(referenceCrop), restInk)
      val referenceCores = referenceCoverage.indices.filter { referenceCoverage[it] >= FullInk }
      for (i in Labels.indices) {
        if (restCores[i].size < 60) problems += "$theme: inchiostro a riposo di «${Labels[i]}» troppo poco (${restCores[i].size})"
      }
      if (referenceCores.size < 60) problems += "$theme: inchiostro di riferimento di «Mese» troppo poco"
      saveStrip(out, rest, strip, "$theme-000-riposo")
      rest.recycle()
      val inkSpan = distance(accent, restInk)

      var frame = 0
      var phaseStart = 0
      var phase = ""
      fun begin(name: String) {
        phase = name
        phaseStart = frame
      }
      /** Una foto del fotogramma: le misure delle tre voci, e [shape] per chi vuole anche una sagoma. */
      fun record(shape: ((Bitmap) -> Pair<Int, Int>?)? = null): List<Ink> {
        frame++
        val image = capture()
        try {
          val inks = Labels.indices.map { i ->
            measure(slice(image, crop(lens, i)), restInk, accent, restCores[i], restMeans[i])
          }
          val outline = shape?.invoke(image)
          val ms = (frame - phaseStart) * 16
          for (i in Labels.indices) {
            val (added, lost) = if (outline != null && i == outlineLabel) outline else (null to null)
            rows += "$theme,$phase,$frame,$ms,${Labels[i]},${inks[i].strong}," +
              "${fmt(inks[i].accentShare)},${inks[i].shift.roundToInt()},${added ?: ""},${lost ?: ""}"
          }
          saveStrip(out, image, strip, "$theme-${frame.toString().padStart(3, '0')}-$phase")
          return inks
        } finally {
          image.recycle()
        }
      }

      // 1 · Il dito scende sulla goccia, su «Giorno» già scelto, e la tiene: la voce resta una sola mentre il vetro si apre.
      begin("pressione")
      finger.performTouchInput { down(Offset(at(0f), middle)) }
      var inks = emptyList<Ink>()
      repeat(10) {
        advance(16)
        outlineLabel = 0
        inks = record { image: Bitmap ->
          val (added, lost) = outlineChange(slice(image, crop(lens, 0)), restCoverage[0], restCores[0])
          if (added + lost > InkTolerance) {
            problems += "$theme, pressione +${(frame - phaseStart) * 16} ms: «Giorno» doppia, +$added / -$lost pixel"
          }
          added to lost
        }
      }
      if (inks[0].accentShare < LitShare) {
        problems += "$theme: dopo 160 ms di pressione «Giorno» nella lente non ha l'accento (${fmt(inks[0].accentShare)})"
      }

      // 2 · La goccia va su «Mese» e ci resta. Mentre passa, la lente sta a cavallo delle due voci e le accende tutte e
      // due, ciascuna per la parte che copre (sulla base la voce intera cambiava colore di colpo a metà strada). Ferma,
      // «Mese» si vede nella lente, in accento e con una sagoma sola; «Giorno» no.
      begin("verso-mese")
      val crossing = Crossing()
      repeat(10) {
        finger.performTouchInput { moveBy(Offset(segment / 10f, 0f), 16) }
        advance(16)
        crossing.note(record())
      }
      crossing.expect(problems, theme, "la goccia trascinata da «Giorno» a «Mese»", partialToo = true)
      begin("su-mese")
      repeat(12) { step ->
        finger.performTouchInput { moveBy(Offset.Zero, 16) }
        advance(16)
        val last = step == 11
        outlineLabel = 1
        inks = record(
          if (last) {
            { image: Bitmap ->
              val (added, lost) = outlineChange(slice(image, crop(lens, 1)), referenceCoverage, referenceCores)
              if (added + lost > InkTolerance) {
                problems += "$theme, lente ferma su «Mese»: la sagoma non è una sola, +$added / -$lost pixel"
              }
              added to lost
            }
          } else {
            null
          },
        )
      }
      expectLit(problems, theme, "lente ferma su «Mese»", inks, lit = 1)

      // 3 · Poi su «Anno», e il dito si alza: vince «Anno», che era già la voce accesa, e nessun'altra cambia al rilascio.
      begin("verso-anno")
      val onwards = Crossing()
      repeat(10) {
        finger.performTouchInput { moveBy(Offset(segment / 10f, 0f), 16) }
        advance(16)
        onwards.note(record())
      }
      onwards.expect(problems, theme, "la goccia trascinata da «Mese» ad «Anno»", partialToo = true)
      begin("su-anno")
      repeat(8) {
        finger.performTouchInput { moveBy(Offset.Zero, 16) }
        advance(16)
        inks = record()
      }
      expectLit(problems, theme, "lente ferma su «Anno», prima del rilascio", inks, lit = 2)
      begin("rilascio")
      finger.performTouchInput { up() }
      repeat(20) { step ->
        advance(16)
        inks = record()
        if (step == 0 && inks[2].accentShare < KeptShare) {
          problems += "$theme, primo fotogramma del rilascio: «Anno» non è più accesa (${fmt(inks[2].accentShare)})"
        }
        for (i in 0..1) {
          if (inks[i].accentShare > DarkShare) {
            problems += "$theme, rilascio +${(step + 1) * 16} ms: si accende «${Labels[i]}» (${fmt(inks[i].accentShare)})"
          }
        }
      }
      expectResting(problems, theme, "dopo 320 ms dal rilascio", inks)
      if (chosen != listOf(Labels[2])) problems += "$theme: il trascinamento fino ad «Anno» ha scelto $chosen"

      // 4 · Un tocco su «Giorno»: la lente torna indietro, e «Mese», che attraversa, si tinge mentre ci passa sopra.
      begin("tocco")
      finger.performTouchInput {
        down(Offset(at(0f), middle))
        up()
      }
      var crossed = 0.0
      val travel = Crossing()
      repeat(18) {
        advance(16)
        inks = record()
        crossed = max(crossed, inks[1].shift)
        travel.note(inks)
      }
      rows += "$theme,tocco,,,Mese,,,${crossed.roundToInt()},,"
      if (crossed < PassingShift * inkSpan) {
        problems += "$theme, tocco su «Giorno»: «Mese» non reagisce alla lente che ci passa sopra " +
          "(colore spostato di ${crossed.roundToInt()} su ${inkSpan.roundToInt()})"
      }
      travel.expect(problems, theme, "il viaggio della lente dopo il tocco su «Giorno»", partialToo = false, twoAtLeast = 1)
      expectResting(problems, theme, "dopo il tocco su «Giorno»", inks)
      if (chosen.lastOrNull() != Labels[0]) problems += "$theme: il tocco su «Giorno» ha scelto $chosen"

      // 5 · La goccia lasciata fra «Mese» e «Anno», più vicina a «Mese»: vince la voce che si vede accesa sotto la lente.
      begin("fra-mese-e-anno")
      finger.performTouchInput { down(Offset(at(0f), middle)) }
      advance(16)
      repeat(13) {
        finger.performTouchInput { moveBy(Offset(segment / 10f, 0f), 16) }
        advance(16)
      }
      repeat(12) {
        finger.performTouchInput { moveBy(Offset.Zero, 16) }
        advance(16)
      }
      inks = record()
      val shown = inks.indices.maxBy { inks[it].accentShare }
      finger.performTouchInput { up() }
      advance(20 * 16L)
      val won = chosen.lastOrNull()
      rows += "$theme,fra-mese-e-anno,,,accesa ${Labels[shown]} · scelta $won,,,,,"
      if (inks[shown].accentShare < LitShare) {
        problems += "$theme, goccia fra «Mese» e «Anno»: nessuna voce accesa sotto la lente (${inks.map { fmt(it.accentShare) }})"
      }
      if (won != Labels[shown]) {
        problems += "$theme, goccia fra «Mese» e «Anno»: sotto la lente si vedeva «${Labels[shown]}», è stata scelta «$won»"
      }
      if (won != Labels[1]) problems += "$theme, goccia lasciata a 1,3 segmenti: scelta «$won» invece di «Mese»"
    }
    File(out, "inchiostro.csv").writeText(rows.joinToString("\n", postfix = "\n"))
    assertTrue("Le voci e la lente del segmentato:\n${problems.joinToString("\n")}", problems.isEmpty())
  }

  /** La voce su cui si fa la prova della sagoma nel prossimo [record]. */
  private var outlineLabel = -1

  /**
   * Una lente che attraversa le voci (F8.59, come nella R14): nei fotogrammi del viaggio conta quante volte due voci sono
   * accese insieme (la lente a cavallo) e quante volte una voce è accesa solo in parte (la parte che la lente copre). Sulla
   * base di F8.42 la voce più vicina alla goccia cambiava colore tutta insieme: mai due accese, mai una a metà.
   */
  private class Crossing {
    var frames = 0
    var twoLit = 0
    var partial = 0

    fun note(inks: List<Ink>) {
      frames++
      if (inks.count { it.accentShare >= SplitShare } >= 2) twoLit++
      if (inks.any { it.accentShare >= SplitShare && it.accentShare <= 1.0 - SplitShare }) partial++
    }

    fun expect(problems: MutableList<String>, theme: String, where: String, partialToo: Boolean, twoAtLeast: Int = 2) {
      if (twoLit < twoAtLeast) {
        problems += "$theme, $where: la lente a cavallo di due voci ne accende una sola alla volta " +
          "($twoLit fotogrammi su $frames con due voci accese)"
      }
      if (partialToo && partial < 1) {
        problems += "$theme, $where: nessuna voce accesa solo per la parte che la lente copre ($frames fotogrammi)"
      }
    }
  }

  /** La voce [lit] accesa sotto la lente, le altre no. */
  private fun expectLit(problems: MutableList<String>, theme: String, where: String, inks: List<Ink>, lit: Int) {
    for (i in Labels.indices) {
      val share = inks[i].accentShare
      if (i == lit && share < LitShare) problems += "$theme, $where: «${Labels[i]}» non si vede accesa nella lente (${fmt(share)})"
      if (i != lit && share > DarkShare) problems += "$theme, $where: «${Labels[i]}» resta accesa fuori dalla lente (${fmt(share)})"
    }
  }

  /** A goccia chiusa nessuna voce ha l'accento: l'inchiostro è quello di riposo. */
  private fun expectResting(problems: MutableList<String>, theme: String, where: String, inks: List<Ink>) {
    for (i in Labels.indices) {
      if (inks[i].accentShare > RestShare) problems += "$theme, $where: «${Labels[i]}» ha ancora l'accento (${fmt(inks[i].accentShare)})"
    }
  }

  /**
   * Una voce in un fotogramma.
   *
   * @property strong quanti pixel sono inchiostro pieno, di riposo o d'accento, sul fondo del ritaglio.
   * @property accentShare la parte di quei pixel che è d'accento.
   * @property shift di quanto il colore medio della sagoma a riposo si è spostato, in livelli RGB.
   */
  private class Ink(val strong: Int, val accentShare: Double, val shift: Double)

  /**
   * L'inchiostro di una voce: i pixel lontani dal fondo del ritaglio almeno metà di quanto ne dista l'inchiostro più vicino
   * (di riposo o d'accento), e fra questi quelli **colorati**, con la saturazione (massimo meno minimo dei canali) almeno
   * al 45% di quella dell'accento. L'inchiostro di riposo, il fondo, la faccia e il pozzetto sono grigi: un pixel grigio
   * di bordo non conta mai come accento (sulla base, con la prima misura, il 10–15% di una voce nera lo sembrava).
   */
  private fun measure(text: Bitmap, restInk: Int, accent: Int, core: List<Int>, restMean: Int): Ink {
    val rgb = pixels(text)
    val background = rgb.sortedBy(::luminance)[rgb.size / 2]
    val inkFloor = 0.5 * min(distance(restInk, background), distance(accent, background))
    val colourFloor = 0.45 * chroma(accent)
    var strong = 0
    var lit = 0
    for (color in rgb) {
      if (distance(color, background) < inkFloor) continue
      strong++
      if (chroma(color) >= colourFloor) lit++
    }
    text.recycle()
    return Ink(strong, if (strong == 0) 0.0 else lit.toDouble() / strong, distance(mean(rgb, core), restMean))
  }

  private fun chroma(c: Int): Int = max(r(c), max(g(c), b(c))) - min(r(c), min(g(c), b(c)))

  /** Quanti pixel della sagoma compaiono o spariscono rispetto a [original] (la misura di F8.42). */
  private fun outlineChange(actual: Bitmap, original: DoubleArray, centers: List<Int>): Pair<Int, Int> {
    val rgb = pixels(actual)
    val ink = centers.groupingBy { rgb[it] }.eachCount().maxBy { it.value }.key
    val current = coverage(actual, rgb, ink)
    actual.recycle()
    val added = original.indices.count { original[it] < Fringe && current[it] >= Core }
    val lost = original.indices.count { original[it] >= Core && current[it] < Fringe }
    return added to lost
  }

  private fun mean(rgb: IntArray, indices: List<Int>): Int {
    if (indices.isEmpty()) return 0
    var sr = 0L
    var sg = 0L
    var sb = 0L
    for (i in indices) {
      sr += r(rgb[i])
      sg += g(rgb[i])
      sb += b(rgb[i])
    }
    val n = indices.size
    return (0xFF shl 24) or ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
  }

  private fun saveStrip(out: File, image: Bitmap, strip: Rect, name: String) {
    val part = slice(image, strip)
    File(out, "$name.png").outputStream().use { part.compress(Bitmap.CompressFormat.PNG, 100, it) }
    part.recycle()
  }

  private fun slice(image: Bitmap, crop: Rect): Bitmap =
    Bitmap.createBitmap(image, crop.left.roundToInt(), crop.top.roundToInt(), crop.width.roundToInt(), crop.height.roundToInt())

  private fun pixels(image: Bitmap): IntArray = IntArray(image.width * image.height).also {
    image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
  }

  /** Quanto inchiostro [ink] c'è in ogni pixel, rispetto al fondo mediano della sua riga (la misura di F8.42). */
  private fun coverage(image: Bitmap, colors: IntArray, ink: Int): DoubleArray {
    val result = DoubleArray(colors.size)
    for (y in 0 until image.height) {
      val start = y * image.width
      val end = start + image.width
      val row = colors.slice(start until end).sortedBy(::luminance)
      val background = row[row.size / 2]
      val red = r(ink) - r(background)
      val green = g(ink) - g(background)
      val blue = b(ink) - b(background)
      val inkDistance = red * red + green * green + blue * blue
      if (inkDistance == 0) continue
      for (i in start until end) {
        val color = colors[i]
        val projection = red * (r(color) - r(background)) + green * (g(color) - g(background)) + blue * (b(color) - b(background))
        result[i] = projection.toDouble() / inkDistance
      }
    }
    return result
  }

  private fun r(c: Int) = c shr 16 and 0xff
  private fun g(c: Int) = c shr 8 and 0xff
  private fun b(c: Int) = c and 0xff
  private fun fmt(v: Double) = String.format(Locale.ROOT, "%.2f", v)

  private companion object {
    const val Width = 268
    val Labels = listOf("Giorno", "Mese", "Anno")
    const val FullInk = 0.97
    const val Core = 0.70
    const val Fringe = 0.40
    /** I pixel di sagoma che possono cambiare senza che si veda una seconda scritta (come in F8.42). */
    const val InkTolerance = 24
    /** Una voce accesa nella lente: almeno il 60% del suo inchiostro pieno è d'accento. */
    const val LitShare = 0.6
    /** Nel primo fotogramma del rilascio la voce sotto la lente è ancora accesa per almeno il 40%. */
    const val KeptShare = 0.4
    /** Una voce fuori dalla lente aperta: al più il 15% del suo inchiostro d'accento (i bordi della lente). */
    const val DarkShare = 0.15
    /** A goccia chiusa: al più il 5%. */
    const val RestShare = 0.05
    /** Una voce attraversata dalla lente sposta il suo colore di almeno un quarto della strada verso l'accento. */
    const val PassingShift = 0.25
    /** Una voce «accesa» durante il viaggio: almeno il 15% del suo inchiostro d'accento; «a metà»: fra il 15% e l'85%. */
    const val SplitShare = 0.15
  }
}
