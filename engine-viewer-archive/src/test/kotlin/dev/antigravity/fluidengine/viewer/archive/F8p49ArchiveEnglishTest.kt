package dev.antigravity.fluidengine.viewer.archive

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
import java.lang.reflect.Modifier
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.49 · E-34 di Pampa Archive: le parole del visore degli archivi in inglese ([FluidArchiveStrings.english]), tutte,
 * lette per riflessione; e nella pagina, compreso il tasto «Trova» in basso, che prima restava «Trova».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class F8p49ArchiveEnglishTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Suppress("UNCHECKED_CAST")
  private fun one(f: Any, a: Any?) = (f as (Any?) -> String)(a)

  @Suppress("UNCHECKED_CAST")
  private fun three(f: Any, a: Any?, b: Any?, c: Any?) = (f as (Any?, Any?, Any?) -> String)(a, b, c)

  @Suppress("UNCHECKED_CAST")
  private fun two(f: Any, a: Any?, b: Any?) = (f as (Any?, Any?) -> String)(a, b)

  private val samples: Map<String, (Any) -> String> = mapOf(
    "items" to { f -> "${two(f, 1, "1")}|${two(f, 3, "3")}" },
    "folderItems" to { f -> "${one(f, "1")}|${one(f, "3")}" },
    "ignoredPathsDetail" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "extracting" to { f -> "${three(f, 1, 1, "3 KB")}|${three(f, 2, 5, "3 KB")}" },
    "selected" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "extractSelected" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "duplicatesDetail" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "pages" to { f -> "${three(f, 1, "1", Locale.ITALY)}|${three(f, 3, "3", Locale.ITALY)}" },
    "entriesFact" to { f -> "${one(f, "1")}|${one(f, "3")}" },
  )

  private val same = setOf("password", "audio", "video", "file", "decoder")

  private fun words(set: Any): Map<String, String> = set.javaClass.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) }
    .associate { field ->
      field.isAccessible = true
      val value = field.get(set)
      field.name to when (value) {
        is String -> value
        is Function<*> -> (samples[field.name] ?: error("${field.name} è una funzione senza campione"))(value)
        else -> error("${field.name}: tipo non previsto (${value?.javaClass})")
      }
    }

  @Test fun `le parole degli archivi in inglese non lasciano campi italiani`() {
    val italian = words(FluidArchiveStrings())
    val english = words(FluidArchiveStrings.english())
    assertEquals(italian.keys, english.keys)
    val untranslated = italian.filter { (key, value) -> english.getValue(key) == value && key !in same }.keys
    assertTrue("rimaste in italiano: $untranslated", untranslated.isEmpty())
    assertTrue(english.values.none { it.isBlank() })
  }

  @Test fun `la pagina dell'archivio in inglese, col tasto Find`() {
    val words = FluidArchiveStrings.english()
    val family = FluidArchiveFamily(strings = words)
    val context = compose.activity
    val spec = FluidViewerFamilyType("f8p49", family.types.first().label, setOf("archivef8p49"), kind = FluidFileKind.Archive)
    val fake = object : FluidViewerFamily {
      override val id = "archive-f8p49-english"
      override val types = listOf(spec)

      override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
        val files = listOf("docs/guide.md" to 3_000L, "keys.txt" to 1_000L).mapIndexed { index, (name, bytes) ->
          ArchiveItem(index, name, ArchiveKind.File, bytes, null)
        }
        val index = ArchiveIndex("ZIP", null, 4_000L, files, ArchiveProtection.None, null)
        val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip, words),
          index, onExtractAll = {}, strings = words)
        return FluidViewerOpened(archivePageContent(session), onClose = session::close)
      }
    }
    FluidViewerRegistry.install(fake)
    val file = File.createTempFile("archive-f8p49", ".archivef8p49", context.cacheDir).apply { writeText("x") }
    try {
      val document = runBlocking { FluidViewerRegistry.open(context, FluidViewerSource.of(file, "Project.archivef8p49")) }
      document.use {
        val metadata = FluidViewerInfo(it.file.info.copy(name = "Project.zip", kind = FluidFileKind.Archive))
        compose.setContent {
          FluidTheme(EngineSettings()) {
            FluidViewerInfoProvider({ metadata }) { FluidFileViewer(1, content = { _ -> it.content }) }
          }
        }
        compose.waitUntil(10_000) {
          compose.onAllNodesWithText("keys.txt", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("ZIP archive · 2 items", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Find").assertExists()
        assertEquals(0, compose.onAllNodesWithContentDescription("Trova").fetchSemanticsNodes().size)
      }
    } finally {
      FluidViewerRegistry.uninstall(fake.id)
      file.delete()
    }
  }
}
