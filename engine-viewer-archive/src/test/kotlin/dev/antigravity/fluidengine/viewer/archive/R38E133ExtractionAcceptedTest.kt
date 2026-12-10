package dev.antigravity.fluidengine.viewer.archive

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * R38 · E-133 di Pampa Archive: l'app che estrae col suo motore (non con `writeTo`) dice «ho preso in carico la
 * richiesta» con [FluidArchiveExtraction.accepted], e la pagina chiude la selezione come dopo `writeTo`. `accepted()` è
 * idempotente; con `writeTo` la scrittura parte al più una volta, in qualunque ordine; a richiesta finita non fa niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E133ExtractionAcceptedTest {
  private val context = RuntimeEnvironment.getApplication()
  private val kit = R38ArchiveKit("r38e133")
  private lateinit var dir: File
  private lateinit var out: File
  private val requests = mutableListOf<FluidArchiveExtraction>()
  private var onRequest: suspend (FluidArchiveExtraction) -> Unit = {}

  @Before fun setUp() {
    dir = Files.createTempDirectory(context.cacheDir.toPath(), "r38e133-").toFile()
    out = File(dir, "fuori").apply { mkdirs() }
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { requests += it; onRequest(it) }))
  }

  @After fun tearDown() {
    kit.uninstall()
    dir.deleteRecursively()
  }

  private fun chooseAndExtract(session: ArchiveSession, path: String) {
    session.startSelection()
    session.toggle(session.index.items.first { it.path == path })
    session.requestExtractSelected()
    session.r38Settle()
  }

  private fun page(): Pair<dev.antigravity.fluidengine.viewer.FluidViewerDocument, ArchiveSession> {
    val document = kit.open(context, r38Zip(File(dir, "archivio.zip"), "a.txt" to "a".toByteArray(), "b.txt" to "b".toByteArray()))
    return document to kit.session(document)
  }

  @Test fun `accepted chiude la selezione come writeTo`() {
    onRequest = { assertTrue(it.accepted()) }
    val (document, session) = page()
    chooseAndExtract(session, "a.txt")
    assertNull(session.problem)
    assertFalse("dopo accepted() la selezione si chiude", session.selecting)
    assertEquals(listOf("a.txt"), requests.single().files.map { it.path })
    document.close()
  }

  @Test fun `senza accepted ne' writeTo la selezione resta, come prima`() {
    val (document, session) = page()
    chooseAndExtract(session, "a.txt")
    assertTrue("l'app non ha preso la richiesta: la selezione resta", session.selecting)
    assertEquals(1, session.selectedCount)
    document.close()
  }

  @Test fun `accepted e' idempotente e poi writeTo scrive una volta sola`() {
    var second: Throwable? = null
    onRequest = { request ->
      assertTrue(request.accepted())
      assertTrue(request.accepted())
      request.writeTo(FluidArchiveTarget.directory(out))
      second = runCatching { request.writeTo(FluidArchiveTarget.directory(out)) }.exceptionOrNull()
      assertTrue("accepted() dopo writeTo non fa niente di nuovo", request.accepted())
    }
    val (document, session) = page()
    chooseAndExtract(session, "a.txt")
    assertNull(session.problem)
    assertTrue("il secondo writeTo non parte: $second", second is IllegalStateException)
    assertEquals(setOf("a.txt"), out.list()!!.toSet())
    assertFalse(session.selecting)
    document.close()
  }

  @Test fun `writeTo poi accepted - una scrittura sola`() {
    var writes = 0
    onRequest = { request ->
      request.writeTo(FluidArchiveTarget.directory(out))
      writes++
      assertTrue(request.accepted())
      assertTrue(runCatching { request.writeTo(FluidArchiveTarget.directory(out)) }.isFailure)
    }
    val (document, session) = page()
    chooseAndExtract(session, "b.txt")
    assertEquals(1, writes)
    assertEquals(setOf("b.txt"), out.list()!!.toSet())
    assertFalse(session.selecting)
    document.close()
  }

  @Test fun `a richiesta finita accepted non fa niente`() {
    val (document, session) = page()
    chooseAndExtract(session, "a.txt")
    assertTrue(session.selecting)
    val late = requests.single()
    assertFalse("la richiesta è chiusa", late.accepted())
    assertTrue("la selezione non cambia", session.selecting)
    try {
      runBlocking { late.writeTo(FluidArchiveTarget.directory(out)) }
      fail("writeTo a richiesta chiusa")
    } catch (_: IllegalStateException) {
    }
    document.close()
  }

  @Test fun `una richiesta annullata non chiude la selezione anche se accettata`() {
    onRequest = { request ->
      assertTrue(request.accepted())
      throw kotlinx.coroutines.CancellationException("la finestra si chiude")
    }
    val (document, session) = page()
    chooseAndExtract(session, "a.txt")
    assertTrue("annullata: la selezione resta", session.selecting)
    assertFalse(requests.single().accepted())
    document.close()
  }
}
