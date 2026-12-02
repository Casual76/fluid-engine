package dev.antigravity.fluidengine.viewer.data

import android.net.Uri
import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.ui.fluid.FluidWebResponse
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import java.io.InputStream
import java.util.Locale

/**
 * F6C.13 · Ciò che un'app può dare alla famiglia «data». Di serie niente: la famiglia trovata con `ServiceLoader` apre
 * ogni file da sola, **senza rete** e senza leggere fuori dal file. Un'app che vuole di più installa un'istanza sua:
 *
 * ```kotlin
 * FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(
 *   resources = { source, path -> folderOf(source)?.resolve(path)?.takeIf { it.isFile }?.inputStream() },
 * )))
 * ```
 *
 * @param resources le risorse relative di un HTML o di un Markdown aperto da una cartella (`style.css`,
 *   `immagini/foto.png`): l'app sa da dove viene il file e se può leggerne la cartella. Il percorso è già pulito: niente
 *   `..` che esce, niente schema, niente host. `null`, o un `null` restituito: la risorsa resta bloccata.
 * @param remoteImages il permesso di caricare le immagini remote di un HTML o di una mail, con il **client dell'app**
 *   (senza cookie, referer né credenziali: vedi `FluidWebContent`). Con questo la pagina mostra «Carica immagini»; senza,
 *   le immagini remote restano bloccate e **nessuna richiesta parte mai**.
 * @param openLink cosa fa un tocco su un collegamento (http, https, mailto, tel). `null`: il gestore di sistema.
 * @param openFile «Apri con…» per un file dentro il file (l'allegato di una mail): l'app riceve una copia in cache.
 *   `null`: l'allegato si apre solo dentro il visore.
 * @param strings le parole delle pagine. Di serie (F8.53) quelle della lingua del telefono, scelte quando il file si apre;
 *   quelle date dall'app vincono.
 * @param locale la Locale di date e numeri (F8.52). `null`: quella che le parole scelgono dalla configurazione del
 *   telefono ([FluidDataStrings.formatLocale]): di serie l'italiano, in inglese quella del telefono se è inglese.
 */
@Immutable
data class FluidDataSettings(
  val resources: ((source: FluidViewerSource, path: String) -> InputStream?)? = null,
  val remoteImages: ((Uri) -> FluidWebResponse)? = null,
  val openLink: ((String) -> Unit)? = null,
  val openFile: ((name: String, mimeType: String?, file: File) -> Unit)? = null,
  val strings: FluidDataStrings = UnsetDataStrings,
  val locale: Locale? = null,
)

/** Le parole delle pagine della famiglia «data». Come le altre `Fluid*Strings`: un'app tradotta le passa tutte. */
@Immutable
data class FluidDataStrings(
  val rendered: String = "Reso",
  val source: String = "Sorgente",
  val tree: String = "Albero",
  val text: String = "Testo",
  val find: String = "Trova",
  val showMore: (shown: Int, total: Int) -> String = { shown, total -> "Mostra altri ${minOf(DataProfile.TreePage, total - shown)} · ${DataText.count(shown)} di ${DataText.count(total)}" },
  val truncated: (nodes: Int) -> String = { "Il file continua: mostrati i primi ${DataText.count(it)} valori" },
  val invalid: String = "Il file non è valido",
  val showInText: String = "Mostra nel testo",
  val loadImages: String = "Carica immagini",
  val remoteBlocked: (count: Int) -> String = { if (it == 1) "1 immagine remota bloccata" else "$it immagini remote bloccate" },
  val contents: String = "Indice",
  val previousChapter: String = "Capitolo precedente",
  val nextChapter: String = "Capitolo successivo",
  val chapter: (current: Int, count: Int, percent: Int) -> String = { current, count, percent -> "Capitolo $current di $count · $percent%" },
  val attachments: String = "Allegati",
  val backToMessage: String = "Torna al messaggio",
  val from: String = "Da",
  val to: String = "A",
  val cc: String = "Cc",
  val date: String = "Data",
  val noSubject: String = "(senza oggetto)",
  val addToCalendar: String = "Aggiungi al calendario",
  val addToContacts: String = "Aggiungi ai contatti",
  val allDay: String = "Tutto il giorno",
  val copied: String = "Copiato",
  val empty: String = "Il file è vuoto",
  val webFailed: String = "La pagina non si può mostrare qui",
  val loading: String = "Caricamento",
  val protectedTitle: String = "Protetto da DRM",
  val openWith: String = "Apri con…",
  val share: String = "Condividi",
  /** F6C.19 · Le azioni del tipo dell'albero in «•••». */
  val more: String = "Altro",
  val expandAll: String = "Espandi tutto",
  val collapseAll: String = "Comprimi tutto",
  /**
   * F6C.20 · Le azioni del tipo delle altre pagine in «•••»: Markdown, HTML, EPUB, mail, calendario e contatti. Mai le
   * parole del menu del file («Copia», «Condividi»…), che il visore toglierebbe da «•••»: per questo «Copia il testo».
   * «Indice» del Markdown è [contents], «Allegati» della mail è [attachments].
   */
  val copyText: String = "Copia il testo",
  val textSize: String = "Dimensione del testo",
  val textSizeStep: (percent: Int) -> String = { "$it%" },
  val reload: String = "Ricarica",
  val backToStart: String = "Torna all'inizio",
  val allHeaders: String = "Mostra tutte le intestazioni",
  val fewerHeaders: String = "Mostra meno intestazioni",
  val copyEvents: String = "Copia gli eventi",
  val copyContacts: String = "Copia i contatti",
  // --- F8.52 ---
  /**
   * La Locale di date e numeri: riceve quella della configurazione del telefono. Di serie l'italiano, come prima; in
   * inglese quella del telefono se è inglese, altrimenti l'inglese americano. [FluidDataSettings.locale] vince.
   */
  val formatLocale: (configuration: Locale) -> Locale = { Locale.ITALY },
  /** I nomi dei tipi. */
  val typeNames: FluidDataTypeStrings = FluidDataTypeStrings(),
  /** L'albero, il testo sorgente, i capitoli, gli allegati e le miniature. */
  val page: FluidDataPageStrings = FluidDataPageStrings(),
  /** Il pannello info. */
  val info: FluidDataInfoStrings = FluidDataInfoStrings(),
  /** I calendari. */
  val calendar: FluidDataCalendarStrings = FluidDataCalendarStrings(),
  /** I contatti. */
  val contacts: FluidDataContactStrings = FluidDataContactStrings(),
  /** Le frasi degli errori e dei libri protetti. */
  val errors: FluidDataErrorStrings = FluidDataErrorStrings(),
  // --- fine F8.52 ---
) {
  companion object {
    /**
     * F8.49 (E-34) · Le stesse parole in inglese, tutte (F8.52: anche il pannello info, calendario, contatti, mail,
     * libri ed errori). Si danno alla famiglia all'avvio:
     * `FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english())))`.
     * Date e numeri seguono la Locale del telefono se è inglese, altrimenti l'inglese americano; per un'altra Locale,
     * `FluidDataSettings(locale = …)`.
     */
    fun english(): FluidDataStrings = FluidDataStrings(
      rendered = "Rendered",
      source = "Source",
      tree = "Tree",
      text = "Text",
      find = "Find",
      showMore = { shown, total ->
        "Show ${minOf(DataProfile.TreePage, total - shown)} more · ${englishCount(shown)} of ${englishCount(total)}"
      },
      truncated = { "The file goes on: the first ${englishCount(it)} values are shown" },
      invalid = "The file isn’t valid",
      showInText = "Show in text",
      loadImages = "Load images",
      remoteBlocked = { if (it == 1) "1 remote image blocked" else "$it remote images blocked" },
      contents = "Contents",
      previousChapter = "Previous chapter",
      nextChapter = "Next chapter",
      chapter = { current, count, percent -> "Chapter $current of $count · $percent%" },
      attachments = "Attachments",
      backToMessage = "Back to message",
      from = "From",
      to = "To",
      cc = "Cc",
      date = "Date",
      noSubject = "(no subject)",
      addToCalendar = "Add to calendar",
      addToContacts = "Add to contacts",
      allDay = "All day",
      copied = "Copied",
      empty = "The file is empty",
      webFailed = "The page can’t be shown here",
      loading = "Loading",
      protectedTitle = "DRM protected",
      openWith = "Open with…",
      share = "Share",
      more = "More",
      expandAll = "Expand all",
      collapseAll = "Collapse all",
      copyText = "Copy text",
      textSize = "Text size",
      textSizeStep = { "$it%" },
      reload = "Reload",
      backToStart = "Back to top",
      allHeaders = "Show all headers",
      fewerHeaders = "Show fewer headers",
      copyEvents = "Copy events",
      copyContacts = "Copy contacts",
      formatLocale = { if (it.language == "en") it else Locale.US },
      typeNames = FluidDataTypeStrings.english(),
      page = FluidDataPageStrings.english(),
      info = FluidDataInfoStrings.english(),
      calendar = FluidDataCalendarStrings.english(),
      contacts = FluidDataContactStrings.english(),
      errors = FluidDataErrorStrings.english(),
    )
  }
}

/** Un numero nella Locale della pagina che scrive, o all'americana: «100,000». */
private fun englishCount(n: Int): String = String.format(DataLocaleScope.or(Locale.US), "%,d", n)
