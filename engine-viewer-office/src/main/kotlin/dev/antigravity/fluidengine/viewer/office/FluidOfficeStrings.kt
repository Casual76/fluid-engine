package dev.antigravity.fluidengine.viewer.office

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import java.util.Locale

/**
 * F8.52 · Le parole della famiglia «office»: i nomi dei tipi, il pannello info, i testi che le pagine disegnano al posto
 * di ciò che non sanno rendere e le frasi degli errori. Di serie (F8.53) nella lingua del telefono, italiano o inglese. La famiglia si trova da sola
 * (`META-INF/services`): un'app con parole sue le cambia una volta all'avvio, prima di aprire il primo file:
 *
 * ```kotlin
 * FluidOfficeStrings.current = FluidOfficeStrings.english()
 * ```
 *
 * Si leggono quando il file si apre (anche [dev.antigravity.fluidengine.viewer.office.officeInfo] le legge così, se non
 * gliene date altre). I nomi dei caratteri, le sigle (RTF, ODP, SmartArt) e i valori delle celle non si traducono.
 */
@Immutable
data class FluidOfficeStrings(
  // I tipi, sotto il nome del file.
  val word: String = "Documento Word",
  val openDocumentText: String = "Documento OpenDocument",
  val rtf: String = "Documento RTF",
  val excel: String = "Cartella Excel",
  val openDocumentSheet: String = "Foglio OpenDocument",
  val powerPoint: String = "Presentazione PowerPoint",
  val openDocumentPresentation: String = "Presentazione OpenDocument",
  // Le sezioni del pannello info.
  val sectionDocument: String = "Documento",
  val sectionContent: String = "Contenuto",
  val sectionFonts: String = "Caratteri",
  val sectionLayout: String = "Impaginazione",
  val sectionReading: String = "Lettura",
  val sectionSheets: String = "Fogli",
  val sectionCalculation: String = "Calcolo",
  val sectionNotes: String = "Note del relatore",
  // Le righe.
  val title: String = "Titolo",
  val author: String = "Autore",
  val firstAuthor: String = "Primo autore",
  val created: String = "Creato",
  val modified: String = "Modificato",
  val revision: String = "Revisione",
  val application: String = "Applicazione",
  val wordsLabel: String = "Parole",
  val slidesLabel: String = "Slide",
  val paperSize: String = "Foglio",
  val pagesLabel: String = "Pagine",
  val paginationStopped: String = "Impaginazione interrotta",
  val readError: String = "Errore di lettura",
  val reason: String = "Motivo",
  val sheetsLabel: String = "Fogli",
  val formulas: String = "Formule",
  val formulasPartial: String = "Conteggio parziale durante la lettura",
  val values: String = "Valori",
  val savedResults: String = "Risultati salvati nel file",
  val lineBreaks: String = "A capo",
  val nonLatinLineBreaks: String = "Approssimati per i caratteri non latini",
  val partialRendering: String = "Resa parziale",
  /** Il carattere che sostituisce quello del file, con le stesse misure. */
  val sameMetrics: (font: String) -> String = { "$it · stesse misure" },
  val approximateMetrics: (font: String) -> String = { "$it · misure approssimate" },
  // I fatti in cima al pannello e il sottotitolo.
  val pageCount: (count: Int) -> String = { if (it == 1) "1 pagina" else "$it pagine" },
  val sheetCount: (count: Int) -> String = { if (it == 1) "1 foglio" else "$it fogli" },
  /** [count] è il numero come lo scrive il file. */
  val wordCount: (count: String) -> String = { if (it == "1") "1 parola" else "$it parole" },
  val slideCount: (count: Int) -> String = { "$it slide" },
  /** Il titolo di una slide, nelle note del relatore. */
  val slide: (number: Int) -> String = { "Slide $it" },
  // Ciò che le pagine scrivono.
  val drawing: String = "[Disegno]",
  val chart: String = "Grafico",
  val chartTitled: (title: String) -> String = { "Grafico · $it" },
  val embeddedObject: String = "Oggetto incorporato",
  /** Il nome di un foglio OpenDocument che non ne ha uno. */
  val unnamedSheet: String = "Foglio",
  // Ciò che la pagina non mostra com'è (sezione «Lettura»).
  val anchoredDrawings: String = "Disegni e grafici ancorati al foglio",
  val placeholder: (what: String) -> String = { "$it: segnaposto" },
  val geometry: (name: String) -> String = { "Geometria $it mostrata nel suo riquadro" },
  val simplifiedGradient: String = "Sfumatura della forma semplificata",
  val wordDrawing: String = "Disegno o grafico Word",
  val columnsMerged: String = "Colonne impaginate in una colonna",
  val wordBlock: (name: String) -> String = { "Blocco Word: $it" },
  val comments: String = "Commenti",
  val revisions: String = "Revisioni: mostrato il testo finale",
  /** Le frasi degli errori: in `FluidViewerException.message`, e «Motivo» nel pannello info. */
  val errors: FluidOfficeErrorStrings = FluidOfficeErrorStrings(),
  /**
   * La Locale con cui il pannello info scrive le date del documento: riceve quella di formato del telefono. Di serie la
   * usa così com'è; in inglese la tiene se è inglese, altrimenti usa l'inglese americano.
   */
  val formatLocale: (device: Locale) -> Locale = { it },
) {
  companion object {
    /**
     * Le parole in uso. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]): `FluidOfficeStrings()` su un
     * telefono italiano, [english] su tutti gli altri, e seguono un cambio di lingua. Un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidOfficeStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidOfficeStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidOfficeStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidOfficeStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidOfficeStrings = ByLanguage.of(language)

    /**
     * Le stesse parole in inglese. Dalla F8.53 la riga all'avvio `FluidOfficeStrings.current = FluidOfficeStrings.english()` non serve
     * più (su un telefono che non è in italiano sono già queste); resta valida.
     */
    fun english(): FluidOfficeStrings = FluidOfficeStrings(
      word = "Word Document",
      openDocumentText = "OpenDocument Text",
      rtf = "RTF Document",
      excel = "Excel Workbook",
      openDocumentSheet = "OpenDocument Spreadsheet",
      powerPoint = "PowerPoint Presentation",
      openDocumentPresentation = "OpenDocument Presentation",
      sectionDocument = "Document",
      sectionContent = "Contents",
      sectionFonts = "Fonts",
      sectionLayout = "Layout",
      sectionReading = "Reading",
      sectionSheets = "Sheets",
      sectionCalculation = "Calculation",
      sectionNotes = "Speaker Notes",
      title = "Title",
      author = "Author",
      firstAuthor = "Original author",
      created = "Created",
      modified = "Modified",
      revision = "Revision",
      application = "Application",
      wordsLabel = "Words",
      slidesLabel = "Slides",
      paperSize = "Page size",
      pagesLabel = "Pages",
      paginationStopped = "Layout stopped",
      readError = "Read error",
      reason = "Reason",
      sheetsLabel = "Sheets",
      formulas = "Formulas",
      formulasPartial = "Partial count while reading",
      values = "Values",
      savedResults = "Results saved in the file",
      lineBreaks = "Line breaks",
      nonLatinLineBreaks = "Approximate for non-Latin characters",
      partialRendering = "Partial rendering",
      sameMetrics = { "$it · same metrics" },
      approximateMetrics = { "$it · approximate metrics" },
      pageCount = { if (it == 1) "1 page" else "$it pages" },
      sheetCount = { if (it == 1) "1 sheet" else "$it sheets" },
      wordCount = { if (it == "1") "1 word" else "$it words" },
      slideCount = { if (it == 1) "1 slide" else "$it slides" },
      slide = { "Slide $it" },
      drawing = "[Drawing]",
      chart = "Chart",
      chartTitled = { "Chart · $it" },
      embeddedObject = "Embedded object",
      unnamedSheet = "Sheet",
      anchoredDrawings = "Drawings and charts anchored to the sheet",
      placeholder = { "$it: placeholder" },
      geometry = { "Shape $it shown in its frame" },
      simplifiedGradient = "Shape gradient simplified",
      wordDrawing = "Word drawing or chart",
      columnsMerged = "Columns laid out as one column",
      wordBlock = { "Word block: $it" },
      comments = "Comments",
      revisions = "Revisions: the final text is shown",
      errors = FluidOfficeErrorStrings.english(),
      formatLocale = { if (it.language == "en") it else Locale.US },
    )
  }
}

/** F8.52 · Le frasi degli errori della famiglia «office» ([FluidOfficeStrings.errors]). */
@Immutable
data class FluidOfficeErrorStrings(
  val protectedDocument: String = "Documento protetto da password",
  val rtfTooLarge: String = "RTF oltre 8 MB",
  val unexpectedBinary: String = "Formato Office binario inatteso",
  val tooManyParts: String = "Oltre 8192 parti nel documento",
  val unknownType: String = "Tipo Office sconosciuto",
  val noPages: String = "Nessuna pagina",
  val xmlStructureLimit: String = "Struttura XML oltre il limite",
  val unknownXmlEntity: String = "Entità XML sconosciuta",
  val xmlTextLimit: String = "Testo XML oltre il limite",
  val invalidXml: String = "XML non valido",
  val invalidXmlDocument: String = "Documento XML non valido",
  val multipleXmlRoots: String = "XML con più radici",
  val partTooLarge: String = "Parte del documento oltre 32 MB",
  val expandedTooLarge: String = "Contenuto espanso oltre 128 MB",
  val damagedZipPart: String = "Parte ZIP incompleta o danneggiata",
  val zipPartOverDeclared: String = "La parte ZIP supera la dimensione dichiarata",
  val missingPart: (path: String) -> String = { "Manca la parte $it" },
  val fileTooLarge: (limit: Long) -> String = { "File oltre il limite di $it byte" },
  val badPageSize: String = "Dimensioni o margini del foglio non validi",
  val tooManyPages: String = "Oltre 3000 pagine",
  val pageMemory: String = "Memoria insufficiente per la pagina Office",
  val tooManyColumns: String = "Oltre 16.384 colonne",
  val missingSheet: (name: String) -> String = { "Foglio mancante: $it" },
  val invalidSheetXml: String = "XML del foglio non valido",
  val tooManyCells: String = "Oltre 250.000 celle",
  val truncatedCell: String = "Cella troncata",
  val invalidTextIndex: String = "Indice testo non valido",
  val missingSheetReference: String = "Riferimento al foglio mancante",
  val missingSheetName: String = "Nome del foglio mancante",
  val noSheets: String = "Nessun foglio nel documento",
  val slideWithoutRelation: String = "Slide senza relazione",
  val noSlides: String = "Presentazione senza slide",
  val noOdpSlides: String = "Presentazione ODP senza slide",
  val missingWordBody: String = "Corpo Word mancante",
  val missingOdtBody: String = "Corpo ODT mancante",
  val missingOdsBody: String = "Corpo ODS mancante",
  val missingRtfHeader: String = "Intestazione RTF mancante",
  val rtfStructureLimit: String = "Struttura RTF oltre il limite",
  val unbalancedRtfGroups: String = "Gruppi RTF non bilanciati",
  val truncatedRtfCommand: String = "Comando RTF troncato",
  val invalidRtfByte: String = "Byte RTF non valido",
  val missingRtfLength: String = "Lunghezza RTF assente",
  val truncatedRtfBlock: String = "Blocco RTF troncato",
  val incompleteRtf: String = "RTF incompleto",
  val invalidRtfImage: String = "Immagine RTF non valida",
) {
  companion object {
    fun english(): FluidOfficeErrorStrings = FluidOfficeErrorStrings(
      protectedDocument = "Password-protected document",
      rtfTooLarge = "RTF larger than 8 MB",
      unexpectedBinary = "Unexpected binary Office format",
      tooManyParts = "More than 8192 parts in the document",
      unknownType = "Unknown Office type",
      noPages = "No pages",
      xmlStructureLimit = "XML structure over the limit",
      unknownXmlEntity = "Unknown XML entity",
      xmlTextLimit = "XML text over the limit",
      invalidXml = "Invalid XML",
      invalidXmlDocument = "Invalid XML document",
      multipleXmlRoots = "XML with more than one root",
      partTooLarge = "Document part larger than 32 MB",
      expandedTooLarge = "Expanded content larger than 128 MB",
      damagedZipPart = "Incomplete or damaged ZIP part",
      zipPartOverDeclared = "The ZIP part is larger than its declared size",
      missingPart = { "Missing part $it" },
      fileTooLarge = { "File over the limit of $it bytes" },
      badPageSize = "Invalid page size or margins",
      tooManyPages = "More than 3000 pages",
      pageMemory = "Not enough memory for the Office page",
      tooManyColumns = "More than 16,384 columns",
      missingSheet = { "Missing sheet: $it" },
      invalidSheetXml = "Invalid sheet XML",
      tooManyCells = "More than 250,000 cells",
      truncatedCell = "Truncated cell",
      invalidTextIndex = "Invalid text index",
      missingSheetReference = "Missing sheet reference",
      missingSheetName = "Missing sheet name",
      noSheets = "No sheets in the document",
      slideWithoutRelation = "Slide without a relationship",
      noSlides = "Presentation without slides",
      noOdpSlides = "ODP presentation without slides",
      missingWordBody = "Missing Word body",
      missingOdtBody = "Missing ODT body",
      missingOdsBody = "Missing ODS body",
      missingRtfHeader = "Missing RTF header",
      rtfStructureLimit = "RTF structure over the limit",
      unbalancedRtfGroups = "Unbalanced RTF groups",
      truncatedRtfCommand = "Truncated RTF command",
      invalidRtfByte = "Invalid RTF byte",
      missingRtfLength = "Missing RTF length",
      truncatedRtfBlock = "Truncated RTF block",
      incompleteRtf = "Incomplete RTF",
      invalidRtfImage = "Invalid RTF image",
    )
  }
}
