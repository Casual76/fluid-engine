package dev.antigravity.fluidengine.sharein

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private const val bytes = 500_000_000L
private fun files(count: Int, longName: Boolean = false) = (1..count).map { i ->
  val name = if (longName && i == count) "La vacanza al mare con tutta la famiglia a settembre $i.pdf" else "Foto $i.pdf"
  FluidIncomingFile(Uri.parse("content://share.example/$i"), "application/pdf", name, bytes)
}

private fun FluidShareInState.finish(files: List<FluidIncomingFile>) {
  copies = files.map { FluidCopiedFile(it, File(requireNotNull(it.name)), null) }
  progress = null
  phase = FluidShareInPhase.Ready
}

private fun folders(count: Int) = (1..count).map { FluidShareInDestination("$it", "Cartella $it") }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi")
class R39E164ShareLayoutTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun copy(count: Int) {
    val files = files(count)
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(files)
      phase = FluidShareInPhase.Copying
      progress = FluidShareInProgress(bytes / 2, bytes * count, 0, count)
    }
    val targets = folders(7)
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidShareInSheet(state, targets, { _, _ -> }, {}, "Archivio", editableName = true)
      }
    }
    fun row(id: String) = compose.onNodeWithTag(FluidShareInTags.destination(id))
    fun centers() = targets.map {
      val node = row(it.id).fetchSemanticsNode()
      node.positionInRoot.y + node.size.height / 2f
    }
    compose.onNodeWithText("Copio 1 di $count…", useUnmergedTree = true).assertIsDisplayed()
    compose.onNodeWithTag(FluidShareInTags.Name).assertDoesNotExist()
    val before = centers()
    compose.mainClock.autoAdvance = false
    row("2").performTouchInput { down(center) }
    compose.runOnIdle { state.finish(files) }
    repeat(8) { frame ->
      compose.mainClock.advanceTimeByFrame()
      assertEquals("centri di Dove con $count file, fotogramma $frame", before, centers())
    }
    row("2").performTouchInput { up() }
    compose.mainClock.autoAdvance = true
    assertEquals("centri a riposo", before, centers())
    row("2").assertIsSelected()
    if (count == 1) compose.onNodeWithTag(FluidShareInTags.Name).assertIsDisplayed()
    else compose.onNodeWithTag(FluidShareInTags.Name).assertDoesNotExist()
  }

  @Test fun oneFileLandscape() = copy(1)
  @Test fun threeFilesLandscape() = copy(3)
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-340dpi") fun oneFilePortrait() = copy(1)
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-340dpi") fun threeFilesPortrait() = copy(3)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w753dp-h1205dp-port-340dpi")
class R39E172DestinationScrollTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun cueOnlyWhileMoreRowsAreAvailableAndChooseIsReachable() {
    val files = files(1)
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(files)
      finish(files)
    }
    var targets by mutableStateOf(folders(1))
    var choices = 0
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidShareInSheet(state, targets, { _, _ -> }, {}, "Archivio", editableName = true,
          onChooseDestination = { choices++; null })
      }
    }
    val cue = compose.onNodeWithTag(FluidShareInTags.MoreRows)
    cue.assertDoesNotExist()
    compose.runOnIdle { targets = folders(9) }
    cue.assertIsDisplayed()
    val choose = compose.onNodeWithTag(FluidShareInTags.Choose)
    val scroll = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
    scroll.performTouchInput { swipeUp() }
    choose.performScrollTo().assertIsDisplayed()
    val bounds = choose.fetchSemanticsNode().boundsInRoot
    assertTrue("spazio sotto Scegli", bounds.bottom < scroll.fetchSemanticsNode().boundsInRoot.bottom)
    cue.assertDoesNotExist()
    choose.performTouchInput { click() }
    compose.runOnIdle { assertEquals(1, choices) }
  }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi")
class R39E163PreviewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun preview(narrow: Boolean) {
    val files = files(3, longName = true)
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(files)
      finish(files)
    }
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidShareInSheet(state, folders(1), { _, _ -> }, {}, "Archivio")
      }
    }
    val row = compose.onNodeWithTag(FluidShareInTags.Preview)
    val range = row.fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
    val cue = compose.onNodeWithTag(FluidShareInTags.MoreFiles)
    if (narrow) {
      cue.assertIsDisplayed()
      row.performTouchInput { swipeLeft() }
    } else {
      assertEquals("nessuna scheda tagliata", 0f, range?.maxValue() ?: 0f, 0f)
    }
    val name = requireNotNull(files.last().name)
    val last = compose.onNodeWithText(name)
    if (narrow) last.performScrollTo()
    last.assertIsDisplayed()
    val spoken = last.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
    assertTrue(spoken.toString(), spoken.any { it.contains(fluidFormatFileSize(bytes, FluidLanguage.Italian.locale)) })
    assertTrue(spoken.toString(), spoken.any { it.contains(FluidLabels.of(FluidLanguage.Italian).fileReady) })
    assertTrue(spoken.toString(), spoken.none { it.contains(FluidLabels.of(FluidLanguage.Italian).fileRemote) })
    cue.assertDoesNotExist()
  }

  @Test fun threeOnTablet() = preview(false)
  @Test @Config(qualifiers = "it-w360dp-h800dp-port-xhdpi") fun threeOnPhone() = preview(true)
}
