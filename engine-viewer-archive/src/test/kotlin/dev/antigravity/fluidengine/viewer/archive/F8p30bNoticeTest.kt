package dev.antigravity.fluidengine.viewer.archive

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * F8.30b · L'avviso «Nessun'altra app apre questo file» è **la notifica di vetro dell'engine** (`FluidNotificationHost`),
 * non il `Toast` di sistema, nei due posti del visore che lo danno:
 * - «Apri con…» di serie del menu del file (`files.fileActions(i)` di `engine-viewer`);
 * - «Apri nell'app predefinita» del foglio di condivisione del visore (qui quello di una voce dell'archivio, l'harness di
 *   [R5c1ArchivePreviewTest]).
 *
 * Senza la notifica montata dall'app resta il ripiego, il `Toast`. Sulla base (F8.30, albero `72a839e`) l'avviso era
 * sempre il `Toast`: le due prove con la notifica sono rosse lì, quella del ripiego verde.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-mdpi")
class F8p30bNoticeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val notice = "Nessun'altra app apre questo file"
  private val pdf: Uri = Uri.parse("content://dev.prova.archivio.file/quaderno.pdf")

  private val spec = FluidViewerFamilyType("f8p30b", "Archivio ZIP", setOf("archiviof8p30b"), kind = FluidFileKind.Archive)
  private val family = object : FluidViewerFamily {
    override val id = "archive-f8p30b-test"
    override val types = listOf(spec)

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      val files = listOf("nota.txt" to 64L).mapIndexed { index, (name, bytes) -> ArchiveItem(index, name, ArchiveKind.File, bytes, null) }
      val index = ArchiveIndex("ZIP", null, 64L, files, ArchiveProtection.None, null)
      val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip), index,
        readRowFile = { _, _ -> throw IOException("niente miniature in questa prova") }, onExtractAll = {},
        readEntryFile = { item, file -> file.writeText("La voce ${item.path} dell'archivio di prova.\n") })
      return FluidViewerOpened(archivePageContent(session), onClose = session::close)
    }
  }
  private lateinit var archive: File

  @Before fun start() {
    FluidViewerRegistry.install(family)
    archive = File(compose.activity.cacheDir, "Progetto.archiviof8p30b").apply { writeText("indice già letto") }
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://dev.antigravity.fluidengine.prova/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidViewerRegistry.uninstall(family.id)
    archive.delete()
  }

  /** Solo questa app apre i PDF (l'archivio che ne è il visore). */
  private fun onlyThisAppOpensPdf() {
    val own = ComponentName(compose.activity.packageName, "dev.prova.archivio.VisorePdf")
    val pm = shadowOf(compose.activity.packageManager)
    pm.addActivityIfNotPresent(own)
    pm.addIntentFilterForActivity(own, IntentFilter(Intent.ACTION_VIEW).apply {
      addCategory(Intent.CATEGORY_DEFAULT)
      addDataType("application/pdf")
    })
  }

  /** [content] con la notifica dell'engine montata alla radice, come fa un'app ([withNotifications] falso: senza). */
  private fun page(withNotifications: Boolean = true, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        val host = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalFluidNotificationHostState provides host.takeIf { withNotifications }) {
          Box(Modifier.fillMaxSize()) {
            content()
            if (withNotifications) FluidNotificationHost(state = host, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    settle()
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun texts(): String = nodes(SemanticsMatcher("ogni nodo") { true }).mapNotNull {
    it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text }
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

  private fun started(): List<Intent> = generateSequence { shadowOf(compose.activity).nextStartedActivity }.toList()

  private fun noticeShown() = nodes(hasText(notice)).isNotEmpty()

  /** «Apri con…» di serie del menu del file, per un PDF che solo questa app apre. */
  private fun openWithFromFileMenu() {
    onlyThisAppOpensPdf()
    var actions: FluidViewerFileActions? = null
    page(withNotifications = withNotifications) {
      val files = rememberFluidViewerFiles(remember { listOf(FluidViewerFile(pdf, "Quaderno.pdf", "application/pdf")) })
      val current = files.fileActions(0)
      SideEffect { actions = current }
    }
    val openWith = actions?.openWith
    assertTrue("il menu del file ha «Apri con…»", openWith != null)
    compose.runOnUiThread { openWith!!.invoke() }
    settle()
  }

  private var withNotifications = true

  @Test fun `apri con del menu del file senza altre app - la notifica dell'engine`() {
    openWithFromFileMenu()
    waitFor("la notifica di vetro «$notice»") { noticeShown() }
    assertTrue("col nome del file", nodes(hasText("Quaderno.pdf")).isNotEmpty())
    assertNull("niente Toast di sistema", ShadowToast.getTextOfLatestToast())
    assertTrue("niente selettore vuoto", started().isEmpty())
  }

  @Test fun `apri nell'app predefinita del foglio di condivisione senza altre app - la notifica dell'engine`() {
    val previewSheet = SemanticsMatcher("il foglio della voce") {
      it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "nota")
    }
    val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")
    page {
      val files = rememberFluidViewerFiles(remember {
        listOf(FluidViewerFile(Uri.fromFile(archive), archive.name, null, archive.length()))
      })
      FluidViewerInfoProvider({ i ->
        files.document(i)?.let { FluidViewerInfo(it.file.info.copy(name = "Progetto.zip", kind = FluidFileKind.Archive)) }
      }) {
        FluidFileViewer(files.count, content = files::content, onBack = {})
      }
    }
    waitFor("la riga di nota.txt") { clickable(hasText("nota.txt", substring = true)) != null }
    tap(clickable(hasText("nota.txt", substring = true))!!)
    waitFor("la voce aperta nel foglio") {
      nodes(hasText("La voce nota.txt", substring = true) and hasAnyAncestor(previewSheet)).isNotEmpty()
    }
    val share = hasContentDescription("Condividi") and hasAnyAncestor(previewSheet)
    waitFor("condividi nel foglio della voce") { clickable(share) != null }
    tap(clickable(share)!!)
    waitFor("il foglio di condivisione") { nodes(shareSheet).isNotEmpty() }
    val row = hasText("Apri nell'app predefinita") and hasAnyAncestor(shareSheet)
    waitFor("la riga «Apri nell'app predefinita»") { clickable(row) != null }
    tap(clickable(row)!!)
    waitFor("la notifica di vetro «$notice»") { noticeShown() }
    assertNull("niente Toast di sistema", ShadowToast.getTextOfLatestToast())
    assertTrue("niente intent a vuoto: ${started().map { it.action }}", started().none { it.action == Intent.ACTION_VIEW })
  }

  @Test fun `senza la notifica montata dall'app - il ripiego e' il Toast`() {
    withNotifications = false
    openWithFromFileMenu()
    assertEquals(notice, ShadowToast.getTextOfLatestToast())
    assertEquals("nessuna card", false, noticeShown())
    assertTrue(started().isEmpty())
  }
}
