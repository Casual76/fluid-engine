package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · E-212 (`engine-editor`) · Dentro [FluidAdaptiveNavigation] (su tablet in orizzontale o con rail) la barra di
 * stato è consumata dalla colonna padre e poi la pagina viene rimessa a tutta finestra: `statusBarsPadding()` valeva
 * `0`, portando la barra superiore di [FluidImageEditor] sotto l'ora (e sotto la tab bar in alto).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-xhdpi")
class R40E212ImageEditorStatusBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private var adaptive by mutableStateOf(false)

  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
  )

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun installFakeStatusBar(px: Int = 48) {
    val parent = root.parent as? ViewGroup ?: error("la vista di Compose non ha un contenitore")
    fun withBar(insets: WindowInsetsCompat): WindowInsetsCompat = WindowInsetsCompat.Builder(insets)
      .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
      .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
      .setVisible(WindowInsetsCompat.Type.statusBars(), true)
      .build()
    ViewCompat.setOnApplyWindowInsetsListener(parent) { group, insets ->
      val forced = withBar(insets)
      val children = group as ViewGroup
      for (i in 0 until children.childCount) ViewCompat.dispatchApplyWindowInsets(children.getChildAt(i), forced)
      WindowInsetsCompat.CONSUMED
    }
    ViewCompat.dispatchApplyWindowInsets(root, withBar(WindowInsetsCompat.Builder().build()))
  }

  private fun showEditor() {
    compose.mainClock.autoAdvance = false
    val source = FluidEditorSource.bitmap(Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888))
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        root = LocalView.current
        val editorState = rememberFluidImageEditorState(source, previewMaxSide = 120)
        if (adaptive) {
          FluidAdaptiveNavigation(items, "sfoglia", onSelect = {}) {
            FluidImageEditor(editorState, onCancel = {}, onDone = {}, modifier = Modifier.fillMaxSize())
          }
        } else {
          FluidImageEditor(editorState, onCancel = {}, onDone = {}, modifier = Modifier.fillMaxSize())
        }
      }
    }
    advance(400)
    compose.runOnUiThread { installFakeStatusBar(48) }
    advance(400)
  }

  private fun cancelTop(): Dp =
    compose.onNodeWithTag(FluidImageEditorTags.Cancel, useUnmergedTree = true).getBoundsInRoot().top

  @Test fun `tablet orizzontale dentro FluidAdaptiveNavigation rispetta barra di stato e tab bar in alto`() {
    showEditor()
    adaptive = false
    advance(400)
    compose.runOnUiThread { installFakeStatusBar(48) }
    advance(400)
    val outside = cancelTop()
    assertTrue("fuori dalla navigazione adattiva sta sotto la barra di stato (>= 24dp), trovato $outside", outside >= 24.dp)

    adaptive = true
    advance(600)
    compose.runOnUiThread { installFakeStatusBar(48) }
    advance(400)
    val inside = cancelTop()
    assertTrue(
      "su tablet orizzontale dentro FluidAdaptiveNavigation non deve salire sotto barra di stato / tab bar (fuori=$outside, dentro=$inside)",
      inside >= outside + 56.dp,
    )
  }

  @Test @Config(qualifiers = "it-w800dp-h1280dp-xhdpi")
  fun `tablet con rail dentro FluidAdaptiveNavigation mantiene la barra di stato`() {
    showEditor()
    adaptive = false
    advance(400)
    compose.runOnUiThread { installFakeStatusBar(48) }
    advance(400)
    val outside = cancelTop()
    assertTrue("fuori sta sotto la barra di stato (>= 24dp), trovato $outside", outside >= 24.dp)

    adaptive = true
    advance(600)
    compose.runOnUiThread { installFakeStatusBar(48) }
    advance(400)
    val inside = cancelTop()
    assertEquals(
      "col rail la testata dell'editor deve stare alla stessa quota che fuori (fuori=$outside, dentro=$inside)",
      outside.value,
      inside.value,
      0.5f,
    )
  }
}
