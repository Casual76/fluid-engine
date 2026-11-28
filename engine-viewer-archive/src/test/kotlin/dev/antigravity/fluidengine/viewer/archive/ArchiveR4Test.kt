package dev.antigravity.fluidengine.viewer.archive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · `review\R4\w5\opus.md` D6: la pagina degli archivi scriveva a mano le misure del testo (28, 14, 15,5, 12,5, 13,
 * 14,5 e 12 sp). Ora usa la scala del tema: le righe dei file hanno le misure delle altre liste dell'engine (17 e 15 sp,
 * 13 per i dati a destra).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class ArchiveR4Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun leMisureVengonoDalTema() = withArchive(dark = false) { type ->
    capture("archivio-chiaro")
    fun check(text: String, style: TextStyle, name: String) {
      val used = layout(text).layoutInput.style
      assertEquals("$name «$text»: corpo", style.fontSize, used.fontSize)
      assertEquals("$name «$text»: interlinea", style.lineHeight, used.lineHeight)
      assertEquals("$name «$text»: spaziatura delle lettere", style.letterSpacing, used.letterSpacing)
    }
    check("Progetto", type.headlineLarge, "il titolo")
    check("elementi", type.bodyMedium, "i conti sotto il titolo")
    check("immagini", type.titleSmall, "il nome di una cartella")
    check("1 el.", type.bodySmall, "i conti di una cartella")
    check("build.gradle.kts", type.titleMedium, "il nome di un file")
    check("Kotlin script", type.bodyMedium, "la riga sotto il nome")
    check(fluidFormatFileSize(3_000L, java.util.Locale.ITALY), type.bodySmall, "la dimensione a destra")
  }

  @Test fun scuro() = withArchive(dark = true) { capture("archivio-scuro") }

  @Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-480dpi")
  @Test fun stretto() = withArchive(dark = false) {
    val folders = listOf("app", "docs", "immagini").map {
      compose.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
    }
    assertTrue("a 360 dp le tre cartelle restano sulla stessa riga: $folders", folders.map { it.top }.distinct().size == 1)
    capture("archivio-360-chiaro")
  }

  /** Il layout del primo testo che contiene [text] (la ricerca per intero, poi per sottostringa). */
  private fun layout(text: String): TextLayoutResult {
    val exact = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
    val nodes = exact.ifEmpty { compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes() }
    val node = nodes.first { it.config.contains(SemanticsActions.GetTextLayoutResult) }
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  private fun withArchive(dark: Boolean, body: (Typography) -> Unit) {
    val context = compose.activity
    val spec = FluidViewerFamilyType("r4", "Archivio ZIP", setOf("archiver4"), kind = FluidFileKind.Archive)
    val family = object : FluidViewerFamily {
      override val id = "archive-r4-test"
      override val types = listOf(spec)

      override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
        val files = listOf(
          "app/settings.kt" to 6_200_000L, "docs/guida.md" to 3_100_000L, "immagini/paesaggio.png" to 2_900_000L,
          "README.md" to 4_000L, "relazione.pdf" to 512_000L, "build.gradle.kts" to 3_000L, "chiavi.txt" to 1_000L,
        ).mapIndexed { index, (name, bytes) ->
          ArchiveItem(index, name, ArchiveKind.File, bytes, 1_764_000_000L - index * 86_400L,
            encrypted = name == "chiavi.txt")
        }
        val index = ArchiveIndex("ZIP", null, 4_100_000L, files, ArchiveProtection.Entries, null)
        val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip), index,
          readRowFile = { _, _ -> throw java.io.IOException("nessuna miniatura in questa prova") }, onExtractAll = {})
        return FluidViewerOpened(archivePageContent(session), onClose = session::close)
      }
    }
    FluidViewerRegistry.install(family)
    val file = File.createTempFile("archive-r4", ".archiver4", context.cacheDir).apply { writeText("prova") }
    try {
      val opening: FluidViewerDocument = runBlocking {
        FluidViewerRegistry.open(context, FluidViewerSource.of(file, "Progetto.archiver4"))
      }
      opening.use { document ->
        val metadata = FluidViewerInfo(document.file.info.copy(name = "Progetto.zip", kind = FluidFileKind.Archive))
        var type: Typography? = null
        var mode by mutableStateOf(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        compose.setContent {
          FluidTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
            val current = MaterialTheme.typography
            SideEffect { type = current }
            FluidViewerInfoProvider({ metadata }) { FluidFileViewer(1, content = { document.content }) }
          }
        }
        compose.waitUntil(10_000) {
          compose.onAllNodesWithText("build.gradle.kts", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        body(type!!)
      }
    } finally {
      FluidViewerRegistry.uninstall(family.id)
      file.delete()
    }
  }

  private fun capture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var status = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { status = it },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, status)
    val dir = File("build/r4-ritocchi").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
  }
}
