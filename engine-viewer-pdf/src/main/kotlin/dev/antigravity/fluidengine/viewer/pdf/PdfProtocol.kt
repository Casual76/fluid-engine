package dev.antigravity.fluidengine.viewer.pdf

import android.os.IBinder
import android.os.Parcel
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch

/**
 * F8.31 · Il protocollo fra l'app e il processo isolato del motore PDF: un `Binder` scritto a mano (niente AIDL), una
 * transazione per domanda. Ogni risposta comincia con lo stato ([Status]); dopo uno stato diverso da `Ok` viene un
 * messaggio. Le coordinate viaggiano già in frazioni della pagina, come le vuole il preset.
 *
 * Il processo isolato non si fida dell'app e l'app non si fida di lui: le risposte si leggono con tetti (quante voci,
 * quanti caratteri) e un valore fuori misura vale «documento rotto», mai un'eccezione che arriva alla pagina.
 */
internal object PdfProtocol {
  const val Descriptor: String = "dev.antigravity.fluidengine.viewer.pdf.FluidPdfEngine/1"

  const val Open: Int = IBinder.FIRST_CALL_TRANSACTION
  const val Close: Int = IBinder.FIRST_CALL_TRANSACTION + 1
  const val PageSize: Int = IBinder.FIRST_CALL_TRANSACTION + 2
  const val Render: Int = IBinder.FIRST_CALL_TRANSACTION + 3
  const val Text: Int = IBinder.FIRST_CALL_TRANSACTION + 4
  const val Links: Int = IBinder.FIRST_CALL_TRANSACTION + 5
  const val Outline: Int = IBinder.FIRST_CALL_TRANSACTION + 6
  const val Search: Int = IBinder.FIRST_CALL_TRANSACTION + 7
  /** Solo nelle app di debug: il processo isolato esce come se un PDF l'avesse fatto cadere (le prove). */
  const val Exit: Int = IBinder.FIRST_CALL_TRANSACTION + 8
  /** Chi è il processo: isolato, uid, e se legge un file dell'app (le prove dell'isolamento). */
  const val Probe: Int = IBinder.FIRST_CALL_TRANSACTION + 9
  /**
   * F8.31c · L'app dà al processo, subito dopo il legame, il suo ascoltatore ([ListenerDescriptor]): prima di uscire per la
   * guardia il processo gli dice perché ([LastWords]), così l'app distingue un file lento da un PDF ostile.
   */
  const val Listen: Int = IBinder.FIRST_CALL_TRANSACTION + 10
  /** F8.31c · Solo nelle app di debug: le soglie della guardia per le prove ([PdfGuard.Limits]). */
  const val Tune: Int = IBinder.FIRST_CALL_TRANSACTION + 11
  /** F8.31c · Solo nelle app di debug: il motore gira a vuoto per un tempo dato, senza leggere il file (la prova della guardia). */
  const val Spin: Int = IBinder.FIRST_CALL_TRANSACTION + 12

  /** La prima e l'ultima domanda che il processo conosce. */
  const val FirstCode: Int = Open
  const val LastCode: Int = Spin

  /** F8.31c · L'ascoltatore dell'app: una sola chiamata, senza risposta (`FLAG_ONEWAY`). */
  const val ListenerDescriptor: String = "dev.antigravity.fluidengine.viewer.pdf.FluidPdfEngineListener/1"
  const val LastWords: Int = IBinder.FIRST_CALL_TRANSACTION

  /** F8.31c · Perché la guardia ferma il processo ([LastWords]). */
  object ExitReason {
    /** Il motore lavora da [PdfGuard.Limits.idleMillis] senza leggere il file: un PDF fatto per non finire mai. */
    const val Idle = 1
    /** Una lettura del file non torna da [PdfGuard.Limits.stalledReadMillis]: il file non risponde, il PDF non c'entra. */
    const val StalledRead = 2
    /** La domanda dura oltre [PdfGuard.Limits.callMillis] pur leggendo: un file troppo lento per questa pagina. */
    const val TooLong = 3
  }

  /** Gli stati di una risposta. */
  object Status {
    const val Ok = 0
    /** Serve una password, e non è stata data. */
    const val NeedsPassword = 1
    /** La password data è sbagliata. */
    const val WrongPassword = 2
    /** Il file non è un PDF che il motore sa aprire, o è rotto. */
    const val Corrupt = 3
    /** Il motore non c'è (la libreria nativa non si carica su questo dispositivo). */
    const val Unavailable = 4
    /** Una domanda sbagliata (una pagina fuori misura). */
    const val Failed = 5
    /**
     * F8.31c · Il file non si legge da questo processo e non tornerà a leggersi: all'apertura un descrittore che il processo
     * isolato non può leggere (o la cassaforte già chiusa); dopo, la revoca (il documento laggiù è già chiuso).
     */
    const val Unreadable = 6
    /** F8.31c · Il documento non è aperto nel processo (chiuso dalla memoria o dopo un errore): l'app lo riapre. */
    const val NotOpen = 7
    /** F8.31c · Una lettura del file è fallita anche dopo i tentativi (un errore passeggero): il documento resta aperto. */
    const val Retry = 8
  }

  /** I tetti di ciò che si accetta dall'altra parte. */
  const val MaxTextChars: Int = 200_000
  const val MaxLinks: Int = 2_000
  const val MaxOutline: Int = 5_000
  const val MaxOutlineDepth: Int = 32
  const val MaxMatches: Int = 2_000
  const val MaxStringChars: Int = 4_096

  fun writeRect(out: Parcel, r: Rect) {
    out.writeFloat(r.left); out.writeFloat(r.top); out.writeFloat(r.right); out.writeFloat(r.bottom)
  }

  fun readRect(input: Parcel): Rect {
    val l = input.readFloat()
    val t = input.readFloat()
    val r = input.readFloat()
    val b = input.readFloat()
    require(listOf(l, t, r, b).all { it.isFinite() }) { "Riquadro non finito" }
    return Rect(l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
  }

  fun writeText(out: Parcel, layout: FluidPageTextLayout) {
    out.writeString(layout.text)
    val boxes = FloatArray(layout.text.length * 4)
    for (i in layout.text.indices) layout.box(i)?.let { r ->
      boxes[i * 4] = r.left; boxes[i * 4 + 1] = r.top; boxes[i * 4 + 2] = r.right; boxes[i * 4 + 3] = r.bottom
    }
    out.writeFloatArray(boxes)
  }

  fun readText(input: Parcel): FluidPageTextLayout {
    val text = input.readString().orEmpty()
    require(text.length <= MaxTextChars) { "Testo della pagina oltre il tetto" }
    val boxes = input.createFloatArray() ?: FloatArray(0)
    require(boxes.size == text.length * 4) { "Riquadri del testo che non tornano" }
    for (i in boxes.indices) {
      val v = boxes[i]
      boxes[i] = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
    }
    return FluidPageTextLayout(text, boxes)
  }

  fun writeLinks(out: Parcel, links: List<FluidPageLink>) {
    val shown = links.take(MaxLinks)
    out.writeInt(shown.size)
    for (link in shown) {
      writeRect(out, link.bounds)
      out.writeInt(link.page ?: -1)
      out.writeFloat(link.top ?: Float.NaN)
      out.writeString(link.uri)
    }
  }

  fun readLinks(input: Parcel): List<FluidPageLink> {
    val n = input.readInt()
    require(n in 0..MaxLinks) { "Collegamenti fuori misura: $n" }
    return List(n) {
      val bounds = readRect(input)
      val page = input.readInt().takeIf { it >= 0 }
      val top = input.readFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
      val uri = input.readString()?.take(MaxStringChars)
      FluidPageLink(bounds, page, top, uri)
    }
  }

  /** L'indice viaggia appiattito: profondità, titolo, pagina (-1 nessuna), in ordine di lettura. */
  fun writeOutline(out: Parcel, items: List<FluidPageOutlineItem>) {
    val flat = items.flatMap { it.flatten() }.take(MaxOutline)
    out.writeInt(flat.size)
    for ((depth, item) in flat) {
      out.writeInt(depth)
      out.writeString(item.title.take(MaxStringChars))
      out.writeInt(item.page ?: -1)
    }
  }

  fun readOutline(input: Parcel): List<FluidPageOutlineItem> {
    val n = input.readInt()
    require(n in 0..MaxOutline) { "Indice fuori misura: $n" }
    val flat = List(n) {
      val depth = input.readInt()
      require(depth in 0 until MaxOutlineDepth) { "Profondità dell'indice fuori misura: $depth" }
      Triple(depth, input.readString().orEmpty().take(MaxStringChars), input.readInt().takeIf { it >= 0 })
    }
    return outlineTree(flat)
  }

  /** Dall'indice appiattito all'albero: una voce più profonda di un livello rispetto alla precedente è sua figlia. */
  fun outlineTree(flat: List<Triple<Int, String, Int?>>): List<FluidPageOutlineItem> {
    class Node(val title: String, val page: Int?, val children: MutableList<Node> = mutableListOf())
    val roots = mutableListOf<Node>()
    val stack = ArrayList<Node>()
    for ((depth, title, page) in flat) {
      val node = Node(title, page)
      val level = depth.coerceAtMost(stack.size)
      while (stack.size > level) stack.removeAt(stack.lastIndex)
      if (stack.isEmpty()) roots += node else stack.last().children += node
      stack += node
    }
    fun Node.item(): FluidPageOutlineItem = FluidPageOutlineItem(title, page, children.map { it.item() })
    return roots.map { it.item() }
  }

  fun writeMatches(out: Parcel, matches: List<FluidViewerPageMatch>) {
    val shown = matches.take(MaxMatches)
    out.writeInt(shown.size)
    for (m in shown) {
      out.writeInt(m.page)
      out.writeInt(m.bounds.size)
      m.bounds.forEach { writeRect(out, it) }
    }
  }

  fun readMatches(input: Parcel): List<FluidViewerPageMatch> {
    val n = input.readInt()
    require(n in 0..MaxMatches) { "Risultati fuori misura: $n" }
    return List(n) {
      val page = input.readInt()
      require(page >= 0) { "Pagina negativa" }
      val rects = input.readInt()
      require(rects in 0..256) { "Riquadri di un risultato fuori misura: $rects" }
      FluidViewerPageMatch(page, List(rects) { readRect(input) })
    }
  }

  fun writeProperties(out: Parcel, p: FluidPdfProperties) {
    out.writeInt(p.pageCount)
    out.writeString(p.version)
    for (s in listOf(p.title, p.author, p.subject, p.keywords, p.creator, p.producer)) out.writeString(s?.take(MaxStringChars))
    out.writeLong(p.createdAtMillis ?: Long.MIN_VALUE)
    out.writeLong(p.modifiedAtMillis ?: Long.MIN_VALUE)
    out.writeInt(if (p.encrypted) 1 else 0)
    out.writeInt(if (p.passwordProtected) 1 else 0)
  }

  fun readProperties(input: Parcel): FluidPdfProperties {
    val pages = input.readInt()
    require(pages >= 0) { "Pagine negative" }
    val version = input.readString()?.take(8)
    val texts = List(6) { input.readString()?.take(MaxStringChars)?.trim()?.takeIf { it.isNotEmpty() } }
    val created = input.readLong().takeIf { it != Long.MIN_VALUE }
    val modified = input.readLong().takeIf { it != Long.MIN_VALUE }
    val encrypted = input.readInt() == 1
    val password = input.readInt() == 1
    return FluidPdfProperties(pages, version, texts[0], texts[1], texts[2], texts[3], texts[4], texts[5], created, modified,
      encrypted, password)
  }
}
