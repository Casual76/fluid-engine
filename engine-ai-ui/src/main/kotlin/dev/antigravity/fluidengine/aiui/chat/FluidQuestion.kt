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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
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

  @Composable
  fun colors(): FluidBubbleColors = with(MaterialTheme.colorScheme) { FluidBubbleColors(primaryContainer, onPrimaryContainer) }

  @Composable
  fun neutralColors(): FluidBubbleColors = with(MaterialTheme.colorScheme) { FluidBubbleColors(surfaceContainerHigh, onSurface) }
}

@Composable
private fun Modifier.questionSurface(glass: Boolean, shape: Shape, color: Color): Modifier {
  val canvas = LocalFluidCanvasBackdrop.current
  if (!glass || canvas == null || Build.VERSION.SDK_INT < 31) return background(color, shape)
  // Una pellicola colorata sopra il fondale della pagina. Il testo non partecipa alla trasparenza.
  val tint = GlassTint(overlay = color.copy(alpha = 0.88f), fallback = color, hairline = Color.Transparent)
  return glassSurface(canvas, tint.forSystemContrast(), shape, role = GlassRole.Content)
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
) {
  val card = style == FluidMessageStyle.Card
  val menu = rememberFluidContextMenu(
    actions = { actions.map { FluidContextAction(it.label, it.icon, onClick = it.onClick) } },
    previewShape = if (card) null else shape,
  )
  val talkBack = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } } + extraAccessibilityActions
  val ink = if (card) MaterialTheme.colorScheme.onSurface else colors.content
  val body = MaterialTheme.typography.bodyLarge
  val options = remember(links) { FluidMarkdownOptions(softBreak = "\n", links = links, lightweight = true) }
  val md = if (markdown) {
    val base = FluidMarkdownDefaults.style(textColor = ink, mutedColor = ink)
    base.copy(linkColor = ink, markerColor = ink, quoteBar = ink, code = base.code.copy(color = MaterialTheme.colorScheme.onSurface))
  } else null
  var expanded by rememberSaveable(messageKey ?: text) { mutableStateOf(false) }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion

  @Composable
  fun Question(base: Modifier) {
    BoxWithConstraints(base) {
      val padding = if (card) 0.dp else 16.dp
      val density = LocalDensity.current
      val width = (constraints.maxWidth - with(density) { padding.roundToPx() * 2 }).coerceAtLeast(1)
      val measurer = if (collapse != null) rememberTextMeasurer() else null
      val preview = remember(text, collapse, width, density, measurer, md, options, body, onLinkClick) {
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
        if (rows.lineCount <= collapse.previewLines) return@remember flat
        // Text(maxLines) da solo lascia bersagli di link anche sotto il ritaglio. Elimina
        // anche i link che attraversano il taglio, tenendo leggibile la parte dell'etichetta.
        val end = rows.getLineEnd(collapse.previewLines - 1, visibleEnd = true)
        flat.flatMapAnnotations { range ->
          if (range.item is LinkAnnotation && range.end > end) emptyList() else listOf(range)
        }.subSequence(0, end)
      }
      val canToggle = preview != null
      val toggle = if (canToggle) ({ expanded = !expanded }) else null
      val label = stringResource(if (expanded) R.string.fluid_question_hide else R.string.fluid_question_show)
      val state = stringResource(if (expanded) R.string.fluid_question_open else R.string.fluid_question_closed)
      val anchor = if (actions.isNotEmpty()) Modifier.fluidContextMenuAnchor(menu) else Modifier
      val interactive = anchor.fluidPressable(
        onClick = toggle, onLongClick = if (actions.isNotEmpty()) ({ menu.open() }) else null,
        pressedScale = 1f, haptic = null,
      ).semantics {
        if (toggle != null) {
          stateDescription = state
          customActions = talkBack + CustomAccessibilityAction(label) { toggle(); true }
        } else customActions = talkBack
      }
      val surface = if (card) interactive else interactive.questionSurface(glass, shape, colors.container)
        .padding(horizontal = padding, vertical = 12.dp)
      Column(surface) {
        Column(if (canToggle && !reduced) Modifier.animateContentSize(FluidMotion.snappy()) else Modifier) {
          when {
            canToggle && !expanded -> Text(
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
