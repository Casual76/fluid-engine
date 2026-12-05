package dev.antigravity.fluidengine.viewer

import androidx.compose.runtime.Immutable
import java.io.IOException

/**
 * Perché un file non si è aperto. Non è un `enum` di proposito (regola 3.11): un motivo nuovo è una costante in più.
 * Ogni motivo porta allo stesso ripiego, lo sconosciuto con «Apri con…»: il motivo serve al testo che lo spiega.
 */
@Immutable
@JvmInline
value class FluidViewerFailure private constructor(private val id: Int) {

  override fun toString(): String = when (id) {
    CorruptId -> "Corrupt"
    ProtectedId -> "Protected"
    TooLargeId -> "TooLarge"
    UnsupportedId -> "Unsupported"
    NoSpaceId -> "NoSpace"
    else -> "Unreadable"
  }

  companion object {
    private const val UnreadableId = 0
    private const val CorruptId = 1
    private const val ProtectedId = 2
    private const val TooLargeId = 3
    private const val UnsupportedId = 4
    private const val NoSpaceId = 5

    /** Il file non si legge: sparito, permesso tolto, un `Uri` che non apre niente. */
    val Unreadable: FluidViewerFailure = FluidViewerFailure(UnreadableId)
    /** I byte non sono quello che il tipo promette: un PDF rotto, un'immagine troncata. */
    val Corrupt: FluidViewerFailure = FluidViewerFailure(CorruptId)
    /** Un PDF con la password: il `PdfRenderer` della piattaforma non lo apre. */
    val Protected: FluidViewerFailure = FluidViewerFailure(ProtectedId)
    /** Oltre il tetto di copia (un PDF da un `Uri` non ricercabile più grande del tetto). */
    val TooLarge: FluidViewerFailure = FluidViewerFailure(TooLargeId)
    /** La piattaforma non sa decodificare questo tipo (un HEIF sotto Android 9, un formato sconosciuto). */
    val Unsupported: FluidViewerFailure = FluidViewerFailure(UnsupportedId)
    /**
     * R7-C1 · Il telefono non ha più spazio libero per la copia privata del file (`ENOSPC`): il file in sé andrebbe. Oggi
     * lo dà la copia di [FluidViewerOptions.copyBeforeOpen], con la frase `FluidViewerCopyStrings.noSpace`.
     */
    val NoSpace: FluidViewerFailure = FluidViewerFailure(NoSpaceId)
  }
}

/**
 * Un file che il modulo non ha potuto aprire, con il motivo.
 *
 * F8.31 · [notice] è la frase per la persona («Non riesco ad aprirlo»). Una famiglia la dà quando ha riconosciuto il
 * file con certezza e sa che nessun altro lo deve aprire: il registro **si ferma lì**, senza provare i candidati dopo, e
 * lo sconosciuto mostra la frase. Serve al PDF di `engine-viewer-pdf`: un PDF che ha fatto cadere il motore nel processo
 * isolato non deve passare al `PdfRenderer` dentro il processo dell'app, dove lo farebbe cadere tutto.
 */
class FluidViewerException(
  val failure: FluidViewerFailure,
  message: String,
  cause: Throwable? = null,
  val notice: String? = null,
) : IOException(message, cause)
