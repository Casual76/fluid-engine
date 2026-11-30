package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.GlassContentLook
import dev.antigravity.fluidengine.ui.fluid.fluidGlassArrivalOf
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentFor
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentLook
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.glass.field.GlassMaterializeChannels
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneChange
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneJourney
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePiece
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePieceFrame
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneState
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneTransition
import dev.antigravity.fluidengine.ui.glass.field.glassMaterializeChannels
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M3c2 · le risposte di Alessio alle due domande di M3c (29/11): chi se ne va da solo da una barra **si stringe fino a ~0,7**,
 * come l'entrata vista al contrario (non più 0,85), e **le icone escono insieme al vetro** (~150 ms), non coi tempi di sempre
 * di R7 (~200 ms).
 *
 * Sul piano e sul contenuto di produzione, fotogramma per fotogramma a 8 ms, come [M3cBarExitTest]. I numeri sono scritti qui
 * (0,7 e 150 ms) e non letti dalle costanti: sono la scelta da provare.
 */
class M3c2BarExitTest {
  private val canvas = Rect(0f, 0f, 800f, 200f)
  private val groupRest = Rect(500f, 60f, 764f, 148f)
  private val backRest = Rect(16f, 60f, 104f, 148f)

  /** La misura a cui arriva chi se ne va da solo (Alessio, M3c2). */
  private val end = 0.7f

  private fun piece(key: String, rest: Rect) = GlassPlanePiece(
    key, rest, FluidCornerRadii.all(44f), id = key, transition = GlassPlaneTransition.MaterializeWhenAlone,
    centerMaterialize = true,
  )

  private fun state(vararg pieces: GlassPlanePiece) = GlassPlaneState(pieces.toList(), 16f, canvas)

  private class Row(val t: Int, val scale: Float, val glass: Float, val icon: Float)

  private fun rows(rest: Rect, until: Int = 320, frame: (Int) -> GlassPlanePieceFrame?): List<Row> {
    // Il contenuto di chi se ne va dal centro: l'uscita della comparsa dal centro, da nitido.
    val content = glassPieceContentFor(fluidGlassArrivalOf(GlassPlaneChange.Dematerialize, center = true),
      GlassContentLook.Sharp, departed = true)
    return (0..until step 8).mapNotNull { t ->
      val f = frame(t) ?: return@mapNotNull null
      val c = glassMaterializeChannels(f.materialize, GlassMaterializeChannels(), soft = true)
      Row(t, f.bounds.width / rest.width, c.contour, glassPieceContentLook(content, f.phase).alpha)
    }
  }

  private fun List<Row>.table(): String = joinToString("\n") {
    "t=%3d ms  scala %.3f  vetro %.3f  icone %.3f".format(Locale.ROOT, it.t, it.scale, it.glass, it.icon)
  }

  private fun checkExit(name: String, rows: List<Row>) {
    val table = rows.table()
    println("M3c2 · $name\n$table")
    for (r in rows) {
      // La sagoma fa verso 0,7 la stessa parte della corsa che il vetro fa verso lo zero (M3c), fino in fondo.
      val shrink = (1f - r.scale) / (1f - end)
      assertTrue("$name, a ${r.t} ms la sagoma ha fatto %.2f della corsa verso 0,7 e il vetro %.2f della sua\n%s"
        .format(Locale.ROOT, shrink, 1f - r.glass, table), abs(shrink - (1f - r.glass)) <= 0.12f)
    }
    rows.zipWithNext().forEach { (a, b) ->
      assertTrue("$name, si stringe sempre e senza salti fra ${a.t} e ${b.t} ms: ${a.scale} → ${b.scale}\n$table",
        b.scale <= a.scale + 1e-4f && a.scale - b.scale <= 0.03f)
    }
    assertEquals("$name, alla fine ~0,7 della sua misura, come l'entrata al contrario\n$table", end, rows.last().scale, 0.01f)
    // Quando nello zoom la pagina passa sotto la barra (~145 ms) si vede già stringersi: almeno metà della corsa.
    val atPage = rows.first { it.t >= 144 }
    assertTrue("$name, a ${atPage.t} ms la sagoma è già sotto 0,82: ${atPage.scale}\n$table", atPage.scale <= 0.82f)
  }

  @Test fun `il gruppo che se ne va da solo si stringe fino a circa 0,7 col suo vetro`() {
    val back = piece("indietro", backRest)
    val journey = GlassPlaneJourney(state(back, piece("azioni", groupRest)), state(back))
    checkExit("gruppo", rows(groupRest) { t -> journey.frame(t.toDouble()).pieces.find { it.piece.key == "azioni" } })
  }

  @Test fun `l'indietro che se ne va da solo fa lo stesso`() {
    val group = piece("azioni", groupRest)
    val journey = GlassPlaneJourney(state(piece("indietro", backRest), group), state(group))
    checkExit("indietro", rows(backRest) { t -> journey.frame(t.toDouble()).pieces.find { it.piece.key == "indietro" } })
  }

  @Test fun `un'uscita interrotta a meta' finisce a 0,7 del riposo, senza salti`() {
    // A 96 ms la barra cambia ancora (l'indietro si sposta): il viaggio riparte da dove sono i vetri.
    val group = piece("azioni", groupRest)
    val first = GlassPlaneJourney(state(piece("indietro", backRest), group), state(piece("indietro", backRest)))
    val second = first.retarget(96.0, state(piece("indietro", backRest.translate(40f, 0f))))
    val rows = rows(groupRest, until = 420) { t ->
      (if (t < 96) first.frame(t.toDouble()) else second.frame(t - 96.0)).pieces.find { it.piece.key == "azioni" }
    }
    val table = rows.table()
    println("M3c2 · uscita interrotta a 96 ms\n$table")
    rows.zipWithNext().forEach { (a, b) ->
      assertTrue("nessun salto della sagoma fra ${a.t} e ${b.t} ms: ${a.scale} → ${b.scale}\n$table", abs(a.scale - b.scale) <= 0.03f)
      assertTrue("nessun salto del vetro fra ${a.t} e ${b.t} ms: ${a.glass} → ${b.glass}\n$table", a.glass - b.glass <= 0.08f)
    }
    assertEquals("finisce a 0,7 del riposo di partenza\n$table", end, rows.last().scale, 0.01f)
  }

  @Test fun `le icone escono insieme al vetro, via a circa 150 ms`() {
    val back = piece("indietro", backRest)
    val journey = GlassPlaneJourney(state(back, piece("azioni", groupRest)), state(back))
    val rows = rows(groupRest) { t -> journey.frame(t.toDouble()).pieces.find { it.piece.key == "azioni" } }
    val table = rows.table()
    println("M3c2 · le icone e il vetro\n$table")
    for (r in rows) {
      if (r.t >= 152) assertEquals("a ${r.t} ms le icone sono già via (~150 ms)\n$table", 0f, r.icon, 0f)
      // Mai un'icona che resta sopra un vetro già spento: al più un soffio più visibile del vetro.
      assertTrue("a ${r.t} ms icone ${r.icon} e vetro ${r.glass}: escono insieme\n$table", r.icon <= r.glass + 0.15f)
    }
    assertTrue("ma non prima del vetro: a 96 ms le icone si vedono ancora\n$table", rows.first { it.t == 96 }.icon > 0.2f)
  }
}
