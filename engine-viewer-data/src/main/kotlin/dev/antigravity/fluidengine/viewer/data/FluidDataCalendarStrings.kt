package dev.antigravity.fluidengine.viewer.data

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * F8.52 · Un giorno della settimana dentro una regola di ripetizione: [position] è la sua posizione nel mese o nell'anno
 * (1 il primo, -1 l'ultimo), `null` se la regola dice solo il giorno.
 */
@Immutable
data class FluidDataWeekdayRule(val position: Int?, val day: DayOfWeek)

/**
 * F8.52 · Le parole delle pagine di un calendario ([FluidDataStrings.calendar]): le schede, gli stati, gli avvisi e la
 * regola di ripetizione detta a parole («Ogni settimana il lunedì e il mercoledì, fino al 30 giugno 2027»). La frase si
 * compone così: la frequenza ([everyDay] … [everyMinute]), uno spazio, il quando ([onWeekdays], [onWeekdaysOfMonth],
 * [onMonthDays], [onWeekdaysOfNamedMonth] o [onDate]) e in coda [times] e [until]. Le date e i nomi dei giorni e dei mesi
 * arrivano nella Locale della pagina.
 */
@Immutable
data class FluidDataCalendarStrings(
  val noEvents: String = "Nessun evento",
  /** Un evento senza titolo. */
  val untitled: String = "(senza titolo)",
  /** Il nome per TalkBack del quadratino di un'attività. */
  val todo: String = "Attività",
  /** Le eccezioni di una ripetizione; [formatted] è il numero già scritto. */
  val exceptions: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 eccezione" else "$f eccezioni" },
  val organizer: (name: String) -> String = { "Organizza $it" },
  val invitees: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 invitato" else "$f invitati" },
  /** Più giorni interi: «Tutto il giorno · dal 3 dicembre al 5 dicembre»; [allDay] è [FluidDataStrings.allDay]. */
  val allDayRange: (allDay: String, from: String, to: String) -> String = { allDay, from, to -> "$allDay · dal $from al $to" },
  /** Un'ora senza fuso. */
  val floatingTime: String = "ora locale, senza fuso",
  /** L'ora dell'evento nel suo fuso: «09:00 ora di New York». */
  val timeThere: (time: String, place: String) -> String = { time, place -> "$time ora di $place" },
  // Gli stati.
  val confirmed: String = "Confermato",
  val tentative: String = "Provvisorio",
  val cancelled: String = "Annullato",
  val completed: String = "Completata",
  val needsAction: String = "Da fare",
  val inProcess: String = "In corso",
  // Gli avvisi.
  /** Un avviso a un'ora precisa, come la scrive il file. */
  val alarmAt: (time: String) -> String = { "Avviso il $it" },
  val alarmAtStart: String = "Avviso all'inizio",
  val alarmBefore: (duration: String) -> String = { "Avviso $it prima" },
  val alarmAfter: (duration: String) -> String = { "Avviso $it dopo" },
  val minutes: (count: Long) -> String = { if (it == 1L) "1 minuto" else "$it minuti" },
  val hours: (count: Long) -> String = { if (it == 1L) "1 ora" else "$it ore" },
  val days: (count: Long) -> String = { if (it == 1L) "1 giorno" else "$it giorni" },
  val weeks: (count: Long) -> String = { if (it == 1L) "1 settimana" else "$it settimane" },
  // La ripetizione.
  val everyDay: (interval: Int) -> String = { if (it == 1) "Ogni giorno" else "Ogni $it giorni" },
  /** Dal lunedì al venerdì, ogni settimana. */
  val everyWeekday: String = "Ogni giorno feriale",
  val everyWeek: (interval: Int) -> String = { if (it == 1) "Ogni settimana" else "Ogni $it settimane" },
  val everyMonth: (interval: Int) -> String = { if (it == 1) "Ogni mese" else "Ogni $it mesi" },
  val everyYear: (interval: Int) -> String = { if (it == 1) "Ogni anno" else "Ogni $it anni" },
  val everyHour: (interval: Int) -> String = { if (it == 1) "Ogni ora" else "Ogni $it ore" },
  val everyMinute: (interval: Int) -> String = { if (it == 1) "Ogni minuto" else "Ogni $it minuti" },
  /** I giorni di una ripetizione settimanale: «il lunedì e il mercoledì». */
  val onWeekdays: (days: List<DayOfWeek>, locale: Locale) -> String = { days, locale ->
    italianList(days.map { italianWeekday(it, locale) })
  },
  /** I giorni di una ripetizione mensile: «il primo lunedì», «l'ultimo venerdì», «la domenica». */
  val onWeekdaysOfMonth: (days: List<FluidDataWeekdayRule>, locale: Locale) -> String = { days, locale ->
    italianList(days.map { italianPosition(it, locale) })
  },
  /** I giorni del mese: «il giorno 23», «il giorno 1 e 15», «l'ultimo giorno» (-1). */
  val onMonthDays: (days: List<Int>) -> String = {
    if (it == listOf(-1)) "l'ultimo giorno" else "il giorno " + italianList(it.map(Int::toString))
  },
  /** Una ripetizione annuale per giorni della settimana: «il primo lunedì di novembre». */
  val onWeekdaysOfNamedMonth: (days: List<FluidDataWeekdayRule>, month: String, locale: Locale) -> String = { days, month, locale ->
    italianList(days.map { italianPosition(it, locale) }) + " di $month"
  },
  /** Una ripetizione annuale in un giorno: «il 25 novembre»; [date] è giorno e mese nella Locale della pagina. */
  val onDate: (date: String) -> String = { "il $it" },
  /** In coda: «, per 6 volte». */
  val times: (count: Int) -> String = { if (it == 1) ", una volta" else ", per $it volte" },
  /** In coda: «, fino al 30 giugno 2027»; [date] è la data lunga. */
  val until: (date: String) -> String = { ", fino al $it" },
  /** Una regola che le parole non sanno dire. */
  val repeats: (rule: String) -> String = { "Si ripete ($it)" },
) {
  companion object {
    /** Le stesse parole in inglese. */
    fun english(): FluidDataCalendarStrings = FluidDataCalendarStrings(
      noEvents = "No events",
      untitled = "(no title)",
      todo = "To-do",
      exceptions = { n, f -> if (n == 1) "1 exception" else "$f exceptions" },
      organizer = { "Organizer: $it" },
      invitees = { n, f -> if (n == 1) "1 invitee" else "$f invitees" },
      allDayRange = { allDay, from, to -> "$allDay · $from – $to" },
      floatingTime = "local time, no time zone",
      timeThere = { time, place -> "$time $place time" },
      confirmed = "Confirmed",
      tentative = "Tentative",
      cancelled = "Canceled",
      completed = "Completed",
      needsAction = "Needs action",
      inProcess = "In progress",
      alarmAt = { "Alert on $it" },
      alarmAtStart = "Alert at start",
      alarmBefore = { "Alert $it before" },
      alarmAfter = { "Alert $it after" },
      minutes = { if (it == 1L) "1 minute" else "$it minutes" },
      hours = { if (it == 1L) "1 hour" else "$it hours" },
      days = { if (it == 1L) "1 day" else "$it days" },
      weeks = { if (it == 1L) "1 week" else "$it weeks" },
      everyDay = { if (it == 1) "Every day" else "Every $it days" },
      everyWeekday = "Every weekday",
      everyWeek = { if (it == 1) "Every week" else "Every $it weeks" },
      everyMonth = { if (it == 1) "Every month" else "Every $it months" },
      everyYear = { if (it == 1) "Every year" else "Every $it years" },
      everyHour = { if (it == 1) "Every hour" else "Every $it hours" },
      everyMinute = { if (it == 1) "Every minute" else "Every $it minutes" },
      onWeekdays = { days, locale -> "on " + englishList(days.map { it.getDisplayName(TextStyle.FULL, locale) }) },
      onWeekdaysOfMonth = { days, locale -> "on " + englishList(days.map { englishPosition(it, locale) }) },
      onMonthDays = {
        when {
          it == listOf(-1) -> "on the last day"
          it.size == 1 -> "on day ${it[0]}"
          else -> "on days " + englishList(it.map(Int::toString))
        }
      },
      onWeekdaysOfNamedMonth = { days, month, locale -> "on " + englishList(days.map { englishPosition(it, locale) }) + " of $month" },
      onDate = { "on $it" },
      times = { if (it == 1) ", once" else ", $it times" },
      until = { ", until $it" },
      repeats = { "Repeats ($it)" },
    )
  }
}

/** «a, b e c». */
private fun italianList(items: List<String>): String = when (items.size) {
  0 -> ""
  1 -> items[0]
  else -> items.dropLast(1).joinToString(", ") + " e " + items.last()
}

/** Il giorno della settimana con l'articolo giusto: «il lunedì», «la domenica». */
private fun italianWeekday(day: DayOfWeek, locale: Locale): String =
  (if (day == DayOfWeek.SUNDAY) "la " else "il ") + day.getDisplayName(TextStyle.FULL, locale)

/** «il primo lunedì», «la prima domenica», «l'ultimo venerdì»; senza posizione, [italianWeekday]. */
private fun italianPosition(rule: FluidDataWeekdayRule, locale: Locale): String {
  val n = rule.position ?: return italianWeekday(rule.day, locale)
  val feminine = rule.day == DayOfWeek.SUNDAY
  val ordinal = when (n) {
    1 -> "primo"; 2 -> "secondo"; 3 -> "terzo"; 4 -> "quarto"; 5 -> "quinto"; -1 -> "ultimo"; -2 -> "penultimo"
    else -> "$n°"
  }
  val word = if (feminine && ordinal.endsWith("o")) ordinal.dropLast(1) + "a" else ordinal
  val article = when {
    word.startsWith("ultim") -> "l'"
    feminine -> "la "
    else -> "il "
  }
  return "$article$word ${rule.day.getDisplayName(TextStyle.FULL, locale)}"
}

/** «a, b and c». */
private fun englishList(items: List<String>): String = when (items.size) {
  0 -> ""
  1 -> items[0]
  else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
}

/** «the first Monday», «the last Friday», «the 21st Monday»; senza posizione, il nome del giorno. */
private fun englishPosition(rule: FluidDataWeekdayRule, locale: Locale): String {
  val name = rule.day.getDisplayName(TextStyle.FULL, locale)
  val n = rule.position ?: return name
  val ordinal = when (n) {
    1 -> "first"; 2 -> "second"; 3 -> "third"; 4 -> "fourth"; 5 -> "fifth"; -1 -> "last"; -2 -> "second-to-last"
    else -> if (n < 0) "${englishOrdinal(-n)}-to-last" else englishOrdinal(n)
  }
  return "the $ordinal $name"
}

private fun englishOrdinal(n: Int): String {
  val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
  return "$n$suffix"
}
