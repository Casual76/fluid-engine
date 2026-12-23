package dev.antigravity.fluidglass.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import dev.antigravity.fluidglass.contract.MutableWorldInput
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone

/** Gli ingressi della sabbia: uno per tutto il percorso. I vetri vengono da [guide], il resto lo scrive il passo di adesso. */
@Stable
internal class JourneyInput(private val guide: GuideState, private val wake: () -> Unit) : MutableWorldInput {
  private var source: (() -> PlaceFrame?)? by mutableStateOf(null)
  private var chosenLight: Offset? by mutableStateOf(null)
  private var drawn: ImageBitmap? by mutableStateOf(null, neverEqualPolicy())
  private var scrolled by mutableFloatStateOf(0f)

  override val stones: List<Stone> get() = guide.stones
  override var hour by mutableFloatStateOf(7.5f)
  override var light: Offset?
    get() = chosenLight ?: guide.stones.firstOrNull()?.center
    set(value) { chosenLight = value }
  override var ripples: List<Ripple> by mutableStateOf(emptyList()); private set
  override var trace: ImageBitmap?
    get() = drawn
    set(value) { if (value != null || drawn != null) drawn = value }
  override val place: PlaceFrame? get() = source?.invoke()
  override var scroll: Float
    get() = scrolled
    set(value) { if (value != scrolled) { scrolled = value; guide.scrolled(-value) } }

  override fun showPlaces(source: (() -> PlaceFrame?)?) { this.source = source }

  override fun ripple(center: Offset, strength: Float) {
    if (guide.reducedMotion) return
    ripples = (ripples + Ripple(center, .02f, strength.coerceIn(0f, 1f))).takeLast(6)
    wake()
  }

  /** Vero finche' c'e' un'onda in vista. */
  fun advance(dt: Float): Boolean {
    if (ripples.isEmpty()) return false
    ripples = ripples.map { it.copy(age = it.age + dt) }.filter { it.age < RippleLife }
    return ripples.isNotEmpty()
  }

  /** Si lascia la fine scorsa: il vetro parte da dove si vede, e la sabbia vecchia resta com'e' finche' il fronte non l'ha coperta. */
  fun leaveScroll() = guide.absorbScroll()
  /** Ci si ripensa e si torna alla fine, che e' ancora scorsa di [scroll]. */
  fun returnScroll() = guide.adoptScroll(-scrolled)

  /** Il passaggio e' finito su [step]: quello che era del passo lasciato non serve piu'. */
  fun keepOnly(step: Step) {
    if (step != Step.Draw) trace = null
    if (step != Step.Sun) light = null
    if (step != Step.Place && step != Step.Collect && step != Step.Engine) source = null
    if (step != Step.Engine) scrolled = 0f
  }

  private companion object { const val RippleLife = 2.6f }
}
