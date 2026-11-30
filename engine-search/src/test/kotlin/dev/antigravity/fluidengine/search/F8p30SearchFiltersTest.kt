package dev.antigravity.fluidengine.search

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.30 · E-09 di Pampa Archive: i filtri della ricerca valgono **prima** del limite, con le pagine e i conti giusti.
 *
 * L'archivio di prova ha 700 fatture che dicono tutte «fattura». Le 100 di lavoro (sul NAS di casa, grandi, recenti)
 * pesano meno ([FluidSearchDocument.boost] 0,5) e finiscono in fondo, oltre i primi 500. Sulla base (`192ed2c`) l'app
 * poteva filtrarle solo sui risultati arrivati, i primi 500: zero, mentre ce ne sono 100 (la prova rossa sulla base sta
 * nel rapporto di F8.30, perché qui i filtri non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p30SearchFiltersTest {
  private lateinit var index: FluidSearchIndex

  private val schema = FluidSearchSchema.titleAndBody("archivio-prova")
  private val day = 86_400_000L
  private val start = 1_764_000_000_000L
  /** Le 100 di lavoro: gli ultimi 100 giorni. */
  private val recent = (start + 600 * day)..(start + 699 * day)

  private fun work(i: Int) = i >= 600

  private fun invoice(i: Int) = FluidSearchDocument(
    id = "f$i",
    fields = mapOf("title" to "Fattura $i", "body" to "fattura del fornitore numero $i"),
    kind = if (i % 2 == 0) "pdf" else "immagine",
    timestamp = start + i * day,
    boost = if (work(i)) 0.5f else 1f,
    size = if (work(i)) 5_000_000L + i else 1_000L + i,
    attributes = mapOf(
      "etichetta" to if (work(i)) setOf("lavoro", "fatture") else setOf("casa"),
      "sorgente" to setOf(if (work(i)) "nas-casa" else "telefono"),
    ),
  )

  @Before
  fun setUp() = runBlocking {
    index = FluidSearchIndex.inMemory(schema)
    index.put((0 until 700).map(::invoice))
  }

  @After
  fun tearDown() = index.close()

  private fun search(query: FluidSearchQuery) = runBlocking { index.search(query) }

  @Test fun `la base - le cento di lavoro stanno oltre i primi 500`() {
    val first = search(FluidSearchQuery("fattura", limit = FluidSearchQuery.MaxLimit))
    assertEquals(700, first.total)
    assertEquals(500, first.hits.size)
    assertEquals("filtrare dopo il limite da' zero: era il difetto", 0, first.hits.count { it.timestamp!! in recent })
  }

  @Test fun `una data trova tutte le fatture che ci sono anche oltre i primi 500`() {
    val r = search(FluidSearchQuery("fattura", limit = FluidSearchQuery.MaxLimit, time = recent))
    assertEquals("il totale conta i risultati filtrati", 100, r.total)
    assertEquals(100, r.hits.size)
    assertTrue(r.hits.all { it.timestamp!! in recent })
    assertFalse(r.hasMore)
  }

  @Test fun `la dimensione e i metadati esatti valgono prima del limite`() {
    val big = search(FluidSearchQuery("fattura", limit = 50, size = 5_000_000L..Long.MAX_VALUE))
    assertEquals(100, big.total)
    assertEquals(50, big.hits.size)
    assertTrue(big.hits.all { it.size!! >= 5_000_000L })
    val label = search(FluidSearchQuery("fattura", limit = 50, attributes = mapOf("etichetta" to setOf("lavoro"))))
    assertEquals(100, label.total)
    assertTrue(label.hits.all { "lavoro" in it.attributes["etichetta"].orEmpty() })
    // Due nomi valgono insieme; dentro un nome basta uno dei valori.
    val both = search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to setOf("lavoro"), "sorgente" to setOf("nas-casa"))))
    assertEquals(100, both.total)
    assertEquals(0, search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to setOf("lavoro"), "sorgente" to setOf("telefono")))).total)
    assertEquals(700, search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to setOf("lavoro", "casa")))).total)
    // Un nome con l'insieme vuoto non filtra.
    assertEquals(700, search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to emptySet()))).total)
    // Con i tipi: le 50 pari fra quelle di lavoro.
    val pdf = search(FluidSearchQuery("fattura", kinds = setOf("pdf"), time = recent, attributes = mapOf("sorgente" to setOf("nas-casa"))))
    assertEquals(50, pdf.total)
    assertTrue(pdf.hits.all { it.kind == "pdf" })
  }

  @Test fun `le pagine non si sovrappongono e il totale e' lo stesso`() {
    val pages = listOf(0, 300, 600).map { search(FluidSearchQuery("fattura", limit = 300, offset = it)) }
    assertEquals(listOf(300, 300, 100), pages.map { it.hits.size })
    assertEquals(listOf(700, 700, 700), pages.map { it.total })
    assertEquals(listOf(true, true, false), pages.map { it.hasMore })
    assertEquals(listOf(0, 300, 600), pages.map { it.offset })
    val ids = pages.flatMap { page -> page.hits.map { it.id } }
    assertEquals("nessuno ripetuto, nessuno perso", 700, ids.toSet().size)
    // L'ordine delle pagine e' quello di una domanda sola.
    val whole = search(FluidSearchQuery("fattura", limit = FluidSearchQuery.MaxLimit)).hits.map { it.id }
    assertEquals(whole, ids.take(500))
    // Le pagine con un filtro: 600 di casa in pagine da 250.
    val home = listOf(0, 250, 500).map {
      search(FluidSearchQuery("fattura", limit = 250, offset = it, attributes = mapOf("etichetta" to setOf("casa"))))
    }
    assertEquals(listOf(250, 250, 100), home.map { it.hits.size })
    assertEquals(600, home.flatMap { p -> p.hits.map { it.id } }.toSet().size)
    // Oltre la fine: nessun risultato, il totale resta.
    val after = search(FluidSearchQuery("fattura", limit = 10, offset = 700))
    assertTrue(after.hits.isEmpty())
    assertEquals(700, after.total)
  }

  @Test fun `senza data o senza dimensione un documento non passa quei filtri`() = runBlocking {
    index.put(FluidSearchDocument("senza", mapOf("title" to "Fattura senza data", "body" to "fattura")))
    assertEquals(701, index.search(FluidSearchQuery("fattura")).total)
    assertEquals(700, index.search(FluidSearchQuery("fattura", time = Long.MIN_VALUE..Long.MAX_VALUE)).total)
    assertEquals(700, index.search(FluidSearchQuery("fattura", size = 0L..Long.MAX_VALUE)).total)
    // Un intervallo vuoto non trova niente.
    assertEquals(0, index.search(FluidSearchQuery("fattura", time = LongRange.EMPTY)).total)
  }

  @Test fun `i metadati tornano nei risultati e cambiano col documento`() = runBlocking {
    val hit = index.search(FluidSearchQuery("fattura 650")).hits.first { it.id == "f650" }
    assertEquals(5_000_650L, hit.size)
    assertEquals(mapOf("etichetta" to setOf("fatture", "lavoro"), "sorgente" to setOf("nas-casa")), hit.attributes)
    // Lo stesso id sostituisce anche i metadati.
    index.put(invoice(650).copy(attributes = mapOf("etichetta" to setOf("archiviata"))))
    val label = mapOf("etichetta" to setOf("lavoro"))
    assertEquals(99, index.search(FluidSearchQuery("fattura", attributes = label)).total)
    assertEquals(listOf("f650"), index.search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to setOf("archiviata")))).hits.map { it.id })
    // Tolto il documento, i suoi metadati non filtrano piu' niente.
    index.delete(listOf("f650"))
    assertEquals(0, index.search(FluidSearchQuery("fattura", attributes = mapOf("etichetta" to setOf("archiviata")))).total)
    index.deleteAll()
    assertEquals(0, index.search(FluidSearchQuery("fattura", attributes = label)).total)
  }

  @Test fun `il significato rispetta i filtri prima del suo limite`() = runBlocking {
    val small = FluidSearchIndex.inMemory(FluidSearchSchema.titleAndBody("significato-prova"))
    try {
      val docs = (0 until 30).map { i ->
        FluidSearchDocument("s$i", mapOf("title" to "Documento $i", "body" to "testo $i"),
          attributes = mapOf("sorgente" to setOf(if (i == 1) "nas-casa" else "telefono")))
      }
      small.put(docs)
      // Il documento 0 e' il piu' vicino alla domanda, l'1 subito dopo; gli altri sono lontani.
      val vectors = mapOf(0 to floatArrayOf(1f, 0f, 0f, 0f), 1 to floatArrayOf(0.95f, 0.31f, 0f, 0f))
      for (pending in small.pendingMeaning(100)) {
        val i = pending.id.removePrefix("s").toInt()
        val v = vectors[i] ?: if (i % 2 == 0) floatArrayOf(0f, 0f, 1f, 0f) else floatArrayOf(0f, 0f, 0f, 1f)
        assertTrue(small.putMeaning(pending, listOf(v)))
      }
      val question = floatArrayOf(1f, 0f, 0f, 0f)
      val all = small.search(FluidSearchQuery("qwertyuiop", typos = false, meaning = question))
      assertEquals(listOf("s0", "s1"), all.hits.map { it.id })
      val nas = small.search(FluidSearchQuery("qwertyuiop", typos = false, meaning = question, attributes = mapOf("sorgente" to setOf("nas-casa"))))
      assertEquals(listOf("s1"), nas.hits.map { it.id })
      assertEquals(1, nas.total)
    } finally {
      small.close()
    }
  }

  @Test fun `un indice di prima si apre senza rifarsi e prende i filtri`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "archivio-di-prima"
    val file = FluidSearchIndex.fileOf(context, name)
    file.parentFile!!.mkdirs()
    file.delete()
    // Le tabelle di `192ed2c` (senza `size` e senza `attrs`), con l'impronta dello schema gia' scritta.
    val legacy = FluidSearchSchema.titleAndBody(name)
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value BLOB)")
      db.execSQL(
        "CREATE TABLE docs(rid INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, ts INTEGER, " +
          "boost REAL NOT NULL, link TEXT, stored BLOB, forms TEXT, lens TEXT, semkey TEXT, veckey TEXT)",
      )
      db.execSQL("CREATE INDEX docs_kind ON docs(kind)")
      db.execSQL("CREATE VIRTUAL TABLE fts USING fts4(f0, f1, prefix=\"2,3,4\")")
      db.execSQL("CREATE TABLE forms(form TEXT PRIMARY KEY, stem TEXT NOT NULL, display TEXT NOT NULL, n INTEGER NOT NULL)")
      db.execSQL("CREATE TABLE vectors(rid INTEGER NOT NULL, chunk INTEGER NOT NULL, dims INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(rid, chunk))")
      db.execSQL("INSERT INTO meta(key, value) VALUES('schema', ?)", arrayOf<Any>("fluid-search-1|${legacy.fingerprint}".toByteArray(Charsets.UTF_8)))
    }
    val opened = FluidSearchIndex.open(context, legacy)
    try {
      assertFalse("l'indice di prima non si butta", opened.rebuilt)
      opened.put(listOf(invoice(1).copy(fields = mapOf("title" to "Fattura uno", "body" to "fattura")), invoice(650)))
      val r = opened.search(FluidSearchQuery("fattura", attributes = mapOf("sorgente" to setOf("nas-casa")), size = 1L..Long.MAX_VALUE))
      assertEquals(listOf("f650"), r.hits.map { it.id })
      assertEquals(setOf("telefono"), opened.search(FluidSearchQuery("fattura")).hits.first { it.id == "f1" }.attributes["sorgente"])
    } finally {
      opened.destroy()
    }
  }
}
