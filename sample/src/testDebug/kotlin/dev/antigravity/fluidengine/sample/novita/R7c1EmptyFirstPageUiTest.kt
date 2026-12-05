package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.files.FluidFileBrowser
import dev.antigravity.fluidengine.files.FluidFileBrowserState
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFilePage
import dev.antigravity.fluidengine.files.FluidFileQuery
import dev.antigravity.fluidengine.files.FluidFileSource
import dev.antigravity.fluidengine.files.rememberFluidFileBrowserState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.IOException
import java.time.Duration
import java.util.Collections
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
 * R7-C1 (review R7, W1 difetto 5) · Lo sfoglia-file intero, col dito vero, davanti a una cartella la cui prima pagina arriva
 * **vuota ma con un seguito**. Prima la pagina dopo la chiedeva solo la riga «Caricamento» in fondo alla lista, che c'è
 * solo quando ci sono già righe: senza righe restava lo scheletro, per sempre. Ora la chiede lo stato della cartella.
 */
// La prova legge le parole italiane di serie dell'engine («Riprova»): Robolectric di serie è in en-US.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R7c1EmptyFirstPageUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var state: FluidFileBrowserState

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
    repeat(300) {
      if (condition()) return
      advance(32)
      Thread.sleep(2)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun hasWords(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun tapAt(at: Offset) {
    finger.down(at)
    advance(48)
    finger.up(at)
    advance(32)
  }

  private fun tap(tag: String) = tapAt(compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)

  private fun page(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)
  }

  private fun show(source: FluidFileSource) = page {
    state = rememberFluidFileBrowserState()
    FluidFileBrowser(state = state, sources = listOf(source), locations = null, recents = null)
  }

  /**
   * Un inventario che comincia con due pagine vuote (elementi tutti non leggibili), poi quattro note. Con [failOnce] la
   * terza pagina la prima volta non si legge: il NAS non risponde.
   */
  private class EmptyFirstSource(private val failOnce: Boolean = false) : FluidFileSource {
    override val id = "inventario"
    override val title = "Inventario"
    val cursors: MutableList<String?> = Collections.synchronizedList(mutableListOf())
    @Volatile private var failed = false

    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      cursors += query.cursor
      return when (query.cursor) {
        null -> FluidFilePage(emptyList(), next = "2")
        "2" -> FluidFilePage(emptyList(), next = "3")
        else -> {
          if (failOnce && !failed) {
            failed = true
            throw IOException("Il NAS non risponde")
          }
          FluidFilePage((0 until 4).map { FluidFileItem("n$it", "Nota $it.txt", mimeType = "text/plain", sizeBytes = 10L + it) })
        }
      }
    }
  }

  @Test fun `una prima pagina vuota con un seguito porta ai file`() {
    val source = EmptyFirstSource()
    show(source)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    try {
      waitFor("i file della terza pagina") { has(FluidFileBrowserTags.item("n0")) }
    } catch (stalled: AssertionError) {
      // Il segno della base (base-r28i): lo scheletro resta, dopo la sola prima pagina ([null]).
      throw AssertionError("la cartella è ferma su «Caricamento»: segni chiesti ${source.cursors}", stalled)
    }
    assertEquals(listOf(null, "2", "3"), source.cursors.toList())
    val folder = state.folder(source, null, source.title)
    assertEquals(4, folder.loadedCount)
    assertTrue(folder.complete)
  }

  @Test fun `un errore dopo una prima pagina vuota mostra Riprova e Riprova porta ai file`() {
    val source = EmptyFirstSource(failOnce = true)
    show(source)
    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    try {
      waitFor("l'errore con «Riprova»") { hasWords("Non riesco a leggere la cartella") }
    } catch (stalled: AssertionError) {
      throw AssertionError("la cartella è ferma su «Caricamento»: segni chiesti ${source.cursors}", stalled)
    }
    val folder = state.folder(source, null, source.title)
    assertEquals(listOf(null, "2", "3"), source.cursors.toList())
    assertTrue("L'errore è quello della terza pagina", folder.failure is IOException)
    // Il tasto è un FluidButton: nell'albero unito ha la scritta e il tocco.
    advance(400)
    val retry = compose.onAllNodes(hasText("Riprova") and hasClickAction()).fetchSemanticsNodes()
    assertEquals("Un tasto «Riprova»: $retry", 1, retry.size)
    tapAt(retry.single().boundsInRoot.center)
    try {
      waitFor("i file dopo «Riprova»") { has(FluidFileBrowserTags.item("n0")) }
    } catch (stalled: AssertionError) {
      throw AssertionError("dopo «Riprova»: segni chiesti ${source.cursors}, errore ${folder.failure}, " +
        "in lettura ${folder.loading}, arrivati ${folder.loadedCount}, tasto in ${retry.single().boundsInRoot}", stalled)
    }
    assertEquals(listOf(null, "2", "3", "3"), source.cursors.toList())
  }
}
