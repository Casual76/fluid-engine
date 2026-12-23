/*
 * Gruppi di tasti in un unico corpo di vetro condiviso (F8.137 · Ondata A · P2).
 *
 * Implementazione originale in Kotlin / Jetpack Compose per Fluid Engine (GPL-3.0).
 * Principi di composizione studiati (senza alcuna copia di codice): corpo unico con angoli concentrici
 * (`itemHeight / 2 + bodyPadding`), separatori a mezza altezza, gruppi annidati senza vetro-su-vetro
 * e `reveal` fluido icona→parola (cfr. LICENSES/LiquidGlassWeb-F8137.md).
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Direzione di un [FluidGlassButtonGroup] o di un contenitore [FluidGlassButtonGroups]. */
enum class FluidGlassButtonGroupOrientation {
  /** Pillola orizzontale con voci affiancate e separatori verticali a mezza altezza. */
  Horizontal,

  /** Pila verticale con angoli esterni concentrici rispetto alle pillole interne e separatori orizzontali. */
  Vertical,
}

/**
 * Misure, raggi concentrici e regole geometriche di [FluidGlassButtonGroup].
 *
 * Tutte le funzioni geometriche sono pure e verificabili su JVM:
 * - in [FluidGlassButtonGroupOrientation.Horizontal] il corpo è una pillola ([FluidCapsuleShape]);
 * - in [FluidGlassButtonGroupOrientation.Vertical] gli angoli esterni sono concentrici rispetto alle
 *   voci interne: `r_esterno = itemHeight / 2 + bodyPadding`, resi con [ContinuousCornerShape].
 */
object FluidGlassButtonGroupDefaults {

  /** Respiro interno fra il bordo del corpo di vetro e le pillole delle voci. */
  val BodyPadding: Dp = 4.dp

  /** Spazio stretto fra due voci consecutive dentro lo stesso corpo di vetro. */
  val ItemSpacing: Dp = 2.dp

  /** Gap ordinato fra corpi di vetro separati dentro [FluidGlassButtonGroups] (metrica dell'engine). */
  val NestedGap: Dp = FluidMetrics.GlassSpacing

  /** Spessore sottile del separatore interno ([FluidGlassButtonGroupSeparator]). */
  val SeparatorThickness: Dp = 1.dp

  /** Frazione dell'altezza della voce occupata da un separatore verticale (mezza altezza). */
  const val SeparatorHeightFraction: Float = 0.50f

  /** Aria laterale attorno a un separatore verticale in un gruppo orizzontale. */
  val SeparatorMargin: Dp = 2.dp

  /** Rientro laterale di un separatore orizzontale in un gruppo verticale. */
  val VerticalSeparatorInset: Dp = 12.dp

  /** Respiro fra icona e parola quando una voce espande `reveal`. */
  val RevealIconGap: Dp = 6.dp

  /** Altezza della singola voce per ciascuna taglia ([FluidGlassSize]). */
  fun itemHeight(size: FluidGlassSize): Dp = when (size) {
    FluidGlassSize.Compact -> 40.dp
    FluidGlassSize.Regular -> 44.dp
    FluidGlassSize.Large -> 52.dp
  }

  /** Larghezza minima di una voce icona in orizzontale: assicura bersaglio comodo senza sgranare i gruppi compatti. */
  fun itemMinWidth(size: FluidGlassSize): Dp = when (size) {
    FluidGlassSize.Compact -> 44.dp
    FluidGlassSize.Regular -> 48.dp
    FluidGlassSize.Large -> 52.dp
  }

  /** Margine orizzontale di una voce con testo o `reveal` aperto. */
  fun itemTextHorizontalPadding(size: FluidGlassSize): Dp = when (size) {
    FluidGlassSize.Compact -> 12.dp
    FluidGlassSize.Regular -> 14.dp
    FluidGlassSize.Large -> 18.dp
  }

  /** Taglia dell'icona dentro una voce del gruppo. */
  fun iconSize(size: FluidGlassSize): Dp = when (size) {
    FluidGlassSize.Compact -> 20.dp
    FluidGlassSize.Regular -> 22.dp
    FluidGlassSize.Large -> 26.dp
  }

  /**
   * Raggio esterno concentrico per una pila verticale: la pillola interna ha raggio `itemHeight / 2`,
   * quindi il corpo esterno attorno a [bodyPadding] ha raggio esatto `itemHeight / 2 + bodyPadding`.
   */
  fun concentricCornerRadius(itemHeight: Dp, bodyPadding: Dp = BodyPadding): Dp =
    itemHeight / 2 + bodyPadding

  /** Forma del corpo di vetro condiviso: pillola in orizzontale, [ContinuousCornerShape] concentrica in verticale. */
  fun containerShape(
    orientation: FluidGlassButtonGroupOrientation,
    size: FluidGlassSize,
    bodyPadding: Dp = BodyPadding,
  ): Shape = when (orientation) {
    FluidGlassButtonGroupOrientation.Horizontal -> FluidCapsuleShape
    FluidGlassButtonGroupOrientation.Vertical ->
      ContinuousCornerShape(concentricCornerRadius(itemHeight(size), bodyPadding))
  }

  /** Lunghezza di un separatore verticale a mezza altezza per la taglia [size]. */
  fun separatorLength(size: FluidGlassSize): Dp =
    (itemHeight(size).value * SeparatorHeightFraction).dp

  /** Padding interno del corpo di vetro. */
  fun contentPadding(bodyPadding: Dp = BodyPadding): PaddingValues = PaddingValues(bodyPadding)
}

/** Stato condiviso fra un [FluidGlassButtonGroup] e le sue voci interne. */
@Stable
internal class FluidGlassButtonGroupHost(
  val press: FluidPressState,
  val orientation: FluidGlassButtonGroupOrientation,
  val size: FluidGlassSize,
  val style: FluidGlassButtonStyle,
  val enabled: Boolean,
  val bodyPadding: Dp,
) {
  var glassCoordinates: LayoutCoordinates? = null
}

/** Impostazioni condivise propagate da un contenitore [FluidGlassButtonGroups] ai sottogruppi. */
@Immutable
internal data class FluidGlassButtonGroupsDefaultsScope(
  val orientation: FluidGlassButtonGroupOrientation,
  val size: FluidGlassSize,
  val style: FluidGlassButtonStyle,
  val enabled: Boolean,
)

internal val LocalFluidGlassButtonGroupHost = compositionLocalOf<FluidGlassButtonGroupHost?> { null }
private val LocalFluidGlassButtonGroupsDefaults = compositionLocalOf<FluidGlassButtonGroupsDefaultsScope?> { null }

/**
 * Contenitore trasparente per **gruppi di tasti affiancati o impilati**: posa più [FluidGlassButtonGroup]
 * come **corpi di vetro separati** con un gap ordinato ([spacing], di serie `8.dp`), propagando taglia,
 * stile, abilitazione e [backdrop] — senza mai sovrapporre vetro su vetro.
 *
 * ```
 * FluidGlassButtonGroups(backdrop = page) {
 *   FluidGlassButtonGroup {
 *     FluidGlassButtonGroupItem(FluidIcons.Edit, "Modifica", onClick = { ... })
 *     FluidGlassButtonGroupSeparator()
 *     FluidGlassButtonGroupItem(FluidIcons.Share, "Condividi", onClick = { ... })
 *   }
 *   FluidGlassButtonGroup {
 *     FluidGlassButtonGroupItem(FluidIcons.Delete, "Elimina", destructive = true, onClick = { ... })
 *   }
 * }
 * ```
 */
@Composable
fun FluidGlassButtonGroups(
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  orientation: FluidGlassButtonGroupOrientation = FluidGlassButtonGroupOrientation.Horizontal,
  size: FluidGlassSize = LocalFluidGlassSize.current,
  style: FluidGlassButtonStyle = LocalFluidGlassButtonStyle.current,
  enabled: Boolean = true,
  spacing: Dp = FluidGlassButtonGroupDefaults.NestedGap,
  content: @Composable () -> Unit,
) {
  val inherited = remember(orientation, size, style, enabled) {
    FluidGlassButtonGroupsDefaultsScope(orientation, size, style, enabled)
  }
  CompositionLocalProvider(
    LocalGlassBackdrop provides backdrop,
    LocalFluidGlassSize provides size,
    LocalFluidGlassButtonStyle provides style,
    LocalFluidGlassButtonGroupsDefaults provides inherited,
  ) {
    when (orientation) {
      FluidGlassButtonGroupOrientation.Horizontal -> Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
      ) { content() }

      FluidGlassButtonGroupOrientation.Vertical -> Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing),
        horizontalAlignment = Alignment.Start,
      ) { content() }
    }
  }
}

/**
 * Un gruppo di tasti riuniti in **un unico corpo di vetro condiviso** (pillola orizzontale oppure pila
 * verticale con angoli esterni concentrici).
 *
 * Rispetto a N tasti di vetro separati:
 * - **1 solo nodo di vetro e 1 sola cattura** del fondale per tutte le voci del gruppo;
 * - **risposta elastica coesa** dell'intero corpo di vetro al tocco/trascinamento di qualunque voce, con
 *   illuminazione immediata della singola voce toccata in fase di disegno (**zero vetro-su-vetro**, zero
 *   ricomposizioni);
 * - **separatori sottili a mezza altezza** ([FluidGlassButtonGroupSeparator]), **testo non interattivo**
 *   ([FluidGlassButtonGroupText]) e **`reveal` fluido icona→parola** sulle singole voci;
 * - se annidato direttamente dentro un altro [FluidGlassButtonGroup], sopprime automaticamente il secondo
 *   vetro per garantire sempre **zero vetro-su-vetro** e separa le voci con un gap ordinato; per più corpi
 *   di vetro affiancati usa [FluidGlassButtonGroups].
 *
 * @param orientation orizzontale (pillola) o verticale (pila con angoli concentrici `itemHeight/2 + bodyPadding`).
 * @param size taglia delle voci ([FluidGlassSize]); di serie quella d'ambiente o del contenitore [FluidGlassButtonGroups].
 * @param style stile del vetro ([FluidGlassButtonStyle]); supporta `Glass`, `Clear`, `Prominent`, `Filled`.
 * @param label titolo opzionale per TalkBack (`paneTitle` del gruppo).
 * @param tint (R39 · FY-67) la tinta del corpo di vetro al posto di quella dei controlli ([GlassDefaults.controlTint]);
 *   lo stile la usa come base. Null, di serie: quella di sempre. Il caso per cui c'è, **una fila di tasti sopra una
 *   foto** (il visore, la copertina del lettore):
 *
 *   ```kotlin
 *   FluidGlassButtonGroup(backdrop = photoBackdrop, tint = GlassDefaults.controlTintOnPhoto()) {
 *     FluidGlassButtonGroupItem(FluidIcons.Edit, contentDescription = "Modifica", onClick = onEdit)
 *     FluidGlassButtonGroupItem(FluidIcons.Share, contentDescription = "Condividi", onClick = onShare)
 *   }
 *   ```
 *
 *   Un gruppo annidato in un altro non ha un vetro suo: la tinta che conta è quella del gruppo esterno.
 */
@Composable
fun FluidGlassButtonGroup(
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  orientation: FluidGlassButtonGroupOrientation =
    LocalFluidGlassButtonGroupsDefaults.current?.orientation ?: FluidGlassButtonGroupOrientation.Horizontal,
  size: FluidGlassSize = LocalFluidGlassButtonGroupsDefaults.current?.size ?: LocalFluidGlassSize.current,
  style: FluidGlassButtonStyle =
    LocalFluidGlassButtonGroupsDefaults.current?.style ?: LocalFluidGlassButtonStyle.current,
  enabled: Boolean = LocalFluidGlassButtonGroupsDefaults.current?.enabled ?: true,
  bodyPadding: Dp = FluidGlassButtonGroupDefaults.BodyPadding,
  itemSpacing: Dp = FluidGlassButtonGroupDefaults.ItemSpacing,
  label: String? = null,
  tint: GlassTint? = null,
  content: @Composable () -> Unit,
) {
  // Protezione anti vetro-su-vetro: un gruppo annidato direttamente dentro un altro gruppo non crea
  // un secondo corpo di vetro, ma eredita la pressione condivisa del genitore con spaziatura ordinata.
  val parentHost = LocalFluidGlassButtonGroupHost.current
  if (parentHost != null) {
    val nestedHost = remember(parentHost, orientation, size, style, enabled, bodyPadding) {
      FluidGlassButtonGroupHost(
        press = parentHost.press,
        orientation = orientation,
        size = size,
        style = style,
        enabled = enabled && parentHost.enabled,
        bodyPadding = bodyPadding,
      ).also { it.glassCoordinates = parentHost.glassCoordinates }
    }
    SideEffect { nestedHost.glassCoordinates = parentHost.glassCoordinates }
    CompositionLocalProvider(LocalFluidGlassButtonGroupHost provides nestedHost) {
      GroupItemsLayout(
        orientation = orientation,
        itemSpacing = itemSpacing,
        modifier = modifier.padding(
          horizontal = if (parentHost.orientation == FluidGlassButtonGroupOrientation.Horizontal) {
            FluidGlassButtonGroupDefaults.NestedGap / 2
          } else {
            0.dp
          },
          vertical = if (parentHost.orientation == FluidGlassButtonGroupOrientation.Vertical) {
            FluidGlassButtonGroupDefaults.NestedGap / 2
          } else {
            0.dp
          },
        ),
        content = content,
      )
    }
    return
  }

  val shape = remember(orientation, size, bodyPadding) {
    FluidGlassButtonGroupDefaults.containerShape(orientation, size, bodyPadding)
  }
  val look = rememberFluidGlassButtonLook(style, tint)
  val ink = rememberGlassInk()
  if (look.glassless) ink.selectedTintInk = Color.Unspecified
  val ambientInk = MaterialTheme.colorScheme.onSurface
  val press = rememberFluidPressState(FluidPressFeedback.Expand)
  SideEffect { press.follow = FluidPressFollow.Capsule }
  val host = remember(press, orientation, size, style, enabled, bodyPadding) {
    FluidGlassButtonGroupHost(
      press = press,
      orientation = orientation,
      size = size,
      style = style,
      enabled = enabled,
      bodyPadding = bodyPadding,
    )
  }
  val planeAttributes = fluidGlassAttributesOf(modifier)

  // Il vetro sta nella stessa catena: dentro un `FluidGlassContainer` legge da lì se il gruppo è spento (FW-27).
  val framed = modifier
    // ST-05: nella sagoma del gruppo, non nel suo riquadro.
    .fluidDimmedInShape(enabled, GroupDisabledAlpha, shape)
    .onPlaced { host.glassCoordinates = it }
  val glassed = if (look.glassless) {
    framed.filledButtonFill(look, shape)
  } else {
    framed.glassButtonSurface(
      look = look,
      backdrop = backdrop,
      shape = shape,
      selected = false,
      interactive = enabled,
      press = press,
      ink = ink,
      forwardedAttributes = planeAttributes,
      labelAnchor = null,
      blurIcon = false,
    )
  }
  val surfaced = glassed
    .padding(bodyPadding)
    .semantics {
      isTraversalGroup = true
      if (label != null) paneTitle = label
    }

  FluidGlassButtonInk(look, ink, ambientInk) {
    CompositionLocalProvider(
      LocalFluidGlassButtonGroupHost provides host,
      LocalFluidIconSize provides FluidGlassButtonGroupDefaults.iconSize(size),
    ) {
      GroupItemsLayout(
        orientation = orientation,
        itemSpacing = itemSpacing,
        modifier = surfaced,
        content = content,
      )
    }
  }
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidGlassButtonGroup(
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  orientation: FluidGlassButtonGroupOrientation =
    LocalFluidGlassButtonGroupsDefaults.current?.orientation ?: FluidGlassButtonGroupOrientation.Horizontal,
  size: FluidGlassSize = LocalFluidGlassButtonGroupsDefaults.current?.size ?: LocalFluidGlassSize.current,
  style: FluidGlassButtonStyle =
    LocalFluidGlassButtonGroupsDefaults.current?.style ?: LocalFluidGlassButtonStyle.current,
  enabled: Boolean = LocalFluidGlassButtonGroupsDefaults.current?.enabled ?: true,
  bodyPadding: Dp = FluidGlassButtonGroupDefaults.BodyPadding,
  itemSpacing: Dp = FluidGlassButtonGroupDefaults.ItemSpacing,
  label: String? = null,
  content: @Composable () -> Unit,
) = FluidGlassButtonGroup(
  modifier = modifier, backdrop = backdrop, orientation = orientation, size = size, style = style, enabled = enabled,
  bodyPadding = bodyPadding, itemSpacing = itemSpacing, label = label, tint = null, content = content,
)

@Composable
private fun GroupItemsLayout(
  orientation: FluidGlassButtonGroupOrientation,
  itemSpacing: Dp,
  modifier: Modifier,
  content: @Composable () -> Unit,
) {
  when (orientation) {
    FluidGlassButtonGroupOrientation.Horizontal -> Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(itemSpacing),
      verticalAlignment = Alignment.CenterVertically,
    ) { content() }

    FluidGlassButtonGroupOrientation.Vertical -> Column(
      modifier = modifier.width(IntrinsicSize.Max),
      verticalArrangement = Arrangement.spacedBy(itemSpacing),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
  }
}

/**
 * Una voce icona dentro un [FluidGlassButtonGroup], con **`reveal` fluido opzionale** (icona→parola).
 *
 * Non disegna un proprio vetro: guida la pressione condivisa del gruppo e illumina la propria pillola
 * in fase di disegno (zero vetro-su-vetro, zero ricomposizioni al tocco).
 *
 * @param icon simbolo mostrato; segue il cambio con lo scambio rapido da 250 ms quando cambia.
 * @param contentDescription descrizione per TalkBack; se nulla usa [reveal] quando presente.
 * @param selected se non nullo, trasforma la voce in un interruttore (`Role.Switch`) con pillola attiva
 *   disegnata in fase di disegno.
 * @param reveal parola opzionale che si espande fluidamente accanto all'icona.
 * @param revealed controlla esplicitamente l'espansione di [reveal]. Se `null` e [reveal] è presente:
 *   segue `selected == true` per le voci interruttore, oppure si apre durante il contatto per le azioni semplici.
 */
@Composable
fun FluidGlassButtonGroupItem(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  selected: Boolean? = null,
  destructive: Boolean = false,
  tint: Color = Color.Unspecified,
  onLongClick: (() -> Unit)? = null,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  reveal: String? = null,
  revealed: Boolean? = null,
) {
  val host = LocalFluidGlassButtonGroupHost.current
  val size = host?.size ?: LocalFluidGlassSize.current
  val iconSize = FluidGlassButtonGroupDefaults.iconSize(size)
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val needsHoldReveal = reveal != null && revealed == null && selected == null
  var heldForReveal by remember { mutableStateOf(false) }
  val isRevealed = reveal != null && when {
    revealed != null -> revealed
    selected != null -> selected
    else -> heldForReveal
  }
  val revealProgress = if (reveal != null) {
    animateFloatAsState(
      targetValue = if (isRevealed) 1f else 0f,
      animationSpec = if (reducedMotion) snap() else FluidMotion.snappy(),
      label = "fluid group item reveal",
    )
  } else {
    null
  }
  val accessibleLabel = contentDescription ?: reveal
  val labelStyle = groupItemLabelStyle(size)
  val extraEndPad = FluidGlassButtonGroupDefaults.itemTextHorizontalPadding(size)
  val revealGap = FluidGlassButtonGroupDefaults.RevealIconGap

  GroupItemShell(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    selected = selected,
    destructive = destructive,
    tint = tint,
    onLongClick = onLongClick,
    grip = grip,
    haptic = haptic,
    accessibleDescription = accessibleLabel,
    hasStaticLabel = false,
    onRevealHeldChange = if (needsHoldReveal) ({ heldForReveal = it }) else null,
  ) { itemInk ->
    FluidGlassContentTransitionWithShape(
      targetState = icon,
      blurReference = iconSize,
      baseTiming = GlassContentTiming.QuickButton,
      modifier = Modifier.size(iconSize),
    ) { shown ->
      FluidIcon(shown, contentDescription = null, tint = itemInk)
    }
    if (reveal != null && revealProgress != null) {
      val density = LocalDensity.current
      val gapPx = with(density) { revealGap.roundToPx() }
      val tailPadPx = with(density) { 2.dp.roundToPx() }
      val slidePx = with(density) { 4.dp.toPx() }
      Box(
        modifier = Modifier
          .clipToBounds()
          .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0))
            val p = revealProgress.value.coerceIn(0f, 1f)
            val fullWidth = gapPx + placeable.width + tailPadPx
            val animatedWidth = (fullWidth * p).roundToInt().coerceAtLeast(0)
            layout(animatedWidth, placeable.height) {
              if (animatedWidth > 0) {
                placeable.placeRelative(gapPx, 0)
              }
            }
          }
          .graphicsLayer {
            val p = revealProgress.value.coerceIn(0f, 1f)
            alpha = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
            translationX = -(1f - p) * slidePx
          }
          // TalkBack legge gia' `accessibleLabel` sul nodo cliccabile padre: mai doppio annuncio.
          .clearAndSetSemantics { hideFromAccessibility() },
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = reveal,
          style = labelStyle,
          color = itemInk,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Clip,
        )
      }
    }
  }
}

/**
 * Una voce testuale (con icona opzionale [leading]) dentro un [FluidGlassButtonGroup].
 *
 * Il cambio di [text] usa lo scambio pulito da 250 ms (`QuickButton`) senza costi extra a riposo.
 */
@Composable
fun FluidGlassButtonGroupItem(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  selected: Boolean? = null,
  destructive: Boolean = false,
  tint: Color = Color.Unspecified,
  onLongClick: (() -> Unit)? = null,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  leading: (@Composable () -> Unit)? = null,
  maxLines: Int = 1,
) {
  val host = LocalFluidGlassButtonGroupHost.current
  val size = host?.size ?: LocalFluidGlassSize.current
  val labelStyle = groupItemLabelStyle(size)
  val density = LocalDensity.current
  val reference = with(density) {
    if (labelStyle.lineHeight.isSp) labelStyle.lineHeight.toDp() else GlassContentDefaults.BlurReference
  }
  GroupItemShell(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    selected = selected,
    destructive = destructive,
    tint = tint,
    onLongClick = onLongClick,
    grip = grip,
    haptic = haptic,
    accessibleDescription = null,
    hasStaticLabel = true,
    onRevealHeldChange = null,
  ) { itemInk ->
    if (leading != null) {
      Box(
        modifier = Modifier.size(size.buttonLeading),
        contentAlignment = Alignment.Center,
      ) {
        CompositionLocalProvider(
          LocalFluidIconSize provides size.buttonLeading,
          LocalContentColor provides itemInk,
        ) {
          leading()
        }
      }
      Spacer(Modifier.width(FluidGlassButtonGroupDefaults.RevealIconGap))
    }
    FluidGlassContentTransitionWithShape(
      targetState = text,
      blurReference = reference,
      baseTiming = GlassContentTiming.QuickButton,
      animateWidth = true,
    ) { shown ->
      Text(
        text = shown,
        style = labelStyle,
        color = itemInk,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        // R39 · P-84: con `maxLines` oltre 1 le righe stanno al centro della voce; una riga sola si sposta di meno di un
        // pixel (la casella del testo è la riga arrotondata al pixel).
        textAlign = TextAlign.Center,
      )
    }
  }
}

/** Voce libera con contenuto personalizzato dentro un [FluidGlassButtonGroup]. */
@Composable
fun FluidGlassButtonGroupItem(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  selected: Boolean? = null,
  destructive: Boolean = false,
  tint: Color = Color.Unspecified,
  onLongClick: (() -> Unit)? = null,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  contentDescription: String? = null,
  content: @Composable RowScope.() -> Unit,
) {
  GroupItemShell(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    selected = selected,
    destructive = destructive,
    tint = tint,
    onLongClick = onLongClick,
    grip = grip,
    haptic = haptic,
    accessibleDescription = contentDescription,
    hasStaticLabel = true,
    onRevealHeldChange = null,
  ) { itemInk ->
    CompositionLocalProvider(LocalContentColor provides itemInk) {
      content()
    }
  }
}

@Composable
private fun GroupItemShell(
  onClick: () -> Unit,
  modifier: Modifier,
  enabled: Boolean,
  selected: Boolean?,
  destructive: Boolean,
  tint: Color,
  onLongClick: (() -> Unit)?,
  grip: FluidPressGrip,
  haptic: FluidHapticEvent?,
  accessibleDescription: String?,
  hasStaticLabel: Boolean,
  onRevealHeldChange: ((Boolean) -> Unit)?,
  content: @Composable RowScope.(Color) -> Unit,
) {
  val host = LocalFluidGlassButtonGroupHost.current
  val effectiveEnabled = enabled && (host?.enabled ?: true)
  val size = host?.size ?: LocalFluidGlassSize.current
  val orientation = host?.orientation ?: FluidGlassButtonGroupOrientation.Horizontal
  val itemHeight = FluidGlassButtonGroupDefaults.itemHeight(size)
  val minWidth = FluidGlassButtonGroupDefaults.itemMinWidth(size)
  val horizontalPadding = if (hasStaticLabel) {
    FluidGlassButtonGroupDefaults.itemTextHorizontalPadding(size)
  } else {
    10.dp
  }
  val scheme = MaterialTheme.colorScheme
  val onDark = GlassDefaults.isDarkSurface()
  val accent = when {
    destructive -> scheme.error
    tint.isSpecified -> tint
    else -> scheme.primary
  }
  val itemInk = when {
    destructive -> scheme.error
    tint.isSpecified -> tint
    selected == true -> accent
    else -> LocalContentColor.current
  }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // Letti solo in fase di disegno (`drawBehind`): zero ricomposizioni al cambio selezione o al contatto.
  val selectedAlphaState = animateFloatAsState(
    targetValue = if (selected == true) GroupItemSelectedPillAlpha else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.flick(),
    label = "fluid group item selected",
  )
  val contactScope = rememberCoroutineScope()
  val contactGlow = remember { Animatable(0f) }
  val itemCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  val toGlass: ((Offset) -> Offset)? = remember(host) {
    if (host == null) {
      null
    } else {
      { position ->
        val glass = host.glassCoordinates
        val target = itemCoordinates[0]
        if (glass != null && target != null && glass.isAttached && target.isAttached) {
          glass.localPositionOf(target, position)
        } else {
          position
        }
      }
    }
  }
  val onHeldChange: (Boolean) -> Unit = remember(contactScope, contactGlow, reducedMotion, onRevealHeldChange) {
    { held ->
      onRevealHeldChange?.invoke(held)
      contactScope.launch(start = CoroutineStart.UNDISPATCHED) {
        if (held) {
          contactGlow.snapTo(1f)
        } else if (reducedMotion) {
          contactGlow.snapTo(0f)
        } else {
          contactGlow.animateTo(0f, FluidMotion.fadeOut(140))
        }
      }
    }
  }
  val contactColor = if (onDark) Color.White else scheme.onSurface

  Row(
    modifier = modifier
      .then(if (orientation == FluidGlassButtonGroupOrientation.Vertical) Modifier.fillMaxWidth() else Modifier)
      .defaultMinSize(minWidth = minWidth, minHeight = itemHeight)
      .height(itemHeight)
      .then(if (host != null) Modifier.onPlaced { itemCoordinates[0] = it } else Modifier)
      .fluidDimmed(effectiveEnabled, GroupDisabledAlpha)
      .fluidPressableCore(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = effectiveEnabled,
        role = if (selected != null) Role.Switch else Role.Button,
        haptic = haptic,
        focusShape = FluidCapsuleShape,
        feedback = FluidPressFeedback.Expand,
        pressState = host?.press,
        grip = grip,
        toGlass = toGlass,
        onHeldChange = onHeldChange,
      )
      .then(
        if (accessibleDescription != null) {
          Modifier.semantics { contentDescription = accessibleDescription }
        } else {
          Modifier
        },
      )
      .then(
        if (selected != null) {
          Modifier.semantics { toggleableState = ToggleableState(selected) }
        } else {
          Modifier
        },
      )
      .drawBehind {
        val radius = CornerRadius(minOf(this.size.width, this.size.height) / 2f)
        val selAlpha = selectedAlphaState.value
        if (selAlpha > 0.001f) {
          drawRoundRect(
            color = accent.copy(alpha = selAlpha),
            cornerRadius = radius,
          )
        }
        val contact = contactGlow.value
        if (contact > 0.001f) {
          val alpha = (if (onDark) GroupItemContactDarkAlpha else GroupItemContactLightAlpha) * contact
          drawRoundRect(
            color = contactColor.copy(alpha = alpha),
            cornerRadius = radius,
            blendMode = if (onDark) BlendMode.Plus else BlendMode.SrcOver,
          )
        }
      }
      .padding(horizontal = horizontalPadding),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    content(itemInk)
  }
}

/**
 * Separatore sottile dentro un [FluidGlassButtonGroup] o una [FluidFloatingCapsule]:
 * - in orizzontale è una barretta verticale centrata a **mezza altezza** della voce;
 * - in verticale è un filetto orizzontale rientrato dai bordi laterali.
 *
 * Puramente visivo: escluso da TalkBack (`hideFromAccessibility`).
 */
@Composable
fun FluidGlassButtonGroupSeparator(
  modifier: Modifier = Modifier,
  orientation: FluidGlassButtonGroupOrientation? = null,
  thickness: Dp = FluidGlassButtonGroupDefaults.SeparatorThickness,
  color: Color = Color.Unspecified,
) {
  val host = LocalFluidGlassButtonGroupHost.current
  val resolvedOrientation = orientation ?: host?.orientation ?: FluidGlassButtonGroupOrientation.Horizontal
  val size = host?.size ?: LocalFluidGlassSize.current
  val onDark = GlassDefaults.isDarkSurface()
  val resolvedColor = if (color.isSpecified) {
    color
  } else {
    LocalContentColor.current.copy(alpha = if (onDark) GroupSeparatorDarkAlpha else GroupSeparatorLightAlpha)
  }
  val separatorModifier = when (resolvedOrientation) {
    FluidGlassButtonGroupOrientation.Horizontal -> modifier
      .padding(horizontal = FluidGlassButtonGroupDefaults.SeparatorMargin)
      .width(thickness)
      .height(FluidGlassButtonGroupDefaults.separatorLength(size))

    FluidGlassButtonGroupOrientation.Vertical -> modifier
      .fillMaxWidth()
      .padding(
        horizontal = FluidGlassButtonGroupDefaults.VerticalSeparatorInset,
        vertical = FluidGlassButtonGroupDefaults.SeparatorMargin,
      )
      .height(thickness)
  }
  Box(
    modifier = separatorModifier
      .clearAndSetSemantics { hideFromAccessibility() }
      .drawBehind {
        val r = CornerRadius(minOf(this.size.width, this.size.height) / 2f)
        drawRoundRect(color = resolvedColor, cornerRadius = r)
      },
  )
}

/**
 * Testo non interattivo dentro un [FluidGlassButtonGroup] (es. livello di zoom `"100%"`, contatore `"3/12"`).
 *
 * Usa cifre tabellari (`tnum`) così i numeri dinamici non fanno tremare la larghezza del gruppo, e uno
 * scambio rapido da 250 ms quando il testo cambia.
 */
@Composable
fun FluidGlassButtonGroupText(
  text: String,
  modifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
) {
  val host = LocalFluidGlassButtonGroupHost.current
  val size = host?.size ?: LocalFluidGlassSize.current
  val itemHeight = FluidGlassButtonGroupDefaults.itemHeight(size)
  val resolvedColor = if (color.isSpecified) color else LocalContentColor.current.copy(alpha = 0.82f)
  val style = groupItemLabelStyle(size).copy(
    fontWeight = FontWeight.Medium,
    fontFeatureSettings = "tnum",
  )
  val density = LocalDensity.current
  val reference = with(density) {
    if (style.lineHeight.isSp) style.lineHeight.toDp() else GlassContentDefaults.BlurReference
  }
  Box(
    modifier = modifier
      .height(itemHeight)
      .padding(horizontal = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    FluidGlassContentTransitionWithShape(
      targetState = text,
      blurReference = reference,
      baseTiming = GlassContentTiming.QuickButton,
      animateWidth = true,
    ) { shown ->
      Text(
        text = shown,
        style = style,
        color = resolvedColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun groupItemLabelStyle(size: FluidGlassSize) = when (size) {
  FluidGlassSize.Compact -> MaterialTheme.typography.labelMedium
  FluidGlassSize.Regular -> MaterialTheme.typography.labelLarge
  FluidGlassSize.Large -> MaterialTheme.typography.bodyLarge
}.copy(fontWeight = FontWeight.SemiBold)

private const val GroupDisabledAlpha = 0.38f
private const val GroupItemSelectedPillAlpha = 0.16f
private const val GroupItemContactLightAlpha = 0.09f
private const val GroupItemContactDarkAlpha = 0.14f
private const val GroupSeparatorLightAlpha = 0.16f
private const val GroupSeparatorDarkAlpha = 0.22f
