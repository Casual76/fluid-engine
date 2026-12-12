package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

// F9.13 · Il file passa da un indirizzo usa e getta dell'app (§ 2.1 della bozza): un provider dell'engine non esportato,
// un gettone a caso per file, il permesso di sola lettura al solo pacchetto di PampAI, una lettura sola, chiusure attive.

/**
 * La **sorgente gia' aperta dall'app** di un file da mandare ad Aria: un flusso del suo provider, del NAS, di una voce di
 * un archivio, del testo estratto. L'engine la apre una volta sola, quando PampAI legge, e la chiude sempre.
 *
 * @property size il peso esatto, o null se non si sa (un file dentro uno ZIP, `OpenableColumns.SIZE` assente): allora il
 *   tetto lo applica PampAI durante la lettura (§ 5.3).
 * @property sensitive il file sta nella cartella sicura (22.4): l'engine rifiuta la sorgente prima di creare un
 *   indirizzo, e l'estrazione del testo anche.
 */
abstract class AiAssistFileSource {
  abstract val size: Long?
  open val sensitive: Boolean = false

  /** Il flusso dei byte. Si chiama al piu' una volta. */
  abstract fun open(): InputStream

  /** Chiude cio' che la sorgente tiene (il descrittore, la connessione al NAS). Si chiama sempre, una volta. */
  open fun close() {}

  companion object {
    /** Un flusso gia' aperto, col suo peso se si sa. */
    fun stream(stream: InputStream, size: Long?, sensitive: Boolean = false): AiAssistFileSource = object : AiAssistFileSource() {
      override val size: Long? = size
      override val sensitive: Boolean = sensitive
      override fun open(): InputStream = stream
      override fun close() { runCatching { stream.close() } }
    }

    /** Un descrittore gia' aperto (dal provider dell'app): il peso e' quello del descriptor, se lo dice. */
    fun descriptor(pfd: ParcelFileDescriptor, sensitive: Boolean = false): AiAssistFileSource = object : AiAssistFileSource() {
      override val size: Long? = pfd.statSize.takeIf { it >= 0 }
      override val sensitive: Boolean = sensitive
      override fun open(): InputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
      override fun close() { runCatching { pfd.close() } }
    }

    /** Byte in memoria (il testo estratto, una foto resa). */
    fun bytes(bytes: ByteArray, sensitive: Boolean = false): AiAssistFileSource = stream(ByteArrayInputStream(bytes), bytes.size.toLong(), sensitive)

    /** Il testo per Aria, in UTF-8 (la forma `text`). */
    fun text(text: String, sensitive: Boolean = false): AiAssistFileSource = bytes(text.toByteArray(Charsets.UTF_8), sensitive)
  }
}

/** Una sorgente rifiutata prima di creare l'indirizzo: la cartella sicura (`file_sensitive`). */
class AiAssistAttachmentRefused(val error: AiAssistError) : Exception(error.code)

/**
 * L'indirizzo usa e getta di un file (`content://<app>.ai.attach/f/<gettone>`), visto dall'app. Il gettone vive al piu'
 * finche' PampAI non ha letto tutto, o fino alla prima delle chiusure: [close] (la ricevuta `attachment received`,
 * Ferma, la revoca del sì, la fine della domanda) e [abort] (la rete di casa persa per un file del NAS). Le scadenze
 * (`fileOpenMillis`, `fileStallMillis`, `fileTransferMillis`) lo chiudono da sole. Dopo una chiusura nessuno lo riapre.
 */
class AiAssistAttachmentHandle internal constructor(private val registry: AiAssistAttachmentRegistry, internal val token: String, val uri: String) {
  enum class State { Offered, Reading, Delivered, Closed, Failed }

  val state: State get() = registry.state(token)

  /** I byte mandati finora. */
  val bytes: Long get() = registry.bytes(token)

  /** L'impronta SHA-256 dei byte mandati, a trasferimento finito; null prima. */
  val sha256: String? get() = registry.digest(token)

  /** Chiude subito: il tubo (con un errore se PampAI sta leggendo), la sorgente, il permesso, il gettone. */
  fun close() = registry.close(token, error = null)

  /** Come [close], con un errore per chi legge: la sorgente non c'e' piu' (il NAS fuori casa). */
  fun abort() = registry.close(token, error = "aborted")

  /** L'indirizzo non va mai nei log (SEC-35). */
  override fun toString(): String = "AiAssistAttachmentHandle(state=$state)"
}

/** Il tubo verso chi legge, dal lato di chi scrive: si finisce bene ([finish]) o con un errore ([fail]). */
internal interface AiAssistAttachmentPipe {
  val sink: OutputStream
  fun finish()
  fun fail(message: String)
}

/**
 * Il cuore del provider, senza Android: i gettoni (solo in memoria, spariscono col processo), l'uid di chi puo' leggere,
 * una lettura sola, i tempi, la copia verso il tubo con il conto dei byte, l'impronta e il tetto del peso dichiarato.
 *
 * @param grant / [revoke] il permesso di sola lettura per un pacchetto (Android: `grantUriPermission`, `revokeUriPermission`).
 * @param schedule fa partire un lavoro dopo tanti millisecondi; torna come annullarlo.
 * @param run fa girare la copia (un filo a parte su Android).
 */
internal class AiAssistAttachmentRegistry(
  private val authority: String,
  private val limits: AiAssistLimits = AiAssistLimits(),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val grant: (packageName: String, uri: String) -> Unit = { _, _ -> },
  private val revoke: (packageName: String, uri: String) -> Unit = { _, _ -> },
  private val schedule: (delayMillis: Long, task: () -> Unit) -> (() -> Unit),
  private val run: (() -> Unit) -> Unit = { Thread(it, "fluid-ai-attach").apply { isDaemon = true }.start() },
  private val random: SecureRandom = SecureRandom(),
) {
  private val lock = Any()
  private val entries = HashMap<String, Entry>()

  private class Entry(
    val source: AiAssistFileSource,
    val readerPackage: String,
    val readerUid: Int,
    val uri: String,
    val size: Long?,
    val transferMillis: Long,
  ) {
    var state = AiAssistAttachmentHandle.State.Offered
    var bytes = 0L
    var digest: String? = null
    var lastProgress = 0L
    var startedAt = 0L
    var pipe: AiAssistAttachmentPipe? = null
    var timers = ArrayList<() -> Unit>()
    var sourceClosed = false
  }

  /**
   * Crea il gettone e l'indirizzo per [source], lo lega a chi puo' leggere ([readerPackage], [readerUid]) e concede
   * il permesso. Rifiuta una sorgente della cartella sicura (`file_sensitive`), senza creare niente.
   *
   * F8.64: [openMillis] e [transferMillis] sono i tempi di questo indirizzo (di serie quelli dei file); l'audio di una
   * dettatura usa il passo del trasferimento (60 s) per tutti e due.
   */
  fun offer(
    source: AiAssistFileSource,
    readerPackage: String,
    readerUid: Int,
    openMillis: Long = limits.fileOpenMillis,
    transferMillis: Long = limits.fileTransferMillis,
  ): AiAssistAttachmentHandle {
    if (source.sensitive) {
      source.close()
      throw AiAssistAttachmentRefused(AiAssistError(AiAssistError.FileSensitive))
    }
    val bytes = ByteArray(16).also { random.nextBytes(it) }
    val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    val uri = "content://$authority/f/$token"
    val entry = Entry(source, readerPackage, readerUid, uri, source.size, transferMillis)
    synchronized(lock) { entries[token] = entry }
    grant(readerPackage, uri)
    // Il tempo per aprire l'indirizzo parte dal permesso.
    val cancel = schedule(openMillis) {
      val expired = synchronized(lock) { entries[token]?.state == AiAssistAttachmentHandle.State.Offered }
      if (expired) close(token, error = "expired")
    }
    synchronized(lock) { entries[token]?.timers?.add(cancel) }
    return AiAssistAttachmentHandle(this, token, uri)
  }

  /** Il gettone di un indirizzo `content://<autorita'>/f/<gettone>`; null se l'indirizzo non e' di questa forma. */
  fun tokenOf(uri: String): String? {
    val prefix = "content://$authority/f/"
    if (!uri.startsWith(prefix)) return null
    return uri.removePrefix(prefix).takeIf { it.matches(TokenShape) }
  }

  /**
   * PampAI apre l'indirizzo: il gettone dev'essere vivo, **mai aperto prima**, e chi chiama dev'essere l'uid legato al
   * gettone. Poi parte la copia sul tubo che [pipe] crea; torna quello che [pipe] da' per chi legge.
   */
  fun <R> open(token: String, callingUid: Int, pipe: () -> Pair<R, AiAssistAttachmentPipe>): R {
    val entry: Entry
    synchronized(lock) {
      entry = entries[token] ?: throw FileNotFoundException("indirizzo sconosciuto o chiuso")
      if (callingUid != entry.readerUid) throw SecurityException("solo PampAI legge questo indirizzo")
      if (entry.state != AiAssistAttachmentHandle.State.Offered) throw FileNotFoundException("indirizzo gia' aperto")
      entry.state = AiAssistAttachmentHandle.State.Reading
      entry.startedAt = clock()
      entry.lastProgress = entry.startedAt
    }
    val (forReader, out) = try {
      pipe()
    } catch (e: Exception) {
      close(token, error = "pipe")
      throw FileNotFoundException("tubo non creato")
    }
    synchronized(lock) { entry.pipe = out }
    // Fermo per troppo, o troppo lungo in tutto: si chiude con un errore che arriva a chi legge (`checkError`).
    val stall = schedule(limits.fileStallMillis) { watchStall(token) }
    val total = schedule(entry.transferMillis) { close(token, error = "transfer_timeout") }
    synchronized(lock) { entry.timers += stall; entry.timers += total }
    run { copy(token, entry, out) }
    return forReader
  }

  private fun watchStall(token: String) {
    val (stalled, wait) = synchronized(lock) {
      val e = entries[token] ?: return
      if (e.state != AiAssistAttachmentHandle.State.Reading) return
      val idle = clock() - e.lastProgress
      (idle >= limits.fileStallMillis) to (limits.fileStallMillis - idle)
    }
    if (stalled) {
      close(token, error = "stalled")
    } else {
      val again = schedule(wait.coerceAtLeast(1L)) { watchStall(token) }
      synchronized(lock) { entries[token]?.timers?.add(again) }
    }
  }

  private fun copy(token: String, entry: Entry, pipe: AiAssistAttachmentPipe) {
    val digest = MessageDigest.getInstance("SHA-256")
    var error: String? = null
    try {
      val input = entry.source.open()
      val buffer = ByteArray(BufferBytes)
      val size = entry.size
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        val sent = synchronized(lock) { entry.bytes }
        // Mai un byte oltre il peso dichiarato: il resto vuol dire che il file e' cambiato.
        val room = if (size != null) (size - sent).coerceAtLeast(0L) else Long.MAX_VALUE
        val chunk = minOf(read.toLong(), room).toInt()
        if (chunk > 0) {
          pipe.sink.write(buffer, 0, chunk)
          digest.update(buffer, 0, chunk)
        }
        val stop = synchronized(lock) {
          entry.bytes += chunk
          entry.lastProgress = clock()
          entry.state != AiAssistAttachmentHandle.State.Reading
        }
        if (stop) return
        if (chunk < read) { error = AiAssistError.FileChanged; break }
      }
      if (error == null && size != null && synchronized(lock) { entry.bytes } != size) error = AiAssistError.FileChanged
      pipe.sink.flush()
    } catch (e: IOException) {
      // PampAI ha chiuso il suo lato (un tetto, Ferma) o la sorgente si e' rotta.
      error = "io"
    } catch (e: Exception) {
      error = "source"
    }
    if (error == null) {
      val stillReading = synchronized(lock) {
        if (entry.state != AiAssistAttachmentHandle.State.Reading) false else {
          entry.digest = digest.digest().joinToString("") { "%02x".format(it) }
          entry.state = AiAssistAttachmentHandle.State.Delivered
          true
        }
      }
      if (stillReading) runCatching { pipe.finish() }
      // Letto tutto: il gettone non serve piu', l'indirizzo si chiude subito.
      release(token, keepState = true)
    } else {
      close(token, error)
    }
  }

  /** Chiude tutto: il tubo (con [error] se non e' gia' finito), la sorgente, i tempi, il permesso, il gettone. */
  fun close(token: String, error: String?) {
    val entry: Entry
    val pipe: AiAssistAttachmentPipe?
    synchronized(lock) {
      entry = entries[token] ?: return
      pipe = entry.pipe.takeIf { entry.state == AiAssistAttachmentHandle.State.Reading }
      if (entry.state == AiAssistAttachmentHandle.State.Offered || entry.state == AiAssistAttachmentHandle.State.Reading) {
        entry.state = if (error == null) AiAssistAttachmentHandle.State.Closed else AiAssistAttachmentHandle.State.Failed
      }
    }
    pipe?.let { runCatching { it.fail(error ?: "closed") } }
    release(token, keepState = true)
  }

  private fun release(token: String, keepState: Boolean) {
    val entry: Entry
    val closeSource: Boolean
    synchronized(lock) {
      entry = entries[token] ?: return
      closeSource = !entry.sourceClosed
      entry.sourceClosed = true
      entry.timers.forEach { runCatching { it() } }
      entry.timers.clear()
      if (!keepState || entry.state != AiAssistAttachmentHandle.State.Reading) entries.remove(token)
      gone[token] = entry.state to (entry.digest to entry.bytes)
      while (gone.size > MaxRemembered) gone.remove(gone.keys.first())
    }
    if (closeSource) runCatching { entry.source.close() }
    runCatching { revoke(entry.readerPackage, entry.uri) }
  }

  /** Lo stato dei gettoni chiusi, per [AiAssistAttachmentHandle] (al piu' gli ultimi [MaxRemembered]). */
  private val gone = LinkedHashMap<String, Pair<AiAssistAttachmentHandle.State, Pair<String?, Long>>>()

  fun state(token: String): AiAssistAttachmentHandle.State = synchronized(lock) { entries[token]?.state ?: gone[token]?.first ?: AiAssistAttachmentHandle.State.Closed }

  fun bytes(token: String): Long = synchronized(lock) { entries[token]?.bytes ?: gone[token]?.second?.second ?: 0L }

  fun digest(token: String): String? = synchronized(lock) { entries[token]?.digest ?: gone[token]?.second?.first }

  /** I gettoni vivi (per le prove). */
  fun live(): Int = synchronized(lock) { entries.size }

  companion object {
    const val BufferBytes = 64 * 1024
    const val MaxRemembered = 64
    private val TokenShape = Regex("[A-Za-z0-9_-]{16,64}")
  }
}

/**
 * Gli indirizzi dei file di **questo processo** (§ 2.1): l'app li crea con [offer] (lo fa `AiAssistClient.start`), il
 * provider [AiAssistAttachmentProvider] li serve. La tabella delle pipe sta solo in memoria. Per un lavoro lungo
 * [offerFile] usa invece il registro persistente P-31b, accessibile anche al riavvio.
 */
object AiAssistAttachments {
  /** P-31b. File stabile e rileggibile. Il permesso si rinnova ripetendo l'offerta con la stessa chiave. */
  fun offerFile(context: Context, file: java.io.File, jobKey: String, readerPackage: String): AiAssistAudioOffer {
    requireDeclared(context)
    val config = AiAssistClientConfig()
    val dev = AiAssistLocator.isDebuggable(context)
    val probe = AiAssistLocator.systemProbe(context)
    val locator = AiAssistLocator(config, dev, probe)
    if (readerPackage !in locator.candidates() || !probe.sameSignature(readerPackage)) {
      throw AiAssistAttachmentRefused(AiAssistError(AiAssistError.NotAuthorized))
    }
    return AiAssistFileOffers.of(context).offer(file, jobKey, readerPackage)
  }

  /** Anche dopo il riavvio di Notes, senza ricreare l'offerta né riaprire l'originale. */
  fun releaseFile(context: Context, jobKey: String) = AiAssistFileOffers.of(context).release(jobKey)

  @Volatile private var registry: Pair<String, AiAssistAttachmentRegistry>? = null

  private val timers: ScheduledExecutorService by lazy {
    Executors.newSingleThreadScheduledExecutor(ThreadFactory { r -> Thread(r, "fluid-ai-attach-timer").apply { isDaemon = true } })
  }

  /** L'autorita' del provider dei file di [context]: `<applicationId>.ai.attach`. */
  fun authority(context: Context): String = context.packageName + AiAssistProtocol.ATTACH_AUTHORITY_SUFFIX

  internal fun registry(context: Context, limits: AiAssistLimits = AiAssistLimits()): AiAssistAttachmentRegistry {
    val app = context.applicationContext ?: context
    val authority = authority(app)
    registry?.takeIf { it.first == authority }?.let { return it.second }
    return synchronized(this) {
      registry?.takeIf { it.first == authority }?.second ?: AiAssistAttachmentRegistry(
        authority = authority,
        limits = limits,
        grant = { pkg, uri -> app.grantUriPermission(pkg, Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) },
        revoke = { pkg, uri -> app.revokeUriPermission(pkg, Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) },
        schedule = { delay, task ->
          val f = timers.schedule({ runCatching(task) }, delay, TimeUnit.MILLISECONDS)
          ({ f.cancel(false); Unit })
        },
      ).also { registry = authority to it }
    }
  }

  /**
   * Controlla che l'app dichiari il provider dei file nel manifest, come serve: suo, **non esportato**, con
   * `grantUriPermissions`. Senza, un errore chiaro per lo sviluppatore (non per la persona).
   */
  @Suppress("DEPRECATION")
  fun requireDeclared(context: Context) {
    val authority = authority(context)
    val info = runCatching { context.packageManager.resolveContentProvider(authority, 0) }.getOrNull()
    check(info != null && info.packageName == context.packageName) {
      "F9.13: per mandare un file ad Aria l'app deve dichiarare nel manifest il provider dei file dell'engine:\n" +
        "<provider android:name=\"dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAttachmentProvider\"\n" +
        "    android:authorities=\"\${applicationId}.ai.attach\" android:exported=\"false\" android:grantUriPermissions=\"true\" />"
    }
    check(!info.exported) { "F9.13: il provider $authority non deve essere esportato (android:exported=\"false\")" }
    check(info.grantUriPermissions) { "F9.13: il provider $authority vuole android:grantUriPermissions=\"true\"" }
  }

  /**
   * Crea l'indirizzo usa e getta per [source] e concede la **sola lettura** al pacchetto [readerPackage] (PampAI, con
   * l'uid [readerUid]): niente prefissi, niente scrittura. Rifiuta la cartella sicura ([AiAssistAttachmentRefused]).
   */
  fun offer(context: Context, source: AiAssistFileSource, readerPackage: String, readerUid: Int, limits: AiAssistLimits = AiAssistLimits()): AiAssistAttachmentHandle =
    offer(context, source, readerPackage, readerUid, limits, limits.fileOpenMillis, limits.fileTransferMillis)

  /**
   * F8.64 · Come [offer], coi tempi di questo indirizzo: l'audio di una dettatura (`AiAssistClient.dictate`) scade col
   * passo del trasferimento ([AiAssistLimits.dictateTransferMillis], 60 s) se PampAI non lo apre o non lo finisce.
   */
  fun offer(
    context: Context,
    source: AiAssistFileSource,
    readerPackage: String,
    readerUid: Int,
    limits: AiAssistLimits,
    openMillis: Long,
    transferMillis: Long,
  ): AiAssistAttachmentHandle {
    if (source.sensitive) {
      source.close()
      throw AiAssistAttachmentRefused(AiAssistError(AiAssistError.FileSensitive))
    }
    try {
      requireDeclared(context)
    } catch (e: IllegalStateException) {
      source.close()
      throw e
    }
    return registry(context, limits).offer(source, readerPackage, readerUid, openMillis, transferMillis)
  }
}

/**
 * Il provider dei file dell'app (§ 2.1): autorita' `<applicationId>.ai.attach`, **non esportato**, con
 * `grantUriPermissions="true"`. Lo dichiara **solo l'app che manda file**:
 *
 * ```xml
 * <provider android:name="dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAttachmentProvider"
 *     android:authorities="${applicationId}.ai.attach" android:exported="false" android:grantUriPermissions="true" />
 * ```
 *
 * Per i gettoni `/j/` di P-31b apre il file in sola lettura e permette il salto e la riapertura.
 * Per gli allegati e la dettatura serve una sola lettura, in sola lettura, al solo uid di PampAI legato al gettone, su un tubo affidabile
 * (`createReliablePipe`): un errore dalla parte dell'app arriva a chi legge (`checkError`). Non dice niente del file:
 * niente nome, niente tipo, niente query.
 */
open class AiAssistAttachmentProvider : ContentProvider() {
  final override fun onCreate(): Boolean = true

  final override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw SecurityException("solo lettura")
    val ctx = context ?: throw FileNotFoundException()
    if (uri.pathSegments.firstOrNull() == "j") return AiAssistFileOffers.of(ctx).open(uri.toString(), Binder.getCallingUid())
    val registry = AiAssistAttachments.registry(ctx)
    val token = registry.tokenOf(uri.toString()) ?: throw FileNotFoundException()
    return registry.open(token, Binder.getCallingUid()) { reliablePipe() }
  }

  private fun reliablePipe(): Pair<ParcelFileDescriptor, AiAssistAttachmentPipe> {
    val (read, write) = ParcelFileDescriptor.createReliablePipe().let { it[0] to it[1] }
    val out = FileOutputStream(write.fileDescriptor)
    return read to object : AiAssistAttachmentPipe {
      override val sink: OutputStream = out
      override fun finish() { runCatching { out.flush() }; write.close() }
      override fun fail(message: String) { runCatching { write.closeWithError(message) } }
    }
  }

  // Niente altro: nessuna query, nessun tipo, nessuna scrittura.
  final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  final override fun getType(uri: Uri): String? = null
  final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
