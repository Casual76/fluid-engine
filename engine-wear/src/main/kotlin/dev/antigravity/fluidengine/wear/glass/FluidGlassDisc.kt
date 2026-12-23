package dev.antigravity.fluidengine.wear.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.max
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

/**
 * A round control made of glass: the transport buttons of a watch player, and any other action
 * that has to be a thumb-press on a moving wrist.
 *
 * It is the phone's [glassControlSurface] in a circle, made of [FluidWearGlass]: it refracts what
 * is behind it, leans towards the finger, swells while held and lights up where it was touched.
 * That is the whole press. Until 2.11.0 every disc also fired a [FluidGlassBurst] — a ring and
 * eight sparks — and on a real watch a row of discs going off like that read as a glitch rather
 * than as a confirmation; pass [burst] to have it back on the one control that deserves it.
 *
 * The press is the phone's too: one [dev.antigravity.fluidengine.ui.fluid.FluidPressState] shared
 * by the glass and by [fluidPressable], so the disc behaves like every glass button of the engine.
 * Since 3.0 it is LibrePods' button, like every glass button of the engine: pressed at the touch,
 * and it holds the finger — a finger that lands on it is the disc's until it lifts, so the list it
 * sits in does not scroll under it (to scroll, start outside the discs), and the click fires if the
 * finger lifts on the disc, plus a 16 dp margin, even after it has been dragged. Before (2.12.0) a
 * finger had to stay down for 100 ms to press it; since 3.0 it is pressed at the contact.
 *
 * The glass stays still when nothing touches it: the pane re-captures its backdrop only while its
 * own lean and swell are animating or what is behind it actually changes.
 *
 * @param size the disc as drawn; the touch target never shrinks below
 *   [FluidWearDimens.MinTouchTarget].
 * @param haptic what the click feels like; play/pause wants `Confirm`, the rest the default
 *   `Tap`, which on a disc is `PressClick`. The touch and the lift have their own, see [fluidPressable].
 * @param burst a burst of light on the press; none by default since 2.11.0.
 * @param tint [FluidWearGlass.tint] by default since 2.11.0, the same smoke as every other watch pane.
 * @param optics [FluidWearGlass.Optics] by default. Since 2.11.0.
 * @param grip di chi e' il dito quando la pagina sotto vuole scorrere: del disco
 *   ([FluidPressGrip.HoldsFinger], di serie) o della pagina ([FluidPressGrip.YieldsToScroll]). Un
 *   disco dentro un pager — i comandi di un player sopra un `HorizontalPager` — non ha un fuori da
 *   cui far partire il cambio di pagina: li' passa `YieldsToScroll`. Dalla 3.0.
 */
@Composable
fun FluidGlassDisc(
  onClick: () -> Unit,
  backdrop: GlassBackdropState,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  size: Dp = FluidWearDimens.DiscMedium,
  enabled: Boolean = true,
  selected: Boolean = false,
  onLongClick: (() -> Unit)? = null,
  haptic: FluidHapticEvent = FluidHapticEvent.Tap,
  burst: FluidGlassBurstState? = null,
  tint: GlassTint = FluidWearGlass.tint(),
  optics: GlassOptics = FluidWearGlass.Optics,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  content: @Composable BoxScope.() -> Unit,
) {
  val ambient = LocalFluidWearAmbient.current
  val onDark = GlassDefaults.isDarkSurface()
  // Una pressione sola per il vetro e per il click, come ogni tasto di vetro del telefono.
  val press = rememberFluidPressState(FluidPressFeedback.Expand)
  val lastDown = remember { floatArrayOf(Float.NaN, Float.NaN) }

  Box(
    modifier = modifier.size(max(size, FluidWearDimens.MinTouchTarget)),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .size(size)
        .glassControlSurface(
          backdrop = backdrop,
          shape = FluidCapsuleShape,
          tint = tint,
          optics = optics,
          selected = selected,
          interactive = enabled,
          pressState = press,
        )
        .then(
          if (burst == null) {
            Modifier
          } else {
            Modifier
              .fluidGlassBurst(burst, onDarkSurface = onDark, enabled = !ambient.isAmbient)
              .pointerInput(Unit) {
                // Only remembers where the press landed, for the burst; never consumes. Sta fuori da
                // fluidPressable, che il down lo consuma: lo legge comunque.
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  lastDown[0] = down.position.x
                  lastDown[1] = down.position.y
                }
              }
          },
        )
        .fluidPressable(
          onClick = {
            val at = if (lastDown[0].isNaN()) null else Offset(lastDown[0], lastDown[1])
            burst?.fire(at)
            onClick()
          },
          onLongClick = onLongClick,
          enabled = enabled,
          role = Role.Button,
          haptic = haptic,
          // Il disco ha sempre fatto sentire la soglia, non l'inizio di un gesto.
          longClickHaptic = FluidHapticEvent.Threshold,
          focusShape = FluidCapsuleShape,
          pressState = press,
          grip = grip,
        )
        .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
      contentAlignment = Alignment.Center,
    ) {
      // A disc that cannot be pressed says so with its glyph; the glass itself stays the same pane.
      val still = LocalFluidMotionPolicy.current.reducedMotion
      val fading by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = if (still) snap() else FluidMotion.fadeOut(EnabledFadeMillis),
        label = "fluid disc enabled",
      )
      // Il movimento ridotto acceso a metà chiude anche la dissolvenza già partita.
      val lit = if (!still) fading else if (enabled) 1f else 0f
      val quiet = contentColor.copy(alpha = DisabledContentAlpha)
      CompositionLocalProvider(LocalContentColor provides if (lit >= 1f) contentColor else lerp(quiet, contentColor, lit)) {
        content()
      }
    }
  }
}

private const val DisabledContentAlpha = 0.38f

/** Quanto dura la dissolvenza di un controllo che si spegne o si accende: come in tutto l'engine (`FluidDimMillis`). */
private const val EnabledFadeMillis = 150
