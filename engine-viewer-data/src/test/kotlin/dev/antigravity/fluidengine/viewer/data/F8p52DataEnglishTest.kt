package dev.antigravity.fluidengine.viewer.data

import android.content.Context
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerDetail
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * F8.52 · La famiglia «data» in inglese dal registro alla pagina: le date e i numeri nella Locale (en-US e it-IT), le
 * ripetizioni, i contatti, gli errori, i libri protetti e il pannello info di ogni file di prova senza una parola
 * italiana. Senza passare niente resta l'italiano di prima, anche su un telefono in un'altra lingua.
 */
// F8.53: la prova legge le parole italiane di serie; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p52DataEnglishTest {
  private lateinit var context: Context
  private lateinit var dir: File

  private val italian = DataWords.Italian
  private val american = DataWords(FluidDataStrings.english(), Locale.US)
  private val date = LocalDate.of(2026, 12, 1)
  private val monday = IcsTime(LocalDate.of(2026, 11, 23), LocalTime.of(10, 0), null, null)

  @Before fun setUp() {
    context = RuntimeEnvironment.getApplication()
    dir = File(context.cacheDir, "prove-f8-52").apply { mkdirs() }
  }

  @After fun tearDown() {
    FluidViewerRegistry.install(FluidDataFamily())
    dir.deleteRecursively()
  }

  /** Lo spazio stretto che Java mette davanti a «PM» diventa uno spazio normale. */
  private fun plain(text: String): String = text.replace(' ', ' ').replace(' ', ' ')

  @Test fun `la Locale viene dall'app, altrimenti dalle parole e dal telefono`() {
    val english = FluidDataSettings(strings = FluidDataStrings.english())
    assertEquals(Locale.US, english.formatLocaleFor(Locale.US))
    assertEquals(Locale.UK, english.formatLocaleFor(Locale.UK))
    assertEquals(Locale.US, english.formatLocaleFor(Locale.ITALY))
    assertEquals(Locale.US, english.formatLocaleFor(Locale.GERMANY))
    assertEquals(Locale.GERMANY, english.copy(locale = Locale.GERMANY).formatLocaleFor(Locale.US))
    // Senza passare niente: l'italiano di prima su qualunque telefono.
    for (phone in listOf(Locale.ITALY, Locale.US, Locale.GERMANY)) {
      assertEquals(Locale.ITALY, FluidDataSettings().formatLocaleFor(phone))
    }
    assertEquals(Locale.US, FluidDataSettings(locale = Locale.US).formatLocaleFor(Locale.ITALY))
  }

  @Test fun `date e ore con Locale ITALY come prima`() {
    assertEquals("martedì 1 dicembre 2026", italian.fullDate(date))
    assertEquals("1 dicembre 2026", italian.longDate(date))
    assertEquals("1 dic 2026", italian.mediumDate(date))
    assertEquals("1 dicembre", italian.dayMonth(date))
    assertEquals("1 dic", italian.dayShortMonth(date))
    assertEquals("15:05", italian.time(LocalTime.of(15, 5)))
    assertEquals("martedì 1 dicembre 2026, 15:05", italian.fullDateTime(date.atTime(15, 5)))
    assertEquals("3 marzo", italian.dayMonthOf(3, 3))
    assertEquals("15 marzo 1990", DataVcard.date("19900315"))
    assertEquals("15 marzo", DataVcard.date("--0315"))
  }

  @Test fun `date e ore con Locale US`() {
    assertEquals("Tuesday, December 1, 2026", american.fullDate(date))
    assertEquals("December 1, 2026", american.longDate(date))
    assertEquals("Dec 1, 2026", american.mediumDate(date))
    assertEquals("December 1", american.dayMonth(date))
    assertEquals("Dec 1", american.dayShortMonth(date))
    assertEquals("3:05 PM", plain(american.time(LocalTime.of(15, 5))))
    assertEquals("Tuesday, December 1, 2026, 3:05 PM", plain(american.fullDateTime(date.atTime(15, 5))))
    assertEquals("March 3", american.dayMonthOf(3, 3))
    assertEquals("March 15, 1990", DataVcard.date("1990-03-15", american))
    assertEquals("March 15", DataVcard.date("--0315", american))
  }

  @Test fun `numeri e misure con Locale ITALY e US`() {
    assertEquals("100.000", italian.count(100_000))
    assertEquals("100,000", american.count(100_000))
    assertEquals("500 byte", italian.size(500))
    assertEquals("500 bytes", american.size(500))
    assertEquals("1 byte", american.size(1))
    assertEquals("2,4 MB", italian.size(2_400_000))
    assertEquals("2.4 MB", american.size(2_400_000))
    assertEquals("2 MB", american.size(2_000_000))
    assertEquals("Mostra altri 100 · 100 di 1.250", italian.showMore(100, 1_250))
    assertEquals("Show 100 more · 100 of 1,250", american.showMore(100, 1_250))
    assertEquals("Il file continua: mostrati i primi 100.000 valori", italian.truncated(100_000))
    assertEquals("The file goes on: the first 100,000 values are shown", american.truncated(100_000))
    // Con un'altra Locale i numeri la seguono anche nelle frasi di prima.
    val german = DataWords(FluidDataStrings.english(), Locale.GERMANY)
    assertEquals("Show 100 more · 100 of 1.250", german.showMore(100, 1_250))
    assertEquals("Mostra altri 100 · 100 di 1,250", DataWords(FluidDataStrings(), Locale.US).showMore(100, 1_250))
  }

  @Test fun `le ripetizioni in inglese e in italiano`() {
    fun both(rule: String) = DataIcs.describeRule(rule, monday) to DataIcs.describeRule(rule, monday, american)
    assertEquals("Ogni settimana il lunedì e il mercoledì" to "Every week on Monday and Wednesday", both("FREQ=WEEKLY;BYDAY=MO,WE"))
    assertEquals("Ogni giorno feriale" to "Every weekday", both("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"))
    assertEquals("Ogni mese l'ultimo venerdì, per 10 volte" to "Every month on the last Friday, 10 times",
      both("FREQ=MONTHLY;BYDAY=-1FR;COUNT=10"))
    assertEquals("Ogni mese il giorno 23" to "Every month on day 23", both("FREQ=MONTHLY"))
    assertEquals("Ogni mese l'ultimo giorno" to "Every month on the last day", both("FREQ=MONTHLY;BYMONTHDAY=-1"))
    assertEquals("Ogni anno il 3 marzo" to "Every year on March 3", both("FREQ=YEARLY;BYMONTH=3;BYMONTHDAY=3"))
    assertEquals("Ogni 2 settimane il lunedì, fino al 30 giugno 2027" to "Every 2 weeks on Monday, until June 30, 2027",
      both("FREQ=WEEKLY;INTERVAL=2;UNTIL=20270630T000000Z"))
    assertEquals("Si ripete (FREQ=SECONDLY)" to "Repeats (FREQ=SECONDLY)", both("FREQ=SECONDLY"))
  }

  @Test fun `il calendario in inglese, stati e avvisi compresi`() {
    val text = """
      BEGIN:VCALENDAR
      VERSION:2.0
      BEGIN:VTODO
      SUMMARY:Report
      STATUS:COMPLETED
      BEGIN:VALARM
      TRIGGER:-PT2H
      END:VALARM
      END:VTODO
      BEGIN:VEVENT
      DTSTART;VALUE=DATE:20261203
      DTEND;VALUE=DATE:20261206
      STATUS:CONFIRMED
      END:VEVENT
      END:VCALENDAR
    """.trimIndent()
    val english = DataIcs.parse(text, american).events
    val todo = english.single { it.todo }
    assertEquals("Completed", todo.status)
    assertTrue(todo.completed)
    assertEquals(listOf("Alert 2 hours before"), todo.alarms)
    val event = english.single { !it.todo }
    assertEquals("Confirmed", event.status)
    val zone = ZoneId.of("Europe/Rome")
    assertEquals("Thursday, December 3, 2026", DataWhen.day(event, zone, american))
    assertEquals("All day · December 3 – December 5", DataWhen.time(event, zone, "All day", american))
    assertTrue(DataWhen.plainText(english, zone, "All day", american).startsWith("(no title)\nThursday, December 3, 2026"))
    val before = DataIcs.parse(text).events
    assertEquals("Completata", before.single { it.todo }.status)
    assertTrue(before.single { it.todo }.completed)
    assertEquals(listOf("Avviso 2 ore prima"), before.single { it.todo }.alarms)
    assertEquals("Giovedì 3 dicembre 2026", DataWhen.day(before.single { !it.todo }, zone))
  }

  @Test fun `i contatti in inglese`() {
    val text = """
      BEGIN:VCARD
      VERSION:3.0
      TEL;TYPE=CELL:123
      TEL:456
      ADR;TYPE=HOME:;;Via Roma 1;Pisa;;56100;Italia
      BDAY:19900315
      END:VCARD
    """.trimIndent()
    val contact = DataVcard.parse(text, american).single()
    assertEquals("No name", contact.name)
    assertEquals(listOf("mobile", "phone"), contact.phones.map { it.label })
    assertEquals("home", contact.addresses.single().label)
    assertEquals("March 15, 1990", contact.birthday)
    assertTrue("birthday: March 15, 1990" in dataContactsPlainText(listOf(contact), american))
    val before = DataVcard.parse(text).single()
    assertEquals("Senza nome", before.name)
    assertEquals(listOf("cellulare", "telefono"), before.phones.map { it.label })
    assertEquals("compleanno: 15 marzo 1990", dataContactsPlainText(listOf(before)).lines().last())
  }

  @Test fun `gli errori di JSON in inglese`() {
    val english = DataJsonParser.parse("{\"a\" 1}", words = american).error!!
    assertEquals("expected “:” after the key “a”, found “1”", english.message)
    assertEquals("atteso «:» dopo la chiave «a», trovato «1»", DataJsonParser.parse("{\"a\" 1}").error!!.message)
  }

  // --- Dal registro -----------------------------------------------------------------------------------------------

  private fun file(name: String): File {
    val out = File(dir, name)
    requireNotNull(javaClass.classLoader!!.getResourceAsStream("data/$name")) { "manca data/$name" }.use { input ->
      out.outputStream().use { input.copyTo(it) }
    }
    return out
  }

  private fun open(name: String): Pair<String, List<FluidViewerDetail>> = runBlocking {
    val document = FluidViewerRegistry.open(context, FluidViewerSource.of(file(name)))
    try {
      ((document.content as? FluidViewerContent.Grid)?.source as? DataCsvGrid)?.awaitIndex()
      document.type.label.orEmpty() to document.details.consistentCopy().toList()
    } finally {
      document.close()
    }
  }

  private val files = listOf(
    "nota.md", "pagina.html", "spese.csv", "misure.tsv", "config.json", "impostazioni.jsonc", "eventi.ndjson", "rotto.json",
    "catalogo.xml", "Info.plist", "binario.plist", "libro3.epub", "libro2.epub", "protetto.epub", "messaggio.eml",
    "charset.eml", "riunioni.ics", "contatti.vcf",
  )

  /** Le parole fisse italiane che in inglese cambiano: nessuna etichetta e nessuna sezione puo' restare cosi'. */
  private fun italianOnly(): Set<String> {
    fun strings(set: Any): List<String> = set.javaClass.declaredFields
      .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
      .flatMap { field ->
        field.isAccessible = true
        val value = field.get(set)
        when {
          value is String -> listOf(value)
          value is Function<*> -> emptyList()
          value != null && value.javaClass.name.startsWith("dev.antigravity.") -> strings(value)
          else -> emptyList()
        }
      }
    return strings(FluidDataStrings()).toSet() - strings(FluidDataStrings.english()).toSet()
  }

  @Test fun `il pannello info in inglese non ha etichette italiane`() {
    FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english(), locale = Locale.US)))
    val italian = italianOnly()
    for (name in files) {
      val (type, details) = open(name)
      assertTrue("$name: il tipo «$type»", type !in italian)
      val left = details.flatMap { listOfNotNull(it.label, it.section) }.filter { it in italian }
      assertTrue("$name: etichette italiane $left", left.isEmpty())
      val reading = details.filter { it.section == "Reading" }.associate { it.label to it.value }
      assertEquals(name, "engine-viewer-data, no network", reading["Reader"])
    }
  }

  @Test fun `i fatti, gli errori e le date del pannello in inglese`() {
    FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english(), locale = Locale.US)))
    val (type, broken) = open("rotto.json")
    assertEquals("JSON Data", type)
    assertTrue(broken.toString(), broken.any { it.section == null && it.value == "invalid" })
    assertTrue(broken.toString(), broken.any { it.section == "Validity" && it.value.startsWith("error at line ") })
    val protected = open("protetto.epub").second
    val facts = protected.filter { it.section == null }.map { it.value }
    assertTrue(facts.toString(), "DRM protected" in facts)
    assertTrue(facts.toString(), "file encryption" in facts)
    val reason = protected.single { it.section == "Protection" && it.label == "Reason" }.value
    assertTrue(reason, reason.startsWith("The text of the book is encrypted (1 resource, "))
    val mail = open("messaggio.eml").second.single { it.section == "Message" && it.label == "Date" }.value
    assertTrue(mail, Regex("^\\w+day, \\w+ \\d{1,2}, \\d{4}, ").containsMatchIn(mail))
  }

  @Test fun `senza passare niente il pannello e i tipi restano in italiano`() {
    val (type, details) = open("protetto.epub")
    assertEquals("Libro EPUB", type)
    assertTrue(details.any { it.section == "Lettura" && it.label == "Lettore" && it.value == "engine-viewer-data, senza rete" })
    val mail = open("messaggio.eml").second.single { it.section == "Messaggio" && it.label == "Data" }.value
    assertTrue(mail, Regex("^\\p{L}+ \\d{1,2} \\p{L}+ \\d{4}, \\d{2}:\\d{2}$").containsMatchIn(mail))
  }

  @Test fun `i nomi dei tipi seguono le parole della famiglia`() {
    val english = FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english()))
    assertEquals(
      listOf("Markdown Document", "Web Page", "CSV Table", "TSV Table", "JSON Data", "NDJSON Data", "XML Document",
        "Property List", "EPUB Book", "Email Message", "Calendar", "Contacts"),
      english.types.map { it.label },
    )
    assertEquals(
      listOf("Documento Markdown", "Pagina web", "Tabella CSV", "Tabella TSV", "Dati JSON", "Dati NDJSON", "Documento XML",
        "Property list", "Libro EPUB", "Messaggio di posta", "Calendario", "Contatti"),
      FluidDataFamily().types.map { it.label },
    )
  }
}
