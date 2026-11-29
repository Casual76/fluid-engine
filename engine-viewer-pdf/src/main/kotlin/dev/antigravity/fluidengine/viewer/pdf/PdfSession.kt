package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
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
 */
internal class PdfSession(
  private val context: Context,
  private val descriptor: ParcelFileDescriptor,
  private val shared: FluidPdfConnection? = null,
) : Closeable {
  private var connection: FluidPdfConnection? = shared
  private var handle = 0
  private var password: String? = null
  @Volatile var failure: FluidViewerException? = null
    private set
  @Volatile var pageCount: Int = 0
    private set
  @Volatile private var closed = false

  /** L'esito di un'apertura. */
  sealed interface Opened {
    class Ok(val properties: FluidPdfProperties) : Opened
    object NeedsPassword : Opened
    object WrongPassword : Opened
  }

  /**
   * Apre il documento nel motore con [password]. Un file che non si apre, o che fa cadere il motore, dà una
   * [FluidViewerException] con la frase per la persona; un motore che non c'è una `Unsupported` senza frase (il registro
   * prova allora il preset di serie).
   */
  @Synchronized
  fun open(password: String?): Opened {
    failure?.let { throw it }
    check(!closed) { "Documento chiuso" }
    val link = connect()
    if (handle != 0) closeRemoteQuietly(link)
    return try {
      val result = link.call(PdfProtocol.Open, { data ->
        data.writeInt(1)
        descriptor.writeToParcel(data, 0)
        data.writeString(password)
      }) { reply -> reply.readInt() to PdfProtocol.readProperties(reply) }
      handle = result.first
      pageCount = result.second.pageCount
      this.password = password
      Opened.Ok(result.second)
    } catch (e: PdfEngineAnswer) {
      when (e.status) {
        PdfProtocol.Status.NeedsPassword -> Opened.NeedsPassword
        PdfProtocol.Status.WrongPassword -> Opened.WrongPassword
        PdfProtocol.Status.Unavailable -> throw FluidViewerException(FluidViewerFailure.Unsupported, "Il motore PDF non c'è: ${e.message}", e)
        else -> throw broken(FluidViewerFailure.Corrupt, "PDF rotto o non valido: ${e.message}", e)
      }
    } catch (e: PdfEngineDied) {
      throw broken(FluidViewerFailure.Corrupt, "Il PDF ha fatto cadere il motore isolato", e)
    }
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
  fun <T> call(code: Int, write: (android.os.Parcel) -> Unit, read: (android.os.Parcel) -> T): T {
    ensureOpen()
    val link = checkNotNull(connection)
    return try {
      link.call(code, { data -> data.writeInt(handle); write(data) }, read)
    } catch (e: PdfEngineDied) {
      // Caduto mentre lavorava su questo documento: la colpa è del file.
      throw broken(FluidViewerFailure.Corrupt, "Il PDF ha fatto cadere il motore isolato", e)
    } catch (e: PdfEngineAnswer) {
      throw FluidViewerException(FluidViewerFailure.Corrupt, "Il motore non ha risposto: ${e.message}", e)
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

  private fun broken(failure: FluidViewerFailure, message: String, cause: Throwable): FluidViewerException =
    FluidViewerException(failure, message, cause, notice = FluidPdfStrings.current.cannotOpen).also { this.failure = it }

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
