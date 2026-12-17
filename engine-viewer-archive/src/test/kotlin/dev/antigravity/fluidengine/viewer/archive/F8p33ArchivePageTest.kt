package dev.antigravity.fluidengine.viewer.archive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * F8.33 · E-06 nella pagina dell'archivio: si scelgono le voci da estrarre (il tocco sceglie, il segno si accende, «2
 * voci selezionate»), la callback dell'app riceve solo quelle con l'impronta del file; un RAR protetto dice «Questo
 * archivio RAR protetto non si apre qui» e non offre l'estrazione; la pagina ricreata (lo stato salvato rimesso in una
 * sessione nuova, come dopo il processo ucciso) ritrova la selezione se il file è lo stesso, e la lascia cadere dicendolo
 * se è cambiato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class F8p33ArchivePageTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var dir: File
  private val extractions = mutableListOf<FluidArchiveExtraction>()
  private val written = mutableListOf<Set<String>>()
  private val sessions = mutableListOf<ArchiveSession>()
  private var protection = ArchiveProtection.None
  private val type = FluidViewerFamilyType("f8p33", "Archivio ZIP", setOf("f8p33"), kind = FluidFileKind.Archive)
  private val family = object : FluidViewerFamily {
    override val id = "archive-f8p33-test"
    override val types = listOf(type)

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      val zip = File(dir, "archivio.zip")
      val decoder = NaiveZipDecoder(zip, protection = protection)
      val index = ArchiveGuard.sanitize(decoder.index(ArchiveEncoding.Cp437), FluidArchiveLimits())
      val session = ArchiveSession(request, ArchiveFormat.Zip, decoder, index,
        readRowFile = { _, _ -> throw java.io.IOException("nessuna miniatura in questa prova") }, onExtractAll = null,
        onExtract = { extraction ->
          extractions += extraction
          val out = File(dir, "estratti-${extractions.size}").apply { mkdirs() }
          extraction.writeTo(FluidArchiveTarget.directory(out))
          written += out.walkTopDown().filter { it.isFile }.map { it.relativeTo(out).invariantSeparatorsPath }.toSet()
        },
        fingerprint = archiveFingerprint(FluidViewerSource.of(zip), index, revision = null))
      sessions += session
      return FluidViewerOpened(archivePageContent(session), onClose = session::close)
    }
  }

  @Before fun setUp() {
    dir = Files.createTempDirectory(compose.activity.cacheDir.toPath(), "f8p33-pagina-").toFile()
    FluidViewerRegistry.install(family)
  }

  @After fun tearDown() {
    FluidViewerRegistry.uninstall(family.id)
    dir.deleteRecursively()
  }

  @Test fun `si scelgono le voci col dito e si estraggono solo quelle`() {
    writeZip("relazione.pdf" to "pdf", "foto.jpg" to "jpg", "note.txt" to "txt")
    val document = openDocument()
    show { document }
    val session = sessions.last()
    assertTrue(session.canSelect)
    compose.runOnIdle { session.startSelection() }
    tap("foto.jpg")
    tap("note.txt")
    compose.waitForIdle()
    assertTrue(text("2 voci selezionate"))
    assertEquals(listOf("foto.jpg", "note.txt"), session.selectedItems.map { it.path })
    tap("note.txt")
    assertTrue(text("1 voce selezionata"))
    tap("note.txt")
    compose.runOnIdle { session.requestExtractSelected() }
    // L'estrazione lavora su I/O e torna sul thread principale per l'avanzamento: lo si fa girare mentre si aspetta.
    waitOnMain { written.isNotEmpty() || session.problem != null }
    assertEquals("nessun problema nell'estrazione", null, session.problem)
    val extraction = extractions.single()
    assertFalse(extraction.whole)
    assertEquals(listOf("foto.jpg", "note.txt"), extraction.files.map { it.path })
    assertEquals(session.fingerprint, extraction.fingerprint)
    assertEquals(setOf("foto.jpg", "note.txt"), written.single())
    compose.waitForIdle()
    assertFalse("dopo l'estrazione la selezione si chiude", session.selecting)
    document.close()
  }

  @Test fun `un RAR protetto lo dice per intero e non offre l'estrazione`() {
    protection = ArchiveProtection.Rar
    writeZip("prima.txt" to "uno")
    val document = openDocument()
    show { document }
    assertTrue(text("Questo archivio RAR protetto non si apre qui"))
    val session = sessions.last()
    assertFalse(session.canExport)
    assertFalse(session.canSelect)
    compose.runOnIdle { session.requestExport() }
    compose.waitForIdle()
    assertTrue(extractions.isEmpty())
    document.close()
  }

  /** R39 · E-168 · L'avviso della password ha una cosa sola da fare: si apre pronto a scrivere, senza un tocco in più. */
  @Test fun `la password si chiede col campo pronto a scrivere`() {
    writeZip("segreto.enc" to "uno")
    val document = openDocument()
    show { document }
    val session = sessions.last()
    compose.runOnIdle { session.requestExport() }
    compose.waitForIdle()
    assertNotNull(session.pending)
    compose.onNode(hasSetTextAction()).assertIsFocused()
    document.close()
  }

  @Test fun `la pagina ricreata ritrova la selezione se il file e' lo stesso, e la lascia cadere se e' cambiato`() {
    writeZip("a.txt" to "uno", "b.txt" to "due", "c.txt" to "tre")
    val restoration = StateRestorationTester(compose)
    var current by mutableStateOf(openDocument())
    restoration.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        val document = current
        FluidFileViewer(1, content = { document.content })
      }
    }
    waitForRows("a.txt")
    compose.runOnIdle { sessions.last().startSelection() }
    tap("b.txt")
    tap("c.txt")
    compose.waitForIdle()

    // Il processo muore: una sessione nuova sullo stesso file, lo stato salvato rimesso.
    val first = current
    current = openDocument()
    restoration.emulateSavedInstanceStateRestore()
    waitForRows("a.txt")
    compose.waitForIdle()
    first.close()
    val same = sessions.last()
    assertTrue(same.selecting)
    assertEquals(listOf("b.txt", "c.txt"), same.selectedItems.map { it.path })
    assertTrue(text("2 voci selezionate"))

    // Il file cambia mentre la pagina non c'è: la selezione cade e la pagina lo dice.
    writeZip("a.txt" to "uno", "b.txt" to "DUE", "c.txt" to "tre", "d.txt" to "quattro")
    val second = current
    current = openDocument()
    restoration.emulateSavedInstanceStateRestore()
    waitForRows("d.txt")
    compose.waitForIdle()
    second.close()
    val changed = sessions.last()
    assertFalse(changed.selecting)
    assertTrue(changed.selectedItems.isEmpty())
    assertNotNull(changed.notice)
    assertTrue(text("L’archivio è cambiato da quando l’hai lasciato: la selezione è stata tolta."))
    current.close()
  }

  private fun openDocument(): FluidViewerDocument = runBlocking {
    FluidViewerRegistry.open(compose.activity, FluidViewerSource.of(File(dir, "archivio.zip"), "Archivio.f8p33"))
  }

  private fun show(document: () -> FluidViewerDocument) {
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        FluidFileViewer(1, content = { document().content })
      }
    }
    compose.waitForIdle()
  }

  /** Aspetta [condition] facendo girare il looper principale di Robolectric (dove l'estrazione scrive l'avanzamento). */
  private fun waitOnMain(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMillis
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "tempo scaduto" }
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(10)
    }
    compose.waitForIdle()
  }

  private fun waitForRows(name: String) {
    compose.waitUntil(10_000) { compose.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun tap(name: String) {
    waitForRows(name)
    compose.onAllNodesWithText(name, useUnmergedTree = false)[0].performClick()
    compose.waitForIdle()
  }

  private fun text(value: String): Boolean =
    compose.onAllNodesWithText(value, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun writeZip(vararg entries: Pair<String, String>) {
    ZipOutputStream(File(dir, "archivio.zip").outputStream()).use { zip ->
      for ((path, text) in entries) {
        zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
        zip.write(text.toByteArray())
        zip.closeEntry()
      }
    }
  }
}
