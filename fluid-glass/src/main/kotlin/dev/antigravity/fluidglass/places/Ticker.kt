package dev.antigravity.fluidglass.places

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.channels.Channel

/**
 * L'orologio di un passo. Dorme finche' qualcuno non chiama [awake], poi va a fotogrammi finche' c'e' qualcosa che si muove: da fermo non ne
 * chiede nessuno. E' lo stesso modo del guscio (`Journey.run`), per quello che il guscio non sa: la luce di un luogo, il comando che nasce.
 */
internal class Ticker {
  private val wake = Channel<Unit>(Channel.CONFLATED)

  fun awake() { wake.trySend(Unit) }

  /** [tick] riceve i secondi passati, e dice se ne serve un altro. */
  suspend fun run(tick: (Float) -> Boolean) {
    while (true) {
      wake.receive()
      var last = 0L
      do {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val alive = withFrameNanos { now ->
          val dt = if (last == 0L) FirstStep else ((now - last) / 1e9f).coerceIn(0f, .05f)
          last = now
          tick(if (scale > 0f) dt / scale else dt)
        }
      } while (alive)
    }
  }

  private companion object { const val FirstStep = 1f / 120f }
}
