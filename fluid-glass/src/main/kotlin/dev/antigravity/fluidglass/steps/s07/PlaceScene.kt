package dev.antigravity.fluidglass.steps.s07

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.FluidPredictiveBackHandler
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.PhraseSize
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.ChromePlaces
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.guide.PhraseLine
import dev.antigravity.fluidglass.guide.smooth
import dev.antigravity.fluidglass.places.NoPlace
import dev.antigravity.fluidglass.places.PlaceLight
import dev.antigravity.fluidglass.places.PlaceSpots
import dev.antigravity.fluidglass.places.Ticker
import dev.antigravity.fluidglass.places.distanceTo
import dev.antigravity.fluidglass.places.gapBetween
import dev.antigravity.fluidglass.places.openPlace
import dev.antigravity.fluidglass.places.placeIn
import dev.antigravity.fluidglass.places.placeName
import dev.antigravity.fluidglass.places.placeVeil
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/**
 * Passo 7, «Scegli un luogo». Tre gocce con dentro tre luoghi; toccandone una cresce oltre lo schermo e si e' li', la luce lo attraversa in due
 * secondi, e il passo 8 comincia senza uno stacco.
 *
 * **Il luogo e' uno solo dall'inizio alla fine.** Goccia, luogo aperto e passo 8 lo disegnano con lo stesso riquadro, quello del pezzo di vetro:
 * crescendo non cambia immagine. Anche la luce parte da quella che la goccia aveva. Chi torna indietro a meta' trova tutto dov'era: non ci sono
 * tempi da rispettare, i nomi e il velo guardano quanto e' grande il pezzo.
 */
internal class PlaceScene : StepScene {
  override val step = Step.Place

  /** Il luogo aperto, o -1. Il suo pezzo e' il primo. */
  private var chosen by mutableIntStateOf(-1)
  /**
   * Quale luogo porta ogni pezzo. Chi e' stato aperto **resta** il primo pezzo anche richiudendosi: il guscio misura su quello quanto vetro c'e',
   * e cambiandolo a meta' la lente si accenderebbe in un fotogramma su un luogo ancora grande quanto lo schermo.
   */
  private var order by mutableStateOf(PlaceKeys.indices.toList())
  /** Il luogo che si disegna sopra gli altri: l'ultimo scelto, anche mentre si richiude. */
  private var top by mutableIntStateOf(PlaceKeys.lastIndex)
  /** Il luogo che il vetro portava gia' arrivando qui (dal passo 8, dalla fine): non compare, c'e'. */
  private var worn by mutableIntStateOf(-1)
  /** Il luogo toccato mentre un altro, richiudendosi, gli stava ancora sopra: si apre appena e' libero. */
  private var waiting = -1
  private val lights = Mornings.map { PlaceLight(it) }
  private val ticker = Ticker()

  // Il viaggio dentro il luogo aperto: da quanto dura, da che ora e' partita la luce, e se si e' gia' chiesto di andare avanti.
  private var elapsed = 0f
  private var dawn = 0f
  private var peeking = false
  private var leaving by mutableStateOf(false)
  /** Secondi da quando si e' chiesta la frase nuova, e se intanto si e' gia' richiuso: vedi [close]. */
  private var spoken = 9f
  private var hushed = false

  /** I tre posti sono sempre quelli. Cambia solo quale pezzo ci va, se il vetro aveva gia' dentro un luogo: va al posto del suo. */
  override fun pose(stage: Stage) = PlaceSpots(stage).drops.let { homes -> GuidePose(order.map { homes[it] }, GuideMaterial.Place, blend = 0.dp) }
  override fun poseNow(stage: Stage) = if (chosen >= 0) openPlace(stage) else pose(stage)

  override fun arrive(scope: StepScope) = with(scope) {
    // Il vetro ha gia' dentro un luogo: quel pezzo, il primo, va al posto di quel luogo. Il guscio chiede la posa subito dopo.
    input.place?.views?.lastOrNull { it.alpha > .01f }?.let { seen ->
      val i = PlaceKeys.indexOf(seen.place); if (i < 0) return@let
      worn = i; top = i; lead(i); lights[i].snap(seen.hour); goHome(i)
    }
    input.showPlaces { frame() }
  }

  /** Il luogo [i] prende il posto del primo, e il primo il suo. */
  private fun lead(i: Int) { val at = order.indexOf(i); order = order.toMutableList().also { it[at] = it[0]; it[0] = i } }

  /** Di giorno la luce torna al mattino; di notte resta com'e', e il mattino arriva aprendolo. */
  private fun goHome(i: Int) {
    val now = lights[i].hour
    if (!PlaceLight.isNight(now)) lights[i].aim(if (now > 24f) Mornings[i] + 24f else Mornings[i], Homeward)
    ticker.awake()
  }

  // --- quello che si vede

  /** I tre luoghi, in fase di disegno: quello di sopra per ultimo. */
  private fun StepScope.frame(): PlaceFrame? {
    val pieces = guide.pieces; if (pieces.isEmpty()) return null
    val shown = if (sinceArrival < StepScope.Settled) smooth(.12f, .55f, sinceArrival) else presence
    val above = pieceOf(top, pieces)
    if (chosen >= 0 && pieces.size == 1 && above != null) return PlaceFrame(lights[top].views(above, PlaceKeys[top], placeVeil(stage, above)))
    val a = if (top == 0) 1 else 0; val b = if (top == 2) 1 else 2
    return PlaceFrame(listOf(view(a, pieces, shown), view(b, pieces, shown), view(top, pieces, shown)))
  }

  private fun StepScope.view(i: Int, pieces: List<FluidForm.Slab>, shown: Float): PlaceView {
    val piece = pieceOf(i, pieces) ?: return NoPlace
    return placeIn(piece, PlaceKeys[i], lights[i].hour, if (i == worn && sinceArrival < StepScope.Settled) 1f else shown, placeVeil(stage, piece))
  }

  /** Il pezzo del luogo [i], se si vede. L'elenco non ha quelli spariti: quando ne manca uno, si guarda a chi e' piu' vicino. */
  private fun StepScope.pieceOf(i: Int, pieces: List<FluidForm.Slab>): FluidForm.Slab? {
    val number = order.indexOf(i)
    if (pieces.size >= PlaceKeys.size || number == 0) return pieces.getOrNull(number)
    val left = pieces.getOrNull(1) ?: return null; val homes = goals.drops
    return left.takeIf { p -> homes.indices.filter { it != order[0] }.minBy { (homes[it].frame.center - p.frame.center).getDistance() } == i }
  }

  /** Le posizioni di questa finestra: si rifanno solo quando cambia. */
  private var spots: Pair<Stage, PlaceSpots>? = null
  private val StepScope.goals: PlaceSpots get() = spots?.takeIf { it.first == stage }?.second ?: PlaceSpots(stage).also { spots = stage to it }

  /** Quanto si vedono i nomi: se ne vanno appena un pezzo cresce, e tornano quando e' di nuovo una goccia. */
  private fun StepScope.names(): Float {
    var widest = 0f; for (p in guide.pieces) widest = maxOf(widest, p.frame.width)
    // Una goccia premuta si allarga fino al dieci per cento: quella non conta.
    return 1f - smooth(.12f, .22f, widest / goals.widest - 1f)
  }

  // --- quello che succede

  private fun StepScope.open(i: Int, words: PhraseLine, feel: (FluidHapticEvent) -> Unit) {
    if (!isActive || chosen >= 0) return
    // Un altro luogo si sta richiudendo e copre ancora questo: passarci davanti adesso sarebbe un salto.
    if (i != top && covered(i)) { waiting = i; ticker.awake(); return }
    guide.lead(order.indexOf(i)); lead(i); chosen = i; top = i; leaving = false; elapsed = 0f; dawn = lights[i].hour; story.place = PlaceKeys[i]
    guide.steer(openPlace(stage), spring = Opening)
    phrase(words.text, words.size); spoken = 0f; hushed = false; done(); feel(FluidHapticEvent.Open)
    ticker.awake()
  }

  private fun StepScope.covered(i: Int): Boolean { val p = guide.pieces; return gapBetween(pieceOf(top, p) ?: return false, pieceOf(i, p) ?: return false) < 0f }

  private fun StepScope.close(feel: (FluidHapticEvent) -> Unit) {
    val i = chosen; if (i < 0) return
    chosen = -1; peeking = false
    guide.steer(pose(stage), spring = Closing)
    goHome(i); feel(FluidHapticEvent.Close)
    // Una frase cambiata mentre l'altra sta ancora arrivando comparirebbe tutta in un fotogramma: si aspetta che sia arrivata.
    if (spoken < PhraseTurn) hushed = true else phrase(null)
  }

  private fun StepScope.advance(dt: Float, still: Boolean, open: (Int) -> Unit): Boolean {
    var alive = false
    if (spoken < PhraseTurn) { spoken += dt; if (still) spoken = PhraseTurn; alive = true }
    if (hushed && spoken >= PhraseTurn) { hushed = false; phrase(null) }
    if (chosen >= 0 && !peeking && !leaving) {
      elapsed += dt; val light = lights[chosen]
      // Dopo il tramonto si va avanti fino al pomeriggio dopo: la luce non torna mai indietro.
      val end = if (dawn > Afternoon + .01f) Afternoon + 24f else Afternoon
      if (still) light.snap(end) else light.put(dawn + (end - dawn) * smooth(.25f, 2.1f, elapsed))
      if (elapsed >= if (still) 1.2f else 2.45f) { leaving = true; story.hour = Afternoon; next(seamless = true) } else alive = true
    }
    for (l in lights) if (l.isMoving) { if (still) l.finish() else if (l.advance(dt)) alive = true }
    if (waiting >= 0) { if (isActive && covered(waiting)) alive = true else { val i = waiting; waiting = -1; open(i) } }
    return alive
  }

  // --- quello che si tocca

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val still = LocalFluidMotionPolicy.current.reducedMotion; val haptics = rememberFluidHaptics()
    val words = PlaceKeys.map { stringResource(placeName(it)) }; val measurer = rememberTextMeasurer(0)
    val feel = haptics::play
    val s = stage; val labels = remember(s, words) { Labels(s, PlaceSpots(s), words, measurer) }
    fun openAt(i: Int) = open(i, labels.phrases[i], feel)

    LaunchedEffect(labels, still) { ticker.awake(); ticker.run { advance(it, still, ::openAt) } }
    // Chi torna qui a meta' passaggio ritrova i suoi luoghi, non quelli del passo che stava arrivando.
    LaunchedEffect(isActive) { if (isActive) input.showPlaces { frame() } }

    // Il luogo aperto si richiude con Indietro, e si stringe gia' sotto il dito.
    FluidPredictiveBackHandler(enabled = isActive && chosen >= 0 && !leaving) { events ->
      val from = guide.pieces.firstOrNull(); val home = goals.drops.getOrNull(chosen)
      try {
        events.collect { e ->
          peeking = true
          if (!still && from != null && home != null) guide.hold(openPlace(stage).copy(pieces = listOf(between(from, home, e.progress.coerceIn(0f, 1f) * PeekReach))))
        }
        close(feel)
      } catch (e: CancellationException) {
        if (peeking) { peeking = false; guide.steer(openPlace(stage)); ticker.awake() }
        throw e
      }
    }

    Box(Modifier.fillMaxSize().pointerInput(labels) {
      awaitEachGesture {
        val down = awaitFirstDown(); val reach = s.px(12f)
        if (!isActive || chosen >= 0) return@awaitEachGesture
        val i = touched(down.position, labels); if (i < 0) return@awaitEachGesture
        val piece = order.indexOf(i); down.consume(); guide.press(piece, true)
        var tapped = false
        while (true) {
          val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
          if (!c.pressed) { tapped = !c.isConsumed; c.consume(); break }
          if ((c.position - down.position).getDistance() > reach) break
        }
        guide.press(piece, false)
        if (tapped) openAt(i)
      }
    })
    for (l in labels.all) Spacer(Modifier.over(l.box).apart().drawBehind { val a = presence * names(); if (a > .01f) drawText(l.text, Color.White, alpha = a) })
    if (chosen < 0) PlaceKeys.forEachIndexed { i, _ ->
      val said = stringResource(R.string.action_place, words[i])
      // Goccia e nome insieme. Il lettore di schermo dice il nome, e che cosa succede a toccarlo.
      Box(Modifier.over(labels.targets[i]).semantics { onClick(said) { openAt(i); true } }.action(words[i]) { openAt(i) })
    }
  }

  /** Chi c'e' sotto il dito: un luogo che si sta ancora richiudendo viene prima, perche' sta sopra. */
  private fun StepScope.touched(point: Offset, labels: Labels): Int {
    val above = pieceOf(top, guide.pieces)
    if (above != null && !guide.isResting && above.frame.width > goals.drops[top].frame.width * 1.1f && distanceTo(above, point.x, point.y) <= 0f) return top
    return labels.spots.at(point, labels.targets)
  }

  override fun invite(scope: StepScope): InviteGesture? {
    if (chosen >= 0) return null
    val middle = PlaceSpots(scope.stage).drops[1].frame.center
    return InviteGesture { middle }
  }

  /** I nomi gia' misurati, dove si scrivono, e i bersagli. Si rifanno solo quando cambia la finestra. */
  private class Labels(stage: Stage, val spots: PlaceSpots, words: List<String>, measurer: TextMeasurer) {
    class Label(val text: TextLayoutResult, val box: Rect)
    val all: List<Label>; val targets: List<Rect>
    /** Il nome del luogo aperto, al posto della frase. */
    val phrases: List<PhraseLine>

    init {
      fun written(word: String, px: Float) = measurer.measure(word, TextStyle(fontFamily = Gabarito, fontWeight = FontWeight.ExtraBold, fontSize = with(stage.density) { px.toSp() }, letterSpacing = (-.028f).em), density = stage.density)
      val size = spots.nameSize(words.maxOf { written(it, 100f).size.width } / 100f)
      val texts = words.map { written(it, size) }
      all = texts.mapIndexed { i, t -> Label(t, spots.nameAt(i, t.size.width.toFloat(), size).let { Rect(Offset(it.x, it.y - t.firstBaseline), Size(t.size.width.toFloat(), t.size.height.toFloat())) }) }
      targets = texts.mapIndexed { i, t -> spots.target(i, Size(t.size.width.toFloat(), t.size.height.toFloat()), size) }
      // RIPIEGO: la frase del guscio lascia posto alla freccia, che in questo passo non c'e', e a 360 dp «Cratere» andrebbe a capo a meta' parola.
      // Quando il guscio dara' tutta la riga a PhraseSize.Place, qui resta PhraseSize.Place e basta.
      val big = stage.px(if (stage.landscape) 92f else minOf(stage.phraseSize * 1.72f, stage.width * .21f)); val room = stage.px(ChromePlaces(stage).phraseWidth)
      phrases = words.map { PhraseLine(it, if (written(it, big).size.width <= room) PhraseSize.Place else PhraseSize.Step) }
    }
  }

  internal companion object {
    /** La luce di ogni goccia, prima di scegliere: tre mattine diverse (numeri della pagina). */
    val Mornings = floatArrayOf(8.2f, 9.6f, 10.4f).toList()
    /** L'ora a cui si arriva nel luogo aperto: il passo 8 comincia li'. */
    const val Afternoon = 17.4f
    val Opening = GuideSpring(.62f, .80f)
    val Closing = GuideSpring(.52f, .80f)
    private val Homeward = GuideSpring(.70f, 1f)
    /** Quanto dura il cambio di frase del guscio, in secondi, con un po' di margine: finche' non e' finito, un altro cambio farebbe un lampo. */
    private const val PhraseTurn = .55f
    /** Quanto si stringe il luogo aperto quando il gesto Indietro e' tutto tirato. */
    private const val PeekReach = .30f

    private fun between(a: FluidForm.Slab, b: FluidForm.Slab, u: Float): FluidForm.Slab = FluidForm.Slab(
      Rect(mix(a.frame.left, b.frame.left, u), mix(a.frame.top, b.frame.top, u), mix(a.frame.right, b.frame.right, u), mix(a.frame.bottom, b.frame.bottom, u)),
      FluidCornerRadii.all(mix(a.cornerRadii.topLeft, b.cornerRadii.topLeft, u)), 0f,
    )
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Un riquadro della finestra, senza occupare posto. */
    private fun Modifier.over(r: Rect): Modifier = layout { m, _ ->
      val p = m.measure(Constraints.fixed(r.width.roundToInt(), r.height.roundToInt()))
      layout(0, 0) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
    }
  }
}
