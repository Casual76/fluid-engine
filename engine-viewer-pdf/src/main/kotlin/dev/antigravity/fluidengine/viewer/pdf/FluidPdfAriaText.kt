package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.viewer.FluidPdfTextProvider
import dev.antigravity.fluidengine.viewer.FluidPdfTextSource
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import java.io.Closeable
import kotlinx.coroutines.CancellationException

/**
 * R6-C2 · **Il testo vero dei PDF per Aria** (l'aggancio di F9.13 a F8.31, § 13 del rapporto di F9.13): il fornitore che
 * `FluidViewerText.pdf` trova da solo, perche' `engine-viewer-pdf` lo dichiara in
 * `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`. L'app non scrive niente: con il modulo
 * incluso, [FluidViewerText.pdf] coi parametri di serie da' il testo che il PDF ha gia', pagina per pagina coi segni
 * («[Pagina 41]»), e «Leggi testo» resta per le pagine senza testo (una scansione).
 *
 * Il documento si apre con [FluidPdfDocument] nel processo isolato (un `Uri` qualunque: un flusso che non si sposta si copia
 * nella cache dell'app) e si chiude con la sorgente. Senza il motore isolato (`FluidPdfIsolation.enabled` falso) cede il passo. Un PDF chiuso dalla password senza la password giusta non da' testo
 * (null: tocca a «Leggi testo», che vede le pagine solo se il visore le ha aperte). Un file che non si apre, o un motore che
 * non c'e' (la JVM delle prove), da' null e il fornitore cede il passo. Una pagina che fa cadere il motore mentre si legge
 * diventa [FluidViewerTextFailure.Damaged], senza far cadere l'app.
 *
 * Mancava all'unione R11: la scheda e il CHANGELOG dicevano «collegato», e il testo di un PDF passava sempre da «Leggi testo»
 * (o, senza `engine-viewer-ocr`, dava `NoText` anche per un PDF tutto testo).
 */
class FluidPdfAriaText : FluidPdfTextProvider {

  override suspend fun open(context: Context, uri: Uri, password: String?): FluidPdfTextSource? {
    val opened: Document? = try {
      opener(context, uri, password)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      null
    }
    return pagesOf(opened)
  }

  /**
   * R38 · E-128 di Pampa Archive · Il testo dal descrittore che l'app ha già aperto: il documento si apre da un suo
   * **duplicato** (`dup()`), che si chiude col documento; quello dell'app resta aperto e suo.
   */
  override suspend fun open(context: Context, descriptor: ParcelFileDescriptor, password: String?): FluidPdfTextSource? {
    val opened: Document? = try {
      descriptorOpener(context, descriptor, password)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      null
    }
    return pagesOf(opened)
  }

  private fun pagesOf(opened: Document?): FluidPdfTextSource? {
    val document = opened ?: return null
    if (document.locked) {
      document.close()
      return null
    }
    return Pages(document)
  }

  /** Le pagine del documento per [FluidViewerText]: da 1 (F8.31 conta da 0), null per una pagina senza testo. */
  private class Pages(private val document: Document) : FluidPdfTextSource {
    override val pageCount: Int get() = document.count

    override suspend fun pageText(page: Int): String? = try {
      document.pageText(page - 1).takeUnless { it.isBlank }?.text
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "il testo della pagina $page non si legge", e)
    }

    override fun close() = document.close()
  }

  /** Quello che serve del PDF aperto: quante pagine, se e' chiuso dalla password, il testo di una pagina (da 0). */
  internal interface Document : Closeable {
    val count: Int
    val locked: Boolean
    suspend fun pageText(index: Int): FluidPageTextLayout
  }

  internal companion object {
    /**
     * Chi apre il PDF: di serie [FluidPdfDocument] nel processo isolato. Solo le prove sul PC, dove PDFium non c'e', lo
     * cambiano: la scoperta del fornitore e la chiamata pubblica restano quelle vere.
     */
    @Volatile
    internal var opener: suspend (Context, Uri, String?) -> Document? = opener@{ context, uri, password ->
      // Come la famiglia: senza il motore isolato (spento dall'app, o la JVM delle prove) il fornitore cede il passo subito,
      // senza aspettare un collegamento che non arriva.
      if (!FluidPdfIsolation.engineAvailable) return@opener null
      FluidPdfDocument.open(context, uri, password).let { pdf ->
        object : Document {
          override val count: Int get() = pdf.count
          override val locked: Boolean get() = pdf.locked
          override suspend fun pageText(index: Int): FluidPageTextLayout = pdf.pageText(index)
          override fun close() = pdf.close()
        }
      }
    }

    /** Il fornitore di serie, per le prove. */
    internal val Default: suspend (Context, Uri, String?) -> Document? = opener

    /**
     * R38 · E-128 · Chi apre il PDF da un descrittore: di serie [FluidPdfDocument] su un duplicato (il documento lo chiude,
     * anche se l'apertura fallisce), mai una copia privata (`maxCopyBytes` 0: il descrittore di un'altra app non finisce in
     * chiaro nella cache). Le prove sul PC lo cambiano, come [opener].
     */
    @Volatile
    internal var descriptorOpener: suspend (Context, ParcelFileDescriptor, String?) -> Document? = opener@{ context, descriptor, password ->
      if (!FluidPdfIsolation.engineAvailable) return@opener null
      // Revisione M1: `dup()` è una chiamata di sistema breve, senza cambiare filo (un annullamento all'uscita di
      // `withContext` lo perdeva aperto); se l'apertura non arriva al documento, anche annullata, il duplicato si chiude.
      val copy = descriptor.dup()
      val pdf = try {
        FluidPdfDocument.open(context, copy, password, maxCopyBytes = 0)
      } catch (t: Throwable) {
        runCatching { copy.close() }
        throw t
      }
      object : Document {
        override val count: Int get() = pdf.count
        override val locked: Boolean get() = pdf.locked
        override suspend fun pageText(index: Int): FluidPageTextLayout = pdf.pageText(index)
        override fun close() = pdf.close()
      }
    }

    /** Quello di serie, per le prove. */
    internal val DefaultDescriptor: suspend (Context, ParcelFileDescriptor, String?) -> Document? = descriptorOpener
  }
}
