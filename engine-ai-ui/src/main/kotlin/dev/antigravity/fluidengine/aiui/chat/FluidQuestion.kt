package dev.antigravity.fluidengine.aiui.chat

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.forSystemContrast
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.theme.FluidCard

/** La domanda si compatta oltre una delle due soglie. Null sul componente la lascia intera. */
@Immutable
data class FluidBubbleCollapse(val lines: Int = 6, val characters: Int = 400, val previewLines: Int = 3) {
  init { require(lines > 0 && characters > 0 && previewLines in 1..lines) }
}

/** Coppia del tema per la domanda, anche quando si usa una forma propria. */
@Immutable
data class FluidBubbleColors(val container: Color, val content: Color)

object FluidBubbleDefaults {
  /** Il raccordo più stretto sta sempre alla fine della riga, anche con una lingua RTL. */
  val TailShape: Shape = ContinuousCornerShape(
    topStart = FluidRadius.Group, topEnd = FluidRadius.Group,
    bottomStart = FluidRadius.Group, bottomEnd = 6.dp,
  )

  /**
   * Il tag di prova della superficie della bolla (C-6b3), su [FluidUserBubble], [FluidQueuedBubble] e [FluidLiveBubble]:
   * il nodo che ha il fondo, la forma e il tocco, non la riga intera del `modifier`. Una prova lo trova con
   * `onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag)`; nella carta è la colonna della domanda.
   */
  const val SurfaceTestTag: String = "FluidBubbleSurface"

  /** Quanto si stacca la bolla neutra: `colorScheme.onSurface` al 9,5% sopra il fondo della pagina. */
  const val NeutralTint: Float = 0.095f

  @Composable
  fun colors(): FluidBubbleColors = with(MaterialTheme.colorScheme) { FluidBubbleColors(primaryContainer, onPrimaryContainer) }

  /**
   * La coppia grigia di PampAI: `colorScheme.onSurface` al 9,5% ([NeutralTint]) sopra `colorScheme.background`, il fondo
   * della pagina, col testo in `colorScheme.onSurface`. È opaca e si stacca dalla pagina con lo stesso passo nei tre temi
   * (col tema di serie: chiaro #DBDBE2 a 1,21, scuro #232326 a 1,23, AMOLED #171717 a 1,17); il testo resta sopra 4,5:1.
   * Fino alla R38 era `surfaceContainerHigh`, che nel tema chiaro quasi non si vedeva (1,06).
   */
  @Composable
  fun neutralColors(): FluidBubbleColors = with(MaterialTheme.colorScheme) {
    FluidBubbleColors(onSurface.copy(alpha = NeutralTint).compositeOver(background), onSurface)
  }
}

/**
 * P-83 · La codina che sporge oltre l'angolo in basso dal lato di chi parla (la fine della riga, speculare in RTL),
 * sotto il raccordo stretto di [FluidBubbleDefaults.TailShape]. È dipinta nello spazio fra i messaggi: la misura e il
 * bersaglio del tocco della bolla restano quelli di prima.
 */
private fun Density.bubbleTailPath(size: Size, layoutDirection: LayoutDirection): Path {
  val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
  val edge = if (direction > 0) size.width else 0f
  fun x(inset: Float) = edge - direction * inset.dp.toPx()
  val bottom = size.height
  return Path().apply {
    moveTo(x(15f), bottom - 5.dp.toPx())
    lineTo(x(2f), bottom - 9.dp.toPx())
    cubicTo(x(3f), bottom - 3.dp.toPx(), x(2f), bottom, x(-1f), bottom + 4.dp.toPx())
    cubicTo(x(5f), bottom + 3.dp.toPx(), x(10f), bottom, x(15f), bottom - 5.dp.toPx())
    close()
  }
}

private fun Modifier.bubbleTail(tint: Color) = drawWithCache {
  val tail = bubbleTailPath(size, layoutDirection)
  onDrawBehind { drawPath(tail, tint) }
}

// Il ritaglio del menu comprende anche il tratto di coda dentro l’angolo della bolla.
private class QuestionPreviewShape(private val body: Shape) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val bubble = Path().apply { addOutline(body.createOutline(size, layoutDirection, density)) }
    return Outline.Generic(Path.combine(PathOperation.Union, bubble, density.bubbleTailPath(size, layoutDirection)))
  }
}

@Composable
private fun Modifier.questionSurface(glass: Boolean, shape: Shape, color: Color, tail: Boolean): Modifier {
  val canvas = LocalFluidCanvasBackdrop.current
  if (!glass || canvas == null || Build.VERSION.SDK_INT < 31) {
    return (if (tail) bubbleTail(color) else this).background(color, shape)
  }
  // Una pellicola colorata sopra il fondale della pagina. Il testo non partecipa alla trasparenza.
  val tint = GlassTint(overlay = color.copy(alpha = 0.88f), fallback = color, hairline = Color.Transparent).forSystemContrast()
  // La codina sta fuori dal vetro, che ritaglia alla forma: ha la tinta della pellicola sul fondo della pagina.
  return (if (tail) bubbleTail(tint.overlay) else this).glassSurface(canvas, tint, shape, role = GlassRole.Content)
}

@Composable
internal fun UserQuestion(
  text: String,
  modifier: Modifier,
  style: FluidMessageStyle,
  actions: List<FluidMessageAction>,
  extraAccessibilityActions: List<CustomAccessibilityAction>,
  leading: (@Composable () -> Unit)?,
  attachments: (@Composable ColumnScope.() -> Unit)?,
  below: (@Composable () -> Unit)?,
  strings: FluidChatStrings,
  glass: Boolean,
  maxWidthFraction: Float,
  markdown: Boolean,
  collapse: FluidBubbleCollapse?,
  shape: Shape,
  colors: FluidBubbleColors,
  onLinkClick: ((String) -> Unit)?,
  links: Boolean,
  messageKey: Any?,
  expanded: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
  tail: Boolean = false,
) {
  val card = style == FluidMessageStyle.Card
  val menu = rememberFluidContextMenu(
    actions = { actions.map { FluidContextAction(it.label, it.icon, onClick = it.onClick) } },
    previewShape = when {
      card -> null
      tail -> remember(shape) { QuestionPreviewShape(shape) }
      else -> shape
    },
  )
  val talkBack = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } } + extraAccessibilityActions
  val ink = if (card) MaterialTheme.colorScheme.onSurface else colors.content
  val body = MaterialTheme.typography.bodyLarge
  val options = remember(links) { FluidMarkdownOptions(softBreak = "\n", links = links, lightweight = true) }
  val md = if (markdown) {
    val base = FluidMarkdownDefaults.style(textColor = ink, mutedColor = ink)
    base.copy(linkColor = ink, markerColor = ink, quoteBar = ink, code = base.code.copy(color = MaterialTheme.colorScheme.onSurface))
  } else null
  // Lo stato è dell'app quando passa [expanded]; altrimenti lo salva la bolla, come fino alla R38.
  var saved by rememberSaveable(messageKey ?: text) { mutableStateOf(false) }
  val open = expanded ?: saved
  val setOpen: (Boolean) -> Unit = { value ->
    if (expanded == null) saved = value
    onExpandedChange?.invoke(value)
  }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion

  @Composable
  fun Question(base: Modifier) {
    BoxWithConstraints(base) {
      val padding = if (card) 0.dp else 16.dp
      val density = LocalDensity.current
      val width = (constraints.maxWidth - with(density) { padding.roundToPx() * 2 }).coerceAtLeast(1)
      val measurer = if (collapse != null) rememberTextMeasurer() else null
      val compact = remember(text, collapse, width, density, measurer, md, options, body, onLinkClick) {
        if (collapse == null || measurer == null) return@remember null
        val bounds = Constraints(maxWidth = width)
        val long = text.length > collapse.characters || if (md == null) {
          measurer.measure(text, body, maxLines = collapse.lines + 1, constraints = bounds).lineCount > collapse.lines
        } else {
          FluidMarkdownDefaults.exceedsLines(text, md, options, measurer, density, width, collapse.lines)
        }
        if (!long) return@remember null
        val flat = if (md == null) AnnotatedString(text) else FluidMarkdownDefaults.preview(text, md, options, onLinkClick)
        val rows = measurer.measure(flat, body, maxLines = collapse.previewLines + 1, constraints = bounds)
        if (rows.lineCount <= collapse.previewLines) return@remember CompactQuestion(flat, flat.text)
        // Text(maxLines) da solo lascia bersagli di link anche sotto il ritaglio. Elimina
        // anche i link che attraversano il taglio, tenendo leggibile la parte dell'etichetta.
        val end = rows.getLineEnd(collapse.previewLines - 1, visibleEnd = true)
        CompactQuestion(
          flat.flatMapAnnotations { range ->
            if (range.item is LinkAnnotation && range.end > end) emptyList() else listOf(range)
          }.subSequence(0, end),
          flat.text,
        )
      }
      val preview = compact?.preview
      val canToggle = preview != null
      val toggle = if (canToggle) ({ setOpen(!open) }) else null
      val label = stringResource(if (open) R.string.fluid_question_hide else R.string.fluid_question_show)
      val state = stringResource(if (open) R.string.fluid_question_open else R.string.fluid_question_closed)
      val anchor = if (actions.isNotEmpty()) Modifier.fluidContextMenuAnchor(menu) else Modifier
      // L'etichetta del tocco («Mostra tutto», «Mostra meno»), e a bolla compatta il testo intero per TalkBack,
      // che altrimenti leggerebbe solo l'anteprima.
      val labels = if (toggle == null) Modifier else Modifier.semantics {
        onClick(label = label) { toggle(); true }
        if (!open && compact != null) contentDescription = compact.full
      }
      val interactive = anchor.then(labels).fluidPressable(
        onClick = toggle, onLongClick = if (actions.isNotEmpty()) ({ menu.open() }) else null,
        pressedScale = 1f, haptic = null,
      ).semantics {
        if (toggle != null) {
          stateDescription = state
          customActions = talkBack + CustomAccessibilityAction(label) { toggle(); true }
        } else customActions = talkBack
      }.testTag(FluidBubbleDefaults.SurfaceTestTag)
      val surface = if (card) interactive else interactive.questionSurface(glass, shape, colors.container, tail)
        .padding(horizontal = padding, vertical = 12.dp)
      Column(surface) {
        Column(if (canToggle && !reduced) Modifier.animateContentSize(FluidMotion.snappy()) else Modifier) {
          when {
            canToggle && !open -> Text(
              preview!!, style = body, color = ink, maxLines = collapse!!.previewLines,
              modifier = Modifier.previewFade(),
            )
            md != null -> FluidMarkdown(text, options = options, style = md, onLinkClick = onLinkClick)
            else -> Text(text, style = body, color = ink, fontWeight = if (card) FontWeight.Medium else null)
          }
          if (canToggle) Text(label, style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(top = 4.dp))
        }
        attachments?.let {
          Spacer(Modifier.height(8.dp))
          CompositionLocalProvider(LocalContentColor provides ink) { it() }
        }
      }
    }
  }

  if (card) {
    FluidCard(modifier = modifier, glass = glass, animateContent = !reduced) {
      Text(strings.userLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(Modifier.height(4.dp))
      Question(Modifier.fillMaxWidth())
      below?.invoke()
    }
  } else {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubble = maxWidth * maxWidthFraction
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
          leading?.invoke()
          Question(Modifier.widthIn(max = maxBubble))
        }
      }
      below?.invoke()
    }
  }
}

/** L'anteprima della domanda compatta e il suo testo intero, in chiaro, per TalkBack. */
private class CompactQuestion(val preview: AnnotatedString, val full: String)

// La maschera appartiene alle sole tre righe, mai alla lastra, agli allegati o al tasto.
private fun Modifier.previewFade() = graphicsLayer {
  compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
  val mask = Brush.verticalGradient(0f to Color.Black, 0.68f to Color.Black, 1f to Color.Transparent)
  onDrawWithContent {
    drawContent()
    drawRect(mask, blendMode = BlendMode.DstIn)
  }
}
