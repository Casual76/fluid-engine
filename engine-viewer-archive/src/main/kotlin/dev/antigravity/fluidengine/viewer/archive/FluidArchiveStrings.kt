package dev.antigravity.fluidengine.viewer.archive

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * Le parole del visore degli archivi (R4, `review/R4/w5/opus.md` D6), in italiano di serie. Come le altre
 * `Fluid*Strings`: un'app tradotta le passa a [FluidArchiveFamily]:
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
)

/** Il perché di un problema, sullo schermo. */
internal fun FluidArchiveStrings.problem(problem: ArchiveProblem): String = when (problem) {
  ArchiveProblem.Broken -> broken
  ArchiveProblem.Limit -> limit
  ArchiveProblem.Locked -> locked
  ArchiveProblem.WrongPassword -> wrongPassword
  ArchiveProblem.Changed -> changed
  ArchiveProblem.Unsafe -> unsafe
  ArchiveProblem.Unreadable -> unreadable
  ArchiveProblem.NoApp -> noApp
  ArchiveProblem.RarProtected -> rarProtected
  ArchiveProblem.Conflict -> conflict
}

/** Il nome di un formato quando la lettura non ne dà uno più preciso. */
internal fun FluidArchiveStrings.formatName(format: ArchiveFormat): String = when (format) {
  ArchiveFormat.Zip -> "ZIP"
  ArchiveFormat.SevenZip -> "7z"
  ArchiveFormat.Rar -> "RAR"
  ArchiveFormat.Tar -> "TAR"
  ArchiveFormat.Compressed -> compressedFile
}
