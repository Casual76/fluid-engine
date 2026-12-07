package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneShape
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneTouch
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Molle criticamente smorzate in tempo `quick` per [FluidExpandableSearch] (Ondata B · P6 · F8.142b).
 *
 * Ispirazione di curva/tempi: `bilalgursen/liquid-glass` (MIT, vedi `LICENSES/LiquidGlassWeb-F8142.md`).
 * Implementazione 100% nativa Kotlin / Jetpack Compose + campo SDF AGSL `GlassBody8` (GPL-3.0). Tenute locali per
 * non toccare `FluidMotion.kt`.
 *
 * - Apertura (~250 ms al 98%): `stiffness = 545f`, `dampingRatio = 1.0f` (`ω ≈ 23,35 rad/s`, zero rimbalzo).
 * - Chiusura (~200 ms al 98%): `stiffness = 841f`, `dampingRatio = 1.0f` (`ω = 29,0 rad/s`, zero rimbalzo).
 */
internal object FluidExpandableSearchMotion {
  /** Rigidezza criticamente smorzata per l'apertura verso il basso (~250 ms al 98%). */
  const val OpenStiffness: Float = 545f
  const val OpenDampingRatio: Float = 1.0f

  /** Rigidezza criticamente smorzata per la chiusura morbida (~200 ms al 98%). */
  const val CloseStiffness: Float = 841f
  const val CloseDampingRatio: Float = 1.0f

  /** Soglia di quiete in pixel: evita micro-passi sub-pixel e ricatture a fine corsa. */
  const val HeightVisibilityThresholdPx: Float = 0.5f

  /**
   * Micro-rimbalzo elastico alla selezione di un chip filtro/categoria ([FluidSearchCategory], F8.142c):
   * breve compressione tattile (`1,0 → 0,94` in `55 ms`) seguita da rilascio con molla sottosmorzata calibrata
   * (`ζ = 0,58`, `k = 420`, velocità iniziale `3,6`) che tocca un singolo picco pulito a `~1,06×` e si posa a `1,0`.
   * Completamente piatto/istantaneo con `reducedMotion`.
   */
  const val ChipSelectDipScale: Float = 0.94f
  const val ChipSelectDipMillis: Int = 55
  const val ChipSelectBounceDamping: Float = 0.58f
  const val ChipSelectBounceStiffness: Float = 420f
  const val ChipSelectBounceVelocity: Float = 3.6f
  const val ChipSelectBounceVisibilityThreshold: Float = 0.001f

  fun openHeightSpec(): SpringSpec<Float> =
    spring(dampingRatio = OpenDampingRatio, stiffness = OpenStiffness, visibilityThreshold = HeightVisibilityThresholdPx)

  fun closeHeightSpec(): SpringSpec<Float> =
    spring(dampingRatio = CloseDampingRatio, stiffness = CloseStiffness, visibilityThreshold = HeightVisibilityThresholdPx)

  fun chipSelectDipSpec(motionScale: Float = 1f): TweenSpec<Float> = tween(
    durationMillis = (ChipSelectDipMillis * motionScale).roundToInt().coerceAtLeast(1),
    easing = FastOutSlowInEasing,
  )

  fun chipSelectBounceSpec(): SpringSpec<Float> = spring(
    dampingRatio = ChipSelectBounceDamping,
    stiffness = ChipSelectBounceStiffness,
    visibilityThreshold = ChipSelectBounceVisibilityThreshold,
  )

  /**
   * Soluzione analitica di una molla criticamente smorzata (`ζ = 1`) da 0 a 1 a [elapsedSeconds] secondi:
   * `1 - (1 + ωt) * e^(-ωt)`, con `ω = √stiffness`. Pura, usata nelle prove di temporizzazione.
   */
  fun criticallyDampedProgress(stiffness: Float, elapsedSeconds: Float): Float {
    if (elapsedSeconds <= 0f) return 0f
    val omega = sqrt(stiffness.coerceAtLeast(1f))
    val u = omega * elapsedSeconds
    return (1f - (1f + u) * exp(-u)).coerceIn(0f, 1f)
  }

  /**
   * Opacità del contenuto dei risultati rispetto alla frazione di altezza aperta [openFraction] (`0..1`):
   * arriva pulita dopo l'avvio dell'espansione e si ritira prima che il bordo del vetro chiuda sulle righe,
   * evitando di tagliare lettere a metà durante apertura e chiusura. Pura.
   */
  fun bodyContentAlpha(openFraction: Float, opening: Boolean): Float {
    val f = openFraction.coerceIn(0f, 1f)
    return if (opening) {
      glassContentSmoothstep(0.30f, 0.75f, f)
    } else {
      glassContentSmoothstep(0.42f, 0.85f, f)
    }
  }
}

/** Valori di serie per [FluidExpandableSearch]. */
object FluidExpandableSearchDefaults {
  /** Altezza minima della riga di ricerca a riposo (coerente con [FluidSearchFieldDefaults.Height]). */
  val HeaderMinHeight: Dp = FluidSearchFieldDefaults.Height

  /**
   * Raggio continuo del corpo unico di vetro (`ContinuousCornerShape(28.dp)`): a barra chiusa (`52 dp`) si arresta
   * automaticamente a `26 dp` formando una capsula piena; quando il corpo cresce verso il basso distende curve
   * continue da `28 dp`.
   */
  val CornerRadius: Dp = 28.dp

  /** Altezza massima predefinita del pannello dei risultati interno prima dello scorrimento. */
  val MaxResultsHeight: Dp = 320.dp

  /** Rientro orizzontale del separatore sottilissimo fra barra di ricerca e risultati. */
  val DividerHorizontalInset: Dp = 16.dp

  /** Altezza minima di una riga di risultato per il bersaglio tattile accessibile. */
  val ResultRowMinHeight: Dp = 48.dp

  /** Raggio continuo della riga di risultato evidenziata/premuta. */
  val ResultRowRadius: Dp = 16.dp

  /** Diametro massimo della goccia `×` che si stacca a lato della barra di ricerca (allineato ai `52 dp` della capsula). */
  val MaxDropletDiameter: Dp = HeaderMinHeight

  internal val StageBleedMin: Dp = 24.dp
}

/** Categoria/filtro opzionale mostrato come chip pulito dentro il corpo di vetro espanso di [FluidExpandableSearch]. */
@Immutable
data class FluidSearchCategory(
  val id: String,
  val label: String,
  val icon: ImageVector? = null,
)

/** Singolo risultato mostrato dentro il corpo di vetro continuo di [FluidExpandableSearch]. */
@Immutable
data class FluidSearchResultItem(
  val id: String,
  val title: String,
  val subtitle: String? = null,
  val categoryId: String? = null,
  val categoryLabel: String? = null,
  val icon: ImageVector? = null,
  val enabled: Boolean = true,
)

private val ExpandableSearchShape = ContinuousCornerShape(FluidExpandableSearchDefaults.CornerRadius)
private val ExpandableSearchRowShape = ContinuousCornerShape(FluidExpandableSearchDefaults.ResultRowRadius)

/**
 * Geometria risolta in pixel locali di [FluidExpandableSearch] con goccia liquida `×` staccabile a lato della riga
 * di ricerca (Ondata B · P6 · F8.142c):
 * - A query vuota (`singleMergedSlab = true`): **1 sola lastra continua** (capsula `52 dp` chiusa oppure corpo unico
 *   da `28 dp` espanso verso il basso);
 * - Con query presente: **2 lastre nello stesso campo SDF `GlassBody8`** (corpo ricerca + goccia circolare `×`
 *   allineata verticalmente alla riga di ricerca, con ponte liquido smooth-minimum allo stacco/rifusione e singolo
 *   leggero rimbalzo elastico + respiro `~1,055×` all'atterraggio).
 *
 * Pura, deterministica e identica fra Compose e il banco AGSL (`tools/glassbench/render.py`).
 */
@Immutable
internal data class FluidExpandableSearchDropletGeometry(
  val bodyRect: Rect,
  val dropletRect: Rect,
  val bodyWidthPx: Float,
  val dropletDiameterPx: Float,
  val gapPx: Float,
  val apartPx: Float,
  val singleMergedSlab: Boolean,
  val neck: Float,
  val isResting: Boolean,
  val dropletScale: Float = 1f,
  val dropletKickPx: Float = 0f,
) {
  /** Costruisce il [PhysicsPlaneShape] reale a 1 o 2 lastre per `fluidPhysicsSurfaceInked` (`GlassBody8`). */
  fun toPlaneShape(
    cornerRadiusPx: Float,
    bleedPx: Float,
    nominalBlendPx: Float,
    heightMoving: Boolean = false,
    touch: PhysicsPlaneTouch? = null,
    motion: Float = 0f,
  ): PhysicsPlaneShape {
    val safeBleed = if (bleedPx.isFinite()) bleedPx.coerceAtLeast(0f) else 0f
    val shiftedBody = bodyRect.translate(safeBleed, safeBleed)
    val bodyRadius = cornerRadiusPx.coerceIn(0f, min(shiftedBody.width, shiftedBody.height) * 0.5f)
    val bodySlab = FluidForm.Slab(
      frame = shiftedBody,
      cornerRadii = FluidCornerRadii.all(bodyRadius),
      smoothing = ContinuousCornerShape.IosSmoothing,
    )
    val slabs = if (singleMergedSlab) {
      listOf(bodySlab)
    } else {
      val shiftedDrop = dropletRect.translate(safeBleed, safeBleed)
      val dropRadius = shiftedDrop.minDimension * 0.5f
      listOf(
        bodySlab,
        FluidForm.Slab(
          frame = shiftedDrop,
          cornerRadii = FluidCornerRadii.all(dropRadius),
          smoothing = 0f,
        ),
      )
    }
    val resting = isResting && !heightMoving
    return PhysicsPlaneShape(
      slabs = slabs,
      nominalBlend = if (singleMergedSlab) 0f else nominalBlendPx,
      neck = if (singleMergedSlab) -1f else neck,
      pinch = PhysicsPlaneNeckPinch,
      motion = if (resting) 0f else motion.coerceIn(0f, 1f),
      resting = resting,
      touch = touch,
      recipeShortPx = min(bodyRect.width, bodyRect.height).coerceAtLeast(1f),
    )
  }
}

/**
 * Calcola la geometria a 1 o 2 lastre di [FluidExpandableSearch] per larghezza [totalWidthPx], altezza totale
 * [totalHeightPx], altezza testata [headerHeightPx], tetto goccia [maxDropletPx], progresso stacco [detach]
 * (`0` = capsula unica, `1` = goccia `×` staccata, `>1` = leggero rimbalzo elastico), verso [merging] e [rtl]. Pura.
 */
internal fun fluidExpandableSearchDropletGeometry(
  totalWidthPx: Float,
  totalHeightPx: Float,
  headerHeightPx: Float,
  maxDropletPx: Float,
  detach: Float,
  merging: Boolean = false,
  rtl: Boolean = false,
): FluidExpandableSearchDropletGeometry {
  val safeW = if (totalWidthPx.isFinite()) totalWidthPx.coerceAtLeast(1f) else 1f
  val safeTotalH = if (totalHeightPx.isFinite()) totalHeightPx.coerceAtLeast(1f) else 1f
  val safeHeaderH = if (headerHeightPx.isFinite()) headerHeightPx.coerceIn(1f, safeTotalH) else safeTotalH
  val safeMaxDrop = if (maxDropletPx.isFinite()) maxDropletPx.coerceAtLeast(1f) else safeHeaderH
  val diameter = min(safeHeaderH, safeMaxDrop)
  val gap = diameter * FluidInputMotion.DropletGapRatio
  val apart = diameter + gap
  val minBody = max(safeHeaderH, safeW * 0.45f).coerceAtMost(safeW)
  val effectiveApart = (safeW - minBody).coerceIn(0f, apart)

  val safeDetach = if (detach.isFinite()) detach.coerceIn(0f, 1.20f) else 0f
  val clamped = safeDetach.coerceIn(0f, 1f)
  val bodyPull = 1f - (1f - clamped) * (1f - clamped)
  val overshoot = if (merging) 0f else (safeDetach - 1f).coerceAtLeast(0f)
  val bodyWidth = (safeW - effectiveApart * (bodyPull + overshoot * FluidInputMotion.DropletBodyOvershootGain))
    .coerceIn(minBody, safeW)

  val singleMergedSlab = clamped <= FluidInputMotion.RestMergedThreshold
  val neck = if (singleMergedSlab) -1f else FluidInputMotion.dropletNeck(clamped, merging)
  val isResting = singleMergedSlab ||
    (clamped >= FluidInputMotion.RestApartThreshold && !merging && neck <= -0.999f && overshoot <= 0.001f)

  val apartFraction = if (apart > 0f) (effectiveApart / apart).coerceIn(0f, 1f) else 0f
  val dropletScale = FluidInputMotion.dropletLandingScale(safeDetach, merging)
  val dropletKick = FluidInputMotion.dropletLandingKickPx(gap, diameter, safeDetach, merging) * apartFraction
  val scaledHalfDrop = (diameter * 0.5f) * dropletScale
  val dropCenterX = safeW - diameter * 0.5f + dropletKick
  val dropCenterY = safeHeaderH * 0.5f

  val rawBody = Rect(0f, 0f, bodyWidth, safeTotalH)
  val rawDrop = Rect(
    left = dropCenterX - scaledHalfDrop,
    top = dropCenterY - scaledHalfDrop,
    right = dropCenterX + scaledHalfDrop,
    bottom = dropCenterY + scaledHalfDrop,
  )

  fun mirror(rect: Rect): Rect = if (!rtl) rect else Rect(
    left = safeW - rect.right,
    top = rect.top,
    right = safeW - rect.left,
    bottom = rect.bottom,
  )

  return FluidExpandableSearchDropletGeometry(
    bodyRect = mirror(rawBody),
    dropletRect = mirror(rawDrop),
    bodyWidthPx = bodyWidth,
    dropletDiameterPx = diameter,
    gapPx = gap,
    apartPx = effectiveApart,
    singleMergedSlab = singleMergedSlab,
    neck = neck,
    isResting = isResting,
    dropletScale = dropletScale,
    dropletKickPx = dropletKick,
  )
}

/**
 * Costruisce il [PhysicsPlaneShape] a **lastra unica** (`GlassBody8`) per [FluidExpandableSearch]:
 * un solo corpo di vetro continuo con curva superellittica continua (`ContinuousCornerShape.IosSmoothing = 0.6f`)
 * che parte capsula piena (`min(28 dp, h/2)`) e cresce verso il basso senza mai cambiare superficie né annidare vetro.
 * Pura e provabile su JVM.
 */
internal fun fluidExpandableSearchPlaneShape(
  widthPx: Float,
  totalHeightPx: Float,
  cornerRadiusPx: Float,
  bleedPx: Float,
  resting: Boolean,
  motion: Float = 0f,
): PhysicsPlaneShape {
  val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(1f) else 1f
  val safeH = if (totalHeightPx.isFinite()) totalHeightPx.coerceAtLeast(1f) else 1f
  val safeBleed = if (bleedPx.isFinite()) bleedPx.coerceAtLeast(0f) else 0f
  val radius = cornerRadiusPx.coerceIn(0f, min(safeW, safeH) * 0.5f)
  val frame = Rect(safeBleed, safeBleed, safeBleed + safeW, safeBleed + safeH)
  return PhysicsPlaneShape(
    slabs = listOf(
      FluidForm.Slab(
        frame = frame,
        cornerRadii = FluidCornerRadii.all(radius),
        smoothing = ContinuousCornerShape.IosSmoothing,
      ),
    ),
    nominalBlend = 0f,
    neck = -1f,
    pinch = PhysicsPlaneNeckPinch,
    motion = if (resting) 0f else motion.coerceIn(0f, 1f),
    resting = resting,
    recipeShortPx = min(safeW, safeH).coerceAtLeast(1f),
  )
}

private object ExpandableSearchStageSlot
private object ExpandableSearchContentSlot

@Stable
private class ExpandableSearchShapeCache {
  private var lastW = Float.NaN
  private var lastTotalH = Float.NaN
  private var lastHeaderH = Float.NaN
  private var lastMaxDrop = Float.NaN
  private var lastRadius = Float.NaN
  private var lastBleed = Float.NaN
  private var lastDetach = Float.NaN
  private var lastMerging = false
  private var lastRtl = false
  private var lastHeightMoving = false
  private var lastPress = Float.NaN
  private var lastTouchX = Float.NaN
  private var lastTouchY = Float.NaN
  private var lastReduced = false
  private var lastMotion = Float.NaN
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(
    widthPx: Float,
    totalHeightPx: Float,
    headerHeightPx: Float,
    maxDropletPx: Float,
    density: Float,
    cornerRadiusPx: Float,
    bleedPx: Float,
    detach: Float,
    merging: Boolean,
    rtl: Boolean,
    heightMoving: Boolean,
    pressProgress: Float,
    touchX: Float,
    touchY: Float,
    reducedMotion: Boolean,
    heightMotionWeight: Float,
  ): PhysicsPlaneShape {
    val cached = lastShape
    val effectivePress = if (reducedMotion) pressProgress * 0.4f else pressProgress
    val clampedHeightMotion = if (reducedMotion || !heightMoving) 0f else heightMotionWeight.coerceIn(0f, 1f)
    if (cached != null &&
      lastW == widthPx &&
      lastTotalH == totalHeightPx &&
      lastHeaderH == headerHeightPx &&
      lastMaxDrop == maxDropletPx &&
      lastRadius == cornerRadiusPx &&
      lastBleed == bleedPx &&
      lastDetach == detach &&
      lastMerging == merging &&
      lastRtl == rtl &&
      lastHeightMoving == heightMoving &&
      lastPress == effectivePress &&
      sameFloat(lastTouchX, touchX) &&
      sameFloat(lastTouchY, touchY) &&
      lastReduced == reducedMotion &&
      lastMotion == clampedHeightMotion
    ) {
      return cached
    }
    val geo = fluidExpandableSearchDropletGeometry(
      totalWidthPx = widthPx,
      totalHeightPx = totalHeightPx,
      headerHeightPx = headerHeightPx,
      maxDropletPx = maxDropletPx,
      detach = detach,
      merging = merging,
      rtl = rtl,
    )
    val touch = if (effectivePress > 0.001f) {
      PhysicsPlaneTouch(
        amount = effectivePress.fastCoerceIn(0f, 1f),
        x = if (touchX.isFinite()) touchX + bleedPx else Float.NaN,
        y = if (touchY.isFinite()) touchY + bleedPx else Float.NaN,
        fill = 0f,
      )
    } else {
      null
    }
    val clampedDetach = detach.coerceIn(0f, 1f)
    val overshoot = if (merging) 0f else (detach - 1f).coerceAtLeast(0f)
    val dropletMotion = if (reducedMotion || geo.isResting) 0f else {
      val travelWeight = (4f * clampedDetach * (1f - clampedDetach)).coerceIn(0f, 1f) * 0.45f
      val bounceWeight = (overshoot / FluidInputMotion.DropletDetachPeakOvershoot).coerceIn(0f, 1f) * 0.18f
      max(travelWeight, bounceWeight)
    }
    val combinedMotion = max(clampedHeightMotion, dropletMotion)
    val built = geo.toPlaneShape(
      cornerRadiusPx = cornerRadiusPx,
      bleedPx = bleedPx,
      nominalBlendPx = fluidTextFieldNominalBlendPx(geo.dropletDiameterPx, density),
      heightMoving = heightMoving,
      touch = touch,
      motion = combinedMotion,
    )
    lastW = widthPx
    lastTotalH = totalHeightPx
    lastHeaderH = headerHeightPx
    lastMaxDrop = maxDropletPx
    lastRadius = cornerRadiusPx
    lastBleed = bleedPx
    lastDetach = detach
    lastMerging = merging
    lastRtl = rtl
    lastHeightMoving = heightMoving
    lastPress = effectivePress
    lastTouchX = touchX
    lastTouchY = touchY
    lastReduced = reducedMotion
    lastMotion = clampedHeightMotion
    lastShape = built
    return built
  }

  private fun sameFloat(a: Float, b: Float): Boolean =
    (a.isNaN() && b.isNaN()) || a == b
}

/**
 * Barra di ricerca che si espande verso il basso in **UN SOLO corpo di vetro liquido vero AGSL (`GlassBody8`)**
 * (Ondata B · P6 · F8.142b).
 *
 * A riposo è una capsula di vetro liquido puro alta `52 dp`. Quando [expanded] diventa vero, **lo stesso singolo nodo
 * di vetro liquido** (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape` con raggio continuo `28 dp`) cresce
 * fluidamente verso il basso accogliendo un separatore sottilissimo (`FluidHairline`), eventuali chip di
 * categoria/filtro ([chips]) e il contenuto dei risultati ([results]) — **zero vetro-su-vetro**, zero 3D finto,
 * nessuna card staccata sotto la barra e **0 ricatture extra del fondale a riposo**.
 *
 * La crescita segue il tempo `quick` criticamente smorzato:
 * - apertura ~`250 ms` (`stiffness = 545, dampingRatio = 1.0`, zero rimbalzo);
 * - chiusura morbida ~`200 ms` (`stiffness = 841, dampingRatio = 1.0`), con dissolvenza calibrata del contenuto che
 *   evita di tagliare lettere a metà mentre il bordo del vetro si richiude;
 * - con «Riduci movimento» ([LocalFluidMotionPolicy]) l'altezza scatta senza animazione.
 *
 * Forma a slot per la massima flessibilità; per una lista pronta con chip di categoria vedi l'overload con
 * `results: List<FluidSearchResultItem>`.
 */
@Composable
fun FluidExpandableSearch(
  query: String,
  onQueryChange: (String) -> Unit,
  expanded: Boolean,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  placeholder: String? = null,
  labels: FluidSearchLabels = LocalFluidLabels.current.search,
  onSearch: (() -> Unit)? = null,
  autoFocus: Boolean = false,
  onPhoto: Boolean = false,
  maxResultsHeight: Dp = FluidExpandableSearchDefaults.MaxResultsHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
  leadingIcon: ImageVector = FluidIcons.Search,
  trailing: (@Composable () -> Unit)? = null,
  clearDroplet: Boolean = true,
  chips: (@Composable () -> Unit)? = null,
  results: @Composable () -> Unit,
) {
  FluidExpandableSearchFrame(
    query = query,
    onQueryChange = onQueryChange,
    expanded = expanded,
    modifier = modifier,
    backdrop = backdrop,
    placeholder = placeholder,
    labels = labels,
    onSearch = onSearch,
    autoFocus = autoFocus,
    onPhoto = onPhoto,
    maxResultsHeight = maxResultsHeight,
    keyboardOptions = keyboardOptions,
    leadingIcon = leadingIcon,
    trailing = trailing,
    clearDroplet = clearDroplet,
    chips = chips,
    results = results,
  )
}

/**
 * Barra di ricerca espandibile verso il basso pronta all'uso con chip di categoria/filtro e lista di risultati
 * dentro **un unico corpo di vetro liquido reale (`GlassBody8`)** (Ondata B · P6 · F8.142b).
 *
 * Tutti gli elementi interni (chip e righe) sono superfici tonali pulite prive di vetro annidato, così la barra
 * resta leggera e leggibile a 100% e 200% di scala del testo, in tema chiaro e scuro.
 */
@Composable
fun FluidExpandableSearch(
  query: String,
  onQueryChange: (String) -> Unit,
  results: List<FluidSearchResultItem>,
  onResultClick: (FluidSearchResultItem) -> Unit,
  modifier: Modifier = Modifier,
  categories: List<FluidSearchCategory> = emptyList(),
  selectedCategoryId: String? = null,
  onCategorySelect: ((String?) -> Unit)? = null,
  expanded: Boolean = query.isNotEmpty() || selectedCategoryId != null,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  placeholder: String? = null,
  emptyMessage: String? = null,
  labels: FluidSearchLabels = LocalFluidLabels.current.search,
  onSearch: (() -> Unit)? = null,
  autoFocus: Boolean = false,
  onPhoto: Boolean = false,
  maxResultsHeight: Dp = FluidExpandableSearchDefaults.MaxResultsHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
  clearDroplet: Boolean = true,
) {
  val filtered = remember(results, selectedCategoryId) {
    if (selectedCategoryId == null) results else results.filter { it.categoryId == selectedCategoryId }
  }
  // Mantiene l'ultima lista mostrata durante i ~200 ms di chiusura così il vetro si richiude pulito sopra le righe.
  var lastResults by remember { mutableStateOf(filtered) }
  var lastCategories by remember { mutableStateOf(categories) }
  var lastSelectedCategory by remember { mutableStateOf(selectedCategoryId) }
  if (expanded) {
    lastResults = filtered
    lastCategories = categories
    lastSelectedCategory = selectedCategoryId
  }
  val shownResults = if (expanded) filtered else lastResults
  val shownCategories = if (expanded) categories else lastCategories
  val shownSelectedCategory = if (expanded) selectedCategoryId else lastSelectedCategory

  val chipsSlot: (@Composable () -> Unit)? = if (shownCategories.isNotEmpty() && onCategorySelect != null) {
    {
      FluidExpandableSearchCategoryStrip(
        categories = shownCategories,
        selectedCategoryId = shownSelectedCategory,
        interactive = expanded,
        onSelect = { id ->
          onCategorySelect(if (id == shownSelectedCategory) null else id)
        },
      )
    }
  } else {
    null
  }

  FluidExpandableSearchFrame(
    query = query,
    onQueryChange = onQueryChange,
    expanded = expanded,
    modifier = modifier,
    backdrop = backdrop,
    placeholder = placeholder,
    labels = labels,
    onSearch = onSearch,
    autoFocus = autoFocus,
    onPhoto = onPhoto,
    maxResultsHeight = maxResultsHeight,
    keyboardOptions = keyboardOptions,
    leadingIcon = FluidIcons.Search,
    trailing = null,
    clearDroplet = clearDroplet,
    chips = chipsSlot,
    results = {
      FluidExpandableSearchResultsList(
        results = shownResults,
        emptyMessage = emptyMessage ?: labels.noResults,
        interactive = expanded,
        onResultClick = onResultClick,
      )
    },
  )
}

/**
 * Motore condiviso del corpo unico di vero vetro liquido AGSL (`GlassBody8`) che si espande verso il basso.
 * Palco vetro ([ExpandableSearchStageSlot]) e contenuto ([ExpandableSearchContentSlot]) sono fratelli nello stesso
 * `Layout`: zero vetro-su-vetro, zero 3D finto e 0 ricatture extra a riposo.
 */
@Composable
internal fun FluidExpandableSearchFrame(
  query: String,
  onQueryChange: (String) -> Unit,
  expanded: Boolean,
  modifier: Modifier,
  backdrop: GlassBackdropState,
  placeholder: String?,
  labels: FluidSearchLabels,
  onSearch: (() -> Unit)?,
  autoFocus: Boolean,
  onPhoto: Boolean,
  maxResultsHeight: Dp,
  keyboardOptions: KeyboardOptions,
  leadingIcon: ImageVector,
  trailing: (@Composable () -> Unit)?,
  clearDroplet: Boolean = true,
  chips: (@Composable () -> Unit)?,
  results: @Composable () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val motion = LocalFluidMotionPolicy.current
  val reducedMotion = motion.reducedMotion
  val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val focus = remember { FocusRequester() }
  val focusManager = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current

  LaunchedEffect(autoFocus) {
    if (autoFocus) runCatching { focus.requestFocus() }
  }

  val initialExpanded = remember { expanded }
  var hasSnappedInitial by remember { mutableStateOf(!initialExpanded) }
  var keepBodyMounted by remember { mutableStateOf(expanded) }
  var targetBodyHeightPx by remember { mutableFloatStateOf(0f) }
  var lastPeakBodyHeightPx by remember { mutableFloatStateOf(1f) }
  val animatedBodyHeightPx = remember { Animatable(0f) }

  if (expanded && !keepBodyMounted) {
    keepBodyMounted = true
  }

  LaunchedEffect(expanded, targetBodyHeightPx, reducedMotion) {
    val goal = if (expanded) targetBodyHeightPx else 0f
    if (expanded && goal > 1f) {
      lastPeakBodyHeightPx = goal
    }
    if (expanded && !hasSnappedInitial && goal > 0f) {
      animatedBodyHeightPx.snapTo(goal)
      hasSnappedInitial = true
      return@LaunchedEffect
    }
    if (!expanded) {
      hasSnappedInitial = true
    }
    if (reducedMotion) {
      animatedBodyHeightPx.snapTo(goal)
    } else {
      animatedBodyHeightPx.animateTo(
        targetValue = goal,
        animationSpec = if (expanded) {
          FluidExpandableSearchMotion.openHeightSpec()
        } else {
          FluidExpandableSearchMotion.closeHeightSpec()
        },
      )
    }
    if (!expanded && animatedBodyHeightPx.value <= 0.5f) {
      keepBodyMounted = false
    }
  }

  // --- Stacco elastico barra ↔ goccia `×` nello stesso campo SDF `GlassBody8` (F8.142c) ---
  val useClearDroplet = clearDroplet && trailing == null
  val dropletOut = useClearDroplet && query.isNotEmpty()
  val dropletProgress = remember { Animatable(if (dropletOut) 1f else 0f) }
  var dropletMerging by remember { mutableStateOf(false) }
  LaunchedEffect(dropletOut, reducedMotion) {
    val target = if (dropletOut) 1f else 0f
    if (reducedMotion) {
      dropletMerging = false
      dropletProgress.snapTo(target)
    } else {
      dropletMerging = !dropletOut && dropletProgress.value > FluidInputMotion.RestMergedThreshold
      dropletProgress.animateTo(
        targetValue = target,
        animationSpec = if (dropletOut) {
          FluidInputMotion.DropletSeparateSpring
        } else {
          FluidInputMotion.dropletMergeSpec()
        },
      )
      dropletMerging = false
    }
  }
  val dropletInteractiveState = rememberUpdatedState(dropletOut)
  val showDropletLayer by remember {
    derivedStateOf { dropletInteractiveState.value || dropletProgress.value > FluidInputMotion.RestMergedThreshold }
  }
  val dropletPress = rememberFluidPressState(FluidPressFeedback.Expand)

  val searchInk = rememberGlassInk()
  val searchTint = if (onPhoto) GlassDefaults.floatingTintOnPhoto() else GlassDefaults.floatingTint()
  val searchOptics = remember { GlassDefaults.optics(GlassRole.Floating) }
  val shadowReachDp = remember(searchOptics) { glassTravelShadowReachDp(searchOptics) }
  val bleedDp = remember(shadowReachDp) {
    max(FluidExpandableSearchDefaults.StageBleedMin.value, shadowReachDp + 8f).dp
  }
  val bleedPx = with(density) { bleedDp.toPx() }
  val cornerRadiusPx = with(density) { FluidExpandableSearchDefaults.CornerRadius.toPx() }
  val headerMinHeightPx = with(density) { FluidExpandableSearchDefaults.HeaderMinHeight.roundToPx() }
  val maxDropletPx = with(density) { FluidExpandableSearchDefaults.MaxDropletDiameter.toPx() }
  val maxResultsHeightPx = with(density) { maxResultsHeight.coerceAtLeast(80.dp).roundToPx() }
  val halfTouchTargetPx = with(density) { 24.dp.toPx() }

  // Misura corrente letta in fase di disegno dal palco AGSL senza ricomporre né ricatturare a riposo:
  // [0] = larghezza totale, [1] = altezza totale, [2] = altezza testata.
  val measuredSize = remember { floatArrayOf(320f, headerMinHeightPx.toFloat(), headerMinHeightPx.toFloat()) }
  var measuredHeaderPx by remember(headerMinHeightPx) { mutableFloatStateOf(headerMinHeightPx.toFloat()) }
  val shapeCache = remember { ExpandableSearchShapeCache() }
  val initialShape = remember(density, bleedPx, cornerRadiusPx, headerMinHeightPx, maxDropletPx, rtl) {
    shapeCache.shape(
      widthPx = 320f,
      totalHeightPx = headerMinHeightPx.toFloat(),
      headerHeightPx = headerMinHeightPx.toFloat(),
      maxDropletPx = maxDropletPx,
      density = density.density,
      cornerRadiusPx = cornerRadiusPx,
      bleedPx = bleedPx,
      detach = if (dropletOut) 1f else 0f,
      merging = false,
      rtl = rtl,
      heightMoving = false,
      pressProgress = 0f,
      touchX = Float.NaN,
      touchY = Float.NaN,
      reducedMotion = reducedMotion,
      heightMotionWeight = 0f,
    )
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      val w = measuredSize[0]
      val totalH = measuredSize[1]
      val headerH = measuredSize[2]
      val targetGoal = if (expanded) targetBodyHeightPx else 0f
      val heightMoving = !reducedMotion && kotlin.math.abs(animatedBodyHeightPx.value - targetGoal) > 0.75f
      val openFrac = if (lastPeakBodyHeightPx > 1f) {
        (animatedBodyHeightPx.value / lastPeakBodyHeightPx).coerceIn(0f, 1f)
      } else {
        0f
      }
      val heightMotionWeight = if (heightMoving) (4f * openFrac * (1f - openFrac)).coerceIn(0f, 1f) * 0.35f else 0f
      val d = if (useClearDroplet) dropletProgress.value else 0f
      val m = if (useClearDroplet) dropletMerging else false
      val pressProgress = if (dropletInteractiveState.value) dropletPress.progress.fastCoerceIn(0f, 1f) else 0f
      val diameter = min(headerH, maxDropletPx)
      val dropCenterX = if (rtl) diameter * 0.5f else w - diameter * 0.5f
      val dropCenterY = headerH * 0.5f
      val touchPos = dropletPress.glow
      val stageTouchX = if (touchPos.isSpecified) dropCenterX + (touchPos.x - halfTouchTargetPx) else dropCenterX
      val stageTouchY = if (touchPos.isSpecified) dropCenterY + (touchPos.y - halfTouchTargetPx) else dropCenterY
      shapeCache.shape(
        widthPx = w,
        totalHeightPx = totalH,
        headerHeightPx = headerH,
        maxDropletPx = maxDropletPx,
        density = density.density,
        cornerRadiusPx = cornerRadiusPx,
        bleedPx = bleedPx,
        detach = d,
        merging = m,
        rtl = rtl,
        heightMoving = heightMoving,
        pressProgress = pressProgress,
        touchX = if (pressProgress > 0.001f) stageTouchX else Float.NaN,
        touchY = if (pressProgress > 0.001f) stageTouchY else Float.NaN,
        reducedMotion = reducedMotion,
        heightMotionWeight = heightMotionWeight,
      )
    },
    progress = { 1f },
  )

  val submit = {
    if (onSearch != null) {
      onSearch()
    } else {
      keyboard?.hide()
      focusManager.clearFocus()
    }
  }

  Layout(
    modifier = modifier
      .fillMaxWidth()
      .pointerInput(Unit) { detectTapGestures { } },
    content = {
      // 1. UNICO campo di vero vetro liquido AGSL (`GlassBody8`: 1 lastra o 2 lastre con goccia `×`), allargato del bleed.
      Box(
        Modifier
          .layoutId(ExpandableSearchStageSlot)
          .fluidPhysicsSurfaceInked(
            state = physicsState,
            backdrop = backdrop,
            tint = searchTint,
            role = GlassRole.Floating,
            optics = searchOptics,
            pressState = null,
            ink = searchInk,
            planeJourney = false,
          ),
      )

      // 2. Contenuto (corpo ricerca + separatore + chip + risultati, più goccia `×` esterna quando attiva).
      Box(
        modifier = Modifier
          .layoutId(ExpandableSearchContentSlot)
          .fillMaxWidth(),
      ) {
        GlassInkContent(searchInk, scheme.onSurface) {
          val adaptiveInk = LocalContentColor.current
          Layout(
            content = {
              // Figlio 0: corpo principale (testata + risultati) ritagliato sul bordo continuo `28 dp`.
              Box(
                modifier = Modifier.fluidClip(ExpandableSearchShape),
              ) {
                Layout(
                  content = {
                    // Sub-figlio 0: riga superiore della barra di ricerca (sempre presente, altezza minima 52 dp).
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FluidExpandableSearchDefaults.HeaderMinHeight)
                        .padding(
                          start = FluidSearchFieldDefaults.IconInset,
                          end = if (useClearDroplet) FluidSearchFieldDefaults.IconInset else 8.dp,
                          top = 4.dp,
                          bottom = 4.dp,
                        ),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      FluidIcon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(FluidSearchFieldDefaults.IconSize),
                      )
                      Box(
                        modifier = Modifier
                          .weight(1f)
                          .padding(start = 10.dp, end = 6.dp),
                        contentAlignment = Alignment.CenterStart,
                      ) {
                        BasicTextField(
                          value = query,
                          onValueChange = onQueryChange,
                          singleLine = true,
                          textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                          cursorBrush = SolidColor(scheme.primary),
                          keyboardOptions = keyboardOptions,
                          keyboardActions = KeyboardActions(onSearch = { submit() }),
                          modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .fluidNotificationFocusedField(),
                          decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                              val hint = placeholder ?: labels.search
                              if (query.isEmpty() && hint.isNotEmpty()) {
                                Text(
                                  text = hint,
                                  style = MaterialTheme.typography.bodyLarge,
                                  color = scheme.onSurfaceVariant,
                                  maxLines = 1,
                                  overflow = TextOverflow.Ellipsis,
                                )
                              }
                              inner()
                            }
                          },
                        )
                      }
                      if (!useClearDroplet) {
                        AnimatedVisibility(
                          visible = query.isNotEmpty(),
                          enter = fadeIn(FluidMotion.fadeIn(140)) + scaleIn(
                            animationSpec = if (reducedMotion) snap() else FluidInputMotion.DropletSeparateSpring,
                            initialScale = 0.6f,
                          ),
                          exit = fadeOut(FluidMotion.fadeOut(120)) + scaleOut(FluidMotion.fadeOut(120), targetScale = 0.6f),
                        ) {
                          SearchClearButton(label = labels.clear, onClick = { onQueryChange("") })
                        }
                      }
                      if (trailing != null) {
                        trailing()
                      }
                    }

                    // Sub-figlio 1: corpo espandibile (separatore sottilissimo + chip opzionali + risultati),
                    // con dissolvenza calibrata per non tagliare lettere durante apertura/chiusura.
                    if (keepBodyMounted) {
                      Column(
                        modifier = Modifier
                          .fillMaxWidth()
                          .graphicsLayer {
                            alpha = if (reducedMotion) {
                              if (expanded) 1f else 0f
                            } else if (expanded && !hasSnappedInitial) {
                              1f
                            } else {
                              val denom = max(lastPeakBodyHeightPx, 1f)
                              val frac = (animatedBodyHeightPx.value / denom).coerceIn(0f, 1f)
                              FluidExpandableSearchMotion.bodyContentAlpha(frac, opening = expanded)
                            }
                          }
                          .then(if (!expanded) Modifier.clearAndSetSemantics {} else Modifier),
                      ) {
                        FluidHairline(
                          modifier = Modifier.padding(horizontal = FluidExpandableSearchDefaults.DividerHorizontalInset),
                        )
                        if (chips != null) {
                          chips()
                        }
                        results()
                      }
                    }
                  },
                ) { innerMeasurables, innerConstraints ->
                  val bodyW = innerConstraints.maxWidth.coerceAtLeast(1)
                  val headerConstraints = Constraints(
                    minWidth = bodyW,
                    maxWidth = bodyW,
                    minHeight = headerMinHeightPx,
                    maxHeight = innerConstraints.maxHeight,
                  )
                  val headerPlaceable = innerMeasurables[0].measure(headerConstraints)
                  measuredSize[2] = headerPlaceable.height.toFloat()
                  if (kotlin.math.abs(measuredHeaderPx - headerPlaceable.height.toFloat()) > 0.5f) {
                    measuredHeaderPx = headerPlaceable.height.toFloat()
                  }

                  val bodyMeasurable = innerMeasurables.getOrNull(1)
                  val availableForBody = if (innerConstraints.hasBoundedHeight) {
                    (innerConstraints.maxHeight - headerPlaceable.height).coerceIn(0, maxResultsHeightPx)
                  } else {
                    maxResultsHeightPx
                  }
                  val bodyPlaceable = bodyMeasurable?.measure(
                    Constraints(
                      minWidth = bodyW,
                      maxWidth = bodyW,
                      minHeight = 0,
                      maxHeight = availableForBody,
                    ),
                  )

                  val measuredTarget = if (expanded && bodyPlaceable != null) bodyPlaceable.height.toFloat() else 0f
                  if (targetBodyHeightPx != measuredTarget) {
                    targetBodyHeightPx = measuredTarget
                  }

                  val visibleBodyPx = when {
                    reducedMotion -> if (expanded && bodyPlaceable != null) bodyPlaceable.height else 0
                    expanded && !hasSnappedInitial && bodyPlaceable != null -> bodyPlaceable.height
                    else -> animatedBodyHeightPx.value.roundToInt().coerceIn(0, availableForBody)
                  }

                  val totalHeight = (headerPlaceable.height + visibleBodyPx).coerceIn(
                    innerConstraints.minHeight.coerceAtMost(headerPlaceable.height + availableForBody),
                    innerConstraints.maxHeight,
                  )
                  layout(bodyW, totalHeight) {
                    headerPlaceable.placeRelative(0, 0)
                    if (bodyPlaceable != null && visibleBodyPx > 0) {
                      bodyPlaceable.placeRelative(0, headerPlaceable.height)
                    }
                  }
                }
              }

              // Figlio 1 (opzionale): goccia `×` staccabile a lato della testata (bersaglio >= 48 dp + croce elastica).
              if (useClearDroplet && showDropletLayer) {
                val diameterDp = with(density) { min(measuredHeaderPx, maxDropletPx).toDp() }
                Box(
                  modifier = Modifier.size(diameterDp.coerceAtLeast(48.dp)),
                  contentAlignment = Alignment.Center,
                ) {
                  val touchModifier = if (dropletOut) {
                    Modifier
                      .requiredSize(48.dp)
                      .semantics { contentDescription = labels.clear }
                      .fluidPressable(
                        onClick = { onQueryChange("") },
                        role = Role.Button,
                        feedback = FluidPressFeedback.Expand,
                        pressState = dropletPress,
                      )
                  } else {
                    Modifier.clearAndSetSemantics {}
                  }
                  Box(modifier = touchModifier, contentAlignment = Alignment.Center) {
                    val crossColor = adaptiveInk.copy(alpha = 0.78f)
                    Canvas(
                      modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                          val p = dropletProgress.value
                          val isMerging = dropletMerging
                          val a = if (reducedMotion) {
                            if (dropletOut) 1f else 0f
                          } else {
                            FluidInputMotion.dropletCrossAlpha(p)
                          }
                          val s = if (reducedMotion) 1f else FluidInputMotion.dropletCrossScale(p, merging = isMerging)
                          val diameter = min(measuredSize[2], maxDropletPx)
                          val gap = diameter * FluidInputMotion.DropletGapRatio
                          val kickPx = if (reducedMotion) {
                            0f
                          } else {
                            FluidInputMotion.dropletLandingKickPx(gap, diameter, p, merging = isMerging)
                          }
                          alpha = a
                          scaleX = s
                          scaleY = s
                          translationX = if (rtl) -kickPx else kickPx
                          val blurPx = if (reducedMotion) {
                            0f
                          } else {
                            with(density) { FluidInputMotion.dropletCrossBlurDp(p).dp.toPx() }
                          }
                          renderEffect = if (blurSupported && blurPx > 0.25f) {
                            BlurEffect(blurPx, blurPx, TileMode.Decal)
                          } else {
                            null
                          }
                        },
                    ) {
                      val arm = size.minDimension * 0.30f
                      val stroke = 2.1.dp.toPx()
                      drawLine(
                        color = crossColor,
                        start = center + Offset(-arm, -arm),
                        end = center + Offset(arm, arm),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                      )
                      drawLine(
                        color = crossColor,
                        start = center + Offset(-arm, arm),
                        end = center + Offset(arm, -arm),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                      )
                    }
                  }
                }
              }
            },
          ) { outerMeasurables, outerConstraints ->
            val totalW = outerConstraints.maxWidth.coerceAtLeast(1)
            val currentHeaderH = max(measuredSize[2], headerMinHeightPx.toFloat())
            val geo = fluidExpandableSearchDropletGeometry(
              totalWidthPx = totalW.toFloat(),
              totalHeightPx = max(measuredSize[1], currentHeaderH),
              headerHeightPx = currentHeaderH,
              maxDropletPx = maxDropletPx,
              detach = if (useClearDroplet) dropletProgress.value else 0f,
              merging = if (useClearDroplet) dropletMerging else false,
              rtl = rtl,
            )
            val bodyW = geo.bodyWidthPx.roundToInt().coerceIn(1, totalW)
            val bodyPlaceable = outerMeasurables[0].measure(
              Constraints(
                minWidth = bodyW,
                maxWidth = bodyW,
                minHeight = outerConstraints.minHeight,
                maxHeight = outerConstraints.maxHeight,
              ),
            )
            val dropletPlaceable = outerMeasurables.getOrNull(1)?.measure(
              Constraints(minWidth = 0, maxWidth = totalW, minHeight = 0, maxHeight = bodyPlaceable.height),
            )
            layout(totalW, bodyPlaceable.height) {
              bodyPlaceable.placeRelative(0, 0)
              if (dropletPlaceable != null) {
                val dropDiam = min(measuredSize[2], maxDropletPx)
                val dropTop = ((measuredSize[2] - dropletPlaceable.height) * 0.5f).roundToInt().coerceAtLeast(0)
                val dropX = (totalW - ((dropDiam + dropletPlaceable.width) * 0.5f)).roundToInt()
                  .coerceIn(0, (totalW - dropletPlaceable.width).coerceAtLeast(0))
                dropletPlaceable.placeRelative(dropX, dropTop)
              }
            }
          }
        }
      }
    },
  ) { measurables, constraints ->
    val contentMeasurable = measurables.first { it.layoutId === ExpandableSearchContentSlot }
    val stageMeasurable = measurables.first { it.layoutId === ExpandableSearchStageSlot }
    val contentPlaceable = contentMeasurable.measure(constraints)
    val w = contentPlaceable.width.coerceAtLeast(1)
    val h = contentPlaceable.height.coerceAtLeast(1)
    measuredSize[0] = w.toFloat()
    measuredSize[1] = h.toFloat()
    val bleedInt = ceil(bleedPx).toInt()
    val stagePlaceable = stageMeasurable.measure(
      Constraints.fixed(w + bleedInt * 2, h + bleedInt * 2),
    )
    layout(w, h) {
      stagePlaceable.place(-bleedInt, -bleedInt)
      contentPlaceable.place(0, 0)
    }
  }
}

/** Fila di chip categoria/filtro interni al vetro: superfici tonali pulite, zero vetro-su-vetro, rimbalzo elastico alla selezione. */
@Composable
private fun FluidExpandableSearchCategoryStrip(
  categories: List<FluidSearchCategory>,
  selectedCategoryId: String?,
  interactive: Boolean,
  onSelect: (String) -> Unit,
) {
  val scroll = rememberScrollState()
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(scroll)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (category in categories) {
      key(category.id) {
        FluidExpandableSearchCategoryChip(
          category = category,
          isSelected = category.id == selectedCategoryId,
          interactive = interactive,
          onClick = { onSelect(category.id) },
        )
      }
    }
  }
}

/**
 * Singolo chip filtro/categoria di [FluidExpandableSearch] (F8.142c):
 * superficie tonale pulita (zero vetro-su-vetro) con risposta tattile/elastica al tocco e alla selezione
 * (`0,94 → 1,06 → 1,0` + transizione fluida di tinta/bordo/inchiostro + aptica [FluidHapticEvent.Tick]),
 * completamente piatta/istantanea con `reducedMotion`.
 */
@Composable
private fun FluidExpandableSearchCategoryChip(
  category: FluidSearchCategory,
  isSelected: Boolean,
  interactive: Boolean,
  onClick: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  val motion = LocalFluidMotionPolicy.current
  val reducedMotion = motion.reducedMotion

  val selectionScale = remember { Animatable(1f) }
  var wasSelected by remember { mutableStateOf(isSelected) }
  LaunchedEffect(isSelected, reducedMotion) {
    val newlySelected = isSelected && !wasSelected
    val newlyDeselected = !isSelected && wasSelected
    wasSelected = isSelected
    when {
      reducedMotion -> selectionScale.snapTo(1f)
      newlySelected -> {
        selectionScale.animateTo(
          targetValue = FluidExpandableSearchMotion.ChipSelectDipScale,
          animationSpec = FluidExpandableSearchMotion.chipSelectDipSpec(motion.specScale),
        )
        selectionScale.animateTo(
          targetValue = 1f,
          animationSpec = FluidExpandableSearchMotion.chipSelectBounceSpec(),
          initialVelocity = FluidExpandableSearchMotion.ChipSelectBounceVelocity,
        )
      }
      newlyDeselected -> {
        selectionScale.animateTo(1f, FluidMotion.snappy())
      }
    }
  }

  val tintProgress by animateFloatAsState(
    targetValue = if (isSelected) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.instant(),
    label = "search filter chip tint",
  )

  val unselectedBg = scheme.onSurface.copy(alpha = if (darkSide) 0.10f else 0.06f)
  val selectedBg = scheme.primary.copy(alpha = if (darkSide) 0.28f else 0.14f)
  val bg = lerp(unselectedBg, selectedBg, tintProgress)

  val selectedBorder = scheme.primary.copy(alpha = if (darkSide) 0.45f else 0.30f)
  val borderColor = lerp(Color.Transparent, selectedBorder, tintProgress)

  val ink = lerp(scheme.onSurface, scheme.primary, tintProgress)

  Row(
    modifier = Modifier
      .graphicsLayer {
        val s = if (reducedMotion) 1f else selectionScale.value
        scaleX = s
        scaleY = s
      }
      .heightIn(min = 36.dp)
      .then(
        if (interactive) {
          Modifier
            .fluidPressable(
              onClick = onClick,
              role = Role.Button,
              haptic = FluidHapticEvent.Tick,
              focusShape = FluidCapsuleShape,
              grip = FluidPressGrip.YieldsToScroll,
            )
            .semantics { selected = isSelected }
        } else {
          Modifier
        },
      )
      .fluidClip(FluidCapsuleShape)
      .background(bg, FluidCapsuleShape)
      .then(if (tintProgress > 0.01f) Modifier.border(0.75.dp, borderColor, FluidCapsuleShape) else Modifier)
      .padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (category.icon != null) {
      FluidIcon(
        imageVector = category.icon,
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(15.dp),
      )
    }
    Text(
      text = category.label,
      style = MaterialTheme.typography.labelLarge.copy(
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
      ),
      color = ink,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Lista dei risultati dentro il corpo unico di vetro: righe pulite senza vetro annidato. */
@Composable
private fun FluidExpandableSearchResultsList(
  results: List<FluidSearchResultItem>,
  emptyMessage: String,
  interactive: Boolean,
  onResultClick: (FluidSearchResultItem) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  if (results.isEmpty()) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 22.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = emptyMessage,
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    return
  }
  val scroll = rememberScrollState()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(scroll)
      .padding(horizontal = 6.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    for (item in results) {
      val rowAlpha = if (item.enabled) 1f else 0.45f
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = FluidExpandableSearchDefaults.ResultRowMinHeight)
          .fluidClip(ExpandableSearchRowShape)
          .then(
            if (interactive && item.enabled) {
              Modifier.fluidRowPressable(
                onClick = { onResultClick(item) },
                enabled = true,
                shape = ExpandableSearchRowShape,
                role = Role.Button,
              )
            } else {
              Modifier
            },
          )
          .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (item.icon != null) {
          Box(
            modifier = Modifier
              .size(32.dp)
              .background(
                scheme.onSurface.copy(alpha = (if (darkSide) 0.10f else 0.06f) * rowAlpha),
                ContinuousCornerShape(10.dp),
              ),
            contentAlignment = Alignment.Center,
          ) {
            FluidIcon(
              imageVector = item.icon,
              contentDescription = null,
              tint = scheme.onSurface.copy(alpha = 0.80f * rowAlpha),
              modifier = Modifier.size(18.dp),
            )
          }
        }
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurface.copy(alpha = rowAlpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (!item.subtitle.isNullOrBlank()) {
            Text(
              text = item.subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = scheme.onSurfaceVariant.copy(alpha = rowAlpha),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (!item.categoryLabel.isNullOrBlank()) {
          Text(
            text = item.categoryLabel,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.85f * rowAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
