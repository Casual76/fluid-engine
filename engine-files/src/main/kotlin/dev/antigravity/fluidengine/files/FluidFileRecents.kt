package dev.antigravity.fluidengine.files

import android.content.Context
import android.net.Uri

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.viewer.resumeTargetExists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * F8.18 · **Recenti**: i file aperti di recente dallo sfoglia-file, il più recente in cima, come la scheda «Recenti» di
 * File. Al più [maxEntries] (di serie 60); un file riaperto torna in cima, una sola volta.
 *
 * Si salvano in un file corto in `noBackupFilesDir` (un recente è un indirizzo: dopo un ripristino potrebbe non esserci),
 * scritto fuori dal thread principale. **Un file che non c'è più esce**: [prune] chiede a ogni indirizzo se esiste
 * (lo stesso controllo della ripresa, `resumeTargetExists`), e il browser lo toglie anche quando il visore non riesce
 * a leggerlo. [source] è la sorgente virtuale della pagina «Recenti».
 *
 * Una scrittura che il disco non prende (pieno un attimo, una cartella che non si crea) si riprova da sé, con un'attesa
 * che raddoppia da 1,5 s fino a un minuto (R2), anche se non arriva un'altra modifica.
 */
@Stable
class FluidFileRecents @VisibleForTesting internal constructor(
  private val file: File,
  val maxEntries: Int = DefaultMaxEntries,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  /** Un file aperto: la sorgente da cui viene, l'elemento e quando è stato aperto. */
  @Immutable
  data class Entry(val sourceId: String, val item: FluidFileItem, val openedAtMillis: Long)

  private val io = Executors.newSingleThreadScheduledExecutor { Thread(it, "FluidFileRecents").apply { isDaemon = true } }

  // R2 · La lista che il disco non ha preso, i tentativi falliti di fila e il prossimo tentativo. Solo sul filo `io`.
  private var unwritten: List<Entry>? = null
  private var failures = 0
  private var retry: ScheduledFuture<*>? = null

  // Il file è corto (al più qualche KB): si legge una volta, alla creazione, e poi si scrive solo in sottofondo.
  private var state by mutableStateOf(load())

  /** I recenti, dal più recente. Stato di Compose: chi lo legge si ricompone quando cambia. */
  val entries: List<Entry> get() = state

  /** Mette [item] di [sourceId] in cima ai recenti. Una cartella o un file senza indirizzo non entrano. */
  fun record(sourceId: String, item: FluidFileItem) {
    val uri = item.uri ?: return
    if (item.isFolder) return
    // La sorgente virtuale usa l'indirizzo come id. Riaprirci il file conserva l'id della sorgente originale.
    val originalId = if (item.id == uri.toString()) {
      entries.firstOrNull { it.item.uri == uri && it.sourceId == sourceId }?.item?.id
    } else null
    val entry = Entry(sourceId, originalId?.let { item.copy(id = it) } ?: item, clock())
    update { list -> (listOf(entry) + list.filterNot { it.item.uri == item.uri }).take(maxEntries) }
  }

  /** Toglie il file a [uri] dai recenti (cancellato, o non più leggibile). */
  fun forget(uri: Uri) = update { list -> list.filterNot { it.item.uri == uri } }

  /** Svuota i recenti. */
  fun clear() = update { emptyList() }

  /**
   * Toglie i recenti i cui file non ci sono più: [exists] risponde vero, falso o null (non si sa: il recente resta).
   * Di serie si chiede all'indirizzo. Restituisce quanti sono usciti.
   */
  suspend fun prune(context: Context, exists: suspend (Uri) -> Boolean? = { uri ->
    withContext(Dispatchers.IO) { resumeTargetExists(context.applicationContext, uri) }
  }): Int {
    val gone = entries.mapNotNull { entry -> entry.item.uri?.takeIf { exists(it) == false } }.toSet()
    if (gone.isEmpty()) return 0
    update { list -> list.filterNot { it.item.uri in gone } }
    return gone.size
  }

  /** La sorgente della pagina «Recenti»: i file in ordine d'apertura («Data») o nell'ordine scelto. */
  val source: FluidFileSource = object : FluidFileSource {
    override val id: String get() = SourceId
    override val title: String get() = words.recents
    override val icon: ImageVector get() = FluidIcons.History
    override val sorts: Boolean get() = true

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      val items = entries.map { (_, item) -> item.copy(id = checkNotNull(item.uri).toString()) }
      val ordered = if (query.sort.key == FluidFileSortKey.Date) {
        if (query.sort.descending) items else items.reversed()
      } else {
        items.sortedWith(query.sort.comparator())
      }
      return ordered.page(query)
    }
  }

  /** Da quale sorgente viene il recente [item] (per aprirlo con le stesse regole). */
  fun sourceOf(item: FluidFileItem): String? = entries.firstOrNull { it.item.uri == item.uri }?.sourceId

  /** Le parole dei recenti: di serie (F8.53) quelle della lingua del processo; lo sfoglia-file ci mette le sue. */
  internal var words: FluidFileBrowserStrings = FluidFileBrowserStrings.of(FluidLanguage.current)

  /** Aspetta che le scritture in sottofondo siano finite. Per le prove. */
  @VisibleForTesting
  internal fun awaitWrites() {
    io.submit { }.get()
  }

  private fun update(change: (List<Entry>) -> List<Entry>) {
    val next = change(entries)
    if (next == state) return
    state = next
    io.execute { write(next) }
  }

  private fun load(): List<Entry> {
    val text = try {
      String(file.readBytes(), Charsets.UTF_8)
    } catch (_: FileNotFoundException) {
      return emptyList()
    } catch (_: Exception) {
      return emptyList()
    }
    return text.lineSequence().mapNotNull(::decode).take(maxEntries).toList()
  }

  private fun write(list: List<Entry>) {
    // Tutto o niente: un file accanto, poi lo spostamento atomico al suo posto (AtomicFile, sulla JVM di Windows delle
    // prove, non sostituisce un file che esiste).
    file.parentFile?.mkdirs()
    val partial = File(file.parentFile, file.name + ".parte")
    val written = try {
      partial.writeBytes(list.joinToString("\n", postfix = "\n") { encode(it) }.toByteArray(Charsets.UTF_8))
      java.nio.file.Files.move(partial.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
        java.nio.file.StandardCopyOption.ATOMIC_MOVE)
      true
    } catch (_: Exception) {
      partial.delete()
      false
    }
    if (written) {
      failures = 0
      unwritten = null
      retry?.cancel(false)
      retry = null
      return
    }
    // R2: prima la lista restava solo in memoria fino alla modifica dopo; se il processo moriva prima, sul disco
    // restava quella vecchia. Si riprova da sé, con l'ultima lista (una modifica dopo la sostituisce).
    unwritten = list
    failures++
    if (retry == null) {
      val delay = (RetryDelayMillis shl minOf(failures - 1, 16)).coerceAtMost(MaxRetryDelayMillis)
      retry = io.schedule({
        retry = null
        unwritten?.let { write(it) }
      }, delay, TimeUnit.MILLISECONDS)
    }
  }

  private fun encode(entry: Entry): String = with(entry.item) {
    listOf(entry.sourceId, id, name, mimeType.orEmpty(), sizeBytes?.toString().orEmpty(),
      modifiedAtMillis?.toString().orEmpty(), uri?.toString().orEmpty(), entry.openedAtMillis.toString(),
      // F8.89: la revisione in nona colonna; un file scritto prima non l'ha, uno letto da un engine di prima la ignora.
      revision.orEmpty())
      .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
  }

  private fun decode(line: String): Entry? {
    val p = line.split('\t')
    if (p.size < 8 || p[6].isEmpty()) return null
    val item = FluidFileItem(id = p[1], name = p[2], mimeType = p[3].ifEmpty { null }, sizeBytes = p[4].toLongOrNull(),
      modifiedAtMillis = p[5].toLongOrNull(), uri = Uri.parse(p[6]), revision = p.getOrNull(8)?.ifEmpty { null })
    return Entry(p[0], item, p[7].toLongOrNull() ?: 0L)
  }

  companion object {
    /** I recenti tenuti: 60, a occhio (25 novembre 2026). */
    const val DefaultMaxEntries: Int = 60
    /** L'id della sorgente virtuale dei recenti. */
    const val SourceId: String = "recenti"

    /** R2 · Il primo nuovo tentativo dopo una scrittura fallita: 1,5 s, come la ripresa dei visori. A occhio, 26/11/2026. */
    private const val RetryDelayMillis: Long = 1_500L

    /** R2 · L'attesa più lunga fra due tentativi: un minuto. */
    private const val MaxRetryDelayMillis: Long = 60_000L
    private val stores = HashMap<String, FluidFileRecents>()

    /** I recenti del processo, nel `noBackupFilesDir` dell'app. */
    fun get(context: Context): FluidFileRecents {
      val file = File(File(context.applicationContext.noBackupFilesDir, "fluid-files"), "recents-v1.tsv")
      return synchronized(stores) { stores.getOrPut(file.absolutePath) { FluidFileRecents(file) } }
    }
  }
}

/** I recenti del processo ([FluidFileRecents.get]). */
@Composable
fun rememberFluidFileRecents(): FluidFileRecents {
  val context = LocalContext.current
  return remember(context) { FluidFileRecents.get(context) }
}
