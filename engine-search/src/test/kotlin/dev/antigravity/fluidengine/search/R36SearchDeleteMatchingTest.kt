package dev.antigravity.fluidengine.search

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/**
 * R36-B · `FluidSearchIndex.deleteMatching` alla chiusura della review: senza filtri non svuota l'indice (per quello c'e'
 * `deleteAll`, che fa ripartire anche i segni delle sorgenti), e una lista di valori piu' lunga del tetto di SQLite si
 * spezza in blocchi.
 *
 * Il SQLite di queste prove e' quello **LEGACY** di Robolectric (sqlite4java, SQLite 3.8.7 con FTS4): come sui telefoni
 * da Android 8 ad Android 11 (API 26–30, SQLite prima della 3.32) una domanda accetta al piu' 999 argomenti. Il SQLite
 * NATIVE di Robolectric e' il 3.32.2, che ne accetta 32 766, e non vedrebbe il problema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class R36SearchDeleteMatchingTest {
  private val schema = FluidSearchSchema.titleAndBody("search-delete-matching")

  private fun doc(i: Int, kind: String = "pdf", source: String = if (i % 2 == 0) "nas" else "cloud") =
    FluidSearchDocument("doc$i", mapOf("title" to "fattura $i"), kind = kind,
      attributes = mapOf("codice" to setOf("c$i"), "sorgente" to setOf(source)))

  @Test fun ilSqliteDelleProveHaIlTettoDei999ArgomentiComeApi26a30() {
    val db = SQLiteDatabase.create(null)
    try {
      // Gli argomenti arrivano come testo: si confrontano con un testo.
      fun select(count: Int) = db.rawQuery("SELECT 1 WHERE '1' IN (${List(count) { "?" }.joinToString(",")})",
        Array(count) { "1" }).use { it.count }
      assertEquals(1, select(999))
      assertNotNull("1000 argomenti devono fallire come su API 26–30", runCatching { select(1000) }.exceptionOrNull())
    } finally {
      db.close()
    }
  }

  @Test fun deleteMatchingSenzaFiltriLanciaENonToccaNiente() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put(listOf(doc(1), doc(2, kind = "nota")))
      index.apply("archivio", FluidSearchChanges(cursor = "r36"))
      val generation = index.generation.value
      val calls = listOf<suspend () -> Int>(
        { index.deleteMatching() },
        { index.deleteMatching(kinds = emptySet(), attributes = emptyMap()) },
        { index.deleteMatching(attributes = mapOf("codice" to emptySet())) },
        { index.deleteMatching(attributes = mapOf("codice" to emptySet(), "sorgente" to emptySet())) },
      )
      for ((n, call) in calls.withIndex()) {
        val error = runCatching { call() }.exceptionOrNull()
        assertTrue("chiamata $n: $error", error is IllegalArgumentException)
      }
      // Niente tolto, niente scritto, i segni delle sorgenti intatti.
      assertEquals(2, index.stats().documents)
      assertEquals(generation, index.generation.value)
      assertEquals("r36", index.cursor("archivio"))
      // Con un filtro solo funziona; un nome con l'insieme vuoto accanto non filtra.
      assertEquals(1, index.deleteMatching(kinds = setOf("nota"), attributes = mapOf("sorgente" to emptySet())))
      assertEquals(1, index.stats().documents)
      assertEquals("r36", index.cursor("archivio"))
    }
  }

  @Test fun deleteMatchingSpezzaIValoriInBlocchiSottoIlTettoDiSqlite() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0 until 1_250).map { doc(it, kind = if (it % 10 == 0) "nota" else "pdf") })
      assertEquals(1_250, index.stats().documents)
      // 1 201 valori per «codice» (uno che non c'e'), insieme al tipo e alla sorgente: i pdf pari fra 0 e 1199.
      val codes = (0 until 1_200).map { "c$it" }.toSet() + "assente"
      val deleted = index.deleteMatching(kinds = setOf("pdf"), attributes = mapOf("codice" to codes, "sorgente" to setOf("nas")))
      val expected = (0 until 1_200).filter { it % 2 == 0 && it % 10 != 0 }
      assertEquals(expected.size, deleted)
      assertEquals(1_250 - expected.size, index.stats().documents)
      val left = index.get((0 until 1_250).map { "doc$it" }).keys
      assertEquals((0 until 1_250).filter { it !in expected }.map { "doc$it" }.toSet(), left)
      // I filtri dell'indice restano allineati: i pdf «nas» con quei codici non ci sono piu'.
      val stillThere = index.search(FluidSearchQuery("", kinds = setOf("pdf"), attributes = mapOf("sorgente" to setOf("nas")),
        limit = FluidSearchQuery.MaxLimit))
      assertTrue(stillThere.hits.all { it.id.removePrefix("doc").toInt() >= 1_200 })

      // Solo valori, piu' di 999 (anche quelli gia' tolti): tutti i documenti con quei codici, di ogni tipo e sorgente.
      val more = index.deleteMatching(attributes = mapOf("codice" to (0 until 1_100).map { "c$it" }.toSet()))
      assertEquals(1_100 - expected.count { it < 1_100 }, more)
      // Restano i documenti da 1100 in su, tranne quelli tolti la prima volta.
      assertEquals(150 - expected.count { it >= 1_100 }, index.stats().documents)

      // Piu' di 999 tipi: anche loro a blocchi. Le note rimaste sono quelle da 1100 a 1240.
      val kinds = (0 until 1_200).map { "tipo$it" }.toSet() + "nota"
      assertEquals(15, index.deleteMatching(kinds = kinds))
      assertEquals(150 - expected.count { it >= 1_100 } - 15, index.stats().documents)
      assertEquals(0, index.deleteMatching(kinds = kinds, attributes = mapOf("codice" to codes)))
    }
  }
}
