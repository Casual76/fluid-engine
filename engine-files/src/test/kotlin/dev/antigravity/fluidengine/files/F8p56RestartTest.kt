package dev.antigravity.fluidengine.files

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * F8.56 · E-40 di Pampa Archive: una sorgente che riparte dalla prima pagina a metà lettura (l'inventario di prima non
 * c'è più) lo dice con la pagina «ripartita da capo», e il conto dei non letti riparte da zero. Prima l'engine non lo
 * sapeva e sommava anche i non letti delle pagine di prima: la riga «N non letti» diceva un numero più alto.
 *
 * La pagina si costruisce per riflessione ([restartedPage]): la stessa prova compila anche sulla base (1fc4ca7), che il
 * segnale non ce l'ha, e lì **cade sul conto** invece di non compilare.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p56RestartTest {
  private fun TestScope.folder(source: FluidFileSource) =
    FluidFileFolderState(source, null, "Prova", this, FluidFileSort(), Locale.ITALIAN)

  private fun items(range: IntRange) = range.map { FluidFileItem("f$it", "Nota $it.txt") }

  /** La pagina «ripartita da capo». Sulla base il parametro non esiste: lì è una pagina qualunque. */
  private fun restartedPage(items: List<FluidFileItem>, next: String?, unread: FluidFileUnread?): FluidFilePage {
    val signal = arrayOf<Class<*>?>(List::class.java, String::class.java, FluidFileUnread::class.java,
      Boolean::class.javaPrimitiveType)
    val constructor = FluidFilePage::class.java.constructors.firstOrNull { it.parameterTypes.contentEquals(signal) }
      ?: return FluidFilePage(items, next, unread)
    return constructor.newInstance(items, next, unread, true) as FluidFilePage
  }

  /**
   * L'adattatore dell'archivio: i segni portano il nome dell'inventario; quando quello di prima sparisce, alla seconda
   * pagina, si riparte dalla prima del nuovo, con gli stessi file e gli stessi due non letti.
   */
  private inner class Inventory : FluidFileSource {
    override val id = "inventario"
    override val title = "Inventario"
    val asked = mutableListOf<String?>()

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      asked += query.cursor
      return when (query.cursor) {
        null -> FluidFilePage(items(0..9), next = "primo:10", unread = FluidFileUnread(2, "Accesso negato"))
        "primo:10" -> restartedPage(items(0..9), next = "secondo:10", unread = FluidFileUnread(2, "Accesso negato"))
        else -> FluidFilePage(items(10..14), unread = FluidFileUnread(1, "Errore del disco"))
      }
    }
  }

  @Test
  fun `E-40 - ripartita da capo, i non letti di prima non si sommano un'altra volta`() = runTest(StandardTestDispatcher()) {
    val source = Inventory()
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertEquals(FluidFileUnread(2, "Accesso negato"), folder.unread)
    folder.loadMore()
    advanceUntilIdle()
    // La prima pagina riletta: i suoi due non letti sono gli stessi due di prima, non altri due.
    assertEquals(FluidFileUnread(2, "Accesso negato"), folder.unread)
    // Le righe arrivate restano e non tornano due volte; la pagina è arrivata (la riga in fondo chiede la dopo).
    assertEquals(10, folder.loadedCount)
    assertEquals(2, folder.pagesRead)
    folder.loadMore()
    advanceUntilIdle()
    // Da qui si somma di nuovo, come sempre: 2 + 1.
    assertEquals(FluidFileUnread(3, "Accesso negato"), folder.unread)
    assertEquals(15, folder.loadedCount)
    assertTrue(folder.complete)
    assertNull(folder.failure)
    assertEquals(listOf(null, "primo:10", "secondo:10"), source.asked)
  }

  @Test
  fun `E-40 - ripartita e senza non letti, il conto sparisce`() = runTest(StandardTestDispatcher()) {
    val folder = folder(object : FluidFileSource {
      override val id = "guarita"
      override val title = "Guarita"
      override suspend fun list(query: FluidFileQuery): FluidFilePage = when (query.cursor) {
        null -> FluidFilePage(items(0..4), next = "a", unread = FluidFileUnread(3))
        // La lettura nuova legge tutto: niente più elementi mancanti.
        else -> restartedPage(items(0..4), next = null, unread = null)
      }
    })
    folder.start()
    advanceUntilIdle()
    assertEquals(3, folder.unread?.count)
    folder.loadMore()
    advanceUntilIdle()
    assertNull(folder.unread)
    assertTrue(folder.complete)
  }

  @Test
  fun `E-40 - nella lettura ripartita i segni di prima tornano validi`() = runTest(StandardTestDispatcher()) {
    // Segni a posto (non portano il nome dell'inventario): ripartendo, la sorgente ridà proprio quello appena chiesto.
    var restarted = false
    val folder = folder(object : FluidFileSource {
      override val id = "posti"
      override val title = "A posti"
      override suspend fun list(query: FluidFileQuery): FluidFilePage = when {
        query.cursor == null -> FluidFilePage(items(0..9), next = "10")
        !restarted -> restartedPage(items(0..9), next = "10", unread = null).also { restarted = true }
        else -> FluidFilePage(items(10..14))
      }
    })
    folder.start()
    advanceUntilIdle()
    folder.loadMore()
    advanceUntilIdle()
    assertNull("ripartire non è ripetere il segno: ${folder.failure}", folder.failure)
    folder.loadMore()
    advanceUntilIdle()
    assertNull(folder.failure)
    assertEquals(15, folder.loadedCount)
    assertTrue(folder.complete)
  }

  @Test
  fun `E-40 - chi riparte sempre senza andare avanti si ferma, e Riprova ci riprova`() = runTest(StandardTestDispatcher()) {
    var asked = 0
    val folder = folder(object : FluidFileSource {
      override val id = "fermo"
      override val title = "Fermo"
      override suspend fun list(query: FluidFileQuery): FluidFilePage {
        asked++
        return if (query.cursor == null) FluidFilePage(items(0..2), next = "1", unread = FluidFileUnread(1))
        else restartedPage(items(0..2), next = "1", unread = FluidFileUnread(1))
      }
    })
    folder.start()
    advanceUntilIdle()
    var turns = 0
    while (folder.failure == null && turns++ < 50) {
      folder.loadMore()
      advanceUntilIdle()
    }
    assertNotNull("la cartella deve fermarsi", folder.failure)
    // La prima pagina, le otto ripartite accettate e la nona, quella che ferma.
    assertEquals(10, asked)
    // Il conto resta quello di una lettura sola.
    assertEquals(1, folder.unread?.count)
    folder.retry()
    advanceUntilIdle()
    assertNull("Riprova riparte a contare", folder.failure)
    assertEquals(11, asked)
  }
}
