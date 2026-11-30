package dev.antigravity.fluidengine.ui.glass.field.trace

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneFusionDp
import dev.antigravity.fluidengine.ui.glass.field.GlassPlanePiece
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneState
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneTransition
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M3c · le tracce del banco per le tavole delle uscite dei tasti della barra (`sessioni/movimento/m3c`). Come
 * [M3BarTraceTest]: il vetro in viaggio non si disegna in Robolectric, le tavole vengono dal piano e dal contenuto di
 * produzione ([F38aTraces]), renderizzate da `glassmotion.py`, a 120 fotogrammi al secondo.
 *
 * Le uscite della barra di «Zoom»: il gruppo di tre e l'indietro che se ne vanno da soli (la comparsa dal centro di M3), e
 * l'indietro toccato (la lente del «play»), in chiaro e in scuro. Girata sulla base dà il **prima**, con M3c il **dopo**.
 * Si scrivono con `GLASS_TRACE_DIR` in `<dir>/m3c/<nome>`.
 */
class M3cBarExitTraceTest {
  private val density = 3f
  private val widthDp = 400f
  private val heightDp = 120f

  private fun piece(id: String, x: Float, w: Float, center: Boolean) = GlassPlanePiece(
    key = id, id = id, bounds = Rect(x * density, 38f * density, (x + w) * density, 82f * density),
    radii = FluidCornerRadii.all(22f * density), transition = GlassPlaneTransition.MaterializeWhenAlone,
    centerMaterialize = center,
  )

  private fun state(vararg pieces: GlassPlanePiece) =
    GlassPlaneState(pieces.toList(), PhysicsPlaneFusionDp * density, Rect(0f, 0f, widthDp * density, heightDp * density))

  private val labels = mapOf<Any, F38aTraces.Label>(
    "indietro" to F38aTraces.Label(icon = "fluid:arrow_back_ios_new", sizeDp = 24f),
    "azioni" to F38aTraces.Label(icon = "fluid:folder", sizeDp = 26f),
  )

  private val darkDunes: Map<String, Any?> = linkedMapOf(
    "kind" to "synthetic", "palette" to listOf("#101114", "#23262D", "#3A3F4A", "#5A6170", "#1A1C21"),
    "scaleDp" to 110, "detail" to 0.35,
  )

  private val lightDunes: Map<String, Any?> = linkedMapOf(
    "kind" to "synthetic", "palette" to listOf("#4A2E17", "#8C6239", "#C49A6C", "#E6CBA2", "#6E4A2A"),
    "scaleDp" to 110, "detail" to 0.35,
  )

  private fun scenes(): List<F38aTraces.Scene> {
    val out = ArrayList<F38aTraces.Scene>()
    for (dark in listOf(false, true)) {
      val tag = if (dark) "scuro" else "chiaro"
      fun scene(name: String, note: String, from: GlassPlaneState, to: GlassPlaneState) = F38aTraces.Scene(
        "$name-$tag", note, widthDp, heightDp, dark, from, listOf(F38aTraces.Step(0.0, to)), labels,
        lastFrame = 48, phase = "m3c", background = if (dark) darkDunes else lightDunes,
      )
      val back = piece("indietro", 16f, 44f, center = true)
      val group = piece("azioni", 252f, 132f, center = true)
      out += scene("gruppo-esce", "il gruppo di tre se ne va da solo (si apre una card)", state(back, group), state(back))
      out += scene("indietro-esce", "l'indietro se ne va da solo (back di sistema, col dito)", state(back, group), state(group))
      // Il tasto toccato esce con la lente del «play» (M3): la stessa del vetro senza la comparsa dal centro.
      val touched = piece("indietro", 16f, 44f, center = false)
      out += scene("indietro-toccato", "l'indietro toccato esce come il «play»", state(touched, group), state(group))
    }
    return out
  }

  @Test fun `esporta le tracce delle uscite della barra`() {
    val all = scenes().map { F38aTraces.build(it) }
    assertTrue(all.all { trace -> trace.frames.all { it.elements.isNotEmpty() } })
    for (trace in all) GlassTraceOutput.writeIfRequested(trace)
  }
}
