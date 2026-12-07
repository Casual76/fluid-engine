package dev.antigravity.fluidengine.media

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy

/** Stato del trasferimento, indipendente dall'animazione di entrata e uscita. */
enum class FluidDeliveryThumbnailPhase { Preparing, Transferring, Ready, Failed }

/**
 * La consegna animata di una miniatura. Crea un'istanza per ogni tentativo e tienila finché
 * l'effetto è presente, anche se la cella esce dalla composizione. L'avanzamento può arrivare
 * dalla sorgente in background. [finish] va chiamato sul thread principale.
 */
@Stable
class FluidDeliveryThumbnailState {
  internal val look = FluidDelivery()

  /** Fase osservabile in Compose. Senza una frazione, la consegna ha avanzamento indeterminato. */
  var phase: FluidDeliveryThumbnailPhase by mutableStateOf(FluidDeliveryThumbnailPhase.Preparing)
    private set

  /** Avanzamento noto fra zero e uno. Un valore non finito riporta all'indeterminato. */
  @Synchronized
  fun updateProgress(fraction: Float) {
    if (look.finished) return
    val known = fraction.isFinite()
    look.progress = if (known) fraction.coerceIn(0f, 1f) else Float.NaN
    phase = if (known) FluidDeliveryThumbnailPhase.Transferring else FluidDeliveryThumbnailPhase.Preparing
  }

  /** Conclude il tentativo. La barra si riempie solo se la miniatura è stata consegnata. */
  @Synchronized
  fun finish(success: Boolean) {
    if (look.finished) return
    look.delivered = success
    look.finished = true
    phase = if (success) FluidDeliveryThumbnailPhase.Ready else FluidDeliveryThumbnailPhase.Failed
  }

  internal fun updateProgress(progress: FluidMediaProgress) {
    val known = progress.bytesTotal > 0 || progress.done in 1 until progress.total
    updateProgress(if (known) progress.fraction ?: 0f else Float.NaN)
  }
}

/**
 * Sovrapponi l'effetto alla miniatura in una Box, dopo la foto e prima di eventuali comandi.
 * La Box decide posizione, proporzioni, clip e descrizione accessibile. Passa la sua bitmap
 * in [photo] per il rumore colorato. Durante il caricamento della bitmap o dove manca lo
 * shader, si usa il velo di [placeholder]. [onFinished] arriva quando termina l'uscita
 * dell'effetto, anche se la consegna si è conclusa entro il tempo di attesa iniziale.
 */
@Composable
fun BoxScope.FluidDeliveryThumbnailEffect(
  state: FluidDeliveryThumbnailState,
  photo: ImageBitmap?,
  placeholder: Color,
  reducedMotion: Boolean = LocalFluidMotionPolicy.current.reducedMotion,
  onFinished: () -> Unit = {},
) {
  FluidDeliveryClock(state.look, reducedMotion, onFinished)
  Spacer(Modifier.matchParentSize().fluidDeliveryLook(state.look, photo, placeholder))
}
