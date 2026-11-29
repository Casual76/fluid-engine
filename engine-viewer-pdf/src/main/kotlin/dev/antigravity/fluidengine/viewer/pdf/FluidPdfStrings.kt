package dev.antigravity.fluidengine.viewer.pdf

import androidx.compose.runtime.Immutable
import android.os.Build
import android.os.Process
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * F8.31 · Le parole del PDF fuori dal preset delle pagine: la frase del file che non si apre e le righe del pannello info.
 * La famiglia si apre da sola (`META-INF/services`): un'app che traduce mette le sue in [current], una volta all'avvio.
 * Le parole della richiesta della password, dell'indice e della selezione stanno in `FluidPagesPresetStrings`.
 */
@Immutable
data class FluidPdfStrings(
  /** Lo sconosciuto di un PDF rotto, o che ha fatto cadere il motore isolato. */
  val cannotOpen: String = "Non riesco ad aprirlo.",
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
) {
  companion object {
    /** Le parole in uso. Un'app che traduce le cambia all'avvio. */
    @Volatile
    @JvmStatic
    var current: FluidPdfStrings = FluidPdfStrings()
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
