package dev.antigravity.fluidglass.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsInk
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidglass.contract.GuideGlass
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Stone
import kotlin.math.max
import kotlinx.coroutines.flow.first

/**
 * Il vetro-guida: i numeri di [GuideMotion] messi dove li leggono l'engine e la sabbia.
 *
 * **Un solo `FluidPhysicsState` per tutte e nove le scene, mosso con `snapTo` a ogni fotogramma.** `morphTo` non va bene qui: la geometria in
 * viaggio e' interna all'engine, e la sabbia deve sapere dove sta il vetro nello stesso fotogramma; in piu' muove tutti i pezzi con una molla
 * sola. La forma e' sempre un `Group`, anche con un pezzo: una lastra sola avrebbe la goccia elastica dell'engine, che lontano resta indietro
 * e staccherebbe il vetro dai solchi. Con `restFused` il ponte dipende dalla distanza, da fermo come in moto.
 *
 * Vetro ([physics]) e pietre ([stones]) si scrivono insieme in [publish] e in nessun altro posto.
 */
@Stable
internal class GuideState(val physics: FluidPhysicsState, val clearInk: FluidPhysicsInk, val plateInk: FluidPhysicsInk, stage: Stage, private val wake: () -> Unit) : GuideGlass {
  private val motion = GuideMotion(stage)

  var reducedMotion = false
  /** Solo per misurare: quanti pezzi disegna l'engine. Zero: niente vetro. Di serie, tutti. */
  var glassPieces: Int = Int.MAX_VALUE

  override var pieces: List<FluidForm.Slab> by mutableStateOf(emptyList()); private set
  var stones: List<Stone> by mutableStateOf(emptyList()); private set
  override var isResting: Boolean by mutableStateOf(true); private set

  /** Quanto la targa e' smerigliata, 0..1. Solo disegnando. */
  var plateShare: Float by mutableFloatStateOf(0f); private set
  /**
   * Quanto la targa copre la goccia, 0..1. Solo disegnando. Il vetro ridisegna da se' lo sfondo e non e' mai trasparente: con [plateShare] a
   * zero sarebbe sabbia nuda, e la goccia sotto non si vedrebbe. Quindi l'ultimo terzo della strada lo fa anche svanire.
   */
  val plateCover: Float get() = smooth(PlateGone, PlateFull, plateShare)
  /** Quanto vetro c'e': svanisce quando il pezzo piu' largo, qualunque sia, diventa piu' grande della finestra, e resta il luogo. Solo disegnando. */
  var strength: Float by mutableFloatStateOf(1f); private set
  /** La lente della goccia, a gradini: si legge componendo. */
  var lens: GuideMaterial by mutableStateOf(GuideMaterial.Drop); private set
  /** Quale dei due vetri serve: tutti e due solo mentre uno diventa l'altro. */
  var needsClear: Boolean by mutableStateOf(true); private set
  var needsPlate: Boolean by mutableStateOf(false); private set

  /** Il lettore dello sfondo di un vetro di [material]: di quel colore sono le scritte che ci stanno sopra. */
  fun inkOf(material: GuideMaterial): FluidPhysicsInk = if (material.clear) clearInk else plateInk
  private var toPlate by mutableStateOf(false)
  /**
   * La goccia e' il vetro dell'engine, con la lente. Falso prima di Android 13, e con «Riduci trasparenza» o il contrasto alto: li' l'engine la fa quasi
   * piena, per tenere leggibile una scritta, e nasconderebbe le lettere del titolo e i luoghi. Allora la disegna il guscio (`PlainGuide`).
   */
  var hasLens: Boolean by mutableStateOf(true)
  /** L'engine legge che cosa c'e' sotto la targa e ne cambia il lato. Falso prima di Android 13 e col contrasto alto, che la tiene dalla parte del tema. */
  var readsSand: Boolean by mutableStateOf(true)
  /** Se la targa sta nel viola della duna: serve quando non lo legge l'engine. */
  var isShaded: Boolean by mutableStateOf(false); private set
  override val isOnDark: Boolean get() = isOnDark(if (toPlate) GuideMaterial.Plate else GuideMaterial.Drop)
  /** Da che parte sta un vetro di [material]. Se l'engine non legge lo sfondo starebbe sempre col tema: la targa guarda la duna. */
  fun isOnDark(material: GuideMaterial): Boolean = if (readsSand || material.clear) inkOf(material).isOnDark else isShaded

  /** La finestra nuova, col vetro gia' al suo posto: girare il tablet non e' un viaggio. */
  fun place(stage: Stage, pose: GuidePose) { goal++; motion.stage = stage; motion.snap(pose); publish(); wake() }

  /** Quante volte e' cambiata la meta: chi aspetta la sua smette quando ne arriva un'altra. */
  private var goal by mutableIntStateOf(0)
  private var bridge = -1f

  override fun hold(piece: Int, center: Offset) = change { motion.hold(piece, center) }
  override fun hold(pose: GuidePose) = change { goal++; motion.hold(pose) }
  override fun steer(pose: GuidePose, velocity: Offset, spring: GuideSpring, release: Int) = change { goal++; motion.steer(pose, velocity, spring, release) }
  override suspend fun settle(pose: GuidePose, velocity: Offset, spring: GuideSpring) {
    steer(pose, velocity, spring)
    val mine = goal
    snapshotFlow { isResting || goal != mine }.first { it }
  }
  override fun press(piece: Int, pressed: Boolean) = change { motion.press(piece, pressed && !reducedMotion) }
  override fun bump(piece: Int, size: Offset) { if (!reducedMotion) change { motion.bump(piece, size) } }
  override fun lead(piece: Int) = change { goal++; motion.lead(piece) }
  override fun pieceAt(point: Offset, slop: Float): Int = motion.pieceAt(point, slop)

  fun scrolled(by: Float) = change { motion.scrolled(by) }
  fun absorbScroll() = change { motion.absorbScroll() }
  fun adoptScroll(by: Float) = change { motion.adoptScroll(by) }
  /** Quanto e' grande il pezzo a cose fatte. Chi la legge misurando si rimisura quando cambia la meta. */
  fun goalSize(piece: Int): Size = goal.let { motion.goalSize(piece) }

  /** Il tempo passa. Vero finche' c'e' ancora da muovere: a fermo nessuno chiede piu' fotogrammi. */
  fun advance(dt: Float): Boolean {
    if (!motion.isMoving) { if (!isResting) isResting = true; return false }
    if (reducedMotion) motion.finish() else motion.advance(dt)
    publish()
    return motion.isMoving
  }

  private inline fun change(block: () -> Unit) {
    block()
    if (reducedMotion) motion.finish()
    publish(); wake()
  }

  /** L'unico posto dove il vetro e la sabbia ricevono la geometria: la stessa, nello stesso istante. */
  private fun publish() {
    val now = motion.slabs()
    if (now.isNotEmpty() && (now != pieces || motion.blendPx != bridge)) {
      pieces = now; stones = motion.stones(now); bridge = motion.blendPx
      physics.snapTo(FluidForm.Group(if (now.size > glassPieces) now.take(max(1, glassPieces)) else now, motion.blendPx, restFused = true))
      val widest = now.maxOf { it.frame.width }; val wide = motion.stage.size.width.toFloat()
      strength = 1f - smooth(wide * .75f, wide + 110f * motion.stage.unit, widest)
    }
    plateShare = motion.plateShare; lens = motion.lens
    if (motion.toPlate && now.isNotEmpty()) isShaded = motion.stage.isShade(now.first().frame.center)
    toPlate = motion.toPlate; needsPlate = motion.toPlate || motion.plateShare > PlateGone; needsClear = motion.plateShare < PlateFull
    isResting = !motion.isMoving
  }

  private companion object {
    /** Sotto questa quota la targa non c'e'; sopra l'altra copre tutto, e la goccia non serve. In mezzo i vetri sono due: circa un terzo di secondo. */
    const val PlateGone = .02f
    const val PlateFull = .35f
  }
}

/** La curva morbida fra due soglie: `ss` della pagina. */
internal fun smooth(from: Float, to: Float, x: Float): Float { val t = ((x - from) / (to - from)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
