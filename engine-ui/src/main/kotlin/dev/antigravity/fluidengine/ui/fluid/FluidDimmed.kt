package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quanto dura la dissolvenza di un controllo che si accende o si spegne, in millisecondi (scelta di Alessio del
 * 21/12/2026, in tutte le app). Cambia solo l'aspetto: il controllo risponde (o smette) e lo dice a TalkBack subito.
 */
internal const val FluidDimMillis: Int = 150

/**
 * Fin dove esce dalla sagoma ciò che un vetro disegna attorno a sé (l'ombra): lo strato della dissolvenza la contiene
 * tutta mentre va e viene, perché non si tagli su un bordo dritto.
 */
private val FluidDimReach = 72.dp

/**
 * Quanto è acceso un controllo, in ogni fotogramma: [on] vale uno da acceso, zero da spento, e fra i due passa in
 * [FluidDimMillis]. Si legge **solo in disegno**: cambiare non ricompone e non rimisura niente. Lo muove il nodo di chi
 * sbiadisce ([FluidDimmedNode], [FluidDimDriverElement]).
 */
@Stable
internal class FluidDim(enabled: Boolean, val disabledAlpha: Float) {
  /** Uno da acceso, zero da spento. */
  var on: Float by mutableFloatStateOf(if (enabled) 1f else 0f)
    private set

  /** Dove va: lo stato che l'app ha chiesto per ultimo. Lo scrive chi la muove, subito. */
  var target: Boolean = enabled

  private var fades = 0

  /** Vero mentre una dissolvenza è in corso, dall'istante in cui parte: la muove un nodo solo, anche se la leggono in due. */
  val moving: Boolean get() = fades > 0

  /** L'opacità di adesso: uno da acceso, [disabledAlpha] da spento, gli stessi numeri di sempre ai due capi. */
  val alpha: Float
    get() {
      val now = on
      return if (now >= 1f) 1f else if (now <= 0f) disabledAlpha else disabledAlpha + (1f - disabledAlpha) * now
    }

  /** A [target] subito. */
  fun land() {
    on = if (target) 1f else 0f
  }

  /** A [target] in [millis] da dove si trova; se a metà [still] diventa vero (il movimento ridotto), arriva subito. */
  suspend fun fade(millis: Int, still: () -> Boolean) {
    fades++
    try {
      animate(on, if (target) 1f else 0f, animationSpec = tween(millis, easing = LinearEasing)) { value, _ ->
        if (still()) throw FluidDimCut()
        on = value
      }
    } catch (_: FluidDimCut) {
      land()
    } finally {
      fades--
    }
  }
}

/** Ferma una dissolvenza in corso, che non chiede più fotogrammi. */
private class FluidDimCut : CancellationException("fluid dim cut")

/**
 * Il motore di un [FluidDim]: un nodo che vede cambiare «acceso» e fa partire la dissolvenza. Al primo disegno e col
 * movimento ridotto l'aspetto è subito quello d'arrivo; da fermo non chiede fotogrammi, e finché niente cambia non parte
 * nemmeno una coroutine. Se il nodo esce a metà, la luce arriva dov'era diretta.
 */
internal abstract class FluidDimMover : Modifier.Node(), CompositionLocalConsumerModifierNode {
  abstract val dim: FluidDim

  /** Falso se la luce la muove un altro nodo: questo la disegna e basta. */
  open val owns: Boolean get() = true
  private var job: Job? = null

  override fun onAttach() {
    if (owns && !dim.moving) dim.land()
  }

  override fun onDetach() {
    if (job?.isActive == true) dim.land()
    job = null
  }

  /** La luce di prima non è più di questo nodo: arriva dov'era diretta e non si muove più da qui. */
  protected fun leave() {
    if (job?.isActive == true) dim.land()
    job?.cancel()
    job = null
  }

  private fun millis(): Int = (FluidDimMillis * currentValueOf(LocalFluidMotionPolicy).specScale).roundToInt()

  protected fun go(enabled: Boolean) {
    if (!isAttached || enabled == dim.target) return
    val moving = dim
    moving.target = enabled
    job?.cancel()
    val millis = millis()
    // Partita subito, non al prossimo giro: un secondo nodo che si attacca in questo stesso fotogramma la trova già in moto.
    if (millis <= 0) moving.land() else job = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
      // Il movimento ridotto acceso a metà vale anche per la dissolvenza già partita.
      moving.fade(millis) { isAttached && millis() <= 0 }
    }
  }
}

/** Muove [dim] senza disegnare: per chi legge la sua opacità dentro un disegno che ha già (le facce della barra, il piano del vetro). */
internal fun Modifier.fluidDimDriver(dim: FluidDim, enabled: Boolean): Modifier = this then FluidDimDriverElement(dim, enabled)

private data class FluidDimDriverElement(val dim: FluidDim, val enabled: Boolean) : ModifierNodeElement<FluidDimDriverNode>() {
  override fun create() = FluidDimDriverNode(dim, enabled)

  override fun update(node: FluidDimDriverNode) {
    node.follow(dim)
    node.move(enabled)
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidDimDriver"
    properties["enabled"] = enabled
  }
}

private class FluidDimDriverNode(override var dim: FluidDim, private var enabled: Boolean) : FluidDimMover() {
  override fun onAttach() {
    super.onAttach()
    // Una luce che c'era già (il tasto della barra che passa a un altro posto) riparte da dov'è.
    go(enabled)
  }

  fun follow(dim: FluidDim) {
    if (this.dim === dim) return
    leave()
    this.dim = dim
  }

  fun move(enabled: Boolean) {
    this.enabled = enabled
    go(enabled)
  }
}

/**
 * La sfumatura di un controllo disattivato, **senza un livello di disegno suo** (F8.85), che arriva e se ne va in
 * [FluidDimMillis] (R40, scelta di Alessio del 21/12/2026).
 *
 * Sta al posto di `Modifier.alpha(if (enabled) 1f else …)`. Quello mette, da disattivato, un livello (`graphicsLayer`) in
 * modo `Auto`; dentro una `FluidScreen` — il cui corpo è registrato per il vetro delle barre — il primo disegno dopo che
 * il controllo si disattiva, e in diversi controlli anche dopo un cambio di tema da disattivato, usciva **vuoto** (o ne
 * mancava un pezzo): il controllo spariva per un fotogramma. È il difetto trovato da F8.80 per le righe delle impostazioni
 * ([fluidDimmedRow]).
 *
 * Qui non nasce nessun livello, nemmeno durante la dissolvenza: il disegno del controllo sta fra un `saveLayer` con
 * l'opacità e il suo `restore`, nella stessa registrazione della pagina. Si unisce tutto prima di sbiadire e si ferma ai
 * bordi, come con `Modifier.alpha`: **l'aspetto da disattivato è quello di prima** (il pomello non lascia intravedere la
 * pista, la scritta non si mescola col fondo del pulsante). Da attivo il controllo si disegna com'era, senza strato.
 *
 * Il nodo c'è anche da attivo, quindi la catena dei modificatori non cambia quando il controllo si spegne. Al primo
 * disegno e col movimento ridotto non c'è dissolvenza.
 */
internal fun Modifier.fluidDimmed(enabled: Boolean, disabledAlpha: Float): Modifier =
  this then FluidDimmedElement(enabled, disabledAlpha, null)

/** [fluidDimmedInShape] con una luce già di qualcun altro, che la muove: il vetro di un pezzo disegnato dal contenitore (FW-27). */
internal fun Modifier.fluidDimmedInShape(dim: FluidDim, shape: Shape): Modifier = this then FluidLitInShapeElement(dim, shape)

/**
 * [fluidDimmed] con una luce che muove qualcun altro ([fluidDimDriver]). Va dentro il livello di chi viaggia (la faccia di
 * un tasto della barra), al posto della sua `alpha`: un livello **appena nato** con l'opacità sotto uno esce vuoto al
 * primo disegno (F8.85), e il tasto spariva per un fotogramma.
 */
internal fun Modifier.fluidDimmed(dim: FluidDim): Modifier = this then FluidLitInShapeElement(dim, null)

private data class FluidLitInShapeElement(val dim: FluidDim, val shape: Shape?) : ModifierNodeElement<FluidDimmedNode>() {
  override fun create() = FluidDimmedNode(dim, shape, owns = false)
  override fun update(node: FluidDimmedNode) = node.follow(dim, shape)
  override fun InspectorInfo.inspectableProperties() {
    name = if (shape == null) "fluidDimmed" else "fluidDimmedInShape"
  }
}

/** L'elemento di [fluidDimmed] e di [fluidDimmedInShape] ([shape]): il vetro alla sua destra lo legge ([fluidDimmedOf]). */
internal data class FluidDimmedElement(
  val enabled: Boolean,
  val disabledAlpha: Float,
  val shape: Shape?,
) : ModifierNodeElement<FluidDimmedNode>() {
  override fun create() = FluidDimmedNode(FluidDim(enabled, disabledAlpha), shape)

  override fun update(node: FluidDimmedNode) = node.update(enabled, disabledAlpha, shape)

  override fun InspectorInfo.inspectableProperties() {
    name = if (shape == null) "fluidDimmed" else "fluidDimmedInShape"
    properties["enabled"] = enabled
    properties["disabledAlpha"] = disabledAlpha
  }
}

/**
 * La sfumatura nella sagoma ([fluidDimmedInShape]) scritta in [chain], o null: è così che un vetro disegnato da un
 * `FluidGlassContainer` sa di essere spento (FW-27) senza che ogni controllo debba dirglielo a parte. Pura.
 */
internal fun fluidDimmedOf(chain: Modifier): FluidDimmedElement? =
  chain.foldIn<FluidDimmedElement?>(null) { found, element ->
    if (element is FluidDimmedElement && element.shape != null) element else found
  }

internal class FluidDimmedNode(
  override var dim: FluidDim,
  private var shape: Shape?,
  override val owns: Boolean = true,
) : FluidDimMover(), DrawModifierNode {
  private val paint = Paint()
  private var clip: Path? = null
  private var clipBounds = Rect.Zero
  private var clipSize = Size.Unspecified
  private var clipDirection: LayoutDirection? = null
  private var clipDensity = 0f

  /** Vero da quando il nodo passa a un altro contenuto (una riga nuova di una lista pigra) fino a che quello è scritto. */
  private var reused = false

  override fun onReset() {
    reused = true
  }

  @OptIn(ExperimentalComposeUiApi::class)
  override fun onAttach() {
    super.onAttach()
    if (reused) sideEffect { reused = false }
  }

  fun follow(dim: FluidDim, shape: Shape?) {
    reshape(shape)
    if (this.dim !== dim) {
      this.dim = dim
      invalidateDraw()
    }
  }

  private fun reshape(shape: Shape?) {
    if (this.shape == shape) return
    this.shape = shape
    clipSize = Size.Unspecified
    invalidateDraw()
  }

  fun update(enabled: Boolean, disabledAlpha: Float, shape: Shape?) {
    reshape(shape)
    if (reused || !isAttached || dim.disabledAlpha != disabledAlpha) {
      // Un'altra riga nello stesso nodo, o un'opacità diversa: è un altro aspetto, non un controllo che si spegne. Nasce
      // già al suo posto, senza dissolvenza.
      leave()
      dim = FluidDim(enabled, disabledAlpha)
      invalidateDraw()
    } else {
      go(enabled)
    }
  }

  override fun ContentDrawScope.draw() {
    val on = dim.on
    if (on >= 1f) {
      drawContent()
      return
    }
    paint.alpha = dim.alpha
    val shape = shape
    if (shape == null) {
      drawIntoCanvas { canvas ->
        canvas.saveLayer(size.toRect(), paint)
        try {
          drawContent()
        } finally {
          canvas.restore()
        }
      }
      return
    }
    val outline = clipOf(shape)
    if (on <= 0f) {
      drawDimmedInOutline(outline, clipBounds, paint) { this@draw.drawContent() }
    } else {
      drawFadingInOutline(outline, clipBounds.inflate(FluidDimReach.toPx()), paint, outside = on) { this@draw.drawContent() }
    }
  }

  private fun ContentDrawScope.clipOf(shape: Shape): Path {
    val path = clip ?: Path().also { clip = it }
    if (clipSize != size || clipDirection != layoutDirection || clipDensity != density) {
      val outline = shape.createOutline(size, layoutDirection, this)
      path.rewind()
      path.addOutline(outline)
      clipBounds = outline.bounds
      clipSize = size
      clipDirection = layoutDirection
      clipDensity = density
    }
    return path
  }
}

/**
 * La dissolvenza di un vetro fra acceso e spento: [content] in uno strato con l'opacità di [paint], grande [bounds] (la
 * sagoma con attorno tutta la sua ombra), dove ciò che sta **fuori** da [clip] resta solo per [outside]. A uno è il vetro
 * acceso, a zero è [drawDimmedInOutline] (niente ombra): l'ombra se ne va con la dissolvenza invece di sparire di colpo.
 */
internal inline fun ContentDrawScope.drawFadingInOutline(clip: Path, bounds: Rect, paint: Paint, outside: Float, content: () -> Unit) {
  drawIntoCanvas { canvas ->
    canvas.saveLayer(bounds, paint)
    try {
      content()
      canvas.save()
      try {
        canvas.clipPath(clip, ClipOp.Difference)
        canvas.drawRect(bounds, fluidDimEraser(1f - outside))
      } finally {
        canvas.restore()
      }
    } finally {
      canvas.restore()
    }
  }
}

/** Il pennello che toglie [amount] di ciò che c'è già nello strato. */
internal fun fluidDimEraser(amount: Float): Paint = Paint().apply {
  color = Color.Black.copy(alpha = amount.coerceIn(0f, 1f))
  blendMode = BlendMode.DstOut
}

/** L'opacità di una faccia: vedi [FluidDim]. Per chi compone il proprio disegno e lo muove con [fluidDimDriver]. */
@Composable
internal fun rememberFluidDim(enabled: Boolean, disabledAlpha: Float): FluidDim =
  remember(disabledAlpha) { FluidDim(enabled, disabledAlpha) }

/**
 * Lo stato «acceso» come numero, uno o zero con la dissolvenza di [FluidDimMillis] in mezzo: per un'icona sola che cambia
 * **colore** e non opacità (una freccia che si spegne). Si legge in composizione: per un controllo intero c'è [fluidDimmed].
 */
@Composable
internal fun fluidEnabledAmount(enabled: Boolean): Float {
  val scale = LocalFluidMotionPolicy.current.specScale
  val goal = if (enabled) 1f else 0f
  val amount = remember { mutableFloatStateOf(goal) }
  // Il movimento ridotto acceso a metà chiude anche la dissolvenza già partita: è il valore che arriva, non solo quello
  // mostrato, così se il movimento torna subito dopo non c'è niente da riprendere.
  if (scale <= 0f) amount.floatValue = goal
  LaunchedEffect(goal, scale) {
    if (scale > 0f && amount.floatValue != goal) {
      animate(amount.floatValue, goal, animationSpec = tween((FluidDimMillis * scale).roundToInt(), easing = LinearEasing)) { value, _ ->
        amount.floatValue = value
      }
    }
  }
  return amount.floatValue
}
