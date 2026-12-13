package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.field.GlassScrollEdgeCaptureScale
import dev.antigravity.fluidengine.ui.glass.field.GlassScrollEdgeProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-77 (PampAI) · Le regole pure del velo in alto accorciato con la tastiera aperta ([FluidTopVeilWithIme]): quanto
 * accorciare a ogni punto dell'animazione della tastiera, quanto resta della coda, dove finisce la chrome e cosa diventa il
 * profilo della striscia. La resa a pixel e la schermata vera stanno nella sample (`R38P77TopVeilImeTest`).
 */
class R38P77TopVeilImeTest {

  private fun shortening(
    option: FluidTopVeilWithIme,
    now: Int,
    source: Int = now,
    target: Int = now,
    reduced: Boolean = false,
    room: Float = 1000f,
    needed: Float = option.roomNeeded.value,
  ): Float = fluidTopVeilShortening(option.mode, reduced, now, source, target, room, needed)

  @Test fun `di serie il velo non cambia mai, nemmeno con la tastiera aperta`() {
    val off = FluidTopVeilWithIme.Unchanged
    assertEquals(0f, shortening(off, now = 0), 0f)
    assertEquals(0f, shortening(off, now = 300), 0f)
    assertEquals(0f, shortening(off, now = 150, source = 0, target = 300), 0f)
    assertEquals(0f, shortening(off, now = 300, reduced = true), 0f)
  }

  @Test fun `alla riga dei tasti il velo segue la tastiera fotogramma per fotogramma`() {
    val on = FluidTopVeilWithIme.ControlRow
    assertEquals("chiusa", 0f, shortening(on, now = 0), 0f)
    // Aprendosi: da 0 a 300 px, la frazione aperta.
    assertEquals(0.25f, shortening(on, now = 75, source = 0, target = 300), 1e-6f)
    assertEquals(0.5f, shortening(on, now = 150, source = 0, target = 300), 1e-6f)
    assertEquals("aperta e ferma", 1f, shortening(on, now = 300), 0f)
    // Chiudendosi: da 300 a 0, lo stesso conto all'indietro, senza salti.
    assertEquals(0.5f, shortening(on, now = 150, source = 300, target = 0), 1e-6f)
    assertEquals(0f, shortening(on, now = 0, source = 300, target = 0), 0f)
    // Arrivata senza animazione (sorgente e bersaglio indietro): conta quella che c'è.
    assertEquals(1f, shortening(on, now = 300, source = 0, target = 0), 0f)
  }

  @Test fun `col movimento ridotto il velo passa in una volta`() {
    val on = FluidTopVeilWithIme.ControlRow
    assertEquals("comincia ad aprirsi", 1f, shortening(on, now = 0, source = 0, target = 300, reduced = true), 0f)
    assertEquals("aperta", 1f, shortening(on, now = 300, reduced = true), 0f)
    assertEquals("comincia a chiudersi", 0f, shortening(on, now = 300, source = 300, target = 0, reduced = true), 0f)
    assertEquals("chiusa", 0f, shortening(on, now = 0, reduced = true), 0f)
  }

  @Test fun `quando lo spazio non basta decide con la tastiera intera, non a metà`() {
    // Sotto il velo intero, senza tastiera, restano 400 px; la tastiera ne prende 300: ne restano 100.
    val tight = FluidTopVeilWithIme.controlRowWhenTight(120.dp)
    assertEquals(0.5f, shortening(tight, now = 150, source = 0, target = 300, room = 400f, needed = 120f), 1e-6f)
    assertEquals(1f, shortening(tight, now = 300, room = 400f, needed = 120f), 0f)
    // A metà dell'apertura ci sarebbe spazio (250 px), ma la scelta è quella della tastiera aperta.
    assertEquals(0.1f, shortening(tight, now = 30, source = 0, target = 300, room = 400f, needed = 120f), 1e-6f)
    val roomy = FluidTopVeilWithIme.controlRowWhenTight(80.dp)
    assertEquals(0f, shortening(roomy, now = 300, room = 400f, needed = 80f), 0f)
    assertEquals(0f, shortening(roomy, now = 150, source = 0, target = 300, room = 400f, needed = 80f), 0f)
  }

  @Test fun `la coda va da quella di serie alla rampa di 0,2 tasti`() {
    val full = FluidScrollEdgeDefaults.reach(FluidScrollEdgeSide.Top)
    assertEquals(64.4f, full.value, 1e-3f)
    assertEquals(full, fluidTopVeilTail(full, 0f))
    assertEquals(9.2f, fluidTopVeilTail(full, 1f).value, 1e-3f)
    assertEquals((64.4f + 9.2f) / 2f, fluidTopVeilTail(full, 0.5f).value, 1e-3f)
    // La fascia di ripiego: da 34 dp alla stessa rampa.
    assertEquals(9.2f, fluidTopVeilTail(FluidTopBarClassicFadeTail, 1f).value, 1e-3f)
    // Una coda già più corta della rampa non si allunga.
    assertEquals(4.dp, fluidTopVeilTail(4.dp, 1f))
  }

  @Test fun `la chrome finisce dove finisce il velo vero, e di serie al bit come prima`() {
    for (edge in listOf(true, false)) {
      assertEquals(fluidTopBarChromeHeight(24.dp, edge), fluidTopBarChromeHeight(24.dp, edge, 0f))
    }
    assertEquals(24f + 46f + 64.4f, fluidTopBarChromeHeight(24.dp, true).value, 1e-3f)
    assertEquals(24f + 46f + 9.2f, fluidTopBarChromeHeight(24.dp, true, 1f).value, 1e-3f)
    assertEquals(24f + 46f + 9.2f, fluidTopBarChromeHeight(24.dp, false, 1f).value, 1e-3f)
  }

  @Test fun `il profilo accorciato tiene il velo dietro i tasti e libera il contenuto sotto`() {
    val soft = GlassScrollEdgeProfile.Soft.atResolution(GlassScrollEdgeCaptureScale)
    assertSame("a 1 è lo stesso profilo", soft, soft.withTail(1f))
    val k = FluidTopVeilImeTail / soft.reach
    val short = soft.withTail(k)
    assertEquals("la coda arriva a 0,2 tasti", FluidTopVeilImeTail, short.reach, 1e-5f)
    // Dietro la riga dei tasti, fino a 0,4 tasti dal bordo, velo e sfocatura sono quelli di serie, al bit.
    var d = -2f
    while (d <= -0.4f) {
      assertEquals("velo a $d", soft.veil(d), short.veil(d), 0f)
      assertEquals("sfocatura a $d", soft.blur(d), short.blur(d), 0f)
      d += 0.05f
    }
    // Nell'ultimo tratto dietro i tasti cambia solo la pendenza al bordo, e mai verso meno: i controlli non perdono né
    // velo né sfocatura (al più un punto di velo e due di sfocatura in più, vicino al bordo).
    d = -0.4f
    while (d <= 0f) {
      val veil = short.veil(d) - soft.veil(d)
      val blur = short.blur(d) - soft.blur(d)
      assertTrue("velo a $d: ${soft.veil(d)} → ${short.veil(d)}", veil >= -1e-6f && veil <= 0.01f)
      assertTrue("sfocatura a $d: ${soft.blur(d)} → ${short.blur(d)}", blur >= -1e-6f && blur <= 0.025f)
      d += 0.02f
    }
    assertEquals("al bordo dei tasti lo stesso velo", soft.veil(0f), short.veil(0f), 0f)
    // Sotto la rampa il contenuto è nudo; col profilo di serie lì c'è ancora velo.
    for (below in listOf(0.25f, 0.4f, 0.7f, 1f)) {
      assertEquals(0f, short.veil(below), 0f)
      assertEquals(0f, short.blur(below), 0f)
      assertNotEquals(0f, soft.veil(below))
    }
    // La curva resta liscia e monotona anche così corta.
    var last = short.veil(-1f)
    d = -1f
    while (d <= 0.3f) {
      val v = short.veil(d)
      assertTrue("il velo non cresce verso il contenuto a $d", v <= last + 1e-6f)
      last = v
      d += 0.005f
    }
  }

  @Test fun `la striscia tiene l'ultimo profilo accorciato e torna a quello di serie a zero`() {
    val soft = GlassScrollEdgeProfile.Soft
    val tail = ScrollEdgeTail(soft, FluidTopVeilImeTail / soft.reach)
    assertSame(soft, tail.at(0f))
    val half = tail.at(0.5f)
    assertSame("lo stesso accorciamento non rifà il profilo", half, tail.at(0.5f))
    assertEquals((soft.reach + FluidTopVeilImeTail) / 2f, half.reach, 1e-5f)
    assertEquals(FluidTopVeilImeTail, tail.at(1f).reach, 1e-5f)
    assertSame(soft, tail.at(0f))
    assertSame("un valore non numerico vale zero", soft, tail.at(Float.NaN))
  }

  @Test fun `le opzioni si confrontano per valore`() {
    assertEquals(FluidTopVeilWithIme.controlRowWhenTight(90.dp), FluidTopVeilWithIme.controlRowWhenTight(90.dp))
    assertNotEquals(FluidTopVeilWithIme.controlRowWhenTight(90.dp), FluidTopVeilWithIme.controlRowWhenTight(91.dp))
    assertNotEquals(FluidTopVeilWithIme.ControlRow, FluidTopVeilWithIme.Unchanged)
  }
}
