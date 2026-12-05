package dev.antigravity.fluidengine.files

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Locale

/**
 * R7-C1 (review R7, W1 difetto 5) · Una cartella la cui prima pagina arriva **vuota ma con un seguito** (un inventario che
 * comincia con elementi non leggibili, un NAS che filtra): non c'è ancora nessuna riga verso cui scorrere, quindi nessuno
 * chiede la pagina dopo. Lo fa lo stato da sé, finché non arriva qualcosa da mostrare, la fine o un errore.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R7c1EmptyFirstPageTest {
  private fun TestScope.folder(source: FluidFileSource) =
    FluidFileFolderState(source, null, "Prova", this, FluidFileSort(), Locale.ITALIAN)

  /** Due pagine vuote con un seguito, poi i file. Con [failOnce] la terza pagina la prima volta non si legge. */
  private class EmptyFirst(private val failOnce: Boolean = false) : FluidFileSource {
    override val id = "inventario"
    override val title = "Inventario"
    val cursors = mutableListOf<String?>()
    private var failed = false
    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      cursors += query.cursor
      return when (query.cursor) {
        null -> FluidFilePage(emptyList(), next = "2", unread = FluidFileUnread(3, "Accesso negato"))
        "2" -> FluidFilePage(emptyList(), next = "3")
        "3" -> {
          if (failOnce && !failed) {
            failed = true
            throw IOException("Il NAS non risponde")
          }
          FluidFilePage((0 until 4).map { FluidFileItem("f$it", "Nota $it.txt") }, next = "4")
        }
        else -> FluidFilePage(listOf(FluidFileItem("f4", "Nota 4.txt")))
      }
    }
  }

  @Test
  fun `una prima pagina vuota con un seguito non ferma la cartella`() = runTest(StandardTestDispatcher()) {
    val source = EmptyFirst()
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertEquals("Le pagine chieste: ${source.cursors}", 4, folder.loadedCount)
    assertEquals(listOf(null, "2", "3"), source.cursors)
    assertEquals(3, folder.pagesRead)
    assertFalse("Il resto aspetta lo scorrimento, come sempre", folder.complete)
    assertFalse(folder.loading)
    assertEquals(FluidFileUnread(3, "Accesso negato"), folder.unread)
    // Arrivati i file, la pagina dopo la chiede di nuovo chi scorre (la riga «Caricamento» in fondo).
    folder.loadMore()
    advanceUntilIdle()
    assertEquals(5, folder.loadedCount)
    assertTrue(folder.complete)
  }

  @Test
  fun `un errore dopo una pagina vuota si riprova e poi arrivano i file`() = runTest(StandardTestDispatcher()) {
    val source = EmptyFirst(failOnce = true)
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertNotNull("L'errore della terza pagina si vede, con «Riprova»: ${source.cursors}", folder.failure)
    assertEquals(0, folder.loadedCount)
    assertFalse(folder.loading)
    folder.retry()
    advanceUntilIdle()
    assertNull(folder.failure)
    assertEquals(4, folder.loadedCount)
    assertEquals(listOf(null, "2", "3", "3"), source.cursors)
  }

  @Test
  fun `una cartella vuota davvero finisce alla prima pagina`() = runTest(StandardTestDispatcher()) {
    val source = object : FluidFileSource {
      override val id = "vuota"
      override val title = "Vuota"
      var calls = 0
      override suspend fun list(query: FluidFileQuery): FluidFilePage {
        calls++
        return FluidFilePage(emptyList())
      }
    }
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertTrue(folder.complete)
    assertEquals(1, source.calls)
  }

  @Test
  fun `pagine vuote che ripetono il segno si fermano con Riprova`() = runTest(StandardTestDispatcher()) {
    val source = object : FluidFileSource {
      override val id = "rotta"
      override val title = "Rotta"
      var calls = 0
      override suspend fun list(query: FluidFileQuery): FluidFilePage {
        calls++
        return FluidFilePage(emptyList(), next = "sempre-lo-stesso")
      }
    }
    val folder = folder(source)
    folder.start()
    advanceUntilIdle()
    assertNotNull("Una sorgente che ripete il segno si ferma, senza girare per sempre", folder.failure)
    assertEquals(2, source.calls)
  }
}
