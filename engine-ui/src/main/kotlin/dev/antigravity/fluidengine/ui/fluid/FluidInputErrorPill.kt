package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneShape
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedBody
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.theme.contrastRatio
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Curve e costanti locali per il campo di testo a goccia ([FluidTextField]) e la pillola d'errore in vetro tinto
 * ([FluidInputErrorPill]) — Ondata B · P6 (F8.142b).
 *
 * Ispirazione di curva/tempi: `bilalgursen/liquid-glass` (MIT, vedi `LICENSES/LiquidGlassWeb-F8142.md`).
 * Implementazione 100% nativa Kotlin / Jetpack Compose + campo SDF AGSL `GlassBody8` (GPL-3.0). Tenute locali per
 * non toccare `FluidMotion.kt`.
 */
internal object FluidInputMotion {
  /** Durata secca della scossa di errore del campo: 200 ms. */
  const val ShakeDurationMillis: Int = 200

  /** Passi orizzontali della scossa in dp: 5 intervalli da 40 ms ciascuno. */
  val ShakeStepsDp: FloatArray = floatArrayOf(0f, -2f, 2f, -2f, 2f, 0f)

  /** Easing `easeIn` per ogni passo della scossa (`cubic-bezier(0.42, 0, 1, 1)`). */
  val ShakeStepEasing: Easing = CubicBezierEasing(0.42f, 0f, 1f, 1f)

  /** Spazio fra la coda del campo e la goccia `×` staccata, in frazione del diametro della goccia. */
  const val DropletGapRatio: Float = 0.25f

  /** Spostamento totale riservato alla goccia `×` staccata: diametro + spazio (1,25×). */
  const val DropletApartRatio: Float = 1f + DropletGapRatio

  /** Soglie di quiete della goccia `×` per evitare micro-passi e ricatture a riposo. */
  const val RestMergedThreshold: Float = 0.015f
  const val RestApartThreshold: Float = 0.985f

  /** Finestra di strozzatura del ponte liquido AGSL `GlassBody8` in stacco (`0 → 1`) e rifusione (`1 → 0`). */
  const val DetachNeckPinchStart: Float = 0.68f
  const val DetachNeckPinchEnd: Float = 0.92f
  const val MergeNeckFullAt: Float = 0.82f

  /**
   * Smorzamento e rigidezza dello stacco elastico della goccia `×` (F8.142c):
   * `ζ = 0,60`, `k = 340` (`ω ≈ 18,44 rad/s`, `ω_d ≈ 14,75 rad/s`). Produce un singolo leggero rimbalzo
   * elastico pulito (`+9,48%` a `~213 ms`, secondo passaggio impercettibile `-0,9%`, quiete prima di `~550 ms`).
   */
  const val DropletDetachDamping: Float = 0.60f
  const val DropletDetachStiffness: Float = 340f
  const val DropletDetachVisibilityThreshold: Float = 0.003f

  /** Picco analitico di `(detach - 1)` per `ζ = 0,60`: `exp(-π·0,60 / 0,80) ≈ 0,0948`. */
  const val DropletDetachPeakOvershoot: Float = 0.0948f

  /** Respiro elastico massimo della goccia `×` all'atterraggio dopo la rottura del collo (`~1,055×`). */
  const val DropletLandingBreathAmplitude: Float = 0.055f

  /** Leggero calcio elastico verso l'esterno della goccia `×` all'atterraggio, in frazione del varco. */
  const val DropletLandingKickRatio: Float = 0.35f

  /** Leggero rinculo elastico del corpo del campo allo scatto del ponte liquido, in frazione dell'oltrepasso. */
  const val DropletBodyOvershootGain: Float = 0.55f

  /** Smorzamento e rigidezza della rifusione della goccia `×` nel corpo (`ω = 21.5 rad/s`, `ζ = 0.90`, ~195 ms, zero rimbalzo). */
  const val DropletMergeDamping: Float = 0.90f
  const val DropletMergeStiffness: Float = 460f

  /** Molla di separazione elastica condivisa tra [FluidTextField], [FluidExpandableSearch] e [FluidSearchField]. */
  val DropletSeparateSpring: SpringSpec<Float> = spring(
    dampingRatio = DropletDetachDamping,
    stiffness = DropletDetachStiffness,
    visibilityThreshold = DropletDetachVisibilityThreshold,
  )

  fun dropletDetachSpec(): SpringSpec<Float> = DropletSeparateSpring
  fun dropletMergeSpec(): SpringSpec<Float> = FluidMotion.tuned(DropletMergeDamping, DropletMergeStiffness)

  /** Pillola d'errore: ingresso dal basso con molla morbida (`bounce = 0.2`, `visualDuration = 0.20 s`). */
  const val ErrorPillEnterOffsetDp: Float = 20f
  const val ErrorPillEnterScale: Float = 0.90f
  const val ErrorPillEnterBlurDp: Float = 4f
  const val ErrorPillEnterDamping: Float = 0.80f
  // ω = 2π / (0.20 * 1.2) ≈ 26.18 rad/s → k = ω² ≈ 685.39
  val ErrorPillEnterStiffness: Float = ((2.0 * PI / (0.20 * 1.2)).let { it * it }).toFloat()

  /** Pillola d'errore: uscita morbida verso l'alto in dissolvenza/sfocatura in 300 ms. */
  const val ErrorPillExitOffsetDp: Float = -18f
  const val ErrorPillExitScale: Float = 1.14f
  const val ErrorPillExitBlurDp: Float = 8f
  const val ErrorPillExitMillis: Int = 300
  val ErrorPillExitEasing: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

  /** Dissolvenza sobria con movimento ridotto attivo (nessuno spostamento, scala né sfocatura). */
  const val ErrorPillReducedFadeMillis: Int = 150

  fun errorPillEnterSpring(): SpringSpec<Float> = FluidMotion.tuned(ErrorPillEnterDamping, ErrorPillEnterStiffness)

  /**
   * Spostamento orizzontale in dp della scossa di errore a [elapsedMs] ms (0..200).
   * Ogni passo fra due vertici di [ShakeStepsDp] usa [ShakeStepEasing]. Pura e deterministica.
   */
  fun shakeOffsetDp(elapsedMs: Float): Float {
    if (elapsedMs <= 0f || elapsedMs >= ShakeDurationMillis) return 0f
    val intervals = ShakeStepsDp.size - 1
    val stepMs = ShakeDurationMillis.toFloat() / intervals
    val index = (elapsedMs / stepMs).toInt().coerceIn(0, intervals - 1)
    val localT = ((elapsedMs - index * stepMs) / stepMs).coerceIn(0f, 1f)
    val eased = ShakeStepEasing.transform(localT)
    val from = ShakeStepsDp[index]
    val to = ShakeStepsDp[index + 1]
    return from + (to - from) * eased
  }

  /**
   * Coordinata del collo liquido (`-1` separati del tutto, `0` rottura del ponte, `+1` menisco pieno tangente ai lobi)
   * per il campo SDF reale `GlassBody8` di [FluidTextField], al progresso [detach] (`0` = corpo unico, `1` = goccia
   * staccata) e verso [merging]. Pura.
   */
  fun dropletNeck(detach: Float, merging: Boolean): Float {
    if (!detach.isFinite() || detach <= RestMergedThreshold) return -1f
    if (detach >= RestApartThreshold && !merging) return -1f
    return if (!merging) {
      val hold = 1f - glassContentSmoothstep(DetachNeckPinchStart, DetachNeckPinchEnd, detach)
      -1f + 2f * hold
    } else {
      val rise = 1f - glassContentSmoothstep(MergeNeckFullAt, RestApartThreshold, detach)
      -1f + 2f * rise
    }
  }

  /**
   * Forza normalizzata del collo (`0..1`) dedotta da [dropletNeck]: `0` a corpo unico e a goccia separata, positiva
   * mentre il ponte liquido AGSL unisce corpo e goccia. Pura.
   */
  fun dropletNeckStrength(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= RestMergedThreshold || p >= DetachNeckPinchEnd) return 0f
    val rise = glassContentSmoothstep(RestMergedThreshold, 0.25f, p)
    val hold = 1f - glassContentSmoothstep(DetachNeckPinchStart, DetachNeckPinchEnd, p)
    return (rise * hold).coerceIn(0f, 1f)
  }

  /**
   * Fattore di scala elastico della goccia `×` all'atterraggio dopo la rottura del collo liquido (`1,0` a riposo,
   * in rifusione e sotto `detach <= 1`; picco `~1,055×` al massimo dell'oltrepasso della molla [DropletSeparateSpring]).
   * Vive nella geometria SDF `PhysicsPlaneShape` (mai in un `graphicsLayer` sopra il vetro). Pura.
   */
  fun dropletLandingScale(detach: Float, merging: Boolean = false): Float {
    if (merging || !detach.isFinite() || detach <= 1f) return 1f
    val normalized = ((detach - 1f) / DropletDetachPeakOvershoot).coerceIn(0f, 1.35f)
    return 1f + DropletLandingBreathAmplitude * normalized
  }

  /**
   * Leggero slancio elastico verso l'esterno (in pixel, dentro il bleed del palco AGSL) della goccia `×` durante
   * l'oltrepasso dopo lo stacco; `0` a riposo, in rifusione e con `reducedMotion`. Pura.
   */
  fun dropletLandingKickPx(
    gapPx: Float,
    diameterPx: Float,
    detach: Float,
    merging: Boolean = false,
  ): Float {
    if (merging || !detach.isFinite() || detach <= 1f || gapPx <= 0f || diameterPx <= 0f) return 0f
    val normalized = ((detach - 1f) / DropletDetachPeakOvershoot).coerceIn(0f, 1.35f)
    val maxKick = minOf(gapPx * DropletLandingKickRatio, diameterPx * 0.10f)
    return maxKick * normalized
  }

  /**
   * Opacità della croce `×` dentro la goccia al progresso [progress] (`0` = fusa, `1` = staccata).
   * Entra nitida quando la goccia completa il distacco, ed esce per prima alla rifusione.
   */
  fun dropletCrossAlpha(progress: Float): Float = ((progress - 0.52f) / 0.42f).coerceIn(0f, 1f)

  /**
   * Scala della croce `×` dentro la goccia: da `0,40` a `1,0` seguendo [dropletCrossAlpha], e durante l'atterraggio
   * elastico (`progress > 1` in stacco) respira all'unisono col vetro (`~1,055×`).
   */
  fun dropletCrossScale(progress: Float, merging: Boolean = false): Float =
    (0.40f + 0.60f * dropletCrossAlpha(progress)) * dropletLandingScale(progress, merging)

  /** Sfocatura della croce `×` in dp (solo API 31+ senza movimento ridotto): da `5 dp` a `0`. */
  fun dropletCrossBlurDp(progress: Float): Float = (1f - dropletCrossAlpha(progress)) * 5f
}

/** Valori di serie per [FluidInputErrorPill]. */
object FluidInputErrorPillDefaults {
  /** Durata standard di permanenza prima dell'uscita automatica (opt-in con `hideAfterMillis = AutoHideMillis`). */
  const val AutoHideMillis: Long = 2000L

  /** Permanenza continua finché lo stato di errore è attivo (default sicuro e accessibile). */
  const val PersistentMillis: Long = 0L

  val HorizontalPadding: Dp = 14.dp
  val VerticalPadding: Dp = 7.dp
  const val MinContrastRatio: Float = 4.5f
  internal val MaxCornerRadius: Dp = 20.dp
  internal val StageBleedMin: Dp = 20.dp
}

/**
 * Ricetta risolta per la pillola d'errore in **vero vetro liquido tinto** (`GlassTintMode.Colored` su `GlassBody8`).
 * Nessun gradiente dipinto né bordo finto: rifrazione, filo speculare tinto e alone d'ombra vengono dallo shader
 * reale dell'engine, con contrasto WCAG ≥ 4,5:1 garantito sul corpo vetroso e sul ripiego.
 */
@Immutable
internal data class FluidInputErrorPillColors(
  val glassTint: GlassTint,
  val fill: Color,
  val content: Color,
)

/**
 * Calcola la tinta di vetro liquido reale ([GlassTintMode.Colored]) e l'inchiostro ad alto contrasto (≥ 4,5:1 WCAG)
 * per [FluidInputErrorPill] in tema chiaro, scuro, AMOLED e alto contrasto. Pura e provabile su JVM.
 */
internal fun fluidInputErrorPillColors(
  errorColor: Color,
  surfaceColor: Color,
  darkSide: Boolean,
  highContrast: Float = 0f,
): FluidInputErrorPillColors {
  val hc = highContrast.coerceIn(0f, 1f)
  // Copertura vitrea calibrata: lascia passare luce e colore dello sfondo (~20%) mantenendo leggibile il bianco
  // anche sul fondo chiaro puro (#FFFFFF) e salendo leggermente con l'alto contrasto di sistema.
  val coverage = ((if (darkSide) 0.78f else 0.80f) + 0.10f * hc).coerceAtMost(0.92f)
  val lab = oklab(errorColor.copy(alpha = 1f))
  val hue = atan2(lab[2], lab[1])
  val baseChroma = hypot(lab[1], lab[2]) * 0.94f
  val baseL = lab[0]

  val ink = Color.White
  val targetContrast = FluidInputErrorPillDefaults.MinContrastRatio * 1.06f // 4.77:1 margine sul corpo reale

  fun buildTint(lightness: Float): Color =
    oklchInGamut(lightness, baseChroma, hue).copy(alpha = coverage)

  fun worstContrast(tintColor: Color): Float {
    // Verifica sia sul composito diretto su superficie/bianco/nero sia sul corpo vero del materiale AGSL.
    val directSurface = tintColor.compositeOver(surfaceColor)
    val directLight = tintColor.compositeOver(Color.White)
    val directDark = tintColor.compositeOver(Color.Black)
    val recipe = glassRecipe(
      role = GlassRole.Interactive,
      widthDp = 160f,
      heightDp = 32f,
      darkSide = darkSide,
      optics = GlassDefaults.buttonOptics(),
      tint = tintColor,
      profile = GlassLiquidProfile.Default,
    )
    val agslSurface = glassPaintedBody(recipe, surfaceColor)
    val agslWorstLight = glassPaintedBody(recipe, if (darkSide) Color(0xFF2C2C2F) else Color.White)
    return minOf(
      contrastRatio(ink, directSurface),
      contrastRatio(ink, directLight),
      contrastRatio(ink, directDark),
      contrastRatio(ink, agslSurface),
      contrastRatio(ink, agslWorstLight),
    )
  }

  // Cerca la luminosità OKLab più fedele a `errorColor` che regga >= 4.77:1 su tutti i fondi e nel corpo AGSL.
  val chosenTint = if (worstContrast(buildTint(baseL)) >= targetContrast) {
    buildTint(baseL)
  } else {
    var lo = 0.18f
    var hi = baseL.coerceIn(0.18f, 0.90f)
    repeat(14) {
      val mid = (lo + hi) * 0.5f
      if (worstContrast(buildTint(mid)) >= targetContrast) {
        lo = mid
      } else {
        hi = mid
      }
    }
    buildTint(lo)
  }

  val fallbackColor = chosenTint.compositeOver(if (darkSide) Color(0xFF1A1012) else Color(0xFF8C1D18))
  val glassTint = GlassTint(
    overlay = chosenTint,
    fallback = fallbackColor,
    hairline = Color.Transparent,
    mode = GlassTintMode.Colored,
  )
  return FluidInputErrorPillColors(
    glassTint = glassTint,
    fill = chosenTint,
    content = ink,
  )
}

private object ErrorPillStageSlot
private object ErrorPillContentSlot

@Stable
private class ErrorPillShapeCache {
  private var lastW = Float.NaN
  private var lastH = Float.NaN
  private var lastBleed = Float.NaN
  private var lastScale = Float.NaN
  private var lastMaterialize = Float.NaN
  private var lastMaxCornerRadius = Float.NaN
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(
    widthPx: Float,
    heightPx: Float,
    bleedPx: Float,
    scale: Float,
    materialize: Float,
    maxCornerRadiusPx: Float = Float.POSITIVE_INFINITY,
  ): PhysicsPlaneShape {
    val cached = lastShape
    val clampedMat = materialize.coerceIn(0f, 1f)
    val safeScale = scale.coerceIn(0.5f, 1.35f)
    if (cached != null &&
      lastW == widthPx &&
      lastH == heightPx &&
      lastBleed == bleedPx &&
      lastScale == safeScale &&
      lastMaterialize == clampedMat &&
      lastMaxCornerRadius == maxCornerRadiusPx
    ) {
      return cached
    }
    val cx = bleedPx + widthPx * 0.5f
    val cy = bleedPx + heightPx * 0.5f
    val halfW = (widthPx * 0.5f * safeScale).coerceAtLeast(1f)
    val halfH = (heightPx * 0.5f * safeScale).coerceAtLeast(1f)
    val rect = Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    val radius = minOf(halfW, halfH, (maxCornerRadiusPx * safeScale).coerceAtLeast(1f))
    val resting = clampedMat >= 0.999f && kotlin.math.abs(safeScale - 1f) <= 0.001f
    val built = PhysicsPlaneShape(
      slabs = listOf(
        FluidForm.Slab(
          frame = rect,
          cornerRadii = FluidCornerRadii.all(radius),
          smoothing = 0f,
        ),
      ),
      nominalBlend = 0f,
      neck = -1f,
      pinch = PhysicsPlaneNeckPinch,
      materialize = clampedMat,
      motion = 0f,
      resting = resting,
      recipeShortPx = heightPx.coerceAtLeast(1f),
      softMaterialize = true,
    )
    lastW = widthPx
    lastH = heightPx
    lastBleed = bleedPx
    lastScale = safeScale
    lastMaterialize = clampedMat
    lastMaxCornerRadius = maxCornerRadiusPx
    lastShape = built
    return built
  }
}

/**
 * Pillola di errore in **vero vetro liquido tinto AGSL (`GlassBody8`)** da mostrare sotto un [FluidTextField]
 * (Ondata B · P6 · F8.142b).
 *
 * Costruita sul vero campo SDF dell'engine (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape` con tinta
 * [GlassTintMode.Colored]): zero gradienti a bolla, zero 3D finto dipinto in Canvas, solo rifrazione ottica reale,
 * bordino vetroso naturale dello shader e contrasto WCAG ≥ 4,5:1 garantito su chiaro, scuro e alto contrasto.
 *
 * Entra morbidamente dal basso (`+20 dp`, scala `0.90 → 1.0`, sfocatura testo `4 dp → 0` su API 31+) e, quando
 * l'errore rientra (o scade [hideAfterMillis]), esce verso l'alto in sfocatura e dissolvenza (`300 ms`). Con
 * «Riduci movimento» usa una dissolvenza secca (`150 ms`) senza spostamento, scala né sfocatura.
 *
 * Il testo va a capo liberamente senza taglio rigido a 2 righe né ellissi (R38 · FY-64): resta una pillola compatta
 * su una riga per i messaggi brevi al 100% e mostra l'istruzione intera anche in lingue lunghe e al 200% su 360 dp.
 *
 * Per chi usa il comportamento classico di `FluidTextField(supportingText = ..., isError = true)`, il testo di
 * supporto in linea resta invariato al 100%; questa pillola si usa direttamente accanto al campo oppure tramite
 * `FluidTextField(..., errorStyle = FluidTextFieldErrorStyle.Pill)`.
 */
@Composable
fun FluidInputErrorPill(
  message: String?,
  visible: Boolean = !message.isNullOrBlank(),
  modifier: Modifier = Modifier,
  hideAfterMillis: Long = FluidInputErrorPillDefaults.PersistentMillis,
  trigger: Int = 0,
  onShownChange: ((Boolean) -> Unit)? = null,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
) {
  val wantVisible = visible && !message.isNullOrBlank()
  val motion = LocalFluidMotionPolicy.current
  val reduced = motion.reducedMotion
  val motionScale = motion.specScale
  val density = LocalDensity.current
  val onShownChangedLatest by rememberUpdatedState(onShownChange)

  // Trattiene l'ultimo messaggio non vuoto finché l'animazione di uscita non termina.
  var displayMessage by remember { mutableStateOf(message?.takeIf { it.isNotBlank() }) }
  var mounted by remember { mutableStateOf(wantVisible) }
  var isShown by remember { mutableStateOf(false) }

  val alpha = remember { Animatable(0f) }
  val offsetYDp = remember { Animatable(if (reduced) 0f else FluidInputMotion.ErrorPillEnterOffsetDp) }
  val scale = remember { Animatable(if (reduced) 1f else FluidInputMotion.ErrorPillEnterScale) }
  val blurDp = remember { Animatable(if (reduced) 0f else FluidInputMotion.ErrorPillEnterBlurDp) }

  LaunchedEffect(wantVisible, message, trigger, hideAfterMillis, reduced) {
    if (wantVisible && !message.isNullOrBlank()) {
      displayMessage = message
      mounted = true
      if (!isShown) {
        isShown = true
        onShownChangedLatest?.invoke(true)
      }
      coroutineScope {
        val anim = launch {
          if (reduced) {
            offsetYDp.snapTo(0f)
            scale.snapTo(1f)
            blurDp.snapTo(0f)
            alpha.animateTo(1f, tween(FluidInputMotion.ErrorPillReducedFadeMillis))
          } else {
            offsetYDp.snapTo(FluidInputMotion.ErrorPillEnterOffsetDp)
            scale.snapTo(FluidInputMotion.ErrorPillEnterScale)
            blurDp.snapTo(FluidInputMotion.ErrorPillEnterBlurDp)
            alpha.snapTo(0f)
            val springSpec = FluidInputMotion.errorPillEnterSpring()
            launch { alpha.animateTo(1f, tween((160 * motionScale).roundToInt().coerceAtLeast(1))) }
            launch { offsetYDp.animateTo(0f, springSpec) }
            launch { scale.animateTo(1f, springSpec) }
            launch { blurDp.animateTo(0f, springSpec) }
          }
        }
        if (hideAfterMillis > 0L) {
          delay(hideAfterMillis)
          anim.cancel()
        } else {
          anim.join()
        }
      }
      if (hideAfterMillis > 0L) {
        if (isShown) {
          isShown = false
          onShownChangedLatest?.invoke(false)
        }
        animateErrorPillExit(alpha, offsetYDp, scale, blurDp, reduced, motionScale)
        mounted = false
      }
    } else if (mounted) {
      if (isShown) {
        isShown = false
        onShownChangedLatest?.invoke(false)
      }
      animateErrorPillExit(alpha, offsetYDp, scale, blurDp, reduced, motionScale)
      mounted = false
    }
  }

  val text = displayMessage
  if (!mounted || text.isNullOrBlank()) return

  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  val highContrast = LocalFluidSystemContrast.current
  val colors = remember(scheme.error, scheme.surface, darkSide, highContrast) {
    fluidInputErrorPillColors(
      errorColor = scheme.error,
      surfaceColor = scheme.surface,
      darkSide = darkSide,
      highContrast = highContrast,
    )
  }
  val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

  val shadowReachDp = remember { glassTravelShadowReachDp(GlassDefaults.buttonOptics()) }
  val bleedDp = remember(shadowReachDp) {
    max(FluidInputErrorPillDefaults.StageBleedMin.value, shadowReachDp + 6f).dp
  }
  val bleedPx = with(density) { bleedDp.toPx() }
  val maxCornerRadiusPx = with(density) { FluidInputErrorPillDefaults.MaxCornerRadius.toPx() }
  val shapeCache = remember { ErrorPillShapeCache() }
  val measuredSize = remember { floatArrayOf(120f, 32f) }
  val initialShape = remember(bleedPx, maxCornerRadiusPx) {
    shapeCache.shape(120f, 32f, bleedPx, scale = 1f, materialize = 1f, maxCornerRadiusPx = maxCornerRadiusPx)
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      shapeCache.shape(
        widthPx = measuredSize[0],
        heightPx = measuredSize[1],
        bleedPx = bleedPx,
        scale = if (reduced) 1f else scale.value,
        materialize = alpha.value,
        maxCornerRadiusPx = maxCornerRadiusPx,
      )
    },
    progress = { 1f },
  )

  val semanticsModifier = if (isShown) {
    Modifier.semantics(mergeDescendants = true) {
      liveRegion = LiveRegionMode.Polite
      error(text)
    }
  } else {
    Modifier
  }

  // Spostamento verticale in layout (mai scale su un antenato del vetro: la scala vive nella forma AGSL `PhysicsPlaneShape`).
  Layout(
    modifier = modifier
      .graphicsLayer {
        translationY = with(density) { offsetYDp.value.dp.toPx() }
      }
      .then(semanticsModifier),
    content = {
      // 1. Vero vetro liquido tinto AGSL (`GlassBody8` via `fluidPhysicsSurfaceInked`, senza 3D finto).
      Box(
        Modifier
          .layoutId(ErrorPillStageSlot)
          .fluidTintedGlassMark(FluidTintedGlassMark(painted = false, liquid = true))
          .fluidPhysicsSurfaceInked(
            state = physicsState,
            backdrop = backdrop,
            tint = colors.glassTint,
            role = GlassRole.Interactive,
            optics = GlassDefaults.buttonOptics(),
            intensity = { alpha.value.coerceIn(0f, 1f) },
            pressState = null,
            ink = null,
            planeJourney = false,
          ),
      )

      // 2. Testo ad alto contrasto sopra il vetro tinto.
      Box(
        modifier = Modifier
          .layoutId(ErrorPillContentSlot)
          .graphicsLayer {
            this.alpha = alpha.value.coerceIn(0f, 1f)
            val s = if (reduced) 1f else scale.value.coerceAtLeast(0.5f)
            scaleX = s
            scaleY = s
            val b = with(density) { blurDp.value.dp.toPx() }
            renderEffect = if (blurSupported && !reduced && b > 0.25f) {
              BlurEffect(b, b, TileMode.Decal)
            } else {
              null
            }
          }
          .padding(
            horizontal = FluidInputErrorPillDefaults.HorizontalPadding,
            vertical = FluidInputErrorPillDefaults.VerticalPadding,
          ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = text,
          style = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.02.em,
          ),
          color = colors.content,
          softWrap = true,
          maxLines = Int.MAX_VALUE,
          overflow = TextOverflow.Clip,
        )
      }
    },
  ) { measurables, constraints ->
    val contentMeasurable = measurables.first { it.layoutId === ErrorPillContentSlot }
    val stageMeasurable = measurables.first { it.layoutId === ErrorPillStageSlot }
    val contentPlaceable = contentMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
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

private suspend fun animateErrorPillExit(
  alpha: Animatable<Float, *>,
  offsetYDp: Animatable<Float, *>,
  scale: Animatable<Float, *>,
  blurDp: Animatable<Float, *>,
  reduced: Boolean,
  motionScale: Float,
) {
  if (reduced) {
    offsetYDp.snapTo(0f)
    scale.snapTo(1f)
    blurDp.snapTo(0f)
    alpha.animateTo(0f, tween(FluidInputMotion.ErrorPillReducedFadeMillis))
  } else {
    val exitMs = (FluidInputMotion.ErrorPillExitMillis * motionScale).roundToInt().coerceAtLeast(1)
    val exitSpec = tween<Float>(exitMs, easing = FluidInputMotion.ErrorPillExitEasing)
    coroutineScope {
      launch { alpha.animateTo(0f, exitSpec) }
      launch { offsetYDp.animateTo(FluidInputMotion.ErrorPillExitOffsetDp, exitSpec) }
      launch { scale.animateTo(FluidInputMotion.ErrorPillExitScale, exitSpec) }
      launch { blurDp.animateTo(FluidInputMotion.ErrorPillExitBlurDp, exitSpec) }
    }
  }
}
