package dev.antigravity.fluidengine.viewer.graphics

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.52 · Le parole della famiglia «graphics» (immagini speciali, RAW, TIFF, Photoshop, SVG e caratteri): il pannello
 * info, il provino dei caratteri con il suo «•••» e le frasi degli errori. Di serie (F8.53) nella lingua del telefono, italiano o inglese. La famiglia si trova da
 * sola (`META-INF/services`): un'app con parole sue le cambia una volta all'avvio, prima di aprire il primo file:
 *
 * ```kotlin
 * FluidGraphicsStrings.current = FluidGraphicsStrings.english()
 * ```
 *
 * Le sigle dei formati (HEIC, AVIF, RAW, TIFF, PSD, SVG, TrueType, OpenType, WOFF…) e i nomi scritti dentro un carattere
 * non si traducono.
 */
@Immutable
data class FluidGraphicsStrings(
  /** Il nome del tipo delle collezioni di caratteri (TTC, OTC): gli altri tipi sono sigle. */
  val fontCollection: String = "Collezione di caratteri",
  // Il pannello info.
  val preview: String = "Anteprima",
  val format: String = "Formato",
  val dimensions: String = "Dimensioni",
  val rendering: String = "Resa",
  val vectorDrawing: String = "Disegno vettoriale",
  val sectionReading: String = "Lettura",
  val pages: String = "Pagine",
  val firstPage: String = "Prima pagina",
  val sectionImage: String = "Immagine",
  val pixelPreview: String = "Anteprima in pixel",
  // Photoshop.
  val layers: String = "Livelli",
  val color: String = "Colore",
  val colorBitmap: String = "Bitmap",
  val colorGrayscale: String = "Scala di grigi",
  val colorIndexed: String = "Indicizzato",
  val colorMode: (mode: Int) -> String = { "Modo $it" },
  val depth: String = "Profondità",
  val bitsPerChannel: (bits: Int) -> String = { "$it bit per canale" },
  val savedThumbnail: String = "Miniatura salvata in Photoshop",
  val compositeImage: String = "Immagine composita",
  // RAW.
  val androidDng: String = "Decodifica DNG di Android",
  val cameraRendering: String = "Sviluppo della fotocamera",
  val alternative: String = "Alternativa",
  val embeddedPreview: String = "Anteprima incorporata (sviluppo della fotocamera)",
  val make: String = "Marca",
  val model: String = "Modello",
  val lens: String = "Obiettivo",
  val date: String = "Data",
  val iso: String = "ISO",
  val exposureTime: String = "Tempo",
  val aperture: String = "Diaframma",
  val focalLength: String = "Focale",
  val exposureBias: String = "Compensazione",
  val sectionCamera: String = "Fotocamera ed esposizione",
  val coordinates: String = "Coordinate",
  val sectionLocation: String = "Posizione",
  /** I caratteri: il pannello info, la copertura e il provino. */
  val fonts: FluidGraphicsFontStrings = FluidGraphicsFontStrings(),
  /** Le frasi degli errori: in `FluidViewerException.message`, o nella riga «Anteprima» di un tipo non supportato qui. */
  val errors: FluidGraphicsErrorStrings = FluidGraphicsErrorStrings(),
) {
  companion object {
    /**
     * Le parole in uso. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]): `FluidGraphicsStrings()` su un
     * telefono italiano, [english] su tutti gli altri, e seguono un cambio di lingua. Un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidGraphicsStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidGraphicsStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidGraphicsStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidGraphicsStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidGraphicsStrings = ByLanguage.of(language)

    /**
     * Le stesse parole in inglese. Dalla F8.53 la riga all'avvio `FluidGraphicsStrings.current = FluidGraphicsStrings.english()` non serve
     * più (su un telefono che non è in italiano sono già queste); resta valida.
     */
    fun english(): FluidGraphicsStrings = FluidGraphicsStrings(
      fontCollection = "Font collection",
      preview = "Preview",
      format = "Format",
      dimensions = "Dimensions",
      rendering = "Rendering",
      vectorDrawing = "Vector drawing",
      sectionReading = "Reading",
      pages = "Pages",
      firstPage = "First page",
      sectionImage = "Image",
      pixelPreview = "Preview in pixels",
      layers = "Layers",
      color = "Color",
      colorBitmap = "Bitmap",
      colorGrayscale = "Grayscale",
      colorIndexed = "Indexed",
      colorMode = { "Mode $it" },
      depth = "Depth",
      bitsPerChannel = { "$it bits per channel" },
      savedThumbnail = "Thumbnail saved by Photoshop",
      compositeImage = "Composite image",
      androidDng = "Android DNG decoding",
      cameraRendering = "Camera rendering",
      alternative = "Alternative",
      embeddedPreview = "Embedded preview (camera rendering)",
      make = "Make",
      model = "Model",
      lens = "Lens",
      date = "Date",
      iso = "ISO",
      exposureTime = "Exposure time",
      aperture = "Aperture",
      focalLength = "Focal length",
      exposureBias = "Exposure bias",
      sectionCamera = "Camera and exposure",
      coordinates = "Coordinates",
      sectionLocation = "Location",
      fonts = FluidGraphicsFontStrings.english(),
      errors = FluidGraphicsErrorStrings.english(),
    )
  }
}

/** F8.52 · Le parole dei caratteri ([FluidGraphicsStrings.fonts]). */
@Immutable
data class FluidGraphicsFontStrings(
  /** La famiglia di un carattere che non la dice. */
  val unnamed: String = "Carattere",
  val regular: String = "Normale",
  val glyphs: String = "Glifi",
  val glyphsUnknown: String = "Non indicati",
  val variable: String = "Variabile",
  val yes: String = "Sì",
  val no: String = "No",
  val axes: String = "Assi",
  val family: String = "Famiglia",
  val style: String = "Stile",
  val author: String = "Autore",
  val notStated: String = "Non indicato",
  val sectionNames: String = "Nomi",
  val version: String = "Versione",
  val versionNotStated: String = "Non indicata",
  val fullName: String = "Nome completo",
  val postScriptName: String = "Nome PostScript",
  val manufacturer: String = "Produttore",
  val license: String = "Licenza",
  val licenseNotStated: String = "Non indicata",
  val copyright: String = "Copyright",
  val reference: String = "Riferimento",
  val unitsPerEm: String = "Unità per em",
  val sectionFont: String = "Carattere",
  val weight: String = "Peso OpenType",
  val tables: (count: Int) -> String = { "Tabelle presenti ($it)" },
  val sectionStructure: String = "Struttura",
  val scripts: String = "Scritture",
  val noScripts: String = "Nessuna rilevata",
  val sectionCoverage: String = "Copertura",
  val languages: String = "Lingue · alfabeto di base",
  val noLanguages: String = "Nessuna tra quelle verificate",
  /** Il carattere [number] (da uno) di una collezione, nel pannello info. */
  val collectionFont: (number: Int) -> String = { "Carattere $it" },
  val sectionCollection: String = "Collezione",
  // Le scritture.
  val latin: String = "Latino",
  val greek: String = "Greco",
  val cyrillic: String = "Cirillico",
  val hebrew: String = "Ebraico",
  val arabic: String = "Arabo",
  val devanagari: String = "Devanagari",
  val kana: String = "Kana",
  val han: String = "Han",
  val hangul: String = "Hangul",
  // Le lingue di cui si controlla l'alfabeto di base.
  val englishLanguage: String = "Inglese",
  val italianLanguage: String = "Italiano",
  val frenchLanguage: String = "Francese",
  val spanishLanguage: String = "Spagnolo",
  val germanLanguage: String = "Tedesco",
  val portugueseLanguage: String = "Portoghese",
  val polishLanguage: String = "Polacco",
  val greekLanguage: String = "Greco",
  val russianLanguage: String = "Russo",
  val ukrainianLanguage: String = "Ucraino",
  // I gruppi dei glifi nel provino.
  val uppercase: String = "Maiuscole",
  val lowercase: String = "Minuscole",
  val digits: String = "Cifre",
  val symbols: String = "Segni",
  /** La frase di prova in lettere latine (un pangramma). */
  val latinSentence: String = "Quel vitreo balzo fra squarci d'ombra",
  // Il provino e il suo «•••».
  val sampleAction: String = "Testo di prova…",
  val defaultSample: String = "Testo di serie",
  val size: String = "Dimensione",
  val threeSizes: String = "Tre misure",
  val variableAxes: String = "Assi variabili",
  val glyphsSection: String = "Glifi",
  val sampleTitle: String = "Testo di prova",
  val sampleMessage: String = "Appare nella frase di prova, al posto di quella di serie.",
  val cancel: String = "Annulla",
  val use: String = "Usa",
  val sampleField: String = "Testo",
  val fontOfCount: (number: Int, count: Int) -> String = { number, count -> "Carattere $number di $count" },
  val fixedValue: (value: String) -> String = { "Valore fisso · $it" },
  val sentenceSection: String = "Frase di prova",
  /** Il nome di «•••» del provino. */
  val more: String = "Altro",
) {
  companion object {
    fun english(): FluidGraphicsFontStrings = FluidGraphicsFontStrings(
      unnamed = "Font",
      regular = "Regular",
      glyphs = "Glyphs",
      glyphsUnknown = "Not stated",
      variable = "Variable",
      yes = "Yes",
      no = "No",
      axes = "Axes",
      family = "Family",
      style = "Style",
      author = "Designer",
      notStated = "Not stated",
      sectionNames = "Names",
      version = "Version",
      versionNotStated = "Not stated",
      fullName = "Full name",
      postScriptName = "PostScript name",
      manufacturer = "Manufacturer",
      license = "License",
      licenseNotStated = "Not stated",
      copyright = "Copyright",
      reference = "Reference",
      unitsPerEm = "Units per em",
      sectionFont = "Font",
      weight = "OpenType weight",
      tables = { "Tables ($it)" },
      sectionStructure = "Structure",
      scripts = "Scripts",
      noScripts = "None detected",
      sectionCoverage = "Coverage",
      languages = "Languages · basic alphabet",
      noLanguages = "None of those checked",
      collectionFont = { "Font $it" },
      sectionCollection = "Collection",
      latin = "Latin",
      greek = "Greek",
      cyrillic = "Cyrillic",
      hebrew = "Hebrew",
      arabic = "Arabic",
      devanagari = "Devanagari",
      kana = "Kana",
      han = "Han",
      hangul = "Hangul",
      englishLanguage = "English",
      italianLanguage = "Italian",
      frenchLanguage = "French",
      spanishLanguage = "Spanish",
      germanLanguage = "German",
      portugueseLanguage = "Portuguese",
      polishLanguage = "Polish",
      greekLanguage = "Greek",
      russianLanguage = "Russian",
      ukrainianLanguage = "Ukrainian",
      uppercase = "Uppercase",
      lowercase = "Lowercase",
      digits = "Digits",
      symbols = "Symbols",
      latinSentence = "The quick brown fox jumps over the lazy dog",
      sampleAction = "Sample Text…",
      defaultSample = "Default Text",
      size = "Size",
      threeSizes = "Three sizes",
      variableAxes = "Variable axes",
      glyphsSection = "Glyphs",
      sampleTitle = "Sample text",
      sampleMessage = "It appears in the sample sentence instead of the default one.",
      cancel = "Cancel",
      use = "Use",
      sampleField = "Text",
      fontOfCount = { number, count -> "Font $number of $count" },
      fixedValue = { "Fixed value · $it" },
      sentenceSection = "Sample sentence",
      more = "More",
    )
  }
}

/** F8.52 · Le frasi degli errori della famiglia «graphics» ([FluidGraphicsStrings.errors]). */
@Immutable
data class FluidGraphicsErrorStrings(
  val heifNeedsAndroid: String = "Per HEIC e HEIF serve Android 9 o successivo",
  val avifNeedsAndroid: String = "Per AVIF serve Android 12 o successivo",
  val woff2Unsupported: String = "La compressione dei caratteri WOFF2 non è supportata",
  val photoshopMemory: String = "Memoria insufficiente per la pagina Photoshop",
  val noRawPreview: String = "Il file RAW non contiene un'anteprima JPEG leggibile",
  val fontUnreadable: String = "Il carattere non è leggibile da Android",
  val svgDeclarations: String = "Il documento SVG contiene dichiarazioni XML non supportate",
  val badFontCollection: String = "La collezione di caratteri non ha un indice valido",
  val unsupportedFontFormat: String = "Formato del carattere non supportato",
  val badFontTables: String = "Indice delle tabelle del carattere non valido",
  val badVariableAxes: String = "Assi variabili non validi",
  val badVariableAxis: String = "Asse variabile non valido",
  val badWoffHeader: String = "Intestazione WOFF non valida",
  val woffTooLarge: String = "Il carattere WOFF supera il limite dopo la decompressione",
  val badWoffDirectory: String = "Indice WOFF non valido",
  val badWoffTable: String = "Tabella WOFF non valida",
  val missingWoffTables: String = "Il carattere WOFF non ha le tabelle richieste",
  val incompleteData: String = "Dati grafici incompleti",
  val incompleteCompressedData: String = "Dati compressi incompleti",
  val inflatedTooLarge: String = "I dati gonfiati superano la misura dichiarata",
  val badPackBits: String = "Dati PackBits non validi",
  val interruptedPackBits: String = "Riga PackBits interrotta",
  val incompletePackBits: String = "Riga PackBits incompleta",
  val badDimensions: String = "Dimensioni non valide",
  val tooManyPixels: (megapixels: Long) -> String = { "L'immagine supera il limite di $it megapixel" },
  val badPhotoshopHeight: String = "Altezza Photoshop non valida",
  val badPhotoshopWidth: String = "Larghezza Photoshop non valida",
  val badPhotoshopHeader: String = "Intestazione Photoshop non valida",
  val noPhotoshopComposite: String = "Il file Photoshop non contiene l'immagine composita",
  val unsupportedPhotoshopMode: String = "Modo colore Photoshop non supportato",
  val unsupportedPhotoshopComposite: String = "Immagine composita Photoshop non supportata",
  val badTiffHeader: String = "Intestazione TIFF non valida",
  val tiffTableTooLarge: String = "Tabella TIFF troppo grande",
  val tiffDimensionTooLarge: String = "Dimensione TIFF troppo grande",
  val circularTiff: String = "Indice TIFF circolare",
  val tooManyTiffPages: String = "Il TIFF supera 512 pagine",
  val emptyTiff: String = "Il TIFF non contiene pagine",
  val tiffMemory: String = "Memoria insufficiente per la pagina TIFF",
  val unsupportedTiff: String = "Variante TIFF non supportata",
  val incompleteTiffPalette: String = "Tavolozza TIFF incompleta",
  val incompleteTiffStrips: String = "Indice delle strisce o dei tasselli TIFF incompleto",
  val incompleteTiffStrip: String = "Striscia TIFF incompleta",
  val badLzwCode: String = "Codice LZW non valido",
  val lzwStripTooLong: String = "Striscia LZW più lunga della misura dichiarata",
  val incompleteLzwStrip: String = "Striscia LZW incompleta",
) {
  companion object {
    fun english(): FluidGraphicsErrorStrings = FluidGraphicsErrorStrings(
      heifNeedsAndroid = "HEIC and HEIF need Android 9 or later",
      avifNeedsAndroid = "AVIF needs Android 12 or later",
      woff2Unsupported = "WOFF2 font compression isn’t supported",
      photoshopMemory = "Not enough memory for the Photoshop page",
      noRawPreview = "The RAW file has no readable JPEG preview",
      fontUnreadable = "Android can’t read this font",
      svgDeclarations = "The SVG document has unsupported XML declarations",
      badFontCollection = "The font collection has no valid index",
      unsupportedFontFormat = "Unsupported font format",
      badFontTables = "Invalid font table directory",
      badVariableAxes = "Invalid variable axes",
      badVariableAxis = "Invalid variable axis",
      badWoffHeader = "Invalid WOFF header",
      woffTooLarge = "The WOFF font is over the limit after decompression",
      badWoffDirectory = "Invalid WOFF directory",
      badWoffTable = "Invalid WOFF table",
      missingWoffTables = "The WOFF font is missing required tables",
      incompleteData = "Incomplete image data",
      incompleteCompressedData = "Incomplete compressed data",
      inflatedTooLarge = "The inflated data is larger than declared",
      badPackBits = "Invalid PackBits data",
      interruptedPackBits = "Interrupted PackBits row",
      incompletePackBits = "Incomplete PackBits row",
      badDimensions = "Invalid dimensions",
      tooManyPixels = { "The image is over the limit of $it megapixels" },
      badPhotoshopHeight = "Invalid Photoshop height",
      badPhotoshopWidth = "Invalid Photoshop width",
      badPhotoshopHeader = "Invalid Photoshop header",
      noPhotoshopComposite = "The Photoshop file has no composite image",
      unsupportedPhotoshopMode = "Unsupported Photoshop color mode",
      unsupportedPhotoshopComposite = "Unsupported Photoshop composite image",
      badTiffHeader = "Invalid TIFF header",
      tiffTableTooLarge = "TIFF table too large",
      tiffDimensionTooLarge = "TIFF dimension too large",
      circularTiff = "Circular TIFF directory",
      tooManyTiffPages = "The TIFF has more than 512 pages",
      emptyTiff = "The TIFF has no pages",
      tiffMemory = "Not enough memory for the TIFF page",
      unsupportedTiff = "Unsupported TIFF variant",
      incompleteTiffPalette = "Incomplete TIFF palette",
      incompleteTiffStrips = "Incomplete TIFF strip or tile index",
      incompleteTiffStrip = "Incomplete TIFF strip",
      badLzwCode = "Invalid LZW code",
      lzwStripTooLong = "LZW strip longer than declared",
      incompleteLzwStrip = "Incomplete LZW strip",
    )
  }
}
