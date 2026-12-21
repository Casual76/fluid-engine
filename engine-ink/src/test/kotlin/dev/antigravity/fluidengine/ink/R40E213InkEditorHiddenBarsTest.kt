package dev.antigravity.fluidengine.ink

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · E-213 (`engine-ink`) · [FluidInkEditor] aperto dal visore con barre di sistema nascoste deve usare
 * `statusBarsIgnoringVisibility` e `navigationBarsIgnoringVisibility`, così testata e tavolozza non saltano quando
 * le barre ricompaiono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40E213InkEditorHiddenBarsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun findComposeView(view: View): ComposeView? {
    if (view is ComposeView) return view
    if (view is ViewGroup) {
      for (i in 0 until view.childCount) {
        findComposeView(view.getChildAt(i))?.let { return it }
      }
    }
    return null
  }

  private fun dispatchBars(statusBarDp: Int, navBarDp: Int, visible: Boolean) {
    val density = compose.density.density
    val statusPx = (statusBarDp * density).roundToInt()
    val navPx = (navBarDp * density).roundToInt()
    val statusInsets = Insets.of(0, statusPx, 0, 0)
    val navInsets = Insets.of(0, 0, 0, navPx)
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.statusBars(), if (visible) statusInsets else Insets.NONE)
      .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), statusInsets)
      .setVisible(WindowInsetsCompat.Type.statusBars(), visible)
      .setInsets(WindowInsetsCompat.Type.navigationBars(), if (visible) navInsets else Insets.NONE)
      .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), navInsets)
      .setVisible(WindowInsetsCompat.Type.navigationBars(), visible)
      .build()
    compose.runOnUiThread {
      val decor = compose.activity.window.decorView
      ViewCompat.dispatchApplyWindowInsets(decor, insets)
      findComposeView(decor)?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
    }
    compose.waitForIdle()
  }

  @Test fun `barre di sistema nascoste mantengono lo spazio di testata e tavolozza senza salti al ritorno`() {
    val state = FluidInkState()
    val sheet = FluidInkSheet.blank().ready()

    compose.runOnUiThread {
      WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
    }
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        FluidInkEditor(
          state = state,
          sheet = sheet,
          onCancel = {},
          onDone = {},
        )
      }
    }
    compose.waitForIdle()

    val statusDp = 40
    val navDp = 32
    // Aperto dal visore con barre di sistema nascoste.
    dispatchBars(statusBarDp = statusDp, navBarDp = navDp, visible = false)

    val editorBoundsHidden = compose.onNodeWithTag(FluidInkEditorTags.Editor).getUnclippedBoundsInRoot()
    val cancelHidden = compose.onNodeWithTag(FluidInkEditorTags.Cancel).getUnclippedBoundsInRoot()
    val paletteHidden = compose.onNodeWithTag(FluidInkPaletteTags.Palette).getUnclippedBoundsInRoot()

    assertTrue(
      "E-213: con status bar nascosta la testata deve tenere lo spazio (>= ${statusDp}dp), trovato ${cancelHidden.top}",
      cancelHidden.top >= statusDp.dp,
    )
    assertTrue(
      "E-213: con navigation bar nascosta la tavolozza deve tenere lo spazio (>= ${navDp}dp), trovato ${editorBoundsHidden.bottom - paletteHidden.bottom}",
      editorBoundsHidden.bottom - paletteHidden.bottom >= navDp.dp,
    )

    // Le barre ricompaiono: né la testata né la tavolozza devono saltare.
    dispatchBars(statusBarDp = statusDp, navBarDp = navDp, visible = true)
    val editorBoundsVisible = compose.onNodeWithTag(FluidInkEditorTags.Editor).getUnclippedBoundsInRoot()
    val cancelVisible = compose.onNodeWithTag(FluidInkEditorTags.Cancel).getUnclippedBoundsInRoot()
    val paletteVisible = compose.onNodeWithTag(FluidInkPaletteTags.Palette).getUnclippedBoundsInRoot()

    assertEquals("la testata non salta al ritorno della status bar", cancelHidden.top.value, cancelVisible.top.value, 0.5f)
    assertEquals(
      "la distanza dal fondo della tavolozza non salta al ritorno della navigation bar",
      (editorBoundsHidden.bottom - paletteHidden.bottom).value,
      (editorBoundsVisible.bottom - paletteVisible.bottom).value,
      0.5f,
    )
    assertEquals("la tavolozza non salta al ritorno della navigation bar", paletteHidden.bottom.value, paletteVisible.bottom.value, 0.5f)
  }
}
