package dev.antigravity.fluidglass.contract

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize

// La parte dei contratti che serve alla sabbia, copiata dal piano (4.3). Questo file e' del banco: quello vero lo scrive OP1.

enum class Chapter { Light, Matter, World, Engine }

/** I passi. [key] serve a prove, Regia e ripresa: non cambia mai. */
enum class Step(val key: String, val chapter: Chapter) {
  Drop("drop", Chapter.Light), Sun("sun", Chapter.Light), Shade("shade", Chapter.Light),
  Split("split", Chapter.Matter), Draw("draw", Chapter.Matter), Throw("throw", Chapter.Matter),
  Place("place", Chapter.World), Collect("collect", Chapter.World),
  Engine("engine", Chapter.Engine),
}

/** Quello che la sabbia deve sapere a ogni fotogramma. Si legge solo in fase di disegno. */
@Stable
interface WorldInput {
  val stones: List<Stone>                   // i vetri, uno per pezzo: i solchi ci girano attorno
  val hour: Float                           // 0..24: colore e luce dei passi 2 e 8, e del luogo
  val light: Offset?                        // da dove viene la luce, se viene dalla goccia (passo 2)
  val ripples: List<Ripple>                 // al massimo sei
  val trace: ImageBitmap?                   // il solco disegnato nel passo 5
  val place: PlaceFrame?                    // il luogo dentro una goccia, in una scheda o a tutto schermo
  val scroll: Float                         // pixel: di quanto e' scorsa la fine. La sabbia della fine sale con lei
}

/** Il fronte: il colore nuovo che si allarga da dove si e' toccato. */
@Immutable
data class Front(val center: Offset, val progress: Float)

/** La sabbia. Con [front] nullo si disegna solo [to]. */
interface World {
  suspend fun prepare(step: Step, size: IntSize)
  fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput)
  fun report(): String? = null
}

// --- Misure in pixel della finestra, gia' scorse: chi scorre sposta i vetri, la sabbia si sposta da se'.

/** Un vetro posato sulla sabbia. [bridges] e' il raccordo con ogni vetro prima di lui nella lista, [presence] va da 0 (non c'e') a 1. */
@Immutable
data class Stone(val center: Offset, val size: Size, val corner: Float, val bridges: List<Float> = emptyList(), val presence: Float = 1f)

/** Un'onda: dove e' nata, da quanti secondi, quanto e' forte (0..1). Dopo 2,6 secondi non si vede piu'. */
@Immutable
data class Ripple(val center: Offset, val age: Float, val strength: Float)

/** I luoghi in vista: tre nel passo 7, uno nel passo 8 e nella fine. */
@Immutable
data class PlaceFrame(val views: List<PlaceView>)

/** Un luogo ([place]: `duna`, `cratere`, `costa`) in un riquadro arrotondato, che puo' essere piu' grande della finestra. */
@Immutable
data class PlaceView(
  val place: String, val hour: Float, val bounds: Rect, val corner: Float,
  val alpha: Float = 1f, val zoom: Float = 1f, val veil: PlaceVeil? = null,
)

/** Il velo del colore dell'ombra, solo dove passano le scritte: altezza in alto e in basso, e quanto copre. */
@Immutable
data class PlaceVeil(val top: Float, val topAlpha: Float, val bottom: Float, val bottomAlpha: Float)
