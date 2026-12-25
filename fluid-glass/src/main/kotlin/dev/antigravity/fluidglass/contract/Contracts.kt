package dev.antigravity.fluidglass.contract

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize

// Fluid Glass 4.0 · Le cose che i pacchetti condividono (piano, 4.3): i passi e la sabbia. Il vetro-guida sta in Guide.kt, un
// passo in Scene.kt, le misure in Stage.kt. Li cambia solo Opus, con un commit su `fg4/base`.
//
// TUTTE le misure sono pixel della finestra. Vetro e sabbia leggono le stesse posizioni nello stesso fotogramma.

enum class Chapter { Light, Matter, World, Engine }

/** I passi. [key] serve a prove, Regia e ripresa: non cambia mai. */
enum class Step(val key: String, val chapter: Chapter) {
  Drop("drop", Chapter.Light), Sun("sun", Chapter.Light), Shade("shade", Chapter.Light),
  Split("split", Chapter.Matter), Draw("draw", Chapter.Matter), Throw("throw", Chapter.Matter),
  Place("place", Chapter.World), Collect("collect", Chapter.World),
  Engine("engine", Chapter.Engine);

  /** Il numero che si legge, da 1 a [Count]. La fine non ne ha. */
  val number: Int get() = ordinal + 1
  val before: Step? get() = entries.getOrNull(ordinal - 1)
  val after: Step? get() = entries.getOrNull(ordinal + 1)

  companion object {
    /** Quanti passi si contano: la fine e' fuori dal conto. */
    const val Count = 8
    fun of(key: String?): Step? = entries.firstOrNull { it.key == key }
  }
}

// --- la sabbia

/** Quello che la sabbia deve sapere a ogni fotogramma. Si legge solo in fase di disegno. */
@Stable
interface WorldInput {
  val stones: List<Stone>                   // i vetri, uno per pezzo: i solchi ci girano attorno
  val hour: Float                           // 0..24: colore e luce dei passi 2 e 8
  val light: Offset?                        // da dove viene la luce, se viene dalla goccia (passo 2)
  val ripples: List<Ripple>                 // al massimo sei
  val trace: ImageBitmap?                   // il solco disegnato nel passo 5
  val place: PlaceFrame?                    // il luogo dentro una goccia, in una scheda o a tutto schermo
  val scroll: Float                         // pixel: di quanto e' scorsa la fine. La sabbia della fine sale con lei
}

/** Un vetro posato sulla sabbia. [bridges] e' il raccordo con ogni vetro prima di lui nella lista, lo stesso del vetro; [presence] va da 0 (non c'e') a 1. */
@Immutable
data class Stone(val center: Offset, val size: Size, val corner: Float, val bridges: List<Float> = emptyList(), val presence: Float = 1f) {
  /** Il piu' largo dei suoi raccordi: zero se non si tiene a nessuno di quelli prima di lui. */
  val blend: Float get() = bridges.maxOrNull() ?: 0f
}

/** Un'onda: dove e' nata, da quanti secondi, quanto e' forte (0..1). Dopo 2,6 secondi non si vede piu'. */
@Immutable
data class Ripple(val center: Offset, val age: Float, val strength: Float)

/** I luoghi in vista: tre nel passo 7, uno nel passo 8 e nella fine. */
@Immutable
data class PlaceFrame(val views: List<PlaceView>)

/** Un luogo ([PlaceKeys]) in un riquadro arrotondato, che puo' essere piu' grande della finestra. */
@Immutable
data class PlaceView(
  val place: String, val hour: Float, val bounds: Rect, val corner: Float,
  val alpha: Float = 1f, val zoom: Float = 1f, val veil: PlaceVeil? = null,
)

/** Il velo del colore dell'ombra, solo dove passano le scritte: altezza in alto e in basso, e quanto copre. */
@Immutable
data class PlaceVeil(val top: Float, val topAlpha: Float, val bottom: Float, val bottomAlpha: Float)

/** I tre luoghi, nell'ordine del passo 7. Le chiavi sono quelle della sabbia, della Regia e della ripresa. */
val PlaceKeys: List<String> = listOf("duna", "cratere", "costa")

/** Il fronte: il colore nuovo che si allarga da dove si e' toccato. */
@Immutable
data class Front(val center: Offset, val progress: Float)

/** La sabbia. Con [Front] nullo si disegna solo `to`. */
interface World {
  suspend fun prepare(step: Step, size: IntSize)
  fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput)
  /** Che cosa ha disegnato dall'ultima domanda, per il registro delle misure; nullo se niente. */
  fun report(): String? = null
}

/**
 * [WorldInput] dalla parte di chi scrive un passo. Quello che non c'e' qui lo riempie il guscio: i vetri e la luce vengono dal
 * vetro-guida, le onde invecchiano da sole, e a passaggio finito cio' che era del passo lasciato si toglie.
 */
@Stable
interface MutableWorldInput : WorldInput {
  override var hour: Float
  /** Di serie la luce e' il centro del primo pezzo di vetro. Si scrive solo per spostarla da li'; nullo la rimette a posto. */
  override var light: Offset?
  /** Il solco. Dopo aver aggiunto un tratto alla **stessa** immagine la si riassegna: e' cosi' che la sabbia si ridisegna. */
  override var trace: ImageBitmap?
  /**
   * Di quanto e' scorsa la fine, in pixel. Sposta insieme la sabbia della fine **e il vetro-guida**, nello stesso fotogramma:
   * la posa della fine si scrive come se non si scorresse. Va scritto da chi riceve lo scorrimento (`rememberScrollableState`),
   * non da un effetto che osserva uno stato: arriverebbe un fotogramma dopo. Alla partenza torna a zero da solo.
   */
  override var scroll: Float
  /** I luoghi in vista: [source] si chiama in fase di disegno, cosi' il luogo segue il pezzo di vetro senza ritardo. */
  fun showPlaces(source: (() -> PlaceFrame?)?)
  /** Un'onda. Al massimo sei: la piu' vecchia lascia il posto. Col movimento ridotto non fa niente. */
  fun ripple(center: Offset, strength: Float = 1f)
}
