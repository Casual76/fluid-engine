package dev.antigravity.fluidengine.viewer.scene

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le parole della famiglia 3D in inglese ([FluidSceneStrings.english]), tutte, con le licenze; senza passare
 * niente resta l'italiano di prima.
 */
class F8p52SceneEnglishTest {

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
    "animation" to { f -> call(f, 1) + "|" + call(f, 3) },
    "description" to { f -> call(f, "x") },
    "errors.missingFile" to { f -> call(f, "x") },
    "errors.incompleteFile" to { f -> call(f, "x") },
    "errors.unsupportedExtension" to { f -> call(f, "x") },
    "errors.convertedTooLarge" to { f -> call(f, 1) + "|" + call(f, 3) },
    "errors.stlTooLarge" to { f -> call(f, 1) + "|" + call(f, 3) },
    "errors.missingMaterial" to { f -> call(f, "x") },
    "errors.missingTexture" to { f -> call(f, "x") },
    "errors.textureSideTooLarge" to { f -> call(f, 1) + "|" + call(f, 3) },
  )

  @Test fun `le parole del 3D in inglese campo per campo`() {
    assertTranslated(
      "FluidSceneStrings", words(FluidSceneStrings(), samples1), words(FluidSceneStrings.english(), samples1),
      neutral = emptySet(),
    )
  }


  @Test fun `l'italiano di serie non cambia`() {
    val italian = FluidSceneStrings()
    assertEquals(
      listOf("Formato", "Triangoli", "Vertici", "Materiali", "Texture", "Animazioni", "Dimensioni", "Modello", "Pausa",
        "Riproduci", "Inquadra", "Rotazione automatica", "Il modello non si apre su questo dispositivo", "Apri con…", "Altro"),
      listOf(italian.format, italian.triangles, italian.vertices, italian.materials, italian.textures, italian.animations,
        italian.dimensions, italian.sectionModel, italian.pause, italian.play, italian.frame, italian.autoRotate,
        italian.cannotOpen, italian.openWith, italian.more),
    )
    assertEquals("Animazione 2", italian.animation(2))
    assertEquals("Modello 3D, sedia", italian.description("sedia"))
  }

  private val italianWords = setOf("e", "o", "dei", "del", "della", "di", "dentro", "contributori", "altri", "il", "la", "le", "i", "per", "nel", "nei")

  @Test fun `le licenze in inglese hanno le stesse opere e nessuna parola italiana`() {
    assertEquals(FluidSceneViewerLicensesItalian.map { it.url }, FluidSceneViewerLicensesEnglish.map { it.url })
    for ((italian, english) in FluidSceneViewerLicensesItalian.zip(FluidSceneViewerLicensesEnglish)) {
      assertTrue("${italian.name}: la descrizione resta in italiano", italian.role != english.role)
      val text = listOf(english.name, english.author, english.licence, english.role).joinToString(" ")
      val left = text.split(Regex("[^\\p{L}'’]+")).filter { it in italianWords }
      assertTrue("${english.name}: parole italiane rimaste $left in «$text»", left.isEmpty())
    }
  }
}
