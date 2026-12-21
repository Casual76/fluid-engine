package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.output.LocalFluidPrinting
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The spinner.
 *
 * Not a rotating arc. Eight tapered spokes around a circle, each dimmer than the one before it, and
 * the whole ramp *steps* round rather than sweeping — the stepping is the part people recognise, and
 * a smooth rotation of the same drawing reads as a generic loading graphic instead.
 */
@Composable
fun FluidSpinner(
  modifier: Modifier = Modifier,
  size: Dp = 20.dp,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  /** 0..1 — how much of the ring is drawn. Used by pull-to-refresh while the finger is still down. */
  progress: (() -> Float)? = null,
) {
  // Coi raggi guidati da fuori la rotella non gira, e un dito fermo non deve chiedere fotogrammi (R40-B1).
  val step = if (progress == null) {
    rememberInfiniteTransition(label = "spinner").animateFloat(
      initialValue = 0f,
      targetValue = SpokeCount.toFloat(),
      animationSpec = FluidMotion.loop(FluidMotion.SpinnerMillis),
      label = "spinner step",
    )
  } else {
    null
  }

  Canvas(modifier = modifier.size(size)) {
    val reveal = progress?.invoke()?.coerceIn(0f, 1f) ?: 1f
    if (reveal <= 0f) return@Canvas
    val radius = this.size.minDimension / 2f
    val spokeLength = radius * 0.42f
    val spokeInset = radius * 0.48f
    val strokeWidth = radius * 0.24f
    // Stepping, not sweeping: the index is floored so the ramp jumps one spoke at a time.
    val current = step?.let { floor(it.value) } ?: 0f

    for (i in 0 until SpokeCount) {
      val revealedSpokes = reveal * SpokeCount
      if (i >= revealedSpokes) continue
      // Partial credit for the spoke straddling the reveal edge, so pulling feels continuous.
      val edgeFade = (revealedSpokes - i).coerceIn(0f, 1f)
      val position = ((i - current) + SpokeCount) % SpokeCount
      val alpha = (0.18f + 0.82f * (position / (SpokeCount - 1f))) * edgeFade
      val angle = (i.toFloat() / SpokeCount) * TwoPi - HalfPi
      val dx = cos(angle)
      val dy = sin(angle)
      drawLine(
        color = color.copy(alpha = color.alpha * alpha),
        start = center + Offset(dx * spokeInset, dy * spokeInset),
        end = center + Offset(dx * (spokeInset + spokeLength), dy * (spokeInset + spokeLength)),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
      )
    }
  }
}

private const val SpokeCount = 8
private const val TwoPi = (2 * PI).toFloat()
private const val HalfPi = (PI / 2).toFloat()

/**
 * A determinate bar.
 *
 * A hairline-thin capsule rather than Material's segmented track: no stop indicator, no gap before
 * the remaining portion, and the track is the text colour at low opacity rather than a container
 * colour, so it works on any surface it lands on.
 *
 * Il riempimento si legge sempre sulla pista: **almeno 3:1** (dalla 3.0), qualunque sia [color]. Un
 * accento di mezzo tono su una pista quasi della superficie faceva 1,7:1 e una barra al 60% non si
 * distingueva da una al 100%. Se [color] gia' basta resta com'e'; altrimenti si scurisce (su fondo
 * chiaro) o si schiarisce (su scuro) del minimo che serve, tenendo la tinta. Vedi [legibleFill].
 */
internal const val FluidProgressVisibilityThreshold: Float = 0.005f

internal fun fluidSanitizeProgress(value: Float): Float =
  if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

/**
 * R40-B3 · n. 4 · La molla di avanzamento (`FluidGaugeDefaults.valueSpring`) insegue solo il progresso crescente:
 * se il valore torna indietro o il movimento è ridotto, si aggiorna subito senza molleggiare all'indietro.
 */
internal fun fluidProgressChasesForward(drawn: Float, lastTarget: Float, nextTarget: Float, reduced: Boolean): Boolean =
  !reduced && nextTarget > drawn && nextTarget >= lastTarget

@Composable
fun FluidProgressBar(
  progress: () -> Float,
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.primary,
  height: Dp = 4.dp,
) {
  val track = MaterialTheme.colorScheme.onSurface.copy(alpha = FluidProgressTrackAlpha)
  val fill = rememberProgressFill(color)
  val reduced = LocalFluidMotionPolicy.current.reducedMotion || LocalFluidPrinting.current
  val currentProgress by rememberUpdatedState(progress)
  val initial = remember { Snapshot.withoutReadObservation { fluidSanitizeProgress(progress()) } }
  val drawn = remember { Animatable(initial, visibilityThreshold = FluidProgressVisibilityThreshold) }
  LaunchedEffect(reduced) {
    var lastTarget = drawn.value
    snapshotFlow { fluidSanitizeProgress(currentProgress()) }.collectLatest { target ->
      val animate = fluidProgressChasesForward(drawn.value, lastTarget, target, reduced)
      lastTarget = target
      if (animate) {
        drawn.animateTo(target, FluidGaugeDefaults.valueSpring())
      } else if (drawn.value != target || drawn.isRunning) {
        drawn.snapTo(target)
      }
    }
  }
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .clip(FluidCapsuleShape)
      .background(track),
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
      val raw = fluidSanitizeProgress(currentProgress())
      val fraction = if (reduced) raw else minOf(drawn.value, raw)
      if (fraction <= 0f) return@Canvas
      val radius = size.height / 2f
      drawRoundRect(
        color = fill,
        size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
      )
    }
  }
}

/**
 * Il colore con cui una barra disegna il proprio riempimento: [color], portato a leggersi sulla
 * pista ([legibleFill]). Calcolato una volta per accento e per palette, non a ogni fotogramma.
 */
@Composable
private fun rememberProgressFill(color: Color): Color {
  val scheme = MaterialTheme.colorScheme
  // Sopra un pannello di vetro la pista poggia sulla pellicola del vetro, non sulla pagina.
  val film = if (LocalFluidCanvasIsGlass.current) GlassDefaults.glassFilm() else null
  return remember(color, scheme, film) { fluidProgressFill(color, scheme, film) }
}

/**
 * An indeterminate bar, for the rare case where something is loading but nothing knows how far.
 *
 * A short segment travelling the width, easing at both ends — Material's version accelerates out of
 * frame and restarts abruptly, which reads as a stutter at the loop point.
 *
 * Il segmento ha lo stesso contrasto minimo della barra determinata, 3:1 sulla pista: vedi
 * [FluidProgressBar].
 */
@Composable
fun FluidIndeterminateBar(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.primary,
  height: Dp = 3.dp,
) {
  val transition = rememberInfiniteTransition(label = "indeterminate")
  val travel by transition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = FluidMotion.loop(FluidMotion.IndeterminateMillis, FluidMotion.EaseInOut),
    label = "indeterminate travel",
  )
  val track = MaterialTheme.colorScheme.onSurface.copy(alpha = FluidProgressTrackAlpha)
  val fill = rememberProgressFill(color)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .clip(FluidCapsuleShape)
      .background(track),
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
      val segment = size.width * 0.35f
      val x = (size.width + segment) * travel - segment
      val radius = size.height / 2f
      val start = x.coerceAtLeast(0f)
      val end = (x + segment).coerceAtMost(size.width)
      if (end <= start) return@Canvas
      drawRoundRect(
        color = fill,
        topLeft = Offset(start, 0f),
        size = androidx.compose.ui.geometry.Size(end - start, size.height),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
      )
    }
  }
}
