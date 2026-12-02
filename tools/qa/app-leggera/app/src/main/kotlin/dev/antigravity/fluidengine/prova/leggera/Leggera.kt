package dev.antigravity.fluidengine.prova.leggera

import android.content.Context
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackInfo
import dev.antigravity.fluidengine.feedback.FluidFeedbackModules

/**
 * F8.69 · Quello che fa una tastiera con la segnalazione, e niente di piu': raccoglie le informazioni (senza diagnostica) e
 * dice cosa offre. Esiste perche' il build lo compili davvero: se `engine-feedback` volesse ancora `engine-diagnostics` o
 * `engine-ink`, questo build non partirebbe.
 */
object Leggera {
  /** Gli stessi due numeri che una pagina di impostazioni leggerebbe per decidere cosa mostrare. */
  fun offre(): Pair<Boolean, Boolean> = FluidFeedbackModules.hasDiagnostics to FluidFeedbackModules.hasInk

  /** Le informazioni di una segnalazione: senza diagnostica niente arresti e niente registro, e nessun errore. */
  fun raccogli(context: Context): FluidFeedbackInfo =
    FluidFeedbackInfo.collect(context, FluidFeedbackConfig(appName = "Prova leggera"))
}
