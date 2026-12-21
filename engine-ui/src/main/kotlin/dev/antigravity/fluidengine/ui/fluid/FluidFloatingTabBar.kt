/*
 * Vendored from Elyes Mansour's FloatingTabBar, with Kyant0's liquid-glass puck grafted in.
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 *
 * It arrives here from the app that had it, not the other way round: its glass — the refraction
 * under the puck, the hidden tinted row the puck samples back through itself, the stretch that
 * follows a dragged finger — is a level above what this engine's own bar could do, and an engine
 * whose components are worse than the app's is an engine nobody reaches for.
 *
 * Kept at the formatting it came with (four spaces, not this package's two) so that a later look at
 * upstream is a diff and not an archaeology. What did change is named where it happens: the drag
 * animation and the touch glow are the engine's, the shapes are the engine's, and the three places
 * that pre-multiplied effect parameters by the backdrop scale no longer do — see the note at the
 * hidden row, where getting that wrong is invisible until you look at the glass.
 */
@file:OptIn(ExperimentalSharedTransitionApi::class)

/*
 * FluidFloatingTabBar v1.0.1 by Elyes Mansour
 * https://github.com/elyesmansour/compose-floating-tab-bar
 * Licensed under the Apache License, Version 2.0
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Vendored from the v1.0.1 tag: the published AAR is compiled against
 * Compose 1.8 and crashes with NoSuchMethodError on
 * SharedTransitionScope.sharedElement under the Compose version this app uses.
 * Compiling the source here keeps it binary-compatible.
 *
 * Local modifications on top of v1.0.1:
 * - Package renamed.
 * - InlineBar/ExpandedBar use Row/Column instead of ConstraintLayout, and the
 *   tab pill + standalone tab cluster is centered (iOS 26 style) instead of
 *   being pinned to opposite screen edges.
 * - The inline/expanded AnimatedContent is center-aligned so the collapse
 *   animation morphs around the center instead of the start edge.
 * - ExpandedTabs grew a draggable selection puck ported from Kyant0's
 *   AndroidLiquidGlass catalog (LiquidBottomTabs/LiquidBottomTab): equal-width
 *   tabs, a spring-damped indicator you can press-drag between tabs (release
 *   snaps to and navigates the nearest tab), a finger-tracking glow, and —
 *   when an optional [Backdrop] is supplied — chromatic lens refraction and
 *   an accent-tinted glass sample of the selected tab's icon showing through
 *   the puck. See [GlassDragAnimation] and [GlassTouchHighlight].
 * - 4.0 (F8.39): an action standaloneTab can be pinned to the end edge again,
 *   at the open bar's size in both states (FluidStandaloneAnchor.PinnedEnd);
 *   the expanded tabs say Role.Tab and selected to accessibility.
 */

package dev.antigravity.fluidengine.ui.fluid

import android.annotation.SuppressLint
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.roundToInt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.mutableFloatStateOf
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import kotlin.math.floor
import kotlin.math.ceil
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.ui.glass.backdrop.Backdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.layerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.rememberCombinedBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDeclaration
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarMinimizeLayer
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMinimizeProgress
import dev.antigravity.fluidengine.ui.fluid.viewer.ViewerChromeMotion
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarElement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarOverflowId
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarResolved
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarSelectionSlots
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidBottomBarMetrics
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarModelOf
import dev.antigravity.fluidengine.ui.fluid.toolbar.resolveFluidToolbarFitting
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDragAnimation
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropRecipe
import dev.antigravity.fluidengine.ui.glass.interaction.glassDropSquash
import dev.antigravity.fluidengine.ui.glass.interaction.GlassTouchHighlight
import dev.antigravity.fluidengine.ui.glass.backdrop.drawBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.blur
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.colorFilter
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.lens
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.vibrancy
import dev.antigravity.fluidengine.ui.glass.backdrop.highlight.Highlight
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.shadow.InnerShadow
import dev.antigravity.fluidengine.ui.glass.backdrop.shadow.Shadow
// LOCAL CHANGE (4.0, piano «iOS in Android» F1B.4): la pillola e la riga nascosta sul materiale nuovo.
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidOnDrawBackdrop
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidSurface
import dev.antigravity.fluidengine.ui.glass.field.glassFieldRenders
import dev.antigravity.fluidengine.ui.glass.field.glassProbe
import dev.antigravity.fluidengine.ui.glass.field.glassProbeAvailable
import dev.antigravity.fluidengine.ui.glass.field.rememberGlassProbeState
import dev.antigravity.fluidengine.ui.glass.field.glassPuckFilm
import dev.antigravity.fluidengine.ui.glass.field.glassPuckLensDepth
import dev.antigravity.fluidengine.ui.glass.field.glassPuckOptics
import dev.antigravity.fluidengine.ui.glass.field.glassPuckProfile
import dev.antigravity.fluidengine.ui.glass.field.glassShadow as glassFieldShadow
import dev.antigravity.fluidengine.ui.page.HostBarPageContext
import dev.antigravity.fluidengine.ui.page.fluidEnclosingPageHosts
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign



// Tuning for the gooey merge/split pulse across the inline<->expanded
// crossfade — see GooeyTransition.kt. Not derived from fadeIn()/fadeOut()'s
// own duration; just a reasonable match for it. The timing is a token
// (`FluidMotion.GooeyMillis`, `GooeyPulse`); the peak stays here, it is a size.
private val GooeyPeakBlur = 12.dp

// Rim/shadow the selection puck keeps when it is NOT being pressed. Both used to
// be driven straight off pressProgress, i.e. zero at rest, which left the puck
// defined only by its own dark surface wash — invisible against a dark bar.
// How long the selection puck takes to arrive when the bar unfolds, and how
// small it starts. Matched to `FluidMotion.GooeyMillis`, the length of the fold
// itself: the puck is not part of the shared element that travels, so the only
// thing keeping the two together is that they take the same time
// (`FluidMotion.PuckEnter`).
private const val PuckEnterScale = 0.82f

private const val PuckRestHighlightAlpha = 0.5f
private const val PuckRestShadowAlpha = 0.35f

/**
 * La lente della bolla al tocco su una scheda, dalla partenza della bolla. M5c, Apple Music su iOS 26 (MacStories, 60 Hz,
 * `tab_switch` f620–f637): si gonfia in 67 ms (f621–f624), resta piena mentre arriva sulla scheda e fino a
 * [FluidMotion.TabSwitchHoldMillis] (f630), poi si sgonfia in 70 ms (f631–f635) **insieme alla pagina che si dissolve**
 * (`FluidTabPages`). Fino a M5c (R1 T2, F4B) era piena solo fra 100 e 133 ms e a riposo a 217: sul Tab S9 Alessio la vedeva
 * «sempre così veloce».
 *
 * F8.58: dalla F8.58 la usa solo la pillola guidata da un pager (`FluidSegmentedPager`). La tab bar al tocco fa di nuovo
 * il viaggio premuto della 3.x (`animateToValue`), e `FluidTabPages` non dissolve più la pagina.
 */
internal fun tabBarTapLensPressure(from: Float) = keyframes<Float> {
    val hold = FluidMotion.TabSwitchHoldMillis
    durationMillis = hold + 70
    maxOf(0.30f, from) at 17
    maxOf(0.70f, from) at 33
    0.96f at 67
    0.96f at hold
    0.55f at hold + 20
    0.20f at hold + 37
    0.06f at hold + 53
}

/**
 * M5 · Quanto della lente limpida si vede sopra il vetro di riposo della bolla, alla pressione [pressure]: niente a
 * riposo, tutta da metà pressione in su. Al tocco (l'impulso di [tabBarTapLensPressure]) la lente è piena fra 67 e
 * 170 ms circa; tenuta premuta, dopo pochi fotogrammi della molla della goccia.
 */
internal fun tabLensClarity(pressure: Float): Float =
    if (pressure.isFinite()) (pressure / 0.5f).coerceIn(0f, 1f) else 0f

// Vendored addition: the three shapes the bar can render. INLINE is the
// scroll-collapsed row (unchanged by search mode); EXPANDED is the normal
// all-tabs pill; SEARCH_EXPANDED replaces EXPANDED while search mode is
// active (see SearchExpandedBar).
private enum class FluidFloatingTabBarVisual { INLINE, EXPANDED, SEARCH_EXPANDED }

// Matches the established inline-row height (InlineStandaloneTab's own
// defaultMinSize floor at the FloatingNavBar call site, and the inline mini
// player's own ~48dp content height) so the search-expanded row doesn't read
// shorter than the bar's own shrunk state.
private val SearchBarRowHeight = 48.dp

/** Una destinazione prominente conserva il suo tondo anche quando lo scorrimento ripiega la barra. */
enum class FluidTabRole { Standard, Search, Prominent }

/** In SearchTabSelection la destinazione di ricerca apre il campo e al ritorno riprende la scheda precedente. */
enum class FluidTabSearchActivation { Automatic, SearchTabSelection }

/**
 * A floating tab bar that transitions between inline and expanded states based on scroll behavior.
 *
 * **Movimento ridotto** (pm-f1/ge, E02): legge [LocalFluidMotionPolicy]. Con `reducedMotion` la piega
 * fra barra in linea e aperta e' un cambio in un fotogramma (niente dissolvenza, niente elementi condivisi
 * in viaggio, niente impulso gommoso), la pillola nasce intera, e al tocco, a una selezione fatta altrove
 * o al rilascio di un trascinamento arriva al suo posto senza viaggiare (e la pagina non aspetta il
 * viaggio). Restano il dito che trascina la pillola e il suo squash con segno (R1). La politica vale
 * scala 1 di serie: cambia solo per un'app che installa `FluidMotionPolicyProvider` e ha le animazioni
 * di sistema a zero.
 *
 * **Segni sulle zone** (pm-f1/ge, E01): `tab(badge = …)`, vedi [FluidTabBadge]. Il cerchio di
 * `standaloneTab` e' un pulsante per TalkBack (E03).
 *
 * @param selectedTabKey the key of the currently selected tab
 * @param scrollConnection the scroll connection that handles state transitions
 * @param modifier the modifier to be applied to the tab bar
 * @param colors the colors used by the tab bar components
 * @param shapes the shapes used by the tab bar components
 * @param sizes the sizes and spacing used by the tab bar components
 * @param elevations the elevation values used by the tab bar components
 * @param tabBarContentModifier modifier applied to the tab bar sections containing the grouped tabs and standalone tab.
 * It is applied after the default styling (background, shadow, clip) but before any content padding.
 * @param inlineAccessory the accessory composable that appears in inline state (e.g., compact media player)
 * @param expandedAccessory the accessory composable that appears in expanded state (e.g., full media player)
 * @param content the content defining the tabs
 */
@Composable
fun FluidFloatingTabBar(
    selectedTabKey: Any?,
    scrollConnection: FluidFloatingTabBarScrollConnection,
    modifier: Modifier = Modifier,
    /**
     * What the bar's own pane is made of.
     *
     * Left alone, the bar makes its own glass out of [backdrop] — which is the only sensible default
     * for a component in an engine. It did not, and the consequence is the reason this parameter now
     * has a note: the app this bar was ported from builds its pane itself and hands it in here, so
     * everything looked right there, while every *other* app got a flat capsule of
     * `colors.backgroundColor` and a puck of real glass sitting on it. A bar that is only glass for
     * the one app that already had it is not a component anybody inherits.
     *
     * An app still passes its own when it has one: Fluidify's bar, its pill and the window that
     * grows out of that pill have to be the same material, and an app that lets one of the three be
     * made somewhere else has built the join it was trying to hide.
     */
    tabBarContentModifier: Modifier = Modifier,
    inlineAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null,
    expandedAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null,
    colors: FluidFloatingTabBarColors = FluidFloatingTabBarDefaults.colors(),
    /** See [FluidFloatingTabBarGlass]. */
    glass: FluidFloatingTabBarGlass = FluidFloatingTabBarGlass(),
    shapes: FluidFloatingTabBarShapes = FluidFloatingTabBarDefaults.shapes(),
    sizes: FluidFloatingTabBarSizes = FluidFloatingTabBarDefaults.sizes(),
    elevations: FluidFloatingTabBarElevations = FluidFloatingTabBarDefaults.elevations(),
    // Vendored addition: when non-null, the expanded selection puck samples this
    // backdrop for lens refraction and an accent-tinted glass preview of the
    // selected tab's icon. Null falls back to a flat colored puck.
    /**
     * What the bar's glass looks through.
     *
     * The engine's own state rather than a raw backdrop, so this reads like every other surface in
     * the package and so a caller can hand it the same page it hands a top bar or a sheet. Null
     * turns the sampling off: the bar then draws its colours flat, which is what a caller wants on
     * a device that has no `RenderEffect` and what a preview wants always.
     */
    backdrop: GlassBackdropState? = null,
    accentColor: Color? = null,
    /**
     * Which way the bar packs itself once a scroll has folded it.
     *
     * [Alignment.Start] by default, and that is a question about which hand is holding the phone
     * rather than an aesthetic one: folded, the pill is the only navigation target left, and where
     * it comes to rest decides whether a thumb reaches it. Ignored when the bar carries an
     * accessory — that row spans the full width and has nowhere to pack to.
     */
    foldAlignment: Alignment.Horizontal = Alignment.Start,
    // Vendored addition: when true (and searchBarContent non-null), the
    // expanded state renders SearchExpandedBar instead of ExpandedBar — the
    // tab group shrinks to the current screen's own icon and the standalone
    // slot expands to fill the rest of the row with searchBarContent. The
    // inline (scrolled) state is unaffected — it stays the normal collapsed
    // icon+accessory+standalone row regardless of searchMode.
    searchMode: Boolean = false,
    searchBarContent: (@Composable (Modifier) -> Unit)? = null,
    // Vendored addition: caller-held width (from a previous onExpandedWidthChanged
    // report) that SearchExpandedBar holds its row to, so the bar doesn't visibly
    // widen to fill available space when entering search mode. Null/0 falls back
    // to filling available space (e.g. first-ever composition in search mode).
    expandedContentWidthPx: Int? = null,
    onExpandedWidthChanged: ((Int) -> Unit)? = null,
    content: FluidFloatingTabBarScope.() -> Unit
) {
    FluidFloatingTabBar(
        selectedTabKey, scrollConnection, modifier, tabBarContentModifier, inlineAccessory, expandedAccessory,
        colors, glass, shapes, sizes, elevations, backdrop, accentColor, foldAlignment, searchMode,
        searchBarContent, expandedContentWidthPx, onExpandedWidthChanged, FluidTabSearchActivation.Automatic, content,
    )
}

/** Permette alla scheda Search di aprire il campo alla selezione mantenendo la firma delle app esistenti. */
@Composable
fun FluidFloatingTabBar(
    selectedTabKey: Any?,
    scrollConnection: FluidFloatingTabBarScrollConnection,
    modifier: Modifier = Modifier,
    tabBarContentModifier: Modifier = Modifier,
    inlineAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null,
    expandedAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null,
    colors: FluidFloatingTabBarColors = FluidFloatingTabBarDefaults.colors(),
    glass: FluidFloatingTabBarGlass = FluidFloatingTabBarGlass(),
    shapes: FluidFloatingTabBarShapes = FluidFloatingTabBarDefaults.shapes(),
    sizes: FluidFloatingTabBarSizes = FluidFloatingTabBarDefaults.sizes(),
    elevations: FluidFloatingTabBarElevations = FluidFloatingTabBarDefaults.elevations(),
    backdrop: GlassBackdropState? = null,
    accentColor: Color? = null,
    foldAlignment: Alignment.Horizontal = Alignment.Start,
    searchMode: Boolean = false,
    searchBarContent: (@Composable (Modifier) -> Unit)? = null,
    expandedContentWidthPx: Int? = null,
    onExpandedWidthChanged: ((Int) -> Unit)? = null,
    searchActivation: FluidTabSearchActivation,
    content: FluidFloatingTabBarScope.() -> Unit
) {
    // Rebuilt every composition, deliberately not remembered. The tabs hold
    // @Composable lambdas that close over selection state and colours; caching
    // them behind a key meant every value they captured had to be listed in that
    // key by hand, and anything forgotten showed up as a stale icon or colour on
    // one navigation path only. Re-running the builder is a handful of
    // allocations for a few tabs, and it makes that whole class of bug
    // unrepresentable.
    val scope = FluidFloatingTabBarScopeImpl().apply(content)
    val chrome = LocalFluidChromeController.current
    // F8.4: guidata da un pager (`FluidSegmentedPager`) la barra e' un controllo segmentato della pagina, non la
    // navigazione: le azioni della selezione non la sostituiscono.
    val drivenByPager = LocalFluidTabBarPuckDriver.current != null
    val hasTabs = (scope.tabs.isNotEmpty() || scope.standaloneTab != null) && !drivenByPager
    DisposableEffect(chrome, hasTabs) {
        val owner = Any()
        if (hasTabs) chrome?.claimBottomReplacement(owner, true)
        onDispose { chrome?.claimBottomReplacement(owner, false) }
    }
    val replacement = chrome?.bottomReplacement?.value?.takeIf { hasTabs && it.replacesTabBar }
    // F8.105 (E-78 di Pampa Archive): una pagina che chiede il posto della barra senza tasti in basso da metterci (un
    // visore dei file con una foto o un file sconosciuto) la toglie e basta, come Foto di iOS, che aprendo una foto toglie
    // la barra delle schede. Niente capsula da disegnare: la barra si ritira come le barre del visore al tocco ([veil]).
    val hiding = replacement != null && replacement.declaration?.hasBottomBar != true
    val declaration = replacement?.declaration?.takeIf { !hiding }
    val selecting = declaration != null
    val selectedGroup = scope.tabs.firstOrNull { it.key == selectedTabKey && it.role != FluidTabRole.Search }
    var previousGroupKey by remember { mutableStateOf<Any?>(null) }
    if (selectedGroup != null) SideEffect { previousGroupKey = selectedGroup.key }
    scope.previousKey = previousGroupKey
    val activateSearch = searchActivation == FluidTabSearchActivation.SearchTabSelection &&
        scope.searchKey != null && selectedTabKey == scope.searchKey && searchBarContent != null
    val keyboard = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }
    // R37 · E-108 bis: il fuoco è della scelta della scheda Cerca, non del campo che rientra dopo una pagina chiusa.
    // Revisione della R37: con `Automatic` la scelta è l'entrata in `searchMode` a barra aperta (il campo che compare perché
    // l'app l'ha chiesto, anche da `FluidFoldingTabBar`), e il fuoco va a un `FluidSearchField` con `autoFocus`, come nella
    // R36. Il campo che rientra dopo una pagina chiusa, con `searchMode` sempre vero, resta senza fuoco come con la scheda.
    val searchFocus = rememberFluidSearchTabFocus(
        if (searchActivation == FluidTabSearchActivation.SearchTabSelection) {
            scope.searchKey != null && selectedTabKey == scope.searchKey
        } else {
            searchMode && !scrollConnection.isInline
        },
    )
    var previousDestinationKey by remember { mutableStateOf<Any?>(null) }
    val destination = scope.destination(selectedTabKey)
    if (destination != null && destination.role != FluidTabRole.Search) SideEffect { previousDestinationKey = destination.key }
    val returnTab = scope.destination(previousDestinationKey) ?: scope.tabs.firstOrNull { it.role != FluidTabRole.Search }
    // R37 · E-108: con una pagina aperta davanti (la scheda della ricerca tornata davanti con un risultato aperto) Indietro è
    // della pagina: questo gestore nasce dopo il suo host e si fa da parte finché la pagina c'è. Revisione della R37:
    // contano solo gli host sotto la barra (nelle pagine delle schede), non quelli che la contengono (un `FluidNavHost` di
    // radice con la pagina delle schede in cima e una pagina sotto), che la spegnevano per sempre.
    val enclosingHosts = fluidEnclosingPageHosts()
    // R37.1 · E-135: si fa da parte nello stesso istante in cui l'host lo dice, anche nel fotogramma in cui nasce.
    if (activateSearch && !selecting && !hiding && returnTab != null) {
        FluidChromeReturnBack(chrome, except = enclosingHosts) {
            keyboard?.hide()
            returnTab.onClick()
        }
    }
    val fieldSearchContent: (@Composable (Modifier) -> Unit)? = searchBarContent?.let { editor ->
        { fieldModifier ->
            CompositionLocalProvider(
                LocalFluidSearchTabSurface provides true,
                LocalFluidSearchTabFocus provides searchFocus,
            ) {
                editor(if (activateSearch) fieldModifier.focusRequester(fieldFocus) else fieldModifier)
            }
            LaunchedEffect(Unit) {
                if (searchFocus.grant(chromeGives = activateSearch, fallback = fieldFocus)) keyboard?.show()
            }
        }
    }

    // Un cambio di pagina riapre la barra e chiude lo scorrimento in corso (3.0.1): un cambio di rotta
    // dall'host delle pagine della stessa finestra ([FluidRouteSignal]), un cambio di scheda da qui. Prima
    // lo doveva fare l'app con `settle()` + `expand()`, e senza la barra restava ripiegata — su una pagina
    // corta, per sempre — e il vetro col fermo dello scorrimento di una lista che non c'era piu'.
    val routeView = LocalView.current
    DisposableEffect(routeView, scrollConnection) {
        val listener: () -> Unit = {
            if (scrollConnection.foldedSelection == null) scrollConnection.routeChanged() else scrollConnection.settle()
        }
        FluidRouteSignal.listen(routeView, listener)
        onDispose { FluidRouteSignal.stop(routeView, listener) }
    }
    // LOCAL CHANGE (4.0, seguito di F2.5): la barra dice alle schermate della stessa finestra se e' piegata, perche' il
    // bordo dello scorrimento in basso segua la sua altezza (52 dp piegata, 62 aperta). Vedi `FluidTabBarFold`.
    val foldSignal = remember(routeView) { FluidTabBarFold.of(routeView) }
    // F8.39 (M-04): col tasto azione fermo la barra ripiegata resta alta quanto lui, cioe' quanto la barra aperta.
    val pinnedStandalone = scope.pinnedStandalone
    SideEffect { foldSignal.value = scrollConnection.isInline && !pinnedStandalone }
    DisposableEffect(foldSignal) { onDispose { foldSignal.value = false } }
    LaunchedEffect(scrollConnection, scrollConnection.foldedSelection) {
        if (scrollConnection.foldedSelection != null) {
            withFrameNanos {}
            withFrameNanos {}
            scrollConnection.foldedSelection = null
        }
    }
    var lastTabKey by remember(scrollConnection) { mutableStateOf(selectedTabKey) }
    LaunchedEffect(scrollConnection, selectedTabKey) {
        if (lastTabKey != selectedTabKey) {
            lastTabKey = selectedTabKey
            if (selectedTabKey == scrollConnection.foldedSelection) scrollConnection.settle() else scrollConnection.routeChanged()
            scrollConnection.foldedSelection = null
        }
    }

    // Unwrapped once here. Everything below this point is private to the file and talks to
    // `drawBackdrop` directly, which is the layer a state is a handle on — except the bar's own
    // pane, which is built with `glassSurface` and wants the state itself.
    val backdropState = backdrop
    val backdrop = backdropState?.backdrop

    val isAccessoryShared = inlineAccessory != null && expandedAccessory != null

    var measuredGroupWidthPx by remember { mutableIntStateOf(0) }
    val roleWidth = measuredGroupWidthPx.takeIf { scope.standaloneTab?.role == FluidTabRole.Prominent && it > 0 }
    val visual = when {
        scrollConnection.isInline && !activateSearch -> FluidFloatingTabBarVisual.INLINE
        (searchMode || activateSearch) && searchBarContent != null -> FluidFloatingTabBarVisual.SEARCH_EXPANDED
        else -> FluidFloatingTabBarVisual.EXPANDED
    }

    // LOCAL CHANGE (pm-f1/ge, E02): con il movimento ridotto la piega e' un cambio di stato in un
    // fotogramma. Ogni stato ha la sua transizione, nuova (la chiave e' lo stato), che nasce gia'
    // arrivata: niente dissolvenza, niente elementi condivisi in viaggio (la copia che esce e' gia'
    // smontata quando quella che entra cerca la sua compagna), niente impulso gommoso (la sua
    // transizione non corre mai). Bastava spegnere le dissolvenze? No: i limiti di un elemento
    // condiviso sono un'animazione della transizione, e la terrebbero in moto. A scala normale la
    // chiave e' fissa e tutto e' come prima.
    val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
    // F8.58 (Alessio sul Tab S9, 1/12: «la vecchia pillola, quella dell'engine 3.x, andava sempre»): la tab bar si apre e si
    // chiude come nella 3.x, con la dissolvenza fra le due barre, gli elementi condivisi e l'impulso gommoso, e i tasti
    // entrano senza sfocatura. Il piano (F4B.3: la piega sul campo, l'inchiostro in volo sfocato, il palco della bolla)
    // resta solo per la pillola guidata da un pager (`FluidSegmentedPager`, che non si ripiega mai): lì niente cambia. Il
    // vetro dei pannelli resta quello nuovo (`glassSurfaceInked`, la pillola `LiquidPuck`).
    val planeEnabled = drivenByPager && !tabBarGooeyRequested() && tabBarContentModifier === Modifier && backdropState != null &&
        glassFieldRenders(shapes.tabBarShape) && glassFieldRenders(shapes.standaloneTabShape) &&
        glassFieldRenders(shapes.accessoryShape) &&
        rememberFluidGlassModel(shapes.tabBarShape, GlassFalloff.Uniform, GlassDefaults.optics(GlassRole.Floating)) == FluidGlassModel.Liquid
    val sizes = if (planeEnabled && sizes.tabBarContentPadding == PaddingValues(4.dp)) {
        sizes.copy(tabBarContentPadding = PaddingValues(sizes.barHeight * 0.076f))
    } else sizes
    val foldKey: Any = if (reducedMotion || planeEnabled) visual else Unit

    // updateTransition (rather than the sugared top-level AnimatedContent) so
    // the transition object is available here to drive the gooey blur pulse,
    // not just inside the content lambda.
    val transition = key(foldKey) { updateTransition(targetState = visual, label = "floatingTabBarVisual") }
    val gooeyBlurPx = with(LocalDensity.current) { GooeyPeakBlur.toPx() }
    // Liquid "gooey" merge/split (see GooeyTransition.kt): peaks mid-crossfade
    // and returns to 0 at rest, on every transition regardless of direction —
    // the keyframes spec defines the peak explicitly rather than deriving it
    // from a start/end value, since the steady-state target is always 0.
    // LOCAL CHANGE: held as State and read in the draw phase, not unwrapped
    // here. Read as a value, every frame of the fold recomposed this whole
    // subtree — the bar, both of its states, and the accessory inside them —
    // which is what made the animation stutter on a mid-range phone. The
    // modifier below reads it inside its own graphicsLayer block instead, so a
    // frame of the fold costs a draw and nothing more.
    // The target is always 0 — the keyframes carry the peak — so the state is deliberately unused.
    @SuppressLint("UnusedTransitionTargetStateParameter")
    val gooeyProgress = transition.animateFloat(
        transitionSpec = { FluidMotion.GooeyPulse },
        label = "gooeyProgress"
    ) { _ -> 0f }

    // F8.105: il velo della barra che si ritira davanti a una pagina senza tasti in basso ([hiding]). 0 la barra c'è, 1 è
    // ritirata: non si posa, TalkBack non la trova e il dito arriva alla pagina. Va e torna coi tempi e con l'aspetto delle
    // barre del visore al tocco (200 ms per andare, 350 per tornare: il ritiro di `fluidToolbarMinimizeLayer`, verso il
    // basso); col movimento ridotto salta, come la capsula.
    val motionScale = LocalFluidMotionPolicy.current.specScale
    val veil = remember { Animatable(if (hiding) 1f else 0f) }
    LaunchedEffect(hiding, reducedMotion) {
        val end = if (hiding) 1f else 0f
        if (reducedMotion) veil.snapTo(end)
        else veil.animateTo(end, tween(ViewerChromeMotion.duration(hiding, abs(end - veil.value), motionScale),
            easing = LinearEasing))
    }
    val clock = remember { Animatable(if (selecting) 1f else 0f) }
    LaunchedEffect(selecting, hiding, reducedMotion) {
        val end = if (selecting) 1f else 0f
        when {
            reducedMotion -> clock.snapTo(end)
            // F8.105: fra la capsula e niente (sfogliando da un PDF a una foto nello stesso visore) la capsula non torna
            // pillola mentre se ne va: si ritira com'è, e sotto il velo intero la barra si rimette a posto.
            hiding -> {
                snapshotFlow { veil.value >= 1f }.first { it }
                clock.snapTo(end)
            }
            // E al contrario la capsula esce dal velo già fatta, senza la pillola che si trasforma dietro.
            veil.value >= 1f -> clock.snapTo(end)
            else -> clock.animateTo(end,
                tween((FluidMotion.PlaneResizeMillis * abs(end - clock.value)).roundToInt(), easing = LinearEasing))
        }
    }
    val inFlight by remember { derivedStateOf { clock.value > 0f } }
    val replacing = selecting || inFlight
    // F8.48 (M-56, Pampa Mail): la barra sta quasi sempre fuori dalla scatola delle pagine che l'app nasconde con
    // `fluidGlassModalObscured()` (accanto a lei, sopra le pagine), quindi con un menu o un modale aperto le schede e il
    // tondo restavano nell'albero di TalkBack, dietro al menu. Si nasconde da sé, come un dialogo copre la finestra sotto;
    // lo stato si legge nella semantica, così aprire il menu non ricompone la barra.
    // F8.58: il lato della barra (chiaro o scuro secondo la pagina sotto, F2.3b) lo misura una sonda sola, qui sulla barra
    // intera, e lo lega all'inchiostro del contenuto; i vetri dei pannelli lo seguono (vedi `TabBarOwnGlass`). Col piano lo
    // fanno i suoi vetri, e qui non si misura niente.
    val ink = rememberGlassInk()
    val barTint = GlassDefaults.floatingTint()
    // F8.105: il ritiro chiesto dalla pagina (le barre del visore nascoste al tocco) e il velo, insieme: vale il più
    // ritirato dei due. Senza velo e senza pagina che chiede, niente strato in più, come prima.
    val viewerMinimize = replacement?.minimize
    val veiled by remember(veil) { derivedStateOf { veil.value > 0f } }
    val barMinimize = if (!hiding && !veiled) viewerMinimize else remember(viewerMinimize, veil, reducedMotion) {
        TabBarVeil(viewerMinimize, veil, reducedMotion)
    }
    // F8.106 · La barra (col mini player e il tondo che porta) si fa conoscere dall'avviso in basso, che le si posa sopra.
    // Prima del ritiro: conta il suo posto, anche mentre una selezione la sostituisce.
    val minimized = modifier.fluidNotificationAvoidance().fluidToolbarMinimizeLayer(barMinimize, towardsBottom = true)
        .then(if (hiding) Modifier.tabBarWithdrawn() else Modifier)
        .fluidGlassModalObscuredQuietly()
    val shellModifier = if (!planeEnabled && tabBarContentModifier === Modifier && backdropState != null) {
        minimized.tabBarSide(ink, backdropState, barTint, shapes.tabBarShape)
    } else {
        minimized
    }
    TabBarFieldHost(shellModifier, backdropState.takeIf { planeEnabled }, sizes, visual, scope, selectedTabKey, accentColor, replacing) {
    TabBarSelectionHost(chrome, declaration, replacement?.context, replacement, replacing, clock.asState(), sizes,
        group = scope.tabs.isNotEmpty(), standalone = scope.standaloneTab != null) {
    SharedTransitionLayout {
        val field = LocalTabBarField.current
        // Wrapping AnimatedContent itself (not SharedTransitionLayout's own
        // modifier) so the offscreen gooey capture stays under
        // SharedTransitionLayout's own overlay mechanism — sharedElement-
        // tracked content (like the search tab's shared "standaloneTab"
        // bounds) renders via that overlay, and capturing it into the gooey
        // layer at the wrong level made it visibly pop in a frame late when
        // re-expanding. This way the overlay draws normally, on top.
        // Held as a lambda rather than a Boolean so flipping it costs no
        // recomposition — the glass surfaces call it during draw. See
        // LocalFluidTabBarBackdropFrozen.
        val frozenWhileAnimating = remember(transition, field) {
            { transition.currentState != transition.targetState || field?.isMoving() == true }
        }
        // LOCAL CHANGE: and the same fact where the caller can see it.
        //
        // The composition local only reaches surfaces built inside this
        // composable — the selection puck. The bar's own pane and the pill above
        // it are built by the caller and passed in as `tabBarContentModifier`,
        // so reading the local there gave the default, "never frozen", and the
        // one moment the freeze exists for was the one it never covered. The
        // scroll connection is the object both sides already share.
        LaunchedEffect(scrollConnection, frozenWhileAnimating) {
            snapshotFlow { frozenWhileAnimating() }.collect { scrollConnection.morphing = it }
        }

        // Il campo registra il fondale sul piano. Il percorso legacy costruisce la propria superficie.
        val makesOwnGlass = tabBarContentModifier === Modifier && backdropState != null
        // E il caso opposto: il pannello l'ha costruito l'app. La barra non puo' vedere come sfoca,
        // quindi `FluidFloatingTabBarGlass.blurRadius` e' il suo raggio finale (vedi il KDoc).
        val appSuppliesPane = tabBarContentModifier !== Modifier
        // LOCAL CHANGE (4.0, F2.3b): la barra possiede il suo contenuto, e col suo pannello gira come i tasti (R4 B6,
        // WWDC25: «le barre e la tab bar girano come i piccoli»). Il pannello di un'app (`tabBarContentModifier`) non lo
        // sa fare: resta del lato del tema.
        // F8.58: **un vetro per pannello** (la riga, il tondo, la banda, e nella dissolvenza della piega anche le due
        // righe), che seguono il lato misurato da una sonda sola sulla barra (`tabBarSide`, sopra). Fino alla F8.58
        // il ramo senza piano metteva lo stesso vetro su tutti i pannelli: col materiale nuovo la sua luce (un RenderNode
        // solo) si registrava una volta per pannello in ogni fotogramma di moto, e l'ultimo pannello dava la misura alla
        // luce di tutti. Col piano non succedeva; dalla F8.58 il ramo senza piano è quello di serie.
        val ownGlass = if (makesOwnGlass && field == null) {
            remember(backdropState, barTint) { TabBarOwnGlass(backdropState, barTint) }
        } else {
            tabBarContentModifier
        }
        val barInk = floatingBarContentColor(LocalContentColor.current, MaterialTheme.colorScheme)

        // And when the bar makes its own glass, the bar has no fill.
        //
        // This is what took the glass out from under the puck the moment a finger landed on it,
        // and the app that built its own pane was the only one that never saw it — because the
        // first thing such an app does is pass `backgroundColor = Transparent`.
        //
        // The fill is painted twice. Once behind the glass on the visible row, where it is simply
        // invisible overdraw; and once by the *hidden* tinted row, whose whole job is to be a
        // recording the puck looks through. An opaque `surfaceContainerHigh` in that recording is
        // an opaque wall in the only thing the puck can see, so pressing the puck swapped the
        // refracted page for a flat accent-tinted slab. A pane of glass and a fill behind it are
        // two answers to the same question, and the glass is the one this bar chose.
        val colors = if (makesOwnGlass) {
            // Only the bar's own. The accessory band keeps its colour in the colours it is handed,
            // and drops it by itself wherever it stands on glass (`accessoryBand`): there it is
            // the bar's glass, like the pill and the circle, and without a pane it is the opaque
            // capsule it always was.
            remember(colors) { colors.copy(backgroundColor = Color.Transparent) }
        } else {
            colors
        }
        CompositionLocalProvider(
            LocalFluidTabBarBackdropFrozen provides frozenWhileAnimating,
            LocalFluidFloatingTabBarGlass provides glass,
            // LOCAL CHANGE (pm-f1/fix-galleria, difetto 2): icone ed etichette delle schede leggono
            // `LocalContentColor`, e fuori da una `Surface` quello vale nero (il valore di serie). Una barra
            // messa in una radice senza `Surface` (la galleria) su vetro scuro stampava nero su grigio scuro;
            // vale dalla 3.0.7 e prima, non e' una regressione. Ripiega su `onSurface` solo se il colore e'
            // quello di serie: un colore deciso dall'app (o di una `Surface`) resta com'era. Vedi
            // [floatingBarContentColor], anche per il caso limite del nero fornito di proposito.
            LocalContentColor provides barInk,
            // LOCAL CHANGE (4.0, R6, piano «iOS in Android» F1A.11): la barra dice alle icone delle schede quanto sono
            // grandi, 28 dp (erano i 24 che l'app scriveva). La prende ogni `FluidIcon` senza una taglia sua: le schede
            // della lista di `FluidTabItem`, e quelle che un'app scrive con `tab(icon = { FluidIcon(…) })`. Un `Icon`
            // con la sua taglia scritta resta com'e'.
            LocalFluidIconSize provides FluidMetrics.TabBarIconSize,
        ) {
        // LOCAL CHANGE (4.0, F2.3b): il contenuto della barra segue il suo vetro (inchiostro, tema del lato, aspetto).
        GlassInkContent(ink, barInk) {
        // Always applied: `gooey` is a no-op at radius 0 (no offscreen layer,
        // no filter), so there is nothing to gate on and nothing to recompose.
        Box(if (planeEnabled) Modifier else Modifier.gooey { gooeyBlurPx * gooeyProgress.value }) {
            // E02: la stessa chiave della transizione, cosi' anche il contenuto e' nuovo per ogni stato.
            key(foldKey) {
            transition.AnimatedContent(
                transitionSpec = { fadeIn(FluidMotion.FoldCrossFade) togetherWith fadeOut(FluidMotion.FoldCrossFade) },
                contentAlignment = Alignment.BottomCenter
            ) { targetVisual ->
        // Nel campo F3 gli ID sopravvivono al cambio di layout. Il percorso gooey usa gli elementi condivisi.
            when (targetVisual) {
                FluidFloatingTabBarVisual.INLINE -> InlineBar(
                    scope = scope,
                    selectedTabKey = selectedTabKey,
                    accessory = inlineAccessory,
                    isAccessoryShared = isAccessoryShared,
                    onInlineTabClick = { scrollConnection.expand() },
                    onFoldedSelection = { tab ->
                        if (tab.key != selectedTabKey) scrollConnection.foldedSelection = tab.key
                        tab.onClick()
                    },
                    colors = colors,
                    shapes = shapes,
                    sizes = sizes,
                    elevations = elevations,
                    tabBarContentModifier = ownGlass,
                    animatedVisibilityScope = this@AnimatedContent,
                    foldAlignment = foldAlignment,
                    anchoredWidthPx = roleWidth,
                )
                FluidFloatingTabBarVisual.EXPANDED -> ExpandedBar(
                    scope = scope,
                    selectedTabKey = selectedTabKey,
                    accessory = expandedAccessory,
                    isAccessoryShared = isAccessoryShared,
                    colors = colors,
                    shapes = shapes,
                    sizes = sizes,
                    elevations = elevations,
                    tabBarContentModifier = ownGlass,
                    appSuppliesPane = appSuppliesPane,
                    animatedVisibilityScope = this@AnimatedContent,
                    backdrop = backdrop,
                    accentColor = accentColor,
                    onWidthMeasured = { width ->
                        if (scope.standaloneTab?.role == FluidTabRole.Prominent) measuredGroupWidthPx = width
                        onExpandedWidthChanged?.invoke(width)
                    }
                )
                FluidFloatingTabBarVisual.SEARCH_EXPANDED -> SearchExpandedBar(
                    scope = scope,
                    selectedTabKey = selectedTabKey,
                    accessory = expandedAccessory,
                    isAccessoryShared = isAccessoryShared,
                    colors = colors,
                    shapes = shapes,
                    sizes = sizes,
                    elevations = elevations,
                    tabBarContentModifier = ownGlass,
                    animatedVisibilityScope = this@AnimatedContent,
                    searchBarContent = fieldSearchContent ?: {},
                    targetWidthPx = expandedContentWidthPx ?: roleWidth
                )
            }
            }
            }
        }
        }
        }
    }
    }
    }
}

/**
 * Chi guida la pillola da fuori (F8.4, [FluidSegmentedPager]): la posizione frazionaria del pager, in schede, mentre il
 * dito lo trascina ([active]). La barra ci scrive dove sta la pillola adesso ([puckValue]). Null di serie: la tab bar
 * non ne sa niente.
 */
internal class FluidTabBarPuckDriver {
    var position: () -> Float = { 0f }
    var active: () -> Boolean = { false }
    var puckValue: () -> Float = { Float.NaN }
}

internal val LocalFluidTabBarPuckDriver = staticCompositionLocalOf<FluidTabBarPuckDriver?> { null }

/**
 * F8.75b · Vero: il tocco sulla scheda ripiegata, oltre a riaprire la barra, chiama anche l'`onClick` di quella scheda,
 * com'era fino alla F8.75. Di serie falso: la scheda ripiegata riapre la barra e basta, come la barra ridotta di iOS 26
 * (scelta di Alessio del 2/12, per Pampa Archive: riaprire la barra dopo aver scorso non deve riportare la scheda alla
 * radice). Lo accende solo [FluidFoldingTabBar] (deprecata), che con quel tocco chiama `onExpandRequest` di chi possiede
 * la piega. Interno: nessuna app ci contava (cercato nelle app Pampa e nella galleria il 2/12).
 */
internal val LocalFluidTabBarFoldedTapClicks = staticCompositionLocalOf { false }

/**
 * True for exactly the frames of a tab bar transition (inline <-> expanded <->
 * search). The bar's glass surfaces pass it to `drawBackdrop`'s `frozen`, which
 * makes them reuse their last backdrop capture instead of re-recording the whole
 * screen every frame while their bounds animate.
 *
 * A lambda, not a Boolean, so flipping it triggers no recomposition — the surfaces
 * call it during draw. Static local for the same reason: the lambda's identity is
 * stable, only what it reads changes.
 */
val LocalFluidTabBarBackdropFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * The two or three numbers of this bar's glass an app is allowed to move.
 *
 * Separate from [GlassOptics], and it has to be: the optics describe a pane of the material, and
 * this bar is not a pane. It is a hidden tinted copy of its own tab row, sampled back through a
 * lensed puck that slides over it — a construction with knobs of its own that no general surface
 * has. What an app actually wants to set is how frosted the bar reads and what colour the chosen
 * tab is washed with, and that is all this carries.
 *
 * [puckColor] unspecified is the useful default: the wash then follows the side the surface is on,
 * light on dark and dark on light, which is what a chosen tab has to do to be visible at all.
 */
@Immutable
data class FluidFloatingTabBarGlass(
    /**
     * How frosted the bar reads. Feeds the hidden row's blur, which is what the puck refracts.
     *
     * Cosa vuol dire dipende da chi dipinge il pannello della barra, perche' la riga nascosta e il
     * puck a riposo devono sfocare *esattamente* quanto lo sfondo che stanno coprendo, e per saperlo
     * devono poter vedere come sfoca il pannello:
     *
     *  - **Il pannello lo fa la barra** (nessun `tabBarContentModifier`, e un `backdrop`): e' il
     *    raggio di *base*, lo stesso numero di `GlassBackdropState.blurRadius`
     *    ([DefaultGlassBlurRadius] se non lo cambi). Il pannello lo moltiplica col ruolo `Floating`
     *    (x1,8) e con la regola della taglia, e la riga nascosta e il puck fanno lo stesso conto —
     *    con la qualita' di scorrimento —, quindi con il valore di serie sfocano 4,5 dp come lui.
     *    Prima della 2.12.0 era il raggio finale, la riga sfocava meno del pannello e pigiando il
     *    puck la barra perdeva vetro.
     *  - **Il pannello lo passa l'app** (`tabBarContentModifier`, per esempio un `liquidGlass`): la
     *    barra non puo' vedere come sfoca, quindi non puo' rifare il conto. E' il raggio *finale*,
     *    in dp, con cui il pannello dell'app sfoca la pagina: la riga nascosta e il puck a riposo
     *    sfocano esattamente quello, senza moltiplicatore del ruolo, senza regola della taglia e
     *    senza qualita'. E' il significato che aveva fino alla 2.11.0; nella 2.12.0 era diventato
     *    il raggio di base anche qui, e il puck sfocava 1,8 volte piu' del pannello che copriva.
     *    L'app passa lo stesso numero che da' al suo pannello.
     */
    val blurRadius: Dp = DefaultGlassBlurRadius,
    /** The wash under the chosen tab. [Color.Unspecified] follows the surface side. */
    val puckColor: Color = Color.Unspecified,
    /** How much of that wash there is at rest. It eases towards clear while the puck is pressed. */
    val puckOpacity: Float = 0.26f,
)

/**
 * What the bar's glass is made of, for the parts of it that are composed too deep to be passed a
 * parameter.
 *
 * Provided by [FluidFloatingTabBar] from its own argument. An app never reads this: it sets
 * `glass = ...` on the bar and this is how the value reaches the puck.
 */
val LocalFluidFloatingTabBarGlass = staticCompositionLocalOf { FluidFloatingTabBarGlass() }

/**
 * A [NestedScrollConnection] that handles scroll events to transition between inline and expanded states.
 *
 * @param initialIsInline Initial state of the tab bar (inline or expanded).
 * @param scrollThresholdPx The minimum scroll distance in pixels required to collapse to inline.
 * @param expandThresholdPx The minimum scroll distance in pixels required to expand back. Kept
 * well below [scrollThresholdPx] so the bar returns as soon as the user scrolls up.
 * @param inlineBehavior Defines when the tab bar should transition to inline state.
 */
class FluidFloatingTabBarScrollConnection(
    initialIsInline: Boolean = false,
    private val scrollThresholdPx: Float,
    private val expandThresholdPx: Float = scrollThresholdPx,
    private val inlineBehavior: FluidFloatingTabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.OnScrollDown
) : NestedScrollConnection {
    var isInline by mutableStateOf(initialIsInline)
        private set

    /**
     * LOCAL CHANGE: while true, scrolling leaves the bar alone.
     *
     * For searching. The bar carries the text field, and folding it takes the
     * field away mid-search: scrolling the results put it back a moment later,
     * which re-created the field, which asked for the focus again, which opened
     * the keyboard — every scroll up. And a bar that folds while you are typing
     * in it is wrong even without that.
     */
    var locked by mutableStateOf(false)

    /**
     * LOCAL CHANGE: true for exactly the frames the bar is changing shape.
     *
     * Published here rather than through a composition local because the bar's
     * glass is applied by whoever uses the bar, from outside its composition.
     */
    var morphing by mutableStateOf(false)

    /**
     * LOCAL CHANGE: true while the page under the bar is moving.
     *
     * Every glass surface samples a recording of the screen, and a recording of
     * a scrolling screen is a new recording sixty times a second — so each pane
     * re-captures and re-runs its blur and lens on every frame of every scroll.
     * Measured on the home page: 57ms a frame with the glass on, 25ms with it
     * off. Nobody can read the refraction through a surface while the thing
     * behind it is flying past, so during the scroll they hold the last one.
     */
    var scrolling by mutableStateOf(false)
        private set

    private var accumulatedScroll = 0f

    internal var foldedSelection: Any? by mutableStateOf(null)

    fun expand() {
        foldedSelection = null
        isInline = false
        accumulatedScroll = 0f
    }

    /**
     * Ends the scroll-hold by decree.
     *
     * [scrolling] is set in onPreScroll and cleared only in onPreFling — and a
     * list disposed mid-gesture (a navigation, a page swap) never delivers its
     * fling, so the flag stayed up and every glass surface replayed its last
     * capture for good: the "content is not there when I come back" bug. The
     * app calls this on every route change.
     */
    fun settle() {
        scrolling = false
    }

    fun inline() {
        isInline = true
        accumulatedScroll = 0f
    }

    /**
     * La pagina e' cambiata (3.0.1): fine di ogni scorrimento in corso e barra aperta.
     *
     * Lo chiamano da se' l'host delle pagine (`FluidNavHost`, `FluidPageHost`) a ogni cambio di rotta e
     * la barra a ogni cambio di scheda: prima lo doveva fare l'app (`settle()` + `expand()`), e chi non lo
     * faceva si ritrovava la barra ripiegata su una pagina corta che non poteva piu' riaprirla.
     * Con [locked] la piega e' di qualcun altro (una ricerca, `FluidFoldingTabBar` che la guida da fuori):
     * si chiude solo lo scorrimento.
     */
    internal fun routeChanged() {
        settle()
        if (!locked) expand()
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // If behavior is Never, don't change state
        if (inlineBehavior == FluidFloatingTabBarInlineBehavior.Never || locked) {
            return Offset.Zero
        }
        // Qui si dice solo che la pagina si muove (il fermo del vetro). Se ripiegarsi lo decide
        // `onPostScroll`, su quello che il contenuto ha *davvero* fatto scorrere (3.0.1): `available` in
        // pre-scroll e' tutto il dito, anche su una pagina che non scorre, e la barra si ripiegava su una
        // pagina corta a ogni trascinamento.
        if (available.y != 0f) scrolling = true
        return Offset.Zero
    }

    /** Il conto delle soglie, sullo scorrimento fatto davvero (3.0.1: prima era il dito di pre-scroll). */
    private fun track(scrollDelta: Float) {
        if (scrollDelta == 0f) return

        // Reset accumulated scroll if changing direction
        if ((accumulatedScroll > 0 && scrollDelta < 0) || (accumulatedScroll < 0 && scrollDelta > 0)) {
            accumulatedScroll = 0f
        }

        // Accumulate scroll
        accumulatedScroll += scrollDelta

        when (inlineBehavior) {
            FluidFloatingTabBarInlineBehavior.OnScrollDown -> {
                // Asymmetric on purpose. Collapsing wants hysteresis so a jittery
                // downward scroll can't flicker the bar, and the distance is free
                // there — the user is already moving away. Expanding is the
                // opposite: the bar is what they are reaching for, so making them
                // drag the same distance back reads as the bar being slow to
                // return. Coming back is near-immediate, with just enough travel
                // required that a shaky finger mid-scroll can't oscillate it.
                // LOCAL CHANGE: two distances, and they are not the same
                // distance.
                //
                // Upstream folds and unfolds at one threshold, and one threshold
                // is what a scrolling reader feels as flickering: every small
                // correction upwards pulls the whole bar open over the text.
                // Folding therefore wants hysteresis, and the distance is free
                // there — you are already moving away from the bar. Coming back
                // is the opposite: the bar is what you are reaching for, and
                // making you drag fifty more pixels to get it reads as the bar
                // being slow.
                //
                // For a while this side was zero — the bar only came back at the
                // very top of the page. That is defensible for a reader and
                // wrong for this app: the page is a list you scrub up and down,
                // and the way back to the music should not be "scroll all the
                // way to the top first". `expandThresholdPx` has been documented
                // as the answer to exactly this since the parameter was added;
                // it had simply never been read.
                if (accumulatedScroll <= -scrollThresholdPx && !isInline) {
                    isInline = true
                    accumulatedScroll = 0f // Reset after state change
                } else if (accumulatedScroll >= expandThresholdPx && isInline) {
                    expand()
                }
            }

            FluidFloatingTabBarInlineBehavior.OnScrollUp -> {
                // Check if we've scrolled enough to trigger state change
                if (accumulatedScroll >= scrollThresholdPx && !isInline) {
                    // Scrolling up enough - transition to inline mode
                    isInline = true
                    accumulatedScroll = 0f // Reset after state change
                } else if (accumulatedScroll <= -scrollThresholdPx && isInline) {
                    // Scrolling down enough - transition to expanded mode
                    isInline = false
                    accumulatedScroll = 0f // Reset after state change
                }
            }

            FluidFloatingTabBarInlineBehavior.Never -> {
                // Already handled above, but included for completeness
            }
        }
    }

    /**
     * LOCAL CHANGE: the bar comes back at the top of the page.
     *
     * What reaches here is what the content could not use. Dragging downwards
     * with nothing left to scroll means the list is already at its first item,
     * which is the one moment the bar is asked for rather than in the way.
     */
    override suspend fun onPreFling(available: Velocity): Velocity {
        // The end of the gesture, fling or not: Compose calls this on release
        // either way, with a velocity of zero when there was none.
        scrolling = false
        return Velocity.Zero
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (inlineBehavior == FluidFloatingTabBarInlineBehavior.Never || locked) {
            return Offset.Zero
        }
        // `consumed` e' quello che il contenuto ha fatto scorrere (piu' l'elastico del bordo di una
        // `FluidScreen`, che stira solo dove c'e' un bordo da raggiungere): zero su una pagina che non
        // scorre, quindi li' la barra non si ripiega. Tirata giu' in cima, l'elastico la riapre.
        track(consumed.y)
        if (isInline && available.y > 0f) expand()
        return Offset.Zero
    }
}

/**
 * Il cambio di pagina detto a chi sta fuori dalle pagine (3.0.1), per finestra.
 *
 * La barra flottante e l'host delle pagine sono fratelli (la barra sta sopra, l'host sotto) e l'app non
 * li collega: il `nestedScroll` della barra e' un antenato dell'host ma lo scorrimento annidato non ha un
 * canale per "la rotta e' cambiata". La barra si iscrive qui con la vista della sua finestra, l'host
 * avvisa la stessa vista: niente da cablare, e un host in un'altra finestra (un `Dialog`) non tocca la
 * barra dell'app.
 */
internal object FluidRouteSignal {
    private val listeners = java.util.WeakHashMap<android.view.View, MutableList<() -> Unit>>()

    fun listen(view: android.view.View, listener: () -> Unit) {
        listeners.getOrPut(view) { mutableListOf() } += listener
    }

    fun stop(view: android.view.View, listener: () -> Unit) {
        val list = listeners[view] ?: return
        list.remove(listener)
        if (list.isEmpty()) listeners.remove(view)
    }

    fun routeChanged(view: android.view.View) {
        listeners[view]?.toList()?.forEach { it() }
    }
}

/**
 * Creates and remembers a [FluidFloatingTabBarScrollConnection] instance.
 *
 * @param initialIsInline Initial state of the tab bar (inline or expanded). Default is false.
 * @param scrollThreshold The scroll distance required to collapse to inline. Default is 50.dp.
 * @param expandThreshold The scroll distance required to expand back. Default is 8.dp — small
 * enough that the bar returns immediately on scroll up, large enough that a shaky finger
 * mid-scroll cannot oscillate it.
 * @param inlineBehavior Defines when the tab bar should transition to inline state. Default is [FluidFloatingTabBarInlineBehavior.OnScrollDown].
 * @return A remembered [FluidFloatingTabBarScrollConnection] instance.
 */
@Composable
fun rememberFluidFloatingTabBarScrollConnection(
    initialIsInline: Boolean = false,
    scrollThreshold: Dp = 50.dp,
    expandThreshold: Dp = 8.dp,
    inlineBehavior: FluidFloatingTabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.OnScrollDown
): FluidFloatingTabBarScrollConnection = with(LocalDensity.current) {
    val scrollThresholdPx = scrollThreshold.toPx()
    val expandThresholdPx = expandThreshold.toPx()
    remember(scrollThresholdPx, expandThresholdPx, inlineBehavior, initialIsInline) {
        FluidFloatingTabBarScrollConnection(
            initialIsInline,
            scrollThresholdPx,
            expandThresholdPx,
            inlineBehavior,
        )
    }
}

/**
 * Defines when the floating tab bar should transition to inline state.
 */
enum class FluidFloatingTabBarInlineBehavior {
    /** Never transition to inline - it stays in expanded state */
    Never,

    /** Transition to inline when scrolling down */
    OnScrollDown,

    /** Transition to inline when scrolling up */
    OnScrollUp
}

/**
 * The same bar, for a screen whose navigation is a list of destinations and nothing more.
 *
 * The scope above is what this bar is for — a tab can be any pair of composables, and the pill that
 * carries what is playing is an accessory rather than a tab — but most screens have three
 * destinations with a label and a glyph each, and spelling that out as a DSL every time is noise.
 * This is the shape the engine's previous bar had, kept because it is the right shape for the
 * common case and because the apps that used it should not have to be rewritten to get the better
 * glass.
 */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidFloatingTabBar(
    items: List<FluidTabItem>,
    selectedRoute: String?,
    onSelect: (FluidTabItem) -> Unit,
    scrollConnection: FluidFloatingTabBarScrollConnection,
    backdrop: GlassBackdropState? = null,
    modifier: Modifier = Modifier,
    onReselect: (FluidTabItem) -> Unit = {},
    glass: FluidFloatingTabBarGlass = FluidFloatingTabBarGlass(),
    accentColor: Color? = null,
    foldAlignment: Alignment.Horizontal = Alignment.Start,
) {
    FluidFloatingTabBar(items, selectedRoute, onSelect, scrollConnection, backdrop, modifier, onReselect, glass, accentColor,
        foldAlignment, searchBarContent = null, searchActivation = FluidTabSearchActivation.Automatic)
}

/**
 * La forma a elenco con la ricerca (F8.37): le voci con [FluidTabItem.role] `Search` o `Prominent` vanno nel tondo
 * accanto alla pillola, e con [searchActivation] `SearchTabSelection` e un [searchBarContent] scegliere la ricerca apre
 * il campo nel tondo, come nella forma a DSL. Un overload e non due parametri in coda: [searchActivation] non ha valore di
 * serie, così nessuna chiamata di prima arriva qui.
 */
@Composable
@Suppress("ModifierParameter") // stessa posizione di `modifier` della forma a elenco di prima
fun FluidFloatingTabBar(
    items: List<FluidTabItem>,
    selectedRoute: String?,
    onSelect: (FluidTabItem) -> Unit,
    scrollConnection: FluidFloatingTabBarScrollConnection,
    backdrop: GlassBackdropState? = null,
    modifier: Modifier = Modifier,
    onReselect: (FluidTabItem) -> Unit = {},
    glass: FluidFloatingTabBarGlass = FluidFloatingTabBarGlass(),
    accentColor: Color? = null,
    foldAlignment: Alignment.Horizontal = Alignment.Start,
    searchBarContent: (@Composable (Modifier) -> Unit)? = null,
    searchActivation: FluidTabSearchActivation,
) = FluidFloatingTabBarFromItems(
    items, selectedRoute, onSelect, scrollConnection, backdrop, modifier, onReselect, glass, accentColor,
    foldAlignment, searchBarContent, searchActivation,
)

private object AdaptivePrimaryActionKey

@Composable
internal fun FluidFloatingTabBarFromItems(
    items: List<FluidTabItem>,
    selectedRoute: String?,
    onSelect: (FluidTabItem) -> Unit,
    scrollConnection: FluidFloatingTabBarScrollConnection,
    backdrop: GlassBackdropState?,
    modifier: Modifier,
    onReselect: (FluidTabItem) -> Unit,
    glass: FluidFloatingTabBarGlass = FluidFloatingTabBarGlass(),
    accentColor: Color? = null,
    foldAlignment: Alignment.Horizontal = Alignment.Start,
    searchBarContent: (@Composable (Modifier) -> Unit)?,
    searchActivation: FluidTabSearchActivation,
    primaryAction: FluidNavigationPrimaryAction? = null,
) {
    if (items.isEmpty()) return
    FluidFloatingTabBar(
        selectedTabKey = selectedRoute,
        scrollConnection = scrollConnection,
        modifier = modifier,
        backdrop = backdrop,
        glass = glass,
        accentColor = accentColor,
        foldAlignment = foldAlignment,
        searchBarContent = if (primaryAction == null) searchBarContent else null,
        searchActivation = searchActivation,
    ) {
        // F8.37: chi sta nel tondo. La prominente sempre; la ricerca se non c'e' una prominente (allora rientra fra le
        // schede col suo titolo, come nella forma a DSL).
        val prominent = items.any { it.role == FluidTabRole.Prominent }
        items.forEach { item ->
            val onClick = { if (item.route == selectedRoute) onReselect(item) else onSelect(item) }
            if (primaryAction == null && item.role != FluidTabRole.Standard) {
                val inCircle = item.role == FluidTabRole.Prominent || !prominent
                standaloneTab(
                    key = item.route,
                    // Nel tondo il titolo non si mostra: il nome per TalkBack sta sul glifo, e `selected` lo mette il
                    // tondo stesso (con `Role.Tab`). Fra le schede e' una scheda come le altre.
                    icon = {
                        FluidIcon(
                            imageVector = item.barIcon,
                            contentDescription = if (inCircle) item.label else null,
                            modifier = if (inCircle) Modifier else Modifier.fluidTabSelected(item.route == selectedRoute),
                        )
                    },
                    role = item.role,
                    onClick = onClick,
                    title = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                return@forEach
            }
            tab(
                key = item.route,
                // FT-02a (R36): una riga coi puntini, così una scritta che non ci sta nemmeno rimpicciolita finisce in «…»
                // (FloatingTabLabelPolicy) invece di perdere una lettera per lato.
                title = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                // Se è la scheda scelta: lo diceva già FluidTabBar, che adesso passa di qui. Sul glifo
                // e non sulla scheda, che la barra costruisce da sé e che è un `clickable`: unisce la
                // semantica dei figli alla propria. Le copie nascoste della riga (quella che la
                // pillola campiona) la cancellano, quindi non si raddoppia.
                // 4.0: ogni scheda mette la sua icona piena, se l'app l'ha data (`FluidTabItem.filledIcon`: in
                // Apple sono piene anche le non scelte, la scelta la dicono pillola e colore); la taglia (28 dp) e
                // l'inchiostro li da' la barra.
                icon = {
                    FluidIcon(
                        imageVector = item.barIcon,
                        contentDescription = null,
                        modifier = Modifier.fluidTabSelected(item.route == selectedRoute),
                    )
                },
                onClick = onClick,
                // pm-f1/ge (E01): il segno della voce, se c'e'. Null e' la scheda di sempre.
                badge = item.badge,
            )
        }
        if (primaryAction != null) {
            standaloneTab(
                key = AdaptivePrimaryActionKey,
                icon = { FluidIcon(primaryAction.icon, primaryAction.label) },
                anchor = FluidStandaloneAnchor.PinnedEnd,
                onClick = primaryAction.onClick,
            )
        }
    }
}

interface FluidFloatingTabBarScope {
    /**
     * Adds a regular tab to the floating tab bar.
     *
     * @param key Unique identifier for the tab
     * @param title Composable content for the tab title
     * @param icon Composable content for the tab icon
     * @param onClick Callback invoked when the tab is clicked
     * @param indication Touch feedback for this tab **in the inline bar**, where the tab is the
     * only thing on screen and nothing else answers a touch. The expanded row ignores it and
     * draws none: there the puck is the indication, and it now leaves with the finger rather than
     * waiting for the navigation, so a ripple underneath is the same answer given twice and half
     * a beat early. **Null by default since 3.0 (fase 9):** the inline tab answers with the finger's
     * glow on its glass and a `Tap`, like every glass control, and a Material ripple under that is a
     * third answer to one touch. An app that wants its own passes it here. It is the **last**
     * parameter, so a trailing lambda (`tab(…) { ripple() }`) is the indication, as it always was.
     *
     * Per una zona col segno c'e' l'overload con `badge` (3.1.0): questa firma e' quella della 3.0 e
     * resta identica, perche' un'app che chiama `tab` (o che implementa questa interfaccia) compili e
     * si comporti come prima.
     */
    fun tab(
        key: Any,
        title: @Composable () -> Unit,
        icon: @Composable () -> Unit,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)? = null
    )

    /**
     * Una zona **col segno** (3.1.0, pm-f1/ge E01): come l'altro `tab`, piu' [badge].
     *
     * [badge] e' il segno sull'icona della zona, un pallino o un numero ([FluidTabBadge]). Lo disegna la
     * barra, in tutte le copie della scheda (la riga nascosta che la pillola guarda e l'icona ridisegnata
     * sopra di lei), **solo a barra aperta**: ripiegata non compare. La frase per TalkBack va sul nodo
     * della zona («Chat, novita'»); il segno e' muto e non si tocca. Null: la scheda di sempre, stesso
     * albero e stesse misure (comodo per `badge = if (nuove) FluidTabBadge.Dot else null`).
     *
     * **Perche' un overload e non un parametro in coda.** L'ultimo parametro della firma della 3.0 e'
     * una lambda ([indication]): un `badge` aggiunto dopo di lei toglieva la lambda finale a chi la usava.
     * Qui [badge] e' **obbligatorio** e sta al **quarto** posto, accanto all'icona su cui si disegna, dove
     * la firma della 3.0 ha `onClick` (una lambda, mai null): nessuna chiamata scritta per la 3.0 puo'
     * arrivare a questa funzione, nemmeno `tab(k, t, i, o, null)`, che al quinto posto avrebbe trovato due
     * tipi nullable non confrontabili e sarebbe diventata ambigua. [indication] resta l'ultima, quindi la
     * lambda finale e' l'indicazione anche qui. Si chiama per nome:
     * `tab(key = …, title = …, icon = …, onClick = …, badge = …)`.
     *
     * Di serie inoltra all'altro `tab` **senza** il segno: un'implementazione di questa interfaccia
     * scritta per la 3.0 compila com'era e ignora il segno. La barra dell'engine lo ridefinisce e lo
     * disegna.
     */
    fun tab(
        key: Any,
        title: @Composable () -> Unit,
        icon: @Composable () -> Unit,
        badge: FluidTabBadge?,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)? = null
    ) {
        tab(key = key, title = title, icon = icon, onClick = onClick, indication = indication)
    }

    /**
     * Adds a standalone tab to the floating tab bar.
     *
     * Note: Calling this method more than once will override the previous standalone tab value.
     *
     * **Non e' una zona** (pm-f1/ge, E03): e' un tasto accanto alla pillola — la ricerca che cresce nel
     * campo, o un'azione primaria come «Scrivi» che resta visibile anche a barra ripiegata. Per TalkBack
     * si annuncia come pulsante (`Role.Button`), mai come scheda scelta o da scegliere. Per un'azione,
     * la sua `key` non va mai passata come `selectedTabKey` (non cambia la zona in cui si e'), il nome per
     * TalkBack sta nella `contentDescription` dell'icona (il [title] non si mostra) e non si usa con
     * `searchMode` (il cerchio crescerebbe nel campo di ricerca).
     *
     * @param key Unique identifier for the standalone tab
     * @param icon Composable content for the tab icon
     * @param onClick Callback invoked when the tab is clicked
     * @param indication Optional indication provider for touch feedback. Null by default since 3.0
     * (fase 9): the circle already answers with the finger's glow and a `Tap`, and a Material
     * ripple on top was a second answer to the same touch.
     * @param title Composable content for the tab title. Never actually shown —
     * the standalone tab is always an icon-only floating circle, in both inline
     * and expanded states (see InlineStandaloneTab / ExpandedStandaloneTab).
     */
    fun standaloneTab(
        key: Any,
        icon: @Composable () -> Unit,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)? = null,
        title: @Composable () -> Unit = {}
    )

    /** Search cede il tondo a Prominent. Il titolo serve quando la ricerca rientra nel gruppo. */
    fun standaloneTab(
        key: Any,
        icon: @Composable () -> Unit,
        role: FluidTabRole,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)? = null,
        title: @Composable () -> Unit = {},
    ) = standaloneTab(key, icon, onClick, indication, title)

    /**
     * Il tasto azione accanto alla pillola con il suo **posto** (F8.39, M-04 di Pampa Mail): come l'altro
     * `standaloneTab`, piu' [anchor].
     *
     * Con [FluidStandaloneAnchor.PinnedEnd] il tasto sta al bordo finale della barra e non si muove: stesso posto e
     * stessa taglia (l'altezza della barra aperta, 62 dp) a barra aperta e ripiegata, come «Scrivi» nella Mail di
     * iOS 26 mentre la barra sotto si ripiega. Vedi [FluidStandaloneAnchor] per dove vanno la pillola e la scheda
     * ripiegata. Con [FluidStandaloneAnchor.FollowsBar] e' il tasto di sempre.
     *
     * [anchor] sta al **terzo** posto e non in coda, come il `badge` di `tab`: in coda avrebbe tolto la lambda
     * finale a chi la usa, e al terzo posto nessuna chiamata scritta prima puo' arrivare qui (l'altro ha una
     * lambda, quello col ruolo un [FluidTabRole]). Si chiama per nome:
     * `standaloneTab(key = …, icon = …, anchor = FluidStandaloneAnchor.PinnedEnd, onClick = …)`.
     *
     * Di serie inoltra all'altro `standaloneTab` **senza** il posto: un'implementazione di questa interfaccia
     * scritta prima compila com'era e lo ignora. La barra dell'engine lo ridefinisce.
     */
    fun standaloneTab(
        key: Any,
        icon: @Composable () -> Unit,
        anchor: FluidStandaloneAnchor,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)? = null,
        title: @Composable () -> Unit = {},
    ) = standaloneTab(key, icon, onClick, indication, title)

}

/**
 * Dove sta il tasto azione accanto alla pillola (`standaloneTab` senza ruolo; F8.39, M-04 di Pampa Mail).
 *
 * - [FollowsBar], di serie: com'e' sempre stato. A barra aperta il tasto e la pillola sono un gruppo centrato; a
 *   barra ripiegata si stringono verso `foldAlignment` e il tasto passa da 62 a 52 dp.
 * - [PinnedEnd]: il tasto sta **fermo** al bordo finale della barra (a destra, a sinistra in una lingua da destra a
 *   sinistra), alto quanto la barra aperta, nello stesso punto a barra aperta e ripiegata: la mano lo ritrova dove
 *   l'ha lasciato. A barra aperta la pillola resta centrata nello spazio che il tasto le lascia (sul telefono e'
 *   esattamente dove stava); a barra ripiegata la scheda in linea va verso `foldAlignment` in quello spazio,
 *   centrata in altezza sul tasto. Ripiegata la barra resta alta quanto il tasto, e il bordo dello scorrimento delle
 *   schermate segue quell'altezza. Con un accessorio (il lettore) il tasto e' gia' al bordo e prende la stessa
 *   taglia fissa. Non vale per la ricerca e per la destinazione prominente ([FluidTabRole]), che hanno il loro posto.
 */
enum class FluidStandaloneAnchor { FollowsBar, PinnedEnd }

/**
 * Plain release-triggered [clickable]. Firing on finger-DOWN (the old behaviour)
 * meant any touch that turned into a scroll or a puck drag still navigated first —
 * "opens a screen even when I didn't drop the puck". Release-fire lets Compose's
 * touch-slop arbitration cancel the tap when the gesture becomes a drag/scroll, so
 * only a real tap navigates. Keeps the custom [indication].
 */
@Composable
private fun Modifier.tapClickable(
    indication: Indication?,
    onClick: () -> Unit,
    /**
     * Cosa si sente al tocco: di serie `Tap`, un colpo (3.0, fase 9). Sulla riga aperta la pillola
     * ha la sua aptica (un tick per scheda attraversata) ma un tocco su una scheda non la fa
     * muovere finche' l'app non ha navigato: senza questo, toccare una scheda era l'unico gesto
     * della barra a non dire niente alla mano. Un colpo, e solo dal vocabolario; la rete dei 70 ms
     * lo fonde con quello che l'app suona a sua volta.
     */
    haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
    /**
     * Il ruolo per TalkBack (pm-f1/ge, E03): `Role.Button` per il cerchio accanto alla pillola, che e'
     * un tasto e non una zona. Null (di serie) per le schede, che restano come erano.
     */
    role: Role? = null,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalFluidHaptics.current
    // Il fuoco da tastiera: Tab entra prima nella barra, e una scheda col fuoco non si
    // distingueva dalle altre. Un velo dell'accento dentro la sagoma della scheda (il clip sta
    // prima di questo modificatore); al tocco il fuoco non arriva, e niente cambia.
    val focused by interactionSource.collectIsFocusedAsState()
    val focusWash = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    return this
        .drawBehind { if (focused) drawRect(focusWash) }
        .clickable(
            onClick = {
                if (haptic != null) haptics.play(haptic)
                onClick()
            },
            indication = indication,
            interactionSource = interactionSource,
            role = role
        )
}

@Composable
@Suppress("ModifierParameter") // codice vendorizzato: tabBarContentModifier e' il pannello di vetro della barra (vedi il KDoc di FluidFloatingTabBar), non il modifier del chiamante
private fun SharedTransitionScope.InlineBar(
    scope: FluidFloatingTabBarScopeImpl,
    selectedTabKey: Any?,
    accessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)?,
    isAccessoryShared: Boolean,
    onInlineTabClick: () -> Unit,
    onFoldedSelection: (FluidFloatingTabBarTab) -> Unit,
    colors: FluidFloatingTabBarColors,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    elevations: FluidFloatingTabBarElevations,
    tabBarContentModifier: Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope,
    foldAlignment: Alignment.Horizontal,
    anchoredWidthPx: Int?,
) {
    // ENG-NEW-03 (Pampa Mail, R36): la pillola ripiegata c'è sempre, anche quando la rotta scelta non è una scheda.
    val inlineTab = fluidFoldedInlineTab(scope, selectedTabKey)
    val standaloneTab = scope.standaloneTab
    val tabs = scope.tabs
    val liveTabs by rememberUpdatedState(tabs)
    val commit by rememberUpdatedState(onFoldedSelection)
    var preview by remember(selectedTabKey) { mutableStateOf<Any?>(null) }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val haptics = LocalFluidHaptics.current
    val scrub = if (inlineTab == null || tabs.size <= 1) Modifier else Modifier.pointerInput(
        inlineTab.key, tabs.map { it.key }, direction,
    ) {
        var position = 0f
        detectDragGesturesAfterLongPress(
            onDragStart = {
                position = liveTabs.indexOfFirst { it.key == inlineTab.key }.coerceAtLeast(0).toFloat()
                preview = inlineTab.key
            },
            onDragCancel = { preview = null },
            onDragEnd = {
                val target = liveTabs.firstOrNull { it.key == preview }
                preview = null
                if (target != null && target.key != inlineTab.key) commit(target)
            },
        ) { change, delta ->
            change.consume()
            position = (position + direction * delta.x / size.width.coerceAtLeast(1)).coerceIn(0f, liveTabs.lastIndex.toFloat())
            val next = liveTabs[position.roundToInt()].key
            if (next != preview) haptics.play(FluidHapticEvent.Tick)
            preview = next
        }
    }

    // Alone on the screen, and therefore bigger.
    //
    // Folded, this pill is the *only* navigation left: everything else has gone, and what remains
    // has to be found and hit without looking. At the open bar's tab height it reads as a leftover
    // rather than as the way back, which is a strange thing for the one control on screen to be.
    // Not when something stands beside it — an accessory band or the search circle — because then
    // it is one of a row and has to match the row.
    val solo = accessory == null && standaloneTab == null
    val inlineFloor = if (solo) sizes.inlineSoloHeight else sizes.inlineHeight

    val anchoredWidth = anchoredWidthPx?.let { with(LocalDensity.current) { it.toDp() } }
    // F8.39 (M-04): il tasto azione fermo al bordo finale. La riga resta larga quanto la barra, il tasto ci sta in fondo
    // alla taglia della barra aperta, e la scheda va verso [foldAlignment] nello spazio che resta.
    val pinned = scope.pinnedStandalone && anchoredWidth == null
    // With an accessory the row spans the full width ([tab][accessory][standalone],
    // iOS 26 Apple Music style); without one it packs to [foldAlignment].
    Row(
        horizontalArrangement = Arrangement.spacedBy(tabBarGap(sizes, scope.standaloneTab?.role)),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (anchoredWidth != null) Modifier.width(anchoredWidth) else Modifier.fillMaxWidth())
            .then(if (accessory == null && anchoredWidth == null && !pinned) Modifier.wrapContentWidth(foldAlignment) else Modifier)
            .height(IntrinsicSize.Max)
            // Only without an accessory. With one, the band — a now-playing pill, two lines of
            // text and a progress line — is what decides how tall this row is, and a floor that
            // disagreed with it would leave the accessory and the tab beside it different heights.
            .then(
                if (accessory == null) {
                    Modifier.defaultMinSize(minHeight = inlineFloor)
                } else {
                    Modifier
                }
            )
    ) {
        if (inlineTab != null) {
            val shown = tabs.firstOrNull { it.key == preview } ?: inlineTab
            // F8.75b: ripiegata, la scheda riapre la barra e basta (vedi `LocalFluidTabBarFoldedTapClicks`).
            val foldedTapClicks = LocalFluidTabBarFoldedTapClicks.current
            WithTabBarPlane(LocalTabBarField.current?.group) {
                InlineTab(
                    inlineTab = shown,
                    selected = (preview ?: inlineTab.key) == selectedTabKey,
                    // F8.73 (M-86): il pallino di un segno che chiede di vedersi anche ripiegato.
                    foldedBadge = fluidFoldedTabBadge(shown.key, tabs.map { it.key to it.badge }),
                    onInlineTabClick = {
                        onInlineTabClick()
                        if (foldedTapClicks) shown.onClick()
                    },
                    shapes = shapes,
                    sizes = sizes,
                    colors = colors,
                    elevations = elevations,
                    animatedVisibilityScope = animatedVisibilityScope,
                    tabBarContentModifier = tabBarContentModifier,
                    // Alone, it takes the whole floor and squares itself off, so the bigger height
                    // is a bigger *button* and not a bigger gap around the same icon. In a row it
                    // stays content-sized, because there the thing it has to match is its neighbour.
                    modifier = when {
                        solo -> scrub
                            .fillMaxHeight()
                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                        // M-04: lo spazio prima del tasto fermo, e la scheda dentro verso [foldAlignment].
                        pinned && accessory == null -> Modifier.weight(1f).wrapContentWidth(foldAlignment).then(scrub)
                        else -> scrub
                    }
                )
            }
        }

        if (accessory != null) {
            WithTabBarPlane(LocalTabBarField.current?.player) {
                InlineAccessory(
                    accessory = accessory,
                    isAccessoryShared = isAccessoryShared,
                    shapes = shapes,
                    colors = colors,
                    elevations = elevations,
                    tabBarContentModifier = tabBarContentModifier,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        if (accessory == null && anchoredWidth != null && inlineTab != null) Spacer(Modifier.weight(1f))
        // M-04 senza schede: il tasto resta comunque in fondo.
        if (pinned && accessory == null && inlineTab == null) Spacer(Modifier.weight(1f))
        if (standaloneTab != null) {
            InlineStandaloneTab(
                standaloneTab = standaloneTab,
                selected = standaloneTab.role != FluidTabRole.Standard && standaloneTab.key == selectedTabKey,
                shapes = shapes,
                sizes = sizes,
                colors = colors,
                elevations = elevations,
                animatedVisibilityScope = animatedVisibilityScope,
                tabBarContentModifier = tabBarContentModifier,
                // fillMaxHeight() + the row's IntrinsicSize.Max is supposed to
                // match this to the docked mini player's height, but intrinsic
                // measurement can under-report the mini player's actual
                // (dynamically-measured) content height — floor it explicitly
                // so the standalone tab pill can't end up shorter.
                modifier = if (pinned) {
                    // M-04: la taglia della barra aperta e il suo fondo, gli stessi di [ExpandedBar].
                    Modifier.align(Alignment.Bottom).size(sizes.barHeight)
                } else {
                    Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .fillMaxHeight()
                        // Height-first: aspectRatio resolves from maxWidth by default,
                        // so on a narrow bar the leftover width — not the row height —
                        // decided the circle's diameter and it came out smaller than the
                        // bar beside it.
                        .aspectRatio(1f, matchHeightConstraintsFirst = true)
                }
            )
        }
    }
}

/**
 * ENG-NEW-03 (Pampa Mail, R36) · La scheda che la pillola ripiegata mostra: quella scelta ([FluidFloatingTabBarScopeImpl.getInlineTab],
 * con l'ultima scelta e il ritorno dalla ricerca), e se nessuna regola la trova **la prima scheda** (non la ricerca). Fino
 * alla R36 il «nessuna» lasciava la barra ripiegata senza la pillola: col tasto azione fermo in fondo (lo «Scrivi» di
 * Mail) restava il solo tasto, che è esattamente quello che Mail ha visto scorrendo veloce 50.000 righe (la scheda scelta
 * non riconosciuta, per esempio una rotta con argomenti e nessuna scelta precedente ricordata dalla barra appena
 * ricomposta). Toccata, la pillola riapre la barra e basta (F8.75b): mostrarne una non sceglie niente. Null solo senza
 * schede. Pura.
 */
internal fun fluidFoldedInlineTab(
    scope: FluidFloatingTabBarScopeImpl,
    selectedTabKey: Any?,
    searching: Boolean = false,
): FluidFloatingTabBarTab? =
    scope.getInlineTab(selectedTabKey, searching)
        ?: scope.tabs.firstOrNull { it.role != FluidTabRole.Search }
        ?: scope.tabs.firstOrNull()

/** Il centro di una cella è il suo indice intero, anche quando il primo indice è a destra. */
internal fun tabBarSlot(x: Float, width: Float, start: Float, cell: Float, count: Int, ltr: Boolean): Float {
    val fromStart = if (ltr) x else width - x
    return ((fromStart - start) / cell.coerceAtLeast(1f) - 0.5f).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
}

/** R5 T6: varco 0,106–0,117 H. Una spaziatura esplicita della app prevale. */
internal fun tabBarGap(sizes: FluidFloatingTabBarSizes, role: FluidTabRole?): Dp =
    if (role != null && role != FluidTabRole.Standard && sizes.componentSpacing == FluidFloatingTabBarDefaults.Spacing)
        sizes.barHeight * 0.115f else sizes.componentSpacing

private val TabBarOccupiedHeight = HorizontalAlignmentLine(::maxOf)

internal enum class TabBarPiece { Group, Standalone, Accessory, Search }

/** R4 B2 per analogia (535 ms), F3.4/R7 per il cambio di faccia. La geometria e l'inchiostro
 * leggono la stessa fase anche quando «Fine» inverte il viaggio prima che sia arrivato. */
internal fun tabSelectionRect(from: Rect, to: Rect, phase: Float): Rect =
    lerpRect(from, to, FluidMotion.EaseInOut.transform(phase.coerceIn(0f, 1f)))

internal fun tabSelectionLook(phase: Float, actions: Boolean): GlassContentLook {
    val role = if (actions) GlassContentRole.Enter else GlassContentRole.Exit
    // Il cambio di mano senza sovrapposizione di F3.4 vale anche quando la GPU può sfocare.
    return GlassContentLook(GlassContentCurves.alpha(role, phase, blurAvailable = false),
        GlassContentCurves.scale(role, phase), GlassContentCurves.blur(role, phase) * GlassContentDefaults.PeakBlur)
}

private fun Modifier.selectionInk(clock: State<Float>, actions: Boolean) = graphicsLayer {
    val look = tabSelectionLook(clock.value, actions)
    alpha = look.alpha
    scaleX = look.scale
    scaleY = look.scale
    renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && alpha > 0f && look.blur > 0f)
        glassContentBlurEffect(glassContentSigmaPx(look.blur, FluidMetrics.BarIconSize.toPx())) else null
}

/** Il risolutore decide quali comandi entrano. La pillola li ospita in ordine di lettura. */
internal class TabSelectionSlots(resolved: FluidToolbarResolved, hasTwoPieces: Boolean) {
    private val visible = resolved.elements.filterNot { it.inOverflow }
    val more = visible.singleOrNull { it.item.id == FluidToolbarOverflowId }?.takeIf { hasTwoPieces && visible.size > 1 }
    val main = visible.filterNot { it === more }
    val mainWidth = main.sumOf { it.widthDp.toDouble() }.toFloat()
}

private class TabBarPaneMeasure {
    var constraints = Constraints()
    var natural = IntSize.Zero
    var dx = 0
    var dy = 0
}

internal class TabSelectionStage(val clock: State<Float>) {
    val sources = mutableStateMapOf<TabBarPiece, Rect>()
    var host by mutableStateOf(Rect.Zero)
    var moving by mutableStateOf(false)
    var main by mutableStateOf(TabBarPiece.Group)
    var mainWidth by mutableStateOf(0f)
    var moreWidth by mutableStateOf(0f)
    var height by mutableStateOf(0f)
    var gap by mutableStateOf(0f)
    var rtl by mutableStateOf(false)

    fun rect(piece: TabBarPiece): Rect? {
        val from = sources[piece] ?: return null
        if (host.isEmpty || mainWidth <= 0f) return from
        val total = mainWidth + moreWidth + if (moreWidth > 0f) gap else 0f
        val left = host.center.x - total / 2f
        val mainLeft = if (rtl) left + total - mainWidth else left
        val top = host.bottom - height
        val target = when {
            piece == main -> Rect(mainLeft, top, mainLeft + mainWidth, host.bottom)
            piece == TabBarPiece.Standalone && moreWidth > 0f -> {
                val x = if (rtl) left else left + total - moreWidth
                Rect(x, top, x + moreWidth, host.bottom)
            }
            else -> {
                // Il tondo senza «Altro» chiude il varco e confluisce sul bordo del vetro vicino.
                val inset = minOf(height, mainWidth) / 2f
                val x = if (rtl) mainLeft + inset else mainLeft + mainWidth - inset
                val point = Offset(x, top + height / 2f)
                Rect(point, point)
            }
        }
        return tabSelectionRect(from, target, clock.value)
    }
}

private val LocalTabBarSelection = staticCompositionLocalOf<TabSelectionStage?> { null }

/** F8.105 · Quanto è ritirata la barra: il più avanti fra il ritiro della pagina ([page], le barre del visore) e il velo. */
private class TabBarVeil(
    private val page: FluidToolbarMinimizeProgress?,
    private val veil: Animatable<Float, AnimationVector1D>,
    override val reducedMotion: Boolean,
) : FluidToolbarMinimizeProgress {
    override val progress: Float get() = maxOf(page?.progress ?: 0f, veil.value)
}

/**
 * F8.105 · La barra che si ritira davanti a una pagina senza tasti in basso: TalkBack non la legge e il dito non la tocca
 * già mentre va via. Ritirata del tutto non si posa ([fluidToolbarMinimizeLayer]) e il dito arriva alla pagina sotto.
 */
private fun Modifier.tabBarWithdrawn(): Modifier = clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

private data class TabBarSelectionTarget(
    val declaration: FluidToolbarDeclaration,
    val context: CompositionLocalContext?,
    val owner: Any?,
)

@Composable
private fun TabBarSelectionHost(
    chrome: FluidChromeController?, declaration: FluidToolbarDeclaration?, context: CompositionLocalContext?,
    contextOwner: Any?,
    replacing: Boolean, clock: State<Float>, sizes: FluidFloatingTabBarSizes, group: Boolean, standalone: Boolean,
    content: @Composable () -> Unit,
) {
    if (chrome == null) { content(); return }
    val stage = remember(clock) { TabSelectionStage(clock) }
    val last = remember { mutableStateOf<TabBarSelectionTarget?>(null) }
    val current = declaration?.let { TabBarSelectionTarget(it, context, contextOwner) }
    SideEffect {
        if (current != null || !replacing) last.value = current
        stage.moving = replacing
    }
    val shown = current ?: last.value
    BoxWithConstraints(Modifier.onGloballyPositioned { stage.host = it.unclippedBoundsInRoot() }, propagateMinConstraints = true) {
        val muted = if (replacing) Modifier.clearAndSetSemantics { } else Modifier
        CompositionLocalProvider(LocalTabBarSelection provides stage) {
            Box(muted, propagateMinConstraints = true) { content() }
        }
        if (replacing && shown != null) {
            // Intercetta mouse e dito anche nello spazio fra i vetri. I comandi attuali sono sopra.
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            })
            val available = if (constraints.hasBoundedWidth) maxWidth.value else stage.host.width / LocalDensity.current.density
            val field = LocalTabBarField.current
            val namespace = field?.namespace ?: rememberFluidGlassNamespace()
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val seats: @Composable () -> Unit = {
                val model = fluidToolbarModelOf(shown.declaration, null)
                val metrics = fluidBottomBarMetrics()
                val resolved = remember(model, available, metrics) {
                    // F8.110: con le forme ricche (le scritte sotto le icone) la capsula si fa alta quanto la tab bar.
                    resolveFluidToolbarFitting(model, available, metrics = metrics, bar = FluidToolbarBar.Bottom)
                }
                val slots = remember(resolved, group, standalone) { TabSelectionSlots(resolved, group && standalone) }
                val density = LocalDensity.current
                val primary = if (group) TabBarPiece.Group else TabBarPiece.Standalone
                val visible by remember(clock) { derivedStateOf { tabSelectionLook(clock.value, true).alpha > 0f } }
                SideEffect {
                    stage.main = primary
                    stage.mainWidth = slots.mainWidth * density.density
                    stage.moreWidth = (slots.more?.widthDp ?: 0f) * density.density
                    stage.gap = sizes.componentSpacing.value * density.density
                    stage.height = resolved.metrics.heightDp * density.density
                    stage.rtl = rtl
                }
                @Composable fun faces(piece: TabBarPiece, items: List<FluidToolbarElement>) {
                    if (items.isEmpty()) return
                    Box(Modifier.layout { child, constraints ->
                        val r = stage.rect(piece)
                        val w = r?.width?.roundToInt() ?: 0
                        val h = r?.height?.roundToInt() ?: 0
                        val face = child.measure(Constraints.fixed(w, h))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            if (r != null) face.place((r.left - stage.host.left).roundToInt(), (r.top - stage.host.top).roundToInt())
                        }
                    }.clip(FluidCapsuleShape), contentAlignment = Alignment.Center) {
                        Row(Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                            .selectionInk(clock, actions = true)) {
                            FluidToolbarSelectionSlots(shown.declaration, resolved, items, FluidGlassQualifiedId(namespace, piece),
                                interactive = declaration != null && visible)
                        }
                    }
                }
                faces(primary, slots.main)
                slots.more?.let { faces(TabBarPiece.Standalone, listOf(it)) }
            }
            // matchParentSize: i bersagli non partecipano alla misura della barra di navigazione.
            Box(Modifier.matchParentSize(), propagateMinConstraints = true) {
                val page = shown.context
                val onPlane: @Composable () -> Unit = {
                    CompositionLocalProvider(LocalFluidGlassContainer provides field?.group,
                        LocalContentColor provides floatingBarContentColor(LocalContentColor.current, MaterialTheme.colorScheme),
                        content = seats)
                }
                // R39.1 · PS-04: la selezione può passare da una pagina all'altra; i local della prima non si riscrivono.
                if (page == null) onPlane() else HostBarPageContext(page, shown.owner ?: page, onPlane)
            }
        }
    }
}

private class TabBarField(
    initialBackdrop: GlassBackdropState, val namespace: FluidGlassNamespace, val tint: GlassTint,
    val group: FluidGlassContainerState, val standalone: FluidGlassContainerState,
    val player: FluidGlassContainerState, val accent: Color,
) {
    /**
     * M5b · Il fondale che i pannelli rifrangono: uno stato del campo, non una sua chiave. Fino a M5 il campo era
     * ricordato col fondale fra le chiavi, e a ogni cambio di scheda (la pagina nuova porta il suo fondale) si rifaceva:
     * un campo nuovo in un locale statico, quindi tutta la barra ricomposta, il fermo dell'animazione rifatto e il suo
     * effetto ripartito, nel fotogramma dopo il tocco (diagnosi `pillola`, punto (c)). Ora cambia solo chi lo legge.
     */
    var backdrop: GlassBackdropState by mutableStateOf(initialBackdrop)

    /**
     * M5b · Il riquadro del gruppo a riposo, dal fotogramma in cui la barra cambia posa (piega o riapertura) a quello in
     * cui il piano parte: il viaggio comincia **un fotogramma dopo** il cambio, quando il piano ha misurato i pezzi nuovi.
     * In quel fotogramma la barra della posa nuova è già composta (la sola casetta, o le cinque schede) dentro il vetro
     * della posa vecchia: sul Tab S9, all'inizio di ogni piega, la capsula larga con la sola casetta per 9–25 ms, poi la
     * barra intera, poi la piega. Con questo riquadro [travellingBounds] risponde come al primo fotogramma del viaggio:
     * l'inchiostro in volo nella posa di partenza, il pannello nuovo nascosto. Null altrimenti.
     */
    var pendingFrom: androidx.compose.ui.geometry.Rect? by mutableStateOf(null)

    /** Il cambio di posa a cui appartiene [pendingFrom]: lo toglie solo l'effetto di quel cambio. */
    var pendingToken = 0

    private val groupId = FluidGlassQualifiedId(namespace, TabBarPiece.Group)

    /** M5b: dove sta adesso a riposo il gruppo, nel contenitore (il punto di partenza di un viaggio che parte). */
    fun groupRest(): androidx.compose.ui.geometry.Rect? = group.restBoundsOf(groupId)
    var expandedWidth by mutableIntStateOf(0)
    var compactWidth by mutableIntStateOf(0)

    var expandedLayout: LayoutCoordinates? = null
    private val centers = mutableMapOf<Pair<Any, Boolean>, Offset>()
    private var blurRadius = 0f
    private var blurEffect: BlurEffect? = null

    fun isMoving() = group.stage != null || standalone.stage != null || player.stage != null

    fun leavingBlur(radius: Float): BlurEffect? {
        if (radius <= 0.1f) return null
        if (radius != blurRadius) {
            blurRadius = radius
            blurEffect = BlurEffect(radius, radius)
        }
        return blurEffect
    }

    fun recordCenter(key: Any, label: Boolean, child: LayoutCoordinates) {
        val parent = expandedLayout?.takeIf { it.isAttached } ?: return
        val local = parent.localPositionOf(child, Offset(child.size.width / 2f, child.size.height / 2f))
        centers[key to label] = local - Offset(parent.size.width / 2f, parent.size.height / 2f)
    }

    fun center(key: Any, label: Boolean) = centers[key to label]

    fun travellingBounds(): androidx.compose.ui.geometry.Rect? {
        if (compactWidth == 0 || expandedWidth <= compactWidth) return null
        // M5b: il fotogramma del cambio di posa, prima che il piano parta (vedi [pendingFrom]).
        if (group.stage == null) return pendingFrom
        val flight = group.flightOf(groupId) ?: return null
        return flight.bounds.takeUnless { flight.still || flight.bounds.width < compactWidth - 1f ||
            flight.bounds.width > expandedWidth + 1f }
    }
}

@Composable
private fun WithTabBarPlane(plane: FluidGlassContainerState?, content: @Composable () -> Unit) {
    if (plane == null) content() else CompositionLocalProvider(LocalFluidGlassContainer provides plane, content = content)
}

internal fun tabBarInkExtent(width: Float, expanded: Float, compact: Float): Float =
    if (expanded <= compact) 0f else ((width - compact) / (expanded - compact)).coerceIn(0f, 1f)

private fun Modifier.recordTabCenter(field: TabBarField?, tab: Any, label: Boolean = false): Modifier =
    if (field == null) this else onGloballyPositioned { field.recordCenter(tab, label, it) }

internal fun tabBarInkOffset(openOffset: Float, extent: Float) = openOffset * extent * extent

internal fun tabBarLeavingAlpha(extent: Float): Float {
    val u = ((extent - 0.5f) * 2f).coerceIn(0f, 1f)
    return u * u * u * u * u
}

/** S9, sui campioni WWDC25 284 f5416–17: scritta nitida a 67 ms, solo il glifo entro 100 ms. */
internal fun tabBarKeptTitleAlpha(extent: Float): Float {
    val u = ((extent - 0.31f) / (0.47f - 0.31f)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/** La scritta segue il glifo conservando la distanza della cella aperta anche mentre svanisce. */
internal fun tabBarKeptLabelOffset(labelY: Float, glyphY: Float, extent: Float): Float =
    labelY + glyphY * (extent - 1f)

/** Inchiostro del viaggio sul palco F3. Il centro della cella raggiunge il centro del tondo. */
@Composable
private fun TabBarFlightInk(
    field: TabBarField, scope: FluidFloatingTabBarScopeImpl, selected: Any?, searching: Boolean,
    sizes: FluidFloatingTabBarSizes, modifier: Modifier,
) {
    // M5 · L'inchiostro resta composto anche a riposo, invisibile (alfa zero dal blocco del layer qui sotto, che legge il
    // viaggio in disegno). Fino a M5 si componeva al primo fotogramma della piega e si smontava nel fotogramma
    // dell'arrivo: dieci strati (glifi e titoli) composti o smontati proprio nei due fotogrammi più cari del viaggio. Al
    // PC (`M5FoldTraceTest`) il fotogramma dell'arrivo era il più caro di tutta la piega (12,8 ms contro ~1 ms dei
    // vicini), e sul telefono cade sull'ultimo pezzo del movimento: «ha uno scatto e salta un pezzo».
    // ENG-NEW-03 (R36, review): lo stesso ripiego della pillola ripiegata, così nella piega l'inchiostro in volo ha sempre
    // la sua scheda e la pillola non arriva senza icona.
    val kept = fluidFoldedInlineTab(scope, selected, searching) ?: return
    val tabs = scope.tabs
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ordinary = floatingBarContentColor(LocalContentColor.current, MaterialTheme.colorScheme)
    Box(modifier.clearAndSetSemantics { }) {
        tabs.forEachIndexed { index, tab ->
            val stays = kept.key == tab.key
            val keepsTitle = stays && tab.key == selected && !searching
            @Composable fun Ink(label: Boolean, content: @Composable () -> Unit) {
                Box(Modifier.align(Alignment.TopStart).graphicsLayer {
                    val bounds = field.travellingBounds()
                    if (bounds == null) {
                        alpha = 0f
                        renderEffect = null
                    } else {
                        val extent = tabBarInkExtent(bounds.width, field.expandedWidth.toFloat(), field.compactWidth.toFloat())
                        val titleAlpha = if (keepsTitle) tabBarKeptTitleAlpha(extent) else 0f
                        val leaving = !stays || label && !keepsTitle
                        alpha = when {
                            leaving -> tabBarLeavingAlpha(extent)
                            label -> titleAlpha
                            else -> 1f
                        }
                        renderEffect = if (leaving && alpha > 0f) field.leavingBlur((1f - alpha) * 6.dp.toPx()) else null
                        if (alpha <= 0f) return@graphicsLayer

                        val sign = if (rtl) -1f else 1f
                        val inset = sizes.tabBarContentPadding.calculateLeftPadding(if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr).toPx()
                        val span = field.expandedWidth - 2f * inset + sizes.tabSpacing.toPx()
                        val slot = ((index + 0.5f) / tabs.size - 0.5f) * span * sign
                        val originX = if (rtl) (field.group.coordinates?.size?.width ?: 0) - size.width else 0f
                        val center = field.center(tab.key, label)
                        translationX = bounds.center.x + tabBarInkOffset(center?.x ?: slot, extent) - size.width / 2f - originX
                        val offsetY = center?.y ?: (if (label) 14.dp else (-7).dp).toPx()
                        val yScale = maxOf(extent, titleAlpha)
                        val y = if (keepsTitle && label) {
                            val glyphY = field.center(tab.key, false)?.y ?: (-7).dp.toPx()
                            tabBarKeptLabelOffset(offsetY, glyphY, yScale)
                        } else offsetY * yScale
                        translationY = bounds.center.y + y - size.height / 2f
                    }
                }) { FluidGlassNested { content() } }
            }
            CompositionLocalProvider(
                LocalContentColor provides if (stays && tab.key == selected) field.accent else ordinary,
                LocalFluidIconSize provides FluidMetrics.TabBarIconSize,
                LocalTextStyle provides FluidFloatingTabBarDefaults.labelStyle(),
            ) {
                Ink(false, tab.icon)
                Ink(true, tab.title)
            }
        }
    }
}

private val LocalTabBarField = staticCompositionLocalOf<TabBarField?> { null }

/** Il riferimento verticale del palco è il fondo. Il chiamante continua a misurare la sola altezza della barra. */
@Composable
private fun TabBarFieldHost(
    modifier: Modifier,
    backdrop: GlassBackdropState?,
    sizes: FluidFloatingTabBarSizes,
    visual: FluidFloatingTabBarVisual,
    scope: FluidFloatingTabBarScopeImpl,
    selected: Any?,
    accent: Color?,
    replacing: Boolean,
    content: @Composable () -> Unit,
) {
    if (backdrop == null) {
        Box(modifier, propagateMinConstraints = true) { content() }
        return
    }
    val namespace = rememberFluidGlassNamespace()
    val tint = GlassDefaults.floatingTint()
    val searching = visual == FluidFloatingTabBarVisual.SEARCH_EXPANDED
    val motion = if (searching) FluidMotion.TabBarSearch else FluidMotion.FloatingTabFold
    var restoringPlanes by remember { mutableStateOf(false) }
    LaunchedEffect(replacing) {
        if (replacing) restoringPlanes = true
        else if (restoringPlanes) {
            // Il piano riceve i pezzi al layout e li misura nel fotogramma seguente.
            // La restituzione del tondo è già compresa nei 535 ms: registrarne la posa a
            // passo diretto evita che il piano lo faccia nascere una seconda volta per lente.
            withFrameNanos {}
            withFrameNanos {}
            restoringPlanes = false
        }
    }
    val direct = replacing || restoringPlanes
    val animation = if (direct) FluidGlassAnimation.None else remember(motion) { FluidGlassAnimation.Custom(motion) }
    val playerAnimation = if (direct) FluidGlassAnimation.None else remember { FluidGlassAnimation.Custom(FluidMotion.TabBarPlayer) }
    // M5b · I tre contenitori rifrangono il fondale della barra come il «fondale del punto» (`currentGlassBackdrop`): i
    // pannelli della barra, che rifrangono lo stesso, diventano pezzi che lo seguono (M3), e il vetro a riposo prende il
    // fondale nuovo nella stessa composizione in cui la barra lo riceve. Fino a M5 lo prendeva dall'aspetto pubblicato al
    // riposo, cioè al passo del contenitore dopo: con la ricomposizione della shell, due fotogrammi col vetro della
    // pagina vecchia a ogni cambio di scheda (Tab S9, 48 cambi su 48). Il contenuto della barra ritrova il suo fondale.
    val outerBackdrop = LocalGlassBackdrop.current
    val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
    // M5b: la posa dell'ultima composizione, per riconoscere il fotogramma del cambio (vedi `TabBarField.pendingFrom`).
    val lastPose = remember { arrayOfNulls<FluidFloatingTabBarVisual>(1) }
    val foldToken = remember { intArrayOf(0) }
    // Il lettore passa davanti ai due vetri durante l'incrocio; l'inchiostro in volo si posa sopra i corpi.
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    FluidGlassContainer(
        modifier.layout { measurable, constraints ->
            val stage = measurable.measure(constraints)
            val occupied = stage[TabBarOccupiedHeight].coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(stage.width, occupied) { stage.place(0, occupied - stage.height) }
        }, spacing = 0.dp, animation = animation, propagateMinConstraints = true,
    ) {
        val group = checkNotNull(LocalFluidGlassContainer.current)
        FluidGlassContainer(spacing = 0.dp, animation = animation, propagateMinConstraints = true) {
            val standalone = checkNotNull(LocalFluidGlassContainer.current)
            FluidGlassContainer(spacing = 0.dp, animation = playerAnimation, propagateMinConstraints = true) {
                val player = checkNotNull(LocalFluidGlassContainer.current)
                val primary = accent ?: MaterialTheme.colorScheme.primary
                val field = remember(namespace, tint, group, standalone, player, primary) {
                    TabBarField(backdrop, namespace, tint, group, standalone, player, primary)
                }
                field.backdrop = backdrop
                // M5b: il fotogramma in cui la barra cambia posa fra aperta e ripiegata. Il piano parte al suo passo dopo;
                // fino ad allora l'inchiostro in volo sta nella posa di partenza e il pannello nuovo resta nascosto.
                val previousPose = lastPose[0]
                lastPose[0] = visual
                val folds = previousPose != null && previousPose != visual && !searching &&
                    previousPose != FluidFloatingTabBarVisual.SEARCH_EXPANDED && !direct && !reducedMotion
                if (folds) {
                    val from = field.groupRest()
                    if (from != null) {
                        foldToken[0]++
                        field.pendingToken = foldToken[0]
                        field.pendingFrom = from
                    }
                }
                // Niente stati letti qui: la barra non si ricompone alla partenza né all'arrivo del viaggio (M5).
                val pendingToken = field.pendingToken
                LaunchedEffect(field, pendingToken) {
                    if (field.pendingFrom == null) return@LaunchedEffect
                    // Al più tre fotogrammi: il piano parte al primo, se ha già misurato i pezzi della posa nuova. Con un
                    // viaggio già in corso il riquadro non serve (vale quello del viaggio) e se ne va subito.
                    var frames = 0
                    while (frames < 3 && field.group.stage == null) {
                        withFrameNanos { }
                        frames++
                    }
                    if (field.pendingToken == pendingToken) field.pendingFrom = null
                }
                CompositionLocalProvider(LocalTabBarField provides field,
                    LocalFluidGlassContainer provides if (replacing) group else standalone,
                    LocalGlassBackdrop provides outerBackdrop) {
                    Box(propagateMinConstraints = true) {
                        Box(Modifier.layout { measurable, constraints ->
                            val bar = measurable.measure(constraints)
                            val fieldHeight = maxOf(bar.height, (sizes.barHeight * 2 + sizes.componentSpacing).roundToPx())
                            val height = fieldHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
                            layout(bar.width, height, mapOf(TabBarOccupiedHeight to bar.height)) { bar.place(0, height - bar.height) }
                        }, propagateMinConstraints = true) { content() }
                        if (!replacing) TabBarFlightInk(field, scope, selected, searching, sizes, Modifier.matchParentSize())
                    }
                }
            }
        }
    }
    }
}

/**
 * F8.58 · Il vetro che la barra si fa da sola quando non c'è il piano: non un modificatore da posare, ma il segno per
 * [tabBarPane], che ne fa **uno per pannello** (la riga delle schede, il tondo, la banda, la scheda ripiegata). È un
 * `Modifier` solo perché viaggia dove viaggiava il pannello (`tabBarContentModifier`), e i controlli «c'è un pannello?»
 * (`!== Modifier`) restano veri. I vetri dei pannelli stanno dentro `GlassInkContent`: sono annidati nel lato che
 * [tabBarSide] misura, e lo seguono senza una sonda loro.
 */
private class TabBarOwnGlass(val state: GlassBackdropState, val tint: GlassTint) : Modifier.Element

/**
 * F8.58 · Il lato della barra senza piano (F2.3b: chiaro o scuro secondo la pagina sotto): una sonda sola, sul nodo della
 * barra, uno stato adattivo, e l'inchiostro del contenuto legato a lui. Gli stessi conti che fa la lastra Liquid col suo
 * inchiostro (`glassLiquidSurface`), qui fuori dai pannelli, perché i pannelli sono più d'uno e nella dissolvenza della
 * piega le righe sono due. Col vetro di prima (o senza sonde) l'inchiostro resta quello del tema.
 */
@Composable
private fun Modifier.tabBarSide(ink: GlassInk, backdrop: GlassBackdropState, tint: GlassTint, shape: Shape): Modifier {
    val optics = remember { GlassDefaults.optics(GlassRole.Floating) }
    val liquid = rememberFluidGlassModel(shape, GlassFalloff.Uniform, optics) == FluidGlassModel.Liquid
    if (!liquid || !glassProbeAvailable()) {
        ink.unbind()
        return this
    }
    val darkSide = GlassDefaults.isDarkSurface()
    val probe = rememberGlassProbeState(initialDark = darkSide)
    val adaptive = rememberGlassAdaptiveState(
        probe = probe,
        role = GlassRole.Floating,
        darkSide = darkSide,
        inkFollows = true,
        flipAllowed = glassTintLiquidMode(tint) != GlassTintMode.Fixed,
    )
    ink.bind(adaptive, darkSide)
    return glassProbe(backdrop.backdrop, probe)
}

@Composable
private fun Modifier.tabBarPane(
    piece: TabBarPiece, shape: Shape, elevation: Dp, background: Color, pane: Modifier, compact: Boolean = false,
): Modifier {
    val field = LocalTabBarField.current
    val stage = LocalTabBarSelection.current
    val source = if (stage == null) this else onGloballyPositioned { stage.sources[piece] = it.unclippedBoundsInRoot() }
    val bridge = if (stage?.moving == true) remember { TabBarPaneMeasure() } else null
    val panel = if (bridge == null) source else source.layout { child, constraints ->
        // La barra vendored misura sempre il suo contenuto naturale (anche testo grande o piega).
        // Solo il pannello interno cambia misura e posizione. La pagina conserva il suo inset.
        bridge.constraints = constraints
        val shell = child.measure(Constraints())
        layout(bridge.natural.width, bridge.natural.height) { shell.place(bridge.dx, bridge.dy) }
    }
    val surface = if (field != null) {
        val measured = if (piece == TabBarPiece.Group && bridge == null) panel.onSizeChanged {
            if (compact) field.compactWidth = it.width else field.expandedWidth = it.width
        } else panel
        val anchor = if (piece == TabBarPiece.Group && !compact) measured.onGloballyPositioned { field.expandedLayout = it } else measured
        val identity = anchor.fluidGlassId(piece, field.namespace)
        val joined = if (bridge != null && stage?.moreWidth == 0f &&
            (piece == TabBarPiece.Group || piece == TabBarPiece.Standalone))
            identity.fluidGlassUnion(TabBarPiece.Group, field.namespace) else identity
        val glass = joined.fluidGlassPanel(field.backdrop, field.tint, shape)
        if (piece == TabBarPiece.Group && bridge == null) glass.graphicsLayer { alpha = if (field.travellingBounds() == null) 1f else 0f } else glass
    } else {
        // F8.58: il vetro che la barra si fa da sola, uno per pannello (vedi `TabBarOwnGlass`). Senza la sua ombra: quella
        // del pannello è `barShadow`, qui sotto, fuori dal ritaglio. L'ombra che la superficie farebbe da sé cadrebbe dentro
        // il ritaglio, invisibile, e con la stessa forma di quella della barra: nella piega le due maschere cambiavano
        // forma insieme a ogni fotogramma, e il pool delle ombre ne creava una nuova e ne liberava una a ogni fotogramma.
        val glass = if (pane is TabBarOwnGlass) {
            val optics = remember { GlassDefaults.optics(GlassRole.Floating).copy(shadowAlpha = 0f) }
            Modifier.glassSurface(state = pane.state, tint = pane.tint, shape = shape, role = GlassRole.Floating, optics = optics)
        } else {
            pane
        }
        panel.barShadow(shape, elevation, pane !== Modifier).background(background, shape).fluidClip(shape).then(glass)
    }
    if (bridge == null || stage == null) return surface
    return surface.fluidClip(shape).layout { child, _ ->
        val face = child.measure(bridge.constraints)
        bridge.natural = IntSize(face.width, face.height)
        val sourceRect = stage.sources[piece]
        val rect = stage.rect(piece)
        val w = rect?.width?.roundToInt() ?: face.width
        val h = rect?.height?.roundToInt() ?: face.height
        bridge.dx = if (rect != null && sourceRect != null) (rect.left - sourceRect.left).roundToInt() else 0
        bridge.dy = if (rect != null && sourceRect != null) (rect.top - sourceRect.top).roundToInt() else 0
        // F8.76 (M-88 di Pampa Mail): senza piano il vetro di questo pannello lo disegna questo stesso nodo, e a viaggio
        // finito il contenuto non posato se lo portava via: ad azioni arrivate la capsula restava senza vetro, icone nude
        // sopra la lista (dalla F8.58, quando il ramo senza piano è diventato quello di serie). Senza piano il contenuto
        // si posa sempre e lo nasconde `selectionInk` (opacità zero da 0,45 T). Col piano il vetro è del piano: com'era.
        layout(w, h) {
            if (field == null || stage.clock.value < 1f) face.place((w - face.width) / 2, (h - face.height) / 2)
        }
    }.selectionInk(stage.clock, actions = false)
}

/**
 * L'ombra sotto un pannello della barra: quella del vetro se c'e' un pannello, quella di piattaforma
 * se la barra e' una capsula piatta.
 *
 * Con un pannello di vetro (`tabBarContentModifier`: il suo, o quello che l'app ha passato) l'ombra
 * di piattaforma sta sotto una superficie che trasmette e trapela dentro la sagoma, e non e' del
 * materiale: non ha il colore del lato del tema ne' il peso del ruolo. Qui e' la stessa che disegna
 * `glassSurface` ([glassShadow]), con il raggio del ruolo flottante alla quota di riferimento di
 * [FluidFloatingTabBarDefaults.elevations] e proporzionale all'elevazione che l'app ha chiesto: una
 * barra da 12 dp ha l'ombra del ruolo, una scheda in linea da 6 ne ha una piu' stretta. E' *qui*, fuori
 * dal `clip` che segue, e non nel pannello: li' l'ombra del vetro cadrebbe dentro il ritaglio e non si
 * vedrebbe.
 *
 * Senza pannello (nessun fondale, nessun modificatore) la barra e' una capsula piena di
 * `colors.backgroundColor` e l'ombra di piattaforma e' quella giusta.
 */
@Composable
private fun Modifier.barShadow(shape: Shape, elevation: Dp, hasGlassPane: Boolean): Modifier =
    if (hasGlassPane) {
        glassShadow(shape = shape, radiusScale = elevation / BarShadowReferenceElevation)
    } else {
        shadow(shape = shape, elevation = elevation)
    }

/** La quota a cui il raggio dell'ombra del ruolo flottante vale esatto: l'elevazione espansa di serie. */
private val BarShadowReferenceElevation = 12.dp

/**
 * La banda accessoria (il pezzo in riproduzione, una striscia di stato) come il resto della barra.
 *
 * Era l'unica superficie della barra rimasta opaca: `accessoryBackgroundColor` pieno e un'ombra di
 * piattaforma, accanto a una pillola e a un cerchio di vetro vero. Ora e' **il vetro della barra**:
 * lo stesso pannello (`tabBarContentModifier`, quello che la barra si e' fatta o che l'app le ha
 * passato), la stessa ombra di vetro, lo stesso ritaglio del cerchio autonomo. Il riempimento opaco
 * sparisce quando c'e' un pannello, perche' sotto un vetro e' un muro che lo spegne; senza pannello (nessun
 * fondale, nessun modificatore) e' la capsula piena di sempre, col suo riempimento e la sua ombra
 * di piattaforma.
 *
 * Il contenuto della banda lo disegna l'app, che riceve questo modificatore e lo mette sulla sua
 * radice: quello che ci mette sopra resta opaco al 100%.
 */
@Composable
private fun Modifier.accessoryBand(
    shapes: FluidFloatingTabBarShapes,
    colors: FluidFloatingTabBarColors,
    elevation: Dp,
    tabBarContentModifier: Modifier,
): Modifier {
    return tabBarPane(
        TabBarPiece.Accessory, shapes.accessoryShape, elevation,
        if (tabBarContentModifier === Modifier) colors.accessoryBackgroundColor else Color.Transparent,
        tabBarContentModifier,
    )
}

@Composable
private fun SharedTransitionScope.InlineTab(
    inlineTab: FluidFloatingTabBarTab,
    selected: Boolean,
    foldedBadge: Pair<Any, FluidTabBadge>?,
    onInlineTabClick: () -> Unit,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    colors: FluidFloatingTabBarColors,
    elevations: FluidFloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: Modifier
) {
    // La luce del dito, come il cerchio autonomo accanto a lei (fase 9): una scheda in linea senza
    // pillola non aveva altra risposta al tocco che l'increspatura di Material, e una barra di vetro
    // che risponde con un'onda di un altro materiale e' una barra che non e' tutta dello stesso vetro.
    val glowScope = rememberCoroutineScope()
    val onDark = GlassDefaults.isDarkSurface()
    val onGlass = LocalTabBarField.current != null || tabBarContentModifier !== Modifier
    val glow = remember(glowScope, onDark, onGlass) {
        GlassTouchHighlight(animationScope = glowScope, onDarkSurface = onDark, onGlass = onGlass)
    }
    // F8.73 (M-86): la frase del segno che la scheda ripiegata porta (vedi `FluidTabBadge.showsWhenFolded`).
    val labels = LocalFluidLabels.current
    val badgePhrase = foldedBadge?.let { (owner, badge) -> fluidFoldedTabBadgePhrase(inlineTab.key, owner, badge, labels) }

    Box(
        // Centred, and it only started to matter when the folded pill grew. While this box was
        // exactly the size of the icon inside it the default top-start placement was invisible;
        // give it a square bigger than its content — which is what the solo folded button is —
        // and the icon goes and sits in the top-left corner of it.
        contentAlignment = Alignment.Center,
        modifier = modifier
            .sharedElement(
                sharedContentState = rememberSharedContentState("tabGroup"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .tabBarPane(TabBarPiece.Group, shapes.tabBarShape, elevations.inlineElevation, colors.backgroundColor, tabBarContentModifier, compact = true)
            .then(glow.gestureModifier)
            .then(glow.modifier)
            .tapClickable(
                indication = inlineTab.indication?.invoke(),
                // F8.75b: il tocco fa quello che dice chi posa la scheda. Ripiegata riapre la barra e basta (fino alla
                // F8.75 chiamava anche `inlineTab.onClick()`, cioè `onReselect`); raccolta nel tondo della ricerca sceglie.
                onClick = onInlineTabClick,
            )
            // F8.48 (M-61, Pampa Mail): la scheda ripiegata dice se e' quella scelta, come le schede della pillola aperta.
            .semantics {
                this.selected = selected
                if (badgePhrase != null) stateDescription = badgePhrase
            }
            .padding(sizes.tabInlineContentPadding)
    ) {
        // F8.48 (M-61): ripiegata la scheda mostra solo l'icona, e l'icona di una scheda e' muta (il nome e' il titolo):
        // il nodo che si tocca non aveva nome, e `agent-device` mostrava solo «Scrivi». Il titolo resta composto sopra la
        // scheda, senza disegnarsi: da' il nome alla scheda per TalkBack, come nella pillola aperta, e non si vede.
        Box(Modifier.matchParentSize().drawWithContent { }, contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalTextStyle provides FluidFloatingTabBarDefaults.labelStyle()) { inlineTab.title() }
        }
        Tab(
            icon = {
                val glyph: @Composable () -> Unit = {
                    Box(
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState("tab#${inlineTab.key}-icon"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            zIndexInOverlay = 1f
                        )
                    ) {
                        val field = LocalTabBarField.current
                        if (field != null && selected) CompositionLocalProvider(LocalContentColor provides field.accent) { inlineTab.icon() }
                        else inlineTab.icon()
                    }
                }
                // F8.73 (M-86): il pallino sull'icona della scheda ripiegata, nello stesso angolo del segno a barra
                // aperta (`FluidTabBadgeAnchor`). La pillola ripiegata e' tonda e larga 48 dp: il pallino ci sta dentro.
                if (foldedBadge == null) glyph() else FluidTabBadgeAnchor(fluidFoldedTabDot(foldedBadge.second), content = glyph)
            },
            title = { inlineTab.title() },
            isInline = true
        )
    }
}

/** La destinazione isolata resta riconoscibile mentre il colore della selezione passa al suo glifo. */
@Composable
private fun StandaloneTabIcon(tab: FluidFloatingTabBarTab, selected: Boolean) {
    if (tab.role == FluidTabRole.Standard) {
        tab.icon()
        return
    }
    val amount by animateFloatAsState(if (selected) 1f else 0f,
        if (LocalFluidMotionPolicy.current.reducedMotion) snap() else FluidMotion.crossFade(),
        label = "standaloneSelection")
    val color = androidx.compose.ui.graphics.lerp(LocalContentColor.current, MaterialTheme.colorScheme.primary, amount)
    CompositionLocalProvider(LocalContentColor provides color) { tab.icon() }
}

@Composable
private fun SharedTransitionScope.InlineStandaloneTab(
    standaloneTab: FluidFloatingTabBarTab,
    selected: Boolean,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    colors: FluidFloatingTabBarColors,
    elevations: FluidFloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: Modifier
) {
    // Same finger-tracking glow as the keyboard-active search pill
    // (NavBarSearchInputBar) — a soft radial light following the touch point.
    val glowScope = rememberCoroutineScope()
    val onDark = GlassDefaults.isDarkSurface()
    // Un pannello c'e' (quello della barra, o quello che l'app ha passato): la luce del dito si
    // somma invece di stendere nero su una faccia che trasmette. Vedi il puck in `ExpandedTabs`.
    val onGlass = LocalTabBarField.current != null || tabBarContentModifier !== Modifier
    val glow = remember(glowScope, onDark, onGlass) {
        GlassTouchHighlight(animationScope = glowScope, onDarkSurface = onDark, onGlass = onGlass)
    }

    Tab(
        icon = { StandaloneTabIcon(standaloneTab, selected) },
        title = standaloneTab.title,
        isInline = true,
        isStandalone = true,
        modifier = modifier
            .sharedElement(
                sharedContentState = rememberSharedContentState("standaloneTab"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .tabBarPane(TabBarPiece.Standalone, shapes.standaloneTabShape, elevations.inlineElevation, colors.backgroundColor, tabBarContentModifier)
            .then(if (standaloneTab.role == FluidTabRole.Standard) Modifier else Modifier.semantics { this.selected = selected })
            .then(glow.gestureModifier)
            .then(glow.modifier)
            .tapClickable(
                indication = standaloneTab.indication?.invoke(),
                onClick = standaloneTab.onClick,
                // pm-f1/ge (E03): un tasto, non una zona.
                role = if (standaloneTab.role == FluidTabRole.Standard) Role.Button else Role.Tab
            )
            // Unlike the regular tab pill (InlineTab, ExpandedTabs), this circle had
            // no inset at all — the icon sat flush against its edge.
            .padding(sizes.tabInlineContentPadding)
    )
}

@Composable
@Suppress("ModifierParameter") // codice vendorizzato: tabBarContentModifier e' il pannello di vetro della barra (vedi il KDoc di FluidFloatingTabBar), non il modifier del chiamante
private fun SharedTransitionScope.InlineAccessory(
    accessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)?,
    isAccessoryShared: Boolean,
    colors: FluidFloatingTabBarColors,
    shapes: FluidFloatingTabBarShapes,
    elevations: FluidFloatingTabBarElevations,
    tabBarContentModifier: Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier
) {
    accessory?.let { accessory ->
        Box(
            modifier = modifier
                .then(
                    if (isAccessoryShared) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState("accessory"),
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    } else {
                        Modifier.animateEnterExitAccessory(
                            sharedTransitionScope = this,
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    }
                )
        ) {
            val band = Modifier
                    .fillMaxSize()
                    .accessoryBand(
                        shapes = shapes,
                        colors = colors,
                        elevation = elevations.inlineElevation,
                        tabBarContentModifier = tabBarContentModifier,
                    )
            FluidGlassNested { accessory(band, animatedVisibilityScope) }
        }
    }
}

@Composable
@Suppress("ModifierParameter") // codice vendorizzato: tabBarContentModifier e' il pannello di vetro della barra (vedi il KDoc di FluidFloatingTabBar), non il modifier del chiamante
private fun SharedTransitionScope.ExpandedBar(
    scope: FluidFloatingTabBarScopeImpl,
    selectedTabKey: Any?,
    accessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)?,
    isAccessoryShared: Boolean,
    colors: FluidFloatingTabBarColors,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    elevations: FluidFloatingTabBarElevations,
    tabBarContentModifier: Modifier,
    appSuppliesPane: Boolean,
    animatedVisibilityScope: AnimatedVisibilityScope,
    backdrop: Backdrop?,
    accentColor: Color?,
    // Vendored addition: reports this row's own measured width upward so
    // SearchExpandedBar can hold the bar at the exact same overall width
    // instead of expanding to fill all available space in search mode.
    onWidthMeasured: ((Int) -> Unit)? = null,
) {
    val hasTabGroup = scope.tabs.isNotEmpty()
    val standaloneTab = scope.standaloneTab
    // F8.39 (M-04): il tasto azione fermo al bordo finale, alla taglia della barra (vedi [FluidStandaloneAnchor]).
    val pinned = scope.pinnedStandalone

    // The accessory matches the tab row's own (content-sized, not full-bleed)
    // width, so both pills line up edge to edge. The tab row is measured first
    // (onSizeChanged below); the accessory falls back to fillMaxWidth until
    // that first measurement lands — a one-frame lag, same pattern as
    // FloatingMiniPlayer's measuredHeightPx.
    val density = LocalDensity.current
    var tabRowWidthPx by remember { mutableIntStateOf(0) }

    // Vendored addition: the pill is never wider than the room the circle
    // beside it leaves.
    //
    // tabWidth is a ceiling and not a promise. The pill was laid out at that
    // width whatever the screen could take, and on a narrow one — a 360dp
    // phone, or any phone at a larger display size — the tabs plus the circle
    // came to more than the bar had. A row does not clip what does not fit, so
    // what was left over was the circle drawn on top of the last tab.
    //
    // Both halves are measured rather than assumed: the bar's own width, and
    // the circle's, which is the row's height and so does not depend on this.
    // Measured, therefore a frame late — the weight below is what holds the
    // first frame together, since a weighted child cannot be given more room
    // than the row has left.
    val layoutDirection = LocalLayoutDirection.current
    var barWidthPx by remember { mutableIntStateOf(0) }
    var circleWidthPx by remember { mutableIntStateOf(0) }
    val tabsCount = scope.tabs.size
    // FT-02a (R36): con la scritta grande lo slot di una scheda cresce con lei, dove la barra ha posto ([fluidTabSlotWidth]).
    val tabLabelStyle = FluidFloatingTabBarDefaults.labelStyle()
    val tabLabelFontDp = with(density) {
        if (tabLabelStyle.fontSize.isSp) tabLabelStyle.fontSize.toDp().value else FluidMetrics.TabBarLabelSize.value
    }
    // The circle is optional, and for a long time this line behaved as though it were not:
    // requiring `circleWidthPx > 0` meant a bar with no standalone tab never fitted its tabs at
    // all. Five tabs at the full 88 dp come to 448 dp, a phone gives the bar about 383 dp, and a
    // Row does not shrink what does not fit — so the last tab was measured outside the pill, the
    // labels of the ones before it wrapped onto a second line, and the bar grew to swallow the
    // wrap. Every symptom of "too tall with five items" starts here, not in the height.
    val fittedSizes = with(density) {
        val fitted = fittedTabWidth(
            barWidth = barWidthPx.toDp(),
            standaloneWidth = circleWidthPx.toDp(),
            // No circle, no gap to leave for one.
            gap = if (standaloneTab != null) tabBarGap(sizes, standaloneTab.role) else 0.dp,
            inset = sizes.tabBarContentPadding.calculateStartPadding(layoutDirection) +
                sizes.tabBarContentPadding.calculateEndPadding(layoutDirection),
            tabsCount = tabsCount,
            preferred = fluidTabSlotWidth(
                if (standaloneTab != null && standaloneTab.role != FluidTabRole.Standard)
                    maxOf(sizes.tabWidth, (sizes.barHeight * 5.23f - sizes.tabBarContentPadding.calculateStartPadding(layoutDirection) -
                        sizes.tabBarContentPadding.calculateEndPadding(layoutDirection)) / tabsCount.coerceAtLeast(1)) else sizes.tabWidth,
                tabLabelFontDp,
                tabWidth = sizes.tabWidth,
            ),
        )
        if (fitted != sizes.tabWidth) sizes.copy(tabWidth = fitted) else sizes
    }

    // The standalone tab (search) is always its own floating circle — same as
    // the inline (collapsed) state — never merged into the tab group pill, so
    // it reads as one consistent circular element through both inline and
    // expanded states (see ExpandedStandaloneTab / InlineStandaloneTab, tied
    // together by the shared "standaloneTab" element).
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(sizes.componentSpacing),
        // fillMaxWidth, so this measures the bar rather than its contents.
        modifier = Modifier.fillMaxWidth().onSizeChanged { barWidthPx = it.width }
    ) {
        if (accessory != null) {
            WithTabBarPlane(LocalTabBarField.current?.player) {
                ExpandedAccessory(
                    accessory = accessory,
                    isAccessoryShared = isAccessoryShared,
                    shapes = shapes,
                    colors = colors,
                    elevations = elevations,
                    tabBarContentModifier = tabBarContentModifier,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = if (tabRowWidthPx > 0) {
                        Modifier.width(with(density) { tabRowWidthPx.toDp() })
                    } else {
                        Modifier.fillMaxWidth()
                    }
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(tabBarGap(sizes, scope.standaloneTab?.role)),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                // F8.39 (M-04): col tasto fermo la riga e' larga quanto la barra, e il tasto sta in fondo.
                .then(if (pinned) Modifier.fillMaxWidth() else Modifier)
                .height(IntrinsicSize.Max)
                // A floor, not a fixed height, and the difference is a font scale away: at 130%
                // text a one-line label is genuinely taller than the bar's nominal height, and a
                // hard `height` would cut it in half. `defaultMinSize` only ever adds, so the bar
                // is [FluidFloatingTabBarSizes.barHeight] on every ordinary device and grows for
                // the people who need it to.
                .defaultMinSize(minHeight = sizes.barHeight)
                .onSizeChanged {
                    tabRowWidthPx = it.width
                    onWidthMeasured?.invoke(it.width)
                }
        ) {
            if (hasTabGroup) {
                WithTabBarPlane(LocalTabBarField.current?.group) {
                    ExpandedTabs(
                        scope = scope,
                        selectedTabKey = selectedTabKey,
                        shapes = shapes,
                        sizes = fittedSizes,
                        colors = colors,
                        elevations = elevations,
                        animatedVisibilityScope = animatedVisibilityScope,
                        tabBarContentModifier = tabBarContentModifier,
                        appSuppliesPane = appSuppliesPane,
                        backdrop = backdrop,
                        // The app's accent, when the caller has not named one. It used to be
                        // `colors.backgroundColor` — the bar's own fill — which tinted the hidden row
                        // the exact colour of the surface it sits on, so the accent-tinted copy of the
                        // icon the puck exists to show was tinted into invisibility.
                        accentColor = accentColor ?: MaterialTheme.colorScheme.primary,
                        // Weighted, so the row can never hand it more than what is
                        // left beside the circle; fill = false so a wide screen
                        // does not stretch it past its own width either.
                        // M-04: col tasto fermo prende tutto lo spazio prima del tasto e ci sta centrata (sul
                        // telefono e' dove stava: il gruppo centrato la metteva gia' li').
                        modifier = if (pinned) {
                            Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally)
                        } else {
                            Modifier.weight(1f, fill = false)
                        }
                    )
                }
            }

            if (standaloneTab != null) {
                ExpandedStandaloneTab(
                    standaloneTab = standaloneTab,
                selected = standaloneTab.role != FluidTabRole.Standard && standaloneTab.key == selectedTabKey,
                    shapes = shapes,
                    sizes = sizes,
                    colors = colors,
                    elevations = elevations,
                    animatedVisibilityScope = animatedVisibilityScope,
                    tabBarContentModifier = tabBarContentModifier,
                    modifier = Modifier
                        .onSizeChanged { circleWidthPx = it.width }
                        .then(
                            if (pinned) {
                                // M-04: la taglia della barra aperta, al fondo della riga: la stessa di [InlineBar].
                                Modifier.align(Alignment.Bottom).size(sizes.barHeight)
                            } else {
                                Modifier
                                    // Same floor the inline row already needed: IntrinsicSize.Max
                                    // can under-report the tab group's real height, and without a
                                    // floor this circle shrinks to that under-reported value while
                                    // the tab pill measures its true (taller) content — which is
                                    // the search pill looking smaller than the nav bar.
                                    .defaultMinSize(minHeight = 48.dp)
                                    .fillMaxHeight()
                                    // Height-first, as in the inline row: the default resolves the
                                    // square from maxWidth, so leftover row width could decide the
                                    // diameter instead of the bar height.
                                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                            }
                        )
                )
            }
        }
    }
}

/**
 * Vendored addition: the search-active expanded shape. Same accessory-above
 * treatment as [ExpandedBar], but the row below it is the collapsed-style
 * single current-screen icon ([InlineTab], reused as-is) next to
 * [searchBarContent] filling the rest of the row — instead of the full
 * tab-group pill + circular standalone tab.
 */
@Composable
@Suppress("ModifierParameter") // codice vendorizzato: tabBarContentModifier e' il pannello di vetro della barra (vedi il KDoc di FluidFloatingTabBar), non il modifier del chiamante
private fun SharedTransitionScope.SearchExpandedBar(
    scope: FluidFloatingTabBarScopeImpl,
    selectedTabKey: Any?,
    accessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)?,
    isAccessoryShared: Boolean,
    colors: FluidFloatingTabBarColors,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    elevations: FluidFloatingTabBarElevations,
    tabBarContentModifier: Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope,
    searchBarContent: @Composable (Modifier) -> Unit,
    // Vendored addition: the normal-expanded row's own last-measured width
    // (see ExpandedBar's onWidthMeasured) — holding this row to that same
    // width keeps the bar's overall footprint constant across search mode
    // instead of the searchBarContent's weight(1f) filling all available
    // space. Null/0 (nothing measured yet) falls back to filling available
    // width.
    targetWidthPx: Int?,
) {
    val inlineTab = scope.getInlineTab(selectedTabKey, searching = true)
    val density = LocalDensity.current
    val targetWidthModifier = if (targetWidthPx != null && targetWidthPx > 0) {
        Modifier.width(with(density) { targetWidthPx.toDp() })
    } else {
        Modifier.fillMaxWidth()
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(sizes.componentSpacing),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (accessory != null) {
            WithTabBarPlane(LocalTabBarField.current?.player) {
                ExpandedAccessory(
                    accessory = accessory,
                    isAccessoryShared = isAccessoryShared,
                    shapes = shapes,
                    colors = colors,
                    elevations = elevations,
                    tabBarContentModifier = tabBarContentModifier,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = targetWidthModifier
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(tabBarGap(sizes, scope.standaloneTab?.role)),
            verticalAlignment = Alignment.CenterVertically,
            // Fixed rather than IntrinsicSize.Max: matches the mini player's own
            // inline (shrunk) height exactly instead of letting a short
            // searchBarContent under-report its intrinsic height and shrink the row.
            modifier = Modifier.height(SearchBarRowHeight).then(targetWidthModifier)
        ) {
            if (inlineTab != null) {
                WithTabBarPlane(LocalTabBarField.current?.group) {
                    InlineTab(
                        inlineTab = inlineTab,
                        selected = inlineTab.key == selectedTabKey,
                        foldedBadge = null,
                        // Already expanded — a tap here should just navigate
                        // (inlineTab.onClick), not trigger the inline
                        // scroll-connection's expand(). F8.75b: InlineTab no longer
                        // calls it by itself (folded, the tab only reopens the bar).
                        onInlineTabClick = { inlineTab.onClick() },
                        shapes = shapes,
                        sizes = sizes,
                        colors = colors,
                        elevations = elevations,
                        animatedVisibilityScope = animatedVisibilityScope,
                        tabBarContentModifier = tabBarContentModifier,
                        modifier = Modifier.fillMaxHeight()
                    )
                }
            }

            searchBarContent(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // Same "standaloneTab" key as ExpandedStandaloneTab/InlineStandaloneTab
                    // (the search circle) — without this the circle just pops out and the
                    // bar pops in as two unrelated fades instead of one smoothly growing
                    // pill; this is what makes the tab-group icon side already morph
                    // smoothly, and lets the search-inline (scrolled) state morph back
                    // down to a circle too.
                    .sharedElement(
                        sharedContentState = rememberSharedContentState(if (scope.standaloneTab?.role == FluidTabRole.Prominent) "searchField" else "standaloneTab"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        zIndexInOverlay = 1f
                    )
                    .tabBarPane(if (scope.standaloneTab?.role == FluidTabRole.Prominent) TabBarPiece.Search else TabBarPiece.Standalone, shapes.tabBarShape, elevations.expandedElevation, colors.backgroundColor, tabBarContentModifier)
            )
            scope.standaloneTab?.takeIf { it.role == FluidTabRole.Prominent }?.let { prominent ->
                ExpandedStandaloneTab(prominent, prominent.key == selectedTabKey, shapes, sizes, colors, elevations,
                    animatedVisibilityScope, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true), tabBarContentModifier)
            }
        }
    }
}

@Composable
private fun SharedTransitionScope.ExpandedStandaloneTab(
    standaloneTab: FluidFloatingTabBarTab,
    selected: Boolean,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    colors: FluidFloatingTabBarColors,
    elevations: FluidFloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: Modifier
) {
    // Same finger-tracking glow as the keyboard-active search pill
    // (NavBarSearchInputBar) — a soft radial light following the touch point.
    val glowScope = rememberCoroutineScope()
    val onDark = GlassDefaults.isDarkSurface()
    // Un pannello c'e' (quello della barra, o quello che l'app ha passato): la luce del dito si
    // somma invece di stendere nero su una faccia che trasmette. Vedi il puck in `ExpandedTabs`.
    val onGlass = LocalTabBarField.current != null || tabBarContentModifier !== Modifier
    val glow = remember(glowScope, onDark, onGlass) {
        GlassTouchHighlight(animationScope = glowScope, onDarkSurface = onDark, onGlass = onGlass)
    }

    Tab(
        icon = { StandaloneTabIcon(standaloneTab, selected) },
        title = standaloneTab.title,
        isInline = true,
        isStandalone = true,
        modifier = modifier
            .sharedElement(
                sharedContentState = rememberSharedContentState("standaloneTab"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .tabBarPane(TabBarPiece.Standalone, shapes.standaloneTabShape, elevations.expandedElevation, colors.backgroundColor, tabBarContentModifier)
            .then(if (standaloneTab.role == FluidTabRole.Standard) Modifier else Modifier.semantics { this.selected = selected })
            .then(glow.gestureModifier)
            .then(glow.modifier)
            .tapClickable(
                indication = standaloneTab.indication?.invoke(),
                onClick = standaloneTab.onClick,
                // pm-f1/ge (E03): un tasto, non una zona.
                role = if (standaloneTab.role == FluidTabRole.Standard) Role.Button else Role.Tab
            )
            // Unlike the regular tab pill (ExpandedTabs), this circle had no inset
            // at all — the icon sat flush against its edge.
            .padding(sizes.tabExpandedContentPadding)
    )
}

@Composable
@Suppress("ModifierParameter") // codice vendorizzato: tabBarContentModifier e' il pannello di vetro della barra (vedi il KDoc di FluidFloatingTabBar), non il modifier del chiamante
private fun SharedTransitionScope.ExpandedAccessory(
    accessory: @Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit,
    isAccessoryShared: Boolean,
    colors: FluidFloatingTabBarColors,
    shapes: FluidFloatingTabBarShapes,
    elevations: FluidFloatingTabBarElevations,
    tabBarContentModifier: Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier
) {
    Box(
        modifier = modifier
            .then(
                if (isAccessoryShared) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState("accessory"),
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                } else {
                    Modifier.animateEnterExitAccessory(
                        sharedTransitionScope = this,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            )
    ) {
        val band = Modifier.accessoryBand(
                shapes = shapes,
                colors = colors,
                elevation = elevations.expandedElevation,
                tabBarContentModifier = tabBarContentModifier,
            )
        FluidGlassNested { accessory(band, animatedVisibilityScope) }
    }
}

@Composable
private fun SharedTransitionScope.ExpandedTabs(
    scope: FluidFloatingTabBarScopeImpl,
    selectedTabKey: Any?,
    shapes: FluidFloatingTabBarShapes,
    sizes: FluidFloatingTabBarSizes,
    colors: FluidFloatingTabBarColors,
    elevations: FluidFloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: Modifier,
    appSuppliesPane: Boolean,
    backdrop: Backdrop?,
    accentColor: Color
) {
    // The standalone tab (e.g. search) never appears here — it's always its
    // own floating circle, rendered as a sibling by ExpandedBar (see
    // ExpandedStandaloneTab). Only the regular tabs form this pill/puck group.
    val field = LocalTabBarField.current
    val allTabs = scope.tabs
    val tabsCount = allTabs.size
    if (tabsCount == 0) return
    // dampedDragAnimation is remember(...)-ed and its onDragStopped closure would
    // otherwise capture the FIRST composition's allTabs — freezing each tab's
    // onClick (and the isSelected it closed over). That stranded drag-to-Home:
    // Home started selected, so its frozen onClick did scroll-to-top forever
    // instead of navigating. Read the live tabs through this instead.
    val currentTabs = rememberUpdatedState(allTabs)
    val tabKeys = allTabs.map { it.key }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val standaloneSelected by rememberUpdatedState(scope.standaloneTab?.let { it.role != FluidTabRole.Standard && it.key == selectedTabKey } == true)
    val animationScope = rememberCoroutineScope()
    val glassConfig = LocalFluidFloatingTabBarGlass.current
    // LOCAL CHANGE (pm-f1/ge, E02): con il movimento ridotto la pillola arriva al suo posto invece di
    // viaggiarci — al tocco, a una selezione fatta altrove, al rilascio di un trascinamento — e nasce
    // gia' intera quando la barra si apre. Restano il dito che la trascina (1:1) e lo squash con segno
    // (R1: senza velocita' di molla vale comunque zero). Letta come State perche' la legge anche
    // l'animazione ricordata qui sotto, che sopravvive alle composizioni.
    val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
    val reducedMotionState = rememberUpdatedState(reducedMotion)
    // pm-f1/ge (E01): le parole del segno, per il nodo della zona.
    val labels = LocalFluidLabels.current
    // Puck wash. Unset, it is the app's accent.
    //
    // It used to be a pair of hard greys — near-white on a dark bar, near-black on a light one —
    // chosen so the chosen tab would be visible whatever the palette did. Visible it was: on a
    // light theme the selected tab sat under a grey-black disc that belonged to no part of the
    // app, which is a thing people notice long before they notice it is legible. An accent at a
    // quarter alpha is visible for the same structural reason (it is a wash over a film that is
    // near-white on one side and a mid grey on the other, so it darkens or lightens accordingly)
    // and it is the app's own colour instead of a stranger's.
    //
    // `primary` and not `secondaryContainer`: this is a translucent wash, not a filled Material
    // indicator, and a container colour — already most of the way to the surface — has nothing
    // left to say at a quarter strength.
    val puckWash = if (glassConfig.puckColor.isSpecified) {
        glassConfig.puckColor
    } else {
        MaterialTheme.colorScheme.primary
    }
    val puckRestAlpha = glassConfig.puckOpacity.coerceIn(0f, 1f)

    // La sfocatura del pannello della barra, che il puck non deve mai ridurre.
    //
    // Il puck non ha sfocatura sua: ne eredita una, e quale dipende da cosa campiona. A riposo la
    // riga nascosta non esiste (vedi sotto) e il puck guarda la pagina cruda, quindi la sfocatura
    // gliela da' lui; premuto guarda la riga nascosta, che ha gia' sfocato la pagina, e ogni raggio
    // in piu' sfocherebbe anche le icone che la riga porta sopra. Il valore e' sempre lo stesso — il
    // raggio del pannello (ruolo Floating, regola della taglia, qualita' di scorrimento) — cosi'
    // il passaggio dall'una all'altra non cambia quanto si vede sfocato. Prima il puck faceva
    // `3dp * (1 - pressione)` sopra una riga che sfocava 2 dp: a riposo 3, premuto 2, mentre la
    // barra intorno ne aveva 3.6.
    //
    // "Il raggio del pannello" ha due risposte, e dipende da chi lo dipinge (`appSuppliesPane`).
    // Se il pannello e' della barra lo sappiamo rifare: ruolo, taglia, qualita'. Se e' dell'app non
    // lo vediamo, e quello che l'app ha messo in `FluidFloatingTabBarGlass.blurRadius` e' gia' il
    // raggio con cui sfoca la pagina: applicarci sopra il x1.8 del ruolo faceva sfocare il puck
    // quasi il doppio della barra intorno (2.12.0). Vedi [floatingBarBlurPx].
    val paneOptics = remember { GlassDefaults.optics(GlassRole.Floating).sanitized() }
    val glassQuality = LocalFluidGlassQuality.current
    // L'altezza del pannello e' quella del nodo piu' il padding che il pannello ha e il nodo no: il
    // lato corto di una barra e' sempre l'altezza.
    val paneExtraHeight = sizes.tabBarContentPadding.calculateTopPadding() +
        sizes.tabBarContentPadding.calculateBottomPadding()

    val tabWidthPx = with(density) { sizes.tabWidth.toPx() }
    // The same number, readable from inside a remembered object, and it is the fix for a puck
    // that drifted left of the finger dragging it.
    //
    // `sizes` arrives here already fitted to the bar's measured width, and that measurement lands
    // a frame *after* the first composition — so the tab width starts at the 88 dp ceiling and
    // becomes the real 75-ish a frame later. The drag animation below is `remember`ed, so its
    // `onDrag` closed over the ceiling and went on dividing the finger's travel by it forever,
    // while the puck was drawn with the live value. A finger moving one real tab across therefore
    // moved the puck 75/88 of a tab, and the gap grew with every tab crossed. Read as state and
    // the closure sees what the draw sees.
    val liveTabWidthPx by rememberUpdatedState(tabWidthPx)
    // The row's own content padding insets the tabs from the pill's edges, so
    // the puck (a sibling, not a row child) has to account for it explicitly —
    // otherwise it drifts out of alignment with where the tabs actually sit.
    val paddingStartPx = with(density) { sizes.tabBarContentPadding.calculateStartPadding(layoutDirection).toPx() }
    val paddingEndPx = with(density) { sizes.tabBarContentPadding.calculateEndPadding(layoutDirection).toPx() }
    val totalWidthPx = tabWidthPx * tabsCount + paddingStartPx + paddingEndPx

    // Ported from LiquidBottomTabs: the whole pill nudges a few dp in the drag
    // direction (eased, clamped) so it feels like it's being tugged, not just
    // the puck sliding inside a static shell.
    val offsetAnimation = remember(tabsCount) { Animatable(0f) }
    val panelOffset by remember(density, totalWidthPx) {
        derivedStateOf {
            val fraction = (offsetAnimation.value / totalWidthPx).fastCoerceIn(-1f, 1f)
            with(density) {
                4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
            }
        }
    }

    var currentIndex by remember(tabsCount) {
        mutableIntStateOf(
            allTabs.indexOfFirst { it.key == selectedTabKey }.coerceIn(0, tabsCount - 1)
        )
    }
    // Matches Kyant's LiquidBottomTabs behavior exactly: navigation fires ONLY
    // in onDragStopped (finger lifted, puck settling onto its target) — never
    // mid-drag. An earlier "predictive fire" here navigated while the puck was
    // still being dragged, which opened screens before the drop.
    // inspectDragGestures (vendored) fires onDragStart/onDrag/onDragEnd for a
    // plain tap-through too, with zero net movement, and never consumes the
    // touch — so a tap that lands on the puck while it's mid-sweep between
    // two tabs would otherwise re-navigate to targetValue (the sweep's
    // destination) on top of whatever the tapped tab's own tapClickable just
    // navigated to. Gate the puck's own navigate-on-release to genuine drags.
    var hasDraggedPuck = false
    val tapTravel = remember(animationScope, tabsCount, isLtr) { mutableStateOf(false) }
    // M5: la scheda toccata la cui bolla aspetta i fotogrammi della pagina per partire, o -1. Un campo semplice: lo
    // leggono il tocco, la sua partenza e la conferma della selezione, mai il disegno.
    val tapTarget = remember(animationScope, tabsCount, isLtr) { intArrayOf(-1) }
    // F8.75 (E-51 di Pampa Archive): vero quando il gesto sulla bolla e' stato il secondo tocco sulla scheda gia' scelta,
    // gia' consegnato all'app (vedi `puckReselect`): il rilascio della presa qui sotto non lo ripete. Un campo semplice,
    // come `tapTarget`: lo scrive il tocco e lo legge il rilascio dello stesso gesto, mai il disegno.
    val reselectTapped = remember(animationScope, tabsCount, isLtr) { booleanArrayOf(false) }
    // R7-C3 (review R7, W3 difetto 1): la scelta toccata che aspetta i `FluidMotion.TabPuckLeadMillis` della bolla prima di
    // arrivare all'app. Una sola: il tocco dopo la sostituisce, un trascinamento della bolla la annulla. Prima di dichiarare
    // la presa qui sotto, che la legge.
    val pendingTap = remember(animationScope) { PendingTabTap() }
    // La scelta dell'app adesso, per la consegna rimandata (una scelta arrivata da fuori nel frattempo vince sul tocco).
    val latestSelectedKey = rememberUpdatedState(selectedTabKey)
    // Read out here: what is below is a remembered object, not composition, and
    // a local cannot be asked for from inside one.
    val crossingHaptics = LocalFluidHaptics.current
    val dampedDragAnimation = remember(animationScope, tabsCount, isLtr) {
        GlassDragAnimation(
            animationScope = animationScope,
            initialValue = currentIndex.toFloat(),
            valueRange = 0f..(tabsCount - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            // Matches LiquidBottomTabs' literal ratio (78dp/56dp) rather than a
            // fraction of our own tab width — a proportional scale factor, not
            // an absolute size, so it should track the source value directly.
            pressedScale = 78f / 56f,
            onDragStarted = {
                hasDraggedPuck = false
                tapTravel.value = false
                tapTarget[0] = -1
            },
            onDragStopped = {
                val targetIndex = targetValue.fastRoundToInt().coerceIn(0, tabsCount - 1)
                currentIndex = targetIndex
                // updateValue (not animateToValue): the modifier's own
                // onDragStart/onDragEnd already own the press-grow + release
                // shrink. animateToValue pressed a SECOND time and, worse, ran
                // under mutatorMutex — a later sync could cancel it mid-settle
                // and strand the puck at the old index (puck stuck on Home while
                // a different screen is showing). updateValue just springs the
                // position, no press, no mutex.
                if (reducedMotionState.value) {
                    // E02: al posto, senza la molla di assestamento ne' il ritorno dello stiramento.
                    snapToValue(targetIndex.toFloat())
                    animationScope.launch { offsetAnimation.snapTo(0f) }
                } else {
                    updateValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, FluidMotion.TabTugReturn)
                    }
                }
                // F8.75: un dito che trema di un pixel muove la presa, ma il gesto resta un tocco, e se era il secondo
                // tocco sulla scheda scelta l'app l'ha gia' avuto.
                if (hasDraggedPuck && !reselectTapped[0]) {
                    currentTabs.value.getOrNull(targetIndex)?.onClick?.invoke()
                }
            },
            onDrag = { _, dragAmount ->
                if (dragAmount != Offset.Zero) {
                    hasDraggedPuck = true
                    // R7-C3: la bolla presa e trascinata decide lei, al rilascio; il tocco rimasto in attesa non vale più.
                    pendingTap.cancel()
                }
                val before = targetValue.fastRoundToInt()
                updateValue(
                    (targetValue + dragAmount.x / liveTabWidthPx * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                )
                // One tick per tab crossed, which is the only moment in a drag
                // that means anything: the puck is continuous and the thing it is
                // choosing is not. Read off the rounded value rather than off a
                // threshold of our own, so what the finger feels is the same
                // instant the puck would settle on if it were let go.
                val after = targetValue.fastRoundToInt()
                if (after != before) crossingHaptics.play(FluidHapticEvent.Tick)
                animationScope.launch {
                    offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                }
            },
            velocityDampingRatio = if (field != null) 1f else 0.5f,
        )
    }
    // False until this bar has run its selection sync once. Expanding back from
    // inline builds a brand new ExpandedBar (it is its own AnimatedContent
    // branch), so everything here re-remembers and this effect fires on first
    // composition — with the puck ALREADY on the right tab, because
    // dampedDragAnimation starts at currentIndex. animateToValue would then
    // press-grow and release the puck without moving it anywhere, launched into a
    // coroutine under mutatorMutex so it lands a frame or two into the crossfade:
    // the indicator appears to pop in late and twitch. On that first pass the
    // position is already correct, so there is nothing to animate.
    var hasSyncedSelection by remember(tabsCount) { mutableStateOf(false) }
    // Keeps the puck synced when selection changes from a tap (or external
    // navigation) rather than a drag on this bar.
    LaunchedEffect(selectedTabKey, tabKeys) {
        val index = allTabs.indexOfFirst { it.key == selectedTabKey }
        if (index != -1) {
            currentIndex = index
            if (!hasSyncedSelection) {
                hasSyncedSelection = true
                // Pin without the press animation; already in the right place.
                dampedDragAnimation.updateValue(index.toFloat())
                return@LaunchedEffect
            }
            // Already on its way there, so leave it alone. A tap moves the puck itself (see
            // the tab's own onClick) and the navigation arrives here a round trip later; running
            // a second animation on top of the first is what made a tapped tab move, stop and
            // move again. This is the confirmation, not the instruction.
            if (dampedDragAnimation.targetValue.fastRoundToInt() == index) return@LaunchedEffect
            // M5: la conferma di un tocco la cui bolla aspetta ancora di partire (`TabPuckPageFrames`).
            if (tapTarget[0] == index) return@LaunchedEffect
            tapTarget[0] = -1
            tapTravel.value = false

            // Everything else is a selection that happened somewhere other than this bar — a
            // deep link, a back gesture, a screen navigating on its own — and it is re-pinned on
            // EVERY such change rather than only when currentIndex differs: the puck's animated
            // value can drift out from under a matching currentIndex (a cancelled drag, an
            // interrupted settle) and strand the indicator on the wrong tab.
            //
            // animateToValue (not updateValue) here, and only here: a selection the bar did not
            // make should arrive the way a drag-release does, press-grow and settle, because
            // nothing else announces it. A tap has the tap.
            if (reducedMotion) {
                // E02: la selezione arriva, non viaggia.
                dampedDragAnimation.snapToValue(index.toFloat())
            } else {
                dampedDragAnimation.animateToValue(index.toFloat())
            }
        }
    }

    // F8.4: la pillola guidata da un pager (`FluidSegmentedPager`). Mentre il dito trascina le pagine la pillola fa cio'
    // che fa sotto il dito sulla barra: si preme e diventa lente, segue la frazione del pager con la molla rigida del
    // trascinamento (e si allunga con la velocita'), e tira la barra di qualche dp; quando le pagine si fermano si
    // rilascia. Fuori da un pager il driver e' null e qui non succede niente: la tab bar resta quella di prima.
    val puckDriver = LocalFluidTabBarPuckDriver.current
    if (puckDriver != null) {
        DisposableEffect(puckDriver, dampedDragAnimation) {
            puckDriver.puckValue = { dampedDragAnimation.value }
            onDispose { puckDriver.puckValue = { Float.NaN } }
        }
        LaunchedEffect(puckDriver, dampedDragAnimation, tabsCount) {
            var driving = false
            var last = Float.NaN
            snapshotFlow { if (puckDriver.active()) puckDriver.position() else Float.NaN }.collect { at ->
                val reduced = reducedMotionState.value
                if (at.isNaN()) {
                    if (driving) {
                        driving = false
                        if (!reduced) dampedDragAnimation.release()
                        animationScope.launch {
                            if (reduced) offsetAnimation.snapTo(0f) else offsetAnimation.animateTo(0f, FluidMotion.TabTugReturn)
                        }
                    }
                    last = Float.NaN
                    return@collect
                }
                val clamped = at.fastCoerceIn(0f, (tabsCount - 1).toFloat())
                if (!driving) {
                    driving = true
                    if (!reduced) dampedDragAnimation.press()
                }
                if (reduced) dampedDragAnimation.snapToValue(clamped) else dampedDragAnimation.updateValue(clamped)
                if (!last.isNaN() && !reduced) {
                    val dx = (clamped - last) * liveTabWidthPx * if (isLtr) 1f else -1f
                    animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dx) }
                }
                last = clamped
            }
        }
    }

    // F8.75 (richiesta E-51 di Pampa Archive) · Il secondo tocco sulla scheda gia' scelta, col dito.
    //
    // Sulla scheda scelta sta la bolla, una sorella della fila disegnata sopra di lei e con i suoi gesti (la luce del
    // dito e la presa della 3.x): un tocco li' lo prende lei, e il `clickable` della scheda sotto non lo vede mai. Fino
    // alla R19 il secondo tocco arrivava solo con TalkBack (il nodo della scheda), o per caso: se il dito tremava di un
    // pixel la presa «si muoveva» e il rilascio sceglieva la scheda stessa.
    //
    // Questo e' il tocco della scheda sotto la bolla: un dito che scende sulla scheda scelta (quella dell'app, sotto la
    // bolla), non si sposta oltre la soglia del tocco e si alza prima della pressione lunga, con un rilascio che nessuno
    // ha preso. Chiama l'`onClick` della scheda (nella forma a elenco `onReselect`) col colpo del tocco di una scheda,
    // come il ramo «stessa scheda» del `clickable` qui sotto. Non consuma niente: la bolla si gonfia e si posa come
    // prima, e la presa che si muove resta un trascinamento. Sta dopo la presa nella catena, quindi vede il rilascio
    // prima di lei (passaggio `Main`, dall'interno all'esterno) e la avvisa con `reselectTapped`. Solo la tab bar: la
    // pillola guidata da un pager (`puckDriver`) e il piano (`field`) non cambiano.
    //
    // R7-C3 (review R7, W3 difetto 1): e il tocco su una scheda che la bolla, appena partita verso un'altra, copre ancora.
    // Toccata la seconda scheda e, entro i 160 ms dell'attesa, di nuovo quella aperta, il dito cade sulla bolla che sta
    // lasciando la scheda aperta: la presa lo prendeva, si posava sulla seconda e il rinvio consegnava la seconda (al PC,
    // due tocchi a 80 ms). Con un tocco in attesa ([PendingTabTap]) un tocco qui vale per la scheda sotto il dito: quella
    // aperta annulla l'attesa e riporta la bolla, un'altra prende il posto della scelta in attesa.
    val reselectHaptics by rememberUpdatedState(crossingHaptics)
    val reselectKey by rememberUpdatedState(selectedTabKey)
    val puckReselect = if (field != null || puckDriver != null) Modifier else Modifier.pointerInput(dampedDragAnimation, isLtr) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            reselectTapped[0] = false
            // La scheda sotto il dito: la bolla e' larga una scheda e sta dove dice il suo valore.
            val offset = (down.position.x / size.width.coerceAtLeast(1) - 0.5f) * if (isLtr) 1f else -1f
            val under = (dampedDragAnimation.value + offset).roundToInt()
            val tab = currentTabs.value.getOrNull(under)
            if (standaloneSelected || tab == null) return@awaitEachGesture
            val passing = pendingTap.key != null && under != currentIndex
            if (!passing && (under != currentIndex || tab.key != reselectKey)) return@awaitEachGesture
            while (true) {
                val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if ((touch.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                if (touch.pressed) continue
                if (!touch.isConsumed && touch.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                    reselectTapped[0] = true
                    reselectHaptics.play(FluidHapticEvent.Tap)
                    if (passing) {
                        // La bolla torna (o va) sulla scheda toccata: il rilascio della presa, subito dopo, si posa li'.
                        currentIndex = under
                        dampedDragAnimation.updateValue(under.toFloat())
                        pendingTap.schedule(animationScope, tab.key, latestSelectedKey, currentTabs)
                    } else {
                        tab.onClick()
                    }
                }
                return@awaitEachGesture
            }
        }
    }

    val onDarkBar = GlassDefaults.isDarkSurface()
    // Il pannello esiste se la barra se lo fa da sola (c'e' un fondale) o se l'app ne ha passato uno.
    val onGlass = LocalTabBarField.current != null || tabBarContentModifier !== Modifier
    val interactiveHighlight = remember(animationScope, onDarkBar, onGlass) {
        GlassTouchHighlight(
            animationScope = animationScope,
            onDarkSurface = onDarkBar,
            // La barra e' vetro, non una riga opaca: sul chiaro la luce del dito si somma (bianca,
            // stretta, ~18 livelli di picco) invece di stendere nero sopra. Il nero all'8% su tutta
            // la superficie piu' il punto al 15% era la regola di `GlassTouchHighlight` per le
            // superfici opache; su un vetro e' inchiostro su una faccia che trasmette, e tenere
            // premuto il puck su una barra chiara abbassava di un 8% la luminanza di tutta la barra e
            // faceva diventare grigia la fascia chiara in alto (211 -> 195, e 187 -> 171 sul verde
            // della galleria), scurendo anche il fondo che deve restare chiaro dietro le icone tinte.
            // Misurato sull'S25: spenta questa luce la barra premuta torna identica a quella a
            // riposo; l'ombra di piattaforma (`.shadow`), sospettata, non c'entra: tolta, non cambia
            // un pixel dentro la sagoma. Sullo scuro non cambia niente.
            onGlass = onGlass,
            position = { size, offset ->
                Offset(
                    if (isLtr) paddingStartPx + (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset
                    else size.width - paddingStartPx - (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset,
                    size.height / 2f
                )
            }
        )
    }

    // Invisible tinted copy of the tabs, sampled by the puck below so the
    // selected icon shows through the glass in the accent color.
    val tabsBackdrop = rememberLayerBackdrop()
    // M5 · Col vetro nuovo `tabsBackdrop` è la riga visibile (i glifi riletti dalla bolla); la riga nascosta dell'engine 3
    // (il materiale della barra con le icone tinte) si registra qui, per la lente limpida della bolla premuta.
    val lensRow = rememberLayerBackdrop()
    val inkFade = LocalGlassInkFade.current
    // Quello che c'e' *sotto* le icone tinte, dentro il puck: la pellicola del pannello, e l'inchiostro
    // che su quella pellicola si legge. Vedi [legibleInk] e il commento sulla riga nascosta.
    // LOCAL CHANGE (F1B.5, giro di correzione): la tinta letta una volta, per la pellicola e per la pillola nuova.
    val paneTint = GlassDefaults.floatingTint()
    val paneFilm = paneTint.overlay
    // LOCAL CHANGE (F1B, giro di correzione): la pellicola della barra quando e' dipinta com'e' (`Fixed`, cioe' sopra
    // il contrasto di sistema standard), per la pillola nuova; e l'inchiostro dell'etichetta, che e' testo (4,5:1) e
    // non si schiarisce quando il contrasto sale (vedi [puckLabelInk]). Un pannello dell'app: la pellicola non si sa.
    val barFilm = if (!appSuppliesPane && glassTintLiquidMode(paneTint) == GlassTintMode.Fixed) paneTint.overlay else Color.Unspecified
    val systemContrast = LocalFluidSystemContrast.current
    val puckTextInk = remember(accentColor, paneFilm, barFilm, onDarkBar, systemContrast) {
        puckLabelInk(
            accent = accentColor,
            barFilm = barFilm,
            standardFilm = filmBeforeContrast(paneFilm, systemContrast),
            onDarkSide = onDarkBar,
        )
    }
    // F8.83: la riga nascosta (quella che la lente premuta mostra) porta lo stesso inchiostro della scheda scelta a
    // riposo: premendo, la scheda non cambia colore. Era [legibleInk] contro la pagina peggiore, un secondo colore.
    val puckInk = puckTextInk
    // R7-C3 (review R7, W3 difetto 2): due inchiostri nella scheda scelta, l'icona a 3:1 ([puckGlyphInk]) e la scritta
    // a 4,5:1 ([puckTextInk]). Fino alla R7, a contrasto standard, una tinta sola per tutte e due: quella del glifo, e la
    // scritta stava vicina a 3:1. Le due fasce le separa [markPuckInkBands] all'altezza in cui cominciano le scritte,
    // che la riga visibile misura ([TabLabelBand]); il filtro le tinge ([puckInkSelector]). Nessuno strato in piu'.
    val glyphInk = remember(accentColor, paneFilm, barFilm, onDarkBar, systemContrast) {
        puckGlyphInk(
            accent = accentColor,
            barFilm = barFilm,
            standardFilm = filmBeforeContrast(paneFilm, systemContrast),
            onDarkSide = onDarkBar,
        )
    }
    val puckInkSelection = remember(glyphInk, puckInk) { puckInkSelector(glyphInk, puckInk) }
    val labelBand = remember(tabsCount) { TabLabelBand(tabsCount) }
    val labelSplitPx = with(density) {
        (sizes.tabExpandedContentPadding.calculateTopPadding() + PuckInkSplitBelowLabelTop).toPx()
    }
    // Whether the accent-tinted copy of the tabs is worth keeping alive; see
    // where it is composed below.
    // Whenever the puck is pressed, by a finger or by a tap on a tab — because that copy of the
    // tab row is *what the puck is made of*, and gating it on a real finger took the glass out of
    // every tap. Which was the whole point of pressing on a tap in the first place.
    //
    // `derivedStateOf`, and it is not a flourish: reading `pressProgress` straight into a local
    // registers this whole composable as a reader of an animation, so it recomposed on every
    // frame of every press — the row, its tabs, their icons and labels, sixty times a second,
    // for a Boolean that changes exactly twice per gesture.
    val tapLensPressure = remember(dampedDragAnimation) { Animatable(0f) }
    // M5c · La lente limpida e la riga nascosta che lei guarda, composte **dal fotogramma del tocco** fino a dopo la fine
    // della dissolvenza della pagina, col vetro nuovo. Fino a M5c si componevano quando la pressione partiva (il primo
    // fotogramma della bolla) e uscivano quando tornava a zero (l'ultimo): due fotogrammi più cari proprio sui bordi del
    // movimento, e le animazioni vanno a orologio, quindi un fotogramma lungo lì salta avanti la bolla. Il fotogramma del
    // tocco è già il caro (la pagina che cambia) e la bolla lo aspetta (`TabPuckPageFrames`). A pressione zero la lente è
    // trasparente e la riga nascosta lo è sempre: tenerle composte non cambia niente di quello che si vede.
    val lensHeld = remember(dampedDragAnimation) { mutableStateOf(false) }
    val lensGeneration = remember(dampedDragAnimation) { intArrayOf(0) }
    val lensPressure = remember(dampedDragAnimation) {
        { maxOf(dampedDragAnimation.pressProgress, tapLensPressure.value) }
    }
    val tabsTinted by remember(lensPressure, lensHeld) {
        derivedStateOf { lensPressure() > 0f || lensHeld.value }
    }
    // Letta una volta qui, in composizione, e passata al puck cosi': la scelta di cosa campionare e
    // quella di quanto sfocare devono cambiare nello stesso fotogramma, e una lambda che rileggesse
    // `tabsTinted` in fase di disegno non darebbe questa garanzia.
    val sampledRowIsHidden = tabsTinted

    // LOCAL CHANGE (4.0, piano «iOS in Android» F1B.4): dove il vetro e' quello nuovo, pillola e riga nascosta
    // prendono il materiale della ricetta (vedi [LiquidPuck]); altrove, e sotto Android 13, null e tutto com'era.
    val liquidPuck = if (
        backdrop != null &&
        rememberFluidGlassModel(shapes.tabShape, GlassFalloff.Uniform, paneOptics) == FluidGlassModel.Liquid &&
        glassFieldRenders(shapes.tabBarShape)
    ) {
        rememberLiquidPuck(
            tabShape = shapes.tabShape,
            optics = paneOptics,
            darkSide = onDarkBar,
            barShortSideDp = sizes.barHeight.value,
            pressed = lensPressure,
            film = if (glassConfig.puckColor.isSpecified) puckWash.copy(alpha = puckWash.alpha * puckRestAlpha) else Color.Unspecified,
            // LOCAL CHANGE (F1B.5, giro di correzione): sopra il contrasto standard pillola e riga nascosta seguono la
            // pellicola della barra (vedi `barFilm` qui sopra).
            barFilm = barFilm,
        )
    } else {
        null
    }

    // It only needs to be recorded once, though, and that is the difference between this row
    // being affordable and not.
    //
    // Left alone it re-records its subtree *and re-captures the whole screen* on every frame it
    // exists, for the length of the press ramp — and after a tap those frames are exactly the
    // ones in which the app is building the page it just navigated to. What the puck needs is an
    // image to refract, not a live one: the row itself does not move while the puck slides over
    // it, so a single capture serves the whole gesture. Two frames in, it stops.
    val tintedRowSettled = remember { mutableStateOf(false) }
    LaunchedEffect(tabsTinted) {
        tintedRowSettled.value = false
        if (tabsTinted) {
            withFrameNanos {}
            withFrameNanos {}
            tintedRowSettled.value = true
        }
    }

    Box(
        modifier
            .width(with(density) { totalWidthPx.toDp() })
            // The whole group travels, not just the pane.
            //
            // With the shared element on the row alone, the overlay drew that
            // row above everything in the layout for the length of the unfold —
            // and the indicator, an ordinary sibling underneath it, was hidden
            // until the overlay handed the row back. That is the pop: the
            // selection appeared at the end instead of growing with the bar.
            // Hoisted here, pane, indicator and icon keep the order they have
            // at rest and arrive together.
            .sharedElement(
                sharedContentState = rememberSharedContentState("tabGroup"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .then(if (field == null) Modifier else Modifier.pointerInput(dampedDragAnimation, tabKeys, isLtr) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = liveTabWidthPx.coerceAtLeast(1f)
                    fun slot(x: Float): Float = tabBarSlot(x, size.width.toFloat(), paddingStartPx, width, tabsCount, isLtr)
                    val first = slot(down.position.x)
                    val onPuck = !standaloneSelected && abs(first - dampedDragAnimation.value) <= 0.5f
                    val start = if (onPuck) down else awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    tapTravel.value = false
                    tapTarget[0] = -1
                    dampedDragAnimation.press()
                    var dragging = !onPuck
                    var position = if (onPuck) dampedDragAnimation.value else slot(start.position.x)
                    var previous = position.roundToInt()
                    if (dragging) {
                        // R7-C3: un trascinamento decide al rilascio; il tocco rimasto in attesa non vale più.
                        pendingTap.cancel()
                        dampedDragAnimation.updateValue(position)
                    }
                    try {
                        do {
                            val touch = awaitPointerEvent(if (dragging) PointerEventPass.Initial else PointerEventPass.Main).changes.firstOrNull { it.id == start.id } ?: break
                            if (touch.isConsumed && touch.pressed) break
                            if (!touch.pressed) {
                                if (dragging && !touch.isConsumed) {
                                    touch.consume()
                                    val target = position.roundToInt()
                                    currentIndex = target
                                    if (reducedMotionState.value) dampedDragAnimation.snapToValue(target.toFloat())
                                    else dampedDragAnimation.updateValue(target.toFloat())
                                    currentTabs.value.getOrNull(target)?.onClick?.invoke()
                                }
                                break
                            }
                            if (!dragging && abs(touch.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                dragging = true
                                pendingTap.cancel()
                            }
                            if (dragging) {
                                position = (first + (touch.position.x - down.position.x) / width * if (isLtr) 1 else -1)
                                    .coerceIn(0f, (tabsCount - 1).toFloat())
                                touch.consume()
                                dampedDragAnimation.updateValue(position)
                                if (previous != position.roundToInt()) crossingHaptics.play(FluidHapticEvent.Tick)
                                previous = position.roundToInt()
                            }
                        } while (true)
                    } finally {
                        dampedDragAnimation.updateValue(currentIndex.toFloat())
                        dampedDragAnimation.release()
                    }
                }
            })
            .then(if (field != null || LocalTabBarSelection.current?.moving == true) Modifier.tabBarPane(
                TabBarPiece.Group, shapes.tabBarShape, elevations.expandedElevation, colors.backgroundColor, tabBarContentModifier,
            ) else Modifier),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = panelOffset }
                .then(if (field == null && LocalTabBarSelection.current?.moving != true) Modifier.tabBarPane(TabBarPiece.Group, shapes.tabBarShape, elevations.expandedElevation, colors.backgroundColor, tabBarContentModifier) else Modifier)
                .then(interactiveHighlight.modifier)
                .padding(sizes.tabBarContentPadding)
                // La lente legge i glifi fermi dalla riga visibile, anche a pressione zero.
                .then(if (liquidPuck != null) Modifier.layerBackdrop(tabsBackdrop) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(sizes.tabSpacing)
        ) {
            allTabs.forEachIndexed { index, tab ->
                val badge = tab.badge
                // pm-f1/ge (E01): la frase del segno sul nodo della zona (il `clickable` qui sotto, che
                // la barra costruisce); il segno disegnato e' muto. Null senza segno: niente cambia.
                val badgePhrase = fluidTabBadgePhrase(badge, labels)
                Tab(
                    icon = {
                        if (badge == null) {
                        Box(
                            modifier = Modifier.recordTabCenter(field, tab.key)
                                .graphicsLayer {
                                    // Unselected tabs sat back at 60% until 4.0; now at full ink, like
                                    // Apple's (R6: 4,8:1 against 17:1). The selected one is never dimmed,
                                    // so the puck must not darken it.
                                    alpha = if (tab.key == selectedTabKey) 1f else FluidTabUnselectedIconAlpha
                                }
                                .then(
                                    if (tab.key == selectedTabKey) {
                                        Modifier.sharedElement(
                                            sharedContentState = rememberSharedContentState("tab#${tab.key}-icon"),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            zIndexInOverlay = 1f
                                        )
                                    } else {
                                        Modifier.animateEnterExitTab(
                                            sharedTransitionScope = this@ExpandedTabs,
                                            animatedVisibilityScope = animatedVisibilityScope
                                        )
                                    }
                                )
                        ) {
                            tab.icon()
                        }
                        } else {
                            // Col segno: il segno viaggia ed entra con la scheda (stesso elemento
                            // condiviso o stessa entrata), ma non si attenua con lei. Al 60% non
                            // reggerebbe piu' il suo contrasto, e su una zona che non e' quella in cui
                            // si e' — il caso per cui esiste — sarebbe il segno meno leggibile.
                            // F8.73 (M-85, Pampa Mail): l'entrata della scheda non scelta e' uno strato (alfa e
                            // sfocatura, anche a riposo) e ritagliava ai suoi limiti: posato attorno all'ancora,
                            // grande quanto l'icona, del pallino che sporge restava un quarto. Lo stesso strato va
                            // ora sull'icona e sul segno, ognuno nei suoi limiti; la scheda scelta resta com'era.
                            val enter = if (tab.key == selectedTabKey) Modifier else Modifier.animateEnterExitTab(
                                sharedTransitionScope = this@ExpandedTabs,
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                            Box(
                                modifier = if (tab.key == selectedTabKey) {
                                    Modifier.sharedElement(
                                        sharedContentState = rememberSharedContentState("tab#${tab.key}-icon"),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        zIndexInOverlay = 1f
                                    )
                                } else {
                                    Modifier
                                }
                            ) {
                                FluidTabBadgeAnchor(badge, markModifier = enter) {
                                    Box(
                                        enter.recordTabCenter(field, tab.key).graphicsLayer {
                                            alpha = if (tab.key == selectedTabKey) 1f else FluidTabUnselectedIconAlpha
                                        }
                                    ) {
                                        tab.icon()
                                    }
                                }
                            }
                        }
                    },
                    title = {
                        Box(
                            Modifier.recordTabCenter(field, tab.key, label = true).animateEnterExitTab(
                                sharedTransitionScope = this@ExpandedTabs,
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                        ) {
                            tab.title()
                        }
                    },
                    isInline = false,
                    isStandalone = false,
                    contentScale = if (index == currentIndex) {
                        { lerp(1f, 1.12f, lensPressure()) }
                    } else {
                        null
                    },
                    // R7-C3: dove comincia la fascia delle scritte, per i due inchiostri della scheda scelta.
                    onLabelTop = { y -> labelBand.place(index, y + labelSplitPx) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .skipToLookaheadSize()
                        .clip(shapes.tabShape)
                        .then(
                            if (badgePhrase != null) {
                                Modifier.semantics { stateDescription = badgePhrase }
                            } else {
                                Modifier
                            }
                        )
                        // F8.39 (M-07 di Pampa Mail): la zona e' una scheda, scelta o no, come nel rail. Sul nodo della
                        // zona, che e' il `clickable`: il ruolo non sale da un figlio (vedi `fluidTabSelected`).
                        .semantics { this.selected = tab.key == selectedTabKey }
                        .tapClickable(
                            role = Role.Tab,
                            // No ripple here, and this is the row where that matters: the puck
                            // *is* the selection indicator, so a ripple under it is a second
                            // answer to the same question, and the two do not arrive together.
                            // The ripple starts on touch-down; the puck could not move until the
                            // app had navigated and handed the bar a new `selectedTabKey`, a whole
                            // round trip later. What that reads as is the tab lighting up and the
                            // pill catching up afterwards. The inline tab and the standalone
                            // circle keep their indication — they have no puck to speak for them.
                            indication = null,
                            onClick = {
                                // And the puck leaves with the finger. Optimistic on purpose: the
                                // tap is a statement about where the selection is going, the
                                // navigation is how it gets there, and making the indicator wait
                                // for the second is what put the lag in. If the app refuses the
                                // change, the sync effect below is what puts the puck back.
                                if (index != currentIndex && reducedMotion) {
                                    // E02: con il movimento ridotto non c'e' un viaggio da far
                                    // vedere, quindi niente da aspettare: la pillola e' gia' li' e la
                                    // pagina parte subito.
                                    currentIndex = index
                                    dampedDragAnimation.snapToValue(index.toFloat())
                                    pendingTap.cancel()
                                    tab.onClick()
                                } else if (index != currentIndex && puckDriver == null) {
                                    currentIndex = index
                                    // F8.58: il tocco della 3.x, che sul Tab S9 «andava sempre» (Alessio, 1/12).
                                    // animateToValue, which is press-travel-release: the puck grows into glass,
                                    // crosses, and settles, exactly as if a finger had dragged it there and let go.
                                    dampedDragAnimation.animateToValue(index.toFloat())
                                    // And the page waits for it. The puck's animation is driven by wall clock,
                                    // and composing a new page takes the main thread for long enough that the
                                    // next frame to reach the screen can be eighty milliseconds late: the journey
                                    // runs on cheap frames, and the page starts building as it lands. The cost is
                                    // `FluidMotion.TabPuckLeadMillis` before the page changes. Dalla M5 alla R16
                                    // la pagina cambiava nel fotogramma del tocco (e dalla M5c si dissolveva con la
                                    // lente piena fino a 180 ms): sul tablet il fotogramma caro cadeva sulla
                                    // partenza della bolla e la fine perdeva fotogrammi («il lag finale»).
                                    //
                                    // R7-C3 (review R7, W3 difetto 1): la scelta in attesa e' una sola. Fino alla R7 ogni
                                    // tocco lanciava un suo rinvio con la scheda di quel momento: toccata la seconda e,
                                    // prima dei 160 ms, la terza, la bolla andava alla terza e l'app riceveva la seconda e
                                    // poi la terza (con le pagine vive la seconda compariva per un attimo, e in Mail e
                                    // Archive passava al loro navigatore). Ora il tocco dopo sostituisce quello prima; la
                                    // scheda che l'app mostra gia' annulla l'attesa senza consegnare niente (ne' una
                                    // scelta ne' un «torna in cima»); una scelta arrivata da fuori nel frattempo vince; e
                                    // la scheda si rilegge dalla lista di adesso. Il ritorno sulla scheda aperta mentre la
                                    // bolla e' ancora sopra di lei lo vede `puckReselect`.
                                    pendingTap.schedule(animationScope, tab.key, latestSelectedKey, currentTabs)
                                } else if (index != currentIndex) {
                                    pendingTap.cancel()
                                    currentIndex = index
                                    // F8.58: da qui in giù solo la pillola guidata da un pager (`FluidSegmentedPager`),
                                    // che resta com'era.
                                    // M5 (scelta di Alessio del 28/11): insieme, come iOS. La pagina
                                    // cambia adesso, nel fotogramma del tocco, e la bolla viaggia
                                    // insieme. Fino a M5 la pagina aspettava 160 ms dietro la bolla
                                    // (`TabPuckLeadMillis`), e il suo primo fotogramma, il più caro,
                                    // cadeva proprio sull'arrivo: la bolla saltava gli ultimi 60 ms.
                                    //
                                    // La bolla parte dopo `TabPuckPageFrames` fotogrammi, quelli che
                                    // portano la pagina nuova e il suo fondale alla barra. Le
                                    // animazioni vanno a orologio: partita in quei fotogrammi, la
                                    // bolla ne salterebbe la durata; partita dopo, si vede tutta,
                                    // anche alla prima visita di una pagina che si costruisce da zero.
                                    // Le pagine delle schede restano vive (`FluidTabPages`): dalla
                                    // seconda visita quei fotogrammi costano poco.
                                    tapTarget[0] = index
                                    // M5c: la lente si compone adesso, nel fotogramma del tocco (vedi `lensHeld`).
                                    val generation = ++lensGeneration[0]
                                    if (liquidPuck != null) {
                                        tapTravel.value = true
                                        lensHeld.value = true
                                    }
                                    tab.onClick()
                                    animationScope.launch {
                                        repeat(FluidMotion.TabPuckPageFrames) { withFrameNanos { } }
                                        // Un altro tocco, un trascinamento o una scelta da fuori nel
                                        // frattempo: questa partenza non vale più.
                                        if (tapTarget[0] != index) {
                                            if (lensGeneration[0] == generation) lensHeld.value = false
                                            return@launch
                                        }
                                        tapTarget[0] = -1
                                        // Il tocco Liquid fa ancora lente; il rientro ottico può partire
                                        // anche mentre la molla sta finendo la corsa verso la scheda.
                                        if (liquidPuck != null) {
                                            dampedDragAnimation.updateValue(index.toFloat())
                                            tapLensPressure.animateTo(0f, tabBarTapLensPressure(tapLensPressure.value))
                                            // M5c: la lente esce di composizione dopo la fine della dissolvenza della
                                            // pagina (20 ms dopo la lente) e due fotogrammi, quando non si muove più
                                            // niente. Un tocco nuovo nel frattempo la tiene per sé.
                                            repeat(4) { withFrameNanos { } }
                                            if (lensGeneration[0] == generation) lensHeld.value = false
                                        } else {
                                            dampedDragAnimation.animateToValue(index.toFloat())
                                        }
                                    }
                                } else if (pendingTap.key != tab.key) {
                                    // Re-selecting the tab you are on is "take me to the top",
                                    // and nothing moves, so there is nothing to wait for.
                                    tab.onClick()
                                }
                                // R7-C3: altrimenti la bolla sta gia' andando su questa scheda e la sua scelta aspetta i
                                // 160 ms: un secondo tocco non la consegna una seconda volta (fino alla R7 la consegnava
                                // subito, e poi di nuovo il rinvio).
                            },
                        )
                        .padding(sizes.tabExpandedContentPadding)
                )
            }
        }

        // LOCAL CHANGE: only while the puck is being touched.
        //
        // This is a second, invisible copy of the whole tab row, kept so the
        // selected icon can show through the puck's glass in the accent colour.
        // It is also a full row composed, measured and recorded into a layer for
        // every frame the bar is on screen, which is every frame of every scroll:
        // measured at 8ms a frame on the home page, for a tint that only exists
        // while a finger is on the puck. Composed when that happens instead.
        // M5: anche col vetro nuovo, mentre la bolla è premuta: è ciò che la sua lente limpida guarda (vedi sotto).
        // R40-B2 · M-194: sotto API 31 non esiste RenderEffect (niente sfocatura né lente): non registrare né campionare
        // la pagina nitida in una riga nascosta.
        if (backdrop != null && isRenderEffectSupported() && tabsTinted) {
            // Dal raggio di base e dal ruolo, come il pannello della barra (`glassSurface` fa la
            // stessa moltiplicazione): una frazione stabile, non qualcosa da ricalcolare a ogni
            // fotogramma. La regola della taglia non entra: e' dinamica, e sotto i 64 dp di una
            // barra normale vale zero. Se il pannello e' dell'app il raggio e' gia' quello finale,
            // e la risoluzione e' quella a cui registra il suo (`glassResolutionScale` del raggio).
            //
            // Passed to `backdropScale` and nowhere else. In the fork this row
            // came from, `backdropScale` shrank only the recorded *size* and the
            // caller had to pre-multiply every effect parameter by it to match;
            // here the effect scope is handed a scaled density, so the same
            // multiplications would land squared. It compiles either way and it
            // shows up only as glass that looks wrong.
            val tabsBackdropScale = glassResolutionScale(
                floatingBarBlurDp(
                    appSuppliesPane = appSuppliesPane,
                    blurRadiusDp = glassConfig.blurRadius.value,
                    blurScale = paneOptics.blurScale,
                )
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(if (liquidPuck != null) lensRow else tabsBackdrop, frozen = { tintedRowSettled.value })
                    // F2.3b: la riga d'accento svanisce e risale con l'inchiostro della barra quando la barra gira. Il
                    // puck la campiona da questo layer, fuori dalla dissolvenza del contenuto: senza, sul tablet la
                    // scheda scelta restava nell'accento del lato vecchio per i sei fotogrammi in cui il resto e'
                    // trasparente, e passava all'altro di colpo. Dentro la registrazione, come lo spostamento: cambia
                    // senza registrare di nuovo.
                    .graphicsLayer {
                        translationX = panelOffset
                        alpha = inkFade()
                    }
                    // Padding here (not after drawBackdrop, like the tail
                    // .padding below) so it actually shrinks this row's own
                    // measured bounds — matching LiquidBottomTabs' explicit
                    // .height(56dp) vs the main row's 64dp: what tabsBackdrop
                    // captures needs to be genuinely inset, not full-bleed.
                    .padding(sizes.tabBarContentPadding)
                    // LOCAL CHANGE (F1B.4): sul materiale nuovo la riga e' il materiale della barra (vedi
                    // [LiquidPuck.rowModifier]). Il ramo `else` e' la catena di sempre, lasciata com'era anche
                    // nell'indentazione: la `.drawBackdrop(` qui sotto continua `else Modifier`.
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { shapes.tabBarShape },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            vibrancy()
                            // Without any blur here, this hidden row's lens()
                            // distortion (below) samples the raw, sharp backdrop —
                            // that's what made the puck look like undistorted,
                            // "blur gone" background while dragging. Kyant's source
                            // uses the SAME blur as the bar's own pane on its hidden
                            // row (8dp on both); we drive it from the user's own
                            // glass blur setting, and from the bar's own role and
                            // size, so it is the pane's blur and not a lighter one.
                            // When the app built the pane the setting already is its
                            // blur, and it is used as it stands.
                            //
                            // Il puck non ne aggiunge altra: questo e' tutto il vetro
                            // che vede, e lo vede con le icone sopra.
                            blur(
                                floatingPaneBlurPx(
                                    appSuppliesPane = appSuppliesPane,
                                    optics = paneOptics,
                                    baseBlur = glassConfig.blurRadius,
                                    paneHeightPx = size.height + paneExtraHeight.toPx(),
                                    quality = glassQuality,
                                )
                            )
                            lens(
                                15f.dp.toPx() * progress,
                                18f.dp.toPx() * progress
                            )
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        // La stessa pellicola del pannello della barra, sotto le icone. In Kyant la
                        // riga nascosta ha il `containerColor` della barra, e per costruzione il puck
                        // e' fatto del *materiale della barra*; qui il riempimento e' trasparente
                        // (`makesOwnGlass`, 2.3.1) e la tinta del pannello la dipinge `glassSurface`,
                        // che la riga non vede: il puck premuto era piu' vivido della barra attorno, e
                        // l'icona tinta d'accento stava su una pagina non filmata. Sopra un riquadro
                        // verde, accento verde su verde: 1.1:1, quasi invisibile. Non e' un muro
                        // opaco come il `surfaceContainerHigh` della 2.3.1: e' una pellicola al 50%,
                        // la pagina rifratta ci passa attraverso.
                        onDrawSurface = {
                            drawRect(colors.backgroundColor)
                            drawRect(paneFilm)
                        },
                        backdropScale = tabsBackdropScale,
                        frozen = rememberFrozenOr(LocalFluidTabBarBackdropFrozen.current, tintedRowSettled),
                        // Come il puck: la riga nascosta E' il materiale del pannello, rifatto
                        // dalla pagina cruda. Appoggiata sul pannello sfocherebbe due volte.
                        nestInContainer = false,
                        // Same GPU-saving trick as Modifier.liquidGlass: record this
                        // hidden row at a fraction of surface resolution and let the
                        // blur hide the upscale — was left at the 1f (full-res)
                        // default here even though liquidGlass already uses this.
                    )
                    .then(interactiveHighlight.modifier)
                    // NOT a second .padding(sizes.tabBarContentPadding) here — the one
                    // above (before drawBackdrop) already insets this row's measured
                    // bounds. A second one compounded the inset only on this hidden
                    // row (the visible row above applies it exactly once), shifting
                    // its tabs right of their real counterparts — the puck's sampled
                    // icon then visibly drifted from the real icon under it.
                    // L'accento, ma letto: `puckInk` e' l'accento portato (verso il nero sul chiaro,
                    // verso il bianco sullo scuro) fin dove regge 3:1 contro la pellicola sopra la
                    // peggiore delle pagine. L'accento tal quale e' piu' chiaro di quasi ogni fondo
                    // di mezzo tono, e con la pellicola sola non arriva a 3:1 sopra un riquadro
                    // vivido (a conti fatti 2.2:1 sul verde della galleria; senza pellicola, misurato, 1.1:1).
                    // LOCAL CHANGE (F1B, giro di correzione): col materiale nuovo la riga porta l'etichetta che si legge
                    // sotto la pillola premuta: l'inchiostro del testo (a contrasto standard e' lo stesso).
                    // F8.83: a contrasto standard e' l'accento letto sulla bolla ([puckRestInk]), non contro la pagina
                    // peggiore: quella lo portava quasi al bianco sullo scuro. Sopra un riquadro vivido della stessa
                    // famiglia dell'accento la scheda premuta si legge meno, come in iOS; sopra uno scuro la barra gira.
                    // R7-C3: due inchiostri, l'icona e la scritta (vedi `puckInkSelection`): i segni dentro lo strato,
                    // perche' il filtro li legga e li tolga.
                    .graphicsLayer(colorFilter = puckInkSelection)
                    .drawWithContent {
                        drawContent()
                        markPuckInkBands(labelBand.top.floatValue)
                    },
                horizontalArrangement = Arrangement.spacedBy(sizes.tabSpacing)
            ) {
                allTabs.forEachIndexed { index, tab ->
                    val badge = tab.badge
                    Tab(
                        // pm-f1/ge (E01): il segno anche qui, o sotto la lente sparisce. Tinto con il
                        // resto della riga: la pillola premuta lo mostra nell'inchiostro dell'icona.
                        icon = if (badge == null) tab.icon else { { FluidTabBadgeAnchor(badge) { tab.icon() } } },
                        title = tab.title,
                        isInline = false,
                        isStandalone = false,
                        // Must match the visible row's per-tab contentScale (see
                        // above) — this hidden row is what the puck's glass samples,
                        // so if it doesn't zoom in sync with the real icon during a
                        // press/drag, the accent-tinted copy visibly drifts from the
                        // real icon on top, reading as a ghosted double image.
                        contentScale = if (index == currentIndex) {
                            { lerp(1f, 1.12f, lensPressure()) }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // Must match the visible row's skipToLookaheadSize() too
                            // (see below) — without it this hidden row can measure a
                            // hair differently under the shared-transition lookahead
                            // pass, leaving the puck's sampled icon slightly off from
                            // the real one even at rest.
                            .skipToLookaheadSize()
                            .padding(sizes.tabExpandedContentPadding)
                    )
                }
            }
        }

        // The draggable selection puck. Position and press/velocity-driven
        // scale come from dampedDragAnimation; tapping a tab still works via
        // each tab's own clickable — the puck only intercepts drags. Except the tab
        // under the puck, the selected one, whose clickable never sees a finger:
        // its tap is `puckReselect` (F8.75).
        //
        // LOCAL CHANGE: it grows in with the tabs it belongs to. The tab group is
        // a shared element and travels between the two states; the puck is not
        // part of it, so coming back from the folded bar it simply appeared,
        // final size and full strength, over tabs that were still on their way.
        //
        // A fade alone was not enough to fix that, and it is worth saying why: at
        // 160ms over a fold that takes twice as long, what you see is a
        // fully-formed puck arriving early and quickly — which is the same
        // complaint. It has to be the same length as the movement it belongs to,
        // and it has to move: the scale is what makes it read as the puck
        // settling onto the tab rather than being switched on there.
        // Driven from this composable's own first frame rather than from the
        // enter transition, which was the second wrong answer here and is worth
        // recording. Hung off `animatedVisibilityScope.transition`, the animation
        // starts at whatever the transition already is — and by the time the
        // expanded bar composes its puck, the transition has usually moved on, so
        // the value began at 1 and nothing animated at all. An Animatable started
        // on composition cannot miss its own beginning.
        // E02: con il movimento ridotto nasce intera, senza crescere.
        val puckEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (puckEnter.value < 1f) puckEnter.animateTo(1f, FluidMotion.PuckEnter)
        }
        // See the `frozen` argument below: the puck may only hold a capture once
        // it has one. A lambda so flipping it costs no recomposition — the glass
        // asks during draw.
        val groupSelection = animateFloatAsState(if (standaloneSelected) 0f else 1f,
            if (reducedMotion) snap() else FluidMotion.crossFade(), label = "groupSelection")
        val showPuck by remember(groupSelection) { derivedStateOf { groupSelection.value > 0f } }
        if (showPuck) {
        val tabBarFrozen = LocalFluidTabBarBackdropFrozen.current
        val puckFrozen = remember(tabBarFrozen, puckEnter) {
            { tabBarFrozen() && puckEnter.value >= 1f }
        }
        Box(
            Modifier
                .padding(sizes.tabBarContentPadding)
                .graphicsLayer {
                    val enter = puckEnter.value
                    alpha = enter * groupSelection.value
                    val enterScale = lerp(PuckEnterScale, 1f, enter)
                    scaleX = enterScale
                    scaleY = enterScale
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidthPx + panelOffset
                        else -dampedDragAnimation.value * tabWidthPx + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(if (field == null) dampedDragAnimation.modifier else Modifier)
                // F8.75: dopo la presa, per vedere il rilascio prima di lei (vedi `puckReselect`).
                .then(puckReselect)
                .width(sizes.tabWidth)
                .fillMaxHeight()
                // The puck's shape in plain paint, under the glass, while it is
                // arriving. Fading a pane of glass in is fading in something that
                // has nothing to show yet: a backdrop-sampling surface has no
                // capture on its first frames, so for the length of the entrance
                // the animation was running over an empty pill and the puck still
                // looked like it appeared all at once, at the end. This is what
                // grows into place; the glass takes over from underneath it as
                // soon as it has something to refract, and both draw the same
                // wash, so the hand-over is not a change of colour.
                .drawBehind {
                    val enter = puckEnter.value
                    if (enter < 1f) {
                        drawOutline(
                            shapes.tabShape.createOutline(size, layoutDirection, this),
                            // LOCAL CHANGE (F1B.4): sul materiale nuovo cresce il velo della pillola, non l'accento.
                            color = if (liquidPuck != null) {
                                liquidPuck.placeholder.copy(alpha = liquidPuck.placeholder.alpha * (1f - enter))
                            } else {
                                puckWash.copy(alpha = puckRestAlpha * (1f - enter))
                            },
                        )
                    }
                }
                .then(
                    // LOCAL CHANGE (F1B.4): la pillola sul materiale nuovo (vedi [LiquidPuck]). Stessa scelta del
                    // fondo del ramo di sempre (pagina, o pagina piu' riga nascosta mentre e' premuta), stessa
                    // crescita e stesso squash, stesso fermo.
                    // R40-B2 · M-194: sotto API 31 (`!isRenderEffectSupported()`) `drawBackdrop` non sfoca e
                    // ridisegnerebbe la pagina nitida sopra il ripiego della barra; si usa il ripiego solido/morbido.
                    if (liquidPuck != null) {
                        Modifier
                    } else if (backdrop != null && isRenderEffectSupported()) {
                        Modifier.drawBackdrop(
                            // Only combined while the hidden row above exists.
                            // An empty layer has no version for the surface to
                            // compare against, so sampling one makes the puck
                            // re-record the screen on every single frame — which
                            // is worse than the row it was meant to save.
                            backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)
                                .takeIf { sampledRowIsHidden } ?: backdrop,
                            shape = { shapes.tabShape },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                // Il puck non ha una sfocatura che cala con la pressione,
                                // e quella che aveva era il bug: la riga nascosta qui
                                // sotto sfocava 2 dp, quindi premendo il puck passava da
                                // 3 a 2 e la barra intorno ne aveva 3.6. Quanto sfoca e'
                                // deciso da cosa campiona, non dal gesto:
                                //  - pagina cruda (riposo): sfoca come il pannello;
                                //  - pagina piu' riga nascosta (premuto, trascinato): zero,
                                //    perche' la riga ha gia' la sfocatura del pannello e
                                //    un raggio in piu' sfocherebbe anche le icone che
                                //    porta sopra. Come il puck di Kyant, che non sfoca mai.
                                // `sampledRowIsHidden` cambia nella stessa composizione che
                                // cambia `backdrop`, quindi i due non si sfasano.
                                if (!sampledRowIsHidden) {
                                    blur(
                                        floatingPaneBlurPx(
                                            appSuppliesPane = appSuppliesPane,
                                            optics = paneOptics,
                                            baseBlur = glassConfig.blurRadius,
                                            paneHeightPx = size.height + paneExtraHeight.toPx(),
                                            quality = glassQuality,
                                        )
                                    )
                                }

                                // Refraction is weakest at REST and deepens while the
                                // puck is held and dragged: at rest the sharp overlay
                                // icon sits on top at full alpha, and any real bend
                                // there splits it from its lensed copy underneath —
                                // the doubled/ghosted icon. That overlay fades out
                                // over the first third of the press ramp, so by the
                                // time the bend is at full strength there is only one
                                // copy left to warp.
                                lens(
                                    lerp(0f.dp.toPx(), 10f.dp.toPx(), progress),
                                    lerp(0f.dp.toPx(), 12f.dp.toPx(), progress),
                                    // Dispersion is a drag-only flourish. It costs a
                                    // second, heavier shader, so a puck sitting still
                                    // should not be paying for it.
                                    chromaticAberration = progress > 0.01f
                                )
                            },
                            highlight = {
                                val progress = dampedDragAnimation.pressProgress
                                // Floored, not 0-at-rest. With no rim the puck's
                                // shape came entirely from its dark wash below,
                                // so it vanished into the bar whenever the bar
                                // itself sat on dark content. A specular rim
                                // reads against light AND dark, and unlike
                                // lightening the wash it leaves the selected
                                // icon (white by default, drawn on top) legible.
                                Highlight.Default.copy(
                                    alpha = lerp(PuckRestHighlightAlpha, 1f, progress)
                                )
                            },
                            shadow = {
                                val progress = dampedDragAnimation.pressProgress
                                // Same reasoning: a little separation at rest so
                                // the puck reads as a raised element rather than
                                // a flat patch of the bar.
                                Shadow(alpha = lerp(PuckRestShadowAlpha, 1f, progress))
                            },
                            innerShadow = {
                                val progress = dampedDragAnimation.pressProgress
                                InnerShadow(radius = 8f.dp * progress, alpha = progress)
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                // Lo squash e' quello della goccia (`glassDropSquash`), coi numeri
                                // di questa pillola: CON IL SEGNO e diviso per 10, e senza il
                                // cancello delle animazioni ridotte. Non si tocca un numero: la
                                // pillola e' uno dei tre metri.
                                val squash = glassDropSquash(
                                    velocity = dampedDragAnimation.velocity,
                                    divisor = GlassDropRecipe.SquashDivisor,
                                    signed = true,
                                    reducedMotion = false
                                )
                                scaleX /= squash.xDivisor
                                scaleY *= squash.yFactor
                            },
                            onDrawSurface = {
                                // What shows inside the puck is the hidden tinted tab
                                // row sampled back through this glass, so anything
                                // painted here lands ON TOP of the selected icon.
                                // Black at any real strength crushes it — hence an
                                // accent wash that defines the pill's shape while
                                // leaving the icon at full strength, deepening only
                                // while pressed.
                                val progress = dampedDragAnimation.pressProgress

                                // Was a hardcoded near-black at 0.8 alpha, which on a
                                // dark bar made the whole puck read as a dark blob and
                                // on a light theme was simply wrong. Colour and resting
                                // opacity are configurable now, and the unset default
                                // follows the theme instead of assuming dark.
                                drawRect(puckWash.copy(alpha = puckRestAlpha * (1f - 0.75f * progress)))
                            },
                            // LOCAL CHANGE, and this is what actually made the
                            // indicator appear out of nowhere. Freezing tells a
                            // surface to reuse its last capture instead of
                            // re-recording the screen while its bounds animate —
                            // which is right for the bar, and wrong for the puck:
                            // the puck does not exist while the bar is folded, so
                            // for the whole of the unfold it was reusing a capture
                            // it had never taken, and drew nothing at all. It
                            // arrived the instant the transition ended and the
                            // freeze lifted, at full strength, on the frame after
                            // everything else had finished moving. So it records
                            // for the frames it is arriving on, and freezes with
                            // the rest of the bar once it is there.
                            frozen = puckFrozen,
                            // Vetro su vetro (2.13.0): no. Il puck il materiale della barra lo
                            // ricostruisce da solo — a riposo sfoca la pagina cruda quanto il
                            // pannello, premuto guarda la riga nascosta che lo e' gia' — e infilarci
                            // anche il pannello lo sfocherebbe due volte (il difetto della 2.12.1).
                            nestInContainer = false,
                        )
                    } else {
                        val fallbackPuck = if (colors.backgroundColor.alpha > 0f) {
                            colors.backgroundColor.copy(
                                alpha = 0.5f + 0.5f * dampedDragAnimation.pressProgress
                            )
                        } else {
                            // R40-B2 · M-194: quando la barra fa il proprio vetro su API < 31, il fondo opaco è già
                            // disegnato da `floatingTint().fallback`; la pillola di selezione aggiunge solo il proprio
                            // velo morbido senza esporre il fondale nitido.
                            puckWash.copy(alpha = puckRestAlpha * (1f - 0.35f * dampedDragAnimation.pressProgress))
                        }
                        val fallbackElevation = if (colors.backgroundColor.alpha == 0f && !isRenderEffectSupported()) {
                            0.dp
                        } else {
                            elevations.expandedElevation * dampedDragAnimation.pressProgress
                        }
                        Modifier
                            .graphicsLayer {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                            }
                            .shadow(
                                shape = shapes.tabShape,
                                elevation = fallbackElevation
                            )
                            .background(fallbackPuck, shapes.tabShape)
                            .clip(shapes.tabShape)
                    }
                )
        ) {
            if (liquidPuck != null && backdrop != null) {
                val stretch: GraphicsLayerScope.() -> Unit = {
                    // Sul tocco si vede il polso della lente. Lo stiramento col dito resta al trascinamento.
                    val velocity = if (tapTravel.value) 0f else dampedDragAnimation.velocity
                    val squash = glassDropSquash(velocity, GlassDropRecipe.SquashDivisor,
                        signed = true, reducedMotion = reducedMotion)
                    if (puckDriver == null) {
                        // F8.58: la crescita della 3.x, le molle della goccia (`DropScaleX`, `DropScaleY`), anche al
                        // tocco (press-travel-release). Dalla F4B.3 la seguiva la curva della lente (`tabLensScale`).
                        scaleX = dampedDragAnimation.scaleX / squash.xDivisor
                        scaleY = dampedDragAnimation.scaleY * squash.yFactor
                    } else {
                        val scale = FluidMotion.tabLensScale(lensPressure(), dampedDragAnimation.pressedScale)
                        scaleX = scale / squash.xDivisor
                        scaleY = scale * squash.yFactor
                    }
                }
                Box(Modifier.matchParentSize().then(liquidPuck.puckModifier(backdrop, stretch, puckFrozen)))
                // M5 (Alessio, 28/11: «non calcola nemmeno rifrazione, riflessione, aberrazione cromatica… sempre senza
                // blur la pillola, come prima»). Premuta, la bolla è la lente **limpida** dell'engine 3: senza una
                // sfocatura sua guarda la barra (la riga nascosta: la pagina col materiale della barra e le icone tinte)
                // e, oltre il bordo della barra, la pagina; la piega ai bordi (10 e 12 dp alla pressione piena), con le
                // frange della dispersione, il riflesso del bordo e l'ombra interna che salgono con la pressione. Sopra
                // il vetro di riposo, che resta quello nuovo (barra + selezione, R6) e che la lente copre a metà
                // pressione. Fino a M5 la bolla premuta restava il materiale della barra rifatto da sé (smerigliato,
                // velato, la selezione più scura): la lente piegava una pagina già sfocata sotto un velo, la
                // dispersione dell'ottica `Floating` è spenta e il bordo non cresceva. Composta solo mentre c'è
                // pressione, come la riga nascosta.
                if (tabsTinted) {
                    val lensBlock: GraphicsLayerScope.() -> Unit = {
                        stretch()
                        alpha = tabLensClarity(lensPressure())
                    }
                    Box(Modifier.matchParentSize().drawBackdrop(
                        backdrop = rememberCombinedBackdrop(backdrop, lensRow),
                        shape = { shapes.tabShape },
                        effects = {
                            val press = lensPressure()
                            lens(10.dp.toPx() * press, 12.dp.toPx() * press, chromaticAberration = press > 0.01f)
                        },
                        highlight = { Highlight.Default.copy(alpha = lensPressure()) },
                        shadow = null,
                        innerShadow = {
                            val press = lensPressure()
                            InnerShadow(radius = 8.dp * press, alpha = press)
                        },
                        layerBlock = lensBlock,
                        frozen = puckFrozen,
                        nestInContainer = false,
                    ))
                }
                // I glifi riletti dalla lente: tinti **prima** della lente, così la dispersione li frangia nei tre colori
                // (tinta dopo, come fino a M5, la frangia diventava dell'inchiostro e spariva). Premuta, i glifi li porta
                // la lente limpida (dalla riga nascosta): questi lasciano il posto mentre lei arriva.
                // R7-C3: due inchiostri, l'icona a 3:1 e la scritta a 4,5:1 (vedi `puckInkSelection`). I segni si
                // disegnano sopra i glifi campionati, nello strato dell'effetto, e il filtro li legge e li tinge; senza
                // gli effetti (sotto Android 12) il filtro non c'e' e i segni nemmeno.
                val pigment = puckInkSelection
                val markBands: DrawScope.(DrawScope.() -> Unit) -> Unit = remember(labelBand) {
                    { drawGlyphs ->
                        drawGlyphs()
                        if (isRenderEffectSupported()) markPuckInkBands(labelBand.top.floatValue)
                    }
                }
                val glyphBlock: GraphicsLayerScope.() -> Unit = {
                    stretch()
                    alpha = 1f - tabLensClarity(lensPressure())
                }
                Box(Modifier.matchParentSize().drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { shapes.tabShape },
                    effects = {
                        val press = lensPressure()
                        colorFilter(pigment)
                        lens(10.dp.toPx() * press, 12.dp.toPx() * press, chromaticAberration = press > 0.01f)
                    },
                    layerBlock = glyphBlock, highlight = null, shadow = null, nestInContainer = false,
                    onDrawBackdrop = markBands,
                ))
            }
        }

        if (liquidPuck == null) {
        // The selected icon, drawn a second time above the puck.
        //
        // What shows *through* the puck is the hidden accent-tinted tab row
        // refracted by the glass, and the puck's surface tint necessarily paints
        // over it — so that copy can never be at full opacity. Redrawing the icon
        // here is the only way to keep it crisp.
        //
        // It rides the puck's own translation and squash, so the two cannot drift
        // apart mid-drag, and it always covers the dimmed copy underneath rather
        // than ghosting beside it. Which icon to draw is derived state, so this
        // recomposes when the puck crosses into a new tab, not every frame.
        val puckIndex by remember(tabsCount) {
            derivedStateOf {
                dampedDragAnimation.value
                    .fastRoundToInt()
                    .coerceIn(0, (tabsCount - 1).coerceAtLeast(0))
            }
        }
        Box(
            Modifier
                .padding(sizes.tabBarContentPadding)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidthPx + panelOffset
                        else -dampedDragAnimation.value * tabWidthPx + panelOffset
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    // Settled state only. Fades roughly three times faster than the
                    // press ramp, so it is fully gone a third of the way into the
                    // gesture instead of lingering over the moving puck. Read in the
                    // draw phase, so it costs no recomposition.
                    //
                    // And it rides the indicator's own entrance: arriving at full
                    // strength over a puck still growing under it read as two
                    // things appearing at different times.
                    alpha = (1f - dampedDragAnimation.pressProgress * 3f)
                        .fastCoerceIn(0f, 1f) * puckEnter.value * groupSelection.value *
                        // F2.3b: con l'inchiostro della barra quando gira. Questa scheda ridisegnata sta fuori dalla
                        // dissolvenza del contenuto: sul tablet restava nell'accento del lato vecchio per i sei
                        // fotogrammi in cui il resto e' trasparente, e passava all'altro di colpo.
                        inkFade()
                }
                .width(sizes.tabWidth)
                .fillMaxHeight()
                // Purely decorative: the tab underneath keeps the click and the
                // semantics, and this must never swallow either.
                .clearAndSetSemantics {},
        ) {
            currentTabs.value.getOrNull(puckIndex)?.let { tab ->
                // Must go through Tab, not just tab.icon(): Tab is a Column of
                // icon THEN title, so drawing the icon alone centres it on the
                // puck while the row centres it on the icon+title pair — which is
                // exactly how far off it looked. Same props as the row's selected
                // tab, so the two line up.
                val badge = tab.badge
                Tab(
                    // No tint override: the icon keeps the selected colour its
                    // caller gave it, which is the point of drawing it again.
                    // pm-f1/ge (E01): col suo segno, che la pillola a riposo coprirebbe.
                    icon = if (badge == null) {
                        { tab.icon() }
                    } else {
                        { FluidTabBadgeAnchor(badge) { tab.icon() } }
                    },
                    // LOCAL CHANGE (F1B, giro di correzione): l'etichetta e' testo, col suo inchiostro (4,5:1).
                    title = tab.title,
                    isInline = false,
                    isStandalone = false,
                    // No press zoom: only visible at rest, where the row's own lerp
                    // lands on 1f. Leaving it out also stops the overlay recomposing
                    // on every frame of a drag.
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(sizes.tabExpandedContentPadding),
                )
            }
        }
        }
        }
    }
}

/**
 * R7-C3 (review R7, W3 difetto 1) · La scheda toccata che aspetta di arrivare all'app, `FluidMotion.TabPuckLeadMillis`
 * dopo il tocco, mentre la bolla si posa: una sola. La scrivono e la leggono il tocco, la sua consegna e la presa della
 * bolla, tutti sul thread principale; il disegno mai, quindi non e' uno stato.
 */
private class PendingTabTap {
    /** La chiave della scheda in attesa, o null. */
    var key: Any? = null

    /** Il rinvio che la consegnera'. */
    var job: Job? = null

    /** Il tocco non vale piu': sostituito, superato da un trascinamento o da una scelta. */
    fun cancel() {
        job?.cancel()
        job = null
        key = null
    }

    /**
     * Il tocco su [key] prende il posto di quello in attesa. Se [key] e' la scheda che l'app mostra adesso ([selected])
     * non resta niente da consegnare; se no la scelta arriva dopo `FluidMotion.TabPuckLeadMillis`, purche' l'app sia
     * ancora sulla scheda di quando il dito l'ha toccata (una scelta arrivata da fuori nel frattempo vince), letta dalla
     * lista di [tabs] di quel momento.
     */
    fun schedule(scope: CoroutineScope, key: Any, selected: State<Any?>, tabs: State<List<FluidFloatingTabBarTab>>) {
        cancel()
        val from = selected.value
        if (key == from) return
        this.key = key
        job = scope.launch {
            delay(FluidMotion.TabPuckLeadMillis)
            this@PendingTabTap.key = null
            job = null
            if (selected.value != from) return@launch
            tabs.value.firstOrNull { it.key == key }?.onClick?.invoke()
        }
    }
}

/** La bolla conserva un solo materiale dalla pressione zero al rilascio. I glifi sono una seconda lettura trasparente. */
@Stable
private class LiquidPuck(
    val rest: GlassLiquidSurface,
    /** Il colore che cresce al posto della pillola mentre compare (vedi `puckEnter`): il suo velo. */
    val placeholder: Color,
) {
    /** L'ombra della pillola (la stessa a riposo e premuta), dentro il layer della crescita e fuori dal ritaglio. */
    val shadow: Modifier =
        if (rest.castsShadow) Modifier.glassFieldShadow(rest.shadowOutline, rest.shadow) else Modifier

    fun puckModifier(
        backdrop: Backdrop,
        layerBlock: GraphicsLayerScope.() -> Unit,
        frozen: () -> Boolean,
    ): Modifier {
        val surface = rest
        return Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = surface.clipShapeBlock,
            effects = surface.effects,
            highlight = null,
            shadow = null,
            innerShadow = null,
            layerBlock = layerBlock,
            onDrawBackdrop = GlassLiquidOnDrawBackdrop,
            // Con un `layerBlock` la cattura resta a risoluzione piena, come in ogni `glassSurface` `Liquid`.
            backdropScale = 1f,
            frozen = frozen,
            // Vetro su vetro: no, come la pillola di sempre. Il materiale della barra lo rifa' da sola.
            nestInContainer = false,
            onDrawLight = surface.onDrawLight,
            underlay = shadow,
        )
    }
}

/**
 * Le tre superfici di [LiquidPuck], ricordate finche' non cambia cio' che le definisce. Gli ingressi che si muovono
 * (la pressione, la pellicola) sono letti in disegno.
 *
 * @param barShortSideDp il lato corto della barra (la sua altezza): il velo della pillola e della riga e' quello che
 *   la barra ha a quella taglia, non quello che avrebbero da sole.
 * @param film la pellicola che l'app ha chiesto per la pillola (`FluidFloatingTabBarGlass.puckColor`), o
 *   `Color.Unspecified`: di serie la pillola non e' tinta d'accento, come in iOS (R6).
 * @param barFilm la pellicola della barra quando non e' il velo del profilo (il contrasto di sistema la fa densa e
 *   `Fixed`), o `Color.Unspecified`: la riga nascosta la prende com'e', la pillola a riposo con sopra la selezione
 *   (`glassPuckFilm`), cosi' sotto contrasto pillola e barra sono ancora lo stesso materiale.
 */
@Composable
private fun rememberLiquidPuck(
    tabShape: Shape,
    optics: GlassOptics,
    darkSide: Boolean,
    barShortSideDp: Float,
    pressed: () -> Float,
    film: Color,
    barFilm: Color = Color.Unspecified,
): LiquidPuck {
    val quality = LocalFluidGlassQuality.current
    val accessibility = rememberGlassMaterialAccessibility()
    // G1 (B-R4): il cursore dell'utente arriva anche alla pillola e alla riga nascosta, come alla barra.
    val preference = LocalFluidGlassPreference.current
    val screenDensity = LocalDensity.current.density
    val currentPressed by rememberUpdatedState(pressed)
    // LOCAL CHANGE (4.0, F2.3b): pillola e riga nascosta sono vetro annidato nella barra, e la barra gira: prendono il
    // lato da lei, in continuo, come i vetri annidati di `glassSurface` (`LocalGlassAdaptiveHost`). Senza una barra che
    // gira (il pannello dell'app, il vetro di prima) restano sul lato del tema, al pixel di prima.
    val host = LocalGlassAdaptiveHost.current
    val currentHost by rememberUpdatedState(host)
    val fromHost: (GlassAdaptiveMaterial, Boolean) -> GlassAdaptiveMaterial? = remember {
        { out, _ -> currentHost?.let { within -> out.unmeasured().also { it.darkness = within.hostSide } } }
    }
    // La pellicola cambia di rado (e' una scelta dell'app): quando cambia, le superfici si rifanno.
    return remember(tabShape, optics, darkSide, barShortSideDp, quality, screenDensity, film, barFilm, preference) {
        val profile = glassPuckProfile(barShortSideDp)
        val restFilm = if (film.isSpecified) film else glassPuckFilm(barFilm, darkSide)
        val surface = GlassLiquidSurface(
            role = GlassRole.Floating, optics = glassPuckOptics(optics), shape = tabShape,
            darkSide = darkSide, screenDensity = screenDensity, intensity = { 1f },
            opticalDepth = { glassPuckLensDepth(currentPressed()) }, pressed = { currentPressed() },
            quality = { quality?.level ?: 1f }, film = { restFilm }, tint = { Color.Unspecified },
            touch = { null }, profile = profile, adaptive = fromHost, preference = preference,
            accessibility = { accessibility.value },
        )
        LiquidPuck(surface, if (restFilm.isSpecified) restFilm else profile.veil(darkSide).color)
    }
}

/**
 * Il raggio di sfocatura che il pannello della barra ha adesso, in pixel dello scope.
 *
 * La riga nascosta e il puck a riposo lo chiedono qui invece di rifare il conto da soli. Vedi
 * [floatingBarBlurPx] per i due casi.
 */
private fun BackdropEffectScope.floatingPaneBlurPx(
    appSuppliesPane: Boolean,
    optics: GlassOptics,
    baseBlur: Dp,
    paneHeightPx: Float,
    quality: FluidGlassQuality?,
): Float = floatingBarBlurPx(
    appSuppliesPane = appSuppliesPane,
    optics = optics,
    blurRadiusPx = baseBlur.toPx(),
    paneHeightPx = paneHeightPx,
    quality = quality?.level ?: 1f,
    density = density,
    lensAvailable = isRuntimeShaderSupported(),
)

/**
 * Di quanto sfocano la riga nascosta e il puck a riposo, in pixel dello scope: la decisione, pura e
 * fuori dalla composizione perche' e' aritmetica da provare, non da guardare su un telefono.
 *
 * Devono sfocare *esattamente* quanto il pannello che coprono, e quanto sfoca il pannello lo sa
 * solo chi lo dipinge:
 *  - il pannello lo fa la barra (`glassSurface`, ruolo `Floating`): [blurRadiusPx] e' il raggio di
 *    base e qui si rifa' la sua stessa formula (`glassSizedOptics`), quindi moltiplicatore del
 *    ruolo, regola della taglia e qualita' di scorrimento arrivano gratis, e se il pannello cambia
 *    cambiano anche loro. Il pannello e' sempre a materiale pieno (intensita' 1);
 *  - il pannello lo passa l'app (`tabBarContentModifier`): la barra non vede come sfoca, e
 *    [blurRadiusPx] e' gia' il raggio con cui lo fa lui. Va usato tal quale: niente ruolo, niente
 *    taglia, niente qualita' (la riga nascosta non l'ha mai applicata, e il numero dell'app e' gia'
 *    quello che il suo pannello usa). Era cosi' fino alla 2.11.0.
 *
 * @param blurRadiusPx `FluidFloatingTabBarGlass.blurRadius` in pixel dello scope.
 * @param paneHeightPx altezza del pannello, per la regola della taglia; conta solo se lo fa la barra.
 */
internal fun floatingBarBlurPx(
    appSuppliesPane: Boolean,
    optics: GlassOptics,
    blurRadiusPx: Float,
    paneHeightPx: Float,
    quality: Float,
    density: Float,
    lensAvailable: Boolean,
): Float = if (appSuppliesPane) {
    blurRadiusPx
} else {
    glassSizedOptics(
        optics = optics,
        baseBlurPx = blurRadiusPx,
        amount = 1f,
        quality = quality,
        minDimPx = paneHeightPx,
        density = density,
        lensAvailable = lensAvailable,
    ).blurPx
}

/**
 * Lo stesso raggio in dp, senza regola della taglia e senza qualita', per scegliere a che frazione
 * della risoluzione registrare la riga nascosta (`glassResolutionScale`): una frazione stabile, che
 * non si ricalcola a ogni fotogramma. Il x[blurScale] del ruolo vale solo se il pannello e' della
 * barra; se e' dell'app il raggio e' gia' finale, e la risoluzione e' quella a cui registra il suo.
 */
internal fun floatingBarBlurDp(
    appSuppliesPane: Boolean,
    blurRadiusDp: Float,
    blurScale: Float,
): Float = if (appSuppliesPane) blurRadiusDp else blurRadiusDp * blurScale

@Composable
private fun Tab(
    icon: @Composable () -> Unit,
    title: @Composable () -> Unit,
    isInline: Boolean,
    modifier: Modifier = Modifier,
    isStandalone: Boolean = false,
    // Vendored addition: press-zoom scale for the icon+label, driven by the
    // drag puck's press progress (Kyant's LocalLiquidBottomTabScale trick).
    //
    // A lambda and not a Float, because the Float was read where it was passed — in composition —
    // and that made the press ramp recompose every tab in the bar on every frame. Read inside the
    // layer block it is a draw-phase read: the animation invalidates a draw and nothing else.
    // Null for a tab that never zooms, so only the selected one carries a layer.
    contentScale: (() -> Float)? = null,
    // R7-C3: dove la scritta e' posata, in px dal bordo alto del contenuto (dopo il padding della scheda), senza lo
    // zoom della pressione. Solo la riga visibile della pillola lo chiede (vedi [TabLabelBand]).
    onLabelTop: ((Float) -> Unit)? = null,
) {
    val showTitle = !isStandalone && !isInline
    Column(
        // A real gap between icon and title, centered as a group — rather than
        // nudging the icon down with a raw offset(), which shifts its drawn
        // position without growing the Column's measured height and gets it
        // clipped by the tab bar's own bounds.
        verticalArrangement = if (showTitle) {
            Arrangement.spacedBy((-2).dp, Alignment.CenterVertically)
        } else {
            Arrangement.Center
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(
                if (contentScale != null) {
                    Modifier.graphicsLayer {
                        val amount = contentScale()
                        scaleX = amount
                        scaleY = amount
                    }
                } else {
                    Modifier
                }
            )
    ) {
        FluidGlassNested { icon() }
        if (showTitle) {
            CompositionLocalProvider(
                LocalTextStyle provides FluidFloatingTabBarDefaults.labelStyle()
            ) {
                FloatingTabLabel(
                    if (onLabelTop == null) Modifier else Modifier.onPlaced { onLabelTop(it.positionInParent().y) }
                ) { FluidGlassNested { title() } }
            }
        }
    }
}

/**
 * A slot that a label cannot wrap in.
 *
 * Imposing a smaller text style stops the ordinary word from wrapping, and that is most of the
 * problem; it is not all of it, because "Impostazioni" in a five-tab bar on a 360 dp phone still
 * does not fit in the fifty-odd dp a tab gets, and one wrapped label anywhere in the row makes the
 * whole bar taller. Clipping it would be the cheap answer and it is the wrong one — the label is
 * how somebody who does not recognise the icon knows what the tab is.
 *
 * So the child is measured at unbounded width, which is the width it wants on one line, and then
 * scaled down to the width it has. Down to [MinLabelScale]; past that the word is simply too long
 * to be a tab label and it gets cut, which is the honest outcome and the rare one. The height that
 * comes out is always one line's, whatever the text, so nothing here can move the bar.
 *
 * FT-02a (Fluid Transit, R36) · Two things that only showed with large text, both fixed in [FloatingTabLabelPolicy]:
 *  - **the cut is at the end, not in the middle.** Past [MinLabelScale] the label used to be laid out at its full one-line
 *    width and centred under the tab's clip, so «Impostazioni» lost a letter on each side and read «mpostazio». Now it is
 *    measured again at the width that, scaled, fills the slot: a label written as the engine writes it (`maxLines = 1`,
 *    ellipsis) ends in «…», and any other keeps its beginning;
 *  - **the bar is as tall as the label it shows.** The bar sizes itself with `IntrinsicSize.Max`, and the intrinsic pass
 *    of the plain `Layout` measured the label with a placeholder width (32767 px), so every label came out at
 *    [MinLabelScale] there and at full size in the real pass: «Mappa» and «Oggi» at 200% were a quarter taller than the
 *    pill made room for, and their descenders were cut flat. The intrinsic height now uses the same scale as the measure.
 */
@Composable
internal fun FloatingTabLabel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier, measurePolicy = FloatingTabLabelPolicy)
}

/** The measure of [FloatingTabLabel]: one line, scaled down to [MinLabelScale], then cut at the end (FT-02a). */
internal object FloatingTabLabelPolicy : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        if (measurables.isEmpty()) return layout(0, 0) {}
        // The width the label wants on one line, asked before measuring: a measurable is measured once.
        val wanted = measurables.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
        val room = constraints.maxWidth
        val scale = labelScale(wanted = wanted, room = room)
        // FT-02a (review): the height the cell gives is the label's height *after* the scale (that is what the intrinsic
        // pass reported). The text is measured before it, so it gets that height divided by the scale: whole, never cut at
        // the bottom and then shrunk.
        val unscaled = floatingTabLabelUnscaledMaxHeight(constraints.maxHeight, scale)
        val fit = floatingTabLabelFitWidth(wanted = wanted, room = room)
        val childConstraints = if (fit == null) {
            Constraints(maxHeight = unscaled)
        } else {
            // One line's height, so a label that is not written with `maxLines = 1` cannot wrap and grow the bar.
            val line = measurables.maxOf { it.maxIntrinsicHeight(Constraints.Infinity) }
            Constraints(maxWidth = fit, maxHeight = minOf(line, unscaled))
        }
        val placeables = measurables.map { it.measure(childConstraints) }
        val width = minOf(room, (placeables.maxOf { it.width } * scale).fastRoundToInt())
        val height = (placeables.maxOf { it.height } * scale).fastRoundToInt()
        return layout(width, height) {
            placeables.forEach { placeable ->
                placeable.placeWithLayer(
                    x = (width - placeable.width) / 2,
                    y = (height - placeable.height) / 2,
                ) {
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }

    // FT-02a: the row of the bar asks these (`IntrinsicSize.Max`). Left to the default, the label was measured with a
    // placeholder width of 32767 px and always came out at [MinLabelScale]: the row was a quarter of a line too short.
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        labelIntrinsicHeight(measurables, width)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        labelIntrinsicHeight(measurables, width)

    private fun labelIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        if (measurables.isEmpty()) return 0
        val wanted = measurables.maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        val natural = measurables.maxOf { it.maxIntrinsicHeight(Constraints.Infinity) }
        return floatingTabLabelIntrinsicHeight(naturalHeight = natural, wanted = wanted, width = width)
    }
}

/**
 * FT-02a · The width a label is measured at again when it does not fit [room] even at [MinLabelScale]: the width that,
 * scaled by [MinLabelScale], fills [room] (the label then ends in an ellipsis instead of being cut on both sides). Null
 * when it fits as it is. Pure.
 */
internal fun floatingTabLabelFitWidth(wanted: Int, room: Int): Int? =
    if (room <= 0 || room >= Constraints.Infinity || wanted * MinLabelScale <= room) null
    else floor(room / MinLabelScale).toInt().coerceAtLeast(1)

/**
 * FT-02a (review) · The height a label may take **before** it is scaled by [scale], when the cell gives it [maxHeight]
 * after the scale: [maxHeight] / [scale], rounded up so a label whose scaled height was rounded down is not cut by a pixel.
 * Unbounded stays unbounded. Pure.
 */
internal fun floatingTabLabelUnscaledMaxHeight(maxHeight: Int, scale: Float): Int =
    if (maxHeight >= Constraints.Infinity || scale >= 1f || scale <= 0f) maxHeight
    else ceil(maxHeight / scale).toInt().coerceAtMost(Constraints.Infinity - 1)

/**
 * FT-02a · The intrinsic height of a label [naturalHeight] high that wants [wanted] px on one line, in a slot [width] px
 * wide: the same scale the measure takes ([labelScale]), so the bar that sizes itself on it holds the whole label. Pure.
 */
internal fun floatingTabLabelIntrinsicHeight(naturalHeight: Int, wanted: Int, width: Int): Int =
    (naturalHeight * labelScale(wanted = wanted, room = width)).fastRoundToInt()

/**
 * Two reasons to hold a capture, as one lambda the draw phase can ask.
 *
 * Remembered rather than built inline because a surface reads this during draw: a fresh lambda
 * every composition would be a new identity for the modifier to compare against, which is the
 * cheap way to make a thing that exists to avoid work start causing it.
 */
@Composable
private fun rememberFrozenOr(base: () -> Boolean, extra: State<Boolean>): () -> Boolean =
    remember(base, extra) { { base() || extra.value } }

/** How far a label may be shrunk to stay on one line before it is cut instead. */
internal const val MinLabelScale = 0.75f

/**
 * FT-02a (R36) · Fin dove la scritta delle schede segue il testo dell'accessibilità: una volta e mezza la sua misura
 * ([FluidMetrics.TabBarLabelSize], 11 → 16,5 dp). Oltre resta lì, come le scritte di `UITabBar`; il resto della pagina
 * cresce come vuole l'utente.
 */
internal const val FluidTabLabelMaxScale = 1.5f

/** FT-02a · L'interlinea minima della scritta, in taglie: i discendenti di «p» e «g» stanno sempre nella riga. */
internal const val FluidTabLabelMinLineRatio = 1.25f

/**
 * FT-02a · La taglia e l'interlinea della scritta delle schede, in dp, da quelle che chiede il testo dell'accessibilità
 * ([fontDp], [lineDp]): al più [FluidTabLabelMaxScale] volte quelle di serie, e l'interlinea mai sotto
 * [FluidTabLabelMinLineRatio] volte la taglia. A `fontScale` 1 (11 e 14 dp) le stesse. Pura.
 */
internal fun fluidTabLabelSizeDp(fontDp: Float, lineDp: Float): Pair<Float, Float> =
    minOf(fontDp, FluidMetrics.TabBarLabelSize.value * FluidTabLabelMaxScale).let { font ->
        font to maxOf(minOf(lineDp, FluidMetrics.TabBarLabelLineHeight.value * FluidTabLabelMaxScale), font * FluidTabLabelMinLineRatio)
    }

/** FT-02a · [FluidFloatingTabBarDefaults.labelStyle] con [fluidTabLabelSizeDp]: [base] com'è se non cambia niente. Pura. */
internal fun fluidTabLabelStyle(base: TextStyle, density: Density): TextStyle {
    if (!base.fontSize.isSp || !base.lineHeight.isSp) return base
    val fontDp = with(density) { base.fontSize.toDp().value }
    val lineDp = with(density) { base.lineHeight.toDp().value }
    val (font, line) = fluidTabLabelSizeDp(fontDp, lineDp)
    if (font == fontDp && line == lineDp) return base
    return with(density) { base.copy(fontSize = font.dp.toSp(), lineHeight = line.dp.toSp()) }
}

/**
 * FT-02a · La larghezza di una scheda aperta con la scritta grande [labelFontDp] (dp): [preferred] cresce con la scritta,
 * fino a [FluidTabLabelMaxScale] volte, così su uno schermo largo (il Tab S9 al 200%) «Impostazioni» ci sta intera.
 * Resta un tetto: [fittedTabWidth] la stringe dove la barra non ha posto. A `fontScale` 1, [preferred]. Pura.
 *
 * Il tetto è [tabWidth] (la scheda della barra, 88 dp di serie) per [FluidTabLabelMaxScale], 132 dp, anche quando
 * [preferred] parte più largo di lei (tre schede col tondo della ricerca, 105 dp): lì la scheda cresce fino al tetto e
 * non oltre, e non scende mai sotto [preferred].
 */
internal fun fluidTabSlotWidth(preferred: Dp, labelFontDp: Float, tabWidth: Dp = preferred): Dp =
    maxOf(
        preferred,
        minOf(
            preferred * (labelFontDp / FluidMetrics.TabBarLabelSize.value).coerceIn(1f, FluidTabLabelMaxScale),
            tabWidth * FluidTabLabelMaxScale,
        ),
    )

/**
 * Quanto inchiostro hanno le icone delle schede non scelte: tutto, dalla 4.0. Erano al 60%: R6 ha misurato 4,8:1 di
 * contrasto contro i 17:1 di Apple, dove le schede non scelte sono a inchiostro pieno e la scelta la dicono la pillola
 * e l'accento. Resta un nome perche', se S2 dice il contrario, si torna indietro qui.
 */
internal const val FluidTabUnselectedIconAlpha = 1f

/**
 * How much a one-line label has to shrink to fit the slot it was given.
 *
 * Out here rather than inside the layout because the interesting cases are arithmetic — a label
 * that fits, one that is a little over, one that is hopeless — and none of them need a device.
 */
internal fun labelScale(wanted: Int, room: Int): Float =
    if (room in 1..<wanted) (room.toFloat() / wanted).coerceAtLeast(MinLabelScale) else 1f

/**
 * Il colore del contenuto della barra: quello che l'app ha deciso, e `onSurface` solo se nessuno ha deciso.
 *
 * Icone ed etichette delle schede leggono `LocalContentColor`. Il valore di serie del CompositionLocal e'
 * [Color.Black]: ce l'ha chi non ha una `Surface` sopra la barra e non ha detto niente, e su vetro scuro e'
 * nero su grigio scuro. In quel caso soltanto si ripiega su `onSurface` del tema, che sul vetro scuro e' chiaro e
 * sul chiaro e' scuro (il vetro segue lo stesso lato, `GlassDefaults.isDarkSurface`).
 *
 * Qualunque altro valore e' una decisione e resta: il colore di una `Surface` (che e' `contentColorFor` del suo
 * sfondo), o quello che l'app fornisce in radice (`LocalContentColor provides Ink`). Sostituirlo con `onSurface`
 * cambierebbe l'aspetto di un'app che aggiorna a parametri invariati, e questo l'engine non lo fa.
 *
 * **Caso limite:** un'app che fornisce davvero il nero puro non si distingue da una che non ha detto niente, perche'
 * un CompositionLocal non dice se e' stato impostato. Quel nero viene letto come «non deciso» e diventa `onSurface`.
 * Sul tema chiaro `onSurface` e' quasi nero e la differenza e' minima; per tenere il nero a ogni costo si da' alla
 * barra un colore che non sia esattamente `Color.Black` (per esempio `Color(0xFF000001)`) o si passa dalla sua `Surface`.
 *
 * Un token e mai un colore a mano; fuori dalla composizione perche' il contrasto con la pellicola si verifica sulle
 * palette (`FluidFloatingTabBarInkTest`), non su un telefono.
 *
 * @param inherited il `LocalContentColor` che la barra trova sopra di se'.
 */
internal fun floatingBarContentColor(inherited: Color, scheme: ColorScheme): Color =
    if (inherited == Color.Black) scheme.onSurface else inherited

/** Il contrasto minimo fra l'icona tinta del puck e il fondo che ha dietro. */
internal const val PuckInkMinContrast = 3f

/**
 * L'inchiostro con cui il puck premuto stampa l'icona e l'etichetta della scheda scelta.
 *
 * Il puck guarda la riga nascosta, che porta le icone nel colore d'accento; l'accento sta bene a
 * riposo — dove l'icona vera, in colore di contenuto, e' disegnata sopra — ma premuto e' l'unica
 * cosa che resta, e deve leggersi su quello che c'e' sotto: la pagina sfocata con la pellicola del
 * pannello sopra. Pagina e accento sono spesso della stessa famiglia (un verde su un riquadro
 * verde), e un accento medio non fa 3:1 con nessun fondo di mezzo tono: o lo si porta oltre, o
 * l'icona sparisce.
 *
 * Si porta verso il nero sul chiaro e verso il bianco sullo scuro, del minimo che serve, cosi'
 * l'accento si riconosce ancora e non diventa il colore del testo. Il fondo di riferimento e' il
 * *peggiore*: la pellicola sopra una pagina nera sul chiaro (la piu' scura che un'icona scura puo'
 * trovare), sopra un grigio chiaro sullo scuro (un bianco pieno non lo regge nessuna icona chiara
 * sotto una pellicola scura: 2.4:1 al massimo). Su una pagina piu' chiara di quella di riferimento
 * l'inchiostro fa piu' contrasto del necessario, mai meno.
 *
 * Pura e fuori dalla composizione perche' e' aritmetica di colori da verificare su tutti gli
 * accenti della palette, non su un telefono.
 *
 * **Dalla F8.83 vale solo sopra il contrasto di sistema standard** (in [puckLabelInk]): a contrasto standard la scheda
 * scelta, a riposo e premuta, prende [puckRestInk], che legge l'accento sulla bolla e non contro la pagina peggiore.
 *
 * @param film la pellicola del pannello, con la sua trasparenza.
 * @param onDarkSide la barra e' su una superficie scura.
 */
internal fun legibleInk(
    accent: Color,
    film: Color,
    onDarkSide: Boolean,
    minContrast: Float = PuckInkMinContrast,
): Color = inkOver(accent, film.compositeOver(puckInkWorstPage(onDarkSide)), onDarkSide, minContrast)

/**
 * [accent] portato verso il nero sul chiaro e verso il bianco sullo scuro del minimo che serve per [minContrast] su
 * [background] (opaco); [accent] com'è se ci arriva già.
 */
private fun inkOver(accent: Color, background: Color, onDarkSide: Boolean, minContrast: Float): Color {
    if (inkContrast(accent, background) >= minContrast) return accent
    val toward = if (onDarkSide) Color.White else Color.Black
    // Il contrasto cresce monotono verso l'estremo: una ricerca binaria trova il minimo spostamento.
    var low = 0f
    var high = 1f
    repeat(14) {
        val mid = (low + high) / 2f
        if (inkContrast(androidx.compose.ui.graphics.lerp(accent, toward, mid), background) >= minContrast) {
            high = mid
        } else {
            low = mid
        }
    }
    return androidx.compose.ui.graphics.lerp(accent, toward, high)
}

/** La pagina peggiore per l'inchiostro di [legibleInk]: nera sul chiaro, grigio chiaro sullo scuro. */
internal fun puckInkWorstPage(onDarkSide: Boolean): Color = if (onDarkSide) Color(0xFFCCCCCC) else Color.Black

/**
 * F8.83: la pagina su cui si legge la scheda scelta a contrasto standard: il grigio dei riquadri di una pagina del lato,
 * `systemGray5` di Apple (#E5E5EA sul chiaro, #2C2C2E sullo scuro), un passo oltre le superfici del tema verso
 * l'inchiostro (le più scure delle chiare sono #EBEBF0, le più chiare delle scure #2C2C2F). Con #EBEBF0 la bolla vera
 * misurata al PC (#DBDCE1) dava 2,9:1 sul chiaro; con #E5E5EA 3,05:1.
 */
internal fun puckRestPage(onDarkSide: Boolean): Color = if (onDarkSide) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)

/**
 * F8.83 · L'inchiostro della scheda scelta a contrasto standard: **l'accento dell'app**, portato verso il nero o il bianco
 * solo quanto serve per [PuckInkMinContrast] sulla bolla (la pellicola [film] con sopra la selezione della pillola,
 * `glassPuckFilm`) posata su [puckRestPage].
 *
 * Fino alla F8.83 era [legibleInk], contro la pagina *peggiore* (nera sotto la barra chiara, grigio chiaro sotto quella
 * scura): un fondo di mezzo tono contro cui nessun accento fa 3:1. Sullo scuro l'accento finiva all'85–92% verso il
 * bianco (il Blu #0A84FF diventava #EDF5FF, un bianco appena azzurrato), sul chiaro l'Arancio e il Verde a metà strada
 * verso il nero (#572F00, #0B4319). Alessio sul Tab S9 (2/12): «la pillola non prendeva il colore dell'accento
 * dell'app». Qui il Blu e l'Indaco restano quelli sui due lati (il Blu sul chiaro si sposta di 5 livelli su 255,
 * #0077FA); l'Arancio e il Verde sul chiaro si scuriscono di un quinto (#B76900, #228E3E), come le tinte di sistema di
 * Apple sulle barre chiare. Sopra una pagina scura la barra gira
 * sul lato scuro, e l'inchiostro con lei: il fondo peggiore di un lato non si incontra.
 *
 * @param film la pellicola della barra a contrasto standard, con la sua trasparenza.
 */
internal fun puckRestInk(accent: Color, film: Color, onDarkSide: Boolean): Color {
    val bubble = glassPuckFilm(film, onDarkSide).takeIf { it.isSpecified } ?: film
    return inkOver(accent, bubble.compositeOver(puckRestPage(onDarkSide)), onDarkSide, PuckInkMinContrast)
}

/**
 * R7-C3 (review R7, W3 difetto 2) · L'inchiostro della **scritta** della scheda scelta a contrasto standard: lo stesso
 * accento di [puckRestInk], sulla stessa bolla, portato verso il nero o il bianco quanto serve per
 * [PuckLabelMinContrast] (4,5:1) invece dei 3:1 di un glifo, con il margine di [PuckRestLabelContrast]. Dalla F8.83
 * alla R7 la scritta prendeva l'inchiostro dell'icona: con il Verde, l'Arancio e il Blu in chiaro stava a 3,0:1
 * (misurata da W3 sulle catture di F8.83), con il Blu in scuro a 4,0:1. L'icona resta [puckRestInk]; Iris in chiaro,
 * l'Arancio e il Verde in scuro ci arrivano gia' e non cambiano. Con la pellicola di serie, sul chiaro il Verde diventa
 * circa `#186E2E`, l'Arancio `#8E5000`, il Blu `#005CC3`; sullo scuro il Blu `#3390FF` (bolla calcolata come in
 * [puckRestInk]).
 *
 * @param film la pellicola della barra a contrasto standard, con la sua trasparenza.
 */
internal fun puckRestLabelInk(accent: Color, film: Color, onDarkSide: Boolean): Color {
    val bubble = glassPuckFilm(film, onDarkSide).takeIf { it.isSpecified } ?: film
    return inkOver(accent, bubble.compositeOver(puckRestPage(onDarkSide)), onDarkSide, PuckRestLabelContrast)
}

/**
 * R7-C3 · Il contrasto a cui [puckRestLabelInk] porta la scritta sulla bolla **calcolata**: i 4,5:1 del testo
 * ([PuckLabelMinContrast]) e un decimo di margine. La bolla calcolata (la pellicola con la selezione sopra il grigio di
 * una pagina del lato) e la bolla vera, col velo e la pagina sfocata, non coincidono al livello: sullo scuro, col Blu, al
 * PC la calcolata era `#28282B` e la vera `#29292D`, e la scritta portata a 4,50:1 sulla prima ne faceva 4,45 sulla
 * seconda. Col decimo la scritta resta sopra 4,5:1 sulla bolla vera (4,55 in quel caso). La barra laterale non ne ha
 * bisogno: dalla F8.104 il suo fondo e' la riga peggiore che il vetro permette ([sidebarRowSelectedInk]).
 */
internal const val PuckRestLabelContrast = 4.6f

/**
 * R7-C3 · [accent] portato a [PuckLabelMinContrast] (4,5:1, testo) su [background] (opaco), del minimo che serve: la
 * regola dell'etichetta della pillola, anche per un inchiostro che non e' l'accento: dalla F8.104 il nome della riga
 * scelta delle barre laterali, l'inchiostro del tema portato a 4,5:1 sulla riga peggiore ([sidebarRowSelectedInk]).
 */
internal fun accentTextInk(accent: Color, background: Color, onDarkSide: Boolean): Color =
    inkOver(accent, background, onDarkSide, PuckLabelMinContrast)

/**
 * R7-C3 · L'inchiostro dell'**icona** della scheda scelta: a contrasto standard [puckRestInk] (l'accento a 3:1 sulla
 * bolla, come dalla F8.83); sopra lo standard quello dell'etichetta ([puckLabelInk]), come prima della R7.
 */
internal fun puckGlyphInk(
    accent: Color,
    barFilm: Color,
    standardFilm: Color,
    onDarkSide: Boolean,
): Color =
    if (!barFilm.isSpecified) puckRestInk(accent, standardFilm, onDarkSide)
    else puckLabelInk(accent, barFilm, standardFilm, onDarkSide)

/**
 * R7-C3 · Il filtro che tinge la scheda scelta con **due** inchiostri senza un secondo strato: i pixel segnati in nero
 * ([markPuckInkBands], l'icona) prendono [glyph], quelli segnati in bianco (la scritta) prendono [label], e l'alfa resta
 * quella dei pixel. Lavora sui colori non premoltiplicati, quindi anche i bordi sfumati di una lettera sono esattamente
 * [label]. Con due inchiostri uguali e' la tinta di sempre (`ColorFilter.tint`).
 */
internal fun puckInkSelector(glyph: Color, label: Color): ColorFilter {
    val g = glyph.convert(ColorSpaces.Srgb)
    val l = label.convert(ColorSpaces.Srgb)
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                l.red - g.red, 0f, 0f, 0f, g.red * 255f,
                l.green - g.green, 0f, 0f, 0f, g.green * 255f,
                l.blue - g.blue, 0f, 0f, 0f, g.blue * 255f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    )
}

/**
 * R7-C3 · Segna i pixel gia' disegnati (le icone e le scritte della riga, in un livello isolato: lo strato dell'effetto
 * della lente, o quello della riga nascosta) per [puckInkSelector]: tutti neri, poi bianchi da [labelTop] in giu' (la
 * fascia delle scritte, in px dal bordo alto della scheda). `SrcIn` cambia solo il colore, l'alfa resta. Senza la misura
 * ([labelTop] NaN) tutto e' icona: un inchiostro solo, come fino alla R7.
 */
internal fun DrawScope.markPuckInkBands(labelTop: Float) {
    val left = -size.width
    val wide = size.width * 3f
    drawRect(Color.Black, topLeft = Offset(left, -size.height), size = Size(wide, size.height * 3f), blendMode = BlendMode.SrcIn)
    if (!labelTop.isNaN()) {
        drawRect(Color.White, topLeft = Offset(left, labelTop), size = Size(wide, size.height * 3f), blendMode = BlendMode.SrcIn)
    }
}

/**
 * R7-C3 · Dove comincia la scritta delle schede, in px dal bordo alto della scheda: la piu' alta fra le schede della riga
 * (cosi' ogni scritta sta tutta nella sua fascia). La scrive il posizionamento delle scritte della riga visibile e la
 * legge il disegno: uno stato.
 */
@Stable
private class TabLabelBand(count: Int) {
    private val tops = FloatArray(count) { Float.NaN }
    val top = mutableFloatStateOf(Float.NaN)

    fun place(index: Int, y: Float) {
        if (index !in tops.indices || y.isNaN()) return
        tops[index] = y
        var highest = Float.NaN
        for (t in tops) if (!t.isNaN() && (highest.isNaN() || t < highest)) highest = t
        if (!highest.isNaN() && highest != top.floatValue) top.floatValue = highest
    }
}

/**
 * LOCAL CHANGE (F1B, giro di correzione): il contrasto minimo dell'**etichetta** della scheda scelta col materiale
 * nuovo. E' testo (11 sp), non un glifo: 4,5:1, non i 3:1 di [PuckInkMinContrast].
 */
internal const val PuckLabelMinContrast = 4.5f

/**
 * R7-C3 · Dove passa il confine fra l'icona e la scritta della scheda scelta, sotto il bordo alto della scritta. La
 * scritta sale di 2 dp sull'icona (`spacedBy(-2.dp)` in [Tab]): un'icona del set disegnata a 2 unita' dal bordo della
 * sua griglia da 24 finisce 0,33 dp sopra la scritta (una a 1 unita' 0,83 dp sotto), e le lettere piu' alte di una
 * scritta da 11 sp cominciano 2,7 dp sotto. A 1,5 dp il confine regge anche lo zoom della pressione (fino a 1,12).
 */
internal val PuckInkSplitBelowLabelTop = 1.5.dp

/**
 * LOCAL CHANGE (F1B, giro di correzione): la pellicola [film] com'era **prima** del contrasto di sistema [contrast]
 * (`GlassTint.forContrast` porta l'alfa `a` a `a + (1 - a) * v`; qui il conto inverso). A contrasto standard e' [film].
 */
internal fun filmBeforeContrast(film: Color, contrast: Float): Color {
    val v = FluidSystemContrast.veil(contrast)
    if (!film.isSpecified || v <= 0f || v >= 1f) return film
    return film.copy(alpha = ((film.alpha - v) / (1f - v)).coerceIn(0f, 1f))
}

/**
 * LOCAL CHANGE (F1B, giro di correzione): l'inchiostro dell'etichetta della scheda scelta col materiale nuovo.
 *
 * Fino al giro di correzione l'etichetta prendeva l'inchiostro del glifo ([legibleInk], 3:1 contro la pellicola sopra
 * la pagina peggiore). A contrasto di sistema alto la pellicola della barra si fa densa, quel fondo si schiarisce, e
 * l'accento passava il 3:1 **senza scurirsi**: sul tablet l'etichetta scendeva da 10,9:1 a 3,5:1 (S2; 2,9:1 misurando il
 * fondo locale). Qui:
 *  - a contrasto standard ([barFilm] non specificata: la barra ha il velo del profilo) e' l'accento dell'app letto sulla
 *    bolla: dalla F8.83 alla R7 lo stesso inchiostro del glifo ([puckRestInk], 3:1), dalla R7-C3 [puckRestLabelInk],
 *    lo stesso accento portato a 4,5:1, perche' la scritta e' testo anche a contrasto standard;
 *  - sopra lo standard il fondo e' quello che c'e' davvero sotto l'etichetta, la pellicola della barra con la selezione
 *    della pillola (`glassPuckFilm`) sopra la pagina peggiore; fra l'inchiostro del glifo **a contrasto standard**,
 *    quello del glifo adesso e quello che su quel fondo fa 4,5:1, si prende quello che contrasta di piu'. Quindi
 *    almeno 4,5:1 dove si puo', e mai meno di cio' che l'inchiostro di prima farebbe sullo stesso fondo: chi chiede piu'
 *    contrasto non ne riceve meno.
 *
 * @param standardFilm la pellicola della barra a contrasto standard ([filmBeforeContrast]).
 */
internal fun puckLabelInk(
    accent: Color,
    barFilm: Color,
    standardFilm: Color,
    onDarkSide: Boolean,
): Color {
    if (!barFilm.isSpecified) return puckRestLabelInk(accent, standardFilm, onDarkSide)
    val glyphStandard = legibleInk(accent, standardFilm, onDarkSide)
    val under = glassPuckFilm(barFilm, onDarkSide)
    val reference = under.compositeOver(puckInkWorstPage(onDarkSide))
    val candidates = listOf(
        glyphStandard,
        legibleInk(accent, barFilm, onDarkSide),
        legibleInk(accent, under, onDarkSide, PuckLabelMinContrast),
    )
    return candidates.maxBy { inkContrast(it, reference) }
}

internal fun inkContrast(foreground: Color, background: Color): Float {
    val high = maxOf(foreground.luminance(), background.luminance())
    val low = minOf(foreground.luminance(), background.luminance())
    return (high + 0.05f) / (low + 0.05f)
}

/**
 * The width one expanded tab actually gets.
 *
 * [preferred] is a ceiling and never a promise: the bar gets the width the screen has, and what is
 * left after the standalone circle and the pill's own padding is what the tabs divide between
 * them. Returning [preferred] unchanged when there is nothing measured yet is deliberate — the
 * first frame has no measurement, and the weighted child in the row is what holds it together
 * until one arrives.
 */
internal fun fittedTabWidth(
    barWidth: Dp,
    standaloneWidth: Dp,
    gap: Dp,
    inset: Dp,
    tabsCount: Int,
    preferred: Dp,
): Dp {
    if (tabsCount <= 0 || barWidth <= 0.dp) return preferred
    val room = (barWidth - standaloneWidth - gap - inset) / tabsCount
    return if (room < preferred) room.coerceAtLeast(0.dp) else preferred
}

/**
 * A custom modifier that provides smooth enter/exit animations without clipping shadows or other content.
 * This is an alternative to animateEnterExit that uses renderInSharedTransitionScopeOverlay to prevent clipping.
 */
@Composable
private fun Modifier.animateEnterExitAccessory(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope
): Modifier = with(sharedTransitionScope) {
    with(animatedVisibilityScope) {
        val animatedAlpha by transition.animateFloat(transitionSpec = { FluidMotion.flick() }) { targetState ->
            when (targetState) {
                EnterExitState.Visible -> 1f
                else -> 0f
            }
        }

        this@animateEnterExitAccessory
            .renderInSharedTransitionScopeOverlay()
            .graphicsLayer(
                compositingStrategy = CompositingStrategy.ModulateAlpha,
                alpha = animatedAlpha
            )
    }
}

/**
 * A custom modifier that provides smooth enter/exit animations with fade and blur effects.
 */
@Composable
private fun Modifier.animateEnterExitTab(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope
): Modifier = with(sharedTransitionScope) {
    with(animatedVisibilityScope) {
        val animatedAlpha by transition.animateFloat(
            transitionSpec = { FluidMotion.tabEnterAlpha(entering = targetState == EnterExitState.Visible) }
        ) { targetState ->
            when (targetState) {
                EnterExitState.Visible -> 1f
                else -> 0f
            }
        }

        val blurRadius = with(LocalDensity.current) { 50.dp.toPx() }
        val animatedBlur by transition.animateFloat(
            transitionSpec = {
                FluidMotion.tabEnterBlur(entering = targetState == EnterExitState.Visible, blurPx = blurRadius)
            }
        ) { targetState ->
            when (targetState) {
                EnterExitState.Visible -> 0f
                else -> blurRadius
            }
        }

        graphicsLayer {
            alpha = animatedAlpha
            renderEffect = BlurEffect(
                radiusX = animatedBlur,
                radiusY = animatedBlur
            )
        }
    }
}

internal class FluidFloatingTabBarScopeImpl : FluidFloatingTabBarScope {
    private val declared = mutableListOf<FluidFloatingTabBarTab>()
    private var action: FluidFloatingTabBarTab? = null
    private var prominent: FluidFloatingTabBarTab? = null
    private var search: FluidFloatingTabBarTab? = null
    val standaloneTab: FluidFloatingTabBarTab? get() = prominent ?: search ?: action
    val searchKey: Any? get() = search?.key
    val tabs: List<FluidFloatingTabBarTab> get() = declared.filter { it !== standaloneTab }
    var previousKey: Any? = null

    fun destination(key: Any?): FluidFloatingTabBarTab? = declared.firstOrNull { it.key == key && it !== action }

    fun getInlineTab(selectedTabKey: Any?, searching: Boolean = false): FluidFloatingTabBarTab? =
        tabs.firstOrNull { it.key == selectedTabKey && (!searching || it.role != FluidTabRole.Search) }
            ?: tabs.firstOrNull { it.key == previousKey }
            ?: tabs.firstOrNull { it.key == selectedTabKey }
            ?: if (standaloneTab?.let { it.role != FluidTabRole.Standard && selectedTabKey == it.key } == true)
                tabs.firstOrNull { it.role != FluidTabRole.Search } else null

    override fun tab(
        key: Any,
        title: @Composable () -> Unit,
        icon: @Composable () -> Unit,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)?
    ) {
        tab(key = key, title = title, icon = icon, onClick = onClick, badge = null, indication = indication)
    }

    override fun tab(
        key: Any,
        title: @Composable () -> Unit,
        icon: @Composable () -> Unit,
        badge: FluidTabBadge?,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)?
    ) {
        declared.add(
            FluidFloatingTabBarTab(
                key = key,
                title = title,
                icon = icon,
                onClick = onClick,
                indication = indication,
                badge = badge
            )
        )
    }
    
    override fun standaloneTab(
        key: Any,
        icon: @Composable () -> Unit,
        onClick: () -> Unit,
        indication: (@Composable () -> Indication)?,
        title: @Composable () -> Unit
    ) {
        action?.let { declared.remove(it) }
        action = FluidFloatingTabBarTab(key, title, icon, onClick, indication).also(declared::add)
    }

    override fun standaloneTab(
        key: Any, icon: @Composable () -> Unit, anchor: FluidStandaloneAnchor, onClick: () -> Unit,
        indication: (@Composable () -> Indication)?, title: @Composable () -> Unit,
    ) {
        action?.let { declared.remove(it) }
        action = FluidFloatingTabBarTab(key, title, icon, onClick, indication, anchor = anchor).also(declared::add)
    }

    /** Il tasto azione e' fermo al bordo finale (F8.39): solo senza ruolo, la ricerca e la prominente hanno il loro posto. */
    val pinnedStandalone: Boolean
        get() = standaloneTab?.let { it.role == FluidTabRole.Standard && it.anchor == FluidStandaloneAnchor.PinnedEnd } == true

    override fun standaloneTab(
        key: Any, icon: @Composable () -> Unit, role: FluidTabRole, onClick: () -> Unit,
        indication: (@Composable () -> Indication)?, title: @Composable () -> Unit,
    ) {
        if (role == FluidTabRole.Standard) {
            standaloneTab(key, icon, onClick, indication, title)
            return
        }
        val tab = FluidFloatingTabBarTab(key, title, icon, onClick, indication, role = role)
        if (role == FluidTabRole.Prominent) {
            require(prominent == null) { "Una sola scheda Prominent per barra" }
            prominent = tab
        } else {
            require(search == null) { "Una sola scheda Search per barra" }
            search = tab
        }
        declared.add(tab)
    }
}

internal data class FluidFloatingTabBarTab(
    val key: Any,
    val title: @Composable () -> Unit,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit,
    val indication: (@Composable () -> Indication)?,
    // pm-f1/ge (E01): disegnato solo dalla riga aperta (ExpandedTabs), mai dalla scheda in linea.
    val badge: FluidTabBadge? = null,
    val role: FluidTabRole = FluidTabRole.Standard,
    // F8.39 (M-04): il posto del tasto azione; letto solo per il tasto senza ruolo.
    val anchor: FluidStandaloneAnchor = FluidStandaloneAnchor.FollowsBar,
)

/**
 * Represents the colors used in [FluidFloatingTabBar].
 */
@Immutable
data class FluidFloatingTabBarColors(
    val backgroundColor: Color,
    val accessoryBackgroundColor: Color,
)

/**
 * Represents the shapes used in [FluidFloatingTabBar].
 */
@Immutable
data class FluidFloatingTabBarShapes(
    val tabBarShape: Shape,
    val tabShape: Shape,
    val standaloneTabShape: Shape,
    val accessoryShape: Shape,
)

/**
 * Represents the elevations used in [FluidFloatingTabBar].
 */
@Immutable
data class FluidFloatingTabBarElevations(
    val inlineElevation: Dp,
    val expandedElevation: Dp,
)

/**
 * Represents the sizes and spacing used in [FluidFloatingTabBar].
 */
@Immutable
data class FluidFloatingTabBarSizes(
    val tabBarContentPadding: PaddingValues,
    val tabInlineContentPadding: PaddingValues,
    val tabExpandedContentPadding: PaddingValues,
    val componentSpacing: Dp,
    val tabSpacing: Dp,
    // Vendored addition: fixed width of one expanded tab slot. The drag-puck
    // indicator needs a known per-tab width to map drag offset to tab index,
    // so expanded tabs are equal-width instead of sized to their content.
    val tabWidth: Dp = FluidFloatingTabBarDefaults.TabWidth,
    /** How tall the open bar stands. A floor, so large text can still grow it. */
    val barHeight: Dp = FluidFloatingTabBarDefaults.OpenHeight,
    /** The same, folded — where there is an icon and no label. */
    val inlineHeight: Dp = FluidFloatingTabBarDefaults.FoldedHeight,
    /** And folded with nothing beside it, where the pill is the only navigation on screen. */
    val inlineSoloHeight: Dp = FluidFloatingTabBarDefaults.FoldedSoloHeight,
)

/**
 * Contains the default values used by [FluidFloatingTabBar].
 */
object FluidFloatingTabBarDefaults {
    /**
     * Width of one expanded tab slot at full size. Callers that have to fit the
     * pill plus the standalone tab into a narrow screen shrink below this — see
     * [com.convx.music.ui.component.AppFloatingNavBar] — so it is the ceiling,
     * not a guarantee.
     */
    val TabWidth: Dp = 88.dp

    /**
     * How tall the bar stands when it is open.
     *
     * A number the bar now actually keeps. It used to be advisory — nothing enforced it, the bar
     * took whatever its content asked for, and with labels at body size wrapping onto two lines
     * that came to about ninety dp against a constant that said sixty-four. So every screen using
     * [ContentInset] left a third less room than the bar occupied, and the bar itself read as a
     * slab rather than a pill.
     *
     * Sixty was what the content came to: four of the bar's own padding, six of the tab's, a
     * twenty-four dp icon, and one line of [labelStyle] under it.
     *
     * Sessantadue dalla 4.0 ([FluidMetrics.TabBarHeight]): i 62,6 pt della tab bar di iOS 27 (R6). Il contenuto
     * fa 60 (4 + 6 + icona da 28 + un'etichetta da 11 sp su 14 di interlinea - 2 di accostamento + 6 + 4), il
     * pavimento lo porta a 62, e col testo ingrandito cresce come prima. Chi riserva lo spazio con [ContentInset]
     * segue da solo; chi ha scritto 76 dp a mano resta corto di 2.
     */
    val OpenHeight: Dp = FluidMetrics.TabBarHeight

    /** How tall it stands once a scroll has folded it back to its inline shape. */
    val FoldedHeight: Dp = 52.dp

    /**
     * The same, when the folded pill has nothing beside it.
     *
     * Bigger than the open bar's tab, not smaller. Folded with no accessory and no search circle,
     * this one capsule is the entire navigation: it has to be found and hit without looking, and
     * at 52 it read as what was left over rather than as the way back. With something beside it —
     * a now-playing band, the search circle — it goes back to matching that row instead.
     */
    val FoldedSoloHeight: Dp = 64.dp

    /** The gap between the bar and the accessory band above it. */
    val Spacing: Dp = 8.dp

    /** Above the system's gesture handle, not against it. */
    val BottomMargin: Dp = 16.dp

    /** The bar's side margin, which is a screen's gutter and not the bar's own. */
    val HorizontalMargin: Dp = 14.dp

    /** Vertical space a screen must leave free so its content clears the bar at its tallest. */
    val ContentInset: Dp = OpenHeight + BottomMargin

    /** The same, for a bar carrying an accessory band — a now-playing pill, say. */
    fun contentInsetWithAccessory(accessoryHeight: Dp): Dp =
        ContentInset + accessoryHeight + Spacing

    /**
     * Creates a [FluidFloatingTabBarColors] that represents the default colors used in a [FluidFloatingTabBar].
     *
     * @param backgroundColor the color used for the tab bar background
     * @param accessoryBackgroundColor the color used for the accessory background
     */
    @Composable
    fun colors(
        backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
        accessoryBackgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ): FluidFloatingTabBarColors = FluidFloatingTabBarColors(
        backgroundColor = backgroundColor,
        accessoryBackgroundColor = accessoryBackgroundColor,
    )

    /**
     * Creates a [FluidFloatingTabBarShapes] that represents the default shapes used in a [FluidFloatingTabBar].
     *
     * @param tabBarShape the shape used to clip the tab bar
     * @param tabShape the shape used to clip individual tabs. Can be useful for example to control the click ripple effect shape
     * @param standaloneTabShape the shape used to clip the standalone tab
     * @param accessoryShape the shape used to clip the accessory container
     */
    @Composable
    fun shapes(
        // FluidCapsuleShape instead of RoundedCornerShape/
        // CircleShape: same capsule/circle silhouette, but Kyant0/Capsule's
        // continuous (superellipse) corners instead of Android's circular-arc
        // ones — smoother, and lerp-able for the puck's drag-to-search morph.
        tabBarShape: Shape = FluidCapsuleShape,
        tabShape: Shape = FluidCapsuleShape,
        standaloneTabShape: Shape = FluidCapsuleShape,
        accessoryShape: Shape = FluidCapsuleShape,
    ): FluidFloatingTabBarShapes = FluidFloatingTabBarShapes(
        tabBarShape = tabBarShape,
        tabShape = tabShape,
        standaloneTabShape = standaloneTabShape,
        accessoryShape = accessoryShape,
    )

    /**
     * Creates a [FluidFloatingTabBarSizes] that represents the default sizes used in a [FluidFloatingTabBar].
     *
     * @param tabBarContentPadding the padding applied to the tab bar content. This also applies to the standalone tab content.
     * @param tabInlineContentPadding the padding applied to tabs in inline state
     * @param tabExpandedContentPadding the padding applied to tabs in expanded state
     * @param componentSpacing the spacing between components
     * @param tabSpacing the spacing between tabs in expanded state
     */
    @Composable
    fun sizes(
        tabBarContentPadding: PaddingValues = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
        tabInlineContentPadding: PaddingValues = PaddingValues(10.dp),
        // horizontal was 20dp (the source lib's default for content-hugging
        // tabs); with fixed-width tabWidth cells that ate too much of the
        // budget and clipped labels like "Settings" — tightened to fit text.
        tabExpandedContentPadding: PaddingValues = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
        componentSpacing: Dp = 8.dp,
        tabSpacing: Dp = 0.dp,
        tabWidth: Dp = TabWidth,
        barHeight: Dp = OpenHeight,
        inlineHeight: Dp = FoldedHeight,
        inlineSoloHeight: Dp = FoldedSoloHeight,
    ): FluidFloatingTabBarSizes = FluidFloatingTabBarSizes(
        tabBarContentPadding = tabBarContentPadding,
        tabInlineContentPadding = tabInlineContentPadding,
        tabExpandedContentPadding = tabExpandedContentPadding,
        componentSpacing = componentSpacing,
        tabSpacing = tabSpacing,
        tabWidth = tabWidth,
        barHeight = barHeight,
        inlineHeight = inlineHeight,
        inlineSoloHeight = inlineSoloHeight,
    )

    /**
     * What a tab's label is written in.
     *
     * The bar imposes this rather than inheriting whatever text style is in scope, and that is the
     * whole fix for the bar that was too tall. A caller writes `title = { Text(item.label) }` —
     * the obvious thing to write — and `Text` with no style takes `bodyLarge`: sixteen points, a
     * twenty-four point line. Five of those across a phone and "Bacheca" wraps, the wrap doubles
     * the label's height, and the bar grows thirty dp to hold a word that had simply been set too
     * big. A navigation label is a label; thirteen points is what one was.
     *
     * Undici dalla 4.0 ([FluidMetrics.TabBarLabelSize], Medium come prima): Apple ne usa 10 (R6), e con
     * l'etichetta piu' piccola e l'icona a 28 dp e' l'icona a dire quale scheda e', non la parola.
     *
     * Only the size and the weight are imposed. A caller that sets a colour on its own `Text`
     * still wins, because the colour is the one thing a tab bar's owner legitimately varies.
     *
     * FT-02a (R36) · Con il testo dell'accessibilità la scritta cresce fino a [FluidTabLabelMaxScale] volte (16,5 dp su
     * 21 di interlinea) e lì si ferma, come le scritte della tab bar di iOS, che non seguono il testo grande oltre la loro
     * misura: al 200% «Impostazioni» non ci stava in nessuna scheda e la barra cresceva per una parola tagliata. A
     * `fontScale` 1 è quella di sempre.
     */
    @Composable
    fun labelStyle(): TextStyle {
        val base = MaterialTheme.typography.labelMedium.copy(
            fontSize = FluidMetrics.TabBarLabelSize,
            lineHeight = FluidMetrics.TabBarLabelLineHeight,
            textAlign = TextAlign.Center,
        )
        val density = LocalDensity.current
        return remember(base, density) { fluidTabLabelStyle(base, density) }
    }

    /**
     * Creates a [FluidFloatingTabBarElevations] that represents the default elevations used in a [FluidFloatingTabBar].
     *
     * @param inlineElevation the elevation used for tabs in inline state
     * @param expandedElevation the elevation used for tabs in expanded state
     */
    @Composable
    fun elevations(
        inlineElevation: Dp = 6.dp,
        expandedElevation: Dp = 12.dp,
    ): FluidFloatingTabBarElevations = FluidFloatingTabBarElevations(
        inlineElevation = inlineElevation,
        expandedElevation = expandedElevation,
    )
}
