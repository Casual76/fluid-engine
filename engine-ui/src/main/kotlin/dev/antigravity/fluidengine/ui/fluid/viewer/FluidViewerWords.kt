package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidImageViewerStrings
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels

/**
 * F8.49 (E-34 di Pampa Archive) · **Tutte le parole dei visori di `engine-ui`, insieme**: il telaio ([frame]), i preset,
 * il visualizzatore di immagini ([imageViewer]) e il foglio di condivisione che il visore apre ([share]). Stanno in
 * `FluidLabels.viewer`, e di serie i visori le leggono da lì (`LocalFluidLabels`): dalla F8.53 seguono la lingua del
 * telefono (italiano se è italiano, altrimenti inglese) senza scrivere niente.
 *
 * Una parola cambiata si cambia qui (`labels.copy(viewer = FluidViewerWords.of(lingua).copy(…))`), o con il parametro
 * `strings` del componente, che vince. Le famiglie dei moduli (archivi, dati, PDF, «Leggi testo») hanno i loro elenchi di
 * parole, ognuno con il suo `english()`, e anche loro seguono la lingua da sole (F8.53): l'app li dà all'avvio solo se
 * vuole parole sue (la scheda dei visori).
 */
@Immutable
data class FluidViewerWords(
  val frame: FluidViewerStrings = FluidViewerStrings(),
  val image: FluidImagePresetStrings = FluidImagePresetStrings(),
  val media: FluidMediaPresetStrings = FluidMediaPresetStrings(),
  val pages: FluidPagesPresetStrings = FluidPagesPresetStrings(),
  val text: FluidTextPresetStrings = FluidTextPresetStrings(),
  val unknown: FluidUnknownPresetStrings = FluidUnknownPresetStrings(),
  val grid: FluidGridPresetStrings = FluidGridPresetStrings(),
  val imageViewer: FluidImageViewerStrings = FluidImageViewerStrings(),
  val share: FluidShareLabels = FluidShareLabels(),
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidViewerWords() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidViewerWords()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidViewerWords = ByLanguage.of(language)

    /** Le stesse parole in inglese. */
    fun english(): FluidViewerWords = FluidViewerWords(
      frame = FluidViewerStrings.english(),
      image = FluidImagePresetStrings.english(),
      media = FluidMediaPresetStrings.english(),
      pages = FluidPagesPresetStrings.english(),
      text = FluidTextPresetStrings.english(),
      unknown = FluidUnknownPresetStrings.english(),
      grid = FluidGridPresetStrings.english(),
      imageViewer = FluidImageViewerStrings.english(),
      share = FluidShareLabels.english(),
    )
  }
}
