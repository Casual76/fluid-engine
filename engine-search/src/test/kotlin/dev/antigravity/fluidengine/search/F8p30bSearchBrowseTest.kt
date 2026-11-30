package dev.antigravity.fluidengine.search

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.30b · Una ricerca **con soli filtri, senza parole**, dà i documenti filtrati, dal più recente: «tutti i PDF»,
 * «i PDF di un periodo», «più grandi di 5 MB». Lo stesso archivio di prova di [F8p30SearchFiltersTest] (700 fatture, una
 * al giorno). Sulla base (F8.30, albero `72a839e`) una domanda vuota dava zero anche coi filtri: le prove che si aspettano
 * risultati sono rosse lì; quella senza filtri (zero, come prima) è verde anche lì.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p30bSearchBrowseTest {
  private lateinit var index: FluidSearchIndex

  private val day = 86_400_000L
  private val start = 1_764_000_000_000L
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
    index = FluidSearchIndex.inMemory(FluidSearchSchema.titleAndBody("archivio-prova"))
    // In ordine sparso: l'ordine dei risultati deve venire dalla data, non dall'ordine d'ingresso.
    index.put((0 until 700).map(::invoice).shuffled(java.util.Random(30)))
  }

  @After
  fun tearDown() = index.close()

  private fun search(query: FluidSearchQuery) = runBlocking { index.search(query) }

  @Test fun `tutti i PDF senza parole - dal piu' recente, col totale vero`() {
    val r = search(FluidSearchQuery("", kinds = setOf("pdf")))
    assertEquals("i PDF sono 350", 350, r.total)
    assertEquals(50, r.hits.size)
    assertEquals("dal piu' recente", (0 until 50).map { "f${698 - 2 * it}" }, r.hits.map { it.id })
    assertTrue(r.hasMore)
    val hit = r.hits.first()
    assertEquals("trovato dai soli filtri, non dalle parole", false, hit.byWords)
    assertEquals(false, hit.byMeaning)
    assertEquals("Fattura 698", hit.title!!.text)
    assertTrue("nessuna evidenza", hit.title!!.highlights.isEmpty())
    assertNotNull("il pezzo di testo c'e'", hit.snippet)
    assertEquals(setOf("nas-casa"), hit.attributes["sorgente"])
    assertEquals(5_000_698L, hit.size)
  }

  @Test fun `i PDF di un periodo e i file grandi`() {
    val period = search(FluidSearchQuery("", kinds = setOf("pdf"), time = recent))
    assertEquals(50, period.total)
    assertTrue(period.hits.all { it.kind == "pdf" && it.timestamp!! in recent })
    val big = search(FluidSearchQuery("  ", size = 5_000_000L..Long.MAX_VALUE, limit = 10))
    assertEquals("anche uno spazio vale come nessuna parola", 100, big.total)
    assertEquals((0 until 10).map { "f${699 - it}" }, big.hits.map { it.id })
    assertEquals(0, search(FluidSearchQuery("", size = 100_000_000L..Long.MAX_VALUE)).total)
  }

  @Test fun `le pagine senza parole non si sovrappongono`() {
    val label = mapOf("etichetta" to setOf("casa"))
    val pages = listOf(0, 250, 500).map { search(FluidSearchQuery("", limit = 250, offset = it, attributes = label)) }
    assertEquals(listOf(250, 250, 100), pages.map { it.hits.size })
    assertEquals(listOf(600, 600, 600), pages.map { it.total })
    assertEquals(listOf(true, true, false), pages.map { it.hasMore })
    val ids = pages.flatMap { p -> p.hits.map { it.id } }
    assertEquals("nessuno ripetuto, nessuno perso", 600, ids.toSet().size)
    assertEquals("dal piu' recente al piu' vecchio", (599 downTo 0).map { "f$it" }, ids)
  }

  @Test fun `senza data in fondo, a parita' l'ordine d'ingresso`() = runBlocking {
    index.put(FluidSearchDocument("senza-1", mapOf("title" to "Scansione"), kind = "pdf"))
    index.put(FluidSearchDocument("senza-2", mapOf("title" to "Scansione due"), kind = "pdf"))
    val last = index.search(FluidSearchQuery("", kinds = setOf("pdf"), limit = 10, offset = 345))
    assertEquals(352, last.total)
    assertEquals(listOf("f8", "f6", "f4", "f2", "f0", "senza-1", "senza-2"), last.hits.map { it.id })
    assertFalse(last.hasMore)
  }

  @Test fun `senza parole e senza filtri resta vuota`() {
    val r = search(FluidSearchQuery(""))
    assertEquals(0, r.total)
    assertTrue(r.hits.isEmpty())
    assertEquals("un nome di metadato vuoto non e' un filtro", 0,
      search(FluidSearchQuery("", attributes = mapOf("etichetta" to emptySet()))).total)
  }
}
