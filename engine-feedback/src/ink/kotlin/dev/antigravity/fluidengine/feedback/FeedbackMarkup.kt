package dev.antigravity.fluidengine.feedback

import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ink.FluidInkEditor
import dev.antigravity.fluidengine.ink.FluidInkExport
import dev.antigravity.fluidengine.ink.FluidInkSheet
import dev.antigravity.fluidengine.ink.FluidInkSheetLoad
import dev.antigravity.fluidengine.ink.FluidInkTool
import dev.antigravity.fluidengine.ink.rememberFluidInkState
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// F8.69 (K-07.11) · La versione CON engine-ink nel build (`build.gradle` sceglie questa cartella o `src/noInk`): è il codice
// di sempre, spostato qui senza cambiarlo.

/** Vero: il build include `engine-ink`, e lo screenshot si può segnare col dito. */
internal const val FeedbackHasInk: Boolean = true

/** La segnatura dello screenshot col Markup dell'engine, sopra tutto. Al ✓ il PNG segnato prende il posto della bozza. */
@Composable
internal fun BoxScope.FeedbackMarkup(state: FluidFeedbackState, phase: FeedbackPhase.Marking, labels: FluidFeedbackLabels) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val ink = rememberFluidInkState(tool = FluidInkTool.Pen)
  val sheet = remember(phase.serial) { FluidInkSheet.image(phase.image) }
  var saving by remember(phase.serial) { mutableStateOf(false) }
  FluidInkEditor(
    state = ink,
    sheet = FluidInkSheetLoad.Ready(sheet),
    onCancel = { state.open() },
    onDone = {
      saving = true
      val round = state.round
      state.launchExport(scope) {
        val file = File(FluidFeedbackFile.workDir(context), "screenshot-${System.currentTimeMillis()}.png")
        try {
          withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            file.outputStream().buffered().use { out ->
              FluidInkExport.image(context, sheet, ink.strokes, out, format = Bitmap.CompressFormat.PNG, quality = 100)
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
          runCatching { file.delete() }
          if (state.round == round) state.open()
        } finally {
          saving = false
        }
      }
    },
    modifier = Modifier.fillMaxSize().testTag(FluidFeedbackTags.Markup),
    title = labels.markTitle,
    busy = saving,
  )
}
