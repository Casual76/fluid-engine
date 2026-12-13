package dev.antigravity.fluidengine.viewer

import android.content.ContentResolver
import android.content.Context
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.transfer.live.TransferNotificationPhrases
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidFileGlyph
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerCustomScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * F8.89 (E-61) · A che punto è la copia privata di un file lento ([FluidViewerCopy.phase]). Non è un `enum` di proposito
 * (regola 3.11): una fase nuova sarà una costante in più.
 */
@Immutable
@JvmInline
value class FluidViewerCopyPhase private constructor(private val id: Int) {
  override fun toString(): String = when (id) {
    CopyingId -> "Copying"
    CanceledId -> "Canceled"
    DoneId -> "Done"
    else -> "Waiting"
  }

  companion object {
    private const val WaitingId = 0
    private const val CopyingId = 1
    private const val CanceledId = 2
    private const val DoneId = 3

    /** Non è ancora partita: la pagina non è quella ferma (una pagina accanto non scarica niente). */
    val Waiting: FluidViewerCopyPhase = FluidViewerCopyPhase(WaitingId)
    /** Scarica: [FluidViewerCopy.copiedBytes] cresce. */
    val Copying: FluidViewerCopyPhase = FluidViewerCopyPhase(CopyingId)
    /** Annullata dalla persona: la copia a metà è già cancellata, «Scarica di nuovo» riparte da capo. */
    val Canceled: FluidViewerCopyPhase = FluidViewerCopyPhase(CanceledId)
    /** Finita (o fermata da un errore): il visore apre il file, o mostra perché non si apre. */
    val Done: FluidViewerCopyPhase = FluidViewerCopyPhase(DoneId)
  }
}

/**
 * F8.89 (E-61 di Pampa Archive) · **La copia privata di un file lento prima di aprirlo**, con il peso, l'avanzamento e
 * l'annullamento. Il visore la fa per un file le cui opzioni dicono [FluidViewerOptions.copyBeforeOpen] (un file del NAS
 * che la sua famiglia legge da una copia): la pagina dice prima quanto pesa («Scarico 84 MB per aprirlo»), poi la barra e
 * «12,4 MB di 84 MB · ancora 17 s», con «Annulla». Finita la copia, la famiglia legge il file in locale (nessuna seconda
 * copia), e la copia si cancella quando la pagina esce.
 *
 * Parte **solo quando la pagina è quella ferma** (le pagine accanto non scaricano niente) e si ferma se la pagina esce.
 * Un file più grande del tetto (`FluidViewerOptions.sourceMaxCopyBytes`) non si scarica: se il peso si sa già, la pagina
 * lo dice subito; se si scopre durante la copia, la copia si ferma lì.
 *
 * R7-C1 · **Quando la copia non riesce** la pagina diventa lo sconosciuto con il motivo, mai un errore che chiude l'app: il
 * telefono pieno ([FluidViewerFailure.NoSpace], «Non c'è abbastanza spazio libero per scaricare il file»), una copia che il
 * telefono non riesce a scrivere ([FluidViewerCopyStrings.notSaved]), un flusso finito prima del peso promesso
 * ([FluidViewerCopyStrings.incomplete]: se il peso era quello dell'app e il provider dice che il file adesso è più corto,
 * la copia vale). La copia a metà si cancella sempre. «Annulla» chiude anche un flusso che il provider dà dopo il tocco.
 *
 * Lo stato è di Compose: un'app che lo vuole mostrare altrove lo legge da `FluidViewerFiles.copy(index)`.
 */
@Stable
class FluidViewerCopy internal constructor(
  val file: FluidViewerFile,
  /** Il tetto della copia: `FluidViewerOptions.sourceMaxCopyBytes` del file. */
  val maxBytes: Long,
) {
  /** Quanto pesa il file: dall'app ([FluidViewerFile.sizeBytes]) o, se non lo sa, dal provider. Null: non si sa. */
  var totalBytes: Long? by mutableStateOf(file.sizeBytes)
    internal set

  /** I byte già copiati. */
  var copiedBytes: Long by mutableLongStateOf(0L)
    internal set

  /** Quanto manca, stimato dalla velocità di adesso; null nel primo secondo o se il peso non si sa. */
  var remainingMillis: Long? by mutableStateOf(null)
    internal set

  var phase: FluidViewerCopyPhase by mutableStateOf(FluidViewerCopyPhase.Waiting)
    internal set

  /** La parte copiata, fra 0 e 1; null se il peso non si sa. */
  val fraction: Float?
    get() = totalBytes?.takeIf { it > 0L }?.let { (copiedBytes.toDouble() / it).toFloat().coerceIn(0f, 1f) }

  private val requests = MutableStateFlow(0)
  @Volatile private var canceled = 0
  @Volatile private var input: InputStream? = null
  /** La copia finita, finché la pagina resta vicina: un ritorno dopo un trim della memoria non riscarica. */
  @Volatile internal var local: File? = null
    private set
  @Volatile private var disposed = false

  /** Fa partire la copia: la prima volta, o di nuovo dopo [cancel] («Scarica di nuovo»). Durante la copia non fa niente. */
  fun start() {
    if (phase == FluidViewerCopyPhase.Copying || phase == FluidViewerCopyPhase.Done) return
    requests.value = requests.value + 1
  }

  /** Ferma la copia in corso e cancella il pezzo già scaricato. La pagina resta, con «Scarica di nuovo». */
  fun cancel() {
    if (phase == FluidViewerCopyPhase.Done) return
    canceled = requests.value
    phase = FluidViewerCopyPhase.Canceled
    // Una lettura dal NAS può restare ferma sulla rete: chiudere il flusso la sblocca.
    try { input?.close() } catch (_: IOException) { }
  }

  internal fun startIfWaiting() {
    if (phase == FluidViewerCopyPhase.Waiting && requests.value == 0) start()
  }

  /** Cancella la copia (la pagina è uscita dalla finestra del visore) e ferma quella in corso. */
  internal fun dispose() {
    disposed = true
    try { input?.close() } catch (_: IOException) { }
    local?.delete()
    local = null
  }

  /** Aspetta che la copia parta, la fa e rende il file in locale. Dopo un annullamento aspetta un nuovo [start]. */
  internal suspend fun download(context: Context): File {
    local?.takeIf { it.isFile }?.let { return it }
    var handled = 0
    while (true) {
      val attempt = requests.first { it > handled }
      handled = attempt
      try {
        return copyOnce(context.applicationContext ?: context, attempt)
      } catch (stopped: CancellationException) {
        // La pagina chiusa a metà (un trim, la finestra che si sposta): si riparte da capo quando torna ferma.
        if (phase == FluidViewerCopyPhase.Copying) {
          copiedBytes = 0L
          remainingMillis = null
          canceled = 0
          requests.value = 0
          phase = FluidViewerCopyPhase.Waiting
        }
        throw stopped
      } catch (_: CopyCanceled) {
        copiedBytes = 0L
        remainingMillis = null
        phase = FluidViewerCopyPhase.Canceled
      }
    }
  }

  private suspend fun copyOnce(context: Context, attempt: Int): File = withContext(Dispatchers.IO) {
    if (canceled >= attempt) throw CopyCanceled()
    phase = FluidViewerCopyPhase.Copying
    copiedBytes = 0L
    remainingMillis = null
    val total = totalBytes ?: fluidProviderSize(context, file).also { totalBytes = it }
    if (total != null && total > maxBytes) {
      phase = FluidViewerCopyPhase.Done
      throw tooLarge(total)
    }
    var target: File? = null
    try {
      // R7-C1 (W1 1): la copia che non si crea, non si scrive o non si chiude (il telefono pieno, la cartella della cache
      // che non c'è) è un file che non si apre, con il motivo: mai un'eccezione che esce dal lavoro del visore.
      val created = try {
        File.createTempFile("copy-", ".bin", File(context.cacheDir, "fluid-viewer").apply { mkdirs() })
      } catch (e: IOException) {
        throw notSaved(e)
      }
      target = created
      val stream = openInput(context)
      // R7-C1 (W1 2): il flusso è nostro appena il provider lo dà, anche se intanto è arrivato «Annulla». Un NAS lento può
      // rispondere dopo il tocco: in quel momento `cancel()` non aveva niente da chiudere, e lo chiude questo blocco.
      val done = try {
        input = stream
        if (canceled >= attempt) throw CopyCanceled()
        writeCopy(stream, created, attempt, total)
      } catch (t: Throwable) {
        try { stream.close() } catch (_: IOException) { }
        throw t
      }
      // Chiuso dopo l'ultimo byte: un provider che ha smesso di scrivere per un errore (una pipe chiusa con
      // `closeWithError`) lo dice qui, dopo una fine del flusso che sembrava normale.
      try {
        stream.close()
      } catch (e: IOException) {
        if (canceled >= attempt) throw CopyCanceled()
        throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name), e)
      }
      if (canceled >= attempt) throw CopyCanceled()
      if (disposed) throw CancellationException("Copia chiusa")
      // R7-C1 (W1 4): un flusso che finisce prima del peso promesso è una copia a metà, anche senza un errore. Se il peso
      // era quello dell'app, il provider può dire che il file è cambiato (più corto, ma intero): allora vale la copia.
      if (total != null && done < total) {
        if (fluidProviderSize(context, file) != done) {
          throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name),
            notice = FluidViewerCopyStrings.current.incomplete)
        }
        totalBytes = done
      }
      local = created
      phase = FluidViewerCopyPhase.Done
      created
    } catch (t: Throwable) {
      target?.delete()
      if (t is CancellationException || t is CopyCanceled) throw t
      phase = FluidViewerCopyPhase.Done
      // Un errore che non è del visore (un provider che lancia altro) resta un file che non si legge.
      if (t is FluidViewerException || t !is Exception) throw t
      throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name), t)
    } finally {
      input = null
    }
  }

  /** Copia [source] in [target] e rende quanti byte; scrivere e chiudere la copia sono errori del telefono ([notSaved]). */
  private suspend fun writeCopy(source: InputStream, target: File, attempt: Int, total: Long?): Long {
    val sink = try {
      outputForTest?.invoke(target) ?: FileOutputStream(target)
    } catch (e: IOException) {
      throw notSaved(e)
    }
    var done = 0L
    try {
      val buffer = ByteArray(Chunk)
      // System.nanoTime: monotono come elapsedRealtime, e cammina anche sulla JVM delle prove.
      val started = System.nanoTime() / 1_000_000
      var shown = started
      while (true) {
        currentCoroutineContext().ensureActive()
        if (canceled >= attempt) throw CopyCanceled()
        if (disposed) throw CancellationException("Copia chiusa")
        val n = try {
          source.read(buffer)
        } catch (e: IOException) {
          if (canceled >= attempt) throw CopyCanceled()
          throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name), e)
        }
        if (n < 0) break
        done += n
        if (done > maxBytes) {
          phase = FluidViewerCopyPhase.Done
          throw tooLarge(maxOf(done, total ?: 0L))
        }
        try {
          sink.write(buffer, 0, n)
        } catch (e: IOException) {
          if (canceled >= attempt) throw CopyCanceled()
          throw notSaved(e)
        }
        val now = System.nanoTime() / 1_000_000
        if (now - shown >= ProgressEveryMillis) {
          shown = now
          copiedBytes = done
          val elapsed = now - started
          remainingMillis = if (total != null && elapsed >= 1_000L && done > 0L)
            ((total - done).coerceAtLeast(0L) * elapsed / done) else null
        }
      }
    } catch (t: Throwable) {
      try { sink.close() } catch (_: IOException) { }
      throw t
    }
    // La chiusura scrive gli ultimi byte: con il telefono pieno può essere lei a fallire.
    try {
      sink.close()
    } catch (e: IOException) {
      throw notSaved(e)
    }
    copiedBytes = done
    remainingMillis = null
    return done
  }

  /**
   * R7-C1 (W1 1) · La copia che il telefono non ha potuto creare, scrivere o chiudere. Lo spazio finito ha il suo motivo
   * ([FluidViewerFailure.NoSpace]) e la sua frase; gli altri errori (una cartella che non si crea, un permesso) dicono che
   * il file non si è potuto salvare.
   */
  private fun notSaved(error: IOException): FluidViewerException = if (fluidViewerNoSpace(error)) {
    FluidViewerException(FluidViewerFailure.NoSpace, FluidViewerErrorStrings.current.noSpaceFor(file.name), error,
      notice = FluidViewerCopyStrings.current.noSpace)
  } else {
    FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.copyNotSaved(file.name), error,
      notice = FluidViewerCopyStrings.current.notSaved)
  }

  private fun openInput(context: Context): InputStream = try {
    openForTest?.invoke(file) ?: context.contentResolver.openInputStream(file.uri)
  } catch (e: FileNotFoundException) {
    throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name), e)
  } catch (e: SecurityException) {
    throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.permissionDeniedFor(file.name), e)
  } ?: throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.fileUnreadable(file.name))

  private fun tooLarge(size: Long): FluidViewerException = FluidViewerException(FluidViewerFailure.TooLarge,
    FluidViewerErrorStrings.current.tooLargeToOpen(file.name),
    notice = FluidViewerCopyStrings.current.tooLarge(FluidFormat.bytes(size), FluidFormat.bytes(maxBytes.coerceAtLeast(0L))))

  private class CopyCanceled : Exception()

  internal companion object {
    /** Il pezzo letto per volta: 256 KB, a occhio (3 dicembre 2026). Sul NAS di Alessio sono circa 15 ms. */
    const val Chunk: Int = 256 * 1024

    /** Ogni quanto si aggiorna l'avanzamento: 5 volte al secondo bastano all'occhio e a TalkBack. */
    const val ProgressEveryMillis: Long = 200L

    /** Solo per le prove: il flusso di un file al posto del provider (un NAS finto, lento o che si blocca). */
    @Volatile
    @androidx.annotation.VisibleForTesting
    var openForTest: ((FluidViewerFile) -> InputStream?)? = null

    /** R7-C1 · Solo per le prove: dove si scrive la copia al posto del file (un telefono pieno, una scrittura che fallisce). */
    @Volatile
    @androidx.annotation.VisibleForTesting
    var outputForTest: ((File) -> OutputStream?)? = null
  }
}

/**
 * R7-C1 (W1 1) · Vero per un errore di scrittura «disco pieno» (`ENOSPC`, o `EDQUOT` della quota), anche dentro le cause.
 * Come `fluidIsNoSpace` di engine-share-in (F8.88), che è interno al suo modulo.
 */
internal fun fluidViewerNoSpace(error: Throwable): Boolean {
  var current: Throwable? = error
  var depth = 0
  while (current != null && depth < 8) {
    if (current is android.system.ErrnoException &&
      (current.errno == android.system.OsConstants.ENOSPC || current.errno == android.system.OsConstants.EDQUOT)) return true
    val message = current.message.orEmpty()
    // L'ultima è la frase di Windows, dove girano le prove sulla JVM.
    if ("ENOSPC" in message || "EDQUOT" in message || "No space left" in message || "not enough space on the disk" in message) return true
    current = current.cause
    depth++
  }
  return false
}

/** Vero se [file] va copiato prima di aprirlo: le opzioni lo chiedono e non è già un file dell'app. */
internal fun fluidCopiesBeforeOpen(file: FluidViewerFile, options: FluidViewerOptions): Boolean =
  options.copyBeforeOpen && file.uri.scheme != ContentResolver.SCHEME_FILE &&
    file.uri.scheme != ContentResolver.SCHEME_ANDROID_RESOURCE

/**
 * Apre [file] da una copia privata fatta con [copy]: la famiglia (o il preset di serie) legge il file in locale. Con
 * [documentOwnsCopy] la copia è del documento, che la cancella quando si chiude; altrimenti di chi tiene [copy] (il
 * visore, finché la pagina è vicina). Un errore della copia (un file sparito, oltre il tetto, il telefono pieno, una copia
 * rimasta a metà: R7-C1) dà lo sconosciuto col motivo, come l'apertura di sempre.
 */
internal suspend fun fluidOpenAfterCopy(
  context: Context,
  file: FluidViewerFile,
  copy: FluidViewerCopy,
  options: FluidViewerOptions,
  openWith: (() -> Unit)?,
  share: (() -> Unit)?,
  media: ((FluidViewerType) -> FluidViewerContent?)?,
  documentOwnsCopy: Boolean,
): FluidViewerDocument {
  val app = context.applicationContext ?: context
  ViewerMemory.get(app)
  val local = try {
    copy.download(app)
  } catch (e: FluidViewerException) {
    return FluidViewerDocument(file, fluidTypeFor(file, options),
      FluidViewerContent.Unknown(file.info, openWith, share, notice = e.notice), e, null)
  }
  val source = FluidViewerSource.of(local, file.name, file.mimeType, deleteOnClose = documentOwnsCopy,
    relative = fluidRelativeOf(options, file))
  try {
    return fluidOpenSource(app, file, source, fluidFamiliesFor(options),
      options.copy(copyBeforeOpen = false), openWith, share, media)
  } catch (t: Throwable) {
    source.close()
    throw t
  }
}

/** Il peso dal provider (`OpenableColumns.SIZE`), se lo dice. */
private fun fluidProviderSize(context: Context, file: FluidViewerFile): Long? = try {
  context.contentResolver.query(file.uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
    val column = cursor.getColumnIndex(OpenableColumns.SIZE)
    if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column).takeIf { it >= 0L } else null
  }
} catch (_: Exception) {
  null
}

/**
 * F8.89 (E-61) · Le frasi della copia privata di un file lento. Di serie (F8.53) nella lingua del telefono: italiano su un
 * telefono in italiano, inglese su tutti gli altri ([english]). L'avanzamento («12,4 MB di 84 MB · ancora 17 s») usa le
 * parole dei trasferimenti dell'engine (`TransferNotificationPhrases`), le stesse della notifica viva. Un'app con parole
 * sue le cambia una volta all'avvio: `FluidViewerCopyStrings.current = …`.
 */
@Immutable
data class FluidViewerCopyStrings(
  /** [size] già scritto («84 MB»). */
  val downloading: (size: String) -> String = { "Scarico $it per aprirlo" },
  val downloadingUnknownSize: String = "Scarico il file per aprirlo",
  val cancel: String = "Annulla",
  val canceled: String = "Scaricamento annullato",
  val downloadAgain: String = "Scarica di nuovo",
  /** Il file oltre il tetto: [size] e [max] già scritti. */
  val tooLarge: (size: String, max: String) -> String = { size, max -> "Il file pesa $size: si scarica per aprirlo solo fino a $max." },
  /** I numeri sotto la barra: di serie quelli dei trasferimenti. */
  val progress: (done: Long, total: Long?, remainingMillis: Long?) -> String = { done, total, remaining ->
    TransferNotificationPhrases.of(FluidLanguage.Italian).line(done, total ?: 0L, remaining)
  },
  /** R7-C1 · La copia non si è scritta perché il telefono non ha più spazio libero. */
  val noSpace: String = "Non c'è abbastanza spazio libero per scaricare il file.",
  /** R7-C1 · La copia non si è scritta per un altro motivo del telefono (la cartella della copia che non si crea). */
  val notSaved: String = "Il file non si è potuto salvare sul telefono per aprirlo.",
  /** R7-C1 · Il flusso è finito prima del peso promesso: è arrivata solo una parte del file. */
  val incomplete: String = "Lo scaricamento si è interrotto: è arrivata solo una parte del file.",
) {
  companion object {
    /** Le frasi in uso: di serie quelle della lingua del processo; un'app che le cambia all'avvio vince. */
    @JvmStatic
    var current: FluidViewerCopyStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidViewerCopyStrings? = null

    /** Le frasi dell'app se le ha date, altrimenti quelle di [language]: per la pagina, nella lingua dell'interfaccia. */
    internal fun forPage(language: FluidLanguage): FluidViewerCopyStrings = explicit ?: of(language)

    private val ByLanguage = FluidLanguageWords({ FluidViewerCopyStrings() }, { english() })

    /** Le frasi di una lingua: `FluidViewerCopyStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidViewerCopyStrings = ByLanguage.of(language)

    fun english(): FluidViewerCopyStrings = FluidViewerCopyStrings(
      downloading = { "Downloading $it to open it" },
      downloadingUnknownSize = "Downloading the file to open it",
      cancel = "Cancel",
      canceled = "Download canceled",
      downloadAgain = "Download again",
      tooLarge = { size, max -> "This file is $size: only files up to $max are downloaded to open them." },
      progress = { done, total, remaining -> TransferNotificationPhrases.english().line(done, total ?: 0L, remaining) },
      noSpace = "There isn't enough free space to download the file.",
      notSaved = "The file couldn't be saved on this device to open it.",
      incomplete = "The download stopped: only part of the file arrived.",
    )
  }
}

/** F8.89 · I tag di prova della pagina della copia. */
object FluidViewerCopyTags {
  const val Page: String = "fluid-viewer-copy"
  const val Headline: String = "fluid-viewer-copy-headline"
  const val Progress: String = "fluid-viewer-copy-progress"
  const val Amount: String = "fluid-viewer-copy-amount"
  const val Cancel: String = "fluid-viewer-copy-cancel"
  const val DownloadAgain: String = "fluid-viewer-copy-again"
}

/** Il contenuto del visore mentre il file si copia: la pagina con il peso, la barra e «Annulla». */
internal fun fluidCopyContent(copy: FluidViewerCopy): FluidViewerContent =
  FluidViewerContent.Custom { FluidViewerCopyPage(copy, this) }

/**
 * La pagina della copia: l'icona del tipo, il nome, la frase col peso, la barra (a riempimento se il peso si sa,
 * altrimenti quella che scorre; ferma con «Riduci movimento»), i numeri dei trasferimenti e «Annulla». Con il testo
 * grande va a capo e scorre; TalkBack legge la frase e la barra come avanzamento.
 */
@Composable
private fun FluidViewerCopyPage(copy: FluidViewerCopy, scope: FluidViewerCustomScope) {
  val strings = FluidViewerCopyStrings.forPage(fluidLanguage())
  val locale = fluidFormatLocale()
  LaunchedEffect(scope.active) { if (scope.active) copy.startIfWaiting() }
  val colors = MaterialTheme.colorScheme
  Box(Modifier.fillMaxSize().padding(scope.contentPadding), contentAlignment = Alignment.Center) {
    Column(
      Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 16.dp).testTag(FluidViewerCopyTags.Page),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(fluidFileGlyph(copy.file.info.kind), null, Modifier.size(52.dp), tint = colors.primary)
      Text(copy.file.name, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center)
      if (copy.phase == FluidViewerCopyPhase.Canceled) {
        Text(strings.canceled, Modifier.fillMaxWidth().testTag(FluidViewerCopyTags.Headline)
          .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge,
          color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        FluidButton(strings.downloadAgain, { copy.start() }, Modifier.testTag(FluidViewerCopyTags.DownloadAgain),
          style = FluidButtonStyle.Tinted)
      } else {
        val total = copy.totalBytes
        val headline = total?.let { strings.downloading(FluidFormat.bytes(it, locale = locale)) } ?: strings.downloadingUnknownSize
        Text(headline, Modifier.fillMaxWidth().testTag(FluidViewerCopyTags.Headline)
          .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge,
          textAlign = TextAlign.Center)
        val fraction = copy.fraction
        val bar = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(FluidViewerCopyTags.Progress)
        when {
          fraction != null -> FluidProgressBar({ copy.fraction ?: 0f }, bar.semantics {
            progressBarRangeInfo = ProgressBarRangeInfo((fraction * 100).toInt() / 100f, 0f..1f)
          })
          // «Riduci movimento»: niente segmento che scorre, la pista ferma e i numeri che crescono.
          LocalFluidMotionPolicy.current.reducedMotion -> FluidProgressBar({ 0f }, bar.semantics {
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
          })
          else -> FluidIndeterminateBar(bar.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate })
        }
        Text(strings.progress(copy.copiedBytes, total, copy.remainingMillis), Modifier.fillMaxWidth()
          .testTag(FluidViewerCopyTags.Amount), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
          textAlign = TextAlign.Center)
        FluidButton(strings.cancel, { copy.cancel() }, Modifier.padding(top = 4.dp).testTag(FluidViewerCopyTags.Cancel),
          style = FluidButtonStyle.Tinted, enabled = copy.phase != FluidViewerCopyPhase.Done)
      }
    }
  }
}
