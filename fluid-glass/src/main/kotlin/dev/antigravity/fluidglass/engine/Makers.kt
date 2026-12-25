package dev.antigravity.fluidglass.engine

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNested
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandLess
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandMore
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.Stage
import java.util.Collections
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** La misura: ferma, in corso, finita (nullo: nessun fotogramma). */
internal sealed interface Measure {
  data object Idle : Measure
  data object Running : Measure
  data class Done(val report: FrameReport?) : Measure
}

/** Quello che la parte per chi crea app si ricorda finche' si sta nella fine. */
@Stable
internal class MakersState {
  var tab by mutableIntStateOf(0)
  /** La famiglia aperta nell'elenco, per chiave. */
  var family by mutableStateOf<String?>(null)
  var imports by mutableStateOf(false)
  var measure: Measure by mutableStateOf(Measure.Idle)
}

/** Quanto si aspetta prima di ascoltare: il tasto premuto si sta ancora muovendo, e non e' quello che si misura. */
private const val SettleMillis = 400L
internal const val MeasureMillis = 2000L

/** Le quattro schede: un comando segmentato; col testo grande due file da due. */
@Composable
internal fun MakersTabs(stage: Stage, state: MakersState, modifier: Modifier = Modifier) {
  val names = listOf(
    stringResource(R.string.fine_tab_code), stringResource(R.string.fine_tab_install),
    stringResource(R.string.fine_tab_list), stringResource(R.string.fine_tab_measure),
  )
  // Il comando ha un pannello suo: sulla sabbia col tema scuro le parole chiare non si vedevano.
  if (!stage.largeText) Box(modifier.panel(RoundedCornerShape(percent = 50))) {
    FluidGlassNested {
      FluidSegmentedControl(listOf(0, 1, 2, 3), state.tab, { state.tab = it }, content = { option, selected -> SegmentWord(names[option], selected) }) { names[it] }
    }
  } else Column(modifier.panel(stage.round(28f)).padding(stage.dp(8f)), verticalArrangement = Arrangement.spacedBy(stage.dp(8f))) {
    for (row in listOf(listOf(0, 1), listOf(2, 3))) Row(horizontalArrangement = Arrangement.spacedBy(stage.dp(8f))) {
      for (i in row) FluidButton(
        names[i], { state.tab = i }, Modifier.weight(1f).semantics { selected = state.tab == i },
        style = if (state.tab == i) FluidButtonStyle.Tinted else FluidButtonStyle.Plain, fillWidth = true,
      )
    }
  }
}

/**
 * La parola di un segmento, disegnata e non scritta. Il comando compone ogni segmento due volte (la seconda e' la copia che legge la
 * goccia): con un testo vero la parola starebbe due volte nello stesso posto anche per chi legge lo schermo. Al lettore la dice il
 * segmento, che con un contenuto suo ha la descrizione.
 */
@Composable
private fun SegmentWord(text: String, selected: Boolean) {
  val measurer = rememberTextMeasurer()
  val style = MaterialTheme.typography.bodySmall.copy(
    color = MaterialTheme.colorScheme.onSurface, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
  )
  Box(
    Modifier.fillMaxSize().drawBehind {
      val room = (size.width - 8.dp.toPx()).roundToInt().coerceAtLeast(0)
      val word = measurer.measure(text, style, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = room))
      drawText(word, topLeft = Offset((size.width - word.size.width) / 2f, (size.height - word.size.height) / 2f))
    },
  )
}

/** Il pannello della scheda scelta. [bounded] e' vero con due colonne: l'altezza e' fissa e il contenuto scorre dentro. */
@Composable
internal fun MakersPanel(stage: Stage, data: FineData?, state: MakersState, bounded: Boolean, frames: (() -> FrameSource)?, modifier: Modifier = Modifier) {
  val inner = rememberScrollState()
  LaunchedEffect(state.tab) { inner.scrollTo(0) }
  Box(modifier.panel(stage.round(28f))) {
    Column(
      Modifier.fillMaxWidth()
        .then(if (bounded) Modifier.fadingBottom { inner.canScrollForward }.verticalScroll(inner) else Modifier)
        .padding(stage.dp(20f)),
    ) {
      when {
        data == null -> PanelText(stringResource(R.string.fine_list_missing), stage, 14.5f)
        state.tab == 0 -> CodeTab(stage, data, state)
        state.tab == 1 -> InstallTab(stage, data)
        state.tab == 2 -> ListTab(stage, data, state, bounded)
        else -> MeasureTab(stage, state, frames)
      }
    }
  }
}

// --- Codice

/** La scheda Codice: il frammento che compila insieme all'app, selezionabile, con Copia. Gli import si aprono a parte. */
@Composable
private fun CodeTab(stage: Stage, data: FineData, state: MakersState) {
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    PanelText(stringResource(R.string.fine_code_language), stage, 15f, weight = FontWeight.Bold)
    CopyButton { data.snippet }
  }
  val importLines = remember(data) { data.imports.lines().size }
  val toggle = if (state.imports) stringResource(R.string.fine_imports_hide) else stringResource(R.string.fine_imports_show, importLines)
  Box(Modifier.fillMaxWidth().heightIn(min = stage.dp(48f)).fluidPressable(onClick = { state.imports = !state.imports }, role = Role.Button), Alignment.CenterStart) {
    PanelText(toggle, stage, 13f, color = LocalContentColor.current.copy(alpha = .72f))
  }
  val dark = LocalContentColor.current.luminance() > .5f
  val text = remember(data, state.imports, dark) { highlight(if (state.imports) data.imports + "\n\n" + data.code else data.code, dark) }
  val described = stringResource(R.string.fine_code_a11y)
  val across = rememberScrollState()
  SelectionContainer {
    Box(Modifier.fillMaxWidth().fadingEnd { across.canScrollForward }.horizontalScroll(across)) {
      BasicText(
        text, Modifier.semantics { contentDescription = described + "\n" + text.text },
        TextStyle(LocalContentColor.current, stage.type(13f), fontFamily = FontFamily.Monospace, lineHeight = stage.type(19f)),
        softWrap = false,
      )
    }
  }
  PanelText(stringResource(R.string.fine_code_note), stage, 14f, Modifier.padding(top = stage.dp(16f)))
}

/** I colori del codice sul pannello chiaro e su quello scuro: tutti oltre 4,5:1 sul fondo del pannello. */
private val LightSyntax = listOf(Color(0xFFA3144E), Color(0xFF7A3E00), Color(0xFF1F6B1F), Color(0xFF6B2FA0), Color(0xFF0B4F8A))
private val DarkSyntax = listOf(Color(0xFFFF9DBB), Color(0xFFFFC27A), Color(0xFF9BE29B), Color(0xFFD3B8FF), Color(0xFF9DD0FF))
/** Parole chiave, stringhe, numeri, annotazioni, chiamate. */
private val Syntax = Regex("""(\b(?:import|fun|var|val|by|private)\b)|("[^"\n]*")|(\b\d+(?:\.\d+)?f?\b)|(@\w+)|(\b[A-Za-z]\w*(?=\())""")

internal fun highlight(code: String, dark: Boolean): AnnotatedString = buildAnnotatedString {
  append(code)
  val colors = if (dark) DarkSyntax else LightSyntax
  Syntax.findAll(code).forEach { match ->
    val group = (1..colors.size).firstOrNull { match.groups[it] != null } ?: return@forEach
    addStyle(SpanStyle(color = colors[group - 1]), match.range.first, match.range.last + 1)
  }
}

/** Copia negli appunti, e dice «Copiato» per un momento. */
@Composable
private fun CopyButton(text: () -> String) {
  val context = LocalContext.current
  var copied by remember { mutableStateOf(0) }
  LaunchedEffect(copied) { if (copied > 0) { delay(1800); copied = 0 } }
  FluidButton(
    stringResource(if (copied > 0) R.string.fine_copied else R.string.fine_copy),
    { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Fluid Glass", text())); copied++ },
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = FluidButtonStyle.Tinted,
  )
}

// --- Installa

@Composable
private fun InstallTab(stage: Stage, data: FineData) {
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    PanelText(stringResource(R.string.fine_install_add), stage, 15f, Modifier.weight(1f), FontWeight.Bold)
    CopyButton { data.cloneCommand + "\n" + data.wireCommand + "\n" }
  }
  Command(stage, data.cloneCommand)
  PanelText(stringResource(R.string.fine_install_wire), stage, 15f, Modifier.padding(top = stage.dp(14f)), FontWeight.Bold)
  Command(stage, data.wireCommand)
  PanelText(stringResource(R.string.fine_install_note), stage, 14f, Modifier.padding(top = stage.dp(10f), bottom = stage.dp(8f)))
  Fact(stage, stringResource(R.string.fine_fact_android), stringResource(R.string.fine_fact_android_value, data.minAndroid))
  Fact(stage, stringResource(R.string.fine_fact_ui), stringResource(R.string.fine_fact_ui_value))
  Fact(stage, stringResource(R.string.fine_fact_licence), stringResource(R.string.fine_fact_licence_value, data.licence))
  Fact(stage, stringResource(R.string.fine_fact_engine), data.version)
}

@Composable
private fun Command(stage: Stage, command: String) = SelectionContainer {
  BasicText(
    command, Modifier.padding(top = stage.dp(6f)),
    TextStyle(LocalContentColor.current, stage.type(13f), fontFamily = FontFamily.Monospace, lineHeight = stage.type(19f)),
  )
}

/** Una voce con il suo valore: affiancati, uno sotto l'altro col testo grande. */
@Composable
private fun Fact(stage: Stage, name: String, value: String) {
  val top = Modifier.padding(top = stage.dp(10f))
  if (stage.largeText) Column(top) { PanelText(name, stage, 14.5f, weight = FontWeight.Bold); PanelText(value, stage, 14.5f) }
  else Row(top, horizontalArrangement = Arrangement.spacedBy(stage.dp(12f))) {
    PanelText(name, stage, 14.5f, Modifier.weight(.32f), FontWeight.Bold)
    PanelText(value, stage, 14.5f, Modifier.weight(.68f))
  }
}

// --- Elenco

/** La famiglia in parole dell'app; una famiglia nuova che l'app non conosce ancora tiene il titolo del catalogo. */
internal fun familyName(key: String): Int? = when (key) {
  "schermata" -> R.string.fine_family_screens; "barre" -> R.string.fine_family_bars; "contenuto" -> R.string.fine_family_content
  "grafici" -> R.string.fine_family_charts; "condivisione" -> R.string.fine_family_sharing; "controlli" -> R.string.fine_family_controls
  "menu-modali" -> R.string.fine_family_menus; "prima-volta" -> R.string.fine_family_firstrun; "movimento" -> R.string.fine_family_motion
  "voice-glow" -> R.string.fine_family_voiceglow; "vetro" -> R.string.fine_family_glass; "impostazioni" -> R.string.fine_family_settings
  "tema" -> R.string.fine_family_theme; "fluid-physics" -> R.string.fine_family_physics; "pagine" -> R.string.fine_family_pages
  "tutorial" -> R.string.fine_family_tutorial; "contenuto-web" -> R.string.fine_family_web; "icone" -> R.string.fine_family_icons
  else -> null
}

/** Quante sono, e le famiglie che si aprono sui nomi. Il numero viene dal catalogo, a ogni build. */
@Composable
private fun ListTab(stage: Stage, data: FineData, state: MakersState, wide: Boolean) {
  PanelText(stringResource(R.string.fine_count, data.total, data.version), stage, 14.5f, Modifier.padding(bottom = stage.dp(8f)))
  if (wide) Row(horizontalArrangement = Arrangement.spacedBy(stage.dp(22f))) {
    val half = (data.families.size + 1) / 2
    for (part in listOf(data.families.take(half), data.families.drop(half))) Column(Modifier.weight(1f)) { part.forEach { FamilyRow(stage, it, state) } }
  } else data.families.forEach { FamilyRow(stage, it, state) }
}

@Composable
private fun FamilyRow(stage: Stage, family: FineData.Family, state: MakersState) {
  val name = familyName(family.key)?.let { stringResource(it) } ?: family.title
  val open = state.family == family.key
  val said = stringResource(R.string.fine_family_a11y, name, family.components.size)
  val how = stringResource(if (open) R.string.fine_open else R.string.fine_closed)
  Row(
    Modifier.fillMaxWidth().heightIn(min = stage.dp(48f))
      .fluidPressable(onClick = { state.family = if (open) null else family.key }, role = Role.Button)
      .clearAndSetSemantics {
        contentDescription = said; stateDescription = how
        onClick { state.family = if (open) null else family.key; true }
      },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    PanelText(name, stage, 15f, Modifier.weight(1f), FontWeight.SemiBold)
    PanelText(family.components.size.toString(), stage, 15f, Modifier.padding(end = stage.dp(8f)), FontWeight.Bold)
    FluidIcon(if (open) FluidIcons.ExpandLess else FluidIcons.ExpandMore, null, size = stage.dp(20f))
  }
  if (open) SelectionContainer {
    PanelText(family.components.joinToString(", "), stage, 13.5f, Modifier.padding(bottom = stage.dp(12f)))
  }
}

// --- Misura

/** «Samsung SM-X710»: il modello come lo dice Android, col costruttore davanti se non c'e' gia'. Non il nome che ha scelto la persona. */
internal fun deviceName(manufacturer: String = Build.MANUFACTURER, model: String = Build.MODEL): String =
  if (model.startsWith(manufacturer, ignoreCase = true)) model.replaceFirstChar { it.uppercase() }
  else manufacturer.replaceFirstChar { it.uppercase() } + " " + model

/**
 * Dice che cosa misura e su quale telefono; solo a richiesta ascolta i fotogrammi per due secondi. Durante la misura **non disegna niente di
 * suo**: conta quello che l'app disegna perche' la si muove. Ferma, non ne arriva nessuno, ed e' detto cosi'.
 */
@Composable
private fun MeasureTab(stage: Stage, state: MakersState, frames: (() -> FrameSource)?) {
  val view = LocalView.current
  val window = LocalActivity.current?.window
  val run = rememberCoroutineScope()
  val source = frames ?: window?.let { w -> { WindowFrames(w) } }
  PanelText(stringResource(R.string.fine_measure_about, deviceName()), stage, 14.5f)
  val measure = state.measure
  if (measure is Measure.Idle) PanelText(stringResource(R.string.fine_measure_hint), stage, 14f, Modifier.padding(top = stage.dp(8f)))
  if (measure is Measure.Running) PanelText(
    stringResource(R.string.fine_measuring), stage, 14f, Modifier.padding(top = stage.dp(8f)).semantics { liveRegion = LiveRegionMode.Polite }, FontWeight.Bold,
  )
  if (measure is Measure.Done) Report(stage, measure.report)
  FluidButton(
    stringResource(if (measure is Measure.Done) R.string.fine_measure_again else R.string.fine_measure),
    {
      if (source == null) return@FluidButton
      state.measure = Measure.Running
      run.launch {
        var finished = false
        try {
          delay(SettleMillis)
          val samples = Collections.synchronizedList(ArrayList<FrameSample>())
          val stop = source().watch { samples.add(it) }
          try { delay(MeasureMillis) } finally { stop() }
          val hz = view.display?.refreshRate ?: 60f
          state.measure = Measure.Done(summarize(synchronized(samples) { samples.toList() }, hz)); finished = true
        } finally {
          // Si e' cambiata scheda o si e' andati via a meta': la misura non resta appesa.
          if (!finished) state.measure = Measure.Idle
        }
      }
    },
    Modifier.padding(top = stage.dp(14f)),
    enabled = measure !is Measure.Running && source != null,
  )
}

@Composable
private fun Report(stage: Stage, report: FrameReport?) {
  val top = Modifier.padding(top = stage.dp(10f)).semantics { liveRegion = LiveRegionMode.Polite }
  if (report == null) { PanelText(stringResource(R.string.fine_measure_none), stage, 14.5f, top, FontWeight.Bold); return }
  val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
  fun ms(v: Float) = String.format(locale, "%.1f", v)
  Column(top) {
    PanelText(stringResource(R.string.fine_measure_typical, ms(report.median), ms(report.p95)), stage, 15.5f, weight = FontWeight.Bold)
    PanelText(stringResource(R.string.fine_measure_frames, report.frames.size, report.refreshHz), stage, 14f)
    PanelText(
      if (report.late == 0) stringResource(R.string.fine_measure_ontime) else stringResource(R.string.fine_measure_late, report.late), stage, 14f,
    )
    FrameChart(stage, report)
    PanelText(stringResource(R.string.fine_measure_line, ms(report.deadline)), stage, 12.5f, color = LocalContentColor.current.copy(alpha = .78f))
  }
}

/** Una barra per gruppo di fotogrammi, alta quanto il peggiore; la linea e' la scadenza. Si disegna una volta e sta ferma. */
@Composable
private fun FrameChart(stage: Stage, report: FrameReport) {
  val ink = LocalContentColor.current
  val late = if (ink.luminance() > .5f) Color(0xFFFF8A80) else Color(0xFFB4231B)
  val described = stringResource(R.string.fine_measure_chart)
  val bars = remember(report) {
    val per = max(1, (report.frames.size + MaxBars - 1) / MaxBars)
    report.frames.chunked(per).map { it.max() }
  }
  Canvas(
    Modifier.fillMaxWidth().padding(vertical = stage.dp(10f)).height(stage.dp(84f)).clearAndSetSemantics { contentDescription = described },
  ) {
    val top = max(report.deadline * 1.6f, report.p95 * 1.2f)
    val step = size.width / max(bars.size, 24)
    bars.forEachIndexed { i, v ->
      val h = (size.height * (v / top).coerceIn(0f, 1f)).coerceAtLeast(2f)
      drawRoundRect(if (v >= report.deadline) late else ink, Offset(i * step, size.height - h), Size(step * .62f, h), CornerRadius(step * .3f))
    }
    val y = size.height - size.height * (report.deadline / top)
    drawLine(ink.copy(alpha = .5f), Offset(0f, y), Offset(size.width, y), 1.2f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * density, 5f * density)))
  }
}

private const val MaxBars = 60

// --- le sfumature dove continua

/** Sfuma il bordo destro finche' c'e' altro da leggere di lato. */
internal fun Modifier.fadingEnd(more: () -> Boolean): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
  drawContent()
  if (more()) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - 28f * density, endX = size.width), blendMode = BlendMode.DstIn)
}

/** Sfuma il fondo finche' c'e' altro sotto. */
internal fun Modifier.fadingBottom(more: () -> Boolean): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
  drawContent()
  if (more()) drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - 32f * density, endY = size.height), blendMode = BlendMode.DstIn)
}
