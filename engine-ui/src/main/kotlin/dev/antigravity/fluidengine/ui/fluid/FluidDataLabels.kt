package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * Le parole dei grafici da toccare e del quadrante (F8.6): la capsula dello scrubber dei grafici, la differenza fra due
 * punti e le frasi di [FluidGauge] per TalkBack. **F8.53 · Di serie seguono la lingua del telefono**: italiano se è
 * italiano, altrimenti inglese. `FluidDataLabels()` resta l'italiano, [English] (o [english]) l'inglese, [of] quelle di
 * una lingua. Un'app in un'altra lingua ne dà una sua con [LocalFluidDataLabels].
 *
 * Sono a parte da [FluidLabels] perché i pacchetti di F8 corrono insieme: ognuno porta le sue parole senza toccare la
 * classe di tutti (come [FluidSpecialFieldLabels]).
 */
@Immutable
data class FluidDataLabels(
  // --- I grafici da toccare ---
  /** L'intervallo fra due punti scelti con due dita, nella capsula: «Gen – Mar». */
  val chartSpan: (from: String, to: String) -> String = { from, to -> "$from – $to" },
  /** La differenza con la variazione in percentuale: «+1,5 (+20 %)». */
  val chartDelta: (difference: String, percent: String) -> String = { difference, percent -> "$difference ($percent)" },

  // --- Il quadrante ---
  /** Il valore nel suo intervallo, per TalkBack: «18 %, da 0 a 100 %». */
  val gaugeValueOf: (value: String, min: String, max: String) -> String = { value, min, max -> "$value, da $min a $max" },
  /** Una soglia, per TalkBack: «limite 25 %». `label` è il nome della soglia dato dall'app, o [gaugeThreshold]. */
  val gaugeThresholdAt: (label: String, value: String) -> String = { label, value -> "$label $value" },
  /** Il nome di una soglia senza nome. */
  val gaugeThreshold: String = "soglia",
  /** Il valore ha superato una soglia: «oltre il limite». */
  val gaugeBeyond: (label: String) -> String = { "oltre: $it" },
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidDataLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidDataLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidDataLabels = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese: [English], col nome delle altre liste. */
    fun english(): FluidDataLabels = English

    /** Le stesse parole in inglese. */
    val English: FluidDataLabels = FluidDataLabels(
      chartSpan = { from, to -> "$from – $to" },
      chartDelta = { difference, percent -> "$difference ($percent)" },
      gaugeValueOf = { value, min, max -> "$value, from $min to $max" },
      gaugeThresholdAt = { label, value -> "$label $value" },
      gaugeThreshold = "threshold",
      gaugeBeyond = { "beyond: $it" },
    )
  }
}

/**
 * Le parole di grafici da toccare e quadrante in scope: di serie (F8.53) quelle della lingua di [LocalFluidLanguage]
 * (italiano se è italiano, altrimenti inglese). Quelle date dall'app vincono. Vedi [FluidDataLabels].
 */
val LocalFluidDataLabels: ProvidableCompositionLocal<FluidDataLabels> =
  compositionLocalWithComputedDefaultOf { FluidDataLabels.of(LocalFluidLanguage.currentValue) }
