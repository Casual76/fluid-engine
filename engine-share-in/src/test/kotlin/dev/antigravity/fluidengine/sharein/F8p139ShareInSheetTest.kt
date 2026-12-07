package dev.antigravity.fluidengine.sharein

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w600dp-h900dp-xhdpi")
class F8p139ShareInSheetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val source = FluidIncomingFile(Uri.parse("content://share.example/document"), "application/pdf", "nota.pdf", 10_240L)
  private val labels = FluidShareInLabels()

  private fun show(state: FluidShareInState, fontScale: Float, language: FluidLanguage) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale),
          LocalFluidLanguage provides language,
        ) {
          FluidShareInSheet(state, emptyList(), onSave = { _, _ -> }, onClose = {}, title = "Archive")
        }
      }
    }
  }

  private fun tile() = compose.onNode(SemanticsMatcher("riga interna della tessera") {
    it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { text -> text.startsWith("nota.pdf, ") }
  }, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()

  private fun assertErrorBelowTile(fontScale: Float, expired: Boolean) {
    val problem = if (expired) FluidShareInProblem.Unreadable else FluidShareInProblem.UnsafeUri
    val error = if (expired) labels.permissionGone else labels.unsafe
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(listOf(source))
      copies = listOf(FluidCopiedFile(source, null, problem))
      gone = if (expired) setOf(source.uri) else emptySet()
      phase = FluidShareInPhase.Nothing
    }
    show(state, fontScale, FluidLanguage.Italian)
    val errorNode = compose.onNodeWithText(error, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
    val fileRow = tile()
    compose.runOnIdle {
      // La riga con l'icona e il sottotitolo sta nella Row e poi nella Column con il padding della tessera.
      val tileContent = requireNotNull(fileRow.layoutInfo.parentInfo?.parentInfo).coordinates
      val tileBounds = requireNotNull(tileContent.parentCoordinates).boundsInRoot()
      val errorBounds = errorNode.boundsInRoot
      assertTrue("tessera ed errore misurati a ${fontScale}x", tileBounds.height > 0 && errorBounds.height > 0)
      assertTrue("a ${fontScale}x, «$error» deve stare sotto la tessera: $errorBounds / $tileBounds",
        errorBounds.top >= tileBounds.bottom)
    }
  }

  @Test fun expiredStatusAt100Percent() = assertErrorBelowTile(1f, expired = true)
  @Test fun expiredStatusAt200Percent() = assertErrorBelowTile(2f, expired = true)
  @Test fun unsafeStatusAt100Percent() = assertErrorBelowTile(1f, expired = false)
  @Test fun unsafeStatusAt200Percent() = assertErrorBelowTile(2f, expired = false)

  private fun assertOnlyVerifiedCopyIsDownloaded(language: FluidLanguage) {
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(listOf(source))
      phase = FluidShareInPhase.Ready
      copies = listOf(FluidCopiedFile(source, File("nota.pdf"), null))
    }
    show(state, 1f, language)
    val size = fluidFormatFileSize(requireNotNull(source.sizeBytes), language.locale)
    val readyLabel = FluidLabels.of(language).fileReady
    val readySubtitle = "$size · $readyLabel"
    compose.onNodeWithText(readySubtitle, useUnmergedTree = true).assertIsDisplayed()

    // Controlla entrambe le transizioni prima di asserire, così il rosso mostra entrambi gli stati sbagliati.
    compose.runOnIdle {
      state.copies = emptyList()
      state.phase = FluidShareInPhase.Copying
    }
    val pendingShowsDownloaded = compose.onAllNodesWithText(readySubtitle, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    tile()
    compose.runOnIdle {
      state.copies = listOf(FluidCopiedFile(source, null, FluidShareInProblem.Unreadable))
      state.phase = FluidShareInPhase.Nothing
    }
    val failedShowsDownloaded = compose.onAllNodesWithText(readySubtitle, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    tile()

    assertFalse("$readyLabel senza copia: in corso=$pendingShowsDownloaded, fallito=$failedShowsDownloaded",
      pendingShowsDownloaded || failedShowsDownloaded)
  }

  @Test fun onlyVerifiedCopyIsDownloadedInItalian() = assertOnlyVerifiedCopyIsDownloaded(FluidLanguage.Italian)
  @Test fun onlyVerifiedCopyIsDownloadedInEnglish() = assertOnlyVerifiedCopyIsDownloaded(FluidLanguage.English)
}
