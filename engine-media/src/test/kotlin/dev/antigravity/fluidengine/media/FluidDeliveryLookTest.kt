package dev.antigravity.fluidengine.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R4 (W3 opus difetto 3) · L'orologio della foto in consegna nel pannello degli allegati ([FluidDelivery.step]): i tempi
 * del rumore e della barra, fotogramma per fotogramma a 120 Hz, senza disegnare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidDeliveryLookTest {
  private val frame = 8_333_333L
  private val p = FluidDeliveryLookProfile

  /** Fa girare [delivery] fino a [millis] dal primo fotogramma; restituisce l'ultimo «c'è ancora da disegnare». */
  private fun FluidDelivery.runTo(millis: Long, from: Long = 0L, reduced: Boolean = false): Boolean {
    var t = from * 1_000_000L
    var more = true
    while (t <= millis * 1_000_000L && more) {
      more = step(t, reduced)
      t += frame
    }
    return more
  }

  @Test
  fun `una consegna svelta non mostra niente`() {
    val d = FluidDelivery()
    assertTrue(d.runTo(100))
    assertEquals(1f, d.reveal)
    assertEquals(0f, d.barAlpha)
    d.finished = true
    d.delivered = true
    assertFalse("finita entro l'attesa: niente da disegnare", d.step(110_000_000L, reduced = false))
    assertFalse(d.visible)
    assertEquals(1f, d.reveal)
  }

  @Test
  fun `senza avanzamento la foto diventa rumore e poi si scioglie piano`() {
    val d = FluidDelivery()
    d.progress = FluidMediaProgress(0, 1)
    d.runTo(p.GraceMillis - 10)
    assertEquals("nell'attesa la foto resta com'è", 1f, d.reveal)
    d.runTo(p.GraceMillis + p.InMillis + 10, from = p.GraceMillis - 2)
    assertTrue("dopo l'entrata è quasi tutta rumore (${d.reveal})", d.reveal < 0.08f)
    assertEquals(1f, d.barAlpha, 0.001f)
    assertFalse("la barra va da sola", d.segment.isNaN())
    val early = d.reveal
    d.runTo(3_150, from = p.GraceMillis + p.InMillis + 12)
    assertTrue("a 3 s si vede un po' di foto (${d.reveal})", d.reveal in 0.35f..0.5f && d.reveal > early)
    d.runTo(20_000, from = 3_152)
    assertTrue("non arriva mai alla foto da sola (${d.reveal})", d.reveal < p.CreepReach + 0.001f)
  }

  @Test
  fun `all'arrivo la barra si riempie e il rumore se ne va`() {
    val d = FluidDelivery()
    d.runTo(2_000)
    val revealAtEnd = d.reveal
    d.delivered = true
    d.finished = true
    d.runTo(2_000 + p.BarFinishMillis.toLong() + 5, from = 2_001)
    assertTrue(d.segment.isNaN())
    assertEquals("la barra è piena", 1f, d.bar, 0.01f)
    assertTrue("il rumore se ne sta andando", d.reveal > revealAtEnd)
    val more = d.runTo(2_000 + p.OutMillis.toLong() + 20, from = 2_000 + p.BarFinishMillis.toLong() + 6)
    assertFalse("finito il disegno", more)
    assertEquals(1f, d.reveal, 0.0001f)
    assertEquals(0f, d.barAlpha, 0.0001f)
  }

  @Test
  fun `una consegna rifiutata non riempie la barra`() {
    val d = FluidDelivery()
    d.runTo(1_000)
    d.finished = true
    var t = 1_001L
    var fullest = 0f
    while (d.step(t * 1_000_000L, reduced = false)) {
      if (d.segment.isNaN()) fullest = maxOf(fullest, d.bar)
      t += 8
    }
    assertEquals("la barra non si è mai riempita", 0f, fullest)
    assertEquals(1f, d.reveal, 0.0001f)
  }

  @Test
  fun `con l'avanzamento vero barra e foto lo seguono`() {
    val d = FluidDelivery()
    d.progress = FluidMediaProgress(0, 1, bytesDone = 250, bytesTotal = 1_000)
    d.runTo(1_000)
    assertTrue(d.segment.isNaN())
    assertEquals(0.25f, d.bar, 0.01f)
    assertEquals(p.ProgressReach * 0.25f, d.reveal, 0.01f)
    d.progress = FluidMediaProgress(0, 1, bytesDone = 750, bytesTotal = 1_000)
    d.runTo(1_060, from = 1_001)
    assertTrue("segue senza saltare (${d.bar})", d.bar in 0.4f..0.74f)
    d.runTo(2_000, from = 1_061)
    assertEquals(0.75f, d.bar, 0.01f)
  }

  @Test
  fun `il rumore ancora coperto cambia, ma non con riduci movimento`() {
    val d = FluidDelivery()
    d.runTo(600)
    val a = d.seed
    d.runTo(800, from = 601)
    assertTrue("cambia", d.seed != a)
    val r = FluidDelivery()
    r.runTo(600, reduced = true)
    val b = r.seed
    val revealB = r.reveal
    r.runTo(3_000, from = 601, reduced = true)
    assertEquals("fermo", b, r.seed)
    assertEquals("con riduci movimento la foto resta a metà, ferma", p.ReducedReveal, r.reveal, 0.0001f)
    assertEquals(revealB, r.reveal, 0.0001f)
  }
}
