package dev.antigravity.fluidengine.viewer.archive

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R4 (`review/R4/w5/opus.md` D6): le parole degli archivi stanno in [FluidArchiveStrings], e un'app tradotta le cambia
 * nella pagina. Di serie sono quelle di prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class ArchiveR4StringsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val english = FluidArchiveStrings(
    zip = "ZIP archive", items = { count, formatted -> if (count == 1) "$formatted item" else "$formatted items" },
    folderItems = { "$it it." }, protectedEntry = "Password protected", textFile = "Text file",
    sortTitle = "Sort by", more = "More", extractAll = "Extract all", link = "Link", locked = "Protected archive",
    entries = "Entries", entriesFact = { "$it entries" }, openWith = "Open with…",
  )

  @Test fun leParoleDiSerieSonoQuelleDiPrima() {
    val words = FluidArchiveStrings()
    assertEquals("Superato il limite di estrazione", words.problem(ArchiveProblem.Limit))
    assertEquals("Superato il limite di estrazione", ArchiveProblem.Limit.error().message)
    assertEquals("1 elemento", words.items(1, "1"))
    assertEquals("8 elementi", words.items(8, "8"))
    val pdf = ArchiveItem(0, "relazione.pdf", ArchiveKind.File, 412_000, null)
    assertEquals("PDF · 9 pagine", archiveRowSubtitle(pdf, ArchiveRowPreview(null, pages = 9), Locale.ITALY, LocalDate.now()))
    assertEquals("PDF · 9 pages", archiveRowSubtitle(pdf, ArchiveRowPreview(null, pages = 9), Locale.US, LocalDate.now()))
    val photo = ArchiveItem(1, "foto.heic", ArchiveKind.File, 10, null)
    assertEquals("Immagine HEIC", archiveRowSubtitle(photo, null, Locale.ITALY, LocalDate.now()))
  }

  @Test fun unAppTradottaCambiaLaPagina() {
    val family = FluidArchiveFamily(strings = english)
    assertEquals("ZIP archive", family.types.first().label)
    val context = compose.activity
    val spec = FluidViewerFamilyType("r4s", family.types.first().label, setOf("archiver4s"), kind = FluidFileKind.Archive)
    val fake = object : FluidViewerFamily {
      override val id = "archive-r4-strings"
      override val types = listOf(spec)

      override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
        val files = listOf("docs/guide.md" to 3_000L, "keys.txt" to 1_000L).mapIndexed { index, (name, bytes) ->
          ArchiveItem(index, name, ArchiveKind.File, bytes, null, encrypted = name == "keys.txt")
        }
        val index = ArchiveIndex("ZIP", null, 4_000L, files, ArchiveProtection.Entries, null)
        val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip, english),
          index, onExtractAll = {}, strings = english)
        return FluidViewerOpened(archivePageContent(session), onClose = session::close)
      }
    }
    FluidViewerRegistry.install(fake)
    val file = File.createTempFile("archive-r4s", ".archiver4s", context.cacheDir).apply { writeText("x") }
    try {
      val document = runBlocking { FluidViewerRegistry.open(context, FluidViewerSource.of(file, "Project.archiver4s")) }
      document.use {
        val metadata = FluidViewerInfo(it.file.info.copy(name = "Project.zip", kind = FluidFileKind.Archive))
        compose.setContent {
          FluidTheme(EngineSettings()) {
            FluidViewerInfoProvider({ metadata }) { FluidFileViewer(1, content = { _ -> it.content }) }
          }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("keys.txt", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("ZIP archive · 2 items", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("1 it.", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Password protected", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Extract all").assertExists()
        compose.onNodeWithContentDescription("More").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sort by", useUnmergedTree = true).assertExists()
        assertEquals(0, compose.onAllNodesWithText("Ordina per", useUnmergedTree = true).fetchSemanticsNodes().size)
        // Il pannello «Informazioni» legge la versione di libarchive (la libreria nativa): al PC non si apre.
      }
    } finally {
      FluidViewerRegistry.uninstall(fake.id)
      file.delete()
    }
  }
}
