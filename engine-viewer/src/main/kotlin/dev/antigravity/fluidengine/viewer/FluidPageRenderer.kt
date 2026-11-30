package dev.antigravity.fluidengine.viewer

import android.content.Context
import androidx.annotation.RestrictTo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable

/**
 * F8.31 · Un documento a pagine che un altro modulo dei visori sa leggere (il PDF di `engine-viewer-pdf`, che lo legge da
 * un processo isolato). Lo usa un thread solo: [FluidPageRenderer] chiama tutto in fila.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface FluidPageRendererBackend : Closeable {
  val pageCount: Int
  /** La pagina [index] in punti (1/72 di pollice). */
  fun pageSize(index: Int): IntSize
  /** La pagina [index] a [target] pixel, su fondo bianco, in una bitmap normale (non `HARDWARE`). */
  fun render(index: Int, target: IntSize): ImageBitmap
}

/**
 * F8.31 · La coda delle pagine di engine-viewer per un documento aperto da un altro modulo: un thread solo, le cache delle
 * pagine e delle anteprime, la memoria del visore (le quote di F7.13), la pagina per lo schermo nella memoria grafica sui
 * dispositivi deboli (F8.18b) e la chiusura del documento quando il processo va in background. È il nucleo di
 * `FluidPdfPageSource`, prestato: chi lo usa non riscrive niente di questo.
 *
 * [open] apre il documento (anche di nuovo, dopo che la memoria l'ha chiuso); [release] gira una volta sola, dopo la
 * chiusura. Le altre domande al documento (il testo, i collegamenti) passano da [withDocument], in fila con le rese.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class FluidPageRenderer private constructor(
  private val queue: FluidPageRenderQueue<ImageBitmap>,
) : Closeable {

  /** Le pagine del documento, 0 finché [start] non è tornato. */
  val count: Int get() = queue.pageCount

  /** Apre il documento sul suo thread. Un errore qui chiude tutto e risale. */
  suspend fun start(): Int = try {
    queue.start()
  } catch (t: Throwable) {
    queue.close()
    throw t
  }

  suspend fun size(index: Int): IntSize = queue.size(index)

  suspend fun render(index: Int, target: IntSize): ImageBitmap = queue.render(index, target)

  suspend fun preview(index: Int): ImageBitmap = queue.preview(index)

  suspend fun prefetch(index: Int) {
    try { queue.prefetch(index) }
    catch (_: CancellationException) { currentCoroutineContext().ensureActive() }
  }

  /** Una domanda al documento sul suo thread, in fila con le rese. */
  suspend fun <R> withDocument(block: (FluidPageRendererBackend) -> R): R =
    queue.withDocument { backend -> block((backend as Adapter).backend) }

  override fun close() = queue.close()

  private class Adapter(val backend: FluidPageRendererBackend) : FluidPageBackend<ImageBitmap> {
    override val pageCount: Int get() = backend.pageCount
    override fun pageSize(index: Int): IntSize = backend.pageSize(index)
    override fun render(index: Int, target: IntSize): ImageBitmap = backend.render(index, target)
    override fun close() = backend.close()
  }

  companion object {
    /** Crea la coda per un documento che [open] apre; il thread si chiama [threadName]. */
    fun create(
      context: Context,
      threadName: String,
      open: () -> FluidPageRendererBackend,
      release: () -> Unit = {},
    ): FluidPageRenderer {
      val memory = ViewerMemory.get(context)
      val queue = FluidPageRenderQueue<ImageBitmap>(
        memory = memory,
        physical = { it.physical },
        discard = { it.asAndroidBitmap().recycle() },
        open = { Adapter(open()) },
        bytesOf = { it.pixelBytes },
        threadName = threadName,
        release = release,
        display = { page -> pdfDisplayBitmap(page, pdfHardwarePages(memory.resources)) },
      )
      return FluidPageRenderer(queue)
    }
  }
}
