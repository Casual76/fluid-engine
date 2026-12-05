package dev.antigravity.fluidengine.files

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

/**
 * Come si mostra una cartella: **Icone** (la griglia con le miniature vere) o **Elenco**, i due modi di File di iOS 26
 * («Colonne» è dell'iPad e non c'è). Non è un `enum` (regola 3.11).
 */
@Immutable
@JvmInline
value class FluidFileLayout private constructor(private val id: Int) {
  override fun toString(): String = if (id == ListId) "List" else "Grid"

  companion object {
    private const val GridId = 0
    private const val ListId = 1

    val Grid: FluidFileLayout = FluidFileLayout(GridId)
    val List: FluidFileLayout = FluidFileLayout(ListId)
  }
}

/**
 * **Una cartella aperta**: gli elementi arrivati finora dalla sua [source], pagina dopo pagina, l'ordine, la ricerca,
 * l'errore con «Riprova». Lo tiene [FluidFileBrowserState], così tornando indietro la cartella è ancora lì, allo
 * stesso punto ([listState]).
 *
 * - **A pagine**: la prima pagina all'apertura ([start]), le altre quando la lista si avvicina alla fine ([loadMore]).
 *   [complete] è vero quando la sorgente non ne ha altre. Finché non è arrivato nessun elemento (pagine vuote con un
 *   seguito) lo stato chiede da sé la pagina dopo, fino al primo elemento, alla fine o a un errore (R7-C1). Un id già arrivato che una pagina dopo ripete (un segno a
 *   spostamento, una cartella che cambia mentre si scorre) non entra una seconda volta (R3).
 * - **L'ordine** ([sortBy]): una sorgente che sa dare quell'ordine ([FluidFileSource.sortKeys]) si rilegge
 *   dall'inizio; per le altre si riordina in memoria.
 * - **La ricerca** ([search]): una sorgente che cerca da sé riceve le parole; per le altre si legge tutta la cartella e
 *   si filtrano i nomi, senza badare a maiuscole e accenti. [items] è ciò che si vede, [files] solo i file (per il
 *   visore, nello stesso ordine).
 * - **Lenta e fallibile**: [loading] mentre aspetta; [failure] se la sorgente ha lanciato (le righe già arrivate
 *   restano), e [retry] riprova dal punto in cui si era fermata.
 * - **Incompleta** ([unread], F8.43, E-24): quanti elementi la sorgente non è riuscita a leggere, sommati su tutte le
 *   pagine arrivate, e il perché.
 * - **Ripartita da capo** (F8.56, E-40): una pagina con [FluidFilePage.restarted] apre una lettura nuova della sorgente:
 *   il conto dei non letti riparte da zero e i segni già usati tornano validi; le righe arrivate restano. Più di
 *   [MaxRestarts] pagine ripartite di fila sono un errore ([failure]), con «Riprova».
 * - **La pagina dopo** (F8.43, E-21): chi la chiede da un effetto lo lega a [pagesRead], che cresce a ogni pagina
 *   arrivata, anche a una fatta solo di elementi già visti; [loadedCount] in quel caso non cambia. Lo fa da sé
 *   [FluidFileLoadMoreRow].
 * - **Cartelle enormi** (F8.90, E-62): [items] e [files] sono liste immutabili a pezzi, e una pagina costa quanto la
 *   pagina, non quanto ciò che è già arrivato (anche con l'ordine o la ricerca fatti qui). Solo un cambio d'ordine o di
 *   ricerca le rifà da capo.
 * - **Una voce che cambia** ([updateItem], F8.90, E-62): per esempio un indirizzo scaduto e riemesso, senza rileggere.
 *
 * Lo stato si usa dal filo principale, come lo sfoglia-file.
 */
@Stable
class FluidFileFolderState internal constructor(
  val source: FluidFileSource,
  val folder: String?,
  val name: String,
  private val scope: CoroutineScope,
  initialSort: FluidFileSort,
  private val locale: Locale = Locale.getDefault(),
  /** La ricerca di prima di una ricreazione (R4): la prima lettura la usa gia'. */
  initialQuery: String = "",
) {
  var sort: FluidFileSort by mutableStateOf(initialSort)
    private set
  var query: String by mutableStateOf(initialQuery)
    private set
  var loading: Boolean by mutableStateOf(false)
    private set
  var failure: Throwable? by mutableStateOf(null)
    private set
  var complete: Boolean by mutableStateOf(false)
    private set

  /**
   * Gli elementi che la sorgente non è riuscita a leggere in questa lettura della cartella, sommati pagina per pagina
   * ([FluidFilePage.unread]); null se non ne manca nessuno. Si azzera rileggendo da capo ([refresh]) e quando è la
   * sorgente a ripartire da capo ([FluidFilePage.restarted], F8.56).
   */
  var unread: FluidFileUnread? by mutableStateOf(null)
    private set

  /**
   * Quante pagine sono arrivate dalla sorgente da quando la cartella è aperta, **comprese** quelle senza elementi nuovi
   * (F8.43, E-21). Non torna mai indietro, nemmeno rileggendo da capo: un effetto che chiede la pagina dopo si lega a
   * questo numero, e riparte a ogni pagina che arriva.
   */
  var pagesRead: Int by mutableIntStateOf(0)
    private set

  /** Il punto della lista, che resta quando si torna alla cartella. */
  val listState: LazyListState = LazyListState()

  /**
   * Il posto d'arrivo di ogni id: serve a scartare quelli che una pagina dopo ripete e a trovare una voce da cambiare.
   * Si legge e si scrive solo sul principale.
   */
  private val positions = HashMap<String, Int>()
  /** Le righe, arrivate e in vista: un valore immutabile solo, cambiato in un colpo ([FluidFolderRows]). */
  private var rows by mutableStateOf(FluidFolderRows.empty(view()), referentialEqualityPolicy())
  private val consumedCursors = HashSet<String>()
  private var next: String? = null
  private var job: Job? = null
  private var generation = 0
  private var wantsAll = needsAll()
  /** Le pagine ripartite da capo ([FluidFilePage.restarted]) arrivate di fila. */
  private var restartsInRow = 0

  /**
   * Le righe come si vedono adesso: [rows], o rifatte se è cambiato ciò che il browser fa da sé (l'ordine in memoria, le
   * parole cercate). Si rifanno solo se qualcuno le legge, come prima: cambiare ordine a tutte le cartelle aperte non
   * riordina quelle che non si vedono. La pagina o il cambio dopo partono da qui.
   */
  private val shown by derivedStateOf { rows.viewedAs(view(), locale) }
  private val shownItems: List<FluidFileItem> by derivedStateOf { shown.items }
  private val shownFiles: List<FluidFileItem> by derivedStateOf { shown.files }

  /**
   * Gli elementi che si vedono: nell'ordine scelto e, se c'è una ricerca, solo quelli che rispondono. La lista è
   * immutabile: quando qualcosa cambia ne arriva un'altra, e quella di prima resta com'era.
   */
  val items: List<FluidFileItem> get() = shownItems

  /** Solo i file di [items], nello stesso ordine: le pagine del visore. Immutabile come [items]. */
  val files: List<FluidFileItem> get() = shownFiles

  /** Quanti elementi sono arrivati dalla sorgente (prima della ricerca). */
  val loadedCount: Int get() = rows.loaded.size

  /** Apre la cartella: la prima pagina, se non c'è ancora niente. */
  fun start() {
    if (rows.loaded.isEmpty() && !loading && !complete && failure == null) loadMore()
  }

  /** La pagina dopo, se c'è e se non se ne sta già leggendo una. Dopo un errore serve [retry]. */
  fun loadMore() {
    if (loading || complete || failure != null) return
    val token = generation
    loading = true
    job = scope.launch {
      try {
        val page = source.list(FluidFileQuery(folder, sort, next, FluidFileQuery.DefaultLimit,
          query.takeIf { source.searches && it.isNotBlank() }))
        if (token != generation) return@launch
        // E-40: pagine ripartite da capo una dopo l'altra, senza mai una pagina in avanti: la sorgente non finirebbe. Si
        // ferma come per un segno ripetuto, con «Riprova».
        restartsInRow = if (page.restarted) restartsInRow + 1 else 0
        if (restartsInRow > MaxRestarts) throw IOException("La sorgente riparte da capo senza andare avanti")
        val following = page.next
        if (page.restarted) {
          // E-40: una lettura nuova ha i suoi segni: quelli di prima, anche quello appena chiesto, possono tornare.
          consumedCursors.clear()
        } else {
          if (following != null && (following == next || following in consumedCursors))
            throw IOException("La sorgente ha ripetuto il cursore della cartella")
          next?.let { consumedCursors.add(it) }
        }
        // R3: un id gia' arrivato in questa lettura non entra due volte (una sorgente col segno a spostamento, o che
        // cambia mentre si scorre). Due chiavi uguali farebbero cadere la lista pigra; come il feed di engine-media.
        append(page.items)
        next = page.next
        complete = page.next == null
        // E-24: i conti si sommano, il motivo resta quello della prima pagina che ne ha uno. E-40: una lettura ripartita
        // conta da capo, i non letti di prima li ritrova lei.
        if (page.restarted) unread = null
        page.unread?.let { unread = unread?.plus(it) ?: it }
        pagesRead++
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        if (token == generation) failure = error
      } finally {
        if (token == generation) loading = false
      }
      // R7-C1 (W1 5): finché non è arrivato niente (una prima pagina vuota con un seguito: un inventario che comincia con
      // elementi non leggibili) non c'è una riga verso cui scorrere, e nessuno chiederebbe la pagina dopo: la chiede lo
      // stato, fino al primo elemento, alla fine o a un errore. Una sorgente che ripete il segno si ferma con «Riprova».
      if (token == generation && (wantsAll || rows.loaded.isEmpty()) && !complete && failure == null) loadMore()
    }
  }

  /** Riprova dopo un errore, dal punto in cui ci si era fermati. */
  fun retry() {
    failure = null
    restartsInRow = 0
    loadMore()
  }

  /** Rilegge la cartella dall'inizio (la sorgente ha avvisato che è cambiata, o è cambiato l'ordine). */
  fun refresh() {
    generation++
    job?.cancel()
    loading = false
    failure = null
    complete = false
    unread = null
    next = null
    positions.clear()
    rows = FluidFolderRows.empty(view())
    consumedCursors.clear()
    restartsInRow = 0
    // R2: tutta la cartella solo se c'è una ricerca da fare in memoria; dopo una ricerca si torna alle pagine.
    wantsAll = needsAll()
    loadMore()
  }

  /**
   * Cambia l'ordine. Lo stesso ordine non fa niente. Si rilegge da capo se l'ordine della sorgente cambia: verso una
   * chiave che sa dare, o lasciandone una che sapeva dare (le pagine dopo arriverebbero in un altro ordine).
   */
  fun sortBy(sort: FluidFileSort) {
    if (sort == this.sort) return
    val keys = source.sortKeys
    val before = this.sort.key in keys
    this.sort = sort
    if (before || sort.key in keys) refresh()
  }

  /**
   * Cerca [query] nella cartella. Una sorgente che cerca da sé si rilegge con le parole; per le altre si legge il resto
   * della cartella (per trovare anche ciò che non è ancora arrivato) e si filtra in memoria.
   */
  fun search(query: String) {
    if (query == this.query) return
    this.query = query
    wantsAll = needsAll()
    if (source.searches) {
      refresh()
    } else if (wantsAll) {
      loadMore()
    }
  }

  /**
   * F8.90 (E-62 di Pampa Archive) · **Cambia una voce già arrivata** con [item], che ha lo stesso [FluidFileItem.id]:
   * per esempio un indirizzo scaduto e riemesso. La cartella non si rilegge, niente si chiede alla sorgente.
   *
   * La voce resta al suo posto e, avendo lo stesso id, resta anche scelta e la lista non salta. Solo se l'ordine o la
   * ricerca li fa il browser (la sorgente non li sa) e [item] cambia ciò che decidono (il nome, per esempio), la voce va
   * al suo posto nuovo, o esce dai risultati.
   *
   * Vale per le righe di questa lettura: dopo [refresh] la sorgente rende di nuovo i dati suoi. Una pagina dopo che
   * ripete lo stesso id non rimette i dati vecchi. Si chiama dal filo principale, come il resto.
   *
   * ```
   * // Un indirizzo riemesso, senza rileggere la cartella.
   * folder.loadedItem(id)?.let { folder.updateItem(it.copy(uri = nuovoIndirizzo)) }
   * ```
   *
   * @return vero se la voce era fra quelle arrivate; falso, e non cambia niente, se no.
   */
  fun updateItem(item: FluidFileItem): Boolean = updateItems(listOf(item)) == 1

  /**
   * F8.90 (E-62) · Come [updateItem] per tante voci insieme, in un cambio solo: la pagina si ridisegna una volta. Le voci
   * non arrivate si saltano; di due con lo stesso id vale l'ultima.
   *
   * ```
   * folder.updateItems(scaduti.mapNotNull { id -> folder.loadedItem(id)?.copy(uri = indirizzo(id)) })
   * ```
   *
   * @return quante delle voci date erano fra quelle arrivate.
   */
  fun updateItems(items: Collection<FluidFileItem>): Int {
    val fresh = LinkedHashMap<String, FluidFileItem>()
    for (item in items) fresh[item.id] = item
    val loaded = rows.loaded
    var found = 0
    val changes = ArrayList<Pair<FluidFileItem, FluidFileItem>>()
    for ((id, item) in fresh) {
      val at = positions[id] ?: continue
      val old = loaded[at]
      found++
      if (old != item) changes.add(old to item)
    }
    if (changes.isNotEmpty()) rows = shown.updated(changes, positions, locale)
    return found
  }

  /**
   * F8.90 (E-62) · La voce con questo id fra quelle arrivate, com'è adesso (anche se la ricerca non la mostra); null se
   * non è arrivata. Per cambiarne una parte e ridarla a [updateItem].
   */
  fun loadedItem(id: String): FluidFileItem? {
    // Le righe si leggono per prime: chi chiama da un composable si ridisegna anche quando la voce arriva dopo.
    val loaded = rows.loaded
    return positions[id]?.let { loaded.getOrNull(it) }
  }

  /** Una pagina arrivata: gli id nuovi entrano in fondo (o al loro posto, se l'ordine lo fa il browser). */
  private fun append(page: List<FluidFileItem>) {
    val current = shown
    val added = ArrayList<FluidFileItem>(page.size)
    for (item in page) {
      if (item.id !in positions) {
        positions[item.id] = positions.size
        added.add(item)
      }
    }
    rows = current.appended(added, positions, locale)
  }

  private fun view(): FluidFolderView = FluidFolderView(
    sort = sort.takeIf { it.key !in source.sortKeys },
    words = if (source.searches) emptyList() else fluidFileSearchWords(query, locale),
  )

  /** Per cercare in memoria serve tutta la cartella: solo con una ricerca, e solo se la sorgente non cerca da sé. */
  private fun needsAll(): Boolean = query.isNotBlank() && !source.searches

  /** La lista è a [index] di [items]: se manca poco alla fine, chiede la pagina dopo. */
  fun nearEnd(index: Int) {
    if (index >= items.size - PrefetchDistance) loadMore()
  }

  companion object {
    /** A quanti elementi dalla fine si chiede la pagina dopo: 40, a occhio (25 novembre 2026). */
    private const val PrefetchDistance = 40

    /**
     * Quante pagine ripartite da capo ([FluidFilePage.restarted]) si accettano di fila, senza una pagina in avanti, prima
     * di fermarsi con «Riprova»: 8, a occhio (1 dicembre 2026).
     */
    const val MaxRestarts: Int = 8
  }
}
