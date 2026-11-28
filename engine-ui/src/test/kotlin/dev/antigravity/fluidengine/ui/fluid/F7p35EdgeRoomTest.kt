package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * F7.35 · Il vetro premuto e trascinato resta dentro lo schermo: la tenuta ai bordi ([fluidPressEdgeClamp],
 * [FluidPressRoom.keep]) e la posa che la usa ([fluidGelPose] con `room`), senza Compose attorno. La prova col dito vero
 * sul tasto vero, rossa su `d9a1c42`, è `F7p35EdgeGlassTest` (sample).
 *
 * F7.35b (la scelta di Alessio del 28/11): arrivato al bordo il vetro **si schiaccia** contro di lui invece di fermarsi prima
 * ([fluidPressSquash], [keptIn]). Le prove dello schiacciamento sono rosse sulla F7.35, dove il vetro frenava e si fermava.
 *
 * Il caso tipo è il tasto delle barre: un tondo Liquid da 46 dp a 16 dp dal bordo, un dp per pixel.
 */
class F7p35EdgeRoomTest {

  private val d = 46f

  /** Lo spazio di un vetro col centro a [cx], [cy] in uno schermo da 411 × 891. */
  private fun room(cx: Float, cy: Float, radius: Float = 0f) =
    FluidPressRoom(cx, cy, 411f - cx, 891f - cy, radius, radius, radius, radius)

  /** La posa del tondo premuto a [progress], col dito spostato di [lean] e fermo, con o senza spazio. */
  private fun pose(lean: Offset, room: FluidPressRoom?, progress: Float = 1f, reduced: Boolean = false) =
    fluidGelPose(FluidPressFeedback.ExpandRound, progress, lean, Offset.Zero, lean + Offset(d / 2, d / 2), d, d, 1f,
      reduced, FluidGel.DriftReach, room)

  /** Il vetro disegnato, nello schermo: centro fermo più deriva, mezzi lati premuti più il rigonfiamento. */
  private fun drawn(p: FluidGelPose, cx: Float, cy: Float): FloatArray {
    val hx = d / 2f * p.scaleX + abs(p.tip.x)
    val hy = d / 2f * p.scaleY + abs(p.tip.y)
    val x = cx + p.drift.x
    val y = cy + p.drift.y
    return floatArrayOf(x - hx, y - hy, x + hx, y + hy)
  }

  @Test fun theEdgeClampIsTheIdentityAwayFromTheEdgesAndNeverCrossesThem() {
    // Lontano dai bordi: lo stesso numero, al bit.
    for (x in listOf(-20f, -3.3f, 0f, 0.1f, 7.25f, 20f)) assertEquals(x, fluidPressEdgeClamp(x, -40f, 40f, 10f))
    // Nella fascia cede, e non passa mai il bordo, per quanto il dito tiri (lo tocca solo quando il float satura).
    var last = 0f
    var x = 0f
    while (x < 10_000f) {
      val kept = fluidPressEdgeClamp(x, -40f, 40f, 10f)
      assertTrue("dentro: $kept a $x", kept <= 40f)
      assertTrue("sempre avanti: $kept dopo $last", kept >= last)
      assertTrue("mai più veloce del dito", kept - last <= 0.25f + 1e-4f)
      last = kept
      x += 0.25f
    }
    assertTrue("e ci arriva vicino", last > 39.9f)
    // Pendenza 1 all'ingresso della fascia: nessuno scalino.
    val entry = 30f
    val slope = (fluidPressEdgeClamp(entry + 0.01f, -40f, 40f, 10f) - fluidPressEdgeClamp(entry - 0.01f, -40f, 40f, 10f)) / 0.02f
    assertEquals(1f, slope, 0.01f)
  }

  @Test fun aGlassAtRestStaysWhereItIsEvenFlushWithTheEdge() {
    // A filo del bordo da fermo (lo spazio verso quel lato è zero): resta dov'è, e verso il bordo non si sposta.
    assertEquals(0f, fluidPressEdgeClamp(0f, -40f, 0f, 10f))
    assertEquals(0f, fluidPressEdgeClamp(5f, -40f, 0f, 10f))
    // Con un poco di spazio, meno della fascia: la fascia è quello spazio, e il riposo resta identico.
    assertEquals(0f, fluidPressEdgeClamp(0f, -40f, 3f, 10f))
    assertTrue(fluidPressEdgeClamp(100f, -40f, 3f, 10f) <= 3f)
  }

  @Test fun aGlassThatGrowsPastTheEdgeGrowsInward() {
    // Cresciuto, il vetro fermo uscirebbe di 4: si sposta dentro di 4, né più né meno.
    assertEquals(-4f, fluidPressEdgeClamp(0f, -40f, -4f, 10f))
    // Più largo dello spazio: al centro.
    assertEquals(-1f, fluidPressEdgeClamp(7f, 2f, -4f, 10f))
    // Continua quando lo spazio passa per lo zero (la crescita che sale).
    for (x in listOf(-2f, 0f, 3f, 50f)) {
      assertEquals(fluidPressEdgeClamp(x, -40f, 1e-4f, 10f), fluidPressEdgeClamp(x, -40f, -1e-4f, 10f), 1e-3f)
    }
  }

  @Test fun theButtonOfABarStaysOnScreenWhenDraggedToTheEdgeAndIntoTheCorner() {
    // La lente da 46 a 16 dp dai bordi in alto a sinistra: il centro a 39, 39. Il dito arriva a un pixel dal bordo.
    val cx = 16f + d / 2f
    val cy = 16f + d / 2f
    for ((name, finger) in listOf("di lato" to Offset(1f, cy), "in su" to Offset(cx, 1f), "nell'angolo" to Offset(1f, 1f))) {
      val lean = finger - Offset(cx, cy)
      val before = drawn(pose(lean, null), cx, cy)
      val after = drawn(pose(lean, room(cx, cy)), cx, cy)
      // Prima (d9a1c42) esce: è il difetto.
      assertTrue("$name: prima esce (${before.joinToString()})", min(before[0], before[1]) < -3f)
      assertTrue("$name: dopo resta dentro (${after.joinToString()})", after[0] >= -0.01f && after[1] >= -0.01f)
      // La crescita e il rigonfiamento sono quelli di prima; la flessione è quella di prima composta con lo schiacciamento.
      val p0 = pose(lean, null)
      val p1 = pose(lean, room(cx, cy))
      assertEquals(p0.growth, p1.growth)
      assertEquals(p0.tip, p1.tip)
      // E segue ancora il dito, solo meno: lo spostamento verso il bordo non cambia verso.
      assertTrue("$name: verso il dito", p1.drift.x * p0.drift.x >= 0f && p1.drift.y * p0.drift.y >= 0f)
    }
  }

  /** La spinta del dito oltre il bordo per il tasto delle barre in alto a sinistra, dito fermo. */
  private fun barPose(finger: Offset, radius: Float = 0f): Triple<FluidGelPose, FluidGelPose, FloatArray> {
    val cx = 16f + d / 2f
    val cy = 16f + d / 2f
    val lean = finger - Offset(cx, cy)
    val raw = pose(lean, null)
    val kept = pose(lean, room(cx, cy, radius))
    return Triple(raw, kept, drawn(kept, cx, cy))
  }

  /** F7.35b · Il lato verso il bordo si posa sul bordo e il vetro si appiattisce lungo la spinta, con l'area di prima. */
  @Test fun theGlassPushedAgainstTheEdgeRestsOnItAndFlattens() {
    val cy = 16f + d / 2f
    val (raw, kept, box) = barPose(Offset(1f, cy))
    assertEquals("il lato sinistro posato sul bordo: ${box.joinToString()}", 0f, box[0], 0.05f)
    assertTrue("si appiattisce lungo la spinta: ${kept.scaleX} contro ${raw.scaleX}", kept.scaleX < raw.scaleX * 0.95f)
    assertTrue("si allarga lungo il bordo: ${kept.scaleY} contro ${raw.scaleY}", kept.scaleY > raw.scaleY * 1.03f)
    // L'area resta quella del vetro premuto: la matrice dello schiacciamento ha determinante 1.
    assertEquals(1f, kept.invXX * kept.invYY - kept.invXY * kept.invXY, 1e-4f)
    // In su, lo stesso con gli assi scambiati.
    val (rawUp, keptUp, boxUp) = barPose(Offset(16f + d / 2f, 1f))
    assertEquals(0f, boxUp[1], 0.05f)
    assertTrue(keptUp.scaleY < rawUp.scaleY * 0.95f && keptUp.scaleX > rawUp.scaleX * 1.03f)
    println("F7.35b di lato: largo ${"%.3f".format(kept.scaleX / raw.scaleX)}, alto ${"%.3f".format(kept.scaleY / raw.scaleY)}")
  }

  /** F7.35b · Nell'angolo la spinta è diagonale: si posa su tutti e due i lati e si schiaccia lungo la diagonale. */
  @Test fun inTheCornerItRestsOnBothSides() {
    val (raw, kept, box) = barPose(Offset(1f, 1f))
    assertEquals("a sinistra: ${box.joinToString()}", 0f, box[0], 0.05f)
    assertEquals("in alto: ${box.joinToString()}", 0f, box[1], 0.05f)
    // Lungo la diagonale verso l'angolo il vetro è più stretto di prima, lungo l'altra più largo.
    fun across(p: FluidGelPose, ux: Float, uy: Float): Float {
      // La forma è l'inversa della matrice della posa: il mezzo lato lungo u è |F·u| col cerchio di raggio growth.
      val fx = p.invYY * ux - p.invXY * uy
      val fy = -p.invXY * ux + p.invXX * uy
      return p.growth * kotlin.math.hypot(fx, fy)
    }
    val s = 0.70710677f
    assertTrue("più stretto verso l'angolo", across(kept, -s, -s) < across(raw, -s, -s) * 0.97f)
    assertTrue("più largo lungo il bordo dell'angolo", across(kept, s, -s) > across(raw, s, -s) * 1.02f)
  }

  /** F7.35b · Il vetro che crescendo uscirebbe da fermo si sposta dentro e non si schiaccia: lo schiaccia solo il dito. */
  @Test fun growingPastTheEdgeAtRestDoesNotSquash() {
    val cx = d / 2f
    val cy = 300f
    val free = pose(Offset.Zero, null)
    val kept = pose(Offset.Zero, room(cx, cy))
    assertEquals(free.invXX, kept.invXX)
    assertEquals(free.invXY, kept.invXY)
    assertEquals(free.invYY, kept.invYY)
    assertEquals(0f, drawn(kept, cx, cy)[0], 0.01f)
  }

  /**
   * La tabella del rapporto per i casi che Robolectric non disegna: il tondo (`ExpandRound`) e la capsula dei gruppi
   * (`Expand`), da soli (deriva verso 0,75 lati) e fusi in una barra (0,25), a 16 dp dai bordi in alto a sinistra, il dito
   * fermo a un pixel dal bordo, a pressione piena e a dito fermo (velocità zero). Prima esce, dopo no.
   */
  @Test fun theTableOfTheBarButtonsBeforeAndAfter() {
    val cx = 16f + d / 2f
    val cy = 16f + d / 2f
    val lines = mutableListOf<String>()
    for ((kind, feedback) in listOf("tondo" to FluidPressFeedback.ExpandRound, "capsula" to FluidPressFeedback.Expand)) {
      for ((mode, reach) in listOf("da solo" to FluidGel.DriftReach, "fuso" to FluidGel.FusedDriftReach)) {
        for ((name, finger) in listOf("di lato" to Offset(1f, cy), "in su" to Offset(cx, 1f), "nell'angolo" to Offset(1f, 1f))) {
          val lean = finger - Offset(cx, cy)
          fun out(room: FluidPressRoom?): Float {
            val p = fluidGelPose(feedback, 1f, lean, Offset.Zero, lean + Offset(d / 2, d / 2), d, d, 1f, false, reach, room)
            val r = drawn(p, cx, cy)
            return maxOf(0f, -r[0], -r[1])
          }
          val before = out(null)
          val after = out(room(cx, cy))
          lines += "F7.35 $kind $mode, $name: prima esce di ${"%.1f".format(before)} px, dopo ${"%.1f".format(after)}"
          assertEquals("$kind $mode $name: dopo resta dentro", 0f, after, 0.01f)
        }
      }
    }
    lines.forEach(::println)
  }

  @Test fun farFromTheEdgesThePoseIsThePoseOfF7p23ToTheBit() {
    val cx = 205f
    val cy = 445f
    for (lean in listOf(Offset(-30f, 9f), Offset(80f, 0f), Offset(-90f, -90f), Offset(0f, 120f))) {
      val free = pose(lean, null)
      val kept = pose(lean, room(cx, cy, radius = 40f))
      assertEquals("a $lean", free, kept)
    }
    // E la stessa istanza: lontano non si alloca niente.
    val free = fluidGelPose(FluidPressFeedback.ExpandRound, 1f, Offset(10f, 0f), Offset.Zero, Offset(30f, 23f), d, d, 1f,
      false)
    assertSame(free, free.keptIn(room(cx, cy), d, d))
  }

  @Test fun inTheRoundedCornerOfTheScreenTheGlassStaysInsideTheArc() {
    // Un telefono con gli angoli da 48 dp; la lente in alto a sinistra a 8 dp dai bordi, tirata nell'angolo.
    val radius = 48f
    val cx = 8f + d / 2f
    val cy = 8f + d / 2f
    val rest = room(cx, cy, radius)
    val lean = Offset(1f, 1f) - Offset(cx, cy)
    val p = pose(lean, rest)
    val r = drawn(p, cx, cy)
    val half = min(r[2] - r[0], r[3] - r[1]) / 2f
    // Il centro del tondo dell'angolo del vetro, e la sua distanza dal centro dell'arco dello schermo.
    val gx = r[0] + half
    val gy = r[1] + half
    if (gx < radius && gy < radius) {
      val inside = radius - hypot(gx - radius, gy - radius)
      assertTrue("il tondo del vetro sta nell'arco: ${radius - inside + half} contro $radius", inside - half >= -0.01f)
    }
    // Senza l'angolo arrotondato, lo stesso tasto sta solo nel rettangolo, e va più in là.
    val square = drawn(pose(lean, room(cx, cy)), cx, cy)
    assertTrue(square[0] >= 0f && square[1] >= 0f)
    assertTrue("l'arco lo tiene più dentro", r[0] + r[1] > square[0] + square[1])
  }

  @Test fun theKeptPoseMovesContinuouslyAlongTheDrag() {
    // Dal centro verso l'angolo e oltre, a passi di un pixel: il centro del vetro non salta mai.
    val cx = 8f + d / 2f
    val cy = 8f + d / 2f
    val rest = room(cx, cy, radius = 48f)
    var previous = pose(Offset.Zero, rest).drift
    var worst = 0f
    for (step in 1..200) {
      val t = step / 200f
      val lean = Offset(-80f * t, -40f - 20f * t) * t
      val now = pose(lean, rest).drift
      worst = max(worst, (now - previous).getDistance())
      previous = now
    }
    assertTrue("il passo peggiore è $worst px", worst < 1.5f)
  }

  @Test fun withReducedMotionItOnlyGrowsInward() {
    // Con le animazioni ridotte non c'è deriva: il tasto a filo del bordo cresce dentro, di quanto cresce.
    val cx = d / 2f
    val cy = 300f
    val p = pose(Offset(-40f, 0f), room(cx, cy), reduced = true)
    val r = drawn(p, cx, cy)
    assertEquals(0f, r[0], 0.01f)
    assertEquals(0f, p.drift.y)
    // A riposo, nessuno spostamento.
    assertEquals(Offset.Zero, pose(Offset.Zero, room(cx, cy), progress = 0f).drift)
  }

  @Test fun theClassicTransformIsKeptTheSameWay() {
    // Il tondo Classic (LibrePods): +50% fino a 24 dp, deriva `tanh`. A filo del bordo cresce dentro, e la poca spinta del
    // dito lo schiaccia asse per asse (F7.35b), con l'area di prima.
    val t = fluidPressTransform(FluidPressFeedback.ExpandRound, 1f, Offset(-30f, 0f), d, d, 1f, false)
    val kept = t.keptIn(room(d / 2f, 300f), d, d)
    assertTrue("si appiattisce verso il bordo", kept.scaleX < t.scaleX)
    assertTrue("e si allarga lungo il bordo", kept.scaleY > t.scaleY)
    assertEquals(t.scaleX * t.scaleY, kept.scaleX * kept.scaleY, 1e-4f)
    assertTrue("il bordo sinistro resta dentro", d / 2f + kept.translationX - d / 2f * kept.scaleX >= -0.01f)
    // Lontano dai bordi: la stessa istanza.
    assertSame(t, t.keptIn(room(205f, 445f), d, d))
  }
}
