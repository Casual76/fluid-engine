package dev.antigravity.fluidengine.viewer.pdf

import androidx.compose.runtime.Immutable
import android.os.Build
import android.os.Process
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.31 · Le parole del PDF fuori dal preset delle pagine: la frase del file che non si apre e le righe del pannello info.
 * La famiglia si apre da sola (`META-INF/services`). Di serie (F8.53) [current] segue la lingua del telefono: italiano se è
 * italiano, altrimenti inglese. Un'app con parole sue le mette in [current], una volta all'avvio, e vincono.
 * Le parole della richiesta della password, dell'indice e della selezione stanno in `FluidPagesPresetStrings`.
 */
@Immutable
data class FluidPdfStrings(
  /** Lo sconosciuto di un PDF rotto, o che ha fatto cadere il motore isolato. */
  val cannotOpen: String = "Non riesco ad aprirlo.",
  /** F8.31c · Il file non si legge, neanche dall'app: la cassaforte chiusa, il permesso tolto, il file sparito. */
  val cannotRead: String = "Non riesco a leggere il file.",
  /**
   * F8.31c · Il telefono non lascia leggere il file al motore protetto, e le copie di questo file sono spente
   * (`FluidViewerOptions(sourceMaxCopyBytes = 0)`, la cassaforte).
   */
  val needsCopy: String = "Su questo telefono il PDF si apre solo da una copia, e per questo file le copie sono spente.",
  /** F8.31c · Il PDF andrebbe copiato per aprirlo, ma è più grande della copia permessa. */
  val tooLargeToCopy: String = "Il PDF è troppo grande per aprirlo da una copia.",
  /** F8.31c · Una lettura del file non riesce, anche dopo i tentativi (il NAS che non risponde): si riprova dopo. */
  val notResponding: String = "Il file non risponde. Riprova tra poco.",
  /** F8.31c · Il file arriva così piano che il motore si è fermato (il NAS lento). */
  val tooSlow: String = "Il file arriva troppo piano. Riprova tra poco.",
  val pages: String = "Pagine",
  val version: String = "Versione",
  val versionValue: (String) -> String = { "PDF $it" },
  val sectionDocument: String = "Documento",
  val title: String = "Titolo",
  val author: String = "Autore",
  val subject: String = "Oggetto",
  val keywords: String = "Parole chiave",
  val creator: String = "Creato con",
  val producer: String = "Prodotto da",
  val created: String = "Creato",
  val modified: String = "Modificato",
  val sectionSecurity: String = "Sicurezza",
  val encryption: String = "Cifratura",
  val encryptedWithPassword: String = "Sì, con password",
  val encryptedOpen: String = "Sì, si apre senza password",
  val notEncrypted: String = "No",
  val locked: String = "Protetto da password",
  /** La data e l'ora di una proprietà, nella lingua del telefono. */
  val date: (Long) -> String = { millis ->
    DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
  },
  /**
   * F8.49 (E-34) · Il nome del tipo, sotto il nome del file nel pannello info. La famiglia lo rilegge da [current] ogni volta
   * che il registro chiede i tipi (F8.53).
   */
  val documentType: String = "Documento PDF",
) {
  companion object {
    /**
     * Le parole in uso. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]): `FluidPdfStrings()` su
     * un telefono italiano, [english] su tutti gli altri, e seguono un cambio di lingua. Un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidPdfStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidPdfStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidPdfStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidPdfStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidPdfStrings = ByLanguage.of(language)

    /**
     * F8.49 (E-34) · Le stesse parole in inglese. Dalla F8.53 la riga all'avvio `FluidPdfStrings.current =
     * FluidPdfStrings.english()` non serve più (resta valida).
     */
    fun english(): FluidPdfStrings = FluidPdfStrings(
      cannotOpen = "Couldn’t open it.",
      cannotRead = "Couldn’t read the file.",
      needsCopy = "On this phone the PDF can only be opened from a copy, and copies are turned off for this file.",
      tooLargeToCopy = "The PDF is too large to open from a copy.",
      notResponding = "The file isn’t responding. Try again shortly.",
      tooSlow = "The file is arriving too slowly. Try again shortly.",
      pages = "Pages",
      version = "Version",
      versionValue = { "PDF $it" },
      sectionDocument = "Document",
      title = "Title",
      author = "Author",
      subject = "Subject",
      keywords = "Keywords",
      creator = "Created with",
      producer = "Produced by",
      created = "Created",
      modified = "Modified",
      sectionSecurity = "Security",
      encryption = "Encryption",
      encryptedWithPassword = "Yes, with a password",
      encryptedOpen = "Yes, opens without a password",
      notEncrypted = "No",
      locked = "Password protected",
      // La data nella lingua del telefono se è inglese (con il suo ordine, per esempio en-GB), altrimenti in inglese.
      date = { millis ->
        val locale = Locale.getDefault().takeIf { it.language == "en" } ?: Locale.ENGLISH
        DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, locale).format(Date(millis))
      },
      documentType = "PDF Document",
    )
  }
}

/**
 * F8.31 · Il processo isolato del motore PDF, visto dall'app. Il processo isolato fa girare anche l'`Application` dell'app:
 * lì non ci sono file, rete né permessi, quindi un'`Application` che all'avvio legge un file o apre la rete esce subito:
 *
 * ```kotlin
 * override fun onCreate() {
 *   super.onCreate()
 *   if (FluidPdfIsolation.isIsolatedProcess()) return
 *   // … l'avvio di sempre
 * }
 * ```
 */
object FluidPdfIsolation {
  /** Vero dentro un processo isolato (quello del motore PDF, o un altro isolato dell'app). */
  fun isIsolatedProcess(): Boolean =
    if (Build.VERSION.SDK_INT >= 28) Process.isIsolated() else (Process.myUid() % 100_000) in 90_000..99_999

  /**
   * Falso spegne il motore isolato: i PDF tornano al `PdfRenderer` di serie di engine-viewer. Per le prove e per un'app che
   * deve tornare indietro senza una build. Sulla JVM delle prove (Robolectric) il motore non c'è comunque.
   */
  @Volatile
  @JvmStatic
  var enabled: Boolean = true

  internal val engineAvailable: Boolean get() = enabled && Build.FINGERPRINT != "robolectric"
}
