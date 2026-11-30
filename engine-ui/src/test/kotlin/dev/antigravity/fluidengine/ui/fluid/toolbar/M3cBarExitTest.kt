package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassAdaptiveState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassMaterializeChannels
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneJourney
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePiece
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePieceFrame
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneState
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneTransition
import dev.antigravity.fluidengine.ui.glass.field.glassMaterializeChannels
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M3c · i tasti delle barre che escono senza il salto del vetro (29/11, Alessio sul Tab S9 con la R10 di prova: «ci sta
 * ancora un pop da vetro sì a vetro no estremamente visibile»; le riprese a 60 fps in `sessioni/movimento/m3c/tablet`).
 *
 * Due difetti, due prove, fotogramma per fotogramma a 8 ms (120 Hz), come le tavole del tablet:
 * 1. **chi se ne va da solo** (il gruppo di tre quando si apre una card, l'indietro col back di sistema o col dito, i tasti
 *    in più delle barre di sempre): la sagoma si fermava a ~0,88 mentre il vetro era ancora pieno a metà, e quando nello
 *    zoom la pagina passava sotto la barra (~145 ms) il vetro spariva in uno o due fotogrammi. Qui sul piano di produzione,
 *    senza Compose: la sagoma (scala), la luce (il contorno: filo e riflesso) e il corpo (lente, velo, ombra) scendono
 *    insieme e finiscono insieme, e a 144 ms il vetro è già quasi spento;
 * 2. **al buio, il corpo del vetro che cambia di colpo** quando il gruppo della barra passa a cavallo di un confine (il
 *    fondale che cambia all'inizio e alla fine dello zoom): il soffitto del velo dei grandi (F7.33c) arrivava in un
 *    fotogramma, −31 livelli sul tablet. Qui sullo stato adattivo e sulla ricetta di produzione: la luce del corpo, piatto,
 *    sopra lo sfondo letto.
 */
class M3cBarExitTest {
  private val canvas = Rect(0f, 0f, 800f, 200f)

  // Il gruppo di tre (132 × 44 dp) e l'indietro (44 × 44 dp) a 2×, come nella barra di «Zoom».
  private val groupRest = Rect(500f, 60f, 764f, 148f)
  private val backRest = Rect(16f, 60f, 104f, 148f)

  private fun piece(key: String, rest: Rect) = GlassPlanePiece(
    key, rest, FluidCornerRadii.all(44f), id = key, transition = GlassPlaneTransition.MaterializeWhenAlone,
    centerMaterialize = true,
  )

  private fun state(vararg pieces: GlassPlanePiece) = GlassPlaneState(pieces.toList(), 16f, canvas)

  /** Un fotogramma dell'uscita: la scala della sagoma sul riposo, la luce (contorno) e il corpo (lente) del vetro. */
  private class Row(val t: Int, val scale: Float, val light: Float, val body: Float)

  private fun rows(rest: Rect, until: Int = 320, frame: (Int) -> GlassPlanePieceFrame?): List<Row> =
    (0..until step 8).mapNotNull { t ->
      val f = frame(t) ?: return@mapNotNull null
      // Chi se ne va dal centro ha i canali morbidi (M3): contorno, lente e ombra insieme.
      val c = glassMaterializeChannels(f.materialize, GlassMaterializeChannels(), soft = true)
      Row(t, f.bounds.width / rest.width, c.contour, c.lens)
    }

  private fun List<Row>.table(): String = joinToString("\n") {
    "t=%3d ms  scala %.3f  luce %.3f  corpo %.3f".format(Locale.ROOT, it.t, it.scale, it.light, it.body)
  }

  /** Scala, luce e corpo insieme, senza salti, quasi spenti a 144 ms, a zero alla fine, appena verso il centro. */
  private fun checkTogether(name: String, rows: List<Row>) {
    val table = rows.table()
    println("M3c · $name\n$table")
    val end = FluidMotion.PlaneCenterDisappearScale
    for (r in rows) {
      // Quanta strada ha fatto la sagoma verso il suo capo, e quanta il vetro verso lo zero.
      val shrink = (1f - r.scale) / (1f - end)
      val fade = 1f - r.light
      assertTrue(
        "$name, a ${r.t} ms la sagoma ha fatto %.2f della sua corsa e il vetro %.2f della sua: devono andare insieme\n%s"
          .format(Locale.ROOT, shrink, fade, table),
        abs(shrink - fade) <= 0.12f,
      )
    }
    rows.zipWithNext().forEach { (a, b) ->
      assertTrue("$name, nessun salto della luce fra ${a.t} e ${b.t} ms: ${a.light} → ${b.light}\n$table",
        a.light - b.light <= 0.08f)
      assertTrue("$name, nessun salto del corpo fra ${a.t} e ${b.t} ms: ${a.body} → ${b.body}\n$table",
        a.body - b.body <= 0.08f)
      assertTrue("$name, si stringe sempre: ${a.scale} → ${b.scale}", b.scale <= a.scale + 1e-4f)
    }
    // Nello zoom di «Duna» la pagina passa sotto la barra ~145 ms dopo l'inizio dell'uscita (Tab S9, chiaro e scuro).
    val atPage = rows.first { it.t >= 144 }
    assertTrue("$name, a ${atPage.t} ms il vetro è già quasi spento: luce ${atPage.light}\n$table", atPage.light <= 0.25f)
    assertTrue("$name, il vetro arriva a zero: ${rows.last { it.t <= 280 }.light}\n$table",
      rows.last { it.t <= 280 }.light <= 0.01f)
    assertEquals("$name, arriva al capo (PlaneCenterDisappearScale)\n$table", end, rows.last().scale, 0.01f)
  }

  @Test fun `il gruppo che se ne va da solo si stringe col suo vetro, quasi spento prima che passi la pagina`() {
    val back = piece("indietro", backRest)
    val journey = GlassPlaneJourney(state(back, piece("azioni", groupRest)), state(back))
    checkTogether("gruppo", rows(groupRest) { t -> journey.frame(t.toDouble()).pieces.find { it.piece.key == "azioni" } })
  }

  @Test fun `l'indietro che se ne va da solo fa lo stesso`() {
    val group = piece("azioni", groupRest)
    val journey = GlassPlaneJourney(state(piece("indietro", backRest), group), state(group))
    checkTogether("indietro", rows(backRest) { t -> journey.frame(t.toDouble()).pieces.find { it.piece.key == "indietro" } })
  }

  @Test fun `un'uscita che riparte a meta' non salta e si ferma allo stesso capo`() {
    // A 96 ms la barra cambia ancora (l'indietro si sposta): il viaggio riparte da dove sono i vetri.
    val group = piece("azioni", groupRest)
    val first = GlassPlaneJourney(state(piece("indietro", backRest), group), state(piece("indietro", backRest)))
    val second = first.retarget(96.0, state(piece("indietro", backRest.translate(40f, 0f))))
    val rows = rows(groupRest, until = 420) { t ->
      (if (t < 96) first.frame(t.toDouble()) else second.frame(t - 96.0)).pieces.find { it.piece.key == "azioni" }
    }
    val table = rows.table()
    println("M3c · uscita che riparte a 96 ms\n$table")
    rows.zipWithNext().forEach { (a, b) ->
      assertTrue("nessun salto della sagoma fra ${a.t} e ${b.t} ms: ${a.scale} → ${b.scale}\n$table", abs(a.scale - b.scale) <= 0.02f)
      assertTrue("nessun salto della luce fra ${a.t} e ${b.t} ms: ${a.light} → ${b.light}\n$table", a.light - b.light <= 0.08f)
      assertTrue("si stringe sempre: ${a.scale} → ${b.scale}\n$table", b.scale <= a.scale + 1e-4f)
    }
    assertEquals("si ferma allo stesso capo, non a quello di dove era a 96 ms\n$table",
      FluidMotion.PlaneCenterDisappearScale, rows.last().scale, 0.01f)
    assertTrue("e il vetro arriva a zero\n$table", rows.last().light <= 0.01f)
  }

  // ---- Al buio: il soffitto del velo del gruppo a cavallo di un confine ----

  private fun luma(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

  /** La luce del corpo, piatto (velo sopra lo sfondo), su 255: la misura del tablet («luce del corpo del tasto»). */
  private fun body(material: GlassAdaptiveMaterial, background: Float): Float {
    val recipe = glassRecipe(
      role = GlassRole.Interactive, widthDp = 132f, heightDp = 44f, darkSide = true,
      optics = GlassDefaults.buttonOptics(), adaptive = material,
    )
    val veil = recipe.veilColor
    return (luma(veil) * veil.alpha + background * (1f - veil.alpha)) * 255f
  }

  @Test fun `al buio il gruppo a cavallo di un confine prende il velo dei grandi senza scatto e senza lampi`() {
    // Il pezzo del gruppo che sta sopra il chiaro (F7.33c: «sopra il bianco è una pillola scura»), sul tema scuro: letto,
    // lato scuro (il gruppo a cavallo vince il tema). Sopra uno sfondo più scuro di ~0,5 il soffitto non serve e non c'è
    // niente da provare (la prima versione di questa prova, a 0,62: corpo 92,6 con e senza soffitto).
    val background = 1f
    val target = GlassAdaptiveTarget(
      dark = true, luminance = background, smoothedLuminance = background, texture = 0f,
      color = Color(background, background, background), measured = true,
    )
    val stats = GlassBackdropStats(background, 0f, 0f, background, background, background, 1f)
    val state = GlassAdaptiveState()
    state.reset(darkSide = true, flipping = true, inking = true)
    val material = GlassAdaptiveMaterial()
    val clock = BroadcastFrameClock()
    val samples = ArrayList<Pair<Long, Float>>()
    runBlocking(clock) {
      val hold = launch { state.runHold() }
      val reading = launch { state.follow(target, stats, darkSide = true, continuous = false) }
      var t = 0L
      while (t <= 1_600L) {
        // A 200 ms il gruppo passa a cavallo (il fondale della barra cambia all'inizio dello zoom); da 600 a 624 ms una
        // lettura sola lo dice fuori (il lampo di due fotogrammi alla fine della chiusura di «Duna», Tab S9); da 800 ms
        // è fuori davvero.
        when (t) {
          200L -> state.groupHoldsSide = true
          600L -> state.groupHoldsSide = false
          624L -> state.groupHoldsSide = true
          800L -> state.groupHoldsSide = false
        }
        Snapshot.sendApplyNotifications()
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        samples += t to body(state.fill(material), background)
        t += 8L
      }
      hold.cancel()
      reading.cancel()
    }
    // Ogni fotogramma, per la tavola del rapporto.
    println("M3c · CORPO " + samples.joinToString(" ") { "%d:%.2f".format(Locale.ROOT, it.first, it.second) })
    val table = samples.filter { it.first % 32L == 0L || it.first in 192L..264L || it.first in 592L..656L || it.first in 792L..856L }
      .joinToString("\n") { "t=%4d ms  corpo %.1f".format(Locale.ROOT, it.first, it.second) }
    println("M3c · il corpo al buio: a cavallo da 200 ms, una lettura fuori a 600–624, fuori da 800\n$table")
    fun at(t: Long) = samples.first { it.first == t }.second
    val before = at(192L)
    val held = at(592L)
    // La prova ha senso solo se il soffitto cambia davvero il corpo (sul tablet: da 101 a 70).
    assertTrue("il soffitto scurisce il corpo: da $before a $held\n$table", before - held >= 10f)
    assertEquals("e alla fine torna quello di prima\n$table", before, samples.last().second, 0.5f)
    val worst = samples.zipWithNext { a, b -> abs(b.second - a.second) }.maxOrNull() ?: 0f
    // Al più un decimo del soffitto in 8 ms (la rampa dura ~300 ms); prima arrivava tutto in un fotogramma.
    val step = maxOf(1f, 0.1f * (before - held))
    assertTrue("al più %.1f livelli in un fotogramma da 8 ms (tetto %.1f): niente stacchi del corpo\n%s".format(Locale.ROOT, worst, step, table),
      worst <= step)
    // Il lampo: una lettura sola fuori non deve far schiarire il corpo.
    val blip = samples.filter { it.first in 600L..790L }.maxOf { abs(it.second - held) }
    assertTrue("una lettura sola fuori dal soffitto non fa lampi: il corpo si muove di %.1f livelli\n%s".format(Locale.ROOT, blip, table),
      blip <= 1f)
  }
}
