package dev.antigravity.fluidengine.viewer.data

import android.content.Context
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * F8.35c · Le informazioni di un file con una riga, una parola o una colonna sola dicono «1 riga», «1 parola», «1 colonna»,
 * non «1 righe», «1 parole», «1 colonne».
 */
// F8.53: la prova legge le parole italiane di serie; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p35cDataPluralsTest {
  private lateinit var context: Context
  private lateinit var dir: File

  @Before fun setUp() {
    context = RuntimeEnvironment.getApplication()
    dir = File(context.cacheDir, "prove-f8-35c").apply { mkdirs() }
  }

  @After fun tearDown() {
    dir.deleteRecursively()
  }

  /** I fatti in cima (senza sezione) e le righe delle sezioni, come «sezione · etichetta: valore». */
  private fun details(name: String, text: String): List<String> = runBlocking {
    val file = File(dir, name).apply { writeText(text) }
    val document = FluidViewerRegistry.open(context, FluidViewerSource.of(file))
    try {
      ((document.content as? FluidViewerContent.Grid)?.source as? DataCsvGrid)?.awaitIndex()
      document.details.consistentCopy().map { if (it.section == null) it.value else "${it.section} · ${it.label}: ${it.value}" }
    } finally {
      document.close()
    }
  }

  private fun facts(name: String, text: String): List<String> = details(name, text).filter { " · " !in it }

  @Test fun `un markdown di una riga e una parola`() {
    val facts = facts("nota.md", "ciao")
    assertTrue(facts.toString(), "1 riga" in facts)
    assertTrue(facts.toString(), "1 parola" in facts)
  }

  @Test fun `un csv di una colonna`() {
    val facts = facts("importi.csv", "importo\n12\n30\n")
    assertTrue(facts.toString(), "1 colonna" in facts)
  }

  @Test fun `un json con un nodo solo e un ndjson di una riga`() {
    val json = facts("vuoto.json", "{}")
    assertTrue(json.toString(), "1 nodo" in json)
    val ndjson = details("una.ndjson", "{\"a\": 1}\n")
    assertTrue(ndjson.toString(), "Struttura · Radice: 1 riga" in ndjson)
  }
}
