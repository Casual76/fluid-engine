/*
 * Gli shader AGSL di un'app, con la cache degli shader dell'engine (R36, FW-09 di FluidWeather). Codice del Fluid Engine:
 * non viene da AndroidLiquidGlass, anche se sta nel suo pacchetto, accanto a [RuntimeShaderCache].
 */
package dev.antigravity.fluidengine.ui.glass.backdrop

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.concurrent.ConcurrentHashMap
import org.intellij.lang.annotations.Language

/**
 * R36 · FW-09 (FluidWeather) · Uno shader AGSL dell'app, **compilato una volta per processo** e ricordato nella
 * composizione: lo stesso posto da cui il vetro dell'engine prende i suoi ([RuntimeShaderCache]).
 *
 * **Perché esiste.** Un `remember { RuntimeShader(source) }` scritto dall'app compila la sorgente a ogni punto della
 * composizione che lo chiede (ogni riga di una lista, ogni pagina che rientra): da 100 a 300 ms sul filo di disegno, una
 * volta per pannello, come succedeva al vetro prima che la cache diventasse del processo. E sotto Android 13 lo stesso
 * `remember` è un crash. Qui:
 *
 *  - sotto Android 13 (niente AGSL) è **`null`**, e l'app prende il suo ramo senza shader (un pennello piatto, una
 *    sfumatura). È lo stesso livello di API che decide i ripieghi del vetro ([isRuntimeShaderSupported]): in una build di
 *    debug che simula un Android più vecchio ([FluidGlassDiagnostics.simulateApiLevel]) anche questo shader manca, e
 *    torna quando la simulazione finisce (R37: la chiave del `remember` porta anche questo livello);
 *  - da Android 13 la stessa sorgente dà **la stessa istanza**, fra due chiamate e fra due punti della composizione;
 *    `remember` è legato alla sorgente, quindi una ricomposizione non compila niente, e una sorgente nuova compila (o
 *    ritrova) solo la sua;
 *  - una sorgente che il compilatore del dispositivo **rifiuta** è `null`, non un'eccezione nella composizione: l'AGSL
 *    cambia fra le versioni di Android, e una funzione che compila su Android 14 può non esistere su Android 13. Il
 *    rifiuto si scrive una volta nel log (livello errore, etichetta `FluidShader`, col messaggio del compilatore) e la
 *    sorgente non si riprova a ogni chiamata.
 *
 * **Le uniform.** L'istanza è condivisa: chi la usa scrive le sue uniform e disegna subito, nello stesso passaggio
 * (`ShaderBrush(shader.asComposeShader())` in un `drawBehind`, o `RenderEffect.createRuntimeShaderEffect`): Android
 * fotografa le uniform quando registra il disegno, quindi due punti con valori diversi non si pestano. Non si tiene
 * un'istanza a metà fra due disegni aspettandosi che le uniform restino quelle.
 *
 * ```
 * val shader = rememberFluidRuntimeShader(RainSource)
 * Modifier.drawBehind {
 *   if (shader != null) {
 *     shader.setFloatUniform("size", size.width, size.height)
 *     drawRect(ShaderBrush(shader.asComposeShader()))
 *   } else {
 *     drawRect(fallbackBrush)
 *   }
 * }
 * ```
 *
 * @param source la sorgente AGSL; è anche la chiave della cache (due sorgenti uguali, uno shader solo).
 * @return lo shader, o `null` sotto Android 13 e se il compilatore rifiuta la sorgente.
 */
@Composable
fun rememberFluidRuntimeShader(@Language("AGSL") source: String): RuntimeShader? {
  // R37 · La chiave porta anche il livello di API di adesso (il simulato di una build di debug): se cambia mentre la
  // composizione e' viva, lo shader si rilegge. Fuori dal debug il valore e' uno solo e la chiave resta la sorgente.
  val supported = isRuntimeShaderSupported()
  return remember(source, supported) { fluidRuntimeShaderOrNull(source, supported) }
}

/**
 * R36 · FW-09 · Il conto di [rememberFluidRuntimeShader], fuori dalla composizione: `null` se [supported] è falso o se
 * [compile] rifiuta la sorgente (una volta sola per sorgente, poi `null` senza riprovare), altrimenti lo shader della
 * cache del processo ([SharedRuntimeShaders], la stessa di [RuntimeShaderCache]). [supported] e [compile] arrivano da
 * fuori solo per le prove.
 */
internal fun fluidRuntimeShaderOrNull(
  source: String,
  supported: Boolean = isRuntimeShaderSupported(),
  compile: (String) -> RuntimeShader = SharedRuntimeShaders::obtain,
): RuntimeShader? {
  if (!supported) return null
  if (FluidAppShaders.isRefused(source)) return null
  return try {
    compile(source)
  } catch (refused: IllegalArgumentException) {
    // Il contratto del costruttore di Android: una sorgente che non compila lancia IllegalArgumentException col
    // messaggio del compilatore. SharedRuntimeShaders non la mette in cache, quindi il rifiuto si ricorda qui.
    FluidAppShaders.refuse(source, refused)
    null
  }
}

/** R36 · FW-09 · Le sorgenti delle app che il compilatore ha rifiutato, per non riprovarle a ogni chiamata. */
internal object FluidAppShaders {

  private const val LogTag = "FluidShader"

  private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()

  fun isRefused(source: String): Boolean = source in refused

  fun refuse(source: String, error: Throwable) {
    // Solo il primo scrive la riga: due fili che compilano la stessa sorgente insieme ne darebbero due.
    if (refused.add(source)) {
      val head = source.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty().take(80)
      Log.e(LogTag, "AGSL rifiutato dal compilatore del dispositivo, lo shader resta null: «$head…»", error)
    }
  }

  internal fun resetForTesting() {
    refused.clear()
  }
}
