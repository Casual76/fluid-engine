package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLinks
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutline
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextSearch
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch
import dev.antigravity.fluidengine.viewer.FluidPageRenderer
import dev.antigravity.fluidengine.viewer.FluidViewerDetail
import dev.antigravity.fluidengine.viewer.FluidViewerErrorStrings
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * F8.31 · Un PDF aperto con PDFium **in un processo isolato**: le pagine per il preset (coi moduli e le annotazioni come il
 * documento li disegna, in sola lettura) e le capacità che il preset riconosce da sé:
 *
 * - [FluidPagePassword]: un PDF cifrato si apre **chiuso** ([locked], zero pagine) e il preset chiede la password; [unlock]
 *   la prova. La password resta in memoria finché il documento è aperto (serve a riaprirlo dopo che la memoria l'ha
 *   chiuso), mai su disco;
 * - [FluidPageText] e [FluidPageTextSearch]: il testo vero, carattere per carattere col suo riquadro (selezione, copia,
 *   TalkBack) e «Trova»; [text] dà tutto il testo all'app (per Aria);
 * - [FluidPageLinks]: i collegamenti interni ed esterni e gli indirizzi scritti nel testo;
 * - [FluidPageOutline]: l'indice;
 * - [properties]: titolo, autore, date, pagine, versione, cifratura ([details] le righe del pannello info).
 *
 * Il documento usa la coda delle pagine di engine-viewer (un thread solo, le cache, le quote di memoria del visore, le
 * pagine nella memoria grafica sui telefoni deboli). Un PDF che fa cadere il motore lo fa cadere nel suo processo: le
 * chiamate dopo danno una [FluidViewerException] con «Non riesco ad aprirlo», l'app resta in piedi. **Va chiuso**
 * ([close]): il processo isolato, il descrittore, la password.
 *
 * Si apre con [open] (o lo apre da sé la famiglia del modulo, nei visori). Sulla JVM delle prove il motore non c'è: [open]
 * dà una `FluidViewerException` `Unsupported`.
 *
 * F8.31c · **Un descrittore proxy** (`StorageManager.openProxyFileDescriptor`: il NAS e la cassaforte di un archivio) si
 * legge dal processo isolato come un file: PDFium chiede i pezzi che servono, una lettura che fallisce per un attimo si
 * ritenta, un file lento non fa scattare la guardia. Se il telefono non lascia leggere il descrittore al processo isolato,
 * il documento si apre da una copia privata entro `maxCopyBytes` (0: mai una copia, la frase `FluidPdfStrings.needsCopy`).
 */
class FluidPdfDocument private constructor(
  context: Context,
  private val session: PdfSession,
  initial: PdfSession.Opened,
  private val source: Closeable?,
) : FluidPageSource, FluidPagePassword, FluidPageOutline, FluidPageLinks, FluidPageText, FluidPageTextSearch, Closeable {

  private val renderer = FluidPageRenderer.create(context, "FluidPdfium", open = { PdfRemoteBackend(session) },
    release = { session.close(); source?.close() })
  private var pages by mutableIntStateOf((initial as? PdfSession.Opened.Ok)?.properties?.pageCount ?: 0)
  private var lockedState by mutableStateOf(initial !is PdfSession.Opened.Ok)

  /** Le proprietà del documento; `null` finché è chiuso dalla password. Stato di Compose. */
  var properties: FluidPdfProperties? by mutableStateOf((initial as? PdfSession.Opened.Ok)?.properties)
    private set

  /** Chi vuole sapere quando la password ha aperto il documento (la famiglia aggiorna il pannello info). */
  internal var onUnlocked: ((FluidPdfProperties) -> Unit)? = null

  override val count: Int get() = pages
  override val countFinal: Boolean get() = !lockedState
  override val locked: Boolean get() = lockedState

  /** R38 · E-127: chiuso dalla password quando si è aperto (prima di ogni sblocco). */
  private val lockedAtOpen = initial !is PdfSession.Opened.Ok

  /**
   * R38 · E-127 di Pampa Archive · Il PDF è cifrato, stabile: vero se si è aperto chiuso dalla password (anche dopo lo
   * sblocco) o se le proprietà dicono che ha una password (riaperto già con quella giusta, dopo una ricreazione).
   */
  override val encrypted: Boolean get() = fluidPdfEncrypted(lockedAtOpen, properties)

  private val cacheLock = Mutex()
  private val texts = object : LinkedHashMap<Int, FluidPageTextLayout>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, FluidPageTextLayout>?) = size > TextCachePages
  }
  private val linkCache = object : LinkedHashMap<Int, List<FluidPageLink>>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<FluidPageLink>>?) = size > TextCachePages
  }
  private var outlineCache: List<FluidPageOutlineItem>? = null

  override suspend fun size(index: Int): IntSize = reasoned { renderer.size(index) }

  override suspend fun render(index: Int, target: IntSize): ImageBitmap = reasoned { renderer.render(index, target) }

  /** L'anteprima della pagina [index] a lato lungo 256 px, per lo scorrimento e le miniature. */
  suspend fun preview(index: Int): ImageBitmap = reasoned { renderer.preview(index) }

  /**
   * La domanda [block], col motivo vero quando il documento ha fatto cadere il motore: la caduta del processo legato può
   * far rinunciare la coda alla lettura in corso («Lettura superata», un annullamento della memoria del visore), e senza
   * questo la pagina resterebbe a «Caricamento» invece di dire che il file non si apre. Un annullamento vero di chi chiama
   * resta un annullamento.
   */
  private suspend fun <T> reasoned(block: suspend () -> T): T = try {
    block()
  } catch (e: CancellationException) {
    val failure = session.failure
    if (failure != null && coroutineContext.isActive) throw failure
    throw e
  }

  /** Preriscalda una pagina vicina a bassa risoluzione, se la memoria lo permette. */
  suspend fun prefetch(index: Int) = renderer.prefetch(index)

  override suspend fun unlock(password: String): Boolean {
    if (!lockedState) return true
    val opened = withContext(Dispatchers.IO) { session.open(password) }
    if (opened !is PdfSession.Opened.Ok) return false
    withContext(Dispatchers.IO) { renderer.start() }
    // Gli stati si scrivono dal filo di chi ha chiesto (il preset: il principale), mai da quello del motore.
    properties = opened.properties
    pages = opened.properties.pageCount
    lockedState = false
    onUnlocked?.invoke(opened.properties)
    return true
  }

  override suspend fun outline(): List<FluidPageOutlineItem> {
    if (lockedState) return emptyList()
    cacheLock.withLock { outlineCache }?.let { return it }
    val items = reasoned { renderer.withDocument { (it as PdfRemoteBackend).session.outline() } }
    cacheLock.withLock { outlineCache = items }
    return items
  }

  override suspend fun links(index: Int): List<FluidPageLink> {
    if (lockedState) return emptyList()
    cacheLock.withLock { linkCache[index] }?.let { return it }
    val links = reasoned { renderer.withDocument { (it as PdfRemoteBackend).session.links(index) } }
    cacheLock.withLock { linkCache[index] = links }
    return links
  }

  override suspend fun pageText(index: Int): FluidPageTextLayout {
    if (lockedState) return FluidPageTextLayout.Empty
    cacheLock.withLock { texts[index] }?.let { return it }
    val layout = reasoned { renderer.withDocument { (it as PdfRemoteBackend).session.text(index) } }
    cacheLock.withLock { texts[index] = layout }
    return layout
  }

  /**
   * «Trova» del preset: [query] in tutte le pagine, senza badare alle maiuscole, al più [PdfProtocol.MaxMatches] risultati.
   * Si cerca a pezzi di [SearchChunk] pagine, così le pagine da disegnare passano fra un pezzo e l'altro e la ricerca si
   * ferma appena il preset la annulla.
   */
  override suspend fun searchPages(query: String): List<FluidViewerPageMatch> {
    if (lockedState || query.isBlank()) return emptyList()
    val out = ArrayList<FluidViewerPageMatch>()
    var from = 0
    while (from < pages && out.size < PdfProtocol.MaxMatches) {
      coroutineContext.ensureActive()
      val to = minOf(pages - 1, from + SearchChunk - 1)
      val limit = PdfProtocol.MaxMatches - out.size
      out += reasoned { renderer.withDocument { (it as PdfRemoteBackend).session.search(query, from, to, limit) } }
      from = to + 1
    }
    return out
  }

  /**
   * Il testo del documento per l'app (per Aria): le pagine in ordine, separate da una riga vuota, fino a [maxChars]
   * caratteri. Un documento chiuso dalla password dà un testo vuoto. Le pagine scansite non hanno testo.
   */
  suspend fun text(maxChars: Int = DefaultTextMaxChars): FluidPdfText {
    if (lockedState) return FluidPdfText("", 0, 0, truncated = false)
    val out = StringBuilder()
    var read = 0
    for (page in 0 until pages) {
      coroutineContext.ensureActive()
      val text = pageText(page).let { it.textOf(it.text.indices) }
      read = page + 1
      if (text.isEmpty()) continue
      if (out.isNotEmpty()) out.append("\n\n")
      if (out.length + text.length > maxChars) {
        out.append(text, 0, (maxChars - out.length).coerceAtLeast(0))
        return FluidPdfText(out.toString(), read, pages, truncated = true)
      }
      out.append(text)
    }
    return FluidPdfText(out.toString(), read, pages, truncated = false)
  }

  /** Le righe del pannello info: i fatti in testa (pagine, versione), poi «Documento» e «Sicurezza». */
  fun details(strings: FluidPdfStrings = FluidPdfStrings.current): List<FluidViewerDetail> =
    pdfDetails(properties, lockedState, strings)

  /** Solo per le prove: il processo del documento esce come con un PDF ostile. */
  internal suspend fun crashEngineForTest() = withContext(Dispatchers.IO) { session.crashForTest() }

  /** Solo per le prove: chi è il processo del motore. */
  internal suspend fun probeForTest(path: String): PdfProbe = withContext(Dispatchers.IO) { session.probe(path) }

  /** Solo per le prove: il motore gira a vuoto per [millis] senza leggere il file (la guardia lo deve fermare). */
  internal suspend fun spinEngineForTest(millis: Long) = withContext(Dispatchers.IO) { session.spinForTest(millis) }

  /** Solo per le prove: il documento è passato a «rotto» (non si riapre più). */
  internal val brokenForTest: FluidViewerException? get() = session.failure

  /** Solo per le prove: il documento si legge da una copia privata. */
  internal val readsFromCopyForTest: Boolean get() = session.readsFromCopy

  override fun close() = renderer.close()

  companion object {
    /** Il testo per l'app, di serie: 200.000 caratteri (come «Copia il testo» del visore). */
    const val DefaultTextMaxChars: Int = 200_000
    private const val SearchChunk = 25
    private const val TextCachePages = 16

    /**
     * Apre il PDF di [descriptor], che passa al documento (lo chiude lui, anche se l'apertura fallisce). Il descrittore
     * deve leggersi con `pread` (un file vero, o un descrittore proxy): per un `Uri` qualunque l'altro [open], che copia
     * quando serve. Con una password che manca o è sbagliata il documento si apre chiuso ([locked]).
     *
     * F8.31c · [maxCopyBytes] è la copia privata permessa se il processo isolato non legge il descrittore: **0 di serie**
     * (mai una copia: un descrittore della cassaforte non finisce in chiaro nella cache). Per un file del NAS l'app può
     * permetterla, per esempio `FluidViewerSource.DefaultMaxCopyBytes`.
     */
    suspend fun open(context: Context, descriptor: ParcelFileDescriptor, password: String? = null, maxCopyBytes: Long = 0): FluidPdfDocument =
      open(context, descriptor, password, owned = null, maxCopyBytes = maxCopyBytes)

    /** Apre un PDF da un file dell'app. */
    suspend fun open(context: Context, file: File, password: String? = null): FluidPdfDocument {
      val descriptor = withContext(Dispatchers.IO) {
        try { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }
        catch (e: java.io.FileNotFoundException) { throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.pdfUnreadable(file.name), e) }
      }
      return open(context, descriptor, password, owned = null)
    }

    /**
     * Apre un PDF da un `Uri` (`content://`, `file://`); un flusso che non si sposta si copia nella cache dell'app, entro
     * [maxCopyBytes]. F8.31c: lo stesso tetto vale per la copia privata di un descrittore che il processo isolato non legge;
     * per un file della cassaforte 0 (mai una copia).
     */
    suspend fun open(
      context: Context,
      uri: Uri,
      password: String? = null,
      name: String = uri.lastPathSegment ?: "documento.pdf",
      maxCopyBytes: Long = FluidViewerSource.DefaultMaxCopyBytes,
    ): FluidPdfDocument {
      val source = FluidViewerSource.of(context, uri, name, "application/pdf", maxCopyBytes = maxCopyBytes)
      val descriptor = try { source.seekable() } catch (t: Throwable) { source.close(); throw t }
      return open(context, descriptor, password, owned = source, maxCopyBytes = maxCopyBytes)
    }

    internal suspend fun open(context: Context, descriptor: ParcelFileDescriptor, password: String?, owned: Closeable?,
      maxCopyBytes: Long = 0): FluidPdfDocument {
      val app = context.applicationContext ?: context
      val session = PdfSession(app, descriptor, maxCopyBytes = maxCopyBytes)
      val opened = try {
        withContext(Dispatchers.IO) {
          val job = coroutineContext[Job]
          session.open(password) { job?.isActive != false }
        }
      } catch (t: Throwable) {
        session.close()
        owned?.close()
        throw t
      }
      // Da qui il documento possiede sessione e sorgente: la sua chiusura le chiude (anche dopo un errore qui sotto).
      val document = FluidPdfDocument(app, session, opened, owned)
      if (opened is PdfSession.Opened.Ok) {
        try {
          withContext(Dispatchers.IO) { document.renderer.start() }
        } catch (t: Throwable) {
          document.close()
          throw t
        }
      }
      return document
    }

    /**
     * Il testo di un PDF per l'app (per Aria) senza aprirlo nel visore: si apre nel processo isolato, si legge, si chiude.
     * Un PDF chiuso dalla password senza la password giusta dà un testo vuoto.
     */
    suspend fun readText(context: Context, uri: Uri, password: String? = null, maxChars: Int = DefaultTextMaxChars): FluidPdfText =
      open(context, uri, password).use { it.text(maxChars) }
  }
}

/** Le righe del pannello info di un PDF (pura: la provano i test sulla JVM). */
internal fun pdfDetails(properties: FluidPdfProperties?, locked: Boolean, strings: FluidPdfStrings): List<FluidViewerDetail> {
  if (locked || properties == null) return listOf(FluidViewerDetail(strings.encryption, strings.locked, strings.sectionSecurity))
  val p = properties
  val document = strings.sectionDocument
  return buildList {
    add(FluidViewerDetail(strings.pages, p.pageCount.toString()))
    p.version?.let { add(FluidViewerDetail(strings.version, strings.versionValue(it))) }
    p.title?.let { add(FluidViewerDetail(strings.title, it, document)) }
    p.author?.let { add(FluidViewerDetail(strings.author, it, document)) }
    p.subject?.let { add(FluidViewerDetail(strings.subject, it, document)) }
    p.keywords?.let { add(FluidViewerDetail(strings.keywords, it, document)) }
    p.creator?.let { add(FluidViewerDetail(strings.creator, it, document)) }
    p.producer?.let { add(FluidViewerDetail(strings.producer, it, document)) }
    p.createdAtMillis?.let { add(FluidViewerDetail(strings.created, strings.date(it), document)) }
    p.modifiedAtMillis?.let { add(FluidViewerDetail(strings.modified, strings.date(it), document)) }
    add(FluidViewerDetail(strings.encryption, when {
      p.passwordProtected -> strings.encryptedWithPassword
      p.encrypted -> strings.encryptedOpen
      else -> strings.notEncrypted
    }, strings.sectionSecurity))
  }
}

/** R38 · E-127 · Cifrato: aperto chiuso dalla password, o con la password nelle proprietà. Pura. */
internal fun fluidPdfEncrypted(lockedAtOpen: Boolean, properties: FluidPdfProperties?): Boolean =
  lockedAtOpen || properties?.passwordProtected == true
