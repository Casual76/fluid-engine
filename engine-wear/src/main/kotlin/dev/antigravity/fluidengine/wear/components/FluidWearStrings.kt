package dev.antigravity.fluidengine.wear.components

import android.content.res.Resources
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.wear.R

/**
 * R39 · FY-71. Le parole di serie dei dialoghi dell'orologio ([FluidWearConfirmDialog], [FluidWearSuccessDialog]).
 *
 * Come ogni lista di parole dell'engine (F8.53, F8.119): `FluidWearStrings()` è l'italiano, [english] l'inglese, [of] quelle
 * di una lingua, [fromResources] quelle delle risorse Android in uso (`values/` inglese, `values-it/` italiano, e
 * qualunque `values-xx/` dell'app: Android sceglie voce per voce e ripiega sull'inglese). Di serie i dialoghi leggono le
 * risorse ([LocalFluidWearStrings]); le parole passate al componente vincono sempre.
 *
 * Le parole servono due volte: sono i nomi che TalkBack legge sui due tasti rotondi (che sullo schermo hanno solo il segno
 * di spunta e la croce) e la parola di serie del dialogo di successo.
 */
@Immutable
data class FluidWearStrings(
  /** Il tasto che conferma («Conferma»): il nome che TalkBack legge sulla spunta. */
  val confirm: String = "Conferma",
  /** Il tasto che rinuncia («Annulla»): il nome che TalkBack legge sulla croce. */
  val cancel: String = "Annulla",
  /** Il messaggio di serie del dialogo di successo («Fatto»), quando l'app non ne dà uno suo. */
  val done: String = "Fatto",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidWearStrings() }, { english() })

    /** Le parole di una lingua: `FluidWearStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidWearStrings = ByLanguage.of(language)

    /** Le stesse parole in inglese. */
    fun english(): FluidWearStrings = FluidWearStrings(
      confirm = "Confirm",
      cancel = "Cancel",
      done = "Done",
    )

    /** Le parole delle risorse in uso (`fluid_wear_confirm`, `fluid_wear_cancel`, `fluid_wear_done`). */
    @JvmStatic
    fun fromResources(resources: Resources): FluidWearStrings = FluidWearStrings(
      confirm = resources.getString(R.string.fluid_wear_confirm),
      cancel = resources.getString(R.string.fluid_wear_cancel),
      done = resources.getString(R.string.fluid_wear_done),
    )
  }
}

/**
 * Le parole dei dialoghi dell'orologio per il sottoalbero. Di serie quelle delle risorse del contesto, che seguono la lingua
 * del telefono o dell'app; per fissarle: `CompositionLocalProvider(LocalFluidWearStrings provides FluidWearStrings.of(lingua))`.
 */
val LocalFluidWearStrings: ProvidableCompositionLocal<FluidWearStrings> = compositionLocalWithComputedDefaultOf {
  // Letta solo perché le parole si rileggano quando la configurazione cambia senza ricreare l'attività.
  LocalConfiguration.currentValue
  FluidWearStrings.fromResources(LocalContext.currentValue.resources)
}

/** Azione e stato di aggiornamento della lista per TalkBack. */
@Immutable
data class FluidWearRefreshStrings(
  val refresh: String = "Aggiorna",
  val refreshing: String = "Aggiornamento in corso",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidWearRefreshStrings() }, { english() })

    fun of(language: FluidLanguage): FluidWearRefreshStrings = ByLanguage.of(language)
    fun english() = FluidWearRefreshStrings("Refresh", "Refreshing")

    fun fromResources(resources: Resources) = FluidWearRefreshStrings(
      resources.getString(R.string.fluid_wear_refresh),
      resources.getString(R.string.fluid_wear_refreshing),
    )
  }
}

/** Di serie le risorse dell'app. Si può fornire `FluidWearRefreshStrings.of(lingua)` per il sottoalbero. */
val LocalFluidWearRefreshStrings: ProvidableCompositionLocal<FluidWearRefreshStrings> = compositionLocalWithComputedDefaultOf {
  LocalConfiguration.currentValue
  FluidWearRefreshStrings.fromResources(LocalContext.currentValue.resources)
}
