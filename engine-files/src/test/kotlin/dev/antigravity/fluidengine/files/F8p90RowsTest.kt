package dev.antigravity.fluidengine.files

import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.random.Random

/**
 * F8.90 (E-62 di Pampa Archive) · Le righe di una cartella enorme: si allungano **senza ricopiare** quelle arrivate, una
 * voce arrivata si **cambia** al suo posto, e ciò che si vede resta quello di prima (ordine, ricerca, doppie).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p90RowsTest {
  /** Una sorgente che rende le pagine date; il segno è il numero della pagina. */
  private class Pages(
    val pages: MutableList<FluidFilePage> = mutableListOf(),
    override val sorts: Boolean = true,
    override val searches: Boolean = false,
  ) : FluidFileSource {
    override val id = "nas"
    override val title = "NAS"
    var queries = 0

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      queries++
      delay(10)
      val index = query.cursor?.toInt() ?: 0
      val page = pages[index]
      return page.copy(next = if (index + 1 < pages.size) (index + 1).toString() else null)
    }

    fun add(items: List<FluidFileItem>, restarted: Boolean = false) {
      pages.add(FluidFilePage(items, restarted = restarted))
    }
  }

  private fun TestScope.folder(source: FluidFileSource, sort: FluidFileSort = FluidFileSort()) =
    FluidFileFolderState(source, null, "Prova", this, sort, Locale.ITALIAN)

  private fun file(i: Int, name: String = "File %05d.txt".format(i), size: Long = i.toLong(), uri: String = "content://v1/$i") =
    FluidFileItem("f$i", name, sizeBytes = size, modifiedAtMillis = 1_000L * i, uri = Uri.parse(uri))

  private fun numbered(count: Int, pageSize: Int = 200) = Pages().apply {
    (0 until count).chunked(pageSize).forEach { rows -> add(rows.map { file(it) }) }
  }

  private fun TestScope.loadAll(folder: FluidFileFolderState) {
    folder.start()
    advanceUntilIdle()
    while (!folder.complete) {
      folder.loadMore()
      advanceUntilIdle()
    }
  }

  private fun TestScope.load(folder: FluidFileFolderState, pages: Int) {
    repeat(pages) {
      folder.loadMore()
      advanceUntilIdle()
    }
  }

  private fun List<FluidFileItem>.chunked() = this as FluidChunkedList<FluidFileItem>

  // --- Crescere senza ricopiare ---

  @Test
  fun `a new page reuses every full chunk of the rows already loaded`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(20_000))
    load(folder, 50)
    repeat(40) {
      val before = folder.items.chunked()
      val beforeFiles = folder.files.chunked()
      val copy = before.toList()
      load(folder, 1)
      val after = folder.items.chunked()
      assertEquals(before.size + 200, after.size)
      // Si rifà al più l'ultimo pezzo, quello da riempire: tutti gli altri sono gli stessi oggetti di prima.
      assertTrue("ricopiati ${before.chunkCount - after.sharedChunks(before)} pezzi su ${before.chunkCount}",
        after.sharedChunks(before) >= before.chunkCount - 1)
      assertTrue(folder.files.chunked().sharedChunks(beforeFiles) >= beforeFiles.chunkCount - 1)
      // La lista di prima resta intera e uguale.
      assertEquals(copy, before)
    }
  }

  @Test
  fun `with the order made here a page touches only the chunks where it enters`() = runTest(StandardTestDispatcher()) {
    val source = Pages(sorts = false)
    // 100 pagine di nomi pari, poi una pagina di nomi che entrano tutti nello stesso punto.
    (0 until 20_000).chunked(200).forEach { rows -> source.add(rows.map { file(it, "Nota %06d".format(it * 2)) }) }
    source.add((0 until 20).map { file(100_000 + it, "Nota %06d".format(10_001 + it * 2)) })
    val folder = folder(source)
    load(folder, 100)
    val before = folder.items.chunked()
    val copy = before.toList()
    load(folder, 1)
    val after = folder.items.chunked()
    assertEquals(20_020, after.size)
    assertTrue("ricopiati ${before.chunkCount - after.sharedChunks(before)} pezzi su ${before.chunkCount}",
      after.sharedChunks(before) >= before.chunkCount - 2)
    assertEquals(copy, before)
    assertEquals(after.toList().sortedWith(FluidFileSort().comparator(Locale.ITALIAN)), after.toList())
  }

  @Test
  fun `a snapshot taken before a page still reads the rows of before`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(600))
    load(folder, 1)
    val snapshot = Snapshot.takeSnapshot()
    try {
      load(folder, 1)
      snapshot.enter {
        assertEquals(200, folder.items.size)
        assertEquals(200, folder.files.size)
        assertEquals(200, folder.loadedCount)
        assertEquals(200, folder.items.size)
      }
      assertEquals(400, folder.items.size)
    } finally {
      snapshot.dispose()
    }
  }

  @Test
  fun `a page of rows already seen does not hand out a new list`() = runTest(StandardTestDispatcher()) {
    val source = Pages()
    val first = (0 until 200).map { file(it) }
    source.add(first)
    source.add(first.map { it.copy(name = "Altro") })
    source.add(listOf(file(200)))
    val folder = folder(source)
    load(folder, 1)
    val items = folder.items
    val files = folder.files
    load(folder, 1)
    assertSame(items, folder.items)
    assertSame(files, folder.files)
    assertEquals(2, folder.pagesRead)
    load(folder, 1)
    assertNotSame(items, folder.items)
    assertEquals(201, folder.items.size)
  }

  // --- Cambiare una voce ---

  @Test
  fun `an updated row keeps its place and its selection without reading the folder again`() =
    runTest(StandardTestDispatcher()) {
      val source = numbered(1_000)
      val folder = folder(source)
      load(folder, 3)
      val selection = FluidSelectionState<String>()
      selection.select("f10")
      selection.select("f350")
      val ids = folder.items.map { it.id }
      val before = folder.items.chunked()
      val queries = source.queries
      val pages = folder.pagesRead

      val fresh = folder.loadedItem("f350")!!.copy(uri = Uri.parse("content://v2/350"))
      assertTrue(folder.updateItem(fresh))
      advanceUntilIdle()

      assertEquals(ids, folder.items.map { it.id })
      assertSame(fresh, folder.items[350])
      assertSame(fresh, folder.files[350])
      assertSame(fresh, folder.loadedItem("f350"))
      assertEquals(Uri.parse("content://v2/350"), folder.files[350].viewerFile()!!.uri)
      assertEquals(600, folder.loadedCount)
      assertEquals(queries, source.queries)
      assertEquals(pages, folder.pagesRead)
      assertTrue(selection.isSelected("f10") && selection.isSelected("f350"))
      assertEquals(listOf("f10", "f350"), folder.items.filter { selection.isSelected(it.id) }.map { it.id })
      // Si è rifatto solo il pezzo di quella riga.
      assertEquals(before.chunkCount - 1, folder.items.chunked().sharedChunks(before))
      // La lista di prima ha ancora la voce di prima.
      assertEquals(Uri.parse("content://v1/350"), before[350].uri)
    }

  @Test
  fun `many rows change in one step and unknown ids are skipped`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(2_000))
    loadAll(folder)
    val fresh = (0 until 2_000 step 7).map { file(it, uri = "content://v2/$it") }
    assertEquals(fresh.size, folder.updateItems(fresh + file(5_000) + fresh.first()))
    assertEquals(2_000, folder.items.size)
    assertTrue(folder.items.indices.all { folder.items[it].uri.toString() == "content://v${if (it % 7 == 0) 2 else 1}/$it" })
    assertEquals(folder.items, folder.files)
    // Di due con lo stesso id vale l'ultima.
    assertEquals(1, folder.updateItems(listOf(file(1, "Uno.txt"), file(1, "Due.txt"))))
    assertEquals("Due.txt", folder.items[1].name)
  }

  @Test
  fun `an unknown id or the same data change nothing`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(400))
    load(folder, 1)
    val items = folder.items
    val files = folder.files
    assertFalse(folder.updateItem(file(300)))
    assertNull(folder.loadedItem("f300"))
    assertTrue(folder.updateItem(file(5)))
    assertSame(items, folder.items)
    assertSame(files, folder.files)
    assertEquals(200, folder.loadedCount)
  }

  @Test
  fun `a later page that repeats an updated id does not bring the old data back, a refresh does`() =
    runTest(StandardTestDispatcher()) {
      val source = Pages()
      source.add(listOf(file(0), file(1)))
      source.add(listOf(file(1), file(2)))
      source.add(listOf(file(0), file(1)), restarted = true)
      val folder = folder(source)
      load(folder, 1)
      folder.updateItem(file(1, uri = "content://v2/1"))
      loadAll(folder)
      assertEquals(listOf("content://v1/0", "content://v2/1", "content://v1/2"), folder.items.map { it.uri.toString() })
      folder.refresh()
      assertNull(folder.loadedItem("f1"))
      assertFalse(folder.updateItem(file(1, uri = "content://v3/1")))
      advanceUntilIdle()
      assertEquals("content://v1/1", folder.loadedItem("f1")!!.uri.toString())
    }

  @Test
  fun `a row updated while the next page is on its way stays updated`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(400))
    load(folder, 1)
    folder.loadMore()
    assertTrue(folder.loading)
    assertTrue(folder.updateItem(file(3, uri = "content://v2/3")))
    advanceUntilIdle()
    assertEquals(400, folder.items.size)
    assertEquals("content://v2/3", folder.items[3].uri.toString())
    assertEquals("f3", folder.items[3].id)
  }

  @Test
  fun `with the order made here only a change that the order sees moves the row`() = runTest(StandardTestDispatcher()) {
    val source = Pages(sorts = false)
    source.add(listOf(file(0, "Delta"), file(1, "Bravo"), file(2, "Echo"), file(3, "Alfa"), file(4, "Charlie")))
    val folder = folder(source)
    loadAll(folder)
    assertEquals(listOf("Alfa", "Bravo", "Charlie", "Delta", "Echo"), folder.items.map { it.name })
    folder.updateItem(folder.loadedItem("f4")!!.copy(uri = Uri.parse("content://v2/4")))
    assertEquals(listOf("f3", "f1", "f4", "f0", "f2"), folder.items.map { it.id })
    folder.updateItem(folder.loadedItem("f4")!!.copy(name = "Zulu"))
    assertEquals(listOf("f3", "f1", "f0", "f2", "f4"), folder.items.map { it.id })
    assertEquals(folder.items, folder.files)
  }

  @Test
  fun `a row that stops answering the search leaves the results and comes back`() = runTest(StandardTestDispatcher()) {
    val source = Pages()
    source.add(listOf(file(0, "Foto mare"), file(1, "Nota"), file(2, "Foto monte")))
    val folder = folder(source)
    loadAll(folder)
    folder.search("foto")
    folder.updateItem(folder.loadedItem("f0")!!.copy(name = "Mare"))
    assertEquals(listOf("f2"), folder.items.map { it.id })
    assertEquals(listOf("f2"), folder.files.map { it.id })
    assertEquals("Mare", folder.loadedItem("f0")!!.name)
    folder.updateItem(folder.loadedItem("f1")!!.copy(name = "Foto nota"))
    assertEquals(listOf("f1", "f2"), folder.items.map { it.id })
    folder.search("")
    assertEquals(listOf("Mare", "Foto nota", "Foto monte"), folder.items.map { it.name })
  }

  @Test
  fun `a row that loses its address leaves the viewer pages and stays in the folder`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(5))
    loadAll(folder)
    folder.updateItem(folder.loadedItem("f2")!!.copy(uri = null))
    assertEquals(5, folder.items.size)
    assertEquals(listOf("f0", "f1", "f3", "f4"), folder.files.map { it.id })
    folder.updateItem(file(2, uri = "content://v2/2"))
    assertEquals(listOf("f0", "f1", "f2", "f3", "f4"), folder.files.map { it.id })
  }

  @Test
  fun `changing rows of a folder of two hundred thousand costs little`() = runTest(StandardTestDispatcher()) {
    val folder = folder(numbered(200_000, pageSize = 2_000))
    loadAll(folder)
    assertEquals(200_000, folder.items.size)
    fun millis(block: () -> Unit): Double {
      val start = System.nanoTime()
      block()
      folder.items.size
      folder.files.size
      return (System.nanoTime() - start) / 1e6
    }
    // Una voce alla volta: la mediana di 101 cambi sparsi.
    val one = List(101) { turn ->
      val i = (turn * 1_979) % 200_000
      val fresh = file(i, uri = "content://v2/$i")
      millis { assertTrue(folder.updateItem(fresh)) }
    }.sorted()[50]
    // Mille insieme, sparse in tutta la cartella.
    val many = List(11) { turn ->
      val fresh = List(1_000) { file(it * 200 + turn, uri = "content://v3/$it") }
      millis { assertEquals(1_000, folder.updateItems(fresh)) }
    }.sorted()[5]
    java.io.File("build").mkdirs()
    java.io.File("build/f8-90-aggiornare.txt").writeText(
      "una voce %.3f ms; mille voci insieme %.3f ms".format(Locale.ROOT, one, many))
    assertTrue("una voce: $one ms", one < 5.0)
    assertTrue("mille voci: $many ms", many < 100.0)
    assertEquals("content://v3/0", folder.items[0].uri.toString())
  }

  // --- Come prima ---

  /**
   * La prova di confronto: pagine con voci doppie e molte pari, cambi d'ordine, di ricerca e di voci a caso. A ogni passo
   * ciò che si vede deve essere quello che dava il codice di prima: tutto ciò che è arrivato, ordinato in modo stabile e
   * poi filtrato.
   */
  @Test
  fun `random pages and changes always show what sorting and filtering everything would show`() =
    runTest(StandardTestDispatcher()) {
      for (seed in 0 until 12) {
        val random = Random(seed)
        val sorts = seed % 3 == 0
        val source = Pages(sorts = sorts)
        var made = 0
        fun item(i: Int): FluidFileItem {
          val name = listOf("Foto", "Nota", "Città", "citta", "Zeta")[random.nextInt(5)] + " " + random.nextInt(40) +
            listOf(".txt", ".jpg", "", ".pdf")[random.nextInt(4)]
          return FluidFileItem("f$i", name, isFolder = random.nextInt(8) == 0,
            sizeBytes = random.nextInt(6).toLong(), modifiedAtMillis = random.nextInt(6).toLong(),
            uri = if (random.nextInt(9) == 0) null else Uri.parse("content://a/$i/${random.nextInt(1000)}"))
        }
        repeat(30) {
          val size = if (random.nextInt(5) == 0) random.nextInt(900) else random.nextInt(150)
          source.add(List(size) { if (made > 0 && random.nextInt(10) == 0) item(random.nextInt(made)) else item(made++) })
        }
        // Il codice di prima, scritto in chiaro: le righe nell'ordine d'arrivo, ordinate in modo stabile e filtrate.
        val arrived = ArrayList<FluidFileItem>()
        val places = HashMap<String, Int>()
        var consumed = 0
        val folder = folder(source)

        fun check(step: String) {
          // Le pagine arrivate dall'ultima lettura da capo: una per richiesta, perché qui non ne resta nessuna a metà.
          while (consumed < source.queries) {
            for (entry in source.pages[consumed].items) {
              if (entry.id !in places) {
                places[entry.id] = arrived.size
                arrived.add(entry)
              }
            }
            consumed++
          }
          val ordered = if (folder.sort.key in source.sortKeys) arrived
            else arrived.sortedWith(folder.sort.comparator(Locale.ITALIAN))
          val words = fluidFileSearchWords(folder.query, Locale.ITALIAN)
          val shown = if (words.isEmpty()) ordered else ordered.filter { fluidFileMatches(it, words, Locale.ITALIAN) }
          val where = "seme $seed, $step, ordine ${folder.sort}, ricerca «${folder.query}»"
          assertEquals(where, shown.toList(), folder.items.toList())
          assertEquals(where, shown.filter { !it.isFolder && it.uri != null }, folder.files.toList())
          assertEquals(where, arrived.size, folder.loadedCount)
          // La lettura per posto e quella di fila dicono la stessa cosa.
          assertEquals(where, folder.items.toList(), List(folder.items.size) { folder.items[it] })
        }
        folder.start()
        advanceUntilIdle()
        check("apertura")
        repeat(60) { turn ->
          when (random.nextInt(12)) {
            0 -> {
              val keys = FluidFileSortKey.all
              val sort = FluidFileSort(keys[random.nextInt(keys.size)], random.nextBoolean())
              // Una sorgente che ordina si rilegge da capo.
              if (sorts && sort != folder.sort) {
                arrived.clear()
                places.clear()
                consumed = 0
                source.queries = 0
              }
              folder.sortBy(sort)
            }
            1 -> folder.search(listOf("", "foto", "citta", "nota 1", "niente")[random.nextInt(5)])
            2, 3, 4 -> if (arrived.isNotEmpty()) {
              val fresh = List(1 + random.nextInt(if (turn % 2 == 0) 3 else 300)) {
                val old = arrived[random.nextInt(arrived.size)]
                val other = item(old.id.drop(1).toInt())
                // A volte cambia solo l'indirizzo: la voce non si deve muovere.
                if (random.nextBoolean()) old.copy(uri = other.uri) else other
              }
              folder.updateItems(fresh)
              for (entry in fresh) arrived[places.getValue(entry.id)] = entry
            }
            else -> folder.loadMore()
          }
          advanceUntilIdle()
          check("passo $turn")
        }
      }
    }
}
