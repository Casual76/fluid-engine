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
 * M3 · le tracce del banco per le tavole dei tasti che compaiono e spariscono (diagnosi `sessioni/movimento/tasti-pop`).
 * Il vetro in viaggio non si disegna in Robolectric (il corpo del campo non compila: «program is too large»): le tavole
 * vengono da qui, dal piano e dal contenuto di produzione ([F38aTraces], gli stessi `startContents` e `driveContents`
 * del contenitore), renderizzate da `glassmotion.py`.
 *
 * Due vetri come nella barra di «Zoom»: l'indietro (44 dp) a sinistra e il gruppo di tre (132 dp, col simbolo di mezzo, la
 * cartella) a destra. **Prima** è il vetro di R8 (la lente del «play», `centerMaterialize` falso), **dopo** è quello delle
 * barre di M3. Si scrivono con `GLASS_TRACE_DIR` in `traces/m3/<nome>`.
 */
class M3BarTraceTest {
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

  private fun scenes(): List<F38aTraces.Scene> {
    val out = ArrayList<F38aTraces.Scene>()
    for (center in listOf(false, true)) for (dark in listOf(false, true)) {
      val tag = (if (center) "dopo" else "prima") + "-" + (if (dark) "scuro" else "chiaro")
      val back = piece("indietro", 16f, 44f, center)
      val group = piece("azioni", 252f, 132f, center)
      fun scene(name: String, note: String, from: GlassPlaneState, to: GlassPlaneState) = F38aTraces.Scene(
        "$name-$tag", note, widthDp, heightDp, dark, from, listOf(F38aTraces.Step(0.0, to)), labels,
        lastFrame = 66, phase = "m3", background = if (dark) darkDunes else linkedMapOf(
          "kind" to "synthetic", "palette" to listOf("#4A2E17", "#8C6239", "#C49A6C", "#E6CBA2", "#6E4A2A"),
          "scaleDp" to 110, "detail" to 0.35,
        ),
      )
      out += scene("gruppo-sparisce", "il gruppo di tre se ne va da solo (si apre una card)", state(back, group), state(back))
      out += scene("gruppo-compare", "il gruppo di tre torna da solo (si chiude la card)", state(back), state(back, group))
      out += scene("indietro-compare", "l'indietro compare da solo (push)", state(group), state(back, group))
      out += scene("indietro-sparisce", "l'indietro se ne va da solo (pop col dito)", state(back, group), state(group))
    }
    return out
  }

  @Test fun `esporta le tracce prima e dopo M3`() {
    val all = scenes().map { F38aTraces.build(it) }
    assertTrue(all.all { trace -> trace.frames.all { it.elements.isNotEmpty() } })
    for (trace in all) GlassTraceOutput.writeIfRequested(trace)
  }
}
