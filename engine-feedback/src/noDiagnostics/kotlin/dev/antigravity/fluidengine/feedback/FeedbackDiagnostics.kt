package dev.antigravity.fluidengine.feedback

import java.text.DateFormat

// F8.69 (K-07.11) · La versione SENZA engine-diagnostics nel build (`build.gradle` sceglie questa cartella o
// `src/diagnostics`). Una tastiera, per esempio, non porta con sé un modulo che può mandare dati in rete: la segnalazione
// funziona lo stesso, solo senza gli arresti e il registro (che senza il modulo nessuno scrive). Il filtro dei dati
// personali non manca mai: sta in engine-foundation.

/**
 * Il tipo della diagnostica nelle firme di «Segnala un problema». Senza `engine-diagnostics` nel build non c'è nessuna
 * diagnostica da passare: il tipo è `Nothing`, il parametro `diagnostics` resta (le chiamate che non lo nominano
 * compilano com'erano) e può valere solo `null`. Con il modulo nel build è `FluidDiagnostics` (vedi `src/diagnostics`).
 */
typealias FluidFeedbackDiagnostics = Nothing

/** Falso: il build non include `engine-diagnostics`. */
internal const val FeedbackHasDiagnostics: Boolean = false

/** Nessuna diagnostica. */
internal fun feedbackDefaultDiagnostics(): FluidFeedbackDiagnostics? = null

/** Nessuna coda degli arresti. */
@Suppress("UNUSED_PARAMETER")
internal fun feedbackCrashLines(diagnostics: FluidFeedbackDiagnostics?, max: Int, format: DateFormat): List<String> = emptyList()

/** Nessun registro circolare. */
@Suppress("UNUSED_PARAMETER")
internal fun feedbackLogLines(limit: Int): List<String> = emptyList()
