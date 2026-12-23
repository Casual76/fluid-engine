package dev.antigravity.fluidglass.steps.s02

import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.guide.Spring
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Il sole sulla pista: l'ora come un angolo con **una molla sola**, quindi la goccia segue l'ovale e non ne taglia mai la corda (le molle su x e
 * y del vetro-guida la taglierebbero). E' `gira()` della pagina. Solo numeri, senza Compose.
 *
 * L'angolo e' srotolato: girando oltre mezzanotte continua a crescere, e l'ora si riporta fra 0 e 24 solo quando la si legge. Misure in dp della
 * sabbia.
 *
 * Chi prende il sole mentre il vetro e' ancora in viaggio (il passaggio che porta qui) non lo fa saltare sulla pista: lo scarto fra dove si vede
 * e dove sta la pista si riassorbe da solo, con [offsetX] e [offsetY].
 */
internal class SunTrack(start: Float) {
  private val angle = Spring(angleOf(start), AngleGrain, Follow)
  private val dx = Spring(0f, PixelGrain, Follow)
  private val dy = Spring(0f, PixelGrain, Follow)
  private var mark = floor(start).toInt()

  /** Ore da mezzanotte di un giorno qualunque: senza salti a mezzanotte. */
  val turned: Float get() = hoursOf(angle.value)
  /** L'ora che si vede, 0..24. */
  val hour: Float get() = SandPalette.wrap(turned)
  /** L'ora dove si sta andando. */
  val goal: Float get() = SandPalette.wrap(hoursOf(angle.target))
  /** Ore al secondo. */
  val speed: Float get() = abs(angle.velocity) * HoursPerRadian
  val resting: Boolean get() = angle.isResting && dx.isResting && dy.isResting
  val offsetX: Float get() = dx.value
  val offsetY: Float get() = dy.value

  /** Il centro della goccia sulla pista, in dp. */
  fun x(layout: SandLayout): Float = layout.orbitX + cos(angle.value) * layout.orbitA
  fun y(layout: SandLayout): Float = layout.orbitY + sin(angle.value) * layout.orbitB

  /**
   * Il dito in ([x], [y]) dp: il sole va a quell'angolo, per la strada piu' corta. Torna quante ore di strada in piu'. Vicino al centro della
   * pista l'angolo non ha senso, e non si muove niente.
   */
  fun aimAt(x: Float, y: Float, layout: SandLayout): Float {
    val ex = (x - layout.orbitX) / layout.orbitA; val ey = (y - layout.orbitY) / layout.orbitB
    if (hypot(ex, ey) < DeadCentre) return 0f
    var to = atan2(ey, ex)
    to += ((angle.target - to) / Turn).roundToInt() * Turn
    val walked = abs(to - angle.target) * HoursPerRadian
    angle.aim(to)
    return walked
  }

  /** Avanti (o indietro) di [hours]: tastiera e lettore di schermo. */
  fun turnBy(hours: Float) = angle.aim(angle.target + hours / HoursPerRadian)

  /** A quell'ora, per la strada piu' corta. Torna quante ore di strada. */
  fun seek(hour: Float): Float {
    var by = SandPalette.wrap(hour - goal)
    if (by > 12f) by -= 24f
    turnBy(by)
    return abs(by)
  }

  /** Lo scarto, in pixel, fra dove si vede il vetro e il punto della pista: si riassorbe da solo. */
  fun take(offsetX: Float, offsetY: Float) { dx.snap(offsetX); dy.snap(offsetY); dx.aim(0f); dy.aim(0f) }
  /** La finestra e' cambiata: i pixel di prima non valgono piu'. */
  fun forgetOffset() { dx.snap(0f); dy.snap(0f) }

  /** Fermo dov'e': chi torna da un altro passo lo trova dove si vedeva. */
  fun stop() { angle.snap(angle.value); forgetOffset() }
  /** Tutto gia' arrivato: movimento ridotto. */
  fun finish() { angle.snap(angle.target); forgetOffset() }

  fun advance(dt: Float) { angle.advance(dt); dx.advance(dt); dy.advance(dt) }

  /** Vero una volta per ogni ora passata dall'ultima volta che lo si e' chiesto. */
  fun crossedHour(): Boolean {
    val now = floor(turned).toInt()
    if (now == mark) return false
    mark = now
    return true
  }

  companion object {
    private const val Turn = (2.0 * PI).toFloat()
    private const val HoursPerRadian = (24.0 / (2.0 * PI)).toFloat()
    private const val AngleGrain = .0005f
    private const val PixelGrain = .05f
    /** Sotto questa quota di raggio dal centro della pista il dito non dice niente. */
    const val DeadCentre = .25f
    /** La molla della pagina: `new Molla(angolo, .3, .85)`. */
    val Follow = GuideSpring(.30f, .85f)

    fun angleOf(hour: Float): Float = (hour - 12f) / HoursPerRadian - (PI / 2.0).toFloat()
    fun hoursOf(angle: Float): Float = (angle + (PI / 2.0).toFloat()) * HoursPerRadian + 12f
  }
}
