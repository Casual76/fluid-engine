package dev.antigravity.fluidengine.ink

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R36InkEditorInsetsTest {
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

  private fun dispatchInsets(statusBarDp: Int, navBarDp: Int) {
    val density = compose.density.density
    val statusPx = (statusBarDp * density).roundToInt()
    val navPx = (navBarDp * density).roundToInt()
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
      .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
      .build()
    compose.runOnUiThread {
      val decor = compose.activity.window.decorView
      ViewCompat.dispatchApplyWindowInsets(decor, insets)
      findComposeView(decor)?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
    }
    compose.waitForIdle()
  }

  @Test
  fun e104_topControlsAndBottomPaletteKeepInsetsWhenParentConsumedThem() {
    val state = FluidInkState()
    val sheet = FluidInkSheet.blank().ready()

    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        // Simula un genitore (es. FluidAdaptiveNavigation / Scaffold) che ha già consumato gli inset.
        Box(
          Modifier
            .fillMaxSize()
            .consumeWindowInsets(WindowInsets.statusBars)
            .consumeWindowInsets(WindowInsets.navigationBars),
        ) {
          FluidInkEditor(
            state = state,
            sheet = sheet,
            onCancel = {},
            onDone = {},
          )
        }
      }
    }
    compose.waitForIdle()

    val statusDp = 40
    val navDp = 32
    dispatchInsets(statusBarDp = statusDp, navBarDp = navDp)

    val editorBounds = compose.onNodeWithTag(FluidInkEditorTags.Editor).getUnclippedBoundsInRoot()
    val cancelBounds = compose.onNodeWithTag(FluidInkEditorTags.Cancel).getUnclippedBoundsInRoot()
    val paletteBounds = compose.onNodeWithTag(FluidInkPaletteTags.Palette).getUnclippedBoundsInRoot()

    assertTrue(
      "E-104: i tasti in alto devono mantenere il padding della status bar (>= ${statusDp}dp), trovato ${cancelBounds.top}",
      cancelBounds.top >= statusDp.dp,
    )
    assertTrue(
      "E-104: la tavolozza in basso deve mantenere il padding della navigation bar (bottom=${paletteBounds.bottom}, rootBottom=${editorBounds.bottom})",
      editorBounds.bottom - paletteBounds.bottom >= navDp.dp,
    )
  }

  @Test
  fun e104_topPaletteKeepsStatusBarInsetWhenParentConsumedIt() {
    val state = FluidInkState().apply { paletteAtTop = true }
    val sheet = FluidInkSheet.blank().ready()

    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        Box(
          Modifier
            .fillMaxSize()
            .consumeWindowInsets(WindowInsets.statusBars)
            .consumeWindowInsets(WindowInsets.navigationBars),
        ) {
          FluidInkEditor(
            state = state,
            sheet = sheet,
            onCancel = {},
            onDone = {},
          )
        }
      }
    }
    compose.waitForIdle()

    val statusDp = 40
    dispatchInsets(statusBarDp = statusDp, navBarDp = 32)

    val paletteBounds = compose.onNodeWithTag(FluidInkPaletteTags.Palette).getUnclippedBoundsInRoot()
    // barRoom = 60.dp, quindi palette in alto deve stare almeno a statusDp + 60dp.
    assertTrue(
      "E-104: la tavolozza in alto deve mantenere statusBar + barRoom (>= ${statusDp + 60}dp), trovato ${paletteBounds.top}",
      paletteBounds.top >= (statusDp + 60).dp,
    )
  }

  @Test
  fun pn02a_titleAddsTitleRoomToCanvasContentPaddingTop() {
    val state = FluidInkState()
    val sheetWithoutTitle = FluidInkSheet.blank()
    val sheetWithTitle = FluidInkSheet.blank()
    var showTitle by mutableStateOf(false)

    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        FluidInkEditor(
          state = state,
          sheet = (if (showTitle) sheetWithTitle else sheetWithoutTitle).ready(),
          title = if (showTitle) "Nuovo schizzo" else null,
          onCancel = {},
          onDone = {},
        )
      }
    }
    compose.waitForIdle()
    val heightWithoutTitle = sheetWithoutTitle.size.height

    compose.runOnUiThread { showTitle = true }
    compose.waitForIdle()
    val heightWithTitle = sheetWithTitle.size.height

    assertTrue("il foglio bianco deve adattarsi alla vista (senza titolo=$heightWithoutTitle)", heightWithoutTitle > 0f)
    assertEquals(
      "PN-02a: con title != null, contentPadding.top del canvas deve includere +20.dp di titleRoom",
      20f,
      heightWithoutTitle - heightWithTitle,
      1.0f,
    )
  }
}
