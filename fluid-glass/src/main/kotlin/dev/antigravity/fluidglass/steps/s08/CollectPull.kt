package dev.antigravity.fluidglass.steps.s08

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.smooth
import dev.antigravity.fluidglass.places.openPlace
import kotlin.math.asin
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Dove sta il luogo nel passo 8: aperto, sotto il dito che lo tira giu', raccolto. Solo geometria; numeri della pagina. */
internal class CollectShape(private val stage: Stage) {
  val open: FluidForm.Slab = openPlace(stage).pieces.first()
  /** La goccia sotto il dito quando il luogo e' tutto raccolto. */
  private val held = 62f * stage.dropScale
  /** Quanta strada fa il dito perche' il luogo stia tutto nella goccia, in pixel. */
  val travel: Float = stage.px(stage.height * .42f)

  /** Raggio della goccia posata, in dp della sabbia. */
  val radius: Float
  /** La goccia posata. Su un telefono sdraiato sta a destra della frase; col testo grande si tiene sopra. Nelle finestre minuscole decide [Stage.fit]. */
  val small: FluidForm.Slab

  init {
    // Il guscio, nell'ordine: indietro, numero, frase, avanti.
    val low = stage.landscape && stage.height < 520f; val floor = stage.taken(Step.Collect)[2].frame.top / stage.unit - 8f
    val r = if (stage.landscape) stage.height * .27f else min(stage.width * .434f, stage.height * .235f)
    val fits = if (low) r else min(r, (floor - max(44f, stage.insets.top / stage.unit + 8f)) / 2f)
    val y = stage.height * if (low) .46f else if (stage.landscape) .375f else .415f
    small = stage.fit(Step.Collect, pose(stage.circle(stage.width * if (low) .64f else .5f, if (low) y else min(y, floor - fits), fits))).pieces.single()
    radius = small.frame.width / 2f / stage.unit
  }

  /** Il luogo tirato di [t] (0 aperto, 1 tutto nella goccia) col dito in [finger]. */
  fun pulled(t: Float, finger: Offset): FluidForm.Slab {
    val u = smooth(0f, 1f, t); val side = stage.px(2 * held); val f = open.frame
    val w = mix(f.width, side, u.pow(Narrowing)); val h = mix(f.height, side, u.pow(.70f)); val r = mix(open.cornerRadii.topLeft, side / 2f, min(1f, u * 1.2f))
    return slab(mix(f.center.x, finger.x, u * .9f), mix(f.center.y, finger.y, u), w, h, r)
  }

  /** Di quanto e' gia' tirato un luogo largo [width]: l'inverso di [pulled], per chi lo riprende mentre torna su. */
  fun pullOf(width: Float): Float {
    val share = ((open.frame.width - width) / (open.frame.width - stage.px(2 * held))).coerceIn(0f, 1f); val u = share.pow(1f / Narrowing)
    return (.5f - sin(asin(1f - 2f * u) / 3f)).coerceIn(0f, 1f)
  }

  /** Quanto il luogo si e' stretto: 0 aperto, 1 la goccia sotto il dito. Lo guarda la maniglia, che sparisce tirando. */
  fun shrunk(width: Float): Float = ((open.frame.width - width) / (open.frame.width - stage.px(2 * held))).coerceIn(0f, 1f)

  /** Vero finche' la frase in basso ha sotto il luogo, e non la sabbia. */
  fun coversWords(piece: FluidForm.Slab): Boolean {
    val f = piece.frame
    return f.bottom > stage.px(stage.phraseY - stage.phraseSize * .6f) && f.left <= stage.px(stage.margin + stage.phraseSize)
  }

  /** Il dito prende il luogo com'e' adesso, anche a meta' del ritorno. */
  fun grab(piece: FluidForm.Slab, finger: Offset) = Grip(this, piece, finger, pullOf(piece.frame.width))

  companion object {
    private const val Narrowing = .62f
    fun pose(piece: FluidForm.Slab) = GuidePose(listOf(piece), GuideMaterial.Place, blend = 0.dp)
    fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    fun slab(x: Float, y: Float, w: Float, h: Float, r: Float) =
      FluidForm.Slab(Rect(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f), FluidCornerRadii.all(min(r, min(w, h) / 2f)), 0f)
  }
}

/**
 * Un luogo in mano. La posizione viene dal dito, non dal tempo: a dito fermo non si muove niente. Quello che al momento della presa non
 * combacia (il luogo stava tornando su) si perde per strada, un po' a ogni pixel: la presa non da' mai uno scatto.
 */
internal class Grip(private val shape: CollectShape, piece: FluidForm.Slab, private val from: Offset, private val start: Float) {
  private val off: FloatArray
  private var walked = 0f
  private var last = from
  /** Quanto e' tirato: 1 e' tutto nella goccia. */
  var pull = start; private set

  init {
    val there = shape.pulled(start, from)
    off = floatArrayOf(piece.frame.center.x - there.frame.center.x, piece.frame.center.y - there.frame.center.y, piece.frame.width - there.frame.width, piece.frame.height - there.frame.height, piece.cornerRadii.topLeft - there.cornerRadii.topLeft)
  }

  fun moveTo(finger: Offset): FluidForm.Slab {
    walked += (finger - last).getDistance(); last = finger
    pull = (start + (finger.y - from.y) / shape.travel).coerceIn(0f, 1.15f)
    val s = shape.pulled(pull, finger); val k = exp(-walked / (shape.travel * .16f))
    return CollectShape.slab(s.frame.center.x + off[0] * k, s.frame.center.y + off[1] * k, s.frame.width + off[2] * k, s.frame.height + off[3] * k, s.cornerRadii.topLeft + off[4] * k)
  }
}

/** A che velocita' vanno centro e misure mentre il dito li muove, in pixel al secondo: al rilascio le molle ripartono da li'. */
internal class SlabSpeed {
  private var before: FluidForm.Slab? = null
  private var at = 0L
  var center = Offset.Zero; private set
  var size = Offset.Zero; private set

  fun seen(piece: FluidForm.Slab, millis: Long) {
    val b = before; val dt = (millis - at) / 1000f
    if (b != null) {
      if (dt <= 0f) return
      center = (center + (piece.frame.center - b.frame.center) / dt) / 2f
      size = (size + Offset(piece.frame.width - b.frame.width, piece.frame.height - b.frame.height) / dt) / 2f
    }
    before = piece; at = millis
  }

  /** Il dito si e' alzato a [millis]: se era fermo da un po', non c'e' slancio. [most] e' il massimo che si tiene. */
  fun released(millis: Long, most: Float) {
    if (millis - at > Still) { center = Offset.Zero; size = Offset.Zero }
    center = center.within(most); size = size.within(most * 1.5f)
  }

  private fun Offset.within(most: Float): Offset = getDistance().let { if (it > most) this * (most / it) else this }

  private companion object { const val Still = 80L }
}
