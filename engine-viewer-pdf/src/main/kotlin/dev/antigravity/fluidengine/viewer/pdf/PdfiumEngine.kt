package dev.antigravity.fluidengine.viewer.pdf

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch
import io.legere.pdfiumandroid.api.PdfPasswordException
import io.legere.pdfiumandroid.core.jni.NativeCore
import io.legere.pdfiumandroid.core.jni.NativeDocument
import io.legere.pdfiumandroid.core.jni.NativeFindResult
import io.legere.pdfiumandroid.core.jni.NativePage
import io.legere.pdfiumandroid.core.jni.NativePageLink
import io.legere.pdfiumandroid.core.jni.NativeTextPage
import io.legere.pdfiumandroid.core.util.PdfiumNativeSourceBridge
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * F8.31 · PDFium **dentro il processo isolato**: gira solo in [FluidPdfService], mai nel processo dell'app. Un documento
 * per [PdfiumEngine.Document]; tutte le chiamate al motore passano da [lock] (PDFium non è thread-safe e i fili del binder
 * sono più d'uno). Le coordinate escono in frazioni della pagina come la si vede (la rotazione del documento compresa),
 * con la trasformazione che usa la resa stessa (`FPDF_PageToDevice`).
 *
 * F8.31c · PDFium legge il file da [PdfFileReader] (`FPDF_LoadCustomDocument`), non col suo `pread`: le letture passano
 * dai tentativi sugli errori passeggeri e segnano l'avanzamento per la guardia.
 */
internal object PdfiumEngine {
  val lock = Any()

  private val core = NativeCore()
  private val document = NativeDocument()
  private val page = NativePage()
  private val textPage = NativeTextPage()
  private val pageLink = NativePageLink()
  private val find = NativeFindResult()

  /** Il motivo per cui le librerie native non si caricano su questo dispositivo, o `null` se ci sono. */
  val loadFailure: Throwable? by lazy {
    try {
      System.loadLibrary("pdfium")
      System.loadLibrary("pdfiumandroid")
      null
    } catch (t: Throwable) {
      t
    }
  }

  /** Come è andata un'apertura. */
  sealed interface Opened {
    class Ok(val document: Document) : Opened
    object NeedsPassword : Opened
    object WrongPassword : Opened
    class Corrupt(val message: String) : Opened
    /**
     * F8.31c · Il file non si legge da questo processo: `fstat` o il primo byte falliscono (un descrittore che il processo
     * isolato non può leggere, la cassaforte chiusa), o le letture dell'apertura. [transient] vero se l'errore può passare.
     */
    class Unreadable(val message: String, val transient: Boolean) : Opened
  }

  /** Apre il PDF di [descriptor] (che il documento tiene finché si chiude: PDFium legge il file mentre serve). */
  fun open(descriptor: ParcelFileDescriptor, password: String?): Opened = synchronized(lock) {
    val fd = descriptor.fileDescriptor
    val size = try {
      Os.fstat(fd).st_size
    } catch (e: ErrnoException) {
      return Opened.Unreadable("fstat: ${PdfRead.name(e.errno)}", PdfRead.transient(e.errno))
    }
    if (size <= 0L) return Opened.Corrupt("PDF vuoto")
    when (val state = PdfRead.probe(fd)) {
      is PdfRead.State.Revoked -> return Opened.Unreadable("pread: $state", transient = false)
      is PdfRead.State.Transient -> return Opened.Unreadable("pread: $state", transient = true)
      PdfRead.State.Ok -> Unit
    }
    val reader = PdfFileReader(fd, size)
    val ptr = try {
      openNative(reader, password)
    } catch (_: PdfPasswordException) {
      return if (password.isNullOrEmpty()) Opened.NeedsPassword else Opened.WrongPassword
    } catch (e: IOException) {
      return unreadableOrCorrupt(reader, e.message ?: "PDF non valido")
    } catch (e: RuntimeException) {
      return unreadableOrCorrupt(reader, e.message ?: "PDF non valido")
    }
    if (ptr == 0L) return unreadableOrCorrupt(reader, "PDF non valido")
    val count = try { document.getPageCount(ptr) } catch (e: RuntimeException) { -1 }
    if (count <= 0) {
      try { document.closeDocument(ptr) } catch (_: RuntimeException) { }
      return unreadableOrCorrupt(reader, "PDF senza pagine")
    }
    reader.dirty = false
    Opened.Ok(Document(ptr, descriptor, reader, count, password?.takeIf { it.isNotEmpty() }))
  }

  /** Un'apertura fallita mentre il file non si leggeva non è un PDF rotto: è un file che non si legge. */
  private fun unreadableOrCorrupt(reader: PdfFileReader, message: String): Opened {
    reader.revoked?.let { return Opened.Unreadable("lettura: ${PdfRead.name(it)}", transient = false) }
    if (reader.failures.get() > 0) return Opened.Unreadable("lettura fallita: $message", transient = true)
    return Opened.Corrupt(message)
  }

  private fun openNative(reader: PdfFileReader, password: String?): Long =
    core.openCustomDocument(PdfiumNativeSourceBridge(reader), password?.takeIf { it.isNotEmpty() }, reader.length)

  /** Una domanda in cui una lettura del file è fallita (anche dopo i tentativi): la risposta non sarebbe intera. */
  class ReadFailed(message: String, val revoked: Boolean) : IOException(message)

  /** Un PDF aperto nel motore. Ogni metodo prende [lock]. */
  class Document internal constructor(
    private var ptr: Long,
    private val descriptor: ParcelFileDescriptor,
    private val reader: PdfFileReader,
    val pageCount: Int,
    /** F8.31c · Per riaprire il documento nel motore dopo una lettura fallita; resta in questo processo. */
    private val password: String?,
  ) {
    private val openedWithPassword: Boolean = password != null
    val closed: Boolean get() = ptr == 0L

    /** Quante letture sono fallite finora: la domanda confronta il numero di prima e quello di dopo ([checkReads]). */
    val failedReads: Int get() = reader.failures.get()

    /**
     * Si legge ancora? Un byte all'inizio, dal file (non dai blocchi), con i tentativi. Un descrittore della cassaforte
     * smette di leggersi quando la sezione si chiude (`EACCES`, [PdfRead.State.Revoked]): allora il processo chiude il suo
     * duplicato subito, senza aspettare l'app. Un errore passeggero ([PdfRead.State.Transient]) lascia il documento aperto.
     */
    fun readable(): PdfRead.State = reader.probe()

    /** Lancia [ReadFailed] se dopo [before] una lettura è fallita: la risposta non sarebbe intera (una pagina senza la foto). */
    fun checkReads(before: Int) {
      if (reader.failures.get() == before) return
      val revoked = reader.revoked
      throw ReadFailed(if (revoked != null) "Il file non si legge più: ${PdfRead.name(revoked)}" else "Una lettura del file è fallita", revoked != null)
    }

    /**
     * F8.31c · Dopo una lettura fallita il documento si riapre nel motore dallo stesso descrittore, prima della domanda dopo:
     * così un errore passeggero non lascia a PDFium oggetti letti a metà. Falso se non si riapre (il file ancora non si legge).
     */
    fun refresh(): Boolean = synchronized(lock) {
      if (!reader.dirty && ptr != 0L) return true
      if (ptr != 0L) {
        try { document.closeDocument(ptr) } catch (_: RuntimeException) { }
        ptr = 0L
      }
      reader.forget()
      reader.dirty = false
      ptr = try { openNative(reader, password) } catch (_: IOException) { 0L } catch (_: RuntimeException) { 0L }
      if (ptr == 0L) reader.dirty = true
      ptr != 0L
    }

    fun close() = synchronized(lock) {
      if (ptr != 0L) {
        try { document.closeDocument(ptr) } catch (_: RuntimeException) { }
        ptr = 0L
      }
      reader.close()
      try { descriptor.close() } catch (_: IOException) { }
    }

    private fun checkPage(index: Int) {
      check(ptr != 0L) { "Documento chiuso" }
      require(index in 0 until pageCount) { "Pagina $index fuori da 0 until $pageCount" }
    }

    /** La pagina [index] aperta per [block] e poi chiusa, anche se [block] fallisce. */
    private inline fun <R> withPage(index: Int, block: (Long) -> R): R {
      checkPage(index)
      val p = document.loadPage(ptr, index)
      check(p != 0L) { "Pagina $index non caricata" }
      try {
        return block(p)
      } finally {
        try { page.closePage(p) } catch (_: RuntimeException) { }
      }
    }

    /** La pagina [index] in punti, come la si vede (larghezza, altezza). */
    fun size(index: Int): FloatArray = synchronized(lock) {
      checkPage(index)
      val s = page.getPageSizeByIndex(ptr, index, 72)
      floatArrayOf(s[0].toFloat().coerceAtLeast(1f), s[1].toFloat().coerceAtLeast(1f))
    }

    /**
     * La pagina [index] a [width] × [height] pixel su carta bianca, **coi moduli e le annotazioni** come il documento li
     * disegna (le apparenze salvate), in sola lettura.
     */
    fun render(index: Int, width: Int, height: Int): Bitmap = synchronized(lock) {
      require(width in 1..MaxSide && height in 1..MaxSide && width.toLong() * height <= MaxPixels) { "Misura fuori dai tetti" }
      withPage(index) { p ->
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
          bitmap.eraseColor(android.graphics.Color.WHITE)
          page.renderPageBitmap(ptr, p, bitmap, 0, 0, width, height, true, false, White, White)
          bitmap
        } catch (t: Throwable) {
          bitmap.recycle()
          throw t
        }
      }
    }

    /** Il testo della pagina [index], un riquadro per unità UTF-16, entro [PdfProtocol.MaxTextChars]. */
    fun text(index: Int): FluidPageTextLayout = synchronized(lock) {
      withPage(index) { p ->
        val transform = PageTransform.of(p)
        val tp = document.loadTextPage(ptr, p)
        if (tp == 0L) return@withPage FluidPageTextLayout.Empty
        try {
          val count = textPage.textCountChars(tp).coerceIn(0, PdfProtocol.MaxTextChars)
          val out = StringBuilder(count)
          var boxes = FloatArray(count * 4)
          for (i in 0 until count) {
            if (out.length >= PdfProtocol.MaxTextChars) break
            val code = textPage.textGetUnicode(tp, i)
            val chars = if (code in 1..0x10FFFF && (code < 0xD800 || code > 0xDFFF)) Character.toChars(code) else charArrayOf(' ')
            val raw = textPage.textGetCharBox(tp, i)
            // left, right, bottom, top in punti della pagina; un carattere aggiunto dal motore (a capo) non ha riquadro.
            val box = if (raw.size >= 4 && (raw[1] - raw[0] > 0.0 || raw[3] - raw[2] > 0.0))
              transform.rect(raw[0], raw[3], raw[1], raw[2]) else null
            for (c in chars) {
              if (out.length >= PdfProtocol.MaxTextChars) break
              val at = out.length * 4
              if (at + 4 > boxes.size) boxes = boxes.copyOf(maxOf(boxes.size * 2, at + 4))
              if (box != null) {
                boxes[at] = box.left; boxes[at + 1] = box.top; boxes[at + 2] = box.right; boxes[at + 3] = box.bottom
              }
              out.append(c)
            }
          }
          FluidPageTextLayout(out.toString(), boxes.copyOf(out.length * 4))
        } finally {
          try { textPage.closeTextPage(tp) } catch (_: RuntimeException) { }
        }
      }
    }
    /** I collegamenti della pagina: le annotazioni di collegamento (interne ed esterne) e gli indirizzi scritti nel testo. */
    fun links(index: Int): List<FluidPageLink> = synchronized(lock) {
      withPage(index) { p ->
        val transform = PageTransform.of(p)
        val out = ArrayList<FluidPageLink>()
        for (link in page.getPageLinks(p).take(PdfProtocol.MaxLinks)) {
          val r = page.getLinkRect(ptr, link)
          if (r.size < 4) continue
          val bounds = transform.rect(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toDouble())
          val dest = page.getDestPageIndex(ptr, link).takeIf { it in 0 until pageCount }
          val uri = if (dest == null) page.getLinkURI(ptr, link)?.trim()?.takeIf { it.isNotEmpty() } else null
          if (dest != null || uri != null) out += FluidPageLink(bounds, page = dest, uri = uri)
        }
        // Gli indirizzi scritti nel testo («www.esempio.it»), come li riconoscono Chrome e Anteprima.
        val tp = document.loadTextPage(ptr, p)
        if (tp != 0L) try {
          val lp = textPage.loadWebLink(tp)
          if (lp != 0L) try {
            val n = pageLink.countWebLinks(lp).coerceIn(0, PdfProtocol.MaxLinks)
            for (i in 0 until n) {
              val bytes = ByteArray(UrlChars * 2)
              val written = pageLink.getURL(lp, i, UrlChars, bytes)
              if (written <= 1) continue
              val url = String(bytes, 0, min(bytes.size, (written - 1) * 2), Charsets.UTF_16LE).trim('\u0000', ' ')
              if (url.isEmpty() || out.any { it.uri == url }) continue
              val rects = pageLink.countRects(lp, i).coerceIn(0, 16)
              for (k in 0 until rects) {
                val r = pageLink.getRect(lp, i, k)
                if (r.size < 4) continue
                out += FluidPageLink(transform.rect(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toDouble()), uri = url)
              }
            }
          } finally {
            try { pageLink.closePageLink(lp) } catch (_: RuntimeException) { }
          }
        } finally {
          try { textPage.closeTextPage(tp) } catch (_: RuntimeException) { }
        }
        out.take(PdfProtocol.MaxLinks)
      }
    }

    /**
     * L'indice (i segnalibri). Un PDF ostile può avere un indice in cerchio o enorme: ogni segnalibro si visita una volta,
     * al più [PdfProtocol.MaxOutline] voci e [PdfProtocol.MaxOutlineDepth] livelli.
     */
    fun outline(): List<FluidPageOutlineItem> = synchronized(lock) {
      check(ptr != 0L) { "Documento chiuso" }
      val seen = HashSet<Long>()
      var total = 0
      fun level(first: Long, depth: Int): List<FluidPageOutlineItem> {
        val items = ArrayList<FluidPageOutlineItem>()
        var current = first
        while (current != 0L && total < PdfProtocol.MaxOutline && seen.add(current)) {
          total++
          val title = try { document.getBookmarkTitle(current) } catch (_: RuntimeException) { "" }
            .replace(Regex("""[\u0000-\u001F]+"""), " ").trim()
          val dest = try { document.getBookmarkDestIndex(ptr, current).toInt() } catch (_: RuntimeException) { -1 }
          val child = document.getFirstChildBookmark(ptr, current)
          val children = if (child != 0L && depth + 1 < PdfProtocol.MaxOutlineDepth) level(child, depth + 1) else emptyList()
          items += FluidPageOutlineItem(title, dest.takeIf { it in 0 until pageCount }, children)
          current = document.getSiblingBookmark(ptr, current)
        }
        return items
      }
      level(document.getFirstChildBookmark(ptr, 0), 0)
    }

    /** Le proprietà del documento: i metadati, la versione e la cifratura lette dai byte del file. */
    fun properties(): FluidPdfProperties = synchronized(lock) {
      check(ptr != 0L) { "Documento chiuso" }
      fun meta(tag: String) = try { document.getDocumentMetaText(ptr, tag) } catch (_: RuntimeException) { "" }
        .replace(Regex("""[\u0000-\u001F]+"""), " ").trim().takeIf { it.isNotEmpty() }
      val (head, tail) = readEnds(reader)
      FluidPdfProperties(
        pageCount = pageCount,
        version = PdfFileFacts.version(head),
        title = meta("Title"),
        author = meta("Author"),
        subject = meta("Subject"),
        keywords = meta("Keywords"),
        creator = meta("Creator"),
        producer = meta("Producer"),
        createdAtMillis = PdfDates.parse(meta("CreationDate")),
        modifiedAtMillis = PdfDates.parse(meta("ModDate")),
        encrypted = openedWithPassword || PdfFileFacts.encrypted(tail),
        passwordProtected = openedWithPassword,
      )
    }

    /** Le occorrenze di [query] nelle pagine [from]..[to] (senza badare alle maiuscole), al più [limit]. */
    fun search(query: String, from: Int, to: Int, limit: Int): List<FluidViewerPageMatch> = synchronized(lock) {
      check(ptr != 0L) { "Documento chiuso" }
      val out = ArrayList<FluidViewerPageMatch>()
      if (query.isBlank()) return out
      for (index in max(0, from)..min(to, pageCount - 1)) {
        if (out.size >= limit) break
        withPage(index) { p ->
          val transform = PageTransform.of(p)
          val tp = document.loadTextPage(ptr, p)
          if (tp != 0L) try {
            val handle = textPage.findStart(tp, query, 0, 0)
            if (handle != 0L) try {
              while (out.size < limit && find.findNext(handle)) {
                val start = find.getSchResultIndex(handle)
                val length = find.getSchCount(handle)
                val rects = textPage.textCountRects(tp, start, length).coerceIn(0, 64)
                val bounds = (0 until rects).mapNotNull { k ->
                  val r = textPage.textGetRect(tp, k)
                  if (r.size < 4) null else transform.rect(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toDouble())
                }
                out += FluidViewerPageMatch(index, bounds)
              }
            } finally {
              try { find.closeFind(handle) } catch (_: RuntimeException) { }
            }
          } finally {
            try { textPage.closeTextPage(tp) } catch (_: RuntimeException) { }
          }
        }
      }
      out
    }
  }

  /**
   * Da punti della pagina (l'origine in basso a sinistra del PDF) a frazioni della pagina come la si vede: la
   * trasformazione della resa (`FPDF_PageToDevice`) letta su tre punti, quindi con la rotazione del documento.
   */
  internal class PageTransform private constructor(
    private val x0: Double, private val y0: Double,
    private val xx: Double, private val xy: Double,
    private val yx: Double, private val yy: Double,
  ) {
    /** Il riquadro fra i punti ([x1], [y1]) e ([x2], [y2]), in frazioni ordinate. */
    fun rect(x1: Double, y1: Double, x2: Double, y2: Double): Rect {
      val ax = x0 + xx * x1 + yx * y1
      val ay = y0 + xy * x1 + yy * y1
      val bx = x0 + xx * x2 + yx * y2
      val by = y0 + xy * x2 + yy * y2
      return Rect(
        min(ax, bx).toFloat().coerceIn(0f, 1f), min(ay, by).toFloat().coerceIn(0f, 1f),
        max(ax, bx).toFloat().coerceIn(0f, 1f), max(ay, by).toFloat().coerceIn(0f, 1f),
      )
    }

    companion object {
      private const val Scale = 16
      private const val Step = 1000.0

      fun of(p: Long): PageTransform {
        val w = (page.getPageWidthPoint(p).coerceAtLeast(1) * Scale)
        val h = (page.getPageHeightPoint(p).coerceAtLeast(1) * Scale)
        fun device(x: Double, y: Double): Pair<Double, Double> {
          val d = page.pageCoordsToDevice(p, 0, 0, w, h, 0, x, y)
          return d[0].toDouble() / w to d[1].toDouble() / h
        }
        val origin = device(0.0, 0.0)
        val ex = device(Step, 0.0)
        val ey = device(0.0, Step)
        return PageTransform(
          origin.first, origin.second,
          (ex.first - origin.first) / Step, (ex.second - origin.second) / Step,
          (ey.first - origin.first) / Step, (ey.second - origin.second) / Step,
        )
      }
    }
  }

  /** I primi e gli ultimi byte del file, per la versione e la cifratura: dal file, senza i blocchi. */
  private fun readEnds(reader: PdfFileReader): Pair<ByteArray, ByteArray> = try {
    val size = reader.length
    reader.readDirect(0, min(1024L, size).toInt()) to reader.readDirect(max(0L, size - TailBytes), min(TailBytes, size).toInt())
  } catch (_: Exception) {
    ByteArray(0) to ByteArray(0)
  }

  private const val White = 0xFFFFFFFF.toInt()
  private const val UrlChars = 2048
  private const val TailBytes = 64L * 1024
  /** Le stesse misure della coda di engine-viewer: al più 12 MP, un lato al più 16384 px. */
  private const val MaxPixels = 12_000_000L
  private const val MaxSide = 16_384

  /** Vero se il descrittore si legge con `pread` (un file vero, non una pipe). */
  fun seekable(descriptor: ParcelFileDescriptor): Boolean = try {
    Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_CUR)
    true
  } catch (_: Exception) {
    false
  }

}
