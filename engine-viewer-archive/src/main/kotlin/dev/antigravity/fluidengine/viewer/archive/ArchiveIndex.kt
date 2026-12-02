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
 * libero della destinazione; il rapporto resta, perché è quello che ferma una bomba.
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

internal class ArchiveBudget(compressedSize: Long?, private val limits: FluidArchiveLimits = FluidArchiveLimits()) {
  val totalLimit = compressedSize?.coerceIn(0, limits.maxTotalBytes / limits.maxRatio + 1)
    ?.times(limits.maxRatio)?.coerceIn(minOf(SmallArchiveAllowance, limits.maxTotalBytes), limits.maxTotalBytes)
    ?: limits.maxTotalBytes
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
  Conflict;

  fun error(cause: Throwable? = null) = ArchiveReadFailure(this, cause)
}

/** Il messaggio dell'eccezione (per l'app che estrae e per i registri) è quello italiano di serie. */
internal class ArchiveReadFailure(val problem: ArchiveProblem, cause: Throwable? = null) :
  IOException(FluidArchiveStrings().problem(problem), cause)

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
) {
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
