package dev.antigravity.fluidengine.viewer.office

import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F8.52 · Con `FluidOfficeStrings.current = FluidOfficeStrings.english()` il tipo e il pannello di un file sono in inglese. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p52OfficeFamilyEnglishTest {
  @After fun tearDown() {
    // F8.53: torna a «segue la lingua»; rimettere `FluidOfficeStrings()` la inchioderebbe in italiano per le prove dopo.
    FluidOfficeStrings::class.java.getDeclaredField("explicit").apply { isAccessible = true }.set(null, null)
  }

  private fun facts(name: String): Pair<String, List<String>> = runBlocking {
    val file = File("src/test/resources/corpus/$name")
    FluidViewerRegistry.open(RuntimeEnvironment.getApplication(), FluidViewerSource.of(file)).use { document ->
      document.failure?.let { throw AssertionError(it.message, it) }
      val info = document.officeInfo()
      document.type.label.orEmpty() to (info.facts + info.sections.flatMap { s -> listOf(s.title) + s.rows.map { it.label } })
    }
  }

  @Test fun `una cartella di lavoro in inglese e di serie in italiano`() {
    val italian = facts("Celle-100000.xlsx")
    assertEquals("Cartella Excel", italian.first)
    assertTrue(italian.second.toString(), "1 foglio" in italian.second)
    FluidOfficeStrings.current = FluidOfficeStrings.english()
    val english = facts("Celle-100000.xlsx")
    assertEquals(FluidOfficeStrings.english().excel, english.first)
    assertTrue(english.second.toString(), "1 sheet" in english.second)
    for (word in listOf("Fogli", "Documento", "Lettura", "Calcolo", "Contenuto", "1 foglio")) {
      assertTrue("«$word» in ${english.second}", word !in english.second)
    }
  }

  @Test fun `un documento Word in inglese`() {
    FluidOfficeStrings.current = FluidOfficeStrings.english()
    val english = facts("Calibri.docx")
    assertEquals(FluidOfficeStrings.english().word, english.first)
    for (word in listOf("Documento", "Lettura", "Titolo", "Autore", "Caratteri", "Impaginazione", "Parole")) {
      assertTrue("«$word» in ${english.second}", word !in english.second)
    }
  }
}
