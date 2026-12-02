package dev.antigravity.fluidengine.feedback

import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// F8.69 (K-07.11) · La versione SENZA engine-ink nel build (`build.gradle` sceglie questa cartella o `src/ink`): non c'è un
// foglio di Markup, quindi non c'è niente da segnare. La fase «segna» dura un attimo: lo screenshot catturato (o scelto
// dalle foto) entra com'è nella bozza e il foglio torna. Il tasto «Segna di nuovo» non compare (`FeedbackHasInk`).

/** Falso: il build non include `engine-ink`, e lo screenshot entra com'è. */
internal const val FeedbackHasInk: Boolean = false

/** Salva lo screenshot senza segnarlo e torna al foglio: lo stesso esito di un ✓ senza nessun tratto. */
@Composable
@Suppress("UnusedReceiverParameter")
internal fun BoxScope.FeedbackMarkup(state: FluidFeedbackState, phase: FeedbackPhase.Marking, @Suppress("UNUSED_PARAMETER") labels: FluidFeedbackLabels) {
  val context = LocalContext.current
  LaunchedEffect(phase.serial) {
    val file = File(FluidFeedbackFile.workDir(context), "screenshot-${System.currentTimeMillis()}.png")
    val ok = runCatching {
      withContext(Dispatchers.IO) {
        file.outputStream().buffered().use { out ->
          check(phase.image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG non scritto" }
        }
      }
    }.isSuccess
    if (ok) {
      state.update { it.copy(screenshot = file, includeScreenshot = true) }
    }
    state.open()
  }
}
