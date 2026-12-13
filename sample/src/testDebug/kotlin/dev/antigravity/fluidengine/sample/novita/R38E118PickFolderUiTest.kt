package dev.antigravity.fluidengine.sample.novita

import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.files.FluidFileBrowser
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
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * R38 · E-118 · Prova UI dello sfoglia-file in modalità «scegli una cartella» (`pickFolder = true`):
 * si naviga nelle cartelle, i file non si scelgono né aprono il visore, e il tasto «Scegli questa cartella» consegna
 * la cartella corrente a `onPick` (anche se vuota).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R38E118PickFolderUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger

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

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
  private fun hasWords(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
  private fun center(tag: String): Offset = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center

  private fun tap(tag: String) {
    val at = center(tag)
    finger.down(at)
    advance(48)
    finger.up(at)
    advance(32)
  }

  private class TreeSource : FluidFileSource {
    override val id = "archivio"
    override val title = "Archivio"
    val subFolder = FluidFileItem("Documenti", "Documenti", isFolder = true, childCount = 1)
    val emptyFolder = FluidFileItem("Documenti/Vuota", "Vuota", isFolder = true, childCount = 0)
    val sampleFile = FluidFileItem("f1", "preventivo.pdf", mimeType = "application/pdf", sizeBytes = 2048,
      uri = Uri.parse("content://archivio/f1"))

    override suspend fun list(query: FluidFileQuery): FluidFilePage = when (query.folder) {
      null -> FluidFilePage(listOf(subFolder, sampleFile))
      "Documenti" -> FluidFilePage(listOf(emptyFolder))
      else -> FluidFilePage(emptyList())
    }
  }

  @Test fun `pickFolder naviga nelle sottocartelle, ignora i file e consegna la cartella corrente`() {
    val source = TreeSource()
    var picked: List<FluidFileItem>? = null
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidFileBrowser(
              state = rememberFluidFileBrowserState(),
              sources = listOf(source),
              locations = null,
              recents = null,
              onPick = { picked = it },
              pickFolder = true,
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)

    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    advance(700)
    waitFor("cartella aperta con Scegli questa cartella") {
      has(FluidFileBrowserTags.item("Documenti")) && has(FluidFileBrowserTags.PickFolder)
    }
    assertTrue(hasWords("Scegli questa cartella"))

    // Toccare un file non sceglie il file né apre il visore.
    tap(FluidFileBrowserTags.item("f1"))
    advance(300)
    assertNull("in pickFolder un file non si sceglie", picked)
    assertTrue(has(FluidFileBrowserTags.PickFolder))

    // Entra nella sottocartella Documenti -> poi nella cartella Vuota -> sceglie Vuota.
    tap(FluidFileBrowserTags.item("Documenti"))
    advance(900)
    waitFor("sottocartella Documenti") { has(FluidFileBrowserTags.item("Documenti/Vuota")) }
    tap(FluidFileBrowserTags.item("Documenti/Vuota"))
    advance(900)
    waitFor("cartella vuota") { hasWords("Cartella vuota") && has(FluidFileBrowserTags.PickFolder) }
    tap(FluidFileBrowserTags.PickFolder)
    waitFor("cartella scelta") { picked != null }

    val chosen = picked!!.single()
    assertTrue(chosen.isFolder)
    assertEquals("Documenti/Vuota", chosen.id)
    assertEquals("Vuota", chosen.name)
    shadowOf(Looper.getMainLooper()).idle()
  }

  @Test fun `di serie pickFolder e' falso e il tasto Scegli questa cartella non compare`() {
    val source = TreeSource()
    var picked: List<FluidFileItem>? = null
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidFileBrowser(
          state = rememberFluidFileBrowserState(),
          sources = listOf(source),
          locations = null,
          recents = null,
          onPick = { picked = it },
        )
      }
    }
    advance(600)
    finger = MaterialFinger(view)

    waitFor("la pagina Sfoglia") { has(FluidFileBrowserTags.location(source.id)) }
    tap(FluidFileBrowserTags.location(source.id))
    advance(700)
    waitFor("file visibile") { has(FluidFileBrowserTags.item("f1")) }
    assertFalse("di serie niente Scegli questa cartella", has(FluidFileBrowserTags.PickFolder))

    tap(FluidFileBrowserTags.item("f1"))
    waitFor("file scelto") { picked != null }
    assertEquals("f1", picked!!.single().id)
    shadowOf(Looper.getMainLooper()).idle()
  }
}
