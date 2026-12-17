/*
 * LA SFOCATURA DI CIÒ CHE IL PIANO SPOSTA (R39-AF, richiesta di Alessio del 17 dicembre 2026).
 *
 * «Il tasto aggiorna si sposta da destra verso sinistra, ma senza sfocarsi nel movimento»: un tasto che il piano porta da
 * un posto a un altro si sfoca in proporzione alla sua velocità, soprattutto nel verso del moto. Nitido da fermo, morbido
 * quando corre, di nuovo nitido quando arriva. Il conto è uno solo, qui, e lo usano le icone in viaggio della barra
 * dichiarata (`FluidToolbarTravellingButton`) e il contenuto dei pezzi di [FluidGlassContainer] (`driveContents`).
 *
 * Le regole:
 *  - si sfoca solo ciò che cambia posto **da solo**: non chi resta al suo posto in un vetro che respira o rincula, non chi
 *    segue il dito, niente col movimento ridotto (lì non c'è viaggio) e sotto Android 12;
 *  - mai due sfocature sommate: dove il contenuto è già sfocato per conto suo (uno scambio, l'ammorbidimento di chi resta)
 *    si vede la più grande delle due ([fluidMotionBlurExtra]);
 *  - un viaggio interrotto riparte dalla sfocatura che c'era: [FluidMotionBlur] la insegue con [FluidMotionBlurDefaults.TauMs].
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object FluidMotionBlurDefaults {
  /**
   * **La forza**: la σ a cui tende un tasto velocissimo, in frazione della sagoma dell'icona, come
   * [GlassContentDefaults.PeakBlur]. È l'unico numero da ritoccare per averne di più o di meno: scala tutta la curva.
   */
  const val Peak: Float = 0.15f

  /** Quante volte [Peak] vale la variante `strong` della manopola `barmotion`. */
  const val StrongGain: Float = 1.6f

  /**
   * La velocità (dp al secondo) a cui la σ è al 71% di [Peak]. Sotto cresce in proporzione, sopra si ferma piano. È quella
   * di «aggiorna» nel video di Alessio: un tasto che fa un posto (58 dp) mentre un altro gli nasce accanto tocca al più 160 dp
   * al secondo, e lì è morbido poco meno di chi resta in un vetro che cambia ([GlassContentDefaults.KeptSoftness]).
   */
  const val FullSpeedDp: Float = 160f

  /** Quanta sfocatura c'è di traverso, rispetto a quella nel verso del moto: zero dà una striscia, uno una macchia tonda. */
  const val Cross: Float = 0.3f

  /** In quanto tempo la sfocatura insegue la velocità, in millisecondi: assorbe lo scalino di un viaggio che si inverte. */
  const val TauMs: Float = 24f

  /** Sotto questa σ (frazione della sagoma) il tasto è nitido: meno di un ventesimo di pixel. */
  const val Still: Float = 0.0005f
}

/** Le varianti della manopola `barmotion`. */
internal enum class FluidMotionBlurStrength(val gain: Float) {
  Off(0f), Soft(1f), Strong(FluidMotionBlurDefaults.StrongGain)
}

/**
 * La manopola `barmotion` di `gallery.tune` (`off`, `soft` di serie, `strong`): solo nelle build di debug, dalla porta unica
 * `FluidGlassDiagnostics.tuneLiquidProfile`. Vale dal fotogramma dopo, anche a viaggio avviato.
 */
internal object FluidMotionBlurTuning {
  const val Knob: String = "barmotion"
  val Values: List<String> = listOf("off", "soft", "strong")

  var strength: FluidMotionBlurStrength by mutableStateOf(FluidMotionBlurStrength.Soft)
    private set

  /** La variante chiesta da [knobs], o null se la manopola manca o il valore non si riconosce. Pura. */
  fun parse(knobs: Map<String, String>?): FluidMotionBlurStrength? {
    val raw = knobs?.entries?.firstOrNull { it.key.trim().lowercase() == Knob }?.value ?: return null
    return FluidMotionBlurStrength.entries.firstOrNull { it.name.lowercase() == raw.trim().lowercase() }
  }

  /** Applica la manopola (senza, o sconosciuta, torna di serie) e restituisce quella presa. */
  fun apply(knobs: Map<String, String>?): Map<String, String> {
    val taken = parse(knobs)
    strength = taken ?: FluidMotionBlurStrength.Soft
    return if (taken == null) emptyMap() else mapOf(Knob to taken.name.lowercase())
  }
}

/**
 * La σ di un tasto che corre a [speedDp] dp al secondo, in frazione della sagoma: in proporzione alla velocità finché è
 * lento, poi si ferma piano a [FluidMotionBlurDefaults.Peak]. Pura.
 */
internal fun fluidMotionBlurOf(speedDp: Float, gain: Float = 1f): Float {
  val x = abs(speedDp) / FluidMotionBlurDefaults.FullSpeedDp
  if (!x.isFinite() || x <= 0f) return 0f
  return FluidMotionBlurDefaults.Peak * gain * x / sqrt(1f + x * x)
}

/**
 * La σ da aggiungere a un contenuto già sfocato di [own] perché in tutto se ne veda [wanted]: due gaussiane in fila fanno
 * la radice della somma dei quadrati, quindi qui il totale è la più grande delle due, mai la somma. Pura.
 */
internal fun fluidMotionBlurExtra(wanted: Float, own: Float): Float =
  if (wanted <= own) 0f else if (own <= 0f) wanted else sqrt(wanted * wanted - own * own)

/**
 * La sfocatura di movimento di un tasto, fotogramma per fotogramma: guarda dove sta ([step]) sull'orologio del suo viaggio,
 * ne ricava la velocità e insegue la σ che le corrisponde. [x] e [y] sono le σ lungo i due assi, in frazione della sagoma.
 * Non è uno stato: chi disegna è già abbonato al fotogramma del viaggio. Lo stesso istante due volte non cambia niente.
 */
internal class FluidMotionBlur {
  var x: Float = 0f
    private set
  var y: Float = 0f
    private set
  val sharp: Boolean get() = x == 0f && y == 0f

  private var lastMs = Double.NaN
  private var lastX = 0f
  private var lastY = 0f

  /**
   * Il tasto sta in ([xDp], [yDp]) all'istante [tMs]. [moving] falso: non si sposta da solo (è fermo al suo posto, segue il
   * dito, sta uscendo), e la sfocatura che aveva si spegne.
   */
  fun step(xDp: Float, yDp: Float, tMs: Double, moving: Boolean) {
    if (!tMs.isFinite() || !xDp.isFinite() || !yDp.isFinite()) return rest()
    val dt = tMs - lastMs
    if (!dt.isFinite() || dt < 0.0) {
      lastMs = tMs
      lastX = xDp
      lastY = yDp
      return
    }
    if (dt == 0.0) return
    val vx = ((xDp - lastX) / dt * 1000.0).toFloat()
    val vy = ((yDp - lastY) / dt * 1000.0).toFloat()
    lastMs = tMs
    lastX = xDp
    lastY = yDp
    val speed = hypot(vx, vy)
    val wanted = if (moving) fluidMotionBlurOf(speed, FluidMotionBlurTuning.strength.gain) else 0f
    val along = if (speed > 0f) abs(vx) / speed else 0f
    val across = if (speed > 0f) abs(vy) / speed else 0f
    val follow = (1.0 - exp(-dt / FluidMotionBlurDefaults.TauMs)).toFloat()
    x = settled(x + (wanted * max(along, FluidMotionBlurDefaults.Cross) - x) * follow, wanted)
    y = settled(y + (wanted * max(across, FluidMotionBlurDefaults.Cross) - y) * follow, wanted)
  }

  /** Fermo: nitido, e il prossimo viaggio parte da zero. */
  fun rest() {
    x = 0f
    y = 0f
    lastMs = Double.NaN
  }

  private fun settled(value: Float, wanted: Float): Float =
    if (wanted < FluidMotionBlurDefaults.Still && value < FluidMotionBlurDefaults.Still) 0f else value
}

/**
 * Gli effetti della sfocatura di movimento: una tavola sola per tutto il processo, riempita la prima volta che un valore
 * serve e poi riusata, a passi di un ottavo di pixel di σ (sotto il mezzo pixel di HWUI ogni passo è la mescola di
 * [glassContentBlurEffect], così l'arrivo a nitido non ha lo scalino). Solo dal filo principale, in disegno.
 */
internal object FluidMotionBlurEffects {
  private const val StepsPerPx = 8f
  private const val MaxIndex = 255
  private val rows = arrayOfNulls<Array<RenderEffect?>>(MaxIndex + 1)

  fun at(sigmaXPx: Float, sigmaYPx: Float): RenderEffect? {
    val ix = index(sigmaXPx)
    val iy = index(sigmaYPx)
    if (ix == 0 && iy == 0) return null
    val row = rows[ix] ?: arrayOfNulls<RenderEffect>(MaxIndex + 1).also { rows[ix] = it }
    // Un asse a zero farebbe rinunciare [glassContentBlurEffect]: prende il passo più piccolo, sotto il pixel.
    return row[iy] ?: glassContentBlurEffect(max(ix, 1) / StepsPerPx, max(iy, 1) / StepsPerPx).also { row[iy] = it }
  }

  private fun index(sigmaPx: Float): Int =
    if (sigmaPx > 0f) (sigmaPx * StepsPerPx).roundToInt().coerceAtMost(MaxIndex) else 0
}

/** Chi raccoglie le sfocature proprie del contenuto di un pezzo: il nodo che lo disegna ([fluidGlassOwnBlur]). */
internal interface FluidGlassOwnBlurHost : TraversableNode {
  val ownBlurs: MutableList<() -> Float>
  override val traverseKey: Any get() = FluidGlassOwnBlurKey
}

private object FluidGlassOwnBlurKey

/**
 * Questo contenuto si sfoca per conto suo di [sigmaPx] (lo scambio di un'icona, la pressione): lo dice al pezzo del piano
 * che lo porta, che non gli somma la sfocatura del movimento. Fuori da un pezzo non fa niente. [sigmaPx] riceve la
 * densità e si legge in disegno, solo mentre il pezzo si sta muovendo.
 */
internal fun Modifier.fluidGlassOwnBlur(sigmaPx: (density: Float) -> Float): Modifier = this then FluidGlassOwnBlurElement(sigmaPx)

private class FluidGlassOwnBlurElement(val sigmaPx: (Float) -> Float) : ModifierNodeElement<FluidGlassOwnBlurNode>() {
  override fun create() = FluidGlassOwnBlurNode(sigmaPx)
  override fun update(node: FluidGlassOwnBlurNode) {
    node.sigmaPx = sigmaPx
  }
  override fun equals(other: Any?): Boolean = other is FluidGlassOwnBlurElement && other.sigmaPx === sigmaPx
  override fun hashCode(): Int = sigmaPx.hashCode()
  override fun InspectorInfo.inspectableProperties() {
    name = "fluidGlassOwnBlur"
  }
}

private class FluidGlassOwnBlurNode(var sigmaPx: (Float) -> Float) : Modifier.Node() {
  private var host: FluidGlassOwnBlurHost? = null
  private val read: () -> Float = { sigmaPx(requireDensity().density) }

  override fun onAttach() {
    host = findNearestAncestor(FluidGlassOwnBlurKey) as? FluidGlassOwnBlurHost
    host?.ownBlurs?.add(read)
  }

  override fun onDetach() {
    host?.ownBlurs?.remove(read)
    host = null
  }
}
