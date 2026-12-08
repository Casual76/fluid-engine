package dev.antigravity.fluidengine.search

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidSearchScaleTest {
  private val schema = FluidSearchSchema.titleAndBody("search-scale")

  @Test fun ftsGuidaLaRicercaAncheConIlTipo() = runBlocking {
    withDatabase { db ->
      val filter = FluidSearchIndex.SearchFilter.of(FluidSearchQuery("fattura", kinds = setOf("pdf")))
      val plan = explain(db, filter.lexicalSql, listOf("fattur") + filter.args)
      assertTrue(plan.toString(), plan.first().startsWith("SCAN fts VIRTUAL TABLE INDEX"))
      assertTrue(plan.toString(), plan[1].contains("USING INTEGER PRIMARY KEY"))
    }
  }

  @Test fun iFiltriUsanoIndiceCoprenteDopoMigrazione() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val file = FluidSearchIndex.fileOf(context, schema.name)
    FluidSearchIndex.open(context, schema).use { index ->
      index.put(doc("fattura", labels = setOf("lavoro")))
      index.apply("archivio", FluidSearchChanges(cursor = "r35"))
    }
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.execSQL("DROP INDEX IF EXISTS attrs_key_value_rid")
      db.execSQL("CREATE INDEX IF NOT EXISTS attrs_value ON attrs(key, value)")
    }
    try {
      repeat(2) {
        FluidSearchIndex.open(context, schema).use { index ->
          assertFalse(index.rebuilt)
          assertEquals("r35", index.cursor("archivio"))
          assertEquals(listOf("fattura"), index.search(filtered()).hits.map { it.id })
        }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
          val filter = FluidSearchIndex.SearchFilter.of(filtered())
          for (sql in listOf(filter.countSql, filter.browseSql(50, 0))) {
            val plan = explain(db, sql, filter.args)
            assertTrue(plan.toString(), plan.any { "USING COVERING INDEX attrs_key_value_rid" in it })
          }
          assertEquals(listOf("key", "value", "rid"), db.rawQuery("PRAGMA index_info(attrs_key_value_rid)", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(2)) }
          })
        }
      }
    } finally {
      FluidSearchIndex.open(context, schema).destroy()
    }
  }

  @Test fun ilVocabolarioCaldoSegueLeScritture() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      val cache = FluidSearchIndex::class.java.getDeclaredField("vocabularyCache").apply { isAccessible = true }
      index.put(listOf(doc("uno", "cannone"), doc("due", "canzone")))
      assertEquals("cannone", index.search("cantone ").corrected)
      val warm = cache.get(index)
      assertTrue(warm is MemoryVocabulary)

      index.put(doc("tre", "canzone pianoforte"))
      assertEquals("canzone", index.search("cantone ").corrected)
      assertEquals(listOf("tre"), index.search("pianofrt ").hits.map { it.id })
      assertEquals(listOf("tre"), index.search("pianof").hits.map { it.id })
      assertSame(warm, cache.get(index))

      index.put(doc("tre", "violino"))
      assertNull(index.search("pianofrt ").corrected)
      assertTrue(index.search("pianof").hits.isEmpty())
      assertEquals("cannone", index.search("cantone ").corrected)
      index.delete(listOf("uno"))
      assertEquals("canzone", index.search("cantone ").corrected)
      assertSame(warm, cache.get(index))

      index.deleteAll()
      assertNull(index.search("cantone ").corrected)
      assertSame(warm, cache.get(index))
    }
  }

  @Test fun unaScritturaFallitaNonCambiaIlVocabolario() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put(doc("primo", "anemone"))
      assertEquals("anemone", index.search("anemne ").corrected)
      val before = index.generation.value
      val failed = runCatching {
        index.apply("archivio", FluidSearchChanges(
          deletes = listOf("primo"),
          upserts = listOf(doc("nuovo", "papavero"), FluidSearchDocument("errore", mapOf("assente" to "testo"))),
          cursor = "fallito",
        ))
      }
      assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
      assertEquals(before, index.generation.value)
      assertNull(index.cursor("archivio"))
      assertEquals("anemone", index.search("anemne ").corrected)
      assertNull(index.search("papavro ").corrected)
    }
  }

  @Test fun sfogliaSenzaConteggioConservaOrdineEPaginazione() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0 until 8).map { doc("id$it", timestamp = if (it < 6) it.toLong() / 2 else null) })
      val query = filtered().copy(limit = 3)
      val exact = index.search(query)
      assertEquals(8, exact.total)
      assertEquals(listOf("id4", "id5", "id2"), exact.hits.map { it.id })
      val pages = listOf(0, 3, 6, 9).map { index.search(query.copy(offset = it), includeTotal = false) }
      assertEquals(listOf(4, 7, 8, 0), pages.map { it.total })
      assertEquals(listOf(true, true, false, false), pages.map { it.hasMore })
      assertEquals(listOf("id4", "id5", "id2", "id3", "id0", "id1", "id6", "id7"), pages.flatMap { it.hits.map { hit -> hit.id } })
      val fullLastPage = index.search(query.copy(offset = 5), includeTotal = false)
      assertEquals(8, fullLastPage.total)
      assertFalse(fullLastPage.hasMore)
    }
  }

  @Test fun topKConservaPunteggiOrdineETotaleAncheConRipiego() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0 until 40).map {
        doc("id$it", if (it % 2 == 0) "fattura fornitore" else "fattura",
          timestamp = (it % 5).toLong(), boost = 1f + it % 3)
      })
      for ((words, total) in listOf("fattura fornitore " to 20, "fattura zenzero " to 40)) {
        val query = filtered().copy(text = words, typos = false)
        val whole = index.search(query)
        assertEquals(total, whole.total)
        val pages = (0 until total step 3).map { index.search(query.copy(limit = 3, offset = it)) }
        assertTrue(pages.all { it.total == total })
        assertEquals(whole.hits, pages.flatMap { it.hits })
        val pastEnd = index.search(query.copy(limit = FluidSearchQuery.MaxLimit, offset = Int.MAX_VALUE))
        assertEquals(total, pastEnd.total)
        assertTrue(pastEnd.hits.isEmpty())
        assertFalse(pastEnd.hasMore)
      }
    }
  }

  @Test fun laFusioneUsaIlRangoLessicaleAncheOltreLaPagina() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0 until 24).map {
        val title = when (it) {
          in 0..5 -> "fattura fornitore"
          6 -> "fattura"
          else -> "contratto"
        }
        doc("id$it", title)
      })
      for (pending in index.pendingMeaning(24)) {
        val vector = when (pending.id) {
          "id5" -> floatArrayOf(1f, 0f)
          "id6" -> floatArrayOf(0.98f, 0.2f)
          else -> floatArrayOf(0f, 1f)
        }
        assertTrue(index.putMeaning(pending, listOf(vector)))
      }
      val query = filtered().copy(text = "fattura fornitore ", meaning = floatArrayOf(1f, 0f))
      val first = index.search(query.copy(limit = 1))
      val winner = first.hits.single()
      assertEquals("id5", winner.id)
      assertTrue(winner.byWords && winner.byMeaning)
      assertEquals(1f / 16f + 0.8f / 11f, winner.score, 0.000001f)
      assertEquals(7, first.total)
      val whole = index.search(query)
      val pages = (0 until first.total).map { index.search(query.copy(limit = 1, offset = it)) }
      assertTrue(pages.all { it.total == whole.total })
      assertEquals(whole.hits, pages.flatMap { it.hits })
      assertTrue(whole.hits.single { it.id == "id6" }.byMeaning)
      assertFalse(whole.hits.single { it.id == "id6" }.byWords)
    }
  }

  @Test fun getLeggePiuChunkSaltandoDuplicatiEAssenti() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0..510).map { doc("id$it", "fattura $it") } + doc("vuoto", ""))
      val ids = (0..510).map { "id$it" } + listOf("assente", "id0", "vuoto")
      val found = index.get(ids)
      assertEquals(512, found.size)
      assertEquals(emptyMap<String, String>(), found["vuoto"])
      assertEquals(mapOf("title" to "fattura 510"), found["id510"])
      assertFalse("assente" in found)
      assertTrue(index.get(emptyList()).isEmpty())
    }
  }

  @Test fun deleteMatchingAggiornaIndiceFiltriEVettori() = runBlocking {
    FluidSearchIndex.inMemory(schema).use { index ->
      index.put((0..510).map { doc("da-togliere$it", "origano", labels = setOf("lavoro", "fatture")) } + listOf(
        doc("tipo-diverso", "basilico", kind = "nota"),
        doc("metadato-diverso", "salvia", labels = setOf("casa")),
      ))
      val pending = index.pendingMeaning(1).single()
      assertTrue(index.putMeaning(pending, listOf(floatArrayOf(1f, 0f))))
      assertEquals("origano", index.search("origno ").corrected)
      assertEquals(511, index.deleteMatching(kinds = setOf("pdf"), attributes = mapOf("etichetta" to setOf("lavoro", "fatture"))))
      assertEquals(0, index.stats().vectors)
      assertNull(index.search("origno ").corrected)
      assertTrue(index.completions("ori").isEmpty())
      assertEquals(setOf("tipo-diverso", "metadato-diverso"), index.search(FluidSearchQuery("", kinds = setOf("pdf", "nota"))).hits.map { it.id }.toSet())
      assertEquals(0, index.deleteMatching(kinds = setOf("pdf"), attributes = mapOf("etichetta" to setOf("lavoro"))))
    }
  }

  private fun doc(
    id: String,
    title: String = "fattura",
    kind: String = "pdf",
    labels: Set<String> = setOf("lavoro"),
    timestamp: Long? = null,
    boost: Float = 1f,
  ) = FluidSearchDocument(id, mapOf("title" to title), kind = kind, timestamp = timestamp, boost = boost,
    attributes = mapOf("etichetta" to labels))

  private fun filtered() = FluidSearchQuery("", kinds = setOf("pdf"), attributes = mapOf("etichetta" to setOf("lavoro")))

  private suspend fun withDatabase(block: (SQLiteDatabase) -> Unit) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val index = FluidSearchIndex.open(context, schema)
    try {
      SQLiteDatabase.openDatabase(FluidSearchIndex.fileOf(context, schema.name).path, null, SQLiteDatabase.OPEN_READONLY).use(block)
    } finally {
      index.destroy()
    }
  }

  private fun explain(db: SQLiteDatabase, sql: String, args: List<String>): List<String> =
    db.rawQuery("EXPLAIN QUERY PLAN $sql", args.toTypedArray()).use { c ->
      buildList { while (c.moveToNext()) add(c.getString(3)) }
    }
}
