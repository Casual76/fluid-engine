package dev.antigravity.fluidglass.guide

import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBackIosNew
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.PhraseSize
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Quello che sta in ogni passo: la frase, il numero, avanti, indietro (design 2.1). Misure e tempi sono quelli della pagina.

/** Gabarito 800, per nome, frasi e titoli. OFL. */
internal val Gabarito = FontFamily(Font(R.font.gabarito_extrabold, FontWeight.ExtraBold))

/** Dove stanno le cose del guscio, in dp della sabbia. */
internal class ChromePlaces(stage: Stage) {
  private val top = stage.insets.top / stage.unit
  /** Il ritaglio della fotocamera di lato, col telefono sdraiato. */
  val left = max(stage.margin, stage.insets.left / stage.unit + 8f)
  val right = stage.width - max(stage.margin, stage.insets.right / stage.unit + 8f)
  val backX = left + Radius
  val backY = max(if (stage.landscape) 78f else 76f, top + 8f + Radius)
  val nextY = stage.height - stage.lift - when { stage.landscape -> 66f; stage.largeText -> 56f; else -> 62f }
  /** La frase si ferma prima della freccia; col testo grande le sta sopra e prende tutta la riga. */
  val phraseWidth = right - left - if (stage.largeText) 0f else 2 * NextRadius + 8f

  companion object { const val Radius = 28f; const val NextRadius = 33f }
}

internal fun phraseOf(step: Step): Int? = when (step) {
  Step.Drop -> R.string.step_drop; Step.Sun -> R.string.step_sun; Step.Shade -> R.string.step_shade; Step.Split -> R.string.step_split
  Step.Draw -> R.string.step_draw; Step.Throw -> R.string.step_throw; Step.Place -> R.string.step_place; Step.Collect -> R.string.step_collect
  Step.Engine -> null
}

internal fun nameOf(step: Step): Int = when (step) {
  Step.Drop -> R.string.name_drop; Step.Sun -> R.string.name_sun; Step.Shade -> R.string.name_shade; Step.Split -> R.string.name_split
  Step.Draw -> R.string.name_draw; Step.Throw -> R.string.name_throw; Step.Place -> R.string.name_place; Step.Collect -> R.string.name_collect
  Step.Engine -> R.string.name_engine
}

/** Una riga sola, come la legge il lettore di schermo. */
internal fun String.spoken(): String = replace('\n', ' ')

/** L'inchiostro di un passo adesso: quello che la scena ha chiesto, o quello della sua sabbia. */
internal fun Slot.ink(hour: Float): SandInk = light?.let { SandInk(it) } ?: SandInk.of(step, hour)

/** La frase e il numero di un passo. Compaiono e se ne vanno con lui, gia' del colore giusto. */
@Composable
internal fun StepWords(slot: Slot, input: JourneyInput, phrases: Boolean, count: Boolean) {
  val stage = slot.stage; val places = remember(stage) { ChromePlaces(stage) }
  val own = phraseOf(slot.step)?.let { stringResource(it) }
  val line = slot.line ?: own?.let { PhraseLine(it, PhraseSize.Step) }
  val lightPhrase by remember(slot) { derivedStateOf { slot.ink(input.hour).phrase } }
  val lightCount by remember(slot) { derivedStateOf { slot.ink(input.hour).count } }
  if (phrases && line != null) Phrase(slot, line, lightPhrase, places)
  if (count && slot.step != Step.Drop && slot.step != Step.Engine) {
    val tone = inkTone(lightCount)
    val spoken = stringResource(R.string.a11y_count, slot.step.number, Step.Count)
    BasicText(
      stringResource(R.string.step_count, slot.step.number, Step.Count),
      Modifier.pinned(end = true) { stage.px(places.right) to stage.px(places.backY + if (stage.landscape) 6.3f else 5.6f) }
        .clearAndSetSemantics { contentDescription = spoken }.then(with(slot) { Modifier.arriving() }),
      TextStyle(fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, fontWeight = FontWeight.Bold, fontSize = stage.type(if (stage.landscape) 18f else 16f)),
      color = { lerp(DarkInk, LightInk, tone.value) },
    )
  }
}

/** Da scura (0) a chiara (1), con la molla della pagina. Un passo appena composto nasce gia' del suo colore. */
@Composable
private fun inkTone(light: Boolean) = animateFloatAsState(if (light) 1f else 0f, spring(1f, stiffnessOf(.24f)), label = "inchiostro")

/** Quando la scena cambia frase, quella di prima se ne va e poi arriva l'altra: mai due insieme leggibili. */
@Composable
private fun Phrase(slot: Slot, line: PhraseLine, light: Boolean, places: ChromePlaces) {
  var shown by remember { mutableStateOf(line) }; var leaving by remember { mutableStateOf<PhraseLine?>(null) }
  val swap = remember { Animatable(1f) }; val still = LocalFluidMotionPolicy.current.reducedMotion
  LaunchedEffect(line) {
    if (line == shown) return@LaunchedEffect
    leaving = shown; shown = line
    if (still) swap.snapTo(1f) else { swap.snapTo(0f); swap.animateTo(1f, tween(450, easing = LinearEasing)) }
    leaving = null
  }
  val tone = inkTone(light); val ink = { lerp(DarkInk, LightInk, tone.value) }
  leaving?.let { PhraseLines(it, slot, places, ink, Modifier.clearAndSetSemantics {}) { 1f - smooth(0f, .4f, swap.value) } }
  // Il lettore di schermo la sente come titolo: il numero del passo lo dice il riquadro intero (`paneTitle` in JourneyApp).
  PhraseLines(shown, slot, places, ink, Modifier.clearAndSetSemantics { contentDescription = shown.text.spoken(); heading(); if (slot.line != null) liveRegion = LiveRegionMode.Polite }) { smooth(.5f, 1f, swap.value) }
}

@Composable
private fun PhraseLines(line: PhraseLine, slot: Slot, places: ChromePlaces, ink: () -> Color, modifier: Modifier, alpha: () -> Float) {
  val stage = slot.stage; val resources = LocalResources.current
  val size = remember(stage, line.size) { phraseSize(stage, line.size) }
  val style = remember(size) { TextStyle(fontFamily = Gabarito, fontWeight = FontWeight.ExtraBold, fontSize = size, letterSpacing = (-.028f).em, lineHeight = 1f.em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)) }
  val paint = remember(resources) { Paint().apply { typeface = resources.getFont(R.font.gabarito_extrabold); textSize = 1000f } }
  val rows = line.text.split('\n')
  Layout(
    content = { rows.forEach { BasicText(it, style = style, color = { ink() }) } },
    // Prima il posto, poi il nome: il riquadro del lettore di schermo sta dove si vedono le lettere.
    modifier = Modifier.pinned { stage.px(places.left) to stage.px(stage.phraseY) }.then(modifier)
      .graphicsLayer { this.alpha = slot.presence * alpha(); compositingStrategy = CompositingStrategy.ModulateAlpha },
  ) { measurables, _ ->
    val texts = measurables.map { it.measure(Constraints(maxWidth = stage.px(places.phraseWidth).roundToInt().coerceAtLeast(0))) }
    val step = size.toPx()
    // Le righe distano un corpo esatto, da una linea di base all'altra, anche dove una va a capo.
    var y = -texts.first()[FirstBaseline]; val tops = IntArray(texts.size); var last = 0
    texts.forEachIndexed { i, t -> if (i > 0) y = last + step.roundToInt() - t[FirstBaseline]; tops[i] = y; last = y + t[LastBaseline] }
    val up = tops.first()
    layout(texts.maxOf { it.width }, tops.last() - up + texts.last().height, mapOf(LastBaseline to last - up)) {
      // Le lettere si allineano sul segno, non sullo spazio che hanno prima.
      texts.forEachIndexed { i, t ->
        val bounds = Rect(); paint.getTextBounds(rows[i], 0, min(1, rows[i].length), bounds)
        t.place((-bounds.left / 1000f * step).roundToInt(), tops[i] - up)
      }
    }
  }
}

/** Posa un elemento con l'ultima linea di base nel punto dato, in pixel della finestra, senza occupare posto. */
private fun Modifier.pinned(end: Boolean = false, at: () -> Pair<Float, Float>): Modifier = layout { m, _ ->
  val p = m.measure(Constraints()); val (x, y) = at()
  layout(0, 0) { p.place((x - if (end) p.width else 0).roundToInt(), (y - p[LastBaseline]).roundToInt()) }
}

private fun phraseSize(stage: Stage, size: PhraseSize): TextUnit {
  val step = stage.phraseSize
  val dp = when (size) { PhraseSize.Step -> step; PhraseSize.Place -> if (stage.landscape) 92f else min(step * 1.72f, stage.width * .21f) }
  return with(stage.density) { stage.px(dp).toSp() }
}

/** Indietro: tondo da 56 in alto a sinistra. Non c'e' nel primo passo. */
@Composable
internal fun BackButton(stage: Stage, backdrop: GlassBackdropState, visible: Boolean, onBack: () -> Unit) {
  val places = remember(stage) { ChromePlaces(stage) }; val here = shownShare(visible, .35f)
  if (here > .02f) RoundButton(stage, places.backX, places.backY, 2 * ChromePlaces.Radius * here, backdrop, stringResource(R.string.back), visible, onBack) {
    FluidIcon(FluidIcons.ArrowBackIosNew, null, Modifier.offset(x = (-1.5f).dp), size = with(stage.density) { stage.px(24f * here).toDp() })
  }
}

/** Avanti: tondo da 56 in basso a destra. A gesto riuscito cresce, diventa bianco e fa un piccolo salto. */
@Composable
internal fun NextButton(stage: Stage, backdrop: GlassBackdropState, visible: Boolean, done: Boolean, onNext: () -> Unit) {
  val places = remember(stage) { ChromePlaces(stage) }; val still = LocalFluidMotionPolicy.current.reducedMotion; val here = shownShare(visible, .40f)
  val grown = remember { Animatable(if (done) 1f else 0f) }
  LaunchedEffect(done) {
    val goal = if (done) 1f else 0f
    if (still) grown.snapTo(goal) else grown.animateTo(goal, spring(.62f, stiffnessOf(.42f), .002f), initialVelocity = if (done && grown.value < 1f) 6f else 0f)
  }
  if (here <= .02f) return
  val z = grown.value.coerceIn(0f, 1.3f); val radius = (ChromePlaces.Radius + (ChromePlaces.NextRadius - ChromePlaces.Radius) * z) * here
  RoundButton(stage, places.right - radius, places.nextY, 2 * radius, backdrop, stringResource(R.string.next), visible, onNext) {
    val white = z.coerceAtMost(1f)
    Box(Modifier.matchParentSize().drawBehind { if (white > .02f) drawCircle(Color.White, ((size.minDimension / 2f - stage.px(4f)) * white).coerceAtLeast(0f), alpha = white) })
    val arrow = Modifier.offset(x = 1.5f.dp).graphicsLayer { rotationZ = 180f }; val side = with(stage.density) { stage.px((23f + 4f * white) * here).toDp() }
    if (z > .4f) FluidIcon(FluidIcons.ArrowBackIosNew, null, arrow, tint = DarkInk, size = side) else FluidIcon(FluidIcons.ArrowBackIosNew, null, arrow, size = side)
  }
}

/** Un tasto che compare cresce dal suo centro, uno che se ne va si richiude li': il vetro non si dissolve e non si scala, cambia misura. */
@Composable
private fun shownShare(visible: Boolean, response: Float): Float {
  val share = remember { Animatable(if (visible) 1f else 0f) }; val still = LocalFluidMotionPolicy.current.reducedMotion
  LaunchedEffect(visible) { val goal = if (visible) 1f else 0f; if (still) share.snapTo(goal) else share.animateTo(goal, spring(.9f, stiffnessOf(response), .002f)) }
  return share.value.coerceAtLeast(0f)
}

/** Chi non vede sente che il gesto e' riuscito. */
@Composable
internal fun DoneAnnouncement(slot: Slot) {
  if (!slot.isDone) return
  val said = stringResource(R.string.a11y_done, stringResource(nameOf(slot.step)))
  Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said })
}

@Composable
private fun RoundButton(stage: Stage, x: Float, y: Float, size: Float, backdrop: GlassBackdropState, name: String, enabled: Boolean, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
  FluidGlassIconButton(
    onClick = { if (enabled) onClick() }, size = with(stage.density) { stage.px(size).toDp() }, backdrop = backdrop,
    // Il tasto occupa almeno 48 dp anche quando il vetro e' piu' piccolo: si centra su quello che occupa.
    modifier = Modifier.layout { m, _ -> val p = m.measure(Constraints()); layout(0, 0) { p.place((stage.px(x) - p.width / 2f).roundToInt(), (stage.px(y) - p.height / 2f).roundToInt()) } }
      .semantics { contentDescription = name },
    content = { Box(Modifier.matchParentSize(), Alignment.Center, content = content) },
  )
}

/** La rigidita' di Compose per una molla che risponde in [response] secondi. */
internal fun stiffnessOf(response: Float): Float { val w = (2.0 * Math.PI / response).toFloat(); return w * w }
