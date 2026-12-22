package dev.antigravity.fluidglass.sabbia

import dev.antigravity.fluidglass.world.SandCommonAgsl
import dev.antigravity.fluidglass.world.SandHeightAgsl
import dev.antigravity.fluidglass.world.SandKind
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandLightAgsl
import dev.antigravity.fluidglass.world.SandPalette
import dev.antigravity.fluidglass.world.SandProgramKey
import dev.antigravity.fluidglass.world.SandSource
import dev.antigravity.fluidglass.world.SandTables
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

  @Test fun ilRiassuntoContaFotogrammiVeri() {
    val r = Riassunto((1..100).map { it.toFloat() })
    assertEquals(50f, r.mediana, 0f); assertEquals(95f, r.p95, 0f); assertEquals(100f, r.massimo, 0f); assertEquals(4, r.oltre(96f))
    assertEquals(0f, Riassunto(emptyList()).p95, 0f)
    val ms = 1_000_000L; val ritmo = Ritmo(listOf(0L, 8 * ms, 16 * ms, 32 * ms, 40 * ms), 8f)
    assertEquals(125f, ritmo.hz, .1f); assertEquals(1, ritmo.saltati)
  }
}
