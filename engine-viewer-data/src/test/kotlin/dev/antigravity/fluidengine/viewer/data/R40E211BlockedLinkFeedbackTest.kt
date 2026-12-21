package dev.antigravity.fluidengine.viewer.data

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * R40 · E-211 (`engine-viewer-data`) · Quando un link con schema bloccato (`intent:`, `javascript:`, ecc.) viene
 * scartato in [DataMarkdownPage], [DataEpubPage] o [DataMailPage], l'URL bloccato non passa mai a `openLink` e viene
 * mostrato un feedback coerente dell'engine («Questo collegamento non si può aprire» / «This link cannot be opened»).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h820dp-xhdpi")
class R40E211BlockedLinkFeedbackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val toClose = mutableListOf<FluidViewerDocument>()

  @After fun tearDown() {
    toClose.forEach { runCatching { it.close() } }
    toClose.clear()
    FluidViewerRegistry.install(FluidDataFamily())
    ShadowToast.reset()
  }

  private fun writeMinimalEpub(file: File) {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
      fun put(name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
      }
      put(
        "META-INF/container.xml",
        """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
      )
      put(
        "OEBPS/content.opf",
        """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Libro di prova</dc:title></metadata><manifest><item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
      )
      put("OEBPS/ch1.xhtml", """<!DOCTYPE html><html><body><p>Capitolo 1</p></body></html>""")
      put("OEBPS/ch2.xhtml", """<!DOCTYPE html><html><body><p>Capitolo 2</p></body></html>""")
    }
    file.writeBytes(out.toByteArray())
  }

  private fun mountWithNotificationHost(
    document: FluidViewerDocument,
  ): FluidNotificationHostState {
    lateinit var host: FluidNotificationHostState
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        host = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalFluidNotificationHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidFileViewer(count = 1, content = { document.content }, onBack = {})
            FluidNotificationHost(state = host)
          }
        }
      }
    }
    compose.waitForIdle()
    return host
  }

  @Test fun `markdown mostra avviso italiano su link bloccato e non chiama openLink`() {
    val opened = mutableListOf<String>()
    FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(openLink = { opened += it })))
    val context = RuntimeEnvironment.getApplication()
    val file = File(context.cacheDir, "e211-it.md").apply {
      writeText("[Link bloccato](intent://scan/#Intent;end)\n\n[Link JS](javascript:alert(1))\n\n[Link ok](https://example.org)\n")
    }
    val document = runBlocking { FluidViewerRegistry.open(context, FluidViewerSource.of(file)) }.also { toClose += it }
    mountWithNotificationHost(document)

    compose.waitUntil(10_000) {
      compose.onAllNodes(hasText("Link bloccato", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNode(hasText("Link bloccato", substring = true), useUnmergedTree = true).performClick()
    compose.waitForIdle()

    assertTrue("l'URL bloccato intent: non deve arrivare a openLink: $opened", opened.isEmpty())
    assertTrue(
      "deve mostrare l'avviso 'Questo collegamento non si può aprire'",
      compose.onAllNodes(hasText("Questo collegamento non si può aprire"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty(),
    )

    // Anche javascript: viene bloccato senza passare a openLink.
    compose.onNode(hasText("Link JS", substring = true), useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertTrue("l'URL javascript: non deve arrivare a openLink: $opened", opened.isEmpty())

    // Un link consentito continua ad arrivare a openLink.
    compose.onNode(hasText("Link ok", substring = true), useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(listOf("https://example.org"), opened)
  }

  @Test @Config(qualifiers = "en-rUS-w400dp-h820dp-xhdpi")
  fun `markdown mostra avviso inglese su link bloccato anche via Toast senza host`() {
    val opened = mutableListOf<String>()
    FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(openLink = { opened += it })))
    val context = RuntimeEnvironment.getApplication()
    val file = File(context.cacheDir, "e211-en.md").apply {
      writeText("[Blocked](javascript:alert(1))\n")
    }
    val document = runBlocking { FluidViewerRegistry.open(context, FluidViewerSource.of(file)) }.also { toClose += it }
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        FluidFileViewer(count = 1, content = { document.content }, onBack = {})
      }
    }
    compose.waitUntil(10_000) {
      compose.onAllNodes(hasText("Blocked", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNode(hasText("Blocked", substring = true), useUnmergedTree = true).performClick()
    compose.waitForIdle()

    assertTrue("openLink non chiamato", opened.isEmpty())
    assertEquals("This link cannot be opened", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `epub mostra avviso su link con schema bloccato, naviga i capitoli locali e non chiama openLink`() {
    val context = RuntimeEnvironment.getApplication()
    val file = File(context.cacheDir, "e211.epub").also(::writeMinimalEpub)
    val zip = DataZip(FileChannel.open(file.toPath(), StandardOpenOption.READ))
    try {
      val book = DataEpub.read(zip)
      val opened = mutableListOf<String>()
      var navigatedChapter = 0
      var openExternal: ((String) -> Unit)? = null

      compose.setContent {
        FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
          val host = rememberFluidNotificationHostState()
          CompositionLocalProvider(LocalFluidNotificationHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              openExternal = rememberDataLinkOpener(FluidDataSettings(openLink = { opened += it }))
              FluidNotificationHost(state = host)
            }
          }
        }
      }
      compose.waitForIdle()

      // Link locale a un altro capitolo: cambia capitolo senza avvisi né openLink.
      compose.runOnIdle {
        handleEpubLink("https://libro.invalid/OEBPS/ch2.xhtml", book, { navigatedChapter = it }, openExternal!!)
      }
      assertEquals(1, navigatedChapter)
      assertTrue(opened.isEmpty())

      // Link bloccato (intent:, javascript:): non chiama openLink e mostra l'avviso dell'engine.
      compose.runOnIdle {
        handleEpubLink("intent://scan/#Intent;end", book, { navigatedChapter = it }, openExternal!!)
        handleEpubLink("javascript:alert(1)", book, { navigatedChapter = it }, openExternal!!)
      }
      compose.waitForIdle()
      assertTrue("l'URL bloccato nell'EPUB non deve arrivare a openLink: $opened", opened.isEmpty())
      assertTrue(
        "EPUB deve mostrare l'avviso 'Questo collegamento non si può aprire'",
        compose.onAllNodes(hasText("Questo collegamento non si può aprire"), useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty(),
      )

      // Link esterno consentito: arriva a openLink.
      compose.runOnIdle {
        handleEpubLink("https://example.org", book, { navigatedChapter = it }, openExternal!!)
      }
      assertEquals(listOf("https://example.org"), opened)
    } finally {
      zip.close()
    }
  }

  @Test fun `mail mostra avviso italiano su link con schema bloccato e non chiama openLink`() {
    val opened = mutableListOf<String>()
    var openItalian: ((String) -> Unit)? = null

    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        val host = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalFluidNotificationHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            openItalian = rememberDataLinkOpener(FluidDataSettings(openLink = { opened += it }, strings = FluidDataStrings()))
            FluidNotificationHost(state = host)
          }
        }
      }
    }
    compose.waitForIdle()

    compose.runOnIdle {
      handleMailLink("javascript:alert(1)", openItalian!!)
      handleMailLink("file:///etc/passwd", openItalian!!)
    }
    compose.waitForIdle()
    assertTrue("gli URL bloccati nella mail non devono arrivare a openLink: $opened", opened.isEmpty())
    assertTrue(
      "Mail (it) deve mostrare l'avviso 'Questo collegamento non si può aprire'",
      compose.onAllNodes(hasText("Questo collegamento non si può aprire"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty(),
    )

    compose.runOnIdle {
      handleMailLink("mailto:info@example.org", openItalian!!)
    }
    assertEquals(listOf("mailto:info@example.org"), opened)
  }

  @Test fun `mail mostra avviso inglese su link con schema bloccato e non chiama openLink`() {
    val opened = mutableListOf<String>()
    var openEnglish: ((String) -> Unit)? = null

    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        val host = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalFluidNotificationHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            openEnglish = rememberDataLinkOpener(FluidDataSettings(openLink = { opened += it }, strings = FluidDataStrings.english()))
            FluidNotificationHost(state = host)
          }
        }
      }
    }
    compose.waitForIdle()

    compose.runOnIdle {
      handleMailLink("intent://scan/#Intent;end", openEnglish!!)
    }
    compose.waitForIdle()
    assertTrue("l'URL bloccato nella mail (en) non deve arrivare a openLink: $opened", opened.isEmpty())
    assertTrue(
      "Mail (en) deve mostrare l'avviso 'This link cannot be opened'",
      compose.onAllNodes(hasText("This link cannot be opened"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty(),
    )
  }
}
