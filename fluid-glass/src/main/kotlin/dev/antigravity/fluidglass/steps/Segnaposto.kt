package dev.antigravity.fluidglass.steps

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import kotlin.math.hypot

/**
 * Il segnaposto di un passo, di OP1: le pose sono quelle della pagina, il gesto e' il minimo per fare il percorso. Chi costruisce il passo
 * riscrive la sua classe senza partire da qui; quando nessuna lo usa piu', questo file si cancella.
 */
internal abstract class Segnaposto(private val label: Int) : StepScene {
  private var moved: GuidePose? = null

  /** Un pezzo e' stato trascinato di [distance] pixel; al rilascio andava a [speed] pixel al secondo. Vero se il gesto e' riuscito. */
  open fun StepScope.dragged(distance: Float, speed: Float?): Boolean = distance > stage.px(70f)
  open fun StepScope.tapped(piece: Int, at: Offset) {}
  /** Dove finisce il pezzo se il gesto lo fa il lettore di schermo. */
  open fun StepScope.helped() { done() }
  /** Dove puo' stare un pezzo sotto il dito. */
  open fun StepScope.path(piece: Int, at: Offset): Offset = at
  /** Vero se il pezzo sta su una pista (il sole): al rilascio resta li', senza slancio. */
  open val onRail: Boolean get() = false

  override fun poseNow(stage: Stage): GuidePose = moved?.takeIf { it.pieces.size == pose(stage).pieces.size && size == stage.size } ?: pose(stage)
  private var size = IntSize.Zero

  fun StepScope.moveTo(pose: GuidePose, velocity: Offset = Offset.Unspecified) { moved = pose; size = stage.size; guide.steer(pose, velocity) }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    Box(Modifier.fillMaxSize().pointerInput(stage) {
      awaitEachGesture {
        val down = awaitFirstDown(); val slop = stage.px(16f); val piece = guide.pieceAt(down.position, slop)
        if (piece < 0) return@awaitEachGesture
        val grip = guide.pieces[piece].frame.center - down.position; val tracker = VelocityTracker(); tracker.addPosition(down.uptimeMillis, down.position)
        var far = 0f; var up = false
        guide.press(piece, true)
        while (!up) {
          val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == down.id } ?: break
          if (!c.pressed) { up = true; break }
          if (c.positionChanged()) {
            tracker.addPosition(c.uptimeMillis, c.position); far = maxOf(far, (c.position - down.position).getDistance()); c.consume()
            if (far > stage.px(8f)) { guide.hold(piece, path(piece, c.position + grip).let { if (onRail) it else stage.inside(it, guide.pieces[piece].frame.size) }); if (dragged(far, null)) done() }
          }
        }
        guide.press(piece, false)
        if (far <= stage.px(8f)) { if (up) tapped(piece, down.position); return@awaitEachGesture }
        val v = tracker.calculateVelocity().let { Offset(it.x, it.y) }
        if (dragged(far, hypot(v.x, v.y))) done()
        if (onRail) { guide.steer(poseNow(stage)); return@awaitEachGesture }
        val now = pose(stage).let { p -> p.copy(pieces = p.pieces.mapIndexed { i, s -> guide.pieces.getOrNull(i)?.let { s.copy(frame = s.frame.translate(it.frame.center - s.frame.center)) } ?: s }) }
        moveTo(now, v * .3f)
      }
    })
    Box(Modifier.onPiece(0).action(stringResource(label)) { helped() })
    Extra(scope)
  }

  @Composable open fun Extra(scope: StepScope) {}
}
