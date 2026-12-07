package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidImageCropperTest {
  @get:Rule val compose = createComposeRule()

  @Test fun theCropperUsesTheEditorWithoutEitherModeTab() {
    val source = FluidEditorSource.bitmap(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888))
    lateinit var state: FluidImageEditorState
    var saved: FluidImageEdit? = null
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageCropperState(source, previewMaxSide = 64)
        FluidImageEditor(state, onCancel = {}, onDone = { saved = it })
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.runOnIdle {
      state.mode = FluidEditorMode.Adjust
      state.restoreUi("adjust", null)
      assertEquals(FluidEditorMode.Crop, state.mode)
    }
    compose.onNodeWithTag(FluidImageEditorTags.ModeAdjust).assertDoesNotExist()
    compose.onNodeWithTag(FluidImageEditorTags.ModeCrop).assertDoesNotExist()
    compose.onNodeWithTag(FluidImageEditorTags.Cancel).assertExists()
    compose.onNodeWithTag(FluidImageEditorTags.Aspect).performClick()
    compose.onNodeWithTag(FluidImageEditorTags.Flip).performClick()
    compose.onNodeWithTag(FluidImageEditorTags.Rotate).performClick()
    compose.onNodeWithTag(FluidImageEditorTags.Done).performClick()
    compose.runOnIdle { assertEquals(state.edit, saved) }
  }
}
