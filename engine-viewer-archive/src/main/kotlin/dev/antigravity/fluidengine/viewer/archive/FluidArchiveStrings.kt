package dev.antigravity.fluidengine.viewer.archive

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import java.util.Locale

/**
 * Le parole del visore degli archivi (R4, `review/R4/w5/opus.md` D6). Di serie (F8.53) seguono la lingua del telefono:
 * `FluidArchiveStrings()` è l'italiano, [english] l'inglese, [of] quelle di una lingua. Un'app con parole sue le passa a
 * [FluidArchiveFamily], e vincono:
 *
 * ```kotlin
 * FluidViewerRegistry.install(FluidArchiveFamily(strings = FluidArchiveStrings(emptyFolder = "Empty folder")))
 * ```
 *
 * Le sigle dei formati, delle compressioni e delle codifiche (ZIP, 7z, RAR, gzip, CP437…) non si traducono.
 */
@Immutable
data class FluidArchiveStrings(
  // I tipi, sotto il nome dell'archivio.
  val zip: String = "Archivio ZIP",
  val sevenZip: String = "Archivio 7z",
  val rar: String = "Archivio RAR",
  val tar: String = "Archivio TAR",
  val compressedArchive: String = "Archivio compresso",
  // La pagina.
  /** Quanti elementi ha l'archivio; [formatted] è il numero scritto nella lingua del telefono. */
  val items: (count: Int, formatted: String) -> String = { count, formatted ->
    if (count == 1) "$formatted elemento" else "$formatted elementi"
  },
  /** Quanti elementi ha una cartella, in breve, nella sua tessera. */
  val folderItems: (formatted: String) -> String = { "$it el." },
  /** Il primo passo del percorso, la radice dell'archivio. */
  val root: String = "Archivio",
  val emptyFolder: String = "Cartella vuota",
  val emptyFilter: String = "Nessuna voce con questo filtro",
  val protectedArchive: String = "Archivio protetto",
  val protectedArchiveDetail: String = "Puoi provare ad aprirlo con un’altra app.",
  val limitDetail: String = "Limite di 128 MiB per voce, 512 MiB in totale e rapporto 200:1 sopra 1 MiB.",
  val partialDetail: String = "Sono visibili le voci lette prima dell’errore.",
  val ignoredPaths: String = "Percorsi ignorati",
  val ignoredPathsDetail: (count: Int) -> String = {
    if (it == 1) "1 voce con nome o percorso non valido." else "$it voci con nomi o percorsi non validi."
  },
  val openWith: String = "Apri con…",
  val share: String = "Condividi",
  val enterPassword: String = "Inserisci password",
  val reading: String = "Lettura in corso",
  /** L'estrazione: [done] file di [total], [size] scritti. */
  val extracting: (done: Int, total: Int, size: String) -> String = { done, total, size -> "$done di $total file · $size" },
  val passwordTitle: String = "Password dell’archivio",
  val password: String = "Password",
  val cancel: String = "Annulla",
  val open: String = "Apri",
  // «•••».
  val more: String = "Altro",
  val extractAll: String = "Estrai tutto",
  val sortTitle: String = "Ordina per",
  val byName: String = "nome",
  val bySize: String = "dimensione",
  val byDate: String = "data",
  val filterTitle: String = "Mostra",
  val showAll: String = "tutto",
  val showFolders: String = "cartelle",
  val showFiles: String = "file",
  val showEncrypted: String = "voci cifrate",
  val encodingTitle: String = "Codifica dei nomi",
  // Gli errori.
  val broken: String = "Archivio danneggiato o incompleto",
  val limit: String = "Superato il limite di estrazione",
  val locked: String = "Archivio protetto",
  val wrongPassword: String = "Password sbagliata",
  val changed: String = "L’archivio è cambiato. Riaprilo per continuare.",
  val unsafe: String = "Questa voce non può essere estratta in sicurezza",
  val unreadable: String = "Non è stato possibile leggere il file",
  /** F8.30 · «Apri con…» senza un'altra app che apra il file (questa app non si riapre mai). */
  val noApp: String = "Nessun'altra app apre questo file",
  /** F8.33 · Un RAR protetto da password: il decodificatore non è verificato per la sua cifratura, e non si estrae niente. */
  val rarProtected: String = "Questo archivio RAR protetto non si apre qui",
  /** F8.33 · Nella destinazione c’è già un elemento con quel nome. */
  val conflict: String = "C’è già un elemento con questo nome",
  /** F8.33 · La pagina ricreata (il processo ucciso, la rotazione) trova un altro file al posto di quello lasciato. */
  val changedSinceLeft: String = "L’archivio è cambiato da quando l’hai lasciato: la selezione è stata tolta.",
  // F8.33 · La selezione delle voci da estrarre.
  val select: String = "Seleziona",
  val done: String = "Fine",
  val selectAll: String = "Seleziona tutto",
  val deselectAll: String = "Deseleziona tutto",
  /** Il titolo della pagina in selezione: quante voci sono scelte. */
  val selected: (count: Int) -> String = { if (it == 1) "1 voce selezionata" else "$it voci selezionate" },
  /** Il tasto che estrae le voci scelte. */
  val extractSelected: (count: Int) -> String = { if (it == 1) "Estrai 1 voce" else "Estrai $it voci" },
  /** Le voci con lo stesso nome (anche solo per maiuscole) restano fuori dall’estrazione: nessuna cancellerebbe l’altra. */
  val duplicatesDetail: (count: Int) -> String = { if (it == 1) "1 voce ha lo stesso nome di un’altra e non si estrae." else "$it voci hanno lo stesso nome di altre e non si estraggono." },
  // La riga di un file.
  val link: String = "Collegamento",
  val special: String = "Voce speciale",
  val protectedEntry: String = "Protetto da password",
  val textFile: String = "File di testo",
  val jpegImage: String = "Immagine JPEG",
  val image: String = "Immagine",
  val audio: String = "Audio",
  val video: String = "Video",
  val archive: String = "Archivio",
  val file: String = "File",
  /** Le pagine di un PDF dentro l'archivio. Di serie in italiano sui telefoni in italiano, se no in inglese. */
  val pages: (count: Int, formatted: String, locale: Locale) -> String = { count, formatted, locale ->
    if (locale.language == "it") {
      if (count == 1) "$formatted pagina" else "$formatted pagine"
    } else {
      if (count == 1) "$formatted page" else "$formatted pages"
    }
  },
  // Il pannello «Informazioni».
  val entries: String = "Voci",
  val entriesFact: (count: String) -> String = { if (it == "1") "1 voce" else "$it voci" },
  val compression: String = "Compressione",
  val integrity: String = "Integrità",
  val readableIndex: String = "Indice leggibile",
  val toVerify: String = "Da verificare",
  val contentSection: String = "Contenuto",
  val folders: String = "Cartelle",
  val files: String = "File",
  val expandedSize: String = "Dimensione estratta",
  val unknownSize: String = "Ignorata",
  val largestFile: String = "File più grande",
  val securitySection: String = "Sicurezza",
  val encryption: String = "Cifratura",
  val noEncryption: String = "Nessuna rilevata",
  val passwordEntered: String = "Password inserita",
  val encryptedEntries: String = "Voci cifrate",
  val encryptedHeaders: String = "Intestazioni e contenuto protetti",
  val protectedRar: String = "RAR protetto",
  val links: String = "Collegamenti",
  val archiveSection: String = "Archivio",
  val format: String = "Formato",
  val compressedSize: String = "Dimensione compressa",
  val namesWithoutUnicode: String = "Nomi senza Unicode",
  val readingSection: String = "Lettura",
  val decoder: String = "Decoder",
  val encryptedSevenZip: String = "7z cifrati",
  // Ciò che la lettura scrive nell'indice.
  val compressionPerEntry: String = "Per voce",
  val compressionInFormat: String = "Interna al formato",
  val compressionNone: String = "Nessuna",
  val compressedFile: String = "File compresso",
  /** Il nome del file dentro un compresso che non ne porta uno. */
  val unnamedContent: String = "contenuto",
  /** F8.49 (E-34) · Il tasto «Trova» in basso nella pagina dell'archivio (prima la parola non si poteva cambiare). */
  val find: String = "Trova",
  /** R39.2 · E-224 · Il metodo di compressione di un 7z protetto non si apre con questo lettore. */
  val unsupported: String = "Questo archivio usa un tipo di compressione che qui non si apre ancora.",
  /** R39.2 · E-225 · La password ha aperto un altro blocco, ma questo potrebbe averne una sua. */
  val brokenOrDifferentPassword: String = "Questo file è rovinato, oppure ha una password diversa.",
) {
  // R39.2 · E-224 · Le due firme della R39.1, anche coi valori di serie, per i binari già compilati.
  @Deprecated("Usa il costruttore con unsupported e brokenOrDifferentPassword", level = DeprecationLevel.HIDDEN)
  constructor(
    zip: String = "Archivio ZIP",
    sevenZip: String = "Archivio 7z",
    rar: String = "Archivio RAR",
    tar: String = "Archivio TAR",
    compressedArchive: String = "Archivio compresso",
    items: (count: Int, formatted: String) -> String = { count, formatted ->
      if (count == 1) "$formatted elemento" else "$formatted elementi"
    },
    folderItems: (formatted: String) -> String = { "$it el." },
    root: String = "Archivio",
    emptyFolder: String = "Cartella vuota",
    emptyFilter: String = "Nessuna voce con questo filtro",
    protectedArchive: String = "Archivio protetto",
    protectedArchiveDetail: String = "Puoi provare ad aprirlo con un’altra app.",
    limitDetail: String = "Limite di 128 MiB per voce, 512 MiB in totale e rapporto 200:1 sopra 1 MiB.",
    partialDetail: String = "Sono visibili le voci lette prima dell’errore.",
    ignoredPaths: String = "Percorsi ignorati",
    ignoredPathsDetail: (count: Int) -> String = {
      if (it == 1) "1 voce con nome o percorso non valido." else "$it voci con nomi o percorsi non validi."
    },
    openWith: String = "Apri con…",
    share: String = "Condividi",
    enterPassword: String = "Inserisci password",
    reading: String = "Lettura in corso",
    extracting: (done: Int, total: Int, size: String) -> String = { done, total, size -> "$done di $total file · $size" },
    passwordTitle: String = "Password dell’archivio",
    password: String = "Password",
    cancel: String = "Annulla",
    open: String = "Apri",
    more: String = "Altro",
    extractAll: String = "Estrai tutto",
    sortTitle: String = "Ordina per",
    byName: String = "nome",
    bySize: String = "dimensione",
    byDate: String = "data",
    filterTitle: String = "Mostra",
    showAll: String = "tutto",
    showFolders: String = "cartelle",
    showFiles: String = "file",
    showEncrypted: String = "voci cifrate",
    encodingTitle: String = "Codifica dei nomi",
    broken: String = "Archivio danneggiato o incompleto",
    limit: String = "Superato il limite di estrazione",
    locked: String = "Archivio protetto",
    wrongPassword: String = "Password sbagliata",
    changed: String = "L’archivio è cambiato. Riaprilo per continuare.",
    unsafe: String = "Questa voce non può essere estratta in sicurezza",
    unreadable: String = "Non è stato possibile leggere il file",
    noApp: String = "Nessun'altra app apre questo file",
    rarProtected: String = "Questo archivio RAR protetto non si apre qui",
    conflict: String = "C’è già un elemento con questo nome",
    changedSinceLeft: String = "L’archivio è cambiato da quando l’hai lasciato: la selezione è stata tolta.",
    select: String = "Seleziona",
    done: String = "Fine",
    selectAll: String = "Seleziona tutto",
    deselectAll: String = "Deseleziona tutto",
    selected: (count: Int) -> String = { if (it == 1) "1 voce selezionata" else "$it voci selezionate" },
    extractSelected: (count: Int) -> String = { if (it == 1) "Estrai 1 voce" else "Estrai $it voci" },
    duplicatesDetail: (count: Int) -> String = { if (it == 1) "1 voce ha lo stesso nome di un’altra e non si estrae." else "$it voci hanno lo stesso nome di altre e non si estraggono." },
    link: String = "Collegamento",
    special: String = "Voce speciale",
    protectedEntry: String = "Protetto da password",
    textFile: String = "File di testo",
    jpegImage: String = "Immagine JPEG",
    image: String = "Immagine",
    audio: String = "Audio",
    video: String = "Video",
    archive: String = "Archivio",
    file: String = "File",
    pages: (count: Int, formatted: String, locale: Locale) -> String = { count, formatted, locale ->
      if (locale.language == "it") {
        if (count == 1) "$formatted pagina" else "$formatted pagine"
      } else {
        if (count == 1) "$formatted page" else "$formatted pages"
      }
    },
    entries: String = "Voci",
    entriesFact: (count: String) -> String = { if (it == "1") "1 voce" else "$it voci" },
    compression: String = "Compressione",
    integrity: String = "Integrità",
    readableIndex: String = "Indice leggibile",
    toVerify: String = "Da verificare",
    contentSection: String = "Contenuto",
    folders: String = "Cartelle",
    files: String = "File",
    expandedSize: String = "Dimensione estratta",
    unknownSize: String = "Ignorata",
    largestFile: String = "File più grande",
    securitySection: String = "Sicurezza",
    encryption: String = "Cifratura",
    noEncryption: String = "Nessuna rilevata",
    passwordEntered: String = "Password inserita",
    encryptedEntries: String = "Voci cifrate",
    encryptedHeaders: String = "Intestazioni e contenuto protetti",
    protectedRar: String = "RAR protetto",
    links: String = "Collegamenti",
    archiveSection: String = "Archivio",
    format: String = "Formato",
    compressedSize: String = "Dimensione compressa",
    namesWithoutUnicode: String = "Nomi senza Unicode",
    readingSection: String = "Lettura",
    decoder: String = "Decoder",
    encryptedSevenZip: String = "7z cifrati",
    compressionPerEntry: String = "Per voce",
    compressionInFormat: String = "Interna al formato",
    compressionNone: String = "Nessuna",
    compressedFile: String = "File compresso",
    unnamedContent: String = "contenuto",
    find: String = "Trova",
  ) : this(
    zip, sevenZip, rar, tar, compressedArchive, items, folderItems, root, emptyFolder, emptyFilter,
    protectedArchive, protectedArchiveDetail, limitDetail, partialDetail, ignoredPaths, ignoredPathsDetail,
    openWith, share, enterPassword, reading, extracting, passwordTitle, password, cancel, open, more, extractAll,
    sortTitle, byName, bySize, byDate, filterTitle, showAll, showFolders, showFiles, showEncrypted,
    encodingTitle, broken, limit, locked, wrongPassword, changed, unsafe, unreadable, noApp, rarProtected,
    conflict, changedSinceLeft, select, done, selectAll, deselectAll, selected, extractSelected,
    duplicatesDetail, link, special, protectedEntry, textFile, jpegImage, image, audio, video, archive, file,
    pages, entries, entriesFact, compression, integrity, readableIndex, toVerify, contentSection, folders, files,
    expandedSize, unknownSize, largestFile, securitySection, encryption, noEncryption, passwordEntered,
    encryptedEntries, encryptedHeaders, protectedRar, links, archiveSection, format, compressedSize,
    namesWithoutUnicode, readingSection, decoder, encryptedSevenZip, compressionPerEntry, compressionInFormat,
    compressionNone, compressedFile, unnamedContent, find,
    unsupported = "Questo archivio usa un tipo di compressione che qui non si apre ancora.",
    brokenOrDifferentPassword = "Questo file è rovinato, oppure ha una password diversa.",
  )

  @Deprecated("Usa copy con unsupported e brokenOrDifferentPassword", level = DeprecationLevel.HIDDEN)
  fun copy(
    zip: String = this.zip,
    sevenZip: String = this.sevenZip,
    rar: String = this.rar,
    tar: String = this.tar,
    compressedArchive: String = this.compressedArchive,
    items: (count: Int, formatted: String) -> String = this.items,
    folderItems: (formatted: String) -> String = this.folderItems,
    root: String = this.root,
    emptyFolder: String = this.emptyFolder,
    emptyFilter: String = this.emptyFilter,
    protectedArchive: String = this.protectedArchive,
    protectedArchiveDetail: String = this.protectedArchiveDetail,
    limitDetail: String = this.limitDetail,
    partialDetail: String = this.partialDetail,
    ignoredPaths: String = this.ignoredPaths,
    ignoredPathsDetail: (count: Int) -> String = this.ignoredPathsDetail,
    openWith: String = this.openWith,
    share: String = this.share,
    enterPassword: String = this.enterPassword,
    reading: String = this.reading,
    extracting: (done: Int, total: Int, size: String) -> String = this.extracting,
    passwordTitle: String = this.passwordTitle,
    password: String = this.password,
    cancel: String = this.cancel,
    open: String = this.open,
    more: String = this.more,
    extractAll: String = this.extractAll,
    sortTitle: String = this.sortTitle,
    byName: String = this.byName,
    bySize: String = this.bySize,
    byDate: String = this.byDate,
    filterTitle: String = this.filterTitle,
    showAll: String = this.showAll,
    showFolders: String = this.showFolders,
    showFiles: String = this.showFiles,
    showEncrypted: String = this.showEncrypted,
    encodingTitle: String = this.encodingTitle,
    broken: String = this.broken,
    limit: String = this.limit,
    locked: String = this.locked,
    wrongPassword: String = this.wrongPassword,
    changed: String = this.changed,
    unsafe: String = this.unsafe,
    unreadable: String = this.unreadable,
    noApp: String = this.noApp,
    rarProtected: String = this.rarProtected,
    conflict: String = this.conflict,
    changedSinceLeft: String = this.changedSinceLeft,
    select: String = this.select,
    done: String = this.done,
    selectAll: String = this.selectAll,
    deselectAll: String = this.deselectAll,
    selected: (count: Int) -> String = this.selected,
    extractSelected: (count: Int) -> String = this.extractSelected,
    duplicatesDetail: (count: Int) -> String = this.duplicatesDetail,
    link: String = this.link,
    special: String = this.special,
    protectedEntry: String = this.protectedEntry,
    textFile: String = this.textFile,
    jpegImage: String = this.jpegImage,
    image: String = this.image,
    audio: String = this.audio,
    video: String = this.video,
    archive: String = this.archive,
    file: String = this.file,
    pages: (count: Int, formatted: String, locale: Locale) -> String = this.pages,
    entries: String = this.entries,
    entriesFact: (count: String) -> String = this.entriesFact,
    compression: String = this.compression,
    integrity: String = this.integrity,
    readableIndex: String = this.readableIndex,
    toVerify: String = this.toVerify,
    contentSection: String = this.contentSection,
    folders: String = this.folders,
    files: String = this.files,
    expandedSize: String = this.expandedSize,
    unknownSize: String = this.unknownSize,
    largestFile: String = this.largestFile,
    securitySection: String = this.securitySection,
    encryption: String = this.encryption,
    noEncryption: String = this.noEncryption,
    passwordEntered: String = this.passwordEntered,
    encryptedEntries: String = this.encryptedEntries,
    encryptedHeaders: String = this.encryptedHeaders,
    protectedRar: String = this.protectedRar,
    links: String = this.links,
    archiveSection: String = this.archiveSection,
    format: String = this.format,
    compressedSize: String = this.compressedSize,
    namesWithoutUnicode: String = this.namesWithoutUnicode,
    readingSection: String = this.readingSection,
    decoder: String = this.decoder,
    encryptedSevenZip: String = this.encryptedSevenZip,
    compressionPerEntry: String = this.compressionPerEntry,
    compressionInFormat: String = this.compressionInFormat,
    compressionNone: String = this.compressionNone,
    compressedFile: String = this.compressedFile,
    unnamedContent: String = this.unnamedContent,
    find: String = this.find,
  ): FluidArchiveStrings = FluidArchiveStrings(
    zip, sevenZip, rar, tar, compressedArchive, items, folderItems, root, emptyFolder, emptyFilter,
    protectedArchive, protectedArchiveDetail, limitDetail, partialDetail, ignoredPaths, ignoredPathsDetail,
    openWith, share, enterPassword, reading, extracting, passwordTitle, password, cancel, open, more, extractAll,
    sortTitle, byName, bySize, byDate, filterTitle, showAll, showFolders, showFiles, showEncrypted,
    encodingTitle, broken, limit, locked, wrongPassword, changed, unsafe, unreadable, noApp, rarProtected,
    conflict, changedSinceLeft, select, done, selectAll, deselectAll, selected, extractSelected,
    duplicatesDetail, link, special, protectedEntry, textFile, jpegImage, image, audio, video, archive, file,
    pages, entries, entriesFact, compression, integrity, readableIndex, toVerify, contentSection, folders, files,
    expandedSize, unknownSize, largestFile, securitySection, encryption, noEncryption, passwordEntered,
    encryptedEntries, encryptedHeaders, protectedRar, links, archiveSection, format, compressedSize,
    namesWithoutUnicode, readingSection, decoder, encryptedSevenZip, compressionPerEntry, compressionInFormat,
    compressionNone, compressedFile, unnamedContent, find, unsupported, brokenOrDifferentPassword,
  )

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidArchiveStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidArchiveStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidArchiveStrings = ByLanguage.of(language)

    /**
     * F8.49 (E-34) · Le stesse parole in inglese. Dalla F8.53 non serve più darle alla famiglia all'avvio
     * (`FluidViewerRegistry.install(FluidArchiveFamily(strings = FluidArchiveStrings.english()))`): senza parole sue la
     * famiglia usa quelle della lingua. La riga resta valida.
     */
    fun english(): FluidArchiveStrings = FluidArchiveStrings(
      zip = "ZIP archive", sevenZip = "7z archive", rar = "RAR archive", tar = "TAR archive",
      compressedArchive = "Compressed archive",
      items = { count, formatted -> if (count == 1) "$formatted item" else "$formatted items" },
      folderItems = { if (it == "1") "1 item" else "$it items" },
      root = "Archive",
      emptyFolder = "Empty folder",
      emptyFilter = "No items match this filter",
      protectedArchive = "Protected archive",
      protectedArchiveDetail = "You can try opening it with another app.",
      limitDetail = "Limit of 128 MiB per entry, 512 MiB in total and a 200:1 ratio above 1 MiB.",
      partialDetail = "The entries read before the error are shown.",
      ignoredPaths = "Skipped paths",
      ignoredPathsDetail = {
        if (it == 1) "1 entry with an invalid name or path." else "$it entries with invalid names or paths."
      },
      openWith = "Open with…",
      share = "Share",
      enterPassword = "Enter password",
      reading = "Reading",
      extracting = { done, total, size -> "$done of $total ${if (total == 1) "file" else "files"} · $size" },
      passwordTitle = "Archive password",
      password = "Password",
      cancel = "Cancel",
      open = "Open",
      more = "More",
      extractAll = "Extract all",
      sortTitle = "Sort by",
      byName = "name",
      bySize = "size",
      byDate = "date",
      filterTitle = "Show",
      showAll = "all",
      showFolders = "folders",
      showFiles = "files",
      showEncrypted = "encrypted entries",
      encodingTitle = "Name encoding",
      broken = "The archive is damaged or incomplete",
      limit = "Extraction limit exceeded",
      locked = "Protected archive",
      wrongPassword = "Wrong password",
      changed = "The archive has changed. Open it again to continue.",
      unsafe = "This entry can’t be extracted safely",
      unreadable = "The file couldn’t be read",
      noApp = "No other app opens this file",
      rarProtected = "This protected RAR archive can’t be opened here",
      conflict = "An item with this name already exists",
      changedSinceLeft = "The archive has changed since you left it: the selection was cleared.",
      select = "Select",
      done = "Done",
      selectAll = "Select all",
      deselectAll = "Deselect all",
      selected = { if (it == 1) "1 entry selected" else "$it entries selected" },
      extractSelected = { if (it == 1) "Extract 1 entry" else "Extract $it entries" },
      duplicatesDetail = {
        if (it == 1) "1 entry has the same name as another and isn’t extracted."
        else "$it entries have the same names as others and aren’t extracted."
      },
      link = "Link",
      special = "Special entry",
      protectedEntry = "Password protected",
      textFile = "Text file",
      jpegImage = "JPEG image",
      image = "Image",
      audio = "Audio",
      video = "Video",
      archive = "Archive",
      file = "File",
      pages = { count, formatted, _ -> if (count == 1) "$formatted page" else "$formatted pages" },
      entries = "Entries",
      entriesFact = { if (it == "1") "1 entry" else "$it entries" },
      compression = "Compression",
      integrity = "Integrity",
      readableIndex = "Readable index",
      toVerify = "Not verified",
      contentSection = "Contents",
      folders = "Folders",
      files = "Files",
      expandedSize = "Extracted size",
      unknownSize = "Unknown",
      largestFile = "Largest file",
      securitySection = "Security",
      encryption = "Encryption",
      noEncryption = "None detected",
      passwordEntered = "Password entered",
      encryptedEntries = "Encrypted entries",
      encryptedHeaders = "Headers and contents protected",
      protectedRar = "Protected RAR",
      links = "Links",
      archiveSection = "Archive",
      format = "Format",
      compressedSize = "Compressed size",
      namesWithoutUnicode = "Non-Unicode names",
      readingSection = "Reading",
      decoder = "Decoder",
      encryptedSevenZip = "Encrypted 7z",
      compressionPerEntry = "Per entry",
      compressionInFormat = "Built into the format",
      compressionNone = "None",
      compressedFile = "Compressed file",
      unnamedContent = "contents",
      find = "Find",
      unsupported = "This archive uses a compression method that can’t be opened here yet.",
      brokenOrDifferentPassword = "This file is damaged or has a different password.",
    )
  }
}

/** Il perché di un problema, sullo schermo. */
internal fun FluidArchiveStrings.problem(problem: ArchiveProblem, uncertainOrdinal: Int? = null): String = when (problem) {
  ArchiveProblem.Broken -> if (uncertainOrdinal == null) broken else brokenOrDifferentPassword
  ArchiveProblem.Limit -> limit
  ArchiveProblem.Locked -> locked
  ArchiveProblem.WrongPassword -> wrongPassword
  ArchiveProblem.Changed -> changed
  ArchiveProblem.Unsafe -> unsafe
  ArchiveProblem.Unreadable -> unreadable
  ArchiveProblem.NoApp -> noApp
  ArchiveProblem.RarProtected -> rarProtected
  ArchiveProblem.Conflict -> conflict
  ArchiveProblem.Unsupported -> unsupported
}

/** Il nome di un formato quando la lettura non ne dà uno più preciso. */
internal fun FluidArchiveStrings.formatName(format: ArchiveFormat): String = when (format) {
  ArchiveFormat.Zip -> "ZIP"
  ArchiveFormat.SevenZip -> "7z"
  ArchiveFormat.Rar -> "RAR"
  ArchiveFormat.Tar -> "TAR"
  ArchiveFormat.Compressed -> compressedFile
}
