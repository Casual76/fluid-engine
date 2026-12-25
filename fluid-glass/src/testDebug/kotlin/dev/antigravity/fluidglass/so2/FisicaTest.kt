package dev.antigravity.fluidglass.so2

import dev.antigravity.fluidglass.steps.s06.Flight
import dev.antigravity.fluidglass.steps.s06.ThrowFeel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La fisica del lancio, senza Compose. La finestra e' quella del telefono della pagina: 360 x 780 dp, goccia di raggio 54, centro fra
 * (62, 98) e (298, 592).
 *
 * **Tolleranze fra un passo di tempo e l'altro:** mezzo dp sulla posizione, cinque millesimi sulla forza di un'onda, un millesimo di secondo
 * sull'istante di un urto non si misura (l'urto cade nel fotogramma che lo contiene).
 */
class FisicaTest {
  private fun phone(x: Float = 180f, y: Float = 429f) = Flight().apply { frame(360f, 780f, L, T, R, B, 54f); place(x, y) }

  private class Hit(val x: Float, val y: Float, val strength: Float)

  /** Avanza di [seconds] coi passi di [steps], raccogliendo gli urti e controllando che il centro non esca mai. */
  private fun Flight.run(seconds: Float, hits: MutableList<Hit> = ArrayList(), step: () -> Float): List<Hit> {
    var left = seconds
    while (left > 1e-6f) {
      val dt = minOf(step(), left); advance(dt); left -= dt
      for (i in 0 until this.hits) hits += Hit(hitX[i], hitY[i], hitStrength[i])
      assertTrue("x = $x", x in L - EPS..R + EPS); assertTrue("y = $y", y in T - EPS..B + EPS)
    }
    return hits
  }

  @Test fun `a 60, a 120 e con un fotogramma perso si finisce nello stesso punto`() {
    for ((vx, vy) in listOf(875f to -1375f, -2600f to 900f, 420f to 260f, 4200f to 0f)) {
      val runs = listOf<Pair<String, () -> () -> Float>>(
        "60 Hz" to { { 1f / 60f } },
        "120 Hz" to { { 1f / 120f } },
        "120 Hz con un fotogramma perso" to { var n = 0; { if (++n == 7) 2f / 120f else 1f / 120f } },
        "passi a caso" to { val r = Random(3); { .004f + r.nextFloat() * .03f } },
      ).map { (name, steps) ->
        val f = phone(); f.release(vx, vy); val step = steps(); val hits = ArrayList<Hit>(); val at = ArrayList<Pair<Float, Float>>()
        repeat(6) { f.run(.5f, hits, step); at += f.x to f.y }
        Triple(name, at, hits)
      }
      val (_, reference, hits) = runs.first()
      assertTrue("un lancio a ($vx, $vy) deve urtare", hits.isNotEmpty())
      for ((name, at, others) in runs.drop(1)) {
        at.zip(reference).forEachIndexed { i, (a, b) -> assertEquals("$name ($vx, $vy) a ${(i + 1) * .5f} s, x", b.first, a.first, .5f); assertEquals("$name a ${(i + 1) * .5f} s, y", b.second, a.second, .5f) }
        assertEquals("$name ($vx, $vy): urti", hits.size, others.size)
        hits.zip(others).forEach { (a, b) -> assertEquals(name, a.x, b.x, .5f); assertEquals(name, a.y, b.y, .5f); assertEquals(name, a.strength, b.strength, .005f) }
      }
    }
  }

  @Test fun `un urto per bordo toccato, con la forza della velocita', e niente sotto la soglia`() {
    // Dritto a destra: a 118 dp dal bordo, con l'attrito arriva poco piu' piano.
    val f = phone(); f.release(900f, 0f); val hits = f.run(.3f) { 1f / 120f }
    assertEquals(1, hits.size)
    assertEquals("sul bordo, non al centro", R + 54f, hits[0].x, .1f); assertEquals(429f, hits[0].y, .1f)
    val arrival = 900f - ThrowFeel.Drag * (R - 180f)
    assertEquals(arrival / ThrowFeel.FullImpact, hits[0].strength, .01f)
    assertTrue("torna indietro piu' piano: ${f.vx}", -f.vx in arrival * ThrowFeel.Bounce * .8f..arrival * ThrowFeel.Bounce)
    val fast = phone().apply { release(3000f, 0f) }.run(.1f) { 1f / 120f }
    assertEquals(1f, fast[0].strength, 0f)
    // Appena sopra il bordo, lenta: rimbalza e basta.
    val slow = phone(R - 4f); slow.release(100f, 0f); assertTrue(slow.run(1f) { 1f / 120f }.isEmpty()); assertTrue(slow.x < R)
    val weak = phone(R - 4f); weak.release(150f, 0f); assertEquals(ThrowFeel.Weak, weak.run(.2f) { 1f / 120f }.single().strength, 0f)
  }

  @Test fun `in un angolo l'urto e' uno solo`() {
    val f = phone(); f.release((R - 180f) * 9f, (B - 429f) * 9f)
    val hits = f.run(.2f) { 1f / 120f }
    assertEquals(1, hits.size); assertEquals(R + 54f, hits[0].x, 1f); assertEquals(B + 54f, hits[0].y, 1f)
    assertTrue(f.vx < 0f && f.vy < 0f)
  }

  @Test fun `l'urto schiaccia dalla parte giusta, di piu' se e' forte, e poi torna tonda`() {
    fun squash(vx: Float, vy: Float): Pair<Float, Float> {
      val f = phone(); f.release(vx, vy); var w = 108f; var h = 108f
      repeat(60) { f.advance(1f / 120f); if (abs(f.w - 108f) > abs(w - 108f)) w = f.w; if (abs(f.h - 108f) > abs(h - 108f)) h = f.h }
      f.run(8f) { 1f / 120f }; assertEquals(108f, f.w, .06f); assertEquals(108f, f.h, .06f)
      return w to h
    }
    val (sideW, sideH) = squash(1400f, 0f); assertTrue("contro un fianco si stringe e si allunga: $sideW x $sideH", sideW < 108f && sideH > 108f)
    val (floorW, floorH) = squash(0f, 1400f); assertTrue("per terra si allarga e si schiaccia: $floorW x $floorH", floorW > 108f && floorH < 108f)
    val (softW, _) = squash(500f, 0f); assertTrue("piu' forte, piu' schiacciata", 108f - sideW > (108f - softW) * 1.5f)
  }

  @Test fun `duecento lanci a caso non escono mai, e si fermano tutti`() {
    val r = Random(7); val f = phone()
    repeat(200) { n ->
      val speed = 200f + r.nextFloat() * 6000f; val angle = r.nextFloat() * 6.2832f
      f.release(speed * kotlin.math.cos(angle), speed * kotlin.math.sin(angle))
      assertTrue(hypot(f.vx, f.vy) <= ThrowFeel.MaxSpeed + .5f)
      var time = 0f
      while (f.needsFrames) { val dt = .004f + r.nextFloat() * .05f; f.run(dt) { dt }; time += dt; assertTrue("lancio $n: ancora in moto dopo $time s", time < 12f) }
      assertEquals(0f, f.vx, 0f); assertEquals(0f, f.vy, 0f); assertEquals("la scia si e' raccolta", 0f, f.tailShare, 0f)
    }
  }

  @Test fun `la scia nasce sotto la testa, resta indietro di poco e rientra`() {
    val f = phone(); f.release(1500f, -600f)
    for (i in 1..ThrowFeel.TailPieces) { assertEquals(f.x, f.tailX(i), .01f); assertEquals(f.y, f.tailY(i), .01f) }
    f.run(.35f) { 1f / 120f }
    assertTrue(f.tailShare > .99f)
    // Il pezzo i sta dov'era la testa i ventesimi di secondo prima.
    val replay = phone(); replay.release(1500f, -600f); replay.run(.35f - 3 * ThrowFeel.TailGap) { 1f / 120f }
    assertEquals(replay.x, f.tailX(3), 4f); assertEquals(replay.y, f.tailY(3), 4f)
    for (i in 2..ThrowFeel.TailPieces) assertTrue(f.tailRadius(i) < f.tailRadius(i - 1))
    f.run(9f) { 1f / 120f }
    assertEquals(0f, f.tailShare, 0f); assertFalse(f.needsFrames)
  }

  @Test fun `la si riprende al volo, la si porta, la si rilancia`() {
    val f = phone(); f.release(1800f, -900f); f.run(.25f) { 1f / 120f }
    val at = f.x to f.y
    f.catchAt(f.x + 10f, f.y - 8f)
    assertEquals("presa: ferma li'", at, f.x to f.y); assertFalse(f.isFlying)
    f.run(.3f) { 1f / 120f }; assertEquals(at.first, f.x, .01f)
    f.drag(150f, 300f); assertEquals(140f, f.x, .01f); assertEquals(308f, f.y, .01f)
    f.drag(-200f, 3000f); assertEquals("il dito fuori, la goccia sul bordo", L, f.x, .01f); assertEquals(B, f.y, .01f)
    f.release(0f, -1200f); assertTrue(f.isFlying)
  }

  @Test fun `presa vicino al bordo, da ferma, non si sposta da sola`() {
    val f = phone(); f.catchAt(180f + 40f, 429f + 30f)
    repeat(30) { f.advance(1f / 120f) }
    assertEquals(180f, f.x, .01f); assertEquals(429f, f.y, .01f); assertFalse(f.needsFrames)
  }

  @Test fun `presa dalla scia, corre incontro al dito senza saltarci`() {
    val f = phone(); f.release(2000f, 0f); f.run(.05f) { 1f / 120f }
    val from = f.x; f.catchAt(from - 180f, f.y)
    assertEquals("al tocco non si muove", from, f.x, 0f)
    var last = f.x; var biggest = 0f
    while (f.needsFrames) { f.advance(1f / 120f); biggest = maxOf(biggest, abs(f.x - last)); last = f.x }
    assertTrue("il passo piu' lungo: $biggest dp", biggest < 30f)
    assertTrue("arriva vicino al dito", abs(f.x - (from - 180f)) <= maxOf(54f + 1f, L - (from - 180f) + 1f))
  }

  @Test fun `la finestra cambia a meta' volo e la goccia resta dentro, e continua`() {
    val f = phone(); f.release(1200f, -1600f); f.run(.4f) { 1f / 120f }
    for ((w, h) in listOf(780f to 360f, 360f to 390f, 1205f to 753f, 360f to 780f)) {
      val left = 8f + 54f; val right = maxOf(left, w - 8f - 54f); val top = 98f; val bottom = maxOf(top, h - 134f - 54f)
      val speed = hypot(f.vx, f.vy)
      f.frame(w, h, left, top, right, bottom, 54f)
      assertTrue("$w x $h: (${f.x}, ${f.y})", f.x in left - EPS..right + EPS && f.y in top - EPS..bottom + EPS)
      assertEquals(speed, hypot(f.vx, f.vy), .01f)
      for (i in 1..5) { assertEquals("la storia vecchia non vale piu'", f.x, f.tailX(i), .01f); assertEquals(f.y, f.tailY(i), .01f) }
      repeat(10) { f.advance(1f / 120f); assertTrue(f.x in left - EPS..right + EPS && f.y in top - EPS..bottom + EPS) }
    }
  }

  @Test fun `col movimento ridotto e' subito dove si sarebbe fermata`() {
    val a = phone().apply { release(1500f, -900f) }; a.run(12f) { 1f / 120f }
    val b = phone().apply { release(1500f, -900f); rest() }
    assertEquals(a.x, b.x, .6f); assertEquals(a.y, b.y, .6f); assertFalse(b.needsFrames); assertEquals(0, b.hits)
  }

  private companion object { const val L = 62f; const val T = 98f; const val R = 298f; const val B = 592f; const val EPS = .01f }
}
