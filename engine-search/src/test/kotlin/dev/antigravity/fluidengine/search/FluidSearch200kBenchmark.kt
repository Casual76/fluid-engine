package dev.antigravity.fluidengine.search

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** :engine-search:testDebugUnitTest --tests '*FluidSearch200kBenchmark' -Dfluid.search.benchmark=true */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class FluidSearch200kBenchmark {
  @Test fun sqliteSuDisco() = runBlocking {
    assumeTrue(java.lang.Boolean.getBoolean("fluid.search.benchmark"))
    val context = ApplicationProvider.getApplicationContext<Context>()
    val schema = FluidSearchSchema.titleAndBody("search-benchmark-200k")
    val file = FluidSearchIndex.fileOf(context, schema.name)
    FluidSearchIndex.open(context, schema).close()
    seed(file.path)
    val index = FluidSearchIndex.open(context, schema)
    try {
      assertEquals(200_000, index.count())
      assertEquals(200_002, index.stats().words)
      assertTrue(file.length() > 0)

      val words = FluidSearchQuery("faldoner36 ", kinds = setOf("pdf"), limit = 20)
      val browse = FluidSearchQuery("", kinds = setOf("pdf"), limit = 20, offset = 1_000,
        attributes = mapOf("cartella" to setOf("/archivio")))
      measure("lexical + kinds") {
        val result = index.search(words)
        assertEquals(40, result.total)
        assertEquals(20, result.hits.size)
      }
      measure("write + search") {
        index.put(FluidSearchDocument("incrementale", mapOf("title" to "inventarior36"), kind = "pdf"))
        assertEquals("incrementale", index.search(words.copy(text = "inventarior3")).hits.single().id)
      }
      measure("browse + attrs + COUNT") {
        val result = index.search(browse)
        assertEquals(20_000, result.total)
        assertEquals(20, result.hits.size)
      }
      measure("browse + attrs") {
        val result = index.search(browse, includeTotal = false)
        assertEquals(1_021, result.total)
        assertTrue(result.hasMore)
      }
    } finally {
      index.destroy()
    }
  }

  private suspend fun measure(label: String, block: suspend () -> Unit) {
    repeat(5) { block() }
    val millis = List(25) {
      val start = System.nanoTime()
      block()
      (System.nanoTime() - start) / 1_000_000.0
    }.sorted()
    val p50 = millis[ceil(millis.size * 0.50).toInt() - 1]
    val p95 = millis[ceil(millis.size * 0.95).toInt() - 1]
    println("SQLite 200k | $label | p50=%.3f ms | p95=%.3f ms".format(p50, p95))
    assertTrue("$label p95 = $p95 ms", p95 <= 100.0)
  }

  // Materializza le tabelle dell'indice in una transazione. La misura delle scritture usa l'API pubblica.
  private fun seed(path: String) {
    SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.beginTransaction()
      try {
        db.execSQL(
          """
          WITH RECURSIVE seq(n) AS (VALUES(0) UNION ALL SELECT n+1 FROM seq WHERE n+1 < 200000)
          INSERT INTO docs(rid, id, kind, ts, boost, stored, forms, lens)
          SELECT n+1, 'file-' || n, CASE WHEN n%2=0 THEN 'pdf' ELSE 'foto' END, n, 1, ?,
            'scheda archivio' || n || CASE WHEN n%2501=0 THEN ' faldoner36' ELSE '' END, CASE WHEN n%2501=0 THEN '3,0' ELSE '2,0' END
          FROM seq
          """.trimIndent(),
          arrayOf<Any>(FluidSearchIndex.serialize(mapOf("title" to "Scheda archivio", "body" to "Documento di prova"))),
        )
        db.execSQL("INSERT INTO fts(docid, f0, f1) SELECT rid, replace(forms, 'scheda', 'sched'), '' FROM docs")
        db.execSQL("INSERT INTO forms(form, stem, display, n) SELECT 'archivio' || (rid-1), 'archivio' || (rid-1), 'archivio' || (rid-1), 1 FROM docs")
        db.execSQL("INSERT INTO forms VALUES ('scheda', 'sched', 'scheda', 200000), ('faldoner36', 'faldoner36', 'faldoner36', 80)")
        db.execSQL("INSERT INTO attrs SELECT rid, 'cartella', CASE WHEN (rid-1)%10=0 THEN '/archivio' ELSE '/altra' END FROM docs")
        db.execSQL("INSERT INTO meta(key, value) VALUES('colstats', ?)", arrayOf<Any>("400080,200000;0,0".toByteArray()))
        db.setTransactionSuccessful()
      } finally {
        db.endTransaction()
      }
    }
  }
}
