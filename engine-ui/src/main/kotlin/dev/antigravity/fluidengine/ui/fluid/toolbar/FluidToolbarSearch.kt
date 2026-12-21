package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.foundation.layout.windowInsetsPadding

import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.Build
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAnimation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentAnchor
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentTransition
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarTitleGap
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPaneDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchLabels
import dev.antigravity.fluidengine.ui.fluid.fluidSearchPresetPrompt
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPurpose
import dev.antigravity.fluidengine.ui.fluid.FluidSendKey
import dev.antigravity.fluidengine.ui.fluid.fluidSearchClosesOnSubmit
import dev.antigravity.fluidengine.ui.fluid.fluidTopChromeInset
import dev.antigravity.fluidengine.ui.fluid.viewer.LocalViewerSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.ViewerBoardTopInset
import dev.antigravity.fluidengine.ui.fluid.FluidSendKeyDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassInkContent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidBottomInset
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.SearchClearButton
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidFloatingGlass
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidGlassContentAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidSearchContentAlpha
import dev.antigravity.fluidengine.ui.fluid.fluidSearchWidth
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberGlassInk
import dev.antigravity.fluidengine.ui.fluid.smoothStep
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassQualifiedId
import dev.antigravity.fluidengine.ui.fluid.GlassContentCurves
import dev.antigravity.fluidengine.ui.fluid.GlassContentRole
import dev.antigravity.fluidengine.ui.fluid.GlassContentDefaults
import dev.antigravity.fluidengine.ui.fluid.glassContentBlurRadiusPx
import dev.antigravity.fluidengine.ui.fluid.glassContentSigmaPx
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTrailing
import dev.antigravity.fluidengine.ui.fluid.fluidSearchIcon
import dev.antigravity.fluidengine.ui.fluid.fluidSearchImeAction
import dev.antigravity.fluidengine.ui.fluid.fluidSearchSubmit
import dev.antigravity.fluidengine.ui.fluid.FluidSearchCloseReason
import dev.antigravity.fluidengine.ui.fluid.fluidSearchClose
import dev.antigravity.fluidengine.ui.fluid.fluidSearchCloseKey
import dev.antigravity.fluidengine.ui.fluid.fluidSearchCanSend
import dev.antigravity.fluidengine.ui.fluid.SearchCounter
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowUp
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowDown
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.isFinite
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
import dev.antigravity.fluidengine.ui.fluid.FluidComposerTray
import dev.antigravity.fluidengine.ui.fluid.FluidComposerTrayEdge
import dev.antigravity.fluidengine.ui.fluid.fluidComposerTrayInsetPx
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerState
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSubmitGate
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTrailingKind
import dev.antigravity.fluidengine.ui.fluid.FluidTextFieldVerticalPadding
import dev.antigravity.fluidengine.ui.fluid.fluidSearchFieldExtraPx
import dev.antigravity.fluidengine.ui.fluid.fluidSearchGrows
import dev.antigravity.fluidengine.ui.fluid.fluidSearchSendsText
import dev.antigravity.fluidengine.ui.fluid.fluidSearchSubmittable
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationAvoidance
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.Stop
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTokenCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTokenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTokenRules
import dev.antigravity.fluidengine.ui.fluid.FluidTargetMin
import dev.antigravity.fluidengine.ui.fluid.FluidTargetOutset
import dev.antigravity.fluidengine.ui.fluid.LocalFluidTargetOutset
import dev.antigravity.fluidengine.ui.fluid.SearchTokenSentinelTransformation
import dev.antigravity.fluidengine.ui.fluid.ToolbarSearchTokenFlights
import dev.antigravity.fluidengine.ui.fluid.ToolbarSearchTokenPills
import dev.antigravity.fluidengine.ui.fluid.ToolbarSearchTokenStage
import dev.antigravity.fluidengine.ui.fluid.ToolbarSearchTokenStrip
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSearchFieldTokens
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldTokensFrame
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTokenEditor
import dev.antigravity.fluidengine.ui.fluid.fluidSearchFieldTokenRoomDp
import dev.antigravity.fluidengine.ui.fluid.TokenSentinel
import dev.antigravity.fluidengine.ui.fluid.fluidControlGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidDisjointTargets
import dev.antigravity.fluidengine.ui.fluid.fluidDrawClip
import dev.antigravity.fluidengine.ui.fluid.fluidTargetOutsetOf
import dev.antigravity.fluidengine.ui.fluid.rememberToolbarSearchTokenStage
import dev.antigravity.fluidengine.ui.fluid.tokenDraftValue
import dev.antigravity.fluidengine.ui.fluid.tokenEditorValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.requiredHeight
import dev.antigravity.fluidengine.ui.fluid.LocalFluidIconSize
import kotlin.math.ceil
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

/** Le sedi di Principal appartengono al contenuto. Le altre due sono sul piano della barra. */
internal enum class FluidToolbarSearchSite {
  /** Il primo elemento della lista, sotto il titolo grande: dove le app lo mettono oggi. */
  UnderTitle,

  /** Un solo campo sale dalla posizione nel contenuto e si posa sotto la barra di stato. */
  PinnedPrincipal,

  /** La riga dei tasti in alto. */
  TopBar,

  /** Sopra il contenuto, in basso (la capsula della ricerca di F4B). */
  Bottom,
}

/** Principal conserva il posto nel contenuto quando il ritiro è disabilitato. */
internal fun fluidToolbarSearchSits(spec: FluidSearchSpec, site: FluidToolbarSearchSite): Boolean =
  spec.placement == FluidSearchPlacement.Principal &&
    (site == FluidToolbarSearchSite.UnderTitle || site == FluidToolbarSearchSite.PinnedPrincipal)

internal fun searchBar(placement: FluidSearchPlacement, width: Dp): FluidToolbarBar? = when (placement) {
  FluidSearchPlacement.Automatic -> if (width < FluidPaneDefaults.MediumBreakpoint) FluidToolbarBar.Bottom else FluidToolbarBar.Top
  FluidSearchPlacement.TopBar -> FluidToolbarBar.Top
  FluidSearchPlacement.BottomBar -> FluidToolbarBar.Bottom
  FluidSearchPlacement.Principal -> null
}

internal val LocalToolbarSearch = compositionLocalOf<ToolbarSearch?> { null }
// WWDC25 256, f7320..7330, a 30000/1001 Hz. Curva del centro della lente nella clip a 1×.
internal val ToolbarSearchTiming = tween<Float>(334, easing = CubicBezierEasing(.38f, 0f, .35f, 1f))
internal val ToolbarSearchCurve = FluidGlassAnimation.Custom(ToolbarSearchTiming)

/**
 * Vero mentre il campo che cresce cambia altezza (F6B.7): il piano lo segue senza viaggio, con
 * [FluidGlassAnimation.None] (la scheda del piano flottante, «Un pannello che cresce»; il rischio «Il composer che
 * cresce nel piano»). Lo dà la sovrapposizione della ricerca attorno alla sua barra.
 */
internal val LocalToolbarSearchFollows = compositionLocalOf { false }

/**
 * Come il piano della ricerca anima i suoi cambi: la curva da 334 ms del campo (F4B.2), oppure nessun viaggio mentre il
 * campo cresce ([LocalToolbarSearchFollows], F6B.7). Letto dove si compone il contenitore della barra.
 */
internal val ToolbarSearchAnimation: FluidGlassAnimation
  @Composable @ReadOnlyComposable get() = if (LocalToolbarSearchFollows.current) FluidGlassAnimation.None else ToolbarSearchCurve
// Salute (WWDC25 256): il gruppo perde il fuoco al primo movimento e il nuovo segno entra a gruppo raccolto.
internal const val ToolbarSearchInkMillis = 250

internal fun toolbarSearchInkAlpha(progress: Float, overflow: Boolean): Float {
  val millis = progress * ToolbarSearchInkMillis
  return if (overflow) smoothStep(((millis - 167f) / (ToolbarSearchInkMillis - 167f)).coerceIn(0f, 1f))
  else 1f - smoothStep((millis / 117f).coerceIn(0f, 1f))
}

internal fun toolbarSearchInkBlur(progress: Float, overflow: Boolean): Float {
  val millis = progress * ToolbarSearchInkMillis
  if (overflow) return 1f - toolbarSearchInkAlpha(progress, true)
  val remaining = 1f - (millis / 67f).coerceIn(0f, 1f)
  return 1f - remaining * remaining
}

/** Invertendo la ricerca i due strati ripercorrono lo stesso orologio a partire dal fotogramma visibile. */
@Composable
internal fun rememberToolbarSearchInk(active: Boolean): State<Float> {
  val target = if (active) 1f else 0f
  val phase = remember { Animatable(target) }
  val scale = LocalFluidMotionPolicy.current.specScale
  LaunchedEffect(active, scale) {
    val remaining = kotlin.math.abs(target - phase.value)
    phase.animateTo(target, tween((ToolbarSearchInkMillis * remaining * scale).roundToInt(), easing = LinearEasing))
  }
  return phase.asState()
}

internal val LocalPrincipalSearchActive = compositionLocalOf { false }

// P-90: l'host porta con sé il contesto della pagina. Un campo fuori da FluidScreen non ha un limite.
internal val LocalBottomSearchWidth = compositionLocalOf { Dp.Infinity }

/**
 * F8.52 · Le parole della ricerca della barra: quelle di `FluidLabels.search`. Di serie (F8.53) nella lingua del telefono:
 * «Close search» e «Clear» su un telefono che non è in italiano (M-73 di Pampa Mail).
 */
private val SearchLabels: FluidSearchLabels
  @Composable @ReadOnlyComposable get() = LocalFluidLabels.current.search
private val SearchOnly = buildFluidToolbar(null) {}

/** Il proprietario vive nella pagina anche quando l'editor viene disegnato dalla barra dell'host. */
@Composable
internal fun rememberOwnedSearch(spec: FluidSearchSpec?): FluidSearchSpec? {
  if (spec == null) return null
  var localActive by rememberSaveable { mutableStateOf(spec.active) }
  if (spec.onActiveChange != null) return spec
  val active = localActive
  // La copia conserva la sorgente della bozza, senza iscrivere la schermata al testo.
  return Snapshot.withoutReadObservation { spec.copy(active = active, onActiveChange = { localActive = it }) }
}

/** Testo, selezione e composizione IME hanno lo stesso proprietario anche nella barra di un altro sottalbero. */
@Composable
internal fun rememberToolbarSearch(spec: FluidSearchSpec?, width: Dp, declared: Boolean, titleWidthDp: Float = 0f): ToolbarSearch? {
  if (spec == null) return null
  val bar = searchBar(spec.placement, width) ?: return null
  val editor = rememberSaveable(stateSaver = TextFieldValue.Saver) {
    val initial = Snapshot.withoutReadObservation { spec.query }
    mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
  }
  // Il campo che cresce (F6B.7) vive con la schermata, non con la sovrapposizione che lo disegna: la lista lo legge per
  // lasciargli il posto in fondo (F6B.13), anche quando il campo lo disegna l'host delle pagine.
  val growth = remember { ToolbarSearchGrowth() }
  SyncToolbarEditor(editor, spec)
  return ToolbarSearch(spec, bar, declared, editor, growth, titleWidthDp)
}

// P-89: un ambito di ricomposizione proprio. L'eco normale lascia intatti selezione e composizione IME.
// Anche la cancellazione da fuori (invio) e un testo trasformato dall'app arrivano al campo nell'host.
@Composable
private fun SyncToolbarEditor(editor: MutableState<TextFieldValue>, spec: FluidSearchSpec) {
  val query = spec.query
  if (editor.value.text != query) SideEffect {
    editor.value = TextFieldValue(query, editor.value.selection)
  }
}

internal data class ToolbarSearch(
  val spec: FluidSearchSpec,
  val bar: FluidToolbarBar,
  val hasDeclaration: Boolean,
  val editor: MutableState<TextFieldValue> = mutableStateOf(TextFieldValue(spec.query)),
  /** Quanto il vetro del campo supera la sua riga (F6B.7); la lista lo legge per il suo margine in fondo (F6B.13). */
  val growth: ToolbarSearchGrowth = ToolbarSearchGrowth(),
  /**
   * F8.107 (M-110 di Pampa Mail) · Quanto è largo, intero, il titolo agganciato della barra in alto (dp; 0 senza titolo
   * nella barra o senza barra dichiarata). Il campo a riposo della barra in alto gli lascia il posto: vedi [layout].
   */
  val titleWidthDp: Float = 0f,
  /**
   * R38 · CV-04 · Se il titolo agganciato è, adesso, nella barra (il titolo grande è passato nella barra, o non c'è un titolo
   * grande). Col titolo grande in vista il campo a riposo prende il suo posto fino a 200 dp: vedi [toolbarSearchFieldFloor]. Di
   * serie [TitleAlwaysDocked]: chi non lo sa dire (il visore) tiene il posto sempre, come in F8.107.
   */
  val titleDocked: State<Boolean> = TitleAlwaysDocked,
) {
  val atBottom get() = bar == FluidToolbarBar.Bottom
  val takesTop get() = !atBottom && spec.active
  val occupiesBottom get() = atBottom || takesTop && spec.expansion == FluidSearchExpansion.AboveKeyboard

  fun owns(row: FluidToolbarBar) = (row == FluidToolbarBar.Bottom) == atBottom

  fun layout(model: FluidToolbarModel, width: Float, metrics: FluidToolbarMetrics): ToolbarSearchPose {
    val active = spec.active
    if (!active && !spec.showsAtRest) {
      // «Trova» a riposo (F6B.6): nessun campo e nessun posto tenuto, la riga è quella della pagina.
      val margin = metrics.edgeMarginDp.coerceAtMost((width - FluidMetrics.GlassButtonLens.value).coerceAtLeast(0f) / 2)
      return ToolbarSearchPose(resolveFluidToolbar(model, width, false, metrics, bar),
        (width - margin - FluidMetrics.GlassButtonLens.value).coerceAtLeast(0f), FluidMetrics.GlassButtonLens.value,
        compact = true, hidden = true)
    }
    if (active && !atBottom && spec.expansion != FluidSearchExpansion.AboveKeyboard) {
      // Il campo che resta in cima inghiotte la riga (F6B.6, scelta di Alessio dell'11 novembre, caso (a) di F4B): i
      // comandi si sfocano e rientrano nel campo, e tornano alla chiusura con il viaggio inverso. Niente «Altro» accanto:
      // i vetri dei vicini confluiscono in quello del campo, che prende tutta la riga. Il campo che scende sopra la
      // tastiera (caso (b)) porta con sé i comandi in «Altro», come in basso (F4B.2).
      val lens = FluidMetrics.GlassButtonLens.value
      val margin = metrics.edgeMarginDp.coerceAtMost((width - lens).coerceAtLeast(0f) / 2)
      return ToolbarSearchPose(fluidToolbarSwallowed(model, width, metrics, bar), margin, (width - 2 * margin).coerceAtLeast(0f), false)
    }
    val neighbours = resolveFluidToolbar(model, width, active, metrics, bar)
    val count = neighbours.elements.count { it.item.id != FluidToolbarOverflowId && !it.item.overflow }
    val restsAsLens = !active && when (spec.behavior) {
      FluidSearchBehavior.CollapseToButton -> true
      FluidSearchBehavior.AlwaysVisible -> false
      FluidSearchBehavior.Automatic -> count > 2
    }
    val lens = FluidMetrics.GlassButtonLens.value
    val margin = metrics.edgeMarginDp.coerceAtMost((width - lens).coerceAtLeast(0f) / 2)
    val inside = (width - 2 * margin).coerceAtLeast(0f)
    val hasCommand = spec.composer?.beforeTrailing != null && !restsAsLens
    val spare = (margin - ToolbarSearchTrailingInset.value).coerceAtLeast(0f)
    // Senza un comando iniziale si può sacrificare la lente decorativa. Quando non basta
    // neppure il margine, riserviamo il campo prima dei vicini, che si raccolgono in Altro.
    val minimum = if (spec.composer?.leading == null) ComposerCompactWidth else ComposerInlineWidth
    val crowd = hasCommand && atBottom && count > 1 &&
      width - neighbours.requiredWidthDp - metrics.groupSpacingDp + spare < minimum.value
    val others = if (active || crowd) FluidToolbarModel(model.items.map { it.copy(overflow = true) }) else model
    val preferred = resolveFluidToolbar(others, width, active, metrics, bar)
    val hasOthers = preferred.groups.isNotEmpty()
    val gap = if (hasOthers) metrics.groupSpacingDp else 0f
    val room = if (hasOthers) (preferred.requiredWidthDp - 2 * metrics.edgeMarginDp).coerceAtLeast(metrics.buttonWidthDp) else 0f
    // F8.107 (M-110 di Pampa Mail, scelta D-91 di Alessio): nella barra in alto il titolo agganciato ha la precedenza. Il
    // campo a riposo prende lo spazio che il titolo intero (col suo respiro ai due lati) lascia, ma non meno di
    // [ToolbarSearchTitledFieldMin]: sotto quella misura il campo si ferma e si tronca il titolo (il campo sempre visibile
    // non diventa la lente, D-82 di Mail). Vale anche col titolo grande in vista: la riga non cambia mentre si scorre, e
    // l'ancora del titolo agganciato resta ferma durante il morph.
    val free = inside - room - gap
    // R38 · P-56: un campo di ricerca chiuso che ha una parola dentro resta un campo quando è il motore a farne una lente
    // (`Automatic` con troppi tasti accanto): la parola è la ricerca in corso, e nella lente non si vedrebbe. Se la riga
    // libera non ha nemmeno [ToolbarSearchTitledFieldMin], resta la lente, com'era. `CollapseToButton` è una scelta
    // dell'app («la ricerca minimizzata, sempre un tasto a riposo») e resta la lente anche con una parola dentro.
    val holdsWord = restsAsLens && spec.behavior == FluidSearchBehavior.Automatic && spec.purpose == FluidSearchPurpose.Search &&
      spec.query.isNotEmpty() && spec.showsAtRest && !fluidSearchGrows(spec) && free >= ToolbarSearchTitledFieldMin.value
    val compact = restsAsLens && !holdsWord
    // R38 · CV-04 (D1 a): il campo non scende mai sotto un pavimento, e il pavimento dipende dal titolo. Agganciato (o senza il
    // segnale del titolo) è quello di F8.107, [ToolbarSearchTitledFieldMin]: il titolo ha la precedenza e il campo si ferma a 120.
    // Col titolo grande ancora in vista il titolo agganciato non c'è, e il campo prende il suo posto fino a
    // [ToolbarSearchNarrowFieldMin] (200 dp): non resta il buco che sembrava un tasto mancante, e quando il titolo si aggancia il
    // campo si accorcia fino a lasciargli il posto. **Continuo in `free`**: sopra i 200 dp D-91 resta com'è, sotto il campo
    // cresce senza salti (un segno del sync che nasce o se ne va non lo fa saltare). Vedi [toolbarSearchFieldFloor].
    val titleRoom = if (titleWidthDp > 0f && hasDeclaration && !active && !atBottom && !compact) {
      titleWidthDp + 2 * FluidTopBarTitleGap.value
    } else 0f
    val floor = when {
      hasCommand -> minimum.value
      titleRoom > 0f -> toolbarSearchFieldFloor(titleDocked.value)
      else -> ToolbarSearchTitledFieldMin.value
    }
    val ideal = if (compact) lens else (free - titleRoom)
      .coerceAtLeast(minOf(floor, free)).coerceAtLeast(lens)
    val cap = when {
      active || atBottom -> inside
      !hasDeclaration -> FluidSearchFieldDefaults.ExpandedFallbackWidth.value / 2
      else -> FluidSearchFieldDefaults.ExpandedFallbackWidth.value
    }
    val fieldWidth = ideal.coerceAtMost(cap).coerceAtMost((inside - if (hasOthers) metrics.buttonWidthDp + gap else 0f).coerceAtLeast(0f))
    val reserved = fieldWidth + gap
    val row = resolveFluidToolbar(others, (width - reserved).coerceAtLeast(0f), active, metrics, bar)
    // Se bastano pochi dp, riprendili dal margine iniziale. Il bordo di fine riga
    // (e con lui il centro di Invia) resta fermo. Anche Altro conserva i suoi 48 dp.
    val reclaim = when {
      !hasCommand -> 0f
      fieldWidth + spare >= ComposerInlineWidth.value -> (ComposerInlineWidth.value - fieldWidth).coerceAtLeast(0f)
      else -> (ComposerCompactWidth.value - fieldWidth).coerceIn(0f, spare)
    }
    // Quando Altro sostituisce un gruppo, teniamolo dalla stessa parte anche al
    // cambio di fuoco. Se lo spazio liberato metterebbe il vecchio centro di Invia
    // dentro l'accessorio (il cui centro è a 48 dp), spostiamo Altro all'inizio.
    val gain = neighbours.requiredWidthDp - preferred.requiredWidthDp
    val trailing = if (crowd) abs(gain - FluidTargetMin.value) > FluidTargetMin.value / 2 else !active
    val after = row.groups.filter { group ->
      group.items.any { it.placement == FluidToolbarPlacement.PinnedTrailing } ||
        atBottom && !compact && trailing && group.side == FluidToolbarSide.Trailing
    }
    val afterIds = after.mapTo(mutableSetOf()) { it.id }
    val shifted = if (afterIds.isEmpty() && reclaim == 0f) row else row.copy(
      groups = row.groups.map { group ->
        when {
          group.id in afterIds -> group.copy(leftDp = group.leftDp + reserved)
          reclaim > 0f -> group.copy(leftDp = group.leftDp - reclaim)
          else -> group
        }
      },
      elements = row.elements.map { item ->
        when {
          item.groupId in afterIds -> item.copy(leftDp = item.leftDp + reserved)
          reclaim > 0f && !item.inOverflow -> item.copy(leftDp = item.leftDp - reclaim)
          else -> item
        }
      },
    )
    val x = after.minOfOrNull { it.leftDp } ?: (width - margin - fieldWidth)
    return ToolbarSearchPose(shifted.copy(widthDp = width), x - reclaim, fieldWidth + reclaim, compact)
  }
}

/**
 * La riga in alto con il campo attivo che la inghiotte (F6B.6): tutti i comandi sono nel trabocco del modello, ma nessun
 * gruppo resta, nemmeno «Altro». Il piano fa confluire i loro vetri in quello del campo, che copre i loro posti
 * ([GlassPlaneChange.MergeIntoNeighbour][dev.antigravity.fluidengine.ui.glass.field.GlassPlaneChange]); la memoria della
 * barra ne sfoca le icone sull'orologio della ricerca ([toolbarSearchInkAlpha]) e alla chiusura le fa rinascere dal campo.
 */
internal fun fluidToolbarSwallowed(
  model: FluidToolbarModel, width: Float, metrics: FluidToolbarMetrics, bar: FluidToolbarBar,
): FluidToolbarResolved {
  val all = resolveFluidToolbar(FluidToolbarModel(model.items.map { it.copy(overflow = true) }), width, true, metrics, bar)
  return all.copy(groups = emptyList(), elements = all.elements.filter { it.inOverflow }, requiredWidthDp = 0f, fits = true)
}

/**
 * F8.107 · La misura sotto cui il campo a riposo della barra in alto non si stringe più per lasciare il posto al titolo
 * agganciato: la lente e «Cerca…». Sotto, è il titolo a troncarsi.
 */
internal val ToolbarSearchTitledFieldMin: Dp = 120.dp

/**
 * R38 · CV-04 (ClasseViva, la ricerca nella barra) · Il pavimento del campo a riposo della barra in alto **col titolo grande
 * ancora in vista** (il titolo agganciato non c'è): 200 dp. Il campo prende il posto del titolo fino a questa misura, invece
 * di restare fermo ai 120 dp di D-91 con un buco accanto (a ~360 dp sembrava un tasto mancante). Scelta di Alessio (D1 a:
 * «sotto i 200 dp non si riserva il posto del titolo»), **da ritoccare sul Tab S9**. Sopra i 200 dp il campo è quello di
 * D-91; la formula è continua in `free` (vedi [toolbarSearchFieldFloor]).
 */
internal val ToolbarSearchNarrowFieldMin: Dp = 200.dp

/**
 * R38 · CV-04 · Il pavimento del campo, in dp, per [docked] (il titolo agganciato è nella barra): [ToolbarSearchTitledFieldMin]
 * (120, F8.107) se lo è, [ToolbarSearchNarrowFieldMin] (200) se no. Il campo vale `max(free − posto del titolo, min(pavimento,
 * free))`: crescente in `free` e continuo, quindi senza salti quando cambia la riga libera (il segno del sync, la colonna che
 * si muove). Pura.
 */
internal fun toolbarSearchFieldFloor(docked: Boolean): Float =
  if (docked) ToolbarSearchTitledFieldMin.value else ToolbarSearchNarrowFieldMin.value

/** R38 · CV-04 · Il titolo agganciato c'è sempre: il valore di chi non sa dirlo, che tiene il posto come in F8.107. */
internal object TitleAlwaysDocked : State<Boolean> {
  override val value: Boolean get() = true
}

/** [hidden]: il campo non c'è (F6B.6, un campo che a riposo non si mostra). */
internal data class ToolbarSearchPose(
  val neighbours: FluidToolbarResolved, val left: Float, val width: Float, val compact: Boolean,
  val hidden: Boolean = false,
) {
  fun extent(density: Float): FluidToolbarExtent {
    val rest = fluidToolbarExtent(neighbours, density)
    if (hidden) return rest
    return rest.copy(endPx = maxOf(rest.endPx, ((neighbours.widthDp - left) * density).roundToInt()))
  }
}

/**
 * Se la ricerca attiva [spec] tocca i fissati di una barra che non è la sua (piano F4B.2: a ricerca attiva i fissati in
 * fondo alla barra in alto passano nel trabocco): sì per un campo che sta in una barra o sotto il titolo; no per un campo
 * che a riposo non c'è («trova», F6B.6), che lascia la barra in alto com'è. Null senza ricerca.
 */
internal fun fluidToolbarSearchTouchesBar(spec: FluidSearchSpec?): Boolean? = spec?.let { it.active && it.showsAtRest }

/** Lo slot libero conserva i propri tasti e lascia al campo il bordo di fine riga. */
internal fun fluidSearchLegacyActions(
  search: ToolbarSearch?, declaration: FluidToolbarDeclaration?, actions: @Composable RowScope.() -> Unit,
): @Composable RowScope.() -> Unit {
  if (search == null || search.atBottom || declaration != null) return actions
  return {
    if (!search.spec.active) {
      actions()
      val width = if (search.spec.behavior == FluidSearchBehavior.CollapseToButton) FluidMetrics.GlassButtonLens
        else FluidSearchFieldDefaults.ExpandedFallbackWidth / 2
      Spacer(Modifier.width(width + FluidMetrics.GroupSpacing))
    } else Spacer(Modifier.fillMaxWidth())
  }
}

/** Spazio residuo dopo gli inset della finestra, anche se l'IME arriva a viaggio già iniziato. */
internal fun toolbarSearchOffset(availablePx: Int, rowPx: Int, fraction: Float): Int =
  ((availablePx - rowPx).coerceAtLeast(0) * fraction.coerceIn(0f, 1f)).roundToInt()

/**
 * R39-AC · Quanto puo' essere alto il vetro del campo che cresce, in px. Pura. Di serie lo spazio fra il velo in alto e la
 * tastiera ([underVeilPx], P-92). Quando li' non ci sta nemmeno una riga di scrittura ([rowPx], la riga del campo col testo
 * alla sua scala, piu' la fila dei comandi ripiegati se e' aperta) **vince la riga**: il campo la tiene intera e sale sopra il velo, come nella R38 (scelta di Alessio del 16
 * dicembre 2026). Mai oltre [windowPx], la finestra sopra la tastiera: il campo non dichiara limiti fuori dallo schermo.
 */
internal fun toolbarSearchFieldRoom(underVeilPx: Int, rowPx: Int, windowPx: Int): Int =
  maxOf(underVeilPx, minOf(rowPx, windowPx)).coerceAtLeast(0)

/**
 * R39-AC · La riga del campo in basso quando sopra la tastiera resta meno della sua altezza (schermo diviso, tastiera alta):
 * tiene la sua misura [row] e sta appoggiata alla tastiera, salendo fino a [above] px oltre il bordo alto dello spazio.
 * Schiacciata o posata dall'alto finiva dietro la tastiera.
 */
private fun Modifier.toolbarSearchTightRow(row: Dp, above: Int): Modifier = layout { measurable, constraints ->
  val rowPx = row.roundToPx()
  val placeable = measurable.measure(constraints.copy(minHeight = rowPx, maxHeight = rowPx))
  val room = constraints.maxHeight
  layout(placeable.width, room) { placeable.place(0, maxOf(room - rowPx, -above)) }
}

/** Altezza utilizzabile in coordinate fisiche, inclusi host già ridimensionati o spostati da Android. */
internal fun searchImeHeight(hostHeight: Int, hostTop: Int, imeTop: Int, gap: Int): Int =
  (imeTop - hostTop - gap).coerceIn(0, hostHeight)

/**
 * Lo spazio fra la **riga** del campo e la tastiera: 4 dp (F4B.2). Da quando il campo aperto è alto 52 dp (F6B.15) il suo
 * vetro sborda dalla riga da 48, quindi a vista fra il vetro e la tastiera ne restano 2.
 */
internal val ToolbarSearchImeGap = 4.dp

/**
 * Lo spazio fra il **vetro** di un campo dei messaggi e la tastiera: 8 dp, come il campo di «Chiedi ad Aria»
 * (`FluidAskAriaDefaults.KeyboardGap` di engine-ai-ui). **Scelta di Alessio del 30 novembre 2026** (F9.16c): chi passa da
 * un'app a PampAI vede la stessa misura. Prima il vetro stava a 2 dp (la riga a 4).
 */
internal val ToolbarMessageImeGap = 8.dp

/**
 * Lo spazio fra la riga del campo di [spec], alta [rowHeight], e la tastiera. Un campo dei messaggi è un campo in cui si
 * scrive e che dopo l'invio **resta aperto**: `FluidSearchSpec.message`, `FluidSearchSpec.assistant` e il composer di
 * PampAI che ci sta sopra (`fluidAssistantField`). Il suo **vetro** sta a [ToolbarMessageImeGap] dalla tastiera: il campo
 * aperto è alto 52 dp e sborda dalla riga, metà sopra e metà sotto, quindi la riga sta più su di quella metà (con la riga
 * da 48 della barra in basso: 10 dp). La ricerca, «trova» e la nota, che partono dalla barra e si chiudono, restano
 * com'erano: la riga a [ToolbarSearchImeGap]. Pura.
 */
internal fun toolbarSearchImeGap(spec: FluidSearchSpec, rowHeight: Dp): Dp =
  if (spec.purpose == FluidSearchPurpose.Input && !fluidSearchClosesOnSubmit(spec)) {
    ToolbarMessageImeGap + ((FluidSearchFieldDefaults.BarFieldHeight - rowHeight) / 2).coerceAtLeast(0.dp)
  } else ToolbarSearchImeGap

/** Il sistema può traslare la vista per mostrare il cursore anche in una finestra edge-to-edge. */
@Composable
private fun Modifier.searchImeViewport(imeGap: Dp): Modifier {
  val view = LocalView.current
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val showing = ime.getBottom(density) > 0
  var topInRoot by remember { mutableIntStateOf(0) }
  var maxHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
  // In multifinestra le metriche cambiano anche senza ruotare lo schermo.
  val windowSize = LocalWindowInfo.current.containerSize
  if (showing) DisposableEffect(view, ime, density, windowSize, topInRoot, imeGap) {
    val location = IntArray(2)
    val frame = Rect()
    val windowBottom = if (Build.VERSION.SDK_INT >= 30) {
      view.context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds?.bottom
    } else null
    val gap = with(density) { imeGap.roundToPx() }
    fun update() {
      view.getLocationOnScreen(location)
      val keyboardTop = if (windowBottom != null) windowBottom - ime.getBottom(density)
        else { view.getWindowVisibleDisplayFrame(frame); frame.bottom }
      if (keyboardTop > 0) maxHeight = searchImeHeight(Int.MAX_VALUE, location[1] + topInRoot, keyboardTop, gap)
    }
    update()
    val observer = view.viewTreeObserver
    val listener = ViewTreeObserver.OnPreDrawListener { update(); true }
    observer.addOnPreDrawListener(listener)
    onDispose { if (observer.isAlive) observer.removeOnPreDrawListener(listener) }
  }
  return onGloballyPositioned { topInRoot = it.positionInRoot().y.roundToInt() }.layout { child, constraints ->
    val height = if (showing) minOf(constraints.maxHeight, maxHeight) else constraints.maxHeight
    val placeable = child.measure(constraints.copy(minHeight = minOf(constraints.minHeight, height), maxHeight = height))
    layout(placeable.width, constraints.constrainHeight(placeable.height)) { placeable.placeRelative(0, 0) }
  }
}

/**
 * Lo spazio sopra la riga del campo in alto (F8.62, E-47 di Pampa Archive): **lo stesso della riga dei tasti** della
 * barra che il campo prende ([fluidTopChromeInset], cioè la barra di stato e la fascia della tab bar in alto; nel visore
 * almeno [ViewerBoardTopInset], come la sua barra). Quando la ricerca sta nella barra in alto, i tasti (l'indietro, «•••»)
 * e il campo li disegna questa riga, non la barra: se stesse altrove, i tasti salterebbero.
 *
 * Prima era `statusBarsPadding()`, che conta la barra di stato **non ancora consumata**: `FluidAdaptiveNavigation` la
 * consuma per la sua colonna e poi rimette la pagina a finestra intera, e lì dentro valeva zero. Col rail del tablet (e
 * con la pillola del telefono, per un campo in alto) la freccia, «•••» e «Cerca in …» finivano sotto l'ora; nella tab bar
 * in alto finivano sopra la capsula.
 */
@Composable
internal fun toolbarSearchTopInset(declaration: FluidToolbarDeclaration?): Dp {
  val viewerMinimum = if (declaration?.viewerLayout == true && LocalViewerSheet.current == null) ViewerBoardTopInset else 0.dp
  return maxOf(fluidTopChromeInset(), viewerMinimum)
}

/**
 * La finestra IME guida solo la quota. Il piano conserva la propria cattura e l'editor il proprio focus.
 *
 * Con [hidden] (F8.103b) il campo resta composto per la sua scheda, che non è in vista: misurato e non posato, quindi non
 * si disegna e non prende tocchi, e fuori da TalkBack ([toolbarSearchHidden]); non tiene la finestra.
 *
 * Con [outgoing] (F8.128) il campo è della pagina che esce dalla barra dell'host: si disegna con l'opacità che dice [outgoing]
 * (il tempo della barra) e si posa solo finché si vede; non prende tocchi (la sua riga li ferma, come i tasti della pagina
 * che esce), TalkBack non lo legge e non tiene la finestra.
 */
@Composable
internal fun FluidToolbarSearchOverlay(
  search: ToolbarSearch, declaration: FluidToolbarDeclaration?, backdrop: GlassBackdropState,
  minimize: FluidToolbarMinimizeProgress?, hidden: Boolean = false, outgoing: (() -> Float)? = null,
) {
  val active = search.spec.active
  // F6B.15: con un campo nella barra la finestra non si sposta mai sopra la barra in alto (niente `adjustPan`). Un campo
  // nascosto non la tiene: la pagina in vista non ha un campo nella barra. Nemmeno quello della pagina che esce (F8.128).
  if (!hidden && outgoing == null) FluidFieldKeepsWindow()
  val bottom = search.occupiesBottom
  val keyboardDock = LocalFluidKeyboardDock.current?.takeIf { it.visible && bottom }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val position = animateFloatAsState(if (bottom) 1f else 0f,
    if (reduced) snap() else FluidMotion.standard(), label = "search keyboard position")
  val metrics = toolbarSearchMetrics(search)
  val rowHeight = metrics.buttonWidthDp.dp
  // F6B.15: il campo in basso sta nella riga della barra in basso, alla stessa distanza dal bordo dello schermo.
  val bottomPadding = fluidBottomBarLift()
  val reserved = PaddingValues(bottom = bottomPadding)
  // Il campo che cresce (F6B.7): quanto il suo vetro supera la riga (della schermata, F6B.13), e dove sta il vetro per
  // l'alone.
  val growth = search.growth
  val frame = remember { ToolbarSearchFieldFrame() }
  // I gettoni (F6B.8b): il palco del viaggio fra la fila e il campo. I viaggi partono qui, prima di comporre il campo e la
  // fila, così la pillola che sparisce dalla fila e il suo disegno in volo nascono nello stesso fotogramma.
  val tokens = rememberToolbarSearchTokenStage()
  val tokenHeightPx = with(LocalDensity.current) { FluidSearchTokenDefaults.Height.toPx() }
  tokens.sync(search.spec.tokens, search.spec.filters, animate = active && !reduced && !fluidSearchGrows(search.spec), tokenHeightPx)
  CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidCanvasBackdrop provides null,
    LocalFluidGlassQuality provides null) {
    val viewport = if (keyboardDock == null) Modifier.padding(reserved).searchImeViewport(toolbarSearchImeGap(search.spec, rowHeight))
      else Modifier.windowInsetsPadding(keyboardDock.insets).padding(bottom = FluidKeyboardSearchClearance)
    // F8.62 (E-47 di Pampa Archive): la riga del campo comincia dove comincia la riga dei tasti della barra, non dove
    // finisce la barra di stato ancora da consumare. Vedi [toolbarSearchTopInset].
    val topInset = toolbarSearchTopInset(declaration)
    val limit = LocalBottomSearchWidth.current
    // Il piano tiene già un margine per lato. Solo il vetro e i suoi eventuali vicini stanno nella colonna.
    val column = if (bottom && limit.isFinite) Modifier.wrapContentWidth()
      .widthIn(max = limit.coerceAtLeast(0.dp) + metrics.edgeMarginDp.dp * 2).fillMaxSize() else Modifier
    BoxWithConstraints(Modifier.toolbarSearchHidden(hidden).toolbarSearchLeaving(outgoing).fillMaxSize()
      .padding(top = topInset)
      .navigationBarsPadding().then(viewport).then(column)
      .onPlaced { tokens.root = it }) {
      val available = constraints.maxHeight
      val page = declaration ?: SearchOnly
      val model = fluidToolbarModelOf(page, null)
      val pose = remember(model, maxWidth, search.bar, search.hasDeclaration, active, search.spec.behavior, search.spec.showsAtRest,
        search.titleWidthDp, search.titleDocked.value, search.spec.query.isNotEmpty(), search.spec.composer?.beforeTrailing != null,
        search.spec.composer?.leading != null) {
        search.layout(model, maxWidth.value, metrics)
      }
      // F8.87: la larghezza della riga, per il campo che la segue senza viaggio (letta qui, nello scope che la conosce).
      val barWidthDp = maxWidth.value
      // La crescita (F6B.7): il bersaglio è il contenuto naturale del campo meno la sua riga. Una riga in più mentre si
      // scrive è un cambio del contenitore che il piano segue senza viaggio; aprire e chiudere viaggiano come sempre.
      val grows = fluidSearchGrows(search.spec)
      // P-92: il viewport ha già tolto la tastiera (anche se consumata dal genitore), la distanza e la fascia
      // sopra i tasti. In basso resta da togliere la riga dei tasti e la coda effettiva del velo. Se cosi' non resta
      // nemmeno una riga, la riga vince sul velo (R39-AC, [toolbarSearchFieldRoom]).
      val excluded = if (grows && bottom) with(LocalDensity.current) {
        (FluidScreenDefaults.topOverlayInset() - topInset).roundToPx()
      } else 0
      val topInsetPx = with(LocalDensity.current) { topInset.roundToPx() }
      val fieldRoom = toolbarSearchFieldRoom(
        underVeilPx = available - excluded.coerceAtLeast(0),
        // Aperti, i comandi ripiegati sono una riga in piu' da tenere intera, come quella del testo.
        rowPx = if (grows) with(LocalDensity.current) {
          toolbarSearchOneRow(FluidSearchFieldDefaults.BarFieldHeight).roundToPx() +
            if (growth.commandsOpen) toolbarSearchTextLine(FluidSearchFieldDefaults.BarFieldHeight).row.roundToPx() else 0
        } else 0,
        windowPx = available + topInsetPx,
      )
      val tight = grows && bottom && available < with(LocalDensity.current) { rowHeight.roundToPx() }
      val target = if (grows && !pose.hidden) fluidSearchFieldExtraPx(growth.contentPx, growth.rowPx, pose.compact).toFloat() else 0f
      val posed = ToolbarSearchGrowthKey(pose.compact, pose.hidden, active, pose.left, pose.width)
      val poseChanged = growth.posed != null && growth.posed != posed
      val move = toolbarSearchGrowthMove(growth.extra.targetValue, target, poseChanged, settled = growth.measures > 1)
      SideEffect { growth.posed = posed }
      val follows = move == ToolbarSearchGrowthMove.Follow || growth.following && !poseChanged
      LaunchedEffect(growth, target, posed) {
        when (move) {
          ToolbarSearchGrowthMove.Stay -> Unit
          ToolbarSearchGrowthMove.Jump -> growth.extra.snapTo(target)
          ToolbarSearchGrowthMove.Follow -> growth.follow {
            if (reduced) growth.extra.snapTo(target) else growth.extra.animateTo(target, ToolbarSearchGrowthSpring)
          }
        }
      }
      // Il contenuto che esce (F6B.6): «trova» che se ne va, o il campo aperto che torna lente. Esce sfocato dal fantasma.
      val leaving = remember { ToolbarSearchLeaving() }
      leaving.track(pose, search.spec, animate = !reduced, extraPx = growth.extra.targetValue)
      val halo = search.spec.composer?.halo?.takeUnless { pose.hidden }
      // L'alone sa se il campo è aperto (F6B.7): si anima solo allora.
      search.spec.composer?.halo?.let { aura -> SideEffect { aura.fieldActiveChanged(active) } }
      // F8.106 · Il campo in basso si fa conoscere dall'avviso in basso, che gli si posa sopra (anche sopra la tastiera).
      val noticeAvoids = if (bottom && !hidden) Modifier.fluidNotificationAvoidance() else Modifier
      val rowPlace = if (tight) Modifier.toolbarSearchTightRow(rowHeight, topInsetPx)
        else Modifier.offset { IntOffset(0, toolbarSearchOffset(available, rowHeight.roundToPx(), position.value)) }.height(rowHeight)
      Box(Modifier.fillMaxWidth().then(rowPlace).then(noticeAvoids).then(if (outgoing != null) Modifier.toolbarSearchHoldsTouches() else Modifier)
        .then(if (active) Modifier else Modifier.fluidToolbarMinimizeLayer(minimize, towardsBottom = search.atBottom))) {
        // L'alone del composer (F6B.7): dietro al vetro e sopra il suo bordo, fuori dal piano e fuori dalla sua cattura.
        if (halo != null) ToolbarSearchHaloLayer(halo, frame, behind = true)
        CompositionLocalProvider(LocalToolbarSearchFollows provides follows) {
          FluidToolbarGroups(page, pose.neighbours, reduced, interactive = true, searchActive = active) { namespace ->
            frame.bind(LocalFluidGlassContainer.current, namespace)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
              if (!pose.hidden) ToolbarSearchField(search, pose, namespace, Modifier, growth, frame, tokens, barWidthDp, fieldRoom)
              leaving.ghost?.let { ghost -> key(ghost.serial) { ToolbarSearchGhost(ghost, namespace, search.occupiesBottom) { leaving.finish(ghost) } } }
            }
          }
        }
        if (halo != null) ToolbarSearchHaloLayer(halo, frame, behind = false)
      }
      // I gettoni suggeriti (F6B.8b): la fila delle pillole accanto al campo aperto, la più vicina al campo.
      val pills = active && !fluidSearchGrows(search.spec) &&
        (FluidSearchTokenRules.pills(search.spec.filters, search.spec.tokens).isNotEmpty() || tokens.flights.isNotEmpty())
      // F6B.15: la fila entra col campo che si apre, sfocata (R7, chi nasce senza predecessore), e non in un fotogramma;
      // la lista le lascia il posto per quanto è entrata.
      val pillsIn = remember { Animatable(if (pills) 1f else 0f) }
      LaunchedEffect(pills, reduced) {
        val to = if (pills) 1f else 0f
        if (reduced) pillsIn.snapTo(to) else pillsIn.animateTo(to, ToolbarSearchTiming)
      }
      val pillsShown = pills || pillsIn.value > 0f
      if (!pillsShown) SideEffect { growth.pillsPx = 0f }
      // Il campo aperto (52 dp) esce dalla riga (46 in alto, 48 in basso): la fila sta a `PillsToField` dal suo vetro.
      val fieldOverhang = ((FluidSearchFieldDefaults.BarFieldHeight - rowHeight) / 2).coerceAtLeast(0.dp)
      // La fila esce anche quando il campo si chiude: resta composta finché non è uscita.
      if (active && search.spec.suggestions != null || pillsShown) {
        Box(Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.TopCenter)
          .padding(horizontal = FluidMetrics.ScreenEdgeMargin)
          .padding(top = if (bottom) 0.dp else rowHeight + fieldOverhang, bottom = if (bottom) rowHeight + fieldOverhang else 0.dp)
          // Sopra (o sotto) il campo cresciuto, non sotto il suo vetro (F6B.7).
          .offset { IntOffset(0, growth.extra.value.roundToInt().let { if (bottom) -it else it }) }) {
          Column {
            val row: @Composable () -> Unit = {
              // Larga quanto la riga e allineata all'inizio: la fila che si richiude non si ricentra.
              if (pillsShown) ToolbarSearchTokenPills(tokens, search.spec, Modifier.fillMaxWidth()
                .toolbarSearchPillsRoom(growth, { pillsIn.value })
                .padding(top = if (bottom) 0.dp else FluidSearchTokenDefaults.PillsToField,
                  bottom = if (bottom) FluidSearchTokenDefaults.PillsToField else 0.dp)
                .toolbarSearchPillsEntry { pillsIn.value })
            }
            if (!bottom) row()
            if (active) search.spec.suggestions?.invoke()
            if (bottom) row()
          }
        }
      }
      // I disegni in volo, sopra tutto: la pillola che diventa gettone e il gettone che torna pillola.
      ToolbarSearchTokenFlights(tokens, fluidControlGlassBackdrop())
    }
  }
}

/**
 * F8.103b · Il campo tenuto per la sua scheda che non è in vista ([FluidToolbarSearchOverlay] con `hidden`): misurato e
 * non posato, come una scheda nascosta di `FluidTabPages`. Non si disegna, non prende tocchi e TalkBack non lo legge; il
 * suo contenitore tiene il vetro di riposo, e quando la scheda torna in vista si posa di nuovo con vetro e contenuto.
 */
private fun Modifier.toolbarSearchHidden(hidden: Boolean): Modifier =
  then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier).layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (!hidden) placeable.place(0, 0) }
  }

/**
 * F8.128 · Il campo della pagina che esce dalla barra dell'host ([FluidToolbarSearchOverlay] con `outgoing`): con l'opacità
 * di [opacity], letta al posizionamento, e posato solo finché si vede; fuori da TalkBack. Null: com'è.
 */
private fun Modifier.toolbarSearchLeaving(opacity: (() -> Float)?): Modifier =
  if (opacity == null) this else clearAndSetSemantics { }.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
      val amount = opacity().coerceIn(0f, 1f)
      if (amount > 0f) placeable.placeWithLayer(0, 0) { alpha = amount }
    }
  }

/**
 * F8.128 · La riga del campo della pagina che esce ferma i tocchi che cadono su di lei (come i tasti della pagina che esce,
 * `BarActions`): i suoi tasti e il suo campo non sono più della pagina in vista.
 */
private fun Modifier.toolbarSearchHoldsTouches(): Modifier = pointerInput(Unit) {
  awaitPointerEventScope {
    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
  }
}

/**
 * La fila delle pillole che entra ed esce col campo (F6B.15): l'aspetto di chi nasce senza predecessore (R7 A6:
 * opacità, scala da 0,75 e sfocatura, `GlassContentRole.Born`) sulla fase [u] (0..1, la curva del campo che si apre).
 * Prima la fila compariva intera nel fotogramma del tocco (il Tab S9, la scena `gettoni`).
 */
internal fun Modifier.toolbarSearchPillsEntry(u: () -> Float): Modifier = graphicsLayer {
  val phase = u().coerceIn(0f, 1f) * GlassContentDefaults.EnterEnd
  val blurAvailable = Build.VERSION.SDK_INT >= 31
  alpha = GlassContentCurves.alpha(GlassContentRole.Born, phase, blurAvailable)
  scaleX = GlassContentCurves.scale(GlassContentRole.Born, phase)
  scaleY = scaleX
  val radius = glassContentBlurRadiusPx(glassContentSigmaPx(GlassContentCurves.blur(GlassContentRole.Born, phase) *
    GlassContentDefaults.PeakBlur, FluidSearchFieldDefaults.IconSize.toPx()))
  renderEffect = if (blurAvailable && radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
}

/**
 * Lo spazio della fila delle pillole per la lista (F6B.15, [ToolbarSearchGrowth.pillsPx]): l'altezza della fila con la
 * sua aria verso il campo, più `FluidSearchTokenDefaults.PillsToField` verso la lista, per quanto è entrata ([u]).
 * Scritto in misura.
 */
internal fun Modifier.toolbarSearchPillsRoom(growth: ToolbarSearchGrowth, u: () -> Float): Modifier =
  layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val gap = FluidSearchTokenDefaults.PillsToField.toPx()
    growth.pillsPx = toolbarSearchPillsRoomPx(placeable.height.toFloat(), gap, u())
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }

/** Lo spazio della fila per la lista, in px: la fila ([rowPx], con l'aria verso il campo) più [gapPx], per [u]. Pura. */
internal fun toolbarSearchPillsRoomPx(rowPx: Float, gapPx: Float, u: Float): Float =
  (rowPx + gapPx).coerceAtLeast(0f) * u.coerceIn(0f, 1f)

// ================================================================================================================
// Il campo che cresce (F6B.7)
// ================================================================================================================

/**
 * La molla della crescita di riga in riga e del vassoio: [FluidMotion.snappy] (smorzamento critico, risposta 0,30 s),
 * la molla del cromo che non rimbalza. **A occhio** (F6B.7, 21 novembre 2026): F6B.0 non ha trovato una clip di Messaggi
 * che mostri la crescita (ricerca F6B.0 §5); il vetro la segue fotogramma per fotogramma senza viaggio.
 */
internal val ToolbarSearchGrowthSpring = FluidMotion.snappy<Float>()

/** La posa del campo per la crescita: se cambia, il cambio d'altezza fa parte del viaggio del piano (apre, chiude). */
internal data class ToolbarSearchGrowthKey(
  val compact: Boolean, val hidden: Boolean, val active: Boolean, val left: Float, val width: Float,
)

/** Che cosa fa il vetro del campo quando l'altezza del contenuto cambia (F6B.7). */
internal enum class ToolbarSearchGrowthMove {
  /** Niente da fare. */
  Stay,

  /** Al posto nuovo in un colpo: la prima misura, o un cambio che viaggia col piano (il campo che si apre o si chiude). */
  Jump,

  /** Cresce o cala con la molla, e il piano lo segue senza viaggio ([FluidGlassAnimation.None]). */
  Follow,
}

/**
 * La mossa del vetro da [from] a [to] px oltre la riga (F6B.7). Pura. La prima misura ([settled] falso) si posa senza
 * animare: un campo che compare con tre righe di bozza le ha già. Un cambio di posa ([poseChanged]: il campo si apre, si
 * chiude, cambia larghezza) viaggia col piano sulla curva della ricerca. Il resto (una riga in più o in meno mentre si
 * scrive, il vassoio che si apre o si chiude) cresce con la molla e il piano lo segue fotogramma per fotogramma.
 */
internal fun toolbarSearchGrowthMove(from: Float, to: Float, poseChanged: Boolean, settled: Boolean): ToolbarSearchGrowthMove = when {
  from == to -> ToolbarSearchGrowthMove.Stay
  !settled || poseChanged -> ToolbarSearchGrowthMove.Jump
  else -> ToolbarSearchGrowthMove.Follow
}

/**
 * Lo stato del campo che cresce (F6B.7). Il layout del campo scrive l'altezza naturale del suo contenuto ([report]); la
 * sovrapposizione ne fa il bersaglio e anima [extra], che il layout del vetro legge (senza ricomporre). Mentre [extra]
 * cambia con la molla, [following] tiene il piano senza viaggio; due fotogrammi dopo l'arrivo la curva della ricerca
 * torna per i cambi che viaggiano.
 */
@Stable
internal class ToolbarSearchGrowth {
  /** L'altezza naturale del contenuto del campo (vassoio e righe), in px. */
  var contentPx by mutableIntStateOf(0)
    private set

  /** L'altezza della riga del campo (40 dp aperto, 46 chiuso in lente), in px. */
  var rowPx by mutableIntStateOf(0)
    private set

  /** Quante misure diverse sono arrivate: la prima si posa senza crescere. */
  var measures by mutableIntStateOf(0)
    private set

  /** Il vetro oltre la riga adesso, in px. */
  val extra = Animatable(0f)

  /**
   * R39-AC · Vero mentre la fila dei comandi ripiegati e' aperta: lo spazio minimo del campo conta anche lei. Con la tastiera alta
   * in una finestra stretta restava la riga del testo sola, e la fila si apriva alta 0 dp: il tasto sembrava morto.
   */
  var commandsOpen by mutableStateOf(false)

  /**
   * Lo spazio che la fila delle pillole (i gettoni suggeriti, F6B.8b) prende accanto al campo aperto, in px: la sua
   * altezza con l'aria verso il campo e verso la lista, per quanto la fila è entrata (0..1). La lista lo lascia libero dal
   * lato del campo (F6B.15): sul tablet, col campo in alto, la fila copriva l'intestazione «Tutta la posta». Scritto
   * dalla sovrapposizione in misura, letto dalla lista in misura: non ricompone la pagina.
   */
  var pillsPx by mutableFloatStateOf(0f)

  private var followers by mutableIntStateOf(0)

  /** Vero mentre il vetro cresce o cala con la molla: il piano lo segue senza viaggio. */
  val following: Boolean get() = followers > 0

  /** L'ultima posa composta (scritta dopo la composizione). */
  internal var posed: ToolbarSearchGrowthKey? = null

  // Le copie che il layout confronta: la misura non deve **leggere** gli stati che scrive, o si iscrive a loro e si
  // rifà a ogni scrittura.
  private var seenContent = 0
  private var seenRow = 0
  private var seenMeasures = 0

  /** Dal layout: il contenuto è alto [content] px, la riga [row] px. Scrive gli stati solo se cambiano, senza leggerli. */
  fun report(content: Int, row: Int) {
    if (content == seenContent && row == seenRow) return
    seenContent = content
    seenRow = row
    seenMeasures++
    contentPx = content
    rowPx = row
    measures = seenMeasures
  }

  /** La crescita con la molla: il piano segue senza viaggio finché dura, più due fotogrammi. */
  suspend fun follow(block: suspend () -> Unit) {
    followers++
    try {
      block()
      repeat(2) { withFrameNanos { } }
    } finally {
      followers--
    }
  }
}

/**
 * Il vetro del campo che cresce (F6B.7): alto quanto la sua riga [base] più [extraPx], col bordo dalla parte della
 * tastiera fermo. Al genitore dice d'essere alto quanto la riga, così la barra, i vicini e il bersaglio da 48 dp non si
 * spostano; il vetro sborda verso l'alto ([upward]) o verso il basso. Legge [extraPx] nel layout: la crescita non
 * ricompone.
 */
internal fun Modifier.toolbarSearchGrowth(base: Dp, extraPx: () -> Float, upward: Boolean): Modifier = layout { measurable, constraints ->
  val basePx = base.roundToPx()
  val place = toolbarSearchGrowthPlace(basePx, extraPx().roundToInt(), upward)
  val placeable = measurable.measure(constraints.copy(minHeight = place.height, maxHeight = place.height))
  layout(placeable.width, constraints.constrainHeight(basePx)) { placeable.place(0, place.top) }
}

/** Il vetro del campo che cresce rispetto alla sua riga, in px (F6B.7): [top] dal bordo alto della riga, alto [height]. */
internal data class ToolbarSearchGrowthPlace(val top: Int, val height: Int) {
  val bottom: Int get() = top + height
}

/**
 * Dove sta il vetro che cresce (F6B.7). Pura. Alto la riga ([basePx]) più [extraPx]; in basso ([upward]) il bordo basso
 * resta quello della riga e sale quello alto, in alto il contrario.
 */
internal fun toolbarSearchGrowthPlace(basePx: Int, extraPx: Int, upward: Boolean): ToolbarSearchGrowthPlace {
  val extra = extraPx.coerceAtLeast(0)
  return ToolbarSearchGrowthPlace(if (upward) -extra else 0, basePx + extra)
}

// ================================================================================================================
// La lista sotto il campo cresciuto (F6B.13)
// ================================================================================================================

/** Le misure della riga del campo: quelle della barra in basso se ci sta, se no quelle della barra in alto. */
internal fun toolbarSearchMetrics(search: ToolbarSearch): FluidToolbarMetrics =
  if (search.atBottom) fluidBottomBarMetrics() else fluidToolbarMetrics()

/**
 * Dove sta il fondo della riga del campo che occupa il fondo, in px dal fondo della finestra (F6B.13). Pura. È la posa
 * di [FluidToolbarSearchOverlay]: a riposo sopra la barra di sistema ([navigationPx]) col margine della barra in basso
 * ([restPx]); con la tastiera su, [gapPx] sopra la sua quota ([keyboardPx], la quota di F6B.9, che comprende la barra di
 * sistema); con la barra sopra la tastiera in vista (F6B.9) sopra di lei, [dockClearancePx] oltre la quota.
 */
internal fun toolbarSearchRowBottomPx(
  navigationPx: Int, restPx: Int, keyboardPx: Int, gapPx: Int, dockClearancePx: Int? = null,
): Int = if (dockClearancePx != null) {
  maxOf(navigationPx, keyboardPx) + dockClearancePx
} else {
  maxOf(navigationPx + restPx, if (keyboardPx > 0) keyboardPx + gapPx else 0)
}

/**
 * Il modo della tastiera di una finestra con un campo nella barra (F6B.15): `adjustPan`, o nessun modo dichiarato (che
 * Android risolve in `adjustPan` per una finestra Compose), diventa un modo che non sposta la finestra; gli altri restano.
 * Pura: [mode] è `WindowManager.LayoutParams.softInputMode` (restano anche i bit dello stato e `isForwardNavigation`), [sdk]
 * il livello di API.
 *
 * Perché: con la tastiera su, in `adjustPan`, Android sposta in su l'intera finestra per mostrare il cursore, e la barra in
 * alto (con la pillola di attività) esce dallo schermo (F6B.13, il Tab S9 con l'assistente). **Scelta di Alessio del 23
 * novembre 2026, pomeriggio**: «la pillola dell'assistente non esce mai dallo schermo»; l'engine lo fa da solo, senza
 * chiederlo all'app.
 *
 * Quale modo: **`adjustNothing` da Android 11 (API 30)**, `adjustResize` prima. Con `adjustNothing` la finestra resta ferma e
 * la tastiera arriva come inset, che il campo e la lista leggono già (F4B.2, F6B.9, F6B.13): è la stessa scelta del visore di
 * testo durante «trova» (`FluidTextPreset`), e non dipende da come il sistema tratta `adjustResize` in una finestra edge-to-edge.
 * Il modo deve anche arrivare al window manager: vedi `FluidFieldWindowLease.push` (sul Tab S9 restava nella `Window`). E
 * non deve tornare `adjustPan` quando Android lo ricalcola da sé: vedi `FluidFieldWindowLease.anchor` (F9.16c).
 */
internal fun fluidFieldSoftInputMode(mode: Int, sdk: Int = Build.VERSION.SDK_INT): Int {
  val adjust = mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
  if (adjust != WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN &&
    adjust != WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED) return mode
  val still = if (sdk >= 30) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
  return (mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or still
}

/**
 * Chi tiene la finestra ferma (F6B.15), una finestra alla volta: il primo campo che entra cambia il modo
 * ([fluidFieldSoftInputMode]) e ricorda quello di prima, l'ultimo che esce lo rimette. Due schermate col campo (lista e
 * dettaglio, una pagina che entra sopra un'altra) non si rubano il modo a vicenda; e se nel frattempo qualcun altro ha
 * cambiato il modo (il visore di testo durante «trova» lo porta a `adjustNothing`), all'uscita non lo si tocca.
 */
internal object FluidFieldWindowLease {
  private class Lease(val previous: Int, val applied: Int) { var holders = 0 }
  private val leases = java.util.WeakHashMap<android.view.Window, Lease>()

  /** Una vista che tiene fermo il ricalcolo di Android ([anchor]): quanti campi la tengono, e com'era prima. */
  private class Anchor(val was: Boolean) { var holders = 0 }
  private val anchors = java.util.WeakHashMap<android.view.View, Anchor>()

  fun acquire(window: android.view.Window, view: android.view.View? = null) {
    val lease = leases.getOrPut(window) {
      val previous = window.attributes.softInputMode
      val applied = fluidFieldSoftInputMode(previous)
      if (applied != previous) {
        window.setSoftInputMode(applied)
        view?.post { push(window, view) }
      }
      Lease(previous, applied)
    }
    lease.holders++
    if (view != null && lease.applied != lease.previous) anchor(view)
    dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics.event("window.field", window) {
      "acquire holders=${lease.holders} previous=0x${Integer.toHexString(lease.previous)} applied=0x${Integer.toHexString(lease.applied)} " +
        "now=0x${Integer.toHexString(window.attributes.softInputMode)} anchored=${view?.isScrollContainer}"
    }
  }

  /**
   * Il ricalcolo di Android non rimette `adjustPan` finché un campo c'è (F9.16c). Una finestra nata senza un modo
   * dichiarato resta «senza modo» per il suo `ViewRootImpl` (`mSoftInputMode`, fissato quando la finestra viene aggiunta):
   * a ogni cambio di visibilità di una vista della finestra (l'app che torna in primo piano: Android nasconde e rimostra
   * la vista radice) lo ricalcola da capo e lo scrive sopra quello portato da [push]. Sceglie `adjustResize` se nella
   * finestra c'è in vista un «contenitore che scorre» (`View.isScrollContainer`, la dichiarazione di Android per «questa
   * vista fa posto alla tastiera da sé»), se no `adjustPan`. Finché un campo tiene la finestra, la vista di Compose si
   * dichiara tale: il ricalcolo dà `adjustResize`, che in una finestra da bordo a bordo non sposta e non ridimensiona
   * niente (la tastiera arriva come inset, come con `adjustNothing`). All'uscita la vista torna com'era.
   *
   * Perché: sul Tab S9, il 30 novembre 2026, il campo di «Chiedi ad Aria» ripreso (fuoco e una lettera) dopo un cambio
   * del testo di sistema stava circa 900 px sopra la tastiera, e la testata della pagina era fuori dallo schermo: la
   * finestra spostata da `adjustPan` più `imePadding()`, cioè la tastiera contata due volte. Il ricalcolo è il solo punto
   * in cui il modo torna `adjustPan` mentre la `Window` dice ancora `adjustNothing`; al PC si riproduce nascondendo e
   * rimostrando la vista radice, come fa Android quando l'app lascia il primo piano e ci torna.
   */
  private fun anchor(view: android.view.View) {
    val anchor = anchors.getOrPut(view) { Anchor(view.isScrollContainer).also { view.isScrollContainer = true } }
    anchor.holders++
  }

  private fun unanchor(view: android.view.View) {
    val anchor = anchors[view] ?: return
    if (--anchor.holders > 0) return
    anchors.remove(view)
    view.isScrollContainer = anchor.was
  }

  fun release(window: android.view.Window, view: android.view.View? = null) {
    if (view != null) unanchor(view)
    val lease = leases[window] ?: return
    dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics.event("window.field", window) {
      "release holders=${lease.holders - 1} now=0x${Integer.toHexString(window.attributes.softInputMode)}"
    }
    if (--lease.holders > 0) return
    leases.remove(window)
    // Si confronta e si rimette solo il modo (`adjust…`), non gli altri bit: `isForwardNavigation` lo toglie Android al
    // primo ritorno in primo piano, e col confronto intero il campo non riconosceva più il suo modo e lo lasciava nella
    // finestra per sempre. Il campo dopo lo prendeva per quello dell'app, e non teneva più ferma la finestra (F9.16c).
    val mask = WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
    val now = window.attributes.softInputMode
    if (lease.applied != lease.previous && (now and mask) == (lease.applied and mask)) {
      write(window, (now and mask.inv()) or (lease.previous and mask))
      if (view != null) push(window, view)
    }
  }

  /**
   * Riporta al window manager il modo del campo quando l'app torna in primo piano (F9.16c): dopo il ricalcolo di Android
   * ([anchor]) la finestra è in `adjustResize`, e qui torna `adjustNothing`, quello provato sul dispositivo. Dopo il
   * fotogramma in corso, come [push]: il ricalcolo avviene nel primo fotogramma della finestra di nuovo visibile.
   */
  fun refresh(window: android.view.Window, view: android.view.View) {
    val lease = leases[window] ?: return
    if (lease.applied == lease.previous) return
    view.post { if (leases[window] === lease) push(window, view) }
  }

  /**
   * Scrive il modo nella [window]. `Window.setSoftInputMode(0)` non scrive niente (zero è «nessun modo»: toglie solo il
   * segno «dichiarato»), e un'app senza modo, tornata in primo piano, ha proprio zero: prima si scrive il campo.
   */
  private fun write(window: android.view.Window, mode: Int) {
    window.attributes.softInputMode = mode
    window.setSoftInputMode(mode)
  }

  /**
   * Porta il modo della [window] alla finestra che ospita davvero la vista ([view], la radice) e al window manager, con
   * `updateViewLayout` dopo il fotogramma in corso. Perché: sul Tab S9 (Android 16) `Window.setSoftInputMode` chiamato
   * mentre Compose compone il primo fotogramma restava nella `Window` (`window.field … now=0x130`) e non arrivava mai al
   * window manager: `dumpsys window` dava ancora gli attributi dell'avvio, `sim={adjust=pan forwardNavigation}` (il bit
   * `forwardNavigation` c'è solo prima del primo fuoco), e la finestra si spostava con la tastiera. La riga `window.push`
   * dice se la radice è la decor della finestra e se i parametri sono gli stessi.
   */
  // Sostituisce solo i bit ADJUST già letti dalla finestra e conserva lo stato e i flag della radice.
  @SuppressLint("WrongConstant")
  private fun push(window: android.view.Window, view: android.view.View) {
    val root = view.rootView
    val params = root.layoutParams as? WindowManager.LayoutParams
    val wanted = window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
    dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics.event("window.push", window) {
      "decor=${root === window.peekDecorView()} sameParams=${params === window.attributes} attached=${root.isAttachedToWindow} " +
        "root=0x${params?.softInputMode?.let(Integer::toHexString)} wanted=0x${Integer.toHexString(wanted)}"
    }
    if (params == null || !root.isAttachedToWindow) return
    params.softInputMode = (params.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or wanted
    runCatching { view.context.getSystemService(WindowManager::class.java)?.updateViewLayout(root, params) }
  }
}

/**
 * La finestra che non si sposta mentre la schermata ha un campo nella barra (F6B.15): vedi [fluidFieldSoftInputMode] e
 * [FluidFieldWindowLease]. Un'app che dichiara già `adjustResize` (o `adjustNothing`) non cambia; una che mette
 * `imePadding()` attorno alla schermata resta sopra la tastiera come prima, e la tastiera non si conta due volte (F6B.13).
 *
 * Pubblica dalla F8.14: la chiama anche un campo che sta **fuori dalla barra** e sale con la tastiera da solo
 * (`imePadding()`), come la ricerca in fondo al selettore di foto di `engine-media`. Senza, in una finestra `adjustPan` (il
 * modo di serie di un'Activity Compose) Android sposta in su la finestra **e** il campo aggiunge la tastiera: il campo sale
 * il doppio e copre la testata (visto sul Tab S9 il 25 novembre 2026). Si compone mentre il campo c'e'; piu' campi insieme
 * tengono la finestra una volta sola, e l'ultimo che esce rimette il modo di prima.
 *
 * Dalla F9.16c la finestra resta ferma anche dopo che l'app ha lasciato il primo piano ed e' tornata: li' Android
 * ricalcola da se' il modo di una finestra nata senza modo, e rimetteva `adjustPan` (vedi `FluidFieldWindowLease.anchor`).
 */
@Composable
fun FluidFieldKeepsWindow() {
  // La finestra dalla vista di Compose, non da `LocalActivity`: chi sostituisce `LocalContext` (la galleria, per la densità
  // e il testo della matrice) la nasconderebbe, e il modo non cambierebbe (sul Tab S9 restava `adjust=pan`).
  val view = LocalView.current
  val window = remember(view) { view.context.fluidFindActivity()?.window ?: (view.rootView.context as? android.app.Activity)?.window }
    ?: LocalActivity.current?.window ?: return
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  DisposableEffect(window, view, lifecycle) {
    FluidFieldWindowLease.acquire(window, view)
    // Tornata in primo piano, Android ha ricalcolato da sé il modo della finestra: si riporta quello del campo (F9.16c).
    // Aggiungendo chi ascolta, il ciclo di vita gli ripete gli eventi già passati: quelli non contano.
    var live = false
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
      if (live && event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) FluidFieldWindowLease.refresh(window, view)
    }
    lifecycle.addObserver(observer)
    live = true
    onDispose {
      lifecycle.removeObserver(observer)
      FluidFieldWindowLease.release(window, view)
    }
  }
}

/** L'Activity dietro un contesto, attraverso i `ContextWrapper` (F6B.15). */
private tailrec fun android.content.Context.fluidFindActivity(): android.app.Activity? = when (this) {
  is android.app.Activity -> this
  is android.content.ContextWrapper -> baseContext?.fluidFindActivity()
  else -> null
}

/**
 * Quanto Android ha spostato in su la finestra (`adjustPan`), in px (F6B.13). Pura. [windowTopPx] è il bordo alto della
 * finestra sullo schermo, [rootTopPx] quello della vista radice: spostata, la radice sta più in alto della finestra.
 */
internal fun toolbarSearchWindowPanPx(windowTopPx: Int, rootTopPx: Int): Int = (windowTopPx - rootTopPx).coerceAtLeast(0)

/**
 * Quanto la lista aggiunge in fondo per il campo che occupa il fondo (F6B.13), in px. Pura. [fieldTopPx] è il bordo alto
 * del vetro del campo dal fondo della finestra (la riga, cresciuta e alzata dalla tastiera); [assumedPx] è lo spazio che
 * la lista gli lascia già, cioè la riga a riposo. Mai meno di zero: il margine di oggi resta il minimo. Un campo a riposo
 * che si ritira con la barra ([hidden] da 0 a 1) porta via con sé anche questo spazio.
 */
internal fun toolbarSearchListExtraPx(fieldTopPx: Float, assumedPx: Float, hidden: Float = 0f): Float =
  (fieldTopPx - assumedPx).coerceAtLeast(0f) * (1f - hidden.coerceIn(0f, 1f))

/**
 * Lo spazio che il campo in fondo chiede alla lista della sua schermata (F6B.13). Il campo «Messaggio» cresce fino a
 * cinque righe (F6B.7) e sale con la tastiera (F6B.9): senza questo, a fine scorrimento le ultime righe della chat
 * restavano sotto il suo vetro, e con la tastiera su anche sotto la tastiera. La lista lo legge **mentre si misura**
 * ([extraPx]): la crescita e la tastiera, che cambiano a ogni fotogramma, rimisurano la lista e non la ricompongono.
 */
@Stable
internal class ToolbarSearchListRoom(
  private val keyboard: WindowInsets,
  private val navigation: WindowInsets,
) {
  // Il campo, scritto dopo ogni composizione con valori semplici: una composizione che non cambia niente non rimisura.
  /** Il campo occupa il fondo (sta in basso, o è aperto sopra la tastiera). */
  internal var bottom by mutableStateOf(false)

  /** La riga del campo è quella della barra in basso (altrimenti quella in alto, aperta sopra la tastiera). */
  internal var atBottom by mutableStateOf(false)

  /** Il vetro oltre la riga (F6B.7). */
  internal var growth by mutableStateOf<ToolbarSearchGrowth?>(null)

  /** Vero se il campo è aperto: allora non si ritira con la barra. */
  internal var active by mutableStateOf(false)

  /** La quota della barra sopra la tastiera, quando la barra è in vista e il campo le sta sopra (F6B.9). */
  internal var dock by mutableStateOf<WindowInsets?>(null)

  /** Il margine della barra in basso sopra la barra di sistema (`fluidBottomBarLift`, F6B.15). */
  internal var rest by mutableStateOf(0.dp)

  /** Lo spazio fra la riga del campo e la tastiera ([toolbarSearchImeGap]): 4 dp la ricerca, di più un campo dei messaggi. */
  internal var imeGap by mutableStateOf(ToolbarSearchImeGap)

  /**
   * Gli inset che un genitore della schermata ha già consumato (per esempio `Modifier.imePadding()` attorno a
   * `FluidScreen`, come chiede l'editor di testo ricco): la schermata sta già sopra quella parte di tastiera, e la lista non
   * la conta due volte.
   */
  internal var consumed by mutableStateOf(WindowInsets(0, 0, 0, 0))

  /**
   * Quanto Android ha spostato in su la finestra per mostrare il cursore, in px (`adjustPan`, il modo di serie di
   * un'Activity che non lo dichiara): la schermata sta già più in alto di tanto, e la tastiera la copre di tanto meno. Il
   * campo lo sa già (si posa con le coordinate dello schermo, `searchImeViewport`); la lista lo toglie dalla quota.
   */
  internal var panPx by mutableIntStateOf(0)

  /** I px da aggiungere in fondo alla lista oltre [assumedPx], lo spazio che la lista lascia già alla riga del campo. */
  fun extraPx(density: Density, assumedPx: Float, hidden: Float): Float {
    if (!bottom) return 0f
    val dockInsets = dock
    val row = toolbarSearchRowBottomPx(
      navigationPx = navigation.getBottom(density),
      restPx = with(density) { rest.roundToPx() },
      // La barra sopra la tastiera si posa con gli inset (come la lista): lo spostamento della finestra vale solo per il
      // campo che si posa con le coordinate dello schermo.
      keyboardPx = ((dockInsets ?: keyboard).getBottom(density) - consumed.getBottom(density) -
        (if (dockInsets == null) panPx else 0)).coerceAtLeast(0),
      gapPx = with(density) { imeGap.roundToPx() },
      dockClearancePx = dockInsets?.let { with(density) { FluidKeyboardSearchClearance.roundToPx() } },
    )
    val metrics = if (atBottom) fluidBottomBarMetrics() else fluidToolbarMetrics()
    val rowHeight = with(density) { metrics.buttonWidthDp.dp.toPx() }
    // F6B.15: sopra il campo in basso anche la fila delle pillole, quando c'è.
    val top = row + rowHeight + (growth?.extra?.value ?: 0f).coerceAtLeast(0f) + (growth?.pillsPx ?: 0f)
    return toolbarSearchListExtraPx(top, assumedPx, hidden)
  }
}

/**
 * Chi sta sotto riceve gli inset che i genitori hanno già consumato (F6B.13): la lista della schermata li toglie dalla
 * quota della tastiera. È `onConsumedWindowInsetsChanged` di Compose, sperimentale: chiusa qui, in un punto solo.
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun Modifier.fluidConsumedInsets(onChange: (WindowInsets) -> Unit): Modifier =
  onConsumedWindowInsetsChanged(onChange)

/**
 * Lo spazio del campo in fondo per la lista di una schermata (F6B.13). [dock] è la barra sopra la tastiera della
 * schermata, se c'è: quando è in vista il campo le sta sopra, come lo posa [FluidToolbarSearchOverlay].
 */
@Composable
internal fun rememberToolbarSearchListRoom(
  search: ToolbarSearch, dock: FluidKeyboardDock?,
): ToolbarSearchListRoom {
  val keyboard = rememberFluidKeyboardQuota()
  val navigation = WindowInsets.navigationBars
  val room = remember(keyboard, navigation) { ToolbarSearchListRoom(keyboard, navigation) }
  // Lo spostamento della finestra (adjustPan), letto prima di ogni disegno finché la tastiera è su, come fa il campo.
  val view = LocalView.current
  val density = LocalDensity.current
  val showing = WindowInsets.ime.getBottom(density) > 0
  if (showing) DisposableEffect(view, room) {
    val location = IntArray(2)
    val windowTop = if (Build.VERSION.SDK_INT >= 30) {
      view.context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds?.top
    } else null
    fun update() {
      if (windowTop == null) return
      view.rootView.getLocationOnScreen(location)
      val pan = toolbarSearchWindowPanPx(windowTop, location[1])
      if (room.panPx != pan) room.panPx = pan
    }
    update()
    val observer = view.viewTreeObserver
    val listener = ViewTreeObserver.OnPreDrawListener { update(); true }
    observer.addOnPreDrawListener(listener)
    onDispose {
      if (observer.isAlive) observer.removeOnPreDrawListener(listener)
      room.panPx = 0
    }
  }
  val rest = fluidBottomBarLift()
  val dockInsets = dock?.takeIf { it.visible && search.occupiesBottom }?.insets
  val bottom = search.occupiesBottom
  val atBottom = search.atBottom
  val active = search.spec.active
  val imeGap = toolbarSearchImeGap(search.spec, toolbarSearchMetrics(search).buttonWidthDp.dp)
  SideEffect {
    room.bottom = bottom
    room.atBottom = atBottom
    room.growth = search.growth
    room.active = active
    room.dock = dockInsets
    room.rest = rest
    room.imeGap = imeGap
  }
  return room
}

/** La riga della voce prende il posto del testo (F6B.7): l'app la dà, e il campo non è chiuso in una lente. Pura. */
internal fun toolbarSearchShowsVoiceLine(spec: FluidSearchSpec, pose: ToolbarSearchPose): Boolean =
  spec.composer?.voiceLine != null && !pose.compact && !pose.hidden

/**
 * Il contenuto del campo che cresce alla sua altezza naturale (F6B.7), ancorato al bordo dalla parte della tastiera e
 * ritagliato dal vetro: mentre il vetro cresce, la riga di sopra (o il vassoio) entra dal bordo che sale. Dice a [report]
 * l'altezza naturale.
 */
internal fun Modifier.toolbarSearchNatural(upward: Boolean, report: (Int) -> Unit): Modifier =
  toolbarSearchNatural(upward, Constraints.Infinity, report)

private fun Modifier.toolbarSearchNatural(upward: Boolean, room: Int, report: (Int) -> Unit): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = room))
  report(placeable.height)
  val width = constraints.constrainWidth(placeable.width)
  val height = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height
  layout(width, height) { placeable.place(0, if (upward) height - placeable.height else 0) }
}

/**
 * Dove sta il vetro del campo, per l'alone (F6B.7): in viaggio la sagoma del piano, ferma quella del layout, nelle
 * coordinate della riga. [version] cambia a ogni posa del vetro, così il disegno dell'alone si rifà anche quando il
 * campo cresce senza viaggio.
 */
@Stable
internal class ToolbarSearchFieldFrame {
  private var plane: FluidGlassContainerState? = null
  private var qualified: FluidGlassQualifiedId? = null
  private var namespace: FluidGlassNamespace? = null
  internal var row: LayoutCoordinates? = null
  private var glass: LayoutCoordinates? = null

  /** Il raggio del vetro fermo, in px: quello della capsula, anche del campo che cresce (26 dp, F8.34). */
  internal var radiusPx = Float.POSITIVE_INFINITY

  private val placements = mutableIntStateOf(0)
  private var placed = 0

  /** Cambia a ogni posa del vetro: il disegno dell'alone lo legge e si rifà. */
  val version: Int get() = placements.intValue

  fun bind(plane: FluidGlassContainerState?, namespace: FluidGlassNamespace) {
    this.plane = plane
    if (this.namespace !== namespace) {
      this.namespace = namespace
      qualified = FluidGlassQualifiedId(namespace, ToolbarFieldId)
    }
  }

  /**
   * Il vetro è stato posato. Solo **scrittura**: la posa è osservata, e leggere qui lo stato che si scrive (`version++`)
   * la iscriverebbe a lui, rifacendo la posa a ogni scrittura senza fine (trovato da `FluidAssistantFieldHaloTest`).
   */
  fun placed(coordinates: LayoutCoordinates) {
    glass = coordinates
    placements.intValue = ++placed
  }

  /** La sagoma del vetro adesso, in px della riga; null se non c'è ancora. */
  fun shape(): RoundRect? {
    version
    val flying = qualified?.let { plane?.flightOf(it) }
    val bounds = flying?.bounds ?: run {
      val row = row?.takeIf { it.isAttached } ?: return null
      val glass = glass?.takeIf { it.isAttached } ?: return null
      row.localBoundingBoxOf(glass, clipBounds = false)
    }
    val radius = minOf(bounds.height / 2f, bounds.width / 2f, radiusPx)
    return RoundRect(bounds, CornerRadius(radius))
  }
}

/** Lo strato dell'alone, dietro o sopra il piano della barra: un suo strato grafico, che si ridisegna da solo. */
@Composable
private fun BoxScope.ToolbarSearchHaloLayer(halo: FluidComposerHalo, frame: ToolbarSearchFieldFrame, behind: Boolean) {
  Spacer(Modifier.matchParentSize().then(if (behind) Modifier.onPlaced { frame.row = it } else Modifier)
    .graphicsLayer().drawBehind {
      val glass = frame.shape() ?: return@drawBehind
      with(halo) { if (behind) drawBehindGlass(glass) else drawOverGlass(glass) }
    })
}

/** Il velo protegge l'inchiostro anche nel tratto colorato che resta più chiaro o scuro della media della sonda. */
internal fun fluidSearchReadingVeil(ink: Color): Color =
  if (ink.luminance() > .5f) Color.Black.copy(alpha = .40f) else Color.White.copy(alpha = .16f)

internal fun Modifier.fluidSearchReadingSurface(ink: Color, progress: () -> Float): Modifier =
  fluidSearchReadingSurface(ink, null, progress)

/** Il velo di lettura con il raggio [radius] (F6B.7, il campo su più righe); null: la capsula. */
internal fun Modifier.fluidSearchReadingSurface(ink: Color, radius: Dp?, progress: () -> Float): Modifier {
  val veil = fluidSearchReadingVeil(ink)
  return drawBehind {
    val amount = progress().coerceIn(0f, 1f)
    val corner = if (radius == null) size.height / 2f else minOf(radius.toPx(), size.height / 2f)
    if (amount > 0f) drawRoundRect(veil.copy(alpha = veil.alpha * amount), cornerRadius = CornerRadius(corner))
  }
}

private object ToolbarFieldId

/** Il tasto a destra del campo aperto: la X che chiude o «Invia» (F6B.6), sulla stessa sagoma. */
internal enum class ToolbarSearchTrailingFace { Close, Send }

/** La faccia del tasto a destra di F6B.6: null a campo chiuso o con le facce del composer ([toolbarSearchKeyFace]). */
internal fun toolbarSearchTrailingFace(spec: FluidSearchSpec): ToolbarSearchTrailingFace? = when (toolbarSearchKeyFace(spec)) {
  ToolbarSearchKeyFace.Close -> ToolbarSearchTrailingFace.Close
  ToolbarSearchKeyFace.Send -> ToolbarSearchTrailingFace.Send
  ToolbarSearchKeyFace.Voice, ToolbarSearchKeyFace.Stop, null -> null
}

/**
 * Tutte le facce del tasto a destra, sulla stessa sagoma (F6B.7): la X che chiude o «Invia» (F6B.6), il microfono e lo
 * stop del composer. Si scambiano sfocate (R7): mai due tasti. Un tipo a sé, accanto a [ToolbarSearchTrailingFace].
 */
internal enum class ToolbarSearchKeyFace { Close, Send, Voice, Stop }

/**
 * La faccia del tasto a destra (F6B.6, F6B.7):
 * - la ricerca e «Invia»: nessuna a campo chiuso; aperto la X, o «Invia» con qualcosa da inviare;
 * - il microfono del composer: il microfono a campo vuoto, «Invia» con del testo, anche a riposo;
 * - lo stop: lo stop, anche a riposo.
 */
internal fun toolbarSearchKeyFace(spec: FluidSearchSpec): ToolbarSearchKeyFace? = when (spec.trailing.kind) {
  FluidSearchTrailingKind.Voice -> if (fluidSearchCanSend(spec)) ToolbarSearchKeyFace.Send else ToolbarSearchKeyFace.Voice
  FluidSearchTrailingKind.Stop -> ToolbarSearchKeyFace.Stop
  FluidSearchTrailingKind.Clear, FluidSearchTrailingKind.Send -> when {
    !spec.active && !(spec.hasLiveQuery && spec.composer != null && fluidSearchCanSend(spec)) -> null
    fluidSearchCanSend(spec) -> ToolbarSearchKeyFace.Send
    else -> ToolbarSearchKeyFace.Close
  }
}

/**
 * Quali comandi stanno nel campo aperto largo [widthDp] (F6B.6): il contatore con le frecce di [FluidSearchSpec.navigation]
 * e il cerchio che svuota. Prima di tutto restano la lente, un posto per il testo e il tasto a destra; poi le frecce, poi
 * il cerchio. Il cerchio c'è solo col tasto a destra che cancella e con del testo.
 */
internal data class ToolbarSearchFieldParts(val navigation: Boolean, val clear: Boolean)

/** Il posto del contatore «12/12» a cifre tabulari, con il suo margine: a occhio (F6B.6, 21 novembre 2026). */
internal const val ToolbarSearchCounterRoomDp = 40f

internal fun toolbarSearchFieldParts(spec: FluidSearchSpec, widthDp: Float): ToolbarSearchFieldParts {
  val lens = FluidMetrics.GlassButtonLens.value
  val action = FluidSearchFieldDefaults.ActionSize.value
  // La lente, il testo (almeno un tasto di larghezza) e il tasto a destra: lo stesso conto di F4B.2 per il cerchio.
  val base = if (spec.composer?.beforeTrailing != null) ComposerInlineWidth.value else lens + action * 2
  val navigation = spec.active && spec.navigation != null && widthDp >= base + action * 2 + ToolbarSearchCounterRoomDp
  val taken = base + if (navigation) action * 2 + ToolbarSearchCounterRoomDp else 0f
  val clear = spec.active && spec.trailing.kind == FluidSearchTrailingKind.Clear && spec.query.isNotEmpty() && widthDp >= taken + action
  return ToolbarSearchFieldParts(navigation, clear)
}

/**
 * Il disco di «Invia»: il tasto pieno d'accento nel posto di un comando, **largo quanto il posto**, 44 dp
 * ([FluidSearchFieldDefaults.ActionSize]), con la freccia da 24. **Scelta di Alessio del 23 novembre 2026, pomeriggio**
 * (F6B.15): «Invia» da 44 come gli altri comandi, col suo vetro attorno; il campo aperto cresce a 52
 * ([FluidSearchFieldDefaults.BarFieldHeight]) e con [ToolbarSearchTrailingInset] il disco ha 4 dp di vetro tutto intorno.
 * Prima 40 e 22 (F6B.8b) e 30 e 18 (F6B.6). La freccia sta nel disco nella proporzione di prima (22 su 40): **a occhio**,
 * 23 novembre 2026.
 */
private val SearchSendDisc = FluidSendKeyDefaults.Size

/**
 * L'aria fra l'ultimo comando e il bordo del vetro: 4 dp, perché il disco di «Invia» da 44 abbia lo stesso margine a
 * destra, sopra e sotto nel campo da 52 ((52 − 44) / 2). F6B.15, 23 novembre 2026; prima 2 dp (F6B.8b, il disco da 40 nel
 * campo da 48).
 */
internal val ToolbarSearchTrailingInset = 4.dp

/** Il cerchio di «Cancella» (`SearchClearButton`). */
private val ToolbarSearchClearGlyphDp = FluidSearchFieldDefaults.ClearGlyph.value

/**
 * Quanto i bersagli dei comandi possono prendere dal testo (o dal contatore) prima del primo comando, in dp: a occhio
 * (F6B.8b, 23 novembre 2026), mezzo comando e un po' d'aria. Il testo resta un bersaglio largo quanto il campo.
 */
private const val ToolbarSearchTargetBorrowDp = 24f

/** Il bersaglio di un comando da 40 dp con aria attorno (il «+» del composer, «Cancella» accanto al contatore): 48 dp. */
internal val ToolbarSearchCommandOutset: FluidTargetOutset =
  FluidTargetOutset.around(FluidSearchFieldDefaults.ActionSize, FluidSearchFieldDefaults.ActionSize)

/**
 * I bersagli dei comandi a destra del campo (F6B.8b): quanto ognuno esce dal suo posto da 40 dp per arrivare a 48 dp,
 * senza toccare il vicino. [widthDp] è quanto occupano i comandi (i loro posti, il contatore compreso): il testo e i
 * gettoni hanno il resto.
 */
internal data class ToolbarSearchCommandTargets(
  val clear: FluidTargetOutset? = null,
  val previous: FluidTargetOutset? = null,
  val next: FluidTargetOutset? = null,
  val key: FluidTargetOutset? = null,
  val widthDp: Float = 0f,
)

/**
 * Lo spazio dopo il vetro del campo fino al bersaglio del vicino, in dp (F6B.8b): metà dello spazio fra il campo e il
 * gruppo dopo di lui («lo spazio in mezzo si divide»), o fino al bordo della riga. Pura.
 */
internal fun toolbarSearchFreeEndDp(pose: ToolbarSearchPose): Float {
  val end = pose.left + pose.width
  val next = pose.neighbours.groups.filter { it.leftDp >= end - 0.5f }.minOfOrNull { it.leftDp }
  return if (next != null) ((next - end) / 2f).coerceAtLeast(0f) else (pose.neighbours.widthDp - end).coerceAtLeast(0f)
}

/**
 * I bersagli dei comandi a destra (F6B.8b). Pura. I comandi in fila alla fine del campo (il cerchio che svuota, le frecce,
 * il tasto a destra) hanno i bersagli disgiunti di [fluidDisjointTargets] attorno ai loro disegni (l'icona da 22 dp, il
 * disco da 30 di «Invia», il cerchio da 17): dopo il vetro fino a [freeEndDp], prima fino a
 * [ToolbarSearchTargetBorrowDp] sul testo. «Cancella» separato dalle frecce dal contatore ha i 48 dp attorno a sé.
 */
internal fun toolbarSearchCommandTargets(
  spec: FluidSearchSpec, pose: ToolbarSearchPose, face: ToolbarSearchKeyFace?, freeEndDp: Float,
): ToolbarSearchCommandTargets {
  if (pose.compact || pose.hidden) return ToolbarSearchCommandTargets()
  val w = pose.width
  val action = FluidSearchFieldDefaults.ActionSize.value
  val icon = FluidSearchFieldDefaults.CommandIconSize.value
  val parts = toolbarSearchFieldParts(spec, w)
  val navigation = parts.navigation && spec.navigation != null
  val names = ArrayList<String>()
  val cells = ArrayList<ClosedFloatingPointRange<Float>>()
  val glyphs = ArrayList<Float>()
  val cellHeights = ArrayList<Float>()
  var right = w - ToolbarSearchTrailingInset.value
  fun push(name: String, glyph: Float, cell: Float = action) {
    names.add(0, name)
    cells.add(0, (right - cell)..right)
    glyphs.add(0, glyph)
    cellHeights.add(0, cell)
    right -= cell
  }
  if (face != null) push("key", if (face == ToolbarSearchKeyFace.Send) SearchSendDisc.value else icon)
  // Il comando dell'app occupa già tutti i 48 dp. Lasciamo al vicino anche la parte del
  // suo bersaglio che sporge dal disco, così la cella non prende spazio al testo o al tasto.
  if (spec.foldsCommands(pose)) {
    if (face != null) right -= ToolbarSearchCommandOutset.start.value
  } else if (spec.composer?.beforeTrailing != null) {
    if (face != null) right -= ToolbarSearchCommandOutset.start.value
    push("beforeTrailing", FluidTargetMin.value, FluidTargetMin.value)
    if (navigation || parts.clear) right -= ToolbarSearchCommandOutset.end.value
  }
  if (navigation) {
    push("next", icon)
    push("previous", icon)
  }
  var separateClear: FluidTargetOutset? = null
  if (parts.clear) {
    val clear = FluidSearchFieldDefaults.ClearSize
    if (navigation) separateClear = FluidTargetOutset.around(clear, clear)
    else push("clear", ToolbarSearchClearGlyphDp, clear.value)
  }
  val drawn = cells.indices.map { i ->
    val mid = (cells[i].start + cells[i].endInclusive) / 2f
    (mid - glyphs[i] / 2f)..(mid + glyphs[i] / 2f)
  }
  val targets = fluidDisjointTargets(drawn, FluidTargetMin.value, (cells.firstOrNull()?.start ?: w) - ToolbarSearchTargetBorrowDp,
    w + freeEndDp)
  val outsets = names.indices.associate { i -> names[i] to fluidTargetOutsetOf(cells[i], targets[i], cellHeights[i]) }
  val width = (w - right) + (if (navigation) ToolbarSearchCounterRoomDp else 0f) +
    (if (separateClear != null) FluidSearchFieldDefaults.ClearSize.value else 0f)
  return ToolbarSearchCommandTargets(
    clear = separateClear ?: outsets["clear"], previous = outsets["previous"], next = outsets["next"], key = outsets["key"],
    widthDp = width,
  )
}

/**
 * Lo spazio dei gettoni nel campo, in dp (F6B.8b). Pura. Il campo meno la lente, i comandi e gli ambiti, meno il testo
 * che deve restare ([FluidSearchTokenDefaults.MinTextRoom]): i gettoni che non ci stanno si raccolgono in «+N».
 */
internal fun toolbarSearchTokenRoomDp(spec: FluidSearchSpec, pose: ToolbarSearchPose, targets: ToolbarSearchCommandTargets): Float {
  val scopes = if (spec.active && spec.scopes != null) pose.width / 3f else 0f
  val text = pose.width - FluidMetrics.GlassButtonLens.value - targets.widthDp - scopes
  return (text - FluidSearchTokenDefaults.MinTextRoom.value).coerceAtLeast(0f)
}

@Composable
private fun ToolbarSearchField(
  search: ToolbarSearch, pose: ToolbarSearchPose, namespace: FluidGlassNamespace, modifier: Modifier,
  growth: ToolbarSearchGrowth, frame: ToolbarSearchFieldFrame, tokens: ToolbarSearchTokenStage,
  /** F8.87 · La larghezza della riga della barra, in dp: quando cambia, il campo segue senza viaggio. */
  barWidthDp: Float,
  fieldRoom: Int,
) {
  val spec = search.spec
  val active = spec.active
  val purposeSearch = spec.purpose == FluidSearchPurpose.Search
  val closeLabel = if (purposeSearch) SearchLabels.close else LocalFluidLabels.current.close
  val prompt = fluidSearchPresetPrompt(spec, SearchLabels) ?: if (purposeSearch) SearchLabels.search else LocalFluidLabels.current.message
  val toggle = requireNotNull(spec.onActiveChange)
  val focus = remember { FocusRequester() }
  val manager = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  var wasActive by remember { mutableStateOf(active) }
  val close = { toggle(false) }
  val currentClose by rememberUpdatedState(close)
  // R38 · P-56: la chiusura dice all'app il suo motivo (vedi [fluidSearchClose]).
  val currentSpec by rememberUpdatedState(spec)
  // Un campo che a riposo non c'è («trova») resta aperto quando la tastiera scende, e torna in fondo (WWDC25 231).
  val closesWithKeyboard by rememberUpdatedState(spec.showsAtRest)
  val ime = WindowInsets.ime
  val density = LocalDensity.current
  val modals = LocalFluidGlassModalHostState.current
  LaunchedEffect(active, LocalConfiguration.current.orientation, density, modals) {
    if (active) {
      var hadIme = false
      var resumeIme = false
      snapshotFlow { (ime.getBottom(density) > 0) to (modals?.isOnScreen == true) }.collect { (visible, covered) ->
        // Altro nasconde temporaneamente la tastiera: la sua ancora e l'editor restano nello stesso piano.
        if (covered) {
          resumeIme = resumeIme || hadIme
        } else if (resumeIme) {
          resumeIme = false
          if (!visible) {
            focus.requestFocus()
            keyboard?.show()
          }
        } else if (hadIme && !visible && closesWithKeyboard) {
          fluidSearchClose(currentSpec, FluidSearchCloseReason.KeyboardDismissed) { currentClose() }
        }
        hadIme = visible
      }
    }
  }
  FluidBackHandler(enabled = active && modals?.isOnScreen != true) { fluidSearchClose(spec, FluidSearchCloseReason.Back, close) }
  LaunchedEffect(active) {
    if (active) {
      focus.requestFocus()
      keyboard?.show()
    } else if (wasActive) {
      manager.clearFocus()
      keyboard?.hide()
    }
    wasActive = active
  }
  val lens = FluidMetrics.GlassButtonLens
  // Aperto il campo è alto 52 dp (F6B.15; 48 in F6B.8b, 40 prima), per i comandi da 44 e il disco di «Invia» da 44.
  val targetHeight = if (pose.compact) lens else FluidSearchFieldDefaults.BarFieldHeight
  val nativePlane = LocalFluidGlassContainer.current?.renders == true
  val motion = LocalFluidMotionPolicy.current
  val fallback = if (motion.reducedMotion) snap<Float>() else ToolbarSearchTiming
  val height = if (nativePlane) targetHeight else animateFloatAsState(targetHeight.value, fallback, label = "search height").value.dp
  // F8.87 (M-102 di Pampa Mail): col vetro di prima il viaggio del campo lo fa il campo (il piano non disegna). Una barra che
  // cambia larghezza (la lista che si stringe mentre la barra laterale si ripiega, una rotazione) lo porta **subito** al suo
  // posto, come il piano fa coi suoi vetri (D R5); viaggia solo un cambio della barra (il campo che si apre, un vicino che
  // arriva). Prima il viaggio da 334 ms ripartiva a ogni fotogramma del passaggio: il campo restava indietro di centinaia
  // di dp, usciva dal pannello della lista, la freccia della mail accanto ci passava sopra («Cer‹ la posta»), e arrivava
  // dopo il passaggio.
  val resized = rememberToolbarSearchResized(barWidthDp)
  val hasCommand = spec.composer?.beforeTrailing != null
  val hadCommand = remember { booleanArrayOf(hasCommand) }
  val changed = hadCommand[0] != hasCommand
  SideEffect { hadCommand[0] = hasCommand }
  val x = if (nativePlane) pose.left else toolbarSearchFollow(pose.left, fallback, resized || changed)
  val width = if (nativePlane) pose.width else toolbarSearchFollow(pose.width, fallback, resized || changed)
  val reading = animateFloatAsState(if (pose.compact) 0f else 1f, fallback, label = "search reading veil")
  // Il campo che nasce senza un tasto da cui allungarsi («trova», F6B.6) entra col contenuto sfocato e scalato, da 0,75
  // (R7 A6, chi nasce senza predecessore), mentre il piano fa nascere il suo vetro per lente.
  val born = remember { Animatable(if (spec.showsAtRest || motion.reducedMotion) GlassContentDefaults.EnterEnd else 0f) }
  LaunchedEffect(born) {
    if (born.value < GlassContentDefaults.EnterEnd) born.animateTo(GlassContentDefaults.EnterEnd,
      tween((GlassContentDefaults.DurationMs * GlassContentDefaults.EnterEnd * motion.specScale).roundToInt(), easing = LinearEasing))
  }
  val blurAvailable = Build.VERSION.SDK_INT >= 31
  val bornLayer = if (spec.showsAtRest) Modifier else Modifier.graphicsLayer {
    val u = born.value
    alpha = GlassContentCurves.alpha(GlassContentRole.Born, u, blurAvailable)
    scaleX = GlassContentCurves.scale(GlassContentRole.Born, u)
    scaleY = scaleX
    val radius = glassContentBlurRadiusPx(glassContentSigmaPx(GlassContentCurves.blur(GlassContentRole.Born, u) *
      GlassContentDefaults.PeakBlur, FluidSearchFieldDefaults.IconSize.toPx()))
    renderEffect = if (blurAvailable && radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
  }
  // Niente doppio invio (F6B.7): lo stesso testo non riparte subito, e il tasto che cambia faccia non risponde.
  val gate = remember { FluidSearchSubmitGate() }
  val submit = {
    if (fluidSearchSubmittable(spec) && (!fluidSearchSendsText(spec) || gate.trySubmit(spec.query))) fluidSearchSubmit(spec, close)
  }
  val activate = Modifier.fluidPressable(onClick = { toggle(true) }, role = Role.Button,
    focusShape = FluidCapsuleShape, feedback = FluidPressFeedback.Expand, haptic = FluidHapticEvent.Open)
  val target = if (active) Modifier.pointerInput(focus, keyboard) {
    // Anche il margine tra il vetro da 40 dp e il bersaglio da 48 dp riporta all'editor.
    detectTapGestures { focus.requestFocus(); keyboard?.show() }
  } else activate
  val face = toolbarSearchKeyFace(spec).takeUnless { pose.compact }
  // I gettoni (F6B.8b): il «cancella» col cursore all'inizio sceglie l'ultimo gettone, e il secondo lo toglie.
  val withTokens = spec.tokens.isNotEmpty() && !fluidSearchGrows(spec)
  val backspace = {
    val result = FluidSearchTokenRules.backspace(spec.tokens, tokens.selected)
    tokens.selected = result.selected
    if (result.changed) spec.onTokensChange?.invoke(result.tokens)
  }
  val editor: @Composable (Modifier, Boolean) -> Unit = { editorModifier, singleLine ->
    BasicTextField(
      // Con i gettoni il buffer della tastiera ha un carattere di guardia all'inizio: cancellarlo è il «cancella» a testo
      // vuoto, che la tastiera altrimenti non manda (lo stesso trucco di FluidTokenField).
      value = if (withTokens) tokenEditorValue(search.editor.value) else search.editor.value,
      onValueChange = { raw ->
        val next = if (!withTokens) raw else if (raw.text.startsWith(TokenSentinel)) tokenDraftValue(raw) else {
          backspace()
          raw
        }
        val changed = next.text != search.editor.value.text
        search.editor.value = next
        if (changed) {
          tokens.selected = null
          spec.onQueryChange(next.text)
        }
      },
      visualTransformation = if (withTokens) SearchTokenSentinelTransformation else VisualTransformation.None,
      // Con più righe il testo va a capo e il campo cresce fino a `maxLines` righe, poi scorre dentro (F6B.7).
      singleLine = singleLine,
      maxLines = spec.maxLines,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = LocalContentColor.current),
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      keyboardOptions = KeyboardOptions(imeAction = fluidSearchImeAction(spec)),
      keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }, onSend = { submit() }),
      modifier = editorModifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = prompt }
        .then(if (withTokens) Modifier.onPreviewKeyEvent { event ->
          // La tastiera fisica: «cancella» col cursore all'inizio e niente scelto nel testo.
          val start = search.editor.value.selection.let { it.collapsed && it.start == 0 }
          if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && start &&
            search.editor.value.composition == null) {
            backspace(); true
          } else false
        } else Modifier),
    )
  }
  // F6B.8b: il bersaglio è largo almeno 48 dp; la lente da 46 resta da 46, al centro (1 dp d'aria per lato, meno dei 12 fra
  // due gruppi: non tocca il bersaglio del vicino).
  val boxWidth = maxOf(width, FluidTargetMin.value)
  val boxX = x - (boxWidth - width) / 2f
  // I bersagli dei comandi a destra (F6B.8b): fino a 48 dp attorno al disegno, disgiunti; dopo il vetro fino al vicino.
  val commandTargets = toolbarSearchCommandTargets(spec, pose, face, toolbarSearchFreeEndDp(pose))
  // Alta quanto il campo aperto (52 dp, F6B.15) anche nella riga in alto da 46: il campo esce di 3 dp sopra e sotto, e il
  // bersaglio della lente da 48 di 1 dp, come i bersagli dei tasti della barra (F6B.8b).
  Box(modifier.offset(x = boxX.dp).width(boxWidth.dp)
    .requiredHeight(maxOf(FluidMetrics.TouchTarget, FluidSearchFieldDefaults.BarFieldHeight))
    .then(target), contentAlignment = Alignment.Center) {
    if (!fluidSearchGrows(spec)) {
      // Il campo di una riga: quello di F6B.6, al pixel. Il ritaglio sta sul disegno e non su un livello (F6B.8b): i
      // bersagli da 48 dp dei comandi escono di 4 dp sopra e sotto il vetro da 40, e il tocco li deve raggiungere.
      Row(Modifier.width(width.dp).height(height).fluidGlassId(ToolbarFieldId, namespace)
        .fluidGlassContentAnchor(FluidGlassContentAnchor.Start).fluidGlass(FluidGlass.Regular)
        .fluidSearchReadingSurface(LocalContentColor.current) { reading.value }.fluidDrawClip(FluidCapsuleShape), verticalAlignment = Alignment.CenterVertically) {
        val ink = LocalContentColor.current
        Row(Modifier.fillMaxSize().then(bornLayer), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.width(lens).fillMaxHeight(), contentAlignment = Alignment.Center) {
            FluidIcon(fluidSearchIcon(spec), if (pose.compact) prompt else null, size = FluidSearchFieldDefaults.IconSize, tint = ink)
          }
          // I gettoni prima del testo (F6B.8b); i primi che non ci stanno col testo si raccolgono in «+N».
          if (!pose.compact && (spec.tokens.isNotEmpty() || tokens.leaving.isNotEmpty())) {
            ToolbarSearchTokenStrip(tokens, spec, toolbarSearchTokenRoomDp(spec, pose, commandTargets), interactive = active,
              labels = SearchLabels)
          }
          // L'editor ha un solo proprietario. Il segnaposto e le azioni possono sfocarsi indipendentemente dal cursore.
          Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            // Il segnaposto entra ed esce sfocato con l'apertura, ma lascia il posto al testo subito, come in ogni campo:
            // mai due scritte nello stesso posto (F6B.6). Svuotato il testo torna fermo, come in Apple. Con i gettoni non
            // c'è (come in iOS): il campo dice già che cosa cerca.
            if (spec.query.isEmpty() && spec.tokens.isEmpty()) FluidGlassContentTransition(if (!pose.compact) prompt else null,
              contentAlignment = Alignment.CenterStart) { hint ->
              if (hint != null) ToolbarSearchPrompt(hint, ink)
            }
            if (active) editor(Modifier, spec.maxLines <= 1)
            else if (!pose.compact && spec.query.isNotEmpty()) Text(spec.query, color = ink,
              style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          CompositionLocalProvider(LocalFluidIconSize provides FluidSearchFieldDefaults.CommandIconSize) {
            ToolbarSearchFieldTrailing(spec, pose, face, active, ink, closeLabel, close, submit, gate, commandTargets) { it() }
          }
        }
      }
    } else {
      // Il campo che cresce (F6B.7): il vetro sale dal bordo opposto alla tastiera, il contenuto sta alla sua altezza
      // naturale ancorato a quel bordo, e il piano segue il vetro senza viaggio mentre cresce.
      val upward = search.occupiesBottom
      // F8.34: su una riga una capsula vera, e cresciuto gli stessi angoli (26 dp, `FluidComposerTray.FieldRadius`).
      val shape = if (pose.compact) FluidCapsuleShape else ToolbarSearchGrowingShape
      frame.radiusPx = with(density) { if (pose.compact) Float.POSITIVE_INFINITY else FluidComposerTray.FieldRadius.toPx() }
      val composer = spec.composer
      // F8.34: la riga in basso e il margine del testo, perché il centro della riga del testo stia sulla linea dei tasti.
      val line = toolbarSearchTextLine(height)
      // F8.34: il «+» del composer è un disco da 44 a 4 dp dal bordo, come il tasto a destra; chiuso in lente, l'icona.
      val plus = composer?.leading != null && !pose.compact
      val accessory = composer?.beforeTrailing?.takeUnless { pose.compact || pose.hidden }
      val folded = spec.foldsCommands(pose)
      var expanded by remember(folded) { mutableStateOf(false) }
      val rowPx = with(density) { height.roundToPx() }
      val room = with(density) { fieldRoom.toDp() }
      val extra = { growth.extra.value.coerceAtMost((fieldRoom - rowPx).coerceAtLeast(0).toFloat()) }
      Box(Modifier.width(width.dp).toolbarSearchGrowth(height, extra, upward)
        .onPlaced(frame::placed)
        .toolbarSearchOverflowTaps(upward, extra, height) { if (active) { focus.requestFocus(); keyboard?.show() } else toggle(true) }
        .fluidGlassId(ToolbarFieldId, namespace)
        .fluidGlassContentAnchor(FluidGlassContentAnchor.Start).fluidGlass(FluidGlass.Regular, shape)
        .fluidSearchReadingSurface(LocalContentColor.current, if (pose.compact) null else FluidComposerTray.FieldRadius) { reading.value }
        // Il ritaglio sul disegno, non su un livello (F6B.8b): il tocco raggiunge i bersagli da 48 dp dei comandi.
        .fluidDrawClip(shape)) {
        val ink = LocalContentColor.current
        Column(Modifier.fillMaxWidth().then(bornLayer).toolbarSearchNatural(upward, fieldRoom) { growth.report(it, rowPx) }) {
          // Il vassoio degli allegati, sopra il testo (F6B.7): quando l'app lo toglie il suo contenuto esce sfocato, poi
          // il vetro si richiude dal bordo di sopra.
          val tray = rememberLastSlot(composer?.attachments.takeUnless { pose.compact })
          // F8.34: il vassoio ha un margine solo, sopra e ai lati (6 dp, o 16 con gli allegati). F8.34b: una fila che scorre
          // fino al bordo (`fluidComposerTrayScroll`) è larga quanto il vetro e tiene da sé il margine ai lati.
          val trayRoom = remember { ToolbarSearchTrayRoom() }
          // Riservare prima una riga di scrittura. Il vassoio e i comandi ripiegati usano lo spazio restante.
          val spare = (room - toolbarSearchOneRow(height)).coerceAtLeast(0.dp)
          val commands = folded && expanded && accessory != null
          DisposableEffect(growth, commands) {
            growth.commandsOpen = commands
            onDispose { growth.commandsOpen = false }
          }
          val trayMax = if (commands) (spare - line.row).coerceAtLeast(0.dp) else spare
          FluidGlassContentTransition(tray.shown, modifier = Modifier.heightIn(max = trayMax), contentAlignment = Alignment.BottomStart) { shown ->
            if (shown) ToolbarSearchTray(trayRoom, Modifier.fillMaxWidth().padding(bottom = ToolbarSearchTrayGap)) { tray.last() }
          }
          if (folded && expanded && accessory != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = ToolbarSearchTrailingInset).height(minOf(spare, line.row)),
              verticalAlignment = Alignment.CenterVertically) {
              composer?.leading?.let { ToolbarComposerCommand(it) }
              Spacer(Modifier.weight(1f))
              ToolbarComposerCommand(accessory)
            }
          }
          Row(Modifier.fillMaxWidth().heightIn(min = line.row), verticalAlignment = Alignment.Bottom) {
            // Lo slot a sinistra (il «+»), accanto all'ultima riga; chiuso in lente, l'icona del preset. F8.34: il «+» sta a
            // 4 dp dal bordo, col centro a 26 dp come il tasto a destra (prima al centro della lente da 46: a 23 dp).
            if (folded) {
              Box(Modifier.width(ComposerEndWidth).height(line.row), contentAlignment = Alignment.Center) {
                val label = stringResource(if (expanded) R.string.fluid_composer_hide_controls else R.string.fluid_composer_show_controls)
                ToolbarComposerCommand {
                  FluidCapsuleAction(if (expanded) FluidIcons.KeyboardArrowDown else FluidIcons.MoreHoriz,
                    label, { expanded = !expanded }, size = FluidSearchFieldDefaults.ActionSize)
                }
              }
            } else if (accessory != null && !plus && pose.width < ComposerInlineWidth.value) {
              // Senza il «+» basta lo spazio che resta fuori dal bersaglio del tasto
              // finale sul bordo opposto. Anche nel vetro minimo il testo ha 48 dp.
              Spacer(Modifier.width(ToolbarSearchTrailingInset - ToolbarSearchCommandOutset.end))
            } else {
              Box(Modifier.width(if (plus) ToolbarSearchLeadingSlot else lens).height(line.row)
                .padding(start = if (plus) ToolbarSearchTrailingInset else 0.dp), contentAlignment = Alignment.Center) {
                val leading = rememberLastSlot(composer?.leading.takeUnless { pose.compact })
                FluidGlassContentTransition(leading.shown) { shown ->
                  // Il «+» da 40 dp ha il bersaglio da 48 (F6B.8b): a sinistra il bordo del vetro, a destra il testo.
                  if (shown) CompositionLocalProvider(LocalFluidTargetOutset provides ToolbarSearchCommandOutset,
                    LocalFluidIconSize provides FluidSearchFieldDefaults.CommandIconSize) { leading.last() }
                  else FluidIcon(fluidSearchIcon(spec), if (pose.compact) prompt else null, size = FluidSearchFieldDefaults.IconSize, tint = ink)
                }
              }
              if (accessory != null && plus) Spacer(Modifier.width(ToolbarSearchCommandOutset.end))
            }
            Box(Modifier.weight(1f).heightIn(min = line.row)) {
              val voice = rememberLastSlot(composer?.voiceLine.takeIf { toolbarSearchShowsVoiceLine(spec, pose) })
              // F8.34: il margine sopra e sotto il testo mette il centro della riga (e del cursore) sulla linea dei tasti, su
              // una riga e sull'ultima di più righe; prima 8 dp, e il testo stava 6,5 dp più in alto del «+».
              val padding = (line.padding - (line.row - room).coerceAtLeast(0.dp) / 2).coerceAtLeast(0.dp)
              Box(Modifier.fillMaxWidth().padding(vertical = padding)
                .toolbarSearchVoiceSwap(voice.shown), contentAlignment = Alignment.CenterStart) {
                if (spec.query.isEmpty()) FluidGlassContentTransition(if (!pose.compact) prompt else null,
                  contentAlignment = Alignment.CenterStart) { hint ->
                  if (hint != null) ToolbarSearchPrompt(hint, ink)
                }
                if (active) editor(Modifier, spec.maxLines <= 1)
                else if (!pose.compact && spec.query.isNotEmpty()) Text(spec.query, color = ink,
                  style = MaterialTheme.typography.bodyLarge, maxLines = if (accessory == null) spec.maxLines else 1, overflow = TextOverflow.Ellipsis)
              }
              // La riga della voce al posto del testo, mentre si ascolta (F6B.7): entra ed esce sfocata (R7).
              FluidGlassContentTransition(voice.shown, modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.CenterStart) { shown -> if (shown) voice.last() }
            }
            CompositionLocalProvider(LocalFluidIconSize provides FluidSearchFieldDefaults.CommandIconSize) {
              ToolbarSearchFieldTrailing(spec, pose, face, active, ink, closeLabel, close, submit, gate, commandTargets) { item ->
                Box(Modifier.height(line.row), contentAlignment = Alignment.Center) { item() }
              }
            }
          }
        }
      }
    }
  }
}

/**
 * Uno slot dell'app che c'è o non c'è (F6B.7): [shown] dice se c'è, [last] è l'ultimo contenuto dato, che resta per lo
 * strato che esce sfocato quando l'app lo toglie.
 */
@Stable
private class ToolbarSearchSlot {
  var shown by mutableStateOf(false)
  var content by mutableStateOf<(@Composable () -> Unit)?>(null)
  val last: @Composable () -> Unit = { content?.invoke() }
}

@Composable
private fun rememberLastSlot(slot: (@Composable () -> Unit)?): ToolbarSearchSlot {
  val holder = remember { ToolbarSearchSlot() }
  holder.shown = slot != null
  if (slot != null) holder.content = slot
  return holder
}

/**
 * La sagoma del campo che cresce (F6B.7). **F8.34, scelta di Alessio del 29/11/2026**: gli angoli della capsula a una riga,
 * 26 dp ([FluidComposerTray.FieldRadius]): su una riga (52 dp) è una capsula vera, e quando il campo cresce gli angoli
 * restano quelli, come in Messaggi di iOS. Fino alla F8.34 erano i 20 dp di `FluidTextFieldDefaults.MultilineRadius` (la
 * capsula del campo da 40): sul campo da 52 un rettangolo con gli angoli arrotondati, accanto ai tasti a capsula di R5.
 */
private val ToolbarSearchGrowingShape = ContinuousCornerShape(FluidComposerTray.FieldRadius)

/**
 * Lo slot del «+» del composer nel campo che cresce (F8.34): il disco da 44 dp a [ToolbarSearchTrailingInset] dal bordo,
 * come il tasto a destra, quindi col centro a 26 dp dal bordo, nel centro dell'angolo della capsula (concentrico). Prima il
 * «+» stava al centro della lente da 46 dp, a 23 dp dal bordo, e il tasto a destra a 26.
 */
private val ToolbarSearchLeadingSlot = ToolbarSearchTrailingInset + FluidSearchFieldDefaults.ActionSize

/**
 * Il margine ai lati del vassoio, in pixel, letto nella misura di prima (F8.34), per un contenuto che non scorre fino al
 * bordo; −1 finché il vassoio non si è misurato. Vedi [ToolbarSearchTray].
 */
@Stable
private class ToolbarSearchTrayRoom {
  var sidePx by mutableIntStateOf(-1)
}

/**
 * Il vassoio dentro il vetro (F6B.7, F8.27c, F8.34, F8.34b). Il margine è uno solo, sopra e ai lati:
 * [FluidComposerTray.BaseInset] (6 dp), o di più se il contenuto chiede vetro sopra di sé con [FluidComposerTray.RoomAbove]
 * (la X di una foto allegata: 16 dp). La riga si legge nella stessa misura, quindi il vassoio nasce già alto e il vetro
 * cresce una volta sola.
 *
 * - **Una fila che scorre fino al bordo** ([fluidComposerTrayScroll], F8.34b, scelta di Alessio del 29/11/2026: «come in
 *   Messaggi di iOS») si riconosce prima di misurarla (il segno è nei dati del figlio): è larga quanto il vetro e tiene da
 *   sé il margine ai lati, dentro il suo scorrimento. Mentre scorre arriva fino al bordo curvo e ci sparisce dietro (la
 *   sagoma del vetro la taglia), e da ferma sta a 16 dp come sopra. Il margine c'è **dal primo fotogramma**.
 * - **Un altro contenuto** (una fila con `horizontalScroll`, com'era prima) ha il margine fuori: la finestra comincia e
 *   finisce al margine. Il margine ai lati non si può leggere prima di misurare il contenuto (la riga viene da lui), e un
 *   contenuto si misura una volta sola: si usa quello della misura di prima, che [room] tiene, e quando la riga compare o
 *   sparisce i lati si adeguano al fotogramma dopo (F8.34).
 */
@Composable
private fun ToolbarSearchTray(room: ToolbarSearchTrayRoom, modifier: Modifier, content: @Composable () -> Unit) {
  Layout(content, modifier) { measurables, constraints ->
    val base = FluidComposerTray.BaseInset.roundToPx()
    val edge = measurables.isNotEmpty() && measurables.all { it.parentData === FluidComposerTrayEdge }
    val side = if (edge) 0 else room.sidePx.takeIf { it >= 0 } ?: base
    val child = constraints.copy(minWidth = 0, minHeight = 0).offset(horizontal = -2 * side, vertical = -base)
    val placeables = measurables.map { it.measure(child) }
    val top = placeables.maxOfOrNull { fluidComposerTrayInsetPx(it[FluidComposerTray.RoomAbove], base) } ?: base
    // Scritto qui e letto qui: se cambia, il vassoio si rimisura al fotogramma dopo coi lati nuovi (`top` non dipende dai
    // lati). La fila che scorre fino al bordo non ne ha bisogno.
    if (!edge && room.sidePx != top) room.sidePx = top
    val width = constraints.constrainWidth((placeables.maxOfOrNull { it.width } ?: 0) + 2 * side)
    val height = constraints.constrainHeight((placeables.maxOfOrNull { it.height } ?: 0) + top)
    layout(width, height) { placeables.forEach { it.placeRelative(side, top) } }
  }
}

/**
 * La riga in basso del campo che cresce e il margine sopra e sotto il testo (F8.34): [row] è l'altezza della riga dei tasti
 * (il campo a una riga, 52 dp, o di più se una riga di testo grande non ci sta con 8 dp sopra e sotto), [padding] il
 * margine che mette il centro della riga del testo al centro di [row], cioè sulla linea del «+» e del tasto a destra.
 */
@Immutable
internal data class ToolbarSearchTextLine(val row: Dp, val padding: Dp)

/**
 * [ToolbarSearchTextLine] per una riga di testo alta [line] in un campo alto [height], **in pixel interi**. Pura.
 *
 * Il margine si conta in pixel: il testo è alto la sua riga arrotondata per eccesso (come la misura il layout del testo),
 * e i due margini insieme non superano mai la riga. Con 14,5 dp arrotondati da soli, a 1× e a 3× ogni margine prendeva il
 * mezzo pixel in più: il contenuto superava la riga di un pixel, il campo a una riga «cresceva» appena compariva e il piano
 * rifaceva il viaggio del vetro (bilanci `campo-composer` ed F8.14, F8.34). Un pixel che manca sta sotto il testo: il
 * centro della riga resta entro mezzo pixel da quello dei tasti.
 */
internal fun toolbarSearchTextLine(height: Dp, line: Dp, density: Density): ToolbarSearchTextLine = with(density) {
  val row = maxOf(height, line + FluidTextFieldVerticalPadding * 2)
  val rowPx = row.roundToPx()
  val linePx = ceil(line.toPx()).toInt()
  val padPx = ((rowPx - linePx) / 2).coerceAtLeast(0)
  ToolbarSearchTextLine(row, padPx.toDp())
}

/** [ToolbarSearchTextLine] col testo del campo (`bodyLarge`, la sua interlinea con la scala dei caratteri). */
@Composable
private fun toolbarSearchTextLine(height: Dp): ToolbarSearchTextLine {
  val style = MaterialTheme.typography.bodyLarge
  val density = LocalDensity.current
  val line = with(density) {
    when {
      style.lineHeight.isSp -> style.lineHeight.toDp()
      style.fontSize.isSp -> (style.fontSize * ToolbarSearchFallbackLeading).toDp()
      else -> ToolbarSearchFallbackLine
    }
  }
  return toolbarSearchTextLine(height, line, density)
}

/**
 * R39-AC · Quanto e' alto il campo che cresce con **una** riga di testo, in un campo alto [height]: la riga in basso
 * ([ToolbarSearchTextLine.row]), o di piu' se il testo con la sua aria non ci sta. Col testo grande Android ingrandisce le
 * misure in modo non lineare, e il testo tiene la proporzione fra interlinea e corpo invece di ingrandire l'interlinea da sola
 * (al 200%: 40 dp, non 36): 4 dp che in una finestra stretta tagliavano la riga.
 */
@Composable
private fun toolbarSearchOneRow(height: Dp): Dp {
  val line = toolbarSearchTextLine(height)
  val style = MaterialTheme.typography.bodyLarge
  val density = LocalDensity.current
  if (density.fontScale <= NonLinearFontScale || !style.lineHeight.isSp || !style.fontSize.isSp) return line.row
  return with(density) {
    val text = ceil((style.fontSize.toPx() * (style.lineHeight.value / style.fontSize.value)) - 0.01f).toInt()
    maxOf(line.row, line.padding * 2 + text.toDp())
  }
}

/** Da questa scala in su Compose ingrandisce il testo in modo non lineare. */
private const val NonLinearFontScale = 1.05f

/** Un tema senza interlinea: un'interlinea normale (1,35 volte il corpo), o 24 dp senza nemmeno il corpo. */
private const val ToolbarSearchFallbackLeading = 1.35f
private val ToolbarSearchFallbackLine = 24.dp

/**
 * Lo spazio fra il vassoio e la riga del testo (F6B.8b): 4 dp, perché il bersaglio da 48 di una pillola da 40 (4 dp sotto) e
 * quello del «+» da 44 (2 dp sopra, dentro la riga da 48) non si tocchino. Il campo cresce di quanto serve (scelta di Alessio
 * del 23 novembre 2026).
 */
private val ToolbarSearchTrayGap = 4.dp

// Un comando di 44 dp a 4 dp dal bordo, con il bersaglio di 48 dp che sporge di 2 dp verso
// il testo. Anche il cursore e la bozza hanno almeno 48 dp fra i due bersagli.
private val ComposerEndWidth = ToolbarSearchLeadingSlot + ToolbarSearchCommandOutset.start
private val ComposerCompactWidth = ComposerEndWidth * 2 + FluidTargetMin
private val ComposerInlineWidth = ComposerCompactWidth + FluidTargetMin

private fun FluidSearchSpec.foldsCommands(pose: ToolbarSearchPose): Boolean =
  !pose.compact && !pose.hidden && composer?.beforeTrailing != null &&
    pose.width < (if (composer.leading == null) ComposerCompactWidth else ComposerInlineWidth).value

@Composable
private fun ToolbarComposerCommand(content: @Composable () -> Unit) {
  Box(Modifier.size(FluidTargetMin).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
    CompositionLocalProvider(LocalFluidTargetOutset provides ToolbarSearchCommandOutset,
      LocalFluidIconSize provides FluidSearchFieldDefaults.CommandIconSize) { content() }
  }
}

/**
 * I comandi a destra del campo (F6B.6, F6B.7): gli ambiti, il cerchio che svuota, «3/12» con le frecce e il tasto a
 * destra a stati. [slot] posa ogni comando: nel campo che cresce stanno in fondo, accanto all'ultima riga.
 */
@Composable
private fun RowScope.ToolbarSearchFieldTrailing(
  spec: FluidSearchSpec, pose: ToolbarSearchPose, face: ToolbarSearchKeyFace?, active: Boolean, ink: Color,
  closeLabel: String, close: () -> Unit, submit: () -> Unit, gate: FluidSearchSubmitGate,
  targets: ToolbarSearchCommandTargets,
  slot: @Composable (@Composable () -> Unit) -> Unit,
) {
  val lens = FluidMetrics.GlassButtonLens
  val actionSize = FluidSearchFieldDefaults.ActionSize
  val parts = toolbarSearchFieldParts(spec, pose.width)
  val base = when {
    spec.composer?.beforeTrailing == null -> lens + actionSize * 2
    spec.foldsCommands(pose) -> ComposerCompactWidth
    else -> ComposerInlineWidth
  }
  val scopeBudget = (pose.width.dp - base - (if (parts.clear) FluidSearchFieldDefaults.ClearSize else 0.dp) -
    if (parts.navigation) actionSize * 2 + ToolbarSearchCounterRoomDp.dp else 0.dp).coerceAtLeast(0.dp)
  if (active && spec.scopes != null) slot {
    Box(Modifier.widthIn(max = minOf((pose.width / 3f).dp, scopeBudget)).horizontalScroll(rememberScrollState())) { spec.scopes.invoke() }
  }
  // Il cerchio da 17 dp nel posto di un comando da 40, col bersaglio da 48 (F6B.8b).
  if (parts.clear) slot {
    SearchClearButton(LocalFluidLabels.current.clear, outset = targets.clear) { spec.onQueryChange("") }
  }
  val navigation = spec.navigation
  if (parts.navigation && navigation != null) slot {
    // «3/12» e le frecce dentro il campo, come FluidSearchField; il contatore è un'area viva (F6B.6, «trova»).
    Row(verticalAlignment = Alignment.CenterVertically) {
      SearchCounter(spec.query, navigation, SearchLabels, color = ink)
      CompositionLocalProvider(LocalFluidTargetOutset provides targets.previous) {
        FluidCapsuleAction(FluidIcons.KeyboardArrowUp, SearchLabels.previous, navigation.onPrevious,
          enabled = navigation.total > 0, tint = ink, size = actionSize)
      }
      CompositionLocalProvider(LocalFluidTargetOutset provides targets.next) {
        FluidCapsuleAction(FluidIcons.KeyboardArrowDown, SearchLabels.next, navigation.onNext,
          enabled = navigation.total > 0, tint = ink, size = actionSize)
      }
    }
  }
  // A riposo il campo disteso conserva il comando. Nessuna copia in uscita quando si
  // chiude in lente. Il contenuto consuma per primo il tocco, il posto vuoto o disabilitato
  // lo ferma prima che la pressione del campo sottostante gli dia il fuoco.
  val beforeTrailing = spec.composer?.beforeTrailing
  if (spec.foldsCommands(pose)) {
    if (face != null) Spacer(Modifier.width(ToolbarSearchCommandOutset.start))
  } else if (beforeTrailing != null && !pose.compact && !pose.hidden) slot {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (parts.navigation || parts.clear) Spacer(Modifier.width(ToolbarSearchCommandOutset.end))
      ToolbarComposerCommand(beforeTrailing)
      if (face != null) Spacer(Modifier.width(ToolbarSearchCommandOutset.start))
    }
  }
  // Un tasto solo: la X, «Invia», il microfono o lo stop; le facce si scambiano sfocate sulla stessa sagoma (R7).
  slot {
    CompositionLocalProvider(LocalFluidTargetOutset provides targets.key) {
      FluidGlassContentTransition(face) { shown ->
        ToolbarSearchTrailingKey(spec, shown, active, ink, closeLabel, close, submit, gate)
      }
    }
  }
  // L'aria fra l'ultimo comando e il bordo del vetro (F6B.8b).
  Spacer(Modifier.width(ToolbarSearchTrailingInset))
}

/** Una faccia del tasto a destra (F6B.6, F6B.7). Il microfono e lo stop non rispondono subito dopo un invio. */
@Composable
private fun ToolbarSearchTrailingKey(
  spec: FluidSearchSpec, face: ToolbarSearchKeyFace?, active: Boolean, ink: Color, closeLabel: String,
  close: () -> Unit, submit: () -> Unit, gate: FluidSearchSubmitGate,
) {
  val actionSize = FluidSearchFieldDefaults.ActionSize
  val trailing = spec.trailing
  when (face) {
    // M-144 (R36): la ✕ lo dice all'app (`onCloseClick`) prima di chiudere; la tastiera, Indietro e l'invio no.
    ToolbarSearchKeyFace.Close ->
      if (active) FluidCapsuleAction(FluidIcons.Close, closeLabel, { fluidSearchCloseKey(spec, close) }, size = actionSize, tint = ink)
      else Box(Modifier.size(actionSize), contentAlignment = Alignment.Center) {
        FluidIcon(FluidIcons.Close, null, size = FluidSearchFieldDefaults.CommandIconSize, tint = ink)
      }
    // Il microfono del composer invia anche a riposo, con una bozza; «Invia» della ricerca solo a campo aperto.
    ToolbarSearchKeyFace.Send -> SearchSendButton(SearchLabels.send,
      if (active || trailing.kind == FluidSearchTrailingKind.Voice || spec.hasLiveQuery && spec.composer != null) submit else null,
      sending = trailing.sending, stateful = trailing != FluidSearchTrailing.Send)
    ToolbarSearchKeyFace.Voice -> FluidCapsuleAction(FluidIcons.Mic, trailing.voiceLabel ?: SearchLabels.dictate,
      { if (gate.tapAllowed()) trailing.onVoice?.invoke() }, size = actionSize, tint = ink)
    ToolbarSearchKeyFace.Stop -> FluidCapsuleAction(trailing.stopIcon ?: FluidIcons.Filled.Stop,
      trailing.stopLabel ?: SearchLabels.stop, { if (gate.tapAllowed()) trailing.onStop?.invoke() }, size = actionSize, tint = ink)
    null -> Unit
  }
}

/**
 * I tocchi sulla parte del vetro che sborda dalla riga (F6B.7): il genitore ne conosce solo la riga, quindi un tocco sopra
 * (o sotto) di lei, fuori dall'editor e dai tasti, apre il campo o rimette il cursore. Dentro la riga il tocco resta della
 * scatola del campo, con la sua pressione.
 */
@Composable
private fun Modifier.toolbarSearchOverflowTaps(upward: Boolean, extraPx: () -> Float, base: Dp, onTap: () -> Unit): Modifier {
  val tap by rememberUpdatedState(onTap)
  return pointerInput(upward, base) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = true)
      val extra = extraPx()
      val inOverflow = if (upward) down.position.y < extra else down.position.y > base.toPx()
      if (!inOverflow) return@awaitEachGesture
      down.consume()
      val up = waitForUpOrCancellation() ?: return@awaitEachGesture
      up.consume()
      tap()
    }
  }
}

/**
 * Il testo che lascia il posto alla riga della voce e torna (F6B.7): lo scambio sfocato di R7 sullo strato del testo,
 * con le curve del contenuto ([GlassContentCurves]). L'editor resta nella composizione, col suo fuoco. La prima posa non
 * anima; con il movimento ridotto il cambio è di colpo.
 */
@Composable
private fun Modifier.toolbarSearchVoiceSwap(voice: Boolean): Modifier {
  val policy = LocalFluidMotionPolicy.current
  val phase = remember { Animatable(if (voice) GlassContentDefaults.ExitEnd else GlassContentDefaults.EnterEnd) }
  val first = remember { booleanArrayOf(true) }
  LaunchedEffect(voice, policy.reducedMotion) {
    val end = if (voice) GlassContentDefaults.ExitEnd else GlassContentDefaults.EnterEnd
    if (first[0] || policy.reducedMotion) {
      first[0] = false
      phase.snapTo(end)
      return@LaunchedEffect
    }
    phase.snapTo(0f)
    phase.animateTo(end, tween((GlassContentDefaults.DurationMs * end * policy.specScale).roundToInt(), easing = LinearEasing))
  }
  val blurAvailable = Build.VERSION.SDK_INT >= 31
  return graphicsLayer {
    val u = phase.value
    val role = if (voice) GlassContentRole.Exit else GlassContentRole.Enter
    alpha = if (voice && u >= GlassContentDefaults.ExitEnd) 0f else GlassContentCurves.alpha(role, u, blurAvailable)
    scaleX = GlassContentCurves.scale(role, u)
    scaleY = scaleX
    val radius = glassContentBlurRadiusPx(glassContentSigmaPx(GlassContentCurves.blur(role, u) *
      GlassContentDefaults.PeakBlur, GlassContentDefaults.BlurReference.toPx()))
    renderEffect = if (blurAvailable && radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
  }
}

/**
 * «Invia» nel campo della barra: il tasto di tutto il sistema ([FluidSendKey], pubblico da F9.16c perché lo usi anche un
 * campo che vive fuori dalla barra, come la superficie «Chiedi ad Aria»). Senza [onClick] è solo la faccia.
 */
@Composable
private fun SearchSendButton(
  label: String, onClick: (() -> Unit)?, sending: FluidActionState = FluidActionState.Idle, stateful: Boolean = false,
) = FluidSendKey(label, onClick, sending = sending, stateful = stateful)

/**
 * Il contenuto del campo che se ne va (F6B.6): la sua ultima posa aperta e la sua dichiarazione. [withLens] falso quando
 * il campo resta e torna lente: la lente è ancora la sua, escono solo parola e tasti.
 */
internal class ToolbarSearchGhostState(
  val serial: Int, val pose: ToolbarSearchPose, val spec: FluidSearchSpec, val withLens: Boolean = true,
  /** (F6B.7) quanto il vetro del campo che cresce superava la riga, in px: il testo esce con tutte le sue righe. */
  val extraPx: Float = 0f,
)

/**
 * Chi tiene il fantasma del contenuto del campo (F6B.6). Il piano registra il contenuto alla larghezza del layout, che
 * salta subito all'arrivo: senza fantasma ciò che esce sparirebbe in un fotogramma. Due casi:
 * - il campo che a riposo non c'è («trova») esce dalla composizione e il suo vetro svanisce per lente: tutto il
 *   contenuto esce sfocato dal fantasma;
 * - il campo aperto che si chiude in una lente: la lente resta nel campo, che si stringe, e parola, segnaposto e tasti
 *   escono sfocati dove stavano, ritagliati sul vetro che si stringe (R7, chi esce).
 * Si aggiorna in composizione, come la memoria della barra.
 */
@Stable
internal class ToolbarSearchLeaving {
  private var shown: ToolbarSearchGhostState? = null
  private var serial = 0
  var ghost by mutableStateOf<ToolbarSearchGhostState?>(null)
    private set

  fun track(pose: ToolbarSearchPose, spec: FluidSearchSpec, animate: Boolean, extraPx: Float = 0f) {
    val last = shown
    if (pose.hidden) {
      shown = null
      if (last != null && animate) ghost = ToolbarSearchGhostState(++serial, last.pose, last.spec, extraPx = last.extraPx)
      return
    }
    shown = ToolbarSearchGhostState(0, pose, spec, extraPx = extraPx)
    val current = ghost
    when {
      last != null && last.spec.active && !last.pose.compact && !spec.active && pose.compact ->
        ghost = if (animate) ToolbarSearchGhostState(++serial, last.pose, last.spec, withLens = false, extraPx = last.extraPx) else null
      // Riaperto mentre usciva: il campo vero riprende.
      current != null && (current.withLens || !pose.compact) -> ghost = null
    }
  }

  fun finish(done: ToolbarSearchGhostState) {
    if (ghost === done) ghost = null
  }
}

/**
 * F8.109 (M-113 di Pampa Mail) · Il segnaposto di un campo di ricerca della barra. Il campo e' alto quanto la barra e il
 * segnaposto sta su una riga; col testo grande (200%) «Cerca nella posta» diventava «Cerca nel…», che non dice piu' dove
 * si cerca. Ora la scritta **si rimpicciolisce finche' sta intera**, a mezzi punti, ma mai sotto la misura che ha col
 * testo al 100% (`bodyLarge`, 17 sp nella tipografia Fluid); se nemmeno li' ci sta, i puntini come prima. Al 100% non
 * cambia niente.
 *
 * Perche' cosi': il campo non cresce in altezza (la barra resta quella, come le barre di iOS, che col testo grande non
 * si allargano oltre un tetto), una scritta che scorre da sola non si legge, e il segnaposto e' un suggerimento, non il
 * testo che si scrive: quello resta alla misura scelta. Un segnaposto piu' corto lo sceglie l'app (`FluidSearchSpec`). Lo
 * stesso fa l'engine con le voci del segmentato (R5).
 */
@Composable
internal fun ToolbarSearchPrompt(text: String, color: Color) {
  val style = MaterialTheme.typography.bodyLarge
  val density = LocalDensity.current
  val autoSize = remember(style.fontSize, density) { toolbarSearchPromptAutoSize(style.fontSize, density) }
  Text(text, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = autoSize)
}

/**
 * Fin dove si rimpicciolisce il segnaposto: dal corpo [fontSize] alla stessa misura col testo al 100%, a mezzi punti.
 * Nullo quando non c'e' niente da rimpicciolire (testo al 100% o meno, o un corpo senza misura).
 */
internal fun toolbarSearchPromptAutoSize(fontSize: TextUnit, density: Density): TextAutoSize? {
  if (!fontSize.isSp) return null
  // La misura del 100% in sp di adesso: 17 sp al 100% sono 17 dp, riportati alla scala del testo di adesso (anche quella
  // non lineare di Android 14).
  val floor = with(density) { fontSize.value.dp.toSp() }
  if (floor.value >= fontSize.value - ToolbarSearchPromptStep.value) return null
  return TextAutoSize.StepBased(minFontSize = floor, maxFontSize = fontSize, stepSize = ToolbarSearchPromptStep)
}

private val ToolbarSearchPromptStep = 0.5.sp

@Composable
private fun ToolbarSearchGhost(ghost: ToolbarSearchGhostState, namespace: FluidGlassNamespace, upward: Boolean, finished: () -> Unit) {
  val phase = remember { Animatable(0f) }
  val scale = LocalFluidMotionPolicy.current.specScale
  LaunchedEffect(phase) {
    phase.animateTo(GlassContentDefaults.ExitEnd,
      tween((GlassContentDefaults.DurationMs * GlassContentDefaults.ExitEnd * scale).roundToInt(), easing = LinearEasing))
    finished()
  }
  val spec = ghost.spec
  val pose = ghost.pose
  val plane = LocalFluidGlassContainer.current
  val qualified = remember(namespace) { FluidGlassQualifiedId(namespace, ToolbarFieldId) }
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val ink = LocalContentColor.current
  val blurAvailable = Build.VERSION.SDK_INT >= 31
  val purposeSearch = spec.purpose == FluidSearchPurpose.Search
  val prompt = fluidSearchPresetPrompt(spec, SearchLabels) ?: if (purposeSearch) SearchLabels.search else LocalFluidLabels.current.message
  val lens = FluidMetrics.GlassButtonLens
  val actionSize = FluidSearchFieldDefaults.ActionSize
  Box(Modifier.offset(x = pose.left.dp).width(pose.width.dp)
    .requiredHeight(maxOf(FluidMetrics.TouchTarget, FluidSearchFieldDefaults.BarFieldHeight)).clearAndSetSemantics { }
    .drawWithContent {
      // Il contenuto resta dentro il vetro che svanisce (la sagoma in volo del campo), come le facce della barra.
      val bounds = if (rtl) null else plane?.flightOf(qualified)?.bounds
      if (bounds == null) drawContent()
      else {
        val left = pose.left.dp.toPx()
        clipRect(left = bounds.left - left, right = bounds.right - left) { this@drawWithContent.drawContent() }
      }
    }
    .graphicsLayer {
      val u = phase.value
      alpha = GlassContentCurves.alpha(GlassContentRole.Exit, u, blurAvailable)
      scaleX = GlassContentCurves.scale(GlassContentRole.Exit, u)
      scaleY = scaleX
      val radius = glassContentBlurRadiusPx(glassContentSigmaPx(GlassContentCurves.blur(GlassContentRole.Exit, u) *
        GlassContentDefaults.PeakBlur, FluidSearchFieldDefaults.IconSize.toPx()))
      renderEffect = if (blurAvailable && radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
    }, contentAlignment = Alignment.CenterStart) {
    // Il campo che cresceva esce con tutte le sue righe, ancorate al bordo dalla parte della tastiera (F6B.7).
    val grew = ghost.extraPx > 0.5f
    val rowHeight = FluidSearchFieldDefaults.BarFieldHeight
    // F8.34: il testo esce dove stava, col centro della riga sulla linea dei tasti.
    val line = toolbarSearchTextLine(rowHeight)
    Row(Modifier.fillMaxWidth().then(if (grew) Modifier.toolbarSearchGrowth(rowHeight, { ghost.extraPx }, upward)
      else Modifier.height(rowHeight)), verticalAlignment = if (grew) Alignment.Bottom else Alignment.CenterVertically) {
      Box(Modifier.width(lens).height(rowHeight), contentAlignment = Alignment.Center) {
        if (ghost.withLens) FluidIcon(fluidSearchIcon(spec), null, size = FluidSearchFieldDefaults.IconSize, tint = ink)
      }
      // I gettoni escono con la parola (F6B.8b), fermi dove stavano.
      if (!grew && spec.tokens.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
        val icons = spec.filters?.filters.orEmpty().associate { it.id to it.icon }
        for (token in spec.tokens) {
          FluidSearchTokenCapsule(token.label, icons[token.id], selected = false)
          Spacer(Modifier.width(FluidSearchTokenDefaults.Gap))
        }
        Spacer(Modifier.width(FluidSearchTokenDefaults.TextGap - FluidSearchTokenDefaults.Gap))
      }
      Box(Modifier.weight(1f).then(if (grew) Modifier.padding(vertical = line.padding) else Modifier),
        contentAlignment = Alignment.CenterStart) {
        val shownPrompt = spec.query.isEmpty() && (spec.tokens.isEmpty() || grew)
        if (shownPrompt) ToolbarSearchPrompt(prompt, ink)
        else Text(spec.query, color = ink, style = MaterialTheme.typography.bodyLarge,
          maxLines = if (grew) spec.maxLines else 1, overflow = TextOverflow.Ellipsis)
      }
      val parts = toolbarSearchFieldParts(spec, pose.width)
      if (parts.clear) Box(Modifier.size(FluidSearchFieldDefaults.ClearSize), contentAlignment = Alignment.Center) {
        SearchClearButton(LocalFluidLabels.current.clear) { }
      }
      val navigation = spec.navigation
      if (parts.navigation && navigation != null) {
        SearchCounter(spec.query, navigation, SearchLabels, color = ink)
        for (icon in listOf(FluidIcons.KeyboardArrowUp, FluidIcons.KeyboardArrowDown)) {
          Box(Modifier.size(actionSize), contentAlignment = Alignment.Center) {
            FluidIcon(icon, null, size = FluidSearchFieldDefaults.CommandIconSize,
              tint = if (navigation.total > 0) ink else ink.copy(alpha = ink.alpha * FluidToolbarDefaults.DisabledAlpha))
          }
        }
      }
      when (val face = toolbarSearchKeyFace(spec)) {
        ToolbarSearchKeyFace.Send -> SearchSendButton(SearchLabels.send, null).also { Spacer(Modifier.width(ToolbarSearchTrailingInset)) }
        else -> Box(Modifier.size(actionSize), contentAlignment = Alignment.Center) {
          val icon = when (face) {
            ToolbarSearchKeyFace.Voice -> FluidIcons.Mic
            ToolbarSearchKeyFace.Stop -> spec.trailing.stopIcon ?: FluidIcons.Filled.Stop
            else -> FluidIcons.Close
          }
          FluidIcon(icon, null, size = FluidSearchFieldDefaults.CommandIconSize, tint = ink)
        }.also { Spacer(Modifier.width(ToolbarSearchTrailingInset)) }
      }
    }
  }
}

/** La chiave dell'elemento della lista che porta il campo. */
internal const val FluidToolbarSearchItemKey = "fluid:toolbar-search"

/** La sede principale conserva lo stesso editor durante il ritiro della testata. */
@Composable
internal fun FluidToolbarSearchSlot(
  spec: FluidSearchSpec,
  site: FluidToolbarSearchSite,
  modifier: Modifier = Modifier,
  pinned: FluidToolbarMinimizeState? = null,
  pinnedBackdrop: GlassBackdropState? = null,
) {
  if (!fluidToolbarSearchSits(spec, site)) return
  FluidToolbarPrincipalSearch(spec, modifier, pinned, pinnedBackdrop ?: currentGlassBackdrop())
}

/** Solo nell'ultimo tratto il campo è abbastanza vicino alla fascia da rifrangerla (R5 V5). */
internal const val FluidSearchPinGlassPhase = 0.86f

internal fun fluidToolbarSearchGlassProgress(progress: Float): Float =
  smoothStep(((progress - FluidSearchPinGlassPhase) / (1f - FluidSearchPinGlassPhase)).coerceIn(0f, 1f))

/** Il materiale è sotto l'editor e cambia senza ricreare la sua selezione o la sessione dell'IME. */
@Composable
private fun FluidToolbarPrincipalSearch(
  spec: FluidSearchSpec,
  modifier: Modifier,
  pinned: FluidToolbarMinimizeState?,
  backdrop: GlassBackdropState,
) {
  val scheme = MaterialTheme.colorScheme
  val toggle = requireNotNull(spec.onActiveChange)
  val active = spec.active
  val collapsible = spec.behavior == FluidSearchBehavior.CollapseToButton
  val open = !collapsible || active
  val request = remember { FocusRequester() }
  val searching = spec.purpose == FluidSearchPurpose.Search
  val prompt = fluidSearchPresetPrompt(spec, SearchLabels) ?: if (searching) SearchLabels.search else LocalFluidLabels.current.message
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  var wasActive by remember { mutableStateOf(active) }
  LaunchedEffect(active) {
    if (active) {
      request.requestFocus()
      keyboard?.show()
    } else if (wasActive) {
      focus.clearFocus()
      keyboard?.hide()
    }
    wasActive = active
  }
  fun close() {
    focus.clearFocus()
    keyboard?.hide()
    toggle(false)
  }
  FluidBackHandler(enabled = active) { fluidSearchClose(spec, FluidSearchCloseReason.Back) { close() } }

  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val expansion = animateFloatAsState(
    targetValue = if (open) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.standard(),
    label = "principal search expansion",
  )
  val width = if (!collapsible) Modifier.fillMaxWidth() else Modifier.layout { measurable, constraints ->
    val closed = FluidMetrics.GlassButtonLens.roundToPx()
    val full = if (constraints.hasBoundedWidth) constraints.maxWidth else FluidSearchFieldDefaults.ExpandedFallbackWidth.roundToPx()
    val px = fluidSearchWidth(closed, full, expansion.value).coerceIn(constraints.minWidth, constraints.maxWidth)
    val child = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
    layout(child.width, child.height) { child.placeRelative(0, 0) }
  }

  val ink = rememberGlassInk()
  val glassVisible by remember(pinned) { derivedStateOf { (pinned?.progress ?: 0f) > FluidSearchPinGlassPhase } }
  // I gettoni anche qui (F6B.15): lo stesso modello e lo stesso viaggio del campo della barra; la fila sta sotto il campo.
  val fieldTokens = rememberFluidSearchFieldTokens(spec, open = active)
  var fieldWidthDp by remember { mutableFloatStateOf(0f) }
  val density = LocalDensity.current
  FluidSearchFieldTokensFrame(fieldTokens, spec, modifier.then(width), below = { if (active) spec.suggestions?.invoke() }) {
    Box(
      Modifier.fillMaxWidth()
        .heightIn(min = if (open) FluidSearchFieldDefaults.BarFieldHeight else FluidMetrics.GlassButtonLens)
        .pointerInput(Unit) { detectTapGestures { } }
        .then(if (open) Modifier else Modifier.fluidPressable(
          onClick = { toggle(true) },
          role = Role.Button,
          focusShape = FluidCapsuleShape,
          feedback = FluidPressFeedback.Expand,
          haptic = FluidHapticEvent.Open,
        )),
    ) {
      Box(
        Modifier.matchParentSize()
          .graphicsLayer { alpha = 1f - fluidToolbarSearchGlassProgress((pinned?.progress ?: 0f)) }
          .background(scheme.surfaceContainerHighest, FluidCapsuleShape),
      )
      if (glassVisible) Box(
        Modifier.matchParentSize()
          .graphicsLayer { alpha = fluidToolbarSearchGlassProgress((pinned?.progress ?: 0f)) }
          .fluidFloatingGlass(backdrop, onPhoto = false, ink = ink),
      )
      GlassInkContent(ink, LocalContentColor.current) {
        val colors = MaterialTheme.colorScheme
        Row(
          Modifier.fillMaxWidth().heightIn(min = if (open) FluidSearchFieldDefaults.BarFieldHeight else FluidMetrics.GlassButtonLens).clip(FluidCapsuleShape)
            .onSizeChanged { fieldWidthDp = with(density) { it.width.toDp().value } },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FluidIcon(
            fluidSearchIcon(spec),
            contentDescription = prompt.takeUnless { open },
            modifier = Modifier.padding(start = FluidSearchFieldDefaults.IconInset).size(FluidSearchFieldDefaults.IconSize),
            tint = colors.onSurfaceVariant,
          )
          // I gettoni prima del testo (F6B.15, come nella barra): quelli che non ci stanno col testo si raccolgono in «+N».
          if (open && (spec.tokens.isNotEmpty() || fieldTokens.stage.leaving.isNotEmpty())) {
            Spacer(Modifier.width(10.dp))
            val commands = FluidSearchFieldDefaults.ActionSize.value * (1 + (if (spec.query.isNotEmpty()) 1 else 0) +
              (if (spec.navigation != null) 2 else 0)) + (if (spec.navigation != null) ToolbarSearchCounterRoomDp else 0f)
            ToolbarSearchTokenStrip(fieldTokens.stage, spec, fluidSearchFieldTokenRoomDp(fieldWidthDp,
              (FluidSearchFieldDefaults.IconInset + FluidSearchFieldDefaults.IconSize).value + 10f, commands),
              interactive = active, labels = SearchLabels)
          }
          if (open || expansion.value > 0.001f) {
            FluidSearchTokenEditor(
              spec = spec,
              stage = fieldTokens.stage,
              modifier = Modifier.weight(1f).focusRequester(request).onFocusChanged { if (it.isFocused && !active) toggle(true) }
                .padding(horizontal = if (spec.tokens.isNotEmpty()) 0.dp else 10.dp)
                .padding(end = if (spec.tokens.isNotEmpty()) 10.dp else 0.dp)
                .graphicsLayer { alpha = fluidSearchContentAlpha(expansion.value) },
              textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
              singleLine = spec.maxLines <= 1,
              maxLines = spec.maxLines,
              cursor = colors.primary,
              keyboardOptions = KeyboardOptions(imeAction = fluidSearchImeAction(spec)),
              keyboardActions = KeyboardActions(onSearch = { fluidSearchSubmit(spec) { close() } },
                onDone = { fluidSearchSubmit(spec) { close() } }, onSend = { fluidSearchSubmit(spec) { close() } }),
              decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                  // Con dei gettoni il segnaposto non c'è, come in iOS: il campo dice già che cosa cerca.
                  if (spec.query.isEmpty() && spec.tokens.isEmpty()) ToolbarSearchPrompt(prompt, colors.onSurfaceVariant)
                  inner()
                }
              },
            )
            if (active) spec.scopes?.invoke()
            if (open && spec.query.isNotEmpty() && spec.trailing.kind == FluidSearchTrailingKind.Clear) Box(Modifier.size(FluidSearchFieldDefaults.ActionSize),
              contentAlignment = Alignment.Center) { SearchClearButton(LocalFluidLabels.current.clear) { spec.onQueryChange("") } }
            val navigation = spec.navigation
            if (active && navigation != null) {
              // «3/12» e le frecce (F6B.6), come nel campo della barra.
              SearchCounter(spec.query, navigation, SearchLabels)
              FluidCapsuleAction(FluidIcons.KeyboardArrowUp, SearchLabels.previous, navigation.onPrevious,
                enabled = navigation.total > 0, size = FluidSearchFieldDefaults.ActionSize)
              FluidCapsuleAction(FluidIcons.KeyboardArrowDown, SearchLabels.next, navigation.onNext,
                enabled = navigation.total > 0, size = FluidSearchFieldDefaults.ActionSize)
            }
            if (active) {
              if (fluidSearchCanSend(spec)) SearchSendButton(SearchLabels.send, onClick = { fluidSearchSubmit(spec) { close() } })
              else FluidCapsuleAction(
                // M-144 (R36): la ✕, e solo lei, lo dice all'app prima di chiudere.
                icon = FluidIcons.Close, contentDescription = SearchLabels.close, onClick = { fluidSearchCloseKey(spec) { close() } },
                size = FluidSearchFieldDefaults.ActionSize,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Il campo come elemento della lista di una schermata, sotto il titolo grande: la forma di [FluidToolbarSearchSlot] per
 * [FluidToolbarSearchSite.UnderTitle]. Niente se [spec] è null o se il campo sta altrove.
 */
internal fun LazyListScope.fluidToolbarSearchItem(spec: FluidSearchSpec?) {
  if (spec == null || !fluidToolbarSearchSits(spec, FluidToolbarSearchSite.UnderTitle)) return
  item(key = FluidToolbarSearchItemKey, contentType = FluidToolbarSearchItemKey) {
    FluidToolbarSearchSlot(spec, FluidToolbarSearchSite.UnderTitle)
  }
}

/**
 * F8.87 (M-102 di Pampa Mail) · Se la riga della barra è cambiata di larghezza dall'ultima composizione ([barWidthDp], in dp):
 * il campo allora segue il riquadro senza viaggio, come i vetri del piano quando il contenitore riceve vincoli nuovi (D R5).
 */
@Composable
private fun rememberToolbarSearchResized(barWidthDp: Float): Boolean {
  val last = remember { floatArrayOf(barWidthDp) }
  val resized = last[0] != barWidthDp
  SideEffect { last[0] = barWidthDp }
  return resized
}

/**
 * F8.87 (M-102 di Pampa Mail) · Un numero del campo col vetro di prima (dove sta, quanto è largo): [target] subito quando la
 * barra cambia solo larghezza ([resized]), un viaggio con [spec] quando cambia la barra. Il viaggio è uno **scarto che torna
 * a zero attorno al posto d'arrivo**: se la barra cambia larghezza a metà viaggio, il campo la segue e il viaggio continua.
 * Fino alla F8.87 era un `animateFloatAsState` sul numero intero, che ripartiva da capo a ogni fotogramma di una barra che si
 * stringe e restava indietro di tutta la corsa.
 */
@Composable
private fun toolbarSearchFollow(target: Float, spec: AnimationSpec<Float>, resized: Boolean): Float {
  val follow = remember { ToolbarSearchFollow(target) }
  follow.update(target, resized)
  LaunchedEffect(follow, follow.trip) {
    if (follow.trip == 0) return@LaunchedEffect
    follow.gap.snapTo(follow.start)
    follow.started()
    follow.gap.animateTo(0f, spec)
  }
  return follow.target + follow.shownGap()
}

/** Lo stato di [toolbarSearchFollow]: il posto d'arrivo, lo scarto in viaggio e il viaggio di adesso. Non è uno stato. */
private class ToolbarSearchFollow(var target: Float) {
  val gap = Animatable(0f)

  /** Il viaggio di adesso: cambia quando ne parte uno, ed è la chiave dell'effetto che lo fa. */
  var trip = 0
    private set

  /** Lo scarto da cui parte il viaggio di adesso. */
  var start = 0f
    private set

  /** Lo scarto da mostrare dal cambio al primo passo dell'effetto, nella stessa composizione: il campo non salta. */
  private var held: Float? = null

  fun shownGap(): Float {
    // R40-B4a · M-200: leggi sempre `gap.value` anche mentre `held` è attivo. Con `held ?: gap.value`, se una
    // seconda ricomposizione nello stesso fotogramma (es. `BoxWithConstraints` dopo un cambio simultaneo di larghezza
    // e titolo/scala testo) rileggeva `shownGap()` prima di `started()`, `gap.value` veniva saltato per short-circuit
    // e Compose smetteva di osservare `gap`, lasciando il campo congelato alla larghezza di partenza.
    val live = gap.value
    return held ?: live
  }

  fun update(to: Float, resized: Boolean) {
    if (to == target) return
    if (!resized) {
      // Un cambio della barra: si parte da dove il campo si vede adesso.
      start = target + shownGap() - to
      held = start
      trip++
    }
    target = to
  }

  fun started() {
    held = null
  }
}
