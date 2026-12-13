package dev.antigravity.fluidengine.viewer.archive

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-140 di Pampa Archive (bassa) · **Archivi senza copie.** Nella cartella sicura un archivio mostra l'elenco, ma le
 * sue voci non escono: con `FluidViewerOptions(innerFiles = false)` non si aprono (niente copia della voce in
 * `cache/fluid-archive-preview`), non hanno l'anteprima della riga e non c'è «Estrai tutto» né la scelta delle voci, anche
 * se l'app dà `onExtract`/`onExtractAll`. Di serie tutto come prima.
 *
 * E-136, il contesto della composizione: la pagina scrive nella sessione il contesto in cui è composta (l'attività, o il
 * contesto sigillato dell'app), e «Apri con…» di una voce o dell'archivio parte da lì invece che dal contesto
 * dell'applicazione della richiesta.
 *
 * Dati sintetici. Rossa sulla base `cf4862a0` per compilazione (`innerFiles`, `uiContext` non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-mdpi")
class R38E140InnerFilesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val kit = R38ArchiveKit("r38e140")
  private val app get() = RuntimeEnvironment.getApplication()

  @Before fun install() = kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = {}, onExtractAll = {}))
  @After fun uninstall() = kit.uninstall()

  private fun archive(): File = r38Zip(File(app.cacheDir, "pacco-${System.nanoTime()}.zip"),
    "nota.txt" to "testo sintetico".toByteArray(), "cartella/foto.txt" to "altro testo".toByteArray(),
    "dati.sconosciuto" to byteArrayOf(1, 2, 3, 4))

  private fun originals(): List<String> =
    File(app.cacheDir, "fluid-archive-preview").listFiles()?.filter { it.name.startsWith("archive-") }?.map { it.name }.orEmpty()

  private fun open(options: FluidViewerOptions): FluidViewerDocument = runBlocking {
    val file = archive()
    FluidViewerRegistry.open(app, FluidViewerSource.of(file, kit.nameOf(file)), options)
  }

  private fun previews(): List<String> =
    File(app.cacheDir, "fluid-archive-preview").listFiles()?.filter { it.name.startsWith("voce-") }?.map { it.name }.orEmpty()

  @Test fun `di serie le voci si aprono e si estraggono, come prima`() {
    open(FluidViewerOptions()).use { document ->
      val session = kit.session(document)
      session.r38Settle()
      val item = session.index.tree.extractable.first()
      assertTrue(session.innerFiles)
      assertTrue(session.canOpen(item))
      assertTrue(session.canExport)
      assertTrue(session.canSelect)
    }
  }

  @Test fun `senza i file dentro i file - l'elenco resta, le voci non escono`() {
    open(FluidViewerOptions(innerFiles = false)).use { document ->
      val session = kit.session(document)
      session.r38Settle()
      assertTrue("l'elenco c'è", session.index.tree.extractable.isNotEmpty())
      val item = session.index.tree.extractable.first()
      assertFalse(session.innerFiles)
      assertFalse("la voce non si apre", session.canOpen(item))
      assertFalse("niente «Estrai tutto»", session.canExport)
      assertFalse("niente scelta delle voci da estrarre", session.canSelect)
      val before = previews()
      // Anche una richiesta che arrivasse lo stesso (un vecchio tocco in coda) non copia la voce.
      session.requestOpen(item)
      session.r38Settle()
      assertNull("nessuna anteprima aperta", session.preview)
      assertTrue("nessuna copia della voce in cache: ${previews()}", previews() == before)
      assertNull("nessuna anteprima della riga", runBlocking {
        session.rowPreview(item, 96, dev.antigravity.fluidengine.viewer.FluidThumbnailLook.current(),
          dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead())
      })
    }
  }

  @Test fun `revisione C4 - senza i file dentro i file e senza openWith dell'app, niente copia dell'archivio intero`() {
    open(FluidViewerOptions(innerFiles = false)).use { document ->
      val session = kit.session(document)
      session.r38Settle()
      assertFalse("niente «Apri con…» dell'archivio intero", session.canOpenOriginal)
      val before = originals()
      session.requestOpenOriginal()
      session.r38Settle()
      assertTrue("nessuna copia dell'archivio in cache: ${originals()}", originals() == before)
    }
    open(FluidViewerOptions()).use { document ->
      assertTrue("di serie c'è, come prima", kit.session(document).canOpenOriginal)
    }
  }

  @Test fun `revisione C3 - nel visore sigillato la voce aperta non ha Condividi ne' Apri con dell'engine`() {
    open(FluidViewerOptions()).use { document ->
      val session = kit.session(document)
      session.r38Settle()
      session.sealed = true
      val item = session.index.tree.extractable.first { it.name == "dati.sconosciuto" }
      session.requestOpen(item)
      session.r38Settle()
      val preview = requireNotNull(session.preview) { "la voce si apre (innerFiles vero)" }
      assertNull("niente file da condividere", session.previewShare)
      assertNull("niente «Apri con…» nello sconosciuto", (preview.content as? FluidViewerContent.Unknown)?.openWith)
      assertTrue("è lo sconosciuto", preview.content is FluidViewerContent.Unknown)
    }
  }

  @Test fun `E-136 - la pagina scrive il contesto della sua composizione, da cui parte Apri con`() {
    val document = open(FluidViewerOptions())
    val session = kit.session(document)
    compose.setContent {
      FluidTheme(EngineSettings()) { FluidFileViewer(1, content = { document.content }, onBack = {}) }
    }
    compose.waitForIdle()
    assertSame("il contesto della composizione (l'attività), non quello dell'applicazione", compose.activity, session.uiContext)
    compose.runOnIdle { document.close() }
  }
}
