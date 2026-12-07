/*
 * Copyright 2025 Kyant — Apache License, Version 2.0.
 *
 * Derived from the catalog components of Kyant0/AndroidLiquidGlass, commit
 * b18eb0ff12c616546a68c72e7d0097f1ab286c87:
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DragGestureInspector.kt
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/InteractiveHighlight.kt
 *   https://github.com/Kyant0/AndroidLiquidGlass
 *
 * Those live in the library author's sample app rather than in the published artifact, so there is
 * nothing to depend on and they have to be copied. Changes made by the Fluid Engine
 * (see LICENSES/AndroidLiquidGlass.md):
 *   - the three files were merged into this one and renamed with the engine's Glass prefix;
 *   - kotlin.time.Clock, which is still experimental, was replaced with SystemClock.uptimeMillis();
 *   - the highlight gained a `strength` control and an `enabled` gate, so a disabled or
 *     reduced-motion control can hold still without a second implementation existing;
 *   - 2.11.0: a release no longer cuts a press short. The highlight's press goes through the
 *     engine's FluidPressMotion and can be driven from outside (`progress`, `touch`); the drag
 *     animation's release waits for its press to arrive before relaxing;
 *   - 2.12.0: on a light pane of glass the highlight no longer lays black over it; it adds a lighter,
 *     narrower white spot instead (`onGlass`, `glowRecipe`). The numbers above stay Kyant's for
 *     everything else;
 *   - 3.0: `glassButtonGlowRecipe` and `GlassTouchHighlight(button = true)`, the glow of a glass
 *     button, are not Kyant's. See the note above that function: they come from LibrePods, GPL-3.0.
 *     Everything else in this file is still Apache-2.0 and still Kyant's;
 *   - 4.0.0: the glow's AGSL source moved, verbatim, to `GlassGlowShaderString` in
 *     `glass/field/GlassFieldHealth.kt`, so the shader probe, the bench and the instrumented test
 *     compile it; the glow asks the compiler's verdict and falls back to the flat lift when the device
 *     refuses it, and takes its instance from the shared shader cache (entry 15 of the license file);
 *   - 4.0 (F8.39): the highlight can be cancelled from outside (`cancel`), when an ancestor has taken the
 *     gesture (entry 25 of the license file);
 *   - the engine's formatting.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.antigravity.fluidengine.ui.glass.interaction

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import dev.antigravity.fluidengine.ui.fluid.FluidGelPose
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPressGeometry
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassSlabGeometry
import dev.antigravity.fluidengine.ui.glass.field.glassSlabGeometry
import dev.antigravity.fluidengine.ui.glass.field.growSlab
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressMotion
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.asComposeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.math.exp
import kotlin.math.pow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Drag recognition without a slop threshold.
 *
 * The platform's `detectDragGestures` waits for a few pixels of travel before it admits a drag has
 * started, which is right for a scrolling list and wrong for a control that is supposed to lean
 * toward the finger the instant it lands. This reports the touch down as frame zero of the drag.
 */
suspend fun PointerInputScope.inspectDragGestures(
  onDragStart: (down: PointerInputChange) -> Unit = {},
  onDragEnd: (change: PointerInputChange) -> Unit = {},
  onDragCancel: () -> Unit = {},
  onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
  awaitEachGesture {
    val initialDown = awaitFirstDown(false, PointerEventPass.Initial)

    val down = awaitFirstDown(false)
    val drag = initialDown

    onDragStart(down)
    onDrag(drag, Offset.Zero)
    val upEvent = drag(
      pointerId = drag.id,
      onDrag = { onDrag(it, it.positionChange()) },
    )
    if (upEvent == null) onDragCancel() else onDragEnd(upEvent)
  }
}

private suspend inline fun AwaitPointerEventScope.drag(
  pointerId: PointerId,
  onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
  val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
  if (isPointerUp) return null
  var pointer = pointerId
  while (true) {
    val change = awaitDragOrUp(pointer) ?: return null
    if (change.isConsumed) return null
    if (change.changedToUpIgnoreConsumed()) return change
    onDrag(change)
    pointer = change.id
  }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(
  pointerId: PointerId,
): PointerInputChange? {
  var pointer = pointerId
  while (true) {
    val event = awaitPointerEvent()
    val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
    if (dragEvent.changedToUpIgnoreConsumed()) {
      val otherDown = event.changes.fastFirstOrNull { it.pressed }
      if (otherDown == null) return dragEvent else pointer = otherDown.id
    } else {
      if (dragEvent.previousPosition != dragEvent.position) return dragEvent
    }
  }
}

/**
 * The physics behind a control that can be pushed around.
 *
 * Holds five springs at once, and it is the fact that they are five rather than one that makes the
 * result read as a physical object:
 *
 *  * [value] follows the finger stiffly, so the thing under the touch never lags behind it;
 *  * [pressProgress] is the slower "I am being held" signal that thickens the glass;
 *  * [scaleX] and [scaleY] settle on *different* damping ratios, which is what produces the
 *    squash — a single scale spring produces a balloon;
 *  * [velocity] is tracked separately so the caller can stretch the control along its direction of
 *    travel and let it snap back when it stops.
 *
 * [release] deliberately waits for [value] to have nearly caught up with its target before it
 * relaxes anything. Letting the press collapse the moment the finger leaves is what makes a control
 * look like it was dropped rather than let go.
 */
@Stable
class GlassDragAnimation(
  private val animationScope: CoroutineScope,
  val initialValue: Float,
  val valueRange: ClosedRange<Float>,
  val visibilityThreshold: Float,
  val initialScale: Float,
  val pressedScale: Float,
  val onDragStarted: GlassDragAnimation.(position: Offset) -> Unit = {},
  val onDragStopped: GlassDragAnimation.() -> Unit = {},
  val onDrag: GlassDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit = { _, _ -> },
  /**
   * How hard the tracked velocity is damped — the number the stretch is built out of.
   *
   * The library's own 0.5 is underdamped, and underdamped is a choice with a sound: the velocity
   * *rings* after every change of speed, so anything driven by it keeps wobbling once the finger
   * has stopped. On a lens dragged across a row of tabs that reads as the indicator jelly-ing at
   * each crossing rather than following the hand.
   *
   * 1 is critically damped: the stretch tracks the drag and stops when the drag stops. The default
   * is left where it was so nothing that already depends on the ring changes underneath it.
   */
  val velocityDampingRatio: Float = 0.5f,
) {

  // Le molle della goccia di Kyant, coi loro numeri, hanno un nome in `FluidMotion` (fase 10): valore
  // (1, 1000), pressione (1, 1000), scala X (0,6, 250), scala Y (0,7, 250), velocita' (smorzamento
  // dato, 300). Nessun numero e' cambiato: pomello, interruttore, pillola e segmentato escono uguali.
  private val valueAnimationSpec = FluidMotion.dropValue(visibilityThreshold)
  private val velocityAnimationSpec =
    FluidMotion.dropVelocity(velocityDampingRatio, visibilityThreshold * 10f)
  private val pressProgressAnimationSpec = FluidMotion.DropPress
  private val scaleXAnimationSpec = FluidMotion.DropScaleX
  private val scaleYAnimationSpec = FluidMotion.DropScaleY

  private val valueAnimation = Animatable(initialValue, visibilityThreshold)
  private val velocityAnimation = Animatable(0f, 5f)
  private val pressProgressAnimation = Animatable(0f, 0.001f)
  private val scaleXAnimation = Animatable(initialScale, 0.001f)
  private val scaleYAnimation = Animatable(initialScale, 0.001f)

  private val mutatorMutex = MutatorMutex()
  private val velocityTracker = VelocityTracker()

  val value: Float get() = valueAnimation.value
  val progress: Float
    get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
  val targetValue: Float get() = valueAnimation.targetValue
  val pressProgress: Float get() = pressProgressAnimation.value
  val scaleX: Float get() = scaleXAnimation.value
  val scaleY: Float get() = scaleYAnimation.value
  val velocity: Float get() = velocityAnimation.value

  /**
   * True while any of the springs is moving: the thumb following a drag, the squash, the press.
   * The window in which the glass this animation drives is genuinely live. Since 2.10.0.
   */
  val isAnimating: Boolean
    get() = valueAnimation.isRunning || velocityAnimation.isRunning ||
      pressProgressAnimation.isRunning || scaleXAnimation.isRunning || scaleYAnimation.isRunning

  val modifier: Modifier = Modifier.pointerInput(Unit) {
    inspectDragGestures(
      onDragStart = { down ->
        onDragStarted(down.position)
        press()
      },
      onDragEnd = {
        onDragStopped()
        release()
      },
      onDragCancel = {
        onDragStopped()
        release()
      },
    ) { _, dragAmount ->
      onDrag(size, dragAmount)
    }
  }

  // Which press a pending release belongs to. A release waits (for the value, for the press to
  // arrive), and a new press during the wait used to be relaxed by the old release as soon as the
  // wait ended — the thumb deflating under a finger that was still on it.
  private var pressGeneration = 0

  fun press() {
    pressGeneration++
    velocityTracker.resetTracking()
    animationScope.launch {
      launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
      launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
      launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
    }
  }

  fun release() {
    val generation = pressGeneration
    animationScope.launch {
      if (value != targetValue) {
        val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
        snapshotFlow { valueAnimation.value }
          .filter { abs(it - valueAnimation.targetValue) < threshold }
          .first()
      }
      // A tap is shorter than the press. Letting go now would relax a thumb that had swollen a
      // tenth of the way, so the press is allowed to arrive first — the rule FluidPressMotion
      // applies to every button, here for the thumbs and lenses that are dragged. Since 2.11.0.
      if (pressProgressAnimation.targetValue == 1f &&
        pressProgressAnimation.value < FluidPressMotion.ArrivalFraction
      ) {
        snapshotFlow { pressProgressAnimation.value }
          .filter {
            it >= FluidPressMotion.ArrivalFraction || pressProgressAnimation.targetValue != 1f
          }
          .first()
      }
      if (generation != pressGeneration) return@launch
      launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
      launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
      launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
    }
  }

  fun updateValue(value: Float) {
    val targetValue = value.coerceIn(valueRange)
    animationScope.launch {
      valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() }
    }
  }

  fun animateToValue(value: Float) {
    animationScope.launch {
      mutatorMutex.mutate {
        press()
        val targetValue = value.coerceIn(valueRange)
        launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
        if (velocity != 0f) {
          launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
        }
        release()
      }
    }
  }

  fun snapToValue(value: Float) {
    animationScope.launch { valueAnimation.snapTo(value.coerceIn(valueRange)) }
  }

  private fun updateVelocity() {
    velocityTracker.addPosition(SystemClock.uptimeMillis(), Offset(value, 0f))
    val targetVelocity =
      velocityTracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
    animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
  }
}

/**
 * Come si disegna il bagliore di [GlassTouchHighlight]: colore, modo di comporre e forma.
 *
 * Fuori dalla classe e senza Compose in mezzo perche' e' la parte che si e' sbagliata una volta, e
 * una scelta che non si puo' leggere senza montare un pulsante e' una scelta che nessuno rilegge.
 *
 * @param veil peso della luce che alza tutta la faccia, ovunque sia il dito.
 * @param spot peso del punto che segue il dito, al suo centro.
 * @param radiusScale raggio del punto, in lati corti della superficie.
 * @param core frazione del raggio dentro cui il punto e' al massimo: 0,5 lascia un plateau e poi
 *   scende, 0 e' una campana che scende dal centro.
 * @param flat peso del ripiego sotto API 33, dove non c'e' lo shader e il bagliore e' una lavata
 *   uniforme (e dove il compilatore del dispositivo rifiuta la sorgente del bagliore, dalla 4.0.0).
 * @param radiusFromLongSide il raggio e' il lato lungo della superficie e non [radiusScale] lati
 *   corti. Solo [glassButtonGlowRecipe].
 */
internal data class GlowRecipe(
  val tone: Color,
  val blend: BlendMode,
  val veil: Float,
  val spot: Float,
  val radiusScale: Float,
  val core: Float,
  val flat: Float,
  val radiusFromLongSide: Boolean = false,
)

/** I numeri di Kyant (`InteractiveHighlight`), identici: tutto quello che non e' vetro chiaro. */
private fun kyantGlow(tone: Color, blend: BlendMode) = GlowRecipe(
  tone = tone,
  blend = blend,
  veil = 0.08f,
  spot = 0.15f,
  radiusScale = 1.5f,
  core = 0.5f,
  flat = 0.25f,
)

/**
 * Il bagliore che si accende sotto il dito, deciso da due fatti: da che parte sta la superficie
 * ([onDarkSurface]) e se quella superficie e' vetro ([onGlass]).
 *
 *  - **Scuro**: bianco additivo, com'e' sempre stato e com'e' in Kyant. Vale anche per il vetro.
 *  - **Chiaro, ma non vetro** (una riga, un pannello opaco): nero sopra, perche' li' non c'e' luce
 *    da aggiungere e non c'e' niente che debba restare trasparente. E' il comportamento di prima.
 *  - **Chiaro e vetro**: bianco ancora additivo, ma piccolo e stretto. Il nero sopra un vetro non
 *    era un bagliore, era inchiostro: stendeva ~22% di nero su una faccia che trasmette, e il
 *    pulsante smetteva di essere vetro e diventava un riempimento grigio-verde con l'etichetta
 *    spenta. Ma i numeri di Kyant non si possono riportare tali e quali: sono tarati su un fondo
 *    medio, e sommano 0,23 (58 livelli su 255) su una faccia che ne ha 20-35 di margine. Il verde e
 *    il blu arrivano al tetto per primi, quindi la faccia diventa un ciano-bianco piatto, e il
 *    plateau largo mezzo raggio copre tutto un pulsante largo cento dp: un riempimento di un altro
 *    colore. Qui il picco e' 0,07 (circa 18 livelli, sotto il margine di una faccia a 0,92) e il
 *    punto e' una campana che scende dal dito e alla fine del pulsante e' gia' zero. Si era provato
 *    `Screen`, che non taglia mai: ma aggiunge `alpha * (1 - fondo)`, cioe' pochissimo sul chiaro e
 *    moltissimo su un vetro tinto di accento, dove sbiancava mezzo pulsante.
 */
internal fun glowRecipe(onDarkSurface: Boolean, onGlass: Boolean): GlowRecipe = when {
  onDarkSurface -> kyantGlow(Color.White, BlendMode.Plus)
  onGlass -> GlowRecipe(
    tone = Color.White,
    blend = BlendMode.Plus,
    veil = 0.015f,
    spot = 0.055f,
    radiusScale = 1.15f,
    core = 0f,
    flat = 0.08f,
  )
  else -> kyantGlow(Color.Black, BlendMode.SrcOver)
}

/**
 * Il bagliore di un **pulsante di vetro** (3.0): quello di LibrePods, GPL-3.0.
 *
 * Portato da `StyledButton.kt` righe 277-311 di LibrePods (branch `android/rewrite`, commit
 * 3d4d270; lo stesso numero nel tasto tondo non c'e': li' il vetro e' di Haze e non ha bagliore).
 * Lo shader e' quello di Kyant, identico, e non cambia: cambiano i numeri dentro. Rispetto a Kyant
 * (`kyantGlow`) il velo sale da 0,08 a 0,10 e il raggio non e' 1,5 lati corti ma **il lato lungo**
 * della superficie: su un pulsante da 160x48 dp sono 160 dp invece di 72, e il plateau — meta' del
 * raggio — copre da solo mezzo pulsante. Il punto resta 0,15, il core 0,5 e il ripiego 0,25.
 *
 * E' **bianco additivo anche su vetro chiaro**, dove la ricetta di [glowRecipe] con `onGlass`
 * (2.12.0) metteva 0,015 + 0,055 con un raggio di 1,15 lati corti perche' i numeri di Kyant su una
 * faccia chiara la portavano a un ciano-bianco piatto. Quella strada non c'e' piu' per i pulsanti:
 * e' una scelta di Alessio, "come LibrePods", e il rischio e' scritto qui perche' si vede solo in
 * mano, a luce chiara — se ritorna il bianco piatto, i numeri di prima sono in `glowRecipe`.
 * Per tutto il resto del vetro (la barra a pillola, i controlli dei pop-up) `glowRecipe` non e' cambiata.
 */
internal fun glassButtonGlowRecipe(): GlowRecipe = GlowRecipe(
  tone = Color.White,
  blend = BlendMode.Plus,
  veil = 0.10f,
  spot = 0.15f,
  radiusScale = 1f,
  core = 0.5f,
  flat = 0.25f,
  radiusFromLongSide = true,
)

/**
 * The bright spot that follows a finger across a pane of glass.
 *
 * Two things happen at once: the whole surface lifts slightly, and a soft radial hotspot tracks the
 * touch point. On a dark surface both are additive (`BlendMode.Plus`), because a specular reflection
 * *adds* light — darkening a control to acknowledge a press is a plastic-button idiom, and using it
 * here is most of what made the previous controls read as ordinary buttons with a grey wash.
 *
 * On a light one there is no light left to add, so the same gesture has to take some away instead;
 * see [onDarkSurface]. Left additive, a press on an opaque light surface simply did not happen.
 * A pane of *glass* is the exception, and it is the reason for [onGlass]: it transmits, so laying
 * ink over it turns it into a grey fill — see [glowRecipe].
 *
 * Below API 33 there is no AGSL, so the hotspot degrades to a flat lift. The control still responds;
 * it simply stops knowing where on itself it was touched. Since 4.0.0 the same happens on a device
 * whose compiler refuses the glow's source.
 */
@Stable
class GlassTouchHighlight(
  val animationScope: CoroutineScope,
  /** Overall weight. 0 turns the highlight off without changing any other behaviour. */
  val strength: () -> Float = { 1f },
  /** Where the hotspot sits. Defaults to the touch point; a tab bar pins it to the indicator. */
  val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
  /**
   * Whether the surface under the finger is a dark one.
   *
   * Not a colour but a flag, because the colour is only half of it: adding black adds nothing, so
   * the blend has to turn over with the paint. Ask `GlassDefaults.isDarkSurface()` at the call site
   * and pass the answer — this is not a composable, and the surface it lights is not always the one
   * the theme is on.
   */
  val onDarkSurface: Boolean = true,
  /**
   * La superficie che il bagliore illumina e' un pannello di vetro, che trasmette lo sfondo.
   *
   * Su un fondo chiaro cambia il modo di accendersi: invece di stendere nero sopra, che su un vetro
   * lo trasforma in un riempimento grigio, aggiunge luce bianca, piu' leggera e piu' stretta di
   * quella di Kyant (vedi [glowRecipe]). Su un fondo scuro non cambia niente, e non cambia niente
   * per chi non lo passa (una riga, un pannello opaco): il nero sopra e' ancora la risposta giusta
   * dove non c'e' niente che debba restare trasparente.
   * `glassControlSurface` lo passa. Dalla 2.12.0.
   */
  val onGlass: Boolean = false,
  /**
   * La superficie e' un **pulsante di vetro**: il bagliore e' quello di LibrePods, [glassButtonGlowRecipe],
   * e [onDarkSurface] e [onGlass] non contano. Dalla 3.0, e solo `glassControlSurface` lo passa: la
   * barra a pillola e i controlli dei pop-up tengono la loro.
   */
  val button: Boolean = false,
  /**
   * A press driven by someone else, 0..1. Given, the highlight lights up with it instead of with
   * its own spring, and [gestureModifier] is not needed: the control that owns the press — see
   * `FluidPressState` — tells the glass and the light the same thing. Since 2.11.0.
   */
  val progress: (() -> Float)? = null,
  /** Where the finger is, for a press driven by someone else. Since 2.11.0. */
  val touch: (() -> Offset)? = null,
) {

  private val recipe = if (button) glassButtonGlowRecipe() else glowRecipe(onDarkSurface, onGlass)
  private val glowTone = recipe.tone
  private val glowBlend = recipe.blend

  private val positionAnimationSpec = FluidMotion.GlowPosition

  // Its own press, when nobody drives it, goes through the engine's press motion: the light waits
  // for the rise to arrive before it fades, so a quick tap lights the glass fully instead of
  // blinking a tenth of the way up. Same spring both ways as before. Since 2.11.0.
  private val pressMotion = FluidPressMotion(animationScope).apply {
    pressSpec = FluidMotion.GlowPress
    releaseSpec = FluidMotion.GlowPress
  }
  private val positionAnimation =
    Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

  private var startPosition = Offset.Zero

  val pressProgress: Float get() = progress?.invoke() ?: pressMotion.value
  val offset: Offset get() = positionAnimation.value - startPosition

  /**
   * True while the highlight is on screen or moving: pressed, following the finger, or settling
   * back after a release. The window in which the glass under it is genuinely live. Since 2.10.0.
   */
  val isAnimating: Boolean
    get() = pressMotion.isRunning || positionAnimation.isRunning || pressProgress > 0f

  // Fluid Engine change (4.0.0): the source has a name (`GlassGlowShaderString`) and the verdict of the
  // device's compiler decides, not the API level alone. A refused source takes the branch below API 33,
  // the flat lift, instead of throwing here, at construction, on every glass control. The instance comes
  // from the process-wide shader cache like the lens's and the highlight's: the probe compiled it there,
  // and sharing it is safe for the same reason (uniforms are set and recorded in the same draw call).
  private val shader = RuntimeShaderCacheImpl().obtainEngineShader("Glow", GlassShaderSources.Glow)
  private val shaderBrush = shader?.let { ShaderBrush(it.asComposeShader()) }

  /** Vero se il bagliore disegna con lo shader; falso nel ramo piatto (sotto API 33, o sorgente rifiutata). */
  internal val glowUsesShader: Boolean get() = shader != null

  val modifier: Modifier = Modifier.drawWithContent {
    // Clamped: a driven press comes from a spring that may pass its ends, and light does not.
    val glow = pressProgress.coerceIn(0f, 1f) * strength().coerceIn(0f, 1f)
    if (glow > 0f) {
      val brush = shaderBrush
      if (shader != null && brush != null) {
        drawRect(glowTone.copy(recipe.veil * glow), blendMode = glowBlend)
        shader.apply {
          val position = position(size, touch?.invoke() ?: positionAnimation.value)
          setFloatUniform("size", size.width, size.height)
          setColorUniform("color", glowTone.copy(recipe.spot * glow))
          setFloatUniform(
            "radius",
            if (recipe.radiusFromLongSide) size.maxDimension else size.minDimension * recipe.radiusScale,
          )
          setFloatUniform("core", recipe.core)
          setFloatUniform(
            "position",
            position.x.fastCoerceIn(0f, size.width),
            position.y.fastCoerceIn(0f, size.height),
          )
        }
        drawRect(brush, blendMode = glowBlend)
      } else {
        drawRect(glowTone.copy(recipe.flat * glow), blendMode = glowBlend)
      }
    }

    drawContent()
  }

  /**
   * F8.129 (M-126 / M-138): se vero (di serie, per i controlli con [gestureModifier]), un rilascio prima dell'arrivo
   * aspetta il picco; se falso (le righe di lista col menu contestuale), il rilascio inverte subito.
   */
  internal var waitsForArrival: Boolean
    get() = pressMotion.waitsForArrival
    set(value) { pressMotion.waitsForArrival = value }

  val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
    inspectDragGestures(
      onDragStart = { down -> startPress(down.position) },
      onDragEnd = { endPress() },
      onDragCancel = { endPress() },
    ) { change, _ ->
      movePress(change.position)
    }
  }

  /** Avvia luce e pressione al punto [position] (F8.129: per le righe che ritardano l'accensione del click lungo). */
  internal fun startPress(position: Offset) {
    startPosition = position
    pressMotion.press()
    animationScope.launch { positionAnimation.snapTo(startPosition) }
  }

  /** Aggiorna il punto luce mentre il dito resta giu'. */
  internal fun movePress(position: Offset) {
    animationScope.launch { positionAnimation.snapTo(position) }
  }

  /** Rilascia il dito in modo ordinario (ritorno con la molla). */
  internal fun endPress() = relax()

  private fun relax() {
    pressMotion.release()
    animationScope.launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
  }

  /**
   * Fluid Engine (4.0, F8.39 / F8.129): il dito e' passato a qualcun altro — lo scorrimento della lista attorno, un
   * gesto di lato — e la luce si spegne subito, col dito ancora giu', senza aspettare l'arrivo della molla ne' fare
   * la coda del ritorno.
   */
  internal fun cancel() {
    pressMotion.cancel()
    if (positionAnimation.isRunning || positionAnimation.value != startPosition) {
      animationScope.launch { positionAnimation.snapTo(startPosition) }
    }
  }
}

/** Le tre grandezze hanno orologi distinti. La coda conserva il raggio raggiunto al distacco. */
internal data class FingerGlowLevels(val local: Float, val fill: Float, val neighbours: Float) {
  companion object {
    val Off = FingerGlowLevels(0f, 0f, 0f)
    const val LightPeak = 0.76f
    const val DarkPeak = 0.88f
    const val ReachDp = 108f
  }

  fun held(ms: Long, reduced: Boolean): FingerGlowLevels {
    val t = ms.coerceAtLeast(0).toFloat()
    val rise = if (ms >= 1000) 1f else 1f - exp(-t / 84f)
    val first = maxOf(local, 0.10f)
    fun ease(duration: Float): Float {
      val x = (t / duration).coerceIn(0f, 1f)
      return x * x * (3f - 2f * x)
    }
    return FingerGlowLevels(first + (1f - first) * rise,
      if (reduced) 1f else fill + (1f - fill) * ease(330f),
      neighbours + (1f - neighbours) * ease(300f))
  }

  fun released(ms: Long): FingerGlowLevels {
    if (ms >= 500) return Off
    val t = ms.coerceAtLeast(0).toFloat()
    val tail = ((500f - t) / 50f).coerceIn(0f, 1f)
    val x = (1f - t / 300f).coerceIn(0f, 1f)
    return FingerGlowLevels(local * 0.5f.pow(t / 100f) * tail, fill, neighbours * x * x * (3f - 2f * x))
  }
}

/**
 * Quanto bianco porta il bagliore del dito a pieno (F7.23): una scelta di gusto ancora aperta, non un numero del
 * profilo. Si cambia solo da `gallery.tune` in un'app debuggable (`pressglow=b4|vetro`), come le altre manopole di
 * `FluidGlassDiagnostics`; senza, quella di serie.
 *
 *  * [Level.B4], di serie: il 76% sul chiaro e l'88% sullo scuro di F6.2. Viene da Apple (WWDC25, sessione 219,
 *    fotogramma 6957: «il tondo è quasi bianco» a +233 ms dal contatto; B4 in `docs/liquid-glass/piano.md`, «quasi al
 *    bianco in 233 ms», fiducia media) ed è la scelta di Alessio di F6.2 sul chiaro. Sullo scuro il tasto premuto diventa
 *    un disco chiaro che copre il vetro;
 *  * [Level.Vetro]: 40% sul chiaro, 45% sullo scuro. Il tasto premuto si illumina ma resta vetro: il filo, la lente e
 *    ciò che sta dietro si vedono ancora. A occhio (25/11), per il confronto affiancato che Alessio ha chiesto dopo il
 *    video del Play da 62 dp.
 */
internal object FluidPressGlowTuning {

  /** Il nome della manopola, come lo scrive `gallery.tune`. */
  const val Knob: String = "pressglow"

  enum class Level(private val light: Float, private val dark: Float) {
    B4(FingerGlowLevels.LightPeak, FingerGlowLevels.DarkPeak),
    Vetro(0.40f, 0.45f),
    ;

    /** Il bianco a pieno sul lato [dark] del vetro. */
    fun peak(dark: Boolean): Float = if (dark) this.dark else light
  }

  /** Il livello di serie, senza manopola. */
  val Default: Level = Level.B4

  /** Il livello in vigore: lo legge il disegno della luce, quindi un cambio vale dal fotogramma dopo. */
  var level: Level by mutableStateOf(Default)
    private set

  /** Il livello chiesto in [knobs], puro: null se la manopola non c'è o il valore non si riconosce. */
  fun parse(knobs: Map<String, String>?): Level? {
    val raw = knobs?.entries?.firstOrNull { it.key.trim().lowercase() == Knob }?.value ?: return null
    return Level.entries.firstOrNull { it.name.lowercase() == raw.trim().lowercase() }
  }

  /** Prende la manopola da [knobs] e la applica; senza torna di serie. Restituisce la manopola presa, o niente. */
  fun apply(knobs: Map<String, String>?): Map<String, String> {
    val taken = parse(knobs)
    level = taken ?: Default
    return if (taken == null) emptyMap() else mapOf(Knob to taken.name.lowercase())
  }
}

/** Una sola sorgente per contenitore. Il rilascio sopravvive alla rimozione del tasto che ha avviato il gesto. */
internal class FingerGlow(private val scope: CoroutineScope) {
  var levels by mutableStateOf(FingerGlowLevels.Off)
    private set
  var center by mutableStateOf(Offset.Zero)
    private set
  var source by mutableStateOf(Rect.Zero)
    private set
  var reduced by mutableStateOf(false)
    private set
  internal var onFieldDrawForTesting: ((Rect) -> Unit)? = null
  private var owner: Any? = null
  private var clock: Job? = null

  fun down(key: Any, bounds: Rect, point: Offset, reduce: Boolean) {
    if (bounds.isEmpty || !bounds.isFinite) return
    if (owner === key && reduced == reduce) {
      if (!reduce) {
        source = bounds
        center = point
      }
      return
    }
    clock?.cancel()
    // Un altro tasto riparte dal contatto anche se il primo sta ancora sfumando.
    val start = if (source == bounds) levels else FingerGlowLevels.Off
    owner = key
    center = point
    source = bounds
    reduced = reduce
    animate(1000) { start.held(it, reduce) }
  }

  fun up(key: Any) {
    if (owner !== key) return
    owner = null
    val start = levels
    animate(500) { start.released(it) }
  }

  private fun animate(duration: Long, sample: (Long) -> FingerGlowLevels) {
    clock?.cancel()
    levels = sample(0L)
    clock = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
      var first: Long? = null
      var elapsed = 0L
      while (elapsed < duration) withFrameMillis { frame ->
        val start = first ?: frame.also { first = it }
        elapsed = (frame - start).coerceAtLeast(0L)
        levels = sample(elapsed)
      }
    }
  }
}

@Composable
internal fun rememberFingerGlow(): FingerGlow {
  val scope = rememberCoroutineScope()
  return remember(scope) { FingerGlow(scope) }
}

/**
 * Osserva la pressione già arbitrata dal controllo (anche da tastiera o annullata dallo scroll).
 *
 * F8.137: legato in modo sincrono via [FluidPressState.PressObserver] invece di `LaunchedEffect + snapshotFlow`,
 * così il bagliore si accende nello stesso fotogramma del contatto (`frame 0`) con zero coroutine persistenti e
 * zero allocazioni `Pair` / `Rect` durante il trascinamento.
 */
@Composable
internal fun BindFingerGlow(glow: FingerGlow, press: FluidPressState, reduced: Boolean, bounds: () -> Rect) {
  val region by rememberUpdatedState(bounds)
  androidx.compose.runtime.DisposableEffect(glow, press, reduced) {
    fun sync() {
      if (!press.motion.held) {
        glow.up(press)
      } else {
        val box = region()
        val local = if (reduced) press.origin else press.glow
        glow.down(press, box, box.topLeft + local, reduced)
      }
    }
    val observer = FluidPressState.PressObserver { sync() }
    press.addObserver(observer)
    if (press.motion.held) sync()
    onDispose {
      press.removeObserver(observer)
      glow.up(press)
    }
  }
}

/** La stessa passata Light1/8 per una lastra, per il ponte di un gruppo e per i campi separati. */
internal class FingerGlowPainter {
  private val one = GlassFieldPlan(1)
  private val geometry = GlassSlabGeometry()
  val group = GlassFieldPlan()
  private class Paint(group: Boolean) {
    private val source = if (group) GlassShaderSources.Light8 else GlassShaderSources.Light1
    val shader = RuntimeShaderCacheImpl().obtainEngineShader(source.name, source)
    val brush = shader?.let { ShaderBrush(it.asComposeShader()) }
  }
  private val singlePaint by lazy { Paint(false) }
  private val groupPaint by lazy { Paint(true) }

  fun DrawScope.slab(glow: FingerGlow, dark: Boolean, bounds: Rect, shape: Shape, gel: FluidGlassPressGeometry?) {
    val size = bounds.size
    val pose = gel?.takeIf { it.active }?.pose(size.width, size.height, density)
    glassSlabGeometry(shape, size, this, layoutDirection, size.maxDimension, geometry)
    one.setSlab(size.width, size.height, geometry)
    if (pose != null) growSlab(one.rects, one.radii, pose.growth)
    val margin = if (pose == null) 0f else gel.margin(size.width, size.height, density)
    val drift = pose?.drift ?: Offset.Zero
    // F7.23: la sorgente della luce si sposta con la lastra. Lo shader spegne la luce di una lastra il cui centro esce dal
    // riquadro della sorgente (la maschera `localMask`): con la deriva di F6.1 (al più 0,25 lati) non succedeva mai, con
    // l'elastico (fino a 0,75 lati) il tasto trascinato lontano si spegneva.
    val shiftedBounds = if (drift == Offset.Zero) bounds else bounds.translate(drift)
    field(glow, dark, shiftedBounds, one, pose, margin, sourceShift = drift)
  }

  fun DrawScope.field(glow: FingerGlow, dark: Boolean, bounds: Rect, plan: GlassFieldPlan,
    pose: FluidGelPose? = null, margin: Float = 0f, presence: Float = 1f, sourceShift: Offset = Offset.Zero) {
    val levels = glow.levels
    if (levels.local <= 0f || plan.count == 0 || presence <= 0f) return
    val left = bounds.left
    val top = bounds.top
    val right = bounds.right
    val bottom = bounds.bottom
    val pointX = glow.center.x - left
    val pointY = glow.center.y - top
    val rawSource = glow.source
    val movedLeft = rawSource.left + sourceShift.x
    val movedTop = rawSource.top + sourceShift.y
    val movedRight = rawSource.right + sourceShift.x
    val movedBottom = rawSource.bottom + sourceShift.y
    val reach = FingerGlowLevels.ReachDp * density
    val infLeft = left - margin
    val infTop = top - margin
    val infRight = right + margin
    val infBottom = bottom + margin
    val overlapsSource = infRight > movedLeft && movedRight > infLeft && infBottom > movedTop && movedBottom > infTop
    val overlapsReach = infRight > glow.center.x - reach && glow.center.x + reach > infLeft &&
      infBottom > glow.center.y - reach && glow.center.y + reach > infTop
    if (!overlapsSource && !overlapsReach) return
    val paint = if (plan.pieces == 1) singlePaint else groupPaint
    val shader = paint.shader ?: return
    val brush = paint.brush ?: return
    // Le coordinate sono locali al drawRect, la distanza luminosa è in pixel fisici anche sul gel deformato.
    shader.setFloatUniform("offset", -margin, -margin)
    shader.setFloatUniform("flex", pose?.invXX ?: 1f, pose?.invXY ?: 0f, pose?.invXY ?: 0f, pose?.invYY ?: 1f)
    shader.setFloatUniform("flexCenter", plan.rects[0], plan.rects[1])
    if (plan.pieces == 1) shader.setFloatUniform("gelTip", pose?.tip?.x ?: 0f, pose?.tip?.y ?: 0f)
    else shader.setFloatUniform("pieceSoft", plan.soft)
    shader.setFloatUniform("pieceCount", plan.count.toFloat())
    shader.setFloatUniform("pieceRect", plan.rects)
    shader.setFloatUniform("pieceRadii", plan.radii)
    shader.setFloatUniform("pieceBlend", plan.blend)
    shader.setFloatUniform("pieceSmooth", plan.smooth)
    shader.setFloatUniform("lightPart", 2f)
    shader.setFloatUniform("aa", 1.25f)
    shader.setFloatUniform("rimWidth", 1.6f * density)
    shader.setFloatUniform("glowCenter", pointX, pointY)
    shader.setFloatUniform("glowRadius", reach)
    shader.setFloatUniform("glowFill", levels.fill)
    shader.setFloatUniform("glow", levels.local)
    shader.setFloatUniform("reflexDir", movedLeft - left, movedTop - top)
    shader.setFloatUniform("reflexWidths", movedRight - left, movedBottom - top)
    shader.setFloatUniform("reflexStrength", 0.40f * levels.neighbours)
    val peak = FluidPressGlowTuning.level.peak(dark)
    shader.setFloatUniform("materialize", peak * presence * if (glow.reduced) 0.4f else 1f)
    translate(left - margin, top - margin) {
      drawRect(brush, size = Size(right - left + 2f * margin, bottom - top + 2f * margin))
      glow.onFieldDrawForTesting?.invoke(bounds)
    }
  }
}

private class MutableGlowSize(var size: IntSize = IntSize.Zero)

/** Il tasto autonomo isola il disegno sottostante: un tick della luce ridisegna soltanto la passata finale. */
@Composable
internal fun Modifier.fingerGlowAlone(press: FluidPressState, reduced: Boolean, dark: Boolean,
  shape: Shape, gel: FluidGlassPressGeometry): Modifier {
  val glow = rememberFingerGlow()
  val painter = remember { FingerGlowPainter() }
  val box = remember { MutableGlowSize() }
  BindFingerGlow(glow, press, reduced) { Rect(0f, 0f, box.size.width.toFloat(), box.size.height.toFloat()) }
  return onSizeChanged { box.size = it }.drawWithContent {
    drawContent()
    if (glow.levels.local > 0f) with(painter) { slab(glow, dark, Rect(Offset.Zero, this@drawWithContent.size), shape, gel) }
  }.graphicsLayer()
}
