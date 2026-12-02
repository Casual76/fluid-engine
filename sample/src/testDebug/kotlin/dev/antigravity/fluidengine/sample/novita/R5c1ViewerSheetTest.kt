package dev.antigravity.fluidengine.sample.novita

import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.time.Duration

/**
 * R5 · C1 (`review/R5/w2`): il visore nel foglio.
 *
 * - **W2-S1** · Un'app che ha il suo «Condividi» (a `rememberFluidViewerFiles(share = …)` o nella barra) lo ritrova nel
 *   tasto in alto a destra del foglio. Prima il foglio apriva sempre il foglio di condivisione dell'engine col file di
 *   partenza, e il comando dell'app (una copia senza posizione, un file preparato) restava inutilizzato. Senza un
 *   «Condividi» dell'app resta il foglio dell'engine, con «Apri nell'app predefinita».
 * - **Opus 9** · TalkBack chiama il foglio col nome del file, non «File»; e il nome che arriva non rifà il visore nei
 *   fotogrammi della salita (la nascita di F8.27b resta com'era).
 * - **Opus 10** · Un documento di una pagina non ha la capsula «1 di 1» (scelta di Alessio: sparisce); con più pagine c'è.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R5c1ViewerSheetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    // Sul JVM di Windows il FileProvider vero non trova le sue radici: un Uri finto per ogni copia del foglio.
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://dev.antigravity.fluidengine.prova/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidShareFiles.overrideUrisForTesting(null)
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

  private fun clickable(matcher: SemanticsMatcher): SemanticsNode? =
    compose.onAllNodes(matcher and hasClickAction()).fetchSemanticsNodes().firstOrNull()

  private fun tap(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
  }

  private fun pane(title: String) = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)

  /** Il foglio del visore: «File» prima di R5, col nome del file da R5 (Opus 9). */
  private val viewerSheet = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "Giornale")
  }

  // ---- W2-S1 · il «Condividi» dell'app ---------------------------------------------------------------------------

  private val giornale: File by lazy {
    File(compose.activity.filesDir, "r5-c1/Giornale.txt").apply {
      parentFile!!.mkdirs()
      writeText((1..40).joinToString("\n") { "Riga $it del giornale di bordo" })
    }
  }

  /** Il giornale nel foglio, coi file del visore, col «Condividi» dell'app passato a [share] e quello della barra [barShare]. */
  private fun showJournal(share: (() -> Unit)?, barShare: (() -> Unit)?) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            var opened by remember { mutableStateOf(true) }
            if (opened) {
              val files = rememberFluidViewerFiles(
                remember { listOf(FluidViewerFile(Uri.fromFile(giornale), giornale.name, "text/plain", giornale.length())) },
                share = share?.let { s -> { _: FluidViewerFile -> s() } },
              )
              FluidViewerInfoProvider(info = { i -> files.document(i)?.let { FluidViewerInfo(it.file.info) } }) {
                FluidFileViewer(
                  count = files.count,
                  content = files::content,
                  fileActions = { i -> files.fileActions(i) },
                  toolbar = {
                    if (barShare != null) button("app.condividi", FluidIcons.IosShare, "Condividi", barShare,
                      placement = FluidToolbarPlacement.BottomBar)
                  },
                  onDismissRequest = { opened = false },
                )
              }
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    settle()
    waitFor("il giornale nel foglio") { nodes(hasText("Riga 1 del", substring = true) and hasAnyAncestor(viewerSheet)).isNotEmpty() }
  }

  private fun tapSheetShare() {
    val share = hasContentDescription("Condividi") and hasAnyAncestor(viewerSheet)
    waitFor("condividi in alto a destra nel foglio") { clickable(share) != null }
    tap(clickable(share)!!)
    // Il foglio di condivisione dell'engine, se si apre, ci mette un attimo.
    repeat(20) { settle(); Thread.sleep(10) }
  }

  @Test fun `W2-S1 · il condividi dato a rememberFluidViewerFiles e' quello del tasto del foglio`() {
    var shared = 0
    showJournal(share = { shared++ }, barShare = null)
    tapSheetShare()
    assertEquals("il comando dell'app ha ricevuto il file (${texts()})", 1, shared)
    assertTrue("niente foglio di condivisione dell'engine", nodes(pane("Condividi")).isEmpty())
  }

  @Test fun `W2-S1 · il condividi della barra dell'app e' quello del tasto del foglio`() {
    var shared = 0
    showJournal(share = null, barShare = { shared++ })
    tapSheetShare()
    assertEquals("il comando della barra dell'app (${texts()})", 1, shared)
    assertTrue("niente foglio di condivisione dell'engine", nodes(pane("Condividi")).isEmpty())
  }

  @Test fun `W2-S1 · senza un condividi dell'app resta il foglio di condivisione dell'engine`() {
    showJournal(share = null, barShare = null)
    tapSheetShare()
    waitFor("il foglio di condivisione dell'engine") { nodes(pane("Condividi")).isNotEmpty() }
    waitFor("con «Apri nell'app predefinita»") {
      nodes(hasText("Apri nell'app predefinita") and hasAnyAncestor(pane("Condividi"))).isNotEmpty()
    }
    assertTrue("col nome del file", nodes(hasText("Giornale.txt") and hasAnyAncestor(pane("Condividi"))).isNotEmpty())
  }

  // ---- Opus 9 · il nome del foglio per TalkBack, senza rifare il visore nella salita ------------------------------

  private class Counts {
    var born = 0
    var gone = 0
    var measured = 0
  }

  @Composable
  private fun CountingPhoto(c: Counts) {
    remember {
      object : RememberObserver {
        override fun onRemembered() { c.born++ }
        override fun onForgotten() { c.gone++ }
        override fun onAbandoned() = Unit
      }
    }
    Box(Modifier.fillMaxSize().layout { measurable, constraints ->
      c.measured++
      val placeable = measurable.measure(constraints)
      layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }.background(Color(0xFF2B3A55)))
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  @Test fun `Opus 9 · il foglio si chiama col nome del file e il nome non rifa' il visore nella salita`() {
    val counts = Counts()
    val open = mutableStateOf(false)
    lateinit var view: View
    val photo = FluidViewerContent.Image(aspectRatio = 1.5f) { CountingPhoto(counts) }
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background)) {
              Text("La pagina sotto il foglio")
            }
            if (open.value) {
              FluidViewerInfoProvider(info = { FluidViewerInfo(FluidFileInfo("Lancio.jpg", "image/jpeg")) }) {
                FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open.value = false })
              }
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    advance(600)
    compose.runOnUiThread { open.value = true }
    Snapshot.sendApplyNotifications()
    val measures = (0 until 24).map {
      advance(16)
      counts.measured
    }
    val composed = measures.indexOfFirst { it > 0 }
    val table = "misure per fotogramma: $measures; nato ${counts.born}, morto ${counts.gone}"
    assertTrue("il visore si compone: $table", composed >= 0)
    assertTrue("TalkBack: il foglio si chiama «Lancio» (${texts()})", nodes(pane("Lancio")).isNotEmpty())
    assertTrue("e non più «File»", nodes(pane("File")).isEmpty())
    assertEquals("il visore nasce una volta sola: $table", 1, counts.born)
    assertEquals("e non muore nella salita: $table", 0, counts.gone)
    assertTrue("i fotogrammi della salita non rimisurano il visore: $table",
      measures.drop(composed + 1).all { it == measures[composed] })
    assertTrue("il foglio sta nello schermo: ${view.height}", view.height > 0)
  }

  // ---- Opus 10 · la capsula «1 di 1» ------------------------------------------------------------------------------

  private class Paper(override val count: Int) : FluidPageSource {
    override suspend fun size(index: Int) = IntSize(600, 800)
    override suspend fun render(index: Int, target: IntSize) =
      ImageBitmap(target.width.coerceAtLeast(1), target.height.coerceAtLeast(1))
  }

  /** Una cattura della finestra (PixelCopy) in `build/reports/r5-c1`: «prima» dalla prova rossa, «dopo» dalla verde. */
  private fun capture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    try {
      var status = android.view.PixelCopy.ERROR_UNKNOWN
      compose.runOnIdle {
        android.view.PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { status = it },
          android.os.Handler(android.os.Looper.getMainLooper()))
      }
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (status == android.view.PixelCopy.SUCCESS) {
        val file = File("build/reports/r5-c1", "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
      }
    } finally {
      bitmap.recycle()
    }
  }

  private fun capsuleWith(pages: Int, dark: Boolean = false): Boolean {
    compose.setContent {
      FluidTheme(settings = remember {
        EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
      }) {
        val source = remember { Paper(pages) }
        FluidViewerInfoProvider(info = { FluidViewerInfo(FluidFileInfo("preventivo.pdf", "application/pdf", kind = FluidFileKind.Pdf)) }) {
          FluidFileViewer(1, content = { FluidViewerContent.Pages(source) }, onBack = {})
        }
      }
    }
    settle()
    waitFor("il documento di $pages pagine") { nodes(hasText("preventivo", substring = true)).isNotEmpty() }
    repeat(10) { settle(); Thread.sleep(10) }
    return clickable(hasContentDescription("Miniature delle pagine")) != null
  }

  @Test fun `Opus 10 · un PDF di una pagina non ha la capsula 1 di 1`() {
    val shown = capsuleWith(1)
    assertTrue("una pagina: niente capsula (${texts()})", !shown)
  }

  @Test fun `Opus 10 · cattura del PDF di una pagina in chiaro`() {
    capsuleWith(1)
    capture("pdf-una-pagina-chiaro")
  }

  @Test fun `Opus 10 · cattura del PDF di una pagina in scuro`() {
    capsuleWith(1, dark = true)
    capture("pdf-una-pagina-scuro")
  }

  // ---- Opus 10, la risposta di Alessio del 29/11 · «•••» di un documento di una pagina --------------------------------

  /** Apre «•••» del documento di [pages] pagine e dà i testi che si vedono, con le voci del menu. */
  private fun typeMenuWith(pages: Int, dark: Boolean = false): Set<String> {
    capsuleWith(pages, dark)
    val more = hasContentDescription("Altro")
    waitFor("«•••» del documento") { clickable(more) != null }
    tap(clickable(more)!!)
    waitFor("il menu di «•••»") {
      nodes(hasText("Nascondi controlli") or hasText("Vai a pagina…") or hasText("Adatta alla larghezza")).isNotEmpty()
    }
    repeat(10) { settle(); Thread.sleep(10) }
    return nodes(SemanticsMatcher("ogni nodo") { true })
      .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text } }.toSet()
  }

  @Test fun `Opus 10 · in un PDF di una pagina tre puntini non ha Vai a pagina né Miniature`() {
    val shown = typeMenuWith(1)
    assertTrue("niente «Vai a pagina…»: $shown", "Vai a pagina…" !in shown)
    assertTrue("niente «Miniature»: $shown", "Miniature" !in shown)
    assertTrue("resta la voce di ogni pagina, «Nascondi controlli»: $shown", "Nascondi controlli" in shown)
  }

  @Test fun `Opus 10 · in un PDF di tre pagine tre puntini ha Vai a pagina e Miniature`() {
    val shown = typeMenuWith(3)
    assertTrue("«Vai a pagina…»: $shown", "Vai a pagina…" in shown)
    assertTrue("«Miniature»: $shown", "Miniature" in shown)
  }

  @Test fun `Opus 10 · cattura di tre puntini di un PDF di una pagina in chiaro`() {
    typeMenuWith(1)
    capture("pdf-una-pagina-menu-chiaro")
  }

  @Test fun `Opus 10 · cattura di tre puntini di un PDF di una pagina in scuro`() {
    typeMenuWith(1, dark = true)
    capture("pdf-una-pagina-menu-scuro")
  }

  @Test fun `Opus 10 · un PDF di tre pagine ha la capsula`() {
    val shown = capsuleWith(3)
    assertTrue("tre pagine: la capsula «1 di 3» (${texts()})", shown)
  }
}
