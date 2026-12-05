package dev.antigravity.fluidengine.viewer

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.52 · Le frasi dei file che non si aprono nel registro e nei preset di serie di engine-viewer: finiscono nel
 * messaggio di [FluidViewerException] (e quindi in [FluidViewerDocument.failure]), che un'app può mostrare. Di serie (F8.53) nella lingua del telefono, italiano o inglese; un'app con parole sue le cambia una volta all'avvio:
 *
 * ```kotlin
 * FluidViewerErrorStrings.current = FluidViewerErrorStrings.english()
 * ```
 *
 * Si leggono quando l'errore succede. I messaggi per chi programma (un tetto negativo, un documento chiuso, un'attesa
 * superata) restano come sono. Le frasi sotto la scheda del file, sullo schermo, sono altre: `FluidViewerException.notice`
 * (il PDF di `engine-viewer-pdf`, `FluidPdfStrings`) e le parole del visore.
 */
@Immutable
data class FluidViewerErrorStrings(
  val imageUnreadable: String = "Immagine non leggibile",
  val permissionDenied: String = "Permesso negato",
  val imageUndecodable: String = "Immagine non decodificabile",
  val imageFormatUnsupported: String = "Formato d'immagine non decodificabile qui",
  /** [what]: il nome del file o il suo indirizzo. */
  val pdfUnreadable: (what: String) -> String = { "PDF non leggibile: $it" },
  val pdfCopyUnreadable: String = "Copia del PDF non leggibile",
  val pdfProtected: String = "PDF protetto da password",
  val pdfBroken: String = "PDF rotto o non valido",
  val badDescriptor: String = "Descrittore non valido",
  val permissionDeniedFor: (what: String) -> String = { "Permesso negato: $it" },
  val pdfStreamTooLarge: (maxBytes: Long) -> String = { "PDF oltre $it byte da un flusso" },
  val textUnreadable: (name: String) -> String = { "Testo non leggibile: $it" },
  val notOpened: (name: String) -> String = { "Il file non si apre: $it" },
  val tooLargeToOpen: (name: String) -> String = { "Il file è troppo grande da aprire: $it" },
  val deviceCannotOpen: (name: String) -> String = { "Questo dispositivo non apre il file: $it" },
  val noMemory: String = "Memoria disponibile insufficiente per questa anteprima",
  val sourceClosed: (name: String) -> String = { "Sorgente chiusa: $it" },
  val streamTooLarge: (maxBytes: Long, name: String) -> String = { maxBytes, name -> "Oltre $maxBytes byte da un flusso: $name" },
  val fileUnreadable: (name: String) -> String = { "File non leggibile: $it" },
  /** R7-C1 · La copia privata di un file lento ([FluidViewerCopy]) che il telefono non ha potuto scrivere. */
  val copyNotSaved: (name: String) -> String = { "Copia non salvata: $it" },
  /** R7-C1 · La copia privata che non si scrive perché il telefono è pieno ([FluidViewerFailure.NoSpace]). */
  val noSpaceFor: (name: String) -> String = { "Spazio libero insufficiente per la copia: $it" },
) {
  companion object {
    /**
     * Le frasi in uso. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]): `FluidViewerErrorStrings()` su un
     * telefono italiano, [english] su tutti gli altri, e seguono un cambio di lingua. Un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidViewerErrorStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidViewerErrorStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidViewerErrorStrings() }, { english() })

    /** F8.53 · Le frasi di una lingua: `FluidViewerErrorStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidViewerErrorStrings = ByLanguage.of(language)

    /**
     * Le stesse frasi in inglese. Dalla F8.53 la riga all'avvio `FluidViewerErrorStrings.current = FluidViewerErrorStrings.english()` non serve
     * più (su un telefono che non è in italiano sono già queste); resta valida.
     */
    fun english(): FluidViewerErrorStrings = FluidViewerErrorStrings(
      imageUnreadable = "The image can’t be read",
      permissionDenied = "Permission denied",
      imageUndecodable = "The image can’t be decoded",
      imageFormatUnsupported = "This image format can’t be decoded here",
      pdfUnreadable = { "The PDF can’t be read: $it" },
      pdfCopyUnreadable = "The PDF copy can’t be read",
      pdfProtected = "Password-protected PDF",
      pdfBroken = "The PDF is damaged or invalid",
      badDescriptor = "Invalid file descriptor",
      permissionDeniedFor = { "Permission denied: $it" },
      pdfStreamTooLarge = { "The PDF stream is larger than $it bytes" },
      textUnreadable = { "The text can’t be read: $it" },
      notOpened = { "The file can’t be opened: $it" },
      tooLargeToOpen = { "The file is too large to open: $it" },
      deviceCannotOpen = { "This device can’t open the file: $it" },
      noMemory = "Not enough memory available for this preview",
      sourceClosed = { "Source closed: $it" },
      streamTooLarge = { maxBytes, name -> "The stream is larger than $maxBytes bytes: $name" },
      fileUnreadable = { "The file can’t be read: $it" },
      copyNotSaved = { "The copy couldn’t be saved: $it" },
      noSpaceFor = { "Not enough free space for the copy: $it" },
    )
  }
}
