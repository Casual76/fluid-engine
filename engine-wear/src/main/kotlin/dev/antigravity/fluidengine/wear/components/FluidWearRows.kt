package dev.antigravity.fluidengine.wear.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.minimumInteractiveComponentSize
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureLabels
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowDown
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowUp
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.wear.glass.FluidWearGlass
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

/**
 * A row of a watch list: a cover or an icon, a title, maybe a line under it.
 *
 * No container, on purpose. A Wear list is a column of things on black, and boxing every row turns
 * a 200 dp circle into a stack of grey slabs. The row answers a press with the design system's
 * scale, and the leading tile carries the shape so the eye still finds an edge.
 *
 * @param leading the 40 dp tile at the start: a cover, an icon tile. Clipped to a continuous corner.
 * @param selected null per una riga normale. Passa true o false per una scelta. Se selezionata,
 *   la riga prende l’accento e mostra una spunta quando manca [trailing].
 * @param role ruolo di una riga toccabile. Per una scelta esclusiva usa [Role.RadioButton].
 * @param titleMaxLines numero massimo di righe del titolo, due di serie.
 * @param subtitleMaxLines massimo di righe del sottotitolo, una di serie.
 * @param detail se presente, il tocco apre e richiude questo testo senza tagli. [onClick], se fornito,
 *   riceve anche quel tocco. TalkBack ha le azioni Espandi e Comprimi e legge lo stato della riga.
 */
@Composable
fun FluidWearListRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable RowScope.() -> Unit)? = null,
  selected: Boolean? = null,
  subtitleMaxLines: Int = 1,
  detail: String? = null,
  role: Role = Role.Button,
  titleMaxLines: Int = 2,
) {
  require(titleMaxLines > 0 && subtitleMaxLines > 0)
  val expanded = if (detail.isNullOrBlank()) null else rememberSaveable(title, detail) { mutableStateOf(false) }
  val open = expanded?.value == true
  val labels = if (expanded != null) FluidDisclosureLabels.of(fluidLanguage()) else null
  val click: (() -> Unit)? = if (expanded == null) onClick else {
    {
      expanded.value = !expanded.value
      onClick?.invoke()
    }
  }
  Row(
    modifier = modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {
        if (selected != null) this.selected = selected
        if (labels != null && expanded != null) {
          stateDescription = if (open) labels.expanded else labels.collapsed
          if (open) collapse(labels.collapse) { expanded.value = false; true }
          else expand(labels.expand) { expanded.value = true; true }
        }
      }
      .then(if (click != null || onLongClick != null) Modifier.fluidPressable(click, onLongClick, role = role) else Modifier)
      .padding(vertical = RowVerticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(RowGap),
  ) {
    if (leading != null && LocalDensity.current.fontScale < WearIconFontScaleLimit) {
      Box(
        modifier = Modifier
          .size(FluidWearDimens.RowArtwork)
          .clip(ContinuousCornerShape(FluidRadius.Small)),
        contentAlignment = Alignment.Center,
      ) { leading() }
    }
    BoxWithConstraints(modifier = Modifier.weight(1f)) {
      val fittedTitleStyle = rememberWearFittedTextStyle(title, MaterialTheme.typography.titleMedium, constraints.maxWidth)
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = title,
          style = fittedTitleStyle,
          color = if (selected == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
          maxLines = titleMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrEmpty()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = subtitleMaxLines,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (open && detail != null) {
          Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
      }
    }
    when {
      trailing != null -> trailing.invoke(this)
      selected == true -> Icon(
        imageVector = SelectedCheck,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(FluidWearDimens.IconSmall),
      )
      expanded != null -> Icon(
        imageVector = if (open) FluidIcons.KeyboardArrowUp else FluidIcons.KeyboardArrowDown,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(FluidWearDimens.IconSmall),
      )
    }
  }
}

/** Dal 150% di testo le righe riservano la larghezza della tessera alle parole. */
internal const val WearIconFontScaleLimit = 1.5f

@Deprecated("Firma precedente alla selezione facoltativa", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWearListRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable RowScope.() -> Unit)? = null,
  selected: Boolean = false,
  subtitleMaxLines: Int = 1,
  detail: String? = null,
) = FluidWearListRow(title, modifier, subtitle, onClick, onLongClick, leading, trailing,
  selected.takeIf { it }, subtitleMaxLines, detail)

@Deprecated("Firma precedente al dettaglio espandibile", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWearListRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable RowScope.() -> Unit)? = null,
  selected: Boolean = false,
) = FluidWearListRow(title, modifier, subtitle, onClick, onLongClick, leading, trailing, selected.takeIf { it }, 1, null)

/** A plain check mark, drawn here so the engine needs no icon set. */
private val SelectedCheck: ImageVector by lazy {
  ImageVector.Builder(
    name = "FluidSelectedCheck",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  ).apply {
    addPath(
      pathData = PathParser().parsePathString("M4.5,12.5 L9.5,17.5 L19.5,6.5").toNodes(),
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 2.4f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    )
  }.build()
}

/**
 * A pill of glass with an icon and an optional label: the Search and Library buttons at the top of
 * a watch home.
 *
 * Control glass over whatever [backdrop] it is given — on a black page that is an empty backdrop,
 * and the pill shows its rim, its film and its touch light, which is the material without anything
 * to bend. Put it over a picture and the same pill refracts it. Since 2.11.0 it is the watch's one
 * glass ([FluidWearGlass.pageTint], no dispersion) rather than the phone's control film.
 *
 * @param grip di chi e' il dito quando la pagina sotto vuole scorrere: della pillola
 *   ([FluidPressGrip.HoldsFinger], di serie) o della pagina ([FluidPressGrip.YieldsToScroll], per una
 *   pillola dentro un pager o una riga che scorre). Dalla 3.0.
 */
@Composable
fun FluidWearPill(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = rememberEmptyGlassBackdrop(),
  label: String? = null,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  icon: @Composable () -> Unit,
) {
  // One press for the glass and the click, as on the phone's glass buttons (2.11.0): the pill grows
  // and lights up on the timeline the tap is confirmed on, instead of the glass swelling while the
  // label inside it shrank on a clock of its own.
  val press = rememberFluidPressState(FluidPressFeedback.Expand)
  Row(
    modifier = modifier
      // Il gesto abbraccia anche i 2 dp trasparenti sopra e sotto il vetro.
      .fluidPressable(onClick = onClick, pressState = press, grip = grip)
      .minimumInteractiveComponentSize()
      .height(FluidWearDimens.PillHeight)
      .glassControlSurface(
        backdrop = backdrop,
        shape = FluidCapsuleShape,
        tint = FluidWearGlass.pageTint(),
        optics = FluidWearGlass.WideOptics,
        pressState = press,
      )
      .padding(horizontal = PillPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(RowGap, Alignment.CenterHorizontally),
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      icon()
      if (label != null) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
    }
  }
}

private val RowVerticalPadding = 6.dp
private val RowGap = 10.dp
private val PillPadding = 16.dp
