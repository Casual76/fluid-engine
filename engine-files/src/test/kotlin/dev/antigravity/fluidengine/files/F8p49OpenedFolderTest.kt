package dev.antigravity.fluidengine.files

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.49 · E-36 di Pampa Archive: cercare una cartella **già aperta** senza crearla ([FluidFileBrowserState.openedFolder],
 * per «Mostra nella cartella»). Cercare non cambia niente: non nasce una cartella, non parte una lettura, e le cartelle
 * tenute restano nell'ordine d'uso di prima.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p49OpenedFolderTest {
  private class Counted(override val id: String) : FluidFileSource {
    override val title = id
    var reads = 0

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      reads++
      return FluidFilePage(listOf(FluidFileItem("${query.folder}/a", "a.txt")))
    }
  }

  private fun TestScope.browser() = FluidFileBrowserState(this)

  @Test
  fun `una cartella mai aperta non c'e' e cercarla non la crea`() = runTest(StandardTestDispatcher()) {
    val state = browser()
    val source = Counted("memoria")
    assertNull(state.openedFolder(source.id, "/Download"))
    assertNull(state.openedFolder(source.id, null))
    advanceUntilIdle()
    // Cercata due volte: non è nata cercandola, e nessuno ha letto la sorgente.
    assertNull(state.openedFolder(source.id, "/Download"))
    assertEquals(0, source.reads)
  }

  @Test
  fun `una cartella aperta si ritrova, la stessa, con le righe gia' lette`() = runTest(StandardTestDispatcher()) {
    val state = browser()
    val source = Counted("memoria")
    val download = state.folder(source, "/Download", "Download")
    val root = state.folder(source, null, "Memoria")
    download.start()
    advanceUntilIdle()
    assertSame(download, state.openedFolder(source.id, "/Download"))
    assertSame(root, state.openedFolder(source.id, null))
    assertEquals(1, state.openedFolder(source.id, "/Download")!!.items.size)
    assertEquals(1, source.reads)
    // La cartella di un'altra sorgente, o un'altra cartella della stessa, non c'è.
    assertNull(state.openedFolder("chiavetta", "/Download"))
    assertNull(state.openedFolder(source.id, "/Musica"))
  }

  @Test
  fun `cercare non conta come uso - la cartella piu' vecchia esce lo stesso`() = runTest(StandardTestDispatcher()) {
    val state = browser()
    val source = Counted("memoria")
    val opened = (0 until FluidFileBrowserState.MaxFolders).map { state.folder(source, "/c$it", "c$it") }
    // La più vecchia si cerca: resta la più vecchia, e la prossima cartella nuova la fa uscire.
    assertSame(opened[0], state.openedFolder(source.id, "/c0"))
    state.folder(source, "/nuova", "nuova")
    assertNull(state.openedFolder(source.id, "/c0"))
    assertSame(opened[1], state.openedFolder(source.id, "/c1"))
    // Riaprirla dopo è una cartella nuova, non quella di prima.
    assertNotSame(opened[0], state.folder(source, "/c0", "c0"))
  }
}
