package dev.antigravity.fluidglass.control

import android.os.Build
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSurfaceSide
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.smooth
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Il comando: un cursore dell'engine con l'ora scritta, in vetro limpido. Sta **tutto sopra il paesaggio**: un vetro non lascia vedere quello
 * che ha sotto, e a cavallo con la sabbia diventa marrone. La misura la da' [modifier]; alto almeno 48 dp.
 *
 * E' **una** superficie di vetro. La maniglia tenuta diventa una lente, e per quel tempo sono due.
 *
 * @param hour 0..24.
 */
@Composable
fun HourControl(hour: Float, onHourChange: (Float) -> Unit, modifier: Modifier = Modifier) {
  val now = rememberUpdatedState(hour)
  HourControl({ now.value }, onHourChange, modifier)
}

/**
 * Lo stesso, per chi l'ora ce l'ha in uno stato: trascinando si ricompone solo il cursore, e nient'altro.
 * @param born quanto e' nato, da 0 (non c'e') a 1: comincia come una goccia in mezzo al suo posto e si allunga. Si legge misurando.
 */
@Composable
internal fun HourControl(hour: () -> Float, onHourChange: (Float) -> Unit, modifier: Modifier = Modifier, born: () -> Float = Whole) = OnDark {
  var focused by remember { mutableStateOf(false) }
  val measurer = rememberTextMeasurer(0); val family = MaterialTheme.typography.bodyLarge.fontFamily
  val clock = remember(measurer, family) { HourClock(measurer, TextStyle(fontFamily = family, fontWeight = FontWeight.Bold)) }
  val shown: () -> Float = { smooth(.62f, .98f, born()) }; val ink = LocalHourInk.current
  Layout(
    content = {
      Box(Modifier.fluidGlass(Glass).then(Shade))
      HourSlider(hour, onHourChange, Modifier.graphicsLayer { alpha = shown() }) { focused = it }
      Spacer(Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = shown() }.drawBehind { with(clock) { draw(hour(), ink) } })
    },
    // Tutta la capsula e' del comando: chi la tocca accanto al cursore non fa onde sulla sabbia di sotto.
    modifier = modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }.drawWithContent {
      drawContent()
      if (focused) { val line = 3.dp.toPx(); drawRoundRect(Color.White, Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line), CornerRadius(size.height / 2f), Stroke(line)) }
    },
  ) { (glass, slider, words), c ->
    val w = if (c.hasBoundedWidth) c.maxWidth else c.constrainWidth(236.dp.roundToPx()); val h = c.constrainHeight(max(c.minHeight, 48.dp.roundToPx()))
    // Il corpo segue l'altezza della barra: 18 dp sul telefono, un po' di piu' sul tablet. Poi il testo di sistema.
    val written = (h / density * .30f).coerceIn(if (w < 170.dp.toPx()) 15f else 18f, 24f)
    clock.fit(Stage.scaledType(written, fontScale) * density, this)
    val start = 10.dp.roundToPx(); val end = 18.dp.roundToPx(); val gap = 6.dp.roundToPx(); val wide = clock.width.roundToInt()
    // In un pezzo di schermo troppo stretto per tutti e due resta il cursore: l'ora la dice la luce, e il lettore di schermo.
    val room = w - start - gap - wide - end; val both = room >= 64.dp.roundToPx()
    val track = slider.measure(Constraints.fixed(if (both) room else max(w - 2 * start, 48.dp.roundToPx()), 48.dp.roundToPx()))
    val time = if (both) words.measure(Constraints.fixed(wide, clock.height)) else null
    // Prima una goccia, poi la goccia si allunga: la misura cambia, il vetro non si scala e non si dissolve.
    val b = born().coerceIn(0f, 1.1f); val tall = (h * smooth(0f, .45f, b)).roundToInt(); val long = (tall + (w - tall) * b).roundToInt()
    val pane = if (tall < 2) null else glass.measure(Constraints.fixed(long.coerceAtLeast(tall), tall))
    layout(w, h) {
      pane?.place((w - pane.width) / 2, (h - pane.height) / 2)
      track.placeRelative(if (both) start else (w - track.width) / 2, (h - track.height) / 2)
      time?.placeRelative(w - end - wide, (h - time.height) / 2)
    }
  }
}

/** Il cursore dell'engine, coi colori della pagina: ambra e bianco. Da tastiera, un'ora per freccia. */
@Composable
private fun HourSlider(hour: () -> Float, onHourChange: (Float) -> Unit, modifier: Modifier, onFocus: (Boolean) -> Unit) {
  val now = hour().coerceIn(0f, LastMinute); val change by rememberUpdatedState(onHourChange)
  val mode = LocalInputModeManager.current; val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
  FluidSlider(
    now, { change(it) },
    modifier.onKeyEvent { e ->
      val by = when (e.key) { Key.DirectionRight -> forward; Key.DirectionLeft -> -forward; Key.DirectionUp -> 1f; Key.DirectionDown -> -1f; else -> return@onKeyEvent false }
      if (e.type == KeyEventType.KeyDown) change((hour() + by).coerceIn(0f, LastMinute))
      true
    }.onFocusChanged { onFocus(it.isFocused) }
      // Col dito il fuoco non serve: l'anello comparirebbe a chi non l'ha chiesto.
      .focusProperties { canFocus = mode.inputMode == InputMode.Keyboard }.focusable()
      // La pista dell'engine e' un velo leggero: sul paesaggio ci vuole il doppio, come nella pagina.
      .drawBehind { val edge = 10.dp.toPx(); val line = 6.dp.toPx(); drawRoundRect(TrackLift, Offset(edge, (size.height - line) / 2f), Size(size.width - 2 * edge, line), CornerRadius(line / 2f)) },
    0f..LastMinute, contentDescription = stringResource(R.string.action_hour), stateDescription = clockText(now),
  )
}

/**
 * Il comando sta sempre sul lato scuro: il limpido scurisce il paesaggio, e quello che porta scritto e' bianco. Dove il limpido non c'e' (Android 12
 * e precedenti, meno trasparenza, contrasto alto) il vetro si copre del colore di questo lato, e il bianco si legge lo stesso.
 */
@Composable
private fun OnDark(content: @Composable () -> Unit) = MaterialTheme(DarkScheme, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography) {
  CompositionLocalProvider(LocalFluidSurfaceSide provides true, LocalContentColor provides Color.White, content = content)
}

/** «13:06». */
fun clockText(hour: Float): String = minutesOf(hour).let { String.format(Locale.ROOT, "%02d:%02d", it / 60, it % 60) }

/** Il limpido di serie, che scurisce del 35% e protegge le scritte; appena lente (design 8.2). */
private val Glass = FluidGlass.clear(magnification = .04f)
/**
 * Prima di Android 13 il limpido dell'engine e' una sfocatura e basta: gli manca lo scurimento che protegge le scritte, e sulla sabbia chiara l'ora
 * bianca stava a 2,5:1. Qui lo si rimette. Dove il vetro e' quello vero non c'e' niente.
 */
private val Shade: Modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Modifier else Modifier.drawBehind { drawRoundRect(Color.Black, cornerRadius = CornerRadius(size.height / 2f), alpha = .42f) }
private val Whole = { 1f }
/** Il colore dell'ora scritta: bianco. Lo toglie solo la prova del contrasto, per guardare che cosa c'e' sotto. */
internal val LocalHourInk = staticCompositionLocalOf { Color.White }
private val DarkScheme = darkColorScheme(primary = Color(0xFFFFC438), onPrimary = Color(0xFF22140C), surface = Color(0xFF1B1418), onSurface = Color.White, background = Color(0xFF1B1418), onBackground = Color.White)
private val TrackLift = Color.White.copy(alpha = .20f)

/** Il cursore si ferma un minuto prima di mezzanotte: 24 e 0 sono la stessa ora, e l'ultimo punto salterebbe indietro. */
internal const val LastMinute = 23.98f
