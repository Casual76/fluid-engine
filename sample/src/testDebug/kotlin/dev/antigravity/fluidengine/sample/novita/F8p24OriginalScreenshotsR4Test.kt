package dev.antigravity.fluidengine.sample.novita

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackFile
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ink.FluidInkEditorTags
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p24OriginalScreenshotsR4Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val config = FluidFeedbackConfig("Galleria")
  private lateinit var state: FluidFeedbackState

  @Test
  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  fun togliConservaIlPngDellApp() = checkRemove(workingCopy = false)

  @Test
  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  fun togliCancellaLaCopiaDiLavoro() = checkRemove(workingCopy = true)

  @Test fun segnaConservaIlPngDellApp() = checkMark(workingCopy = false)

  @Test fun segnaCancellaLaCopiaDiLavoroSostituita() = checkMark(workingCopy = true)

  private fun checkRemove(workingCopy: Boolean) {
    val file = screenshot(workingCopy)
    val original = file.readBytes()
    openDraft(file)

    compose.onNodeWithTag(FluidFeedbackTags.Remove).performTouchInput { click(center) }

    compose.runOnIdle { assertNull(state.draft.screenshot) }
    assertPreviousScreenshot(file, original, workingCopy)
  }

  private fun checkMark(workingCopy: Boolean) {
    val file = screenshot(workingCopy)
    val original = file.readBytes()
    openDraft(file)
    compose.onNodeWithTag(FluidFeedbackTags.Mark).performClick()
    await { compose.onAllNodesWithTag(FluidFeedbackTags.Sheet).fetchSemanticsNodes().isEmpty() }
    compose.onNodeWithTag(FluidInkEditorTags.Done).assertIsEnabled().performTouchInput { click(center) }

    await { compose.runOnIdle { state.draft.screenshot?.let { it != file } == true } }
    val replacement = compose.runOnIdle { checkNotNull(state.draft.screenshot) }
    assertNotEquals(file, replacement)
    assertEquals(FluidFeedbackFile.workDir(compose.activity).canonicalFile, replacement.canonicalFile.parentFile)
    assertEquals(Color.CYAN, checkNotNull(BitmapFactory.decodeFile(replacement.path)).getPixel(0, 0))
    assertPreviousScreenshot(file, original, workingCopy)
  }

  private fun screenshot(workingCopy: Boolean): DraftPng {
    val work = FluidFeedbackFile.workDir(compose.activity)
    // Una cartella dell'app con lo stesso nome della cache resta di proprietà dell'app.
    val dir = if (workingCopy) work else File(compose.activity.filesDir, work.name).apply { mkdirs() }
    // PNG ciano 12 × 8, identico nei due modi grafici di Robolectric.
    val png = Base64.getDecoder().decode(
      "iVBORw0KGgoAAAANSUhEUgAAAAwAAAAICAYAAADN5B7xAAAAGklEQVR4nGNk+P//PwMJgIkUxSAwqoGBCAAAmHUDDYQT9Y0AAAAASUVORK5CYII=",
    )
    return DraftPng(File(dir, "fixture.png")).apply { writeBytes(png) }
  }

  private fun openDraft(file: File) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            state = rememberFluidFeedbackState(config, diagnostics = null)
            FluidFeedbackHost(state) {}
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.runOnIdle {
      state.update { it.copy(screenshot = file) }
      state.open()
    }
    repeat(16) { advanceFrame() }

    // Lascia terminare la lettura asincrona della miniatura prima di intervenire sul file.
    await { compose.runOnIdle { state.info != null } }
    val mark = compose.onNodeWithTag(FluidFeedbackTags.Mark)
    await {
      mark.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) == null
    }
    compose.runOnIdle { assertSame(file, state.draft.screenshot) }
  }

  private fun assertPreviousScreenshot(file: DraftPng, original: ByteArray, workingCopy: Boolean) {
    if (workingCopy) {
      assertFalse("la copia di lavoro è ancora sul disco", file.exists())
      assertEquals(1, file.deleteAttempts)
    } else {
      assertTrue("il PNG originale dell'app è stato cancellato", file.isFile)
      assertArrayEquals(original, file.readBytes())
      assertEquals("è stata tentata la cancellazione del PNG originale", 0, file.deleteAttempts)
    }
  }

  // Controlla chi chiede la cancellazione anche se Windows tiene ancora aperto il PNG della prova.
  private class DraftPng(original: File) : File(original.path) {
    var deleteAttempts = 0
      private set

    override fun delete(): Boolean {
      deleteAttempts++
      return super.delete()
    }
  }

  private fun advanceFrame() {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun await(condition: () -> Boolean) {
    compose.waitUntil(timeoutMillis = 8_000) {
      advanceFrame()
      condition()
    }
  }
}
