package dev.antigravity.fluidengine.ui.fluid

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import dev.antigravity.fluidengine.ui.glass.backdrop.glassApiLevel
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropFaces
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropLens
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropMotion
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropRecipe
import dev.antigravity.fluidengine.ui.glass.interaction.glassDrop
import dev.antigravity.fluidengine.ui.glass.interaction.glassDropSquash
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Le taglie del selettore a schede adattivo [FluidGlassTabs].
 *
 * A differenza di [FluidSegmentedControl] (a tutta larghezza e con segmenti di peso uguale), qui ogni scheda occupa la
 * propria larghezza naturale e la pista a capsula si dimensiona esattamente sul contenuto. L'altezza indicata è un
 * **minimo**: col testo ingrandito fino al 200% le schede crescono in altezza senza tagliare mai una parola.
 */
enum class FluidGlassTabsSize(
  /** Altezza minima della singola scheda (e della pillola a riposo). */
  val minItemHeight: Dp,
  /** Margine laterale del contenuto dentro ciascuna scheda. */
  val horizontalPadding: Dp,
  /** Lato dell'icona opzionale accanto all'etichetta. */
  val iconSize: Dp,
  /** Spazio fra icona ed etichetta dentro la stessa scheda. */
  val iconSpacing: Dp,
) {
  /** Compatta: pillola da 28 dp, pista da 36 dp. */
  Compact(minItemHeight = 28.dp, horizontalPadding = 12.dp, iconSize = 15.dp, iconSpacing = 5.dp),

  /** Di serie: pillola da 32 dp, pista da 40 dp. */
  Regular(minItemHeight = 32.dp, horizontalPadding = 14.dp, iconSize = 16.dp, iconSpacing = 6.dp),

  /** Ampia: pillola da 40 dp, pista da 48 dp, comoda anche come selettore principale. */
  Large(minItemHeight = 40.dp, horizontalPadding = 16.dp, iconSize = 18.dp, iconSpacing = 8.dp),
}

/** Misure e parametri ottici di serie di [FluidGlassTabs]. */
object FluidGlassTabsDefaults {
  /** Margine interno tutto attorno alla pista a capsula, fra pista e pillola: 4 dp. */
  val TrackPadding: Dp = 4.dp

  /** Spazio fra due schede adiacenti nella pista: 4 dp. */
  val ItemSpacing: Dp = 4.dp

  /** Rigonfiamento orizzontale della lente in viaggio / pressione: +12%. */
  internal const val TravelSwellX: Float = 0.12f

  /** Rigonfiamento verticale della lente in viaggio / pressione: +30%. */
  internal const val TravelSwellY: Float = 0.30f

  /** Leggero ingrandimento ottico dell'etichetta sotto la lente aperta: +6%. */
  internal const val LensMagnification: Float = 0.06f

  /** Frazione della larghezza d'arrivo entro cui la lente comincia a richiudersi nella pillola di riposo. */
  internal const val TravelSettleFraction: Float = 0.06f
}

/**
 * Selettore a Tab adattivo **non a tutta larghezza** con pillola/lente di vetro liquido a larghezza dinamica (F8.135).
 *
 * A differenza di [FluidSegmentedControl] — che riempie la larghezza con segmenti uguali e resta intatto per le app che
 * lo usano — [FluidGlassTabs]:
 *  - si dimensiona esattamente sul contenuto (`wrapContentWidth`, non forza `fillMaxWidth`): la pista a capsula misura
 *    la somma delle larghezze naturali delle opzioni più margini e spaziatura ([FluidGlassTabsDefaults.TrackPadding] e
 *    [FluidGlassTabsDefaults.ItemSpacing]);
 *  - quando un genitore è più stretto (o col testo di sistema al 200%) scorre orizzontalmente in modo sicuro
 *    (`scrollable = true`, di serie) senza troncare le etichette;
 *  - misura in un `Layout` dedicato il rettangolo reale `(left, width)` di ciascuna opzione già al primo frame (**zero
 *    salti al fotogramma zero**, pieno supporto **LTR** e **RTL**);
 *  - anima **insieme** sia il centro sia la larghezza della pillola/lente di selezione con molle asciutte
 *    ([FluidMotion.GlassTabsSlide] al tocco, [FluidMotion.GlassTabsDrag] durante il trascinamento continuo del dito):
 *    durante il viaggio la lente si gonfia leggermente (+12% larghezza, +30% altezza), diventa cristallina e piega e
 *    ingrandisce le etichette che attraversa, tagliando nettamente il colore dell'etichetta lungo la propria sagoma,
 *    per poi riassestarsi nella pillola pulita della nuova larghezza;
 *  - a riposo non ricattura e non anima nulla; con `reducedMotion = true` salta in modo pulito senza rigonfiamenti;
 *    sotto API 33 o su [FluidGlassModel.Classic] usa una pillola animata in posizione e larghezza col medesimo taglio
 *    netto del colore lungo il bordo.
 *
 * @param options l'elenco delle schede da mostrare. Se vuoto non disegna nulla.
 * @param selected l'opzione attualmente selezionata.
 * @param onSelect chiamata quando l'utente sceglie una scheda diversa (tocco o rilascio dopo trascinamento).
 * @param modifier modificatore esterno: di serie non forza `fillMaxWidth`.
 * @param enabled se falso sfuma al 50% e ignora tocchi e trascinamenti.
 * @param size taglia della pista e delle schede ([FluidGlassTabsSize.Regular] di serie).
 * @param scrollable se vero (di serie) permette lo scorrimento orizzontale sicuro quando le schede superano il genitore
 *   (es. schermi stretti o scala testo 200%).
 * @param icon icona opzionale accanto all'etichetta di ciascuna scheda.
 * @param content contenuto personalizzato al posto di `icon` + testo; [label] resta obbligatoria per TalkBack.
 * @param label il testo della scheda (e il nome per TalkBack quando si usa [content] o icone senza testo).
 */
@Composable
fun <T> FluidGlassTabs(
  options: List<T>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  size: FluidGlassTabsSize = FluidGlassTabsSize.Regular,
  scrollable: Boolean = true,
  icon: (@Composable (option: T, selected: Boolean) -> Unit)? = null,
  content: (@Composable (option: T, selected: Boolean) -> Unit)? = null,
  label: (T) -> String,
) {
  if (options.isEmpty()) return

  val scheme = MaterialTheme.colorScheme
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val systemContrast = FluidSystemContrast.level(LocalFluidSystemContrast.current)
  val reduceTransparency = currentFluidReduceTransparency()
  val density = LocalDensity.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val darkSurface = GlassDefaults.isDarkSurface()
  val scope = rememberCoroutineScope()
  val haptics = LocalFluidHaptics.current
  val selectedIndex = options.indexOf(selected).coerceAtLeast(0)

  val dropFace = GlassDropFaces.forSurface(darkSurface)
  val accent = scheme.primary
  // Sotto API 33 non esiste AGSL, con Classic si usa il ripiego pulito e con trasparenza ridotta evitiamo
  // la lente trasparente: usiamo la pillola nitida animata in posizione + larghezza con taglio netto lungo il contorno.
  val agslLensAvailable = isRenderEffectSupported() &&
    glassApiLevel() >= FluidGlassLiquidMinSdk &&
    LocalFluidGlassModel.current == FluidGlassModel.Liquid &&
    !reduceTransparency
  val wellSource = if (agslLensAvailable) rememberGlassBackdrop(blurRadius = 0.dp) else null
  val labelsSource = if (agslLensAvailable) rememberGlassBackdrop(blurRadius = 0.dp) else null
  val lensBackdrop = if (wellSource != null && labelsSource != null) {
    rememberCombinedGlassBackdrop(wellSource, labelsSource)
  } else {
    null
  }

  val trackShape = FluidCapsuleShape
  val pillShape = FluidCapsuleShape
  val trackBackdrop = fluidControlGlassBackdrop()
  val trackGlass = if (trackBackdrop != null && !reduceTransparency) {
    val stacked = LocalFluidCanvasIsGlass.current
    Modifier.glassSurface(
      state = trackBackdrop,
      tint = if (stacked) GlassDefaults.stackedContentTint() else GlassDefaults.contentTint(),
      shape = trackShape,
      role = GlassRole.Content,
      optics = if (stacked) GlassDefaults.stackedContentOptics() else GlassDefaults.optics(GlassRole.Content),
    )
  } else {
    Modifier
  }

  val wellAlpha = when {
    systemContrast > 0f -> if (darkSurface) 0.16f else 0.12f
    darkSurface -> 0.09f
    else -> 0.06f
  }
  val well = Modifier.background(scheme.onSurface.copy(alpha = wellAlpha), trackShape)

  val insetPx = with(density) { FluidGlassTabsDefaults.TrackPadding.roundToPx() }
  val spacingPx = with(density) { FluidGlassTabsDefaults.ItemSpacing.roundToPx() }
  val minItemHeightPx = with(density) { size.minItemHeight.roundToPx() }

  val geometry = remember { FluidGlassTabsGeometry() }
  val motion = remember(scope) { FluidGlassTabsMotionState(scope) }
  var currentIndex by remember { mutableIntStateOf(selectedIndex) }
  var viewportWidthPx by remember { mutableIntStateOf(0) }
  val scrollState = rememberScrollState()

  val currentOptions by rememberUpdatedState(options)
  val currentOnSelect by rememberUpdatedState(onSelect)
  val currentEnabled by rememberUpdatedState(enabled)
  val currentHaptics by rememberUpdatedState(haptics)
  val currentReducedMotion by rememberUpdatedState(reducedMotion)
  val currentScrollable by rememberUpdatedState(scrollable)

  // Riallinea lo stato quando la selezione cambia dall'esterno (stato ripristinato, reset filtro).
  LaunchedEffect(selectedIndex, motion) {
    if (currentIndex != selectedIndex) {
      currentIndex = selectedIndex
      val slot = geometry.slots.getOrNull(selectedIndex)
      if (slot != null) {
        motion.animateToSlot(selectedIndex, slot, currentReducedMotion)
      }
    }
  }

  // Porta in vista la scheda selezionata quando la barra scorre orizzontalmente.
  LaunchedEffect(currentIndex, viewportWidthPx, scrollable, rtl) {
    if (!scrollable || scrollState.maxValue <= 0 || viewportWidthPx <= 0) return@LaunchedEffect
    val slot = geometry.slots.getOrNull(currentIndex) ?: return@LaunchedEffect
    val targetScroll = fluidGlassTabsScrollTarget(
      slotCenterX = slot.centerX,
      trackWidth = geometry.trackWidth.toFloat(),
      viewportWidth = viewportWidthPx.toFloat(),
      maxScroll = scrollState.maxValue,
      rtl = rtl,
    )
    if (abs(scrollState.value - targetScroll) > 1) {
      if (currentReducedMotion) scrollState.scrollTo(targetScroll)
      else scrollState.animateScrollTo(targetScroll)
    }
  }

  // Se le misure cambiano (cambio scala testo, cambio opzioni, rotazione, RTL) mentre la lente è ferma,
  // riallinea la pillola senza animazioni fantasma.
  SideEffect {
    val slot = geometry.slots.getOrNull(currentIndex)
    if (slot != null) {
      motion.syncLayoutIfIdle(currentIndex, slot)
    }
  }

  val activeInk = scheme.onSurface
  val restingInk = when {
    systemContrast > 0f -> scheme.onSurface
    trackBackdrop != null || LocalFluidCanvasIsGlass.current -> scheme.onSurface.copy(alpha = 0.86f)
    else -> scheme.onSurface.copy(alpha = 0.76f)
  }
  val labelStyle = when (size) {
    FluidGlassTabsSize.Compact -> MaterialTheme.typography.labelMedium
    FluidGlassTabsSize.Regular -> MaterialTheme.typography.bodySmall
    FluidGlassTabsSize.Large -> MaterialTheme.typography.bodyMedium
  }.copy(fontWeight = FontWeight.SemiBold)

  val lensMask = remember { SegmentedLensMask() }
  val dropMotion = remember(motion) {
    GlassDropMotion(
      progress = { motion.pressProgress.coerceIn(0f, 1f) },
      scaleX = { fluidGlassTabsSwellScaleX(motion.pressProgress, currentReducedMotion) },
      scaleY = { fluidGlassTabsSwellScaleY(motion.pressProgress, currentReducedMotion) },
      velocity = { motion.velocity },
    )
  }

  // Gestione del tocco prolungato e del trascinamento continuo sulla lente (LTR e RTL).
  val dragModifier = Modifier.pointerInput(motion, geometry, rtl) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      if (!currentEnabled) return@awaitEachGesture
      val slots = geometry.slots
      if (slots.isEmpty()) return@awaitEachGesture

      val onPill = fluidGlassTabsTouchOnPill(down.position.x, motion.centerX, motion.width)
      val canScrollTrack = currentScrollable && scrollState.maxValue > 0

      if (onPill) {
        // Sulla pillola scelta: apriamo subito la lente sul posto e seguiamo il trascinamento orizzontale;
        // uno scorrimento verticale resta comunque della pagina.
        down.consume()
        motion.beginHold(currentReducedMotion)
        var travel = Offset.Zero
        var claimed = false
        var dragX = motion.centerX
        var lastTickIndex = fluidGlassTabsNearestIndex(dragX, slots)
        while (true) {
          val event = awaitPointerEvent(if (claimed) PointerEventPass.Initial else PointerEventPass.Main)
          val change = event.changes.fastFirstOrNull { it.id == down.id } ?: break
          if (!change.pressed) {
            if (claimed) change.consume()
            break
          }
          val delta = change.positionChangeIgnoreConsumed()
          if (!claimed) {
            travel += delta
            when (fluidSliderClaim(travel, viewConfiguration.touchSlop)) {
              FluidSliderClaim.Slider -> {
                claimed = true
                dragX = fluidGlassTabsClampCenterX(change.position.x, slots)
              }
              FluidSliderClaim.Page -> break
              FluidSliderClaim.Undecided -> Unit
            }
          }
          if (claimed) {
            change.consume()
            if (delta.x != 0f) {
              dragX = fluidGlassTabsClampCenterX(dragX + delta.x, slots)
              val w = fluidGlassTabsInterpolateWidth(dragX, slots)
              motion.dragTo(dragX, w, geometry.trackWidth.toFloat(), currentReducedMotion)
              val near = fluidGlassTabsNearestIndex(dragX, slots)
              if (near != lastTickIndex) {
                lastTickIndex = near
                currentHaptics.play(FluidHapticEvent.Tick)
              }
            }
          }
        }
        val targetIndex = if (claimed) fluidGlassTabsNearestIndex(dragX, slots) else currentIndex
        val targetSlot = slots.getOrNull(targetIndex) ?: slots[currentIndex.coerceIn(0, slots.lastIndex)]
        motion.endHold(targetIndex, targetSlot, currentReducedMotion)
        if (targetIndex != currentIndex) {
          currentIndex = targetIndex
          currentOptions.getOrNull(targetIndex)?.let { currentOnSelect(it) }
        }
        return@awaitEachGesture
      }

      // Fuori dalla pillola: se la pista non scorre orizzontalmente, uno scivolamento laterale oltre lo slop
      // richiama la lente sotto il dito (come iOS / FluidSegmentedControl); se invece la pista trabocca,
      // lasciamo che il dito scorra la pista per raggiungere le schede fuori schermo.
      if (canScrollTrack) return@awaitEachGesture

      val slid = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
        ?: return@awaitEachGesture
      var dragX = fluidGlassTabsClampCenterX(slid.position.x, slots)
      var lastTickIndex = fluidGlassTabsNearestIndex(dragX, slots)
      motion.beginHold(currentReducedMotion)
      motion.dragTo(
        centerX = dragX,
        width = fluidGlassTabsInterpolateWidth(dragX, slots),
        trackWidth = geometry.trackWidth.toFloat(),
        reducedMotion = currentReducedMotion,
      )
      if (lastTickIndex != currentIndex) {
        currentHaptics.play(FluidHapticEvent.Tick)
      }
      val id = slid.id
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.fastFirstOrNull { it.id == id } ?: break
        val dx = change.positionChange().x
        change.consume()
        if (!change.pressed) break
        if (dx != 0f) {
          dragX = fluidGlassTabsClampCenterX(dragX + dx, slots)
          val w = fluidGlassTabsInterpolateWidth(dragX, slots)
          motion.dragTo(dragX, w, geometry.trackWidth.toFloat(), currentReducedMotion)
          val near = fluidGlassTabsNearestIndex(dragX, slots)
          if (near != lastTickIndex) {
            lastTickIndex = near
            currentHaptics.play(FluidHapticEvent.Tick)
          }
        }
      }
      val targetIndex = fluidGlassTabsNearestIndex(dragX, slots)
      val targetSlot = slots.getOrNull(targetIndex) ?: slots[currentIndex.coerceIn(0, slots.lastIndex)]
      motion.endHold(targetIndex, targetSlot, currentReducedMotion)
      if (targetIndex != currentIndex) {
        currentIndex = targetIndex
        currentOptions.getOrNull(targetIndex)?.let { currentOnSelect(it) }
      }
    }
  }

  val optionFace: @Composable (option: T, isSelected: Boolean, color: Color) -> Unit = { option, isSelected, color ->
    CompositionLocalProvider(LocalContentColor provides color) {
      if (content != null) {
        content(option, isSelected)
      } else {
        val text = label(option)
        Row(
          horizontalArrangement = Arrangement.spacedBy(size.iconSpacing),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (icon != null) {
            Box(modifier = Modifier.size(size.iconSize), contentAlignment = Alignment.Center) {
              icon(option, isSelected)
            }
          }
          if (text.isNotEmpty()) {
            BasicText(
              text = text,
              style = labelStyle.copy(color = color),
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }

  val pillProbe = remember(motion) {
    { floatArrayOf(motion.centerX, motion.width, motion.pressProgress) }
  }

  // Contenitore esterno: NON forza fillMaxWidth! Avvolge esattamente il contenuto (e scorre se più stretto).
  Box(
    modifier = modifier
      .semantics { this[FluidGlassTabsPillProbeKey] = pillProbe }
      .fluidDimmed(enabled, 0.5f)
      .onSizeChanged { viewportWidthPx = it.width }
      .then(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier),
  ) {
    Layout(
      modifier = dragModifier,
      content = {
        // Slot 0: pista a capsula (vetro Content se c'è un fondale + pozzetto incassato).
        Box(modifier = Modifier.then(trackGlass).then(well))

        // Slot 1: sorgente invisibile del pozzetto per la lente AGSL.
        if (wellSource != null) {
          Box(modifier = Modifier.alpha(0f).glassBackdropSource(wellSource).then(well))
        } else {
          Box(Modifier)
        }

        // Slot 2: sorgente invisibile delle etichette in colore d'accento per la lente AGSL,
        // con leggero ingrandimento ottico centrato sulla posizione viva della lente.
        if (labelsSource != null) {
          FluidGlassTabsPlacedRow(
            geometry = geometry,
            insetPx = insetPx,
            modifier = Modifier
              .clearAndSetSemantics {}
              .alpha(0f)
              .glassBackdropSource(labelsSource)
              .graphicsLayer {
                colorFilter = ColorFilter.tint(accent)
                val mag = fluidGlassTabsLensMagnification(motion.pressProgress, currentReducedMotion)
                if (mag != 1f && this.size.width > 0f) {
                  transformOrigin = TransformOrigin(
                    pivotFractionX = (motion.centerX / this.size.width).coerceIn(0f, 1f),
                    pivotFractionY = 0.5f,
                  )
                  scaleX = mag
                  scaleY = mag
                }
              },
          ) {
            options.forEachIndexed { index, option ->
              Box(
                modifier = Modifier.padding(horizontal = size.horizontalPadding),
                contentAlignment = Alignment.Center,
              ) {
                optionFace(option, index == currentIndex, activeInk)
              }
            }
          }
        } else {
          Box(Modifier)
        }

        // Slot 3: pillola / lente di selezione dinamica (larghezza e centro animati insieme).
        Box(
          modifier = Modifier
            .graphicsLayer {
              val cx = motion.centerX
              if (cx.isFinite() && this.size.width > 0f) {
                translationX = cx - this.size.width / 2f
              }
            }
            .then(
              if (lensBackdrop != null) {
                Modifier.glassDrop(
                  backdrop = lensBackdrop.backdrop,
                  motion = dropMotion,
                  lensSize = GlassDropLens.Slider,
                  face = dropFace,
                  reducedMotion = { currentReducedMotion },
                  shape = pillShape,
                )
              } else {
                // Ripiego pulito sotto API 33 o con trasparenza ridotta: pillola animata in posizione + larghezza
                // con leggero rigonfiamento tattile e filo superiore nitido.
                val rimBrush = remember(darkSurface) {
                  Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (darkSurface) 0.24f else 0.65f),
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (darkSurface) 0.18f else 0.06f),
                  )
                }
                Modifier
                  .graphicsLayer {
                    scaleX = fluidGlassTabsSwellScaleX(motion.pressProgress, currentReducedMotion)
                    scaleY = fluidGlassTabsSwellScaleY(motion.pressProgress, currentReducedMotion)
                  }
                  .shadow(elevation = 2.dp, shape = pillShape, clip = false)
                  .clip(pillShape)
                  .background(dropFace)
                  .drawWithContent {
                    drawContent()
                    val strokePx = 0.75.dp.toPx()
                    val radius = (this.size.height - strokePx) / 2f
                    drawRoundRect(
                      brush = rimBrush,
                      topLeft = Offset(strokePx / 2f, strokePx / 2f),
                      size = androidx.compose.ui.geometry.Size(
                        (this.size.width - strokePx).coerceAtLeast(0f),
                        (this.size.height - strokePx).coerceAtLeast(0f),
                      ),
                      cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                      style = Stroke(width = strokePx),
                    )
                  }
              },
            ),
        )

        // Slot 4: riga visibile e interattiva delle schede (misura i rettangoli reali al fotogramma 0!).
        // Fuori dalla lente si disegna l'etichetta in colore di riposo; dentro la sagoma della lente
        // l'etichetta cede il passo a quella rifratta/ingrandita vista attraverso il vetro (o allo strato
        // attivo nitidamente ritagliato nel ripiego API < 33).
        Layout(
          modifier = Modifier
            .selectableGroup()
            .drawWithContent {
              val w = motion.width
              val cx = motion.centerX
              if (!cx.isFinite() || !w.isFinite() || w <= 0f) {
                drawContent()
                return@drawWithContent
              }
              val inside = if (lensBackdrop != null) {
                segmentedLabelsInsideDrop(dropFace, motion.pressProgress)
              } else {
                0f
              }
              if (lensBackdrop != null && inside >= 1f - GlassTabsMaskEpsilon) {
                // A riposo con lente chiusa: un disegno diretto senza clipPath né saveLayer.
                drawContent()
              } else {
                val frame = fluidGlassTabsPillFrame(
                  centerX = cx,
                  width = w,
                  trackHeight = this.size.height,
                  inset = insetPx.toFloat(),
                )
                val squash = glassDropSquash(
                  velocity = motion.velocity,
                  divisor = GlassDropRecipe.SquashDivisor,
                  signed = false,
                  reducedMotion = currentReducedMotion,
                )
                val sx = fluidGlassTabsSwellScaleX(motion.pressProgress, currentReducedMotion) / squash.xDivisor
                val sy = fluidGlassTabsSwellScaleY(motion.pressProgress, currentReducedMotion) * squash.yFactor
                val path = lensMask.outline(
                  frame = frame,
                  scaleX = sx,
                  scaleY = sy,
                  shape = pillShape,
                  layoutDirection = layoutDirection,
                  density = this,
                )
                clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
                if (inside > GlassTabsMaskEpsilon) {
                  clipPath(path) {
                    drawContext.canvas.saveLayer(Rect(Offset.Zero, this.size), lensMask.paint(inside))
                    this@drawWithContent.drawContent()
                    drawContext.canvas.restore()
                  }
                }
              }
            },
          content = {
            options.forEachIndexed { index, option ->
              val isSelected = index == currentIndex
              val textLabel = label(option)
              val inkColor = if (lensBackdrop != null && isSelected) activeInk else restingInk
              Box(
                modifier = Modifier
                  .semantics {
                    this.role = Role.Tab
                    this.selected = isSelected
                    if (!enabled) disabled()
                    if (content != null || textLabel.isBlank()) {
                      this.contentDescription = textLabel
                    }
                  }
                  .fluidPressable(
                    onClick = {
                      if (index == currentIndex) return@fluidPressable
                      currentIndex = index
                      val targetSlot = geometry.slots.getOrNull(index)
                      if (targetSlot != null) {
                        motion.animateToSlot(index, targetSlot, currentReducedMotion)
                      }
                      currentHaptics.play(FluidHapticEvent.Tick)
                      currentOnSelect(option)
                    },
                    enabled = enabled,
                    pressedScale = 1f,
                    haptic = null,
                    focusShape = pillShape,
                  )
                  .padding(horizontal = size.horizontalPadding),
                contentAlignment = Alignment.Center,
              ) {
                optionFace(option, isSelected, inkColor)
              }
            }
          },
        ) { optionMeasurables, rowConstraints ->
          val unbounded = Constraints(
            minWidth = 0,
            maxWidth = Constraints.Infinity,
            minHeight = minItemHeightPx,
            maxHeight = rowConstraints.maxHeight,
          )
          var placeables = optionMeasurables.map { it.measure(unbounded) }
          val naturalWidths = IntArray(placeables.size) { placeables[it].width }
          val (naturalTrackWidth, _) = fluidGlassTabsLayoutSlots(naturalWidths, insetPx, spacingPx, rtl)

          // Se lo scorrimento è spento e il genitore è più stretto, ripartiamo in proporzione senza crash.
          if (!scrollable && rowConstraints.hasBoundedWidth && naturalTrackWidth > rowConstraints.maxWidth) {
            val chrome = insetPx * 2 + (placeables.size - 1).coerceAtLeast(0) * spacingPx
            val budget = (rowConstraints.maxWidth - chrome).coerceAtLeast(placeables.size)
            val sumNatural = naturalWidths.sum().coerceAtLeast(1)
            placeables = optionMeasurables.mapIndexed { idx, measurable ->
              val share = max(1, (naturalWidths[idx].toFloat() / sumNatural * budget).roundToInt())
              measurable.measure(
                Constraints(
                  minWidth = 0,
                  maxWidth = share,
                  minHeight = minItemHeightPx,
                  maxHeight = rowConstraints.maxHeight,
                ),
              )
            }
          }

          val finalWidths = IntArray(placeables.size) { placeables[it].width }
          val itemHeight = max(minItemHeightPx, placeables.maxOfOrNull { it.height } ?: minItemHeightPx)
          val (computedTrackWidth, computedSlots) = fluidGlassTabsLayoutSlots(finalWidths, insetPx, spacingPx, rtl)
          val trackHeight = itemHeight + insetPx * 2

          // Scriviamo la geometria in modo sincrono nello stesso passo di misura, prima del disegno del frame 0.
          geometry.update(computedTrackWidth, trackHeight, itemHeight, computedSlots)

          layout(computedTrackWidth, trackHeight) {
            placeables.forEachIndexed { idx, placeable ->
              val slot = computedSlots[idx]
              val y = insetPx + (itemHeight - placeable.height) / 2
              // slot.left è già in coordinate fisiche (specchiato per RTL): place, non placeRelative.
              placeable.place(slot.left.roundToInt(), y)
            }
          }
        }

        // Slot 5: solo nel ripiego senza lente AGSL (API < 33 o trasparenza ridotta):
        // etichette nel colore attivo tagliate nettamente lungo la sagoma della pillola in movimento.
        if (lensBackdrop == null) {
          FluidGlassTabsPlacedRow(
            geometry = geometry,
            insetPx = insetPx,
            modifier = Modifier
              .clearAndSetSemantics {}
              .drawWithContent {
                val cx = motion.centerX
                val w = motion.width
                if (!cx.isFinite() || !w.isFinite() || w <= 0f) return@drawWithContent
                val frame = fluidGlassTabsPillFrame(cx, w, this.size.height, insetPx.toFloat())
                val path = lensMask.outline(
                  frame = frame,
                  scaleX = fluidGlassTabsSwellScaleX(motion.pressProgress, currentReducedMotion),
                  scaleY = fluidGlassTabsSwellScaleY(motion.pressProgress, currentReducedMotion),
                  shape = pillShape,
                  layoutDirection = layoutDirection,
                  density = this,
                )
                clipPath(path) { this@drawWithContent.drawContent() }
              },
          ) {
            options.forEachIndexed { index, option ->
              Box(
                modifier = Modifier.padding(horizontal = size.horizontalPadding),
                contentAlignment = Alignment.Center,
              ) {
                optionFace(option, true, activeInk)
              }
            }
          }
        } else {
          Box(Modifier)
        }
      },
    ) { measurables, constraints ->
      // 1. Misuriamo prima le schede visibili: calcolano i rettangoli reali di tutte le opzioni al frame 0.
      val visibleLabels = measurables[SLOT_VISIBLE_LABELS].measure(
        Constraints(
          minWidth = 0,
          maxWidth = if (scrollable) Constraints.Infinity else constraints.maxWidth,
          minHeight = 0,
          maxHeight = constraints.maxHeight,
        ),
      )
      val trackW = geometry.trackWidth.coerceAtLeast(visibleLabels.width)
      val trackH = geometry.trackHeight.coerceAtLeast(visibleLabels.height)
      val itemH = geometry.itemHeight.coerceAtLeast(1)

      // 2. Al fotogramma 0 posizioniamo subito la pillola sulla scheda selezionata: zero salti!
      motion.ensureInitialBounds(geometry.slots, currentIndex)

      val fullTrack = Constraints.fixed(trackW, trackH)
      val trackBg = measurables[SLOT_TRACK_BG].measure(fullTrack)
      val wellLayer = measurables[SLOT_WELL_SOURCE].measure(fullTrack)
      val accentLabels = measurables[SLOT_ACCENT_LABELS].measure(fullTrack)
      val fallbackActive = measurables[SLOT_FALLBACK_ACTIVE].measure(fullTrack)

      // 3. La pillola prende la propria larghezza animata: gli angoli restano semicerchi perfetti a ogni larghezza.
      val pillW = motion.width
        .takeIf { it.isFinite() && it > 0f }
        ?.roundToInt()
        ?.coerceIn(1, trackW)
        ?: geometry.slots.getOrNull(currentIndex)?.width?.roundToInt()?.coerceIn(1, trackW)
        ?: 1
      val pill = measurables[SLOT_PILL].measure(Constraints.fixed(pillW, itemH))

      layout(trackW, trackH) {
        trackBg.place(0, 0)
        wellLayer.place(0, 0)
        accentLabels.place(0, 0)
        pill.place(0, insetPx)
        visibleLabels.place(0, 0)
        fallbackActive.place(0, 0)
      }
    }
  }
}

private const val SLOT_TRACK_BG = 0
private const val SLOT_WELL_SOURCE = 1
private const val SLOT_ACCENT_LABELS = 2
private const val SLOT_PILL = 3
private const val SLOT_VISIBLE_LABELS = 4
private const val SLOT_FALLBACK_ACTIVE = 5
private const val GlassTabsMaskEpsilon = 0.002f

/** Sonda interna a costo zero (lambda letta solo dai test UI) per misurare `[centerX, width, pressProgress]` della pillola. */
internal val FluidGlassTabsPillProbeKey: SemanticsPropertyKey<() -> FloatArray> =
  SemanticsPropertyKey("FluidGlassTabsPillProbe")

/** Dispone gli N figli esattamente sui rettangoli già misurati in [geometry], senza ricalcolare la pista. */
@Composable
private fun FluidGlassTabsPlacedRow(
  geometry: FluidGlassTabsGeometry,
  insetPx: Int,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Layout(modifier = modifier, content = content) { measurables, constraints ->
    val slots = geometry.slots
    val itemH = geometry.itemHeight.coerceAtLeast(1)
    val placeables = measurables.mapIndexed { idx, measurable ->
      val w = slots.getOrNull(idx)?.width?.roundToInt()?.coerceAtLeast(1) ?: 1
      measurable.measure(Constraints.fixed(w, itemH))
    }
    layout(constraints.maxWidth, constraints.maxHeight) {
      placeables.forEachIndexed { idx, placeable ->
        val slot = slots.getOrNull(idx) ?: return@forEachIndexed
        placeable.place(slot.left.roundToInt(), insetPx)
      }
    }
  }
}

// -------------------------------------------------------------------------------------------------
// Geometria e fisica pura (unit-testate su JVM senza Compose)
// -------------------------------------------------------------------------------------------------

/** Rettangolo orizzontale misurato di una scheda nella pista di [FluidGlassTabs], in pixel fisici. */
@Immutable
internal data class FluidGlassTabSlot(
  val left: Float,
  val width: Float,
) {
  val right: Float get() = left + width
  val centerX: Float get() = left + width / 2f
}

/** Contenitore mutabile aggiornato in modo sincrono nel passo di misura di [FluidGlassTabs]. */
@Stable
internal class FluidGlassTabsGeometry {
  var trackWidth: Int = 0
    private set
  var trackHeight: Int = 0
    private set
  var itemHeight: Int = 0
    private set
  var slots: List<FluidGlassTabSlot> = emptyList()
    private set

  fun update(trackWidth: Int, trackHeight: Int, itemHeight: Int, slots: List<FluidGlassTabSlot>) {
    this.trackWidth = trackWidth
    this.trackHeight = trackHeight
    this.itemHeight = itemHeight
    this.slots = slots
  }
}

/**
 * Stato delle molle di [FluidGlassTabs]: anima insieme centro (`centerX`), larghezza (`width`) e apertura della lente
 * (`pressProgress`), con inizializzazione sincrona al fotogramma zero.
 */
@Stable
internal class FluidGlassTabsMotionState(
  private val scope: CoroutineScope,
) {
  private val centerXAnim = Animatable(0f, FluidMotion.PixelThreshold)
  private val widthAnim = Animatable(0f, FluidMotion.PixelThreshold)
  private val pressAnim = Animatable(0f, 0.001f)
  private val velocityAnim = Animatable(0f, 5f)
  private val mutatorMutex = MutatorMutex()

  private var initialized = false
  private var initialCenterX = Float.NaN
  private var initialWidth = Float.NaN
  private var lastSyncedIndex = -1
  private var pressGeneration = 0
  private var isHeld = false
  private var isDragging = false
  private var isTransitioning = false
  private var settleJob: Job? = null
  private var lastDragX = 0f
  private var lastDragTimeMs = 0L

  val centerX: Float get() = if (initialized) centerXAnim.value else initialCenterX
  val width: Float get() = if (initialized) widthAnim.value else initialWidth
  val pressProgress: Float get() = pressAnim.value
  val velocity: Float get() = velocityAnim.value

  val isAnimating: Boolean
    get() = isTransitioning || centerXAnim.isRunning || widthAnim.isRunning || pressAnim.isRunning || velocityAnim.isRunning

  /**
   * Chiamata in modo sincrono nel passo di misura: fissa la posa del fotogramma zero senza attendere una coroutine.
   */
  fun ensureInitialBounds(slots: List<FluidGlassTabSlot>, selectedIndex: Int) {
    val slot = slots.getOrNull(selectedIndex) ?: return
    if (!initialized) {
      initialCenterX = slot.centerX
      initialWidth = slot.width
      lastSyncedIndex = selectedIndex
    }
  }

  /** Riallinea la posa se la geometria della pista è cambiata mentre la pillola è ferma sulla stessa scheda. */
  fun syncLayoutIfIdle(index: Int, slot: FluidGlassTabSlot) {
    if (!initialized) {
      initialCenterX = slot.centerX
      initialWidth = slot.width
      lastSyncedIndex = index
      scope.launch {
        if (!initialized) {
          centerXAnim.snapTo(slot.centerX)
          widthAnim.snapTo(slot.width)
          initialized = true
        }
      }
      return
    }
    if (index == lastSyncedIndex && !isHeld && !isDragging && !isTransitioning && !centerXAnim.isRunning && !widthAnim.isRunning) {
      if (abs(centerXAnim.value - slot.centerX) > 0.5f || abs(widthAnim.value - slot.width) > 0.5f) {
        scope.launch {
          if (index == lastSyncedIndex && !isHeld && !isDragging && !isTransitioning && !centerXAnim.isRunning && !widthAnim.isRunning) {
            centerXAnim.snapTo(slot.centerX)
            widthAnim.snapTo(slot.width)
          }
        }
      }
    }
  }

  private suspend fun ensureAnimatablesInitialized(fallbackSlot: FluidGlassTabSlot) {
    if (!initialized) {
      val cx = if (initialCenterX.isFinite()) initialCenterX else fallbackSlot.centerX
      val w = if (initialWidth.isFinite()) initialWidth else fallbackSlot.width
      centerXAnim.snapTo(cx)
      widthAnim.snapTo(w)
      initialized = true
    }
  }

  fun snapToSlot(index: Int, slot: FluidGlassTabSlot) {
    pressGeneration++
    settleJob?.cancel()
    isHeld = false
    isDragging = false
    isTransitioning = false
    lastSyncedIndex = index
    initialCenterX = slot.centerX
    initialWidth = slot.width
    settleJob = scope.launch {
      mutatorMutex.mutate {
        centerXAnim.snapTo(slot.centerX)
        widthAnim.snapTo(slot.width)
        pressAnim.snapTo(0f)
        velocityAnim.snapTo(0f)
        initialized = true
      }
    }
  }

  fun animateToSlot(index: Int, slot: FluidGlassTabSlot, reducedMotion: Boolean) {
    if (reducedMotion) {
      snapToSlot(index, slot)
      return
    }
    val generation = ++pressGeneration
    settleJob?.cancel()
    lastSyncedIndex = index
    isTransitioning = true
    settleJob = scope.launch {
      try {
        mutatorMutex.mutate {
          ensureAnimatablesInitialized(slot)
          val openJob = launch { pressAnim.animateTo(1f, FluidMotion.GlassTabsPress) }
          val xJob = launch { centerXAnim.animateTo(slot.centerX, FluidMotion.GlassTabsSlide) }
          val wJob = launch { widthAnim.animateTo(slot.width, FluidMotion.GlassTabsSlide) }

          val settleThreshold = max(slot.width * FluidGlassTabsDefaults.TravelSettleFraction, 2f)
          snapshotFlow {
            !fluidGlassTabsIsTraveling(
              currentCenterX = centerXAnim.value,
              targetCenterX = slot.centerX,
              currentWidth = widthAnim.value,
              targetWidth = slot.width,
              targetOptionWidth = slot.width,
              settleThresholdPx = settleThreshold,
            )
          }.filter { it }.first()

          openJob.cancel()
          val closeJob = if (generation == pressGeneration && !isHeld && !isDragging) {
            launch { pressAnim.animateTo(0f, FluidMotion.GlassTabsPress) }
          } else {
            null
          }
          xJob.join()
          wJob.join()
          closeJob?.join()
          if (velocityAnim.value != 0f) {
            velocityAnim.animateTo(0f, FluidMotion.dropVelocity(FluidMotion.DampingChrome, 0.01f))
          }
        }
      } finally {
        if (generation == pressGeneration) {
          isTransitioning = false
        }
      }
    }
  }

  fun beginHold(reducedMotion: Boolean) {
    pressGeneration++
    settleJob?.cancel()
    isTransitioning = false
    isHeld = true
    isDragging = false
    lastDragX = centerX
    lastDragTimeMs = SystemClock.uptimeMillis()
    if (!reducedMotion) {
      scope.launch {
        pressAnim.animateTo(1f, FluidMotion.GlassTabsPress)
      }
    }
  }

  fun dragTo(centerX: Float, width: Float, trackWidth: Float, reducedMotion: Boolean) {
    isDragging = true
    val now = SystemClock.uptimeMillis()
    val dtSec = ((now - lastDragTimeMs).coerceAtLeast(1L)) / 1000f
    val rawVel = if (trackWidth > 0f) ((centerX - lastDragX) / dtSec) / trackWidth else 0f
    val clampedVel = rawVel.coerceIn(-1.8f, 1.8f)
    lastDragX = centerX
    lastDragTimeMs = now

    scope.launch {
      if (!initialized) {
        centerXAnim.snapTo(if (initialCenterX.isFinite()) initialCenterX else centerX)
        widthAnim.snapTo(if (initialWidth.isFinite()) initialWidth else width)
        initialized = true
      }
      if (reducedMotion) {
        centerXAnim.snapTo(centerX)
        widthAnim.snapTo(width)
        velocityAnim.snapTo(0f)
      } else {
        launch { centerXAnim.animateTo(centerX, FluidMotion.GlassTabsDrag) }
        launch { widthAnim.animateTo(width, FluidMotion.GlassTabsDrag) }
        launch { velocityAnim.animateTo(clampedVel, FluidMotion.dropVelocity(FluidMotion.DampingChrome, 0.01f)) }
      }
    }
  }

  fun endHold(index: Int, targetSlot: FluidGlassTabSlot, reducedMotion: Boolean) {
    val generation = ++pressGeneration
    settleJob?.cancel()
    isHeld = false
    isDragging = false
    lastSyncedIndex = index
    if (reducedMotion) {
      snapToSlot(index, targetSlot)
      return
    }
    isTransitioning = true
    settleJob = scope.launch {
      try {
        mutatorMutex.mutate {
          ensureAnimatablesInitialized(targetSlot)
          val xJob = launch { centerXAnim.animateTo(targetSlot.centerX, FluidMotion.GlassTabsSlide) }
          val wJob = launch { widthAnim.animateTo(targetSlot.width, FluidMotion.GlassTabsSlide) }
          val vJob = launch { velocityAnim.animateTo(0f, FluidMotion.dropVelocity(FluidMotion.DampingChrome, 0.01f)) }

          val settleThreshold = max(targetSlot.width * FluidGlassTabsDefaults.TravelSettleFraction, 2f)
          snapshotFlow {
            !fluidGlassTabsIsTraveling(
              currentCenterX = centerXAnim.value,
              targetCenterX = targetSlot.centerX,
              currentWidth = widthAnim.value,
              targetWidth = targetSlot.width,
              targetOptionWidth = targetSlot.width,
              settleThresholdPx = settleThreshold,
            )
          }.filter { it }.first()

          val closeJob = if (generation == pressGeneration && !isHeld && !isDragging) {
            launch { pressAnim.animateTo(0f, FluidMotion.GlassTabsPress) }
          } else {
            null
          }
          xJob.join()
          wJob.join()
          vJob.join()
          closeJob?.join()
        }
      } finally {
        if (generation == pressGeneration) {
          isTransitioning = false
        }
      }
    }
  }
}

/**
 * Calcola larghezza totale della pista e rettangoli fisici `(left, width)` di ciascuna scheda, gestendo sia LTR sia RTL.
 * In LTR la scheda 0 sta a sinistra; in RTL la scheda 0 sta a destra e gli indici crescono verso sinistra.
 */
internal fun fluidGlassTabsLayoutSlots(
  widths: IntArray,
  insetPx: Int,
  spacingPx: Int,
  rtl: Boolean,
): Pair<Int, List<FluidGlassTabSlot>> {
  if (widths.isEmpty()) return 0 to emptyList()
  val contentWidth = widths.sum() + (widths.size - 1) * spacingPx
  val totalWidth = insetPx * 2 + contentWidth
  val slots = ArrayList<FluidGlassTabSlot>(widths.size)
  if (!rtl) {
    var cursor = insetPx.toFloat()
    for (w in widths) {
      val wf = w.toFloat()
      slots += FluidGlassTabSlot(left = cursor, width = wf)
      cursor += wf + spacingPx
    }
  } else {
    var rightCursor = (totalWidth - insetPx).toFloat()
    for (w in widths) {
      val wf = w.toFloat()
      val left = rightCursor - wf
      slots += FluidGlassTabSlot(left = left, width = wf)
      rightCursor = left - spacingPx
    }
  }
  return totalWidth to slots
}

/** Limita [x] fra il centro della scheda più a sinistra e quello della scheda più a destra (LTR o RTL). */
internal fun fluidGlassTabsClampCenterX(x: Float, slots: List<FluidGlassTabSlot>): Float {
  if (slots.isEmpty()) return x
  val first = slots.first().centerX
  val last = slots.last().centerX
  return x.coerceIn(min(first, last), max(first, last))
}

/**
 * Trova l'indice della scheda sotto [x]: se [x] cade dentro una scheda vince quella, altrimenti vince la scheda col
 * centro più vicino. Funziona identicamente in LTR e RTL perché gli [slots] portano coordinate fisiche.
 */
internal fun fluidGlassTabsNearestIndex(x: Float, slots: List<FluidGlassTabSlot>): Int {
  if (slots.isEmpty()) return 0
  for (i in slots.indices) {
    val s = slots[i]
    if (x >= s.left && x <= s.right) return i
  }
  var bestIndex = 0
  var bestDistance = Float.POSITIVE_INFINITY
  for (i in slots.indices) {
    val d = abs(slots[i].centerX - x)
    if (d < bestDistance) {
      bestDistance = d
      bestIndex = i
    }
  }
  return bestIndex
}

/**
 * Interpola in modo continuo la larghezza della lente in funzione della sua posizione fisica [centerX] lungo la pista:
 * fra due schede adiacenti di larghezze diverse la pillola si allarga o si restringe progressivamente sotto il dito.
 */
internal fun fluidGlassTabsInterpolateWidth(centerX: Float, slots: List<FluidGlassTabSlot>): Float {
  if (slots.isEmpty()) return 0f
  if (slots.size == 1) return slots[0].width
  // Ordiniamo per centerX crescente così il calcolo è identico in LTR e RTL.
  val ordered = if (slots.first().centerX <= slots.last().centerX) slots else slots.asReversed()
  if (centerX <= ordered.first().centerX) return ordered.first().width
  if (centerX >= ordered.last().centerX) return ordered.last().width
  for (i in 0 until ordered.lastIndex) {
    val a = ordered[i]
    val b = ordered[i + 1]
    if (centerX >= a.centerX && centerX <= b.centerX) {
      val span = b.centerX - a.centerX
      if (span <= 0.0001f) return b.width
      val t = ((centerX - a.centerX) / span).coerceIn(0f, 1f)
      return a.width + (b.width - a.width) * t
    }
  }
  return ordered.last().width
}

/** Vero se il tocco in [x] cade sulla pillola centrata in [pillCenterX] larga [pillWidth]. */
internal fun fluidGlassTabsTouchOnPill(x: Float, pillCenterX: Float, pillWidth: Float): Boolean {
  if (!pillCenterX.isFinite() || !pillWidth.isFinite() || pillWidth <= 0f) return false
  return abs(x - pillCenterX) <= pillWidth / 2f
}

/** Rettangolo della pillola nella pista, prima del rigonfiamento. */
internal fun fluidGlassTabsPillFrame(
  centerX: Float,
  width: Float,
  trackHeight: Float,
  inset: Float,
): Rect = Rect(
  left = centerX - width / 2f,
  top = inset,
  right = centerX + width / 2f,
  bottom = (trackHeight - inset).coerceAtLeast(inset),
)

/** Fattore di rigonfiamento orizzontale della lente durante il viaggio/pressione (+12%; 1 con movimento ridotto). */
internal fun fluidGlassTabsSwellScaleX(pressProgress: Float, reducedMotion: Boolean): Float {
  if (reducedMotion) return 1f
  val p = pressProgress.coerceIn(-0.15f, 1.25f)
  return 1f + FluidGlassTabsDefaults.TravelSwellX * p
}

/** Fattore di rigonfiamento verticale della lente durante il viaggio/pressione (+30%; 1 con movimento ridotto). */
internal fun fluidGlassTabsSwellScaleY(pressProgress: Float, reducedMotion: Boolean): Float {
  if (reducedMotion) return 1f
  val p = pressProgress.coerceIn(-0.15f, 1.25f)
  return 1f + FluidGlassTabsDefaults.TravelSwellY * p
}

/** Ingrandimento ottico dell'etichetta vista dentro la lente aperta (+6%; 1 con movimento ridotto). */
internal fun fluidGlassTabsLensMagnification(pressProgress: Float, reducedMotion: Boolean): Float {
  if (reducedMotion) return 1f
  val p = pressProgress.coerceIn(0f, 1.15f)
  return 1f + FluidGlassTabsDefaults.LensMagnification * p
}

/** Vero finché centro o larghezza sono ancora distanti dal traguardo oltre la soglia di assestamento. */
internal fun fluidGlassTabsIsTraveling(
  currentCenterX: Float,
  targetCenterX: Float,
  currentWidth: Float,
  targetWidth: Float,
  targetOptionWidth: Float,
  settleThresholdPx: Float = max(targetOptionWidth * FluidGlassTabsDefaults.TravelSettleFraction, 2f),
): Boolean =
  abs(currentCenterX - targetCenterX) > settleThresholdPx || abs(currentWidth - targetWidth) > settleThresholdPx

/** Posizione di scorrimento orizzontale che centra la scheda [slotCenterX] nella finestra [viewportWidth] (LTR e RTL). */
internal fun fluidGlassTabsScrollTarget(
  slotCenterX: Float,
  trackWidth: Float,
  viewportWidth: Float,
  maxScroll: Int,
  rtl: Boolean,
): Int {
  if (maxScroll <= 0 || viewportWidth <= 0f) return 0
  val distanceFromScrollOrigin = if (rtl) trackWidth - slotCenterX else slotCenterX
  return (distanceFromScrollOrigin - viewportWidth / 2f).roundToInt().coerceIn(0, maxScroll)
}
