package dev.antigravity.fluidengine.sharein

import android.content.ContentResolver
import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Cosa l'app accetta da fuori: i tipi, i tetti di peso e di numero (4.0, F8.10). I tetti di serie sono quelli di una
 * nota o di una mail (100 MB per file, 250 MB in tutto, 20 file); un'app che salva video sul NAS li alza.
 *
 * @param acceptedTypes i tipi MIME, anche con `*` («image/ *», «application/pdf», «* / *» senza spazi).
 * @param acceptText vero se l'app tiene anche un testo o un link senza file.
 * @param trustedAuthorities le autorita' dell'app stessa da cui si puo' ricevere (di serie nessuna: un Uri dell'app
 *   che arriva da fuori e' la strada per farle copiare i suoi file privati).
 * @param minFreeBytes F8.97 (E-69) · lo spazio che la copia lascia sempre libero sul telefono: sotto, si ferma con
 *   [FluidShareInProblem.NoSpace]. Di serie 64 MiB, come prima; Pampa Archive ne vuole 512 MB.
 */
@Immutable
data class FluidShareInPolicy(
  val acceptedTypes: List<String> = listOf("*/*"),
  val maxFileBytes: Long = 100L * 1024 * 1024,
  val maxTotalBytes: Long = 250L * 1024 * 1024,
  val maxFiles: Int = 20,
  val acceptText: Boolean = true,
  val trustedAuthorities: Set<String> = emptySet(),
  val minFreeBytes: Long = FluidShareInFreeMarginBytes,
) {
  init {
    require(maxFileBytes > 0 && maxTotalBytes > 0 && maxFiles > 0)
    require(minFreeBytes >= 0)
  }

  /** Vero se il tipo [mimeType] e' fra quelli accettati; un tipo ignoto passa solo con «* / *». */
  fun accepts(mimeType: String?): Boolean {
    val type = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
    return acceptedTypes.any { pattern ->
      val p = pattern.trim().lowercase(Locale.ROOT)
      when {
        p == "*/*" -> true
        type == null -> false
        p.endsWith("/*") -> type.substringBefore('/') == p.substringBefore('/')
        else -> type == p
      }
    }
  }
}

/** A che punto e' la copia: i byte copiati, il totale se noto, il file in corso. */
@Immutable
class FluidShareInProgress(val copiedBytes: Long, val totalBytes: Long?, val fileIndex: Int, val fileCount: Int) {
  /** La frazione fatta, se il totale e' noto. */
  val fraction: Float? get() = totalBytes?.takeIf { it > 0 }?.let { (copiedBytes.toDouble() / it).toFloat().coerceIn(0f, 1f) }
}

/** Un file dopo la copia: la copia locale, o il motivo per cui non c'e'. */
@Immutable
class FluidCopiedFile(val source: FluidIncomingFile, val file: File?, val problem: FluidShareInProblem?) {
  val ok: Boolean get() = file != null && problem == null
  override fun toString(): String = "FluidCopiedFile(${source.name}, ${file?.length()} B, $problem)"
}

/**
 * Le copie degli arrivi stanno qui: di serie `cacheDir/fluid-share-in/<una cartella per arrivo>`.
 *
 * F8.88 (E-55) · Un'app può tenerle in una cartella sua (il `copiesIn` di [rememberFluidShareInState], per esempio nei
 * file privati): Android svuota la cache quando la memoria è quasi piena, anche prima di «Salva». Le funzioni con la
 * cartella ([newSession], [clean]) lavorano su quella; **la pulizia di una cartella dell'app la decide l'app**.
 */
object FluidShareInFiles {
  const val Folder: String = "fluid-share-in"

  fun root(context: Context): File = File(context.cacheDir, Folder)

  fun newSession(context: Context): File = newSession(root(context))

  /** F8.88 (E-55) · Una cartella d'arrivo nuova dentro [root], la cartella delle copie scelta dall'app. */
  fun newSession(root: File): File = File(sessionPath(root)).apply { mkdirs() }

  /** Il percorso di una cartella d'arrivo nuova, senza crearla (la crea la copia, fuori dal thread principale). */
  internal fun sessionPath(context: Context): String = sessionPath(root(context))

  internal fun sessionPath(root: File): String = File(root, UUID.randomUUID().toString().take(12)).path

  /** Toglie gli arrivi piu' vecchi di [olderThanMillis] che l'app non ha spostato. Fuori dal thread principale. */
  fun clean(context: Context, olderThanMillis: Long = 24L * 60 * 60 * 1000, now: Long = System.currentTimeMillis()) {
    clean(root(context), olderThanMillis, now)
  }

  /**
   * F8.88 (E-55) · Lo stesso in una cartella delle copie dell'app ([root]): toglie le cartelle d'arrivo più vecchie di
   * [olderThanMillis]. L'engine non la chiama mai da solo: un'app che tiene i file arrivati e non salvati per 30 giorni
   * la chiama coi suoi 30 giorni, quando vuole (all'avvio, in un lavoro periodico). Fuori dal thread principale.
   */
  fun clean(root: File, olderThanMillis: Long, now: Long = System.currentTimeMillis()) {
    root.listFiles()?.forEach { if (now - it.lastModified() > olderThanMillis) it.deleteRecursively() }
  }

  /**
   * F8.100 (E-74) · Le copie **complete** della cartella d'arrivo [folder], nell'ordine della lista arrivata: quelle che
   * l'indice dell'engine registra e che ci sono ancora, col peso di quando sono state verificate. Sono le stesse che lo
   * stato riprende dopo una morte del processo. Una copia che l'app ha spostato o rinominato non c'è più. Non scrive
   * niente; fuori dal thread principale.
   *
   * Nella cartella ci sono anche i file dell'engine, che cominciano col punto: l'indice (`.fluid-share-in-index`) e i pezzi
   * di una copia in corso (`.fluid-share-in-part-…`). Non sono copie; un file visibile scritto dall'engine è sempre una
   * copia completa.
   */
  fun completeCopies(folder: File): List<File> = fluidIndexedCopies(folder)
}

/** F8.88 (E-56) · Com'è andato «Riprova» per un file scartato con «non si legge». */
enum class FluidShareInRetryOutcome {
  /** Arrivato adesso: la copia c'è. */
  Copied,

  /**
   * Il permesso di leggere il file non c'è più (l'altra app lo ha tolto, o l'attività che lo aveva ricevuto si è chiusa):
   * nessun «Riprova» lo riporta, solo una condivisione nuova dall'altra app.
   */
  PermissionGone,

  /** Ancora non si legge (l'altra app non risponde, un errore di lettura): si può riprovare più tardi. */
  StillUnreadable,

  /** Letto, ma la politica lo ferma (il peso vero oltre il tetto): il motivo è in `copy.problem`. */
  NotAccepted,
}

/** F8.88 (E-56) · Un file ricopiato: la copia nuova (o il motivo, come in [FluidCopiedFile]) e com'è andata. */
@Immutable
class FluidShareInRetried(val copy: FluidCopiedFile, val outcome: FluidShareInRetryOutcome) {
  override fun toString(): String = "FluidShareInRetried(${copy.source.name}, $outcome)"
}

/**
 * F8.88 (E-56) · L'esito di «Riprova»: [copies] è la lista intera dopo il tentativo (nello stesso ordine, coi file
 * arrivati al posto di quelli scartati), [retried] i soli file riprovati. Vuota se non c'era niente da riprovare.
 */
@Immutable
class FluidShareInRetry(val copies: List<FluidCopiedFile>, val retried: List<FluidShareInRetried>) {
  /** I file arrivati adesso. */
  val recovered: List<FluidCopiedFile> get() = retried.filter { it.outcome == FluidShareInRetryOutcome.Copied }.map { it.copy }

  /** I file il cui permesso non c'è più: vanno condivisi di nuovo dall'altra app. */
  val permissionGone: List<FluidIncomingFile> get() = retried.filter { it.outcome == FluidShareInRetryOutcome.PermissionGone }.map { it.copy.source }

  /** Vero se non c'era niente da riprovare (o se l'arrivo era occupato: una copia o un salvataggio in corso). */
  val nothingToRetry: Boolean get() = retried.isEmpty()
}

/**
 * Copia [files] in [into], uno alla volta, su `Dispatchers.IO` (mai sul thread principale).
 *
 * - **Prima** scarta cio' che la [policy] non accetta: il tipo, il numero, il peso dichiarato oltre il tetto.
 * - **Durante** conta i byte: un file che dice di pesare poco (o non lo dice) e supera il tetto si ferma li', e la
 *   copia a meta' si cancella. Lo stesso per il totale.
 * - Un file che non si legge (permesso scaduto, app che non risponde, un provider guasto che lancia un'eccezione
 *   qualsiasi) diventa [FluidShareInProblem.Unreadable]; gli altri continuano.
 * - Un Uri insicuro (non `content://`, o dell'app stessa e non fidato) non si apre mai: [FluidShareInProblem.UnsafeUri].
 *   F8.88 (E-57): nemmeno uno che chi ha condiviso non poteva farci leggere ([FluidIncomingFile.notGranted]).
 * - F8.88 (E-58) · Un flusso che finisce **prima del peso dichiarato** (dall'altra app o dal descrittore) è «non si
 *   legge»: un file a metà non si tiene. Un errore che l'altra app segnala chiudendo il descrittore
 *   (`ParcelFileDescriptor.checkError`) pure. I nomi stanno nei 255 byte di Android (UTF-8), estensione e «(2)» compresi.
 * - F8.88 (E-59) · Lo spazio libero si guarda prima di ogni file e durante, ogni 8 MB
 *   (`StorageManager.getAllocatableBytes`, con 64 MB di margine): quando finisce il file a metà si toglie e diventa
 *   [FluidShareInProblem.NoSpace]. Un flusso senza fine non riempie più il telefono fino ai tetti. F8.100 (E-75): e a
 *   fine copia, anche per un file piccolo di peso ignoto; zero da `getAllocatableBytes` vuol dire «disco pieno».
 * - F8.100 (E-74) · **Una copia completa non si perde.** Ogni copia nasce in un pezzo nascosto della cartella e prende il
 *   suo nome solo dopo la verifica (il flusso finito senza errori, il peso dichiarato, lo spazio, i byte sul disco), con
 *   una rinomina atomica registrata nell'indice della cartella. Un tentativo che non va a buon fine toglie solo il suo
 *   pezzo. Un file già completo in [into] (lo stesso Uri, allo stesso posto della lista: un tentativo di prima, anche
 *   prima di una morte del processo) si riprende com'è, senza riaprire l'altra app. Una copia nuova non prende mai il nome
 *   di un file che c'è già. [FluidShareInFiles.completeCopies] dice quali sono complete.
 * - [onProgress] arriva dal thread della copia, al piu' ogni 256 KB e alla fine di ogni file.
 */
suspend fun FluidShareIn.copy(
  context: Context,
  files: List<FluidIncomingFile>,
  policy: FluidShareInPolicy,
  into: File = FluidShareInFiles.newSession(context),
  onProgress: (FluidShareInProgress) -> Unit = {},
): List<FluidCopiedFile> = withContext(Dispatchers.IO) {
  fluidCopyIncoming(FluidCopyIo.of(context, into), files, policy, into, onProgress, fluidUnsafeUri(context, policy))
}

/**
 * F8.88 (E-56) · Ricopia i file di [copies] scartati con «non si legge» ([FluidShareInProblem.Unreadable]), nella
 * cartella dell'arrivo [into], finché il permesso dell'altra app vale ancora (di solito: finché l'attività che ha
 * ricevuto è aperta). Gli altri motivi (tipo, peso dichiarato, numero, Uri insicuro, spazio) non cambiano riprovando e
 * restano.
 *
 * Non lancia per un file che non si legge: un permesso che non c'è più (`SecurityException`) diventa
 * [FluidShareInRetryOutcome.PermissionGone], un altro errore [FluidShareInRetryOutcome.StillUnreadable]. I tetti della
 * [policy] e lo spazio libero contano anche i file già arrivati. Su `Dispatchers.IO`; [onProgress] come in [copy], coi
 * soli file riprovati. F8.100 (E-74): come [copy], la copia nuova nasce in un pezzo e non tocca mai le copie complete.
 */
suspend fun FluidShareIn.retry(
  context: Context,
  copies: List<FluidCopiedFile>,
  policy: FluidShareInPolicy,
  into: File,
  onProgress: (FluidShareInProgress) -> Unit = {},
): FluidShareInRetry = withContext(Dispatchers.IO) {
  fluidRetryIncoming(FluidCopyIo.of(context, into), copies, policy, into, onProgress, fluidUnsafeUri(context, policy))
}

internal const val FluidShareInProgressStep: Long = 256L * 1024

/**
 * F8.88 (E-59) · Lo spazio che resta sempre libero sul telefono, di serie: sotto, la copia si ferma. A giudizio, 3 dicembre
 * 2026. F8.97 (E-69): l'app lo cambia con [FluidShareInPolicy.minFreeBytes].
 */
const val FluidShareInFreeMarginBytes: Long = 64L * 1024 * 1024

/** F8.88 (E-59) · Ogni quanti byte scritti si riguarda lo spazio libero. */
internal const val FluidShareInSpaceCheckStep: Long = 8L * 1024 * 1024

/** F8.88 (E-58) · Il tetto di Android per un nome di file: 255 byte in UTF-8. */
internal const val FluidShareInNameMaxBytes: Int = 255

/** F8.88 (E-58) · Lo spazio tenuto per « (2)» … « (99999)» quando un nome c'è già. */
internal const val FluidShareInSuffixReserveBytes: Int = 8

/**
 * F8.88 (E-58) · Un flusso aperto su un arrivo: i byte, la lunghezza che dice il descrittore (null se non la dice) e il
 * controllo, alla fine, degli errori che l'altra app ha segnalato chiudendo il descrittore.
 */
internal class FluidIncomingStream(val input: java.io.InputStream, val declaredLength: Long?, val checkError: () -> Unit)

/**
 * F8.88 (E-58, E-59) · Dove la copia apre gli arrivi, quanto spazio vede e (F8.97, E-69) come crea il file della copia: il
 * `ContentResolver`, lo `StorageManager` e il disco, o dei finti nelle prove. F8.100 (E-74): [create] crea ogni file che la
 * copia scrive, i pezzi e il temporaneo dell'indice.
 */
internal class FluidCopyIo(
  val open: (android.net.Uri) -> FluidIncomingStream,
  val space: () -> Long,
  val create: (File) -> java.io.OutputStream = { java.io.FileOutputStream(it) },
) {
  companion object {
    fun of(context: Context, into: File): FluidCopyIo =
      FluidCopyIo({ fluidOpenIncoming(context.contentResolver, it) }, { fluidFreeBytes(context, into) })

    /** Solo il `ContentResolver`, con lo spazio che non finisce mai: per le prove della copia. */
    fun of(resolver: ContentResolver): FluidCopyIo = FluidCopyIo({ fluidOpenIncoming(resolver, it) }, { Long.MAX_VALUE })
  }
}

/**
 * F8.88 (E-58) · Apre [uri] col descrittore: `openAssetFileDescriptor` è quello che `openInputStream` fa dentro, e in più
 * dà la lunghezza dichiarata e il `ParcelFileDescriptor` per `checkError`.
 */
internal fun fluidOpenIncoming(resolver: ContentResolver, uri: android.net.Uri): FluidIncomingStream {
  val descriptor = resolver.openAssetFileDescriptor(uri, "r") ?: throw IOException("Nessun descrittore")
  val input = try {
    descriptor.createInputStream()
  } catch (e: IOException) {
    runCatching { descriptor.close() }
    throw e
  }
  val length = descriptor.length.takeIf { it >= 0 }
  return FluidIncomingStream(input, length) { descriptor.parcelFileDescriptor.checkError() }
}

/**
 * F8.97 (E-69) · Lo spazio **vero** dove sta [dir]: il minimo fra `StorageManager.getAllocatableBytes` e lo spazio usabile
 * della cartella ([fluidRealFreeBytes]). F8.100 (E-75): uno zero di `getAllocatableBytes` conta (il disco pieno).
 *
 * Perché il minimo e non `StorageManager.allocateBytes(fd, n)`. `getAllocatableBytes` conta anche la cache delle altre
 * app, che Android libera solo quando qualcuno la chiede con `allocateBytes`: con molta cache la copia credeva di avere
 * spazio e scriveva fino al disco pieno. `allocateBytes(fd, n)` la libererebbe davvero, ma dà al file la lunghezza `n`
 * (`posix_fallocate`): a blocchi, una copia che si ferma o un flusso più corto del previsto lascerebbero in fondo al file
 * byte vuoti da tagliare, e sui dischi che non lo sanno fare (FAT di una SD, FUSE) lancia. Il minimo non tocca il file e
 * non può sbagliare per eccesso: al più rifiuta una copia che ci starebbe dopo che Android ha svuotato le cache, e lo dice
 * con «spazio finito».
 */
internal fun fluidFreeBytes(context: Context, dir: File): Long {
  dir.mkdirs()
  val allocatable = runCatching {
    val storage = context.getSystemService(android.os.storage.StorageManager::class.java)
    storage.getAllocatableBytes(storage.getUuidForPath(dir))
  }.getOrNull()
  return fluidRealFreeBytes(allocatable, dir.usableSpace)
}

/** F8.97 (E-69) · Il minimo fra [allocatable] (se lo `StorageManager` ha risposto con un numero vero) e [usable]. Pura. */
internal fun fluidRealFreeBytes(allocatable: Long?, usable: Long): Long =
  // F8.100 (E-75) · Zero è una misura vera (il disco pieno, sotto la soglia di Android): conta. Solo un numero negativo o
  // nessuna risposta lasciano lo spazio usabile.
  if (allocatable == null || allocatable < 0) usable else minOf(allocatable, usable)

internal suspend fun fluidCopyIncoming(
  io: FluidCopyIo,
  files: List<FluidIncomingFile>,
  policy: FluidShareInPolicy,
  into: File,
  onProgress: (FluidShareInProgress) -> Unit,
  unsafe: (android.net.Uri) -> Boolean = { false },
): List<FluidCopiedFile> {
  into.mkdirs()
  // F8.100 (E-74) · Una pubblicazione interrotta da una morte si finisce, i pezzi a metà si tolgono.
  fluidOpenSessionSafely(io, into)
  val declaredTotal = files.take(policy.maxFiles).mapNotNull { it.sizeBytes }.takeIf { it.size == minOf(files.size, policy.maxFiles) }?.sum()
  var copied = 0L
  return files.mapIndexed { index, file ->
    coroutineContext.ensureActive()
    val attempt = fluidCopyOne(io, file, index, index, files.size, policy, into, copied, declaredTotal, onProgress, unsafe)
    copied += attempt.written
    attempt.copy
  }
}

/**
 * F8.100 (E-74) · [fluidOpenSession] sotto il lucchetto di [into], senza cancellazione. Un errore del disco qui non ferma la
 * copia: si va avanti senza riprendere (e senza togliere niente).
 */
private suspend fun fluidOpenSessionSafely(io: FluidCopyIo, into: File) {
  withContext(NonCancellable) {
    fluidSessionLock(into).withLock {
      try {
        fluidOpenSession(into, io.create)
      } catch (_: IOException) {
      } catch (_: RuntimeException) {
      }
    }
  }
}

/**
 * F8.88 (E-56) · Il tentativo su un file: la copia (o il motivo), i byte che ora contano nel totale, e se a fermarlo è
 * stato il permesso ([denied], una `SecurityException`).
 */
internal class FluidCopyAttempt(val copy: FluidCopiedFile, val written: Long, val denied: Boolean)

/**
 * La copia di un file solo, con gli stessi controlli di sempre. [index] è la sua posizione fra gli arrivi (il tetto del
 * numero, il nome «arrivo-N»); [step] e [count] quelli dell'avanzamento.
 */
private suspend fun fluidCopyOne(
  io: FluidCopyIo,
  file: FluidIncomingFile,
  index: Int,
  step: Int,
  count: Int,
  policy: FluidShareInPolicy,
  into: File,
  copied: Long,
  declaredTotal: Long?,
  onProgress: (FluidShareInProgress) -> Unit,
  unsafe: (android.net.Uri) -> Boolean,
): FluidCopyAttempt {
  val problem = when {
    file.notGranted || unsafe(file.uri) -> FluidShareInProblem.UnsafeUri
    index >= policy.maxFiles -> FluidShareInProblem.TooMany
    !policy.accepts(file.mimeType) -> FluidShareInProblem.TypeNotAccepted
    (file.sizeBytes ?: 0) > policy.maxFileBytes -> FluidShareInProblem.TooLarge
    copied + (file.sizeBytes ?: 0) > policy.maxTotalBytes -> FluidShareInProblem.TooLarge
    else -> null
  }
  if (problem != null) return FluidCopyAttempt(FluidCopiedFile(file, null, problem), 0L, denied = false)
  val uri = file.uri.toString()
  val lock = fluidSessionLock(into)
  // F8.100 (E-74) · Già completo in questa cartella (un tentativo di prima, anche prima di una morte del processo): si
  // riprende com'è, senza riaprire l'altra app. I tetti contano anche lui; un tetto che ora lo ferma non lo toglie.
  val kept = withContext(NonCancellable) { lock.withLock { runCatching { fluidCompleteCopy(into, index, uri) }.getOrNull() } }
  if (kept != null) {
    val bytes = kept.length()
    if (bytes > policy.maxFileBytes || copied + bytes > policy.maxTotalBytes) {
      return FluidCopyAttempt(FluidCopiedFile(file, null, FluidShareInProblem.TooLarge), 0L, denied = false)
    }
    onProgress(FluidShareInProgress(copied + bytes, declaredTotal, step, count))
    return FluidCopyAttempt(FluidCopiedFile(file, kept, null), bytes, denied = false)
  }
  // E-59 · Il peso dichiarato non ci sta, col margine: non si apre nemmeno.
  if (fluidSpaceLeft(io) - (file.sizeBytes ?: 0) < policy.minFreeBytes) {
    return FluidCopyAttempt(FluidCopiedFile(file, null, FluidShareInProblem.NoSpace), 0L, denied = false)
  }
  // F8.100 (E-74) · La copia nasce in un pezzo nascosto, mai sul nome finale: un tentativo che non va a buon fine toglie
  // solo il suo pezzo, e una copia completa di prima resta intatta.
  val part = fluidNewPart(into)
  var target: File? = null
  var written = 0L
  var lastReport = 0L
  var lastSpaceCheck = 0L
  var denied = false
  val result = try {
    val opened = io.open(file.uri)
    opened.input.use { stream ->
      // E-69 · Anche la creazione del file (e l'apertura dell'uscita) può dire «disco pieno».
      val output = try {
        io.create(part)
      } catch (e: IOException) {
        if (fluidIsNoSpace(e)) throw FluidNoSpace() else throw e
      }
      output.use { out ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          coroutineContext.ensureActive()
          val n = stream.read(buffer)
          if (n < 0) break
          written += n
          if (written > policy.maxFileBytes || copied + written > policy.maxTotalBytes) throw FluidTooLarge()
          // E-59 · A blocchi, lo spazio: sotto il margine ci si ferma prima di scrivere.
          if (written - lastSpaceCheck >= FluidShareInSpaceCheckStep) {
            lastSpaceCheck = written
            if (fluidSpaceLeft(io) - n < policy.minFreeBytes) throw FluidNoSpace()
          }
          try {
            out.write(buffer, 0, n)
          } catch (e: IOException) {
            if (fluidIsNoSpace(e)) throw FluidNoSpace() else throw e
          }
          if (written - lastReport >= FluidShareInProgressStep) {
            lastReport = written
            onProgress(FluidShareInProgress(copied + written, declaredTotal, step, count))
          }
        }
        try {
          out.flush()
          // F8.100 (E-74) · I byte sul disco prima della pubblicazione: dopo una morte, una copia pubblicata è intera.
          (out as? java.io.FileOutputStream)?.fd?.sync()
        } catch (e: IOException) {
          if (fluidIsNoSpace(e)) throw FluidNoSpace() else throw e
        }
      }
      // E-58 · L'errore che l'altra app ha segnalato chiudendo il descrittore arriva qui, come «non si legge».
      opened.checkError()
      // E-58 · Finito prima del peso dichiarato: un file a metà, non arrivato.
      if (listOfNotNull(file.sizeBytes, opened.declaredLength).any { written < it }) throw IOException("Flusso troncato: $written byte")
      // F8.100 (E-74) · Il pezzo sul disco ha tutti i byte letti.
      if (part.length() != written) throw IOException("Pezzo di ${part.length()} byte su $written")
      // F8.100 (E-75) · Il margine si ricontrolla a fine copia: anche un flusso di peso ignoto sotto gli 8 MiB (dove il
      // controllo a blocchi non arriva), e lo spazio sceso dopo l'ultimo controllo.
      if (fluidSpaceLeft(io) < policy.minFreeBytes) throw FluidNoSpace()
    }
    // F8.100 (E-74) · Verificato: si pubblica (la voce nell'indice, la rinomina atomica, la voce completa), senza
    // cancellazione, sotto il lucchetto della cartella.
    target = withContext(NonCancellable) {
      lock.withLock { fluidPublish(into, part, index, uri, fluidIncomingName(file, index), written, io.create) }
    }
    null
  } catch (_: FluidTooLarge) {
    FluidShareInProblem.TooLarge
  } catch (_: FluidNoSpace) {
    FluidShareInProblem.NoSpace
  } catch (_: SecurityException) {
    denied = true
    FluidShareInProblem.Unreadable
  } catch (e: IOException) {
    // E-69 · `ENOSPC` dovunque arrivi (la chiusura dell'uscita, un errore incartato) è «spazio finito», non «non si legge».
    if (fluidIsNoSpace(e)) FluidShareInProblem.NoSpace else FluidShareInProblem.Unreadable
  } catch (_: IllegalArgumentException) {
    FluidShareInProblem.Unreadable
  } catch (c: CancellationException) {
    part.delete()
    fluidReleasePart(part)
    throw c
  } catch (_: RuntimeException) {
    // R2 · Un provider di un'altra app puo' lanciare qualsiasi eccezione che passa il Binder (IllegalStateException,
    // NullPointerException, UnsupportedOperationException…): un arrivo rotto non butta gli altri.
    FluidShareInProblem.Unreadable
  } catch (t: Throwable) {
    part.delete()
    fluidReleasePart(part)
    throw t
  }
  // F8.100 (E-74) · Si toglie solo il pezzo (dopo la pubblicazione non c'è più): mai il nome finale.
  part.delete()
  fluidReleasePart(part)
  val published = target
  return if (result != null || published == null) {
    FluidCopyAttempt(FluidCopiedFile(file, null, result ?: FluidShareInProblem.Unreadable), 0L, denied)
  } else {
    onProgress(FluidShareInProgress(copied + written, declaredTotal, step, count))
    FluidCopyAttempt(FluidCopiedFile(file, published, null), published.length(), denied = false)
  }
}

/** F8.88 (E-59) · Lo spazio che resta; se lo `StorageManager` lancia, si va avanti come prima (si conta sull'errore di scrittura). */
private fun fluidSpaceLeft(io: FluidCopyIo): Long = runCatching { io.space() }.getOrDefault(Long.MAX_VALUE)

/** F8.88 (E-59) · Vero per un errore di scrittura «disco pieno» (`ENOSPC`, o `EDQUOT` della quota). */
internal fun fluidIsNoSpace(error: Throwable): Boolean {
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

private class FluidNoSpace : RuntimeException()

/**
 * F8.88 (E-56) · [FluidShareIn.retry] senza il `Context`. [skip] tiene fuori i file che non vale la pena riprovare (lo
 * stato ci mette quelli il cui permesso non c'è più).
 */
internal suspend fun fluidRetryIncoming(
  io: FluidCopyIo,
  copies: List<FluidCopiedFile>,
  policy: FluidShareInPolicy,
  into: File,
  onProgress: (FluidShareInProgress) -> Unit,
  unsafe: (android.net.Uri) -> Boolean = { false },
  skip: (FluidIncomingFile) -> Boolean = { false },
): FluidShareInRetry {
  val targets = copies.withIndex().filter { (_, c) -> c.problem == FluidShareInProblem.Unreadable && !skip(c.source) }
  if (targets.isEmpty()) return FluidShareInRetry(copies, emptyList())
  into.mkdirs()
  // F8.100 (E-74) · Come la copia: la cartella si riprende, e la copia nuova nasce in un pezzo e non prende mai il nome
  // di un file che c'è già.
  fluidOpenSessionSafely(io, into)
  var copied = copies.sumOf { c -> if (c.ok) c.file!!.length() else 0L }
  val declared = targets.mapNotNull { it.value.source.sizeBytes }.takeIf { it.size == targets.size }?.sum()?.let { copied + it }
  val out = copies.toMutableList()
  val retried = ArrayList<FluidShareInRetried>(targets.size)
  targets.forEachIndexed { step, (index, old) ->
    coroutineContext.ensureActive()
    val attempt = fluidCopyOne(io, old.source, index, step, targets.size, policy, into, copied, declared, onProgress, unsafe)
    copied += attempt.written
    out[index] = attempt.copy
    val outcome = when {
      attempt.copy.ok -> FluidShareInRetryOutcome.Copied
      attempt.denied -> FluidShareInRetryOutcome.PermissionGone
      attempt.copy.problem == FluidShareInProblem.Unreadable -> FluidShareInRetryOutcome.StillUnreadable
      else -> FluidShareInRetryOutcome.NotAccepted
    }
    retried += FluidShareInRetried(attempt.copy, outcome)
  }
  return FluidShareInRetry(out, retried)
}

private class FluidTooLarge : RuntimeException()

/**
 * F8.88 (E-54) · Il nome diviso in nome ed estensione («Pagella» e «.pdf»), per il campo del nome con l'estensione
 * protetta. Un nome senza un'estensione vera (niente punto, un punto in testa come `.gitignore` o in fondo, più di dieci
 * caratteri o uno spazio dopo il punto) resta intero, con l'estensione vuota: la regola del titolo dei visori. Pura.
 */
internal fun fluidSplitName(name: String): Pair<String, String> {
  val dot = name.lastIndexOf('.')
  if (dot <= 0 || dot == name.length - 1) return name to ""
  val extension = name.substring(dot + 1)
  if (extension.length > 10 || extension.any { it.isWhitespace() }) return name to ""
  return name.substring(0, dot) to name.substring(dot)
}

/** F8.88 (E-54) · Il nome scritto a mano ripulito come quello delle copie: niente `/ \ : * ? " < > |`, niente punti o spazi ai bordi. */
internal fun fluidCleanStem(stem: String): String =
  fluidCleanControls(stem).map { c -> if (c in "\\/:*?\"<>|") '_' else c }.joinToString("").trim().trim('.', ' ')

/**
 * F8.97 (E-72) · Vero per un carattere che in un nome non si deve vedere né scrivere: i caratteri di controllo (C0, DEL, C1)
 * e quelli che cambiano la direzione del testo (U+061C, U+200E, U+200F, U+202A…U+202E, U+2066…U+2069) o vanno a capo
 * (U+2028, U+2029). Con uno di questi «fattura‮fdp.exe» si legge «fatturaexe.pdf». Restano i caratteri invisibili che
 * servono alle emoji (U+200D) e alle lingue.
 */
internal fun fluidIsHiddenNameChar(c: Char): Boolean {
  val code = c.code
  return code < 32 || code in 0x7F..0x9F || code == 0x061C || code == 0x200E || code == 0x200F ||
    code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x2028 || code == 0x2029
}

/** F8.97 (E-72) · [text] con i caratteri di [fluidIsHiddenNameChar] al posto di `_`: la ripulitura dei nomi delle copie e di quelli mostrati. */
internal fun fluidCleanControls(text: String): String =
  if (text.none(::fluidIsHiddenNameChar)) text else text.map { c -> if (fluidIsHiddenNameChar(c)) '_' else c }.joinToString("")

/** F8.97 (E-72) · Il nome di un arrivo come si mostra (nella riga «Non arrivati», sulla tessera, a TalkBack): ripulito come le copie. */
internal fun fluidDisplayName(name: String?): String = name?.let(::fluidCleanControls)?.takeIf { it.isNotBlank() } ?: "?"

/** Il nome della copia: quello dell'altra app ripulito, o «arrivo-N» con l'estensione del tipo. */
internal fun fluidIncomingName(file: FluidIncomingFile, index: Int): String {
  val raw = file.name?.substringAfterLast('/')?.substringAfterLast('\\')?.trim().orEmpty()
  // F8.97 (E-72) · Anche i caratteri di direzione del testo e i controlli C1, non solo quelli sotto lo spazio.
  val clean = fluidCleanControls(raw).map { c -> if (c in "\\/:*?\"<>|") '_' else c }.joinToString("").trim('.', ' ')
  // E-58 · Nei 255 byte di Android, col posto per « (2)».
  if (clean.isNotEmpty()) return fluidFitName(clean, FluidShareInNameMaxBytes - FluidShareInSuffixReserveBytes)
  val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(file.mimeType ?: "")?.let { ".$it" }.orEmpty()
  return "arrivo-${index + 1}$ext"
}

/** [name], o «nome (2).ext» se c'e' gia'. */
internal fun fluidUniqueName(name: String, used: MutableSet<String>): String {
  if (used.add(name.lowercase(Locale.ROOT))) return name
  val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
  val stem = name.substring(0, dot)
  val extension = name.substring(dot)
  var n = 2
  while (true) {
    val suffix = " ($n)"
    // E-58 · Il nome col suffisso resta nei 255 byte: se serve, si accorcia la parte prima.
    val room = FluidShareInNameMaxBytes - fluidUtf8Bytes(suffix) - fluidUtf8Bytes(extension)
    val candidate = fluidCutUtf8(stem, room) + suffix + extension
    if (used.add(candidate.lowercase(Locale.ROOT))) return candidate
    n++
  }
}

/** F8.88 (E-58) · I byte di [text] in UTF-8. */
internal fun fluidUtf8Bytes(text: String): Int = text.toByteArray(Charsets.UTF_8).size

/** F8.88 (E-58) · [text] accorciato a [maxBytes] byte UTF-8, senza spezzare un carattere (le coppie surrogate restano intere). */
internal fun fluidCutUtf8(text: String, maxBytes: Int): String {
  if (maxBytes <= 0) return ""
  if (fluidUtf8Bytes(text) <= maxBytes) return text
  var bytes = 0
  var end = 0
  while (end < text.length) {
    val codePoint = text.codePointAt(end)
    val size = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
    if (bytes + size > maxBytes) break
    bytes += size
    end += Character.charCount(codePoint)
  }
  return text.substring(0, end)
}

/**
 * F8.88 (E-58) · [name] nei [maxBytes] byte UTF-8, con l'estensione intera (quella vera, [fluidSplitName]): si accorcia
 * la parte prima, e un punto o uno spazio rimasti in fondo se ne vanno.
 */
internal fun fluidFitName(name: String, maxBytes: Int = FluidShareInNameMaxBytes): String {
  if (fluidUtf8Bytes(name) <= maxBytes) return name
  val (stem, extension) = fluidSplitName(name)
  val cut = fluidCutUtf8(stem, maxBytes - fluidUtf8Bytes(extension)).trimEnd('.', ' ')
  return if (cut.isEmpty()) fluidCutUtf8(name, maxBytes) else cut + extension
}
