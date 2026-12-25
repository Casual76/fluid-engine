package dev.antigravity.fluidglass.guide

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsInkContent
import dev.antigravity.fluidglass.contract.GuideGlass
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.MutableWorldInput
import dev.antigravity.fluidglass.contract.PhraseSize
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.Story
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Una frase scritta dal passo al posto della sua. */
internal data class PhraseLine(val text: String, val size: PhraseSize)

/** Un passo composto: la sua scena e quello che il guscio le presta. Chi non e' il passo di adesso puo' leggere, non muovere. */
@Stable
internal class Slot(private val journey: Journey, override val step: Step, val scene: StepScene) : StepScope {
  override var isDone by mutableStateOf(false); private set
  var line: PhraseLine? by mutableStateOf(null); private set
  var light: Boolean? by mutableStateOf(null); private set
  var handler: (() -> Boolean)? = null; private set
  private var leaver: (() -> Unit)? = null
  /**
   * Il vetro che questo passo indossa, o indossava quando si e' andati altrove: le sue scritte seguono quello, non il vetro del passo che
   * arriva. Se no, lasciando la targa all'ombra, «All'ombra» tornerebbe nera per il tempo di svanire.
   */
  private var material: GuideMaterial by mutableStateOf(scene.pose(journey.stage).material)
  private val glassInk get() = journey.guide.inkOf(material)
  private val sandInk by derivedStateOf { ink(journey.input.hour).phrase }
  /** Se le scritte sopra il vetro sono chiare. Una goccia senza lente e' quasi solo sabbia: ha lo stesso inchiostro della frase, non quello del tema. */
  private val lightOnGlass: Boolean get() = if (material.clear && !journey.guide.hasLens) sandInk else journey.guide.isOnDark(material)
  /** L'inchiostro lo mette l'engine, o tocca al guscio. */
  private val inkByEngine: Boolean get() = if (material.clear) journey.guide.hasLens else journey.guide.readsSand
  /** Quanto erano grandi i pezzi l'ultima volta che erano di questo passo. */
  private val sizes = HashMap<Int, Size>()
  /** L'azione che ha il fuoco della tastiera. */
  private var focused: String? by mutableStateOf(null)

  override val stage: Stage get() = journey.stage
  override val story: Story get() = journey.story
  override val guide: GuideGlass = Guarded(journey.guide)
  override val input: MutableWorldInput get() = journey.input
  override val isActive: Boolean get() = journey.step == step && journey.passage?.peeking != true
  override val presence: Float get() = journey.passage?.presence(step) ?: if (journey.step == step) 1f else 0f
  override val sinceArrival: Float get() = journey.passage?.takeIf { it.to == step }?.let { it.time.coerceAtLeast(0f) } ?: StepScope.Settled

  /** Il passo ricomincia. */
  fun renew() { isDone = false; line = null; light = null; handler = null; leaver = null; material = scene.pose(stage).material }

  /** Da adesso si va altrove: il passo ferma quello che ha in volo. Lo chiama il percorso, finche' il passo e' ancora quello di adesso. */
  fun leave() { leaver?.invoke() }

  override fun done() { if (isActive) isDone = true }
  override fun next(from: Offset?, seamless: Boolean) { if (isActive) step.after?.let { journey.go(it, from, seamless) } }
  override fun goTo(step: Step) { if (isActive) journey.go(step, null, false) }
  override fun onNext(handler: (() -> Boolean)?) { this.handler = handler }
  override fun onLeave(handler: (() -> Unit)?) { leaver = handler }
  override fun openAppearance() { if (isActive) journey.isAppearanceOpen = true }
  override fun phrase(text: String?, size: PhraseSize) { line = text?.let { PhraseLine(it, size) } }
  override fun lightInk(light: Boolean?) { this.light = light }

  // Lo strato moltiplica solo la trasparenza di quello che disegna: niente immagine d'appoggio grande quanto la finestra.
  override fun Modifier.arriving(): Modifier = graphicsLayer { alpha = presence; compositingStrategy = CompositingStrategy.ModulateAlpha }

  override fun Modifier.onPiece(piece: Int, minimum: Dp): Modifier = layout { measurable, _ ->
    // Chi se ne va tiene la misura che aveva: il pezzo sta gia' diventando quello dell'altro passo, e la scritta andrebbe a capo. In un passaggio che
    // torna indietro se ne va quello che stava arrivando.
    val leaving = journey.passage?.let { (if (it.reversed) it.to else it.from) == step } == true
    val now = journey.guide.goalSize(piece); val goal = if (leaving) sizes[piece] ?: now else now.also { sizes[piece] = it }; val low = minimum.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(max(low, goal.width.within(stage.size.width)), max(low, goal.height.within(stage.size.height))))
    // Non occupa posto: si posa e basta. La misura e' quella d'arrivo, cosi' la scritta non cambia mentre il pezzo viaggia.
    layout(0, 0) { journey.guide.pieces.getOrNull(piece)?.frame?.center?.let { placeable.place((it.x - placeable.width / 2f).roundToInt(), (it.y - placeable.height / 2f).roundToInt()) } }
  }

  override fun Modifier.action(label: String, perform: () -> Unit): Modifier =
    if (!isActive) this else semantics { role = Role.Button; contentDescription = label; onClick(label) { if (isActive) perform(); true } }
      .onKeyEvent { e ->
        if (e.key !in ActionKeys) return@onKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && isActive) perform()
        true
      }
      .onFocusChanged { if (it.isFocused) focused = label else if (focused == label) focused = null }
      // Col dito il fuoco non serve: l'anello comparirebbe a chi non l'ha chiesto.
      .focusProperties { canFocus = journey.byKeyboard() }
      .focusable().drawBehind { if (focused == label) drawFocusRing() }

  private fun DrawScope.drawFocusRing() {
    val line = stage.px(3f); val w = size.width - line; val h = size.height - line; val round = if (max(w, h) < 1.2f * min(w, h)) min(w, h) / 2f else min(min(w, h) / 2f, stage.px(30f))
    drawRoundRect(if (ink(journey.input.hour).phrase) LightInk else DarkInk, Offset(line / 2f, line / 2f), Size(w, h), CornerRadius(round), Stroke(line))
  }

  @Composable
  override fun OnGlass(piece: Int, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    FluidPhysicsInkContent(glassInk, Modifier.onPiece(piece)) {
      Box(modifier.matchParentSize().arriving(), Alignment.Center) {
        if (inkByEngine) content() else CompositionLocalProvider(LocalContentColor provides if (lightOnGlass) LightInk else DarkInk) { content() }
      }
    }
  }

  private fun Float.within(limit: Int): Int = roundToInt().coerceIn(0, limit)

  private companion object { val ActionKeys = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar) }

  /** Il vetro, che ascolta solo il passo di adesso. */
  private inner class Guarded(private val real: GuideState) : GuideGlass by real {
    override val isOnDark: Boolean get() = lightOnGlass
    override fun hold(piece: Int, center: Offset) { if (isActive) real.hold(piece, center) }
    override fun hold(pose: GuidePose) { if (isActive) { material = pose.material; real.hold(pose) } }
    override fun steer(pose: GuidePose, velocity: Offset, spring: GuideSpring, release: Int) { if (isActive) { material = pose.material; real.steer(pose, velocity, spring, release) } }
    override suspend fun settle(pose: GuidePose, velocity: Offset, spring: GuideSpring) { if (isActive) { material = pose.material; real.settle(pose, velocity, spring) } }
    override fun press(piece: Int, pressed: Boolean) { if (isActive || !pressed) real.press(piece, pressed) }
    override fun bump(piece: Int, size: Offset) { if (isActive) real.bump(piece, size) }
    override fun lead(piece: Int) { if (isActive) real.lead(piece) }
  }
}
