package dev.antigravity.fluidengine.files

import java.util.Locale

/**
 * F8.90 (E-62 di Pampa Archive) · Una lista **immutabile a pezzi** di circa [ChunkSize] voci. Aggiungere in fondo,
 * infilare al loro posto, cambiare o togliere voci rende una lista **nuova** che riusa i pezzi non toccati; la lista di
 * prima resta intera e uguale (Compose la può leggere quante volte vuole, anche mentre se ne fa un'altra). Il costo di
 * una pagina non cresce con le voci già arrivate, salvo un riferimento per pezzo (circa 780 per 200.000 voci).
 */
internal class FluidChunkedList<T> private constructor(
  private val chunks: Array<Array<Any?>>,
  /** `ends[i]`: quante voci stanno nei pezzi fino a `i` compreso. Nessun pezzo è vuoto. */
  private val ends: IntArray,
) : AbstractList<T>(), RandomAccess {
  override val size: Int get() = if (ends.isEmpty()) 0 else ends[ends.size - 1]

  override fun get(index: Int): T {
    if (index < 0 || index >= size) throw IndexOutOfBoundsException("index $index, size $size")
    val chunk = chunkOf(index)
    return item(chunks[chunk], index - startOf(chunk))
  }

  /** Pezzo dopo pezzo: leggere tutta la lista non cerca il pezzo a ogni voce. */
  override fun iterator(): Iterator<T> = object : Iterator<T> {
    private var chunk = 0
    private var at = 0

    override fun hasNext(): Boolean = chunk < chunks.size

    override fun next(): T {
      if (!hasNext()) throw NoSuchElementException()
      val value = item(chunks[chunk], at)
      if (++at == chunks[chunk].size) {
        chunk++
        at = 0
      }
      return value
    }
  }

  /** Questa lista con [added] in fondo. */
  fun appended(added: List<T>): FluidChunkedList<T> {
    if (added.isEmpty()) return this
    val out = ArrayList<Array<Any?>>(chunks.size + added.size / ChunkSize + 1)
    out.addAll(chunks)
    var next = 0
    // L'ultimo pezzo si riempie fino alla misura (in una copia: quello di prima non si tocca).
    val last = out.lastOrNull()
    if (last != null && last.size < ChunkSize) {
      next = minOf(ChunkSize - last.size, added.size)
      val filled = last.copyOf(last.size + next)
      for (i in 0 until next) filled[last.size + i] = added[i]
      out[out.size - 1] = filled
    }
    while (next < added.size) {
      val start = next
      val chunk = arrayOfNulls<Any?>(minOf(ChunkSize, added.size - start))
      for (i in chunk.indices) chunk[i] = added[start + i]
      out.add(chunk)
      next += chunk.size
    }
    return of(out)
  }

  /**
   * Questa lista, già in ordine secondo [order], con [added] (nello stesso ordine) ognuno al suo posto; a parità, dopo le
   * voci che c'erano. Si rifanno solo i pezzi in cui entra qualcosa.
   */
  fun merged(added: List<T>, order: Comparator<in T>): FluidChunkedList<T> {
    if (added.isEmpty()) return this
    if (chunks.isEmpty() || order.compare(get(size - 1), added[0]) <= 0) return appended(added)
    val out = ArrayList<Array<Any?>>(chunks.size + 2)
    var next = 0
    for (c in chunks.indices) {
      val chunk = chunks[c]
      val from = next
      // In questo pezzo vanno quelle che stanno prima della sua ultima voce; nell'ultimo pezzo tutte le restanti.
      if (c == chunks.size - 1) next = added.size
      else while (next < added.size && order.compare(added[next], item(chunk, chunk.size - 1)) < 0) next++
      if (from == next) {
        out.add(chunk)
        continue
      }
      val grown = arrayOfNulls<Any?>(chunk.size + next - from)
      var read = 0
      var write = 0
      for (i in from until next) {
        val value = added[i]
        var low = read
        var high = chunk.size
        while (low < high) {
          val middle = (low + high) ushr 1
          if (order.compare(item(chunk, middle), value) <= 0) low = middle + 1 else high = middle
        }
        chunk.copyInto(grown, write, read, low)
        write += low - read
        read = low
        grown[write++] = value
      }
      chunk.copyInto(grown, write, read, chunk.size)
      // Un pezzo cresciuto oltre il doppio si divide in parti uguali, di almeno una misura.
      if (grown.size <= 2 * ChunkSize) {
        out.add(grown)
      } else {
        val parts = grown.size / ChunkSize
        for (part in 0 until parts) out.add(grown.copyOfRange(grown.size * part / parts, grown.size * (part + 1) / parts))
      }
    }
    return of(out)
  }

  /** Questa lista con le voci di [replaced] cambiate e quelle di [removed] tolte (posti di **questa** lista). */
  fun edited(replaced: Map<Int, T>, removed: Set<Int>): FluidChunkedList<T> {
    if (replaced.isEmpty() && removed.isEmpty()) return this
    val touched = HashSet<Int>()
    for (index in replaced.keys) touched.add(chunkOf(index))
    for (index in removed) touched.add(chunkOf(index))
    val out = ArrayList<Array<Any?>>(chunks.size)
    for (c in chunks.indices) {
      val chunk = chunks[c]
      if (c !in touched) {
        out.add(chunk)
        continue
      }
      val start = startOf(c)
      val kept = ArrayList<Any?>(chunk.size)
      for (i in chunk.indices) {
        val index = start + i
        if (index !in removed) kept.add(replaced[index] ?: chunk[i])
      }
      if (kept.isNotEmpty()) out.add(kept.toTypedArray())
    }
    return of(out)
  }

  /** Per le prove: quanti pezzi di [other] sono **lo stesso oggetto** qui (non ricopiati), e quanti pezzi ha questa. */
  fun sharedChunks(other: FluidChunkedList<T>): Int {
    val mine = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Array<Any?>, Boolean>())
    mine.addAll(chunks)
    return other.chunks.count { it in mine }
  }

  /** Per le prove: quanti pezzi. */
  val chunkCount: Int get() = chunks.size

  @Suppress("UNCHECKED_CAST")
  private fun item(chunk: Array<Any?>, at: Int): T = chunk[at] as T

  private fun startOf(chunk: Int): Int = if (chunk == 0) 0 else ends[chunk - 1]

  /** Il pezzo che contiene [index]: il primo che finisce dopo. */
  private fun chunkOf(index: Int): Int {
    var low = 0
    var high = ends.size - 1
    while (low < high) {
      val middle = (low + high) ushr 1
      if (ends[middle] > index) high = middle else low = middle + 1
    }
    return low
  }

  companion object {
    /** Le voci di un pezzo: 256, a occhio (3 dicembre 2026). Un pezzo con voci infilate arriva fino al doppio. */
    const val ChunkSize = 256

    private val Empty = FluidChunkedList<Any?>(emptyArray(), IntArray(0))

    @Suppress("UNCHECKED_CAST")
    fun <T> empty(): FluidChunkedList<T> = Empty as FluidChunkedList<T>

    fun <T> from(items: List<T>): FluidChunkedList<T> = empty<T>().appended(items)

    private fun <T> of(chunks: List<Array<Any?>>): FluidChunkedList<T> {
      if (chunks.isEmpty()) return empty()
      val ends = IntArray(chunks.size)
      var total = 0
      for (i in chunks.indices) {
        total += chunks[i].size
        ends[i] = total
      }
      return FluidChunkedList(chunks.toTypedArray(), ends)
    }
  }
}

/**
 * Ciò che il browser fa **da sé** sulle righe di una cartella: l'ordine che la sorgente non dà ([sort]; null: vale
 * quello d'arrivo) e le parole cercate in memoria ([words]; vuote: tutte).
 */
internal data class FluidFolderView(val sort: FluidFileSort?, val words: List<String>) {
  /** Vero se si vede tutto ciò che è arrivato, com'è arrivato. */
  val asArrived: Boolean get() = sort == null && words.isEmpty()
}

/**
 * F8.90 (E-62) · **Le righe di una cartella, tutte insieme** e immutabili: quelle arrivate ([loaded], nell'ordine
 * d'arrivo), quelle che si vedono ([items]) e fra queste i file per il visore ([files]), secondo [view]. Lo stato della
 * cartella ne tiene una sola e la cambia in un colpo.
 *
 * Una pagina che arriva o una voce che cambia si aggiornano **solo dove toccano**; si rifà tutto soltanto quando cambia
 * [view] (un altro ordine, un'altra ricerca). L'ordine d'arrivo di ogni id sta in `positions` (lo tiene lo stato, sul
 * filo principale): a parità decide quello, come l'ordinamento stabile di prima.
 */
internal class FluidFolderRows private constructor(
  val view: FluidFolderView,
  val loaded: FluidChunkedList<FluidFileItem>,
  val items: FluidChunkedList<FluidFileItem>,
  val files: FluidChunkedList<FluidFileItem>,
) {
  /** Queste righe viste in un altro modo. Una lista che viene uguale resta quella di prima. */
  fun viewedAs(view: FluidFolderView, locale: Locale): FluidFolderRows {
    if (view == this.view) return this
    val items = if (view.asArrived) {
      loaded
    } else {
      val ordered: List<FluidFileItem> = view.sort?.let { loaded.sortedWith(it.comparator(locale)) } ?: loaded
      FluidChunkedList.from(if (view.words.isEmpty()) ordered else ordered.filter { shows(view, it, locale) })
    }
    val files = FluidChunkedList.from(items.filter { isViewable(it) })
    return FluidFolderRows(view, loaded, if (items == this.items) this.items else items,
      if (files == this.files) this.files else files)
  }

  /** Con [added] (id mai visti, già in `positions`) arrivati in fondo. Senza niente di nuovo, queste stesse righe. */
  fun appended(added: List<FluidFileItem>, positions: Map<String, Int>, locale: Locale): FluidFolderRows {
    if (added.isEmpty()) return this
    val grown = loaded.appended(added)
    var shown = if (view.words.isEmpty()) added else added.filter { shows(view, it, locale) }
    val sort = view.sort
    val items: FluidChunkedList<FluidFileItem>
    val files: FluidChunkedList<FluidFileItem>
    if (sort == null) {
      items = if (view.asArrived) grown else this.items.appended(shown)
      files = this.files.appended(shown.filter { isViewable(it) })
    } else {
      val order = order(positions, locale)
      shown = shown.sortedWith(order)
      items = this.items.merged(shown, order)
      files = this.files.merged(shown.filter { isViewable(it) }, order)
    }
    return FluidFolderRows(view, grown, items, files)
  }

  /** Con le voci di [changes] (prima, dopo: stesso id) cambiate. */
  fun updated(changes: List<Pair<FluidFileItem, FluidFileItem>>, positions: Map<String, Int>, locale: Locale): FluidFolderRows {
    if (changes.isEmpty()) return this
    val edited = loaded.edited(changes.associate { (_, new) -> positions.getValue(new.id) to new }, emptySet())
    val order = order(positions, locale)
    val items = if (view.asArrived) edited else this.items.changed(changes, order) { shows(view, it, locale) }
    val files = this.files.changed(changes, order) { isViewable(it) && shows(view, it, locale) }
    return FluidFolderRows(view, edited, items, files)
  }

  /** L'ordine di ciò che si vede: quello fatto qui e poi quello d'arrivo, che non ha mai due voci pari. */
  private fun order(positions: Map<String, Int>, locale: Locale): Comparator<FluidFileItem> {
    val arrival = Comparator<FluidFileItem> { a, b -> positions.getValue(a.id).compareTo(positions.getValue(b.id)) }
    return view.sort?.comparator(locale)?.then(arrival) ?: arrival
  }

  /**
   * Una lista in ordine ([order]) delle voci che [belongs] ammette, dopo [changes]. Una voce che resta al suo posto si
   * cambia lì; una che l'ordine sposta esce e rientra; una che non risponde più esce, una che ora risponde entra.
   */
  private fun FluidChunkedList<FluidFileItem>.changed(
    changes: List<Pair<FluidFileItem, FluidFileItem>>,
    order: Comparator<FluidFileItem>,
    belongs: (FluidFileItem) -> Boolean,
  ): FluidChunkedList<FluidFileItem> {
    val replaced = HashMap<Int, FluidFileItem>()
    val removed = HashSet<Int>()
    val entering = ArrayList<FluidFileItem>()
    for ((old, new) in changes) {
      val stays = belongs(new)
      if (!belongs(old)) {
        if (stays) entering.add(new)
        continue
      }
      val at = binarySearch(old, order)
      check(at >= 0) { "FluidFileFolderState: la voce ${old.id} non è al suo posto" }
      if (stays && order.compare(old, new) == 0) {
        replaced[at] = new
      } else {
        removed.add(at)
        if (stays) entering.add(new)
      }
    }
    return edited(replaced, removed).merged(entering.sortedWith(order), order)
  }

  companion object {
    fun empty(view: FluidFolderView): FluidFolderRows =
      FluidFolderRows(view, FluidChunkedList.empty(), FluidChunkedList.empty(), FluidChunkedList.empty())

    private fun shows(view: FluidFolderView, item: FluidFileItem, locale: Locale): Boolean =
      fluidFileMatches(item, view.words, locale)

    /** I file che il visore sfoglia. */
    private fun isViewable(item: FluidFileItem): Boolean = !item.isFolder && item.uri != null
  }
}
