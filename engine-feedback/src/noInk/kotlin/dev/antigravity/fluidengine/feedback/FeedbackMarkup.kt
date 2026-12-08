package dev.antigravity.fluidengine.feedback

import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// F8.69 (K-07.11) · La versione SENZA engine-ink nel build (`build.gradle` sceglie questa cartella o `src/ink`): non c'è un
// foglio di Markup, quindi non c'è niente da segnare. La fase «segna» dura un attimo: lo screenshot catturato (o scelto
// dalle foto) entra com'è nella bozza e il foglio torna. Il tasto «Segna di nuovo» non compare (`FeedbackHasInk`).
//
// R36 · FW-03 · Lo stesso schema della versione con engine-ink: il salvataggio è un export di [FluidFeedbackState]
// (`launchExport`), quindi un wipe ([FluidFeedbackState.resetOnWipe], [FluidFeedbackState.resetAndAwaitExports]) lo
// annulla e ne aspetta la pulizia; il PNG entra nella bozza solo se l'apertura del foglio è ancora la sua (`round`); un
// file scritto a metà, annullato o di un'apertura finita si cancella; la `CancellationException` non si inghiotte mai.
// Prima un wipe durante la scrittura riapriva il foglio (`open()` dopo l'annullamento) e lasciava il PNG nella cartella
// di lavoro.

/** Falso: il build non include `engine-ink`, e lo screenshot entra com'è. */
internal const val FeedbackHasInk: Boolean = false

/** Salva lo screenshot senza segnarlo e torna al foglio: lo stesso esito di un ✓ senza nessun tratto. */
@Composable
@Suppress("UnusedReceiverParameter")
internal fun BoxScope.FeedbackMarkup(state: FluidFeedbackState, phase: FeedbackPhase.Marking, @Suppress("UNUSED_PARAMETER") labels: FluidFeedbackLabels) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  LaunchedEffect(phase.serial) {
    val round = state.round
    state.launchExport(scope) {
      val file = File(FluidFeedbackFile.workDir(context), "screenshot-${System.currentTimeMillis()}.png")
      try {
        withContext(Dispatchers.IO) {
          coroutineContext.ensureActive()
          file.outputStream().buffered().use { out ->
            check(phase.image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG non scritto" }
          }
          coroutineContext.ensureActive()
        }
        if (state.round != round) {
          runCatching { file.delete() }
          return@launchExport
        }
        state.update { it.copy(screenshot = file, includeScreenshot = true) }
        state.open()
      } catch (e: CancellationException) {
        runCatching { file.delete() }
        throw e
      } catch (_: Throwable) {
        // Il PNG non si scrive: il foglio torna com'era, senza screenshot nuovo.
        runCatching { file.delete() }
        if (state.round == round) state.open()
      }
    }
  }
}
