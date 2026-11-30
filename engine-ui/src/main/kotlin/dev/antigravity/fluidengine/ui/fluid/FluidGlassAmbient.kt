package dev.antigravity.fluidengine.ui.fluid

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.glass.quality.android.glassWindowFor

/**
 * La vita d'ambiente (F9.15c): il permesso, e il modo, di muoversi da soli a pagina ferma.
 *
 * Un'animazione d'ambiente è quella che un elemento fa per conto suo quando nessuno tocca niente: il respiro del logo di
 * Aria a riposo, un luccichio. Non è la risposta a un gesto, quindi si paga a ogni secondo in cui la pagina è aperta, e
 * su un telefono che fatica è la prima cosa a cui rinunciare. Qui il vetro dice due cose a chi la disegna da un altro
 * modulo dell'engine:
 *
 * - **se può** ([allowed]): solo sul gradino più alto della scala automatica del vetro (F7.26, `Pieno`). È il livello
 *   che il vetro calcola già per la sua finestra, non uno nuovo: tiene conto del dispositivo, della memoria, del calore
 *   e del **risparmio energetico**, che fa scendere il vetro a `Ridotto` (il vetro ascolta da sé quando si accende e si
 *   spegne). «Riduci movimento», la pagina in secondo piano e il fuori schermo restano di chi anima: qui non si
 *   guardano;
 * - **come dirlo al vetro** ([markFrame]): i fotogrammi che un'animazione d'ambiente chiede da sola si segnano, e il
 *   rilevatore del moto della finestra non li conta (F7.38b, C8b: lo stesso registro dello sfondo vivo). Senza, una
 *   goccia che respira trenta volte al secondo terrebbe la finestra «in moto» finché è sullo schermo, e la politica
 *   voterebbe quei fotogrammi come se la pagina scorresse.
 *
 * **Si segnano solo passi lenti**, al più trenta al secondo. Un fotogramma segnato non conta nemmeno se nello stesso
 * istante la pagina scorre davvero: a trenta al secondo, su uno schermo a 60 Hz o più, restano i fotogrammi in mezzo a
 * dire che c'è un moto vero. Un'animazione che gira a ogni fotogramma non si segna.
 */
@Stable
class FluidGlassAmbient internal constructor(private val view: View?) {
  /**
   * Vero se un'animazione d'ambiente può girare adesso. È uno stato: chi lo legge in composizione ricompone quando la
   * scala del vetro cambia gradino (anche per il risparmio energetico che arriva o se ne va).
   */
  var allowed: Boolean by mutableStateOf(false)
    internal set

  private val window by lazy(LazyThreadSafetyMode.NONE) { view?.let { glassWindowFor(it, true) } }
  private var marks = 0

  /** Quanti fotogrammi ha segnato finora: per le prove e la diagnostica. */
  val markedFrames: Int get() = marks

  /**
   * Segna il fotogramma dell'ora [frameTimeNanos] (quella di `withFrameNanos`, cioè del `Choreographer`) come chiesto
   * da un'animazione d'ambiente. Dal filo principale, dentro il passo che lo disegna; nessuna allocazione.
   */
  fun markFrame(frameTimeNanos: Long) {
    val host = view ?: return
    FluidGlassResources.get(host.context).renderState(window).ambient.mark(frameTimeNanos)
    marks++
  }
}

/** La regola di [FluidGlassAmbient.allowed], pura: solo il gradino `Pieno` della scala automatica del vetro. */
internal fun glassAmbientAllowed(optics: ResourceOptics): Boolean = optics == ResourceOptics.Full

/**
 * La risposta imposta a [FluidGlassAmbient.allowed], o `null` per quella vera: per le prove
 * (`FluidGlassDiagnostics.forceAmbientForTesting`) e, nelle build di debug, per guardare sul dispositivo i due casi
 * (`FluidGlassDiagnostics.simulateAmbient`). Uno stato, così chi la legge in composizione la segue.
 */
internal object GlassAmbientOverride {
  var forced: Boolean? by mutableStateOf(null)
}

/**
 * Il permesso della vita d'ambiente per la finestra di questa composizione, e il registro dei suoi fotogrammi: vedi
 * [FluidGlassAmbient]. Nelle anteprime dell'editor è sempre negato.
 *
 * Costa poco: legge lo stato che la finestra ha già per il suo vetro, senza ascoltatori suoi. Una pagina con venti
 * elementi che lo chiedono non registra niente venti volte.
 */
@Composable
fun rememberFluidGlassAmbient(): FluidGlassAmbient {
  val view = LocalView.current
  val inspection = LocalInspectionMode.current
  val ambient = remember(view, inspection) { FluidGlassAmbient(if (inspection) null else view) }
  if (inspection) return ambient
  val resources = remember(view) { FluidGlassResources.get(view.context) }
  val window = remember(view) { glassWindowFor(view, true) }
  // Lo stato della finestra nasce col suo primo vetro (o con l'attività): lo si tiene vivo da qui, e lo si rilegge.
  var render by remember(view) { mutableStateOf(resources.renderState(window)) }
  DisposableEffect(resources, window) {
    val lease = window?.let { resources.acquire(it) }
    render = resources.renderState(window)
    onDispose { lease?.close() }
  }
  val allowed = GlassAmbientOverride.forced ?: glassAmbientAllowed(render.optics)
  SideEffect { ambient.allowed = allowed }
  return ambient
}
