package dev.antigravity.fluidglass.steps.s03

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.guide.StepIcons
import kotlin.math.max
import kotlin.math.min

/**
 * Passo 3, «Trascinalo all'ombra» (design 3.1). La duna: sopra giallo, sotto viola. La targa e' vetro smerigliato, e passa da chiara a scura
 * da sola quando attraversa il confine: la scritta e il simbolo cambiano **insieme** all'inchiostro, perche' ascoltano lo stesso lato che
 * l'engine ha deciso (`guide.isOnDark`). Risponde solo chi tocca la targa.
 */
internal class ShadeScene : StepScene {
  override val step = Step.Shade
  /** Solo per le prove del contrasto: spento, sul vetro non si scrive niente. */
  var words by mutableStateOf(true)

  /** Dove l'ha lasciata il dito: la quota sulla larghezza, e la distanza dal confine in dp della sabbia. Cosi' girando il tablet resta dal suo lato. */
  private var spotX = Float.NaN
  private var above = 0f
  /** La persona l'ha mossa: solo allora un cambio di lato conta, e fa sentire il colpo. */
  private var moved = false
  private var wasSunny = false
  private var said: Boolean? = null
  private var gesture: InviteGesture? = null

  override fun pose(stage: Stage): GuidePose = posed(stage, shaded = false)
  override fun poseNow(stage: Stage): GuidePose = if (spotX.isNaN()) pose(stage) else at(stage, spot(stage))

  /**
   * La targa dove il disegno la vuole, al sole o all'ombra: dove li' toccherebbe un tasto, il numero o la frase (mezzo telefono, testo al 200%),
   * spostata dentro la sua zona (`stage.sunny`, `stage.shady`) e, se non basta, piu' piccola.
   */
  internal fun posed(stage: Stage, shaded: Boolean): GuidePose {
    val y = stage.size.height * if (shaded) (if (stage.landscape) ShadeWide else ShadeTall) else (if (stage.landscape) SunnyWide else SunnyTall)
    return stage.fit(step, at(stage, Offset(stage.size.width / 2f, y)), if (shaded) stage.shady else stage.sunny)
  }

  private fun centreOf(stage: Stage, shaded: Boolean): Offset = posed(stage, shaded).pieces.first().frame.center

  private fun at(stage: Stage, center: Offset): GuidePose = slab(stage, center, room(stage).plate)

  private fun slab(stage: Stage, center: Offset, size: Size): GuidePose {
    val w = size.width / stage.unit; val h = size.height / stage.unit
    return GuidePose(listOf(stage.slab(center.x / stage.unit, center.y / stage.unit, w, h, h / 2f)), GuideMaterial.Plate)
  }

  /** La misura della targa in una finestra, e dove puo' stare il suo centro. */
  private class Room(val stage: Stage, val plate: Size, val low: Offset, val high: Offset)
  private var room: Room? = null

  /**
   * Contati una volta per finestra, non a ogni movimento del dito. La misura e' **una sola** per le due zone, o la targa cambierebbe grandezza
   * attraversando il confine. Dove la zona piu' bassa non basta (testo al 200%, mezzo telefono) la targa si assottiglia ma resta larga: stretta
   * in proporzione, la scritta al 200% usciva piu' piccola di quella normale. Il centro sta in [Stage.free], cosi' trascinandola non va mai
   * sopra un tasto, il numero o la frase.
   */
  private fun room(stage: Stage): Room {
    room?.takeIf { it.stage == stage }?.let { return it }
    val (w, h) = plate(stage); val free = stage.free(step)
    val zone = min(stage.sunny.height, stage.shady.height)
    val size = Size(min(stage.px(w), free.width), min(stage.px(h), zone).coerceAtLeast(stage.px(Thinnest)))
    fun axis(from: Float, until: Float, half: Float): Pair<Float, Float> =
      if (from + half > until - half) (from + until) / 2f to (from + until) / 2f else from + half to until - half
    val x = axis(free.left, free.right, size.width / 2f); val y = axis(free.top, free.bottom, size.height / 2f)
    return Room(stage, size, Offset(x.first, y.first), Offset(x.second, y.second)).also { room = it }
  }

  private fun remember(stage: Stage, center: Offset) {
    spotX = center.x / stage.size.width
    above = center.y / stage.unit - boundary(stage, center.x / stage.unit)
  }

  private fun spot(stage: Stage): Offset {
    val x = spotX * stage.size.width
    val y = (boundary(stage, x / stage.unit) + above) * stage.unit
    val room = room(stage)
    return Offset(x.coerceIn(room.low.x, room.high.x), y.coerceIn(room.low.y, room.high.y))
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val haptics = rememberFluidHaptics()
    // Il lato e' quello che il contratto da': l'engine lo decide, e con lui cambiano insieme inchiostro, parola e simbolo.
    val dark = guide.isOnDark

    LaunchedEffect(isActive, dark) {
      if (!isActive) return@LaunchedEffect
      if (!dark) wasSunny = true
      if (moved && said != null && said != dark) haptics.play(FluidHapticEvent.Threshold)
      said = dark
      // Riuscito al primo giro: prima deve essere stata chiara.
      if (dark && wasSunny && moved) done()
    }

    Box(Modifier.fillMaxSize().pointerInput(stage) { drags(scope) })
    val word = stringResource(if (dark) R.string.shade_shade else R.string.shade_sun)
    val label = stringResource(R.string.action_shade)
    Box(
      Modifier.onPiece(0)
        .onKeyEvent { e ->
          val down = when (e.key) { Key.DirectionDown -> true; Key.DirectionUp -> false; else -> return@onKeyEvent false }
          if (e.type == KeyEventType.KeyDown) scope.send(down)
          true
        }
        .action(label) { scope.send(!inShade(scope.stage, scope.guide.pieces.first().frame.center)) }
        .semantics { stateDescription = word },
    )
    // L'engine sceglie fra il colore di testo del tema (dalla parte del tema) e il suo (dall'altra): quello del tema glielo si dice qui, o in
    // tema scuro resta il nero di serie di Compose, e «All'ombra» usciva nera sulla targa scura.
    if (words) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      OnGlass(0, Modifier) { Words(stage, dark) }
    }
  }

  @Composable
  private fun Words(stage: Stage, dark: Boolean) {
    val sunny = stringResource(R.string.shade_sun); val shady = stringResource(R.string.shade_shade)
    val measurer = rememberTextMeasurer(); val density = stage.density
    val base = stage.type(if (stage.landscape) 33f else 27f)
    val style = remember { TextStyle(fontFamily = Gabarito, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.028f).em, lineHeight = 1f.em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)) }
    val px = with(density) { base.toPx() }
    // Il corpo si stringe fino a far stare la scritta piu' lunga, con il simbolo, dentro la targa.
    val size = room(stage).plate
    val fit = remember(stage, size, sunny, shady, measurer) {
      val widest = maxOf(measurer.measure(sunny, style.copy(fontSize = base)).size.width, measurer.measure(shady, style.copy(fontSize = base)).size.width)
      // La scritta sta nella larghezza, e non puo' essere piu' alta di quanto la targa lascia.
      minOf(1f, (size.width - stage.px(Padding)) / (widest + IconShare * px + stage.px(Gap)), size.height * HighShare / (IconShare * px))
    }
    val icon = with(density) { (px * fit * IconShare).toDp() }
    // Larga quanto le serve, non quanto il pezzo: il riquadro ha la misura del pezzo **d'arrivo**, che lasciando il passo e' una goccia stretta,
    // e la scritta che sta svanendo si tagliava («Al sol»). La scritta resta testo vero: la leggono il lettore di schermo e le prove della regola
    // «niente si sovrappone».
    Row(Modifier.wrapContentWidth(unbounded = true).semantics { testTag = WordsTag }, verticalAlignment = Alignment.CenterVertically) {
      FluidIcon(if (dark) StepIcons.Moon else StepIcons.Sun, null, size = icon)
      Spacer(Modifier.width(with(density) { stage.px(Gap).toDp() }))
      BasicText(if (dark) shady else sunny, style = style.copy(color = LocalContentColor.current, fontSize = base * fit), maxLines = 1, softWrap = false)
    }
  }

  // --- il dito

  private suspend fun PointerInputScope.drags(scope: StepScope) = awaitEachGesture {
    val down = awaitFirstDown()
    val guide = scope.guide
    if (guide.pieceAt(down.position, scope.stage.px(Slop)) != 0) return@awaitEachGesture
    val start = guide.pieces[0].frame.center
    val grip = start - down.position
    val tracker = VelocityTracker(); tracker.addPosition(down.uptimeMillis, down.position)
    var held = false; var lifted = false
    guide.press(0, true)
    down.consume()
    try {
      while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        // Un gesto che il sistema annulla arriva come un «su» gia' consumato: non e' un rilascio, e non lancia niente.
        if (!c.pressed) { lifted = !c.isConsumed; break }
        if (!c.positionChanged()) continue
        tracker.addPosition(c.uptimeMillis, c.position)
        val to = within(scope.stage, c.position + grip, start)
        held = true; moved = true; remember(scope.stage, to)
        guide.hold(0, to)
        c.consume()
      }
    } finally {
      guide.press(0, false)
      if (held) scope.release(if (lifted) tracker.calculateVelocity().let { Offset(it.x, it.y) } else Offset.Zero)
    }
  }

  private fun StepScope.release(velocity: Offset) {
    val now = guide.pieces.firstOrNull()?.frame?.center ?: return
    val asked = now + velocity * Fling
    val to = within(stage, asked, now)
    remember(stage, to)
    guide.steer(at(stage, to), carried(stage, to, asked, velocity * Carried), GuideSpring.Release)
  }

  /**
   * Lo slancio non porta la targa fuori: contro il limite a cui e' gia' fermata non ne ha, e altrove e' solo quello che la molla smaltisce prima di
   * arrivarci. Senza, il dito che continua a correre oltre il bordo la spingeva fuori dallo schermo al rilascio.
   */
  private fun carried(stage: Stage, to: Offset, asked: Offset, velocity: Offset): Offset {
    val room = room(stage); val low = room.low; val high = room.high
    val spare = stage.px(Overshoot)
    fun axis(v: Float, at: Float, wanted: Float, from: Float, until: Float): Float {
      if ((wanted - at) * v > 0f) return 0f
      val room = max(0f, if (v < 0f) at - from + spare else until - at + spare)
      return v.coerceIn(-room * Gain, room * Gain)
    }
    return Offset(axis(velocity.x, to.x, asked.x, low.x, high.x), axis(velocity.y, to.y, asked.y, low.y, high.y))
  }

  /** La targa resta fra i comandi in alto e la frase. Chi parte fuori (il sole di lato) non salta dentro di colpo. */
  private fun within(stage: Stage, center: Offset, from: Offset): Offset {
    val room = room(stage); val low = room.low; val high = room.high
    return Offset(center.x.coerceIn(min(low.x, from.x), max(high.x, from.x)), center.y.coerceIn(min(low.y, from.y), max(high.y, from.y)))
  }

  // --- tastiera e lettore di schermo

  private fun StepScope.send(toShade: Boolean) {
    if (!isActive) return
    val to = centreOf(stage, toShade)
    moved = true
    remember(stage, to)
    guide.steer(at(stage, to))
  }

  // --- l'invito

  override fun invite(scope: StepScope): InviteGesture = gesture ?: InviteGesture { u ->
    val stage = scope.stage
    val from = if (spotX.isNaN()) centreOf(stage, shaded = false) else spot(stage)
    // La pagina porta il dito un poco di lato e sotto: dove la targa finirebbe su qualcosa, dove va davvero.
    val shade = centreOf(stage, shaded = true); val room = room(stage)
    val to = Offset((shade.x + stage.px(if (stage.landscape) 70f else 8f)).coerceIn(room.low.x, room.high.x), shade.y)
    lerp(from, to, u)
  }.also { gesture = it }

  internal companion object {
    /** Il segno con cui le prove trovano la scritta sulla targa: il lettore di schermo non lo sente. */
    const val WordsTag = "fg4:targa-scritta"
    private const val SunnyTall = .255f
    private const val SunnyWide = .27f
    private const val ShadeTall = .64f
    private const val ShadeWide = .72f
    /** Quanto dito intorno alla targa vale ancora, in dp della sabbia. */
    private const val Slop = 16f
    /** Lancio della pagina: la targa va avanti di 80 ms e tiene il 40% della velocita'. */
    private const val Fling = .08f
    private const val Carried = .4f
    /** Quanto puo' sporgere dal limite nel rimbalzo, in dp della sabbia, e quanta velocita' per pixel di spazio la molla [GuideSpring.Release] smaltisce. */
    private const val Overshoot = 4f
    private const val Gain = 24f
    private const val Padding = 56f
    private const val Gap = 10f
    private const val IconShare = 1.22f
    /** Quanta altezza della targa puo' prendere il simbolo. */
    private const val HighShare = .62f
    /** La targa non si assottiglia sotto questa altezza, in dp della sabbia: la si deve poter prendere col dito. */
    private const val Thinnest = 44f

    /** La targa del disegno, in dp della sabbia; in una finestra stretta [posed] la rimpicciolisce. Col testo grande si allarga, o la scritta resterebbe piccola come le altre. */
    fun plate(stage: Stage): Pair<Float, Float> = when {
      stage.landscape -> if (stage.largeText) 340f to 104f else 300f to 96f
      stage.largeText -> min(stage.width - 2f * stage.margin, 312f) to 96f
      else -> 236f to 80f
    }

    /** Il confine fra sole e ombra a [x], in dp della sabbia: la duna della sabbia. */
    fun boundary(stage: Stage, x: Float): Float = stage.sand.dune.let { d -> d[0] + d[1] * kotlin.math.sin(x * d[2] + d[3]) }

    /** Vero se il centro, in pixel, sta sotto il confine. */
    fun inShade(stage: Stage, center: Offset): Boolean = center.y / stage.unit > boundary(stage, center.x / stage.unit)
  }
}
