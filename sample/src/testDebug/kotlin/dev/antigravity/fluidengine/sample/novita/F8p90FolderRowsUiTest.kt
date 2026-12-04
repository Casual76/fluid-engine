package dev.antigravity.fluidengine.sample.novita

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.files.FluidFileBrowser
import dev.antigravity.fluidengine.files.FluidFileBrowserState
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileFolderState
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFileLayout
import dev.antigravity.fluidengine.files.FluidFilePage
import dev.antigravity.fluidengine.files.FluidFileQuery
import dev.antigravity.fluidengine.files.FluidFileSource
import dev.antigravity.fluidengine.files.rememberFluidFileBrowserState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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

/**
 * F8.90 (E-62 di Pampa Archive) · Nello sfoglia-file vero, a metà di una cartella lunga e con due elementi scelti,
 * cambiare delle voci già arrivate ([FluidFileFolderState.updateItems]) non muove la lista e non tocca la selezione: le
 * righe (e le tessere) restano dove sono, con i dati nuovi, e la sorgente non viene richiamata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class F8p90FolderRowsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidFileBrowserState

  private inner class Source : FluidFileSource {
    override val id = "nas"
    override val title = "NAS di prova"
    override val sorts = true
    var queries = 0

    fun item(i: Int) = FluidFileItem("f$i", "Nota %04d.txt".format(i), sizeBytes = 1_000L + i,
      uri = Uri.fromFile(File(compose.activity.cacheDir, "scaduto/$i.txt")))

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      queries++
      val start = query.cursor?.toInt() ?: 0
      val end = minOf(start + 200, 600)
      return FluidFilePage((start until end).map(::item), next = if (end < 600) end.toString() else null)
    }
  }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(500) {
      if (condition()) return
      advance(32)
      Thread.sleep(4)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun click(tag: String) {
    compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    advance(400)
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun selectedOf(tag: String): Boolean? =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)

  private fun descriptionOf(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode()
    .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

  private fun check(layout: FluidFileLayout) {
    val source = Source()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            state = rememberFluidFileBrowserState(layout = layout)
            FluidFileBrowser(state = state, sources = listOf(source), locations = null, recents = null)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location("nas")) }
    click(FluidFileBrowserTags.location("nas"))
    waitFor("la cartella") { has(FluidFileBrowserTags.item("f0")) }
    advance(900)
    val folder: FluidFileFolderState = state.openedFolder("nas", null)!!
    waitFor("tutte le pagine") {
      if (!folder.complete) compose.runOnUiThread { folder.loadMore() }
      folder.complete
    }
    compose.runOnUiThread { folder.listState.requestScrollToItem(if (layout == FluidFileLayout.List) 300 else 100, 25) }
    advance(900)

    compose.onNode(hasContentDescription("Altro"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    advance(600)
    compose.onNode(hasText("Seleziona")).performSemanticsAction(SemanticsActions.OnClick)
    advance(900)

    // Gli elementi interi a metà schermo: due si scelgono.
    val middle = compose.activity.resources.displayMetrics.heightPixels
    val shown = folder.items.filter { has(FluidFileBrowserTags.item(it.id)) }
      .filter { bounds(FluidFileBrowserTags.item(it.id)).let { b -> b.top > middle * 0.25f && b.bottom < middle * 0.75f } }
    assertTrue("a metà schermo ci sono almeno tre elementi: ${shown.size}", shown.size >= 3)
    val (first, second, third) = shown
    click(FluidFileBrowserTags.item(first.id))
    click(FluidFileBrowserTags.item(second.id))
    advance(600)
    assertEquals(true, selectedOf(FluidFileBrowserTags.item(first.id)))
    assertEquals(true, selectedOf(FluidFileBrowserTags.item(second.id)))
    assertEquals(false, selectedOf(FluidFileBrowserTags.item(third.id)))

    val index = folder.listState.firstVisibleItemIndex
    val offset = folder.listState.firstVisibleItemScrollOffset
    assertTrue("la lista è a metà: $index", index > 50)
    val places = shown.associate { it.id to bounds(FluidFileBrowserTags.item(it.id)) }
    val queries = source.queries

    // Tre voci cambiate: una scelta, una no, e una fuori vista in cima alla cartella. Il nome nuovo, lungo quanto il
    // vecchio, serve solo a vedere che i dati sono arrivati: uno su due righe alzerebbe di suo la fila della griglia.
    fun renamed(item: FluidFileItem) = item.name.replace("Nota", "Noto")
    val fresh = listOf(first, third, folder.loadedItem("f0")!!).map {
      it.copy(name = renamed(it), uri = Uri.fromFile(File(compose.activity.cacheDir, "nuovo/${it.id}.txt")))
    }
    compose.runOnUiThread { assertEquals(3, folder.updateItems(fresh)) }
    advance(900)

    assertEquals(index, folder.listState.firstVisibleItemIndex)
    assertEquals(offset, folder.listState.firstVisibleItemScrollOffset)
    for ((id, before) in places) {
      val now = bounds(FluidFileBrowserTags.item(id))
      assertEquals("$id è al suo posto", before.top, now.top, 1f)
      assertEquals("$id è al suo posto", before.left, now.left, 1f)
    }
    assertEquals(true, selectedOf(FluidFileBrowserTags.item(first.id)))
    assertEquals(true, selectedOf(FluidFileBrowserTags.item(second.id)))
    assertEquals(false, selectedOf(FluidFileBrowserTags.item(third.id)))
    for (changed in listOf(first, third)) {
      val said = descriptionOf(FluidFileBrowserTags.item(changed.id))
      assertTrue(said, said.startsWith(renamed(changed)))
    }
    assertTrue(descriptionOf(FluidFileBrowserTags.item(second.id)).startsWith(second.name))
    assertEquals("la cartella non si rilegge", queries, source.queries)
    assertEquals(600, folder.loadedCount)
  }

  private fun hasWords(text: String) =
    compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test fun `visore - un indirizzo riemesso fa riaprire il file che si sta guardando`() {
    val dir = File(compose.activity.cacheDir, "f8p90-${System.nanoTime()}").apply { mkdirs() }
    val before = File(dir, "vecchio.txt").apply { writeText("Testo del primo indirizzo") }
    val after = File(dir, "nuovo.txt").apply { writeText("Testo riemesso dopo") }
    val source = object : FluidFileSource {
      override val id = "nas"
      override val title = "NAS di prova"
      override val sorts = true
      var queries = 0
      override suspend fun list(query: FluidFileQuery): FluidFilePage {
        queries++
        return FluidFilePage(listOf(FluidFileItem("appunti", "appunti.txt", sizeBytes = before.length(), uri = Uri.fromFile(before))))
      }
    }
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            state = rememberFluidFileBrowserState()
            FluidFileBrowser(state = state, sources = listOf(source), locations = null, recents = null)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location("nas")) }
    click(FluidFileBrowserTags.location("nas"))
    waitFor("la cartella") { has(FluidFileBrowserTags.item("appunti")) }
    advance(900)
    click(FluidFileBrowserTags.item("appunti"))
    waitFor("il testo del primo indirizzo nel visore") { hasWords("Testo del primo indirizzo") }
    advance(900)

    val folder = state.openedFolder("nas", null)!!
    compose.runOnUiThread { assertTrue(folder.updateItem(folder.loadedItem("appunti")!!.copy(uri = Uri.fromFile(after)))) }
    waitFor("il testo del nuovo indirizzo") { hasWords("Testo riemesso dopo") && !hasWords("Testo del primo indirizzo") }
    assertEquals(1, source.queries)
  }

  @Test fun `elenco - le righe cambiate restano al loro posto e la selezione resta`() = check(FluidFileLayout.List)

  @Test fun `griglia - le tessere cambiate restano al loro posto e la selezione resta`() = check(FluidFileLayout.Grid)
}
