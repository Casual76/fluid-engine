package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.annotation.StringRes
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// F8.94 (FY-04 di Fluidify, il primo uso è il registro di Soloist) · Le sezioni di testo diagnostico che un'app aggiunge a
// «Segnala un problema». L'app registra un nome e una funzione; la funzione si chiama **solo quando l'utente manda**, ha un
// tempo massimo, il suo errore non rompe il rapporto, e il testo passa dal filtro dei dati personali prima del taglio.
// Stanno qui, accanto al filtro e nello stesso pacchetto, perché «Segnala un problema» (engine-feedback) le ha anche in
// un'app senza engine-diagnostics (F8.69). Nei rapporti automatici della diagnostica **non** entrano.

/** Una sezione registrata con [FluidReportSections.add]: la chiave, il nome da mostrare e chi dà il testo quando serve. */
class FluidReportSection internal constructor(
  /** Il nome in codice: nel nome del file dello ZIP e nel JSON. */
  val key: String,
  private val defaultTitle: String,
  private val italianTitle: String?,
  internal val provider: suspend () -> String,
  /** F8.98 · L'id del nome nelle risorse dell'app, per averlo in tutte le sue lingue; 0 se il nome è una stringa. */
  @param:StringRes val titleRes: Int = 0,
) {
  /**
   * Il nome da mostrare nella lingua delle parole: quello italiano se c'è e la lingua è l'italiano, se no quello di serie.
   * Su una riga, al massimo 80 caratteri, coi dati personali tolti. Un nome dato con [titleRes] qui è la chiave: senza
   * `Context` le risorse non si leggono.
   */
  fun title(language: FluidLanguage = FluidLanguage.current): String =
    line(if (language == FluidLanguage.Italian) italianTitle ?: defaultTitle else defaultTitle)

  /**
   * F8.98 · Il nome per chi guarda [context]: quello di [titleRes] nella lingua dell'app, se c'è (e [language] non conta);
   * se no quello di [title].
   */
  fun title(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String =
    if (titleRes != 0) line(context.getString(titleRes)) else title(language)

  private fun line(chosen: String): String =
    FluidPrivacyScrubber.scrub(chosen).replace('\r', ' ').replace('\n', ' ').trim().take(MaxTitleLength).ifEmpty { key }

  private companion object {
    const val MaxTitleLength = 80
  }
}

/** Com'è andata la raccolta di una sezione. */
enum class FluidReportSectionStatus(
  /** Il nome in `segnalazione.json`. */
  val wire: String,
) {
  /** Registrata, il testo non è ancora stato chiesto: lo si chiede quando l'utente manda. */
  Pending("pending"),

  /** Il testo c'è tutto. */
  Collected("collected"),

  /** Il testo era troppo lungo: ce n'è una parte, e dentro è scritto che è tagliato. */
  Cut("cut"),

  /** La funzione ha dato un testo vuoto. */
  Empty("empty"),

  /** La funzione non ha risposto in [FluidReportSections.TimeoutMillis]. */
  TimedOut("timedOut"),

  /** La funzione (o il filtro) ha dato un errore: [FluidReportSectionResult.error] ne dice il tipo. */
  Failed("failed"),
}

/**
 * Una sezione com'è per un rapporto.
 *
 * @param title il nome nella lingua del rapporto.
 * @param text il testo, **già filtrato e tagliato**; vuoto se non è [FluidReportSectionStatus.Collected] o
 *   [FluidReportSectionStatus.Cut].
 * @param originalLength quanti caratteri ha dato la funzione, prima del filtro e del taglio.
 * @param error il tipo dell'errore (mai il messaggio, che può contenere dati), per [FluidReportSectionStatus.Failed].
 */
class FluidReportSectionResult(
  val key: String,
  val title: String,
  val status: FluidReportSectionStatus,
  val text: String = "",
  val originalLength: Int = 0,
  val error: String? = null,
)

/**
 * Le sezioni di testo diagnostico dell'app per «Segnala un problema» (F8.94), una per processo. Si registrano una volta,
 * nell'`Application`:
 *
 * ```kotlin
 * FluidReportSections.add("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") { soloist.dump() }
 * ```
 *
 * Col nome nelle risorse dell'app, in tutte le sue lingue (F8.98):
 *
 * ```kotlin
 * FluidReportSections.add("soloist", titleRes = R.string.soloist_log) { soloist.dump() }
 * ```
 *
 * (con engine-diagnostics è la stessa cosa `FluidDiagnostics.addSection`). La funzione si chiama **solo quando l'utente
 * manda il rapporto**, in sottofondo ([Dispatchers.IO]), mai sul filo principale. Il testo passa dal
 * [FluidPrivacyScrubber]: si scrive **una riga per evento**, e quello che il filtro non può riconoscere (un nome, un nome
 * utente, il titolo di un brano) lo toglie l'app prima di darlo.
 *
 * I limiti: [MaxSectionChars] per sezione, [MaxTotalChars] per tutte insieme (il taglio tiene l'inizio e la fine, ed è
 * scritto nel testo), [TimeoutMillis] per la funzione.
 */
object FluidReportSections {
  /** Quanti caratteri al massimo per sezione (a occhio, 3/12/2026: circa 250 righe di registro). */
  const val MaxSectionChars: Int = 24_000

  /** Quanti caratteri al massimo per tutte le sezioni insieme. */
  const val MaxTotalChars: Int = 64_000

  /** Quanto si aspetta la funzione di una sezione, in millisecondi. Le sezioni si chiedono insieme, non una dopo l'altra. */
  const val TimeoutMillis: Long = 2_000

  /** Un pezzo senza spazi più lungo di così si toglie: è un blocco codificato, e il filtro ci metterebbe secondi interi. */
  private const val MaxWordChars = 1_000

  private val lock = Any()
  private val registry = LinkedHashMap<String, FluidReportSection>()

  // Le funzioni che non hanno risposto in tempo e girano ancora: finché girano non se ne fa partire un'altra.
  private val stuck = ConcurrentHashMap<String, Job>()

  // Fuori dalla coroutine di chi raccoglie: scaduto il tempo si va avanti anche se la funzione non si ferma.
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val ansi = Regex("\u001B\\[[0-9;?]*[A-Za-z]")
  private val controls = Regex("[\\u0000-\\u0008\\u000B-\\u001F\\u007F]")
  private val longWord = Regex("\\S{${MaxWordChars + 1},}")

  /**
   * Aggiunge (o sostituisce, al suo posto) la sezione [key].
   *
   * @param key il nome in codice: a-z, 0-9, `-`, `_`, `.`, da 1 a 48 (come le funzioni del Laboratorio).
   * @param title il nome che l'utente legge nel foglio e nel rapporto; di serie la chiave. È l'inglese (F8.53).
   * @param titleItalian il nome in italiano, se [title] è in inglese.
   * @param text chi dà il testo, chiamata solo all'invio.
   */
  fun add(key: String, title: String = key, titleItalian: String? = null, text: suspend () -> String) {
    register(FluidReportSection(key, title, titleItalian, text))
  }

  /**
   * F8.98 · Come [add], col nome nelle risorse dell'app: `values/` è l'inglese, `values-…` le altre lingue. Si legge ogni
   * volta che si mostra, quindi segue anche un cambio di lingua. «Segnala un problema» lo fa da sé; chi usa
   * [FluidReportSections] per conto suo lo legge con [FluidReportSection.title] e un `Context` ([collect], che non ne ha,
   * dà la chiave come nome).
   *
   * @param titleRes l'id della stringa del nome (non 0).
   */
  fun add(key: String, @StringRes titleRes: Int, text: suspend () -> String) {
    require(titleRes != 0) { "La sezione «$key» ha bisogno dell'id del nome" }
    register(FluidReportSection(key, key, null, text, titleRes))
  }

  private fun register(section: FluidReportSection) {
    require(FluidLab.isValidKey(section.key)) { "Nome di sezione non valido: «${section.key}» (a-z, 0-9, -, _, ., da 1 a 48)" }
    synchronized(lock) { registry[section.key] = section }
  }

  /** Toglie la sezione [key], se c'è. */
  fun remove(key: String) {
    synchronized(lock) { registry.remove(key) }
  }

  /** Le sezioni registrate, nell'ordine in cui sono arrivate. Leggerle non chiama nessuna funzione. */
  fun sections(): List<FluidReportSection> = synchronized(lock) { registry.values.toList() }

  /** Toglie tutte le sezioni (le prove). */
  fun clear() {
    synchronized(lock) { registry.clear() }
    stuck.clear()
  }

  /**
   * Chiede adesso il testo delle sezioni [keys] (di serie tutte), lo filtra e lo taglia. **Si chiama solo quando l'utente
   * manda un rapporto**: «Segnala un problema» lo fa da sé. Una sezione che non c'è più non torna. Non lancia per colpa di
   * una sezione: com'è andata sta in [FluidReportSectionResult.status].
   *
   * @param language la lingua dei nomi e della frase del taglio.
   * @param cutNote la frase che dichiara un taglio, coi caratteri dati dalla funzione e quelli che ci stanno.
   */
  suspend fun collect(
    keys: Collection<String>? = null,
    language: FluidLanguage = FluidLanguage.current,
    cutNote: (length: Int, max: Int) -> String = { length, max -> defaultCutNote(language, length, max) },
  ): List<FluidReportSectionResult> = collectWith(
    sections().filter { keys == null || it.key in keys }, language, cutNote, MaxSectionChars, MaxTotalChars, TimeoutMillis,
  )

  /** [collect] coi limiti in vista, per le prove. */
  internal suspend fun collectWith(
    sections: List<FluidReportSection>,
    language: FluidLanguage,
    cutNote: (Int, Int) -> String,
    maxSection: Int,
    maxTotal: Int,
    timeoutMillis: Long,
  ): List<FluidReportSectionResult> {
    val results = coroutineScope {
      sections.map { async { collectOne(it, language, cutNote, maxSection, timeoutMillis) } }.awaitAll()
    }
    return fitTotal(results, cutNote, maxTotal)
  }

  private suspend fun collectOne(
    section: FluidReportSection,
    language: FluidLanguage,
    cutNote: (Int, Int) -> String,
    maxChars: Int,
    timeoutMillis: Long,
  ): FluidReportSectionResult {
    val key = section.key
    val title = section.title(language)
    if (stuck[key]?.isCompleted == false) return FluidReportSectionResult(key, title, FluidReportSectionStatus.TimedOut)
    val job = scope.async { section.provider() }
    return try {
      val raw = withTimeoutOrNull(timeoutMillis) { job.await() }
      if (raw == null) {
        stuck[key] = job
        FluidReportSectionResult(key, title, FluidReportSectionStatus.TimedOut)
      } else {
        // Il filtro e il taglio sono nostri e hanno un tetto: stanno fuori dal tempo della funzione.
        val (status, text) = withContext(Dispatchers.Default) { prepare(raw, maxChars, cutNote) }
        FluidReportSectionResult(key, title, status, text, raw.length)
      }
    } catch (e: CancellationException) {
      // Se è chi raccoglie a essere annullato si esce; se è la funzione (un suo withTimeout) è un errore suo.
      currentCoroutineContext().ensureActive()
      failed(key, title, e)
    } catch (e: Throwable) {
      failed(key, title, e)
    } finally {
      job.cancel()
    }
  }

  private fun failed(key: String, title: String, e: Throwable) = FluidReportSectionResult(
    key, title, FluidReportSectionStatus.Failed,
    error = e.javaClass.simpleName.ifEmpty { e.javaClass.name.substringAfterLast('.') },
  )

  /**
   * Filtra e taglia il testo di una sezione. Il filtro passa **prima** del taglio finale: un taglio non può lasciare mezzo
   * segreto che il filtro non riconosce più. Un testo enorme si riduce prima, solo a righe intere.
   */
  internal fun prepare(raw: String, max: Int, cutNote: (Int, Int) -> String): Pair<FluidReportSectionStatus, String> {
    val text = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (text.isEmpty()) return FluidReportSectionStatus.Empty to ""
    if (text.length <= max * 2L) {
      val clean = clean(text)
      return if (clean.length <= max) {
        FluidReportSectionStatus.Collected to clean
      } else {
        FluidReportSectionStatus.Cut to cut(clean, clean, max, cutNote(raw.length, max))
      }
    }
    val head = headLines(text, max / 2)
    val tail = tailLines(text, max + max / 2)
    return FluidReportSectionStatus.Cut to cut(clean(head), clean(tail), max, cutNote(raw.length, max))
  }

  /** Via i colori del terminale e i caratteri di controllo, poi i blocchi senza spazi, poi i dati personali. */
  private fun clean(text: String): String {
    val plain = controls.replace(ansi.replace(text, ""), "")
    return FluidPrivacyScrubber.scrub(longWord.replace(plain, "«[blocco lungo tolto]»"))
  }

  /** L'inizio di [head], la frase [note] e la fine di [tail], in tutto al massimo [max] caratteri. */
  private fun cut(head: String, tail: String, max: Int, note: String): String {
    val room = (max - note.length - 2).coerceAtLeast(0)
    val first = prefix(head, room / 4)
    val last = suffix(tail, room - first.length)
    return listOf(first, note, last).filter { it.isNotEmpty() }.joinToString("\n")
  }

  /** Le prime righe intere di [text] entro [max] caratteri; niente, se la prima riga è più lunga. */
  private fun headLines(text: String, max: Int): String {
    val end = text.substring(0, max).lastIndexOf('\n')
    return if (end <= 0) "" else text.substring(0, end)
  }

  /** Le ultime righe intere di [text] entro [max] caratteri; niente, se l'ultima riga è più lunga. */
  private fun tailLines(text: String, max: Int): String {
    val newline = text.indexOf('\n', text.length - max - 1)
    return if (newline < 0) "" else text.substring(newline + 1)
  }

  /** L'inizio di un testo **già filtrato**: a fine riga se si può, se no dove capita (mai in mezzo a un carattere). */
  private fun prefix(text: String, max: Int): String {
    if (text.length <= max) return text
    if (max <= 0) return ""
    val piece = text.substring(0, max)
    val newline = piece.lastIndexOf('\n')
    if (newline >= max / 2) return piece.substring(0, newline)
    return if (piece.last().isHighSurrogate()) piece.dropLast(1) else piece
  }

  /** La fine di un testo **già filtrato**: da inizio riga se si può. */
  private fun suffix(text: String, max: Int): String {
    if (text.length <= max) return text
    if (max <= 0) return ""
    val start = text.length - max
    val newline = text.indexOf('\n', start - 1)
    if (newline >= 0 && newline - start <= max / 2) return text.substring(newline + 1)
    return text.substring(if (text[start].isLowSurrogate()) start + 1 else start)
  }

  /** Se le sezioni insieme passano [maxTotal], le più lunghe si dividono quello che le corte non usano. */
  private fun fitTotal(
    results: List<FluidReportSectionResult>,
    cutNote: (Int, Int) -> String,
    maxTotal: Int,
  ): List<FluidReportSectionResult> {
    if (results.sumOf { it.text.length } <= maxTotal) return results
    val share = IntArray(results.size)
    var left = maxTotal
    var count = results.size
    for (i in results.indices.sortedBy { results[it].text.length }) {
      share[i] = minOf(results[i].text.length, left / count)
      left -= share[i]
      count--
    }
    return results.mapIndexed { i, r ->
      if (r.text.length <= share[i]) {
        r
      } else {
        val text = cut(r.text, r.text, share[i], cutNote(r.originalLength, share[i]))
        FluidReportSectionResult(r.key, r.title, FluidReportSectionStatus.Cut, text, r.originalLength)
      }
    }
  }

  private fun defaultCutNote(language: FluidLanguage, length: Int, max: Int): String = language.pick(
    "«… tagliato: l'app ha dato $length caratteri, qui al massimo $max (l'inizio e la fine) …»",
    "«… cut: the app gave $length characters, at most $max are here (the beginning and the end) …»",
  )
}
