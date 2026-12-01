package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import android.view.View
import androidx.annotation.ChecksSdkIntAtLeast
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.chain
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassPearlPieces
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUp

/**
 * La goccia a pezzi del vetro (F9.15b): la porta ai due programmi con cui si disegna un segno fatto di gocce fuse, per
 * chi lo disegna da un altro modulo dell'engine. Oggi è la Perla di Aria (`FluidAriaMark`, in `engine-ai-ui`).
 *
 * Le sorgenti stanno in `engine-ui` (`ui/glass/field/GlassPearlShaders.kt`) come ogni altra sorgente AGSL dell'engine:
 * sono in `GlassShaderSources`, quindi la sonda le prova, la diagnostica ne dà il verdetto
 * (`FluidGlassDiagnostics.shaderVerdicts`), il lint e il banco le leggono, il test strumentato le compila sul
 * dispositivo, e il riscaldamento le scalda (le famiglie `Pearl` e `PearlLens`). Qui c'è solo quello che serve a chi
 * disegna: il verdetto, lo shader condiviso, la lente da mettere in una catena, la richiesta di riscaldamento. Le
 * pose, i colori e gli stati non sono affare del vetro: stanno col componente.
 *
 * Le regole sono quelle di ogni sorgente dell'engine:
 * - **il verdetto si chiede fuori dal disegno** ([bodyUsable], [lensUsable]: in composizione, o in un effetto). La
 *   prima volta può compilare, una volta per processo; poi è una lettura. Su un «no» si disegna senza: mai
 *   un'eccezione dentro un fotogramma;
 * - **lo shader è uno per processo** ([bodyShader]): per Skia la chiave di un programma sulla GPU è l'istanza, non il
 *   testo, quindi è la stessa istanza che il riscaldamento ha già disegnato. Chi la usa scrive **tutti** gli uniform
 *   e disegna subito, sul filo principale: nessuno ne tiene lo stato fra un disegno e l'altro;
 * - **i due programmi si chiedono ognuno per conto suo**: una goccia piccola non ha lente, e non la fa compilare.
 */
object FluidGlassPearl {
  /** Quanti pezzi fondono i due programmi: la misura degli array `uPc`, `uPr` (quattro numeri a pezzo) e `uRot` (due). */
  const val Pieces: Int = GlassPearlPieces

  private val shaders = RuntimeShaderCacheImpl()

  /**
   * Vero se il corpo della goccia si può disegnare: il dispositivo ha AGSL (Android 13, vero o simulato) e il suo
   * compilatore accetta la sorgente. Da chiedere **fuori dal disegno**.
   */
  @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
  fun bodyUsable(): Boolean = GlassFieldHealth.usable(GlassShaderSources.PearlBody)

  /** Come [bodyUsable], per la lente. Da chiedere solo dove una lente si monta (una goccia da media in su). */
  @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
  fun lensUsable(): Boolean = GlassFieldHealth.usable(GlassShaderSources.PearlLens)

  /**
   * Lo shader del corpo, l'istanza condivisa del processo, o `null` se [bodyUsable] è falso. Fuori dal disegno: chi
   * disegna la tiene, e nel disegno scrive gli uniform e basta.
   */
  fun bodyShader(): RuntimeShader? = shaders.obtainEngineShader("GlassPearlBody", GlassShaderSources.PearlBody)

  /**
   * Chiede al riscaldamento del vetro di preparare il corpo della goccia (e la lente, con [lens]) per la finestra di
   * [view]: un disegno fuori schermo per programma, dopo il primo fotogramma e a finestra ferma. Idempotente e senza
   * effetti dove non c'è niente da scaldare (sotto Android 13, sorgente rifiutata, riscaldamento spento).
   *
   * Lo chiama la goccia quando entra in composizione; ma una goccia che è già nel primo fotogramma compila lì, e il
   * riscaldamento arriva dopo. Serve davvero a chi lo chiede **prima**: una schermata che non mostra ancora la goccia
   * ma sa che arriverà.
   */
  fun requestWarmUp(view: View?, lens: Boolean = false) {
    GlassWarmUp.request(GlassWarmFamily.Pearl, view)
    if (lens) GlassWarmUp.request(GlassWarmFamily.PearlLens, view)
  }
}

/**
 * La lente della goccia a pezzi nella catena degli effetti di un vetro (dopo una sfocatura leggera): [uniforms]
 * scrive i suoi uniform sull'istanza condivisa, un momento prima che la catena li fotografi. Non aggiunge niente se
 * il dispositivo non ha AGSL o se il compilatore rifiuta la sorgente: la goccia resta senza rifrazione.
 */
fun BackdropEffectScope.glassPearlLens(uniforms: RuntimeShader.() -> Unit) {
  if (!isRuntimeShaderSupported()) return
  val shader = obtainEngineShader("GlassPearlLens", GlassShaderSources.PearlLens) ?: return
  renderEffect = renderEffect.chain(RuntimeShaderEffect(shader.apply(uniforms), "content"))
}
