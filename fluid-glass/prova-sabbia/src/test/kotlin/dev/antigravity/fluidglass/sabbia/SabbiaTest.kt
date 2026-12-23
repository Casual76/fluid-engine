package dev.antigravity.fluidglass.sabbia

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.world.SandCommonAgsl
import dev.antigravity.fluidglass.world.SandHeightAgsl
import dev.antigravity.fluidglass.world.SandKind
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandLightAgsl
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandPace
import dev.antigravity.fluidglass.world.SandPalette
import dev.antigravity.fluidglass.world.SandProgramKey
import dev.antigravity.fluidglass.world.SandSource
import dev.antigravity.fluidglass.world.SandTables
import dev.antigravity.fluidglass.world.covers
import dev.antigravity.fluidglass.world.hole
import dev.antigravity.fluidglass.world.strips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SabbiaTest {
  @Test fun leMisureSonoQuelleDellaPagina() {
    val t = SandLayout(1080, 2340, 3f, false)
    assertEquals(383.76f, t.titleBaseline, .01f); assertEquals(138.728f, t.titleSize, .05f); assertEquals(336f, t.titleEnd, .01f)
    assertEquals(331.5f, t.orbitY, .01f); assertEquals(134f, t.orbitA, .01f); assertEquals(191.1f, t.orbitB, .01f)
    assertEquals(192.934f, t.clockX(7.5f), .02f); assertEquals(.68f, t.clockScale, .001f)
    assertEquals(635f, t.calmBelow[0], .01f); assertEquals(390f, t.dune[0], .01f); assertEquals(57.72f, t.dune[1], .01f)
    val l = SandLayout(2561, 1600, 2.125f, false)
    assertTrue(l.landscape); assertEquals(245.95f, l.titleSize, .1f); assertEquals(569f, l.calmBelow[0], .1f); assertEquals(376.5f, l.orbitA, .1f)
  }

  @Test fun ilTabletInPiediIngrandisceDiUnTerzo() {
    val l = SandLayout(1600, 2560, 2.125f, false)
    assertFalse(l.landscape); assertEquals(2.7625f, l.pxPerDp, .0001f); assertEquals(579f, l.width, .5f)
  }

  @Test fun iColoriDelleOreSaltanoLaFasciaSenzaContrasto() {
    var dentro = 0; var passi = 0; var h = 0f
    while (h < 24f) { val c = SandPalette.hourColors(h); val y = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]; if (y > .15f && y < .28f) dentro++; passi++; h += .01f }
    assertTrue("$dentro su $passi", dentro < passi * .02f)
  }

  @Test fun iColoriDelleSetteEMezzaSonoQuelliDellaPagina() {
    val c = SandPalette.hourColors(7.5f)
    val pagina = floatArrayOf(.92527f, .37120f, .13247f, .53091f, .09330f, .02744f, .81540f, .13371f, .02417f)
    for (i in pagina.indices) assertEquals(pagina[i], c[i], .002f)
  }

  @Test fun leDistanzeSonoQuelleVere() {
    // Tre punti accesi in una griglia: la distanza dal piu' vicino, contata a mano.
    val w = 23; val h = 17; val semi = listOf(3 to 4, 19 to 2, 11 to 15); val g = FloatArray(w * h) { 1e10f }
    semi.forEach { (x, y) -> g[y * w + x] = 0f }
    SandTables.squaredDistance(g, w, h)
    for (y in 0 until h) for (x in 0 until w) assertEquals(semi.minOf { (a, b) -> (x - a) * (x - a) + (y - b) * (y - b) }.toFloat(), g[y * w + x], .001f)
  }

  @Test fun ogniProgrammaTieneSoloLeSueParti() {
    val nuda = SandProgramKey(setOf(SandKind.Plain), front = false, trace = false, ripples = false, noiseLevels = 2, shadowSteps = 5)
    val s = SandSource.compose(SandCommonAgsl + SandLightAgsl, nuda.flags(), 5)
    assertFalse("#" in s); assertFalse("@" in s); assertTrue("j <= 5" in s); assertTrue("float(j) * 1.8000" in s)
    val nomi = SandSource.names(s)
    assertTrue("uCol6a" in nomi && "altezza" in nomi && "uP" in nomi); assertFalse("titoloT" in nomi || "uFr" in nomi || "uOnde" in nomi)
    val fronte = SandSource.names(SandSource.compose(SandCommonAgsl + SandHeightAgsl, nuda.copy(kinds = setOf(SandKind.Title, SandKind.Clock), front = true, ripples = true).flags(), 9))
    assertTrue(listOf("titoloT", "cifraB1", "uFr", "uOnde", "uS4b").all { it in fronte })
  }

  @Test fun sottoUnLuogoMancaSoloLaSabbiaCheNonSiVede() {
    val w = 120; val h = 75; var provati = 0
    for (k in 0..40) {
      // Un luogo che cresce dal suo posto fino oltre la finestra, come nel passo 7.
      val u = k / 40f; val a = 20f + u * 125f; val b = 20f + u * 80f; val x = 25f + u * 35f; val y = 30f + u * 7.5f; val r = minOf(a, b) / 2f * (1f - .6f * u)
      val v = PlaceView("duna", 9f, Rect(x - a / 2, y - b / 2, x + a / 2, y + b / 2), r)
      val buco = hole(listOf(v), w, h) ?: continue
      provati++
      val visti = BooleanArray(w * h); strips(buco, w, h) { l, t, rr, bb -> for (j in t until bb) for (i in l until rr) visti[j * w + i] = true }
      for (j in 0 until h) for (i in 0 until w) if (!visti[j * w + i]) {
        // I quattro spigoli del pixel devono stare dentro il luogo arrotondato.
        for ((px, py) in listOf(i to j, i + 1 to j, i to j + 1, i + 1 to j + 1)) {
          val dx = maxOf(kotlin.math.abs(px - x) - (a / 2 - r), 0f); val dy = maxOf(kotlin.math.abs(py - y) - (b / 2 - r), 0f)
          assertTrue("passo $k pixel $i,$j", kotlin.math.hypot(dx, dy) <= r + .001f)
        }
      }
    }
    assertTrue("$provati", provati > 15)
  }

  @Test fun unLuogoOltreLaFinestraCopreAncheConGliAngoliTondi() {
    assertTrue(covers(PlaceView("duna", 9f, Rect(-85f, -85f, 445f, 865f), 120f), 360, 780))
    assertFalse(covers(PlaceView("duna", 9f, Rect(-20f, -85f, 445f, 865f), 120f), 360, 780))
    assertFalse(covers(PlaceView("duna", 9f, Rect(-85f, -85f, 445f, 865f), 120f, alpha = .5f), 360, 780))
  }

  // --- la discesa automatica, su tempi finti

  /** Fa scorrere una fila di intervalli in millisecondi e dice la scelta e dopo quanti secondi e' arrivata. */
  private fun discesa(hz: Float, now: Float = 1f, intervallo: (Int) -> Float): Pair<Float?, Float> {
    val p = SandPace({ hz }); var t = 1_000_000_000L; var i = 0
    while (p.scale == null && i < 5000) { p.frame(t, now); t += (intervallo(i++) * 1e6f).toLong() }
    return p.scale to (t - 1_000_000_000L) / 1e9f
  }

  @Test fun chiTieneIlRitmoRestaPieno() {
    val (scelta, quando) = discesa(120f) { 8.333f }
    assertEquals(1f, scelta!!, 0f); assertTrue("$quando", quando < 2f)
    assertEquals(1f, discesa(60f) { 16.667f }.first!!, 0f)
    // Tab S9 nel suo momento peggiore: un fotogramma perso ogni quaranta.
    assertEquals(1f, discesa(120f) { if (it % 40 == 39) 16.667f else 8.333f }.first!!, 0f)
    assertEquals(.75f, discesa(120f, now = .75f) { 8.333f }.first!!, 0f)
  }

  @Test fun unaSchedaLentaScendeQuantoServe() {
    // Lavoro di 10 ms a 120: un fotogramma ogni cinque arriva doppio.
    assertEquals(.75f, discesa(120f) { if (it % 5 == 4) 16.667f else 8.333f }.first!!, 0f)
    assertEquals(.5f, discesa(120f) { 16.667f }.first!!, 0f)
    assertEquals(.5f, discesa(60f) { 50f }.first!!, 0f)
    assertEquals(.5f, discesa(120f, now = .75f) { 14f }.first!!, 0f)
  }

  @Test fun ilDitoCheSiFermaNonSembraUnaSchedaLenta() {
    // Un quarto di secondo di movimento, poi una pausa corta (120 ms) o lunga (800 ms).
    assertEquals(1f, discesa(120f) { if (it % 30 == 29) 120f else 8.333f }.first!!, 0f)
    assertEquals(1f, discesa(120f) { if (it % 30 == 29) 800f else 8.333f }.first!!, 0f)
  }

  @Test fun lAvvioLentoNonConta() {
    // Trecento millisecondi di compilazioni, poi tutto regolare.
    assertEquals(1f, discesa(120f) { if (it < 5) 60f else 8.333f }.first!!, 0f)
  }

  @Test fun siDecideUnaVoltaSola() {
    var scelte = 0; val p = SandPace({ 120f }, onDecision = { scelte++ }); var t = 1L
    repeat(400) { p.frame(t, 1f); t += 8_333_000L }
    repeat(400) { p.frame(t, 1f); t += 40_000_000L }
    assertEquals(1, scelte); assertEquals(1f, p.scale!!, 0f)
    // Chi ha gia' scelto in un avvio precedente non misura piu'.
    val q = SandPace({ 120f }, known = .5f); repeat(400) { assertFalse(q.frame(t, .5f)); t += 8_333_000L }; assertEquals(.5f, q.scale!!, 0f)
  }

  @Test fun soloLeFinestreGrandiScendonoATreQuarti() {
    assertEquals(1f, SandOptions.forWindow(1080, 2340).scale, 0f); assertEquals(.75f, SandOptions.forWindow(2560, 1600).scale, 0f); assertEquals(.75f, SandOptions.forWindow(1600, 2560).scale, 0f)
  }

  @Test fun ilGiroDelDispositivoStaNeiDodiciMinuti() {
    val secondi = Casi.giri("dispositivo").sumOf { g -> 5.5 + g.casi.size * (if (g.carico) 5.5 + .6 else 5.5 + 2.3) }
    assertTrue("$secondi", secondi in 300.0..600.0)
  }

  @Test fun ilRiassuntoContaFotogrammiVeri() {
    val r = Riassunto((1..100).map { it.toFloat() })
    assertEquals(50f, r.mediana, 0f); assertEquals(95f, r.p95, 0f); assertEquals(100f, r.massimo, 0f); assertEquals(4, r.oltre(96f))
    assertEquals(0f, Riassunto(emptyList()).p95, 0f)
    val ms = 1_000_000L; val ritmo = Ritmo(listOf(0L, 8 * ms, 16 * ms, 32 * ms, 40 * ms), 8f)
    assertEquals(125f, ritmo.hz, .1f); assertEquals(1, ritmo.saltati)
  }
}
