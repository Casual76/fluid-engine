package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope

/**
 * F9.17 · Come le prove montano qualcosa sopra il file del visore: **lo slot `overlay`** di [FluidFileViewer].
 *
 * Le stesse prove girano anche sul codice di prima, dove lo slot non c'è: lì questo file è sostituito dal ripiego che
 * Pampa Archive voleva provare (il visore avvolto in una `Box` con un fondale suo, e la superficie accanto), ed è così
 * che si vede che cosa il ripiego non regge. [page] serve solo al ripiego: nello slot il tocco sul file arriva da sé.
 */
internal const val F9p17HostName = "lo slot overlay"

@Composable
internal fun F9p17TestViewer(
  count: Int,
  content: (Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(Int) -> Unit,
  tools: FluidViewerToolsScope.() -> Unit,
  onBack: () -> Unit,
  onDismissRequest: (() -> Unit)?,
  @Suppress("UNUSED_PARAMETER") page: Modifier,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
) {
  if (onDismissRequest == null) {
    FluidFileViewer(count, content = content, toolbar = toolbar, tools = tools, onBack = onBack, overlay = overlay)
  } else {
    FluidFileViewer(count, content = content, toolbar = toolbar, tools = tools, onBack = onBack,
      onDismissRequest = onDismissRequest, presentation = FluidViewerPresentation.Sheet, overlay = overlay)
  }
}
