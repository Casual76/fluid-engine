package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40 · E2 · Il ponte di `restFused` con tre gocce o più, un dp per pixel. Prima dipendeva dall'ordine della lista: una
 * terza goccia staccava due gocce ferme, e un ponte compariva di colpo (critico della R40, difetti 1 e 3).
 *
 * Uno **scarto** è di quanto si sposta il contorno, in dp: la differenza fra due campi vicino allo zero, divisa per la loro
 * pendenza. I numeri di ogni prova finiscono in `build/reports/r40-e2-tre-gocce`.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class R40E2ThreeDropsTest {
  private class Drop(val x: Float, val y: Float, val r: Float) {
    fun at(x: Float, y: Float) = Drop(x, y, r)
  }

  /** Il passo 4 di Fluid Glass (`SplitScene.Drops`): cinque taglie diverse, che a riposo si toccano. */
  private val step4 = listOf(
    Drop(-34.7f, -26.5f, 56f), Drop(42.8f, -14.3f, 44f), Drop(14.3f, 46.9f, 35f), Drop(-46.9f, 40.8f, 27f), Drop(55.1f, 40.8f, 30f),
  )
  private val equal5 = listOf(Drop(0f, 0f, 28f), Drop(76f, 0f, 28f), Drop(152f, 0f, 28f), Drop(38f, 66f, 28f), Drop(114f, 66f, 28f))

  private fun group(drops: List<Drop>, blend: Float = 22f, fused: Boolean = true) =
    FluidForm.Group(drops.map { FluidForm.circle(Offset(it.x, it.y), it.r) }, blend, restFused = fused)

  /** Uno stato su una superficie `Liquid`: senza, i pezzi di un viaggio seguono la lista. */
  private fun drawn(form: FluidForm) = FluidPhysicsState(form).apply { drawnLiquid = true }
  private fun field(state: FluidPhysicsState) = physicsFieldPlan(state.ensurePlan(), 1f, GlassFieldPlan())
  private fun field(drops: List<Drop>) = field(drawn(group(drops)))
  private fun GlassFieldPlan.d(x: Float, y: Float) = GlassFieldGeometry.distance(this, x, y)

  /** Il campo su una griglia: la prima dimensione è y. */
  private class Shot(val x0: Float, val y0: Float, val step: Float, val columns: Int, val rows: Int, val d: FloatArray)

  private fun shot(f: GlassFieldPlan, x0: Float, y0: Float, x1: Float, y1: Float, step: Float = 2.5f): Shot {
    val columns = ((x1 - x0) / step).toInt() + 1
    val rows = ((y1 - y0) / step).toInt() + 1
    return Shot(x0, y0, step, columns, rows, FloatArray(columns * rows) { f.d(x0 + it % columns * step, y0 + it / columns * step) })
  }

  private fun around(drops: List<Drop>, margin: Float = 24f) = floatArrayOf(
    drops.minOf { it.x - it.r } - margin, drops.minOf { it.y - it.r } - margin,
    drops.maxOf { it.x + it.r } + margin, drops.maxOf { it.y + it.r } + margin,
  )

  private fun shot(f: GlassFieldPlan, box: FloatArray, step: Float = 2.5f) = shot(f, box[0], box[1], box[2], box[3], step)

  /** Lo scarto fra due sagome, in dp. */
  private fun gapBetween(a: Shot, b: Shot): Float {
    var worst = 0f
    for (row in 1 until a.rows - 1) for (column in 1 until a.columns - 1) {
      val at = row * a.columns + column
      val slope = max(hypot(a.d[at + 1] - a.d[at - 1], a.d[at + a.columns] - a.d[at - a.columns]) / (2f * a.step), 0.25f)
      if (abs(a.d[at]) < slope || (a.d[at] < 0f) != (b.d[at] < 0f)) worst = max(worst, abs(a.d[at] - b.d[at]) / slope)
    }
    return worst
  }

  private fun <T> orders(items: List<T>, limit: Int, seed: Int = 4): List<List<T>> {
    fun all(rest: List<T>): List<List<T>> =
      if (rest.size < 2) listOf(rest) else rest.indices.flatMap { i -> all(rest - rest[i]).map { listOf(rest[i]) + it } }
    return if (items.size <= 5) all(items).let { if (it.size > limit) it.shuffled(Random(seed)).take(limit) else it }
    else List(limit) { items.shuffled(Random(seed + it)) }
  }

  private fun report(name: String, text: String) {
    val dir = File("build/reports/r40-e2-tre-gocce").apply { mkdirs() }
    File(dir, "$name.txt").writeText(text)
    println("$name: $text")
  }

  private val clusters: Map<String, List<Drop>> by lazy {
    val random = Random(11)
    mapOf(
      "passo 4" to step4,
      "cinque uguali" to equal5,
      "tre uguali" to listOf(Drop(0f, 0f, 28f), Drop(76f, 0f, 28f), Drop(38f, 66f, 28f)),
      "tre diverse" to listOf(Drop(0f, 0f, 14f), Drop(54f, 0f, 20f), Drop(138f, 0f, 44f)),
      "quattro in quadrato" to listOf(Drop(0f, 0f, 28f), Drop(0f, 62f, 28f), Drop(82f, 0f, 28f), Drop(82f, 66f, 28f)),
      "otto a caso" to List(8) { Drop(random.nextFloat() * 240f, random.nextFloat() * 200f, 16f + random.nextFloat() * 24f) },
    )
  }

  // --- L'ordine della lista ---------------------------------------------------------------------------------

  @Test
  fun stillDropsHaveOneShapeWhateverTheListOrder() {
    val out = StringBuilder()
    var worst = 0f
    for ((name, drops) in clusters) {
      val box = around(drops)
      val first = shot(field(drops), box)
      val gap = orders(drops, 60).maxOf { gapBetween(first, shot(field(it), box)) }
      worst = max(worst, gap)
      out.appendLine("$name: scarto fra gli ordini %.3f dp".format(gap))
    }
    report("ordine-ferme", out.toString())
    assertTrue("la sagoma cambia di $worst dp con l'ordine", worst < 0.01f)
  }

  @Test
  fun draggingHasOneShapeWhateverTheListOrder() {
    val out = StringBuilder()
    var worst = 0f
    for ((name, drops) in listOf("passo 4" to step4, "cinque uguali" to equal5)) for (held in listOf(1, 4)) {
      val places = List(5) { it }
      val lists = orders(places, 8)
      val states = lists.map { drawn(group(it.map(drops::get))) }
      var gap = 0f
      for (step in 0..60) {
        val now = drops.toMutableList().also { it[held] = it[held].at(it[held].x + step * 2f, it[held].y - step * 0.8f) }
        states.forEachIndexed { i, state -> state.snapTo(group(lists[i].map(now::get))) }
        val fields = states.map(::field)
        if (step % 5 != 0) continue
        val box = around(now)
        val first = shot(fields[0], box, 4f)
        for (i in 1 until fields.size) gap = max(gap, gapBetween(first, shot(fields[i], box, 4f)))
      }
      worst = max(worst, gap)
      out.appendLine("$name, goccia $held: scarto fra gli ordini %.3f dp".format(gap))
    }
    report("ordine-dito", out.toString())
    assertTrue("col dito la sagoma cambia di $worst dp con l'ordine", worst < 0.01f)
  }

  @Test
  fun aJourneyHasOneShapeWhateverTheOrderOfItsTwoLists() {
    val out = StringBuilder()
    var worst = 0f
    for ((name, drops) in clusters) {
      val far = drops.mapIndexed { i, d -> d.at(d.x * 1.5f + (i % 3) * 9f, d.y * 1.4f - (i % 2) * 14f) }
      val box = around(drops + far)
      val from = orders(far, 6, seed = 1)
      val to = orders(drops, 6, seed = 2)
      var gap = 0f
      for (t in listOf(0.2f, 0.5f, 0.8f, Math.nextDown(1f), 1f)) {
        var first: Shot? = null
        for (i in from.indices) {
          val state = drawn(group(from[i]))
          state.driveExternally(group(from[i]), group(to[i % to.size])) { t }
          val now = shot(field(state), box, 4f)
          gap = max(gap, gapBetween(first ?: now, now))
          first = first ?: now
        }
      }
      worst = max(worst, gap)
      out.appendLine("$name: scarto fra gli ordini in viaggio %.3f dp".format(gap))
    }
    report("ordine-viaggio", out.toString())
    assertTrue("in viaggio la sagoma cambia di $worst dp con l'ordine", worst < 0.01f)
  }

  /** Il critico: l'ultimo passo del viaggio e la goccia ferma, con la destinazione elencata in un altro ordine. */
  @Test
  fun landingOnAnotherListOrderDoesNotMoveTheOutline() {
    val at = listOf(Drop(100f, 200f, 28f), Drop(172f, 200f, 28f), Drop(172f, 132f, 28f))
    val box = around(at)
    var worst = 0f
    for (from in orders(at.map { it.at(it.x, it.y - 30f) }, 6)) for (to in orders(at, 6)) {
      var t = Math.nextDown(1f)
      val state = drawn(group(from))
      state.driveExternally(group(from), group(to)) { t }
      val last = shot(field(state), box)
      t = 1f
      worst = max(worst, gapBetween(last, shot(field(state), box)))
    }
    report("posa", "scarto alla posa %.3f dp".format(worst))
    assertTrue("alla posa il contorno si sposta di $worst dp", worst < 0.01f)
  }

  // --- L'angolo fra due ponti -------------------------------------------------------------------------------

  /**
   * Quanto gira **al contrario** il contorno nell'angolo fra due ponti, in radianti. [corner] è la goccia che li ha tutti e
   * due; il contorno si legge per raggi dal suo centro, fra le direzioni delle altre due. Lì c'è un lobo, l'angolo, l'altro
   * lobo: tre tratti di curvatura. Il resto è una piega.
   */
  private fun crease(f: GlassFieldPlan, corner: Drop, from: Float, to: Float): Float {
    val points = List(161) { i ->
      val angle = Math.toRadians((from + (to - from) * i / 160f).toDouble())
      val x = cos(angle).toFloat()
      val y = sin(angle).toFloat()
      var inside = corner.r * 0.9f
      while (f.d(corner.x + x * inside, corner.y + y * inside) < 0f && inside < 200f) inside += 0.5f
      var outside = inside
      inside -= 0.5f
      repeat(12) { val r = (inside + outside) / 2f; if (f.d(corner.x + x * r, corner.y + y * r) < 0f) inside = r else outside = r }
      Offset(corner.x + x * inside, corner.y + y * inside)
    }
    // Un punto ogni 0,8 dp: a passi piu' fini si misura l'arrotondamento dei Float.
    val spaced = ArrayList<Offset>()
    for (p in points) if (spaced.isEmpty() || (p - spaced.last()).getDistance() >= 0.8f) spaced += p
    val runs = ArrayList<Float>()
    for (i in 1 until spaced.size - 1) {
      val a = spaced[i] - spaced[i - 1]
      val b = spaced[i + 1] - spaced[i]
      val turn = kotlin.math.atan2(a.x * b.y - a.y * b.x, a.x * b.x + a.y * b.y)
      if (runs.isNotEmpty() && runs.last() * turn >= 0f) runs[runs.size - 1] = runs.last() + turn else runs += turn
    }
    // Il tratto dell'angolo e' il piu' lungo; una piega e' un tratto di segno opposto chiuso fra due tratti come il suo.
    val main = runs.maxByOrNull { abs(it) } ?: return 0f
    val same = runs.indices.filter { runs[it] * main > 0f && abs(runs[it]) > 0.03f }
    if (same.size < 2) return 0f
    return (same.first()..same.last()).filter { runs[it] * main < 0f }.sumOf { abs(runs[it]).toDouble() }.toFloat()
  }

  /** La terza goccia che si avvicina di fianco a due già unite: fra i due ponti il contorno curva da una parte sola. */
  @Test
  fun twoBridgesMeetWithoutACrease() {
    val out = StringBuilder()
    var worst = 0f
    for (r in listOf(20f, 28f, 40f)) for (step in 0..12) {
      val gap = r * (0.55f - step * 0.09f)
      val corner = Drop(0f, 0f, r)
      val drops = listOf(corner, Drop(-2.7f * r, 0f, r), Drop(0f, -2f * r - gap, r))
      val now = crease(field(drops), corner, 190f, 260f)
      worst = max(worst, now)
      if (r == 28f) out.appendLine("varco %.1f dp: piega %.3f rad".format(gap, now))
    }
    report("angolo", "$out" + "peggiore %.3f rad".format(worst))
    assertTrue("nell'angolo fra due ponti il contorno fa una piega di $worst rad", worst < 0.1f)
  }

  // --- Il dito ----------------------------------------------------------------------------------------------

  /** Un trascinamento a caso: quale goccia, e dove finisce. */
  private class Drag(val drop: Int, val toX: Float, val toY: Float)

  private fun drags(drops: List<Drop>, count: Int, seed: Int): List<Drag> {
    val random = Random(seed)
    return List(count) {
      val i = random.nextInt(drops.size)
      if (random.nextFloat() < 0.6f) {
        val angle = random.nextFloat() * 6.2831855f
        Drag(i, drops[i].x + 170f * cos(angle), drops[i].y + 170f * sin(angle))
      } else {
        // Attraverso un'altra goccia.
        val j = (i + 1 + random.nextInt(drops.size - 1)) % drops.size
        Drag(i, 2 * drops[j].x - drops[i].x + random.nextFloat() * 80f - 40f, 2 * drops[j].y - drops[i].y + random.nextFloat() * 80f - 40f)
      }
    }
  }

  private fun List<Drop>.dragged(drag: Drag, t: Float) = toMutableList().also {
    val d = it[drag.drop]
    it[drag.drop] = d.at(d.x + (drag.toX - d.x) * t, d.y + (drag.toY - d.y) * t)
  }

  /** Il salto più grande con 0,02 dp di dito, lungo [drag]: passi da 2 dp, e bisezione dove il contorno corre di più. */
  private fun worstJump(drops: List<Drop>, drag: Drag): Float {
    val start = drops[drag.drop]
    val length = hypot(drag.toX - start.x, drag.toY - start.y)
    val steps = (length / 2f).toInt()
    fun box(t: Float) = drops.dragged(drag, t)[drag.drop].let { floatArrayOf(it.x - it.r - 60f, it.y - it.r - 60f, it.x + it.r + 60f, it.y + it.r + 60f) }
    var worst = 0f
    for (step in 1..steps) {
      var low = (step - 1f) / steps
      var high = step.toFloat() / steps
      val area = box(high)
      fun at(t: Float) = shot(field(drops.dragged(drag, t)), area, 4f)
      var a = at(low)
      var b = at(high)
      if (gapBetween(a, b) < 5f) continue
      while ((high - low) * length > 0.02f) {
        val middle = (low + high) / 2f
        val m = at(middle)
        if (gapBetween(a, m) >= gapBetween(m, b)) { high = middle; b = m } else { low = middle; a = m }
      }
      worst = max(worst, gapBetween(a, b))
    }
    return worst
  }

  @Test
  fun theOutlineNeverJumpsUnderASlowFingerAmongTheDropsOfStepFour() = noJumps("salti-passo-4", step4)

  @Test
  fun theOutlineNeverJumpsUnderASlowFingerAmongEqualDrops() = noJumps("salti-uguali", equal5)

  private fun noJumps(name: String, drops: List<Drop>) {
    val jumps = drags(drops, 24, seed = 5).map { worstJump(drops, it) }
    report(name, "24 trascinamenti, salti oltre 2 dp: ${jumps.count { it > 2f }}, il più grande %.2f dp".format(jumps.max()))
    assertTrue("con 0,02 dp di dito il contorno salta di ${jumps.max()} dp", jumps.max() <= 2f)
  }

  /** Il critico: fra due gocce di taglia diversa, passando il punto a metà strada il ponte compariva di colpo. */
  @Test
  fun passingTheMidpointBetweenTwoSizesDoesNotOpenABridge() {
    var worst = 0f
    for ((small, middle, big) in listOf(Triple(14f, 20f, 44f), Triple(20f, 28f, 28f), Triple(20f, 20f, 40f), Triple(16f, 24f, 32f))) {
      for (gap in listOf(16f, 20f, 24f, 26f, 28f, 30f, 32f)) {
        val x = 100f + small + gap + middle
        val bigX = x + middle + gap + big
        fun waist(at: Float): Float {
          val f = field(listOf(Drop(100f, 200f, small), Drop(bigX, 200f, big), Drop(at, 200f, middle)))
          return halfWaist(f, (at + middle + x + middle + gap) / 2f, 200f)
        }
        worst = max(worst, 2f * abs(waist(x + 0.01f) - waist(x - 0.01f)))
      }
    }
    report("meta-strada", "la vita cambia di %.2f dp".format(worst))
    assertTrue("la vita del ponte salta di $worst dp con 0,02 dp di dito", worst < 1f)
  }

  private fun halfWaist(f: GlassFieldPlan, x: Float, y: Float): Float {
    if (f.d(x, y) >= 0f) return 0f
    var h = 0f
    while (f.d(x, y + h) < 0f && h < 60f) h += 0.05f
    return h
  }

  // --- I ponti ----------------------------------------------------------------------------------------------

  /** Il critico: C e D ferme e unite, A scende su D. Nessuna delle due si muove, il loro ponte nemmeno. */
  @Test
  fun aThirdDropNeverThinsTheBridgeBetweenTwoStillOnes() {
    val c = Drop(100f, 200f, 28f)
    val d = Drop(176f, 200f, 28f)
    val alone = halfWaist(field(listOf(c, d)), 138f, 200f)
    var thinnest = Float.POSITIVE_INFINITY
    for (places in orders(listOf(0, 1, 2), 6)) {
      val state = drawn(group(listOf(c, d)))
      var gap = 60f
      while (gap >= -56f) {
        val all = listOf(c, d, Drop(176f, 200f - 56f - gap, 28f))
        state.snapTo(group(places.map(all::get)))
        thinnest = min(thinnest, halfWaist(field(state), 138f, 200f))
        gap -= 1f
      }
    }
    report("terza-goccia", "vita da sole %.2f dp, la più sottile con la terza %.2f dp".format(2 * alone, 2 * thinnest))
    assertTrue("il ponte scende da ${2 * alone} a ${2 * thinnest} dp", thinnest >= alone - 0.1f)
  }

  /** Due gocce che da sole sono unite lo restano, direttamente o attraverso un'altra, qualunque cosa faccia il dito. */
  @Test
  fun dropsThatWouldTouchAloneAreNeverApartInTheGroup() {
    var lost = 0
    var seen = 0
    for ((drops, seed) in listOf(step4 to 11, equal5 to 11, clusters.getValue("quattro in quadrato") to 3)) {
      for (drag in drags(drops, 25, seed)) for (step in 0..60) {
        val now = drops.dragged(drag, step / 60f)
        val f = field(now)
        val alone = parts(now) { i, j -> joined(field(listOf(now[i], now[j])), now[i], now[j]) }
        val together = parts(now) { i, j -> joined(f, now[i], now[j]) }
        for (i in now.indices) for (j in 0 until i) if (alone[i] == alone[j]) {
          seen++
          if (together[i] != together[j]) lost++
        }
      }
    }
    report("ponti-persi", "coppie unite viste $seen, staccate dal gruppo $lost")
    assertEquals("coppie che il gruppo stacca", 0, lost)
  }

  private fun joined(f: GlassFieldPlan, a: Drop, b: Drop): Boolean {
    for (s in 1 until 40) if (f.d(a.x + (b.x - a.x) * s / 40f, a.y + (b.y - a.y) * s / 40f) >= 0f) return false
    return true
  }

  private fun parts(drops: List<Drop>, joined: (Int, Int) -> Boolean): IntArray {
    val part = IntArray(drops.size) { it }
    for (i in drops.indices) for (j in 0 until i) if (part[i] != part[j] && joined(i, j)) {
      val from = part[i]
      val to = part[j]
      for (k in part.indices) if (part[k] == from) part[k] = to
    }
    return part
  }

  /** Il critico: tre in fila, si tira quella in mezzo. Lo strappo cade allo stesso varco, a 1,5 volte il ponte. */
  @Test
  fun theTearFallsAtTheSameGapWhateverTheListOrder() {
    val left = Drop(100f, 100f, 28f)
    val right = Drop(248f, 100f, 28f)
    val tears = orders(listOf(0, 1, 2), 6).map { places ->
      val state = drawn(group(listOf(left, right)))
      var tear = Float.NaN
      var shift = 0f
      while (shift <= 30f && tear.isNaN()) {
        val middle = Drop(174f - shift, 100f, 28f)
        state.snapTo(group(places.map(listOf(left, middle, right)::get)))
        val gap = right.x - middle.x - 56f
        if (field(state).d(middle.x + 28f + gap / 2f, 100f) >= 0f) tear = gap
        shift += 0.25f
      }
      tear
    }
    report("strappo", "varco dello strappo per ordine: $tears")
    assertTrue("$tears", tears.all { it in 32.75f..33.5f })
  }

  // --- La memoria dei distacchi -----------------------------------------------------------------------------

  /** Una goccia appena strappata resta staccata nell'1% di rientro, anche se la lista cambia ordine in quel fotogramma. */
  @Test
  fun aTornDropStaysTornWhenTheListChangesOrder() {
    val a = Drop(100f, 100f, 28f)
    val c = Drop(100f, 164f, 28f)
    fun b(gap: Float) = Drop(156f + gap, 100f, 28f)
    val places = orders(listOf(0, 1, 2), 6)
    for (first in places) for (second in places) {
      val state = drawn(group(first.map(listOf(a, b(32f), c)::get)))
      fun open(gap: Float, order: List<Int>): Boolean {
        state.snapTo(group(order.map(listOf(a, b(gap), c)::get)))
        return field(state).d(128f + gap / 2f, 100f) >= 0f
      }
      assertFalse(open(32f, first))
      assertTrue(open(33.1f, first))
      assertTrue("$first poi $second: si riattacca a 32,95", open(32.95f, second))
      assertTrue(open(33.05f, first))
      assertFalse(open(32f, second))
      assertFalse("$first poi $second: resta staccata a 32,95 senza essersi strappata", open(32.95f, first))
    }
  }

  // --- Il cambio di programma -------------------------------------------------------------------------------

  private class Clock(val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
      delay(8)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  /** Un viaggio normale col ponte vivo, interrotto da uno verso un gruppo `restFused`, e al contrario. */
  @Test
  fun interruptingAJourneyWithTheOtherKindOfGroupKeepsTheOutline() = runTest {
    val out = StringBuilder()
    var worst = 0f
    for ((name, drops) in listOf("passo 4" to step4, "cinque uguali" to equal5, "tre uguali" to clusters.getValue("tre uguali"))) {
      val apart = drops.map { it.at(it.x * 1.35f, it.y * 1.35f) }
      val box = around(apart + drops)
      for ((case, kinds) in listOf(
        "da separate a fuse" to Triple(false, false, true), "da fuse a separate" to Triple(true, true, false),
        "separate, fuse, separate" to Triple(false, true, false), "fuse, separate, fuse" to Triple(true, false, true),
        "fuse, separate, separate" to Triple(true, false, false),
      )) for (at in listOf(24L, 56L, 104L)) {
        val state = drawn(group(drops, fused = kinds.first))
        val clock = Clock(testScheduler)
        val first = launch(clock) { state.morphTo(group(apart, fused = kinds.second), tween(400, easing = LinearEasing)) }
        advanceTimeBy(at)
        runCurrent()
        val shown = shot(field(state), box)
        val second = launch(clock) { state.morphTo(group(drops.reversed(), fused = kinds.third), tween(400, easing = LinearEasing)) }
        runCurrent()
        val gap = gapBetween(shown, shot(field(state), box))
        worst = max(worst, gap)
        out.appendLine("$name, $case, a $at ms: %.3f dp".format(gap))
        // Fermato a metà del secondo viaggio, resta com'era.
        advanceTimeBy(40)
        runCurrent()
        val held = shot(field(state), box)
        first.cancelAndJoin()
        second.cancelAndJoin()
        val stopped = gapBetween(held, shot(field(state), box))
        worst = max(worst, stopped)
        out.appendLine("$name, $case, fermato: %.3f dp".format(stopped))
      }
    }
    report("cambio-di-programma", out.toString())
    assertTrue("al cambio di viaggio il contorno si sposta di $worst dp", worst < 0.05f)
  }

  /** Da due a tre gocce e da tre a due: finché la terza non arriva coi suoi raggi, le due non si accorgono di lei. */
  @Test
  fun aThirdDropEnteringOrLeavingDoesNotMoveTheOtherTwo() {
    val a = Drop(100f, 100f, 28f)
    val out = StringBuilder()
    var worst = 0f
    for (gap in listOf(-20f, 0f, 8f, 20f, 30f, 32.5f)) {
      val b = Drop(156f + gap, 100f, 28f)
      val box = around(listOf(a, b), 6f)
      for ((name, third) in listOf("lontana" to Drop(128f, 260f, 28f), "nata dentro una delle due" to a.at(a.x + 4f, a.y).let { Drop(it.x, it.y, 10f) },
        "sdoppiata" to a)) {
        val state = drawn(group(listOf(a, b)))
        val two = shot(field(state), box)
        state.snapTo(group(listOf(a, b, third)))
        val three = shot(field(state), box)
        state.snapTo(group(listOf(a, b)))
        val gone = max(gapBetween(two, three), gapBetween(three, shot(field(state), box)))
        worst = max(worst, gone)
        out.appendLine("varco $gap, terza $name: %.3f dp".format(gone))
      }
    }
    report("due-e-tre", out.toString())
    assertTrue("il contorno delle due si sposta di $worst dp", worst < 0.01f)
  }

  // --- Verso un gruppo separato -----------------------------------------------------------------------------

  /** Il critico, difetto 3: con un raggio d'arrivo più grande la vita si gonfiava al primo fotogramma del viaggio. */
  @Test
  fun leavingForASeparateGroupStartsFromTheWaistOnScreen() {
    val out = StringBuilder()
    var worst = 0f
    for (blend in listOf(10f, 22f, 30f, 44f)) for (gap in listOf(20f, 28f, 32f, 36f)) for (third in listOf(false, true)) {
      val extra = if (third) listOf(Drop(100f, 164f, 28f)) else emptyList()
      val from = group(listOf(Drop(100f, 100f, 28f), Drop(156f + gap, 100f, 28f)) + extra)
      val to = group(listOf(Drop(100f, 100f, 28f), Drop(186f + gap, 100f, 28f)) + extra, blend, fused = false)
      val rest = 2 * halfWaist(field(drawn(from)), 128f + gap / 2f, 100f)
      val state = drawn(from)
      state.driveExternally(from, to) { 0f }
      val first = 2 * halfWaist(field(state), 128f + gap / 2f, 100f)
      worst = max(worst, abs(first - rest))
      out.appendLine("ponte d'arrivo $blend, varco $gap, terza $third: ferma %.2f, primo fotogramma %.2f dp".format(rest, first))
    }
    report("primo-fotogramma", out.toString())
    assertTrue("la vita salta di $worst dp al primo fotogramma", worst < 0.2f)
  }
}
