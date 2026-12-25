package dev.antigravity.fluidglass.op4

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.control.LastMinute
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.guide.GuideMotion
import dev.antigravity.fluidglass.places.PlaceLight
import dev.antigravity.fluidglass.places.PlaceSpots
import dev.antigravity.fluidglass.places.openPlace
import dev.antigravity.fluidglass.places.placeVeil
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import dev.antigravity.fluidglass.steps.s08.CollectShape
import dev.antigravity.fluidglass.steps.s08.SlabSpeed
import dev.antigravity.fluidglass.steps.sceneOf
import dev.antigravity.fluidglass.world.SandPalette
import dev.antigravity.fluidglass.world.SandPlace
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** I conti dei passi 7 e 8, senza schermo: dove stanno le cose, che cosa succede fra un fotogramma e il dopo. */
class ContiTest {
  private fun stage(w: Int, h: Int, d: Float, font: Float = 1f) = Stage(IntSize((w * d).toInt(), (h * d).toInt()), Density(d, font))
  private val phone = stage(360, 780, 3f); private val land = Stage(IntSize(2560, 1600), Density(2.125f)); private val upright = Stage(IntSize(1600, 2560), Density(2.125f))

  // --- dove stanno

  @Test fun `le tre gocce stanno dove sono nella pagina`() {
    PlaceSpots(phone).drops.zip(listOf(Triple(116f, 196.56f, 92f), Triple(244f, 369.72f, 92f), Triple(110.48f, 538.2f, 86.48f))).forEach { (s, p) ->
      assertEquals(p.first * 3f, s.frame.center.x, .1f); assertEquals(p.second * 3f, s.frame.center.y, .1f); assertEquals(p.third * 6f, s.frame.width, .1f)
    }
    val u = land.unit; val h = land.height
    PlaceSpots(land).drops.forEachIndexed { i, s ->
      assertEquals((land.width / 2f + (i - 1) * land.width * .292f) * u, s.frame.center.x, .1f); assertEquals(h * .42f * u, s.frame.center.y, .1f); assertEquals(h * .41f * u, s.frame.width, .1f)
    }
  }

  // --- la luce

  /** Il colore del punto piu' chiaro di un luogo: la sabbia, con quello che ci sta sopra. */
  private fun seen(views: List<PlaceView>): FloatArray {
    val out = FloatArray(3)
    for (v in views) { val c = SandPalette.placeLook(SandPlace.of(v.place), v.hour, false).colors; for (k in 0..2) out[k] += (c[k] - out[k]) * v.alpha }
    return out
  }
  private val somewhere = FluidForm.circle(Offset(100f, 100f), 50f)

  @Test fun `fra il giorno e la notte la luce cala, non si spegne`() {
    for (key in listOf("duna", "cratere", "costa")) for ((from, to) in listOf(18f to 21.5f, 21.5f to 18f, 6.5f to 4f, 4f to 6.5f, 12f to 23.9f)) {
      val light = PlaceLight(from); var before = seen(light.views(somewhere, key, null)); var worst = 0f; var frames = 0
      light.aim(to)
      while (light.advance(1f / 120f) && frames < 400) { val now = seen(light.views(somewhere, key, null)); worst = max(worst, (0..2).maxOf { abs(now[it] - before[it]) }); before = now; frames++ }
      assertTrue("$key, dalle $from alle $to: in un fotogramma la sabbia cambia di $worst", worst < .10f)
      assertTrue("si ferma ($frames)", frames in 10..200)
      val end = light.views(somewhere, key, null); assertEquals("da ferma il luogo e' uno solo", 1, end.count { it.alpha > 0f }); assertEquals(to, end.last().hour, .01f)
    }
  }

  @Test fun `il luogo sta sempre all'ultimo posto, e i posti sono sempre tre`() {
    for (h in listOf(12f, 19.79f, 19.81f, 2f, 5.41f, 30f)) PlaceLight(h).views(somewhere, "costa", null).let { assertEquals(3, it.size); assertEquals(1f, it.last().alpha, 0f); assertEquals(PlaceLight.isNight(h), PlaceLight.isNight(it.last().hour)) }
  }

  @Test fun `l'ora scritta e' quella del comando`() {
    assertEquals("17:24", clockText(17.4f)); assertEquals("13:06", clockText(13.1f)); assertEquals("00:00", clockText(0f)); assertEquals("23:58", clockText(LastMinute)); assertEquals("00:00", clockText(24f))
    for (m in 0 until 24 * 60) assertEquals("%02d:%02d".format(m / 60, m % 60), clockText(m / 60f))
  }

  // --- il gesto

  @Test fun `riprendere il luogo a meta' del ritorno non da' uno scatto`() {
    for (s in listOf(phone, land, upright)) {
      val shape = CollectShape(s); val motion = GuideMotion(s); motion.snap(openPlace(s))
      val start = Offset(s.size.width * .55f, s.size.height * .2f)
      val hand = shape.grab(motion.slabs().first(), start); var p = start
      repeat(40) { p += Offset(0f, shape.travel * .0135f); motion.hold(CollectShape.pose(hand.moveTo(p))); motion.advance(1f / 120f) }
      motion.steer(openPlace(s), Offset.Unspecified, GuideSpring.Release); repeat(14) { motion.advance(1f / 120f) }
      val now = motion.slabs().first(); assertTrue("sta ancora tornando", now.frame.width < s.size.width + s.px(120f))
      val again = Offset(s.size.width * .4f, s.size.height * .5f); val second = shape.grab(now, again); val first = second.moveTo(again + Offset(0f, 1f))
      listOf(now.frame.left to first.frame.left, now.frame.top to first.frame.top, now.frame.right to first.frame.right, now.frame.bottom to first.frame.bottom).forEach { (a, b) -> assertTrue("salta di ${abs(a - b)} px", abs(a - b) < s.px(3f)) }
      // Poi il luogo e' del dito: dopo mezza corsa quello che non combaciava non c'e' piu'.
      var q = again; repeat(60) { q += Offset(0f, shape.travel / 60f); second.moveTo(q) }
      val end = second.moveTo(q); val pure = shape.pulled(second.pull, q); assertEquals(pure.frame.width, end.frame.width, s.px(2f))
    }
  }

  @Test fun `tirando poco a poco il luogo si stringe sempre, e a fine corsa e' la goccia sotto il dito`() {
    for (s in listOf(phone, land, upright)) {
      val shape = CollectShape(s); var before = shape.pulled(0f, Offset.Zero); assertEquals(shape.open.frame.width, before.frame.width, .1f); assertEquals(shape.open.frame.top, before.frame.top, .1f)
      for (i in 1..200) { val t = i / 200f; val now = shape.pulled(t, Offset(s.size.width / 2f, s.size.height * (.2f + t * .42f))); assertTrue(now.frame.width <= before.frame.width + .01f && now.frame.height <= before.frame.height + .01f); assertEquals(t, shape.pullOf(now.frame.width), .02f); before = now }
      assertEquals(2 * 62f * s.dropScale * s.unit, before.frame.width, .1f); assertEquals(before.frame.width / 2f, before.cornerRadii.topLeft, .1f)
    }
  }

  @Test fun `lasciato a meta' riparte con la velocita' che aveva, misure comprese`() {
    val s = phone; val shape = CollectShape(s); val motion = GuideMotion(s); motion.snap(openPlace(s)); val start = Offset(540f, 300f); val hand = shape.grab(motion.slabs().first(), start); val speed = SlabSpeed(); var p = start; var t = 0L
    speed.seen(motion.slabs().first(), t)
    repeat(30) { p += Offset(0f, 14f); t += 8; val piece = hand.moveTo(p); speed.seen(piece, t); motion.hold(CollectShape.pose(piece)); motion.advance(.008f) }
    val a = motion.slabs().first(); val b = hand.moveTo(p + Offset(0f, 14f)); val moving = b.frame.width - a.frame.width
    speed.released(t + 8, s.px(1600f)); motion.steer(openPlace(s), speed.center, GuideSpring.Release); motion.bump(0, speed.size); motion.advance(.008f)
    val after = motion.slabs().first().frame.width - a.frame.width
    assertTrue("tirando si stringeva di $moving a fotogramma", moving < -3f); assertTrue("al rilascio si stringe ancora ($after), poi torna", after < moving * .4f)
    speed.released(t + 200, s.px(1600f)); assertEquals("un dito fermo non lancia niente", Offset.Zero, speed.size)
  }

  @Test fun `il velo passa dalle scritte al comando senza scalini`() {
    for (s in listOf(phone, land)) {
      val shape = CollectShape(s); var before = placeVeil(s, shape.open, 0f)!!
      for (i in 1..120) { val u = i / 120f; val piece = shape.pulled(u * .5f, Offset(540f, 900f)); val now = placeVeil(s, piece, u) ?: error("sparito a $u"); assertTrue(abs(now.topAlpha - before.topAlpha) < .05f && abs(now.bottomAlpha - before.bottomAlpha) < .05f); before = now }
      assertEquals(0f, before.topAlpha, .001f); assertEquals(.60f, before.bottomAlpha, .001f)
    }
  }

  @Test fun `il passo 8 comincia dove il 7 finisce`() {
    for (s in listOf(phone, land, upright)) assertEquals(openPlace(s), sceneOf(Step.Collect).pose(s))
    assertEquals(3, PlaceScene.Mornings.size); assertTrue(PlaceScene.Mornings.all { !PlaceLight.isNight(it) && it < PlaceScene.Afternoon })
  }
}
