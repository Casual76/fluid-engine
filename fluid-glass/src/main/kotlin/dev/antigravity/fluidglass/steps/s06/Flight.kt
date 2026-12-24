package dev.antigravity.fluidglass.steps.s06

import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.guide.Spring
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Com'e' fatto il lancio. Sono i numeri della pagina di riferimento (`app.js`); quelli scelti a occhio si cambiano qui e in nessun altro posto.
 * Le misure sono dp della sabbia e secondi.
 */
internal object ThrowFeel {
  /** Attrito: la velocita' si divide per *e* ogni 1,4 secondi. */
  const val Drag = .72f
  /** Quanto resta della velocita' dopo un urto, sulla direzione perpendicolare al bordo. */
  const val Bounce = .82f
  /** Sotto questa velocita' la goccia si ferma. */
  const val Stop = 14f
  /** Un bordo toccato piu' piano di cosi' non fa onda, ne' vibrazione, ne' schiacciamento. */
  const val Impact = 110f
  /** A questa velocita' d'urto l'onda e' la piu' forte, e non scende mai sotto [Weak]. */
  const val FullImpact = 1300f
  const val Weak = .35f
  /** Quanto la goccia si schiaccia: velocita' delle misure per ogni dp al secondo dell'urto, fino a [SquashCap]. */
  const val Squash = .20f
  const val SquashCap = 1800f
  /** Lo slancio del dito si amplifica di un quarto: e' quello che fa sentire il peso al lancio. */
  const val Gain = 1.25f
  const val MaxSpeed = 4200f
  /** Il dito che lascia piu' veloce di cosi' ha lanciato davvero (design 3.2). */
  const val Thrown = 260f
  /** La scia: cinque pezzi, le posizioni della testa di poco prima, ognuno un po' piu' piccolo. Si vede sopra [TailFrom]. */
  const val TailPieces = 5
  const val TailGap = .05f
  const val TailShrink = .135f
  const val TailFrom = 60f
}

/**
 * La goccia lanciata: posizione, velocita', urti, schiacciamento e scia. Senza Compose e senza oggetti a ogni passo.
 *
 * Il moto e' risolto in forma chiusa (attrito esponenziale) e ogni urto si calcola nell'istante in cui succede, non a fine fotogramma: a 60 Hz,
 * a 120 Hz o con un fotogramma perso la goccia finisce nello stesso punto.
 *
 * Coordinate: [x] e [y] sono il centro, in dp della sabbia dall'angolo in alto a sinistra della finestra. Il riquadro in cui puo' stare il centro
 * si da' con [frame].
 */
internal class Flight {
  var x = 0f; private set
  var y = 0f; private set
  var vx = 0f; private set
  var vy = 0f; private set
  var radius = 54f; private set
  /** Vero finche' il dito la tiene. */
  var isHeld = false; private set

  private var left = 0f; private var top = 0f; private var right = 0f; private var bottom = 0f
  private var width = 0f; private var height = 0f

  private var fingerX = 0f; private var fingerY = 0f; private var gripX = 0f; private var gripY = 0f

  private val squashW = Spring(0f, .05f, Elastic)
  private val squashH = Spring(0f, .05f, Elastic)
  private val tail = Spring(0f, .001f, TailSpring)

  /** Gli urti dell'ultimo [advance]: quanti, dove (il punto del bordo toccato) e quanto forti, da [ThrowFeel.Weak] a 1. */
  var hits = 0; private set
  val hitX = FloatArray(Hits); val hitY = FloatArray(Hits); val hitStrength = FloatArray(Hits)

  private var clock = 0f
  private val times = FloatArray(History); private val xs = FloatArray(History); private val ys = FloatArray(History)
  private var head = 0; private var count = 0

  // --- la finestra

  /**
   * La finestra e il riquadro del centro. Cambiando misure (tablet girato, schermo diviso) la goccia resta allo stesso posto in proporzione,
   * sempre dentro, e tiene la sua velocita'.
   */
  fun frame(width: Float, height: Float, left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    val moved = this.width > 0f && (this.width != width || this.height != height)
    if (moved) { x *= width / this.width; y *= height / this.height }
    this.width = width; this.height = height; this.radius = radius
    // Un riquadro rovesciato (finestra minuscola) si chiude sul suo mezzo.
    this.left = if (left <= right) left else (left + right) / 2f; this.right = max(this.left, right)
    this.top = if (top <= bottom) top else (top + bottom) / 2f; this.bottom = max(this.top, bottom)
    x = x.coerceIn(this.left, this.right); y = y.coerceIn(this.top, this.bottom)
    if (moved) forget()
  }

  /** La goccia e' ferma in quel punto, senza storia. */
  fun place(x: Float, y: Float) {
    this.x = x.coerceIn(left, right); this.y = y.coerceIn(top, bottom); vx = 0f; vy = 0f; isHeld = false
    squashW.snap(0f); squashH.snap(0f); tail.snap(0f); hits = 0; forget()
  }

  // --- il dito

  /**
   * La si prende, anche al volo: si ferma li'. Presa dentro il suo bordo resta dov'e' sotto il dito; se il dito e' fuori (ha toccato la scia)
   * la goccia gli corre incontro in un decimo di secondo invece di saltarci.
   */
  fun catchAt(fx: Float, fy: Float) {
    isHeld = true; vx = 0f; vy = 0f; fingerX = fx; fingerY = fy; gripX = x - fx; gripY = y - fy; tail.aim(0f)
  }

  /** Il dito si e' mosso: la goccia e' li' subito, dentro il riquadro. */
  fun drag(fx: Float, fy: Float) {
    if (!isHeld) return
    fingerX = fx; fingerY = fy; follow()
  }

  private fun follow() { x = (fingerX + gripX).coerceIn(left, right); y = (fingerY + gripY).coerceIn(top, bottom) }

  /** La si lascia con la velocita' data, in dp al secondo. */
  fun release(vx: Float, vy: Float) {
    val speed = hypot(vx, vy)
    val keep = if (speed > ThrowFeel.MaxSpeed) ThrowFeel.MaxSpeed / speed else 1f
    isHeld = false; this.vx = vx * keep; this.vy = vy * keep
    if (speed <= ThrowFeel.Stop || !speed.isFinite()) { this.vx = 0f; this.vy = 0f }
    // La scia parte da qui: tutti i pezzi sotto la testa, quindi comparire non si vede.
    if (speed > ThrowFeel.TailFrom) { forget(); tail.snap(1f) }
  }

  /** Ferma dov'e': si va altrove, o qualcuno ha chiesto di smettere. */
  fun stop() { isHeld = false; vx = 0f; vy = 0f; tail.snap(0f); squashW.snap(0f); squashH.snap(0f); hits = 0 }

  /** Col movimento ridotto: subito dove si sarebbe fermata, senza urti da raccontare. */
  fun rest() {
    var guard = 0
    while ((vx != 0f || vy != 0f) && guard++ < 2000) advance(.05f)
    stop()
  }

  // --- il tempo

  val isFlying: Boolean get() = !isHeld && (vx != 0f || vy != 0f)

  /** Vero se serve un altro fotogramma: la goccia vola, si sta ancora riprendendo da un urto, o la scia non si e' raccolta. */
  val needsFrames: Boolean
    get() = isFlying || isHeld && hypot(gripX, gripY) > radius * Reach + .5f || !squashW.isResting || !squashH.isResting || !tail.isResting || tail.value > 0f

  fun advance(dt: Float) {
    hits = 0
    if (dt <= 0f) return
    var time = dt
    if (isHeld) {
      val far = hypot(gripX, gripY); val near = radius * Reach
      if (far > near) {
        val wanted = near + (far - near) * exp(-dt / Reel)
        val keep = (if (wanted - near < .5f) near else wanted) / far
        gripX *= keep; gripY *= keep; follow()
      }
    } else {
      var guard = 0
      while (time > 0f && (vx != 0f || vy != 0f) && guard++ < 24) {
        val speed = hypot(vx, vy)
        if (speed <= ThrowFeel.Stop) { vx = 0f; vy = 0f; break }
        val toStop = ln(speed / ThrowFeel.Stop) / ThrowFeel.Drag
        val tx = until(x, vx, left, right); val ty = until(y, vy, top, bottom)
        val hit = min(tx, ty)
        val span = min(time, min(toStop, hit))
        val decay = exp(-ThrowFeel.Drag * span); val way = (1f - decay) / ThrowFeel.Drag
        x = (x + vx * way).coerceIn(left, right); y = (y + vy * way).coerceIn(top, bottom)
        vx *= decay; vy *= decay
        squashW.advance(span); squashH.advance(span); clock += span; time -= span
        if (span == hit) bounce(tx <= hit + Corner, ty <= hit + Corner)
        else if (span == toStop) { vx = 0f; vy = 0f }
        record()
      }
    }
    squashW.advance(time); squashH.advance(time); clock += time
    tail.aim(if (!isHeld && hypot(vx, vy) > ThrowFeel.TailFrom) 1f else 0f)
    tail.advance(dt)
    record()
  }

  /** Fra quanti secondi il centro tocca il bordo che ha davanti. */
  private fun until(at: Float, speed: Float, low: Float, high: Float): Float {
    if (speed == 0f) return Float.MAX_VALUE
    val room = if (speed > 0f) high - at else at - low
    if (room <= 0f) return 0f
    val need = room * ThrowFeel.Drag / if (speed > 0f) speed else -speed
    return if (need >= 1f) Float.MAX_VALUE else -ln(1f - need) / ThrowFeel.Drag
  }

  private fun bounce(onX: Boolean, onY: Boolean) {
    var nx = 0f; var ny = 0f; var hardX = 0f; var hardY = 0f
    if (onX) {
      nx = if (vx > 0f) -1f else 1f; hardX = if (vx > 0f) vx else -vx
      // Un riquadro senza spazio non puo' rimbalzare: la si ferma in quella direzione.
      vx = if (right - left < 1f) 0f else -vx * ThrowFeel.Bounce
      x = if (nx < 0f) right else left
    }
    if (onY) {
      ny = if (vy > 0f) -1f else 1f; hardY = if (vy > 0f) vy else -vy
      vy = if (bottom - top < 1f) 0f else -vy * ThrowFeel.Bounce
      y = if (ny < 0f) bottom else top
    }
    val hard = max(hardX, hardY)
    if (hard <= ThrowFeel.Impact) return
    // In un angolo l'urto e' uno solo: una vibrazione, un'onda.
    if (hits < Hits) {
      hitX[hits] = x - nx * radius; hitY[hits] = y - ny * radius
      hitStrength[hits] = (hard / ThrowFeel.FullImpact).coerceIn(ThrowFeel.Weak, 1f); hits++
    }
    if (hardX > ThrowFeel.Impact) squeeze(-kick(hardX))
    if (hardY > ThrowFeel.Impact) squeeze(kick(hardY))
  }

  private fun kick(speed: Float) = min(speed, ThrowFeel.SquashCap) * ThrowFeel.Squash

  /** Positivo allarga e schiaccia (bordo orizzontale), negativo il contrario. */
  private fun squeeze(by: Float) { squashW.push(squashW.velocity + by); squashH.push(squashH.velocity - by) }

  // --- quello che si vede

  /** Le misure della testa adesso, schiacciamento compreso. */
  val w: Float get() = (2f * radius + squashW.value).coerceIn(1.4f * radius, 2.6f * radius)
  val h: Float get() = (2f * radius + squashH.value).coerceIn(1.4f * radius, 2.6f * radius)

  /** Quanto si vede la scia, da 0 a 1. */
  val tailShare: Float get() = tail.value.coerceIn(0f, 1f)

  /** Il raggio del pezzo di scia [i] (da 1 a [ThrowFeel.TailPieces]). */
  fun tailRadius(i: Int): Float = radius * (1f - i * ThrowFeel.TailShrink) * tailShare

  fun tailX(i: Int): Float = past(clock - i * ThrowFeel.TailGap, xs, x)
  fun tailY(i: Int): Float = past(clock - i * ThrowFeel.TailGap, ys, y)

  private fun forget() { head = 0; count = 1; times[0] = -Long.MAX_VALUE.toFloat(); xs[0] = x; ys[0] = y }

  private fun record() {
    if (count == 0) forget()
    // Due istanti uguali (due urti insieme) non occupano due posti.
    if (times[head] != clock) { head = (head + 1) % History; if (count < History) count++ }
    times[head] = clock; xs[head] = x; ys[head] = y
  }

  private fun past(at: Float, from: FloatArray, now: Float): Float {
    var newer = head
    if (count == 0) return now
    for (k in 1 until count) {
      val older = (head - k + History) % History
      if (times[older] <= at) {
        val span = times[newer] - times[older]
        if (span <= 0f || times[older] < 0f) return from[older]
        val t = ((at - times[older]) / span).coerceIn(0f, 1f)
        return from[older] + (from[newer] - from[older]) * t
      }
      newer = older
    }
    return from[newer]
  }

  private companion object {
    const val Hits = 4
    const val History = 96
    /** Quanto lontano dal centro puo' restare il dito che la tiene, in raggi, e in quanto tempo la goccia recupera il resto. */
    const val Reach = 1f
    const val Reel = .05f
    /** Due bordi toccati a meno di questo tempo l'uno dall'altro sono un angolo. */
    const val Corner = .002f
    val Elastic = GuideSpring(.5f, .8f)
    val TailSpring = GuideSpring(.24f, 1f)
  }
}
