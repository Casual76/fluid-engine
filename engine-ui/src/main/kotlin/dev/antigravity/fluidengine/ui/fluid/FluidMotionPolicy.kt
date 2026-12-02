package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale

/**
 * One source of truth for motion that must disappear when the system animator scale is zero.
 *
 * F8.48 (M-55, Pampa Mail): da `FluidTheme` arriva anche una scala **intermedia** (0,5, 1,5, 2…), e la policy dice due cose:
 *
 * - [durationScale], la scala **intera**: quanto devono durare le animazioni dell'engine. Si usa per gli orologi suoi
 *   (un giro fatto a mano con `withFrameNanos`, un `delay` che aspetta la fine di un'animazione).
 * - [clockScale], la parte di quella scala che l'orologio delle animazioni di Compose applica **già da solo**: un
 *   `Animatable`, un `animate*AsState`, un `AnimatedVisibility` o una transizione infinita durano di serie `durata ×
 *   MotionDurationScale`. Per loro la durata da scrivere nell'`AnimationSpec` è `durata ×` [specScale]: con la scala del
 *   sistema [specScale] vale 1, e la scala non si moltiplica due volte.
 */
@Immutable
data class FluidMotionPolicy(
  val durationScale: Float,
  /**
   * La scala che l'orologio di Compose mette già nelle sue animazioni ([MotionDurationScale] del contesto della
   * composizione). Di serie 1: una policy costruita a mano descrive un tempo **in più** di quello del sistema.
   * [rememberFluidMotionPolicy] e `FluidTheme` la riempiono con la scala del sistema.
   */
  val clockScale: Float = 1f,
) {
  val reducedMotion: Boolean get() = durationScale <= 0f
  val allowDecorativeMotion: Boolean get() = !reducedMotion
  val allowElasticity: Boolean get() = !reducedMotion

  /**
   * F8.48 · Il fattore per le durate scritte in un `AnimationSpec` (`tween`, `keyframes`) che gira su un'animazione di
   * Compose: [durationScale] diviso la parte che Compose applica da sé ([clockScale]). Zero col movimento ridotto.
   */
  val specScale: Float
    get() = when {
      durationScale <= 0f -> 0f
      clockScale > 0f -> durationScale / clockScale
      else -> durationScale
    }

  companion object {
    val Default = FluidMotionPolicy(durationScale = 1f)
  }
}

val LocalFluidMotionPolicy = staticCompositionLocalOf { FluidMotionPolicy.Default }

/**
 * La policy della scala di sistema («Durata animazione» delle opzioni sviluppatore), letta da [MotionDurationScale] del
 * contesto della composizione: [FluidMotionPolicy.durationScale] e [FluidMotionPolicy.clockScale] valgono tutte e due
 * quella scala (F8.48: prima solo la prima, e le durate degli `AnimationSpec` dell'engine la prendevano due volte).
 */
@Composable
fun rememberFluidMotionPolicy(): FluidMotionPolicy {
  val scope = rememberCoroutineScope()
  val scale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
  return remember(scale) {
    val clamped = scale.coerceAtLeast(0f)
    FluidMotionPolicy(durationScale = clamped, clockScale = clamped)
  }
}

@Composable
fun FluidMotionPolicyProvider(
  policy: FluidMotionPolicy = rememberFluidMotionPolicy(),
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalFluidMotionPolicy provides policy, content = content)
}
