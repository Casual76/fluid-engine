package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.viewer.FluidViewerRaster
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.FluidThumbnailLook
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenResult
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenWith
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

internal sealed interface ArchiveAction {
  data object UnlockHeaders : ArchiveAction
  /** «Estrai tutto» ([paths] null) o le voci scelte (F8.33). */
  data class Export(val paths: List<String>? = null) : ArchiveAction
  data class Open(val item: ArchiveItem) : ArchiveAction
}

internal class ArchiveSession(
  val request: FluidViewerRequest,
  val format: ArchiveFormat,
  private val reader: ArchiveDecoder,
  initialIndex: ArchiveIndex,
  private val readRowFile: (suspend (ArchiveItem, File) -> Unit)? = null,
  private val onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)?,
  val strings: FluidArchiveStrings = FluidArchiveStrings.of(FluidLanguage.current),
  /**
   * R5 · Solo per le prove (sul JVM libarchive non c'è): legge una voce non protetta nel file d'anteprima al posto del
   * lettore nativo, come [readRowFile] per le miniature. Null nell'app.
   */
  private val readEntryFile: (suspend (ArchiveItem, File) -> Unit)? = null,
  private val onExtract: (suspend (FluidArchiveExtraction) -> Unit)? = null,
  /** F8.33 · L'impronta del file aperto: la pagina ricreata la confronta con quella che aveva salvato. */
  val fingerprint: FluidArchiveFingerprint? = null,
  private val limits: FluidArchiveLimits = FluidArchiveLimits(),
  /** R38 · E-129 · I limiti dell'elenco ([ArchiveGuard.listing]): con l'estrazione dell'app senza peso, rapporto e numero. */
  private val listing: FluidArchiveLimits = limits,
) {
  var index by mutableStateOf(initialIndex)
    private set
  var pageMenu by mutableStateOf<ArchiveMenu?>(null)
  var encoding by mutableStateOf(ArchiveEncoding.Cp437)
    private set
  var preview by mutableStateOf<FluidViewerDocument?>(null)
    private set
  /** R5 · La voce di [preview]: la pagina la salva e la riapre quando Android rifà l'attività. */
  var previewItem by mutableStateOf<ArchiveItem?>(null)
    private set
  /** R5 · Il file di [preview] per il foglio di condivisione del visore, col nome della voce. */
  var previewShare by mutableStateOf<FluidShareItem?>(null)
    private set
  private var previewFolder: File? = null
  var progress by mutableStateOf<FluidArchiveProgress?>(null)
    private set
  var busy by mutableStateOf(false)
    private set
  var pending by mutableStateOf<ArchiveAction?>(null)
    private set
  var problem by mutableStateOf<ArchiveProblem?>(null)
    private set
  /** F8.33 · Un avviso della pagina che non è un errore: l'archivio cambiato da quando la pagina è stata lasciata. */
  var notice by mutableStateOf<String?>(null)
    private set
  /** F8.33 · La pagina sta scegliendo le voci da estrarre. */
  var selecting by mutableStateOf(false)
    private set
  /**
   * F8.33 · Le voci scelte. R6-C1: per numero della voce nell'archivio, in un insieme di bit ([ArchiveChoice]), non più per
   * percorso: «Seleziona tutto» è un passo solo e lo stato salvato della pagina resta piccolo anche a 10.000 voci.
   */
  var choice by mutableStateOf(ArchiveChoice.None)
    private set
  /**
   * R6-C1 · Le righe dei file che la pagina mostra adesso (la scrive [ArchivePage]): quelle della cartella aperta col
   * filtro scelto, o i risultati della ricerca. È il perimetro di «Seleziona tutto» ([selectAllScope]).
   */
  internal var shownItems: List<ArchiveItem> by mutableStateOf(emptyList(), referentialEqualityPolicy())
  private val extractor = ArchiveExtractor(request.source, reader, limits)
  /**
   * R38 · E-129 · Le letture senza i limiti del decodificatore: la prova della password prima della richiesta all'app
   * (una voce grande prima di quella provata la fermerebbe) e, revisione (minore 5), l'anteprima di una voce, che i
   * limiti li ha solo per sé ([GuardedOutput]): una foto dopo un video da 200 MiB si apre.
   */
  private val unbound = ArchiveExtractor(request.source, reader, ArchiveNoLimits)
  private val operations = Mutex()
  private val resources = FluidGlassResources.get(request.context)
  val uiVisible get() = resources.uiVisible
  private class Row(val value: ArchiveRowPreview, val credit: FluidPageRead)
  private val rowLock = Any()
  private val rowPreviews = object : android.util.LruCache<ArchiveRowKey, Row>(64) {
    override fun entryRemoved(evicted: Boolean, key: ArchiveRowKey, oldValue: Row, newValue: Row?) = oldValue.credit.close()
  }
  private val pressure = FluidViewerRaster.observeCachePressure(request.context) {
    synchronized(rowLock) { rowPreviews.evictAll() }
  }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var password: CharArray? = null
  private val proofs = if (initialIndex.sevenZipFallback) SevenZipProofCache() else null
  private var passwordProof = SevenZipPasswordProof()
  private val retryPassword = mutableSetOf<Int>()
  private var uncertainOrdinal by mutableStateOf<Int?>(null)
  val problemText: String? get() = problem?.let { strings.problem(it, uncertainOrdinal) }
  private var sharedArchive: File? = null
  @Volatile private var closed = false

  val details get() = archiveDetails()
  var unlocked by mutableStateOf(false)
    private set
  /**
   * R38 · E-140 di Pampa Archive · Le voci escono dall'archivio (`FluidViewerOptions.innerFiles`, di serie vero). Falso
   * (la cartella sicura): l'elenco resta, ma le voci non si aprono, non hanno l'anteprima della riga e non si estraggono,
   * e nella cache dell'app non finisce nessuna loro copia.
   */
  val innerFiles: Boolean get() = request.options.innerFiles
  /**
   * R38 · E-136 · Il contesto della composizione della pagina (l'attività, o il contesto sigillato che l'app ha dato al
   * visore): «Apri con…» di una voce e dell'archivio partono da lì, non dal contesto dell'applicazione della richiesta.
   * Lo scrive [ArchivePage]; null finché la pagina non è composta.
   */
  @Volatile internal var uiContext: Context? = null
  /**
   * R38 · E-139 (revisione C3) · Il visore che mostra la pagina è sigillato (`FluidViewerPolicy.sealed`): la voce aperta
   * non riceve «Apri con…» né il file da condividere dall'engine. Lo scrive [ArchivePage] dalla regola della composizione.
   */
  @Volatile internal var sealed: Boolean = false
  /**
   * R38 · E-140 (revisione C4) · «Apri con…» dell'archivio intero (cifrato, o oltre i limiti) si può offrire: con
   * `innerFiles` falso solo se l'app dà il suo `openWith`, che non passa da una copia; mai la copia in chiaro
   * dell'archivio in `cache/fluid-archive-preview`. E mai nel visore sigillato senza l'app.
   */
  val canOpenOriginal: Boolean get() = request.openWith != null || (innerFiles && !sealed)
  val canExport: Boolean get() = (onExtractAll ?: onExtract) != null && canExtract && innerFiles
  /** F8.33 · Si possono scegliere le voci da estrarre: l'app ha dato `onExtract`. */
  val canSelect: Boolean get() = onExtract != null && canExtract && innerFiles
  /** R38 · E-129 · L'estrazione è dell'app: l'elenco non ha i limiti del visore ([listing]). */
  val appExtracts: Boolean get() = onExtractAll != null || onExtract != null
  /** R38 · revisione (bloccante 1): un elenco letto in parte (anche dal tetto della memoria) non si estrae. */
  private val canExtract: Boolean get() = canRead && index.tree.extractable.isNotEmpty() &&
    runCatching { ArchiveGuard.readable(index) }.isSuccess
  /** F8.33 · Le voci scelte che si possono estrarre, nell'ordine dell'archivio. */
  val selectedItems: List<ArchiveItem> get() = choice.let { chosen -> index.tree.extractable.filter { it in chosen } }
  /** R6-C1 · Quante voci sono scelte, senza scorrere l'elenco (la scelta contiene solo voci di [ArchiveTree.extractable]). */
  val selectedCount: Int get() = choice.count
  val canUnlockHeaders: Boolean get() = index.problem != ArchiveProblem.Unsupported &&
    index.protection == ArchiveProtection.SevenZipHeaders && SevenZipAes.available
  private val canRead: Boolean get() = index.problem != ArchiveProblem.Unsupported &&
    !index.streamedZip && index.protection != ArchiveProtection.Rar &&
    (!index.sevenZipFallback || SevenZipAes.available)

  fun canOpen(item: ArchiveItem): Boolean =
    innerFiles && canRead && !index.unsupported(item) && item.kind == ArchiveKind.File && (item.bytes ?: 0) <= ArchiveEntryLimit

  suspend fun rowPreview(item: ArchiveItem, sizePx: Int, look: FluidThumbnailLook, readerCredit: FluidPageRead): ArchiveRowPreview? {
    val indexSnapshot = index
    val kind = FluidFileKind.from(null, item.name)
    if (!innerFiles || !canRead || indexSnapshot.unsupported(item) || busy || closed || !canPreviewArchiveRow(indexSnapshot, item, kind)) return null
    val key = ArchiveRowKey(item.ordinal, sizePx, look)
    val generation = resources.trimGeneration
    synchronized(rowLock) {
      rowPreviews.get(key)?.let { it.credit.retainInto(readerCredit); return it.value }
    }
    val credit = FluidPageRead()
    var cached = false
    try {
      val result = withTimeoutOrNull(2_500) {
        withContext(Dispatchers.IO + credit) {
          var temporary: File? = null
          try {
            val staged = createPreviewFile("thumbnail-").also { temporary = it }
            operations.withLock {
              if (index !== indexSnapshot || busy || closed) return@withContext null
              if (readRowFile != null) readRowFile.invoke(item, staged)
              else reader.extract(listOf(item), encoding, null) { _, write ->
                staged.outputStream().use { write(ArchiveRowSink(it)) }
              }
            }
            readArchiveRowPreview(request.context, staged, item, kind, sizePx, look, request.options)
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Exception) {
            null
          } finally {
            temporary?.delete()
          }
        }
      }
      return synchronized(rowLock) {
        if (result == null || closed || index !== indexSnapshot || generation != resources.trimGeneration || !uiVisible.value) null
        else {
          credit.retainInto(readerCredit)
          rowPreviews.put(key, Row(result, credit))
          cached = true
          result
        }
      }
    } finally { if (!cached) credit.close() }
  }

  fun changeEncoding(value: ArchiveEncoding) {
    if (encoding == value) return
    run {
      val updated = withContext(Dispatchers.IO) {
        operations.withLock { SevenZipAes.inspect(request.source, ArchiveGuard.sanitize(reader.index(value), listing)) }
      }
      encoding = value
      index = updated
      // R6-C1 · La scelta resta sulle stesse voci (lo stesso ordinale), ma solo su quelle che il nuovo elenco offre.
      choice = choice.within(updated.tree).minus(updated.files.filter(updated::unsupported))
      retryPassword.clear()
      rowPreviews.evictAll()
      replacePassword(null)
    }
  }

  fun requestOpen(item: ArchiveItem) {
    if (busy || pending != null || closed) return
    if (index.unsupported(item)) {
      if (index.problem != ArchiveProblem.Unsupported) problem = ArchiveProblem.Unsupported
      return
    }
    if (!canOpen(item)) return
    requestAction(ArchiveAction.Open(item), item.encrypted || index.sevenZipFallback)
  }

  fun requestExport() {
    if (!canExport) return
    requestAction(ArchiveAction.Export(), index.tree.extractable.any { it.encrypted } || index.sevenZipFallback)
  }

  /** F8.33 · Estrae le voci scelte con la callback `onExtract` dell'app. */
  fun requestExtractSelected() {
    val chosen = selectedItems
    if (!canSelect || chosen.isEmpty()) return
    requestAction(ArchiveAction.Export(chosen.map { it.path }), chosen.any { it.encrypted } || index.sevenZipFallback)
  }

  fun startSelection() {
    if (!canSelect || busy) return
    notice = null
    selecting = true
  }

  fun endSelection() {
    choice = ArchiveChoice.None
    selecting = false
  }

  /**
   * Le voci che «Seleziona tutto» prende. R6-C1, scelta di Alessio del 30/11: **quelle che si vedono**, come File di iOS:
   * i file della cartella aperta col filtro scelto (o i risultati della ricerca), fra quelli che si estraggono; non più
   * tutto l'archivio. Le voci scelte in altre cartelle restano scelte, e la riga in cima dice quante sono in tutto. Il
   * perimetro sta in questa riga sola.
   */
  private fun selectAllScope(): List<ArchiveItem> = index.let { snapshot ->
    shownItems.filter { snapshot.tree.isExtractable(it) && !snapshot.unsupported(it) }
  }

  /** «Seleziona tutto»: le voci di [selectAllScope], in un passo solo (R6-C1). */
  fun selectAll() { choice = choice.plus(selectAllScope()) }

  /** «Deseleziona tutto»: toglie le stesse voci che «Seleziona tutto» prende. */
  fun clearSelection() { choice = choice.minus(selectAllScope()) }

  /** Vero se «Seleziona tutto» non sceglierebbe niente di più: il menu offre «Deseleziona tutto». */
  val allSelected: Boolean get() = choice.let { chosen -> selectAllScope().let { all -> all.isNotEmpty() && all.all { it in chosen } } }

  /** Una voce si sceglie solo se si può estrarre (non un collegamento, non un nome doppio). */
  fun canChoose(item: ArchiveItem): Boolean = selecting && !index.unsupported(item) && index.tree.isExtractable(item)

  fun toggle(item: ArchiveItem) { if (canChoose(item)) choice = choice.with(item, item !in choice) }

  /** [item] è fra le voci scelte. */
  fun isChosen(item: ArchiveItem): Boolean = item in choice

  /**
   * F8.33 · La pagina ricreata (il processo ucciso, la rotazione) rimette la selezione salvata, se il file è lo stesso:
   * con un'altra impronta la lascia cadere e lo dice ([notice]). Vero se il file è lo stesso. R6-C1: la selezione salvata
   * è l'insieme di bit di [ArchiveChoice.words], legato all'impronta.
   */
  fun restore(savedFingerprint: String?, words: LongArray?, wasSelecting: Boolean): Boolean {
    val before = savedFingerprint?.let(FluidArchiveFingerprint::decode)
    val now = fingerprint
    if (before != null && now != null && !before.matches(now)) {
      endSelection()
      notice = strings.changedSinceLeft
      return false
    }
    if (wasSelecting && canSelect) {
      selecting = true
      choice = (words?.let(ArchiveChoice::restore) ?: ArchiveChoice.None).within(index.tree)
        .minus(index.files.filter(index::unsupported))
    }
    return true
  }

  fun requestUnlock() { if (!busy && canUnlockHeaders) pending = ArchiveAction.UnlockHeaders }

  fun requestOpenOriginal() {
    request.openWith?.let { open -> open(); return }
    // R38 · E-140 (revisione C4): senza l'`openWith` dell'app, con le voci che non escono (o sigillato) niente copia.
    if (!canOpenOriginal) return
    run {
      val file = sharedArchive ?: stageOriginal()
      sharedArchive = file
      openPreviewWith(file, request.source.name, request.source.mimeType ?: archiveMime())
    }
  }

  /** R39.2 · E-225 · La voce dubbia può essere ritoccata, scelta per l'estrazione o inclusa in «Estrai tutto». */
  private fun needsRetry(action: ArchiveAction): Boolean {
    if (retryPassword.isEmpty()) return false
    return when (action) {
      ArchiveAction.UnlockHeaders -> false
      is ArchiveAction.Open -> action.item.ordinal in retryPassword
      is ArchiveAction.Export -> {
        val paths = action.paths?.toHashSet()
        index.tree.extractable.any { it.ordinal in retryPassword && (paths == null || it.path in paths) }
      }
    }
  }

  private fun requestAction(action: ArchiveAction, protected: Boolean) {
    if (busy || pending != null) return
    if (needsRetry(action)) {
      problem = null
      pending = action
    } else if (protected && !unlocked) pending = action
    else run {
      try {
        perform(action, password)
      } catch (failure: ArchiveReadFailure) {
        if (protected && failure.problem == ArchiveProblem.WrongPassword) {
          replacePassword(null)
          pending = action
        }
        throw failure
      }
    }
  }

  fun dismissPassword() { pending = null; problem = null }

  fun submitPassword(value: CharArray) {
    val action = pending
    if (action == null || busy || closed) {
      value.fill('\u0000')
      return
    }
    pending = null
    run {
      // R39.2 · E-225 · La stessa password conserva la prova. Una diversa vale per questo tentativo soltanto.
      val retry = needsRetry(action)
      val previousProof = passwordProof
      try {
        passwordProof = proofs?.forPassword(value, remember = !retry) ?: SevenZipPasswordProof()
        perform(action, value)
        if (!retry && !closed) replacePassword(value.copyOf())
      } catch (failure: ArchiveReadFailure) {
        if (failure.problem == ArchiveProblem.WrongPassword || failure.problem == ArchiveProblem.Locked) pending = action
        throw failure
      } finally {
        if (retry) passwordProof = previousProof
        value.fill('\u0000')
      }
    }
  }

  private suspend fun perform(action: ArchiveAction, key: CharArray?) {
    when (action) {
      ArchiveAction.UnlockHeaders -> {
        val unlockedIndex = withContext(Dispatchers.IO) {
          operations.withLock {
            ArchiveGuard.sanitize(SevenZipAes.unlock(request.source, index, checkNotNull(key), listing), listing)
          }
        }
        index = unlockedIndex
        passwordProof.headers = true
        choice = choice.within(unlockedIndex.tree).minus(unlockedIndex.files.filter(unlockedIndex::unsupported))
        rowPreviews.evictAll()
      }
      is ArchiveAction.Export -> export(key, action.paths)
      is ArchiveAction.Open -> {
        open(action.item, key)
        // La seconda password vale per una sola apertura. Al tocco dopo chiediamola subito.
        if (key.contentEquals(password)) retryPassword.remove(action.item.ordinal)
      }
    }
  }

  private suspend fun open(item: ArchiveItem, key: CharArray?) {
    // R38 · E-140: una voce non esce mai da un archivio con `innerFiles` falso, nemmeno da una richiesta già in coda.
    if (!innerFiles) return
    var staged: File? = null
    var opened: FluidViewerDocument? = null
    try {
      withContext(Dispatchers.IO) {
        // R5 (`review/R5/w2/sol.md` W2-S2): la copia d'anteprima porta il nome della voce, in una cartella sua. È lei che
        // parte con «Condividi» (il foglio di condivisione la copia nella sua cartella quando si apre): prima si chiamava
        // «entry-123.preview», e chi la riceveva non sapeva che file fosse.
        val output = createNamedPreviewFile(item.name)
        staged = output
        val readEntry = readEntryFile
        if (readEntry != null && key == null) readEntry(item, output)
        else {
          // R38 · E-129 · L'anteprima resta coi limiti del visore, anche senza fidarsi del decodificatore: la voce si ferma
          // al primo byte oltre il peso per voce o il rapporto, come una bomba senza peso dichiarato.
          val budget = ArchiveBudget(index.compressedSize, limits)
          locked {
            unbound.copy(index, listOf(item), encoding, key, passwordProof) { _, write ->
              output.outputStream().use { write(GuardedOutput(it, item.bytes, budget)) }
            }
          }
        }
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        val source = FluidViewerSource.of(output, name = item.name, mimeType = mime, deleteOnClose = true)
        // R38 · E-139 (revisione C3): nel visore sigillato la voce non ha «Apri con…» dell'engine.
        val sealedNow = sealed
        opened = FluidViewerRegistry.open(request.context, source, request.options,
          openWith = if (sealedNow) null else ({ openPreviewWith(output, item.name, mime) }), media = request.media)
      }
      if (!closed) {
        dismissPreview()
        val output = checkNotNull(staged)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        preview = opened
        previewItem = item
        previewShare = if (sealed) null else FluidShareItem.file(android.net.Uri.fromFile(output), item.name,
          mime ?: "application/octet-stream", sizeBytes = output.length().takeIf { it > 0 })
        previewFolder = output.parentFile
        opened = null
        staged = null
      }
    } finally {
      opened?.close()
      staged?.let { file -> file.delete(); file.parentFile?.delete() }
    }
  }

  private suspend fun stageOriginal(): File {
    val limit = request.options.sourceMaxCopyBytes.coerceIn(0, ArchiveTotalLimit)
    var temp: File? = null
    try {
      val file = withContext(Dispatchers.IO) {
        if ((request.source.sizeBytes ?: 0) > limit) throw ArchiveProblem.Limit.error()
        val staged = createPreviewFile("archive-").also { temp = it }
        request.source.open().use { input ->
          staged.outputStream().use { output ->
            val buffer = ByteArray(ArchiveBufferSize)
            var size = 0L
            while (true) {
              currentCoroutineContext().ensureActive()
              val count = input.read(buffer)
              if (count < 0) break
              size += count
              if (size > limit) throw ArchiveProblem.Limit.error()
              output.write(buffer, 0, count)
            }
          }
        }
        staged
      }
      temp = null
      return file
    } finally { temp?.delete() }
  }

  private fun createPreviewFile(prefix: String): File {
    val directory = File(request.context.cacheDir, "fluid-archive-preview")
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw ArchiveProblem.Unreadable.error()
    return File.createTempFile(prefix, ".preview", directory)
  }

  /** R5 · Il file d'anteprima di una voce, col suo nome, in una cartella sua sotto quella delle anteprime. */
  private fun createNamedPreviewFile(name: String): File {
    val directory = File(request.context.cacheDir, "fluid-archive-preview/voce-" + UUID.randomUUID().toString().take(12))
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw ArchiveProblem.Unreadable.error()
    return File(directory, archivePreviewFileName(name))
  }

  private fun archiveMime(): String = when (format) {
    ArchiveFormat.Zip -> "application/zip"
    ArchiveFormat.SevenZip -> "application/x-7z-compressed"
    ArchiveFormat.Rar -> "application/vnd.rar"
    ArchiveFormat.Tar -> "application/x-tar"
    ArchiveFormat.Compressed -> "application/octet-stream"
  }

  /**
   * «Apri con…» della voce aperta o dell'archivio intero: il selettore di Android **senza questa app** (F8.30, E-04 di
   * Pampa Archive: l'archivio predefinito per gli ZIP non riapre sé stesso). Se nessun'altra app apre il file, l'avviso
   * della pagina ([FluidArchiveStrings.noApp]) e nessun selettore vuoto.
   */
  private fun openPreviewWith(file: File, name: String, mime: String?) {
    val context = request.context
    try {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fluidviewer.archive", file, name)
      // R38 · E-136: il selettore parte dal contesto della composizione (quello sigillato dell'app), se la pagina c'è.
      archiveOpenWith(uiContext ?: context, uri, mime, strings.openWith)?.let { problem = it }
    } catch (_: SecurityException) {
      problem = ArchiveProblem.Unreadable
    }
  }

  private suspend fun export(key: CharArray?, paths: List<String>?) {
    if (!innerFiles) return
    val whole = paths == null
    val callback = (if (whole) onExtractAll ?: onExtract else onExtract) ?: return
    val snapshot = index
    val wanted = paths?.toHashSet()
    val items = snapshot.tree.extractable.filter { wanted == null || it.path in wanted }
    if (items.isEmpty()) return
    // F8.33 · Tutto ciò che si controlla senza un'uscita, prima di chiamare l'app (che sceglierebbe la destinazione per
    // niente): un RAR protetto, i percorsi, la password che manca.
    // R38 · E-129 (VIS-30/D-40): non più i limiti di peso, rapporto e numero, che decide l'app col suo motore.
    ArchiveGuard.preflight(snapshot, items, key, limits = null)
    if (key != null && (!unlocked || key !== password)) {
      // R38 · revisione (minore 3): al più 32 MiB decompressi, sulla voce meno costosa da raggiungere.
      withContext(Dispatchers.IO) {
        locked {
          unbound.checkPassword(snapshot, items, encoding, key, probeLimit = ArchivePasswordProbeBytes,
            sequential = format != ArchiveFormat.Zip, proof = passwordProof)
        }
      }
    }
    val files = items.map { it.entry() }
    // R38 · E-130: una copia della password per la richiesta (azzerata da finish), E-131: il file della pagina;
    // revisione (minore 6): se sta nei limiti di writeTo.
    val transfer = FluidArchiveExtraction(files, whole, fingerprint, file = request.file, secret = key?.copyOf(),
      fitsWriteTo = ArchiveGuard.fits(snapshot, items, limits)) { target ->
      progress = FluidArchiveProgress(0, files.size, 0)
      val result = withContext(Dispatchers.IO) {
        locked {
          extractor.run(snapshot, items, encoding, key, target, passwordChecked = true, proof = passwordProof) { step ->
            withContext(Dispatchers.Main.immediate) { progress = step }
          }
        }
      }
      if (retryPassword.isNotEmpty() && key.contentEquals(password)) {
        val completed = result.completed.mapTo(HashSet()) { it.path }
        for (item in items) if (item.path in completed) retryPassword.remove(item.ordinal)
      }
      result
    }
    var taken = false
    try {
      callback(transfer)
    } finally {
      // R38 · revisione (minore 7): «presa» si legge sotto il lucchetto della fine, insieme ad `accepted()`.
      taken = transfer.finish()
      progress = null
    }
    // La selezione si chiude dopo un'estrazione vera; se l'app non ha scritto (la scelta della cartella annullata),
    // resta com'era. R38 · E-133: anche quando l'app ha preso la richiesta col suo motore (`accepted()`). Una callback
    // annullata o caduta non arriva qui.
    if (!whole && taken) endSelection()
  }

  private suspend fun <T> locked(block: suspend () -> T): T = operations.withLock {
    currentCoroutineContext().ensureActive()
    if (closed) throw ArchiveProblem.Unreadable.error()
    block()
  }

  private fun run(block: suspend () -> Unit) {
    if (busy || closed) return
    busy = true
    problem = null
    uncertainOrdinal = null
    scope.launch {
      try {
        block()
      } catch (failure: ArchiveReadFailure) {
        report(failure.problem, failure.uncertainOrdinal)
      } catch (failure: FluidArchiveException) {
        report(failure.reason, (failure.cause as? ArchiveReadFailure)?.uncertainOrdinal)
      } catch (_: IOException) {
        problem = ArchiveProblem.Unreadable
      } catch (_: SecurityException) {
        problem = ArchiveProblem.Unreadable
      } finally {
        busy = false
      }
    }
  }

  /** R39.2 · E-225 · Una voce dubbia si riprova solo se la persona la richiede di nuovo. */
  private fun report(reason: ArchiveProblem, ordinal: Int?) {
    problem = reason
    uncertainOrdinal = ordinal
    if (ordinal != null) retryPassword += ordinal
    if (pending == null && reason == ArchiveProblem.WrongPassword) replacePassword(null)
  }

  private fun replacePassword(value: CharArray?) {
    password?.fill('\u0000')
    password = value
    unlocked = value != null
  }

  fun dismissPreview() {
    preview?.close()
    preview = null
    previewItem = null
    previewShare = null
    previewFolder?.deleteRecursively()
    previewFolder = null
  }

  fun close() {
    closed = true
    pressure.close()
    scope.cancel()
    rowPreviews.evictAll()
    dismissPreview()
    sharedArchive?.delete()
    sharedArchive = null
    proofs?.close()
    replacePassword(null)
  }
}

/**
 * R5 · Il nome del file d'anteprima di una voce: il suo, con «_» al posto dei soli caratteri che un file non ammette (come la
 * cartella delle uscite di `FluidShareFiles`). È il nome che vede chi riceve il file. Pura.
 */
internal fun archivePreviewFileName(name: String): String {
  val cleaned = name.trim().map { c -> if (c in ArchiveForbiddenNameChars || c.code < 32) '_' else c }.joinToString("")
    .trim('.', ' ')
  val bounded = if (cleaned.length <= 120) cleaned else {
    val dot = cleaned.lastIndexOf('.')
    if (dot > 0 && cleaned.length - dot <= 10) cleaned.take(120 - (cleaned.length - dot)) + cleaned.substring(dot) else cleaned.take(120)
  }
  return bounded.ifEmpty { "voce" }
}

private const val ArchiveForbiddenNameChars = "\\/:*?\"<>|"

/**
 * F8.30 · «Apri con…» dell'archivio su [uri] ([FluidOpenWith.openWith], senza questa app): null se è partito il
 * selettore, altrimenti il problema da mostrare nella pagina ([ArchiveProblem.NoApp] se nessun'altra app apre il file,
 * [ArchiveProblem.Unreadable] se Android rifiuta l'indirizzo). L'avviso è quello della pagina, non un `Toast`.
 */
internal fun archiveOpenWith(context: Context, uri: Uri, mime: String?, title: String): ArchiveProblem? =
  when (FluidOpenWith.openWith(context, uri, mime ?: "application/octet-stream", title, onNoOtherApp = {})) {
    FluidOpenResult.NoOtherApp -> ArchiveProblem.NoApp
    FluidOpenResult.Failed -> ArchiveProblem.Unreadable
    FluidOpenResult.Opened, FluidOpenResult.Chooser -> null
  }
