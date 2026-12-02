package dev.antigravity.fluidengine.ui.fluid.viewer

import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.49 · E-34 di Pampa Archive: le parole dei visori di `engine-ui` in inglese, **tutte**. Si leggono per riflessione,
 * campo per campo e anche dentro i gruppi (la capsula «Riprendi da…» dei preset): un campo aggiunto domani senza
 * traduzione fa cadere la prova da solo, e un campo funzione senza un campione qui sotto pure.
 */
class F8p49ViewerWordsTest {

  private fun fields(set: Any): Map<String, Any?> = set.javaClass.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) }
    .associate { field ->
      field.isAccessible = true
      field.name to field.get(set)
    }

  @Suppress("UNCHECKED_CAST")
  private fun one(f: Any, a: Any?) = (f as (Any?) -> String)(a)

  @Suppress("UNCHECKED_CAST")
  private fun two(f: Any, a: Any?, b: Any?) = (f as (Any?, Any?) -> String)(a, b)

  @Suppress("UNCHECKED_CAST")
  private fun three(f: Any, a: Any?, b: Any?, c: Any?) = (f as (Any?, Any?, Any?) -> String)(a, b, c)

  private fun numbers(f: Any) = "${one(f, 1)}|${one(f, 3)}"

  private fun pair(f: Any) = two(f, 2, 5)

  /** Come si chiama ogni parola funzione, con valori che toccano il singolare e il plurale. */
  private val samples: Map<String, (Any) -> String> = mapOf(
    "frame.counter" to ::pair,
    "frame.pages" to ::numbers,
    "frame.lines" to ::numbers,
    "frame.sheets" to ::numbers,
    "media.time" to { f -> two(f, "0:10", "3:00") },
    "media.currentChapter" to ::pair,
    "media.sleepMinutes" to { f -> "${one(f, 1)}|${one(f, 15)}|${one(f, 60)}" },
    "pages.counter" to ::pair,
    "pages.page" to ::pair,
    "pages.zoom" to { f -> one(f, 50) },
    "pages.range" to { f -> one(f, 9) },
    "pages.slideNotes" to ::pair,
    "pages.resume.page" to { f -> one(f, 4) },
    "pages.resume.line" to { f -> one(f, 4) },
    "pages.passwordMessageFor" to { f -> one(f, "a.pdf") },
    "pages.outlineEntry" to { f -> two(f, "Uno", 3) },
    "pages.linkToPage" to { f -> one(f, 3) },
    "pages.linkExternal" to { f -> one(f, "example.org") },
    "pages.copyTextTruncated" to ::pair,
    "text.lineRange" to { f -> "${one(f, null)}|${one(f, 40)}" },
    "text.resume.page" to { f -> one(f, 4) },
    "text.resume.line" to { f -> one(f, 4) },
    "grid.sheet" to { f -> "${three(f, "A", 1, 1)}|${three(f, "A", 2, 3)}" },
    "grid.row" to { f -> one(f, 7) },
    "grid.zoom" to { f -> one(f, 50) },
    "imageViewer.zoomState" to { f -> one(f, 50) },
  )

  /** Le parole uguali nelle due lingue. */
  private val same = setOf(
    "frame.file", "pages.password", "pages.zoom", "grid.zoom", "imageViewer.zoomState", "share.video", "share.audio",
    "share.file",
  )

  private fun flatten(prefix: String, set: Any): Map<String, String> = buildMap {
    for ((name, value) in fields(set)) {
      val key = "$prefix$name"
      when {
        value is String -> put(key, value)
        // Un numero non è una parola (i secondi del salto): uguale nelle due lingue, e lo si controlla.
        value is Int -> Unit
        value is Function<*> -> put(key, (samples[key] ?: error("$key è una funzione senza campione nella prova"))(value))
        value != null && value.javaClass.name.startsWith("dev.antigravity.") -> putAll(flatten("$key.", value))
        else -> error("$key: tipo non previsto (${value?.javaClass})")
      }
    }
  }

  @Test
  fun `le parole dei visori in inglese non lasciano campi italiani`() {
    val italian = flatten("", FluidViewerWords())
    val english = flatten("", FluidViewerWords.english())
    assertEquals("gli stessi campi nelle due lingue", italian.keys, english.keys)
    val untranslated = italian.filter { (key, value) -> english.getValue(key) == value && key !in same }.keys
    assertTrue("rimaste in italiano: $untranslated", untranslated.isEmpty())
    val gone = same - italian.keys
    assertTrue("eccezioni che non esistono più: $gone", gone.isEmpty())
    assertTrue("vuote: ${english.filterValues { it.isBlank() }.keys}", english.values.none { it.isBlank() })
    // Nessuna parola italiana riconoscibile resta dentro una frase inglese.
    val leftovers = Regex("\\b(di|il|la|le|un|una|per|non|della|questo|pagina|riga|foglio|cartella)\\b", RegexOption.IGNORE_CASE)
    val mixed = english.filterValues { leftovers.containsMatchIn(it) }
    assertTrue("italiano dentro l'inglese: $mixed", mixed.isEmpty())
    assertEquals(FluidViewerStrings().showInFolder, italian.getValue("frame.showInFolder"))
  }

  @Test
  fun `FluidLabels porta i visori nella sua lingua, e due chiamate sono uguali`() {
    assertEquals(FluidViewerWords(), FluidLabels().viewer)
    assertEquals(FluidViewerWords.english(), FluidLabels.english().viewer)
    // L'app che passa `FluidLabels.english()` in composizione non rifà l'albero a ogni giro: le funzioni sono le stesse.
    assertEquals(FluidLabels.english(), FluidLabels.english())
    assertEquals(FluidViewerWords(), FluidViewerWords())
  }

  /** Le 33 voci che Pampa Archive riscriveva per il suo visore (F2.5), con le parole che usava: ora stanno qui. */
  @Test
  fun `le 33 voci dell'archivio stanno nelle parole dell'engine`() {
    val en = FluidLabels.english().viewer.frame
    val voci = listOf(
      "Show in Folder" to en.showInFolder, "2 of 5" to en.counter(2, 5), "Info" to en.info, "Done" to en.done,
      "No files" to en.empty, "Show controls" to en.showControls, "Hide controls" to en.hideControls,
      "Close" to en.close, "Copy value" to en.copy, "File" to en.file, "Name" to en.name, "Kind" to en.type,
      "Size" to en.size, "Open with…" to en.openWith, "Share" to en.share,
      "Couldn’t complete the action" to en.actionFailed, "1 page|2 pages" to "${en.pages(1)}|${en.pages(2)}",
      "1 line|2 lines" to "${en.lines(1)}|${en.lines(2)}", "1 sheet|2 sheets" to "${en.sheets(1)}|${en.sheets(2)}",
      "Location" to en.location, "Coordinates" to en.coordinates, "Open in Maps" to en.openMap,
      "Chapters" to en.chapters, "More" to en.more, "Copy" to en.copyFile, "Print" to en.print,
      "Rename" to en.rename, "Move" to en.move, "Duplicate" to en.duplicate, "Delete" to en.delete,
      "Show file actions" to en.fileMenu, "Open in Default App" to en.openInDefaultApp,
      "No other app opens this file" to en.noOtherApp,
    )
    assertEquals(33, voci.size)
    voci.forEach { (expected, actual) -> assertEquals(expected, actual) }
    val it = FluidViewerStrings()
    assertEquals("Mostra nella cartella", it.showInFolder)
  }
}
