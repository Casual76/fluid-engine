package dev.antigravity.fluidengine.ui.theme

import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidNumericTextCore
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.animatedMetricQuantityValue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidSyncStrings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSheet
import dev.antigravity.fluidengine.ui.fluid.contextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.FluidListContextPress
import dev.antigravity.fluidengine.ui.fluid.fluidDimmed
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBack
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.CloudOff
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.PriorityHigh
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSwipeGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeGroup
import dev.antigravity.fluidengine.ui.fluid.observeFluidSwipeGroup
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.CardPageBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.PageCanvasBackdrop
import dev.antigravity.fluidengine.ui.page.LocalSharedPage
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.antigravity.fluidengine.ui.fluid.fluidAccessibilityActions
import dev.antigravity.fluidengine.ui.fluid.fluidClip
import dev.antigravity.fluidengine.ui.fluid.fluidClipShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.onSizeChanged
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class FluidTone {
  Primary,
  Success,
  Warning,
  Danger,
  Info,
  Neutral,
}

/**
 * Turns a content container into glass over the screen's ambient canvas — when there is one.
 *
 * The rule this modifier enforces, and the one worth writing on the wall of the design system:
 * **glass goes on the container, never on the row.** A group of twelve rows is one pane, not twelve.
 * Every pane costs a layer recording and a chain of `RenderEffect`s over its own bounds, so a screen
 * that puts the material one level too low goes from eight surfaces to eighty and drops frames for
 * something nobody can see. Text, icons and badges standing on the glass stay fully opaque.
 *
 * Asking for glass is a *request*, not an instruction. With no canvas in scope — a plain screen, a
 * dialog in its own window, anything below API 31 — this returns the modifier untouched and the
 * caller draws the opaque surface it has always drawn. That is what makes `glass = true` safe to add
 * to a component before every screen that uses it has a canvas.
 */
@Composable
private fun Modifier.fluidContentGlass(
  enabled: Boolean,
  shape: Shape,
  sampleOnce: Boolean? = null,
  resampleIntervalMillis: Long = 0L,
): Modifier {
  if (!enabled) return this
  val canvas = LocalFluidCanvasBackdrop.current ?: return this
  // R39-AG3 · La card con true conserva una sola cattura, anche se nasce durante
  // il viaggio. Solo gruppi e tessere seguono poi gli spostamenti del contenitore.
  // R39-AG4 · Il delegato identifica la sorgente della card anche quando passa al live.
  val page = if (sampleOnce != null) LocalSharedPage.current else null
  val source = when {
    !canvas.supported -> canvas
    sampleOnce == null -> remember(canvas) {
      GlassBackdropState(PageCanvasBackdrop(canvas.backdrop), null, canvas.blurRadius)
    }
    page != null -> remember(canvas, page) {
      GlassBackdropState(CardPageBackdrop(canvas.backdrop, page), null, canvas.blurRadius)
    }
    else -> canvas
  }
  // Vetro su vetro quando il fondale e' gia' un pannello: gli effetti salgono invece di scendere.
  val stacked = LocalFluidCanvasIsGlass.current
  return this.glassSurface(
    state = source,
    tint = if (stacked) GlassDefaults.stackedContentTint() else GlassDefaults.contentTint(),
    shape = shape,
    role = GlassRole.Content,
    optics = if (stacked) GlassDefaults.stackedContentOptics() else GlassDefaults.optics(GlassRole.Content),
    sampleOnce = sampleOnce ?: true,
    resampleIntervalMillis = resampleIntervalMillis,
  )
}

/** Whether a container asking for glass will actually get it here. Drives its own fill colour. */
@Composable
private fun contentGlassAvailable(enabled: Boolean): Boolean =
  enabled && LocalFluidCanvasBackdrop.current != null

/**
 * FY-58 · Stato del fondale esposto al contenuto di un contenitore ([FluidCard], [FluidListGroup]):
 * - se il contenitore e' di vetro (`onGlass == true`), segnala `canvasIsGlass = true` cosi' i controlli interni
 *   (come `FluidTextField`) evitano vetro-su-vetro e ombre ritagliate;
 * - se il contenitore e' opaco (`onGlass == false`), azzera i fondali ereditati (`canvasBackdrop = null`,
 *   `glassBackdrop = null`, `canvasIsGlass = false`) cosi' un controllo interno non campiona mai il fondale
 *   dietro la superficie opaca (effetto raggi X).
 */
internal data class FluidContainerBackdropScope(
  val canvasIsGlass: Boolean,
  val canvasBackdrop: GlassBackdropState?,
  val glassBackdrop: GlassBackdropState?,
)

internal fun fluidContainerBackdropScope(
  onGlass: Boolean,
  canvasBackdrop: GlassBackdropState?,
  glassBackdrop: GlassBackdropState?,
): FluidContainerBackdropScope = if (onGlass) {
  FluidContainerBackdropScope(
    canvasIsGlass = true,
    canvasBackdrop = canvasBackdrop,
    glassBackdrop = glassBackdrop,
  )
} else {
  FluidContainerBackdropScope(
    canvasIsGlass = false,
    canvasBackdrop = null,
    glassBackdrop = null,
  )
}

/**
 * L'intestazione di Material, rimasta nel design system dal tempo in cui non ce n'era un'altra.
 *
 * È una `LargeTopAppBar`: una barra piena, senza vetro, il cui titolo grande si ripiega dentro di
 * sé e non *dentro la pagina*. Tutto il resto dell'interfaccia ha un'altra idea di intestazione — il
 * titolo vive nello scroll e, quando la pagina lo porta sotto la barra di stato, si aggancia a una
 * barra di vetro che rifrange il contenuto — e questa è la sola superficie rimasta a dire
 * un'altra cosa.
 *
 * Deprecata e non cancellata (la rimozione è prevista per la 3.0). Non c'è una sostituzione a una
 * riga, perché la barra giusta non è un componente da mettere in cima: è la schermata.
 *
 *  - Se la pagina è una lista, il posto è [dev.antigravity.fluidengine.ui.fluid.FluidScreen]: titolo,
 *    sottotitolo, freccia indietro e azioni (`actions`) li ha già, e porta la barra di vetro.
 *  - Se la schermata è tua e il titolo sta in una pagina che non è una `LazyColumn` dell'engine,
 *    [dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle] come primo elemento dello scroll e
 *    [dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar] in cima.
 */
@Deprecated(
  message = "È una LargeTopAppBar di Material, senza vetro e col titolo che si ripiega nella barra " +
    "invece che nella pagina. Usa FluidScreen (titolo, sottotitolo, indietro e azioni compresi) o, se " +
    "la schermata è tua, FluidCollapsingTitle + FluidCollapsingTopBar.",
  level = DeprecationLevel.WARNING,
)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidTopHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onBack: (() -> Unit)? = null,
  scrollBehavior: TopAppBarScrollBehavior? = null,
  titleTrailing: (@Composable () -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  LargeTopAppBar(
    modifier = modifier.fillMaxWidth(),
    scrollBehavior = scrollBehavior,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = title,
            modifier = if (titleTrailing != null) Modifier.weight(1f, fill = false) else Modifier,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          titleTrailing?.invoke()
        }
        subtitle?.let {
          Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    },
    navigationIcon = {
      if (onBack != null) {
        IconButton(onClick = onBack) {
          FluidIcon(FluidIcons.ArrowBack, contentDescription = LocalFluidLabels.current.back)
        }
      }
    },
    actions = actions,
    colors = TopAppBarDefaults.topAppBarColors(
      containerColor = MaterialTheme.colorScheme.background,
      scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
      navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
      actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
      titleContentColor = MaterialTheme.colorScheme.onSurface,
    ),
  )
}

@Composable
fun FluidAccentLabel(
  text: String,
  modifier: Modifier = Modifier,
) {
  Text(
    text = text.uppercase(),
    modifier = modifier,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.Bold,
    // R7-C3 (M-107): dentro una FluidEditorialCard l'accento letto sul suo fondo; sulla pagina `primary` com'era.
    color = fluidAccentTextHere(),
  )
}

@Composable
fun FluidPillTabs(
  options: List<String>,
  selected: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  // Lo stesso controllo segmentato del resto del design system, non un secondo disegno: la goccia sotto il dito è una
  // lente che legge una copia delle voci tinta d'accento, quindi la voce scelta non viene colorata, viene **vista
  // attraverso il vetro**, ed è trascinabile fra i segmenti come la pastiglia della tab bar (F8.59, come fino alla R14).
  //
  // Il nome resta perché è quello che chiamano le app.
  FluidSegmentedControl(
    options = options,
    selected = selected,
    onSelect = onSelect,
    modifier = modifier,
    label = { it },
  )
}

@Composable
fun FluidEditorialCard(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
  content: @Composable ColumnScope.() -> Unit,
) {
  // A fill, not a card. Elevation is a Material idea: it puts a shadow under every grouped block and
  // tints the surface by depth, so a screen of cards reads as a stack of floating slabs. iOS
  // separates a group from its background with colour alone, and keeps shadows for things that
  // genuinely float above the page — a switch thumb, a sheet.
  //
  // R7-C3 (M-107 di Pampa Mail): il fondo, a chi dentro scrive nell'accento (FluidAccentLabel, l'occhiello di
  // FluidSectionTitle). Sul fondo di serie (`surfaceContainerHigh`) il Blu in scuro faceva 3,9:1, e con
  // `surfaceContainerHighest` anche Iris restava a 4,04:1: ora l'accento si legge sul fondo della card (vedi
  // [fluidAccentTextOn]).
  CompositionLocalProvider(
    LocalContentColor provides contentColor,
    LocalFluidAccentSurface provides fluidOpaqueSurface(color),
  ) {
    Column(
      modifier = modifier
        .fillMaxWidth()
        // F7.37: la sagoma continua dal fondo, il ritaglio sulla GPU (il fondo prima del ritaglio: il suo bordo resta il
        // suo, senza un secondo antialias sopra).
        .background(color, ContinuousCornerShape(FluidRadius.Group))
        .fluidClip(ContinuousCornerShape(FluidRadius.Group))
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      content = content,
    )
  }
}

@Composable
fun FluidMiniChart(
  points: List<Float>,
  color: Color,
  modifier: Modifier = Modifier,
  fillAlpha: Float = 0.28f,
  threshold: Float? = null,
) {
  val centerColor = MaterialTheme.colorScheme.surface
  val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
  val thresholdColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(136.dp)
      .then(modifier),
  ) {
    if (points.isEmpty()) return@Canvas

    val safeMax = max(points.maxOrNull() ?: 1f, 1f)
    val safeMin = min(points.minOrNull() ?: 0f, threshold ?: 0f)
    val range = max(safeMax - safeMin, 1f)
    val xStep = if (points.size == 1) 0f else size.width / points.lastIndex.coerceAtLeast(1)

    for (index in 0..4) {
      val y = size.height * index / 4f
      drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }

    threshold?.let { level ->
      val y = size.height - ((level - safeMin) / range) * size.height
      drawLine(thresholdColor, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
    }

    val linePath = Path()
    val fillPath = Path()
    points.forEachIndexed { index, value ->
      val x = index * xStep
      val normalized = (value - safeMin) / range
      val y = size.height - normalized * size.height
      if (index == 0) {
        linePath.moveTo(x, y)
        fillPath.moveTo(x, size.height)
        fillPath.lineTo(x, y)
      } else {
        linePath.lineTo(x, y)
        fillPath.lineTo(x, y)
      }
    }
    fillPath.lineTo(size.width, size.height)
    fillPath.close()

    drawPath(
      path = fillPath,
      brush = Brush.verticalGradient(
        colors = listOf(color.copy(alpha = fillAlpha), color.copy(alpha = 0.02f)),
      ),
    )
    drawPath(
      path = linePath,
      color = color,
      style = Stroke(width = 2.5.dp.toPx(), pathEffect = PathEffect.cornerPathEffect(12f)),
    )
    points.forEachIndexed { index, value ->
      val x = index * xStep
      val normalized = (value - safeMin) / range
      val y = size.height - normalized * size.height
      drawCircle(color = color, radius = 4.dp.toPx(), center = Offset(x, y))
      drawCircle(color = centerColor, radius = 2.dp.toPx(), center = Offset(x, y))
    }
  }
}

@Composable
fun FluidStatusBadge(
  label: String,
  modifier: Modifier = Modifier,
  tone: FluidTone = FluidTone.Neutral,
) {
  val colors = toneColors(tone)
  // Not a disabled chip. A chip is a control, and a disabled one is drawn to look unavailable — the
  // wrong signal entirely for a badge, which is a label that was never meant to be tapped.
  // R40 · M-197: se il nome non entra su una riga mostra i puntini (`TextOverflow.Ellipsis`) invece di troncarsi
  // di netto; `Text` espone comunque l'intero [label] nella semantica per TalkBack.
  Text(
    text = label,
    modifier = modifier
      .clip(FluidCapsuleShape)
      .background(colors.container)
      .padding(horizontal = 10.dp, vertical = 4.dp),
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.SemiBold,
    color = colors.onContainer,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/**
 * La pillola di stato in un colore qualunque: quello di un'etichetta scelto dall'utente, di una cartella, di una
 * materia. I sei toni dell'engine non bastano quando il colore e' un dato.
 *
 * Il fondo e' il colore pieno, e **il testo lo sceglie il contrasto**, mai l'occhio: scuro o chiaro, quello che col
 * fondo fa almeno 4,5:1 (WCAG 1.4.3 per il testo piccolo; [fluidLegibleInk]). Un giallo chiaro porta testo scuro,
 * un blu notte testo chiaro, e un colore che l'app cambia a runtime non porta mai una pillola illeggibile. Un colore
 * con trasparenza si misura gia' composto sulla superficie, cioe' come lo si vede.
 *
 * Stessa forma, stessa misura e stessa tipografia della pillola a tono: in una riga le due stanno insieme.
 */
@Composable
fun FluidStatusBadge(
  label: String,
  color: Color,
  modifier: Modifier = Modifier,
) {
  val container = color.compositeOver(MaterialTheme.colorScheme.surface)
  Text(
    text = label,
    modifier = modifier
      .clip(FluidCapsuleShape)
      .background(container)
      .padding(horizontal = 10.dp, vertical = 4.dp),
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.SemiBold,
    color = fluidLegibleInk(container),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/** Il rapporto di contrasto minimo del testo piccolo (WCAG 1.4.3). */
internal const val FluidLegibleInkMinContrast = 4.5f

private val FluidInkDark = Color(0xFF121214)
private val FluidInkLight = Color(0xFFFDFDFF)

/**
 * L'inchiostro (testo, icona) da posare su un fondo pieno di un colore qualunque: il quasi-nero o il quasi-bianco
 * dei colori vividi, quello che fa piu' contrasto; e se nemmeno quello arriva a 4,5:1 (i grigi medi, dove i due si
 * equivalgono), il nero o il bianco puri, che ci arrivano sempre (il peggiore dei casi e' 4,58:1).
 *
 * Pura e fuori dalla composizione: e' aritmetica di colori da provare su una palette intera, non su un telefono.
 * [background] dev'essere opaco (chi ha un colore trasparente lo compone prima sulla superficie).
 */
internal fun fluidLegibleInk(background: Color): Color {
  fun ratio(ink: Color): Float {
    val high = maxOf(ink.luminance(), background.luminance())
    val low = minOf(ink.luminance(), background.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }
  val soft = if (ratio(FluidInkDark) >= ratio(FluidInkLight)) FluidInkDark else FluidInkLight
  if (ratio(soft) >= FluidLegibleInkMinContrast) return soft
  return if (ratio(Color.Black) >= ratio(Color.White)) Color.Black else Color.White
}

/**
 * Un numero con la sua etichetta, su un riquadro nel colore del tono.
 *
 * @param detail la riga sotto il valore (R39 · FY-77). Facoltativa: senza (o vuota) la riga non si disegna e il riquadro si
 *   accorcia di una riga e di uno spazio.
 * @param locale la Locale con cui l'etichetta si scrive in maiuscolo (R39 · FY-77). Di serie [fluidFormatLocale], quella della
 *   lingua delle parole dell'engine (it o en: il maiuscolo non cambia rispetto a prima). Un'app con le etichette in turco
 *   passa `Locale.forLanguageTag("tr")`: la «i» punteggiata diventa «İ» e la «ı» senza punto «I», che il maiuscolo senza
 *   Locale scambiava.
 */
@Composable
fun FluidMetricTile(
  label: String,
  value: String,
  detail: String? = null,
  modifier: Modifier = Modifier,
  tone: FluidTone = FluidTone.Neutral,
  onClick: (() -> Unit)? = null,
  animatePress: Boolean = true,
  /** See [fluidContentGlass]. */
  glass: Boolean = false,
  locale: Locale = fluidFormatLocale(),
) {
  val colors = toneColors(tone)
  val shape = ContinuousCornerShape(FluidRadius.Card)
  val onGlass = contentGlassAvailable(glass)
  val clickableModifier = if (onClick != null) {
    modifier.fluidPressable(onClick = onClick, pressedScale = if (animatePress) 0.968f else 1f)
  } else {
    modifier
  }

  Box(
    modifier = clickableModifier
      .animateContentSize(animationSpec = FluidMotion.intSize())
      .fluidContentGlass(glass, shape)
      // A tile's tone is the tile: on glass the container is kept, at a fraction, so a Warning tile
      // is still visibly a Warning tile instead of becoming the same pane as its neighbours.
      .background(if (onGlass) colors.container.copy(alpha = 0.34f) else colors.container, shape)
      // F7.37: il ritaglio sulla GPU, dopo il fondo della forma continua.
      .fluidClip(shape),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = label.uppercase(locale),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val numericValue = remember(value, locale) { animatedMetricQuantityValue(value, locale) }
      if (numericValue != null) {
        FluidNumericTextCore(
          text = value,
          value = numericValue,
          modifier = Modifier.clearAndSetSemantics {
            this.text = AnnotatedString(value)
          },
          style = MaterialTheme.typography.headlineSmall.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
          ),
          color = colors.onContainer,
          softWrapOnOverflow = true,
          maxLinesOnOverflow = Int.MAX_VALUE,
          overflow = TextOverflow.Clip,
        )
      } else {
        Text(
          text = value,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = colors.onContainer,
        )
      }
      if (!detail.isNullOrBlank()) {
        Text(
          text = detail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/** La firma della R38, senza `locale` e con `detail` obbligatorio: resta nel bytecode per chi è già compilato contro la R38. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidMetricTile(
  label: String,
  value: String,
  detail: String,
  modifier: Modifier = Modifier,
  tone: FluidTone = FluidTone.Neutral,
  onClick: (() -> Unit)? = null,
  animatePress: Boolean = true,
  glass: Boolean = false,
) = FluidMetricTile(
  label = label,
  value = value,
  detail = detail,
  modifier = modifier,
  tone = tone,
  onClick = onClick,
  animatePress = animatePress,
  glass = glass,
  locale = fluidFormatLocale(),
)

@Composable
fun FluidCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  animateContent: Boolean = true,
  animatePress: Boolean = true,
  /** See [fluidContentGlass]: a request honoured only where there is a canvas to look through. */
  glass: Boolean = false,
  /**
   * Falso: la card non risponde al tocco e il suo contenuto sfuma (3.0.1), come una riga spenta. Sfuma il
   * **contenuto**, non la card: un alpha sul vetro farebbe sfumare anche cio' che il vetro rifrange, e la
   * card spenta resta una card dello stesso materiale delle vicine. Per TalkBack e' «disattivato».
   */
  enabled: Boolean = true,
  /**
   * Come per il vetro di livello piu' basso (3.0.4): campiona il fondale una volta e tiene la cattura finche' la card
   * si muove (di serie, perche' il fondale di una pagina e' la lavata ferma). Falso per una card sopra un fondale che
   * cambia da solo (un canvas animato, un'immagine che scorre): senza, porta in giro una cattura vecchia.
   */
  sampleOnce: Boolean = true,
  /** Come per il vetro di livello piu' basso (3.0.4): ogni quanto, al massimo, rifa' la cattura. Zero: quando serve. */
  resampleIntervalMillis: Long = 0L,
  content: @Composable ColumnScope.() -> Unit,
) {
  // `MaterialTheme.shapes.large` is a circular corner, and rule one of this design system says a
  // corner is continuous — a violation that had been sitting inside the engine that writes the rule.
  val shape = ContinuousCornerShape(FluidRadius.Card)
  val onGlass = contentGlassAvailable(glass)
  val baseModifier = modifier
    .fillMaxWidth()
    .then(
      if (animateContent) {
        Modifier.animateContentSize(animationSpec = FluidMotion.intSize())
      } else {
        Modifier
      },
    )

  val clickableModifier = if (onClick != null) {
    baseModifier.fluidPressable(onClick = onClick, enabled = enabled, pressedScale = if (animatePress) 0.974f else 1f)
  } else if (!enabled) {
    baseModifier.semantics { disabled() }
  } else {
    baseModifier
  }

  val color = when {
    // `highlighted` survives onto glass as a wash rather than as a fill. A highlighted card that
    // simply went opaque would be the one card on the page not made of the same material, which
    // reads as an error rather than as emphasis.
    onGlass && highlighted -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.28f)
    onGlass -> Color.Transparent
    highlighted -> MaterialTheme.colorScheme.surfaceContainerHigh
    else -> MaterialTheme.colorScheme.surfaceContainerLow
  }
  val backdropScope = fluidContainerBackdropScope(
    onGlass = onGlass,
    canvasBackdrop = LocalFluidCanvasBackdrop.current,
    glassBackdrop = LocalGlassBackdrop.current,
  )
  // F7.37 · La `Surface` ritaglia alla sua forma: con la forma continua (una card è sopra i 256 px) era una maschera
  // della CPU per ogni testo e icona della card a ogni fotogramma in cui la pagina si ridisegna. Il fondo resta della
  // forma continua, disegnato qui; la `Surface` ritaglia col rettangolo arrotondato della GPU ([fluidClip]).
  Surface(
    modifier = clickableModifier.fluidContentGlass(glass, shape, sampleOnce, resampleIntervalMillis).background(color, shape),
    shape = shape.fluidClipShape,
    color = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    CompositionLocalProvider(
      LocalFluidCanvasIsGlass provides backdropScope.canvasIsGlass,
      LocalFluidCanvasBackdrop provides backdropScope.canvasBackdrop,
      LocalGlassBackdrop provides backdropScope.glassBackdrop,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .fluidDimmed(enabled, FluidCardDisabledAlpha)
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
      )
    }
  }
}

/** Quanto sfuma il contenuto di una card spenta: come una riga spenta (`FluidToggleRow`). */
private const val FluidCardDisabledAlpha = 0.5f

/**
 * Sync state as a bar control rather than as a mark on the page.
 *
 * A bare coloured dot next to the large title had two problems, and both are why it is now a
 * self-contained glyph living in the navigation bar: a dot alone carries no meaning without colour
 * vision, and anything parked beside the large title ends up underneath it the moment the title
 * travels to the centre of the bar. Here it keeps its own place, stays visible at every scroll
 * position, and states which of the four things is happening with a shape as well as a colour.
 */
@Composable
fun FluidSyncIndicator(
  status: SyncStatus,
  modifier: Modifier = Modifier,
) {
  FluidSyncIndicatorSurface(status = status, modifier = modifier, press = null)
}

/**
 * Se l'indicatore sta su una barra di vetro: il materiale della barra e' in scope
 * ([LocalGlassBackdrop], che la barra superiore mette attorno alle sue azioni) e c'e' RenderEffect.
 * Altrove — fuori da una barra, sotto API 31 — resta il cerchio pieno di sempre.
 */
@Composable
private fun syncIndicatorBarGlass(): GlassBackdropState? =
  LocalGlassBackdrop.current.takeIf { isRenderEffectSupported() }

/**
 * L'indicatore, con la pressione di chi lo rende premibile ([FluidSyncAction]).
 *
 * **Nella barra e' un tasto di vetro** (3.0, fase 9): la stessa capsula delle azioni accanto a lui
 * ([glassControlSurface] sul fondale della barra), con la tinta del tono — non piu' un cerchio opaco
 * in mezzo a lenti. Il tono non sparisce: entra nel materiale, come l'accento in un tasto di vetro
 * scelto, e il glifo sta sopra, opaco. Fuori da una barra, o senza vetro, e' il cerchio colorato di prima.
 *
 * @param press la pressione condivisa col `fluidPressable` che lo avvolge: il vetro cresce, segue il dito e
 *   si accende sulla stessa linea del tempo del click. Nulla per un indicatore che non si tocca.
 */
@Composable
private fun FluidSyncIndicatorSurface(
  status: SyncStatus,
  modifier: Modifier,
  press: FluidPressState?,
) {
  val neverSynced = status.lastSuccessfulSyncEpochMillis == null
  // A year the school has not opened yet is not a fault: nothing is broken, nobody can fix it, and
  // it is the ordinary state of the source. Reporting it in the same colour as an expired session
  // teaches people to ignore the colour.
  val notice = status.notice?.takeIf(String::isNotBlank)
  val notStarted = notice != null
  val tone = when {
    notStarted -> FluidTone.Info
    status.state == SyncState.IDLE -> if (neverSynced) FluidTone.Warning else FluidTone.Success
    status.state == SyncState.SYNCING -> FluidTone.Info
    status.state == SyncState.PARTIAL -> FluidTone.Warning
    // F8.20: senza rete non e' un guasto: niente rosso. La nuvola sbarrata dice cosa succede, il grigio che non c'e'
    // niente da aggiustare (le modifiche aspettano e partono da sole).
    status.state == SyncState.OFFLINE -> FluidTone.Neutral
    else -> FluidTone.Danger
  }
  val label = fluidSyncSpokenLabel(status, LocalFluidLabels.current.sync)
  val colors = toneColors(tone)
  val container by animateColorAsState(
    targetValue = colors.container,
    animationSpec = FluidMotion.color(),
    label = "sync container",
  )
  val content by animateColorAsState(
    targetValue = colors.content,
    animationSpec = FluidMotion.color(),
    label = "sync content",
  )

  val barGlass = syncIndicatorBarGlass()
  // Il tono nel materiale: la sua tinta sopra la pellicola dei controlli, a meta' (il vetro resta
  // vetro) — il ripiego sotto API 31 non serve, perche' li' non si arriva (`barGlass` e' nullo).
  val glassTint = GlassDefaults.controlTint().let { base ->
    base.copy(overlay = container.copy(alpha = SyncIndicatorToneShare), fallback = container, hairline = Color.Transparent)
  }

  Box(
    modifier = modifier
      .size(SyncIndicatorSize)
      .then(
        if (barGlass != null) {
          Modifier.glassControlSurface(
            backdrop = barGlass,
            shape = FluidCapsuleShape,
            tint = glassTint,
            interactive = press != null,
            pressState = press,
          )
        } else {
          Modifier.background(container, CircleShape)
        },
      )
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    AnimatedContent(
      targetState = if (notStarted) null else status.state,
      transitionSpec = {
        (fadeIn(FluidMotion.fadeIn(180)) + scaleIn(FluidMotion.standard(), initialScale = 0.6f))
          .togetherWith(fadeOut(FluidMotion.fadeOut(120)) + scaleOut(FluidMotion.standard(), targetScale = 0.6f))
      },
      label = "sync glyph",
    ) { state ->
      when (state) {
        null -> FluidIcon(
          imageVector = FluidIcons.Info,
          contentDescription = null,
          modifier = Modifier.size(14.dp),
          tint = content,
        )
        SyncState.SYNCING -> FluidSpinner(size = 14.dp, color = content)
        SyncState.OFFLINE -> FluidIcon(
          imageVector = FluidIcons.CloudOff,
          contentDescription = null,
          modifier = Modifier.size(13.dp),
          tint = content,
        )
        SyncState.ERROR,
        SyncState.PARTIAL -> FluidIcon(
          imageVector = FluidIcons.PriorityHigh,
          contentDescription = null,
          modifier = Modifier.size(13.dp),
          tint = content,
        )
        SyncState.IDLE -> Box(
          modifier = Modifier
            .size(if (neverSynced) 7.dp else 8.dp)
            .background(content, CircleShape),
        )
      }
    }
  }
}

/**
 * Il nome dell'indicatore per TalkBack: la frase dello stato (quella dell'avviso se la fonte non ha ancora dati). Lo
 * stesso per [FluidSyncIndicator] e per `sync` della barra dichiarata (F8.67).
 */
internal fun fluidSyncSpokenLabel(status: SyncStatus, sync: FluidSyncStrings): String {
  val notice = status.notice?.takeIf(String::isNotBlank)
  return when {
    notice != null -> notice
    status.state == SyncState.IDLE -> if (status.lastSuccessfulSyncEpochMillis == null) sync.neverCompleted else sync.completed
    status.state == SyncState.SYNCING -> sync.inProgress
    status.state == SyncState.PARTIAL -> sync.partial
    status.state == SyncState.OFFLINE -> if (status.pending > 0) sync.offlinePending(status.pending) else sync.offline
    else -> sync.failed
  }
}

private val SyncIndicatorSize = 26.dp

/** Quanto del tono entra nel vetro dell'indicatore: la meta' — il glifo sopra resta leggibile e il materiale resta vetro. */
private const val SyncIndicatorToneShare = 0.55f

/**
 * The sentence [FluidSyncNotice] would show, or null when there is nothing to say.
 *
 * Exposed so a list can decide whether to reserve a slot at all: an item that renders nothing still
 * takes its share of the arrangement's spacing, which is a gap at the top of the page with no
 * explanation attached to it.
 */
fun SyncStatus.noticeMessage(): String? {
  if (state == SyncState.SYNCING) return null
  return message?.takeIf(String::isNotBlank)
}

/**
 * The one thing the sync knows that the page cannot say for itself, said on the page.
 *
 * A status glyph in the bar is a reasonable place to *keep* this and a hopeless place to *deliver*
 * it. A refresh that fails leaves an orange mark in the corner of a page that otherwise just looks
 * empty, and nothing about a mark invites the tap that would explain it. Anything worth an
 * exclamation mark is worth a sentence.
 *
 * The retry is offered only for the failures retrying can fix. Data the source does not publish
 * yet is not a failure — nothing went wrong, and asking again will get
 * the same answer — so it is stated and left alone.
 */
@Composable
fun FluidSyncNotice(
  status: SyncStatus,
  modifier: Modifier = Modifier,
  onRetry: (() -> Unit)? = null,
) {
  val message = status.noticeMessage() ?: return
  val notice = status.notice?.takeIf(String::isNotBlank)
  val notStarted = notice != null
  val isFailure = !notStarted && (
    status.state == SyncState.PARTIAL ||
      status.state == SyncState.ERROR ||
      status.state == SyncState.OFFLINE
    )
  val offline = !notStarted && status.state == SyncState.OFFLINE
  val tone = when {
    notStarted -> FluidTone.Info
    // F8.20: senza rete non e' un errore (le modifiche aspettano qui): il tono neutro, la nuvola sbarrata.
    offline -> FluidTone.Neutral
    status.state == SyncState.ERROR -> FluidTone.Danger
    status.state == SyncState.PARTIAL -> FluidTone.Warning
    else -> FluidTone.Info
  }
  val sync = LocalFluidLabels.current.sync
  val title = when {
    notStarted -> notice.orEmpty()
    offline -> if (status.pending > 0) sync.offlinePending(status.pending) else sync.offline
    isFailure -> sync.updateFailed
    else -> sync.dataUnavailable
  }
  // The sections stay empty until the school opens the year, and no amount of retrying changes
  // that. What the reader can do is look at the year before it, so that is what is offered.
  val guidance = sync.noticeGuidance

  FluidCard(modifier = modifier, highlighted = true) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
      ) {
        FluidIcon(
          imageVector = when {
            offline -> FluidIcons.CloudOff
            isFailure -> FluidIcons.PriorityHigh
            else -> FluidIcons.Info
          },
          contentDescription = null,
          modifier = Modifier.size(20.dp),
          tint = toneColors(tone).content,
        )
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = toneColors(tone).onContainer,
          )
          Text(
            text = if (notStarted) "$message $guidance" else message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (isFailure && onRetry != null) {
        FluidButton(text = sync.retry, onClick = onRetry, fillWidth = true)
      }
    }
  }
}

/**
 * The sync indicator, and the explanation behind it.
 *
 * A red dot that cannot be asked *why* is not a status, it is a rumour: the app already knew the
 * failure message and which sections it applied to, and showed neither. Tapping opens what it
 * knows, and offers the one action worth offering when something did not arrive.
 *
 * Il dettaglio si apre come un foglio di vetro dentro la composizione ([FluidGlassModalPortal]),
 * quindi rifrange la pagina invece di dipingerne una copia, **se l'app ha già un host dei modali
 * alla radice** (un `FluidGlassModalHost` e il suo stato in [LocalFluidGlassModalHostState]).
 * Senza, non c'è dove disegnarlo: il portale tornerebbe in silenzio e il tocco non farebbe niente,
 * quindi in quel caso — e solo in quel caso — resta il foglio di piattaforma di prima. L'app non
 * deve aggiungere niente per averne uno o l'altro: aggiornare l'engine basta.
 */
@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidSyncAction(
  status: SyncStatus,
  modifier: Modifier = Modifier,
  onRetry: (() -> Unit)? = null,
) {
  var showDetails by remember { mutableStateOf(false) }

  // Nella barra l'indicatore e' vetro e si tocca come ogni tasto di vetro: una pressione sola per il
  // vetro e per il click, e niente increspatura di Material sopra a una lente. Altrove e' un cerchio
  // pieno che cresce sotto il dito, come ogni tasto.
  val onGlass = syncIndicatorBarGlass() != null
  val press = rememberFluidPressState(FluidPressFeedback.ExpandRound)
  FluidSyncIndicatorSurface(
    status = status,
    modifier = modifier.fluidPressable(
      onClick = { showDetails = true },
      role = Role.Button,
      focusShape = CircleShape,
      feedback = if (onGlass) null else FluidPressFeedback.ExpandRound,
      pressState = if (onGlass) press else null,
    ),
    press = if (onGlass) press else null,
  )

  FluidSyncDetailsSheet(status = status.takeIf { showDetails }, onRetry = onRetry, onDismiss = { showDetails = false })
}

/**
 * **Il dettaglio della sincronizzazione**, aperto finché [status] non è null: lo stesso foglio di [FluidSyncAction] e di
 * `sync` della barra dichiarata, per chi disegna l'indicatore da sé. Il titolo e quando si è aggiornato sono
 * un'intestazione centrata, il resto parte dal bordo del contenuto della scheda: la piastrella del tono se c'è, il testo
 * se non c'è; «Riprova adesso» c'è con [onRetry] (chiude e poi la chiama). Il foglio di vetro dell'host dei modali se
 * l'app ne ha uno, se no il foglio di piattaforma. [onDismiss]: il foglio chiede di chiudersi (fuori, indietro, «Riprova
 * adesso»); l'app passa `null` a [status]. Chiuso, il foglio esce intero col testo che aveva. F8.67, richieste M-72 e
 * M-77 di Pampa Mail.
 */
@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidSyncDetailsSheet(
  status: SyncStatus?,
  onDismiss: () -> Unit,
  onRetry: (() -> Unit)? = null,
) {
  val modalHost = LocalFluidGlassModalHostState.current
  val detailsTitle = LocalFluidLabels.current.sync.detailsTitle
  if (modalHost != null) {
    // La variante con l'elemento, non quella booleana: alla chiusura lo stato smette di essere
    // "aperto" e il pannello deve uscire intero, col testo che aveva, mentre lo scrim sfuma.
    FluidGlassModalPortal(
      item = status,
      onDismissRequest = onDismiss,
      presentation = FluidGlassModalPresentation.Sheet,
      paneTitle = detailsTitle,
    ) { shown ->
      // Il foglio di vetro non ha un titolo e non ha un margine per la barra di sistema: il primo lo
      // metteva `FluidSheet`, il secondo la finestra di piattaforma.
      Column(modifier = Modifier.navigationBarsPadding()) {
        Text(
          text = detailsTitle,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
        )
        FluidSyncDetails(status = shown, onRetry = onRetry, onDone = onDismiss)
      }
    }
  } else if (status != null) {
    FluidSheet(
      onDismissRequest = onDismiss,
      title = detailsTitle,
    ) {
      FluidSyncDetails(status = status, onRetry = onRetry, onDone = onDismiss)
    }
  }
}

/**
 * F8.67 (M-77) · Dove comincia il contenuto di una scheda del dettaglio ([FluidInlineMessage]): il margine interno di
 * [FluidCard]. Le frasi fuori dalla scheda partono da qui, non dal bordo della scheda: sotto la piastrella del tono se
 * c'è (R39, M-153), sotto il testo se non c'è, come le note sotto i gruppi di iOS.
 */
private val SyncDetailsTextInset = 16.dp

/** Quello che sta dentro il dettaglio della sincronizzazione, qualunque sia la superficie che lo porta. */
@Composable
private fun FluidSyncDetails(
  status: SyncStatus,
  onRetry: (() -> Unit)?,
  onDone: () -> Unit,
) {
  val sync = LocalFluidLabels.current.sync
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .padding(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // F8.67 (M-77 di Pampa Mail): come nei fogli di iOS, il titolo e quando si è aggiornato sono un'intestazione sola,
    // centrata (il sottotitolo sotto il titolo). Prima questa riga stava a sinistra a 20 dp, sotto un titolo centrato.
    Text(
      text = status.lastSyncLabel(strings = sync, locale = fluidFormatLocale()),
      modifier = Modifier.fillMaxWidth(),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      textAlign = TextAlign.Center,
    )
    status.message?.takeIf(String::isNotBlank)?.let { message ->
      FluidInlineMessage(
        message = message,
        title = if (status.state == SyncState.OFFLINE) sync.offline else sync.detail,
        // F8.40 (M-05, Pampa Mail): senza rete non e' un guasto, come nell'indicatore e nell'avviso (F8.20): il tono
        // neutro, non il rosso del pericolo.
        tone = when (status.state) {
          SyncState.PARTIAL -> FluidTone.Warning
          SyncState.OFFLINE -> FluidTone.Neutral
          else -> FluidTone.Danger
        },
      )
    }
    // F8.67 (M-77): le frasi sotto la scheda partono dal bordo del suo contenuto, come le note sotto una sezione di iOS:
    // la piastrella del tono se c'è (R39, M-153), il testo se non c'è.
    if (status.failedSections.isNotEmpty()) {
      Text(
        text = sync.notUpdated(status.failedSections.joinToString(", ")),
        modifier = Modifier.padding(horizontal = SyncDetailsTextInset),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (status.notice != null) {
      Text(
        text = sync.yearNotOpen,
        modifier = Modifier.padding(horizontal = SyncDetailsTextInset),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    // F8.40 (M-05, Pampa Mail): «tutti i dati aggiornati» solo dopo un aggiornamento riuscito. Prima bastava che non ci
    // fossero un messaggio e sezioni mancanti, e la frase compariva anche offline, a meta', in errore e mai aggiornato.
    if (
      status.state == SyncState.IDLE && status.lastSuccessfulSyncEpochMillis != null &&
      status.message.isNullOrBlank() && status.failedSections.isEmpty()
    ) {
      Text(
        text = sync.allUpToDate,
        modifier = Modifier.padding(horizontal = SyncDetailsTextInset),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (onRetry != null) {
      FluidButton(
        text = sync.retryNow,
        onClick = {
          onDone()
          onRetry()
        },
        fillWidth = true,
      )
    }
  }
}

/**
 * Un messaggio dentro la pagina: una frase, se serve un titolo, e se serve qualcosa da toccare.
 *
 * Senza [title] si vede solo la frase, come gli avvisi in linea delle Impostazioni di iOS (R4, la scelta di Alessio del
 * 27/11/2026: prima compariva la parola di ripiego «Messaggio»); l'icona, la chevron e la X stanno al centro della frase.
 *
 * Senza [onClick] e' quello di sempre, un riquadro che dice una cosa. Con [onClick] **tutto il
 * messaggio e' un bersaglio**: cede sotto il dito come ogni superficie ([FluidCard]) e dice che si
 * puo' toccare con una freccia a destra, perche' un avviso toccabile senza un segno e' una
 * promessa che nessuno scopre. Pampa Store si era fatto una riga di lista con un pannello suo per
 * averlo, e aveva scritto perche': riscrivere a mano la superficie, i colori del tono e il tocco
 * sono le tre cose che il design system esiste per non far riscrivere.
 *
 * @param onClick cosa succede toccando il messaggio. Dalla 3.0. Il ruolo per chi legge lo schermo
 *   diventa "pulsante".
 * @param action la parola di cio' che il tocco fa ("Apri le impostazioni", "Riprova"): una riga
 *   nel colore del tono sotto la frase. Conta solo con [onClick]: da sola non sarebbe cliccabile,
 *   quindi sarebbe una riga di testo che finge di esserlo. Dalla 3.0.
 * @param leading un'icona davanti al titolo, nella piastrella del tono ([FluidToneTile]): il segno
 *   che distingue un avviso da un errore senza leggere. Dalla 3.0. Senza [leading] c'e' l'icona di serie del tono
 *   (R39 · M-153, [statusIcon]); chi lo passa vede quello che passa, come prima.
 * @param onDismiss il tasto "Nascondi". Con [onClick] sostituisce la freccia: un messaggio che si
 *   puo' chiudere e toccare tiene la chiusura, che e' l'azione che non si puo' sbagliare.
 * @param glass il riquadro di vetro dove la pagina ha un canvas da attraversare, come [FluidCard] e
 *   `FluidListGroup` (3.0.1): era l'unico gruppo opaco su una pagina di vetro. Senza canvas, o sotto API 31,
 *   resta la superficie di sempre.
 * @param statusIcon l'icona di serie del tono quando [leading] e' nullo (R39 · M-153): l'informazione, l'avviso, l'errore
 *   e il successo ne hanno una, nella piastrella del tono; `Neutral` e `Primary` nessuna. TalkBack legge il nome del tono
 *   («Avviso», «Errore»: [FluidToneStrings]) prima del titolo e della frase, cosi' un errore non si distingue da un avviso
 *   solo per il colore. Di serie accesa; `false` la spegne per chi vuole il messaggio com'era (solo testo).
 */
@Composable
fun FluidInlineMessage(
  message: String,
  modifier: Modifier = Modifier,
  title: String? = null,
  tone: FluidTone = FluidTone.Info,
  onDismiss: (() -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  action: String? = null,
  leading: (@Composable () -> Unit)? = null,
  glass: Boolean = false,
  statusIcon: Boolean = true,
) {
  val toneColor = toneColors(tone).onContainer
  val toneIcon = if (leading == null && statusIcon) fluidToneIcon(tone) else null
  val toneName = if (toneIcon != null) fluidToneStrings().nameOf(tone) else null
  FluidCard(
    modifier = if (onClick != null) modifier.semantics { role = Role.Button } else modifier,
    highlighted = tone != FluidTone.Neutral,
    onClick = onClick,
    glass = glass,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      // Senza titolo la frase puo' essere piu' bassa dell'icona e della X: si centrano l'una sulle altre.
      verticalAlignment = if (title == null) Alignment.CenterVertically else Alignment.Top,
    ) {
      if (leading != null) {
        FluidToneTile(tone = tone, content = leading)
      } else if (toneIcon != null) {
        FluidToneTile(tone = tone) { FluidIcon(imageVector = toneIcon, contentDescription = toneName, size = 19.dp) }
      }
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (title != null) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = toneColor,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onClick != null && !action.isNullOrBlank()) {
          Text(
            text = action,
            style = MaterialTheme.typography.labelLarge,
            color = toneColor,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
      when {
        onDismiss != null -> IconButton(onClick = onDismiss) {
          FluidIcon(FluidIcons.Close, contentDescription = LocalFluidLabels.current.hide)
        }
        onClick != null -> FluidIcon(
          imageVector = FluidIcons.ChevronRight,
          contentDescription = null,
          modifier = Modifier
            .size(18.dp)
            .align(Alignment.CenterVertically),
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        )
      }
    }
  }
}

/** La firma della R38, senza `statusIcon`: resta nel bytecode per chi è già compilato contro la R38. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidInlineMessage(
  message: String,
  modifier: Modifier = Modifier,
  title: String? = null,
  tone: FluidTone = FluidTone.Info,
  onDismiss: (() -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  action: String? = null,
  leading: (@Composable () -> Unit)? = null,
  glass: Boolean = false,
) = FluidInlineMessage(
  message = message,
  modifier = modifier,
  title = title,
  tone = tone,
  onDismiss = onDismiss,
  onClick = onClick,
  action = action,
  leading = leading,
  glass = glass,
  statusIcon = true,
)

fun SyncStatus.lastSyncLabel(
  nowEpochMillis: Long = System.currentTimeMillis(),
  /**
   * Le frasi, nella lingua dell'app (3.0.4). Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]):
   * italiane su un telefono italiano, inglesi su tutti gli altri. I composable passano `LocalFluidLabels.current.sync`.
   */
  strings: FluidSyncStrings = FluidSyncStrings.of(FluidLanguage.current),
  /**
   * F8.53 (M-63) · La Locale della data dopo il primo giorno: in italiano «24/11 14:32» come prima, nelle altre lingue la
   * data e l'ora brevi della Locale («11/24/26, 2:32 PM» in en-US, «24/11/2026, 14:32» in en-GB). Di serie quella della
   * lingua del processo; i composable passano `fluidFormatLocale()`.
   */
  locale: Locale = FluidLanguage.current.formatLocale(Locale.getDefault()),
): String {
  if (state == SyncState.SYNCING) return strings.inProgress
  val last = lastSuccessfulSyncEpochMillis ?: return strings.never
  val ageMillis = (nowEpochMillis - last).coerceAtLeast(0L)
  val minute = 60_000L
  val hour = 60 * minute
  val day = 24 * hour
  return when {
    ageMillis < minute -> strings.justNow
    ageMillis < hour -> strings.minutesAgo((ageMillis / minute).toInt())
    ageMillis < day -> strings.hoursAgo((ageMillis / hour).toInt())
    else -> strings.updatedOn(lastSyncDateFormatter(locale).format(Instant.ofEpochMilli(last)))
  }
}

/**
 * Il pulsante a pillola di prima, sotto il nome che le app già chiamano.
 *
 * Era una `AssistChip` di Material con i colori del contenitore secondario: l'unica pillola
 * dell'interfaccia che non cresceva sotto il dito, non seguiva le molle di [FluidMotion] e non
 * aveva la sagoma continua. Adesso è un [FluidChip] non selezionato: stessa etichetta, stesso
 * `onClick`, stesso `modifier`, e il resto lo decide il design system.
 *
 * Cosa si vede cambiare: la pillola è quella di [FluidChip] — una velatura neutra al posto del
 * contenitore secondario, e alta almeno 48 dp (la `AssistChip` ne disegnava 32 dentro un bersaglio
 * da 48) — e l'etichetta sta su una riga sola. Un'azione che prima era un chip colorato diventa un
 * chip quieto: se l'azione deve spiccare, è un [FluidButton] (`Tinted`).
 *
 * Deprecata e non cancellata (la rimozione è prevista per la 3.0).
 */
@Deprecated(
  message = "Era una AssistChip di Material; adesso è un FluidChip di azione. Usa FluidChip con selectable = false " +
    "(o FluidButton con stile Tinted, se l'azione deve spiccare).",
  replaceWith = ReplaceWith(
    "FluidChip(label = label, selected = false, onClick = onClick, modifier = modifier, selectable = false)",
    "dev.antigravity.fluidengine.ui.fluid.FluidChip",
  ),
)
@Composable
fun FluidQuickAction(
  label: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  FluidChip(
    label = label,
    selected = false,
    onClick = onClick,
    modifier = modifier,
    selectable = false,
  )
}

/**
 * La data dell'ultima sincronizzazione dopo il primo giorno. In italiano «24/11 14:32», come sempre; nelle altre lingue
 * (F8.53, M-63: prima era `dd/MM HH:mm` anche in inglese) la data e l'ora brevi della Locale, con le cifre e l'ordine suoi.
 * `java.time` e non le ICU di Android: solo cifre, nessun nome di mese, e gira uguale nelle prove sulla JVM.
 */
private fun lastSyncDateFormatter(locale: Locale): DateTimeFormatter =
  if (locale.language == FluidLanguage.Italian.tag) {
    DateTimeFormatter.ofPattern("dd/MM HH:mm", locale)
  } else {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
  }.withZone(ZoneId.systemDefault())

/**
 * Where a piece sits inside a list that had to be cut up. See [FluidListGroup].
 *
 * Una lista raggruppata vuole essere **un** pannello, ma un pannello e' un `GraphicsLayer` e un
 * layer e' una texture: oltre il tetto la registrazione torna vuota e il pannello disegna nero, e
 * tutto quello che ci sta dentro si compone nel singolo fotogramma in cui il pannello entra. Per
 * questo una sezione lunga viene tagliata in piu' pannelli — e sono due fatti sulla macchina.
 *
 * Non devono diventare fatti sul disegno. Un mese di comunicazioni e' una lista sola; una giuntura
 * che cade fra due voci dello stesso giorno si legge come un errore, perche' dal lato di chi guarda
 * lo e': nei dati, li', non cambia niente. Quindi i pezzi arrotondano solo gli angoli che sono
 * davvero l'inizio e la fine, e chi li emette richiude il vuoto in mezzo.
 */
/**
 * Quanto ritaglia un lato aperto di [FluidListGroup], e quanto devono sovrapporsi due pezzi.
 *
 * E' lo spessore che serve a togliere di mezzo il bordo speculare del vetro senza mangiare niente
 * che si veda: il bordo e' 0.8 dp piu' la propria sfocatura.
 */
val FluidGroupOpenEdge: Dp = 2.dp

enum class FluidGroupSegment {
  /** Tutta la lista sta in un pannello: arrotonda tutto. */
  Whole,

  /** Apre la lista: arrotonda solo in alto. */
  First,

  /** Ne' inizio ne' fine: nessun angolo tondo. */
  Middle,

  /** Chiude la lista: arrotonda solo in basso. */
  Last,
}

/**
 * A grouped list: rows share one rounded container, the way an inset-grouped table view does.
 *
 * The container clips, so a row's press highlight is trimmed to the group's corners instead of
 * painting a square patch over them.
 */
@Composable
fun FluidListGroup(
  modifier: Modifier = Modifier,
  /**
   * See [fluidContentGlass]. This is *the* place the material belongs on a list: one pane for the
   * whole group, whatever number of rows it happens to hold.
   */
  glass: Boolean = false,
  /**
   * Quale pezzo di una lista piu' lunga e' questo, quando la lista era troppo lunga per un pannello.
   *
   * Lascialo [FluidGroupSegment.Whole] a meno che tu non sia il codice che taglia: un gruppo che
   * arrotonda solo due angoli per qualunque altro motivo e' un gruppo che sembrera' rotto il giorno
   * in cui la lista sopra o sotto cambia lunghezza.
   */
  segment: FluidGroupSegment = FluidGroupSegment.Whole,
  content: @Composable ColumnScope.() -> Unit,
) {
  val radius = FluidRadius.Group
  val shape = when (segment) {
    FluidGroupSegment.Whole -> ContinuousCornerShape(radius)
    FluidGroupSegment.First -> ContinuousCornerShape(topStart = radius, topEnd = radius)
    FluidGroupSegment.Middle -> ContinuousCornerShape()
    FluidGroupSegment.Last -> ContinuousCornerShape(bottomEnd = radius, bottomStart = radius)
  }
  // Un lato aperto non porta bordo.
  //
  // Togliere gli angoli e chiudere il vuoto non bastava: il vetro disegna il proprio bordo
  // speculare tutto intorno alla sagoma, quindi due pezzi a filo mettevano due bordi uno contro
  // l'altro e la giuntura tornava a vedersi — misurata, una banda BIANCA di sei pixel dove un
  // separatore normale e' una riga scura di uno. Il bordo pero' non e' un parametro: e' dentro il
  // materiale. Quello che si puo' fare dall'esterno e' non farlo arrivare allo schermo, ritagliando
  // il lato aperto di [FluidGroupOpenEdge]. Costano due dp di riempimento della prima o dell'ultima
  // riga, che nessuno vede, e chi taglia la lista li riassorbe sovrapponendo i pezzi.
  val openTop = segment == FluidGroupSegment.Middle || segment == FluidGroupSegment.Last
  val openBottom = segment == FluidGroupSegment.Middle || segment == FluidGroupSegment.First
  val trimPx = with(LocalDensity.current) { FluidGroupOpenEdge.toPx() }
  val onGlass = contentGlassAvailable(glass)
  val contextPress = remember { FluidListContextPress() }
  val fill = if (onGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow
  val cornerClip = segment != FluidGroupSegment.Middle && contextPress.active && fill != MaterialTheme.colorScheme.surface
  val parentSwipeGroup = LocalFluidSwipeGroup.current
  val swipeGroup = parentSwipeGroup ?: remember { FluidSwipeGroup() }
  Surface(
    // Surface already clips its children to [shape]. A second clip created another large offscreen
    // layer for the whole group, which was especially expensive for long catalog lists.
    modifier = modifier
      .fillMaxWidth()
      .then(
        if (!openTop && !openBottom) {
          Modifier
        } else {
          Modifier.drawWithContent {
            val top = if (openTop) trimPx else 0f
            val bottom = size.height - if (openBottom) trimPx else 0f
            clipRect(left = 0f, top = top, right = size.width, bottom = bottom) {
              this@drawWithContent.drawContent()
            }
          }
        },
      )
      .fluidContentGlass(glass, shape)
      // F7.37 · Il fondo della forma continua lo disegna il gruppo; la `Surface` ritaglia col rettangolo arrotondato
      // della GPU ([fluidClipShape]): col path continuo ogni titolo, icona e separatore del gruppo era una maschera della
      // CPU a ogni fotogramma in cui la pagina si ridisegna.
      .background(fill, shape)
      .then(if (cornerClip) Modifier.clipListCorners(shape, radius) else Modifier),
    shape = if (cornerClip) RectangleShape else shape.fluidClipShape,
    color = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    // Le righe dicono dove comincia il loro testo, i separatori del gruppo lo leggono (F6.6).
    val textInsets = remember { FluidListTextInsets() }
    val backdropScope = fluidContainerBackdropScope(
      onGlass = onGlass,
      canvasBackdrop = LocalFluidCanvasBackdrop.current,
      glassBackdrop = LocalGlassBackdrop.current,
    )
    CompositionLocalProvider(
      LocalListContextPress provides contextPress,
      LocalFluidListTextInsets provides textInsets,
      LocalFluidSwipeGroup provides swipeGroup,
      LocalFluidCanvasIsGlass provides backdropScope.canvasIsGlass,
      LocalFluidCanvasBackdrop provides backdropScope.canvasBackdrop,
      LocalGlassBackdrop provides backdropScope.glassBackdrop,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().then(
          if (parentSwipeGroup == null) Modifier.observeFluidSwipeGroup(swipeGroup) else Modifier,
        ),
        content = content,
      )
    }
  }
}

/**
 * Nel centro della lista la clip continua copre ogni pixel, ma Ganesh può comunque calcolare una
 * maschera per ciascun titolo e divisore. Il centro e gli angoli usano la stessa display list;
 * solo negli angoli serve rigiocarla sotto la clip nativa originale. Le regioni rettangolari
 * sono disgiunte, quindi anche la luce additiva si compone una volta sul fondale originale.
 */
internal fun Modifier.clipListCorners(shape: ContinuousCornerShape, radius: Dp): Modifier = drawWithCache {
  val outline = shape.createOutline(size, layoutDirection, this)
  val ink = obtainGraphicsLayer()
  val clipped = obtainGraphicsLayer().apply {
    setOutline(outline)
    clip = true
  }
  // Il raccordo continuo occupa al massimo (1 + smoothing) raggi su ciascun lato.
  // Includiamo l'antialias nel tratto nativo ed evitiamo regioni sovrapposte nei gruppi bassi.
  val extent = kotlin.math.ceil(radius.toPx() * (1f + shape.smoothing)) + 2f
  val w = size.width
  val h = size.height
  val partition = outline is Outline.Generic && w > extent * 2 && h > extent * 2
  // A metà dei due lati il segmento fra gli estremi del raccordo è già dentro il contorno convesso.
  val half = kotlin.math.ceil(extent / 2) + 1f
  val rim = if (partition) buildList {
    for ((width, height) in listOf(extent to half, half to extent)) {
      for (x in listOf(0f, w - width)) for (y in listOf(0f, h - height)) {
        add(Rect(x, y, x + width, y + height))
      }
    }
  } else emptyList()
  var rimRecorded = false
  onDrawWithContent {
    ink.record { this@onDrawWithContent.drawContent() }
    GlassFrameDiagnostics.event("menu.group.record", ink)
    if (!rimRecorded) {
      clipped.record {
        if (partition) {
          val canvas = drawContext.canvas
          canvas.clipRect(Rect(0f, extent, w, h - extent), ClipOp.Difference)
          canvas.clipRect(Rect(extent, 0f, w - extent, h), ClipOp.Difference)
          canvas.clipRect(Rect(half, half, w - half, h - half), ClipOp.Difference)
        }
        drawLayer(ink)
      }
      rimRecorded = true
    }
    if (partition) {
      val canvas = drawContext.canvas
      canvas.save()
      try {
        canvas.clipRect(Rect(Offset.Zero, size))
        for (box in rim) canvas.clipRect(box, ClipOp.Difference)
        drawLayer(ink)
      } finally {
        canvas.restore()
      }
    }
    drawLayer(clipped)
  }
}

/**
 * Separator between rows of a group, inset so it starts where the row's text does.
 *
 * **Dove comincia il testo** (4.0, F6.6). In Apple il separatore parte sotto la prima lettera della riga, non sotto
 * l'icona (sessione 269 di WWDC26, f32206: separatori a x = 190 px, testo a 191). Prima qui partiva sempre a 16 dp, cioe'
 * sotto la piastrella di una riga con l'icona. Ora, dentro un [FluidListGroup], legge il rientro che le
 * [FluidListRow] del gruppo dichiarano: 16 dp senza icona, 64 con la piastrella (16 + 32 + 16), la misura vera con un
 * `leading` dell'app. Righe diverse nello stesso gruppo: vince il rientro piu' piccolo, cioe' il separatore non
 * comincia mai a destra del testo di una riga. Fuori da un gruppo, o con righe che non sono [FluidListRow], resta 16.
 */
@Composable
fun FluidListDivider(modifier: Modifier = Modifier) {
  val start = LocalFluidListTextInsets.current?.startDp ?: FluidListDividerInsetDp
  HorizontalDivider(
    modifier = modifier.padding(start = start.dp),
    thickness = FluidListDividerThickness,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = FluidListDividerAlpha),
  )
}

/** Il separatore di una lista: 0,5 dp (lo spessore di Apple su ogni schermo), `onSurface` al 10%. */
internal val FluidListDividerThickness: Dp = 0.5.dp
internal const val FluidListDividerAlpha = 0.10f

/** Il rientro di serie del separatore e del testo di una riga senza icona: 16 dp (il margine di `ListItem`). */
internal const val FluidListDividerInsetDp = 16f

/** Fra l'icona di una riga e il suo testo: 16 dp (`ListItem` di Material, `LeadingContentEndPadding`). */
internal const val FluidListLeadingGapDp = 16f

/** Fra il testo di una riga e il suo contenuto finale: 16 dp (`ListItem` di Material, `TrailingContentStartPadding`). */
internal const val FluidListTrailingGapDp = 16f

/**
 * Dove comincia il testo di una riga, in dp dal suo bordo d'inizio: 16 senza icona, 16 + icona + 16 con l'icona. Nullo
 * se l'icona c'e' ma non e' ancora misurata.
 */
internal fun fluidListRowTextStartDp(hasLeading: Boolean, leadingWidthDp: Float): Float? = when {
  !hasLeading -> FluidListDividerInsetDp
  leadingWidthDp.isNaN() -> null
  else -> FluidListDividerInsetDp + leadingWidthDp + FluidListLeadingGapDp
}

/**
 * I rientri del testo delle righe di un gruppo: le [FluidListRow] li dichiarano, i separatori li leggono. Il valore e'
 * il piu' piccolo, cosi' in un gruppo misto il separatore non comincia mai a destra del testo di una riga.
 */
@Stable
internal class FluidListTextInsets {
  private val insets = mutableStateMapOf<Any, Float>()

  /** Il rientro piu' piccolo dichiarato, in dp; nullo se nessuna riga l'ha detto. */
  val startDp: Float? get() = insets.values.minOrNull()

  fun report(key: Any, dp: Float) {
    if (insets[key] != dp) insets[key] = dp
  }

  fun remove(key: Any) {
    insets.remove(key)
  }
}

private val LocalListContextPress = staticCompositionLocalOf<FluidListContextPress?> { null }

/** I rientri del gruppo in cui sta una riga. */
internal val LocalFluidListTextInsets = staticCompositionLocalOf<FluidListTextInsets?> { null }


@Composable
fun FluidListRow(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
  trailingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) {
  FluidListRow(
    title = AnnotatedString(title),
    subtitle = subtitle,
    modifier = modifier,
    eyebrow = eyebrow,
    meta = meta,
    tone = tone,
    badge = badge,
    labels = labels,
    titleMaxLines = titleMaxLines,
    leading = leading,
    onClick = onClick,
    onLongClick = onLongClick,
    contextActions = contextActions,
    animatePress = animatePress,
    animateContent = animateContent,
    selected = selected,
    disclosure = disclosure,
    leadingTile = leadingTile,
    subtitleMaxLines = subtitleMaxLines,
    customActions = customActions,
    leadingAlignment = leadingAlignment,
    trailingAlignment = trailingAlignment,
  )
}

/**
 * La riga di un gruppo, con un titolo che puo' portare stili propri — per esempio le parole che
 * sono cambiate dall'ultima volta.
 */
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
  trailingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) {
  FluidListRow(
    title = title,
    subtitle = AnnotatedString(subtitle),
    modifier = modifier,
    eyebrow = eyebrow,
    meta = meta,
    tone = tone,
    badge = badge,
    labels = labels,
    titleMaxLines = titleMaxLines,
    leading = leading,
    onClick = onClick,
    onLongClick = onLongClick,
    contextActions = contextActions,
    animatePress = animatePress,
    animateContent = animateContent,
    selected = selected,
    disclosure = disclosure,
    leadingTile = leadingTile,
    subtitleMaxLines = subtitleMaxLines,
    customActions = customActions,
    leadingAlignment = leadingAlignment,
    trailingAlignment = trailingAlignment,
  )
}

/**
 * La riga di un gruppo con titolo **e sottotitolo** che portano stili propri (F8.22): i risultati di una ricerca, con le
 * parole trovate in evidenza nel titolo e nel pezzo di testo (`engine-search`). Per il resto e' la stessa riga.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: AnnotatedString,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  /**
   * Quello che sta a destra, accanto alla freccia: un valore, un interruttore, un tasto. Prende la
   * sua larghezza per primo, quindi va tenuto stretto — per le pillole di stato c'e' [labels].
   */
  badge: (@Composable () -> Unit)? = null,
  /**
   * Le pillole di stato della riga ("Compito", "Nuova", "Firmata"). Stanno accanto al titolo quando
   * c'e' posto e vanno sotto quando ruberebbero la riga: nel [badge] due pillole e la freccia
   * lasciavano al titolo una colonna di sillabe.
   */
  labels: (@Composable () -> Unit)? = null,
  /** Oltre queste righe il titolo finisce con i puntini; il testo intero sta nel dettaglio. */
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  /**
   * Actions raised by a long press, in a menu anchored to this row.
   *
   * One parameter is the whole subscription: the row records its own picture, lifts it out of the
   * blurred page and hangs the menu off it. Prefer this to [onLongClick] — a long press that does
   * exactly one thing, and does not say which, is a gesture nobody discovers.
   */
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  /**
   * La riga e' quella mostrata accanto, in un elenco+dettaglio ([FluidListDetailScaffold]).
   *
   * Un velo dell'accento dietro la riga, come nella barra laterale: sullo schermo largo l'elenco
   * resta visibile mentre si legge, e senza un segno non si sa da che riga viene quello che si sta
   * leggendo.
   */
  selected: Boolean = false,
  /**
   * La freccia a destra, che dice «si apre una pagina». In un elenco+dettaglio non si apre niente:
   * la riga sceglie cosa mostrare accanto, e la freccia promettere un'altra cosa.
   */
  disclosure: Boolean = true,
  /**
   * [leading] sta nella piastrella del [tone] ([FluidToneTile]). Falso: sta com'e', e il colore della
   * piastrella lo sceglie l'app con un [FluidToneTile] suo - un colore per materia, per cartella, per
   * conto - che prima si ottenevano solo disegnando fuori dai limiti del contenuto, o mettendo una
   * piastrella dentro la piastrella. Dalla 3.0.
   */
  leadingTile: Boolean = true,
  /**
   * Oltre queste righe il sottotitolo finisce con i puntini (3.0.1): per un riassunto che sta in una riga
   * di elenco e ha il testo intero altrove (le note di una versione, il corpo di un messaggio).
   */
  subtitleMaxLines: Int = Int.MAX_VALUE,
  /**
   * Azioni personalizzate di TalkBack **sul nodo della riga** (Fase 1 di Pampa Mail): stella, archivia, seleziona,
   * le azioni di un chip o di un avatar toccabili. Per chi non vede, un controllo dentro la riga fusa e' una parola
   * nel nome e niente piu': l'azione deve stare qui, sul nodo che TalkBack legge, perche' messa su un discendente e'
   * irraggiungibile. Si sommano a quelle dello scorrimento di lato (`Modifier.fluidSwipeActions` nel [modifier]) e a
   * qualunque altra aggiunta con `Modifier.fluidAccessibilityActions`. Vuota (di serie): la riga di sempre, nodo per
   * nodo.
   */
  customActions: List<CustomAccessibilityAction> = emptyList(),
  /** Allinea [leading] in alto accanto al titolo con [Alignment.Top]. Di serie e' al centro della riga. */
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
  /** Allinea il contenuto finale ([badge] e freccia) in alto accanto al titolo con [Alignment.Top], simmetrico a [leadingAlignment]. Di serie e' al centro della riga. */
  trailingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) = FluidListRowLayout(
  title = title,
  subtitle = subtitle,
  modifier = modifier,
  eyebrow = eyebrow,
  meta = meta,
  tone = tone,
  badge = badge,
  labels = labels,
  titleMaxLines = titleMaxLines,
  leading = leading,
  onClick = onClick,
  onLongClick = onLongClick,
  contextActions = contextActions,
  animatePress = animatePress,
  animateContent = animateContent,
  selected = selected,
  disclosure = disclosure,
  leadingTile = leadingTile,
  subtitleMaxLines = subtitleMaxLines,
  customActions = customActions,
  leadingAlignment = leadingAlignment,
  trailingAlignment = trailingAlignment,
)

// Firme JVM delle righe gia' compilate, inclusi i parametri di default.
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = Alignment.CenterVertically,
  trailingAlignment = Alignment.CenterVertically,
)

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = Alignment.CenterVertically,
  trailingAlignment = Alignment.CenterVertically,
)

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: AnnotatedString,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = Alignment.CenterVertically,
  trailingAlignment = Alignment.CenterVertically,
)

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = leadingAlignment,
  trailingAlignment = Alignment.CenterVertically,
)

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = leadingAlignment,
  trailingAlignment = Alignment.CenterVertically,
)

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidListRow(
  title: AnnotatedString,
  subtitle: AnnotatedString,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) = FluidListRow(
  title, subtitle, modifier, eyebrow, meta, tone, badge, labels, titleMaxLines, leading, onClick, onLongClick,
  contextActions, animatePress, animateContent, selected, disclosure, leadingTile, subtitleMaxLines, customActions,
  leadingAlignment = leadingAlignment,
  trailingAlignment = Alignment.CenterVertically,
)

/**
 * Il testo di una [FluidListRow] (sopratitolo, titolo, sottotitolo) messo tutto nel titolo del `ListItem` di Material
 * (F8.109, M-112). Material classifica la riga «a una, due o tre righe» guardando i suoi slot, e a tre righe mette
 * icona, freccia e badge in alto invece che a meta': qui il `ListItem` vede solo il titolo, quindi una riga «a una
 * riga», e centra sempre icona e freccia sull'altezza della riga, come iOS.
 *
 * Il resto lo rifa' questo blocco con le regole di Material 1.5 (`ListItemMeasurePolicy`), cosi' a una e due righe la
 * riga resta identica al pixel: «tre righe» se c'e' il sopratitolo insieme al sottotitolo o se il sottotitolo va a capo
 * (la prima e l'ultima linea di base diverse), «due» con uno dei due; l'altezza minima e' 56, 72 o 88 dp e il margine
 * sopra e sotto 8 dp, 12 a tre righe; a una e due righe il testo sta a meta', a tre righe in alto. Il `ListItem` intorno
 * aggiunge i suoi 8 dp sopra e sotto: il blocco chiede il resto. Nel testo fuso per TalkBack l'ordine resta quello di
 * Material (titolo, sopratitolo, sottotitolo), perche' i figli sono composti in quest'ordine.
 *
 * Il sottotitolo prende lo stile e il colore che gli dava Material (`bodyMedium`, `onSurfaceVariant`), per chi mette
 * qualcosa sotto senza dire come scriverlo.
 */
@Composable
internal fun FluidListRowTextBlock(
  headline: @Composable () -> Unit,
  overline: (@Composable () -> Unit)?,
  supporting: (@Composable () -> Unit)?,
  leading: (@Composable () -> Unit)?,
  leadingAlignment: Alignment.Vertical,
  trailing: (@Composable () -> Unit)? = null,
  trailingAlignment: Alignment.Vertical = Alignment.CenterVertically,
) {
  val supportingColor = MaterialTheme.colorScheme.onSurfaceVariant
  val supportingStyle = MaterialTheme.typography.bodyMedium
  Layout(
    contents = listOf(
      headline,
      overline ?: {},
      if (supporting == null) {
        {}
      } else {
        {
          CompositionLocalProvider(
            LocalContentColor provides supportingColor,
            LocalTextStyle provides LocalTextStyle.current.merge(supportingStyle),
            content = supporting,
          )
        }
      },
      {
        if (leading != null) {
          Box(Modifier.padding(end = FluidListLeadingGapDp.dp)) { leading() }
        }
      },
      {
        if (trailing != null) {
          Box(Modifier.padding(start = FluidListTrailingGapDp.dp)) { trailing() }
        }
      },
    ),
  ) { (headlineMeasurables, overlineMeasurables, supportingMeasurables, leadingMeasurables, trailingMeasurables), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val leadingPlaceable = leadingMeasurables.firstOrNull()?.measure(loose)
    val textStart = leadingPlaceable?.width ?: 0
    val trailingPlaceable = trailingMeasurables.firstOrNull()?.measure(loose.offset(horizontal = -textStart))
    val trailingWidth = trailingPlaceable?.width ?: 0
    val textConstraints = loose.offset(horizontal = -(textStart + trailingWidth))
    val headlinePlaceable = headlineMeasurables.firstOrNull()?.measure(textConstraints)
    val overlinePlaceable = overlineMeasurables.firstOrNull()?.measure(textConstraints)
    val supportingPlaceable = supportingMeasurables.firstOrNull()?.measure(textConstraints)
    val layout = fluidListRowTextLayout(
      headlineHeight = headlinePlaceable?.height ?: 0,
      overlineHeight = overlinePlaceable?.height ?: 0,
      supportingHeight = supportingPlaceable?.height ?: 0,
      hasOverline = overlinePlaceable != null,
      hasSupporting = supportingPlaceable != null,
      supportingMultiline = supportingPlaceable != null &&
        supportingPlaceable[FirstBaseline] != supportingPlaceable[LastBaseline],
      outerPadding = (FluidListItemVerticalPadding * 2).roundToPx(),
      threeLinePadding = (FluidListItemThreeLineVerticalPadding * 2).roundToPx(),
      threeLineTop = FluidListItemThreeLineVerticalPadding.roundToPx(),
      twoLineMinHeight = FluidListItemTwoLineMinHeight.roundToPx(),
      threeLineMinHeight = FluidListItemThreeLineMinHeight.roundToPx(),
    )
    val textWidth = maxOf(
      headlinePlaceable?.width ?: 0,
      overlinePlaceable?.width ?: 0,
      supportingPlaceable?.width ?: 0,
    )
    val width = if (trailingPlaceable != null && constraints.hasBoundedWidth) {
      constraints.maxWidth
    } else {
      (textStart + textWidth + trailingWidth).coerceIn(constraints.minWidth, constraints.maxWidth)
    }
    val textHeight = layout.height.coerceIn(constraints.minHeight, constraints.maxHeight)
    val height = maxOf(textHeight, leadingPlaceable?.height ?: 0, trailingPlaceable?.height ?: 0)
    val textTop = layout.textTop + Alignment.CenterVertically.align(textHeight, height)
    val titleTop = textTop + (overlinePlaceable?.height ?: 0)
    layout(width, height) {
      overlinePlaceable?.placeRelative(textStart, textTop)
      headlinePlaceable?.placeRelative(textStart, titleTop)
      supportingPlaceable?.placeRelative(textStart, titleTop + (headlinePlaceable?.height ?: 0))
      leadingPlaceable?.let {
        it.placeRelative(0, fluidListRowAlignedSlotY(titleTop, height, it.height, leadingAlignment))
      }
      trailingPlaceable?.let {
        it.placeRelative(width - it.width, fluidListRowAlignedSlotY(titleTop, height, it.height, trailingAlignment))
      }
    }
  }
}

/** Posizione verticale di uno slot laterale ([leadingAlignment] / [trailingAlignment]) rispetto al titolo e alla riga. */
internal fun fluidListRowAlignedSlotY(
  titleTop: Int,
  rowHeight: Int,
  slotHeight: Int,
  alignment: Alignment.Vertical,
): Int {
  val top = titleTop.coerceIn(0, (rowHeight - slotHeight).coerceAtLeast(0))
  return top + alignment.align(slotHeight, (rowHeight - top).coerceAtLeast(0))
}

/** L'altezza del blocco di testo di una riga e dove comincia il testo dentro di lui (F8.109). */
internal data class FluidListRowTextLayout(val height: Int, val textTop: Int)

/**
 * Le misure di Material per il testo di una riga, rifatte per un blocco che sta nel titolo di un `ListItem` «a una riga»
 * (F8.109). [outerPadding] e' quello che il `ListItem` mette da se' sopra e sotto (2 × 8 dp, in pixel); il blocco chiede
 * il resto, cosi' la riga ha l'altezza e il testo la posizione che Material darebbe con gli slot separati.
 */
internal fun fluidListRowTextLayout(
  headlineHeight: Int,
  overlineHeight: Int,
  supportingHeight: Int,
  hasOverline: Boolean,
  hasSupporting: Boolean,
  supportingMultiline: Boolean,
  outerPadding: Int,
  threeLinePadding: Int,
  threeLineTop: Int,
  twoLineMinHeight: Int,
  threeLineMinHeight: Int,
): FluidListRowTextLayout {
  val text = headlineHeight + overlineHeight + supportingHeight
  return when {
    (hasOverline && hasSupporting) || supportingMultiline -> {
      // Material: riga alta max(88 dp, testo + 2 × 12 dp), testo a 12 dp dal bordo. Il `ListItem` intorno centra il
      // blocco, che quindi comincia a meta' dei suoi 2 × 8 dp.
      val height = maxOf(text + threeLinePadding - outerPadding, threeLineMinHeight - outerPadding)
      FluidListRowTextLayout(height = height, textTop = threeLineTop - Alignment.CenterVertically.align(0, outerPadding))
    }
    hasOverline || hasSupporting -> {
      // Material: riga alta max(72 dp, testo + 2 × 8 dp), testo a meta' della riga.
      val height = maxOf(text, twoLineMinHeight - outerPadding)
      val row = height + outerPadding
      FluidListRowTextLayout(
        height = height,
        textTop = Alignment.CenterVertically.align(text, row) - Alignment.CenterVertically.align(height, row),
      )
    }
    else -> FluidListRowTextLayout(height = text, textTop = 0)
  }
}

/** I margini e le altezze minime del `ListItem` di Material 1.5 (`ListItemKt`, `ListTokens`), per [FluidListRowTextBlock]. */
internal val FluidListItemVerticalPadding: Dp = 8.dp
internal val FluidListItemThreeLineVerticalPadding: Dp = 12.dp
internal val FluidListItemTwoLineMinHeight: Dp = 72.dp
internal val FluidListItemThreeLineMinHeight: Dp = 88.dp

/**
 * La riga di [FluidListRow], con in più [below]: F8.99 (FY-30) · qualcosa **sotto il sottotitolo, dentro la riga** (il
 * collegamento «Impostazioni di Soloist ›» di una funzione sperimentale accesa), allineato al testo. Interno: per l'app la
 * riga resta quella pubblica, senza parametri nuovi.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FluidListRowLayout(
  title: AnnotatedString,
  subtitle: AnnotatedString,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  animatePress: Boolean = true,
  animateContent: Boolean = false,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  leadingAlignment: Alignment.Vertical = Alignment.CenterVertically,
  trailingAlignment: Alignment.Vertical = Alignment.CenterVertically,
  below: (@Composable () -> Unit)? = null,
) {
  val colors = toneColors(tone)
  // Dove comincia il testo, per il separatore del gruppo (F6.6). Con la piastrella si sa gia'; un `leading` dell'app si
  // misura.
  val textInsets = LocalFluidListTextInsets.current
  var leadingWidthDp by remember { mutableFloatStateOf(Float.NaN) }
  if (textInsets != null) {
    val insetKey = remember { Any() }
    val textStart = fluidListRowTextStartDp(
      hasLeading = leading != null,
      leadingWidthDp = if (leadingTile) FluidToneTileSize.value else leadingWidthDp,
    )
    SideEffect { if (textStart != null) textInsets.report(insetKey, textStart) else textInsets.remove(insetKey) }
    DisposableEffect(textInsets, insetKey) { onDispose { textInsets.remove(insetKey) } }
  }
  val selectionWash by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = FluidSelectionWashAlpha) else Color.Transparent,
    animationSpec = FluidMotion.crossFade(),
    label = "fluidListRowSelection",
  )
  // The menu has to be raised from the row's *own* long-press. A separate long-press detector next
  // to a `combinedClickable` never fires — the click handler consumes the gesture first — which is
  // why the controller and the gesture are two things in the engine rather than one modifier.
  val contextMenu = contextActions?.let { rememberFluidContextMenu(it) }
  val group = LocalListContextPress.current
  // La sonda identifica i disegni Compose delle sorelle quando è attiva la diagnostica verbosa. Nel copione Note sono cinque.
  val measuredSibling = if (GlassFrameDiagnostics.enabled && group != null && contextMenu == null) remember { Any() } else null
  val haptics = LocalFluidHaptics.current
  val leadingContent: (@Composable () -> Unit)? = leading?.let { content ->
    {
      if (leadingTile) {
        FluidToneTile(tone = tone, content = content)
      } else if (textInsets != null) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(modifier = Modifier.onSizeChanged { size -> leadingWidthDp = size.width / density.density }) { content() }
      } else {
        content()
      }
    }
  }
  // Fuori dal centro, il leading si misura con il titolo per seguire la sua posizione. Conserva lo
  // stile dello slot di partenza di Material, anche se ora e' composto dentro il suo headline.
  val leadingWithText: (@Composable () -> Unit)? =
    if (leadingAlignment != Alignment.CenterVertically && leadingContent != null) {
      val leadingColor = MaterialTheme.colorScheme.onSurfaceVariant
      val leadingStyle = LocalTextStyle.current
      val alignedContent: @Composable () -> Unit = {
        CompositionLocalProvider(
          LocalContentColor provides leadingColor,
          LocalTextStyle provides leadingStyle,
          content = leadingContent,
        )
      }
      alignedContent
    } else null
  val trailingContentSlot: (@Composable () -> Unit)? = if (badge != null || (onClick != null && disclosure)) {
    {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        badge?.invoke()
        if (onClick != null && disclosure) {
          // The disclosure chevron is the one affordance that tells a row apart from a label
          // without needing colour, weight or a border to do it.
          FluidIcon(
            imageVector = FluidIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
          )
        }
      }
    }
  } else {
    null
  }
  val trailingWithText: (@Composable () -> Unit)? =
    if (trailingAlignment != Alignment.CenterVertically && trailingContentSlot != null) {
      val trailingColor = MaterialTheme.colorScheme.onSurfaceVariant
      val trailingStyle = MaterialTheme.typography.labelSmall
      val alignedContent: @Composable () -> Unit = {
        CompositionLocalProvider(
          LocalContentColor provides trailingColor,
          LocalTextStyle provides trailingStyle,
          content = trailingContentSlot,
        )
      }
      alignedContent
    } else null
  // **Un nodo solo, per costruzione.** Il modificatore della riga (il clic, il ruolo, lo stato, la tinta) sta sul
  // `ListItem` stesso e non su un contenitore sopra di lui. Il `ListItem` di Material fonde da sé la propria
  // semantica, e Compose non fonde dentro un nodo che fonde un figlio che a sua volta fonde: con un `clickable` su un
  // contenitore la riga erano due nodi, uno col clic, il ruolo e lo stato ma senza nome, e uno col nome ma senza
  // clic (`FluidMatrixTest`). Sullo stesso nodo ci sono insieme il nome (titolo, sottotitolo, pillole, badge), il
  // ruolo, lo stato e il clic.
  ListItem(
    modifier = modifier
      .fillMaxWidth()
      .then(
        if (animateContent) {
          Modifier.animateContentSize(animationSpec = FluidMotion.intSize())
        } else {
          Modifier
        },
      )
      .then(
        if (contextMenu != null) Modifier.contextMenuAnchor(contextMenu, listRow = true, group = group) else Modifier,
      )
      .drawBehind {
        if (measuredSibling != null) GlassFrameDiagnostics.event("menu.group.sibling", measuredSibling)
        if (selectionWash.alpha > 0f) drawRect(selectionWash)
      }
      .semantics { if (selected) this.selected = true }
      .fluidAccessibilityActions(customActions)
      // A row inside a grouped list tints instead of scaling: shrinking one row of a stack breaks
      // the group's silhouette and is what made the previous treatment look unsettled.
      .fluidRowPressable(
        onClick = onClick,
        onLongClick = if (contextMenu != null) {
          {
            // Un momento, un colpo (3.0): Open se il menu si apre — e il dito passa al menu, che si
            // sceglie trascinando e rilasciando — altrimenti il click lungo dell'app col suo
            // GestureStart. Prima suonavano GestureStart qui e Open nel menu.
            if (contextMenu.open()) {
              haptics.play(FluidHapticEvent.Open)
            } else if (onLongClick != null) {
              haptics.play(FluidHapticEvent.GestureStart)
              onLongClick()
            }
          }
        } else {
          onLongClick
        },
        animateFeedback = animatePress,
        longClickHaptic = if (contextMenu != null) null else FluidHapticEvent.GestureStart,
        // Una riga che apre qualcosa e' un pulsante per chi non la vede: il ruolo sta sul nodo del
        // `ListItem`, che ha gia' il nome fuso, insieme al clic e allo stato.
        role = if (onClick != null) Role.Button else null,
      ),
    // Rows in a group share one background. Tinting individual rows by tone turned a tidy group
    // into a patchwork of coloured blocks; the tone now lives on the icon tile and the eyebrow,
    // where it labels the row instead of shouting over it.
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    // **Icona e freccia centrate di serie anche su tre righe** (F8.109, M-112 di Pampa Mail). Il `ListItem` di Material, quando
    // la riga diventa «a tre righe» (sopratitolo e sottotitolo, o un sottotitolo che va a capo), mette in alto icona,
    // freccia e badge; iOS li tiene centrati sull'altezza della cella (Impostazioni, Mail, `UIListContentConfiguration`:
    // la posizione dell'immagine non si sceglie, e la freccia sta sempre a meta'). Sopratitolo, titolo e sottotitolo
    // stanno quindi tutti nel titolo di Material, che vede una riga «a una riga» e centra icona e freccia; le misure e le
    // posizioni del testo di Material (altezze minime 72 e 88 dp, margini 8 e 12 dp) le rifa' [FluidListRowTextBlock].
    // Con una o due righe la riga e' identica al pixel; con tre cambia solo dove stanno icona, freccia e badge.
    headlineContent = {
      FluidListRowTextBlock(
        headline = { FluidRowHeadline(title = title, maxLines = titleMaxLines, labels = labels) },
        leading = leadingWithText,
        leadingAlignment = leadingAlignment,
        trailing = trailingWithText,
        trailingAlignment = trailingAlignment,
        overline = eyebrow?.let {
          {
            Text(
              text = it,
              color = colors.onContainer,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
        },
    // Un sottotitolo vuoto non e' una riga vuota: occupava comunque l'altezza di una riga di
    // testo, e una voce con solo il titolo sembrava avere un buco sotto.
    supporting = if (subtitle.isBlank() && meta.isNullOrBlank() && below == null) null else {
      {
      Column(verticalArrangement = Arrangement.spacedBy(FluidListRowSupportingGap)) {
        if (subtitle.isNotBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = subtitleMaxLines,
            overflow = TextOverflow.Ellipsis,
          )
        }
        meta?.takeIf { it.isNotBlank() }?.let {
          Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        below?.invoke()
      }
      }
    },
      )
    },
    leadingContent = if (leadingWithText == null) leadingContent else null,
    trailingContent = if (trailingWithText == null) trailingContentSlot else null,
  )
}

/**
 * Quanto dell'accento sta nel **velo di un elemento scelto**: il dodici per cento. Lo disegnano uguale `FluidListRow`
 * (`selected`), `FluidFileRow` e `FluidFileTile` (F8.80, E-53 di Pampa Archive), così una lista di file e una lista qualunque
 * si vedono uguali; un'app che disegna un elemento suo scelto lo usa per essere uguale anche lei:
 * `MaterialTheme.colorScheme.primary.copy(alpha = FluidSelectionWashAlpha)`.
 */
const val FluidSelectionWashAlpha: Float = 0.12f

/**
 * Lo spazio fra il sottotitolo, la riga `meta` e quello che sta sotto (F8.99b: il collegamento di una funzione sperimentale
 * se lo prende come parte del suo bersaglio, perché è vuoto).
 */
internal val FluidListRowSupportingGap: Dp = 4.dp

/** Il lato della piastrella di un'icona ([FluidToneTile]): il contenuto sta in 19 dp al centro. */
val FluidToneTileSize: Dp = 32.dp

/** Quanto del colore del tono sta nel velo della piastrella: il sedici per cento. */
internal const val FluidToneTileVeilAlpha = 0.16f

/**
 * The rounded, filled square an icon sits in at the head of a list row.
 *
 * Carrying the row's tone here rather than on the row's background is what keeps a grouped list
 * looking like one object: the colour identifies the row without breaking the group into blocks.
 *
 * Pubblica dalla 3.0 (era `ToneIconTile`, privata): [FluidListRow] la usa da sola per il suo
 * `leading`, ma un'app che mette un'icona colorata fuori da una riga - in una card, in un messaggio,
 * in una lista tutta sua - se la riscriveva, e se la riscriveva di 30 dp, con un velo diverso e
 * i colori del tono mappati a mano. Questa e' la forma con un tono dell'engine; per un colore
 * qualunque c'e' l'altra, [FluidToneTile] con `color`.
 *
 * @param size il lato; il raggio dell'angolo e il contenuto scalano con lui (di serie [FluidToneTileSize]).
 */
@Composable
fun FluidToneTile(
  tone: FluidTone,
  modifier: Modifier = Modifier,
  size: Dp = FluidToneTileSize,
  content: @Composable () -> Unit,
) {
  val colors = toneColors(tone)
  FluidToneTile(
    color = colors.content,
    modifier = modifier,
    size = size,
    content = content,
  )
}

/**
 * La piastrella con un colore qualunque: l'icona (e il testo, via `LocalContentColor`) nel [color],
 * e dietro un velo.
 *
 * E' il caso di chi ha un colore per cosa - una materia, una cartella, un conto - e non un tono
 * dell'engine: la regola resta quella di una riga ben fatta, **il colore sta sulla piastrella e mai
 * sullo sfondo**. Il [veil] e' separato dal [color] perche' non sempre sono lo stesso colore: una
 * materia ha un riempimento e un inchiostro per l'icona scelti per leggersi l'uno sull'altro, e il
 * sedici per cento dell'inchiostro non e' il suo riempimento.
 *
 * @param color il colore dell'icona.
 * @param veil il velo dietro l'icona; di serie [color] al 16%, come la piastrella di un tono.
 * @param size il lato; il raggio dell'angolo e il contenuto scalano con lui.
 */
@Composable
fun FluidToneTile(
  color: Color,
  modifier: Modifier = Modifier,
  size: Dp = FluidToneTileSize,
  veil: Color = color.copy(alpha = FluidToneTileVeilAlpha),
  content: @Composable () -> Unit,
) {
  // Il raggio e il contenuto seguono il lato: 10 dp e 19 dp a 32, che e' la piastrella di una riga,
  // e la stessa forma a qualunque taglia (un 10 dp fisso su una piastrella da 56 e' un quadrato).
  val scale = size / FluidToneTileSize
  Box(
    modifier = modifier
      .size(size)
      .background(veil, ContinuousCornerShape(FluidRadius.Small * scale)),
    contentAlignment = Alignment.Center,
  ) {
    CompositionLocalProvider(LocalContentColor provides color) {
      Box(modifier = Modifier.size(19.dp * scale)) { content() }
    }
  }
}

private data class ToneColors(
  val container: Color,
  val content: Color,
  val onContainer: Color,
)

/**
 * I colori dei toni dei componenti di questo file: li legge da [fluidToneColor] (R39 · M-157), che e' il posto pubblico dove
 * nascono. Il lato (chiaro, scuro, AMOLED) lo decide il tema, non il sistema: l'app puo' forzare Light, Dark o AMOLED
 * indipendentemente dal tema del telefono, e un'app che dipinge un'immagine dietro le pagine lascia `background`
 * trasparente (luminanza zero: "scuro" ovunque, e il tema chiaro prendeva contenitori scuri con testo chiaro).
 */
@Composable
private fun toneColors(tone: FluidTone): ToneColors {
  val colors = fluidToneColor(tone)
  return ToneColors(colors.container, colors.color, colors.onContainer)
}

/**
 * La scheda in evidenza di prima: un titolo, una frase e un'icona su un contenitore tinto.
 *
 * È una `Surface` di Material con l'angolo `extraLarge`, cioè circolare — una violazione della
 * prima regola del design system dentro il design system. Disegna un riquadro tinto e nient'altro:
 * niente tono che segua la sezione, niente motivo, niente dati, e l'icona di default è un cappello
 * da laureato — un'idea di dominio che l'engine non dovrebbe avere.
 *
 * Deprecata e non cancellata (la rimozione è prevista per la 3.0). Non c'è una sostituzione a una
 * riga, perché le due strade che la rimpiazzano non hanno la stessa forma:
 *
 *  - dove la scheda apre una schermata piena di dati, è [dev.antigravity.fluidengine.ui.fluid.FluidHero]
 *    (tono, motivo, un valore in primo piano, fatti di contorno, azione);
 *  - dove serviva solo un riquadro che dica una cosa, è [FluidCard] con `highlighted = true` e il
 *    testo dentro, con l'angolo continuo e la pressione dell'engine.
 */
@Deprecated(
  message = "Surface di Material con l'angolo circolare e un'icona di default da scuola. Usa FluidHero " +
    "(schermata piena di dati: tono, motivo, valore) oppure FluidCard(highlighted = true) per un " +
    "riquadro che dice una cosa.",
  level = DeprecationLevel.WARNING,
)
@Composable
fun FluidHeroCard(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.primaryContainer,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(20.dp),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      trailing?.invoke() ?: FluidIcon(
        imageVector = FluidIcons.School,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

@Composable
fun FluidSectionTitle(
  eyebrow: String,
  title: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = eyebrow.uppercase(),
      style = MaterialTheme.typography.labelLarge,
      // R7-C3 (M-107): come FluidAccentLabel, dentro una card l'accento letto sul suo fondo.
      color = fluidAccentTextHere(),
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onBackground,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
fun FluidStatChip(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  val fill = MaterialTheme.colorScheme.surfaceContainerHigh
  Box(
    modifier = modifier
      .background(fill, ContinuousCornerShape(FluidRadius.Card))
      .fluidClip(ContinuousCornerShape(FluidRadius.Card)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      // R7-C3 (M-107 di Pampa Mail): l'etichetta nell'accento letto sul fondo del chip. In scuro il Blu di serie faceva
      // 3,9:1 su `surfaceContainerHigh`, in chiaro l'Arancio e il Verde 1,9:1.
      val primary = MaterialTheme.colorScheme.primary
      val labelInk = remember(primary, fill) { fluidAccentTextOn(primary, fill) }
      Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = labelInk,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

/**
 * Uno stato vuoto: dice **perche'** non c'e' niente e cosa si puo' fare.
 *
 * @param detail la frase sotto il titolo. Facoltativa (R39 · FY-76): senza (o vuota, o di soli spazi) la riga non si
 *   disegna e non lascia lo spazio che le era riservato: un titolo che dice tutto non ha bisogno di una seconda frase.
 * @param illustration un disegno sopra il titolo: un'icona grande, un vettoriale, qualunque cosa
 *   l'app abbia per riconoscere quella schermata vuota. Dalla 3.0. MyCloud si era scritto una
 *   vista tutta sua per averlo, e l'engine non puo' decidere cosa disegnare (non conosce il
 *   dominio) ma puo' dargli un posto: con l'illustrazione la colonna si centra, come un
 *   disegno si aspetta, e prende un po' piu' di aria; senza, e' quella di sempre, allineata a
 *   sinistra come una riga. L'illustrazione eredita un colore quieto (`onSurfaceVariant`) e
 *   non e' letta da TalkBack: e' decorazione, il titolo dice tutto.
 *
 * Per centrare il testo **senza** illustrazione (R39 · FY-76) c'e' l'overload con `centered`
 * (`FluidEmptyState(title, detail, modifier, centered = true)`). Non e' un parametro in coda a questo, di proposito:
 * l'ultimo parametro di questa funzione e' la lambda dell'[illustration], e chi la passa come lambda finale
 * (`FluidEmptyState(t, d) { Icon(…) }`) l'avrebbe vista finire su un `centered` che non e' una lambda, e la chiamata
 * non compilerebbe piu'. Qui le chiamate di prima restano quelle di prima, byte per byte.
 */
@Composable
fun FluidEmptyState(
  title: String,
  detail: String? = null,
  modifier: Modifier = Modifier,
  illustration: (@Composable () -> Unit)? = null,
) {
  FluidEmptyStateContent(title, detail, modifier, illustration, centered = false, actionLabel = null, onAction = null)
}

/**
 * [FluidEmptyState] con la scelta di centrare il testo anche senza illustrazione (R39 · FY-76).
 *
 * @param centered il titolo, la frase e l'eventuale tasto stanno al centro della colonna invece che a sinistra, come
 *   quando c'e' un'illustrazione. Di serie falso: la colonna senza disegno e' allineata a sinistra come una riga. Con
 *   un'illustrazione la colonna e' centrata comunque, qualunque sia il valore. Cambia solo l'allineamento: il margine
 *   sopra e sotto resta quello della colonna senza disegno (12 dp), perche' un titolo centrato senza disegno e' ancora una
 *   riga e non una pagina vuota.
 *
 * Ha il suo overload, e non un parametro in coda a quello di prima, per la lambda finale: vedi [FluidEmptyState] con
 * `illustration`. `centered` sta prima dell'illustrazione, che resta l'ultima.
 */
@Composable
fun FluidEmptyState(
  title: String,
  detail: String? = null,
  modifier: Modifier = Modifier,
  centered: Boolean = false,
  illustration: (@Composable () -> Unit)? = null,
) {
  FluidEmptyStateContent(title, detail, modifier, illustration, centered, actionLabel = null, onAction = null)
}

/**
 * Uno stato vuoto o d'errore **con un'azione**: «Riprova», «Aggiungi un account», «Collega». Un vuoto che dice
 * perche' ma non lascia fare niente costringe a cercare il tasto altrove, e lo stato d'errore e' il posto dove
 * l'utente lo cerca.
 *
 * Un overload e non due parametri in coda, di proposito: l'ultimo parametro di [FluidEmptyState] e' una lambda
 * (l'[illustration]), e chi la passa come lambda finale (`FluidEmptyState(t, d) { Icon(…) }`) l'avrebbe vista finire
 * su un `onAction` aggiunto dopo di lei, che non compila. Qui l'azione e' obbligatoria e l'illustrazione resta
 * l'ultima: la lambda finale continua a essere il disegno.
 *
 * Il tasto e' un [FluidButton] tinto, sotto il testo, allineato come il testo (al centro con l'illustrazione, a
 * sinistra senza), alto almeno 48 dp; a testo grande va a capo invece di tagliarsi. E' lui il controllo per
 * TalkBack, il titolo resta il titolo.
 *
 * [detail] e' facoltativo come nella forma senza azione (R39 · FY-76).
 */
@Composable
fun FluidEmptyState(
  title: String,
  detail: String? = null,
  actionLabel: String,
  onAction: () -> Unit,
  modifier: Modifier = Modifier,
  illustration: (@Composable () -> Unit)? = null,
) {
  FluidEmptyStateContent(title, detail, modifier, illustration, centered = false, actionLabel, onAction)
}

/**
 * [FluidEmptyState] con l'azione e la scelta di centrare il testo anche senza illustrazione (R39 · FY-76): `centered` come
 * nella forma senza azione, prima dell'illustrazione, che resta l'ultima.
 */
@Composable
fun FluidEmptyState(
  title: String,
  detail: String? = null,
  actionLabel: String,
  onAction: () -> Unit,
  modifier: Modifier = Modifier,
  centered: Boolean = false,
  illustration: (@Composable () -> Unit)? = null,
) {
  FluidEmptyStateContent(title, detail, modifier, illustration, centered, actionLabel, onAction)
}

/**
 * Il cuore di [FluidEmptyState] per gli stati pronti (F8.1, `FluidEmptyState(preset)`): lo stesso stato vuoto, con
 * un'azione che è un composable (il tasto con esito di «Riprova»).
 */
@Composable
internal fun FluidEmptyStateWithAction(
  title: String,
  detail: String?,
  modifier: Modifier,
  illustration: (@Composable () -> Unit)?,
  action: (@Composable () -> Unit)?,
) {
  FluidEmptyStateContent(title, detail, modifier, illustration, centered = false, actionLabel = null, onAction = null, actionSlot = action)
}

@Composable
private fun FluidEmptyStateContent(
  title: String,
  detail: String?,
  modifier: Modifier,
  illustration: (@Composable () -> Unit)?,
  centered: Boolean,
  actionLabel: String?,
  onAction: (() -> Unit)?,
  actionSlot: (@Composable () -> Unit)? = null,
) {
  // Con l'illustrazione la colonna e' centrata e prende piu' aria; senza, e' centrata solo se l'app lo chiede (`centered`).
  val illustrated = illustration != null
  val isCentered = illustrated || centered
  val textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = if (illustrated) 24.dp else 12.dp),
    horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (illustration != null) {
      Box(
        modifier = Modifier.padding(bottom = 12.dp).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
      ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
          illustration()
        }
      }
    }
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.SemiBold,
      textAlign = textAlign,
    )
    if (!detail.isNullOrBlank()) {
      Text(
        text = detail,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
      )
    }
    if (actionLabel != null && onAction != null) {
      FluidButton(
        text = actionLabel,
        onClick = onAction,
        modifier = Modifier.padding(top = 12.dp),
        style = dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle.Tinted,
      )
    }
    if (actionSlot != null) {
      Box(Modifier.padding(top = 12.dp)) { actionSlot() }
    }
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FluidLoading(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.primary,
) {
  FluidSpinner(
    modifier = modifier,
    size = 24.dp,
    color = color,
  )
}

/**
 * La riga semplice di prima, sotto il nome che le app già chiamano.
 *
 * Era una `ListItem` di Material scritta a mano, con una gerarchia sua — il «sottotitolo» *sopra* il
 * titolo, in tinta d'accento, e la frase sotto chiamata `supporting` — e una freccia di Material a
 * destra. Adesso è [FluidListRow], la riga di tutto il design system: stessa disposizione dei testi
 * (il vecchio `subtitle` è l'`eyebrow`, il vecchio `supporting` è il `subtitle`), stessa pressione a
 * tinta, stessa freccia, e `trailing` va nel `badge`.
 *
 * Una cosa resta come prima: un `trailing` proprio sostituisce la freccia, non le sta accanto.
 *
 * Cosa si vede cambiare: i testi prendono la tipografia di [FluidListRow] (la frase di sostegno è
 * `bodyMedium` e non più `bodySmall`), l'eyebrow ha la tinta del tono `Primary` invece dell'accento
 * pieno, e la freccia è la chevron del design system. Fuori da un [FluidListGroup] resta una riga
 * sola, senza il contenitore, come prima.
 *
 * Deprecata e non cancellata (la rimozione è prevista per la 3.0).
 */
@Deprecated(
  message = "Era una ListItem di Material con una gerarchia sua; adesso è una FluidListRow. Usa " +
    "FluidListRow (il vecchio subtitle è l'eyebrow, il vecchio supporting è il subtitle).",
  replaceWith = ReplaceWith(
    "FluidListRow(title = title, subtitle = supporting ?: \"\", modifier = modifier, " +
      "eyebrow = subtitle, tone = FluidTone.Primary, badge = trailing, onClick = onClick)",
    "dev.antigravity.fluidengine.ui.theme.FluidListRow",
    "dev.antigravity.fluidengine.ui.theme.FluidTone",
  ),
)
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidListItem(
  title: String,
  subtitle: String,
  supporting: String? = null,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  FluidListRow(
    title = title,
    subtitle = supporting.orEmpty(),
    modifier = modifier,
    eyebrow = subtitle,
    // L'eyebrow di una riga prende il colore del tono, e il tono di una riga senza icona non ha altro
    // da colorare: Primary tiene la linea in cima all'accento, com'era.
    tone = FluidTone.Primary,
    badge = trailing,
    // Un `trailing` proprio sostituiva la freccia; nella riga nuova il badge le sta accanto.
    disclosure = trailing == null,
    onClick = onClick,
  )
}
