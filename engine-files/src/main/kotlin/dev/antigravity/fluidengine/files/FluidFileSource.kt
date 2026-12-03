package dev.antigravity.fluidengine.files

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.viewer.FluidThumbnailSource
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * Un file o una cartella di una [FluidFileSource]. [id] è stabile dentro la sorgente (l'id del documento, il percorso
 * relativo): con l'id della sorgente identifica l'elemento nei recenti, nelle chiavi delle liste e nel viaggio d'oro.
 * [uri] è l'indirizzo da cui il visore legge il file (null per una cartella di una sorgente virtuale); una cartella
 * dice, se lo sa, quanti elementi contiene ([childCount]).
 *
 * F8.89 (E-60) · [revision] è la revisione del file per la sorgente (l'ETag del server, un'impronta, un numero): arriva
 * al visore e alla chiave delle miniature, anche nella cache su disco dell'app. Null: valgono dimensione e data.
 */
@Immutable
data class FluidFileItem(
  val id: String,
  val name: String,
  val isFolder: Boolean = false,
  val mimeType: String? = null,
  val sizeBytes: Long? = null,
  val modifiedAtMillis: Long? = null,
  val uri: Uri? = null,
  val childCount: Int? = null,
  val revision: String? = null,
) {
  /** La famiglia del file, per l'icona e per TalkBack. */
  val kind: FluidFileKind get() = FluidFileKind.from(mimeType, name)

  /** Il file per i visori dell'engine; null per una cartella o un file senza indirizzo. */
  fun viewerFile(): FluidViewerFile? =
    uri?.takeIf { !isFolder }?.let { FluidViewerFile(it, name, mimeType, sizeBytes, modifiedAtMillis, revision) }
}

/**
 * Per che cosa si ordina una cartella. Non è un `enum` di proposito (regola 3.11): un ordine nuovo sarà una costante in
 * più. Le quattro sono quelle del menu di File di iOS 26 («Nome», «Tipo», «Data», «Dimensione»; «Tag» non c'è).
 */
@Immutable
@JvmInline
value class FluidFileSortKey private constructor(private val id: Int) {
  override fun toString(): String = when (id) {
    DateId -> "Date"
    SizeId -> "Size"
    KindId -> "Kind"
    else -> "Name"
  }

  companion object {
    private const val NameId = 0
    private const val DateId = 1
    private const val SizeId = 2
    private const val KindId = 3

    val Name: FluidFileSortKey = FluidFileSortKey(NameId)
    val Date: FluidFileSortKey = FluidFileSortKey(DateId)
    val Size: FluidFileSortKey = FluidFileSortKey(SizeId)
    val Kind: FluidFileSortKey = FluidFileSortKey(KindId)

    /** Nell'ordine del menu di File: nome, tipo, data, dimensione. */
    val all: List<FluidFileSortKey> = listOf(Name, Kind, Date, Size)
  }
}

/**
 * L'ordine di una cartella: la chiave e il verso. Come File, la data e la dimensione partono **dalla più recente e
 * dalla più grande** ([of]); un secondo tocco sulla voce scelta inverte il verso. Le cartelle stanno sempre prima dei
 * file; a parità decide il nome, con le regole della lingua (`Collator`: «é» accanto a «e», maiuscole e minuscole
 * insieme, «file2» prima di «file10» non c'è: è l'ordine alfabetico, come Android e File).
 */
@Immutable
data class FluidFileSort(val key: FluidFileSortKey = FluidFileSortKey.Name, val descending: Boolean = false) {
  /** Lo stesso ordine col verso opposto. */
  fun reversed(): FluidFileSort = copy(descending = !descending)

  /** Il confronto: le cartelle prima, poi la chiave nel verso scelto, poi il nome. */
  fun comparator(locale: Locale = Locale.getDefault()): Comparator<FluidFileItem> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    val byName = Comparator<FluidFileItem> { a, b -> collator.compare(a.name, b.name) }
    val byKey: Comparator<FluidFileItem> = when (key) {
      FluidFileSortKey.Date -> compareBy<FluidFileItem> { it.modifiedAtMillis ?: Long.MIN_VALUE }
      FluidFileSortKey.Size -> compareBy<FluidFileItem> { if (it.isFolder) (it.childCount ?: 0).toLong() else it.sizeBytes ?: -1L }
      FluidFileSortKey.Kind -> Comparator { a, b ->
        collator.compare(a.name.substringAfterLast('.', "").lowercase(locale), b.name.substringAfterLast('.', "").lowercase(locale))
      }
      else -> byName
    }
    val directed = if (descending) byKey.reversed() else byKey
    return compareBy<FluidFileItem> { !it.isFolder }.then(directed).then(byName)
  }

  companion object {
    /** L'ordine di serie di una chiave, come File: dalla A alla Z, dal più recente, dal più grande. */
    fun of(key: FluidFileSortKey): FluidFileSort =
      FluidFileSort(key, descending = key == FluidFileSortKey.Date || key == FluidFileSortKey.Size)
  }
}

/**
 * Una richiesta a una sorgente: la [folder] (null è la radice), l'ordine, il segno dove riprendere ([cursor], quello
 * dato dalla pagina prima; null all'inizio), quanti elementi al più ([limit]) e, per una sorgente che cerca da sé
 * ([FluidFileSource.searches]), le parole da cercare ([search]) in tutta la cartella e sotto.
 */
@Immutable
data class FluidFileQuery(
  val folder: String?,
  val sort: FluidFileSort = FluidFileSort(),
  val cursor: String? = null,
  val limit: Int = DefaultLimit,
  val search: String? = null,
) {
  companion object {
    /** Gli elementi per pagina: 200, a occhio (25 novembre 2026). Una cartella di migliaia di file arriva a pezzi. */
    const val DefaultLimit: Int = 200
  }
}

/**
 * Gli elementi che una sorgente ha visto in una cartella ma **non è riuscita a leggere** (F8.43, richiesta E-24 di Pampa
 * Archive): un errore del disco, un accesso negato, un file che sparisce mentre si legge. L'elenco è **incompleto** e la
 * pagina lo dice con una riga discreta in fondo ([FluidFileUnreadNote]), senza fermare niente.
 *
 * @param count quanti elementi non si sono letti (più di zero).
 * @param reason il perché, già nelle parole dell'app («Accesso negato», «Errore del disco»); null: la riga dice solo
 *   quanti sono. Di più motivi, l'app dà quello del primo, come fa l'inventario di Pampa Archive.
 */
@Immutable
data class FluidFileUnread(val count: Int, val reason: String? = null) {
  init {
    require(count > 0) { "FluidFileUnread: servono elementi non letti, non $count" }
  }

  /** Questi più [other]: i conti si sommano, il motivo resta il primo che c'è. */
  operator fun plus(other: FluidFileUnread?): FluidFileUnread =
    if (other == null) this else FluidFileUnread(count + other.count, reason ?: other.reason)
}

/**
 * Una pagina di una cartella: gli elementi, il segno per la prossima ([next]; null se è l'ultima) e, se la sorgente non è
 * riuscita a leggere qualcosa, quanti elementi mancano e perché ([unread], F8.43, E-24). Il browser somma gli [unread]
 * di tutte le pagine della cartella ([FluidFileFolderState.unread]).
 *
 * **Ripartita da capo** ([restarted], F8.56, richiesta E-40 di Pampa Archive). Quando la sorgente non può continuare dal
 * segno chiesto (l'inventario di prima non c'è più, il server ha azzerato la lettura) e rende di nuovo **la prima pagina**
 * di una lettura nuova, lo dice qui. Il browser allora:
 *
 * - **azzera il conto dei non letti**: valgono quelli di questa pagina e delle prossime (senza il segnale quelli della
 *   lettura di prima si sommavano un'altra volta);
 * - **dimentica i segni già usati**, che nella lettura nuova possono tornare (anche quello appena chiesto);
 * - tiene le righe già arrivate, e quelle che la lettura nuova ripete non entrano due volte.
 *
 * Per ogni altra pagina, anche la prima di una cartella, resta falso (di serie). Una sorgente che riparte da capo
 * [FluidFileFolderState.MaxRestarts] volte di fila senza andare avanti si ferma con «Riprova».
 *
 * ```
 * val page = try {
 *   inventario.pagina(segno)
 * } catch (sparito: InventarioCambiato) {
 *   inventario.primaPagina().copy(restarted = true)
 * }
 * ```
 */
@Immutable
data class FluidFilePage(
  val items: List<FluidFileItem>,
  val next: String? = null,
  val unread: FluidFileUnread? = null,
  val restarted: Boolean = false,
)

/**
 * **Il contratto di una sorgente di file** (la scheda dell'idea: «paginata, lenta, che può fallire»). Le due di serie
 * sono la cartella dell'app ([FluidFileSources.appFolder]) e una cartella concessa dall'utente con lo Storage Access
 * Framework ([FluidFileSources.documentTree], anche di un'app che ha un `DocumentsProvider`: Drive, MyCloud Gallery).
 * L'app scrive le sue: un cloud, gli allegati di una casella, i file di una conversazione.
 *
 * - [list] è sospendibile e può essere lenta: il browser mostra le righe vuote mentre aspetta e «Riprova» se lancia.
 *   Si chiama dal thread principale, e la sorgente sposta da sé il lavoro (`withContext(Dispatchers.IO)`), come i
 *   sorgenti dei visori.
 * - **Le pagine**: al più [FluidFileQuery.limit] elementi e il segno per la prossima. Il browser chiede la prossima
 *   quando la lista si avvicina alla fine. Una sorgente che a metà deve ricominciare dalla prima pagina lo dice con
 *   [FluidFilePage.restarted] (F8.56).
 * - [sorts]: vero se la sorgente rende già gli elementi nell'ordine chiesto, **qualunque** sia (le due di serie: leggono
 *   la cartella intera e la tagliano a pezzi). Falso: il browser ordina in memoria ciò che ha, e le pagine nuove si
 *   inseriscono al loro posto.
 * - [sortKeys] (F8.43, E-25): gli ordini che la sorgente sa dare davvero, quando sono solo alcuni (una share che sa
 *   ordinare per nome e per data ma non per tipo). Di serie è tutto o niente, da [sorts]: chi oggi dice vero o falso non
 *   cambia niente.
 * - [searches]: vero se la sorgente cerca da sé ([FluidFileQuery.search]); falso: il browser legge tutta la cartella e
 *   filtra i nomi in memoria (senza badare a maiuscole e accenti).
 * - [changes] avvisa quando la cartella cambia (un provider che finisce di caricare, un file nuovo): il browser rilegge.
 * - F8.89 (E-60) [thumbnails]: chi dà le miniature già fatte dei file della sorgente (il provider dell'app, la sua cache);
 *   le tessere le chiedono prima a lui, e solo se non le ha le fa l'engine. Di serie null.
 * - F8.89 (E-61) [viewerOptions]: le opzioni del visore per un file della sorgente (la copia prima di aprire con il suo
 *   tetto per un NAS, «solo lettura»). Di serie null: quelle di serie del visore.
 *
 * ```kotlin
 * class NasSource(…) : FluidFileSource {
 *   override val thumbnails = FluidThumbnailSource.Provider        // il provider dell'app serve la sua cache
 *   override fun viewerOptions(item: FluidFileItem) =
 *     if (leggeDaUnaCopia(item)) FluidViewerOptions(sourceMaxCopyBytes = 200_000_000, copyBeforeOpen = true) else null
 * }
 * ```
 */
interface FluidFileSource {
  /** L'id stabile della sorgente: entra nei recenti, nelle rotte e nelle chiavi. Senza «/». */
  val id: String
  /** Il nome nella lista delle posizioni e il titolo della radice: «Su questo telefono», «Drive». */
  val title: String
  /** La seconda riga nella lista delle posizioni: l'app che la dà, lo spazio. */
  val subtitle: String? get() = null
  /** L'icona nella lista delle posizioni; null: la cartella. */
  val icon: ImageVector? get() = null
  val sorts: Boolean get() = false

  /**
   * Le chiavi d'ordine che la sorgente rende già ordinate (F8.43, E-25), nei due versi. Per una chiave che c'è il browser
   * si fida dell'ordine delle pagine e, cambiando ordine, rilegge da capo; per una che non c'è ordina in memoria ciò che
   * è arrivato. [FluidFileQuery.sort] porta sempre l'ordine scelto: una chiave che la sorgente non sa la ignora e rende
   * il suo ordine di serie (il browser rilegge da capo anche quando si passa da una chiave sua a una che non sa).
   *
   * Di serie segue [sorts]: tutte le chiavi ([FluidFileSortKey.all]) se è vero, nessuna se è falso.
   */
  val sortKeys: Set<FluidFileSortKey> get() = if (sorts) FluidFileSortKey.all.toSet() else emptySet()

  val searches: Boolean get() = false

  suspend fun list(query: FluidFileQuery): FluidFilePage

  fun changes(folder: String?): Flow<Unit> = emptyFlow()

  /**
   * F8.89 (E-60) · Le miniature già fatte dei file di questa sorgente, chieste dalle tessere **prima** di farle leggendo il
   * file (dopo la cache dell'app, `FluidFileThumbnails.appCache`). Si chiama fuori dal filo principale; null o una
   * miniatura che non c'è: la fa l'engine, come prima. Di serie null.
   */
  val thumbnails: FluidThumbnailSource? get() = null

  /**
   * F8.89 (E-61) · Le opzioni del visore per [item], un file di questa sorgente: per esempio
   * `FluidViewerOptions(sourceMaxCopyBytes = 200_000_000, copyBeforeOpen = true)` per un documento del NAS che la sua
   * famiglia legge da una copia. Null (di serie): quelle di tutto il visore.
   */
  fun viewerOptions(item: FluidFileItem): FluidViewerOptions? = null
}

/** Il nome per la ricerca: minuscolo, senza accenti («Città» trova «citta»). */
internal fun fluidFileSearchKey(text: String, locale: Locale = Locale.getDefault()): String =
  Normalizer.normalize(text.lowercase(locale), Normalizer.Form.NFD).replace(Diacritics, "")

private val Diacritics = Regex("\\p{Mn}+")

/** Vero se [item] risponde alle [words] (tutte, in qualunque punto del nome). */
internal fun fluidFileMatches(item: FluidFileItem, words: List<String>, locale: Locale = Locale.getDefault()): Boolean {
  if (words.isEmpty()) return true
  val name = fluidFileSearchKey(item.name, locale)
  return words.all { it in name }
}

/** Le parole di una ricerca, già nella forma di [fluidFileSearchKey]. */
internal fun fluidFileSearchWords(query: String, locale: Locale = Locale.getDefault()): List<String> =
  fluidFileSearchKey(query, locale).split(' ', '\t').map { it.trim() }.filter { it.isNotEmpty() }
