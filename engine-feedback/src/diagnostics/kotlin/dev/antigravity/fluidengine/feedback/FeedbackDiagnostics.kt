package dev.antigravity.fluidengine.feedback

import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsKind
import dev.antigravity.fluidengine.diagnostics.FluidLog
import java.text.DateFormat
import java.util.Date

// F8.69 (K-07.11) · La versione CON engine-diagnostics nel build (`build.gradle` sceglie questa cartella o `src/noDiagnostics`).
// È quella di sempre: la coda degli arresti e il registro circolare entrano nella segnalazione come prima.

/**
 * Il tipo della diagnostica nelle firme di «Segnala un problema». Con `engine-diagnostics` nel build è proprio
 * `FluidDiagnostics`: le firme sono quelle di prima, e chi passava una `FluidDiagnostics` compila com'era. Senza il
 * modulo il tipo non esiste (vedi `src/noDiagnostics`), e il parametro può valere solo `null`.
 */
typealias FluidFeedbackDiagnostics = FluidDiagnostics

/** Vero: il build include `engine-diagnostics`. */
internal const val FeedbackHasDiagnostics: Boolean = true

/** La diagnostica installata nel processo, se l'app l'ha avviata. */
internal fun feedbackDefaultDiagnostics(): FluidFeedbackDiagnostics? = FluidDiagnostics.get()

/**
 * Gli ultimi [max] arresti e chiusure decise dal sistema della coda, uno per riga: l'ora, il tipo e il primo passaggio del
 * codice dell'app. Senza coda (la diagnostica non è avviata) nessuna riga.
 */
internal fun feedbackCrashLines(diagnostics: FluidFeedbackDiagnostics?, max: Int, format: DateFormat): List<String> =
  diagnostics?.queue?.records().orEmpty()
    .filter { it.kind == FluidDiagnosticsKind.Crash || it.kind == FluidDiagnosticsKind.Exit }
    .takeLast(max)
    .map { record ->
      val what = record.crash?.let { crash ->
        val where = crash.frames.firstOrNull { f -> !f.startsWith("java.") && !f.startsWith("android.") && !f.startsWith("kotlin.") }
        crash.type.substringAfterLast('.') + (where?.let { " · $it" } ?: "")
      } ?: record.exit?.let { exit -> exit.reason + (exit.frames.firstOrNull()?.let { " · $it" } ?: "") } ?: record.kind.wire
      "${format.format(Date(record.hourMillis))} · $what"
    }

/** Le ultime [limit] righe del registro circolare, già coi dati personali tolti. */
internal fun feedbackLogLines(limit: Int): List<String> = FluidLog.export(limit)
