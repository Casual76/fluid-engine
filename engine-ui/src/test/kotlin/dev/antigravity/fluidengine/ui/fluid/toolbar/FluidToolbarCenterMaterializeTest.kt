package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPlaneDriver
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassContentLook
import dev.antigravity.fluidengine.ui.fluid.GlassPieceArrival
import dev.antigravity.fluidengine.ui.fluid.fluidGlassArrivalOf
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentDone
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentFor
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentLook
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.glass.field.GlassMaterializeChannels
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneChange
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneJourney
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneMotion
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePieceFrame
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePiece
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneState
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneTransition
import dev.antigravity.fluidengine.ui.glass.field.glassMaterializeChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M3 · la **comparsa dal centro** dei vetri delle barre (diagnosi `sessioni/movimento/tasti-pop`, scelte di Alessio del
 * 28/11). Sul piano, senza Compose: un gruppo di tre tasti (132 × 44 dp a 2×) che compare o se ne va **da solo**, come lo
 * dichiara la barra (`centerMaterialize`), contro la lente del «play» di Apple che resta a chi la chiede e al tasto
 * toccato.
 */
class FluidToolbarCenterMaterializeTest {
  private val canvas = Rect(0f, 0f, 800f, 200f)
  private val rest = Rect(500f, 60f, 764f, 148f)

  private fun group(center: Boolean = true, key: String = "azioni") = GlassPlanePiece(
    key, rest, FluidCornerRadii.all(44f), id = key, transition = GlassPlaneTransition.MaterializeWhenAlone,
    centerMaterialize = center,
  )

  private fun state(vararg pieces: GlassPlanePiece) = GlassPlaneState(pieces.toList(), 16f, canvas)

  private fun contour(frame: GlassPlanePieceFrame): Float =
    glassMaterializeChannels(frame.materialize, GlassMaterializeChannels(), soft = frame.piece.centerMaterialize).contour

  private fun frames(journey: GlassPlaneJourney, untilMs: Int = 600, stepMs: Int = 8) =
    (0..untilMs step stepMs).map { t -> t to journey.frame(t.toDouble()).pieces.single() }

  @Test fun `chi sparisce da solo va leggermente verso il centro e non esce mai dalla sua sagoma`() {
    val run = frames(GlassPlaneJourney(state(group()), state()))
    assertEquals(GlassPlaneChange.Dematerialize, run.first().second.change)
    for ((t, f) in run) {
      assertTrue("a $t ms dentro la sagoma: ${f.bounds}", f.bounds.left >= rest.left - 0.01f && f.bounds.right <= rest.right + 0.01f &&
        f.bounds.top >= rest.top - 0.01f && f.bounds.bottom <= rest.bottom + 0.01f)
      assertEquals("centrato a $t ms", rest.center.x, f.bounds.center.x, 0.01f)
    }
    run.zipWithNext().forEach { (a, b) -> assertTrue("si stringe sempre: ${a.first} → ${b.first}", b.second.bounds.width <= a.second.bounds.width + 0.01f) }
    val end = run.last().second.bounds.width / rest.width
    assertEquals("«leggermente»: alla fine ${FluidMotion.PlaneCenterDisappearScale}", FluidMotion.PlaneCenterDisappearScale, end, 0.01f)
  }

  @Test fun `nessuna bolla vuota, vetro luce e ombra si spengono insieme in circa 300 ms`() {
    val run = frames(GlassPlaneJourney(state(group()), state()), stepMs = 16)
    val at300 = run.first { it.first >= 300 }.second
    assertTrue("a 300 ms il contorno è quasi spento: ${contour(at300)}", contour(at300) < 0.05f)
    val at150 = run.first { it.first >= 150 }.second
    assertTrue("a 150 ms il vetro sta già andando via: ${contour(at150)}", contour(at150) < 0.8f)
    run.zipWithNext().forEach { (a, b) ->
      assertTrue("nessun salto: ${a.first} → ${b.first} ms, ${contour(a.second)} → ${contour(b.second)}",
        contour(a.second) - contour(b.second) <= 0.25f)
    }
    // Contorno e lente sono uno: la comparsa morbida, senza il contorno pieno che resta da solo.
    for ((t, f) in run) {
      val c = glassMaterializeChannels(f.materialize, GlassMaterializeChannels(), soft = true)
      assertEquals("a $t ms la lente è il contorno", c.contour, c.lens, 0f)
    }
  }

  @Test fun `chi compare da solo cresce dal suo centro da circa 0,6 senza rimbalzo`() {
    val run = frames(GlassPlaneJourney(state(), state(group())))
    assertEquals(GlassPlaneChange.Materialize, run.first().second.change)
    val firstVisible = run.first { contour(it.second) > 0.05f }.second
    assertTrue("al primo fotogramma visibile ≤ 0,7: ${firstVisible.bounds.width / rest.width}",
      firstVisible.bounds.width <= rest.width * 0.7f)
    assertEquals("parte da ${FluidMotion.PlaneCenterAppearScale}", FluidMotion.PlaneCenterAppearScale,
      run.first().second.bounds.width / rest.width, 0.01f)
    for ((t, f) in run) {
      assertTrue("mai oltre il riposo a $t ms: ${f.bounds}", f.bounds.width <= rest.width + 0.01f && f.bounds.height <= rest.height + 0.01f)
      assertEquals("centrato a $t ms", rest.center.x, f.bounds.center.x, 0.01f)
    }
    run.zipWithNext().forEach { (a, b) -> assertTrue("cresce sempre", b.second.bounds.width >= a.second.bounds.width - 0.01f) }
    val at300 = run.first { it.first >= 300 }.second
    assertTrue("a ~300 ms è alla sua misura: ${at300.bounds.width / rest.width}", at300.bounds.width >= rest.width * 0.985f)
    assertTrue("e il vetro è pieno: ${contour(at300)}", contour(at300) >= 0.99f)
  }

  @Test fun `le icone arrivano sfocate alla loro misura quando il vetro e' a meta', mai due volte piu' grandi`() {
    val journey = GlassPlaneJourney(state(), state(group()))
    val arrival = fluidGlassArrivalOf(GlassPlaneChange.Materialize, soft = false, center = true)
    assertEquals(GlassPieceArrival.Center, arrival)
    val content = glassPieceContentFor(arrival, now = null, departed = false)
    var shown = false
    for (t in 0..600 step 8) {
      val f = journey.frame(t.toDouble()).pieces.single()
      val look = glassPieceContentLook(content, f.phase)
      assertEquals("alla loro misura a $t ms", 1f, look.scale, 0f)
      if (look.alpha > 0f && !shown) {
        shown = true
        assertTrue("le icone entrano quando il vetro è almeno a metà: ${contour(f)} a $t ms", contour(f) >= 0.5f)
        assertTrue("ed entrano sfocate: ${look.blur}", look.blur > 0f)
      }
    }
    assertTrue("le icone entrano", shown)
    val settled = journey.frame(400.0).pieces.single()
    assertTrue("a 400 ms il contenuto è fermo", glassPieceContentDone(content, settled.phase))
  }

  @Test fun `il contenuto di chi sparisce da solo si sfoca ed esce nei primi 200 ms, stringendosi appena`() {
    val journey = GlassPlaneJourney(state(group()), state())
    val content = glassPieceContentFor(fluidGlassArrivalOf(GlassPlaneChange.Dematerialize, center = true),
      GlassContentLook.Sharp, departed = true)
    for (t in 0..600 step 8) {
      val look = glassPieceContentLook(content, journey.frame(t.toDouble()).pieces.single().phase)
      assertTrue("mai più grande, appena più piccolo: ${look.scale} a $t ms", look.scale <= 1f && look.scale >= 0.88f)
      if (t >= 210) assertEquals("via a $t ms", 0f, look.alpha, 0f)
    }
  }

  /**
   * La tavola fase per fase del rapporto (non è una prova): ogni 33 ms, la misura del vetro (in frazione del riposo), il
   * contorno, la lente, e l'opacità, la scala e la sfocatura (σ in frazione del massimo di R7) del contenuto, per la
   * comparsa e la scomparsa dal centro (M3) e per la lente di R4 B3 (prima di M3, e il «play» del tasto toccato).
   */
  @Test fun `tavola delle fasi`() {
    val out = java.io.File("build/reports/m3").apply { mkdirs() }
    val text = StringBuilder("caso,ms,misura,contorno,lente,alfa,scala,sfocatura\n")
    fun table(name: String, journey: GlassPlaneJourney, arrival: GlassPieceArrival, departed: Boolean) {
      val content = glassPieceContentFor(arrival, if (departed) GlassContentLook.Sharp else null, departed)
      for (t in 0..500 step 33) {
        val f = journey.frame(t.toDouble()).pieces.single()
        val c = glassMaterializeChannels(f.materialize, GlassMaterializeChannels(), soft = f.piece.centerMaterialize)
        val look = glassPieceContentLook(content, f.phase, peakBlur = 1f)
        text.append("$name,$t,${"%.3f".format(java.util.Locale.ROOT, f.bounds.width / rest.width)}," +
          "${"%.2f".format(java.util.Locale.ROOT, c.contour)},${"%.2f".format(java.util.Locale.ROOT, c.lens)}," +
          "${"%.2f".format(java.util.Locale.ROOT, look.alpha)},${"%.3f".format(java.util.Locale.ROOT, look.scale)}," +
          "${"%.2f".format(java.util.Locale.ROOT, look.blur)}\n")
      }
    }
    table("centro-compare", GlassPlaneJourney(state(), state(group())), GlassPieceArrival.Center, false)
    table("centro-sparisce", GlassPlaneJourney(state(group()), state()), GlassPieceArrival.Center, true)
    table("lente-compare", GlassPlaneJourney(state(), state(group(center = false))), GlassPieceArrival.ThroughLens, false)
    table("lente-sparisce", GlassPlaneJourney(state(group(center = false)), state()), GlassPieceArrival.ThroughLens, true)
    java.io.File(out, "fasi.csv").writeText(text.toString())
  }

  @Test fun `il play di Apple resta a chi lo chiede e al tasto toccato`() {
    val run = frames(GlassPlaneJourney(state(group(center = false)), state()))
    val widest = run.maxOf { it.second.bounds.width } / rest.width
    assertEquals("la lente di R4 B3 esce allargandosi", FluidMotion.PlaneAppearScale, widest, 0.01f)
    // Il tasto toccato: il conducente lo fa uscire con la lente anche se la barra chiede la comparsa dal centro.
    val driver = FluidGlassPlaneDriver()
    driver.step(0L, state(group()), GlassPlaneMotion())
    driver.step(16_666_667L, state(), GlassPlaneMotion(), pressed = { it == "azioni" })
    val touched = driver.journey!!
    val touchedWidest = (0..600 step 8).maxOf { touched.frame(it.toDouble()).pieces.single().bounds.width } / rest.width
    assertEquals("toccato: come il play", FluidMotion.PlaneAppearScale, touchedWidest, 0.01f)
    val alone = FluidGlassPlaneDriver()
    alone.step(0L, state(group()), GlassPlaneMotion())
    alone.step(16_666_667L, state(), GlassPlaneMotion())
    val aloneWidest = (0..600 step 8).maxOf { alone.journey!!.frame(it.toDouble()).pieces.single().bounds.width } / rest.width
    assertEquals("da solo: mai più largo", 1f, aloneWidest, 0.001f)
  }
}
