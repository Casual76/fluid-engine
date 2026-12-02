package dev.antigravity.fluidengine.revisions

import android.icu.text.DateTimePatternGenerator
import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.text.FluidTextDiff
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Una versione da mettere a confronto: una revisione di un elemento, come l'app la sa raccontare.
 *
 * L'engine non sa leggere i dati (con `engine-sync` viaggiano sigillati): il testo, il nome del dispositivo e l'autore li
 * da' l'app, che ha aperto le due versioni.
 *
 * @param id l'identificativo della revisione; torna nella scelta ([FluidVersionDecision]). Con `engine-sync` e'
 *   `SyncVersion.revision`.
 * @param source da dove viene: il dispositivo («Questo telefono», «Tablet di Alessio»).
 * @param timeMillis quando e' stata scritta.
 * @param text l'anteprima: il testo della versione (o una sua descrizione per un dato che non e' testo).
 * @param author chi l'ha scritta, in uno spazio condiviso fra persone («Giulia»); null per i propri dispositivi.
 * @param current vero per la versione che l'app mostra adesso.
 */
@Immutable
class FluidVersion(
  val id: String,
  val source: String,
  val timeMillis: Long,
  val text: String,
  val author: String? = null,
  val current: Boolean = false,
) {
  override fun equals(other: Any?): Boolean =
    other is FluidVersion && other.id == id && other.source == source && other.timeMillis == timeMillis &&
      other.text == text && other.author == author && other.current == current

  override fun hashCode(): Int = id.hashCode()

  override fun toString(): String = "FluidVersion($id, $source)"
}

/**
 * Il confronto da mostrare: l'elemento ([title], «Lista della gita») e le sue [versions], di solito due. [key] e'
 * l'identita' del confronto (l'elemento e il campo): se le revisioni cambiano con la stessa chiave, il foglio dice che e'
 * arrivata una versione nuova e chiede di scegliere di nuovo.
 */
@Immutable
class FluidVersionChoice(
  val title: String,
  val versions: List<FluidVersion>,
  val key: Any = title,
) {
  init {
    require(versions.size >= 2) { "un confronto ha almeno due versioni" }
    require(versions.map { it.id }.toSet().size == versions.size) { "revisioni ripetute" }
  }

  /** Gli identificativi delle revisioni, nell'ordine. */
  val ids: List<String> get() = versions.map { it.id }

  override fun equals(other: Any?): Boolean =
    other is FluidVersionChoice && other.title == title && other.versions == versions && other.key == key

  override fun hashCode(): Int = versions.hashCode()
}

/**
 * La scelta: le revisioni da tenere ([keep], una o piu'; con piu' d'una, «tieni tutte e due») e quelle che il foglio
 * mostrava quando si e' scelto ([shown]). L'app salva l'esito in modo atomico e controlla che [shown] sia ancora il
 * confronto attuale; con `engine-sync`: `space.resolve(record, field, keep, shown)`, che risponde «superata» se nel
 * frattempo e' arrivata una revisione nuova.
 */
class FluidVersionDecision(val keep: List<String>, val shown: List<String>) {
  /** Vero se si tengono tutte le versioni mostrate. */
  val keepsAll: Boolean get() = keep.size > 1 && keep.toSet() == shown.toSet()

  override fun equals(other: Any?): Boolean = other is FluidVersionDecision && other.keep == keep && other.shown == shown

  override fun hashCode(): Int = keep.hashCode() * 31 + shown.hashCode()

  override fun toString(): String = "FluidVersionDecision(tieni $keep di $shown)"
}

/**
 * Un estratto di una versione da mostrare nella card: il [text] (gia' tagliato attorno al primo passaggio diverso), i
 * tratti diversi dalle altre versioni ([changed], indici in [text]), e se il testo continua prima o dopo.
 * [compared] e' falso quando il confronto ha superato il tetto di lavoro: allora l'estratto e' l'inizio del testo, senza
 * segni (il ripiego su due estratti).
 */
@Immutable
data class FluidVersionExcerpt(
  val text: String,
  val changed: List<IntRange>,
  val clippedStart: Boolean,
  val clippedEnd: Boolean,
  val compared: Boolean,
)

/**
 * I passaggi diversi: per ogni versione, un estratto con i tratti che le altre non hanno. Ogni versione si confronta con
 * quella attuale (o la prima); quella attuale porta segnati i tratti che le altre hanno cambiato. Funzione pura, da
 * chiamare fuori dal thread principale per i testi lunghi (il foglio lo fa da solo).
 *
 * @param maxChars quanti caratteri al massimo per estratto: 280, a occhio (24/11/2026), circa sei righe del foglio sul
 *   telefono.
 * @param maxEdits il tetto del confronto ([FluidTextDiff.DefaultMaxEdits]); oltre, due estratti senza segni.
 */
fun fluidVersionExcerpts(
  versions: List<FluidVersion>,
  maxChars: Int = 280,
  maxEdits: Int = FluidTextDiff.DefaultMaxEdits,
): Map<String, FluidVersionExcerpt> {
  if (versions.isEmpty()) return emptyMap()
  val reference = versions.firstOrNull { it.current } ?: versions.first()
  val refTokens = FluidTextDiff.words(reference.text)
  // Dove comincia ogni pezzo nel testo, contato una volta sola (R2): prima ogni tratto lo ricontava dall'inizio.
  val refStarts = tokenStarts(refTokens)
  val refChanged = ArrayList<IntRange>()
  val out = LinkedHashMap<String, FluidVersionExcerpt>()
  var allCompared = true
  for (v in versions) {
    if (v === reference) continue
    val tokens = FluidTextDiff.words(v.text)
    val diff = FluidTextDiff.diff(refTokens, tokens, maxEdits)
    if (diff == null) {
      allCompared = false
      out[v.id] = clip(v.text, emptyList(), maxChars, compared = false)
      continue
    }
    val starts = tokenStarts(tokens)
    val mine = ArrayList<IntRange>()
    for (hunk in diff.hunks) {
      charRange(v.text, starts, hunk.bStart, hunk.bEnd)?.let(mine::add)
      charRange(reference.text, refStarts, hunk.aStart, hunk.aEnd)?.let(refChanged::add)
    }
    out[v.id] = clip(v.text, joinAcrossSpaces(v.text, mine), maxChars, compared = true)
  }
  val ordered = LinkedHashMap<String, FluidVersionExcerpt>()
  for (v in versions) {
    ordered[v.id] = if (v === reference) {
      // Se un confronto ha superato il tetto, l'attuale non e' piu' confrontata con tutte: l'inizio senza segni, come
      // le versioni troppo diverse (R2), e non i segni di quelle che si sono potute confrontare.
      val marks = if (allCompared) joinAcrossSpaces(reference.text, mergeRanges(refChanged)) else emptyList()
      clip(reference.text, marks, maxChars, compared = allCompared)
    } else {
      out.getValue(v.id)
    }
  }
  return ordered
}

/** Dove comincia ogni pezzo nel testo: `starts[i]` per il pezzo `i`, e in fondo la lunghezza del testo. */
private fun tokenStarts(tokens: List<String>): IntArray {
  val starts = IntArray(tokens.size + 1)
  for (i in tokens.indices) starts[i + 1] = starts[i] + tokens[i].length
  return starts
}

/** I caratteri dei pezzi [from]..[to) di [text]; null se sono solo spazi (si segnano parole, non buchi). */
private fun charRange(text: String, starts: IntArray, from: Int, to: Int): IntRange? {
  if (from >= to) return null
  val start = starts[from]
  val end = starts[to]
  var blank = true
  for (i in start until end) {
    if (!text[i].isWhitespace()) {
      blank = false
      break
    }
  }
  if (blank) return null
  return start until end
}

/**
 * Due tratti segnati separati solo da spazi diventano uno: «8:30 al parcheggio» si legge come un passaggio, non come tre
 * macchie (sul tablet, 25/11/2026).
 */
private fun joinAcrossSpaces(text: String, ranges: List<IntRange>): List<IntRange> {
  if (ranges.size < 2) return ranges
  val sorted = mergeRanges(ranges)
  val out = ArrayList<IntRange>()
  var current = sorted.first()
  for (r in sorted.drop(1)) {
    val gap = text.substring(current.last + 1, r.first)
    current = if (gap.isNotEmpty() && gap.all { it == ' ' }) current.first..r.last else {
      out += current
      r
    }
  }
  out += current
  return out
}

private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
  if (ranges.isEmpty()) return ranges
  val sorted = ranges.sortedBy { it.first }
  val out = ArrayList<IntRange>()
  var current = sorted.first()
  for (r in sorted.drop(1)) {
    current = if (r.first <= current.last + 1) current.first..maxOf(current.last, r.last) else {
      out += current
      r
    }
  }
  out += current
  return out
}

/** L'estratto attorno al primo tratto diverso: un po' di contesto prima, fino a [maxChars], ai confini delle parole. */
private fun clip(text: String, changed: List<IntRange>, maxChars: Int, compared: Boolean): FluidVersionExcerpt {
  if (text.length <= maxChars) return FluidVersionExcerpt(text, changed, false, false, compared)
  val first = changed.firstOrNull()?.first ?: 0
  var start = (first - maxChars / 4).coerceAtLeast(0)
  if (start > 0) {
    val space = text.lastIndexOf(' ', start).let { if (it < 0) text.lastIndexOf('\n', start) else it }
    start = if (space in 0 until first) space + 1 else start
  }
  var end = (start + maxChars).coerceAtMost(text.length)
  if (end < text.length) {
    val space = text.lastIndexOf(' ', end)
    if (space > start + maxChars / 2) end = space
  }
  val slice = text.substring(start, end)
  val shifted = changed.mapNotNull { r ->
    val s = (r.first - start).coerceAtLeast(0)
    val e = (r.last - start).coerceAtMost(slice.length - 1)
    if (e < s || r.last < start || r.first >= end) null else s..e
  }
  return FluidVersionExcerpt(slice, shifted, start > 0, end < text.length, compared)
}

/**
 * L'ora di una versione come la dice il foglio: «Oggi, 14:32», «Ieri, 9:10», «21 nov, 18:05», «21 nov 2025, 18:05»; in
 * inglese americano «Yesterday, 9:10 AM», «Nov 21, 6:05 PM», «Nov 21, 2025, 6:05 PM». Pura, con il giorno di oggi dato
 * ([today]).
 *
 * F8.53: i formati seguono [locale] (i pattern di ICU per «jmm», «dMMM» e «dMMMy»; l'ora con la lunghezza chiesta, così in
 * italiano resta «9:10» e non «09:10»); in italiano escono come prima. Di serie le parole sono quelle della lingua di
 * [locale].
 */
fun fluidVersionTime(
  millis: Long,
  zone: ZoneId,
  locale: Locale,
  today: LocalDate,
  labels: FluidVersionLabels = FluidVersionLabels.of(FluidLanguage.of(locale)),
): String {
  val at = Instant.ofEpochMilli(millis).atZone(zone)
  val time = versionFormatter(locale, "jmm", "H:mm").format(at)
  val day = at.toLocalDate()
  return when (day) {
    today -> labels.today(time)
    today.minusDays(1) -> labels.yesterday(time)
    else -> {
      val formatter = if (day.year == today.year) versionFormatter(locale, "dMMM", "d MMM")
        else versionFormatter(locale, "dMMMy", "d MMM yyyy")
      labels.onDay(formatter.format(at).replace(".", ""), time)
    }
  }
}

/**
 * F8.53 · Il formato di [skeleton] nella Locale, dal generatore di pattern di ICU di Android: in italiano «H:mm»,
 * «d MMM», «d MMM y», gli stessi pattern fissi di prima (provati con ICU4J 77.1 il 1/12/2026, in it-IT, it e it-CH); in
 * inglese americano «h:mm a», «MMM d», «MMM d, y»; in inglese britannico «H:mm», «d MMM», «d MMM y». L'ora tiene la
 * lunghezza dello scheletro (`MATCH_HOUR_FIELD_LENGTH`): senza, l'italiano diventerebbe «HH:mm». Dove ICU non c'è (le
 * prove sulla JVM) o il pattern non si legge, il pattern fisso [fallback].
 */
private fun versionFormatter(locale: Locale, skeleton: String, fallback: String): DateTimeFormatter = runCatching {
  val pattern = DateTimePatternGenerator.getInstance(locale)
    .getBestPattern(skeleton, DateTimePatternGenerator.MATCH_HOUR_FIELD_LENGTH)
  DateTimeFormatter.ofPattern(pattern, locale)
}.getOrElse { DateTimeFormatter.ofPattern(fallback, locale) }
