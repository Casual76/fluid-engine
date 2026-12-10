package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · P-09 (Pampa Mail). `FluidFileTile(contentPadding = …)`: il padding passato arriva al contenuto (le misure si
 * leggono dai bordi della tessera, in dp), e senza il parametro le misure sono quelle della R36: 16 dp ai lati e 12 sopra
 * e sotto, il nome a 16 + 40 (l'icona) + 12 (lo spazio) dp dal bordo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R37FileTileContentPaddingTest {
  @get:Rule val compose = createComposeRule()

  private var density = 1f

  private fun show(direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        density = LocalDensity.current.density
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalLayoutDirection provides direction,
        ) { content() }
      }
    }
  }

  /** I bordi della tessera, della riga che si preme (icona e nome) e del nome, in dp. */
  private class Frame(val tile: Rect, val row: Rect, val name: Rect)

  private fun Rect.inDp(): Rect = Rect(left / density, top / density, right / density, bottom / density)

  private fun frame(tag: String, name: String): Frame {
    val tile = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    val row = compose.onNodeWithContentDescription(name, substring = true).fetchSemanticsNode().boundsInRoot
    val text = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    return Frame(tile.inDp(), row.inDp(), text.inDp())
  }

  private fun assertDp(message: String, expected: Float, actual: Float) = assertEquals(message, expected, actual, 0.01f)

  @Test
  fun `senza parametro le misure sono quelle della R36`() {
    show { FluidFileTile("relazione-default.pdf", {}, Modifier.fillMaxWidth().testTag("t")) }
    val f = frame("t", "relazione-default.pdf")
    assertDp("a sinistra 16 dp", 16f, f.row.left - f.tile.left)
    assertDp("a destra 16 dp", 16f, f.tile.right - f.row.right)
    assertDp("sopra 12 dp", 12f, f.row.top - f.tile.top)
    assertDp("sotto 12 dp", 12f, f.tile.bottom - f.row.bottom)
    assertDp("il nome sta a 16 + 40 + 12 dp dal bordo", 68f, f.name.left - f.tile.left)
  }

  @Test
  fun `il padding passato arriva al contenuto`() {
    show {
      Column(Modifier.fillMaxWidth()) {
        FluidFileTile("a-default.pdf", {}, Modifier.fillMaxWidth().testTag("a"))
        FluidFileTile(
          "b-custom.pdf", {}, Modifier.fillMaxWidth().testTag("b"),
          contentPadding = PaddingValues(start = 0.dp, top = 2.dp, end = 4.dp, bottom = 6.dp),
        )
      }
    }
    val a = frame("a", "a-default.pdf")
    val b = frame("b", "b-custom.pdf")
    assertDp("start 0 dp", 0f, b.row.left - b.tile.left)
    assertDp("end 4 dp", 4f, b.tile.right - b.row.right)
    assertDp("top 2 dp", 2f, b.row.top - b.tile.top)
    assertDp("bottom 6 dp", 6f, b.tile.bottom - b.row.bottom)
    assertDp("il nome parte a 40 + 12 dp dal filo del contenuto, senza il rientro", 52f, b.name.left - b.tile.left)
    assertDp("il nome si sposta di quanto si sposta il padding", -16f, (b.name.left - b.tile.left) - (a.name.left - a.tile.left))
    assertDp("la tessera è più bassa di (12 + 12) − (2 + 6) dp", 16f, a.tile.height - b.tile.height)
    assertDp("la riga è alta uguale", a.row.height, b.row.height)
  }

  @Test
  fun `una tessera sotto un titolo senza rientro puo togliere solo il rientro orizzontale`() {
    // Il caso di Pampa Mail, «Allegati»: il contenuto parte dallo stesso filo del titolo (0 dp), l'altezza resta quella di prima.
    show {
      Column(Modifier.fillMaxWidth()) {
        FluidFileTile("a-default.pdf", {}, Modifier.fillMaxWidth().testTag("a"))
        FluidFileTile(
          "b-senza-rientro.pdf", {}, Modifier.fillMaxWidth().testTag("b"),
          contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
        )
      }
    }
    val a = frame("a", "a-default.pdf")
    val b = frame("b", "b-senza-rientro.pdf")
    assertDp("la riga parte dal bordo", 0f, b.row.left - b.tile.left)
    assertDp("e arriva al bordo", 0f, b.tile.right - b.row.right)
    assertDp("la stessa altezza di prima", a.tile.height, b.tile.height)
    assertDp("il nome è 16 dp più a sinistra", -16f, (b.name.left - b.tile.left) - (a.name.left - a.tile.left))
  }

  @Test
  fun `start ed end seguono la direzione del testo`() {
    show(LayoutDirection.Rtl) {
      FluidFileTile(
        "arabo.pdf", {}, Modifier.fillMaxWidth().testTag("t"),
        contentPadding = PaddingValues(start = 0.dp, top = 12.dp, end = 24.dp, bottom = 12.dp),
      )
    }
    val f = frame("t", "arabo.pdf")
    assertDp("da destra start = 0 dp: la riga arriva al bordo destro", 0f, f.tile.right - f.row.right)
    assertDp("da sinistra end = 24 dp", 24f, f.row.left - f.tile.left)
  }

  @Test
  fun `con padding zero la tessera è larga e alta quanto il contenuto`() {
    show { FluidFileTile("zero.pdf", {}, Modifier.fillMaxWidth().testTag("t"), contentPadding = PaddingValues(0.dp)) }
    val f = frame("t", "zero.pdf")
    assertDp("sinistra", 0f, f.row.left - f.tile.left)
    assertDp("destra", 0f, f.tile.right - f.row.right)
    assertDp("sopra", 0f, f.row.top - f.tile.top)
    assertDp("sotto", 0f, f.tile.bottom - f.row.bottom)
  }
}
