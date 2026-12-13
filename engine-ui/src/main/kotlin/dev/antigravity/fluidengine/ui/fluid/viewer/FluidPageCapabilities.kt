package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * F8.31 · Le capacità facoltative di un documento a pagine (come FluidPageNotes, FluidPageOverlays e FluidPageTextSearch):
 * il preset delle pagine le riconosce con un cast sulla sorgente e aggiunge da sé la richiesta della password, «Indice»,
 * i collegamenti toccabili e la selezione del testo. Le ha il PDF di `engine-viewer-pdf`; una sorgente dell'app o di
 * un'altra famiglia (un documento Office) può dare le stesse. Le coordinate sono **frazioni della pagina** (da 0 a 1,
 * l'origine in alto a sinistra, la pagina come la si vede, già girata), come quelle di `FluidViewerPageMatch`.
 *
 * Una sorgente avvolta perde le capacità che l'involucro non ripete (la trappola di `FluidPageNotes`, scheda dei visori).
 */

/**
 * F8.31 · Un documento chiuso da una password (un PDF cifrato). Finché [locked] è vero [FluidPageSource.count] resta 0 e il
 * preset delle pagine mostra al posto delle pagine la richiesta della password: il campo, «Apri», l'errore «Password non
 * corretta» e un nuovo tentativo. [unlock] prova una password e dà vero se il documento si è aperto (allora [locked]
 * diventa falso e il conteggio arriva). Pubblicare [locked] e il conteggio come stato di Compose.
 *
 * La password resta della sorgente: il preset non la salva, non la ricorda dopo la chiusura e non la scrive nei log.
 */
interface FluidPagePassword {
  /** Vero finché serve una password. Stato di Compose. */
  val locked: Boolean

  /** Prova [password]: vero se ha aperto, falso se è sbagliata. Un'eccezione dice che il documento non si apre affatto. */
  suspend fun unlock(password: String): Boolean

  /**
   * R38 · E-127 di Pampa Archive · **Il documento è cifrato**, anche dopo lo sblocco ([locked] torna falso) e anche se si
   * è riaperto già con la password giusta (la ricreazione): l'app lo sa senza ricordarlo da sé (per non mandare ad Aria il
   * testo di un PDF protetto, per l'icona del lucchetto). Il PDF di `engine-viewer-pdf` lo dà stabile. Di serie vale
   * [locked], cioè vero finché serve la password: una sorgente di prima della R38, anche compilata contro la R37, continua
   * a funzionare così com'è (è un membro di serie dell'interfaccia).
   */
  val encrypted: Boolean get() = locked
}

/**
 * F8.31 · L'indice di un documento (i segnalibri di un PDF, i titoli di un documento). Con almeno una voce il preset
 * mette «Indice» in «•••» e apre un foglio con le voci rientrate; un tocco porta alla pagina della voce.
 */
interface FluidPageOutline {
  /** Le voci di primo livello, coi figli. Vuoto se il documento non ha indice. */
  suspend fun outline(): List<FluidPageOutlineItem>
}

/** Una voce dell'indice: il titolo, la pagina (da 0; `null` se la voce non porta a una pagina) e le voci sotto. */
@Immutable
data class FluidPageOutlineItem(
  val title: String,
  val page: Int?,
  val children: List<FluidPageOutlineItem> = emptyList(),
) {
  /** La voce e i suoi figli in ordine di lettura, con la profondità (0 il primo livello). */
  fun flatten(depth: Int = 0): List<Pair<Int, FluidPageOutlineItem>> =
    listOf(depth to this) + children.flatMap { it.flatten(depth + 1) }
}

/**
 * F8.31 · I collegamenti di una pagina. Il preset li rende toccabili sopra la pagina (anche per TalkBack): un
 * collegamento interno porta alla sua pagina, uno esterno lo apre il sistema, **solo** con `http`, `https`, `mailto` e
 * `tel` ([FluidPageLink.isSafeExternal]): un PDF non fidato non apre `intent:`, `file:`, `content:` o `javascript:`.
 */
interface FluidPageLinks {
  suspend fun links(index: Int): List<FluidPageLink>
}

/**
 * Un collegamento su una pagina: [bounds] in frazioni della pagina; [page] (da 0) e [top] (la frazione dall'alto in cui
 * arriva, se il documento la dice) per uno interno, [uri] per uno esterno.
 */
@Immutable
data class FluidPageLink(
  val bounds: Rect,
  val page: Int? = null,
  val top: Float? = null,
  val uri: String? = null,
) {
  /** Vero se il collegamento esce dal documento con uno schema che il visore apre. */
  val isSafeExternal: Boolean get() = uri != null && page == null && safeScheme(uri)

  companion object {
    /** Gli schemi che un collegamento di un documento può aprire. */
    val SafeSchemes: Set<String> = setOf("http", "https", "mailto", "tel")

    /** Vero se [uri] ha uno schema di [SafeSchemes] (maiuscole comprese) e niente spazi di controllo. */
    fun safeScheme(uri: String): Boolean {
      val trimmed = uri.trim()
      if (trimmed.isEmpty() || trimmed.any { it.code < 0x20 }) return false
      val scheme = trimmed.substringBefore(':', "").lowercase()
      return scheme in SafeSchemes && trimmed.length > scheme.length + 1
    }
  }
}

/**
 * F8.31 · Il testo vero di una pagina, carattere per carattere col suo riquadro: la selezione con la presa lunga, la copia,
 * TalkBack (il testo della pagina è la sua descrizione) e «Copia il testo». Un PDF scansito ha pagine senza testo
 * ([FluidPageTextLayout.isBlank]): lì vale «Leggi testo» di `engine-viewer-ocr`.
 */
interface FluidPageText {
  suspend fun pageText(index: Int): FluidPageTextLayout
}

/**
 * Il testo di una pagina: [text] e, per ogni unità UTF-16 di [text], un riquadro in frazioni della pagina (sinistra, alto,
 * destra, basso, quattro numeri per carattere in [boxes]). Un carattere senza riquadro (lo spazio o l'a capo che il
 * motore aggiunge fra le righe) ha quattro zeri.
 */
@Immutable
class FluidPageTextLayout(val text: String, private val boxes: FloatArray) {
  init {
    require(boxes.size == text.length * 4) { "Quattro numeri per carattere: ${boxes.size} per ${text.length}" }
  }

  /** Vero se la pagina non ha testo da leggere (vuota, o una scansione). */
  val isBlank: Boolean get() = text.isBlank()

  /** Il riquadro del carattere [index], `null` se non ne ha uno. */
  fun box(index: Int): Rect? {
    if (index !in text.indices) return null
    val l = boxes[index * 4]
    val t = boxes[index * 4 + 1]
    val r = boxes[index * 4 + 2]
    val b = boxes[index * 4 + 3]
    if (r <= l && b <= t) return null
    return Rect(l, t, max(r, l), max(b, t))
  }

  /**
   * Il carattere sotto il punto ([x], [y] in frazioni della pagina): quello che lo contiene, se no il più vicino entro
   * [tolerance] (frazioni della pagina). -1 se non c'è testo lì.
   */
  fun charAt(x: Float, y: Float, tolerance: Float = 0.02f): Int {
    var best = -1
    var bestDistance = Float.MAX_VALUE
    for (i in text.indices) {
      val box = box(i) ?: continue
      val dx = if (x < box.left) box.left - x else if (x > box.right) x - box.right else 0f
      val dy = if (y < box.top) box.top - y else if (y > box.bottom) y - box.bottom else 0f
      if (dx == 0f && dy == 0f) return i
      // Una riga sotto conta più di un carattere di lato: il dito sta sulla riga, non fra due righe.
      val distance = dx + dy * 2f
      if (dx <= tolerance && dy <= tolerance && distance < bestDistance) {
        best = i
        bestDistance = distance
      }
    }
    return best
  }

  /** La parola che contiene [index] (lettere, cifre, apostrofi e trattini interni); il solo carattere se non è una parola. */
  fun wordAt(index: Int): IntRange {
    if (index !in text.indices) return IntRange.EMPTY
    if (!isWordChar(text[index])) return index..index
    var start = index
    var end = index
    while (start > 0 && isWordChar(text[start - 1])) start--
    while (end < text.lastIndex && isWordChar(text[end + 1])) end++
    while (end > start && !text[end].isLetterOrDigit()) end--
    while (start < end && !text[start].isLetterOrDigit()) start++
    return start..end
  }

  /** Il testo da [range] (estremi compresi), senza gli spazi in testa e in coda. */
  fun textOf(range: IntRange): String {
    if (range.isEmpty()) return ""
    val first = range.first.coerceIn(0, text.length)
    val last = range.last.coerceIn(-1, text.lastIndex)
    if (last < first) return ""
    return text.substring(first, last + 1).replace("\r\n", "\n").trim()
  }

  /**
   * I riquadri di [range] uniti per riga: i caratteri vicini sulla stessa riga diventano un rettangolo solo, per
   * l'evidenziazione della selezione.
   */
  fun rects(range: IntRange): List<Rect> {
    val out = ArrayList<Rect>()
    var current: Rect? = null
    for (i in range) {
      val box = box(i) ?: continue
      val c = current
      current = if (c != null && sameLine(c, box)) {
        Rect(min(c.left, box.left), min(c.top, box.top), max(c.right, box.right), max(c.bottom, box.bottom))
      } else {
        c?.let(out::add)
        box
      }
    }
    current?.let(out::add)
    return out
  }

  private fun sameLine(a: Rect, b: Rect): Boolean {
    val overlap = min(a.bottom, b.bottom) - max(a.top, b.top)
    val height = min(a.height, b.height).coerceAtLeast(1e-6f)
    return overlap >= height * 0.5f && abs(b.left - a.right) < height * 6f
  }

  companion object {
    /** La pagina senza testo. */
    val Empty: FluidPageTextLayout = FluidPageTextLayout("", FloatArray(0))

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '\'' || c == '’' || c == '-' || c == '_'
  }
}
