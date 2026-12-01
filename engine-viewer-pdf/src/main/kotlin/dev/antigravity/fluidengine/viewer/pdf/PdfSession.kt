package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch
import dev.antigravity.fluidengine.viewer.FluidPageRendererBackend
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import kotlinx.coroutines.runBlocking
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/**
 * F8.31 · Un PDF aperto nel processo isolato, visto dall'app: il collegamento ([FluidPdfConnection]), il numero del
 * documento laggiù, la password per riaprirlo dopo che la memoria l'ha chiuso, e il descrittore del file (che resta
 * dell'app: il processo ne riceve una copia a ogni apertura). Le chiamate bloccano: le fa la coda del documento.
 *
 * **Chi ha fatto cadere il motore.** Se il processo cade mentre lavora a una domanda, la colpa è del file: il documento
 * passa a «rotto» ([failure]) e non si riapre più (un PDF ostile non fa ripartire il motore all'infinito). Se il processo
 * è sparito mentre non lavorava (il sistema l'ha chiuso), si lega un processo nuovo e si riapre, una volta.
 *
 * F8.31c · **Un file che arriva piano o sparisce per un attimo non è un PDF rotto** (il NAS dell'archivio):
 * - la guardia che ferma il processo per una lettura che non torna, o per una domanda troppo lunga pur leggendo, lo dice
 *   ([PdfEngineDied.exitReason]): la domanda fallisce con [FluidPdfStrings.tooSlow] e il documento si riapre alla domanda
 *   dopo, al più [MaxSlowExits] volte;
 * - una lettura che fallisce anche dopo i tentativi ([PdfProtocol.Status.Retry]) fa fallire la domanda con
 *   [FluidPdfStrings.notResponding]; il documento resta aperto;
 * - un documento che il processo ha chiuso ([PdfProtocol.Status.NotOpen]) si riapre col descrittore di sempre.
 *
 * F8.31c · **Il descrittore che il processo isolato non legge** (un telefono che non lascia passare un descrittore proxy al
 * processo isolato): se l'app lo legge, se ne fa una copia privata in `cacheDir/fluid-viewer` entro [maxCopyBytes], che si
 * cancella alla chiusura; con [maxCopyBytes] 0 (la cassaforte: `FluidViewerOptions(sourceMaxCopyBytes = 0)`) mai una
 * copia, ma la frase [FluidPdfStrings.needsCopy]. Se non lo legge neanche l'app il file non si legge:
 * [FluidPdfStrings.cannotRead].
 */
internal class PdfSession(
  private val context: Context,
  descriptor: ParcelFileDescriptor,
  private val shared: FluidPdfConnection? = null,
  private val maxCopyBytes: Long = 0,
) : Closeable {
  private var descriptor: ParcelFileDescriptor = descriptor
  private var copy: File? = null
  private var connection: FluidPdfConnection? = shared
  private var handle = 0
  private var password: String? = null
  private var slowExits = 0
  @Volatile var failure: FluidViewerException? = null
    private set
  @Volatile var pageCount: Int = 0
    private set
  @Volatile private var closed = false

  /** F8.31c · Vero se il documento si legge da una copia privata (il processo isolato non leggeva il descrittore). */
  val readsFromCopy: Boolean get() = copy != null

  /** L'esito di un'apertura. */
  sealed interface Opened {
    class Ok(val properties: FluidPdfProperties) : Opened
    object NeedsPassword : Opened
    object WrongPassword : Opened
  }

  /**
   * Apre il documento nel motore con [password]. Un file che non si apre, o che fa cadere il motore, dà una
   * [FluidViewerException] con la frase per la persona; un motore che non c'è una `Unsupported` senza frase (il registro
   * prova allora il preset di serie). [active] falso ferma una copia privata a metà (l'apertura annullata).
   */
  @Synchronized
  fun open(password: String?, active: () -> Boolean = { true }): Opened {
    failure?.let { throw it }
    check(!closed) { "Documento chiuso" }
    try {
      return openRemote(password)
    } catch (refused: PdfRefused) {
      if (copy != null) throw broken(FluidViewerFailure.Corrupt, "Il motore isolato non legge neanche la copia: ${refused.message}", refused)
      copyForEngine(refused, active)
      return try {
        openRemote(password)
      } catch (again: PdfRefused) {
        throw broken(FluidViewerFailure.Corrupt, "Il motore isolato non legge neanche la copia: ${again.message}", again)
      }
    }
  }

  private fun openRemote(password: String?): Opened {
    val link = connect()
    if (handle != 0) closeRemoteQuietly(link)
    return try {
      val result = link.call(PdfProtocol.Open, { data ->
        data.writeInt(1)
        descriptor.writeToParcel(data, 0)
        data.writeString(password)
        data.writeInt(if (refuseInEngineForTest && copy == null) 1 else 0)
      }) { reply -> reply.readInt() to PdfProtocol.readProperties(reply) }
      handle = result.first
      pageCount = result.second.pageCount
      this.password = password
      Opened.Ok(result.second)
    } catch (e: PdfTransportFailed) {
      throw PdfRefused("Il binder non passa il descrittore al motore isolato", e)
    } catch (e: PdfEngineAnswer) {
      when (e.status) {
        PdfProtocol.Status.NeedsPassword -> Opened.NeedsPassword
        PdfProtocol.Status.WrongPassword -> Opened.WrongPassword
        PdfProtocol.Status.Unavailable -> throw FluidViewerException(FluidViewerFailure.Unsupported, "Il motore PDF non c'è: ${e.message}", e)
        PdfProtocol.Status.Unreadable -> throw PdfRefused("Il motore isolato non legge il file: ${e.message}", e)
        PdfProtocol.Status.Retry -> throw notResponding(e)
        else -> throw broken(FluidViewerFailure.Corrupt, "PDF rotto o non valido: ${e.message}", e)
      }
    } catch (e: PdfEngineDied) {
      throw died(e)
    }
  }

  /**
   * Il processo isolato non legge il descrittore. Se non lo legge neanche l'app il file non si legge (la cassaforte chiusa,
   * il NAS lontano); se l'app lo legge, una copia privata entro [maxCopyBytes], o la frase se le copie sono spente.
   */
  private fun copyForEngine(refused: PdfRefused, active: () -> Boolean) {
    val original = descriptor
    when (val state = PdfRead.probe(original.fileDescriptor)) {
      PdfRead.State.Ok -> Unit
      is PdfRead.State.Transient -> throw notResponding(refused)
      is PdfRead.State.Revoked -> throw FluidViewerException(FluidViewerFailure.Unreadable, "Il file non si legge: $state", refused,
        notice = FluidPdfStrings.current.cannotRead)
    }
    if (maxCopyBytes <= 0) {
      throw broken(FluidViewerFailure.Unsupported, "Il motore isolato non legge il descrittore e le copie sono spente", refused,
        FluidPdfStrings.current.needsCopy)
    }
    val made = PdfPrivateCopy.make(context, original, maxCopyBytes, active, refused)
    // La copia è fatta: il descrittore di prima (un posto fra quelli del NAS) non serve più.
    try { original.close() } catch (_: IOException) { }
    copy = made.file
    descriptor = made.descriptor
  }

  /** Il documento aperto nel motore, riaperto con la password di prima se la memoria (o il sistema) l'aveva chiuso. */
  @Synchronized
  fun ensureOpen(): Int {
    failure?.let { throw it }
    if (closed) throw IOException("Documento chiuso")
    val link = connection
    if (handle != 0 && link != null && link.alive) return pageCount
    when (val opened = open(password)) {
      is Opened.Ok -> return opened.properties.pageCount
      else -> throw FluidViewerException(FluidViewerFailure.Protected, "La password non apre più il documento")
    }
  }

  /** Una domanda sul documento aperto; [write] scrive gli argomenti dopo il numero del documento. */
  @Synchronized
  fun <T> call(code: Int, write: (android.os.Parcel) -> Unit, read: (android.os.Parcel) -> T): T = ask(code, write, read, reopened = false)

  private fun <T> ask(code: Int, write: (android.os.Parcel) -> Unit, read: (android.os.Parcel) -> T, reopened: Boolean): T {
    ensureOpen()
    val link = checkNotNull(connection)
    return try {
      link.call(code, { data -> data.writeInt(handle); write(data) }, read)
    } catch (e: PdfEngineDied) {
      // Caduto mentre lavorava su questo documento: la colpa è del file, salvo che la guardia dica che il file era lento.
      throw died(e)
    } catch (e: PdfTransportFailed) {
      throw FluidViewerException(FluidViewerFailure.Corrupt, "Il motore non ha ricevuto la domanda: ${e.message}", e)
    } catch (e: PdfEngineAnswer) {
      when (e.status) {
        PdfProtocol.Status.NotOpen -> {
          // Il processo non ha (più) il documento: si riapre col descrittore di sempre, una volta.
          handle = 0
          if (reopened) throw FluidViewerException(FluidViewerFailure.Corrupt, "Il motore non tiene aperto il documento", e)
          ask(code, write, read, reopened = true)
        }
        PdfProtocol.Status.Unreadable -> {
          // Il processo ha chiuso il documento perché il file non si legge più (la revoca): niente riaperture adesso.
          handle = 0
          throw FluidViewerException(FluidViewerFailure.Unreadable, "Il file non si legge più: ${e.message}", e,
            notice = FluidPdfStrings.current.cannotRead)
        }
        PdfProtocol.Status.Retry -> throw notResponding(e)
        else -> throw FluidViewerException(FluidViewerFailure.Corrupt, "Il motore non ha risposto: ${e.message}", e)
      }
    }
  }

  /** Chiude il documento nel motore (la memoria laggiù si libera) e tiene il collegamento per riaprirlo. */
  @Synchronized
  fun closeRemote() {
    connection?.let { closeRemoteQuietly(it) }
  }

  private fun closeRemoteQuietly(link: FluidPdfConnection) {
    val h = handle
    handle = 0
    if (h == 0 || !link.alive) return
    try { link.call(PdfProtocol.Close, { it.writeInt(h) }) { } } catch (_: IOException) { }
  }

  /** Solo per le prove: il processo del documento esce come se il PDF l'avesse fatto cadere. */
  @Synchronized
  internal fun crashForTest() {
    // Come una domanda vera sul documento: la caduta arriva mentre il motore lavora per lui, e il documento passa a rotto.
    try { call(PdfProtocol.Exit, { }) { } } catch (_: IOException) { }
  }

  /** Solo per le prove: il motore gira a vuoto per [millis], senza leggere il file, come in un PDF fatto per non finire. */
  @Synchronized
  internal fun spinForTest(millis: Long) {
    call(PdfProtocol.Spin, { it.writeLong(millis) }) { }
  }

  /** Solo per le prove: chi è il processo del documento. */
  @Synchronized
  internal fun probe(path: String): PdfProbe {
    val link = connect()
    return link.call(PdfProtocol.Probe, { it.writeString(path) }) { r ->
      PdfProbe(isolated = r.readInt() == 1, uid = r.readInt(), pid = r.readInt(), readBytes = r.readInt(), loadFailure = r.readString(),
        openDocuments = r.readInt())
    }
  }

  @Synchronized
  override fun close() {
    if (closed) return
    closed = true
    connection?.let { closeRemoteQuietly(it) }
    if (connection !== shared) connection?.close()
    connection = null
    password = null
    try { descriptor.close() } catch (_: IOException) { }
    copy?.delete()
    copy = null
  }

  private fun connect(): FluidPdfConnection {
    connection?.takeIf { it.alive }?.let { return it }
    if (shared != null && connection === shared) throw PdfEngineDied("Il processo delle miniature è caduto", inFlight = false)
    connection?.close()
    handle = 0
    val fresh = runBlocking { FluidPdfConnection.bind(context) }
      ?: throw FluidViewerException(FluidViewerFailure.Unsupported, "Il motore PDF isolato non parte su questo dispositivo")
    connection = fresh
    return fresh
  }

  /**
   * Il processo è caduto. Se la guardia ha detto che il file arrivava piano ([PdfGuard.slowFile]) il PDF non c'entra: la
   * domanda fallisce e il documento si riapre alla prossima, al più [MaxSlowExits] volte (un PDF che legge all'infinito
   * non fa ripartire il motore per sempre). Altrimenti il documento passa a «rotto», come in F8.31.
   */
  private fun died(e: PdfEngineDied): FluidViewerException {
    handle = 0
    if (!PdfGuard.slowFile(e.exitReason)) {
      return broken(FluidViewerFailure.Corrupt, "Il PDF ha fatto cadere il motore isolato (motivo detto dalla guardia: ${e.exitReason})", e)
    }
    slowExits++
    val message = "Il file arriva troppo piano: la guardia ha fermato il motore (${e.exitReason}), uscita $slowExits di $MaxSlowExits"
    if (slowExits >= MaxSlowExits) return broken(FluidViewerFailure.Unreadable, message, e, FluidPdfStrings.current.tooSlow)
    return FluidViewerException(FluidViewerFailure.Unreadable, message, e, notice = FluidPdfStrings.current.tooSlow)
  }

  private fun notResponding(cause: Throwable): FluidViewerException =
    FluidViewerException(FluidViewerFailure.Unreadable, "Il file non risponde: ${cause.message}", cause,
      notice = FluidPdfStrings.current.notResponding)

  private fun broken(failure: FluidViewerFailure, message: String, cause: Throwable,
    notice: String = FluidPdfStrings.current.cannotOpen): FluidViewerException =
    FluidViewerException(failure, message, cause, notice = notice).also { this.failure = it }

  // Le domande del documento, scritte una volta.

  fun pageSize(index: Int): IntSize = call(PdfProtocol.PageSize, { it.writeInt(index) }) { r ->
    val w = r.readFloat()
    val h = r.readFloat()
    require(w.isFinite() && h.isFinite() && w > 0f && h > 0f && w < 200_000f && h < 200_000f) { "Misura della pagina non valida" }
    IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
  }

  fun render(index: Int, target: IntSize): Bitmap = call(PdfProtocol.Render, {
    it.writeInt(index); it.writeInt(target.width); it.writeInt(target.height)
  }) { r ->
    val bitmap = Bitmap.CREATOR.createFromParcel(r)
    require(bitmap.width == target.width && bitmap.height == target.height) { "Pagina di misura diversa da quella chiesta" }
    bitmap
  }

  fun text(index: Int): FluidPageTextLayout = call(PdfProtocol.Text, { it.writeInt(index) }) { PdfProtocol.readText(it) }

  fun links(index: Int): List<FluidPageLink> = call(PdfProtocol.Links, { it.writeInt(index) }) { PdfProtocol.readLinks(it) }

  fun outline(): List<FluidPageOutlineItem> = call(PdfProtocol.Outline, { }) { PdfProtocol.readOutline(it) }

  fun search(query: String, from: Int, to: Int, limit: Int): List<FluidViewerPageMatch> = call(PdfProtocol.Search, {
    it.writeString(query); it.writeInt(from); it.writeInt(to); it.writeInt(limit)
  }) { PdfProtocol.readMatches(it) }

  internal companion object {
    /** Le uscite per un file lento prima che il documento passi a «rotto»: 3, a occhio (30/11/2026). */
    const val MaxSlowExits: Int = 3

    /** F8.31c · Solo per le prove (app di debug): il processo isolato finge di non leggere il descrittore. */
    @Volatile var refuseInEngineForTest: Boolean = false
  }
}

/** F8.31c · Il motore isolato non legge il descrittore (o il binder non glielo passa): si prova la copia privata. */
internal class PdfRefused(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * F8.31c · La copia privata di un PDF che il processo isolato non legge: in `cacheDir/fluid-viewer`, letta dal descrittore
 * dell'app coi tentativi di [PdfRead], al più `maxBytes`. Un errore o un annullamento la cancellano.
 */
internal class PdfPrivateCopy private constructor(val file: File, val descriptor: ParcelFileDescriptor) {
  companion object {
    private const val Chunk = 1024 * 1024

    fun make(context: Context, source: ParcelFileDescriptor, maxBytes: Long, active: () -> Boolean, cause: Throwable): PdfPrivateCopy {
      val strings = FluidPdfStrings.current
      val size = try { Os.fstat(source.fileDescriptor).st_size } catch (e: ErrnoException) {
        throw FluidViewerException(FluidViewerFailure.Unreadable, "fstat: ${PdfRead.name(e.errno)}", e, notice = strings.cannotRead)
      }
      if (size > maxBytes) {
        throw FluidViewerException(FluidViewerFailure.TooLarge, "Il PDF ($size byte) supera la copia privata ($maxBytes byte)", cause,
          notice = strings.tooLargeToCopy)
      }
      val directory = File(context.cacheDir, "fluid-viewer").apply { mkdirs() }
      val file = File.createTempFile("pdf-", ".bin", directory)
      try {
        file.outputStream().use { sink ->
          val buffer = ByteArray(Chunk)
          var offset = 0L
          while (offset < size) {
            if (!active()) throw kotlinx.coroutines.CancellationException("Apertura annullata durante la copia")
            val n = try {
              PdfRead.pread(source.fileDescriptor, buffer, 0, minOf(Chunk.toLong(), size - offset).toInt(), offset)
            } catch (e: ErrnoException) {
              throw FluidViewerException(FluidViewerFailure.Unreadable, "Copia privata: ${PdfRead.name(e.errno)}", e,
                notice = if (PdfRead.transient(e.errno)) strings.notResponding else strings.cannotRead)
            }
            if (n <= 0) break
            sink.write(buffer, 0, n)
            offset += n
          }
        }
        return PdfPrivateCopy(file, ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
      } catch (t: Throwable) {
        file.delete()
        throw t
      }
    }
  }
}

/**
 * Chi è il processo del motore, per le prove dell'isolamento. [readBytes] -1 se non ha letto il file dell'app;
 * [openDocuments] quanti documenti (e descrittori ricevuti) tiene aperti adesso.
 */
internal data class PdfProbe(val isolated: Boolean, val uid: Int, val pid: Int, val readBytes: Int, val loadFailure: String?,
  val openDocuments: Int)

/** Il documento per la coda delle pagine di engine-viewer: apre (o riapre) e rende dal processo isolato. */
internal class PdfRemoteBackend(val session: PdfSession) : FluidPageRendererBackend {
  override val pageCount: Int = session.ensureOpen()
  override fun pageSize(index: Int): IntSize = session.pageSize(index)
  override fun render(index: Int, target: IntSize): ImageBitmap = session.render(index, target).asImageBitmap()
  override fun close() = session.closeRemote()
}
