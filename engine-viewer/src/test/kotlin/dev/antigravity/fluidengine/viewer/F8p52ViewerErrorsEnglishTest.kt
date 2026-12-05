package dev.antigravity.fluidengine.viewer

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le frasi degli errori di engine-viewer ([FluidViewerErrorStrings]) in inglese, tutte; senza passare niente
 * resta l'italiano di prima, e le frasi dell'app arrivano alle eccezioni.
 */
class F8p52ViewerErrorsEnglishTest {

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
    "pdfUnreadable" to { f -> call(f, "x") },
    "permissionDeniedFor" to { f -> call(f, "x") },
    "pdfStreamTooLarge" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "textUnreadable" to { f -> call(f, "x") },
    "notOpened" to { f -> call(f, "x") },
    "tooLargeToOpen" to { f -> call(f, "x") },
    "deviceCannotOpen" to { f -> call(f, "x") },
    "sourceClosed" to { f -> call(f, "x") },
    "streamTooLarge" to { f -> call(f, 1L, "x") + "|" + call(f, 3L, "x") },
    "fileUnreadable" to { f -> call(f, "x") },
    // R7-C1: la copia privata che non si scrive.
    "copyNotSaved" to { f -> call(f, "x") },
    "noSpaceFor" to { f -> call(f, "x") },
  )

  @Test fun `le frasi degli errori in inglese campo per campo`() {
    assertTranslated(
      "FluidViewerErrorStrings", words(FluidViewerErrorStrings(), samples1), words(FluidViewerErrorStrings.english(), samples1),
      neutral = emptySet(),
    )
  }


  @Test fun `l'italiano di serie non cambia e le parole in uso si cambiano`() {
    // F8.53: le frasi di serie seguono la lingua del processo; la prova la fissa (prima dipendeva dalla JVM per caso).
    val before = java.util.Locale.getDefault()
    java.util.Locale.setDefault(java.util.Locale.ITALY)
    try {
      italianByDefault()
    } finally {
      java.util.Locale.setDefault(before)
    }
  }

  private fun italianByDefault() {
    val italian = FluidViewerErrorStrings()
    assertEquals(
      listOf("Immagine non leggibile", "Permesso negato", "Immagine non decodificabile",
        "Formato d'immagine non decodificabile qui", "Copia del PDF non leggibile", "PDF protetto da password",
        "PDF rotto o non valido", "Descrittore non valido", "Memoria disponibile insufficiente per questa anteprima"),
      listOf(italian.imageUnreadable, italian.permissionDenied, italian.imageUndecodable, italian.imageFormatUnsupported,
        italian.pdfCopyUnreadable, italian.pdfProtected, italian.pdfBroken, italian.badDescriptor, italian.noMemory),
    )
    assertEquals("PDF non leggibile: a.pdf", italian.pdfUnreadable("a.pdf"))
    assertEquals("Permesso negato: a", italian.permissionDeniedFor("a"))
    assertEquals("PDF oltre 5 byte da un flusso", italian.pdfStreamTooLarge(5))
    assertEquals("Testo non leggibile: a", italian.textUnreadable("a"))
    assertEquals("Il file non si apre: a", italian.notOpened("a"))
    assertEquals("Il file è troppo grande da aprire: a", italian.tooLargeToOpen("a"))
    assertEquals("Questo dispositivo non apre il file: a", italian.deviceCannotOpen("a"))
    assertEquals("Sorgente chiusa: a", italian.sourceClosed("a"))
    assertEquals("Oltre 5 byte da un flusso: a", italian.streamTooLarge(5, "a"))
    assertEquals("File non leggibile: a", italian.fileUnreadable("a"))
    assertEquals(italian.pdfBroken, FluidViewerErrorStrings.current.pdfBroken)
    try {
      FluidViewerErrorStrings.current = FluidViewerErrorStrings.english()
      assertEquals("The PDF is damaged or invalid", FluidViewerErrorStrings.current.pdfBroken)
    } finally {
      // F8.53: torna a «segue la lingua»; rimettere `FluidViewerErrorStrings()` la inchioderebbe in italiano per le prove dopo.
      FluidViewerErrorStrings::class.java.getDeclaredField("explicit").apply { isAccessible = true }.set(null, null)
    }
  }
}
