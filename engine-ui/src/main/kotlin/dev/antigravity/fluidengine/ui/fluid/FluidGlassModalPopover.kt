package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsTier
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsShadow
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.inflateSlab
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.antigravity.fluidengine.ui.glass.backdrop.LocalGlassModalCaptureBounds
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedScrim
import kotlin.coroutines.coroutineContext
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect

// La finestra ancorata: il pannello di un pop-up o di un menu che nasce da un'ancora, con il suo posto, il
// ritaglio del contenuto in viaggio e i numeri che ne regolano il moto. Spezzata da `FluidGlassModal.kt`
// in F5A.0; la chiama `FluidGlassModalPaneLayer` (`FluidGlassModalHost.kt`).

/**
 * Where the pop-up ended up, and the rectangle it grew out of.
 *
 * Written by the measure pass and read by the draw pass. Kept in one object rather than in
 * separate states because the start geometry and the position are one decision: split them and
 * there is a frame where the pop-up is already in its new place and still growing out of its old
 * rectangle.
 */
@Stable
private class FluidPopoverPlacement {
  var pivotX by mutableFloatStateOf(0.5f)
  var pivotY by mutableFloatStateOf(0.5f)

  /**
   * How small the pop-up starts, per axis, as a fraction of its finished size.
   *
   * Solved from the anchor rather than fixed, because "grows out of the button" is a statement about
   * two rectangles and not about a number: a wide button opening a narrow menu has to start wide,
   * and a constant makes that read as a zoom from somewhere else.
   */
  var startScaleX by mutableFloatStateOf(FluidPopoverStartScale)
  var startScaleY by mutableFloatStateOf(FluidPopoverStartScale)

  /**
   * Where the pop-up's top-left corner sits at the start of its travel, relative to where it ends —
   * which, morphing from an anchor, is the anchor's own corner. Zero for the pivot-based growth
   * a context menu keeps.
   */
  var startOffsetX by mutableFloatStateOf(0f)
  var startOffsetY by mutableFloatStateOf(0f)

  /** True when the pop-up starts as the anchor's exact rectangle and travels to its place. */
  var morphFromAnchor by mutableStateOf(false)

  /** The anchor's rectangle in the pane's own coordinates: the frame the pane grows out of. */
  var anchorLeft by mutableFloatStateOf(0f)
  var anchorTop by mutableFloatStateOf(0f)
  var anchorWidth by mutableFloatStateOf(0f)
  var anchorHeight by mutableFloatStateOf(0f)

  /** La taglia risolta del pannello: serve a ombra e immagine in uscita, che vivono fuori dal Layout. */
  var paneWidth by mutableFloatStateOf(0f)
  var paneHeight by mutableFloatStateOf(0f)

  /** Dove il pannello e' posato (pixel dell'host, all'intero): il ritaglio del contenuto in viaggio. */
  var paneLeft by mutableFloatStateOf(0f)
  var paneTop by mutableFloatStateOf(0f)

  /** Estremi risolti del morph del popover (F8.140), condivisi da vetro, ombra, ritaglio e contenuto. */
  var startSlab by mutableStateOf<FluidForm.Slab?>(null)
  var endSlab by mutableStateOf<FluidForm.Slab?>(null)
  var availWidth by mutableFloatStateOf(0f)

  /** R40-B2 · L6 · Inviluppo statico di cattura (partenza + pannello + picco d'oltrepasso) per i pop-up senza sorgente. */
  var captureBounds by mutableStateOf<Rect?>(null)
}

// --- Fisica MORPH dei Popover ancorati (F8.140) ---------------------------------------------------
//
// Ispirazione di studio per curve/tempi `MORPH` / tempo `quick` (~250 ms apertura, ~200 ms chiusura
// calma senza rimbalzo, contenuto via per primo in ~120 ms): `bilalgursen/liquid-glass` (MIT), vedi
// `LICENSES/LiquidGlassWeb-F8140.md`. Zero codice copiato: implementazione 100% nativa Kotlin /
// Jetpack Compose / Fluid-physics (GPL-3.0). I token restano locali/internal in questo file così da
// non creare conflitti con `FluidMotion.kt` né alterare menu contestuali, dropdown o fogli.

/** Costanti e molle interne del viaggio `MORPH` dei soli popover ancorati (F8.140). */
internal object FluidPopoverMorphDefaults {
  /** Asse principale (direzione di apertura): criticamente smorzato (ζ = 1,0), rapido e senza rimbalzo. */
  const val LeadOpenOmega: Float = 44f
  const val LeadOpenStiffness: Float = LeadOpenOmega * LeadOpenOmega
  const val LeadOpenDamping: Float = 1f

  /** Asse trasversale: morbido e organico (ζ = 0,62 ∈ [0,58..0,65]), un solo leggero respiro, posato a ~250 ms. */
  const val CrossOpenOmega: Float = 26f
  const val CrossOpenStiffness: Float = CrossOpenOmega * CrossOpenOmega
  const val CrossOpenDamping: Float = 0.62f

  /** Orologio calmo senza rimbalzo (ζ = 1,0) per raggi d'angolo, messa a fuoco e scala uniforme del contenuto. */
  const val CalmOpenOmega: Float = 32f
  const val CalmOpenStiffness: Float = CalmOpenOmega * CalmOpenOmega
  const val CalmOpenDamping: Float = 1f

  /** Chiusura calma unificata (~200 ms, ζ = 1,0): decelerazione morbida verso l'ancora, zero rimbalzo. */
  const val CloseOmega: Float = 31f
  const val CloseStiffness: Float = CloseOmega * CloseOmega
  const val CloseDamping: Float = 1f

  /** Dissolvenza velo/presenza in apertura (ms). */
  const val OpenFadeInMillis: Int = 140

  /**
   * Contenuto di un popover che parte dall'origine geometrica, cioè senza una sorgente risolta: il portale corto, quello
   * lungo, una sorgente dichiarata che non si trova. La sola molla calm attraversa il 10–90% dell'inchiostro in circa
   * 33 ms. Con questa rampa si vede già alla stessa posa e si legge prima che si fermi la sagoma (circa 250 ms). Taratura
   * sui fotogrammi a 60 e 120 Hz del 12 dicembre 2026.
   */
  const val OriginContentMillis: Int = 180

  private val OriginContentEasing = Easing { fluidPopoverSmoothstep(0f, 1f, it) }

  /**
   * La seconda metà della smoothstep, riportata su 0…1: `2 · S(0,5 + u/2) − 1 = u · (3 − u²) / 2`. Parte con pendenza 1,5,
   * cioè il picco della rampa d'apertura, e arriva con pendenza zero.
   */
  private val OriginResumeEasing = Easing { u -> 0.5f * u * (3f - u * u) }

  /**
   * La rampa dell'origine geometrica da [from], in 180 × (1 − [from]) ms. All'apertura ([resume] falso) è la smoothstep
   * intera. Quando una riapertura interrompe la chiusura ([resume] vero) riparte dal valore disegnato, cioè il minimo con
   * la rampa della sagoma, con la seconda metà della smoothstep: sale subito alla pendenza del picco d'apertura,
   * 1,5 / 180 ms, e rallenta fino a fermarsi. Se il disegno è già vuoto (una chiusura lunga) la ripresa è un'apertura e
   * usa la smoothstep intera: partendo da `contentFade` il disegno lo raggiungeva in un fotogramma, fino a 90/255 a 60 Hz
   * (ricontrollo R5). Il recupero rapido di [ReopenContentMillis] risaliva di metà inchiostro in un fotogramma; la
   * smoothstep intera da un valore visibile restava quasi vuota per più fotogrammi.
   */
  fun originContentSpec(from: Float, resume: Boolean) =
    tween<Float>(originContentMillis(from), easing = originContentEasing(resume))

  /** La durata della rampa da [from]: 180 × (1 − [from]) ms. */
  fun originContentMillis(from: Float): Int = (OriginContentMillis * (1f - from)).roundToInt().coerceAtLeast(1)

  /** La curva: la seconda metà della smoothstep per una ripresa, la smoothstep intera altrimenti. */
  fun originContentEasing(resume: Boolean): Easing = if (resume) OriginResumeEasing else OriginContentEasing

  /** Dissolvenza velo/presenza in chiusura (ms), sincronizzata con l'atterraggio del vetro. */
  const val ClosePresenceMillis: Int = 200

  /** Sparizione anticipata del contenuto in chiusura (ms): a 0 entro ~110–120 ms reali, prima che il vetro stringa. */
  const val CloseContentMillis: Int = 88

  /**
   * Ripresa morbida del contenuto in caso di riapertura a metà chiusura (ms), sui percorsi senza origine geometrica (una
   * sorgente risolta). Dall'origine geometrica la ripresa segue invece [originContentSpec].
   */
  const val ReopenContentMillis: Int = 90

  /** Scala uniforme minima del contenuto all'inizio dell'apertura (mai deformato: scaleX == scaleY). */
  const val ContentStartScale: Float = 0.92f

  /** Limite inferiore della scala uniforme di adattamento alla sagoma viva: zero lettere tagliate, zero distorsioni. */
  const val ContentMinFitScale: Float = 0.72f

  /** Sfocatura d'ingresso del contenuto su API ≥ 31 (dp), azzerata con `reducedMotion` o sotto API 31. */
  const val ContentMaxBlurDp: Float = 4.5f

  /** Sotto questa soglia in pixel il `BlurEffect` si spegne per evitare artefatti sul bordo. */
  const val ContentBlurCutoffPx: Float = 1.5f

  /** Guadagno del respiro trasversale oltre 1,0 e tetto massimo di rigonfiamento. */
  const val CrossBreathGain: Float = 0.45f
  const val MaxCrossBreath: Float = 0.05f

  const val OpenVisibilityThreshold: Float = 0.002f
  const val CloseVisibilityThreshold: Float = 0.005f

  val LeadOpenSpec: SpringSpec<Float> = spring(LeadOpenDamping, LeadOpenStiffness, OpenVisibilityThreshold)
  val CrossOpenSpec: SpringSpec<Float> = spring(CrossOpenDamping, CrossOpenStiffness, OpenVisibilityThreshold)
  val CalmOpenSpec: SpringSpec<Float> = spring(CalmOpenDamping, CalmOpenStiffness, OpenVisibilityThreshold)
  val CloseSpringSpec: SpringSpec<Float> = spring(CloseDamping, CloseStiffness, CloseVisibilityThreshold)

  /** Curva rapida in partenza per lo spegnimento del contenuto in chiusura: `(1 − u)²` su `1 → 0`. */
  val CloseContentEasing: Easing = Easing { fraction ->
    val u = 1f - fraction.coerceIn(0f, 1f)
    1f - u * u
  }
}

internal fun fluidPopoverSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
  if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
  val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}

/** Vero quando la direzione principale del viaggio è verticale (l'altezza cambia almeno quanto la larghezza). */
internal fun fluidPopoverMorphVerticalLeads(start: Rect, end: Rect): Boolean =
  abs(end.height - start.height) >= abs(end.width - start.width)

/**
 * Sagoma `MORPH` ad assi disaccoppiati (F8.140):
 * - asse principale guidato da [lead] (criticamente smorzato, zero rimbalzo);
 * - asse trasversale guidato da [cross] (organico, leggero respiro simmetrico oltre 1,0 tenuto dentro lo schermo);
 * - raggi d'angolo interpolati morbidamente con [calm] dal raggio dell'ancora al raggio del pannello;
 * - nessun sottosuperamento sotto l'ancora (`lead`/`cross` mai sotto 0).
 */
internal fun fluidPopoverMorphSlab(
  start: FluidForm.Slab,
  end: FluidForm.Slab,
  lead: Float,
  cross: Float,
  calm: Float,
  availWidth: Float,
  edgeMinPx: Float,
): FluidForm.Slab {
  val l = lead.coerceAtLeast(0f)
  val c = cross.coerceAtLeast(0f)
  val verticalLeads = fluidPopoverMorphVerticalLeads(start.frame, end.frame)
  val px = if (verticalLeads) c else l
  val py = if (verticalLeads) l else c
  val px01 = px.coerceIn(0f, 1f)
  val py01 = py.coerceIn(0f, 1f)

  val baseW = lerp(start.frame.width, end.frame.width, px01)
  val baseH = lerp(start.frame.height, end.frame.height, py01)
  val breathX = if (px > 1f) {
    1f + ((px - 1f) * FluidPopoverMorphDefaults.CrossBreathGain)
      .coerceAtMost(FluidPopoverMorphDefaults.MaxCrossBreath)
  } else {
    1f
  }
  val breathY = if (py > 1f) {
    1f + ((py - 1f) * FluidPopoverMorphDefaults.CrossBreathGain)
      .coerceAtMost(FluidPopoverMorphDefaults.MaxCrossBreath)
  } else {
    1f
  }

  var w = (baseW * breathX).coerceAtLeast(1f)
  val h = (baseH * breathY).coerceAtLeast(1f)
  val cx = lerp(start.frame.center.x, end.frame.center.x, px01)
  val cy = lerp(start.frame.center.y, end.frame.center.y, py01)

  var left = cx - w / 2f
  var right = cx + w / 2f
  if (breathX > 1f && availWidth > edgeMinPx * 2f) {
    val maxLeft = edgeMinPx
    val maxRight = availWidth - edgeMinPx
    if (left < maxLeft) left = maxLeft
    if (right > maxRight) right = maxRight
    if (right <= left) {
      left = end.frame.left
      right = end.frame.right
    }
    w = (right - left).coerceAtLeast(1f)
  }
  val top = cy - h / 2f
  val bottom = cy + h / 2f

  val rBlend = calm.coerceIn(0f, 1f)
  val half = minOf(w, h) / 2f
  val sr = start.cornerRadii
  val er = end.cornerRadii
  val radii = FluidCornerRadii(
    topLeft = lerp(sr.topLeft, er.topLeft, rBlend).coerceIn(0f, half),
    topRight = lerp(sr.topRight, er.topRight, rBlend).coerceIn(0f, half),
    bottomRight = lerp(sr.bottomRight, er.bottomRight, rBlend).coerceIn(0f, half),
    bottomLeft = lerp(sr.bottomLeft, er.bottomLeft, rBlend).coerceIn(0f, half),
  )
  return FluidForm.Slab(
    frame = Rect(left, top, right, bottom),
    cornerRadii = radii,
    smoothing = end.smoothing,
  )
}

internal fun fluidPopoverMorphOpenContentAlpha(calm: Float): Float =
  fluidPopoverSmoothstep(0.30f, 0.84f, calm.coerceIn(0f, 1f))

internal fun fluidPopoverMorphContentAlpha(
  opening: Boolean,
  reducedMotion: Boolean,
  presence: Float,
  calm: Float,
  contentFade: Float,
): Float {
  if (reducedMotion) return presence.coerceIn(0f, 1f)
  val openRamp = fluidPopoverMorphOpenContentAlpha(calm)
  return minOf(openRamp, contentFade).coerceIn(0f, 1f)
}

/** Scala del contenuto: sempre strettamente uniforme (`scaleX == scaleY`), mai deformata né tagliata dalla sagoma. */
internal fun fluidPopoverMorphContentScale(
  reducedMotion: Boolean,
  calm: Float,
  retreat: Float,
  slab: FluidForm.Slab? = null,
  endSlab: FluidForm.Slab? = null,
): Float {
  val shrink = 1f - retreat.coerceIn(0f, 1f) * 0.10f
  if (reducedMotion) return shrink
  val calmScale = lerp(FluidPopoverMorphDefaults.ContentStartScale, 1f, calm.coerceIn(0f, 1f))
  val fitScale = if (slab != null && endSlab != null && endSlab.frame.width > 1f && endSlab.frame.height > 1f) {
    minOf(
      slab.frame.width / endSlab.frame.width,
      slab.frame.height / endSlab.frame.height,
    ).coerceIn(FluidPopoverMorphDefaults.ContentMinFitScale, 1f)
  } else {
    1f
  }
  return minOf(calmScale, fitScale) * shrink
}

/** Sfocatura di messa a fuoco in ingresso su API ≥ 31; sempre 0 sotto API 31, in chiusura o con `reducedMotion`. */
internal fun fluidPopoverMorphContentBlurDp(
  opening: Boolean,
  reducedMotion: Boolean,
  calm: Float,
  apiLevel: Int = Build.VERSION.SDK_INT,
): Float {
  if (!opening || reducedMotion || apiLevel < Build.VERSION_CODES.S) return 0f
  return FluidPopoverMorphDefaults.ContentMaxBlurDp *
    (1f - fluidPopoverSmoothstep(0f, 0.85f, calm.coerceIn(0f, 1f)))
}

/** Opacità del corpo di vetro e della sua ombra: costante in apertura, atterra pulita sull'ancora in chiusura. */
internal fun fluidPopoverMorphWindowAlpha(
  opening: Boolean,
  reducedMotion: Boolean,
  anchored: Boolean,
  presence: Float,
  lead: Float,
  cross: Float,
): Float {
  if (reducedMotion) return presence.coerceIn(0f, 1f)
  val travel = maxOf(lead, cross).coerceIn(0f, 1f)
  if (travel <= 0.002f) return 0f
  val p = presence.coerceIn(0f, 1f)
  return if (opening) {
    if (anchored) fluidPopoverSmoothstep(0f, 0.14f, travel)
    else fluidPopoverSmoothstep(0f, 0.22f, travel) * p
  } else {
    if (anchored) {
      fluidPopoverSmoothstep(0.02f, 0.20f, travel) * fluidPopoverSmoothstep(0f, 0.15f, p)
    } else {
      fluidPopoverSmoothstep(0.02f, 0.35f, travel) * p
    }
  }
}

/** Staffetta pulita dell'immagine dell'ancora: cede prima che compaia il contenuto e rientra solo dopo che è sparito. */
internal fun fluidPopoverMorphOutgoingAlpha(
  opening: Boolean,
  reducedMotion: Boolean,
  calm: Float,
  lead: Float,
  cross: Float,
): Float {
  if (reducedMotion) return 0f
  return if (opening) {
    (1f - calm.coerceIn(0f, 1f) / 0.28f).coerceIn(0f, 1f)
  } else {
    (1f - maxOf(lead, cross).coerceIn(0f, 1f) / 0.22f).coerceIn(0f, 1f)
  }
}

private fun FluidForm.Slab.toLocalRoundRect(paneLeft: Float, paneTop: Float): RoundRect = RoundRect(
  left = frame.left - paneLeft,
  top = frame.top - paneTop,
  right = frame.right - paneLeft,
  bottom = frame.bottom - paneTop,
  topLeftCornerRadius = CornerRadius(cornerRadii.topLeft),
  topRightCornerRadius = CornerRadius(cornerRadii.topRight),
  bottomRightCornerRadius = CornerRadius(cornerRadii.bottomRight),
  bottomLeftCornerRadius = CornerRadius(cornerRadii.bottomLeft),
)

private fun popoverSourceCorners(
  shape: Shape,
  size: Size,
  density: Density,
  direction: LayoutDirection,
): FluidCornerRadii {
  if (shape is CornerBasedShape) {
    val limit = size.minDimension / 2f
    val tl = shape.topStart.toPx(size, density).coerceIn(0f, limit)
    val tr = shape.topEnd.toPx(size, density).coerceIn(0f, limit)
    val br = shape.bottomEnd.toPx(size, density).coerceIn(0f, limit)
    val bl = shape.bottomStart.toPx(size, density).coerceIn(0f, limit)
    return if (direction == LayoutDirection.Ltr) FluidCornerRadii(tl, tr, br, bl) else FluidCornerRadii(tr, tl, bl, br)
  }
  val round = (shape.createOutline(size, direction, density) as? Outline.Rounded)?.roundRect
    ?: return FluidCornerRadii.all(0f)
  return FluidCornerRadii(
    round.topLeftCornerRadius.x,
    round.topRightCornerRadius.x,
    round.bottomRightCornerRadius.x,
    round.bottomLeftCornerRadius.x,
  )
}

/**
 * Stato delle curve `MORPH` di un popover ancorato (F8.140).
 *
 * Mantiene quattro `Animatable` indipendenti (`lead`, `cross`, `calm`, `contentFade`) più `presence` per lo scrim,
 * così le interruzioni a metà corsa (retargeting in apertura o in chiusura) conservano posizione e velocità reali
 * senza mai scattare, e `reducedMotion` usa una pura dissolvenza [FluidMotion.reducedFade] senza crescita elastica.
 */
@Stable
internal class FluidPopoverMorphState(restored: Boolean = false) {
  private val initial = if (restored) 1f else 0f
  val lead = Animatable(initial).apply { updateBounds(lowerBound = 0f) }
  val cross = Animatable(initial).apply { updateBounds(lowerBound = 0f) }
  val calm = Animatable(initial).apply { updateBounds(lowerBound = 0f, upperBound = 1f) }
  val presence = Animatable(initial).apply { updateBounds(lowerBound = 0f, upperBound = 1f) }
  val contentFade = Animatable(initial).apply { updateBounds(lowerBound = 0f, upperBound = 1f) }

  private var closedAtRest: Boolean = !restored
  var lastReducedMotion by mutableStateOf(false)
    private set

  val isAtRest: Boolean
    get() = !lead.isRunning && !cross.isRunning && !calm.isRunning &&
      abs(lead.value - 1f) < 0.002f &&
      abs(cross.value - 1f) < 0.002f &&
      calm.value >= 0.998f

  val exitFinished: Boolean
    get() = if (lastReducedMotion) {
      presence.value <= 0.004f && !presence.isRunning
    } else {
      presence.value <= 0.004f &&
        contentFade.value <= 0.004f &&
        lead.value <= 0.016f &&
        cross.value <= 0.016f
    }

  fun markClosedAtRest() {
    closedAtRest = true
  }

  /**
   * L'istante, sull'orologio dei fotogrammi di Compose, dell'ultimo fotogramma di una chiusura. Una riapertura dall'origine
   * durante la chiusura conta il suo tempo da qui: avanza già al primo fotogramma, invece di fermarsi un fotogramma come
   * fa un `Animatable` che fissa lì il suo inizio.
   */
  private var lastCloseFrameNanos = Long.MIN_VALUE

  /**
   * La ripresa dall'origine durante la chiusura: [contentFade] da [from] a 1 con [easing] in [millis], sul tempo dei
   * fotogrammi contato da [anchor] (l'ultimo fotogramma della chiusura). Un passo vale al più
   * [FluidSteadyMaxStepNanos], come nell'orologio costante, e segue la scala delle durate del contesto.
   *
   * Il tempo della rampa avanza solo nei fotogrammi in cui la sagoma non tiene già il contenuto più in basso: dopo una
   * chiusura lunga la sagoma lo nasconde per qualche fotogramma, e un contenuto che intanto salisse verrebbe raggiunto dal
   * disegno in un fotogramma solo, quando la sagoma si apre (ricontrollo, fino a 77/255 a 60 Hz).
   */
  private suspend fun resumeContent(clock: MonotonicFrameClock, anchor: Long, from: Float, millis: Int, easing: Easing) {
    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (scale <= 0f) {
      contentFade.snapTo(1f)
      return
    }
    val total = millis * 1_000_000.0
    var last = anchor
    var played = 0.0
    while (true) {
      val frame = clock.withFrameNanos { it }
      val step = if (last == Long.MIN_VALUE) 0.0 else (frame - last).coerceIn(0L, FluidSteadyMaxStepNanos) / scale.toDouble()
      last = frame
      if (fluidPopoverMorphOpenContentAlpha(calm.value) >= contentFade.value) played += step
      val u = (played / total).toFloat().coerceAtMost(1f)
      contentFade.snapTo(from + (1f - from) * easing.transform(u))
      if (u >= 1f) return
    }
  }

  suspend fun animate(visible: Boolean, reducedMotion: Boolean, geometricOrigin: Boolean = false) {
    if (!visible && closedAtRest && presence.value <= 0.001f && lead.value <= 0.016f && cross.value <= 0.016f) {
      return
    }
    if (visible && !closedAtRest && presence.value >= 0.999f && lead.value == 1f && cross.value == 1f &&
      calm.value == 1f && contentFade.value == 1f
    ) {
      return
    }
    lastReducedMotion = reducedMotion
    if (reducedMotion) {
      if (visible) {
        closedAtRest = false
        lead.snapTo(1f)
        cross.snapTo(1f)
        calm.snapTo(1f)
        contentFade.snapTo(1f)
        presence.animateTo(1f, FluidMotion.reducedFade())
      } else {
        presence.animateTo(0f, FluidMotion.reducedFade())
        lead.snapTo(0f)
        cross.snapTo(0f)
        calm.snapTo(0f)
        contentFade.snapTo(0f)
        closedAtRest = true
      }
      return
    }

    val frames = coroutineContext[MonotonicFrameClock]
    withContext(fluidSteadyFrames(coroutineContext)) {
      if (visible) {
        val arriving = closedAtRest && geometricOrigin
        if (closedAtRest) {
          lead.snapTo(0f)
          cross.snapTo(0f)
          calm.snapTo(0f)
          presence.snapTo(0f)
          contentFade.snapTo(if (arriving) 0f else 1f)
          closedAtRest = false
        }
        val presenceMs = (FluidPopoverMorphDefaults.OpenFadeInMillis * (1f - presence.value))
          .roundToInt()
          .coerceAtLeast(1)
        // Una riapertura dall'origine riparte da ciò che si vede, il minimo con la rampa della sagoma: dopo una chiusura
        // lunga la sagoma tiene il contenuto a zero, e partendo da contentFade il disegno lo raggiungeva in un fotogramma.
        if (geometricOrigin && !arriving) {
          val drawn = minOf(contentFade.value, fluidPopoverMorphOpenContentAlpha(calm.value))
          if (drawn < contentFade.value) contentFade.snapTo(drawn)
        }
        val recoverContent = contentFade.value < 0.999f
        val recoverMs = (FluidPopoverMorphDefaults.ReopenContentMillis * (1f - contentFade.value))
          .roundToInt()
          .coerceAtLeast(1)
        coroutineScope {
          launch { presence.animateTo(1f, tween(presenceMs, easing = FluidMotion.EaseOut)) }
          launch { lead.animateTo(1f, FluidPopoverMorphDefaults.LeadOpenSpec) }
          launch { cross.animateTo(1f, FluidPopoverMorphDefaults.CrossOpenSpec) }
          launch { calm.animateTo(1f, FluidPopoverMorphDefaults.CalmOpenSpec) }
          // Il disegno prende il minimo con la rampa della sagoma. Invertendo la corsa la chiusura
          // riparte dall'opacità effettiva, e una riapertura dall'origine riprende da lì con la pendenza del picco.
          if (geometricOrigin && (arriving || recoverContent)) {
            launch {
              // Da vuoto la ripresa è un'apertura: la rampa intera, senza la pendenza del picco al primo passo.
              val resume = !arriving && contentFade.value > 0.004f
              if (!arriving && frames != null) {
                val from = contentFade.value
                // L'istante vale una volta: un rilancio a metà ripresa non riparte da una chiusura ormai vecchia.
                val anchor = lastCloseFrameNanos.also { lastCloseFrameNanos = Long.MIN_VALUE }
                resumeContent(
                  frames, anchor, from, FluidPopoverMorphDefaults.originContentMillis(from),
                  FluidPopoverMorphDefaults.originContentEasing(resume),
                )
              } else {
                contentFade.animateTo(1f, FluidPopoverMorphDefaults.originContentSpec(contentFade.value, resume))
              }
            }
          } else if (recoverContent) {
            launch { contentFade.animateTo(1f, tween(recoverMs, easing = FluidMotion.EaseOut)) }
          }
        }
      } else {
        val shownContent = minOf(contentFade.value, fluidPopoverMorphOpenContentAlpha(calm.value))
        if (contentFade.value > shownContent) contentFade.snapTo(shownContent)
        val contentMs = (FluidPopoverMorphDefaults.CloseContentMillis * contentFade.value)
          .roundToInt()
          .coerceAtLeast(1)
        val presenceMs = (FluidPopoverMorphDefaults.ClosePresenceMillis * presence.value)
          .roundToInt()
          .coerceAtLeast(1)
        coroutineScope {
          // Segue i fotogrammi della chiusura, per una riapertura che arrivi a metà ([resumeContent]). Una riapertura prima
          // del primo fotogramma di questa chiusura non ha un istante da cui contare.
          lastCloseFrameNanos = Long.MIN_VALUE
          val follow = frames?.let { clock -> launch { while (true) lastCloseFrameNanos = clock.withFrameNanos { it } } }
          listOf(
            launch {
              contentFade.animateTo(
                0f,
                tween(contentMs, easing = FluidPopoverMorphDefaults.CloseContentEasing),
              )
            },
            launch { presence.animateTo(0f, tween(presenceMs, easing = FluidMotion.EaseInOut)) },
            launch { lead.animateTo(0f, FluidPopoverMorphDefaults.CloseSpringSpec) },
            launch { cross.animateTo(0f, FluidPopoverMorphDefaults.CloseSpringSpec) },
            launch { calm.animateTo(0f, FluidPopoverMorphDefaults.CloseSpringSpec) },
          ).joinAll()
          follow?.cancel()
        }
      }
    }
  }
}

/**
 * Presa leggera di una [FluidTransitionSource] per i popover `MORPH` (F8.140): tiene nascosta la sorgente per tutto
 * il viaggio e la restituisce al termine della chiusura, lasciando intatta `FluidSourceJourney` per avvisi e notifiche.
 */
@Stable
internal class FluidPopoverSourceLease(
  private val source: FluidTransitionSource,
  initial: FluidTransitionSourceGeometry,
) {
  private var lease by mutableStateOf<FluidTransitionSource?>(null)
  var latest by mutableStateOf(initial)
    private set
  var rootOrigin by mutableStateOf(Offset.Zero)

  val bounds: Rect get() = latest.bounds.translate(-rootOrigin.x, -rootOrigin.y)

  fun takeOver(acquired: FluidTransitionSource?) {
    lease = acquired
  }

  fun onVisibilityChanged(visible: Boolean) {
    if (!visible) {
      source.resolve(includeCoveredPage = true)?.let { latest = it }
    }
  }

  fun release() {
    lease?.releaseFromModal()
    lease = null
  }

  @Composable
  fun SourceFace(
    opening: () -> Boolean,
    reducedMotion: Boolean,
    morph: FluidPopoverMorphState,
    currentBounds: () -> Rect,
  ) {
    val face = rememberGraphicsLayer()
    Box(
      Modifier.fillMaxSize().drawWithContent {
        val snapshot = lease?.snapshot ?: return@drawWithContent
        val alpha = fluidPopoverMorphOutgoingAlpha(
          opening = opening(),
          reducedMotion = reducedMotion,
          calm = morph.calm.value,
          lead = morph.lead.value,
          cross = morph.cross.value,
        )
        if (alpha <= 0.004f || snapshot.size.isEmpty()) return@drawWithContent
        val current = if (!opening()) bounds else currentBounds()
        if (current.isEmpty) return@drawWithContent
        val uniformScale = minOf(current.width / snapshot.size.width, current.height / snapshot.size.height)
          .coerceIn(0.6f, 1.05f)
        val pivot = Offset(snapshot.size.width / 2f, snapshot.size.height / 2f)
        runCatching {
          face.record {
            translate(current.center.x - pivot.x, current.center.y - pivot.y) {
              scale(uniformScale, pivot) { drawLayer(snapshot.layer) }
            }
          }
          face.alpha = alpha
          drawLayer(face)
        }
      },
    )
  }
}

@Composable
internal fun rememberFluidPopoverSourceLease(
  entry: FluidGlassModalEntry,
  enabled: Boolean,
): FluidPopoverSourceLease? {
  var active by remember(entry) { mutableStateOf<FluidPopoverSourceLease?>(null) }
  var attempted by remember(entry) { mutableStateOf(false) }
  if (enabled && entry.visible && !attempted) {
    val source = entry.source
    val geometry = source?.resolve()
    if (source != null && geometry != null) {
      source.acquireForModal()?.let { acquired ->
        active = FluidPopoverSourceLease(source, geometry).apply { takeOver(acquired) }
      }
    }
    attempted = true
  }
  val lease = active
  DisposableEffect(lease) { onDispose { lease?.release() } }
  if (!entry.visible && !entry.lifted) {
    active = null
    attempted = false
    return null
  }
  return lease
}

@Composable
internal fun rememberFluidModalSourceJourney(
  entry: FluidGlassModalEntry,
  enabled: Boolean,
  motion: FluidModalSourceMotion,
): FluidSourceJourney? {
  var active by remember(entry) { mutableStateOf<FluidSourceJourney?>(null) }
  var attempted by remember(entry) { mutableStateOf(false) }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  // Una volta iniziata, la corsa tiene la sua fotografia e risolve di nuovo il posto al rientro.
  if (enabled && entry.visible && !attempted) {
    val source = entry.source
    val geometry = source?.resolve()
    if (source != null && geometry != null) {
      source.acquireForModal()?.let { active = FluidSourceJourney(source, geometry, motion).apply { takeOver(it) } }
    }
    attempted = true
  }
  val journey = active
  journey?.retarget(entry.visible && enabled)
  LaunchedEffect(journey, entry.visible, enabled, reduced) { journey?.run(reduced) }
  DisposableEffect(journey) { onDispose { journey?.release() } }
  if (!entry.visible && !entry.lifted) {
    active = null
    attempted = false
    return null
  }
  return journey
}

/**
 * A pop-up placed against [anchor], sized to its content, growing out of the corner nearest it.
 *
 * A `Layout` rather than a measured offset, because the alternative flashes: anything that has to
 * read its own size out of state before it can place itself gets drawn once in the wrong place
 * first, and on something that arrives under the finger, once is enough to see.
 *
 * The size is the content's own. That is what "dynamic" means here, and it is the reason this is not
 * simply a dialog with a source rectangle: a three-line menu is three lines tall, a detail with a
 * paragraph in it is as tall as the paragraph, and neither is padded out to a card.
 */
@Composable
internal fun FluidAnchoredPopover(
  anchor: Rect?,
  paneTitle: String?,
  /** Il colore della cosa da cui la finestra e' nata, se ne ha uno: vedi [GlassDefaults.tintedModalTint]. */
  paneTint: Color?,
  backdrop: GlassBackdropState?,
  compact: Boolean,
  /** True for [FluidGlassModalPresentation.Expand]: sit *on* the anchor rather than beside it. */
  overAnchor: Boolean,
  anchorRadiusPx: Float,
  /**
   * L'immagine registrata della riga che ha aperto la finestra, da [fluidExpandOrigin]. Viaggia
   * con la silhouette e svanisce nel primo terzo del percorso: e' la meta' "in uscita" del
   * contratto dei contenuti — la riga non sparisce, PARTE.
   */
  outgoing: GraphicsLayer?,
  /** La pagina cruda, per la finestra morph: il composito con lo scrim mente (vedi sotto). */
  windowBackdrop: GlassBackdropState?,
  /** Vero finche' il modale e' aperto: la chiusura cambia il clock del materiale della finestra. */
  open: () -> Boolean,
  presence: () -> Float,
  growth: () -> Float,
  growthCross: () -> Float,
  retreat: () -> Float,
  sourceJourney: FluidSourceJourney? = null,
  modal: Boolean = true,
  parallelHitArea: FluidModalHitArea? = null,
  popoverMorph: FluidPopoverMorphState? = null,
  popoverSource: FluidPopoverSourceLease? = null,
  /** P-71 · Il raggio del pannello a riposo quando non e' [compact]: di serie [FluidPopoverRadius]. */
  popoverRadius: Dp = FluidPopoverRadius,
  content: @Composable ColumnScope.() -> Unit,
) {
  val density = LocalDensity.current
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val gapPx = with(density) { FluidPopoverGap.toPx() }
  val marginPx = with(density) { FluidPopoverMargin.toPx() }
  val edgeMinPx = with(density) { FluidPopoverPopEdgeMin.toPx() }
  // La barra di navigazione di sistema (3.0.3): un pannello aperto in basso non ci finisce sotto,
  // come i fogli. Conta solo per il limite basso: l'ancoraggio resta quello di sempre.
  val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
  val maxWidthPx = with(density) {
    when {
      compact -> FluidContextMenuMaxWidth
      // Un pop-up che nasce da una riga NON e' largo quanto la riga: se lo fosse, il viaggio
      // sarebbe solo verticale — un allungamento, non un'apertura. Stretto come una card, il
      // morph guadagna la componente laterale (i fianchi della riga si raccolgono) e il
      // pannello si legge come un oggetto, non come una fascia.
      anchor != null -> FluidPopoverAnchoredMaxWidth
      else -> FluidPopoverMaxWidth
    }.toPx()
  }
  val minWidthPx = with(density) { if (compact) FluidContextMenuMinWidth.toPx() else 0f }
  val paneRadius = if (compact) FluidRadius.Group else popoverRadius
  val paneRadiusPx = with(density) { paneRadius.toPx() }
  val placement = remember { FluidPopoverPlacement() }
  val shape = ContinuousCornerShape(paneRadius)
  // Il pannello registra se stesso, cosi' quello che ci sta dentro puo' rifrangere *lui* invece
  // della pagina, che sta dietro uno scrim e non e' affar suo.
  val paneGlass = rememberGlassBackdrop()
  // F2.3b: la finestra possiede il suo contenuto e scurisce in continuo (un grande, `Modal`); il contenuto la segue.
  val popoverInk = rememberGlassInk()
  val windowPhysics = remember { FluidPhysicsState(FluidForm.circle(Offset(1f, 1f), 1f)) }
  val lens = rememberFluidModalLens(sourceJourney != null)
  if (sourceJourney != null || popoverMorph != null) windowPhysics.density = density.density
  val emptyBackdrop = rememberEmptyGlassBackdrop()
  val progress: () -> Float = {
    val p = sourceJourney?.clock?.value ?: growth()
    p * (1f - retreat())
  }
  val sourceBounds = popoverSource?.bounds ?: sourceJourney?.bounds ?: anchor
  val placeBeside = sourceJourney != null || popoverSource != null
  val hasAnchor = sourceBounds != null
  val currentMorphSlab: () -> FluidForm.Slab? = {
    val morph = popoverMorph
    val startSlab = placement.startSlab
    val endSlab = placement.endSlab
    if (morph == null || startSlab == null || endSlab == null) {
      null
    } else {
      val base = if (reducedMotion) {
        endSlab
      } else {
        fluidPopoverMorphSlab(
          start = startSlab,
          end = endSlab,
          lead = morph.lead.value,
          cross = morph.cross.value,
          calm = morph.calm.value,
          availWidth = placement.availWidth,
          edgeMinPx = edgeMinPx,
        )
      }
      val r = retreat().coerceIn(0f, 1f)
      if (r > 0f) {
        val shrink = 1f - r * 0.10f
        inflateSlab(base, endSlab.frame.center.x, endSlab.frame.center.y, shrink, shrink)
      } else {
        base
      }
    }
  }
  // Fluid Engine, 1.9.5: la finestra e' di Fluid-physics. La sagoma viaggia dal rettangolo
  // dell'ancora a quella del pannello con la rifrazione addosso — non un pannello scalato, la
  // silhouette stessa che si trasforma. L'orologio resta quello del modale (molle, dissolvenze, back
  // predittivo): la fisica e' guidata dall'esterno, vedi [FluidPhysicsState.driveExternally].
  //
  // Dalla 3.0 (fase 7) OGNI pannello di vetro passa da qui: anche quello senza ancora (cresce da un
  // seme al proprio centro) e quello accanto a una riga (da un seme sul perno piu' vicino). Il
  // pannello classico scalava il layer del proprio vetro — la prima trappola del vetro in movimento,
  // il fondale che si muove dentro la card — e resta solo per il ripiego opaco senza fondale.
  val useMorphWindow = backdrop != null || sourceJourney != null || popoverSource != null
  // La pellicola della finestra con dentro la quota di scrim: lo stesso nero dello scrim vero,
  // composto sotto la tinta flottante. E' il punto di partenza del lerp tintFrom->tint guidato
  // da (1 - presence): a modale fermo la finestra porta lo scrim intero, lungo le dissolvenze
  // esattamente la frazione che lo scrim ha sullo schermo.
  val windowDark = GlassDefaults.isDarkSurface()
  // La pellicola a riposo: quella tinta quando la finestra porta il colore della cosa da cui e'
  // nata, altrimenti quella del modale. E' la pellicola di ogni pannello flottante (`panelTint`),
  // non una flottante propria: la finestra a riposo e' una lastra come il popover. E' **questa**
  // che si vede a modale aperto — `tintBlend` vale 0 con la presenza piena, cioe' sceglie `tintFrom`.
  val windowPanelTint = GlassDefaults.panelTint(paneTint)
  // F8.8b: senza velo (un compito in parallelo) la pagina sotto resta nitida, e il pannello la deve smerigliare da solo,
  // come la notifica e il callout: l'ottica dei pannelli sopra una pagina nitida.
  val windowOptics = fluidPopoverWindowOptics(modal)
  val windowTintWithScrim = remember(windowPanelTint, windowDark) {
    windowPanelTint.copy(
      overlay = windowPanelTint.overlay.compositeOver(
        GlassPaintedScrim.color(windowDark),
      ),
    )
  }

  if (useMorphWindow) {
    // Il materiale della finestra: la dissolvenza del modale, e in CHIUSURA anche il viaggio —
    // pellicola e ombra muoiono mentre la sagoma atterra sulla riga, non dopo. In apertura il
    // viaggio non c'entra: il materiale e' costante, cosi' quello che si vede attraverso il
    // vetro non pulsa ("il testo dietro non deve muoversi").
    val windowAmount: () -> Float = {
      when {
        popoverMorph != null -> fluidPopoverMorphWindowAlpha(
          opening = open(),
          reducedMotion = reducedMotion,
          anchored = hasAnchor,
          presence = presence(),
          lead = popoverMorph.lead.value,
          cross = popoverMorph.cross.value,
        )
        sourceJourney != null -> sourceJourney.bodyAlpha(progress(), windowPhysics)
        else -> {
          val travel = minOf(growth(), growthCross()).coerceIn(0f, 1f)
          // All'inizio del profilo di «Altro» il viaggio resta fermo mentre parte il velo.
          // Il corpo aspetta il viaggio, così il nodo non cattura prima da fermo e poi in moto.
          if (travel == 0f) 0f else presence() * (if (open()) 1f else travel)
        }
      }
    }
    // La finestra: una superficie a tutto schermo la cui silhouette e' il lerp ancora->pannello
    // al passo delle molle del modale. Il clip del layer resta fermo, la sagoma la scolpisce lo
    // shader — e' il contratto di Fluid-physics, quindi questo non ricattura e non ri-clippa mai.
    //
    // NIENTE scala sul layer: scalare il nodo scala anche il fondale campionato dentro il vetro
    // — "il testo dietro si muove", ed era vero. L'oltrepasso vive nella GEOMETRIA della
    // silhouette (overshootInflation di driveExternally): un moto solo, su tutti i lati.
    // F8.140: per i popover `MORPH` disattiviamo l'anello oscillante `LiquidDrop`, così la sagoma segue
    // esattamente le molle disaccoppiate (apertura pulita in ~250 ms, chiusura calma senza rimbalzo in ~200 ms).
    val modalCaptureBounds: (() -> Rect?)? = remember(placement, sourceJourney, popoverSource) {
      if (sourceJourney == null && popoverSource == null && FluidPopoverLimitsCapture) {
        { placement.captureBounds ?: Rect.Zero }
      } else null
    }
    CompositionLocalProvider(LocalGlassModalCaptureBounds provides modalCaptureBounds) {
      FluidMenuReturnSurface(popoverMorph != null || sourceJourney?.controlledReturn == true) {
        Modifier
          .fillMaxSize()
          .drawWithContent {
            // Il cancello del fotogramma di confine: al primo e all'ultimo fotogramma di vita del
            // nodo, il layer esterno puo' disegnare con le proprieta' di default — un lampo a
            // piena intensita', misurato alla luminanza nel video (214.6 -> 190.9 -> 204.1: un
            // fotogramma di scrim pieno, poi la dissolvenza che riparte da zero). Se il materiale
            // e' a zero non si disegna NIENTE, e una displaylist vuota non ha lampi da rigiocare.
            if (windowAmount() > 0.004f) drawContent()
          }
          // L'ombra della finestra: senza, il pannello aperto galleggiava piatto. E' quella di ogni
          // lastra di vetro (colore, peso e distanza di `glassSurface`), ma sfocata una volta sola per
          // taglia di pannello e stirata sulla sagoma a ogni fotogramma: il renderer la registrerebbe
          // di nuovo a ogni fotogramma del viaggio, ed era il lag dell'apertura. Vedi
          // [fluidPhysicsShadow].
          // Muore CON l'atterraggio, non col proprio orologio: un'ombra ancora accesa attorno a
          // una sagoma gia' posata sulla riga e' "il tasto resta scurito fino all'ultimo frame".
          .fluidPhysicsShadow(
            state = windowPhysics,
            optics = windowOptics,
            restSize = { Size(placement.paneWidth, placement.paneHeight) },
            cornerRadiusPx = paneRadiusPx,
            amount = windowAmount,
          )
          .fluidPhysicsSurfaceInked(
            ink = popoverInk,
            state = windowPhysics,
            // La pagina CRUDA, non il composito pagina+scrim. Gli exports dello scrim registrano
            // il suo materiale a forza PIENA (l'arrivo dello scrim e' un alpha sul pannello
            // finito), quindi campionare il composito significava mostrare dentro la card uno
            // scrim sempre pieno mentre quello sullo schermo sfumava — la card restava SCURA per
            // tutta la chiusura, misurato sui fotogrammi. Lo scurimento dello scrim la finestra
            // se lo dipinge da sola, qui sotto, alla forza CORRENTE.
            backdrop = windowBackdrop ?: backdrop ?: emptyBackdrop,
            // Il materiale e' quello del pannello flottante, `panelOptics`: la finestra aveva numeri
            // suoi (sfocatura 2,2, bordo da 1,1 dp al 62%, scelti dopo il verdetto "troppo glassoso"
            // sulla prima versione) e a riposo non si distingueva da un popover per il motivo
            // sbagliato: non era la stessa lastra. Il vetro lo fa la rifrazione al bordo, non il
            // latte, e il bordo e' quello di ogni lastra (`glassRimRecipe`).
            // La finestra che nasce da una superficie colorata porta il suo colore: e' la stessa
            // card che si sta trasformando, non un pannello che la contiene.
            tint = windowPanelTint,
            role = GlassRole.Modal,
            optics = windowOptics,
            tier = if (backdrop == null) FluidPhysicsTier.Lite else null,
            // F8.8b: con una sorgente, la cattura del fondale nella regione del viaggio e del pannello posato, come i menu,
            // e non a schermo intero. Una cattura grande quanto lo schermo chiede alla memoria del vetro (F7.12) una texture
            // che in viaggio non si riduce: sul Tab S9 (24 novembre 2026) il popover della capsula della data non disegnava
            // il corpo per tutto il viaggio e poi restava fermo sulla goccia, con la pagina nitida sotto il velo. I pop-up
            // senza sorgente (con `origin` o al centro) usano [LocalGlassModalCaptureBounds] (R40-B2, L6).
            menuSource = if (sourceJourney != null || popoverSource != null) sourceBounds else null,
            limitMissingJourney = (sourceJourney != null || popoverSource != null) && FluidPopoverLimitsCapture,
            // La pellicola porta anche la quota di scrim che spetta alla finestra, alla forza a
            // cui lo scrim sta DAVVERO in questo fotogramma: piena a modale aperto, a scalare
            // lungo le dissolvenze. Cosi' il vetro non e' mai ne' piu' scuro ne' piu' chiaro
            // della pagina scrimmata che lo circonda.
            tintFrom = if (modal) windowTintWithScrim else windowPanelTint,
            tintBlend = { 1f - presence().coerceIn(0f, 1f) },
            intensity = windowAmount,
            // Vetro su vetro (2.13.0): la finestra pubblica il proprio materiale, come il pannello
            // classico. Il contenuto vive in un nodo fratello, quindi non la trova da solo: lo dice
            // `glassContainer(paneGlass)` qui sotto. Registrato solo se dentro c'e' del vetro.
            exports = if (backdrop != null) paneGlass else null,
            // F2.3b: la pellicola con la quota di scrim (`tintFrom`, fissa) vale sul lato del tema; quando la finestra
            // scurisce sopra uno sfondo scuro cede alla ricetta adattiva, come il foglio. Sul tablet il corpo restava a
            // 136 sopra il nero col testo gia' bianco.
            restingFilmYields = true,
          )
      }
    }
    if (popoverSource != null && popoverMorph != null) {
      popoverSource.SourceFace(
        opening = open,
        reducedMotion = reducedMotion,
        morph = popoverMorph,
        currentBounds = { currentMorphSlab()?.frame ?: popoverSource.bounds },
      )
    } else {
      sourceJourney?.SourceFace(windowPhysics, progress)
    }
    // L'immagine della riga, in viaggio: parte dalla sua posizione esatta, segue il centro della
    // silhouette e svanisce nel primo terzo — la riga vera ha smesso di disegnarsi nello stesso
    // fotogramma, quindi quello che l'occhio segue e' UNA cosa che si trasforma.
    if (outgoing != null && anchor != null) {
      Box(
        modifier = Modifier
          .offset { IntOffset(anchor.left.roundToInt(), anchor.top.roundToInt()) }
          .size(
            width = with(density) { anchor.width.toDp() },
            height = with(density) { anchor.height.toDp() },
          )
          .graphicsLayer {
            if (popoverMorph != null) {
              alpha = fluidPopoverMorphOutgoingAlpha(
                opening = open(),
                reducedMotion = reducedMotion,
                calm = popoverMorph.calm.value,
                lead = popoverMorph.lead.value,
                cross = popoverMorph.cross.value,
              )
              val slab = currentMorphSlab()
              if (slab != null) {
                translationX = slab.frame.center.x - anchor.center.x
                translationY = slab.frame.center.y - anchor.center.y
              }
              val shrink = 1f - 0.04f * popoverMorph.calm.value.coerceIn(0f, 1f)
              scaleX = shrink
              scaleY = shrink
            } else {
              val g = growth()
              val gc = growthCross()
              val travel = minOf(g, gc)
              // MAI moltiplicata per la dissolvenza del modale: al primo fotogramma la riga vera
              // e' gia' nascosta e la dissolvenza e' a zero — con `presence` qui dentro il vetro
              // partiva VUOTO. E in chiusura e' questa immagine, riapparendo lungo il ritorno, a
              // coprire lo scambio con la riga vera: quando il layer si smonta sono gia' identiche.
              // Vive fino a meta' viaggio: e' il titolo della riga che TRASLA dentro la card,
              // mentre il testo della card subentra sotto — e all'inverso in chiusura.
              alpha = (1f - travel / 0.5f).coerceIn(0f, 1f)
              val paneCenterX = anchor.left - placement.anchorLeft + placement.paneWidth / 2f
              val paneCenterY = anchor.top - placement.anchorTop + placement.paneHeight / 2f
              translationX = g.coerceAtMost(1f) * (paneCenterX - anchor.center.x)
              translationY = gc.coerceAtMost(1f) * (paneCenterY - anchor.center.y)
              val shrink = 1f - 0.06f * travel.coerceIn(0f, 1f)
              scaleX = shrink
              scaleY = shrink
            }
          }
          .drawWithContent {
            // Un layer rilasciato non si ridisegna: se la lista sotto ha smontato la riga, la
            // finestra apre semplicemente senza immagine in uscita. Niente qui vale un crash.
            runCatching { drawLayer(outgoing) }
          },
      )
    }
  } else if (popoverMorph != null) {
    // Ripiego opaco senza fondale di vetro: disegna la stessa sagoma MORPH ad assi disaccoppiati con
    // angoli continui così il contenitore rientra pulito anche dopo che il testo è sparito in ~120 ms.
    val fallbackFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val fallbackPath = remember { Path() }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .drawBehind {
          val a = fluidPopoverMorphWindowAlpha(
            opening = open(),
            reducedMotion = reducedMotion,
            anchored = hasAnchor,
            presence = presence(),
            lead = popoverMorph.lead.value,
            cross = popoverMorph.cross.value,
          )
          if (a <= 0.004f) return@drawBehind
          val slab = currentMorphSlab() ?: return@drawBehind
          val r = slab.cornerRadii
          fallbackPath.rewind()
          fallbackPath.addContinuousRoundRect(
            slab.frame,
            r.topLeft,
            r.topRight,
            r.bottomRight,
            r.bottomLeft,
          )
          drawPath(fallbackPath, fallbackFill.copy(alpha = fallbackFill.alpha * a))
        },
    )
  }

  Layout(
    // Sopra la tastiera (3.0.1), come il foglio e l'avviso: un pop-up con un campo di ricerca (il
    // selettore dei formati di universal_converter) le finiva sotto. Solo in basso, quindi l'origine resta
    // quella dell'host e l'ancora, la finestra e il ritaglio parlano le stesse coordinate; il pannello si
    // posa nello spazio che resta, e se non ci sta sotto l'ancora va sopra, come sempre.
    modifier = Modifier.fillMaxSize()
      .then(
        when {
          popoverSource != null -> Modifier.onGloballyPositioned { popoverSource.rootOrigin = it.positionInRoot() }
          sourceJourney != null -> Modifier.onGloballyPositioned { sourceJourney.rootOrigin = it.positionInRoot() }
          else -> Modifier
        },
      )
      .imePadding(),
    content = {
      Column(
        modifier = Modifier
          .then(if (parallelHitArea != null) Modifier.fluidParallelModalPanel() else Modifier)
          .then(
            if (popoverMorph != null) {
              // Ritaglio vivo sulla sagoma `MORPH` ad assi disaccoppiati: zero spigoli o sbordature
              // a metà viaggio, spento a riposo e in `reducedMotion`.
              Modifier.graphicsLayer {
                if (reducedMotion || (popoverMorph.isAtRest && open() && retreat() == 0f)) {
                  clip = false
                } else {
                  val slab = currentMorphSlab()
                  if (slab != null) {
                    this.shape = FluidPopoverTravelClipShape(
                      slab.toLocalRoundRect(placement.paneLeft, placement.paneTop),
                    )
                    clip = true
                  } else {
                    clip = false
                  }
                }
              }
            } else if (useMorphWindow) {
              // Il contenuto non esce mai dal vetro mentre si forma o si ritira (3.0): ritagliato sul
              // corpo della finestra, nelle coordinate del pannello. A riposo niente ritaglio.
              Modifier.graphicsLayer {
                val pane = Rect(placement.paneLeft, placement.paneTop, placement.paneLeft + 1f, placement.paneTop + 1f)
                val round = if (sourceJourney != null) {
                  fluidModalTravelClip(windowPhysics, pane, progress(), sourceJourney.focus.value)
                } else {
                  windowPhysics.travelClipIn(pane, if (open()) minOf(growth(), growthCross()) else 0f)
                }
                if (round != null) {
                  this.shape = FluidPopoverTravelClipShape(round)
                  clip = true
                } else {
                  clip = false
                }
              }
            } else {
              Modifier
            },
          )
          .graphicsLayer {
            val g = growth()
            val gc = growthCross()
            val shrink = 1f - retreat() * 0.10f
            if (popoverMorph != null) {
              val isOpen = open()
              alpha = fluidPopoverMorphContentAlpha(
                opening = isOpen,
                reducedMotion = reducedMotion,
                presence = presence(),
                calm = popoverMorph.calm.value,
                contentFade = popoverMorph.contentFade.value,
              )
              val slab = currentMorphSlab()
              val endSlab = placement.endSlab
              if (!reducedMotion && slab != null && endSlab != null) {
                translationX = slab.frame.center.x - endSlab.frame.center.x
                translationY = slab.frame.center.y - endSlab.frame.center.y
              } else {
                translationX = 0f
                translationY = 0f
              }
              val uniformScale = fluidPopoverMorphContentScale(
                reducedMotion = reducedMotion,
                calm = popoverMorph.calm.value,
                retreat = retreat(),
                slab = slab,
                endSlab = endSlab,
              )
              scaleX = uniformScale
              scaleY = uniformScale
              transformOrigin = TransformOrigin(0.5f, 0.5f)
              val blurDp = fluidPopoverMorphContentBlurDp(
                opening = isOpen,
                reducedMotion = reducedMotion,
                calm = popoverMorph.calm.value,
              )
              val blurPx = blurDp * this.density
              renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                blurPx >= FluidPopoverMorphDefaults.ContentBlurCutoffPx
              ) {
                BlurEffect(blurPx, blurPx, TileMode.Decal)
              } else {
                null
              }
            } else if (sourceJourney != null) {
              val p = progress()
              val target = Rect(
                placement.paneLeft, placement.paneTop,
                placement.paneLeft + placement.paneWidth, placement.paneTop + placement.paneHeight,
              )
              val focus = sourceJourney.focus.value
              val map = fluidModalContentMap(windowPhysics, target, p, focus)
              alpha = sourceJourney.contentAlpha(p) * (popoverInk.state?.inkAlpha() ?: 1f)
              translationX = map.translation.x
              translationY = map.translation.y
              scaleX = map.scale
              scaleY = map.scale
              renderEffect = fluidModalLensEffect(lens, windowPhysics, target, map, focus)
              return@graphicsLayer
            } else if (useMorphWindow) {
              // Il contenuto viaggia col contratto del menu che si espande — fluidPhysicsContent,
              // la ricetta gia' approvata — non con uno suo: TRASLA col centro corrente della
              // silhouette, si scala UNIFORME sulla taglia vera (min-dimension, con gli stessi
              // limiti 0.72..1.12), e la scritta si materializza nella seconda meta' del viaggio.
              // La versione precedente teneva il testo a taglia piena dall'inizio: sbordava dal
              // vetro ancora piccolo, ed era "il testo che appare in maniera strana".
              val travel = minOf(g, gc)
              // Subentra TARDI (45%..90% del viaggio): prima e' l'immagine della riga a viaggiare
              // — il titolo che trasla dentro la card — e solo poi si materializza il testo,
              // sotto. La staffetta delle due scritte e' cio' che toglie il popping del testo.
              // In chiusura se ne va PER PRIMO (3.0, il vetro liquido): dal 94% al 62% del ritorno,
              // poi la card si ritira vuota. Prima usciva con la finestra d'apertura rovesciata, e la
              // sua scala (mai sotto 0,9) non stava piu' nella sagoma che rientrava nella riga.
              alpha = presence() * if (open()) {
                ((travel - 0.45f) / 0.45f).coerceIn(0f, 1f)
              } else {
                ((travel - FluidMotion.LiquidContentCloseFrom) / (FluidMotion.LiquidContentCloseTo - FluidMotion.LiquidContentCloseFrom))
                  .coerceIn(0f, 1f)
              }
              val anchorCenterX = placement.anchorLeft + placement.anchorWidth / 2f
              val anchorCenterY = placement.anchorTop + placement.anchorHeight / 2f
              translationX = (1f - g.coerceAtMost(1f)) * (anchorCenterX - size.width / 2f)
              translationY = (1f - gc.coerceAtMost(1f)) * (anchorCenterY - size.height / 2f)
              val endMin = minOf(size.width, size.height)
              // Zoom di pochi punti percentuali, e NIENTE gonfiore del pop sul testo: la
              // trasformazione la racconta gia' l'immagine della riga in viaggio, e un
              // paragrafo che zooma da 0.72 gonfiando oltre l'1 era "il testo esplode".
              // Il pop resta al vetro; la scritta arriva in posa.
              val travelScale = if (endMin > 0f) {
                val startMin = minOf(placement.anchorWidth, placement.anchorHeight)
                (lerp(startMin, endMin, travel.coerceIn(0f, 1f)) / endMin).coerceIn(0.90f, 1f)
              } else {
                1f
              }
              scaleX = travelScale * shrink
              scaleY = travelScale * shrink
              transformOrigin = TransformOrigin(0.5f, 0.5f)
            } else {
              // L'opacita' cavalca la corsa, non l'orologio: vicino all'ancora — i primi istanti
              // di un'apertura, gli ultimi di una chiusura — il pannello e' trasparente, quindi
              // quando se ne va ha finito di dissolversi *prima* di arrivare sulla riga in cui
              // rientra, e le due cose non sono mai leggibili una sopra l'altra.
              alpha = presence() * ((minOf(g, gc) - 0.08f) / 0.27f).coerceIn(0f, 1f)
              scaleX = lerp(placement.startScaleX, 1f, g) * shrink
              scaleY = lerp(placement.startScaleY, 1f, gc) * shrink
              transformOrigin = TransformOrigin(placement.pivotX, placement.pivotY)
            }
            // F2.3b: la dissolvenza dell'inchiostro attorno al passaggio di lato (il contenuto sta in un nodo fratello
            // della finestra, quindi la fa lui): mai un fotogramma col testo del lato sbagliato.
            alpha *= popoverInk.state?.inkAlpha() ?: 1f
          }
          .then(
            // Il vetro lo disegna la finestra qui sopra; senza fondale (per non-popover), il ripiego opaco.
            if (!useMorphWindow && popoverMorph == null) {
              Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            } else {
              Modifier
            },
          )
          // F7.35: un tasto premuto e trascinato resta dentro il popover.
          .fluidPressClip(shape)
          // F7.37: il ritaglio sulla GPU; la sagoma continua la disegnano il fondo o il vetro.
          .fluidClip(shape)
          .semantics {
            paneTitle?.let { this.paneTitle = it }
            isTraversalGroup = true
          },
      ) {
        // **Il contenuto viaggia con la finestra, non compare dentro di lei.**
        //
        // Comparire era il difetto: il testo era gia' alla sua posizione finale e si accendeva mano
        // a mano che il bordo della finestra ci passava sopra, cioe' esattamente l'effetto di una
        // tendina tirata su un cartello gia' scritto. Non e' un'apertura, e' una rivelazione.
        //
        // Traslando dello stesso vettore della finestra, quello che si vede attraverso il buco resta
        // *sempre lo stesso pezzo di contenuto*: al primo fotogramma il titolo sta dove stava il
        // titolo della riga, e da li' scivola al suo posto insieme al bordo che lo scopre. In
        // chiusura la stessa corsa all'indietro riporta il titolo dentro la riga. E' il motivo per
        // cui l'apertura di un'app su iOS si legge come una cosa sola che si avvicina invece che
        // come due cose che si scambiano il posto.
        Column(
          modifier = Modifier
            // Il vetro del contenuto sta sul pannello: ovvio quando il pannello e' il genitore
            // (lo troverebbe da solo), necessario quando e' la finestra che si trasforma, che e'
            // un fratello. Vedi `glassContainer`.
            .glassContainer(paneGlass)
            .graphicsLayer {
              if (popoverMorph != null || sourceJourney != null || !placement.morphFromAnchor) return@graphicsLayer
              // Uniforme, e di pochi punti percentuali. Serve perche' il contenuto *cresca* col bordo
              // invece di stare fermo mentre una tendina lo scopre — ma con un fattore solo per i due
              // assi, che e' l'unica cosa che il testo non perdona.
              val zoom = lerp(FluidPopoverContentStartScale, 1f, growth())
              scaleX = zoom
              scaleY = zoom
              transformOrigin = TransformOrigin(
                if (size.width > 0f) {
                  ((placement.anchorLeft + placement.anchorWidth / 2f) / size.width).coerceIn(0f, 1f)
                } else {
                  0.5f
                },
                if (size.height > 0f) {
                  ((placement.anchorTop + placement.anchorHeight / 2f) / size.height).coerceIn(0f, 1f)
                } else {
                  0.5f
                },
              )
            },
        ) {
          CompositionLocalProvider(
            LocalFluidCanvasBackdrop provides paneGlass,
            LocalFluidCanvasIsGlass provides true,
          ) {
            GlassInkContent(popoverInk, LocalContentColor.current) { content() }
          }
        }
      }
    },
  ) { measurables, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val available = (width - marginPx * 2f).coerceAtLeast(1f)
    val maxContentWidth = minOf(maxWidthPx, available).roundToInt().coerceAtLeast(1)

    val placeable = measurables.first().measure(
      constraints.copy(
        minWidth = minWidthPx.roundToInt().coerceIn(0, maxContentWidth),
        minHeight = 0,
        maxWidth = maxContentWidth,
        maxHeight = (height * FluidPopoverMaxHeightFraction - marginPx * 2f)
          .roundToInt()
          .coerceAtLeast(1),
      ),
    )

    val paneW = placeable.width.toFloat()
    val paneH = placeable.height.toFloat()
    val below: Boolean
    val x: Float
    val y: Float
    val anchor = sourceBounds
    if (anchor == null) {
      below = true
      x = (width - paneW) / 2f
      y = (height - paneH) / 2f
    } else {
      val bottomLimit = height - navBarBottomPx
      val spaceBelow = bottomLimit - anchor.bottom - gapPx - marginPx
      val spaceAbove = anchor.top - gapPx - marginPx
      below = paneH <= spaceBelow || spaceBelow >= spaceAbove
      val maxX = (width - paneW - marginPx).coerceAtLeast(marginPx)
      // Centred on what was touched, then clamped to the screen. A pop-up pinned to the leading edge
      // of a full-width row looks like it belongs to the row text; pinned to its centre it looks like
      // it belongs to the touch.
      x = (anchor.center.x - paneW / 2f).coerceIn(marginPx, maxX)
      y = if (overAnchor && !placeBeside) {
        // Sitting *on* the anchor: the edge the menu grows away from stays put, so the button does
        // not appear to jump the moment it unfolds.
        if (below) {
          anchor.top.coerceAtMost((bottomLimit - paneH - marginPx).coerceAtLeast(marginPx))
        } else {
          (anchor.bottom - paneH).coerceAtLeast(marginPx)
        }
      } else if (below) {
        (anchor.bottom + gapPx).coerceAtMost((bottomLimit - paneH - marginPx).coerceAtLeast(marginPx))
      } else {
        (anchor.top - gapPx - paneH).coerceAtLeast(marginPx)
      }
    }
    val pane = Rect(x, y, x + paneW, y + paneH)
    parallelHitArea?.bounds = pane

    // The pivot is the point on the pop-up closest to what was touched, expressed as a fraction of
    // its own box. Growing from there is the difference between a pop-up that opens *out of* the
    // anchor and one that merely happens to be next to it.
    placement.pivotX = if (anchor == null || placeable.width <= 0) {
      0.5f
    } else {
      ((anchor.center.x - x) / paneW).coerceIn(0f, 1f)
    }
    placement.pivotY = if (anchor == null) 0.5f else if (below) 0f else 1f

    // **Una crescita sola, per ogni pop-up.** Sopra la propria ancora la finestra parte dal
    // rettangolo ESATTO dell'ancora e ne fa viaggiare il bordo (mai il pannello scalato, che
    // schiacciava il testo); accanto a una riga, o senza ancora, parte da un SEME — il pannello stesso
    // a 0,42 attorno al perno piu' vicino a cio' che e' stato toccato, o al proprio centro — e cresce
    // per geometria, non per un layer scalato sul vetro (3.0).
    val start = when {
      popoverSource != null && anchor != null -> anchor
      anchor != null && overAnchor -> anchor
      anchor != null -> fluidMenuSeedFrame(pane, Offset(x + placement.pivotX * paneW, y + placement.pivotY * paneH), FluidPopoverStartScale)
      else -> fluidMenuSeedFrame(pane, pane.center, FluidPopoverStartScale)
    }
    val startRadii = when {
      popoverSource != null && anchor != null ->
        popoverSourceCorners(popoverSource.latest.shape, anchor.size, this, layoutDirection)
      anchor != null && overAnchor ->
        FluidCornerRadii.all(anchorRadiusPx.coerceAtMost(anchor.minDimension / 2f))
      else ->
        FluidCornerRadii.all(fluidPopoverRestRadiusPx(paneRadiusPx, pane) * FluidPopoverStartScale)
    }
    val startSlab = FluidForm.Slab(frame = start, cornerRadii = startRadii)
    val endSlab = FluidForm.Slab(frame = pane, cornerRadii = FluidCornerRadii.all(fluidPopoverRestRadiusPx(paneRadiusPx, pane)))
    placement.morphFromAnchor = anchor != null && overAnchor && placeable.width > 0 && placeable.height > 0
    placement.anchorLeft = start.left - x
    placement.anchorTop = start.top - y
    placement.anchorWidth = start.width
    placement.anchorHeight = start.height
    placement.paneWidth = paneW
    placement.paneHeight = paneH
    placement.paneLeft = x.roundToInt().toFloat()
    placement.paneTop = y.roundToInt().toFloat()
    placement.startSlab = startSlab
    placement.endSlab = endSlab
    placement.availWidth = width.toFloat()
    placement.startScaleX = FluidPopoverStartScale
    placement.startScaleY = FluidPopoverStartScale
    placement.startOffsetX = 0f
    placement.startOffsetY = 0f

    if (popoverMorph != null && useMorphWindow && placeable.width > 0 && placeable.height > 0) {
      if (sourceJourney == null && popoverSource == null) {
        // R40-B2 · L6 · Inviluppo statico del pop-up MORPH senza sorgente (partenza + pannello + respiro trasversale
        // massimo), così la cattura resta delimitata al pannello e il corpo shader gira a scala nativa `1f`.
        val padX = paneW * FluidPopoverMorphDefaults.MaxCrossBreath * 0.5f
        val padY = paneH * FluidPopoverMorphDefaults.MaxCrossBreath * 0.5f
        val maxLeft = edgeMinPx.coerceAtMost(pane.left)
        val maxRight = (width.toFloat() - edgeMinPx).coerceAtLeast(pane.right)
        val blown = Rect(
          (pane.left - padX).coerceAtLeast(maxLeft),
          pane.top - padY,
          (pane.right + padX).coerceAtMost(maxRight),
          pane.bottom + padY,
        )
        placement.captureBounds = Rect(
          minOf(start.left, blown.left),
          minOf(start.top, blown.top),
          maxOf(start.right, blown.right),
          maxOf(start.bottom, blown.bottom),
        )
      }
      windowPhysics.driveExternally(
        from = startSlab,
        to = endSlab,
        progress = {
          if (popoverMorph.isAtRest) 1f
          else maxOf(popoverMorph.lead.value, popoverMorph.cross.value).coerceIn(0f, FluidPopoverTravelCeiling)
        },
        overshootInflationX = 0f,
        overshootInflationY = 0f,
        startFrame = null,
        travelSlab = {
          if (popoverMorph.isAtRest && open() && retreat() == 0f) null else currentMorphSlab()
        },
      )
    } else if (sourceJourney != null && placeable.width > 0 && placeable.height > 0) {
      sourceJourney.drive(windowPhysics, pane, fluidPopoverJourneyRadiusPx(paneRadiusPx, pane), width.toFloat(), this, layoutDirection, progress)
    } else if (useMorphWindow && placeable.width > 0 && placeable.height > 0) {
      // La geometria della finestra si risolve QUI, dove si risolve tutto il resto: l'ancora com'e'
      // davvero, il pannello dov'e' davvero. L'orologio e' `growth` — le molle del modale.
      // La partenza e' il rettangolo ESATTO dell'ancora: partire ribassato dava una spinta verso
      // l'alto all'andata, ma al ritorno la finestra atterrava quattordici punti sotto la riga —
      // "non ritorna al punto originale", ed e' vero. La vita verticale la danno gia' le molle.
      //
      // Oltre l'1 la sagoma NON prosegue lungo il lerp: e' il pannello gonfiato attorno al centro, su
      // tutti i lati, con la molla grande quanto il viaggio e i fianchi tenuti dentro lo schermo —
      // `fluidMenuInflation`, coi numeri della rincorsa di questa finestra (0,6 e il picco 0,15).
      val inflation = fluidMenuInflation(
        paneW = paneW,
        paneH = paneH,
        availW = width.toFloat(),
        edgeMinPx = FluidPopoverPopEdgeMin.toPx(),
        refHeightPx = FluidPopoverPopReferenceHeight.toPx(),
        gain = FluidPopoverWindowPopGain,
        peakOvershoot = FluidPopoverPeakOvershoot,
      )
      // R40-B2 · L6 · Inviluppo statico per tutta l'apertura/chiusura (partenza + pannello + oltrepasso di picco),
      // così la regione di cattura non cambia durante la molla e il corpo del pop-up resta a scala nativa `1f`.
      val padX = paneW * (inflation.x * FluidPopoverPeakOvershoot) * 0.5f
      val padY = paneH * (inflation.y * FluidPopoverPeakOvershoot) * 0.5f
      val blown = Rect(pane.left - padX, pane.top - padY, pane.right + padX, pane.bottom + padY)
      placement.captureBounds = Rect(
        minOf(start.left, blown.left),
        minOf(start.top, blown.top),
        maxOf(start.right, blown.right),
        maxOf(start.bottom, blown.bottom),
      )
      windowPhysics.driveExternally(
        from = startSlab,
        to = endSlab,
        progress = growth,
        overshootInflationX = inflation.x,
        overshootInflationY = inflation.y,
        startFrame = null,
      )
    } else if (placeable.width <= 0 || placeable.height <= 0) {
      placement.captureBounds = null
    }

    layout(width, height) { placeable.place(x.roundToInt(), y.roundToInt()) }
  }
}

/**
 * Il tetto del progresso finche' il popover viaggia: «1 esatto» vuol dire **fermo** (`largeVeilWeight` in
 * `FluidPhysicsEffects.kt` posa di colpo il peso dei grandi). Le molle passano l'1 a ~100 ms dall'inizio, col pannello
 * ancora in moto, e la sfocatura dei modali saltava da 8,8 a 16,3 dp in un fotogramma (R39, FY-82). Sotto il tetto il
 * peso finisce i suoi 0,3 s, e l'1 arriva con `isAtRest` (anche durante l'Indietro predittivo, che a molle ferme non deve
 * far ripartire il peso).
 */
private const val FluidPopoverTravelCeiling = 0.9999f

/**
 * How small the pop-up starts.
 *
 * Not zero. Growing from nothing is a zoom, and a zoom has no material in it — the pop-up has to be
 * recognisably itself from the first frame and simply be *small*, the way the tab bar's pill is
 * always a pill however hard it is squashed.
 */
// Il moto della finestra ancorata (la rincorsa e le molle di assestamento), i tempi del pop-up e
// delle uscite sono token di `FluidMotion` (`PopoverWindowRunUp`, `PopoverWindowSettleX/Y`,
// `PopoverOpenX/Y`, `PopoverWindowExit`, `PopoverExit`, `Popover*Millis`, `SheetSettle`): stessi
// numeri di prima, e con il loro perche' accanto.

/**
 * Quanto dell'oltrepasso della molla diventa GONFIORE della card (via overshootInflation di
 * driveExternally): geometria, non scala del layer — scalare il layer zoomava anche il fondale
 * campionato dentro il vetro, "il testo dietro si muove". Su tutti i lati.
 */

/**
 * La taglia a cui il gonfiore vale [FluidPopoverWindowPopGain] esatto: un pannello piu' alto
 * arriva con piu' slancio e rimbalza di piu', uno piu' basso di meno — "la molla e' grande
 * quanto il viaggio". Il fattore e' bloccato in 0.55..1.6.
 */
private val FluidPopoverPopReferenceHeight = 240.dp

/** Sotto questa distanza dai bordi laterali il gonfiore non deve mai portare la card. */
private val FluidPopoverPopEdgeMin = 6.dp

/** Il picco atteso di (progress − 1) con la rincorsa e la molla di casa: taratura del tetto X. */

private const val FluidPopoverStartScale = 0.42f

/** Quanto e' piccolo il contenuto quando il bordo comincia ad aprirsi. Pochi punti percentuali. */
private const val FluidPopoverContentStartScale = 0.90f

private val FluidPopoverMargin = 16.dp
private val FluidPopoverGap = 10.dp
// Largo abbastanza da far respirare un dettaglio con allegati su un tablet; su un telefono e' la
// larghezza dello schermo meno i margini a decidere, quindi il numero grande non cambia niente li'.
private val FluidPopoverMaxWidth = 620.dp

/**
 * Il pop-up ANCORATO e' una card, non una fascia: un po' piu' stretto della riga da cui nasce,
 * cosi' il morph ha una componente laterale — ma di POCO. A 320 la strizzata dominava e il
 * pannello sembrava rimpicciolirsi invece di crescere; la crescita la deve raccontare l'altezza.
 */
private val FluidPopoverAnchoredMaxWidth = 360.dp

private const val FluidPopoverMaxHeightFraction = 0.78f

/**
 * The pop-up's corner, and it is [FluidRadius.Group] on purpose.
 *
 * A pop-up that grows out of a row is growing out of a *grouped list*, and it starts at that row's
 * rectangle: if its radius were its own number, the first frame would be the row with the wrong
 * corners and the animation would be spent correcting them. Sharing the group's radius means the
 * corner the pop-up starts with is the corner it was standing on.
 */
internal val FluidPopoverRadius = FluidRadius.Group

/**
 * P-71 · Il tetto finito del raggio di un popover: piu' di metà del lato più corto di ogni pannello (largo al piu' 620 dp),
 * quindi a riposo vale sempre la capsula. Serve perche' nessun pezzo della catena (forma, ritaglio, ombra, sagoma) riceva
 * un infinito: `Dp.Infinity` dava `∞ · 0 = NaN` nella scala degli angoli e faceva cadere il ritaglio (riesame, D1).
 */
internal val FluidPopoverRadiusLimit: Dp = 1024.dp

/**
 * P-71 · Il raggio chiesto dal portale, risolto:
 * - null, `Dp.Unspecified` o un altro NaN: [FluidPopoverRadius], il raggio di serie;
 * - negativo, anche `-Dp.Infinity`: zero, l'angolo vivo;
 * - oltre [FluidPopoverRadiusLimit], anche `Dp.Infinity`: il tetto, cioè la capsula;
 * - altrimenti il raggio chiesto. Il limite a metà del lato più corto lo mette poi [fluidPopoverRestRadiusPx].
 */
internal fun fluidPopoverRadiusOrDefault(requested: Dp?): Dp =
  if (requested == null || requested.value.isNaN()) FluidPopoverRadius else requested.coerceIn(0.dp, FluidPopoverRadiusLimit)

/**
 * P-71 · Il raggio del pannello posato: mai oltre metà del lato più corto, come fanno da sé il ritaglio
 * (`CornerBasedShape`) e l'ombra (`PhysicsShadowCache`). Detto anche alla sagoma di Fluid-physics, così vetro, luce del bordo,
 * ritaglio e ombra arrivano sulla stessa capsula. Un NaN vale zero, un infinito la metà del lato. Al raggio di serie su un
 * pannello alto almeno 44 dp non cambia niente.
 */
internal fun fluidPopoverRestRadiusPx(radiusPx: Float, pane: Rect): Float =
  if (radiusPx.isNaN()) 0f else radiusPx.coerceIn(0f, (minOf(pane.width, pane.height) / 2f).coerceAtLeast(0f))

/**
 * P-71, dopo il ricontrollo (R1) · Il raggio d'arrivo che il pannello da' al viaggio dalla sorgente
 * (`FluidSourceJourney.drive`): lo stesso della lastra d'arrivo e del seme, [fluidPopoverRestRadiusPx]. Prima riceveva il
 * raggio grezzo, fino al tetto (2688 px al ritorno contro un mezzo lato di 262,5): non si vedeva, perche' ogni consumatore
 * limita a metà lato, ma il raggio che esce dal popover deve essere uno solo.
 */
internal fun fluidPopoverJourneyRadiusPx(radiusPx: Float, pane: Rect): Float = fluidPopoverRestRadiusPx(radiusPx, pane)

private val FluidContextMenuMinWidth = 210.dp
private val FluidContextMenuMaxWidth = 300.dp

/**
 * L'ottica della finestra di un pop-up (F8.8b): quella dei pannelli, e senza velo ([modal] falso, un compito in parallelo)
 * quella dei pannelli sopra una pagina nitida, che smeriglia di piu' perche' sotto niente ha gia' sfocato la pagina.
 */
internal fun fluidPopoverWindowOptics(modal: Boolean): GlassOptics = GlassDefaults.panelOptics(overSharpPage = !modal)

/** La finestra di un pop-up dalla sorgente cattura il fondale solo nella regione del viaggio e del pannello (F8.8b). */
internal const val FluidPopoverLimitsCapture: Boolean = true
