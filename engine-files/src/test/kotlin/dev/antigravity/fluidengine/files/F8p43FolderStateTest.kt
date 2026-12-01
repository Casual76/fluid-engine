package dev.antigravity.fluidengine.files

import android.net.Uri
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * F8.43 · Le richieste E-21, E-24, E-25 e E-26 di Pampa Archive sullo stato di una cartella: le pagine arrivate contano
 * anche quando non portano niente di nuovo, l'elenco incompleto si somma e si azzera, una sorgente sa dare solo alcuni
 * ordini, le informazioni di un file per il pannello «Informazioni» fuori dal visore.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p43FolderStateTest {
  private fun TestScope.folder(source: FluidFileSource) =
    FluidFileFolderState(source, null, "Prova", this, FluidFileSort(), Locale.ITALIAN)

  private fun item(i: Int) = FluidFileItem("f$i", "Nota %02d.txt".format(i), sizeBytes = 100L - i,
    modifiedAtMillis = 1000L * i, uri = Uri.parse("content://p/$i"))

  /** Un inventario riletto da capo: la seconda pagina ripete la prima, con un segno nuovo. */
  private class Reread : FluidFileSource {
    override val id = "inventario"
    override val title = "Inventario"
    val items = (0 until 15).map { FluidFileItem("f$it", "Nota $it.txt") }
    override suspend fun list(query: FluidFileQuery): FluidFilePage = when (query.cursor) {
      null -> FluidFilePage(items.take(10), next = "2", unread = FluidFileUnread(2, "Accesso negato"))
      "2" -> FluidFilePage(items.take(10), next = "3", unread = FluidFileUnread(1, "Errore del disco"))
      else -> FluidFilePage(items.drop(10))
    }
  }

  @Test
  fun `E-21 - una pagina di elementi gia' visti conta come pagina arrivata`() = runTest(StandardTestDispatcher()) {
    val folder = folder(Reread())
    folder.start()
    advanceUntilIdle()
    assertEquals(1, folder.pagesRead)
    assertEquals(10, folder.loadedCount)
    folder.loadMore()
    advanceUntilIdle()
    // Il conto degli elementi non cambia: è proprio quello a cui era legato l'effetto che si fermava.
    assertEquals(10, folder.loadedCount)
    assertEquals(2, folder.pagesRead)
    assertFalse(folder.complete)
    folder.loadMore()
    advanceUntilIdle()
    assertEquals(15, folder.loadedCount)
    assertEquals(3, folder.pagesRead)
    assertTrue(folder.complete)
    // Rileggendo da capo il numero non torna indietro: un effetto legato a lui riparte sempre.
    folder.refresh()
    advanceUntilIdle()
    assertEquals(4, folder.pagesRead)
  }

  @Test
  fun `E-24 - gli elementi non letti si sommano pagina per pagina e si azzerano rileggendo`() = runTest(StandardTestDispatcher()) {
    val folder = folder(Reread())
    folder.start()
    advanceUntilIdle()
    assertEquals(FluidFileUnread(2, "Accesso negato"), folder.unread)
    folder.loadMore()
    advanceUntilIdle()
    // Il conto si somma, il motivo resta il primo (come l'inventario dell'archivio).
    assertEquals(FluidFileUnread(3, "Accesso negato"), folder.unread)
    folder.loadMore()
    advanceUntilIdle()
    assertEquals(3, folder.unread?.count)
    folder.refresh()
    assertNull(folder.unread)
    advanceUntilIdle()
    assertEquals(2, folder.unread?.count)
    // Una pagina senza motivo prende quello che c'è dopo.
    assertEquals(FluidFileUnread(4, "Disco"), FluidFileUnread(1) + FluidFileUnread(3, "Disco"))
    assertEquals(FluidFileUnread(1), FluidFileUnread(1) + null)
  }

  @Test(expected = IllegalArgumentException::class)
  fun `E-24 - zero elementi non letti non e' un elenco incompleto`() {
    FluidFileUnread(0)
  }

  /** Una share che sa ordinare per nome e per data, non per dimensione né per tipo. */
  private inner class Partial : FluidFileSource {
    override val id = "share"
    override val title = "Share"
    override val sortKeys = setOf(FluidFileSortKey.Name, FluidFileSortKey.Date)
    val asked = mutableListOf<FluidFileSort>()
    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      asked += query.sort
      val all = (0 until 6).map(::item)
      val sorted = if (query.sort.key in sortKeys) all.sortedWith(query.sort.comparator(Locale.ITALIAN)) else all.shuffled(java.util.Random(7))
      return FluidFilePage(sorted)
    }
  }

  @Test
  fun `E-25 - di serie gli ordini seguono sorts, tutti o nessuno`() {
    val yes = object : FluidFileSource {
      override val id = "si"
      override val title = "Sì"
      override val sorts = true
      override suspend fun list(query: FluidFileQuery) = FluidFilePage(emptyList())
    }
    val no = object : FluidFileSource {
      override val id = "no"
      override val title = "No"
      override suspend fun list(query: FluidFileQuery) = FluidFilePage(emptyList())
    }
    assertEquals(FluidFileSortKey.all.toSet(), yes.sortKeys)
    assertEquals(emptySet<FluidFileSortKey>(), no.sortKeys)
    // Le sorgenti di serie dicono vero: sanno dare tutti gli ordini.
    assertTrue(FluidFileSortKey.Kind in FluidFileSources.appFolder(java.io.File("."), "app", "App").sortKeys)
  }

  @Test
  fun `E-25 - una sorgente che sa solo alcuni ordini`() = runTest(StandardTestDispatcher()) {
    val source = Partial()
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertEquals(1, source.asked.size)
    // Per data la sorgente sa ordinare: si rilegge e ci si fida del suo ordine.
    folder.sortBy(FluidFileSort.of(FluidFileSortKey.Date))
    advanceUntilIdle()
    assertEquals(2, source.asked.size)
    assertEquals((5 downTo 0).map { "f$it" }, folder.items.map { it.id })
    // Per dimensione no: si rilegge una volta (si lascia un ordine suo) e si ordina in memoria.
    folder.sortBy(FluidFileSort.of(FluidFileSortKey.Size))
    advanceUntilIdle()
    assertEquals(3, source.asked.size)
    assertEquals((0 until 6).map { "f$it" }, folder.items.map { it.id })
    // Fra due ordini che non sa, niente da rileggere: solo in memoria.
    folder.sortBy(FluidFileSort.of(FluidFileSortKey.Kind))
    folder.sortBy(FluidFileSort.of(FluidFileSortKey.Size).reversed())
    advanceUntilIdle()
    assertEquals(3, source.asked.size)
    assertEquals((5 downTo 0).map { "f$it" }, folder.items.map { it.id })
  }

  @Test
  fun `E-26 - le informazioni di un file e di una cartella fuori dal visore`() {
    val strings = FluidFileBrowserStrings()
    val file = FluidFileItem("p", "Preventivo.pdf", mimeType = "application/pdf", sizeBytes = 2048,
      modifiedAtMillis = 1_764_000_000_000L, uri = Uri.parse("content://p/p"))
    val info = fluidFileItemInfo(file, where = "Archivio › Lavoro", strings = strings, locale = Locale.ITALIAN)
    assertEquals("Preventivo.pdf", info.file.name)
    assertEquals("Archivio › Lavoro", info.subtitle)
    val rows = info.sections.first().rows.associate { it.label to it.value }
    assertEquals("PDF", rows[strings.infoKind])
    assertEquals("Archivio › Lavoro", rows[strings.infoWhere])
    assertTrue(rows.containsKey(strings.infoSize))
    assertTrue(rows.containsKey(strings.infoModified))
    assertEquals("2048", info.sections.first().rows.first { it.label == strings.infoSize }.copyValue)

    val folder = FluidFileItem("c", "Foto", isFolder = true, childCount = 12)
    val folderInfo = fluidFileItemInfo(folder, where = null, strings = strings, locale = Locale.ITALIAN)
    val folderRows = folderInfo.sections.first().rows.associate { it.label to it.value }
    assertEquals(strings.folder, folderRows[strings.infoKind])
    assertEquals("12 elementi", folderRows[strings.infoSize])
    assertFalse(folderRows.containsKey(strings.infoWhere))
    assertNull(folderInfo.file.sizeBytes)
  }
}
