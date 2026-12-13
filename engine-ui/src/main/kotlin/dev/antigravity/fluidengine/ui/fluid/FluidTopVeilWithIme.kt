package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import androidx.compose.ui.unit.lerp
import kotlin.math.max

/**
 * R38 · P-77 (PampAI) · Come si comporta il **velo in alto** della barra di una [FluidScreen] mentre la tastiera è
 * aperta: il bordo dello scorrimento sotto la riga dei tasti o, dove quello non c'è, la fascia di vetro di ripiego.
 *
 * Di serie ([Unchanged]) il velo è quello di sempre, con o senza tastiera. Con [ControlRow] la coda del velo sotto la
 * riga dei tasti si accorcia fino a una rampa di 0,2 altezze di tasto (9,2 dp con i tasti da 46), e il contenuto sotto
 * torna nitido: serve a una schermata che con la tastiera aperta ha pochi dp fra la barra e la tastiera (la chat di
 * PampAI sul telefono in orizzontale), dove un composer nell'`overlay` finirebbe sotto la parte densa del velo. Dietro
 * la riga dei tasti il velo e la sfocatura restano quelli di serie: titolo e tasti si leggono come sempre.
 *
 * Il passaggio segue la tastiera fotogramma per fotogramma (la frazione aperta dell'animazione dell'IME), quindi senza
 * salti; col movimento ridotto ([LocalFluidMotionPolicy]) il velo passa in una volta, quando la tastiera comincia ad
 * aprirsi o a chiudersi. Una tastiera già aperta che cambia altezza (suggerimenti, emoji, un'altra tastiera) non lo
 * riallunga: con [ControlRow] resta accorciato, con [controlRowWhenTight] alla soglia passa con la tastiera, senza salti.
 * [FluidScreenDefaults.topOverlayInset] segue il velo vero, anche a metà.
 *
 * Dietro la riga dei tasti il velo resta quello di serie, mai meno: la striscia accorcia solo il suo profilo oltre il
 * bordo dei tasti, la fascia di ripiego taglia la coda con una maschera in coordinate assolute, senza cambiare misura.
 *
 * Vale nella schermata da sola e nella barra dell'host delle pagine (`FluidPageHost`, `FluidNavHost`), che la legge
 * dalla pagina della barra. Non riguarda la barra di [FluidCollapsingHeader] né quella di una pagina che non è una
 * [FluidScreen].
 */
@Immutable
class FluidTopVeilWithIme private constructor(
  internal val mode: Int,
  /** Lo spazio che la schermata chiede fra la fine del velo intero e la tastiera; solo per [controlRowWhenTight]. */
  val roomNeeded: Dp,
) {
  override fun equals(other: Any?): Boolean =
    other is FluidTopVeilWithIme && other.mode == mode && other.roomNeeded == roomNeeded

  override fun hashCode(): Int = 31 * mode + roomNeeded.hashCode()

  override fun toString(): String = when (mode) {
    ModeUnchanged -> "FluidTopVeilWithIme.Unchanged"
    ModeControlRow -> "FluidTopVeilWithIme.ControlRow"
    else -> "FluidTopVeilWithIme.controlRowWhenTight($roomNeeded)"
  }

  companion object {
    internal const val ModeUnchanged = 0
    internal const val ModeControlRow = 1
    internal const val ModeWhenTight = 2

    /** Di serie: il velo resta quello di sempre, anche con la tastiera aperta. */
    val Unchanged: FluidTopVeilWithIme = FluidTopVeilWithIme(ModeUnchanged, 0.dp)

    /** Mentre la tastiera è aperta il velo si accorcia alla riga dei tasti, sempre. */
    val ControlRow: FluidTopVeilWithIme = FluidTopVeilWithIme(ModeControlRow, 0.dp)

    /**
     * Come [ControlRow], ma solo quando lo spazio fra la fine del velo intero
     * ([FluidScreenDefaults.topOverlayInset] senza tastiera) e la cima della tastiera aperta è meno di [roomNeeded]:
     * per esempio l'altezza del composer con le sue pillole. Si decide con l'altezza a cui la tastiera arriva, non a
     * metà animazione, quindi la scelta non cambia mentre la tastiera sale. Conta la schermata alta quanto la finestra,
     * come una [FluidScreen] a tutto schermo: se l'app la restringe già con la tastiera (`imePadding()` attorno alla
     * schermata, `adjustResize` senza edge-to-edge), la tastiera conta due volte e il velo si accorcia prima del dovuto.
     */
    fun controlRowWhenTight(roomNeeded: Dp): FluidTopVeilWithIme {
      require(roomNeeded.value.isFinite() && roomNeeded >= 0.dp) { "lo spazio chiesto è finito e non negativo: $roomNeeded" }
      return FluidTopVeilWithIme(ModeWhenTight, roomNeeded)
    }
  }
}

/** La coda più corta del velo in alto con la tastiera aperta, in altezze di tasto: la rampa sotto la riga dei tasti. */
internal const val FluidTopVeilImeTail: Float = 0.2f

/**
 * Quanto è accorciato adesso il velo in alto della schermata (0 = intero, 1 = alla riga dei tasti), letto **al disegno**
 * e da [FluidScreenDefaults.topOverlayInset]. Lo dà [FluidScreen]; fuori, nessun accorciamento.
 */
internal val LocalFluidTopVeilShortening = staticCompositionLocalOf<State<Float>> { NoTopVeilShortening }

internal object NoTopVeilShortening : State<Float> {
  override val value: Float get() = 0f
}

/**
 * Quanto accorciare il velo, puro (vedi [FluidTopVeilWithIme]). [nowPx] è la tastiera adesso, [sourcePx] e [targetPx] da
 * dove a dove va la sua animazione (uguali a [nowPx] quando è ferma). [roomPx] è lo spazio sotto il velo intero senza
 * tastiera (l'altezza della schermata meno il velo), [neededPx] quello che la schermata chiede.
 */
internal fun fluidTopVeilShortening(
  mode: Int,
  reducedMotion: Boolean,
  nowPx: Int,
  sourcePx: Int,
  targetPx: Int,
  roomPx: Float,
  neededPx: Float,
): Float {
  if (mode == FluidTopVeilWithIme.ModeUnchanged) return 0f
  // Dalla revisione indipendente: la tastiera già aperta che cambia altezza (la striscia dei suggerimenti, le emoji,
  // un'altra tastiera) anima da un'altezza aperta all'altra. Non è un'apertura: la frazione `now / open` faceva
  // riallungare il velo di un quarto della coda e poi tornare corto, e alla soglia di `controlRowWhenTight` saltare.
  if (sourcePx > 0 && targetPx > 0 && sourcePx != targetPx) {
    if (mode == FluidTopVeilWithIme.ModeControlRow) return 1f
    // Alla soglia si passa da una decisione all'altra con la tastiera, in modo continuo (in una volta col movimento ridotto).
    val from = if (roomPx - sourcePx < neededPx) 1f else 0f
    val to = if (roomPx - targetPx < neededPx) 1f else 0f
    if (from == to || reducedMotion) return to
    val p = ((nowPx - sourcePx).toFloat() / (targetPx - sourcePx)).coerceIn(0f, 1f)
    return from + (to - from) * p
  }
  // L'altezza della tastiera aperta in questo passaggio: dove arriva aprendosi, da dove parte chiudendosi. Anche [nowPx],
  // per una tastiera arrivata senza animazione (inserti applicati in una volta, dove sorgente e bersaglio restano indietro).
  val open = max(nowPx, max(sourcePx, targetPx))
  if (open <= 0) return 0f
  if (mode == FluidTopVeilWithIme.ModeWhenTight && roomPx - open >= neededPx) return 0f
  // Col movimento ridotto in una volta: accorciato appena la tastiera va verso l'aperto (o è aperta e ferma), intero
  // appena comincia a chiudersi.
  if (reducedMotion) return if (targetPx > 0 || nowPx > 0 && sourcePx == targetPx) 1f else 0f
  return (nowPx.toFloat() / open).coerceIn(0f, 1f)
}

/**
 * La coda del velo sotto la riga dei tasti, accorciata di [shortening]: da [full] (la coda di serie) alla rampa più corta
 * ([FluidTopVeilImeTail] altezze di tasto), mai più lunga di [full]. A zero è [full].
 */
internal fun fluidTopVeilTail(full: Dp, shortening: Float, controlHeight: Dp = FluidScrollEdgeDefaults.ControlHeight): Dp {
  if (!(shortening > 0f)) return full
  val shortest = minOf(full, controlHeight * FluidTopVeilImeTail)
  return lerp(full, shortest, shortening.coerceAtMost(1f))
}

/**
 * Lo stato dell'accorciamento per una schermata alta [screenHeight], letto fuori dalla composizione: la schermata non si
 * ricompone mentre la tastiera sale, la ricompone solo chi legge [FluidScreenDefaults.topOverlayInset].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberFluidTopVeilShortening(option: FluidTopVeilWithIme, screenHeight: Dp): State<Float> {
  if (option.mode == FluidTopVeilWithIme.ModeUnchanged) return NoTopVeilShortening
  val density = LocalDensity.current
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val ime = WindowInsets.ime
  val source = WindowInsets.imeAnimationSource
  val target = WindowInsets.imeAnimationTarget
  val full = fluidTopBarChromeHeight(fluidTopChromeInset(), fluidChromeScrollEdge())
  val roomPx = with(density) { if (screenHeight.isFinite) (screenHeight - full).toPx() else Float.POSITIVE_INFINITY }
  val neededPx = with(density) { option.roomNeeded.toPx() }
  return remember(option.mode, reduced, density, roomPx, neededPx, ime, source, target) {
    derivedStateOf {
      fluidTopVeilShortening(
        mode = option.mode,
        reducedMotion = reduced,
        nowPx = ime.getBottom(density),
        sourcePx = source.getBottom(density),
        targetPx = target.getBottom(density),
        roomPx = roomPx,
        neededPx = neededPx,
      )
    }
  }
}
