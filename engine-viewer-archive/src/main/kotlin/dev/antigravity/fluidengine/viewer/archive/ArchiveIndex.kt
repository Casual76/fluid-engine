package dev.antigravity.fluidengine.viewer.archive

import java.io.IOException
import java.text.Normalizer
import java.util.Locale

internal const val ArchiveEntryLimit = 128L * 1024 * 1024
internal const val ArchiveTotalLimit = 512L * 1024 * 1024
internal const val ArchiveMaxEntries = 10_000
private const val ExpansionRatio = 200L
private const val SmallArchiveAllowance = 1024L * 1024

/**
 * F8.33 · I limiti di sicurezza della lettura e dell'estrazione: contro le «zip bomb» (un archivio di pochi KB che si
 * gonfia in gigabyte, o con milioni di voci). Di serie quelli del visore: al più [maxEntryBytes] per voce (128 MiB),
 * [maxTotalBytes] in tutto (512 MiB), [maxEntries] voci (10.000), e un rapporto fra estratto e compresso al più
 * [maxRatio] (200:1) sopra il primo MiB. Si controllano due volte: sui pesi dichiarati, prima di aprire un'uscita, e sui
 * byte veri, mentre si copiano (un archivio può mentire sul peso di una voce).
 *
 * Un'app che estrae file grandi (un video in uno ZIP) alza [maxEntryBytes] e [maxTotalBytes], per esempio fino allo spazio
 * libero della destinazione; il rapporto resta, perché è quello che ferma una bomba. [maxRatio] `Long.MAX_VALUE` vuol dire
 * nessun rapporto.
 *
 * R38 · E-129 (VIS-30/D-40) · Nella pagina del visore ([FluidArchiveFamily]) questi limiti valgono per l'**anteprima**
 * delle voci e per la scrittura dell'engine ([FluidArchiveExtraction.writeTo]). Non fermano più la **richiesta**
 * all'app (`onExtract`/`onExtractAll`): peso, rapporto e numero li decide l'app, col suo motore. Restano i controlli di
 * sicurezza (percorsi, collegamenti, file speciali, nomi doppi) e la password. [FluidArchive] li applica come prima.
 */
data class FluidArchiveLimits(
  val maxEntryBytes: Long = ArchiveEntryLimit,
  val maxTotalBytes: Long = ArchiveTotalLimit,
  val maxEntries: Int = ArchiveMaxEntries,
  val maxRatio: Long = ExpansionRatio,
) {
  init {
    require(maxEntryBytes > 0 && maxTotalBytes > 0 && maxEntries > 0 && maxRatio > 0) {
      "FluidArchiveLimits: i limiti sono positivi"
    }
  }
}

/**
 * R38 · E-129 · Il tetto della **memoria** dell'elenco quando l'estrazione è dell'app: oltre 200.000 voci la pagina (una
 * riga in memoria per voce, l'albero, la scelta) peserebbe centinaia di MB. Oltre il tetto l'elenco si ferma (`Limit`):
 * è letto in parte, e (revisione, bloccante 1) **non si estrae**, né per intero né a voci scelte; resta «Apri con…».
 * Un'app che ha alzato [FluidArchiveLimits.maxEntries] oltre il tetto tiene il suo numero. Accanto c'è il budget dei
 * caratteri dei nomi ([ArchiveListingChars]).
 */
internal const val ArchiveListingCeiling = 200_000

/**
 * R38 · revisione di E-129 (bloccante 2) · Il budget dei **caratteri** dei nomi dell'elenco, cartelle implicite comprese:
 * il tetto delle voci da solo non basta (200.000 nomi da 1.000 caratteri tenevano 222 MiB, e un `.tar.gz` di ~20 MB
 * faceva cadere l'app). 16 milioni di caratteri: l'elenco e il suo albero ne tengono un paio di copie, e la prova
 * `R38E129ListingMemoryTest` resta sotto i 96 MiB (37 MiB con 200.000 nomi corti, 58 con le cartelle profonde). Oltre,
 * l'elenco è letto in parte (`Limit`) e non si estrae. Vale con ogni limite: anche i 10.000 nomi del visore potevano
 * essere da 1.000 caratteri in cartelle tutte diverse.
 */
internal const val ArchiveListingChars = 16_000_000L

/**
 * R38 · revisione (minore 3) · La prova della password prima della richiesta all'app si ferma dopo 32 MiB decompressi
 * della voce scelta: se fin lì nessun errore, la password vale buona (il motore dell'app la verifica comunque). Prima
 * si leggeva tutta la voce cifrata più piccola, anche da 2 GiB, prima di chiamare l'app.
 */
internal const val ArchivePasswordProbeBytes = 32L * 1024 * 1024

/** R38 · revisione (minore 4) · La guardia larga dell'elenco in flusso dell'app: 1.000:1 sul compresso, almeno 64 MiB. */
private const val StreamListingRatio = 1_000L
private const val StreamListingAllowance = 64L * 1024 * 1024

/** L'elenco in flusso (TAR, `.gz`) ha letto abbastanza dati: si smette di leggerli ([ArchiveListingGuard.streamed]). */
internal class ArchiveStreamStop : RuntimeException("Elenco in flusso oltre 1.000:1")

/**
 * I caratteri dei nomi di un elenco: il percorso di **ogni** voce (anche una voce-cartella con un nome già visto: l'elenco
 * tiene una stringa sua per ogni voce) e, una volta sola, quello di ogni cartella **implicita** (che l'albero della pagina
 * tiene in memoria anche se l'archivio non la dichiara). Falso oltre [maxChars].
 */
internal class ArchiveNameBudget(private val maxChars: Long = ArchiveListingChars) {
  private val folders = HashSet<String>()
  private var chars = 0L

  fun add(path: String, folder: Boolean): Boolean {
    // R38 · secondo ricontrollo: prima una voce-cartella ripetuta non pagava (200.000 voci `d` + 999 `x` in un `.tar.gz`
    // da 1,6 MB tenevano 207 MiB). Ora ogni voce paga il suo nome; la cartella si segna solo per non contarla di nuovo
    // come implicita.
    if (folder) folders.add(path)
    var cost = path.length.toLong()
    var parent = path.substringBeforeLast('/', "")
    while (parent.isNotEmpty() && folders.add(parent)) {
      cost += parent.length
      parent = parent.substringBeforeLast('/', "")
    }
    chars += cost
    return chars <= maxChars
  }
}

/**
 * R38 · revisione di E-129 · I limiti dell'elenco in un posto solo, per il lettore nativo (`NativeArchive.scan`) e per lo
 * sblocco dei 7z cifrati (`SevenZipAes.unlock`): il numero delle voci, i caratteri dei nomi ([ArchiveNameBudget]), i
 * pesi dichiarati e letti ([budget]) e, con l'estrazione dell'app (rapporto `Long.MAX_VALUE`), la guardia larga dei dati
 * letti per elencare un flusso ([streamed]).
 */
internal class ArchiveListingGuard(private val limits: FluidArchiveLimits, compressedSize: Long?) {
  val budget = ArchiveBudget(compressedSize, limits)
  private val names = ArchiveNameBudget()
  private val streamLimit: Long? = if (limits.maxRatio != Long.MAX_VALUE) null
  else saturatedTimes((compressedSize ?: 0L).coerceAtLeast(0), StreamListingRatio).coerceAtLeast(StreamListingAllowance)
  private var streamedBytes = 0L

  /** La voce numero [ordinal] dell'archivio ([path] null se nascosta): oltre il numero, i caratteri o i pesi, `Limit`. */
  fun entry(ordinal: Int, path: String?, kind: ArchiveKind, bytes: Long?) {
    if (ordinal >= limits.maxEntries) throw ArchiveProblem.Limit.error()
    if (path != null && !names.add(path, kind == ArchiveKind.Folder)) throw ArchiveProblem.Limit.error()
    if (kind == ArchiveKind.File && bytes != null) budget.checkRead(bytes)
  }

  /** Una voce saltata senza leggerla: il suo peso dichiarato conta nel totale. */
  fun skipped(kind: ArchiveKind, bytes: Long?) {
    if (kind == ArchiveKind.File && bytes != null) budget.addEntry(bytes)
  }

  /** [bytes] letti dai dati per elencare un flusso: oltre la guardia, [ArchiveStreamStop]. */
  fun streamed(bytes: Long) {
    val limit = streamLimit ?: return
    streamedBytes += bytes
    if (streamedBytes > limit) throw ArchiveStreamStop()
  }
}

/** R38 · E-129 · Nessun tetto di peso, rapporto e numero: l'estrazione dell'app. */
internal val ArchiveNoLimits = FluidArchiveLimits(Long.MAX_VALUE, Long.MAX_VALUE, Int.MAX_VALUE, Long.MAX_VALUE)

/**
 * Il conto dei byte di un elenco o di una copia contro [limits]; `null` ([ArchiveNoLimits]) conta senza tetti, e un peso
 * negativo o un totale oltre `Long.MAX_VALUE` restano un errore.
 */
internal class ArchiveBudget(compressedSize: Long?, given: FluidArchiveLimits? = FluidArchiveLimits()) {
  private val limits = given ?: ArchiveNoLimits
  val totalLimit: Long = when {
    compressedSize == null || limits.maxRatio == Long.MAX_VALUE -> limits.maxTotalBytes
    else -> saturatedTimes(compressedSize.coerceAtLeast(0), limits.maxRatio)
      .coerceIn(minOf(SmallArchiveAllowance, limits.maxTotalBytes), limits.maxTotalBytes)
  }
  private var expanded = 0L

  fun addEntry(size: Long) {
    if (size < 0 || size > limits.maxEntryBytes || size > totalLimit - expanded) throw ArchiveProblem.Limit.error()
    expanded += size
  }

  fun checkRead(entryBytes: Long) {
    if (entryBytes < 0 || entryBytes > limits.maxEntryBytes || entryBytes > totalLimit - expanded) {
      throw ArchiveProblem.Limit.error()
    }
  }
}

private fun saturatedTimes(a: Long, b: Long): Long = if (a != 0L && b > Long.MAX_VALUE / a) Long.MAX_VALUE else a * b

/** Un problema dell'archivio. Le parole sullo schermo sono quelle di [FluidArchiveStrings]. */
internal enum class ArchiveProblem {
  Broken,
  Limit,
  Locked,
  WrongPassword,
  Changed,
  Unsafe,
  Unreadable,
  NoApp,
  /** F8.33 · Un RAR protetto: il decodificatore non è verificato per la sua cifratura, quindi non si estrae niente. */
  RarProtected,
  /** F8.33 · Nella destinazione c'è già un elemento con quel nome e la regola dice di non sostituirlo. */
  Conflict,
  /** R39.2 · E-224 · Un metodo di compressione che il lettore dei 7z protetti non sa aprire. */
  Unsupported;

  fun error(cause: Throwable? = null) = ArchiveReadFailure(this, cause)
}

/** Il messaggio dell'eccezione (per l'app che estrae e per i registri) è quello italiano di serie. */
internal class ArchiveReadFailure(
  val problem: ArchiveProblem,
  cause: Throwable? = null,
  /** R39.2 · E-225 · Il CRC è passato in un altro blocco. Questa voce potrebbe avere una password diversa. */
  val uncertainOrdinal: Int? = null,
) : IOException(FluidArchiveStrings().problem(problem, uncertainOrdinal), cause)

internal enum class ArchiveKind { File, Folder, Link, Special }
internal enum class ArchiveEncoding(val label: String, val charsetName: String) {
  Cp437("CP437", "IBM437"), ShiftJis("Shift-JIS", "Shift_JIS"), Utf8("UTF-8", "UTF-8"),
}
internal enum class ArchiveProtection { None, Entries, SevenZipHeaders, Rar }

internal data class ArchiveItem(
  val ordinal: Int,
  val path: String,
  val kind: ArchiveKind,
  val bytes: Long?,
  val modifiedSeconds: Long?,
  val encrypted: Boolean = false,
) {
  val name: String get() = path.substringAfterLast('/')
  val parent: String get() = path.substringBeforeLast('/', "")
}

/** R39.2 · E-224 · Per ogni voce il suo blocco, per ogni blocco i metodi che il lettore sa aprire. */
internal class SevenZipBlocks(
  private val byOrdinal: IntArray,
  private val unsupported: BooleanArray,
) {
  fun block(item: ArchiveItem): Int = byOrdinal.getOrNull(item.ordinal) ?: -1
  fun unsupported(item: ArchiveItem): Boolean = unsupported.getOrNull(block(item)) == true
}

internal data class ArchiveIndex(
  val format: String,
  val compression: String?,
  val compressedSize: Long?,
  val items: List<ArchiveItem>,
  val protection: ArchiveProtection,
  val problem: ArchiveProblem?,
  val hiddenPaths: Int = 0,
  val streamedZip: Boolean = false,
  val sevenZipFallback: Boolean = false,
  val blocks: SevenZipBlocks? = null,
  val encryptedHeaders: Boolean = false,
) {
  fun unsupported(item: ArchiveItem): Boolean = blocks?.unsupported(item) == true

  fun withBlocks(methods: SevenZipBlocks): ArchiveIndex {
    val noneReadable = tree.extractable.isNotEmpty() && tree.extractable.all(methods::unsupported)
    return copy(blocks = methods, problem = if (noneReadable && problem == null) ArchiveProblem.Unsupported else problem)
  }

  val files = items.filter { it.kind == ArchiveKind.File }
  val expandedSize: Long? = files.takeIf { it.all { file -> file.bytes != null } }?.fold(0L) { sum, file ->
    sum + minOf(file.bytes ?: 0, Long.MAX_VALUE - sum)
  }
  val tree = ArchiveTree(items)
}

/** An index of direct children. Real directory records can arrive after their children in an archive. */
internal class ArchiveTree(items: List<ArchiveItem>) {
  private val folders = linkedMapOf<String, ArchiveItem>()
  private val children: Map<String, List<ArchiveItem>>
  val folderCount: Int get() = folders.size
  val extractable: List<ArchiveItem>
  /**
   * F8.33 · I file lasciati fuori da [extractable] perché il loro nome c'è due volte (anche solo per le maiuscole, come
   * in un disco che non le distingue) o è anche quello di una cartella: estrarne uno cancellerebbe l'altro.
   */
  val ambiguous: List<ArchiveItem>
  /** R6-C1 · Gli ordinali di [extractable], per sapere in un passo se una voce si può scegliere ([isExtractable]). */
  private val offered: Set<Int>
  private val folderBytes = mutableMapOf<String, Long>()
  private val foldersWithUnknownSize = mutableSetOf<String>()

  init {
    for (item in items) {
      if (item.kind == ArchiveKind.Folder) folders[item.path] = item
      var parent = item.parent
      while (parent.isNotEmpty() && parent !in folders) {
        folders[parent] = ArchiveItem(-1, parent, ArchiveKind.Folder, null, null)
        parent = folders.getValue(parent).parent
      }
    }
    val leaves = items.filter { it.kind != ArchiveKind.Folder }
    children = (folders.values + leaves).groupBy { it.parent }
    for (file in leaves) {
      if (file.kind != ArchiveKind.File) continue
      val bytes = file.bytes
      var parent = file.parent
      while (parent.isNotEmpty()) {
        if (bytes == null) foldersWithUnknownSize += parent
        else {
          val total = folderBytes[parent] ?: 0L
          folderBytes[parent] = total + bytes.coerceIn(0L, Long.MAX_VALUE - total)
        }
        parent = parent.substringBeforeLast('/', "")
      }
    }
    val ambiguousPaths = leaves.groupingBy { it.path.lowercase(Locale.ROOT) }.eachCount()
    val folderPaths = folders.keys.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
    extractable = leaves.filter {
      val path = it.path.lowercase(Locale.ROOT)
      it.kind == ArchiveKind.File && path !in folderPaths && ambiguousPaths[path] == 1
    }
    offered = extractable.mapTo(HashSet()) { it.ordinal }
    ambiguous = leaves.filter { it.kind == ArchiveKind.File && it.ordinal !in offered }
  }

  /** [item] è fra le voci che si estraggono ([extractable]). */
  fun isExtractable(item: ArchiveItem): Boolean = item.ordinal >= 0 && item.ordinal in offered

  fun children(path: String): List<ArchiveItem> = children[path].orEmpty()
  fun bytesIn(path: String): Long? = folderBytes[path]?.takeUnless { path in foldersWithUnknownSize }
}

/**
 * Paths stay relative and portable, even when a caller uses a Windows-backed document provider.
 *
 * F8.61 (E-43): in NFC, come li scrive una tastiera. Un nome che arriva da un Mac (NFD: la «a» e l'accento combinante)
 * si mostra, si cerca e si estrae come lo stesso nome in NFC; libarchive normalizza già i nomi UTF-8 e UTF-16, e qui
 * passano allo stesso modo quelli decodificati sul JVM (uno ZIP senza il bit UTF-8, il 7z cifrato di commons-compress).
 * Un nome con il carattere sostitutivo (byte che non si leggono) resta fuori dall'elenco e si conta fra i nascosti.
 */
internal fun archiveSafePath(raw: String): String? {
  if (raw.length > 1024) return null
  val name = Normalizer.normalize(raw, Normalizer.Form.NFC)
  if (name.length > 1024 || name.startsWith('/') || name.startsWith('\\')) return null
  if (name.any { it < ' ' || it == '\u007f' || it == ':' || it == '\ufffd' }) return null
  val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
  if (parts.isEmpty() || parts.size > 32 || parts.any { it == ".." || it.endsWith('.') || it.endsWith(' ') }) return null
  return parts.joinToString("/")
}
