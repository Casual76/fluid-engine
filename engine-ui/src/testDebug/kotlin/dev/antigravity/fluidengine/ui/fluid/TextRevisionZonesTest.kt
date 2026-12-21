package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ricontrollo del 12 dicembre 2026 (prove del revisore, portate qui con le asserzioni): revisioni del dettato misurate per
 * zone di carattere, con l'unione dei riquadri dei caratteri, contro una riga di controllo senza revisione.
 *
 * - [Kind.Same]: la zona resta uguale al controllo, |coda − controllo| ≤ 0,06 dopo la revisione.
 * - [Kind.NoHole]: nessun buco, coda − controllo ≥ −0,06 (il controllo non segue lo spostamento della zona).
 * - [Kind.Leaves]: la parola cancellata, o la parte tolta di una parola accorciata, esce dal suo valore senza salire e
 *   senza sparire di colpo, e arriva a zero.
 * - [Kind.Continues]: la zona prosegue il suo arrivo senza cadute né salti (≤ 0,02 in giù, ≤ un passo di picco in su).
 *   Serve dove il controllo non è confrontabile: in «Ciaa mo bello» il controllo riceve «Ciaa mo» come riscrittura di
 *   «Ciao» (120 ms), e «mo» è già pieno prima della revisione.
 * - [Kind.Follows]: una parola nuova aggiunta dalla revisione arriva come nel controllo, al più un passo
 *   ([FluidTextMotion.CharStaggerMillis]) dopo, perché prima nasce il carattere corretto; mai prima del controllo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], manifest = Config.NONE, qualifiers = "it-rIT-w360dp-h480dp-xhdpi")
class TextRevisionZonesTest {
  enum class Kind { Same, NoHole, Leaves, Follows, Continues }

  private val frames = BroadcastFrameClock()
  private val main = shadowOf(Looper.getMainLooper())

  /** Zona: [from, to) indici nel testo finale di ciascuna riga. */
  data class Zone(
    val name: String, val codaFrom: Int, val codaTo: Int, val pariFrom: Int, val pariTo: Int, val fixed: Boolean = false,
    val kind: Kind? = null,
  )

  private fun scenario(
    name: String, hz: Int, percent: Int, first: String, arriving: String,
    revisions: List<Pair<Int, String>>, control: List<Pair<Int, String>>, zones: List<Zone>,
    arrival: FluidTextArrival = FluidTextArrival.Dictation,
    kind: Kind = Kind.Same,
    controlArriving: String = arriving,
  ) {
    val period = 1_000_000_000L / hz
    val change = 2 + hz * percent / 100
    var value by mutableStateOf(first)
    var plain by mutableStateOf(first)
    var codaLayout: TextLayoutResult? = null
    var pariLayout: TextLayoutResult? = null
    val tops = linkedMapOf<String, Int>()
    val count = hz
    val columns = linkedMapOf("coda" to ArrayList<DoubleArray>(), "pari" to ArrayList())
    val scope = CoroutineScope(Dispatchers.Main.immediate + frames)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    @Composable fun row(label: String, content: @Composable () -> Unit) {
      Box(Modifier.width(300.dp).height(44.dp).onGloballyPositioned { tops[label] = it.positionInWindow().y.toInt() }
        .padding(6.dp)) { content() }
    }
    try {
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        val activity = controller.get()
        val root = ComposeView(activity)
        root.setParentCompositionContext(recomposer)
        root.setContent {
          Column(Modifier.fillMaxSize().background(Color.White).padding(top = 12.dp)) {
            val style = MaterialTheme.typography.titleLarge
            row("coda") { FluidRevealingText(AnnotatedString(value), style, Color.Black, arrival = arrival, onTextLayout = { codaLayout = it }) }
            row("pari") { FluidRevealingText(AnnotatedString(plain), style, Color.Black, arrival = arrival, onTextLayout = { pariLayout = it }) }
          }
        }
        activity.setContentView(root)
        main.idleFor(Duration.ofMillis(32))
        val window = activity.window
        val view = window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(600 * 88)
        for (frame in 0 until count) {
          if (frame == 2) { value = arriving; plain = controlArriving }
          for ((at, text) in revisions) if (frame == change + at) value = text
          for ((at, text) in control) if (frame == change + at) plain = text
          Snapshot.sendApplyNotifications()
          main.idle()
          frames.sendFrame(1_000_000_000L + frame * period)
          Snapshot.sendApplyNotifications()
          main.idleFor(Duration.ofMillis(17))
          var result = -1
          PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
          main.idle()
          assertEquals(PixelCopy.SUCCESS, result)
          for ((label, top) in tops) {
            image.getPixels(pixels, 0, 600, 0, top, 600, 88)
            val col = DoubleArray(600)
            for (y in 0 until 88) for (x in 0 until 600) col[x] += (255 - (pixels[y * 600 + x] and 255)) / 255.0
            columns.getValue(label) += col
          }
        }
        image.recycle()
        root.disposeComposition()
      }
    } finally {
      recomposer.cancel()
      scope.cancel()
    }
    val cl = checkNotNull(codaLayout)
    val pl = checkNotNull(pariLayout)
    fun x(l: TextLayoutResult, i: Int) = if (i >= l.layoutInput.text.length) l.size.width.toInt() + 12 else l.getHorizontalPosition(i, true).toInt() + 12
    for (z in zones) {
      fun series(label: String, l: TextLayoutResult, a: Int, b: Int): List<Double> {
        // Unione dei riquadri dei caratteri [a, b): vale anche in RTL.
        val boxes = (a until minOf(b, l.layoutInput.text.length)).map { l.getBoundingBox(it) }
        val x0 = (boxes.minOfOrNull { it.left } ?: 0f).toInt() + 12; val x1 = (boxes.maxOfOrNull { it.right } ?: 0f).toInt() + 12
        return columns.getValue(label).map { c -> (x0 until x1).sumOf { c[it] } }
      }
      val v0 = if (z.fixed) series("coda", pl, z.pariFrom, z.pariTo) else series("coda", cl, z.codaFrom, z.codaTo)
      val c0 = series("pari", pl, z.pariFrom, z.pariTo)
      val vn = if (z.fixed) c0.last() else v0.last().takeIf { it > 0 } ?: 1.0
      val cn = c0.last().takeIf { it > 0 } ?: 1.0
      val v = v0.map { it / vn }
      val c = c0.map { it / cn }
      val after = (change until v.size)
      val hole = after.minOf { v[it] - c[it] }
      val holeAt = after.minBy { v[it] - c[it] }
      val pop = after.maxOf { v[it] - c[it] }
      val popAt = after.maxBy { v[it] - c[it] }
      val holeFrames = after.count { v[it] - c[it] < -0.05 }
      val f = { d: Double -> "%.2f".format(Locale.ROOT, d) }
      println("REVISIONE-ZONE $name $hz Hz zona=${z.name} cambio=f$change prima=${f(v[change - 1])}/${f(c[change - 1])} " +
        "buco=${f(hole)}@f$holeAt fotogrammi<-0,05=$holeFrames salto=${f(pop)}@f$popAt " +
        "coda=${v.drop(change - 2).take(14).joinToString(" ") { f(it) }} pari=${c.drop(change - 2).take(14).joinToString(" ") { f(it) }} " +
        "assoluto_fine=${f(v0.last())}/${f(c0.last())}")
      val where = "$name a $hz Hz, zona ${z.name}"
      when (z.kind ?: kind) {
        Kind.Same -> assertTrue("$where: buco ${f(hole)} o salto ${f(pop)} rispetto al controllo", hole >= -0.06 && pop <= 0.06)
        Kind.NoHole -> assertTrue("$where: buco ${f(hole)} rispetto al controllo", hole >= -0.06)
        Kind.Continues -> {
          val drop = (change until v.size).minOf { v[it] - v[it - 1] }
          val climb = (change until v.size).maxOf { v[it] - v[it - 1] }
          assertTrue("$where: la parola che prosegue cade di ${f(drop)} o salta di ${f(climb)}", drop >= -0.02 && climb <= 0.15)
        }
        Kind.Follows -> {
          val lag = ceilDiv(FluidTextMotion.CharStaggerMillis * hz, 1000)
          val late = after.minOf { v[it] - c[maxOf(change, it - lag)] }
          assertTrue("$where: arriva prima del controllo di ${f(pop)}", pop <= 0.02)
          assertTrue("$where: resta indietro più di un passo (${f(late)})", late >= -0.02)
        }
        Kind.Leaves -> {
          // Il suo valore attuale: quello del fotogramma della revisione, uguale al controllo che non cambia.
          val start = maxOf(v[change - 1], c[change])
          val most = after.maxOf { v[it] }
          val rises = (change + 1 until v.size).maxOf { v[it] - v[it - 1] }
          assertTrue("$where: la parola cancellata sale da ${f(start)} a ${f(most)}", most <= start + 0.02)
          assertTrue("$where: la parola cancellata risale di ${f(rises)} in un fotogramma", rises <= 0.01)
          // Esce dal suo valore: nel fotogramma della revisione si vede ancora, non sparisce di colpo.
          assertTrue("$where: la parola tolta sparisce di colpo, da ${f(start)} a ${f(v[change])}", v[change] >= 0.5 * start)
          assertTrue("$where: la parola cancellata non esce, resta ${f(v.last())}", v.last() <= 0.01)
        }
      }
    }
  }

  /** Divisione intera per eccesso compatibile con Java 17 (equivalente a `Math.ceilDiv` di Java 18+). */
  private fun ceilDiv(a: Int, b: Int): Int {
    val q = a / b
    return if ((a xor b) >= 0 && q * b != a) q + 1 else q
  }

  private val mondo = listOf(Zone("mondo", 5, 10, 5, 10))

  @Test fun virgola() = listOf(60, 120).forEach { hz ->
    scenario("virgola", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciao, mondo"), emptyList(), listOf(Zone("mondo", 6, 11, 5, 10)))
  }

  @Test fun virgolaParole() = listOf(60, 120).forEach { hz ->
    scenario("virgola-parole", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciao, mondo"), emptyList(), listOf(Zone("mondo", 6, 11, 5, 10)),
      arrival = FluidTextArrival.Dictation.copy(unit = FluidTextArrivalUnit.Word))
  }

  @Test fun sololetto() = listOf(60, 120).forEach { hz ->
    scenario("solo-letto", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mondo"), emptyList(), mondo)
  }

  @Test fun raffica() = listOf(60, 120).forEach { hz ->
    scenario("raffica", hz, 15, "Ciao", "Ciao mondo",
      listOf(0 to "Ciaa mondo", 1 to "Ciab mondo", 2 to "Ciac mondo", 3 to "Ciad mondo"), emptyList(), mondo)
  }

  @Test fun rafficaAccorcia() = listOf(60, 120).forEach { hz ->
    scenario("raffica-accorcia", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mondo", 2 to "Cia mondo"), emptyList(),
      listOf(Zone("mondo", 4, 9, 5, 10)), kind = Kind.NoHole)
  }

  @Test fun rafficaAllunga() = listOf(60, 120).forEach { hz ->
    scenario("raffica-allunga", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mondo", 2 to "Ciaaa mondo"), emptyList(),
      listOf(Zone("mondo", 6, 11, 5, 10)))
  }

  @Test fun riscritta() = listOf(60, 120).forEach { hz ->
    for (p in listOf(15, 35)) {
      scenario("riscritta-$p", hz, p, "Ciao", "Ciao mondo", listOf(0 to "Ciaa monde"), emptyList(), mondo)
    }
  }

  @Test fun riscrittaSolaInArrivo() = listOf(60, 120).forEach { hz ->
    scenario("riscritta-sola-arrivo", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciao monde"), emptyList(), mondo)
  }

  @Test fun accorcia() = listOf(60, 120).forEach { hz ->
    for (p in listOf(15, 35)) {
      // Il testo si accorcia e la parola in arrivo sparisce: la zona di «mondo» nella riga di controllo è ferma.
      scenario("accorcia-$p", hz, p, "Ciao", "Ciao mondo", listOf(0 to "Cia"), emptyList(), listOf(Zone("mondo", 5, 10, 5, 10, fixed = true)),
        kind = Kind.Leaves)
    }
  }

  @Test fun ripetuta() = listOf(60, 120).forEach { hz ->
    scenario("ripetuta", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mondo mondo"), listOf(0 to "Ciao mondo mondo"),
      listOf(Zone("mondo1", 5, 10, 5, 10), Zone("mondo2", 11, 16, 11, 16, kind = Kind.Follows)))
  }

  @Test fun codaFalsa() = listOf(60, 120).forEach { hz ->
    // «a» in arrivo; la revisione aggiunge «casa», che finisce con «a».
    scenario("coda-falsa", hz, 15, "Ciao", "Ciao a", listOf(0 to "Ciaa a casa"), listOf(0 to "Ciao a casa"),
      listOf(Zone("a", 5, 6, 5, 6), Zone("casa", 7, 11, 7, 11, kind = Kind.Follows)))
  }

  @Test fun emoji() = listOf(60, 120).forEach { hz ->
    scenario("emoji", hz, 15, "Ciao", "Ciao 👨‍👩‍👧 mondo", listOf(0 to "Ciaa 👨‍👩‍👧 mondo"), emptyList(),
      listOf(Zone("famiglia+mondo", 5, 19, 5, 19)))
  }

  @Test fun rtl() = listOf(60, 120).forEach { hz ->
    scenario("rtl", hz, 15, "שלום", "שלום עולם", listOf(0 to "שלוס עולם"), emptyList(), listOf(Zone("עולם", 5, 9, 5, 9)))
  }

  // ---- Ricontrollo di d47cfa36: stessi testi e stessi istanti delle prove del revisore ----

  /** T1: la parola in arrivo riscritta più corta e seguita da una parola nuova, per caratteri. */
  @Test fun riscrittaCortaNuova() = listOf(60, 120).forEach { hz ->
    scenario("riscritta-corta+nuova", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mo bello"), listOf(0 to "Ciaa mo bello"),
      listOf(Zone("mo", 5, 7, 5, 7, kind = Kind.Continues), Zone("bello", 8, 13, 8, 13, kind = Kind.Follows)), controlArriving = "Ciaa mo")
  }

  /** T1 per parole. */
  @Test fun riscrittaCortaNuoveParole() = listOf(60, 120).forEach { hz ->
    scenario("riscritta-corta+nuova-parole", hz, 15, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mo bello"), listOf(0 to "Ciaa mo bello"),
      listOf(Zone("mo", 5, 7, 5, 7, kind = Kind.Continues), Zone("bello", 8, 13, 8, 13, kind = Kind.Follows)), controlArriving = "Ciaa mo",
      arrival = FluidTextArrival.Dictation.copy(unit = FluidTextArrivalUnit.Word))
  }

  /** T2: una revisione per fotogramma corregge la parte letta e aggiunge una parola. */
  @Test fun rafficaAppende() = listOf(60, 120).forEach { hz ->
    val words = listOf("casa", "bella", "sera", "oggi")
    var coda = "Ciao mondo"
    var ctrl = "Ciao mondo"
    val revs = mutableListOf<Pair<Int, String>>()
    val ctrls = mutableListOf<Pair<Int, String>>()
    val zones = mutableListOf<Zone>()
    for ((i, w) in words.withIndex()) {
      coda = "Cia" + ('a' + i) + coda.substring(4) + " " + w
      ctrl = "$ctrl $w"
      revs += i to coda
      ctrls += i to ctrl
      // «oggi» va a capo nella riga di 300 dp: la sua zona prenderebbe la prima riga (il revisore la escludeva già).
      if (w != "oggi") zones += Zone(w, coda.length - w.length, coda.length, ctrl.length - w.length, ctrl.length, kind = Kind.Follows)
    }
    scenario("raffica-appende", hz, 15, "Ciao", "Ciao mondo", revs, ctrls, listOf(Zone("mondo", 5, 10, 5, 10)) + zones)
  }

  /** La parola in arrivo accorciata: «do» non c'è più. Con la parte letta corretta e senza; e la parola cancellata. */
  @Test fun troncata() = listOf(60, 120).forEach { hz ->
    for (p in listOf(15, 35)) {
      scenario("troncata-letta-$p", hz, p, "Ciao", "Ciao mondo", listOf(0 to "Ciaa mon"), emptyList(),
        listOf(Zone("do", 8, 10, 8, 10, fixed = true, kind = Kind.Leaves)))
      scenario("troncata-sola-$p", hz, p, "Ciao", "Ciao mondo", listOf(0 to "Ciao mon"), emptyList(),
        listOf(Zone("do", 8, 10, 8, 10, fixed = true, kind = Kind.Leaves)))
      scenario("cancellata-$p", hz, p, "Ciao", "Ciao mondo", listOf(0 to "Cia"), emptyList(),
        listOf(Zone("mondo", 5, 10, 5, 10, fixed = true, kind = Kind.Leaves)))
    }
  }

  // Le raffiche del revisore sulle nascite (RevealTracker puro, come nel composable: stamp e settle per fotogramma).

  private val ms = 1_000_000L

  private fun RevealTracker.say(text: String, unit: FluidTextArrivalUnit) = update(
    text, FluidRevealMillis * ms, FluidRewriteMillis * ms, animateFirst = false, unit = unit,
    staggerNanos = FluidTextMotion.CharStaggerMillis * ms, spreadNanos = FluidTextMotion.ArrivalSpreadMillis * ms,
    lagNanos = FluidTextMotion.ArrivalLagMillis * ms, exitNanos = FluidTextMotion.ExitMillis * ms,
  )

  /** Nascite e durate per inizio di pezzo nel testo finale, lette dall'ultima revisione in poi. */
  private fun births(unit: FluidTextArrivalUnit, hz: Int, script: List<Pair<Int, String>>): Pair<Map<Int, Long>, Map<Int, Long>> {
    val period = 1_000_000_000L / hz
    val tracker = RevealTracker()
    tracker.say("Ciao", unit)
    val last = script.maxOf { it.first }
    val born = HashMap<Int, Long>()
    val lasts = HashMap<Int, Long>()
    for (f in 0 until hz) {
      for ((at, text) in script) if (at == f) tracker.say(text, unit)
      tracker.stamp(f * period)
      if (f >= last) for (t in tracker.revealing) if (t.born != RevealPending && t.born != RevealCommitted) {
        born.putIfAbsent(t.start, t.born)
        lasts.putIfAbsent(t.start, t.durationNanos)
      }
      tracker.settle(f * period)
    }
    return born to lasts
  }

  /**
   * Raffica del revisore: dal 15% ogni [every] fotogrammi la parte letta cambia («Ciaa», «Ciab», …) e arriva una parola nuova.
   * Le parole nuove arrivano come un arrivo (400 ms), mai prima del controllo, al più [maxSteps] passi dopo.
   */
  private fun burst(every: Int, maxSteps: Double) {
    val words = listOf("casa", "bella", "sera", "oggi", "tardi", "anche")
    val report = StringBuilder()
    for (unit in listOf(FluidTextArrivalUnit.Character, FluidTextArrivalUnit.Word)) for (hz in listOf(60, 120)) {
      val change = 2 + hz * 15 / 100
      var coda = "Ciao mondo"
      var ctrl = "Ciao mondo"
      val codaScript = mutableListOf(2 to coda)
      val ctrlScript = mutableListOf(2 to ctrl)
      val starts = mutableListOf<Triple<String, Int, Int>>()
      for ((i, w) in words.withIndex()) {
        coda = "Cia" + ('a' + i) + coda.substring(4) + " " + w
        ctrl = "$ctrl $w"
        codaScript += change + i * every to coda
        ctrlScript += change + i * every to ctrl
        starts += Triple(w, coda.length - w.length, ctrl.length - w.length)
      }
      val (codaBorn, codaTime) = births(unit, hz, codaScript)
      val (ctrlBorn, _) = births(unit, hz, ctrlScript)
      var worst = 0.0
      var earliest = 0.0
      for ((w, c, p) in starts) {
        val steps = (codaBorn.getValue(c) - ctrlBorn.getValue(p)) / 1e6 / FluidTextMotion.CharStaggerMillis
        worst = maxOf(worst, steps)
        earliest = minOf(earliest, steps)
        assertEquals("$unit $hz Hz «$w»: arriva come un arrivo", FluidRevealMillis * ms, codaTime.getValue(c))
        assertTrue("$unit $hz Hz «$w» anticipa il controllo di ${-steps} passi", steps >= -0.03)
        assertTrue("$unit $hz Hz «$w» resta indietro di $steps passi", steps <= maxSteps)
      }
      report.append("$unit $hz Hz: ritardo massimo ${"%.2f".format(Locale.ROOT, worst)} passi, anticipo ${"%.2f".format(Locale.ROOT, -earliest)}; ")
    }
    println("REVISIONE-RAFFICA ogni $every fotogrammi: $report")
  }

  /** T2, raffica-ogni-fotogramma: al più un passo. */
  @Test fun rafficaOgniFotogramma() = burst(every = 1, maxSteps = 1.0)

  /**
   * T2, raffica-ogni-3: mai prima del controllo. Qui ogni lettera corretta (una riscrittura da 120 ms) prende un posto
   * nella fila delle nascite davanti alle parole nuove: il ritardo arriva a 3,3 passi a 60 Hz e poi cala, senza accumularsi.
   */
  @Test fun rafficaOgni3() = burst(every = 3, maxSteps = 3.5)
}
