package dev.antigravity.fluidglass.so1

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.s02.SunScene
import dev.antigravity.fluidglass.steps.s02.SunTrack
import dev.antigravity.fluidglass.steps.s03.ShadeScene
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La logica dei passi 2 e 3, senza disegno: la pista del sole, il confine della duna, le cifre che il sole non tocca. */
class LuceTest {

  /** Le finestre del progetto, in pixel a densita' 1 (i dp di Android coincidono coi pixel). */
  private fun stage(w: Int, h: Int, fontScale: Float = 1f) = Stage(IntSize(w, h), Density(1f, fontScale))
  private val windows = listOf(
    "telefono" to stage(360, 780), "telefono testo 200%" to stage(360, 780, 2f), "telefono piccolo" to stage(320, 640),
    "tablet sdraiato" to stage(1205, 753), "tablet in piedi" to stage(753, 1205), "mezzo telefono" to stage(360, 390), "mezzo tablet" to stage(602, 753),
  )

  private fun run(sun: SunTrack, frames: Int = 120) { repeat(frames) { sun.advance(1f / 120f) } }

  @Test fun `il sole va al dito per la strada piu' corta e la strada si conta in ore`() {
    val s = stage(360, 780).sand; val sun = SunTrack(7.5f)
    // Un quarto di giro in avanti: dalle 7 e 30 alle 13 e 30 (l'angolo di mezzogiorno e' in alto).
    val a = SunTrack.angleOf(13.5f)
    val walked = sun.aimAt(s.orbitX + cos(a) * s.orbitA, s.orbitY + sin(a) * s.orbitB, s)
    assertEquals(6f, walked, .05f); run(sun); assertEquals(13.5f, sun.hour, .05f)
  }

  @Test fun `vicino al centro della pista il dito non dice niente`() {
    val s = stage(360, 780).sand; val sun = SunTrack(7.5f)
    assertEquals(0f, sun.aimAt(s.orbitX + 3f, s.orbitY - 3f, s), 0f); run(sun)
    assertEquals(7.5f, sun.hour, 1e-3f)
  }

  @Test fun `un giro intero passa mezzanotte senza salti`() {
    val s = stage(360, 780).sand; val sun = SunTrack(22f)
    var lastX = sun.x(s); var lastY = sun.y(s); var lastTurned = sun.turned
    // Dalle 22, quattro ore piu' avanti e una intera sopra la mezzanotte, a passi piccoli, un fotogramma per passo.
    for (i in 1..80) {
      val a = SunTrack.angleOf(22f + i * .1f)
      sun.aimAt(s.orbitX + cos(a) * s.orbitA, s.orbitY + sin(a) * s.orbitB, s)
      sun.advance(1f / 120f)
      assertTrue("l'ora torna indietro a $i: ${sun.turned} < $lastTurned", sun.turned >= lastTurned - 1e-3f)
      assertTrue("la goccia salta a $i", hypot(sun.x(s) - lastX, sun.y(s) - lastY) < 16f)
      lastX = sun.x(s); lastY = sun.y(s); lastTurned = sun.turned
    }
    run(sun); assertEquals(6f, sun.hour, .1f); assertEquals(30f, sun.turned, .1f)
  }

  @Test fun `la tastiera e il lettore di schermo vanno per la strada corta`() {
    val sun = SunTrack(23f)
    assertEquals(2f, sun.seek(1f), 1e-3f); run(sun); assertEquals(1f, sun.hour, 1e-2f); assertEquals(25f, sun.turned, 1e-2f)
    assertEquals(3f, sun.seek(22f), 1e-3f); run(sun); assertEquals(22f, sun.hour, 1e-2f)
  }

  @Test fun `preso in volo parte da dove si vede e finisce sulla pista senza salti`() {
    val s = stage(360, 780).sand; val sun = SunTrack(7.5f)
    sun.take(120f, -60f)
    assertEquals(120f, sun.offsetX, 0f); assertEquals(-60f, sun.offsetY, 0f)
    var last = hypot(sun.offsetX, sun.offsetY)
    repeat(120) { sun.advance(1f / 120f); val now = hypot(sun.offsetX, sun.offsetY); assertTrue("salto di ${abs(last - now)}", abs(last - now) < 14f); last = now }
    assertTrue(sun.resting); assertEquals(0f, sun.offsetX, 0f); assertEquals(0f, sun.offsetY, 0f)
  }

  @Test fun `l'ora passata si dice una volta per ora`() {
    val sun = SunTrack(7.5f)
    var n = 0
    sun.turnBy(3f)
    repeat(240) { sun.advance(1f / 120f); if (sun.crossedHour()) n++ }
    assertEquals(3, n)
  }

  @Test fun `il sole sta tutto nella finestra, sotto la barra di stato e, col testo normale, sopra la frase`() {
    val wrong = ArrayList<String>()
    for ((name, st) in windows.filter { it.first != "mezzo telefono" }) {
      val s = st.sand; val r = s.sunRadius * 1.08f
      var h = 0f
      while (h < 24f) {
        val a = SunTrack.angleOf(h); val x = s.orbitX + cos(a) * s.orbitA; val y = s.orbitY + sin(a) * s.orbitB
        val outside = x - r < 0f || x + r > s.width || y - r < 24f || y + r > s.height - 20f
        // La frase sta in basso a sinistra: sdraiati non arriva sotto la pista; col testo al 200% si sfiorano (vedi le richieste).
        val overPhrase = !st.landscape && !st.largeText && y + r > st.phraseY - st.phraseSize * 2f
        if (outside || overPhrase) { wrong += "$name alle $h: ($x, $y) r $r"; break }
        h += .25f
      }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `si tocca la goccia o la pista, non il resto dello schermo`() {
    val st = stage(360, 780); val s = st.sand
    val drop = Offset(s.orbitX - s.orbitA, s.orbitY)
    assertTrue("sulla goccia", SunScene.onSun(drop + Offset(50f, 0f), drop, st))
    assertTrue("sulla pista, dall'altra parte", SunScene.onSun(Offset(s.orbitX + s.orbitA - 20f, s.orbitY), drop, st))
    assertFalse("al centro, sulle cifre", SunScene.onSun(Offset(s.orbitX, s.orbitY), drop, st))
    assertFalse("sulla frase", SunScene.onSun(Offset(s.orbitX, s.height - 90f), drop, st))
    assertFalse("in alto", SunScene.onSun(Offset(s.orbitX, 30f), drop, st))
  }

  // --- passo 3

  @Test fun `la targa parte al sole e va all'ombra senza toccare il guscio, in ogni finestra`() {
    val wrong = ArrayList<String>()
    for ((name, st) in windows) {
      val scene = ShadeScene()
      val home = scene.pose(st).pieces.single(); val shade = scene.posed(st, shaded = true).pieces.single()
      for ((side, piece) in listOf("al sole" to home, "all'ombra" to shade)) {
        val f = piece.frame
        if (f.left < 0f || f.top < 0f || f.right > st.size.width || f.bottom > st.size.height) wrong += "$name $side: fuori dallo schermo $f"
        for (busy in st.taken(Step.Shade)) if (Stage.distance(piece, busy) < 0f) wrong += "$name $side: $f tocca ${busy.frame}"
      }
      // La misura e' la stessa dalle due parti: non cambia sotto il dito.
      if (abs(home.frame.width - shade.frame.width) > .5f) wrong += "$name: larga ${home.frame.width} al sole e ${shade.frame.width} all'ombra"
      // Dove c'e' spazio sta tutta da un lato, e li' e' quella del disegno.
      if (name == "telefono" || name == "tablet sdraiato" || name == "tablet in piedi") {
        if (whollyOneSide(st, home.frame.center) != false) wrong += "$name: non parte tutta al sole, ${home.frame}"
        if (whollyOneSide(st, shade.frame.center) != true) wrong += "$name: non va tutta all'ombra, ${shade.frame}"
        assertEquals(name, st.px(ShadeScene.plate(st).first), home.frame.width, .5f)
      }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `la duna e' la stessa della sabbia`() {
    val st = stage(360, 780); val d = st.sand.dune
    for (x in listOf(0f, 90f, 180f, 360f)) assertEquals(d[0] + d[1] * sin(x * d[2] + d[3]), ShadeScene.boundary(st, x), 1e-4f)
    // Il confine non passa mai per la targa di casa.
    val top = st.sand.dune[0] - st.sand.dune[1]; val (_, h) = ShadeScene.plate(st)
    assertTrue(st.size.height * .255f + h / 2f < min(top, st.sand.dune[0]))
  }
}
