package dev.antigravity.fluidengine.sample.viewer

import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.36 · E-19 di Pampa Archive: `engine-viewer/viewer-types.json`, l'elenco dei tipi che i visori aprono per i filtri
 * «Apri con…» del manifest, è quello vero. Qui, nella galleria, ci sono tutte le famiglie di `engine-viewer-all` (la AR e
 * l'OCR sono estensioni senza tipi loro): il JSON scritto da `FluidViewerType.typesJson()` con il registro vero deve essere
 * il file com'è. Con la variabile d'ambiente `FLUID_VIEWER_TYPES_WRITE=1` la prova riscrive il file invece di confrontarlo
 * (dopo un tipo nuovo in una famiglia o nei preset di serie).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p36ViewerTypesJsonTest {

  @Test fun `viewer-types json e' l'elenco dei visori di adesso`() {
    val families = FluidViewerRegistry.families
    assertTrue("Il registro della galleria ha tutte le famiglie con tipi: ${families.map { it.id }}",
      families.map { it.id }.containsAll(listOf("office", "archive", "data", "graphics", "3d", "pdf")))
    val expected = FluidViewerType.typesJson(families)
    val file = listOf(File("../engine-viewer/viewer-types.json"), File("engine-viewer/viewer-types.json")).first { it.parentFile?.isDirectory == true }
    if (System.getenv("FLUID_VIEWER_TYPES_WRITE") == "1") {
      file.writeText(expected)
      println("F8p36: scritto ${file.canonicalPath} (${families.size} famiglie, ${families.sumOf { it.types.size }} tipi di famiglia)")
      return
    }
    assertTrue("manca ${file.canonicalPath}: FLUID_VIEWER_TYPES_WRITE=1 lo scrive", file.isFile)
    assertEquals("engine-viewer/viewer-types.json non è l'elenco di adesso: rilancia questa prova con FLUID_VIEWER_TYPES_WRITE=1",
      expected, file.readText().replace("\r\n", "\n"))
    // Ogni tipo di ogni famiglia sta nel file col suo id.
    val text = file.readText()
    for (family in families) for (type in family.types) assertTrue("${family.id}/${type.id}", text.contains("{\"id\": \"${type.id}\""))
  }
}
