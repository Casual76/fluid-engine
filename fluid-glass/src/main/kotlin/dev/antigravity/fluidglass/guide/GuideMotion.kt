package dev.antigravity.fluidglass.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.GuideGlass
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Stone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Come si muove il vetro-guida: otto pezzi, ognuno con le sue molle, e un materiale che cambia a poco a poco. Solo numeri, senza Compose: e'
 * qui che si prova che un passaggio interrotto non fa salti.
 *
 * E' `metti()` della pagina di riferimento: un pezzo nuovo esce da quello piu' vicino, uno di troppo ci rientra.
 */
internal class GuideMotion(stage: Stage) {
  private class Piece(index: Int, center: Offset) {
    private val stagger = (index % 4) * .035f
    val x = Spring(center.x, Pixel, GuideSpring.Passage); val y = Spring(center.y, Pixel, GuideSpring.Passage)
    val w = Spring(0f, Pixel, GuideSpring.Passage); val h = Spring(0f, Pixel, GuideSpring.Passage)
    val corner = Spring(0f, Pixel, GuideSpring.Passage); val smooth = Spring(0f, Share, Fade)
    val presence = Spring(0f, Share, Fade); val press = Spring(0f, Share, Press)
    /** In mano: la posizione la scrive il dito, e qui si misura solo a che velocita' va. */
    var held = false; var seen = center; var speed = Offset.Zero

    val moving get() = !(x.isResting && y.isResting && w.isResting && h.isResting && corner.isResting && smooth.isResting && presence.isResting && press.isResting) || held && (speed != Offset.Zero || center != seen)
    val center get() = Offset(x.value, y.value)

    fun tune(spec: GuideSpring) {
      // Le misure sono appena piu' ferme della posizione, e i pezzi non arrivano tutti insieme: numeri della pagina.
      x.spec = GuideSpring(spec.response + stagger, spec.damping); y.spec = x.spec
      w.spec = GuideSpring(spec.response + stagger, min(1f, spec.damping + .04f)); h.spec = w.spec
      corner.spec = GuideSpring(spec.response + stagger, min(1f, spec.damping + .10f)); smooth.spec = corner.spec
    }

    /** Le misure sempre; il posto solo se non lo tiene il dito. */
    fun aim(s: FluidForm.Slab) {
      val f = s.frame
      if (!held) { x.aim(f.center.x); y.aim(f.center.y) }
      w.aim(f.width); h.aim(f.height); corner.aim(s.cornerRadii.topLeft); smooth.aim(s.smoothing)
    }

    fun snap(s: FluidForm.Slab) {
      val f = s.frame
      x.snap(f.center.x); y.snap(f.center.y); w.snap(f.width); h.snap(f.height); corner.snap(s.cornerRadii.topLeft); smooth.snap(s.smoothing)
    }

    fun advance(dt: Float) {
      for (s in arrayOf(x, y, w, h, corner, smooth, presence, press)) s.advance(dt)
      if (held && dt > 0f) {
        // Meta' della misura nuova: un fotogramma senza eventi del dito non deve azzerarla.
        val now = (center - seen) / dt
        speed = (speed + now) / 2f
        if (hypot(speed.x, speed.y) < Still) speed = Offset.Zero
      }
      seen = center
    }
  }

  var stage = stage
  private var pieces = List(FluidForm.Group.MaxPieces) { Piece(it, Offset(stage.size.width / 2f, stage.size.height / 2f)) }
  private val blend = Spring(0f, Pixel, Fade)
  private val plate = Spring(0f, Share, Material)
  private val magnification = Spring(0f, Share / 10f, Material)
  private val refraction = Spring(1f, Share / 10f, Material)
  private var shift = 0f
  private val bridges = Bridges()

  /** Quanto il vetro e' quello smerigliato: 0 una goccia, 1 la targa. */
  val plateShare: Float get() = plate.value.coerceIn(0f, 1f)
  /** Vero se si sta andando verso la targa, o ci si e' gia'. */
  val toPlate: Boolean get() = plate.target > .5f
  /** La lente di adesso. In viaggio va a gradini: ogni valore nuovo ricompone la superficie, e piu' fini di cosi' non si vedono. */
  val lens: GuideMaterial get() = GuideMaterial(true, step(magnification), step(refraction))
  val blendPx: Float get() = max(0f, blend.value)
  val isMoving: Boolean get() = pieces.any { it.moving } || !blend.isResting || !plate.isResting || !magnification.isResting || !refraction.isResting

  private fun step(s: Spring) = if (s.isResting) s.value else (s.value.coerceIn(0f, 2f) * 50f + .5f).toInt() / 50f

  // --- comandi

  fun snap(pose: GuidePose) {
    pieces.forEachIndexed { i, p ->
      p.held = false; p.speed = Offset.Zero; p.press.snap(0f)
      pose.pieces.getOrNull(i)?.let { p.snap(it); p.presence.snap(1f) } ?: p.presence.snap(0f)
      p.seen = p.center
    }
    wear(pose, true)
  }

  /** Con [only] il dito lascia quel pezzo e basta: gli altri che ha in mano restano dove sono, a meno che la posa nuova non li abbia piu'. */
  fun steer(pose: GuidePose, velocity: Offset, spec: GuideSpring, only: Int = GuideGlass.AllPieces) {
    val alive = pieces.filter { it.presence.target > .5f }
    pieces.forEachIndexed { i, p ->
      val goal = pose.pieces.getOrNull(i)
      if (goal != null) {
        // Uno che stava rientrando e si vede ancora torna indietro da dov'e': rinascere sarebbe un salto.
        if (p.presence.target < .5f && p.presence.value <= Gone) p.bornFrom(alive.nearest(goal.frame.center, p), goal)
        if (only == GuideGlass.AllPieces || only == i) release(p, velocity)
        p.tune(spec); p.aim(goal); p.presence.aim(1f)
      } else if (p.presence.target > .5f || p.presence.value > 0f) {
        if (p.presence.target > .5f) {
          release(p, if (only == GuideGlass.AllPieces || only == i) velocity else Offset.Unspecified); p.tune(spec)
          // Rientra nel pezzo piu' vicino, senza inseguire un luogo aperto piu' grande della finestra.
          pose.pieces.filter { it.frame.width <= stage.size.width }.minByOrNull { (it.frame.center - p.center).getDistance() }?.let { host ->
            val side = min(host.frame.width, host.frame.height) * .5f
            p.aim(FluidForm.circle(host.frame.center, side / 2f))
          }
        }
        p.presence.aim(0f)
      }
    }
    wear(pose, false)
  }

  fun hold(index: Int, center: Offset) {
    val p = pieces.getOrNull(index) ?: return
    if (p.presence.target < .5f) return
    if (!p.held) { p.held = true; p.speed = Offset.Zero; p.seen = p.center }
    p.x.snap(center.x); p.y.snap(center.y - shift)
  }

  fun hold(pose: GuidePose) {
    pieces.forEachIndexed { i, p ->
      val goal = pose.pieces.getOrNull(i)
      if (goal != null) {
        if (!p.held) { p.held = true; p.speed = Offset.Zero; p.seen = p.center }
        p.snap(goal); if (p.presence.target < .5f) p.presence.snap(1f)
      } else p.presence.aim(0f)
    }
    wear(pose, false)
  }

  fun press(index: Int, pressed: Boolean) { pieces.getOrNull(index)?.press?.aim(if (pressed) 1f else 0f) }

  fun bump(index: Int, size: Offset) { pieces.getOrNull(index)?.let { it.w.push(it.w.velocity + size.x); it.h.push(it.h.velocity + size.y) } }

  fun lead(index: Int) {
    if (index !in 1 until pieces.size) return
    pieces = pieces.toMutableList().also { val first = it[0]; it[0] = it[index]; it[index] = first }
  }

  /** Di quanto si vede spostato tutto il vetro, in verticale: lo scorrimento della fine. Le molle non lo sanno. */
  fun scrolled(by: Float) { shift = by }
  /** Lo spostamento diventa la posizione vera: si lascia la fine da dove si e' scorsa. */
  fun absorbScroll() = adoptScroll(0f)
  /** Cambia lo spostamento senza muovere niente sullo schermo: quello che si toglie da una parte si mette dall'altra. */
  fun adoptScroll(by: Float) { for (p in pieces) { p.y.shift(shift - by); p.seen = p.center }; shift = by }

  fun advance(dt: Float) {
    for (p in pieces) p.advance(dt)
    blend.advance(dt); plate.advance(dt); magnification.advance(dt); refraction.advance(dt)
  }

  /** Tutto dov'e' diretto, adesso: il movimento ridotto. Chi e' in mano resta in mano. */
  fun finish() {
    for (p in pieces) { for (s in arrayOf(p.x, p.y, p.w, p.h, p.corner, p.smooth, p.presence, p.press)) s.snap(s.target); p.speed = Offset.Zero; p.seen = p.center }
    for (s in arrayOf(blend, plate, magnification, refraction)) s.snap(s.target)
  }

  // --- quello che si vede

  /** I pezzi di adesso, in ordine. Uno che sta nascendo o rientrando e' piu' piccolo; sotto il due per cento non c'e'. */
  fun slabs(): List<FluidForm.Slab> = shown().map { it.slab() }

  /**
   * Gli stessi pezzi per la sabbia. Il raccordo e' quello che l'engine da' a ogni coppia, non il raggio del ponte: con un numero fisso, mentre il ponte
   * si allunga, il vetro coprirebbe sabbia che si crede fuori, e le strisce sotto si spezzerebbero.
   */
  fun stones(now: List<FluidForm.Slab> = slabs()): List<Stone> {
    bridges.read(now, blendPx)
    return shown().mapIndexed { i, p ->
      val s = now[i]; Stone(s.frame.center, Size(s.frame.width, s.frame.height), s.cornerRadii.topLeft, List(i) { bridges.between(i, it) }, p.presence.value.coerceIn(0f, 1f))
    }
  }

  fun pieceAt(point: Offset, slop: Float): Int {
    var best = -1; var bestDistance = slop
    pieces.forEachIndexed { i, p ->
      if (p.presence.target < .5f) return@forEachIndexed
      val r = min(p.corner.value, min(p.w.value, p.h.value) / 2f)
      val dx = max(0f, kotlin.math.abs(point.x - p.x.value) - (p.w.value / 2f - r)); val dy = max(0f, kotlin.math.abs(point.y - p.y.value - shift) - (p.h.value / 2f - r))
      val distance = hypot(dx, dy) - r
      if (distance < bestDistance) { best = i; bestDistance = distance }
    }
    return best
  }

  /** Dove sta e quanto e' grande un pezzo **a cose fatte**: per posarci una scritta che non cambia misura mentre lui viaggia. */
  fun goalSize(index: Int): Size = pieces.getOrNull(index)?.let { Size(it.w.target, it.h.target) } ?: Size.Zero

  // --- dentro

  private fun shown() = pieces.filter { it.presence.value > Gone }

  private fun Piece.slab(): FluidForm.Slab {
    val k = presence.value.coerceAtLeast(0f) * (1f + .08f * press.value.coerceIn(-.3f, 1.2f))
    val w = max(2f, this.w.value * k); val h = max(2f, this.h.value * k); val r = (corner.value * k).coerceIn(1f, min(w, h) / 2f); val y = this.y.value + shift
    return FluidForm.Slab(Rect(x.value - w / 2f, y - h / 2f, x.value + w / 2f, y + h / 2f), FluidCornerRadii.all(r), smooth.value.coerceIn(0f, 1f))
  }

  private fun release(p: Piece, velocity: Offset) {
    if (!p.held) return
    val v = if (velocity.isSpecified) velocity else p.speed
    p.held = false; p.speed = Offset.Zero; p.x.push(v.x); p.y.push(v.y)
  }

  /** Nasce sul bordo del pezzo da cui esce, dalla parte dove deve andare, grande poco piu' di mezzo. */
  private fun Piece.bornFrom(mother: Piece?, goal: FluidForm.Slab) {
    held = false; press.snap(0f)
    if (mother == null) { snap(goal); seen = center; return }
    val to = goal.frame.center - mother.center; val a = atan2(to.y, to.x)
    val size = min(min(mother.w.value, mother.h.value), stage.size.width * .5f)
    val at = Offset(
      (mother.x.value + cos(a) * size * .22f).coerceIn(0f, stage.size.width.toFloat()),
      (mother.y.value + sin(a) * size * .22f).coerceIn(0f, stage.size.height.toFloat()),
    )
    snap(FluidForm.circle(at, size * .275f)); presence.snap(.3f); seen = center
  }

  private fun List<Piece>.nearest(point: Offset, except: Piece): Piece? = filter { it !== except }.minByOrNull { (it.center - point).getDistance() }

  private fun wear(pose: GuidePose, now: Boolean) {
    val m = pose.material
    blend.go(pose.blend.value * stage.unit, now)
    plate.go(if (m.clear) 0f else 1f, now)
    // La targa non ha lente: la goccia che ci diventa tiene la sua finche' si vede.
    if (m.clear) { magnification.go(m.magnification, now); refraction.go(m.refraction, now) }
  }

  private fun Spring.go(to: Float, now: Boolean) { if (now) snap(to) else aim(to) }

  private companion object {
    const val Pixel = .05f
    const val Share = .001f
    /** Sotto questa quota un pezzo non si disegna. */
    const val Gone = .02f
    /** Un dito che va piu' piano di cosi', in pixel al secondo, e' fermo. */
    const val Still = 2f
    val Fade = GuideSpring(.36f, 1f)
    val Press = GuideSpring(.30f, .62f)
    val Material = GuideSpring(.45f, 1f)
  }
}
