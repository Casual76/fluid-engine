package dev.antigravity.fluidengine.viewer.archive

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/**
 * R5 · C1 (`review/R5/w2`): un file dentro un archivio aperto nel foglio del visore.
 *
 * - W2-S2 e Opus 3 · in alto a destra c'è condividi: il foglio di condivisione dell'engine col file della voce (col suo
 *   nome, `nota.txt`, non quello della copia d'anteprima) e «Apri nell'app predefinita».
 * - W2-S3 e Opus 5 · la voce aperta resta aperta quando Android rifà l'attività; prima tornava la lista dell'archivio.
 * - Opus 9 · TalkBack chiama il foglio col nome della voce, non «File».
 *
 * La pagina è quella vera con un indice già letto e la voce letta da [ArchiveSession.readEntryFile]: libarchive sul JVM
 * non c'è (come `ArchiveBoardPhoneTest`). L'archivio lo apre l'app coi file del visore, e dopo la ricreazione lo riapre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-mdpi")
class R5c1ArchivePreviewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val spec = FluidViewerFamilyType("r5c1", "Archivio ZIP", setOf("archivior5c1"), kind = FluidFileKind.Archive)
  private val family = object : FluidViewerFamily {
    override val id = "archive-r5-c1-test"
    override val types = listOf(spec)

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      val files = listOf("nota.txt" to 64L, "docs/guida.md" to 2_000L)
        .mapIndexed { index, (name, bytes) -> ArchiveItem(index, name, ArchiveKind.File, bytes, null) }
      val index = ArchiveIndex("ZIP", null, 2_000L, files, ArchiveProtection.None, null)
      val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip), index,
        readRowFile = { _, _ -> throw IOException("niente miniature in questa prova") }, onExtractAll = {},
        readEntryFile = { item, file -> file.writeText("La voce ${item.path} dell'archivio di prova.\n") })
      return FluidViewerOpened(archivePageContent(session), onClose = session::close)
    }
  }
  private lateinit var archive: File

  @Before fun start() {
    FluidViewerRegistry.install(family)
    archive = File(compose.activity.cacheDir, "Progetto.archivior5c1").apply { writeText("indice già letto") }
    // Sul JVM di Windows il FileProvider vero non trova le sue radici: un Uri finto per ogni copia del foglio.
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://dev.antigravity.fluidengine.prova/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidViewerRegistry.uninstall(family.id)
    archive.delete()
  }

  private var dark by mutableStateOf(false)

  private val content: @Composable () -> Unit = {
    FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
      val files = rememberFluidViewerFiles(remember {
        listOf(FluidViewerFile(Uri.fromFile(archive), archive.name, null, archive.length()))
      })
      FluidViewerInfoProvider({ i ->
        files.document(i)?.let { FluidViewerInfo(it.file.info.copy(name = "Progetto.zip", kind = FluidFileKind.Archive)) }
      }) {
        FluidFileViewer(files.count, content = files::content, onBack = {})
      }
    }
  }

  /** Una cattura della finestra (PixelCopy) in `build/reports/r5-c1`: «prima» dalla prova rossa, «dopo» dalla verde. */
  private fun capture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
      var status = PixelCopy.ERROR_UNKNOWN
      compose.runOnIdle {
        PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { status = it },
          Handler(Looper.getMainLooper()))
      }
      shadowOf(Looper.getMainLooper()).idle()
      if (status == PixelCopy.SUCCESS) {
        val file = File("build/reports/r5-c1", "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
    } finally {
      bitmap.recycle()
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun texts(): String = nodes(SemanticsMatcher("ogni nodo") { true }).mapNotNull {
    it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text }
      ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      ?: it.config.getOrNull(SemanticsProperties.PaneTitle)?.let { p -> "[riquadro $p]" }
  }.joinToString(" | ")

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(millis) { condition() } }.isSuccess
    assertTrue("non arriva: $what (${texts()})", ok)
  }

  private fun tap(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
  }

  private fun clickable(matcher: SemanticsMatcher): SemanticsNode? =
    compose.onAllNodes(matcher and hasClickAction()).fetchSemanticsNodes().firstOrNull()

  /** Il foglio del visore con la voce: prima di R5 si chiamava «File», ora col nome della voce. */
  private val previewSheet = SemanticsMatcher("il foglio della voce") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "nota")
  }
  private val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")

  private fun previewOpen() =
    nodes(hasText("La voce nota.txt", substring = true) and hasAnyAncestor(previewSheet)).isNotEmpty()

  private fun openNote() {
    waitFor("la riga di nota.txt") { clickable(hasText("nota.txt", substring = true)) != null }
    tap(clickable(hasText("nota.txt", substring = true))!!)
    waitFor("la voce aperta nel foglio") { previewOpen() }
  }

  @Test fun `W2-S2 · la voce dell'archivio ha condividi in alto a destra, col suo nome e Apri nell'app predefinita`() {
    compose.setContent(content)
    settle()
    openNote()
    val share = hasContentDescription("Condividi") and hasAnyAncestor(previewSheet)
    waitFor("condividi nel foglio della voce") { clickable(share) != null }
    tap(clickable(share)!!)
    waitFor("il foglio di condivisione") { nodes(shareSheet).isNotEmpty() }
    waitFor("col nome della voce, non della copia d'anteprima") {
      nodes(hasText("nota.txt") and hasAnyAncestor(shareSheet)).isNotEmpty()
    }
    waitFor("con «Apri nell'app predefinita»") {
      nodes(hasText("Apri nell'app predefinita") and hasAnyAncestor(shareSheet)).isNotEmpty()
    }
  }

  @Test fun `W2-S3 · la voce aperta resta aperta quando Android rifà l'attività`() {
    compose.setContent(content)
    settle()
    openNote()

    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()

    runCatching { compose.waitUntil(4_000) { previewOpen() } }
    capture("archivio-dopo-la-ricreazione")
    waitFor("dopo la ricreazione la voce è ancora aperta nel foglio") { previewOpen() }
  }

  @Test fun `catture del foglio della voce in chiaro e in scuro`() {
    compose.setContent(content)
    settle()
    openNote()
    capture("archivio-voce-chiaro")
    compose.runOnUiThread { dark = true }
    settle()
    runCatching { compose.waitUntil(2_000) { false } }
    capture("archivio-voce-scuro")
  }

  @Test fun `una voce di una riga dice 1 riga al singolare`() {
    // Visto nella cattura «prima» di C1: sotto il nome «1 righe».
    compose.setContent(content)
    settle()
    openNote()
    waitFor("«1 riga» sotto il nome") { nodes(hasText("1 riga") and hasAnyAncestor(previewSheet)).isNotEmpty() }
  }

  @Test fun `Opus 9 · TalkBack chiama il foglio della voce col nome del file`() {
    compose.setContent(content)
    settle()
    openNote()
    waitFor("il riquadro col nome della voce") {
      nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "nota")).isNotEmpty()
    }
  }
}
