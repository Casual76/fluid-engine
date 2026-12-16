package dev.antigravity.fluidengine.sample.r39k

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidImageViewer
import dev.antigravity.fluidengine.ui.fluid.fluidZoomable
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagesPreset
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · A11-E24 (registro di Pampa Archive): «Ingrandisci» e «Riduci» stavano sul contenitore della foto, che diceva solo
 * lo stato dello zoom ed era grande quanto la finestra: TalkBack non ci si fermava, e **con TalkBack una foto e un PDF non
 * si ingrandivano**. Qui le azioni stanno su un nodo su cui TalkBack si ferma (le regole di [R39KTalkBack]), con un nome e
 * lo stato dello zoom, e ingrandiscono davvero: nel visore delle foto, nel visore dei file e nelle pagine dei documenti.
 */
// Le parole italiane di serie: Robolectric di serie è in en-US.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39A11E24ImageViewerPagesZoomTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher).fetchSemanticsNodes()

  private fun withAction(label: String) = SemanticsMatcher("ha l'azione «$label»") { node ->
    node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == label } == true
  }

  /** I nodi che hanno «Ingrandisci» o «Riduci» e si vedono nella finestra. */
  private fun zoomNodes(): List<SemanticsNode> = (nodes(withAction("Ingrandisci")) + nodes(withAction("Riduci")))
    .distinctBy { it.id }
    .filter { node ->
      val bounds = node.boundsInRoot
      bounds.width > 0f && bounds.height > 0f
    }

  private fun act(node: SemanticsNode, label: String) {
    val action = node.config[SemanticsActions.CustomActions].first { it.label == label }
    compose.runOnUiThread { assertTrue("l'azione «$label» non ha fatto niente", action.action()) }
    compose.waitForIdle()
  }

  private fun zoomPercent(): Int {
    val states = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
      .mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription)?.takeIf { s -> s.startsWith("Zoom ") } }
    assertEquals("un solo stato di zoom: $states", 1, states.size)
    return states.single().removePrefix("Zoom ").removeSuffix("%").toInt()
  }

  private fun showImageViewer(pageCount: Int) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            // Una foto più piccola della finestra: ingrandita a 2,5× ci sta ancora, e la sua misura non è tagliata.
            FluidImageViewer(visible = true, onDismissRequest = {}, pageCount = pageCount) { index ->
              Box(Modifier.size(120.dp).background(Color(0xFF3A6EA5)).testTag("page-$index"))
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Il nodo dello zoom della foto: uno solo, con un nome, su cui TalkBack si ferma, e con lo stato dello zoom. */
  private fun reachablePhoto(expectedName: String): SemanticsNode {
    val all = zoomNodes()
    assertEquals("un solo nodo con le azioni dello zoom: ${all.map(R39KTalkBack::describe)}", 1, all.size)
    val node = all.single()
    assertEquals("il nome del nodo dello zoom: ${R39KTalkBack.describe(node)}", expectedName, R39KTalkBack.name(node))
    assertTrue("TalkBack si deve fermare sul nodo dello zoom: ${R39KTalkBack.describe(node)}", node.isTalkBackStop())
    assertTrue("lo stato dello zoom sul nodo: ${R39KTalkBack.describe(node)}",
      node.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Zoom ") == true)
    return node
  }

  @Test fun `foto del visore - nodo raggiungibile col nome e le azioni ingrandiscono davvero`() {
    showImageViewer(pageCount = 2)
    val before = compose.onNodeWithTag("page-0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val photo = reachablePhoto("Foto 1 di 2")
    assertEquals(100, zoomPercent())

    act(photo, "Ingrandisci")
    assertEquals(250, zoomPercent())
    val zoomed = compose.onNodeWithTag("page-0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("la foto si è ingrandita davvero: $before → $zoomed", zoomed.width > before.width * 2f)
    // Ingrandita, il nodo resta raggiungibile (anche se la foto ora copre la finestra) e sa ridurre.
    val again = reachablePhoto("Foto 1 di 2")
    act(again, "Riduci")
    assertEquals(100, zoomPercent())
    val back = compose.onNodeWithTag("page-0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals(before.width, back.width, 1f)
  }

  @Test fun `foto sola del visore - il nome e Foto`() {
    showImageViewer(pageCount = 1)
    reachablePhoto("Foto")
  }

  @Test fun `foto del visore dei file - nodo raggiungibile col nome e le azioni ingrandiscono`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val photo = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF3A6EA5))) } }
        FluidFileViewer(count = 1, content = { photo })
      }
    }
    compose.waitForIdle()
    val photo = reachablePhoto("Foto")
    assertEquals(100, zoomPercent())
    act(photo, "Ingrandisci")
    assertEquals(250, zoomPercent())
    act(reachablePhoto("Foto"), "Riduci")
    assertEquals(100, zoomPercent())
  }

  @Test fun `il nome della foto a tutto schermo non nasconde le azioni dello zoom`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val photo = remember {
          FluidViewerContent.Image(0.65f) {
            Box(Modifier.fillMaxSize().semantics { contentDescription = "Lago al tramonto" })
          }
        }
        FluidFileViewer(count = 1, content = { photo })
      }
    }
    compose.waitForIdle()
    act(reachablePhoto("Foto"), "Ingrandisci")
    assertEquals(250, zoomPercent())
    compose.onAllNodesWithContentDescription("Lago al tramonto").fetchSemanticsNodes().single()
    val node = reachablePhoto("Foto")
    assertTrue("Lo zoom ha una foglia propria", node.children.isEmpty())
    act(node, "Riduci")
    assertEquals(100, zoomPercent())
  }

  @Test fun `pagine di un documento - la pagina ha il nome, le azioni e lo zoom cambia`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val document = remember {
          FluidViewerContent.Pages(object : FluidPageSource {
            override val count = 3
            override suspend fun size(index: Int) = IntSize(612, 792)
            override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width, target.height)
          })
        }
        FluidFileViewer(1, content = { document }, renderContent = { _, visible -> FluidPagesPreset(document, visible) })
      }
    }
    compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Pagina 1 di 3").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()

    fun page(): SemanticsNode {
      val candidates = compose.onAllNodesWithContentDescription("Pagina 1 di 3").fetchSemanticsNodes()
      return candidates.firstOrNull { R39KTalkBack.actions(it).isNotEmpty() }
        ?: throw AssertionError("la pagina 1 non ha le azioni dello zoom: ${candidates.map(R39KTalkBack::describe)}")
    }

    val first = page()
    assertTrue("TalkBack si ferma sulla pagina: ${R39KTalkBack.describe(first)}", first.isTalkBackStop())
    assertEquals(listOf("Ingrandisci"), R39KTalkBack.actions(first))
    assertEquals(100, zoomPercent())

    act(first, "Ingrandisci")
    val zoomed = zoomPercent()
    assertTrue("lo zoom è salito: $zoomed%", zoomed > 100)
    val bigger = page()
    assertTrue("ingrandita, la pagina sa ridurre: ${R39KTalkBack.describe(bigger)}", "Riduci" in R39KTalkBack.actions(bigger))
    // Lo stato dello zoom si sente sulla pagina: è la seconda parte del nome, solo mentre è ingrandita.
    assertEquals("Pagina 1 di 3, Zoom $zoomed%", R39KTalkBack.name(bigger))

    act(bigger, "Riduci")
    assertEquals(100, zoomPercent())
    assertEquals("Pagina 1 di 3", R39KTalkBack.name(page()))
  }

  @Test fun `il nome della pagina lo puo dare l'app, e fluidZoomable ha il suo`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidImageViewer(
              visible = true, onDismissRequest = {}, pageCount = 3,
              pageDescription = { index, _ -> "IMG_00${index + 1}.jpg" },
            ) { index -> Box(Modifier.fillMaxSize().testTag("page-$index")) }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    val photo = reachablePhoto("IMG_001.jpg")
    act(photo, "Ingrandisci")
    assertEquals(250, zoomPercent())
  }

  @Test fun `fluidZoomable col nome - un nodo solo con nome, stato e azioni`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val zoom = dev.antigravity.fluidengine.ui.fluid.rememberFluidZoomState()
        Box(Modifier.fillMaxSize()) {
          Box(
            Modifier.align(androidx.compose.ui.Alignment.Center).fillMaxSize(0.6f)
              .fluidZoomable(zoom, contentDescription = "Mappa del parco").testTag("zoomable"),
          )
        }
      }
    }
    compose.waitForIdle()
    val node = reachablePhoto("Mappa del parco")
    assertEquals("zoomable", node.config.getOrNull(SemanticsProperties.TestTag))
    act(node, "Ingrandisci")
    assertEquals(250, zoomPercent())
  }

  @Test fun `fluidZoomable senza nome resta come prima`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val zoom = dev.antigravity.fluidengine.ui.fluid.rememberFluidZoomState()
        Box(Modifier.fillMaxSize().fluidZoomable(zoom).testTag("zoomable"))
      }
    }
    compose.waitForIdle()
    val node = compose.onNodeWithTag("zoomable").fetchSemanticsNode()
    assertEquals("", R39KTalkBack.name(node))
    assertEquals("Zoom 100%", node.config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(listOf("Ingrandisci", "Riduci"), R39KTalkBack.actions(node))
  }
}
