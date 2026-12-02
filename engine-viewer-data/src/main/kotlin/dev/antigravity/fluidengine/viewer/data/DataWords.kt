package dev.antigravity.fluidengine.viewer.data

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Month
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale

/**
 * F8.52 · La Locale di date e numeri delle pagine di queste impostazioni: quella data dall'app ([FluidDataSettings.locale]),
 * altrimenti quella che le parole scelgono partendo da [configuration] ([FluidDataStrings.formatLocale]).
 */
internal fun FluidDataSettings.formatLocaleFor(configuration: Locale): Locale = locale ?: strings.formatLocale(configuration)

/**
 * La Locale di chi sta scrivendo, per le parole che scrivono un numero da sé (`FluidDataStrings.showMore` e
 * `truncated`, con la firma di prima): [DataText.count] la legge mentre quelle frasi si compongono.
 */
internal object DataLocaleScope {
  private val current = ThreadLocal<Locale?>()

  fun <T> with(locale: Locale, block: () -> T): T {
    val before = current.get()
    current.set(locale)
    try {
      return block()
    } finally {
      current.set(before)
    }
  }

  fun or(default: Locale): Locale = current.get() ?: default
}

/**
 * F8.52 · Le parole di una pagina dei dati e la Locale con cui scrive date e numeri.
 *
 * In italiano le date hanno i formati di sempre («martedì 1 dicembre 2026», «1 dic 2026», «3 marzo», «15:00»); in
 * un'altra lingua quelli della Locale, col suo ordine («Tuesday, December 1, 2026» in en-US, «Tuesday 1 December 2026» in
 * en-GB) e il suo orologio.
 */
internal class DataWords(val strings: FluidDataStrings, val locale: Locale) {
  private val italian = locale.language == "it"

  // --- Numeri --------------------------------------------------------------------------------------------------------

  /** Un numero intero con il separatore delle migliaia della Locale: «100.000», «100,000». */
  fun count(n: Int): String = String.format(locale, "%,d", n)

  fun count(n: Long): String = String.format(locale, "%,d", n)

  /** Un numero col suo nome, scritto da [word] (singolare o plurale). */
  fun counted(n: Int, word: (Int, String) -> String): String = word(n, count(n))

  /** La dimensione decimale per le persone: «2,3 KB», «12.4 MB». */
  fun size(bytes: Long): String = DataText.size(bytes, locale, strings.page.bytes)

  /** «Mostra altri …» dell'albero, coi numeri nella Locale della pagina. */
  fun showMore(shown: Int, total: Int): String = DataLocaleScope.with(locale) { strings.showMore(shown, total) }

  /** «Il file continua: mostrati i primi …», coi numeri nella Locale della pagina. */
  fun truncated(nodes: Int): String = DataLocaleScope.with(locale) { strings.truncated(nodes) }

  /** Il separatore di un CSV, a parole. */
  fun separator(delimiter: Char): String = when (delimiter) {
    ',' -> strings.info.separatorComma
    ';' -> strings.info.separatorSemicolon
    '\t' -> strings.info.separatorTab
    '|' -> strings.info.separatorPipe
    else -> strings.info.separatorOther(delimiter)
  }

  /** Il nome degli a capo di [DataText.newline]: «LF», «CRLF», «CR», «nessuno», «misti». */
  fun newline(kind: String): String = when (kind) {
    DataText.NoNewline -> strings.info.noLineEndings
    DataText.MixedNewlines -> strings.info.mixedLineEndings
    else -> kind
  }

  // --- Date ----------------------------------------------------------------------------------------------------------

  /** L'ora: «15:00», «3:00 PM». */
  fun time(time: TemporalAccessor): String = (
    if (italian) DateTimeFormatter.ofPattern("HH:mm", locale)
    else DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    ).format(time)

  /** Il giorno per intero: «martedì 1 dicembre 2026». */
  fun fullDate(date: TemporalAccessor): String = styled(date, "EEEE d MMMM yyyy", FormatStyle.FULL)

  /** La data lunga: «30 giugno 2027». */
  fun longDate(date: TemporalAccessor): String = styled(date, "d MMMM yyyy", FormatStyle.LONG)

  /** La data media: «1 dic 2026». */
  fun mediumDate(date: TemporalAccessor): String = styled(date, "d MMM yyyy", FormatStyle.MEDIUM)

  /** Il giorno e il mese: «3 marzo», «March 3». */
  fun dayMonth(date: TemporalAccessor): String = skeleton(date, "d MMMM", "MMMMd")

  /** Il giorno e il mese corto: «3 nov», «Nov 3». */
  fun dayShortMonth(date: TemporalAccessor): String = skeleton(date, "d MMM", "MMMd")

  /** La data e l'ora per intero: «martedì 1 dicembre 2026, 15:00». */
  fun fullDateTime(moment: TemporalAccessor): String = "${fullDate(moment)}, ${time(moment)}"

  /** Il mese di una ripetizione («novembre») col giorno: «25 novembre», o com'è se la data non esiste. */
  fun dayMonthOf(month: Int, day: Int): String = try {
    dayMonth(MonthDay.of(month, day))
  } catch (_: java.time.DateTimeException) {
    "$day ${monthName(month)}"
  }

  fun monthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL, locale)

  fun monthName(month: Month): String = month.getDisplayName(TextStyle.FULL, locale)

  fun shortMonthName(month: Month): String = month.getDisplayName(TextStyle.SHORT, locale)

  fun weekdayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, locale)

  fun upper(text: String): String = text.uppercase(locale)

  fun lower(text: String): String = text.lowercase(locale)

  private fun styled(date: TemporalAccessor, italianPattern: String, style: FormatStyle): String = (
    if (italian) DateTimeFormatter.ofPattern(italianPattern, locale)
    else DateTimeFormatter.ofLocalizedDate(style).withLocale(locale)
    ).format(date)

  /** Un formato senza uno stile di Java (senza l'anno): in un'altra lingua lo dà Android, nell'ordine della Locale. */
  private fun skeleton(date: TemporalAccessor, italianPattern: String, skeleton: String): String = DateTimeFormatter.ofPattern(
    if (italian) italianPattern else DateFormat.getBestDateTimePattern(locale, skeleton), locale,
  ).format(date)

  companion object {
    /** Le parole italiane di serie, per le letture pure che non ne ricevono altre. */
    val Italian: DataWords by lazy { DataWords(FluidDataStrings(), Locale.ITALY) }

    /** Le parole di [settings] con la Locale che ne risulta su un telefono in [configuration]. */
    fun of(settings: FluidDataSettings, configuration: Locale): DataWords =
      DataWords(settings.strings, settings.formatLocaleFor(configuration))
  }
}

/** Le parole di una pagina in composizione: seguono la configurazione del telefono. */
@Composable
internal fun rememberDataWords(settings: FluidDataSettings): DataWords {
  val configuration = LocalConfiguration.current.locales[0]
  return remember(settings, configuration) { DataWords.of(settings, configuration) }
}
