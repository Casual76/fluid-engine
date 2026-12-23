package dev.antigravity.fluidglass.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.sceneOf
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il moto del vetro-guida, coi numeri e basta: da qualunque passo a qualunque altro, interrotto e invertito, non salta mai. */
class GuideMotionTest {
  private val phone = Stage(IntSize(1080, 2340), Density(3f))
  private val tablet = Stage(IntSize(2560, 1600), Density(2.125f))
  private val upright = Stage(IntSize(1600, 2560), Density(2.125f))

  private fun pose(step: Step, stage: Stage) = sceneOf(step).pose(stage)
  private fun GuideMotion.go(pose: GuidePose, v: Offset = Offset.Unspecified) = steer(pose, v, GuideSpring.Passage)

  /** La strada piu' lunga fatta in un fotogramma da un bordo qualunque di un pezzo che c'era gia', in pixel. */
  private class Watch(private val m: GuideMotion) {
    private var before = m.slabs(); var worst = 0f; private set
    fun look() {
      val now = m.slabs()
      for (i in 0 until minOf(before.size, now.size)) {
        val a = before[i].frame; val b = now[i].frame
        worst = maxOf(worst, abs(a.left - b.left), abs(a.top - b.top), abs(a.right - b.right), abs(a.bottom - b.bottom))
      }
      before = now
    }
  }

  private fun GuideMotion.run(seconds: Float, hz: Int = 120, each: () -> Unit = {}) = repeat((seconds * hz).toInt()) { advance(1f / hz); each() }

  @Test fun `la molla non dipende da quanti fotogrammi ci sono`() {
    val fine = Spring(0f, .01f, GuideSpring(.5f, .8f)).apply { aim(100f); push(900f) }; val coarse = Spring(0f, .01f, GuideSpring(.5f, .8f)).apply { aim(100f); push(900f) }
    repeat(24) { fine.advance(1f / 240f) }; repeat(6) { coarse.advance(1f / 60f) }
    assertEquals(fine.value, coarse.value, .01f); assertEquals(fine.velocity, coarse.velocity, .5f)
    repeat(2000) { fine.advance(1f / 120f) }
    assertTrue(fine.isResting); assertEquals(100f, fine.value, 0f)
  }

  @Test fun `ogni passaggio arriva alla posa del passo, avanti e indietro, su tre finestre`() {
    for (stage in listOf(phone, tablet, upright)) for (from in Step.entries) for (to in Step.entries) {
      if (from == to) continue
      val m = GuideMotion(stage); m.snap(pose(from, stage)); m.go(pose(to, stage))
      m.run(3f)
      assertFalse("$from>$to non si ferma", m.isMoving)
      val goal = pose(to, stage).pieces; val now = m.slabs()
      assertEquals("$from>$to", goal.size, now.size)
      goal.zip(now).forEach { (a, b) ->
        assertEquals(a.frame.left, b.frame.left, .5f); assertEquals(a.frame.top, b.frame.top, .5f); assertEquals(a.frame.right, b.frame.right, .5f); assertEquals(a.frame.bottom, b.frame.bottom, .5f)
        assertEquals(a.cornerRadii.topLeft, b.cornerRadii.topLeft, .5f); assertEquals(a.smoothing, b.smoothing, .001f)
      }
    }
  }

  @Test fun `interrotto al venti, cinquanta e ottanta per cento e invertito, nessun fotogramma salta`() {
    for (stage in listOf(phone, tablet)) for (i in 0 until Step.entries.size - 1) for (at in listOf(.2f, .5f, .8f)) {
      val a = pose(Step.entries[i], stage); val b = pose(Step.entries[i + 1], stage)
      // Il metro: la strada piu' lunga di un fotogramma nello stesso passaggio lasciato in pace, nei due versi.
      val calm = listOf(a to b, b to a).maxOf { (x, y) -> GuideMotion(stage).let { m -> m.snap(x); m.go(y); Watch(m).also { w -> m.run(1.2f) { w.look() } }.worst } }
      val m = GuideMotion(stage); m.snap(a); m.go(b); val w = Watch(m)
      m.run(.52f * at) { w.look() }
      val seen = m.slabs()
      m.go(a)
      val now = m.slabs()
      assertEquals("${Step.entries[i]} al $at: invertire non muove niente da solo", seen.map { it.frame }, now.take(seen.size).map { it.frame })
      // Chi era gia' sparito rinasce, ma dentro un pezzo che c'e': non si vede comparire.
      now.drop(seen.size).forEach { n -> assertTrue("${Step.entries[i]} al $at: ${n.frame} nasce fuori da ${seen.map { it.frame }}", seen.any { it.frame.contains(n.frame.center) }) }
      m.run(2f) { w.look() }
      assertTrue("${Step.entries[i]} al $at: ${w.worst} px in un fotogramma, da solo $calm", w.worst <= calm * 1.6f + 2f)
      assertFalse(m.isMoving)
    }
  }

  @Test fun `sotto il dito il pezzo e' li' subito, e al rilascio riparte con la sua velocita'`() {
    val m = GuideMotion(phone); val rest = pose(Step.Throw, phone); m.snap(rest)
    val from = rest.pieces.first().frame.center
    repeat(12) { i -> m.hold(0, from + Offset(20f * (i + 1), 0f)); m.advance(1f / 120f) }
    assertEquals(from.x + 240f, m.slabs().first().frame.center.x, .01f)
    m.go(rest)
    val x = m.slabs().first().frame.center.x; m.advance(1f / 120f)
    val first = m.slabs().first().frame.center.x - x
    // 20 px a fotogramma, che sono 2400 al secondo: il primo fotogramma libero ne fa ancora buona parte.
    assertTrue("$first", first > 12f && first <= 21f)
  }

  @Test fun `un dito fermo non lascia velocita'`() {
    val m = GuideMotion(phone); val rest = pose(Step.Throw, phone); m.snap(rest); val at = rest.pieces.first().frame.center + Offset(300f, 0f)
    m.hold(0, at); repeat(30) { m.advance(1f / 120f) }
    assertFalse("fermo sotto il dito: nessun fotogramma", m.isMoving)
    m.go(rest); val x = m.slabs().first().frame.center.x; m.advance(1f / 120f)
    assertTrue(m.slabs().first().frame.center.x <= x)
  }

  @Test fun `un pezzo nuovo nasce dentro quello piu' vicino`() {
    val m = GuideMotion(phone); m.snap(pose(Step.Shade, phone)); val plate = m.slabs().single().frame
    m.go(pose(Step.Split, phone))
    val born = m.slabs().drop(1)
    assertEquals(4, born.size)
    born.forEach { assertTrue("${it.frame} fuori da $plate", plate.inflate(1f).contains(it.frame.center)) }
  }

  @Test fun `scegliendo un luogo quello diventa il primo e niente si muove`() {
    val m = GuideMotion(phone); m.snap(pose(Step.Place, phone)); val before = m.slabs()
    m.lead(2)
    assertEquals(listOf(before[2], before[1], before[0]), m.slabs())
  }

  @Test fun `lo scorrimento sposta tutto, e lasciando la fine non si vede nessun salto`() {
    val m = GuideMotion(phone); m.snap(pose(Step.Engine, phone)); val y = m.slabs().first().frame.top
    m.scrolled(-300f); assertEquals(y - 300f, m.slabs().first().frame.top, .01f)
    m.absorbScroll(); assertEquals(y - 300f, m.slabs().first().frame.top, .01f)
    m.go(pose(Step.Drop, phone)); m.run(3f)
    assertEquals(pose(Step.Drop, phone).pieces.first().frame.top, m.slabs().first().frame.top, .5f)
  }

  @Test fun `il materiale cambia a poco a poco e i pezzi non escono mai dagli otto`() {
    val m = GuideMotion(phone); m.snap(pose(Step.Sun, phone)); m.go(pose(Step.Shade, phone)); var before = m.plateShare
    m.run(1.5f) { assertTrue(m.plateShare - before < .06f); before = m.plateShare; assertTrue(m.slabs().size in 1..8) }
    assertEquals(1f, m.plateShare, .001f)
    m.go(GuidePose(pose(Step.Drop, phone).pieces, GuideMaterial.Letters, 0.dp)); m.run(2f)
    assertEquals(GuideMaterial.Letters, m.lens)
  }

  @Test fun `prima di Android 13 una scritta grande o un'icona sulla goccia si legge su ogni sabbia, a ogni ora`() {
    fun light(c: List<Float>) = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]
    for (step in Step.entries) for (i in 0..96) {
      val hour = i / 4f; val sand = SandPalette.look(step, hour).colors.take(3)
      // Il velo si mescola coi colori come li ha lo schermo, non con la luce.
      val drop = light(sand.map { ((it.coerceIn(0f, 1f).pow(1 / 2.2f)) * (1f - DropVeil) + DropVeil).pow(2.2f) })
      val ink = if (SandInk.of(step, hour).phrase) 1f else light(listOf(DarkInk.red, DarkInk.green, DarkInk.blue).map { it.pow(2.2f) })
      // Nella duna sulla targa le scritte vanno coi colori della targa.
      val contrast = (max(drop, ink) + .05f) / (min(drop, ink) + .05f)
      if (step != Step.Shade) assertTrue("$step alle $hour: $contrast", contrast >= 3f)
    }
  }

  @Test fun `si lascia un pezzo solo, e l'altro resta sotto il suo dito`() {
    val m = GuideMotion(phone); val rest = pose(Step.Split, phone); m.snap(rest)
    fun at(i: Int) = m.slabs()[i].frame.center
    fun near(what: String, a: Offset, b: Offset) = assertTrue("$what: $a invece di $b", (a - b).getDistance() < .5f)
    val home = List(2) { rest.pieces[it].frame.center }; val here = home[1] + Offset(-60f, 150f)
    m.hold(0, home[0] + Offset(120f, -90f)); m.hold(1, here); m.advance(1f / 120)
    m.steer(rest, Offset(300f, 0f), GuideSpring.Release, only = 0)
    m.run(1.5f) { near("in mano", at(1), here) }
    near("lasciato, torna", at(0), home[0])
    m.hold(1, here + Offset(40f, 0f)); near("il dito lo muove ancora", at(1), here + Offset(40f, 0f))
    m.steer(rest, Offset.Zero, GuideSpring.Release); m.run(1.5f); near("lasciato anche lui", at(1), home[1])
  }

  @Test fun `un pezzo che si muove sotto il dito non e' fermo, a dito fermo si'`() {
    val m = GuideMotion(phone); val rest = pose(Step.Split, phone); m.snap(rest); assertFalse(m.isMoving)
    m.hold(1, rest.pieces[1].frame.center + Offset(30f, 0f)); assertTrue("spostato in questo fotogramma", m.isMoving)
    m.run(.5f); assertFalse("a dito fermo non si chiedono fotogrammi", m.isMoving)
  }

  @Test fun `una velocita' qualunque resta dentro la finestra o ci torna`() {
    val m = GuideMotion(phone); val rest = pose(Step.Throw, phone); m.snap(rest); m.hold(0, rest.pieces.first().frame.center); m.steer(rest, Offset(9000f, -12000f), GuideSpring.Release); m.run(3f)
    val c = m.slabs().first().frame.center; assertTrue(hypot(c.x - rest.pieces.first().frame.center.x, c.y - rest.pieces.first().frame.center.y) < 1f)
  }
}
