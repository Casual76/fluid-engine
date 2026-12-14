package dev.antigravity.fluidengine.ui.fluid.action

import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key as identity
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonLook
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidTintedGlassMark
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassContentDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassContentJourney
import dev.antigravity.fluidengine.ui.fluid.GlassContentRole
import dev.antigravity.fluidengine.ui.fluid.GlassContentTiming
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassInk
import dev.antigravity.fluidengine.ui.fluid.GlassInkContent
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidDimmed
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidTintedGlassMark
import dev.antigravity.fluidengine.ui.fluid.glassContentBlurEffect
import dev.antigravity.fluidengine.ui.fluid.glassContentClockStep
import dev.antigravity.fluidengine.ui.fluid.glassContentSmoothstep
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowForward
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTintedGlassActive
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTintedGlassInk
import dev.antigravity.fluidengine.ui.fluid.rememberGlassInk
import dev.antigravity.fluidengine.ui.fluid.resolveFluidGlassButtonLook
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneShape
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneTouch
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * F8.143 · Tasto d'azione asincrona con goccia di vetro che si fonde e si separa (`FluidDropletActionButton`).
 *
 * Implementazione originale nativa Jetpack Compose + campo SDF AGSL dell'engine (`GlassBody8` via
 * `fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`). Coreografia e proporzioni studiate per ispirazione visiva dal
 * riferimento `bilalgursen/liquid-glass` (MIT; nessun codice copiato; vedi `LICENSES/LiquidGlassWeb-F8143.md`).
 *
 * Quattro momenti, un solo campo di vetro:
 *  - `Idle`: capsula con etichetta + goccia rotonda separata a fine riga con icona freccia (o scelta dall'app);
 *  - `Working`: la goccia attraversa il varco con ponte liquido smooth-minimum e si fonde in una capsula unica,
 *    l'etichetta passa in 250 ms a `pendingLabel` e lo spinner (o arco determinato) ruota nello slot dell'icona
 *    senza ricatturare il fondale;
 *  - `Succeeded`: resta fuso; la spunta dell'engine si disegna progressivamente (~480 ms), l'etichetta passa a
 *    `successLabel` e il vetro compie un unico leggero respiro (+3,6%) prima di rilassarsi; `resetAfterMillis` e
 *    `resetKey` riseparano fluidamente la goccia quando l'app lo chiede;
 *  - `Failed`: la goccia si risepara con molla elastica morbida formando e rompendo il collo liquido, l'etichetta
 *    passa a `errorLabel` fino al nuovo tocco, con aptica coerente e pieno rispetto di TalkBack e `reducedMotion`.
 */

// ================================================================================================================
// Profilo, proporzioni e geometria pura (testabili su JVM e condivisi con il banco AGSL)
// ================================================================================================================

/** Le fasi visive del tasto a goccia dopo l'eventuale applicazione di `resetAfterMillis` / `resetKey`. */
internal enum class FluidDropletActionPhase {
  Idle,
  Working,
  Succeeded,
  Failed,
  Cancelled,
}

/** Vero negli stati fusi in una capsula unica (`Working` e `Succeeded`). */
internal val FluidDropletActionPhase.isMerged: Boolean
  get() = this == FluidDropletActionPhase.Working || this == FluidDropletActionPhase.Succeeded

/** Vero quando il tasto accetta un tocco (`Idle`, `Failed`, `Cancelled`). */
internal val FluidDropletActionPhase.acceptsTap: Boolean
  get() = !isMerged

/** Risolve la fase visiva tenendo conto dell'eventuale reset richiesto da `resetAfterMillis` o `resetKey`. Pura. */
internal fun fluidDropletActionPhase(state: FluidActionState, resetApplied: Boolean): FluidDropletActionPhase {
  if (resetApplied) return FluidDropletActionPhase.Idle
  return when (state) {
    FluidActionState.Idle -> FluidDropletActionPhase.Idle
    is FluidActionState.Working -> FluidDropletActionPhase.Working
    FluidActionState.Succeeded -> FluidDropletActionPhase.Succeeded
    FluidActionState.Failed -> FluidDropletActionPhase.Failed
    FluidActionState.Cancelled -> FluidDropletActionPhase.Cancelled
  }
}

/** Evento aptico del cambio di fase del tasto a goccia, o null. Pura. */
internal fun fluidDropletActionHaptic(
  from: FluidDropletActionPhase,
  to: FluidDropletActionPhase,
): FluidHapticEvent? {
  if (from == to) return null
  return when (to) {
    FluidDropletActionPhase.Succeeded -> FluidHapticEvent.Success
    FluidDropletActionPhase.Failed -> FluidHapticEvent.Error
    FluidDropletActionPhase.Cancelled -> FluidHapticEvent.Close
    FluidDropletActionPhase.Idle, FluidDropletActionPhase.Working -> null
  }
}

/** Le misure del tasto a goccia per ciascuna taglia di [FluidGlassSize]. */
@Immutable
internal data class FluidDropletActionMetrics(
  val height: Dp,
  val startPadding: Dp,
  val apartGap: Dp,
  val labelToIconGap: Dp,
  val iconSize: Dp,
  val iconBox: Dp,
  val mergedEndPadding: Dp,
  val nominalBlend: Dp,
  val verticalPadding: Dp = 10.dp,
) {
  companion object {
    fun of(size: FluidGlassSize): FluidDropletActionMetrics = when (size) {
      FluidGlassSize.Compact -> FluidDropletActionMetrics(
        height = 40.dp,
        startPadding = 16.dp,
        apartGap = 8.dp,
        labelToIconGap = 8.dp,
        iconSize = 18.dp,
        iconBox = 20.dp,
        mergedEndPadding = 12.dp,
        nominalBlend = 16.dp,
        verticalPadding = 8.dp,
      )
      FluidGlassSize.Regular -> FluidDropletActionMetrics(
        height = 48.dp,
        startPadding = 20.dp,
        apartGap = 10.dp,
        labelToIconGap = 10.dp,
        iconSize = 20.dp,
        iconBox = 22.dp,
        mergedEndPadding = 14.dp,
        nominalBlend = 18.dp,
        verticalPadding = 10.dp,
      )
      FluidGlassSize.Large -> FluidDropletActionMetrics(
        height = 54.dp,
        startPadding = 24.dp,
        apartGap = 12.dp,
        labelToIconGap = 12.dp,
        iconSize = 22.dp,
        iconBox = 24.dp,
        mergedEndPadding = 16.dp,
        nominalBlend = 20.dp,
        verticalPadding = 12.dp,
      )
    }
  }
}

/** Costanti di movimento e di disegno del tasto a goccia (ispirazione curve: vedi `LICENSES/LiquidGlassWeb-F8143.md`). */
internal object FluidDropletActionProfile {
  /** Scambio rapido dell'etichetta: 250 ms con sfocatura morbida (tempo `quick`). */
  const val LabelSwapMs: Float = 250f
  const val LabelPeakBlur: Float = 0.11f

  /** Disegno progressivo della spunta su `Succeeded`: 480 ms (fascia 400–540 ms). */
  const val CheckDrawMs: Int = 480

  /** Breve pausa al colmo del respiro del vetro su `Succeeded` mentre la spunta si completa, poi rilascio pulito. */
  const val SuccessBreathHoldMs: Long = 320L

  /** Rigonfiamento radiale massimo del vetro su `Succeeded` in frazione dell'altezza (~1,7 dp su 48 dp: sobrio). */
  const val SuccessBreathFraction: Float = 0.036f

  /** Leggero respiro armonico del contenuto insieme al vetro su `Succeeded` (+3,2%). */
  const val SuccessContentScaleGain: Float = 0.032f

  /** Crescita tattile discreta del vetro sotto il dito a riposo (+3,5% per lato). */
  const val PressGrowthFraction: Float = 0.035f

  /** Molla di fusione (`Idle → Working`): rapida e composta, senza rimbalzi nervosi. */
  const val MergeDamping: Float = 0.80f
  const val MergeStiffness: Float = 240f

  /** Molla di separazione (`Failed` / reset): elastica e morbida, con leggero assestamento della goccia. */
  const val SplitDamping: Float = 0.72f
  const val SplitStiffness: Float = 155f

  /** Molla della larghezza dell'etichetta. */
  const val LabelWidthDamping: Float = 0.88f
  const val LabelWidthStiffness: Float = 260f

  /** Molle del respiro unico su `Succeeded`: salita morbida, rilascio calmo senza rimbalzo. */
  const val BreathRiseDamping: Float = 0.78f
  const val BreathRiseStiffness: Float = 220f
  const val BreathRelaxDamping: Float = 0.90f
  const val BreathRelaxStiffness: Float = 140f

  /** Spinner indeterminato: un giro fluido ogni 850 ms, arco 255°, tratto 2,2 dp. */
  const val SpinnerTurnMs: Int = 850
  const val SpinnerSweepDegrees: Float = 255f
  const val SpinnerStrokeDp: Float = 2.2f

  /** Margine extra di disegno del palco vetro attorno al controllo per ombra e respiro senza tagli. */
  val StageBleedMin: Dp = 24.dp

  /** Finestra del ponte liquido in fusione (`0 → 1`) e in separazione (`1 → 0`). */
  const val RestApartThreshold: Float = 0.015f
  const val RestMergedThreshold: Float = 0.995f
  const val MergeNeckFullAt: Float = 0.14f
  const val SplitNeckPinchStart: Float = 0.24f
  const val SplitNeckPinchEnd: Float = 0.06f
}

/**
 * Coordinata del collo liquido (`-1` separati del tutto, `0` soglia di rottura, `+1` menisco pieno tangente ai lobi)
 * in funzione del progresso di fusione [merge] (`0` = separato, `1` = fuso) e del verso [splitting]. Pura.
 */
internal fun fluidDropletActionNeck(merge: Float, splitting: Boolean): Float {
  if (!merge.isFinite() || merge <= FluidDropletActionProfile.RestApartThreshold) return -1f
  if (merge >= FluidDropletActionProfile.RestMergedThreshold && !splitting) return -1f
  return if (!splitting) {
    val rise = glassContentSmoothstep(
      FluidDropletActionProfile.RestApartThreshold,
      FluidDropletActionProfile.MergeNeckFullAt,
      merge,
    )
    -1f + 2f * rise
  } else {
    val hold = glassContentSmoothstep(
      FluidDropletActionProfile.SplitNeckPinchEnd,
      FluidDropletActionProfile.SplitNeckPinchStart,
      merge,
    )
    -1f + 2f * hold
  }
}

/** Geometria risolta in pixel locali del controllo (prima dello scostamento del palco vetro). Pura. */
@Immutable
internal data class FluidDropletActionGeometry(
  val bodyRect: Rect,
  val dropletRect: Rect,
  val singleMergedSlab: Boolean,
  val neck: Float,
  val outerWidth: Float,
  val height: Float,
  val labelLeft: Float,
  val iconCenterX: Float,
  val swellPx: Float,
  val contentScale: Float,
  val isResting: Boolean,
  val bodyCornerRadius: Float = bodyRect.minDimension / 2f,
) {
  /** Riquadro unione effettivo di corpo e goccia (incluso il respiro). */
  val unionBounds: Rect
    get() = if (singleMergedSlab) bodyRect else Rect(
      left = min(bodyRect.left, dropletRect.left),
      top = min(bodyRect.top, dropletRect.top),
      right = max(bodyRect.right, dropletRect.right),
      bottom = max(bodyRect.bottom, dropletRect.bottom),
    )

  /** Costruisce la forma [PhysicsPlaneShape] nello spazio del palco traslato di ([offsetX], [offsetY]). */
  fun toPlaneShape(
    offsetX: Float,
    offsetY: Float,
    nominalBlendPx: Float,
    touch: PhysicsPlaneTouch?,
    motion: Float,
  ): PhysicsPlaneShape {
    val shiftedBody = bodyRect.translate(offsetX, offsetY)
    val bodyRadius = min(shiftedBody.minDimension / 2f, bodyCornerRadius)
    val bodySlab = FluidForm.Slab(
      frame = shiftedBody,
      cornerRadii = FluidCornerRadii.all(bodyRadius),
      smoothing = 0f,
    )
    val slabs = if (singleMergedSlab) {
      listOf(bodySlab)
    } else {
      val shiftedDrop = dropletRect.translate(offsetX, offsetY)
      val dropRadius = shiftedDrop.minDimension / 2f
      listOf(
        bodySlab,
        FluidForm.Slab(
          frame = shiftedDrop,
          cornerRadii = FluidCornerRadii.all(dropRadius),
          smoothing = 0f,
        ),
      )
    }
    return PhysicsPlaneShape(
      slabs = slabs,
      nominalBlend = if (singleMergedSlab) 0f else nominalBlendPx,
      neck = if (singleMergedSlab) -1f else neck,
      pinch = PhysicsPlaneNeckPinch,
      motion = motion,
      resting = isResting,
      touch = touch,
      recipeShortPx = height,
    )
  }
}

/**
 * Calcola la geometria di corpo, goccia, etichetta e icona in pixel locali. Pura e identica fra Compose e banco AGSL.
 *
 * Quando l'etichetta va a capo (es. al 200% su 360 dp, R38 · FY-61), [bodyHeightPx] supera `metrics.height`: il corpo
 * cresce in altezza con raggio d'angolo limitato alla mezza altezza nominale (così il testo su più righe non tocca gli
 * archi laterali) e la goccia circolare resta del diametro nominale centrata verticalmente.
 */
internal fun fluidDropletActionGeometry(
  labelWidthPx: Float,
  metrics: FluidDropletActionMetrics,
  density: Float,
  merge: Float,
  splitting: Boolean,
  swell: Float = 0f,
  pressGrowth: Float = 0f,
  rtl: Boolean = false,
  bodyHeightPx: Float = metrics.height.value * density,
): FluidDropletActionGeometry {
  val safeLabel = if (labelWidthPx.isFinite()) labelWidthPx.coerceAtLeast(0f) else 0f
  val dropD = metrics.height.value * density
  val h = if (bodyHeightPx.isFinite()) max(dropD, bodyHeightPx) else dropD
  val startPad = metrics.startPadding.value * density
  val apartGap = metrics.apartGap.value * density
  val labelToIconGap = metrics.labelToIconGap.value * density
  val iconBox = metrics.iconBox.value * density
  val mergedEndPad = metrics.mergedEndPadding.value * density

  val bodyApartWidth = max(dropD, startPad + safeLabel + startPad)
  val mergedWidth = max(dropD, startPad + safeLabel + labelToIconGap + iconBox + mergedEndPad)

  val safeMerge = if (merge.isFinite()) merge.coerceIn(-0.18f, 1.15f) else 0f
  val clampedMerge = safeMerge.coerceIn(0f, 1f)
  val bodyLerp = glassContentSmoothstep(0.15f, 0.95f, clampedMerge)
  val bodyWidth = lerp(bodyApartWidth, mergedWidth, bodyLerp)

  val dropletLeftApart = bodyApartWidth + apartGap
  val dropletLeftMerged = mergedWidth - dropD
  val dropletLeft = dropletLeftApart + (dropletLeftMerged - dropletLeftApart) * safeMerge
  val dropletRight = dropletLeft + dropD
  val dropletTop = (h - dropD) * 0.5f
  val dropletBottom = dropletTop + dropD

  val outerWidth = max(bodyWidth, dropletRight).coerceAtLeast(dropD)
  val singleMergedSlab = clampedMerge >= FluidDropletActionProfile.RestMergedThreshold && !splitting
  val neck = fluidDropletActionNeck(safeMerge, splitting)

  val safeSwell = if (swell.isFinite()) swell.coerceIn(0f, 1.5f) else 0f
  val safePress = if (pressGrowth.isFinite()) pressGrowth.coerceIn(0f, 1.5f) else 0f
  val swellPx = dropD * (safeSwell * FluidDropletActionProfile.SuccessBreathFraction +
    safePress * FluidDropletActionProfile.PressGrowthFraction)

  val rawBody = Rect(0f, 0f, bodyWidth, h).inflate(swellPx)
  val rawDrop = Rect(dropletLeft, dropletTop, dropletRight, dropletBottom).inflate(swellPx)
  val bodyCornerRadius = min(rawBody.minDimension * 0.5f, dropD * 0.5f + swellPx)

  fun mirror(rect: Rect): Rect = if (!rtl) rect else Rect(
    left = outerWidth - rect.right,
    top = rect.top,
    right = outerWidth - rect.left,
    bottom = rect.bottom,
  )

  val iconCenterApart = dropletLeftApart + dropD / 2f
  val iconCenterMerged = mergedWidth - mergedEndPad - iconBox / 2f
  val iconCenterLtr = iconCenterApart + (iconCenterMerged - iconCenterApart) * safeMerge
  val iconCenterX = if (rtl) outerWidth - iconCenterLtr else iconCenterLtr
  val labelLeft = if (rtl) outerWidth - startPad - safeLabel else startPad

  val isResting = singleMergedSlab ||
    (abs(safeMerge) <= FluidDropletActionProfile.RestApartThreshold && neck <= -0.999f)

  val contentScale = 1f + safeSwell * FluidDropletActionProfile.SuccessContentScaleGain +
    safePress * FluidDropletActionProfile.PressGrowthFraction

  return FluidDropletActionGeometry(
    bodyRect = mirror(rawBody),
    dropletRect = mirror(rawDrop),
    singleMergedSlab = singleMergedSlab,
    neck = neck,
    outerWidth = outerWidth,
    height = h,
    labelLeft = labelLeft,
    iconCenterX = iconCenterX,
    swellPx = swellPx,
    contentScale = contentScale,
    isResting = isResting,
    bodyCornerRadius = bodyCornerRadius,
  )
}

/**
 * Calcola il descrittore di stato TalkBack per il tasto a goccia.
 * Restituisce la coppia `(contentDescription, stateDescription)`. Pura.
 */
internal fun fluidDropletActionSemantics(
  phase: FluidDropletActionPhase,
  label: String,
  pendingLabel: String,
  successLabel: String,
  errorLabel: String,
  cancelledLabel: String?,
  labels: FluidActionLabels,
  progress: Float?,
  paused: Boolean,
): Pair<String, String?> {
  val spokenProgress = if (phase == FluidDropletActionPhase.Working) {
    fluidActionSpokenProgress(progress, labels, paused)
  } else {
    null
  }
  return fluidDropletActionSemanticsSpoken(
    phase = phase,
    label = label,
    pendingLabel = pendingLabel,
    successLabel = successLabel,
    errorLabel = errorLabel,
    cancelledLabel = cancelledLabel,
    labels = labels,
    spokenProgress = spokenProgress,
    paused = paused,
  )
}

internal fun fluidDropletActionSemanticsSpoken(
  phase: FluidDropletActionPhase,
  label: String,
  pendingLabel: String,
  successLabel: String,
  errorLabel: String,
  cancelledLabel: String?,
  labels: FluidActionLabels,
  spokenProgress: String?,
  paused: Boolean,
): Pair<String, String?> {
  val fallbackWords = labels.send
  return when (phase) {
    FluidDropletActionPhase.Idle -> label to null
    FluidDropletActionPhase.Working -> {
      val name = pendingLabel
      val status = when {
        spokenProgress != null -> if (paused) "${fallbackWords.paused}, $spokenProgress" else spokenProgress
        paused -> fallbackWords.paused
        pendingLabel == label -> fallbackWords.working
        else -> null
      }
      name to status
    }
    FluidDropletActionPhase.Succeeded -> {
      val status = if (successLabel == label) fallbackWords.succeeded else null
      successLabel to status
    }
    FluidDropletActionPhase.Failed -> {
      val status = if (errorLabel == label) fallbackWords.failed else null
      errorLabel to status
    }
    FluidDropletActionPhase.Cancelled -> {
      val name = cancelledLabel ?: label
      val status = if (cancelledLabel == null || cancelledLabel == label) fallbackWords.cancelled else null
      name to status
    }
  }
}

// ================================================================================================================
// Componibili pubblici
// ================================================================================================================

/**
 * Tasto d'azione asincrona con **goccia laterale di vetro che si fonde e si separa fluidamente dal corpo**
 * (Ondata C · P7, F8.143).
 *
 * - **A riposo (`Idle`):** capsula di vetro con [label] + goccia circolare separata con [icon] (di serie una freccia).
 * - **In esecuzione (`Working`):** la goccia si fonde nel corpo attraverso un ponte liquido smooth-minimum nel campo
 *   AGSL dell'engine (`GlassBody8`), l'etichetta passa a [pendingLabel] in 250 ms e lo spinner (o arco di progresso)
 *   gira nello slot dell'icona senza ricatturare il fondale.
 * - **Esito riuscito (`Succeeded`):** resta fuso nel corpo unico; una spunta progressiva si disegna fluida (~480 ms),
 *   l'etichetta passa a [successLabel] e il vetro fa un unico leggero respiro prima di rilassarsi. Con
 *   [resetAfterMillis] o al cambio di [resetKey] la goccia si risepara fluidamente tornando a riposo.
 * - **Errore (`Failed`):** la goccia si risepara con molla elastica morbida e l'etichetta mostra [errorLabel] fino al
 *   nuovo tocco, con aptica coerente e pieno supporto TalkBack (`LiveRegionMode`, `stateDescription`) e `reducedMotion`.
 * - **Scala testo fino al 200% (R38 · FY-61):** su una riga mantiene la capsula classica da `40 / 48 / 54 dp`; quando
 *   la larghezza disponibile è stretta (es. 360 dp al 200%) l'etichetta va a capo in modo pulito senza ellissi e la
 *   capsula cresce in altezza mantenendo la goccia centrata verticalmente (LTR e RTL).
 *
 * Lo stato resta dell'app ([state]): la rotazione non azzera il flusso e il componente si integra con
 * [rememberFluidActionRunner] o con qualunque `ViewModel`.
 *
 * @param label etichetta a riposo (e nome accessibile di base).
 * @param state stato corrente dell'azione ([FluidActionState]).
 * @param onClick invocato al tocco quando il tasto è pronto (`Idle`, `Failed`, `Cancelled` o dopo un reset).
 * @param pendingLabel etichetta mentre l'azione è in corso; di serie [label].
 * @param successLabel etichetta a esito riuscito; di serie [label].
 * @param errorLabel etichetta dopo un fallimento, fino al nuovo tocco; di serie [label].
 * @param icon icona nella goccia a riposo; di serie [FluidIcons.ArrowForward] (specchiata in RTL).
 * @param resetAfterMillis millisecondi di attesa dopo `Succeeded` prima di riseparare automaticamente la goccia.
 *   `0L` (di serie) mantiene il tasto fuso finché l'app cambia [state] o [resetKey].
 * @param resetKey cambiare questo valore riporta fluidamente il tasto a riposo (la goccia si risepara) e chiama [onReset].
 * @param onReset avviso facoltativo quando [resetAfterMillis] scade o [resetKey] cambia, così l'app può sincronizzare
 *   il proprio stato (ad es. `runner.reset()`).
 */
@Composable
fun FluidDropletActionButton(
  label: String,
  state: FluidActionState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  pendingLabel: String = label,
  successLabel: String = label,
  errorLabel: String = label,
  icon: ImageVector = FluidIcons.ArrowForward,
  resetAfterMillis: Long = 0L,
  resetKey: Any? = null,
  onReset: (() -> Unit)? = null,
  enabled: Boolean = true,
  style: FluidGlassButtonStyle = LocalFluidGlassButtonStyle.current,
  size: FluidGlassSize = LocalFluidGlassSize.current,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
) {
  FluidDropletActionButtonCore(
    label = label,
    pendingLabel = pendingLabel,
    successLabel = successLabel,
    errorLabel = errorLabel,
    cancelledLabel = null,
    state = state,
    onClick = onClick,
    icon = icon,
    resetAfterMillis = resetAfterMillis,
    resetKey = resetKey,
    onReset = onReset,
    enabled = enabled,
    style = style,
    size = size,
    backdrop = backdrop,
    modifier = modifier,
  )
}

/**
 * [FluidDropletActionButton] collegato a un [FluidActionPreset]: eredita automaticamente le parole localizzate
 * ([LocalFluidActionLabels]) per riposo, lavoro, esito riuscito, errore e annullamento, consentendo di personalizzare
 * qualsiasi etichetta o l'icona della goccia.
 */
@Composable
fun FluidDropletActionButton(
  preset: FluidActionPreset,
  state: FluidActionState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  label: String? = null,
  pendingLabel: String? = null,
  successLabel: String? = null,
  errorLabel: String? = null,
  icon: ImageVector = FluidIcons.ArrowForward,
  resetAfterMillis: Long = 0L,
  resetKey: Any? = null,
  onReset: (() -> Unit)? = null,
  enabled: Boolean = true,
  style: FluidGlassButtonStyle = LocalFluidGlassButtonStyle.current,
  size: FluidGlassSize = LocalFluidGlassSize.current,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
) {
  val words = preset.wordsIn(LocalFluidActionLabels.current)
  val baseLabel = label ?: words.idle
  FluidDropletActionButtonCore(
    label = baseLabel,
    pendingLabel = pendingLabel ?: words.working,
    successLabel = successLabel ?: words.succeeded,
    errorLabel = errorLabel ?: words.failed,
    cancelledLabel = words.cancelled,
    state = state,
    onClick = onClick,
    icon = icon,
    resetAfterMillis = resetAfterMillis,
    resetKey = resetKey,
    onReset = onReset,
    enabled = enabled,
    style = style,
    size = size,
    backdrop = backdrop,
    modifier = modifier,
  )
}

// ================================================================================================================
// Nucleo di composizione e resa
// ================================================================================================================

private object DropletStageSlot
private object DropletContentSlot

@Stable
private class DropletShapeCache {
  private var lastOuterW = Float.NaN
  private var lastHeight = Float.NaN
  private var lastBodyH = Float.NaN
  private var lastBleed = Float.NaN
  private var lastMerge = Float.NaN
  private var lastSplitting = false
  private var lastSwell = Float.NaN
  private var lastPress = Float.NaN
  private var lastTouchX = Float.NaN
  private var lastTouchY = Float.NaN
  private var lastRtl = false
  private var lastLabelW = Float.NaN
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(
    labelWidthPx: Float,
    bodyHeightPx: Float,
    metrics: FluidDropletActionMetrics,
    density: Float,
    bleedPx: Float,
    merge: Float,
    splitting: Boolean,
    swell: Float,
    pressProgress: Float,
    touchX: Float,
    touchY: Float,
    rtl: Boolean,
    reducedMotion: Boolean,
  ): PhysicsPlaneShape {
    val cached = lastShape
    val effectivePress = if (reducedMotion) pressProgress * 0.4f else pressProgress
    val effectiveSwell = if (reducedMotion) 0f else swell
    val geometry = fluidDropletActionGeometry(
      labelWidthPx = labelWidthPx,
      metrics = metrics,
      density = density,
      merge = merge,
      splitting = splitting,
      swell = effectiveSwell,
      pressGrowth = effectivePress,
      rtl = rtl,
      bodyHeightPx = bodyHeightPx,
    )
    if (cached != null &&
      lastOuterW == geometry.outerWidth &&
      lastHeight == geometry.height &&
      lastBodyH == bodyHeightPx &&
      lastBleed == bleedPx &&
      lastMerge == merge &&
      lastSplitting == splitting &&
      lastSwell == effectiveSwell &&
      lastPress == effectivePress &&
      sameFloat(lastTouchX, touchX) &&
      sameFloat(lastTouchY, touchY) &&
      lastRtl == rtl &&
      lastLabelW == labelWidthPx
    ) {
      return cached
    }
    val touch = if (effectivePress > 0.001f) {
      PhysicsPlaneTouch(
        amount = effectivePress.fastCoerceIn(0f, 1f),
        x = if (touchX.isFinite()) touchX + bleedPx else Float.NaN,
        y = if (touchY.isFinite()) touchY + bleedPx else Float.NaN,
        fill = 0f,
      )
    } else null
    val motion = if (reducedMotion || geometry.isResting) 0f else {
      val clamped = merge.coerceIn(0f, 1f)
      (4f * clamped * (1f - clamped)).coerceIn(0f, 1f) * 0.45f
    }
    val built = geometry.toPlaneShape(
      offsetX = bleedPx,
      offsetY = bleedPx,
      nominalBlendPx = metrics.nominalBlend.value * density,
      touch = touch,
      motion = motion,
    )
    lastOuterW = geometry.outerWidth
    lastHeight = geometry.height
    lastBodyH = bodyHeightPx
    lastBleed = bleedPx
    lastMerge = merge
    lastSplitting = splitting
    lastSwell = effectiveSwell
    lastPress = effectivePress
    lastTouchX = touchX
    lastTouchY = touchY
    lastRtl = rtl
    lastLabelW = labelWidthPx
    lastShape = built
    return built
  }

  private fun sameFloat(a: Float, b: Float): Boolean =
    (a.isNaN() && b.isNaN()) || a == b
}

private const val DropletBoundsSettled = 0
private const val DropletBoundsPending = 1
private const val DropletBoundsRunning = 2

/**
 * Cache di misura e transizione fluida `(labelWidthPx, bodyHeightPx)` per [FluidDropletActionButton]:
 *  - quando l'etichetta sta su una riga mantiene identica larghezza e altezza nominale;
 *  - su schermi stretti o al 200% (`FY-61`) misura l'a capo pulito entro lo spazio reale del corpo e fa crescere
 *    l'altezza della capsula senza salti al fotogramma zero né allocazioni a riposo.
 */
@Stable
private class DropletLabelBoundsState(
  initialWidthPx: Float,
  initialHeightPx: Float,
) {
  private var initialized = false
  private var cachedText: String? = null
  private var cachedStyle: TextStyle? = null
  private var cachedMaxWidthPx: Int = -1
  private var cachedMinBodyH: Float = Float.NaN
  private var cachedVertPad: Float = Float.NaN
  private var cachedFontScale: Float = Float.NaN
  private var cachedDensity: Float = Float.NaN
  private var cachedLayoutDirection: LayoutDirection? = null
  private var cachedMeasurer: TextMeasurer? = null
  private var cachedWidthPx: Float = initialWidthPx
  private var cachedBodyHeightPx: Float = initialHeightPx
  private val layerWidths = HashMap<String, Int>()

  var fromW: Float = initialWidthPx
  var toW: Float = initialWidthPx
  var fromH: Float = initialHeightPx
  var toH: Float = initialHeightPx
  var animStage: Int = DropletBoundsSettled
  var liveBodySlotWidthPx: Int = Int.MAX_VALUE
  var activeMaxBudgetPx: Int = Int.MAX_VALUE
  var lastGeoLabelW: Float = initialWidthPx
  var lastGeoBodyH: Float = initialHeightPx

  val needsAnimation: Boolean get() = animStage == DropletBoundsPending

  fun markLabelChanged(progress: Float, reducedMotion: Boolean) {
    val curW = currentWidth(progress, reducedMotion)
    val curH = currentHeight(progress, reducedMotion)
    fromW = curW
    fromH = curH
    animStage = if (reducedMotion) DropletBoundsSettled else DropletBoundsPending
  }

  fun beginAnimation() {
    animStage = DropletBoundsRunning
  }

  fun finishAnimation() {
    fromW = toW
    fromH = toH
    animStage = DropletBoundsSettled
  }

  fun layerWidthFor(key: String, fallbackWidthPx: Int): Int {
    val budget = activeMaxBudgetPx.coerceAtLeast(1)
    return (layerWidths[key] ?: fallbackWidthPx).coerceIn(1, budget)
  }

  fun retainLayerWidths(activeKeys: Set<String>) {
    layerWidths.keys.retainAll(activeKeys)
  }

  fun updateTarget(
    text: String,
    style: TextStyle,
    maxWidthPx: Int,
    measurer: TextMeasurer,
    minBodyHeightPx: Float,
    verticalPadPx: Float,
    fontScale: Float,
    density: Float,
    layoutDirection: LayoutDirection,
  ) {
    val safeMax = maxWidthPx.coerceAtLeast(1)
    val configChanged = cachedFontScale != fontScale ||
      cachedDensity != density ||
      cachedLayoutDirection != layoutDirection ||
      cachedStyle != style ||
      cachedMeasurer !== measurer
    if (configChanged) {
      layerWidths.clear()
    }
    if (configChanged ||
      cachedText != text ||
      cachedMaxWidthPx != safeMax ||
      cachedMinBodyH != minBodyHeightPx ||
      cachedVertPad != verticalPadPx
    ) {
      val singleLine = measurer.measure(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
      )
      val resolvedW: Float
      val resolvedTextH: Float
      if (singleLine.size.width <= safeMax) {
        resolvedW = singleLine.size.width.toFloat()
        resolvedTextH = singleLine.size.height.toFloat()
      } else {
        val wrapped = measurer.measure(
          text = text,
          style = style,
          maxLines = Int.MAX_VALUE,
          softWrap = true,
          constraints = Constraints(maxWidth = safeMax),
        )
        var maxLineW = 0f
        for (i in 0 until wrapped.lineCount) {
          maxLineW = max(maxLineW, wrapped.getLineRight(i) - wrapped.getLineLeft(i))
        }
        val candidateW = min(safeMax, ceil(maxLineW).toInt() + 1).coerceAtLeast(1)
        val tight = if (candidateW < safeMax && wrapped.lineCount > 0) {
          measurer.measure(
            text = text,
            style = style,
            maxLines = Int.MAX_VALUE,
            softWrap = true,
            constraints = Constraints(maxWidth = candidateW),
          )
        } else {
          null
        }
        if (tight != null && tight.lineCount == wrapped.lineCount && !tight.didOverflowHeight) {
          resolvedW = candidateW.toFloat()
          resolvedTextH = tight.size.height.toFloat()
        } else {
          resolvedW = min(safeMax.toFloat(), wrapped.size.width.toFloat())
          resolvedTextH = wrapped.size.height.toFloat()
        }
      }
      cachedText = text
      cachedStyle = style
      cachedMaxWidthPx = safeMax
      cachedMinBodyH = minBodyHeightPx
      cachedVertPad = verticalPadPx
      cachedFontScale = fontScale
      cachedDensity = density
      cachedLayoutDirection = layoutDirection
      cachedMeasurer = measurer
      cachedWidthPx = resolvedW
      cachedBodyHeightPx = max(minBodyHeightPx, resolvedTextH + verticalPadPx * 2f)
    }

    layerWidths[text] = ceil(cachedWidthPx).toInt().coerceIn(1, safeMax)
    toW = cachedWidthPx
    toH = cachedBodyHeightPx
    if (!initialized || configChanged || animStage == DropletBoundsSettled) {
      initialized = true
      fromW = toW
      fromH = toH
      if (configChanged) animStage = DropletBoundsSettled
    }
  }

  fun currentWidth(progress: Float, reducedMotion: Boolean): Float = when {
    reducedMotion || animStage == DropletBoundsSettled -> toW
    animStage == DropletBoundsPending -> fromW
    else -> lerp(fromW, toW, progress.coerceIn(0f, 1f))
  }

  fun currentHeight(progress: Float, reducedMotion: Boolean): Float = when {
    reducedMotion || animStage == DropletBoundsSettled -> toH
    animStage == DropletBoundsPending -> fromH
    else -> lerp(fromH, toH, progress.coerceIn(0f, 1f))
  }
}

@Composable
private fun FluidDropletActionButtonCore(
  label: String,
  pendingLabel: String,
  successLabel: String,
  errorLabel: String,
  cancelledLabel: String?,
  state: FluidActionState,
  onClick: () -> Unit,
  icon: ImageVector,
  resetAfterMillis: Long,
  resetKey: Any?,
  onReset: (() -> Unit)?,
  enabled: Boolean,
  style: FluidGlassButtonStyle,
  size: FluidGlassSize,
  backdrop: GlassBackdropState,
  modifier: Modifier,
) {
  val metrics = remember(size) { FluidDropletActionMetrics.of(size) }
  val policy = LocalFluidMotionPolicy.current
  val reducedMotion = policy.reducedMotion
  val density = LocalDensity.current
  val layoutDirection = LocalLayoutDirection.current
  val rtl = layoutDirection == LayoutDirection.Rtl
  val haptics = LocalFluidHaptics.current
  val labels = LocalFluidActionLabels.current

  // --- Stato reset (`resetKey` e `resetAfterMillis`) ---
  var resetApplied by remember { mutableStateOf(false) }
  var resetGeneration by remember { mutableIntStateOf(0) }
  val lastState = remember { arrayOf<FluidActionState>(state) }
  if (lastState[0] != state) {
    lastState[0] = state
    resetApplied = false
  }
  val lastResetKey = remember { arrayOf(resetKey) }
  LaunchedEffect(resetKey) {
    if (lastResetKey[0] != resetKey) {
      lastResetKey[0] = resetKey
      if (state != FluidActionState.Idle) {
        resetApplied = true
        resetGeneration++
        onReset?.invoke()
      }
    }
  }
  val phase = fluidDropletActionPhase(state, resetApplied)

  LaunchedEffect(phase, resetAfterMillis, resetGeneration) {
    if (phase == FluidDropletActionPhase.Succeeded && resetAfterMillis > 0L) {
      delay(resetAfterMillis)
      resetApplied = true
      onReset?.invoke()
    }
  }

  // --- Avanzamento determinato (letto solo in fase di disegno: 0 ricomposizioni, 0 ricatture) ---
  val working = state as? FluidActionState.Working
  val paused = working?.paused == true
  val progressHolder = remember { FluidActionProgress() }
  val heldProgress = remember(paused, working?.progress != null) {
    if (paused) Snapshot.withoutReadObservation {
      val live = working?.progress?.invoke()
      if (live != null && live.isFinite()) live.coerceIn(0f, 1f) else progressHolder.value.floatValue
    } else null
  }
  if (working?.progress != null) {
    progressHolder.source = if (heldProgress == null) working.progress else remember(heldProgress) { { heldProgress } }
  } else {
    progressHolder.source = null
  }
  val hasDeterminateProgress = phase == FluidDropletActionPhase.Working && working?.progress != null
  if (hasDeterminateProgress && !paused) {
    val source = progressHolder.source
    LaunchedEffect(progressHolder, source) {
      if (source == null) return@LaunchedEffect
      while (true) {
        val v = source()
        progressHolder.value.floatValue = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
        withInfiniteAnimationFrameNanos { }
      }
    }
  }

  // --- Aptica coerente (un evento per cambio fase) ---
  val lastPhaseForHaptic = remember { arrayOf(phase) }
  LaunchedEffect(phase) {
    val previous = lastPhaseForHaptic[0]
    lastPhaseForHaptic[0] = phase
    fluidDropletActionHaptic(previous, phase)?.let(haptics::play)
  }

  // --- Molle: fusione/separazione della goccia, respiro del vetro su Succeeded, spunta progressiva ---
  val targetMerged = phase.isMerged
  val mergeAnim = remember { Animatable(if (targetMerged) 1f else 0f) }
  var splitting by remember { mutableStateOf(false) }
  LaunchedEffect(targetMerged, reducedMotion) {
    val target = if (targetMerged) 1f else 0f
    if (reducedMotion) {
      splitting = false
      mergeAnim.snapTo(target)
    } else {
      splitting = !targetMerged && mergeAnim.value > FluidDropletActionProfile.RestApartThreshold
      val spec = if (targetMerged) {
        FluidMotion.tuned<Float>(FluidDropletActionProfile.MergeDamping, FluidDropletActionProfile.MergeStiffness)
      } else {
        FluidMotion.tuned<Float>(FluidDropletActionProfile.SplitDamping, FluidDropletActionProfile.SplitStiffness)
      }
      mergeAnim.animateTo(target, spec)
      splitting = false
    }
  }

  val breathAnim = remember { Animatable(0f) }
  val checkReveal = remember { Animatable(if (phase == FluidDropletActionPhase.Succeeded) 1f else 0f) }
  val prevPhaseForMotion = remember { arrayOf(phase) }
  LaunchedEffect(phase, reducedMotion) {
    val previous = prevPhaseForMotion[0]
    prevPhaseForMotion[0] = phase
    if (phase == FluidDropletActionPhase.Succeeded) {
      if (reducedMotion) {
        checkReveal.snapTo(1f)
        breathAnim.snapTo(0f)
      } else if (previous != FluidDropletActionPhase.Succeeded) {
        checkReveal.snapTo(0f)
        checkReveal.animateTo(1f, FluidMotion.fadeIn(FluidDropletActionProfile.CheckDrawMs))
      } else {
        checkReveal.snapTo(1f)
      }
    } else {
      checkReveal.snapTo(0f)
      if (breathAnim.value > 0f) {
        if (reducedMotion) breathAnim.snapTo(0f)
        else breathAnim.animateTo(
          0f,
          FluidMotion.tuned(FluidDropletActionProfile.BreathRelaxDamping, FluidDropletActionProfile.BreathRelaxStiffness),
        )
      }
    }
  }
  val prevPhaseForBreath = remember { arrayOf(phase) }
  LaunchedEffect(phase, reducedMotion) {
    val previous = prevPhaseForBreath[0]
    prevPhaseForBreath[0] = phase
    if (phase == FluidDropletActionPhase.Succeeded && previous != FluidDropletActionPhase.Succeeded && !reducedMotion) {
      breathAnim.animateTo(
        1f,
        FluidMotion.tuned(FluidDropletActionProfile.BreathRiseDamping, FluidDropletActionProfile.BreathRiseStiffness),
      )
      delay(FluidDropletActionProfile.SuccessBreathHoldMs)
      breathAnim.animateTo(
        0f,
        FluidMotion.tuned(FluidDropletActionProfile.BreathRelaxDamping, FluidDropletActionProfile.BreathRelaxStiffness),
      )
    } else if (reducedMotion) {
      breathAnim.snapTo(0f)
    }
  }

  // --- Etichetta corrente e larghezza animata ---
  val visibleLabel = when (phase) {
    FluidDropletActionPhase.Idle -> label
    FluidDropletActionPhase.Working -> pendingLabel
    FluidDropletActionPhase.Succeeded -> successLabel
    FluidDropletActionPhase.Failed -> errorLabel
    FluidDropletActionPhase.Cancelled -> cancelledLabel ?: label
  }
  val labelStyle = (if (size == FluidGlassSize.Compact) {
    MaterialTheme.typography.bodyMedium
  } else {
    MaterialTheme.typography.bodyLarge
  }).copy(fontWeight = FontWeight.SemiBold)

  val textMeasurer = rememberTextMeasurer()
  val minBodyHeightPx = with(density) { metrics.height.toPx() }
  val verticalPadPx = with(density) { metrics.verticalPadding.toPx() }
  val apartChromePx = with(density) { (metrics.startPadding * 2 + metrics.apartGap + metrics.height).toPx() }
  val mergedChromePx = with(density) { (metrics.startPadding + metrics.labelToIconGap + metrics.iconBox + metrics.mergedEndPadding).toPx() }
  val boundsAnim = remember { Animatable(1f) }
  val boundsState = remember {
    val initial = textMeasurer.measure(visibleLabel, labelStyle, maxLines = 1, softWrap = false)
    DropletLabelBoundsState(
      initialWidthPx = initial.size.width.toFloat(),
      initialHeightPx = max(minBodyHeightPx, initial.size.height.toFloat() + verticalPadPx * 2f),
    )
  }
  val lastComposedLabel = remember { arrayOf(visibleLabel) }
  if (lastComposedLabel[0] != visibleLabel) {
    lastComposedLabel[0] = visibleLabel
    boundsState.markLabelChanged(boundsAnim.value, reducedMotion)
  }
  LaunchedEffect(visibleLabel, reducedMotion) {
    if (boundsState.needsAnimation) {
      if (reducedMotion) {
        boundsState.finishAnimation()
        boundsAnim.snapTo(1f)
      } else {
        boundsAnim.snapTo(0f)
        boundsState.beginAnimation()
        boundsAnim.animateTo(
          1f,
          FluidMotion.tuned(FluidDropletActionProfile.LabelWidthDamping, FluidDropletActionProfile.LabelWidthStiffness),
        )
        boundsState.finishAnimation()
      }
    }
  }

  // --- Stile vetro e inchiostro adattivo ---
  val baseTint = GlassDefaults.controlTint()
  val accent = MaterialTheme.colorScheme.primary
  val tintedActive = style.isProminent && rememberFluidTintedGlassActive()
  val look = remember(style, baseTint, accent, tintedActive) {
    resolveFluidGlassButtonLook(style, baseTint, accent, tintedActive)
  }
  val ink = rememberGlassInk()
  val themeInk = MaterialTheme.colorScheme.onSurface
  val errorColor = MaterialTheme.colorScheme.error

  // --- Pressione e tocco ---
  val press = rememberFluidPressState(FluidPressFeedback.Expand)
  val interactive = enabled && phase.acceptsTap
  val tap: () -> Unit = {
    if (interactive) {
      resetApplied = false
      onClick()
    }
  }

  // --- Semantica TalkBack (nodo singolo, LiveRegion fuori da Idle, stateDescription per progresso/esito) ---
  // Il passo del 25% sta DENTRO derivedStateOf così l'avanzamento continuo ricompone 4 volte, mai a ogni fotogramma.
  val spokenProgress by remember(progressHolder, labels, hasDeterminateProgress, paused) {
    derivedStateOf {
      if (hasDeterminateProgress) fluidActionSpokenProgress(progressHolder.read(), labels, paused) else null
    }
  }
  val (spokenName, spokenStatus) = fluidDropletActionSemanticsSpoken(
    phase = phase,
    label = label,
    pendingLabel = pendingLabel,
    successLabel = successLabel,
    errorLabel = errorLabel,
    cancelledLabel = cancelledLabel,
    labels = labels,
    spokenProgress = spokenProgress,
    paused = paused,
  )
  val semanticsModifier = Modifier.clearAndSetSemantics {
    role = Role.Button
    contentDescription = spokenName
    if (spokenStatus != null) stateDescription = spokenStatus
    if (phase != FluidDropletActionPhase.Idle) liveRegion = LiveRegionMode.Polite
    if (interactive) {
      this.onClick(action = { tap(); true })
    } else {
      disabled()
    }
  }

  // --- Stato Fluid-physics per il campo SDF a due pezzi (corpo + goccia) ---
  val shadowReachDp = remember { glassTravelShadowReachDp(GlassDefaults.buttonOptics()) }
  val bleedDp = remember(shadowReachDp) {
    max(FluidDropletActionProfile.StageBleedMin.value, shadowReachDp + 8f).dp
  }
  val bleedPx = with(density) { bleedDp.toPx() }
  val shapeCache = remember { DropletShapeCache() }
  val initialShape = remember(density, size) {
    val g = fluidDropletActionGeometry(
      labelWidthPx = boundsState.lastGeoLabelW,
      metrics = metrics,
      density = density.density,
      merge = if (targetMerged) 1f else 0f,
      splitting = false,
      rtl = rtl,
      bodyHeightPx = boundsState.lastGeoBodyH,
    )
    g.toPlaneShape(bleedPx, bleedPx, metrics.nominalBlend.value * density.density, touch = null, motion = 0f)
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      val touchPos = press.glow
      shapeCache.shape(
        labelWidthPx = boundsState.lastGeoLabelW,
        bodyHeightPx = boundsState.lastGeoBodyH,
        metrics = metrics,
        density = density.density,
        bleedPx = bleedPx,
        merge = mergeAnim.value,
        splitting = splitting,
        swell = breathAnim.value,
        pressProgress = if (interactive) press.progress.fastCoerceIn(0f, 1f) else 0f,
        touchX = if (touchPos.isSpecified) touchPos.x else Float.NaN,
        touchY = if (touchPos.isSpecified) touchPos.y else Float.NaN,
        rtl = rtl,
        reducedMotion = reducedMotion,
      )
    },
    progress = { 1f },
  )

  val touchTargetMinPx = with(density) { FluidMetrics.TouchTarget.roundToPx() }
  val pressModifier = if (interactive) {
    Modifier.fluidPressable(
      onClick = tap,
      enabled = true,
      role = Role.Button,
      haptic = FluidHapticEvent.Tap,
      pressState = press,
      grip = FluidPressGrip.HoldsFinger,
    )
  } else {
    Modifier
  }

  Box(
    modifier = modifier
      .fluidDimmed(enabled, 0.38f)
      .then(semanticsModifier)
      .then(pressModifier),
    contentAlignment = Alignment.Center,
  ) {
    Layout(
      content = {
        // 1. Superficie vetro SDF (fratello separato dal contenuto -> 0 ricatture durante lo spinner!)
        if (look.glassless) {
          DropletGlasslessSurface(
            modifier = Modifier.layoutId(DropletStageSlot),
            fill = look.fill,
            bleedPx = bleedPx,
            geometry = {
              fluidDropletActionGeometry(
                labelWidthPx = boundsState.lastGeoLabelW,
                metrics = metrics,
                density = density.density,
                merge = mergeAnim.value,
                splitting = splitting,
                swell = if (reducedMotion) 0f else breathAnim.value,
                pressGrowth = if (interactive) press.progress.fastCoerceIn(0f, 1f) else 0f,
                rtl = rtl,
                bodyHeightPx = boundsState.lastGeoBodyH,
              )
            },
          )
        } else {
          val markModifier = if (look.tintedAccent.isSpecified) {
            Modifier.fluidTintedGlassMark(FluidTintedGlassMark(painted = false, liquid = true))
          } else {
            Modifier
          }
          Box(
            Modifier
              .layoutId(DropletStageSlot)
              .then(markModifier)
              .fluidPhysicsSurfaceInked(
                state = physicsState,
                backdrop = backdrop,
                tint = look.tint,
                role = GlassRole.Interactive,
                optics = GlassDefaults.buttonOptics(),
                pressState = null,
                ink = if (look.ink.isSpecified) null else ink,
                variant = look.variant,
                planeJourney = false,
              ),
          )
        }

        // 2. Contenuto opaco sopra il vetro (etichetta con scambio rapido 250 ms + icona/spinner/spunta)
        Box(Modifier.layoutId(DropletContentSlot).clipToBounds()) {
          DropletButtonInk(look, ink, themeInk) {
            val baseInk = LocalContentColor.current
            val effectiveInk = if (phase == FluidDropletActionPhase.Failed && !look.prominent && !look.fill.isSpecified) {
              errorColor
            } else {
              baseInk
            }
            CompositionLocalProvider(LocalContentColor provides effectiveInk) {
              DropletContentOverlay(
                visibleLabel = visibleLabel,
                labelStyle = labelStyle,
                phase = phase,
                icon = icon,
                progress = progressHolder,
                hasDeterminateProgress = hasDeterminateProgress,
                paused = paused,
                checkReveal = checkReveal.asState(),
                metrics = metrics,
                reducedMotion = reducedMotion,
                rtl = rtl,
                boundsState = boundsState,
                geometry = {
                  fluidDropletActionGeometry(
                    labelWidthPx = boundsState.lastGeoLabelW,
                    metrics = metrics,
                    density = density.density,
                    merge = mergeAnim.value,
                    splitting = splitting,
                    swell = if (reducedMotion) 0f else breathAnim.value,
                    pressGrowth = if (interactive) press.progress.fastCoerceIn(0f, 1f) else 0f,
                    rtl = rtl,
                    bodyHeightPx = boundsState.lastGeoBodyH,
                  )
                },
              )
            }
          }
        }
      },
    ) { measurables, constraints ->
      val layoutMerge = mergeAnim.value.coerceIn(0f, 1f)
      val targetChromePx = if (targetMerged) mergedChromePx else apartChromePx
      val maxLabelBudgetPx = if (constraints.hasBoundedWidth) {
        max(1, constraints.maxWidth - ceil(targetChromePx).toInt())
      } else {
        Int.MAX_VALUE
      }
      boundsState.updateTarget(
        text = visibleLabel,
        style = labelStyle,
        maxWidthPx = maxLabelBudgetPx,
        measurer = textMeasurer,
        minBodyHeightPx = minBodyHeightPx,
        verticalPadPx = verticalPadPx,
        fontScale = density.fontScale,
        density = density.density,
        layoutDirection = layoutDirection,
      )
      val animP = boundsAnim.value
      val liveLabelW = boundsState.currentWidth(animP, reducedMotion)
      val liveBodyH = boundsState.currentHeight(animP, reducedMotion)
      val frameChromePx = lerp(apartChromePx, mergedChromePx, layoutMerge)
      val geoLabelW = if (constraints.hasBoundedWidth) {
        min(liveLabelW, max(1f, constraints.maxWidth - frameChromePx))
      } else {
        liveLabelW
      }
      boundsState.lastGeoLabelW = geoLabelW
      boundsState.lastGeoBodyH = liveBodyH

      val currentGeo = fluidDropletActionGeometry(
        labelWidthPx = geoLabelW,
        metrics = metrics,
        density = density.density,
        merge = layoutMerge,
        splitting = splitting,
        swell = 0f,
        pressGrowth = 0f,
        rtl = rtl,
        bodyHeightPx = liveBodyH,
      )
      val rawVisualWidth = max(1, ceil(currentGeo.outerWidth).toInt())
      val visualWidth = if (constraints.hasBoundedWidth) min(rawVisualWidth, constraints.maxWidth) else rawVisualWidth
      val visualHeight = max(1, ceil(currentGeo.height).toInt())

      // Spazio interno reale del corpo di vetro per il testo: mai oltre il bordo del corpo né sopra goccia/spinner.
      val startPadPx = with(density) { metrics.startPadding.toPx() }
      val mergedEndPadPx = with(density) { metrics.mergedEndPadding.toPx() }
      val labelToIconGapPx = with(density) { metrics.labelToIconGap.toPx() }
      val iconBoxPx = with(density) { metrics.iconBox.toPx() }
      val endPadPx = lerp(startPadPx, mergedEndPadPx, layoutMerge)
      val bodyEdgeClearance = currentGeo.bodyRect.width - startPadPx - endPadPx
      val iconClearance = if (rtl) {
        (currentGeo.outerWidth - startPadPx) - (currentGeo.iconCenterX + iconBoxPx * 0.5f + labelToIconGapPx)
      } else {
        (currentGeo.iconCenterX - iconBoxPx * 0.5f - labelToIconGapPx) - startPadPx
      }
      val visualClearance = visualWidth.toFloat() - startPadPx - endPadPx
      boundsState.liveBodySlotWidthPx = max(1, min(min(bodyEdgeClearance, iconClearance), visualClearance).roundToInt())
      boundsState.activeMaxBudgetPx = maxLabelBudgetPx
      val targetWidth = max(visualWidth, touchTargetMinPx).coerceIn(constraints.minWidth, constraints.maxWidth)
      val targetHeight = max(visualHeight, touchTargetMinPx).coerceIn(constraints.minHeight, constraints.maxHeight)
      val bleedInt = ceil(bleedPx).toInt()
      val stageMeasurable = measurables.first { it.layoutId === DropletStageSlot }
      val contentMeasurable = measurables.first { it.layoutId === DropletContentSlot }

      val stagePlaceable = stageMeasurable.measure(
        Constraints.fixed(visualWidth + bleedInt * 2, visualHeight + bleedInt * 2),
      )
      val contentPlaceable = contentMeasurable.measure(
        Constraints.fixed(visualWidth, visualHeight),
      )

      layout(targetWidth, targetHeight) {
        val originX = (targetWidth - visualWidth) / 2
        val originY = (targetHeight - visualHeight) / 2
        press.visualBounds = Rect(
          Offset(originX.toFloat(), originY.toFloat()),
          Size(visualWidth.toFloat(), visualHeight.toFloat()),
        )
        stagePlaceable.place(originX - bleedInt, originY - bleedInt)
        contentPlaceable.place(originX, originY)
      }
    }

    // Assorbe il tocco quando non interattivo (es. Working o Succeeded bloccato) senza alterare il vetro.
    if (!interactive && enabled) {
      Box(
        Modifier
          .matchParentSize()
          .pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
          },
      )
    }
  }
}

@Composable
private fun DropletButtonInk(
  look: FluidGlassButtonLook,
  ink: GlassInk,
  themeInk: Color,
  content: @Composable () -> Unit,
) {
  if (look.ink.isSpecified) {
    CompositionLocalProvider(LocalContentColor provides look.ink, content = content)
  } else if (look.tintedAccent.isSpecified) {
    GlassInkContent(ink, themeInk) {
      CompositionLocalProvider(LocalContentColor provides rememberFluidTintedGlassInk(look.tintedAccent), content = content)
    }
  } else {
    GlassInkContent(ink, themeInk, content)
  }
}

/**
 * Superficie piena per lo stile [FluidGlassButtonStyle.Filled] (senza vetro), disegnando la stessa sagoma a due pezzi
 * con ponte liquido morbido durante il passaggio fra separato e fuso.
 */
@Composable
private fun DropletGlasslessSurface(
  modifier: Modifier,
  fill: Color,
  bleedPx: Float,
  geometry: () -> FluidDropletActionGeometry,
) {
  if (!fill.isSpecified) {
    Box(modifier)
    return
  }
  val bridgePath = remember { Path() }
  Box(
    modifier.drawBehind {
      val geo = geometry()
      val body = geo.bodyRect.translate(bleedPx, bleedPx)
      val br = min(body.minDimension / 2f, geo.bodyCornerRadius)
      drawRoundRect(
        color = fill,
        topLeft = body.topLeft,
        size = body.size,
        cornerRadius = CornerRadius(br, br),
      )
      if (!geo.singleMergedSlab) {
        val drop = geo.dropletRect.translate(bleedPx, bleedPx)
        val dr = drop.minDimension / 2f
        drawRoundRect(
          color = fill,
          topLeft = drop.topLeft,
          size = drop.size,
          cornerRadius = CornerRadius(dr, dr),
        )
        if (geo.neck > 0f) {
          val leftBox = if (body.center.x <= drop.center.x) body else drop
          val rightBox = if (body.center.x <= drop.center.x) drop else body
          val minH = min(leftBox.height, rightBox.height)
          val x0 = leftBox.right - minH * 0.35f
          val x1 = rightBox.left + minH * 0.35f
          if (x1 > x0) {
            val midX = (x0 + x1) / 2f
            val midY = (leftBox.center.y + rightBox.center.y) / 2f
            val bandHalf = minH * 0.5f
            val waistHalf = bandHalf * (0.28f + 0.68f * geo.neck.coerceIn(0f, 1f))
            bridgePath.rewind()
            bridgePath.moveTo(x0, midY - bandHalf)
            bridgePath.quadraticTo(midX, midY - waistHalf, x1, midY - bandHalf)
            bridgePath.lineTo(x1, midY + bandHalf)
            bridgePath.quadraticTo(midX, midY + waistHalf, x0, midY + bandHalf)
            bridgePath.close()
            drawPath(bridgePath, color = fill)
          }
        }
      }
    },
  )
}

/**
 * Il contenuto opaco del tasto (etichetta con scambio rapido 250 ms + slot dell'icona che segue la goccia):
 * legge geometria e respiro in fase di layout/disegno e mantiene lo spinner isolato dal vetro.
 */
@Composable
private fun DropletContentOverlay(
  visibleLabel: String,
  labelStyle: TextStyle,
  phase: FluidDropletActionPhase,
  icon: ImageVector,
  progress: FluidActionProgress,
  hasDeterminateProgress: Boolean,
  paused: Boolean,
  checkReveal: State<Float>,
  metrics: FluidDropletActionMetrics,
  reducedMotion: Boolean,
  rtl: Boolean,
  boundsState: DropletLabelBoundsState,
  geometry: () -> FluidDropletActionGeometry,
) {
  val density = LocalDensity.current
  val iconBoxPx = with(density) { metrics.iconBox.roundToPx() }

  Box(
    Modifier.graphicsLayer {
      val geo = geometry()
      scaleX = geo.contentScale
      scaleY = geo.contentScale
    },
  ) {
    Layout(
      content = {
        DropletQuickLabel(
          text = visibleLabel,
          style = labelStyle,
          reducedMotion = reducedMotion,
          rtl = rtl,
          boundsState = boundsState,
        )
        DropletIconSlot(
          phase = phase,
          icon = icon,
          progress = progress,
          hasDeterminateProgress = hasDeterminateProgress,
          paused = paused,
          checkReveal = checkReveal,
          metrics = metrics,
          reducedMotion = reducedMotion,
          rtl = rtl,
        )
      },
    ) { measurables, constraints ->
      val startPadPx = with(density) { metrics.startPadding.toPx() }
      val maxContainerSlotW = max(1, constraints.maxWidth - startPadPx.roundToInt())
      val maxLabelWidth = boundsState.liveBodySlotWidthPx.coerceIn(1, maxContainerSlotW)
      val labelPlaceable = measurables[0].measure(
        Constraints(
          minWidth = 0,
          maxWidth = maxLabelWidth,
          minHeight = 0,
          maxHeight = constraints.maxHeight,
        ),
      )
      val iconPlaceable = measurables[1].measure(Constraints.fixed(iconBoxPx, iconBoxPx))
      val width = constraints.maxWidth
      val height = constraints.maxHeight
      layout(width, height) {
        val geo = geometry()
        val labelX = if (rtl) {
          (width - startPadPx.roundToInt() - labelPlaceable.width).coerceAtLeast(0)
        } else {
          startPadPx.roundToInt().coerceAtMost(max(0, width - labelPlaceable.width))
        }
        val labelY = (height - labelPlaceable.height) / 2
        labelPlaceable.place(labelX, labelY)

        val iconX = (geo.iconCenterX - iconPlaceable.width / 2f).roundToInt()
        val iconY = (height - iconPlaceable.height) / 2
        iconPlaceable.place(iconX, iconY)
      }
    }
  }
}

/**
 * Viewport ritagliata per i layer di [DropletQuickLabel]: misura ogni etichetta alla propria larghezza bersaglio
 * (evitando sia il `didOverflowHeight` in entrata sia il collasso in molte righe del testo uscente), ma mantiene sempre
 * i bounds visibili e semantici entro lo spazio corrente del corpo di vetro.
 */
@Composable
private fun DropletLabelViewport(
  rtl: Boolean,
  content: @Composable () -> Unit,
) {
  Layout(
    content = content,
    modifier = Modifier.clipToBounds(),
  ) { measurables, constraints ->
    val safeSlotW = constraints.maxWidth.coerceAtLeast(1)
    val safeSlotH = constraints.maxHeight.coerceAtLeast(1)
    val childConstraints = Constraints(
      minWidth = 0,
      maxWidth = Constraints.Infinity,
      minHeight = 0,
      maxHeight = Constraints.Infinity,
    )
    val placeables = measurables.map { it.measure(childConstraints) }
    val layoutW = (placeables.maxOfOrNull { it.width } ?: 0).coerceIn(0, safeSlotW)
    val layoutH = (placeables.maxOfOrNull { it.height } ?: 0).coerceIn(0, safeSlotH)
    layout(layoutW, layoutH) {
      for (p in placeables) {
        val x = if (rtl) layoutW - p.width else 0
        val y = (layoutH - p.height) / 2
        p.place(x, y)
      }
    }
  }
}

/**
 * Etichetta con scambio rapido a fuoco morbido (250 ms) sul motore `GlassContentJourney` dell'engine.
 * Con [reducedMotion] cambia in un fotogramma senza sfocatura.
 */
@Composable
private fun DropletQuickLabel(
  text: String,
  style: TextStyle,
  reducedMotion: Boolean,
  rtl: Boolean,
  boundsState: DropletLabelBoundsState,
) {
  val policy = LocalFluidMotionPolicy.current
  val density = LocalDensity.current
  val blurAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val timing = remember(policy.durationScale) {
    GlassContentTiming(
      durationMs = FluidDropletActionProfile.LabelSwapMs * policy.durationScale.coerceAtLeast(0.01f),
      peakBlur = FluidDropletActionProfile.LabelPeakBlur,
    )
  }
  val referencePx = with(density) {
    if (style.lineHeight.isSp) style.lineHeight.toPx() else GlassContentDefaults.BlurReference.toPx()
  }
  val glyphPx = referencePx * GlassContentDefaults.GlyphFraction
  val states = remember { HashMap<String, String>() }
  states[text] = text

  var journey by remember { mutableStateOf(GlassContentJourney.rest(text, timing, blurAvailable)) }
  var nowMs by remember { mutableDoubleStateOf(0.0) }

  val policyJourney = journey.withReducedMotion(reducedMotion)
  if (policyJourney !== journey) {
    journey = policyJourney
    nowMs = 0.0
  }
  if (journey.targetKey != text) {
    journey = if (reducedMotion) {
      GlassContentJourney.rest(text, timing, blurAvailable)
    } else {
      journey.retarget(nowMs, text)
    }
  }
  val activeKeys = journey.layers.mapNotNullTo(HashSet()) { it.key as? String }.apply { add(text) }
  states.keys.retainAll(activeKeys)
  boundsState.retainLayerWidths(activeKeys)

  val running = !journey.settled
  LaunchedEffect(running) {
    if (!running) return@LaunchedEffect
    var lastNanos = -1L
    var steps = 0
    while (true) {
      val frameNanos = withFrameNanos { it }
      if (lastNanos >= 0L) {
        nowMs += glassContentClockStep((frameNanos - lastNanos) / 1_000_000.0, steps)
        steps++
      }
      lastNanos = frameNanos
      val frame = journey.frame(nowMs)
      if (frame.finished) {
        journey = journey.settle()
        break
      }
      journey = journey.pruned(nowMs)
    }
  }

  // Via rapida a riposo: nessun graphicsLayer di sfocatura; mantiene comunque la misura coerente col layer e il clip sicuro.
  if (journey.settled) {
    DropletLabelViewport(rtl = rtl) {
      Text(
        text = text,
        style = style,
        softWrap = true,
        maxLines = Int.MAX_VALUE,
        overflow = TextOverflow.Clip,
        modifier = Modifier.layout { measurable, _ ->
          val layerMaxW = boundsState.layerWidthFor(text, boundsState.liveBodySlotWidthPx)
          val placeable = measurable.measure(
            Constraints(minWidth = 0, maxWidth = layerMaxW, minHeight = 0, maxHeight = Constraints.Infinity),
          )
          layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
          }
        },
      )
    }
    return
  }

  val marginPx = ceil(3f * FluidDropletActionProfile.LabelPeakBlur * glyphPx).toInt()
  val marginDp = with(density) { marginPx.toDp() }
  DropletLabelViewport(rtl = rtl) {
    for (layer in journey.layers) {
      val keyStr = layer.key as? String ?: continue
      val shown = states[keyStr] ?: continue
      identity(layer.id) {
        val hideMod = if (layer.role == GlassContentRole.Exit) {
          Modifier.clearAndSetSemantics { hideFromAccessibility() }
        } else {
          Modifier
        }
        Box(
          hideMod
            .layout { measurable, _ ->
              val layerMaxW = boundsState.layerWidthFor(keyStr, boundsState.liveBodySlotWidthPx)
              val placeable = measurable.measure(
                Constraints(
                  minWidth = 0,
                  maxWidth = layerMaxW + 2 * marginPx,
                  minHeight = 0,
                  maxHeight = Constraints.Infinity,
                ),
              )
              layout(max(0, placeable.width - 2 * marginPx), max(0, placeable.height - 2 * marginPx)) {
                placeable.place(-marginPx, -marginPx)
              }
            }
            .graphicsLayer {
              val look = journey.look(layer, nowMs)
              alpha = look.alpha
              scaleX = look.scale
              scaleY = look.scale
              val sigmaPx = look.blur * glyphPx
              renderEffect = if (blurAvailable) glassContentBlurEffect(sigmaPx) else null
            }
            .padding(marginDp),
          contentAlignment = Alignment.CenterStart,
        ) {
          Text(
            text = shown,
            style = style,
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Clip,
          )
        }
      }
    }
  }
}

/**
 * Lo slot dell'icona dentro la goccia (a riposo) e dentro la capsula (fusa):
 *  - `Idle` / `Failed` / `Cancelled`: l'icona [icon] (con centratura ottica lieve per la freccia);
 *  - `Working`: spinner fluido (o arco determinato) disegnato solo in `drawBehind` -> 0 ricomposizioni e 0 ricatture;
 *  - `Succeeded`: spunta dell'engine disegnata progressivamente lungo il proprio tratto ([FluidCheckMask]).
 */
@Composable
private fun DropletIconSlot(
  phase: FluidDropletActionPhase,
  icon: ImageVector,
  progress: FluidActionProgress,
  hasDeterminateProgress: Boolean,
  paused: Boolean,
  checkReveal: State<Float>,
  metrics: FluidDropletActionMetrics,
  reducedMotion: Boolean,
  rtl: Boolean,
) {
  val ink = LocalContentColor.current
  val iconSize = metrics.iconSize
  Box(Modifier.requiredSize(metrics.iconBox), contentAlignment = Alignment.Center) {
    when (phase) {
      FluidDropletActionPhase.Working -> {
        DropletSpinnerGlyph(
          color = ink,
          box = metrics.iconBox,
          progress = progress,
          determinate = hasDeterminateProgress,
          paused = paused,
          reducedMotion = reducedMotion,
        )
      }
      FluidDropletActionPhase.Succeeded -> {
        DropletProgressiveCheck(
          color = ink,
          size = iconSize,
          reveal = checkReveal,
        )
      }
      FluidDropletActionPhase.Idle,
      FluidDropletActionPhase.Failed,
      FluidDropletActionPhase.Cancelled -> {
        val nudgePx = if (icon == FluidIcons.ArrowForward) {
          val sign = if (rtl) 1f else -1f
          with(LocalDensity.current) { (0.5.dp.toPx()) * sign }
        } else {
          0f
        }
        FluidIcon(
          imageVector = icon,
          contentDescription = null,
          modifier = if (nudgePx != 0f) Modifier.graphicsLayer { translationX = nudgePx } else Modifier,
          tint = ink,
          size = iconSize,
        )
      }
    }
  }
}

/**
 * Spinner fluido (indeterminato o determinato) disegnato interamente in `drawBehind`.
 * Non tocca il vetro né ricompone durante la rotazione (0 ricatture del fondale).
 */
@Composable
private fun DropletSpinnerGlyph(
  color: Color,
  box: Dp,
  progress: FluidActionProgress,
  determinate: Boolean,
  paused: Boolean,
  reducedMotion: Boolean,
) {
  val spin: State<Float>? = if (!determinate && !reducedMotion) {
    val angle = remember { mutableFloatStateOf(0f) }
    val scale = LocalFluidMotionPolicy.current.durationScale.coerceAtLeast(0.01f)
    LaunchedEffect(paused, scale) {
      if (paused) return@LaunchedEffect
      var previous = withInfiniteAnimationFrameNanos { it }
      while (true) {
        val now = withInfiniteAnimationFrameNanos { it }
        val frameMs = (now - previous) / 1_000_000f
        angle.floatValue = (angle.floatValue + 360f * frameMs / (FluidDropletActionProfile.SpinnerTurnMs * scale)) % 360f
        previous = now
      }
    }
    angle
  } else {
    null
  }

  Box(
    Modifier
      .requiredSize(box)
      .drawBehind {
        val stroke = FluidDropletActionProfile.SpinnerStrokeDp.dp.toPx()
        val diameter = (size.minDimension - stroke).coerceAtLeast(1f)
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round)
        drawArc(
          color = color.copy(alpha = color.alpha * FluidActionProfile.RingTrackAlpha),
          startAngle = 0f,
          sweepAngle = 360f,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = stroke),
        )
        if (determinate) {
          val fraction = progress.read()
          val arcColor = if (paused) color.copy(alpha = color.alpha * FluidActionProfile.ReducedRingAlpha) else color
          val sweep = 360f * fraction
          if (sweep > 0f) {
            drawArc(arcColor, -90f, sweep, false, topLeft, arcSize, style = strokeStyle)
          }
        } else if (spin != null) {
          val arcColor = if (paused) color.copy(alpha = color.alpha * FluidActionProfile.ReducedRingAlpha) else color
          drawArc(
            color = arcColor,
            startAngle = spin.value - 90f,
            sweepAngle = FluidDropletActionProfile.SpinnerSweepDegrees,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = strokeStyle,
          )
        } else {
          // Movimento ridotto: anello fermo più pieno della pista, nessuna rotazione continua.
          drawArc(
            color = color.copy(alpha = color.alpha * FluidActionProfile.ReducedRingAlpha),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke),
          )
        }
      },
  )
}

/** Disegno progressivo a zero allocazioni della spunta dell'engine (`FluidIcons.Check`) tramite [FluidCheckMask]. */
private class DropletCheckDrawer {
  private val outline = (FluidIcons.Check.root[0] as VectorPath).pathData.toPath()
  private val spine = android.graphics.Path()
  private val mask = android.graphics.Path()
  private val clip = mask.asComposePath()
  private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    strokeWidth = 2.8f
  }

  fun draw(scope: DrawScope, progress: Float, color: Color) = with(scope) {
    val p = progress.coerceIn(0f, 1f)
    if (p >= 1f) {
      drawPath(outline, color, blendMode = BlendMode.SrcOver)
    } else if (p > 0f) {
      val tip = FluidCheckMask.tip(p)
      spine.rewind()
      spine.moveTo(FluidCheckMask.start.x, FluidCheckMask.start.y)
      if (p > FluidCheckMask.elbowAt) spine.lineTo(FluidCheckMask.elbow.x, FluidCheckMask.elbow.y)
      spine.lineTo(tip.x, tip.y)
      brush.getFillPath(spine, mask)
      clipPath(clip) { drawPath(outline, color, blendMode = BlendMode.SrcOver) }
    }
  }
}

@Composable
private fun DropletProgressiveCheck(
  color: Color,
  size: Dp,
  reveal: State<Float>,
) {
  val drawer = remember { DropletCheckDrawer() }
  Canvas(Modifier.requiredSize(size)) {
    val p = reveal.value
    if (p <= 0f) return@Canvas
    withTransform({ scale(this@Canvas.size.width / 24f, this@Canvas.size.height / 24f, Offset.Zero) }) {
      drawer.draw(this, p, color)
    }
  }
}
