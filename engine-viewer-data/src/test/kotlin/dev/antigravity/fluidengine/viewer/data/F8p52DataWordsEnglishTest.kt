package dev.antigravity.fluidengine.viewer.data

import java.lang.reflect.Modifier
import java.time.DayOfWeek
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Tutte le parole della famiglia «data» in inglese ([FluidDataStrings.english]), coi gruppi nuovi: tipi,
 * pagine, pannello info, calendario, contatti ed errori.
 */
class F8p52DataWordsEnglishTest {

  @Suppress("UNCHECKED_CAST")
  private fun call(f: Any, vararg a: Any?): String = when (a.size) {
    1 -> (f as (Any?) -> Any?)(a[0])
    2 -> (f as (Any?, Any?) -> Any?)(a[0], a[1])
    3 -> (f as (Any?, Any?, Any?) -> Any?)(a[0], a[1], a[2])
    else -> error("troppi argomenti: ${a.size}")
  }.toString()

  /** Tutte le parole di una lista, lette per riflessione: i gruppi si aprono, le funzioni vogliono il loro campione. */
  private fun words(set: Any, samples: Map<String, (Any) -> String>, prefix: String = ""): Map<String, String> = buildMap {
    for (field in set.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }) {
      field.isAccessible = true
      val value = field.get(set)
      val key = prefix + field.name
      when {
        value is String -> put(key, value)
        value is Function<*> -> put(key, (samples[key] ?: error("$key è una funzione senza campione"))(value))
        value != null && value.javaClass.name.startsWith("dev.antigravity.") -> putAll(words(value, samples, "$key."))
        else -> error("$key: tipo non previsto (${value?.javaClass})")
      }
    }
  }

  /** Nessun campo dell'inglese resta uguale all'italiano, salvo [neutral] (la stessa parola nelle due lingue). */
  private fun assertTranslated(label: String, italian: Map<String, String>, english: Map<String, String>, neutral: Set<String>) {
    assertEquals("$label: gli stessi campi nelle due lingue", italian.keys, english.keys)
    val same = italian.filter { (key, value) -> english.getValue(key) == value && key !in neutral }.keys
    assertTrue("$label: rimaste in italiano: $same", same.isEmpty())
    val gone = neutral.filter { italian[it] == null || italian[it] != english[it] }
    assertTrue("$label: eccezioni che non servono: $gone", gone.isEmpty())
    assertTrue("$label: campi vuoti", english.filterValues { it.isBlank() }.isEmpty())
    val marks = english.filterValues { value -> value.any { it in "«»àèìòù" } }
    assertTrue("$label: segni dell'italiano nell'inglese: $marks", marks.isEmpty())
  }

  private val samples1: Map<String, (Any) -> String> = mapOf(
    "showMore" to { f -> call(f, 1, 1) + "|" + call(f, 3, 3) },
    "truncated" to { f -> call(f, 1) + "|" + call(f, 3) },
    "remoteBlocked" to { f -> call(f, 1) + "|" + call(f, 3) },
    "chapter" to { f -> call(f, 1, 1, 1) + "|" + call(f, 3, 3, 3) },
    "textSizeStep" to { f -> call(f, 1) + "|" + call(f, 3) },
    "formatLocale" to { f -> call(f, Locale.ITALY) },
    "page.bytes" to { f -> call(f, 1L, "1") + "|" + call(f, 3L, "3") },
    "page.errorAt" to { f -> call(f, 1, 1, "x") + "|" + call(f, 3, 3, "x") },
    "page.keys" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "page.items" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "page.attributeCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "page.childCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "page.rows" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "page.truncatedSource" to { f -> call(f, "x") },
    "page.chapterTitle" to { f -> call(f, 1) + "|" + call(f, 3) },
    "page.chapterEntry" to { f -> call(f, 1, 1) + "|" + call(f, 3, 3) },
    "page.attachmentName" to { f -> call(f, 1) + "|" + call(f, 3) },
    "page.messageName" to { f -> call(f, 1) + "|" + call(f, 3) },
    "page.inviteName" to { f -> call(f, 1) + "|" + call(f, 3) },
    "page.contactName" to { f -> call(f, 1) + "|" + call(f, 3) },
    "contacts.photoOf" to { f -> call(f, "x") },
    "info.withBom" to { f -> call(f, "x") },
    "info.detected" to { f -> call(f, "x") },
    "info.lineCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.headingCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.wordCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.tasksDone" to { f -> call(f, 1, 1) + "|" + call(f, 3, 3) },
    "info.imagesAsText" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.scriptsOff" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.remoteResourcesBlocked" to { f -> call(f, 1, "y") + "|" + call(f, 3, null) },
    "info.columnCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.separatorOther" to { f -> call(f, 'x') },
    "info.firstRows" to { f -> call(f, "1") + "|" + call(f, "3") },
    "info.nodeCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.depthValue" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.rootObject" to { f -> call(f, "x") },
    "info.rootArray" to { f -> call(f, "x") },
    "info.commentCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.trailingCommaCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.errorAt" to { f -> call(f, "x") },
    "info.errorPosition" to { f -> call(f, 1, 1, "x") + "|" + call(f, 3, 3, "x") },
    "info.chapterCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.imageCount" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "info.obfuscatedValue" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.openWithOwner" to { f -> call(f, "x") },
    "info.attachmentCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.unnamedAttachment" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.eventCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.todoCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.unknownZonesValue" to { f -> call(f, "x") },
    "info.contactCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.photoCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "info.moreContacts" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.exceptions" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "calendar.organizer" to { f -> call(f, "x") },
    "calendar.invitees" to { f -> call(f, 1, "1") + "|" + call(f, 3, "3") },
    "calendar.allDayRange" to { f -> call(f, "x", "x", "x") },
    "calendar.timeThere" to { f -> call(f, "x", "x") },
    "calendar.alarmAt" to { f -> call(f, "x") },
    "calendar.alarmBefore" to { f -> call(f, "x") },
    "calendar.alarmAfter" to { f -> call(f, "x") },
    "calendar.minutes" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "calendar.hours" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "calendar.days" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "calendar.weeks" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "calendar.everyDay" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.everyWeek" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.everyMonth" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.everyYear" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.everyHour" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.everyMinute" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.onWeekdays" to { f -> call(f, listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), Locale.US) },
    "calendar.onWeekdaysOfMonth" to { f -> call(f, listOf(FluidDataWeekdayRule(1, DayOfWeek.MONDAY), FluidDataWeekdayRule(null, DayOfWeek.SUNDAY)), Locale.US) },
    "calendar.onMonthDays" to { f -> call(f, listOf(-1)) + "|" + call(f, listOf(1, 15)) },
    "calendar.onWeekdaysOfNamedMonth" to { f -> call(f, listOf(FluidDataWeekdayRule(1, DayOfWeek.MONDAY), FluidDataWeekdayRule(null, DayOfWeek.SUNDAY)), "x", Locale.US) },
    "calendar.onDate" to { f -> call(f, "x") },
    "calendar.times" to { f -> call(f, 1) + "|" + call(f, 3) },
    "calendar.until" to { f -> call(f, "x") },
    "calendar.repeats" to { f -> call(f, "x") },
    "errors.character" to { f -> call(f, 'x') },
    "errors.tooDeep" to { f -> call(f, 1) + "|" + call(f, 3) },
    "errors.unexpectedValue" to { f -> call(f, "x") },
    "errors.expectedKey" to { f -> call(f, "x") },
    "errors.expectedColon" to { f -> call(f, "x", "x") },
    "errors.expectedComma" to { f -> call(f, 'x', "x") },
    "errors.badEscape" to { f -> call(f, "x") },
    "errors.badNumber" to { f -> call(f, "x") },
    "errors.badNumberEnd" to { f -> call(f, "x", "x") },
    "errors.expectedWord" to { f -> call(f, "x") },
    "errors.unexpectedAfterWord" to { f -> call(f, "x") },
    "errors.moreAfterValue" to { f -> call(f, "x") },
    "errors.invalidLine" to { f -> call(f, "x") },
    "errors.readStopped" to { f -> call(f, "x") },
    "errors.misplacedTag" to { f -> call(f, "x") },
    "errors.unknownEntity" to { f -> call(f, "x") },
    "errors.badAttribute" to { f -> call(f, "x") },
    "errors.invalidXmlBecause" to { f -> call(f, "x") },
    "errors.notThatFormat" to { f -> call(f, "x", "x") },
    "errors.unknownPlistType" to { f -> call(f, "x") },
    "errors.brokenPlist" to { f -> call(f, "x") },
    "errors.csvTooLarge" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "errors.entryEncrypted" to { f -> call(f, "x") },
    "errors.entryTooLarge" to { f -> call(f, "x") },
    "errors.entrySuspicious" to { f -> call(f, "x") },
    "errors.entryInvalid" to { f -> call(f, "x") },
    "errors.entryTooBig" to { f -> call(f, "x") },
    "errors.unsupportedCompression" to { f -> call(f, 1) + "|" + call(f, 3) },
    "errors.entryIncomplete" to { f -> call(f, "x") },
    "errors.entryDamaged" to { f -> call(f, "x") },
    "errors.missingPackage" to { f -> call(f, "x") },
    "errors.missingChapter" to { f -> call(f, "x") },
    "errors.encryptedText" to { f -> call(f, 1, "x") + "|" + call(f, 3, "x") },
  )

  @Test fun `tutte le parole dei dati in inglese campo per campo`() {
    assertTranslated(
      "FluidDataStrings", words(FluidDataStrings(), samples1), words(FluidDataStrings.english(), samples1),
      neutral = setOf("cc", "textSizeStep", "info.no", "info.relativeResources", "info.remoteResources", "contacts.fax", "contacts.iphone", "contacts.video"),
    )
  }
}
